package local.wetype.couiglass

import android.graphics.Canvas as NativeCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

// Measured on the 60201 floating window. Navigation buttons live outside that window.
private const val WIDTH = 998
private const val HEIGHT = 814
private const val DENSITY = 3f
private const val DEFAULT_CORNER = 48f
private val trailSaver = listSaver<MutableList<String>, String>(
    save = { it.toList() }, restore = { it.toMutableList() },
)

internal fun keyName(id: String, page: String? = null) = if (id.length == 1) "${id.uppercase()} 键"
    else BoardPages.slot(id, page)?.label ?: id

// The default is capped in dp. Its percentage depends on the resized preview key dimensions.
internal fun BoardAppearance.radiusPercent(id: String): Int {
    val key = drawingKey(id)
    key.radius?.let { return it }
    if (PanelParts.segment(id)) return 100
    val slot = BoardPages.slot(id) ?: return BoardAppearance.DEFAULT_PERCENT
    val side = minOf(key.geometry.width(slot.width.toFloat(), key.size),
        key.geometry.height(slot.height.toFloat(), key.size))
    return (200f * KeySurface.radius(side, side, DENSITY) / side).roundToInt()
}

@Composable
internal fun PreviewBackground(modifier: Modifier, scene: Int, photo: ImageBitmap?, strip: Boolean = false) {
    val night = CouiTheme.isDark
    val base = modifier.background(CouiTheme.colorScheme.card)
    if (photo != null) {
        Image(bitmap = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = base)
    } else Canvas(base) {
        if (strip) {
            // Crop the same landscape rather than stretching it into the short sample.
            val canvas = drawContext.canvas.nativeCanvas
            val scale = size.width / 1080f
            val saved = canvas.save()
            canvas.clipRect(0f, 0f, size.width, size.height)
            canvas.translate(0f, (size.height - 910f * scale) * .36f)
            canvas.scale(scale, scale)
            canvas.drawScene(scene, night)
            canvas.restoreToCount(saved)
        } else inDesignPixels(1080, 910) { drawScene(scene, night) }
    }
}

/** A translucent panel must not show the Android elevation shadow inside its rim. */
@Composable
internal fun PanelShadow(modifier: Modifier, outline: Shape, elevation: Dp) {
    Spacer(modifier.drawWithCache {
        val mask = androidx.compose.ui.graphics.Path().apply {
            addOutline(outline.createOutline(this@drawWithCache.size, layoutDirection, this@drawWithCache))
        }
        onDrawWithContent {
            clipPath(mask, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
        }
    }.shadow(elevation, outline, clip = false))
}

/** Both the scene and its keyboard move together as the settings page scrolls.
 * Record the same clamped blur as COUI in card coordinates. Only a grip drag
 * moves the mask. A custom keyboard photo has its own filtered layer. */
@Composable
internal fun BoxScope.SceneBlur(
    scene: Int, photo: ImageBitmap?, board: BoardAppearance, width: Dp, height: Dp, corner: Dp,
    strip: Boolean = false, floating: Boolean = false, position: Density.() -> IntOffset,
) {
    if (board.picture?.enabled == true || board.blur == 0) return
    val percent = board.blur
    val density = androidx.compose.ui.platform.LocalDensity.current
    val effect = remember(density, width, percent) {
        val r = with(density) { width.toPx() * percent / 600f }
        BlurEffect(r, r, TileMode.Clamp)
    }
    PreviewBackground(Modifier.matchParentSize().drawWithCache {
        val origin = position()
        val x = origin.x.toFloat()
        val y = origin.y.toFloat()
        val top = CornerRadius(corner.toPx())
        val bottom = if (floating) top else CornerRadius.Zero
        val mask = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(RoundRect(x, y, x + width.roundToPx(), y + height.roundToPx(), top, top, bottom, bottom))
        }
        onDrawWithContent { clipPath(mask) { this@onDrawWithContent.drawContent() } }
    }.graphicsLayer { renderEffect = effect }, scene, photo, strip)
}

