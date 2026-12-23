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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * Long press and long-press drag for a hosted widget. Unlike [tileGestures] the press is left to the
 * widget at first: its taps, buttons and lists keep working, and a swipe that starts on it still
 * turns the page. Once the press has been held, the touch is the grid's alone, and the widget is told
 * its press was cancelled. Without that, letting go counted as a tap on the widget too, which opened
 * its app over the menu.
 */
@Composable
fun Modifier.widgetGestures(
    key: Any?,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (position: Offset, delta: Offset) -> Unit,
    onDragEnd: () -> Unit,
    dragThreshold: Dp = 6.dp,
): Modifier {
    val longPress = rememberUpdatedState(onLongPress)
    val dragStart = rememberUpdatedState(onDragStart)
    val drag = rememberUpdatedState(onDrag)
    val dragEnd = rememberUpdatedState(onDragEnd)
    return pointerInput(key) {
        val threshold = dragThreshold.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!awaitHold(down)) return@awaitEachGesture

            var moved = Offset.Zero
            var dragging = false
            var menuShown = false
            while (true) {
                val next = if (dragging || menuShown) {
                    Held(awaitClaimed(down.id))
                } else {
                    withTimeoutOrNull(MENU_DELAY_MILLIS) { Held(awaitClaimed(down.id)) }
                }
                if (next == null) {
                    // Held still: the menu opens under the finger, as it does for icons. Moving after
                    // that still picks the widget up, which closes the menu again.
                    menuShown = true
                    longPress.value()
                    continue
                }
                val change = next.change ?: break
                val delta = change.position - change.previousPosition
                if (dragging) {
                    drag.value(change.position, delta)
                } else {
                    moved += delta
                    if (moved.getDistance() > threshold) {
                        dragging = true
                        dragStart.value()
                        drag.value(change.position, moved)
                    }
                }
            }
            when {
                dragging -> dragEnd.value()
                !menuShown -> longPress.value()
            }
        }
    }
}

/**
 * Tap, or press and hold to pick something up at once and carry it: for the widget picker, where
 * nothing else belongs to a long press. Positions are inside this element. A swipe before the press
 * has been held is left to the list.
 */
@Composable
fun Modifier.pickUpGestures(
    key: Any?,
    onTap: () -> Unit,
    onPickUp: (Offset) -> Unit,
    onCarry: (Offset) -> Unit,
    onLetGo: () -> Unit,
): Modifier {
    val tap = rememberUpdatedState(onTap)
    val pickUp = rememberUpdatedState(onPickUp)
    val carry = rememberUpdatedState(onCarry)
    val letGo = rememberUpdatedState(onLetGo)
    return pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!awaitHold(down, onTap = { tap.value() })) return@awaitEachGesture
            pickUp.value(down.position)
            while (true) {
                val change = awaitClaimed(down.id) ?: break
                carry.value(change.position)
            }
            letGo.value()
        }
    }
}

/**
 * Waits for the press that began with [down] to be held for the long-press time. False when it was
 * lifted first (then [onTap] is called) or moved away, which a swipe does.
 */
private suspend fun AwaitPointerEventScope.awaitHold(down: PointerInputChange, onTap: () -> Unit = {}): Boolean {
    val slop = viewConfiguration.touchSlop
    val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var moved = Offset.Zero
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                onTap()
                break
            }
            moved += change.position - change.previousPosition
            if (moved.getDistance() > slop) break
        }
        true
    }
    return ended == null
}

/**
 * The next event of the finger [id], taken before anything inside this element sees it; null once it
 * is lifted. A consumed change still has its positions, so they can be read afterwards.
 */
private suspend fun AwaitPointerEventScope.awaitClaimed(id: PointerId): PointerInputChange? {
    val event = awaitPointerEvent(PointerEventPass.Initial)
    val change = event.changes.firstOrNull { it.id == id }
    event.changes.forEach { it.consume() }
    return change?.takeIf { it.pressed }
}

/** An event that came in time, told apart from none having come: [change] is null for a lift. */
private class Held(val change: PointerInputChange?)

/** How long a long press may stay still before its menu opens without waiting for the lift. */
private const val MENU_DELAY_MILLIS = 350L
