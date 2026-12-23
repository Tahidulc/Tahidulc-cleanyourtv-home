package com.gathin.homefieldtv;

import com.gathin.broadcast.MatchdayTakeover;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.GameClock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home style Cover as words and choices, with nothing of Android in it (the tests read it; FrontPage fills it from the
 * app and FrontView draws it): what is featured in the big picture and in what order, each featured thing's buttons, the
 * strip's four tiles and what stands in for one with nothing to show, which of the family's games takes the picture
 * (MatchdayTakeover) and the panel's words for it, the other games' scores line, and the clocks' figures written into a
 * buffer the view keeps (nothing made a tick).
 */
final class Front {
    private Front() {}

    /** What a featured thing is. */
    static final int FILM = 0, SERIES = 1, ON_NOW = 2, GAME = 3;
    /** The buttons. */
    static final int PLAY = 0, LIST = 1, DETAILS = 2, WATCH = 3, GUIDE = 4, REMIND = 5, MATCH_PAGE = 6;
    /** The strip's tiles, and what stands in for one with nothing to show: another channel on now, a film or series. */
    static final int T_LIVE = 0, T_CONTINUE = 1, T_COMING = 2, T_LIST = 3, T_ON_NOW = 4, T_TITLE = 5;
    /** At most this many featured things (the page dots), and tiles in the strip. */
    static final int MOST = 5, TILES = 4;
    static final long HOUR_MS = 3_600_000L, DAY_MS = 24 * HOUR_MS;
    /** The scores line shows this many games at most, and a club's scorers under its name this many (the latest). */
    static final int SCORES = 4, SCORERS = 3;

    // ---- the big picture ------------------------------------------------------------------------------------------------

    /** One featured thing: a film, a series, a programme on now or a game on the family's channels. */
    static final class Feature {
        int kind;
        String key = "";
        /** The small gold line, the big title, the line under it, and the two lines of description. */
        String label = "", title = "", sub = "", desc = "";
        /** A film's or series' rating as a match ("95%", "" for none: value is its number) and its facts (year, genre, length). */
        String rating = "";
        int ratingValue;
        String[] facts = {};
        /** Its picture's address ("" for none); upright: a poster only, shown whole at the side, never stretched. */
        String picture = "";
        boolean upright;
        /** A film or series part-watched (Resume), in My List (a tick); a game on now, its reminder set, its kick-off. */
        boolean resume, listed, live, reminded;
        long kickOff;
        /** A game's clubs (their crests and colours: the picture when it has no poster), and its channel. */
        String crestA = "", crestB = "", channelLogo = "";
        int kitA, kitB;
        /** What it is to the app: a title, a channel or a Coming up panel. */
        Object what;

        int[] buttons() {
            if (kind == ON_NOW) return ON_NOW_BUTTONS;
            if (kind == GAME) return live ? LIVE_GAME_BUTTONS : GAME_BUTTONS;
            return TITLE_BUTTONS;
        }

        /** A button's words as it stands. */
        String words(int button) {
            switch (button) {
                case PLAY: return resume ? "Resume" : "Play";
                case LIST: return "My List";
                case DETAILS: return "Details";
                case WATCH: return "Watch";
                case GUIDE: return "Guide";
                case REMIND: return reminded ? "Reminder set" : "Remind me";
                default: return "Match page";
            }
        }
    }

    private static final int[] TITLE_BUTTONS = {PLAY, LIST, DETAILS}, ON_NOW_BUTTONS = {WATCH, GUIDE},
            GAME_BUTTONS = {REMIND, MATCH_PAGE}, LIVE_GAME_BUTTONS = {WATCH, MATCH_PAGE};

    /** The small gold line over a featured thing's title (comp: a game's competition). */
    static String label(int kind, boolean live, String comp) {
        if (kind == FILM) return "TONIGHT'S FILM";
        if (kind == SERIES) return "NEW SERIES";
        if (kind == ON_NOW) return "LIVE NOW";
        String c = comp == null ? "" : comp.trim().toUpperCase(java.util.Locale.UK);
        String head = live ? "LIVE NOW" : "COMING UP";
        return c.isEmpty() ? head : head + "  ·  " + c;
    }