@Composable
internal fun BoardPreview(
    board: BoardAppearance, selected: String?, globalCase: Int, scene: Int, photo: ImageBitmap?,
    page: String, onPage: (String) -> Unit, select: (String?) -> Unit, location: MutableState<Offset>,
) {
    var moving by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.04f).graphicsLayer {
        shape = CouiPageDefaults.shape
        clip = true
        compositingStrategy = CompositingStrategy.Offscreen
    }) {
        // The entire photograph stays in the parent's coordinates. Only this sibling is sampled.
        PreviewBackground(Modifier.matchParentSize()
            .clickable(interactionSource = null, indication = null) { select(null) }, scene, photo)

        val width = maxWidth * .84f
        val height = width * HEIGHT / WIDTH
        val edge = maxWidth * .025f
        val travelX = maxWidth - width - edge * 2
        val travelY = maxHeight - height - edge * 2
        // Keep the COUI clip and shadow in sync with the native light's design-space path.
        val corner = board.floatingCornerPx(DENSITY, DEFAULT_CORNER, minOf(WIDTH, HEIGHT) / 2f)
        val radius = width * (corner / WIDTH)
        val outline = remember(radius) { RoundedCornerShape(radius) }
        val gapEnd = toolbarGapEnd(page)
        val position: Density.() -> IntOffset = {
            val point = location.value
            IntOffset((edge + travelX * point.x).roundToPx(), (edge + travelY * point.y).roundToPx())
        }
        val panel = Modifier.size(width, height).absoluteOffset(position)
        PanelShadow(panel, outline, if (moving) 10.dp else 5.dp)
        SceneBlur(scene, photo, board, width, height, radius, floating = true, position = position)
        Box(panel
            .pointerInput(travelX, travelY, page, gapEnd) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // The grip and toolbar gap move the whole keyboard. A vertical swipe
                    // starting on the keys scrolls the page with both cards.
                    val px = down.position.x * WIDTH / size.width
                    val py = down.position.y * HEIGHT / size.height
                    if (py > 205 || py >= 75 && (px < 155 || px > gapEnd || !BoardPages.hasToolbar(page))) {
                        return@awaitEachGesture
                    }
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val touch = event.changes.singleOrNull() ?: break
                            if (touch.id != down.id) break
                            // Previous and current positions share the moving card's local origin.
                            val delta = touch.position - if (moving) touch.previousPosition else down.position
                            if (moving || delta.getDistance() > viewConfiguration.touchSlop) {
                                moving = true
                                val old = location.value
                                location.value = Offset(
                                    (old.x + delta.x / travelX.toPx()).coerceIn(0f, 1f),
                                    (old.y + delta.y / travelY.toPx()).coerceIn(0f, 1f),
                                )
                                touch.consume()
                            }
                        } while (touch.pressed)
                    } finally {
                        moving = false
                    }
                }
            }
            .clip(outline)) {
            KeyboardCard(board.forPreview(board.dark(CouiTheme.isDark)), selected, globalCase, moving, corner, page, onPage, select)
        }
    }
}

/** A second view of the same draft. Dock the keyboard against the card's bottom
 * edge and use the standard toolbar, key spacing and system inset. */
@Composable
internal fun StandardBoardPreview(
    board: BoardAppearance, selected: String, preview: PreviewScene, page: String,
    onPage: (String) -> Unit, select: (String?) -> Unit,
) {
    val top = board.topCornerPx(DENSITY, StandardBoard.HEIGHT / 2f)
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxWidth()
        .padding(horizontal = CouiPageDefaults.horizontalMargin)
        .aspectRatio(1.04f).clip(CouiPageDefaults.shape)
        .semantics { contentDescription = "标准键盘预览，${keyName(selected, page)}" },
        contentAlignment = Alignment.BottomCenter) {
        PreviewBackground(Modifier.matchParentSize(), preview.scene, preview.photo)
        val radius = maxWidth * (top / StandardBoard.WIDTH)
        val shape = remember(radius) { RoundedCornerShape(topStart = radius, topEnd = radius) }
        val height = maxWidth * (StandardBoard.HEIGHT.toFloat() / StandardBoard.WIDTH)
        val panel = Modifier.fillMaxWidth().aspectRatio(StandardBoard.WIDTH.toFloat() / StandardBoard.HEIGHT)
        PanelShadow(panel, shape, 4.dp)
        SceneBlur(preview.scene, preview.photo, board, maxWidth, height, radius) {
            IntOffset(0, maxHeight.roundToPx() - height.roundToPx())
        }
        Box(panel.clip(shape)) {
            KeyboardCard(board.forPreview(board.dark(CouiTheme.isDark)), selected, preview.globalCase, false, top,
                page, onPage, select, docked = true)
        }
    }
}

@Composable
private fun KeyboardCard(
    board: BoardAppearance, selected: String?, globalCase: Int, moving: Boolean, corner: Float,
    page: String, onPage: (String) -> Unit, select: (String?) -> Unit,
    docked: Boolean = false,
) {
    val dark = board.dark(CouiTheme.isDark)
    val accent = CouiTheme.colorScheme.controlAccent.toArgb()
    val material = rememberPreviewMaterial(dark, docked, board)
    val width = material.width
    val height = material.height
    val pageSlots = if (docked) {
        val toolbar = LocalToolbar.current
        remember(page, toolbar, selected) { StandardBoard.slots(page, toolbar, checkNotNull(selected)) }
    } else rememberToolbarSlots(page)
    // Shared rows and tracks use the hit regions in PreviewPanelLinks.
    val slots = remember(page, docked, pageSlots) {
        val keys = pageSlots.filterNot { it.icon == "segment" || it.icon == "cells" }
        if (ClipboardPreview.supports(page)) ClipboardPreview.examples(page, docked) + keys else keys
    }
    val trail = rememberSaveable(saver = trailSaver) { mutableListOf<String>() }
    // Menu navigation may jump directly into a panel. The fallback on its back key
    // then applies, while a key gesture always returns to the preceding keyboard.
    val navigate: (PreviewSlot) -> Unit = { slot ->
        val target = slot.destination
        if (target != null) {
            if (trail.lastOrNull() != page) {
                trail.clear()
                trail.add(page)
            }
            val back = slot.icon == "back" || slot.icon == "up" || slot.icon == "close" || slot.id == "pad_back"
            when {
                back && trail.size > 1 -> trail.removeAt(trail.lastIndex)
                target in trail -> trail.subList(trail.indexOf(target) + 1, trail.size).clear()
                else -> trail.add(target)
            }
            onPage(trail.last())
        }
    }
    Box(Modifier.fillMaxSize()) {
        val panelSelected = selected == null
        Canvas(Modifier.matchParentSize().semantics {
            contentDescription = "键盘背景"
            this.selected = panelSelected
        }.clickable(interactionSource = null, indication = null, role = Role.Button) { select(null) }) {
            inDesignPixels(width, height) {
                material.panel(this, corner, moving, page, board, selected, accent)
            }
        }
        PreviewPanelLinks(page, onPage, docked, select)
        // A fixed hit area per key keeps even transparent or shrunken keys editable. Separate
        // layers let a press animate without redrawing the other keys or the blurred artwork.
        Layout(modifier = Modifier.matchParentSize(), content = {
            for ((index, slot) in slots.withIndex()) key(page, index) {
                val key = board.drawingKey(slot.id)
                val visible = if (BoardPages.switchesContent(slot.id)) key.forChild(slot.icon == null) else key
                PreviewKey(slot, visible, globalCase, material,
                    if (selected == slot.id) accent else null, select, navigate)
            }
        }) { children, bounds ->
            val sx = bounds.maxWidth.toFloat() / width
            val sy = bounds.maxHeight.toFloat() / height
            val keys = children.mapIndexed { i, child ->
                val slot = slots[i]
                child.measure(Constraints.fixed((slot.width * sx).roundToInt(), (slot.height * sy).roundToInt()))
            }
            layout(bounds.maxWidth, bounds.maxHeight) {
                keys.forEachIndexed { i, key ->
                    key.place((slots[i].left * sx).roundToInt(), (slots[i].top * sy).roundToInt())
                }
            }
        }
        if (!docked) ToolbarOverflow(page) { slot, scroll ->
            PreviewKey(slot, board.drawingKey(slot.id), globalCase, material,
                if (selected == slot.id) accent else null, select, navigate, scroll)
        }
    }
}

