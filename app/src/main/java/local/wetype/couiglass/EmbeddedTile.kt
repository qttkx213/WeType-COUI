package local.wetype.couiglass

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import com.itos.coui.layout.CouiPageDefaults
import kotlin.math.abs

// A press changes the transfer card's opacity. Only a fading page/row should hide its neighbour.
internal fun tileLayerVisible(alpha: Float, layerWidth: Int, frameWidth: Int) =
    alpha > 0f && (layerWidth <= frameWidth / 2 || alpha >= .99f)

internal fun mirroredTileLeft(viewportWidth: Int, cardLeft: Int, cardWidth: Int): Int? {
    val x = viewportWidth - cardLeft - cardWidth
    val gap = x - cardLeft - cardWidth
    return x.takeIf { cardLeft >= 0 && gap in 1..cardWidth / 2 }
}

/** Standalone settings shortcut in the unused cell alongside the transfer assistant. */
internal object EmbeddedTile {
    private const val RN_ROOT = "com.tencent.wetype.plugin.hld.reactnative.view.c"

    @JvmStatic fun attach(activity: Activity, open: Runnable): Boolean {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        val root = reactRoot(content) ?: return false
        // SimpleReactActivity.y1 places the native bar above the React root in this frame.
        // Inserting a child into the RN grid itself would break its managed child indices.
        val frame = root.parent as? FrameLayout ?: return false
        for (i in 0 until frame.childCount) {
            val existing = frame.getChildAt(i) as? Tile ?: continue
            if (existing.react === root) {
                existing.open = open
                existing.invalidate()
                return true
            }
            frame.removeView(existing)
            break
        }
        frame.addView(Tile(frame, root, open), frame.indexOfChild(root) + 1, FrameLayout.LayoutParams(1, 1))
        return true
    }

