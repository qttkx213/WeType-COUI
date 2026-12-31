// PageIndicator drawing adapted from suqi8/coui at 0f870e322242f25de6302e4cee6760146d014da0.
// Copyright 2026, compose-coui-ui contributors
// SPDX-License-Identifier: Apache-2.0
package local.wetype.couiglass

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.itos.coui.effect.CouiContour
import com.itos.coui.effect.CouiContourStyle
import com.itos.coui.segmentbutton.CouiSegmentedControlDefaults
import com.itos.coui.shape.CouiCapsuleShape
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Shared capsule for the logo panel and the native toolbar editor. */
internal object ToolbarPager {
    private const val HOST = "com.tencent.wetype.plugin.hld."
    private const val PAGER = 0x7f09029c
    internal const val PANEL = 0x7f09048b
    private const val DOT_ROW = 0x7f0904f6
    private const val FIRST_PAGE_ROW = 0x7f090317 // line1
    private const val SECOND_PAGE_ROW = 0x7f090318 // line2
    private const val PLUS_PAGE_COLUMN = 0x7f0903d7 // plus_left
    private const val FIRST_TOOL = 0x7f09046b
    private const val LAST_TOOL = 0x7f09048a
    private const val TEXT_TO_IMAGE = 0x7f090494
    private const val SCROLL_STATE_IDLE = 0
    private const val SCROLL_STATE_DRAGGING = 1
    private const val MAX_PAGES = 4

    /** A card inside a swipeable toolbar page. */
    @JvmStatic
    fun isPagerCard(view: View): Boolean {
        val row = view.parent as? View ?: return false
        return when (row.hostId) {
            FIRST_PAGE_ROW, SECOND_PAGE_ROW, PLUS_PAGE_COLUMN ->
                (view.hostId in FIRST_TOOL..LAST_TOOL || view.hostId == TEXT_TO_IMAGE) && isUnder(row, PAGER)
            else -> false
        }
    }

    @JvmStatic
    fun isPageButton(view: View): Boolean = isPagerCard(view) || ToolbarEditor.isCard(view)

    private fun isUnder(view: View, ancestorId: Int): Boolean {
        var current: View? = view
        while (current != null) {
            if (current.hostId == ancestorId) return true
            current = current.parent as? View
        }
        return false
    }

    internal fun functionIndicatorAnchor(panel: View): View? = panel.findHostViewById(DOT_ROW)

    internal data class FunctionGrid(val size: Int, val columnGap: Int, val rowGap: Int)

    /** Read the actual four-column layout without touching the logo pager or its adapter. */
    internal fun functionGrid(panel: View): FunctionGrid? {
        val pager = panel.findHostViewById<ViewGroup>(PAGER) ?: return null
        for (index in 0 until pager.childCount) {
            val page = pager.getChildAt(index)
            val top = page.findHostViewById<ViewGroup>(FIRST_PAGE_ROW) ?: continue
            val bottom = page.findHostViewById<ViewGroup>(SECOND_PAGE_ROW) ?: continue
            if (top.childCount != 4 || bottom.childCount == 0) continue
            val first = top.getChildAt(0)
            val next = top.getChildAt(1)
            val lower = bottom.getChildAt(0)
            if (!isPagerCard(first) || !isPagerCard(next) || first.width <= 0 || first.width != next.width || lower.height <= 0) continue
            val gap = maxOf(first.left, next.left) - minOf(first.right, next.right)
            val rowGap = bottom.top + lower.top - top.top - first.bottom
            if (gap >= 0 && rowGap >= 0) return FunctionGrid(first.width, gap, rowGap)
        }
        return null
    }

    // The host can reapply its skin to existing cards without rebinding a page.
    @JvmStatic
    fun needsCardRepair(style: KeyboardStyle, root: View): Boolean {
        val panel = root.findHostViewById<View>(PANEL) ?: return false
        if (!style.visible(panel)) return false
        val pager = panel.findHostViewById<ViewGroup>(PAGER)
        if (pager != null && style.visible(pager)) {
            for (index in 0 until pager.childCount) {
                val page = pager.getChildAt(index)
                if (rowNeedsRepair(style, page.findHostViewById(FIRST_PAGE_ROW)) ||
                    rowNeedsRepair(style, page.findHostViewById(SECOND_PAGE_ROW)) ||
                    rowNeedsRepair(style, page.findHostViewById(PLUS_PAGE_COLUMN))) return true
            }
        }
        return ToolbarEditor.needsCardRepair(style, panel)
    }

