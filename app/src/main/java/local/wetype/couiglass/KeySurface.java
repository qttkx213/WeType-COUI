package local.wetype.couiglass;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.util.LruCache;
import android.view.View;

final class KeySurface {
    BoardTones tones;
    private PictureGlass picture;

    void setPicture(KeyboardBackdrop backdrop, BoardAppearance board) {
        if (backdrop == null || board.getPicture() == null || !board.getPicture().getEnabled()) {
            if (picture != null) picture.clear();
            picture = null;
            return;
        }
        View host = backdrop.pictureHost();
        configurePicture(board, backdrop.pictureDark(), host, host.getWidth(), host.getHeight(),
                host.getResources().getDisplayMetrics().density);
    }

    void setPreview(BoardAppearance board, boolean dark, int width, int height) {
        configurePicture(board, dark, null, width, height, 3f);
    }

    void syncPicture() {
        if (picture != null) picture.sync();
    }

    private void configurePicture(BoardAppearance board, boolean dark, View host, int width, int height, float density) {
        BoardPicture selected = board == null ? null : board.getPicture();
        if (selected == null || !selected.getEnabled() || width <= 0 || height <= 0) {
            if (picture != null) picture.clear();
            picture = null;
            return;
        }
        int tint = PictureLayer.Companion.wash(board.panelColor(dark, true), dark);
        float radius = PictureGlass.radius(board.getBlur(), density);
        float keyRadius = PictureGlass.radius(board.getKeyBlur(), density);
        if (picture == null || !picture.matches(selected, host, width, height, tint, radius, keyRadius)) {
            if (picture != null) picture.clear();
            picture = new PictureGlass(selected, host, width, height, tint, radius, keyRadius);
        }
    }

    KeySurface at(View view) {
        if (picture != null) picture.at(view);
        return this;
    }

    KeySurface at(float x, float y) { return at(x, y, 1f, 1f); }
    KeySurface at(int x, int y) { return at((float) x, (float) y); }

    KeySurface at(float x, float y, float scaleX, float scaleY) {
        if (picture != null) picture.at(x, y, scaleX, scaleY);
        return this;
    }

    RenderNode pictureSource(View root) {
        return picture == null ? null : picture.source(root);
    }

    void beginLift() {
        if (picture != null) picture.beginLift();
    }

    boolean finishLift() {
        return picture != null && picture.finishLift();
    }

    void drawPicture(Canvas canvas, Path outline, float left, float top) {
        drawPicture(canvas, outline, left, top, null);
    }

    void drawPicture(Canvas canvas, Path outline, float left, float top, Matrix placement) {
        if (picture != null) picture.draw(canvas, outline, left, top, 0f, 0f, null, placement);
    }

    int controlColor(boolean dark, int opacity) {
        return tones == null ? CouiPalette.topBarFill(dark, opacity)
                : CouiPalette.fade(tones.getControl(), opacity * tones.getControlOpacity() / 100);
    }
    int selectedColor(boolean dark, int opacity) {
        return tones == null ? CouiGlass.indicator(dark, opacity)
                : CouiPalette.fade(tones.getContainer(), opacity);
    }
    private final LruCache<Dimensions, Brushes> brushes = new LruCache<>(48);
    private final LruCache<OutlineDimensions, Path> outlines = new LruCache<>(48);
    private final Paint feedback = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spotlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient touchGlow = new RadialGradient(0f, 0f, 1f, Color.WHITE,
            Color.TRANSPARENT, Shader.TileMode.CLAMP);
    private final Matrix lightTransform = new Matrix();
    private boolean shaderFailed;
    private boolean shaderReported;

    KeySurface() {
        spotlight.setShader(touchGlow);
    }

