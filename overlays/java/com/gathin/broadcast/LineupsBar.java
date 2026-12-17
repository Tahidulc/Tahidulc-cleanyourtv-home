package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The pre-match line-ups as one lower-third bar over the picture, for a scoreboard whose Notifications pop up on the screen
 * (the TV's BoardLayer, the phone's ScoreBoard), themed by the board's own look (Theme.of the board's style), the one design
 * for the game being watched and for any other game's line-ups (in that game's competition's colours).
 *
 * A tab above it at the left: the competition's icon, "LINE-UPS · Kick-off 20:00". The team block at the bar's left end in
 * the side's kit (TilesBoard's: its body, its pattern faint): the crest, the name, "4-3-3 · STARTING XI", and under them the
 * page's line (GOALKEEPER · DEFENCE, MIDFIELD, ATTACK, BENCH) with the side's pages' dots. Then the page's players, four or
 * five across, as a broadcast's line-up: each his photo's head and shoulders on a soft tile in his kit, standing on the
 * bar's foot and rising a little over its top, and beside it his shirt number in a bold box (a gold C for the captain), his
 * surname in capitals and his position under it. A player whose photo has not come (or who has none) is a clean silhouette
 * in the kit with his number on its chest, never the crest; a photo arriving later (LineupPhotos) is drawn at once. No
 * loading or time bar.
 *
 * Each side's pages: its eleven by line, five at most to a page (the keeper with the defence when they fit), PAGE_MS each;
 * then its bench, six at most to a page in cards a little smaller, BENCH_MS each; the home side, then the away side. The
 * next page's players slide in from the right as the ones before slide out to the left (TURN_MS), the team block's words
 * cross-fading; the bar builds in in IN_MS and out in OUT_MS; with lighter motion everything only fades. Every page is laid
 * out once before it is drawn (prepare), so a frame only draws: no measuring, no new objects. Drawn, not built of views.
 */
public final class LineupsBar extends View {
    /** Where ESPN's line-up rows keep each field (the apps' Espn.P_*: the same in both, checked by their tests). */
    public static final int P_NUMBER = 0, P_NAME = 1, P_POSITION = 2, P_STARTER = 3, P_PLACE = 4, P_SHORT = 5, P_ID = 11;
    /** Where FotMob's line-up rows (the apps' FotMob.lineupRows) keep each field: the side ("1" home), shirt, name, id, captain ("1"). */
    public static final int FM_HOME = 0, FM_NUMBER = 1, FM_NAME = 2, FM_ID = 3, FM_CAPTAIN = 4;
    /** A page of starters' time, a page of the bench's, a page change, the build in and out. */
    public static final long PAGE_MS = 4_000L, BENCH_MS = 3_500L, TURN_MS = 380L, IN_MS = 380L, OUT_MS = 250L;
    /** The most players on a page of starters, and on a page of the bench (its cards a little smaller). */
    public static final int PER_PAGE = 5, BENCH_PER_PAGE = 6;
    /** The lines a player plays in (his position's dot, the page's line). */
    public static final int GK = 0, DEF = 1, MID = 2, ATT = 3;
    static final String[] LINE_WORDS = {"GOALKEEPER", "DEFENCE", "MIDFIELD", "ATTACK"};
    static final int[] LINE_COLOURS = {0xFFF2C230, 0xFF4D8DFF, 0xFF19C96A, 0xFFFF5468};
    static final int GOLD = 0xFFF2C230, OBSIDIAN = 0xFF12141B;

    public static final class Player {
        /** name: as the line-ups show it (his short name); fullName: as the feed gives it, for the photo's look-up; club: his side's. */
        public String number = "", name = "", pos = "", espnId = "", fullName = "", club = "";
        /** His FotMob id, when FotMob's line-up rows were matched to him (LineupsBar.fotmob); set off the main thread. */
        public volatile String fotmobId = "";
        public int line = MID;
        public volatile boolean captain;
        public volatile Bitmap photo;
        /** His flag, and whether his photo is a whole cut-out (the launcher's sources: LineupSources), not a tile. */
        public volatile Bitmap flag;
        public volatile boolean cutout;
    }

    public static final class Team {
        public String name = "", formation = "";
        public TilesBoard.Kit kit;
        public Bitmap crest;
        /** The starters by line: the keeper, the defence, each line of the midfield, the attack (each right to left). */
        public final List<List<Player>> lines = new ArrayList<>();
        public final List<Player> subs = new ArrayList<>();
    }

    /** FotMob's line-up rows for a game (FM_*), read off the main thread; empty or null for none. */
    public interface Rows {
        List<String[]> get();
    }

    public static final class Data {
        public Team home = new Team(), away = new Team();
        /** "20:00" (or "" for none). */
        public String kickoff = "";
        public Bitmap compIcon;
        /** Another game's competition (ESPN's slug), for its own colours; "" for the game being watched. */
        public String compSlug = "";
        /** Where FotMob's rows for the game come from (the players' FotMob ids and the captains), or null. */
        public Rows fotmob;
        volatile boolean fotmobAsked;
    }