    private fun rowNeedsRepair(style: KeyboardStyle, row: ViewGroup?): Boolean {
        if (row == null || !style.visible(row)) return false
        for (index in 0 until row.childCount) {
            val card = row.getChildAt(index)
            val background = card.background
            if (card.visibility == View.VISIBLE && card.alpha > 0f && isPagerCard(card) &&
                background !is ButtonBackground && !KeyboardBackdrop.isBlurDrawable(background)) return true
        }
        return false
    }

    @JvmStatic
    @Throws(ReflectiveOperationException::class)
    fun install(module: WeTypeModule, loader: ClassLoader) {
        val keyboard = Class.forName(HOST + "keyboard.S10SettingsKeyboard", false, loader)
        val pager = Class.forName(HOST + "view.settingkeyboard.S10SettingRecyclerView", false, loader)
        val adapter = Class.forName(HOST + "view.settingkeyboard.e", false, loader)
        val holder = Class.forName(HOST + "view.settingkeyboard.o", false, loader)
        val native = NativePages(keyboard, pager)
        val attach = DrawHooks.method(keyboard, "onAttachedToWindow", Void.TYPE)
        val bind = DrawHooks.method(adapter, "h", Void.TYPE, holder, Int::class.javaPrimitiveType)
        val attachPage = DrawHooks.method(adapter, "j", Void.TYPE, holder)
        val itemView = holder.getField("itemView")
        module.intercept(native.scrollStateChanged) { chain ->
            val view = chain.thisObject
            if (view is ViewGroup && view.hostId == PAGER && native.type.isInstance(view)) {
                val state = chain.getArg(0) as Int
                // RecyclerView enters DRAGGING during interception, before offsetting any child.
                if (state != SCROLL_STATE_IDLE) module.style()?.motion()?.releaseUnder(view)
                if (state == SCROLL_STATE_DRAGGING) indicatorFor(view)?.yieldToNative()
                if (state == SCROLL_STATE_IDLE) indicatorFor(view)?.postInvalidateOnAnimation()
            }
            chain.proceed()
        }
        module.intercept(attach) { chain ->
            val result = chain.proceed()
            mount(module, chain.thisObject as View, native)
            result
        }
        // A cached holder can reattach without a bind, before its detached press has been removed.
        for (method in listOf(bind, attachPage)) {
            module.intercept(method) { chain ->
                module.style()?.motion()?.cancelUnder(itemView.get(chain.getArg(0)) as View)
                val result = chain.proceed()
                module.style()?.refresh()
                result
            }
        }
        try {
            ToolbarEditor.install(module, loader)
        } catch (error: ReflectiveOperationException) {
            module.warn("Using original toolbar editor page indicator", error)
        } catch (error: RuntimeException) {
            module.warn("Using original toolbar editor page indicator", error)
        } catch (error: LinkageError) {
            module.warn("Using original toolbar editor page indicator", error)
        }
        try {
            KeyboardChooser.install(module, loader)
        } catch (error: ReflectiveOperationException) {
            module.warn("Using original keyboard chooser layout", error)
        } catch (error: RuntimeException) {
            module.warn("Using original keyboard chooser layout", error)
        } catch (error: LinkageError) {
            module.warn("Using original keyboard chooser layout", error)
        }
    }

    private fun mount(module: WeTypeModule, keyboard: View, native: NativePages) {
        val panel = keyboard.findHostViewById<ViewGroup>(PANEL) ?: return
        val pager = panel.findHostViewById<ViewGroup>(PAGER) ?: return
        val dots = panel.findHostViewById<ViewGroup>(DOT_ROW) ?: return
        if (pager.parent?.parent !== panel || !native.type.isInstance(pager)) return
        mountIndicator(module, RecyclerPages(keyboard, pager, native), dots)
    }

    internal interface Pages {
        val view: ViewGroup
        val count: Int
        val idle: Boolean
        val rtl: Boolean
        fun position(count: Int): Float?
        fun centered(page: Int, position: Float): Boolean
        fun stop() = Unit
        fun select(page: Int, animate: Boolean): Boolean
    }

