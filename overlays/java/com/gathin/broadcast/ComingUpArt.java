package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.time.ZoneId;

/**
 * How Coming up looks (ComingUp: what it says), the same on Homefield TV and the phone, drawn at any scale.
 *
 * <pre>
 *   panel (380 x 600 design px, rounded 16, light #F0F2F6; the TV's pop-up draws it at ComingUp.POP_SCALE)
 *     header     the day ("Tonight", "Tomorrow", "Sunday") in bold navy; the competition's logo and name under it
 *     picture    100 to 330: the Sky Ribbon blue falling down it (KitBoards.SKY_TOP to SKY_FOOT) with soft faint
 *                diagonal bands, as the Sky header's; the two clubs' crests large on it, home in the left half and away
 *                in the right, each on a soft light (no crest: a shield in the side's colour with its initials); a sport
 *                of people (tennis, a fight, a race) its competition's logo in the middle, else its own mark (a car, a
 *                flag, a trophy); never a player's photo; LIVE in red at its top left while it is on
 *     match      "Home  v" / "Away" in bold navy (a race's name in two lines); the time ("5pm", "6.30pm") or LIVE · 67'
 *     channel    the family's own playlist's logo for the channel, else a dark rounded tag with its name
 *     button     "[OK] Set a reminder" (navy when the remote is on the panel), "✓ Reminder set" in green, "[OK] Watch now"
 *                on one already on (red when the remote is on it); the remote's key drawn as OkKey
 *     focus      a white ring round it, 12 out
 *   card (the phone's Sports, w x 330 dp): dark glass, the same picture on top with the competition and the day on it,
 *     the match in white, the time and the channel, a "Tap to set a reminder" button
 *   header (the pop-up's top line): COMING UP, the hint with the OK key, the homefield sports lockup at the right; the
 *              TV's corner pop-up's (cornerHeader) in two lines over its row: COMING UP and the lockup, the hint under them
 *   reminder (760 x 170): the lockup, "Starting in 5 min:  Home v Away", the channel, competition · time, [OK] Watch now
 * </pre>
 *
 * Drawn onto a bitmap once a state (ComingUpView keeps them), never each frame. No broadcaster's name or logo of its own
 * drawing; the channel's logo is the family's playlist's.
 */
public final class ComingUpArt {
    /** Pictures by address at a size (null while not there: the host draws again once it is). */
    public interface Pics {
        Bitmap get(String url, int w, int h);
    }

    public static final float W = 380f, H = 600f, RAD = 16f, RING = 12f, ART_TOP = 100f, ART_BOT = 330f;
    /** The phone card's height (dp) and its picture's. */
    public static final float CARD_H = 330f, CARD_ART = 158f;
    /** The reminder card. */
    public static final float REM_W = 760f, REM_H = 170f;

    public static final int BODY = 0xFFF0F2F6, NAVY = 0xFF16225C, GREY = 0xFF5A6482, SOFT = 0xFFE1E5EE, INK = 0xFF3C4664,
            GREEN = 0xFF168C50, RED = 0xFFD61C28, TAG = 0xFF1E1E24, CARD = 0xFF1C1F2A, NIGHT = 0xF0101630;
    /** The Sky Ribbon blue (KitBoards' own). */
    public static final int SKY_TOP = KitBoards.SKY_TOP, SKY_FOOT = KitBoards.SKY_FOOT;

    private static Typeface bold, medium;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint sky = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF(), src = new RectF();
    private final ZoneId zone;

    public ComingUpArt(Context c, ZoneId zone) {
        synchronized (ComingUpArt.class) {
            if (bold == null) bold = font(c, "broadcast/fonts/Inter-600.ttf", Typeface.DEFAULT_BOLD);
            if (medium == null) medium = font(c, "broadcast/fonts/Inter-500.ttf", Typeface.DEFAULT);
        }
        this.zone = zone == null ? ZoneId.systemDefault() : zone;
    }

    private static Typeface font(Context c, String path, Typeface or) {
        try {
            return c == null ? or : Typeface.createFromAsset(c.getAssets(), path);
        } catch (RuntimeException e) {
            return or;
        }
    }

