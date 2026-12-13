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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The pre-match line-ups as one lower-third bar over the picture, for a scoreboard whose Notifications pop up on the screen
 * (the TV's BoardLayer, the phone's ScoreBoard), themed by the board's own look (Theme.of; Sky Ribbon a slim one-row bar,
 * each player's position beside his name).
 *
 * A tab above it at the left: the competition's icon, "LINE-UPS · Kick-off 20:00". The team block at the bar's left end in
 * the side's kit (TilesBoard's: its body, its pattern faint): the crest, the name, "4-3-3 · STARTING XI". Then the page's
 * players, each a round photo (his club's crest without one) with his shirt number on a tab, his surname (a gold C for the
 * captain) and his position on a chip with his line's dot. At the right end the page's line and its dots. No loading or
 * time bar: it shows at once, each photo that has not come yet the crest, swapped for the photo as it arrives
 * (LineupPhotos), the one design for the game being watched and for any other game's line-ups.
 *
 * Five pages of PAGE_MS: the home keeper and defence, the home midfield and attack, the same away, then both clubs' subs
 * (names and numbers only). A page comes in behind a slanted wipe in the kit's colour over the players only (TURN_MS); the
 * bar builds in in IN_MS and out in OUT_MS; with lighter motion everything only fades. Drawn, not built of views.
 */
public final class LineupsBar extends View {
    /** Where ESPN's line-up rows keep each field (the apps' Espn.P_*: the same in both, checked by their tests). */
    public static final int P_NUMBER = 0, P_NAME = 1, P_POSITION = 2, P_STARTER = 3, P_PLACE = 4, P_SHORT = 5, P_ID = 11;
    /** A page's time, a page change, the build in and out. */
    public static final long PAGE_MS = 5_000L, TURN_MS = 380L, IN_MS = 380L, OUT_MS = 250L;
    /** The lines a player plays in (his position chip's dot). */
    public static final int GK = 0, DEF = 1, MID = 2, ATT = 3;
    static final int[] LINE_COLOURS = {0xFFF2C230, 0xFF4D8DFF, 0xFF19C96A, 0xFFFF5468};
    static final int GOLD = 0xFFF2C230, OBSIDIAN = 0xFF12141B;

    public static final class Player {
        /** name: as the bar shows it (his short name); fullName: as the feed gives it, for the photo's look-up; club: his side's. */
        public String number = "", name = "", pos = "", espnId = "", fullName = "", club = "";
        public int line = MID;
        public boolean captain;
        public Bitmap photo;
    }

    public static final class Team {
        public String name = "", formation = "";
        public TilesBoard.Kit kit;
        public Bitmap crest;
        /** The starters by line: the keeper, the defence, each line of the midfield, the attack (each right to left). */
        public final List<List<Player>> lines = new ArrayList<>();
        public final List<Player> subs = new ArrayList<>();
    }

    public static final class Data {
        public Team home = new Team(), away = new Team();
        /** "20:00" (or "" for none). */
        public String kickoff = "";
        public Bitmap compIcon;
    }

    /** A page: a side's lines (from, to) with its label, or the subs (team null). */
    static final class Page {
        Team team;
        final List<Player> players = new ArrayList<>();
        String label = "";
    }

    // ---- the look ----------------------------------------------------------------------------------------------------------

    /** A bar's look, from its board's: its shape, its ground, its words' colours, the tab's and the end's colours. */
    public static final class Theme {
        public static final int RECT = 0, SLANT = 1, ROUND = 2, RIBBON = 3;
        public int shape = RECT;
        public float radius = 4f, slant = 0f;
        public int groundTop = 0xFF0B1640, groundFoot = 0xFF070C26, ink = 0xFFFFFFFF, muted = 0xFFB4BBD0;
        public int tab = 0xFF070C26, end = 0xFF050816, endInk = 0xFFFFFFFF;
        public boolean light, upper;
        public String key = "classic";
    }

    /**
     * Pure: the bar's look for a board style (its name, as the apps' Style enums have them) showing a game in a competition
     * (watched: its look's kind, or null; slug and name): the kit boards in their competition's colour, Sky's in Sky's (Sky
     * Ribbon the Broadcast Bar's colour in the Champions League, as its end caps), every other look by its family.
     */
    public static Theme theme(String style, CompBug.Kind watched, String slug, String name) {
        Theme t = new Theme();
        String s = style == null ? "" : style.toUpperCase(Locale.ROOT);
        int comp = KitBoards.compColour(watched, name);
        int compD = CompBug.darker(comp, 0.3f);
        switch (s) {
            case "TILES":
                t.key = "tiles";
                t.radius = 14f;
                t.groundTop = comp;
                t.groundFoot = CompBug.darker(comp, 0.35f);
                t.tab = t.end = compD;
                break;
            case "TILES_V2":
                t.key = "tiles_v2";
                t.shape = Theme.SLANT;
                t.slant = 22f;
                t.groundTop = comp;
                t.groundFoot = CompBug.darker(comp, 0.35f);
                t.tab = t.end = compD;
                t.upper = true;
                break;
            case "TEAM_CAPSULE":
                t.key = "team_capsule";
                t.shape = Theme.ROUND;
                t.groundTop = CompBug.lighter(comp, 0.05f);
                t.groundFoot = CompBug.darker(comp, 0.4f);
                t.tab = CompBug.darker(comp, 0.5f);
                t.end = compD;
                break;
            case "STACK_CARD":
                t.key = "stack_card";
                t.radius = 10f;
                t.groundTop = 0xFF26272C;
                t.groundFoot = 0xFF141518;
                t.tab = comp;
                t.end = compD;
                break;
            case "BROADCAST_BAR":
                t.key = "broadcast_bar";
                t.shape = Theme.SLANT;
                t.slant = 20f;
                t.groundTop = 0xFF26272C;
                t.groundFoot = 0xFF141518;
                t.tab = t.end = comp;
                t.upper = true;
                break;
            case "SKY_STACK": {
                int sky = KitBoards.skyColour(watched, slug, name);
                t.key = "sky_stack";
                t.radius = 10f;
                light(t);
                t.tab = t.end = sky;
                break;
            }
            case "SKY_RIBBON": {
                int sky = KitBoards.ribbonColour(watched, slug, name);
                t.key = "sky_ribbon";
                t.shape = Theme.RIBBON;
                t.radius = 10f;
                light(t);
                t.tab = t.end = sky;
                break;
            }
            case "CARD":
                t.key = "card";
                light(t);
                t.groundTop = 0xFFF4F6FA;
                t.groundFoot = 0xFFDFE3EA;
                t.tab = t.end = 0xFF1B2BA8;
                break;
            case "LIGHT":
                t.key = "light";
                light(t);
                t.ink = 0xFF0B1640;
                t.groundTop = 0xFFEEF1F5;
                t.groundFoot = 0xFFDDE2EA;
                t.tab = 0xFF0B1640;
                t.end = 0xFFD0D7E2;
                t.endInk = 0xFF0B1640;
                break;
            case "GLASS": case "FROSTED":
                t.key = "glass";
                t.shape = Theme.ROUND;
                t.groundTop = 0xFF3A3F58;
                t.groundFoot = 0xFF141A33;
                t.tab = 0xFF23283F;
                t.end = 0xFF4A4F66;
                break;
            case "CLASSIC": case "CLUB": case "MINIMAL": case "CRESTS": case "KITS": case "STACKED":
                t.key = "classic";
                t.upper = true;
                break;
            default:
                // a competition's own look, the Lab's: dark, in the competition's colour
                t.key = "comp";
                t.groundTop = 0xFF1C1F2A;
                t.groundFoot = 0xFF0E1018;
                t.tab = t.end = comp;
                t.upper = true;
                break;
        }
        return t;
    }