    internal fun indicatorFor(pager: ViewGroup): Indicator? {
        val container = pager.parent?.parent as? ViewGroup ?: return null
        for (index in 0 until container.childCount) {
            val indicator = container.getChildAt(index) as? Indicator ?: continue
            if (indicator.pages.view === pager) return indicator
        }
        return null
    }

    internal fun mountIndicator(module: WeTypeModule, pages: Pages, dots: ViewGroup, alignTo: View? = null) {
        val column = pages.view.parent as? View ?: return
        val container = column.parent as? ViewGroup ?: return
        val anchor = if (dots.parent === column) column else dots
        val index = container.indexOfChild(anchor)
        if (index < 0 || indicatorFor(pages.view) != null) return
        val density = dots.resources.displayMetrics.density
        // Keep the touch target anchored to the stock row. The spring can leave this rectangle.
        container.addView(Indicator(module, pages, dots, column, alignTo), index + 1, ViewGroup.LayoutParams(
            (96f * density).roundToInt(), (48f * density).roundToInt(),
        ))
    }

    private class NativePages(keyboard: Class<*>, val type: Class<*>) {
        private val recycler = type.superclass ?: throw NoSuchMethodException("S10 pager superclass")
        val count = DrawHooks.method(type, "getPageNum", Int::class.javaPrimitiveType)
        val position = DrawHooks.method(recycler, "getChildAdapterPosition", Int::class.javaPrimitiveType, View::class.java)
        val scrollState = DrawHooks.method(recycler, "getScrollState", Int::class.javaPrimitiveType)
        val scrollStateChanged = DrawHooks.method(
            recycler, "dispatchOnScrollStateChanged", Void.TYPE, Int::class.javaPrimitiveType,
        )
        val stop = DrawHooks.method(recycler, "stopScroll", Void.TYPE)
        val jump = DrawHooks.method(recycler, "scrollToPosition", Void.TYPE, Int::class.javaPrimitiveType)
        val smooth = DrawHooks.method(
            recycler, "smoothScrollBy", Void.TYPE, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Interpolator::class.java, Int::class.javaPrimitiveType,
        )
        val reportSelection = DrawHooks.method(keyboard, "T0", Void.TYPE, Int::class.javaPrimitiveType)
    }

    private class RecyclerPages(
        private val keyboard: View,
        override val view: ViewGroup,
        private val native: NativePages,
    ) : Pages {
        override val count get() = native.count.invoke(view) as Int
        override val idle get() = native.scrollState.invoke(view) == SCROLL_STATE_IDLE
        override val rtl get() = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        private val pageWidth get() = view.width - view.paddingLeft - view.paddingRight

        override fun position(count: Int): Float? {
            if (pageWidth <= 0) return null
            for (index in 0 until view.childCount) {
                val child = view.getChildAt(index)
                if (child.width <= 0) continue
                val page = native.position.invoke(view, child) as Int
                if (page !in 0 until count) continue
                val leadingEdge = if (rtl) view.width - view.paddingRight - child.right
                    else child.left - view.paddingLeft
                return (page - leadingEdge.toFloat() / pageWidth).coerceIn(0f, (count - 1).toFloat())
            }
            return null
        }

        override fun centered(page: Int, position: Float) = abs(position - page) * pageWidth < 2f
        override fun stop() { native.stop.invoke(view) }
        override fun select(page: Int, animate: Boolean): Boolean {
            native.reportSelection.invoke(keyboard, page)
            val current = if (animate) position(count) else null
            if (current == null) {
                native.jump.invoke(view, page)
            } else {
                // A known offset avoids LinearSmoothScroller's separate seek phase for off-screen dots.
                val dx = ((page - current) * pageWidth).roundToInt()
                val snap = ToolbarSnap.INDICATOR
                native.smooth.invoke(view, if (rtl) -dx else dx, 0, snap,
                    snap.duration(dx, view.width, view.resources.displayMetrics.densityDpi))
            }
            return true
        }
    }

