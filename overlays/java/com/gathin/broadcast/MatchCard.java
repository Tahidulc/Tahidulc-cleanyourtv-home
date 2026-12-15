package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The match card, the same on Homefield TV and the phone: before kick-off, at half time and at full time for the game the
 * scoreboard is on (only while it is), a big rounded card (about 1500 x 820 at 1080 lines, corners of about 90, a soft
 * shadow and a thin white outline) in two halves of the clubs' kits as worn (their solid colours), meeting along one
 * curved seam (a bulge of about 60) with a thin navy line; each half the club's crest large over its name in Lexend
 * SemiBold, white on a dark kit and navy on a light one. Nothing in the middle: no score, no competition's logo on it.
 *
 * <p>Its motion (2.4 s, the approved mock-up's run half as fast again): a large frosted glass panel tinted in the
 * competition's colour (BroadcastPop.compColour: the Premier League's royal blue) fades in and tightens into a small solid
 * tile of it holding the competition's logo (in white on it, no disc); the tile opens out sideways into the card from the
 * middle, rounded all the while, as a darker strip of the competition's colour (the door) slides off its right edge; the
 * card holds still, then fades away. It never changes shape. The swish as it opens and as it fades.
 *
 * <p>Straight after it, the stats panel in the broadcast look (BroadcastPop.panel): before kick-off the facts, at half time
 * and at full time the stats with the score in its header ("Half time · 1-0"). At half time and full time the card and
 * its stats are the board's moment: its own half-time alert and the full-time pop-up are left out (replace), so the score
 * is never said twice. Its switch, "Match card", on unless switched off, synced between the devices (SYNC).
 */
public final class MatchCard {
    private MatchCard() {}

    // ---- when -------------------------------------------------------------------------------------------------------------

    /** The card's moments: before kick-off, half time, full time. */
    public static final String PRE = "pre", HT = "ht", FT = "ft";
    /** Its switch: the key both apps keep it under in their scoreboard's preferences, its name as the devices sync it. */
    public static final String KEY = "match_card", SYNC = "board.matchcard";
    /** Before kick-off it comes once the board is up within this long of the kick-off (as the picture has it). */
    public static final long PRE_WINDOW_MS = 20 * 60_000L;

    /** Pure: the switch as kept (on unless switched off). */
    public static boolean on(Boolean kept) {
        return kept == null || kept;
    }

    /** Pure: the card a change of phase on the picture brings (Moments.phase's "ht", "ft"): HT, FT, or null. */
    public static String at(String was, String now) {
        if (was == null || now == null || was.equals(now)) return null;
        if ("ht".equals(now)) return HT;
        if ("ft".equals(now)) return FT;
        return null;
    }

    /** Pure: whether the card before kick-off is due, the kick-off this far off on the picture (ms). */
    public static boolean preDue(long untilKickoff) {
        return untilKickoff > 0 && untilKickoff <= PRE_WINDOW_MS;
    }

    /**
     * Pure: what a change of phase puts up ({the moment's pop-up kind or null, the board's alert chip or null}, as the boards
     * decide it) once the card has the moment: at half time the board's HALF TIME alert left out, at full time its FULL
     * TIME alert and the full-time pop-up ("full") too; the kick-off's and the second half's as they were. A new array.
     */
    public static String[] replace(String[] out, String card) {
        String[] o = out == null ? new String[2] : out.clone();
        if (HT.equals(card)) {
            if ("HALF TIME".equals(o[1])) o[1] = null;
        } else if (FT.equals(card)) {
            if ("full".equals(o[0])) o[0] = null;
            if ("FULL TIME".equals(o[1])) o[1] = null;
        }
        return o;
    }

    /** Pure: whether an alert of this chip is said by the card at this moment (so the board leaves its own out). */
    public static boolean says(String card, String chip) {
        return HT.equals(card) && "HALF TIME".equals(chip) || FT.equals(card) && "FULL TIME".equals(chip);
    }

    /** Pure: whether a moment's pop-up ("kickoff", "second", "full") is left to the card with it on (full time's is). */
    public static boolean takesPopup(String kind, boolean cardOn) {
        return cardOn && "full".equals(kind);
    }

