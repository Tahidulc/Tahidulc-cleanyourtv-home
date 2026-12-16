package com.gathin.homefieldtv;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the scoreboard has said already, for as long as the app runs (not only one board's life): each event once, however
 * it arrives. The launcher can offer the same event twice (its half-time whistle line and its half-time card are two
 * paths, half a minute apart), and the live screen builds a new board on a channel change or coming back from the
 * background; neither may say an event again. Kept for a few hours by its event's identity (eventKey: the game, what
 * happened, the score, the minute and the player, never the words a path happened to use), the oldest let go past a few
 * hundred. Main thread only; cleared when the activity is made anew (TvActivity.onCreate: a new start, and each test's).
 */
final class BoardOnce {
    private BoardOnce() {}

    /** How long an event is remembered: longer than any game. */
    static final long KEEP_MS = 4 * 3_600_000L;
    /** The most remembered; the oldest go first. */
    static final int MOST = 600;

    private static final LinkedHashMap<String, Long> SEEN = new LinkedHashMap<>();

    /** Whether key is new at now (remembered then): false for one said within KEEP_MS; true for a null key (no identity). */
    static boolean first(String key, long now) {
        if (key == null || key.isEmpty()) return true;
        synchronized (SEEN) {
            for (Iterator<Map.Entry<String, Long>> it = SEEN.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Long> e = it.next();
                if (now - e.getValue() <= KEEP_MS && SEEN.size() <= MOST) break;
                it.remove();
            }
            Long at = SEEN.get(key);
            if (at != null && now - at <= KEEP_MS && now >= at) return false;
            SEEN.put(key, now);
            return true;
        }
    }

    /** Whether key was said within KEEP_MS of now (nothing remembered by asking). */
    static boolean said(String key, long now) {
        if (key == null || key.isEmpty()) return false;
        synchronized (SEEN) {
            Long at = SEEN.get(key);
            return at != null && now - at <= KEEP_MS && now >= at;
        }
    }

    /** Everything forgotten (a new start of the app's screen; the tests). */
    static void clear() {
        synchronized (SEEN) {
            SEEN.clear();
        }
    }

    // ---- an event's identity ---------------------------------------------------------------------------------------------

    private static final Pattern SCORE = Pattern.compile("(\\d{1,2})\\s*[-–—:]\\s*(\\d{1,2})"),
            MINUTE = Pattern.compile("(\\d{1,3})(?:\\s*\\+\\s*(\\d{1,2}))?\\s*['’]");

    /**
     * Pure: an alert's identity, the same whichever path brought it: the game and the moment for kick-off, the second
     * half, half and full time and the line-ups (said once a game); a goal by its game and score (its own key's score
     * when it has one); any other by its game and chip, the score, the minute and the player's last name as its words
     * have them; null for none to go by (no game) or a panel (the stats come by their own schedule).
     */
    static String eventKey(BoardDrop.Drop d) {
        if (d == null || d.panel != null || d.gameId == null || d.gameId.isEmpty()) return null;
        String g = d.gameId.trim();
        if (d.lineups) return g + "|lineups";
        String chip = norm(d.chip);
        switch (chip) {
            case "HALF TIME": return g + "|ht";
            case "FULL TIME": return g + "|ft";
            case "KICK-OFF": case "KICK OFF": return g + "|kickoff";
            case "SECOND HALF": return g + "|second";
            default: break;
        }
        // VAR's checks and decisions turn over into each other and are said by their own commentary's keys (VarExplained)
        if (d.varCheck || "VAR".equals(chip)) return null;
        if (d.addedMins > 0) return g + "|added|" + d.addedMins + "|" + norm(d.title) + "|" + norm(d.line);
        String score = score(d.key);
        if (score == null) score = score(d.title);
        if ("GOAL".equals(chip)) {
            if (score != null) return g + "|goal|" + score;
            return g + "|goal|" + norm(d.title) + "|" + norm(d.line);
        }
        String said = (nz(d.title) + " " + nz(d.line)).trim();
        String minute = minute(said);
        String who = player(d.line);
        if (who.isEmpty()) who = player(d.title);
        if (minute == null && who.isEmpty()) return g + "|" + chip + "|" + norm(said) + "|" + norm(d.line2);
        // (a substitution's side: both clubs may change at the same minute; any other's paths may not agree on it)
        String side = "SUBSTITUTION".equals(chip) ? String.valueOf(d.side) : "";
        return g + "|" + chip + "|" + side + "|" + (score == null ? "" : score) + "|" + (minute == null ? "" : minute) + "|" + who;
    }

    /** Pure: the score in some words ("Whitebrook 1–0 Riverside", "401|1–0": "1-0"), null for none. */
    static String score(String s) {
        if (s == null) return null;
        Matcher m = SCORE.matcher(s);
        String found = null;
        while (m.find()) found = Integer.parseInt(m.group(1)) + "-" + Integer.parseInt(m.group(2));
        return found;
    }

    /** Pure: the first minute in some words ("Salah 67'", "45 + 2'": "45+2"), null for none. */
    static String minute(String s) {
        if (s == null) return null;
        Matcher m = MINUTE.matcher(s);
        if (!m.find()) return null;
        return Integer.parseInt(m.group(1)) + (m.group(2) == null ? "" : "+" + Integer.parseInt(m.group(2)));
    }

    /** Pure: the player's last name in a line ("Mohamed Salah 67'", "🟥 Salah 67'": "salah"), "" for none. */
    static String player(String line) {
        String words = nz(line).replaceAll("\\d{1,3}(\\s*\\+\\s*\\d{1,2})?\\s*['’]", " ").replaceAll("[^\\p{L}\\s.'-]", " ").trim();
        if (words.isEmpty()) return "";
        String[] parts = words.split("\\s+");
        String last = parts[parts.length - 1].replaceAll("^[.'-]+|[.'-]+$", "");
        return last.toLowerCase(Locale.ROOT);
    }

    private static String norm(String s) {
        return nz(s).replace('–', '-').replace('—', '-').replaceAll("\\s+", " ").trim().toUpperCase(Locale.ROOT);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
