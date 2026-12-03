package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A player's real photo for the board's alerts (a card, a substitution, a goal), found in this order: the feed's own headshot by
 * the player's id (ESPN's, FotMob's), and, with no id or when that answers 404, a lookup by name and club (TheSportsDB's
 * player search); only then none (the board shows his initials). Each player is looked up once and the answer kept for days
 * (a miss for a day), off the main thread. The lookups are pure but for the network, which is handed in (Http), so they can be
 * tried without one.
 */
public final class PlayerFaces {
    private PlayerFaces() { }

    /** What the lookups ask the network: a body, and a status. */
    public interface Http {
        /** The body at url, null for none (a failed or empty answer). */
        String get(String url) throws IOException;

        /** The HTTP status of url (200 found, 404 none). */
        int status(String url) throws IOException;
    }

    /** Where the answers are kept (a url, "" for none), with the time they were. */
    public interface Store {
        String get(String key);

        void put(String key, String value);
    }

    /** A found photo is kept this long, a miss this long. */
    public static final long KEEP_MS = 7L * 24 * 3_600_000L, MISS_MS = 24L * 3_600_000L;

    // ---- the addresses --------------------------------------------------------------------------------------------------------

    /** Pure: ESPN's head and shoulders for a player by his id (null for none). */
    public static String espnUrl(String espnId) {
        return espnId == null || espnId.trim().isEmpty() ? null : "https://a.espncdn.com/i/headshots/soccer/players/full/" + espnId.trim() + ".png";
    }

    /** Pure: FotMob's picture for a player by his id (null for none). */
    public static String fotmobUrl(String fotmobId) {
        return fotmobId == null || fotmobId.trim().isEmpty() ? null : "https://images.fotmob.com/image_resources/playerimages/" + fotmobId.trim() + ".png";
    }

    /** Pure: TheSportsDB's search by player name. */
    public static String searchUrl(String name) {
        try {
            return "https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p=" + URLEncoder.encode(name == null ? "" : name.trim(), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    /** Pure: the addresses to try by id, in order: ESPN's, then FotMob's. */
    public static List<String> byId(String espnId, String fotmobId) {
        List<String> out = new ArrayList<>(2);
        if (espnUrl(espnId) != null) out.add(espnUrl(espnId));
        if (fotmobUrl(fotmobId) != null) out.add(fotmobUrl(fotmobId));
        return out;
    }

    // ---- the name lookup ------------------------------------------------------------------------------------------------------

    /**
     * Pure: the best cut-out in TheSportsDB's answer for this player and club ("" for none): a soccer player of the same club
     * first, else of the same name; its cut-out, else its thumbnail, at the small size.
     */
    public static String pick(String json, String name, String club) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONArray players = new JSONObject(json).optJSONArray("player");
            String best = "";
            for (int i = 0; players != null && i < players.length(); i++) {
                JSONObject p = players.getJSONObject(i);
                if (!"Soccer".equalsIgnoreCase(p.optString("strSport"))) continue;
                String img = p.optString("strCutout", "");
                if (img.isEmpty() || "null".equals(img)) img = p.optString("strThumb", "");
                if (img.isEmpty() || "null".equals(img)) continue;
                boolean sameClub = sameClub(p.optString("strTeam", ""), club);
                if (!sameClub && !sameName(name, p.optString("strPlayer", ""))) continue;
                if (best.isEmpty() || sameClub) best = img + "/small";
                if (sameClub) break;
            }
            return best;
        } catch (org.json.JSONException e) {
            return "";
        }
    }

    /** Pure: names alike without accents, case and the words that say what a club is. */
    static String plain(String s) {
        String t = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return t.replaceAll("[^a-z0-9 ]+", " ").replaceAll("\\b(fc|afc|cf|sc|ac|as|the)\\b", " ").trim().replaceAll("\\s+", " ");
    }

    /** Pure: the same club: one name holds the other. */
    static boolean sameClub(String a, String b) {
        String x = plain(a), y = plain(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || x.contains(y) || y.contains(x));
    }

    /** Pure: the same player: the same surname, and the same first name or the same first letter. */
    static boolean sameName(String a, String b) {
        String[] x = plain(a).split(" "), y = plain(b).split(" ");
        if (x.length == 0 || y.length == 0 || x[0].isEmpty() || y[0].isEmpty()) return false;
        if (!x[x.length - 1].equals(y[y.length - 1])) return false;
        if (x.length == 1 || y.length == 1) return true;
        return x[0].equals(y[0]) || x[0].charAt(0) == y[0].charAt(0) && (x[0].length() <= 2 || y[0].length() <= 2);
    }

    // ---- the order -----------------------------------------------------------------------------------------------------------

    private static long coolUntil;

    /**
     * The address of a player's photo, "" for none: kept answers first (a found one for days, a miss for a day), then his id's
     * pictures in order (ESPN's, FotMob's) while each answers 200, then the name search (TheSportsDB's) for him at his club.
     * Off the main thread.
     */
    public static String resolve(Http http, Store store, long now, String name, String club, String espnId, String fotmobId) {
        String key = !isEmpty(espnId) ? "e" + espnId.trim() : !isEmpty(fotmobId) ? "f" + fotmobId.trim() : "n" + plain(name) + "|" + plain(club);
        String kept = store == null ? null : store.get(key);
        if (kept != null) {
            int bar = kept.lastIndexOf('|');
            if (bar >= 0) {
                try {
                    long at = Long.parseLong(kept.substring(bar + 1));
                    String url = kept.substring(0, bar);
                    if (now - at < (url.isEmpty() ? MISS_MS : KEEP_MS) && now >= at) return url;
                } catch (NumberFormatException ignored) {
                    // looked up again
                }
            }
        }
        String found = "";
        boolean failed = false;
        for (String u : byId(espnId, fotmobId)) {
            try {
                if (http.status(u) == 200) {
                    found = u;
                    break;
                }
            } catch (IOException e) {
                failed = true;
            }
        }
        if (found.isEmpty() && !isEmpty(name) && now >= coolUntil) {
            try {
                found = pick(http.get(searchUrl(name)), name, club);
            } catch (IOException e) {
                failed = true;
                if (String.valueOf(e.getMessage()).contains("429")) coolUntil = now + 10 * 60_000L;
            }
        }
        // a failed ask (no network) is not kept: it is asked again another time
        if (store != null && (!found.isEmpty() || !failed)) store.put(key, found + "|" + now);
        return found;
    }

    private static boolean isEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }

