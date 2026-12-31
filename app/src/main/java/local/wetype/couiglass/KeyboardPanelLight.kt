package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.itos.coui.effect.CouiContour
import kotlin.math.roundToInt

/** COUI navigation capsule lighting on the IME's window outline. */
internal class KeyboardPanelLight(private val density: Float, private val dark: Boolean,
    private val invalidate: Runnable? = null) {
    // Keep a visible dark rim without bringing the broad inner glow back.
    private val rimScale = if (dark) .55f else 1f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val contours = arrayOfNulls<CouiContour>(3)
    private val shaders = arrayOfNulls<RuntimeShader>(3)
    private var geometry: Geometry? = null
    private var shaderColor = 0
    private var failed = false
    private var photo: PictureLayer? = null

    fun draw(canvas: Canvas, shape: Path, width: Int, height: Int, top: Float, bottomLeft: Float,
        bottomRight: Float, color: Int, highlight: Int, picture: BoardPicture? = null, blur: Int = 0,
        alpha: Int = 255) {
        // Apply the blur before clipping the photo so neither the rim nor the grip softens.
        val tint = if (picture != null && picture.enabled) {
            val layer = photo ?: PictureLayer().also { photo = it }
            if (layer.draw(canvas, shape, width, height, picture, PictureGlass.radius(blur, density), alpha, invalidate))
                PictureLayer.wash(color, dark)
            else color
        } else {
            photo = null
            color
        }
        if (highlight > 0 && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && !failed) {
            try {
                val next = Geometry(width.toFloat(), height.toFloat(), top, bottomLeft, bottomRight, highlight)
                if (geometry != next || shaderColor != tint) {
                    updateShaders(next, tint)
                    geometry = next
                    shaderColor = tint
                }
                drawLit(canvas, shape, next)
                return
            } catch (_: RuntimeException) {
                failed = true
            } catch (_: LinkageError) {
                failed = true
            }
        }
        fill.shader = null
        fill.color = tint
        canvas.drawPath(shape, fill)
        if (highlight > 0) drawFallback(canvas, shape, width.toFloat(), height.toFloat(), tint ushr 24, highlight)
    }

    private fun updateShaders(bounds: Geometry, color: Int) {
        // COUI accepts only 0..1 for each alpha. Carry any extra gain into the inner glow
        // and edge strengths instead of saturating the light theme at 161%.
        val strength = .62f * rimScale * (bounds.highlight / 100f)
        val gain = strength.coerceAtLeast(1f)
        val inner = if (dark) 0f else .12f * gain
        val line = (if (dark) .86f else .31f) * gain
        val surface = Color(color)
        val radii = floatArrayOf(bounds.top, bounds.bottomLeft, bounds.bottomRight)
        for (index in radii.indices) {
            val previous = radii.indexOfFirst { it == radii[index] }
            if (previous != index) {
                shaders[index] = shaders[previous]
                continue
            }
            val contour = contours[index] ?: CouiContour(floating = true).also { contours[index] = it }
            // The full keyboard uses gentler light than the much smaller navigation capsule.
            shaders[index] = contour.shader(Size(bounds.width, bounds.height), density, radii[index],
                2f, surface, inner, line, strength.coerceAtMost(1f))
        }
    }

    private fun drawLit(canvas: Canvas, shape: Path, bounds: Geometry) {
        fill.color = android.graphics.Color.WHITE
        fill.shader = shaders[0]
        if (shaders[0] === shaders[1] && shaders[0] === shaders[2]) {
            canvas.drawPath(shape, fill)
            return
        }
        val midY = (bounds.height / 2f).toInt().toFloat()
        val midX = (bounds.width / 2f).toInt().toFloat()
        // Reuse the same full-size shader geometry so the lighting meets across each clip.
        drawPart(canvas, shape, 0, 0f, 0f, bounds.width, midY)
        drawPart(canvas, shape, 1, 0f, midY, midX, bounds.height)
        drawPart(canvas, shape, 2, midX, midY, bounds.width, bounds.height)
    }

    private fun drawPart(canvas: Canvas, shape: Path, index: Int, left: Float, top: Float, right: Float, bottom: Float) {
        fill.shader = shaders[index]
        val saved = canvas.save()
        canvas.clipRect(left, top, right, bottom)
        canvas.drawPath(shape, fill)
        canvas.restoreToCount(saved)
    }

    private fun drawFallback(canvas: Canvas, shape: Path, width: Float, height: Float, alpha: Int, highlight: Int) {
        fun white(base: Int) = ((base * highlight / 100f).roundToInt() shl 24) or 0xffffff
        edge.shader = LinearGradient(width * .12f, 0f, width * .88f, height,
            intArrayOf(white(0x35), white(0x09), white(0x2b)), floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP)
        edge.alpha = (alpha * rimScale).toInt()
        val saved = canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, edge)
        canvas.restoreToCount(saved)
    }

    private data class Geometry(val width: Float, val height: Float, val top: Float, val bottomLeft: Float,
        val bottomRight: Float, val highlight: Int)
}
