package com.gathin.tvhome;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * A JSON file read once and kept until it changes: the theme's config.json, which some 200 places read a switch from
 * (Config.themeFlag and its kin), several on each key press on Home (the dock's tuck, a tile's preview) and a dozen as
 * Home starts. Each of them read the whole file from the TV's shared storage and parsed it again, on the main thread.
 *
 * <p>Now a file is parsed once, and again only when its length or time changes; within RECHECK_MS of the last look not
 * even that is asked (a look on the shared storage is itself a trip through the TV's file service). A file written in
 * the last FRESH_MS is read again at every look, as two writes in the same second can leave the same time and length.
 * The parsed object is shared by every caller: it is only read, never changed (Config's readers take values
 * from it with opt and get).
 * Plain Java: the clock is given, so the tests need no Android.
 */
final class JsonFile {
    /** How long a look at the file is trusted without asking the storage again. */
    static final long RECHECK_MS = 1_000L;
    /** A file this young is read again at every look (its time may not tell two writes in one second apart). */
    static final long FRESH_MS = 2_000L;
    /** A bigger file is not read (as before: a theme's config.json is a few kilobytes). */
    static final long MAX_BYTES = 64 * 1024;

    /** Why a file gave no JSON, for the caller's log (null when it did, or when there was no file). */
    interface Problem {
        void note(File file, String why);
    }

    private static final class Entry {
        long length, modified, lookedAt;
        JSONObject json;
    }

    private static final Map<String, Entry> FILES = new HashMap<>();
    private static long parses;

    private JsonFile() { }

    /** The file's JSON, or null when it is missing, too big or not JSON; nowMs is a steady clock (uptime). */
    static JSONObject read(File file, long nowMs, Problem problem) {
        if (file == null) return null;
        String key = file.getPath();
        synchronized (FILES) {
            Entry e = FILES.get(key);
            if (e != null && nowMs - e.lookedAt >= 0 && nowMs - e.lookedAt < RECHECK_MS) return e.json;
        }
        boolean isFile = file.isFile();
        long length = isFile ? file.length() : -1, modified = isFile ? file.lastModified() : -1;
        boolean young = isFile && Math.abs(System.currentTimeMillis() - modified) < FRESH_MS;
        synchronized (FILES) {
            Entry e = FILES.get(key);
            if (e != null && !young && e.length == length && e.modified == modified) {
                e.lookedAt = nowMs;
                return e.json;
            }
        }
        JSONObject json = null;
        if (isFile) {
            if (length > MAX_BYTES) {
                if (problem != null) problem.note(file, "larger than 64 KB");
            } else {
                json = parse(file, problem);
            }
        }
        synchronized (FILES) {
            Entry e = new Entry();
            e.length = length;
            e.modified = modified;
            e.lookedAt = young ? Long.MIN_VALUE / 2 : nowMs;
            e.json = json;
            FILES.put(key, e);
        }
        return json;
    }

    /** Everything forgotten: the next read of each file reads it again. */
    static void forget() {
        synchronized (FILES) {
            FILES.clear();
        }
    }

    /** How many times a file was parsed since the start (the tests, and the timing line's check). */
    static long parses() {
        synchronized (FILES) {
            return parses;
        }
    }

    private static JSONObject parse(File file, Problem problem) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(MAX_BYTES, Math.max(0, file.length()))];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            String text = new String(buf, 0, n, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == 0xFEFF) text = text.substring(1);   // Windows editors add a BOM
            synchronized (FILES) {
                parses++;
            }
            return new JSONObject(text);
        } catch (Exception e) {
            if (problem != null) problem.note(file, e.getMessage());
            return null;
        }
    }
}
