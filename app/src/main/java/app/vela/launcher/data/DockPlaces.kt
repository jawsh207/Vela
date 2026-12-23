/**
 * Where the dock's icons sit across its width, shared by drawing them and by working out where a
 * dragged icon would land.
 */
package app.vela.launcher.data

import kotlin.math.roundToInt

/**
 * The places of [count] dock icons in a dock [width] wide, the same width as the desktop above it.
 *
 * The first and last icons sit under the middle of the desktop's first and last columns, so both
 * have the same space at the sides, and the rest are spread evenly between them. When a dock holds
 * so many more icons than the desktop has columns that they would come closer than [closest], it
 * uses some of that space at the sides. All sizes are in one unit, whichever the caller works in.
 */
class DockPlaces(width: Float, val count: Int, columns: Int, gap: Float, closest: Float) {

    /** How far in from each side the outer icons' middles are. */
    val inset: Float

    /** From one icon's middle to the next. */
    val step: Float

    /** The room each icon is drawn in; no more than a desktop column, however far apart they are. */
    val slotWidth: Float

    init {
        fun column(of: Int) = (width - gap * (of - 1)) / of
        if (count <= 1) {
            inset = width / 2f
            step = width
            slotWidth = column(columns) + gap
        } else {
            val wanted = column(columns)
            // A grid as wide as the dock always has room, so the outer icons never go past its.
            val outer = minOf(wanted, maxOf(width - closest * (count - 1), minOf(wanted, column(count))))
            inset = outer / 2f
            step = (width - outer) / (count - 1)
            slotWidth = minOf(step, outer + gap)
        }
    }

    /** The middle of the icon at [place], from the dock's left edge. */
    fun center(place: Int): Float = inset + step * place

    /** The place nearest to [x], measured from the dock's left edge. */
    fun placeAt(x: Float): Int =
        if (step <= 0f || count == 0) 0 else ((x - inset) / step).roundToInt().coerceIn(0, count - 1)

    /** Where something dropped at [x] goes in between: 0 before the first icon, [count] after the last. */
    fun insertAt(x: Float): Int =
        if (step <= 0f || count == 0) 0 else ((x - inset) / step + 0.5f).roundToInt().coerceIn(0, count)
}