    internal class Indicator(
        private val module: WeTypeModule,
        val pages: Pages,
        private val stockRow: ViewGroup,
        private val column: View,
        private val alignTo: View?,
    ) : View(stockRow.context) {
        private val pager get() = pages.view
        private val density = resources.displayMetrics.density
        private val trace = PageIndicatorTrace(density)
        private val glass = IndicatorCapsule(density)
        private val glassBounds = RectF()
        private val pressBounds = Rect()
        private val location = IntArray(2)
        private val motion = IconButtonMotion(::redrawMotion)
        private var overlayHost: View? = null
        private val placement = Matrix()
        private val deformation = Matrix()
        private val projected = RectF()
        private val floatingFace = object : Drawable() {
            override fun draw(canvas: Canvas) {
                val host = overlayHost ?: return
                if (module.style()?.visible(pager) != true) return
                drawCapsule(canvas, host)
            }

            override fun setAlpha(alpha: Int) = Unit
            override fun setColorFilter(colorFilter: ColorFilter?) = Unit
            @Deprecated("Deprecated in Android")
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        }
        private val slop = min(ViewConfiguration.get(context).scaledTouchSlop.toFloat(), trace.step / 3f)
        private val gesture = IndicatorGesture(slop)
        private var stockAlpha = 1f
        private var stockAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        private var observer: ViewTreeObserver? = null
        private var failed = false
        private var pageCount = 0
        private var pagerWidth = 0
        private var position = 0f
        private var dark = false
        private var touchTop = 0f
        private var pointer = -1
        private var startPage = 0
        private var tappedPage = -1
        private val steps = ToolbarPageSteps()
        private var scheduledPage = -1
        private val runStep = Runnable {
            val page = scheduledPage
            scheduledPage = -1
            if (isShown && page >= 0 && selectPage(page)) postInvalidateOnAnimation()
            else steps.clear()
        }
        private val rtl get() = pages.rtl
        private val hitHalfWidth get() = maxOf(28f * density, glassBounds.width() / 2f)
        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            if (!failed) {
                try {
                    updateFromPager()
                } catch (error: ReflectiveOperationException) {
                    useStockIndicator(error)
                }
            }
            true
        }

        init {
            visibility = INVISIBLE
            isFocusable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            observer = viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
        }

        override fun onDetachedFromWindow() {
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
            observer = null
            showIndicator(false)
            super.onDetachedFromWindow()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (pageCount >= 2) layoutCapsule(pageCount)
        }

        private fun layoutCapsule(count: Int) {
            val cx = width / 2f
            val cy = height / 2f
            val halfWidth = ((count - 1) * trace.step + trace.diameter) / 2f + 18f * density
            val halfHeight = 14f * density
            glassBounds.set(cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight)
            glassBounds.round(pressBounds)
            glass.resize(glassBounds.width(), glassBounds.height())
        }

        private fun updateFromPager() {
            val style = module.style()
            if (style == null || !style.draws(pager) || !style.visible(pager) ||
                !stockRow.isShown || stockRow.height == 0 || width == 0 || height == 0) {
                showIndicator(false)
                return
            }
            val count = pages.count
            val current = if (count in 2..MAX_PAGES) pages.position(count) else null
            if (current == null) {
                showIndicator(false)
                return
            }
            val inColumn = stockRow.parent === column
            val centerX = (if (inColumn) column.x else 0f) + stockRow.x + stockRow.width / 2f
            val centerY = referenceCenterY() ?: ((if (inColumn) column.y else 0f) + stockRow.y + stockRow.height / 2f)
            val indicatorTop = centerY - height / 2f
            translationX = centerX - width / 2f - left
            translationY = indicatorTop - top
            // Leave the bottom toolbar buttons tappable in a shorter keyboard layout.
            val pageBottom = column.y + pager.y + pager.height - pager.paddingBottom
            touchTop = (pageBottom - indicatorTop).coerceAtLeast(0f)
            showIndicator(true)
            val newDark = style.dark()
            if (pageCount != count || pagerWidth != pager.width) {
                resetGesture()
                layoutCapsule(count)
                pagerWidth = pager.width
            }
            if (pageCount != count || position != current || dark != newDark) {
                pageCount = count
                position = current
                dark = newDark
                invalidate()
                if (overlayHost != null) floatingFace.invalidateSelf()
            }
            advance(current)
        }

        private fun referenceCenterY(): Float? {
            val anchor = alignTo?.takeIf { it.isLaidOut && it.height > 0 } ?: return null
            val localParent = parent as? View ?: return null
            val referenceParent = anchor.parent as? View ?: return null
            if (referenceParent.width != localParent.width || referenceParent.height != localParent.height) return null
            anchor.getLocationInWindow(location)
            val center = location[1] + anchor.height / 2f
            localParent.getLocationInWindow(location)
            return center - location[1]
        }

