package local.wetype.couiglass

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.layout.*
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val WETYPE = "com.tencent.wetype"
private const val PROJECT = "https://github.com/qttkx213/WeType-COUI"

// LSPosed 只保留一个监听器，不能让它持有 Activity。
private object Framework : XposedServiceHelper.OnServiceListener {
    private val main = Handler(Looper.getMainLooper())
    var service by mutableStateOf<XposedService?>(null)
        private set

    init { XposedServiceHelper.registerListener(this) }
    override fun onServiceBind(next: XposedService) { main.post { service = next } }
    override fun onServiceDied(dead: XposedService) { main.post { if (service === dead) service = null } }
}

class ModuleSettings : ComponentActivity() {
    private var prefs by mutableStateOf<SharedPreferences?>(null)
    private var frameworkName by mutableStateOf("")
    private var frameworkVersion by mutableStateOf("")
    private var device by mutableStateOf<DeviceInfo?>(null)
    private var scoped by mutableStateOf<Boolean?>(null)
    private var wetype by mutableStateOf("")
    private var wetypeUid = -1
    private var letterCase by mutableIntStateOf(KeyboardSettings.FOLLOW_SHIFT)
    private var blockUpdates by mutableStateOf(HotUpdateBlocker.DEFAULT_ENABLED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val service = Framework.service
            LaunchedEffect(service) { connect(service) }
            LaunchedEffect(Unit) { device = withContext(Dispatchers.IO) { DeviceInfo.read() } }
            CouiTheme {
                ProvideCouiMenuBackdrop(isolateContent = false) { source ->
                    Box(Modifier.fillMaxSize().then(source)) { Pages() }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        wetypeUid = -1
        wetype = try {
            val info = packageManager.getPackageInfo(WETYPE, 0)
            wetypeUid = info.applicationInfo?.uid ?: -1
            info.versionName?.takeIf { it.isNotBlank() }?.let { "$it (${info.longVersionCode})" } ?: info.longVersionCode.toString()
        } catch (_: PackageManager.NameNotFoundException) { "" }
        connect(Framework.service)
    }

    private fun connect(service: XposedService?) {
        prefs = null
        frameworkName = ""
        frameworkVersion = ""
        scoped = null
        if (service == null) return
        try {
            frameworkName = service.frameworkName.orEmpty()
            frameworkVersion = service.frameworkVersion.orEmpty()
            scoped = WETYPE in service.scope
            if (service.frameworkProperties and XposedService.PROP_CAP_REMOTE == 0L) return
            val store = service.getRemotePreferences(HotUpdateBlocker.GROUP)
            letterCase = store.getInt(KeyboardSettings.LETTER_CASE, KeyboardSettings.FOLLOW_SHIFT)
            blockUpdates = store.getBoolean(HotUpdateBlocker.KEY, HotUpdateBlocker.DEFAULT_ENABLED)
            prefs = store
        } catch (_: RuntimeException) {
            // 框架断开时保持只读，下次绑定时重新读取。
            prefs = null
        }
    }

    private fun save(change: SharedPreferences.Editor.() -> Unit): Boolean {
        val saved = try { prefs?.edit()?.apply(change)?.commit() == true } catch (_: RuntimeException) { false }
        if (!saved) toast(R.string.hot_update_save_failed)
        return saved
    }

    private suspend fun keyboardStatus(service: XposedService): KeyboardRuntime {
        // API 102 can distinguish a replaced APK even when beta builds share a version code.
        val target = withContext(Dispatchers.IO) {
            try {
                if (service.apiVersion >= XposedService.API_102) service.runningTargets.firstOrNull {
                    it.processName == "$WETYPE:hld" && it.uid == wetypeUid
                } else null
            } catch (_: RuntimeException) { null }
        }
        val reply = withTimeoutOrNull(1200L) {
            suspendCancellableCoroutine { continuation ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        continuation.resume(KeyboardRuntime.fromReply(resultCode, resultData,
                            getResultExtras(false)?.getBoolean(HotUpdateBlocker.KEY), blockUpdates,
                            target?.pid == resultCode && target.state != HookedTarget.State.UP_TO_DATE))
                    }
                }
                try {
                    sendOrderedBroadcast(keyboardIntent(KeyboardSettings.STATUS), null, receiver, null, 0, null, null)
                } catch (_: SecurityException) {
                    continuation.resume(KeyboardRuntime(RuntimeStatus.UNKNOWN))
                }
            }
        }
        if (reply != null && reply.pid > 0) return reply
        return if (target?.state == HookedTarget.State.STALE) KeyboardRuntime(RuntimeStatus.STALE, target.pid)
            else KeyboardRuntime(if (target == null) RuntimeStatus.WAITING else RuntimeStatus.UNKNOWN)
    }

