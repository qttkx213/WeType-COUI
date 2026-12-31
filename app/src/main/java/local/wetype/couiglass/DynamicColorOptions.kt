package local.wetype.couiglass

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.*
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Int.hex() = "#" + (this and 0xffffff).toString(16).padStart(6, '0').uppercase()

internal class ImageColorActions(val loading: () -> Boolean, val pick: () -> Unit, val fromKeyboard: () -> Unit)

/** Keep the launcher alive when the source controls have scrolled out of the lazy list. */
@Composable
internal fun rememberImageColors(editor: AppearanceEditor): ImageColorActions {
    val app = LocalContext.current.applicationContext
    val current by rememberUpdatedState(editor)
    val scope = rememberCoroutineScope()
    val keyboard = remember(editor) { KeyboardSwatches() }
    var busy by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    fun load(extract: () -> List<Int>) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { extract() }
                val board = current.draft
                val next = board.colors.fromImage(result)
                if (next != board.colors) current.commit(board.copy(colors = next))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: OutOfMemoryError) {
                message("图片过大，请换一张较小的图片")
            } catch (_: Exception) {
                message("无法取色，请选择 16 MB 以内、有可见内容的静态图片")
            } finally {
                busy = false
            }
        }
    }
    val launcher = rememberLauncherForActivityResult(remember { OpenDocument() }) { uri ->
        if (uri != null) load {
            checkNotNull(app.contentResolver.openInputStream(uri)).use(ImageSwatches::fromStream)
        }
    }
    // A quick extraction used to put both buttons and the whole selector into their
    // disabled palette for a few frames. Gate events without changing those labels.
    return remember(editor, launcher) { ImageColorActions({ busy }, pick = {
        if (!busy) try { launcher.launch(arrayOf("image/*")) }
        catch (_: RuntimeException) { message("无法打开系统文件选择器") }
    }, fromKeyboard = {
        current.draft.picture?.let { picture ->
            val preview = PictureLayer.original(picture)
            load { keyboard.read(picture) { ImageSwatches.fromPicture(picture, preview) } }
        }
    }) }
}

@Composable
internal fun DynamicColorOptions(editor: AppearanceEditor, images: ImageColorActions, dark: Boolean) {
    val board = editor.draft
    val colors = board.colors
    // Opening an empty photo tab or cancelling the picker leaves the previous choice intact.
    var choosingFirstImage by rememberSaveable { mutableStateOf(false) }
    val tab = if (choosingFirstImage && colors.image.isEmpty()) ColorChoices.IMAGE else colors.source
    fun apply(next: ColorChoices) = editor.commit(editor.draft.copy(colors = next))

    val sources = remember(tab) {
        listOf("跟随系统", "图片取色", "色板").mapIndexed { i, title -> CouiMenuItem(i, title, selected = tab == i) }
    }
    val hint = when {
        tab == ColorChoices.IMAGE -> "自动应用推荐色，也可点选其他颜色。仅保存色值。"
        tab == ColorChoices.PALETTE && colors.saved.size == ColorChoices.SAVED_COUNT ->
            "我的颜色已满，选中自建颜色后可移除。"
        else -> null
    }
    Group(footer = hint) {
        StyleSwitch("使用动态取色", board.dynamic == 1,
            if (board.dynamic == 1) "已应用到键盘，关闭后恢复手动配色" else "当前仅预览，开启后应用到键盘") {
            editor.commit(editor.draft.copy(dynamic = if (it) 1 else 0))
        }
        Divider()
        SettingsChoice("取色方式", true, sources[tab].text, sources) {
            if (images.loading()) return@SettingsChoice
            choosingFirstImage = it == ColorChoices.IMAGE && colors.image.isEmpty()
            if (!choosingFirstImage) apply(colors.copy(source = it))
        }
        Divider()
        when (tab) {
            ColorChoices.SYSTEM -> SystemSwatches(dark, board.dynamicStyle) {
                editor.commit(board.copy(dynamicStyle = it))
            }
            ColorChoices.IMAGE -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(Modifier.weight(1f), onClick = images.pick, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(text = if (colors.image.isEmpty()) "选择图片" else "更换图片", kind = CouiTextKind.Button)
                    }
                    if (board.picture != null) {
                        Button(Modifier.weight(1f), onClick = images.fromKeyboard,
                            contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(text = "用键盘底图", kind = CouiTextKind.Button)
                        }
                    }
                }
                if (colors.image.isNotEmpty()) {
                    Swatches(colors.image.mapIndexed { index, rgb ->
                        (if (index == 0) "推荐色" else "备选色 $index") to rgb
                    }, colors.image[colors.imageIndex]) {
                        if (!images.loading()) apply(colors.copy(imageIndex = colors.image.indexOf(it)))
                    }
                }
            }
            ColorChoices.PALETTE -> SavedSwatches(colors) { apply(it) }
        }
    }
}

