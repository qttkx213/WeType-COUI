package local.wetype.couiglass;

import static local.wetype.couiglass.HostResources.hostId;

import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupWindow;

import io.github.libxposed.api.XposedInterface;

/** Platform View hooks do not depend on WeType's obfuscated Canvas key renderer. */
final class ViewHooks {
    private final WeTypeModule module;
    private boolean motionFailureReported;

    ViewHooks(WeTypeModule module) { this.module = module; }

    void install() throws ReflectiveOperationException {
        module.intercept(DrawHooks.method(View.class, "dispatchTouchEvent", boolean.class, MotionEvent.class),
                chain -> chain.getThisObject() instanceof ViewGroup ? chain.proceed() : dispatchViewButton(chain));
        module.intercept(DrawHooks.method(ViewGroup.class, "dispatchTouchEvent", boolean.class, MotionEvent.class),
                this::dispatchViewButton);
        module.intercept(DrawHooks.method(View.class, "draw", void.class, Canvas.class), this::drawViewButton);
        module.intercept(DrawHooks.method(ViewGroup.class, "dispatchDraw", void.class, Canvas.class), chain -> {
            KeyboardStyle style = module.style();
            ViewGroup view = (ViewGroup) chain.getThisObject();
            if (style == null) return chain.proceed();
            FloatingKeyboard floating = style.layers().floatingFrame(view);
            if (floating != null) return floating.drawFrame(chain);
            // The keyword RecyclerView skips draw() when overscroll is disabled.
            if (hostId(view) == KeyboardStyle.CLIPBOARD_KEYWORDS) {
                return style.drawClipboardKeywords(chain, view, (Canvas) chain.getArg(0));
            }
            if (!style.isInputRoot(view)) return chain.proceed();
            return style.pages().draw(chain, view, (Canvas) chain.getArg(0));
        });
        module.intercept(DrawHooks.method(View.class, "setVisibility", void.class, int.class), chain -> {
            KeyboardStyle style = module.style();
            if (style != null) style.layers().popupVisibilityChanging((View) chain.getThisObject(), (int) chain.getArg(0));
            return chain.proceed();
        });
        module.intercept(DrawHooks.method(PopupWindow.class, "showAtLocation", void.class,
                View.class, int.class, int.class, int.class), chain -> {
            Object result = chain.proceed();
            KeyboardStyle style = module.style();
            if (style != null) FloatingKeyboard.shown(style, (PopupWindow) chain.getThisObject());
            return result;
        });
    }

    private void resetMotion(KeyboardStyle style, Throwable error) {
        style.motion().clear();
        if (!motionFailureReported) {
            motionFailureReported = true;
            module.warn("COUI View motion failed", error);
        }
    }

    private Object dispatchViewButton(XposedInterface.Chain chain) throws Throwable {
        View view = (View) chain.getThisObject();
        MotionEvent event = (MotionEvent) chain.getArg(0);
        KeyboardStyle style = module.style();
        if (style != null && view instanceof android.widget.HorizontalScrollView row
                && hostId(view) == KeyboardStyle.CLIPBOARD_ACTION_SCROLL) {
            return style.dispatchClipboardRow(chain, row, event);
        }
        if (style != null && style.isInputRoot(view)) {
            boolean editorCheckDragged = false;
            try {
                style.motion().update(view, event);
                editorCheckDragged = style.trackEditorCheck(event);
            } catch (RuntimeException | LinkageError error) {
                resetMotion(style, error);
            }
            if (editorCheckDragged) {
                KeyboardControls.cancelNativeTouch(chain, event);
                return true;
            }
            return chain.proceed();
        }
        if (style != null && event.getActionMasked() == MotionEvent.ACTION_CANCEL
                && view.getParent() != null && view.getParent() == style.layers().expandedCandidates().getWordList()) {
            try {
                // The native grid can take over a drag without cancelling the IME root's gesture.
                IconButtonMotion.Press press = style.motion().sample(view);
                if (press != null && press.getPointerId() >= 0) press.release(null);
            } catch (RuntimeException | LinkageError error) {
                resetMotion(style, error);
            }
        }
        Object handled = view.getBackground() instanceof SegmentedTabs tabs
                ? tabs.dispatch(chain, event) : chain.proceed();
        if (style != null) {
            try {
                style.layers().observeFloatingDrag(view, event, Boolean.TRUE.equals(handled));
                style.observeButton(view, event, Boolean.TRUE.equals(handled));
            } catch (RuntimeException | LinkageError error) {
                resetMotion(style, error);
            }
        }
        return handled;
    }

    private Object drawViewButton(XposedInterface.Chain chain) throws Throwable {
        View view = (View) chain.getThisObject();
        KeyboardStyle style = module.style();
        if (style == null) return chain.proceed();
        FloatingKeyboard floating = style.layers().floatingGrip(view);
        if (floating != null && floating.drawGrip((Canvas) chain.getArg(0))) return null;
        if (style.layers().ownsPopup(view)) {
            return style.layers().drawPopup(chain);
        }
        IconButtonMotion.Press motion = style.motion().sample(view);
        if (motion == null) return chain.proceed();
        boolean logo = view instanceof ImageView image && image.getDrawable() instanceof ToolbarLogo;
        Drawable background = view.getBackground();
        ButtonBackground buttonFace = ButtonBackground.find(background);
        boolean card = background instanceof GroupCard;
        boolean fab = background instanceof CouiFabButton;
        if (!logo && buttonFace == null && !card && !fab && !(background instanceof SegmentedTabs)) return chain.proceed();
        RectF face = background instanceof SegmentedTabs tabs ? new RectF(tabs.touchBounds())
                : new RectF(0f, 0f, view.getWidth(), view.getHeight());
        if (buttonFace != null && background instanceof InsetDrawable inset) {
            Insets padding = inset.getOpticalInsets();
            face.set(padding.left, padding.top, face.right - padding.right, face.bottom - padding.bottom);
        }
        float density = view.getResources().getDisplayMetrics().density;
        float radius = background instanceof SegmentedTabs tabs ? tabs.getOutlineRadius()
                : KeySurface.radius(face.width(), face.height(), density);
        boolean clipboard = card && hostId(view) == KeyboardStyle.CLIPBOARD_ENTRY
                || view.getParent() instanceof View parent && hostId(parent) == ClipboardRows.ACTIONS;
        if (card) radius = Math.min(CouiGlass.groupRadius(density), Math.min(face.width(), face.height()) / 2f);
        // A full card (including its keyword list) must move above the native row's hard clip.
        if (!fab && (clipboard || !card && (buttonFace == null || buttonFace.liftMotion))
                && style.layers().lift(view, view, face, radius, motion, chain, clipboard)) return null;
        if (face.isEmpty()) return chain.proceed();
        Canvas canvas = (Canvas) chain.getArg(0);
        int saved = canvas.save();
        try {
            motion.transform(canvas, face.centerX(), face.centerY());
            return chain.proceed();
        } finally {
            canvas.restoreToCount(saved);
        }
    }
}
