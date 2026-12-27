package lamp.app

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Transparent touch layer for the clock preview. Install with matchParentSize()
 * above SimPreview; the catalog still owns the encoding of the clock position.
 */
@Composable
fun ClockDragOverlay(
    x: Int,
    y: Int,
    onDragTo: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    onDragEnd: () -> Unit = {},
) {
    // LedMatrix's Canvas uses padding(10.dp), which is rounded per edge by layout.
    val inset = with(LocalDensity.current) { 10.dp.roundToPx() }
    val current = rememberUpdatedState(x to y)
    val callback = rememberUpdatedState(onDragTo)
    val finish = rememberUpdatedState(onDragEnd)
    val movement = remember { ClockMovement(x to y) }

    Box(
        modifier
            .pointerInput(inset) {
                detectTapGestures { position ->
                    movement.tap(current.value, clockCell(position, size, inset), callback.value, finish.value)
                }
            }
            .pointerInput(inset) {
                detectDragGestures(
                    onDragStart = { position ->
                        movement.begin(current.value)
                        clockCell(position, size, inset)?.let { movement.move(it, callback.value) }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        clockCell(change.position, size, inset)?.let { movement.move(it, callback.value) }
                    },
                    onDragEnd = { finish.value() },
                    onDragCancel = { finish.value() },
                )
            },
    )
}

private fun clockCell(position: Offset, bounds: IntSize, inset: Int): Pair<Int, Int>? {
    val usable = minOf(bounds.width, bounds.height).toFloat() - 2f * inset
    if (usable <= 0f) return null
    val cell = usable / 16f
    val ox = (bounds.width - usable) / 2f
    val oy = (bounds.height - usable) / 2f
    val column = ((position.x - ox) / cell).toInt().coerceIn(0, 15)
    val row = ((position.y - oy) / cell).toInt().coerceIn(0, 15)
    // firmware effects.ino:5515, CLOCK_BLINKING: HEIGHT - 13 gives three positions.
    return column to (15 - row).coerceIn(0, 2)
}

/** Deduplicate consecutive events within one gesture, even before recomposition. */
internal class ClockMovement(initial: Pair<Int, Int>) {
    private var last = initial

    fun begin(current: Pair<Int, Int>) {
        // Trust the current control position every gesture, including rejected moves.
        last = current
    }

    /** A tap is a complete operation, not a drag awaiting a later release. */
    fun tap(current: Pair<Int, Int>, cell: Pair<Int, Int>?, callback: (Int, Int) -> Unit, commit: () -> Unit) {
        begin(current)
        if (cell == null || cell == current) return
        move(cell, callback)
        commit()
    }

    fun move(cell: Pair<Int, Int>, callback: (Int, Int) -> Unit) {
        if (cell == last) return
        last = cell
        callback(cell.first, cell.second)
    }
}
