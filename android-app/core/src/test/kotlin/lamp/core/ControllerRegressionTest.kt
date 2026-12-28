package lamp.core

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.protocol.Protocol
import lamp.core.queue.CommandQueue
import lamp.core.queue.Expectation
import lamp.core.queue.LampCommand
import org.junit.Assert.*
import org.junit.Test

class ControllerRegressionTest {
    private val status = "CURR 0 9 207 26 0 1 0 0 1"

    private fun virtual(): VirtualLamp = VirtualLamp().apply {
        controller = LampController(CommandQueue { send(it) }, clock = { now }, monotonicMs = { now })
        controller().connect("127.0.0.1")
        advanceBy(100)
    }

    @Test fun finalBrightnessTimeoutDuringHoldRevertsOnReleaseExactlyOnce() {
        val h = virtual()
        val c = h.controller()
        val original = c.state.effect.brightness
        val messages = mutableListOf<String>()
        c.onMessage = { messages.add(it) }
        h.dropNextRequests = 3
        c.updateBrightness(99)
        h.advanceBy(1400)
        assertEquals(99, c.state.effect.brightness)
        assertTrue(messages.isEmpty())
        c.commitBrightness()
        c.commitBrightness()
        assertEquals(original, c.state.effect.brightness)
        assertEquals(1, messages.size)
    }

    @Test fun rejectedMalformedOrWrongFieldStatusCannotAcknowledgeTransmittedSpeed() {
        val h = virtual()
        val c = h.controller()
        h.dropNextRequests = 1
        c.updateSpeed(91)
        c.commitSpeed()
        h.advanceBy(100)
        assertEquals("SPD91", h.sent.last().second)
        // A valid foreign effect is now authoritative (see EffectOwnershipReviewTest).
        // Malformed foreign/same-ID status and a valid same-ID wrong speed still cannot ACK.
        for (s in listOf("CURR 0 9 91 26", status, "CURR 1 9 91 26 0 1 0 ? 1")) c.onPacket(s)
        h.advanceBy(600)
        assertEquals(2, h.sent.count { it.second == "SPD91" })
        assertEquals(91, h.machine.modes[0].speed)
        assertEquals(0, c.state.currentEffectId)
    }

    @Test fun missingOrMalformedMandatoryFlagsNeverCancelActiveTimer() {
        val h = virtual()
        val c = h.controller()
        c.setTimer(60, 1)
        h.advanceBy(100)
        for (bad in listOf("CURR 0 9 207 26", "CURR 0 9 207 26 1 1 ? 0 1", "CURR 0 9 207 26 2 1 0 0 1")) {
            assertNull(Protocol.parseCurrent(bad))
            c.onPacket(bad)
            assertTrue(c.state.timerRunning)
        }
        assertNotNull(Protocol.parseCurrent("$status 16:10:15 future-field"))
    }

    @Test fun supersededEffectDoesNotCommitItsEditsAndRevertsToLastRealLampMode() {
        val h = virtual()
        val c = h.controller()
        val original = h.machine.modes[0]
        h.dropNextRequests = 3
        c.selectEffect(42)
        c.updateSpeed(211)
        c.commitSpeed()
        c.selectEffect(17) // 42 was queued, never sent.
        h.advanceBy(2000)
        assertEquals(0, c.state.currentEffectId)
        assertEquals(original, h.machine.modes[0])
        assertFalse(h.sent.any { it.second in setOf("SPD211", "EFF42") })
    }

    @Test fun wallClockCorrectionDoesNotExtendRetryOrChangeEpochEmbeddedInGet() {
        var wall = 100000L
        var mono = 1000L
        val sent = mutableListOf<String>()
        val c = LampController(CommandQueue { sent.add(it) }, clock = { wall }, monotonicMs = { mono })
        c.connect("127.0.0.1")
        c.tick()
        assertEquals(listOf("GET 100"), sent)
        wall = 1000
        mono += 400
        c.tick()
        assertEquals(listOf("GET 100", "GET 100"), sent)
        c.onPacket(status)
        mono += 2600
        c.tick()
        c.tick()
        assertEquals("GET 1", sent.last())
    }

