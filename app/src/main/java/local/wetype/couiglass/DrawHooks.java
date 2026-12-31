package local.wetype.couiglass;

import static local.wetype.couiglass.HostResources.find;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

final class DrawHooks {
    private static final String KEYS = "com.tencent.wetype.plugin.hld.keyboard.selfdraw.";
    private static final String EMOJI_KEYBOARD = KEYS + "S11EmojiKeyboard";
    private static final String SYMBOL_CONTENT = "com.tencent.wetype.plugin.hld.symbol.ImeSymbolKeyboardView";
    private static final String HANDWRITING_T9 = KEYS + "S27HandwriteT9Keyboard";
    private static final String HANDWRITING_T26 = KEYS + "S28HandwriteT26Keyboard";
    private final WeTypeModule module;
    private final RectF keyFace = new RectF();
    // In 60201 the host paints a face and then prepares the main and hint paints
    // for the same key. Reuse only that draw's answer, never a recycled key's ID.
    private static final class InkPass {
        Object drawer;
        Object key;
        KeyAppearance option;
    }
    private final ThreadLocal<InkPass> drawing = ThreadLocal.withInitial(InkPass::new);
    private final Method owner;
    private final Method bounds;
    private final Method shifted;
    private final Method shadowHeight;
    private final Method fill;
    private final Method keyData;
    private final Method keyId;
    private final Method currentId;
    private final Method pressedState;
    private final Method releasing;
    private final Method releaseAlpha;
    private final Method drawFace;
    private final Method drawRelease;
    private final Method drawKey;
    private final Method selectedKey;
    private final Method keyLookup;
    private final Method touchEvent;
    private final Class<?> button;
    private final ClassLoader loader;
    private boolean drewHardwareKey;
    private boolean faceFailed;
    private boolean motionFailureReported;

    DrawHooks(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        this.module = module;
        this.loader = loader;
        button = Class.forName(KEYS + "j", false, loader);
        Class<?> drawer = Class.forName(KEYS + "drawmethod.c", false, loader);
        Class<?> drawerBase = Class.forName(KEYS + "drawmethod.a", false, loader);
        Class<?> keyboard = Class.forName(KEYS + "o", false, loader);
        owner = method(drawerBase, "c", keyboard);
        bounds = method(button, "t", Rect.class);
        Method lookup = null;
        Method t9 = null;
        try {
            lookup = HostMembers.keyLookup(keyboard);
            t9 = HostMembers.t9Geometry(keyboard, lookup);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // The painted bounds still work if only the T9 shadow adjustment is unknown.
        }
        keyLookup = lookup;
        shifted = t9;
        shadowHeight = method(button, "Z", float.class);
        fill = method(button, "i", int.class);
        Class<?> data = Class.forName(KEYS + "bean.KeyData", false, loader);
        keyData = method(button, "O", data);
        keyId = method(data, "getId", String.class);
        Method dynamicId = null;
        try {
            dynamicId = method(button, "K", String.class);
        } catch (ReflectiveOperationException ignored) {
            // Older keyboards expose only the ID of the original layout.
        }
        currentId = dynamicId;
        pressedState = method(button, "c0", String.class);
        releasing = method(button, "n0", boolean.class);
        releaseAlpha = method(button, "D", int.class);
        drawFace = method(drawer, "e", void.class, Canvas.class, button);
        drawRelease = method(drawer, "f", void.class, Canvas.class, button);
        drawKey = method(drawer, "a", void.class, Canvas.class, button);
        selectedKey = method(keyboard, "getActionButton", button);

        touchEvent = method(keyboard, "dispatchTouchEvent", boolean.class, MotionEvent.class);
    }

