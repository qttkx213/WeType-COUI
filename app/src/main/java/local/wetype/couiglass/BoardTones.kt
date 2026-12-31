package local.wetype.couiglass

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.utils.ColorUtils

/** Roles are resolved separately for the actual keyboard theme, even if the activity has
 * another theme. The IME and the editor both read Android's public wallpaper tones. */
internal data class BoardTones(
    val panel: Int, val letter: Int, val control: Int, val accent: Int,
    val ink: Int, val onAccent: Int, val container: Int, val onContainer: Int,
    private val overPicture: Boolean = false,
) {
    // A selected item must stand apart from its track even with a low-contrast OEM
    // system palette. Resolve both once, rather than calculating contrast per frame.
    val menuSelection = readable(container, accent, 3.0)
    val menuSelectionInk = readable(menuSelection, onAccent, 4.5)

    // Leave room for the blurred photo behind each role. Strong accents and the
    // menu track need a denser layer than ordinary letters to keep labels legible.
    val controlOpacity = if (overPicture) 81 else 91

    private fun KeyAppearance.paint(fill: Int, color: Int, alpha: Int) =
        copy(face = BoardTint(fill), ink = BoardTint(color), opacity = opacity ?: alpha,
            indicator = BoardTint.DEFAULT)

    // A translucent accent over the letter row is much closer to the surface color
    // than to the solid accent. Use its corresponding foreground for legibility.
    private fun KeyAppearance.accented(alpha: Int) =
        paint(accent, if ((opacity ?: alpha) < 60) this@BoardTones.ink else onAccent, alpha)

    fun key(id: String, source: KeyAppearance): KeyAppearance {
        // Imported artwork keeps its own pixels. The dynamic layer still colors the button.
        val result = when {
            id == "editor_done" || id == "enter" || id.endsWith("_enter") ->
                source.accented(if (overPicture) 88 else 98)
            id == "space" || id.endsWith("_space") || id == "logo" || id == "shift" ||
                id == "delete" || id.endsWith("_delete") || id == "switch" || id.endsWith("Switch") ->
                source.paint(container, onContainer, if (overPicture) 86 else 95)
            BoardPages.isLetter(id) || "_key_" in id ->
                source.paint(letter, ink, if (overPicture) 74 else 92)
            else -> source.paint(control, ink, controlOpacity)
        }
        return if (source.image != null || KeyContent.standaloneLogo(id, source))
            result.copy(ink = source.ink) else result
    }

    fun extra(part: Extra, source: KeyAppearance): KeyAppearance = when (part) {
        Extra.WORDS -> source.paint(container, ink, if (overPicture) 81 else 94)
        Extra.BUBBLE -> source.accented(if (overPicture) 88 else 93)
        Extra.MENU -> source.paint(container, onContainer, if (overPicture) 86 else 91)
    }

    companion object {
        private fun readable(background: Int, preferred: Int, required: Double): Int {
            val back = ColorUtils.calculateLuminance(background) + .05
            val front = ColorUtils.calculateLuminance(preferred) + .05
            if (maxOf(back, front) / minOf(back, front) >= required) return preferred
            return if (back / .05 > 1.05 / back) 0xff000000.toInt() else -1
        }

        /** Reuse the system role mapping for a user seed. HCT holds perceptual
         * lightness constant across different hues. Neutral seeds stay neutral. */
        fun fromSeed(rgb: Int, dark: Boolean): BoardTones {
            val seed = Hct.fromInt(rgb)
            val chroma = if (seed.chroma < 4) 0.0 else seed.chroma.coerceAtMost(52.0)
            val primary = TonalPalette.fromHueAndChroma(seed.hue, chroma)
            val surface = TonalPalette.fromHueAndChroma(seed.hue, minOf(10.0, chroma * .35))
            return BoardTones(
                panel = surface.tone(if (dark) 10 else 90),
                letter = surface.tone(if (dark) 20 else 99),
                control = surface.tone(if (dark) 30 else 95),
                accent = primary.tone(if (dark) 80 else 40),
                ink = surface.tone(if (dark) 95 else 10),
                onAccent = primary.tone(if (dark) 20 else 100),
                container = primary.tone(if (dark) 30 else 90),
                onContainer = primary.tone(if (dark) 90 else 10),
            )
        }

        // Material 3 dynamic color roles on Android 12+: primary 40/80, container 90/30,
        // neutral surface and on-surface 10/90. Only the selected color family is persisted.
        @JvmStatic fun resolve(res: Resources, dark: Boolean, family: Int): BoardTones {
            fun color(light: Int, night: Int) = res.getColor(if (dark) night else light, null)
            val primary = when (family) {
                1 -> intArrayOf(android.R.color.system_accent2_600, android.R.color.system_accent2_200,
                    android.R.color.system_accent2_100, android.R.color.system_accent2_700,
                    android.R.color.system_accent2_900, android.R.color.system_accent2_800)
                2 -> intArrayOf(android.R.color.system_accent3_600, android.R.color.system_accent3_200,
                    android.R.color.system_accent3_100, android.R.color.system_accent3_700,
                    android.R.color.system_accent3_900, android.R.color.system_accent3_800)
                else -> intArrayOf(android.R.color.system_accent1_600, android.R.color.system_accent1_200,
                    android.R.color.system_accent1_100, android.R.color.system_accent1_700,
                    android.R.color.system_accent1_900, android.R.color.system_accent1_800)
            }
            return BoardTones(
                panel = color(android.R.color.system_neutral2_100, android.R.color.system_neutral1_900),
                letter = color(android.R.color.system_neutral1_10, android.R.color.system_neutral1_800),
                control = color(android.R.color.system_neutral2_50, android.R.color.system_neutral2_700),
                accent = color(primary[0], primary[1]),
                ink = color(android.R.color.system_neutral1_900, android.R.color.system_neutral1_50),
                onAccent = color(android.R.color.system_neutral1_0, primary[5]),
                container = color(primary[2], primary[3]),
                onContainer = color(primary[4], primary[2]),
            )
        }
    }
}

