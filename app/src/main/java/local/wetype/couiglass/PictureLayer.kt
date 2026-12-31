package local.wetype.couiglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Scale and crop the same image to each panel, independent of the app behind the IME.
 * Main, copy and detail previews share the decoded pixels while visible. */
internal class PictureLayer {
    private var source: Pixels? = null

    fun pixels(picture: BoardPicture, invalidate: Runnable?): Frame? {
        if (source?.picture != picture) {
            val next = shared?.get()?.takeIf { it.picture == picture } ?: Pixels(picture).also {
                shared = WeakReference(it)
            }
            source = next
            // A Compose draw observes frame directly. A live keyboard Drawable needs
            // invalidating on the main thread when its background becomes available.
            if (invalidate != null && !next.loading.isCompleted) next.loading.invokeOnCompletion {
                if (source === next) invalidate.run()
            }
        }
        return source?.frame
    }

    fun draw(canvas: Canvas, shape: Path, width: Int, height: Int, picture: BoardPicture, radius: Float, alpha: Int,
        invalidate: Runnable?): Boolean {
        val pixels = pixels(picture, invalidate) ?: return false
        val saved = canvas.save()
        try {
            canvas.clipPath(shape)
            pixels.draw(canvas, width, height, radius, alpha)
        } finally {
            canvas.restoreToCount(saved)
        }
        return true
    }

    // The crop is computed at the full panel size. Rounding a small preview down to
    // whole pixels must not shift the visible area or change the effective blur radius.
    data class Sample(val width: Int, val height: Int, val radius: Float, val under: Float = 0f) {
        private val divisor = PictureGlass.sampleDivisor(radius)
        val w = maxOf(1, width / divisor)
        val h = maxOf(1, height / divisor)
        val sx = w.toFloat() / width
        val sy = h.toFloat() / height
        val radiusX = radius * sx
        val radiusY = radius * sy
    }

    /** Share the static effect layers across all previews of this picture.
     * Two sizes with at most two radii each. Tint, panel alpha, clips and key
     * positions belong to each caller and must never mutate the shared nodes. */
    class Frame(val bitmap: Bitmap) {
        private val filters = LruCache<Sample, RenderNode>(4)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val bounds = RectF()

        fun draw(canvas: Canvas, width: Int, height: Int, radius: Float, alpha: Int, keyRadius: Float = 0f) {
            if (width <= 0 || height <= 0 || alpha <= 0) return
            val sample = sample(width, height, radius, keyRadius)
            if (sample == null || !canvas.isHardwareAccelerated) {
                drawBitmap(canvas, width, height, alpha)
                return
            }
            val saved = if (alpha == 255) canvas.save()
                else canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), alpha)
            try {
                canvas.scale(1f / sample.sx, 1f / sample.sy)
                canvas.drawRenderNode(filtered(sample))
            } finally {
                canvas.restoreToCount(saved)
            }
        }

        private fun filtered(sample: Sample): RenderNode {
            filters.get(sample)?.takeIf { it.hasDisplayList() }?.let { return it }
            val base = if (sample.under > 0f) Sample(sample.width, sample.height, sample.under) else null
            val layer = RenderNode("WeType filtered photo")
            layer.setPosition(0, 0, sample.w, sample.h)
            layer.setRenderEffect(RenderEffect.createBlurEffect(sample.radiusX, sample.radiusY, Shader.TileMode.CLAMP))
            val canvas = layer.beginRecording()
            try {
                if (base == null) {
                    canvas.scale(sample.sx, sample.sy)
                    drawBitmap(canvas, sample.width, sample.height, 255)
                } else {
                    canvas.scale(sample.sx / base.sx, sample.sy / base.sy)
                    canvas.drawRenderNode(filtered(base))
                }
            } finally { layer.endRecording() }
            filters.put(sample, layer)
            return layer
        }

        private fun drawBitmap(canvas: Canvas, width: Int, height: Int, alpha: Int) {
            val scale = coverScale(bitmap.width, bitmap.height, width, height)
            val x = (width - bitmap.width * scale) / 2f
            val y = (height - bitmap.height * scale) / 2f
            bounds.set(x, y, width - x, height - y)
            paint.alpha = alpha
            canvas.drawBitmap(bitmap, null, bounds, paint)
        }
    }

    private class Pixels(val picture: BoardPicture) {
        var frame by mutableStateOf<Frame?>(null)
        val loading = CoroutineScope(Dispatchers.Main).launch {
            // Leave the regular, readable keyboard visible if a stored image cannot decode.
            frame = withContext(Dispatchers.Default) {
                try { picture.decode() }
                catch (_: Exception) { null }
                catch (_: OutOfMemoryError) { null }
            }?.let(::Frame)
        }
    }

    companion object {
        /** A key filter consumes the panel or, when the panel is sharp, the original pixels. */
        fun sample(width: Int, height: Int, panel: Float, key: Float) = when {
            key > 0f -> Sample(width, height, key, panel)
            panel > 0f -> Sample(width, height, panel)
            else -> null
        }

        fun wash(color: Int, dark: Boolean) = CouiPalette.fade(color, if (dark) 116 else 78)
        // Draw calls run on the main thread. Never retain a disabled or removed image globally.
        private var shared: WeakReference<Pixels>? = null
        // Read on the UI thread before dispatching extraction. The software bitmap
        // is immutable, and belongs to the preview even if no scaling is needed.
        fun original(picture: BoardPicture): Bitmap? =
            shared?.get()?.takeIf { it.picture.data == picture.data }?.frame?.bitmap

        fun coverScale(imageW: Int, imageH: Int, width: Int, height: Int): Float =
            maxOf(width.toFloat() / imageW, height.toFloat() / imageH)
    }
}
