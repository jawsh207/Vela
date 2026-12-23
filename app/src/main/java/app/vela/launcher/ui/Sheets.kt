/**
 * What the app drawer and the feed share as sheets that slide in over the home screen, the way
 * Loom's do: the phone's own dialog corners on the edge facing the home screen, and a backdrop the
 * home screen fades into behind them, so it doesn't show past the corners once they are open.
 */
package app.vela.launcher.ui

import android.content.Context
import android.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How round the drawer's and the feed's corners are: as round as this phone's own dialogs. */
@Composable
fun rememberSheetCorner(): Dp {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { dialogCorner(context) }
}

/**
 * Fills the space behind a sheet with [color], the more the further in the sheet is. [shown] runs
 * from 0 to 1 and is read only while drawing, so sliding never recomposes anything.
 */
fun Modifier.sheetBackdrop(color: Color, shown: () -> Float): Modifier =
    drawBehind { drawRect(color, alpha = shown().coerceIn(0f, 1f)) }

/**
 * The corner radius the phone maker gave dialogs. It's asked of the system's own theme, because
 * Vela's theme is plain Material, whose dialogs have nearly square corners.
 */
private fun dialogCorner(context: Context): Dp {
    val system = ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_DayNight)
    val attributes = system.obtainStyledAttributes(intArrayOf(android.R.attr.dialogCornerRadius))
    val density = context.resources.displayMetrics.density
    val radius = attributes.getDimension(0, FallbackCorner.value * density)
    attributes.recycle()
    return (radius / density).dp
}

/** Used if the system names no radius; the same as Loom's. */
private val FallbackCorner = 26.dp
