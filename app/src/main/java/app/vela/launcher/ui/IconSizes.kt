/**
 * This screen's icon sizes, measured the way Loom measures the screen and worked out by
 * [IconSizing].
 */
package app.vela.launcher.ui

import android.content.Context
import android.content.res.Resources
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.IconSizing
import app.vela.launcher.data.ScreenRoom

/** Icon sizes for the grid in use: [home] for the home screen, dock and folders, [drawer] for the app drawer. */
@Immutable
data class IconSizes(val home: Dp, val drawer: Dp)

/** The icon sizes for [grid] on this screen, worked out again when either changes. */
@Composable
fun rememberIconSizes(grid: GridConfig): IconSizes {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val room = remember(context, configuration) { screenRoom(context) }
    return remember(room, grid) {
        IconSizes(
            home = IconSizing.homeDp(room, grid.columns, grid.dock).dp,
            drawer = IconSizing.drawerDp(room, grid.drawerColumns).dp,
        )
    }
}

/**
 * The least room a launcher gets on this screen, upright or on its side. Android only tells the
 * insets for the way the phone is held now, so the bars' heights come from its own resources, as
 * they do in Loom; that way turning the phone doesn't change the icons' size.
 */
private fun screenRoom(context: Context): ScreenRoom {
    val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
    val density = context.resources.displayMetrics.density
    val short = minOf(metrics.bounds.width(), metrics.bounds.height())
    val long = maxOf(metrics.bounds.width(), metrics.bounds.height())
    val cutoutInsets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout())
    val cutout = maxOf(
        maxOf(cutoutInsets.left, cutoutInsets.right),
        maxOf(cutoutInsets.top, cutoutInsets.bottom),
    )

    val statusBar = systemPx("status_bar_height") ?: 0
    val uprightTop = maxOf(cutout, systemPx("status_bar_height_portrait") ?: statusBar)
    val sidewaysTop = systemPx("status_bar_height_landscape") ?: statusBar
    // With gestures the bar stays at the bottom; three buttons move to the side of a turned phone.
    val gestures = systemInt("config_navBarInteractionMode") == NAV_GESTURES
    val sidewaysBottom = if (gestures) systemPx("navigation_bar_height_landscape") ?: 0 else 0
    val sidewaysSide = if (gestures) 0 else systemPx("navigation_bar_width") ?: 0

    val width = minOf(short, short - sidewaysTop - sidewaysBottom)
    val height = minOf(
        long - uprightTop - (systemPx("navigation_bar_height") ?: 0),
        long - cutout - sidewaysSide,
    )
    return ScreenRoom(width / density, height / density, short / density)
}

private const val NAV_GESTURES = 2

private fun systemPx(name: String): Int? = systemResource(name, "dimen") { getDimensionPixelSize(it) }

private fun systemInt(name: String): Int? = systemResource(name, "integer") { getInteger(it) }

/** One of Android's own values, or null on a phone that doesn't have it. */
private fun systemResource(name: String, type: String, read: Resources.(Int) -> Int): Int? {
    val resources = Resources.getSystem()
    val id = resources.getIdentifier(name, type, "android")
    return if (id == 0) null else runCatching { resources.read(id) }.getOrNull()
}
