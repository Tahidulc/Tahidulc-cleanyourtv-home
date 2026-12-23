package com.gathin.tvhomephone.home;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.MatchdayTakeover;
import com.gathin.tvhomephone.sports.Game;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Home style Cover's choices, pure (CoverHomeScreen lays them out, CoverHomeFragment reads what they are made from): the
 * featured things of its tall picture (the next game on the family's channels first when it kicks off within a day, then
 * the spotlight's films and series; five at most) with each one's words and buttons; the tiles under it (Live now,
 * Continue watching, Coming up, My list: only those with something to show); and Matchday: which of today's games of the
 * clubs the family follows takes the picture (MatchdayTakeover, the TV's rule), where it is in words, its latest scorer,
 * the other games being played for the scores list, and the count to kick-off in minutes and seconds.
 */
final class Cover {
    private Cover() {}

    static final int FILM = 0, SERIES = 1, GAME = 2;
    static final int MOST = 5, SCORES = 4;
    static final long HOUR_MS = 3_600_000L, DAY_MS = 24 * HOUR_MS;

    // ---- the tall picture -----------------------------------------------------------------------------------------------

    /** One featured thing. */
    static final class Feature {
        int kind;
        String key = "", label = "", title = "", sub = "", facts = "";
        /** Its picture's address (a film's or series' backdrop, else its poster); null for a game (its own poster). */
        String picture;
        boolean live, reminded, listed;
        long kickOff;
        String channel = "", channelLogo = "";
        /** A film or series. */
        Pick pick;
        /** A game on the family's channels. */
        ComingUp.Panel panel;

        /** The white button's words. */
        String first() {
            if (kind != GAME) return "Play";
            return live ? "Watch" : reminded ? "Reminder set" : "Remind me";
        }

        /** The second button's words. */
        String second() {
            return kind == GAME ? "Match page" : "My List";
        }
    }

    /** The small gold label over the title. */
    static String label(int kind, boolean live, String comp) {
        if (kind == FILM) return "TONIGHT'S FILM";
        if (kind == SERIES) return "NEW SERIES";
        String c = comp == null || comp.trim().isEmpty() ? "" : "  ·  " + comp.trim().toUpperCase(Locale.UK);
        return (live ? "LIVE NOW" : "COMING UP") + c;
    }

    /** Which fixture leads: one on now, else the next to start within a day; -1 for none. */
    static int nextGame(boolean[] live, long[] start, long now) {
        int n = live == null ? 0 : Math.min(live.length, start.length), best = -1;
        for (int i = 0; i < n; i++) if (live[i]) return i;
        for (int i = 0; i < n; i++) {
            if (start[i] <= now || start[i] - now > DAY_MS) continue;
            if (best < 0 || start[i] < start[best]) best = i;
        }
        return best;
    }

    /** The fixture that leads among Coming up's panels (nextGame); null for none. */
    static ComingUp.Panel lead(List<ComingUp.Panel> panels, long now) {
        int n = panels == null ? 0 : panels.size();
        boolean[] live = new boolean[n];
        long[] start = new long[n];
        for (int i = 0; i < n; i++) {
            ComingUp.Panel p = panels.get(i);
            live[i] = p.live && !p.over;
            start[i] = p.over ? 0 : p.start;
        }
        int at = nextGame(live, start, now);
        return at < 0 ? null : panels.get(at);
    }

    /** A film or series as the picture shows it. */
    static Feature title(Pick p, boolean listed) {
        Feature f = new Feature();
        f.kind = p.tv ? SERIES : FILM;
        f.key = (p.tv ? "tv:" : "mv:") + p.id + ":" + p.title;
        f.label = label(f.kind, false, null);
        f.title = p.title;
        f.sub = p.genre == null ? "" : p.genre;
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{p.vote > 0 ? Math.round(p.vote * 10) + "%" : "", p.year, p.length, p.cert}) {
            if (s == null || s.isEmpty()) continue;
            if (b.length() > 0) b.append("  ·  ");
            b.append(s);
        }
        f.facts = b.toString();
        f.picture = p.backdrop != null ? p.backdrop : p.poster;
        f.listed = listed;
        f.pick = p;
        return f;
    }

    /** A game on the family's channels as the picture shows it: its two names, the day and time, the channel. */
    static Feature game(ComingUp.Panel p, long now, ZoneId zone, boolean reminded) {
        Feature f = new Feature();
        f.kind = GAME;
        f.key = p.key == null ? "" : p.key;
        f.live = p.live && !p.over;
        f.label = label(GAME, f.live, p.comp);
        f.title = p.solo() ? p.title() : p.home + "\nv " + p.away;
        f.sub = f.live ? "On now" : fullDay(p.start, now, zone) + "  ·  " + ComingUp.clock(p.start, zone);
        f.kickOff = p.start;
        f.channel = p.channel == null ? "" : p.channel;
        f.channelLogo = p.channelLogo == null ? "" : p.channelLogo;
        f.reminded = reminded;
        f.panel = p;
        return f;
    }

    /** "Today", "Tomorrow", else the day in full: "Saturday 26 December". */
    static String fullDay(long start, long now, ZoneId zone) {
        ZonedDateTime at = Instant.ofEpochMilli(start).atZone(zone), today = Instant.ofEpochMilli(now).atZone(zone);
        long days = at.toLocalDate().toEpochDay() - today.toLocalDate().toEpochDay();
        if (days == 0) return "Today";
        if (days == 1) return "Tomorrow";
        return at.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK) + " " + at.getDayOfMonth() + " "
                + at.getMonth().getDisplayName(TextStyle.FULL, Locale.UK);
    }

    /** The featured things in order: the game (null for none), then the films and series; each once, MOST at most. */
    static List<Feature> featured(Feature game, List<Feature> picks) {
        List<Feature> out = new ArrayList<>();
        if (game != null) out.add(game);
        if (picks != null) {
            for (Feature f : picks) {
                if (out.size() >= MOST) break;
                boolean had = false;
                for (Feature o : out) had |= o.key.equals(f.key);
                if (!had) out.add(f);
            }
        }
        return out;
    }

    // ---- the tiles ------------------------------------------------------------------------------------------------------

    static final int T_LIVE = 0, T_CONTINUE = 1, T_COMING = 2, T_LIST = 3;

    /** One tile: a picture, a small label, a line and a quieter one. */
    static final class Tile {
        int kind;
        String label = "", head = "", detail = "", picture;
        /** How far in, 0 to 1; -1 for no line. */
        float progress = -1;
        /** LiveNow, Resume.Card, ComingUp.Panel, or null for My list. */
        Object what;
    }

    static Tile live(LiveNow l) {
        if (l == null) return null;
        Tile t = new Tile();
        t.kind = T_LIVE;
        t.label = "LIVE NOW";
        t.head = l.now == null || l.now.isEmpty() ? l.channel : l.now;
        t.detail = l.now == null || l.now.isEmpty() ? "" : l.channel;
        t.picture = l.picture == null || l.picture.isEmpty() ? (l.logo.isEmpty() ? null : l.logo) : l.picture;
        t.progress = l.progress;
        t.what = l;
        return t;
    }

    static Tile resume(Resume.Card k) {
        if (k == null) return null;
        Tile t = new Tile();
        t.kind = T_CONTINUE;
        t.label = "CONTINUE WATCHING";
        t.head = k.title;
        t.detail = k.line == null ? "" : k.line;
        t.picture = k.poster;
        t.progress = k.progress;
        t.what = k;
        return t;
    }

    static Tile coming(ComingUp.Panel p, long now, ZoneId zone) {
        if (p == null) return null;
        Tile t = new Tile();
        t.kind = T_COMING;
        t.label = "COMING UP";
        t.head = p.title();
        String when = p.live ? "On now" : ComingUp.day(p.start, now, zone, false) + " " + ComingUp.clock(p.start, zone);
        t.detail = p.channel == null || p.channel.isEmpty() ? when : when + "  ·  " + p.channel;
        t.what = p;
        return t;
    }

    /** My list: its first title "and 3 more", the count under it; null when it is empty. */
    static Tile list(List<Pick> mine) {
        if (mine == null || mine.isEmpty()) return null;
        Tile t = new Tile();
        t.kind = T_LIST;
        t.label = "MY LIST";
        Pick first = mine.get(0);
        t.head = mine.size() == 1 ? first.title : first.title + " and " + (mine.size() - 1) + " more";
        t.detail = mine.size() == 1 ? "1 film or show" : mine.size() + " films and shows";
        t.picture = first.backdrop != null ? first.backdrop : first.poster;
        return t;
    }

    /** The row: those with something to show, in their order (the next takes an empty one's place). */
    static List<Tile> tiles(Tile live, Tile resume, Tile coming, Tile list) {
        List<Tile> out = new ArrayList<>();
        for (Tile t : new Tile[]{live, resume, coming, list}) if (t != null) out.add(t);
        return out;
    }

    /** The next fixture for the Coming up tile: the first not over that is not the one the picture or Matchday has. */
    static ComingUp.Panel after(List<ComingUp.Panel> panels, String notKey) {
        if (panels == null) return null;
        for (ComingUp.Panel p : panels) if (!p.over && (notKey == null || !notKey.equals(p.key))) return p;
        return null;
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    static int state(Game g) {
        return g.state == Game.LIVE ? MatchdayTakeover.LIVE : g.state == Game.POST ? MatchdayTakeover.ENDED : MatchdayTakeover.BEFORE;
    }

    /**
     * When each game's full time was first seen, kept in ended by its id (a game seen being played, then over); a game
     * never seen being played is reckoned from its kick-off by the rule itself.
     */
    static void noteEnds(List<Game> games, Collection<String> wasLive, Map<String, Long> ended, long now) {
        if (games == null) return;
        for (Game g : games) {
            if (g == null || g.id == null) continue;
            if (g.state == Game.LIVE) wasLive.add(g.id);
            else if (g.state == Game.POST && wasLive.contains(g.id) && !ended.containsKey(g.id)) ended.put(g.id, now);
        }
    }

    /**
     * Which of today's games takes the picture: those of the clubs the family follows, in the family's own order of clubs
     * (MatchdayTakeover.pick: one being played, else the next to kick off, else the one that ended last). Null: the Cover.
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

    /** One side's latest scorer ("home" or "away") for under its name: "Vale 23'", "Okoro 67' (pen)"; "" for none. */
    static String scorer(Game g, String side) {
        String out = "";
        if (g.goals == null) return out;
        for (String[] s : g.goals) {
            if (s == null || s.length < 4 || !side.equals(s[3]) || s[1] == null || s[1].isEmpty()) continue;
            String minute = s[2] == null ? "" : s[2].trim();
            if (!minute.isEmpty() && !minute.endsWith("'")) minute += "'";
            String kind = s.length > 4 && s[4] != null && !s[4].isEmpty() ? " (" + s[4] + ")" : "";
            out = (s[1] + " " + minute).trim() + kind;
        }
        return out;
    }

    /** The other games being played (not the card's own), for the scores list: most of them at most. */
    static List<Game> others(List<Game> games, String cardId, int most) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (out.size() >= most) break;
            if (g == null || g.id == null || g.id.equals(cardId) || g.state != Game.LIVE) continue;
            out.add(g);
        }
        return out;
    }

    /** The count to kick-off inside its last hour, in minutes and seconds: "38:14", "00:07"; "" outside it. */
    static String countdown(long kickOff, long now) {
        long left = kickOff - now;
        if (left <= 0 || left > HOUR_MS) return "";
        long s = (left + 999L) / 1000L;
        return two(s / 60) + ":" + two(s % 60);
    }

    /** The count before its last hour: "3 h 12 min"; "" once inside it. */
    static String until(long kickOff, long now) {
        long left = kickOff - now;
        if (left <= HOUR_MS) return "";
        long m = (left + 59_999L) / 60_000L;
        return m % 60 == 0 ? m / 60 + " h" : m / 60 + " h " + m % 60 + " min";
    }

    private static String two(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    /** A club's colour ("c8102e") as a colour; a quiet slate when it has none. */
    static int kit(String hex) {
        try {
            if (hex != null && hex.length() == 6) return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException ignored) {
            // not a colour
        }
        return 0xFF3A3F4B;
    }
}
