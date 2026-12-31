package local.wetype.couiglass

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.util.LruCache
import android.graphics.Bitmap
import kotlin.math.min

/** Keycaps are painted in both the app and the IME. No Context, resource ids or Compose in this file. */
internal object KeyContent {
    const val MAX_LABEL = 8
    const val MAX_ICON = 33

    // Persisted numbers are stable. Append new designs, never reorder existing ones.
    private val names = arrayOf(
        "原图标", "返回", "换行", "删除", "上档", "收起",
        "确认", "关闭", "加号", "减号", "更多",
        "键盘", "语音", "剪贴板", "表情", "搜索",
        "地球", "发送", "空格", "切换", "编辑",
        "星星", "爱心", "月亮", "太阳", "闪光",
        "闪电", "音乐", "时钟", "书签", "主页",
    )
    fun name(icon: Int) = names.getOrElse(icon) {
        BrandIcon.of(icon)?.title ?: if (icon >= 1000) "自定义" else names[0]
    }

    private val cards by lazy {
        buildSet {
            for (page in BoardPages.pageTitles.keys) for (slot in BoardPages.slots(page)) {
                if (slot.icon?.startsWith("card:") == true || slot.icon?.startsWith("action:") == true ||
                    slot.icon == "air") add(slot.id)
            }
        }
    }

    @JvmStatic fun mixed(id: String) = id == "bar_mic" || id in cards

    // The same glyph on an ordinary key keeps its original button material.
    @JvmStatic fun standaloneLogo(id: String, key: KeyAppearance) = id == "logo" &&
        (key.icon in 1..MAX_ICON || key.icon >= 1000 && !key.image.isNullOrEmpty())

    @JvmStatic fun logoOverflows(key: KeyAppearance): Boolean {
        if (!standaloneLogo("logo", key)) return false
        val scale = key.textSize / 100f
        val geometry = key.geometry
        return geometry.width(1f, key.size) * scale + 2f * kotlin.math.abs(geometry.shiftX(1f, key.size)) > 1f ||
            geometry.height(1f, key.size) * scale + 2f * kotlin.math.abs(geometry.shiftY(1f, key.size)) > 1f
    }

    internal fun fitScale(width: Float, height: Float, sourceWidth: Float, sourceHeight: Float): Float {
        if (width <= 0f || height <= 0f || sourceWidth <= 0f || sourceHeight <= 0f) return 0f
        val scale = min(width / sourceWidth, height / sourceHeight)
        return if (scale.isFinite()) scale else 0f
    }

    internal fun logoColor(key: KeyAppearance, dark: Boolean, drawableAlpha: Int = 255): Int {
        val ink = BrandIcon.of(key.icon)?.color(dark) ?: if (dark) 0xfff3f3f5.toInt() else 0xff171719.toInt()
        return CouiPalette.fade(key.inkColor(ink), drawableAlpha)
    }

    /** Caller supplies the already shifted center and resized face. The logo occupies
     * the face itself, with the user's independent icon scale, color and opacity. */
    @JvmStatic fun drawLogo(canvas: Canvas, key: KeyAppearance, cx: Float, cy: Float,
        width: Float, height: Float, dark: Boolean, drawableAlpha: Int = 255,
    ): Boolean {
        if (!standaloneLogo("logo", key) || width <= 0f || height <= 0f) return false
        val color = logoColor(key, dark, drawableAlpha)
        if (color ushr 24 == 0) return true
        val w = width * key.textSize / 100f
        val h = height * key.textSize / 100f
        val data = key.image
        if (data != null) return drawImage(canvas, key, data, cx, cy, w, h, color)
        val brand = BrandIcon.of(key.icon)
        if (brand != null) brand.drawLogo(canvas, Ink.fill, cx, cy, w, h, color)
        else drawIcon(canvas, key.icon, cx, cy, min(w, h), color)
        return true
    }

