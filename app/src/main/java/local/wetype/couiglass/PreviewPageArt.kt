package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private fun isGrid(page: String) = page == "words" || page == "single" || page == "firstStroke"
private val candidateTabEdges = intArrayOf(216, 380, 543, 782)
private val candidateLabels = listOf("词频", "单字", "手写找字")
private val candidateTargets = listOf("words", "single", "find")

/** Only local page transitions are allowed. System actions and personal data stay with the IME. */
@Composable
internal fun PreviewPanelLinks(page: String, onPage: (String) -> Unit, docked: Boolean,
    select: (String?) -> Unit,
) {
    if (!page.startsWith("tools") && !page.startsWith("edit") && !ClipboardPreview.supports(page) &&
        !page.startsWith("symbols") && !page.startsWith("emoji") && !isGrid(page)) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sx = maxWidth / if (docked) StandardBoard.WIDTH else 998
        val sy = maxHeight / if (docked) StandardBoard.HEIGHT else 814
        @Composable fun link(x: Int, y: Int, w: Int, h: Int, target: String?, part: String? = null) {
            val left = if (docked) StandardBoard.x(x) else x
            val top = if (docked) StandardBoard.y(y) else y
            val width = if (docked) StandardBoard.x(x + w) - left else w
            val height = if (docked) StandardBoard.y(y + h) - top else h
            Box(Modifier.absoluteOffset(sx * left, sy * top)
                .size(sx * width, sy * height)
                .semantics { contentDescription = part?.let { keyName(it, page) } ?: BoardPages.title(requireNotNull(target)) }
                .combinedClickable(interactionSource = null, indication = null, role = Role.Button,
                    onLongClickLabel = target?.let { "切换到${BoardPages.title(it)}" },
                    onLongClick = if (part != null && target != null) ({ onPage(target) }) else null,
                    onClick = { if (part != null) select(part) else if (target != null) onPage(target) }))
        }
        for (slot in BoardPages.slots(page)) if (slot.id == PanelParts.EMOJI || slot.id == PanelParts.STROKES ||
            slot.id == PanelParts.CELLS) link(slot.left, slot.top, slot.width, slot.height, null, slot.id)
        when {
            isGrid(page) -> {
                for (i in candidateTargets.indices) {
                    val left = candidateTabEdges[i]
                    link(left, 119, candidateTabEdges[i + 1] - left, 82, candidateTargets[i], PanelParts.WORDS)
                }
                if (page != "firstStroke") link(191, 676, 615, 103, null, PanelParts.CELLS)
            }
            page.startsWith("symbols") ->
                link(174, 671, 781, 88, if (page == "symbols") "symbols8" else "symbols", PanelParts.SYMBOLS)
            ClipboardPreview.supports(page) -> {
                val tabs = checkNotNull(BoardPages.slot(PanelParts.CLIP, page))
                val half = tabs.width / 2
                link(tabs.left, tabs.top, half, tabs.height, "clip", PanelParts.CLIP)
                link(tabs.left + half, tabs.top, tabs.width - half, tabs.height, "phrase", PanelParts.CLIP)
            }
            page.startsWith("edit") || page.startsWith("tools") -> {
                val base = if (page.startsWith("edit")) "edit" else "tools"
                for (index in 0..2) link(406 + 62 * index, 699, 62, 80,
                    if (index == 0) base else base + (index + 1))
            }
        }
    }
}

