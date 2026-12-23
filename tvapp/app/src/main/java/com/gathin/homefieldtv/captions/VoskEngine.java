package com.gathin.homefieldtv.captions;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Speech to words with the offline English model (VoskModel, one in memory for the app), on its own thread: the
 * channel's sound in, what is being said (partial) and what was said (line) out, each word with when it was said, in
 * the sound as it was fed. Everything stays on the device.
 */
final class VoskEngine implements CaptionEngine {
    /** A piece of sound, where it began in everything fed, and which run of the sound it belongs to. */
    private static final class Piece {
        final short[] pcm;
        final long index;
        final int run;

        Piece(short[] pcm, long index, int run) {
            this.pcm = pcm;
            this.index = index;
            this.run = run;
        }
    }

    /** What the model made of something: the words, and when each began and ended (ms; null when it didn't say). */
    static final class Words {
        String text = "";
        long[] starts, ends;
        double conf = 1;
    }

    /**
     * The recogniser's thread (Linux nice): it has to keep up with the sound, a second's work every second, so it goes
     * before the app's own loading and tidying (0: a playlist refresh, the guide, the garbage collector), and after
     * what the picture and the sound need (the screen's threads at -10 and below, the sound's at -16). Put after the
     * app's loading instead (5), it fell 14 s behind while playlists refreshed and the look-ahead gave up.
     */
    static final int PRIORITY = -2;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BlockingQueue<Piece> queue = new ArrayBlockingQueue<>(60);
    private volatile boolean running;
    /** Raised by reset(): sound from an earlier run is skipped, and so is anything said about it. */
    private volatile int run;
    private volatile long fed;
    private volatile float load;
    private Thread thread;

    VoskEngine(Context c) {
        app = c.getApplicationContext();
    }

    @Override public void start(Listener l) {
        running = true;
        thread = new Thread(() -> run(l), "captions-vosk");
        thread.setDaemon(true);
        thread.start();
    }

    @Override public boolean feed(short[] pcm, int n) {
        long at = fed;
        fed = at + n;
        return running && queue.offer(new Piece(n == pcm.length ? pcm : java.util.Arrays.copyOf(pcm, n), at, run));
    }

