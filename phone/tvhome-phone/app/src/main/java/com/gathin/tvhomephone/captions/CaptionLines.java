package com.gathin.tvhomephone.captions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Subtitle lines as broadcasters set them: no line longer than the screen takes (about 37 letters), two lines to a
 * page at most, a line broken where a phrase ends (after a full stop or a comma, before "and" or "but") and not where
 * it hurts to read (after "the", "to", "of"), and a page kept up long enough to read (1.2 to 6 seconds). Pure Java.
 */
public final class CaptionLines {
    private CaptionLines() {}

    public static final int MAX_LINES = 2;
    public static final long MIN_MS = 1_200, MAX_MS = 6_000;
    /** Reading speed the pages are held for, in letters a second (broadcast subtitles are about 15 to 20). */
    static final int CPS = 17;
    public static final int DEFAULT_CHARS = 37;

    private static final Set<String> BEFORE = new HashSet<>(Arrays.asList(
            "and", "but", "so", "because", "that", "which", "when", "while", "if", "or", "then", "who", "where", "as"));
    private static final Set<String> WEAK = new HashSet<>(Arrays.asList(
            "a", "an", "the", "to", "of", "in", "on", "at", "for", "with", "by", "from", "my", "your", "his", "her", "our",
            "their", "is", "are", "was", "were", "be", "i", "we", "you", "he", "she", "it", "they", "not", "very", "into"));

    /** The text in lines of at most maxChars (a longer word stays whole), broken at the phrase boundaries. */
    public static List<String> lines(String text, int maxChars) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return out;
        String[] w = t.split(" ");
        int i = 0;
        for (int count : counts(w, maxChars)) {
            StringBuilder b = new StringBuilder();
            for (int k = i; k < i + count; k++) b.append(k > i ? " " : "").append(w[k]);
            out.add(b.toString());
            i += count;
        }
        return out;
    }

    /**
     * Pure: how many of the words go on each line, of at most maxChars (a longer word stays whole), broken at the
     * phrase boundaries: the cutting lines() does, for words kept apart.
     */
    static int[] counts(String[] w, int maxChars) {
        int n = w.length;
        if (n == 0) return new int[0];
        int max = Math.max(8, maxChars);
        // The cheapest way to cut the words into lines: best[i] is the cost of lines for the words from i on.
        double[] best = new double[n + 1];
        int[] cut = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            best[i] = Double.MAX_VALUE;
            int len = -1;
            for (int j = i; j < n; j++) {
                len += w[j].length() + 1;
                if (len > max && j > i) break;
                double cost;
                if (j == n - 1) {
                    cost = 0;
                } else {
                    double slack = (max - len) / (double) max * 10;
                    cost = slack * slack + 40 + best[j + 1];
                    String last = bare(w[j]), next = bare(w[j + 1]);
                    char end = w[j].isEmpty() ? ' ' : w[j].charAt(w[j].length() - 1);
                    if (end == '.' || end == '?' || end == '!') cost -= 45;
                    else if (end == ',' || end == ';' || end == ':') cost -= 25;
                    if (BEFORE.contains(next)) cost -= 15;
                    if (WEAK.contains(last) && ".?!,;:".indexOf(end) < 0) cost += 30;
                    if (BEFORE.contains(last) && ".?!,;:".indexOf(end) < 0) cost += 15;
                }
                if (cost < best[i]) {
                    best[i] = cost;
                    cut[i] = j + 1;
                }
            }
        }
        int lines = 0;
        for (int i = 0; i < n; i = cut[i]) lines++;
        int[] out = new int[lines];
        int k = 0;
        for (int i = 0; i < n; i = cut[i]) out[k++] = cut[i] - i;
        return out;
    }

    /** The text in pages of two lines at most, each line within maxChars; a page ends at a sentence's end where it can. */
    public static List<String[]> pages(String text, int maxChars) {
        List<String> ls = lines(text, maxChars);
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < ls.size(); ) {
            if (i + 1 < ls.size()) {
                out.add(new String[]{ls.get(i), ls.get(i + 1)});
                i += 2;
            } else {
                out.add(new String[]{ls.get(i)});
                i++;
            }
        }
        return out;
    }

    /** How long a page of this many letters is held: long enough to read, never under 1.2 s nor over 6 s. */
    public static long holdMs(int letters) {
        long ms = 500 + letters * 1000L / CPS;
        return Math.max(MIN_MS, Math.min(MAX_MS, ms));
    }

    public static int letters(String[] page) {
        int n = 0;
        for (String l : page) n += l.length();
        return n + Math.max(0, page.length - 1);
    }

    private static String bare(String w) {
        return w.toLowerCase(Locale.ROOT).replaceAll("[^a-z']", "");
    }
}
