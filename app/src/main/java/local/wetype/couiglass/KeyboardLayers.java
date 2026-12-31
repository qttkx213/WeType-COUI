package local.wetype.couiglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;

/** Draws moving keys above the keyboard and filters the content behind their faces. */
final class KeyboardLayers {
    private final KeyboardStyle style;
    private final RenderNode keyboard = new RenderNode("WeType keyboard content");
    private final CouiBackdropBlur blurred = new CouiBackdropBlur();
    private final RenderNode behindPopup = new RenderNode("WeType keyboard with lifted keys");
    private final CouiBackdropBlur popupBlur = new CouiBackdropBlur();
    private final Path popupMask = new Path();
    private final CandidateGridBackdrop candidateGrid = new CandidateGridBackdrop();
    private final ExpandedCandidates expandedCandidates;
    private final Map<Object, LiftedKey> lifted = new IdentityHashMap<>();
    private final List<LiftedKey> foreground = new ArrayList<>();
    private final Path blurMask = new Path();
    private final Path pictureMask = new Path();
    private final Path facePath = new Path();
    private final Path previewClip = new Path();
    private final ListEdgeFade previewFade = new ListEdgeFade(true);
    private final RectF faceBounds = new RectF();
    private final Rect visibleFace = new Rect();
    private final Matrix previewFit = new Matrix();
    private View root;
    private View dockedRoot;
    private FloatingKeyboard floating;
    private FloatingKeyboard resize;
    private SymbolPopup popup;
    private boolean recording;

    KeyboardLayers(KeyboardStyle style) {
        this.style = style;
        expandedCandidates = new ExpandedCandidates(style);
        keyboard.setClipToBounds(false);
        behindPopup.setClipToBounds(false);
    }

    void bind(View view) {
        root = view;
        if (view == null) clearFloating();
    }

    boolean hasFloatingRoot() { return floating != null; }

    boolean usingLiveGlass(Object host) {
        return floating != null && floating.usingLiveGlass(host);
    }

    // InputMethodService.setInputView/onWindowShown can run again with just the dock indicator.
    boolean keepFloatingRoot(View input) {
        if (floating == null || input == root) return false;
        dockedRoot = input;
        return true;
    }

    void attachFloating(FloatingKeyboard next) {
        if (next.body instanceof ImageView) {
            if (resize != null) resize.dispose();
            resize = next;
            return;
        }
        View dock = floating == null ? root : dockedRoot;
        clearFloating();
        // Keep the drag strip out of page snapshots, key recording and motion coordinates.
        style.bind(next.body);
        dockedRoot = dock;
        floating = next;
    }

    void detachFloating(FloatingKeyboard old) {
        if (old == resize) {
            resize.dispose();
            resize = null;
        } else if (old == floating) {
            View dock = dockedRoot;
            clearFloating();
            if (dock != null) style.bind(dock);
            else style.unbind();
        }
    }

    private void clearFloating() {
        if (floating != null) floating.dispose();
        if (resize != null) resize.dispose();
        floating = resize = null;
        dockedRoot = null;
    }

    FloatingKeyboard floatingFrame(View view) {
        if (floating != null && view == floating.frame) return floating;
        return resize != null && view == resize.frame ? resize : null;
    }

    void observeFloatingDrag(View view, MotionEvent event, boolean handled) {
        if (floating != null) floating.observeDrag(view, event, handled);
    }

    FloatingKeyboard floatingGrip(View view) {
        if (floating != null && view == floating.grip) return floating;
        return resize != null && view == resize.grip ? resize : null;
    }

    void syncCandidateGrid() {
        expandedCandidates.sync(root);
        candidateGrid.sync(style, root, expandedCandidates.getWordList(), expandedCandidates.getDeleteKey());
    }
    ExpandedCandidates expandedCandidates() { return expandedCandidates; }
    CandidateGridBackdrop candidateGrid() { return candidateGrid; }

