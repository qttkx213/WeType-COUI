package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import kotlin.math.roundToInt

// Both preview and host used a fixed 7 dp radius. Preserve that at the midpoint.
internal fun popupBlurRadius(key: KeyAppearance?, density: Float): Float =
    PictureGlass.radius(key?.popupBlur ?: KeyAppearance.DEFAULT.popupBlur, density)

/** The natural segmented radius depends on the menu's real cells. Zero is an explicit square. */
internal fun popupRadius(natural: Float, width: Float, height: Float, key: KeyAppearance?): Float =
    key?.radius?.let { minOf(width, height) * .5f * (it / 100f) } ?: natural

internal fun popupInk(dark: Boolean, key: KeyAppearance? = null): Int {
    val normal = if (dark) 0xfff2f2f5.toInt() else 0xff16171b.toInt()
    return key?.inkColor(normal) ?: normal
}

// The overlay scales the entire native row. Compensate for that scale so the two
// sliders are independent, up to the largest legible label that fits the cell.
internal fun popupInkScale(key: KeyAppearance, width: Float, height: Float, advance: Float, em: Float): Float {
    val scale = key.textSize.toFloat() / key.size
    if (scale <= 1f || advance <= 0f || em <= 0f) return scale
    return minOf(scale, maxOf(1f, width * .92f / advance), maxOf(1f, height * .94f / em))
}

internal fun drawPopupShadow(canvas: Canvas, face: Path, paint: Paint, density: Float, opacity: Float,
    key: KeyAppearance?,
) {
    val alpha = (64f * opacity * ((key?.opacity ?: 100) / 100f)).roundToInt()
    if (alpha <= 0) return
    val saved = canvas.save()
    canvas.clipOutPath(face)
    paint.color = Color.BLACK
    paint.setShadowLayer(6f * density, 0f, 2f * density, Color.argb(alpha, 0, 0, 0))
    canvas.drawPath(face, paint)
    canvas.restoreToCount(saved)
}

/** The visible portion of a standard keyboard with a popup above G. Lifetime is
 * scoped to one sample card so simultaneous previews have separate blur sources. */
internal class PopupSample(
    private val letter: Boolean, private val dark: Boolean, private val keys: PreviewMaterial,
    private val slots: List<PreviewSlot>,
) {
    private val surface = KeySurface()
    private val glass = CouiSegmentButton.Material(3f)
    private val highlight = MenuHighlight()
    private val blur = CouiBackdropBlur()
    private val background = RenderNode("Popup preview keys")
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bounds = Rect()
    private val mask = Path()
    private val sampleArea = Path()
    private val symbols = arrayOf("G", "(", "g")
    private var lastCase = -1
    private var lastPicture: RenderNode? = null
    private val lastKeys = arrayOfNulls<KeyAppearance>(slots.size)

    // 60201: a 92px key, or a three-cell chooser spanning x=382..698.
    private val w = if (letter) 92f * 1.2f else 316f
    private val h = if (letter) 92f * 1.35f else 133f
    private val track = RectF(-w / 2f, -h, w / 2f, 0f)
    private val item = RectF(-43f, track.top + 17f, 43f, -17f)
    private val radius = if (letter) w / 2f else item.width() / 2f + 17f

    fun draw(canvas: Canvas, key: KeyAppearance, board: BoardAppearance, globalCase: Int) {
        surface.tones = board.tones
        val scale = key.size / 100f
        val corner = popupRadius(radius, w, h, key)
        val bottom = if (letter) 303f else 307f
        mask.set(surface.outline(w, h, corner))
        mask.offset(track.left, track.top)
        val saved = canvas.save()
        if (canvas.isHardwareAccelerated && key.opacity != 0 && key.popupBlur > 0) {
            val picture = keys.surface.pictureSource(null)
            // Re-record only when the layout's visible keys change. Popup sliders
            // move the blur mask over this display list, not over the user's IME.
            if (!background.hasDisplayList() || lastCase != globalCase || lastPicture !== picture ||
                slots.indices.any { board.drawingKey(slots[it].id) != lastKeys[it] }) {
                background.setPosition(0, 0, 1080, 600)
                val input = background.beginRecording()
                try { rows(input, board, globalCase) } finally { background.endRecording() }
                lastCase = globalCase
                lastPicture = picture
                slots.forEachIndexed { i, slot -> lastKeys[i] = board.drawingKey(slot.id) }
            }
            sampleArea.set(surface.outline(w * scale, h * scale, corner * scale))
            sampleArea.offset(540f - w * scale / 2f, bottom - h * scale)
            if (!blur.draw(canvas, background, sampleArea, 1080, 600, popupBlurRadius(key, 3f), 1f,
                    Color.TRANSPARENT, picture)) {
                canvas.drawRenderNode(background)
            }
        } else rows(canvas, board, globalCase)
        canvas.translate(540f, bottom)
        canvas.scale(scale, scale)
        drawPopupShadow(canvas, mask, shadow, 3f, 1f, key)
        canvas.clipPath(mask)
        glass.drawTrack(canvas, surface, track, radius, dark, appearance = key)
        if (letter) {
            val text = board.key("g").label ?: "G"
            caption(canvas, text, 0f, w, 76f, key)
        } else {
            val ink = highlight.begin(popupInk(dark, key), board.tones?.menuSelectionInk)
            glass.drawIndicator(canvas, surface, track, radius, dark, item,
                indicatorColor = board.tones?.menuSelection ?: key.selectionColor(), appearance = key, highlight = ink)
            highlight.draw(canvas) {
                for (i in symbols.indices) caption(canvas, symbols[i], (i - 1) * 99f, 99f, 60f, key)
            }
        }
        canvas.restoreToCount(saved)
    }

    private fun caption(canvas: Canvas, text: String, x: Float, width: Float, em: Float, key: KeyAppearance) {
        paint.color = popupInk(dark, key)
        paint.textSize = em
        val advance = paint.measureText(text)
        val fit = if (advance > width * .88f) .88f * width / advance else 1f
        paint.textSize = em * fit * popupInkScale(key, width, h, advance * fit, em * fit)
        paint.getTextBounds(text, 0, text.length, bounds)
        // The native TextViews share the same baseline. The lowercase descender
        // hangs below the G rather than centering each character independently.
        val baseline = if (letter) -bounds.exactCenterY() else .35f * paint.textSize
        canvas.drawText(text, x - bounds.exactCenterX(), -h / 2f + baseline, paint)
    }

    private fun rows(canvas: Canvas, board: BoardAppearance, globalCase: Int) {
        for (slot in slots) StandardKeys.draw(canvas, keys, slot, board, globalCase)
    }
}
