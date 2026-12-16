package com.gathin.homefieldtv.breaks;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure: the break programme's highlights (BreakProgramme), found only in official channels' public YouTube feeds
 * (https://www.youtube.com/feeds/videos.xml?channel_id=..., each channel's latest 15 videos, read with a plain "Mozilla/5.0"
 * user agent by BreakPrep): never a youtube.com page, never a private endpoint, never the video itself. The clips are
 * played only in YouTube's own embedded player (ClipPlayer).
 *
 * <p>The channels: each competition's own (CHANNELS, by IntroKeys' key) and each club's own (CLUBS, by ESPN's team id),
 * every id checked by reading its feed and its title before it was written here, and each club's ESPN id against ESPN's
 * own team lists (16 December 2026; Udinese's listed id answered 404 and is left out, as are Nottingham Forest, Girona,
 * Parma, Heidenheim, Hull City and Málaga, whose official channel couldn't be verified, and Leicester City, whose verified
 * channel is its Thai one, its titles in Thai). A club not listed has only its competition's channel.
 *
 * <p>A video is a highlight when its title says so (HIGHLIGHT_WORDS) and is none of: a Short (its link /shorts/, or
 * #shorts), extended or full-match footage, a press conference, a live stream or watch-along, a reaction or a bench cam,
 * a women's, youth or academy game (NOT_WORDS). The best first: a meeting of the fixture's two clubs (however old, as
 * far as a feed's latest 15 go), then one of their own recent games (the title naming the club and one of its recent
 * opponents, so a club channel's women's or academy games with other names stay out), then the competition channel's
 * other highlights (this matchweek's games and round-ups), newest first in each; never one played already today.
 */
public final class ClipFeeds {
    private ClipFeeds() {}

    /** A feed's address for a channel id. */
    public static String feedUrl(String channelId) {
        return "https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId;
    }

    /** The competitions' own channels, by IntroKeys' key (the UEFA channel for the three European competitions). */
    public static final Map<String, String> CHANNELS = new HashMap<>();
    /** The clubs' own channels, by ESPN's team id. */
    public static final Map<String, String> CLUBS = new HashMap<>();

    static {
        CHANNELS.put("pl", "UCG5qGWdu8nIRZqJ_GgDwQ-w");          // Premier League
        CHANNELS.put("ucl", "UCyGa1YEx9ST66rYrJTGIKOw");         // UEFA
        CHANNELS.put("uel", "UCyGa1YEx9ST66rYrJTGIKOw");
        CHANNELS.put("uecl", "UCyGa1YEx9ST66rYrJTGIKOw");
        CHANNELS.put("laliga", "UCTv-XvfzLX3i4IGWAm4sbmA");      // LALIGA EA SPORTS
        CHANNELS.put("seriea", "UCBJeMCIeLQos7wacox4hmLQ");      // Serie A
        CHANNELS.put("bundesliga", "UC6UL29enLNe4mqwTfAyeNuw");  // Bundesliga
        CHANNELS.put("facup", "UCChcWqwYXCEs657MQ00qVWA");       // The Emirates FA Cup
        String[][] clubs = {
                // England
                {"349", "UCeOCuVSSweaEj6oVtJZEKQw"}, {"359", "UCpryVRk_VDudG8SHXgWcG0w"}, {"362", "UCICNP0mvtr0prFwGUQIABfQ"},
                {"337", "UCAalMUm3LIf504ItA3rqfug"}, {"331", "UCf-cpC9WAdOsas19JHipukA"}, {"363", "UCU2PacFf99vhb3hNiYDmxww"},
                {"388", "UCch_NWdo3JWKngAyO9XlycA"}, {"384", "UCWB9N0012fG6bGyj486Qxmg"}, {"368", "UCtK4QAczAN2mt2ow_jlGinQ"},
                {"370", "UC2VLfz92cTT8jHIFOecC-LA"}, {"373", "UCjNwxJec96lMWgCXjEDhXgQ"}, {"357", "UCyQcJHDN4uYfPa1DHzKVSnw"},
                {"364", "UC9LQwHZoucFT94I2h6JOcjw"}, {"382", "UCkzCjdRMrW2vXLx8mvPVLdQ"}, {"360", "UC6yW44UGJJBvYTlfC7CRg2Q"},
                {"361", "UCywGl_BPp9QhD0uAcP2HsJw"}, {"366", "UCrw-7k6yJc0EMJdf-0BAkoQ"}, {"367", "UCEg25rdRZXg32iwai6N6l0w"},
                {"371", "UCCNOsmurvpEit9paBOzWtUg"}, {"380", "UCQ7Lqg5Czh5djGK6iOG53KQ"}, {"379", "UChvUXuSDeEFSQZS8GcPMtkg"},
                {"376", "UCxvXjfiIHQ2O6saVx_ZFqnw"},
                // Spain
                {"96", "UC5yHOZPDde9RWodH5bn4QgA"}, {"93", "UCUiLE_NqFKarAXFhhmXiIFA"}, {"1068", "UCuzKFwdh7z2GHcIOX_tXgxA"},
                {"83", "UC14UlmYlSNiQCBe9Eookf_A"}, {"85", "UCCJLVZYqRb_85b2Flpg04cg"}, {"90", "UCY2s1XaPzO60Hu6M_YZCTgA"},
                {"3751", "UCeY_BssoWHlT-juP90UcZZg"}, {"88", "UClywhnD01yUU5kO6OgAeHUQ"}, {"2922", "UC34fUqq4rxJc0cj5Hart0zQ"},
                {"1538", "UCvOegN2N1FGPPv4xBNN2F9A"}, {"97", "UC2JTagDPIChbcEeiLjypuYA"}, {"87", "UCPkCdE745MkHLx8YWOwi8ew"},
                {"101", "UCUTkI-vFAO7BjfpqIDFO8rQ"}, {"244", "UCeB7JZwcar2fVoK2w2f9OwA"}, {"86", "UCWV3obpZVGgJ3j9FVhEjF2Q"},
                {"89", "UCfeqewEKWQ8CXY8OiXoMxxw"}, {"243", "UCLy9lmj_0cqffXUzbGHNmYA"}, {"94", "UCgvyo5x49J8ht5H9imKfxMQ"},
                {"102", "UC0MLWyQ0L7uEZY8wbkDSTkw"}, {"92", "UCvpFN8tLnBsjPR2BCJ-FJQA"},
                // Italy
                {"103", "UCKcx1uK38H4AOkmfv4ywlrg"}, {"104", "UCLttSYJ6kPtlcurY96kXkQw"}, {"105", "UC0R-isVeRhMDe3vFTWP5Spg"},
                {"107", "UCaUywe79ysewBvPXljIZ__w"}, {"2925", "UCKPvGWyCL62gKy-i_Fz_CJA"}, {"2572", "UCCSgBfz78cc9JmIN7a7MCSg"},
                {"109", "UC9nwpWq73kl4e2a51d1aCog"}, {"4057", "UC-lahCu_0mqWm8ZlUzhK4Wg"}, {"3263", "UCcFYiZvNtDbvVak3wEj3usA"},
                {"110", "UCvXzEblUa0cfny4HAJ_ZOWw"}, {"111", "UCLzKhsxrExAC6yAdtZ-BOWw"}, {"112", "UCVtDCsB0UlIkDn2kjsva3WA"},
                {"113", "UCzc84VvVxLbeCQ2wYXV0VOg"}, {"4007", "UCgFNZmFK4tLKPpXpvJGS9dQ"}, {"114", "UCTnCzHi0P6MH83er5OfZbzQ"},
                {"3997", "UCok6j2Pw2VsM-QYP_bmwU6g"}, {"239", "UCD-Q9QNPEmhrxyZb2yn3juA"}, {"17530", "UCnEHLZTZugy5GHk8yhTH1JA"},
                {"3956", "UCsx5PLguyc68a_PoIwWJCEg"}, {"4050", "UCmXYW3bOFMz1CmqYRAnpVUw"},
                // Germany
                {"598", "UCexHeD0RsxZFZoKLhhR_IUQ"}, {"131", "UCSMZmPVql528Cph9WPvt0GA"}, {"132", "UCZkcxFIsqW5htimoUQKA0iA"},
                {"124", "UCK8rTVgp3-MebXkmeJcQb1Q"}, {"268", "UCcAV1UxgHz4czIBJp9zwNyg"}, {"125", "UCDFp4bscTFm8hYxCBx-tIXg"},
                {"3841", "UCMH-8bjKSpk1eNVwN2U8VLA"}, {"122", "UCQZhvmm636X6I5rrnLFBp1w"}, {"127", "UCUegZz1N_lW_5mKORkYykCw"},
                {"2950", "UCMT1hwsDgOEMhS2dIfD3e6A"}, {"11420", "UCkZwB4IGoNBvRmVT2gaO4XA"}, {"126", "UC_atVJpGbIdjIa9OC6E3yJA"},
                {"3307", "UC-7BCMDgIT65THho_ZBXtTw"}, {"10388", "UCCKh_CjS8h8LoisKS-AIehQ"}, {"133", "UCEa_Oh2Ut2G05AGue5QNUzA"},
                {"7911", "UCYnzpk_ECf4E2QWc9DBWjBQ"}, {"134", "UCNjHTx_URHNiZvjW-uzIf4Q"}, {"137", "UCdjedrfgyFQEkqbkq1DJf3w"},
                {"138", "UCfdfDFNp50xLjAjD0TKOa4g"}, {"270", "UCmjYwKDykQSA9VtqaT-OVdA"},
        };
        for (String[] c : clubs) CLUBS.put(c[0], c[1]);
    }

    /** The channels to read for a fixture: its competition's, then each club's own (those known), each once. */
    public static List<String> channelsFor(String compKey, String homeId, String awayId) {
        Set<String> out = new LinkedHashSet<>();
        String comp = compKey == null ? null : CHANNELS.get(compKey);
        if (comp != null) out.add(comp);
        String h = homeId == null ? null : CLUBS.get(homeId), a = awayId == null ? null : CLUBS.get(awayId);
        if (h != null) out.add(h);
        if (a != null) out.add(a);
        return new ArrayList<>(out);
    }

    /** Whether a channel is a competition's own (its clips start a little in, past its ident) rather than a club's. */
    public static boolean competitionChannel(String channelId) {
        return channelId != null && CHANNELS.containsValue(channelId);
    }

    // ---- the feed ---------------------------------------------------------------------------------------------------

    /** One video in a feed. */
    public static final class Entry {
        public final String id, title, channelId, channel;
        /** When it was published (ms; 0 unknown). */
        public final long published;
        /** A Short (its link /shorts/, or #shorts in its title). */
        public final boolean isShort;

        public Entry(String id, String title, String channelId, String channel, long published, boolean isShort) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.channelId = channelId == null ? "" : channelId;
            this.channel = channel == null ? "" : channel;
            this.published = published;
            this.isShort = isShort;
        }
    }

    private static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern VIDEO_ID = Pattern.compile("<yt:videoId>([A-Za-z0-9_-]{11})</yt:videoId>");
    private static final Pattern CHANNEL_ID = Pattern.compile("<yt:channelId>([A-Za-z0-9_-]+)</yt:channelId>");
    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern PUBLISHED = Pattern.compile("<published>([^<]+)</published>");
    private static final Pattern LINK = Pattern.compile("<link[^>]*rel=\"alternate\"[^>]*href=\"([^\"]+)\"");
    private static final Pattern NAME = Pattern.compile("<author>\\s*<name>(.*?)</name>", Pattern.DOTALL);

    /** Pure: a feed's videos as given (newest first), each with an 11-character id; empty for anything else. */
    public static List<Entry> parse(String xml) {
        List<Entry> out = new ArrayList<>();
        if (xml == null || xml.isEmpty()) return out;
        String head = xml;
        int first = xml.indexOf("<entry>");
        if (first > 0) head = xml.substring(0, first);
        String feedChannel = group(CHANNEL_ID, head), feedName = unescape(group(NAME, head));
        Matcher m = ENTRY.matcher(xml);
        while (m.find()) {
            String e = m.group(1);
            String id = group(VIDEO_ID, e);
            if (id.isEmpty()) continue;
            String title = unescape(group(TITLE, e)).trim();
            String link = group(LINK, e);
            String ch = group(CHANNEL_ID, e);
            if (ch.isEmpty()) ch = feedChannel;
            String name = unescape(group(NAME, e));
            if (name.isEmpty()) name = feedName;
            boolean isShort = link.contains("/shorts/") || title.toLowerCase(Locale.ROOT).contains("#short");
            out.add(new Entry(id, title, ch, name, time(group(PUBLISHED, e)), isShort));
        }
        return out;
    }

    /** Pure: the feed's own title (its channel's name), "" for none. */
    public static String feedTitle(String xml) {
        if (xml == null) return "";
        int first = xml.indexOf("<entry>");
        return unescape(group(TITLE, first > 0 ? xml.substring(0, first) : xml)).trim();
    }

    private static String group(Pattern p, String s) {
        Matcher m = p.matcher(s == null ? "" : s);
        return m.find() ? m.group(1) : "";
    }

    private static long time(String iso) {
        try {
            return iso == null || iso.isEmpty() ? 0 : Instant.parse(iso.trim().replace("+00:00", "Z")).toEpochMilli();
        } catch (RuntimeException e) {
            try {
                return java.time.OffsetDateTime.parse(iso.trim()).toInstant().toEpochMilli();
            } catch (RuntimeException e2) {
                return 0;
            }
        }
    }

    /** Pure: XML's entities as letters. */
    static String unescape(String s) {
        if (s == null || s.indexOf('&') < 0) return s == null ? "" : s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int semi = c == '&' ? s.indexOf(';', i) : -1;
            if (semi < 0 || semi - i > 10) {
                b.append(c);
                continue;
            }
            String ent = s.substring(i + 1, semi);
            String rep = null;
            switch (ent) {
                case "amp": rep = "&"; break;
                case "lt": rep = "<"; break;
                case "gt": rep = ">"; break;
                case "quot": rep = "\""; break;
                case "apos": rep = "'"; break;
                default:
                    try {
                        if (ent.startsWith("#x") || ent.startsWith("#X")) rep = new String(Character.toChars(Integer.parseInt(ent.substring(2), 16)));
                        else if (ent.startsWith("#")) rep = new String(Character.toChars(Integer.parseInt(ent.substring(1))));
                    } catch (RuntimeException ignored) {
                        rep = null;
                    }
            }
            if (rep == null) {
                b.append(c);
                continue;
            }
            b.append(rep);
            i = semi;
        }
        return b.toString();
    }

    // ---- what a title says ------------------------------------------------------------------------------------------

    /** Words that mark a video as highlights (in the competitions' languages). */
    static final String[] HIGHLIGHT_WORDS = {"highlights", "highlight", "hl", "resumen", "sintesi", "zusammenfassung", "key moments",
            "every goal", "all goals", "todos los goles", "tutti i gol", "alle tore"};
    /** Words that rule a video out, highlights or not. */
    static final String[] NOT_WORDS = {"extended", "full match", "full game", "full-match", "maxi sintesi", "partido completo",
            "ganzes spiel", "press conference", "pressekonferenz", "rueda de prensa", "conferenza stampa", "conference de presse",
            "live", "livestream", "watchalong", "watch along", "watchparty", "watch party", "reaction", "reacts", "react",
            "bench cam", "tunnel cam", "behind the scenes", "training", "preview", "minuto a minuto", "women", "womens", "wsl",
            "femenino", "femminile", "frauen", "feminine", "u17", "u18", "u19", "u20", "u21", "u23", "academy", "next gen",
            "primavera", "youth", "juvenil", "pl2", "premier league 2", "futsal", "efootball", "legends", "shorts"};

    /** Pure: whether a title marks highlights and nothing ruled out (a Short's own mark included). */
    public static boolean highlight(String title) {
        if (title == null) return false;
        if (title.contains("🔴")) return false;
        String t = " " + plain(title) + " ";
        for (String w : NOT_WORDS) if (t.contains(" " + w + " ")) return false;
        for (String w : HIGHLIGHT_WORDS) if (t.contains(" " + w + " ")) return true;
        return false;
    }

    /** Pure: words made plain for matching: lower case, no accents, every other mark a space, single spaces. */
    public static String plain(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        n = n.toLowerCase(Locale.ROOT).replace("'s ", "s ").replace("’s ", "s ").replace("'", "").replace("’", "");
        return n.replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Words in clubs' names that tell no club apart (or name two). */
    static final Set<String> GENERIC = new java.util.HashSet<>(java.util.Arrays.asList("fc", "afc", "cf", "sc", "ac", "as", "ss",
            "ssc", "us", "rc", "rcd", "cd", "ud", "sd", "sv", "vfb", "vfl", "tsg", "fsv", "bv", "club", "de", "del", "la", "le", "the",
            "and", "football", "futbol", "calcio", "real", "city", "united", "utd", "town", "athletic", "sporting", "borussia",
            "eintracht", "hotspur", "albion", "rovers", "wanderers", "county", "olympique", "saint", "st", "1", "04", "05", "07",
            "1846", "1893", "1899", "1907", "1909", "1913", "madrid", "manchester", "milan", "man", "inter", "hove", "and",
            "balompie", "sociedad", "deportivo", "union", "bayer", "hamburger", "spvgg", "fk", "sk", "if", "bk", "cfc", "sad"));
    /** Names titles use for clubs that their own names don't give alone, by a word of the club's plain name. */
    static final String[][] ALSO = {
            {"manchester united", "man utd", "man united", "manchester utd", "mufc"},
            {"manchester city", "man city", "mcfc"},
            {"tottenham", "spurs"},
            {"wolverhampton", "wolves"},
            {"barcelona", "barca"},
            {"atletico", "atleti", "atletico madrid", "atletico de madrid"},
            {"real madrid", "real madrid"},
            {"internazionale", "inter", "inter milan"},
            {"inter", "inter", "inter milan"},
            {"ac milan", "milan", "ac milan"},
            {"juventus", "juve"},
            {"dortmund", "bvb", "dortmund"},
            {"monchengladbach", "gladbach"},
            {"leverkusen", "leverkusen"},
            {"bayern", "bayern", "fc bayern"},
            {"paris saint germain", "psg"},
            {"nottingham forest", "forest", "nottm forest"},
            {"west ham", "west ham"},
            {"real sociedad", "real sociedad"},
            {"real betis", "betis"},
            {"real oviedo", "oviedo"},
            {"athletic club", "athletic club", "athletic bilbao"},
            {"brighton", "brighton"},
            {"hamburger", "hsv", "hamburg"},
            {"union berlin", "union berlin"},
            {"st pauli", "st pauli"},
    };

    /** Pure: the plain names a title may call a club by (its own names and their telling words, and ALSO's). */
    public static List<String> names(String... clubNames) {
        Set<String> out = new LinkedHashSet<>();
        for (String raw : clubNames) {
            String n = plain(raw);
            if (n.isEmpty()) continue;
            out.add(n);
            for (String w : n.split(" ")) if (w.length() >= 4 && !GENERIC.contains(w)) out.add(w);
            for (String[] a : ALSO) {
                if ((" " + n + " ").contains(" " + a[0] + " ")) {
                    for (int i = 1; i < a.length; i++) out.add(a[i]);
                }
            }
        }
        // Milan's own names never in Inter's: "inter milan" names Inter, not AC Milan.
        return new ArrayList<>(out);
    }

    /** Pure: whether a title names a club by any of its names (each a whole word or words), Inter's "milan" not AC Milan's. */
    public static boolean names(String title, List<String> names) {
        if (names == null || names.isEmpty()) return false;
        String t = " " + plain(title) + " ";
        for (String n : names) {
            if (n.isEmpty() || !t.contains(" " + n + " ")) continue;
            if ("milan".equals(n) && t.contains(" inter ") && !names.contains("inter")) continue;
            return true;
        }
        return false;
    }

    // ---- the clips picked --------------------------------------------------------------------------------------------

    /** What a pick knows of the fixture: each club's names, and the names of the clubs each has played lately. */
    public static final class Fixture {
        public final List<String> home, away;
        public final List<List<String>> homeRecent = new ArrayList<>(), awayRecent = new ArrayList<>();

        public Fixture(List<String> home, List<String> away) {
            this.home = home == null ? Collections.emptyList() : home;
            this.away = away == null ? Collections.emptyList() : away;
        }
    }

    /** A clip to play: the video, its title, where to start and stop it (seconds), and why it was picked (its rank). */
    public static final class Clip {
        public final String id, title, channelId;
        public final int start, rank;
        public final long published;

        public Clip(String id, String title, String channelId, int start, int rank, long published) {
            this.id = id;
            this.title = title;
            this.channelId = channelId;
            this.start = start;
            this.rank = rank;
            this.published = published;
        }

        @Override public String toString() {
            return id + " (" + RANK_WORDS[Math.max(0, Math.min(RANK_WORDS.length - 1, rank))] + "): " + title;
        }
    }

    /** Ranks: the two clubs' meeting, one club's recent game, the competition's other highlights. */
    public static final int MEETING = 0, RECENT = 1, MATCHWEEK = 2;
    static final String[] RANK_WORDS = {"their meeting", "a recent game", "the competition's highlights"};
    /** Where a clip starts: a competition's past its ident, a club's past its opening. */
    public static final int COMP_START = 4, CLUB_START = 8;
    /** Highlights older than this are left (but the two clubs' meetings); the competition's others older than a matchweek. */
    public static final long OLD_MS = 60L * 86_400_000L, MATCHWEEK_MS = 10L * 86_400_000L;

    /**
     * Pure: the clips worth playing for a fixture from every feed read (any order), the best first, at most max: highlights
     * only (highlight()), no Shorts, none played today (played), each video once.
     */
    public static List<Clip> pick(List<Entry> all, Fixture f, Set<String> played, long now, int max) {
        List<Clip> out = new ArrayList<>();
        if (all == null || f == null) return out;
        Set<String> seen = new java.util.HashSet<>();
        for (Entry e : all) {
            if (e.isShort || !seen.add(e.id) || played != null && played.contains(e.id) || !highlight(e.title)) continue;
            long age = e.published <= 0 ? 0 : now - e.published;
            boolean comp = competitionChannel(e.channelId);
            boolean h = names(e.title, f.home), a = names(e.title, f.away);
            // the two clubs' meetings however old; anything else only lately
            if (age > OLD_MS && !(h && a)) continue;
            int rank;
            if (h && a) {
                rank = MEETING;
            } else if (h && anyNamed(e.title, f.homeRecent) || a && anyNamed(e.title, f.awayRecent)) {
                rank = RECENT;
            } else if (comp && age <= MATCHWEEK_MS) {
                rank = MATCHWEEK;
            } else {
                continue;
            }
            out.add(new Clip(e.id, e.title, e.channelId, comp ? COMP_START : CLUB_START, rank, e.published));
        }
        out.sort((x, y) -> x.rank != y.rank ? Integer.compare(x.rank, y.rank) : Long.compare(y.published, x.published));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    private static boolean anyNamed(String title, List<List<String>> clubs) {
        for (List<String> c : clubs) if (names(title, c)) return true;
        return false;
    }

    /** Pure: whether a video id is one YouTube's player takes (11 letters, digits, - and _). */
    public static boolean validId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{11}");
    }
}
