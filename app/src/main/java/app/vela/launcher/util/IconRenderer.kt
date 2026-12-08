/**
 * Draws an app's icon into a bitmap in the icon shape picked in Wallpaper & style.
 *
 * An adaptive icon is a background and a foreground layer; Android would draw it in the system's
 * own mask, which since Android 16 is not the shape the person picked. So the two layers are drawn
 * here, clipped to the picked outline, the way the platform launcher draws them. An older,
 * non-adaptive icon is set on a white tile of the same shape, a little smaller, as the platform
 * launcher does, so every icon on the home screen has the same outline.
 */
package app.vela.launcher.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap

/** Draws app icons in the picked shape; see the file description. */
object IconRenderer {

    /**
     * Adaptive layers are 108 units for a 72-unit visible icon, so each reaches a quarter of the
     * icon's size past every edge.
     */
    private const val LAYER_EXTRA = 0.25f

    /** How much of the tile an old, non-adaptive icon covers. */
    private const val LEGACY_SCALE = 0.7f

    /**
     * [drawable] as a [sizePx] square bitmap in [shape], an outline in a 100 x 100 box. With no
     * shape the drawable draws itself, which for an adaptive icon means the system's mask.
     */
    fun render(drawable: Drawable, sizePx: Int, shape: Path?): Bitmap {
        if (shape == null) return drawable.toBitmap(sizePx, sizePx)
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        val clip = Path(shape).apply {
            transform(Matrix().apply { setScale(sizePx / 100f, sizePx / 100f) })
        }
        canvas.save()
        canvas.clipPath(clip)
        if (drawable is AdaptiveIconDrawable) {
            // Each layer spans the visible icon plus the hidden margin the shape cuts away.
            val extra = (sizePx * LAYER_EXTRA).toInt()
            val left = -extra
            val right = sizePx + extra
            drawable.background?.let { layer ->
                layer.setBounds(left, left, right, right)
                layer.draw(canvas)
            }
            drawable.foreground?.let { layer ->
                layer.setBounds(left, left, right, right)
                layer.draw(canvas)
            }
        } else {
            canvas.drawColor(Color.WHITE)
            val inner = (sizePx * LEGACY_SCALE).toInt()
            val offset = (sizePx - inner) / 2
            val old = drawable.bounds
            drawable.setBounds(offset, offset, offset + inner, offset + inner)
            drawable.draw(canvas)
            drawable.bounds = old
        }
        canvas.restore()
        return bitmap
    }
}
