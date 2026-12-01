package com.gathin.tvhomephone.captions;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The words of the automatic subtitles made readable: spaces single, "I" written so, a capital to start each sentence
 * and for the days and months, a full stop or a question mark at the end of a line of any length (the offline model
 * says no punctuation at all, the TV's own recogniser some), and the noise it hears in music and crowds dropped.
 * Pure Java.
 */
public final class CaptionText {
    private CaptionText() {}

    /** A line of this many words or more, with no mark at its end, gets a full stop (a short one is likely a fragment). */
    static final int STOP_AT = 5;

    private static final Set<String> NOISE = new HashSet<>(Arrays.asList(
            "the", "a", "huh", "uh", "um", "hmm", "mm", "ah", "er", "eh", "oh", "uh-huh", "mhm", "and", "to", "in", "of"));
    private static final Set<String> ASKS = new HashSet<>(Arrays.asList(
            "who", "what", "when", "where", "why", "how", "which", "whose", "do", "does", "did", "is", "are", "was", "were",
            "can", "could", "will", "would", "should", "have", "has", "had", "shall", "isn't", "aren't", "don't", "doesn't",
            "didn't", "won't", "wasn't", "weren't", "can't", "couldn't", "wouldn't", "shouldn't", "haven't", "hasn't"));
    private static final Set<String> NAMES = new HashSet<>(Arrays.asList(
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "january", "february", "april",
            "june", "july", "august", "september", "october", "november", "december", "english", "british", "london",
            "england", "scotland", "wales", "ireland", "britain", "european", "europe", "christmas", "easter"));

    /** Whether a line is worth showing: not empty, and not only the little sounds noise is heard as. */
    public static boolean worthShowing(String s) {
        String t = tidy(s);
        if (t.length() < 2) return false;
        for (String w : t.toLowerCase(Locale.ROOT).split(" ")) {
            String b = w.replaceAll("[^a-z'-]", "");
            if (!b.isEmpty() && !NOISE.contains(b)) return true;
        }
        return false;
    }

    /** A line as it is shown: tidied, capitals, and its end marked. */
    public static String finish(String s) {
        String t = tidy(s);
        if (t.isEmpty()) return t;
        t = capitals(t);
        char end = t.charAt(t.length() - 1);
        if (".?!,;:".indexOf(end) >= 0 || end == '"' || end == '…') return t;
        String[] w = t.split(" ");
        if (w.length <= 14 && asks(w)) return t + "?";
        return w.length >= STOP_AT ? t + "." : t;
    }

    private static boolean asks(String[] w) {
        String first = w[0].toLowerCase(Locale.ROOT);
        if (ASKS.contains(first)) return true;
        // "…, isn't it" / "…, don't you"
        if (w.length >= 3) {
            String a = w[w.length - 2].toLowerCase(Locale.ROOT), b = w[w.length - 1].toLowerCase(Locale.ROOT);
            return ASKS.contains(a) && a.endsWith("n't") && (b.equals("it") || b.equals("you") || b.equals("he")
                    || b.equals("she") || b.equals("they") || b.equals("we") || b.equals("i"));
        }
        return false;
    }

    /** Pure: the first letter and the one after each ". ", "? " and "! " a capital, and the days, months and countries so. */
    static String capitals(String s) {
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (String w : s.split(" ")) {
            if (b.length() > 0) b.append(' ');
            String lw = w.toLowerCase(Locale.ROOT).replaceAll("[^a-z']", "");
            if (up || NAMES.contains(lw)) b.append(sentence(w));
            else b.append(w);
            char e = w.charAt(w.length() - 1);
            up = e == '.' || e == '?' || e == '!';
        }
        return b.toString();
    }

    /** Pure: spaces made single, "i" made "I" (and "i'm", "i've", "i'll", "i'd"). */
    static String tidy(String s) {
        if (s == null) return "";
        String t = s.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return t;
        StringBuilder b = new StringBuilder();
        for (String w : t.split(" ")) {
            if (b.length() > 0) b.append(' ');
            String lw = w.toLowerCase(Locale.ROOT);
            if (lw.equals("i") || lw.startsWith("i'") && lw.length() <= 4) b.append('I').append(w.substring(1));
            else b.append(w);
        }
        return b.toString();
    }

    /** Pure: the first letter a capital. */
    static String sentence(String s) {
        if (s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
