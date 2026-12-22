package com.gathin.homefieldtv.sports;

import org.json.JSONObject;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Today's games for the Sports page, as the person opening it wants them: what was read last at once (from memory, else
 * from ScoreStore's files), then each competition read again, PARALLEL at a time on the page's own threads at the
 * ordinary priority, each as it lands. Never on Exec.io (a playlist's or a guide's download can hold its threads for a
 * minute) nor on the quiet thread (the start's held work, at background priority): the page is the person's, so it does
 * not wait behind either. A competition that fails or does not answer keeps what was read of it before, and never holds
 * the others back. Live games come first (SportsData.order).
 *
 * <p>The HFPerf lines: "sports.fetch &lt;competition&gt; N ms ok|kept|failed" for each read, "sports.round N ms" for them all.
 */
public final class TodayFeed {
    private TodayFeed() {}

    /** How many competitions are read at once. */
    static final int PARALLEL = 3;
    public static final String THREAD_NAME = "homefield-sports";
    /** A scoreboard read this recently is used as it is (the page reads again every 30 s). */
    public static final long FRESH_MS = 20_000L;
    /** What was shown last is shown again at once for this long after (older: read first). */
    static final long LAST_FOR_MS = 6 * 3_600_000L;

    /** What a page is told: the games in order, where they came from ("cache", "net"), and whether every feed has answered. */
    public interface Listener {
        void games(List<SportsData.Item> items, String source, boolean done);
    }

    private static final ScheduledThreadPoolExecutor POOL = new ScheduledThreadPoolExecutor(PARALLEL, r -> {
        Thread t = new Thread(() -> {
            userPriority();
            r.run();
        }, THREAD_NAME);
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });

    static {
        POOL.setKeepAliveTime(30, TimeUnit.SECONDS);
        POOL.allowCoreThreadTimeOut(true);
    }

    /** The clock and the time zone (the tests set their own). */
    static volatile LongSupplier clock = System::currentTimeMillis;
    static volatile ZoneId zone;
    /** One of the other sports' feeds read (SportsData.more; the tests put their own here). */
    static volatile Function<String, List<SportsData.Item>> more = SportsData::more;

    private static Round current;
    private static List<SportsData.Item> last = Collections.emptyList();
    private static long lastAt;
    private static LocalDate lastDay;
    private static boolean pruned;
    /** The other sports' feeds as last read, for the page's first look. */
    private static final Map<String, List<SportsData.Item>> MORE_KEPT = new HashMap<>();
    /** The last few HFPerf lines written (the tests read them). */
    private static final Deque<String> MARKS = new ArrayDeque<>();

    /**
     * What was shown last, in order for now, when it is today's and recent enough; empty otherwise. Any thread: the page
     * draws it the moment it opens.
     */
    public static synchronized List<SportsData.Item> last() {
        long now = clock.getAsLong();
        if (last.isEmpty() || now - lastAt > LAST_FOR_MS || !today(now).equals(lastDay)) return Collections.emptyList();
        return SportsData.order(last, now);
    }

    /**
     * Today's games read (again): l told first of what was kept (when there is any), then as each feed lands, the last
     * time with done. A read already under way takes l on rather than starting another. cacheDir: ScoreStore's (null:
     * none). Any thread; l is told on the feed's threads.
     */
    public static void open(File cacheDir, long freshMs, Listener l) {
        Round r;
        synchronized (TodayFeed.class) {
            if (current != null) {
                current.listeners.add(l);
                return;
            }
            r = new Round(cacheDir, freshMs);
            r.listeners.add(l);
            current = r;
        }
        r.start();
    }

    /** Whether a read is under way (the tests). */
    static synchronized boolean reading() {
        return current != null;
    }

    private static LocalDate today(long now) {
        return java.time.Instant.ofEpochMilli(now).atZone(zoneNow()).toLocalDate();
    }

    static ZoneId zoneNow() {
        ZoneId z = zone;
        return z != null ? z : ZoneId.systemDefault();
    }

    /** One timing line (HFPerf) and kept for the tests. */
    static void mark(String what, long ms, String extra) {
        com.gathin.homefieldtv.engine.Perf.ms(what, ms, extra);
        synchronized (MARKS) {
            MARKS.addLast(what + " " + ms + " ms " + extra);
            while (MARKS.size() > 64) MARKS.removeFirst();
        }
    }

    /** The timing lines kept (the tests). */
    static List<String> marks() {
        synchronized (MARKS) {
            return new ArrayList<>(MARKS);
        }
    }

    /** Tests: nothing read, nothing kept. */
    static synchronized void reset() {
        current = null;
        last = Collections.emptyList();
        lastAt = 0;
        lastDay = null;
        synchronized (MORE_KEPT) {
            MORE_KEPT.clear();
        }
        synchronized (MARKS) {
            MARKS.clear();
        }
    }

    private static void userPriority() {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
        } catch (RuntimeException ignored) {
            // not allowed here: Java's normal priority stands
        }
    }

    /** One read of every feed. */
    private static final class Round {
        final File dir;
        final long freshMs, startedAt, nanoAt;
        final List<LocalDate> days;
        final List<Listener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        /** By feed ("fb|eng.1|2026-12-13", "more|nfl"): what was kept before, and what was read now. */
        final Map<String, List<SportsData.Item>> stale = new LinkedHashMap<>(), fresh = new LinkedHashMap<>();
        final List<String> keys = new ArrayList<>();
        int pending;
        boolean finished;
        String sentSign = "";

        Round(File dir, long freshMs) {
            this.dir = dir;
            this.freshMs = freshMs;
            startedAt = clock.getAsLong();
            nanoAt = System.nanoTime();
            days = SportsData.days(startedAt, zoneNow());
            for (LocalDate d : days) for (String[] l : Espn.LEAGUES) keys.add("fb|" + l[0] + "|" + d);
            for (String m : SportsData.MORE) keys.add("more|" + m);
            // the sports ticked under More sports, a feed each
            for (String m : MoreFeeds.feeds()) keys.add("more|" + m);
            pending = keys.size() + 1;
        }

        void start() {
            POOL.execute(this::fromCache);
            for (String k : keys) POOL.execute(() -> read(k));
        }

        /** What was kept, in memory or on file, for every feed: the page's first look. */
        void fromCache() {
            try {
                if (!pruned) {
                    pruned = true;
                    ScoreStore.prune(dir, today(startedAt));
                    com.gathin.broadcast.OtherSports.prune(dir);
                }
                ZoneId z = zoneNow();
                for (String k : keys) {
                    List<SportsData.Item> got = null;
                    if (k.startsWith("fb|")) {
                        String[] p = k.split("\\|");
                        LocalDate day = LocalDate.parse(p[2]);
                        Object[] mem = Espn.kept(Espn.scoreboardUrl(p[1], day));
                        String body = mem != null ? (String) mem[1] : ScoreStore.read(dir, p[1], day);
                        if (body == null) continue;
                        try {
                            got = items(Espn.board(p[1], new JSONObject(body), z));
                        } catch (Exception bad) {
                            continue;
                        }
                    } else {
                        synchronized (MORE_KEPT) {
                            got = MORE_KEPT.get(k.substring(5));
                        }
                        // a ticked sport not read since the app started: its file from last time
                        if (got == null && k.startsWith("more|" + MoreFeeds.PREFIX)) got = MoreFeeds.keptToday(k.substring(5 + MoreFeeds.PREFIX.length()));
                    }
                    if (got != null && !got.isEmpty()) {
                        synchronized (this) {
                            stale.put(k, got);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // nothing kept: the reads will do
            } finally {
                landed("cache");
            }
        }

        /** One feed read (or taken as it is when read within freshMs). */
        void read(String k) {
            long t0 = System.nanoTime();
            String how = "ok", label;
            try {
                if (k.startsWith("fb|")) {
                    String[] p = k.split("\\|");
                    label = p[1];
                    LocalDate day = LocalDate.parse(p[2]);
                    String url = Espn.scoreboardUrl(p[1], day);
                    Object[] mem = Espn.kept(url);
                    long now = clock.getAsLong();
                    String body;
                    if (mem != null && now - (Long) mem[0] < freshMs) {
                        body = (String) mem[1];
                        how = "kept";
                    } else {
                        body = Espn.fetch(url);
                        ScoreStore.write(dir, p[1], day, body, now);
                    }
                    List<Game> games = Espn.board(p[1], new JSONObject(body), zoneNow());
                    for (Game g : games) SportsData.note(g, now);
                    List<SportsData.Item> got = items(games);
                    synchronized (this) {
                        fresh.put(k, got);
                    }
                } else {
                    label = k.substring(5);
                    List<SportsData.Item> got = more.apply(label);
                    if (got == null) got = new ArrayList<>();
                    if (!got.isEmpty()) {
                        synchronized (MORE_KEPT) {
                            MORE_KEPT.put(label, got);
                        }
                    }
                    synchronized (this) {
                        fresh.put(k, got);
                    }
                }
            } catch (Throwable e) {
                // This feed failed: what was kept of it stands; the others go on.
                how = "failed";
                label = k.startsWith("fb|") ? k.split("\\|")[1] : k.substring(5);
            }
            mark("sports.fetch " + label, (System.nanoTime() - t0) / 1_000_000L, how);
            landed("net");
        }

        /** A feed in (or the first look): the page told when what it would show has changed, and at the end. */
        void landed(String source) {
            List<SportsData.Item> merged;
            boolean done;
            String sign;
            boolean anyFresh;
            synchronized (this) {
                if (finished) return;
                pending--;
                done = pending <= 0;
                anyFresh = !fresh.isEmpty();
                merged = merged();
                sign = sign(merged);
                if (!done && sign.equals(sentSign)) return;
                sentSign = sign;
                if (done) finished = true;
            }
            long now = clock.getAsLong();
            List<SportsData.Item> ordered = SportsData.order(merged, now);
            synchronized (TodayFeed.class) {
                if (!ordered.isEmpty() || done) {
                    last = merged;
                    lastAt = now;
                    lastDay = today(now);
                }
                if (done && current == this) current = null;
            }
            if (done) mark("sports.round", (System.nanoTime() - nanoAt) / 1_000_000L, ordered.size() + " games");
            String from = "cache".equals(source) && !anyFresh ? "cache" : "net";
            for (Listener l : listeners) {
                try {
                    l.games(ordered, from, done);
                } catch (RuntimeException ignored) {
                    // a page gone: the others are still told
                }
            }
        }

        /** Every feed's games, as read now or else as kept, each game once. Under this. */
        private List<SportsData.Item> merged() {
            List<SportsData.Item> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (String k : keys) {
                List<SportsData.Item> got = fresh.containsKey(k) ? fresh.get(k) : stale.get(k);
                if (got == null) continue;
                for (SportsData.Item it : got) if (seen.add(it.key)) out.add(it);
            }
            return out;
        }
    }

    private static List<SportsData.Item> items(List<Game> games) {
        List<SportsData.Item> out = new ArrayList<>();
        for (Game g : games) out.add(SportsData.item(g));
        return out;
    }

    /** Pure: what the page would show, in short: each game's key, state and score. */
    static String sign(List<SportsData.Item> items) {
        StringBuilder b = new StringBuilder();
        for (SportsData.Item it : items) b.append(it.key).append(':').append(it.live).append(it.over).append(it.score).append(it.status).append(';');
        return b.toString();
    }
}
