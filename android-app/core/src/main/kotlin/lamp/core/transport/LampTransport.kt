package lamp.core.transport

import lamp.core.protocol.Protocol
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.logging.Logger

/** Transport abstraction: real UDP socket on JVM/Android, or in-memory fake in tests. */
interface LampTransport : Closeable {
    fun start(onPacket: (String) -> Unit)
    fun send(packet: String, host: String, port: Int)
    fun broadcast(packet: String, port: Int = Protocol.UDP_PORT)
    val localPort: Int
}

/**
 * Single UDP socket used for both sending and receiving, because the lamp replies to the sender address/port.
 */
class UdpLampTransport : LampTransport {
    private val logger = Logger.getLogger(UdpLampTransport::class.java.name)

    private val socket = DatagramSocket(null).apply {
        reuseAddress = true
        broadcast = true
        bind(InetSocketAddress(0))
    }
    override val localPort: Int get() = socket.localPort
    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile private var listener: ((String, String, Int) -> Unit)? = null

    override fun start(onPacket: (String) -> Unit) = startFrom { raw, _, _ -> onPacket(raw) }

    fun startFrom(onPacket: (String, String, Int) -> Unit) {
        listener = onPacket
        if (running) return
        running = true
        thread = Thread({
            val buf = ByteArray(2048)
            try {
                while (running) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(pkt)
                    } catch (e: Exception) {
                        // Closing the socket normally unblocks receive. Unexpected errors end this
                        // receive loop rather than repeatedly logging on a broken socket.
                        if (running) reportFailure("receive", e)
                        break
                    }
                    val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                    try {
                        listener?.invoke(text, pkt.address.hostAddress, pkt.port)
                    } catch (e: Exception) {
                        if (running || e !is InterruptedException) reportFailure("listener", e)
                    }
                }
            } finally {
                running = false
            }
        }, "lamp-udp-rx").apply { isDaemon = true; start() }
    }

    override fun send(packet: String, host: String, port: Int) {
        val bytes = packet.toByteArray(Charsets.UTF_8)
        val pkt = DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), port)
        socket.send(pkt)
    }

    override fun broadcast(packet: String, port: Int) {
        val bytes = packet.toByteArray(Charsets.UTF_8)
        try {
            val pkt = DatagramPacket(bytes, bytes.size, InetAddress.getByName("255.255.255.255"), port)
            socket.send(pkt)
        } catch (e: Exception) {
            reportFailure("broadcast LAN", e)
        }
        try {
            val lo = DatagramPacket(bytes, bytes.size, InetAddress.getByName("127.0.0.1"), port)
            socket.send(lo)
        } catch (e: Exception) {
            reportFailure("broadcast loopback", e)
        }
    }

    private fun reportFailure(operation: String, error: Exception) {
        // Report the failure type, not packet contents, remote addresses or exception messages.
        logger.warning("UDP $operation failed (${error.javaClass.simpleName})")
    }

    override fun close() {
        running = false
        socket.close()
        thread?.interrupt()
    }
}
