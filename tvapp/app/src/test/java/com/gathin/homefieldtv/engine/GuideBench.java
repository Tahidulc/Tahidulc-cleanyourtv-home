package com.gathin.homefieldtv.engine;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/**
 * A made-up XMLTV guide the size of the family's (the TCL's 300 MB, 9,000 of its channels kept; the Streamer's 500 MB, 27,000),
 * written as Fetch's spool keeps a download (gzip, fastest level), and the playlist's channel keys that carry it. Every
 * name is invented and every address .invalid; none of it ships. scale 1: 30,000 guide channels (27,000 keys), about
 * 650,000 programmes over a day, some 250 MB of XML; the ordinary test run uses a fraction of it.
 *
 * <p>What a real guide has, so the readers are tried on it: titles and descriptions repeated through the guide (a series on
 * its +1 channel), entities and characters past ASCII, categories, icons and XMLTV 1.1 images, sub-titles, credits and
 * ratings that are read past, channel ids in other cases than the playlist's, channels found by name only, a guide
 * channel shown by two keys (two qualities), channels no playlist has, and catch-up channels keeping their past.
 */
final class GuideBench {
    final int guideChannels, keys;
    /** Lower-case guide id to the keys showing it, a name's key (Names.key) to the keys with no guide id, catch-up's since. */
    final Map<String, List<String>> byId = new HashMap<>(), byName = new HashMap<>();
    final Map<String, Long> since = new HashMap<>();
    final long now;
    long programmes, xmlBytes;

    private static final String[] WORDS = {"Harbour", "Orchard", "Signal", "Lantern", "Meridian", "Compass", "Orbit", "Avenue", "Garden",
            "Summit", "Frontier", "Archive", "Station", "Voyage", "Echo", "Bridge", "Canyon", "Letter", "Tide", "Engine", "Ferry", "Silent",
            "Crimson", "Hidden", "Golden", "Northern", "Electric", "Paper", "Winter", "Distant", "Velvet", "Hollow", "Amber", "Copper"};
    private static final String[] CATS = {"Movie", "Sports", "News", "Kids", "Documentary", "Entertainment", "Drama", "Comedy", "Music",
            "Lifestyle", "Football", "Soccer", "Animation", "Talk", "Reality", "Crime", "Nature", "History", "Science", "Travel"};
    private static final String[] PLACES = {"Ardenvale", "Brookmère", "Calderby", "Dünmarsh", "Elmstead", "Farrowdale", "Glenhaven"};

    GuideBench(double scale, long now) {
        this.guideChannels = Math.max(30, (int) (30_000 * scale));
        this.now = now;
        int ided = guideChannels * 25 / 30, named = guideChannels / 30;
        int k = 0;
        // Most keys by their guide id (the guide writes it in another case), a tenth of them a second quality of one.
        for (int i = 0; i < ided; i++) {
            add(byId, ("ch" + i + ".uk").toLowerCase(Locale.ROOT), "x:" + k++);
            if (i % 10 == 0) add(byId, ("ch" + i + ".uk").toLowerCase(Locale.ROOT), "p1:x:" + k++);
        }
        // Some by name only (the guide's display-name).
        for (int i = 0; i < named; i++) add(byName, Names.key(name(i)), "x:" + k++);
        keys = k;
        // Catch-up on every twentieth key: three days back.
        for (int i = 0; i < k; i += 20) since.put("x:" + i, now - 3 * 86_400_000L);
    }

    private static void add(Map<String, List<String>> m, String k, String v) {
        m.computeIfAbsent(k, x -> new ArrayList<>(1)).add(v);
    }

    private static String name(int i) {
        return WORDS[i % WORDS.length] + " " + WORDS[(i / WORDS.length) % WORDS.length] + " TV " + (i / 1000 + 1);
    }

    static String time(long ms) {
        return FamilyProvider.time(ms);
    }

