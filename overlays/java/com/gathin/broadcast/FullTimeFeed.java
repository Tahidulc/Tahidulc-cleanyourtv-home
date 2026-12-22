package com.gathin.broadcast;

import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * What the full-time graphics (FullTime, fulltime.html) are made from, read the same way by both apps: ESPN's standings
 * (read while the game is live too, so the table knows whether ESPN already has the result in it), ESPN's summary for the
 * stats, FotMob's match details (given by the app, which already finds the game there) for the expected goals; the crests
 * inline. Plain requests with the overlays' generic user agent (Net). Off the main thread, never in the tests.
 */
public final class FullTimeFeed {
    private FullTimeFeed() { }

    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";
    private static final String STANDINGS = "https://site.api.espn.com/apis/v2/sports/soccer/";

    /** The competitions with a table (a cup has none), by ESPN's slug. */
    static final Set<String> LEAGUES = new HashSet<>(Arrays.asList("eng.1", "eng.2", "eng.3", "sco.1", "esp.1", "ita.1", "ger.1",
            "fra.1", "ned.1", "por.1", "uefa.champions", "uefa.europa", "uefa.europa.conf"));

    /** Pure: whether a competition has a league table to show. */
    public static boolean hasTable(String slug) {
        return slug != null && LEAGUES.contains(slug);
    }

