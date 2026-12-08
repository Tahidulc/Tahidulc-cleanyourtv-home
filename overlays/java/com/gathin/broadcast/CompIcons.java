package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Each competition's icon alone (never its name in words), as the boards draw it on the competition's colour: cut from
 * ESPN's league logo for dark grounds (the one Competitions.logo names, a square: .../leaguelogos/soccer/500-dark/&lt;id&gt;.png)
 * by a rule of its own (a crop rectangle of the square, which of its pixels make the icon), white, cut once per picture and
 * kept. A competition with no rule, or a picture its rule does not fit, has its icon found by CompBug.iconCut; failing that
 * its whole logo (drawn in its own colours, not whitened); with no picture yet (loading, offline), a monogram in a ring.
 * <p>
 * The rules were made on ESPN's logos as they were in December 2026 and are checked against them by a preview only
 * (no logo is kept in the repo); a logo that changes shape fails its rule's checks and falls back as above.
 */
public final class CompIcons {
    private CompIcons() {
    }

    /** Which pixels of the crop are the icon: all of them, the white ones, the coloured ones, all but white, by lightness. */
    public static final int ALL = 0, WHITE = 1, COLOUR = 2, INK = 3, LUMA = 4, COLOUR_LUMA = 5;

    /**
     * A competition's rule: the icon's rectangle in the square logo (fractions: left, top, right, bottom), which pixels of it
     * to keep, whether only the pieces at least keep of the largest piece's size stay (0: all of them), whether CompBug's own
     * cut is tried first (the Premier League's lion, which its cut finds whole), and whether what it leaves has words (a
     * wordmark of its own: FIFA's, MLS's crest letters).
     */
    public static final class Rule {
        public final float l, t, r, b, keep;
        public final int mode;
        public final boolean autoFirst, words;

        Rule(float l, float t, float r, float b, int mode, float keep, boolean autoFirst, boolean words) {
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
            this.mode = mode;
            this.keep = keep;
            this.autoFirst = autoFirst;
            this.words = words;
        }
    }

    static final Map<String, Rule> RULES = new HashMap<>();

    private static void rule(String slug, float l, float t, float r, float b, int mode, float keep) {
        RULES.put(slug, new Rule(l, t, r, b, mode, keep, false, false));
    }

    static {
        // the lion and its crown; "Premier League" curving round its foot left out
        RULES.put("eng.1", new Rule(0f, 0f, 0.80f, 0.84f, ALL, 0.25f, false, false));
        rule("uefa.champions", 0.20f, 0f, 0.80f, 0.52f, ALL, 0);       // the starball
        rule("uefa.europa", 0.25f, 0f, 0.75f, 0.53f, ALL, 0);          // the trophy in its arcs
        rule("uefa.europa.conf", 0.25f, 0f, 0.75f, 0.51f, ALL, 0);
        rule("eng.fa", 0.05f, 0f, 0.95f, 0.57f, WHITE, 0);             // the trophy, white on its blue
        rule("fifa.cwc", 0.18f, 0.17f, 0.82f, 0.80f, ALL, 0.25f);      // the trophy inside "Club World Cup" and FIFA
        rule("eng.league_cup", 0.37f, 0.77f, 0.50f, 0.915f, WHITE, 0);  // the EFL's ball at the shield's foot
        rule("eng.2", 0.32f, 0.50f, 0.68f, 0.73f, INK, 0);             // the EFL's ball on the Sky Bet shields
        rule("eng.3", 0.32f, 0.50f, 0.68f, 0.73f, INK, 0);
        rule("eng.4", 0.32f, 0.50f, 0.68f, 0.73f, INK, 0);
        rule("sco.1", 0f, 0.05f, 0.37f, 0.86f, ALL, 0.25f);            // the lion beside SPFL
        rule("esp.1", 0f, 0f, 1f, 1f, ALL, 0);                         // LaLiga's mark is its whole logo
        rule("esp.copa_del_rey", 0f, 0f, 1f, 1f, COLOUR, 0);           // the cup's red outline, its words inside left out
        rule("esp.super_cup", 0.18f, 0f, 0.82f, 0.68f, ALL, 0);        // the federation's cup
        rule("ita.1", 0.10f, 0.05f, 0.90f, 0.52f, COLOUR_LUMA, 0);     // the A, its facets by their lightness
        rule("ger.1", 0f, 0f, 1f, 0.76f, WHITE, 0);                    // the player and ball out of the red square
        rule("fra.1", 0.10f, 0f, 0.90f, 0.52f, ALL, 0);
        rule("ned.1", 0f, 0.15f, 0.90f, 1f, ALL, 0.15f);               // the e in its ring, the sponsor's arc left out
        rule("por.1", 0.08f, 0f, 0.92f, 0.72f, COLOUR, 0);             // the shield
        rule("mex.1", 0f, 0.33f, 0.28f, 0.49f, ALL, 0);                // the ball beside the sponsor's words
        rule("uefa.nations", 0f, 0f, 0.95f, 0.58f, LUMA, 0);           // the flag
        rule("fifa.worldq.uefa", 0.10f, 0f, 0.90f, 0.62f, LUMA, 0);    // the heart and shirt
        rule("uefa.euroq", 0.10f, 0f, 0.90f, 0.62f, LUMA, 0);
        rule("fifa.world", 0.30f, 0.03f, 0.70f, 0.75f, COLOUR_LUMA, 0.02f);   // the trophy between the 2 and the 6
        rule("uefa.euro", 0.22f, 0f, 0.78f, 0.55f, WHITE, 0);          // the trophy in its ribbons
        // no icon of their own: FIFA's wordmark (its strapline left out), MLS's crest with its letters
        RULES.put("fifa.friendly", new Rule(0.10f, 0.30f, 0.90f, 0.55f, WHITE, 0, false, true));
        RULES.put("usa.1", new Rule(0f, 0f, 1f, 1f, WHITE, 0, false, true));
    }

