package local.wetype.couiglass

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.widget.LinearLayout
import java.util.WeakHashMap
import kotlin.math.abs

internal object KeyboardChooser {
    private const val HOST = "com.tencent.wetype.plugin.hld."
    private const val CARD = 0x7f090292 // ime_click_keyboard_choose
    private const val GRID = 0x7f0904ea // setting_base_grid_view_container
    private const val COLUMNS = 4
    private const val ROWS = 2
    private val touchTargets = WeakHashMap<View, Unit>()

    @JvmStatic
    fun isCard(view: View): Boolean =
        view.id == CARD && view.javaClass.name == HOST + "view.settingkeyboard.S10SettingItemView"

    @JvmStatic
    fun ownsTouch(style: KeyboardStyle, view: View): Boolean =
        isCard(view) && touchTargets.containsKey(view) && style.inChooser(view)

    fun install(module: WeTypeModule, loader: ClassLoader) {
        val chooser = Class.forName(KeyboardStyle.INLINE_CHOOSER, false, loader)
        val scale = DrawHooks.method(chooser.superclass, "getLastFirstPageScale", Double::class.javaPrimitiveType)
        val dimensions = Class.forName("ya.a", false, loader)
        val dimensionValues = dimensions.getField("a")
        val cardSize = DrawHooks.method(dimensions, "v1", Int::class.javaPrimitiveType)
        val ordinaryGap = DrawHooks.method(dimensions, "z1", Int::class.javaPrimitiveType)
        val gapAlongsidePlus = DrawHooks.method(dimensions, "t1", Int::class.javaPrimitiveType)
        val settings = Class.forName(HOST + "utils.i1", false, loader)
        val settingsValues = settings.getField("a")
        val plusEnabled = DrawHooks.method(settings, "j2", Boolean::class.javaPrimitiveType)
        val plusUpgraded = DrawHooks.method(settings, "Z2", Boolean::class.javaPrimitiveType)
        val scaleGap = DrawHooks.method(Class.forName(HOST + "utils.q1", false, loader),
            "m0", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        val measure = DrawHooks.method(LinearLayout::class.java, "onMeasure", Void.TYPE,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        module.intercept(measure) { chain ->
            val grid = chain.thisObject as LinearLayout
            if (grid.id == GRID && module.style() != null) {
                val owner = grid.parent?.parent
                if (chooser.isInstance(owner)) {
                    // The pager and chooser share the host's first-page scale, including compact keyboards.
                    val values = dimensionValues.get(null)
                    val prefs = settingsValues.get(null)
                    val hasPlusColumn = plusEnabled.invoke(prefs) != true && plusUpgraded.invoke(prefs) != true
                    val gap = (if (hasPlusColumn) gapAlongsidePlus else ordinaryGap).invoke(values) as Int
                    val size = (cardSize.invoke(values) as Int) * (scale.invoke(owner) as Double)
                    layout(module, grid, MeasureSpec.getSize(chain.getArg(0) as Int),
                        MeasureSpec.getSize(chain.getArg(1) as Int), size.toInt(), scaleGap.invoke(null, gap) as Int)
                }
            }
            chain.proceed()
        }
    }

    private fun layout(module: WeTypeModule, grid: LinearLayout, width: Int, height: Int, size: Int, gap: Int) {
        if (width <= 0 || height <= 0 || size <= 0 || grid.childCount != ROWS) return
        val fit = minOf(1f, width.toFloat() / (COLUMNS * size + (COLUMNS - 1) * gap),
            height.toFloat() / (ROWS * size + gap))
        val side = (size * fit).toInt()
        if (side <= 0) return
        val spacing = (gap * fit).toInt()
        val start = (width - COLUMNS * side - (COLUMNS - 1) * spacing) / 2
        grid.setPadding(0, 0, 0, 0)
        grid.isMotionEventSplittingEnabled = false
        // The fixed grid keeps empty positions and puts the card's hit box on its drawn face.
        for (rowIndex in 0 until ROWS) {
            val row = grid.getChildAt(rowIndex) as LinearLayout
            val rowParams = row.layoutParams as LinearLayout.LayoutParams
            rowParams.height = side
            rowParams.weight = 0f
            rowParams.topMargin = if (rowIndex == 0) 0 else spacing
            row.isMotionEventSplittingEnabled = false
            for (index in 0 until row.childCount) {
                val card = row.getChildAt(index)
                if (!isCard(card)) continue
                val params = card.layoutParams as LinearLayout.LayoutParams
                params.width = side
                params.height = side
                params.weight = 0f
                params.marginStart = if (index == 0) start else spacing
                params.marginEnd = 0
                params.resolveLayoutDirection(row.layoutDirection)
                // ImeRadiusConstraintLayout otherwise clips the transformed drawing to its stock outline.
                card.clipToOutline = false
                if (touchTargets.put(card, Unit) == null) card.setOnTouchListener(CardTouch(module, card))
            }
        }
    }

    private class CardTouch(private val module: WeTypeModule, card: View) : View.OnTouchListener {
        private val bounds = Rect()
        private val slop = ViewConfiguration.get(card.context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var canceledClick = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val style = module.style() ?: return false
            val motion = style.motion()
            val action = event.actionMasked
            when (action) {
                MotionEvent.ACTION_DOWN -> {
                    canceledClick = false
                    if (ButtonBackground.find(view.background) == null || !style.draws(view) || !style.visible(view)) {
                        return false
                    }
                    downX = event.rawX
                    downY = event.rawY
                    bounds.set(0, 0, view.width, view.height)
                    motion.down(view, view, bounds, event, 0)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val press = motion.sample(view)
                    if (!canceledClick && press != null && press.pointerId >= 0 &&
                        (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)) {
                        cancelClick(view, event)
                    }
                    motion.update(view, event)
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    val press = motion.sample(view)
                    if (press != null && press.pointerId >= 0) {
                        press.release(null)
                        if (!canceledClick) cancelClick(view, event)
                    }
                }
                MotionEvent.ACTION_CANCEL -> motion.update(view, event)
            }
            val canceled = canceledClick
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) canceledClick = false
            return canceled
        }

        private fun cancelClick(view: View, event: MotionEvent) {
            canceledClick = true
            val cancel = MotionEvent.obtain(event)
            try {
                cancel.action = MotionEvent.ACTION_CANCEL
                view.onTouchEvent(cancel)
            } finally {
                cancel.recycle()
            }
        }
    }
}
