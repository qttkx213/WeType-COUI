package local.wetype.couiglass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import java.lang.ref.WeakReference

internal fun previewInset(size: Float, keyWidth: Int, ratio: Float): Float =
    ((size - keyWidth * ratio / LETTER_CONTENT_SCALE) * .5f).coerceAtLeast(0f)

internal fun symbolAnchorLeft(left: Int, right: Int, width: Int, delete: Boolean): Int =
    if (delete) right - width else (left + right - width) / 2

/** Applies the COUI segmented surface to the host's horizontal symbol chooser. */
internal object SymbolMenu {
    private const val CLEAR_CONFIRM = 0xD9DC393F.toInt()
    private const val HOST = "com.tencent.wetype.plugin.hld.floatview."
    private const val KEYS = "com.tencent.wetype.plugin.hld.keyboard.selfdraw."
    private val outlines = java.util.WeakHashMap<View, MenuOutline>()
    private val appearances = java.util.WeakHashMap<View, KeyAppearance>()
    fun appearance(popup: View) = appearances[popup]
    private var layoutRadius: ((View, RectF, Float) -> Float)? = null

    @JvmStatic
    @Throws(ReflectiveOperationException::class)
    fun install(module: WeTypeModule, loader: ClassLoader) {
        val base = Class.forName(HOST + "u", false, loader)
        val preview = Class.forName(HOST + "A", false, loader)
        val data = Class.forName(HOST + "C", false, loader)
        val shortMenu = Class.forName(HOST + "D", false, loader)
        val scrollMenu = Class.forName(HOST + "p", false, loader)
        val canScrollMenu = DrawHooks.method(scrollMenu, "S", Boolean::class.javaPrimitiveType)
        val deleteMenu = Class.forName(HOST + "g", false, loader)
        val recallMenu = Class.forName(HOST + "z", false, loader)
        val rowClass = Class.forName(HOST + "m", false, loader)
        val rowView = DrawHooks.method(rowClass, "a", View::class.java)
        val itemCount = DrawHooks.method(base, "getItemCount", Int::class.javaPrimitiveType)
        val selectedPosition = DrawHooks.method(base, "getLastSelectedPos", Int::class.javaPrimitiveType)
        val holderAt = DrawHooks.method(base, "n", rowClass, Int::class.javaPrimitiveType)
        val container = DrawHooks.method(base, "getContainer", ViewGroup::class.java)
        val rowToPopup = Matrix()
        fun isStyled(view: View) = shortMenu.isInstance(view) || scrollMenu.isInstance(view) || deleteMenu.isInstance(view)
        val mount = base.declaredMethods.single { it.name == "v" && it.parameterCount == 6 }
        val segments = java.util.WeakHashMap<View, CouiSegmentButton>()
        // u.K retains lastEvent for u.onLayout; recycle our copy only after replacement or teardown.
        val touches = java.util.WeakHashMap<View, MotionEvent>()
        val triggerPointer = DrawHooks.method(base, "getTriggerPointerIndex", Int::class.javaPrimitiveType)
        val nativeTouch = DrawHooks.method(base, "K", Boolean::class.javaPrimitiveType,
            View::class.java, MotionEvent::class.java, Boolean::class.javaPrimitiveType)
        val sourceLocation = IntArray(2)
        val popupLocation = IntArray(2)
        val key = Class.forName(KEYS + "j", false, loader)
        val keyboard = Class.forName(KEYS + "o", false, loader)
        val keyBounds = DrawHooks.method(key, "t", Rect::class.java)
        val currentId = runCatching { DrawHooks.method(key, "K", String::class.java) }.getOrNull()
        val manager = Class.forName(HOST + "w", false, loader)
        val callback = Class.forName("wc.l", false, loader)
        val boolean = Boolean::class.javaPrimitiveType
        val deleteAction = DrawHooks.method(manager, "I", Void.TYPE,
            Class.forName(HOST + "w\$a", false, loader), Context::class.java, key, keyboard, keyboard,
            callback,
        )
        val previewAction = DrawHooks.method(manager, "R", preview, Context::class.java, key, keyboard, data)
        val menuActions = listOf("N", "Q").map {
            DrawHooks.method(manager, it, Void.TYPE, Context::class.java, key, keyboard, keyboard,
                boolean, boolean, List::class.java, callback)
        }
        val trigger = ThreadLocal<KeySource>()

        fun segment(popup: View): CouiSegmentButton = segments.getOrPut(popup) {
            val owner = WeakReference(popup)
            CouiSegmentButton(popup) {
                owner.get()?.let {
                    it.invalidate()
                    module.style()?.layers()?.invalidatePopup(it)
                }
            }
        }

        fun layout(popup: View, track: RectF, inset: Float, count: Int): MenuLayout {
            val active = module.style()?.layers()?.popupFor(popup)
            active?.fixedRows?.takeIf { it.matches(popup, track, count) }?.let { return it }
            // Only the measured, direct children of a fixed LinearLayout can be reused.
            // In a scrolling menu the child viewport can change without a new layout.
            val scrolling = scrollMenu.isInstance(popup) && canScrollMenu.invoke(popup) == true
            val rows = ArrayList<MenuRow>(count)
            for (index in 0 until count) {
                val holder = holderAt.invoke(popup, index) ?: continue
                val row = rowView.invoke(holder) as View
                if (row.visibility != View.VISIBLE || row.width <= 0 || row.height <= 0) continue
                val bounds = RectF(0f, 0f, row.width.toFloat(), row.height.toFloat())
                KeyboardLayers.localToRoot(row, popup, rowToPopup).mapRect(bounds)
                rows.add(MenuRow(index, row, bounds))
            }
            rows.sortBy { it.bounds.left }
            val measured = MenuLayout(track, rows, scrolling, inset)
            active?.fixedRows = measured.takeIf { !scrolling && !scrollMenu.isInstance(popup) &&
                it.matches(popup, track, count) }
            return measured
        }

        layoutRadius = { popup, track, inset ->
            val rows = layout(popup, track, inset, itemCount.invoke(popup) as Int)
            CouiSegmentButton.trackRadius(track, rows.slots)
        }

        fun update(popup: View, body: View, track: RectF, count: Int, alignLabels: Boolean): CouiSegmentButton {
            val geometry = layout(popup, track, 4f * body.resources.displayMetrics.density, count)
            val appearance = appearance(popup)
            if (alignLabels) geometry.align(appearance, module.style()?.dark() == true)
            val selected = selectedPosition.invoke(popup) as Int
            val visible = if (geometry.rows.any { it.id == selected && it.view.isSelected }) selected else -1
            val target = segment(popup)
            target.update(track, geometry.slots, visible, popup.isEnabled && popup.isShown)
            outline(body, track, target.outerRadius, appearance)
            return target
        }

        // w.R mounts A (a subclass of D), w.N/Q mount D/p, w.I mounts g/z. All call u.v synchronously.
        for (action in menuActions + previewAction + deleteAction) {
            val delete = action == deleteAction
            val keyIndex = if (delete) 2 else 1
            module.intercept(action) { chain ->
                val source = chain.getArg(keyIndex + 1) as View
                val style = module.style()
                if (style == null || !style.sharesWindow(source)) return@intercept chain.proceed()
                val customLabel = if (action == previewAction && style.appearance().keys.isNotEmpty()) {
                    val raw = currentId?.invoke(chain.getArg(keyIndex)) as? String
                    val id = BoardAppearance.keyId(source.javaClass.name, raw)
                    id?.let { style.appearance().key(it).label }
                } else null
                if (!delete && !style.layers().hasFloatingRoot() && customLabel == null) {
                    return@intercept chain.proceed()
                }
                val bounds = Rect(keyBounds.invoke(chain.getArg(keyIndex)) as Rect)
                if (delete) KeyboardControls.emojiActionBounds(source, "delete")?.roundOut(bounds)
                val previous = trigger.get()
                trigger.set(KeySource(source, bounds, customLabel))
                try {
                    chain.proceed()
                } finally {
                    if (previous == null) trigger.remove() else trigger.set(previous)
                }
            }
        }
        module.intercept(mount) { chain ->
            val popup = chain.thisObject as View
            if (!isStyled(popup)) return@intercept chain.proceed()
            val style = module.style() ?: return@intercept chain.proceed()
            val parent = chain.getArg(1) as ViewGroup
            if (!style.sharesWindow(parent)) return@intercept chain.proceed()
            val anchor = chain.getArg(0) as Rect
            val source = trigger.get()
            val origin = Rect(anchor)
            if (source != null && (style.layers().hasFloatingRoot() || deleteMenu.isInstance(popup))) {
                // The host adds an unscaled drawRect to getLocationInWindow(). Map both edges through
                // FloatingKeyInsets instead, directly into the unscaled PopupWindow overlay parent.
                val face = RectF(source.bounds)
                KeyboardLayers.localToRoot(source.view, parent, rowToPopup).mapRect(face)
                face.round(origin)
            } else {
                parent.getLocationInWindow(sourceLocation)
                origin.offset(-sourceLocation[0], -sourceLocation[1])
            }
            // SingleSymbolFloatView (A) is also a D. Its type, not the current glyph or
            // number of rows, distinguishes a tap preview from a real long-press menu.
            val bubble = preview.isInstance(popup)
            val option = if (bubble) style.appearance().bubble else style.appearance().longPress
            if (option == null || option == KeyAppearance.DEFAULT) appearances.remove(popup)
            else appearances[popup] = option
            val result = if (source != null && style.layers().hasFloatingRoot()) {
                // The options themselves are not scaled. Clear/recall use a wider, right-aligned anchor.
                val left = symbolAnchorLeft(origin.left, origin.right, anchor.width(), deleteMenu.isInstance(popup))
                val corrected = Rect(anchor).apply { offsetTo(left, origin.top) }
                chain.proceed(arrayOf(corrected, parent, chain.getArg(2), chain.getArg(3), chain.getArg(4), chain.getArg(5)))
            } else chain.proceed()
            if (style.sharesWindow(popup)) {
                segments.remove(popup)?.cancel()
                val body = container.invoke(popup) as View
                outlines.remove(body)
                style.layers().openPopup(popup, body, origin, bubble)
            }
            result
        }
        module.intercept(DrawHooks.method(base, "t", Void.TYPE)) { chain ->
            val popup = chain.thisObject as View
            module.style()?.layers()?.closePopup(popup)
            segments.remove(popup)?.cancel()
            appearances.remove(popup)
            val last = touches.remove(popup)
            try { chain.proceed() } finally { last?.recycle() }
        }
        module.intercept(nativeTouch) { chain ->
            val popup = chain.thisObject as View
            val style = module.style()
            if (style == null || !isStyled(popup) || !style.sharesWindow(popup) || !popup.isShown) {
                return@intercept chain.proceed()
            }
            val source = chain.getArg(0) as View
            val event = chain.getArg(1) as MotionEvent
            val action = event.actionMasked
            val index = triggerPointer.invoke(popup) as Int
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP ||
                action == MotionEvent.ACTION_POINTER_UP && index == event.actionIndex) {
                segments[popup]?.observeNativeTouch(null)
                style.layers().observePopupTouch(popup, source, event, index)
                return@intercept chain.proceed()
            }
            if (index !in 0 until event.pointerCount ||
                (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE)) return@intercept chain.proceed()

            // K adds the source's window origin to event.x. The scaled keyboard's local x is too
            // large; use the trigger finger's screen position for both native selection and the lens.
            popup.getLocationOnScreen(popupLocation)
            val rawX = event.getRawX(index)
            val floating = style.layers().hasFloatingRoot()
            val remap = floating || (!preview.isInstance(popup) && (appearance(popup)?.size ?: 100) != 100)
            val localX = (if (remap) style.layers().popupFor(popup)?.hitX(rawX) else null)
                ?: (rawX - popupLocation[0])
            val result = if (remap) {
                // p.q also compares event.x directly with window-space scroll arrows.
                val target = if (scrollMenu.isInstance(popup)) popup.rootView else source
                target.getLocationOnScreen(sourceLocation)
                val copy = MotionEvent.obtain(event)
                copy.offsetLocation(localX + popupLocation[0] - sourceLocation[0] - event.getX(index),
                    if (target === source) 0f else event.getRawY(index) - sourceLocation[1] - event.getY(index))
                val last = touches.put(popup, copy)
                try { chain.proceed(arrayOf(target, copy, chain.getArg(2))) } finally { last?.recycle() }
            } else chain.proceed()
            if (result == true && popup.isShown) {
                val count = itemCount.invoke(popup) as Int
                val body = if (count > 0) container.invoke(popup) as View else null
                val track = body?.let { bounds(it, style.layers().popupFor(popup)?.previewWidth ?: 0) }
                if (body != null && track != null) {
                    val target = update(popup, body, track, count, alignLabels = false)
                    style.layers().observePopupTouch(popup, source, event, index)
                    target.observeNativeTouch(localX)
                }
            }
            result
        }
        module.intercept(DrawHooks.method(base, "onDraw", Void.TYPE, Canvas::class.java)) { chain ->
            val popup = chain.thisObject as View
            val style = module.style()
            // The host can draw once after recycling its rows and before detaching.
            val count = if (style != null && style.sharesWindow(popup) && isStyled(popup)) itemCount.invoke(popup) as Int else 0
            val body = if (count > 0) container.invoke(popup) as View else null
            val track = body?.let { bounds(it, style?.layers()?.popupFor(popup)?.previewWidth ?: 0) }
            if (style == null || body == null || track == null) return@intercept chain.proceed()
            val target = update(popup, body, track, count, alignLabels = true)
            // A preview has no selected menu item. An extra segment would cover its
            // background color and make a sharp or translucent bubble look opaque.
            val canvas = chain.getArg(0) as Canvas
            val key = appearance(popup)
            if (preview.isInstance(popup)) target.drawTrack(canvas, style, 255, key, popup = true)
            else {
                val clear = deleteMenu.isInstance(popup) && !recallMenu.isInstance(popup)
                val tones = style.appearance().tones
                val color = if (clear) CLEAR_CONFIRM else tones?.menuSelection ?: key.selectionColor()
                val selectedInk = if (clear) popupInk(true) else tones?.menuSelectionInk
                val highlight = style.layers().menuFor(popup)?.highlight?.begin(popupInk(style.dark(), key), selectedInk)
                target.draw(canvas, style, indicatorColor = color, appearance = key, popup = true, highlight = highlight)
            }
            null
        }