    /** A page: some of a side's players (a line or two of its eleven, or some of its bench), its line's words, its place among the side's pages. */
    static final class Page {
        Team team;
        final List<Player> players = new ArrayList<>();
        String label = "";
        long ms = PAGE_MS;
        boolean bench;
        int of, count;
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
        CompBug.Kind stack = StackedLooks.of(s);
        if (stack != null && stack != CompBug.Kind.CYBER_GLASS) {
            // the other stacked boards: their dark ground, the header's colour on the tab
            StackedLooks.Pop p = StackedLooks.pop(stack);
            int head = StackedLooks.head(watched, slug, name);
            t.key = p.key;
            t.radius = p.radius;
            t.groundTop = BoardColours.mix(p.top, head, 0.1f);
            t.groundFoot = p.foot;
            t.tab = head;
            t.end = BoardColours.mix(head, p.foot, 0.5f);
            t.upper = true;
            return t;
        }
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
            case "CYBER_GLASS": {
                int head = KitBoards.skyColour(watched, slug, name);
                t.key = "cyber_glass";
                t.radius = 12f;
                t.groundTop = BoardColours.mix(CyberGlass.BASE_TOP, head, 0.14f);
                t.groundFoot = CyberGlass.BASE_FOOT;
                t.tab = head;
                t.end = BoardColours.mix(head, CyberGlass.BASE_FOOT, 0.5f);
                t.upper = true;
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
     * Pure: the colour a side's players are shown in today (opaque), else fallback: the body of the kit its board gave it
     * (TilesBoard.choose: the kit ESPN's line-ups name for the game, its "away" one included, else the clash rule's), never
     * a guess of our own. The line-ups' cards, silhouettes and poster all take it from here.
     */
    public static int wornColour(Team t, int fallback) {
        return t == null || t.kit == null ? fallback : 0xFF000000 | t.kit.body;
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

    /**
     * Pure: the pages, side by side (the home side, then the away side): its eleven by line, the rows of a line together,
     * PER_PAGE at most to a page (a line too long for one split evenly), neighbours that fit on one page put together (the
     * keeper with a back four); then its bench, BENCH_PER_PAGE at most to a page (split evenly).
     */
    static List<Page> pages(Data d) {
        List<Page> out = new ArrayList<>();
        if (d == null) return out;
        for (Team t : new Team[]{d.home, d.away}) {
            if (t == null || t.lines.isEmpty()) continue;
            List<List<Player>> groups = new ArrayList<>();
            List<Integer> kinds = new ArrayList<>();
            for (List<Player> row : t.lines) {
                if (row.isEmpty()) continue;
                int kind = kindOf(row);
                if (!kinds.isEmpty() && kinds.get(kinds.size() - 1) == kind) groups.get(groups.size() - 1).addAll(row);
                else {
                    groups.add(new ArrayList<>(row));
                    kinds.add(kind);
                }
            }
            List<List<Player>> chunks = new ArrayList<>();
            List<Integer> masks = new ArrayList<>();
            for (int g = 0; g < groups.size(); g++) {
                for (List<Player> c : even(groups.get(g), PER_PAGE)) {
                    chunks.add(c);
                    masks.add(1 << kinds.get(g));
                }
            }
            for (int i = 0; i + 1 < chunks.size(); ) {
                if (chunks.get(i).size() + chunks.get(i + 1).size() <= PER_PAGE) {
                    chunks.get(i).addAll(chunks.remove(i + 1));
                    masks.set(i, masks.get(i) | masks.remove(i + 1));
                } else {
                    i++;
                }
            }
            List<Page> side = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++) {
                Page p = new Page();
                p.team = t;
                p.players.addAll(chunks.get(i));
                StringBuilder b = new StringBuilder();
                for (int l = GK; l <= ATT; l++) {
                    if ((masks.get(i) & (1 << l)) == 0) continue;
                    if (b.length() > 0) b.append(" · ");
                    b.append(LINE_WORDS[l]);
                }
                p.label = b.toString();
                side.add(p);
            }
            for (List<Player> c : even(t.subs, BENCH_PER_PAGE)) {
                Page p = new Page();
                p.team = t;
                p.players.addAll(c);
                p.label = "BENCH";
                p.ms = BENCH_MS;
                p.bench = true;
                side.add(p);
            }
            for (int i = 0; i < side.size(); i++) {
                side.get(i).of = i;
                side.get(i).count = side.size();
            }
            out.addAll(side);
        }
        return out;
    }

    /** Pure: the line a row of the eleven plays in: as most of it plays (the first of those as many). */
    static int kindOf(List<Player> row) {
        int[] n = new int[4];
        for (Player p : row) n[Math.max(GK, Math.min(ATT, p.line))]++;
        int best = Math.max(GK, Math.min(ATT, row.get(0).line));
        for (int l = GK; l <= ATT; l++) if (n[l] > n[best]) best = l;
        return best;
    }

    /** Pure: players in pages of most at most, as even as they go (9 by 6: 5 and 4). */
    static List<List<Player>> even(List<Player> all, int most) {
        List<List<Player>> out = new ArrayList<>();
        int n = all == null ? 0 : all.size();
        if (n == 0) return out;
        int pages = (n + most - 1) / most, base = n / pages, extra = n % pages, at = 0;
        for (int i = 0; i < pages; i++) {
            int m = base + (i < extra ? 1 : 0);
            out.add(new ArrayList<>(all.subList(at, at + m)));
            at += m;
        }
        return out;
    }

    /** Pure: the pages as words, for tests: "Northfield: 1 2 5 6 3 | GOALKEEPER · DEFENCE" ..., "Northfield: 12 13 | BENCH". */
    public static List<String> describe(Data d) {
        List<String> out = new ArrayList<>();
        for (Page p : pages(d)) {
            StringBuilder b = new StringBuilder(p.team.name).append(":");
            for (Player pl : p.players) b.append(' ').append(pl.number);
            out.add(b.append(" | ").append(p.label).toString());
        }
        return out;
    }

    /** Pure: each page's time. */
    static long[] times(List<Page> pages) {
        long[] ms = new long[pages.size()];
        for (int i = 0; i < ms.length; i++) ms[i] = pages.get(i).ms;
        return ms;
    }

    /** Pure: how long the line-ups are up: in, every page, the changes between, out. */
    public static long showFor(Data d) {
        return showFor(times(pages(d)));
    }

    /** Pure: how long the line-ups are up for pages of these times. */
    static long showFor(long[] ms) {
        if (ms == null || ms.length == 0) return 0;
        long all = IN_MS + (ms.length - 1) * TURN_MS + OUT_MS;
        for (long m : ms) all += m;
        return all;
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

    // ---- FotMob's rows (pure) ----------------------------------------------------------------------------------------------

    /**
     * Pure: FotMob's line-up rows (FM_*) matched to the line-ups' players, each side's own: by his shirt number when his
     * name agrees, else by his name (the same player by PlayerFaces.sameName, without accents), else by his surname alone,
     * each only when one row has it. A matched player gets his FotMob id (his photo by id) and FotMob's captain's mark.
     * Returns how many were matched.
     */
    public static int fotmob(Data d, List<String[]> rows) {
        if (d == null || rows == null || rows.isEmpty()) return 0;
        int n = 0;
        for (int s = 0; s < 2; s++) {
            Team t = s == 0 ? d.home : d.away;
            if (t == null) continue;
            List<String[]> side = new ArrayList<>();
            for (String[] r : rows) if (r != null && (s == 0) == "1".equals(at(r, FM_HOME).trim())) side.add(r);
            List<Player> all = new ArrayList<>();
            for (List<Player> line : t.lines) all.addAll(line);
            all.addAll(t.subs);
            for (Player p : all) {
                String[] r = row(p, side);
                if (r == null) continue;
                String id = at(r, FM_ID).trim();
                if (!id.isEmpty() && !"0".equals(id)) p.fotmobId = id;
                p.captain = "1".equals(at(r, FM_CAPTAIN).trim());
                n++;
            }
        }
        return n;
    }

    /** Pure: a player's row among his side's (FM_*): by shirt and name, else by name, else by surname; null for none. */
    static String[] row(Player p, List<String[]> side) {
        String full = p.fullName.isEmpty() ? p.name : p.fullName;
        String[] byNumber = null;
        int numbers = 0;
        if (!p.number.trim().isEmpty()) {
            for (String[] r : side) {
                if (p.number.trim().equals(at(r, FM_NUMBER).trim())) {
                    byNumber = r;
                    numbers++;
                }
            }
        }
        if (numbers == 1 && alike(p, at(byNumber, FM_NAME))) return byNumber;
        String[] hit = null;
        int hits = 0;
        for (String[] r : side) {
            if (PlayerFaces.sameName(full, at(r, FM_NAME))) {
                hit = r;
                hits++;
            }
        }
        if (hits == 1) return hit;
        String last = PlayerFaces.lastWord(p.name.isEmpty() ? full : p.name);
        if (last.isEmpty()) return null;
        hit = null;
        hits = 0;
        for (String[] r : side) {
            if (last.equals(PlayerFaces.lastWord(at(r, FM_NAME)))) {
                hit = r;
                hits++;
            }
        }
        return hits == 1 ? hit : null;
    }

    /** Pure: a row's name is this player's: the same player, or his surname (or the scores' name for him) in it. */
    static boolean alike(Player p, String name) {
        String full = p.fullName.isEmpty() ? p.name : p.fullName;
        if (PlayerFaces.sameName(full, name)) return true;
        String plain = " " + PlayerFaces.plain(name) + " ";
        String a = PlayerFaces.lastWord(full), b = PlayerFaces.lastWord(p.name);
        return !a.isEmpty() && plain.contains(" " + a + " ") || !b.isEmpty() && plain.contains(" " + b + " ");
    }

    /**
     * The players' photos for these line-ups (LineupPhotos: by id and by name, a few at a time at background priority,
     * kept), never waited for: each is put on its player as it comes and onPhoto run on the main thread (the line-ups redrawn).
     */
    public static void photos(Context c, Data d, Runnable onPhoto) {
        LineupPhotos.fill(c, d, LineupPhotos.NETWORK, null, onPhoto);
    }

    /** A player's headshot by his id (his feed's, else found by name once known; a generic user agent, kept); null for none. */
    public static Bitmap headshot(Context c, String espnId) {
        if (PlayerFaces.espnUrl(espnId) == null) return null;
        String url = PlayerFaces.resolve(PlayerFaces.NET, PlayerFaces.store(c), System.currentTimeMillis(), null, null, espnId, null);
        return url.isEmpty() ? null : PlayerFaces.picture(c, url, LineupPhotos.PX);
    }

    // ---- the size and the place (pure) -------------------------------------------------------------------------------------

    /**
     * Design pixels (at 1080 lines): the bar's width, the room round it (its shadow), the tab over it and its width, the
     * accent line, the bar's height, how far a photo rises over its top, the team block, the end, a card's most room across,
     * a bench card's size against a starter's, a tile's width against its height.
     */
    static final float BW = 1600f, PAD = 14f, TAB = 32f, TAB_W = 384f, ACCENT = 6f, H = 150f, RISE = 10f, TB = 316f, END = 16f,
            CARD = 262f, BENCH_SCALE = 0.84f, TILE_ASPECT = 0.70f;
    /** The bar before this design: 92 high, each photo a round 60 across (the bar is to be about 1.6 times it, the photos about twice). */
    static final float BEFORE_H = 92f, BEFORE = 60f;

    /** Its size {w, h} on a picture frameW by frameH (the same for every look): 1628 by 202 at 1080 lines, inside the safe area. */
    public static int[] size(int frameW, int frameH, Theme t) {
        float k = frameH / 1080f;
        float bw = Math.max(1f, Math.min(BW * k, frameW * (1f - 2 * PopUps.SAFE) - 2 * PAD * k));
        return new int[]{Math.round(bw + 2 * PAD * k), Math.round((TAB + ACCENT + H + PAD) * k)};
    }

    /** Pure: the design's scale in a view h high (as size made it). */
    static float kOf(int h) {
        return Math.max(0.01f, h / (TAB + ACCENT + H + PAD));
    }

    /** Pure: the bar itself {l, t, r, b} in a view w by h (the tab, the rising photos and the shadow round it). */
    static RectF barOf(int w, int h) {
        float k = kOf(h);
        return new RectF(PAD * k, (TAB + ACCENT) * k, w - PAD * k, (TAB + ACCENT + H) * k);
    }

    /**
     * Pure: where the line-ups go, {left, top}, on a screen sw by sh with the board at (bl, bt), bw by bh: across the middle,
     * inside the 5 % safe area, clear of the board, above or below it; toward the top or the foot of the room there as the
     * family put the pop-ups (kept: PopUps' places). Only when there is no such room does it go to the screen's edge, and
     * only when there is none at all over the board.
     */
    public static int[] at(String kept, int sw, int sh, int bl, int bt, int bw, int bh, int pw, int ph) {
        boolean boardTop = PopUps.boardAtTop(bt, bh, sh), board = bw > 0 && bh > 0;
        String place = PopUps.place(kept, boardTop);
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), g = Math.max(1, Math.round(sh * 0.012f));
        int x = pw >= sw - 2 * mx ? (sw - pw) / 2 : Math.max(mx, Math.min(sw - mx - pw, (sw - pw) / 2));
        int[] above = {my, board ? bt - g : sh - my}, below = {board ? bt + bh + g : my, sh - my};
        boolean wantAbove;
        switch (place) {
            case PopUps.ABOVE: case PopUps.BANNER: case PopUps.TOP_LEFT: case PopUps.TOP_RIGHT: wantAbove = true; break;
            case PopUps.UNDER: case PopUps.LOWER_THIRD: case PopUps.BOTTOM_LEFT: case PopUps.BOTTOM_RIGHT: wantAbove = false; break;
            default: wantAbove = !boardTop;
        }
        if (!board) wantAbove = false;
        boolean fitsAbove = above[1] - above[0] >= ph, fitsBelow = below[1] - below[0] >= ph;
        int[] span;
        if (fitsAbove && fitsBelow) span = wantAbove ? above : below;
        else if (fitsAbove) span = above;
        else if (fitsBelow) span = below;
        else {
            // no room inside the safe area: out to the screen's edge on the board's other side, else over it
            int[] a = {0, board ? bt - g : sh}, b = {board ? bt + bh + g : 0, sh};
            span = a[1] - a[0] >= ph ? a : b[1] - b[0] >= ph ? b : new int[]{0, sh};
        }
        boolean top;
        switch (place) {
            case PopUps.BANNER: case PopUps.TOP_LEFT: case PopUps.TOP_RIGHT: case PopUps.UNDER: top = true; break;
            case PopUps.LOWER_THIRD: case PopUps.BOTTOM_LEFT: case PopUps.BOTTOM_RIGHT: case PopUps.ABOVE: top = false; break;
            default: top = span == below;
        }
        int y = span[1] - span[0] >= ph ? (top ? span[0] : span[1] - ph) : (sh - ph) / 2;
        return new int[]{x, y};
    }

    // ---- the view ------------------------------------------------------------------------------------------------------------

    /** One player's card as drawn, worked out once for the view's size (prepare): nothing is measured or made in a frame. */
    static final class Card {
        Player p;
        boolean bench, sep;
        final RectF tile = new RectF(), num = new RectF(), cap = new RectF(), nameBox = new RectF();
        final Path tilePath = new Path(), shirt = new Path(), collar = new Path();
        LinearGradient shade;
        /** The photo's paint, made when its photo comes (never in a frame after). */
        Bitmap shaderOf;
        final Paint photo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final Matrix fit = new Matrix();
        int body, head, edge, shirtInk, numInk, numEdge, dot;
        float headX, headY, headR, chestY, chestSize, textX, nameY, nameSize, numSize, posY, posSize, sepX, scale;
        String name = "", number = "", pos = "";
    }

    /** A page's team block: its side's ground (shared by the side's pages) and its words. */
    static final class Block {
        Team team;
        LinearGradient shade;
        float[][] pieces;
        int pieceColour, ink, soft, edge;
        String name = "", form = "", label = "";
        float nameSize, formSize, labelSize, crestX, crestY, crestS, textX, nameY, formY, lineY, lineX0, lineX1, labelX, labelY, dotsX;
        int dot, dots;
    }

    /** One page as drawn. */
    static final class Laid {
        Page page;
        Block block;
        final List<Card> cards = new ArrayList<>();
    }

    private Data data;
    private Theme theme = new Theme();
    private final List<Page> pages = new ArrayList<>();
    private long[] ms = new long[0];
    private final List<Laid> laid = new ArrayList<>();
    private int laidW = -1, laidH = -1;
    private boolean lite;
    private Runnable done;
    /** When it was shown (uptime), or a frozen time into it (previews, tests: >= 0). */
    private long start, frozen = -1;
    private boolean closing;
    private long closeAt;
    private float k = 1f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final RectF r = new RectF();
    /** The bar's parts made once for the view's size: its shape, its ground, the block's and the end's bands, the tab. */
    private final Path outer = new Path(), tabPath = new Path(), blockPath = new Path(), endPath = new Path(), edgePath = new Path(),
            accentPath = new Path();
    private LinearGradient groundShade, tabShade, endShade;
    private float x0, x1, y0, y1, tb1, e0, px0, px1, lean, tabIconX, tabY, tabIconR, tabWordsX, tabKoX, tabSize;
    private String koWords = "";
    private final Typeface heavy, bold;
    private static Typeface condensed8, condensed7;

    public LineupsBar(Context c) {
        super(c);
        Typeface w900 = Outfit.at(c, 900), w700 = Outfit.at(c, 700);
        synchronized (LineupsBar.class) {
            if (condensed8 == null) condensed8 = font(c, "broadcast/fonts/BarlowCondensed-800.ttf", w900);
            if (condensed7 == null) condensed7 = font(c, "broadcast/fonts/BarlowCondensed-700.ttf", w700);
        }
        heavy = condensed8;
        bold = condensed7;
        line.setStyle(Paint.Style.STROKE);
        setWillNotDraw(false);
    }

    private static Typeface font(Context c, String path, Typeface or) {
        try {
            return Typeface.createFromAsset(c.getAssets(), path);
        } catch (RuntimeException e) {
            return or;
        }
    }

    /** In with these line-ups in this look, page after page; then() once it has gone (by itself, or closed). lite: fades only. */
    public void show(Data d, Theme t, boolean lite, Runnable then) {
        set(d, t, lite);
        done = then;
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
        set(d, t, lite);
        frozen = Math.max(0, ms);
        setVisibility(VISIBLE);
        invalidate();
    }

    private void set(Data d, Theme t, boolean lite) {
        data = d;
        theme = t == null ? new Theme() : t;
        this.lite = lite;
        pages.clear();
        pages.addAll(pages(d));
        ms = times(pages);
        laid.clear();
        laidW = laidH = -1;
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
        laid.clear();
        setVisibility(GONE);
    }

    public boolean isOut() {
        return data != null && getVisibility() == VISIBLE;
    }

    private void finish() {
        Runnable d = done;
        done = null;
        data = null;
        laid.clear();
        setVisibility(GONE);
        if (d != null) d.run();
    }

    /** Pure: from t (still on a page), how long until it moves again: its next page's change, or its build-out. */
    static long nextMove(long t, long[] ms) {
        if (ms == null || ms.length == 0) return 0L;
        long at = IN_MS + ms[0];
        for (int i = 1; i < ms.length; i++) {
            if (t < at) return at - t;
            at += TURN_MS + ms[i];
        }
        long out = showFor(ms) - OUT_MS;
        return Math.max(0L, out - t);
    }

    /** A player's photo (or a captain's mark) has come (LineupPhotos): drawn now. Main thread. */
    public void photoIn() {
        if (data != null) invalidate();
    }

    /** The page it is on at t, and how far through its change in (turn[0]; 1 when still). */
    private int pageAt(long t, float[] turn) {
        long at = t - IN_MS;
        turn[0] = 1f;
        if (at < 0) return 0;
        for (int i = 0; i < ms.length; i++) {
            if (i > 0) {
                if (at < TURN_MS) {
                    turn[0] = at / (float) TURN_MS;
                    return i;
                }
                at -= TURN_MS;
            }
            if (at < ms[i]) return i;
            at -= ms[i];
        }
        return ms.length - 1;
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

    private static float easeInOut(float x) {
        return x < 0.5f ? 4f * x * x * x : 1f - (float) Math.pow(-2f * x + 2f, 3) / 2f;
    }

    private final float[] turn = new float[1];

    @Override protected void onDraw(Canvas cv) {
        if (data == null || pages.isEmpty() || getWidth() <= 0 || getHeight() <= 0) return;
        long now = SystemClock.uptimeMillis();
        long t = frozen >= 0 ? frozen : now - start;
        long total = showFor(ms);
        long outT;
        if (frozen >= 0) outT = t >= total - OUT_MS ? t - (total - OUT_MS) : -1;
        else outT = closing ? now - closeAt : t >= total - OUT_MS ? t - (total - OUT_MS) : -1;
        if (frozen < 0 && outT >= OUT_MS) {
            post(this::finish);
            return;
        }
        // every page laid out once, before the first is drawn: a page change only moves what is made
        prepare();
        int i = pageAt(Math.min(t, total - OUT_MS), turn);
        frame(cv, t, outT, i, turn[0]);
        if (frozen < 0) {
            boolean moving = t < IN_MS || turn[0] < 1f || outT >= 0 || closing;
            // Still between its moves: drawn again only at the next one (a photo arriving redraws it at once: photoIn).
            if (moving) postInvalidateOnAnimation();
            else postInvalidateDelayed(Math.max(16L, nextMove(t, ms)));
        }
    }

    /** The whole bar at t: built in (or out, outT >= 0), on page i, turn through its change in. */
    private void frame(Canvas cv, long t, long outT, int i, float turn) {
        float cx = (x0 + x1) / 2f, half = (x1 - x0) / 2f + 40 * k;
        if (lite) {
            float a = outT >= 0 ? 1f - span(outT, 0, OUT_MS) : span(t, 0, IN_MS);
            int saved = cv.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * a));
            bar(cv, i, turn, 1f, 1f);
            cv.restoreToCount(saved);
            return;
        }
        float ap, pp, tp, pl, dy;
        if (outT >= 0) {
            tp = 1f - easeIn(span(outT, 0, 90));
            pp = 1f - easeIn(span(outT, 50, 200));
            ap = 1f - easeIn(span(outT, 130, 250));
            pl = tp;
            dy = 10 * k * (1f - pp);
        } else {
            ap = easeOut(span(t, 0, 110));
            pp = easeOut(span(t, 60, 240));
            tp = easeOut(span(t, 150, 300));
            pl = easeOut(span(t, 200, IN_MS));
            dy = 16 * k * (1f - pp);
        }
        int saved = cv.save();
        cv.translate(0, dy);
        // the accent line first, then the bar opening from the centre behind it
        if (ap > 0f && !theme.light) {
            cv.save();
            cv.clipRect(cx - half * ap, 0, cx + half * ap, getHeight());
            fill.setShader(null);
            fill.setColor(accentOf(kitOf(laid.get(Math.min(i, laid.size() - 1)).block.team)));
            cv.drawPath(accentPath, fill);
            cv.restore();
        }
        if (pp > 0f) {
            cv.save();
            cv.clipRect(cx - half * pp, 0, cx + half * pp, getHeight());
            bar(cv, i, turn, tp, pl);
            cv.restore();
        }
        cv.restoreToCount(saved);
    }