    /** Pure: the stats panel's header after the card: "Before kick-off", "Half time · 1-0", "Full time · 2-1". */
    public static String header(String card, int home, int away) {
        String score = home >= 0 && away >= 0 ? "  ·  " + home + "-" + away : "";
        if (HT.equals(card)) return "Half time" + score;
        if (FT.equals(card)) return "Full time" + score;
        return "Before kick-off";
    }

    /** Pure: the stats panel's rows before kick-off: each fact's words a row (at most max). */
    public static List<String[]> factRows(List<PreFacts.Fact> facts, int max) {
        List<String[]> out = new ArrayList<>();
        if (facts == null) return out;
        for (PreFacts.Fact f : facts) {
            if (out.size() >= max) break;
            if (f == null || f.text == null || f.text.trim().isEmpty()) continue;
            out.add(new String[]{"", f.text.trim(), ""});
        }
        return out;
    }

    /** Pure: the whole sequence's order: the card, then its stats panel (never the board's own moment between). */
    public static final String[] SEQUENCE = {"card", "stats"};

    // ---- its timeline -----------------------------------------------------------------------------------------------------

    /** Its whole run, ms; when it opens and when it begins to fade (the swishes), ms from its start. */
    public static final long TOTAL_MS = 2400L, OPEN_MS = 500L, FADE_MS = 2000L;
    /** The mock-up's timeline run this much faster. */
    static final float SPEED = 1.5f;

    // ---- design pixels at 1080 lines --------------------------------------------------------------------------------------

    static final float CW = 1500f, CH = 820f, R = 90f, BULGE = 60f, CREST = 440f, NAME = 84f, TW = 420f, TH = 170f;
    static final int NAVY = BroadcastPop.NAVY, WHITE = 0xFFFFFFFF;

    /** Pure: the words' colour on a half in this colour: white on a dark kit, navy on a light one. */
    public static int ink(int kit) {
        return BroadcastPop.inkOn(kit);
    }

    /** What the card shows: both clubs (names, kit colours as worn, crests), the competition and its logo. */
    public static final class Card {
        public String home = "", away = "", slug = "", comp = "";
        public int homeKit = 0xFFC8102E, awayKit = 0xFF1B3F8F;
        public Bitmap homeCrest, awayCrest, logo;
    }

    /** The card drawn ready: its bitmaps (the card, its shadow, the tile's logo, the door), its size and paints. */
    public static final class Frames {
        public int cw, ch;
        float k, rad;
        int comp, door;
        Bitmap card, shadow, logo, doorStrip;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
                line = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip = new Path();
        final RectF r = new RectF(), d = new RectF(), d2 = new RectF();
        final Rect src = new Rect();

        public void recycle() {
            for (Bitmap b : new Bitmap[]{card, shadow, logo, doorStrip}) if (b != null && !b.isRecycled()) b.recycle();
            card = shadow = logo = doorStrip = null;
        }

        public boolean usable() {
            return card != null && !card.isRecycled();
        }
    }

    /** Pure: its scale on a picture frameW x frameH: 1 at 1080 lines, smaller where the card would be too wide. */
    public static float scale(int frameW, int frameH) {
        return Math.max(0.2f, Math.min(frameH / 1080f, frameW * 0.86f / CW));
    }

