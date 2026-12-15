package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

import java.util.List;
import java.util.Locale;

/**
 * The poster before the line-ups (the approved mock-up "B, countdown, line-ups next"), the same in Homefield TV and the
 * phone: a portrait panel (660 x 760 design pixels, rounded 22) on a blue gradient with a soft glow; a player of each side
 * as a large cut-out at its edge (home left, away right), clipped to the panel, a silhouette in his kit without a photo; a
 * white stadium-shaped pill down the middle with a soft shadow holding the competition's logo, the home crest, a navy "V",
 * the away crest, "KICK-OFF IN" and the countdown to kick-off on the picture's clock (the larger of the two), then
 * Homefield's mark with "sports" in white on a red box beside it; "LINE-UPS NEXT" on a red pill at its foot. No
 * broadcaster's name or logo. It unfolds from its edge as the pop-ups do (PopUps.UNFOLD_MS), stays SHOW_MS in all, folds
 * back, then the line-ups come.
 *
 * <p>Everything but the countdown is drawn once into a picture when it is laid out (the glow and shadows too); a frame
 * draws that picture and the countdown, which changes once a second.
 */
public final class LineupsIntro extends View {
    /** The panel in the design's pixels, its corners, and its scale against a 1920-wide screen (the mock-up's in place). */
    public static final int W = 660, H = 760;
    public static final float RADIUS = 22f, SCALE = 0.85f;
    /** How long it is up in all, unfolding and folding back included. */
    public static final long SHOW_MS = 6_000L;

    /** The picture's clock (Homefield TV's and the phone's delay behind the broadcast; real time for another game). */
    public interface Clock {
        long now();
    }

    /** What it shows. */
    public static final class Data {
        public Bitmap homeCrest, awayCrest, competition, homePhoto, awayPhoto;
        public int homeKit, awayKit;
        public String homeNumber = "", awayNumber = "";
        /** Kick-off (ms, 0 for none). */
        public long kickoffAt;
    }

