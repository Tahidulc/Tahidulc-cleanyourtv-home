package com.gathin.broadcast;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Why the scoreboard went and came: the last 50 times the board over the picture was hidden or shown, each with its
 * reason and time, the same on the TV (Homefield TV's BoardLayer) and the phone (ScoreBoard). Each is written to
 * logcat under HFBoard ({@code adb logcat -s HFBoard}) and kept in the app's own files (board-log.txt), so a board that
 * disappeared in a match can be explained afterwards even once the device log has gone round.
 *
 * <p>Only the event and its reason (fixed words, a game's ESPN id): no channel address, login, key or account. A reason
 * carrying an address has it taken out.
 */
public final class BoardLog {
    private BoardLog() {}

    public static final String TAG = "HFBoard";
    /** How many are kept. */
    public static final int KEEP = 50;
    private static final String FILE = "board-log.txt";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** The last KEEP lines, oldest first; pure, for the tests. */
    public static final class Ring {
        private final int keep;
        private final ArrayDeque<String> lines = new ArrayDeque<>();
        private String lastEvent = "", lastWhy = "";

        public Ring(int keep) {
            this.keep = Math.max(1, keep);
        }

        /** One event (show or hide) at at for why; the same event for the same reason twice running is kept once. False then. */
        public synchronized boolean add(long at, String event, String why) {
            String e = event == null ? "" : event, w = clean(why);
            if (e.equals(lastEvent) && w.equals(lastWhy)) return false;
            lastEvent = e;
            lastWhy = w;
            lines.addLast(line(at, e, w));
            while (lines.size() > keep) lines.removeFirst();
            return true;
        }

        /** Lines kept from before (the file), put before what has come since. */
        public synchronized void older(List<String> before) {
            if (before == null || before.isEmpty()) return;
            ArrayDeque<String> all = new ArrayDeque<>();
            for (String s : before) if (s != null && !s.trim().isEmpty()) all.addLast(s);
            all.addAll(lines);
            lines.clear();
            lines.addAll(all);
            while (lines.size() > keep) lines.removeFirst();
        }

        public synchronized List<String> lines() {
            return new ArrayList<>(lines);
        }

        public synchronized void clear() {
            lines.clear();
            lastEvent = "";
            lastWhy = "";
        }
    }

    /** Pure: a reason as it is kept: one line, at most 160 characters, any web address taken out. */
    public static String clean(String why) {
        String w = why == null ? "" : why.replace('\n', ' ').replace('\r', ' ').trim();
        w = w.replaceAll("(?i)\\b(?:https?|rtmp|rtsp|udp)://\\S+", "<address>");
        return w.length() > 160 ? w.substring(0, 160) : w;
    }

    /** Pure: the line for an event: its local time, show or hide, its reason. */
    public static String line(long at, String event, String why) {
        String t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(WHEN);
        return t + " " + event + " " + clean(why);
    }

    private static final Ring RING = new Ring(KEEP);
    private static File file;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "BoardLog");
        t.setDaemon(true);
        return t;
    });

    /** The file found (once): what it kept is read back, off the main thread. */
    private static synchronized void init(Context c) {
        if (file != null || c == null) return;
        File dir;
        try {
            dir = c.getApplicationContext().getFilesDir();
        } catch (RuntimeException e) {
            return;
        }
        if (dir == null) return;
        File f = new File(dir, FILE);
        file = f;
        IO.execute(() -> RING.older(read(f)));
    }

    /** The board shown, for why. */
    public static void show(Context c, String why) {
        note(c, "show", why);
    }

    /** The board hidden, for why. */
    public static void hide(Context c, String why) {
        note(c, "hide", why);
    }

    /** Another event of the board's (a notification let go because the board says it, say), for why. */
    public static void note(Context c, String event, String why) {
        init(c);
        long now = System.currentTimeMillis();
        if (!RING.add(now, event, why)) return;
        String line = line(now, event, why);
        try {
            android.util.Log.i(TAG, line);
        } catch (RuntimeException ignored) {
            // the tests' JVM: kept all the same
        }
        File f = file;
        if (f == null) return;
        List<String> all = RING.lines();
        try {
            IO.execute(() -> write(f, all));
        } catch (RuntimeException ignored) {
            // shutting down: the next one writes it
        }
    }

    /** The lines kept, oldest first (the diagnostics' page). */
    public static List<String> lines() {
        return RING.lines();
    }

    /** The last few, newest first, one a line, what the app's files kept read back first; "" for none. */
    public static String recent(Context c, int n) {
        File f;
        synchronized (BoardLog.class) {
            boolean fresh = file == null;
            init(c);
            f = fresh ? file : null;
        }
        // Asked before anything was noted since the app started: what the file kept, read now (a few lines).
        if (f != null) {
            try {
                IO.submit(() -> { }).get(2, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // what is there so far
            }
        }
        return recent(n);
    }

    /** The last few, newest first, one a line; "" for none. */
    public static String recent(int n) {
        List<String> l = RING.lines();
        StringBuilder b = new StringBuilder();
        for (int i = l.size() - 1, k = 0; i >= 0 && k < n; i--, k++) {
            if (b.length() > 0) b.append('\n');
            b.append(l.get(i));
        }
        return b.toString();
    }

    private static List<String> read(File f) {
        List<String> out = new ArrayList<>();
        if (!f.isFile()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) out.add(s);
        } catch (IOException | RuntimeException ignored) {
            // none kept
        }
        return out;
    }

    private static void write(File f, List<String> lines) {
        File tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (String s : lines) w.write(s + "\n");
        } catch (IOException | RuntimeException e) {
            return;
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
