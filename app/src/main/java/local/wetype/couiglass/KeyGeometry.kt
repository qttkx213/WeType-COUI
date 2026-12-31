package local.wetype.couiglass

/** Each side is a percentage of half of the sized face. X/Y use the original
 * slot so an offset is stable while the face grows, shrinks or changes shape. */
internal data class KeyGeometry(
    val enabled: Boolean = false,
    val left: Int = 100, val right: Int = 100,
    val top: Int = 100, val bottom: Int = 100,
    val x: Int = 0, val y: Int = 0,
) {
    val movesInk get() = enabled && (x != 0 || y != 0 || left != right || top != bottom)
    val resizes get() = enabled && (left + right != 200 || top + bottom != 200)

    fun width(w: Float, size: Int) = w * size / 100f * if (enabled) (left + right) / 200f else 1f
    fun height(h: Float, size: Int) = h * size / 100f * if (enabled) (top + bottom) / 200f else 1f
    fun shiftX(w: Float, size: Int) = if (enabled) w * (x / 100f + (right - left) * size / 40000f) else 0f
    fun shiftY(h: Float, size: Int) = if (enabled) h * (y / 100f + (bottom - top) * size / 40000f) else 0f

    companion object {
        val DEFAULT = KeyGeometry()
        val EDGE = 60..120
        val OFFSET = -20..20
    }
}
