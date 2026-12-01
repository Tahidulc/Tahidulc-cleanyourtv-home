package com.gathin.tvhomephone.captions;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Speech to words with the offline English model (VoskModel), on its own thread: the channel's sound in, what is being
 * said (partial) and what was said (line) out. Everything stays on the device.
 */
final class VoskEngine implements CaptionEngine {
    private final File modelDir;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BlockingQueue<short[]> queue = new ArrayBlockingQueue<>(60);
    private volatile boolean running;
    private Thread thread;
    /** Sound feed() had to drop (the queue was full), in samples: the model's times run behind by that much. */
    private volatile long dropped;

    VoskEngine(File modelDir) {
        this.modelDir = modelDir;
    }

    @Override public void start(Listener l) {
        running = true;
        thread = new Thread(() -> run(l), "captions-vosk");
        thread.setDaemon(true);
        thread.start();
    }

    @Override public void feed(short[] pcm, int n) {
        if (running && !queue.offer(n == pcm.length ? pcm : java.util.Arrays.copyOf(pcm, n))) dropped += n;
    }

    @Override public int partialLagMs() {
        return 350;
    }

    @Override public void stop() {
        running = false;
        queue.clear();
        if (thread != null) thread.interrupt();
    }

    private void run(Listener l) {
        Model model = null;
        Recognizer rec = null;
        try {
            model = new Model(modelDir.getAbsolutePath());
            rec = new Recognizer(model, (float) Pcm.RATE);
            rec.setWords(true);
            String shown = "";
            while (running) {
                short[] b = queue.poll(500, TimeUnit.MILLISECONDS);
                if (b == null) continue;
                if (rec.acceptWaveForm(b, b.length)) {
                    String json = rec.getResult();
                    String t = field(json, "text");
                    shown = "";
                    // When it was said, from the model's own word times (seconds into the sound it was given), moved on
                    // by the sound that never reached it.
                    double[] w = timing(json);
                    long skew = dropped * 1000 / Pcm.RATE;
                    long from = w == null ? -1 : Math.round(w[0] * 1000) + skew;
                    long to = w == null ? -1 : Math.round(w[1] * 1000) + skew;
                    boolean sure = w == null || w[2] >= 0.45 || t.split(" ").length > 3;
                    if (!t.isEmpty() && sure) main.post(() -> { if (running) l.line(t, from, to); });
                } else {
                    String p = field(rec.getPartialResult(), "partial");
                    if (!p.isEmpty() && !p.equals(shown)) {
                        shown = p;
                        main.post(() -> { if (running) l.partial(p); });
                    }
                }
            }
        } catch (InterruptedException e) {
            // stopped
        } catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
            if (running) main.post(() -> l.failed("The speech model couldn't start", false));
        } finally {
            if (rec != null) rec.close();
            if (model != null) model.close();
        }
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
