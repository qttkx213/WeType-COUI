package local.wetype.couiglass

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** Adapts the editor in 59201 without changing its slots, content views or click listeners. */
internal object ToolbarEditor {
    private const val HOST = "com.tencent.wetype.plugin.hld.view."
    private const val OWNER = HOST + "settingkeyboard.S10SettingCustomToolbarView"
    private const val CARD = HOST + "settingkeyboard.c"
    private const val PAGER = 0x7f0901ad // custom_tool_setting_base_grid_view_container
    private const val FIRST_ROW = 0x7f0901aa
    private const val SECOND_ROW = 0x7f0901ab
    private const val TRACK = 0x7f0901ae
    private const val DOT_ROW = 0x7f0901b7
    private const val ICON = 0x7f09048c
    private const val ICON_CAPSULE = 0x7f09048d

    // The native HorizontalScrollView jumps instead of animating smooth calls <= 250ms apart.
    private const val SCROLL_GAP_MS = 250L

    fun isCard(view: View): Boolean {
        if (view.javaClass.name != CARD) return false
        val row = view.parent as? View ?: return false
        return (row.id == FIRST_ROW || row.id == SECOND_ROW) && (row.parent?.parent as? View)?.id == PAGER
    }

    private fun isBadge(view: View): Boolean = when (view.id) {
        ICON_CAPSULE -> (view.parent as? View)?.let(::isCard) == true
        ICON -> (view.parent as? View)?.let { it.id == ICON_CAPSULE && isBadge(it) } == true
        else -> false
    }

    @JvmStatic
    fun background(style: KeyboardStyle, view: View, original: Drawable?): Drawable? {
        if (isBadge(view) && original != null) {
            // The host still supplies the glyph, labels, and selected tint. Only the inner fill goes away.
            return if (original is BareBadge) original else BareBadge()
        }
        if (!isCard(view) || KeyboardBackdrop.isBlurDrawable(original)) return null
        if (ButtonBackground.find(original) != null) return original
        val inset = (4f * view.resources.displayMetrics.density).roundToInt()
        return InsetDrawable(ButtonBackground(style, view, original), inset, 0, inset, 0)
    }

    private class BareBadge : ColorDrawable(Color.TRANSPARENT)

    fun needsCardRepair(style: KeyboardStyle, panel: View): Boolean {
        val grid = panel.findViewById<View>(PAGER) ?: return false
        return style.visible(grid) && (rowNeedsRepair(grid.findViewById(FIRST_ROW)) ||
            rowNeedsRepair(grid.findViewById(SECOND_ROW)))
    }

    private fun rowNeedsRepair(row: ViewGroup?): Boolean {
        if (row == null || row.visibility != View.VISIBLE) return false
        for (index in 0 until row.childCount) {
            val card = row.getChildAt(index)
            if (!isCard(card) || card.visibility != View.VISIBLE || card.alpha == 0f) continue
            val original = card.background
            if (ButtonBackground.find(original) == null && !KeyboardBackdrop.isBlurDrawable(original)) return true
            if (hasStockBadge(card.findViewById(ICON)) || hasStockBadge(card.findViewById(ICON_CAPSULE))) return true
        }
        return false
    }

    private fun hasStockBadge(view: View?): Boolean = view?.background?.let { it !is BareBadge } == true

