package lamp.emulator

import lamp.core.catalog.Catalog
import lamp.core.emulator.LampEmulatorServer
import lamp.core.emulator.LampStateMachine
import lamp.core.protocol.Commands
import lamp.core.protocol.FavoritesState
import lamp.core.protocol.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class EmulatorBehaviorTest {
    private fun LampStateMachine.readCurrent(at: Long = 0L) =
        requireNotNull(Protocol.parseCurrent(requireNotNull(handle("GET", at))))

    private fun onlyFavorite(id: Int) = Commands.favoritesSet(
        FavoritesState(true, 1, 0, false, List(Protocol.EFFECT_COUNT) { it == id })
    )

    @Test fun overdueTimerFiresOnceOnlyAfterDrawingEnds() {
        val lamp = LampStateMachine()
        lamp.handle("P_ON", 0)
        lamp.handle(Commands.timerSet(2, 1), 0)
        lamp.handle("DRAWON", 500)
        lamp.tick(2_000)
        lamp.tick(8_000)
        val during = lamp.readCurrent(8_000)
        assertTrue(during.on && during.timerRunning)
        lamp.handle("DRAWOFF", 8_001)
        lamp.tick(8_001)
        val after = lamp.readCurrent(8_001)
        assertFalse(after.on)
        assertFalse(after.timerRunning)
        lamp.tick(9_000)
        assertFalse(lamp.readCurrent(9_000).on)
    }

    @Test fun drawingDefersCycleAndRandomizationObeysCycleFlag() {
        val lamp = LampStateMachine(seed = 481)
        lamp.handle("P_ON", 0)
        lamp.handle("EFF7", 0)
        val saved = lamp.readCurrent()
        lamp.handle("EFF3", 0)
        assertEquals("RND_OFF", lamp.handle("RND_OFF", 0))
        lamp.handle(onlyFavorite(7), 0)
        lamp.tick(10)
        lamp.handle("DRAWON", 20)
        lamp.tick(2_010)
        assertEquals(3, lamp.readCurrent(2_010).effectId)
        lamp.handle("DRAWOFF", 2_011)
        lamp.tick(2_011)
        val off = lamp.readCurrent(2_011)
        assertEquals(7, off.effectId)
        assertEquals(saved.speed, off.speed)
        assertEquals(saved.scale, off.scale)
        assertEquals("RND_ON", lamp.handle("RND_ON", 2_012))
        lamp.tick(3_011)
        val on = lamp.readCurrent(3_011)
        assertEquals(7, on.effectId)
        assertTrue(on.speed != off.speed || on.scale != off.scale)
        assertEquals("RND_OFF", lamp.handle("RND_OFF", 3_012))
        lamp.tick(4_011)
        val disabled = lamp.readCurrent(4_011)
        assertEquals(on.speed, disabled.speed)
        assertEquals(on.scale, disabled.scale)
    }

    @Test fun randomOneShotIsSeededBoundedAndVisibleInGetEvenWithCycleDisabled() {
        fun sample(seed: Long): List<Pair<Int, Int>> {
            val lamp = LampStateMachine(seed)
            lamp.handle("RND_OFF", 0)
            return (0 until Protocol.EFFECT_COUNT).map { id ->
                lamp.handle(Commands.effect(id), 0)
                val old = lamp.readCurrent()
                assertEquals("RND_1", lamp.handle("RND_1", 0))
                val result = lamp.readCurrent()
                val spec = Catalog.byId.getValue(id)
                assertEquals(id, result.effectId)
                assertEquals(old.brightness, result.brightness)
                assertTrue(result.speed in spec.speedMin..spec.speedMax)
                // Noise plasma/rainbow presets can produce 20 + 9² = 101 even though the
                // manual scale slider stops at 100 (noiseEffects.ino). Keep every other bound.
                assertTrue(result.scale in spec.scaleMin..spec.scaleMax ||
                    (id in 6..7 && result.scale == 101))
                assertTrue(result.speed != old.speed || result.scale != old.scale)
                result.speed to result.scale
            }
        }
        val first = sample(481)
        assertEquals(first, sample(481))
        assertTrue(first != sample(482))
    }

    @Test fun wildcardBindAdvertisesReachableLoopbackAndPreservesName() {
        val lamp = LampStateMachine(effectNames = true).apply { lampName = "desk" }
        LampEmulatorServer(bindHost = "0.0.0.0", port = 0, machine = lamp).use { server ->
            server.start()
            DatagramSocket().use { client ->
                client.soTimeout = 3000
                fun request(text: String, ip: String, port: Int): String {
                    val bytes = text.toByteArray(Charsets.UTF_8)
                    client.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(ip), port))
                    val reply = DatagramPacket(ByteArray(1024), 1024)
                    client.receive(reply)
                    return String(reply.data, reply.offset, reply.length, Charsets.UTF_8)
                }
                val found = requireNotNull(Protocol.parseDiscover(request("DISCOVER", "127.0.0.1", server.localPort)))
                assertEquals("127.0.0.1", found.ip)
                assertEquals(server.localPort, found.port)
                assertEquals("desk", found.name)
                assertEquals(0, requireNotNull(Protocol.parseCurrent(request("GET", found.ip, found.port))).effectId)
            }
        }
    }
}
