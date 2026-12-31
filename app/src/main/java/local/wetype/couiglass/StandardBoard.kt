package local.wetype.couiglass

import kotlin.math.roundToInt

/** Standard 60201 portrait panel, including the bottom system inset. The typing area
 * ends at y=776. The floating header and grip are not part of this coordinate space. */
internal object StandardBoard {
    const val WIDTH = 1080
    const val HEIGHT = 920

    // Preserve the measured key gaps instead of stretching the floating 998 x 814 window.
    // Subpage decoration and key bounds use the same mapping of the content area.
    const val SCALE_X = 1055f / 921f
    const val SCALE_Y = 604f / 555f
    const val LEFT = 13f - 38f * SCALE_X
    const val TOP = 172f - 221f * SCALE_Y
    fun x(value: Int) = (LEFT + value * SCALE_X).roundToInt()
    fun y(value: Int) = (TOP + value * SCALE_Y).roundToInt()

    private val measured = (StandardKeys.popup + StandardKeys.expand).associateBy { it.id }

    private fun project(slot: PreviewSlot): PreviewSlot {
        // Use this page's caption, hint, content type and navigation even for shared IDs.
        measured[slot.id]?.let { key ->
            return slot.copy(left = key.left, top = key.top, width = key.width, height = key.height)
        }
        if (slot.top == 656 && slot.height == 120) {
            val bounds = when (slot.id) {
                "num" -> 13 to 145
                "emoji" -> 173 to 92
                "dot" -> 280 to 92
                "space" -> if (slot.left == 363) 387 to 334 else 494 to 227
                "at" -> 387 to 92
                "switch" -> 735 to 105
                "enter" -> 854 to 214
                else -> null
            }
            if (bounds != null) return slot.copy(left = bounds.first, top = 646, width = bounds.second, height = 130)
        }
        val left = x(slot.left)
        val top = y(slot.top)
        return slot.copy(left = left, top = top,
            width = x(slot.left + slot.width) - left, height = y(slot.top + slot.height) - top)
    }

    fun slots(page: String, toolbar: ToolbarLayout?, selected: String): List<PreviewSlot> {
        if (ClipboardPreview.supports(page)) return ClipboardPreview.keys(page, docked = true)
        val source = BoardPages.slots(page)
        val leading = source.first()
        if (leading.id != "logo" && leading.id != "editor_done") return source.map(::project)
        // Reuse the toolbar's measured standard row. Only an explicitly selected
        // exit-floating action needs the wider set of controls.
        val standard = if (toolbar != null && selected != "dock") toolbar.standard else {
            val row = toolbar?.row(page)
            val actions = if (row != null) row.scrolling + row.fixed
                else source.drop(1).takeWhile { it.top < 205 }
            ToolbarRow(if (selected == "dock") actions else actions.filterNot { it.id == "dock" }, standard = true)
        }
        return buildList {
            add(leading.copy(left = 36, top = 41, width = 90, height = 90))
            addAll(standard.visibleFor(selected))
            for (key in source) if (key.top >= 205) add(project(key))
        }
    }
}
