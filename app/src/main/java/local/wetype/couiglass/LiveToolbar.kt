package local.wetype.couiglass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection

internal val LocalToolbar = compositionLocalOf<ToolbarLayout?> { null }

/** Use the same signature-protected, package-scoped query as the status page.
 * Before the first IME window exists, show the last successful reply. This
 * cache belongs to this device, outside the user's appearance backup. */
@Composable
internal fun WithLiveToolbar(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val showing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val cache = remember(context) { context.getSharedPreferences("wetype_coui_toolbar", Context.MODE_PRIVATE) }
    var layout by remember(cache) { mutableStateOf(ToolbarLayout.restore(cache.getString("ids", null))) }
    DisposableEffect(context, focused, showing) {
        var active = true
        if (focused) {
            val request = Intent(KeyboardSettings.STATUS).setPackage("com.tencent.wetype")
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(ToolbarLayout.EXTRA, true)
            val reply = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!active || resultCode <= 0) return
                    val bits = getResultExtras(false)?.getIntArray(ToolbarLayout.EXTRA)
                    val next = ToolbarLayout.read(bits) ?: return
                    if (next != layout) {
                        layout = next
                        cache.edit().putString("ids", next.cacheIds()).apply()
                    }
                }
            }
            try {
                context.sendOrderedBroadcast(request, null, reply, null, 0, null, null)
            } catch (_: SecurityException) {
                // An unavailable keyboard still allows all local customization.
            }
        }
        onDispose { active = false }
    }
    CompositionLocalProvider(LocalToolbar provides layout, content = content)
}

@Composable
internal fun rememberToolbarSlots(page: String): List<PreviewSlot> {
    val row = LocalToolbar.current?.row(page)
    return remember(page, row) { row?.merge(page) ?: BoardPages.slots(page) }
}

@Composable
internal fun toolbarGapEnd(page: String) = LocalToolbar.current?.row(page)?.gapEnd ?: 409

@Composable
internal fun ToolbarOverflow(page: String, render: @Composable (PreviewSlot, ScrollState) -> Unit) {
    val row = LocalToolbar.current?.row(page) ?: return
    if (row.scrolling.isEmpty()) return
    // Mirror the physical order of the IME regardless of the settings app's locale.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val sx = maxWidth / 998
            val sy = maxHeight / 814
            val start = ToolbarRow.START
            val scroll = rememberScrollState()
            Row(Modifier.absoluteOffset(x = sx * start, y = sy * 101)
                .width(sx * (row.scrollEnd - start))
                .horizontalScroll(scroll, reverseScrolling = true),
                horizontalArrangement = Arrangement.spacedBy(sx * ToolbarRow.GAP)) {
                for (slot in row.scrolling) key(slot.id) {
                    Box(Modifier.size(sx * slot.width, sy * slot.height), propagateMinConstraints = true) {
                        render(slot, scroll)
                    }
                }
            }
        }
    }
}