/** Shared category strips and sample content are drawn once under the keys. */
internal class PreviewPageArt(private val dark: Boolean, private val tones: BoardTones?, private val surface: KeySurface) {
    private val ink = tones?.ink ?: if (dark) 0xfff3f3f5.toInt() else 0xff171719.toInt()
    private val soft = CouiPalette.fade(ink, 145)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val bounds = Rect()
    private val segment by lazy(LazyThreadSafetyMode.NONE) { CouiSegmentButton.Material(3f) }
    private val symbolTabs by lazy(LazyThreadSafetyMode.NONE) {
        // The scroll viewport in SymbolCategories exposes six and a half cells.
        val track = RectF(174f, 671f, 955f, 759f)
        val step = (track.width() + 6f) / 6.5f
        Strip(track, 6f, 7, scrollable = true) { index ->
            val x = track.left - 3f + index * step
            CouiSegmentButton.slotBounds(track, x + 6f, x + step - 6f, 6f,
                x + step / 2f, clipHorizontal = false)
        }
    }
    private val emojiTabs by lazy(LazyThreadSafetyMode.NONE) { emojiStrip(850f) }
    private val sendTabs by lazy(LazyThreadSafetyMode.NONE) { emojiStrip(744f) }
    private val clipboardTabs by lazy(LazyThreadSafetyMode.NONE) {
        val tabs = checkNotNull(BoardPages.slot(PanelParts.CLIP))
        val track = RectF(tabs.left.toFloat(), tabs.top.toFloat(),
            (tabs.left + tabs.width).toFloat(), (tabs.top + tabs.height).toFloat())
        val gap = 9f / StandardBoard.SCALE_Y
        Strip(track, gap, 2) { index ->
            val x = track.left + index * track.width() / 2f
            CouiSegmentButton.slotBounds(track, x, x + track.width() / 2f, gap, x + track.width() / 4f)
        }
    }
    private val handwriting = RectF()
    private val wordTabs by lazy(LazyThreadSafetyMode.NONE) {
        val track = RectF(candidateTabEdges.first().toFloat(), 119f, candidateTabEdges.last().toFloat(), 201f)
        Strip(track, 9f, candidateLabels.size) { i ->
            CouiSegmentButton.slotBounds(track, candidateTabEdges[i].toFloat(), candidateTabEdges[i + 1].toFloat(), 9f)
        }
    }
    private val strokeTabs by lazy(LazyThreadSafetyMode.NONE) {
        val track = RectF(191f, 676f, 806f, 779f)
        val step = track.width() / 5f
        Strip(track, 6f, 5) { i ->
            val left = track.left + i * step
            CouiSegmentButton.slotBounds(track, left, left + step, 6f)
        }
    }
    private val pager by lazy(LazyThreadSafetyMode.NONE) { IndicatorCapsule(3f) }
    private val dots by lazy(LazyThreadSafetyMode.NONE) { PageIndicatorTrace(3f) }
    private val pagerBounds = RectF(400f, 697f, 598f, 781f)
    private val pagerScale by lazy(LazyThreadSafetyMode.NONE) {
        android.graphics.Matrix().apply { setScale(.95f, 1f, 499f, 739f) }
    }

    private fun pen(argb: Int, stroke: Float = 0f) = paint.apply {
        color = argb
        style = if (stroke == 0f) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = stroke
    }

    private fun Canvas.label(text: String, x: Float, y: Float, size: Float, color: Int = soft) {
        pen(color).textSize = size
        paint.getTextBounds(text, 0, text.length, bounds)
        drawText(text, x - bounds.exactCenterX(), y - bounds.exactCenterY(), paint)
    }

    private val rowEdge by lazy(LazyThreadSafetyMode.NONE) { ListEdgeFade(true) }

    fun rowShift(width: Float, docked: Boolean): Float {
        val full = ClipboardPreview.WIDTH / if (docked) 1f else StandardBoard.SCALE_X
        return if (full - width > 1f) full - width else 0f
    }

    fun startRow(canvas: Canvas, slot: PreviewSlot, shift: Float): Int {
        rowEdge.setViewport(0, slot.width)
        rowEdge.include(-shift, slot.width.toFloat(), 48)
        return rowEdge.save(canvas, slot.height)
    }

