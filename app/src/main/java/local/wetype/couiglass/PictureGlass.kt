package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RenderNode
import android.view.View
import java.util.WeakHashMap

/** Two panel-space recordings of the shared photo layers. Popup sampling needs the
 * actual View background; keys use the extra frosted layer clipped to their own outlines.
 * Neither the rim nor the key's label is ever recorded into this source. */
internal class PictureGlass(
    private val picture: BoardPicture,
    private val host: View?,
    private val width: Int,
    private val height: Int,
    private val wash: Int,
    private val panelRadius: Float,
    private val keyRadius: Float,
) {
    private val image = PictureLayer()
    private var retired = false
    private val invalidate = host?.let { root -> Runnable {
        // Existing keyboard children may have recorded before async decoding completed.
        if (!retired && root.isAttachedToWindow) KeyboardStyle.invalidateTree(root)
    } }
    private val panel = RenderNode("WeType tinted photo")
    private val soft = RenderNode("WeType photo behind keys")
    private val origin = Matrix()
    private val transform = Matrix()
    private val inverse = Matrix()
    private val press = Matrix()
    // The popup and the expanded candidate list can both be rendered in one frame.
    // Their roots have different origins, so they must not share a mutable recording.
    private class Mapping {
        val node = RenderNode("WeType mapped photo")
        val last = Matrix()
    }
    private val mappings = WeakHashMap<View, Mapping>()
    private val positions = WeakHashMap<View, Matrix>()
    private var located = false
    private var lifting = false
    private var deferred = false

    fun matches(next: BoardPicture, root: View?, w: Int, h: Int, tint: Int, blur: Float, frost: Float) =
        root === host && width == w && height == h && wash == tint && panelRadius == blur &&
            keyRadius == frost && picture == next

    fun clear() {
        // Popup display lists and recycled children can outlive the selected image.
        // Release their old samples even if the user never opens another popup.
        retired = true
        soft.discardDisplayList()
        panel.discardDisplayList()
        for (mapping in mappings.values) mapping.node.discardDisplayList()
        for (view in positions.keys) if (view.isAttachedToWindow) view.invalidate()
    }

    fun at(view: View?) {
        if (host == null || view == null || keyRadius <= 0f) {
            located = false
            return
        }
        located = true
        // A self-drawn keyboard draws dozens of faces from one local coordinate space.
        origin.set(positions.getOrPut(view) { KeyboardLayers.localToRoot(view, host, Matrix()) })
    }

    fun sync() {
        if (host == null || positions.isEmpty()) return
        // RecyclerView can offset its children without rebuilding their display lists.
        // Re-record a face only when it has moved relative to the wallpaper.
        val entries = positions.entries.iterator()
        while (entries.hasNext()) {
            val (view, last) = entries.next()
            if (!view.isAttachedToWindow || !view.isShown || view.windowToken !== host.windowToken) {
                entries.remove()
                continue
            }
            KeyboardLayers.localToRoot(view, host, transform)
            if (last != transform) {
                last.set(transform)
                view.invalidate()
            }
        }
    }

    fun at(x: Float, y: Float, sx: Float, sy: Float) {
        located = keyRadius > 0f
        origin.setScale(sx, sy)
        origin.postTranslate(x, y)
    }

    private fun prepare(node: RenderNode): Boolean {
        if (node.hasDisplayList()) return true
        // During Compose preview drawing this state read also invalidates each local
        // graphics layer once, including layers that are not siblings of the panel.
        val pixels = image.pixels(picture, invalidate) ?: return false
        node.setPosition(0, 0, width, height)
        val canvas = node.beginRecording()
        try {
            pixels.draw(canvas, width, height, panelRadius, 255, if (node === soft) keyRadius else 0f)
            canvas.drawColor(wash)
        } finally {
            node.endRecording()
        }
        return true
    }

    /** KeyboardLayers records dispatchDraw() only. Add the actual local picture under
     * that recording inside the blur mask, including the floating grip offset. */
    fun source(target: View?): RenderNode? {
        if (!prepare(panel)) return null
        if (target == null || host == null || target === host) return panel
        KeyboardLayers.localToRoot(host, target, transform)
        val mapping = mappings.getOrPut(target) { Mapping() }
        val node = mapping.node
        if (node.setPosition(0, 0, target.width, target.height) || !node.hasDisplayList() ||
            mapping.last != transform) {
            mapping.last.set(transform)
            val canvas = node.beginRecording()
            try {
                canvas.concat(transform)
                canvas.drawRenderNode(panel)
            } finally {
                node.endRecording()
            }
        }
        return node
    }

    // A lifted key is drawn over the other keys. Defer only its wallpaper pass to
    // the bottom of the stack, using the final edge-clamped shape from KeyboardLayers.
    fun beginLift() {
        lifting = true
        deferred = false
    }

    fun finishLift(): Boolean {
        lifting = false
        return deferred
    }

    fun draw(canvas: Canvas, outline: Path, left: Float, top: Float, width: Float, height: Float,
        motion: IconButtonMotion.Press?, placement: Matrix?) {
        if (!located) return
        // A live view must be bound afresh for each face. Secondary overlays (pressed
        // indicator, popup) must not cover the material directly underneath them.
        if (host != null) located = false
        if (lifting) {
            deferred = true
            return
        }
        if (!canvas.isHardwareAccelerated || !prepare(soft)) return

        transform.set(origin)
        if (placement != null) transform.preConcat(placement)
        if (motion != null) {
            motion.transform(press, left + width / 2f, top + height / 2f)
            transform.preConcat(press)
        }
        transform.preTranslate(left, top)
        if (!transform.invert(inverse)) return
        val saved = canvas.save()
        try {
            canvas.clipPath(outline)
            canvas.concat(inverse)
            canvas.drawRenderNode(soft)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    companion object {
        // COUI scales a preview face around its *moved* center. The picture itself
        // never moves with the press or with a toolbar scrolling past the viewport.
        fun edge(start: Int, slot: Float, face: Float, zoom: Float, shift: Float): Float =
            start + (slot - face * zoom) / 2f + shift

        // Zero keeps the exposed picture sharp. Popups retain their own zero setting.
        @JvmStatic fun radius(percent: Int, density: Float): Float =
            7f * density * percent.coerceIn(0, 100) / 50f

        fun sampleDivisor(radius: Float) = when {
            radius >= 12f -> 4
            radius >= 5f -> 2
            else -> 1
        }
    }
}
