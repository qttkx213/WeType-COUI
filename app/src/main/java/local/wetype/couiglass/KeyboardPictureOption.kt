package local.wetype.couiglass

import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PictureAction { USE, OFF, CHANGE, REMOVE }

@Composable
internal fun KeyboardPictureOption(
    prefs: SharedPreferences?, enabled: Boolean, save: (SharedPreferences.Editor.() -> Unit) -> Boolean,
) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val lifecycle = (LocalActivity.current as? LifecycleOwner)?.lifecycle
    var picture by remember(prefs) { mutableStateOf(BoardPicture.read(prefs?.all.orEmpty())) }
    // Switching a slot changes the same preferences from a different Activity.
    DisposableEffect(lifecycle, prefs) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) picture = BoardPicture.read(prefs?.all.orEmpty())
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    var choosing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val active = enabled && !busy && prefs != null
    val anchor = rememberCouiMenuAnchor()
    val source = remember { MutableInteractionSource() }
    val status = when {
        busy -> "正在处理…"
        picture == null -> "选择图片"
        picture?.enabled == true -> "已启用"
        else -> "已关闭"
    }

    // Keep the state holders themselves current. A local ::commit reference compares
    // equal across a reconnect and can retain the first (null) remote preference store.
    val currentPrefs by rememberUpdatedState(prefs)
    val currentSave by rememberUpdatedState(save)
    val updatePicture by rememberUpdatedState(remember(prefs) { { next: BoardPicture? -> picture = next } })
    fun commit(next: BoardPicture?) {
        val old = currentPrefs?.let { BoardPicture.read(it.all) }
        if (currentSave {
                BoardPicture.changes(old, next) { name, value -> putAppearance(name, value) }
            }) updatePicture(next)
    }
    fun error(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    val launcher = rememberLauncherForActivityResult(remember { OpenDocument() }) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    val next = withContext(Dispatchers.IO) {
                        checkNotNull(app.contentResolver.openInputStream(uri)).use { BoardPicture.fromStream(it) }
                    }
                    commit(next)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: OutOfMemoryError) {
                    error("图片过大，请选择较小的图片")
                } catch (_: Exception) {
                    error("无法使用这张图片，请选择 16 MB 以内的静态图片")
                } finally {
                    busy = false
                }
            }
        }
    }
    fun pick() {
        try { launcher.launch(arrayOf("image/*")) }
        catch (_: RuntimeException) { error("无法打开系统文件选择器") }
    }

    Box {
        Item(Modifier.couiMenuAnchor(anchor)
            .couiButtonFeedback(CouiTheme.isDark, source, active, list = true, hoverLocked = choosing)
            .clickable(source, null, active, role = Role.Button) {
                if (picture == null) pick() else anchor.open { choosing = true }
            },
            enabled = active,
            trailing = {
                val secondary = CouiTheme.colorScheme.onSurfaceVariant
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = status, kind = CouiTextKind.ItemValue, color = secondary)
                    Icon(Modifier.padding(start = 4.dp).size(14.dp, 24.dp),
                        painterResource(if (picture == null) R.drawable.ic_next else R.drawable.ic_popup),
                        null, tint = secondary)
                }
            }) { Text(text = "键盘背景图片", kind = CouiTextKind.ItemTitle) }
        Menu(expanded = choosing && active, anchor = anchor, showSelectionCheckmark = true,
            onDismissRequest = { choosing = false },
            items = listOf(
                CouiMenuItem(PictureAction.USE, "使用图片", selected = picture?.enabled == true),
                CouiMenuItem(PictureAction.OFF, "暂时关闭", selected = picture?.enabled == false),
                CouiMenuItem(PictureAction.CHANGE, "更换图片", dividerBefore = true),
                CouiMenuItem(PictureAction.REMOVE, "移除图片"),
            ), onItemClick = { item ->
                choosing = false
                val current = picture
                if (active && current != null && !item.selected) when (item.value) {
                    PictureAction.USE -> commit(current.copy(enabled = true))
                    PictureAction.OFF -> commit(current.copy(enabled = false))
                    PictureAction.CHANGE -> pick()
                    PictureAction.REMOVE -> confirming = true
                }
            })
    }
    val close = { confirming = false }
    Dialog(visible = confirming, onDismissRequest = close,
        placement = if (LocalConfiguration.current.smallestScreenWidthDp >= 600)
            CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
        title = "移除键盘背景图片？",
        message = "将恢复键盘底色，原图和已保存的外观槽位都会保留。",
        dismissAction = CouiDialogAction("取消", close),
        confirmAction = CouiDialogAction("移除", {
            if (!confirming) return@CouiDialogAction
            close()
            commit(null)
        }, enabled = active))
}
