package local.wetype.couiglass

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.PopupWindow

/** Clip only HandWritePopupWindow's dim mask. Its ink canvas is a separate sibling. */
internal object HandwritingMask : View.OnAttachStateChangeListener {
    private val rounded = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = minOf(20f * view.resources.displayMetrics.density, view.width / 2f, view.height / 2f)
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }

    override fun onViewAttachedToWindow(v: View) = Unit

    override fun onViewDetachedFromWindow(v: View) {
        v.removeOnAttachStateChangeListener(this)
        if (v.outlineProvider === rounded) {
            v.clipToOutline = false
            v.outlineProvider = ViewOutlineProvider.BACKGROUND
        }
    }

    fun install(module: WeTypeModule, loader: ClassLoader) {
        val popup = Class.forName("com.tencent.wetype.plugin.hld.handwrite.e", false, loader)
        val mask = DrawHooks.method(popup, "j", View::class.java)
        val show = DrawHooks.method(popup, "o", Void.TYPE, View::class.java)
        module.intercept(show) { chain ->
            val result = chain.proceed()
            val window = chain.thisObject as? PopupWindow
            if (module.style() != null && window?.isShowing == true) {
                val view = mask.invoke(window) as? View
                if (view != null && view.outlineProvider === ViewOutlineProvider.BACKGROUND && !view.clipToOutline) {
                    view.outlineProvider = rounded
                    view.clipToOutline = true
                    view.addOnAttachStateChangeListener(HandwritingMask)
                }
            }
            result
        }
    }
}