        private fun showIndicator(show: Boolean) {
            if (show == (visibility == VISIBLE)) return
            if (show) {
                stockAlpha = stockRow.alpha
                stockAccessibility = stockRow.importantForAccessibility
                stockRow.alpha = 0f
                stockRow.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else {
                stockRow.alpha = stockAlpha
                stockRow.importantForAccessibility = stockAccessibility
                motion.clear()
                lowerFace()
                resetGesture()
            }
            visibility = if (show) VISIBLE else INVISIBLE
        }

        private fun useStockIndicator(error: ReflectiveOperationException) {
            failed = true
            showIndicator(false)
            module.warn("Using original toolbar page indicator", error)
        }

        override fun onDraw(canvas: Canvas) {
            if (overlayHost == null) drawCapsule(canvas, null)
        }

        // CouiTouchMotion can move up to 28 dp in either direction. The 48 dp hit view
        // leaves just 10 dp above/below the face, and the editor has a clipped parent.
        // Move all drawing to the keyboard overlay until the COUI springs settle.
        private fun liftFace() {
            val host = module.style()?.animationRoot() ?: return
            if (host === overlayHost) return
            lowerFace()
            overlayHost = host
            floatingFace.setBounds(0, 0, host.width, host.height)
            host.overlay.add(floatingFace)
            invalidate()
        }

        private fun lowerFace() {
            val host = overlayHost ?: return
            overlayHost = null
            host.overlay.remove(floatingFace)
            invalidate()
        }

        private fun redrawMotion() {
            if (overlayHost == null) return
            if (motion.sample(this) == null) lowerFace() else floatingFace.invalidateSelf()
        }

        private fun drawCapsule(canvas: Canvas, host: View?) {
            if (pageCount < 2) return
            val cx = width / 2f
            val cy = height / 2f
            val saved = canvas.save()
            try {
                val press = motion.sample(this)
                if (host != null) {
                    KeyboardLayers.localToRoot(this, host, placement)
                    if (press != null) {
                        press.transform(deformation, cx, cy)
                        placement.preConcat(deformation)
                    }
                    placement.mapRect(projected, glassBounds)
                    placement.postTranslate(
                        indicatorCorrection(projected.left, projected.right, host.width),
                        indicatorCorrection(projected.top, projected.bottom, host.height),
                    )
                    canvas.concat(placement)
                } else if (press != null) {
                    press.transform(deformation, cx, cy)
                    canvas.concat(deformation)
                }
                val style = module.style()
                val tones = style?.appearance()?.tones
                val transform = if (host != null) placement else if (press != null) deformation else null
                glass.draw(canvas, glassBounds, dark, tones, style?.material()?.at(host ?: this), transform)
                canvas.translate(cx, cy)
                if (rtl) canvas.scale(-1f, 1f)
                trace.draw(canvas, pageCount, position, dark, tones)
            } finally {
                canvas.restoreToCount(saved)
            }
        }

        private fun pageOffset(dx: Float, pixelsPerPage: Float): Float = (if (rtl) -dx else dx) / pixelsPerPage

        private fun updateDragTarget(dx: Float) {
            // Move by the space between dots; keep the outer capsule as a larger hit area.
            steps.dragTo(startPage + pageOffset(dx, trace.step), pageCount)
            postInvalidateOnAnimation()
        }

        fun yieldToNative() = resetGesture()

        private fun advance(current: Float) {
            if (!steps.active || scheduledPage >= 0 || !pages.idle) return
            val page = current.roundToInt()
            val next = steps.next(page, pages.centered(page, current), gesture.paging)
            if (next < 0) return
            // Let this draw show the previous page at rest, even when animations are off.
            scheduledPage = next
            postOnAnimation(runStep)
        }

        private fun nearestPage(x: Float): Int =
            ((pageCount - 1) / 2f + pageOffset(x - width / 2f, trace.step)).roundToInt().coerceIn(0, pageCount - 1)

        override fun onTouchEvent(event: MotionEvent): Boolean = try {
            handleTouch(event)
        } catch (error: ReflectiveOperationException) {
            useStockIndicator(error)
            false
        }

        private fun handleTouch(event: MotionEvent): Boolean {
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                if (visibility != VISIBLE || pageCount < 2 || event.y < touchTop ||
                    abs(event.x - width / 2f) > hitHalfWidth) return false
                resetGesture()
                gesture.begin(event.rawX, event.rawY)
                pointer = event.getPointerId(0)
                motion.down(this, this, pressBounds, event, 0)
                liftFace()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            if (pointer < 0) return false
            val index = event.findPointerIndex(pointer)
            if (index < 0 || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN ||
                action == MotionEvent.ACTION_POINTER_UP && event.actionIndex == index ||
                action == MotionEvent.ACTION_UP && (event.flags and MotionEvent.FLAG_CANCELED) != 0) {
                val wasDragging = gesture.paging
                clearTouch()
                if (wasDragging) {
                    steps.aim(startPage, adjacent = true)
                    postInvalidateOnAnimation()
                }
                return true
            }
            if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) return true
            if (action == MotionEvent.ACTION_MOVE) motion.update(this, event)
            if (gesture.move(event.getRawX(index), event.getRawY(index))) {
                module.style()?.motion()?.releaseUnder(pager)
                pages.stop()
                startPage = (pages.position(pageCount) ?: position).roundToInt()
                steps.aim(startPage, adjacent = true)
            }
            if (gesture.paging) updateDragTarget(gesture.dx)
            if (action == MotionEvent.ACTION_UP) {
                val tap = gesture.tap
                clearTouch(event)
                if (tap) {
                    tappedPage = nearestPage(event.getX(index))
                    performClick()
                }
            }
            return true
        }

