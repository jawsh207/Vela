/**
 * Tap, long press and long-press drag on one tile, owned by a single gesture so they don't fight.
 */
package app.vela.launcher.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
 * Moves before the long-press timeout are left unconsumed so a parent list or pager can scroll. From
 * then on the finger is the tile's alone; [onHeld] says so at that moment, for a parent that watches
 * touches before the tile does. Once the menu is open the finger does nothing more until it is lifted.
 *
 * Screen readers and switches don't touch, so the tap and the long press are also offered to them as
 * actions, under the tile's own text or [name] when it shows none.
 */
@Composable
fun Modifier.tileGestures(
    key: Any?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (position: Offset, delta: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onHeld: () -> Unit = {},
    dragThreshold: Dp = 6.dp,
    name: String? = null,
): Modifier {
    val held = rememberUpdatedState(onHeld)
    val tap = rememberUpdatedState(onTap)
    val longPress = rememberUpdatedState(onLongPress)
    val dragStart = rememberUpdatedState(onDragStart)
    val drag = rememberUpdatedState(onDrag)
    val dragEnd = rememberUpdatedState(onDragEnd)
    return semantics(mergeDescendants = true) {
        role = Role.Button
        if (name != null) contentDescription = name
        onClick {
            tap.value()
            true
        }
        onLongClick {
            longPress.value()
            true
        }
    }.pointerInput(key) {
    val threshold = dragThreshold.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()

        // How far the finger is from where it went down, not how far it has wandered in all: even a
        // finger held still trembles, and adding that up would pass for a swipe.
        var moved = Offset.Zero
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
                moved += change.position - change.previousPosition
                if (moved.getDistance() > slop) break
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

        held.value()
        // Staying still after the long press opens the menu without waiting for the lift; moving
        // first turns the same press into a drag.
        val pause = awaitMenuPause(down.id, threshold)
        if (pause !is MenuPause.Moved) {
            longPress.value()
            // The menu is open: what this finger still does mustn't scroll or swipe what is behind it.
            if (pause == MenuPause.Still) while (awaitClaimed(down.id) != null) Unit
            return@awaitEachGesture
        }
        dragStart.value()
        drag.value(pause.position, pause.by)
        while (true) {
            val change = awaitClaimed(down.id) ?: break
            drag.value(change.position, change.position - change.previousPosition)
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
 * its app over the menu. Screen readers are offered the long press as an action.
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
    return semantics {
        onLongClick {
            longPress.value()
            true
        }
    }.pointerInput(key) {
        val threshold = dragThreshold.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!awaitHold(down)) return@awaitEachGesture

            var moved = Offset.Zero
            var dragging = false
            when (val pause = awaitMenuPause(down.id, threshold)) {
                MenuPause.Lifted -> {
                    longPress.value()
                    return@awaitEachGesture
                }
                // Held still: the menu opens under the finger, as it does for icons. Moving after
                // that still picks the widget up, which closes the menu again.
                MenuPause.Still -> longPress.value()
                is MenuPause.Moved -> {
                    dragging = true
                    dragStart.value()
                    drag.value(pause.position, pause.by)
                }
            }
            while (true) {
                val change = awaitClaimed(down.id) ?: break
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
            if (dragging) dragEnd.value()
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

/** How the short pause between a long press and its menu ended; see [awaitMenuPause]. */
private sealed interface MenuPause {
    /** The finger stayed where it was: time for the menu. */
    data object Still : MenuPause

    /** The finger was lifted. */
    data object Lifted : MenuPause

    /** The finger moved away [by] this much, to [position]: a drag. */
    class Moved(val position: Offset, val by: Offset) : MenuPause
}

/**
 * Waits [MENU_DELAY_MILLIS] after a long press by the finger [id], or until it is lifted or is more
 * than [threshold] pixels from where it was. The time is one wait for the whole pause, never one for
 * each event: a touchscreen reports even a still finger many times a second, and a wait that starts
 * again each time never ends.
 */
private suspend fun AwaitPointerEventScope.awaitMenuPause(id: PointerId, threshold: Float): MenuPause =
    withTimeoutOrNull<MenuPause>(MENU_DELAY_MILLIS) {
        var by = Offset.Zero
        var end: MenuPause? = null
        while (end == null) {
            val change = awaitClaimed(id)
            if (change == null) {
                end = MenuPause.Lifted
            } else {
                by += change.position - change.previousPosition
                if (by.getDistance() > threshold) end = MenuPause.Moved(change.position, by)
            }
        }
        end
    } ?: MenuPause.Still

/** How long a long press may stay still before its menu opens without waiting for the lift. */
private const val MENU_DELAY_MILLIS = 350L