    fun rowText(canvas: Canvas, slot: PreviewSlot, key: KeyAppearance, docked: Boolean, viewport: Int) {
        // The clipboard's first line stays at the same height when it has a second line of shortcuts.
        val scaleX = if (docked) 1f else StandardBoard.SCALE_X
        val scaleY = if (docked) 1f else StandardBoard.SCALE_Y
        val x = (if (viewport != 0) 27f else 88f) / scaleX
        val y = ClipboardPreview.ROW / (2f * scaleY)
        val text = checkNotNull(slot.hint)
        val foreground = key.inkColor(if (dark) -1 else ink)
        val em = 45f / scaleY * key.textSize / 100f
        pen(foreground).textSize = em
        val width = minOf(paint.measureText(text), slot.width - x - 24f / scaleX)
        val saved = canvas.save()
        canvas.clipRect(x, 0f, x + width, 2f * y)
        canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
        canvas.restoreToCount(saved)
        if (viewport != 0) {
            rowEdge.draw(canvas, slot.height)
            canvas.restoreToCount(viewport)
        }
    }

    /** S15 uses a horizontal label next to the icon. The glyph and the visible
     * caption have separate defaults from the name shown in the editor. */
    fun clipboardAction(canvas: Canvas, slot: PreviewSlot, key: KeyAppearance, docked: Boolean) = with(canvas) {
        val destructive = slot.id == "clip_remove" || slot.id == "phrase_remove"
        val confirm = slot.id == "clip_confirm" || slot.id == "phrase_confirm"
        val color = key.inkColor(when {
            destructive -> if (dark) 0xfffa5c60.toInt() else 0xfffa5151.toInt()
            confirm -> if (dark) -1 else ink
            else -> if (dark) 0xff32be98.toInt() else 0xff07a76d.toInt()
        })
        val symbol = checkNotNull(slot.icon)
        val scale = (if (docked) 1f else .89f) * key.textSize / 100f
        if (symbol.startsWith("action:")) {
            val text = key.label ?: when {
                confirm -> "删除"
                slot.id == "clip_add" -> "常用语"
                else -> slot.label
            }
            paint.textSize = 42f * scale
            val advance = paint.measureText(text).coerceAtLeast(1f)
            val width = minOf(advance, slot.width * .92f - 60f * scale)
            label(text, 30f * scale, 0f, paint.textSize * width / advance, color)
            translate(-width / 2f - 6f * scale, 0f)
            if (key.icon != 0 && KeyContent.drawKeyIcon(this, key, 0f, 0f, 60f * scale, color, dark)) return@with
        }
        scale(scale, scale)
        when {
            destructive || confirm -> icon(this, "bin", color, false)
            symbol == "action:plus" -> {
                drawLine(-15f, 0f, 15f, 0f, pen(color, 4f))
                drawLine(0f, -15f, 0f, 15f, paint)
            }
            else -> icon(this, symbol.removePrefix("action:"), color, false)
        }
    }

    /** Static layout only. The two paint passes and inset geometry are the actual IME's. */
    private class Strip(val track: RectF, val gap: Float, count: Int, val scrollable: Boolean = false,
        bounds: (Int) -> RectF?) {
        val slots = List(count) { CouiSegmentButton.Slot(it, checkNotNull(bounds(it))) }
        val radius = if (scrollable) track.height() / 2f else CouiSegmentButton.trackRadius(track, slots)
    }

    private fun emojiStrip(right: Float): Strip {
        val track = RectF(146f, 684f, right, 777f)
        val step = track.width() / 8f
        return Strip(track, 6f, 8) { index ->
            val x = track.left + index * step
            val center = x + step / 2f + when (index) { 0 -> -3f; 7 -> 3f; else -> 0f }
            CouiSegmentButton.slotBounds(track, x + 6f, x + step - 6f, 6f, center)
        }
    }

    private fun Canvas.strip(rail: Strip, selected: Int, key: KeyAppearance?, ring: Int?) {
        segment.drawTrack(this, surface, rail.track, rail.radius, dark, appearance = key)
        if (selected >= 0) segment.drawIndicator(this, surface, rail.track, rail.radius, dark,
            rail.slots[selected].bounds, if (rail.scrollable) rail.gap else null, appearance = key)
        if (ring != null) {
            val radius = popupRadius(rail.radius, rail.track.width(), rail.track.height(), key)
            drawRoundRect(rail.track, radius, radius, pen(ring, 5f))
        }
    }

