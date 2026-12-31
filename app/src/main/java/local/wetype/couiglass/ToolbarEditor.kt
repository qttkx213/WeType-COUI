package local.wetype.couiglass

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.OverScroller
import io.github.libxposed.api.XposedInterface
import kotlin.math.roundToInt

/** Adapts the WeType editor while keeping its native card views and click listeners. */
internal object ToolbarEditor {
    private const val HOST = "com.tencent.wetype.plugin.hld.view."
    private const val OWNER = HOST + "settingkeyboard.S10SettingCustomToolbarView"
    private const val CARD = HOST + "settingkeyboard.c"
    private const val PAGER = 0x7f0901ad // custom_tool_setting_base_grid_view_container
    private const val FIRST_ROW = 0x7f0901aa
    private const val SECOND_ROW = 0x7f0901ab
    private const val TRACK = 0x7f0901ae
    private const val COLUMN = 0x7f0901af
    private const val DOT_ROW = 0x7f0901b7
    private const val ICON = 0x7f09048c
    private const val ICON_CAPSULE = 0x7f09048d

    fun isCard(view: View): Boolean {
        if (view.javaClass.name != CARD) return false
        val row = view.parent as? View ?: return false
        return (row.hostId == FIRST_ROW || row.hostId == SECOND_ROW) && (row.parent?.parent as? View)?.hostId == PAGER
    }

    private fun isBadge(view: View): Boolean = when (view.hostId) {
        ICON_CAPSULE -> (view.parent as? View)?.let(::isCard) == true
        ICON -> (view.parent as? View)?.let { it.hostId == ICON_CAPSULE && isBadge(it) } == true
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
        return ButtonBackground(style, view, original)
    }

    private class BareBadge : ColorDrawable(Color.TRANSPARENT)

    fun needsCardRepair(style: KeyboardStyle, panel: View): Boolean {
        val grid = panel.findHostViewById<View>(PAGER) ?: return false
        return style.visible(grid) && (rowNeedsRepair(grid.findHostViewById(FIRST_ROW)) ||
            rowNeedsRepair(grid.findHostViewById(SECOND_ROW)))
    }

    private fun rowNeedsRepair(row: ViewGroup?): Boolean {
        if (row == null || row.visibility != View.VISIBLE) return false
        for (index in 0 until row.childCount) {
            val card = row.getChildAt(index)
            if (!isCard(card) || card.visibility != View.VISIBLE || card.alpha == 0f) continue
            val original = card.background
            if (ButtonBackground.find(original) == null && !KeyboardBackdrop.isBlurDrawable(original)) return true
            if (hasStockBadge(card.findHostViewById(ICON)) || hasStockBadge(card.findHostViewById(ICON_CAPSULE))) return true
        }
        return false
    }

    private fun hasStockBadge(view: View?): Boolean = view?.background?.let { it !is BareBadge } == true

