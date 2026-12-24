package com.gathin.tvhomephone.sports;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The football game a TV programme is showing, for the player's Match night tile: the guide's title and description
 * ("Live Champions League: AEK Athens v Real Madrid") matched to one of today's games in the competitions the app
 * reads, by both clubs' names (ESPN's full and short names, the usual short forms such as "Man Utd") and the kick-off
 * falling inside the programme. Nothing is guessed from one club alone.
 */
public final class OnAir {
    private OnAir() {}

    /** "X v Y", "X vs Y", "X vs. Y", "X versus Y": what a fixture's title looks like. */
    private static final Pattern FIXTURE = Pattern.compile("\\S\\s+(v|vs\\.?|versus)\\s+\\S", Pattern.CASE_INSENSITIVE);

    /** Words that tell two clubs apart badly ("Manchester City", "Leicester City"), left out of a name's own words. */
    private static final Set<String> COMMON = new HashSet<>(java.util.Arrays.asList("city", "united", "town", "real", "club",
            "sporting", "athletic", "athletico", "rovers", "county", "wanderers", "albion", "olympique", "saint", "sport",
            "deportivo", "borussia", "football", "calcio", "association", "de", "la", "le", "the", "and", "fc", "cf", "sc", "ac",
            "afc", "united", "hotspur", "rangers", "celtic", "villa"));

    /** Whether a title reads as a fixture ("Arsenal v Chelsea"). Pure. */
    public static boolean looksLikeFixture(String text) {
        return text != null && FIXTURE.matcher(text).find();
    }

    /** Today's games (and yesterday's, for a programme running past midnight) in every competition read. Off the main thread. */
    public static List<Game> today(long freshMs) {
        List<Game> out = new ArrayList<>();
        java.util.Set<String> ids = new HashSet<>();
        for (LocalDate day : days(System.currentTimeMillis(), ZoneId.systemDefault(), java.time.LocalTime.now().getHour() < 4)) {
            for (String[] l : Espn.LEAGUES) {
                for (Game g : Espn.scoreboard(l[0], day, freshMs)) if (g.id == null || ids.add(g.id)) out.add(g);
            }
            // The competitions followed for a game found in the day's whole list (Espn.follow): read as the rest are.
            for (String slug : Espn.followed()) {
                for (Game g : Espn.scoreboard(slug, day, freshMs)) if (g.id == null || ids.add(g.id)) out.add(g);
            }
        }
        return out;
    }

    /**
     * Every football game on now or today in every competition the scores have, beyond those today() reads: the day's
     * whole list (Espn.world), without the games already in known. For the game a channel shows that no competition
     * followed has, and for Choose a game's list. About a megabyte a day read: off the main thread, and only where it
     * can help.
     */
    public static List<Game> world(List<Game> known, long freshMs) {
        List<Game> out = new ArrayList<>();
        java.util.Set<String> ids = new HashSet<>();
        if (known != null) for (Game g : known) if (g != null && g.id != null) ids.add(g.id);
        for (LocalDate day : days(System.currentTimeMillis(), ZoneId.systemDefault(), java.time.LocalTime.now().getHour() < 4)) {
            for (Game g : Espn.world(day, freshMs)) {
                if (g == null || g.id == null || !ids.add(g.id)) continue;
                out.add(g);
            }
        }
        return out;
    }

    /** How long after its kick-off a game in the day's whole list may still be on (extra time, a late start). */
    public static final long WORLD_ON_MS = 170 * 60_000L;