    /** The card drawn ready for a picture frameW x frameH (off the main thread is fine: nothing here touches a view). */
    public static Frames render(Context c, Card card, int frameW, int frameH) {
        float k = scale(frameW, frameH);
        Frames f = new Frames();
        f.k = k;
        f.cw = Math.round(CW * k);
        f.ch = Math.round(CH * k);
        f.rad = R * k;
        f.comp = BroadcastPop.compColour(card.slug, card.comp);
        int[] shades = BroadcastPop.shadesOf(f.comp);
        f.door = BroadcastPop.door(shades);
        Typeface semi = Lexend.at(c, Lexend.SEMIBOLD);
        f.card = halves(card, f.cw, f.ch, k, semi);
        // the tile's logo, white on the competition's colour (dark logos kept as they are on a light one)
        int lw = Math.round(TW * 0.36f * k * 2.5f);
        f.logo = logo(card.logo, lw, BroadcastPop.inkOn(f.comp) == WHITE);
        f.shadow = BroadcastPop.softBox(Math.max(6, Math.round(26 * k)), 0x8C000000, R * k);
        // the door: the competition's colour deepening across it
        int dw = Math.max(2, Math.round(180 * k));
        f.doorStrip = Bitmap.createBitmap(dw, 8, Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, dw, 0, shades[1], f.door, Shader.TileMode.CLAMP));
        new Canvas(f.doorStrip).drawRect(0, 0, dw, 8, p);
        f.line.setStyle(Paint.Style.STROKE);
        f.line.setStrokeWidth(Math.max(1.5f, 3 * k));
        f.line.setColor(0xDCFFFFFF);
        return f;
    }

    /** The two halves in the kits' colours, the seam, the crests over the names, rounded with its outline. */
    static Bitmap halves(Card c, int cw, int ch, float k, Typeface semi) {
        Bitmap b = Bitmap.createBitmap(Math.max(2, cw), Math.max(2, ch), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float rad = R * k;
        RectF all = new RectF(0, 0, cw, ch);
        int save = cv.saveLayer(0, 0, cw, ch, null);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        cv.drawRoundRect(all, rad, rad, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        p.setColor(c.homeKit | 0xFF000000);
        cv.drawRect(all, p);
        // the away half: right of the seam, which bulges sideways along a half sine
        Path seam = new Path();
        float cx = cw / 2f, bulge = BULGE * k;
        seam.moveTo(cx, 0);
        for (int y = 0; y <= ch; y += Math.max(1, Math.round(3 * k))) seam.lineTo(cx + bulge * (float) Math.sin(Math.PI * y / ch), y);
        seam.lineTo(cx, ch);
        Path away = new Path(seam);
        away.lineTo(cw, ch);
        away.lineTo(cw, 0);
        away.close();
        p.setColor(c.awayKit | 0xFF000000);
        cv.drawPath(away, p);
        p.setXfermode(null);
        Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG);
        ln.setStyle(Paint.Style.STROKE);
        ln.setStrokeWidth(Math.max(3f, ch / 140f));
        ln.setColor(NAVY);
        Path seamLine = new Path();
        seamLine.moveTo(cx, 0);
        for (int y = 0; y <= ch; y += Math.max(1, Math.round(3 * k))) seamLine.lineTo(cx + bulge * (float) Math.sin(Math.PI * y / ch), y);
        cv.drawPath(seamLine, ln);
        cv.restoreToCount(save);
        // each half: its crest large, its name under it
        crest(cv, c.homeCrest, c.home, cw / 4f, ch / 2f - 50 * k, CREST * k, c.homeKit, semi, k);
        crest(cv, c.awayCrest, c.away, cw * 3 / 4f, ch / 2f - 50 * k, CREST * k, c.awayKit, semi, k);
        name(cv, c.home, cw / 4f, ch - 80 * k, c.homeKit, semi, k, cw * 0.44f);
        name(cv, c.away, cw * 3 / 4f, ch - 80 * k, c.awayKit, semi, k, cw * 0.44f);
        // its thin white outline
        Paint out = new Paint(Paint.ANTI_ALIAS_FLAG);
        out.setStyle(Paint.Style.STROKE);
        out.setStrokeWidth(Math.max(1.5f, 3 * k));
        out.setColor(0xDCFFFFFF);
        float in = out.getStrokeWidth() / 2f;
        cv.drawRoundRect(new RectF(in, in, cw - in, ch - in), rad, rad, out);
        return b;
    }

    /** A crest size wide centred at (cx, cy) with its soft shadow; none known: the club's initials on a disc. */
    private static void crest(Canvas cv, Bitmap img, String name, float cx, float cy, float size, int kit, Typeface semi, float k) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (img == null || img.isRecycled() || img.getWidth() <= 0 || img.getHeight() <= 0) {
            float r = size * 0.36f;
            p.setColor(0x33000000);
            cv.drawCircle(cx + 6 * k, cy + 10 * k, r, p);
            p.setColor(WHITE);
            cv.drawCircle(cx, cy, r, p);
            p.setColor(kit | 0xFF000000);
            p.setTypeface(semi);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(r * 0.8f);
            String code = StatArt.initials(name);
            if (BroadcastPop.inkOn(kit) == NAVY) p.setColor(NAVY);
            cv.drawText(code == null ? "" : code, cx, cy + r * 0.28f, p);
            return;
        }
        float s = Math.min(size / img.getWidth(), size / img.getHeight());
        float w = img.getWidth() * s, h = img.getHeight() * s;
        RectF d = new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        // its shadow: the crest's own shape, soft and dark, a little down and right
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        sh.setColorFilter(new PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN));
        sh.setMaskFilter(new BlurMaskFilter(Math.max(2f, 16 * k), BlurMaskFilter.Blur.NORMAL));
        cv.drawBitmap(img, null, new RectF(d.left + 8 * k, d.top + 12 * k, d.right + 8 * k, d.bottom + 12 * k), sh);
        cv.drawBitmap(img, null, d, p);
    }

    /** A club's name at (cx, baseline y), white on a dark kit and navy on a light one, with its soft shadow. */
    private static void name(Canvas cv, String s, float cx, float y, int kit, Typeface semi, float k, float max) {
        if (s == null || s.trim().isEmpty()) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(semi);
        p.setTextAlign(Paint.Align.CENTER);
        float size = NAME * k;
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > max) p.setTextSize(Math.max(size * 0.6f, size * max / w));
        int ink = ink(kit);
        p.setColor(ink);
        p.setShadowLayer(8 * k, 3 * k, 5 * k, ink == WHITE ? 0x82000000 : 0x32000000);
        String out = s.trim();
        if (p.measureText(out) > max) {
            int n = p.breakText(out, true, max - p.measureText("…"), null);
            out = out.substring(0, Math.max(0, n)).trim() + "…";
        }
        cv.drawText(out, cx, y, p);
    }

    /** The competition's logo w wide (its own shape), in white where it sits on a dark tile; null without one. */
    private static Bitmap logo(Bitmap src, int w, boolean white) {
        if (src == null || src.isRecycled() || src.getWidth() <= 0 || src.getHeight() <= 0 || w <= 0) return null;
        float s = Math.min(w / (float) src.getWidth(), w / (float) src.getHeight());
        int bw = Math.max(1, Math.round(src.getWidth() * s)), bh = Math.max(1, Math.round(src.getHeight() * s));
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (white) p.setColorFilter(new PorterDuffColorFilter(WHITE, PorterDuff.Mode.SRC_IN));
        new Canvas(b).drawBitmap(src, null, new RectF(0, 0, bw, bh), p);
        return b;
    }

    /** Pure: ease out (a cubic), 0 to 1 clamped. */
    static float ease(float t) {
        return BroadcastPop.ease(t);
    }

    /** Pure: ease in and out (smoothstep), 0 to 1 clamped. */
    static float eio(float t) {
        float x = Math.max(0f, Math.min(1f, t));
        return x * x * (3 - 2 * x);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Pure: its opacity ms from its start: whole until it fades, nothing once it has (TOTAL_MS). */
    public static float alpha(long ms) {
        float tt = ms / 1000f * SPEED;
        return 1f - eio((tt - 3.0f) / 0.45f);
    }

    /**
     * The card ms from its start, centred in a picture w x h: only moving, scaling, clipping and fading what render made
     * (the glass panel, the tile and the door are its own colour's rounded boxes).
     */
    public static void draw(Canvas cv, Frames f, long ms, int w, int h) {
        if (f == null || !f.usable() || ms < 0 || ms >= TOTAL_MS) return;
        float t = ms / 1000f * SPEED, k = f.k;
        float cxs = w / 2f, cys = h / 2f;
        Paint fill = f.fill;
        if (t < 0.75f) {
            // 1) a frosted panel in the competition's colour fades in big, then tightens into its solid tile
            float p = ease(t / 0.7f), q = eio((t - 0.15f) / 0.5f);
            float bw = lerp(1100f, TW, q) * k, bh = lerp(380f, TH, q) * k;
            float solid = eio((t - 0.3f) / 0.35f), rad = lerp(40f, 34f, solid) * k;
            float a = Math.min(1f, p * 1.5f);
            drop(cv, f, cxs - bw / 2f, cys - bh / 2f, bw, bh, 34f * k, solid * a);
            f.r.set(cxs - bw / 2f, cys - bh / 2f, cxs + bw / 2f, cys + bh / 2f);
            fill.setShader(null);
            fill.setColor(f.comp | 0xFF000000);
            fill.setAlpha(Math.round(lerp(90f, 255f, solid) * a));
            cv.drawRoundRect(f.r, rad, rad, fill);
            // a frosted sheen while it is still glass
            if (solid < 1f) {
                fill.setColor(0xFFFFFFFF);
                fill.setAlpha(Math.round(46 * (1f - solid) * a));
                cv.drawRoundRect(f.r, rad, rad, fill);
            }
            float la = eio((t - 0.25f) / 0.3f);
            if (la > 0f && f.logo != null) {
                float cs = lerp(300f, 120f, q) * k * 1.25f;
                float s = cs / Math.max(f.logo.getWidth(), f.logo.getHeight());
                float lw = f.logo.getWidth() * s, lh = f.logo.getHeight() * s;
                f.d.set(cxs - lw / 2f, cys - lh / 2f, cxs + lw / 2f, cys + lh / 2f);
                f.pic.setAlpha(Math.round(255 * la));
                cv.drawBitmap(f.logo, null, f.d, f.pic);
                f.pic.setAlpha(255);
            }
            return;
        }
        if (t < 1.35f) {
            // 2) the tile opens out sideways into the card from its middle; the darker door slides off its right edge
            float q = ease((t - 0.75f) / 0.55f);
            float bw = lerp(TW, CW, q) * k, bh = lerp(TH, CH, ease((t - 0.75f) / 0.4f)) * k;
            float x = cxs - bw / 2f, y = cys - bh / 2f, rad = lerp(34f, R, q) * k;
            drop(cv, f, x, y, bw, bh, f.rad, 1f);
            f.r.set(x, y, x + bw, y + bh);
            f.clip.reset();
            f.clip.addRoundRect(f.r, rad, rad, Path.Direction.CW);
            cv.save();
            cv.clipPath(f.clip);
            // the competition's colour behind as it opens, the card over it from the middle
            fill.setShader(null);
            fill.setColor(f.comp | 0xFF000000);
            cv.drawRect(f.r, fill);
            f.d.set(cxs - f.cw / 2f, cys - f.ch / 2f, cxs + f.cw / 2f, cys + f.ch / 2f);
            cv.drawBitmap(f.card, null, f.d, f.pic);
            float dw = lerp(180f, 0f, ease((t - 0.95f) / 0.4f)) * k;
            if (dw > 0.5f) {
                f.d2.set(x + bw - dw, y, x + bw, y + bh);
                cv.drawBitmap(f.doorStrip, null, f.d2, f.pic);
            }
            cv.restore();
            cv.drawRoundRect(f.r.left + f.line.getStrokeWidth() / 2f, f.r.top + f.line.getStrokeWidth() / 2f,
                    f.r.right - f.line.getStrokeWidth() / 2f, f.r.bottom - f.line.getStrokeWidth() / 2f, rad, rad, f.line);
            return;
        }
        // 3) held, then faded where it is
        float a = 1f - eio((t - 3.0f) / 0.45f);
        if (a <= 0f) return;
        float x = cxs - f.cw / 2f, y = cys - f.ch / 2f;
        drop(cv, f, x, y, f.cw, f.ch, f.rad, a);
        f.d.set(x, y, x + f.cw, y + f.ch);
        f.pic.setAlpha(Math.round(255 * a));
        cv.drawBitmap(f.card, null, f.d, f.pic);
        f.pic.setAlpha(255);
    }

    /** The card's (or the tile's) drop shadow under (x, y) w x h, at strength a. */
    private static void drop(Canvas cv, Frames f, float x, float y, float w, float h, float rad, float a) {
        if (f.shadow == null || a <= 0f) return;
        float blur = Math.max(6, Math.round(26 * f.k));
        f.d.set(x + 8 * f.k - 2 * blur, y + 20 * f.k - 2 * blur, x + w + 8 * f.k + 2 * blur, y + h + 20 * f.k + 2 * blur);
        f.pic.setAlpha(Math.round(255 * Math.min(1f, a)));
        BroadcastPop.nine(cv, f.shadow, f.d, f.pic, f.src, f.d2);
        f.pic.setAlpha(255);
    }

    /** Pure: a moment in words for the logs and the tests. */
    public static String words(String card) {
        return card == null ? "" : card.toUpperCase(Locale.ROOT);
    }
}