        private fun clearTouch(event: MotionEvent? = null) {
            if (pointer >= 0) {
                motion.sample(this)?.release(event)
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            pointer = -1
            gesture.reset()
        }

        private fun resetGesture() {
            clearTouch()
            steps.clear()
            if (scheduledPage >= 0) {
                removeCallbacks(runStep)
                scheduledPage = -1
            }
        }

        private fun selectPage(page: Int): Boolean {
            if (visibility != VISIBLE || page !in 0 until pageCount) return false
            return try {
                module.style()?.motion()?.releaseUnder(pager)
                pages.select(page, ValueAnimator.areAnimatorsEnabled())
            } catch (error: ReflectiveOperationException) {
                useStockIndicator(error)
                false
            }
        }

        private fun aimForPage(page: Int): Boolean {
            if (page !in 0 until pageCount) return false
            resetGesture()
            steps.aim(page, adjacent = false)
            postInvalidateOnAnimation()
            return true
        }

        override fun performClick(): Boolean {
            val handled = super.performClick()
            val page = tappedPage
            tappedPage = -1
            return aimForPage(page) || handled
        }

        override fun getAccessibilityClassName(): CharSequence = "android.widget.SeekBar"

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            if (pageCount < 2) return
            val current = position.roundToInt()
            info.isScrollable = true
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 1f, pageCount.toFloat(), current + 1f,
            )
            if (current > 0) info.addAction(ACTION_SCROLL_BACKWARD)
            if (current < pageCount - 1) info.addAction(ACTION_SCROLL_FORWARD)
            info.addAction(ACTION_SET_PROGRESS)
        }

        override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
            if (visibility != VISIBLE || pageCount < 2) return super.performAccessibilityAction(action, arguments)
            val current = position.roundToInt()
            val target = when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> current - 1
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> current + 1
                ACTION_SET_PROGRESS.id -> {
                    val value = arguments?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN)
                    if (value == null || !value.isFinite()) return false
                    value.coerceIn(1f, pageCount.toFloat()).roundToInt() - 1
                }
                else -> return super.performAccessibilityAction(action, arguments)
            }
            return aimForPage(target)
        }
    }
}

/** Only the outer keyboard bounds constrain the moving capsule. */
internal fun indicatorCorrection(start: Float, end: Float, extent: Int): Float =
    maxOf(0f, -start) - maxOf(0f, end - extent)

/** All drags drive COUI motion. Only horizontal travel can start a page change,
 * and a vertical excursion cannot turn back into a dot tap on release. */
internal class IndicatorGesture(private val slop: Float) {
    private var x = 0f
    private var y = 0f
    var dx = 0f
        private set
    var paging = false
        private set
    var tap = false
        private set

