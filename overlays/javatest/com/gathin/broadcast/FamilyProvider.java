package com.gathin.broadcast;

import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The family's IPTV provider at the family's own size, made up for the timing tests (the TCL's memory log: 25,044 live
 * channels, a guide of 4,705 channels, about 200,000 films and series): an Xtream Codes player API (the account, the
 * live, film and series categories and lists) and its xmltv.php, each answer as such a server writes it, on a FakeHttp.
 * Every name is invented; the login is "family" / "made-up". A copy is in Homefield TV's tests (its own package).
 */
public final class FamilyProvider {
    private FamilyProvider() {}

    public static final int LIVE = 25_044, LIVE_CATEGORIES = 640, GUIDE_CHANNELS = 4_705, PROGRAMMES_EACH = 20;
    public static final int FILMS = 171_000, FILM_CATEGORIES = 300, SERIES = 30_000, SERIES_CATEGORIES = 100;
    public static final String USER = "family", PASS = "made-up";
    /** The guide's programmes' length (20 a channel: from 6 hours ago to 18 on). */
    public static final long PROGRAMME_MS = 72 * 60_000L;

    private static final String[] A = {"Silent", "Crimson", "Last", "Hidden", "Golden", "Broken", "Northern", "Electric", "Paper", "Winter",
            "Distant", "Second", "Lucky", "Iron", "Velvet", "Hollow", "Bright", "Final", "Wild", "Lost", "Quiet", "Amber", "Copper"};
    private static final String[] B = {"Harbour", "Orchard", "Signal", "Lantern", "Meridian", "Compass", "Orbit", "Avenue", "Garden",
            "Summit", "Frontier", "Archive", "Station", "Voyage", "Echo", "Bridge", "Canyon", "Letter", "Tide", "Engine", "Ferry"};
    private static final String[] LANDS = {"Ardenvale", "Brookmere", "Calderby", "Dunmarsh", "Elmstead", "Farrowdale", "Glenhaven",
            "Hollinsford", "Ivymoor", "Kelbrook", "Linmouth", "Mossgate"};
    private static final String[] KINDS = {"Sports", "News", "Kids", "Movies", "Entertainment", "Documentaries", "Music", "General"};
    private static final String[] CATS = {"Sport", "News", "Children", "Film", "Entertainment", "Documentary", "Music", "Drama"};

    /** The answers, made once (about 130 MB of text before gzip). */
    public static final class Answers {
        public final byte[] account, liveCats, live, vodCats, vod, seriesCats, series, xmltv;
        public final long now;

        Answers(long now) {
            this.now = now;
            account = account(now);
            liveCats = categories(LIVE_CATEGORIES, "UK| ");
            live = live();
            vodCats = categories(FILM_CATEGORIES, "EN| Films ");
            vod = vod(now);
            seriesCats = categories(SERIES_CATEGORIES, "EN| Series ");
            series = series(now);
            xmltv = xmltv(now);
        }
    }

    public static Answers make(long now) {
        return new Answers(now);
    }

    /** The player API's address for an action (null: the account), as the apps ask for it. */
    public static String api(String action) {
        return "/player_api.php?username=" + USER + "&password=" + PASS + (action == null ? "" : "&action=" + action);
    }

    public static String xmltvPath() {
        return "/xmltv.php?username=" + USER + "&password=" + PASS;
    }

    /**
     * The answers served: gzip when the apps ask for it (gzip), and (validators) the guide with a Last-Modified and every
     * answer with an ETag; a big list's server takes its time to first byte (a few hundred ms per 10,000 entries).
     */
    public static void serve(FakeHttp http, Answers a, boolean gzip, boolean validators, long modified) {
        put(http, api(null), a.account, gzip, validators, modified, 0);
        put(http, api("get_live_categories"), a.liveCats, gzip, validators, modified, 40);
        put(http, api("get_live_streams"), a.live, gzip, validators, modified, LIVE / 50);
        put(http, api("get_vod_categories"), a.vodCats, gzip, validators, modified, 30);
        put(http, api("get_vod_streams"), a.vod, gzip, validators, modified, FILMS / 50);
        put(http, api("get_series_categories"), a.seriesCats, gzip, validators, modified, 20);
        put(http, api("get_series"), a.series, gzip, validators, modified, SERIES / 50);
        put(http, xmltvPath(), a.xmltv, gzip, validators, modified, 600);
    }

    private static void put(FakeHttp http, String path, byte[] body, boolean gzip, boolean validators, long modified, int firstByteMs) {
        String type = path.startsWith("/xmltv") ? "application/xml" : "application/json";
        http.put(path, body, type, gzip, validators ? "\"" + Integer.toHexString(java.util.Arrays.hashCode(body)) + "\"" : null,
                validators ? modified : 0, firstByteMs);
    }

    static String name(int i) {
        return A[i % A.length] + " " + B[(i / A.length) % B.length] + " " + (i / (A.length * B.length) + 1);
    }

