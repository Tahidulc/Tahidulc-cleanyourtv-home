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
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The league table in the look the family chose (after Sky Sports' table, December 2026), the same everywhere a league
 * table shows on Homefield TV and the phone: the live table pop-up, the full-time table (fulltime.js draws the same look
 * from colours()), the Sports section's tables and the match centre's.
 *
 * <p>What it looks like (the approved mock-ups, ported shape for shape): a body in the competition's colour running
 * diagonally from light at its top left to deep at its foot; four big translucent chevron bands leaning across it; a fine
 * dot halftone fading out of its top right; a white strip down its left from under the header, each club's crest in it; a
 * header with the competition's icon in white and its name in bold Lexend; the Pld, Pts and Gd columns; and the match's
 * two clubs as white rows lettered in the competition's colour. A pop-up shows ten rows round the two clubs (window);
 * the Sports page and the match centre show every row, scrolled.
 *
 * <p>Sizes are design pixels at k = 1 (a 1080-line screen): ROW, STRIP, BODY, HEAD, FOOT. A pop-up is drawn once into a
 * bitmap off the main thread (popUp); the pages draw it each frame with a Painter, which makes its halftone once a size
 * and keeps it, so a frame only fills, strokes and draws bitmaps.
 */
public final class SkyTable {
    private SkyTable() {}

    // ---- the geometry ---------------------------------------------------------------------------------------------------

    /** A row's height, the crest strip's width, the body's width, the header's height and the foot under the rows. */
    public static final float ROW = 44f, STRIP = 52f, BODY = 640f, HEAD = 118f, FOOT = 22f;
    /** The header's logo box, its title's size, the column heads' size, the rows' text, the chevron mark's size. */
    static final float LOGO = 58f, TITLE = 40f, HEADS = 19f, TEXT = 23f, MARK = 26f;
    /** Across a row, from the body's left: the chevron mark's middle, the place's middle, the club's name's start; the lines' inset. */
    static final float MARK_X = 36f, POS_X = 86f, NAME_X = 130f, LINE_IN = 26f;
    /** The columns' middles back from the body's right edge (Pld, Pts, Gd: 0.66, 0.79 and 0.92 of a 640 body). */
    static final float[] COLS = {217.6f, 134.4f, 51.2f};
    /** The columns' heads. */
    public static final String[] HEAD_WORDS = {"Pld", "Pts", "Gd"};
    /** A page's wide table: won, drawn and lost before them, each a column's width further back (83.2 of a 640 body). */
    public static final String[] WIDE_HEADS = {"W", "D", "L", "Pld", "Pts", "Gd"};
    static final float[] WIDE_COLS = {467.2f, 384f, 300.8f, 217.6f, 134.4f, 51.2f};
    /** The rows a pop-up shows round the match's two clubs. */
    public static final int WINDOW = 10;
    /** A gap's height (rows left out between the two clubs when they are far apart), in rows. */
    public static final float GAP_ROWS = 0.5f;
    /** A pop-up's share of the screen's width: about a third. */
    public static final float POP_SHARE = 1f / 3f;
    /** The room round a pop-up's bitmap for its soft shadow, and the shadow's blur and drop. */
    public static final float SHADOW = 30f, SHADOW_BLUR = 18f, SHADOW_DROP = 4f;
    /** A pop-up's time up and its in and out, as the story cards' (Stories). */
    public static final long HOLD_MS = Stories.TABLE_MS;

    /** Pure: the whole width (strip and body) at k. */
    public static float width(float k) {
        return (STRIP + BODY) * k;
    }

    /** Pure: the whole height for these rows (null: a gap) at k. */
    public static float height(List<Row> rows, float k) {
        float h = HEAD + FOOT;
        if (rows != null) for (Row r : rows) h += r == null ? ROW * GAP_ROWS : ROW;
        return h * k;
    }

    /** Pure: a pop-up's height with ten rows at k (the halftone and the chevrons are laid out for it whatever the length). */
    static float reference(float k) {
        return (HEAD + WINDOW * ROW + FOOT) * k;
    }

    /**
     * Pure: the pop-up's scale on a screen sw by sh: about a third of its width (POP_SHARE), never more than half its height
     * with ten rows (a 1080p screen: 0.925, the mock-ups' 0.92).
     */
    public static float popScale(int sw, int sh) {
        if (sw <= 0 || sh <= 0) return 1f;
        float byW = sw * POP_SHARE / (STRIP + BODY), byH = sh * 0.495f / (HEAD + WINDOW * ROW + FOOT);
        return Math.max(0.3f, Math.min(byW, byH));
    }

    // ---- the rows ---------------------------------------------------------------------------------------------------------

    /** One club's row: ESPN's id, its name as the table says it, its crest's address, its place and figures as written. */
    public static final class Row {
        public String id = "", name = "", logo = "", played = "", pts = "", gd = "", group = "";
        /** Won, drawn and lost (a page's wide table shows them; "" not known). */
        public String won = "", drawn = "", lost = "";
        public int pos;

        public Row() {}

        public Row(String id, String name, String logo, int pos, String played, String pts, String gd) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.logo = logo == null ? "" : logo;
            this.pos = pos;
            this.played = played == null ? "" : played;
            this.pts = pts == null ? "" : pts;
            this.gd = signed(gd);
        }

        @Override public String toString() {
            return pos + " " + name;
        }
    }

    /** Pure: a row from the full-time table's club (its short name where it has one). */
    public static Row of(FullTime.Club c) {
        return new Row(c.id, c.shortName != null && !c.shortName.isEmpty() ? c.shortName : c.name, c.logo, c.rank, String.valueOf(c.p),
                String.valueOf(c.pts), String.valueOf(c.gd()));
    }

    /** Pure: the rows of a table of clubs (its gaps, nulls, left out). */
    public static List<Row> ofClubs(List<FullTime.Club> clubs) {
        List<Row> out = new ArrayList<>();
        if (clubs != null) for (FullTime.Club c : clubs) if (c != null) out.add(of(c));
        return out;
    }

    /**
     * Pure: a row from an app's ESPN table row (each app's Espn.table: the indexes of its place, id, name, crest, played,
     * goal difference, points and group; -1 for one it has not).
     */
    public static Row ofEspn(String[] r, int iPos, int iId, int iName, int iLogo, int iPlayed, int iGd, int iPts, int iGroup) {
        Row x = new Row(at(r, iId), at(r, iName), at(r, iLogo), parse(at(r, iPos)), at(r, iPlayed), at(r, iPts), at(r, iGd));
        x.group = at(r, iGroup);
        return x;
    }

    /** Pure: as ofEspn, with won, drawn and lost too (their indexes; -1 for one it has not). */
    public static Row ofEspn(String[] r, int iPos, int iId, int iName, int iLogo, int iPlayed, int iGd, int iPts, int iGroup,
                             int iWon, int iDrawn, int iLost) {
        Row x = ofEspn(r, iPos, iId, iName, iLogo, iPlayed, iGd, iPts, iGroup);
        x.won = at(r, iWon);
        x.drawn = at(r, iDrawn);
        x.lost = at(r, iLost);
        return x;
    }

    private static String at(String[] r, int i) {
        return r == null || i < 0 || i >= r.length || r[i] == null ? "" : r[i].trim();
    }

    private static int parse(String s) {
        try {
            return (int) Math.round(Double.parseDouble(s.trim()));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Pure: a goal difference as the table writes it: "+7", "0", "-4" (ESPN's "7", "+7", "−4" or "-4.0" alike). */
    public static String signed(String gd) {
        String s = gd == null ? "" : gd.trim().replace('\u2212', '-');
        if (s.isEmpty()) return "";
        try {
            long v = Math.round(Double.parseDouble(s.startsWith("+") ? s.substring(1) : s));
            return v > 0 ? "+" + v : String.valueOf(v);
        } catch (NumberFormatException e) {
            return s;
        }
    }

    // ---- which rows a pop-up shows ----------------------------------------------------------------------------------------

    /**
     * Pure: the rows a pop-up shows: all of them when there are n or fewer; else n in a run that keeps both of the match's
     * clubs (lit) whenever they fit in n, the lower of them with a row under it where there is one (the mock-ups' rule,
     * with its edge mended: two clubs n - 1 apart both kept); two clubs further apart, a run round each with a gap (null)
     * between; none of the clubs in it, the top n.
     */
    public static List<Row> window(List<Row> rows, Collection<String> lit, int n) {
        List<Row> out = new ArrayList<>();
        if (rows == null || rows.isEmpty() || n <= 0) return out;
        int size = rows.size();
        if (size <= n) return new ArrayList<>(rows);
        int lo = -1, hi = -1;
        for (int i = 0; i < size; i++) {
            if (lit != null && lit.contains(rows.get(i).id)) {
                if (lo < 0) lo = i;
                hi = i;
            }
        }
        if (lo < 0 || hi < n) return new ArrayList<>(rows.subList(0, n));
        if (hi - lo < n) {
            int start = clamp(Math.min(lo, hi - n + 2), 0, size - n);
            return new ArrayList<>(rows.subList(start, start + n));
        }
        // far apart: about half round each, a gap between (the gap one of the n)
        int a = n / 2, b = n - a - 1;
        int s1 = clamp(lo - 1, 0, size - a);
        int s2 = clamp(hi + 2 - b, s1 + a, size - b);
        out.addAll(rows.subList(s1, s1 + a));
        out.add(null);
        out.addAll(rows.subList(s2, s2 + b));
        return out;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- the competition's colours ----------------------------------------------------------------------------------------

    /** The approved competitions' colours, light then deep (the mock-ups): the Premier League's Sky royal blue and the rest. */
    static final int PL_TOP = 0xFF2A4BE8, PL_FOOT = 0xFF0C1EA3, UCL_TOP = 0xFF1A2F8C, UCL_FOOT = 0xFF08103E,
            LALIGA_TOP = 0xFFE23E34, LALIGA_FOOT = 0xFF8C101E, SERIEA_TOP = 0xFF1E4696, SERIEA_FOOT = 0xFF0A1C46;
    /** How well white must read on a competition's own colour before it is deepened (WCAG's ratio for text). */
    static final double READS = 4.5;

    /**
     * Pure: a competition's two colours {light, deep} (its slug, else its name): the approved four as the mock-ups have
     * them; any other its own colour as the broadcast panels have it (BroadcastPop.compColour), deepened toward black
     * until white reads on it, and that deepened again for the foot.
     */
    public static int[] colours(String slug, String name) {
        switch (CompIcons.slugOf(slug, name)) {
            case "eng.1": return new int[]{PL_TOP, PL_FOOT};
            case "uefa.champions": return new int[]{UCL_TOP, UCL_FOOT};
            case "esp.1": return new int[]{LALIGA_TOP, LALIGA_FOOT};
            case "ita.1": return new int[]{SERIEA_TOP, SERIEA_FOOT};
            default: break;
        }
        int top = readable(BroadcastPop.compColour(slug, name));
        return new int[]{top, BoardColours.mix(top, 0xFF000000, 0.45f)};
    }

    /** Pure: a colour deepened toward black, a little at a time, until white reads on it (READS); opaque. */
    static int readable(int colour) {
        int c = colour | 0xFF000000;
        for (int i = 0; i < 12 && BoardColours.contrast(0xFFFFFFFF, c) < READS; i++) c = BoardColours.mix(c, 0xFF000000, 0.12f);
        return c;
    }

    /** Pure: the competition's colour a lit row's words are in: the deep one a touch deeper (the mock-ups' 0.9). */
    public static int litInk(int[] colours) {
        int c = colours[1];
        return 0xFF000000 | Math.round(((c >> 16) & 0xFF) * 0.9f) << 16 | Math.round(((c >> 8) & 0xFF) * 0.9f) << 8 | Math.round((c & 0xFF) * 0.9f);
    }

    /** Pure: a colour as CSS writes it ("#2A4BE8"), for the full-time page. */
    public static String css(int colour) {
        return String.format(java.util.Locale.ROOT, "#%06X", colour & 0xFFFFFF);
    }

    // ---- what it is given -------------------------------------------------------------------------------------------------

    /** A table to draw: the competition, its logo (drawn white), the rows, the match's clubs (lit), the crests by club id. */
    public static final class Data {
        public String slug = "", name = "";
        public Bitmap logo;
        public final List<Row> rows = new ArrayList<>();
        public final Set<String> lit = new HashSet<>();
        public final Map<String, Bitmap> crests = new HashMap<>();
        private Bitmap white;
        private Bitmap whiteOf;

        /** The logo in white, made once (null: none). */
        public synchronized Bitmap whiteLogo() {
            if (logo == null || logo.isRecycled()) return null;
            if (white == null || whiteOf != logo) {
                white = SkyTable.white(logo, slug, name);
                whiteOf = logo;
            }
            return white;
        }
    }

    /**
     * The competition's logo in white for the header: its icon as the boards cut it (CompIcons: the Premier League's lion
     * alone) all white; with no icon cut, the whole logo whitened: by its shape where it has a see-through ground, by its
     * dark marks where it stands on a solid one (the mock-ups' rule).
     */
    static Bitmap white(Bitmap logo, String slug, String name) {
        try {
            CompIcons.Icon icon = CompIcons.icon(logo, slug, name);
            if (icon != null && icon.white) return icon.solidWhite();
            Bitmap src = logo.getConfig() == Bitmap.Config.HARDWARE ? logo.copy(Bitmap.Config.ARGB_8888, false) : logo;
            float k = Math.min(1f, 256f / Math.max(src.getWidth(), src.getHeight()));
            if (k < 1f) src = Bitmap.createScaledBitmap(src, Math.max(1, Math.round(src.getWidth() * k)), Math.max(1, Math.round(src.getHeight() * k)), true);
            int w = src.getWidth(), h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            int solid = 0;
            for (int p : px) if ((p >>> 24) > 200) solid++;
            boolean ground = solid > 0.6f * px.length;
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int a;
                if (ground) {
                    int l = (((p >> 16) & 0xFF) * 299 + ((p >> 8) & 0xFF) * 587 + (p & 0xFF) * 114) / 1000;
                    a = l < 120 ? 255 : 0;
                } else {
                    a = p >>> 24;
                }
                px[i] = a << 24 | 0xFFFFFF;
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Pure but for the logo: the table to draw for a live table card (Stories.Table: the whole table as it stands where it
     * has it, else its slice), its competition (slug, name, logo), the match's two clubs lit.
     */
    public static Data ofStory(Stories.Table t, String slug, String name, Bitmap logo) {
        Data d = new Data();
        d.slug = slug == null ? "" : slug;
        d.name = name == null ? "" : name;
        d.logo = logo;
        if (t == null) return d;
        d.rows.addAll(ofClubs(t.all != null && !t.all.isEmpty() ? t.all : t.rows));
        if (t.homeId != null && !t.homeId.isEmpty()) d.lit.add(t.homeId);
        if (t.awayId != null && !t.awayId.isEmpty()) d.lit.add(t.awayId);
        return d;
    }

    /** The crests of the rows a pop-up shows, read now into d (Crests: the picture cache), px across. Off the main thread. */
    public static void readCrests(Context c, Data d, int px) {
        if (d == null) return;
        for (Row r : window(d.rows, d.lit, WINDOW)) {
            if (r == null || r.logo.isEmpty() || d.crests.containsKey(r.id)) continue;
            Bitmap b = Crests.get(c, r.logo, px);
            if (b != null) d.crests.put(r.id, b);
        }
    }

    /** A pop-up's crests, pixels across: a row's 0.78 of its height on the largest screens, with room to spare. */
    public static final int POP_CREST_PX = 64;

    // ---- the pop-up -------------------------------------------------------------------------------------------------------

    /**
     * The live table's pop-up drawn once (off the main thread): the window of ten round the match's clubs at scale k, with
     * SHADOW * k of room round it for its soft shadow. Null when there is nothing to draw.
     */
    public static Bitmap popUp(Context c, Data d, float k) {
        if (d == null || d.rows.isEmpty()) return null;
        List<Row> rows = window(d.rows, d.lit, WINDOW);
        float pad = SHADOW * k, w = width(k), h = height(rows, k);
        Bitmap b = Bitmap.createBitmap(Math.round(w + 2 * pad), Math.round(h + 2 * pad), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        shadow(cv, pad, pad, w, h, k);
        new Painter(c).draw(cv, pad, pad, w, k, d, rows, null, -1, 0f);
        return b;
    }

    /** Pure: the pop-up's bitmap size {w, h} for its rows at k (the shadow's room in). */
    public static int[] popSize(Data d, float k) {
        List<Row> rows = window(d == null ? null : d.rows, d == null ? null : d.lit, WINDOW);
        float pad = SHADOW * k;
        return new int[]{Math.round(width(k) + 2 * pad), Math.round(height(rows, k) + 2 * pad)};
    }

    /** The soft shadow under the table's shape (the body, and the strip from under the header), as the mock-ups. */
    static void shadow(Canvas cv, float x, float y, float w, float h, float k) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x96000000);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, SHADOW_BLUR * k), BlurMaskFilter.Blur.NORMAL));
        float dy = SHADOW_DROP * k;
        cv.drawRect(x + STRIP * k, y + dy, x + w, y + h + dy, p);
        cv.drawRect(x, y + (HEAD - 4) * k + dy, x + STRIP * k, y + h + dy, p);
    }

    // ---- the drawing ------------------------------------------------------------------------------------------------------

    /**
     * Draws the table, each part where it goes; its paints made once. One per view (not shared between threads): the
     * pop-up makes one for its drawing off the main thread, a page keeps one for its frames.
     */
    public static final class Painter {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
                bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), ground = new Paint(Paint.DITHER_FLAG),
                white = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG), heads = new TextPaint(Paint.ANTI_ALIAS_FLAG),
                text = new TextPaint(Paint.ANTI_ALIAS_FLAG), mark = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private Bitmap dots;
        private float dotsW, dotsK;
        private LinearGradient grad;
        private float gradW, gradH;
        private int gradTop, gradFoot;
        /** The columns drawn: the Sky look's three, or a page's wide six (wide()). */
        private String[] headWords = HEAD_WORDS;
        private float[] colAt = COLS;
        private boolean wide;
        /** Names cut to their room, by name and room (a page draws the same rows each frame). */
        private final Map<String, String> cut = new HashMap<>();

        public Painter(Context c) {
            this(Lexend.at(c, Lexend.BOLD), Lexend.at(c, Lexend.REGULAR));
        }

        /** A page's wide table: won, drawn and lost before Pld, Pts and Gd (the pop-ups keep the three). This painter. */
        public Painter wide(boolean on) {
            wide = on;
            headWords = on ? WIDE_HEADS : HEAD_WORDS;
            colAt = on ? WIDE_COLS : COLS;
            return this;
        }

        public Painter(Typeface bold, Typeface regular) {
            title.setTypeface(bold);
            title.setColor(0xFFFFFFFF);
            heads.setTypeface(regular);
            heads.setColor(0xFFE1E8FF);
            heads.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(regular);
            mark.setTypeface(regular);
            mark.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            // the halftone is a mask: drawn in white
            white.setColor(0xFFFFFFFF);
        }

        /**
         * The whole table at x, y (its strip's left, its top), w across (wider than width(k) widens the body: the columns
         * keep to its right edge), at k: the ground, the header, the rows (null a gap). focusRow (an index into rows, -1
         * none) is lifted by focus (0 to 1: the TV's remote on it). crests: by club id (null: d's own). Returns its height.
         */
        public float draw(Canvas c, float x, float y, float w, float k, Data d, List<Row> rows, Map<String, Bitmap> crests, int focusRow,
                          float focus) {
            float h = height(rows, k);
            int[] col = colours(d.slug, d.name);
            ground(c, x, y, w, h, k, col);
            head(c, x, y, w, k, d.name, d.whiteLogo());
            float ry = y + HEAD * k;
            Map<String, Bitmap> cr = crests != null ? crests : d.crests;
            for (int i = 0; rows != null && i < rows.size(); i++) {
                Row rr = rows.get(i);
                if (rr == null) {
                    gap(c, x, ry, w, k);
                    ry += ROW * GAP_ROWS * k;
                    continue;
                }
                row(c, rr, cr == null ? null : cr.get(rr.id), x, ry, w, k, d.lit.contains(rr.id), i == focusRow ? focus : 0f, col);
                ry += ROW * k;
            }
            return h;
        }

        /** The body (its gradient, chevrons and halftone) and the crest strip from under the header, x, y, w by h at k. */
        public void ground(Canvas c, float x, float y, float w, float h, float k, int[] col) {
            float sx = x + STRIP * k, bw = w - STRIP * k;
            // the diagonal gradient: light at the top left, deep at the foot (t = (x * 0.35 + y) / (W * 0.35 + H))
            if (grad == null || gradW != bw || gradH != h || gradTop != col[0] || gradFoot != col[1]) {
                float span = bw * 0.35f + h, n = 0.35f * 0.35f + 1f;
                grad = new LinearGradient(0, 0, 0.35f * span / n, span / n, col[0], col[1], Shader.TileMode.CLAMP);
                gradW = bw;
                gradH = h;
                gradTop = col[0];
                gradFoot = col[1];
            }
            c.save();
            c.translate(sx, y);
            ground.setShader(grad);
            c.drawRect(0, 0, bw, h, ground);
            ground.setShader(null);
            c.clipRect(0, 0, bw, h);
            // the broadcast arrows: four big translucent chevron bands leaning right
            float lean = Math.min(h, reference(k)) * 0.55f;
            float[][] bands = {{-0.15f, 22}, {0.12f, 16}, {0.42f, 20}, {0.7f, 14}};
            fill.setColor(0xFFFFFFFF);
            for (float[] b : bands) {
                float x0 = bw * b[0], bwid = bw * 0.16f;
                path.reset();
                path.moveTo(x0, h);
                path.lineTo(x0 + bwid, h);
                path.lineTo(x0 + bwid + lean, 0);
                path.lineTo(x0 + lean, 0);
                path.close();
                fill.setAlpha(Math.round(b[1]));
                c.drawPath(path, fill);
            }
            fill.setAlpha(255);
            // the fine dot halftone in the top right, made once a size
            Bitmap dt = dots(bw, k);
            if (dt != null) c.drawBitmap(dt, bw * 0.55f, 0, white);
            c.restore();
            // the crest strip, white, from under the header down
            fill.setColor(0xFFF4F6FA);
            c.drawRect(x, y + (HEAD - 4) * k, sx, y + h, fill);
        }

        /** The halftone's dots (the top right: 45 % of the body across and of a ten-row table down), each fading out. */
        private Bitmap dots(float bw, float k) {
            if (dots != null && dotsW == bw && dotsK == k) return dots;
            float rw = bw * 0.45f, rh = reference(k) * 0.45f;
            int iw = Math.max(1, Math.round(rw)), ih = Math.max(1, Math.round(rh));
            try {
                Bitmap b = Bitmap.createBitmap(iw, ih, Bitmap.Config.ALPHA_8);
                Canvas cv = new Canvas(b);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float step = Math.max(2f, 7f * k), dot = Math.max(1f, 1.6f * k);
                for (float yy = 0; yy < rh; yy += step) {
                    for (float xx = 0; xx < rw; xx += step) {
                        float fade = (1f - yy / rh) * (xx / rw);
                        if (fade <= 0.05f) continue;
                        p.setAlpha(Math.round(40 * fade));
                        cv.drawOval(xx, yy, xx + dot, yy + dot, p);
                    }
                }
                if (dots != null) dots.recycle();
                dots = b;
                dotsW = bw;
                dotsK = k;
                return b;
            } catch (RuntimeException | OutOfMemoryError e) {
                return null;
            }
        }

        /** The header: the competition's icon in white and its name, centred over the body; the columns' heads under them. */
        public void head(Canvas c, float x, float y, float w, float k, String name, Bitmap logo) {
            float sx = x + STRIP * k, bw = w - STRIP * k;
            String t = name == null ? "" : name;
            float box = LOGO * k, gap = 14 * k, size = TITLE * k;
            title.setTextSize(size);
            float room = bw - 40 * k - (logo != null ? box + gap : 0);
            float tw = title.measureText(t);
            if (tw > room && tw > 0) {
                title.setTextSize(Math.max(size * 0.6f, size * room / tw));
                tw = title.measureText(t);
                if (tw > room) {
                    t = TextUtils.ellipsize(t, title, room, TextUtils.TruncateAt.END).toString();
                    tw = title.measureText(t);
                }
            }
            float lw = 0, lh = 0;
            if (logo != null && logo.getWidth() > 0 && logo.getHeight() > 0) {
                float s = Math.min(box / logo.getWidth(), box / logo.getHeight());
                lw = logo.getWidth() * s;
                lh = logo.getHeight() * s;
            }
            float total = (lw > 0 ? lw + gap : 0) + tw, left = sx + (bw - total) / 2f, top = y + 18 * k, mid = top + 29 * k;
            if (lw > 0) {
                r.set(left, top + (box - lh) / 2f, left + lw, top + (box + lh) / 2f);
                c.drawBitmap(logo, null, r, bmp);
                left += lw + gap;
            }
            c.drawText(t, left, centred(title, mid), title);
            heads.setTextSize(HEADS * k);
            float hy = centred(heads, y + (HEAD - 20) * k);
            for (int i = 0; i < colAt.length; i++) c.drawText(headWords[i], x + w - colAt[i] * k, hy, heads);
        }

        /**
         * One row at y (its top) across x to x + w at k: lit (one of the match's clubs) white with the competition's colour's
         * words, else white words over the body with a fine line under; focus (0 to 1) whitens it as the remote comes on.
         */
        public void row(Canvas c, Row rr, Bitmap crest, float x, float y, float w, float k, boolean lit, float focus, int[] col) {
            float sx = x + STRIP * k, rh = ROW * k, cy = y + rh / 2f;
            float on = lit ? 1f : Math.max(0f, Math.min(1f, focus));
            if (on > 0.01f) {
                fill.setColor(0xFFFFFFFF);
                fill.setAlpha(Math.round(255 * (lit ? 1f : 0.92f * on)));
                c.drawRect(sx, y, x + w, y + rh, fill);
                fill.setAlpha(255);
            } else {
                line.setColor(0x2EFFFFFF);
                line.setStrokeWidth(Math.max(1f, k));
                c.drawLine(sx + LINE_IN * k, y + rh - Math.max(1f, k) / 2f, x + w - LINE_IN * k, y + rh - Math.max(1f, k) / 2f, line);
            }
            line.setColor(0xFFD6DBE6);
            line.setStrokeWidth(Math.max(1f, k));
            c.drawLine(x, y + rh - Math.max(1f, k) / 2f, sx, y + rh - Math.max(1f, k) / 2f, line);
            int ink = on > 0.5f ? litInk(col) : 0xFFFFFFFF;
            text.setColor(ink);
            text.setTextSize(TEXT * k);
            mark.setColor(ink);
            mark.setTextSize(MARK * k);
            c.drawText("\u203A", sx + MARK_X * k, centred(mark, cy), mark);
            text.setTextAlign(Paint.Align.CENTER);
            float base = centred(text, cy);
            c.drawText(rr.pos > 0 ? String.valueOf(rr.pos) : "", sx + POS_X * k, base, text);
            if (wide) {
                String[] cells = {rr.won, rr.drawn, rr.lost, rr.played, rr.pts, rr.gd};
                for (int i = 0; i < colAt.length; i++) c.drawText(cells[i], x + w - colAt[i] * k, base, text);
            } else {
                c.drawText(rr.played, x + w - colAt[0] * k, base, text);
                c.drawText(rr.pts, x + w - colAt[1] * k, base, text);
                c.drawText(rr.gd, x + w - colAt[2] * k, base, text);
            }
            text.setTextAlign(Paint.Align.LEFT);
            float room = x + w - colAt[0] * k - 30 * k - (sx + NAME_X * k);
            c.drawText(fit(rr.name, room), sx + NAME_X * k, base, text);
            if (crest != null && !crest.isRecycled() && crest.getWidth() > 0 && crest.getHeight() > 0) {
                float box = rh * 0.78f, s = Math.min(box / crest.getWidth(), box / crest.getHeight());
                float cw = crest.getWidth() * s, ch = crest.getHeight() * s, cx = x + STRIP * k / 2f;
                r.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);
                c.drawBitmap(crest, null, r, bmp);
            }
        }

        /** The rows left out between the two clubs: three dots in the body, the strip carried on. */
        public void gap(Canvas c, float x, float y, float w, float k) {
            float sx = x + STRIP * k, cy = y + ROW * GAP_ROWS * k / 2f;
            fill.setColor(0xB3FFFFFF);
            float d = 2.6f * k, mid = sx + (w - STRIP * k) / 2f;
            for (int i = -1; i <= 1; i++) c.drawCircle(mid + i * 12 * k, cy, d, fill);
        }

        /** A name cut to its room (an ellipsis), kept by name and room. */
        private String fit(String name, float room) {
            String n = name == null ? "" : name;
            String key = n + "|" + Math.round(room) + "|" + Math.round(text.getTextSize());
            String got = cut.get(key);
            if (got != null) return got;
            got = room <= 0 ? "" : text.measureText(n) <= room ? n : TextUtils.ellipsize(n, text, room, TextUtils.TruncateAt.END).toString();
            if (cut.size() > 400) cut.clear();
            cut.put(key, got);
            return got;
        }

        private static float centred(Paint p, float cy) {
            Paint.FontMetrics m = p.getFontMetrics();
            return cy - (m.ascent + m.descent) / 2f;
        }
    }

    // ---- the crests (shared by the pages and the pop-ups) ------------------------------------------------------------------

    /**
     * The clubs' crests for the table, by address and size: read off the main thread (PlayerFaces' picture cache on disk:
     * read once, decoded down), kept in memory a few megabytes' worth.
     */
    public static final class Crests {
        private Crests() {}

        private static final LruCache<String, Bitmap> KEPT = new LruCache<String, Bitmap>(4 << 20) {
            @Override protected int sizeOf(String key, Bitmap b) {
                return b.getByteCount();
            }
        };
        private static final Set<String> ASKING = new HashSet<>();
        private static ExecutorService pool;
        private static Handler main;

        /** A crest kept already (null: not yet; ask for it). */
        public static Bitmap peek(String url, int px) {
            if (url == null || url.isEmpty()) return null;
            synchronized (KEPT) {
                return KEPT.get(url + "@" + px);
            }
        }

        /** A crest now (off the main thread): kept, else read and kept; null when it does not come. */
        public static Bitmap get(Context c, String url, int px) {
            Bitmap b = peek(url, px);
            if (b != null || url == null || url.isEmpty() || c == null) return b;
            try {
                b = PlayerFaces.picture(c, url, px);
            } catch (RuntimeException | OutOfMemoryError e) {
                b = null;
            }
            if (b != null) {
                synchronized (KEPT) {
                    KEPT.put(url + "@" + px, b);
                }
            }
            return b;
        }

        /** Asks for a crest off the main thread (once at a time); then runs on the main thread once it is kept. */
        public static void ask(Context c, String url, int px, Runnable then) {
            if (url == null || url.isEmpty() || c == null || peek(url, px) != null) return;
            String key = url + "@" + px;
            synchronized (ASKING) {
                if (!ASKING.add(key)) return;
                if (pool == null) {
                    pool = Executors.newSingleThreadExecutor(r -> {
                        Thread t = new Thread(r, "sky-table-crests");
                        t.setDaemon(true);
                        return t;
                    });
                    main = new Handler(Looper.getMainLooper());
                }
            }
            Context app = c.getApplicationContext() == null ? c : c.getApplicationContext();
            pool.execute(() -> {
                Bitmap b = get(app, url, px);
                synchronized (ASKING) {
                    ASKING.remove(key);
                }
                if (b != null && then != null) main.post(then);
            });
        }
    }
}