    /**
     * The competitions whose icon is only outlined on the logo for dark grounds and solid on the one for light grounds
     * (ESPN's .../500/&lt;id&gt;.png): the icon is cut from that one when there is one (by these rules), tinted white as ever.
     */
    static final Map<String, Rule> LIGHT_RULES = new HashMap<>();

    static {
        // the Premier League's lion solid with its crown, its face and mane as lines; "Premier League" under it left out
        LIGHT_RULES.put("eng.1", new Rule(0.22f, 0f, 0.78f, 0.63f, ALL, 0.25f, false, false));
    }

    /** Pure: whether a competition's icon is cut from its logo for light grounds when there is one (LIGHT_RULES). */
    public static boolean wantsLight(String slug, String name) {
        return LIGHT_RULES.containsKey(slugOf(slug, name));
    }

    /** Pure: ESPN's logo for light grounds beside the one for dark grounds (url), or null where there is none to name. */
    public static String lightUrl(String darkUrl) {
        return darkUrl != null && darkUrl.contains("/500-dark/") ? darkUrl.replace("/500-dark/", "/500/") : null;
    }

    // ---- which competition --------------------------------------------------------------------------------------------

    /** Pure: the competition's slug: the one given, else from its name (ESPN's or the app's short one); "" when not known. */
    public static String slugOf(String slug, String name) {
        // the boards ask each time they draw: the last answer kept, so asking again makes nothing
        String[] last = lastSlug;
        if (last != null && java.util.Objects.equals(last[0], slug) && java.util.Objects.equals(last[1], name)) return last[2];
        String out = findSlug(slug, name);
        lastSlug = new String[]{slug, name, out};
        return out;
    }

    private static volatile String[] lastSlug, lastMono;

    private static String findSlug(String slug, String name) {
        String s = slug == null ? "" : slug.toLowerCase(Locale.ROOT).trim();
        if (!s.isEmpty()) return s;
        String n = " " + (name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim()) + " ";
        if (n.trim().isEmpty()) return "";
        if (n.contains(" nations league ")) return "uefa.nations";
        if (n.contains(" world cup ")) {
            if (!n.contains(" qualif")) return n.contains(" club ") ? "fifa.cwc" : "fifa.world";
            return n.contains(" uefa ") || n.contains(" europe") || n.equals(" world cup qualifying ") ? "fifa.worldq.uefa" : s;
        }
        if (n.contains(" euro ") || n.contains(" european championship")) return n.contains(" qualif") ? "uefa.euroq" : "uefa.euro";
        if (n.contains(" friendl")) return "fifa.friendly";
        if (n.contains(" copa del rey ")) return "esp.copa_del_rey";
        if (n.contains(" supercopa ") || n.contains(" spanish super cup ")) return "esp.super_cup";
        if (n.contains(" league one ")) return "eng.3";
        if (n.contains(" league two ")) return "eng.4";
        if (n.contains(" carabao ") || n.contains(" efl cup ") || n.contains(" league cup ")) return "eng.league_cup";
        if (n.contains(" championship ") && !n.contains(" scottish ")) return "eng.2";
        CompBug.Kind k = CompBug.forGame(null, name);
        if (k == null) return s;
        switch (k) {
            case PL: return "eng.1";
            case FACUP: return "eng.fa";
            case UCL: return "uefa.champions";
            case UEL: return "uefa.europa";
            case UECL: return "uefa.europa.conf";
            case SPFL: return "sco.1";
            case LALIGA: return "esp.1";
            case SERIEA: return "ita.1";
            case BUNDESLIGA: return "ger.1";
            case LIGUE1: return "fra.1";
            case EREDIVISIE: return "ned.1";
            case LIGAPORTUGAL: return "por.1";
            case MLS: return "usa.1";
            case LIGAMX: return "mex.1";
            default: return s;
        }
    }