    private fun keyboardIntent(action: String) = Intent(action).setPackage(WETYPE)
        .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)

    private suspend fun restartKeyboard(service: XposedService, previous: Int): KeyboardRuntime {
        try {
            sendBroadcast(keyboardIntent(KeyboardSettings.RESTART).putExtra("pid", previous))
        } catch (_: SecurityException) {
            return KeyboardRuntime(RuntimeStatus.UNKNOWN)
        }
        return withTimeoutOrNull(8000) {
            var next: KeyboardRuntime
            do {
                delay(350)
                next = keyboardStatus(service)
            } while (!next.restarted(previous))
            next
        } ?: KeyboardRuntime(RuntimeStatus.UNKNOWN)
    }

    private fun toast(message: Int) = Toast.makeText(this, message,
        if (message == R.string.restarted) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()

    @Composable private fun Pages() {
        val items = listOf(
            destination(R.string.home, R.drawable.ic_home_outline, R.drawable.ic_home_filled),
            destination(R.string.features, R.drawable.ic_features_outline, R.drawable.ic_features_filled),
            destination(R.string.about, R.drawable.ic_about_outline, R.drawable.ic_about_filled),
        )
        val pager = rememberPagerState { items.size }
        val scope = rememberCoroutineScope()
        val select: (Int) -> Unit = { index ->
            if (index != pager.targetPage) scope.launch {
                pager.animateScrollToPage(index, animationSpec = tween(300))
            }
        }
        val scrolls = List(items.size) { rememberScrollState() }
        val headers = List(items.size) { CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrolls[it]) }
        // A tap from Home to About must not build and tear down the Features header mid-flight.
        val current = pager.targetPage
        val ready = Framework.service != null && scoped == true && prefs != null && wetype.isNotEmpty()
        val service = Framework.service
        var runtime by remember(service, ready, blockUpdates) { mutableStateOf(KeyboardRuntime()) }
        var restarting by remember { mutableStateOf(false) }
        LaunchedEffect(service, ready, current, restarting, blockUpdates) {
            if (service == null || !ready || current != 0 || restarting) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    runtime = keyboardStatus(service)
                    delay(3000)
                }
            }
        }
        val restart: (() -> Unit)? = if (ready && !restarting && runtime.canRestart && service != null) {
            {
                if (!restarting) {
                    restarting = true
                    val previous = runtime.pid
                    scope.launch {
                        try {
                            runtime = restartKeyboard(service, previous)
                            toast(if (runtime.restarted(previous)) R.string.restarted else R.string.restart_failed)
                        } finally {
                            restarting = false
                        }
                    }
                }
            }
        } else null
        Scaffold(
            modifier = Modifier.nestedScroll(headers[current].nestedScrollConnection),
            topBar = {
                LargeTopAppBar(
                    title = {
                        val title = if (current == 0) stringResource(R.string.module_name) else items[current].title
                        BasicText(title, style = LocalCouiTextStyle.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    scrollBehavior = headers[current],
                )
            },
            bottomBar = {
                if (Build.VERSION.SDK_INT >= 34) {
                    NavigationBar(items = items, selectedIndex = pager.targetPage, onSelection = select)
                } else {
                    // The floating bar requires API 34. Keep the same three destinations without a selection lens.
                    Row(Modifier.fillMaxWidth().background(CouiTheme.colorScheme.card).navigationBarsPadding()
                        .selectableGroup()) {
                        items.forEachIndexed { index, item ->
                            val active = index == pager.targetPage
                            val tint = if (active) CouiTheme.colorScheme.onSurface else CouiTheme.colorScheme.onSurfaceVariant
                            Column(Modifier.weight(1f).selectable(active, role = Role.Tab) { select(index) }
                                .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(imageVector = if (active) item.selectedIcon else item.icon, contentDescription = null, tint = tint)
                                Text(text = item.title, kind = CouiTextKind.GroupTitle, color = tint)
                            }
                        }
                    }
                }
            },
        ) { padding ->
            // Three short pages: keep their layouts mounted instead of inflating cards and vectors on every tap.
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.Top,
                beyondViewportPageCount = items.lastIndex) { page ->
                val header = headers[page].state
                val density = LocalDensity.current
                val insets = remember(header, padding, density) { header.contentPadding(padding, density) }
                Column(Modifier.fillMaxSize().graphicsLayer().consumeWindowInsets(padding).couiVerticalScroll(scrolls[page])
                    .padding(insets).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (page) {
                        0 -> Home(if (restarting) RuntimeStatus.RESTARTING else runtime.status, restart)
                        1 -> Features()
                        2 -> About()
                    }
                }
            }
        }
    }

    @Composable private fun Home(runtime: RuntimeStatus, restart: (() -> Unit)?) {
        val unknown = stringResource(R.string.unknown)
        val (status, description) = when {
            Framework.service == null -> R.string.disconnected to R.string.hot_update_need_framework
            scoped == null -> R.string.status_unknown to R.string.check_connection
            wetype.isEmpty() -> R.string.wetype_missing to R.string.check_wetype
            scoped == false -> R.string.scope_missing to R.string.needs_scope
            prefs == null -> R.string.settings_unavailable to R.string.check_connection
            runtime == RuntimeStatus.RESTARTING -> R.string.restarting to R.string.restarting_detail
            runtime == RuntimeStatus.WORKING -> R.string.working to R.string.working_detail
            runtime == RuntimeStatus.STALE -> R.string.restart_needed to R.string.restart_needed_detail
            runtime == RuntimeStatus.WAITING -> R.string.waiting to R.string.waiting_detail
            runtime == RuntimeStatus.UNKNOWN -> R.string.unverified to R.string.unverified_detail
            else -> R.string.checking to R.string.scope_ready
        }
        Group {
            Info(if (status == R.string.working) R.drawable.ic_status_ok else R.drawable.ic_status_notice,
                stringResource(status), stringResource(description), status = true, onClick = restart) {
                if (frameworkName.isNotBlank() && Framework.service != null) {
                    val colors = CouiTheme.colorScheme
                    BasicText(frameworkName,
                        Modifier.padding(start = 10.dp).widthIn(max = 100.dp).clip(RoundedCornerShape(6.dp))
                            .background(colors.controlAccent).padding(horizontal = 7.dp, vertical = 3.dp),
                        style = CouiTheme.typography.label.copy(color = colors.onAccent, fontWeight = FontWeight.Medium),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Group {
            Info(R.drawable.ic_branch, stringResource(R.string.module_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Divider()
            Info(R.drawable.ic_keyboard_info, stringResource(R.string.wetype), wetype.ifBlank { stringResource(R.string.not_installed) })
            Divider()
            val framework = listOf(frameworkName, frameworkVersion.ifBlank { unknown }).filter { it.isNotBlank() }.joinToString("  ")
            Info(R.drawable.ic_framework, stringResource(R.string.framework_version),
                if (Framework.service == null) stringResource(R.string.disconnected) else framework)
        }
        Group {
            Info(R.drawable.ic_device, stringResource(R.string.model), device?.model.orEmpty().ifBlank { unknown })
            Divider()
            Info(R.drawable.ic_color_os, "ColorOS", device?.colorOS.orEmpty().ifBlank { unknown })
            Divider()
            Info(R.drawable.ic_android_info, "Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            Divider()
            Info(R.drawable.ic_security, stringResource(R.string.security_patch), Build.VERSION.SECURITY_PATCH.ifBlank { unknown })
        }
    }

    @Composable private fun Features() {
        val options = stringArrayResource(R.array.letter_choices)
        val enabled = Framework.service != null && prefs != null && scoped == true
        var choosing by remember { mutableStateOf(false) }
        val anchor = rememberCouiMenuAnchor()
        val source = remember { MutableInteractionSource() }
        val active = letterCase.takeIf { it in options.indices } ?: KeyboardSettings.FOLLOW_SHIFT
        Group(title = stringResource(R.string.keyboard), footer = stringResource(R.string.letter_summary)) {
            Box {
                Item(Modifier.couiMenuAnchor(anchor)
                    .couiButtonFeedback(CouiTheme.isDark, source, enabled, list = true, hoverLocked = choosing)
                    .clickable(source, null, enabled, role = Role.Button) { anchor.open { choosing = true } },
                    enabled = enabled, trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Value(options[active])
                            Icon(Modifier.padding(start = 4.dp).size(14.dp, 24.dp), painterResource(R.drawable.ic_popup),
                                null, tint = CouiTheme.colorScheme.onSurfaceVariant)
                        }
                    }) { Label(stringResource(R.string.letter_case)) }
                Menu(expanded = choosing && enabled, onDismissRequest = { choosing = false }, anchor = anchor,
                    items = listOf(KeyboardSettings.UPPER, KeyboardSettings.FOLLOW_SHIFT, KeyboardSettings.LOWER).map { id ->
                        val icon = when (id) {
                            KeyboardSettings.UPPER -> R.drawable.ic_upper
                            KeyboardSettings.LOWER -> R.drawable.ic_lower
                            else -> R.drawable.ic_shift
                        }
                        CouiMenuItem(id, options[id], icon = ImageVector.vectorResource(icon), selected = id == active)
                    },
                    onItemClick = { item ->
                        choosing = false
                        if (enabled && item.value != active && save { putInt(KeyboardSettings.LETTER_CASE, item.value) }) {
                            letterCase = item.value
                        }
                    })
            }
        }
        Group(title = stringResource(R.string.updates), footer = stringResource(if (enabled)
            R.string.hot_update_restart else R.string.hot_update_need_framework)) {
            Item(Modifier.toggleable(blockUpdates, enabled = enabled, role = Role.Switch) {
                if (save { putBoolean(HotUpdateBlocker.KEY, it) }) blockUpdates = it
            }, enabled = enabled, summary = {
                Text(text = stringResource(R.string.hot_update_summary), kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
            }, trailing = {
                Switch(modifier = Modifier.padding(start = 12.dp), checked = blockUpdates,
                    enabled = enabled, onCheckedChange = null)
            }) {
                Label(stringResource(R.string.hot_update_switch))
            }
        }
    }

    @Composable private fun About() {
        Spacer(Modifier.height(24.dp))
        Logo(80)
        Spacer(Modifier.height(12.dp))
        Label(stringResource(R.string.module_name), CouiTextKind.TopBar)
        Value("v${BuildConfig.VERSION_NAME}")
        Group {
            Link(stringResource(R.string.developer), "qttkx213", "https://github.com/qttkx213")
            Divider()
            Link(stringResource(R.string.source), "GitHub", PROJECT)
            Divider()
            Link(stringResource(R.string.license), "MPL 2.0", "$PROJECT/blob/main/LICENSE")
        }
        Group(title = stringResource(R.string.thanks)) {
            Link("COUI-Kit", "ItosEO", "https://github.com/ItosEO/COUI-Kit")
            Divider()
            Link("libxposed", "API · Service", "https://github.com/libxposed")
            Divider()
            Link("mos-input-glass", "superboyyy", "https://github.com/superboyyy/mos-input-glass")
            Divider()
            Link("coui", "suqi8", "https://github.com/suqi8/coui")
            Divider()
            Link(stringResource(R.string.notices), "", "$PROJECT/blob/main/NOTICE.md")
        }
    }

    @Composable private fun Link(label: String, value: String, url: String) {
        Item(onClick = {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            catch (_: ActivityNotFoundException) { toast(R.string.no_browser) }
        }, trailing = { Value("$value  ↗") }) { Label(label) }
    }
}

@Composable private fun destination(title: Int, outline: Int, filled: Int) = CouiNavigationItem(
    stringResource(title), ImageVector.vectorResource(outline), ImageVector.vectorResource(filled))

@Composable private fun Logo(size: Int = 56) {
    Box(Modifier.size(size.dp).clip(CouiPageDefaults.shape).background(colorResource(R.color.launcher_blue)),
        contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_glow), null, Modifier.requiredSize((size * 1.35f).dp))
    }
}

@Composable private fun Info(icon: Int, label: String, value: String, status: Boolean = false, onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {}) {
    val colors = CouiTheme.colorScheme
    Item(Modifier.semantics(mergeDescendants = true) {}, onClick = onClick,
        icon = { Icon(Modifier.size(24.dp), painterResource(icon), null, tint = colors.onSurface) },
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = if (status) 14.dp else 10.dp),
        summary = {
            BasicText(value, style = CouiTheme.typography.body.copy(fontSize = 14.sp, lineHeight = 20.sp,
                color = colors.onSurfaceVariant))
        }, trailing = trailing) {
        BasicText(label, style = CouiTheme.typography.body.copy(fontSize = 17.sp, lineHeight = 23.sp,
            fontWeight = if (status) FontWeight.SemiBold else FontWeight.Medium, color = colors.onSurface))
    }
}

@Composable private fun Label(label: String, kind: CouiTextKind = CouiTextKind.ItemTitle) =
    Text(text = label, kind = kind)

@Composable private fun Value(value: String) = Text(text = value, kind = CouiTextKind.ItemValue,
    color = CouiTheme.colorScheme.onSurfaceVariant)