    // The IME measures the candidate and owns its touch rectangle. Only its chip is resized.
    boolean drawCandidate(Canvas canvas, float left, float top, float right, float bottom,
                          float density, boolean dark, KeyAppearance key) {
        int normal = CouiGlass.chip(dark);
        if (key == null) key = KeyAppearance.DEFAULT;
        int fill = key.faceColorFrom(normal);
        if (Color.alpha(fill) == 0) return true;
        float dx = Math.min(3f * density, (right - left) * (key.getSize() - 100) / 200f);
        float dy = Math.min(3f * density, (bottom - top) * (key.getSize() - 100) / 200f);
        float half = Math.min(right - left + 2f * dx, bottom - top + 2f * dy) / 2f;
        Integer percent = key.getRadius();
        float corner = percent == null ? half : half * percent / 100f;
        return draw(canvas, left - dx, top - dy, right + dx, bottom + dy, density, corner,
                weight(key), fill, key.getOpacity() == null ? 255 : Color.alpha(fill),
                false, dark, null, key.getHighlight());
    }

    boolean draw(Canvas canvas, float left, float top, float right, float bottom, float density,
                 int opacity, boolean pressed, boolean dark, IconButtonMotion.Press motion) {
        return draw(canvas, left, top, right, bottom, density, radius(right - left, bottom - top, density),
                controlColor(dark, opacity), opacity, pressed, dark, motion);
    }

    boolean draw(Canvas canvas, float left, float top, float right, float bottom, float density,
                 int opacity, boolean pressed, boolean dark, IconButtonMotion.Press motion, KeyAppearance key) {
        if (key == KeyAppearance.DEFAULT) {
            return draw(canvas, left, top, right, bottom, density, opacity, pressed, dark, motion);
        }
        int fill = CouiPalette.fade(key.faceColor(dark), opacity);
        // A fully transparent key is still handled. Falling through would draw the stock background.
        if (Color.alpha(fill) == 0) return true;
        return draw(canvas, left, top, right, bottom, density,
                radius(right - left, bottom - top, density, key), weight(key),
                fill, key.getOpacity() == null ? opacity : Color.alpha(fill), pressed, dark, motion, key.getHighlight());
    }

    boolean draw(Canvas canvas, float left, float top, float right, float bottom, float density,
                 float radius, int fill, int opacity, boolean pressed, boolean dark, IconButtonMotion.Press motion) {
        return draw(canvas, left, top, right, bottom, density, radius, CouiCorners.WEIGHT,
                fill, opacity, pressed, dark, motion, 100);
    }

    boolean draw(Canvas canvas, float left, float top, float right, float bottom, float density,
                 float radius, float weight, int fill, int opacity, boolean pressed, boolean dark,
                 IconButtonMotion.Press motion, int highlight) {
        float width = right - left;
        float height = bottom - top;
        if (!valid(width, height) || opacity == 0) return false;
        boolean hardware = Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && !shaderFailed;
        Dimensions dimensions = new Dimensions(width, height, radius, weight, density, fill, dark, hardware, highlight);
        Brushes material = brushes.get(dimensions);
        if (material == null) {
            material = buildBrushes(dimensions);
            brushes.put(dimensions, material);
        }

        Path shape = outline(width, height, radius, weight);
        int saved = canvas.save();
        try {
            canvas.translate(left, top);
            if (picture != null) picture.draw(canvas, shape, left, top, width, height, motion, null);
            canvas.drawPath(shape, material.fill);
            if (material.edge != null) canvas.drawPath(material.edgePath, material.edge);
            if (motion == null && pressed) {
                feedback.setColor(CouiPalette.fade(CouiPalette.pressMask(dark), opacity));
                canvas.drawPath(shape, feedback);
            }
            if (motion != null && motion.getStrength() > 0f) {
                float x = motion.lightX(left + width / 2f, width) - left;
                float y = motion.lightY(top + height / 2f, height) - top;
                float reach = Math.max(width, height) * .8f;
                lightTransform.setScale(reach, reach);
                lightTransform.postTranslate(x, y);
                touchGlow.setLocalMatrix(lightTransform);
                spotlight.setAlpha(Math.round(opacity * motion.getStrength() * (dark ? .12f : .24f)));
                canvas.drawPath(shape, spotlight);
            }
        } finally {
            canvas.restoreToCount(saved);
        }
        return true;
    }

