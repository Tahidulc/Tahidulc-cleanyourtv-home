package com.gathin.homefieldtv.engine;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Iterator;

/**
 * Where a film's or an episode's intro, recap and credits are, from the public databases that need no key (looked at
 * on 26 Nov 2026; their reads are open, meant for players' skip buttons):
 *
 * <pre>
 *   IntroDB        api.introdb.app/segments?imdb_id=tt…&season=&episode= (a film: &is_movie=true): intro, recap and
 *                  outro {start_ms, end_ms}, null where nobody has timed it
 *   TheIntroDB     api.theintrodb.org/v4/media?tmdb_id=…&season=&episode= (or imdb_id; a film: no season): intro,
 *                  recap and credits as lists of {start_ms, end_ms}, a null start from the beginning, a null end to the end
 *   AniSkip        anime only, by its MyAnimeList id (found for the TMDB or IMDb id and season at arm.haglund.dev, which
 *                  answers nothing for anything that isn't anime): api.aniskip.com/v2/skip-times/{mal}/{episode} — op,
 *                  recap and ed {startTime, endTime} in seconds
 * </pre>
 *
 * Asked off the main thread with a plain user agent and the title's ids, season and episode only (nothing of the family's,
 * no account), each answer (or none) kept on this TV for KEEP_MS (NONE_MS when there was none), so an episode is asked
 * about once. http is the tests' way in: nothing is fetched there.
 */
public final class SkipDb {
    private SkipDb() {}

    public static final String UA = "Mozilla/5.0 (Linux; Android) MediaPlayer/1.0";
    static final long KEEP_MS = 30L * 24 * 3600_000L, NONE_MS = 3L * 24 * 3600_000L;
    static final int CACHE_MOST = 600;

    /** Where a part is: from start to end (ms; end -1: to the file's end). */
    public static final class Range {
        public final long start, end;
        public final String from;

        public Range(long start, long end, String from) {
            this.start = start;
            this.end = end;
            this.from = from == null ? "" : from;
        }

        @Override public String toString() {
            return from + ":" + start + "-" + end;
        }
    }

    /** What a source says: the intro, the recap and the credits (null where it says nothing). */
    public static final class Found {
        public Range intro, recap, credits;

        public boolean any() {
            return intro != null || recap != null || credits != null;
        }
    }

    public interface Http {
        /** The body of a GET (null for anything but 200). */
        String get(String url) throws IOException;
    }

    private static final Http REAL = SkipDb::real;
    public static volatile Http http = REAL;

    // ---- asking ------------------------------------------------------------------------------------------------------

    /**
     * Off the main thread: what the databases say of a film (season and episode 0) or an episode, IntroDB's first, then
     * TheIntroDB's for what it left out, then AniSkip's for an anime; each kept on this TV.
     */
    public static Found find(Context c, String imdb, int tmdb, boolean series, int season, int episode) {
        Found out = new Found();
        String im = imdb == null ? "" : imdb.startsWith("tt") ? imdb : imdb.isEmpty() ? "" : "tt" + imdb;
        if (!im.isEmpty()) {
            String q = "https://api.introdb.app/segments?imdb_id=" + im + (series ? "&season=" + season + "&episode=" + episode : "&is_movie=true");
            merge(out, parseIntroDb(kept(c, "introdb|" + im + "|" + season + "|" + episode, q)));
        }
        if (tmdb > 0 || !im.isEmpty()) {
            String id = tmdb > 0 ? "tmdb_id=" + tmdb : "imdb_id=" + im;
            String q = "https://api.theintrodb.org/v4/media?" + id + (series ? "&season=" + season + "&episode=" + episode : "");
            merge(out, parseTheIntroDb(kept(c, "theintrodb|" + id + "|" + season + "|" + episode, q)));
        }
        if (series && (out.intro == null || out.credits == null) && (tmdb > 0 || !im.isEmpty())) {
            String m = tmdb > 0 ? "https://arm.haglund.dev/api/v2/themoviedb?id=" + tmdb : "https://arm.haglund.dev/api/v2/imdb?id=" + im;
            int mal = parseArm(kept(c, "arm|" + (tmdb > 0 ? tmdb : im), m), season);
            if (mal > 0) {
                String q = "https://api.aniskip.com/v2/skip-times/" + mal + "/" + episode + "?types[]=op&types[]=recap&types[]=ed&episodeLength=0";
                merge(out, parseAniSkip(kept(c, "aniskip|" + mal + "|" + episode, q)));
            }
        }
        return out;
    }