    fun install(module: WeTypeModule, loader: ClassLoader) {
        val owner = Class.forName(OWNER, false, loader)
        val type = Class.forName(HOST + "toolbar.S10CustomToolbarHorizontalScrollView", false, loader)
        val render = DrawHooks.method(owner, "g", Void.TYPE, View::class.java, Bundle::class.java,
            Boolean::class.javaPrimitiveType)
        val pageCount = DrawHooks.method(owner, "getPageCount", Int::class.javaPrimitiveType)
        val report = DrawHooks.method(owner, "D", Void.TYPE, Int::class.javaPrimitiveType)
        val nativePage = type.getDeclaredField("b").apply { isAccessible = true } // currentPage
        val offsets = type.getDeclaredField("c").apply { isAccessible = true } // viewList
        val measure = DrawHooks.method(type, "onMeasure", Void.TYPE,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        val layoutBadge = DrawHooks.method(Class.forName(CARD, false, loader), "K", Void.TYPE)
        val touch = DrawHooks.method(type, "onTouchEvent", Boolean::class.javaPrimitiveType, MotionEvent::class.java)
        val intercept = DrawHooks.method(HorizontalScrollView::class.java, "onInterceptTouchEvent",
            Boolean::class.javaPrimitiveType, MotionEvent::class.java)
        val smoothBy = DrawHooks.method(HorizontalScrollView::class.java, "smoothScrollBy", Void.TYPE,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)

        module.intercept(render) { chain ->
            val result = chain.proceed()
            val editor = chain.thisObject as View
            if ((editor.parent as? View)?.id != ToolbarPager.PANEL) return@intercept result
            val pager = editor.findViewById<View>(PAGER) as? HorizontalScrollView
            if (pager != null && type.isInstance(pager)) {
                val old = ToolbarPager.indicatorFor(pager)
                val dots = editor.findViewById<ViewGroup>(DOT_ROW)
                if (old != null) {
                    old.yieldToNative()
                    (old.pages as? ScrollPages)?.align()
                } else if (dots != null) {
                    @Suppress("UNCHECKED_CAST")
                    val anchors = offsets.get(pager) as MutableList<Int>
                    val pages = ScrollPages(pager, anchors, { pageCount.invoke(editor) as Int },
                        { nativePage.getInt(pager) }, { page ->
                            nativePage.setInt(pager, page)
                            report.invoke(editor, page)
                        })
                    ToolbarPager.mountIndicator(module, pages, dots)
                    pager.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pages.alignAfterLayout() }
                    pager.requestLayout()
                }
            }
            result
        }
        module.intercept(measure) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            val pages = editorPages(pager) ?: return@intercept chain.proceed()
            val spec = chain.getArg(0) as Int
            val grid = if (View.MeasureSpec.getMode(spec) == View.MeasureSpec.EXACTLY) {
                val stride = View.MeasureSpec.getSize(spec) - pager.paddingLeft - pager.paddingRight
                reflow(pager, stride, pages.count) { layoutBadge.invoke(it) }
            } else null
            val result = chain.proceed()
            // The host rebuilds viewList in every onMeasure. Replace it only once the full strip fits.
            pages.measured(grid)
            result
        }
        module.intercept(intercept) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            if (pager.id != PAGER || !type.isInstance(pager)) return@intercept chain.proceed()
            val action = (chain.getArg(0) as MotionEvent).actionMasked
            if (action == MotionEvent.ACTION_DOWN) ToolbarPager.indicatorFor(pager)?.yieldToNative()
            val result = chain.proceed()
            if (action == MotionEvent.ACTION_MOVE && result == true) module.style()?.motion()?.cancelUnder(pager)
            result
        }
        module.intercept(touch) { chain ->
            val action = (chain.getArg(0) as MotionEvent).actionMasked
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) return@intercept chain.proceed()
            val pages = editorPages(chain.thisObject as HorizontalScrollView) ?: return@intercept chain.proceed()
            val before = pages.smoothCalls
            val result = chain.proceed()
            // Native "next" does nothing at the last page, even if a reversed drag left it off-anchor.
            if (pages.smoothCalls == before) pages.finishDrag()
            result
        }
        module.intercept(smoothBy) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            if (type.isInstance(pager)) editorPages(pager)?.smoothStarted()
            chain.proceed()
        }
    }

    private fun editorPages(pager: HorizontalScrollView): ScrollPages? =
        if (pager.id == PAGER) ToolbarPager.indicatorFor(pager)?.pages as? ScrollPages else null

    private fun reflow(
        pager: HorizontalScrollView, stride: Int, count: Int, layoutBadge: (View) -> Unit,
    ): ToolbarEditorGrid? {
        val track = pager.getChildAt(0) as? LinearLayout ?: return null
        val first = track.getChildAt(0) as? LinearLayout ?: return null
        val second = track.getChildAt(1) as? LinearLayout ?: return null
        if (track.id != TRACK || first.id != FIRST_ROW || second.id != SECOND_ROW) return null
        val rows = listOf(first, second)
        val gutter = track.paddingLeft + track.paddingRight
        val longestRow = rows.maxOf { row -> (0 until row.childCount).count { isCard(row.getChildAt(it)) } }
        if (longestRow == 0 || stride - gutter < 4) return null
        val grid = ToolbarEditorGrid(stride, gutter, longestRow + 1) // the first card in each row takes two slots
        if (grid.count != count) return null
        for (row in rows) {
            val rowParams = row.layoutParams
            if (rowParams.width != grid.rowWidth) {
                rowParams.width = grid.rowWidth
                row.layoutParams = rowParams
            }
            var slot = 0
            var end = 0
            for (index in 0 until row.childCount) {
                val item = row.getChildAt(index)
                val params = item.layoutParams as LinearLayout.LayoutParams
                val span = if (!isCard(item)) 0 else if (slot == 0) 2 else 1
                val start = if (span == 0) end else grid.start(slot)
                val width = grid.cardWidth(slot, span)
                val resized = params.width != width
                if (resized || params.marginStart != start - end) {
                    params.width = width
                    params.marginStart = start - end
                    item.layoutParams = params
                    if (span == 2 && resized) layoutBadge(item) // K() centers the native wide title using LP.width
                }
                slot += span
                end = start + width
            }
        }
        return grid
    }

    private class ScrollPages(
        override val view: HorizontalScrollView,
        private val anchors: MutableList<Int>,
        private val readCount: () -> Int,
        private val readSelection: () -> Int,
        private val reportSelection: (Int) -> Unit,
    ) : ToolbarPager.Pages {
        private var grid: ToolbarEditorGrid? = null
        private var alignOnLayout = false
        private var lastSmoothScroll = -SCROLL_GAP_MS - 1
        var smoothCalls = 0
            private set
        override val count get() = readCount()
        override val idle get() = AnimationUtils.currentAnimationTimeMillis() - lastSmoothScroll > SCROLL_GAP_MS
        override val rtl = false // The host's viewList is indexed by physical scrollX, even in a mirrored layout.

        init {
            view.isHorizontalFadingEdgeEnabled = false
            // computeScroll() can advance after pre-draw; place the track in the same scroll callback.
            view.setOnScrollChangeListener { _, x, _, _, _ -> placeTrack(x) }
        }

        fun measured(layout: ToolbarEditorGrid?) {
            val previous = grid
            grid = layout?.takeIf { view.getChildAt(0)?.measuredWidth == it.stride * it.count }
            placeTrack(view.scrollX)
            val ready = grid ?: return
            alignOnLayout = alignOnLayout || previous == null || ready.stride != previous.stride || ready.count != previous.count
            anchors.clear()
            repeat(ready.count) { anchors.add(ready.offset(it)) }
        }

        private fun placeTrack(scrollX: Int) {
            val track = view.getChildAt(0) ?: return
            val gutter = minOf(track.paddingLeft, track.paddingRight)
            // Move the real views together so their touch coordinates follow the visible cards.
            track.translationX = grid?.let { scrollX - it.visibleOffset(scrollX, gutter) } ?: 0f
        }

        fun alignAfterLayout() {
            if (!alignOnLayout) return
            alignOnLayout = false
            align()
        }

        fun align() {
            val x = offset(readSelection()) ?: return
            // A smooth call inside the native gap also aborts the old scroller on resize/reopen.
            if (!idle) view.smoothScrollTo(x, 0) else view.scrollTo(x, 0)
            placeTrack(view.scrollX)
        }

        fun finishDrag() {
            val x = offset(readSelection()) ?: return
            if (view.scrollX != x) view.smoothScrollTo(x, 0)
        }

        override fun position(count: Int): Float? = grid?.takeIf { it.count == count }?.position(view.scrollX)

        override fun centered(page: Int, position: Float) = view.scrollX == offset(page)

        override fun select(page: Int, animate: Boolean): Boolean {
            val x = offset(page) ?: return false
            reportSelection(page)
            if (animate) {
                smoothStarted()
                view.smoothScrollTo(x, 0)
            } else {
                view.scrollTo(x, 0)
            }
            return true
        }

        fun smoothStarted() {
            smoothCalls++
            val time = AnimationUtils.currentAnimationTimeMillis()
            if (lastSmoothScroll == time) return
            lastSmoothScroll = time
            // The scroller can already be on the correct pixel before the native gap expires.
            view.postInvalidateDelayed(SCROLL_GAP_MS + 16L)
        }

        private fun offset(page: Int): Int? = if (grid == null) null else anchors.getOrNull(page)
    }
}

/** Positions relative to the track's leading padding (already supplied by the host). */
internal class ToolbarEditorGrid(val stride: Int, gutter: Int, columns: Int) {
    val count = (columns + 3) / 4
    val rowWidth = stride * count - gutter
    private val usable = stride - gutter
    private val tailColumns = (columns - 1) % 4 + 1
    private val tailInset = (usable - edge(tailColumns)) / 2

    private fun edge(column: Int): Int = usable * column / 4

    fun start(slot: Int): Int {
        val page = slot / 4
        return offset(page) + edge(slot % 4) + if (page == count - 1) tailInset else 0
    }

    fun cardWidth(slot: Int, span: Int): Int = edge(slot % 4 + span) - edge(slot % 4)

    fun offset(page: Int): Int = page * stride

    fun position(scrollX: Int): Float = (scrollX.toFloat() / stride).coerceIn(0f, count - 1f)

    /** Swap whole pages at the midpoint, sliding each page only within its side gutters. */
    fun visibleOffset(scrollX: Int, sideGutter: Int): Float {
        val position = position(scrollX)
        val page = position.roundToInt()
        return offset(page) + (position - page) * sideGutter
    }
}