    /** The bar: its tab, its ground, the team block (the one before cross-fading out), its end, the players of page i. */
    private void bar(Canvas cv, int i, float turn, float words, float players) {
        Laid now = laid.get(Math.min(i, laid.size() - 1)), before = i > 0 && turn < 1f ? laid.get(i - 1) : null;
        tab(cv, words);
        // a soft shadow under it, its ground
        fill.setShader(null);
        fill.setColor(theme.light ? 0x3308102A : 0x59000000);
        cv.save();
        cv.translate(0, 5 * k);
        cv.drawPath(outer, fill);
        cv.restore();
        fill.setColor(0xFF000000);
        fill.setShader(groundShade);
        cv.drawPath(outer, fill);
        fill.setShader(null);
        cv.save();
        cv.clipPath(outer);
        boolean otherSide = before != null && before.block.team != now.block.team;
        if (otherSide) {
            ground(cv, before.block);
            int a = cv.saveLayerAlpha(x0 - 40 * k, y0, tb1 + 6 * k + lean, y1, Math.round(255 * turn));
            ground(cv, now.block);
            cv.restoreToCount(a);
        } else {
            ground(cv, now.block);
        }
        fill.setColor(0xFF000000);
        fill.setShader(endShade);
        cv.drawPath(endPath, fill);
        fill.setShader(null);
        cv.restore();
        if (theme.light) {
            line.setStrokeWidth(Math.max(1f, k));
            line.setColor(0xC8FFFFFF);
            cv.drawPath(outer, line);
        }
        // the team block's words: the page before's fading out, then this one's fading in (only the page's line and dots
        // when the side stays the same)
        int wa = Math.round(255 * words);
        if (wa > 0) {
            int s = wa < 255 ? cv.saveLayerAlpha(x0, 0, tb1 + lean, y1, wa) : -1;
            if (before == null) {
                blockWords(cv, now.block, true, true);
            } else {
                boolean whole = before.block.team != now.block.team;
                if (!whole) blockWords(cv, now.block, true, false);
                float out = Math.max(0f, 1f - 2f * turn), in = Math.max(0f, 2f * turn - 1f);
                if (out > 0f) {
                    int a = cv.saveLayerAlpha(x0, 0, tb1 + lean, y1, Math.round(255 * out));
                    blockWords(cv, before.block, whole, true);
                    cv.restoreToCount(a);
                }
                if (in > 0f) {
                    int b = cv.saveLayerAlpha(x0, 0, tb1 + lean, y1, Math.round(255 * in));
                    blockWords(cv, now.block, whole, true);
                    cv.restoreToCount(b);
                }
            }
            if (s >= 0) cv.restoreToCount(s);
        }
        if (players <= 0f) return;
        // the players' window (the photos rising over the bar's top), revealed from the block outward as it builds in
        int saved = cv.save();
        float reveal = tb1 + (x1 - tb1) * players;
        cv.clipRect(tb1 + 4 * k, 0, Math.min(reveal, e0), y1);
        int la = players < 1f ? cv.saveLayerAlpha(tb1, 0, x1, y1, Math.round(255 * Math.min(1f, players * 1.6f))) : -1;
        if (before == null) {
            cards(cv, now);
        } else if (lite) {
            int s1 = cv.saveLayerAlpha(tb1, 0, x1, y1, Math.round(255 * (1f - turn)));
            cards(cv, before);
            cv.restoreToCount(s1);
            int s2 = cv.saveLayerAlpha(tb1, 0, x1, y1, Math.round(255 * turn));
            cards(cv, now);
            cv.restoreToCount(s2);
        } else {
            // the page before slides out to the left as this one slides in from the right
            float e = easeInOut(turn), w = px1 - px0 + 24 * k;
            cv.save();
            cv.translate(-e * w, 0);
            cards(cv, before);
            cv.restore();
            cv.save();
            cv.translate((1f - e) * w, 0);
            cards(cv, now);
            cv.restore();
        }
        if (la >= 0) cv.restoreToCount(la);
        cv.restoreToCount(saved);
    }