    /** The guide written to f as Fetch's spool keeps it (gzip at its fastest level). */
    File write(File f) throws IOException {
        Random r = new Random(1234);
        long half = 30 * 60_000L, from = now - now % half - 4 * 3600_000L, to = now + 20 * 3600_000L;
        int ided = guideChannels * 25 / 30, named = guideChannels / 30;
        String[] titles = new String[Math.max(50, guideChannels / 2)];
        for (int i = 0; i < titles.length; i++) {
            titles[i] = WORDS[r.nextInt(WORDS.length)] + " " + WORDS[r.nextInt(WORDS.length)] + (i % 7 == 0 ? " & Friends" : "")
                    + (i % 11 == 0 ? ": " + PLACES[i % PLACES.length] : "") + (i % 13 == 0 ? " " + (i % 40) : "");
        }
        String[] descs = new String[Math.max(100, guideChannels * 2)];
        for (int i = 0; i < descs.length; i++) {
            StringBuilder b = new StringBuilder();
            int words = 25 + r.nextInt(45);
            for (int w = 0; w < words; w++) {
                if (w > 0) b.append(w % 9 == 0 ? ". " : " ");
                b.append(w == 0 || w % 9 == 0 ? WORDS[r.nextInt(WORDS.length)] : WORDS[r.nextInt(WORDS.length)].toLowerCase(Locale.ROOT));
            }
            if (i % 5 == 0) b.append(" in ").append(PLACES[i % PLACES.length]);
            if (i % 6 == 0) b.append(" — it’s \"one\" to watch");
            b.append('.');
            descs[i] = b.toString();
        }
        OutputStream os = new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream(f), 1 << 16), 1 << 16) {
            {
                def.setLevel(Deflater.BEST_SPEED);
            }
        };
        CountingWriter w = new CountingWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8));
        try (Writer out = w) {
            out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n");
            out.write("<tv date=\"20261217000000 +0000\" generator-info-name=\"made-up\">\n");
            for (int c = 0; c < guideChannels; c++) {
                String id = id(c, ided, named);
                out.write("  <channel id=\"" + id + "\">\n    <display-name lang=\"en\">" + esc(c >= ided && c < ided + named ? name(c - ided)
                        : "Channel " + c) + "</display-name>\n");
                if (c % 3 == 0) out.write("    <display-name>" + c + "</display-name>\n");
                out.write("    <icon src=\"https://logos.invalid/" + c + ".png\"/>\n  </channel>\n");
            }
            int[] lengths = {30, 30, 60, 60, 60, 90, 120};
            for (int c = 0; c < guideChannels; c++) {
                String id = id(c, ided, named);
                long at = from + (c % 4) * 15 * 60_000L;
                int n = 0;
                while (at < to) {
                    long stop = at + lengths[(c + n) % lengths.length] * 60_000L;
                    int show = (c * 31 + n * 7) % titles.length;
                    out.write("  <programme start=\"" + time(at) + "\" stop=\"" + time(stop) + "\" channel=\"" + id + "\">\n");
                    out.write("    <title lang=\"en\">" + esc(titles[show]) + "</title>\n");
                    if (n % 4 == 1) out.write("    <sub-title lang=\"en\">Part " + (n % 6 + 1) + "</sub-title>\n");
                    if (n % 9 != 8) out.write("    <desc lang=\"en\">" + esc(descs[(show * 3 + n % 3) % descs.length]) + "</desc>\n");
                    if (n % 5 == 2) out.write("    <credits>\n      <director>A. " + WORDS[n % WORDS.length] + "</director>\n    </credits>\n");
                    out.write("    <category lang=\"en\">" + CATS[(show + c) % CATS.length] + "</category>\n");
                    if (n % 3 == 0) out.write("    <category lang=\"en\">" + CATS[(show * 7) % CATS.length] + "</category>\n");
                    if (n % 4 == 0) out.write("    <episode-num system=\"xmltv_ns\">" + (n % 5) + "." + (n % 20) + ".</episode-num>\n");
                    if (n % 10 == 3) out.write("    <icon src=\"https://img.invalid/p/" + show + ".jpg\" width=\"640\" height=\"360\"/>\n");
                    if (n % 25 == 4) out.write("    <image type=\"backdrop\" orient=\"L\">https://img.invalid/b/" + show + ".jpg</image>\n");
                    if (n % 6 == 5) out.write("    <rating system=\"UK\">\n      <value>PG</value>\n    </rating>\n");
                    out.write("  </programme>\n");
                    at = stop;
                    n++;
                }
                programmes += n;
            }
            out.write("</tv>\n");
        }
        xmlBytes = w.chars;
        return f;
    }

    /** Guide channel c's id: in upper case where the playlist has it lower ("CH12.UK"), a name-only one's, or one no key has. */
    private static String id(int c, int ided, int named) {
        if (c < ided) return c % 2 == 0 ? "CH" + c + ".UK" : "ch" + c + ".uk";
        if (c < ided + named) return "named" + (c - ided) + ".tv";
        return "other" + c + ".de";
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("’", "&#8217;").replace("\"", "&quot;");
    }

    /** Counts what goes through (the guide's size as XML). */
    private static final class CountingWriter extends java.io.FilterWriter {
        long chars;

        CountingWriter(Writer w) {
            super(w);
        }

        @Override public void write(String s) throws IOException {
            chars += s.length();
            super.write(s, 0, s.length());
        }

        @Override public void write(String s, int off, int len) throws IOException {
            chars += len;
            super.write(s, off, len);
        }
    }
}