    public static byte[] account(long now) {
        String s = "{\"user_info\":{\"username\":\"" + USER + "\",\"password\":\"" + PASS + "\",\"message\":\"\",\"auth\":1,\"status\":\"Active\","
                + "\"exp_date\":\"" + (now / 1000 + 200L * 86400) + "\",\"is_trial\":\"0\",\"active_cons\":\"0\",\"created_at\":\"1600000000\","
                + "\"max_connections\":\"1\",\"allowed_output_formats\":[\"m3u8\",\"ts\",\"rtmp\"]},\"server_info\":{\"url\":\"127.0.0.1\","
                + "\"port\":\"80\",\"https_port\":\"443\",\"server_protocol\":\"http\",\"rtmp_port\":\"8880\",\"timezone\":\"Europe/London\","
                + "\"timestamp_now\":" + now / 1000 + ",\"time_now\":\"2026-11-26 20:00:00\"}}";
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static byte[] categories(int n, String prefix) {
        StringBuilder b = new StringBuilder(n * 70).append('[');
        for (int i = 0; i < n; i++) {
            if (i > 0) b.append(',');
            b.append("{\"category_id\":\"").append(i + 1).append("\",\"category_name\":\"").append(prefix).append(LANDS[i % LANDS.length])
                    .append(' ').append(KINDS[i % KINDS.length]).append(' ').append(i + 1).append("\",\"parent_id\":0}");
        }
        return b.append(']').toString().getBytes(StandardCharsets.UTF_8);
    }

    /** A live channel's guide id (the first GUIDE_CHANNELS have one). */
    public static String epgId(int i) {
        return "g" + i + ".uk";
    }

    static byte[] live() {
        StringBuilder b = new StringBuilder(LIVE * 330).append('[');
        for (int i = 0; i < LIVE; i++) {
            if (i > 0) b.append(',');
            String q = i % 3 == 0 ? " FHD" : i % 3 == 1 ? " HD" : "";
            b.append("{\"num\":").append(i + 1).append(",\"name\":\"UK: ").append(B[i % B.length]).append(' ').append(A[(i / 7) % A.length])
                    .append(' ').append(i % 97 + 1).append(q).append("\",\"stream_type\":\"live\",\"stream_id\":").append(100_000 + i)
                    .append(",\"stream_icon\":\"http://picons.provider.invalid/logos/").append(B[i % B.length].toLowerCase(Locale.ROOT)).append('-')
                    .append(100_000 + i).append(".png\",\"epg_channel_id\":\"").append(i < GUIDE_CHANNELS ? epgId(i) : "")
                    .append("\",\"added\":\"1700000000\",\"is_adult\":\"0\",\"category_id\":\"").append(i % LIVE_CATEGORIES + 1)
                    .append("\",\"category_ids\":[").append(i % LIVE_CATEGORIES + 1).append("],\"custom_sid\":\"\",\"tv_archive\":")
                    .append(i % 40 == 0 ? 1 : 0).append(",\"direct_source\":\"\",\"tv_archive_duration\":").append(i % 40 == 0 ? 7 : 0).append('}');
        }
        return b.append(']').toString().getBytes(StandardCharsets.UTF_8);
    }

    static byte[] vod(long now) {
        return vod(now, 0);
    }

    /** The films, with extra new ones at the end (a day's additions; ids from 2,000,000). */
    public static byte[] vod(long now, int extra) {
        StringBuilder b = new StringBuilder((FILMS + extra) * 360).append('[');
        for (int i = 0; i < FILMS + extra; i++) {
            if (i > 0) b.append(',');
            if (i >= FILMS) {
                b.append("{\"num\":").append(i + 1).append(",\"name\":\"EN - New Arrival ").append(i - FILMS + 1).append(" (2026)\",")
                        .append("\"stream_type\":\"movie\",\"stream_id\":").append(2_000_000 + i).append(",\"stream_icon\":\"\",\"rating\":\"7\",")
                        .append("\"added\":\"").append(now / 1000).append("\",\"category_id\":\"1\",\"container_extension\":\"mkv\"}");
                continue;
            }
            int year = 1960 + i % 66;
            b.append("{\"num\":").append(i + 1).append(",\"name\":\"EN - ").append(name(i)).append(" (").append(year).append(')')
                    .append(i % 9 == 0 ? " 4K" : "").append("\",\"stream_type\":\"movie\",\"stream_id\":").append(1_000_000 + i)
                    .append(",\"stream_icon\":\"https://image.tmdb.invalid/t/p/w600_and_h900_bestv2/").append(Integer.toString(0x10000000 + i * 7919, 36))
                    .append(".jpg\",\"rating\":\"").append(5 + i % 5).append(".1\",\"rating_5based\":").append(2 + i % 3).append(".6,\"added\":\"")
                    .append(now / 1000 - i * 900L).append("\",\"is_adult\":\"0\",\"category_id\":\"").append(i % FILM_CATEGORIES + 1)
                    .append("\",\"category_ids\":[").append(i % FILM_CATEGORIES + 1).append("],\"container_extension\":\"")
                    .append(i % 4 == 0 ? "mp4" : "mkv").append("\",\"custom_sid\":\"\",\"direct_source\":\"\"}");
        }
        return b.append(']').toString().getBytes(StandardCharsets.UTF_8);
    }

    static byte[] series(long now) {
        StringBuilder b = new StringBuilder(SERIES * 900).append('[');
        for (int i = 0; i < SERIES; i++) {
            if (i > 0) b.append(',');
            int year = 1980 + i % 46;
            b.append("{\"num\":").append(i + 1).append(",\"name\":\"EN - ").append(name(i * 7 + 3)).append(" (").append(year)
                    .append(")\",\"series_id\":").append(500_000 + i).append(",\"cover\":\"https://image.tmdb.invalid/t/p/w600_and_h900_bestv2/")
                    .append(Integer.toString(0x20000000 + i * 104729, 36)).append(".jpg\",\"plot\":\"In ").append(LANDS[i % LANDS.length])
                    .append(", the ").append(B[i % B.length].toLowerCase(Locale.ROOT)).append(" keepers of a ").append(A[i % A.length].toLowerCase(Locale.ROOT))
                    .append(" town face storms, feuds and one long summer that changes them all, as the harbour they love is sold off piece by piece.")
                    .append("\",\"cast\":\"Ada Marsh, Ben Holloway, Cara Penn, Dev Okafor\",\"director\":\"Elin Vance\",\"genre\":\"Drama / Mystery\",")
                    .append("\"releaseDate\":\"").append(year).append("-03-0").append(1 + i % 9).append("\",\"last_modified\":\"").append(now / 1000 - i * 3000L)
                    .append("\",\"rating\":\"").append(6 + i % 4).append(".4\",\"rating_5based\":3.2,\"backdrop_path\":[\"https://image.tmdb.invalid/t/p/w1280/")
                    .append(Integer.toString(0x30000000 + i, 36)).append(".jpg\"],\"youtube_trailer\":\"\",\"episode_run_time\":\"45\",\"category_id\":\"")
                    .append(i % SERIES_CATEGORIES + 1).append("\",\"category_ids\":[").append(i % SERIES_CATEGORIES + 1).append("]}");
        }
        return b.append(']').toString().getBytes(StandardCharsets.UTF_8);
    }

    /** XMLTV's time ("20261126190000 +0000"). */
    public static String time(long ms) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%04d%02d%02d%02d%02d%02d +0000", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND));
    }

