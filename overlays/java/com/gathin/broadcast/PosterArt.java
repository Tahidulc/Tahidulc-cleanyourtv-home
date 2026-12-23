package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The poster worker's artwork for the matchday posters (overlays/POSTER_CONTRACT.md), the same on Homefield TV and the
 * phone: its manifest (posters_manifest.json, at the address set on the phone as "Poster artwork", synced to the TV as
 * board.poster_art_url; empty: none, and every poster draws its own plate, PosterPlates), each fixture's plates for the
 * looks (people-free backgrounds), its athletes' cut-outs in their poses, and the kits it resolved.
 *
 * <p>Full-art plates: a look's plate marked "people" is the user's own poster picture with its lettering taken off, the
 * players in it; the poster then draws only its words over it (MatchdayPoster, the words in the picture's own places), and
 * such a look comes before any other for that game (PosterLooks.withPeople). They come from the manifest, for a fixture or
 * for two sides whatever the date ("pairs", by pairKey), and from the app's own pack: a manifest in its assets (PACK, the
 * user's private overlays/art-private folder built in, never in the repository), the one at the address over it (merge).
 * The apps never draw or make up a person: a picture with people in it is only ever one of these.
 *
 * <p>The sports app's poster service: its manifest (one with "schemaVersion") is read as it is, from the address or from
 * a second pack beside the user's own (SERVICE: its output folder copied into overlays/art-private/posters/service).
 * Its fixtures are keyed "{sport}:{event id}" and found by the id (id); every plate of its poster looks is a whole
 * picture with the players in it (people, its "w" and "h"), so only the words are drawn on it; its banner (it has
 * variants, no picture of its own) and its goal pop-ups show the players too, where the apps put photos on a background,
 * so they are passed over.
 *
 * <ul>
 * <li>Every field optional: a fixture, a theme, an athlete or a pose missing is simply not there; a theme the app does not
 * know is passed over; addresses relative to the manifest's own are made whole against it (resolve).</li>
 * <li>Fetched with Net (short timeouts, a size cap), never on the main thread: there plate gives what is kept in memory
 * and nothing more. The manifest asked again after MANIFEST_MS, kept on disk for the next start.</li>
 * <li>Each picture kept on disk in the app's cache ("poster_plates", by its address) and its plates decoded down to the
 * size drawn (a power of two no smaller), the last few kept in memory (KEEP_BYTES), handed out as copies: a poster may
 * recycle its own.</li>
 * <li>prefetch: the plates of the next Coming up games fetched to disk ahead of their pop-up.</li>
 * </ul>
 */
public final class PosterArt implements PlateSource {
    /** Its preference (each app's scoreboard file) and the sync's setting name (SYNC.md): the manifest's address. */
    public static final String KEY = "poster_art_url", SYNC = "board.poster_art_url";
    /** The two apps' scoreboard preference files (the TV's, the phone's): the address is read from whichever has it. */
    static final String[] PREFS = {"scoreboard", "score_overlay"};
    /** The manifest is asked for again after this long. */
    static final long MANIFEST_MS = 30 * 60_000L;
    /** A failed fetch of the manifest is tried again after this long. */
    static final long RETRY_MS = 5 * 60_000L;
    /** The decoded plates kept in memory, at most. */
    static final int KEEP_BYTES = 12 << 20;
    /** The most a manifest or a picture may be. */
    static final int MANIFEST_MAX = 2 << 20, PICTURE_MAX = 8 << 20;
    /** The longest a thread waits for another's first read of the manifest, and for another's read of the picture it wants. */
    static final long FIRST_MS = 20_000L, WAIT_MS = 25_000L;
    static final String DIR = "poster_plates";

    // ---- the manifest, read ------------------------------------------------------------------------------------------

    /** A fixture as the manifest has it. */
    public static final class Fixture {
        public String id = "", league = "", sport = "", season = "", venue = "", city = "";
        public String homeId = "", homeName = "", homeAbbr = "", awayId = "", awayName = "", awayAbbr = "";
        /** The kits it resolved: {primary, secondary} colours (0: not given), their ids and types ("home", "away", "third"). */
        public int homeKit, homeTrim, awayKit, awayTrim;
        public String homeKitId = "", awayKitId = "", homeKitType = "", awayKitType = "";
        /** When it starts (the manifest's "kickoff"), ms since 1970; 0 when the manifest does not say. */
        public long kickoff;
        public final List<Athlete> athletes = new ArrayList<>();
        /** Each look's plate (its addresses made whole). */
        public final Map<PosterTheme, Plate> plates = new HashMap<>();

        Fixture() {}

        /** A copy (its lists and plates its own), for a manifest made of two (merge). */
        Fixture(Fixture o) {
            id = o.id;
            league = o.league;
            sport = o.sport;
            season = o.season;
            venue = o.venue;
            city = o.city;
            homeId = o.homeId;
            homeName = o.homeName;
            homeAbbr = o.homeAbbr;
            awayId = o.awayId;
            awayName = o.awayName;
            awayAbbr = o.awayAbbr;
            homeKit = o.homeKit;
            homeTrim = o.homeTrim;
            awayKit = o.awayKit;
            awayTrim = o.awayTrim;
            homeKitId = o.homeKitId;
            awayKitId = o.awayKitId;
            homeKitType = o.homeKitType;
            awayKitType = o.awayKitType;
            kickoff = o.kickoff;
            athletes.addAll(o.athletes);
            plates.putAll(o.plates);
        }
    }

    /**
     * A look's plate as the manifest has it: its TV and phone pictures (made whole), and, for a full-art plate (people: the
     * user's own poster picture with its lettering taken off, the players in it), its size in pixels (0: as the picture
     * is) and the part of it that must stay in sight when a poster's shape crops it (keep: x0, y0, x1, y1 as fractions of
     * it; null: the look's own words). A plate without people is a background the app puts the players' photos on.
     */
    public static final class Plate {
        public String tvUrl = "", phoneUrl = "";
        public boolean people;
        /**
         * The poster service drew the picture (its manifest's plates): the room for the words was asked for, not checked by
         * eye, so the poster measures it and lays the ground the words need (MatchdayPoster.guard). False for the
         * household's own pictures, whose words are in the places the pictures had them: those are never touched.
         */
        public boolean drawn;
        public int w, h;
        public float[] keep;

        /** Pure: the picture for a poster w pixels across: the phone's smaller one up to PHONE_PX (where there is one), else the TV's. */
        public String url(int w) {
            return w <= PHONE_PX && !phoneUrl.isEmpty() ? phoneUrl : tvUrl;
        }
    }

    /**
     * Artwork for two sides whatever the date (the manifest's "pairs": its key "{sport}:{homeEspnId}-{awayEspnId}", the home
     * side on the left of the picture; never used the other way round, nor mirrored: the shirts carry lettering): their
     * names and each look's plate.
     */
    public static final class Pair {
        public String key = "", homeName = "", awayName = "";
        public final Map<PosterTheme, Plate> plates = new HashMap<>();

        Pair() {}

        Pair(Pair o) {
            key = o.key;
            homeName = o.homeName;
            awayName = o.awayName;
            plates.putAll(o.plates);
        }
    }

    /** An athlete of a fixture: his side, his names, his role ("LEAD"), his plain photo and his cut-outs by pose. */
    public static final class Athlete {
        public boolean home;
        public String id = "", name = "", shortName = "", role = "", jersey = "", photo = "";
        public final List<Pose> poses = new ArrayList<>();
    }

    /** One of an athlete's cut-outs: its pose (MatchdayPoster.POSES; "" for his plain photo), address, size, eyes. */
    public static final class Pose {
        public String pose = "", url = "";
        public int w, h;
        /** His eyes' middle and how far apart they are, in the cut-out's own pixels (w by h); null: looked for on the device. */
        public float[] eyes;
        public boolean flipped;
    }

    /** The manifest as read: its fixtures by id, its pairs by key (pairKey), the competitions' goal pop-up plates. */
    public static final class Manifest {
        public String promptVersion = "";
        public final Map<String, Fixture> fixtures = new HashMap<>();
        public final Map<String, Pair> pairs = new HashMap<>();
        public final Map<String, String[]> goalPopups = new HashMap<>();

        boolean empty() {
            return fixtures.isEmpty() && pairs.isEmpty() && goalPopups.isEmpty();
        }
    }

    /** A poster up to this many pixels across takes the phone's plate where there is one. */
    static final int PHONE_PX = 800;

    /**
     * The app's own pack of artwork (the user's private plates, built into the app from overlays/art-private, never in the
     * repository): a manifest in its assets, its addresses relative to it (made "asset:///posters/..." here, read from the
     * assets, never fetched).
     */
    static final String PACK = "posters/posters_manifest.json", PACK_BASE = "asset:///" + PACK;
    /**
     * The sports app's poster service's pictures built into the app (its output folder as it is, in the same private
     * folder): a second pack under the user's own, for the games it has drawn while its manifest has no address yet.
     */
    static final String SERVICE = "posters/service/posters_manifest.json", SERVICE_BASE = "asset:///" + SERVICE;

    /** Pure: an address in the manifest made whole against the manifest's own (an absolute one as it is); "" for none. */
    public static String resolve(String base, String url) {
        if (url == null || url.trim().isEmpty() || "null".equals(url.trim())) return "";
        String u = url.trim();
        try {
            URI abs = new URI(u);
            if (abs.isAbsolute()) return u;
            if (base == null || base.trim().isEmpty()) return "";
            String made = new URI(base.trim()).resolve(abs).toString();
            // the pack's ("asset:///posters/x.json" made "asset:/posters/y.webp"): written one way
            return made.startsWith("asset:") ? "asset:///" + made.substring(6).replaceFirst("^/+", "") : made;
        } catch (Exception e) {
            return "";
        }
    }

    /** Pure: the path in the app's assets an address stands for ("asset:///posters/a.webp" -> "posters/a.webp"); null for another. */
    static String assetPath(String url) {
        if (url == null || !url.startsWith("asset:")) return null;
        String p = url.substring(6).replaceFirst("^/+", "");
        return p.isEmpty() || p.contains("..") ? null : p;
    }

    /** Pure: a pair's key ("football:359-360": the sport in lower case, then the home side's ESPN id, then the away side's); "" without both. */
    public static String pairKey(String sport, String homeId, String awayId) {
        String s = sport == null ? "" : sport.trim().toLowerCase(Locale.ROOT);
        String h = homeId == null ? "" : homeId.trim(), a = awayId == null ? "" : awayId.trim();
        return s.isEmpty() || h.isEmpty() || a.isEmpty() ? "" : s + ":" + h + "-" + a;
    }

    /** Pure: a "#RRGGBB" colour as an opaque int; 0 for none or one it cannot read. */
    static int hex(String s) {
        if (s == null) return 0;
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(h, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Pure: a look's name as the manifest writes it ("SPLIT_PANEL_CHIAROSCURO"); null for one the app does not know. */
    static PosterTheme theme(String name) {
        if (name == null) return null;
        try {
            return PosterTheme.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Pure: a fixture's id as the apps ask with it (fixtureId): the part of its key in a manifest after the last colon
     * (the sports app's service's "football:740912" is "740912"); a key without one as it is.
     */
    static String id(String key) {
        if (key == null) return "";
        String k = key.trim();
        int colon = k.lastIndexOf(':');
        return colon < 0 ? k : k.substring(colon + 1).trim();
    }

    /** Pure: a kit's type when the manifest gives only its id: the id itself when it is "home", "away" or "third", else "". */
    static String kitType(String kitId) {
        String k = kitId == null ? "" : kitId.trim().toLowerCase(Locale.ROOT);
        return "home".equals(k) || "away".equals(k) || "third".equals(k) ? k : "";
    }

    /**
     * Pure: a fixture's start as the manifest writes it ("2026-12-26T15:00:00Z", or with an offset; a plain number: ms
     * since 1970), in ms since 1970; 0 for none or one it cannot read.
     */
    static long when(String s) {
        String v = s == null ? "" : s.trim();
        if (v.isEmpty()) return 0;
        try {
            return java.time.OffsetDateTime.parse(v).toInstant().toEpochMilli();
        } catch (java.time.DateTimeException e) {
            // a plain number, then
        }
        try {
            return Math.max(0, Long.parseLong(v));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Pure: the manifest read from its JSON (base: its own address, for relative ones); empty when it cannot be read. */
    public static Manifest parse(String json, String base) {
        Manifest m = new Manifest();
        if (json == null || json.trim().isEmpty()) return m;
        JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (Exception e) {
            return m;
        }
        m.promptVersion = root.optString("promptVersion", "");
        // the sports app's service's manifest: its posters' plates are whole pictures, the players in them
        boolean whole = root.has("schemaVersion");
        JSONObject fx = root.optJSONObject("fixtures");
        for (Iterator<String> it = fx == null ? Collections.<String>emptyIterator() : fx.keys(); it.hasNext(); ) {
            String key = it.next(), id = id(key);
            JSONObject o = fx.optJSONObject(key);
            if (o == null || id.isEmpty()) continue;
            Fixture f = new Fixture();
            f.id = id;
            f.league = o.optString("league", o.optString("competitionId", ""));
            f.sport = o.optString("sport", "");
            f.season = o.optString("season", "");
            f.kickoff = when(o.optString("kickoff", ""));
            JSONObject home = o.optJSONObject("home"), away = o.optJSONObject("away"), venue = o.optJSONObject("venue");
            if (home != null) {
                f.homeId = home.optString("id", "");
                f.homeName = home.optString("name", "");
                f.homeAbbr = home.optString("abbr", "");
            }
            if (away != null) {
                f.awayId = away.optString("id", "");
                f.awayName = away.optString("name", "");
                f.awayAbbr = away.optString("abbr", "");
            }
            if (venue != null) {
                f.venue = venue.optString("name", "");
                f.city = venue.optString("city", "");
            }
            JSONObject hk = o.optJSONObject("resolvedHomeKit"), ak = o.optJSONObject("resolvedAwayKit");
            if (hk != null) {
                f.homeKit = hex(hk.optString("primaryHex", ""));
                f.homeTrim = hex(hk.optString("secondaryHex", ""));
                f.homeKitId = hk.optString("kitId", "");
                f.homeKitType = hk.optString("type", kitType(f.homeKitId));
            }
            if (ak != null) {
                f.awayKit = hex(ak.optString("primaryHex", ""));
                f.awayTrim = hex(ak.optString("secondaryHex", ""));
                f.awayKitId = ak.optString("kitId", "");
                f.awayKitType = ak.optString("type", kitType(f.awayKitId));
            }
            JSONObject ath = o.optJSONObject("athletes");
            for (int side = 0; ath != null && side < 2; side++) {
                JSONArray list = ath.optJSONArray(side == 0 ? "home" : "away");
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject a = list.optJSONObject(i);
                    if (a == null) continue;
                    Athlete at = athlete(a, side == 0, base);
                    if (at != null) f.athletes.add(at);
                }
            }
            plates(o.optJSONObject("themes"), base, f.plates, whole);
            m.fixtures.put(id, f);
        }
        // artwork for two sides whatever the date, by "{sport}:{homeId}-{awayId}"
        JSONObject pairs = root.optJSONObject("pairs");
        for (Iterator<String> it = pairs == null ? Collections.<String>emptyIterator() : pairs.keys(); it.hasNext(); ) {
            String raw = it.next();
            JSONObject o = pairs.optJSONObject(raw);
            String[] parts = raw.split(":", 2);
            String[] ids = parts.length < 2 ? new String[0] : parts[1].split("-", 2);
            String key = ids.length < 2 ? "" : pairKey(parts[0], ids[0], ids[1]);
            if (o == null || key.isEmpty()) continue;
            Pair p = new Pair();
            p.key = key;
            p.homeName = o.optString("homeName", "");
            p.awayName = o.optString("awayName", "");
            plates(o.optJSONObject("themes"), base, p.plates, whole);
            if (!p.plates.isEmpty()) m.pairs.put(key, p);
        }
        // the service's goal pop-ups have the players drawn in: the apps' pop-up puts photos on a background, so not those
        JSONObject goals = whole ? null : root.optJSONObject("competitionGoalPopups");
        for (Iterator<String> it = goals == null ? Collections.<String>emptyIterator() : goals.keys(); it.hasNext(); ) {
            String comp = it.next();
            JSONObject g = goals.optJSONObject(comp);
            if (g == null) continue;
            String tv = resolve(base, g.optString("tvUrl", "")), phone = resolve(base, g.optString("phoneUrl", ""));
            if (!tv.isEmpty()) m.goalPopups.put(comp, new String[]{tv, phone});
        }
        return m;
    }

    /**
     * Pure: a fixture's or a pair's looks' plates ("themes") read into out: each look the app knows with its TV picture (an
     * entry without one: no plate, the app draws its own), whether it shows the players ("people"), its size ("w", "h") and
     * the part to keep in sight ("keep": four fractions, x0 below x1, y0 below y1; anything else: none). whole (the sports
     * app's service's manifest): a poster look's plate shows the players unless its entry says otherwise, and a plate that
     * is not a poster look's is passed over.
     */
    static void plates(JSONObject themes, String base, Map<PosterTheme, Plate> out, boolean whole) {
        for (Iterator<String> ti = themes == null ? Collections.<String>emptyIterator() : themes.keys(); ti.hasNext(); ) {
            String tn = ti.next();
            PosterTheme t = theme(tn);
            JSONObject te = themes.optJSONObject(tn);
            if (t == null || te == null) continue;
            Plate p = new Plate();
            p.tvUrl = resolve(base, te.optString("tvUrl", ""));
            p.phoneUrl = resolve(base, te.optString("phoneUrl", ""));
            if (p.tvUrl.isEmpty() || whole && !t.poster()) continue;
            p.people = te.has("people") ? te.optBoolean("people", false) : whole;
            p.drawn = whole;
            p.w = Math.max(0, te.optInt("w", 0));
            p.h = Math.max(0, te.optInt("h", 0));
            p.keep = keep(te.optJSONArray("keep"));
            out.put(t, p);
        }
    }

    /** Pure: a plate's part to keep in sight ({x0, y0, x1, y1}, fractions); null when it is not four such numbers. */
    static float[] keep(JSONArray a) {
        if (a == null || a.length() != 4) return null;
        float[] k = new float[4];
        for (int i = 0; i < 4; i++) {
            double v = a.optDouble(i, Double.NaN);
            if (Double.isNaN(v) || v < 0 || v > 1) return null;
            k[i] = (float) v;
        }
        return k[0] < k[2] && k[1] < k[3] ? k : null;
    }

    /**
     * Pure: two manifests as one (the address's over the app's own pack): a fixture or a pair in both is the first's, with
     * the second's plates for the looks the first has none for; a goal pop-up the first's. Either may be null.
     */
    static Manifest merge(Manifest over, Manifest under) {
        if (under == null || under.empty()) return over;
        if (over == null) return under;
        Manifest m = new Manifest();
        m.promptVersion = over.promptVersion.isEmpty() ? under.promptVersion : over.promptVersion;
        m.fixtures.putAll(under.fixtures);
        for (Map.Entry<String, Fixture> e : over.fixtures.entrySet()) {
            Fixture u = under.fixtures.get(e.getKey());
            if (u == null) {
                m.fixtures.put(e.getKey(), e.getValue());
                continue;
            }
            Fixture f = new Fixture(e.getValue());
            for (Map.Entry<PosterTheme, Plate> p : u.plates.entrySet()) if (!f.plates.containsKey(p.getKey())) f.plates.put(p.getKey(), p.getValue());
            m.fixtures.put(e.getKey(), f);
        }
        m.pairs.putAll(under.pairs);
        for (Map.Entry<String, Pair> e : over.pairs.entrySet()) {
            Pair u = under.pairs.get(e.getKey());
            if (u == null) {
                m.pairs.put(e.getKey(), e.getValue());
                continue;
            }
            Pair p = new Pair(e.getValue());
            for (Map.Entry<PosterTheme, Plate> q : u.plates.entrySet()) if (!p.plates.containsKey(q.getKey())) p.plates.put(q.getKey(), q.getValue());
            m.pairs.put(e.getKey(), p);
        }
        m.goalPopups.putAll(under.goalPopups);
        m.goalPopups.putAll(over.goalPopups);
        return m;
    }

    /**
     * Pure: the plate a manifest has for a look of a game: the fixture's own entry, else its pair's (by pairKey: the home
     * side on the left; the reverse fixture is another key, so never its picture); null for none, and for one of the
     * poster service's that is not used (taken).
     */
    public static Plate entry(Manifest m, PosterTheme t, String fixtureId, String pairKey) {
        if (m == null || t == null) return null;
        Fixture f = fixtureId == null || fixtureId.isEmpty() ? null : m.fixtures.get(fixtureId);
        Plate p = f == null ? null : f.plates.get(t);
        if (taken(t, p)) return p;
        Pair pair = pairKey == null || pairKey.isEmpty() ? null : m.pairs.get(pairKey);
        p = pair == null ? null : pair.plates.get(t);
        return taken(t, p) ? p : null;
    }

    /**
     * Pure: whether a plate is used for its look: any of the household's own pictures, and of the poster service's (drawn:
     * each costs money to make) only the looks PosterLooks.fromService lets through (for now the Studio sofa alone). One
     * left out is as if it were not there: never fetched (prefetch), and its game goes on to the look's own drawing from
     * photos.
     */
    static boolean taken(PosterTheme t, Plate p) {
        return p != null && (!p.drawn || PosterLooks.fromService(t));
    }

    /** Pure: the looks (in the family's order, PosterLooks.ORDER) whose plate for a game shows the players (people). */
    public static List<PosterTheme> peopleLooks(Manifest m, String fixtureId, String pairKey) {
        List<PosterTheme> out = new ArrayList<>();
        for (PosterTheme t : PosterLooks.ORDER) {
            Plate p = entry(m, t, fixtureId, pairKey);
            if (p != null && p.people) out.add(t);
        }
        return out;
    }

    /** Pure: an athlete from the manifest, his poses' addresses made whole; null without a name or a picture of him. */
    static Athlete athlete(JSONObject a, boolean home, String base) {
        Athlete at = new Athlete();
        at.home = home;
        at.id = a.optString("id", "");
        at.name = a.optString("fullName", a.optString("name", ""));
        at.shortName = a.optString("shortName", "");
        at.role = a.optString("role", "");
        at.jersey = a.optString("jersey", "");
        at.photo = resolve(base, a.optString("photo", ""));
        JSONObject poses = a.optJSONObject("poses");
        for (String name : MatchdayPoster.POSES) {
            JSONObject p = poses == null ? null : poses.optJSONObject(name);
            if (p == null) continue;
            Pose pose = new Pose();
            pose.pose = name;
            pose.url = resolve(base, p.optString("url", ""));
            if (pose.url.isEmpty()) continue;
            pose.w = p.optInt("w", 0);
            pose.h = p.optInt("h", 0);
            pose.flipped = p.optBoolean("flipped", false);
            JSONArray e = p.optJSONArray("eyes");
            if (e != null && e.length() >= 3 && e.optDouble(2, 0) > 0) {
                pose.eyes = new float[]{(float) e.optDouble(0, 0), (float) e.optDouble(1, 0), (float) e.optDouble(2, 0)};
            }
            at.poses.add(pose);
        }
        if (!at.photo.isEmpty()) {
            // his plain photo last: the app looks for his eyes in it
            Pose plain = new Pose();
            plain.url = at.photo;
            at.poses.add(plain);
        }
        if (at.name.isEmpty() || at.poses.isEmpty() || PosterPlayers.staff(at.role)) return null;
        return at;
    }

    // ---- the repository ---------------------------------------------------------------------------------------------

    private static PosterArt shared;

    /**
     * The app's one (its address read from the scoreboard settings each time it is asked: set on the phone, synced). Made
     * anew only for another application (the tests' each have their own; the app's is one for its life). Cheap: nothing
     * is read until a poster asks.
     */
    public static synchronized PosterArt shared(Context c) {
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (shared == null || shared.c != app) shared = new PosterArt(app, null);
        return shared;
    }

    /**
     * As the app starts: the live pop-ups' plates (LivePopUpPlates: the diagonal banner, the trophy goal alert) from the
     * poster worker's artwork too, where its manifest has them; their own drawn plates otherwise, as before.
     */
    public static void install(Context c) {
        LivePopUpPlates.plates(shared(c));
    }

    /** Pure: the address as saved: trimmed, only http(s), "" for none. */
    public static String clean(String url) {
        String u = url == null ? "" : url.trim();
        String low = u.toLowerCase(Locale.ROOT);
        return low.startsWith("https://") || low.startsWith("http://") ? u : "";
    }

    /** The manifest's address set on this device ("" for none): the first scoreboard file that has one. */
    public static String url(Context c) {
        for (String file : PREFS) {
            SharedPreferences p = c.getSharedPreferences(file, Context.MODE_PRIVATE);
            String u = clean(p.getString(KEY, ""));
            if (!u.isEmpty()) return u;
        }
        return "";
    }

    /** How the repository reaches the world (the tests' own). */
    public interface Fetch {
        /** The bytes at url, or null when they do not come. */
        byte[] get(String url, int max);
    }

    private final Context c;
    private final Fetch fetch;
    /** The tests' repository (its own fetch) reads on any thread; the app's never on the main one. */
    private final boolean anyThread;
    /** The address it was made for, set (the tests'); null: the settings'. */
    private String fixedUrl;
    private Manifest manifest;
    private String manifestUrl = "";
    private long manifestAt = -1, failedAt = -1;
    private final LinkedHashMap<String, Bitmap> kept = new LinkedHashMap<>(8, 0.75f, true);
    private int keptBytes;
    /** The manifest's address is being asked now, by one thread (ask). */
    private boolean asking;
    /** The pictures being read now, by their addresses: one thread each (picture). */
    private final Set<String> reading = new HashSet<>();
    /** The pictures that did not come, and when (the clock's): left alone until RETRY_MS has passed. */
    private final Map<String, Long> missed = new HashMap<>();

    /** The time a missed picture is remembered by (the tests' own). */
    interface Clock {
        long now();
    }

    private Clock clock = android.os.SystemClock::elapsedRealtime;

    /** The tests: the time missed pictures are remembered by. */
    PosterArt clock(Clock c) {
        clock = c != null ? c : android.os.SystemClock::elapsedRealtime;
        return this;
    }

    /** A repository reading through fetch (null: the network, with Net). */
    public PosterArt(Context c, Fetch fetch) {
        this.c = c;
        this.anyThread = fetch != null;
        this.fetch = fetch != null ? fetch : (url, max) -> {
            try {
                return Net.get(url, Net.UA, 6_000, 12_000, max);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        };
    }

    /** The tests: the manifest's address set here, not read from the settings. */
    public PosterArt at(String url) {
        fixedUrl = clean(url);
        return this;
    }

    private boolean mainThread() {
        if (anyThread) return false;
        Looper main = Looper.getMainLooper();
        return main != null && main.getThread() == Thread.currentThread();
    }

    private String address() {
        return fixedUrl != null ? fixedUrl : url(c);
    }

    /** How the repository reads the app's own assets (the tests' own): a file's stream, null when there is none. */
    public interface Assets {
        java.io.InputStream open(String path) throws IOException;
    }

    private Assets assets;
    private Manifest pack, merged, mergedOver;
    private boolean packRead;

    /** The tests: the assets read through these (null: none at all). */
    public synchronized PosterArt assets(Assets a) {
        assets = a != null ? a : path -> null;
        pack = null;
        packRead = false;
        merged = mergedOver = null;
        return this;
    }

    private Assets assets() {
        if (assets == null) assets = path -> c.getAssets().open(path);
        return assets;
    }

    /**
     * The app's own pack (PACK in its assets: the user's private plates built in) over the sports app's service's pictures
     * built in beside it (SERVICE), read once off the main thread; either alone when there is only one; null when the
     * app has neither (the repository's own build never has: overlays/art-private is the user's alone).
     */
    synchronized Manifest pack() {
        if (packRead || mainThread()) return pack;
        packRead = true;
        byte[] b = asset(PACK, MANIFEST_MAX), sb = asset(SERVICE, MANIFEST_MAX);
        Manifest own = b == null ? null : parse(new String(b, StandardCharsets.UTF_8), PACK_BASE);
        Manifest service = sb == null ? null : parse(new String(sb, StandardCharsets.UTF_8), SERVICE_BASE);
        if (own != null && own.empty()) own = null;
        if (service != null && service.empty()) service = null;
        pack = merge(own, service);
        return pack;
    }

    /** A file in the app's assets read whole (at most max bytes); null when it is not there or is bigger. */
    private byte[] asset(String path, int max) {
        try (java.io.InputStream in = assets().open(path)) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16 << 10];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > max) return null;
            }
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The manifest as it stands: the one at the address set over the app's own pack (pack; merge), either alone when there
     * is only one; null for neither (or none read yet). Off the main thread; on it, only what is kept. The address is
     * asked with the lock let go, by one thread at a time: the others take what is kept meanwhile (ask), so a slow or
     * silent server holds no other poster up.
     */
    public Manifest manifest(long now) {
        String ask;
        synchronized (this) {
            ask = ask(now);
        }
        if (ask != null) {
            byte[] body = null;
            Manifest m = null;
            try {
                body = fetch.get(ask, MANIFEST_MAX);
                if (body != null) m = parse(new String(body, StandardCharsets.UTF_8), ask);
            } finally {
                synchronized (this) {
                    asking = false;
                    if (ask.equals(manifestUrl)) {
                        if (m != null) {
                            manifest = m;
                            manifestAt = now;
                            failedAt = -1;
                        } else {
                            failedAt = now;
                            if (manifest == null) fromDisk(ask);
                        }
                    }
                    notifyAll();
                }
            }
            if (m != null) write(file(ask), body);
        }
        synchronized (this) {
            Manifest remote = manifestUrl.isEmpty() ? null : manifest, own = pack();
            if (own == null) return remote;
            if (remote == null) return own;
            if (merged == null || mergedOver != remote) {
                merged = merge(remote, own);
                mergedOver = remote;
            }
            return merged;
        }
    }

    /**
     * With the lock held: what is kept of the address's manifest made ready (another address: forgotten; none in memory
     * yet: the disk's, off the main thread), and the address to ask now when asking is due and this thread is the one to
     * do it (asking set: the caller asks with the lock let go, then clears it); null otherwise. It is asked again after
     * MANIFEST_MS, and after a failure once RETRY_MS has passed. While another thread asks, what is kept is taken as it
     * is; with nothing kept at all (the very first read) this one waits for that answer, FIRST_MS at most.
     */
    private String ask(long now) {
        String url = address();
        if (url.isEmpty()) {
            manifest = null;
            manifestUrl = "";
            return null;
        }
        if (!url.equals(manifestUrl)) {
            manifest = null;
            manifestAt = -1;
            failedAt = -1;
            manifestUrl = url;
        }
        // one read from the disk (manifestAt below 0) is never fresh: asked again, as soon as a failure allows
        boolean fresh = manifest != null && manifestAt >= 0 && now - manifestAt < MANIFEST_MS;
        if (fresh || mainThread()) return null;
        if (manifest == null) fromDisk(url);
        if (failedAt >= 0 && now - failedAt < RETRY_MS) return null;
        if (!asking) {
            asking = true;
            return url;
        }
        long until = System.nanoTime() + FIRST_MS * 1_000_000L;
        while (asking && manifest == null && url.equals(manifestUrl)) {
            long left = (until - System.nanoTime()) / 1_000_000L;
            if (left <= 0) break;
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return null;
    }

    private Manifest fromDisk(String url) {
        byte[] b = read(file(url));
        if (b == null) return null;
        manifest = parse(new String(b, StandardCharsets.UTF_8), url);
        manifestAt = -1;
        return manifest;
    }

    /** The fixture's entry in the manifest, or null. */
    public Fixture fixture(String fixtureId, long now) {
        Manifest m = manifest(now);
        return m == null || fixtureId == null ? null : m.fixtures.get(fixtureId);
    }

    /**
     * PlateSource: the worker's plate for a look and a fixture (a goal pop-up's by its competition), decoded to w by h or a
     * little more; null when it has none (the poster draws its own: PosterPlates). Only a background: a plate showing the
     * players (people) is never handed out here, its callers put photos on what they get (a poster takes those with
     * entry). Off the main thread (there: only a plate kept in memory).
     */
    @Override
    public Bitmap plate(PosterTheme theme, String fixtureId, String competitionId, int w, int h) {
        if (theme == null || w <= 0 || h <= 0) return null;
        Manifest m = manifest(System.currentTimeMillis());
        if (m == null) return null;
        if (theme == PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP && competitionId != null) {
            String[] urls = m.goalPopups.get(competitionId);
            // the phone's smaller plate for a small picture, the TV's otherwise (or whichever there is)
            if (urls != null) return picture(w <= PHONE_PX && urls.length > 1 && !urls[1].isEmpty() ? urls[1] : urls[0], w, h);
        }
        Plate p = entry(m, theme, fixtureId, "");
        return p == null || p.people ? null : picture(p.url(w), w, h);
    }

    /** The plate the manifests have for a look of a game (entry: the fixture's own, else its pair's), or null. */
    public Plate entry(PosterTheme t, String fixtureId, String sport, String homeId, String awayId) {
        return entry(manifest(System.currentTimeMillis()), t, fixtureId, pairKey(sport, homeId, awayId));
    }

    /** The looks whose plate for a game shows the players (peopleLooks), in the family's order; empty for none. */
    public List<PosterTheme> peopleLooks(String fixtureId, String sport, String homeId, String awayId) {
        return peopleLooks(manifest(System.currentTimeMillis()), fixtureId, pairKey(sport, homeId, awayId));
    }

    /** A plate's picture for a poster w by h, decoded to cover it (a copy); null when it does not load. Off the main thread. */
    public Bitmap picture(Plate p, int w, int h) {
        return p == null || w <= 0 || h <= 0 ? null : picture(p.url(w), w, h);
    }

    /**
     * A picture at url (the network's, or the app's own pack's: "asset:") decoded to about w by h (a copy of the one kept
     * in memory); null for none. It is fetched and decoded with the lock let go, so one slow picture holds no other up:
     * one thread reads an address at a time, the others wanting that same one wait for it (WAIT_MS at most) and take what
     * it kept, or read the file it left. One that did not come is not asked for again until RETRY_MS has passed.
     */
    Bitmap picture(String url, int w, int h) {
        if (url == null || url.isEmpty()) return null;
        String key = url + "|" + w + "x" + h;
        synchronized (this) {
            Bitmap had = kept.get(key);
            if (had != null && !had.isRecycled()) return copy(had);
            if (mainThread()) return null;
            long until = System.nanoTime() + WAIT_MS * 1_000_000L;
            while (reading.contains(url)) {
                long left = (until - System.nanoTime()) / 1_000_000L;
                if (left <= 0) return null;
                try {
                    wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
                had = kept.get(key);
                if (had != null && !had.isRecycled()) return copy(had);
            }
            Long missedAt = missed.get(url);
            if (missedAt != null && clock.now() - missedAt < RETRY_MS) return null;
            reading.add(url);
        }
        Bitmap b = null;
        boolean came = true;
        try {
            String asset = assetPath(url);
            if (asset != null) {
                b = decodeAsset(asset, w, h);
            } else {
                File f = file(url);
                if (!f.isFile()) {
                    byte[] body = fetch.get(url, PICTURE_MAX);
                    came = body != null && write(f, body);
                }
                if (came) b = decode(f, w, h);
            }
        } finally {
            synchronized (this) {
                reading.remove(url);
                if (came) missed.remove(url);
                else missed.put(url, clock.now());
                if (b != null) {
                    Bitmap was = kept.put(key, b);
                    keptBytes += b.getByteCount() - (was == null ? 0 : was.getByteCount());
                    for (Iterator<Map.Entry<String, Bitmap>> it = kept.entrySet().iterator(); keptBytes > KEEP_BYTES && it.hasNext(); ) {
                        Map.Entry<String, Bitmap> e = it.next();
                        if (e.getKey().equals(key)) continue;
                        keptBytes -= e.getValue().getByteCount();
                        // never recycled: a copy is what was handed out
                        it.remove();
                    }
                }
                notifyAll();
            }
        }
        return b == null ? null : copy(b);
    }

    private static Bitmap copy(Bitmap b) {
        return b.copy(b.getConfig() != null ? b.getConfig() : Bitmap.Config.ARGB_8888, false);
    }

    /** Pure: the power of two a picture w by h is decoded down by so it still covers tw by th (1: as it is). */
    static int sample(int w, int h, int tw, int th) {
        int s = 1;
        while (w / (s * 2) >= tw && h / (s * 2) >= th) s *= 2;
        return s;
    }

    /** A kept file decoded down to about w by h; null when it cannot be read. */
    static Bitmap decode(File f, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample(o.outWidth, o.outHeight, w, h);
        try {
            return BitmapFactory.decodeFile(f.getPath(), d);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** A picture in the app's own pack (its assets) decoded down to about w by h, as decode; null when it cannot be read. */
    Bitmap decodeAsset(String path, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (java.io.InputStream in = assets().open(path)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample(o.outWidth, o.outHeight, w, h);
        try (java.io.InputStream in = assets().open(path)) {
            return in == null ? null : BitmapFactory.decodeStream(in, null, d);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * One of an athlete's cut-outs as a poster's photo (off the main thread), decoded to about px across: his eyes as the
     * manifest gives them (scaled to the picture as decoded), else as the device finds them (FixturePosters.eyesOf); null
     * when it does not load or will not do (PosterPlayers.pic's gate).
     */
    public MatchdayPoster.Pic pic(Athlete a, Pose pose, int px) {
        if (a == null || pose == null || pose.url.isEmpty() || mainThread()) return null;
        String asset = assetPath(pose.url);
        Bitmap b;
        if (asset != null) {
            b = decodeAsset(asset, px, px);
        } else {
            File f = file(pose.url);
            if (!f.isFile()) {
                byte[] body = fetch.get(pose.url, PICTURE_MAX);
                if (body == null || !write(f, body)) return null;
            }
            b = decode(f, px, px);
        }
        if (b == null) return null;
        float[] eyes;
        if (pose.eyes != null && pose.w > 0) {
            float k = b.getWidth() / (float) pose.w;
            eyes = new float[]{pose.eyes[0] * k, pose.eyes[1] * k, pose.eyes[2] * k, 1f, 1f};
        } else {
            eyes = FixturePosters.eyesOf(b);
        }
        MatchdayPoster.Pic p = PosterPlayers.pic(a.name, a.id, pose.url, b, eyes);
        if (p == null) {
            b.recycle();
            return null;
        }
        p.pose = pose.pose;
        return p;
    }

    /**
     * The next Coming up games' plates fetched to disk ahead of their pop-up (off the main thread): every look's plate the
     * manifest has for each of the first n (the fixture's own and its pair's; the app's own pack's are there already).
     * It stops at the first that does not come.
     */
    public void prefetch(List<ComingUp.Panel> panels, int n, boolean tv) {
        if (panels == null || mainThread()) return;
        Manifest m = manifest(System.currentTimeMillis());
        if (m == null) return;
        for (int i = 0; i < panels.size() && i < n; i++) {
            ComingUp.Panel panel = panels.get(i);
            String sport = panel.sport == null || panel.sport.isEmpty() ? ComingUp.FOOTBALL : panel.sport;
            String pair = pairKey(sport, panel.homeTeam, panel.awayTeam);
            for (PosterTheme t : PosterLooks.ORDER) {
                Plate p = entry(m, t, fixtureId(panel), pair);
                String url = p == null ? "" : p.url(tv ? PHONE_PX + 1 : PHONE_PX);
                if (url.isEmpty() || assetPath(url) != null) continue;
                File file = file(url);
                if (file.isFile()) continue;
                synchronized (this) {
                    Long missedAt = missed.get(url);
                    if (missedAt != null && clock.now() - missedAt < RETRY_MS) continue;
                }
                byte[] body = fetch.get(url, PICTURE_MAX);
                if (body != null && write(file, body)) continue;
                // it did not come: left alone for a while, and the rest wait for the next time (a server that is not
                // answering would hold the pop-up's own pictures up one timeout a plate)
                synchronized (this) {
                    missed.put(url, clock.now());
                }
                return;
            }
        }
    }

    /**
     * Pure: a Coming up panel's fixture id as the manifest keys it (ESPN's event id: the last part of the panel's key,
     * "football:740912" on the TV, "game:740912" or "game:nba:401" on the phone).
     */
    public static String fixtureId(ComingUp.Panel p) {
        if (p == null || p.key == null) return "";
        int colon = p.key.lastIndexOf(':');
        return colon < 0 ? p.key : p.key.substring(colon + 1);
    }

    // ---- the disk ------------------------------------------------------------------------------------------------------

    /** Pure: the file a picture or the manifest at url is kept in (its address's SHA-1). */
    File file(String url) {
        return new File(new File(c.getCacheDir(), DIR), sha1(url));
    }

    static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static boolean write(File f, byte[] body) {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return false;
        // a name of this write's own: two threads fetching one picture each leave a whole file, the later in its place
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + "-" + System.nanoTime() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(body);
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(f)) return true;
        tmp.delete();
        return f.isFile();
    }

    private static byte[] read(File f) {
        if (!f.isFile() || f.length() > MANIFEST_MAX) return null;
        byte[] out = new byte[(int) f.length()];
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            int at = 0;
            for (int n; at < out.length && (n = in.read(out, at, out.length - at)) > 0; ) at += n;
            return at == out.length ? out : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** The tests: what is kept in memory let go. */
    synchronized void forget() {
        kept.clear();
        keptBytes = 0;
        missed.clear();
        manifest = null;
        manifestAt = -1;
        failedAt = -1;
        pack = merged = mergedOver = null;
        packRead = false;
    }
}
