package lamp.core

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.control.LampState
import lamp.core.emulator.Defaults
import lamp.core.emulator.LampStateMachine
import lamp.core.protocol.Protocol
import lamp.core.protocol.FavoritesState
import lamp.core.queue.CommandQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic virtual-time lamp: commands are processed synchronously, replies may be delayed or dropped. */
class VirtualLamp(var delayMs: Long = 0L, val machine: LampStateMachine = LampStateMachine(1)) {
    var now = 0L
    val sent = ArrayList<Pair<Long, String>>()
    private data class Scheduled(val at: Long, val text: String)
    private val replies = ArrayList<Scheduled>()
    var controller: LampController? = null
    var dropEveryNthReply = 0
    private var replyCounter = 0
    var dropNextReplies = 0
    var dropNextRequests = 0

    fun send(text: String) {
        sent.add(now to text)
        if (dropNextRequests > 0) { dropNextRequests--; return }
        val reply = machine.handle(text, now) ?: return
        schedule(reply)
        machine.extraDatagrams(reply).forEach { schedule(it) }
    }

    private fun schedule(text: String) {
        replyCounter++
        if (dropNextReplies > 0) { dropNextReplies--; return }
        if (dropEveryNthReply > 0 && replyCounter % dropEveryNthReply == 0) return
        replies.add(Scheduled(now + delayMs, text))
    }

    fun advanceBy(ms: Long) {
        val target = now + ms
        var t = now
        while (t < target) {
            val step = minOf(25L, target - t)
            t += step
            // deliver replies due up to t
            while (true) {
                val next = replies.filter { it.at <= t }.minByOrNull { it.at } ?: break
                replies.remove(next)
                now = next.at
                controller!!.onPacket(next.text, now)
            }
            now = t
            machine.tick(t)
            controller!!.tick()
        }
    }

    fun controller(): LampController = controller!!
}

class ControllerTest {
    private fun harness(delay: Long = 0L, machine: LampStateMachine = LampStateMachine(1)): VirtualLamp {
        val lamp = VirtualLamp(delay, machine)
        val queue = CommandQueue(timeoutMs = 400, maxAttempts = 3) { lamp.send(it) }
        val c = LampController(queue, clock = { lamp.now }, monotonicMs = { lamp.now })
        lamp.controller = c
        return lamp
    }

    @Test fun connectsAndGoesOnline() {
        val lamp = harness()
        lamp.controller().connect("127.0.0.1", 8888)
        assertEquals(ConnectionState.CONNECTING, lamp.controller().state.connection)
        lamp.advanceBy(50)
        assertEquals(ConnectionState.ONLINE, lamp.controller().state.connection)
        assertEquals("GET 0", lamp.sent.first().second)
        // polling continues every 2.5 s
        lamp.advanceBy(3000)
        assertTrue(lamp.sent.count { it.second.startsWith("GET ") } >= 2)
    }