    /** The home club's played games in the standings read while each game was on (ESPN keeps a live game out of them). */
    private static final Map<String, Integer> BASE = new LinkedHashMap<String, Integer>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Integer> e) {
            return size() > 40;
        }
    };
    private static final Set<String> READING = new HashSet<>();

    /**
     * Noted while the game is on (before its full time): the standings as they stand without it, off the main thread, once a
     * game (read again two minutes later when a read failed). Cheap to call every second.
     */
    public static void watch(String gameId, String slug, String homeId, String awayId) {
        if (gameId == null || !hasTable(slug) || homeId == null || homeId.isEmpty()) return;
        synchronized (BASE) {
            if (BASE.containsKey(gameId) || !READING.add(gameId)) return;
        }
        Thread t = new Thread(() -> {
            Integer played = null;
            try {
                played = homePlayed(slug, homeId, awayId);
            } catch (Exception | OutOfMemoryError ignored) {
                // read again later
            }
            synchronized (BASE) {
                if (played != null) BASE.put(gameId, played);
            }
            if (played == null) {
                try {
                    Thread.sleep(120_000L);
                } catch (InterruptedException ignored) {
                    // soon
                }
            }
            synchronized (BASE) {
                READING.remove(gameId);
            }
        }, "fulltime-base");
        t.setDaemon(true);
        t.start();
    }

    /** What was noted for the game (-1 when nothing was). */
    static int base(String gameId) {
        synchronized (BASE) {
            Integer p = BASE.get(gameId);
            return p == null ? -1 : p;
        }
    }

    /** Forgotten (the tests). */
    static void reset() {
        synchronized (BASE) {
            BASE.clear();
            READING.clear();
        }
    }

    private static int homePlayed(String slug, String homeId, String awayId) throws Exception {
        List<FullTime.Club> t = FullTime.parse(new JSONObject(Net.text(STANDINGS + slug + "/standings")), homeId, awayId);
        FullTime.Club h = FullTime.find(t, homeId);
        if (h == null) throw new IllegalStateException("not in the table");
        return h.p;
    }

    /**
     * The page's settings for the game that has just ended (m: the clubs as the app has them, score: the final score,
     * fotmob: its match details as FotMob gives them, or null), with the table around both clubs and the stats, crests inline;
     * null when there is nothing to show (no table and too few stats). Off the main thread.
     */
    public static JSONObject build(BroadcastData.Match m, String gameId, int[] score, JSONObject fotmob) {
        return build(m, gameId, score, fotmob, "");
    }

    /** As build, dressed as the scoreboard look chosen (BoardBug.Style's or OverlayBug.Style's name: FullTimeSkin). */
    public static JSONObject build(BroadcastData.Match m, String gameId, int[] score, JSONObject fotmob, String look) {
        return build(m, gameId, score, fotmob, look, true);
    }

    /** As build, with the swish as the box comes and goes only when sound is on (the board's swish switch). */
    public static JSONObject build(BroadcastData.Match m, String gameId, int[] score, JSONObject fotmob, String look, boolean sound) {
        if (m == null || score == null || score.length < 2) return null;
        String slug = m.compId == null ? "" : m.compId;
        List<FullTime.Club> slice = null;
        List<FullTime.Stat> stats = null;
        try {
            if (hasTable(slug) && !m.homeId.isEmpty() && !m.awayId.isEmpty()) {
                List<FullTime.Club> t = FullTime.parse(new JSONObject(Net.text(STANDINGS + slug + "/standings")), m.homeId, m.awayId);
                FullTime.Club h = FullTime.find(t, m.homeId);
                if (h != null) {
                    boolean in = FullTime.included(base(gameId), h.p);
                    slice = FullTime.slice(FullTime.after(t, m.homeId, m.awayId, score[0], score[1], in), m.homeId, m.awayId);
                }
            }
        } catch (Exception | OutOfMemoryError ignored) {
            // no table this time
        }
        try {
            JSONObject espn = gameId == null || slug.isEmpty() ? null : new JSONObject(Net.text(SITE + slug + "/summary?event=" + gameId));
            stats = FullTime.stats(espn, fotmob, m.homeId);
        } catch (Exception | OutOfMemoryError ignored) {
            stats = FullTime.stats(null, fotmob, m.homeId);
        }
        if (slice == null && stats == null) return null;
        try {
            JSONObject o = FullTime.page(m, score, slice, stats, look);
            o.put("sound", sound);
            crests(o, m, slice);
            return o;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** The clubs' crests, the competition's logo and every table row's crest put in, fetched side by side. */
    private static void crests(JSONObject o, BroadcastData.Match m, List<FullTime.Club> slice) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            Future<String> hc = pool.submit(() -> BroadcastData.image(m.homeCrest, m.homeCrestUrl, false));
            Future<String> ac = pool.submit(() -> BroadcastData.image(m.awayCrest, m.awayCrestUrl, false));
            // the competition's logo as the pages show it (the Premier League's lion alone), and its shape
            Future<Bitmap> clb = pool.submit(() -> BroadcastData.pageLogoBitmap(m));
            JSONArray rows = o.optJSONArray("table");
            Future<?>[] row = new Future<?>[rows == null ? 0 : rows.length()];
            for (int i = 0; i < row.length; i++) {
                FullTime.Club c = slice.get(i);
                row[i] = c == null || c.logo.isEmpty() ? null : pool.submit(() -> BroadcastData.image(null, c.logo, false));
            }
            put(o.getJSONObject("home"), "crest", hc.get(20, TimeUnit.SECONDS));
            put(o.getJSONObject("away"), "crest", ac.get(20, TimeUnit.SECONDS));
            Bitmap logo = clb.get(20, TimeUnit.SECONDS);
            if (logo != null && !logo.isRecycled() && logo.getHeight() > 0) {
                put(o, "compLogo", BroadcastData.image(logo, null, false));
                // the logo's shape: a wordmark already says the competition's name, an emblem is given it beside it
                o.put("compLogoAspect", logo.getWidth() / (double) logo.getHeight());
                // the Sky look's header: the logo in white as the live table draws it (its icon alone, all white)
                Bitmap white = o.has("sky") ? SkyTable.white(logo, m.compId, m.compName) : null;
                if (white != null && white.getHeight() > 0) {
                    put(o, "compLogoWhite", BroadcastData.image(white, null, false));
                    o.put("compLogoWhiteAspect", white.getWidth() / (double) white.getHeight());
                }
            }
            for (int i = 0; i < row.length; i++) if (row[i] != null) put(rows.getJSONObject(i), "crest", (String) row[i].get(20, TimeUnit.SECONDS));
        } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException ignored) {
            // what was fetched is in; the rest drawn without a crest
        } finally {
            pool.shutdownNow();
        }
    }

    private static void put(JSONObject o, String k, String v) throws org.json.JSONException {
        if (v != null) o.put(k, v);
    }
}
