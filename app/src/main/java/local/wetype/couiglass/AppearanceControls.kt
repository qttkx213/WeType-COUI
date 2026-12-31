package local.wetype.couiglass

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.InputDialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

@Composable
internal fun KeyGeometryOptions(editor: AppearanceEditor, id: String) {
    val geometry = editor.draft.key(id).geometry
    fun change(next: KeyGeometry) {
        val board = editor.draft
        editor.draft = board.update(id, board.key(id).copy(geometry = next))
    }
    @Composable fun Control(title: String, value: Int, offset: Boolean = false, update: (Int) -> KeyGeometry) {
        PercentControl(title, value, if (offset) KeyGeometry.OFFSET else KeyGeometry.EDGE,
            { change(update(it)) }, editor::finish) {
            change(update(if (offset) 0 else 100))
            editor.finish()
        }
    }
    // Keep even the last offset controls next to the live keyboard on a phone.
    @Composable fun PairRow(first: @Composable () -> Unit, second: @Composable () -> Unit) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) { first() }
            Column(Modifier.weight(1f)) { second() }
        }
    }
    Group(footer = "偏移按原键宽高计算。X 轴正值向右，Y 轴正值向下。") {
        PairRow({ Control("左侧宽度", geometry.left) { geometry.copy(left = it) } },
            { Control("右侧宽度", geometry.right) { geometry.copy(right = it) } })
        Divider()
        PairRow({ Control("上侧高度", geometry.top) { geometry.copy(top = it) } },
            { Control("下侧高度", geometry.bottom) { geometry.copy(bottom = it) } })
        Divider()
        PairRow({ Control("X 轴偏移", geometry.x, true) { geometry.copy(x = it) } },
            { Control("Y 轴偏移", geometry.y, true) { geometry.copy(y = it) } })
    }
}

@Composable
internal fun PercentControl(
    title: String, value: Int, range: IntRange, onChange: (Int) -> Unit, onFinish: () -> Unit,
    onReset: () -> Unit,
) {
    NumberEntry(title, value, range, "%", onReset = onReset, onConfirm = {
        onChange(it)
        onFinish()
    }) { edit ->
        Item(onClick = edit, trailing = {
            Text(text = "$value%", kind = CouiTextKind.ItemValue, color = CouiTheme.colorScheme.onSurfaceVariant)
        }) { Text(text = title, kind = CouiTextKind.ItemTitle) }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.rowPadding)
        .padding(bottom = 8.dp).sliderGestures()) {
        Slider(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            value = value.toFloat(), valueRange = range.first.toFloat()..range.last.toFloat(),
            // COUI treats a rounded continuous value as an external edit and cancels the drag.
            steps = (range.last - range.first - 1).coerceAtLeast(0), showTickMarks = false,
            onValueChange = { onChange(it.roundToInt().coerceIn(range)) },
            onValueChangeFinished = onFinish,
        )
    }
}

// Main pass runs from the COUI slider outwards. Keep leftover movement out of the page scroll.
private fun Modifier.sliderGestures(pressed: MutableState<Boolean>? = null) = pointerInput(pressed) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pressed?.value = true
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Main)
                event.changes.forEach { if (it.previousPressed && it.pressed) it.consume() }
            } while (event.changes.any { it.pressed })
        } finally {
            pressed?.value = false
        }
    }
}

private object DigitsOnly : InputTransformation {
    override val keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    override fun TextFieldBuffer.transformInput() {
        if (asCharSequence().any { it !in '0'..'9' }) revertAllChanges()
    }
}

private object SignedDigits : InputTransformation {
    // Android's unsigned Number keyboard can omit the minus key.
    override val keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
    override fun TextFieldBuffer.transformInput() {
        val text = asCharSequence()
        if (text.indices.any { text[it] !in '0'..'9' && (it != 0 || text[it] != '-') }) revertAllChanges()
    }
}

private class NumberRequest(
    val title: String, value: Int, private val range: IntRange, unit: String,
    val reset: () -> Unit, val confirm: (Int) -> Unit,
) {
    val draft = TextFieldState(value.toString())
    val hint = "${range.first}$unit – ${range.last}$unit"
    val input: InputTransformation = if (range.first < 0) SignedDigits else DigitsOnly
    fun number() = draft.text.toString().toIntOrNull()?.takeIf { it in range }
}

private val LocalNumberDialog = staticCompositionLocalOf<MutableState<NumberRequest?>> {
    error("AppearanceNumberDialogs is missing")
}

@Composable
internal fun AppearanceNumberDialogs(content: @Composable () -> Unit) {
    val active = remember { mutableStateOf<NumberRequest?>(null) }
    CompositionLocalProvider(LocalNumberDialog provides active, content = content)
    val request = active.value ?: return
    // COUI's plain window uses system animations and ADJUST_RESIZE. No live blur during IME motion.
    InputDialog(
        title = request.title, message = request.hint, state = request.draft, inputTransformation = request.input,
        onDismissRequest = { active.value = null },
        dismissAction = CouiDialogAction("恢复默认", {
            if (active.value == request) {
                active.value = null
                request.reset()
            }
        }),
        confirmAction = CouiDialogAction("确定", {
            if (active.value == request) request.number()?.let {
                active.value = null
                request.confirm(it)
            }
        }, enabled = request.number() != null, style = CouiDialogActionStyle.Primary),
    )
}

