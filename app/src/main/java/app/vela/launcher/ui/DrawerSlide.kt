/**
 * The app drawer's slide: how far it is open, which gestures move it, and how it settles open or
 * shut. Kept apart from the screen so the one rule for where the drawer is lives in one place.
 */
package app.vela.launcher.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How much of the drawer must still be showing for a downward pull to be forgiven as a nudge
 * rather than taken as a close: a couple of percent, so any deliberate drag closes it.
 */
private const val DrawerAtRestFraction = 0.98f

/**
 * The drawer's slide, held in one place: how much of it is on screen, 0 shut to 1 fully open, and
 * the one thing both gestures that move it write to.
 *
 * A finger moves it in pixels and this does the conversion, so neither gesture needs to know where
 * the other left off or carry a starting fraction of its own: every drag simply carries on from the
 * fraction the drawer already has, and every drag ends by settling it. That is what keeps an
 * interrupted or overlapping gesture from stranding the drawer part way.
 */
internal class DrawerSlide(private val scope: CoroutineScope) {
    /** 0 shut, 1 fully open. The only state that decides where the drawer is. */
    var fraction by mutableFloatStateOf(0f)
        private set

    /** True while the drawer is open or on its way open; false while it is on its way out. */
    var isOpen by mutableStateOf(false)
        private set

    /** True from a drag's first movement until that drag has settled the drawer. */
    private var dragging = false

    /** Where the drawer was when a finger took it: tells a nudge from a pull that caught a close. */
    private var dragStart = 0f
    private var job: Job? = null

    /** A finger moved the drawer by [dropPx] vertical pixels on a [heightPx] tall screen. */
    fun drag(dropPx: Float, heightPx: Float) {
        if (!dragging) {
            dragging = true
            dragStart = fraction
            // The finger owns the position now: stop the slide that was still running.
            job?.cancel()
        }
        fraction = (fraction - dropPx / heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    /** The finger left at [velocityY] px/s, downward positive: finish open or shut from here. */
    fun endDrag(velocityY: Float) {
        if (!dragging) return
        val from = fraction
        val keepOpen = when {
            // An open drawer stays unless it was pulled away or flicked down.
            isOpen -> from > DrawerAtRestFraction && velocityY < 900f
            // An opening gesture from shut needs a twelfth of the screen, as it always has.
            dragStart <= 0.002f -> from > 0.12f
            // A drag that caught the drawer on its way out opens it only by dragging it back up.
            else -> from > DrawerAtRestFraction || (from > dragStart && from > 0.12f)
        }
        settle(keepOpen)
    }

    /** Slide fully open from wherever it is. */
    fun open() = settle(true)

    /** Slide fully shut from wherever it is. */
    fun close() = settle(false)

    private fun settle(targetOpen: Boolean) {
        val from = fraction
        dragging = false
        isOpen = targetOpen
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = from,
                targetValue = if (targetOpen) 1f else 0f,
                animationSpec = if (targetOpen) {
                    // Critically damped: an overshoot would read as a bounce at the top of the slide.
                    spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    tween(220)
                },
            ) { value, _ -> fraction = value }
        }
    }
}