    @Override public boolean room(long waitMs) {
        long until = System.nanoTime() + waitMs * 1_000_000L;
        while (running && queue.remainingCapacity() == 0) {
            if (System.nanoTime() >= until) return false;
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return running;
    }

    @Override public void reset() {
        run++;
        queue.clear();
    }

    @Override public int partialLagMs() {
        return 350;
    }

    @Override public boolean plain() {
        return true;
    }

    @Override public float load() {
        return load;
    }

    @Override public String name() {
        return "vosk";
    }

    @Override public void stop() {
        running = false;
        queue.clear();
        if (thread != null) thread.interrupt();
    }

    private void run(Listener l) {
        boolean held = false;
        Recognizer rec = null;
        try {
            // After the picture's and the sound's threads, before the app's loading (PRIORITY).
            android.os.Process.setThreadPriority(PRIORITY);
        } catch (RuntimeException | LinkageError ignored) {
            // as it is, then
        }
        try {
            Model model = VoskModel.use(app);
            held = true;
            rec = new Recognizer(model, (float) Pcm.RATE);
            rec.setWords(true);
            rec.setPartialWords(true);
            String shown = "";
            long accepted = 0;
            int mine = run, since = 0;
            while (running) {
                Piece b = queue.poll(500, TimeUnit.MILLISECONDS);
                if (b == null) continue;
                if (b.run != run) continue;
                if (b.run != mine) {
                    // The first sound after a reset: what the model was in the middle of is dropped.
                    rec.reset();
                    mine = b.run;
                    shown = "";
                    since = 0;
                }
                // The model's times count the sound it was given; what never reached it moves them on.
                long skewMs = (b.index - accepted) * 1000 / Pcm.RATE;
                long heardMs = (b.index + b.pcm.length) * 1000 / Pcm.RATE;
                long t0 = System.nanoTime();
                boolean ended = rec.acceptWaveForm(b.pcm, b.pcm.length);
                accepted += b.pcm.length;
                int r = mine;
                if (ended) {
                    Words w = words(rec.getResult(), "result", "text", skewMs, heardMs);
                    shown = "";
                    since = 0;
                    // A short line it is hardly sure of is music or a crowd: told as nothing, so what showed of it goes.
                    boolean sure = w.starts == null || w.conf >= 0.45 || w.text.split(" ").length > 3;
                    if (!sure) w = new Words();
                    Words out = w;
                    main.post(() -> { if (running && r == run) l.line(out.text, out.starts, out.ends, heardMs); });
                } else if (++since >= (queue.size() > 6 ? 5 : 2)) {
                    // What is being said, a few times a second (less often while catching up: it costs to ask).
                    since = 0;
                    Words w = words(rec.getPartialResult(), "partial_result", "partial", skewMs, heardMs);
                    if (!w.text.isEmpty() && !w.text.equals(shown)) {
                        shown = w.text;
                        main.post(() -> { if (running && r == run) l.partial(w.text, w.starts, w.ends, heardMs); });
                    }
                }
                float took = (System.nanoTime() - t0) / 1e9f / (b.pcm.length / (float) Pcm.RATE);
                load = load == 0 ? took : load + (took - load) * 0.05f;
            }
        } catch (InterruptedException e) {
            // stopped
        } catch (IOException | RuntimeException | LinkageError e) {
            if (running) main.post(() -> l.failed("The speech model couldn't start", false));
        } finally {
            if (rec != null) {
                try {
                    rec.close();
                } catch (RuntimeException ignored) {
                    // gone already
                }
            }
            if (held) VoskModel.done();
        }
    }

    /**
     * Pure: Vosk's answer read: the words (its text field), and from its word list when each was said, in ms of the
     * sound fed (the model's seconds moved on by skewMs). Times that can't be right (after the sound it had heard, or
     * long before it, or not one for every word) are left out: the words then stand without them.
     */
    static Words words(String json, String listKey, String textKey, long skewMs, long heardMs) {
        Words w = new Words();
        try {
            JSONObject o = new JSONObject(json);
            w.text = o.optString(textKey, "").trim();
            JSONArray a = o.optJSONArray(listKey);
            if (a == null || a.length() == 0 || w.text.isEmpty()) return w;
            int n = a.length();
            if (w.text.split(" ").length != n) return w;
            long[] s = new long[n], e = new long[n];
            double conf = 0;
            long last = Long.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                JSONObject x = a.getJSONObject(i);
                s[i] = Math.round(x.getDouble("start") * 1000) + skewMs;
                e[i] = Math.round(x.getDouble("end") * 1000) + skewMs;
                conf += x.optDouble("conf", 1);
                if (s[i] < last || e[i] < s[i] || s[i] > heardMs + 500 || s[i] < heardMs - 120_000) return w;
                last = s[i];
            }
            w.starts = s;
            w.ends = e;
            w.conf = conf / n;
        } catch (JSONException | NullPointerException e) {
            w.starts = w.ends = null;
        }
        return w;
    }

    /**
     * Pure: when a line was said, from Vosk's word list: {start, end, mean confidence} (seconds, 0..1), or null when it
     * has none.
     */
    static double[] timing(String json) {
        try {
            JSONArray a = new JSONObject(json).optJSONArray("result");
            if (a == null || a.length() == 0) return null;
            double conf = 0;
            for (int i = 0; i < a.length(); i++) conf += a.getJSONObject(i).optDouble("conf", 1);
            return new double[]{a.getJSONObject(0).getDouble("start"), a.getJSONObject(a.length() - 1).getDouble("end"),
                    conf / a.length()};
        } catch (JSONException | NullPointerException e) {
            return null;
        }
    }

    /** Pure: one field of Vosk's answer ({"text": "..."} or {"partial": "..."}), "" when it isn't there. */
    static String field(String json, String key) {
        try {
            return new JSONObject(json).optString(key, "").trim();
        } catch (JSONException | NullPointerException e) {
            return "";
        }
    }
}
