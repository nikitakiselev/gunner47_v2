package lamp.emulator

import lamp.core.emulator.Defaults
import lamp.core.emulator.EmulatorLogEntry
import lamp.core.emulator.LampStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CliTest {
    @Test
    fun defaultsMatchSpec() {
        val o = parseArgs(emptyList())
        assertEquals(8888, o.port)
        assertEquals(0.0, o.lossPercent, 0.0)
        assertEquals(0L, o.delayMs)
        assertEquals(0L, o.jitterMs)
        assertTrue(o.resetOnList3)
        assertEquals(1L, o.seed)
    }

    @Test
    fun parsesAllOptions() {
        val o = parseArgs(
            listOf("--port", "9999", "--loss", "12.5", "--delay=300", "--jitter", "50", "--seed", "7", "--bind", "0.0.0.0")
        )
        assertEquals(9999, o.port)
        assertEquals(12.5, o.lossPercent, 0.0)
        assertEquals(300L, o.delayMs)
        assertEquals(50L, o.jitterMs)
        assertEquals(7L, o.seed)
        assertEquals("0.0.0.0", o.bindHost)
        assertTrue(o.resetOnList3)
        assertFalse(parseArgs(listOf("--no-reset-on-list3")).resetOnList3)
        assertTrue(parseArgs(listOf("--no-reset-on-list3", "--reset-on-list3")).resetOnList3)
    }

    @Test
    fun rejectsBadOptions() {
        val badCases = listOf(
            listOf("--port", "0"), listOf("--port", "70000"), listOf("--port", "abc"), listOf("--port"),
            listOf("--loss", "-1"), listOf("--loss", "101"), listOf("--loss", "x"),
            listOf("--delay", "-5"), listOf("--jitter", "-1"), listOf("--seed", "z"),
            listOf("--bogus"), listOf("--reset-on-list3=1"),
        )
        for (bad in badCases) {
            try {
                parseArgs(bad)
                fail("expected rejection: $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun loggerPrintsOneLinePerCommandWithReplySize() {
        val lines = ArrayList<String>()
        val logger = CommandLogger(sink = { lines.add(it) })
        try {
            val reply = "CURR 0 9 207 26 0 1 0 0 1 00:00:00"
            logger.onExchange("GET 1700000000", reply, 5555)
            assertEquals(1, lines.size)
            val size = reply.toByteArray(Charsets.UTF_8).size
            assertTrue(lines[0], lines[0].contains("GET 1700000000 -> "))
            assertTrue(lines[0], lines[0].endsWith("-> $size bytes"))

            logger.onExchange("SETS1;0;1;2;3", null, 5555)
            assertEquals(2, lines.size)
            assertTrue(lines[1], lines[1].endsWith("SETS1;0;1;2;3 -> no reply"))

            logger.onLog(EmulatorLogEntry(1_700_000_000_000L, "in", "BRI100", dropped = true, remotePort = 5555))
            assertEquals(3, lines.size)
            assertTrue(lines[2], lines[2].contains("BRI100 -> request dropped"))
        } finally {
            logger.close()
        }
    }

    @Test
    fun list3ResetCanBeDisabled() {
        val m = LampStateMachine(seed = 1, resetOnList3 = false)
        m.handle("EFF42", 0)
        m.handle("BRI200", 0)
        assertEquals("LIST3;", m.handle("LIST3", 0))
        assertEquals(200, m.modes[42].brightness)

        val m2 = LampStateMachine(seed = 1)
        m2.handle("EFF42", 0)
        m2.handle("BRI200", 0)
        assertEquals("LIST3;", m2.handle("LIST3", 0))
        assertEquals(Defaults.EFFECTS[42].brightness, m2.modes[42].brightness)
    }
}
