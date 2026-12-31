package local.wetype.couiglass

import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.itos.coui.swipereveal.CouiSwipeRevealDefaults
import io.github.libxposed.api.XposedInterface
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class ClipboardRowKind(val scrollId: Int, val cardId: Int, val textId: Int,
                                    val menuId: Int, val confirmId: Int, val moreId: Int) {
    CLIPBOARD(KeyboardStyle.CLIPBOARD_ACTION_SCROLL, KeyboardStyle.CLIPBOARD_ENTRY, KeyboardStyle.CLIPBOARD_TEXT,
        0x7f090133, 0x7f090135, 0x7f090149),
    PHRASE(KeyboardStyle.PHRASE_ACTION_SCROLL, KeyboardStyle.PHRASE_ENTRY, KeyboardStyle.PHRASE_TEXT,
        0x7f090184, 0x7f090186, 0x7f09019f);

    companion object {
        @JvmStatic fun forScroll(id: Int) = when (id) {
            CLIPBOARD.scrollId -> CLIPBOARD
            PHRASE.scrollId -> PHRASE
            else -> null
        }

        @JvmStatic fun isMenu(id: Int) = id == CLIPBOARD.menuId || id == PHRASE.menuId
    }
}

/** 宿主持有展开、删除确认和列表互斥；这里只接管横向位移。 */
internal class ClipboardRows(private val style: KeyboardStyle) : View.OnAttachStateChangeListener {
    companion object {
        private const val MORE_LABEL = "更多操作"
        private var installed = false

        @JvmStatic
        fun install(module: WeTypeModule) {
            val method = DrawHooks.method(HorizontalScrollView::class.java, "smoothScrollTo", Void.TYPE,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            module.intercept(method) { chain ->
                val row = chain.thisObject as HorizontalScrollView
                if (ClipboardRowKind.forScroll(row.hostId) != null && chain.getArg(1) == 0 &&
                    module.style()?.settleClipboardRow(row, chain.getArg(0) as Int) == true) null
                else chain.proceed()
            }
            installed = true
        }
    }

    private class Row(val kind: ClipboardRowKind, val scroll: HorizontalScrollView, val card: View,
                      val menu: ViewGroup, val confirm: View, val more: ImageView) {
        var spring: SpringAnimation? = null
        val open get() = (spring?.spring?.finalPosition ?: scroll.scrollX.toFloat()) > 0f
        val originalLabel = more.contentDescription
        var iconAlpha = more.drawable?.alpha ?: 255

        fun hideIcon() {
            // WeImageView 会在换肤时重设 Drawable 的透明度。保留 View 本身及无障碍点击入口。
            more.drawable?.takeIf { it.alpha != 0 }?.let {
                iconAlpha = it.alpha
                it.mutate().alpha = 0
            }
            if (more.contentDescription.isNullOrEmpty()) more.contentDescription = MORE_LABEL
        }

        fun restore() {
            more.drawable?.takeIf { it.alpha == 0 }?.alpha = iconAlpha
            if (more.contentDescription == MORE_LABEL) more.contentDescription = originalLabel
            spring?.let {
                it.cancel()
                scroll.scrollTo(it.spring.finalPosition.roundToInt(), 0)
            }
        }
    }

    private class Touch(val row: Row, val handle: Boolean, val hiddenButton: Boolean, val actionButton: Boolean,
                        val childScroller: View?, event: MotionEvent) {
        val x = event.x
        val y = event.y
        val slop = ViewConfiguration.get(row.scroll.context).scaledTouchSlop
        val velocity = VelocityTracker.obtain().apply { addMovement(event) }
        val wasOpen = row.open
        var gesture = ClipboardGesture.PENDING
        var start = 0
        var limit = 0
    }

    private val bounds = Rect()
    private val rows = IdentityHashMap<HorizontalScrollView, Row>()
    private var touch: Touch? = null

    fun sync(scroll: HorizontalScrollView, kind: ClipboardRowKind) {
        if (!installed) return
        // 折叠记录的「更多」会展开整叠，不隐藏、不接管。
        if (scroll.layoutDirection != View.LAYOUT_DIRECTION_LTR ||
            kind == ClipboardRowKind.CLIPBOARD && (
                scroll.findHostViewById<View>(KeyboardStyle.CLIPBOARD_FOLD_BACK)?.visibility != View.GONE ||
                scroll.findHostViewById<View>(KeyboardStyle.CLIPBOARD_FOLD_FRONT)?.visibility != View.GONE)) {
            release(scroll)
            return
        }
        val row = rows[scroll] ?: run {
            val card = scroll.findHostViewById<View>(kind.cardId) ?: return
            val menu = scroll.findHostViewById<ViewGroup>(kind.menuId) ?: return
            val confirm = menu.findHostViewById<View>(kind.confirmId) ?: return
            val more = scroll.findHostViewById<ImageView>(kind.moreId) ?: return
            if (confirm.parent !== menu || !more.hasOnClickListeners() || menu.width <= 0) return
            scroll.addOnAttachStateChangeListener(this)
            Row(kind, scroll, card, menu, confirm, more).also { rows[scroll] = it }
        }
        row.hideIcon()
    }

    // Use layout coordinates inside the scroll view: the floating IME can be scaled on screen.
    private fun Row.hit(view: View, event: MotionEvent, rightThird: Boolean = false): Boolean {
        if (!view.isShown) return false
        view.getDrawingRect(bounds)
        scroll.offsetDescendantRectToMyCoords(view, bounds)
        val x = event.x + scroll.scrollX - bounds.left
        val y = event.y + scroll.scrollY - bounds.top
        return clipboardHandleHit(x, y, bounds.width(), bounds.height(), rightThird)
    }

    fun onHiddenButton(scroll: HorizontalScrollView) = touch?.let { it.row.scroll === scroll && it.hiddenButton } == true

    fun dispatch(chain: XposedInterface.Chain, scroll: HorizontalScrollView, event: MotionEvent): Any? {
        val row = rows[scroll] ?: return chain.proceed()
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            cancelTouch()
            val hidden = row.hit(row.more, event)
            val handle = row.hit(row.card, event, rightThird = true)
            val button = row.open && (0 until row.menu.childCount).any {
                val child = row.menu.getChildAt(it)
                child.isClickable && row.hit(child, event)
            }
            if (!row.open && scroll.scrollX > 0 && (hidden || row.hit(row.menu, event))) return true
            val text = scroll.findHostViewById<View>(row.kind.textId)?.parent as? HorizontalScrollView
            val keywords = if (row.kind == ClipboardRowKind.CLIPBOARD)
                scroll.findHostViewById<View>(KeyboardStyle.CLIPBOARD_KEYWORDS) else null
            val child = keywords?.takeIf { row.hit(it, event) } ?: text?.takeIf { row.hit(it, event) }
            // Forward DOWN even in the right third: a tap must still paste text or a shortcut.
            val handled = if (hidden) true else chain.proceed()
            if (handled == true) {
                touch = Touch(row, handle, hidden, button, child, event)
                if (button) scroll.parent?.requestDisallowInterceptTouchEvent(true)
            }
            return handled
        }
        val t = touch?.takeIf { it.row === row } ?: return chain.proceed()
        val dx = t.x - event.x
        if (t.gesture == ClipboardGesture.PULL) {
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) resetTouch()
            return true
        }
        if (t.gesture == ClipboardGesture.PENDING) {
            val dy = abs(event.y - t.y)
            if (action != MotionEvent.ACTION_MOVE || event.pointerCount != 1 || row.open != t.wasOpen) {
                resetTouch()
                return if (t.hiddenButton) true else chain.proceed()
            }
            if (maxOf(abs(dx), dy) <= t.slop) return if (t.hiddenButton) true else chain.proceed()
            t.gesture = clipboardGesture(t.handle, t.wasOpen, t.actionButton, dx, dy,
                t.childScroller?.canScrollHorizontally(if (dx > 0) 1 else -1) == true)
            if (t.gesture == ClipboardGesture.NATIVE) {
                style.motion().releaseUnder(scroll)
                resetTouch()
                return if (t.hiddenButton) true else chain.proceed()
            }
            // Cancel native clicks once. Subsequent cross-axis motion cannot steal a locked drag.
            if (!t.hiddenButton) KeyboardControls.cancelNativeTouch(chain, event)
            scroll.parent?.requestDisallowInterceptTouchEvent(true)
            if (t.gesture == ClipboardGesture.PULL) return true
            t.limit = clipboardPreviewWidth(row.menu.width, t.wasOpen, row.confirm.visibility == View.VISIBLE, row.confirm.left)
            t.start = scroll.scrollX + if (t.wasOpen) t.slop else -t.slop
            row.spring?.cancel()
            style.motion().releaseUnder(scroll)
        }
        t.velocity.addMovement(event)
        if (action == MotionEvent.ACTION_MOVE && event.pointerCount == 1) {
            scroll.scrollTo((t.start + dx).roundToInt().coerceIn(0, t.limit), 0)
            return true
        }
        val density = scroll.resources.displayMetrics.density
        val commit = action == MotionEvent.ACTION_UP && (event.flags and MotionEvent.FLAG_CANCELED) == 0 &&
            row.more.isShown && row.more.isEnabled && row.more.hasOnClickListeners()
        val threshold = CouiSwipeRevealDefaults.openTriggerDistance.value * density
        val toggle = clipboardToggle(t.wasOpen, dx, t.slop, threshold, commit)
        t.velocity.computeCurrentVelocity(1000, CouiSwipeRevealDefaults.itemMaxVelocity.value * density)
        val velocity = if (commit) -t.velocity.xVelocity else 0f
        resetTouch()
        val open = t.wasOpen xor (toggle && row.more.performClick())
        if (rows[scroll] === row) animate(row, if (open) t.limit else 0, velocity)
        return true
    }

    // RecyclerView 重绑后异步补发 smoothScrollTo；同一目标不能重启弹簧、丢掉松手速度。
    fun settleHost(scroll: HorizontalScrollView, target: Int): Boolean {
        val row = rows[scroll] ?: return false
        if (target != 0 && target != row.menu.width) return false
        if (touch?.row === row && touch?.gesture == ClipboardGesture.SWIPE) return true
        if (target == 0 && scroll.scrollX > 0) style.motion().releaseUnder(row.menu)
        animate(row, target, 0f)
        return true
    }

    private fun animate(row: Row, target: Int, velocity: Float) {
        val scroll = row.scroll
        if (row.spring?.spring?.finalPosition == target.toFloat()) return
        row.spring?.cancel()
        if (scroll.scrollX == target) return
        if (!ValueAnimator.areAnimatorsEnabled() || !scroll.isShown) {
            scroll.scrollTo(target, 0)
            return
        }
        val spec = CouiSwipeRevealDefaults.itemSettleSpec
        val spring = SpringAnimation(FloatValueHolder(scroll.scrollX.toFloat()))
        spring.spring = SpringForce(target.toFloat()).setStiffness(spec.stiffness).setDampingRatio(spec.dampingRatio)
        spring.setStartVelocity(velocity)
        spring.setMinValue(0f)
        spring.setMaxValue(maxOf(target, scroll.scrollX).toFloat())
        spring.addUpdateListener { _, value, _ -> scroll.scrollTo(value.roundToInt(), 0) }
        spring.addEndListener { _, _, _, _ -> row.spring = null }
        row.spring = spring
        spring.start()
    }

    private fun resetTouch() {
        val t = touch ?: return
        if (t.gesture == ClipboardGesture.SWIPE || t.gesture == ClipboardGesture.PULL || t.actionButton) {
            t.row.scroll.parent?.requestDisallowInterceptTouchEvent(false)
        }
        t.velocity.recycle()
        touch = null
    }

    private fun cancelTouch() {
        val t = touch ?: return
        if (t.gesture == ClipboardGesture.SWIPE) animate(t.row, if (t.wasOpen) t.limit else 0, 0f)
        resetTouch()
    }

    private fun release(scroll: HorizontalScrollView) {
        val row = rows.remove(scroll) ?: return
        scroll.removeOnAttachStateChangeListener(this)
        if (touch?.row === row) cancelTouch()
        row.restore()
    }

    override fun onViewAttachedToWindow(view: View) = Unit
    override fun onViewDetachedFromWindow(view: View) = release(view as HorizontalScrollView)

    // 隐藏一个标签页时，不能中断另一页正在跟手的行。
    @JvmOverloads fun clear(kind: ClipboardRowKind? = null) {
        if (rows.isNotEmpty()) rows.values.filter { kind == null || it.kind == kind }.forEach { release(it.scroll) }
    }
}

