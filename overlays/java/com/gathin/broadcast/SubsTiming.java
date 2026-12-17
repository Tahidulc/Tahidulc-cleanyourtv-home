package com.gathin.broadcast;

import java.util.Locale;

/**
 * When a substitution comes out beside the scoreboard, the same on the TV and the phone: as the picture shows it, not
 * minutes after. The match data is read every half minute while the game is in play, so a substitution is known soon
 * after it is made; one known before the picture has reached its minute waits for it (the board's clock is in step with
 * the picture); and the channel's own graphic for it (grown out of its scoreboard and read off the picture: BugWatch)
 * brings it at once: the data is read there and then, and again every few seconds until the substitution is in it.
 *
 * <p>Pure: the apps keep the state, this says what to do.
 */
public final class SubsTiming {
    private SubsTiming() { }

    /** The match data read this often while the game is in play. */
    public static final long LIVE_READ_MS = 30_000L;
    /** After the channel showed a substitution: this long, the data read every SEEN_READ_MS and a substitution out at once. */
    public static final long SEEN_MS = 90_000L, SEEN_READ_MS = 8_000L;
    /** A substitution waiting for the picture to reach its minute waits this long at most (a clock gone wrong never keeps it). */
    public static final long MOST_WAIT_MS = 120_000L;
    /** A club's substitutions waiting to come out are joined by its others of their minute read within this long of them. */
    public static final long JOIN_MS = 90_000L;

    /**
     * Pure: a substitution's minute as the data writes it ("71", "90+3", "71'") as seconds into the game, half way through
     * that minute (the 71st minute is the clock's 70:00 to 70:59: 70:30); -1 when it has none.
     */
    public static int secondsOf(String minute) {
        if (minute == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)(?:'?\\s*\\+\\s*(\\d+))?").matcher(minute);
        if (!m.find()) return -1;
        int total = Integer.parseInt(m.group(1)) + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
        return total <= 0 ? -1 : (total - 1) * 60 + 30;
    }

    /** Pure: the board's clock ("70:41") as seconds into the game; -1 when it shows none. */
    public static int clockSeconds(String clock) {
        if (clock == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+):(\\d{2})").matcher(clock);
        return m.find() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    /**
     * Pure: whether a substitution at minute may come out now: the picture has shown it (the board's clock past the end of
     * its minute, never part way through: the change can come late in it, and it is no spoiler only once it is on the
     * picture), the clock is not known, the channel has just shown one (seen), or it has waited its longest.
     */
    public static boolean due(String minute, int boardSeconds, boolean seen, long waitedMs) {
        if (seen || waitedMs >= MOST_WAIT_MS) return true;
        int at = secondsOf(minute);
        return at < 0 || boardSeconds < 0 || boardSeconds >= at + 30;
    }

    /**
     * Pure: whether the words read off a graphic of the channel's (BugWatch.words) are a substitution's: SUB, SUBS,
     * SUBSTITUTION; or ON with OFF, IN with OUT.
     */
    public static boolean onScreen(String words) {
        if (words == null || words.isEmpty()) return false;
        String[] t = words.toUpperCase(Locale.ROOT).split("[^\\p{L}]+");
        boolean on = false, off = false, in = false, out = false;
        for (String w : t) {
            if (w.equals("SUB") || w.equals("SUBS") || w.startsWith("SUBSTIT")) return true;
            if (w.equals("ON")) on = true;
            if (w.equals("OFF")) off = true;
            if (w.equals("IN")) in = true;
            if (w.equals("OUT")) out = true;
        }
        return on && off || in && out;
    }

    /**
     * Pure: what a substitution is known by in a game, so it comes out once (the event as FotMob's is read: {type,
     * minute, home, one player, their id, the other, their id}): its two players whichever way round, each by id (else
     * by name), and never its minute, which the data can put right a minute later (20' then 21' had brought the same
     * change out twice).
     */
    public static String key(String gameId, String[] e) {
        String a = who(e, 3, 4), b = who(e, 5, 6);
        return gameId + "|sub|" + (a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a);
    }

    /**
     * Pure: whether a club's substitutions just read (its side and minute as the data writes them: {type, minute, side,
     * ...}, side "home"/"away" or "1"/"0") belong with its substitutions read a little earlier and still waiting to come
     * out (waiting): the same side in the same minute ("63" and "63'" alike), so a double or triple change the data gave
     * one read at a time comes out as one pop-up, never as several.
     */
    public static boolean joins(String[] fresh, String[] waiting) {
        if (fresh == null || waiting == null || fresh.length < 3 || waiting.length < 3) return false;
        String a = fresh[2] == null ? "" : fresh[2].trim(), b = waiting[2] == null ? "" : waiting[2].trim();
        if (a.isEmpty() || !a.equals(b)) return false;
        int m = secondsOf(fresh[1]);
        return m >= 0 && m == secondsOf(waiting[1]);
    }

    /**
     * Pure: a club's waiting substitutions with those just read added after them, each change once (by its players: key),
     * in the order they came; null when they do not all fit in most (the rest then come out on their own).
     */
    public static java.util.List<String[]> joined(java.util.List<String[]> waiting, java.util.List<String[]> fresh, int most) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (java.util.List<String[]> l : java.util.Arrays.asList(waiting, fresh)) {
            if (l == null) continue;
            for (String[] e : l) if (e != null && seen.add(key("", e))) out.add(e);
        }
        return out.size() > most ? null : out;
    }

    private static String who(String[] e, int name, int id) {
        String i = e != null && e.length > id && e[id] != null ? e[id].trim() : "";
        if (!i.isEmpty() && !"0".equals(i)) return "#" + i;
        String n = e != null && e.length > name && e[name] != null ? e[name] : "";
        return n.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
    }
}
