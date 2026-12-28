package lamp.emulator

import lamp.core.control.ConnectionState
import lamp.core.control.LampController
import lamp.core.control.LampState
import lamp.core.emulator.Defaults
import lamp.core.emulator.LampEmulatorServer
import lamp.core.emulator.LampStateMachine
import lamp.core.protocol.Commands
import lamp.core.protocol.EffectSetting
import lamp.core.protocol.Protocol
import lamp.core.queue.CommandQueue
import lamp.core.transport.UdpLampTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * End-to-end tests over real UDP loopback sockets: LampEmulatorServer <-> UdpLampTransport <-> CommandQueue <-> LampController.
 * The emulator binds port 0 (ephemeral), so every test gets its own port without races.
 */
class IntegrationTest {

    private class Harness(
        lossPercent: Double = 0.0,
        delayMs: Long = 0L,
        jitterMs: Long = 0L,
        seed: Long = 7L,
        maxAttempts: Int = 3,
        timeoutMs: Long = 400L,
    ) : Closeable {
        val machine = LampStateMachine(seed = seed)
        val emulator = LampEmulatorServer(
            bindHost = "127.0.0.1",
            port = 0,
            lossRate = lossPercent / 100.0,
            delayMs = delayMs,
            jitterMs = jitterMs,
            seed = seed,
            machine = machine,
        )
        val port: Int get() = emulator.localPort
        val sent = CopyOnWriteArrayList<String>()
        val briTimes = CopyOnWriteArrayList<Long>()
        val transport = UdpLampTransport()
        val queue: CommandQueue
        val controller: LampController

        @Volatile
        var latest: LampState = LampState()
        val tickCount = java.util.concurrent.atomic.AtomicLong()
        val tickErrors = CopyOnWriteArrayList<String>()
        private val ticker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "test-lamp-ticker").apply { isDaemon = true }
        }

        init {
            emulator.start()
            queue = CommandQueue(timeoutMs = timeoutMs, maxAttempts = maxAttempts) { text ->
                if (text.startsWith("BRI")) briTimes.add(System.nanoTime())
                sent.add(text)
                transport.send(text, "127.0.0.1", port)
            }
            controller = LampController(
                queue = queue,
                clock = { System.currentTimeMillis() },
                post = { it() },
            )
            controller.addListener { s -> latest = s }
            transport.startFrom(controller::onPacketFrom)
            ticker.scheduleWithFixedDelay({
                tickCount.incrementAndGet()
                try {
                    controller.tick()
                } catch (t: Throwable) {
                    tickErrors.add(t.toString())
                }
            }, 0, 25, TimeUnit.MILLISECONDS)
        }

        fun connectAndWaitOnline(timeoutMs: Long = 8000) {
            controller.connect("127.0.0.1", port)
            waitUntil(timeoutMs, "connection ONLINE") { latest.connection == ConnectionState.ONLINE }
        }

        fun waitUntil(timeoutMs: Long, what: String, cond: () -> Boolean) {
            val deadline = System.nanoTime() + timeoutMs * 1_000_000L
            while (System.nanoTime() < deadline) {
                if (cond()) return
                Thread.sleep(10)
            }
            if (!cond()) {
                val emuTail = emulator.log.takeLast(16).joinToString(" | ") { "${it.direction}:${if (it.dropped) "DROP:" else ""}${it.text.take(24)}" }
                val stacks = Thread.getAllStackTraces().entries
                    .filter { it.key.name.contains("ticker") || it.key.name.contains("lamp") }
                    .joinToString("\n") { (t, st) -> "${t.name} [${t.state}]: " + st.take(12).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } }
                throw AssertionError(
                    "Timed out after ${timeoutMs}ms waiting for $what; latest=$latest; " +
                        "inFlight=${queue.inFlight?.text}; sentTail=${sent.takeLast(12)}; " +
                        "ticks=$tickCount tickErrors=$tickErrors; " +
                        "emuTail=[$emuTail]; stacks:\n$stacks"
                )
            }
        }

        fun lampSetting(id: Int): EffectSetting {
            val m = machine.modes[id]
            return EffectSetting(m.brightness, m.speed, m.scale)
        }

        fun assertNoForbiddenSent() {
            val bad = sent.filter { it.startsWith("LIST3") || it.startsWith("GBR") }
            assertTrue("forbidden commands were sent: $bad", bad.isEmpty())
        }

        override fun close() {
            ticker.shutdownNow()
            try { transport.close() } catch (_: Throwable) {}
            try { emulator.close() } catch (_: Throwable) {}
        }
    }

    // (a) basic session: connect, GET/CURR, state matches, effect selection
    @Test
    fun basicSessionConnectGetAndSelectEffect() {
        Harness().use { h ->
            h.connectAndWaitOnline()
            assertTrue("GET must be sent on connect", h.sent.any { it.startsWith("GET ") })
            assertEquals(0, h.latest.currentEffectId)
            assertEquals(h.machine.currentMode, h.latest.currentEffectId)
            assertEquals(h.lampSetting(0), h.latest.effect)
            assertEquals(Defaults.EFFECTS[0], h.latest.effect)
            assertEquals(h.machine.on, h.latest.on)
            assertEquals(h.machine.buttonEnabled, h.latest.buttonEnabled)
            assertEquals(h.machine.timerRunning, h.latest.timerRunning)
            assertEquals(h.machine.wifiMode, h.latest.wifiMode)
            assertNotNull("CURR must carry lamp time", h.latest.lampTime)

            // selecting an effect: EFF42 -> CURR 42 bri spd sca ...
            h.controller.selectEffect(42)
            h.waitUntil(4000, "effect 42 selected and confirmed") {
                h.machine.currentMode == 42 && h.latest.currentEffectId == 42 &&
                    h.latest.effect == h.lampSetting(42) &&
                    h.queue.isIdle && !h.controller.isDragging
            }
            assertEquals(Defaults.EFFECTS[42], h.latest.effect)
            assertTrue("EFF42 must have been sent", h.sent.contains("EFF42"))
            assertEquals(ConnectionState.ONLINE, h.latest.connection)
            h.assertNoForbiddenSent()
        }
    }

    // Discovery must return the endpoint of this live server, including its ephemeral port.
    @Test
    fun discoveryBroadcastAnswersWithIpAndPort() {
        Harness().use { h ->
            val replies = CopyOnWriteArrayList<String>()
            val currents = CopyOnWriteArrayList<String>()
            UdpLampTransport().use { probe ->
                probe.start { text ->
                    if (text.startsWith("IP ")) replies.add(text)
                    if (text.startsWith("CURR ")) currents.add(text)
                }
                probe.broadcast(Commands.discover(), h.port)
                h.waitUntil(3000, "DISCOVER reply") { replies.isNotEmpty() }
                val d = requireNotNull(Protocol.parseDiscover(replies.first()))
                assertEquals("127.0.0.1", d.ip)
                assertEquals(h.port, d.port)
                probe.send("GET", d.ip, d.port)
                h.waitUntil(3000, "GET via advertised endpoint") { currents.isNotEmpty() }
                assertNotNull(Protocol.parseCurrent(currents.first()))
            }
            assertTrue("controller must not send discovery traffic", h.sent.isEmpty())
        }
    }

    @Test
    fun delayedReplyFromPreviouslySelectedLampDoesNotAcknowledgeTheNewEndpoint() {
        val lo = java.net.InetAddress.getByName("127.0.0.1")
        java.net.DatagramSocket(0, lo).use { old ->
            java.net.DatagramSocket(0, lo).use { next ->
                UdpLampTransport().use { transport ->
                    var selectedPort = old.localPort
                    val c = LampController(CommandQueue { transport.send(it, lo.hostAddress, selectedPort) })
                    val seen = java.util.concurrent.LinkedBlockingQueue<ConnectionState>()
                    transport.startFrom { raw, ip, port ->
                        c.onPacketFrom(raw, ip, port)
                        seen.add(c.state.connection)
                    }
                    fun getAndHold(socket: java.net.DatagramSocket): java.net.DatagramPacket {
                        selectedPort = socket.localPort
                        c.connect(lo.hostAddress, selectedPort)
                        c.tick()
                        val req = java.net.DatagramPacket(ByteArray(128), 128)
                        socket.soTimeout = 3000
                        socket.receive(req)
                        assertTrue(String(req.data, 0, req.length, Charsets.UTF_8).startsWith("GET "))
                        val bytes = "CURR 0 9 207 26 0 1 0 0 1".toByteArray()
                        return java.net.DatagramPacket(bytes, bytes.size, req.address, req.port)
                    }
                    val oldReply = getAndHold(old)
                    val nextReply = getAndHold(next)
                    old.send(oldReply)
                    assertEquals(ConnectionState.CONNECTING, seen.poll(3, TimeUnit.SECONDS))
                    next.send(nextReply)
                    assertEquals(ConnectionState.ONLINE, seen.poll(3, TimeUnit.SECONDS))
                }
            }
        }
    }

    // (b) protocol §4 stability: 10 real seconds of slider hold under 10% loss and 300 ms reply delay
    @Test
    fun sliderHoldTenSecondsNeverMovesOtherFieldsAndConvergesUnderLossAndDelay() {
        Harness(lossPercent = 10.0, delayMs = 300, seed = 20261227, maxAttempts = 3).use { h ->
            h.connectAndWaitOnline(12000)
            val c = h.controller

            c.selectEffect(42)
            h.waitUntil(6000, "effect 42 open and settled") {
                h.machine.currentMode == 42 && h.latest.currentEffectId == 42 &&
                    h.latest.effect == h.lampSetting(42) &&
                    h.queue.isIdle && !c.isDragging
            }
            val start = h.latest.effect
            assertEquals(Defaults.EFFECTS[42], start)
            assertEquals(start, h.lampSetting(42))
            val beforeDragLamp = h.lampSetting(42)

            val holding = AtomicBoolean(false)
            val violations = CopyOnWriteArrayList<String>()
            c.addListener { s ->
                if (holding.get()) {
                    if (s.currentEffectId != 42) violations.add("effect id moved to ${s.currentEffectId}")
                    if (s.effect.speed != start.speed) violations.add("speed moved ${start.speed} -> ${s.effect.speed}")
                    if (s.effect.scale != start.scale) violations.add("scale moved ${start.scale} -> ${s.effect.scale}")
                }
            }

            // Hold the brightness slider for 10 real seconds at ~50 ms cadence while tick() polls in background.
            val initialGets = h.sent.count { it.startsWith("GET ") }
            val holdStart = System.nanoTime()
            val holdNanos = 10_000_000_000L
            val ticksAtHoldStart = h.tickCount.get()
            var step = 0
            var lastLocal = start.brightness
            holding.set(true)
            try {
                while (System.nanoTime() - holdStart < holdNanos) {
                    step++
                    lastLocal = (start.brightness - 1 + step).coerceAtMost(255) // strictly increasing, unique per step
                    c.updateBrightness(lastLocal)
                    val now = h.latest
                    assertEquals("held brightness must equal last local value", lastLocal, now.effect.brightness)
                    assertEquals("speed must not move while held", start.speed, now.effect.speed)
                    assertEquals("scale must not move while held", start.scale, now.effect.scale)
                    Thread.sleep(50)
                    val after = h.latest
                    assertEquals("held brightness must stay at last local value", lastLocal, after.effect.brightness)
                    assertEquals("speed must not move while held", start.speed, after.effect.speed)
                    assertEquals("scale must not move while held", start.scale, after.effect.scale)
                }
            } finally {
                holding.set(false)
            }
            assertTrue("GET must physically poll during hold", h.sent.count { it.startsWith("GET ") } > initialGets)
            val finalBri = lastLocal
            val ticksDuringHold = h.tickCount.get() - ticksAtHoldStart
            c.commitBrightness()

            assertTrue("other fields moved during the 10 s hold: $violations", violations.isEmpty())
            assertTrue("controller tick loop must keep running during the hold (ticks=$ticksDuringHold)", ticksDuringHold >= 300)
            assertTrue("at least ~180 slider updates expected, got $step", step >= 150)

            // After release the lamp must converge to the held value; speed/scale must still be untouched.
            // Only one BRI is in flight and only the latest pending value waits for the queue (LampController.tick),
            // so even at 300 ms RTT + 10% loss the backlog is at most one packet: convergence within a few RTTs.
            h.waitUntil(5000, "lamp converged to held brightness $finalBri") {
                val m = h.machine.modes[42]
                m.brightness == finalBri && m.speed == start.speed && m.scale == start.scale &&
                    h.latest.effect == EffectSetting(finalBri, start.speed, start.scale) &&
                    h.queue.isIdle
            }
            val lampAfter = h.lampSetting(42)
            assertEquals("lamp brightness", finalBri, lampAfter.brightness)
            assertEquals("lamp speed equals pre-drag value", beforeDragLamp.speed, lampAfter.speed)
            assertEquals("lamp scale equals pre-drag value", beforeDragLamp.scale, lampAfter.scale)
            assertEquals("controller brightness", finalBri, h.latest.effect.brightness)
            assertEquals("controller speed", start.speed, h.latest.effect.speed)
            assertEquals("controller scale", start.scale, h.latest.effect.scale)

            assertTrue("brightness exceeded 10 Hz", h.briTimes.zipWithNext().all { (a, b) -> b - a >= 99_000_000L })
            assertEquals("last BRI sent must carry the held value", "BRI$finalBri", h.sent.last { it.startsWith("BRI") })
            assertTrue("expected BRI stream during hold", h.sent.count { it.startsWith("BRI") } >= 10)
            assertTrue("other fields moved: $violations", violations.isEmpty())
            h.assertNoForbiddenSent()
        }
    }

    // (c) command log over a broad session: never LIST3, never GBR
    @Test
    fun sessionNeverSendsList3OrGbr() {
        Harness().use { h ->
            h.connectAndWaitOnline()
            val c = h.controller
            c.selectEffect(42)
            h.waitUntil(3000, "effect 42") { h.latest.currentEffectId == 42 && h.machine.currentMode == 42 && h.queue.isIdle }

            c.updateBrightness(120); c.commitBrightness()
            c.updateSpeed(90); c.commitSpeed()
            c.updateScale(40); c.commitScale()
            h.waitUntil(3000, "effect parameters applied") {
                h.queue.isIdle && h.machine.modes[42].brightness == 120 &&
                    h.machine.modes[42].speed == 90 && h.machine.modes[42].scale == 40
            }

            c.setPower(true)
            c.refreshAllSettings()
            c.refreshAlarms()
            c.refreshTimer()
            c.refreshFavorites()
            c.resetEffectToDefaults()
            c.randomSettings()
            c.setButtonEnabled(false)
            val tickerTextBefore = h.machine.text
            val tickerAccepted = AtomicBoolean(false)
            c.sendText("Привет") { tickerAccepted.set(true) }
            c.sendEchoCommand(Commands.drawOn(), "DRAWON", onFailureMessage = "")
            c.sendEchoCommand(Commands.pixel(3, 4), "DRW", onFailureMessage = "")
            c.sendEchoCommand(Commands.drawOff(), "DRAWOFF", onFailureMessage = "")

            h.waitUntil(8000, "full session processed") {
                h.queue.isIdle && h.machine.on && !h.machine.buttonEnabled &&
                    h.machine.canvas[4][3][0] == 255 &&
                    !h.machine.painting && h.latest.allSettings.size == Protocol.EFFECT_COUNT &&
                    h.latest.alarms != null && h.latest.timer != null && h.latest.favorites != null
            }
            assertEquals(87, h.latest.allSettings.size)
            assertTrue(h.sent.any { it.startsWith("SETS2") })
            assertTrue(h.sent.contains("RND_0"))
            assertTrue(h.sent.contains("RND_1"))
            // The default firmware cannot safely accept text, even if it fits the byte limit.
            assertEquals("ticker must stay unchanged", tickerTextBefore, h.machine.text)
            assertFalse("no TXT packet may reach the transport", h.sent.any { it.startsWith("TXT-") })
            assertFalse("a blocked send must not be acknowledged", tickerAccepted.get())
            assertTrue("expected a real command log, got ${h.sent.size}", h.sent.size >= 15)
            val forbidden = h.sent.filter { it.startsWith("LIST3") || it.startsWith("GBR") }
            assertTrue("forbidden commands were sent: $forbidden", forbidden.isEmpty())
            assertEquals(ConnectionState.ONLINE, h.latest.connection)
        }
    }

    // (d) background: DRAWON -> app backgrounded -> DRAWOFF reaches the lamp, effect mode restored
    @Test
    fun backgroundSendsDrawOffAndReturnsToEffectMode() {
        Harness().use { h ->
            h.connectAndWaitOnline()
            val c = h.controller
            c.selectEffect(42)
            h.waitUntil(3000, "effect 42") { h.latest.currentEffectId == 42 && h.machine.currentMode == 42 && h.queue.isIdle }

            // AppViewModel.enterDrawing()
            c.sendEchoCommand(Commands.drawOn(), "DRAWON", onFailureMessage = "Лампа не ответила")
            h.waitUntil(3000, "DRAWON reached the lamp") { h.machine.painting && h.queue.isIdle }
            assertTrue(h.machine.painting)
            assertTrue(h.sent.contains("DRAWON"))
            c.sendEchoCommand(Commands.pixel(2, 5), "DRW", onFailureMessage = "")
            h.waitUntil(3000, "DRW reached the lamp") { h.machine.canvas[5][2][0] == 255 && h.queue.isIdle }

            // AppViewModel.onAppBackgrounded(): controller.foreground = false; exitDrawing() -> DRAWOFF
            c.foreground = false
            c.sendEchoCommand(Commands.drawOff(), "DRAWOFF", onFailureMessage = "")
            h.waitUntil(3000, "DRAWOFF reached the lamp") {
                !h.machine.painting && h.queue.isIdle && h.sent.contains("DRAWOFF")
            }
            assertFalse("lamp must leave drawing mode", h.machine.painting)
            assertEquals(ConnectionState.ONLINE, h.latest.connection)
            assertEquals("lamp must stay on the same effect", 42, h.machine.currentMode)
            assertEquals(42, h.latest.currentEffectId)
            assertEquals(h.lampSetting(42), h.latest.effect)

            // background polling stops while backgrounded (one full 2.5 s poll period with no GET)
            Thread.sleep(150)
            val getsBefore = h.sent.count { it.startsWith("GET ") }
            Thread.sleep(2700)
            assertEquals("no GET polling while backgrounded", getsBefore, h.sent.count { it.startsWith("GET ") })

            // and resumes in foreground
            c.foreground = true
            h.waitUntil(4000, "polling resumed in foreground") { h.sent.count { it.startsWith("GET ") } > getsBefore }
            h.assertNoForbiddenSent()
        }
    }
}
