package local.wetype.couiglass

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.layout.*
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import kotlinx.coroutines.launch

internal data class PreviewScene(
    val globalCase: Int, val scene: Int, val photo: ImageBitmap?, val location: MutableState<Offset>,
)

private val locationSaver = listSaver<Offset, Float>(
    save = { listOf(it.x, it.y) }, restore = { Offset(it[0], it[1]) },
)

// The live preview reads the draft. Only commit changed fields at the end of a gesture.
internal class AppearanceEditor(
    initial: BoardAppearance,
    private val save: (SharedPreferences.Editor.() -> Unit) -> Boolean,
) {
    private var saved = initial
    var draft by mutableStateOf(initial)

    fun reload(board: BoardAppearance) {
        saved = board
        draft = board
    }

    fun finish() {
        val next = draft
        if (saved == next) return
        if (save {
            next.changesSince(saved) { name, value -> putAppearance(name, value) }
        }) saved = next else draft = saved
    }

    fun commit(next: BoardAppearance): Boolean {
        draft = next
        finish()
        return draft == next
    }
}

@Composable
internal fun KeyboardAppearancePage(
    prefs: SharedPreferences?, globalCase: Int, save: (SharedPreferences.Editor.() -> Unit) -> Boolean,
    onBack: () -> Unit,
) {
    val editor = remember(prefs) { AppearanceEditor(BoardAppearance.read(prefs?.all.orEmpty()), save) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf(BoardPages.HOME) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val previewPrefs = remember(context) {
        context.getSharedPreferences(if (BuildConfig.EMBEDDED) "wetype_coui_preview" else "preview", 0)
    }
    var scene by rememberSaveable { mutableIntStateOf(previewPrefs.getInt("scene", 2)) }
    val photo = rememberPreviewPhoto()
    val location = rememberSaveable(stateSaver = locationSaver) { mutableStateOf(Offset(.5f, .66f)) }
    val bitmap = photo.bitmap
    var previewCase by remember(globalCase, prefs) { mutableIntStateOf(globalCase) }
    val preview = remember(previewCase, scene, bitmap, location) { PreviewScene(previewCase, scene, bitmap, location) }
    val backup = rememberAppearanceBackup(editor, prefs, previewPrefs, photo, scene, previewCase, save) { board, preset, mode ->
        editor.reload(board)
        scene = preset
        previewCase = mode
        selected = null
    }
    val close = { editor.finish(); onBack() }
    DisposableEffect(editor) { onDispose { editor.finish() } }
    val select: (String?) -> Unit = { editor.finish(); selected = it }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { BasicText(stringResource(R.string.customize_keyboard), style = LocalCouiTextStyle.current) },
                navigationIcon = {
                    val backIcon: @Composable () -> Unit = {
                        Icon(Modifier.size(24.dp), painterResource(R.drawable.ic_back), "返回")
                    }
                    if (Build.VERSION.SDK_INT >= 34) TopAppBarButton(onClick = close) { backIcon() }
                    else Box(Modifier.size(48.dp).clickable(onClick = close), Alignment.Center) { backIcon() }
                },
                actions = {
                    AppearanceMenu(photo, scene, editor.draft.theme, chooseScene = {
                        scene = it
                        previewPrefs.edit().putInt("scene", it).apply()
                    }, chooseTheme = { if (prefs != null) editor.commit(editor.draft.copy(theme = it)) },
                        backup = backup)
                },
            )
        },
    ) { padding ->
        // The list structure only depends on these switches, not every slider tick.
        val expanded by remember(editor) { derivedStateOf {
            Extra.entries.filter { editor.draft.extra(it).enabled }
        } }
        val detailed by remember(editor) { derivedStateOf {
            selected?.let { !PanelParts.fixedContent(it) && editor.draft.key(it).geometry.enabled } == true
        } }
        AppearanceNumberDialogs {
            LazyColumn(Modifier.fillMaxSize().consumeWindowInsets(padding),
                state = list,
                contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally,
                overscrollEffect = rememberCouiOverscrollEffect()) {
                item("preview") {
                    PreviewCard(editor.draft, selected, preview, page,
                        onPage = { select(null); page = it }, select = select)
                }
                if (prefs == null) {
                    item("unavailable") {
                        Group { Item { Text(text = stringResource(R.string.hot_update_need_framework),
                            kind = CouiTextKind.ItemTitle) } }
                    }
                } else {
                    val id = selected
                    item("editor") {
                        key(id) { EditorOptions(editor, id, page) { select(null) } }
                    }
                    if (id == null) {
                        item("panel-color") { PanelColor(editor) }
                        extraOptions(editor, preview, expanded)
                    } else {
                        if (!PanelParts.fixedContent(id)) item("geometry.$id") {
                            Group(footer = if (detailed) "每侧按半个键面计算，触摸范围保持不变。" else null) {
                                StyleSwitch("自定义按键详细参数", detailed) { enabled ->
                                    val board = editor.draft
                                    val key = board.key(id)
                                    val changed = key.copy(geometry = key.geometry.copy(enabled = enabled))
                                    if (editor.commit(board.update(id, changed)) && enabled) scope.launch {
                                        // Reveal the preview and all three pairs of controls on first expansion.
                                        withFrameNanos { }
                                        val toggle = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "geometry.$id" }
                                        if (toggle != null && selected == id) list.animateScrollToItem(toggle.index + 1)
                                    }
                                }
                            }
                        }
                        if (detailed) item("dimensions.$id") {
                            StandardBoardPreview(editor.draft, id, preview, page,
                                onPage = { select(null); page = it; list.requestScrollToItem(0) },
                                select = { target ->
                                    if (target != id) {
                                        select(target)
                                        if (target == null || !editor.draft.key(target).geometry.enabled)
                                            list.requestScrollToItem(0)
                                    }
                                })
                            KeyGeometryOptions(editor, id)
                        }
                        item("colors.$id") { KeyColors(editor, id, page) }
                        item("copy.$id") { CopyKeySettings(editor, id, page, preview) }
                    }
                }
                item("end") { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
internal fun PreviewCard(
    board: BoardAppearance, selected: String?, preview: PreviewScene, page: String,
    onPage: (String) -> Unit, select: (String?) -> Unit,
) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()
        .padding(horizontal = CouiPageDefaults.horizontalMargin).padding(top = 8.dp)) {
        BoardPreview(board, selected, preview.globalCase, preview.scene, preview.photo,
            page, onPage, select, preview.location)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val anchor = rememberCouiMenuAnchor()
            var choosing by remember { mutableStateOf(false) }
            Box(Modifier.couiMenuAnchor(anchor)) {
                EditorAction(BoardPages.title(page), menu = true) { anchor.open { choosing = true } }
                val pages = remember(page) {
                    BoardPages.pageTitles.map { (id, title) -> CouiMenuItem(id, title, selected = id == page) }
                }
                Menu(Modifier.heightIn(max = 320.dp), expanded = choosing,
                    onDismissRequest = { choosing = false }, anchor = anchor,
                    showSelectionCheckmark = true, items = pages, onItemClick = {
                        choosing = false
                        if (!it.selected) onPage(it.value)
                    })
            }
            if (page == BoardPages.HOME) {
                Text(Modifier.weight(1f), text = "长按 123、表情等按键切换页面",
                    kind = CouiTextKind.GroupFooter, color = CouiTheme.colorScheme.onSurfaceVariant)
            } else {
                Spacer(Modifier.weight(1f))
                EditorAction("返回主键盘") { onPage(BoardPages.HOME) }
            }
        }
    }
}

