package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The match centre's workings, the same on the TV and the phone: while it is open, the game's summary is read from ESPN
 * every POLL_MS (faster after something has just come, and near the end as MatchEnd reads the scores) and the
 * competition's other scores every OTHERS_MS, on one background thread of its own with a generic user agent; each read
 * goes into PictureSync with when it came, and four times a second the view is given what the picture has reached (drawn
 * again only when something it shows has changed). Closed, the thread stops and nothing more is read.
 *
 * <p>The app gives it the channel's delay as its scoreboard has it, saves a nudge for the channel (shared with the
 * scoreboard's own delay), and where it can, the channel's own clock read off the picture and the clubs' crests.
 */
public final class MatchCentre {
    /** How often the summary is read while open; soon after something came; the other scores. */
    public static final long POLL_MS = 12_000L, SOON_MS = 8_000L, OTHERS_MS = 45_000L;
    /** How often what is shown is worked out at most: once a second, as the clock's next second comes. */
    static final long TICK_MS = 1000L;
    /** HFPerf: the reads' times written for the first few, then one in this many. */
    static final int PERF_FIRST = 3, PERF_EVERY = 10;
    /** The players' photos: this size across, this long at most for all of them. */
    static final int PHOTO_PX = 112;
    static final long PHOTOS_MS = 25_000L;

    /** How a feed is read (ESPN's public pages, a generic user agent); the tests give their own. */
    public interface Reader {
        byte[] get(String url, int max) throws java.io.IOException;
    }

    public static volatile Reader reader = (url, max) -> Net.get(url, Net.UA, 8_000, 12_000, max);
    /** Whether the players' photos are fetched (the tests: not). */
    public static volatile boolean photosOn = true;

    /** What the app gives it. */
    public interface Host {
        /** The channel's delay behind the scores now, as the scoreboard has it (ms). */
        long delayMs();

        /** The delay nudged steps of five seconds (later +, sooner -), saved for the channel as the scoreboard's: the new delay (ms). */
        long nudge(int steps);

        /** The channel's own clock read off the picture now: {half, seconds, 1 standing still / 0 running, when}; null for none. */
        default double[] pictureClock(long now) {
            return null;
        }

        /** The clubs' crests {home, away} as the app has them (either null). */
        default Bitmap[] crests() {
            return null;
        }

        /** The competition's logo as the app has it (the table's header draws it in white; null: none). */
        default Bitmap compLogo() {
            return null;
        }

        /** The first read started when the app's start-up allows (the TV's quiet start); at once otherwise. */
        default void quiet(Runnable start) {
            start.run();
        }

        /** The phone's panel hidden (on its side), or the TV's shape changed. */
        default void hide() { }

        default void shapeChanged(int shape) { }
    }

    private final Context c;
    private final Host host;
    public final MatchCentreView view;
    private final PictureSync sync = new PictureSync();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private String slug = "", id = "";
    private volatile int token;
    private volatile boolean photosWanted;
    private boolean open;
    private String drawn = "";
    private volatile Thread worker;
    /** When it was opened (uptime), until its first content is drawn (-1 after); the reads timed so far. */
    private long openedAt = -1;
    private int reads;

    public MatchCentre(Context c, Host host) {
        this.c = c.getApplicationContext();
        this.host = host;
        view = new MatchCentreView(c);
        view.setListener(new MatchCentreView.Listener() {
            @Override public void nudge(int steps) {
                sync.delay(host.nudge(steps));
                drawn = "";
                tick();
            }

            @Override public void shapeChanged(int shape) {
                host.shapeChanged(shape);
            }

            @Override public void lineupsShown() {
                photosWanted = true;
            }

            @Override public void hide() {
                host.hide();
            }
        });
    }

    public boolean isOpen() {
        return open;
    }

    public String gameId() {
        return id;
    }

