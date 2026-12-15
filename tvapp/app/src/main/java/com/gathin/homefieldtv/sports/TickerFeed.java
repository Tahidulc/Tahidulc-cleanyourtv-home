package com.gathin.homefieldtv.sports;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Today's games for the score ticker (com.gathin.broadcast.ScoreTicker), from the scoreboards the app has read already
 * and nothing more: ESPN's answers kept in memory (Espn.kept: the board's own competition every 20 seconds, every
 * competition when the board looks for its game, the Sports page's reads), never a read of its own. A competition read
 * longer ago than STALE_MS is left out (real scores only). A live game's minute is carried on from when it was read (to
 * the half's end at most), so the ticker counts on between reads. Each scoreboard is parsed once for each time it is
 * read. Off the main thread.
 */
public final class TickerFeed {
    private TickerFeed() {}

    /** A competition's scoreboard read longer ago than this is not shown. */
    public static final long STALE_MS = 15 * 60_000L;

    /** The scoreboards parsed, by address: {when it was read (Long), its games}. */
    private static final Map<String, Object[]> PARSED = new HashMap<>();

    /** One game as read, and when. */
    public static final class Read {
        public final Game game;
        public final long at;

        Read(Game game, long at) {
            this.game = game;
            this.at = at;
        }
    }

    /** Today's football as last read (no network), each game once, with when its scoreboard was read. */
    public static List<Read> kept(long now) {
        List<Read> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        ZoneId zone = ZoneId.systemDefault();
        for (LocalDate day : SportsData.days(now, zone)) {
            for (String[] l : Espn.LEAGUES) {
                String url = Espn.scoreboardUrl(l[0], day);
                Object[] mem = Espn.kept(url);
                if (mem == null) continue;
                long at = (Long) mem[0];
                if (now - at > STALE_MS) continue;
                List<Game> games = parsed(url, l[0], mem, zone);
                for (Game g : games) if (g.id != null && ids.add(g.id)) out.add(new Read(g, at));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Game> parsed(String url, String slug, Object[] mem, ZoneId zone) {
        synchronized (PARSED) {
            Object[] had = PARSED.get(url);
            if (had != null && had[0].equals(mem[0])) return (List<Game>) had[1];
        }
        List<Game> games;
        try {
            games = Espn.board(slug, new JSONObject((String) mem[1]), zone);
        } catch (Exception bad) {
            games = new ArrayList<>();
        }
        synchronized (PARSED) {
            PARSED.put(url, new Object[]{mem[0], games});
            if (PARSED.size() > 64) PARSED.clear();
        }
        return games;
    }

    private static final Pattern MINUTE = Pattern.compile("^(\\d{1,3})'$");

    /**
     * Pure: a live game's minute now, from ESPN's words for it when read and the time since ("34'" read 3 minutes ago is
     * "37'"), to the half's end at most (45' in the first half, 90' in the second, 105' and 120' in extra time); any other
     * words ("45'+2'", "HT") as they were.
     */
    public static String minuteNow(String detail, int period, long sinceMs) {
        if (detail == null) return "";
        Matcher m = MINUTE.matcher(detail.trim());
        if (!m.matches() || sinceMs <= 0) return detail;
        int min = Integer.parseInt(m.group(1)) + (int) (sinceMs / 60_000L);
        int cap = period <= 1 ? 45 : period == 2 ? 90 : period == 3 ? 105 : 120;
        return Math.min(min, cap) + "'";
    }

    /** Tests: nothing parsed. */
    static void forget() {
        synchronized (PARSED) {
            PARSED.clear();
        }
    }
}