    private static void light(Theme t) {
        t.light = true;
        t.groundTop = 0xFFFFFFFF;
        t.groundFoot = 0xFFF1F4F9;
        t.ink = OBSIDIAN;
        t.muted = 0xFF5B6272;
    }

    // ---- the elevens (pure) ------------------------------------------------------------------------------------------------

    /** For each formation, the positions of places 2 to 11 (ESPN's, the same every game; as the phone's Formation has them). */
    private static final Map<String, String[]> PLACES = new HashMap<>();

    static {
        put("4-2-3-1", "RB LB LM CD-R CD-L AM-R RM F AM AM-L");
        put("4-3-3", "RB LB CM CD-R CD-L RM LM F RF LF");
        put("3-4-2-1", "RM LM CD-L CD CD-R CM-R CM-L F CF-R CF-L");
        put("4-4-2", "RB LB CM-R CD-R CD-L RM CM-L CF-L CF-R LM");
        put("3-5-2", "RM LM CD-L CD CD-R CM-R CM-L CF-L CF-R AM");
        put("3-4-3", "RM LM CD-L CD CD-R CM-R CM-L F CF-R CF-L");
        put("4-1-4-1", "RB LB DM CD-R CD-L RM CM-R F CM-L LM");
        put("5-3-2", "RB LB CD-L CD CD-R CM-R CM CF-L CF-R CM-L");
        put("3-1-4-2", "RM LM CD CD-R CD-L CM-R DM CF-R CF-L CM-L");
        put("5-4-1", "RB LB CD-L CD CD-R RM CM-R F CM-L LM");
        put("4-5-1", "RB LB CM-R CD-R CD-L RM CM-L F AM LM");
        put("4-2-2-2", "RB LB CM-R CD-R CD-L AM-R CM-L CF-L CF-R AM-L");
        put("4-3-2-1", "RB LB CM CD-R CD-L CM-L CM-R F CF-R CF-L");
        put("3-4-1-2", "RM LM CD-L CD CD-R CM-R CM-L AM CF-R CF-L");
        put("4-4-1-1", "RB LB CM-R CD-R CD-L RM CM-L F AM LM");
    }

    private static void put(String formation, String places) {
        PLACES.put(formation, places.split(" "));
    }

    /** Pure: how far up a position plays: 0 in goal, 1 the defence, about 3 midfield, 5 the striker. */
    static double depth(String position) {
        switch (up(position)) {
            case "G": case "GK": return 0;
            case "D": case "CD": case "CD-L": case "CD-R": case "CB": case "RB": case "LB": case "SW": return 1;
            case "RWB": case "LWB": return 1.6;
            case "DM": case "DM-L": case "DM-R": return 2;
            case "M": case "CM": case "CM-L": case "CM-R": case "RM": case "LM": return 3;
            case "AM": case "AM-L": case "AM-R": return 4;
            case "RW": case "LW": case "RF": case "LF": return 4.5;
            case "CF-L": case "CF-R": case "SS": return 4.6;
            case "F": case "CF": case "ST": return 5;
            default: return 3;
        }
    }

    /** Pure: where across a position plays, from the side's left (negative) to its right. */
    static double across(String position) {
        switch (up(position)) {
            case "RB": case "RWB": case "RM": case "RW": return 2;
            case "LB": case "LWB": case "LM": case "LW": return -2;
            case "AM-R": case "RF": return 1.5;
            case "AM-L": case "LF": return -1.5;
            case "CD-R": case "CM-R": case "DM-R": case "CF-R": return 1;
            case "CD-L": case "CM-L": case "DM-L": case "CF-L": return -1;
            default: return 0;
        }
    }

    /** Pure: a position as the chip says it ("CD-R" a CB, "F" a ST, "G" a GK...). */
    public static String label(String position) {
        String p = up(position);
        switch (p) {
            case "G": return "GK";
            case "D": return "DEF";
            case "M": return "MID";
            case "CD": case "CD-L": case "CD-R": case "SW": return "CB";
            case "DM-L": case "DM-R": return "DM";
            case "CM-L": case "CM-R": return "CM";
            case "AM-L": case "AM-R": return "AM";
            case "RF": return "RW";
            case "LF": return "LW";
            case "F": case "CF": case "CF-L": case "CF-R": return "ST";
            default: return p;
        }
    }

    /** Pure: the line a position plays in (GK, DEF, MID, ATT). */
    public static int lineOf(String position) {
        double d = depth(position);
        return d == 0 ? GK : d < 2 ? DEF : d < 4.5 ? MID : ATT;
    }