    @Test fun firmwareDelayDoesNotRetryOrPrematurelyFailRandomToggle() {
        val h = virtual()
        val c = h.controller()
        val messages = mutableListOf<String>()
        c.onMessage = { messages.add(it) }
        h.delayMs = 2100
        c.setRandomInCycle(true)
        h.advanceBy(2400)
        assertEquals(1, h.sent.count { it.second == "RND_ON" })
        assertTrue(messages.isEmpty())
    }

    @Test fun lostTimerAckNeverRestartsRelativeDeadline() {
        val h = virtual()
        val c = h.controller()
        h.dropNextReplies = 1
        c.setTimer(60, 2)
        h.advanceBy(1500)
        assertEquals(1, h.sent.count { it.second.startsWith("TMR_SET") })
        assertTrue(h.sent.any { it.second == "TMR_GET" })
        assertTrue(c.state.timerRunning)
    }

    @Test fun lostRandomAckDoesNotReroll() {
        val h = virtual()
        val c = h.controller()
        h.dropNextReplies = 1
        val before = h.sent.size
        c.randomSettings()
        h.advanceBy(1600)
        assertEquals(1, h.sent.drop(before).count { it.second == "RND_1" })
        assertTrue(h.sent.drop(before).any { it.second.startsWith("GET ") })
    }

    @Test fun endpointChangeIgnoresOldSourceWhileAwaitingNewLamp() {
        val c = LampController(CommandQueue { })
        c.connect("127.0.0.1", 8898)
        c.tick()
        c.connect("127.0.0.1", 8899)
        c.tick()
        c.onPacketFrom(status, "127.0.0.1", 8898)
        c.onPacketFrom(status, "127.0.0.2", 8899)
        assertEquals(ConnectionState.CONNECTING, c.state.connection)
        c.onPacketFrom(status, "127.0.0.1", 8899)
        assertEquals(ConnectionState.ONLINE, c.state.connection)
    }

    @Test fun duplicatePartialSetsDoNotHideExhaustedRead() {
        val q = CommandQueue { }
        var failures = 0
        q.enqueue(LampCommand("SETS2", Expectation.Sets, onFailure = { failures++ }))
        q.tick(0)
        for (now in 100L..1800L step 100L) {
            q.onPacket("0;9;207;26", now)
            q.tick(now)
        }
        assertEquals(1, failures)
        assertTrue(q.isIdle)
    }

    @Test fun longRunningTrafficRetainsOnlyBoundedDiagnostics() {
        val q = CommandQueue { }
        repeat(800) { n ->
            q.enqueue(LampCommand("GET $n", Expectation.Curr))
            q.tick(2000L + n)
            assertTrue(q.onPacket(status, 2000L + n))
        }
        assertTrue(q.sentLog.size in 1..256)
        assertEquals("GET 799", q.sentLog.last())
    }

    @Test fun aPowerReplyThatOnlyCancelledSunriseMustNotCauseASecondPress() {
        val out = mutableListOf<String>()
        var elapsed = 0L
        val c = LampController(CommandQueue { out.add(it) }, clock = { elapsed }, monotonicMs = { elapsed })
        c.foreground = false
        c.connect("127.0.0.1")
        c.tick()
        c.onPacket(status)
        c.setPower(true)
        c.tick()
        c.onPacket(status) // A real CURR, but power is still off.
        elapsed = 500
        c.tick()
        c.tick()
        assertEquals(1, out.count { it == "P_ON" })
        assertEquals(2, out.count { it.startsWith("GET ") })
        assertFalse(c.state.on)
    }

    @Test fun rejectsOutOfRangeDiscoveryWhileRetainingOptionalName() {
        for (invalid in listOf("IP 256.1.2.3:8888", "IP 1.2.3.4:0", "IP 1.2.3.4:notaport", "IP 1.2.3.4:65536")) {
            assertNull(Protocol.parseDiscover(invalid))
        }
        assertEquals("лампа", Protocol.parseDiscover("IP 192.168.1.55:8899:лампа")!!.name)
    }
}
