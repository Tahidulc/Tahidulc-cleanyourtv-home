package com.gathin.tvhomephone.captions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The words of the automatic subtitles made readable: spaces single, "I" written so, a capital to start each sentence
 * and for the days and months, a full stop or a question mark at the end of a line of any length (the offline model
 * says no punctuation at all, the phone's own recogniser some), the numbers it spells out written in figures ("twenty
 * five" as 25, "nineteen ninety nine" as 1999, "fifty percent" as 50%), and the noise it hears in music and crowds
 * dropped. Pure Java.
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
        return t + ending(t.split(" "));
    }

    /**
     * Pure: the mark a sentence of these words ends with: "?" when it asks, "." when it is long enough to be a
     * sentence, "" when it has a mark of its own or is only a fragment.
     */
    static String ending(String[] w) {
        if (w.length == 0 || w[w.length - 1].isEmpty()) return "";
        String last = w[w.length - 1];
        char end = last.charAt(last.length() - 1);
        if (".?!,;:".indexOf(end) >= 0 || end == '"' || end == '…') return "";
        if (w.length <= 14 && asks(w)) return "?";
        return w.length >= STOP_AT ? "." : "";
    }

    /** Pure: whether a word (as heard) is one written with a capital wherever it stands: a day, a month, a country. */
    static boolean named(String w) {
        return NAMES.contains(w.toLowerCase(Locale.ROOT).replaceAll("[^a-z']", ""));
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
    // ---- numbers in figures -------------------------------------------------------------------------------------

    /** Words with their numbers in figures, and which of the words given each was made from (first and last). */
    static final class Figures {
        final String[] words;
        final int[] from, to;

        Figures(String[] words, int[] from, int[] to) {
            this.words = words;
            this.from = from;
            this.to = to;
        }
    }

    private static final Map<String, Integer> UNITS = new HashMap<>(), TENS = new HashMap<>(), NTH = new HashMap<>();

    static {
        String[] u = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
                "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
        for (int i = 0; i < u.length; i++) UNITS.put(u[i], i);
        String[] t = {"twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
        for (int i = 0; i < t.length; i++) TENS.put(t[i], 20 + 10 * i);
        String[] n = {"first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
                "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth",
                "nineteenth"};
        for (int i = 0; i < n.length; i++) NTH.put(n[i], i + 1);
        String[] nt = {"twentieth", "thirtieth", "fortieth", "fiftieth", "sixtieth", "seventieth", "eightieth", "ninetieth"};
        for (int i = 0; i < nt.length; i++) NTH.put(nt[i], 20 + 10 * i);
    }

    private static int unit(String[] w, int i) {
        Integer v = i < w.length ? UNITS.get(w[i]) : null;
        return v == null ? -1 : v;
    }

    private static int tens(String[] w, int i) {
        Integer v = i < w.length ? TENS.get(w[i]) : null;
        return v == null ? -1 : v;
    }

    private static boolean is(String[] w, int i, String word) {
        return i < w.length && w[i].equals(word);
    }

    /**
     * Pure: the words (lower case, as the offline model gives them) with the numbers they spell written in figures:
     * ten and more ("twenty five" 25, "a hundred and eighty" 180, "five thousand" 5,000), years ("nineteen ninety
     * nine" 1999, "twenty twenty six" 2026), "three point five" 3.5, "fifty percent" 50%, "fifty pounds" £50 and
     * "twenty first" 21st. One to nine on their own stay words, as they read better. Anything else is left as it was.
     */
    static Figures figures(String[] w) {
        List<String> out = new ArrayList<>();
        List<int[]> span = new ArrayList<>();
        for (int i = 0; i < w.length; ) {
            int[] used = new int[1];
            String n = number(w, i, used);
            if (n == null) {
                out.add(w[i]);
                span.add(new int[]{i, i});
                i++;
            } else {
                out.add(n);
                span.add(new int[]{i, i + used[0] - 1});
                i += used[0];
            }
        }
        int[] from = new int[out.size()], to = new int[out.size()];
        for (int k = 0; k < from.length; k++) {
            from[k] = span.get(k)[0];
            to[k] = span.get(k)[1];
        }
        return new Figures(out.toArray(new String[0]), from, to);
    }

    /** The number spelt from w[i] on, in figures, with how many words it took; null when there is none worth figures. */
    private static String number(String[] w, int i, int[] used) {
        int j = i;
        long value;
        boolean year = false, small;
        // "tenth", "twentieth": an ordinal on its own, from the tenth on.
        Integer alone = NTH.get(w[i]);
        if (alone != null && alone >= 10) {
            used[0] = 1;
            return alone + suffix(alone);
        }
        // A year said in two halves: "nineteen ninety nine", "twenty ten", "nineteen oh five".
        int first = is(w, i, "eighteen") ? 18 : is(w, i, "nineteen") ? 19 : is(w, i, "twenty") ? 20 : -1;
        int t = tens(w, i + 1), u = unit(w, i + 1);
        if (first > 0 && t > 0) {
            int more = unit(w, i + 2);
            boolean with = more >= 1 && more <= 9;
            value = first * 100L + t + (with ? more : 0);
            j = i + (with ? 3 : 2);
            year = true;
        } else if (first > 0 && u >= 10) {
            value = first * 100L + u;
            j = i + 2;
            year = true;
        } else if (first > 0 && is(w, i + 1, "oh") && unit(w, i + 2) >= 1 && unit(w, i + 2) <= 9) {
            value = first * 100L + unit(w, i + 2);
            j = i + 3;
            year = true;
        } else {
            long total = 0, cur = 0;
            boolean any = false, lastUnit = false, lastTens = false, thousands = false;
            if (is(w, j, "a") && (is(w, j + 1, "hundred") || is(w, j + 1, "thousand"))) {
                cur = 1;
                j++;
                lastUnit = true;
            } else if ((is(w, j, "nought") || is(w, j, "zero")) && is(w, j + 1, "point")) {
                j++;
                any = true;
            }
            while (j < w.length) {
                int uu = unit(w, j), tt = tens(w, j);
                if (uu >= 1) {
                    if (lastUnit || lastTens && uu >= 10) break;
                    cur += uu;
                    lastUnit = true;
                    lastTens = false;
                } else if (tt > 0) {
                    if (lastUnit || lastTens) break;
                    cur += tt;
                    lastTens = true;
                } else if (is(w, j, "hundred")) {
                    if (cur == 0 || cur > 99) break;
                    cur *= 100;
                    lastUnit = lastTens = false;
                } else if (is(w, j, "thousand")) {
                    if (cur == 0 || thousands) break;
                    total += cur * 1000;
                    cur = 0;
                    thousands = true;
                    lastUnit = lastTens = false;
                } else if (is(w, j, "and")) {
                    boolean after = j > i && (is(w, j - 1, "hundred") || is(w, j - 1, "thousand"));
                    if (!after || unit(w, j + 1) < 1 && tens(w, j + 1) < 0) break;
                    j++;
                    continue;
                } else {
                    break;
                }
                any = true;
                j++;
            }
            if (!any) return null;
            value = total + cur;
            year = thousands && value >= 1900 && value <= 2099;
        }
        small = value < 10;
        String text = year || value < 1000 ? Long.toString(value) : String.format(Locale.UK, "%,d", value);
        // "point five": the figures after the point, said one at a time.
        if (!year && is(w, j, "point") && digit(w, j + 1) >= 0) {
            StringBuilder d = new StringBuilder(text).append('.');
            j++;
            while (digit(w, j) >= 0) d.append(digit(w, j++));
            text = d.toString();
            small = false;
        }
        // "twenty first": the last word of the number an ordinal.
        if (!year && j < w.length && NTH.containsKey(w[j])) {
            int nth = NTH.get(w[j]);
            long whole = -1;
            if (nth < 10 && value >= 20 && value % 10 == 0 && value < 100) whole = value + nth;
            if (whole > 0) {
                used[0] = j + 1 - i;
                return whole + suffix(whole);
            }
        }
        if (is(w, j, "percent") || is(w, j, "per") && is(w, j + 1, "cent")) {
            j += is(w, j, "percent") ? 1 : 2;
            used[0] = j - i;
            return text + "%";
        }
        boolean big = is(w, j, "million") || is(w, j, "billion") || is(w, j, "trillion");
        if (is(w, j, "pounds") || is(w, j, "pound") && value == 1) {
            used[0] = j + 1 - i;
            return "£" + text;
        }
        if (small && !big) return null;
        used[0] = j - i;
        return used[0] > 0 ? text : null;
    }

    private static int digit(String[] w, int i) {
        if (is(w, i, "oh") || is(w, i, "nought")) return 0;
        int u = unit(w, i);
        return u >= 0 && u <= 9 ? u : -1;
    }

    /** Pure: the ending an ordinal takes: 1st, 2nd, 3rd, 4th, 11th, 21st. */
    static String suffix(long n) {
        long tens = n % 100, ones = n % 10;
        if (tens >= 11 && tens <= 13) return "th";
        return ones == 1 ? "st" : ones == 2 ? "nd" : ones == 3 ? "rd" : "th";
    }
}