    @Test fun goesOfflineCalmlyAndReconnects() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        assertEquals(ConnectionState.ONLINE, c.state.connection)
        lamp.dropEveryNthReply = 1 // lamp "disappears"
        lamp.advanceBy(3800) // next poll at 2.5 s fails 3 x 400 ms -> NO_LINK
        assertEquals(ConnectionState.NO_LINK, c.state.connection)
        lamp.dropEveryNthReply = 0
        lamp.advanceBy(2000) // retry every 1.5 s -> back online
        assertEquals(ConnectionState.ONLINE, c.state.connection)
    }

    @Test fun sliderDragTenSecondsDoesNotMoveOtherSlidersAndThrottlesBrightness() {
        val lamp = harness(delay = 0)
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.selectEffect(42)
        lamp.advanceBy(50)
        val start = c.state.effect
        assertEquals(Defaults.EFFECTS[42], start)

        val startTime = lamp.now
        var finalBri = start.brightness
        // drag for 10 seconds, 50 Hz updates, background polling runs in controller.tick()
        var step = 0
        while (lamp.now - startTime < 10_000) {
            step++
            finalBri = 22 + (step % 200)
            c.updateBrightness(finalBri)
            assertEquals(start.speed, c.state.effect.speed)
            assertEquals(start.scale, c.state.effect.scale)
            lamp.advanceBy(20)
            assertEquals(start.speed, c.state.effect.speed)
            assertEquals(start.scale, c.state.effect.scale)
        }
        c.commitBrightness()
        lamp.advanceBy(4000)
        assertEquals(finalBri, c.state.effect.brightness)
        assertEquals(start.speed, c.state.effect.speed)
        assertEquals(start.scale, c.state.effect.scale)
        // lamp truth
        assertEquals(finalBri, lamp.machine.modes[42].brightness)
        assertEquals(start.speed, lamp.machine.modes[42].speed)
        assertEquals(start.scale, lamp.machine.modes[42].scale)
        // brightness commands are throttled to <= 1 per 100 ms and only the latest value is sent
        val briCmds = lamp.sent.filter { it.second.startsWith("BRI") }
        assertTrue("too many BRI: ${briCmds.size}", briCmds.size <= 10_000 / 100 + 3)
        assertTrue(
            "BRI gaps: " + briCmds.zipWithNext().filter { (a, b) -> b.first - a.first < 100 && b.first != a.first }.take(2).joinToString { "${it.first.first}:${it.first.second}->${it.second.first}:${it.second.second}" } +
                " | window: " + lamp.sent.filter { it.first in 2380..2620 }.joinToString { "${it.first}:${it.second}" },
            briCmds.zipWithNext().all { (a, b) -> b.first - a.first >= 100 || b.first == a.first }
        )
        assertEquals("BRI$finalBri", briCmds.last().second)
        // background GET ran during the drag
        assertTrue(lamp.sent.count { it.second.startsWith("GET ") } >= 4)
    }

    @Test fun incomingCurrIsIgnoredWhileHeldAndFor1500MsAfterRelease() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.selectEffect(42)
        lamp.advanceBy(50)
        val old = c.state.effect
        c.updateBrightness(150)
        // stale CURR arriving while held must not move any slider
        c.onPacket("CURR 42 ${old.brightness} ${old.speed} ${old.scale} 1 1 0 0 1 10:00:00", lamp.now)
        assertEquals(150, c.state.effect.brightness)
        assertEquals(old.speed, c.state.effect.speed)
        assertEquals(old.scale, c.state.effect.scale)
        c.commitBrightness()
        val releasedAt = lamp.now
        // 1.4 s after release: still locked
        lamp.advanceBy(1400)
        c.onPacket("CURR 42 ${old.brightness} ${old.speed} ${old.scale} 1 1 0 0 1 10:00:00", lamp.now)
        assertEquals(150, c.state.effect.brightness)
        // after 1.5 s the lock is over and the lamp truth is reconciled field by field
        lamp.advanceBy(200)
        c.onPacket("CURR 42 ${old.brightness} ${old.speed} ${old.scale} 1 1 0 0 1 10:00:00", lamp.now)
        assertEquals(old.brightness, c.state.effect.brightness)
        assertEquals(old.speed, c.state.effect.speed)
        assertEquals(old.scale, c.state.effect.scale)
        assertTrue(lamp.now - releasedAt > 1500)
    }

    @Test fun foreignEffectCurrSwitchesScreenOnceAndStaleCurrAfterSelectIsIgnored() {
        val lamp = harness(delay = 300)
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(400)
        assertEquals(ConnectionState.ONLINE, c.state.connection)
        // external change (button / cycle)
        c.onPacket("CURR 42 22 225 1 1 1 0 0 1 12:00:00", lamp.now)
        assertEquals(42, c.state.currentEffectId)
        assertEquals(22, c.state.effect.brightness)
        assertEquals(225, c.state.effect.speed)
        assertEquals(1, c.state.effect.scale)
        lamp.advanceBy(100)
        // user selects effect 39; stale CURR for 42 arrives before the lamp confirms
        c.selectEffect(39)
        c.onPacket("CURR 42 22 225 1 1 1 0 0 1 12:00:00", lamp.now)
        assertEquals(39, c.state.currentEffectId)
        lamp.advanceBy(800)
        assertEquals(39, c.state.currentEffectId)
        assertEquals(Defaults.EFFECTS[39].speed, c.state.effect.speed)
    }

    @Test fun unconfirmedValueIsRevertedWithMessage() {
        val lamp = harness()
        val c = lamp.controller()
        val messages = ArrayList<String>()
        c.onMessage = { messages.add(it) }
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.selectEffect(42)
        lamp.advanceBy(50)
        val before = c.state.effect.brightness
        lamp.dropNextRequests = 3 // all three BRI attempts are lost on the way to the lamp
        c.updateBrightness(200)
        c.commitBrightness()
        lamp.advanceBy(2000)
        assertEquals(before, c.state.effect.brightness)
        assertTrue(messages.any { it.contains("яркость") })
        assertEquals(before, lamp.machine.modes[42].brightness)
    }

    @Test fun speedAndScaleAreSentOnlyOnRelease() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.selectEffect(42)
        lamp.advanceBy(50)
        val before = lamp.sent.size
        repeat(20) { i -> c.updateSpeed(100 + i); lamp.advanceBy(20) }
        assertTrue(lamp.sent.drop(before).none { it.second.startsWith("SPD") })
        assertEquals(119, c.state.effect.speed)
        c.commitSpeed()
        lamp.advanceBy(100)
        assertEquals(1, lamp.sent.drop(before).count { it.second.startsWith("SPD") })
        assertEquals("SPD119", lamp.sent.last { it.second.startsWith("SPD") }.second)
        lamp.advanceBy(500)
        assertEquals(119, lamp.machine.modes[42].speed)
    }

    @Test fun setsAreAccumulatedAcrossChunkedDatagrams() {
        val machine = LampStateMachine(3)
        machine.setsChunkSize = 7
        val lamp = harness(machine = machine)
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.refreshAllSettings()
        lamp.advanceBy(1500)
        assertEquals(87, c.state.allSettings.size)
        assertEquals(Defaults.EFFECTS[86], c.state.allSettings[86])
    }

    @Test fun powerAlarmTimerFavoritesButtonRoundTrip() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.setPower(true)
        lamp.advanceBy(100)
        assertTrue(c.state.on)
        assertTrue(lamp.machine.on)

        c.setAlarmOn(3)
        lamp.advanceBy(100)
        c.setAlarm(3, 7 * 60 + 25)
        lamp.advanceBy(100)
        assertNotNull(c.state.alarms)
        assertTrue(c.state.alarms!!.alarms[2].on)
        assertEquals(445, c.state.alarms!!.alarms[2].minutes)
        c.setAlarmOff(3)
        lamp.advanceBy(100)
        assertTrue(!c.state.alarms!!.alarms[2].on)
        assertEquals(445, c.state.alarms!!.alarms[2].minutes)
        c.setDawn(6)
        lamp.advanceBy(100)
        assertEquals(6, c.state.alarms!!.dawnOption)

        c.setTimer(600, 3)
        lamp.advanceBy(100)
        assertTrue(c.state.timer!!.running)
        assertTrue(c.state.timer!!.secondsLeft in 595..600)
        c.turnTimerOff()
        lamp.advanceBy(100)
        assertTrue(!c.state.timer!!.running)

        val flags = (0 until 87).map { it == 42 || it == 61 }
        c.setFavorites(FavoritesState(true, 120, 5, false, flags))
        lamp.advanceBy(100)
        assertEquals(120, c.state.favorites!!.intervalSec)
        assertEquals(flags, c.state.favorites!!.flags)

        c.setButtonEnabled(false)
        lamp.advanceBy(100)
        assertTrue(!c.state.buttonEnabled)
        assertTrue(!lamp.machine.buttonEnabled)

        // v2.87in1 does not have writable ticker storage, even for a short string.
        val previousText = lamp.machine.text
        val wireBeforeText = lamp.sent.size
        var accepted = false
        c.sendText("Привет") { accepted = true }
        lamp.advanceBy(100)
        assertEquals(previousText, lamp.machine.text)
        assertEquals(wireBeforeText, lamp.sent.size)
        assertTrue(!accepted)
        // service prefixes never reach the lamp
        val sentBefore = lamp.sent.size
        c.sendText("alarm4=07:00")
        lamp.advanceBy(100)
        assertEquals(sentBefore, lamp.sent.size)
    }

    @Test fun favoritesCycleSwitchesEffectExternally() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        c.setPower(true)
        c.selectEffect(1) // Firmware does not cycle from unstarred white (mode 0).
        lamp.advanceBy(100)
        val flags = (0 until 87).map { it == 42 || it == 61 }
        c.setFavorites(FavoritesState(true, 1, 0, false, flags))
        lamp.advanceBy(100)
        // lamp switches the effect by itself; the next poll delivers CURR with another id
        var switched = false
        repeat(60) {
            lamp.advanceBy(100)
            if (c.state.currentEffectId in setOf(42, 61)) switched = true
        }
        assertTrue(switched)
        // The lamp switches on its own every second, the app polls every 2.5 s: the state cannot equal the
        // live mode at every instant. The invariant is that the next poll makes the app follow the lamp.
        var followed = false
        for (i in 0 until 40) {
            if (c.state.currentEffectId == lamp.machine.currentMode) { followed = true; break }
            lamp.advanceBy(100)
        }
        assertTrue("app did not follow the lamp's own switch within 4 s", followed)
        assertTrue(c.state.currentEffectId == 42 || c.state.currentEffectId == 61)
    }

    @Test fun confirmedTimerCountsMonotonicallyAndChecksExpiryOnlyOnce() {
        var wall = 5_000L
        var mono = 0L
        val sent = mutableListOf<String>()
        val c = LampController(CommandQueue { sent.add(it) }, clock = { wall }, monotonicMs = { mono })
        c.foreground = false
        c.connect("127.0.0.1")
        c.tick()
        c.onPacket("CURR 0 9 207 26 1 1 0 0 1")
        c.setTimer(3, 2)
        c.tick()
        assertTrue(!c.state.timerRunning) // Not started until confirmed.
        c.onPacket("TMR 1 2 3")
        assertTrue(c.state.timerRunning)
        mono = 999
        wall += 60_000
        c.tick()
        assertEquals(3, c.state.timer!!.secondsLeft)
        mono = 1_000
        wall -= 120_000
        c.tick()
        assertEquals(2, c.state.timer!!.secondsLeft)

        c.refreshTimer()
        c.tick()
        c.onPacket("TMR 1 4 5") // An external adjustment re-anchors the countdown.
        mono = 5_999
        c.tick()
        assertEquals(1, c.state.timer!!.secondsLeft)
        mono = 6_000
        c.tick()
        c.tick()
        assertEquals(0, c.state.timer!!.secondsLeft)
        assertEquals("TMR_GET", sent.last())
        c.onPacket("TMR 1 4 0") // Drawing can defer shutdown even at zero.
        repeat(10) { c.tick() }
        assertTrue(c.state.timerRunning)
        assertEquals(2, sent.count { it == "TMR_GET" }) // Manual read + one expiry read.
        c.onPacket("CURR 0 9 207 26 0 1 0 0 1")
        assertTrue(!c.state.timerRunning && !c.state.timer!!.running)
    }

    @Test fun externalTimerIsReadAutomaticallyAndOldDeadlineDoesNotSurviveCancellationOrLampChange() {
        val sent = mutableListOf<String>()
        var mono = 0L
        val c = LampController(CommandQueue { sent.add(it) }, clock = { 0L }, monotonicMs = { mono })
        c.connect("127.0.0.1")
        c.tick()
        val active = "CURR 0 9 207 26 1 1 0 1 1"
        c.onPacket(active)
        c.onPacket(active)
        assertTrue(c.state.timerRunning && c.state.timer == null)
        c.tick()
        assertEquals(1, sent.count { it == "TMR_GET" })
        c.onPacket("TMR 1 1 12")
        mono = 2_000
        c.tick()
        assertEquals(10, c.state.timer!!.secondsLeft)
        c.onPacket("CURR 0 9 207 26 1 1 0 0 1")
        assertTrue(!c.state.timerRunning && !c.state.timer!!.running)
        assertEquals(0, c.state.timer!!.secondsLeft)
        mono = 20_000
        c.tick()
        c.tick()
        assertEquals(1, sent.count { it == "TMR_GET" })
        c.onPacket(active)
        c.tick()
        c.onPacket("TMR 1 1 15")
        c.connect("127.0.0.2")
        mono = 40_000
        c.tick()
        c.onPacket("CURR 0 9 207 26 1 1 0 0 1")
        c.tick()
        assertTrue(!c.state.timerRunning && c.state.timer == null)
        assertEquals(2, sent.count { it == "TMR_GET" })
    }

    @Test fun lostEffectSelectionNeverWritesToTheOldEffect() {
        val lamp = harness()
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(50)
        assertEquals(ConnectionState.ONLINE, c.state.connection)
        val before = lamp.machine.modes[0].speed
        lamp.dropNextReplies = 1000 // EFF42 is never acknowledged
        c.selectEffect(42)
        lamp.advanceBy(100)
        // The user drags speed and brightness while the selection is still unconfirmed.
        c.updateSpeed(120)
        c.commitSliders()
        c.updateBrightness(99)
        c.commitBrightness()
        lamp.advanceBy(2500) // EFF exhausts its attempts and fails
        assertTrue("writes leaked to the old effect: ${lamp.sent.map { it.second }}",
            !lamp.sent.any { it.second.startsWith("SPD") || it.second.startsWith("BRI") })
        assertEquals(0, c.state.currentEffectId)
        assertEquals(before, lamp.machine.modes[0].speed)
        assertEquals(before, c.state.effect.speed)
    }

    @Test fun pendingEditsAreSentOnlyAfterEffectConfirmation() {
        val lamp = harness(delay = 50)
        val c = lamp.controller()
        c.connect("127.0.0.1", 8888)
        lamp.advanceBy(200)
        c.selectEffect(42)
        lamp.advanceBy(10)
        c.updateSpeed(120)
        c.commitSliders()
        lamp.advanceBy(1000)
        val effAt = lamp.sent.indexOfFirst { it.second == "EFF42" }
        val spdAt = lamp.sent.indexOfFirst { it.second == "SPD120" }
        assertTrue("EFF must precede SPD: ${lamp.sent.map { it.second }}", effAt >= 0 && spdAt > effAt)
        assertEquals(120, lamp.machine.modes[42].speed)
    }
}