    void install() {
        module.intercept(drawFace, this::drawFace);
        module.intercept(drawRelease, this::drawRelease);
        module.intercept(drawKey, this::drawKey);
        // Replace only the glyph pass. KeyData and the native event mapping stay intact.
        for (String type : new String[]{"e", "i", "f"}) {
            module.installFeature("Key content " + type, () -> {
                Class<?> drawer = Class.forName(KEYS + "drawmethod." + type, false, loader);
                module.intercept(method(drawer, "b", void.class, Canvas.class, button), this::drawLabel);
            });
        }
        // 60201: punctuation, images, language switch and voice each have their own ink pass.
        for (String type : new String[]{"b", "g", "l"}) {
            module.installFeature("Key artwork " + type, () -> {
                Class<?> drawer = Class.forName(KEYS + "drawmethod." + type, false, loader);
                boolean image = type.equals("g");
                module.intercept(method(drawer, "b", void.class, Canvas.class, button),
                        chain -> drawArtwork(chain, image));
            });
        }
        // k.b delegates to g.b. Hooking both scales and tints the language switch twice.
        module.installFeature("Language switch artwork", () -> module.deoptimize(method(
                Class.forName(KEYS + "drawmethod.k", false, loader), "b", void.class, Canvas.class, button)));
        module.installFeature("Key lettering", () -> {
            Class<?> hints = Class.forName(KEYS + "drawmethod.e", false, loader);
            Class<?> normal = Class.forName(KEYS + "drawmethod.i", false, loader);
            customizePaint(method(hints, "j", void.class, button, boolean.class), field(hints, "i", Paint.class));
            customizePaint(method(hints, "i", void.class, button), field(hints, "j", Paint.class));
            customizePaint(method(normal, "i", void.class, button, boolean.class), field(normal, "i", Paint.class));
        });
        module.installFeature("Handwriting key lettering", () -> {
            Class<?> pen = Class.forName(KEYS + "drawmethod.f", false, loader);
            customizePaint(method(pen, "j", void.class, button, boolean.class), field(pen, "j", Paint.class));
        });
        module.intercept(touchEvent, this::dispatchTouch);
        if (keyLookup != null) {
            module.installFeature("Key drag tracking", () -> {
                String name = HostMembers.keyAlias(keyLookup, "recordActionButton", "o2", "m2");
                module.intercept(method(keyLookup.getDeclaringClass(), name, void.class, MotionEvent.class), this::recordKey);
            });
            module.installFeature("Letter labels", () -> new AlphaKeyLabels(module, owner, keyData, keyId).install(loader, keyLookup));
        }
        try {
            Class<?> alpha = Class.forName(KEYS + "drawmethod.h", false, loader);
            AlphaSymbolKeys symbolKeys = new AlphaSymbolKeys(alpha);
            module.intercept(method(alpha, "b", void.class, Canvas.class, button), symbolKeys::draw);
            module.deoptimize(drawKey);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            module.warn("Using original symbol bottom row", error);
        }
    }

    // Face, motion, release and symbol passes already checked that the owner belongs to the IME.
    private KeyAppearance appearance(KeyboardStyle style, View view, Object key) throws ReflectiveOperationException {
        return appearance(style, view, key, null);
    }

    private KeyAppearance appearance(KeyboardStyle style, View view, Object key, Boolean text) throws ReflectiveOperationException {
        if (!style.hasCustomKeys()) return KeyAppearance.DEFAULT;
        // The number pad can swap Back and Symbols after loading its JSON.
        String name = view.getClass().getName();
        String raw = currentId != null && name.equals(KEYS + "S4NumberKeyboard")
                ? (String) currentId.invoke(key) : (String) keyId.invoke(keyData.invoke(key));
        String id = BoardAppearance.keyId(name, raw);
        if (id == null) return style.appearance().getTones() == null ? KeyAppearance.DEFAULT
                : style.appearance().drawingKey("auxiliary");
        KeyAppearance option = style.appearance().drawingKey(id);
        return text != null && BoardPages.switchesContent(id) ? option.forChild(text) : option;
    }

    private KeyAppearance ink(KeyboardStyle style, Object drawer, Object key) throws ReflectiveOperationException {
        InkPass pass = drawing.get();
        if (pass.drawer == drawer && pass.key == key && pass.option != null) return pass.option;
        View view = (View) owner.invoke(drawer);
        return style.draws(view) ? appearance(style, view, key) : KeyAppearance.DEFAULT;
    }

    // The host initializes size and color anew for each key. Scale the paints separately to
    // keep the hint at the top of its key and let WeType calculate the baseline and font metrics.
    private void customizePaint(Method prepare, Field field) {
        module.intercept(prepare, chain -> {
            Object result = chain.proceed();
            KeyboardStyle style = module.style();
            if (style != null && style.hasCustomInk()) {
                Object drawer = chain.getThisObject();
                KeyAppearance option = ink(style, drawer, chain.getArg(0));
                if (KeyDrawing.changesPaint(option)) {
                    Paint paint = (Paint) field.get(drawer);
                    applyInk(paint, option);
                }
            }
            return result;
        });
    }

