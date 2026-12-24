package local.wetype.couiglass;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

/** Fit the live keyboard inside the glass, leaving the grip and resize frame at full width. */
final class FloatingKeyInsets {
    private final ViewGroup body;
    private final Rect face = new Rect();
    private Method findKey, bounds, t9, shadow;
    private float appliedScale = 1f;

    FloatingKeyInsets(ViewGroup body) {
        this.body = body;
        try {
            Class<?> keyboard = Class.forName("com.tencent.wetype.plugin.hld.keyboard.selfdraw.o",
                    false, body.getClass().getClassLoader());
            findKey = HostMembers.keyLookup(keyboard);
            bounds = DrawHooks.method(findKey.getReturnType(), "t", Rect.class);
            t9 = HostMembers.t9Geometry(keyboard, findKey);
            shadow = DrawHooks.method(findKey.getReturnType(), "Z", float.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            findKey = null;
        }
    }

    void apply(View panel) {
        if (body.getParent() != panel || body.getScaleX() != appliedScale) return;
        int bottomMargin = panel.getHeight() - body.getBottom();
        int width = body.getWidth();
        float right = 0f, bottom = 0f;
        // The host reserves a resize strip below ImeRootView. The key face has its own
        // smaller gaps inside that view, which can change independently during a resize.
        if (findKey != null) {
            try {
                View keyboard = findKeyboard(body);
                Object enter = keyboard == null ? null : findKey.invoke(keyboard, "enter", false);
                if (enter != null) {
                    face.set((Rect) bounds.invoke(enter));
                    body.offsetDescendantRectToMyCoords(keyboard, face);
                    right = width - face.right;
                    bottom = body.getHeight() - face.bottom;
                    if ((boolean) t9.invoke(keyboard)) bottom += (float) shadow.invoke(enter);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                findKey = null;
            }
        }
        // WeType computes key rectangles from popup width, not measured child width.
        // A centered View transform keeps native touch dispatch and lifted keys aligned.
        appliedScale = scale(width, bottomMargin, right, bottom);
        body.setScaleX(appliedScale);
    }

    private View findKeyboard(View view) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0) return null;
        if (findKey.getDeclaringClass().isInstance(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View keyboard = findKeyboard(group.getChildAt(i));
                if (keyboard != null) return keyboard;
            }
        }
        return null;
    }

    static float scale(int width, int margin, float right, float bottom) {
        if (margin <= 0 || width <= 2 * margin) return 1f;
        // Ignore stale bounds during page changes and keyboards without a corner Enter key.
        if (right < 0 || bottom < 0 || right > margin || bottom > margin) {
            return (width - 2f * margin) / width;
        }
        float span = width - 2f * right;
        float target = width - 2f * (margin + bottom);
        return target > 0f ? Math.min(1f, target / span) : 1f;
    }

    void restore() {
        if (body.getScaleX() == appliedScale) body.setScaleX(1f);
        appliedScale = 1f;
    }
}
