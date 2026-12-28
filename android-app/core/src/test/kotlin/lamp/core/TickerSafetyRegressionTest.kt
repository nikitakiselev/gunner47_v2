package lamp.core

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.protocol.Commands
import lamp.core.queue.CommandQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** No sockets or firmware: the packet builder and an in-memory online controller. */
class TickerSafetyRegressionTest {
    @Test fun lowLevelBuilderPreservesExactlyTwelveBytes() {
        for (s in listOf("a".repeat(12), "я".repeat(6), "я".repeat(5) + "ab")) {
            assertEquals(12, s.toByteArray(Charsets.UTF_8).size)
            assertEquals("TXT-" + s, Commands.text(s))
        }
    }

    @Test fun lowLevelBuilderRejectsThirteenAsciiBytesWithoutTruncating() {
        assertThrows(IllegalArgumentException::class.java) { Commands.text("a".repeat(13)) }
    }

    @Test fun lowLevelBuilderRejectsSevenCyrillicLetters() {
        assertThrows(IllegalArgumentException::class.java) { Commands.text("я".repeat(7)) }
    }

    @Test fun connectedDefaultControllerNeverQueuesEvenOneTextByte() {
        val packets = mutableListOf<String>()
        val queue = CommandQueue { packets.add(it) }
        val controller = LampController(queue, clock = { 0L }, monotonicMs = { 0L })
        controller.connect("127.0.0.1")
        controller.tick()
        assertEquals(listOf("GET 0"), packets)
        controller.onPacket("CURR 0 9 207 26 1 1 0 0 1", 0)
        assertEquals(ConnectionState.ONLINE, controller.state.connection)
        assertTrue(queue.isIdle)
        var accepted = false
        controller.sendText("x") { accepted = true }
        val idleImmediately = queue.isIdle
        controller.tick()
        controller.onPacket("TXT-x", 0)
        assertEquals("default controller wrote text to its transport", listOf("GET 0"), packets)
        assertTrue("text entered the queue before the first tick", idleImmediately)
        assertFalse("a stray echo must not acknowledge a blocked send", accepted)
    }
}
