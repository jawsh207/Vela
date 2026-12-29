/**
 * The home screen's own gestures: pulling in the feed and the drawer, changing pages, and swiping
 * down for notifications.
 */
package app.vela.launcher.ui

import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The home layer's gestures, handled by the *parent* so nothing is covered and children (dock
 * icons, the feed handle, app tiles) still get their taps:
 *
 * - drag right on the first page to pull the feed in, and swipe left or right elsewhere to change
 *   desktop pages;
 * - swipe up on the desktop to pull the app drawer in, the way the feed comes in;
 *   the dock is left out of it (see [dockTop]);
 * - swipe down anywhere to open the notification shade (needs the accessibility service);
 * - a swipe up or down on a list in a widget is left to the list (see [ownsVertical]).
 *
 * Both panels and the pages move one pixel for every pixel the finger moves: the feed's leading
 * edge follows a rightward drag, the drawer's top edge an upward one, and the pages a sideways one.
 * Letting go reports how fast the finger was moving, so a quick flick finishes a slide even when it
 * was short, and the slide carries on at the finger's speed instead of starting from rest.
 *
 * The gesture waits for touch slop and then commits to one axis, so a tap is never eaten as a
 * swipe, and a horizontal drag never turns into an accidental drawer opening.
 *
 * This deliberately does not rely on a left-edge strip: with gesture navigation the system claims
 * the screen edge for Back, so a drag from further in is the reliable way in.
 */
@Composable
fun Modifier.homeGestures(
    enabled: Boolean = true,
    /**
     * Whether a rightward drag pulls the feed in. False off the first page and while the feed is
     * turned off, where it belongs to the page pager instead.
     */
    feedAllowed: Boolean = true,
    drawerThreshold: Dp = 48.dp,
    /**
     * The dock's top edge in window coordinates. An upward swipe that starts at or below it belongs
     * to the dock, not to the drawer, so carrying a dock icon upwards never opens the drawer.
     */
    dockTop: Float? = null,
    onFeedProgress: (Float) -> Unit = {},
    /** The feed drag ended at this fraction open, with the finger moving at this many px/s. */
    onFeedSettle: (fraction: Float, velocityX: Float) -> Unit = { _, _ -> },
    /** The finger moved the drawer by this many vertical pixels, down positive, on this screen. */
    onDrawerDrag: (dropPx: Float, heightPx: Float) -> Unit = { _, _ -> },
    /** The drag is over: settle the drawer from wherever the finger left it, at this px/s. */
    onDrawerSettle: (velocityY: Float) -> Unit = {},
    /** The finger moved the pages sideways by this many pixels, right positive. */
    onPageDrag: (dx: Float) -> Unit = {},
    /** The page drag is over, the finger moving at this many px/s: settle on a page. */
    onPageSettle: (velocityX: Float) -> Unit = {},
    onSwipeDown: () -> Unit = {},
    /** Whether what is under the finger scrolls up and down itself; asked as a swipe begins. */
    ownsVertical: () -> Boolean = { false },
): Modifier {
    // The gesture goes on running while the screen redraws, so it has to look up what to call each
    // time: the ones it started with would still count the pages there were then.
    val onFeedProgressNow by rememberUpdatedState(onFeedProgress)
    val onFeedSettleNow by rememberUpdatedState(onFeedSettle)
    val onDrawerDragNow by rememberUpdatedState(onDrawerDrag)
    val onDrawerSettleNow by rememberUpdatedState(onDrawerSettle)
    val onPageDragNow by rememberUpdatedState(onPageDrag)
    val onPageSettleNow by rememberUpdatedState(onPageSettle)
    val onSwipeDownNow by rememberUpdatedState(onSwipeDown)
    val ownsVerticalNow by rememberUpdatedState(ownsVertical)
    return pointerInput(enabled, feedAllowed, drawerThreshold, dockTop) {
        if (!enabled) return@pointerInput

        val drawerPx = drawerThreshold.toPx()
        val dockPx = dockTop
        val slop = viewConfiguration.touchSlop

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            // A swipe that starts on the dock is the dock's; it must not open the drawer.
            val fromDock = dockPx != null && down.position.y >= dockPx

            var totalX = 0f
            var totalY = 0f
            var axis = AXIS_UNDECIDED
            var feedDistance = 0f
            // How far below its start the finger is, and whether that is the way it set off: pushing
            // the drawer back down must not count as a swipe down.
            var drop = 0f
            var setOffDown = false
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                // A tile (a smart folder's swipe up, a long-press drag) claimed this gesture first.
                if (change.isConsumed) break
                // Raw movement, never positionChange(): that helper reports nothing for a change
                // someone has consumed, so a distance read after a consume silently freezes at the
                // touch slop and its threshold can never be reached.
                val delta = change.position - change.previousPosition
                velocity.addPosition(change.uptimeMillis, change.position)

                when (axis) {
                    AXIS_UNDECIDED -> {
                        totalX += delta.x
                        totalY += delta.y
                        if (abs(totalX) > slop || abs(totalY) > slop) {
                            // Not consumed, so the list gets the swipe from this very movement on.
                            if (abs(totalX) <= abs(totalY) && ownsVerticalNow()) break
                            axis = when {
                                abs(totalX) <= abs(totalY) -> AXIS_DRAWER
                                // The feed comes in from the first page only; every other horizontal
                                // drag belongs to the page pager, so it is left unconsumed.
                                feedAllowed && totalX > 0 -> AXIS_FEED
                                else -> AXIS_PAGE
                            }
                            when (axis) {
                                AXIS_FEED -> feedDistance = totalX
                                AXIS_PAGE -> onPageDragNow(totalX)
                                AXIS_DRAWER -> {
                                    drop = totalY
                                    setOffDown = totalY > 0f
                                }
                                else -> Unit
                            }
                            change.consume()
                        }
                    }

                    AXIS_FEED -> {
                        feedDistance += delta.x
                        // One pixel of finger, one pixel of panel: the feed arrives at the pace of the
                        // drag rather than jumping a screen for a short flick.
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        onFeedProgressNow((feedDistance / width).coerceIn(0f, 1f))
                        change.consume()
                    }

                    AXIS_PAGE -> {
                        onPageDragNow(delta.x)
                        change.consume()
                    }

                    AXIS_DRAWER -> {
                        drop += delta.y
                        // The top edge sits exactly under the finger, so the drawer moves by the
                        // finger's own distance. This layer only says how far the finger went; where
                        // the drawer actually is lives in one place, the drawer's own slide.
                        if (!fromDock) onDrawerDragNow(delta.y, size.height.toFloat())
                        change.consume()
                    }
                }
            }

            val speed = runCatching { velocity.calculateVelocity() }.getOrDefault(Velocity.Zero)
            when (axis) {
                AXIS_FEED -> onFeedSettleNow(
                    (feedDistance / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f),
                    speed.x,
                )
                AXIS_PAGE -> onPageSettleNow(speed.x)
                AXIS_DRAWER -> if (!fromDock) {
                    // Whatever became of the drag, the drawer is settled from where the finger left
                    // it: let go, flicked, or handed to the notification shade in the middle. There is
                    // no path where a drag reports a position and never settles it.
                    onDrawerSettleNow(speed.y)
                    if (setOffDown && drop > drawerPx && speed.y >= 0f) onSwipeDownNow()
                }
            }
        }
    }
}