    private static String up(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s == null ? "" : s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String at(String[] p, int i) {
        return p != null && p.length > i && p[i] != null ? p[i] : "";
    }

    /**
     * Pure: a side from ESPN's line-up rows (P_*): its starters by line (the keeper, then each line from the back as its
     * formation counts them, each as the bar shows it, right to left as the side plays), each with his position in the
     * formation's place, and its subs.
     */
    public static Team team(String name, String formation, List<String[]> lineup, TilesBoard.Kit kit, Bitmap crest) {
        Team t = new Team();
        t.name = name == null ? "" : name;
        t.formation = formation == null ? "" : formation.trim();
        t.kit = kit;
        t.crest = crest;
        if (lineup == null) return t;
        List<String[]> starters = new ArrayList<>();
        for (String[] p : lineup) {
            if (p == null) continue;
            if ("1".equals(at(p, P_STARTER))) starters.add(p);
            else t.subs.add(player(p, at(p, P_POSITION)));
        }
        if (starters.isEmpty()) return t;
        String[] keeper = null;
        for (String[] p : starters) if (keeper == null && "1".equals(at(p, P_PLACE))) keeper = p;
        for (String[] p : starters) if (keeper == null && depth(at(p, P_POSITION)) == 0) keeper = p;
        if (keeper == null) keeper = starters.get(0);
        List<Player> k = new ArrayList<>();
        k.add(player(keeper, "G"));
        k.get(0).line = GK;
        t.lines.add(k);
        List<String[]> out = new ArrayList<>(starters);
        out.remove(keeper);
        String[] places = PLACES.get(t.formation);
        Map<String[], String> pos = new HashMap<>();
        for (String[] p : out) {
            int n = num(at(p, P_PLACE));
            pos.put(p, places != null && n >= 2 && n <= 11 ? places[n - 2] : at(p, P_POSITION));
        }
        out.sort((a, b) -> {
            int d = Double.compare(depth(pos.get(a)), depth(pos.get(b)));
            return d != 0 ? d : Integer.compare(num(at(a, P_PLACE)), num(at(b, P_PLACE)));
        });
        List<Integer> counts = counts(t.formation, out.size());
        List<List<String[]>> rows = new ArrayList<>();
        if (counts != null) {
            int i = 0;
            for (int n : counts) {
                rows.add(new ArrayList<>(out.subList(i, i + n)));
                i += n;
            }
        } else {
            List<String[]> line = new ArrayList<>();
            double last = Double.NaN;
            for (String[] p : out) {
                double d = Math.round(depth(pos.get(p)));
                if (!line.isEmpty() && d != last) {
                    rows.add(line);
                    line = new ArrayList<>();
                }
                line.add(p);
                last = d;
            }
            if (!line.isEmpty()) rows.add(line);
        }
        for (int r = 0; r < rows.size(); r++) {
            List<String[]> row = rows.get(r);
            // right to left as the side plays (its right back first), as a broadcast reads them across the screen
            row.sort((a, b) -> {
                int c = Double.compare(across(pos.get(b)), across(pos.get(a)));
                return c != 0 ? c : Integer.compare(num(at(a, P_PLACE)), num(at(b, P_PLACE)));
            });
            List<Player> line = new ArrayList<>();
            for (String[] p : row) {
                Player pl = player(p, pos.get(p));
                // the defence is its own line; after it the midfield (its holders included) and the attack, by position
                pl.line = r == 0 ? DEF : r == rows.size() - 1 && rows.size() > 1 ? ATT : Math.max(MID, Math.min(ATT, lineOf(pos.get(p))));
                if (r == 0 && lineOf(pos.get(p)) == GK) pl.line = DEF;
                line.add(pl);
            }
            t.lines.add(line);
        }
        for (List<Player> line : t.lines) for (Player pl : line) pl.club = t.name;
        for (Player pl : t.subs) pl.club = t.name;
        return t;
    }

    private static Player player(String[] p, String position) {
        Player pl = new Player();
        pl.number = at(p, P_NUMBER);
        String full = at(p, P_NAME).trim(), last = at(p, P_SHORT).trim();
        pl.name = last.isEmpty() ? full : last;
        pl.fullName = full;
        pl.pos = label(position);
        pl.line = lineOf(position);
        pl.espnId = at(p, P_ID);
        return pl;
    }

    /** "4-2-3-1" as {4, 2, 3, 1}, when it adds up to the outfield players; null otherwise. */
    static List<Integer> counts(String formation, int outfield) {
        if (formation == null || formation.trim().isEmpty()) return null;
        List<Integer> out = new ArrayList<>();
        int sum = 0;
        for (String part : formation.trim().split("-")) {
            int n = num(part);
            if (n <= 0) return null;
            out.add(n);
            sum += n;
        }
        return sum == outfield ? out : null;
    }

    /** Pure: the pages: each side's keeper and defence, then its midfield and attack; then the subs (when there are any). */
    static List<Page> pages(Data d) {
        List<Page> out = new ArrayList<>();
        for (Team t : new Team[]{d.home, d.away}) {
            if (t == null || t.lines.isEmpty()) continue;
            Page back = new Page(), front = new Page();
            back.team = front.team = t;
            back.label = "KEEPER · DEFENCE";
            front.label = "MIDFIELD · ATTACK";
            for (int i = 0; i < t.lines.size(); i++) (i < 2 ? back : front).players.addAll(t.lines.get(i));
            out.add(back);
            if (!front.players.isEmpty()) out.add(front);
        }
        boolean subs = d.home != null && !d.home.subs.isEmpty() || d.away != null && !d.away.subs.isEmpty();
        if (subs) {
            Page p = new Page();
            p.label = "SUBSTITUTES";
            out.add(p);
        }
        return out;
    }

    /** Pure: the pages as words, for tests: "Northfield: 1 2 5 6 3 | KEEPER · DEFENCE" ..., the subs' "SUBS". */
    public static List<String> describe(Data d) {
        List<String> out = new ArrayList<>();
        for (Page p : pages(d)) {
            if (p.team == null) {
                out.add("SUBS");
                continue;
            }
            StringBuilder b = new StringBuilder(p.team.name).append(":");
            for (Player pl : p.players) b.append(' ').append(pl.number);
            out.add(b.append(" | ").append(p.label).toString());
        }
        return out;
    }

    /** Pure: how long the bar is up for these line-ups: in, every page, the changes between, out. */
    public static long showFor(Data d) {
        return showFor(pages(d).size());
    }

    /** Pure: how long the bar is up for n pages. */
    static long showFor(int n) {
        return n == 0 ? 0 : IN_MS + n * PAGE_MS + (n - 1) * TURN_MS + OUT_MS;
    }

    /** Pure: the subs' line: "12 Reyes · 14 Kaur · 15 Moreau". */
    static String subsLine(Team t) {
        StringBuilder b = new StringBuilder();
        for (Player p : t.subs) {
            if (b.length() > 0) b.append("  ·  ");
            b.append(p.number.isEmpty() ? p.name : p.number + " " + p.name);
        }
        return b.toString();
    }

    /**
     * The players' photos for these line-ups (LineupPhotos: by id and by name, a few at a time at background priority,
     * kept), never waited for: each is put on its player as it comes and onPhoto run on the main thread (the bar redrawn).
     */
    public static void photos(Context c, Data d, Runnable onPhoto) {
        LineupPhotos.fill(c, d, LineupPhotos.NETWORK, null, onPhoto);
    }

    /** A player's headshot by his id (his feed's, else found by name once known; a generic user agent, kept); null for none (the crest then). */
    public static Bitmap headshot(Context c, String espnId) {
        if (PlayerFaces.espnUrl(espnId) == null) return null;
        String url = PlayerFaces.resolve(PlayerFaces.NET, PlayerFaces.store(c), System.currentTimeMillis(), null, null, espnId, null);
        return url.isEmpty() ? null : PlayerFaces.picture(c, url, LineupPhotos.PX);
    }

    // ---- the view ------------------------------------------------------------------------------------------------------------

    /** Design pixels (at 1080 lines) of its parts. */
    static final float BW = 1600f, H = 92f, H_RIBBON = 64f, TB = 300f, END = 132f, TAB = 30f, TAB_RIBBON = 26f, TAB_W = 372f,
            PAD = 14f, ACCENT = 6f;

    private Data data;
    private Theme theme = new Theme();
    private final List<Page> pages = new ArrayList<>();
    private boolean lite;
    private Runnable done;
    /** When it was shown (uptime), or a frozen time into it (previews, tests: >= 0). */
    private long start, frozen = -1;
    private boolean closing;
    private long closeAt;
    private float k = 1f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path(), outer = new Path(), clip = new Path();
    private final RectF r = new RectF();
    /**
     * Kept between frames, so drawing makes nothing new while the bar is up (at up to 60 frames a second over the
     * programme): the font's measures, the tab's corners, the gradients, and the words worked out from the line-ups
     * (names in capitals, initials, the subs' lines, the pages' labels, the kick-off).
     */
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final float[] tabRadii = new float[8];
    private final LinearGradient[] grads = new LinearGradient[8];
    private final float[] gradAt = new float[16];
    private final int[] gradInk = new int[16];
    private int gradNext;
    private final Map<String, String> upperKept = new HashMap<>(), initialsKept = new HashMap<>(), labelKept = new HashMap<>();
    private final Map<Team, String> subsKept = new java.util.IdentityHashMap<>();
    private String koFor, koWords;
    private final Typeface w900, w800, w700, w600;

    public LineupsBar(Context c) {
        super(c);
        w900 = Outfit.at(c, 900);
        w800 = Outfit.at(c, 800);
        w700 = Outfit.at(c, 700);
        w600 = Outfit.at(c, 600);
        setWillNotDraw(false);
    }

    /** Its size {w, h} on a picture frameW by frameH, with this look: 1600 of 1920 wide at most, inside the safe area. */
    public static int[] size(int frameW, int frameH, Theme t) {
        float k = frameH / 1080f;
        boolean slim = t != null && t.shape == Theme.RIBBON;
        float bw = Math.min(BW * k, frameW * (1f - 2 * PopUps.SAFE));
        float h = (slim ? H_RIBBON : H) * k, tab = (slim ? TAB_RIBBON : TAB) * k;
        return new int[]{Math.round(bw + 2 * PAD * k), Math.round(tab + ACCENT * k + h + PAD * k)};
    }

    /** In with these line-ups in this look, page after page; then() once it has gone (by itself, or closed). lite: fades only. */
    public void show(Data d, Theme t, boolean lite, Runnable then) {
        data = d;
        theme = t == null ? new Theme() : t;
        this.lite = lite;
        done = then;
        forgetWords();
        pages.clear();
        pages.addAll(pages(d));
        start = SystemClock.uptimeMillis();
        frozen = -1;
        closing = false;
        setVisibility(pages.isEmpty() ? GONE : VISIBLE);
        if (pages.isEmpty()) {
            finish();
            return;
        }
        invalidate();
    }

    /** Previews and tests: shown at t ms into it (its build-in, a page, a change, its build-out), still. */
    public void showAt(Data d, Theme t, boolean lite, long ms) {
        data = d;
        theme = t == null ? new Theme() : t;
        this.lite = lite;
        forgetWords();
        pages.clear();
        pages.addAll(pages(d));
        frozen = Math.max(0, ms);
        setVisibility(VISIBLE);
        invalidate();
    }

    /** Out as it goes at its end (OUT_MS), now (Back, the board going); then() after. */
    public void close() {
        if (data == null || closing) return;
        closing = true;
        closeAt = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Away at once, then() not run. */
    public void gone() {
        data = null;
        done = null;
        setVisibility(GONE);
    }

    public boolean isOut() {
        return data != null && getVisibility() == VISIBLE;
    }

    private void finish() {
        Runnable d = done;
        done = null;
        data = null;
        setVisibility(GONE);
        if (d != null) d.run();
    }

    /** Pure: from t (still on a page), how long until the bar moves again: its next page's change, or its build-out. */
    static long nextMove(long t, int n) {
        long at = IN_MS + PAGE_MS;
        for (int i = 1; i < n; i++) {
            if (t < at) return at - t;
            at += TURN_MS + PAGE_MS;
        }
        long out = showFor(n) - OUT_MS;
        return Math.max(0L, out - t);
    }

    /** A player's photo has come (LineupPhotos): drawn now. Main thread. */
    public void photoIn() {
        if (data != null) invalidate();
    }

    /** The page it is on at t (and how far through its change in, or 1), -1 before the first / after the last. */
    private int pageAt(long t, float[] turn) {
        long at = t - IN_MS;
        turn[0] = 1f;
        if (at < 0) return 0;
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0) {
                if (at < TURN_MS) {
                    turn[0] = at / (float) TURN_MS;
                    return i;
                }
                at -= TURN_MS;
            }
            if (at < PAGE_MS) {
                turn[1] = at / (float) PAGE_MS;
                return i;
            }
            at -= PAGE_MS;
        }
        turn[1] = 1f;
        return pages.size() - 1;
    }