    /** A team block's ground: the side's kit (its body, top lighter, foot darker), its pattern faint over it, its edge. */
    private void ground(Canvas cv, Block b) {
        fill.setColor(0xFF000000);
        fill.setShader(b.shade);
        cv.drawPath(blockPath, fill);
        fill.setShader(null);
        if (b.pieces != null && b.pieces.length > 0) {
            cv.save();
            cv.clipPath(blockPath);
            fill.setColor(b.pieceColour);
            for (float[] q : b.pieces) {
                // a piece is four corners: drawn as two triangles' worth of path, without a new path per frame
                accentScratch.rewind();
                accentScratch.moveTo(q[0], q[1]);
                accentScratch.lineTo(q[2], q[3]);
                accentScratch.lineTo(q[4], q[5]);
                accentScratch.lineTo(q[6], q[7]);
                accentScratch.close();
                cv.drawPath(accentScratch, fill);
            }
            cv.restore();
        }
        fill.setColor(b.edge);
        cv.drawPath(edgePath, fill);
    }

    private final Path accentScratch = new Path();

    /** The tab over the bar's left end: the competition's icon, LINE-UPS, the kick-off. */
    private void tab(Canvas cv, float words) {
        fill.setColor(0xFF000000);
        fill.setShader(tabShade);
        cv.drawPath(tabPath, fill);
        fill.setShader(null);
        int a = Math.round(255 * words);
        if (a <= 0) return;
        int ink = TextInk.pick(theme.tab).ink;
        int sv = a < 255 ? cv.saveLayerAlpha(x0, 0, x0 + TAB_W * k + lean + TAB * k, y0, a) : -1;
        if (data.compIcon != null && !data.compIcon.isRecycled()) {
            fit(cv, data.compIcon, tabIconX - tabIconR, tabY - tabIconR, tabIconR * 2);
        } else {
            line.setStrokeWidth(Math.max(1f, 1.6f * k));
            line.setColor(ink);
            cv.drawCircle(tabIconX, tabY, tabIconR * 0.9f, line);
            fill.setColor(ink);
            cv.drawCircle(tabIconX, tabY, tabIconR * 0.35f, fill);
        }
        words(cv, "LINE-UPS", tabWordsX, tabY, tabSize, heavy, ink, 0.12f, Paint.Align.LEFT);
        if (!koWords.isEmpty()) words(cv, koWords, tabKoX, tabY, tabSize, bold, (ink & 0x00FFFFFF) | 0xDC000000, 0.04f, Paint.Align.LEFT);
        if (sv >= 0) cv.restoreToCount(sv);
    }