@Composable
private fun PreviewKey(
    slot: PreviewSlot, appearance: KeyAppearance, globalCase: Int, material: PreviewMaterial,
    ring: Int?, select: (String?) -> Unit, navigate: (PreviewSlot) -> Unit,
    scroll: ScrollState? = null,
) {
    val press = rememberCouiPressMotion()
    val touch = rememberCouiTouchMotion(expanded = true)
    // Dispatch taps on release. A long press navigates without selecting or copying.
    Canvas(Modifier.semantics {
        contentDescription = slot.label
        selected = ring != null
    }.combinedClickable(
        interactionSource = null, indication = null, role = Role.Button,
        onLongClickLabel = slot.destination?.let { "切换到${BoardPages.title(it)}" },
        onLongClick = if (slot.destination == null) null else ({ navigate(slot) }),
        onClick = { select(slot.id) },
    )
        .couiPressMotion(press, cancelOnConsumedMove = true)
        .couiTouchMotion(touch, expanded = true)
        .graphicsLayer {
            transformOrigin = TransformOrigin(
                .5f + appearance.geometry.shiftX(1f, appearance.size),
                .5f + appearance.geometry.shiftY(1f, appearance.size),
            )
            translationX = touch.translationX.value
            translationY = touch.translationY.value
            scaleX = touch.scaleX.value + press.scale.value - 1f
            scaleY = touch.scaleY.value + press.scale.value - 1f
        }) {
        // The image stays fixed to the panel even while COUI moves the key or the
        // toolbar scrolls. Without a picture the animation stays entirely in the layer.
        if (material.samplesKeys) {
            val dx = (touch.translationX.value + (scroll?.value ?: 0)) * slot.width / size.width
            val dy = touch.translationY.value * slot.height / size.height
            inDesignPixels(slot.width, slot.height) {
                material.key(this, slot, appearance, globalCase, ring, dx = dx, dy = dy,
                    sx = touch.scaleX.value + press.scale.value - 1f,
                    sy = touch.scaleY.value + press.scale.value - 1f)
            }
        } else inDesignPixels(slot.width, slot.height) { material.key(this, slot, appearance, globalCase, ring) }
    }
}

private inline fun DrawScope.inDesignPixels(w: Int, h: Int, draw: NativeCanvas.() -> Unit) {
    val canvas = drawContext.canvas.nativeCanvas
    val saved = canvas.save()
    canvas.scale(size.width / w, size.height / h)
    canvas.draw()
    canvas.restoreToCount(saved)
}

@Composable
internal fun rememberPreviewMaterial(dark: Boolean, docked: Boolean, board: BoardAppearance): PreviewMaterial {
    val image = board.picture?.takeIf { it.enabled }
    // The contour shader and the local photo decoder survive blur, tint and palette changes.
    val light = remember(dark) { KeyboardPanelLight(DENSITY, dark) }
    return remember(light, docked, board.tones, image, image?.let { board.blur }, image?.let { board.keyBlur },
        image?.let { board.panelColor(dark) }) {
        PreviewMaterial(dark, docked, board, light)
    }
}

