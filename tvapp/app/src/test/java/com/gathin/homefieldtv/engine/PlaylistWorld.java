package com.gathin.homefieldtv.engine;

import android.content.Context;

import org.robolectric.RuntimeEnvironment;

import java.nio.charset.StandardCharsets;

/**
 * A made-up provider on this machine for the playlists' tests: an Xtream account (its login, how the account stands,
 * a handful of channels) and an M3U list, served by FakeHttp; and the library made ready to read them and left clean
 * afterwards. Every name, login and address here is invented.
 */
public final class PlaylistWorld {
    public final FakeHttp http;
    public final Context app;

    /**
     * For a test with screens: the library made afresh for this test's own app first. The library is kept once, for
     * the app that first asked for it, and each test has an app of its own; the screens read the playlists through
     * theirs, so the library has to as well.
     */
    public static PlaylistWorld withScreens() throws Exception {
        new PlaylistWorld().close();
        try {
            java.lang.reflect.Field f = Library.class.getDeclaredField("instance");
            f.setAccessible(true);
            f.set(null, null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return new PlaylistWorld();
    }

    public PlaylistWorld() throws Exception {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        waitIdle();
        http = new FakeHttp(5, 0, 0, 0);
        // This test's own catalogue (not one an earlier test made for its own context).
        EditorialData.freshCatalog();
        Catalog.leanForTests = false;
        Library.get(app).clear();
        Library.unholdForTests(Library.get(app));
        Playing.reset();
        StartClock.reset();
        Sources.clear(app);
    }

    public void close() throws Exception {
        waitIdle();
        StreamGate.reset();
        Catalog.leanForTests = null;
        Library.get(app).clear();
        Sources.clear(app);
        http.close();
    }

    /** Until nothing is being read or made (the channels, the guide, the films). */
    public void waitIdle() throws Exception {
        Library lib = Library.get(app);
        long t0 = System.currentTimeMillis(), quiet = -1;
        while (System.currentTimeMillis() - t0 < 30_000) {
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !Catalog.get(app).busy();
            if (idle && quiet < 0) quiet = System.currentTimeMillis();
            if (!idle) quiet = -1;
            if (quiet > 0 && System.currentTimeMillis() - quiet > 200) return;
            Thread.sleep(5);
        }
        throw new AssertionError("never idle");
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String api(String user, String pass, String action) {
        return "/player_api.php?username=" + user + "&password=" + pass + (action == null ? "" : "&action=" + action);
    }

    /** An Xtream login for this server. */
    public Source xtream(String user, String pass) {
        return new Source(Source.XTREAM, null, null, http.base(), user, pass);
    }

    /** An M3U playlist at this path of this server. */
    public Source m3u(String path) {
        return new Source(Source.M3U, http.base() + path, "", null, null, null);
    }

    /**
     * What the server answers for a login: how the account stands (auth 1 or 0, its status word, when it ends in
     * seconds since 1970, 0 for no date) and its live channels, named with this word (their stream ids the same
     * whatever the login: 501, 502, …).
     */
    public void serveXtream(String user, String pass, int auth, String status, long endsSeconds, String word, int channels) {
        String json = "application/json";
        String account = "{\"user_info\":{\"auth\":" + auth + (auth == 1 ? ",\"status\":\"" + status + "\"" : "")
                + (endsSeconds > 0 ? ",\"exp_date\":\"" + endsSeconds + "\"" : "") + ",\"max_connections\":\"1\"},\"server_info\":{}}";
        http.put(api(user, pass, null), b(account), json, true);
        http.put(api(user, pass, "get_live_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"News\",\"parent_id\":0}]"), json, true);
        StringBuilder live = new StringBuilder("[");
        for (int i = 0; i < channels; i++) {
            if (i > 0) live.append(',');
            live.append("{\"num\":").append(i + 1).append(",\"name\":\"").append(word).append(' ').append(i + 1)
                    .append("\",\"stream_type\":\"live\",\"stream_id\":").append(501 + i).append(",\"stream_icon\":\"\",\"epg_channel_id\":\"\","
                            + "\"category_id\":\"1\",\"tv_archive\":0,\"tv_archive_duration\":0}");
        }
        http.put(api(user, pass, "get_live_streams"), b(live.append(']').toString()), json, true);
    }

    /** A login the server no longer knows: nothing at its addresses (an HTTP 404 for each). */
    public void forgetXtream(String user, String pass) {
        http.remove(api(user, pass, null));
        http.remove(api(user, pass, "get_live_categories"));
        http.remove(api(user, pass, "get_live_streams"));
    }

    /** An M3U list of n channels at a path, named with this word. */
    public void serveM3u(String path, String word, int n) {
        StringBuilder m = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < n; i++) {
            m.append("#EXTINF:-1 tvg-id=\"").append(word.toLowerCase(java.util.Locale.ROOT)).append(i).append(".uk\" group-title=\"Films\",")
                    .append(word).append(' ').append(i + 1).append('\n').append("http://stream.invalid/").append(word).append(i).append(".ts\n");
        }
        http.put(path, b(m.toString()), "audio/x-mpegurl", true);
    }
}