    fun install(module: WeTypeModule, loader: ClassLoader) {
        val owner = Class.forName(OWNER, false, loader)
        val type = Class.forName(HOST + "toolbar.S10CustomToolbarHorizontalScrollView", false, loader)
        val card = Class.forName(CARD, false, loader)
        val scrollView = HorizontalScrollView::class.java
        val int = Int::class.javaPrimitiveType
        val boolean = Boolean::class.javaPrimitiveType
        val render = DrawHooks.method(owner, "g", Void.TYPE, View::class.java, Bundle::class.java, boolean)
        val adjust = DrawHooks.method(owner, "a", Void.TYPE, boolean)
        val pageCount = DrawHooks.method(owner, "getPageCount", int)
        val itemConfig = DrawHooks.method(owner, "getItemConfig", List::class.java)
        val itemViews = DrawHooks.method(owner.superclass, "getItemViews", List::class.java)
        val report = DrawHooks.method(owner, "D", Void.TYPE, int)
        val nativePage = type.getDeclaredField("b").apply { isAccessible = true } // currentPage
        val offsets = type.getDeclaredField("c").apply { isAccessible = true } // viewList
        val scroller = scrollView.getDeclaredField("mScroller").apply { isAccessible = true }
        val measure = DrawHooks.method(type, "onMeasure", Void.TYPE, int, int)
        val reset = DrawHooks.method(type, "b", Void.TYPE)
        val bind = DrawHooks.method(card, "J", Void.TYPE, int, CharSequence::class.java, boolean, boolean, String::class.java)
        val touch = DrawHooks.method(type, "onTouchEvent", boolean, MotionEvent::class.java)
        val baseTouch = DrawHooks.method(scrollView, "onTouchEvent", boolean, MotionEvent::class.java)
        val finishTouch = module.getInvoker(baseTouch).setType(XposedInterface.Invoker.Type.ORIGIN)
        val intercept = DrawHooks.method(scrollView, "onInterceptTouchEvent", boolean, MotionEvent::class.java)
        val fling = DrawHooks.method(scrollView, "fling", Void.TYPE, int)

        module.intercept(adjust) { chain ->
            val result = chain.proceed()
            val editor = chain.thisObject as View
            if (panelOf(editor) != null) configureColumn(editor)
            result
        }
        module.intercept(pageCount) { chain ->
            val editor = chain.thisObject as View
            if (panelOf(editor) == null) chain.proceed()
            else ToolbarEditorGrid.pageCount((itemConfig.invoke(editor) as List<*>).size)
        }
        module.intercept(bind) { chain ->
            val view = chain.thisObject as View
            val title = chain.getArg(4) as? String
            if (title == null || !isCard(view)) return@intercept chain.proceed()
            val editor = generateSequence(view) { it.parent as? View }.firstOrNull { it.javaClass.name == OWNER }
            if (panelOf(editor) == null) {
                return@intercept chain.proceed()
            }
            // Use the ordinary card's single-line label; keep the old capsule title for accessibility.
            val label = chain.getArg(1)
            view.contentDescription = "$label, $title"
            chain.proceed(arrayOf(chain.getArg(0), label, chain.getArg(2), chain.getArg(3), null))
        }
        module.intercept(render) { chain ->
            val result = chain.proceed()
            val editor = chain.thisObject as View
            val panel = panelOf(editor) ?: return@intercept result
            val pager = editor.findHostViewById<View>(PAGER) as? HorizontalScrollView ?: return@intercept result
            if (!type.isInstance(pager)) return@intercept result
            configureColumn(editor)
            val old = ToolbarPager.indicatorFor(pager)
            val dots = editor.findHostViewById<ViewGroup>(DOT_ROW)
            if (old != null) {
                old.yieldToNative()
                (old.pages as? ScrollPages)?.align()
            } else if (dots != null) {
                @Suppress("UNCHECKED_CAST")
                val anchors = offsets.get(pager) as MutableList<Int>
                val pages = ScrollPages(pager, anchors,
                    { (itemViews.invoke(editor) as List<*>).filterIsInstance<View>() },
                    { ToolbarPager.functionGrid(panel) }, { nativePage.getInt(pager) }, { page ->
                        nativePage.setInt(pager, page)
                        report.invoke(editor, page)
                    })
                scroller.set(pager, pages.scroller)
                ToolbarPager.mountIndicator(module, pages, dots, ToolbarPager.functionIndicatorAnchor(panel))
                pager.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pages.alignAfterLayout() }
                pager.requestLayout()
            }
            result
        }
        module.intercept(measure) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            val pages = editorPages(pager) ?: return@intercept chain.proceed()
            val grid = reflow(pages, chain.getArg(0) as Int, chain.getArg(1) as Int)
            val result = chain.proceed()
            // The host rebuilds viewList in every onMeasure. Keep its offsets on the same grid.
            pages.measured(grid)
            result
        }
        module.intercept(reset) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            ToolbarPager.indicatorFor(pager)?.let {
                it.yieldToNative()
                it.pages.stop()
            }
            chain.proceed()
        }
        module.intercept(intercept) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            if (pager.hostId != PAGER || !type.isInstance(pager)) return@intercept chain.proceed()
            val action = (chain.getArg(0) as MotionEvent).actionMasked
            if (action == MotionEvent.ACTION_DOWN) ToolbarPager.indicatorFor(pager)?.yieldToNative()
            val result = chain.proceed()
            if (action == MotionEvent.ACTION_MOVE && result == true) module.style()?.motion()?.releaseUnder(pager)
            result
        }
        module.intercept(touch) { chain ->
            val event = chain.getArg(0) as MotionEvent
            if (event.actionMasked != MotionEvent.ACTION_UP && event.actionMasked != MotionEvent.ACTION_CANCEL) {
                return@intercept chain.proceed()
            }
            val pages = editorPages(chain.thisObject as HorizontalScrollView)?.takeIf { it.ready }
                ?: return@intercept chain.proceed()
            // Bypass the editor's 10%-distance release. The platform still ends the drag and
            // supplies its fling velocity; a slow or canceled drag settles to the closest page.
            val result = finishTouch.invokeSpecial(pages.view, event)
            if (pages.idle) pages.settle(0)
            result
        }
        module.intercept(fling) { chain ->
            val pager = chain.thisObject as HorizontalScrollView
            val pages = if (type.isInstance(pager)) editorPages(pager) else null
            if (pages?.settle(chain.getArg(0) as Int) == true) null else chain.proceed()
        }
    }

    private fun panelOf(editor: View?): View? = (editor?.parent as? View)?.takeIf { it.hostId == ToolbarPager.PANEL }

    private fun configureColumn(editor: View) {
        val column = editor.findHostViewById<ViewGroup>(COLUMN) ?: return
        val params = column.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        // The function pager uses the entire keyboard width, with its top inset already set
        // by the host. The editor added side margins and a second top inset on top of that.
        if (params.leftMargin != 0 || params.rightMargin != 0 || params.marginStart != 0 || params.marginEnd != 0) {
            params.leftMargin = 0
            params.rightMargin = 0
            params.marginStart = 0
            params.marginEnd = 0
            column.layoutParams = params
        }
        if (column.paddingTop != 0) column.setPadding(column.paddingLeft, 0, column.paddingRight, column.paddingBottom)
    }

    private fun editorPages(pager: HorizontalScrollView): ScrollPages? =
        if (pager.hostId == PAGER) ToolbarPager.indicatorFor(pager)?.pages as? ScrollPages else null

    private fun reflow(pages: ScrollPages, widthSpec: Int, heightSpec: Int): ToolbarEditorGrid? {
        if (View.MeasureSpec.getMode(widthSpec) != View.MeasureSpec.EXACTLY) return null
        val pager = pages.view
        val track = pager.getChildAt(0) as? LinearLayout ?: return null
        val first = track.getChildAt(0) as? LinearLayout ?: return null
        val second = track.getChildAt(1) as? LinearLayout ?: return null
        if (track.hostId != TRACK || first.hostId != FIRST_ROW || second.hostId != SECOND_ROW) return null
        val cards = pages.readCards().filter { it.parent === first || it.parent === second }
        val stride = View.MeasureSpec.getSize(widthSpec) - pager.paddingLeft - pager.paddingRight
        val inset = track.paddingLeft + track.paddingRight
        if (cards.isEmpty() || stride - inset < 4) return null
        val height = if (View.MeasureSpec.getMode(heightSpec) == View.MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
            else View.MeasureSpec.getSize(heightSpec) - pager.paddingTop - pager.paddingBottom - track.paddingTop - track.paddingBottom
        if (height < 2) return null
        // In shortcut entry the function grid may not have been laid out yet. Use the
        // normal proportions (200px cards, 48px gaps on the 1080px keyboard).
        val spacing = pages.readSpacing() ?: ToolbarPager.FunctionGrid(stride * 200 / 1080, stride * 48 / 1080, stride * 48 / 1080)
        val grid = ToolbarEditorGrid(stride, inset, cards.size, spacing.size, spacing.columnGap, height, spacing.rowGap)
        if (grid.size <= 0) return null

        val rows = listOf(first, second)
        val arranged = cards.withIndex().groupBy { grid.row(it.index) }
        if (rows.withIndex().any { (index, row) ->
                val items = arranged[index].orEmpty()
                row.childCount != items.size || items.indices.any { row.getChildAt(it) !== items[it].value }
            }) {
            // Move the actual cards in config order. The plain native filler Views have no action.
            rows.forEach { it.removeAllViews() }
            cards.forEachIndexed { index, view -> rows[grid.row(index)].addView(view) }
        }
        for ((index, row) in rows.withIndex()) {
            val params = row.layoutParams as LinearLayout.LayoutParams
            val top = if (index == 0) 0 else grid.rowGap
            if (params.width != grid.rowWidth || params.height != grid.size || params.weight != 0f || params.topMargin != top) {
                params.width = grid.rowWidth
                params.height = grid.size
                params.weight = 0f
                params.topMargin = top
                row.layoutParams = params
            }
            var end = 0
            for ((slot, item) in arranged[index].orEmpty()) {
                val child = item.layoutParams as LinearLayout.LayoutParams
                val start = grid.start(slot)
                if (child.width != grid.size || child.marginStart != start - end) {
                    child.width = grid.size
                    child.marginStart = start - end
                    item.layoutParams = child
                }
                end = start + grid.size
            }
        }
        return grid
    }

    private class ScrollPages(
        override val view: HorizontalScrollView,
        private val anchors: MutableList<Int>,
        val readCards: () -> List<View>,
        val readSpacing: () -> ToolbarPager.FunctionGrid?,
        private val readSelection: () -> Int,
        private val reportSelection: (Int) -> Unit,
    ) : ToolbarPager.Pages {
        // Keep the platform drag, interruption and computeScroll paths on the same scroller.
        private var snap = ToolbarSnap.DRAG
        val scroller = OverScroller(view.context, { snap.getInterpolation(it) })
        private var grid: ToolbarEditorGrid? = null
        private var alignOnLayout = false
        val ready get() = grid != null
        override val count get() = grid?.count ?: 0
        override val idle get() = scroller.isFinished
        override val rtl = false // The native editor stores physical scrollX offsets.

        init {
            view.layoutDirection = View.LAYOUT_DIRECTION_LTR
            view.isHorizontalFadingEdgeEnabled = false
        }

        fun measured(layout: ToolbarEditorGrid?) {
            val previous = grid
            grid = layout?.takeIf { view.getChildAt(0)?.measuredWidth == it.stride * it.count }
            val ready = grid ?: return
            alignOnLayout = alignOnLayout || previous?.stride != ready.stride || previous.count != ready.count
            anchors.clear()
            repeat(ready.count) { anchors.add(ready.offset(it)) }
        }

        fun alignAfterLayout() {
            if (!alignOnLayout) return
            alignOnLayout = false
            align()
        }

        fun align() {
            if (ready) select(readSelection().coerceIn(0, count - 1), animate = false)
        }

        fun settle(velocityX: Int): Boolean {
            val layout = grid ?: return false
            val mode = if (velocityX == 0) ToolbarSnap.DRAG else ToolbarSnap.FLING
            return scrollToPage(layout.snapPage(view.scrollX, velocityX), ValueAnimator.areAnimatorsEnabled(), mode)
        }

        override fun position(count: Int): Float? {
            val layout = grid?.takeIf { it.count == count } ?: return null
            // Sample the ScrollView's own scroller before the pre-draw indicator reads scrollX.
            if (!idle) view.computeScroll()
            return layout.position(view.scrollX)
        }

        override fun centered(page: Int, position: Float) = view.scrollX == grid?.offset(page)
        override fun stop() { scroller.forceFinished(true) }

        override fun select(page: Int, animate: Boolean) = scrollToPage(page, animate, ToolbarSnap.INDICATOR)

        private fun scrollToPage(page: Int, animate: Boolean, mode: ToolbarSnap): Boolean {
            val x = anchors.getOrNull(page)?.takeIf { ready } ?: return false
            if (readSelection() != page) reportSelection(page)
            val dx = x - view.scrollX
            if (animate && dx != 0) {
                // Use the ScrollView's scroller directly so quick consecutive snaps never fall
                // into smoothScrollTo's 250ms jump path.
                snap = mode
                scroller.startScroll(view.scrollX, 0, dx, 0,
                    mode.duration(dx, view.width, view.resources.displayMetrics.densityDpi))
                view.postInvalidateOnAnimation()
            } else {
                stop()
                view.scrollTo(x, 0)
            }
            return true
        }
    }
}

