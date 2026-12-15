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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * The live score ticker along the bottom of the picture (both apps, the same look): the other games today in the
 * competitions the app follows, live, at half time or over ("NOR 1–0 MIL 34'"), a competition's mark between one
 * competition's games and the next, crawling at one steady speed behind a "LIVE · OTHER GAMES" label in the board's own
 * colours, fading out at both ends. Another game's goal (its score read up, or the launcher's alert for it) flashes in it
 * for FLASH_MS: its item grows into a green block, "GOAL EAS 3–2 WES · Halden 71'", glowing; with the ticker on, the board
 * says other games' goals here and not in a pop-up of their own (the apps let that alert go).
 *
 * <p>Kind to a slow TV: the items are drawn once into one strip (a bitmap, off the main thread) each time what they say
 * changes, and each frame only moves it (two bitmap draws, the bar and its fades: no text laid out, nothing made). Only
 * the crawl's own rows are drawn again each frame. Real data only: no games, no ticker (the apps hide it).
 *
 * <p>Off by default; its setting KEY in each app's scoreboard file, synced as SYNC.
 */
public final class ScoreTicker extends View {
    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "ticker", SYNC = "board.ticker";
    /** A goal's flash, and the most games it carries. */
    public static final long FLASH_MS = 6_000L;
    public static final int MOST = 18;
    /** Its bar's height as a share of the screen's (58 px at 1080), the room over it a flash stands in, its speed (bars a second). */
    public static final float BAR = 0.054f, PROUD = 0.3f, SPEED = 1.5f;
    /** The live minute's green (on dark, on light), the goal's green and its ink. */
    static final int MINUTE = 0xFF7BE3A0, MINUTE_LIGHT = 0xFF15803D, GREEN = 0xFF22C55E, GREEN_INK = 0xFF06210F;

    /** Live, at half time, over (as ESPN's states). */
    public static final int LIVE = 0, PRE = 1, POST = 2;

    /** One game as the ticker shows it. */
    public static final class Item {
        public String id = "", slug = "", home = "", away = "", detail = "";
        public int hs, as, state = PRE;
        public boolean halftime;
        /** The clubs' colours (0: none, a grey disc). */
        public int homeColour, awayColour;
        /** When it kicked off (the order within a competition). */
        public long kickoff;

        public Item() {}

        public Item(String id, String slug, String home, String away, int hs, int as, int state, boolean halftime, String detail) {
            this.id = id == null ? "" : id;
            this.slug = slug == null ? "" : slug;
            this.home = home == null ? "" : home;
            this.away = away == null ? "" : away;
            this.hs = hs;
            this.as = as;
            this.state = state;
            this.halftime = halftime;
            this.detail = detail == null ? "" : detail;
        }

        /** "34'", "HT", "FT" (or ESPN's words for it). */
        public String status() {
            if (state == POST) return "FT";
            if (halftime) return "HT";
            return detail;
        }

        public String score() {
            return hs + "–" + as;
        }
    }

    /** Pure: what an item says ("NOR 1–0 MIL 34'"). */
    public static String text(Item it) {
        String st = it.status();
        return it.home + " " + it.score() + " " + it.away + (st.isEmpty() ? "" : " " + st);
    }

    /** Pure: what a goal's flash says ("GOAL · EAS 3–2 WES · Halden 71'"), the scorer left out when not known. */
    public static String goalText(Item it, String scorer, String minute) {
        String who = scorer == null || scorer.trim().isEmpty() ? "" : " · " + scorer.trim() + (minute == null || minute.isEmpty() ? "" : " " + minute);
        return "GOAL · " + it.home + " " + it.score() + " " + it.away + who;
    }

