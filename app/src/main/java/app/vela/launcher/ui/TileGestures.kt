/**
 * Tap, long press and long-press drag on one tile, owned by a single gesture so they don't fight.
 */
package app.vela.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tap, long press and long-press drag on one tile.
 *
 * These cannot be stacked from separate modifiers: a click handler consumes the press, and
 * Compose's drag-after-long-press detector gives up on a consumed pointer, which is why a tile with
 * both a click and a drag never started dragging. Owning the whole gesture here also means a long
 * press without movement opens the tile's menu while the finger is still down, rather than waiting
 * for the lift.
 *
 * Moves before the long-press timeout are left unconsumed so a parent list or pager can scroll.
 */
@Composable
fun Modifier.tileGestures(
    key: Any?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (position: Offset, delta: Offset) -> Unit,
    onDragEnd: () -> Unit,
    dragThreshold: Dp = 6.dp,
): Modifier {
    val tap = rememberUpdatedState(onTap)
    val longPress = rememberUpdatedState(onLongPress)
    val dragStart = rememberUpdatedState(onDragStart)
    val drag = rememberUpdatedState(onDrag)
    val dragEnd = rememberUpdatedState(onDragEnd)
    return pointerInput(key) {
    val threshold = dragThreshold.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()

        var moved = 0f
        var lifted = false
        // Wait for either a lift (tap), movement (a scroll for the parent) or the long press.
        val earlyResult = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    lifted = true
                    break
                }
                moved += (change.position - change.previousPosition).getDistance()
                if (moved > slop) break
            }
            !lifted
        }

        if (earlyResult == false) {
            tap.value()
            return@awaitEachGesture
        }
        if (earlyResult == true) {
            // Swiped before the long press: leave the rest to whatever scrolls this content.
            return@awaitEachGesture
        }

        // A long press usually drifts a few pixels before it fires; measure the drag from here.
        moved = 0f
        var dragging = false
        // Staying still after the long press opens the menu without waiting for the lift; moving
        // first turns the same press into a drag.
        while (!dragging) {
            val event = withTimeoutOrNull(MENU_DELAY_MILLIS) { awaitPointerEvent() } ?: break
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            val delta = change.position - change.previousPosition
            moved += delta.getDistance()
            if (moved > threshold) {
                dragging = true
                change.consume()
                dragStart.value()
                drag.value(change.position, delta)
            }
        }
        if (!dragging) {
            longPress.value()
            return@awaitEachGesture
        }
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            // Measured before the change is claimed, never after: a consumed change carries no
            // usable movement, and reading it second is what freezes a drag mid-gesture.
            val delta = change.position - change.previousPosition
            change.consume()
            drag.value(change.position, delta)
        }
        dragEnd.value()
    }
    }
}

/**
 * Long press and long-press drag for a hosted widget. Unlike [tileGestures] the press is left
 * entirely to the widget: taps, buttons inside it keep working, and only a long press that turns
 * into movement is consumed by the grid. A long press without movement still opens the tile's menu.
 *
 * The finger may start moving before the long-press timeout; that movement is not thrown away. It
 * is carried into the drag, so pressing and dragging a widget feels the same as dragging an icon.
 * A widget that consumed a vertical movement (a list scrolling) keeps its gesture.
 */
@Composable
fun Modifier.widgetGestures(
    key: Any?,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (position: Offset, delta: Offset) -> Unit,
    onDragEnd: () -> Unit,
    dragThreshold: Dp = 4.dp,
): Modifier {
    val longPress = rememberUpdatedState(onLongPress)
    val dragStart = rememberUpdatedState(onDragStart)
    val drag = rememberUpdatedState(onDrag)
    val dragEnd = rememberUpdatedState(onDragEnd)
    return pointerInput(key) {
        val threshold = dragThreshold.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)

            var movedX = 0f
            var movedY = 0f
            var lifted = false
            var widgetScrolled = false
            var lastPosition = down.position

            val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        lifted = true
                        break
                    }
                    val delta = change.position - change.previousPosition
                    movedX += delta.x
                    movedY += delta.y
                    lastPosition = change.position
                    if (change.isConsumed && abs(movedY) > abs(movedX) &&
                        hypot(movedX, movedY) > slop
                    ) {
                        widgetScrolled = true
                        break
                    }
                }
                !lifted
            }

            if (widgetScrolled) return@awaitEachGesture
            // A tap belongs to the widget itself.
            if (held == false) return@awaitEachGesture

            var dragging = hypot(movedX, movedY) > threshold
            if (dragging) {
                dragStart.value()
                drag.value(lastPosition, Offset(movedX, movedY))
            }

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val delta = change.position - change.previousPosition
                if (!dragging) {
                    movedX += delta.x
                    movedY += delta.y
                    if (hypot(movedX, movedY) > threshold) {
                        dragging = true
                        dragStart.value()
                        drag.value(change.position, Offset(movedX, movedY))
                    }
                } else {
                    change.consume()
                    drag.value(change.position, delta)
                }
            }
            if (dragging) dragEnd.value() else longPress.value()
        }
    }
}

/** How long a long press may stay still before its menu opens without waiting for the lift. */
private const val MENU_DELAY_MILLIS = 350L
