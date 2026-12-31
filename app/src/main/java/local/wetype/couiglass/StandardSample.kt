package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import com.itos.coui.layout.CouiPageDefaults

/** A crop of the standard keyboard, independent of the editor's floating layout. */
@Composable
internal fun StyleSample(part: Extra, board: BoardAppearance, dark: Boolean, preview: PreviewScene) {
    val styled = board.forPreview(dark)
    val keys = rememberPreviewMaterial(dark, docked = true, board = styled)
    val key = styled.sampleKey(part)
    val sample = if (part == Extra.WORDS) {
        remember(keys) { CandidateSample(dark, keys.surface) }
    } else null
    val popup = if (part != Extra.WORDS) {
        val toolbar = LocalToolbar.current
        val slots = remember(toolbar) { StandardKeys.popup(toolbar) }
        remember(keys, part, slots) { PopupSample(part == Extra.BUBBLE, dark, keys, slots) }
    } else null
    // Both crops stop partway into the following row. The glass itself continues
    // past the crop so the outer card never shows a second bottom edge.
    val visible = if (part == Extra.WORDS) 219f else 532f
    val top = board.topCornerPx(3f, StandardBoard.HEIGHT / 2f)
    val margin = 68f
    val widthFraction = .91f
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).padding(horizontal = CouiPageDefaults.horizontalMargin)
        .padding(top = 12.dp).fillMaxWidth().aspectRatio(StandardBoard.WIDTH / (widthFraction * (visible + margin)))
        .graphicsLayer {
            shape = CouiPageDefaults.shape
            clip = true
            compositingStrategy = CompositingStrategy.Offscreen
        }, contentAlignment = Alignment.TopCenter) {
        PreviewBackground(Modifier.matchParentSize(), preview.scene, preview.photo, strip = true)
        val width = maxWidth * widthFraction
        val upper = width * (top / StandardBoard.WIDTH)
        val shape = remember(upper) { RoundedCornerShape(topStart = upper, topEnd = upper) }
        val offset = width * (margin / StandardBoard.WIDTH)
        val panel = Modifier.offset(y = offset).width(width).fillMaxHeight()
        PanelShadow(panel, shape, 4.dp)
        SceneBlur(preview.scene, preview.photo, board, width, maxHeight, upper, strip = true) {
            IntOffset((maxWidth.roundToPx() - width.roundToPx()) / 2, offset.roundToPx())
        }
        Canvas(panel.clip(shape)
            .semantics { contentDescription = "${part.noun}预览" }) {
            val canvas = drawContext.canvas.nativeCanvas
            val scale = size.width / StandardBoard.WIDTH
            val saved = canvas.save()
            canvas.scale(scale, scale)
            keys.panelBase(canvas, styled, top)
            if (sample != null) {
                sample.draw(canvas, top, key)
                StandardKeys.draw(canvas, keys, StandardKeys.expand, styled, preview.globalCase)
                for (slot in StandardKeys.first) StandardKeys.draw(canvas, keys, slot, styled, preview.globalCase)
            } else popup?.draw(canvas, key, styled, preview.globalCase)
            canvas.restoreToCount(saved)
        }
    }
}

// The snapshot has already resolved the user's active controls against the preview
// palette. Preserve the last manual draft while an editor group leaves the list.
internal fun BoardAppearance.sampleKey(part: Extra): KeyAppearance = when (part) {
    Extra.WORDS -> candidates
    Extra.BUBBLE -> bubble
    Extra.MENU -> longPress
} ?: extra(part).key

/** Measured on 60201 at 1080 × 920. Keep the IDs, hints and artwork of the editor. */
internal object StandardKeys {
    private fun slot(id: String, left: Int, top: Int, width: Int = 90, height: Int = 90) =
        checkNotNull(BoardPages.slot(id)).copy(left = left, top = top, width = width, height = height)

    private fun letters(row: String, left: Int, top: Int) = row.mapIndexed { i, c ->
        slot(c.toString(), left + i * 107, top, 92, 130)
    }

    val expand = slot("candidate_expand", 954, 60)
    val first = letters("qwertyuiop", 13, 172)
    private val typing = first + letters("asdfghjkl", 66, 330) + letters("zxcvbnm", 173, 488) +
        slot("shift", 13, 488, 130, 130) + slot("delete", 938, 488, 130, 130)
    private val defaults = listOf(slot("keyboard", 576, 41), slot("clipboard", 702, 41),
        slot("traditional", 828, 41), slot("hide", 954, 41))
    private val logo = slot("logo", 36, 41)
    val popup = withTools(defaults)
    fun popup(toolbar: ToolbarLayout?) = if (toolbar == null) popup else withTools(toolbar.standard.fixed)

    private fun withTools(tools: List<PreviewSlot>) = buildList(1 + tools.size + typing.size) {
        add(logo)
        addAll(tools)
        addAll(typing)
    }

    fun draw(canvas: Canvas, material: PreviewMaterial, slot: PreviewSlot, board: BoardAppearance, globalCase: Int) {
        val saved = canvas.save()
        canvas.translate(slot.left.toFloat(), slot.top.toFloat())
        val appearance = board.drawingKey(slot.id)
        val visible = if (slot.id == "shift") appearance.forChild(false) else appearance
        material.key(canvas, slot, visible, globalCase, null, held = slot.id == "g")
        canvas.restoreToCount(saved)
    }
}

private class CandidateSample(private val dark: Boolean, private val surface: KeySurface) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bounds = Rect()
    private val words = listOf("你好", "👋", "拟好", "你号", "你要", "你还", "你也")
    private val pinyin = "ni'hao"

    fun draw(canvas: Canvas, top: Float, key: KeyAppearance) {
        val ink = popupInk(dark)
        paint.color = ink
        paint.textSize = 44f
        paint.getTextBounds(pinyin, 0, pinyin.length, bounds)
        // Same safe start column as the live composition viewport. Account for font
        // side bearings and the currently configured top-left corner.
        val x = maxOf(37, CandidatePinyinLayout.cornerStart(top, 6f) + 1)
        val saved = canvas.save()
        canvas.translate(x.toFloat(), 6f)
        canvas.scale(106f / bounds.width().coerceAtLeast(1), 34f / bounds.height().coerceAtLeast(1))
        canvas.drawText(pinyin, -bounds.left.toFloat(), -bounds.top.toFloat(), paint)
        canvas.restoreToCount(saved)

        val row = canvas.save()
        canvas.clipRect(0f, 54f, 936f, 166f)
        val scale = key.textSize / 100f
        paint.textSize = 56f * scale
        val advance = 112f * maxOf(1f, scale) + 60f
        var start = 13f
        for ((index, word) in words.withIndex()) {
            if (start >= 936f) break
            val end = start + advance - 20f
            if (index == 0) surface.at(0, 0).drawCandidate(canvas, start, 60f, end, 156f, 3f, dark, key)
            paint.color = key.inkColor(if (index == 0) 0xff23c891.toInt() else ink)
            paint.getTextBounds(word, 0, word.length, bounds)
            canvas.drawText(word, (start + end) / 2f - bounds.exactCenterX(), 107f - bounds.exactCenterY(), paint)
            start += advance
        }
        canvas.restoreToCount(row)
    }
}
