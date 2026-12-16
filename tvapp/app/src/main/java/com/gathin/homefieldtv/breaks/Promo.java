package com.gathin.homefieldtv.breaks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure: the stats in a break's programme (BreakProgramme, drawn by PromoView): the facts of the match being watched
 * (Facts, gathered ahead by sports.PromoFacts from ESPN, FotMob and the clubs' squads) and the pages made of them, in
 * the order and with the times of the approved mock-up (each page up about 3 s after its numbers finish counting).
 *
 * <p>Before kick-off, the full set: the cover, the home side's key man, the managers, the away side's key man, the head
 * to head, the last five meetings, player v player, the season so far, the form, the win chance, the end card. At half
 * time and full time, this match so far: the score and its scorers, the match's stats (possession, shots, xG when there
 * is one), the standout players, at full time the table as it stands, and the end card.
 *
 * <p>Every player and manager on a page is shown with a real photo, always: a page whose photo isn't there (not found,
 * not read) is left out, never drawn without it (pages). Scorers are written by name, never drawn as faces.
 */
public final class Promo {
    private Promo() {}

    /** Which set: before kick-off, at half time, at full time. */
    public static final int PRE = 0, HALF = 1, FULL = 2;

    /** A player or a manager, as a page shows them. */
    public static final class Person {
        public String name = "", first = "", last = "", position = "", nation = "", club = "";
        /** The photo's address, the key the pictures read are kept by ("" none); the ones to try, best first. */
        public String photo = "";
        public final List<String> photoTries = new ArrayList<>();
        public int number = -1, age = -1;
        /** A player's season in the competition (-1 not known). */
        public int apps = -1, goals = -1, assists = -1, shots = -1, onTarget = -1, saves = -1, conceded = -1, cleanSheets = -1;
        /** A manager's record in charge (-1 not known), and since when ("Jul 2023"). */
        public int games = -1, won = -1, drawn = -1, lost = -1;
        public String since = "";
        /** A rating (the match's standouts), and what a duel compares them as ("Forwards"). */
        public String rating = "", role = "";

        public Person() {}

        public Person(String name, String photo) {
            this.name = name == null ? "" : name;
            this.photo = photo == null ? "" : photo;
            int sp = this.name.lastIndexOf(' ');
            this.first = sp > 0 ? this.name.substring(0, sp) : "";
            this.last = sp > 0 ? this.name.substring(sp + 1) : this.name;
        }
    }

    /** One of a side's last games: W, D or L; the other side; the score from this side's view; its competition; H or A. */
    public static final class Result {
        public String res = "", opp = "", oppId = "", score = "", comp = "", where = "";

        public Result() {}

        public Result(String res, String opp, String score, String comp, String where) {
            this.res = res;
            this.opp = opp;
            this.score = score;
            this.comp = comp;
            this.where = where;
        }
    }

    /** A meeting of the two sides: when, its competition, the sides as they were (home first), the goals, the scorers. */
    public static final class Meeting {
        public String date = "", comp = "", home = "", away = "", homeId = "", awayId = "";
        public int hg, ag;
        /** {name, minute ("34'"), side "h" or "a"} in the order scored. */
        public final List<String[]> scorers = new ArrayList<>();

        public Meeting() {}

        public Meeting(String date, String comp, String home, int hg, String away, int ag) {
            this.date = date;
            this.comp = comp;
            this.home = home;
            this.hg = hg;
            this.away = away;
            this.ag = ag;
        }
    }

    /** One side. */
    public static final class Side {
        public String name = "", shortName = "", code = "", id = "", crest = "";
        /** Its colour (ARGB). */
        public int colour = 0xFF3A4A6B;
        /** Its league season: place, points, games, wins, draws, losses, goals for and against, clean sheets (-1 not known). */
        public int rank = -1, points = -1, played = -1, won = -1, drawn = -1, lost = -1, goalsFor = -1, goalsAgainst = -1,
                cleanSheets = -1;
        /** Its last games, oldest first (five at most). */
        public final List<Result> form = new ArrayList<>();
        public Person keyMan, manager;

        /** The name for a line: its short name, else its name. */
        public String shown() {
            return !shortName.isEmpty() ? shortName : name;
        }
    }