@Composable
private fun NumberEntry(
    title: String, value: Int, range: IntRange, suffix: String = "",
    onReset: () -> Unit, onConfirm: (Int) -> Unit, content: @Composable (edit: () -> Unit) -> Unit,
) {
    val active = LocalNumberDialog.current
    val reset by rememberUpdatedState(onReset)
    val confirm by rememberUpdatedState(onConfirm)
    content {
        active.value = NumberRequest(title, value, range, suffix, { reset() }, { confirm(it) })
    }
}

@Composable
internal fun ColorControl(
    title: String, enabled: Boolean, rgb: Int, onEnable: (Boolean) -> Unit,
    onChange: (Int) -> Unit, onFinish: () -> Unit, defaultRgb: Int,
) {
    val color = rgb or 0xff000000.toInt()
    val source = remember { MutableInteractionSource() }
    Group {
        Item(Modifier.couiButtonFeedback(CouiTheme.isDark, source, list = true)
            .toggleable(value = enabled, interactionSource = source, indication = null,
                role = Role.Switch, onValueChange = onEnable), trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (enabled) Box(Modifier.size(20.dp).background(Color(color), CircleShape)
                    .border(1.dp, CouiTheme.colorScheme.outlineVariant, CircleShape))
                Switch(checked = enabled, interactionSource = source, onCheckedChange = null,
                    onDragCheckedChange = onEnable)
            }
        }) { Text(text = title, kind = CouiTextKind.ItemTitle) }
    }
    if (enabled) Group { ColorPalette(title, color, onChange, onFinish, defaultRgb) }
}

@Composable
internal fun ColorPalette(title: String, rgb: Int, onChange: (Int) -> Unit, onFinish: () -> Unit, defaultRgb: Int) {
    val color = rgb or 0xff000000.toInt()
    Column(Modifier.padding(CouiPageDefaults.rowPadding)) {
        Palette(title, color, onChange, onFinish)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val dark = CouiTheme.isDark
            "RGB".forEachIndexed { index, letter ->
                val shift = (2 - index) * 8
                val channel = (color ushr shift) and 255
                val tint = when (letter) {
                    'R' -> if (dark) CouiColor.Night.RED else CouiColor.Day.RED
                    'G' -> if (dark) CouiColor.Night.GREEN else CouiColor.Day.GREEN
                    else -> if (dark) CouiColor.Night.BLUE else CouiColor.Day.BLUE
                }
                // A local function reference can be memoized independently of its captured
                // RGB. Bind the current swatch and callbacks explicitly for each channel.
                val setChannel = remember(color, shift, onChange, onFinish) {
                    { value: Int ->
                        onChange(replaceChannel(color, shift, value))
                        onFinish()
                    }
                }
                NumberEntry("$title · $letter", channel, 0..255,
                    onReset = { setChannel((defaultRgb ushr shift) and 255) },
                    onConfirm = setChannel) { edit ->
                    Button(Modifier.weight(1f), onClick = edit, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Box(Modifier.size(8.dp).background(tint, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(text = "$letter  $channel", kind = CouiTextKind.ItemValue, maxLines = 1)
                    }
                }
            }
        }
    }
}

internal fun replaceChannel(argb: Int, shift: Int, value: Int): Int =
    (argb and (255 shl shift).inv()) or (value.coerceIn(0, 255) shl shift)

internal data class PaletteHsv(val hue: Float, val saturation: Float, val brightness: Float) {
    val rgb = Color.hsv(hue, saturation, brightness).toArgb()

    // Achromatic RGB has no hue. Black also loses saturation. Both reds are valid slider positions.
    fun withChannels(h: Float, s: Float, v: Float): PaletteHsv = PaletteHsv(
        when {
            s == 0f -> hue
            h == 0f && hue > 180f -> 360f
            else -> h
        },
        if (v == 0f) saturation else s,
        v,
    )
}

internal fun paletteCursor(color: Int, previous: PaletteHsv? = null): PaletteHsv {
    // Feed the slider's exact float back to COUI. Even a small 8-bit RGB round trip cancels its drag.
    if (previous != null && previous.rgb == color) return previous
    val (h, s, v) = FloatArray(3).also { AndroidColor.colorToHSV(color, it) }
    return previous?.withChannels(h, s, v) ?: PaletteHsv(h, s, v)
}

// RGB cannot recover the hue of grey or the saturation of black after a lazy row leaves the screen.
private val paletteSaver = listSaver<PaletteHsv, Float>(
    save = { listOf(it.hue, it.saturation, it.brightness) }, restore = { PaletteHsv(it[0], it[1], it[2]) },
)

@Composable
private fun Palette(title: String, color: Int, onChange: (Int) -> Unit, onFinish: () -> Unit) {
    var cursor by rememberSaveable(title, stateSaver = paletteSaver) { mutableStateOf(paletteCursor(color)) }
    val hsv = paletteCursor(color, cursor)
    SideEffect { cursor = hsv }
    fun change(next: PaletteHsv) {
        val previous = cursor.rgb
        cursor = next
        if (next.rgb != previous) onChange(next.rgb)
    }
    val pureHue = Color.hsv(hsv.hue, 1f, 1f)
    val shade = remember { Brush.verticalGradient(listOf(Color.Transparent, Color.Black)) }
    // Antialias the final color only once. Layering rounded gradients exposed a pale fringe at black.
    val palette = remember(pureHue) {
        Brush.composite(Brush.horizontalGradient(listOf(Color.White, pureHue)), shade, BlendMode.SrcOver)
    }
    Canvas(Modifier.fillMaxWidth().height(144.dp).paletteInput("$title · 饱和度与明度", onFinish) { x, y ->
        change(cursor.copy(saturation = x, brightness = 1f - y))
    }) {
        drawRoundRect(palette, cornerRadius = CornerRadius(12.dp.toPx()))
        marker(Offset(hsv.saturation * size.width, (1f - hsv.brightness) * size.height), Color(color))
    }
    HueSlider("$title · 色相", hsv.hue, { change(cursor.copy(hue = it)) }, onFinish)
}

@Composable
private fun HueSlider(title: String, hue: Float, onChange: (Float) -> Unit, onFinish: () -> Unit) {
    val pressed = remember { mutableStateOf(false) }
    val expansion = animateFloatAsState(
        if (pressed.value) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 158f),
        label = "Hue slider press",
    )
    val touch = rememberCouiTouchMotion(expanded = true)
    val current = rememberUpdatedState(hue)
    Box(Modifier.fillMaxWidth().sliderGestures(pressed)) {
        Slider(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title }
                .couiTouchMotion(touch, expanded = true)
                .spectrumTrack(current, expansion, touch.translationX),
            value = hue, valueRange = 0f..360f,
            onValueChange = onChange, onValueChangeFinished = onFinish,
        )
    }
}