    void drawRelease(Canvas canvas, float left, float top, float right, float bottom, float density, int color,
                     KeyAppearance key) {
        float width = right - left;
        float height = bottom - top;
        if (!valid(width, height) || Color.alpha(color) == 0) return;
        feedback.setColor(color);
        float radius = radius(width, height, density, key);
        int saved = canvas.save();
        try {
            canvas.translate(left, top);
            canvas.drawPath(outline(width, height, radius, weight(key)), feedback);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    Path outline(float width, float height, float radius) {
        return outline(width, height, radius, CouiCorners.WEIGHT);
    }

    Path outline(float width, float height, float radius, float weight) {
        OutlineDimensions size = new OutlineDimensions(width, height, radius, weight);
        Path path = outlines.get(size);
        if (path == null) {
            path = CouiCorners.path(width, height, radius, weight);
            outlines.put(size, path);
        }
        return path;
    }

    static float radius(float width, float height, float density) {
        return Math.min(10f * density, Math.min(width, height) * .28f);
    }

    static float radius(float width, float height, float density, KeyAppearance key) {
        Integer percent = key.getRadius();
        return percent == null ? radius(width, height, density) : Math.min(width, height) * .5f * (percent / 100f);
    }

    // Retain the original COUI curve through the default (at most 56%). Ease into
    // the panel's circular arc by the middle preset so 100% has truly round ends.
    static float weight(KeyAppearance key) {
        Integer percent = key.getRadius();
        if (percent == null || percent <= 56) return CouiCorners.WEIGHT;
        if (percent >= 72) return 2f;
        return CouiCorners.WEIGHT - (CouiCorners.WEIGHT - 2f) * ((percent - 56) / 16f);
    }

    private static boolean valid(float width, float height) {
        return width >= 2f && height >= 2f && Float.isFinite(width) && Float.isFinite(height);
    }

    private Brushes buildBrushes(Dimensions size) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (size.highlight == 0) {
            fill.setColor(size.color);
            return new Brushes(fill, null, null);
        }
        if (size.hardware) {
            try {
                fill.setShader(CouiContourShader.create(size.width, size.height, size.radius, size.weight,
                        size.density, size.color, size.dark, size.highlight));
                if (!shaderReported) {
                    shaderReported = true;
                    android.util.Log.i("WeTypeCOUI", "COUI IconButton contour shader ready");
                }
                return new Brushes(fill, null, null);
            } catch (RuntimeException | LinkageError failure) {
                shaderFailed = true;
                android.util.Log.w("WeTypeCOUI", "COUI contour shader unavailable; using gradient", failure);
            }
        }
        fill.setColor(size.color);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.min(Math.min(size.width, size.height) * .5f,
                Math.max(1f, size.density * .65f)));
        int alpha = Color.alpha(size.color);
        int bright = edgeColor(size.dark ? 0x38FFFFFF : 0xADFFFFFF, alpha, size.highlight);
        int mid = edgeColor(size.dark ? 0x0BFFFFFF : 0x24FFFFFF, alpha, size.highlight);
        int lower = edgeColor(size.dark ? 0x44FFFFFF : 0x2C777777, alpha, size.highlight);
        edge.setShader(new LinearGradient(0f, 0f, 0f, size.height, new int[]{bright, mid, lower},
                new float[]{0f, .48f, 1f}, Shader.TileMode.CLAMP));
        float inset = edge.getStrokeWidth() * .5f;
        Path edgePath = CouiCorners.path(size.width - 2f * inset, size.height - 2f * inset,
                Math.max(0f, size.radius - inset), size.weight);
        edgePath.offset(inset, inset);
        return new Brushes(fill, edge, edgePath);
    }

    static int edgeColor(int color, int opacity, int highlight) {
        int strength = Math.min(255, ((color >>> 24) * highlight + 50) / 100);
        return CouiPalette.fade((strength << 24) | (color & 0xffffff), opacity);
    }

    private record OutlineDimensions(float width, float height, float radius, float weight) {}
    private record Dimensions(float width, float height, float radius, float weight, float density,
                              int color, boolean dark, boolean hardware, int highlight) {}
    private record Brushes(Paint fill, Paint edge, Path edgePath) {}
}
