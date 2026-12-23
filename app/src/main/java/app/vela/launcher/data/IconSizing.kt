/**
 * How big app icons are: Loom's rule, so the same phone and grid give the same icons in both.
 *
 * Loom starts from the platform launcher's table of icon sizes for screens of different sizes and
 * blends the three nearest to this one. More columns (or dock icons) than that screen's own grid
 * shrink the icons to fit. The platform launcher then leaves a margin for a shadow inside that size,
 * so what is seen is a little smaller; Vela draws icons without the margin and takes it off here.
 *
 * The table is the platform launcher's (AOSP Launcher3, Apache 2.0; see NOTICE).
 */
package app.vela.launcher.data

import kotlin.math.hypot
import kotlin.math.pow

/**
 * The room a launcher has on this screen in dp, without the system's bars and camera cutout: the
 * smallest it gets however the phone is turned, which is what Loom measures. [shortSideDp] is the
 * screen's whole short side.
 */
data class ScreenRoom(val widthDp: Float, val heightDp: Float, val shortSideDp: Float)

/** Works out icon sizes for a screen and grid; see the file description. */
object IconSizing {

    /** One row of the table: a screen, the columns it is given and the icon size that suits it. */
    private class Screen(val widthDp: Float, val heightDp: Float, val columns: Int, val iconDp: Float)

    private val PHONES = listOf(
        Screen(200f, 200f, 2, 48f),
        Screen(200f, 300f, 2, 48f),
        Screen(255f, 300f, 3, 48f),
        Screen(255f, 400f, 3, 48f),
        Screen(275f, 420f, 4, 48f),
        Screen(255f, 450f, 4, 48f),
        Screen(296f, 491.33f, 4, 48f),
        Screen(359f, 567f, 4, 54f),
        Screen(335f, 567f, 4, 54f),
        Screen(367f, 838f, 4, 66f),
        // Listed twice in the platform's table too, so it counts twice in the blend.
        Screen(406f, 694f, 5, 56f),
        Screen(406f, 694f, 5, 56f),
        Screen(255f, 400f, 5, 48f),
    )

    private const val TABLET_SHORT_SIDE_DP = 600f
    private const val TABLET_ICON_DP = 60f
    private const val TABLET_COLUMNS = 6
    private const val TABLET_MARGIN_DP = 54f

    private const val NEAREST = 3
    private const val WEIGHT_POWER = 5

    /** How much of a column an icon may take, shadow margin included. */
    private const val COLUMN_SHARE = 0.78f

    private const val DRAWER_MARGIN_DP = 16f

    /** The part of the platform's icon size that is the icon itself rather than shadow margin. */
    private const val VISIBLE_SHARE = 0.92f

    /** Below this an icon is too small to tell or tap. */
    private const val SMALLEST_DP = 24f

    /** Icon sizes before fitting them to the chosen grid. */
    private class Base(val homeDp: Float, val drawerDp: Float, val columns: Int, val marginDp: Float)

    /** The home screen's icons, and the dock's, on a grid of [columns] with [dock] dock icons. */
    fun homeDp(room: ScreenRoom, columns: Int, dock: Int): Float {
        val base = baseFor(room)
        val most = maxOf(columns, dock)
        val width = room.shortSideDp - 2 * base.marginDp
        return VISIBLE_SHARE * if (most > base.columns) fitted(base.homeDp, width, most) else base.homeDp
    }

    /** The app drawer's icons with [columns] apps to a row. */
    fun drawerDp(room: ScreenRoom, columns: Int): Float {
        val base = baseFor(room)
        val width = room.shortSideDp - 2 * DRAWER_MARGIN_DP
        return VISIBLE_SHARE * if (columns > base.columns) fitted(base.drawerDp, width, columns) else base.drawerDp
    }

    /**
     * [iconDp], or less when a cell [cellDp] tall has no room for it above a name [labelDp] tall.
     * Only grids with a lot of rows, or a phone on its side, are that tight.
     */
    fun inCell(iconDp: Float, cellDp: Float, labelDp: Float): Float =
        minOf(iconDp, maxOf(SMALLEST_DP, cellDp - labelDp))

    private fun fitted(iconDp: Float, widthDp: Float, columns: Int): Float =
        minOf(iconDp, widthDp / columns * COLUMN_SHARE)

    private fun baseFor(room: ScreenRoom): Base {
        if (room.shortSideDp >= TABLET_SHORT_SIDE_DP) {
            return Base(TABLET_ICON_DP, TABLET_ICON_DP, TABLET_COLUMNS, TABLET_MARGIN_DP)
        }
        fun distance(screen: Screen) = hypot(room.widthDp - screen.widthDp, room.heightDp - screen.heightDp)
        val nearest = PHONES.sortedBy(::distance).take(NEAREST)
        val closest = nearest.first()
        if (distance(closest) == 0f) return Base(closest.iconDp, closest.iconDp, closest.columns, 0f)
        val weights = nearest.map { 1.0 / distance(it).toDouble().pow(WEIGHT_POWER) }
        val blended = (nearest.zip(weights).sumOf { (screen, weight) -> screen.iconDp * weight } / weights.sum()).toFloat()
        // The home screen never goes above the closest screen's size; the drawer keeps the blend.
        return Base(minOf(blended, closest.iconDp), blended, closest.columns, 0f)
    }
}
