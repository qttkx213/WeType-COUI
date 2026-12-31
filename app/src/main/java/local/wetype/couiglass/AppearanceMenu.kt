package local.wetype.couiglass

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiToolbarFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarButton

private enum class Choice {
    BACKGROUND, PHOTO, MOUNTAINS, SUNSET, PAPER, THEME, FOLLOW, LIGHT, DARK, BACKUP, EXPORT, IMPORT
}

@Composable
internal fun AppearanceMenu(
    photo: PreviewPhoto, scene: Int, theme: Int, chooseScene: (Int) -> Unit, chooseTheme: (Int) -> Unit,
    backup: AppearanceBackupActions,
) {
    var expanded by remember { mutableStateOf(false) }
    val hasPhoto = photo.bitmap != null
    val items = remember(hasPhoto, scene, theme, backup.enabled) {
        listOf(
            CouiMenuItem(Choice.BACKGROUND, "换背景", children = listOf(
                CouiMenuItem(Choice.PHOTO, "从相册选择", selected = hasPhoto),
                CouiMenuItem(Choice.MOUNTAINS, "青山", selected = !hasPhoto && scene == 2, dividerBefore = true),
                CouiMenuItem(Choice.SUNSET, "落日", selected = !hasPhoto && scene == 1),
                CouiMenuItem(Choice.PAPER, "纸纹", selected = !hasPhoto && scene == 0),
            )),
            CouiMenuItem(Choice.THEME, "键盘深浅色", children = listOf(
                CouiMenuItem(Choice.FOLLOW, "跟随输入法", selected = theme == 0),
                CouiMenuItem(Choice.LIGHT, "浅色", selected = theme == 1),
                CouiMenuItem(Choice.DARK, "深色", selected = theme == 2),
            )),
            CouiMenuItem(Choice.BACKUP, "导入与导出", enabled = backup.enabled, dividerBefore = true, children = listOf(
                CouiMenuItem(Choice.EXPORT, "导出键盘配置"),
                CouiMenuItem(Choice.IMPORT, "导入与切换配置"),
            )),
        )
    }
    fun preset(index: Int) {
        if (photo.bitmap != null) photo.clear()
        chooseScene(index)
    }
    // COUI positions toolbar menus against the enclosing button, independent of touch position.
    Box {
        val open = { expanded = true }
        val icon: @Composable () -> Unit = {
            Icon(Modifier.size(24.dp), painterResource(R.drawable.ic_more_vertical), "更多选项")
        }
        if (Build.VERSION.SDK_INT >= 34) {
            TopAppBarButton(onClick = open) { icon() }
        } else {
            val source = remember { MutableInteractionSource() }
            Box(Modifier.size(48.dp).clip(CircleShape)
                .couiToolbarFeedback(CouiTheme.isDark, source, enabled = true, pressFeedback = true)
                .clickable(source, indication = null, role = Role.Button, onClick = open),
                contentAlignment = Alignment.Center) { icon() }
        }
        Menu(
            expanded = expanded, onDismissRequest = { expanded = false },
            items = items, showSelectionCheckmark = true, offset = DpOffset(0.dp, 4.dp),
            onItemClick = { item ->
                expanded = false
                when (item.value) {
                    Choice.PHOTO -> photo.pick()
                    Choice.MOUNTAINS -> preset(2)
                    Choice.SUNSET -> preset(1)
                    Choice.PAPER -> preset(0)
                    Choice.FOLLOW -> chooseTheme(0)
                    Choice.LIGHT -> chooseTheme(1)
                    Choice.DARK -> chooseTheme(2)
                    Choice.EXPORT -> backup.export()
                    Choice.IMPORT -> backup.openSlots()
                    Choice.BACKGROUND, Choice.THEME, Choice.BACKUP -> Unit
                }
            },
        )
    }
}
