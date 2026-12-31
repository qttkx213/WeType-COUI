/* Regional blur setup adapted from mos-input-glass, Apache-2.0.
 * See THIRD_PARTY_NOTICES.md for the upstream revision and copyright.
 */
package local.wetype.couiglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.util.Log;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

final class KeyboardBackdrop {
    private static final String TAG = "WeTypeCOUI";
    private final Window window;
    private final View root;
    private final FloatingKeyInsets floatingInsets;
    private final Outline floatingOutline = new Outline();
    private ViewOutlineProvider hostOutline;
    private boolean hostClipped;
    private final ViewOutlineProvider customOutline = new ViewOutlineProvider() {
        @Override public void getOutline(View view, Outline outline) {
            if (hostOutline != null) hostOutline.getOutline(view, outline);
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corners.top());
        }
    };
    private final ColorDrawable transparent = new ColorDrawable(Color.TRANSPARENT);
    private Drawable originalRoot;
    private Drawable originalWindow;
    private Panel installedRoot;
    private Drawable installedWindow;
    private boolean blurFailed;
    private boolean reportedReuse;
    private boolean usedBlur;
    private View noteBack;
    private View noteSwitcher;
    private RenderEffect noteIconTint;
    private boolean noteIconsDark;
    private final int[] panelLocation = new int[2];
    private Corners corners;
    private boolean dark;
    private float density;
    private int blurPercent;
    private int panelColor;

    KeyboardBackdrop(Window window, View root) {
        // Only the docking indicator stays in the IME window. The popup owns a separate
        // ViewRootImpl and the glass extends above the input view to include its grip.
        View panel = FloatingKeyboard.panelOf(root);
        this.window = panel == null ? window : null;
        this.root = panel == null ? root : panel;
        floatingInsets = panel != null && root instanceof ViewGroup body ? new FloatingKeyInsets(body) : null;
    }

    boolean apply(boolean dark, boolean enabled, EditorInfo editor, BoardAppearance appearance) {
        if (root.getWidth() <= 0 || root.getHeight() <= 0 || !root.isAttachedToWindow()) return false;
        if (hasExistingBlur()) {
            restore();
            if (!reportedReuse) {
                reportedReuse = true;
                Log.i(TAG, "Existing WeType window blur detected");
            }
            return false;
        }
        float density = root.getResources().getDisplayMetrics().density;
        BoardPicture picture = appearance.getPicture();
        if (picture != null && !picture.getEnabled()) picture = null;
        boolean blur = picture == null && enabled && !blurFailed && root.isHardwareAccelerated()
                && (window == null || !lacksSampleableContent(editor));
        // An explicitly sharp background keeps the translucent tint on devices with blur support.
        int tint = appearance.panelColor(dark, blur || picture != null);
        blur = blur && appearance.getBlur() > 0;
        Corners nextCorners = corners(density, appearance);
        Drawable background = root.getBackground();
        if (installedRoot == null || background != installedRoot) originalRoot = background;
        if (installedRoot == null || this.dark != dark || this.density != density
                || !nextCorners.equals(corners) || usedBlur != blur
                || blurPercent != appearance.getBlur() || panelColor != tint) {
            if (installedRoot != null) installedRoot.setVisible(false, false);
            blurPercent = appearance.getBlur();
            Drawable region = blur ? createBlurDrawable(density, nextCorners) : null;
            usedBlur = region != null;
            corners = nextCorners;
            this.dark = dark;
            this.density = density;
            panelColor = blur && !usedBlur ? appearance.panelColor(dark, false) : tint;
            installedRoot = new Panel(region, corners, panelColor, density, dark, blurPercent);
            KeyboardStyle.invalidateTree(root);
        }
        installedRoot.setHighlight(appearance.getHighLight());
        installedRoot.setPicture(picture);
        if (background != installedRoot) {
            KeyboardStyle.setBackground(root, installedRoot);
            if (window == null) FloatingKeyboard.invalidateFrame(root);
        }
        if (window == null) syncOutline(appearance.getFloatingCorner() != null, background != installedRoot);
        if (floatingInsets != null) floatingInsets.apply(root);
        if (window == null) return true;

        View decor = window.peekDecorView();
        if (decor != null && decor != root && decor.getBackground() != installedWindow) {
            originalWindow = decor.getBackground();
            window.setBackgroundDrawable(transparent);
            installedWindow = decor.getBackground();
        }
        updateNotesNavTint(decor, editor, dark);
        return true;
    }

    boolean needsRepair() {
        View decor = window == null ? null : window.peekDecorView();
        return installedRoot != null && (root.getBackground() != installedRoot
                || decor != null && decor != root && decor.getBackground() != installedWindow);
    }

    void restore() {
        if (window == null) syncOutline(false, false);
        if (floatingInsets != null) floatingInsets.restore();
        restoreNoteNavTint();
        usedBlur = false;
        if (installedRoot != null && root.getBackground() == installedRoot) {
            KeyboardStyle.setBackground(root, originalRoot);
            if (window == null) FloatingKeyboard.invalidateFrame(root);
        }
        View decor = window == null ? null : window.peekDecorView();
        if (installedWindow != null && decor != null && decor.getBackground() == installedWindow) {
            window.setBackgroundDrawable(originalWindow);
        }
        if (installedRoot != null) installedRoot.setVisible(false, false);
        originalRoot = null;
        originalWindow = null;
        installedRoot = null;
        installedWindow = null;
    }

    private void updateNotesNavTint(View decor, EditorInfo editor, boolean dark) {
        if (decor == null || !decor.isHardwareAccelerated() || editor == null
                || !("com.coloros.note".equals(editor.packageName) || "com.oplus.aipaper".equals(editor.packageName))) {
            restoreNoteNavTint();
            return;
        }
        View back = nativeNavButton(decor, "input_method_nav_back");
        View switcher = nativeNavButton(decor, "input_method_nav_ime_switcher");
        if (noteIconTint != null && dark == noteIconsDark && back == noteBack && switcher == noteSwitcher) return;
        restoreNoteNavTint();
        if (back == null && switcher == null) return;
        // Tint the existing IME buttons after drawing. App bar appearance can recolor the
        // stock drawables asynchronously; it must not hide these buttons against our palette.
        noteIconTint = RenderEffect.createColorFilterEffect(new PorterDuffColorFilter(
                dark ? 0xFFECECEF : 0xFF4E4E54, PorterDuff.Mode.SRC_IN));
        noteIconsDark = dark;
        noteBack = back;
        noteSwitcher = switcher;
        if (back != null) back.setRenderEffect(noteIconTint);
        if (switcher != null) switcher.setRenderEffect(noteIconTint);
    }

    private static View nativeNavButton(View decor, String name) {
        int id = decor.getResources().getIdentifier(name, "id", "android");
        View button = id != 0 ? decor.findViewById(id) : null;
        return button != null && button.getClass().getName().startsWith("android.inputmethodservice.navigationbar.")
                ? button : null;
    }

    void restoreNoteNavTint() {
        if (noteBack != null) noteBack.setRenderEffect(null);
        if (noteSwitcher != null) noteSwitcher.setRenderEffect(null);
        noteBack = noteSwitcher = null;
        noteIconTint = null;
    }

    // adjustResize editors that the overlay compat is not currently keeping full-window leave no
    // app content behind the keyboard, so the compositor blur would sample wallpaper/black. Fall
    // back to the opaque neutral base using the same corner geometry instead.
    private static boolean lacksSampleableContent(EditorInfo editor) {
        return WeTypeModule.editorResizesAway(editor) && !WeTypeModule.editorContentKept();
    }

    // The host normally clips the whole popup to its own rounded outline. Changing only
    // the background would leave the old cutouts at small or zero radii.
    private void syncOutline(boolean custom, boolean changed) {
        if (custom) {
            if (root.getOutlineProvider() != customOutline) {
                hostOutline = root.getOutlineProvider();
                hostClipped = root.getClipToOutline();
                root.setOutlineProvider(customOutline);
            } else if (changed) root.invalidateOutline();
            if (!root.getClipToOutline()) root.setClipToOutline(true);
        } else if (root.getOutlineProvider() == customOutline) {
            root.setOutlineProvider(hostOutline);
            root.setClipToOutline(hostClipped);
            hostOutline = null;
        }
    }

    float topRadius() { return corners == null ? 0f : corners.top(); }

    // In a floating window the wallpaper begins above the input root, at the grip.
    View pictureHost() { return root; }
    boolean pictureDark() { return dark; }

    private Corners corners(float density, BoardAppearance appearance) {
        float maxCorner = Math.min(root.getWidth(), root.getHeight()) / 2f;
        if (window == null) {
            floatingOutline.setEmpty();
            ViewOutlineProvider provider = root.getOutlineProvider() == customOutline ? hostOutline : root.getOutlineProvider();
            if (provider != null) provider.getOutline(root, floatingOutline);
            float original = FloatingKeyboard.radius(floatingOutline.getRadius(), 20f * density, maxCorner);
            float radius = appearance.floatingCornerPx(density, original, maxCorner);
            return new Corners(radius, radius, radius);
        }
        // Never feed a user-selected radius to the two physical screen corners.
        float top = appearance.topCornerPx(density, maxCorner);
        WindowInsets insets = root.getRootWindowInsets();
        if (insets == null) return new Corners(top, 0f, 0f);
        root.getLocationInWindow(panelLocation);
        int left = panelLocation[0];
        int right = left + root.getWidth();
        int bottom = panelLocation[1] + root.getHeight();
        return new Corners(top,
                bottomCorner(insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT), left, bottom, true, maxCorner),
                bottomCorner(insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT), right, bottom, false, maxCorner));
    }

    private static float bottomCorner(RoundedCorner corner, int side, int bottom, boolean left, float limit) {
        if (corner == null) return 0f;
        Point center = corner.getCenter();
        int radius = corner.getRadius();
        int outerSide = center.x + (left ? -radius : radius);
        int outerBottom = center.y + radius;
        if (Math.abs(side - outerSide) > 1 || Math.abs(bottom - outerBottom) > 1) return 0f;
        return Math.min(radius, limit);
    }

    private record Corners(float top, float bottomLeft, float bottomRight) {
        float[] radii() {
            return new float[]{top, top, top, top, bottomRight, bottomRight, bottomLeft, bottomLeft};
        }
    }

    // Only Android's compositor can sample the app below the screen-sized IME window.
    private Drawable createBlurDrawable(float density, Corners corners) {
        Drawable blur = null;
        try {
            Object viewRoot = View.class.getMethod("getViewRootImpl").invoke(root);
            if (viewRoot == null) return null;
            Method createRegion = viewRoot.getClass().getMethod("createBackgroundBlurDrawable");
            blur = (Drawable) createRegion.invoke(viewRoot);
            Class<?> type = blur.getClass();
            type.getMethod("setCornerRadius", float.class, float.class, float.class, float.class)
                    .invoke(blur, corners.top(), corners.top(), corners.bottomLeft(), corners.bottomRight());
            type.getMethod("setColor", int.class).invoke(blur, Color.TRANSPARENT);
            // One window sample covers the toolbar and keys throughout press and page animations.
            type.getMethod("setBlurRadius", int.class).invoke(blur, Math.round(30f * density * blurPercent / 50f));
            Log.i(TAG, "Applied regional IME blur");
            return blur;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (blur != null) blur.setVisible(false, false);
            blurFailed = true;
            Log.w(TAG, "Regional blur unavailable; using panel tint", failure);
            return null;
        }
    }

    static final class Panel extends DrawableWrapper {
        private final Corners corners;
        private final int color;
        private final KeyboardPanelLight light;
        private final int blurPercent;
        private final Path shape = new Path();
        private int alpha = 255;
        private int highlight = 100;
        private BoardPicture picture;

        Panel(Drawable blur, Corners corners, int color, float density, boolean dark, int blurPercent) {
            super(blur);
            this.corners = corners;
            this.color = color;
            this.blurPercent = blurPercent;
            light = new KeyboardPanelLight(density, dark, this::invalidateSelf);
        }

        float radius() { return corners.top(); }

        void setHighlight(int value) {
            if (highlight == value) return;
            highlight = value;
            invalidateSelf();
        }

        void setPicture(BoardPicture value) {
            if (java.util.Objects.equals(picture, value)) return;
            picture = value;
            invalidateSelf();
        }

        @Override protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            shape.rewind();
            if (!bounds.isEmpty()) {
                shape.addRoundRect(0f, 0f, bounds.width(), bounds.height(), corners.radii(), Path.Direction.CW);
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            if (canvas.isHardwareAccelerated()) super.draw(canvas);
            int saved = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            light.draw(canvas, shape, bounds.width(), bounds.height(), corners.top(), corners.bottomLeft(),
                    corners.bottomRight(), CouiPalette.fade(color, alpha), highlight, picture, blurPercent, alpha);
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) {
            if (this.alpha == alpha) return;
            this.alpha = alpha;
            super.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public int getAlpha() { return alpha; }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private boolean hasExistingBlur() {
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            if ((params.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0
                    && params.getBlurBehindRadius() > 0) return true;
            if (hasWindowBlurRadius(window.peekDecorView())) return true;
        }
        for (View v = root; v != null; v = v.getParent() instanceof View parent ? parent : null) {
            if (v.getBackground() != installedRoot && isBlurDrawable(v.getBackground())) return true;
            if (isBlurDrawable(v.getForeground())) return true;
        }
        return containsChildBlur(root);
    }

    private boolean containsChildBlur(View view) {
        if (!(view instanceof ViewGroup group)) return false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (isBlurDrawable(child.getBackground()) || isBlurDrawable(child.getForeground())
                    || containsChildBlur(child)) return true;
        }
        return false;
    }

    static boolean isBlurDrawable(Drawable drawable) {
        if (drawable == null) return false;
        if (drawable.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("blurdrawable")) return true;
        if (drawable instanceof DrawableWrapper wrapper) return isBlurDrawable(wrapper.getDrawable());
        if (drawable instanceof LayerDrawable layers) {
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (isBlurDrawable(layers.getDrawable(i))) return true;
            }
        }
        Drawable current = drawable.getCurrent();
        return current != drawable && isBlurDrawable(current);
    }

    private static boolean hasWindowBlurRadius(View decor) {
        if (decor == null) return false;
        for (Class<?> type = decor.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField("mBackgroundBlurRadius");
                field.setAccessible(true);
                return field.getInt(decor) > 0;
            } catch (NoSuchFieldException ignored) {
                // OEM DecorView subclasses can inherit the AOSP field.
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                return false;
            }
        }
        return false;
    }
}
