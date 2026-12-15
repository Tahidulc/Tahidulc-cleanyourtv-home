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
import android.os.SystemClock;
import android.view.View;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The "Up next" card by the board (both apps, the same look): from about the 85th minute of the game on the board (or at
 * its full time, as the picture has reached it), once a game, for UP_MS: the next game on this channel ("UP NEXT ·
 * Eastgate City v Westport · 20:00 · on this channel · in 12 min"), or, where a game the family follows is live on another
 * channel, that one ("ON NOW · channel 104 · Eastgate City 0–0 Westport · 3' · press (OK) to switch", the remote's round OK
 * key drawn (OkKey): OK while the card is up switches to it on the TV; "tap to switch" on the phone). In the board's own colours: its header the board's chip colour (the
 * live red for ON NOW), its body the board's pop-outs' ground. Drawn once into a picture as it is set, then only placed.
 * Nothing read for it alone: the games and the guide already read.
 *
 * <p>On by default; its setting KEY in each app's scoreboard file, synced as SYNC.
 */
public final class UpNextCard extends View {
    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "up_next", SYNC = "board.upnext";
    /** Up this long, from this minute of the game on the board; a game kicking off within this long is "up next". */
    public static final long UP_MS = 12_000L, NEXT_WITHIN_MS = 4 * 3_600_000L;
    public static final int FROM_MINUTE = 85;
    /** ON NOW's red. */
    public static final int LIVE_RED = 0xFFE5243B;

    /** What the card says. */
    public static final class Data {
        /** ON NOW (another channel, live) rather than UP NEXT (this channel, later). */
        public boolean onNow;
        public String gameId = "", home = "", away = "", homeCode = "", awayCode = "";
        /** UP NEXT: its kick-off ("20:00") and how soon ("in 12 min"); ON NOW: the channel ("channel 104"), score and minute. */
        public String time = "", soon = "", channel = "", score = "", minute = "";
        public int homeColour, awayColour;
        public Bitmap homeCrest, awayCrest;
        /** The channel to switch to (ON NOW), the app's own key for it. */
        public String channelKey = "";
    }

    /** Pure: whether the card's moment has come for the game on the board: its minute as the picture has it, or full time. */
    public static boolean due(int minute, boolean fullTime) {
        return fullTime || minute >= FROM_MINUTE;
    }

    /** Pure: how soon a kick-off is in words ("in 12 min", "in 1 h 05", "starting now"). */
    public static String soon(long kickoff, long now) {
        long m = (kickoff - now + 59_999L) / 60_000L;
        if (m <= 0) return "starting now";
        if (m < 60) return "in " + m + " min";
        return String.format(Locale.ROOT, "in %d h %02d", m / 60, m % 60);
    }

    /** Pure: a kick-off's time on the clock ("20:00"), in zone. */
    public static String clock(long kickoff, ZoneId zone) {
        return Instant.ofEpochMilli(kickoff).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT));
    }

    /** Pure: "channel 104" for a channel's number, else its name. */
    public static String channelWords(int number, String name) {
        if (number > 0) return "channel " + number;
        return name == null ? "" : name.trim();
    }

    /** Once a game: the games whose card has come (by the board's game's id). Main thread. */
    public static final class Once {
        private final Set<String> done = new HashSet<>();

        /** Whether the card may come for this game (not yet shown for it). */
        public boolean may(String boardGame) {
            return boardGame != null && !done.contains(boardGame);
        }

        public void shown(String boardGame) {
            if (boardGame != null) done.add(boardGame);
        }

        /** Shown only a moment (something else took its place): it may come again. */
        public void again(String boardGame) {
            done.remove(boardGame);
        }
    }

    // ---- the view ------------------------------------------------------------------------------------------------------

    private int header = 0xFF0033A0, body = 0xFFFFFFFF, ink = 0xFF121316, dim = 0xFF5A6070;
    private boolean light = true, tap;
    private Data data;
    private Bitmap picture;
    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Typeface outfit, inter;
    private long shownAt;
    /** Pictures drawn (the tests: once a card, never a frame). */
    public int builds;

    public UpNextCard(Context c) {
        super(c);
        outfit = Outfit.at(c, 800);
        Typeface t;
        try {
            t = Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/Inter-600.ttf");
        } catch (RuntimeException e) {
            t = Typeface.DEFAULT_BOLD;
        }
        inter = t;
        setWillNotDraw(false);
    }

    /** The board's colours: its chip's (the header), its pop-outs' ground, words, quieter words; light. */
    /** On a phone: "tap to switch" (no remote key). */
    public void tap(boolean on) {
        if (tap == on) return;
        tap = on;
        draw();
    }

    public void look(int chip, int ground, int ink, int dim, boolean light) {
        this.header = BoardColours.opaque(chip);
        this.body = light ? 0xFFFFFFFF : BoardColours.opaque(ground);
        this.ink = light ? KitBoards.OBSIDIAN : ink;
        this.dim = light ? 0xFF5A6070 : dim;
        this.light = light;
        draw();
    }

    /** What it says (null: nothing, away). */
    public void set(Data d) {
        data = d;
        shownAt = SystemClock.uptimeMillis();
        draw();
    }

    public Data data() {
        return data;
    }

    /** Pure: its size for a board unit u high ({width, height}). */
    public static int[] size(float u) {
        return new int[]{Math.round(u * 10.4f), Math.round(u * 3.05f)};
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        draw();
    }

    private void draw() {
        int w = getWidth(), h = getHeight();
        if (picture != null) {
            picture.recycle();
            picture = null;
        }
        if (data == null || w <= 0 || h <= 0) {
            invalidate();
            return;
        }
        builds++;
        picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        paint(new Canvas(picture), w, h, data);
        invalidate();
    }

    private Paint words(Typeface t, float size, int colour) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(t);
        p.setTextSize(size);
        p.setColor(colour);
        return p;
    }

    private void paint(Canvas c, int w, int h, Data d) {
        float u = h / 3.05f, rr = u * 0.24f, hh = u * 0.86f;
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF all = new RectF(0, 0, w, h);
        Path clip = new Path();
        clip.addRoundRect(all, rr, rr, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        f.setColor(body);
        c.drawRect(all, f);
        int head = d.onNow ? LIVE_RED : header;
        f.setShader(new LinearGradient(0, 0, 0, hh, BoardColours.mix(head, 0xFFFFFFFF, 0.08f), BoardColours.mix(head, 0xFF000000, 0.2f),
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, hh, f);
        f.setShader(null);
        // the header's slants, faint
        f.setColor(0x14FFFFFF);
        for (int i = 0; i < 7; i++) {
            float bx = w * 0.42f + i * u * 0.8f;
            Path s = new Path();
            s.moveTo(bx, 0);
            s.lineTo(bx + u * 0.24f, 0);
            s.lineTo(bx + u * 0.69f, hh);
            s.lineTo(bx + u * 0.45f, hh);
            s.close();
            c.drawPath(s, f);
        }
        int headInk = BoardColours.inkFor(head) == BoardColours.NIGHT ? TextInk.NEAR_BLACK : 0xFFFFFFFF;
        float hy = hh / 2f;
        Paint cap = words(inter, u * 0.33f, headInk);
        cap.setLetterSpacing(0.12f);
        float x = u * 0.28f;
        if (d.onNow) {
            f.setColor(BoardColours.withAlpha(headInk, 80));
            c.drawCircle(x + u * 0.19f, hy, u * 0.19f, f);
            f.setColor(headInk);
            c.drawCircle(x + u * 0.19f, hy, u * 0.1f, f);
        } else {
            f.setColor(headInk);
            f.setStyle(Paint.Style.STROKE);
            f.setStrokeWidth(u * 0.04f);
            float cr = u * 0.17f;
            c.drawCircle(x + u * 0.19f, hy, cr, f);
            c.drawLine(x + u * 0.19f, hy - cr * 0.6f, x + u * 0.19f, hy, f);
            c.drawLine(x + u * 0.19f, hy, x + u * 0.19f + cr * 0.45f, hy + cr * 0.3f, f);
            f.setStyle(Paint.Style.FILL);
        }
        x += u * 0.52f;
        String title = d.onNow ? "ON NOW" : "UP NEXT";
        c.drawText(title, x, hy + cap.getTextSize() * 0.36f, cap);
        if (d.onNow && !d.channel.isEmpty()) {
            Paint ch = words(inter, u * 0.31f, BoardColours.mix(headInk, head, 0.18f));
            c.drawText(d.channel, x + cap.measureText(title) + u * 0.24f, hy + ch.getTextSize() * 0.36f, ch);
        }
        // the game
        float cy = hh + u * 0.7f, ds = u * 0.76f;
        Paint name = words(outfit, u * 0.48f, ink);
        Paint v = words(outfit, u * 0.41f, dim);
        Paint sc = words(outfit, u * 0.45f, ink);
        x = u * 0.28f;
        float right = w - u * 0.28f;
        String home = d.home, away = d.away;
        float scoreW = d.onNow ? sc.measureText(d.score) + u * 0.5f : v.measureText("v");
        float room = right - x - 2 * (ds + u * 0.18f) - scoreW - u * 0.6f;
        home = fit(home, d.homeCode, name, room / 2f);
        away = fit(away, d.awayCode, name, room / 2f);
        crest(c, f, x + ds / 2f, cy, ds, d.homeCrest, d.homeColour);
        x += ds + u * 0.18f;
        c.drawText(home, x, cy + name.getTextSize() * 0.36f, name);
        x += name.measureText(home) + u * 0.3f;
        if (d.onNow) {
            f.setColor(light ? 0xFFE9EBEF : BoardColours.withAlpha(ink, 0x24));
            c.drawRoundRect(new RectF(x - u * 0.06f, cy - u * 0.34f, x + scoreW - u * 0.06f, cy + u * 0.34f), u * 0.15f, u * 0.15f, f);
            c.drawText(d.score, x + u * 0.19f, cy + sc.getTextSize() * 0.36f, sc);
        } else {
            c.drawText("v", x, cy + v.getTextSize() * 0.36f, v);
        }
        x += scoreW + u * 0.3f;
        crest(c, f, x + ds / 2f, cy, ds, d.awayCrest, d.awayColour);
        x += ds + u * 0.18f;
        c.drawText(away, x, cy + name.getTextSize() * 0.36f, name);
        // the foot line
        float fy = h - u * 0.45f;
        f.setColor(light ? 0xFFE3E5EA : BoardColours.withAlpha(ink, 0x30));
        c.drawRect(u * 0.27f, fy - u * 0.49f, w - u * 0.27f, fy - u * 0.47f, f);
        Paint foot = words(inter, u * 0.34f, ink), soft = words(inter, u * 0.31f, dim);
        if (d.onNow) {
            Paint min = words(inter, u * 0.34f, 0xFFD11A2A);
            float mx = u * 0.3f;
            if (!d.minute.isEmpty()) {
                c.drawText(d.minute, mx, fy + min.getTextSize() * 0.36f, min);
                mx += min.measureText(d.minute) + u * 0.2f;
            }
            String after = "to switch";
            float ax = right - foot.measureText(after);
            if (tap) {
                // a phone: tapped, no key to name
                String press = "tap";
                c.drawText(after, ax, fy + foot.getTextSize() * 0.36f, foot);
                c.drawText(press, ax - u * 0.17f - foot.measureText(press), fy + foot.getTextSize() * 0.36f, foot);
            } else {
                // the remote's round OK key, drawn, in place of the word
                float kd = OkKey.size(foot.getTextSize()), kx = ax - u * 0.17f - kd;
                OkKey.draw(c, kx + kd / 2f, fy, kd, light ? KitBoards.OBSIDIAN : ink, light ? 0xFFFFFFFF : body);
                c.drawText(after, ax, fy + foot.getTextSize() * 0.36f, foot);
                String press = "press";
                c.drawText(press, kx - u * 0.17f - foot.measureText(press), fy + foot.getTextSize() * 0.36f, foot);
            }
        } else {
            Paint t = words(outfit, u * 0.37f, light ? 0xFFFFFFFF : body);
            float tw = t.measureText(d.time) + u * 0.4f;
            f.setColor(light ? KitBoards.OBSIDIAN : ink);
            c.drawRoundRect(new RectF(u * 0.27f, fy - u * 0.29f, u * 0.27f + tw, fy + u * 0.29f), u * 0.14f, u * 0.14f, f);
            c.drawText(d.time, u * 0.27f + u * 0.2f, fy + t.getTextSize() * 0.36f, t);
            c.drawText("on this channel", u * 0.27f + tw + u * 0.24f, fy + foot.getTextSize() * 0.36f, foot);
            if (!d.soon.isEmpty()) c.drawText(d.soon, right - soft.measureText(d.soon), fy + soft.getTextSize() * 0.36f, soft);
        }
        c.restore();
    }

    /** Pure but for measuring: a name as it fits room (its code where the whole name does not). */
    private static String fit(String full, String code, Paint p, float room) {
        if (full == null || full.isEmpty()) return code == null ? "" : code;
        if (p.measureText(full) <= room || code == null || code.isEmpty()) return full;
        return code;
    }

    private static void crest(Canvas c, Paint f, float cx, float cy, float d, Bitmap crest, int colour) {
        if (crest != null && !crest.isRecycled()) {
            float k = Math.min(d / crest.getWidth(), d / crest.getHeight());
            float w = crest.getWidth() * k, h = crest.getHeight() * k;
            c.drawBitmap(crest, null, new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f), f);
            return;
        }
        int col = colour == 0 ? 0xFF7A7F8C : BoardColours.opaque(colour);
        f.setColor(0xFFF2F3F5);
        c.drawCircle(cx, cy, d / 2f, f);
        f.setColor(col);
        c.drawCircle(cx, cy, d * 0.42f, f);
    }

    @Override protected void onDraw(Canvas c) {
        if (picture == null) return;
        // in over its first 300 ms, rising a little
        float t = Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / 300f);
        float e = 1f - (1f - t) * (1f - t);
        image.setAlpha(Math.round(255 * e));
        c.drawBitmap(picture, 0, (1f - e) * getHeight() * 0.15f, image);
        if (t < 1f) postInvalidateOnAnimation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (picture == null && data != null) draw();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (picture != null) {
            picture.recycle();
            picture = null;
        }
    }
}
