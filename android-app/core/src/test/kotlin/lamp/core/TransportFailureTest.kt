package lamp.core

import lamp.core.transport.UdpLampTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

class TransportFailureTest {
    private fun withFailures(block: (LinkedBlockingQueue<String>) -> Unit) {
        val logger = Logger.getLogger(UdpLampTransport::class.java.name)
        val failures = LinkedBlockingQueue<String>()
        val handler = object : Handler() {
            override fun publish(record: LogRecord) { failures.add(record.message) }
            override fun flush() = Unit
            override fun close() = Unit
        }
        logger.addHandler(handler)
        try {
            block(failures)
        } finally {
            logger.removeHandler(handler)
        }
    }

    private fun sendLoopback(port: Int, message: String) {
        val bytes = message.toByteArray(Charsets.UTF_8)
        DatagramSocket().use { socket ->
            socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName("127.0.0.1"), port))
        }
    }

    @Test fun failedDiscoveryLogsBothTargetsWithoutPacketContents() = withFailures { failures ->
        UdpLampTransport().use { transport ->
            transport.close()
            transport.broadcast("private synthetic payload")
        }
        assertEquals("UDP broadcast LAN failed (SocketException)", failures.poll())
        assertEquals("UDP broadcast loopback failed (SocketException)", failures.poll())
        assertTrue(failures.isEmpty())
    }

    @Test fun listenerFailureIsObservableAndNextDatagramStillArrives() = withFailures { failures ->
        val received = LinkedBlockingQueue<String>()
        UdpLampTransport().use { transport ->
            transport.start { raw ->
                if (raw == "first") throw IllegalStateException("private synthetic exception")
                received.add(raw)
            }
            sendLoopback(transport.localPort, "first")
            assertEquals("UDP listener failed (IllegalStateException)", failures.poll(3, TimeUnit.SECONDS))
            sendLoopback(transport.localPort, "second")
            assertEquals("second", received.poll(3, TimeUnit.SECONDS))
        }
        assertTrue(failures.isEmpty())
    }

    @Test fun normalShutdownUnblocksReceiverWithoutFailure() = withFailures { failures ->
        val threads = LinkedBlockingQueue<Thread>()
        UdpLampTransport().use { transport ->
            transport.start { threads.add(Thread.currentThread()) }
            sendLoopback(transport.localPort, "ready")
            val receiver = threads.poll(3, TimeUnit.SECONDS)
            assertNotNull(receiver)
            transport.close()
            receiver!!.join(3000)
            assertFalse(receiver.isAlive)
        }
        assertTrue(failures.isEmpty())
    }

    @Test fun fatalListenerErrorIsNotSwallowed() = withFailures { failures ->
        val expected = AssertionError("synthetic fatal error")
        val errors = LinkedBlockingQueue<Throwable>()
        UdpLampTransport().use { transport ->
            transport.start {
                Thread.currentThread().uncaughtExceptionHandler =
                    Thread.UncaughtExceptionHandler { _, error -> errors.add(error) }
                throw expected
            }
            sendLoopback(transport.localPort, "fatal")
            assertSame(expected, errors.poll(3, TimeUnit.SECONDS))
        }
        assertTrue(failures.isEmpty())
    }
}