@Composable
private fun SystemSwatches(dark: Boolean, selected: Int, choose: (Int) -> Unit) {
    val resources = LocalContext.current.resources
    val colors = remember(resources, LocalConfiguration.current, dark) {
        List(3) { BoardTones.resolve(resources, dark, it) }
    }
    val accent = CouiTheme.colorScheme.controlAccent
    val secondary = CouiTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 8.dp)) {
        listOf("主色", "辅助色", "拓展色").forEachIndexed { i, label ->
            val tones = colors[i]
            val checked = i == selected
            val feedback = remember { MutableInteractionSource() }
            Column(Modifier.weight(1f).clip(CouiShape(12.dp))
                .couiButtonFeedback(CouiTheme.isDark, feedback, list = true)
                .selectable(checked, feedback, indication = null, role = Role.RadioButton) { choose(i) }
                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val outline = if (checked) Modifier.border(2.dp, accent, CircleShape) else Modifier
                Canvas(Modifier.size(46.dp).then(outline).padding(5.dp)) {
                    drawArc(Color(tones.accent), 180f, 180f, useCenter = true)
                    drawArc(Color(tones.container), 0f, 90f, useCenter = true)
                    drawArc(Color(tones.letter), 90f, 90f, useCenter = true)
                }
                Text(text = label, color = if (checked) accent else secondary, kind = CouiTextKind.ItemValue)
            }
        }
    }
}

@Composable
private fun SavedSwatches(colors: ColorChoices, apply: (ColorChoices) -> Boolean) {
    val open = rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableIntStateOf(colors.selectedColor) }
    var removing by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = colors.selectedColor
    val name = ColorChoices.presets.firstOrNull { it.second == selected }?.first ?: "我的颜色"
    val full = colors.saved.size >= ColorChoices.SAVED_COUNT
    Column(Modifier.fillMaxWidth()) {
        Item(trailing = {
            Row {
                if (selected in colors.saved) EditorAction("移除") { removing = selected }
                if (!full) EditorAction("添加颜色") {
                    adding = selected
                    open.value = true
                }
            }
        }) { Text(text = "$name  ${selected.hex()}", kind = CouiTextKind.ItemValue) }
        Divider()
        Swatches(ColorChoices.presets, selected) { apply(colors.selectColor(it)) }
        if (colors.saved.isNotEmpty()) {
            Divider()
            Swatches(colors.saved.map { "我的颜色" to it }, selected) { apply(colors.selectColor(it)) }
        }
    }

    BottomSheet(visible = open, showDragHandle = true,
        leadingButton = CouiSheetButton(label = "取消", onClick = { open.value = false }),
        titleContent = { Text(text = "添加颜色", kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = "完成", onClick = {
            val next = colors.add(adding)
            if (next != null && apply(next)) open.value = false
        })) {
        AppearanceNumberDialogs {
            Group {
                Item(trailing = { Box(Modifier.size(28.dp).background(Color(adding), CircleShape)
                    .border(1.dp, CouiTheme.colorScheme.outlineVariant, CircleShape)) }) {
                    Text(text = adding.hex(), kind = CouiTextKind.ItemTitle)
                }
                Divider()
                ColorPalette("取色", adding, { adding = it }, {}, selected)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    val cancel = { removing = null }
    Dialog(visible = removing != null, onDismissRequest = cancel,
        title = "移除这个颜色？", message = "将切换到第一个预设色，已保存的外观槽位不受影响。",
        dismissAction = CouiDialogAction("取消", cancel),
        confirmAction = CouiDialogAction("移除", {
            val target = removing ?: return@CouiDialogAction
            if (apply(colors.remove(target))) cancel()
        }))
}

@Composable
private fun Swatches(colors: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 6.dp)) {
        for (start in colors.indices step 5) {
            Row(Modifier.fillMaxWidth()) {
                repeat(5) { column ->
                    val item = colors.getOrNull(start + column)
                    if (item == null) {
                        Spacer(Modifier.weight(1f))
                        return@repeat
                    }
                    val (label, rgb) = item
                    val checked = selected == rgb
                    val feedback = remember { MutableInteractionSource() }
                    val color = Color(rgb)
                    Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(44.dp).clip(CircleShape)
                            .semantics { contentDescription = "$label ${rgb.hex()}" }
                            .couiButtonFeedback(CouiTheme.isDark, feedback, list = true)
                            .selectable(checked, feedback, indication = null, role = Role.RadioButton) { onSelect(rgb) },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(34.dp).background(color, CircleShape)
                                .border(1.dp, CouiTheme.colorScheme.outlineVariant, CircleShape), Alignment.Center) {
                                if (checked) Text(text = "✓", kind = CouiTextKind.ItemTitle,
                                    color = if (color.luminance() > .18f) Color.Black else Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
