package lamp.core

import lamp.core.control.LampController
import lamp.core.queue.CommandQueue
import org.junit.Assert.*
import org.junit.Test

class DeferredDispatchTest {
    private class Rig {
        var now = 0L
        val wire = mutableListOf<String>()
        val jobs = ArrayDeque<() -> Boolean>()
        val queue = CommandQueue(deferredSend = true, send = ::handoff)
        val c = LampController(queue, clock = { now }, monotonicMs = { now })
        private fun handoff(text: String) {
            val ticket = checkNotNull(queue.dispatchTicket)
            jobs.addLast { c.dispatchIfCurrent(ticket) { wire.add(text) } }
        }
        fun packet(id: Int, speed: Int = 170) = "CURR $id 22 $speed 77 0 1 0 0 1"
        fun connect() {
            c.foreground = false
            c.connect("127.0.0.1")
            c.tick()
            assertTrue(jobs.removeFirst()())
            c.onPacket(packet(0))
        }
    }

    @Test fun foreignEffectRevokesRunnableBeforeItCanWriteToSocket() = with(Rig()) {
        connect()
        c.updateSpeed(199); c.commitSpeed()
        c.tick(); c.tick()
        val oldWrite = jobs.removeFirst()
        c.onPacket(packet(43))
        assertFalse(oldWrite())
        c.tick()
        val resync = jobs.removeFirst()
        assertTrue(resync())
        assertFalse("a dispatch ticket cannot transmit twice", resync())
        assertEquals(listOf("GET 0", "GET 0"), wire)
        assertEquals(43, c.state.currentEffectId)
    }

    @Test fun staleSameIdBeforePhysicalSelectionDoesNotFreeDependentReroll() = with(Rig()) {
        connect()
        c.selectEffect(42); c.randomSettings(); c.tick()
        val selection = jobs.removeFirst()
        c.onPacket(packet(42))
        c.tick()
        assertTrue(jobs.isEmpty())
        assertTrue(selection())
        c.onPacket(packet(42))
        assertTrue(jobs.removeFirst()())
        assertEquals(listOf("GET 0", "EFF42", "RND_1"), wire)
    }

    @Test fun endpointSwitchRevokesDeferredGlobalCommandToo() = with(Rig()) {
        connect()
        c.setButtonEnabled(false); c.tick()
        val button = jobs.removeFirst()
        c.connect("127.0.0.2")
        assertFalse(button())
        assertFalse(wire.contains("BTN OFF"))
    }

    @Test fun waitingSenderIsNotCountedAsReleasedDatagramOrPrematureRetry() = with(Rig()) {
        connect()
        c.updateSpeed(195); c.commitSpeed(); c.tick(); c.tick()
        val write = jobs.removeFirst()
        now += 650
        c.tick()
        assertTrue(jobs.isEmpty())
        assertEquals(1L, queue.totalTransmits) // only GET has crossed the transport boundary
        assertTrue(write())
        now += 399
        c.tick()
        assertTrue(jobs.isEmpty())
        now++
        c.tick()
        assertTrue(jobs.removeFirst()())
        assertEquals(listOf("GET 0", "SPD195", "SPD195"), wire)
    }

    @Test fun earlierSpeedAckCannotConsumeNewerCommittedSpeed() = with(Rig()) {
        connect()
        c.updateSpeed(181); c.commitSpeed(); c.tick(); c.tick()
        assertTrue(jobs.removeFirst()())
        c.updateSpeed(198); c.commitSpeed()
        now += 1800 // newer intent must survive even beyond the UI post-gesture grace.
        c.onPacket(packet(0, 181))
        assertEquals(198, c.state.effect.speed)
        c.tick(); c.tick()
        assertTrue(jobs.removeFirst()())
        c.onPacket(packet(0, 198))
        assertEquals(listOf("GET 0", "SPD181", "SPD198"), wire)
        assertEquals(198, c.confirmedSetting.speed)
    }
}
