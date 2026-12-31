package local.wetype.couiglass

/** A sheet-local undo stack. Store the state before the first copy to each target,
 * even if the user later includes the label or switches keyboard pages. */
internal data class KeyCopySession(
    val changes: List<Change> = emptyList(), val lastTap: String? = null,
) {
    data class Change(val page: String, val id: String, val previous: KeyAppearance)
    data class Result(val board: BoardAppearance, val session: KeyCopySession, val restored: Boolean)

    fun tap(board: BoardAppearance, source: String, target: String, content: Boolean,
        sourcePage: String, targetPage: String): Result {
        val old = changes.indexOfFirst { it.id == target }
        if (old >= 0 && lastTap == target) return restore(board, old)
        val next = board.copyKey(source, target, content, sourcePage, targetPage)
        val updated = when {
            next == board -> changes
            old < 0 -> changes + Change(targetPage, target, board.key(target))
            else -> changes.filterNot { it.id == target } + changes[old].copy(page = targetPage)
        }
        return Result(next, KeyCopySession(updated, target), false)
    }

    fun undo(board: BoardAppearance): Result? =
        if (changes.isEmpty()) null else restore(board, changes.lastIndex)

    private fun restore(board: BoardAppearance, index: Int): Result {
        val change = changes[index]
        val restored = board.update(change.id, change.previous)
        return Result(restored, KeyCopySession(changes.filterIndexed { i, _ -> i != index }), true)
    }
}
