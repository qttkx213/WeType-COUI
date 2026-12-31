package local.wetype.couiglass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface

/** Only the host knows the candidate contents. Intercept the label's paint and geometry. */
internal object CandidateAppearance {
    private const val SELF = "com.tencent.wetype.plugin.hld.candidate.selfdraw.selfview."
    private const val WORD = 0x7f0900fa // candidate_item_text, distinct from order and source
    private const val LIST = 0x7f0904af
    private const val SYLLABLES = "candidate_pinyin"
    internal interface SyllableTrack
    internal val NEXT = Any()

    internal fun fixedId(reference: Int) = when (reference) {
        0x7f0904ff -> "candidate_expand"
        0x7f0903bf -> "candidate_collapse"
        ExpandedCandidates.DELETE -> "candidate_delete"
        0x7f0905f7 -> "candidate_stroke"
        else -> null
    }

    @JvmStatic fun id(view: View): String? = when (val reference = view.hostId) {
        View.NO_ID -> if (view.tag === NEXT) "candidate_next" else null
        LIST -> if (view.background is SyllableTrack) SYLLABLES else null
        else -> fixedId(reference)
    }

    // Never shrink a native target. A larger label reserves enough horizontal room for all
    // of its glyphs, including long multi-character words and mixed-language suggestions.
    internal fun measuredWidth(width: Int, percent: Int): Int =
        if (percent <= 100 || width <= 0) width
        else ((width.toLong() * percent + 99) / 100).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    @JvmStatic
    @Throws(ReflectiveOperationException::class)
    fun install(module: WeTypeModule, loader: ClassLoader) {
        val base = Class.forName(SELF + "e", false, loader)
        val label = Class.forName(SELF + "s", false, loader)
        val id = DrawHooks.method(base, "q", Int::class.javaPrimitiveType)
        val host = DrawHooks.method(base, "x", View::class.java)
        val bounds = DrawHooks.method(base, "o", Rect::class.java, Rect::class.java)
        val width = DrawHooks.method(base, "H", Int::class.javaPrimitiveType)
        val setWidth = DrawHooks.method(base, "m0", Void.TYPE, Int::class.javaPrimitiveType)
        val measure = DrawHooks.method(label, "T", Void.TYPE)
        val draw = DrawHooks.method(label, "R", Void.TYPE, Context::class.java, Canvas::class.java, Rect::class.java)
        val tint = Ink()
        fun isWord(target: Any?) = HostResources.referenceId(id.invoke(target) as Int) == WORD

        // T recomputes the original width from the host layout on every measure. The
        // scroll view uses this width for both placement and hit testing.
        module.intercept(measure) { chain ->
            val result = chain.proceed()
            val percent = module.appearance().candidates?.textSize ?: return@intercept result
            if (percent > 100 && isWord(chain.thisObject)) {
                val natural = width.invoke(chain.thisObject) as Int
                setWidth.invoke(chain.thisObject, measuredWidth(natural, percent))
            }
            result
        }
        module.intercept(draw) { chain ->
            val style = module.style() ?: return@intercept chain.proceed()
            val option = style.appearance().candidates ?: return@intercept chain.proceed()
            val item = chain.thisObject
            if (!option.changesInk || !isWord(item) || !style.draws(host.invoke(item) as? View)) {
                return@intercept chain.proceed()
            }
            val parent = chain.getArg(2) as Rect
            val rect = bounds.invoke(item, parent) as Rect
            if (rect.isEmpty || parent.isEmpty) return@intercept chain.proceed()
            // The native item centers its text inside the measured slot. Keep the highlight,
            // number, pinyin row, source badge and touch handler outside this transform.
            tint.draw(chain, chain.getArg(1) as Canvas, option, parent.left.toFloat(), parent.top.toFloat(),
                parent.right.toFloat(), parent.bottom.toFloat(), rect.exactCenterX(), rect.exactCenterY(),
                option.textSize / 100f)
        }
        module.deoptimize(DrawHooks.method(base, "b0", Void.TYPE, Context::class.java, Canvas::class.java, Rect::class.java))
        module.deoptimize(DrawHooks.method(base, "Q", Void.TYPE))
    }

    private val wordInk by lazy(LazyThreadSafetyMode.NONE) { Ink() }
    private val syllableInk by lazy(LazyThreadSafetyMode.NONE) { Ink() }

    internal fun rowScale(percent: Int, width: Float, available: Float): Float {
        val desired = percent / 100f
        // The grid has fixed spans. Constrain enlargement for a full-width word instead
        // of cutting its last character or overlapping its neighbour.
        if (desired <= 1f || width <= 0f || available <= 0f) return desired
        return minOf(desired, (available / width).coerceAtLeast(1f))
    }

    /** Called inside ViewGroup.dispatchDraw, after the grid key or pinyin track was painted. */
    @JvmStatic
    fun drawRow(chain: XposedInterface.Chain, style: KeyboardStyle, row: ViewGroup, reference: Int): Any? {
        val word = reference == ExpandedCandidates.WORD_ITEM
        val option = if (word) style.appearance().gridKey else style.appearance().drawingKey(SYLLABLES)
        if (!option.changesInk || !style.draws(row)) return chain.proceed()
        val w = row.width.toFloat()
        val h = row.height.toFloat()
        if (w <= 0f || h <= 0f) return chain.proceed()
        var scale = option.textSize / 100f
        if (word && scale > 1f) {
            val layout = row.findHostViewById<TextView>(ExpandedCandidates.WORD_LABEL)?.layout
            if (layout != null && layout.lineCount > 0) {
                scale = rowScale(option.textSize, layout.getLineWidth(0), w - row.dp(8))
            }
        }
        return (if (word) wordInk else syllableInk).draw(chain, chain.getArg(0) as Canvas,
            option, 0f, 0f, w, h, w / 2f, h / 2f, scale)
    }

    // Candidate spans may supply their own paint colors. Composite the native foreground
    // once and reuse only its tint, never the word, view, layout, or a rendered snapshot.
    private class Ink {
        private val paint = Paint()
        private var tint: Int? = null

        fun draw(chain: XposedInterface.Chain, canvas: Canvas, key: KeyAppearance,
            left: Float, top: Float, right: Float, bottom: Float, x: Float, y: Float, scale: Float,
        ): Any? {
            if (key.textAlpha == 0) return null
            val color = if (key.ink.enabled) key.ink.rgb else null
            val saved = if (color == null && key.textAlpha == 100) canvas.save() else {
                if (color != tint) {
                    tint = color
                    paint.colorFilter = color?.let { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN) }
                }
                paint.alpha = (255 * key.textAlpha + 50) / 100
                canvas.saveLayer(left, top, right, bottom, paint)
            }
            try {
                if (scale != 1f) canvas.scale(scale, scale, x, y)
                return chain.proceed()
            } finally {
                canvas.restoreToCount(saved)
            }
        }
    }
}