    private fun reactRoot(view: ViewGroup): ViewGroup? {
        if (view.javaClass.name == RN_ROOT) return view
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i) as? ViewGroup ?: continue
            reactRoot(child)?.let { return it }
        }
        return null
    }

    private class Tile(
        private val frame: FrameLayout,
        val react: ViewGroup,
        var open: Runnable,
    ) : View(frame.context), ViewTreeObserver.OnPreDrawListener {
        private val xy = IntArray(2)
        private val slot = Rect()
        private val clip = Rect()
        private val bounds = Rect()
        private val motion = IconButtonMotion().also { it.root = this }
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var scroller: ScrollView? = null
        private var title: TextView? = null
        private var card: ViewGroup? = null
        private var styledText: CharSequence? = null
        private var night = 0
        private var downX = 0f
        private var downY = 0f
        private var tapping = false
        private var scrolling: ScrollView? = null
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        private val heading = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val caption = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private var shape = Path()

        init {
            visibility = INVISIBLE
            contentDescription = "微键，键盘外观、按键效果"
            isFocusable = true
            setOnClickListener { if (isShown && hasWindowFocus() && position()) open.run() }
        }

        override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnPreDrawListener(this)
            motion.clear()
            scrolling = null
            super.onDetachedFromWindow()
        }

        override fun onPreDraw(): Boolean {
            val show = react.parent === frame && react.isShown && position()
            if (!show && visibility == VISIBLE) {
                tapping = false
                motion.clear()
            }
            visibility = if (show) VISIBLE else INVISIBLE
            return true
        }

        private fun isAnchor(view: TextView): Boolean {
            val text = view.text
            return text != null && text.length in 4..8 &&
                (text.startsWith("换机助手") || text.startsWith("換機助手"))
        }

        private fun label(parent: ViewGroup, matches: (TextView) -> Boolean): TextView? {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (child.visibility != VISIBLE || child.alpha == 0f) continue
                if (child is TextView && matches(child)) return child
                if (child is ViewGroup) label(child, matches)?.let { return it }
            }
            return null
        }

        private fun position(): Boolean {
            // React can retain an old screen or a detail heading with exactly the same text.
            // Cache only the label that actually belongs to an exposed, unoccupied grid row.
            val previous = title
            if (previous != null && previous.isShown && isAnchor(previous) && place(previous)) return true
            return label(react) { it !== previous && isAnchor(it) && place(it) } != null
        }

        private fun place(text: TextView): Boolean {
            var node = text.parent as? ViewGroup ?: return false
            var cell: ViewGroup? = null
            while (node !is ScrollView) {
                if (node === react || node.visibility != VISIBLE ||
                    !tileLayerVisible(node.alpha, node.width, frame.width)) return false
                if (cell == null && node.width in frame.width / 3..frame.width / 2 &&
                    node.height >= text.height * 2) cell = node
                node = node.parent as? ViewGroup ?: return false
            }
            val left = cell ?: return false
            if (!node.getGlobalVisibleRect(clip)) return false
            // Use the laid-out cell, ignoring the local scale/translation of a pressed sibling.
            // The scroll offset and the window location still follow the whole grid.
            bounds.set(0, 0, left.width, left.height)
            node.offsetDescendantRectToMyCoords(left, bounds)
            val offset = mirroredTileLeft(node.width, bounds.left - node.scrollX, left.width) ?: return false
            node.getLocationInWindow(xy)
            val slotX = xy[0] + offset
            val slotY = xy[1] + bounds.top - node.scrollY
            slot.set(slotX, slotY, slotX + left.width, slotY + left.height)
            if (!clip.intersect(slot) || occupied(node, left)) return false
            if (!exposed(node)) return false

            // Recheck after list recycling and when the host switches themes in place.
            val mode = resources.configuration.uiMode
            if (card !== left || title !== text || styledText !== text.text || mode != night) {
                tapping = false
                card = left
                title = text
                styledText = text.text
                night = mode
                invalidate()
            }
            scroller = node
            if (layoutParams.width != left.width || layoutParams.height != left.height) {
                layoutParams = layoutParams.apply { width = left.width; height = left.height }
                return false
            }
            frame.getLocationInWindow(xy)
            val nextX = (slot.left - xy[0]).toFloat()
            val nextY = (slot.top - xy[1]).toFloat()
            if (x != nextX) x = nextX
            if (y != nextY) y = nextY
            clip.offset(-slot.left, -slot.top)
            clipBounds = clip
            return width == left.width && height == left.height
        }

        // A pushed RN screen can keep the previous scroll view attached underneath.
        // Clip against a sticky header and yield to sheets stacked above the grid.
        private fun exposed(scroll: ScrollView): Boolean {
            var branch: View = scroll
            while (branch !== react) {
                val parent = branch.parent as? ViewGroup ?: return false
                if (branch.alpha < .99f) return false
                for (i in parent.indexOfChild(branch) + 1 until parent.childCount) {
                    val above = parent.getChildAt(i)
                    if (above.visibility != VISIBLE || above.alpha == 0f || !above.getGlobalVisibleRect(bounds) ||
                        !Rect.intersects(clip, bounds)) continue
                    if (bounds.top <= clip.top && bounds.height() < frame.height / 3 && bounds.width() >= slot.width()) {
                        clip.top = bounds.bottom
                        if (clip.isEmpty) return false
                    } else if (above.background != null || above.isClickable || above is TextView ||
                        above is ImageView || above is ViewGroup && occupied(above, scroll)) return false
                }
                branch = parent
            }
            return true
        }

        // Never cover an item added by another host version or a different settings layout.
        private fun occupied(group: ViewGroup, anchor: View): Boolean {
            for (i in 0 until group.childCount) {
                val v = group.getChildAt(i)
                if (v === anchor || v.visibility != VISIBLE || v.alpha == 0f) continue
                v.getLocationInWindow(xy)
                if (!slot.intersects(xy[0], xy[1], xy[0] + v.width, xy[1] + v.height)) continue
                if (v is TextView || v is ImageView ||
                    v.width <= slot.width() * 1.25f && (v.isClickable || v.background != null)) return true
                if (v is ViewGroup && occupied(v, anchor)) return true
            }
            return false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                if (!clip.contains(event.x.toInt(), event.y.toInt()) || !hasWindowFocus()) return false
                downX = event.rawX
                downY = event.rawY
                tapping = true
                scrolling = scroller
                bounds.set(0, 0, width, height)
                motion.down(this, this, bounds, event, 0)
            }
            if (tapping && (action == MotionEvent.ACTION_CANCEL || event.pointerCount > 1 ||
                abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)) {
                tapping = false
                motion.releaseUnder(this)
            }
            // Our sibling view sits outside the scroll hierarchy. Forward only to the
            // scroll handler, never through the grid or a neighbouring RN press target.
            scrolling?.let { scroll ->
                val copy = MotionEvent.obtain(event)
                try {
                    scroll.getLocationOnScreen(xy)
                    copy.setLocation(event.rawX - xy[0], event.rawY - xy[1])
                    scroll.onTouchEvent(copy)
                } finally {
                    copy.recycle()
                }
            }
            if (action != MotionEvent.ACTION_DOWN) motion.update(this, event)
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scrolling = null
                if (tapping && action == MotionEvent.ACTION_UP && clip.contains(event.x.toInt(), event.y.toInt())) {
                    performClick()
                }
                tapping = false
            }
            return true
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            // 60201 grid cell: 153 x 125 dp, with circular 12 dp corners, even on the COUI card.
            shape = CouiCorners.path(w.toFloat(), h.toFloat(), minOf(w * 12f / 153, h * 12f / 125), 2f)
        }

        // ReactTextView stores its font and foreground colour in spans. Copy the paint,
        // then use the source's baseline so the two columns stay aligned at any font scale.
        private fun baseline(cell: ViewGroup, view: TextView, paint: TextPaint): Float {
            paint.set(view.paint)
            paint.color = view.currentTextColor
            (view.text as? Spanned)?.getSpans(0, 1, CharacterStyle::class.java)?.forEach { it.updateDrawState(paint) }
            // The ScrollView can advance between pre-draw and drawing the display list.
            // Resolve text in cell coordinates so a frame of scroll never shifts the label.
            bounds.set(0, 0, view.width, view.height)
            cell.offsetDescendantRectToMyCoords(view, bounds)
            return (bounds.top + view.baseline).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            val text = title ?: return
            val left = card ?: return
            if (!isAnchor(text) || !text.isShown) return
            val line = baseline(left, text, heading)
            val pad = bounds.left.toFloat().coerceIn(width * .05f, width * .12f)
            val dark = Color.red(heading.color) > 128
            val press = motion.sample(this)
            val save = canvas.save()
            press?.transform(canvas, width / 2f, height / 2f)
            ink.style = Paint.Style.FILL
            ink.color = CouiPageDefaults.colors(androidx.compose.ui.graphics.Color.Transparent, dark).card.toArgb()
            canvas.drawPath(shape, ink)
            ink.color = CouiPalette.fade(CouiPalette.pressMask(dark), ((press?.strength ?: 0f) * 255).toInt())
            canvas.drawPath(shape, ink)
            canvas.drawText("微键", pad, line, heading)
            val detail = label(left) { it.text.length > 6 }
            val subtitle = if (detail != null) baseline(left, detail, caption) else {
                caption.set(heading)
                caption.textSize *= .79f
                caption.alpha /= 2
                line + caption.textSize * 2f
            }
            val description = "键盘外观、按键效果"
            val scale = (width - 2 * pad) / caption.measureText(description)
            if (scale < 1f) caption.textSize *= scale
            canvas.drawText(description, pad, subtitle, caption)
            val unit = heading.textSize / 14f
            val x = pad + heading.measureText("微键") + 6f * unit
            val y = line + (heading.ascent() + heading.descent()) * .5f
            ink.color = heading.color
            ink.alpha = ink.alpha * 2 / 3
            ink.strokeWidth = 1.5f * unit
            ink.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x, y - 4 * unit, x + 4 * unit, y, ink)
            canvas.drawLine(x, y + 4 * unit, x + 4 * unit, y, ink)
            canvas.translate(pad, pad * .96f)
            canvas.scale(pad / 12f, pad / 12f)
            ink.color = heading.color
            ink.alpha = (ink.alpha * .9f).toInt()
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = 1.65f
            canvas.drawRoundRect(1f, 4f, 23f, 21f, 3f, 3f, ink)
            canvas.drawLine(8f, 17f, 16f, 17f, ink)
            ink.style = Paint.Style.FILL
            for (row in 0..1) for (col in 0..3) canvas.drawCircle(6f + 4 * col, 9f + 4 * row, .95f, ink)
            canvas.restoreToCount(save)
        }
    }
}