    /** A team block's words: the crest, the name, the formation, the page's line and the side's pages' dots. */
    private void blockWords(Canvas cv, Block b, boolean side, boolean page) {
        if (side) {
            crest(cv, b.team, b.crestX, b.crestY, b.crestS);
            words(cv, b.name, b.textX, b.nameY, b.nameSize, heavy, b.ink, 0.01f, Paint.Align.LEFT);
            words(cv, b.form, b.textX + k, b.formY, b.formSize, bold, b.soft, 0.06f, Paint.Align.LEFT);
            fill.setColor((b.ink & 0x00FFFFFF) | 0x40000000);
            cv.drawRect(b.lineX0, b.lineY, b.lineX1, b.lineY + Math.max(1f, 1.5f * k), fill);
        }
        if (!page) return;
        words(cv, b.label, b.labelX, b.labelY, b.labelSize, heavy, b.ink, 0.14f, Paint.Align.LEFT);
        float gap = 12 * k;
        for (int j = 0; j < b.dots; j++) {
            fill.setColor(j == b.dot ? b.ink : (b.ink & 0x00FFFFFF) | 0x64000000);
            cv.drawCircle(b.dotsX + j * gap, b.labelY, (j == b.dot ? 3.8f : 2.8f) * k, fill);
        }
    }

    /** A page's players. */
    private void cards(Canvas cv, Laid L) {
        for (int j = 0; j < L.cards.size(); j++) card(cv, L.cards.get(j));
    }