    private final Data d;
    private final LineupsCard.Faces faces;
    private final Clock clock;
    private Bitmap still;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private String shown = "";
    private boolean going;
    /** Its own timing (a view's posts wait for a window; this does not). */
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String now = countdown(d.kickoffAt, clock.now());
            if (!now.equals(shown)) invalidate();
            if (!going) h.postDelayed(this, 1_000L - SystemClock.uptimeMillis() % 1_000L);
        }
    };

    public LineupsIntro(Context c, Data data, LineupsCard.Faces f, Clock clock) {
        super(c);
        d = data == null ? new Data() : data;
        faces = f == null ? LineupsCard.Faces.of(c, null, null, null) : f;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    // ---- pure ---------------------------------------------------------------------------------------------------------

    /** The panel's scale on a screen sw wide. */
    public static float scaleFor(int sw) {
        return sw / 1920f * SCALE;
    }

    /** Pure: "15:00" to kick-off (minutes and seconds; an hour or more "1:05:00"), "00:00" once it is past. */
    public static String countdown(long kickoffAt, long now) {
        if (kickoffAt <= 0) return "";
        long s = Math.max(0L, (kickoffAt - now + 999L) / 1_000L);
        long h = s / 3600, m = s / 60 % 60, sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%02d:%02d", m, sec);
    }

    /**
     * Pure: where it goes, {x, y, w, h}, on a screen sw x sh with the board at (bl, bt) bw x bh: at the pop-ups' place the
     * family chose (kept; PopUps.at, for where the board is), inside the safe area and clear of the board, scaled down
     * from its own size (k) a step at a time until it fits there.
     */
    public static int[] place(String kept, int sw, int sh, int bl, int bt, int bw, int bh, float k) {
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE);
        int[] last = null;
        for (float s = k; s > k * 0.3f; s *= 0.92f) {
            int w = Math.max(1, Math.round(W * s)), h = Math.max(1, Math.round(H * s));
            int[] at = PopUps.at(kept, sw, sh, bl, bt, bw, bh, w, h);
            last = new int[]{at[0], at[1], w, h};
            boolean inside = at[0] >= mx && at[1] >= my && at[0] + w <= sw - mx && at[1] + h <= sh - my;
            boolean over = at[0] < bl + bw && at[0] + w > bl && at[1] < bt + bh && at[1] + h > bt;
            if (inside && !over) return last;
        }
        return last;
    }

    /**
     * Pure: the player a side shows: its captain, else its first attacker (the line furthest forward), else its first
     * player; null with none.
     */
    public static LineupsBar.Player face(LineupsBar.Team t) {
        if (t == null) return null;
        for (List<LineupsBar.Player> line : t.lines) for (LineupsBar.Player p : line) if (p.captain) return p;
        for (int i = t.lines.size() - 1; i >= 0; i--) {
            List<LineupsBar.Player> line = t.lines.get(i);
            if (!line.isEmpty()) return line.get(0);
        }
        return null;
    }

    /** Pure: the intro's data from the line-ups (the crests, the icon, each side's player and kit) and the kick-off. */
    public static Data from(LineupsBar.Data b, long kickoffAt) {
        Data d = new Data();
        if (b == null) return d;
        d.homeCrest = b.home == null ? null : b.home.crest;
        d.awayCrest = b.away == null ? null : b.away.crest;
        d.competition = b.compIcon;
        LineupsBar.Player h = face(b.home), a = face(b.away);
        d.homePhoto = h == null ? null : h.photo;
        d.awayPhoto = a == null ? null : a.photo;
        d.homeNumber = h == null ? "" : h.number;
        d.awayNumber = a == null ? "" : a.number;
        d.homeKit = b.home == null || b.home.kit == null ? 0xFFC8102E : 0xFF000000 | b.home.kit.body;
        d.awayKit = b.away == null || b.away.kit == null ? 0xFF1B3F8F : 0xFF000000 | b.away.kit.body;
        d.kickoffAt = kickoffAt;
        return d;
    }

    // ---- motion -------------------------------------------------------------------------------------------------------

    /** Unfolds from its edge (fromRight: its right), holds, folds back to it; then done. */
    public void play(boolean fromRight, Runnable done) {
        going = false;
        setPivotX(fromRight ? getLayoutParams() != null && getLayoutParams().width > 0 ? getLayoutParams().width : getWidth() : 0f);
        setScaleX(0f);
        animate().scaleX(1f).setDuration(PopUps.UNFOLD_MS).setInterpolator(new DecelerateInterpolator(2f)).withLayer().start();
        h.postDelayed(() -> leave(done), SHOW_MS - PopUps.UNFOLD_MS);
        h.post(tick);
    }

    /** Folds back to its edge now, then after. */
    public void leave(Runnable after) {
        if (going) return;
        going = true;
        h.removeCallbacksAndMessages(null);
        animate().cancel();
        animate().scaleX(0f).setDuration(PopUps.UNFOLD_MS).setInterpolator(new AccelerateInterpolator(2f)).withLayer()
                .withEndAction(after).start();
    }

    /** Stops everything (it stays as it is). */
    public void stop() {
        going = true;
        h.removeCallbacksAndMessages(null);
        animate().cancel();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        h.removeCallbacksAndMessages(null);
        if (still != null) {
            still.recycle();
            still = null;
        }
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (still != null) still.recycle();
        still = w > 0 && h > 0 ? drawStill(w, h) : null;
        if (getPivotX() > 0) setPivotX(w);
    }

    @Override protected void onDraw(Canvas c) {
        if (still == null && getWidth() > 0 && getHeight() > 0) still = drawStill(getWidth(), getHeight());
        if (still != null) c.drawBitmap(still, 0, 0, paint);
        float s = getWidth() / (float) W;
        shown = countdown(d.kickoffAt, clock.now());
        if (!shown.isEmpty()) {
            words.setTypeface(display());
            words.setTextAlign(Paint.Align.CENTER);
            words.setColor(NAVY);
            words.setTextSize(44 * s);
            c.drawText(shown, getWidth() / 2f, (PILL_Y + 518) * s, words);
        }
    }

    static final int NAVY = 0xFF14286E, RED = 0xFFD61C28;
    static final float PILL_W = 250, PILL_H = 600, PILL_Y = 80;

    private Typeface display() {
        return faces.display != null ? faces.display : faces.semibold;
    }

    /** Everything but the countdown, at w x h. */
    private Bitmap drawStill(int w, int h) {
        Bitmap b;
        try {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return null;
        }
        Canvas c = new Canvas(b);
        float s = w / (float) W;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, h), RADIUS * s, RADIUS * s, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        // the blue ground and its glow
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF285AD7, 0xFF3C3CAF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0x5A78AAFF);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, 60 * s), BlurMaskFilter.Blur.NORMAL));
        c.drawOval(0.15f * w, 0.05f * h, 0.85f * w, 0.6f * h, p);
        p.setMaskFilter(null);
        p.setColor(0xFFFFFFFF);
        // a player of each side at its edge
        player(c, p, d.homePhoto, d.homeKit, d.homeNumber, 100 * s, h, 150 * s, 420 * s);
        player(c, p, d.awayPhoto, d.awayKit, d.awayNumber, w - 100 * s, h, 150 * s, 420 * s);
        // the white pill and its shadow
        float cw = PILL_W * s, ch = PILL_H * s, cx = (w - cw) / 2f, cy = PILL_Y * s, r = cw / 2f - 10 * s;
        p.setColor(0x6E000028);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, 14 * s), BlurMaskFilter.Blur.NORMAL));
        c.drawRoundRect(cx + 4 * s, cy + 10 * s, cx + cw + 4 * s, cy + ch + 10 * s, r, r, p);
        p.setMaskFilter(null);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(cx, cy, cx + cw, cy + ch, r, r, p);
        float mid = w / 2f;
        fit(c, p, d.competition, mid, cy + 82 * s, 92 * s, true);
        fit(c, p, d.homeCrest, mid, cy + 195 * s, 110 * s, false);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTextAlign(Paint.Align.CENTER);
        t.setColor(NAVY);
        t.setTypeface(display());
        t.setTextSize(38 * s);
        c.drawText("V", mid, cy + 296 * s, t);
        fit(c, p, d.awayCrest, mid, cy + 373 * s, 110 * s, false);
        t.setTypeface(display());
        t.setTextSize(26 * s);
        t.setLetterSpacing(0.02f);
        c.drawText("KICK-OFF IN", mid, cy + 470 * s, t);
        // Homefield's mark with "sports" on red beside it, the same height
        float lh = 34 * s, gap = 6 * s;
        t.setTextSize(23 * s);
        t.setLetterSpacing(0f);
        t.setTypeface(faces.semibold);
        float sw = t.measureText("sports") + 16 * s, tot = lh + gap + sw, x0 = mid - tot / 2f, ly = cy + 540 * s;
        PreStrip.mark(c, p, new Path(), x0, ly, lh, 1f);
        p.setColor(RED);
        c.drawRect(x0 + lh + gap, ly, x0 + tot, ly + lh, p);
        t.setColor(0xFFFFFFFF);
        Paint.FontMetrics fm = t.getFontMetrics();
        c.drawText("sports", x0 + lh + gap + sw / 2f, ly + lh / 2f - (fm.ascent + fm.descent) / 2f, t);
        // LINE-UPS NEXT
        float py = h - 62 * s, pb = h - 20 * s;
        p.setColor(RED);
        c.drawRoundRect(mid - 150 * s, py, mid + 150 * s, pb, 21 * s, 21 * s, p);
        t.setTypeface(faces.semibold);
        t.setTextSize(22 * s);
        String next = "LINE-UPS NEXT";
        float tw = t.measureText(next), dot = 7 * s, all = dot * 2 + 8 * s + tw, sx = mid - all / 2f;
        p.setColor(0xFFFFFFFF);
        c.drawCircle(sx + dot, (py + pb) / 2f, dot, p);
        t.setTextAlign(Paint.Align.LEFT);
        fm = t.getFontMetrics();
        c.drawText(next, sx + dot * 2 + 8 * s, (py + pb) / 2f - (fm.ascent + fm.descent) / 2f, t);
        c.restore();
        return b;
    }

    /**
     * A side's player about cx, standing on the panel's foot (bottom) and no higher than top: his cut-out whole and large,
     * else a silhouette in his kit; at most wide across.
     */
    private static void player(Canvas c, Paint p, Bitmap photo, int kit, String number, float cx, float bottom, float top, float wide) {
        Bitmap b = photo != null && !photo.isRecycled() ? photo : LineupsCard.silhouette(kit, number);
        if (b == null) return;
        float s = Math.min(wide / b.getWidth(), (bottom - top) / b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        RectF dst = new RectF(cx - bw / 2f, bottom - bh, cx + bw / 2f, bottom);
        c.drawBitmap(b, null, dst, p);
        if (b != photo) b.recycle();
    }

    /** A picture fitted in a square side wide about (cx, cy). */
    private static void fit(Canvas c, Paint p, Bitmap b, float cx, float cy, float side, boolean tintNavy) {
        if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) return;
        float s = Math.min(side / b.getWidth(), side / b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        if (tintNavy && BoardColours.luminance(average(b)) > 0.8) {
            // a white icon on the white pill: drawn in navy
            p.setColorFilter(new android.graphics.PorterDuffColorFilter(NAVY, android.graphics.PorterDuff.Mode.SRC_IN));
        }
        c.drawBitmap(b, null, new RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f), p);
        p.setColorFilter(null);
    }

    /** The average colour of a picture's solid pixels (a few samples). */
    static int average(Bitmap b) {
        long r = 0, g = 0, bl = 0, n = 0;
        int w = b.getWidth(), h = b.getHeight();
        for (int y = 0; y < h; y += Math.max(1, h / 12)) {
            for (int x = 0; x < w; x += Math.max(1, w / 12)) {
                int px = b.getPixel(x, y);
                if ((px >>> 24) < 128) continue;
                r += px >> 16 & 0xFF;
                g += px >> 8 & 0xFF;
                bl += px & 0xFF;
                n++;
            }
        }
        if (n == 0) return 0xFF000000;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (bl / n);
    }
}