    /** Everything a set of pages is made from. */
    public static final class Facts {
        public int when = PRE;
        public String comp = "", compKey = "", slug = "", venue = "", gameId = "", compLogo = "";
        public long kickoff;
        /** The competition's colours {light, dark} (BroadcastPop.shades): the pages' ground. */
        public int[] shades = {0xFF1F4BD8, 0xFF0B1E66};
        public final Side home = new Side(), away = new Side();
        /** The meetings on record (FotMob's list of them): how many, each side's wins, the draws, each side's goals. */
        public int meetings = -1, homeWins, draws, awayWins, homeGoals, awayGoals;
        /** The first meeting listed, each side's biggest win in them. */
        public Meeting first, bigHome, bigAway;
        /** The last meetings, newest first. */
        public final List<Meeting> last = new ArrayList<>();
        /** Player v player: {home, away}, each with its role ("Forwards"). */
        public final List<Person[]> duels = new ArrayList<>();
        /** The win chance {home, draw, away} in %, null when not given. */
        public int[] win;
        /** The match so far (half time and full time). */
        public int homeScore = -1, awayScore = -1;
        /** {minute, scorer, side "h"/"a", "pen" / "og" / ""}, in order. */
        public final List<String[]> goals = new ArrayList<>();
        /** {label, home, away} as given ("54%", "1.32"). */
        public final List<String[]> stats = new ArrayList<>();
        /** The standout players, the home side's first, each with its rating and its side in role ("h" or "a"). */
        public final List<Person> standouts = new ArrayList<>();
        /**
         * The table as it stands (full time): {rank, name, played, goal difference, points, places moved ("+2", "-1", ""), id,
         * crest}.
         */
        public final List<String[]> table = new ArrayList<>();
        /** The competition's table before kick-off as read then (Espn.table's rows), for full time's table. */
        public final List<String[]> tableBefore = new ArrayList<>();

        public String fixture() {
            return home.shown() + " v " + away.shown();
        }
    }

    // ---- the pages ------------------------------------------------------------------------------------------------------

    public static final int COVER = 0, KEY_HOME = 1, MANAGERS = 2, KEY_AWAY = 3, H2H = 4, LAST_FIVE = 5, PLAYERS = 6,
            SEASON = 7, FORM = 8, WIN = 9, END = 10, SCORE = 11, MATCH_STATS = 12, STANDOUTS = 13, TABLE = 14;
    public static final String[] NAMES = {"cover", "home key man", "the managers", "away key man", "head to head",
            "last five meetings", "player v player", "the season so far", "form", "win chance", "end card", "the score",
            "the match's stats", "the standouts", "the table"};
    /**
     * Each page's time (ms): the approved mock-up's running order, which already holds each page about 3 s after its numbers
     * finish counting (HOLD_MS).
     */
    public static final long[] MS = {4_400L, 9_000L, 8_800L, 9_000L, 8_400L, 10_700L, 10_500L, 10_100L, 8_800L, 8_000L,
            4_600L, 7_400L, 9_400L, 9_000L, 9_400L};
    /** How long a page's numbers take to count up from its start; the slanted wipe between two pages. */
    public static final long COUNT_MS = 2_600L, WIPE_MS = 600L, HOLD_MS = 3_000L;
    /** Which pages go first when the time is short (the higher, the sooner left out). */
    private static final int[] DROP = {0, 3, 4, 3, 2, 5, 6, 5, 4, 3, 1, 0, 1, 2, 3};

    /** The chapters in the header (the set before kick-off; at half and full time), and each page's (-1 none). */
    public static String[] chapters(Facts f) {
        if (f.when == PRE) {
            return new String[]{up(f.home.shown()), "MANAGERS", up(f.away.shown()), "HEAD TO HEAD", "FORM", "PREDICTION"};
        }
        return new String[]{f.when == HALF ? "HALF TIME" : "FULL TIME", "STATS", "STANDOUTS", "TABLE"};
    }

