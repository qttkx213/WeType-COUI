package local.wetype.couiglass

import android.content.SharedPreferences
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.LoadingDialog
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AppearanceBackupActions(val enabled: Boolean, val export: () -> Unit, val openSlots: () -> Unit)

private class PendingImport(val number: Int, val backup: KeyboardBackup, val source: String? = null) {
    val photo: ImageBitmap?
    init {
        IconLibrary.validate(backup.board.values())
        backup.board.picture?.validate()
        photo = backup.photo?.let(::decodeBackupPhoto)
    }
}

internal fun SharedPreferences.Editor.putAppearance(name: String, value: Any?) {
    when (value) {
        null -> remove(name)
        is Int -> putInt(name, value)
        is String -> putString(name, value)
        else -> error("Unsupported appearance type for $name")
    }
}

@Composable
internal fun rememberAppearanceBackup(
    editor: AppearanceEditor, prefs: SharedPreferences?, previewPrefs: SharedPreferences,
    photo: PreviewPhoto, scene: Int, letterCase: Int, save: (SharedPreferences.Editor.() -> Unit) -> Boolean,
    onRestored: (BoardAppearance, Int, Int) -> Unit,
): AppearanceBackupActions {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val store = remember(app) { AppearanceSlots(app.noBackupFilesDir) }
    val sheet = rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableIntStateOf(0) }
    var slots by remember { mutableStateOf(AppearanceSlots.NUMBERS.map { AppearanceSlot(it) }) }
    var revision by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingImport?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    val ready = prefs != null && progress == null
    fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    fun slotDescription(number: Int) = slots.first { it.number == number }.description

    suspend fun current() = KeyboardBackup(editor.draft, scene, letterCase, photo.backupBytes())

    LaunchedEffect(sheet.value, prefs, revision) {
        loaded = false
        if (sheet.value && prefs != null) {
            try {
                val saved = current()
                slots = withContext(Dispatchers.IO) { store.inspect(saved) }
                loaded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message("无法读取配置槽位")
            }
        }
    }

    fun task(status: String, failure: String, refresh: Boolean = false, work: suspend () -> Unit) {
        if (progress != null) return
        progress = status
        scope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: KeyboardBackup.Unsupported) {
                message("配置含不支持的设置，请检查文件或升级微键")
            } catch (_: OutOfMemoryError) {
                message("图片过大，无法处理配置")
            } catch (_: Exception) {
                message(failure)
            } finally {
                if (refresh) {
                    loaded = false
                    revision++
                }
                progress = null
            }
        }
    }

    suspend fun applySlot(choice: PendingImport) {
        val backup = choice.backup
        val changes = backup.changesSince(checkNotNull(prefs).all)
        // Persist imports before switching. If the IME disconnects, the slot is available to retry.
        if (choice.source != null) withContext(Dispatchers.IO) {
            store.saveEmpty(choice.number, backup, choice.source)
        }
        photo.restore(backup, choice.photo, previewPrefs) {
            changes.isEmpty() || save {
                for ((name, value) in changes) putAppearance(name, value)
            }
        }
        onRestored(backup.board, backup.scene, backup.letterCase)
        message("已应用${slotDescription(choice.number)}")
    }

    // Keep both launchers registered even while the menu is closed or the service reconnects.
    val create = rememberLauncherForActivityResult(remember { CreateDocument("application/zip") }) { uri ->
        if (uri != null) task("正在导出", "导出失败，请检查存储空间或更换位置") {
            checkNotNull(prefs)
            val backup = current()
            withContext(Dispatchers.IO) {
                checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).buffered().use(backup::write)
            }
            message("已导出键盘配置")
        }
    }
    val open = rememberLauncherForActivityResult(remember { OpenDocument() }) { uri ->
        val number = destination
        destination = 0
        if (uri != null && number in AppearanceSlots.NUMBERS) {
            sheet.value = true
            task("正在检查配置", "无法读取配置，请选择完整的微键配置文件") {
                pending = withContext(Dispatchers.IO) {
                    val resolver = app.contentResolver
                    val backup = checkNotNull(resolver.openInputStream(uri)).buffered().use { KeyboardBackup.read(it) }
                    val name = try {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    } catch (_: Exception) { null }
                    PendingImport(number, backup, name ?: "文件导入")
                }
            }
        }
    }
    fun launchPicker(launch: () -> Unit) {
        if (!ready) return
        editor.finish()
        try {
            launch()
        } catch (_: RuntimeException) {
            message("无法打开系统文件选择器")
        }
    }

    val placement = if (LocalConfiguration.current.smallestScreenWidthDp >= 600)
        CouiDialogPlacement.Center else CouiDialogPlacement.Bottom
    val closeExport = { exporting = false }
    Dialog(visible = exporting, onDismissRequest = closeExport, placement = placement,
        title = "导出键盘配置？",
        message = "导出当前外观、键盘底图、自定义图标和预览照片缩略图。请妥善保管 ZIP 文件，导入时无需解压。",
        dismissAction = CouiDialogAction("取消", closeExport),
        confirmAction = CouiDialogAction("选择位置", {
            if (!exporting) return@CouiDialogAction
            closeExport()
            launchPicker {
                val date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                create.launch("微键配置-$date.zip")
            }
        }, enabled = ready, style = CouiDialogActionStyle.Primary))

    LoadingDialog(visible = !sheet.value && progress != null, message = progress ?: "正在处理")
    AppearanceSlotSheet(sheet, slots, ready && loaded, progress, placement,
        onImport = { number ->
            launchPicker {
                destination = number
                open.launch(arrayOf("*/*"))
            }
        },
        onSave = { number ->
            task("正在保存", "保存失败，请检查存储空间和槽位", refresh = true) {
                val backup = current()
                withContext(Dispatchers.IO) { store.saveEmpty(number, backup, "本机保存") }
                message("已保存到${slotDescription(number)}")
            }
        },
        onRename = { slot, name ->
            task("正在重命名", "无法修改槽位名称，请检查存储空间") {
                val saved = withContext(Dispatchers.IO) { store.rename(slot.number, name) }
                slots = slots.map { if (it.number == slot.number) it.copy(name = saved) else it }
            }
        },
        onApply = { slot ->
            task("正在切换", "切换失败，请检查槽位和微键连接", refresh = true) {
                val choice = withContext(Dispatchers.IO) { PendingImport(slot.number, store.load(slot)) }
                if (slots.any { it.matches }) applySlot(choice) else pending = choice
            }
        },
        onClear = { slot ->
            task("正在清空", "无法清空该槽位", refresh = true) {
                withContext(Dispatchers.IO) { store.clear(slot) }
                message("已清空${slot.description}")
            }
        },
    ) {
        val closeImport = { pending = null }
        val importing = pending?.source != null
        val target = pending?.number?.let(::slotDescription).orEmpty()
        Dialog(visible = pending != null, onDismissRequest = closeImport, placement = placement,
            title = if (importing) "导入到${target}并应用？" else "应用${target}？",
            message = "将替换当前键盘外观和预览背景。需要保留时，请先保存到空槽位或导出到文件。",
            dismissAction = CouiDialogAction("取消", closeImport),
            confirmAction = CouiDialogAction(if (importing) "导入并应用" else "应用", {
                val choice = pending ?: return@CouiDialogAction
                closeImport()
                task("正在切换", "应用失败，请检查微键连接和存储空间", refresh = true) { applySlot(choice) }
            }, enabled = ready && loaded, style = CouiDialogActionStyle.Primary))
    }
    return AppearanceBackupActions(ready, export = { exporting = true }, openSlots = {
        editor.finish()
        sheet.value = true
    })
}