    // Full-screen handwriting has no latched selection after the finger is released.
    fun handwritingTrack(canvas: Canvas, width: Float, height: Float) {
        handwriting.set(0f, 0f, width, height)
        segment.drawTrack(canvas, surface, handwriting, minOf(height, width / 4f) / 2f, dark)
    }

    fun draw(canvas: Canvas, page: String, board: BoardAppearance, active: String?, accent: Int) = with(canvas) {
        if (isGrid(page) || page == "composing" || page == "find" || page == "find9") {
            candidatePanel(page, board, active, accent)
        }
        when (page) {
            "zh123", "en123", "zh123Done", "en123Done", "symbols", "symbols8", "pad", "padDone", "pad9" -> {
                val symbols = if (page.startsWith("pad")) padSymbols else shortcuts
                for ((i, c) in symbols.withIndex()) {
                    val y = when (c) {
                        "“", "”" -> 147f
                        "、", "。", ".", "…" -> 176f
                        else -> 162f
                    }
                    label(c, 70f + 101f * i, y, 48f, ink)
                }
                drawLine(847f, 134f, 847f, 186f, pen(CouiPalette.fade(ink, 50), 2f))
                if (page.startsWith("symbols")) {
                    val selected = if (page == "symbols") 0 else 3
                    val key = board.segmentKey(PanelParts.SYMBOLS)
                    strip(symbolTabs, selected, key, accent.takeIf { active == PanelParts.SYMBOLS })
                    symbolIcons(selected, key)
                }
            }
            "emoji", "emojiSend" -> {
                emojiHeader()
                val rail = if (page == "emoji") emojiTabs else sendTabs
                val key = board.segmentKey(PanelParts.EMOJI)
                strip(rail, 2, key, accent.takeIf { active == PanelParts.EMOJI })
                emojiIcons(rail, 2, key)
            }
            "clip", "phrase", "clipMore" -> {
                val key = board.segmentKey(PanelParts.CLIP)
                strip(clipboardTabs, if (page == "phrase") 1 else 0, key, accent.takeIf { active == PanelParts.CLIP })
                val size = 36f * (key?.textSize ?: 100) / 100f
                val color = key?.inkColor(ink) ?: CouiPalette.fade(ink, 220)
                val rail = clipboardTabs
                val y = rail.track.centerY()
                label("剪贴板", rail.slots[0].bounds.centerX(), y, size, color)
                label("常用语", rail.slots[1].bounds.centerX(), y, size, color)
                if (page == "phrase") {
                    label("输入前3个字或其拼音首字母即可快速发送", rail.track.centerX(),
                        (204f - StandardBoard.TOP) / StandardBoard.SCALE_Y, 33f, CouiPalette.fade(ink, 102))
                }
            }
            "tools", "tools2", "tools3", "edit", "edit2", "edit3" -> {
                val selected = (page.last().digitToIntOrNull() ?: 1) - 1
                val saved = save()
                translate(499f, 739f)
                scale(.95f, 1f)
                translate(-499f, -739f)
                pager.resize(pagerBounds.width(), pagerBounds.height())
                pager.draw(this, pagerBounds, dark, tones, surface, pagerScale)
                translate(499f, 739f)
                dots.draw(this, 3, selected.toFloat(), dark, tones)
                restoreToCount(saved)
            }
            "find", "find9" -> {
                val base = if (page == "find") BoardPages.HOME else "t9"
                for (slot in BoardPages.slots(base)) if (slot.top >= 205 &&
                    BoardPages.slots(page).none { it.top == slot.top && it.left < slot.left + slot.width &&
                        slot.left < it.left + it.width }) {
                    val x = slot.left.toFloat()
                    val y = slot.top.toFloat()
                    drawRoundRect(x, y, x + slot.width, y + slot.height, 22f, 22f, pen(CouiPalette.fade(ink, 22)))
                }
            }
        }
        Unit
    }