    /**
     * Pure: the games of the day's whole list that can be on a channel at when: not over, and live or kicking off from
     * within soon of now to WORLD_ON_MS ago (the list is read every few minutes: a game's own state may be behind).
     */
    public static List<Game> onNow(List<Game> games, long when, long soon) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (g == null || g.id == null || g.state == Game.POST) continue;
            if (g.state == Game.LIVE || (g.kickoff > 0 && g.kickoff - when <= soon && when - g.kickoff <= WORLD_ON_MS)) out.add(g);
        }
        return out;
    }

    /**
     * Pure: the one game of the competition a live programme names when it names no clubs ("Live: EFL League One"),
     * its kick-off in the programme's time; null when the title names none, is a review or another sport, or two of
     * the competition's games are on (not guessed).
     */
    public static Game liveCompetitionGame(String title, long start, long stop, List<Game> games) {
        String comp = com.gathin.broadcast.WorldLeagues.liveCompetition(clean(title));
        if (comp == null || games == null) return null;
        Game one = null;
        for (Game g : games) {
            if (g == null || !comp.equals(g.slug) || !inTime(g, start, stop)) continue;
            if (one != null) return null;
            one = g;
        }
        return one;
    }

    /**
     * Pure: the days whose games can be on now: the phone's own day (and yesterday before 4am, for a game past
     * midnight), and the day in GMT when that is another (a phone set to a time zone far from Britain's).
     */
    public static List<LocalDate> days(long now, ZoneId zone, boolean early) {
        List<LocalDate> out = new ArrayList<>();
        java.time.Instant at = java.time.Instant.ofEpochMilli(now);
        LocalDate own = at.atZone(zone).toLocalDate(), gmt = at.atZone(java.time.ZoneOffset.UTC).toLocalDate();
        out.add(own);
        if (early) out.add(own.minusDays(1));
        if (!out.contains(gmt)) out.add(gmt);
        return out;
    }

    /**
     * How long before a programme's start its game may kick off: half an hour of build-up the other way, and an hour
     * more for a guide an hour out (a provider's guide given in the wrong time zone, CET as GMT): its game is still found.
     */
    static final long BEFORE_MS = 90 * 60_000L;

    /** Pure: whether a game's kick-off falls in a programme's time (start and stop 0: any time). */
    static boolean inTime(Game g, long start, long stop) {
        return !(start > 0 && stop > start && (g.kickoff < start - BEFORE_MS || g.kickoff > stop));
    }

    /**
     * The game this programme shows, or null: both clubs named in its title or description, the kick-off from half an
     * hour before the programme starts to its end (start and stop 0: any time today), the nearest kick-off winning.
     * Pure.
     */
    public static Game match(String title, String desc, long start, long stop, List<Game> games) {
        if (games == null || games.isEmpty()) return null;
        String text = words(title, desc);
        Game best = null;
        long bestGap = Long.MAX_VALUE;
        for (Game g : games) {
            if (g == null) continue;
            if (!inTime(g, start, stop)) continue;
            if (!named(text, g.homeFull, g.homeName, g.home) || !named(text, g.awayFull, g.awayName, g.away)) continue;
            long gap = start > 0 ? Math.abs(g.kickoff - start) : 0;
            if (best == null || gap < bestGap) {
                best = g;
                bestGap = gap;
            }
        }
        return best;
    }

    /**
     * As match, and failing that one club named in a programme that reads as a fixture ("Live: England v Croatia" where
     * the other side's name reads in a way of its own): the one game in the programme's time naming either club; null
     * when none, or more than one would do. Pure.
     */
    public static Game matchEither(String title, String desc, long start, long stop, List<Game> games) {
        Game both = match(title, desc, start, stop, games);
        if (both != null || games == null) return both;
        if (!looksLikeFixture(title) && !looksLikeFixture(desc)) return null;
        String text = words(title, desc);
        Game one = null;
        for (Game g : games) {
            if (g == null) continue;
            if (!inTime(g, start, stop)) continue;
            if (!named(text, g.homeFull, g.homeName, g.home) && !named(text, g.awayFull, g.awayName, g.away)) continue;
            if (one != null && one != g) return null;
            one = g;
        }
        return one;
    }

    /** A programme's title and description as one cleaned line, the usual short forms read as the clubs' names. */
    private static String words(String title, String desc) {
        String text = " " + clean((title == null ? "" : title) + " " + (desc == null ? "" : desc)) + " ";
        for (String[] a : Channels.ALIASES) text = text.replace(" " + a[0] + " ", " " + a[1] + " ");
        return text;
    }

    /** Whether the text names the club: its full or short name as words, else one of its own long words. */
    static boolean named(String text, String full, String shortName, String abbreviation) {
        for (String n : new String[]{full, shortName}) {
            String c = clean(n);
            if (c.length() >= 3 && text.contains(" " + c + " ")) return true;
        }
        // A three-letter short form only as itself in capitals would be too loose ("MAN", "LIV"): words of four letters
        // or more that are the club's own ("madrid", "athens", "arsenal").
        for (String n : new String[]{full, shortName}) {
            for (String w : clean(n).split(" ")) {
                if (w.length() < 4 || COMMON.contains(w)) continue;
                if (text.contains(" " + w + " ")) return true;
            }
        }
        String ab = clean(abbreviation);
        return ab.length() >= 3 && ab.length() <= 4 && text.contains(" " + ab + " ") && ab.equals(clean(shortName));
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}");

    /**
     * Pure: accents gone and the letters no accent makes read as plain ones ("Bodø" as "Bodo", "Beşiktaş" as "Besiktas",
     * "Łódź" as "Lodz"), in lower case: a club named the same in a guide, a channel and ESPN.
     */
    public static String fold(String s) {
        if (s == null) return "";
        String t = MARKS.matcher(java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD)).replaceAll("").toLowerCase(Locale.ROOT);
        StringBuilder b = null;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            String r = c == 'ø' ? "o" : c == 'æ' ? "ae" : c == 'œ' ? "oe" : c == 'ß' ? "ss" : c == 'đ' ? "d" : c == 'ł' ? "l"
                    : c == 'ı' ? "i" : c == 'þ' ? "th" : c == 'ð' ? "d" : null;
            if (r == null && b == null) continue;
            if (b == null) b = new StringBuilder(t.substring(0, i));
            b.append(r != null ? r : String.valueOf(c));
        }
        return b == null ? t : b.toString();
    }

    /** Lower case, accents and punctuation gone, " fc" left out, single spaces. */
    static String clean(String s) {
        if (s == null) return "";
        String t = fold(s).replace("&", " and ").replaceAll("[^a-z0-9' ]", " ").replace("'", "");
        t = (" " + t + " ").replace(" fc ", " ").replace(" afc ", " ");
        return t.replaceAll("\\s+", " ").trim();
    }
}