    void openPopup(View view, View body, Rect sourceKey, boolean bubble) {
        if (root == null || !root.isHardwareAccelerated() || !(view.getParent() instanceof ViewGroup)) return;
        SymbolPopup previous = popup;
        if (previous != null) previous.dispose();
        popup = new SymbolPopup(root, view, body, sourceKey, bubble);
        if (bubble && previous != null) popup.resumeBubble(previous);
        if (view.getVisibility() == View.VISIBLE) popup.open();
    }

    void closePopup(View view) {
        SymbolPopup active = popup;
        if (active == null || active.getView() != view) return;
        active.close(() -> {
            if (popup == active) popup = null;
            active.dispose();
        });
    }

    void popupVisibilityChanging(View view, int visibility) {
        if (popup == null || popup.getView() != view || popup.getClosing() || view.getVisibility() == visibility) return;
        if (visibility == View.VISIBLE) popup.open();
        else if (view.getVisibility() == View.VISIBLE) {
            // w$y temporarily sets the SAME preview GONE when the finger slides down.
            // Keep owning its drawable until u.t unmounts it so a second upward swipe
            // cannot expose the host outline and stem through the glass.
            if (popup.getBubble()) popup.close(null);
            else closePopup(view);
        }
    }

    SymbolPopup popupFor(View view) {
        if (popup != null && popup.getView() == view) return popup;
        SymbolPopup stroke = expandedCandidates.strokePopup();
        return stroke != null && stroke.getView() == view ? stroke : null;
    }

    boolean ownsPopup(View view) { return popupFor(view) != null; }

    SymbolPopup menuFor(View view) {
        return popup != null && popup.getView() == view && !popup.getBubble() ? popup : null;
    }

    boolean holdingMenu() {
        return popup != null && !popup.getBubble() && !popup.getClosing() && popup.getDisplaying();
    }

    void invalidatePopup(View view) {
        SymbolPopup active = popupFor(view);
        if (active != null) active.invalidate();
    }

    void observePopupTouch(View view, View source, MotionEvent event, int index) {
        SymbolPopup active = popupFor(view);
        if (active != null) active.observeTouch(source, event, index);
    }

    Object drawPopup(XposedInterface.Chain chain) throws Throwable {
        SymbolPopup active = popupFor((View) chain.getThisObject());
        return active == null ? chain.proceed() : active.drawHost(chain);
    }

    void clear() {
        if (popup != null) popup.dispose();
        popup = null;
        lifted.clear();
        foreground.clear();
        blurred.clear();
        popupBlur.clear();
        behindPopup.discardDisplayList();
        candidateGrid.clear();
        expandedCandidates.clear();
        keyboard.discardDisplayList();
        if (root != null) root.invalidate();
    }