    /** A player's card: his tile (his photo, else his silhouette), his number's box, the captain's mark, his name, his position. */
    private void card(Canvas cv, Card c) {
        if (c.sep) {
            fill.setColor(theme.light ? 0x1E0A1432 : 0x1EFFFFFF);
            cv.drawRect(c.sepX, y0 + 20 * k, c.sepX + Math.max(1f, k), y1 - 20 * k, fill);
        }
        fill.setColor(0xFF000000);
        fill.setShader(c.shade);
        cv.drawPath(c.tilePath, fill);
        fill.setShader(null);
        Bitmap b = c.p.photo;
        boolean photo = usable(b);
        if (photo) {
            if (c.shaderOf != b) shade(c, b);
            cv.drawPath(c.tilePath, c.photo);
        } else {
            fill.setColor(c.head);
            cv.drawCircle(c.headX, c.headY, c.headR, fill);
            fill.setColor(c.body);
            cv.drawPath(c.shirt, fill);
            line.setStrokeWidth(Math.max(1f, c.tile.height() * 0.022f));
            line.setColor(c.edge);
            cv.drawPath(c.collar, line);
            if (!c.number.isEmpty()) words(cv, c.number, c.tile.centerX(), c.chestY, c.chestSize, heavy, c.shirtInk, 0f, Paint.Align.CENTER);
        }
        // the number's bold box
        if (!c.number.isEmpty()) {
            float rr = 4 * k * c.scale;
            fill.setColor(c.body);
            cv.drawRoundRect(c.num, rr, rr, fill);
            line.setStrokeWidth(Math.max(1f, 1.5f * k));
            line.setColor(c.numEdge);
            cv.drawRoundRect(c.num, rr, rr, line);
            words(cv, c.number, c.num.centerX(), c.num.centerY(), c.numSize, heavy, c.numInk, 0f, Paint.Align.CENTER);
        }
        if (c.p.captain) {
            float rr = 4 * k * c.scale;
            fill.setColor(GOLD);
            cv.drawRoundRect(c.cap, rr, rr, fill);
            words(cv, "C", c.cap.centerX(), c.cap.centerY(), c.cap.height() * 0.78f, heavy, OBSIDIAN, 0f, Paint.Align.CENTER);
        }
        words(cv, c.name, c.textX, c.nameY, c.nameSize, heavy, theme.ink, 0.01f, Paint.Align.LEFT);
        if (!c.pos.isEmpty()) {
            fill.setColor(c.dot);
            cv.drawCircle(c.textX + 4 * k * c.scale, c.posY, 3 * k * c.scale, fill);
            words(cv, c.pos, c.textX + 12 * k * c.scale, c.posY, c.posSize, bold, theme.light ? 0xFF3A4256 : theme.muted, 0.1f, Paint.Align.LEFT);
        }
    }

    /** The photo's paint for a card: the picture over its tile, as high as it (its middle; cut from its top when it is narrower). */
    private void shade(Card c, Bitmap b) {
        c.shaderOf = b;
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        float bw = b.getWidth(), bh = b.getHeight(), tw = c.tile.width(), th = c.tile.height();
        c.fit.reset();
        if (bw / bh >= tw / th) {
            float sc = th / bh;
            c.fit.setScale(sc, sc);
            c.fit.postTranslate(c.tile.centerX() - bw * sc / 2f, c.tile.top);
        } else {
            float sc = tw / bw;
            c.fit.setScale(sc, sc);
            c.fit.postTranslate(c.tile.left, c.tile.top);
        }
        s.setLocalMatrix(c.fit);
        c.photo.setShader(s);
    }

    private static boolean usable(Bitmap b) {
        return b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0;
    }

    // ---- laid out once -------------------------------------------------------------------------------------------------------

    /** Every page and the bar's parts worked out for the view's size (once; again only if its size changes). */
    private void prepare() {
        int w = getWidth(), h = getHeight();
        if (laidW == w && laidH == h && laid.size() == pages.size()) return;
        laidW = w;
        laidH = h;
        k = kOf(h);
        RectF bar = barOf(w, h);
        x0 = bar.left;
        x1 = bar.right;
        y0 = bar.top;
        y1 = bar.bottom;
        lean = theme.shape == Theme.SLANT ? Math.min(theme.slant, 22f) * k : 0f;
        tb1 = x0 + TB * k;
        e0 = x1 - END * k;
        px0 = tb1 + 16 * k + lean * 0.6f;
        px1 = e0 - 8 * k;
        outerShape();
        groundShade = new LinearGradient(0, y0, 0, y1, theme.groundTop, theme.groundFoot, Shader.TileMode.CLAMP);
        band(blockPath, x0 - 40 * k, tb1, y0, y1);
        band(edgePath, tb1, tb1 + 4 * k, y0, y1);
        band(endPath, e0, x1 + H * k, y0, y1);
        endShade = new LinearGradient(0, y0, 0, y1, CompBug.lighter(theme.end, 0.06f), CompBug.darker(theme.end, 0.12f), Shader.TileMode.CLAMP);
        accentShape();
        tabShape();
        laid.clear();
        Map<Team, Block> sides = new IdentityHashMap<>();
        for (Page p : pages) laid.add(lay(p, sides));
    }

    /** A band across the bar from a to b, slanted as the bar is. */
    private void band(Path p, float a, float b, float top, float bottom) {
        p.reset();
        p.moveTo(a + lean, top);
        p.lineTo(b + lean, top);
        p.lineTo(b, bottom);
        p.lineTo(a, bottom);
        p.close();
    }

    private void outerShape() {
        outer.reset();
        switch (theme.shape) {
            case Theme.SLANT:
                outer.moveTo(x0 + lean, y0);
                outer.lineTo(x1, y0);
                outer.lineTo(x1 - lean, y1);
                outer.lineTo(x0, y1);
                outer.close();
                break;
            case Theme.ROUND: {
                float rr = 28 * k;
                r.set(x0, y0, x1, y1);
                outer.addRoundRect(r, rr, rr, Path.Direction.CW);
                break;
            }
            default: {
                float rr = Math.max(2f, Math.min(theme.radius, 14f)) * k;
                r.set(x0, y0, x1, y1);
                outer.addRoundRect(r, rr, rr, Path.Direction.CW);
            }
        }
    }

    /** The accent line in the kit's colour along the top of the players' part of the bar. */
    private void accentShape() {
        float a = tb1 + 10 * k, b = e0 - 10 * k;
        accentPath.reset();
        if (lean == 0) {
            r.set(a, y0 - 4 * k, b, y0);
            accentPath.addRoundRect(r, 2 * k, 2 * k, Path.Direction.CW);
        } else {
            float hh = y1 - y0, d = 5 * k * lean / hh;
            accentPath.moveTo(a + lean + d, y0 - 5 * k);
            accentPath.lineTo(b + lean + d, y0 - 5 * k);
            accentPath.lineTo(b + lean, y0);
            accentPath.lineTo(a + lean, y0);
            accentPath.close();
        }
    }

    /** The tab over the bar's left end, in the board's colour: its shape and where its words go. */
    private void tabShape() {
        float th = TAB * k, hh = y1 - y0;
        float tx0 = x0 + (theme.shape == Theme.ROUND ? 22 * k : 0f), tw = TAB_W * k;
        tabPath.reset();
        if (lean != 0) {
            float o = th * lean / hh;
            tabPath.moveTo(tx0 + lean + o, y0 - th);
            tabPath.lineTo(tx0 + tw + lean + o, y0 - th);
            tabPath.lineTo(tx0 + tw + lean, y0 + 2 * k);
            tabPath.lineTo(tx0 + lean, y0 + 2 * k);
            tabPath.close();
        } else {
            float rr = 8 * k;
            float[] radii = {rr, rr, rr, rr, 0f, 0f, 0f, 0f};
            r.set(tx0, y0 - th, tx0 + tw, y0 + rr);
            tabPath.addRoundRect(r, radii, Path.Direction.CW);
        }
        tabShade = new LinearGradient(0, y0 - th, 0, y0, CompBug.lighter(theme.tab, 0.06f), CompBug.darker(theme.tab, 0.15f), Shader.TileMode.CLAMP);
        tabY = y0 - th / 2f + k;
        tabIconR = 10 * k;
        tabIconX = tx0 + (lean != 0 ? lean + th * lean / hh * 0.5f : 0f) + 22 * k;
        tabSize = 17 * k;
        tabWordsX = tabIconX + 18 * k;
        tabKoX = tabWordsX + tw("LINE-UPS", tabSize, heavy, 0.12f) + 10 * k;
        koWords = data.kickoff == null || data.kickoff.isEmpty() ? "" : "·  Kick-off " + data.kickoff;
    }

