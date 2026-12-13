package com.gathin.broadcast;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words in a channel's logo cover (HomefieldBadge), from the channel's name in the family's playlist, read as the app
 * runs (nothing here names a channel): its quality tag ("UHD", "FHD", "HD", or none), and its second line, the name
 * lower case with the playlist's own tags left out (a country prefix such as "UK:" or "|EN|", anything in brackets,
 * the quality, frame rate, codec, resolution, backup and VIP words). Pure.
 */
public final class CoverWords {
    private CoverWords() {}

    // A leading country or language tag: "UK:", "UK |", "|UK|", "[EN]", "(GB):".
    private static final Pattern PREFIX = Pattern.compile("^\\s*[|\\[(]?\\s*[A-Za-z]{2,3}\\s*[|\\])]?\\s*[:|]\\s*"
            + "|^\\s*[|\\[(]\\s*[A-Za-z]{2,3}\\s*[|\\])]\\s*");
    private static final Pattern BRACKETS = Pattern.compile("[(\\[{][^)\\]}]*[)\\]}]");
    private static final Pattern TAGS = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:ultra\\s*hd|full\\s*hd|[uf]?hd\\s*\\d{2,3}(?:\\s*fps)?"
            + "|uhd|fhd|hd|sd|4k|8k|hdr(?:10\\+?)?|hlg|sdr|hevc|avc|h\\.?26[45]|\\d{3,4}\\s*[pi]|\\d{2,3}\\s*fps|720|1080|1440|2160"
            + "|backup\\s*\\d*|bkp\\s*\\d*|alt\\s*\\d+|vip|raw|direct|multi(?:\\s*audio)?)(?![\\p{L}\\p{N}])");
    private static final Pattern UHD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:uhd|ultra\\s*hd|4k|8k|2160[pi]?|uhd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern FHD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:fhd|full\\s*hd|1080[pi]?|fhd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern HD = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:hd|720[pi]?|hd\\s*\\d{2,3})(?![\\p{L}\\p{N}])");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern ENDS = Pattern.compile("^[\\s|:·\\-–—_/.,]+|[\\s|:·\\-–—_/.,]+$");

    /** "ᵁᴴᴰ" and "⁵⁰" as "UHD" and "50". */
    private static String plain(String name) {
        return name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFKC);
    }

    /** The quality tag for the cover's dark box: "UHD", "FHD", "HD", or "" (no box) when the name says none. */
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
        return s.toLowerCase(Locale.ROOT);
    }
}