    Object draw(XposedInterface.Chain chain, View root, Canvas canvas) throws Throwable {
        foreground.clear();
        SymbolPopup visiblePopup = popup != null && popup.getDisplaying() ? popup : null;
        SymbolPopup strokePopup = expandedCandidates.strokePopup();
        if (!canvas.isHardwareAccelerated() || root.getWidth() <= 0 || root.getHeight() <= 0
                || (!style.motion().hasOverflow() && visiblePopup == null && strokePopup == null)) {
            lifted.clear();
            return canvas == chain.getArg(0) ? chain.proceed() : chain.proceed(new Object[]{canvas});
        }
        int width = root.getWidth();
        int height = root.getHeight();
        keyboard.setPosition(0, 0, width, height);
        RecordingCanvas input = keyboard.beginRecording();
        recording = true;
        try {
            chain.proceed(new Object[]{input});
        } finally {
            recording = false;
            keyboard.endRecording();
        }

        // Exclude the raised face from the source. The IME window's regional blur is drawn
        // below both passes, so only same-window content is filtered here.
        blurMask.rewind();
        pictureMask.rewind();
        float blurStrength = 0f;
        var keys = lifted.entrySet().iterator();
        while (keys.hasNext()) {
            var entry = keys.next();
            LiftedKey key = entry.getValue();
            IconButtonMotion.Press press = style.motion().sample(entry.getKey());
            if (press == null || !press.overflows() || !style.visible(key.view)) {
                keys.remove();
                continue;
            }
            float strength = key.standaloneLogo || candidateGrid.owns(key.view) ? 0f : press.backdropStrength();
            placeKey(root, key, strength > 0f);
            blurStrength = Math.max(blurStrength, strength);
            foreground.add(key);
        }
        if (strokePopup != null) {
            strokePopup.addBackdrop(blurMask);
            blurStrength = Math.max(blurStrength, strokePopup.getOpacity());
        }

        // The bubble/menu has a separate radius. Keep the ordinary key/first-stroke
        // blur intact, even with a sharp popup or a simultaneous multi-finger drag.
        popupMask.rewind();
        if (visiblePopup != null && visiblePopup.getBlurRadius() > 0f) visiblePopup.addBackdrop(popupMask);
        if (visiblePopup == null || popupMask.isEmpty()) {
            drawKeys(canvas, width, height, blurStrength);
        } else {
            RenderNode source = keyboard;
            if (!foreground.isEmpty() || !blurMask.isEmpty()) {
                behindPopup.setPosition(0, 0, width, height);
                RecordingCanvas keysCanvas = behindPopup.beginRecording();
                try {
                    drawKeys(keysCanvas, width, height, blurStrength);
                } finally {
                    behindPopup.endRecording();
                }
                source = behindPopup;
            }
            if (!popupBlur.draw(canvas, source, popupMask, width, height, visiblePopup.getBlurRadius(),
                    visiblePopup.getOpacity(), Color.TRANSPARENT, style.material().pictureSource(root)))
                canvas.drawRenderNode(source);
        }
        // The native stroke labels were excluded from the recording by drawPopup(Chain).
        if (strokePopup != null) strokePopup.drawPopup(canvas);
        return null;
    }

    private void drawKeys(Canvas canvas, int width, int height, float blurStrength) {
        // Keep the image below nearby keys and lettering. The existing live blur
        // still samples the actual content crossed by a moving key.
        if (!pictureMask.isEmpty()) style.material().at(root).drawPicture(canvas, pictureMask, 0f, 0f);
        if (!blurred.draw(canvas, keyboard, blurMask, width, height,
                PictureGlass.radius(style.appearance().getKeyBlur(), root.getResources().getDisplayMetrics().density),
                blurStrength, Color.TRANSPARENT,
                expandedCandidates.strokePopup() != null ? style.material().pictureSource(root) : null)) {
            canvas.drawRenderNode(keyboard);
        }
        for (LiftedKey key : foreground) {
            int saved = canvas.save();
            canvas.concat(key.mapping);
            canvas.drawRenderNode(key.content);
            canvas.restoreToCount(saved);
        }
    }

    boolean lift(View view, Object id, RectF face, float radius, IconButtonMotion.Press press,
                 XposedInterface.Chain chain) throws Throwable {
        return lift(view, id, face, radius, press, chain, false, CouiCorners.WEIGHT);
    }

    boolean lift(View view, Object id, RectF face, float radius, IconButtonMotion.Press press,
                 XposedInterface.Chain chain, boolean clipboard, float cornerWeight) throws Throwable {
        return lift(view, id, face, radius, press, chain, clipboard, cornerWeight, false);
    }