internal class PreviewMaterial(private val dark: Boolean, private val docked: Boolean, board: BoardAppearance,
    private val light: KeyboardPanelLight,
) {
    val width = if (docked) StandardBoard.WIDTH else WIDTH
    val height = if (docked) StandardBoard.HEIGHT else HEIGHT
    private val tones = board.tones
    val samplesKeys = board.picture?.enabled == true && board.keyBlur > 0
    val surface = KeySurface().also {
        it.tones = tones
        it.setPreview(board, dark, width, height)
    }
    private val details by lazy(LazyThreadSafetyMode.NONE) { PreviewPageArt(dark, tones, surface) }
    private val panelShape = Path()
    private var panelCorner = Float.NaN
    private var panelBottom = Float.NaN
    private val ink = tones?.ink ?: if (dark) 0xfff3f3f5.toInt() else 0xff171719.toInt()
    private val font = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bounds = Rect()
    private val line = Path()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    // A stationary hold has the COUI press scale plus the key's radial light. Using
    // KeySurface's fallback pressed state here would paint the entire key bright.
    private val heldLight by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(0f, 0f, 1f, -1, 0x00ffffff, Shader.TileMode.CLAMP)
        }
    }

    private fun pen(argb: Int, width: Float = 0f): Paint = brush.apply {
        color = argb
        style = if (width > 0f) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = width
    }

    private inline fun NativeCanvas.mark(paint: Paint, draw: Path.() -> Unit) {
        line.rewind()
        line.draw()
        drawPath(line, paint)
    }

    // Symbols use their visible bounds. Letters share a baseline so that q/j descend correctly.
    private fun NativeCanvas.caption(
        text: String, size: Float, color: Int, x: Float = 0f, y: Float = 0f, baseline: Boolean = false,
    ) {
        font.color = color
        font.textSize = size
        font.getTextBounds(text, 0, text.length, bounds)
        drawText(text, x - bounds.exactCenterX(), if (baseline) y else y - bounds.exactCenterY(), font)
    }

    // The small samples crop the same full-size panel as the detailed preview. Only
    // the docked editor shows the screen corners. All other crops use a uniform radius.
    fun panelBase(canvas: NativeCanvas, board: BoardAppearance, top: Float, bottom: Float = top) {
        if (panelCorner != top || panelBottom != bottom) {
            panelShape.rewind()
            if (top == bottom) panelShape.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(),
                top, top, Path.Direction.CW)
            else panelShape.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(),
                floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom), Path.Direction.CW)
            panelCorner = top
            panelBottom = bottom
        }
        light.draw(canvas, panelShape, width, height, top, bottom, bottom,
            board.panelColor(dark), board.highLight, board.picture, board.blur)
    }

    fun panel(canvas: NativeCanvas, corner: Float, moving: Boolean, page: String,
        board: BoardAppearance, selected: String?, accent: Int) = with(canvas) {
        panelBase(canvas, board, corner, if (docked) 60f else corner)
        if (!docked) {
            val handle = pen(if (dark) 0x40ffffff else 0x29000000)
            if (moving) handle.alpha *= 2
            drawRoundRect(445f, 25f, 553f, 37f, 6f, 6f, handle)
            surface.at(0, 0)
            details.draw(this, page, board, selected, accent)
            return@with
        }
        val saved = save()
        translate(StandardBoard.LEFT, StandardBoard.TOP)
        scale(StandardBoard.SCALE_X, StandardBoard.SCALE_Y)
        surface.at(StandardBoard.LEFT, StandardBoard.TOP, StandardBoard.SCALE_X, StandardBoard.SCALE_Y)
        details.draw(this, page, board, selected, accent)
        restoreToCount(saved)
        // Static system navigation cues. They are not keyboard actions.
        val nav = CouiPalette.fade(ink, 144)
        mark(pen(nav, 5f)) { moveTo(87f, 843f); lineTo(108f, 864f); lineTo(129f, 843f) }
        drawRoundRect(360f, 885f, 720f, 897f, 6f, 6f, pen(nav))
    }

    fun key(canvas: NativeCanvas, slot: PreviewSlot, key: KeyAppearance, globalCase: Int, ring: Int?,
        held: Boolean = false, dx: Float = 0f, dy: Float = 0f, sx: Float = 1f, sy: Float = 1f) = with(canvas) {
        val keyDark = dark || slot.accentAction
        val w = slot.width.toFloat()
        val h = slot.height.toFloat()
        val row = slot.id == "clip_row" || slot.id == "phrase_row"
        val slide = if (row) details.rowShift(w, docked) else 0f
        val faceWidth = key.geometry.width(w + slide, key.size)
        val faceHeight = key.geometry.height(h, key.size)
        KeyDrawing.moveInk(this, key, w, h)
        val zoom = if (held) .884f else 1f
        if (held) scale(zoom, zoom, w / 2f, h / 2f)
        if (KeyContent.standaloneLogo(slot.id, key) &&
            KeyContent.drawLogo(this, key, w / 2f, h / 2f, faceWidth, faceHeight, keyDark)) {
            // Editor-only selection outline outside the artwork. No key surface or press light.
            if (ring != null) {
                val x = (w - faceWidth) / 2f - 6f
                val y = (h - faceHeight) / 2f - 6f
                drawRoundRect(x, y, w - x, h - y, 18f, 18f, pen(ring, 4f))
            }
            return@with
        }
        // A revealed row slides past its parent's left edge. Preserve the full
        // card's radius and resize origin rather than shrinking it to a new key.
        val viewport = if (slide > 0f) details.startRow(this, slot, slide) else 0
        val face = save()
        translate((w - slide - faceWidth) / 2f, (h - faceHeight) / 2f)
        if (samplesKeys) surface.at(
            PictureGlass.edge(slot.left, w, faceWidth + slide, sx * zoom, dx + key.geometry.shiftX(w, key.size)),
            PictureGlass.edge(slot.top, h, faceHeight, sy * zoom, dy + key.geometry.shiftY(h, key.size)),
            sx * zoom, sy * zoom,
        )
        val segment = slot.icon == "fullTray" && key.useSegmentTrack
        val rowRadius = if (row && key.radius == null)
            minOf(CouiGlass.groupRadius(DENSITY), minOf(faceWidth, faceHeight) / 2f) else null
        if (segment) {
            details.handwritingTrack(this, faceWidth, faceHeight)
        } else if (row) {
            val base = if (dark && tones == null) CouiGlass.segment(true, 255) else surface.controlColor(dark, 255)
            val tint = key.faceColorFrom(base)
            if (tint ushr 24 != 0) surface.draw(this, 0f, 0f, faceWidth, faceHeight, DENSITY,
                rowRadius ?: KeySurface.radius(faceWidth, faceHeight, DENSITY, key), KeySurface.weight(key),
                tint, 255, false, keyDark, null, key.highlight)
        } else if (slot.id == "editor_done") {
            val tint = key.faceColorFrom(0xff23c891.toInt())
            surface.draw(this, 0f, 0f, faceWidth, faceHeight, DENSITY,
                KeySurface.radius(faceWidth, faceHeight, DENSITY, key), KeySurface.weight(key),
                tint, tint ushr 24, false, keyDark, null, key.highlight)
        } else {
            surface.draw(this, 0f, 0f, faceWidth, faceHeight, DENSITY, 255, false, keyDark, null, key)
        }
        if (held && key.opacity != 0) {
            val glow = save()
            val radius = KeySurface.radius(faceWidth, faceHeight, DENSITY, key)
            clipPath(surface.outline(faceWidth, faceHeight, radius, KeySurface.weight(key)))
            translate(faceWidth / 2f, faceHeight / 2f)
            val reach = maxOf(faceWidth, faceHeight) * .8f
            scale(reach, reach)
            heldLight.alpha = ((key.opacity ?: 100) * (if (dark) .31f else .61f)).roundToInt()
            drawCircle(0f, 0f, 1f, heldLight)
            restoreToCount(glow)
        }
        if (ring != null) {
            if (slot.id == PanelParts.TRAY || slot.id == "candidate_pinyin") {
                // Momentary rails have no resting selection. Show one cell while editing.
                val horizontal = slot.icon == "fullTray"
                val n = if (horizontal || slot.icon == "t9Tray") 4 else 3
                val cellWidth = if (horizontal) faceWidth / n else faceWidth
                val cellHeight = if (horizontal) faceHeight else faceHeight / n
                val inset = minOf(6f, minOf(cellWidth, cellHeight) / 8)
                val x = if (horizontal) cellWidth else 0f
                val y = if (horizontal) 0f else cellHeight
                val corner = if (segment) cellHeight / 2f else KeySurface.radius(faceWidth, faceHeight, DENSITY, key)
                val radius = (corner - inset).coerceIn(0f, minOf(cellWidth, cellHeight) / 2f - inset)
                val tint = key.selectionColor() ?: surface.selectedColor(dark, 255)
                surface.at(null).draw(this, x + inset, y + inset, x + cellWidth - inset, y + cellHeight - inset,
                    DENSITY, radius, KeySurface.weight(key), tint, 255, false, dark, null, key.highlight)
            }
            val radius = if (segment) minOf(faceWidth, faceHeight) / 2f
                else rowRadius ?: KeySurface.radius(faceWidth, faceHeight, DENSITY, key)
            drawPath(surface.outline(faceWidth, faceHeight, radius, KeySurface.weight(key)),
                pen(CouiPalette.fade(ring, 235), 5f))
        }
        restoreToCount(face)

        if (row) {
            details.rowText(this, slot, key, docked, viewport)
            return@with
        }
        val card = slot.icon?.startsWith("card:") == true
        val action = slot.icon?.startsWith("action:") == true
        if (key.customContent && !card && !action && slot.icon != "air" && slot.icon != "voiceInput" &&
            KeyContent.draw(this, key, 0f, 0f, w, h, keyDark)) return@with
        translate(w / 2f, h / 2f)
        val glyphScale = key.textSize / 100f
        val color = key.inkColor(if (keyDark) 0xfff3f3f5.toInt() else ink)
        if (slot.id == "clip_keyword") {
            val sample = checkNotNull(slot.hint)
            font.textSize = (if (docked) 36f else 32f) * glyphScale
            caption(sample, font.textSize * minOf(1f, w * .88f / font.measureText(sample)), color)
            return@with
        }
        if (action || slot.id == "clip_remove" || slot.id == "phrase_remove" ||
            slot.id == "phrase_pin" || slot.id == "phrase_edit") {
            details.clipboardAction(this, slot, key, docked)
            return@with
        }
        val hint = CouiPalette.fade(color, if (docked && dark) 78 else if (dark) 114 else 84)
        if (slot.hint != null && BoardPages.isLetter(slot.id)) {
            val letter = if (key.caseOr(globalCase) == KeyboardSettings.UPPER) slot.label else slot.id
            val scale = if (docked) 1f else .91f
            caption(slot.hint, 27f * scale * glyphScale, hint, y = -30f * scale, baseline = true)
            caption(letter, 60f * scale * glyphScale, color, y = 26.5f * scale * glyphScale, baseline = true)
        } else {
            slot.hint?.let { caption(it, 23f * glyphScale, hint, w / 2f - 20f, 21f - h / 2f) }
            val icon = slot.icon?.removePrefix("card:")
            if (card) {
                val name = key.label ?: slot.label
                val em = 26f * glyphScale
                font.textSize = em
                caption(name, em * minOf(1f, w * .94f / font.measureText(name).coerceAtLeast(1f)),
                    CouiPalette.fade(color, 155), y = 47f)
                translate(0f, -22f)
                if (key.icon != 0 && KeyContent.drawKeyIcon(this, key, 0f, 0f, 60f * glyphScale, color, keyDark))
                    return@with
                scale(1.16f, 1.16f)
            } else if (icon == "voiceInput" || icon == "air" && key.customContent) {
                KeyContent.drawKeyIcon(this, key, -w * .33f, 0f, 36f * glyphScale, color, keyDark,
                    if (icon == "voiceInput") 12 else 17)
                val label = key.label ?: slot.label
                font.textSize = 32f * glyphScale
                caption(label, font.textSize * minOf(1f, w * .68f / font.measureText(label).coerceAtLeast(1f)), color, w * .1f)
                return@with
            }
            val iconWidth = if (docked) 1f else .895f
            val iconHeight = if (docked) 1f else .92f
            scale(iconWidth * glyphScale, iconHeight * glyphScale)
            when (icon) {
                "logo" -> logo(key.inkColor(0xff23c59a.toInt()))
                "keyboard", "clipboard", "traditional", "hide" -> {
                    // The expansion chevron spans 44px, the toolbar arrow only 35px.
                    if (slot.id == "candidate_expand") scale(1.27f, 1.27f)
                    toolbar(icon, if (card) color else CouiPalette.fade(color, if (dark && !docked) 196 else 144))
                }
                "dock" -> mark(pen(CouiPalette.fade(color, if (dark) 196 else 151), 3.8f)) {
                    moveTo(-14f, -2f); lineTo(-14f, -14f); lineTo(-2f, -14f)
                    moveTo(-14f, -14f); lineTo(-2f, -2f)
                    moveTo(14f, 2f); lineTo(14f, 14f); lineTo(2f, 14f)
                    moveTo(14f, 14f); lineTo(2f, 2f)
                }
                "close" -> {
                    drawLine(-14f, -14f, 14f, 14f, pen(CouiPalette.fade(color, 170), 5f))
                    drawLine(14f, -14f, -14f, 14f, brush)
                }
                "back" -> mark(pen(color, 5f)) {
                    moveTo(22f, 0f); lineTo(-21f, 0f); lineTo(-8f, -13f)
                    moveTo(-21f, 0f); lineTo(-8f, 13f)
                }
                "up" -> mark(pen(CouiPalette.fade(color, 175), 4.8f)) {
                    moveTo(-15f, 6f); lineTo(0f, -9f); lineTo(15f, 6f)
                }
                "digits" -> digits(color)
                "blank" -> Unit
                "more" -> for (i in -1..1) drawCircle(i * 16f, 0f, 4.5f, pen(color))
                "plus" -> {
                    drawLine(-17f, 0f, 17f, 0f, pen(color, 4f))
                    drawLine(0f, -17f, 0f, 17f, brush)
                }
                "enDot" -> {
                    caption(",", 44f, hint, y = -23f)
                    caption(".", 58f, color, y = 23f)
                }
                "numericTray", "strokeTray", "handTray", "t9Tray", "fullTray" -> {
                    val symbols = when (icon) {
                        "numericTray" -> "@%-"
                        "strokeTray" -> "。？！"
                        "handTray" -> "，。？"
                        else -> "，。？！"
                    }
                    for ((index, symbol) in symbols.withIndex()) {
                        val offset = (index + .5f) / symbols.length - .5f
                        if (icon == "fullTray") caption(symbol.toString(), 46f, color, x = offset * w / (iconWidth * glyphScale))
                        else caption(symbol.toString(), 46f, color, y = offset * h / (iconHeight * glyphScale))
                    }
                }
                "shift" -> mark(pen(color, 4.3f)) {
                    moveTo(0f, -19f); lineTo(23f, 4f); lineTo(10f, 4f); lineTo(10f, 21f)
                    lineTo(-10f, 21f); lineTo(-10f, 4f); lineTo(-23f, 4f); close()
                }
                "delete" -> {
                    val stroke = pen(color, 4.3f)
                    mark(stroke) {
                        moveTo(-12f, -20f); lineTo(19f, -20f); quadTo(25f, -20f, 25f, -14f)
                        lineTo(25f, 14f); quadTo(25f, 20f, 19f, 20f)
                        lineTo(-12f, 20f); lineTo(-29f, 0f); close()
                    }
                    drawLine(-4f, -8f, 12f, 8f, stroke)
                    drawLine(-4f, 8f, 12f, -8f, stroke)
                }
                "emoji" -> {
                    drawCircle(0f, 0f, 24f, pen(color, 4.4f))
                    drawCircle(-10.5f, -6.5f, 3.8f, pen(color))
                    drawCircle(10.5f, -6.5f, 3.8f, pen(color))
                    mark(pen(color, 4f)) {
                        moveTo(-10.5f, 5f); lineTo(10.5f, 5f); cubicTo(10f, 19f, -10f, 19f, -10.5f, 5f)
                    }
                }
                "dot" -> {
                    drawCircle(0f, -22f, 4.7f, pen(hint, 2.7f))
                    mark(pen(color)) {
                        moveTo(-4f, 33f); lineTo(-4f, 30f); quadTo(1f, 28f, 0f, 24f)
                        cubicTo(-6f, 24f, -6f, 16f, -1f, 16f); cubicTo(8f, 15f, 7f, 31f, -4f, 33f)
                    }
                }
                "space", "mic" -> {
                    val stroke = pen(if (card) color else hint, 4f)
                    drawRoundRect(-8f, -21f, 8f, 6f, 8f, 8f, stroke)
                    drawArc(-16f, -17f, 16f, 15f, 0f, 180f, false, stroke)
                    drawLine(0f, 15f, 0f, 23f, stroke)
                }
                "switch", "enSwitch", "handSwitch", "penSwitch" -> {
                    val upper = when (icon) {
                        "handSwitch" -> "写"
                        "penSwitch" -> "笔"
                        "enSwitch" -> "英"
                        else -> "中"
                    }
                    caption(upper, 38f, color, -17f, -14f)
                    caption(if (icon == "enSwitch") "中" else "英", 31f, hint, 16f, 15f)
                    mark(pen(hint, 3.7f)) {
                        moveTo(8f, -23f); lineTo(15f, -23f); quadTo(24f, -23f, 24f, -14f); lineTo(24f, -10f)
                        moveTo(-25f, 11f); lineTo(-25f, 15f); quadTo(-25f, 24f, -16f, 24f); lineTo(-9f, 24f)
                    }
                }
                null -> {
                    val size = when {
                        slot.label == "。" -> {
                            drawCircle(0f, 12f, 6.2f, pen(color, 3.8f))
                            return@with
                        }
                        slot.label == "，" -> {
                            mark(pen(color)) {
                                moveTo(-4.5f, 22f); lineTo(-4.5f, 18f); quadTo(0f, 16f, 0f, 12f)
                                cubicTo(-6.5f, 12f, -6.5f, 3.4f, -.6f, 3.4f)
                                cubicTo(7f, 3.4f, 6f, 19f, -4.5f, 22f)
                            }
                            return@with
                        }
                        slot.id.startsWith("pad_S4_key_") -> 64f
                        slot.id == "pad_dot" -> 44f
                        slot.label.length > 3 -> 39f
                        slot.label.length > 1 -> 44f
                        else -> 59f
                    }
                    // CJK punctuation is aligned to the surrounding text line, not
                    // vertically centered on each mark's isolated ink bounds.
                    val offset = when (slot.label) {
                        "、", "." -> 12f
                        "“", "”", "‘", "’", "'", "\"" -> -13f
                        "…" -> 16f
                        else -> 0f
                    }
                    caption(slot.label, size, color, y = offset)
                }
                else -> details.icon(this, icon, color, card, glyphScale)
            }
        }
    }

    // 60201 uses one 41 × 50 icon. A font's tabular digits lose the foot on the 1
    // and leave the two rows at different widths when system fonts change.
    private fun NativeCanvas.digits(color: Int) {
        val stroke = pen(color, 3.5f)
        stroke.strokeCap = Paint.Cap.BUTT
        stroke.strokeJoin = Paint.Join.MITER
        mark(stroke) {
            moveTo(-18f, -18f); lineTo(-11.5f, -22.5f); lineTo(-11.5f, -4f)
            moveTo(-19f, -4f); lineTo(-3f, -4f)
            moveTo(5.5f, -18f); cubicTo(6f, -26f, 18.5f, -26f, 17.8f, -17.6f)
            quadTo(17.8f, -15f, 14f, -11.8f); lineTo(5.9f, -4f); lineTo(20f, -4f)
            moveTo(-18.5f, 8.5f); cubicTo(-18f, 1f, -5f, 1f, -5.6f, 8.3f)
            quadTo(-6f, 13.3f, -12.5f, 13.3f); lineTo(-14.8f, 13.3f)
            moveTo(-12.5f, 13.3f); cubicTo(-1f, 13.3f, -3.3f, 23.5f, -12f, 23.5f)
            quadTo(-18f, 23.5f, -19f, 18.3f)
            moveTo(15.7f, 24.5f); lineTo(15.7f, 4.2f); lineTo(12.6f, 4.2f)
            lineTo(4.8f, 18.5f); lineTo(21f, 18.5f)
        }
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeJoin = Paint.Join.ROUND
    }

    private fun NativeCanvas.logo(color: Int) {
        mark(pen(color)) {
            moveTo(-26f, 8f); lineTo(-24f, 2f); quadTo(-24f, 1f, -22f, 1f)
            lineTo(-10f, 1f); lineTo(-4f, -19f); quadTo(-4f, -20f, -2f, -20f)
            lineTo(4f, -20f); quadTo(6f, -20f, 5f, -17f); lineTo(0f, 1f)
            lineTo(8f, 1f); cubicTo(19f, 1f, 23f, -12f, 12f, -12f)
            lineTo(9f, -12f); lineTo(11f, -20f); lineTo(16f, -20f)
            cubicTo(34f, -20f, 29f, 10f, 7f, 10f); lineTo(-3f, 10f); lineTo(-7f, 24f)
            quadTo(-7f, 25f, -9f, 25f); lineTo(-15f, 25f); quadTo(-17f, 25f, -16f, 23f)
            lineTo(-12f, 10f); lineTo(-24f, 10f); quadTo(-26f, 10f, -26f, 8f)
        }
    }

    private fun NativeCanvas.toolbar(id: String, color: Int) {
        when (id) {
            "keyboard" -> {
                for (r in 0..1) for (c in 0..3) {
                    val x = -23.5f + c * 12.5f
                    val y = -19f + r * 15f
                    drawRoundRect(x, y, x + 9.5f, y + 10f, 3f, 3f, pen(color))
                }
                drawRoundRect(-15f, 12f, 15f, 20f, 4f, 4f, pen(color))
            }
            "clipboard" -> {
                val stroke = pen(color, 3.6f)
                mark(stroke) {
                    moveTo(-9f, -19f); lineTo(-14f, -19f); quadTo(-19f, -19f, -19f, -14f)
                    lineTo(-19f, 18f); quadTo(-19f, 23f, -14f, 23f)
                    lineTo(14f, 23f); quadTo(19f, 23f, 19f, 18f)
                    lineTo(19f, -14f); quadTo(19f, -19f, 14f, -19f); lineTo(9f, -19f)
                }
                drawRoundRect(-9f, -22f, 9f, -16f, 1.5f, 1.5f, stroke)
                drawLine(-9f, -5f, 9f, -5f, stroke)
                drawLine(-9f, 3f, 9f, 3f, stroke)
                drawLine(-9f, 11f, 3f, 11f, stroke)
            }
            "traditional" -> caption("繁", 44f, color)
            "hide" -> mark(pen(color, 4.6f)) {
                moveTo(-15f, -4f); lineTo(0f, 11f); lineTo(15f, -4f)
            }
        }
    }
}

