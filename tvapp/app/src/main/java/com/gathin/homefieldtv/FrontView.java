package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.MatchdayTakeover;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.GameClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Home style Cover, drawn (FrontPage fills it, Front is its words): one featured thing's wide picture behind the page,
 * darkened towards the left and the foot by plain gradients, with its gold label, big title, facts, two lines of
 * description and buttons, and page dots for up to five; under it one glass strip of four tiles. While one of the
 * family's clubs plays, the Matchday panel in the picture's place (the competition, the crests, the score or the
 * kick-off time, the scorers, Watch on its channel) and a slim line of the other games' scores over the strip.
 *
 * <p>Everything is laid out and cut to fit when it is set, so a frame only draws: nothing is made while the remote
 * moves. The times that tick (a game's clock, the count to kick-off, the scores line's clocks) are small views of
 * their own over the page (Clock), so a second redraws their rectangles and nothing else; the one tick a second and the
 * big picture's change every HOLD_MS run only while Home shows.
 */
final class FrontView extends View {
    /** What the page tells its maker. */
    interface Host {
        /** OK on a button: of the featured thing f, or (f null) of the Matchday panel. */
        void button(Front.Feature f, int button);

        /** OK on a tile of the strip. */
        void tile(Front.Tile t);

        /** Up past the buttons: the remote up to the shell's bar. */
        void top();

        /** A game's poster as the app makes it (null: none yet, its crests on its clubs' colours instead). */
        Bitmap poster(Front.Feature f);

        /** Home came on show, or went out of sight (the games are read only while it shows). */
        void showing(boolean on);
    }

    static final int HERO = 0, STRIP = 1;
    /** Left untouched this long on the bar or the buttons, the big picture moves on to the next featured thing. */
    static final long HOLD_MS = 12_000L;

    static final int GROUND = 0xFF0A0807, MATCH_GROUND = 0xFF07080C, INK = 0xFF111114, WHITE = 0xFFFAFAFA,
            MUTED = 0xFFBEBAB6, FAINT = 0xFF928D8A, GOOD = 0xFF54D67A, LIVE_RED = 0xFFFF453A, LIVE_INK = 0xFFFF7870;
    /** The picture's box and the page's left margin (1920 x 1080 design px). */
    static final float PIC_L = 534f, PIC_B = 789f, X = 92f, TITLE_W = 900f, DESC_W = 560f;
    static final float BTN_T = 762f, BTN_H = 64f;
    static final float STRIP_L = 90f, STRIP_T = 884f, STRIP_R = 1830f, STRIP_B = 1028f, STRIP_RAD = 28f;
    /** The Matchday panel's middle, its buttons and the scores line. */
    static final float MCX = 960f, MCY = 384f, MBTN_T = 592f, MBTN_H = 66f, SC_T = 770f, SC_B = 844f;
    private static final float[] TITLE_SIZES = {128f, 112f, 96f, 84f, 72f};

    /** A picture's place: its address and size, and the picture once it is in (asked for only while it is not). */
    private static final class Pic {
        String url = "";
        int w, h, mode = Pics.CROP;
        Bitmap b;
        BitmapShader shader;
    }

    /** A featured thing made ready to draw: its words cut to fit, its buttons laid out. */
    private static final class Hero {
        Front.Feature f;
        String label = "", sub = "", lead = "", tail = "";
        final String[] title = {"", ""}, desc = {"", ""};
        float titleSize, factsEnd;
        int leadColour;
        String[] words = {};
        int[] buttons = {};
        float[] bx = {}, bw = {};
        final Pic picture = new Pic(), crestA = new Pic(), crestB = new Pic();
        Shader glowA, glowB;
        Bitmap poster;
        /** The count to kick-off, or a game's clock, ticks after its facts. */
        boolean ticks;
    }

    /** A tile made ready to draw. */
    private static final class Cell {
        Front.Tile t;
        String label = "", head = "", detail = "";
        final Pic picture = new Pic(), crestA = new Pic(), crestB = new Pic();
        final Pic[] posters = {new Pic(), new Pic(), new Pic()};
        Shader kits;
        final Glide lift = new Glide(Look07.LIFT_MS, 300f);
    }

    /** One game of the scores line made ready to draw. */
    private static final class Line {
        Front.Score s;
        final Pic crestA = new Pic(), crestB = new Pic();
        float x, nameAx, boxL, nameBx, crestAx, crestBx;
    }

    private Host host;
    private final List<Hero> heroes = new ArrayList<>();
    private Cell[] cells = {};
    private Line[] lines = {};
    private Front.Match match;
    private String[] matchWords = {};
    private int[] matchButtons = {};
    private float[] mbx = {}, mbw = {};
    private final Pic compLogo = new Pic(), homeCrest = new Pic(), awayCrest = new Pic();
    private Shader matchGlowA, matchGlowB;
    private String matchHome = "", matchAway = "", matchComp = "";
    private String[] homeScorers = {}, awayScorers = {};
    private String noteTitle = "", noteLine = "";

    private int at, area = HERO, button, tile;
    private boolean active, showing, seen;
    /** The featured thing before this one, drawn under it while the new picture is read and as it fades in. */
    private Hero prev;
    private boolean waiting;
    private final Glide fade = new Glide(Look07.FADE_MS, 300f);

