/**
 * The bar across the top of the screen while something is being dragged, as in Loom: *Remove* on
 * one side and *Uninstall* on the other. Dropping on *Remove* takes the icon off the home screen,
 * out of the dock or out of its folder; dropping on *Uninstall* asks Android to uninstall the app.
 *
 * Every drag source (home tiles, the dock, the drawer, an open folder) tells [DropBarState] what it
 * carries and where the finger is, and asks it at the drop which target, if any, the finger is on.
 * The bar only shows the targets that make sense: an app in the drawer can't be removed from
 * anywhere, and an app built into the system can't be uninstalled.
 */
package app.vela.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.vela.launcher.R
import app.vela.launcher.data.AppEntry

/** What a drop on the bar does. */
enum class DropAction { REMOVE, UNINSTALL }

/** Where a dragged icon came from; the dock opens a gap only for home screen icons. */
enum class DragSource { HOME, DOCK, DRAWER, FOLDER }

/**
 * What is in the air: where it came from, the app (null for a folder, widget or pinned shortcut),
 * whether it can be removed from where it came from, and whether that app can be uninstalled.
 */
data class Carried(
    val source: DragSource,
    val app: AppEntry?,
    val removable: Boolean,
    val uninstallable: Boolean,
)

/** The drop bar's state, shared by every drag source; see the file description. */
@Stable
class DropBarState {
    /** What is being dragged, or null when nothing is. */
    var carried by mutableStateOf<Carried?>(null)
        private set

    /** The target under the finger, lit up while it is. */
    var hot by mutableStateOf<DropAction?>(null)
        private set

    /** The finger, in window coordinates, while something is carried. */
    var pointer by mutableStateOf<Offset?>(null)
        private set

    /** The bar's area in the window, measured when it is drawn. */
    internal var bounds: Rect = Rect.Zero

    /** Where Remove ends and Uninstall starts, when both are shown. */
    internal var split: Float = 0f

    /** A drag began: the bar shows the targets [what] allows. */
    fun start(what: Carried) {
        carried = what
        hot = null
        pointer = null
    }

    /** The finger moved to [point], in window coordinates. */
    fun track(point: Offset) {
        pointer = point
        hot = actionAt(point)
    }

    /** The target the finger is on at [point], if the bar is showing one there. */
    fun actionAt(point: Offset): DropAction? {
        val what = carried ?: return null
        if (bounds.height <= 0f || point.y > bounds.bottom) return null
        return when {
            what.removable && what.uninstallable -> if (point.x < split) DropAction.REMOVE else DropAction.UNINSTALL
            what.removable -> DropAction.REMOVE
            what.uninstallable -> DropAction.UNINSTALL
            else -> null
        }
    }

    /**
     * The drag ended at [point] (null when it was cut off): returns the target it was dropped on,
     * if any, and hides the bar.
     */
    fun finish(point: Offset?): DropAction? {
        val action = point?.let(::actionAt)
        carried = null
        hot = null
        pointer = null
        return action
    }
}

/** The bar itself, drawn across the top of the screen over everything else while [state] carries. */
@Composable
fun DropBar(state: DropBarState, modifier: Modifier = Modifier) {
    val carried = state.carried
    val showing = carried != null && (carried.removable || carried.uninstallable)
    // Kept while the bar slides away, so its targets don't vanish before it does.
    AnimatedVisibility(
        visible = showing,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier.zIndex(30f),
    ) {
        val what = carried ?: return@AnimatedVisibility
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .statusBarsPadding()
                .height(64.dp)
                .onGloballyPositioned { state.bounds = it.boundsInRoot() },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (what.removable) {
                    DropTarget(
                        icon = Icons.Rounded.Close,
                        label = stringResource(R.string.remove),
                        hot = state.hot == DropAction.REMOVE,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { state.split = it.boundsInRoot().right },
                    )
                }
                if (what.uninstallable) {
                    DropTarget(
                        icon = Icons.Rounded.Delete,
                        label = stringResource(R.string.uninstall),
                        hot = state.hot == DropAction.UNINSTALL,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** One target in the bar: an icon and its name, lit up in the error colour while the finger is on it. */
@Composable
private fun DropTarget(icon: ImageVector, label: String, hot: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxHeight()
            .background(
                if (hot) colors.error else Color.Transparent,
                RoundedCornerShape(24.dp),
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (hot) colors.onError else Color.White
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = tint, style = MaterialTheme.typography.titleSmall)
    }
}