    public static int chapter(int page) {
        switch (page) {
            case KEY_HOME: return 0;
            case MANAGERS: return 1;
            case KEY_AWAY: return 2;
            case H2H: case LAST_FIVE: case PLAYERS: case SEASON: return 3;
            case FORM: return 4;
            case WIN: return 5;
            case SCORE: return 0;
            case MATCH_STATS: return 1;
            case STANDOUTS: return 2;
            case TABLE: return 3;
            default: return -1;
        }
    }

    /** A person shown with a real photo: one there, read (photos: the addresses whose pictures are in hand). */
    public static boolean pictured(Person p, Set<String> photos) {
        return p != null && !p.photo.isEmpty() && photos != null && photos.contains(p.photo) && !p.name.isEmpty();
    }

    /**
     * Pure: the pages a set has, in order, each only when its facts are there and everyone it shows has a photo in hand;
     * why each other was left out is added to why (for the log; null for none).
     */
    public static List<Integer> pages(Facts f, Set<String> photos, List<String> why) {
        List<Integer> out = new ArrayList<>();
        if (f == null) return out;
        if (f.when == PRE) {
            out.add(COVER);
            keep(out, why, KEY_HOME, keyMan(f.home, photos));
            keep(out, why, MANAGERS, managers(f, photos));
            keep(out, why, KEY_AWAY, keyMan(f.away, photos));
            keep(out, why, H2H, f.meetings > 0 ? null : "no meetings on record");
            keep(out, why, LAST_FIVE, f.last.size() >= 2 ? null : "fewer than two meetings listed");
            keep(out, why, PLAYERS, duels(f, photos).size() >= 2 ? null : "fewer than two pairs with both photos");
            keep(out, why, SEASON, f.home.rank > 0 && f.away.rank > 0 && f.home.played > 0 && f.away.played > 0 ? null
                    : "no table for both sides");
            keep(out, why, FORM, f.home.form.size() >= 3 && f.away.form.size() >= 3 ? null : "too few games for the form");
            keep(out, why, WIN, f.win != null && f.win.length == 3 && f.win[0] + f.win[1] + f.win[2] > 0 ? null : "no win chance");
        } else {
            keep(out, why, SCORE, f.homeScore >= 0 && f.awayScore >= 0 ? null : "no score yet");
            keep(out, why, MATCH_STATS, f.stats.size() >= 3 ? null : "too few of the match's stats");
            keep(out, why, STANDOUTS, standouts(f, photos).size() >= 2 ? null : "no standout of each side with a photo");
            keep(out, why, TABLE, f.when == FULL && f.table.size() >= 4 ? null : f.when == FULL ? "no table" : "half time");
        }
        if (!out.isEmpty()) out.add(END);
        return out;
    }

    private static void keep(List<Integer> out, List<String> why, int page, String missing) {
        if (missing == null) out.add(page);
        else if (why != null) why.add(NAMES[page] + ": " + missing);
    }

    private static String keyMan(Side s, Set<String> photos) {
        if (s.keyMan == null) return "no key man";
        return pictured(s.keyMan, photos) ? null : "no photo of " + s.keyMan.name;
    }

    private static String managers(Facts f, Set<String> photos) {
        if (f.home.manager == null || f.away.manager == null) return "a manager not known";
        if (!pictured(f.home.manager, photos)) return "no photo of " + f.home.manager.name;
        if (!pictured(f.away.manager, photos)) return "no photo of " + f.away.manager.name;
        return null;
    }

    /** Pure: the duels with both photos in hand (three at most). */
    public static List<Person[]> duels(Facts f, Set<String> photos) {
        List<Person[]> out = new ArrayList<>();
        for (Person[] d : f.duels) {
            if (d != null && d.length == 2 && pictured(d[0], photos) && pictured(d[1], photos)) out.add(d);
            if (out.size() == 3) break;
        }
        return out;
    }

    /** Pure: the standouts with a photo in hand, the best of each side (the home side's first): two, or none. */
    public static List<Person> standouts(Facts f, Set<String> photos) {
        Person h = null, a = null;
        for (Person p : f.standouts) {
            if (!pictured(p, photos)) continue;
            if (h == null && "h".equals(p.role)) h = p;
            if (a == null && "a".equals(p.role)) a = p;
        }
        List<Person> out = new ArrayList<>();
        if (h != null && a != null) {
            out.add(h);
            out.add(a);
        }
        return out;
    }