@Composable
private fun CopyKeySettings(
    editor: AppearanceEditor, source: String, initialPage: String, preview: PreviewScene,
) {
    // Keep the source fixed. The sheet navigates independently, including during its exit animation.
    val visible = remember { mutableStateOf(false) }
    val location = remember { mutableStateOf(Offset.Zero) }
    var page by remember { mutableStateOf(initialPage) }
    var marked by remember { mutableStateOf<String?>(null) }
    var session by remember(editor) { mutableStateOf(KeyCopySession()) }
    var feedback by remember { mutableStateOf("") }
    var includeContent by remember { mutableStateOf(false) }
    Group {
        Item(onClick = {
            editor.finish()
            location.value = preview.location.value
            page = initialPage
            marked = null
            session = KeyCopySession()
            includeContent = false
            feedback = ""
            visible.value = true
        }, trailing = {
            Icon(Modifier.size(16.dp, 24.dp), painterResource(R.drawable.ic_next), null,
                tint = CouiTheme.colorScheme.onSurfaceVariant)
        }) { Text(text = "将设置应用至其他按键", kind = CouiTextKind.ItemTitle) }
    }
    BottomSheet(
        visible = visible, showDragHandle = true,
        leadingButton = CouiSheetButton(label = "撤销", enabled = session.changes.isNotEmpty(), onClick = {
            val change = session.changes.lastOrNull()
            val result = session.undo(editor.draft)
            if (change != null && result != null && editor.commit(result.board)) {
                session = result.session
                page = change.page
                marked = change.id
                feedback = "已恢复「${keyName(change.id, change.page)}」的设置"
            }
        }),
        titleContent = { Text(text = "应用至其他按键", kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = "完成", onClick = { visible.value = false }),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                text = feedback.ifEmpty { "点按复制「${keyName(source, initialPage)}」，再点同一键还原" },
                kind = CouiTextKind.ItemValue, color = CouiTheme.colorScheme.onSurfaceVariant)
            PreviewCard(editor.draft, marked ?: source, preview.copy(location = location), page, onPage = {
                page = it
                marked = null
                session = session.copy(lastTap = null)
                feedback = ""
            }) { target ->
                if (target != null && target != source && visible.value) {
                    val result = session.tap(editor.draft, source, target, includeContent, initialPage, page)
                    if (editor.commit(result.board)) {
                        session = result.session
                        marked = target
                        val label = keyName(target, page)
                        feedback = when {
                            result.restored -> "已恢复「$label」的原设置"
                            session.changes.any { it.id == target } -> "已应用至「$label」，再点此键还原"
                            else -> "「$label」已是相同样式"
                        }
                    }
                } else session = session.copy(lastTap = null)
            }
            val content = editor.draft.key(source)
            val visibleContent = if (BoardPages.switchesContent(source))
                content.forChild(BoardPages.isText(source, initialPage)) else content
            if (visibleContent.customContent) {
                Group { StyleSwitch("同时复制文字或图标", includeContent) {
                    session = session.copy(lastTap = null)
                    includeContent = it
                } }
            }
        }
    }
}

