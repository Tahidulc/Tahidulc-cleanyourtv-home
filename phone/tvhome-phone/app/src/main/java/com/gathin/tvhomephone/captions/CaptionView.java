package com.gathin.tvhomephone.captions;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

/**
 * The automatic subtitles on the picture: two lines at most, centred near the foot, the newest words rolling up under
 * the last smoothly (as broadcast roll-up captions do), gone a few seconds after the talking stops. In the looks the app's
 * subtitles have: white with an outline, white on a black box, or yellow with an outline, at the family's size.
 */
public final class CaptionView extends View {
    public static final int LOOK_OUTLINE = 0, LOOK_BOX = 1, LOOK_YELLOW = 2;
    /** Gone this long after the last new words. */
    private static final long LINGER_MS = 6_000;
    private static final long FADE_MS = 500;

    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** The words as given, and as laid out (with the line just rolled away kept above them while it slides out). */
    private CharSequence text = "", laid = "";
    private StaticLayout fillLayout, strokeLayout;
    private int look = LOOK_OUTLINE;
    private float scale = 1f;
    /** How far the text is rolled up (px), and where it is going. */
    private float scroll, target;
    private long lastWords;

    public CaptionView(Context c) {
        super(c);
        fill.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        stroke.setTypeface(fill.getTypeface());
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(0xFF000000);
        box.setColor(0xC8000000);
        setLook(LOOK_OUTLINE, 1f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The look (LOOK_…) and the size against the usual (1.0). */
    public void setLook(int look, float scale) {
        this.look = look;
        this.scale = scale;
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 19f * scale, getResources().getDisplayMetrics());
        fill.setTextSize(px);
        stroke.setTextSize(px);
        stroke.setStrokeWidth(Math.max(2f, px * 0.14f));
        fill.setColor(look == LOOK_YELLOW ? 0xFFFFE14D : 0xFFFFFFFF);
        relayout(true);
        invalidate();
    }

    /** The words; a colour on some of them (a speaker's) is kept, the outline round them staying black. */
    public void setText(CharSequence words) {
        CharSequence t = words == null ? "" : words;
        String was = text.toString(), now = t.toString();
        if (was.equals(now) && !(t instanceof Spanned) && !(text instanceof Spanned)) return;
        text = t;
        if (!now.isEmpty() && !was.equals(now)) lastWords = SystemClock.uptimeMillis();
        // A line that was on screen and still is stays where it is, and the rest rolls to it: the line it pushed out
        // is kept above for the roll (it slides out under the edge), and a line new below slides in.
        StaticLayout old = fillLayout;
        String anchor = null;
        float above = 0;
        CharSequence lay = t;
        if (old != null && !now.isEmpty() && getWidth() > 0) {
            int n = old.getLineCount(), from = Math.max(0, n - 2);
            String head = now.indexOf('\n') < 0 ? now : now.substring(0, now.indexOf('\n'));
            for (int i = n - 1; i >= from && anchor == null; i--) {
                String line = lineText(old, i);
                if (!line.isEmpty() && contains(now, line)) {
                    anchor = line;
                    above = old.getLineBottom(n - 1) - target + scroll - old.getLineTop(i);
                }
            }
            if (anchor != null && n >= 2 && lineText(old, n - 1).equals(head) && !lineText(old, n - 2).isEmpty()) {
                android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
                b.append(laid, old.getLineStart(n - 2), trimmedEnd(old, n - 2)).append('\n').append(t);
                lay = b;
            }
        }
        laid = lay;
        relayout(true);
        StaticLayout l = fillLayout;
        if (anchor != null && l != null) {
            for (int j = l.getLineCount() - 1; j >= 0; j--) {
                if (!lineText(l, j).equals(anchor)) continue;
                scroll = above - l.getLineBottom(l.getLineCount() - 1) + target + l.getLineTop(j);
                break;
            }
        }
        postInvalidateOnAnimation();
    }

    private static int trimmedEnd(StaticLayout l, int line) {
        int a = l.getLineStart(line), b = l.getLineEnd(line);
        CharSequence s = l.getText();
        while (b > a && (s.charAt(b - 1) == '\n' || s.charAt(b - 1) == ' ')) b--;
        return b;
    }

    private static String lineText(StaticLayout l, int line) {
        return l.getText().subSequence(l.getLineStart(line), trimmedEnd(l, line)).toString();
    }

    /** Whether one of the lines of words is this line. */
    private static boolean contains(String words, String line) {
        int at = 0;
        while (at <= words.length()) {
            int end = words.indexOf('\n', at);
            if (end < 0) end = words.length();
            if (words.regionMatches(at, line, 0, line.length()) && end - at == line.length()) return true;
            at = end + 1;
        }
        return false;
    }

    /** How many letters of the usual kind fit on a line, for setting the subtitles' lines to it (18 to 42). */
    public int fitChars() {
        float avg = fill.measureText("The quick brown fox jumps over the lazy dog") / 43f;
        if (getWidth() == 0 || avg <= 0) return 37;
        return Math.max(18, Math.min(42, (int) (lineWidth() / avg * 0.96f)));
    }

    public void clear() {
        setText("");
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        relayout(true);
    }

    private int lineWidth() {
        float dp = getResources().getDisplayMetrics().density;
        int room = getWidth() - getPaddingLeft() - getPaddingRight();
        return Math.max(1, Math.min(Math.round(room * 0.88f), Math.round(820 * dp * scale)));
    }

    private void relayout(boolean jump) {
        if (laid.length() == 0 && text.length() > 0) laid = text;
        if (getWidth() == 0 || text.length() == 0) {
            fillLayout = strokeLayout = null;
            scroll = target = 0;
            laid = text;
            return;
        }
        int w = lineWidth();
        String plain = laid.toString();
        fillLayout = StaticLayout.Builder.obtain(laid, 0, laid.length(), fill, w)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setLineSpacing(0f, 1.04f).build();
        strokeLayout = look == LOOK_BOX ? null : StaticLayout.Builder.obtain(plain, 0, plain.length(), stroke, w)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setLineSpacing(0f, 1.04f).build();
        int lines = fillLayout.getLineCount();
        target = lines > 2 ? fillLayout.getLineTop(lines - 2) : 0;
        if (jump) scroll = target;
    }

    @Override protected void onDraw(Canvas c) {
        StaticLayout l = fillLayout;
        if (l == null) return;
        long quiet = SystemClock.uptimeMillis() - lastWords;
        if (quiet > LINGER_MS + FADE_MS) return;
        float alpha = quiet <= LINGER_MS ? 1f : 1f - (quiet - LINGER_MS) / (float) FADE_MS;
        int lines = l.getLineCount();
        int first = lines > 2 ? lines - 2 : 0;
        float window = l.getLineBottom(lines - 1) - l.getLineTop(first);
        float pad = fill.getTextSize() * 0.28f;
        float top = getHeight() - getPaddingBottom() - window - pad;
        float left = (getWidth() - l.getWidth()) / 2f;
        // Fading out: everything drawn at the fade's alpha together (the speakers' colours have their own).
        int a = Math.round(alpha * 255);
        if (a < 255) c.saveLayerAlpha(0, 0, getWidth(), getHeight(), a);
        else c.save();
        // Only the last two lines: the one before is cut off just above them (its box too, once the roll has settled).
        boolean rolling = Math.abs(target - scroll) > 0.5f;
        c.clipRect(0, top - (look == LOOK_BOX ? pad * 0.2f : pad * 0.05f), getWidth(), top + window + pad);
        c.translate(left, top - scroll);
        if (look == LOOK_BOX) {
            box.setAlpha(200);
            for (int i = rolling ? Math.max(0, first - 1) : first; i < lines; i++) {
                if (l.getLineEnd(i) <= l.getLineStart(i)) continue;
                r.set(l.getLineLeft(i) - pad, l.getLineTop(i) - pad * 0.2f, l.getLineRight(i) + pad, l.getLineBottom(i) + pad * 0.2f);
                c.drawRoundRect(r, pad * 0.5f, pad * 0.5f, box);
            }
        } else if (strokeLayout != null) {
            strokeLayout.draw(c);
        }
        l.draw(c);
        c.restore();
        // Rolling up to the newest line, a little of the way each frame; then the fade, then nothing.
        if (Math.abs(target - scroll) > 0.5f) {
            scroll += (target - scroll) * 0.2f;
            postInvalidateOnAnimation();
        } else {
            scroll = target;
            if (quiet <= LINGER_MS) postInvalidateDelayed(LINGER_MS - quiet + 16);
            else postInvalidateOnAnimation();
        }
    }
}
