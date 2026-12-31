package local.wetype.couiglass

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.InputDialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme

@Composable
internal fun KeyContentPicker(id: String, isText: Boolean, editor: AppearanceEditor) {
    if (!BoardPages.canReplace(id)) return
    val value = editor.draft.key(id)
    val mixed = KeyContent.mixed(id)
    var textInput by remember(id) { mutableStateOf<TextFieldState?>(null) }
    val picking = rememberSaveable(id) { mutableStateOf(false) }
    var icon by rememberSaveable(id) { mutableIntStateOf(value.icon) }
    var icons by rememberSaveable(id) { mutableStateOf(editor.draft.icons) }
    Group(footer = "仅更改显示内容，按键功能保持不变") {
        if (isText || mixed) {
            Item(onClick = { textInput = TextFieldState(value.label.orEmpty()) },
                trailing = { ContentValue(value.label ?: "默认") }) {
                Text(text = "按键文字", kind = CouiTextKind.ItemTitle)
            }
        }
        if (mixed) Divider()
        if (!isText || mixed) {
            Item(onClick = {
                icon = value.icon
                icons = editor.draft.icons
                picking.value = true
            }, trailing = { ContentValue(KeyContent.name(value.icon), value.icon, value.image) }) {
                Text(text = "按键图标", kind = CouiTextKind.ItemTitle)
            }
        }
    }

    textInput?.let { state ->
        val raw = state.text.toString()
        val count = raw.codePointCount(0, raw.length)
        val label = KeyContent.cleanLabel(raw)
        fun apply(next: String?) {
            textInput = null
            editor.commit(editor.draft.update(id, value.copy(label = next)))
        }
        InputDialog(
            title = "修改按键文字",
            message = "最多输入 ${KeyContent.MAX_LABEL} 个字符，较长文字会自动缩小",
            placeholder = "输入显示文字",
            state = state,
            counter = "$count/${KeyContent.MAX_LABEL}",
            counterIsError = label == null && raw.isNotEmpty(),
            onDismissRequest = { textInput = null },
            dismissAction = CouiDialogAction("恢复默认", { apply(null) }),
            confirmAction = CouiDialogAction("确定", { if (label != null) apply(label) },
                enabled = label != null, style = CouiDialogActionStyle.Primary),
        )
    }
    if (isText && !mixed) return
    val context = LocalContext.current
    val importIcon = rememberIconImport { data ->
        val next = IconLibrary.add(icons, data)
        if (next == null) Toast.makeText(context, ICON_FULL, Toast.LENGTH_LONG).show()
        else {
            icons = next.first
            icon = next.second
        }
    }
    BottomSheet(
        visible = picking,
        showDragHandle = true,
        titleContent = { Text(text = "选择按键图标", kind = CouiTextKind.SheetTitle) },
        leadingButton = CouiSheetButton(label = "取消", onClick = { picking.value = false }),
        trailingButton = CouiSheetButton(label = "完成", onClick = {
            val next = editor.draft.copy(icons = icons)
            if (editor.commit(next.update(id, value.copy(icon = icon)))) picking.value = false
        }),
    ) {
        Group(footer = "点圆形加号添加图标，$ICON_FORMATS") {
            Item(onClick = { icon = 0 }, trailing = {
                if (icon == 0) ContentIcon(6, CouiTheme.colorScheme.controlAccent)
            }) {
                Text(text = "使用原图标", kind = CouiTextKind.ItemTitle)
            }
            Divider()
            IconGrid(icon, icons, importIcon) { icon = it }
            if (icon in icons) {
                val used = editor.draft.keys.any { (key, style) -> key != id && style.icon == icon }
                Divider()
                Item(enabled = !used, onClick = {
                    icons = icons - icon
                    icon = 0
                }) {
                    Text(text = if (used) "其他按键正在使用此图标" else "移除此自定义图标",
                        kind = CouiTextKind.ItemTitle)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ContentValue(text: String, icon: Int = 0, image: String? = null) {
    val color = CouiTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != 0) ContentIcon(icon, color, image)
        Text(Modifier.widthIn(max = 132.dp), text = text, kind = CouiTextKind.ItemValue,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = color)
        Icon(Modifier.size(16.dp, 24.dp), painterResource(R.drawable.ic_next), null, tint = color)
    }
}

@Composable
private fun IconGrid(selected: Int, icons: Map<Int, String>, add: () -> Unit, select: (Int) -> Unit) {
    val palette = CouiTheme.colorScheme
    val accent = palette.controlAccent
    val columns = 5
    val choices = remember(icons) { (1..KeyContent.MAX_ICON).toList() + icons.keys + (-1) }
    Column(Modifier.fillMaxWidth().selectableGroup().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (start in choices.indices step columns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(columns) { column ->
                    val id = choices.getOrNull(start + column)
                    if (id == null) {
                        Spacer(Modifier.weight(1f))
                        return@repeat
                    }
                    if (id == -1) {
                        Box(Modifier.weight(1f).height(50.dp), contentAlignment = Alignment.Center) {
                            Button(onClick = add, style = CouiButtonStyle.Secondary,
                                contentPadding = PaddingValues(0.dp)) {
                                ContentIcon(8, CouiTheme.contentColor, description = "添加自定义图标")
                            }
                        }
                        return@repeat
                    }
                    val checked = id == selected
                    val feedback = remember { MutableInteractionSource() }
                    Box(Modifier.weight(1f).height(50.dp).clip(CouiShape(14.dp))
                        .background(if (checked) accent.copy(alpha = .16f) else Color.Transparent)
                        .semantics { contentDescription = KeyContent.name(id) }
                        .couiButtonFeedback(CouiTheme.isDark, feedback, list = true)
                        .selectable(checked, feedback, indication = null, role = Role.RadioButton) { select(id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        ContentIcon(id, if (checked) accent else palette.onSurface, icons[id])
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentIcon(id: Int, tint: Color, data: String? = null, description: String? = null) {
    if (data != null) {
        val image = remember(data) { IconLibrary.decode(data)?.asImageBitmap() }
        if (image != null) Image(image, description, Modifier.size(24.dp))
        return
    }
    val painter = remember(id) {
        object : Painter() {
            override val intrinsicSize = Size.Unspecified
            override fun DrawScope.onDraw() {
                KeyContent.drawIcon(drawContext.canvas.nativeCanvas, id, center.x, center.y, size.minDimension, -1)
            }
        }
    }
    Icon(modifier = Modifier.size(24.dp), painter = painter, contentDescription = description,
        tint = BrandIcon.of(id)?.let { Color(it.color(CouiTheme.isDark)) } ?: tint)
}