    /** Opened (or moved) on a game: ESPN's competition slug and the game's id. Main thread. */
    public void open(String slug, String gameId) {
        if (slug == null || gameId == null || gameId.isEmpty()) return;
        boolean same = open && gameId.equals(id);
        this.slug = slug;
        this.id = gameId;
        if (!gameId.equals(sync.game())) {
            sync.reset(gameId);
            view.others(null);
            view.show(null, null);
        }
        Bitmap[] crests = host.crests();
        if (crests != null && crests.length >= 2) view.crests(crests[0], crests[1]);
        view.compLogo(host.compLogo());
        open = true;
        drawn = "";
        if (!same) openedAt = SystemClock.elapsedRealtime();
        if (!same) {
            int t = ++token;
            host.quiet(() -> start(t, slug, gameId));
        }
        main.removeCallbacks(tick);
        tick();
    }

    /** Closed: the reads stop. Main thread. */
    public void close() {
        open = false;
        token++;
        main.removeCallbacks(tick);
        // the reads stop now: the thread woken from its wait, and it ends (a read under way is let go unused)
        Thread w = worker;
        worker = null;
        if (w != null) w.interrupt();
        openedAt = -1;
    }

    /** An HFPerf line (the same tag as the apps' own timings): times only, never an address. */
    static void perf(String line) {
        try {
            android.util.Log.i("HFPerf", line);
        } catch (RuntimeException ignored) {
            // a plain JVM
        }
    }

    /** The picture's sync as it stands (the tests). */
    PictureSync sync() {
        return sync;
    }

    private void tick() {
        main.removeCallbacks(tick);
        if (!open) return;
        long now = System.currentTimeMillis();
        sync.delay(host.delayMs());
        double[] pc = host.pictureClock(now);
        if (pc != null && pc.length >= 4) sync.pictureClock((int) pc[0], pc[1], pc[2] != 0, (long) pc[3]);
        PictureSync.Shown s = sync.at(now);
        String key = signature(s);
        if (!key.equals(drawn)) {
            drawn = key;
            view.show(s, sync.latest());
            if (openedAt >= 0 && sync.latest() != null) {
                perf("match centre open→first content " + (SystemClock.elapsedRealtime() - openedAt) + " ms");
                openedAt = -1;
            }
        }
        main.postDelayed(tick, nextTick(s));
    }

    /** Pure: the wait until the clock shown turns its next second (at most TICK_MS; a second while it stands). */
    static long nextTick(PictureSync.Shown s) {
        if (s == null || s.secs < 0) return TICK_MS;
        double frac = s.secs - Math.floor(s.secs);
        return Math.max(50L, Math.min(TICK_MS, (long) Math.ceil((1 - frac) * 1000) + 5));
    }

    /** Pure: what of the shown changes the drawing (so it is drawn again only then). */
    static String signature(PictureSync.Shown s) {
        StringBuilder b = new StringBuilder();
        b.append(s.phase).append('|').append(s.clock).append('|').append(s.added).append('|').append(s.home).append('-')
                .append(s.away).append('|').append(s.lines.size()).append('|').append(s.delayMs / 1000).append(s.exact)
                .append('|').append(s.stats == null ? -1 : System.identityHashCode(s.stats)).append('|')
                .append((s.statsInMs + 999) / 1000);
        if (!s.lines.isEmpty()) b.append('|').append(s.lines.get(0).e.id);
        return b.toString();
    }

    // ---- reading -------------------------------------------------------------------------------------------------------

    private boolean alive(int t) {
        return t == token;
    }

