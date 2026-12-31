package local.wetype.couiglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.util.StateSet
import android.view.View
import java.lang.ref.WeakReference

/**
 * The host's confirm button shares the radius and COUI material of the letter keys.
 * The host keeps its green theme color, its white check content and its click callback.
 */
internal class CouiFabButton(
    private val style: KeyboardStyle,
    view: View,
    private val original: Drawable?,
) : Drawable() {
    private val owner = WeakReference(view)
    private val density = view.resources.displayMetrics.density
    private val hostColor = hostColor(original) ?: 0xFF23C891.toInt()
    private var alpha = 255
    private val face = RectF()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        if (width < 2f || height < 2f || alpha == 0) return
        val view = owner.get()
        val motion = style.motion().sample(view)
        val key = style.toolAppearance(view)
        face.set(bounds)
        KeyDrawing.resize(face, key)
        val fill = CouiPalette.fade(key.faceColorFrom(hostColor), alpha)
        style.material().at(view).draw(canvas, face.left, face.top, face.right, face.bottom, density,
            KeySurface.radius(face.width(), face.height(), density, key), KeySurface.weight(key),
            fill, Color.alpha(fill), StateSet.stateSetMatches(ACTIVE, state), style.dark(), motion, key.highlight)
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        invalidateSelf()
        return true
    }

    override fun getMinimumWidth(): Int = original?.minimumWidth ?: 0
    override fun getMinimumHeight(): Int = original?.minimumHeight ?: 0
    override fun getIntrinsicWidth(): Int = original?.intrinsicWidth ?: -1
    override fun getIntrinsicHeight(): Int = original?.intrinsicHeight ?: -1
    override fun getPadding(padding: Rect): Boolean = original?.getPadding(padding) ?: false
    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        invalidateSelf()
    }
    override fun getAlpha(): Int = alpha
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private val ACTIVE = intArrayOf(android.R.attr.state_pressed)


        /** The host theme color behind the button, when it paints one. */
        @JvmStatic
        fun hostColor(background: Drawable?): Int? {
            var drawable = background?.current ?: background
            while (drawable is InsetDrawable) drawable = drawable.drawable
            return when (drawable) {
                is ColorDrawable -> drawable.color.takeIf { Color.alpha(it) > 0 }
                // GradientDrawable.getColor() changed return type across platforms; sample the center instead.
                is GradientDrawable -> sampledColor(drawable)
                is LayerDrawable -> {
                    var found: Int? = null
                    for (index in 0 until drawable.numberOfLayers) {
                        found = hostColor(drawable.getDrawable(index))
                        if (found != null) break
                    }
                    found
                }
                else -> null
            }
        }

        private val sampled = java.util.WeakHashMap<Drawable, Int?>()

        private fun sampledColor(drawable: GradientDrawable): Int? {
            if (sampled.containsKey(drawable)) return sampled[drawable]
            val color = try {
                val width = drawable.intrinsicWidth.coerceIn(1, 64)
                val height = drawable.intrinsicHeight.coerceIn(1, 64)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val previous = Rect(drawable.bounds)
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(bitmap))
                drawable.setBounds(previous)
                val pixel = bitmap.getPixel(width / 2, height / 2)
                bitmap.recycle()
                pixel.takeIf { Color.alpha(it) > 0 }
            } catch (_: RuntimeException) {
                null
            }
            sampled[drawable] = color
            return color
        }
    }
}