    /** One page laid out: its team block and its cards, four or five across (the bench's six, a little smaller). */
    private Laid lay(Page p, Map<Team, Block> sides) {
        Laid L = new Laid();
        L.page = p;
        L.block = block(p, sides);
        TilesBoard.Kit kit = kitOf(p.team);
        int n = p.players.size();
        float sc = p.bench ? BENCH_SCALE : 1f;
        // a bench card's tile and words smaller, its room across the same: more of them fit, their names whole
        float cw = Math.min((px1 - px0) / Math.max(1, n), CARD * k);
        for (int j = 0; j < n; j++) L.cards.add(card(p.players.get(j), kit, px0 + j * cw, cw, sc, p.bench, j > 0));
        return L;
    }

    /** A page's team block: the side's ground (made once for the side), its words for this page. */
    private Block block(Page p, Map<Team, Block> sides) {
        Team t = p.team;
        Block side = sides.get(t);
        Block b = new Block();
        b.team = t;
        TilesBoard.Kit kit = kitOf(t);
        int body = 0xFF000000 | kit.body;
        if (side != null) {
            b.shade = side.shade;
            b.pieces = side.pieces;
            b.pieceColour = side.pieceColour;
            b.edge = side.edge;
            b.ink = side.ink;
            b.soft = side.soft;
            b.name = side.name;
            b.nameSize = side.nameSize;
            b.form = side.form;
            b.formSize = side.formSize;
        } else {
            b.shade = new LinearGradient(0, y0, 0, y1, CompBug.lighter(body, 0.12f), CompBug.darker(body, 0.35f), Shader.TileMode.CLAMP);
            b.pieces = TilesBoard.pieces(kit, x0, y0, tb1, y1);
            b.pieceColour = BoardColours.mix(0xFF000000 | kit.second, body, 0.62f);
            b.edge = theme.light ? body : accentOf(kit);
            b.ink = TextInk.worst(0xFFFFFFFF, CompBug.lighter(body, 0.12f), CompBug.darker(body, 0.35f)) >= 3.0 ? 0xFFFFFFFF : TilesBoard.codeInk(kit).ink;
            b.soft = (b.ink & 0x00FFFFFF) | 0xD2000000;
        }
        float mid = (y0 + y1) / 2f, cxb = x0 + lean / 2f + (theme.shape == Theme.ROUND ? 10 * k : 0f);
        b.crestS = 62 * k;
        b.crestX = cxb + 20 * k + b.crestS / 2f;
        b.crestY = mid - 24 * k;
        b.textX = b.crestX + b.crestS / 2f + 14 * k;
        float room = tb1 - 14 * k - b.textX;
        if (side == null) {
            b.name = t.name.toUpperCase(Locale.ROOT);
            b.nameSize = fitSize(b.name, room, 30 * k, heavy, 0.01f);
            b.name = ellipsize(b.name, room, b.nameSize, heavy, 0.01f);
            b.form = t.formation.isEmpty() ? "STARTING XI" : t.formation + "  ·  STARTING XI";
            b.formSize = fitSize(b.form, room, 17 * k, bold, 0.06f);
            sides.put(t, b);
        }
        b.nameY = mid - 38 * k;
        b.formY = mid - 10 * k;
        b.lineX0 = cxb + 20 * k;
        b.lineX1 = tb1 - 16 * k;
        b.lineY = mid + 18 * k;
        b.dots = p.count;
        b.dot = p.of;
        b.labelX = b.lineX0;
        b.labelY = mid + 44 * k;
        b.dotsX = b.lineX1 - (b.dots - 1) * 12 * k;
        float labelRoom = b.dotsX - 16 * k - b.labelX;
        b.label = p.label;
        b.labelSize = fitSize(b.label, labelRoom, 17 * k, heavy, 0.14f);
        b.label = ellipsize(b.label, labelRoom, b.labelSize, heavy, 0.14f);
        return b;
    }

    /** A player's card at left, cw across, scaled sc (a bench card's smaller): his tile, his silhouette, his words' places. */
    private Card card(Player p, TilesBoard.Kit kit, float left, float cw, float sc, boolean bench, boolean sep) {
        Card c = new Card();
        c.p = p;
        c.bench = bench;
        c.sep = sep;
        c.sepX = left - 2 * k;
        c.scale = sc;
        c.number = p.number == null ? "" : p.number.trim();
        // the tile: standing on the bar's foot, rising a little over its top (a bench card's no higher than the bar)
        float th = (H + RISE) * k * sc, tw = th * TILE_ASPECT;
        if (tw > cw * 0.5f) {
            tw = cw * 0.5f;
            th = tw / TILE_ASPECT;
        }
        float l = left + 6 * k;
        c.tile.set(l, y1 - th, l + tw, y1);
        float rr = Math.max(3f, 8 * k * sc);
        c.tilePath.reset();
        c.tilePath.addRoundRect(c.tile, new float[]{rr, rr, rr, rr, 0f, 0f, 0f, 0f}, Path.Direction.CW);
        c.body = 0xFF000000 | kit.body;
        boolean lightKit = BoardColours.luminance(c.body) > 0.45;
        int top = lightKit ? BoardColours.mix(c.body, 0xFF2A3452, 0.62f) : BoardColours.mix(c.body, 0xFFFFFFFF, 0.72f);
        int foot = lightKit ? BoardColours.mix(c.body, 0xFF0E1322, 0.84f) : BoardColours.mix(c.body, 0xFFFFFFFF, 0.34f);
        c.shade = new LinearGradient(0, c.tile.top, 0, c.tile.bottom, top, foot, Shader.TileMode.CLAMP);
        c.head = lightKit ? BoardColours.mix(top, 0xFFFFFFFF, 0.38f) : BoardColours.mix(c.body, 0xFF0B1020, 0.5f);
        int second = 0xFF000000 | kit.second;
        c.edge = Worn.distance(c.body, second) >= Worn.CLASH ? second : lightKit ? 0x66000000 : 0x8CFFFFFF;
        c.shirtInk = TextInk.pick(c.body).ink;
        // the silhouette: a head, and shoulders in the kit with a collar in its second colour, the number on its chest
        float t = c.tile.top, b = c.tile.bottom, cx = c.tile.centerX(), tl = c.tile.left, tr = c.tile.right;
        c.headX = cx;
        c.headY = t + th * 0.31f;
        c.headR = th * 0.16f;
        c.shirt.reset();
        c.shirt.moveTo(tl + tw * 0.05f, b);
        c.shirt.lineTo(tl + tw * 0.05f, t + th * 0.78f);
        c.shirt.cubicTo(tl + tw * 0.05f, t + th * 0.64f, tl + tw * 0.17f, t + th * 0.56f, tl + tw * 0.36f, t + th * 0.55f);
        c.shirt.lineTo(tr - tw * 0.36f, t + th * 0.55f);
        c.shirt.cubicTo(tr - tw * 0.17f, t + th * 0.56f, tr - tw * 0.05f, t + th * 0.64f, tr - tw * 0.05f, t + th * 0.78f);
        c.shirt.lineTo(tr - tw * 0.05f, b);
        c.shirt.close();
        c.collar.reset();
        c.collar.moveTo(cx - tw * 0.12f, t + th * 0.55f);
        c.collar.lineTo(cx, t + th * 0.64f);
        c.collar.lineTo(cx + tw * 0.12f, t + th * 0.55f);
        c.chestY = t + th * 0.79f;
        c.chestSize = th * 0.2f;
        // beside it: the number's box (and the captain's mark), the surname in capitals, the position under it
        float mid = (y0 + y1) / 2f, s = k * sc;
        c.textX = c.tile.right + 12 * s;
        float room = left + cw - 8 * k - c.textX;
        c.numSize = 25 * s;
        float nb = 36 * s, nw = Math.max(nb, tw(c.number, c.numSize, heavy, 0f) + 14 * s);
        c.num.set(c.textX, mid - 50 * s, c.textX + nw, mid - 50 * s + nb);
        c.cap.set(c.num.right + 7 * s, c.num.top + 5 * s, c.num.right + 7 * s + 26 * s, c.num.bottom - 5 * s);
        c.numInk = TextInk.pick(c.body).ink;
        c.numEdge = lightKit ? 0x8C0B1020 : 0xE6FFFFFF;
        c.name = (p.name == null ? "" : surname(p.name)).toUpperCase(Locale.ROOT);
        float most = 30 * s;
        c.nameSize = fitSize(c.name, room, most, heavy, 0.01f, 0.74f);
        c.name = ellipsize(c.name, room, c.nameSize, heavy, 0.01f);
        c.nameY = mid + 9 * s;
        float nwid = tw(c.name, c.nameSize, heavy, 0.01f);
        c.nameBox.set(c.textX, c.nameY - c.nameSize * 0.36f, c.textX + nwid, c.nameY + c.nameSize * 0.36f);
        c.pos = p.pos == null ? "" : p.pos.toUpperCase(Locale.ROOT);
        c.posSize = 16 * s;
        c.posY = mid + 40 * s;
        c.dot = LINE_COLOURS[Math.max(0, Math.min(3, p.line))];
        return c;
    }