    /** Pure: the competition's rule, or null where it has none. */
    public static Rule rule(String slug, String name) {
        return RULES.get(slugOf(slug, name));
    }

    /** Where a competition's icon comes from on the boards. */
    public enum Source {
        /** Cut by its own rule from ESPN's logo: the icon alone. */
        CROP,
        /** Its own rule leaves a wordmark of its own (FIFA's friendlies, MLS's crest). */
        WORDMARK,
        /** No rule: CompBug's cut of its logo, else the whole logo. */
        LOGO,
        /** No picture (yet): the monogram. */
        MONOGRAM
    }

    /** Pure: where the icon of a competition comes from, with a picture or without (a picture its rule fits). */
    public static Source source(String slug, String name, boolean picture) {
        if (!picture) return Source.MONOGRAM;
        Rule r = rule(slug, name);
        return r == null ? Source.LOGO : r.words ? Source.WORDMARK : Source.CROP;
    }

    /** Pure: the monogram's letters: the competition's short name (CompBug.compShort), else from the slug, else "". */
    public static String monogram(String slug, String name) {
        String[] last = lastMono;
        if (last != null && java.util.Objects.equals(last[0], slug) && java.util.Objects.equals(last[1], name)) return last[2];
        String out = findMonogram(slug, name);
        lastMono = new String[]{slug, name, out};
        return out;
    }

    private static String findMonogram(String slug, String name) {
        String s = slugOf(slug, name);
        String m = MONO.get(s);
        if (m != null) return m;
        m = CompBug.compShort(name);
        if (!m.isEmpty()) return m.length() > 4 ? m.substring(0, 4) : m;
        return s.isEmpty() ? "" : s.substring(0, Math.min(3, s.indexOf('.') > 0 ? s.indexOf('.') : s.length())).toUpperCase(Locale.ROOT);
    }

    private static final Map<String, String> MONO = new HashMap<>();
    static {
        String[][] m = {{"eng.1", "PL"}, {"uefa.champions", "UCL"}, {"uefa.europa", "UEL"}, {"uefa.europa.conf", "UECL"},
                {"eng.fa", "FA"}, {"eng.league_cup", "EFL"}, {"eng.2", "CH"}, {"eng.3", "L1"}, {"eng.4", "L2"}, {"sco.1", "SPFL"},
                {"esp.1", "LL"}, {"esp.copa_del_rey", "CDR"}, {"esp.super_cup", "SC"}, {"ita.1", "SA"}, {"ger.1", "BL"},
                {"fra.1", "L1"}, {"ned.1", "ERE"}, {"por.1", "LP"}, {"usa.1", "MLS"}, {"mex.1", "LMX"}, {"uefa.nations", "UNL"},
                {"fifa.worldq.uefa", "WCQ"}, {"uefa.euroq", "EQ"}, {"fifa.world", "WC"}, {"uefa.euro", "EURO"},
                {"fifa.friendly", "FR"}, {"fifa.cwc", "CWC"}};
        for (String[] x : m) MONO.put(x[0], x[1]);
    }

    /** Pure: the competition's colour for its monogram's disc (the kit boards' colour: the PL's purple where none is known). */
    public static int colour(String slug, String name) {
        return KitBoards.compColour(CompBug.forGame(slugOf(slug, name), name), name);
    }

    // ---- the cut ------------------------------------------------------------------------------------------------------

