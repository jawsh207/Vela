/**
 * Carrying a home screen tile from one page to another.
 *
 * A tile is normally dragged inside its own page. Pages slide away and are cut off at the page's
 * edge, though, so once a page turns under a dragged tile, the tile's picture is drawn over the whole
 * home screen instead, here, while the tile itself stays behind, unseen, to go on receiving the
 * finger. The picture is a recording of the tile, which works for a widget too: a widget can't be on
 * screen twice.
 */
package app.vela.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import app.vela.launcher.data.HomeItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The home screen tile being dragged; see the file description. Offsets are in window coordinates. */
@Stable
class TileCarry(internal val picture: GraphicsLayer) {
    /** The dragged tile as it was picked up, or null when none is. */
    var item by mutableStateOf<HomeItem?>(null)
        private set

    /** Whether a page has turned under it, so it is drawn over the home screen. */
    var away by mutableStateOf(false)
        private set

    /** Whether the finger has let go of a tile that is [away], and it is gliding into its cell. */
    var landing by mutableStateOf(false)
        internal set

    /** The tile's top-left corner. */
    var corner by mutableStateOf(Offset.Zero)
        internal set

    /** The finger, or null until it has moved. */
    var finger by mutableStateOf<Offset?>(null)
        private set

    /** How big the tile is, in pixels. */
    internal var size: Size = Size.Zero
        private set

    /** A tile of [size] was picked up. */
    fun start(what: HomeItem, size: Size) {
        item = what
        this.size = size
        away = false
        landing = false
        finger = null
    }

    /**
     * The finger moved by [delta]. Until a page turns, the page knows best where the tile
     * ([cornerNow]) and the finger ([fingerNow]) are; after that its own place is off screen, and
     * they simply follow the finger.
     */
    fun moved(delta: Offset, cornerNow: Offset, fingerNow: Offset) {
        val last = finger
        if (away && last != null) {
            corner += delta
            finger = last + delta
        } else {
            corner = cornerNow
            finger = fingerNow
        }
    }

    /** A page is about to turn under it. */
    fun leavePage() {
        if (item != null) away = true
    }

    /** Whether [id] is the tile being dragged. */
    fun holds(id: String): Boolean = item?.id == id

    /** The drag is over, and the tile, if there still is one, is back in a page. */
    fun finish() {
        item = null
        away = false
        landing = false
        finger = null
    }
}

/** The home screen's one [TileCarry]. */
@Composable
fun rememberTileCarry(): TileCarry {
    val picture = rememberGraphicsLayer()
    return remember(picture) { TileCarry(picture) }
}

/** Draws the carried tile over the home screen, once a page has turned under it. */
@Composable
fun TileCarryPicture(carry: TileCarry, modifier: Modifier = Modifier) {
    if (!carry.away) return
    Canvas(modifier) {
        translate(carry.corner.x, carry.corner.y) {
            val grown = if (carry.landing) 1f else TileLift
            scale(grown, pivot = carry.size.center) {
                drawLayer(carry.picture)
            }
        }
    }
}

/**
 * Turns the page while something is held at a side of the screen. [side] is -1 at the left, 1 at the
 * right and 0 anywhere else; it is read as state, so the screen isn't redrawn while the finger moves.
 * [onTurn] is called just before each turn, and [onNewPage] when there is no page to turn to at the
 * right; it answers whether it has added one.
 */
@Composable
fun TurnPageAtEdge(
    pagerState: PagerState,
    side: () -> Int,
    onTurn: () -> Unit,
    onNewPage: () -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val newPageNow by rememberUpdatedState(onNewPage)
    val turnNow by rememberUpdatedState(onTurn)
    val held = side()
    LaunchedEffect(held) {
        if (held == 0) return@LaunchedEffect
        delay(FirstTurnMillis)
        while (true) {
            val target = pagerState.targetPage + held
            val added = target == pagerState.pageCount && newPageNow()
            if (target < 0 || (target >= pagerState.pageCount && !added)) break
            turnNow()
            // Apart from this effect, which ends when the finger leaves the edge: the page still
            // finishes turning then.
            scope.launch {
                // A page just added is there to scroll to from the next frame on.
                if (added) withFrameNanos {}
                pagerState.animateScrollToPage(target)
            }
            delay(NextTurnMillis)
        }
    }
}

/** How much a tile grows while it is dragged. */
internal const val TileLift = 1.06f

/** How long something is held at the edge before the page turns, and before it turns again. */
private const val FirstTurnMillis = 500L
private const val NextTurnMillis = 900L
