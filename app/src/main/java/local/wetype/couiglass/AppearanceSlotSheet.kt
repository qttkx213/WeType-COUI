package local.wetype.couiglass

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.InputDialog
import com.itos.coui.dialog.LoadingDialog
import com.itos.coui.icon.Icon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun AppearanceSlotSheet(
    visible: MutableState<Boolean>, slots: List<AppearanceSlot>, enabled: Boolean,
    progress: String?, placement: CouiDialogPlacement,
    onImport: (Int) -> Unit, onSave: (Int) -> Unit,
    onRename: (AppearanceSlot, String) -> Unit,
    onApply: (AppearanceSlot) -> Unit, onClear: (AppearanceSlot) -> Unit,
    confirmation: @Composable () -> Unit,
) {
    val date = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    var clearing by remember { mutableStateOf<AppearanceSlot?>(null) }
    var renaming by remember { mutableStateOf<AppearanceSlot?>(null) }
    val close = { if (progress == null) visible.value = false }
    BottomSheet(
        visible = visible, showDragHandle = true, onDismissRequest = close,
        titleContent = { Text(text = "配置槽位", kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = "完成", enabled = progress == null, onClick = close),
    ) {
        Group(footer = "点名称可改名。切换前可先保存当前配置。\n导入 ZIP 文件无需解压。") {
            for (slot in slots) {
                val first = slot.number == AppearanceSlots.NUMBERS.first
                val last = slot.number == AppearanceSlots.NUMBERS.last
                if (!first) Divider()
                val inset = CouiPageDefaults.contentPadding
                val secondary = CouiTheme.colorScheme.onSurfaceVariant
                // Only the information column opens the name editor. Keep the two
                // destructive / switching actions outside the Item's click target.
                Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Item(
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight +
                            if (first || last) 2.dp else 0.dp),
                        enabled = enabled, onClick = { renaming = slot },
                        contentPadding = PaddingValues(start = CouiPageDefaults.rowPadding,
                            top = inset + if (first) 2.dp else 0.dp, end = 4.dp,
                            bottom = inset + if (last) 2.dp else 0.dp),
                        summary = {
                            val source = when {
                                slot.empty -> "空槽位"
                                slot.unreadable -> "配置无法读取"
                                else -> slot.source
                            }
                            Text(text = if (slot.name.isEmpty()) source else "槽位 ${slot.number} · $source",
                                kind = CouiTextKind.ItemSummary, color = secondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            slot.modified?.let {
                                Text(text = date.format(Instant.ofEpochMilli(it)), kind = CouiTextKind.ItemSummary,
                                    color = secondary)
                            }
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Modifier.weight(1f, fill = false), text = slot.title, kind = CouiTextKind.ItemTitle,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Modifier.padding(start = 6.dp).size(16.dp),
                                painterResource(R.drawable.ic_slot_rename), "重命名", tint = secondary)
                        }
                    }
                    if (slot.empty) {
                        EditorAction("导入") { if (enabled) onImport(slot.number) }
                        EditorAction("保存当前") { if (enabled) onSave(slot.number) }
                    } else {
                        if (slot.matches) {
                            Text(Modifier.padding(horizontal = 12.dp), text = "当前",
                                color = CouiTheme.colorScheme.controlAccent, kind = CouiTextKind.ItemValue)
                        } else if (!slot.unreadable) {
                            EditorAction("应用") { if (enabled) onApply(slot) }
                        }
                        EditorAction("清空") { if (enabled) clearing = slot }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        renaming?.let { slot ->
            RenameSlotDialog(slot, enabled, placement, dismiss = { renaming = null }) { name ->
                if (renaming == slot) {
                    renaming = null
                    onRename(slot, name)
                }
            }
        }
        // Nested COUI dialogs use the sheet window as their backdrop.
        val cancel = { clearing = null }
        Dialog(visible = clearing != null, onDismissRequest = cancel, placement = placement,
            title = "清空${clearing?.description.orEmpty()}？",
            message = "槽位名称、当前外观和原配置文件都会保留。",
            dismissAction = CouiDialogAction("取消", cancel),
            confirmAction = CouiDialogAction("清空", {
                val slot = clearing ?: return@CouiDialogAction
                cancel()
                onClear(slot)
            }, enabled = enabled))
        confirmation()
        LoadingDialog(visible = progress != null, message = progress ?: "正在处理")
    }
}

@Composable
private fun RenameSlotDialog(slot: AppearanceSlot, enabled: Boolean, placement: CouiDialogPlacement,
    dismiss: () -> Unit, save: (String) -> Unit,
) {
    val state = rememberTextFieldState(initialText = slot.name)
    val text = state.text.toString().trim()
    val name = AppearanceSlots.cleanName(text)
    val count = text.codePointCount(0, text.length)
    InputDialog(
        state = state, placement = placement, onDismissRequest = dismiss,
        title = "重命名槽位 ${slot.number}",
        message = "留空可恢复默认名称。清空配置时会保留名称。",
        placeholder = "槽位 ${slot.number}",
        counter = "$count/${AppearanceSlots.MAX_NAME}", counterIsError = name == null,
        dismissAction = CouiDialogAction("取消", dismiss),
        confirmAction = CouiDialogAction("保存", { if (name != null) save(name) },
            enabled = enabled && name != null && name != slot.name, style = CouiDialogActionStyle.Primary),
    )
}
