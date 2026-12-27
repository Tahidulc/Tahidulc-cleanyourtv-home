package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TP-Link Tapo cameras, watched live on the TV over the camera's own RTSP stream on the home network (TapoLiveActivity):
 * rtsp://user:password@camera:554/stream1 for HD, /stream2 for SD. The user and password are the "Camera Account" made
 * in the Tapo app (the camera's Settings, Advanced settings, Camera Account), not the TP-Link ID the app signs in with.
 *
 * Where they come from: the cameras set up on the TV itself (TapoSetupActivity), kept in the launcher's private
 * SharedPreferences, and the theme's config.json, for whoever prefers to write them there:
 * {@code "tapo_cameras": [{"name": "Front Right", "host": "192.168.1.50", "user": "...", "password": "..."}]}.
 * A camera set up on the TV wins over one of the same name in config.json. An entry with a name and nothing else shows
 * its tile ready to be set up. The password is never logged, put in an intent or shown: logs name the host and stream.
 *
 * Motion alerts are not here: Tapo has no Android TV app to pass them on (CameraAlert does Tuya Smart's), and the
 * camera's ONVIF events would need a listener running all the time, which the launcher avoids.
 */
final class TapoCameras {
    static final String PREFS = "tapo_cameras", KEY = "list", HD_KEY = "hd";
    static final int PORT = 554;

    /**
     * One camera: its name on the tile, where it is, and its Camera Account. fromConfig: read from config.json. cloud:
     * the TP-Link account's password, only for talking through the camera (TapoTalk); empty when not given.
     */
    static final class Cam {
        final String name, host, user, password, cloud;
        final boolean fromConfig;

        Cam(String name, String host, String user, String password, boolean fromConfig) {
            this(name, host, user, password, "", fromConfig);
        }

        Cam(String name, String host, String user, String password, String cloud, boolean fromConfig) {
            this.name = clean(name);
            this.host = clean(host);
            this.user = clean(user);
            this.password = password == null ? "" : password;
            this.cloud = cloud == null ? "" : cloud;
            this.fromConfig = fromConfig;
        }

        /** Whether the TV can talk through this camera: set up, and the TP-Link password given. */
        boolean canTalk() {
            return ready() && !cloud.isEmpty();
        }

        /** Everything the stream needs is there. */
        boolean ready() {
            return !host.isEmpty() && !user.isEmpty() && !password.isEmpty();
        }

        /** The name as the tiles show it: "Front Right camera" (a name that already says camera stays as it is). */
        String label() {
            return TapoCameras.label(name);
        }

        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                o.put("name", name).put("host", host).put("user", user).put("password", password);
                if (!cloud.isEmpty()) o.put("cloud_password", cloud);
            } catch (Exception ignored) { }
            return o;
        }
    }

    private TapoCameras() { }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    static String label(String name) {
        String n = clean(name);
        if (n.isEmpty()) return "Tapo camera";
        return n.toLowerCase(Locale.ROOT).contains("camera") ? n : n + " camera";
    }

    // ---- the stream ------------------------------------------------------------------------------------------------

    /**
     * What the setup form's address box holds, as the stream wants it: "192.168.1.50" or "192.168.1.50:8554", from
     * whatever was typed (a whole rtsp:// address, a trailing /stream1, spaces). Empty when nothing is left.
     */
    static String host(String typed) {
        String h = clean(typed);
        int scheme = h.indexOf("://");
        if (scheme >= 0) h = h.substring(scheme + 3);
        int at = h.lastIndexOf('@');
        if (at >= 0) h = h.substring(at + 1);
        int slash = h.indexOf('/');
        if (slash >= 0) h = h.substring(0, slash);
        h = h.replace(" ", "");
        if (h.endsWith(":" + PORT)) h = h.substring(0, h.length() - (":" + PORT).length());
        return h.toLowerCase(Locale.ROOT);
    }

    /** An IPv4 address (four numbers up to 255) or a plain host name, with an optional port. */
    static boolean validHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host;
        int colon = h.lastIndexOf(':');
        if (colon >= 0) {
            String port = h.substring(colon + 1);
            if (!port.matches("\\d{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) return false;
            h = h.substring(0, colon);
        }
        if (h.matches("[0-9.]+")) {
            String[] parts = h.split("\\.", -1);
            if (parts.length != 4) return false;
            for (String p : parts) {
                if (p.isEmpty() || p.length() > 3 || Integer.parseInt(p) > 255) return false;
            }
            return true;
        }
        return h.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*");
    }

    /** The stream's path: stream1 is the camera's HD picture, stream2 its SD one. */
    static String stream(boolean hd) {
        return hd ? "stream1" : "stream2";
    }

    /**
     * The RTSP address with the Camera Account in it, each part escaped (an @, : or / in a password would otherwise
     * break the address; the player reads them back unescaped). Only ever handed to the player, never logged.
     */
    static String streamUrl(Cam c, boolean hd) {
        String hostPort = c.host.contains(":") ? c.host : c.host + ":" + PORT;
        return "rtsp://" + escape(c.user) + ":" + escape(c.password) + "@" + hostPort + "/" + stream(hd);
    }

    /** What the logs say instead of the address: the host and the stream, no account. */
    static String logName(Cam c, boolean hd) {
        return c.host + " " + stream(hd);
    }

    /** RFC 3986 escaping for the user-info part: everything but the unreserved characters, as UTF-8 bytes. */
    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (byte by : s.getBytes(StandardCharsets.UTF_8)) {
            int ch = by & 0xFF;
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')
                    || ch == '-' || ch == '.' || ch == '_' || ch == '~') {
                b.append((char) ch);
            } else {
                b.append('%').append(Character.toUpperCase(Character.forDigit(ch >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(ch & 0xF, 16)));
            }
        }
        return b.toString();
    }

    // ---- the form --------------------------------------------------------------------------------------------------

    /** What is wrong with the form's answers, in words for the screen; null when they will do. */
    static String check(String name, String host, String user, String password) {
        if (clean(name).isEmpty()) return "Give the camera a name, like Front Right.";
        String h = host(host);
        if (h.isEmpty()) return "Type the camera's IP address, like 192.168.1.50.";
        if (!validHost(h)) return "That doesn't look like an IP address. It should be four numbers with dots, like 192.168.1.50.";
        if (clean(user).isEmpty()) return "Type the Camera Account's username (made in the Tapo app).";
        if (password == null || password.isEmpty()) return "Type the Camera Account's password.";
        return null;
    }

    // ---- when it can't be watched ----------------------------------------------------------------------------------

    static final int AUTH = 1, UNREACHABLE = 2, NO_STREAM = 3, REFUSED = 4, PLAYBACK = 5, OTHER = 6;

    /**
     * Which kind of trouble, from what the player said: its error code's name and the causes' class names and messages
     * run together (RTSP answers come as "DESCRIBE 401" and the like).
     */
    static int kind(String said) {
        String s = said == null ? "" : said.toLowerCase(Locale.ROOT);
        if (s.matches("(?s).*\\b(options|describe|setup|play) 401\\b.*") || s.contains("unauthorized")) return AUTH;
        if (s.matches("(?s).*\\b(describe|setup|play) (404|454|455|453)\\b.*")) return NO_STREAM;
        if (s.contains("econnrefused") || s.contains("connection refused")) return REFUSED;
        if (s.contains("timeout") || s.contains("timed out") || s.contains("ehostunreach") || s.contains("enetunreach")
                || s.contains("no route to host") || s.contains("network is unreachable") || s.contains("unknownhost")
                || s.contains("unable to resolve") || s.contains("failed to connect") || s.contains("network_connection_failed")
                || s.contains("io_network")) return UNREACHABLE;
        if (s.contains("decod") || s.contains("renderer") || s.contains("audio_track") || s.contains("format")) return PLAYBACK;
        return OTHER;
    }

    /** The heading for a kind of trouble. */
    static String title(int kind, String name) {
        String n = label(name);
        switch (kind) {
            case AUTH: return n + " turned down the password";
            case UNREACHABLE: return "Can't reach " + n;
            case NO_STREAM: return n + " has no live stream here";
            case REFUSED: return n + " isn't sharing its live view";
            case PLAYBACK: return "The TV couldn't play " + n;
            default: return "Couldn't open " + n;
        }
    }

    /** What to check, a line each, for a kind of trouble. */
    static List<String> checks(int kind, String host) {
        List<String> l = new ArrayList<>();
        String h = host == null || host.isEmpty() ? "the camera" : host;
        switch (kind) {
            case AUTH:
                l.add("Use the Camera Account's username and password, not your TP-Link ID's.");
                l.add("Tapo app: the camera, Settings, Advanced settings, Camera Account.");
                l.add("Hold OK on the camera's tile (or press Menu here) to type them again.");
                break;
            case UNREACHABLE:
                l.add("Is the camera on, and on the same Wi-Fi as the TV?");
                l.add("Is " + h + " still its address? Tapo app: the camera, Settings, Device info.");
                l.add("Reserve that address for the camera in your router, so it doesn't change.");
                break;
            case NO_STREAM:
                l.add("Make the Camera Account in the Tapo app: the camera, Settings, Advanced settings.");
                l.add("Update the camera's firmware in the Tapo app if it asks.");
                l.add("Press Up or Down to try the other quality.");
                break;
            case REFUSED:
                l.add("Turn Privacy mode off for this camera in the Tapo app.");
                l.add("Make the Camera Account: the camera, Settings, Advanced settings, Camera Account.");
                l.add("Is " + h + " the camera's address, not another device's?");
                break;
            case PLAYBACK:
                l.add("Press Up or Down for the SD stream: it is lighter for the TV.");
                l.add("Restart the camera from the Tapo app if it keeps happening.");
                break;
            default:
                l.add("Is the camera on, and on the same Wi-Fi as the TV?");
                l.add("Check its Camera Account in the Tapo app (Settings, Advanced settings).");
                l.add("Press Up or Down to try the other quality.");
                break;
        }
        return l;
    }

    // ---- the list --------------------------------------------------------------------------------------------------

    /** The cameras in config.json's "tapo_cameras" (null or none: an empty list). */
    static List<Cam> fromConfig(JSONObject theme) {
        List<Cam> out = new ArrayList<>();
        JSONArray a = theme == null ? null : theme.optJSONArray("tapo_cameras");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Cam c = new Cam(o.optString("name", ""), host(o.optString("host", o.optString("ip", ""))),
                    o.optString("user", o.optString("username", "")), o.optString("password", ""),
                    o.optString("cloud_password", ""), true);
            if (!c.name.isEmpty() || !c.host.isEmpty()) out.add(c.name.isEmpty() ? new Cam("Tapo", c.host, c.user, c.password, c.cloud, true) : c);
        }
        return out;
    }

    /** The cameras kept on the TV, from their JSON in the preferences (anything unreadable: none). */
    static List<Cam> fromPrefs(String json) {
        List<Cam> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Cam c = new Cam(o.optString("name", ""), o.optString("host", ""), o.optString("user", ""),
                        o.optString("password", ""), o.optString("cloud_password", ""), false);
                if (!c.name.isEmpty()) out.add(c);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static String toPrefs(List<Cam> cams) {
        JSONArray a = new JSONArray();
        for (Cam c : cams) if (!c.fromConfig) a.put(c.json());
        return a.toString();
    }

    /**
     * Every camera: the TV's own first, in the order they were added, then config.json's that the TV has none of the
     * same name for. Then put in the theme's "cameras" order where their names are in it (the first of that list is
     * the one the Control Centre's camera opens).
     */
    static List<Cam> merge(List<Cam> prefs, List<Cam> config, List<String> order) {
        List<Cam> all = new ArrayList<>();
        for (Cam c : prefs) {
            // The TV's copy, with config.json's TP-Link password when the TV's has none.
            Cam theirs = find(config, c.name);
            all.add(c.cloud.isEmpty() && theirs != null && !theirs.cloud.isEmpty()
                    ? new Cam(c.name, c.host, c.user, c.password, theirs.cloud, false) : c);
        }
        for (Cam c : config) {
            if (find(all, c.name) == null) all.add(c);
        }
        if (order == null || order.isEmpty()) return all;
        List<Cam> sorted = new ArrayList<>();
        for (String n : order) {
            Cam c = find(all, n);
            if (c != null && !sorted.contains(c)) sorted.add(c);
        }
        for (Cam c : all) if (!sorted.contains(c)) sorted.add(c);
        return sorted;
    }

    /**
     * The camera the Control Centre's camera tile opens, when it is a Tapo one: the first Tapo camera when Tuya Smart
     * isn't on the TV, else only the one named first in the theme's "cameras" list (Tuya's first camera otherwise).
     */
    static Cam first(List<Cam> tapo, List<String> order, boolean tuya) {
        if (tapo == null || tapo.isEmpty()) return null;
        if (!tuya) return tapo.get(0);
        return order == null || order.isEmpty() ? null : find(tapo, order.get(0));
    }

    static Cam find(List<Cam> cams, String name) {
        if (name == null) return null;
        String n = name.trim();
        for (Cam c : cams) if (c.name.equalsIgnoreCase(n)) return c;
        return null;
    }

    /** The list with cam put in place of the one called was (or the one of its own name), or added at the end. */
    static List<Cam> put(List<Cam> prefs, String was, Cam cam) {
        List<Cam> out = new ArrayList<>();
        boolean done = false;
        for (Cam c : prefs) {
            boolean same = c.name.equalsIgnoreCase(cam.name) || (was != null && c.name.equalsIgnoreCase(was.trim()));
            if (same) {
                if (!done) out.add(cam);
                done = true;
            } else {
                out.add(c);
            }
        }
        if (!done) out.add(cam);
        return out;
    }

    static List<Cam> remove(List<Cam> prefs, String name) {
        List<Cam> out = new ArrayList<>();
        for (Cam c : prefs) if (!c.name.equalsIgnoreCase(name == null ? "" : name.trim())) out.add(c);
        return out;
    }

    // ---- on the TV -------------------------------------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static List<Cam> saved(Context c) {
        return fromPrefs(prefs(c).getString(KEY, ""));
    }

    static List<Cam> all(Context c) {
        return merge(saved(c), fromConfig(Config.themeJson(c)), CameraAlert.cameras(c));
    }

    static Cam get(Context c, String name) {
        return find(all(c), name);
    }

    static void save(Context c, String was, Cam cam) {
        prefs(c).edit().putString(KEY, toPrefs(put(saved(c), was, cam))).apply();
        // The motion watcher on the camera as it is now (a new address or account, or a camera just added).
        TapoMotion.refresh(c);
    }

    static void delete(Context c, String name) {
        prefs(c).edit().putString(KEY, toPrefs(remove(saved(c), name))).apply();
        TapoMotion.refresh(c);
    }

    // ---- the switches ----------------------------------------------------------------------------------------------

    /** The two switches' keys in the preferences (set from the Control Centre) and in config.json. */
    static final String HOME_TILE = "home_tile", MOTION_ALERTS = "motion_alerts";
    static final String THEME_HOME_TILE = "tapo_home_tile", THEME_MOTION_ALERTS = "tapo_motion_alerts";

    /** What was chosen on the TV for a switch; null while it never has been. */
    static Boolean chosen(Context c, String key) {
        SharedPreferences p = prefs(c);
        return p.contains(key) ? p.getBoolean(key, true) : null;
    }

    /** The theme's word on a switch (config.json); null without one. */
    static Boolean theme(Context c, String key) {
        JSONObject j = Config.themeJson(c);
        return j == null || !j.has(key) ? null : j.optBoolean(key, true);
    }

    /** Camera on Home: the first camera live in Home's top right corner (on unless switched off). */
    static boolean homeTile(Context c) {
        return TapoRules.setting(chosen(c, HOME_TILE), theme(c, THEME_HOME_TILE));
    }

    /** Camera motion alerts: a card with the camera live over the app on when it sees movement (on unless switched off). */
    static boolean motionAlerts(Context c) {
        return TapoRules.setting(chosen(c, MOTION_ALERTS), theme(c, THEME_MOTION_ALERTS));
    }

    static void choose(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).apply();
        if (MOTION_ALERTS.equals(key)) TapoMotion.refresh(c);
    }

    /** Marks: when a phone last passed an alert on, and when a camera was last found to answer no pull (TapoRules). */
    private static final String PHONE_AT = "phone_alert_at", SILENT_AT = "silent_at_";

    static boolean phoneTells(Context c) {
        return TapoRules.holds(System.currentTimeMillis(), prefs(c).getLong(PHONE_AT, 0), TapoRules.PHONE_MS);
    }

    static void phoneTold(Context c) {
        prefs(c).edit().putLong(PHONE_AT, System.currentTimeMillis()).apply();
    }

    static boolean silent(Context c, String host) {
        return TapoRules.holds(System.currentTimeMillis(), prefs(c).getLong(SILENT_AT + host, 0), TapoRules.SILENT_MS);
    }

    static void setSilent(Context c, String host) {
        prefs(c).edit().putLong(SILENT_AT + host, System.currentTimeMillis()).apply();
    }

    /** Whether a camera by this name is a Tapo one here: it stands in for Tuya Smart's camera of the same name. */
    static boolean isTapo(Context c, String name) {
        return name != null && find(all(c), name) != null;
    }

    /** HD or SD, as last chosen for this camera (HD at first). */
    static boolean hd(Context c, String name) {
        return prefs(c).getBoolean(HD_KEY + "." + name.toLowerCase(Locale.ROOT), true);
    }

    static void hd(Context c, String name, boolean hd) {
        prefs(c).edit().putBoolean(HD_KEY + "." + name.toLowerCase(Locale.ROOT), hd).apply();
    }

    /** Sound in the full-screen view, as last chosen for this camera (on at first). Home's tile and the motion card: never. */
    static boolean sound(Context c, String name) {
        return prefs(c).getBoolean("sound." + name.toLowerCase(Locale.ROOT), true);
    }

    static void sound(Context c, String name, boolean on) {
        prefs(c).edit().putBoolean("sound." + name.toLowerCase(Locale.ROOT), on).apply();
    }

    /** The "Add a Tapo camera" tile: while none is set up, unless the theme says "tapo_add_tile": false. */
    static boolean offerAdd(Context c, List<Cam> cams) {
        return cams.isEmpty() && Config.themeOnly(c, "tapo_add_tile", true);
    }

    /** OK on a camera: its live view when it is set up, else its setup form (name null: a new camera). */
    static void open(Context c, String name) {
        Cam cam = name == null ? null : get(c, name);
        Intent i = new Intent(c, cam != null && cam.ready() ? TapoLiveActivity.class : TapoSetupActivity.class);
        if (name != null) i.putExtra("name", name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception ignored) { }
    }

    /** Its setup form, to change it (or a new one with name null). */
    static void edit(Context c, String name) {
        Intent i = new Intent(c, TapoSetupActivity.class);
        if (name != null) i.putExtra("name", name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception ignored) { }
    }
}
