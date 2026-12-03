package com.gathin.homefieldtv.engine;

import android.content.Context;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The cold start's data at the size asked for (StartupTimingTest): 20,000 channels, 30,000 films, 10,000 series with
 * episodes, and an XMLTV guide of about 50 MB for 1,400 of the channels over three days. Every name is invented, every
 * address .invalid; none of it ships.
 */
final class StartBench {
    private StartBench() {}

    static final int CHANNELS = 20_000, FILMS = 30_000, SERIES = 10_000, GUIDE_CHANNELS = 2_000, EPG_CHANNELS = 1_400, EPG_DAYS = 3;

    private static final String[] A = {"Silent", "Crimson", "Last", "Hidden", "Golden", "Broken", "Northern", "Electric", "Paper", "Winter",
            "Distant", "Second", "Lucky", "Iron", "Velvet", "Hollow", "Bright", "Final", "Wild", "Lost", "Quiet", "Amber", "Copper"};
    private static final String[] B = {"Harbour", "Orchard", "Signal", "Lantern", "Meridian", "Compass", "Orbit", "Avenue", "Garden",
            "Summit", "Frontier", "Archive", "Station", "Voyage", "Echo", "Bridge", "Canyon", "Letter", "Tide", "Engine", "Ferry"};
    private static final String[] LANDS = {"Ardenvale", "Brookmere", "Calderby", "Dunmarsh", "Elmstead", "Farrowdale", "Glenhaven",
            "Hollinsford", "Ivymoor", "Kelbrook", "Linmouth", "Mossgate"};
    private static final String[] TAGS = {"EN", "UK", "4K", "NF", "AMZ", "MULTI"};

    /** The channels' disk copy (channels.tsv) as an Xtream login's refresh writes it. */
    static void channels(Library lib, String fingerprint, long at) throws Exception {
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(Library.fileOf(lib, "channels.tsv")),
                StandardCharsets.UTF_8), 1 << 16)) {
            w.write("v2\t" + fingerprint + "\t" + at + "\thttp://provider.invalid:8080/xmltv.php?username=family&password=made-up\n");
            for (int i = 0; i < CHANNELS; i++) {
                String name = "UK: " + B[i % B.length] + " " + A[(i / 7) % A.length] + " " + (i % 97 + 1) + (i % 3 == 0 ? " FHD" : i % 3 == 1 ? " HD" : "");
                String logo = "http://picons.provider.invalid/logos/" + B[i % B.length].toLowerCase(Locale.ROOT) + "-" + (100_000 + i) + ".png";
                String url = "http://provider.invalid:8080/live/family/made-up-pass/" + (100_000 + i) + ".ts";
                String epg = i < GUIDE_CHANNELS ? "g" + i + ".uk" : "";
                boolean kept = i % 40 == 0;
                w.write("x:" + (100_000 + i) + "\t" + name + "\t" + "UK| " + LANDS[(i / 100) % LANDS.length] + " " + (i / 100) + "\t" + logo + "\t"
                        + url + "\t" + epg + "\t\t\t" + (i + 1) + "\t" + (kept ? "xc" : "") + "\t\t" + (kept ? 3 : 0) + "\t" + (kept ? "Europe/London" : "") + "\n");
            }
        }
    }

    /** An Xtream login's catalogue file: 400 categories, the films, the series. */
    static void catalogue(File f, long now) throws Exception {
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8), 1 << 16)) {
            w.write("v1\txtream\t" + now + "\n");
            for (int c = 0; c < 300; c++) w.write("c\tm\t" + c + "\t" + TAGS[c % TAGS.length] + " | " + LANDS[c % LANDS.length] + " Films " + c + "\n");
            for (int c = 0; c < 100; c++) w.write("c\ts\t" + c + "\t" + TAGS[c % TAGS.length] + " | " + LANDS[c % LANDS.length] + " Series " + c + "\n");
            for (int i = 0; i < FILMS + SERIES; i++) {
                int year = 1960 + i % 66;
                String name = TAGS[i % TAGS.length] + " | " + A[i % A.length] + " " + B[(i / A.length) % B.length] + " " + (i / 483 + 1);
                String poster = "http://images.provider.invalid/t/p/w600_and_h900_bestv2/" + Integer.toString(0x10000000 + i * 7919, 36) + "Qx.jpg";
                long added = now / 1000 - (long) i * 900L;
                if (i % 4 == 0) {
                    String plot = "In " + LANDS[i % LANDS.length] + ", the " + B[i % B.length].toLowerCase(Locale.ROOT) + " keepers of a "
                            + A[i % A.length].toLowerCase(Locale.ROOT) + " town face storms, feuds and one long summer that changes them all.";
                    w.write("s\t" + (500_000 + i) + "\t" + name + " (" + year + ")\t" + (i % 100) + "\t" + poster + "\t" + (6 + i % 4) + ".4\t"
                            + added * 1000 + "\t" + year + "\t" + plot + "\t\n");
                } else {
                    w.write("m\t" + (1_000_000 + i) + "\t" + name + " (" + year + ")" + (i % 9 == 0 ? " 4K" : "") + "\t" + (i % 300) + "\t" + poster
                            + "\t" + (5 + i % 5) + ".1\t" + added * 1000 + "\t" + (i % 4 == 1 ? "mp4" : "mkv") + "\t" + year + "\t\t\t\n");
                }
            }
        }
    }

    /** An XMLTV guide of about 50 MB: 1,400 of the channels, three days of half-hour programmes, each with a description. */
    static File xmltv(File dir, long now) throws Exception {
        File f = new File(dir, "bench-epg.xml");
        long half = 30 * 60_000L, from = now - now % half - 6 * half;
        int per = EPG_DAYS * 48;
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8), 1 << 16)) {
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n");
            for (int i = 0; i < EPG_CHANNELS; i++) w.write("<channel id=\"g" + i + ".uk\"><display-name>Channel " + i + "</display-name></channel>\n");
            for (int i = 0; i < EPG_CHANNELS; i++) {
                for (int k = 0; k < per; k++) {
                    long at = from + k * half;
                    w.write("<programme start=\"" + FamilyProvider.time(at) + "\" stop=\"" + FamilyProvider.time(at + half) + "\" channel=\"g" + i
                            + ".uk\"><title>" + A[(i + k) % A.length] + " " + B[(i / 3 + k) % B.length] + "</title><desc>Series "
                            + (i % 9 + 1) + ", episode " + (k + 1) + ". " + A[k % A.length] + " and " + B[(k + 3) % B.length]
                            + " in " + LANDS[i % LANDS.length] + ".</desc><icon src=\"https://img.invalid/e/" + (i * per + k)
                            + ".jpg\"/></programme>\n");
                }
            }
            w.write("</tv>\n");
        }
        return f;
    }

    static void clean(Context app) {
        Exec.inline = false;
        Catalog.get(app).clear();
        Library.get(app).clear();
        Sources.clear(app);
    }
}