    /**
     * Which game on the family's channels leads the featured things: one on now (the first), else the next to start
     * within a day; -1 for none.
     */
    static int nextGame(boolean[] live, long[] start, long now) {
        int n = live == null ? 0 : Math.min(live.length, start.length), best = -1;
        for (int i = 0; i < n; i++) if (live[i]) return i;
        for (int i = 0; i < n; i++) {
            if (start[i] <= now || start[i] - now > DAY_MS) continue;
            if (best < 0 || start[i] < start[best]) best = i;
        }
        return best;
    }

    /**
     * The featured things in order: the game on the family's channels (null for none), the spotlight's films and series,
     * then programmes on now while there is room; each once, MOST at most.
     */
    static List<Feature> featured(Feature game, List<Feature> picks, List<Feature> onNow) {
        List<Feature> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (game != null && seen.add(game.key)) out.add(game);
        add(out, seen, picks);
        add(out, seen, onNow);
        return out;
    }

    private static void add(List<Feature> out, Set<String> seen, List<Feature> more) {
        if (more == null) return;
        for (Feature f : more) {
            if (out.size() >= MOST) return;
            if (f != null && seen.add(f.key)) out.add(f);
        }
    }

    /** A rating out of ten as a match ("95%"); "" for none. */
    static String percent(float outOfTen) {
        int v = Math.round(outOfTen * 10f);
        return v <= 0 ? "" : Math.min(100, v) + "%";
    }

    // ---- the strip ------------------------------------------------------------------------------------------------------

    /** One tile of the strip. */
    static final class Tile {
        int kind;
        String key = "";
        String label = "", head = "", detail = "";
        /** How far through (0 to 1), under its picture; -1 for no line. dot: the red dot of something on now. */
        float progress = -1f;
        boolean dot;
        /** Its picture: one wide picture, or a game's two crests on its clubs' colours, or up to three posters. */
        String picture = "", crestA = "", crestB = "";
        int kitA, kitB;
        String[] posters = {};
        Object what;
    }

    /**
     * The strip's tiles: Live now, Continue watching, Coming up and My List, each in its place; one with nothing to show
     * (null) gives its place to the next of the stand-ins not already there, and with none left the others close up.
     */
    static Tile[] tiles(Tile live, Tile resume, Tile coming, Tile list, List<Tile> standIns) {
        Tile[] want = {live, resume, coming, list};
        Set<String> seen = new HashSet<>();
        for (Tile t : want) if (t != null) seen.add(t.kind + "|" + t.key);
        List<Tile> out = new ArrayList<>();
        int next = 0;
        for (Tile t : want) {
            while (t == null && standIns != null && next < standIns.size()) {
                Tile s = standIns.get(next++);
                if (s != null && seen.add(s.kind + "|" + s.key)) t = s;
            }
            if (t != null) out.add(t);
        }
        return out.toArray(new Tile[0]);
    }

    /** "38 min left", "1 h 12 min left". */
    static String left(long ms) {
        return span(ms) + " left";
    }

    /** "38 min", "1 h 12 min", "2 h" (a minute at least). */
    static String span(long ms) {
        long m = Math.max(1, (ms + 59_999L) / 60_000L);
        if (m < 60) return m + " min";
        return m % 60 == 0 ? m / 60 + " h" : m / 60 + " h " + m % 60 + " min";
    }

    /** My List's line: its first title "and 3 more". */
    static String andMore(String first, int count) {
        return count <= 1 ? first : first + " and " + (count - 1) + " more";
    }

