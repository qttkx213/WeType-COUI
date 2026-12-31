package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser

// The settings process and the IME have different resource tables. Keep one copy of each
// supplied SVG path for both the COUI menu and the native Canvas, in its original viewBox.
internal enum class BrandIcon(
    val id: Int, val title: String, private val light: Long, private val night: Long,
    private val viewport: Float, private val data: String,
) {
    WETYPE(0, "微信输入法", 0xff23c59a, 0xff23c59a, 60f,
        "M4 38L6 32Q6 31 8 31H20L26 11Q26 10 28 10H34Q36 10 35 13L30 31H38C49 31 53 18 42 18H39L41 10H46C64 10 59 40 37 40H27L23 54Q23 55 21 55H15Q13 55 14 53L18 40H6Q4 40 4 38Z"),
    OPPO(31, "OPPO", 0xff2d683d, 0xff6fd68a, 24f,
        "M2.85 12.786h-.001C1.639 12.774.858 12.2.858 11.321s.781-1.452 1.99-1.465c1.21.013 1.992.588 1.992 1.465s-.782 1.453-1.99 1.465zm.034-3.638h-.073C1.156 9.175 0 10.068 0 11.32s1.156 2.147 2.811 2.174h.073c1.655-.027 2.811-.921 2.811-2.174S4.54 9.175 2.885 9.148zm18.27 3.638c-1.21-.012-1.992-.587-1.992-1.465s.782-1.452 1.991-1.465c1.21.013 1.991.588 1.991 1.465s-.781 1.453-1.99 1.465zm.035-3.638h-.073c-1.655.027-2.811.92-2.811 2.173s1.156 2.147 2.81 2.174h.074C22.844 13.468 24 12.574 24 11.32s-1.156-2.146-2.811-2.173zm-6.126 3.638c-1.21-.012-1.99-.587-1.99-1.465s.78-1.452 1.99-1.465c1.21.013 1.991.588 1.991 1.465s-.781 1.453-1.99 1.465zm.036-3.638h-.073c-.789.013-1.464.222-1.955.574v-.37h-.857v5.5h.857v-1.931c.49.351 1.166.56 1.954.574h.074c1.655-.027 2.81-.921 2.81-2.174s-1.155-2.146-2.81-2.173zm-6.144 3.638c-1.21-.012-1.99-.587-1.99-1.465s.78-1.452 1.99-1.465c1.21.013 1.991.588 1.991 1.465s-.781 1.453-1.99 1.465zm.037-3.638H8.92c-.789.013-1.464.222-1.955.574v-.37h-.856v5.5h.856v-1.931c.491.351 1.166.56 1.955.574a3.728 3.728 0 0 0 .073 0c1.655-.027 2.811-.921 2.811-2.174s-1.156-2.146-2.81-2.173z"),
    APPLE(32, "Apple", 0xff000000, 0xffffffff, 22.773f,
        "M15.769,0c0.053,0,0.106,0,0.162,0c0.13,1.606-0.483,2.806-1.228,3.675c-0.731,0.863-1.732,1.7-3.351,1.573 c-0.108-1.583,0.506-2.694,1.25-3.561C13.292,0.879,14.557,0.16,15.769,0z M20.67,16.716c0,0.016,0,0.03,0,0.045c-0.455,1.378-1.104,2.559-1.896,3.655c-0.723,0.995-1.609,2.334-3.191,2.334 c-1.367,0-2.275-0.879-3.676-0.903c-1.482-0.024-2.297,0.735-3.652,0.926c-0.155,0-0.31,0-0.462,0 c-0.995-0.144-1.798-0.932-2.383-1.642c-1.725-2.098-3.058-4.808-3.306-8.276c0-0.34,0-0.679,0-1.019 c0.105-2.482,1.311-4.5,2.914-5.478c0.846-0.52,2.009-0.963,3.304-0.765c0.555,0.086,1.122,0.276,1.619,0.464 c0.471,0.181,1.06,0.502,1.618,0.485c0.378-0.011,0.754-0.208,1.135-0.347c1.116-0.403,2.21-0.865,3.652-0.648 c1.733,0.262,2.963,1.032,3.723,2.22c-1.466,0.933-2.625,2.339-2.427,4.74C17.818,14.688,19.086,15.964,20.67,16.716z"),
    XIAOMI(33, "小米", 0xffff6600, 0xffff6600, 301f,
        "m123.3 1.1c-37.1 1.7-59.5 7.5-78.6 20.3-13.6 9-23.6 20.7-30.8 36.1-7.9 16.9-11.4 35.5-12.9 70.1-1.8 38.7.8 77.3 6.6 97.8 5.2 18.6 13.5 32.8 26.2 44.7 15.7 14.6 33.3 22.3 60.6 26.4 25 3.7 82.9 3.9 108.2.4 30.8-4.2 50.4-12.9 66.5-29.6 8-8.2 11.7-13.6 16.9-24.5 8.1-17.1 11.4-34.8 13-70.2 1.2-25.3 0-61.3-2.5-78.1-5.9-39.4-22.7-65-52-79.8-15.5-7.7-38.3-12.2-70-13.7-23.9-1.1-27.1-1.1-51.2.1zm36.9 93.2c13.2 3.1 19.6 7.5 23.8 16.5 4.3 9.2 5 16.8 5 58.3v39l-14.2-.3-14.3-.3-.5-38c-.5-41.5-.7-42.8-6.5-47.3-5.2-4.1-9.6-4.6-38-4.7h-27l-.5 45-.5 45h-28l-.3-56.9c-.2-44.9.1-57.2 1-57.8.7-.5 22-.7 47.3-.5 37.1.4 47.3.8 52.7 2zm78.6-.6c.7 1.4 1 110.1.3 113.6 0 .4-6.5.6-14.3.5l-14.3-.3-.3-56.4c-.1-40.8.1-56.8.9-57.7.9-1.1 4.4-1.4 14-1.4 11.2 0 12.9.2 13.7 1.7zm-99.8 78.8v35.6l-14.7-.3-14.8-.3-.3-34c-.1-18.7 0-34.6.3-35.2.3-1 4.2-1.3 15-1.3h14.5z");

    fun color(dark: Boolean) = (if (dark) night else light).toInt()

    val vector by lazy {
        ImageVector.Builder(title, 24.dp, 24.dp, viewport, viewport)
            .addPath(addPathNodes(data), fill = SolidColor(Color.Black)).build()
    }
    private val path by lazy { checkNotNull(PathParser.createPathFromPathData(data)) }

    @Suppress("DEPRECATION")
    private val logoBounds by lazy { RectF().apply { path.computeBounds(this, true) } }

    // The supplied OPPO viewBox is square but its wordmark is wide. Fit the actual
    // path without the optical magnification used inside a backed key or grid tile.
    fun drawLogo(canvas: Canvas, paint: Paint, x: Float, y: Float, width: Float, height: Float, color: Int) {
        val bounds = logoBounds
        val scale = KeyContent.fitScale(width, height, bounds.width(), bounds.height())
        val saved = canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        canvas.translate(-bounds.centerX(), -bounds.centerY())
        paint.color = color
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    fun draw(canvas: Canvas, paint: Paint, x: Float, y: Float, size: Float, color: Int) {
        val side = if (this == OPPO) size * 1.18f else size
        val saved = canvas.save()
        canvas.translate(x - side / 2, y - side / 2)
        canvas.scale(side / viewport, side / viewport)
        paint.color = color
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    companion object {
        fun of(id: Int) = if (id in 31..33) entries[id - 30] else null
    }
}