    /** Pure: a rule's crop of a w by h picture, {left, top, right, bottom (past)}, never empty; null for no picture. */
    public static int[] cropBox(Rule r, int w, int h) {
        if (r == null || w <= 0 || h <= 0) return null;
        int l = clamp(Math.round(r.l * w), 0, w - 1), t = clamp(Math.round(r.t * h), 0, h - 1);
        int rr = clamp(Math.round(r.r * w), l + 1, w), b = clamp(Math.round(r.b * h), t + 1, h);
        return new int[]{l, t, rr, b};
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** The logo pictures a rule fits: ESPN's square ones (a little either way). */
    static boolean fits(int w, int h) {
        return w > 0 && h > 0 && Math.abs(w / (float) h - 1f) <= 0.15f;
    }

    /**
     * Pure: a square logo's pixels (w by h) cut by a rule to its icon (in its own colours, how strong each pixel is by
     * the rule's mode: the boards tint it white), its see-through margins trimmed: {w, h, the
     * pixels...} in one array; null where the rule leaves too little of it (a logo of another shape, or that changed).
     */
    public static int[] cut(int[] px, int w, int h, Rule r) {
        if (px == null || r == null || px.length < w * h || !fits(w, h)) return null;
        int[] box = cropBox(r, w, h);
        int cw = box[2] - box[0], ch = box[3] - box[1];
        int[] a = new int[cw * ch], rgb = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int c = px[(box[1] + y) * w + box[0] + x];
                a[y * cw + x] = alpha(c, r.mode);
                rgb[y * cw + x] = r.mode == WHITE ? 0xFFFFFF : c & 0xFFFFFF;
            }
        }
        if (r.keep > 0f) keepLargest(a, cw, ch, r.keep);
        int l = cw, t = ch, rr = -1, b = -1, n = 0;
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                if (a[y * cw + x] <= 40) continue;
                n++;
                if (x < l) l = x;
                if (x > rr) rr = x;
                if (y < t) t = y;
                if (y > b) b = y;
            }
        }
        // too little of it: the rule does not fit this picture
        if (rr < 0 || n < cw * ch * 0.02f || rr - l + 1 < cw * 0.15f && b - t + 1 < ch * 0.15f) return null;
        int ow = rr - l + 1, oh = b - t + 1;
        int[] out = new int[2 + ow * oh];
        out[0] = ow;
        out[1] = oh;
        for (int y = 0; y < oh; y++) {
            for (int x = 0; x < ow; x++) out[2 + y * ow + x] = a[(t + y) * cw + l + x] << 24 | rgb[(t + y) * cw + l + x];
        }
        return out;
    }

    /** Pure: a pixel's strength in the icon (0 to 255) by the mode. */
    static int alpha(int c, int mode) {
        int a = c >>> 24, r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), lum = (r * 299 + g * 587 + b * 114) / 1000;
        boolean coloured = mx >= 40 && (mx - mn) * 255 / mx >= 90;
        switch (mode) {
            case WHITE:
                if (a == 0 || lum < 170 || mx == 0 || (mx - mn) * 255 / mx > 70) return 0;
                return Math.min(255, a * Math.min(50, lum - 170) / 50);
            case COLOUR:
                return a < 40 || !coloured ? 0 : a;
            case INK:
                return a < 40 || lum > 215 && mx - mn < 40 ? 0 : a;
            case LUMA:
            case COLOUR_LUMA:
                if (a < 40 || mode == COLOUR_LUMA && !coloured) return 0;
                return a * clamp((lum - 40) * 255 / 170, 0, 255) / 255;
            default:
                return a > 40 ? a : 0;
        }
    }

    /**
     * Pure: only the pieces (connected parts) at least share of the largest piece's size kept, and the small ones standing
     * on top of it (a is changed): the letters beside or under an icon go.
     */
    static void keepLargest(int[] a, int w, int h, float share) {
        int[] label = new int[w * h], stack = new int[w * h];
        java.util.ArrayList<Integer> sizes = new java.util.ArrayList<>();
        java.util.ArrayList<int[]> boxes = new java.util.ArrayList<>();   // {l, t, r, b} inclusive
        sizes.add(0);
        boxes.add(null);
        for (int i = 0; i < w * h; i++) {
            if (a[i] <= 40 || label[i] != 0) continue;
            int id = sizes.size(), sp = 0, n = 0, l = w, t = h, r = -1, b = -1;
            stack[sp++] = i;
            label[i] = id;
            while (sp > 0) {
                int p = stack[--sp], x = p % w, y = p / w;
                n++;
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                b = Math.max(b, y);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                        int q = ny * w + nx;
                        if (a[q] > 40 && label[q] == 0) {
                            label[q] = id;
                            stack[sp++] = q;
                        }
                    }
                }
            }
            sizes.add(n);
            boxes.add(new int[]{l, t, r, b});
        }
        int big = 0, at = 0;
        for (int k = 1; k < sizes.size(); k++) if (sizes.get(k) > big) { big = sizes.get(k); at = k; }
        if (at == 0) return;
        int[] m = boxes.get(at);
        int reach = Math.max(2, Math.round((m[3] - m[1] + 1) * 0.1f));
        boolean[] keep = new boolean[sizes.size()];
        for (int k = 1; k < sizes.size(); k++) {
            int[] q = boxes.get(k);
            // the larger pieces, and the small ones standing on top of the largest (a crown on a lion, stars over a crest)
            keep[k] = sizes.get(k) >= big * share || q[3] <= m[1] + reach && q[0] >= m[0] && q[2] <= m[2];
        }
        for (int i = 0; i < w * h; i++) if (label[i] == 0 || !keep[label[i]]) a[i] = 0;
    }

    // ---- the icon, cut once a picture -----------------------------------------------------------------------------------

    /** A competition's icon as the boards draw it: the picture, and whether it is white (to tint) or in its own colours. */
    public static final class Icon {
        public final Bitmap bitmap;
        public final boolean white;

        Icon(Bitmap bitmap, boolean white) {
            this.bitmap = bitmap;
            this.white = white;
        }

        private Bitmap solid;

        /**
         * The icon all in white (its shape by its see-through), made once: for a look whose own cuts pick colours out of its
         * own competition's logo, so another's icon is shown whole. The bitmap itself where it is no icon (the whole logo).
         */
        public synchronized Bitmap solidWhite() {
            if (!white) return bitmap;
            if (solid == null || solid.isRecycled()) {
                try {
                    Bitmap src = bitmap.getConfig() == Bitmap.Config.HARDWARE ? bitmap.copy(Bitmap.Config.ARGB_8888, false) : bitmap;
                    int w = src.getWidth(), h = src.getHeight();
                    int[] px = new int[w * h];
                    src.getPixels(px, 0, w, 0, 0, w, h);
                    for (int i = 0; i < px.length; i++) px[i] = px[i] & 0xFF000000 | 0xFFFFFF;
                    solid = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
                } catch (RuntimeException | OutOfMemoryError e) {
                    return bitmap;
                }
            }
            return solid;
        }
    }

    /** The icons cut, by the logo's picture and the competition (a weak key: gone with the picture). */
    private static final WeakHashMap<Bitmap, Object[]> CUTS = new WeakHashMap<>();
    private static final Object WHOLE = new Object(), NONE = new Object();

    /** How large a logo is worked on (its icon is cut from it at this size at most): the boards draw it far smaller. */
    static final int WORK = 256;

    /**
     * The icon of a competition's logo for a dark ground (see the class): cut once for the picture and kept; null for no
     * picture, and where nothing of it may be shown (the monogram then): a competition with a rule whose icon is not found
     * (never its name instead: the Premier League's is its lion or nothing), or a wide wordmark with no icon in it.
     */
    public static Icon icon(Bitmap logo, String slug, String name) {
        return icon(logo, null, slug, name);
    }

    /**
     * As icon(logo, slug, name), with the competition's logo for light grounds too (null when there is none): a competition
     * of LIGHT_RULES has its icon cut from that one (solid, the Premier League's lion), from the one for dark grounds until
     * it comes.
     */
    public static Icon icon(Bitmap logo, Bitmap light, String slug, String name) {
        boolean hasLight = usable(light), hasLogo = usable(logo);
        if (!hasLight && !hasLogo) return null;
        String s = slugOf(slug, name);
        Rule lr = hasLight ? LIGHT_RULES.get(s) : null;
        if (lr != null) {
            Icon got = kept(light, LIGHT_KEY, lr, true);
            if (got != null) return got;
        }
        return hasLogo ? kept(logo, s, RULES.get(s), false) : null;
    }

    /** The cuts' key for a logo for light grounds (only LIGHT_RULES' competitions are cut from one; a key made once). */
    private static final String LIGHT_KEY = "light";

    private static boolean usable(Bitmap b) {
        return b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0;
    }

    /** The icon of a picture as its rule makes it (onlyCrop: by the rule's crop alone), cut once and kept. */
    private static Icon kept(Bitmap logo, String key, Rule r, boolean onlyCrop) {
        synchronized (CUTS) {
            Object[] got = CUTS.get(logo);
            if (got != null && key.equals(got[0])) {
                // the whole logo: kept as a mark, not the picture (a weak map's value holding its own key keeps it for ever)
                if (got[1] == WHOLE) return new Icon(logo, false);
                if (got[1] == NONE) return null;
                if (!((Icon) got[1]).bitmap.isRecycled()) return (Icon) got[1];
            }
        }
        Icon made = onlyCrop ? crop(logo, r) : make(logo, r);
        synchronized (CUTS) {
            CUTS.put(logo, new Object[]{key, made == null ? NONE : made.bitmap == logo ? WHOLE : made});
        }
        return made;
    }

    /** The icon by its rule's crop (the picture worked on at WORK at most), or null when it does not fit or leaves nothing. */
    private static Icon crop(Bitmap logo, Rule r) {
        if (r == null || !fits(logo.getWidth(), logo.getHeight())) return null;
        try {
            Bitmap src = logo;
            float k = Math.min(1f, WORK / (float) Math.max(logo.getWidth(), logo.getHeight()));
            if (k < 1f) src = Bitmap.createScaledBitmap(logo, Math.max(1, Math.round(logo.getWidth() * k)), Math.max(1, Math.round(logo.getHeight() * k)), true);
            if (src.getConfig() == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false);
            int w = src.getWidth(), h = src.getHeight();
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);
            if (src != logo) src.recycle();
            int[] c = cut(px, w, h, r);
            return c == null ? null : new Icon(Bitmap.createBitmap(c, 2, c[0], c[0], c[1], Bitmap.Config.ARGB_8888), true);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private static Icon make(Bitmap logo, Rule r) {
        if (r != null && r.autoFirst) {
            Bitmap a = CompBug.iconCut(logo);
            if (a != null) return new Icon(a, true);
        }
        Icon cropped = crop(logo, r);
        if (cropped != null) return cropped;
        if (r == null || !r.autoFirst) {
            Bitmap a = CompBug.iconCut(logo);
            if (a != null) return new Icon(a, true);
        }
        // a competition with a rule never shows its words instead of its icon; any other its whole logo, in its own colours
        // (made for a dark ground) scaled to fit, unless that is a wide wordmark (its name and nothing else)
        if (r != null && !r.words || logo.getWidth() >= logo.getHeight() * TilesBoard.ICON_ASPECT) return null;
        return new Icon(logo, false);
    }

    // ---- the monogram ---------------------------------------------------------------------------------------------------

    /** The monogram's paints, made at its first drawing (none at class load: the rules stay plain Java). */
    private static Paint RING, TEXT, DISC;

    /**
     * The monogram while there is no picture: a ring with the competition's letters in it, in ink at alpha (0 to 1), d
     * across about (cx, cy); with disc (not 0) the ring filled in that colour first. On the main thread (its paints are shared).
     */
    public static void drawMonogram(Canvas cv, String letters, float cx, float cy, float d, int ink, float alpha, int disc) {
        if (cv == null || d <= 2f || alpha <= 0.01f) return;
        if (RING == null) {
            RING = new Paint(Paint.ANTI_ALIAS_FLAG);
            RING.setStyle(Paint.Style.STROKE);
            TEXT = new Paint(Paint.ANTI_ALIAS_FLAG);
            TEXT.setTextAlign(Paint.Align.CENTER);
            TEXT.setTypeface(Typeface.DEFAULT_BOLD);
            DISC = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        int al = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        float rad = d / 2f;
        if (disc != 0) {
            DISC.setColor(0xFF000000 | disc);
            DISC.setAlpha(al);
            cv.drawCircle(cx, cy, rad, DISC);
        }
        RING.setColor(ink);
        RING.setAlpha(al);
        RING.setStrokeWidth(Math.max(1f, d * 0.07f));
        cv.drawCircle(cx, cy, rad - RING.getStrokeWidth() / 2f, RING);
        String s = letters == null ? "" : letters;
        if (s.isEmpty()) return;
        TEXT.setColor(ink);
        TEXT.setAlpha(al);
        TEXT.setTextSize(d * (s.length() <= 2 ? 0.42f : s.length() == 3 ? 0.32f : 0.25f));
        Paint.FontMetrics fm = TEXT.getFontMetrics();
        cv.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, TEXT);
    }
}
