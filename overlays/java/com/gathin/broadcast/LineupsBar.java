package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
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
 * The pre-match line-ups over the picture, for a scoreboard whose Notifications pop up on the screen (the TV's BoardLayer,
 * the phone's ScoreBoard), as a classic sports broadcast's line-up graphic: one wide panel in the board's own colours
 * (Theme.of the board's look), the same design for the game being watched and for any other game's line-ups.
 *
 * A side's page: a header in the side's kit with its crest, its name in capitals and its formation, the "LINE-UPS" tab at
 * its right in the board's colour (the competition's icon, the kick-off, the pages' dots); under it the eleven as the
 * formation's rows on a faint pitch (the attack at the top, the keeper at the foot), each player a card: his photo's head
 * and shoulders on a soft tile in his kit's colours, his shirt number in a bold box, a gold C for the captain, his surname
 * in capitals on a bar under it; and the side's bench along the foot in a slim strip, each with a small photo. A player
 * whose photo has not come (or who has none) is a clean silhouette in the kit with his number on its chest, never the
 * crest; a photo arriving later (LineupPhotos) is drawn at once. The last page is both benches, side by side.
 *
 * Three pages: the home side, the away side, the benches. A side's page is up as long as its two pages were before (its
 * keeper and defence, then its midfield and attack: 2 PAGE_MS and a TURN_MS), the benches PAGE_MS, so the whole is up as
 * long as before. The next page slides in from the right as the one before slides out (TURN_MS); the panel opens from its
 * middle in IN_MS and closes in OUT_MS; with lighter motion everything only fades. Every page is laid out once before it
 * is drawn (prepare), so a frame only draws: no measuring, no new objects. No loading or time bar.
 */
public final class LineupsBar extends View {
    /** Where ESPN's line-up rows keep each field (the apps' Espn.P_*: the same in both, checked by their tests). */
    public static final int P_NUMBER = 0, P_NAME = 1, P_POSITION = 2, P_STARTER = 3, P_PLACE = 4, P_SHORT = 5, P_ID = 11;
    /** Where FotMob's line-up rows (the apps' FotMob.lineupRows) keep each field: the side ("1" home), shirt, name, id, captain ("1"). */
    public static final int FM_HOME = 0, FM_NUMBER = 1, FM_NAME = 2, FM_ID = 3, FM_CAPTAIN = 4;
    /** A page's time (a side's page is up for two of them and a change), a page change, the build in and out. */
    public static final long PAGE_MS = 5_000L, TURN_MS = 380L, IN_MS = 380L, OUT_MS = 250L;
    /** The lines a player plays in. */
    public static final int GK = 0, DEF = 1, MID = 2, ATT = 3;
    static final int GOLD = 0xFFF2C230, OBSIDIAN = 0xFF12141B;

    public static final class Player {
        /** name: as the line-ups show it (his short name); fullName: as the feed gives it, for the photo's look-up; club: his side's. */
        public String number = "", name = "", pos = "", espnId = "", fullName = "", club = "";
        /** His FotMob id, when FotMob's line-up rows were matched to him (LineupsBar.fotmob); set off the main thread. */
        public volatile String fotmobId = "";
        public int line = MID;
        public volatile boolean captain;
        public volatile Bitmap photo;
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

    /** A page: a side's eleven with its bench, or both benches (team null). */
    static final class Page {
        Team team;
        final List<Player> players = new ArrayList<>();
        String label = "";
        long ms = PAGE_MS;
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

    /** Pure: the pages: each side's eleven (up as long as its two pages were), then both benches (when there are any). */
    static List<Page> pages(Data d) {
        List<Page> out = new ArrayList<>();
        if (d == null) return out;
        for (Team t : new Team[]{d.home, d.away}) {
            if (t == null || t.lines.isEmpty()) continue;
            Page p = new Page();
            p.team = t;
            p.label = "STARTING XI";
            for (List<Player> line : t.lines) p.players.addAll(line);
            p.ms = 2 * PAGE_MS + TURN_MS;
            out.add(p);
        }
        boolean subs = d.home != null && !d.home.subs.isEmpty() || d.away != null && !d.away.subs.isEmpty();
        if (subs) {
            Page p = new Page();
            p.label = "SUBSTITUTES";
            out.add(p);
        }
        return out;
    }

    /** Pure: the pages as words, for tests: "Northfield: 1 2 5 6 3 7 4 8 10 9 11 | STARTING XI" ..., the benches' "SUBS". */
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
     * Design pixels (at 1080 lines): the panel; the room round it (its shadow); its header and the kit's stripe under it;
     * the margins; the bench strip; the biggest tile, a name bar and how far it hangs under its tile; the tab; the gap
     * between rows; the most room a player takes across a row.
     */
    static final float PW = 1560f, PH = 780f, PAD = 14f, HEAD = 66f, STRIPE = 5f, SIDE = 18f, GAP = 8f, BENCH = 56f,
            TILE_MAX = 124f, NAME_H = 26f, NAME_DROP = 12f, TAB_W = 430f, ROW_GAP = 4f, SPREAD = 290f, LABEL_W = 112f;
    /** The photo before this design: a round 60 across at 1080 lines (the tiles are to be about twice it). */
    static final float BEFORE = 60f;
    /** The panel opening from its middle (the rest of IN_MS: its contents rising into place). */
    static final long OPEN_MS = 220L;

    /** Pure: the scale of the design (1 at 1080 lines) on a picture frameW by frameH: inside its safe area both ways. */
    static float scale(int frameW, int frameH) {
        float k = frameH / 1080f;
        float wide = frameW * (1f - 2 * PopUps.SAFE) / (PW + 2 * PAD), tall = frameH * (1f - 2 * PopUps.SAFE) / (PH + 2 * PAD);
        return Math.max(0.05f, Math.min(k, Math.min(wide, tall)));
    }

    /** Its size {w, h} on a picture frameW by frameH (the same for every look): 1588 by 808 at 1080 lines, inside the safe area. */
    public static int[] size(int frameW, int frameH, Theme t) {
        float k = scale(frameW, frameH);
        return new int[]{Math.round((PW + 2 * PAD) * k), Math.round((PH + 2 * PAD) * k)};
    }

    /** Pure: the design's scale in a view w by h (as size made it). */
    static float kOf(int w, int h) {
        return Math.max(0.01f, Math.min(w / (PW + 2 * PAD), h / (PH + 2 * PAD)));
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

    /** Pure: the panel {l, t, r, b} in a view of scale k. */
    static RectF panel(float k) {
        return new RectF(PAD * k, PAD * k, (PAD + PW) * k, (PAD + PH) * k);
    }

    /** Pure: the pitch under a side's header, in a view of scale k. */
    static RectF pitch(float k) {
        return new RectF((PAD + SIDE) * k, (PAD + HEAD + STRIPE + GAP) * k, (PAD + PW - SIDE) * k, (PAD + PH - BENCH - 2 * GAP) * k);
    }

    /** Pure: a side's bench strip along the panel's foot, in a view of scale k. */
    static RectF strip(float k) {
        return new RectF((PAD + SIDE) * k, (PAD + PH - GAP - BENCH) * k, (PAD + PW - SIDE) * k, (PAD + PH - GAP) * k);
    }

    /**
     * Pure: each starter's tile on his side's page, {l, t, r, b} in a view of scale k, as t.lines run (the keeper first):
     * the formation's rows up the pitch (the keeper at the foot, the attack at the top), each row's players across it
     * (right to left as the side plays: its right back on the right as it attacks up the screen), each tile as big as its
     * row lets it be, TILE_MAX at most.
     */
    public static List<RectF> eleven(Team t, float k) {
        List<RectF> out = new ArrayList<>();
        int n = t == null ? 0 : t.lines.size();
        if (n == 0) return out;
        RectF p = pitch(k);
        float rowH = p.height() / n;
        float cardH = Math.min(rowH - ROW_GAP * k, (TILE_MAX + NAME_DROP) * k);
        float th = cardH - NAME_DROP * k, tw = th * LineupPhotos.ASPECT;
        for (int r = 0; r < n; r++) {
            List<Player> line = t.lines.get(r);
            int band = n - 1 - r;
            float top = p.top + band * rowH + (rowH - cardH) / 2f;
            int m = line.size();
            float s = spread(p.width(), m, k);
            for (int j = 0; j < m; j++) {
                float cx = p.centerX() + ((m - 1 - j) - (m - 1) / 2f) * s;
                out.add(new RectF(cx - tw / 2f, top, cx + tw / 2f, top + th));
            }
        }
        return out;
    }

    /** Pure: the room each of m players has across a row width wide. */
    static float spread(float width, int m, float k) {
        return Math.min(width / Math.max(1, m), SPREAD * k);
    }

    /** Pure: a side's subs' small tiles in its bench strip, in a view of scale k: after the strip's label, evenly across. */
    static List<RectF> bench(Team t, float k) {
        List<RectF> out = new ArrayList<>();
        int n = t == null ? 0 : t.subs.size();
        if (n == 0) return out;
        RectF s = strip(k);
        float x0 = s.left + LABEL_W * k, w = Math.min(210 * k, (s.right - 10 * k - x0) / n);
        float th = s.height() - 12 * k, tw = th * LineupPhotos.ASPECT;
        for (int i = 0; i < n; i++) out.add(new RectF(x0 + i * w, s.top + 6 * k, x0 + i * w + tw, s.top + 6 * k + th));
        return out;
    }

    /** Pure: the room each sub has in a strip, in a view of scale k. */
    static float benchItem(Team t, float k) {
        int n = t == null ? 0 : t.subs.size();
        RectF s = strip(k);
        float x0 = s.left + LABEL_W * k;
        return n == 0 ? 0f : Math.min(210 * k, (s.right - 10 * k - x0) / n);
    }

    /** Pure: the benches' page's two columns (home, away), in a view of scale k. */
    static RectF[] columns(float k) {
        float l = (PAD + SIDE) * k, r = (PAD + PW - SIDE) * k, t = (PAD + HEAD + STRIPE + GAP) * k, b = (PAD + PH - GAP) * k;
        float half = (r - l - 24 * k) / 2f;
        return new RectF[]{new RectF(l, t, l + half, b), new RectF(r - half, t, r, b)};
    }

    /** The benches' column's header's height. */
    static final float COLUMN_HEAD = 48f;

    /** Pure: how many tiles across a bench of n has on the benches' page. */
    static int across(int n) {
        return n <= 8 ? 4 : n <= 10 ? 5 : 6;
    }

    /** Pure: a side's subs' tiles on the benches' page (column 0 home, 1 away), in a view of scale k. */
    static List<RectF> benchTiles(Team t, int column, float k) {
        List<RectF> out = new ArrayList<>();
        int n = t == null ? 0 : t.subs.size();
        if (n == 0) return out;
        RectF c = columns(k)[column];
        int cols = across(n), rows = (n + cols - 1) / cols;
        float gt = c.top + (COLUMN_HEAD + 10) * k, cw = c.width() / cols, ch = (c.bottom - 6 * k - gt) / rows;
        float cardH = Math.min(ch - 10 * k, (TILE_MAX + NAME_DROP) * k * 0.92f);
        float th = cardH - NAME_DROP * k, tw = th * LineupPhotos.ASPECT;
        if (tw > cw - 26 * k) {
            tw = cw - 26 * k;
            th = tw / LineupPhotos.ASPECT;
            cardH = th + NAME_DROP * k;
        }
        // the rows close together (a name's bar and a gap apart), the block of them in the middle of the column
        float pitch = Math.min(ch, cardH + 46 * k), block = gt + ((c.bottom - 6 * k - gt) - pitch * rows) / 2f;
        for (int i = 0; i < n; i++) {
            int row = i / cols, col = i % cols;
            int inRow = Math.min(cols, n - row * cols);
            // a short last row centred under the others
            float cx = c.left + (col + 0.5f + (cols - inRow) / 2f) * cw, top = block + row * pitch + (pitch - cardH) / 2f;
            out.add(new RectF(cx - tw / 2f, top, cx + tw / 2f, top + th));
        }
        return out;
    }

    // ---- the view ------------------------------------------------------------------------------------------------------------

    /** One card as drawn, worked out once for the view's size (prepare): nothing is measured or made in a frame. */
    static final class Card {
        Player p;
        TilesBoard.Kit kit;
        boolean mini;
        final RectF tile = new RectF(), bar = new RectF(), num = new RectF();
        final Path shirt = new Path(), collar = new Path();
        LinearGradient shade;
        int body, head, edge, shirtInk, barColour, barInk, underline, numInk, numEdge;
        float radius, headX, headY, headR, chestY, chestSize, nameSize, nameX, nameY, numSize, capR, capX, capY;
        String name = "", number = "";
    }

    /** A side's column on the benches' page. */
    static final class Column {
        Team team;
        final RectF box = new RectF();
        String name = "";
        float nameSize, crestX, crestY, crestS, nameX;
        int stripe;
    }

    /** One page as drawn, worked out once for the view's size. */
    static final class Laid {
        Page page;
        Team team;
        final List<Card> cards = new ArrayList<>();
        LinearGradient headShade;
        int stripe, titleInk;
        String title = "", form = "", formLabel = "";
        float titleSize, titleX, crestX, crestS, formSize, formLabelSize, formLabelX;
        final RectF formBox = new RectF();
        String stripLabel = "BENCH";
        float stripLabelSize;
        final List<Column> columns = new ArrayList<>();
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
    private final Rect src = new Rect();
    /** The frame's parts made once for the view's size: the panel, its ground, the pitch, the tab and its words. */
    private final Path outer = new Path(), tabPath = new Path(), pitchLines = new Path();
    private LinearGradient groundShade, pitchShade, tabShade;
    private final RectF pitchBox = new RectF(), stripBox = new RectF(), panelBox = new RectF();
    private float tabX, iconX, iconY, iconR, wordsX, lineupsSize, koSize, dotsX, dotsY, dotGap;
    private String koWords = "";
    private int pitchLine, pitchStripe, stripGround, columnGround;
    private final Typeface w900, w700, heavy, bold;
    private static Typeface condensed8, condensed7;

    public LineupsBar(Context c) {
        super(c);
        w900 = Outfit.at(c, 900);
        w700 = Outfit.at(c, 700);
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

    /** All of it at t: opening (or closing, outT >= 0), on page i, turn through its change in. */
    private void frame(Canvas cv, long t, long outT, int i, float turn) {
        float cx = panelBox.centerX(), half = panelBox.width() / 2f + PAD * k;
        if (lite) {
            float a = outT >= 0 ? 1f - span(outT, 0, OUT_MS) : span(t, 0, IN_MS);
            int saved = cv.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * a));
            panelAt(cv, i, turn, 0f);
            cv.restoreToCount(saved);
            return;
        }
        float open, rise;
        if (outT >= 0) {
            open = 1f - easeIn(span(outT, 0, OUT_MS));
            rise = 0f;
        } else {
            open = easeOut(span(t, 0, OPEN_MS));
            rise = (1f - easeOut(span(t, 60, IN_MS))) * 22f * k;
        }
        if (open <= 0f) return;
        int saved = cv.save();
        cv.clipRect(cx - half * open, 0, cx + half * open, getHeight());
        panelAt(cv, i, turn, rise);
        cv.restoreToCount(saved);
    }

    /** The panel: its shadow and ground, page i's contents (the one before sliding out), the tab over them. */
    private void panelAt(Canvas cv, int i, float turn, float rise) {
        fill.setShader(null);
        fill.setColor(theme.light ? 0x3308102A : 0x66000000);
        cv.save();
        cv.translate(0, 6 * k);
        cv.drawPath(outer, fill);
        cv.restore();
        fill.setColor(0xFF000000);
        fill.setShader(groundShade);
        cv.drawPath(outer, fill);
        fill.setShader(null);
        int saved = cv.save();
        cv.clipPath(outer);
        Laid now = laid.get(Math.min(i, laid.size() - 1)), before = i > 0 && turn < 1f ? laid.get(i - 1) : null;
        if (rise != 0f) cv.translate(0, rise);
        if (before == null) {
            page(cv, now);
        } else if (lite) {
            int a = cv.saveLayerAlpha(panelBox, Math.round(255 * (1f - turn)));
            page(cv, before);
            cv.restoreToCount(a);
            int b = cv.saveLayerAlpha(panelBox, Math.round(255 * turn));
            page(cv, now);
            cv.restoreToCount(b);
        } else {
            // the page before slides out to the left as this one slides in from the right
            float e = easeInOut(turn), w = panelBox.width();
            cv.save();
            cv.translate(-e * w, 0);
            page(cv, before);
            cv.restore();
            cv.save();
            cv.translate((1f - e) * w, 0);
            page(cv, now);
            cv.restore();
        }
        if (rise != 0f) cv.translate(0, -rise);
        tab(cv, turn < 0.5f && before != null ? i - 1 : i);
        cv.restoreToCount(saved);
        if (theme.light) {
            line.setStrokeWidth(Math.max(1f, k));
            line.setColor(0xC8FFFFFF);
            cv.drawPath(outer, line);
        }
    }

    // ---- laid out once -------------------------------------------------------------------------------------------------------

    /** Every page and the frame's parts worked out for the view's size (once; again only if its size changes). */
    private void prepare() {
        int w = getWidth(), h = getHeight();
        if (laidW == w && laidH == h && laid.size() == pages.size()) return;
        laidW = w;
        laidH = h;
        k = kOf(w, h);
        panelBox.set(panel(k));
        outerShape();
        groundShade = new LinearGradient(0, panelBox.top, 0, panelBox.bottom, theme.groundTop, theme.groundFoot, Shader.TileMode.CLAMP);
        pitchBox.set(pitch(k));
        stripBox.set(strip(k));
        int pitchTop = theme.light ? BoardColours.mix(theme.groundTop, 0xFF2C8A52, 0.10f) : BoardColours.mix(theme.groundTop, 0xFF14603A, 0.42f);
        int pitchFoot = theme.light ? BoardColours.mix(theme.groundFoot, 0xFF2C8A52, 0.18f) : BoardColours.mix(theme.groundFoot, 0xFF0B3A23, 0.6f);
        pitchShade = new LinearGradient(0, pitchBox.top, 0, pitchBox.bottom, pitchTop, pitchFoot, Shader.TileMode.CLAMP);
        pitchLine = theme.light ? 0x330B1640 : 0x38FFFFFF;
        pitchStripe = theme.light ? 0x0A0B1640 : 0x0EFFFFFF;
        stripGround = theme.light ? 0x140B1640 : 0x40000000;
        columnGround = theme.light ? 0x100B1640 : 0x30000000;
        lines();
        tabShape();
        laid.clear();
        for (Page p : pages) laid.add(lay(p));
    }

    private void outerShape() {
        outer.reset();
        RectF b = panelBox;
        if (theme.shape == Theme.SLANT) {
            float s = Math.min(theme.slant, 22f) * k;
            outer.moveTo(b.left + s, b.top);
            outer.lineTo(b.right, b.top);
            outer.lineTo(b.right - s, b.bottom);
            outer.lineTo(b.left, b.bottom);
            outer.close();
        } else {
            float rr = (theme.shape == Theme.ROUND ? 26f : Math.max(4f, theme.radius)) * k;
            outer.addRoundRect(b, rr, rr, Path.Direction.CW);
        }
    }

    /** The pitch's markings, faint: its edge, the halfway line's centre circle at its top, the box, the six-yard box, the arc. */
    private void lines() {
        RectF p = pitchBox;
        float w = p.width(), h = p.height(), cx = p.centerX();
        pitchLines.reset();
        r.set(p);
        pitchLines.addRoundRect(r, 8 * k, 8 * k, Path.Direction.CW);
        r.set(cx - 0.135f * w, p.top - 0.174f * h, cx + 0.135f * w, p.top + 0.174f * h);
        pitchLines.addArc(r, 0, 180);
        pitchLines.addCircle(cx, p.top, 3 * k, Path.Direction.CW);
        float boxW = 0.59f * w, boxH = 0.31f * h, sixW = 0.27f * w, sixH = 0.105f * h;
        pitchLines.addRect(cx - boxW / 2f, p.bottom - boxH, cx + boxW / 2f, p.bottom, Path.Direction.CW);
        pitchLines.addRect(cx - sixW / 2f, p.bottom - sixH, cx + sixW / 2f, p.bottom, Path.Direction.CW);
        float spot = p.bottom - 0.21f * h;
        r.set(cx - 0.135f * w, spot - 0.174f * h, cx + 0.135f * w, spot + 0.174f * h);
        pitchLines.addArc(r, -145, 110);
    }

    /** The tab at the header's right: the board's colour, its slanted edge; the competition's icon, LINE-UPS, the kick-off, the dots. */
    private void tabShape() {
        float top = panelBox.top, bottom = top + HEAD * k, right = panelBox.right, s = 22 * k;
        tabX = right - TAB_W * k;
        tabPath.reset();
        tabPath.moveTo(tabX + s, top);
        tabPath.lineTo(right + 4 * k, top);
        tabPath.lineTo(right + 4 * k, bottom);
        tabPath.lineTo(tabX, bottom);
        tabPath.close();
        tabShade = new LinearGradient(0, top, 0, bottom, CompBug.lighter(theme.tab, 0.08f), CompBug.darker(theme.tab, 0.18f), Shader.TileMode.CLAMP);
        float mid = (top + bottom) / 2f;
        iconR = 18 * k;
        iconX = tabX + s + 22 * k + iconR;
        iconY = mid;
        wordsX = iconX + iconR + 14 * k;
        lineupsSize = 30 * k;
        koSize = 17 * k;
        koWords = data.kickoff == null || data.kickoff.isEmpty() ? "" : "KICK-OFF " + data.kickoff;
        dotGap = 15 * k;
        dotsX = right - 24 * k - (pages.size() - 1) * dotGap;
        dotsY = mid;
    }

    /** One page laid out: its header, its cards (the eleven and its bench, or both benches), its words' sizes. */
    private Laid lay(Page p) {
        Laid L = new Laid();
        L.page = p;
        L.team = p.team;
        float top = panelBox.top, bottom = top + HEAD * k, mid = (top + bottom) / 2f;
        float room = tabX - 16 * k;
        if (p.team != null) {
            Team t = p.team;
            TilesBoard.Kit kit = kitOf(t);
            int body = 0xFF000000 | kit.body;
            L.headShade = new LinearGradient(0, top, 0, bottom, CompBug.lighter(body, 0.12f), CompBug.darker(body, 0.3f), Shader.TileMode.CLAMP);
            L.stripe = accentOf(kit);
            L.titleInk = TextInk.worst(0xFFFFFFFF, CompBug.lighter(body, 0.12f), CompBug.darker(body, 0.3f)) >= 3.0 ? 0xFFFFFFFF : TilesBoard.codeInk(kit).ink;
            L.crestS = 50 * k;
            L.crestX = panelBox.left + (theme.shape == Theme.SLANT ? Math.min(theme.slant, 22f) * k * 0.5f : 0f) + 22 * k + L.crestS / 2f;
            L.titleX = L.crestX + L.crestS / 2f + 16 * k;
            L.title = t.name.toUpperCase(Locale.ROOT);
            L.form = t.formation;
            L.formLabel = "STARTING XI";
            L.formSize = 24 * k;
            L.formLabelSize = 18 * k;
            float formW = L.form.isEmpty() ? 0f : tw(L.form, L.formSize, heavy, 0.02f) + 22 * k;
            float labelW = tw(L.formLabel, L.formLabelSize, bold, 0.12f);
            float titleRoom = room - L.titleX - (formW > 0 ? formW + 16 * k : 0f) - labelW - 16 * k;
            L.titleSize = fitSize(L.title, titleRoom, 40 * k, heavy, 0.01f);
            float tx = L.titleX + tw(L.title, L.titleSize, heavy, 0.01f) + 16 * k;
            if (formW > 0) {
                L.formBox.set(tx, mid - 16 * k, tx + formW, mid + 16 * k);
                tx += formW + 12 * k;
            }
            L.formLabelX = tx;
            List<RectF> tiles = eleven(t, k);
            int j = 0;
            for (List<Player> line : t.lines) {
                for (Player pl : line) {
                    RectF tile = tiles.get(j++);
                    L.cards.add(card(pl, kit, tile, spread(pitchBox.width(), line.size(), k) - 12 * k, false));
                }
            }
            List<RectF> mini = bench(t, k);
            float item = benchItem(t, k);
            for (int i = 0; i < t.subs.size(); i++) L.cards.add(miniCard(t.subs.get(i), kit, mini.get(i), item));
            L.stripLabelSize = 20 * k;
        } else {
            int tab = theme.tab;
            L.headShade = new LinearGradient(0, top, 0, bottom, CompBug.darker(tab, 0.18f), CompBug.darker(tab, 0.42f), Shader.TileMode.CLAMP);
            L.stripe = CompBug.lighter(tab, 0.3f);
            L.titleInk = TextInk.pick(CompBug.darker(tab, 0.18f), CompBug.darker(tab, 0.42f)).ink;
            L.crestS = 44 * k;
            L.crestX = panelBox.left + 22 * k + L.crestS / 2f;
            L.titleX = L.crestX + L.crestS * 1.3f + 18 * k;
            L.title = "SUBSTITUTES";
            L.titleSize = fitSize(L.title, room - L.titleX, 40 * k, heavy, 0.04f);
            RectF[] cols = columns(k);
            Team[] ts = {data.home, data.away};
            for (int c = 0; c < 2; c++) {
                Team t = ts[c];
                if (t == null || t.subs.isEmpty()) continue;
                TilesBoard.Kit kit = kitOf(t);
                Column col = new Column();
                col.team = t;
                col.box.set(cols[c]);
                col.crestS = 34 * k;
                col.crestX = col.box.left + 16 * k + col.crestS / 2f;
                col.crestY = col.box.top + COLUMN_HEAD * k / 2f;
                col.nameX = col.crestX + col.crestS / 2f + 12 * k;
                col.name = t.name.toUpperCase(Locale.ROOT);
                col.nameSize = fitSize(col.name, col.box.right - 16 * k - col.nameX, 28 * k, heavy, 0.02f);
                col.stripe = accentOf(kit);
                L.columns.add(col);
                List<RectF> tiles = benchTiles(t, c, k);
                float cw = col.box.width() / across(t.subs.size());
                for (int i = 0; i < t.subs.size(); i++) L.cards.add(card(t.subs.get(i), kit, tiles.get(i), cw - 10 * k, false));
            }
        }
        return L;
    }

    /** A card: its tile's shade in the kit, its silhouette, its number's box, its captain's mark, its name's bar (most room wide). */
    private Card card(Player p, TilesBoard.Kit kit, RectF tile, float most, boolean mini) {
        Card c = new Card();
        c.p = p;
        c.kit = kit;
        c.mini = mini;
        c.tile.set(tile);
        c.number = p.number == null ? "" : p.number.trim();
        float th = tile.height(), tw = tile.width();
        c.radius = Math.max(3f, th * 0.06f);
        c.body = 0xFF000000 | kit.body;
        boolean lightKit = BoardColours.luminance(c.body) > 0.45;
        int top = lightKit ? BoardColours.mix(c.body, 0xFF2A3452, 0.62f) : BoardColours.mix(c.body, 0xFFFFFFFF, 0.8f);
        int foot = lightKit ? BoardColours.mix(c.body, 0xFF0E1322, 0.84f) : BoardColours.mix(c.body, 0xFFFFFFFF, 0.42f);
        c.shade = new LinearGradient(0, tile.top, 0, tile.bottom, top, foot, Shader.TileMode.CLAMP);
        c.head = lightKit ? BoardColours.mix(top, 0xFFFFFFFF, 0.38f) : BoardColours.mix(c.body, 0xFF0B1020, 0.5f);
        int second = 0xFF000000 | kit.second;
        c.edge = Worn.distance(c.body, second) >= Worn.CLASH ? second : lightKit ? 0x66000000 : 0x8CFFFFFF;
        c.shirtInk = TextInk.pick(c.body).ink;
        // the silhouette: a head, and shoulders in the kit with a collar in its second colour
        float l = tile.left, t = tile.top, rr = tile.right, b = tile.bottom, cx = tile.centerX();
        c.headX = cx;
        // all of it clear of the name's bar over the tile's foot, the number on its chest too
        c.headY = t + th * 0.31f;
        c.headR = th * 0.16f;
        c.shirt.reset();
        c.shirt.moveTo(l + tw * 0.05f, b);
        c.shirt.lineTo(l + tw * 0.05f, t + th * 0.78f);
        c.shirt.cubicTo(l + tw * 0.05f, t + th * 0.64f, l + tw * 0.17f, t + th * 0.56f, l + tw * 0.36f, t + th * 0.55f);
        c.shirt.lineTo(rr - tw * 0.36f, t + th * 0.55f);
        c.shirt.cubicTo(rr - tw * 0.17f, t + th * 0.56f, rr - tw * 0.05f, t + th * 0.64f, rr - tw * 0.05f, t + th * 0.78f);
        c.shirt.lineTo(rr - tw * 0.05f, b);
        c.shirt.close();
        c.collar.reset();
        c.collar.moveTo(cx - tw * 0.12f, t + th * 0.55f);
        c.collar.lineTo(cx, t + th * 0.64f);
        c.collar.lineTo(cx + tw * 0.12f, t + th * 0.55f);
        c.chestY = t + th * 0.755f;
        c.chestSize = th * 0.19f;
        // the number's box, overhanging the tile's left edge, and the captain's mark at its top right
        float nb = Math.max(22 * k, th * 0.27f);
        c.num.set(l - nb * 0.28f, t + 5 * k, l - nb * 0.28f + nb, t + 5 * k + nb);
        c.numSize = nb * 0.78f;
        c.numInk = TextInk.pick(c.body).ink;
        c.numEdge = lightKit ? 0x8C0B1020 : 0xE6FFFFFF;
        c.capR = nb * 0.38f;
        c.capX = rr - c.capR * 0.3f;
        c.capY = t + c.capR + 4 * k;
        // his surname in capitals on a bar under the tile, overlapping its foot
        c.name = (p.name == null ? "" : surname(p.name)).toUpperCase(Locale.ROOT);
        float nh = NAME_H * k * Math.max(0.82f, Math.min(1f, th / (TILE_MAX * k)));
        c.nameSize = nh * 0.8f;
        float want = tw(c.name, c.nameSize, heavy, 0.02f) + 18 * k;
        float bw = Math.max(tw + 20 * k, Math.min(want, Math.max(tw + 20 * k, most)));
        c.bar.set(cx - bw / 2f, b + NAME_DROP * k - nh, cx + bw / 2f, b + NAME_DROP * k);
        c.nameSize = fitSize(c.name, bw - 14 * k, c.nameSize, heavy, 0.02f);
        c.nameX = cx;
        c.nameY = c.bar.centerY() - k;
        c.barColour = theme.light ? theme.tab : 0xFFF4F6FA;
        c.barInk = theme.light ? TextInk.pick(theme.tab).ink : OBSIDIAN;
        c.underline = Worn.distance(c.body, c.barColour) >= Worn.CLASH ? c.body : CompBug.darker(c.body, 0.4f);
        return c;
    }

    /** A sub's small card in his side's bench strip: a small tile, his number and his surname beside it in the room it has. */
    private Card miniCard(Player p, TilesBoard.Kit kit, RectF tile, float item) {
        Card c = card(p, kit, tile, 0f, true);
        float x = tile.right + 9 * k, room = item - tile.width() - 18 * k;
        c.nameX = x;
        c.numSize = 16 * k;
        c.nameSize = fitSize(c.name, room, 20 * k, heavy, 0.02f);
        c.num.set(x, tile.top, x, tile.centerY());
        c.nameY = tile.centerY() + 10 * k;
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

    /** A page's contents: its header, its pitch and eleven and bench strip, or both benches. */
    private void page(Canvas cv, Laid L) {
        float top = panelBox.top, bottom = top + HEAD * k;
        fill.setColor(0xFF000000);
        fill.setShader(L.headShade);
        cv.drawRect(panelBox.left - PAD * k, top, panelBox.right + PAD * k, bottom, fill);
        fill.setShader(null);
        fill.setColor(L.stripe);
        cv.drawRect(panelBox.left - PAD * k, bottom, panelBox.right + PAD * k, bottom + STRIPE * k, fill);
        float mid = (top + bottom) / 2f;
        if (L.team != null) {
            crest(cv, L.team, L.crestX, mid, L.crestS);
            words(cv, L.title, L.titleX, mid + k, L.titleSize, heavy, L.titleInk, 0.01f, Paint.Align.LEFT);
            if (!L.form.isEmpty()) {
                line.setStrokeWidth(Math.max(1f, 1.6f * k));
                line.setColor((L.titleInk & 0x00FFFFFF) | 0x99000000);
                cv.drawRoundRect(L.formBox, 6 * k, 6 * k, line);
                words(cv, L.form, L.formBox.centerX(), mid + k, L.formSize, heavy, L.titleInk, 0.02f, Paint.Align.CENTER);
            }
            words(cv, L.formLabel, L.formLabelX, mid + k, L.formLabelSize, bold, (L.titleInk & 0x00FFFFFF) | 0xC8000000, 0.12f, Paint.Align.LEFT);
            pitch(cv);
            // the bench strip
            fill.setColor(stripGround);
            cv.drawRoundRect(stripBox, 10 * k, 10 * k, fill);
            if (!L.team.subs.isEmpty()) {
                words(cv, L.stripLabel, stripBox.left + 18 * k, stripBox.centerY(), L.stripLabelSize, heavy, theme.muted, 0.14f, Paint.Align.LEFT);
            }
            for (Card c : L.cards) {
                if (c.mini) mini(cv, c);
                else card(cv, c);
            }
            return;
        }
        crest(cv, data.home, L.crestX, mid, L.crestS);
        crest(cv, data.away, L.crestX + L.crestS * 0.85f, mid, L.crestS);
        words(cv, L.title, L.titleX, mid + k, L.titleSize, heavy, L.titleInk, 0.04f, Paint.Align.LEFT);
        for (Column col : L.columns) {
            fill.setColor(columnGround);
            cv.drawRoundRect(col.box, 12 * k, 12 * k, fill);
            crest(cv, col.team, col.crestX, col.crestY, col.crestS);
            words(cv, col.name, col.nameX, col.crestY + k, col.nameSize, heavy, theme.ink, 0.02f, Paint.Align.LEFT);
            fill.setColor(col.stripe);
            cv.drawRect(col.box.left + 16 * k, col.box.top + COLUMN_HEAD * k, col.box.right - 16 * k, col.box.top + (COLUMN_HEAD + 3) * k, fill);
        }
        for (Card c : L.cards) card(cv, c);
    }

    /** The faint pitch under the eleven. */
    private void pitch(Canvas cv) {
        fill.setColor(0xFF000000);
        fill.setShader(pitchShade);
        cv.drawRoundRect(pitchBox, 8 * k, 8 * k, fill);
        fill.setShader(null);
        fill.setColor(pitchStripe);
        int bands = 8;
        float bh = pitchBox.height() / bands;
        for (int i = 1; i < bands; i += 2) cv.drawRect(pitchBox.left, pitchBox.top + i * bh, pitchBox.right, pitchBox.top + (i + 1) * bh, fill);
        line.setStrokeWidth(Math.max(1f, 2f * k));
        line.setColor(pitchLine);
        cv.drawPath(pitchLines, line);
    }

    /** A player's card: his tile (his photo, else his silhouette), his number's box, the captain's mark, his name's bar. */
    private void card(Canvas cv, Card c) {
        tile(cv, c, true);
        boolean photo = usable(c.p.photo);
        // the name's bar under it, the kit's line along its foot
        fill.setColor(c.barColour);
        cv.drawRoundRect(c.bar, 4 * k, 4 * k, fill);
        fill.setColor(c.underline);
        cv.drawRect(c.bar.left + 3 * k, c.bar.bottom - 3 * k, c.bar.right - 3 * k, c.bar.bottom, fill);
        words(cv, c.name, c.nameX, c.nameY, c.nameSize, heavy, c.barInk, 0.02f, Paint.Align.CENTER);
        // the number's bold box (a silhouette has it on its chest)
        if (photo && !c.number.isEmpty()) {
            fill.setColor(c.body);
            cv.drawRoundRect(c.num, 4 * k, 4 * k, fill);
            line.setStrokeWidth(Math.max(1f, 1.5f * k));
            line.setColor(c.numEdge);
            cv.drawRoundRect(c.num, 4 * k, 4 * k, line);
            words(cv, c.number, c.num.centerX(), c.num.centerY() + k, c.numSize, heavy, c.numInk, 0f, Paint.Align.CENTER);
        }
        if (c.p.captain) {
            fill.setColor(GOLD);
            cv.drawCircle(c.capX, c.capY, c.capR, fill);
            line.setStrokeWidth(Math.max(1f, 1.5f * k));
            line.setColor(0xE6FFFFFF);
            cv.drawCircle(c.capX, c.capY, c.capR, line);
            words(cv, "C", c.capX, c.capY + 0.5f * k, c.capR * 1.3f, heavy, OBSIDIAN, 0f, Paint.Align.CENTER);
        }
    }

    /** A sub's small card in the strip: the small tile, his number over his surname beside it. */
    private void mini(Canvas cv, Card c) {
        tile(cv, c, false);
        words(cv, c.number, c.nameX, c.tile.top + c.tile.height() * 0.28f, c.numSize, heavy, theme.muted, 0.02f, Paint.Align.LEFT);
        words(cv, c.name, c.nameX, c.nameY, c.nameSize, heavy, theme.ink, 0.02f, Paint.Align.LEFT);
        if (c.p.captain) {
            fill.setColor(GOLD);
            cv.drawCircle(c.tile.right - 2 * k, c.tile.top + 6 * k, 6 * k, fill);
        }
    }

    /** A tile: its soft shade in the kit, his photo's head and shoulders on it, else his silhouette in the kit. */
    private void tile(Canvas cv, Card c, boolean chest) {
        fill.setColor(0xFF000000);
        fill.setShader(c.shade);
        cv.drawRoundRect(c.tile, c.radius, c.radius, fill);
        fill.setShader(null);
        Bitmap b = c.p.photo;
        if (usable(b)) {
            // cut to the tile's shape already (LineupPhotos.tile); any other picture cut to it here, from its top
            int bw = b.getWidth(), bh = b.getHeight();
            float want = c.tile.width() / c.tile.height();
            if (Math.abs(bw / (float) bh - want) < 0.02f) {
                src.set(0, 0, bw, bh);
            } else if (bw / (float) bh > want) {
                int w = Math.round(bh * want);
                src.set((bw - w) / 2, 0, (bw - w) / 2 + w, bh);
            } else {
                src.set(0, 0, bw, Math.round(bw / want));
            }
            cv.drawBitmap(b, src, c.tile, image);
            return;
        }
        fill.setColor(c.head);
        cv.drawCircle(c.headX, c.headY, c.headR, fill);
        fill.setColor(c.body);
        cv.drawPath(c.shirt, fill);
        line.setStrokeWidth(Math.max(1f, c.tile.height() * 0.025f));
        line.setColor(c.edge);
        cv.drawPath(c.collar, line);
        if (chest && !c.number.isEmpty()) words(cv, c.number, c.tile.centerX(), c.chestY, c.chestSize, heavy, c.shirtInk, 0f, Paint.Align.CENTER);
    }

    private static boolean usable(Bitmap b) {
        return b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0;
    }

    /** The tab at the header's right (the same on every page): the competition's icon, LINE-UPS, the kick-off, the pages' dots. */
    private void tab(Canvas cv, int on) {
        fill.setColor(0xFF000000);
        fill.setShader(tabShade);
        cv.drawPath(tabPath, fill);
        fill.setShader(null);
        int ink = TextInk.pick(theme.tab).ink;
        if (data.compIcon != null && !data.compIcon.isRecycled()) {
            fit(cv, data.compIcon, iconX - iconR, iconY - iconR, iconR * 2);
        } else {
            line.setStrokeWidth(Math.max(1f, 2f * k));
            line.setColor(ink);
            cv.drawCircle(iconX, iconY, iconR * 0.85f, line);
            fill.setColor(ink);
            cv.drawCircle(iconX, iconY, iconR * 0.32f, fill);
        }
        boolean ko = !koWords.isEmpty();
        words(cv, "LINE-UPS", wordsX, ko ? iconY - 8 * k : iconY + k, lineupsSize, heavy, ink, 0.06f, Paint.Align.LEFT);
        if (ko) words(cv, koWords, wordsX, iconY + 17 * k, koSize, bold, (ink & 0x00FFFFFF) | 0xCC000000, 0.1f, Paint.Align.LEFT);
        for (int j = 0; j < pages.size(); j++) {
            fill.setColor(j == on ? ink : (ink & 0x00FFFFFF) | 0x59000000);
            cv.drawCircle(dotsX + j * dotGap, dotsY, (j == on ? 4.2f : 3.2f) * k, fill);
        }
    }

    private TilesBoard.Kit kitOf(Team t) {
        if (t != null && t.kit != null) return t.kit;
        return TilesBoard.orPlain(null, 0, t == null || t == data.home);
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
        words(cv, initialsOf(t.name), cx, cy, size * 0.32f, w900, TilesBoard.codeInk(kit).ink, 0f, Paint.Align.CENTER);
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
        float w = tw(s, most, tf, spacing);
        return w <= room || w <= 0 ? most : Math.max(most * 0.55f, most * room / w);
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

    /** The cards of page i as laid out for its size now (tests): their tiles, in the page's order (the eleven, then the bench). */
    public List<RectF> tilesOf(int i) {
        prepare();
        List<RectF> out = new ArrayList<>();
        if (i < 0 || i >= laid.size()) return out;
        for (Card c : laid.get(i).cards) out.add(new RectF(c.tile));
        return out;
    }

    /** The name bars of page i as laid out (tests). */
    List<RectF> barsOf(int i) {
        prepare();
        List<RectF> out = new ArrayList<>();
        if (i < 0 || i >= laid.size()) return out;
        for (Card c : laid.get(i).cards) if (!c.mini) out.add(new RectF(c.bar));
        return out;
    }
}
