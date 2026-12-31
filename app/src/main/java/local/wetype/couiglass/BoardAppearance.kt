package local.wetype.couiglass

import kotlin.concurrent.Volatile

/** Unset channels track the keyboard theme, even after a different property has been edited. */
internal data class BoardTint(val enabled: Boolean, val rgb: Int? = null) {
    constructor(rgb: Int? = null) : this(rgb != null, rgb)

    fun apply(host: Int): Int = if (enabled && rgb != null) {
        (host and 0xff000000.toInt()) or (rgb and 0xffffff)
    } else host

    companion object {
        val DEFAULT = BoardTint()
    }
}

private fun withOpacity(host: Int, opacity: Int?): Int =
    if (opacity == null) host else ((opacity * 255 + 50) / 100 shl 24) or (host and 0xffffff)

internal data class KeyAppearance(
    val face: BoardTint = BoardTint.DEFAULT,
    val opacity: Int? = null,
    val size: Int = 100,
    val ink: BoardTint = BoardTint.DEFAULT,
    val textAlpha: Int = 100,
    val textSize: Int = 100,
    val letterCase: Int = -1,
    val radius: Int? = null,
    val highlight: Int = 100,
    val label: String? = null,
    val icon: Int = 0,
    // Shared thumbnail resolved once on read/update. Only the integer reference is stored per key.
    val image: String? = null,
    val geometry: KeyGeometry = KeyGeometry.DEFAULT,
    val popupBlur: Int = 50,
    val indicator: BoardTint = BoardTint.DEFAULT,
) {
    fun faceColor(dark: Boolean) = faceColorFrom(CouiPalette.topBarFill(dark, 255))
    fun faceColorFrom(default: Int) = withOpacity(face.apply(default), opacity)
    fun inkColor(host: Int) = CouiPalette.fade(ink.apply(host), (textAlpha * 255 + 50) / 100)
    fun caseOr(global: Int) = if (letterCase < 0) global else letterCase
    val customContent get() = label != null || icon != 0
    fun forChild(text: Boolean): KeyAppearance = when {
        text && icon != 0 -> copy(icon = 0, image = null)
        !text && label != null -> copy(label = null)
        else -> this
    }
    val changesInk get() = customContent || textSize != 100 || textAlpha != 100 ||
        (ink.enabled && ink.rgb != null) || geometry.movesInk
    // A dormant setting or a simple translation must preserve the handwriting tray's
    // segmented track. Only changes to the face require the generic key material.
    val useSegmentTrack get() = size == 100 && !geometry.resizes && radius == null && opacity == null &&
        highlight == 100 && !(face.enabled && face.rgb != null)

    // Unchanged keys are shared across slider drafts and copied keys. Cache just the last
    // derived radius, outside the persisted fields, and always check it against this board.
    @Volatile private var resolved: KeyAppearance? = null
    fun withInheritedRadius(percent: Int?): KeyAppearance {
        if (percent == null || radius != null) return this
        val cached = resolved
        if (cached != null && cached.radius == percent) return cached
        return copy(radius = percent).also { resolved = it }
    }

    companion object {
        @JvmField val DEFAULT = KeyAppearance()
    }
}

/** Retain the user's parameters when an optional effect is switched off. */
internal enum class Extra(val id: String, val noun: String) {
    WORDS("word_style", "候选词"),
    BUBBLE("bubble_style", "点按气泡"),
    MENU("menu_style", "长按菜单");

    val title = "自定义$noun"
}

internal data class ExtraStyle(val enabled: Boolean = false, val key: KeyAppearance = KeyAppearance.DEFAULT) {
    val active get() = if (enabled) key else null
    companion object { val DEFAULT = ExtraStyle() }
}