    fun begin(startX: Float, startY: Float) {
        reset()
        x = startX
        y = startY
        tap = true
    }

    /** True exactly once, when horizontal tracking takes control of the pager. */
    fun move(currentX: Float, currentY: Float): Boolean {
        dx = currentX - x
        if (abs(dx) > slop || abs(currentY - y) > slop) tap = false
        if (paging || abs(dx) <= slop) return false
        paging = true
        return true
    }

    fun reset() {
        dx = 0f
        paging = false
        tap = false
    }
}

/** Mirror the host RecyclerView's idle correction, PagerSnapHelper fling and dot scroll. */
internal enum class ToolbarSnap : Interpolator {
    DRAG, FLING, INDICATOR;

    fun duration(dx: Int, width: Int, dpi: Int): Int {
        val distance = abs(dx)
        if (distance == 0) return 0
        if (this == DRAG) return ((1f + distance.toFloat() / width) * 300f).toInt().coerceAtMost(2000)
        // LinearSmoothScroller uses 25 ms/inch; PagerSnapHelper uses 100 and caps travel at 100 ms.
        val speed = if (this == FLING) 100f else 25f
        val travel = ceil(distance * (speed / dpi)).toInt()
        return ceil((if (this == FLING) min(100, travel) else travel) / .3356).toInt()
    }

    override fun getInterpolation(input: Float): Float {
        val t = 1f - input
        return if (this == DRAG) 1f - t * t * t * t * t else 1f - t * t
    }
}

/** One pending snap at a time. A new finger sample may change the destination, not that snap. */
internal class ToolbarPageSteps {
    private var target = -1
    private var pending = -1
    private var adjacent = true
    val active get() = target >= 0

    fun aim(page: Int, adjacent: Boolean) {
        target = page
        this.adjacent = adjacent
    }

    fun dragTo(sample: Float, count: Int) {
        if (!active) return
        // Cross different thresholds in each direction so small reversals keep the current target.
        while (target < count - 1 && sample >= target + .6f) target++
        while (target > 0 && sample <= target - .6f) target--
    }

    fun next(page: Int, centered: Boolean, dragging: Boolean): Int {
        if (!active || pending >= 0 && (!centered || page != pending)) return -1
        pending = -1
        if (centered && page == target) {
            if (!dragging) clear()
            return -1
        }
        pending = when {
            !centered -> page
            adjacent -> page + (target - page).coerceIn(-1, 1)
            else -> target
        }
        return pending
    }

    fun clear() {
        target = -1
        pending = -1
    }
}

