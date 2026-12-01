package com.gathin.homefieldtv;

import com.gathin.broadcast.Catalogues;
import com.gathin.broadcast.SkyListing;
import com.gathin.homefieldtv.engine.FakeHttp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One screen of the TV guide made up for the pictures' timing tests: eight UK channels over three hours, and the UK guide
 * catalogues as each answers (Sky's list of channels and each channel's day, Freeview's day of about 2 MB, Virgin Media's
 * channels and six-hour segments), with the programmes' pictures (JPEGs at each width asked for; one in six of Sky's
 * episode pictures its "Image unavailable" card, a PNG), all on a FakeHttp that PicFetch.route sends the catalogues'
 * addresses to. Every title is invented. The phone's tests have the same in overlays/javatest.
 */
public final class GuideWorld {
    /** The channels as a playlist names them, and where each is listed: Sky, Freeview, Virgin Media. */
    public static final String[][] CHANNELS = {
            {"UK: BBC One HD", "BBC One NW HD", "BBC One", ""},
            {"UK: ITV1 HD", "ITV1 HD", "ITV1", ""},
            {"UK: Channel 4 HD", "Channel 4 HD", "Channel 4", ""},
            {"UK: Dave HD", "", "U&Dave", "U&Dave"},
            {"UK: Sky Sports Main Event FHD", "SkySpMainEvHD", "", ""},
            {"UK: Sky Atlantic HD", "Sky Atlantic HD", "", "Sky Atlantic HD"},
            {"UK: TNT Sports 1 HD", "", "", "TNT Sports 1 HD"},
            {"UK: Gold HD", "", "", "U&Gold HD"}};
    private static final String[] T1 = {"Harbour", "Lantern", "Kitchen", "Meadow", "Copper", "Signal", "Orchard", "Summit", "Voyage", "Ember"};
    private static final String[] T2 = {"Lights", "Rescue", "Detectives", "Journeys", "Challenge", "Stories", "Watch", "Tonight", "Files", "Club"};
    public static final long HOUR = 3600_000L;
    /** The widths pictures are served at (Sky's and Virgin Media's), and Freeview's one. */
    public static final int[] WIDTHS = {320, 640, 1280, 1920};

    /** One programme on the screen. */
    public static final class Programme {
        public final int channel;
        public final String title;
        public final long start, stop;

        Programme(int channel, String title, long start, long stop) {
            this.channel = channel;
            this.title = title;
            this.start = start;
            this.stop = stop;
        }
    }

    public final long now, from, to;
    public final List<Programme> screen = new ArrayList<>();
    private final FakeHttp http;
    private final java.util.Map<Integer, byte[]> jpegs = new java.util.HashMap<>();
    private final java.util.function.IntFunction<byte[]> maker;
    private final byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    /** The world for a time, its pages on http (PicFetch.route set to it by route()). */
    public GuideWorld(FakeHttp http, long now) {
        this(http, now, null);
    }

    /** As above, its pictures made by maker (a width: a JPEG's bytes). */
    public GuideWorld(FakeHttp http, long now, java.util.function.IntFunction<byte[]> maker) {
        this.http = http;
        this.maker = maker;
        this.now = now;
        // The last half past the hour (the screen then has four programmes a channel, the first begun already).
        long half = hour(now) + 30 * 60_000L;
        from = half > now ? half - HOUR : half;
        to = from + 3 * HOUR;
        for (int c = 0; c < CHANNELS.length; c++) {
            for (long t = hour(from); t < to; t += HOUR) screen.add(new Programme(c, title(c, t), t, t + HOUR));
        }
        serve();
    }

    /** Where PicFetch (and the apps' picture readers, in the tests) send an address: to http, by its host and path. */
    public java.util.function.UnaryOperator<String> route() {
        String base = http.base();
        return u -> {
            int s = u.indexOf("://");
            return s < 0 ? u : base + "/" + u.substring(s + 3);
        };
    }

    static long hour(long t) {
        return t - Math.floorMod(t, HOUR);
    }

    /** A programme's invented title (the same in every catalogue). */
    public static String title(int channel, long start) {
        int k = (int) Math.floorMod(start / HOUR + channel * 7L, 100);
        return T1[k % T1.length] + " " + T2[(k / T1.length) % T2.length];
    }

