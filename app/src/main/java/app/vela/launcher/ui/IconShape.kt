/**
 * The icon shape the user picked in system settings (Wallpaper & style → icon shape).
 *
 * Android exposes it as the mask of an AdaptiveIconDrawable: a fresh, unbound drawable's mask is
 * the same path (R.string.config_icon_mask) the system uses to crop every adaptive icon, in a
 * 100 x 100 viewport. We reuse it so an icon we rasterise ourselves, and the lettered fallback
 * for apps with no loadable icon, take exactly the shape the rest of the system uses.
 */
package app.vela.launcher.ui

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** The mask path the system is currently cropping adaptive icons with. */
fun systemIconMaskPath(): Path? = runCatching {
    AdaptiveIconDrawable(null, null).iconMask?.asComposePath()
}.getOrNull()?.takeIf { !it.isEmpty }

/** The system's icon shape as a Compose shape, or a circle when the system offers none. */
@Composable
fun rememberSystemIconShape(): Shape = remember {
    val mask = systemIconMaskPath()
    if (mask == null) CircleShape else MaskShape(mask)
}

/**
 * Scales the system mask (authored in a 100 x 100 viewport) to the icon's box, centred if the box
 * is not square.
 */
private class MaskShape(private val mask: Path) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }
        val side = minOf(size.width, size.height)
        val scale = side / MASK_VIEWPORT
        val outline = Path().apply {
            addPath(mask)
            transform(
                Matrix().apply {
                    scale(scale, scale)
                    translate((size.width - side) / 2f, (size.height - side) / 2f)
                },
            )
        }
        return Outline.Generic(outline)
    }

    private companion object {
        /** config_icon_mask is authored against this viewport. */
        const val MASK_VIEWPORT = 100f
    }
}
