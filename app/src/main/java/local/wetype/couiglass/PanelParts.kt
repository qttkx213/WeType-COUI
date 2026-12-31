package local.wetype.couiglass

import android.view.View
import android.widget.TextView

/** Styles are bound to the role of a native view, never to its text or a list position. */
internal object PanelParts {
    const val CELLS = "candidate_cells"
    const val CLIP = "seg_clip"
    const val WORDS = "seg_words"
    const val STROKES = "seg_strokes"
    const val EMOJI = "seg_emoji"
    const val SYMBOLS = "seg_symbols"
    const val TRAY = "tray_symbols"

    fun segment(id: String) = id.startsWith("seg_")
    fun shared(id: String) = id == CELLS || id == "clip_row" || id == "phrase_row" || id == "clip_keyword"
    fun fixedContent(id: String) = segment(id) || shared(id)
    fun indicator(id: String) = segment(id) || id == TRAY || id == "candidate_pinyin"

    interface Track { val part: String }

    // Resolve applicable passes once per immutable board. A single new letter label
    // should never make every ImageView walk its ancestors for segment and card ink.
    const val ROWS = 1
    const val TRACKS = 2
    const val CARDS = 4

    fun inkTargets(board: BoardAppearance): Int {
        var targets = if (board.tones != null) ROWS or TRACKS else 0
        for ((id, key) in board.keys) {
            if (!key.changesInk) continue
            if ((shared(id) && id != CELLS) || id == STROKES) targets = targets or ROWS
            if (segment(id)) targets = targets or TRACKS
            if (key.customContent && KeyContent.mixed(id)) targets = targets or CARDS
        }
        return targets
    }

    @JvmStatic fun inkId(view: View, targets: Int): String? {
        if (targets and ROWS != 0 && view is TextView) when (view.hostId) {
            ExpandedCandidates.WORD_LABEL -> return null // Its row already handles candidate ink.
            KeyboardStyle.CLIPBOARD_TEXT -> return "clip_row"
            KeyboardStyle.PHRASE_TEXT, 0x7f09019d -> return "phrase_row"
            0x7f0902d2 -> return "clip_keyword"
            in 0x7f0905f2..0x7f0905f6 -> return STROKES
        }
        if (targets and TRACKS == 0) return null
        // Segments may be simple TextViews or nested RecyclerView cells. Read this
        // from the current parent so recycled icons never carry over another style.
        var parent = view.parent
        repeat(4) {
            val group = parent as? View ?: return null
            (group.background as? Track)?.let { return it.part }
            parent = group.parent
        }
        return null
    }
}

internal fun BoardAppearance.segmentKey(id: String): KeyAppearance? {
    if (id !in keys && tones == null) return null
    // Native tracks are capsules. Do not implicitly apply a global single-key corner.
    return drawingKey(id)
}

internal fun BoardAppearance.resolveGridKey(): KeyAppearance {
    if (PanelParts.CELLS in keys || candidates == null) return drawingKey(PanelParts.CELLS)
    // Preserve earlier custom candidate text until a dedicated expanded-row style is set.
    val previous = candidates
    return drawingKey(PanelParts.CELLS).copy(ink = previous.ink, textAlpha = previous.textAlpha,
        textSize = previous.textSize)
}

internal fun KeyAppearance?.selectionColor(fallback: Int? = null): Int? =
    this?.indicator?.takeIf { it.enabled }?.rgb?.or(0xff000000.toInt()) ?: fallback