    /**
     * Pure: the games the ticker carries: live, at half time or over today, never the board's own (watched), never one not
     * started; a competition's games together (in the order their competitions come), live before half time before full
     * time, earliest kick-off first; MOST at the most.
     */
    public static List<Item> pick(List<Item> all, String watched) {
        Map<String, List<Item>> byComp = new LinkedHashMap<>();
        if (all != null) {
            for (Item it : all) {
                if (it == null || it.state == PRE || it.id.isEmpty() || it.id.equals(watched)) continue;
                if (it.home.isEmpty() || it.away.isEmpty()) continue;
                List<Item> l = byComp.get(it.slug);
                if (l == null) byComp.put(it.slug, l = new ArrayList<>());
                l.add(it);
            }
        }
        List<Item> out = new ArrayList<>();
        // competitions with a game in play first
        List<List<Item>> groups = new ArrayList<>(byComp.values());
        Collections.sort(groups, (a, b) -> Integer.compare(rankOf(a), rankOf(b)));
        for (List<Item> g : groups) {
            Collections.sort(g, (a, b) -> a.state != b.state || a.halftime != b.halftime
                    ? Integer.compare(rank(a), rank(b)) : Long.compare(a.kickoff, b.kickoff));
            for (Item it : g) {
                if (out.size() >= MOST) return out;
                out.add(it);
            }
        }
        return out;
    }

    private static int rank(Item it) {
        return it.state == POST ? 2 : it.halftime ? 1 : 0;
    }

    private static int rankOf(List<Item> g) {
        int best = 3;
        for (Item it : g) best = Math.min(best, rank(it));
        return best;
    }

    /**
     * Pure: the games whose score went up since the scores before ({id: {home, away}}, null or empty: the first read, no
     * goal yet), by their ids; before is brought up to now.
     */
    public static List<String> scored(Map<String, int[]> before, List<Item> now) {
        List<String> out = new ArrayList<>();
        if (before == null || now == null) return out;
        boolean first = before.isEmpty();
        for (Item it : now) {
            int[] was = before.get(it.id);
            if (!first && was != null && it.hs + it.as > was[0] + was[1]) out.add(it.id);
            before.put(it.id, new int[]{it.hs, it.as});
        }
        return out;
    }

    /** Pure: a cup's mark (a trophy) or a league's (a star in a ring) between the competitions. */
    static boolean cup(String slug) {
        String s = slug == null ? "" : slug;
        return s.contains("cup") || s.equals("eng.fa") || s.contains("copa") || s.startsWith("uefa.") || s.startsWith("fifa.")
                || s.contains("champions");
    }

    /**
     * Pure: where the ticker goes on a screen sw x sh, its bar barH high: along the bottom inside the safe area (5 % of the
     * width at each side, 5 % of the height below). A board at the bottom keeps its place: the ticker runs beside it on
     * the side with more room, never under it; where that leaves too little, it sits over the board instead. {left, top,
     * right, bottom} of the bar.
     */
    public static int[] place(int sw, int sh, int bl, int bt, int br, int bb, int barH) {
        int sx = Math.round(sw * 0.05f), sy = Math.round(sh * 0.05f), gap = Math.max(4, barH / 4);
        int l = sx, r = sw - sx, b = sh - sy, t = b - barH;
        boolean board = br > bl && bb > bt;
        if (!board || bb <= t - gap || bt >= b + gap) return new int[]{l, t, r, b};
        int roomL = bl - gap - l, roomR = r - (br + gap);
        int least = Math.round(sw * 0.3f);
        if (Math.max(roomL, roomR) >= least) {
            if (roomR >= roomL) l = br + gap;
            else r = bl - gap;
            return new int[]{l, t, r, b};
        }
        b = bt - gap;
        t = b - barH;
        return new int[]{l, t, r, b};
    }

    // ---- the view ------------------------------------------------------------------------------------------------------

