package local.wetype.couiglass;

import static local.wetype.couiglass.HostResources.find;

import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

/** Aligns the host's composition row, shared by the collapsed and expanded candidates. */
final class CandidatePinyinLayout {
    static final int CANDIDATE_LIST = 0x7f09008c;
    static final int COMPOSITION_ROW = 0x7f09053b;
    static final int COMPOSITION_VIEWPORT = 0x7f09053c;
    private static final int LOGO_ICON = 0x7f09032a;
    private final float glyphTopFraction = glyphTopFraction();
    private final ViewOutlineProvider cornerClip = new ViewOutlineProvider() {
        @Override public void getOutline(View view, Outline outline) {
            if (!(view.getParent() instanceof View candidate)) return;
            float radius = topRadius(candidate);
            // Match the top of the keyboard without rounding the bottom of this short row.
            outline.setRoundRect(-view.getLeft(), -view.getTop(), candidate.getWidth() - view.getLeft(),
                    view.getHeight() + (int) Math.ceil(radius), radius);
        }
    };
    private FrameLayout row;
    private int nativeLeft;
    private int nativeRight;
    private int styledLeft;
    private int styledRight;

    boolean sync(View candidate) {
        if (candidate == null || !(find(candidate, COMPOSITION_ROW) instanceof FrameLayout next)
                || next.getParent() != candidate
                || !(find(next, COMPOSITION_VIEWPORT) instanceof HorizontalScrollView scroll)
                || scroll.getParent() != next || !(scroll.getLayoutParams() instanceof FrameLayout.LayoutParams viewport)
                || viewport.width <= 0 || next.getMeasuredWidth() <= 0 || scroll.getChildCount() != 1) return clear();

        boolean restored = false;
        if (row != next) {
            restored = clear();
            row = next;
            styledLeft = nativeLeft = row.getPaddingLeft();
            styledRight = nativeRight = row.getPaddingRight();
        }
        if (row.getPaddingLeft() != styledLeft) nativeLeft = row.getPaddingLeft();
        if (row.getPaddingRight() != styledRight) nativeRight = row.getPaddingRight();

        View text = scroll.getChildAt(0);
        int fontHeight = text.getMeasuredHeight() - text.getPaddingTop() - text.getPaddingBottom();
        float glyphTop = row.getTop() + scroll.getTop() + text.getTop() + text.getPaddingTop()
                + Math.max(0, fontHeight) * glyphTopFraction;
        int textStart = row.getLeft() + viewport.leftMargin + text.getLeft() + text.getPaddingLeft();
        float density = candidate.getResources().getDisplayMetrics().density;
        int column = candidateColumn(startMargin(find(candidate, LOGO_ICON)),
                startMargin(find(candidate, CANDIDATE_LIST)), density);
        int spare = row.getMeasuredWidth() - viewport.width - viewport.leftMargin - viewport.rightMargin;
        int inset = alignedInset(spare, nativeLeft, nativeRight, textStart, column, topRadius(candidate), glyphTop);
        styledLeft = Math.max(nativeLeft, inset);
        styledRight = Math.max(nativeRight, inset);

        // Long pinyin can scroll past its leading padding. Clip that edge to the panel without
        // changing the viewport width (also used by the host to position the optional suffix).
        if (row.getOutlineProvider() == ViewOutlineProvider.BACKGROUND && !row.getClipToOutline()) {
            row.setOutlineProvider(cornerClip);
            row.setClipToOutline(true);
        }
        if (row.getOutlineProvider() == cornerClip) row.invalidateOutline();
        return setHorizontalPadding(row, styledLeft, styledRight) || restored;
    }

    boolean clear() {
        if (row == null) return false;
        if (row.getOutlineProvider() == cornerClip) {
            row.setClipToOutline(false);
            row.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        }
        int left = row.getPaddingLeft();
        int right = row.getPaddingRight();
        boolean changed = setHorizontalPadding(row, left == styledLeft ? nativeLeft : left,
                right == styledRight ? nativeRight : right);
        row = null;
        return changed;
    }

    static int candidateColumn(int logoMargin, int listMargin, float density) {
        if (logoMargin <= 0) return Math.round(12f * density);
        if (listMargin < 0) return logoMargin;
        // The logo margin is 36 host units. The self-drawn list adds 30 (phone) or 33
        // (large layout) inside its start margin, plus about 3 units of glyph side bearing.
        int inner = listMargin > logoMargin / 2 ? logoMargin : Math.round(logoMargin * (33f / 36f));
        return listMargin + inner;
    }

    static int alignedInset(int spare, int nativeLeft, int nativeRight, int textStart,
            int column, float radius, float glyphTop) {
        int limit = Math.min(spare / 2, spare - Math.max(nativeLeft, nativeRight));
        // One pixel for ink overhang/rounding. Only leave more room when the arc needs it.
        int target = Math.max(column, cornerStart(radius, glyphTop) + 1);
        return Math.max(0, Math.min(target - textStart, limit));
    }

    static int cornerStart(float radius, float glyphTop) {
        if (glyphTop >= radius) return 0;
        float dy = radius - Math.max(0f, glyphTop);
        return (int) Math.ceil(radius - Math.sqrt(Math.max(0f, radius * radius - dy * dy)));
    }

    private static float glyphTopFraction() {
        // WeType's strike view draws with the default typeface from the top of its measured
        // ascent/descent box. Measure Latin ascenders once; do not move the row as letters change.
        Paint paint = new Paint();
        paint.setTextSize(200f);
        String ascenders = "bdfhijklt'";
        Rect bounds = new Rect();
        paint.getTextBounds(ascenders, 0, ascenders.length(), bounds);
        return Math.max(0f, (bounds.top - paint.ascent()) / (paint.descent() - paint.ascent()));
    }

    private static int startMargin(View view) {
        return view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params
                ? params.getMarginStart() : -1;
    }

    private static float topRadius(View candidate) {
        // Same top corner as KeyboardBackdrop in the full-width candidate bar.
        return Math.min(20f * candidate.getResources().getDisplayMetrics().density, candidate.getWidth() / 2f);
    }

    private static boolean setHorizontalPadding(View view, int left, int right) {
        if (view.getPaddingLeft() == left && view.getPaddingRight() == right) return false;
        view.setPadding(left, view.getPaddingTop(), right, view.getPaddingBottom());
        return true;
    }
}
