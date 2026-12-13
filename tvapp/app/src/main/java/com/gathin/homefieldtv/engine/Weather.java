package com.gathin.homefieldtv.engine;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The weather on the ambient screen, from Open-Meteo (api.open-meteo.com: free, no key, nothing about the family sent
 * but the place's latitude and longitude): now, today's high and low, and when the rain stops or starts in the next hours
 * ("dry by 23:00"). The place is found by name with Open-Meteo's geocoding (Settings › Appearance › Ambient mode › City).
 * A generic user agent; nothing kept but the last answer in memory. Asked for off the main thread only, every
 * REFRESH_MS at most, and only while the ambient screen shows or is about to (Ambient). Parsing is pure.
 */
public final class Weather {
    private Weather() {}

    /** How often it is asked for again while the ambient screen shows. */
    public static final long REFRESH_MS = 30 * 60_000L;
    /** A generic browser-like agent: nothing that tells the app or the TV apart. */
    static final String AGENT = "Mozilla/5.0 (Linux; Android)";
    private static final int TIMEOUT_MS = 8_000;
    /** The rain's start or end looked for this many hours ahead. */
    static final int HOURS_AHEAD = 6;

    /** A place found by name. */
    public static final class Place {
        public final String name, area, country;
        public final double lat, lon;

        public Place(String name, String area, String country, double lat, double lon) {
            this.name = name == null ? "" : name;
            this.area = area == null ? "" : area;
            this.country = country == null ? "" : country;
            this.lat = lat;
            this.lon = lon;
        }

        /** "Millbrook, Hampshire, United Kingdom" (what is known). */
        public String line() {
            StringBuilder b = new StringBuilder(name);
            if (!area.isEmpty() && !area.equals(name)) b.append(", ").append(area);
            if (!country.isEmpty()) b.append(", ").append(country);
            return b.toString();
        }
    }

    /** The weather now: the temperature (°C, rounded), WMO's code, today's high and low, the rain's next change. */
    public static final class Now {
        public final int temp, code, high, low;
        /** "dry by 23:00", "rain from 18:00", or "". */
        public final String change;

        public Now(int temp, int code, int high, int low, String change) {
            this.temp = temp;
            this.code = code;
            this.high = high;
            this.low = low;
            this.change = change == null ? "" : change;
        }

        /** "Light rain". */
        public String words() {
            return Weather.words(code);
        }

        /** "High 11° · Low 6° · dry by 23:00". */
        public String line() {
            String s = "High " + high + "° · Low " + low + "°";
            return change.isEmpty() ? s : s + " · " + change;
        }
    }

    // ---- addresses ------------------------------------------------------------------------------------------------

    /** Open-Meteo's forecast for a place: now, the hours' rain, today's high and low, in the place's own time. */
    public static String forecastUrl(double lat, double lon) {
        return String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                + "&current=temperature_2m,weather_code&hourly=precipitation,weather_code"
                + "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2", lat, lon);
    }

    /** Open-Meteo's geocoding: places called this. */
    public static String placesUrl(String name) {
        String n;
        try {
            n = URLEncoder.encode(name == null ? "" : name.trim(), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            n = "";
        }
        return "https://geocoding-api.open-meteo.com/v1/search?name=" + n + "&count=8&language=en&format=json";
    }

    // ---- reading the answers (pure) --------------------------------------------------------------------------------

    /** The places in a geocoding answer (none when it has none, or isn't one). */
    public static List<Place> parsePlaces(String json) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).optJSONArray("results");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (!o.has("latitude") || !o.has("longitude")) continue;
                out.add(new Place(o.optString("name", ""), o.optString("admin1", ""), o.optString("country", ""),
                        o.getDouble("latitude"), o.getDouble("longitude")));
            }
        } catch (JSONException | RuntimeException e) {
            out.clear();
        }
        return out;
    }

    /** The weather in a forecast answer, or null when it isn't one (the screen then shows none). */
    public static Now parse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            JSONObject cur = o.getJSONObject("current");
            double t = cur.getDouble("temperature_2m");
            int code = cur.optInt("weather_code", -1);
            String nowAt = cur.optString("time", "");
            JSONObject daily = o.getJSONObject("daily");
            int high = (int) Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0));
            int low = (int) Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0));
            String change = "";
            JSONObject hourly = o.optJSONObject("hourly");
            if (hourly != null) change = change(hourly, nowAt, wet(code));
            return new Now((int) Math.round(t), code, high, low, change);
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The rain's next change in the coming hours: wet now, the first dry hour ("dry by 23:00"); dry now, the first wet
     * one ("rain from 18:00"); "" when it doesn't change.
     */
    static String change(JSONObject hourly, String nowAt, boolean wetNow) throws JSONException {
        JSONArray time = hourly.getJSONArray("time");
        JSONArray rain = hourly.optJSONArray("precipitation");
        JSONArray codes = hourly.optJSONArray("weather_code");
        // The hour now: the last hour that starts at or before now ("2026-12-12T20:00" for 20:41).
        String hourNow = nowAt.length() >= 13 ? nowAt.substring(0, 13) : nowAt;
        int start = -1;
        for (int i = 0; i < time.length(); i++) {
            if (time.getString(i).startsWith(hourNow)) {
                start = i;
                break;
            }
        }
        if (start < 0) return "";
        for (int i = start + 1; i < time.length() && i <= start + HOURS_AHEAD; i++) {
            double mm = rain == null ? 0 : rain.optDouble(i, 0);
            int c = codes == null ? -1 : codes.optInt(i, -1);
            boolean wet = mm >= 0.1 || wet(c);
            String hh = time.getString(i);
            String at = hh.length() >= 16 ? hh.substring(11, 16) : hh;
            if (wetNow && !wet) return "dry by " + at;
            if (!wetNow && wet) return (snow(c) ? "snow from " : "rain from ") + at;
        }
        return "";
    }

    /** WMO's codes that fall: drizzle, rain, snow, showers, thunder. */
    public static boolean wet(int code) {
        return code >= 51 && code <= 99;
    }

    static boolean snow(int code) {
        return code >= 71 && code <= 77 || code == 85 || code == 86;
    }

    /** The weather's kind for its picture. */
    public static final int CLEAR = 0, PART = 1, CLOUD = 2, FOG = 3, RAIN = 4, SNOW = 5, STORM = 6;

    public static int kind(int code) {
        if (code <= 1) return code < 0 ? CLOUD : CLEAR;
        if (code == 2) return PART;
        if (code == 3) return CLOUD;
        if (code == 45 || code == 48) return FOG;
        if (snow(code)) return SNOW;
        if (code >= 95) return STORM;
        if (wet(code)) return RAIN;
        return CLOUD;
    }

    /** WMO's code in a few words ("Light rain"). */
    public static String words(int code) {
        switch (code) {
            case 0: return "Clear";
            case 1: return "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Cloudy";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing drizzle";
            case 61: return "Light rain";
            case 63: return "Rain";
            case 65: return "Heavy rain";
            case 66: case 67: return "Freezing rain";
            case 71: return "Light snow";
            case 73: return "Snow";
            case 75: return "Heavy snow";
            case 77: return "Snow grains";
            case 80: return "Light showers";
            case 81: return "Showers";
            case 82: return "Heavy showers";
            case 85: case 86: return "Snow showers";
            case 95: return "Thunderstorms";
            case 96: case 99: return "Thunderstorms and hail";
            default: return "";
        }
    }

    // ---- asking (off the main thread) -------------------------------------------------------------------------------

    /** The weather for a place now (off the main thread); null when it couldn't be had. */
    public static Now fetch(double lat, double lon) {
        try {
            return parse(get(forecastUrl(lat, lon)));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Places called this (off the main thread); throws when Open-Meteo couldn't be reached. */
    public static List<Place> places(String name) throws IOException {
        return parsePlaces(get(placesUrl(name)));
    }

    private static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(TIMEOUT_MS);
            h.setReadTimeout(TIMEOUT_MS);
            h.setRequestProperty("User-Agent", AGENT);
            h.setRequestProperty("Accept", "application/json");
            int code = h.getResponseCode();
            if (code != 200) throw new IOException("weather answered " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    // A forecast is a few kilobytes: anything far bigger isn't one.
                    if (total > 512 * 1024) throw new IOException("weather answer too long");
                    b.write(buf, 0, n);
                }
                return new String(b.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            h.disconnect();
        }
    }
}
