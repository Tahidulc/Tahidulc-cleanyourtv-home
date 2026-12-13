package com.gathin.homefieldtv.sports;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * Today's scoreboards as last read, one small file a competition and day in the app's cache folder, so the Sports page
 * opens on them at once after a restart (TodayFeed: stale while it reads them again). Only ESPN's public answers are kept
 * here, never an address of the playlist's. A competition's file is written again at most every WRITE_EVERY_MS (a live
 * game's clock changes every read; the flash is spared). Off the main thread.
 */
final class ScoreStore {
    private ScoreStore() {}

    static final String DIR = "sports-scores";
    /** The most a file is read back (a scoreboard is tens of KB). */
    static final long MOST_BYTES = 2L * 1024 * 1024;
    /** A competition's file written again at most this often. */
    static final long WRITE_EVERY_MS = 5 * 60_000L;
    /** Files of days older than this many days before today are let go. */
    static final int KEEP_DAYS = 2;

    private static final Map<String, Long> WRITTEN = new HashMap<>();

    static File file(File cacheDir, String slug, LocalDate day) {
        String name = slug.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + day.format(DateTimeFormatter.BASIC_ISO_DATE) + ".json";
        return new File(new File(cacheDir, DIR), name);
    }

    /** The scoreboard kept for slug on day; null when none is (or it can't be read). */
    static String read(File cacheDir, String slug, LocalDate day) {
        if (cacheDir == null) return null;
        File f = file(cacheDir, slug, day);
        try {
            if (!f.isFile() || f.length() <= 0 || f.length() > MOST_BYTES) return null;
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The scoreboard for slug on day kept (replacing the one before as a whole), unless it was written just now. */
    static void write(File cacheDir, String slug, LocalDate day, String body, long now) {
        if (cacheDir == null || body == null || body.isEmpty() || body.length() > MOST_BYTES) return;
        File f = file(cacheDir, slug, day);
        String key = f.getName();
        synchronized (WRITTEN) {
            Long at = WRITTEN.get(key);
            if (at != null && now - at < WRITE_EVERY_MS && f.isFile()) return;
            WRITTEN.put(key, now);
        }
        File dir = f.getParentFile();
        File tmp = new File(dir, key + ".tmp");
        try {
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    /** Files of days more than KEEP_DAYS before today let go. */
    static void prune(File cacheDir, LocalDate today) {
        if (cacheDir == null) return;
        File[] all = new File(cacheDir, DIR).listFiles();
        if (all == null) return;
        String oldest = today.minusDays(KEEP_DAYS).format(DateTimeFormatter.BASIC_ISO_DATE);
        for (File f : all) {
            String n = f.getName();
            int dash = n.lastIndexOf('-');
            String day = dash >= 0 && n.length() >= dash + 9 ? n.substring(dash + 1, dash + 9) : "";
            if (day.length() != 8 || day.compareTo(oldest) < 0) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /** Tests: as if nothing had been written this run. */
    static void forget() {
        synchronized (WRITTEN) {
            WRITTEN.clear();
        }
    }
}