    /** My List's count: "1 film or show", "12 films and shows". */
    static String listCount(int count) {
        return count == 1 ? "1 film or show" : count + " films and shows";
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    static int state(Game g) {
        return g.state == Game.LIVE ? MatchdayTakeover.LIVE : g.state == Game.POST ? MatchdayTakeover.ENDED : MatchdayTakeover.BEFORE;
    }

    /**
     * Which of today's games takes the picture: those of the clubs the family follows, in the family's own order of clubs
     * (MatchdayTakeover.pick: one being played, else the next to kick off, else the one that ended last). endedAt: when
     * each game's full time was first seen, by its id (none: reckoned from its kick-off). Null: The Cover stays.
     */
    static Game takeover(List<Game> games, Collection<String> clubs, Map<String, Long> endedAt, long now) {
        if (games == null || clubs == null || clubs.isEmpty()) return null;
        List<Game> mine = new ArrayList<>();
        for (String club : clubs) {
            for (Game g : games) {
                if (g == null || g.id == null || mine.contains(g)) continue;
                if (club.equals(g.homeId) || club.equals(g.awayId)) mine.add(g);
            }
        }
        int n = mine.size();
        int[] state = new int[n];
        long[] kick = new long[n], ended = new long[n];
        for (int i = 0; i < n; i++) {
            Game g = mine.get(i);
            state[i] = state(g);
            kick[i] = g.kickoff;
            Long e = endedAt == null ? null : endedAt.get(g.id);
            ended[i] = e == null ? 0 : e;
        }
        int at = MatchdayTakeover.pick(state, kick, ended, now);
        return at < 0 ? null : mine.get(at);
    }

    /** Where a game is, in words: First half, Half time, Second half, Extra time, Penalties, Full time ("" before it). */
    static String period(Game g) {
        if (g.state == Game.POST) return "Full time";
        if (g.state != Game.LIVE) return "";
        if (g.halftime) {
            // a break: the half's, or the one before extra time or the shoot-out
            if (g.period >= 5) return "Penalties";
            if (g.period >= 3 || (g.period == 2 && g.clock >= 89 * 60)) return "Extra time";
            return "Half time";
        }
        if (g.period >= 5) return "Penalties";
        if (g.period >= 3) return "Extra time";
        if (g.period == 2) return "Second half";
        if (g.period <= 0 && g.clock >= 45 * 60 && Game.minute(g.detail) > 45) return "Second half";
        return "First half";
    }

    /** One side's scorers ("home" or "away") for under its name: "Vale 23'", "Okoro 67' (pen)", the latest most of them. */
    static String[] scorers(List<String[]> goals, String side, int most) {
        List<String> out = new ArrayList<>();
        if (goals != null) {
            for (String[] g : goals) {
                if (g == null || g.length < 4 || !side.equals(g[3]) || g[1] == null || g[1].isEmpty()) continue;
                String minute = g[2] == null ? "" : g[2].trim();
                if (!minute.isEmpty() && !minute.endsWith("'")) minute += "'";
                String kind = g.length > 4 && g[4] != null && !g[4].isEmpty() ? " (" + g[4] + ")" : "";
                out.add((g[1] + " " + minute).trim() + kind);
            }
        }
        int from = Math.max(0, out.size() - Math.max(0, most));
        return out.subList(from, out.size()).toArray(new String[0]);
    }

    /** The other games being played in the competitions switched on (on: by a competition's slug), not the panel's own. */
    static List<Game> others(List<Game> games, String panelId, java.util.function.Predicate<String> on, int most) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (out.size() >= most) break;
            if (g == null || g.id == null || g.id.equals(panelId) || g.state != Game.LIVE) continue;
            if (on != null && !on.test(g.slug)) continue;
            out.add(g);
        }
        return out;
    }

    /** The Matchday panel's game as it stands: its words, and what its clock shows between the feed's reads. */
    static final class Match {
        Game game;
        /** MatchdayTakeover's BEFORE, LIVE or ENDED. */
        int state;
        long kickOff;
        String comp = "", compLogo = "", home = "", away = "", homeLogo = "", awayLogo = "", homeGoals = "0", awayGoals = "0";
        /** The period in words, the kick-off's time ("20:00"), and the channel that has it ("" for none: no Watch). */
        String period = "", kick = "", channel = "";
        int homeKit, awayKit;
        String[] homeScorers = {}, awayScorers = {};
        /**
         * running: its clock goes (not before, at a break or after). In added time the clock stands at the period's end
         * (fixed, "45:00") with the minutes added beside it (added, "+2"); otherwise both "" and the clock ticks.
         */
        boolean running;
        String fixed = "", added = "";
        /** What Watch plays (the channel found for it; null for none). */
        Object watch;
    }

    /** A game as the panel shows it at now (the scoreboard's own clock: GameClock). */
    static Match match(Game g, long now, java.time.ZoneId zone) {
        Match m = new Match();
        m.game = g;
        m.state = state(g);
        m.kickOff = g.kickoff;
        m.comp = g.leagueName == null ? "" : g.leagueName;
        m.compLogo = g.leagueLogo == null ? "" : g.leagueLogo;
        m.home = g.homeName != null ? g.homeName : g.home == null ? "" : g.home;
        m.away = g.awayName != null ? g.awayName : g.away == null ? "" : g.away;
        m.homeLogo = g.homeLogo == null ? "" : g.homeLogo;
        m.awayLogo = g.awayLogo == null ? "" : g.awayLogo;
        m.homeGoals = String.valueOf(g.homeScore);
        m.awayGoals = String.valueOf(g.awayScore);
        m.homeKit = hex(g.homeColor);
        m.awayKit = hex(g.awayColor);
        m.period = period(g);
        m.kick = com.gathin.broadcast.ComingUp.clock(g.kickoff, zone);
        m.homeScorers = scorers(g.goals, "home", SCORERS);
        m.awayScorers = scorers(g.goals, "away", SCORERS);
        String[] shown = GameClock.show(g, now);
        m.running = shown != null;
        if (shown != null && !shown[1].isEmpty()) {
            m.fixed = shown[0];
            m.added = shown[1];
        }
        return m;
    }

    /** One of the scores line's games. */
    static final class Score {
        Game game;
        String home = "", away = "", homeLogo = "", awayLogo = "", score = "";
        /** Standing words in its clock's place: "HT", or a clock in added time ("45:00 +2"); "" while its clock ticks. */
        String words = "", fixed = "";
        boolean running;
    }

    static Score score(Game g, long now) {
        Score s = new Score();
        s.game = g;
        s.home = g.home != null && !g.home.isEmpty() ? g.home : g.homeName == null ? "" : g.homeName;
        s.away = g.away != null && !g.away.isEmpty() ? g.away : g.awayName == null ? "" : g.awayName;
        s.homeLogo = g.homeLogo == null ? "" : g.homeLogo;
        s.awayLogo = g.awayLogo == null ? "" : g.awayLogo;
        s.score = g.homeScore + "–" + g.awayScore;
        String[] shown = GameClock.show(g, now);
        s.running = shown != null;
        if (shown == null) {
            s.words = g.halftime ? "HT" : g.detail == null ? "" : g.detail;
        } else if (!shown[1].isEmpty()) {
            s.fixed = shown[0];
            s.words = shown[0] + " " + shown[1];
        }
        return s;
    }

    /** A club's colour ("ffcc00") as a colour; 0 when none is given. */
    static int hex(String colour) {
        if (colour == null || colour.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(colour, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- the clocks -----------------------------------------------------------------------------------------------------

    /** A running clock's figures written into buf ("67:23", "104:05"); its length. Nothing made. */
    static int clock(char[] buf, long seconds) {
        long s = Math.max(0, seconds), m = s / 60;
        int n = 0;
        if (m >= 100) buf[n++] = (char) ('0' + (m / 100) % 10);
        buf[n++] = (char) ('0' + (m / 10) % 10);
        buf[n++] = (char) ('0' + m % 10);
        buf[n++] = ':';
        buf[n++] = (char) ('0' + (s % 60) / 10);
        buf[n++] = (char) ('0' + s % 10);
        return n;
    }

    /**
     * The count to kick-off inside its last hour, in minutes and seconds, written into buf ("43:07", "00:09"); its
     * length, 0 outside that hour (before it the words of until(), after it nothing). Nothing made.
     */
    static int countdown(char[] buf, long kickOff, long now) {
        long left = kickOff - now;
        if (left <= 0 || left > HOUR_MS) return 0;
        return clock(buf, (left + 999L) / 1000L);
    }

    /** The count to kick-off before its last hour: "3 h 12 min"; "" once inside it. */
    static String until(long kickOff, long now) {
        long left = kickOff - now;
        return left <= HOUR_MS ? "" : span(left);
    }
}
