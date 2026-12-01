package com.gathin.tvhomephone.live;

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
import java.util.ArrayDeque;
import java.util.Locale;

/**
 * The phone's timing log, as Homefield TV's memory log: a line for each playlist update (Library: each step's time and
 * size) and each guide screen's pictures (ProgArt), kept for the last KEEP lines in the app's own external files folder
 * (Android/data/com.gathin.tvhomephone/files/perflog.txt; files/perflog.txt where there is none) and given to the
 * system's log (tag LiveTv). Durations, sizes and counts only: never an address, a login or a channel's name.
 *
 * <pre>
 *   2026-11-26 20:01 update total=6.2s usable=0.00s live=1.6s(get=1.4s/7.3MB group=0.2s store=0.1s n=25044) guide=...
 *   2026-11-26 20:05 pictures screen=32 at-once=20 found=0.40s sky=120 freeview=40 virgin=0 title=0 heads=0/0
 * </pre>
 */
public final class PerfLog {
    private PerfLog() {}

    static final int KEEP = 2000;
    private static final String NAME = "perflog.txt";
    /** The last line (the tests). */
    static volatile String last;

    /** A line written now, off the main thread (its time put first). */
    static void note(Context c, String line) {
        last = line;
        android.util.Log.i("LiveTv", line);
        if (c == null) return;
        Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        com.gathin.tvhomephone.App.io.execute(() -> {
            try {
                append(file(app), String.format(Locale.ROOT, "%1$tF %1$tR ", now) + line);
            } catch (IOException | RuntimeException ignored) {
                // not noted
            }
        });
    }

    static File file(Context app) {
        File dir = app.getExternalFilesDir(null);
        if (dir == null) dir = app.getFilesDir();
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, NAME);
    }

    /** A line added; past KEEP lines and a few, the oldest let go. */
    static synchronized void append(File f, String line) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true), StandardCharsets.UTF_8)) {
            w.write(line);
            w.write('\n');
        }
        if (f.length() < (long) (KEEP + 100) * 260) return;
        ArrayDeque<String> lines = new ArrayDeque<>(KEEP + 1);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                lines.addLast(l);
                if (lines.size() > KEEP) lines.removeFirst();
            }
        }
        if (lines.size() < KEEP) return;
        File tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (String l : lines) {
                w.write(l);
                w.write('\n');
            }
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }
}