    private static void applyInk(Paint paint, KeyAppearance option) {
        if (option.getTextSize() != 100) paint.setTextSize(paint.getTextSize() * option.getTextSize() / 100f);
        if (option.getInk().getEnabled() || option.getTextAlpha() != 100) {
            int before = paint.getColor();
            int after = option.inkColor(before);
            if (before != after) paint.setColor(after);
        }
    }

    private Object drawLabel(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null || (!style.appearance().getChangesContent() && !style.appearance().getMovesInk()))
            return chain.proceed();
        InkPass pass = drawing.get();
        if (pass.drawer == chain.getThisObject() && pass.key == chain.getArg(1) && pass.option != null
                && !pass.option.getCustomContent() && !pass.option.getGeometry().getMovesInk()) return chain.proceed();
        return drawInk(chain, style, true, false);
    }

    private Object drawArtwork(XposedInterface.Chain chain, boolean image) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null || (!image && !style.hasCustomInk())) return chain.proceed();
        return drawInk(chain, style, false, image);
    }

    private Object drawInk(XposedInterface.Chain chain, KeyboardStyle style, boolean text, boolean image)
            throws Throwable {
        View view = (View) owner.invoke(chain.getThisObject());
        boolean align = image && (EMOJI_KEYBOARD.equals(view.getClass().getName()) || SymbolCategories.isKeyboard(view));
        if ((!align && !style.hasCustomInk()) || !style.draws(view)) return chain.proceed();
        Object key = chain.getArg(1);
        KeyAppearance option = appearance(style, view, key, text);
        // The native text preparers already applied tint, size and opacity to each paint.
        boolean tint = !text && option.getChangesInk();
        if (!align && !tint && !option.getCustomContent() && !option.getGeometry().getMovesInk()) return chain.proceed();
        Rect r = (Rect) bounds.invoke(key);
        if (r == null || r.isEmpty()) return chain.proceed();
        Canvas canvas = (Canvas) chain.getArg(0);
        int saved = canvas.getSaveCount();
        try {
            if (align || option.getGeometry().getMovesInk()) {
                // Apply the same relocation to host icons and user replacements.
                RectF face = keyFace(view, key, r);
                canvas.save();
                if (align) canvas.translate(face.centerX() - r.exactCenterX(), face.centerY() - r.exactCenterY());
                KeyDrawing.moveInk(canvas, option, face.width(), face.height());
            }
            if (option.getCustomContent() && KeyContent.draw(canvas, option, r.left, r.top, r.right, r.bottom,
                    CouiPalette.darkKey(style.dark(), visibleFill(view, key)))) return null;
            if (tint) KeyDrawing.beginInk(canvas, option, r.left, r.top, r.right, r.bottom);
            return chain.proceed();
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private Object dispatchTouch(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        View view = (View) chain.getThisObject();
        if (style != null && style.draws(view)) {
            try {
                style.motion().update(view, (MotionEvent) chain.getArg(0));
            } catch (RuntimeException | LinkageError error) {
                resetMotion(style, error);
            }
        }
        return chain.proceed();
    }

    private Object recordKey(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        KeyboardStyle style = module.style();
        View keyboard = (View) chain.getThisObject();
        if (style == null || !style.draws(keyboard)) return result;
        try {
            Object key = selectedKey.invoke(keyboard);
            if (key != null && !handwritingDecoration(keyboard, key) && Color.alpha(visibleFill(keyboard, key)) > 0) {
                Rect rect = (Rect) bounds.invoke(key);
                MotionEvent event = (MotionEvent) chain.getArg(0);
                if (rect != null) style.motion().down(keyboard, key, rect, event, event.getActionIndex());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            resetMotion(style, error);
        }
        return result;
    }

    private void resetMotion(KeyboardStyle style, Throwable error) {
        style.motion().clear();
        if (!motionFailureReported) {
            motionFailureReported = true;
            module.warn("COUI-Kit key motion failed", error);
        }
    }

    private Object drawKey(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null) return chain.proceed();
        Object key = chain.getArg(1);
        if (!style.hasCustomInk()) return drawWithMotion(chain, style, key);
        InkPass pass = drawing.get();
        // Nested draws of a different key fall back to the host lookup.
        if (pass.key != null) return drawWithMotion(chain, style, key);
        pass.drawer = chain.getThisObject();
        pass.key = key;
        try {
            return drawWithMotion(chain, style, key);
        } finally {
            pass.drawer = pass.key = null;
            pass.option = null;
        }
    }

    private Object drawWithMotion(XposedInterface.Chain chain, KeyboardStyle style, Object key) throws Throwable {
        IconButtonMotion.Press motion = style.motion().sample(key);
        if (motion == null) return chain.proceed();
        Rect rect = (Rect) bounds.invoke(key);
        View view = (View) owner.invoke(chain.getThisObject());
        if (rect == null || !style.draws(view)) return chain.proceed();
        RectF face = keyFace(view, key, rect);
        KeyAppearance option = appearance(style, view, key);
        KeyDrawing.resize(face, option);
        Canvas canvas = (Canvas) chain.getArg(0);
        float density = view.getResources().getDisplayMetrics().density;
        if (motion.overflows() && style.layers().lift(view, key, face,
                KeySurface.radius(face.width(), face.height(), density, option), motion, chain,
                false, KeySurface.weight(option))) return null;
        int saved = canvas.save();
        try {
            motion.transform(canvas, face.centerX(), face.centerY());
            return chain.proceed();
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private Object drawFace(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null || faceFailed) return chain.proceed();
        try {
            Object drawer = chain.getThisObject();
            View view = (View) owner.invoke(drawer);
            Object key = chain.getArg(1);
            if (style.draws(view) && drawKeyMaterial(style, view, key, (Rect) bounds.invoke(key),
                    (Canvas) chain.getArg(0), drawer)) {
                if (!drewHardwareKey) {
                    drewHardwareKey = true;
                    module.trace("Self-drawn key material applied");
                }
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            faceFailed = true;
            module.warn("Using original self-drawn keys", error);
        }
        return chain.proceed();
    }

    private boolean drawKeyMaterial(KeyboardStyle style, View view, Object key, Rect rect, Canvas canvas, Object drawer)
            throws ReflectiveOperationException {
        int color = visibleFill(view, key);
        if (rect == null || Color.alpha(color) == 0) return false;
        RectF face = keyFace(view, key, rect);
        KeyAppearance option = appearance(style, view, key);
        if (style.hasCustomInk()) {
            InkPass pass = drawing.get();
            if (pass.key == key && pass.drawer == drawer) pass.option = option;
        }
        KeyDrawing.resize(face, option);
        float density = view.getResources().getDisplayMetrics().density;
        boolean pressed = !handwritingDecoration(view, key) && "press".equals(pressedState.invoke(key));
        return style.material().at(view).draw(canvas, face.left, face.top, face.right, face.bottom, density,
                Color.alpha(color), pressed, CouiPalette.darkKey(style.dark(), color), style.motion().sample(key), option);
    }

    private Object drawRelease(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null || faceFailed) return chain.proceed();
        try {
            Object key = chain.getArg(1);
            if (style.motion().sample(key) != null) return null;
            if ((boolean) releasing.invoke(key) && !"press".equals(pressedState.invoke(key))) {
                View view = (View) owner.invoke(chain.getThisObject());
                if (style.draws(view)) {
                    if (handwritingDecoration(view, key)) return null;
                    Rect rect = (Rect) bounds.invoke(key);
                    int fillColor = visibleFill(view, key);
                    if (rect != null && Color.alpha(fillColor) != 0) {
                        boolean dark = CouiPalette.darkKey(style.dark(), fillColor);
                        int alpha = Math.round(Math.min(Color.alpha(CouiPalette.pressMask(dark)),
                                (int) releaseAlpha.invoke(key)) * (Color.alpha(fillColor) / 255f));
                        int mask = (alpha << 24) | (CouiPalette.pressMask(dark) & 0xFFFFFF);
                        RectF face = keyFace(view, key, rect);
                        KeyAppearance option = appearance(style, view, key);
                        KeyDrawing.resize(face, option);
                        if (option.getOpacity() != null) mask = CouiPalette.fade(mask, Color.alpha(option.faceColor(dark)));
                        style.material().drawRelease((Canvas) chain.getArg(0), face.left, face.top, face.right,
                                face.bottom, view.getResources().getDisplayMetrics().density, mask, option);
                        return null;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            module.warn("Unable to draw the key release mask", error);
        }
        return chain.proceed();
    }

    static boolean isMainHandwriting(String name) {
        return (KEYS + "HandWriteKeyboard").equals(name) || (KEYS + "HandWriteFullScreenKeyboard").equals(name);
    }

    private int visibleFill(View keyboard, Object key) throws ReflectiveOperationException {
        int color = (int) fill.invoke(key);
        if (Color.alpha(color) == 0) {
            String name = keyboard.getClass().getName();
            if ((EMOJI_KEYBOARD.equals(name) || isMainHandwriting(name))
                    && "delete".equals(keyId.invoke(keyData.invoke(key)))) return Color.WHITE;
        }
        return color;
    }

    private boolean handwritingDecoration(View keyboard, Object key) throws ReflectiveOperationException {
        String name = keyboard.getClass().getName();
        if (!HANDWRITING_T9.equals(name) && !HANDWRITING_T26.equals(name)) return false;
        // The host routes touch on these decorative keys to the handwriting recognizer.
        Object id = keyId.invoke(keyData.invoke(key));
        return !"return".equals(id) && !"delete".equals(id) && !"enter".equals(id);
    }

    private RectF keyFace(View view, Object key, Rect rect) throws ReflectiveOperationException {
        float bottom = shifted != null && (boolean) shifted.invoke(view) ? rect.bottom - (float) shadowHeight.invoke(key) : rect.bottom;
        // The segment controls own and reuse their bounds. Never resize their cached
        // rectangles in place when the key is subsequently pressed or redrawn.
        if (EMOJI_KEYBOARD.equals(view.getClass().getName())) {
            String id = (String) keyId.invoke(keyData.invoke(key));
            RectF aligned = KeyboardControls.emojiActionBounds(view, id);
            if (aligned != null) {
                keyFace.set(aligned);
                return keyFace;
            }
        } else if (SymbolCategories.isKeyboard(view)) {
            String id = (String) keyId.invoke(keyData.invoke(key));
            RectF aligned = SymbolCategories.returnBounds(view, id);
            if (aligned != null) {
                keyFace.set(aligned);
                return keyFace;
            }
        }
        keyFace.set(rect.left, rect.top, rect.right, bottom);
        if ((KEYS + "HandWriteKeyboard").equals(view.getClass().getName())
                && "delete".equals(keyId.invoke(keyData.invoke(key)))) {
            // Leave space above the rail without changing the native delete icon or vertical hit area.
            keyFace.inset(0f, handwritingDeleteInset(keyFace.height(), view.getResources().getDisplayMetrics().density));
        }
        return keyFace;
    }

    static float handwritingDeleteInset(float height, float density) {
        return Math.min(6f * density, height * .14f);
    }

    static void installCandidateHighlight(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> cell = Class.forName("com.tencent.wetype.plugin.hld.candidate.selfdraw.selfview.e", false, loader);
        Method color = method(cell, "k", int.class);
        Method highlightBounds = method(cell, "z", Rect.class, Rect.class);
        Method highlight = method(cell, "i", void.class, Context.class, Canvas.class, Rect.class);
        Method reference = method(cell, "q", int.class);
        Method host = method(cell, "x", View.class);
        // 60201 uses the same painter for selected, pressed and auxiliary candidates.
        // Keep their normal press feedback when the selected state cannot be identified.
        Field selected;
        try { selected = field(cell, "w", boolean.class); }
        catch (ReflectiveOperationException ignored) { selected = null; }
        final Field selectedState = selected;
        module.intercept(highlight, chain -> {
            KeyboardStyle style = module.style();
            if (style == null || style.animationRoot() == null) return chain.proceed();
            Object item = chain.getThisObject();
            if (Color.alpha((int) color.invoke(item)) == 0) return null;
            Rect rect = (Rect) highlightBounds.invoke(item, chain.getArg(2));
            if (rect == null || rect.isEmpty()) return chain.proceed();
            Context context = (Context) chain.getArg(0);
            float density = context.getResources().getDisplayMetrics().density;
            KeyAppearance option = style.appearance().getCandidates();
            if (option != null && (selectedState == null || !selectedState.getBoolean(item) ||
                    HostResources.referenceId((int) reference.invoke(item)) != 0x7f0900f3)) option = null;
            return style.material().at((View) host.invoke(item)).drawCandidate((Canvas) chain.getArg(1), rect.left, rect.top, rect.right, rect.bottom,
                    density, style.dark(), option) ? null : chain.proceed();
        });
    }

    static Method method(Class<?> type, String name, Class<?> returns, Class<?>... arguments)
            throws ReflectiveOperationException {
        Method method = type.getDeclaredMethod(name, arguments);
        if (method.getReturnType() != returns) throw new NoSuchMethodException(type.getName() + "." + name);
        method.setAccessible(true);
        return method;
    }

    private final class AlphaSymbolKeys {
        private final Field fade;
        private final Field textPaint;
        private final Method upperCase;
        private final Method contentVisible;
        private final Method mainText;
        private final Method prepareText;
        private boolean failed;
        private boolean reported;

        AlphaSymbolKeys(Class<?> drawer) throws ReflectiveOperationException {
            fade = field(drawer, "l", int.class);
            textPaint = field(drawer, "j", Paint.class);
            upperCase = method(owner.getReturnType(), "X", boolean.class);
            contentVisible = method(button, "l0", boolean.class);
            mainText = method(button, "R", String.class);
            prepareText = method(drawer, "k", void.class, button, boolean.class);
        }

        Object draw(XposedInterface.Chain chain) throws Throwable {
            KeyboardStyle style = module.style();
            if (style == null || failed) return chain.proceed();
            try {
                Object drawer = chain.getThisObject();
                View view = (View) owner.invoke(drawer);
                if (SYMBOL_CONTENT.equals(view.getClass().getName()) && style.draws(view)
                        && paint(style, view, drawer, chain.getArg(1), (Canvas) chain.getArg(0))) return null;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                failed = true;
                module.warn("Unable to draw the symbol bottom row", error);
            }
            return chain.proceed();
        }

        private boolean paint(KeyboardStyle style, View view, Object drawer, Object key, Canvas canvas)
                throws ReflectiveOperationException {
            // NormalAlphaDrawer has already calculated the fade against S5's fixed action keys.
            int alpha = fade.getInt(drawer);
            if (alpha == 0) return true;
            Rect rect = (Rect) bounds.invoke(key);
            if (rect == null || rect.isEmpty()) return false;
            KeyAppearance option = appearance(style, view, key);
            String text = null;
            Paint label = null;
            if ((boolean) contentVisible.invoke(key)) {
                prepareText.invoke(drawer, key, upperCase.invoke(view));
                text = (String) mainText.invoke(key);
                label = (Paint) textPaint.get(drawer);
                if (style.hasCustomInk()) applyInk(label, option);
            }

            int saved;
            if (alpha == 255) saved = canvas.save();
            else if (!option.getGeometry().getEnabled())
                saved = canvas.saveLayerAlpha(rect.left, rect.top, rect.right, rect.bottom, alpha);
            else {
                RectF face = keyFace(view, key, rect);
                float x = option.getGeometry().shiftX(face.width(), option.getSize());
                float y = option.getGeometry().shiftY(face.height(), option.getSize());
                KeyDrawing.resize(face, option);
                face.union(rect.left + x, rect.top + y, rect.right + x, rect.bottom + y);
                saved = canvas.saveLayerAlpha(face, alpha);
            }
            try {
                if (!drawKeyMaterial(style, view, key, rect, canvas, drawer)) return false;
                if (text != null && label != null) {
                    // Keep the original bitmap's label baseline and clipping in canvas coordinates.
                    if (option.getGeometry().getMovesInk()) {
                        RectF face = keyFace(view, key, rect);
                        KeyDrawing.moveInk(canvas, option, face.width(), face.height());
                    }
                    canvas.clipRect(rect);
                    if (option.getCustomContent() && KeyContent.draw(canvas, option,
                            rect.left, rect.top, rect.right, rect.bottom, style.dark())) return true;
                    Paint.FontMetrics metrics = label.getFontMetrics();
                    canvas.drawText(text, rect.exactCenterX(),
                            rect.exactCenterY() + metrics.leading - (metrics.ascent + metrics.descent) / 2f, label);
                }
            } finally {
                canvas.restoreToCount(saved);
            }
            if (!reported) {
                reported = true;
                module.trace("Symbol bottom row material applied");
            }
            return true;
        }
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type) throw new NoSuchFieldException(owner.getName() + "." + name);
        field.setAccessible(true);
        return field;
    }
}
