package local.wetype.couiglass

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.drawable.Drawable
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.FloatSpringSpec
import com.itos.coui.menu.CouiMenuOpenOpacitySpring
import com.itos.coui.menu.CouiMenuOpenScaleSpring
import io.github.libxposed.api.XposedInterface
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt

internal fun symbolDurationMillis(nanos: Long, bubble: Boolean): Long =
    (nanos / if (bubble) 3_500_000L else 1_000_000L).coerceAtLeast(1)

// Uniformly reduce the glyph and material; SymbolMenu sizes the plate in pre-scale coordinates.
internal const val LETTER_CONTENT_SCALE = .90f

internal fun bubblePreviewScale(progress: Float): Float = .92f + .08f * progress.coerceIn(0f, 1f)

/** The host may repeatedly hide and show an upper-slide hint before releasing its view.
 * Only the final unmount owns the disposal callback, even when a fade is already running. */
internal class PopupExit {
    private var dismiss: Runnable? = null
    val closing get() = dismiss != null
    var fading = false
        private set

    fun begin(onDismiss: Runnable?): Boolean {
        if (closing) return false
        dismiss = onDismiss
        if (fading) return false
        fading = true
        return true
    }

    fun reopen(): Boolean {
        if (closing) return false
        fading = false
        return true
    }

    fun finish() {
        if (!fading) return
        fading = false
        dismiss?.run()
    }
}

internal fun symbolHitX(screenX: Float, screenLeft: Float, drawnWidth: Float, left: Float, width: Float): Float =
    left + (screenX - screenLeft) * width / drawnWidth