@Composable
internal fun EditorAction(label: String, menu: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val accent = CouiTheme.colorScheme.controlAccent
    Box(Modifier.heightIn(min = 48.dp).clickable(source, null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center) {
        Row(Modifier.clip(CouiShape(9.dp)).couiButtonFeedback(CouiTheme.isDark, source, list = true)
            .padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, kind = CouiTextKind.ItemValue, color = accent)
            if (menu) Icon(Modifier.padding(start = 4.dp).size(12.dp, 18.dp),
                painterResource(R.drawable.ic_popup), null, tint = accent)
        }
    }
}

internal fun opacity(argb: Int) = ((argb ushr 24) * 100 + 127) / 255

@Composable
private fun PanelColor(editor: AppearanceEditor) {
    val board = editor.draft
    Group(footer = if (board.dynamic == 1) "动态取色已开启，关闭后显示下方的自定义配色。" else null) {
        StyleSwitch("自定义背景颜色", board.panel.enabled) {
            editor.commit(board.copy(panel = board.panel.copy(enabled = it)))
        }
    }
    if (!board.panel.enabled) return
    for (dark in listOf(false, true)) {
        val title = if (dark) "深色背景颜色" else "浅色背景颜色"
        val original = BoardAppearance.DEFAULT.panelColor(dark)
        fun change(color: Int?) {
            val latest = editor.draft
            editor.draft = if (dark) latest.copy(darkPanelRgb = color) else latest.copy(lightPanelRgb = color)
        }
        Group(title = title, headerActions = {
            EditorAction("还原") { change(original or 0xff000000.toInt()); editor.finish() }
        }) {
            ColorPalette(title, board.panelColor(dark), { change(it) }, editor::finish, original)
        }
    }
}

