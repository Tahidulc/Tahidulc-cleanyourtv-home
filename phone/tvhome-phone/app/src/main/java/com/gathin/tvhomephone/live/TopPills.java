package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.glass.Glass;
import com.gathin.tvhomephone.glass.Wide;

/**
 * Live TV's top bar as the family drew it: two floating capsules of the tab bar's frosted glass on one row, under the
 * status bar. On the left the playlist's mark and name (a tap opens the playlist picker), as wide as its words and no
 * wider, the name ending in "…" before it would reach the other pill; on the right one capsule of five white line icons:
 * History (Recently watched), Search, the guide or list view, Cast and More. Both are 56dp high and fully round, with
 * the glass's 1dp rim over a translucent dark fill, so white reads over any ground. Every icon is a 44dp-wide target
 * (48dp on a tablet) the pill's whole height. On a wide screen the pills keep to their own widths (the left one at most
 * MAX_LEFT_DP) with the room between them; on its side, Your channels can sit in that room (setMiddle).
 */
final class TopPills extends ViewGroup {
    interface Actions {
        void playlist(View anchor);

        void history();

        void search();

        void toggleView();

        void cast();

        void more(View anchor);
    }

    static final int HEIGHT_DP = 56, GAP_DP = 8, MAX_LEFT_DP = 360, MARK_DP = 28;
    /**
     * The screen's margins: 20dp on a tablet, 16dp on a phone, 12dp on a narrow one (under NARROW_DP), so the name keeps
     * a few letters beside five 44dp icons.
     */
    static final int MARGIN_TABLET_DP = 20, MARGIN_DP = 16, MARGIN_NARROW_DP = 12, NARROW_DP = 380;

    final LinearLayout left, right;
    final ImageView mark;
    final TextView name;
    final ImageButton history, search, view, cast, more;
    private View middle;
    private final boolean tablet;
    private final int height, gap, maxLeft;
    private int margin;

    TopPills(Context c, Actions a) {
        super(c);
        tablet = Wide.tablet(c);
        height = Ui.dp(c, HEIGHT_DP);
        gap = Ui.dp(c, GAP_DP);
        maxLeft = Ui.dp(c, MAX_LEFT_DP);
        float round = HEIGHT_DP / 2f;

        left = new LinearLayout(c);
        left.setGravity(Gravity.CENTER_VERTICAL);
        left.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), Glass.pill(c, round), null));
        left.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 14), 0);
        left.setMinimumWidth(height);
        left.setClickable(true);
        left.setFocusable(true);
        left.setOnClickListener(a::playlist);
        mark = new ImageView(c);
        mark.setImageResource(R.drawable.ic_app);
        mark.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int markR = Ui.dp(c, 9);
        mark.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), markR);
            }
        });
        mark.setClipToOutline(true);
        // The pill speaks for itself (its name and what a tap does); the mark is decoration.
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        left.addView(mark, new LinearLayout.LayoutParams(Ui.dp(c, MARK_DP), Ui.dp(c, MARK_DP)));
        name = new TextView(c);
        name.setTextColor(Glass.TEXT);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, tablet ? 20 : 16);
        name.setTypeface(TvLook.semi(c));
        name.setLetterSpacing(-0.01f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setIncludeFontPadding(false);
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        np.leftMargin = Ui.dp(c, 8);
        left.addView(name, np);
        addView(left);

        right = new LinearLayout(c);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.setBackground(Glass.pill(c, round));
        // The end icons' targets run to the pill's own round ends.
        right.setPadding(0, 0, 0, 0);
        int target = Ui.dp(c, tablet ? 48 : 44);
        history = icon(c, R.drawable.live_ic_history, R.string.live_history, target, v -> a.history());
        search = icon(c, R.drawable.live_ic_search, R.string.live_search, target, v -> a.search());
        view = icon(c, R.drawable.live_ic_list, R.string.live_view_list, target, v -> a.toggleView());
        cast = icon(c, R.drawable.live_ic_cast, R.string.cast_button, target, v -> a.cast());
        more = icon(c, R.drawable.live_ic_more, R.string.live_more, target, a::more);
        addView(right);
        setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 6));
    }

    private ImageButton icon(Context c, int drawable, int label, int target, OnClickListener click) {
        ImageButton b = Ui.icon(c, drawable, label);
        b.setMinimumWidth(target);
        b.setMinimumHeight(height);
        b.setOnClickListener(click);
        right.addView(b, new LinearLayout.LayoutParams(target, height));
        return b;
    }

    /** The playlist's name in the left pill, and what the pill says to a screen reader. */
    void setName(CharSequence words, CharSequence spoken) {
        name.setText(words);
        left.setContentDescription(spoken);
        left.setTooltipText(spoken);
    }

    /** Something to sit between the pills (Your channels, on its side), taking the room they leave; null for none. */
    void setMiddle(View v) {
        if (middle != null) removeView(middle);
        middle = v;
        if (v != null) addView(v);
    }

    /** Pure: the margins at each side, in dp, for a screen widthDp wide. */
    static int marginDp(boolean tablet, float widthDp) {
        return tablet ? MARGIN_TABLET_DP : widthDp < NARROW_DP ? MARGIN_NARROW_DP : MARGIN_DP;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        float density = getResources().getDisplayMetrics().density;
        margin = Math.round(marginDp(tablet, w / density) * density);
        int exact = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        right.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), exact);
        int room = Math.max(0, w - 2 * margin - right.getMeasuredWidth() - gap);
        left.measure(MeasureSpec.makeMeasureSpec(Math.min(room, maxLeft), MeasureSpec.AT_MOST), exact);
        if (middle != null && middle.getVisibility() != GONE) {
            int mid = Math.max(0, room - left.getMeasuredWidth() - gap);
            middle.measure(MeasureSpec.makeMeasureSpec(mid, MeasureSpec.EXACTLY), exact);
        }
        setMeasuredDimension(w, getPaddingTop() + height + getPaddingBottom());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, top = getPaddingTop();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int lw = left.getMeasuredWidth(), rw = right.getMeasuredWidth();
        place(left, rtl ? w - margin - lw : margin, top, lw);
        place(right, rtl ? margin : w - margin - rw, top, rw);
        if (middle != null && middle.getVisibility() != GONE) {
            int mw = middle.getMeasuredWidth();
            place(middle, rtl ? margin + rw + gap : margin + lw + gap, top, mw);
        }
    }

    private void place(View v, int x, int top, int width) {
        v.layout(x, top, x + width, top + height);
    }
}