    @JvmStatic fun cleanLabel(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length > MAX_LABEL * 2) return null
        var i = 0
        var count = 0
        var visible = false
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            if (++count > MAX_LABEL || Character.isISOControl(cp) || cp in 0xd800..0xdfff ||
                cp == 0x2028 || cp == 0x2029 || cp in 0x202a..0x202e || cp in 0x2066..0x2069) return null
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) &&
                Character.getType(cp) != Character.FORMAT.toInt()) visible = true
            i += Character.charCount(cp)
        }
        return raw.trim().takeIf { visible }
    }

    @JvmStatic fun draw(canvas: Canvas, key: KeyAppearance, left: Float, top: Float, right: Float,
        bottom: Float, dark: Boolean,
    ): Boolean {
        val label = key.label?.takeIf { it.isNotEmpty() }
        if (label == null && key.icon !in 1..MAX_ICON && key.image == null) return false
        val w = right - left
        val h = bottom - top
        val side = min(w, h)
        if (side <= 0f || !side.isFinite()) return false
        val color = key.inkColor(if (dark) 0xfff3f3f5.toInt() else 0xff171719.toInt())
        if (color ushr 24 == 0) return true
        val factor = key.textSize / 100f
        val cx = (left + right) * .5f
        val cy = (top + bottom) * .5f
        if (label != null) {
            val font = Ink.font
            val bounds = Ink.bounds
            font.color = color
            font.textSize = side * (if (w > h * 1.2f) .47f else .65f) * factor
            font.getTextBounds(label, 0, label.length, bounds)
            val scale = minOf(1f, w * .92f / maxOf(1, bounds.width()), h * .88f / maxOf(1, bounds.height()))
            val saved = canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)
            canvas.drawText(label, -bounds.exactCenterX(), -bounds.exactCenterY(), font)
            canvas.restoreToCount(saved)
        } else {
            return drawKeyIcon(canvas, key, cx, cy, side * .68f * factor, color, dark)
        }
        return true
    }

    fun drawKeyIcon(canvas: Canvas, key: KeyAppearance, x: Float, y: Float, side: Float,
        color: Int, dark: Boolean, fallback: Int = 0,
    ): Boolean {
        val data = key.image
        if (data != null) return drawImage(canvas, key, data, x, y, side, side, color)
        val icon = key.icon.takeIf { it != 0 } ?: fallback
        val brand = BrandIcon.of(icon)
        drawIcon(canvas, icon, x, y, side, if (brand != null) key.inkColor(brand.color(dark)) else color)
        return icon in 1..MAX_ICON
    }

    private fun drawImage(canvas: Canvas, key: KeyAppearance, data: String, x: Float, y: Float,
        width: Float, height: Float, color: Int,
    ): Boolean {
        val image = Ink.images.get(data) ?: IconLibrary.decode(data)?.also { Ink.images.put(data, it) }
            ?: return false
        val scale = fitScale(width, height, image.width.toFloat(), image.height.toFloat())
        val dx = image.width * scale * .5f
        val dy = image.height * scale * .5f
        Ink.destination.set(x - dx, y - dy, x + dx, y + dy)
        val tint = key.ink.rgb?.takeIf { key.ink.enabled }
        if (tint != Ink.tint) {
            Ink.bitmap.colorFilter = tint?.let { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN) }
            Ink.tint = tint
        }
        Ink.bitmap.alpha = color ushr 24
        canvas.drawBitmap(image, null, Ink.destination, Ink.bitmap)
        return true
    }

    /** All callers draw on the UI thread. Allocate each 24-unit outline only on first use. */
    fun drawIcon(canvas: Canvas, icon: Int, x: Float, y: Float, side: Float, color: Int) {
        if (icon !in 1..MAX_ICON || side <= 0f) return
        BrandIcon.of(icon)?.let {
            it.draw(canvas, Ink.fill, x, y, side, color)
            return
        }
        val path = Ink.paths[icon] ?: design(icon).also { Ink.paths[icon] = it }
        val saved = canvas.save()
        canvas.translate(x - side / 2f, y - side / 2f)
        canvas.scale(side / 24f, side / 24f)
        Ink.stroke.color = color
        canvas.drawPath(path, Ink.stroke)
        canvas.restoreToCount(saved)
    }

    // Keep native objects out of preference parsing and local JVM tests.
    private object Ink {
        val paths = arrayOfNulls<Path>(MAX_ICON + 1)
        val bounds = Rect()
        val images = LruCache<String, Bitmap>(32)
        val bitmap = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val destination = RectF()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        var tint: Int? = null
        val font = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
    }

    private fun design(icon: Int) = Path().apply {
        fun line(vararg points: Int) {
            moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
        }
        fun ring(x: Float, y: Float, radius: Float) = addCircle(x, y, radius, Path.Direction.CW)
        fun box(l: Float, t: Float, r: Float, b: Float, radius: Float) =
            addRoundRect(l, t, r, b, radius, radius, Path.Direction.CW)
        when (icon) {
            1 -> { line(10, 5, 3, 12, 10, 19); line(3, 12, 21, 12) }
            2 -> { line(21, 5, 21, 14, 3, 14); line(8, 9, 3, 14, 8, 19) }
            3 -> {
                line(8, 5, 21, 5, 21, 19, 8, 19, 2, 12); close()
                line(11, 9, 17, 15); line(11, 15, 17, 9)
            }
            4 -> { line(12, 3, 22, 13, 16, 13, 16, 21, 8, 21, 8, 13, 2, 13); close() }
            5 -> line(4, 8, 12, 16, 20, 8)
            6 -> line(3, 12, 9, 18, 21, 6)
            7 -> { line(5, 5, 19, 19); line(5, 19, 19, 5) }
            8 -> { line(3, 12, 21, 12); line(12, 3, 12, 21) }
            9 -> line(3, 12, 21, 12)
            10 -> for (x in 4..20 step 8) ring(x.toFloat(), 12f, .8f)
            11 -> {
                box(2f, 5f, 22f, 19f, 3f)
                for (y in 9..12 step 3) for (x in 6..18 step 4) line(x, y, x + 1, y)
                line(8, 15, 16, 15)
            }
            12 -> {
                box(8.5f, 2f, 15.5f, 15f, 3.5f)
                addArc(5f, 5f, 19f, 19f, 0f, 180f)
                line(12, 19, 12, 22)
            }
            13 -> {
                line(8, 5, 5, 5, 5, 21, 19, 21, 19, 5, 16, 5)
                box(8f, 2f, 16f, 7f, 2f)
                line(9, 11, 15, 11); line(9, 15, 13, 15)
            }
            14 -> {
                ring(12f, 12f, 9.5f)
                line(9, 9, 9, 10); line(15, 9, 15, 10)
                moveTo(8f, 14f); quadTo(12f, 19f, 16f, 14f)
            }
            15 -> { ring(10f, 10f, 7f); line(15, 15, 21, 21) }
            16 -> {
                ring(12f, 12f, 9.5f); addOval(8f, 2.5f, 16f, 21.5f, Path.Direction.CW)
                line(3, 12, 21, 12)
            }
            17 -> { line(2, 10, 22, 2, 14, 22, 10, 14); close(); line(10, 14, 22, 2) }
            18 -> line(3, 9, 3, 16, 21, 16, 21, 9)
            19 -> {
                line(3, 8, 21, 8, 16, 3); line(21, 16, 3, 16, 8, 21)
            }
            20 -> {
                line(3, 21, 4, 16, 17, 3, 21, 7, 8, 20); close(); line(14, 6, 18, 10)
            }
            21 -> {
                moveTo(12f, 2f); lineTo(15.1f, 8.3f); lineTo(22f, 9.3f); lineTo(17f, 14.2f)
                lineTo(18.2f, 21f); lineTo(12f, 17.8f); lineTo(5.8f, 21f); lineTo(7f, 14.2f)
                lineTo(2f, 9.3f); lineTo(8.9f, 8.3f); close()
            }
            22 -> {
                moveTo(12f, 20.5f); cubicTo(7f, 17f, 2f, 13.5f, 2f, 8.8f)
                cubicTo(2f, 3.4f, 8.6f, 1.8f, 12f, 6.5f)
                cubicTo(15.4f, 1.8f, 22f, 3.4f, 22f, 8.8f)
                cubicTo(22f, 13.5f, 17f, 17f, 12f, 20.5f); close()
            }
            23 -> {
                moveTo(10f, 2.5f); cubicTo(6f, 12f, 13f, 18f, 21.5f, 14f)
                cubicTo(18f, 27f, -1f, 21f, 3.5f, 8.5f); quadTo(5f, 4f, 10f, 2.5f); close()
            }
            24 -> {
                ring(12f, 12f, 4.5f)
                line(12, 2, 12, 4); line(12, 20, 12, 22); line(2, 12, 4, 12); line(20, 12, 22, 12)
                line(5, 5, 6, 6); line(18, 18, 19, 19); line(5, 19, 6, 18); line(18, 6, 19, 5)
            }
            25 -> {
                moveTo(10f, 4f); quadTo(11f, 12f, 18f, 13f); quadTo(11f, 14f, 10f, 22f)
                quadTo(9f, 14f, 2f, 13f); quadTo(9f, 12f, 10f, 4f); close()
                line(18, 2, 18, 8); line(15, 5, 21, 5)
            }
            26 -> { line(14, 2, 4, 14, 11, 14, 10, 22, 20, 10, 13, 10); close() }
            27 -> {
                ring(6f, 18f, 3f); ring(17f, 16f, 3f)
                line(9, 18, 9, 6, 20, 3, 20, 16)
            }
            28 -> { ring(12f, 12f, 9.5f); line(12, 6, 12, 12, 16, 14) }
            29 -> { line(5, 21, 5, 3, 19, 3, 19, 21, 12, 16); close() }
            30 -> { line(2, 11, 12, 3, 22, 11, 20, 11, 20, 21, 15, 21, 15, 14, 9, 14, 9, 21, 4, 21, 4, 11); close() }
        }
    }
}