/** COUI-Kit capsule tint and contour over the IME's existing backdrop. */
internal class IndicatorCapsule(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private var size = Size.Zero
    private var outline = Path()
    private var contour: CouiContour? = null
    private var shaderFailed = false

    fun resize(width: Float, height: Float) {
        val next = Size(width, height)
        if (size == next) return
        size = next
        val shape = CouiCapsuleShape.createOutline(size, LayoutDirection.Ltr, pixels) as Outline.Generic
        outline = shape.path.asAndroidPath()
        rim.shader = LinearGradient(0f, 0f, 0f, height,
            intArrayOf(0xA0FFFFFF.toInt(), 0x27FFFFFF, 0x82FFFFFF.toInt()),
            floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    }

    fun draw(canvas: Canvas, bounds: RectF, dark: Boolean, tones: BoardTones? = null,
        surface: KeySurface? = null, placement: Matrix? = null) {
        val tint = tones?.control ?: CouiGlass.segment(dark, 144)
        val rimStrength = if (dark) .85f else 1f
        val shader = if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && !shaderFailed) {
            try {
                val effect = contour ?: CouiContour(style = CouiContourStyle.Button).also { contour = it }
                val material = if (dark) darkMaterial else lightMaterial
                effect.shader(size, density, size.height / 2f, 1f, Color(tint),
                    material.innerGlowAlpha, material.edgeAlpha * rimStrength, 1f, 1.6f * density)
            } catch (_: RuntimeException) {
                shaderFailed = true
                null
            } catch (_: LinkageError) {
                shaderFailed = true
                null
            }
        } else null
        fill.shader = shader
        fill.color = if (shader == null) tint else 0xFFFFFFFF.toInt()
        val saved = canvas.save()
        try {
            canvas.translate(bounds.left, bounds.top)
            surface?.drawPicture(canvas, outline, bounds.left, bounds.top, placement)
            canvas.drawPath(outline, fill)
            if (shader == null) {
                canvas.clipPath(outline)
                rim.alpha = (255 * rimStrength).roundToInt()
                canvas.drawPath(outline, rim)
            }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    companion object {
        private val pixels = Density(1f)
        private val lightMaterial = CouiSegmentedControlDefaults.material(false)
        private val darkMaterial = CouiSegmentedControlDefaults.material(true)
    }
}

// Both pagers fit within the full-size window of COUI dots.
internal class PageIndicatorTrace(density: Float) {
    val step = 12f * density
    val diameter = 6f * density
    private val radius = diameter / 2f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ease = PathInterpolator(.33f, 0f, .67f, 1f)
    private val colors = ArgbEvaluator()
    private val trace = Path()
    private val upperCutout = Path()
    private val lowerCutout = Path()
    private val mirrorY = Matrix().apply { setScale(1f, -1f) }

    fun draw(canvas: Canvas, count: Int, position: Float, dark: Boolean, tones: BoardTones? = null) {
        val ink = tones?.ink ?: if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        val dotColor = CouiPalette.fade(ink, if (dark) 77 else 66)
        val traceColor = CouiPalette.fade(ink, 230)
        val first = -(count - 1) * step / 2f
        val page = position.toInt()
        val offset = position - page
        val betweenPages = offset > 0f
        for (index in 0 until count) {
            if (betweenPages && (index == page || index == page + 1)) continue
            paint.color = if (index == page) traceColor else dotColor
            canvas.drawCircle(first + index * step, 0f, radius, paint)
        }
        if (!betweenPages) return

        val distance = min(offset, 1f - offset)
        val move = (ease.getInterpolation(((distance - .05f) / .45f).coerceIn(0f, 1f)) / 2f)
            .coerceIn(.005f, .495f)
        val left = first + page * step
        val right = left + step
        val depart = if (offset <= .5f) left + 2f * move * step else left
        val arrive = if (offset > .5f) right - 2f * move * step else right
        val neck = 1f - 2f * move
        val contactX = radius * neck
        val contactY = sqrt(radius * radius - contactX * contactX)
        val middle = (depart + arrive) / 2f
        val controlY = -(radius * radius - (middle - depart) * contactX) / contactY
        val angle = Math.toDegrees(asin(neck).toDouble()).toFloat()

        upperCutout.rewind()
        upperCutout.moveTo(left - radius, 0f)
        upperCutout.arcTo(left - radius, -radius, left + radius, radius, 180f, 90f, false)
        upperCutout.lineTo(depart, -radius)
        upperCutout.arcTo(depart - radius, -radius, depart + radius, radius, 270f, angle, false)
        upperCutout.quadTo(middle, controlY, arrive - contactX, -contactY)
        upperCutout.arcTo(arrive - radius, -radius, arrive + radius, radius, 270f - angle, angle, false)
        upperCutout.lineTo(right, -radius)
        upperCutout.arcTo(right - radius, -radius, right + radius, radius, 270f, 90f, false)
        upperCutout.lineTo(right + radius, -radius)
        upperCutout.lineTo(left - radius, -radius)
        upperCutout.close()
        upperCutout.transform(mirrorY, lowerCutout)

        trace.rewind()
        trace.addRect(left - radius, -radius, right + radius, radius, Path.Direction.CW)
        trace.op(upperCutout, Path.Op.DIFFERENCE)
        trace.op(lowerCutout, Path.Op.DIFFERENCE)
        paint.color = traceColor
        if (distance >= .05f) {
            canvas.drawPath(trace, paint)
            return
        }
        val faded = colors.evaluate(distance / .05f, dotColor, traceColor) as Int
        val saved = canvas.save()
        canvas.clipRect(left - radius - 1f, -radius - 1f, middle, radius + 1f)
        paint.color = if (offset <= .5f) traceColor else faded
        canvas.drawPath(trace, paint)
        canvas.restoreToCount(saved)
        val other = canvas.save()
        canvas.clipRect(middle, -radius - 1f, right + radius + 1f, radius + 1f)
        paint.color = if (offset > .5f) traceColor else faded
        canvas.drawPath(trace, paint)
        canvas.restoreToCount(other)
    }
}
