package local.wetype.couiglass;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.BitmapDrawable;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.PopupWindow;

import io.github.libxposed.api.XposedInterface;

/** The live popup and the temporary, screen-sized resize preview have separate view roots. */
final class FloatingKeyboard implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    private static final String HOST = "com.tencent.wetype.plugin.hld.";
    private final KeyboardStyle style;
    final View body;
    final View frame;
    final View grip;
    private final View content;
    private final View normalFrame;
    private final float originalAlpha;
    private final Path hole = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private KeyboardBackdrop preview;
    private boolean dragging;
    private boolean previewDark;
    private boolean previewBlur;
    private BoardAppearance previewAppearance;

    private FloatingKeyboard(KeyboardStyle style, View frame, View content, View grip, View body) {
        this.style = style;
        this.frame = frame;
        normalFrame = ((ViewGroup) frame).getChildAt(0);
        originalAlpha = normalFrame.getAlpha();
        this.content = content;
        this.grip = grip;
        this.body = body;
    }

    static void install(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        // 59201/60201: the real popup already follows every move and size change (f.t0 -> a0).
        // Swapping it for a software snapshot discards the hardware contour and briefly loses blur.
        Class<?> manager = Class.forName(HOST + "float.f", false, loader);
        Class<?> host = Class.forName(HOST + "float.e", false, loader);
        var current = DrawHooks.method(manager, "H", host);
        var preview = DrawHooks.method(manager, "p0", void.class, Context.class, View.class, boolean.class);
        var alpha = DrawHooks.method(manager, "h0", void.class, float.class);
        module.intercept(preview, chain -> {
            KeyboardStyle style = module.style();
            if (style != null && style.layers().usingLiveGlass(current.invoke(chain.getThisObject()))) return null;
            return chain.proceed();
        });
        module.intercept(alpha, chain -> {
            // Leave window dismissal and explicit visibility changes alone. The host's 70% drag
            // fade applies to all the keys as well as the backdrop, breaking their contrast.
            KeyboardStyle style = module.style();
            if ((float) chain.getArg(0) == .7f && style != null
                    && style.layers().usingLiveGlass(current.invoke(chain.getThisObject()))) return null;
            return chain.proceed();
        });
    }

    boolean usingLiveGlass(Object host) {
        return content.getParent() == host && body.isAttachedToWindow()
                && content.getBackground() instanceof KeyboardBackdrop.Panel;
    }

    // 59201/60201: float.j -> float.e -> [frame(normal, edit), content(bar(grip), body)].
    // Generated IDs change on every opening. Do not match floatview.* symbol menus or float.c.
    static void shown(KeyboardStyle style, PopupWindow popup) {
        if (!popup.isShowing() || !popup.getClass().getName().startsWith(HOST + "float.")
                || !(popup.getContentView() instanceof ViewGroup host) || host.getChildCount() != 2
                || !(host.getChildAt(0) instanceof ViewGroup frame) || frame.getChildCount() != 2
                || !(frame.getChildAt(0) instanceof ImageView) || !(frame.getChildAt(1) instanceof ImageView)
                || !(host.getChildAt(1) instanceof ViewGroup content) || content.getChildCount() != 2
                || !(content.getChildAt(0) instanceof ViewGroup bar) || bar.getChildCount() != 1) return;
        View body = content.getChildAt(1);
        if (panelOf(body) != content || !(body instanceof ImageView)
                && !body.getClass().getName().equals(HOST + "view.ImeRootView")) return;
        FloatingKeyboard keyboard = new FloatingKeyboard(style, frame, content, bar.getChildAt(0), body);
        body.addOnAttachStateChangeListener(keyboard);
        if (body.isAttachedToWindow()) keyboard.onViewAttachedToWindow(body);
    }

    static View panelOf(View body) {
        return body.getParent() instanceof ViewGroup panel
                && panel.getClass().getName().equals(HOST + "view.ImeRadiusLinearLayout")
                && panel.getChildAt(1) == body && panel.getParent() instanceof View host
                && host.getClass().getName().startsWith(HOST + "float.") ? panel : null;
    }

    static float radius(float outline, float fallback, float limit) {
        return Math.min(outline > 0f ? outline : fallback, limit);
    }

    // Inset the raised face only where its corner would cross the rounded content clip.
    static int edgeInset(float panelRadius, float keyRadius, float clearance, float spareWidth) {
        int corner = CandidatePinyinLayout.cornerStart(Math.max(0f, panelRadius - keyRadius), clearance);
        return Math.min(corner, Math.max(0, (int) (spareWidth / 2f)));
    }

    int keyInset(float top, float bottom, float keyRadius, float width) {
        if (!(content.getBackground() instanceof KeyboardBackdrop.Panel panel)) return 0;
        float clearance = Math.min(body.getTop() + top, content.getHeight() - body.getTop() - bottom);
        return edgeInset(panel.radius(), keyRadius, clearance, body.getWidth() - width);
    }

    static void invalidateFrame(View panel) {
        if (panel.getParent() instanceof ViewGroup host && host.getChildCount() > 0) {
            host.getChildAt(0).invalidate();
        }
    }

    @Override public void onViewAttachedToWindow(View view) {
        style.layers().attachFloating(this);
        if (body instanceof ImageView) body.getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        style.layers().detachFloating(this);
    }

    void dispose() {
        body.removeOnAttachStateChangeListener(this);
        normalFrame.setAlpha(originalAlpha);
        if (body instanceof ImageView && body.getViewTreeObserver().isAlive()) {
            body.getViewTreeObserver().removeOnPreDrawListener(this);
        }
        if (preview != null) preview.restore();
        preview = null;
        frame.invalidate();
        grip.invalidate();
    }

    @Override public boolean onPreDraw() {
        try {
            syncPreview();
        } catch (RuntimeException | LinkageError failure) {
            // This callback runs outside the protected hook. Fall back to the native preview.
            Log.w("WeTypeCOUI", "Unable to style floating resize preview", failure);
            style.layers().detachFloating(this);
        }
        return true;
    }

    private void syncPreview() {
        if (!body.isShown()) {
            if (preview != null) preview.restore();
            preview = null;
            return;
        }
        if (content.getWidth() <= 0 || content.getHeight() <= 0) return;
        WindowManager manager = body.getContext().getSystemService(WindowManager.class);
        boolean blur = manager != null && manager.isCrossWindowBlurEnabled();
        if (preview == null || preview.needsRepair() || previewDark != style.dark() || previewBlur != blur
                || previewAppearance != style.appearance()) {
            if (preview == null) preview = new KeyboardBackdrop(null, body);
            previewDark = style.dark();
            previewBlur = blur;
            previewAppearance = style.appearance();
            preview.apply(previewDark, blur, null, previewAppearance);
        }
        // The host captures ImeRootView (not the grip or panel) in ARGB_8888, then marks
        // each new image opaque. Preserve its transparent pixels over the preview's own glass.
        if (content.getBackground() instanceof KeyboardBackdrop.Panel
                && ((ImageView) body).getDrawable() instanceof BitmapDrawable image) {
            Bitmap bitmap = image.getBitmap();
            if (bitmap != null && !bitmap.isRecycled() && bitmap.getConfig() == Bitmap.Config.ARGB_8888
                    && !bitmap.hasAlpha()) {
                bitmap.setHasAlpha(true);
                body.invalidate();
            }
        }
    }

    Object drawFrame(XposedInterface.Chain chain) throws Throwable {
        if (!(content.getBackground() instanceof KeyboardBackdrop.Panel panel)) {
            normalFrame.setAlpha(originalAlpha);
            return chain.proceed();
        }
        // The light theme's permanent nine-patch extends outside the glass. Only the second
        // sibling is the real edit hint; its alpha and delayed fade belong to WeType.
        if (normalFrame.getAlpha() != 0f) normalFrame.setAlpha(0f);
        // The edit hint has an opaque center. Keep only its outer shadow and animated
        // resize handles, without interfering with the host's interception or hit rectangles.
        float x = content.getX() - frame.getX();
        float y = content.getY() - frame.getY();
        hole.rewind();
        hole.addRoundRect(x, y, x + content.getWidth(), y + content.getHeight(),
                panel.radius(), panel.radius(), Path.Direction.CW);
        Canvas canvas = (Canvas) chain.getArg(0);
        int saved = canvas.save();
        try {
            canvas.clipOutPath(hole);
            return chain.proceed();
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    void observeDrag(View view, MotionEvent event, boolean handled) {
        if (grip.getParent() != view) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> dragging = handled;
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false;
            default -> { return; }
        }
        grip.invalidate();
    }

    boolean drawGrip(Canvas canvas) {
        if (!(content.getBackground() instanceof KeyboardBackdrop.Panel)) return false;
        // COUI 17 BottomSheet.SheetDragHandle, centered in the existing WeType touch target.
        float density = grip.getResources().getDisplayMetrics().density;
        float x = grip.getWidth() * .5f, y = grip.getHeight() * .5f;
        float half = Math.min(x, 18f * density), radius = Math.min(y, 2f * density);
        paint.setColor(style.dark() ? 0x40FFFFFF : 0x29000000);
        if (dragging) paint.setAlpha(paint.getAlpha() * 2);
        canvas.drawRoundRect(x - half, y - radius, x + half, y + radius, radius, radius, paint);
        return true;
    }
}