/** Each page is a row-major 4×2 grid, relative to the track's leading padding. */
internal class ToolbarEditorGrid(
    val stride: Int, inset: Int, items: Int, preferredSize: Int, preferredGap: Int, height: Int, preferredRowGap: Int,
) {
    val count = pageCount(items)
    val rowWidth = stride * count - inset
    private val usable = stride - inset
    private val gap = minOf(preferredGap, usable / 8)
    val rowGap = minOf(preferredRowGap, height / 4)
    val size = minOf(preferredSize, (usable - gap * (COLUMNS - 1)) / COLUMNS, (height - rowGap) / 2)
    private val leading = (usable - size * COLUMNS - gap * (COLUMNS - 1)) / 2

    fun row(item: Int): Int = item % PAGE_SIZE / COLUMNS
    fun start(item: Int): Int = offset(item / PAGE_SIZE) + leading + item % COLUMNS * (size + gap)
    fun offset(page: Int): Int = page * stride
    fun position(scrollX: Int): Float = (scrollX.toFloat() / stride).coerceIn(0f, count - 1f)

    /** Like PagerSnapHelper: closest center, or the next center in the fling direction. */
    fun snapPage(scrollX: Int, velocityX: Int): Int {
        val x = scrollX.coerceIn(0, offset(count - 1))
        val left = x / stride
        val remainder = x % stride
        val advance = remainder != 0 && (velocityX > 0 || velocityX == 0 && remainder > stride / 2)
        return left + if (advance) 1 else 0
    }

    companion object {
        private const val COLUMNS = 4
        private const val PAGE_SIZE = 2 * COLUMNS
        fun pageCount(items: Int): Int = ((items + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
    }
}
