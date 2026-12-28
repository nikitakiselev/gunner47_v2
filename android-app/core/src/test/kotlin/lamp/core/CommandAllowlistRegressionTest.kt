package lamp.core

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.protocol.CommandGuard
import lamp.core.protocol.Commands
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.Protocol
import lamp.core.queue.CommandQueue
import lamp.core.queue.Expectation
import lamp.core.queue.LampCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandAllowlistRegressionTest {
    // Pure unit inputs only. Nothing in this suite opens a socket.
    private val denied = listOf(
        "LIST3", "LIST03", "LIST 3", "LIST+3", "list3", "LiSt03", "LIST2",
        "GBR", "GBR100", "gbr100", "gBr", "TXT-x", "TEST_ONLY_UNKNOWN",
        "get 0", "P_ON_EXTRA",
    )

    @Test fun guardRefusesEveryUnregisteredPacket() {
        assertEquals("unregistered packets accepted by guard", emptyList<String>(),
            denied.filter { CommandGuard.checkPacket(it) == null })
    }

    private fun assertQueueRejects(urgent: Boolean) {
        val leaked = denied.filter { raw ->
            val packets = mutableListOf<String>()
            val q = CommandQueue { packets.add(it) }
            val command = LampCommand(raw, Expectation.Echo(raw), label = "DRAW")
            try {
                if (urgent) q.enqueueFront(command) else q.enqueue(command)
            } catch (_: IllegalArgumentException) {
                // Both explicit rejection and a safe no-op leave the queue idle.
            }
            val queued = !q.isIdle
            q.tick(0)
            queued || packets.isNotEmpty()
        }
        assertEquals("unregistered packets entered queue (urgent=" + urgent + ")", emptyList<String>(), leaked)
    }

    @Test fun queueRejectsUnregisteredNormalCommands() = assertQueueRejects(false)
    @Test fun queueRejectsUnregisteredUrgentCommands() = assertQueueRejects(true)

    @Test fun onlineControllerEchoCannotForwardUnregisteredCommands() {
        val leaked = mutableListOf<Pair<Boolean, String>>()
        for (urgent in listOf(false, true)) for (raw in denied) {
            val sent = mutableListOf<String>()
            val q = CommandQueue { sent.add(it) }
            val c = LampController(q, clock = { 0L }, monotonicMs = { 0L })
            c.connect("127.0.0.1")
            c.tick()
            c.onPacket("CURR 0 9 207 26 1 1 0 0 1", 0)
            assertEquals(ConnectionState.ONLINE, c.state.connection)
            assertTrue(q.isIdle)
            sent.clear()
            try {
                c.sendEchoCommand(raw, label = "DRAW", urgent = urgent)
            } catch (_: IllegalArgumentException) {
                // This API may signal refusal synchronously.
            }
            val queued = !q.isIdle
            c.tick()
            if (queued || sent.isNotEmpty()) leaked.add(urgent to raw)
        }
        assertEquals("raw echo path accepted unregistered packets", emptyList<Pair<Boolean, String>>(), leaked)
    }

    @Test fun guardAndBothQueueEntrancesAcceptEachSupportedCommandFamily() {
        val favorites = FavoritesState(true, 90, 5, false, List(Protocol.EFFECT_COUNT) { it == 42 })
        val commands = listOf(
            Commands.get(0), Commands.get(1_700_000_001L), Commands.powerOn(), Commands.powerOff(),
            Commands.effect(42), Commands.brightness(19), Commands.speed(0), Commands.scale(255),
            Commands.setsRead(), Commands.resetToDefaults(), Commands.randomSettings(),
            Commands.randomInCycle(true), Commands.randomInCycle(false),
            Commands.alarmSet(7, 1439), Commands.alarmOn(1), Commands.alarmOff(2), Commands.alarmsGet(),
            Commands.dawn(9), Commands.timerSet(600), Commands.timerOff(), Commands.timerGet(),
            Commands.favoritesSet(favorites), Commands.favoritesGet(), Commands.button(true), Commands.button(false),
            Commands.drawOn(), Commands.drawOff(), Commands.color(255, 8, 3), Commands.pixel(15, 0),
            Commands.clearCanvas(), Commands.discover(),
        )
        for (raw in commands) {
            assertEquals("guard unexpectedly rejected " + raw, null, CommandGuard.checkPacket(raw))
            for (urgent in listOf(false, true)) {
                val packets = mutableListOf<String>()
                val q = CommandQueue { packets.add(it) }
                val command = LampCommand(raw, Expectation.Echo(raw))
                if (urgent) q.enqueueFront(command) else q.enqueue(command)
                q.tick(0)
                assertEquals(listOf(raw), packets)
            }
        }
    }
}
