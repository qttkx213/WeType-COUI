package local.wetype.couiglass;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.util.LongSparseArray;

/** Draw only the host's ink into the tinted layer. Key background, hit box and callbacks stay separate. */
final class KeyDrawing {
    static boolean changesPaint(KeyAppearance key) {
        return key.getTextSize() != 100 || key.getTextAlpha() != 100
                || key.getInk().getEnabled() && key.getInk().getRgb() != null;
    }

    // Immutable layer paints shared by identically tinted controls. Keep no references
    // to views or keyboard settings and bound the cache even during repeated edits.
    private static final ThreadLocal<LongSparseArray<Paint>> layers =
            ThreadLocal.withInitial(LongSparseArray::new);

    private static Paint layerPaint(int color, int alpha) {
        LongSparseArray<Paint> paints = layers.get();
        long id = ((long) color << 8) | alpha;
        Paint paint = paints.get(id);
        if (paint == null) {
            if (paints.size() >= 32) paints.clear();
            paint = new Paint();
            paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            paint.setAlpha(alpha);
            paints.put(id, paint);
        }
        return paint;
    }

    static void resize(RectF face, KeyAppearance key) {
        KeyGeometry geometry = key.getGeometry();
        int size = key.getSize();
        if (!geometry.getEnabled() && size == 100) return;
        float width = face.width(), height = face.height();
        face.inset((width - geometry.width(width, size)) * .5f, (height - geometry.height(height, size)) * .5f);
        face.offset(geometry.shiftX(width, size), geometry.shiftY(height, size));
    }

    // Translate ink once, separately from its own scale/tint. Call before clipping to the
    // original text bounds so a moved glyph doesn't lose an edge to its old position.
    static void moveInk(Canvas canvas, KeyAppearance key, float width, float height) {
        KeyGeometry geometry = key.getGeometry();
        if (geometry.getMovesInk()) {
            canvas.translate(geometry.shiftX(width, key.getSize()), geometry.shiftY(height, key.getSize()));
        }
    }

    static int beginInk(Canvas canvas, KeyAppearance key, float left, float top, float right, float bottom) {
        Integer color = key.getInk().getEnabled() ? key.getInk().getRgb() : null;
        int alpha = (key.getTextAlpha() * 255 + 50) / 100;
        int saved;
        if (color != null) saved = canvas.saveLayer(left, top, right, bottom, layerPaint(color, alpha));
        else if (alpha != 255) saved = canvas.saveLayerAlpha(left, top, right, bottom, alpha);
        else saved = canvas.save();
        if (key.getTextSize() != 100) {
            canvas.clipRect(left, top, right, bottom);
            float scale = key.getTextSize() / 100f;
            canvas.scale(scale, scale, (left + right) * .5f, (top + bottom) * .5f);
        }
        return saved;
    }
}