/**
 * Slides the open feed back out the way it came in: the page arrives from the left, so a leftward
 * drag on the panel itself follows the finger and letting go past [closeDistance] finishes the
 * close. Vertical drags belong to the feed's own scrolling and taps to its rows, so nothing is
 * claimed until the drag is clearly horizontal.
 */
fun Modifier.feedSlideToClose(
    enabled: Boolean,
    closeDistance: Dp = 96.dp,
    onProgress: (Float) -> Unit = {},
    /** Whether the feed should close, and how fast the finger was moving, in px/s. */
    onSettle: (close: Boolean, velocityX: Float) -> Unit = { _, _ -> },
): Modifier = pointerInput(enabled, closeDistance) {
    if (!enabled) return@pointerInput

    val closePx = closeDistance.toPx()
    val slop = viewConfiguration.touchSlop

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)

        var totalX = 0f
        var totalY = 0f
        var horizontal = false
        var decided = false
        val velocity = VelocityTracker()
        velocity.addPosition(down.uptimeMillis, down.position)

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!horizontal && decided) break
            // A child that owns the drag (the filter row's horizontal scroll) keeps it.
            if (change.isConsumed) break
            // Raw movement for the same reason as the home gestures: from a consumed change
            // positionChange() reports nothing and the close distance would stop growing.
            val delta = change.position - change.previousPosition
            velocity.addPosition(change.uptimeMillis, change.position)
            totalX += delta.x
            totalY += delta.y

            if (!decided && (abs(totalX) > slop || abs(totalY) > slop)) {
                decided = true
                horizontal = abs(totalX) > abs(totalY) && totalX < 0f
                if (!horizontal) break
            }

            if (horizontal) {
                val width = size.width.toFloat().coerceAtLeast(1f)
                onProgress((1f + totalX / width).coerceIn(0f, 1f))
                change.consume()
            }
        }

        if (horizontal) {
            val vx = runCatching { velocity.calculateVelocity().x }.getOrDefault(0f)
            // Far enough, or a quick flick back the way it came, closes it.
            onSettle(totalX < -closePx || vx < -FLING_VELOCITY, vx)
        }
    }
}

/** How far up a cover folder must be swiped before it opens. */
private val CoverFolderSwipeDistance = 48.dp

/**
 * Swipe up on a cover folder to open its contents. Shared by the desktop grid and the dock, so both
 * behave the same: only a prompt, clearly upward drag is the folder's. A downward or horizontal
 * one is left to whatever scrolls or pages, and a hold stays with the tile, so its long-press menu
 * and drag keep working.
 */
fun Modifier.coverFolderSwipe(
    key: Any?,
    onOpen: () -> Unit,
): Modifier = pointerInput(key) {
    val threshold = CoverFolderSwipeDistance.toPx()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        // Watched in the Initial pass, ahead of the home gesture layer, so an upward drag that
        // starts on the folder is the folder's and can never open the drawer instead.
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var up = 0f
        var claimed = false
        // A press that stays put belongs to the tile: waiting past the long-press timeout hands
        // the gesture to its menu or drag instead of opening the folder.
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: return@withTimeoutOrNull
                if (!change.pressed || change.isConsumed) return@withTimeoutOrNull
                // Raw movement, not positionChange(): once a change has been consumed that helper
                // reports nothing, which would freeze the distance at the touch slop.
                up -= (change.position - change.previousPosition).y
                if (up < -slop) return@withTimeoutOrNull
                if (up > slop) {
                    claimed = true
                    change.consume()
                    return@withTimeoutOrNull
                }
            }
        }
        if (!claimed) return@awaitEachGesture
        // The folder owns the rest of the drag, so the home gesture behind it cannot open the
        // drawer with the same swipe.
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            change.consume()
            up -= (change.position - change.previousPosition).y
        }
        if (up > threshold) onOpen()
    }
}

/** A flick at least this fast (px/s) finishes a slide whatever distance it covered. */
internal const val FLING_VELOCITY = 800f

private const val AXIS_UNDECIDED = 0
private const val AXIS_FEED = 1
private const val AXIS_DRAWER = 2
private const val AXIS_PAGE = 3
