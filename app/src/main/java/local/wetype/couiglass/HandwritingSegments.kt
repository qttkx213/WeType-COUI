package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup

/** Reserve a full cell for the page key only when the symbols overflow. */
internal fun handwritingPageSize(width: Int, cell: Int, gap: Int, count: Int): Int? {
    if (width <= 0 || cell <= 0 || count <= 0 || gap < 0) return null
    if (count <= width / cell) return count
    return ((width - gap) / cell - 1).takeIf { it > 0 }
}

/** The full-screen keyboard has one horizontal row of momentary keys, not a persistent tab selection. */
internal class HandwritingSegments(private val style: KeyboardStyle, private val menu: ViewGroup) {
    private val segment = CouiSegmentButton(menu) { menu.invalidate() }
    private val track = RectF()
    private val face = RectF()
    private val motionBounds = Rect()
    private val inset = 2f * menu.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(menu.context).scaledTouchSlop
    private var slots = emptyList<CouiSegmentButton.Slot>()
    private var selected = View.NO_ID
    private var downX = 0f
    private var downY = 0f
    private var locked = false
    private val slide = CandidateSlide(menu, ::hit) { row, x ->
        val index = if (row == null) View.NO_ID else menu.indexOfChild(row)
        if (index != selected) {
            selected = index
            segment.update(track, slots, selected)
        }
        segment.observeNativeTouch(if (row != null) x else null)
    }

    fun layout() {
        track.set(0f, 0f, menu.width.toFloat(), menu.height.toFloat())
        track.roundOut(motionBounds)
        slots = (0 until menu.childCount).mapNotNull { index ->
            val row = menu.getChildAt(index)
            if (!row.isClickable || !row.isEnabled) return@mapNotNull null
            CouiSegmentButton.slotBounds(track, row.left + inset, row.right - inset, inset)?.let {
                CouiSegmentButton.Slot(index, it)
            }
        }.sortedBy { it.bounds.left }
        segment.update(track, slots, selected)
    }

    fun draw(canvas: Canvas) {
        val key = style.toolAppearance(menu)
        face.set(track)
        KeyDrawing.resize(face, key)
        style.motion().sample(menu)?.transform(canvas, face.centerX(), face.centerY())
        if (key.useSegmentTrack) {
            KeyDrawing.moveInk(canvas, key, track.width(), track.height())
            segment.draw(canvas, style, indicatorColor = key.selectionColor())
            segment.clipTrack(canvas, style)
        } else {
            val density = menu.resources.displayMetrics.density
            style.material().at(menu).draw(canvas, face.left, face.top, face.right, face.bottom, density,
                255, false, style.dark(), null, key)
            // The caller draws the original row labels in this same saved canvas.
            KeyDrawing.moveInk(canvas, key, track.width(), track.height())
            segment.drawIndicator(canvas, style, 255, indicatorColor = key.selectionColor(), appearance = key)
        }
    }

    private fun hit(x: Float, y: Float): View? {
        if (!menu.isEnabled || !menu.isShown || menu.width <= 0) return null
        if (!locked && (x < 0 || x >= menu.width || y < -slop || y >= menu.height + slop)) return null
        val localX = x.coerceIn(0f, (menu.width - 1).toFloat())
        // A blank spacer on the last page must never resolve to the previous symbol.
        for (slot in slots) {
            val row = menu.getChildAt(slot.id) ?: continue
            if (localX >= row.left && localX < row.right && row.isShown && row.isEnabled && row.isClickable) return row
        }
        return null
    }

    fun dispatch(event: MotionEvent): Boolean {
        val motion = style.motion()
        motion.update(menu, event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                locked = false
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!locked) {
                when (segmentDragAxis(event.x - downX, event.y - downY, slop)) {
                    SegmentDragAxis.HORIZONTAL -> locked = true
                    SegmentDragAxis.VERTICAL -> slide.cancel()
                    SegmentDragAxis.PENDING -> Unit
                }
            }
        }
        val handled = slide.dispatch(event)
        if (handled && event.actionMasked == MotionEvent.ACTION_DOWN) motion.down(menu, menu, motionBounds, event, 0)
        return handled
    }

    fun cancel() {
        slide.finish()
        segment.cancel()
        style.motion().sample(menu)?.takeIf { it.pointerId >= 0 }?.release(null)
    }
}
