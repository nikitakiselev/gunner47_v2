package lamp.emulator

import lamp.core.emulator.LampEmulatorServer
import lamp.core.emulator.LampStateMachine
import lamp.core.protocol.Commands
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.Protocol
import org.junit.Assert.*
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FirmwareBehaviorTest {
    private fun favorites(saved: Boolean, vararg ids: Int) = Commands.favoritesSet(
        FavoritesState(true, 1, 0, saved, List(Protocol.EFFECT_COUNT) { it in ids })
    )
    private fun LampStateMachine.get(at: Long) =
        requireNotNull(Protocol.parseCurrent(requireNotNull(handle("GET", at))))

    @Test fun powerCommandsCancelTimerAndOnlyStopUnsavedCycle() {
        for (saved in listOf(false, true)) for (power in listOf(false, true)) {
            val m = LampStateMachine()
            m.handle("P_ON", 0)
            m.handle("EFF3", 0)
            m.handle(favorites(saved, 7), 0)
            m.tick(10)
            m.handle(Commands.timerSet(2, 1), 20)
            m.handle(if (power) "P_ON" else "P_OFF", 1000)
            assertFalse(m.get(1000).timerRunning)
            assertEquals(saved, m.favoritesRunning)
            if (!saved) assertEquals(0L, m.nextModeAt)
            m.tick(2020)
            assertEquals(power, m.get(2020).on)
        }
    }

    @Test fun timerExpiryRunsTheSamePowerTransitionOnce() {
        for (saved in listOf(true, false)) {
            val m = LampStateMachine()
            m.handle("P_ON", 0)
            m.handle(favorites(saved, 7), 0)
            m.handle(Commands.timerSet(2, 1), 0)
            m.tick(2000)
            assertFalse(m.get(2000).on)
            assertFalse(m.get(2000).timerRunning)
            assertEquals(saved, m.favoritesRunning)
            m.tick(5000)
            assertFalse(m.get(5000).on)
        }
    }

    @Test fun unstarredWhiteDoesNotArmOrConsumeCycleWhileStarredWhiteDoes() {
        val m = LampStateMachine(seed = 7)
        m.handle("P_ON", 0)
        m.handle(favorites(false, 7), 0)
        m.tick(1); m.tick(1001)
        assertEquals(0, m.get(1001).effectId)
        assertEquals(0L, m.nextModeAt)
        m.handle(favorites(false, 0), 1002)
        m.tick(1002)
        assertEquals(2002L, m.nextModeAt)
        m.tick(2002)
        assertEquals(3002L, m.nextModeAt)
        m.handle("EFF3", 2003)
        m.handle(favorites(false, 7), 2003)
        m.tick(3002)
        assertEquals(7, m.get(3002).effectId)
    }

    @Test fun randomPresetsRespectFirmwareHolesFixedFieldsAndCoupledFields() {
        val m = LampStateMachine(4321)
        for (id in listOf(0, 3, 6, 12, 19, 20, 21, 25, 48, 67, 69, 75, 78, 85)) {
            m.handle("EFF$id", 0)
            m.handle("BRI117", 0)
            if (id == 85) m.handle("SPD27", 0)
            repeat(80) {
                assertEquals("RND_1", m.handle("RND_1", 0))
                val v = m.get(0)
                assertEquals(117, v.brightness)
                assertEquals(id, v.effectId)
                val ok = when (id) {
                    0 -> v.scale in 11..93 && (v.speed - 1) % 16 == 0 && v.speed in 1..241
                    3 -> v.scale in (0..8).map { 30 + it * it } && v.speed in 20..60
                    6 -> v.scale in (0..9).map { 20 + it * it } && v.speed in 1..27
                    12 -> v.scale in 26..57 && (v.speed in 9..20 || v.speed in 136..147 || v.speed in setOf(127, 255))
                    19 -> (v.scale in 1..44 || v.scale in 56..100) && v.speed in 42..196
                    20 -> v.scale == 100 && v.speed in 1..255
                    21 -> v.scale == 1 && v.speed in 1..255
                    25 -> v.speed in 66..148 && v.scale in (if (v.speed % 2 == 1) 65..100 else 15..40)
                    48 -> (v.scale in 16..31 || v.scale == 48 || v.scale in 80..83) && v.speed in 185..224
                    67 -> v.scale in (0..8).map { 1 + it * it } && v.speed in 145..200
                    69 -> v.speed in 220..252 && v.speed % 2 == 0
                    75 -> v.scale in 1..255 && v.scale % 8 != 4 && v.speed in 165..240
                    78 -> v.speed in 175..213 && v.scale in (if (v.speed % 2 == 1) 50..100 else 50..73)
                    85 -> v.speed == 27 && (v.scale == 100 || v.scale in 7..92)
                    else -> false
                }
                assertTrue("effect=$id speed=${v.speed} scale=${v.scale}", ok)
            }
        }
    }

    @Test fun serverSchedulesRelativeTimersFromBootAndRetainsOnlyRecentExchanges() {
        val exchanges = 260
        val logged = CountDownLatch(exchanges * 2)
        val machine = LampStateMachine()
        LampEmulatorServer(machine = machine, onLog = { logged.countDown() }).use { server ->
            server.start()
            DatagramSocket().use { client ->
                client.soTimeout = 3000
                val endpoint = InetAddress.getByName("127.0.0.1")
                fun query(command: String): String {
                    val bytes = command.toByteArray()
                    client.send(DatagramPacket(bytes, bytes.size, endpoint, server.localPort))
                    val pkt = DatagramPacket(ByteArray(512), 512)
                    client.receive(pkt)
                    return String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
                }
                val started = System.nanoTime()
                assertTrue(query(Commands.timerSet(10, 1)).startsWith("TMR 1"))
                val elapsed = (System.nanoTime() - started) / 1_000_000
                // Relative to emulator boot, not host Unix epoch. Allow scheduling on a busy host.
                assertTrue(machine.timeToFire in 10_000L..(20_000L + elapsed))
                repeat(exchanges - 1) { assertTrue(query("GET").startsWith("CURR ")) }
                assertTrue(logged.await(3, TimeUnit.SECONDS))
                val snapshot = server.log
                assertEquals(512, snapshot.size)
                assertFalse(snapshot.any { it.text.startsWith("TMR") })
            }
        }
    }
}