    // Fixed, local examples. The editor never asks the host for personal candidate history.
    private fun Canvas.candidatePanel(page: String, board: BoardAppearance, active: String?, accent: Int) {
        label("jie", 89f, 86f, 37f, ink)
        if (!isGrid(page)) {
            val appearance = board.candidates ?: KeyAppearance.DEFAULT
            val scale = appearance.textSize / 100f
            val color = appearance.inkColor(ink)
            val step = 100f * scale.coerceAtLeast(1f)
            val checkpoint = save()
            clipRect(29f, 108f, 842f, 211f)
            for (index in 0..7) {
                val x = 40f + (index + .5f) * step
                if (x > 842f) break
                if (index == 0) {
                    surface.drawCandidate(this, 40f, 115f, 40f + step, 203f, 3f, dark, appearance)
                }
                label(singles[index], x, 159f, 48f * scale,
                    if (index == 0) appearance.inkColor(0xff23c891.toInt()) else color)
            }
            restoreToCount(checkpoint)
            return
        }
        val words = board.segmentKey(PanelParts.WORDS)
        strip(wordTabs, if (page == "words") 0 else 1, words, accent.takeIf { active == PanelParts.WORDS })
        for ((index, title) in candidateLabels.withIndex()) {
            label(title, wordTabs.slots[index].bounds.centerX(), 160f, 36f * (words?.textSize ?: 100) / 100f,
                words?.inkColor(ink) ?: ink)
        }
        val samples = if (page == "words") frequent else singles
        val cells = if (page == "firstStroke") 20 else 24
        val cell = board.gridKey
        val w = 145f * cell.size / 100f
        val h = 103f * cell.size / 100f
        val ring = active == PanelParts.CELLS
        val radius = if (ring) KeySurface.radius(w, h, 3f, cell) else 0f
        val textColor = cell.inkColor(ink)
        val scale = cell.textSize / 100f
        for (index in 0 until cells) {
            val x = 263.5f + index % 5 * 156.5f
            val y = 268.5f + index / 5 * 114.75f
            surface.draw(this, x - w / 2, y - h / 2, x + w / 2, y + h / 2, 3f, 255, false, dark, null, cell)
            if (ring) drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2,
                radius, radius, pen(accent, 4f))
            // Match CandidateAppearance.drawRow. Only enlarged strings can exceed the native cell.
            val fit = if (scale > 1f) {
                paint.textSize = 44f
                CandidateAppearance.rowScale(cell.textSize, paint.measureText(samples[index]), 121f)
            } else scale
            label(samples[index], x, y, 44f * fit, textColor)
        }
        if (page == "firstStroke") {
            val strokes = board.segmentKey(PanelParts.STROKES)
            strip(strokeTabs, 2, strokes, accent.takeIf { active == PanelParts.STROKES })
            for ((index, glyph) in strokeNames.withIndex()) {
                label(glyph, strokeTabs.slots[index].bounds.centerX(), 728f, 36f * (strokes?.textSize ?: 100) / 100f,
                    strokes?.inkColor(ink) ?: ink)
            }
        }
    }

    private fun Canvas.clock(x: Float, y: Float, color: Int) {
        val stroke = pen(color, 3.4f)
        drawCircle(x, y, 19f, stroke)
        drawLine(x, y - 13f, x, y + 3f, stroke)
        drawLine(x - 8f, y + 3f, x, y + 3f, stroke)
    }

    private fun Canvas.symbolIcons(selected: Int, key: KeyAppearance?) {
        for ((index, slot) in symbolTabs.slots.withIndex()) {
            val x = slot.bounds.centerX()
            val y = slot.bounds.centerY()
            val saved = save()
            val factor = (key?.textSize ?: 100) / 100f
            scale(factor, factor, x, y)
            val normal = if (index == selected) ink else soft
            val color = key?.inkColor(normal) ?: normal
            when (index) {
                0 -> clock(x, y, color)
                1, 2 -> label(if (index == 1) "中" else "英", x, y, 36f, color)
                3 -> {
                    label("{  }", x, y - 11f, 22f, color)
                    label("《》", x, y + 11f, 20f, color)
                }
                4 -> {
                    label("$ ¥", x, y - 10f, 23f, color)
                    label("£ €", x, y + 11f, 23f, color)
                }
                5 -> {
                    label("+ =", x, y - 11f, 26f, color)
                    label("× ÷", x, y + 11f, 26f, color)
                }
                6 -> for (i in -1..1) drawLine(x - 14f, y + i * 10f, x - 3f, y + i * 10f,
                    pen(CouiPalette.fade(color, 78), 2f))
            }
            restoreToCount(saved)
        }
    }

    private fun Canvas.emojiHeader() {
        label("表情", 86f, 115f, 31f)
        label("定制表情", 765f, 115f, 31f)
        drawLine(850f, 96f, 850f, 132f, pen(CouiPalette.fade(ink, 35), 1f))
        val saved = save()
        rotate(45f, 667f, 118f)
        drawRoundRect(664f, 104f, 670f, 132f, 1f, 1f, pen(soft, 2f))
        drawLine(664f, 112f, 670f, 112f, paint)
        restoreToCount(saved)
        label("✦", 665f, 100f, 12f)
        label("✦", 684f, 100f, 12f)
        label("✦", 684f, 121f, 12f)
    }

    private fun Canvas.emojiIcons(rail: Strip, selected: Int, key: KeyAppearance?) {
        for ((index, slot) in rail.slots.withIndex()) {
            val saved = save()
            translate(slot.bounds.centerX(), slot.bounds.centerY())
            val factor = (key?.textSize ?: 100) / 100f
            scale(factor, factor)
            val normal = if (index == selected) ink else soft
            val color = key?.inkColor(normal) ?: normal
            val stroke = pen(color, 3.2f)
            when (index) {
                0 -> {
                    drawCircle(-6f, 0f, 5f, pen(color))
                    drawCircle(8f, -7f, 3f, paint)
                    drawArc(-10f, -4f, 10f, 14f, 22f, 136f, false, pen(color, 3f))
                    drawArc(2f, -14f, 15f, -2f, 208f, 126f, false, paint)
                    label("✦", -12f, -9f, 14f, color)
                }
                1 -> clock(0f, 0f, color)
                2 -> {
                    drawCircle(0f, 0f, 20f, stroke)
                    drawArc(-9f, -9f, 9f, 10f, 28f, 124f, false, stroke)
                    drawCircle(-7f, -5f, 2.1f, pen(color))
                    drawCircle(7f, -5f, 2.1f, paint)
                }
                3 -> {
                    drawCircle(0f, 0f, 7f, stroke)
                    repeat(5) {
                        drawArc(-8f, -20f, 8f, -4f, 32f, -242f, false, stroke)
                        rotate(72f)
                    }
                }
                4 -> {
                    drawRoundRect(-20f, 0f, 20f, 17f, 3f, 3f, stroke)
                    drawRoundRect(-13f, -12f, 13f, 0f, 3f, 3f, stroke)
                    for (i in -1..1) drawLine(8f * i, -20f, 8f * i, -16f, stroke)
                    drawLine(-19f, 8f, 19f, 8f, stroke)
                }
                5 -> {
                    drawCircle(0f, 0f, 20f, stroke)
                    drawLine(-20f, 0f, 20f, 0f, stroke)
                    drawLine(0f, -20f, 0f, 20f, stroke)
                    drawArc(-33f, -19f, -10f, 19f, -55f, 110f, false, stroke)
                    drawArc(10f, -19f, 33f, 19f, 125f, 110f, false, stroke)
                }
                6 -> {
                    label("〒 ♪", 0f, -11f, 21f, color)
                    label("& %", 0f, 11f, 22f, color)
                }
                7 -> {
                    path.rewind()
                    path.moveTo(-13f, 18f); path.lineTo(-13f, -17f)
                    path.cubicTo(-2f, -9f, 2f, -22f, 13f, -15f)
                    path.lineTo(13f, 4f); path.cubicTo(2f, -3f, -2f, 10f, -13f, 2f)
                    drawPath(path, stroke)
                }
            }
            restoreToCount(saved)
        }
    }

    fun icon(canvas: Canvas, name: String, color: Int, card: Boolean, glyphScale: Float = 1f) = with(canvas) {
        val line = pen(color, 4f)
        when (name) {
            "pin", "unpin" -> {
                line.strokeWidth = 4.5f
                drawLine(-15f, -19f, 15f, -19f, line)
                val tip = if (name == "pin") -10f else 20f
                val wing = if (name == "pin") 4f else 6f
                drawLine(0f, -10f, 0f, 20f, line)
                drawLine(-15f, wing, 0f, tip, line)
                drawLine(0f, tip, 15f, wing, line)
            }
            "pencil" -> {
                line.strokeWidth = 4.5f
                path.rewind()
                path.moveTo(7f, -18f); path.lineTo(-18f, -18f); path.lineTo(-18f, 18f)
                path.lineTo(18f, 18f); path.lineTo(18f, -7f)
                drawPath(path, line)
                drawLine(0f, 0f, 20f, -20f, line)
            }
            "split" -> {
                drawRoundRect(-17f, -12f, 9f, 19f, 1f, 1f, line)
                drawLine(-10f, -19f, 17f, -19f, line)
                drawLine(17f, -19f, 17f, 12f, line)
                drawLine(-10f, 4f, -5f, 9f, line)
                drawLine(-5f, 9f, 3f, 0f, line)
            }
            "bin" -> {
                line.strokeWidth = 4.5f
                drawLine(-21f, -12f, 21f, -12f, line)
                drawRoundRect(-16f, -12f, 16f, 21f, 1f, 1f, line)
                drawRoundRect(-10f, -21f, 10f, -12f, 1f, 1f, line)
                drawLine(-4f, -1f, -4f, 10f, line)
                drawLine(4f, -1f, 4f, 10f, line)
            }
            "pinyinTray" -> for ((index, text) in syllables.withIndex()) {
                label(text, 0f, (index - 1) * 115f / (.92f * glyphScale), 43f, color)
            }
            "check" -> {
                drawLine(-17f, 0f, -5f, 12f, line)
                drawLine(-5f, 12f, 18f, -13f, line)
            }
            "nine" -> for (r in -1..1) for (c in -1..1) {
                val x = c * 16f
                val y = r * 16f
                drawRoundRect(x - 6f, y - 6f, x + 6f, y + 6f, 3f, 3f, pen(color))
            }
            "settings" -> for (r in -1..1 step 2) {
                val x = r * 8f
                val y = r * 10f
                drawCircle(x, y, 5f, line)
                drawLine(-22f, y, x - 5f, y, line)
                drawLine(x + 5f, y, 22f, y, line)
            }
            "wave" -> for (i in -2..2) {
                val h = 19f - 8 * kotlin.math.abs(i)
                drawLine(i * 10f, -h, i * 10f, h, line)
            }
            "clock" -> {
                drawCircle(0f, 0f, 22f, line)
                drawLine(0f, -12f, 0f, 0f, line)
                drawLine(0f, 0f, 9f, 8f, line)
            }
            "sticker" -> {
                drawRoundRect(-20f, -20f, 20f, 20f, 9f, 9f, line)
                drawLine(4f, 20f, 20f, 4f, line)
                drawCircle(-8f, -6f, 2.4f, pen(color))
                drawCircle(6f, -6f, 2.4f, paint)
                drawArc(-11f, -5f, 7f, 9f, 10f, 159f, false, pen(color, 3f))
            }
            "air", "airIcon" -> {
                val caption = !card && name == "air"
                if (caption) translate(-83f, 0f)
                path.rewind()
                path.moveTo(-17f, 0f); path.lineTo(20f, -16f); path.lineTo(15f, 17f)
                path.lineTo(1f, 6f); path.lineTo(11f, -6f); path.lineTo(1f, 6f); path.close()
                drawPath(path, line)
                if (caption) label("隔空传送", 117f, 0f, 35f, color)
            }
            "trash" -> {
                drawRoundRect(-15f, -12f, 15f, 20f, 4f, 4f, line)
                drawLine(-20f, -12f, 20f, -12f, line)
                drawLine(-6f, -20f, 6f, -20f, line)
            }
            "cube" -> {
                path.rewind()
                path.moveTo(0f, -21f); path.lineTo(20f, -11f); path.lineTo(20f, 11f)
                path.lineTo(0f, 22f); path.lineTo(-20f, 11f); path.lineTo(-20f, -11f); path.close()
                drawPath(path, line)
                drawLine(-20f, -11f, 0f, 0f, line)
                drawLine(20f, -11f, 0f, 0f, line)
                drawLine(0f, 0f, 0f, 22f, line)
            }
            "mini" -> {
                val stroke = pen(if (card) color else CouiPalette.fade(color, if (dark) 196 else 144), 4f)
                path.rewind()
                path.moveTo(18f, -5f)
                path.quadTo(21f, -8f, 18f, -10f)
                path.lineTo(4f, -21f)
                path.quadTo(0f, -25f, -4f, -21f)
                path.lineTo(-18f, -10f)
                path.quadTo(-22f, -7f, -18f, -4f)
                path.lineTo(-4f, 7f)
                path.quadTo(0f, 10f, 5f, 6f)
                repeat(2) {
                    drawPath(path, stroke)
                    rotate(180f)
                }
            }
            "文A" -> {
                val stroke = pen(if (card) color else CouiPalette.fade(color, if (dark) 196 else 144), 3.7f)
                path.rewind()
                path.moveTo(-12f, -21f)
                path.lineTo(-11f, -18f)
                path.moveTo(-22f, -16.5f)
                path.lineTo(-2f, -16.5f)
                path.moveTo(-19f, -16f)
                path.quadTo(-14f, -3f, -2f, 0f)
                path.moveTo(-5f, -16f)
                path.quadTo(-10f, -3f, -22f, 0f)
                path.moveTo(3f, 20f)
                path.lineTo(11f, -1f)
                path.lineTo(14f, -1f)
                path.lineTo(22f, 20f)
                path.moveTo(6f, 13f)
                path.lineTo(19f, 13f)
                drawPath(path, stroke)
                repeat(2) {
                    path.rewind()
                    path.moveTo(7f, -18f)
                    path.lineTo(11f, -18f)
                    path.quadTo(19f, -18f, 19f, -8f)
                    drawPath(path, stroke)
                    rotate(180f)
                }
            }
            "rays" -> repeat(12) {
                drawLine(0f, -12f, 0f, -22f, line)
                rotate(30f)
            }
            "photo", "window", "resize", "manage", "onehand" -> {
                drawRoundRect(-20f, -19f, 20f, 19f, 5f, 5f, line)
                val symbol = when (name) {
                    "photo" -> "◩"
                    "window" -> "▣"
                    "resize" -> "↕"
                    "manage" -> "⚙︎"
                    else -> "↙"
                }
                label(symbol, 0f, 0f, 29f, color)
            }
            else -> {
                val symbol = when (name) {
                    "edit" -> "✧+"
                    "hand" -> "写"
                    "sparkle" -> "✧"
                    else -> name
                }
                label(symbol, 0f, 0f, if (symbol.length > 1) 37f else 49f, color)
            }
        }
        Unit
    }

    private companion object {
        val padSymbols = "。？！…、.“”".map { it.toString() }
        val shortcuts = "、。“”@.？-".map { it.toString() }
        val singles = listOf("接", "节", "街", "结", "解", "姐", "界", "借", "洁", "杰",
            "介", "捷", "阶", "届", "皆", "截", "戒", "揭", "芥", "睫", "桔", "劫", "竭", "藉")
        val frequent = listOf("结果", "接着", "节目", "结束", "解决", "街道", "姐姐", "接受", "结论", "解释") +
            singles.take(14)
        val syllables = listOf("jie", "ji", "jue")
        val strokeNames = listOf("一", "丨", "丿", "丶", "ㄥ")
    }
}
