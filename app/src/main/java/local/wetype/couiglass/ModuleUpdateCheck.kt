package local.wetype.couiglass

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The user initiates both the check and the hand-off to the system browser. */
@Composable
internal fun ModuleUpdateCheck() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = BuildConfig.VERSION_NAME
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(current) }
    var release by remember { mutableStateOf<ModuleRelease?>(null) }
    var confirm by remember { mutableStateOf(false) }

    Item(enabled = !checking, onClick = {
        if (checking) return@Item
        checking = true
        scope.launch {
            try {
                val latest = withContext(Dispatchers.IO) { ModuleRelease.latest() }
                release = latest
                if (latest.newerThan(current)) {
                    status = "有新版本 ${latest.version}"
                    confirm = true
                } else {
                    status = "暂无更新"
                    Toast.makeText(context, "当前 $current，最新正式版 ${latest.version}", Toast.LENGTH_SHORT).show()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = "检查失败，点按重试"
                Toast.makeText(context, "无法获取 GitHub 发布信息，请稍后重试", Toast.LENGTH_SHORT).show()
            } finally {
                checking = false
            }
        }
    }, trailing = {
        Text(text = if (checking) "正在检查…" else status, kind = CouiTextKind.ItemValue,
            color = CouiTheme.colorScheme.onSurfaceVariant)
    }) {
        Text(text = "检查模块更新", kind = CouiTextKind.ItemTitle)
    }

    val latest = release ?: return
    val dismiss = { confirm = false }
    Dialog(visible = confirm, onDismissRequest = dismiss,
        placement = if (LocalConfiguration.current.smallestScreenWidthDp >= 600)
            CouiDialogPlacement.Center else CouiDialogPlacement.Bottom,
        title = "发现新版本 ${latest.version}",
        message = if (latest.apkUrl != null) "当前版本为 $current。更新将打开 GitHub 下载微键安装包。"
            else "当前版本为 $current。更新将打开 GitHub 正式版发布页。",
        dismissAction = CouiDialogAction("取消", dismiss),
        confirmAction = CouiDialogAction("更新", {
            if (!confirm) return@CouiDialogAction
            dismiss()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(latest.apkUrl ?: latest.pageUrl)))
            } catch (_: RuntimeException) {
                Toast.makeText(context, R.string.no_browser, Toast.LENGTH_LONG).show()
            }
        }, style = CouiDialogActionStyle.Primary))
}