/** One immutable snapshot per preference change. No lookups across processes while drawing. */
internal data class BoardAppearance(
    val panel: BoardTint = BoardTint.DEFAULT,
    val opacity: Int? = null,
    val blur: Int = 50,
    val keys: Map<String, KeyAppearance> = emptyMap(),
    val highLight: Int = 100,
    val globalRadius: Int = 1,
    val customRadius: Int = DEFAULT_PERCENT,
    val theme: Int = 0,
    val topCorner: Int = DEFAULT_TOP,
    val floatingCorner: Int? = null,
    val extras: Map<Extra, ExtraStyle> = emptyMap(),
    val icons: Map<Int, String> = emptyMap(),
    val lightPanelRgb: Int? = null,
    val darkPanelRgb: Int? = null,
    val picture: BoardPicture? = null,
    val dynamic: Int = 0,
    val dynamicStyle: Int = 0,
    val colors: ColorChoices = ColorChoices.DEFAULT,
    val keyBlur: Int = 50,
    // A rendering snapshot only. Backups store the user's choices, never device-specific colors.
    val tones: BoardTones? = null,
) {
    fun drawingExtra(part: Extra): KeyAppearance? {
        val active = extras[part]?.active
        return tones?.extra(part, active ?: KeyAppearance.DEFAULT) ?: active
    }
    val candidates = drawingExtra(Extra.WORDS)
    val bubble = drawingExtra(Extra.BUBBLE)
    val longPress = drawingExtra(Extra.MENU)
    fun extra(part: Extra) = extras[part] ?: ExtraStyle.DEFAULT
    fun update(part: Extra, style: ExtraStyle): BoardAppearance {
        if (extra(part) == style) return this
        return copy(extras = if (style == ExtraStyle.DEFAULT) extras - part else extras + (part to style))
    }
    fun dark(follow: Boolean) = if (theme == 0) follow else theme == 2

    // 0..100% spans 0..40 dp. Leave WeType's live popup radius alone until explicitly edited.
    fun topCornerPx(density: Float, limit: Float) = minOf(limit, topCorner * .4f * density)
    fun floatingCornerPx(density: Float, fallback: Float, limit: Float) =
        minOf(limit, floatingCorner?.let { it * .4f * density } ?: fallback)

    // Older snapshots have a single RGB. Each side inherits it until explicitly edited.
    fun panelTint(dark: Boolean) = BoardTint(panel.enabled, (if (dark) darkPanelRgb else lightPanelRgb) ?: panel.rgb)
    fun panelColor(dark: Boolean, blurred: Boolean = true): Int {
        val base = CouiPalette.panel(dark, blurred)
        val rgb = tones?.let { BoardTint(it.panel) } ?: panelTint(dark)
        return withOpacity(rgb.apply(base), opacity)
    }

    fun key(id: String) = keys[id] ?: KeyAppearance.DEFAULT
    fun update(id: String, key: KeyAppearance): BoardAppearance {
        val image = icons[key.icon]
        val resolved = when {
            // Recycled content and native segment tracks have fixed layout bounds.
            PanelParts.fixedContent(id) && (key.geometry != KeyGeometry.DEFAULT || key.customContent || key.image != null) ->
                key.copy(geometry = KeyGeometry.DEFAULT, icon = 0, label = null, image = null)
            image == null && key.icon !in 0..KeyContent.MAX_ICON -> key.copy(icon = 0, image = null)
            image !== key.image -> key.copy(image = image)
            else -> key
        }
        if (resolved == KeyAppearance.DEFAULT) return if (id in keys) copy(keys = keys - id) else this
        if (keys[id] == resolved) return this
        return copy(keys = keys + (id to resolved))
    }

    // Copy the saved attributes, including disabled tints and a nullable (inherited) radius.
    // An unset attribute clears any explicit value on the destination.
    fun copyKey(from: String, to: String, includeContent: Boolean = false,
        fromPage: String? = null, toPage: String? = null): BoardAppearance {
        if (from == to || from !in ids || to !in ids) return this
        val source = if (PanelParts.segment(to)) key(from).copy(size = 100) else key(from)
        val target = key(to)
        val copy = includeContent && BoardPages.canReplace(to)
        val visible = if (copy && BoardPages.switchesContent(from)) source.forChild(BoardPages.isText(from, fromPage)) else source
        val text = if (copy && (BoardPages.isText(to, toPage) || KeyContent.mixed(to))) visible.label ?: target.label else target.label
        val icon = if (copy && !BoardPages.isText(to, toPage) && visible.icon != 0) visible.icon else target.icon
        val mode = if (isLetter(to)) source.letterCase else -1
        if (source.letterCase == mode && text == source.label && icon == source.icon)
            return update(to, source)
        return update(to, source.copy(letterCase = mode, label = text, icon = icon))
    }

    private val inherited = KeyAppearance.DEFAULT.withInheritedRadius(when (globalRadius) {
        0 -> 0
        2 -> 72
        3 -> 86
        4 -> 100
        CUSTOM -> customRadius
        else -> null  // Original cap of 10 dp or 28% of the shorter side.
    })
    private val tinted = if (tones != null) HashMap<String, KeyAppearance>() else null
    fun drawingKey(id: String): KeyAppearance {
        val plain = if (PanelParts.segment(id)) key(id)
            else keys[id]?.withInheritedRadius(inherited.radius) ?: inherited
        return if (tones == null || tinted == null) plain else tinted.getOrPut(id) { tones.key(id, plain) }
    }
    val gridKey by lazy(LazyThreadSafetyMode.NONE) { resolveGridKey() }
    val changesKeys get() = tones != null || globalRadius != 1 || keys.isNotEmpty()
    val changesContent by lazy(LazyThreadSafetyMode.NONE) { keys.values.any { it.customContent } }
    val panelInk by lazy { PanelParts.inkTargets(this) }
    val movesInk by lazy(LazyThreadSafetyMode.NONE) { keys.values.any { it.geometry.movesInk } }
    // The IME needs this flag on every draw. The editor never needs it during a drag.
    @Volatile private var inkChanged: Boolean? = null
    val changesInk get() = tones != null || (inkChanged ?: keys.values.any { it.changesInk }.also { inkChanged = it })

    fun values(): Map<String, Any> = buildMap {
        changesSince(DEFAULT) { name, value -> if (value != null) put(name, value) }
    }

    /** Emit only changed fields. Null removes a stored override, including on a complete reset. */
    fun changesSince(previous: BoardAppearance, emit: (String, Any?) -> Unit) {
        if (previous === this) return
        BoardPicture.changes(previous.picture, picture, emit)
        ColorChoices.changes(previous.colors, colors, emit)
        fun field(name: String, before: Int?, after: Int?, default: Int? = null) {
            if (before != after) emit(name, if (after == default) null else after)
        }
        fun tint(prefix: String, before: BoardTint, after: BoardTint) {
            if (before == after) return
            // With no flag, an existing RGB is active (beta9), and an unset RGB is off.
            // Reconcile on either transition, including a copy over a legacy disabled flag.
            if (before.enabled != after.enabled || (before.rgb == null) != (after.rgb == null)) {
                val flag = when {
                    after.enabled == (after.rgb != null) -> null
                    after.enabled -> 1
                    else -> 0
                }
                emit("${prefix}enabled", flag)
            }
            field("${prefix}rgb", before.rgb?.or(0xff000000.toInt()), after.rgb?.or(0xff000000.toInt()))
        }
        tint(PREFIX, previous.panel, panel)
        field(LIGHT_RGB, previous.lightPanelRgb, lightPanelRgb)
        field(DARK_RGB, previous.darkPanelRgb, darkPanelRgb)
        field(DYNAMIC, previous.dynamic, dynamic, 0)
        field(DYNAMIC_STYLE, previous.dynamicStyle, dynamicStyle, 0)
        field(THEME, previous.theme, theme, DEFAULT.theme)
        field(TOP_CORNER, previous.topCorner, topCorner, DEFAULT_TOP)
        field(FLOAT_CORNER, previous.floatingCorner, floatingCorner)
        field("${PREFIX}opacity", previous.opacity, opacity)
        field("${PREFIX}blur", previous.blur, blur, DEFAULT.blur)
        field(KEY_BLUR, previous.keyBlur, keyBlur, DEFAULT.keyBlur)
        field("${PREFIX}highlight", previous.highLight, highLight, DEFAULT.highLight)
        field(GLOBAL_RADIUS, previous.globalRadius, globalRadius, DEFAULT.globalRadius)
        field(RADIUS_PERCENT, previous.customRadius, customRadius, DEFAULT_PERCENT)
        if (icons !== previous.icons) {
            for ((id, data) in icons) if (data != previous.icons[id]) emit(IconLibrary.PREFIX + id, data)
            for (id in previous.icons.keys) if (id !in icons) emit(IconLibrary.PREFIX + id, null)
        }
        fun edit(id: String, before: KeyAppearance, after: KeyAppearance) {
            if (before == after) return
            val prefix = "${PREFIX}$id."
            tint(prefix, before.face, after.face)
            tint("${prefix}ink.", before.ink, after.ink)
            tint("${prefix}indicator.", before.indicator, after.indicator)
            field("${prefix}opacity", before.opacity, after.opacity)
            field("${prefix}size", before.size, after.size, KeyAppearance.DEFAULT.size)
            if (before.geometry != after.geometry) {
                val old = before.geometry
                val next = after.geometry
                val base = "${prefix}geometry."
                if (old.enabled != next.enabled) emit("${base}enabled", if (next.enabled) 1 else null)
                field("${base}left", old.left, next.left, 100)
                field("${base}right", old.right, next.right, 100)
                field("${base}top", old.top, next.top, 100)
                field("${base}bottom", old.bottom, next.bottom, 100)
                field("${base}x", old.x, next.x, 0)
                field("${base}y", old.y, next.y, 0)
            }
            field("${prefix}radius", before.radius, after.radius)
            field("${prefix}highlight", before.highlight, after.highlight, KeyAppearance.DEFAULT.highlight)
            if (id == Extra.BUBBLE.id || id == Extra.MENU.id)
                field("${prefix}blur", before.popupBlur, after.popupBlur, KeyAppearance.DEFAULT.popupBlur)
            field("${prefix}ink.opacity", before.textAlpha, after.textAlpha, KeyAppearance.DEFAULT.textAlpha)
            field("${prefix}ink.size", before.textSize, after.textSize, KeyAppearance.DEFAULT.textSize)
            field("${prefix}case", before.letterCase.takeIf { it >= 0 }, after.letterCase.takeIf { it >= 0 })
            field("${prefix}icon", before.icon, after.icon, 0)
            if (after.label != before.label) emit("${prefix}label", after.label)
        }
        if (previous.extras !== extras) for (part in Extra.entries) {
            val before = previous.extra(part)
            val after = extra(part)
            if (before.enabled != after.enabled)
                emit("$PREFIX${part.id}.active", if (after.enabled) 1 else null)
            edit(part.id, before.key, after.key)
        }
        if (previous.keys === keys) return
        for ((id, next) in keys) edit(id, previous.key(id), next)
        for ((id, old) in previous.keys) if (id !in keys) edit(id, old, KeyAppearance.DEFAULT)
    }

    companion object {
        const val PREFIX = "appearance."
        const val THEME = "${PREFIX}theme"
        const val LIGHT_RGB = "${PREFIX}light_rgb"
        const val DARK_RGB = "${PREFIX}dark_rgb"
        const val DYNAMIC = "${PREFIX}dynamic"
        const val DYNAMIC_STYLE = "${PREFIX}dynamic_style"
        const val TOP_CORNER = "${PREFIX}top_corner"
        const val FLOAT_CORNER = "${PREFIX}float_corner"
        const val DEFAULT_TOP = 50
        const val DEFAULT_FLOAT = 40
        const val GLOBAL_RADIUS = "${PREFIX}radius"
        const val KEY_BLUR = "${PREFIX}key_blur"
        const val RADIUS_PERCENT = "${PREFIX}radius_percent"
        const val CUSTOM = 5
        const val DEFAULT_PERCENT = 56
        @JvmField val DEFAULT = BoardAppearance()
        val ids get() = BoardPages.ids
        fun isLetter(id: String) = BoardPages.isLetter(id)
        @JvmStatic fun supports(name: String) = BoardPages.supports(name)
        @JvmStatic fun keyId(name: String, raw: String?) = raw?.let { BoardPages.keyId(name, it) }

        @JvmStatic fun read(values: Map<String, *>): BoardAppearance {
            if (values.keys.none { it.startsWith(PREFIX) }) return DEFAULT
            fun number(name: String, range: IntRange) = (values[name] as? Int)?.coerceIn(range)
            fun tint(prefix: String): BoardTint {
                val rgb = (values["${prefix}rgb"] as? Int)?.or(0xff000000.toInt())
                val enabled = when (values["${prefix}enabled"]) {
                    0 -> false
                    1 -> true
                    else -> rgb != null
                }
                return if (!enabled && rgb == null) BoardTint.DEFAULT else BoardTint(enabled, rgb)
            }
            // A snapshot normally changes only a handful of keys, independent of layout count.
            val present = buildSet {
                for (name in values.keys) {
                    if (!name.startsWith(PREFIX)) continue
                    val end = name.indexOf('.', PREFIX.length)
                    if (end < 0) continue
                    val id = name.substring(PREFIX.length, end)
                    if (id in ids) add(id)
                }
            }
            val icons = IconLibrary.read(values)
            fun readStyle(id: String, editable: Boolean): KeyAppearance {
                val prefix = "${PREFIX}$id."
                val canReplace = editable && BoardPages.canReplace(id)
                val both = canReplace && (BoardPages.switchesContent(id) || KeyContent.mixed(id))
                val icon = if (canReplace && (both || !BoardPages.isText(id))) {
                    (values["${prefix}icon"] as? Int)?.takeIf { it in 1..KeyContent.MAX_ICON || it in icons } ?: 0
                } else 0
                return KeyAppearance(
                        face = tint(prefix),
                        opacity = number("${prefix}opacity", 0..100),
                        size = number("${prefix}size", 70..110) ?: KeyAppearance.DEFAULT.size,
                        geometry = if (!editable || PanelParts.fixedContent(id)) KeyGeometry.DEFAULT else KeyGeometry(
                            enabled = values["${prefix}geometry.enabled"] == 1,
                            left = number("${prefix}geometry.left", KeyGeometry.EDGE) ?: 100,
                            right = number("${prefix}geometry.right", KeyGeometry.EDGE) ?: 100,
                            top = number("${prefix}geometry.top", KeyGeometry.EDGE) ?: 100,
                            bottom = number("${prefix}geometry.bottom", KeyGeometry.EDGE) ?: 100,
                            x = number("${prefix}geometry.x", KeyGeometry.OFFSET) ?: 0,
                            y = number("${prefix}geometry.y", KeyGeometry.OFFSET) ?: 0,
                        ),
                        ink = tint("${prefix}ink."),
                        indicator = tint("${prefix}indicator."),
                        textAlpha = number("${prefix}ink.opacity", 0..100) ?: KeyAppearance.DEFAULT.textAlpha,
                        textSize = number("${prefix}ink.size", 50..150) ?: KeyAppearance.DEFAULT.textSize,
                        letterCase = if (editable && isLetter(id)) number("${prefix}case", -1..2) ?: -1 else -1,
                        radius = number("${prefix}radius", 0..100),
                        highlight = number("${prefix}highlight", 0..200) ?: KeyAppearance.DEFAULT.highlight,
                        popupBlur = if (id == Extra.BUBBLE.id || id == Extra.MENU.id)
                            number("${prefix}blur", 0..100) ?: 50 else 50,
                        label = if (canReplace && (both || BoardPages.isText(id)))
                            KeyContent.cleanLabel(values["${prefix}label"] as? String) else null,
                        icon = icon, image = icons[icon],
                )
            }
            val extras = buildMap {
                for (part in Extra.entries) {
                    val active = values["$PREFIX${part.id}.active"] == 1
                    val key = readStyle(part.id, false)
                    if (active || key != KeyAppearance.DEFAULT) put(part, ExtraStyle(active, key))
                }
            }
            var hasInk = false
            val keys = buildMap {
                for (id in present) {
                    val appearance = readStyle(id, true)
                    if (appearance.changesInk) hasInk = true
                    if (appearance != KeyAppearance.DEFAULT) put(id, appearance)
                }
            }
            return BoardAppearance(
                panel = tint(PREFIX), opacity = number("${PREFIX}opacity", 0..100),
                blur = number("${PREFIX}blur", 0..100) ?: DEFAULT.blur, keys = keys,
                keyBlur = number(KEY_BLUR, 0..100) ?: DEFAULT.keyBlur,
                highLight = number("${PREFIX}highlight", 0..200) ?: DEFAULT.highLight,
                globalRadius = number(GLOBAL_RADIUS, 0..CUSTOM) ?: DEFAULT.globalRadius,
                customRadius = number(RADIUS_PERCENT, 0..100) ?: DEFAULT_PERCENT,
                theme = (values[THEME] as? Int)?.takeIf { it in 1..2 } ?: 0,
                topCorner = number(TOP_CORNER, 0..100) ?: DEFAULT_TOP,
                floatingCorner = number(FLOAT_CORNER, 0..100),
                extras = extras, icons = icons,
                lightPanelRgb = (values[LIGHT_RGB] as? Int)?.or(0xff000000.toInt()),
                darkPanelRgb = (values[DARK_RGB] as? Int)?.or(0xff000000.toInt()),
                picture = BoardPicture.read(values),
                dynamic = if (values[DYNAMIC] == 1) 1 else 0,
                dynamicStyle = number(DYNAMIC_STYLE, 0..2) ?: 0,
                colors = ColorChoices.read(values),
            ).also { board ->
                // Prepare the IME snapshot before the first frame. Preview drafts only need
                // the keys on their current page and reuse unchanged objects from this read.
                board.inkChanged = hasInk
                val radius = board.inherited.radius
                if (radius != null) for (key in keys.values) key.withInheritedRadius(radius)
            }
        }
    }
}