    private final TextPaint labelPaint, titlePaint, subPaint, factPaint, leadPaint, descPaint, btnPaint, tileLabel, tileHead,
            tileDetail, compPaint, clubPaint, scorerPaint, scorePaint, kickPaint, periodPaint, pillPaint, addedPaint,
            lineLabel, lineName, lineScore, lineWords, notePaint, noteLinePaint;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            picPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), shade = new Paint(), glow = new Paint(),
            round = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private Shader leftShade, footShade, topShade;
    private final Matrix m = new Matrix();
    private final RectF r = new RectF();
    private final Runnable ready = this::invalidate;

    /** The ticking times: the panel's clock or count (or the featured game's), then the scores line's. */
    private final Clock main;
    private final Clock[] lineClocks = new Clock[Front.SCORES];
    private final char[] scratch = new char[8];
    private final Runnable second = new Runnable() {
        @Override public void run() {
            ticking = false;
            tick(now());
            tickLater();
        }
    };
    private boolean ticking, advancing;
    private String leadKey;
    private final Runnable advance = new Runnable() {
        @Override public void run() {
            advancing = false;
            if (!showing || match != null || heroes.size() < 2 || (active && area != HERO)) return;
            show((at + 1) % heroes.size());
            held();
        }
    };

    FrontView(Context c) {
        super(c);
        labelPaint = Type.label(16f, Look07.AMBER);
        labelPaint.setLetterSpacing(0.18f);
        titlePaint = Type.paint(128f, Type.BOLD, 0xFFFFFFFF);
        titlePaint.setLetterSpacing(-0.03f);
        titlePaint.setShadowLayer(Ui.f(18f), 0f, Ui.f(4f), 0x66000000);
        subPaint = Type.paint(32f, Type.SEMIBOLD, 0xE6FFFFFF);
        factPaint = Type.paint(22f, Type.MEDIUM, 0xE0FFFFFF);
        leadPaint = Type.paint(22f, Type.SEMIBOLD, GOOD);
        descPaint = Type.paint(21f, Type.REGULAR, MUTED);
        btnPaint = Type.paint(23f, Type.SEMIBOLD, 0xFFFFFFFF);
        tileLabel = Type.label(12.5f, 0x9EFFFFFF);
        tileLabel.setLetterSpacing(0.16f);
        tileHead = Type.paint(21f, Type.SEMIBOLD, 0xF7FFFFFF);
        tileDetail = Type.paint(15f, Type.MEDIUM, FAINT);
        compPaint = Type.paint(22f, Type.SEMIBOLD, 0xEBFFFFFF);
        clubPaint = Type.paint(42f, Type.BOLD, 0xFFFFFFFF);
        clubPaint.setTextAlign(Paint.Align.CENTER);
        scorerPaint = Type.paint(20f, Type.MEDIUM, 0xFFBEC2CE);
        scorerPaint.setTextAlign(Paint.Align.CENTER);
        scorePaint = Type.clock(178f, Type.EXTRABOLD, 0xFFFFFFFF);
        scorePaint.setTextAlign(Paint.Align.CENTER);
        kickPaint = Type.clock(150f, Type.EXTRABOLD, 0xFFFFFFFF);
        kickPaint.setTextAlign(Paint.Align.CENTER);
        periodPaint = Type.paint(22f, Type.MEDIUM, 0xFFBEC2CE);
        pillPaint = Type.label(16f, 0xFFFFFFFF);
        pillPaint.setLetterSpacing(0.05f);
        addedPaint = Type.clock(22f, Type.SEMIBOLD, Look07.AMBER);
        lineLabel = Type.label(13f, 0xB8FFFFFF);
        lineLabel.setLetterSpacing(0.15f);
        lineName = Type.paint(18f, Type.SEMIBOLD, 0xF0FFFFFF);
        lineScore = Type.clock(21f, Type.BOLD, 0xFFFFFFFF);
        lineScore.setTextAlign(Paint.Align.CENTER);
        lineWords = Type.paint(16f, Type.SEMIBOLD, 0xFF8C92A2);
        notePaint = Type.paint(56f, Type.BOLD, 0xFFFFFFFF);
        noteLinePaint = Type.paint(24f, Type.REGULAR, MUTED);
        stroke.setStyle(Paint.Style.STROKE);
        main = new Clock(c);
        for (int i = 0; i < lineClocks.length; i++) {
            lineClocks[i] = new Clock(c);
            lineClocks[i].style(16f, Type.SEMIBOLD, Look07.AMBER);
        }
    }

    /** The ticking times' views, to be put over this one (FrontPage). */
    void addClocks(FrameLayout over) {
        over.addView(main, new FrameLayout.LayoutParams(0, 0));
        for (Clock c : lineClocks) over.addView(c, new FrameLayout.LayoutParams(0, 0));
    }

    void setHost(Host h) {
        host = h;
    }

    // ---- what it shows --------------------------------------------------------------------------------------------------

    /** The featured things (five at most); the one on show kept when it is still among them. */
    void setFeatures(List<Front.Feature> list) {
        String was = at < heroes.size() ? heroes.get(at).f.key : null;
        Hero before = at < heroes.size() ? heroes.get(at) : null;
        heroes.clear();
        int keep = 0;
        for (Front.Feature f : list) {
            Hero h = before != null && before.f.key.equals(f.key) ? before : new Hero();
            prepare(h, f);
            if (f.key.equals(was)) keep = heroes.size();
            heroes.add(h);
        }
        // a game that newly leads is shown at once, unless the remote is on another's buttons
        String lead = list.isEmpty() ? null : list.get(0).key;
        if (lead != null && !lead.equals(leadKey) && list.get(0).kind == Front.GAME && !(active && area == HERO)) keep = 0;
        leadKey = lead;
        at = keep;
        if (button >= buttonCount()) button = 0;
        if (before != null && at < heroes.size() && heroes.get(at) != before) {
            // what was on show is gone from them: the first comes over its picture
            prev = before;
            waiting = true;
        }
        placeClocks();
        // (the picture's own change is not put off by the page being put together again)
        if (!advancing) held();
        invalidate();
    }

    /** A featured thing's words or buttons changed (My List's tick, a reminder set): made ready again. */
    void changed(Front.Feature f) {
        for (Hero h : heroes) if (h.f == f) prepare(h, f);
        placeClocks();
        invalidate();
    }

    /** The games' posters asked for again (one came, or a minute passed). */
    void postersChanged() {
        for (Hero h : heroes) if (h.f.kind == Front.GAME && host != null) h.poster = host.poster(h.f);
        invalidate();
    }

    List<Front.Feature> features() {
        List<Front.Feature> out = new ArrayList<>();
        for (Hero h : heroes) out.add(h.f);
        return out;
    }

    /** The featured thing on show (null: none). */
    Front.Feature current() {
        return at < heroes.size() ? heroes.get(at).f : null;
    }

    void setTiles(Front.Tile[] list) {
        Cell[] was = cells;
        cells = new Cell[list.length];
        float cw = (STRIP_R - STRIP_L) / Math.max(1, list.length);
        for (int i = 0; i < list.length; i++) {
            Cell c = i < was.length && was[i].t.kind == list[i].kind && was[i].t.key.equals(list[i].key) ? was[i] : new Cell();
            prepare(c, list[i], cw);
            cells[i] = c;
        }
        if (tile >= cells.length) tile = Math.max(0, cells.length - 1);
        if (cells.length == 0 && area == STRIP) area = HERO;
        lifts();
        invalidate();
    }

    Front.Tile[] tiles() {
        Front.Tile[] out = new Front.Tile[cells.length];
        for (int i = 0; i < out.length; i++) out[i] = cells[i].t;
        return out;
    }

    /** The Matchday panel in the picture's place (null: The Cover), and the scores line's games (none: hidden). */
    void setMatch(Front.Match mt, List<Front.Score> scores) {
        boolean was = match != null;
        match = mt;
        if (mt != null) prepare(mt);
        int n = mt == null || scores == null ? 0 : Math.min(scores.size(), Front.SCORES);
        Line[] had = lines;
        lines = new Line[n];
        for (int i = 0; i < n; i++) {
            Line l = i < had.length ? had[i] : new Line();
            l.s = scores.get(i);
            lines[i] = l;
        }
        layoutLines();
        if (was != (mt != null)) button = 0;
        if (button >= buttonCount()) button = 0;
        placeClocks();
        tick(now());
        tickLater();
        held();
        invalidate();
    }

    Front.Match match() {
        return match;
    }

    int scoreCount() {
        return lines.length;
    }

    /** Words in the page's middle while it has nothing to show ("" for none). */
    void note(String title, String line) {
        noteTitle = title == null ? "" : title;
        noteLine = line == null ? "" : line;
        invalidate();
    }

    // ---- made ready -----------------------------------------------------------------------------------------------------

    private static void want(Pic p, String url, float w, float h, int mode) {
        String u = url == null ? "" : url;
        int pw = Math.max(1, Ui.px(w)), ph = Math.max(1, Ui.px(h));
        if (u.equals(p.url) && pw == p.w && ph == p.h && mode == p.mode) return;
        p.url = u;
        p.w = pw;
        p.h = ph;
        p.mode = mode;
        p.b = null;
        p.shader = null;
    }

    /** The picture, asked for (off the main thread: Pics) only while it is not in; null until it is. */
    private Bitmap pic(Pic p) {
        if (p.b != null && !p.b.isRecycled()) return p.b;
        if (p.url.isEmpty()) return null;
        p.shader = null;
        p.b = Pics.get(p.url, p.w, p.h, p.mode, ready);
        return p.b;
    }

    private void prepare(Hero h, Front.Feature f) {
        h.f = f;
        h.label = f.label;
        float k = Ui.f(1f);
        // the title: two lines at most, at the largest size it fits in
        String[] parts = f.title.split("\n");
        for (float size : TITLE_SIZES) {
            titlePaint.setTextSize(Ui.f(size) * com.gathin.homefieldtv.prefs.Look.text);
            h.titleSize = size;
            if (wrap(parts, titlePaint, TITLE_W * k, h.title, false)) break;
        }
        // (at the smallest size it is cut to fit)
        if (!wrap(parts, titlePaint, TITLE_W * k, h.title, false)) wrap(parts, titlePaint, TITLE_W * k, h.title, true);
        h.sub = Ui.fit(f.sub, subPaint, TITLE_W * k);
        h.lead = f.kind == Front.GAME ? (f.live ? "LIVE" : "") : f.rating;
        h.leadColour = f.kind == Front.GAME ? LIVE_INK : f.ratingValue >= 70 ? GOOD : f.ratingValue >= 50 ? Look07.AMBER : LIVE_INK;
        StringBuilder b = new StringBuilder();
        for (String s : f.facts) {
            if (s == null || s.isEmpty()) continue;
            if (b.length() > 0) b.append("   ·   ");
            b.append(s);
        }
        h.tail = Ui.fit(b.toString(), factPaint, TITLE_W * k);
        h.factsEnd = X * k + (h.lead.isEmpty() ? 0f : leadPaint.measureText(h.lead) + 18f * k) + factPaint.measureText(h.tail);
        h.ticks = f.kind == Front.GAME;
        wrap(new String[]{f.desc}, descPaint, DESC_W * k, h.desc, true);
        h.buttons = f.buttons();
        h.words = new String[h.buttons.length];
        h.bx = new float[h.buttons.length];
        h.bw = new float[h.buttons.length];
        float x = X;
        for (int i = 0; i < h.buttons.length; i++) {
            h.words[i] = f.words(h.buttons[i]);
            float tw = btnPaint.measureText(h.words[i]) / k;
            h.bx[i] = x;
            h.bw[i] = i == 0 ? 64f + tw + 46f : tw + (icon(f, h.buttons[i]) >= 0 ? 88f : 64f);
            x += h.bw[i] + (i == 0 ? 26f : 16f);
        }
        if (f.kind == Front.GAME) {
            want(h.picture, "", 1f, 1f, Pics.CROP);
            want(h.crestA, f.crestA, 230f, 230f, Pics.FIT);
            want(h.crestB, f.crestB, 230f, 230f, Pics.FIT);
            h.glowA = glow(f.kitA, 0x66);
            h.glowB = glow(f.kitB, 0x70);
            h.poster = host == null ? null : host.poster(f);
        } else if (f.upright) {
            want(h.picture, f.picture, 440f, 660f, Pics.CROP);
        } else {
            want(h.picture, f.picture, 1920f - PIC_L, PIC_B, Pics.CROP);
        }
    }

    /** A club's colour as a soft round light (a unit circle, placed by a matrix as it is drawn). */
    private static Shader glow(int kit, int alpha) {
        int c = (kit & 0x00FFFFFF) | (alpha << 24);
        if ((kit & 0x00FFFFFF) == 0) c = (alpha / 2 << 24) | 0x505868;
        return new RadialGradient(0f, 0f, 1f, new int[]{c, c & 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    }

    /**
     * Words into two lines at most within width (parts: a title's own lines when it has two); the last cut to fit when
     * cut is set. False when they do not fit uncut.
     */
    private static boolean wrap(String[] parts, TextPaint p, float width, String[] out, boolean cut) {
        out[0] = out[1] = "";
        if (parts.length >= 2) {
            boolean fits = p.measureText(parts[0]) <= width && p.measureText(parts[1]) <= width;
            if (!fits && !cut) return false;
            out[0] = Ui.fit(parts[0], p, width);
            out[1] = Ui.fit(parts[1], p, width);
            return fits;
        }
        String s = parts.length == 0 ? "" : parts[0].trim();
        if (p.measureText(s) <= width) {
            out[0] = s;
            return true;
        }
        int best = -1;
        for (int i = s.indexOf(' '); i >= 0; i = s.indexOf(' ', i + 1)) {
            if (p.measureText(s, 0, i) > width) break;
            best = i;
        }
        if (best < 0) {
            if (!cut) return false;
            out[0] = Ui.fit(s, p, width);
            return false;
        }
        String rest = s.substring(best + 1);
        boolean fits = p.measureText(rest) <= width;
        if (!fits && !cut) return false;
        out[0] = s.substring(0, best);
        out[1] = Ui.fit(rest, p, width);
        return fits;
    }

    private static int icon(Front.Feature f, int button) {
        switch (button) {
            case Front.PLAY:
            case Front.WATCH: return Icons07.PLAY;
            case Front.LIST: return f != null && f.listed ? Icons07.CHECK : Icons07.PLUS;
            case Front.DETAILS: return Icons07.INFO;
            case Front.GUIDE: return Icons07.GRID;
            case Front.REMIND: return f != null && f.reminded ? Icons07.CHECK : Icons07.BELL;
            default: return -1;
        }
    }

    private void prepare(Cell c, Front.Tile t, float cw) {
        c.t = t;
        float k = Ui.f(1f), room = (cw - 160f - 22f) * k;
        c.label = Ui.fit(t.label, tileLabel, room - (t.dot ? 18f * k : 0f));
        // My List's "and 5 more" is kept whole: its first title gives way instead
        int more = t.kind == Front.T_LIST ? t.head.lastIndexOf(" and ") : -1;
        if (more > 0 && tileHead.measureText(t.head) > room) {
            String tail = t.head.substring(more);
            c.head = Ui.fit(t.head.substring(0, more), tileHead, room - tileHead.measureText(tail)) + tail;
        } else {
            c.head = Ui.fit(t.head, tileHead, room);
        }
        c.detail = Ui.fit(t.detail, tileDetail, room);
        want(c.picture, t.picture, 118f, 66f, Pics.CROP);
        want(c.crestA, t.crestA, 42f, 42f, Pics.FIT);
        want(c.crestB, t.crestB, 42f, 42f, Pics.FIT);
        for (int i = 0; i < c.posters.length; i++) want(c.posters[i], i < t.posters.length ? t.posters[i] : "", 54f, 81f, Pics.CROP);
        c.kits = t.crestA.isEmpty() && t.crestB.isEmpty() ? null : new LinearGradient(0f, 0f, 1f, 0f,
                new int[]{(t.kitA & 0x00FFFFFF) | 0x73000000, 0x00000000, (t.kitB & 0x00FFFFFF) | 0x73000000}, null, Shader.TileMode.CLAMP);
    }

    private void prepare(Front.Match mt) {
        float k = Ui.f(1f);
        matchComp = Ui.fit(mt.comp, compPaint, 700f * k);
        matchHome = Ui.fit(mt.home, clubPaint, 440f * k);
        matchAway = Ui.fit(mt.away, clubPaint, 440f * k);
        homeScorers = fit(mt.homeScorers, scorerPaint, 380f * k);
        awayScorers = fit(mt.awayScorers, scorerPaint, 380f * k);
        want(compLogo, mt.compLogo, 44f, 44f, Pics.FIT);
        want(homeCrest, mt.homeLogo, 206f, 206f, Pics.FIT);
        want(awayCrest, mt.awayLogo, 206f, 206f, Pics.FIT);
        matchGlowA = glow(mt.homeKit, 0x66);
        matchGlowB = glow(mt.awayKit, 0x70);
        boolean watch = !mt.channel.isEmpty();
        matchButtons = watch ? new int[]{Front.WATCH, Front.MATCH_PAGE} : new int[]{Front.MATCH_PAGE};
        matchWords = watch ? new String[]{Ui.fit("Watch on " + mt.channel, btnPaint, 520f * k), "Match page"} : new String[]{"Match page"};
        mbx = new float[matchButtons.length];
        mbw = new float[matchButtons.length];
        float total = 0f;
        for (int i = 0; i < mbw.length; i++) {
            float tw = btnPaint.measureText(matchWords[i]) / k;
            mbw[i] = matchButtons[i] == Front.WATCH ? 62f + tw + 40f : tw + 64f;
            total += mbw[i] + (i > 0 ? 20f : 0f);
        }
        float x = MCX - total / 2f;
        for (int i = 0; i < mbw.length; i++) {
            mbx[i] = x;
            x += mbw[i] + 20f;
        }
    }

    private static String[] fit(String[] list, TextPaint p, float width) {
        String[] out = new String[list == null ? 0 : list.length];
        for (int i = 0; i < out.length; i++) out[i] = Ui.fit(list[i], p, width);
        return out;
    }

    /** The scores line's games laid out along it (design px). */
    private void layoutLines() {
        float k = Ui.f(1f), x0 = STRIP_L + 50f + lineLabel.measureText("SCORES") / k + 30f, cw = (STRIP_R - 16f - x0) / Front.SCORES;
        for (int i = 0; i < lines.length; i++) {
            Line l = lines[i];
            Front.Score s = l.s;
            l.x = x0 + i * cw;
            want(l.crestA, s.homeLogo, 28f, 28f, Pics.FIT);
            want(l.crestB, s.awayLogo, 28f, 28f, Pics.FIT);
            float na = lineName.measureText(s.home) / k, nb = lineName.measureText(s.away) / k;
            float span = 28f + 8f + na + 10f + 58f + 10f + nb + 8f + 28f, left = l.x + 86f + Math.max(0f, (cw - 86f - 12f - span) / 2f);
            l.crestAx = left;
            l.nameAx = left + 36f;
            l.boxL = l.nameAx + na + 10f;
            l.nameBx = l.boxL + 68f;
            l.crestBx = l.nameBx + nb + 8f;
        }
    }

    // ---- the ticking times ----------------------------------------------------------------------------------------------

    /** A time that ticks: a small view over the page, so a second redraws its own rectangle and nothing else. */
    static final class Clock extends View {
        final char[] buf = new char[8];
        int n;
        private final TextPaint p = Type.clock(30f, Type.SEMIBOLD, 0xFFFFFFFF);
        private int l = -1, t = -1, w = -1, h = -1;

        Clock(Context c) {
            super(c);
            setVisibility(INVISIBLE);
        }

        void style(float size, int weight, int colour) {
            p.setTypeface(Type.face(weight, size));
            p.setTextSize(Ui.f(size) * com.gathin.homefieldtv.prefs.Look.text);
            p.setColor(colour);
        }

        /** Its widest figures' width ("000:00"), px. */
        float width() {
            return p.measureText("000:00");
        }

        /** Put with its left edge at x and its middle on cy (px); laid out again only when it moves. */
        void place(float x, float cy) {
            int nw = (int) Math.ceil(width()) + 2, nh = (int) Math.ceil(p.getTextSize() * 1.5f);
            int nl = Math.round(x), nt = Math.round(cy - nh / 2f);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            if (lp == null) return;
            if (nl != l || nt != t || nw != w || nh != h) {
                l = nl;
                t = nt;
                w = nw;
                h = nh;
                lp.leftMargin = l;
                lp.topMargin = t;
                lp.width = w;
                lp.height = h;
                setLayoutParams(lp);
            }
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
        }

        void hide() {
            if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
            n = 0;
        }

        /** The figures as text (tests and previews). */
        String text() {
            return getVisibility() == VISIBLE ? new String(buf, 0, n) : "";
        }

        /** New figures (count of them in from): drawn again only when they changed. */
        void show(char[] from, int count) {
            boolean same = count == n;
            for (int i = 0; same && i < count; i++) same = buf[i] == from[i];
            if (same) return;
            System.arraycopy(from, 0, buf, 0, count);
            n = count;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (n > 0) c.drawText(buf, 0, n, 0f, Type.centred(p, getHeight() / 2f), p);
        }
    }

    Clock mainClock() {
        return main;
    }

    Clock lineClock(int i) {
        return lineClocks[i];
    }

    /** Where the ticking times sit now (set again whenever what the page shows changes). */
    private void placeClocks() {
        float k = Ui.f(1f);
        if (match != null) {
            if (match.state == MatchdayTakeover.LIVE && match.running && match.fixed.isEmpty()) {
                main.style(30f, Type.SEMIBOLD, 0xFFFFFFFF);
                float pw = pillPaint.measureText("LIVE") + 30f * k, cw = main.p.measureText("00:00");
                main.place(MCX * k - (pw + 14f * k + cw) / 2f + pw + 14f * k, (MCY - 104f) * k);
            } else if (match.state == MatchdayTakeover.BEFORE) {
                main.style(30f, Type.SEMIBOLD, 0xFFFFFFFF);
                float lw = periodPaint.measureText("Kicks off in"), cw = main.p.measureText("00:00");
                main.place(MCX * k - (lw + 12f * k + cw) / 2f + lw + 12f * k, (MCY + 114f) * k);
            } else {
                main.hide();
            }
        } else {
            Hero h = at < heroes.size() ? heroes.get(at) : null;
            if (h != null && h.ticks) {
                main.style(22f, Type.SEMIBOLD, 0xFFFFFFFF);
                main.place(h.factsEnd + 12f * k, 632f * k);
            } else {
                main.hide();
            }
        }
        for (int i = 0; i < lineClocks.length; i++) {
            if (i < lines.length && lines[i].s.running && lines[i].s.fixed.isEmpty()) lineClocks[i].place((lines[i].x + 18f) * k, (SC_T + SC_B) / 2f * k);
            else lineClocks[i].hide();
        }
    }

    /** Whether any time on the page ticks now. */
    private boolean anyTicks(long now) {
        if (match != null) {
            if (match.state == MatchdayTakeover.BEFORE && match.kickOff > now) return true;
            if (match.state == MatchdayTakeover.LIVE && match.running && match.fixed.isEmpty()) return true;
        } else {
            Front.Feature f = current();
            if (f != null && f.kind == Front.GAME) {
                if (f.live) return f.what instanceof com.gathin.broadcast.ComingUp.Panel && gameOf(f) != null;
                if (f.kickOff > now && f.kickOff - now <= Front.HOUR_MS) return true;
            }
        }
        for (Line l : lines) if (l.s.running && l.s.fixed.isEmpty()) return true;
        return false;
    }

    private static Game gameOf(Front.Feature f) {
        Object tag = f.what instanceof com.gathin.broadcast.ComingUp.Panel ? ((com.gathin.broadcast.ComingUp.Panel) f.what).tag : null;
        return tag instanceof com.gathin.homefieldtv.sports.SportsData.Item ? ((com.gathin.homefieldtv.sports.SportsData.Item) tag).game : null;
    }

    /** The second's tick: each ticking time's figures at now, redrawn where they changed. Nothing made. */
    void tick(long now) {
        int n = 0;
        if (match != null) {
            if (match.state == MatchdayTakeover.BEFORE) {
                n = Front.countdown(scratch, match.kickOff, now);
            } else if (match.state == MatchdayTakeover.LIVE && match.running && match.fixed.isEmpty()) {
                long s = GameClock.seconds(match.game, now);
                n = s < 0 ? 0 : Front.clock(scratch, s);
            }
        } else {
            Front.Feature f = current();
            if (f != null && f.kind == Front.GAME) {
                if (f.live) {
                    long s = GameClock.seconds(gameOf(f), now);
                    n = s < 0 ? 0 : Front.clock(scratch, s);
                } else {
                    n = Front.countdown(scratch, f.kickOff, now);
                }
            }
        }
        main.show(scratch, n);
        for (int i = 0; i < lines.length; i++) {
            Front.Score sc = lines[i].s;
            if (!sc.running || !sc.fixed.isEmpty()) continue;
            long s = GameClock.seconds(sc.game, now);
            lineClocks[i].show(scratch, s < 0 ? 0 : Front.clock(scratch, s));
        }
    }

    private long previewNow, previewAt;

    /** Previews and tests: the time the page takes it to be from here on (0: the clock's own again). */
    void previewNow(long t) {
        previewNow = t;
        previewAt = android.os.SystemClock.uptimeMillis();
    }

    private long now() {
        return previewNow > 0 ? previewNow + android.os.SystemClock.uptimeMillis() - previewAt : System.currentTimeMillis();
    }

    /** The next second's tick, only while Home shows and a time ticks. */
    private void tickLater() {
        if (ticking || !showing) return;
        long now = now();
        if (!anyTicks(now)) return;
        ticking = true;
        postDelayed(second, 1000L - now % 1000L + 15L);
    }

    /** Home on show or out of sight: the tick and the picture's change run only while it shows. */
    void setShowing(boolean on) {
        seen = on;
        showingNow();
    }

    private void showingNow() {
        // (the activity tells its top page when it is paused or covered: seen; isShown is the page's own place on it)
        boolean on = seen && isShown();
        if (on == showing) return;
        showing = on;
        removeCallbacks(second);
        removeCallbacks(advance);
        ticking = false;
        advancing = false;
        if (on) {
            tick(now());
            tickLater();
            held();
        }
        if (host != null) host.showing(on);
    }

    boolean showing() {
        return showing;
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        showingNow();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        showingNow();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        showingNow();
    }

    boolean ticking() {
        return ticking;
    }

    /** The remote touched, or what is shown changed: the picture's own change put off by HOLD_MS. */
    private void held() {
        removeCallbacks(advance);
        advancing = showing && match == null && heroes.size() > 1 && (!active || area == HERO);
        if (advancing) postDelayed(advance, HOLD_MS);
    }

    // ---- the remote -----------------------------------------------------------------------------------------------------

    void setActive(boolean on) {
        active = on;
        lifts();
        held();
        invalidate();
    }

    boolean isActive() {
        return active;
    }

    int area() {
        return area;
    }

    int button() {
        return button;
    }

    int tileAt() {
        return tile;
    }

    int at() {
        return at;
    }

    private int buttonCount() {
        if (match != null) return matchButtons.length;
        return at < heroes.size() ? heroes.get(at).buttons.length : 0;
    }

    /** The remote into the page from the bar: the first button (the strip when there are none). */
    void fromBar() {
        area = buttonCount() > 0 || cells.length == 0 ? HERO : STRIP;
        button = 0;
        lifts();
        held();
        invalidate();
    }

    boolean key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int d = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (area == STRIP) {
                    int n = tile + d;
                    if (n >= 0 && n < cells.length) tile = n;
                } else {
                    int n = button + d;
                    if (n >= 0 && n < buttonCount()) {
                        button = n;
                    } else if (match == null && at + d >= 0 && at + d < heroes.size()) {
                        // past the last button the next featured thing, before the first the one before
                        show(at + d);
                    }
                }
                lifts();
                held();
                invalidate();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP:
                if (area == STRIP && buttonCount() > 0) {
                    area = HERO;
                } else if (host != null) {
                    host.top();
                }
                lifts();
                held();
                invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (area == HERO && cells.length > 0) area = STRIP;
                lifts();
                held();
                invalidate();
                return true;
            default:
                return false;
        }
    }

    /** OK: the button or the tile the remote is on. */
    void ok() {
        if (host == null) return;
        held();
        if (area == STRIP) {
            if (tile < cells.length) host.tile(cells[tile].t);
        } else if (match != null) {
            if (button < matchButtons.length) host.button(null, matchButtons[button]);
        } else if (at < heroes.size() && button < heroes.get(at).buttons.length) {
            host.button(heroes.get(at).f, heroes.get(at).buttons[button]);
        }
    }

    /** Another featured thing on show: its words at once, its picture over the last one's once it is read. */
    void show(int to) {
        if (to < 0 || to >= heroes.size() || to == at) return;
        prev = heroes.get(at);
        waiting = true;
        at = to;
        button = 0;
        placeClocks();
        tick(now());
        tickLater();
        invalidate();
    }

    private void lifts() {
        for (int i = 0; i < cells.length; i++) {
            float to = active && area == STRIP && i == tile ? 1f : 0f;
            if (Motion.light()) cells[i].lift.jump(to);
            else cells[i].lift.to(to);
        }
    }

    /** Previews and tests: the remote put on a button or a tile. */
    void previewFocus(int where, int i) {
        active = true;
        area = where;
        if (where == STRIP) tile = Math.max(0, Math.min(cells.length - 1, i));
        else button = Math.max(0, Math.min(buttonCount() - 1, i));
        for (int j = 0; j < cells.length; j++) cells[j].lift.jump(area == STRIP && j == tile ? 1f : 0f);
        invalidate();
    }

    /** Everything it holds of pictures let go (Home out of sight). */
    void forget() {
        prev = null;
        waiting = false;
        fade.jump(1f);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    private void shades(float k) {
        if (leftShade != null) return;
        leftShade = new LinearGradient(PIC_L * k, 0f, (PIC_L + 500f) * k, 0f, new int[]{GROUND, 0xD90A0807, 0x000A0807},
                new float[]{0.04f, 0.4f, 1f}, Shader.TileMode.CLAMP);
        footShade = new LinearGradient(0f, 470f * k, 0f, PIC_B * k, new int[]{0x000A0807, 0xB30A0807, GROUND},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        topShade = new LinearGradient(0f, 0f, 0f, 210f * k, 0x9E000000, 0x00000000, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        float k = Ui.f(1f);
        shades(k);
        boolean moving;
        if (match != null) {
            c.drawColor(MATCH_GROUND);
            drawMatch(c, k);
            drawLines(c, k);
            moving = false;
        } else {
            c.drawColor(GROUND);
            moving = drawHero(c, k);
        }
        moving |= drawStrip(c, k);
        if (moving) postInvalidateOnAnimation();
    }

    private boolean drawHero(Canvas c, float k) {
        Hero h = at < heroes.size() ? heroes.get(at) : null;
        if (h == null) {
            prev = null;
            if (!noteTitle.isEmpty()) c.drawText(noteTitle, X * k, 470f * k, notePaint);
            if (!noteLine.isEmpty()) c.drawText(noteLine, X * k, 530f * k, noteLinePaint);
            return false;
        }
        boolean moving = false;
        boolean in = h.f.kind == Front.GAME || h.picture.url.isEmpty() || pic(h.picture) != null;
        if (prev != null && !in) {
            // the new picture still being read: the last one stays
            picture(c, k, prev, 255);
        } else if (prev != null) {
            if (waiting) {
                waiting = false;
                fade.jump(0f);
                if (Motion.light()) fade.jump(1f);
                else fade.to(1f);
            }
            moving = fade.step();
            float a = fade.value();
            if (a < 0.995f) {
                picture(c, k, prev, 255);
                picture(c, k, h, Math.round(255f * a));
            } else {
                prev = null;
                picture(c, k, h, 255);
            }
        } else {
            waiting = false;
            picture(c, k, h, 255);
        }
        // darker towards the left and the foot, so the words read; a little at the top for the bar
        if (h.f.kind != Front.GAME && !h.f.upright) {
            shade.setShader(leftShade);
            c.drawRect(PIC_L * k, 0f, (PIC_L + 500f) * k, PIC_B * k, shade);
        }
        shade.setShader(footShade);
        c.drawRect(0f, 470f * k, getWidth(), PIC_B * k + 1f, shade);
        shade.setShader(topShade);
        c.drawRect(0f, 0f, getWidth(), 210f * k, shade);

        // the words, from the foot up: the title's last line always in its place
        float x = X * k, step = h.titleSize * 0.875f, last = 536f;
        boolean two = !h.title[1].isEmpty();
        float first = two ? last - step : last, labelY = first - h.titleSize * 0.97f;
        fill.setColor(Look07.AMBER);
        c.drawRect(x, (labelY - 38f) * k, x + 46f * k, (labelY - 34f) * k, fill);
        c.drawText(h.label, x, labelY * k, labelPaint);
        titlePaint.setTextSize(Ui.f(h.titleSize) * com.gathin.homefieldtv.prefs.Look.text);
        c.drawText(h.title[0], x - 6f * k, first * k, titlePaint);
        if (two) c.drawText(h.title[1], x - 6f * k, last * k, titlePaint);
        if (!h.sub.isEmpty()) c.drawText(h.sub, x, 590f * k, subPaint);
        float fx = x;
        if (!h.lead.isEmpty()) {
            leadPaint.setColor(h.leadColour);
            c.drawText(h.lead, fx, 640f * k, leadPaint);
            fx += leadPaint.measureText(h.lead) + 18f * k;
        }
        if (!h.tail.isEmpty()) c.drawText(h.tail, fx, 640f * k, factPaint);
        if (!h.desc[0].isEmpty()) c.drawText(h.desc[0], x, 690f * k, descPaint);
        if (!h.desc[1].isEmpty()) c.drawText(h.desc[1], x, 721f * k, descPaint);

        for (int i = 0; i < h.buttons.length; i++) {
            boolean on = active && area == HERO && button == i;
            button(c, k, h.bx[i], BTN_T, h.bw[i], BTN_H, h.words[i], icon(h.f, h.buttons[i]), on,
                    on || (i == 0 && !(active && area == HERO)), i == 0);
        }
        // the page dots: the one on show long and white
        int n = heroes.size();
        if (n > 1) {
            float dx = 1830f;
            for (int i = n - 1; i >= 0; i--) {
                float w = i == at ? 44f : 22f;
                fill.setColor(i == at ? 0xFFFFFFFF : 0x4DFFFFFF);
                r.set((dx - w) * k, 792f * k, dx * k, 796f * k);
                c.drawRoundRect(r, 2f * k, 2f * k, fill);
                dx -= w + 8f;
            }
        }
        return moving;
    }

    /** A featured thing's picture at an opacity: its wide picture in the box, or a game's poster on its clubs' colours. */
    private void picture(Canvas c, float k, Hero h, int alpha) {
        if (alpha <= 0) return;
        if (h.f.kind == Front.GAME) {
            glow(c, k, h.glowA, 1180f, 360f, 620f, 470f, alpha);
            glow(c, k, h.glowB, 1700f, 380f, 620f, 470f, alpha);
            Bitmap p = h.poster != null && !h.poster.isRecycled() ? h.poster : null;
            picPaint.setAlpha(alpha);
            if (p != null) {
                float ph = 620f, pw = ph * p.getWidth() / Math.max(1, p.getHeight());
                r.set((1540f - pw / 2f) * k, 110f * k, (1540f + pw / 2f) * k, (110f + ph) * k);
                c.drawBitmap(p, null, r, picPaint);
            } else {
                crest(c, k, h.crestA, 1390f, 400f, 230f);
                crest(c, k, h.crestB, 1690f, 400f, 230f);
            }
            return;
        }
        Bitmap b = pic(h.picture);
        if (b == null) return;
        picPaint.setAlpha(alpha);
        if (h.f.upright) r.set(1310f * k, 110f * k, 1750f * k, 770f * k);
        else r.set(PIC_L * k, 0f, getWidth(), PIC_B * k);
        c.drawBitmap(b, null, r, picPaint);
    }

    private void glow(Canvas c, float k, Shader s, float cx, float cy, float rx, float ry, int alpha) {
        if (s == null) return;
        m.setScale(rx * k, ry * k);
        m.postTranslate(cx * k, cy * k);
        s.setLocalMatrix(m);
        glow.setShader(s);
        glow.setAlpha(alpha);
        c.drawRect((cx - rx) * k, Math.max(0f, (cy - ry) * k), Math.min(getWidth(), (cx + rx) * k), (cy + ry) * k, glow);
    }

    /** A crest whole in a box size across centred on (cx, cy), design px (picPaint's opacity as set). */
    private void crest(Canvas c, float k, Pic p, float cx, float cy, float size) {
        Bitmap b = pic(p);
        if (b == null) return;
        float s = Math.min(size / b.getWidth(), size / b.getHeight()) * k, w = b.getWidth() * s / 2f, h = b.getHeight() * s / 2f;
        r.set(cx * k - w, cy * k - h, cx * k + w, cy * k + h);
        c.drawBitmap(b, null, r, picPaint);
    }

    /** A button: white with dark words when the remote is on it (ringed) or it leads at rest, else glass. */
    private void button(Canvas c, float k, float x, float y, float w, float h, String words, int icon, boolean on, boolean white,
            boolean lead) {
        r.set(x * k, y * k, (x + w) * k, (y + h) * k);
        float rad = h * k / 2f;
        if (white) {
            fill.setColor(WHITE);
            c.drawRoundRect(r, rad, rad, fill);
        } else {
            fill.setColor(0x1AFFFFFF);
            c.drawRoundRect(r, rad, rad, fill);
            stroke.setColor(0x66FFFFFF);
            stroke.setStrokeWidth(Math.max(1f, 1.5f * k));
            c.drawRoundRect(r, rad, rad, stroke);
        }
        int ink = white ? INK : 0xFFFFFFFF;
        float cy = (y + h / 2f) * k, tx;
        if (lead) {
            if (icon >= 0) Icons07.draw(c, icon, (x + 38f) * k, cy, 24f * k, ink);
            tx = (x + (icon >= 0 ? 64f : 55f)) * k;
        } else {
            if (icon >= 0) Icons07.draw(c, icon, (x + 37f) * k, cy, 22f * k, ink);
            tx = (x + (icon >= 0 ? 58f : 32f)) * k;
        }
        btnPaint.setColor(ink);
        c.drawText(words, tx, Type.centred(btnPaint, cy), btnPaint);
        if (on) {
            float o = 7f * k;
            r.inset(-o, -o);
            stroke.setColor(0xFFFFFFFF);
            stroke.setStrokeWidth(3f * k);
            c.drawRoundRect(r, rad + o, rad + o, stroke);
        }
    }

    /** A picture drawn with rounded corners in a box (design px), through a shader kept with it. */
    private void rounded(Canvas c, float k, Pic p, float l, float t, float w, float h, float rad) {
        Bitmap b = pic(p);
        if (b == null) return;
        if (p.shader == null) p.shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        float s = Math.max(w * k / b.getWidth(), h * k / b.getHeight());
        m.setScale(s, s);
        m.postTranslate(l * k + (w * k - b.getWidth() * s) / 2f, t * k + (h * k - b.getHeight() * s) / 2f);
        p.shader.setLocalMatrix(m);
        round.setShader(p.shader);
        r.set(l * k, t * k, (l + w) * k, (t + h) * k);
        c.drawRoundRect(r, rad * k, rad * k, round);
    }

    private boolean drawStrip(Canvas c, float k) {
        int n = cells.length;
        if (n == 0) return false;
        boolean moving = false;
        r.set(STRIP_L * k, STRIP_T * k, STRIP_R * k, STRIP_B * k);
        fill.setColor(0x11FFFFFF);
        c.drawRoundRect(r, STRIP_RAD * k, STRIP_RAD * k, fill);
        stroke.setColor(0x29FFFFFF);
        stroke.setStrokeWidth(Math.max(1f, k));
        c.drawRoundRect(r, STRIP_RAD * k, STRIP_RAD * k, stroke);
        float cw = (STRIP_R - STRIP_L) / n, mid = (STRIP_T + STRIP_B) / 2f;
        for (int i = 0; i < n; i++) {
            Cell cell = cells[i];
            moving |= cell.lift.step();
            float lift = Math.max(0f, cell.lift.value()), x0 = STRIP_L + i * cw;
            if (i > 0 && lift < 0.05f && cells[i - 1].lift.value() < 0.05f) {
                fill.setColor(0x21FFFFFF);
                c.drawRect(x0 * k, (STRIP_T + 26f) * k, x0 * k + Math.max(1f, k), (STRIP_B - 26f) * k, fill);
            }
            c.save();
            c.translate(0f, -8f * k * lift);
            if (lift > 0.01f) {
                // the tile the remote is on: lifted, lit and outlined in white
                r.set((x0 + 6f) * k, (STRIP_T + 6f) * k, (x0 + cw - 6f) * k, (STRIP_B - 6f) * k);
                fill.setColor((Math.round(0x38 * Math.min(1f, lift)) << 24) | 0xFFFFFF);
                c.drawRoundRect(r, 22f * k, 22f * k, fill);
                stroke.setColor((Math.round(255f * Math.min(1f, lift)) << 24) | 0xFFFFFF);
                stroke.setStrokeWidth(3f * k);
                c.drawRoundRect(r, 22f * k, 22f * k, stroke);
            }
            float tl = x0 + 24f, tt = mid - 33f;
            Front.Tile t = cell.t;
            if (t.posters.length > 0) {
                for (int j = Math.min(t.posters.length, cell.posters.length) - 1; j >= 0; j--) {
                    rounded(c, k, cell.posters[j], tl + j * 32f, mid - 40.5f, 54f, 81f, 8f);
                }
            } else if (cell.kits != null) {
                r.set(tl * k, tt * k, (tl + 118f) * k, (tt + 66f) * k);
                fill.setColor(0xFF12131A);
                c.drawRoundRect(r, 12f * k, 12f * k, fill);
                m.setScale(118f * k, 1f);
                m.postTranslate(tl * k, 0f);
                cell.kits.setLocalMatrix(m);
                glow.setShader(cell.kits);
                glow.setAlpha(255);
                c.drawRoundRect(r, 12f * k, 12f * k, glow);
                picPaint.setAlpha(255);
                crest(c, k, cell.crestA, tl + 33f, mid, 42f);
                crest(c, k, cell.crestB, tl + 85f, mid, 42f);
                stroke.setColor(0x29FFFFFF);
                stroke.setStrokeWidth(Math.max(1f, k));
                c.drawRoundRect(r, 12f * k, 12f * k, stroke);
            } else {
                r.set(tl * k, tt * k, (tl + 118f) * k, (tt + 66f) * k);
                fill.setColor(0xFF1A1B22);
                c.drawRoundRect(r, 12f * k, 12f * k, fill);
                rounded(c, k, cell.picture, tl, tt, 118f, 66f, 12f);
                r.set(tl * k, tt * k, (tl + 118f) * k, (tt + 66f) * k);
                stroke.setColor(0x29FFFFFF);
                stroke.setStrokeWidth(Math.max(1f, k));
                c.drawRoundRect(r, 12f * k, 12f * k, stroke);
                if (t.progress >= 0f) {
                    float pl = tl + 10f, py = tt + 66f - 9f;
                    fill.setColor(0x59FFFFFF);
                    r.set(pl * k, py * k, (pl + 98f) * k, (py + 3f) * k);
                    c.drawRoundRect(r, 1.5f * k, 1.5f * k, fill);
                    fill.setColor(t.dot ? LIVE_RED : 0xFFFFFFFF);
                    r.set(pl * k, py * k, (pl + 98f * Math.min(1f, t.progress)) * k, (py + 3f) * k);
                    c.drawRoundRect(r, 1.5f * k, 1.5f * k, fill);
                }
            }
            float tx = x0 + 160f, ly = STRIP_T + 50f;
            if (t.dot) {
                fill.setColor(LIVE_RED);
                c.drawCircle((tx + 5f) * k, (ly - 5f) * k, 4.5f * k, fill);
                tileLabel.setColor(LIVE_INK);
                c.drawText(cell.label, (tx + 18f) * k, ly * k, tileLabel);
            } else {
                tileLabel.setColor(0x9EFFFFFF);
                c.drawText(cell.label, tx * k, ly * k, tileLabel);
            }
            c.drawText(cell.head, tx * k, (ly + 34f) * k, tileHead);
            c.drawText(cell.detail, tx * k, (ly + 60f) * k, tileDetail);
            c.restore();
        }
        return moving;
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    private void drawMatch(Canvas c, float k) {
        Front.Match mt = match;
        glow(c, k, matchGlowA, 400f, MCY, 820f, 500f, 255);
        glow(c, k, matchGlowB, 1520f, MCY, 820f, 500f, 255);
        shade.setShader(topShade);
        c.drawRect(0f, 0f, getWidth(), 210f * k, shade);
        // the pitch's middle, faint behind the score
        stroke.setColor(0x16FFFFFF);
        stroke.setStrokeWidth(1.6f * k);
        c.drawCircle(MCX * k, MCY * k, 214f * k, stroke);
        c.drawLine(MCX * k, 172f * k, MCX * k, (MCY - 214f) * k, stroke);
        // the competition
        Bitmap logo = pic(compLogo);
        float cw = compPaint.measureText(matchComp), lw = logo == null ? 0f : 56f * k, cx0 = MCX * k - (lw + cw) / 2f;
        picPaint.setAlpha(255);
        if (logo != null) crest(c, k, compLogo, cx0 / k + 22f, 206f, 44f);
        c.drawText(matchComp, cx0 + lw, Type.centred(compPaint, 206f * k), compPaint);
        // the clubs
        crest(c, k, homeCrest, MCX - 452f, MCY - 6f, 206f);
        crest(c, k, awayCrest, MCX + 452f, MCY - 6f, 206f);
        c.drawText(matchHome, (MCX - 452f) * k, (MCY + 164f) * k, clubPaint);
        c.drawText(matchAway, (MCX + 452f) * k, (MCY + 164f) * k, clubPaint);
        for (int i = 0; i < homeScorers.length; i++) c.drawText(homeScorers[i], (MCX - 452f) * k, (MCY + 200f + i * 28f) * k, scorerPaint);
        for (int i = 0; i < awayScorers.length; i++) c.drawText(awayScorers[i], (MCX + 452f) * k, (MCY + 200f + i * 28f) * k, scorerPaint);
        // the middle: the kick-off time and the count to it, or the score under LIVE and the clock, or the final score
        float top = (MCY - 104f) * k;
        if (mt.state == MatchdayTakeover.BEFORE) {
            pill(c, k, "KICK-OFF", MCX * k, top, 0x24FFFFFF, Look07.AMBER);
            c.drawText(mt.kick, MCX * k, (MCY + 52f) * k, kickPaint);
            if (main.n > 0 || mt.kickOff > now()) {
                float w = periodPaint.measureText("Kicks off in"), mw = main.p.measureText("00:00");
                c.drawText("Kicks off in", MCX * k - (w + 12f * k + mw) / 2f, Type.centred(periodPaint, (MCY + 114f) * k), periodPaint);
            } else {
                float w = periodPaint.measureText("Kicking off");
                c.drawText("Kicking off", MCX * k - w / 2f, Type.centred(periodPaint, (MCY + 114f) * k), periodPaint);
            }
        } else {
            boolean live = mt.state == MatchdayTakeover.LIVE;
            if (live && mt.running) {
                // LIVE and the clock as one group (the clock is the ticking view; in added time it stands, the minutes beside it)
                String fixed = mt.fixed;
                float pw = pillPaint.measureText("LIVE") + 30f * k;
                float clockW = fixed.isEmpty() ? main.p.measureText("00:00") : main.p.measureText(fixed) + 8f * k + addedPaint.measureText(mt.added);
                float x0 = MCX * k - (pw + 14f * k + clockW) / 2f;
                pill(c, k, "LIVE", x0 + pw / 2f, top, LIVE_RED, 0xFFFFFFFF);
                if (!fixed.isEmpty()) {
                    float x = x0 + pw + 14f * k;
                    c.drawText(fixed, x, Type.centred(main.p, top), main.p);
                    c.drawText(mt.added, x + main.p.measureText(fixed) + 8f * k, Type.centred(addedPaint, top), addedPaint);
                }
            } else if (live) {
                pill(c, k, "LIVE", MCX * k, top, LIVE_RED, 0xFFFFFFFF);
            } else {
                pill(c, k, "FULL TIME", MCX * k, top, 0x24FFFFFF, 0xFFFFFFFF);
            }
            c.drawText(mt.homeGoals, (MCX - 108f) * k, (MCY + 62f) * k, scorePaint);
            c.drawText(mt.awayGoals, (MCX + 108f) * k, (MCY + 62f) * k, scorePaint);
            fill.setColor(0x8CFFFFFF);
            r.set((MCX - 19f) * k, (MCY - 6f) * k, (MCX + 19f) * k, (MCY + 6f) * k);
            c.drawRoundRect(r, 6f * k, 6f * k, fill);
            if (live && !mt.period.isEmpty()) {
                float w = periodPaint.measureText(mt.period);
                c.drawText(mt.period, MCX * k - w / 2f, Type.centred(periodPaint, (MCY + 122f) * k), periodPaint);
            }
        }
        for (int i = 0; i < matchButtons.length; i++) {
            boolean on = active && area == HERO && button == i;
            button(c, k, mbx[i], MBTN_T, mbw[i], MBTN_H, matchWords[i], matchButtons[i] == Front.WATCH ? Icons07.PLAY : -1, on,
                    on || (i == 0 && !(active && area == HERO)), matchButtons[i] == Front.WATCH);
        }
    }

    /** A small label in a rounded box centred on (cx, cy), px. */
    private void pill(Canvas c, float k, String words, float cx, float cy, int ground, int ink) {
        float w = pillPaint.measureText(words) + 30f * k, h = 32f * k;
        r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        fill.setColor(ground);
        c.drawRoundRect(r, h * 0.3f, h * 0.3f, fill);
        pillPaint.setColor(ink);
        c.drawText(words, cx - (w - 30f * k) / 2f, Type.centred(pillPaint, cy), pillPaint);
    }

    /** The other games' scores, a slim line over the strip (hidden when none is being played). */
    private void drawLines(Canvas c, float k) {
        if (lines.length == 0) return;
        r.set(STRIP_L * k, SC_T * k, STRIP_R * k, SC_B * k);
        fill.setColor(0x12FFFFFF);
        c.drawRoundRect(r, 24f * k, 24f * k, fill);
        stroke.setColor(0x24FFFFFF);
        stroke.setStrokeWidth(Math.max(1f, k));
        c.drawRoundRect(r, 24f * k, 24f * k, stroke);
        float mid = (SC_T + SC_B) / 2f * k;
        fill.setColor(LIVE_RED);
        c.drawCircle((STRIP_L + 34f) * k, mid, 4.5f * k, fill);
        c.drawText("SCORES", (STRIP_L + 50f) * k, Type.centred(lineLabel, mid), lineLabel);
        picPaint.setAlpha(255);
        for (Line l : lines) {
            Front.Score s = l.s;
            fill.setColor(0x24FFFFFF);
            c.drawRect(l.x * k, (SC_T + 18f) * k, l.x * k + Math.max(1f, k), (SC_B - 18f) * k, fill);
            // its clock ticks in a view of its own; standing words (HT, a clock in added time) are drawn here
            if (!s.words.isEmpty()) {
                lineWords.setColor(s.running ? Look07.AMBER : 0xFF8C92A2);
                c.drawText(s.words, (l.x + 18f) * k, Type.centred(lineWords, mid), lineWords);
            }
            crest(c, k, l.crestA, l.crestAx + 14f, mid / k, 28f);
            c.drawText(s.home, l.nameAx * k, Type.centred(lineName, mid), lineName);
            r.set(l.boxL * k, mid - 16f * k, (l.boxL + 58f) * k, mid + 16f * k);
            fill.setColor(0x1CFFFFFF);
            c.drawRoundRect(r, 9f * k, 9f * k, fill);
            c.drawText(s.score, (l.boxL + 29f) * k, Type.centred(lineScore, mid), lineScore);
            c.drawText(s.away, l.nameBx * k, Type.centred(lineName, mid), lineName);
            crest(c, k, l.crestB, l.crestBx + 14f, mid / k, 28f);
        }
    }
}
