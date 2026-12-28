package lamp.app

import lamp.core.protocol.ColorOrder
import lamp.core.protocol.Commands
import org.junit.Assert.*
import org.junit.Test

class DrawingStreamTest {
    private val order = ColorOrder.RBG
    private val sent = mutableListOf<String>()
    private val packets = ArrayDeque<(Boolean) -> Unit>()
    private val errors = mutableListOf<String>()
    private val results = mutableListOf<Boolean>()
    private val progress = mutableListOf<Int>()
    private var opened = false
    private var drops = 0
    private fun journal() = DrawingExitJournal(emptySet()) { true }
    private val stream = DrawingStream({ _, label, ack -> sent.add(label); packets.addLast(ack) },
        { drops++ }, { ack -> sent.add("OFF"); packets.addLast(ack) }, { errors.add(it) }, { opened = it }, journal()).also { it.bindEndpoint("lamp:8888") }
    private fun reply(ok: Boolean = true) = packets.removeFirst()(ok)
    private fun open() { stream.enter(); reply(); assertTrue(opened) }
    private fun frame(points: List<DrawingStream.Pixel>, clear: Boolean = true) =
        stream.frame(points, order, clear, { progress.add(it) }, { results.add(it) })

    @Test fun cancelledColorAckCannotEnqueueOldPixelInNewSession() {
        open()
        stream.stroke(1, 2, 0x123456, order)
        stream.leave()
        stream.enter()
        stream.stroke(3, 4, 0xFFFFFF, order)
        reply() // COL from first session
        assertFalse(sent.contains("DRW"))
        reply(); reply(); reply(); reply()
        assertEquals(listOf("DRAWON","COL","OFF","DRAWON","COL","DRW"), sent)
        assertEquals(1, drops)
    }

    @Test fun delayedDrawOnCannotRestorePaintingAfterLeave() {
        stream.enter(); stream.stroke(0,0,1,order); stream.leave()
        reply(); reply()
        assertFalse(opened)
        assertEquals(listOf("DRAWON","OFF"), sent)
    }

    @Test fun failedOffRetriesAndSwitchWaitsForAcknowledgement() {
        open(); stream.leave(); reply(false)
        var changed = false
        stream.beforeSwitch { changed = true }
        assertFalse(changed)
        reply()
        assertTrue(changed)
        assertEquals(listOf("DRAWON","OFF","OFF"), sent)
    }

    @Test fun reentryWaitsForOffAndIsCancelledIfOffFails() {
        open(); stream.leave(); stream.enter()
        assertEquals(listOf("DRAWON","OFF"),sent)
        frame(emptyList())
        reply(false)
        assertEquals(listOf(false),results); assertFalse(opened)
        assertEquals(listOf("DRAWON","OFF"),sent)
        stream.enter(); reply(); reply()
        assertTrue(opened); assertEquals(listOf("DRAWON","OFF","OFF","DRAWON"),sent)
    }

    @Test fun rejectedDrawOnCancelsWaitingTransferWithoutAnyPixels() {
        stream.enter(); frame(listOf(DrawingStream.Pixel(2,2,10))); reply(false)
        assertFalse(opened); assertEquals(listOf(false),results); assertTrue(progress.isEmpty())
        assertEquals(listOf("DRAWON","OFF"),sent)
    }

    @Test fun emptyFrameRequiresConfirmedClear() {
        open(); assertTrue(frame(emptyList()))
        assertEquals("CLR",sent.last()); assertTrue(progress.isEmpty()); assertTrue(results.isEmpty())
        reply()
        assertEquals(listOf(true),results); assertEquals(listOf(100),progress)
    }

    @Test fun clearFailureOrExitIsNotSuccessAndTransferCanRetry() {
        open(); frame(emptyList()); reply(false); assertFalse(100 in progress)
        frame(emptyList()); stream.leave(); reply(); reply()
        assertEquals(listOf(false,false),results)
        open(); frame(emptyList()); reply(); assertEquals(listOf(false,false,true),results)
    }

    @Test fun interactiveAndBatchNeverInterleaveColorPixelPairs() {
        open(); stream.stroke(1,1,0xFF0000,order)
        frame(listOf(DrawingStream.Pixel(2,2,0x0000FF))); stream.stroke(3,3,1,order)
        assertEquals(listOf("DRAWON","COL"),sent)
        repeat(7) { reply() }
        assertEquals(listOf("DRAWON","COL","DRW","CLR","COL","DRW","COL","DRW"),sent)
        assertEquals(listOf(true),results)
    }

    @Test fun lostPixelReplaysWholeColorPixelPairAndOnlyOnce() {
        open(); frame(listOf(DrawingStream.Pixel(1,2,42)))
        reply(); reply(); reply(false); reply(); reply(false)
        assertEquals(listOf("DRAWON","CLR","COL","DRW","COL","DRW"),sent)
        assertEquals(listOf(false),results); assertFalse(100 in progress)
    }

    @Test fun failedColorNeverSendsStalePixelOrReportsFullProgress() {
        open(); frame(listOf(DrawingStream.Pixel(1,2,42)))
        reply(); reply(false); reply(false)
        assertFalse("DRW" in sent); assertEquals(listOf(false),results); assertFalse(100 in progress)
    }

    @Test fun calibrationCompletesOnlyOnNinthConfirmedPixel() {
        open()
        val square = (6..8).flatMap { y -> (6..8).map { x -> DrawingStream.Pixel(x,y,0x00FF00) } }
        frame(square,false)
        repeat(17) { reply() }
        assertTrue(results.isEmpty()); assertFalse(100 in progress)
        reply()
        assertEquals(listOf(true),results); assertEquals(9,sent.count { it=="DRW" })
    }

    @Test fun calibrationRestoresOnlyNineLocalPixelsIncludingBlackWithoutClearingOtherCells() {
        val cmds = mutableListOf<String>()
        val wire = ArrayDeque<(Boolean) -> Unit>()
        val painter = DrawingStream({ cmd,_,ack -> cmds+=cmd;wire+=ack },{},{},{},{},journal()).also { it.bindEndpoint("lamp:8888") }
        painter.enter(); wire.removeFirst()(true)
        val document = List(256) { if (it == 6*16+6) 0xC0FFEE else 0 }
        assertTrue(painter.restoreCenter(document, order) { results.add(it) })
        repeat(18) { wire.removeFirst()(true) }
        val expected = mutableListOf(Commands.drawOn())
        for (y in 6..8) for (x in 6..8) {
            val c = document[y*16+x]
            expected += Commands.color(c ushr 16 and 255,c ushr 8 and 255,c and 255,order)
            expected += Commands.pixel(x,y)
        }
        assertEquals(expected,cmds); assertEquals(listOf(true),results)
    }

    @Test fun offlineFrameDoesNotReserveBatchOrReportSuccess() {
        assertFalse(frame(emptyList())); assertTrue(results.isEmpty())
        open(); assertTrue(frame(emptyList())); reply(); assertEquals(listOf(true),results)
    }
}
