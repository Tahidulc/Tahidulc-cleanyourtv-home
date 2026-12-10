package com.gathin.broadcast;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The versions of one channel, for its programme pictures, the same in Homefield TV and the phone app, pure, for every
 * channel in a playlist (entertainment, films, kids, news, documentaries and every sports broadcaster alike; nothing
 * per broadcaster but Catalogues' few other names, "BT Sport 1" for "TNT Sports 1"): "Sky Sports
 * Main Event", "UK: Sky Sports Main Event FHD", "SKY SPORTS MAIN EVENT HD", its UHD, 4K, ᴿᴬᵂ, (Backup) and VIP copies and
 * its +1 are one channel (identity()), whatever their guide ids, so each looks its programme's picture up with the
 * others' (the guide's own pictures, titles and times: PicFinder.Programme.versions) and they all show the same one.
 * A +1 keeps its own times (Catalogues.plusHours: its programme an hour on) and borrows the picture of the same
 * programme. Different channels are never one ("Sky Sports Football" and "Sky Sports Premier League", "Sky Sports Main
 * Event" and "Sky Sports Mix"). Nothing here changes how a channel plays: only where its pictures are looked for.
 */
public final class PicVersions {
    private PicVersions() {}

    /** The most versions of a channel a programme's picture is looked up with (a playlist's dozen copies at most). */
    public static final int MOST = 12;
    /** Two guides' programmes in the same slot of the same channel are the same broadcast when both ends are this close. */
    public static final long SLOT_MS = 3 * 60_000L;
    private static final long HOUR = 3600_000L;

    // A leading country tag ("UK:", "|UK|", "[GB]", "UK |", "EN:", "IE:"), a tag in brackets ("(Backup)", "[VIP]",
    // "(1080p)"), and the copies' own words (frame rate, codec, resolution, a backup's number).
    private static final Pattern TAG = Pattern.compile("^\\s*[|\\[(]?\\s*(?:[A-Z]{2}|ENG|[Uu][Kk])\\s*[|\\])]?\\s*[:|\\-]+\\s*|"
            + "^\\s*[|\\[]\\s*[A-Za-z]{2,3}\\s*[|\\]]\\s*");
    private static final Pattern BRACKETS = Pattern.compile("[(\\[{][^)\\]}]*[)\\]}]");
    private static final Pattern COPY = Pattern.compile("(?i)(?<![a-z0-9])(?:\\d{3,4}\\s*[pi]|\\d{2,3}\\s*fps|h\\.?26[45]|hevc|avc|"
            + "backup\\s*\\d*|bkp\\s*\\d*|alt\\s*\\d+|multi(?:\\s*audio)?|ultra\\s*hd|full\\s*hd|direct|vip|raw|"
            // The picture's own words: HDR, HLG, SDR, Dolby Vision and Atmos, a bare resolution ("HD 1080"), and a frame
            // rate glued to its quality ("UHD⁵⁰" read as "UHD50"): "Sky Sports Main Event UHD HDR" is the Main Event.
            + "hdr(?:10\\+?)?|hlg|sdr|dolby\\s*vision|dolby\\s*atmos|atmos|720|1080|1440|2160|4320|[uf]?hd\\s*\\d{2,3}(?:\\s*fps)?)(?![a-z0-9])");

    /**
     * Pure: a channel's identity for its pictures: its name as the catalogues match it (Catalogues.channelKey: case,
     * symbols, country, quality, region and +1 left out) after its copies' own tags are left out too (superscript
     * letters read as letters, then a country tag, brackets, frame rate, codec, resolution, backup and VIP). "" for none.
     */
    public static String identity(String name) {
        if (name == null || name.isEmpty()) return Catalogues.channelKey(plain(name, null));
        String had = IDS.get(name);
        if (had != null) return had;
        String id = Catalogues.channelKey(plain(name, null));
        remember(IDS, name, id);
        return id;
    }

    /**
     * identity() and place() as worked out before, by the channel's name: each is a Unicode normalisation and a dozen
     * patterns, asked for every programme looked up (and every channel when the playlists' index is made), off the main
     * thread. The channels looked up lately (KEPT), let go of past that; the playlists' index works each out itself.
     */
    private static final Map<String, String> IDS = new java.util.concurrent.ConcurrentHashMap<>(), PLACES = new java.util.concurrent.ConcurrentHashMap<>();
    static final int KEPT = 4096;

    private static void remember(Map<String, String> m, String name, String v) {
        if (m.size() >= KEPT) m.clear();
        m.put(name, v);
    }

    /** A name with its copies' tags left out (and its country tag's letters, upper case, into country). */
    private static String plain(String name, StringBuilder country) {
        if (name == null || name.isEmpty()) return "";
        // "ᴿᴬᵂ", "ᴴᴰ", "⁴ᴷ" as "RAW", "HD", "4K".
        String s = Normalizer.normalize(name, Normalizer.Form.NFKC);
        for (int i = 0; i < 2; i++) {
            Matcher m = TAG.matcher(s);
            if (!m.find()) break;
            if (country != null) country.append(m.group().replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT));
            s = s.substring(m.end());
        }
        s = BRACKETS.matcher(s).replaceAll(" ");
        s = COPY.matcher(s).replaceAll(" ");
        return s;
    }

    /**
     * Pure: where a version of a channel is shown, besides the channel itself: its country tag and its region ("UK: BBC
     * One Scotland HD" "UK|scotland", "BBC One London" "|london", "Sky Sports Main Event FHD" "|"). Versions of other
     * places ("BBC One London" and "BBC One Scotland", "US: ESPN" and "UK: ESPN") share a picture only for a programme
     * with the same title at the same time, never for another one in the same slot. "UK" and "GB" are one place.
     */
    public static String place(String name) {
        if (name == null) return placeOf(null);
        String had = PLACES.get(name);
        if (had != null) return had;
        String v = placeOf(name);
        remember(PLACES, name, v);
        return v;
    }

    private static String placeOf(String name) {
        StringBuilder c = new StringBuilder();
        String s = plain(name, c);
        String country = c.toString().replace("GB", "UK").replace("ENG", "UK");
        if (country.equals("UK")) country = "";
        return country + "|" + Catalogues.regionOf(s);
    }

    /**
     * Pure: whether a channel (its name, any version: UK:, HD, FHD, UHD, 4K, a region's tag, +1) is one of Sky's family:
     * every Sky-branded channel (Sky Sports of every kind, Sky Cinema of every kind, Sky Atlantic, Sky Showcase, Sky Max,
     * Sky Comedy, Sky Witness, Sky Crime, Sky Documentaries, Sky Nature, Sky History, Sky Arts, Sky Kids, Sky News, Sky
     * Mix, Sky Replay...) and every TNT Sports channel (1 to 4, Ultimate, Box Office; BT Sport's old names too). Sky's
     * own schedule lists them, so their programmes take Sky's picture first and are matched by their slot
     * (Catalogues.inSlot) when the guide words the title otherwise.
     */
    public static boolean skyFamily(String name) {
        return skyFamilyKey(identity(name));
    }

    /** Pure: skyFamily() for a channel's identity (or Catalogues.channelKey). */
    public static boolean skyFamilyKey(String key) {
        if (key == null) return false;
        return key.startsWith("sky") && key.length() > 3 || key.startsWith("tntsport") || key.startsWith("btsport");
    }

    /** Pure: whether two channels are versions of one (the same identity, not empty). */
    public static boolean same(String a, String b) {
        String x = identity(a);
        return !x.isEmpty() && x.equals(identity(b));
    }

    /**
     * Pure: the ms a version's programme is after the same programme on another version of the channel (a +1's hour:
     * 3600000 from the channel to its +1, -3600000 back).
     */
    public static long offset(String from, String to) {
        return (Catalogues.plusHours(to) - Catalogues.plusHours(from)) * HOUR;
    }

    /**
     * Pure: the programme in a version's guide (starts, stops, titles) that is the one from start to stop called title on
     * another version (its times already moved by offset()): the same title on then (Catalogues.match), else the one in the
     * very same slot (both ends within SLOT_MS: the same channel shows the same thing then); -1 for none.
     */
    public static int sameProgramme(long[] starts, long[] stops, String[] titles, long start, long stop, String title) {
        return sameProgramme(starts, stops, titles, start, stop, title, true);
    }

    /**
     * Pure: as above between two versions (their names): the same slot under another title only for versions of the same
     * place (place()); a region's or a country's own programme in that slot is another programme.
     */
    public static int sameProgramme(String from, String to, long[] starts, long[] stops, String[] titles, long start, long stop,
                                    String title) {
        return sameProgramme(starts, stops, titles, start, stop, title, place(from).equals(place(to)));
    }

    private static int sameProgramme(long[] starts, long[] stops, String[] titles, long start, long stop, String title, boolean slot) {
        if (starts == null || stops == null || titles == null || stop <= start) return -1;
        int n = Math.min(starts.length, Math.min(stops.length, titles.length));
        if (n == 0) return -1;
        if (n == starts.length && n == stops.length && n == titles.length) {
            int i = Catalogues.match(new Catalogues.Listing(starts, stops, titles, titles), start, stop, title);
            if (i >= 0) return i;
        }
        for (int i = 0; slot && i < n; i++) {
            if (Math.abs(starts[i] - start) <= SLOT_MS && Math.abs(stops[i] - stop) <= SLOT_MS) return i;
        }
        return -1;
    }

    /**
     * A playlist's channels by identity: each one's other versions at once. Made off the main thread (pure), again when
     * the playlist's channels change.
     */
    public static final class Index<T> {
        private final Map<String, List<T>> byId = new HashMap<>();
        private final Map<String, String> ids = new HashMap<>();
        private final Function<T, String> keyOf;
        private final List<T> from;

        /** The channels, each by its key (its version's own) and its name. */
        public Index(List<T> channels, Function<T, String> keyOf, Function<T, String> nameOf) {
            this.keyOf = keyOf;
            this.from = channels;
            for (T c : channels) {
                if (c == null) continue;
                String k = keyOf.apply(c), id = Catalogues.channelKey(plain(nameOf.apply(c), null));
                if (k == null || id.isEmpty() || ids.containsKey(k)) continue;
                ids.put(k, id);
                List<T> l = byId.get(id);
                if (l == null) byId.put(id, l = new ArrayList<>(2));
                l.add(c);
            }
        }

        /** Whether it was made from this very list of channels (made again when the playlists give another). */
        public boolean madeFrom(List<T> channels) {
            return from == channels;
        }

        /** A channel's other versions (not itself; MOST at most), empty for a channel in one version. */
        public List<T> others(String key) {
            String id = key == null ? null : ids.get(key);
            List<T> all = id == null ? null : byId.get(id);
            if (all == null || all.size() < 2) return Collections.emptyList();
            List<T> out = new ArrayList<>(Math.min(MOST, all.size() - 1));
            for (T c : all) {
                if (key.equals(keyOf.apply(c))) continue;
                out.add(c);
                if (out.size() >= MOST) break;
            }
            return out;
        }
    }
}
