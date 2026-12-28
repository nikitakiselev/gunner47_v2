package lamp.app

import org.junit.Assert.*
import org.junit.Test

class DrawingDurabilityTest {
    private val a = "192.0.2.1:8888"
    private val b = "192.0.2.1:8889"
    private var disk = emptySet<String>()
    private var writable = true

    private inner class Session {
        val wire = mutableListOf<String>()
        val marksAtSend = mutableListOf<Set<String>>()
        val replies = ArrayDeque<(Boolean) -> Unit>()
        val issues = mutableListOf<String>()
        var pending = emptySet<String>()
        private fun sent(cmd: String, ack: (Boolean) -> Unit) {
            wire += cmd
            marksAtSend += disk
            replies += ack
        }

        val stream = DrawingStream(
            send = { cmd, _, ack -> sent(cmd, ack) }, dropPending = {},
            sendOff = { ack -> sent("DRAWOFF", ack) }, failed = { issues += it },
            activeChanged = {}, journal = DrawingExitJournal(disk) { next ->
                if (writable) disk = next
                writable
            }, pendingChanged = { pending = it },
        )
        fun ack(ok: Boolean = true) = replies.removeFirst()(ok)
    }

    @Test fun crashBetweenSubmissionAndAcknowledgementRecoversOnlyTheOwedEndpoint() {
        val first = Session()
        first.stream.bindEndpoint(a)
        first.stream.enter()
        assertEquals(listOf(setOf(a)), first.marksAtSend)
        assertTrue(first.pending.isEmpty()) // active session, not an attempted exit

        val restarted = Session()
        restarted.stream.bindEndpoint(b)
        assertEquals(setOf(a), restarted.pending)
        restarted.stream.onConnect(); restarted.ack()
        assertEquals(setOf(a), disk)
        restarted.stream.bindEndpoint(a)
        restarted.stream.onConnect(); restarted.stream.enter(); restarted.stream.retryOff()
        // Initial safety or foreground notification cannot duplicate the pending OFF.
        assertEquals(listOf("DRAWOFF", "DRAWOFF"), restarted.wire)
        restarted.ack()
        assertEquals(listOf("DRAWOFF", "DRAWOFF", "DRAWON"), restarted.wire)
        assertEquals(setOf(a), restarted.marksAtSend.last())
        restarted.ack()
        restarted.stream.leave()
        assertEquals(setOf(a), restarted.pending)
        restarted.ack()
        assertTrue(disk.isEmpty()); assertTrue(restarted.pending.isEmpty())
    }

    @Test fun failedMarkCannotReachTransportAndAFailedClearStillBlocksReentry() {
        val s = Session()
        s.stream.bindEndpoint(a); writable = false; s.stream.enter()
        assertTrue(s.wire.isEmpty()); assertTrue(s.issues.isNotEmpty())
        writable = true; s.stream.enter(); s.ack()
        s.stream.leave(); s.stream.enter()
        writable = false; s.ack()
        assertEquals(listOf("DRAWON", "DRAWOFF"), s.wire)
        assertEquals(setOf(a), disk); assertEquals(setOf(a), s.pending)
        writable = true; s.stream.enter()
        assertEquals("DRAWOFF", s.wire.last())
        s.ack()
        assertEquals("DRAWON", s.wire.last())
    }

    @Test fun staleOffCallbackNeverClearsNewBindingEvenWhenAddressReturnsToSameKey() {
        val s = Session()
        s.stream.bindEndpoint(a); s.stream.enter(); s.ack()
        s.stream.beforeSwitch { s.stream.bindEndpoint(b); s.stream.onConnect() }
        val stale = s.replies.removeFirst()
        stale(false); s.ack()
        s.stream.bindEndpoint(a); s.stream.onConnect()
        stale(true)
        assertEquals(setOf(a), disk); assertEquals(setOf(a), s.pending)
        s.stream.enter()
        assertEquals("DRAWOFF", s.wire.last())
        s.ack(); assertEquals("DRAWON", s.wire.last())
    }

    @Test fun recoveryCannotInterruptCurrentDrawingOrEraseOtherLamps() {
        disk = setOf(a)
        val s = Session()
        s.stream.bindEndpoint(b)
        s.stream.enter(); s.ack(); s.stream.retryOff()
        assertEquals(listOf("DRAWON"), s.wire)
        assertEquals(setOf(a), s.pending); assertEquals(setOf(a,b), disk)
        s.stream.leave(); s.ack()
        assertEquals(setOf(a), disk); assertEquals(setOf(a), s.pending)
    }
}