// COUI 17.0.2 maps values between thumb centers 14 dp from each end. Keep that mapping
// independent of the pressed height; only the rounded caps grow outside those centers.
internal class HueTrack(val width: Float, density: Float, rtl: Boolean, padding: Float) {
    private val inset = minOf(14f * density, width / 2f)
    val start = if (rtl) width - inset else inset
    val end = width - start
    val span = width - 2f * inset
    private val maxTravel = (padding - 2f * density).coerceAtLeast(0f)
    fun thumb(hue: Float) = start + (end - start) * (hue / 360f).coerceIn(0f, 1f)
    fun travel(offset: Float) = offset.coerceIn(-maxTravel, maxTravel)
}

// A spectrum has no filled/unfilled portions. Let Slider own input, inertia, haptics and
// accessibility, replacing only its paint pass. A bounded offscreen filter would cut off
// the moving caps and would also tint the stock progress glitter and spotlight.
private fun Modifier.spectrumTrack(
    hue: State<Float>, press: State<Float>, offset: State<Float>,
) = drawWithCache {
    val track = HueTrack(size.width, density, layoutDirection == LayoutDirection.Rtl,
        CouiPageDefaults.rowPadding.toPx())
    val spectrum = Brush.horizontalGradient(List(7) { Color.hsv(it * 60f, 1f, 1f) },
        startX = track.start, endX = track.end)
    val path = Path()
    var lastHeight = 0f
    onDrawWithContent {
        if (track.span <= 0f) return@onDrawWithContent
        val amount = press.value.coerceIn(0f, 1f)
        val height = ((20f + 8f * amount) * density).roundToInt().toFloat()
        if (height != lastHeight) {
            val extent = Size(track.span + height, height)
            path.reset()
            path.addOutline(CouiCapsuleShape.createOutline(extent, layoutDirection, this))
            path.translate(center - Offset(extent.width / 2f, extent.height / 2f))
            lastHeight = height
        }
        translate(left = track.travel(offset.value)) {
            drawPath(path, spectrum)
            val value = hue.value
            marker(Offset(track.thumb(value), center.y), Color.hsv(value, 1f, 1f), (7f + 3f * amount) * density)
        }
    }
}

private fun DrawScope.marker(point: Offset, color: Color, radius: Float = 9.dp.toPx()) {
    drawCircle(Color.Black.copy(alpha = .28f), radius + 1.dp.toPx(), point)
    drawCircle(Color.White, radius, point)
    drawCircle(color, radius - 2.5.dp.toPx(), point)
}

@Composable
private fun Modifier.paletteInput(title: String, onFinish: () -> Unit, onPosition: (Float, Float) -> Unit): Modifier {
    val update by rememberUpdatedState(onPosition)
    val finish by rememberUpdatedState(onFinish)
    return semantics { contentDescription = title }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var touch = down
            while (true) {
                touch.consume()
                update((touch.position.x / size.width).coerceIn(0f, 1f),
                    (touch.position.y / size.height).coerceIn(0f, 1f))
                if (!touch.pressed) break
                touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id && !it.isConsumed } ?: break
            }
            finish()
        }
    }
}