@Composable
private fun EditorOptions(editor: AppearanceEditor, id: String?, page: String, selectPanel: () -> Unit) {
    val board = editor.draft
    val dark = board.dark(CouiTheme.isDark) || (id != null && BoardPages.slot(id, page)?.accentAction == true)
    val title = id?.let { keyName(it, page) } ?: "键盘背景"
    var confirming by remember { mutableStateOf(false) }
    val resetAll = id == null
    val defaults = remember(board.globalRadius, board.customRadius, board.picture, board.dynamic, board.dynamicStyle, board.colors) {
        BoardAppearance(globalRadius = board.globalRadius, customRadius = board.customRadius,
            picture = board.picture, dynamic = board.dynamic, dynamicStyle = board.dynamicStyle, colors = board.colors)
    }
    val canReset = if (resetAll) board != defaults else board.key(id) != KeyAppearance.DEFAULT
    Row(Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(modifier = Modifier.weight(1f), text = title, kind = CouiTextKind.ItemTitle,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (id != null) EditorAction("键盘背景", onClick = selectPanel)
        if (canReset) EditorAction(if (resetAll) "全部还原" else "还原本键") { confirming = true }
        Spacer(Modifier.height(48.dp))
    }
    val dismiss = { confirming = false }
    Dialog(visible = confirming, onDismissRequest = dismiss,
        title = if (resetAll) "还原键盘背景和所有按键？" else "还原${title}的外观？",
        dismissAction = CouiDialogAction(stringResource(R.string.cancel), dismiss),
        confirmAction = CouiDialogAction("还原", {
            dismiss()
            editor.draft = if (id == null) defaults else board.update(id, KeyAppearance.DEFAULT)
            editor.finish()
        }, style = CouiDialogActionStyle.Primary))
    if (id == null) {
        Group(footer = "全局按键模糊度调节键面下的背景图片和拖动时经过的内容。气泡和长按菜单可单独调节。") {
            PercentControl("背景模糊度", board.blur, 0..100, {
                editor.draft = editor.draft.copy(blur = it)
            }, editor::finish) { editor.commit(board.copy(blur = defaults.blur)) }
            Divider()
            PercentControl("全局按键模糊度", board.keyBlur, 0..100, {
                editor.draft = editor.draft.copy(keyBlur = it)
            }, editor::finish) { editor.commit(board.copy(keyBlur = defaults.keyBlur)) }
            Divider()
            PercentControl("背景不透明度", opacity(board.panelColor(dark)), 0..100, {
                editor.draft = editor.draft.copy(opacity = it)
            }, editor::finish) { editor.commit(board.copy(opacity = null)) }
            Divider()
            PercentControl("底板高光强度", board.highLight, 0..200, {
                editor.draft = editor.draft.copy(highLight = it)
            }, editor::finish) { editor.commit(board.copy(highLight = defaults.highLight)) }
            Divider()
            PercentControl("标准键盘上圆角", board.topCorner, 0..100, {
                editor.draft = editor.draft.copy(topCorner = it)
            }, editor::finish) { editor.commit(board.copy(topCorner = defaults.topCorner)) }
            Divider()
            PercentControl("悬浮键盘圆角", board.floatingCorner ?: BoardAppearance.DEFAULT_FLOAT, 0..100, {
                editor.draft = editor.draft.copy(floatingCorner = it)
            }, editor::finish) { editor.commit(board.copy(floatingCorner = null)) }
        }
        return
    }
    val key = board.key(id)
    val standalone = KeyContent.standaloneLogo(id, key)
    val baseFace = if (id == "editor_done") 0xff23c891.toInt() else KeyAppearance.DEFAULT.faceColor(dark)
    val face = key.faceColorFrom(baseFace)
    fun change(next: KeyAppearance) { editor.draft = editor.draft.update(id, next) }
    fun reset(next: KeyAppearance) {
        change(next)
        editor.finish()
    }
    val isText = BoardPages.isText(id, page)
    val glyph = glyphName(id, isText)
    KeyContentPicker(id, isText, editor)
    if (BoardAppearance.isLetter(id)) {
        SegmentedControl(Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin),
            labels = listOf("跟随全局", "随 Shift", "大写", "小写"), selectedIndex = key.letterCase + 1,
            onSelected = { change(key.copy(letterCase = it - 1)); editor.finish() })
    }
    val segment = PanelParts.segment(id)
    Group(footer = when {
        segment -> "点按可调整整组分段的外观，长按可切换预览中的可用页面。"
        id == PanelParts.CELLS -> "展开后的所有候选词共用这套外观。"
        PanelParts.shared(id) -> "同类条目共用这套外观，预览仅显示示例内容。"
        else -> null
    }) {
        if (!segment) {
            PercentControl("按键大小", key.size, 70..110, { change(key.copy(size = it)) }, editor::finish) {
                reset(key.copy(size = KeyAppearance.DEFAULT.size))
            }
        }
        if (!standalone) {
            if (!segment) Divider()
            PercentControl(if (segment) "分段圆角" else if (key.radius == null) "按键圆角（跟随全局）" else "按键圆角",
                board.radiusPercent(id), 0..100, { change(key.copy(radius = it)) }, editor::finish) {
                reset(key.copy(radius = null))
            }
            Divider()
            PercentControl("按键不透明度", opacity(face), 0..100,
                { change(key.copy(opacity = it)) }, editor::finish) { reset(key.copy(opacity = null)) }
            Divider()
            PercentControl("按键高光强度", key.highlight, 0..200,
                { change(key.copy(highlight = it)) }, editor::finish) {
                reset(key.copy(highlight = KeyAppearance.DEFAULT.highlight))
            }
        }
        Divider()
        PercentControl("${glyph}大小", key.textSize, 50..150,
            { change(key.copy(textSize = it)) }, editor::finish) { reset(key.copy(textSize = KeyAppearance.DEFAULT.textSize)) }
        Divider()
        PercentControl("${glyph}不透明度", key.textAlpha, 0..100,
            { change(key.copy(textAlpha = it)) }, editor::finish) { reset(key.copy(textAlpha = KeyAppearance.DEFAULT.textAlpha)) }
    }
}

