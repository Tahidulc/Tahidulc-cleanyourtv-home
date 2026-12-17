package com.gathin.homefieldtv.engine;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Home, Movies and TV Shows opening, timed for the memory log (MemLog) in every build, one line a screen opened (at most
 * MOST_PER_HOUR an hour), so the family's TV can say how long its rows really take:
 *
 * <pre>
 *   rows page=movies from=index rows=3/24 first=0.004s poster=0.31s shown=0.84s net=0 vod=0 tmdb=4
 * </pre>
 *
 * from: where the first rows came from (index: the light row index, RowIndex; catalog: the whole catalogue; none: no
 * playlist's titles yet); rows: the category rows made when it was first drawn / the page's rows; first: from the page
 * being made to its first rows in it; poster: to its first poster drawn; shown: to the first frame with every card in sight
 * drawn with its picture (the line is written then, or after 10 s with "-"); net: reads from a provider meanwhile (Fetch), vod:
 * those of its film and series lists (the catalogue: none, when the rows are from the index or the catalogue held);
 * tmdb: TMDB look-ups for the cards' logos meanwhile (MarksAhead, the cards in sight only). Durations and counts only.
 */
public final class RowClock {
    private RowClock() {}

    /**
     * Reads from providers (Fetch), those of their film and series lists (get_vod_categories, get_vod_streams,
     * get_series_categories, get_series: the catalogue itself) and TMDB look-ups (MarksAhead) since the app started.
     */
    public static final AtomicInteger NET = new AtomicInteger(), VOD = new AtomicInteger(), TMDB = new AtomicInteger();
    private static final java.util.regex.Pattern LIST = java.util.regex.Pattern.compile(
            "action=get_(?:vod_streams|vod_categories|series_categories|series)(?:&|$)");

    /** Pure: whether an address is one of a provider's film or series lists (the catalogue, not a title's page). */
    public static boolean list(String url) {
        return url != null && LIST.matcher(url).find();
    }
    /** Where the line goes (MemLog.note on the TV; null: nowhere). */
    public static volatile java.util.function.Consumer<String> sink;
    static final int MOST_PER_HOUR = 30;
    private static long hour;
    private static int lines;
    /** Tests: the last line made (written or not). */
    public static volatile String last = "";

    /** One opening of a page. */
    public static final class Open {
        final String page, from;
        final long t0 = StreamGate.now();
        final int net0 = NET.get(), vod0 = VOD.get(), tmdb0 = TMDB.get();
        long rowsAt = -1, posterAt = -1, shownAt = -1;
        int rows, of;
        boolean written;

        Open(String page, String from) {
            this.page = page;
            this.from = from;
        }

        /** The page drawn with rows in it (n category rows of all): the first time. */
        public void rows(int n, int all) {
            if (rowsAt >= 0 || n <= 0) return;
            rowsAt = StreamGate.now() - t0;
            rows = n;
            of = all;
        }

        /** A poster drawn: the first time. */
        public void poster() {
            if (posterAt >= 0) return;
            posterAt = StreamGate.now() - t0;
        }

        /** Every card in sight drawn with its picture: the first time, and the line then. */
        public void shown() {
            if (shownAt >= 0) return;
            if (posterAt < 0) posterAt = StreamGate.now() - t0;
            shownAt = StreamGate.now() - t0;
            write();
        }

        /** Since the page was made (ms), and whether its rows are in. */
        public long rowsMs() {
            return rowsAt;
        }

        public String line() {
            return String.format(Locale.ROOT, "rows page=%s from=%s rows=%d/%d first=%s poster=%s shown=%s net=%d vod=%d tmdb=%d", page, from,
                    rows, of, secs(rowsAt), secs(posterAt), secs(shownAt), NET.get() - net0, VOD.get() - vod0, TMDB.get() - tmdb0);
        }

        /** The line written once (rows or no rows: a page that never drew a poster writes it as it goes). */
        public void write() {
            if (written) return;
            written = true;
            String l = line();
            last = l;
            java.util.function.Consumer<String> s = sink;
            if (s != null && allowed(StreamGate.now())) s.accept(l);
        }
    }

    public static Open begin(String page, String from) {
        return new Open(page, from);
    }

    private static String secs(long ms) {
        return ms < 0 ? "-" : String.format(Locale.ROOT, "%.3fs", ms / 1000.0);
    }

    private static synchronized boolean allowed(long now) {
        long h = now / 3600_000L;
        if (h != hour) {
            hour = h;
            lines = 0;
        }
        return lines++ < MOST_PER_HOUR;
    }
}