    /** Where the guide starts for a time: on the half hour six hours before. */
    public static long guideStart(long now) {
        long half = 30 * 60_000L;
        return now - now % half - 6 * 3600_000L;
    }

    static byte[] xmltv(long now) {
        StringBuilder b = new StringBuilder(GUIDE_CHANNELS * PROGRAMMES_EACH * 520);
        b.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n<tv generator-info-name=\"made-up\">\n");
        for (int i = 0; i < GUIDE_CHANNELS; i++) {
            b.append("<channel id=\"").append(epgId(i)).append("\"><display-name>").append(B[i % B.length]).append(' ').append(A[(i / 7) % A.length])
                    .append(' ').append(i % 97 + 1).append("</display-name><icon src=\"http://picons.provider.invalid/").append(i).append(".png\"/></channel>\n");
        }
        String[] times = new String[PROGRAMMES_EACH + 1];
        long from = guideStart(now);
        for (int k = 0; k <= PROGRAMMES_EACH; k++) times[k] = time(from + k * PROGRAMME_MS);
        for (int i = 0; i < GUIDE_CHANNELS; i++) {
            for (int k = 0; k < PROGRAMMES_EACH; k++) {
                b.append("<programme start=\"").append(times[k]).append("\" stop=\"").append(times[k + 1]).append("\" channel=\"").append(epgId(i))
                        .append("\"><title lang=\"en\">").append(A[(i + k) % A.length]).append(' ').append(B[(i / 3 + k) % B.length])
                        .append(k % 3 == 0 ? " Live" : " Tonight").append("</title><desc lang=\"en\">Series ").append(i % 9 + 1).append(", episode ")
                        .append(k + 1).append(". ").append(A[k % A.length]).append(" and ").append(B[(k + 3) % B.length]).append(" look back at a week in ")
                        .append(LANDS[i % LANDS.length]).append(", with the people who keep its harbour, its market and its football club going through ")
                        .append("the winter.</desc><category lang=\"en\">").append(CATS[(i + k) % CATS.length]).append("</category>");
                if ((i + k) % 3 == 0) b.append("<icon src=\"http://images.provider.invalid/p/").append(i).append('-').append(k).append(".jpg\"/>");
                b.append("</programme>\n");
            }
        }
        return b.append("</tv>\n").toString().getBytes(StandardCharsets.UTF_8);
    }
}
