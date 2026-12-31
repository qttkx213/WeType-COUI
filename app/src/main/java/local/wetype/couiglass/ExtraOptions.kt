package local.wetype.couiglass

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.*
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme

@Composable
internal fun StyleSwitch(title: String, checked: Boolean, summary: String? = null, onChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Item(Modifier.couiButtonFeedback(CouiTheme.isDark, source, list = true)
        .toggleable(checked, interactionSource = source, indication = null, role = Role.Switch, onValueChange = onChange),
        summary = summary?.let { { Text(text = it, kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant) } },
        trailing = {
            Switch(checked = checked, interactionSource = source, onCheckedChange = null, onDragCheckedChange = onChange)
        }) { Text(text = title, kind = CouiTextKind.ItemTitle) }
}

/** Independent lazy items keep distant palettes, previews and slider groups out of the draw pass. */
internal fun LazyListScope.extraOptions(editor: AppearanceEditor, preview: PreviewScene, expanded: List<Extra>) {
    for (part in Extra.entries) {
        val id = part.id
        item(id, "switch") {
            Group {
                StyleSwitch(part.title, editor.draft.extra(part).enabled) {
                    val board = editor.draft
                    editor.commit(board.update(part, board.extra(part).copy(enabled = it)))
                }
            }
        }
        if (part !in expanded) continue
        val controls = ExtraControls(editor, part)
        item("$id.sample", "sample") {
            val board = editor.draft
            StyleSample(part, board, board.dark(CouiTheme.isDark), preview)
        }
        if (part != Extra.WORDS) item("$id.surface", "surface") { controls.Surface() }
        item("$id.text", "text") { controls.TextOptions() }
        if (part != Extra.WORDS) item("$id.fill", "color") { controls.ColorOptions(false) }
        if (part == Extra.MENU) item("$id.indicator", "color") { controls.Indicator() }
        item("$id.ink", "color") { controls.ColorOptions(true) }
        if (part == Extra.WORDS) {
            item("$id.surface", "surface") { controls.Surface() }
            item("$id.fill", "color") { controls.ColorOptions(false) }
        }
        item("$id.reset", "reset") { controls.Reset() }
    }
}

private class ExtraControls(private val editor: AppearanceEditor, private val part: Extra) {
    private val title = when (part) {
        Extra.WORDS -> "候选词"
        Extra.BUBBLE -> "气泡"
        Extra.MENU -> "菜单"
    }
    private val surface = if (part == Extra.WORDS) "首选框" else title
    private val key get() = editor.draft.extra(part).key

    private fun fill(dark: Boolean) =
        if (part == Extra.WORDS) CouiGlass.chip(dark) else KeyAppearance.DEFAULT.faceColor(dark)

    private fun change(next: KeyAppearance) {
        val board = editor.draft
        editor.draft = board.update(part, board.extra(part).copy(key = next))
    }

    private fun commit(next: KeyAppearance) {
        change(next)
        editor.finish()
    }

    @Composable
    fun Indicator() = IndicatorColor(key, editor.draft.dark(CouiTheme.isDark), ::change, editor::finish)

    @Composable
    fun Surface() {
        val dark = editor.draft.dark(CouiTheme.isDark)
        Group(title = if (part == Extra.WORDS) "首个候选词选中框" else null) {
            PercentControl("${surface}大小", key.size, 70..110, { change(key.copy(size = it)) }, editor::finish) {
                commit(key.copy(size = 100))
            }
            Divider()
            PercentControl(if (key.radius == null) "${surface}圆角（自动）" else "${surface}圆角",
                key.radius ?: if (part == Extra.MENU) 97 else 100, 0..100,
                { change(key.copy(radius = it)) }, editor::finish) { commit(key.copy(radius = null)) }
            Divider()
            PercentControl("${surface}不透明度", opacity(key.faceColorFrom(fill(dark))), 0..100,
                { change(key.copy(opacity = it)) }, editor::finish) { commit(key.copy(opacity = null)) }
            if (part != Extra.WORDS) {
                Divider()
                PercentControl("${surface}模糊度", key.popupBlur, 0..100,
                    { change(key.copy(popupBlur = it)) }, editor::finish) {
                    commit(key.copy(popupBlur = KeyAppearance.DEFAULT.popupBlur))
                }
            }
            Divider()
            PercentControl("${surface}高光强度", key.highlight, 0..200,
                { change(key.copy(highlight = it)) }, editor::finish) { commit(key.copy(highlight = 100)) }
        }
    }

    @Composable
    fun TextOptions() {
        Group {
            PercentControl("${title}文字大小", key.textSize, 50..150,
                { change(key.copy(textSize = it)) }, editor::finish) { commit(key.copy(textSize = 100)) }
            Divider()
            PercentControl("${title}文字不透明度", key.textAlpha, 0..100,
                { change(key.copy(textAlpha = it)) }, editor::finish) { commit(key.copy(textAlpha = 100)) }
        }
    }

    @Composable
    fun ColorOptions(text: Boolean) {
        val dark = editor.draft.dark(CouiTheme.isDark)
        val base = if (text) popupInk(dark) else fill(dark)
        val tint = if (text) key.ink else key.face
        val name = if (text) "${title}文字" else surface
        fun withTint(value: BoardTint) = if (text) key.copy(ink = value) else key.copy(face = value)
        ColorControl("自定义${name}颜色", tint.enabled, tint.apply(base),
            { commit(withTint(tint.copy(enabled = it))) },
            { change(withTint(tint.copy(rgb = it))) }, editor::finish, base)
    }

    @Composable
    fun Reset() {
        if (key == KeyAppearance.DEFAULT) return
        Box(Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin),
            contentAlignment = Alignment.CenterEnd) {
            EditorAction("还原${part.noun}") { commit(KeyAppearance.DEFAULT) }
        }
    }
}