/** Shares the popup's visual transform with the keyboard backdrop, while touch uses its laid-out bounds. */
internal class SymbolPopup(
    private val root: View,
    val view: View,
    private val sourceKey: Rect,
    private val outline: (Int) -> Path?,
    private val overlayHost: ViewGroup? = null,
    val bubble: Boolean = false,
) {
    constructor(root: View, view: View, body: View, sourceKey: Rect, bubble: Boolean) :
        this(root, view, sourceKey, { SymbolMenu.face(body, it) }, view.parent as ViewGroup, bubble)

    val previewWidth = if (bubble) sourceKey.width() else 0
    val highlight = if (bubble || overlayHost == null) null else MenuHighlight()
    var fixedRows: SymbolMenu.MenuLayout? = null
    private val appearance = if (overlayHost != null) SymbolMenu.appearance(view) else null
    private fun facePath() = outline(previewWidth)

    private val location = IntArray(2)
    private val pivot = FloatArray(2)
    private val bounds = RectF()
    private val touchBounds = Rect()
    private val host = overlayHost ?: root
    private val oldOutline = view.outlineProvider
    private val viewport = Rect()
    private val projected = RectF()
    private val base = Matrix()
    private val drag = Matrix()
    private val inRoot = Matrix()
    private val toHost = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val content = RenderNode("WeType popup content").apply { setClipToBounds(false) }
    private val density = root.resources.displayMetrics.density
    private val motion = IconButtonMotion(::invalidate)
    private val overlay = object : Drawable() {
        override fun draw(canvas: Canvas) = drawPopup(canvas)
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
    private var animator: ValueAnimator? = null
    private var frame: Bitmap? = null
    private var exitFace: Path? = null
    private var drawing = false

    init {
        view.outlineProvider = null
        overlayHost?.let {
            overlay.setBounds(0, 0, it.width, it.height)
            it.overlay.add(overlay)
        }
        view.invalidate()
    }

    private val exit = PopupExit()
    val closing get() = exit.closing
    val displaying get() = exit.fading || view.isShown
    val blurRadius = popupBlurRadius(appearance, density)
    private var scale = 0f
    var opacity = 0f
        private set

    fun open() {
        if (!exit.reopen()) return
        exitFace = null
        frame = null
        animate(true) {}
    }

    // A remount replaces the overlay even when the same key is tapped again mid-fade.
    fun resumeBubble(previous: SymbolPopup) {
        if (!previous.bubble || previous.sourceKey != sourceKey) return
        scale = previous.scale
        opacity = previous.opacity
    }

    fun close(onEnd: Runnable?) {
        if (!exit.begin(onEnd)) return
        val face = facePath()
        // The stroke row is merely INVISIBLE on fold and keeps its children for the exit frame.
        if (!ValueAnimator.areAnimatorsEnabled() || opacity <= 0f || face == null ||
            (overlayHost != null && !view.isShown) || !locate(face)) {
            finishFade()
            return
        }
        exitFace = Path(face)
        motion.clear()
        // Retain this frame through the exit even when WeType changes its child views.
        drawing = true
        try {
            frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                view.draw(Canvas(it))
            }
        } catch (_: RuntimeException) {
            frame = null
        } finally {
            drawing = false
        }
        if (frame == null) finishFade() else animate(false) { finishFade() }
    }

    private fun finishFade() {
        // A hide before the first measured frame has no bitmap. Its interrupted
        // opening animator must not advance in the background during the hidden interval.
        stopAnimation()
        opacity = 0f
        scale = 0f
        frame = null
        exitFace = null
        exit.finish()
        invalidate()
    }

    private fun stopAnimation() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    fun dispose() {
        fixedRows = null
        stopAnimation()
        motion.clear()
        overlayHost?.overlay?.remove(overlay)
        view.outlineProvider = oldOutline
        view.invalidate()
        content.discardDisplayList()
        frame = null
        root.invalidate()
    }

    fun invalidate() {
        if (overlayHost != null) overlay.invalidateSelf()
        root.invalidate()
    }

    fun observeTouch(source: View, event: MotionEvent, index: Int) {
        if (closing || bubble) return
        val active = motion.sample(view)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (index !in 0 until event.pointerCount) return
                if (active?.pointerId != event.getPointerId(index) || active.view !== source) {
                    // The menu opens after the held key has received DOWN. Begin at the first live position.
                    val face = facePath() ?: return
                    face.computeBounds(bounds, true)
                    bounds.roundOut(touchBounds)
                    motion.down(source, view, touchBounds, event, index)
                } else {
                    motion.update(source, event)
                }
            }
            else -> releaseTouch(event)
        }
    }

    fun releaseTouch(event: MotionEvent?) {
        motion.sample(view)?.takeIf { it.pointerId >= 0 }?.release(event)
    }

    fun addBackdrop(path: Path) {
        if (opacity <= 0f || scale <= 0f || appearance?.opacity == 0) return
        val face = (exitFace ?: facePath()) ?: return
        if (!locate(face)) return
        KeyboardLayers.localToRoot(host, root, inRoot)
        inRoot.preConcat(toHost)
        path.addPath(face, inRoot)
    }

    fun drawHost(chain: XposedInterface.Chain): Any? {
        // Software snapshots draw the stroke row inline since PageMotion skips the root recording.
        val softwareStroke = overlayHost == null && !(chain.getArg(0) as Canvas).isHardwareAccelerated
        return if (drawing || softwareStroke) chain.proceed() else null
    }

    fun drawChildren(chain: XposedInterface.Chain): Any? {
        val mask = highlight ?: return chain.proceed()
        return mask.draw(chain.getArg(0) as Canvas) { chain.proceed() }
    }

    fun drawPopup(canvas: Canvas) {
        if (opacity <= 0f || scale <= 0f || !root.isShown || !displaying) return
        val face = (exitFace ?: facePath()) ?: return
        if (!locate(face)) return
        val saved = canvas.save()
        try {
            canvas.concat(toHost)
            drawPopupShadow(canvas, face, shadow, density, opacity, appearance)
            canvas.clipPath(face)
            val image = frame
            if (image != null) {
                paint.alpha = (opacity * 255f).roundToInt()
                canvas.drawBitmap(image, 0f, 0f, paint)
            } else if (!closing) {
                if (opacity < 1f) canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom,
                    (opacity * 255f).roundToInt())
                if (canvas.isHardwareAccelerated) {
                    content.setPosition(0, 0, view.width, view.height)
                    val input = content.beginRecording()
                    try { drawContent(input) } finally { content.endRecording() }
                    canvas.drawRenderNode(content)
                } else drawContent(canvas)
            }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawContent(canvas: Canvas) {
        drawing = true
        try { view.draw(canvas) } finally { drawing = false }
    }

    /** Invert only the final viewport fit. Opening and rubber-band motion must not move hit targets. */
    fun hitX(screenX: Float): Float {
        val face = if (closing) null else facePath()
        if (face != null && locate(face, settled = true) && projected.width() > 0f) {
            host.getLocationOnScreen(location)
            return symbolHitX(screenX, location[0] + projected.left, projected.width(), bounds.left, bounds.width())
        }
        view.getLocationOnScreen(location)
        return screenX - location[0]
    }

    private fun locate(face: Path, settled: Boolean = false): Boolean {
        // The overlay's parent can draw above the keyboard root and below it for recall.
        if (!host.getLocalVisibleRect(viewport)) return false
        if (exitFace == null) {
            face.computeBounds(bounds, true)
            val press = if (settled) null else motion.sample(view)
            if (press == null) drag.reset()
            else press.transform(drag, bounds.centerX(), bounds.centerY())
            KeyboardLayers.localToRoot(view, host, base)
            // Menu keys are already in the overlay parent's space. CandidateStrokes supplies window bounds.
            pivot[0] = sourceKey.exactCenterX()
            pivot[1] = sourceKey.exactCenterY()
            if (overlayHost == null) {
                host.getLocationInWindow(location)
                pivot[0] -= location[0]
                pivot[1] -= location[1]
                host.getLocationOnScreen(location)
                pivot[0] += location[0]
                pivot[1] += location[1]
                toHost.reset()
                host.transformMatrixToLocal(toHost)
                toHost.mapPoints(pivot)
            }
        }
        toHost.set(base)
        toHost.preConcat(drag)
        toHost.mapRect(projected, bounds)
        // The host may have shifted Q/P inward to fit its much wider stock preview.
        if (bubble) {
            toHost.postTranslate(pivot[0] - projected.centerX(), 0f)
            toHost.postScale(LETTER_CONTENT_SCALE, LETTER_CONTENT_SCALE, pivot[0], projected.centerY())
            toHost.mapRect(projected, bounds)
        }
        // Anchor the near edge of the plate and the triggering key's X. This same
        // transform drives the live image, exit frame, blur mask and inverse hit map.
        if (appearance != null && appearance.size != 100) {
            val size = appearance.size / 100f
            val edge = if (projected.centerY() < pivot[1]) projected.bottom else projected.top
            toHost.postScale(size, size, pivot[0].coerceIn(projected.left, projected.right), edge)
            toHost.mapRect(projected, bounds)
        }
        val fit = minOf(if (settled || bubble) 1f else scale, viewport.width() / projected.width().coerceAtLeast(1f),
            viewport.height() / projected.height().coerceAtLeast(1f))
        toHost.postScale(fit, fit, pivot[0], pivot[1])
        toHost.mapRect(projected, bounds)
        val dx = maxOf(0f, viewport.left - projected.left) - maxOf(0f, projected.right - viewport.right)
        val dy = maxOf(0f, viewport.top - projected.top) - maxOf(0f, projected.bottom - viewport.bottom)
        toHost.postTranslate(dx, dy)
        projected.offset(dx, dy)
        // Fit the full bubble first so its center stays fixed even at the viewport edges.
        if (bubble && !settled) {
            val zoom = bubblePreviewScale(scale)
            toHost.postScale(zoom, zoom, projected.centerX(), projected.centerY())
        }
        return true
    }

    private fun animate(open: Boolean, end: Runnable) {
        stopAnimation()
        val target = if (open) 1f else 0f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scale = target
            opacity = target
            invalidate()
            end.run()
            return
        }
        val firstScale = scale
        val firstAlpha = opacity
        val size = if (open) openScale else closeScale
        val fade = if (open) openAlpha else closeAlpha
        val nanos = max(size.getDurationNanos(firstScale, target, 0f), fade.getDurationNanos(firstAlpha, target, 0f))
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            // Shorten both fades for every tap preview, retaining the full spring curve.
            duration = symbolDurationMillis(nanos, bubble)
            interpolator = LinearInterpolator()
            addUpdateListener {
                val time = (it.animatedFraction.toDouble() * nanos).toLong()
                scale = size.getValueFromNanos(time, firstScale, target, 0f).coerceAtLeast(0f)
                opacity = fade.getValueFromNanos(time, firstAlpha, target, 0f).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    scale = target
                    opacity = target
                    animator = null
                    invalidate()
                    end.run()
                }
            })
            start()
        }
    }

    private companion object {
        // Reuse the public menu springs; the native overlay needs its own frame cutoff.
        val openScale = FloatSpringSpec(CouiMenuOpenScaleSpring.dampingRatio, CouiMenuOpenScaleSpring.stiffness, .003f)
        val openAlpha = FloatSpringSpec(CouiMenuOpenOpacitySpring.dampingRatio, CouiMenuOpenOpacitySpring.stiffness, .003f)
        // CouiMenuMotion keeps both closing specs private in 17.0.2.
        val closeScale = closeSpring(.21f)
        val closeAlpha = closeSpring(.23f)

        fun closeSpring(response: Float): FloatSpringSpec {
            val frequency = 2.0 * PI / response
            return FloatSpringSpec(1f, (frequency * frequency).toFloat(), .003f)
        }
    }
}
