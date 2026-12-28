package lamp.core.emulator

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Random
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class EmulatorLogEntry(
    val timeMs: Long,
    val direction: String, // "in" or "out"
    val text: String,
    val dropped: Boolean = false,
    val remotePort: Int = 0,
)

/**
 * UDP lamp emulator: answers like the gunner47 v2 firmware, can drop and delay packets.
 * Replies go back to the sender address/port of the request (as the real lamp does).
 */
class LampEmulatorServer(
    bindHost: String = "127.0.0.1",
    port: Int = 0,
    val lossRate: Double = 0.0,
    val requestLossRate: Double = lossRate,
    val delayMs: Long = 0,
    val jitterMs: Long = 0,
    seed: Long = 1L,
    val machine: LampStateMachine = LampStateMachine(seed),
    private val onLog: ((EmulatorLogEntry) -> Unit)? = null,
    /** Called for every accepted request right after processing, with the reply datagram text or null when the firmware stays silent. */
    private val onExchange: ((request: String, reply: String?, remotePort: Int) -> Unit)? = null,
) : Closeable {
    private val socket = DatagramSocket(port, InetAddress.getByName(bindHost))
    val localPort: Int get() = socket.localPort
    // Keep a stable snapshot for diagnostics without retaining every packet for the process lifetime.
    private val history = ArrayDeque<EmulatorLogEntry>()
    val log: List<EmulatorLogEntry> get() = synchronized(history) { history.toList() }
    private val bootNs = System.nanoTime()
    private fun uptimeMs() = (System.nanoTime() - bootNs) / 1_000_000L
    private val running = AtomicBoolean(false)
    private val rnd = Random(seed * 31 + 7)
    private val scheduler: ScheduledExecutorService = Executors.newScheduledThreadPool(2) { r ->
        Thread(r, "lamp-emulator").apply { isDaemon = true }
    }
    @Volatile private var receiver: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        receiver = Thread({ receiveLoop() }, "lamp-emulator-rx").apply { isDaemon = true; start() }
        scheduler.scheduleAtFixedRate({
            try { machine.tick(uptimeMs()) } catch (_: Throwable) {}
        }, 100, 100, TimeUnit.MILLISECONDS)
    }

    private fun receiveLoop() {
        val buf = ByteArray(2048)
        while (running.get()) {
            try {
                val pkt = DatagramPacket(buf, buf.size)
                socket.receive(pkt)
                val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                val now = System.currentTimeMillis()
                val addr = pkt.address
                val remotePort = pkt.port
                val drop = synchronized(rnd) { requestLossRate > 0.0 && rnd.nextDouble() < requestLossRate }
                if (drop) {
                    record(EmulatorLogEntry(now, "in", text, dropped = true, remotePort = remotePort))
                    continue
                }
                record(EmulatorLogEntry(now, "in", text, remotePort = remotePort))
                val reply = if (text.startsWith("DISCOVER")) {
                    discoveryIp(addr)?.let { machine.discoveryReply(it, localPort) }
                } else machine.handle(text, uptimeMs())
                onExchange?.invoke(text, reply, remotePort)
                if (reply != null) {
                    val extras = machine.extraDatagrams(reply)
                    scheduleReply(addr, remotePort, reply, now)
                    for (e in extras) scheduleReply(addr, remotePort, e, now)
                }
            } catch (_: java.net.SocketException) {
                if (!running.get()) break
            } catch (_: Throwable) {
            }
        }
    }

    /** The wire format requires IPv4. Never advertise the wildcard or a loopback IP to a LAN peer. */
    private fun discoveryIp(peer: InetAddress): String? {
        val bound = socket.localAddress
        if (!bound.isAnyLocalAddress) return (bound as? Inet4Address)?.hostAddress
        if (peer.isLoopbackAddress) return "127.0.0.1"
        return NetworkInterface.getNetworkInterfaces()?.asSequence()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.asSequence() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { !it.isLoopbackAddress && !it.isAnyLocalAddress }?.hostAddress
    }

    private fun scheduleReply(addr: InetAddress, port: Int, text: String, now: Long) {
        val deliver = Runnable {
            val bytes = text.toByteArray(Charsets.UTF_8)
            try {
                val pkt = DatagramPacket(bytes, bytes.size, addr, port)
                synchronized(rnd) {
                    if (lossRate > 0.0 && rnd.nextDouble() < lossRate) {
                        record(EmulatorLogEntry(System.currentTimeMillis(), "out", text, dropped = true, remotePort = port))
                        return@Runnable
                    }
                }
                socket.send(pkt)
                record(EmulatorLogEntry(System.currentTimeMillis(), "out", text, dropped = false, remotePort = port))
            } catch (_: Throwable) {
            }
        }
        val jitter = if (jitterMs > 0) synchronized(rnd) { (rnd.nextDouble() * (jitterMs + 1)).toLong() } else 0L
        val totalDelay = delayMs + jitter
        if (totalDelay <= 0) scheduler.execute(deliver)
        else scheduler.schedule(deliver, totalDelay, TimeUnit.MILLISECONDS)
    }

    private fun record(e: EmulatorLogEntry) {
        synchronized(history) {
            if (history.size == 512) history.removeFirst()
            history.addLast(e)
        }
        onLog?.invoke(e)
    }

    override fun close() {
        running.set(false)
        try { socket.close() } catch (_: Throwable) {}
        scheduler.shutdownNow()
        receiver?.interrupt()
    }
}
