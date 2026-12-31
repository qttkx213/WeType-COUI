package local.wetype.couiglass;

import static local.wetype.couiglass.HostResources.hostId;

import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;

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
        // A standalone image/text button paints its background in View.draw. Tint only the
        // foreground. Composite cards draw the icon and label together in dispatchDraw.
        module.intercept(DrawHooks.method(ImageView.class, "onDraw", void.class, Canvas.class), this::drawButtonInk);
        module.intercept(DrawHooks.method(TextView.class, "onDraw", void.class, Canvas.class), this::drawButtonInk);
        module.intercept(DrawHooks.method(ViewGroup.class, "dispatchDraw", void.class, Canvas.class), chain -> {
            KeyboardStyle style = module.style();
            ViewGroup view = (ViewGroup) chain.getThisObject();
            if (style == null) return chain.proceed();
            SymbolPopup menu = style.layers().menuFor(view);
            if (menu != null) return menu.drawChildren(chain);
            FloatingKeyboard floating = style.layers().floatingFrame(view);
            if (floating != null) return floating.drawFrame(chain);
            int id = hostId(view);
            if (id == ExpandedCandidates.WORD_ITEM || id == ExpandedCandidates.PINYIN_ITEM)
                return CandidateAppearance.drawRow(chain, style, view, id);
            if (id == KeyboardStyle.TOOLBAR_REDUCE_GROUP) {
                View face = HostResources.find(view, KeyboardStyle.TOOLBAR_ITEM);
                IconButtonMotion.Press motion = style.motion().sample(face);
                if (motion != null && motion.getToolbarGroup() == view) {
                    return drawButton(chain, style, face, view, motion);
                }
            }
            // The keyword RecyclerView skips draw() when overscroll is disabled.
            if (id == KeyboardStyle.CLIPBOARD_KEYWORDS) {
                return style.drawClipboardKeywords(chain, view, (Canvas) chain.getArg(0));
            }
            if (!style.isInputRoot(view)) return style.hasCustomInk()
                    ? drawButtonInk(chain, style, view, id) : chain.proceed();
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
        if (style != null && view instanceof android.widget.HorizontalScrollView row) {
            ClipboardRowKind kind = ClipboardRowKind.forScroll(hostId(row));
            if (kind != null) return style.dispatchClipboardRow(chain, row, event, kind);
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

    private Object drawButtonInk(XposedInterface.Chain chain) throws Throwable {
        KeyboardStyle style = module.style();
        if (style == null || !style.hasCustomInk()) return chain.proceed();
        View view = (View) chain.getThisObject();
        // ToolbarLogo owns its complete draw pass, including geometry, tint and opacity.
        if (view instanceof ImageView image && image.getDrawable() instanceof ToolbarLogo) return chain.proceed();
        return drawButtonInk(chain, style, view, View.NO_ID);
    }

    private Object drawButtonInk(XposedInterface.Chain chain, KeyboardStyle style, View view, int groupId)
            throws Throwable {
        Drawable background = view.getBackground();
        if (view.getTag() == PanelKeys.TRAY_SYMBOLS) return chain.proceed();
        boolean leaf = view instanceof TextView || view instanceof ImageView;
        int targets = leaf ? style.appearance().getPanelInk() : 0;
        if ((targets & (PanelParts.ROWS | PanelParts.TRACKS)) != 0) {
            String role = PanelParts.inkId(view, targets);
            if (role != null && style.draws(view)) {
                KeyAppearance ink = style.appearance().drawingKey(role);
                if (!ink.getChangesInk()) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                int left = view.getScrollX(), top = view.getScrollY();
                int save = KeyDrawing.beginInk(canvas, ink, left, top, left + view.getWidth(), top + view.getHeight());
                try {
                    return chain.proceed();
                } finally {
                    canvas.restoreToCount(save);
                }
            }
        }
        boolean track = groupId == 0x7f0904af;
        if (track && !(background instanceof CandidateAppearance.SyllableTrack)) return chain.proceed();
        boolean child = false;
        boolean moveGroupOnly = track;
        View slot = view;
        ButtonBackground face = null;
        KeyAppearance key;
        if (groupId == 0x7f090553) {
            // Scale in the whole T9 row rather than clipping to a scrolled TextView's text box.
            View container = view;
            while (container.getParent() instanceof View parent && hostId(container) != 0x7f09055e) {
                if (parent.getTag() == PanelKeys.TRAY_SYMBOLS) return chain.proceed();
                container = parent;
            }
            if (hostId(container) != 0x7f09055e) return chain.proceed();
            key = style.keyAppearance(container, "tray_symbols");
            slot = container;
        } else {
            face = ButtonBackground.find(background);
            if (groupId == 0x7f0902d1) return chain.proceed(); // TextView owns shortcut ink.
            if (face != null || background instanceof CouiFabButton) {
                String id = style.toolId(view);
                key = style.keyAppearance(view, id);
                if (view instanceof ViewGroup && key.getCustomContent() && KeyContent.mixed(id)) {
                    // Shift the entire group once. Individual children still own the replacement ink.
                    moveGroupOnly = true;
                }
            } else {
                if ((targets & PanelParts.CARDS) == 0) return chain.proceed();
                key = cardChild(style, view);
                child = true;
            }
        }
        boolean move = !child && key.getGeometry().getMovesInk();
        if (moveGroupOnly ? !move : !key.getChangesInk()) return chain.proceed();
        Canvas canvas = (Canvas) chain.getArg(0);
        int saved = canvas.getSaveCount();
        try {
            if (move) {
                canvas.save();
                Rect bounds = face == null ? null : face.getBounds();
                if (bounds != null && !bounds.isEmpty()) KeyDrawing.moveInk(canvas, key, bounds.width(), bounds.height());
                else KeyDrawing.moveInk(canvas, key, slot.getWidth(), slot.getHeight());
            }
            if (moveGroupOnly) return chain.proceed();
            if (key.getCustomContent() && KeyContent.draw(canvas, key, 0, 0, view.getWidth(), view.getHeight(),
                    style.dark() || background instanceof CouiFabButton)) return null;
            KeyDrawing.beginInk(canvas, key, 0, 0, view.getWidth(), view.getHeight());
            return chain.proceed();
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private static KeyAppearance cardChild(KeyboardStyle style, View child) {
        View current = child;
        for (int i = 0; i < 4 && current.getParent() instanceof View parent; i++) {
            current = parent;
            if (ButtonBackground.find(parent.getBackground()) == null) continue;
            String id = style.toolId(parent);
            if (id == null || !KeyContent.mixed(id)) break;
            KeyAppearance key = style.keyAppearance(parent, id);
            // A card with no replacement is already tinted in the group pass.
            if (!key.getCustomContent()) break;
            return key.forChild(child instanceof TextView);
        }
        return KeyAppearance.DEFAULT;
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
        // PageMotion can record an outgoing frame after the host swaps the
        // toolbar vector and before the next pre-draw repair.
        if (view instanceof ImageView image) style.ensureLogo(image);
        IconButtonMotion.Press motion = style.motion().sample(view);
        if (motion == null || motion.getToolbarGroup() != null) return chain.proceed();
        return drawButton(chain, style, view, view, motion);
    }

    private Object drawButton(XposedInterface.Chain chain, KeyboardStyle style, View view, View owner,
                              IconButtonMotion.Press motion) throws Throwable {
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
        if (buttonFace != null && !buttonFace.liftMotion && view instanceof android.widget.TextView
                && ClipboardPreviewControls.ownsButton(view)) {
            // The center of a long preview can be several screens outside the scroll viewport.
            Rect visible = new Rect();
            if (view.getLocalVisibleRect(visible)) face.set(visible);
        }
        if (owner != view) {
            // Transform the entire editor item once, around the face rather than the badge.
            Rect bounds = new Rect();
            face.round(bounds);
            ((ViewGroup) owner).offsetDescendantRectToMyCoords(view, bounds);
            face.set(bounds);
        }
        KeyAppearance option = style.toolAppearance(view);
        KeyDrawing.resize(face, option);
        boolean standalone = logo && KeyContent.standaloneLogo("logo", option);
        if (standalone) {
            float inset = (100 - option.getTextSize()) * .005f;
            face.inset(face.width() * inset, face.height() * inset);
        }
        float density = view.getResources().getDisplayMetrics().density;
        float radius = standalone ? 0f : background instanceof SegmentedTabs tabs ? tabs.getOutlineRadius()
                : KeySurface.radius(face.width(), face.height(), density, option);
        boolean clipboard = card && (hostId(view) == KeyboardStyle.CLIPBOARD_ENTRY || hostId(view) == KeyboardStyle.PHRASE_ENTRY)
                || view.getParent() instanceof View parent && ClipboardRowKind.isMenu(hostId(parent));
        if (card) radius = Math.min(CouiGlass.groupRadius(density), Math.min(face.width(), face.height()) / 2f);
        // A full card (including its keyword list) must move above the native row's hard clip.
        if (!fab && (clipboard || !card && (buttonFace == null || buttonFace.liftMotion))
                && style.layers().lift(owner, view, face, radius, motion, chain, clipboard,
                        KeySurface.weight(option), standalone)) return null;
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
