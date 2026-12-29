/**
 * How many cells of the home screen a new widget takes: Loom's rule, kept apart from the screen so
 * it can be tested.
 */
package app.vela.launcher.data

import kotlin.math.ceil

/**
 * How many cells of [cellDp], with [gapDp] between them, something [sizeDp] long needs: at least one,
 * and no more than the [most] the grid has. All sizes are in dp.
 */
fun cellsFor(sizeDp: Float, cellDp: Float, gapDp: Float, most: Int): Int =
    ceil((sizeDp + gapDp) / (cellDp + gapDp)).toInt().coerceIn(1, most)

/**
 * The columns and rows a new widget takes. The size its app asks for in cells ([target]) counts when
 * the grid has that many and it isn't smaller than the widget can be made ([smallest]); an app that
 * doesn't ask gives 0. Otherwise it is the cells its size [needs].
 */
fun widgetCells(
    needs: Pair<Int, Int>,
    smallest: Pair<Int, Int>,
    target: Pair<Int, Int>,
    columns: Int,
    rows: Int,
): Pair<Int, Int> {
    val fits = target.first in smallest.first..columns && target.second in smallest.second..rows
    return if (fits) target else needs
}
