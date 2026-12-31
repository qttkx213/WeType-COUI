package local.wetype.couiglass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.layout.*
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton

class DynamicColorActivity : SettingsScreen() {
    @Composable override fun Screen() {
        val editor = remember(prefs) { AppearanceEditor(BoardAppearance.read(prefs?.all.orEmpty()), ::save) }
        val images = rememberImageColors(editor)
        val board = editor.draft
        val location = remember { mutableStateOf(Offset(.5f, .66f)) }
        val photo = rememberPreviewPhoto()
        val scene = remember { getSharedPreferences(if (BuildConfig.EMBEDDED) "wetype_coui_preview" else "preview", 0)
            .getInt("scene", 2) }
        val bitmap = photo.bitmap
        val preview = remember(letterCase, scene, bitmap, location) { PreviewScene(letterCase, scene, bitmap, location) }
        var night by rememberSaveable { mutableStateOf<Boolean?>(null) }
        val dark = night ?: board.dark(CouiTheme.isDark)
        // The preview can try either theme without changing the keyboard theme preference.
        val sample = remember(board, dark) { board.copy(theme = if (dark) 2 else 1, dynamic = 1) }
            .forPreview(dark)
        val tones = checkNotNull(sample.tones)
        var page by rememberSaveable { mutableStateOf(BoardPages.HOME) }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        WithLiveToolbar {
            Scaffold(Modifier.fillMaxSize(), topBar = {
                TopAppBar(title = { BasicText("键盘动态取色", style = LocalCouiTextStyle.current) },
                    navigationIcon = {
                        val back: @Composable () -> Unit = {
                            Icon(Modifier.size(24.dp), painterResource(R.drawable.ic_back), "返回")
                        }
                        if (Build.VERSION.SDK_INT >= 34) TopAppBarButton(onClick = { finish() }) { back() }
                        else Box(Modifier.size(48.dp).clickable { finish() }, Alignment.Center) { back() }
                    },
                    actions = { PreviewTheme(dark) { night = it } })
            }) { padding ->
                LazyColumn(Modifier.fillMaxSize().consumeWindowInsets(padding),
                    contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally,
                    overscrollEffect = rememberCouiOverscrollEffect()) {
                    item("keyboard", "keyboard") {
                        PreviewCard(sample, selected, preview, page,
                            onPage = { selected = null; page = it }, select = { selected = it })
                    }
                    item("source", "source") {
                        if (prefs != null) DynamicColorOptions(editor, images, dark)
                        else Group { Item { Text(text = "请先启用微键", kind = CouiTextKind.ItemTitle) } }
                    }
                    item("tones", "tones") {
                        Group(title = "配色详情", footer = "深浅色切换仅影响预览。图片与独立图标保留原色。") {
                            ToneRow("键盘底板", tones.panel)
                            Divider()
                            ToneRow("字母和数字", tones.letter)
                            Divider()
                            ToneRow("工具栏和功能键", tones.control)
                            Divider()
                            ToneRow("空格、候选框和长按菜单", tones.container)
                            Divider()
                            ToneRow("确认键和点按气泡", tones.accent)
                        }
                    }
                    items(Extra.entries.size, key = { Extra.entries[it].id }, contentType = { "sample" }) { index ->
                        val part = Extra.entries[index]
                        StyleSample(part, sample, dark, preview)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable private fun PreviewTheme(dark: Boolean, choose: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberCouiMenuAnchor()
    val items = remember(dark) { listOf(CouiMenuItem(false, "浅色预览", selected = !dark),
        CouiMenuItem(true, "深色预览", selected = dark)) }
    Box(Modifier.couiMenuAnchor(anchor)) {
        EditorAction(if (dark) "深色预览" else "浅色预览", menu = true) { anchor.open { open = true } }
        Menu(expanded = open, onDismissRequest = { open = false }, anchor = anchor, items = items,
            showSelectionCheckmark = true, onItemClick = { open = false; choose(it.value) })
    }
}

@Composable private fun ToneRow(title: String, argb: Int) {
    Item(trailing = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = argb.hex(), kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.size(22.dp).background(Color(argb), CircleShape)
                .border(1.dp, CouiTheme.colorScheme.outlineVariant, CircleShape))
        }
    }) {
        Text(text = title, kind = CouiTextKind.ItemTitle)
    }
}
