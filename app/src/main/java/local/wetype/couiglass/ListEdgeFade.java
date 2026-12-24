package local.wetype.couiglass;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;

/** Fades partially visible items at the edges of a scrolling viewport. */
final class ListEdgeFade {
    private final boolean horizontal;
    private final Rect visible = new Rect();
    private final Matrix gradientMatrix = new Matrix();
    private final LinearGradient gradient;
    private final Paint erase = new Paint();
    private int start;
    private int end;
    private float startFade;
    private float endFade;

    ListEdgeFade() { this(false); }

    ListEdgeFade(boolean horizontal) {
        this.horizontal = horizontal;
        gradient = new LinearGradient(0f, 0f, horizontal ? 1f : 0f, horizontal ? 0f : 1f,
                Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP);
        erase.setShader(gradient);
        erase.setBlendMode(BlendMode.DST_OUT);
    }

    void setViewport(ViewGroup list) {
        boolean padded = list.getClipToPadding();
        int start = padded ? (horizontal ? list.getPaddingLeft() : list.getPaddingTop()) : 0;
        int end = horizontal ? list.getWidth() - (padded ? list.getPaddingRight() : 0)
                : list.getHeight() - (padded ? list.getPaddingBottom() : 0);
        // The keyword list is cached inside a sliding row. Never bake the outer scroll's
        // temporary left clip into its display list; the row already clips that edge.
        if (!horizontal && list.getLocalVisibleRect(visible)) {
            start = Math.max(start, visible.top);
            end = Math.min(end, visible.bottom);
        }
        setViewport(start, end);
    }

    void setViewport(int start, int end) {
        this.start = start;
        this.end = end;
        startFade = endFade = 0f;
    }

    void include(View item, int limit) {
        float leading = horizontal ? item.getX() : item.getY();
        include(leading, leading + (horizontal ? item.getWidth() : item.getHeight()), limit);
    }

    void include(float leading, float trailing, int limit) {
        startFade = Math.max(startFade, fadeDepth(trailing - start, start - leading, limit));
        endFade = Math.max(endFade, fadeDepth(end - leading, trailing - end, limit));
    }

    boolean active() { return end > start && (startFade > 0f || endFade > 0f); }

    int save(Canvas canvas, int crossSize) {
        float left = horizontal ? start : 0;
        float top = horizontal ? 0 : start;
        float right = horizontal ? end : crossSize;
        float bottom = horizontal ? crossSize : end;
        int saved = active() ? canvas.saveLayer(left, top, right, bottom, null) : canvas.save();
        canvas.clipRect(left, top, right, bottom);
        return saved;
    }

    void draw(Canvas canvas, int crossSize) {
        if (startFade > 0f) fadeEdge(canvas, crossSize, start + startFade, start);
        if (endFade > 0f) fadeEdge(canvas, crossSize, end - endFade, end);
    }

    private void fadeEdge(Canvas canvas, int crossSize, float inner, float edge) {
        float low = Math.min(inner, edge);
        float high = Math.max(inner, edge);
        if (horizontal) {
            gradientMatrix.setScale(edge - inner, 1f);
            gradientMatrix.postTranslate(inner, 0f);
            gradient.setLocalMatrix(gradientMatrix);
            canvas.drawRect(low, 0, high, crossSize, erase);
        } else {
            gradientMatrix.setScale(1f, edge - inner);
            gradientMatrix.postTranslate(0f, inner);
            gradient.setLocalMatrix(gradientMatrix);
            canvas.drawRect(0, low, crossSize, high, erase);
        }
    }

    static float fadeDepth(float inside, float outside, int limit) {
        return Math.max(0f, Math.min(limit, Math.min(inside, outside)));
    }
}