    private void type(Typeface t, float size, int colour) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(t);
        p.setTextSize(size);
        p.setColor(colour);
        p.setLetterSpacing(0f);
    }

    private float mid(float cy) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    private String fit(String s, float w) {
        if (s == null) return "";
        if (p.measureText(s) <= w) return s;
        for (int n = s.length() - 1; n > 0; n--) {
            String t = s.substring(0, n).trim() + "…";
            if (p.measureText(t) <= w) return t;
        }
        return "";
    }

    // ---- the TV's panel ---------------------------------------------------------------------------------------------

    /** The panel's bitmap at k screen px a design px, its focus ring's room round it (RING), focused or not, set or not. */
    public Bitmap panel(ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, long now, Pics pics) {
        return panel(d, k, focused, set, tv, now, pics, focused);
    }

    /**
     * As panel, its focus ring drawn on it or not (ring: false where the ring is drawn by itself, gliding from panel to
     * panel: ring()).
     */
    public Bitmap panel(ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, long now, Pics pics, boolean ring) {
        int w = Math.round((W + RING * 2) * k), h = Math.round((H + RING * 2) * k);
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        c.translate(RING, RING);
        panel(c, d, k, focused, set, tv, now, pics, ring);
        return b;
    }

    /** The panel drawn at 0, 0 in design px (the canvas scaled by k already), its ring outside it. */
    public void panel(Canvas c, ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, long now, Pics pics) {
        panel(c, d, k, focused, set, tv, now, pics, focused);
    }

    /**
     * The focus ring alone, round a panel's bitmap whose top left is at left, top (screen px, k px a design px): drawn by
     * the host over the panels so it glides from one to the next.
     */
    public void ring(Canvas c, float left, float top, float k, float alpha) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5f * k);
        p.setColor(0xFFFFFFFF);
        p.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
        r.set(left + 2.5f * k, top + 2.5f * k, left + (W + 2 * RING - 2.5f) * k, top + (H + 2 * RING - 2.5f) * k);
        c.drawRoundRect(r, 26f * k, 26f * k, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void panel(Canvas c, ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, long now, Pics pics, boolean ring) {
        r.set(0, 0, W, H);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(BODY);
        c.drawRoundRect(r, RAD, RAD, p);
        // The day, the competition's logo and its name.
        type(bold, 30f, NAVY);
        c.drawText(fit(ComingUp.day(d.start, now, zone, d.live), W - 44f), 22f, mid(36f), p);
        float cx = 22f;
        Bitmap logo = pic(pics, d.compLogo, 26f * k, 26f * k);
        if (logo != null) {
            fitInto(c, logo, cx, 62f, 26f, 26f);
            cx += 32f;
        }
        type(medium, 19f, GREY);
        c.drawText(fit(d.comp, W - cx - 22f), cx, mid(75f), p);
        // The picture.
        art(c, d, 0f, ART_TOP, W, ART_BOT, k, pics, false);
        // The match, its time, its channel.
        type(bold, 30f, NAVY);
        if (d.solo()) {
            String[] two = lines(d.title(), W - 44f);
            c.drawText(two[0], 22f, mid(372f), p);
            if (!two[1].isEmpty()) c.drawText(two[1], 22f, mid(410f), p);
        } else {
            String v = "  v";
            c.drawText(fit(d.home, W - 44f - p.measureText(v)) + v, 22f, mid(372f), p);
            c.drawText(fit(d.away, W - 44f), 22f, mid(410f), p);
        }
        if (d.live) type(bold, 26f, RED);
        else type(medium, 26f, INK);
        c.drawText(ComingUp.when(d, zone), 22f, mid(470f), p);
        float lw = channel(c, d, 22f, 494f, 40f, 170f, k, pics, TAG);
        if (lw > 0f) named(c, d.channel, 22f + lw + 12f, W - 22f, 514f, 17f, 14f, GREY);
        // The button.
        r.set(18f, 548f, W - 18f, 588f);
        int fill, ink, disc, discInk;
        if (set && !d.live) {
            fill = GREEN;
            ink = 0xFFFFFFFF;
            disc = 0xFFFFFFFF;
            discInk = GREEN;
        } else if (focused) {
            fill = d.live ? RED : NAVY;
            ink = 0xFFFFFFFF;
            disc = 0xFFFFFFFF;
            discInk = fill;
        } else {
            fill = SOFT;
            ink = d.live ? RED : INK;
            disc = d.live ? RED : NAVY;
            discInk = 0xFFFFFFFF;
        }
        p.setColor(fill);
        c.drawRoundRect(r, 12f, 12f, p);
        type(bold, 20f, ink);
        OkKey.centred(c, ComingUp.action(d.live, set, tv), r.centerX(), mid(r.centerY()), p, 8f, disc, 0, discInk);
        if (focused && ring) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            p.setColor(0xFFFFFFFF);
            r.set(-RING + 2.5f, -RING + 2.5f, W + RING - 2.5f, H + RING - 2.5f);
            c.drawRoundRect(r, 26f, 26f, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** A race's name, say, in at most two lines across w. */
    private String[] lines(String s, float w) {
        String t = s == null ? "" : s.trim();
        if (p.measureText(t) <= w) return new String[]{t, ""};
        int best = -1;
        for (int i = t.indexOf(' '); i > 0; i = t.indexOf(' ', i + 1)) if (p.measureText(t.substring(0, i)) <= w) best = i;
        if (best < 0) return new String[]{fit(t, w), ""};
        return new String[]{t.substring(0, best), fit(t.substring(best + 1), w)};
    }

    /**
     * The channel's logo (the playlist's) at x, y, h high and at most maxW wide, its width drawn returned; else its name
     * on a tag of tag's colour, and 0.
     */
    private float channel(Canvas c, ComingUp.Panel d, float x, float y, float h, float maxW, float k, Pics pics, int tag) {
        Bitmap logo = pic(pics, d.channelLogo, maxW * k, h * k);
        if (logo != null) {
            float s = Math.min(maxW / logo.getWidth(), h / logo.getHeight());
            fitInto(c, logo, x, y, maxW, h, true);
            return logo.getWidth() * s;
        }
        type(bold, h * 0.55f, 0xFFFFFFFF);
        String name = fit(d.channel, maxW - h * 0.7f);
        float w = p.measureText(name) + h * 0.7f;
        p.setColor(tag);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, h * 0.2f, h * 0.2f, p);
        p.setColor(0xFFFFFFFF);
        c.drawText(name, x + h * 0.35f, mid(y + h / 2f), p);
        return 0f;
    }

    /**
     * The channel's name, small, beside its logo: from x, its middle at cy, at size or smaller down to least, only when it
     * fits whole before right; else nothing (the logo says it).
     */
    private void named(Canvas c, String name, float x, float right, float cy, float size, float least, int colour) {
        if (name == null || name.isEmpty()) return;
        for (float s = size; s >= least; s -= 1f) {
            type(medium, s, colour);
            if (x + p.measureText(name) <= right) {
                c.drawText(name, x, mid(cy), p);
                return;
            }
        }
    }

    private static Bitmap pic(Pics pics, String url, float w, float h) {
        if (pics == null || url == null || url.isEmpty()) return null;
        Bitmap b = pics.get(url, Math.max(1, Math.round(w)), Math.max(1, Math.round(h)));
        return b == null || b.isRecycled() ? null : b;
    }

    private void fitInto(Canvas c, Bitmap b, float x, float y, float w, float h) {
        fitInto(c, b, x, y, w, h, false);
    }

    /** A picture whole inside the box (its left at x when left, else its middle), never stretched. */
    private void fitInto(Canvas c, Bitmap b, float x, float y, float w, float h, boolean left) {
        float s = Math.min(w / b.getWidth(), h / b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        float l = left ? x : x + (w - bw) / 2f;
        r.set(l, y + (h - bh) / 2f, l + bw, y + (h + bh) / 2f);
        p.setShader(null);
        p.setAlpha(255);
        c.drawBitmap(b, null, r, p);
    }

    /**
     * The picture between left, top and right, bottom: the Sky blue down it, its soft bands, the two sides' crests (or the
     * competition's logo, a race's mark), LIVE at its top left; rounded at its top corners when card (the phone's).
     */
    private void art(Canvas c, ComingUp.Panel d, float left, float top, float right, float bottom, float k, Pics pics, boolean card) {
        float aw = right - left, ah = bottom - top;
        c.save();
        path.reset();
        if (card) path.addRoundRect(new RectF(left, top, right, bottom), new float[]{22f, 22f, 22f, 22f, 0, 0, 0, 0}, Path.Direction.CW);
        else path.addRect(left, top, right, bottom, Path.Direction.CW);
        c.clipPath(path);
        sky.setShader(new LinearGradient(0, top, 0, bottom, SKY_TOP, SKY_FOOT, Shader.TileMode.CLAMP));
        c.drawRect(left, top, right, bottom, sky);
        // Soft faint bands leaning down to the left, as the Sky header's.
        p.setShader(null);
        p.setColor(0x16FFFFFF);
        float band = ah * 0.2f, lean = ah * 0.52f;
        for (float x = left - lean; x < right + lean; x += ah * 0.39f) {
            path.reset();
            path.moveTo(x, top);
            path.lineTo(x + band, top);
            path.lineTo(x + band - lean, bottom);
            path.lineTo(x - lean, bottom);
            path.close();
            c.drawPath(path, p);
        }
        // A soft light along the top.
        sky.setShader(new LinearGradient(0, top, 0, top + ah * 0.5f, 0x1AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(left, top, right, top + ah * 0.5f, sky);
        if (ComingUp.teams(d.sport) || !d.solo() && (!empty(d.homeCrest) || !empty(d.awayCrest))) {
            // The two clubs' crests, large: home in the left half, away in the right.
            // The phone's card has its chips along the picture's top: its crests a little smaller and lower.
            float cs = Math.min(ah * (card ? 0.54f : CREST), aw * 0.4f), cy = top + ah * (card ? 0.6f : 0.5f);
            crest(c, d.homeCrest, d.home, d.homeKit, 0xFFF0F0F0, left + aw * 0.27f, cy, cs, k, pics);
            crest(c, d.awayCrest, d.away, d.awayKit, 0xFFC81E28, right - aw * 0.27f, cy, cs, k, pics);
        } else {
            // A sport of people (tennis, a fight, a race): its competition's logo in the middle, else its own mark.
            float cs = ah * (card ? 0.54f : CREST), cy = top + ah * (card ? 0.6f : 0.5f);
            Bitmap logo = pic(pics, d.compLogo, cs * k, cs * k);
            if (logo != null) {
                glow(c, left + aw / 2f, cy, cs);
                fitInto(c, logo, left + aw / 2f - cs / 2f, cy - cs / 2f, cs, cs);
            } else {
                mark(c, d.sport, left + aw / 2f, top + ah * 0.54f, ah * 0.62f);
            }
        }
        c.restore();
        if (d.live) {
            type(bold, card ? 12f : 18f, 0xFFFFFFFF);
            p.setLetterSpacing(0.08f);
            float pad = card ? 8f : 12f, tw = p.measureText("LIVE"), hh = card ? 22f : 32f;
            float x = card ? right - 12f - tw - pad * 2f : left + 12f, y = top + (card ? 12f : 12f);
            r.set(x, y, x + tw + pad * 2f, y + hh);
            p.setColor(RED);
            c.drawRoundRect(r, hh / 2f, hh / 2f, p);
            p.setColor(0xFFFFFFFF);
            c.drawText("LIVE", x + pad, mid(y + hh / 2f), p);
            p.setLetterSpacing(0f);
        }
    }

    /** A crest's height (and most width) in the picture, as a share of the picture's height. */
    static final float CREST = 0.64f;

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }

    /** A soft light behind a crest, so a dark one stands out on the blue. */
    private void glow(Canvas c, float cx, float cy, float s) {
        sky.setShader(new android.graphics.RadialGradient(cx, cy, s * 0.72f, new int[]{0x40FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, s * 0.72f, sky);
        sky.setShader(null);
    }

    /**
     * A side's crest, whole, s across at most, its middle at cx, cy; while it has none (or it isn't in yet), a shield in
     * the side's colour with its initials.
     */
    private void crest(Canvas c, String url, String name, int kit, int fallback, float cx, float cy, float s, float k, Pics pics) {
        glow(c, cx, cy, s);
        Bitmap logo = pic(pics, url, s * k, s * k);
        if (logo != null) {
            fitInto(c, logo, cx - s / 2f, cy - s / 2f, s, s);
            return;
        }
        int shirt = kit != 0 ? kit | 0xFF000000 : fallback;
        int ink = light(shirt) ? NAVY : 0xFFFFFFFF;
        float w = s * 0.74f, h = s * 0.86f, l = cx - w / 2f, t = cy - h / 2f;
        path.reset();
        path.moveTo(l, t + h * 0.08f);
        path.quadTo(cx, t - h * 0.04f, l + w, t + h * 0.08f);
        path.lineTo(l + w, t + h * 0.5f);
        path.cubicTo(l + w, t + h * 0.78f, cx + w * 0.2f, t + h * 0.92f, cx, t + h);
        path.cubicTo(cx - w * 0.2f, t + h * 0.92f, l, t + h * 0.78f, l, t + h * 0.5f);
        path.close();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(shirt);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.035f);
        p.setColor(light(shirt) ? 0x661E2850 : 0xCCFFFFFF);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        type(bold, s * 0.24f, ink);
        String in = initials(name);
        c.drawText(in, cx - p.measureText(in) / 2f, mid(cy - h * 0.04f), p);
    }

    /** Pure: a side's initials for its shield: "Harbour Town" "HT", "Riverside" "RIV", "" for none. */
    static String initials(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "";
        String[] words = n.split("\\s+");
        if (words.length == 1) return n.substring(0, Math.min(3, n.length())).toUpperCase(java.util.Locale.UK);
        StringBuilder b = new StringBuilder();
        for (String w : words) if (!w.isEmpty() && b.length() < 3 && Character.isLetterOrDigit(w.charAt(0))) b.append(w.charAt(0));
        return b.toString().toUpperCase(java.util.Locale.UK);
    }

    /**
     * Pure: where a photo of bw by bh goes to fill the box l, t, r, b: as tall as the box (a cut-out stands on its foot,
     * its head near the top), wider if it would leave the box's sides bare, but never so much that the head is cut; centred
     * across, its foot on the box's foot (the line-ups' cover's players). Returns {left, top, right, bottom}.
     */
    static float[] fillRect(float bw, float bh, float l, float t, float r, float b) {
        float w = r - l, h = b - t;
        float s = Math.max(h * 0.98f / bh, Math.min(w * 0.9f / bw, h * 1.25f / bh));
        float dw = bw * s, dh = bh * s, cx = (l + r) / 2f;
        return new float[]{cx - dw / 2f, b - dh, cx + dw / 2f, b};
    }

    /** A race's or a tournament's own mark in white over the blue, s across, its middle at cx, cy. */
    private void mark(Canvas c, String sport, float cx, float cy, float s) {
        p.setShader(null);
        p.setColor(0xE6FFFFFF);
        path.reset();
        if (ComingUp.F1.equals(sport)) {
            // a single-seater from the side
            float l = cx - s * 0.75f, w = s * 1.5f, b = cy + s * 0.18f;
            path.moveTo(l, b);
            path.lineTo(l + w * 0.06f, b - s * 0.2f);
            path.lineTo(l + w * 0.42f, b - s * 0.24f);
            path.lineTo(l + w * 0.5f, b - s * 0.38f);
            path.lineTo(l + w * 0.62f, b - s * 0.38f);
            path.lineTo(l + w * 0.7f, b - s * 0.24f);
            path.lineTo(l + w * 0.9f, b - s * 0.24f);
            path.lineTo(l + w * 0.92f, b - s * 0.44f);
            path.lineTo(l + w, b - s * 0.44f);
            path.lineTo(l + w, b);
            path.close();
            c.drawPath(path, p);
            p.setColor(0xFF0A1C6E);
            c.drawCircle(l + w * 0.2f, b, s * 0.15f, p);
            c.drawCircle(l + w * 0.8f, b, s * 0.15f, p);
            p.setColor(0xE6FFFFFF);
            c.drawCircle(l + w * 0.2f, b, s * 0.07f, p);
            c.drawCircle(l + w * 0.8f, b, s * 0.07f, p);
        } else if (ComingUp.GOLF.equals(sport)) {
            c.drawRect(cx - s * 0.02f, cy - s * 0.45f, cx + s * 0.02f, cy + s * 0.4f, p);
            path.moveTo(cx + s * 0.02f, cy - s * 0.45f);
            path.lineTo(cx + s * 0.38f, cy - s * 0.3f);
            path.lineTo(cx + s * 0.02f, cy - s * 0.15f);
            path.close();
            p.setColor(0xFFE84B3C);
            c.drawPath(path, p);
            p.setColor(0xE6FFFFFF);
            c.drawCircle(cx - s * 0.2f, cy + s * 0.36f, s * 0.07f, p);
        } else {
            // a trophy
            path.moveTo(cx - s * 0.3f, cy - s * 0.42f);
            path.lineTo(cx + s * 0.3f, cy - s * 0.42f);
            path.cubicTo(cx + s * 0.3f, cy, cx + s * 0.12f, cy + s * 0.08f, cx + s * 0.06f, cy + s * 0.1f);
            path.lineTo(cx + s * 0.06f, cy + s * 0.26f);
            path.lineTo(cx + s * 0.2f, cy + s * 0.3f);
            path.lineTo(cx + s * 0.2f, cy + s * 0.4f);
            path.lineTo(cx - s * 0.2f, cy + s * 0.4f);
            path.lineTo(cx - s * 0.2f, cy + s * 0.3f);
            path.lineTo(cx - s * 0.06f, cy + s * 0.26f);
            path.lineTo(cx - s * 0.06f, cy + s * 0.1f);
            path.cubicTo(cx - s * 0.12f, cy + s * 0.08f, cx - s * 0.3f, cy, cx - s * 0.3f, cy - s * 0.42f);
            path.close();
            c.drawPath(path, p);
        }
    }

    // ---- the phone's card -------------------------------------------------------------------------------------------

    /** The phone's card w dp wide (CARD_H high) at k px a dp. */
    public Bitmap card(ComingUp.Panel d, float w, float k, boolean set, long now, Pics pics) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(CARD_H * k)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        card(c, d, w, k, set, now, pics);
        return b;
    }

    public void card(Canvas c, ComingUp.Panel d, float w, float k, boolean set, long now, Pics pics) {
        r.set(0, 0, w, CARD_H);
        p.setShader(null);
        p.setColor(CARD);
        c.drawRoundRect(r, 22f, 22f, p);
        art(c, d, 0f, 0f, w, CARD_ART, k, pics, true);
        // The competition on a soft chip at the top left; the day at the top right (LIVE there on now).
        type(bold, 12f, 0xFFFFFFFF);
        Bitmap logo = pic(pics, d.compLogo, 16f * k, 16f * k);
        float tw = p.measureText(fit(d.comp, w * 0.5f)), cw = tw + 20f + (logo != null ? 20f : 0f);
        r.set(12f, 12f, 12f + cw, 34f);
        p.setColor(0x47000000);
        c.drawRoundRect(r, 11f, 11f, p);
        float x = 22f;
        if (logo != null) {
            fitInto(c, logo, x - 2f, 15f, 16f, 16f);
            x += 18f;
        }
        p.setColor(0xFFFFFFFF);
        c.drawText(fit(d.comp, w * 0.5f), x, mid(23f), p);
        if (!d.live) {
            String day = ComingUp.day(d.start, now, zone, false);
            float dw = p.measureText(day) + 20f;
            r.set(w - 12f - dw, 12f, w - 12f, 34f);
            p.setColor(0xF2FFFFFF);
            c.drawRoundRect(r, 11f, 11f, p);
            p.setColor(NAVY);
            c.drawText(day, r.left + 10f, mid(23f), p);
        }
        // The match.
        type(bold, 19f, 0xFFFFFFFF);
        String[] two = d.solo() ? lines(d.title(), w - 32f) : p.measureText(d.title()) <= w - 32f ? new String[]{d.title(), ""}
                : new String[]{fit(d.home, w - 32f - p.measureText("  v")) + "  v", fit(d.away, w - 32f)};
        c.drawText(two[0], 16f, mid(CARD_ART + 24f), p);
        if (!two[1].isEmpty()) c.drawText(two[1], 16f, mid(CARD_ART + 48f), p);
        // Its time, and its channel at the right.
        float ty = CARD_ART + (two[1].isEmpty() ? 56f : 80f);
        if (d.live) type(bold, 14f, 0xFFFF6B6B);
        else type(medium, 14f, 0xB3FFFFFF);
        String when = ComingUp.when(d, zone);
        c.drawText(when, 16f, mid(ty), p);
        float lw = channelRight(c, d, w - 16f, ty - 13f, 26f, w * 0.45f, k, pics);
        if (lw > 0f) {
            // The channel's name, small, before its logo when there is room after the time.
            float left = 16f + p.measureText(when) + 14f, right = w - 16f - lw - 8f;
            for (float s = 12f; s >= 10f; s -= 1f) {
                type(medium, s, 0x99FFFFFF);
                float nw = p.measureText(d.channel == null ? "" : d.channel);
                if (nw > 0f && right - nw >= left) {
                    c.drawText(d.channel, right - nw, mid(ty), p);
                    break;
                }
            }
        }
        // The button.
        r.set(12f, CARD_H - 52f, w - 12f, CARD_H - 12f);
        p.setColor(d.live ? RED : set ? GREEN : 0x24FFFFFF);
        c.drawRoundRect(r, 20f, 20f, p);
        type(bold, 15f, 0xFFFFFFFF);
        String a = ComingUp.action(d.live, set, false);
        c.drawText(a, r.centerX() - p.measureText(a) / 2f, mid(r.centerY()), p);
    }

    /** The channel's logo with its right edge at right, h high, its width returned; else its name on a tag, and 0. */
    private float channelRight(Canvas c, ComingUp.Panel d, float right, float y, float h, float maxW, float k, Pics pics) {
        Bitmap logo = pic(pics, d.channelLogo, maxW * k, h * k);
        float w;
        if (logo != null) {
            float s = Math.min(maxW / logo.getWidth(), h / logo.getHeight());
            w = logo.getWidth() * s;
            fitInto(c, logo, right - w, y, w, h, true);
            return w;
        }
        type(bold, h * 0.5f, 0xFFFFFFFF);
        String name = fit(d.channel, maxW - h * 0.7f);
        w = p.measureText(name) + h * 0.7f;
        p.setColor(0x33FFFFFF);
        r.set(right - w, y, right, y + h);
        c.drawRoundRect(r, h * 0.25f, h * 0.25f, p);
        p.setColor(0xFFFFFFFF);
        c.drawText(name, right - w + h * 0.35f, mid(y + h / 2f), p);
        return 0f;
    }

    // ---- the pop-up's top line, the lockup ---------------------------------------------------------------------------

    /** Homefield's mark, "homefield" and "sports" on its red tab, its middle at cy, from x (right-aligned when right); its width. */
    public float lockup(Canvas c, float x, float cy, float size, boolean right) {
        type(bold, size, 0xFFFFFFFF);
        float mark = size * 1.25f, gap = size * 0.35f, w1 = p.measureText("homefield"), w2 = p.measureText("sports") + size * 0.7f;
        float total = mark + gap + w1 + gap * 0.9f + w2;
        float l = right ? x - total : x;
        PreStrip.mark(c, p, path, l, cy - mark / 2f, mark, 1f);
        type(bold, size, 0xFFFFFFFF);
        c.drawText("homefield", l + mark + gap, mid(cy), p);
        float tx = l + mark + gap + w1 + gap * 0.9f;
        p.setColor(0xFFD61C28);
        c.drawRect(tx, cy - size * 0.72f, tx + w2, cy + size * 0.72f, p);
        p.setColor(0xFFFFFFFF);
        c.drawText("sports", tx + size * 0.35f, mid(cy), p);
        return total;
    }

    /** The pop-up's top line across left to right at cy: COMING UP, the hint (its OK the key), the lockup. */
    public void header(Canvas c, float left, float right, float cy, float k, boolean tv) {
        type(bold, 34f * k, 0xFFFFFFFF);
        p.setFakeBoldText(true);
        c.drawText("COMING UP", left, mid(cy), p);
        p.setFakeBoldText(false);
        float lw = lockup(c, right, cy, 24f * k, true);
        type(medium, 20f * k, 0xFFE1E6F0);
        String hint = ComingUp.hint(tv);
        float hw = OkKey.width(hint, p, 8f * k);
        float hx = (left + right) / 2f - hw / 2f;
        // Kept clear of the lockup on a narrow screen.
        hx = Math.min(hx, right - lw - 24f * k - hw);
        if (hx > left + 260f * k) OkKey.line(c, hint, hx, mid(cy), p, 8f * k, 0xFFFFFFFF, 0, NAVY);
    }

    /** The corner pop-up's heading's height (design px at its k). */
    public static final float CORNER_HEAD = 66f;

    /**
     * The TV's corner pop-up's heading over its row, left to right, its top at top, k px a design px: COMING UP at the left
     * and the homefield sports lockup at the right, the hint (its OK the key) under them when it fits.
     */
    public void cornerHeader(Canvas c, float left, float right, float top, float k, boolean tv) {
        float cy = top + 20f * k;
        type(bold, 30f * k, 0xFFFFFFFF);
        p.setFakeBoldText(true);
        c.drawText("COMING UP", left, mid(cy), p);
        float tw = p.measureText("COMING UP");
        p.setFakeBoldText(false);
        if (right - left > tw + 260f * k) lockup(c, right, cy, 20f * k, true);
        type(medium, 18f * k, 0xFFE1E6F0);
        String hint = ComingUp.hint(tv);
        if (OkKey.width(hint, p, 7f * k) <= right - left) OkKey.line(c, hint, left, mid(top + 52f * k), p, 7f * k, 0xFFFFFFFF, 0, NAVY);
    }

    // ---- the reminder's card ----------------------------------------------------------------------------------------

    /** The reminder's card (REM_W x REM_H design px at k), for a game starting soon: OK watches it. */
    public Bitmap reminder(ComingUp.Panel d, float k, long now, Pics pics) {
        Bitmap b = Bitmap.createBitmap(Math.round(REM_W * k), Math.round(REM_H * k), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        r.set(0, 0, REM_W, REM_H);
        p.setShader(null);
        p.setColor(NIGHT);
        c.drawRoundRect(r, 18f, 18f, p);
        p.setColor(RED);
        r.set(0, 0, 10f, REM_H);
        c.drawRoundRect(r, 4f, 4f, p);
        lockup(c, 34f, 34f, 22f, false);
        type(bold, 30f, 0xFFFFFFFF);
        c.drawText(fit(ComingUp.starting(d.start, now) + ":  " + d.title(), REM_W - 68f), 34f, mid(84f), p);
        // The button first (its room kept), then the channel and the competition beside it.
        type(bold, 22f, NAVY);
        String a = "[OK]  Watch now";
        float bw = OkKey.width(a, p, 8f) + 44f;
        r.set(REM_W - 20f - bw, 108f, REM_W - 20f, 152f);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 12f, 12f, p);
        p.setColor(NAVY);
        OkKey.centred(c, a, r.centerX(), mid(r.centerY()), p, 8f, NAVY, 0, 0xFFFFFFFF);
        float right = r.left - 20f;
        channel(c, d, 34f, 112f, 40f, 160f, k, pics, 0xFF26283A);
        float lx = 34f + channelWidth(d, 40f, 160f, k, pics) + 16f;
        type(medium, 22f, 0xFFBEC8E1);
        String line = (d.comp == null || d.comp.isEmpty() ? "" : d.comp + "  ·  ") + ComingUp.time(d.start, zone);
        c.drawText(fit(line, right - lx), lx, mid(132f), p);
        return b;
    }

    private float channelWidth(ComingUp.Panel d, float h, float maxW, float k, Pics pics) {
        Bitmap logo = pic(pics, d.channelLogo, maxW * k, h * k);
        if (logo != null) return logo.getWidth() * Math.min(maxW / logo.getWidth(), h / logo.getHeight());
        type(bold, h * 0.55f, 0xFFFFFFFF);
        return p.measureText(fit(d.channel, maxW - h * 0.7f)) + h * 0.7f;
    }

    /** Pure: a light colour (dark ink on it). */
    static boolean light(int c) {
        return 0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF) > 170f;
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }
}
