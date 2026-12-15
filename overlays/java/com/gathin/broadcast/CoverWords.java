package com.gathin.broadcast;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words in a channel's logo cover (HomefieldBadge), from the channel's name in the family's playlist, read as the app
 * runs: its quality tag ("UHD", "FHD", "HD", or none), and its second line, the name lower case with the playlist's own
 * tags left out (a country prefix such as "UK:" or "|EN|", anything in brackets, the quality, frame rate, codec,
 * resolution, backup, VIP and "+1" words) and then the broadcaster's brand at its start (distinct): "main event", never
 * the broadcaster's name. Pure.
 */
public final class CoverWords {
    private CoverWords() {}

    // A leading country or language tag: "UK:", "UK |", "|UK|", "[EN]", "(GB):".
    private static final Pattern PREFIX = Pattern.compile("^\\s*[|\\[(]?\\s*[A-Za-z]{2,3}\\s*[|\\])]?\\s*[:|]\\s*"
            + "|^\\s*[|\\[(]\\s*[A-Za-z]{2,3}\\s*[|\\])]\\s*");
    private static final Pattern BRACKETS = Pattern.compile("[(\\[{][^)\\]}]*[)\\]}]");
    private static final Pattern TAGS = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:ultra\\s*hd|full\\s*hd|[uf]?hd\\s*\\d{2,3}(?:\\s*fps)?"
            + "|uhd|fhd|hd|sd|4k|8k|hdr(?:10\\+?)?|hlg|sdr|hevc|avc|h\\.?26[45]|\\d{3,4}\\s*[pi]|\\d{2,3}\\s*fps|720|1080|1440|2160"
            + "|backup\\s*\\d*|bkp\\s*\\d*|alt\\s*\\d+|vip|raw|direct|multi(?:\\s*audio)?|\\+\\s?1)(?![\\p{L}\\p{N}])");
    private static final Pattern UHD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:uhd|ultra\\s*hd|4k|8k|2160[pi]?|uhd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern FHD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:fhd|full\\s*hd|1080[pi]?|fhd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern HD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:hd|720[pi]?|hd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern ENDS = Pattern.compile("^[\\s|:·\\-–—_/.,]+|[\\s|:·\\-–—_/.,]+$");

    /**
     * The multi-channel sports and film brands left off the second line, each with the plain word that stands for it when
     * nothing but a number is left ("TNT Sports 2": "sports 2") or nothing at all ("Sky Cinema": "cinema"; a third word
     * when that differs: "Sky" alone leaves no line). Longest first where one starts another. Lower case, a space where
     * the name may have one or none.
     */
    private static final String[][] BRANDS = {
            {"sky sports", "sports"}, {"sky sport", "sport"}, {"sky cinema", "cinema"}, {"sky movies", "movies"}, {"sky", "channel", ""},
            {"tnt sports", "sports"}, {"tnt sport", "sport"}, {"bt sports", "sports"}, {"bt sport", "sport"},
            {"premier sports", "sports"}, {"eurosport", "sport"}, {"bein sports", "sports"}, {"bein sport", "sport"},
            {"bein", "sports"}, {"dazn", "sports"}, {"viaplay sports", "sports"}, {"viaplay", "sports"},
            {"amazon prime video", "sports"}, {"amazon prime", "sports"}, {"prime video", "sports"}, {"amazon", "sports"},
            {"espn", "sports"}, {"fox sports", "sports"}, {"supersport", "sports"}, {"setanta sports", "sports"},
            {"canal+ sport", "sport"}, {"canal+", "sports"}};
    private static final Pattern[] BRAND_AT = new Pattern[BRANDS.length];
    private static final Pattern NUMBER = Pattern.compile("^\\d{1,2}$");

    static {
        for (int i = 0; i < BRANDS.length; i++) {
            String b = Pattern.quote(BRANDS[i][0]).replace(" ", "\\E\\s*\\Q");
            BRAND_AT[i] = Pattern.compile("^" + b + "(?![\\p{L}\\p{N}])");
        }
    }

    /** "ᵁᴴᴰ" and "⁵⁰" as "UHD" and "50". */
    private static String plain(String name) {
        return name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFKC);
    }

    /** The quality tag for the cover's see-through light box: "UHD", "FHD", "HD", or "" (no box) when the name says none. */
    public static String quality(String name) {
        String s = BRACKETS.matcher(plain(name)).replaceAll(" ");
        if (UHD.matcher(s).find()) return "UHD";
        if (FHD.matcher(s).find()) return "FHD";
        if (HD.matcher(s).find()) return "HD";
        return "";
    }

    /** The cover's second line: the channel's name lower case without its playlist tags, or "" when nothing is left. */
    public static String line(String name) {
        String s = plain(name);
        for (int i = 0; i < 2; i++) {
            Matcher m = PREFIX.matcher(s);
            if (!m.find()) break;
            s = s.substring(m.end());
        }
        s = BRACKETS.matcher(s).replaceAll(" ");
        s = TAGS.matcher(s).replaceAll(" ");
        s = SPACES.matcher(s).replaceAll(" ");
        s = ENDS.matcher(s).replaceAll("");
        return distinct(s.toLowerCase(Locale.ROOT));
    }

    /**
     * Pure: a lower-case name without its broadcaster's brand at the start, only what tells the channel apart: "sky sports
     * main event" is "main event", "sky sports premier league" "premier league"; a number alone keeps the brand's plain word
     * ("tnt sports 2" is "sports 2", "sky 1" "channel 1"), and the brand alone is that word ("sky cinema" is "cinema",
     * "sky" alone nothing). A name with no brand at its start comes back as it was.
     */
    static String distinct(String name) {
        if (name == null) return "";
        String s = name.trim();
        for (int i = 0; i < BRANDS.length; i++) {
            Matcher m = BRAND_AT[i].matcher(s);
            if (!m.find()) continue;
            String rest = ENDS.matcher(s.substring(m.end())).replaceAll("");
            String plain = BRANDS[i][1];
            if (rest.isEmpty()) return BRANDS[i].length > 2 ? BRANDS[i][2] : plain;
            if (NUMBER.matcher(rest).matches()) return plain + " " + rest;
            return rest;
        }
        return s;
    }
}
