package lamp.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockMovementTest {
    @Test fun tapCommitsTheChangedPositionImmediatelyAndOnlyOnce() {
        val movement = ClockMovement(4 to 0)
        val events = mutableListOf<String>()
        val move: (Int, Int) -> Unit = { x, y -> events.add("$x:$y") }
        val commit: () -> Unit = { events.add("commit") }
        movement.tap(4 to 0, 11 to 2, move, commit)
        movement.tap(11 to 2, 11 to 2, move, commit)
        movement.tap(11 to 2, null, move, commit)
        assertEquals(listOf("11:2", "commit"), events)
    }
}