    private void start(int t, String slug, String gameId) {
        if (!alive(t)) return;
        Thread th = new Thread(() -> loop(t, slug, gameId), "match-centre");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY);
        Thread was = worker;
        worker = th;
        if (was != null) was.interrupt();
        th.start();
    }

    private void loop(int t, String slug, String gameId) {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        } catch (RuntimeException ignored) {
            // as it is
        }
        long nextOthers = 0;
        Map<String, int[]> was = new HashMap<>();
        boolean photosDone = false;
        int events = -1;
        while (alive(t)) {
            long wait = POLL_MS;
            MatchFeed.Summary s = null;
            try {
                long t0 = SystemClock.elapsedRealtime();
                byte[] body = reader.get(MatchFeed.summaryUrl(slug, gameId), 6 << 20);
                long at = System.currentTimeMillis(), t1 = SystemClock.elapsedRealtime();
                if (!alive(t)) return;
                s = MatchFeed.summary(new JSONObject(new String(body, StandardCharsets.UTF_8)), slug, gameId);
                long fetchMs = t1 - t0, parseMs = SystemClock.elapsedRealtime() - t1;
                int kb = body.length / 1024;
                MatchFeed.Summary got = s;
                main.post(() -> {
                    if (alive(t)) {
                        long m0 = SystemClock.elapsedRealtime();
                        sync.read(got, at);
                        drawn = "";
                        tick();
                        int n = ++reads;
                        if (n <= PERF_FIRST || n % PERF_EVERY == 0) {
                            perf("match centre read fetch " + fetchMs + " ms " + kb + " KB · parse " + parseMs + " ms · sync+update "
                                    + (SystemClock.elapsedRealtime() - m0) + " ms (#" + n + ")");
                        }
                    }
                });
                if (events >= 0 && s.events.size() != events) wait = SOON_MS;
                events = s.events.size();
                if ("in".equals(s.state)) {
                    wait = MatchEnd.every(wait, MatchEnd.FAST_POLL_MS, s.period, s.clock, s.added[Math.max(0, Math.min(3, s.period - 1))]);
                    FullTimeFeed.watch(gameId, slug, s.home.id, s.away.id);
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // read again next time
            }
            if (!alive(t)) return;
            long now = SystemClock.elapsedRealtime();
            if (now >= nextOthers) {
                nextOthers = now + OTHERS_MS;
                try {
                    byte[] body = reader.get(MatchFeed.scoreboardUrl(slug), 4 << 20);
                    List<MatchFeed.Other> list = MatchFeed.scoreboard(new JSONObject(new String(body, StandardCharsets.UTF_8)), gameId);
                    MatchFeed.goalsSince(list, was.isEmpty() ? null : was);
                    was.clear();
                    for (MatchFeed.Other o : list) was.put(o.id, new int[]{o.homeScore, o.awayScore});
                    main.post(() -> {
                        if (alive(t)) view.others(list);
                    });
                } catch (Exception | OutOfMemoryError ignored) {
                    // the next time
                }
            }
            if (photosOn && photosWanted && !photosDone && s != null && !s.home.lineup.isEmpty()) {
                photosDone = true;
                photos(t, s);
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** The starters' photos (ESPN's headshots, kept a week by PlayerFaces), made small, a few at a time. */
    private void photos(int t, MatchFeed.Summary s) {
        long until = SystemClock.elapsedRealtime() + PHOTOS_MS;
        Map<String, Bitmap> got = new HashMap<>();
        for (MatchFeed.Side side : new MatchFeed.Side[]{s.home, s.away}) {
            for (String[] p : side.lineup) {
                if (!alive(t) || SystemClock.elapsedRealtime() > until) break;
                if (!"1".equals(p[LineupsBar.P_STARTER]) || p[LineupsBar.P_ID].isEmpty()) continue;
                try {
                    Bitmap b = LineupsBar.headshot(c, p[LineupsBar.P_ID]);
                    if (b == null) continue;
                    float sc = PHOTO_PX / (float) Math.max(b.getWidth(), b.getHeight());
                    Bitmap small = sc < 1 ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * sc)),
                            Math.max(1, Math.round(b.getHeight() * sc)), true) : b;
                    if (small != b) b.recycle();
                    got.put(p[LineupsBar.P_ID], small);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // his number instead
                }
            }
        }
        if (got.isEmpty()) return;
        main.post(() -> {
            if (alive(t)) view.photos(got);
        });
    }
}
