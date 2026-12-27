package lamp.core.transport

import lamp.core.protocol.Protocol
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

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
            while (running) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    socket.receive(pkt)
                    val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                    listener?.invoke(text, pkt.address.hostAddress, pkt.port)
                } catch (_: java.net.SocketException) {
                    if (!running) break
                } catch (_: Throwable) {
                }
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
        } catch (_: Throwable) {
        }
        try {
            val lo = DatagramPacket(bytes, bytes.size, InetAddress.getByName("127.0.0.1"), port)
            socket.send(lo)
        } catch (_: Throwable) {
        }
    }

    override fun close() {
        running = false
        try { socket.close() } catch (_: Throwable) {}
        thread?.interrupt()
    }
}