    /** What the first source said stays; the next fills in only what it left out. */
    static void merge(Found into, Found f) {
        if (f == null) return;
        if (into.intro == null) into.intro = f.intro;
        if (into.recap == null) into.recap = f.recap;
        if (into.credits == null) into.credits = f.credits;
    }

    // ---- the answers, made up in the tests ----------------------------------------------------------------------------

    /** Pure: IntroDB's answer: its intro, recap and outro (the credits). */
    public static Found parseIntroDb(String json) {
        Found f = new Found();
        JSONObject o = object(json);
        if (o == null) return f;
        f.intro = introDbRange(o.optJSONObject("intro"));
        f.recap = introDbRange(o.optJSONObject("recap"));
        f.credits = introDbRange(o.optJSONObject("outro"));
        return f;
    }

    private static Range introDbRange(JSONObject s) {
        if (s == null) return null;
        long start = s.has("start_ms") && !s.isNull("start_ms") ? s.optLong("start_ms", -1) : Math.round(s.optDouble("start_sec", -1) * 1000);
        long end = s.has("end_ms") && !s.isNull("end_ms") ? s.optLong("end_ms", -1) : Math.round(s.optDouble("end_sec", -1) * 1000);
        if (start < 0 || end <= start) return null;
        return new Range(start, end, "IntroDB");
    }

    /** Pure: TheIntroDB's answer: the first of each part (a null start from 0, a null end to the end). */
    public static Found parseTheIntroDb(String json) {
        Found f = new Found();
        JSONObject o = object(json);
        if (o == null) return f;
        f.intro = theIntroDbRange(o.optJSONArray("intro"), false);
        f.recap = theIntroDbRange(o.optJSONArray("recap"), false);
        f.credits = theIntroDbRange(o.optJSONArray("credits"), true);
        return f;
    }