    boolean lift(View view, Object id, RectF face, float radius, IconButtonMotion.Press press,
                 XposedInterface.Chain chain, boolean clipboard, float cornerWeight, boolean standaloneLogo)
            throws Throwable {
        if (!recording || !press.overflows() || face.isEmpty()
                || (clipboard && (!view.getLocalVisibleRect(visibleFace)
                    || !visibleFace.contains(0, 0, view.getWidth(), view.getHeight())))
                || view.getWidth() <= 0 || view.getHeight() <= 0) {
            // Android can refresh a child's display list separately from its parent's recording.
            // If this draw stays in place, don't replay an older lifted recording over it.
            if (((Canvas) chain.getArg(0)).isHardwareAccelerated()) lifted.remove(id);
            return false;
        }
        LiftedKey key = lifted.computeIfAbsent(id, ignored -> new LiftedKey(view));
        key.clipboard = clipboard;
        key.standaloneLogo = standaloneLogo;
        key.face.set(face);
        key.radius = radius;
        key.cornerWeight = cornerWeight;
        boolean clipped = style.clipLiftedPreview(view, key.clip, previewFade);
        float centerX = face.centerX();
        float centerY = face.centerY();
        key.content.setPosition(0, 0, view.getWidth(), view.getHeight());
        RecordingCanvas canvas = key.content.beginRecording();
        int saved = canvas.getSaveCount();
        style.material().beginLift();
        try {
            if (press != null) press.transform(canvas, centerX, centerY);
            if (clipped) previewFade.save(canvas, view.getHeight());
            Object[] arguments = chain.getArgs().toArray();
            arguments[0] = canvas;
            chain.proceed(arguments);
            if (clipped) previewFade.draw(canvas, view.getHeight());
        } finally {
            key.picture = style.material().finishLift();
            canvas.restoreToCount(saved);
            key.content.endRecording();
        }
        if (press == null) key.transform.reset();
        else press.transform(key.transform, centerX, centerY);
        return true;
    }

    private void placeKey(View root, LiftedKey key, boolean blur) {
        RectF face = key.face;
        localToRoot(key.view, root, key.mapping);
        if (key.standaloneLogo) {
            // Bounds only keep oversized artwork inside the keyboard while dragging.
            // No rounded contour or blur mask is associated with a bare glyph.
            facePath.rewind();
            facePath.addRect(face, Path.Direction.CW);
        } else {
            facePath.set(style.material().outline(face.width(), face.height(), key.radius, key.cornerWeight));
            facePath.offset(face.left, face.top);
        }
        if (!key.clip.isEmpty()) {
            previewClip.reset();
            previewClip.addRect(key.clip.left, key.clip.top, key.clip.right, key.clip.bottom, Path.Direction.CW);
            facePath.op(previewClip, Path.Op.INTERSECT);
        }
        facePath.transform(key.transform);
        facePath.transform(key.mapping);
        facePath.computeBounds(faceBounds, true);
        if (style.fitLiftedPreview(key.view, root, faceBounds, previewFit)) {
            key.mapping.postConcat(previewFit);
            facePath.transform(previewFit);
        } else if (!ToolbarPager.isPageButton(key.view)) {
            // Page cards must leave the viewport with their page, not get pinned to its edge.
            // The floating body is clipped below the grip and above the resize strip.
            float vertical = 0f;
            int inset = 0;
            if (floating != null || key.clipboard) {
                vertical = Math.max(0f, -faceBounds.top) - Math.max(0f, faceBounds.bottom - root.getHeight());
            }
            if (floating != null) {
                inset = floating.keyInset(faceBounds.top + vertical, faceBounds.bottom + vertical,
                        key.radius, faceBounds.width());
            }
            float horizontal = Math.max(0f, inset - faceBounds.left)
                    - Math.max(0f, faceBounds.right + inset - root.getWidth());
            if (horizontal != 0f || vertical != 0f) {
                key.mapping.postTranslate(horizontal, vertical);
                facePath.offset(horizontal, vertical);
            }
        }
        if (blur) blurMask.addPath(facePath);
        if (key.picture && !key.standaloneLogo) pictureMask.addPath(facePath);
    }

    static float horizontalShift(RectF bounds, int width) {
        return Math.max(0f, -bounds.left) - Math.max(0f, bounds.right - width);
    }

    static Matrix localToRoot(View view, View root, Matrix into) {
        into.reset();
        view.transformMatrixToGlobal(into);
        root.transformMatrixToLocal(into);
        return into;
    }

    private static final class LiftedKey {
        final View view;
        final RenderNode content = new RenderNode("WeType moving key");
        final RectF face = new RectF();
        final Rect clip = new Rect();
        float radius;
        float cornerWeight;
        boolean clipboard;
        boolean standaloneLogo;
        boolean picture;
        final Matrix transform = new Matrix();
        final Matrix mapping = new Matrix();

        LiftedKey(View view) {
            this.view = view;
            content.setClipToBounds(false);
        }
    }
}