// The dots are spaced apart. A single round-capped batch preserves the 3.5 px
// radius while avoiding 525 Canvas commands in both the clear and blurred scene.
private val sceneDots by lazy(LazyThreadSafetyMode.NONE) {
    FloatArray(25 * 21 * 2) { i ->
        val point = i / 2
        if (i % 2 == 0) point % 25 * 45f else point / 25 * 46f
    }
}

// Built-in pictures remain available without granting access to the photo library.
private fun NativeCanvas.drawScene(scene: Int, dark: Boolean) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun wash(top: Int, bottom: Int) {
        paint.shader = LinearGradient(0f, 0f, 0f, 910f, top, bottom, Shader.TileMode.CLAMP)
        drawRect(0f, 0f, 1080f, 910f, paint)
        paint.shader = null
    }
    fun layer(color: Int, build: Path.() -> Unit) {
        val path = Path().apply(build)
        path.lineTo(1080f, 910f)
        path.lineTo(0f, 910f)
        path.close()
        paint.color = color
        drawPath(path, paint)
    }
    when (scene) {
        1 -> {
            wash(0xff9d6ec9.toInt(), 0xffffcc86.toInt())
            paint.color = 0xffffe8ad.toInt()
            drawCircle(773f, 318f, 175f, paint)
            layer(0xffee8876.toInt()) {
                moveTo(0f, 420f); cubicTo(467f, 285f, 543f, 487f, 1080f, 361f)
            }
            layer(0xff993f73.toInt()) {
                moveTo(0f, 365f); cubicTo(257f, 321f, 631f, 589f, 1080f, 476f)
            }
            layer(0xff60376d.toInt()) {
                moveTo(0f, 565f); cubicTo(321f, 708f, 737f, 496f, 1080f, 553f)
            }
            paint.color = 0x8fffdcaa.toInt()
            for (i in 0..18) {
                val y = 557f + i * 13f
                val x = 735f + (i * 73 % 111)
                val w = 20f + (i * 57 % 83)
                drawRoundRect(x - w, y, x + w, y + 4f, 2f, 2f, paint)
            }
            layer(0xff25264d.toInt()) {
                moveTo(0f, 681f); cubicTo(318f, 631f, 763f, 852f, 1080f, 789f)
            }
        }
        2 -> {
            wash(0xff174968.toInt(), 0xff9afada.toInt())
            paint.color = 0x99ffffff.toInt()
            for (i in 1..48) drawCircle(i * 391 % 1080f, i * 219 % 360f, 1f + i % 3, paint)
            paint.color = 0xffecfffe.toInt()
            drawCircle(256f, 230f, 85f, paint)
            layer(0xff93dbc8.toInt()) {
                moveTo(0f, 420f); lineTo(320f, 294f); lineTo(462f, 407f)
                lineTo(770f, 159f); lineTo(1080f, 428f)
            }
            layer(0xff469db3.toInt()) {
                moveTo(0f, 397f); lineTo(338f, 565f); lineTo(799f, 294f); lineTo(1080f, 512f)
            }
            layer(0xff035b78.toInt()) {
                moveTo(0f, 483f); lineTo(377f, 385f); lineTo(795f, 592f); lineTo(1080f, 487f)
            }
            layer(0xff102f53.toInt()) {
                moveTo(0f, 650f); lineTo(350f, 711f); lineTo(847f, 536f); lineTo(1080f, 627f)
            }
        }
        else -> {
            if (dark) wash(0xff1d2432.toInt(), 0xff0e1119.toInt())
            else wash(0xfff3f6fb.toInt(), 0xffffffff.toInt())
            paint.color = if (dark) 0x1da2c5f4 else 0x2a99abc1
            paint.strokeWidth = 7f
            paint.strokeCap = Paint.Cap.ROUND
            drawPoints(sceneDots, paint)
        }
    }
}