    /**
     * The first of a part's ranges that has some length; for the credits, the first that runs to the end or for a minute
     * at least (a short one mid-episode is a mislabelled intro), else the last.
     */
    private static Range theIntroDbRange(JSONArray a, boolean credits) {
        if (a == null) return null;
        Range last = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (s == null) continue;
            long start = s.isNull("start_ms") ? 0 : s.optLong("start_ms", -1);
            long end = s.isNull("end_ms") ? -1 : s.optLong("end_ms", -2);
            if (start < 0 || end == -2 || end >= 0 && end <= start) continue;
            Range r = new Range(start, end, "TheIntroDB");
            if (!credits || end < 0 || end - start >= 60_000L) return r;
            last = r;
        }
        return last;
    }

    /** Pure: the MyAnimeList id for a TMDB (or IMDb) series' season from ARM's answer (its TV entry for the season); 0. */
    public static int parseArm(String json, int season) {
        if (json == null) return 0;
        try {
            JSONArray a = new JSONArray(json);
            int any = 0;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || o.isNull("myanimelist")) continue;
                int mal = o.optInt("myanimelist", 0);
                if (mal <= 0 || !"TV".equalsIgnoreCase(o.optString("media"))) continue;
                int s = o.optInt("themoviedb-season", o.optInt("thetvdb-season", -1));
                if (s == season) return mal;
                if (season <= 1 && any == 0) any = mal;
            }
            return any;
        } catch (JSONException e) {
            return 0;
        }
    }

    /** Pure: AniSkip's answer: the opening, the recap and the ending. */
    public static Found parseAniSkip(String json) {
        Found f = new Found();
        JSONObject o = object(json);
        if (o == null || !o.optBoolean("found")) return f;
        JSONArray r = o.optJSONArray("results");
        if (r == null) return f;
        for (int i = 0; i < r.length(); i++) {
            JSONObject s = r.optJSONObject(i);
            JSONObject in = s == null ? null : s.optJSONObject("interval");
            if (in == null) continue;
            long start = Math.round(in.optDouble("startTime", -1) * 1000), end = Math.round(in.optDouble("endTime", -1) * 1000);
            if (start < 0 || end <= start) continue;
            Range x = new Range(start, end, "AniSkip");
            switch (s.optString("skipType")) {
                case "op": if (f.intro == null) f.intro = x; break;
                case "recap": if (f.recap == null) f.recap = x; break;
                case "ed": if (f.credits == null) f.credits = x; break;
                default: break;
            }
        }
        return f;
    }

    private static JSONObject object(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            return new JSONObject(json);
        } catch (JSONException e) {
            return null;
        }
    }

    // ---- kept on this TV -------------------------------------------------------------------------------------------

    private static final Object LOCK = new Object();

    /** An answer as kept (fresh enough), else asked now and kept; null for none. */
    static String kept(Context c, String key, String url) {
        File f = c == null ? null : new File(c.getFilesDir(), "skip-answers.json");
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            JSONObject all = load(f);
            JSONObject e = all.optJSONObject(key);
            if (e != null && now - e.optLong("at") < (e.isNull("v") ? NONE_MS : KEEP_MS)) return e.isNull("v") ? null : e.optString("v");
        }
        // Previews and tests never reach the network (only a stand-in answers there).
        if (Exec.inline && http == REAL) return null;
        String got;
        try {
            got = http.get(url);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
        synchronized (LOCK) {
            JSONObject all = load(f);
            try {
                JSONObject e = new JSONObject().put("at", now).put("v", got == null ? JSONObject.NULL : got);
                all.put(key, e);
                while (all.length() > CACHE_MOST) {
                    Iterator<String> it = all.keys();
                    String oldest = null;
                    long at = Long.MAX_VALUE;
                    while (it.hasNext()) {
                        String k = it.next();
                        long t = all.optJSONObject(k) == null ? 0 : all.optJSONObject(k).optLong("at");
                        if (t < at) {
                            at = t;
                            oldest = k;
                        }
                    }
                    if (oldest == null) break;
                    all.remove(oldest);
                }
                save(f, all);
            } catch (JSONException ignored) {
                // not kept: asked again next time
            }
        }
        return got;
    }

    private static JSONObject load(File f) {
        if (f == null || !f.exists()) return new JSONObject();
        try {
            return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }

    private static void save(File f, JSONObject all) {
        if (f == null) return;
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(all.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // asked again next time
        }
    }

    // ---- the network -------------------------------------------------------------------------------------------------

    private static String real(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(6000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", UA);
        h.setRequestProperty("Accept", "application/json");
        try {
            int code = h.getResponseCode();
            if (code != 200) return null;
            try (InputStream in = h.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < 512 * 1024) {
                    out.write(buf, 0, n);
                    total += n;
                }
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            h.disconnect();
        }
    }

    /** Pure, for the logs: where an answer came from ("IntroDB", "TheIntroDB", "AniSkip"). */
    public static String names(Found f) {
        if (f == null || !f.any()) return "";
        StringBuilder b = new StringBuilder();
        for (Range r : new Range[]{f.intro, f.recap, f.credits}) {
            if (r == null || b.toString().contains(r.from)) continue;
            if (b.length() > 0) b.append(", ");
            b.append(r.from);
        }
        return b.toString();
    }
}