        val int = Int::class.javaPrimitiveType
        for ((type, holderName, updateName) in listOf(Triple(shortMenu, "E", "V"),
            Triple(scrollMenu, "F", "X"), Triple(deleteMenu, "h", "V"))) {
            val holder = Class.forName(HOST + holderName, false, loader)
            val label = DrawHooks.method(holder, "c", TextView::class.java)
            val initial = DrawHooks.method(type, if (type == scrollMenu) "V" else "T", Void.TYPE, int, holder, data)
            val update = DrawHooks.method(type, updateName, Void.TYPE, holder, int, boolean)
            for ((method, index) in listOf(initial to 1, update to 0)) {
                module.intercept(method) { chain ->
                    val result = chain.proceed()
                    val style = module.style()
                    if (style != null) {
                        val item = chain.getArg(index)
                        val row = rowView.invoke(item) as View
                        if (row.background != null) KeyboardStyle.setBackground(row, null)
                        if (method == initial && row is ViewGroup) {
                            for (child in 0 until row.childCount) {
                                row.getChildAt(child).translationX = 0f
                                row.getChildAt(child).translationY = 0f
                                row.getChildAt(child).scaleX = 1f
                                row.getChildAt(child).scaleY = 1f
                            }
                        }
                        val popup = chain.thisObject as View
                        val color = popupInk(style.dark(), appearance(popup))
                        (label.invoke(item) as TextView).setTextColor(color)
                        (row.findViewById<View>(2) as? TextView)?.setTextColor(color)
                        (row.findViewById<View>(4) as? TextView)?.setTextColor(color)
                        (row.findViewById<View>(3) as? ImageView)?.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                        style.layers().invalidatePopup(chain.thisObject as View)
                    }
                    result
                }
            }
        }
        // A assigns its final font size after D has bound the row. Only replace the
        // display copy, never SymbolFloatData (also consulted when committing the key).
        module.installFeature("Custom bubble lettering") {
            val holder = Class.forName(HOST + "E", false, loader)
            val bind = DrawHooks.method(preview, "T", Void.TYPE, int, holder, data)
            module.intercept(bind) { chain ->
                val result = chain.proceed()
                val source = trigger.get() ?: return@intercept result
                val custom = source.label ?: return@intercept result
                val row = rowView.invoke(chain.getArg(1)) as View
                val main = row.findViewById<TextView>(1) ?: return@intercept result
                val width = main.paint.measureText(custom)
                // The host gives its single-letter TextView less width than the glass plate.
                // Fit before layout so a second character cannot wrap to a hidden line.
                val cellWidth = row.layoutParams.width.takeIf { it > 0 } ?: source.bounds.width()
                val limit = minOf(source.bounds.width() / LETTER_CONTENT_SCALE,
                    (cellWidth - main.compoundPaddingLeft - main.compoundPaddingRight).toFloat()) * .90f
                if (width > limit && limit > 0f) main.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    main.textSize * limit / width)
                main.maxLines = 1
                main.text = custom
                result
            }
        }
    }

    fun face(body: View, previewWidth: Int): Path? {
        val track = bounds(body, previewWidth) ?: return null
        val previous = outlines[body]
        if (previous?.bounds == track) return previous.path
        val popup = body.parent as View
        val radius = layoutRadius?.invoke(popup, track, 4f * body.resources.displayMetrics.density) ?: return null
        return outline(body, track, radius, appearance(popup))
    }

    /** The frame and selection share the visible row height, excluding the host's key stem. */
    private fun bounds(body: View, previewWidth: Int): RectF? {
        val popup = body.parent as? View ?: return null
        if (body.width <= 0 || body.height <= 0 || popup.width <= 0 || popup.height <= 0) return null
        val track = RectF(body.left.toFloat(), maxOf(0, body.top).toFloat(),
            body.right.toFloat(), minOf(popup.height, body.bottom).toFloat())
        if (previewWidth > 0) {
            // Leave room around wide glyphs without changing the host's touch bounds.
            track.inset(previewInset(track.width(), previewWidth, 1.2f),
                previewInset(track.height(), previewWidth, 1.35f))
        }
        return track.takeUnless { it.isEmpty }
    }

    private fun outline(body: View, bounds: RectF, normal: Float, appearance: KeyAppearance?): Path {
        val radius = popupRadius(normal, bounds.width(), bounds.height(), appearance)
        val previous = outlines[body]
        if (previous?.bounds == bounds && previous.radius == radius) return previous.path
        val path = CouiCorners.path(bounds.width(), bounds.height(), radius).apply {
            offset(bounds.left, bounds.top)
        }
        outlines[body] = MenuOutline(bounds, radius, path)
        return path
    }

    private data class KeySource(val view: View, val bounds: Rect, val label: String?)
    private data class MenuOutline(val bounds: RectF, val radius: Float, val path: Path)
    internal class MenuRow(val id: Int, val view: View, val bounds: RectF) {
        val left = view.left
        val top = view.top
        val enabled = view.isEnabled
        var slot: CouiSegmentButton.Slot? = null
    }

    /** Owned by one mounted popup only. Selection and color are deliberately not cached. */
    internal class MenuLayout(private val track: RectF, val rows: List<MenuRow>,
        private val scrolling: Boolean, inset: Float,
    ) {
        val slots = rows.mapIndexedNotNull { index, row ->
            val left = when {
                scrolling -> row.bounds.left
                index == 0 -> track.left
                else -> (rows[index - 1].bounds.right + row.bounds.left) / 2f
            }
            val right = when {
                scrolling -> row.bounds.right
                index == rows.lastIndex -> track.right
                else -> (row.bounds.right + rows[index + 1].bounds.left) / 2f
            }
            CouiSegmentButton.slotBounds(track, left, right, inset, clipHorizontal = !scrolling)?.let {
                CouiSegmentButton.Slot(row.id, it, row.enabled).also { slot -> row.slot = slot }
            }
        }

        fun matches(popup: View, area: RectF, count: Int): Boolean {
            if (area != track || count != rows.size || popup.isLayoutRequested) return false
            for (row in rows) {
                val v = row.view
                val parent = v.parent as? View ?: return false
                if (parent.parent !== popup || parent.scrollX != 0 || parent.scrollY != 0 ||
                    !parent.matrix.isIdentity || !v.matrix.isIdentity || v.visibility != View.VISIBLE ||
                    v.isEnabled != row.enabled || v.left != row.left || v.top != row.top ||
                    v.width.toFloat() != row.bounds.width() || v.height.toFloat() != row.bounds.height()) return false
            }
            return true
        }

        fun align(key: KeyAppearance?, dark: Boolean) {
            val ink = popupInk(dark, key)
            for (row in rows) {
                val group = row.view as? ViewGroup ?: continue
                val indicator = row.slot?.bounds ?: continue
                // Move contents, never hit targets. Scrolled rows keep their native X.
                val x = if (scrolling) 0f else indicator.centerX() - row.bounds.centerX()
                val y = indicator.centerY() - row.bounds.centerY()
                for (child in 0 until group.childCount) {
                    val view = group.getChildAt(child)
                    view.translationX = x
                    view.translationY = y
                    if (key == null) continue
                    val text = view as? TextView
                    if (text != null && text.currentTextColor != ink) text.setTextColor(ink)
                    // Measuring the line is only needed to fit enlarged glyphs.
                    val line = if (key.textSize > key.size) text?.layout else null
                    val advance = if (line != null && line.lineCount > 0) line.getLineWidth(0) else 0f
                    val factor = popupInkScale(key, minOf(row.bounds.width(), track.width()), track.height(),
                        advance, text?.textSize ?: 0f)
                    view.scaleX = factor
                    view.scaleY = factor
                }
            }
        }
    }
}