    /** Pure: a short name's surname as the bar shows it ("K. Haddad": "Haddad"; "Vini Jr.": as it is). */
    static String surname(String name) {
        String n = name == null ? "" : name.trim();
        int dot = n.indexOf(". ");
        if (dot > 0 && dot <= 2) return n.substring(dot + 2).trim();
        return n;
    }

    // ---- drawn -------------------------------------------------------------------------------------------------------------

    private TilesBoard.Kit kitOf(Team t) {
        if (t != null && t.kit != null) return t.kit;
        return TilesBoard.orPlain(null, 0, t == null || data == null || t == data.home);
    }

    /** The kit's accent: its second colour where it shows on its body, else its body lighter. */
    static int accentOf(TilesBoard.Kit kit) {
        int b = 0xFF000000 | kit.body, s = 0xFF000000 | kit.second;
        return Worn.distance(b, s) >= Worn.CLASH ? s : CompBug.lighter(b, 0.35f);
    }

    private void crest(Canvas cv, Team t, float cx, float cy, float size) {
        if (t == null) return;
        if (t.crest != null && !t.crest.isRecycled()) {
            fit(cv, t.crest, cx - size / 2f, cy - size / 2f, size);
            return;
        }
        TilesBoard.Kit kit = kitOf(t);
        fill.setColor(0xFF000000 | kit.body);
        cv.drawCircle(cx, cy, size * 0.45f, fill);
        line.setStrokeWidth(Math.max(1f, 1.5f * k));
        line.setColor(0xCCFFFFFF);
        cv.drawCircle(cx, cy, size * 0.45f, line);
        words(cv, initialsKept(t), cx, cy, size * 0.32f, heavy, TilesBoard.codeInk(kit).ink, 0f, Paint.Align.CENTER);
    }

    private final Map<Team, String> initials = new IdentityHashMap<>();

    private String initialsKept(Team t) {
        String s = initials.get(t);
        if (s == null) {
            s = initialsOf(t.name);
            initials.put(t, s);
        }
        return s;
    }

    /** Pure: a club's initials ("Arsenal" "ARS"). */
    static String initialsOf(String name) {
        if (name == null) return "";
        String n = name.replaceAll("[^\\p{L}]", "");
        return (n.length() > 3 ? n.substring(0, 3) : n).toUpperCase(Locale.ROOT);
    }

    private void fit(Canvas cv, Bitmap b, float x, float y, float size) {
        float s = size / Math.max(b.getWidth(), b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(x + (size - bw) / 2f, y + (size - bh) / 2f, x + (size + bw) / 2f, y + (size + bh) / 2f);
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
        return fitSize(s, room, most, tf, spacing, 0.55f);
    }

    /** The size s fits room at: most, else smaller, least times most at the smallest (ellipsize what is still too long). */
    private float fitSize(String s, float room, float most, Typeface tf, float spacing, float least) {
        float w = tw(s, most, tf, spacing);
        // a little under the room: a font's widths do not grow quite in step with its size
        return w <= room || w <= 0 ? most : Math.max(most * least, most * room / w * 0.97f);
    }

    /** s cut with an ellipsis to fit room at size (only a very long name: most fit by fitSize). */
    private String ellipsize(String s, float room, float size, Typeface tf, float spacing) {
        if (s == null || s.isEmpty() || tw(s, size, tf, spacing) <= room) return s == null ? "" : s;
        String cut = s;
        while (cut.length() > 1 && tw(cut + "…", size, tf, spacing) > room) cut = cut.substring(0, cut.length() - 1).trim();
        return cut + "…";
    }

    /** Words about their middle cy, from x (or about it, or to it). */
    private void words(Canvas cv, String s, float x, float cy, float size, Typeface tf, int colour, float spacing, Paint.Align align) {
        if (s == null || s.isEmpty()) return;
        text.setTypeface(tf);
        text.setTextSize(size);
        text.setLetterSpacing(spacing);
        text.setColor(colour);
        text.setTextAlign(align);
        text.getFontMetrics(fm);
        cv.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, text);
        text.setLetterSpacing(0f);
        text.setTextAlign(Paint.Align.LEFT);
    }

    // ---- tests and previews --------------------------------------------------------------------------------------------------

    /** The tiles of page i's cards as laid out for its size now (tests), in the page's order. */
    public List<RectF> tilesOf(int i) {
        prepare();
        List<RectF> out = new ArrayList<>();
        if (i < 0 || i >= laid.size()) return out;
        for (Card c : laid.get(i).cards) out.add(new RectF(c.tile));
        return out;
    }

    /** Where page i's names are drawn (tests). */
    List<RectF> namesOf(int i) {
        prepare();
        List<RectF> out = new ArrayList<>();
        if (i < 0 || i >= laid.size()) return out;
        for (Card c : laid.get(i).cards) out.add(new RectF(c.nameBox));
        return out;
    }

    /** Page i's names as drawn, and their sizes (tests). */
    List<String> shownNames(int i) {
        prepare();
        List<String> out = new ArrayList<>();
        if (i < 0 || i >= laid.size()) return out;
        for (Card c : laid.get(i).cards) out.add(c.name);
        return out;
    }

    float[] nameSizes(int i) {
        prepare();
        if (i < 0 || i >= laid.size()) return new float[0];
        List<Card> cs = laid.get(i).cards;
        float[] out = new float[cs.size()];
        for (int j = 0; j < out.length; j++) out[j] = cs.get(j).nameSize;
        return out;
    }

    /** The players' window {l, r} and the bar's scale (tests). */
    float[] window() {
        prepare();
        return new float[]{px0, px1, k};
    }
}