    // ---- on the device -------------------------------------------------------------------------------------------------------

    /** The network as the board has it: a generic user agent, short timeouts. */
    public static final Http NET = new Http() {
        @Override public String get(String url) throws IOException {
            HttpURLConnection h = open(url);
            if (h.getResponseCode() != 200) {
                throw new IOException("HTTP " + h.getResponseCode());
            }
            try (InputStream in = h.getInputStream()) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        }

        @Override public int status(String url) throws IOException {
            HttpURLConnection h = open(url);
            int code = h.getResponseCode();
            h.disconnect();
            return code;
        }

        private HttpURLConnection open(String url) throws IOException {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(8000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0");
            return h;
        }
    };

    /** The kept answers in the app's preferences. */
    public static Store store(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("player_faces", Context.MODE_PRIVATE);
        return new Store() {
            @Override public String get(String key) {
                return p.getString(key, null);
            }

            @Override public void put(String key, String value) {
                p.edit().putString(key, value).apply();
            }
        };
    }

    /** A photo from its address, kept in the app's cache (so the second ask is the file); null when it does not come. Off the main thread. */
    public static Bitmap picture(Context c, String url) {
        if (url == null || url.isEmpty()) return null;
        File dir = new File(c.getCacheDir(), "player_faces");
        File f = new File(dir, Integer.toHexString(url.hashCode()) + ".img");
        try {
            if (!f.exists()) {
                if (!dir.exists() && !dir.mkdirs()) return null;
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(6000);
                h.setReadTimeout(8000);
                h.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (h.getResponseCode() != 200) return null;
                File tmp = new File(dir, f.getName() + ".part");
                try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                if (!tmp.renameTo(f)) return null;
            }
            return BitmapFactory.decodeFile(f.getPath());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** A player's photo (the whole order, then the picture), null for none. Off the main thread. */
    public static Bitmap photo(Context c, String name, String club, String espnId, String fotmobId) {
        String url = resolve(NET, store(c), System.currentTimeMillis(), name, club, espnId, fotmobId);
        return url.isEmpty() ? null : picture(c, url);
    }
}