    /** Where the strips are drawn (a thread of its own; the tests and previews: at once). */
    public static volatile boolean inline;
    private static final Executor BUILD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ticker-strip");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    /** Its colours: the bar's ground, words, quieter words, the label's block and its words; light (dark words). */
    private int ground = 0xFF121317, ink = 0xFFFFFFFF, dim = 0xFFD5D8E0, block = 0xFF37003C, blockInk = 0xFFFFFFFF;
    private boolean light;
    private final Context app;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), image = new Paint(Paint.FILTER_BITMAP_FLAG),
            fadeL = new Paint(), fadeR = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private List<Item> items = new ArrayList<>();
    private String sign = "";
    /** The strip drawn now, its items' places in it {x0, x1} by id, and its width. */
    private Bitmap strip, label;
    private Map<String, float[]> at = new HashMap<>();
    private int stripW;
    /** Each draw of a strip asked (the tests: not one a frame). */
    public int builds;
    private int pending;
    /** Where the crawl is: its offset at anchorAt (uptime). */
    private float anchor;
    private long anchorAt;
    /** The goal flashing: its game, words, until when (uptime). */
    private String flashId, flashScorer = "", flashMinute = "";
    private long flashUntil, flashAt;
    private int barH, labelW;
    private Typeface outfit, inter;

    public ScoreTicker(Context c) {
        super(c);
        app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        outfit = Outfit.at(c, 800);
        inter = inter(c);
        setWillNotDraw(false);
    }

    private static Typeface interFace;

    private static synchronized Typeface inter(Context c) {
        if (interFace == null) {
            try {
                interFace = Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/Inter-600.ttf");
            } catch (RuntimeException e) {
                interFace = Typeface.DEFAULT_BOLD;
            }
        }
        return interFace;
    }

    /** The board's colours (its pop-outs'): the bar's ground, its words, its quieter words, the label's block; light. */
    public void look(int ground, int ink, int dim, int block, boolean light) {
        int g = BoardColours.opaque(ground), b = BoardColours.opaque(block == 0 ? ground : block);
        if (g == this.ground && ink == this.ink && dim == this.dim && b == this.block && light == this.light) return;
        this.ground = g;
        this.ink = ink;
        this.dim = dim;
        this.block = b;
        this.light = light;
        this.blockInk = BoardColours.inkFor(b) == BoardColours.NIGHT ? TextInk.NEAR_BLACK : 0xFFFFFFFF;
        fades();
        rebuild(true);
    }

    /** The games now (pick()'s); the strip drawn again only when what it says changes. */
    public void items(List<Item> now) {
        List<Item> l = now == null ? new ArrayList<>() : new ArrayList<>(now);
        String s = signOf(l);
        if (s.equals(sign)) return;
        items = l;
        sign = s;
        rebuild(false);
    }

    /** The games it carries now. */
    public List<Item> items() {
        return new ArrayList<>(items);
    }

    /** Whether it carries this game. */
    public boolean has(String id) {
        if (id == null) return false;
        for (Item it : items) if (id.equals(it.id)) return true;
        return false;
    }

    /** Whether there is anything to show. */
    public boolean any() {
        return !items.isEmpty();
    }

    /** Whether a goal is flashing in it now. */
    public boolean flashing() {
        return flashId != null && SystemClock.uptimeMillis() < flashUntil;
    }

    /** The game flashing now (null: none). */
    public String flashingId() {
        return flashing() ? flashId : null;
    }

    /**
     * Another game's goal: its item flashes for FLASH_MS (brought round to the left of the crawl), with the scorer and the
     * minute where known. False when the ticker does not carry the game (the apps then say it as before).
     */
    public boolean flash(String id, String scorer, String minute) {
        if (!has(id)) return false;
        flashId = id;
        flashScorer = scorer == null ? "" : scorer;
        flashMinute = minute == null ? "" : minute;
        flashAt = SystemClock.uptimeMillis();
        flashUntil = flashAt + FLASH_MS;
        rebuild(false);
        postDelayed(flashOver, FLASH_MS + 50);
        invalidate();
        return true;
    }

    private final Runnable flashOver = () -> {
        if (flashId != null && SystemClock.uptimeMillis() >= flashUntil) {
            flashId = null;
            rebuild(false);
        }
    };

    private static String signOf(List<Item> l) {
        StringBuilder b = new StringBuilder();
        for (Item it : l) b.append(it.id).append(':').append(text(it)).append(';');
        return b.toString();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        int bh = Math.round(h / (1f + PROUD));
        if (bh != barH) {
            barH = bh;
            fades();
            rebuild(true);
        }
    }

    private float crawlLeft() {
        return labelW + barH * 0.35f;
    }

    private void fades() {
        int w = getWidth();
        if (w <= 0 || barH <= 0) return;
        float fw = barH * 1.05f, cl = crawlLeft();
        int clear = BoardColours.withAlpha(ground, 0);
        fadeL.setShader(new LinearGradient(cl, 0, cl + fw, 0, ground, clear, Shader.TileMode.CLAMP));
        fadeR.setShader(new LinearGradient(w - fw, 0, w, 0, clear, ground, Shader.TileMode.CLAMP));
    }

    /** The strip (and with all, the label) drawn again, off the main thread, for what it says now. */
    private void rebuild(boolean all) {
        if (barH <= 0) return;
        final List<Item> l = new ArrayList<>(items);
        final int u = barH;
        final String fid = flashing() ? flashId : null, fs = flashScorer, fm = flashMinute;
        final int[] cols = {ground, ink, dim, block, blockInk, light ? 1 : 0};
        final int ticket = ++pending;
        final boolean withLabel = all || label == null;
        builds++;
        Runnable work = () -> {
            Map<String, float[]> places = new HashMap<>();
            Bitmap s = null, lb = null;
            try {
                s = l.isEmpty() ? null : drawStrip(l, u, fid, fs, fm, cols, places);
                if (withLabel) lb = drawLabel(u, cols);
            } catch (RuntimeException | OutOfMemoryError e) {
                s = null;
            }
            Bitmap ss = s, ll = lb;
            Runnable swap = () -> swap(ticket, ss, ll, places, fid);
            if (inline) swap.run();
            else post(swap);
        };
        if (inline) work.run();
        else BUILD.execute(work);
    }

    private void swap(int ticket, Bitmap s, Bitmap lb, Map<String, float[]> places, String fid) {
        if (ticket != pending) {
            if (s != null) s.recycle();
            return;
        }
        long now = SystemClock.uptimeMillis();
        float off = offsetAt(now);
        // keep the item at the crawl's left where it was (a new strip never jumps), or bring the flash round
        String keep = null;
        float dx = 0;
        for (Map.Entry<String, float[]> e : at.entrySet()) {
            if (off >= e.getValue()[0] && off < e.getValue()[1]) {
                keep = e.getKey();
                dx = off - e.getValue()[0];
            }
        }
        Bitmap old = strip;
        strip = s;
        stripW = s == null ? 0 : s.getWidth();
        at = places;
        if (lb != null) {
            if (label != null) label.recycle();
            label = lb;
            labelW = lb.getWidth();
            fades();
        }
        float[] f = fid == null ? null : places.get(fid);
        if (f != null && now - flashAt < 1_000L) off = f[0] - (getWidth() - crawlLeft()) * 0.25f;
        else if (keep != null && places.get(keep) != null) off = places.get(keep)[0] + dx;
        anchor = stripW > 0 ? ((off % stripW) + stripW) % stripW : 0;
        anchorAt = now;
        if (old != null && old != s) old.recycle();
        invalidate();
    }

    private float offsetAt(long now) {
        if (stripW <= 0) return 0;
        float o = anchor + (now - anchorAt) / 1000f * barH * SPEED;
        return ((o % stripW) + stripW) % stripW;
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(flashOver);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || barH <= 0 || strip == null) return;
        float top = h - barH, round = barH * 0.24f;
        // the bar
        fill.setColor(ground);
        r.set(0, top, w, h);
        c.drawRoundRect(r, round, round, fill);
        // the crawl, clipped to its rows (a flash stands proud of the bar)
        float cl = crawlLeft();
        long now = SystemClock.uptimeMillis();
        float off = offsetAt(now);
        int save = c.save();
        c.clipRect(cl, 0, w - barH * 0.25f, h);
        float y = h - strip.getHeight();
        for (float x = cl - off; x < w; x += stripW) c.drawBitmap(strip, x, y, image);
        // the flash glowing round its item
        float[] f = flashId == null ? null : at.get(flashId);
        if (f != null && now < flashUntil) {
            float t = (now - flashAt) / (float) FLASH_MS, pulse = 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 6);
            float a = Math.min(1f, Math.min(t * 6f, (1f - t) * 4f));
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(barH * 0.08f);
            glow.setColor(BoardColours.withAlpha(GREEN, Math.round(255 * a * (0.25f + 0.35f * pulse))));
            for (float x = cl - off; x < w; x += stripW) {
                r.set(x + f[0] - barH * 0.06f, h - barH * (1f + PROUD) + barH * 0.02f, x + f[1] + barH * 0.06f, h - barH * 0.02f);
                c.drawRoundRect(r, barH * 0.26f, barH * 0.26f, glow);
            }
        }
        c.restoreToCount(save);
        // its ends fading into the bar
        float fw = barH * 1.05f;
        c.drawRect(cl, top, cl + fw, h, fadeL);
        c.drawRect(w - fw, top, w, h, fadeR);
        // the label over its end of the bar
        if (label != null) c.drawBitmap(label, 0, top, image);
        // the crawl's rows again next frame (only them)
        if (getVisibility() == VISIBLE) postInvalidateOnAnimation(Math.round(cl), 0, w, h);
    }

    // ---- the strip and the label, drawn once (any thread) ----------------------------------------------------------------

    private Paint words(Typeface t, float size, int colour) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(t);
        p.setTextSize(size);
        p.setColor(colour);
        return p;
    }

    private Bitmap drawLabel(int u, int[] cols) {
        Paint small = words(inter, u * 0.26f, cols[5] == 1 ? BoardColours.withAlpha(cols[4], 200) : 0xFFFF9AA5),
                big = words(inter, u * 0.33f, cols[4]);
        small.setLetterSpacing(0.14f);
        big.setLetterSpacing(0.08f);
        String a = "LIVE", b = "OTHER GAMES";
        float tx = u * 0.8f;
        int w = Math.round(tx + Math.max(small.measureText(a), big.measureText(b)) + u * 0.45f);
        Bitmap bm = Bitmap.createBitmap(w, u, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new LinearGradient(0, 0, 0, u, BoardColours.mix(cols[3], 0xFFFFFFFF, 0.07f), BoardColours.mix(cols[3], 0xFF000000, 0.18f),
                Shader.TileMode.CLAMP));
        float rr = u * 0.24f;
        Path p = new Path();
        p.addRoundRect(new RectF(0, 0, w, u), new float[]{rr, rr, 0, 0, 0, 0, rr, rr}, Path.Direction.CW);
        c.drawPath(p, f);
        f.setShader(null);
        f.setColor(BoardColours.withAlpha(cols[4], 38));
        c.drawRect(w - Math.max(1, u * 0.03f), u * 0.14f, w, u * 0.86f, f);
        // the live dot
        f.setColor(0x4DE5243B);
        c.drawCircle(u * 0.45f, u / 2f, u * 0.2f, f);
        f.setColor(0xFFE5243B);
        c.drawCircle(u * 0.45f, u / 2f, u * 0.1f, f);
        c.drawText(a, tx, u * 0.42f, small);
        c.drawText(b, tx, u * 0.8f, big);
        return bm;
    }

    /** The strip: each item, its separators, the competitions' marks; its items' places by id into places. */
    private Bitmap drawStrip(List<Item> l, int u, String fid, String fs, String fm, int[] cols, Map<String, float[]> places) {
        int inkC = cols[1], dimC = cols[2];
        boolean lightLook = cols[5] == 1;
        Paint code = words(outfit, u * 0.43f, inkC), num = words(outfit, u * 0.43f, inkC),
                st = words(inter, u * 0.33f, lightLook ? MINUTE_LIGHT : MINUTE), chip = words(inter, u * 0.3f, dimC),
                who = words(inter, u * 0.36f, inkC), tag = words(inter, u * 0.33f, GREEN_INK);
        st.setLetterSpacing(0.04f);
        chip.setLetterSpacing(0.04f);
        tag.setLetterSpacing(0.12f);
        float gap = u * 0.52f, disc = u * 0.41f, pad = u * 0.17f;
        // the widths first
        List<float[]> ws = new ArrayList<>();
        float total = 0;
        String lastComp = null;
        for (Item it : l) {
            boolean mark = lastComp == null || !lastComp.equals(it.slug);
            lastComp = it.slug;
            float lead = mark ? u * 0.58f + gap * 0.5f : u * 0.1f;
            boolean flash = it.id.equals(fid);
            float w = itemWidth(it, u, flash, fs, fm, code, num, st, chip, who, tag);
            ws.add(new float[]{lead, w});
            total += lead + w + gap;
        }
        int width = Math.max(1, Math.min(8192, Math.round(total)));
        int height = Math.round(u * (1f + PROUD));
        Bitmap bm = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cy = height - u / 2f, x = 0;
        lastComp = null;
        for (int i = 0; i < l.size(); i++) {
            Item it = l.get(i);
            float[] lw = ws.get(i);
            if (x + lw[0] + lw[1] > width) break;
            boolean mark = lastComp == null || !lastComp.equals(it.slug);
            lastComp = it.slug;
            if (mark) compMark(c, f, x + u * 0.29f, cy, u * 0.52f, cup(it.slug), BoardColours.withAlpha(inkC, 215));
            else {
                f.setColor(BoardColours.withAlpha(inkC, 90));
                c.drawCircle(x - gap * 0.5f + u * 0.05f, cy, u * 0.045f, f);
            }
            x += lw[0];
            boolean flash = it.id.equals(fid);
            if (flash) {
                // the goal's block: taller than the bar, green edged, over a green-tinted ground
                RectF box = new RectF(x - pad * 0.5f, height - u * (1f + PROUD * 0.8f), x + lw[1] + pad * 0.5f, height - u * 0.06f);
                f.setColor(BoardColours.mix(GREEN, cols[0], 0.62f));
                c.drawRoundRect(box, u * 0.22f, u * 0.22f, f);
                f.setStyle(Paint.Style.STROKE);
                f.setStrokeWidth(Math.max(2f, u * 0.045f));
                f.setColor(GREEN);
                c.drawRoundRect(box, u * 0.22f, u * 0.22f, f);
                f.setStyle(Paint.Style.FILL);
                drawItem(c, f, it, x + pad * 0.5f, box.centerY(), u, true, fs, fm, code, num, st, chip, who, tag, cols);
                places.put(it.id, new float[]{box.left, box.right});
            } else {
                drawItem(c, f, it, x, cy, u, false, fs, fm, code, num, st, chip, who, tag, cols);
                places.put(it.id, new float[]{x, x + lw[1]});
            }
            x += lw[1] + gap;
        }
        return bm;
    }

    private float itemWidth(Item it, float u, boolean flash, String fs, String fm, Paint code, Paint num, Paint st, Paint chip, Paint who, Paint tag) {
        float w = code.measureText(it.home) + u * 0.17f + u * 0.41f + u * 0.17f + well(it, u, num) + u * 0.17f + u * 0.41f + u * 0.17f
                + code.measureText(it.away) + u * 0.24f + statusW(it, u, st, chip);
        if (flash) {
            w += tag.measureText("GOAL") + u * 0.6f + u * 0.2f;
            String s = scorerWords(fs, fm);
            if (!s.isEmpty()) w += u * 0.45f + who.measureText(s);
            w += u * 0.2f;
        }
        return w;
    }

    private static String scorerWords(String scorer, String minute) {
        if (scorer == null || scorer.trim().isEmpty()) return "";
        return scorer.trim() + (minute == null || minute.isEmpty() ? "" : " " + minute);
    }

    private static float well(Item it, float u, Paint num) {
        return num.measureText(it.score()) + u * 0.4f;
    }

    private static float statusW(Item it, float u, Paint st, Paint chip) {
        String s = it.status();
        if (s.isEmpty()) return 0;
        if (it.state == POST || it.halftime) return chip.measureText(s) + u * 0.34f;
        return st.measureText(s);
    }

    private void drawItem(Canvas c, Paint f, Item it, float x, float cy, float u, boolean flash, String fs, String fm, Paint code, Paint num,
                          Paint st, Paint chip, Paint who, Paint tag, int[] cols) {
        float base = cy + code.getTextSize() * 0.36f;
        if (flash) {
            float tw = tag.measureText("GOAL") + u * 0.6f;
            f.setColor(GREEN);
            c.drawRoundRect(new RectF(x, cy - u * 0.3f, x + tw, cy + u * 0.3f), u * 0.12f, u * 0.12f, f);
            c.drawText("GOAL", x + u * 0.3f, cy + tag.getTextSize() * 0.36f, tag);
            x += tw + u * 0.2f;
        }
        c.drawText(it.home, x, base, code);
        x += code.measureText(it.home) + u * 0.17f;
        disc(c, f, x + u * 0.205f, cy, u * 0.205f, it.homeColour, cols[1]);
        x += u * 0.41f + u * 0.17f;
        float ww = well(it, u, num);
        f.setColor(BoardColours.withAlpha(cols[1], flash ? 0x33 : 0x1F));
        c.drawRoundRect(new RectF(x, cy - u * 0.3f, x + ww, cy + u * 0.3f), u * 0.14f, u * 0.14f, f);
        if (flash) num.setColor(GREEN);
        c.drawText(it.score(), x + u * 0.2f, base, num);
        num.setColor(cols[1]);
        x += ww + u * 0.17f;
        disc(c, f, x + u * 0.205f, cy, u * 0.205f, it.awayColour, cols[1]);
        x += u * 0.41f + u * 0.17f;
        c.drawText(it.away, x, base, code);
        x += code.measureText(it.away) + u * 0.24f;
        String s = it.status();
        if (!s.isEmpty() && (it.state == POST || it.halftime)) {
            float w = chip.measureText(s) + u * 0.34f;
            f.setColor(BoardColours.withAlpha(cols[1], 0x2A));
            c.drawRoundRect(new RectF(x, cy - u * 0.24f, x + w, cy + u * 0.24f), u * 0.1f, u * 0.1f, f);
            c.drawText(s, x + u * 0.17f, cy + chip.getTextSize() * 0.36f, chip);
            x += w;
        } else if (!s.isEmpty()) {
            c.drawText(s, x, cy + st.getTextSize() * 0.36f, st);
            x += st.measureText(s);
        }
        if (flash) {
            String sc = scorerWords(fs, fm);
            if (!sc.isEmpty()) {
                x += u * 0.2f;
                f.setColor(cols[1]);
                c.drawCircle(x + u * 0.1f, cy, u * 0.1f, f);
                c.drawText(sc, x + u * 0.33f, cy + who.getTextSize() * 0.36f, who);
            }
        }
    }

    /** A club's disc: its colour, split by a band of the ink (no crest: nothing read for it). */
    private static void disc(Canvas c, Paint f, float cx, float cy, float rad, int colour, int ink) {
        int col = colour == 0 ? 0xFF7A7F8C : BoardColours.opaque(colour);
        f.setColor(BoardColours.withAlpha(ink, 230));
        c.drawCircle(cx, cy, rad, f);
        f.setColor(col);
        c.drawCircle(cx, cy, rad * 0.8f, f);
        f.setColor(BoardColours.mix(col, 0xFF000000, 0.35f));
        c.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, rad * 0.8f, Path.Direction.CW);
        c.clipPath(clip);
        c.drawRect(cx - rad, cy + rad * 0.05f, cx + rad, cy + rad, f);
        c.restore();
    }

    /** A competition's mark between its games and the last: a trophy for a cup, a star in a ring for a league (drawn). */
    private static void compMark(Canvas c, Paint f, float cx, float cy, float d, boolean cup, int colour) {
        f.setColor(colour);
        f.setStyle(Paint.Style.STROKE);
        f.setStrokeWidth(d * 0.08f);
        c.drawCircle(cx, cy, d / 2f - d * 0.04f, f);
        f.setStyle(Paint.Style.FILL);
        float s = d * 0.5f;
        Path p = new Path();
        if (cup) {
            p.moveTo(cx - s * 0.5f, cy - s * 0.55f);
            p.lineTo(cx + s * 0.5f, cy - s * 0.55f);
            p.lineTo(cx + s * 0.38f, cy - s * 0.05f);
            p.lineTo(cx, cy + s * 0.15f);
            p.lineTo(cx - s * 0.38f, cy - s * 0.05f);
            p.close();
            c.drawPath(p, f);
            c.drawRect(cx - s * 0.07f, cy + s * 0.1f, cx + s * 0.07f, cy + s * 0.42f, f);
            c.drawRect(cx - s * 0.32f, cy + s * 0.38f, cx + s * 0.32f, cy + s * 0.55f, f);
        } else {
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? s * 0.62f : s * 0.26f;
                float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
                if (i == 0) p.moveTo(px, py);
                else p.lineTo(px, py);
            }
            p.close();
            c.drawPath(p, f);
        }
    }
}