    static String uuid(int channel, long start) {
        return String.format(Locale.ROOT, "%08x-0000-4000-8000-%012x", channel, start / 1000);
    }

    /** Whether a programme's Sky episode picture is Sky's "Image unavailable" card. */
    public static boolean unavailable(int channel, long start) {
        // One in six; on Sky Sports Main Event (Sky's only) also one in four, so every screen has one there.
        return Math.floorMod(start / HOUR + channel, 6) == 0 || channel == 4 && Math.floorMod(start / HOUR, 4) == 0;
    }

    private void page(String url, String body) {
        http.put(path(url), body.getBytes(StandardCharsets.UTF_8), "application/json", true);
    }

    static String path(String url) {
        int s = url.indexOf("://");
        return "/" + url.substring(s + 3);
    }

    private void serve() {
        long day0 = Catalogues.dayStart(from - HOUR) * 1000L, day1 = Catalogues.dayStart(to + HOUR) * 1000L;
        // Sky: its list of channels (some 300), each of ours' days.
        StringBuilder sv = new StringBuilder("{\"documentId\":\"1\",\"services\":[");
        for (int i = 0; i < 300; i++) {
            if (i > 0) sv.append(',');
            String t = i < CHANNELS.length && !CHANNELS[i][1].isEmpty() ? CHANNELS[i][1] : "Filler " + i + " HD";
            sv.append("{\"sid\":\"").append(2000 + i).append("\",\"c\":\"").append(100 + i).append("\",\"t\":\"").append(t)
                    .append("\",\"xsg\":3,\"sg\":1,\"sf\":\"HD\",\"adult\":false,\"local\":false}");
        }
        page(SkyListing.SERVICES, sv.append("]}").toString());
        for (int c = 0; c < CHANNELS.length; c++) {
            if (CHANNELS[c][1].isEmpty()) continue;
            String sid = String.valueOf(2000 + c);
            for (long d = day0; d <= day1; d += 24 * HOUR) {
                StringBuilder ev = new StringBuilder("{\"schedule\":[{\"sid\":\"").append(sid).append("\",\"events\":[");
                for (long t = d; t < d + 24 * HOUR; t += HOUR) {
                    if (t > d) ev.append(',');
                    ev.append("{\"st\":").append(t / 1000).append(",\"d\":3600,\"eid\":\"E").append(t / 1000).append("\",\"t\":\"").append(title(c, t))
                            .append("\",\"sy\":\"A made-up programme.\",\"eg\":5,\"esg\":0,\"r\":\"--\",\"s\":true,\"ad\":false,\"hd\":true,")
                            .append("\"programmeuuid\":\"").append(uuid(c, t)).append("\",\"seasonuuid\":\"").append(uuid(c + 100, t))
                            .append("\",\"seriesuuid\":\"").append(uuid(c + 200, 0)).append("\"}");
                    for (int w : WIDTHS) {
                        http.put(path(SkyListing.picture(uuid(c, t), w)), unavailable(c, t) ? png : jpeg(w), unavailable(c, t) ? "image/png" : "image/jpeg", false);
                        http.put(path(SkyListing.picture(uuid(c + 100, t), w)), jpeg(w), "image/jpeg", false);
                        http.put(path(SkyListing.picture(uuid(c + 200, 0), w)), jpeg(w), "image/jpeg", false);
                    }
                }
                String date = java.time.Instant.ofEpochMilli(d).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
                page(String.format(SkyListing.SCHEDULE, date, sid), ev.append("]}]}").toString());
            }
        }
        // Freeview: each day, some 120 channels (about 2 MB).
        for (long d = day0; d <= day1; d += 24 * HOUR) {
            StringBuilder fv = new StringBuilder(2_200_000).append("{\"status\":\"success\",\"data\":{\"programs\":[");
            for (int i = 0; i < 120; i++) {
                if (i > 0) fv.append(',');
                String name = i < CHANNELS.length && !CHANNELS[i][2].isEmpty() ? CHANNELS[i][2] : "Filler " + i;
                fv.append("{\"service_id\":\"").append(4000 + i).append("\",\"title\":\"").append(name).append("\",\"events\":[");
                for (long t = d; t < d + 24 * HOUR; t += HOUR) {
                    if (t > d) fv.append(',');
                    int c = i < CHANNELS.length ? i : 50 + i;
                    String img = "https://img.freeview.invalid/p/" + c + "-" + t / 1000 + ".jpg";
                    fv.append("{\"program_id\":\"P").append(i).append('-').append(t / 1000).append("\",\"event_locator\":\"dvb://233a..").append(i)
                            .append(";").append(t / 1000).append("\",\"main_title\":\"").append(title(c, t)).append("\",\"secondary_title\":\"")
                            .append("A made-up programme about the people who keep a harbour town going through a long and stormy winter.")
                            .append("\",\"image_url\":\"").append(img).append("\",\"start_time\":\"")
                            .append(java.time.Instant.ofEpochMilli(t).toString().replace("Z", "+0000")).append("\",\"duration\":\"PT1H\",")
                            .append("\"uri\":\"/programme/").append(i).append('/').append(t / 1000).append("\",\"fallback_image_url\":\"")
                            .append("https://img.freeview.invalid/fallback/").append(i).append(".png\",\"has_audio_description\":false,")
                            .append("\"has_signing\":false,\"is_hd\":true,\"genre\":\"Entertainment\"}");
                    if (i < CHANNELS.length) http.put(path(img) + "?w=" + Catalogues.FREEVIEW_WIDTH, jpeg(800), "image/jpeg", false);
                }
                fv.append("]}");
            }
            page(String.format(Locale.ROOT, Catalogues.FREEVIEW, d / 1000), fv.append("]}}").toString());
        }
        // Virgin Media: its channels (some 300), and the six-hour segments.
        StringBuilder vc = new StringBuilder("[");
        for (int i = 0; i < 300; i++) {
            if (i > 0) vc.append(',');
            String name = i < CHANNELS.length && !CHANNELS[i][3].isEmpty() ? CHANNELS[i][3] : "Filler " + i;
            vc.append("{\"id\":\"").append(6000 + i).append("\",\"name\":\"").append(name).append("\",\"logicalChannelNumber\":").append(100 + i)
                    .append(",\"isHidden\":false,\"imageStream\":{\"full\":\"https://img.virgin.invalid/").append(i).append(".png\"}}");
        }
        page(Catalogues.VIRGIN_CHANNELS, vc.append("]").toString());
        for (long s = Math.floorDiv(from - HOUR, 6 * HOUR) * 6 * HOUR; s <= to + HOUR; s += 6 * HOUR) {
            StringBuilder vs = new StringBuilder("{\"entries\":[");
            for (int i = 0; i < 300; i++) {
                if (i > 0) vs.append(',');
                int c = i < CHANNELS.length ? i : 50 + i;
                vs.append("{\"channelId\":\"").append(6000 + i).append("\",\"events\":[");
                for (long t = s; t < s + 6 * HOUR; t += HOUR) {
                    if (t > s) vs.append(',');
                    String id = "crid:~~2F~~2Fbds.tv~~2F" + c + "x" + t / 1000;
                    vs.append("{\"id\":\"").append(id).append(",imi:").append(Long.toHexString(t)).append("\",\"startTime\":").append(t / 1000)
                            .append(",\"endTime\":").append((t + HOUR) / 1000).append(",\"title\":\"").append(title(c, t)).append("\"}");
                    if (i < CHANNELS.length) for (int w : WIDTHS) http.put(path(Catalogues.virginImage(id, w)), jpeg(w), "image/jpeg", false);
                }
                vs.append("]}");
            }
            page(String.format(Catalogues.VIRGIN_SEGMENT, Catalogues.virginSegment(s)), vs.append("]}").toString());
        }
    }

    /**
     * A picture w wide (16:9) as served: made by the test's own maker (a real JPEG, in the apps' tests), else bytes of a
     * JPEG's size that only say they are one (for the finder, which never reads them); made once a width.
     */
    public synchronized byte[] jpeg(int w) {
        byte[] had = jpegs.get(w);
        if (had != null) return had;
        had = maker != null ? maker.apply(w) : null;
        if (had == null) {
            had = new byte[Math.max(2_000, w * (w * 9 / 16) / 12)];
            had[0] = (byte) 0xFF;
            had[1] = (byte) 0xD8;
            had[2] = (byte) 0xFF;
        }
        jpegs.put(w, had);
        return had;
    }
}
