package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A picture of the ground a game is at, for the fixture poster: the venue's name as the match data the app reads has it
 * (ESPN's, FotMob's), looked up on Wikipedia (its REST page summary: the article's own picture, the original else its
 * thumbnail; a disambiguation page or a drawing passed over), asked with a user agent that says what the app is
 * (Wikimedia's rule; nothing about the family), else TheSportsDB's picture of the home club's ground when its ground is
 * the same (through the line-ups' own paced queue, LineupSources.get, a generic user agent). Each ground is fetched once:
 * kept on the device downscaled to about KEEP_W across as a JPEG (a ground with none is asked again after a day). Off
 * the main thread. The lookups are pure but for the network, handed in (Http), so the tests fake it.
 */
public final class Stadiums {
    private Stadiums() {}

    /** Wikimedia's user agent for these (it refuses a generic one). */
    public static final String WIKI_UA = "HomefieldTV/1.0 (TV app; stadium pictures)";
    /** A ground's picture is kept about this wide. */
    public static final int KEEP_W = 1920;
    /** A ground with no picture is asked again after this long. */
    public static final long MISS_MS = 24 * 3_600_000L;

    /** The network as the lookups need it (faked in the tests): a body as text, null when it does not come. */
    public interface Http {
        String text(String url, String userAgent);
    }

    /** Pure: Wikipedia's page summary for a title ("Anfield": .../page/summary/Anfield). */
    public static String summaryUrl(String title) {
        String t = title == null ? "" : title.trim().replace(' ', '_');
        try {
            return "https://en.wikipedia.org/api/rest_v1/page/summary/" + URLEncoder.encode(t, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            return "https://en.wikipedia.org/api/rest_v1/page/summary/" + t;
        }
    }

    /** Pure: the titles tried for a venue, in order: its name, then "… Stadium" for a name without the word. */
    static List<String> titles(String venue) {
        List<String> out = new ArrayList<>();
        String v = venue == null ? "" : venue.trim();
        if (v.isEmpty()) return out;
        out.add(v);
        if (!v.toLowerCase(Locale.ROOT).contains("stadium")) out.add(v + " Stadium");
        return out;
    }

    /**
     * Pure: the photo in a page summary: its original picture, else its thumbnail; "" for a disambiguation page, none, or
     * a drawing (an SVG, a GIF: a logo or a map, not the ground).
     */
    public static String pick(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONObject o = new JSONObject(json);
            if ("disambiguation".equals(o.optString("type"))) return "";
            for (String k : new String[]{"originalimage", "thumbnail"}) {
                JSONObject im = o.optJSONObject(k);
                String u = im == null ? "" : im.optString("source", "");
                if (photo(u)) return u;
            }
        } catch (org.json.JSONException e) {
            return "";
        }
        return "";
    }

    /** Pure: whether an address is a photo (a JPEG, a PNG or a WebP), not a drawing. */
    static boolean photo(String u) {
        if (u == null || !u.startsWith("https://")) return false;
        String l = u.toLowerCase(Locale.ROOT);
        int q = l.indexOf('?');
        if (q >= 0) l = l.substring(0, q);
        return l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp");
    }

    /** Pure: TheSportsDB's team search for a club. */
    public static String sportsDbUrl(String club) {
        try {
            return "https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t=" + URLEncoder.encode(club == null ? "" : club.trim(), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    /**
     * Pure: the home club's ground's picture in TheSportsDB's team search, when its ground is the venue (or no venue is
     * known): the football club ESPN's id names, else the one by its name; "" for none.
     */
    public static String sportsDbPick(String json, String club, String clubId, String venue) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONArray teams = new JSONObject(json).optJSONArray("teams");
            JSONObject best = null;
            for (int i = 0; teams != null && i < teams.length(); i++) {
                JSONObject t = teams.optJSONObject(i);
                if (t == null || !"Soccer".equalsIgnoreCase(t.optString("strSport"))) continue;
                if ("Female".equalsIgnoreCase(t.optString("strGender"))) continue;
                if (clubId != null && !clubId.isEmpty() && clubId.equals(t.optString("idESPN"))) {
                    best = t;
                    break;
                }
                if (best == null && LineupSources.sameClub(t.optString("strTeam", ""), club)) best = t;
            }
            if (best == null) return "";
            String ground = best.optString("strStadium", "");
            if (venue != null && !venue.trim().isEmpty() && !sameGround(ground, venue)) return "";
            String u = best.optString("strStadiumThumb", "");
            if (u.isEmpty() || "null".equals(u)) u = best.optString("strStadiumFanart", "");
            return u.startsWith("http") ? u.replace("http://", "https://") : "";
        } catch (org.json.JSONException e) {
            return "";
        }
    }

    /** Pure: two names of one ground ("St. James' Park" and "St James Park"; "Emirates Stadium" and "Emirates"). */
    static boolean sameGround(String a, String b) {
        String x = plain(a), y = plain(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        return x.equals(y) || x.startsWith(y) || y.startsWith(x);
    }

    private static String plain(String s) {
        String n = java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        n = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\b(the|stadium|stadion|estadio|stade|ground)\\b", "");
        return n.replaceAll("\\s+", "");
    }

    /**
     * Where a ground's picture is: Wikipedia's (each title in turn), else TheSportsDB's for the home club's own ground;
     * "" for none; null when nothing could be asked (no network: asked again, not kept as a miss).
     */
    public static String find(Http http, String venue, String homeClub, String homeId) {
        boolean asked = false;
        for (String t : titles(venue)) {
            String body = http.text(summaryUrl(t), WIKI_UA);
            if (body == null) continue;
            asked = true;
            String u = pick(body);
            if (!u.isEmpty()) return u;
        }
        if (homeClub != null && !homeClub.trim().isEmpty()) {
            String body = http.text(sportsDbUrl(homeClub), LineupSources.GENERIC);
            if (body != null) {
                asked = true;
                String u = sportsDbPick(body, homeClub, homeId, venue);
                if (!u.isEmpty()) return u;
            }
        }
        return asked ? "" : null;
    }

    /** Pure: what a ground's kept file is named by. */
    static String fileName(String venue, String homeClub) {
        String key = (venue == null || venue.trim().isEmpty() ? "club:" + (homeClub == null ? "" : homeClub.trim()) : venue.trim())
                .toLowerCase(Locale.ROOT);
        return Integer.toHexString(key.hashCode()) + ".jpg";
    }

    /** The device's network: Wikimedia's hosts with WIKI_UA, TheSportsDB's through the line-ups' queue. */
    public static final Http NET = (url, ua) -> {
        try {
            if (url.contains("thesportsdb.com")) {
                if (LineupSources.cooling()) return null;
                return LineupSources.get(url);
            }
            return new String(Net.get(url, ua, 6_000, 10_000, 2 << 20), StandardCharsets.UTF_8);
        } catch (Net.HttpError e) {
            // no such page: asked, nothing there; anything else is asked again
            return e.code == 404 ? "" : null;
        } catch (Exception e) {
            return null;
        }
    };

    /**
     * A ground's picture, decoded small enough to draw (about KEEP_W across): kept on the device once fetched, else looked
     * up and fetched now (off the main thread); null when there is none (the poster's night sky then).
     */
    public static Bitmap picture(Context c, String venue, String homeClub, String homeId) {
        if ((venue == null || venue.trim().isEmpty()) && (homeClub == null || homeClub.trim().isEmpty())) return null;
        File dir = new File(c.getCacheDir(), "stadiums");
        File f = new File(dir, fileName(venue, homeClub)), miss = new File(dir, f.getName() + ".none");
        try {
            if (f.isFile() && f.length() > 0) return decode(f);
            if (miss.isFile() && System.currentTimeMillis() - miss.lastModified() < MISS_MS) return null;
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            String url = find(NET, venue, homeClub, homeId);
            if (url == null) return null;
            if (url.isEmpty()) {
                touch(miss);
                return null;
            }
            byte[] raw = fetch(url);
            Bitmap b = raw == null ? null : decodeSmall(raw);
            if (b == null) {
                touch(miss);
                return null;
            }
            File tmp = new File(dir, f.getName() + ".part");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                b.compress(Bitmap.CompressFormat.JPEG, 86, out);
            }
            if (!tmp.renameTo(f)) f.delete();
            return b;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static void touch(File f) {
        try {
            if (!f.createNewFile()) f.setLastModified(System.currentTimeMillis());
        } catch (IOException ignored) {
            // asked again next time
        }
    }

    private static byte[] fetch(String url) {
        try {
            String ua = url.contains("wikimedia.org") || url.contains("wikipedia.org") ? WIKI_UA : LineupSources.GENERIC;
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(6_000);
            h.setReadTimeout(15_000);
            h.setRequestProperty("User-Agent", ua);
            try {
                if (h.getResponseCode() != 200) return null;
                try (java.io.InputStream in = h.getInputStream()) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[16_384];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        out.write(buf, 0, n);
                        if (out.size() > 24 << 20) return null;
                    }
                    return out.toByteArray();
                }
            } finally {
                h.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Pure: the power of two a picture w across is decoded down by so it is still KEEP_W across or more. */
    static int sampleFor(int w) {
        int s = 1;
        while (w / (s * 2) >= KEEP_W) s *= 2;
        return s;
    }

    private static Bitmap decodeSmall(byte[] raw) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (o.outWidth <= 0) return null;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sampleFor(o.outWidth);
        Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length, d);
        if (b == null || b.getWidth() <= KEEP_W) return b;
        Bitmap s = Bitmap.createScaledBitmap(b, KEEP_W, Math.max(1, Math.round(b.getHeight() * KEEP_W / (float) b.getWidth())), true);
        if (s != b) b.recycle();
        return s;
    }

    private static Bitmap decode(File f) {
        return BitmapFactory.decodeFile(f.getPath());
    }
}
