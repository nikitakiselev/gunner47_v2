package lamp.app

import lamp.core.protocol.Commands
import lamp.core.queue.CommandQueue
import lamp.core.queue.Expectation
import lamp.core.queue.LampCommand
import org.junit.Assert.*
import org.junit.Test

/** Virtual wire: production drawing stream + production queue; only endpoint selection and time are driven here. */
class DrawingExitRegressionTest {
    private val a = "127.0.0.1:8899"
    private val b = "127.0.0.1:8900" // same address but a different lamp
    private var endpoint = a
    private var now = 0L
    private var drawingActive = false
    private val wire = mutableListOf<Pair<String,String>>()
    private val queue = CommandQueue { packet -> wire.add(endpoint to packet) }
    private fun echo(cmd: String, ack: (Boolean) -> Unit = {}) =
        LampCommand(cmd, Expectation.Echo(cmd), label = cmd,
            onSuccess = { ack(true) }, onFailure = { ack(false) })
    private val stream = DrawingStream(
        send = { cmd, _, ack -> queue.enqueue(echo(cmd, ack)) },
        dropPending = { queue.dropPending(setOf("DRAWON", "COL", "DRW", "CLR")); Unit },
        sendOff = { ack -> queue.enqueueFront(echo(Commands.drawOff(), ack)) },
        failed = {}, activeChanged = { drawingActive = it }, journal = DrawingExitJournal(emptySet()) { true },
    ).also { it.bindEndpoint(endpoint) }

    // Same lifecycle as AppViewModel.connectTo: bind destination, clear old link, then tracked safety OFF.
    private fun select(next: String) = stream.beforeSwitch {
        stream.bindEndpoint(next)
        endpoint = next
        queue.clear()
        stream.onConnect()
    }
    private fun tick() = queue.tick(now)
    private fun timeout() { now += queue.timeoutMs; tick() }
    private fun ack(cmd: String) { assertTrue("Expected an outstanding $cmd", queue.onPacket(cmd, now)) }

    @Test fun lostExitIsRetriedOnReturnBeforeDrawingCanResume() {
        stream.enter(); tick(); ack(Commands.drawOn())
        assertTrue(drawingActive)
        select(b); tick()
        repeat(3) { timeout() }
        assertEquals(listOf("DRAWON", "DRAWOFF", "DRAWOFF", "DRAWOFF"),
            wire.filter { it.first == a }.map { it.second })
        assertEquals(b, endpoint)
        ack(Commands.drawOff()) // B's own connection cleanup must not clear A's obligation

        select(a); tick()
        // Return safety packet and both ordinary queue retries are lost as well.
        repeat(3) { timeout() }
        val beforeForeground = wire.size
        stream.retryOff() // same lifecycle event as AppViewModel.onAppForegrounded
        stream.enter(); tick()
        assertEquals("No DRAWON may reach A before A acknowledges its overdue DRAWOFF",
            listOf(a to Commands.drawOff()), wire.drop(beforeForeground))
        assertFalse(drawingActive)
        ack(Commands.drawOff()); tick()
        assertEquals(a to Commands.drawOn(), wire.last())
        ack(Commands.drawOn()); assertTrue(drawingActive)
    }
}