private fun glyphName(id: String, isText: Boolean) = when {
    id == PanelParts.EMOJI -> "图标"
    id == PanelParts.SYMBOLS -> "图文"
    KeyContent.mixed(id) -> "图文"
    isText -> "文字"
    else -> "图标"
}

@Composable
private fun KeyColors(editor: AppearanceEditor, id: String, page: String) {
    val board = editor.draft
    val key = board.key(id)
    val dark = board.dark(CouiTheme.isDark) || BoardPages.slot(id, page)?.accentAction == true
    val glyph = glyphName(id, BoardPages.isText(id, page))
    fun change(next: KeyAppearance) { editor.draft = editor.draft.update(id, next) }
    if (!KeyContent.standaloneLogo(id, key)) {
        val baseFace = if (id == "editor_done") 0xff23c891.toInt() else KeyAppearance.DEFAULT.faceColor(dark)
        ColorControl("自定义按键颜色", key.face.enabled, key.faceColorFrom(baseFace), {
            change(key.copy(face = key.face.copy(enabled = it)))
            editor.finish()
        }, { change(key.copy(face = key.face.copy(rgb = it))) }, editor::finish, baseFace)
    }
    if (PanelParts.indicator(id)) IndicatorColor(key, dark, ::change, editor::finish)
    val ink = BrandIcon.of(key.icon)?.color(dark) ?: when {
        id == "logo" && key.icon == 0 -> BrandIcon.WETYPE.color(dark)
        else -> if (dark) 0xfff3f3f5.toInt() else 0xff171719.toInt()
    }
    ColorControl("自定义${glyph}颜色", key.ink.enabled, key.inkColor(ink), {
        change(key.copy(ink = key.ink.copy(enabled = it)))
        editor.finish()
    }, { change(key.copy(ink = key.ink.copy(rgb = it))) }, editor::finish, ink)
}

@Composable
internal fun IndicatorColor(key: KeyAppearance, dark: Boolean, change: (KeyAppearance) -> Unit, finish: () -> Unit) {
    val base = CouiGlass.indicator(dark, 255)
    val tint = key.indicator
    ColorControl("自定义选中块颜色", tint.enabled, tint.apply(base), {
        change(key.copy(indicator = tint.copy(enabled = it)))
        finish()
    }, { change(key.copy(indicator = tint.copy(rgb = it))) }, finish, base)
}