    /** Pure: the pages' time together (ms). */
    public static long length(List<Integer> pages) {
        long t = 0;
        for (int p : pages) t += MS[p];
        return t;
    }

    /**
     * Pure: the pages that fit in ms, in their order: the whole set when it fits, else those left out first that matter
     * least (DROP), the cover and the end card last; at least the first page.
     */
    public static List<Integer> fit(List<Integer> pages, long ms) {
        List<Integer> out = new ArrayList<>(pages);
        while (out.size() > 1 && length(out) > ms) {
            int worst = -1;
            for (int i = 0; i < out.size(); i++) {
                if (worst < 0 || DROP[out.get(i)] > DROP[out.get(worst)]
                        || DROP[out.get(i)] == DROP[out.get(worst)] && i > worst) {
                    worst = i;
                }
            }
            out.remove(worst);
        }
        return out;
    }

    /**
     * Pure: a later stats block's pages: from the set's own (not its cover or end card), on from where the last one
     * stopped (from), as many as fit in ms (one at least); the next one's start is from + the count given.
     */
    public static List<Integer> reprise(List<Integer> pages, int from, long ms) {
        List<Integer> body = new ArrayList<>();
        for (int p : pages) if (p != COVER && p != END) body.add(p);
        if (body.isEmpty()) body.addAll(pages);
        List<Integer> out = new ArrayList<>();
        if (body.isEmpty()) return out;
        long t = 0;
        for (int i = 0; i < body.size(); i++) {
            int p = body.get(Math.floorMod(from + i, body.size()));
            if (!out.isEmpty() && t + MS[p] > ms) break;
            out.add(p);
            t += MS[p];
        }
        return out;
    }

    /** Pure: the pages, in words, for the log. */
    public static String words(List<Integer> pages) {
        List<String> w = new ArrayList<>();
        for (int p : pages) w.add(NAMES[p]);
        return String.join(", ", w);
    }

    /** Pure: a person's photos in the order they're tried, one each (their key). */
    public static List<String> photos(Facts f) {
        List<String> out = new ArrayList<>();
        if (f == null) return out;
        for (Person p : new Person[]{f.home.keyMan, f.away.keyMan, f.home.manager, f.away.manager}) add(out, p);
        for (Person[] d : f.duels) for (Person p : d) add(out, p);
        for (Person p : f.standouts) add(out, p);
        return out;
    }

    private static void add(List<String> out, Person p) {
        if (p != null && !p.photo.isEmpty() && !out.contains(p.photo)) out.add(p.photo);
    }

    // ---- small things the pages say ---------------------------------------------------------------------------------------

    /** Pure: a place in words: 1st, 2nd, 3rd, 11th, 21st. */
    public static String ordinal(int n) {
        if (n <= 0) return "";
        int t = n % 100;
        String s = t >= 11 && t <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + s;
    }

    /** Pure: a share in %, rounded, of part in whole (0 with none). */
    public static int pct(int part, int whole) {
        return whole <= 0 || part < 0 ? 0 : Math.round(100f * part / whole);
    }

    /** Pure: a number a game, two places ("1.67"); "" when not known. */
    public static String perGame(int n, int games) {
        if (n < 0 || games <= 0) return "";
        return String.format(Locale.UK, "%.2f", n / (float) games);
    }

    /** Pure: a stat's value read as a number ("54%" 54, "1.32" 1.32, "12 (4)" 12); NaN for none. */
    public static double number(String v) {
        if (v == null) return Double.NaN;
        String s = v.trim();
        int i = 0;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.' || s.charAt(i) == '-' && i == 0)) i++;
        if (i == 0) return Double.NaN;
        try {
            return Double.parseDouble(s.substring(0, i));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static String up(String s) {
        return s == null ? "" : s.toUpperCase(Locale.UK);
    }

    /** Pure: the pages of a set as they'd play in ms (the log, the tests): those that fit, in order. */
    public static List<Integer> plan(Facts f, Set<String> photos, long ms) {
        List<Integer> all = pages(f, photos, null);
        return all.isEmpty() ? Collections.emptyList() : fit(all, ms);
    }
}