/** Cache per IME instance. A configuration change or a newly shown keyboard re-reads
 * the palette, so a wallpaper change never overwrites a user's saved colors. */
internal class KeyboardColors {
    private var previous: BoardAppearance? = null
    private var resolved = BoardAppearance.DEFAULT
    private var configuration: android.content.res.Configuration? = null
    private var night = false

    fun invalidate() { previous = null }
    fun resolve(board: BoardAppearance, resources: Resources, dark: Boolean): BoardAppearance {
        if (board.dynamic == 0) return board
        if (previous !== board || night != dark || configuration != resources.configuration) {
            previous = board
            night = dark
            configuration = android.content.res.Configuration(resources.configuration)
            resolved = board.copy(tones = board.resolveTones(resources, dark))
        }
        return resolved
    }
}

private fun BoardAppearance.resolveTones(resources: Resources, dark: Boolean): BoardTones {
    val tones = colors.seed?.let { BoardTones.fromSeed(it, dark) } ?: BoardTones.resolve(resources, dark, dynamicStyle)
    return if (picture?.enabled == true) tones.copy(overPicture = true) else tones
}

@Composable
internal fun BoardAppearance.forPreview(dark: Boolean): BoardAppearance {
    // DynamicColorActivity resolves one snapshot for the selected theme. Its main
    // keyboard and three detail cards all consume that same immutable palette.
    if (dynamic == 0 || tones != null) return this
    val res = LocalContext.current.resources
    val tones = remember(res, LocalConfiguration.current, dark, dynamicStyle, colors.seed, picture?.enabled) {
        resolveTones(res, dark)
    }
    return remember(this, tones) { copy(tones = tones) }
}