    private static float span(long t, long a, long b) {
        return Math.max(0f, Math.min(1f, (t - a) / (float) (b - a)));
    }

    private static float easeOut(float x) {
        float y = 1f - x;
        return 1f - y * y * y;
    }

    private static float easeIn(float x) {
        return x * x * x;
    }

    private final float[] turn = new float[2];

    @Override protected void onDraw(Canvas cv) {
        if (data == null || pages.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        long t = frozen >= 0 ? frozen : now - start;
        // The pages made in show(): never made again each frame only to count them.
        long total = showFor(pages.size());
        long outT;
        if (frozen >= 0) outT = t >= total - OUT_MS ? t - (total - OUT_MS) : -1;
        else outT = closing ? now - closeAt : t >= total - OUT_MS ? t - (total - OUT_MS) : -1;
        if (frozen < 0 && outT >= OUT_MS) {
            post(this::finish);
            return;
        }
        k = getHeight() / ((theme.shape == Theme.RIBBON ? TAB_RIBBON + H_RIBBON : TAB + H) + ACCENT + PAD);
        turn[1] = 0f;
        int i = pageAt(Math.min(t, total - OUT_MS), turn);
        float ran = turn[1];
        frame(cv, t, outT, i, turn[0], ran);
        if (frozen < 0) {
            boolean moving = t < IN_MS || turn[0] < 1f || outT >= 0 || closing;
            // Still between its moves: drawn again only at the next one (a photo arriving redraws it at once: photoIn).
            if (moving) postInvalidateOnAnimation();
            else postInvalidateDelayed(Math.max(16L, nextMove(t, pages.size())));
        }
    }

    /** The whole bar at t: built in (or out, outT >= 0), on page i, turn through its change in, ran through its time. */
    private void frame(Canvas cv, long t, long outT, int i, float turn, float ran) {
        float kk = k, h = (theme.shape == Theme.RIBBON ? H_RIBBON : H) * kk, th = (theme.shape == Theme.RIBBON ? TAB_RIBBON : TAB) * kk;
        float x0 = PAD * kk, x1 = getWidth() - PAD * kk, y0 = th + ACCENT * kk, y1 = y0 + h, cx = (x0 + x1) / 2f, half = (x1 - x0) / 2f + 40 * kk;
        float ap, pp, tp, pl, dy;
        if (lite) {
            float a = outT >= 0 ? 1f - span(outT, 0, OUT_MS) : span(t, 0, IN_MS);
            ap = pp = 1f;
            tp = pl = a;
            dy = 0f;
            int saved = cv.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * a));
            bar(cv, x0, y0, x1, y1, h, th, i, turn, ran, 1f, 1f);
            cv.restoreToCount(saved);
            return;
        }
        if (outT >= 0) {
            tp = 1f - easeIn(span(outT, 0, 90));
            pp = 1f - easeIn(span(outT, 50, 200));
            ap = 1f - easeIn(span(outT, 130, 250));
            pl = tp;
            dy = 10 * kk * (1f - pp);
        } else {
            ap = easeOut(span(t, 0, 110));
            pp = easeOut(span(t, 60, 240));
            tp = easeOut(span(t, 150, 300));
            pl = easeOut(span(t, 200, IN_MS));
            dy = 16 * kk * (1f - pp);
        }
        int saved = cv.save();
        cv.translate(0, dy);
        // the accent line first, then the bar opening from the centre behind it
        if (ap > 0f && !theme.light) {
            cv.save();
            cv.clipRect(cx - half * ap, 0, cx + half * ap, getHeight());
            accent(cv, x0, y0, x1, y1, h, i);
            cv.restore();
        }
        if (pp > 0f) {
            cv.save();
            cv.clipRect(cx - half * pp, 0, cx + half * pp, getHeight());
            bar(cv, x0, y0, x1, y1, h, th, i, turn, ran, tp, pl);
            cv.restore();
        }
        cv.restoreToCount(saved);
    }

    private Team teamOf(Page p) {
        return p == null ? null : p.team;
    }

    private TilesBoard.Kit kitOf(Page p) {
        Team t = teamOf(p);
        if (t != null && t.kit != null) return t.kit;
        return data.home != null && data.home.kit != null ? data.home.kit : TilesBoard.orPlain(null, 0, true);
    }

    /** The kit's accent: its second colour where it shows on its body, else its body lighter. */
    static int accentOf(TilesBoard.Kit kit) {
        int b = 0xFF000000 | kit.body, s = 0xFF000000 | kit.second;
        return Worn.distance(b, s) >= Worn.CLASH ? s : CompBug.lighter(b, 0.35f);
    }

    private float lean() {
        return theme.shape == Theme.SLANT ? theme.slant * k : 0f;
    }

    /** A band across the bar from a to b (slanted as the bar is). */
    private Path band(Path p, float a, float b, float y0, float y1) {
        float s = lean();
        p.reset();
        p.moveTo(a + s, y0);
        p.lineTo(b + s, y0);
        p.lineTo(b, y1);
        p.lineTo(a, y1);
        p.close();
        return p;
    }

    private Path outerShape(float x0, float y0, float x1, float y1, float h) {
        outer.reset();
        switch (theme.shape) {
            case Theme.SLANT: {
                float s = lean();
                outer.moveTo(x0 + s, y0);
                outer.lineTo(x1, y0);
                outer.lineTo(x1 - s, y1);
                outer.lineTo(x0, y1);
                outer.close();
                break;
            }
            case Theme.ROUND:
                r.set(x0, y0, x1, y1);
                outer.addRoundRect(r, h / 2f, h / 2f, Path.Direction.CW);
                break;
            default:
                r.set(x0, y0, x1, y1);
                outer.addRoundRect(r, theme.radius * k, theme.radius * k, Path.Direction.CW);
        }
        return outer;
    }

    private void vgrad(Canvas cv, Path p, float t, float b, int top, int foot) {
        // opaque paint: a shader is drawn at the paint's own alpha (the shadow's, before it)
        fill.setColor(0xFF000000);
        fill.setShader(gradient(t, b, top, foot));
        cv.drawPath(p, fill);
        fill.setShader(null);
    }

    /** A gradient from top (at t) to foot (at b), as made for an earlier frame where it is the same (a few kept). */
    private LinearGradient gradient(float t, float b, int top, int foot) {
        for (int i = 0; i < grads.length; i++) {
            if (grads[i] != null && gradAt[i * 2] == t && gradAt[i * 2 + 1] == b && gradInk[i * 2] == top && gradInk[i * 2 + 1] == foot) {
                return grads[i];
            }
        }
        int i = gradNext;
        gradNext = (gradNext + 1) % grads.length;
        grads[i] = new LinearGradient(0, t, 0, b, top, foot, Shader.TileMode.CLAMP);
        gradAt[i * 2] = t;
        gradAt[i * 2 + 1] = b;
        gradInk[i * 2] = top;
        gradInk[i * 2 + 1] = foot;
        return grads[i];
    }

    /** The words kept for the line-ups shown let go (new line-ups: show(), showAt()). */
    private void forgetWords() {
        upperKept.clear();
        initialsKept.clear();
        labelKept.clear();
        subsKept.clear();
        koFor = null;
        koWords = null;
        piecesKit[0] = piecesKit[1] = null;
        piecesMade[0] = piecesMade[1] = null;
    }

    /** s in capitals, worked out once while these line-ups show. */
    private String upper(String s) {
        String u = upperKept.get(s);
        if (u == null) {
            u = s.toUpperCase(Locale.ROOT);
            upperKept.put(s, u);
        }
        return u;
    }

    private void accent(Canvas cv, float x0, float y0, float x1, float y1, float h, int i) {
        Page p = pages.get(Math.min(i, pages.size() - 1));
        fill.setShader(null);
        fill.setColor(accentOf(kitOf(p)));
        float s = lean(), a = x0 + TB * k + 10 * k, b = x1 - END * k - 10 * k;
        if (s == 0) {
            r.set(a, y0 - 4 * k, b, y0);
            cv.drawRoundRect(r, 2 * k, 2 * k, fill);
        } else {
            path.reset();
            path.moveTo(a + s, y0 - 5 * k);
            path.lineTo(b + s, y0 - 5 * k);
            path.lineTo(b + s - 5 * k * s / h, y0);
            path.lineTo(a + s - 5 * k * s / h, y0);
            path.close();
            cv.drawPath(path, fill);
        }
    }

    /** The bar: its tab, its panel, the team block, the players of page i (the one before under the wipe), its end. */
    private void bar(Canvas cv, float x0, float y0, float x1, float y1, float h, float th, int i, float turn, float ran, float words, float players) {
        Page page = pages.get(Math.min(i, pages.size() - 1)), before = i > 0 && turn < 1f ? pages.get(i - 1) : null;
        // the team block changes as the wipe passes it (home to away, the subs)
        Page blockPage = before != null && turn < 0.5f ? before : page;
        tab(cv, x0, y0, h, th, words);
        Path o = outerShape(x0, y0, x1, y1, h);
        // a soft shadow under it
        fill.setShader(null);
        fill.setColor(theme.light ? 0x3308102A : 0x59000000);
        cv.save();
        cv.translate(0, 5 * k);
        cv.drawPath(o, fill);
        cv.restore();
        vgrad(cv, o, y0, y1, theme.groundTop, theme.groundFoot);
        float tb1 = x0 + TB * k, e0 = x1 - END * k;
        cv.save();
        cv.clipPath(o);
        block(cv, blockPage, x0, tb1, y0, y1);
        // the end
        vgrad(cv, band(path, e0, x1 + h, y0, y1), y0, y1, CompBug.lighter(theme.end, 0.06f), CompBug.darker(theme.end, 0.12f));
        // the kit's bar at the block's edge
        fill.setColor(theme.light ? 0xFF000000 | kitOf(blockPage).body : accentOf(kitOf(blockPage)));
        cv.drawPath(band(path, tb1, tb1 + 4 * k, y0, y1), fill);
        cv.restore();
        if (theme.light && theme.shape != Theme.RIBBON) {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(Math.max(1f, k));
            fill.setColor(0xC8FFFFFF);
            cv.drawPath(o, fill);
            fill.setStyle(Paint.Style.FILL);
        }
        // the team block's words, the end's
        int a = Math.round(255 * words);
        if (a > 0) {
            int s = a < 255 ? cv.saveLayerAlpha(x0, y0 - th, x1, y1, a) : -1;
            blockWords(cv, blockPage, x0, y0, y1, h);
            endWords(cv, page, i, x1, y0, y1, h);
            if (s >= 0) cv.restoreToCount(s);
        }
        // the players: their window, the next page behind a slanted wipe in the kit's colour
        float px0 = tb1 + 14 * k + lean() * 0.6f, px1 = e0 - 8 * k;
        if (players <= 0f) return;
        int saved = cv.save();
        cv.clipRect(x0, y0, x0 + TB * k + (x1 - x0 - TB * k) * players, y1);
        int la = players < 1f ? cv.saveLayerAlpha(x0, y0, x1, y1, Math.round(255 * Math.min(1f, players * 1.6f))) : -1;
        if (before == null) {
            players(cv, page, px0, px1, y0, y1, h, ran);
        } else if (lite) {
            int s1 = cv.saveLayerAlpha(x0, y0, x1, y1, Math.round(255 * (1f - turn)));
            players(cv, before, px0, px1, y0, y1, h, 1f);
            cv.restoreToCount(s1);
            int s2 = cv.saveLayerAlpha(x0, y0, x1, y1, Math.round(255 * turn));
            players(cv, page, px0, px1, y0, y1, h, 0f);
            cv.restoreToCount(s2);
        } else {
            float e = easeOut(turn), sl = h * 0.32f, a0 = tb1, a1 = e0;
            float xw = a0 - sl + (a1 - a0 + 2 * sl) * e;
            clip.reset();
            clip.moveTo(xw, y0);
            clip.lineTo(x1 + h, y0);
            clip.lineTo(x1 + h, y1);
            clip.lineTo(xw - sl, y1);
            clip.close();
            cv.save();
            cv.clipPath(clip);
            players(cv, before, px0, px1, y0, y1, h, 1f);
            cv.restore();
            clip.reset();
            clip.moveTo(x0 - h, y0);
            clip.lineTo(xw, y0);
            clip.lineTo(xw - sl, y1);
            clip.lineTo(x0 - h, y1);
            clip.close();
            cv.save();
            cv.clipPath(clip);
            players(cv, page, px0, px1, y0, y1, h, 0f);
            cv.restore();
            // the wipe's own edge in the kit's colour, over the players' window only
            cv.save();
            cv.clipRect(tb1 + 4 * k, y0, e0, y1);
            fill.setColor(accentOf(kitOf(page.team != null ? page : before)));
            path.reset();
            path.moveTo(xw, y0);
            path.lineTo(xw + 12 * k, y0);
            path.lineTo(xw + 12 * k - sl, y1);
            path.lineTo(xw - sl, y1);
            path.close();
            cv.drawPath(path, fill);
            cv.restore();
        }
        if (la >= 0) cv.restoreToCount(la);
        cv.restoreToCount(saved);
    }

    private void tab(Canvas cv, float x0, float y0, float h, float th, float words) {
        float s = lean(), tx0 = x0 + (theme.shape == Theme.ROUND ? h / 2f - 6 * k : 0f), tw = TAB_W * k;
        path.reset();
        if (s != 0) {
            float o = th * s / h;
            path.moveTo(tx0 + s + o, y0 - th);
            path.lineTo(tx0 + tw + s + o, y0 - th);
            path.lineTo(tx0 + tw + s, y0 + 2 * k);
            path.lineTo(tx0 + s, y0 + 2 * k);
            path.close();
        } else {
            float rr = 8 * k;
            r.set(tx0, y0 - th, tx0 + tw, y0 + rr);
            tabRadii[0] = tabRadii[1] = tabRadii[2] = tabRadii[3] = rr;
            tabRadii[4] = tabRadii[5] = tabRadii[6] = tabRadii[7] = 0f;
            path.addRoundRect(r, tabRadii, Path.Direction.CW);
        }
        vgrad(cv, path, y0 - th, y0, CompBug.lighter(theme.tab, 0.06f), CompBug.darker(theme.tab, 0.15f));
        int a = Math.round(255 * words);
        if (a <= 0) return;
        float ty = y0 - th / 2f + k, ix = tx0 + (s != 0 ? s + th * s / h * 0.5f : 0f) + 22 * k;
        float ir = (theme.shape == Theme.RIBBON ? 9 : 10) * k;
        int sv = a < 255 ? cv.saveLayerAlpha(tx0, y0 - th, tx0 + tw + s + th, y0, a) : -1;
        if (data.compIcon != null && !data.compIcon.isRecycled()) {
            fit(cv, data.compIcon, ix - ir, ty - ir, ir * 2);
        } else {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(Math.max(1f, 1.6f * k));
            fill.setColor(0xFFFFFFFF);
            cv.drawCircle(ix, ty, ir * 0.9f, fill);
            fill.setStyle(Paint.Style.FILL);
            cv.drawCircle(ix, ty, ir * 0.35f, fill);
        }
        float x = ix + 18 * k;
        x += words(cv, "LINE-UPS", x, ty, 15 * k, w800, 0xFFFFFFFF, 0.12f, Paint.Align.LEFT) + 10 * k;
        if (data.kickoff != null && !data.kickoff.isEmpty()) {
            if (!data.kickoff.equals(koFor)) {
                koFor = data.kickoff;
                koWords = "·  Kick-off " + koFor;
            }
            words(cv, koWords, x, ty, 15 * k, w600, 0xDCFFFFFF, 0f, Paint.Align.LEFT);
        }
        if (sv >= 0) cv.restoreToCount(sv);
    }

    /** The team block: the side's kit (its body, top lighter, foot darker, its pattern faint over it); the subs': the tab's colour. */
    private void block(Canvas cv, Page p, float a, float b, float y0, float y1) {
        Path sh = band(path, a - 40 * k, b, y0, y1);
        if (p.team == null) {
            vgrad(cv, sh, y0, y1, CompBug.lighter(theme.tab, 0.06f), CompBug.darker(theme.tab, 0.15f));
            return;
        }
        TilesBoard.Kit kit = kitOf(p);
        int body = 0xFF000000 | kit.body;
        vgrad(cv, sh, y0, y1, CompBug.lighter(body, 0.12f), CompBug.darker(body, 0.35f));
        // Tiles' pattern over the block, faint so the words read on it
        float[][] pcs = pieces(kit, a, y0, b, y1);
        if (pcs.length == 0) return;
        cv.save();
        cv.clipPath(sh);
        fill.setColor(BoardColours.mix(0xFF000000 | kit.second, body, 0.62f));
        for (float[] q : pcs) {
            clip.reset();
            clip.moveTo(q[0], q[1]);
            clip.lineTo(q[2], q[3]);
            clip.lineTo(q[4], q[5]);
            clip.lineTo(q[6], q[7]);
            clip.close();
            cv.drawPath(clip, fill);
        }
        cv.restore();
    }

    /** The kits' pattern pieces for the block, kept for the kit and box they were made for (the same frame after frame). */
    private final TilesBoard.Kit[] piecesKit = new TilesBoard.Kit[2];
    private final float[][] piecesBox = new float[2][4];
    private final float[][][] piecesMade = new float[2][][];

    private float[][] pieces(TilesBoard.Kit kit, float a, float t, float b, float y1) {
        for (int i = 0; i < 2; i++) {
            float[] box = piecesBox[i];
            if (piecesKit[i] == kit && piecesMade[i] != null && box[0] == a && box[1] == t && box[2] == b && box[3] == y1) return piecesMade[i];
        }
        // The home side's and the away side's kept side by side (the wipe between their pages draws both).
        int i = piecesKit[0] == null ? 0 : piecesKit[1] == null ? 1 : (piecesTurn ^= 1);
        piecesKit[i] = kit;
        piecesBox[i][0] = a;
        piecesBox[i][1] = t;
        piecesBox[i][2] = b;
        piecesBox[i][3] = y1;
        piecesMade[i] = TilesBoard.pieces(kit, a, t, b, y1);
        return piecesMade[i];
    }

    private int piecesTurn;

    private void blockWords(Canvas cv, Page p, float x0, float y0, float y1, float h) {
        boolean big = theme.shape != Theme.RIBBON;
        float mid = (y0 + y1) / 2f, s = lean();
        float cxb = x0 + s / 2f + (theme.shape == Theme.ROUND ? h / 2f - 20 * k : 0f);
        if (p.team == null) {
            float cs = (big ? 30 : 22) * k;
            crest(cv, data.home, cxb + 34 * k, mid - (big ? 12 : 8) * k, cs);
            crest(cv, data.away, cxb + 58 * k, mid + (big ? 12 : 8) * k, cs);
            words(cv, name("Substitutes"), cxb + 90 * k, mid, (big ? 26 : 21) * k, w900, 0xFFFFFFFF, 0f, Paint.Align.LEFT);
            return;
        }
        Team t = p.team;
        TextInk.Pick ink = TilesBoard.codeInk(kitOf(p));
        int on = TextInk.worst(0xFFFFFFFF, CompBug.lighter(0xFF000000 | t.kit.body, 0.12f), CompBug.darker(0xFF000000 | t.kit.body, 0.35f)) >= 3.0
                ? 0xFFFFFFFF : ink.ink;
        float cs = (big ? 58 : 42) * k;
        crest(cv, t, cxb + 38 * k, mid, cs);
        float nx = cxb + 38 * k + cs / 2f + 16 * k, room = x0 + TB * k - nx - 10 * k;
        float size = fitSize(name(t.name), room, (big ? 28 : 22) * k, w900, 0f);
        words(cv, name(t.name), nx, mid - (big ? 13 : 10) * k, size, w900, on, 0f, Paint.Align.LEFT);
        String form = t.formation.isEmpty() ? "STARTING XI" : big ? t.formation + "  ·  STARTING XI" : t.formation;
        words(cv, form, nx + k, mid + (big ? 17 : 12) * k, fitSize(form, room, (big ? 16 : 13) * k, w700, 0.04f), w700,
                (on & 0x00FFFFFF) | 0xD2000000, 0.04f, Paint.Align.LEFT);
    }

    private void endWords(Canvas cv, Page p, int i, float x1, float y0, float y1, float h) {
        float c = x1 - END * k / 2f - lean() / 4f, mid = (y0 + y1) / 2f;
        boolean big = theme.shape != Theme.RIBBON;
        int ink = theme.endInk;
        if (big) {
            String l = "SUBS";
            if (p.team != null) {
                l = labelKept.get(p.label);
                if (l == null) {
                    l = p.label.split(" · ")[0];
                    labelKept.put(p.label, l);
                }
            }
            words(cv, l, c, mid - 14 * k, 12 * k, w800, (ink & 0x00FFFFFF) | 0xD2000000, 0.12f, Paint.Align.CENTER);
        }
        float dw = 12 * k, ox = c - (pages.size() - 1) * dw / 2f;
        for (int j = 0; j < pages.size(); j++) {
            fill.setColor(j == i ? ink : (ink & 0x00FFFFFF) | 0x64000000);
            cv.drawCircle(ox + j * dw, mid + (big ? 10 : 0) * k, (j == i ? 3.6f : 2.6f) * k, fill);
        }
    }

    private void players(Canvas cv, Page p, float px0, float px1, float y0, float y1, float h, float ran) {
        boolean big = theme.shape != Theme.RIBBON;
        float mid = (y0 + y1) / 2f;
        if (p.team == null) {
            Team[] ts = {data.home, data.away};
            for (int j = 0; j < 2; j++) {
                Team t = ts[j];
                if (t == null) continue;
                float yy = big ? mid - 15 * k + j * 30 * k : mid - 10 * k + j * 20 * k;
                crest(cv, t, px0 + 12 * k, yy, (big ? 22 : 15) * k);
                String nm = upper(t.name);
                float ns = (big ? 14 : 11) * k;
                float w = words(cv, nm, px0 + 30 * k, yy, ns, w800, theme.muted, 0.1f, Paint.Align.LEFT);
                float sx = px0 + 30 * k + w + 18 * k;
                String line = subsKept.get(t);
                if (line == null) {
                    line = subsLine(t);
                    subsKept.put(t, line);
                }
                words(cv, line, sx, yy, fitSize(line, px1 - sx, (big ? 19 : 14) * k, w600, 0f), w600, theme.ink, 0f, Paint.Align.LEFT);
            }
            return;
        }
        TilesBoard.Kit kit = kitOf(p);
        int n = Math.max(1, p.players.size());
        float w = Math.min((px1 - px0) / n, 236 * k);
        for (int j = 0; j < p.players.size(); j++) {
            float sx = px0 + j * w;
            player(cv, p.team, kit, p.players.get(j), sx, w, mid, big);
            if (j > 0) {
                fill.setColor(theme.light ? 0x1E0A1432 : 0x1EFFFFFF);
                cv.drawRect(sx - 4 * k, y0 + 18 * k, sx - 3 * k, y1 - 18 * k, fill);
            }
        }
    }

    private void player(Canvas cv, Team t, TilesBoard.Kit kit, Player p, float sx, float w, float mid, boolean big) {
        float rr = (big ? 30 : 21) * k, cx = sx + rr + 8 * k;
        // the round photo, ringed white; his club's crest in it without one
        int body = 0xFF000000 | kit.body;
        fill.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, mid, rr, fill);
        float in = rr - (big ? 2.2f : 1.6f) * k;
        fill.setColor(body);
        cv.drawCircle(cx, mid, in, fill);
        Bitmap b = p.photo;
        if (b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0) {
            clip.reset();
            clip.addCircle(cx, mid, in, Path.Direction.CW);
            cv.save();
            cv.clipPath(clip);
            fill.setColor(theme.light ? 0xFFDBE0E8 : CompBug.lighter(body, 0.2f));
            cv.drawCircle(cx, mid, in, fill);
            float s = 2 * in / Math.min(b.getWidth(), b.getHeight());
            float bw = b.getWidth() * s, bh = b.getHeight() * s;
            r.set(cx - bw / 2f, mid - in, cx + bw / 2f, mid - in + bh);
            image.setAlpha(255);
            cv.drawBitmap(b, null, r, image);
            cv.restore();
        } else if (t.crest != null && !t.crest.isRecycled()) {
            fit(cv, t.crest, cx - in * 0.68f, mid - in * 0.68f, in * 1.36f);
        } else {
            words(cv, initials(t.name), cx, mid, in * 0.7f, w900, TilesBoard.codeInk(kit).ink, 0f, Paint.Align.CENTER);
        }
        // the shirt number on a tab in the kit at the picture's foot
        if (!p.number.isEmpty()) {
            float nw = (big ? 26 : 20) * k, nl = cx + rr * 0.35f, nt = mid + rr - (big ? 15 : 12) * k, nb = mid + rr + 2 * k;
            r.set(nl, nt, nl + nw, nb);
            fill.setColor(body);
            cv.drawRoundRect(r, 4 * k, 4 * k, fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(Math.max(1f, k));
            fill.setColor(0xC8FFFFFF);
            cv.drawRoundRect(r, 4 * k, 4 * k, fill);
            fill.setStyle(Paint.Style.FILL);
            words(cv, p.number, nl + nw / 2f, (nt + nb) / 2f, (big ? 13 : 10.5f) * k, w800, TilesBoard.codeInk(kit).ink, 0f, Paint.Align.CENTER);
        }
        float tx = cx + rr + (big ? 16 : 12) * k, room = sx + w - tx - 8 * k;
        String nm = name(p.name);
        float chipW = big ? 0f : tw(p.pos, 10.5f * k, w700, 0.08f) + 18 * k + (p.captain ? 22 * k : 0f) + 10 * k;
        float ny = mid - (big ? 11 : 0) * k;
        float fs = fitSize(nm, big ? room - (p.captain ? 22 * k : 0f) : room - chipW, (big ? 25 : 19) * k, w800, 0f);
        float nwid = words(cv, nm, tx, ny, fs, w800, theme.ink, 0f, Paint.Align.LEFT);
        if (p.captain) {
            r.set(tx + nwid + 6 * k, ny - 8 * k, tx + nwid + 22 * k, ny + 8 * k);
            fill.setColor(GOLD);
            cv.drawRoundRect(r, 4 * k, 4 * k, fill);
            words(cv, "C", tx + nwid + 14 * k, ny, 11 * k, w800, OBSIDIAN, 0f, Paint.Align.CENTER);
        }
        if (p.pos.isEmpty()) return;
        // the position on a chip with his line's dot: under the name, or beside it on the slim bar
        float py = big ? mid + 17 * k : mid, px = big ? tx : tx + nwid + (p.captain ? 30 : 10) * k;
        float ps = (big ? 12 : 10.5f) * k, pw = tw(p.pos, ps, w700, 0.08f) + (big ? 22 : 18) * k, ph = (big ? 10 : 8) * k;
        r.set(px, py - ph, px + pw, py + ph);
        fill.setColor(theme.light ? 0x120A1432 : 0x1AFFFFFF);
        cv.drawRoundRect(r, 5 * k, 5 * k, fill);
        fill.setColor(LINE_COLOURS[Math.max(0, Math.min(3, p.line))]);
        cv.drawCircle(px + (big ? 8 : 7) * k, py, 3 * k, fill);
        words(cv, p.pos, px + (big ? 14 : 12) * k, py, ps, w700, theme.light ? 0xFF3A4256 : theme.muted, 0.08f, Paint.Align.LEFT);
    }

    private void crest(Canvas cv, Team t, float cx, float cy, float size) {
        if (t == null) return;
        if (t.crest != null && !t.crest.isRecycled()) {
            fit(cv, t.crest, cx - size / 2f, cy - size / 2f, size);
            return;
        }
        TilesBoard.Kit kit = t.kit != null ? t.kit : TilesBoard.orPlain(null, 0, true);
        fill.setColor(0xFF000000 | kit.body);
        cv.drawCircle(cx, cy, size * 0.42f, fill);
        words(cv, initials(t.name), cx, cy, size * 0.3f, w900, TilesBoard.codeInk(kit).ink, 0f, Paint.Align.CENTER);
    }

    private String initials(String name) {
        if (name == null) return "";
        String i = initialsKept.get(name);
        if (i == null) {
            i = initialsOf(name);
            initialsKept.put(name, i);
        }
        return i;
    }

    /** Pure: a club's initials ("Arsenal" "ARS"). */
    static String initialsOf(String name) {
        if (name == null) return "";
        String n = name.replaceAll("[^\\p{L}]", "");
        return (n.length() > 3 ? n.substring(0, 3) : n).toUpperCase(Locale.ROOT);
    }

    private String name(String s) {
        if (s == null) return "";
        return theme.upper ? upper(s) : s;
    }

    private void fit(Canvas cv, Bitmap b, float x, float y, float size) {
        float s = size / Math.max(b.getWidth(), b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (size - bw) / 2f, y + (size - bh) / 2f, x + (size + bw) / 2f, y + (size + bh) / 2f);
        image.setAlpha(255);
        cv.drawBitmap(b, null, r, image);
    }

    private float tw(String s, float size, Typeface tf, float spacing) {
        text.setTypeface(tf);
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        float w = text.measureText(s == null ? "" : s);
        text.setLetterSpacing(0f);
        return w;
    }

    private float fitSize(String s, float room, float most, Typeface tf, float spacing) {
        float w = tw(s, most, tf, spacing);
        return w <= room || w <= 0 ? most : Math.max(most * 0.55f, most * room / w);
    }

    /** Words about their middle cy, from x (or about it, or to it); their width. */
    private float words(Canvas cv, String s, float x, float cy, float size, Typeface tf, int colour, float spacing, Paint.Align align) {
        if (s == null || s.isEmpty()) return 0f;
        text.setTypeface(tf);
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        text.setColor(colour);
        text.setTextAlign(align);
        text.getFontMetrics(fm);
        cv.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, text);
        float w = text.measureText(s);
        text.setLetterSpacing(0f);
        text.setTextAlign(Paint.Align.LEFT);
        return w;
    }
}
