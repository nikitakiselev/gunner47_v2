package lamp.core

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.protocol.EffectSetting
import lamp.core.queue.CommandQueue
import org.junit.Assert.*
import org.junit.Test

/** Review regressions: assert packets seen by the wire and the settings actually left on the lamp. */
class EffectOwnershipReviewTest {
    private fun connected(): VirtualLamp = VirtualLamp().apply {
        machine.modes[0] = EffectSetting(19, 201, 23) // reset as well as reroll would be observable
        machine.modes[42] = EffectSetting(22, 225, 77)
        controller = LampController(CommandQueue { send(it) }, clock = { now }, monotonicMs = { now })
        controller().foreground = false // a GET below is not a periodic poll
        controller().connect("127.0.0.1")
        advanceBy(100)
        assertEquals(ConnectionState.ONLINE, controller().state.connection)
        sent.clear()
    }

    private fun VirtualLamp.writes() = sent.map { it.second }.filterNot { it.startsWith("GET ") }

    @Test fun draggingSpeedDuringSelectionDoesNotOverwriteUntouchedLampScale() {
        val h = connected()
        val c = h.controller()
        h.delayMs = 150
        c.selectEffect(42)
        h.advanceBy(25) // EFF sent; response not delivered
        c.updateSpeed(220)
        h.advanceBy(175) // EFF acknowledged while still dragging
        c.commitSliders() // generic release is the production UI path
        h.advanceBy(700)
        assertEquals(listOf("EFF42", "SPD220"), h.writes())
        assertEquals(EffectSetting(22, 220, 77), h.machine.modes[42])
        assertEquals(h.machine.modes[42], c.state.effect)
    }

    private fun checkLostSelection(reset: Boolean) {
        val h = connected()
        val c = h.controller()
        val before = h.machine.modes[0]
        val notices = mutableListOf<String>()
        c.onMessage = { notices.add(it) }
        h.dropNextRequests = 3 // drop EFF, not its ACK: firmware really stays on effect 0
        c.selectEffect(42)
        h.advanceBy(25)
        if (reset) c.resetEffectToDefaults() else c.randomSettings()
        c.updateBrightness(111)
        c.commitBrightness()
        c.updateSpeed(219)
        c.updateScale(82)
        c.commitSliders()
        h.advanceBy(3000)
        assertEquals(listOf("EFF42", "EFF42", "EFF42"), h.writes())
        assertEquals(before, h.machine.modes[0])
        assertEquals(0, c.state.currentEffectId)
        assertTrue("selection failure must be visible", notices.isNotEmpty())
    }

    @Test fun lostSelectionCannotRerollPreviousEffect() = checkLostSelection(reset = false)
    @Test fun lostSelectionCannotResetPreviousEffect() = checkLostSelection(reset = true)

    @Test fun externalSwitchAfterFirstWriteStopsRetriesAndDiscardsQueuedOldEffectWrites() {
        val h = connected()
        val c = h.controller()
        c.selectEffect(42)
        h.advanceBy(100)
        val original43 = h.machine.modes[43]
        h.dropNextReplies = 1
        c.updateSpeed(199)
        c.commitSpeed()
        h.advanceBy(75)
        assertEquals(listOf("EFF42", "SPD199"), h.writes())
        assertEquals(199, h.machine.modes[42].speed) // the first datagram cannot be recalled
        c.updateScale(83)
        c.commitScale()
        h.advanceBy(25) // the second write is waiting behind the missing speed ACK
        val external = requireNotNull(h.machine.handle("EFF43", h.now)) // button/another client
        val boundary = h.sent.size
        c.onPacket(external, h.now)
        h.advanceBy(2600) // well past three retry deadlines
        val after = h.sent.drop(boundary).map { it.second }
        assertTrue("writes sent after foreign CURR: $after", after.none { it.startsWith("SPD") || it.startsWith("SCA") || it.startsWith("BRI") })
        assertTrue("missing explicit resync after external switch: $after", after.any { it.startsWith("GET ") })
        assertEquals(original43, h.machine.modes[43])
        assertEquals(43, c.state.currentEffectId)
        assertEquals(original43, c.state.effect)
    }

    @Test fun reorderedSameIdStatusBeforeEffReplyDoesNotInventExtraWrites() {
        val h = connected()
        val c = h.controller()
        h.delayMs = 150
        c.selectEffect(42)
        c.updateSpeed(219)
        c.commitSliders()
        val duplicate = "CURR 42 22 225 77 0 1 0 0 1"
        c.onPacket(duplicate, h.now) // EFF has not even left the queue yet
        h.advanceBy(25)
        assertEquals(listOf("EFF42"), h.writes())
        // Once EFF is on the wire the same-id datagram is indistinguishable from its reply.
        // The real delayed EFF response then arrives while the edit may already be in flight.
        c.onPacket(duplicate, h.now)
        h.advanceBy(800)
        assertEquals(listOf("EFF42", "SPD219"), h.writes())
        assertEquals(EffectSetting(22, 219, 77), h.machine.modes[42])
        assertEquals(h.machine.modes[42], c.state.effect)
    }

    private fun checkIndependentFields(useSets: Boolean) {
        val h = connected()
        val c = h.controller()
        c.selectEffect(42)
        h.advanceBy(100)
        h.sent.clear()
        c.updateSpeed(218)
        // A second client changes ONLY brightness and scale while speed is held.
        h.machine.modes[42] = EffectSetting(41, 225, 88)
        if (useSets) {
            c.refreshAllSettings()
            h.advanceBy(75)
        } else {
            c.onPacket(requireNotNull(h.machine.handle("GET", h.now)), h.now)
        }
        assertEquals(EffectSetting(41, 218, 88), c.state.effect)
        c.commitSliders()
        h.advanceBy(175)
        assertEquals(listOf("SPD218"), h.writes().filterNot { it == "SETS2" })
        assertEquals(EffectSetting(41, 218, 88), h.machine.modes[42])
    }

    @Test fun currMergesExternalScaleAndBrightnessWithoutLosingHeldSpeed() = checkIndependentFields(false)
    @Test fun settingsReadMergesExternalScaleAndBrightnessWithoutLosingHeldSpeed() = checkIndependentFields(true)
}
