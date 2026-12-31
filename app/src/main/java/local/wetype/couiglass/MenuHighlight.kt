package local.wetype.couiglass

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Only the RGB changes. SRC_ATOP keeps the opacity and antialiasing of the actual
 * glyphs, so the selected color must not apply the user's text alpha a second time. */
internal fun highlightInk(idle: Int, selected: Int?): Int? {
    if (selected == null || idle ushr 24 == 0 || (idle xor selected) and 0xffffff == 0) return null
    return selected or 0xff000000.toInt()
}

/** One per open popup. The track and lens come directly from the material draw
 * pass in popup coordinates, including its inset clip when a row scrolls. */
internal class MenuHighlight {
    private val track = RectF()
    private val clip = Path()
    private val lens = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.SRC_ATOP }

    fun begin(idle: Int, selected: Int?): MenuHighlight? {
        lens.rewind()
        val color = highlightInk(idle, selected) ?: return null
        paint.color = color
        return this
    }

    fun record(bounds: RectF, rim: Path, gap: Float, shape: Path, indicator: RectF) {
        track.set(bounds)
        clip.rewind()
        clip.addPath(rim, bounds.left + gap, bounds.top + gap)
        lens.rewind()
        lens.addPath(shape, indicator.left, indicator.top)
    }

    /** The glass was painted in onDraw. Isolate the host's foreground only.
     * Draw the row hierarchy once, even if the lens straddles multiple labels. */
    inline fun <T> draw(canvas: Canvas, children: () -> T): T {
        if (lens.isEmpty) return children()
        val saved = canvas.saveLayer(track, null)
        try {
            val result = children()
            canvas.clipPath(clip)
            canvas.drawPath(lens, paint)
            return result
        } finally {
            canvas.restoreToCount(saved)
        }
    }
}