internal fun clipboardHandleHit(x: Float, y: Float, width: Int, height: Int, rightThird: Boolean = false): Boolean =
    x >= 0 && x < width && y >= 0 && y < height && (!rightThird || x * 3f >= width * 2f)

internal enum class ClipboardGesture { PENDING, NATIVE, PULL, SWIPE }

// dx is positive to the left. A deliberate right swipe can also close from the action area.
internal fun clipboardGesture(handle: Boolean, open: Boolean, button: Boolean, dx: Float, dy: Float,
                             canScroll: Boolean): ClipboardGesture = when {
    button -> if (open && -dx > 2f * abs(dy)) ClipboardGesture.SWIPE else ClipboardGesture.PULL
    abs(dy) >= abs(dx) -> ClipboardGesture.NATIVE
    !open && handle && dx > 0 -> ClipboardGesture.SWIPE
    canScroll -> ClipboardGesture.NATIVE
    open && dx < 0 -> ClipboardGesture.SWIPE
    else -> ClipboardGesture.PULL
}

internal fun clipboardToggle(open: Boolean, dx: Float, slop: Int, trigger: Float, commit: Boolean): Boolean =
    commit && (if (open) -dx else dx) >= slop + trigger

internal fun clipboardPreviewWidth(width: Int, open: Boolean, confirmVisible: Boolean, confirmLeft: Int): Int =
    if (open || !confirmVisible) width else confirmLeft.coerceIn(0, width)
