package com.gathin.tvhomephone.captions;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.annotation.RequiresApi;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The phone's own speech recognition, on the phone (Android 13 and later, where the phone has it on the device), given
 * the channel's sound instead of the microphone (EXTRA_AUDIO_SOURCE, a pipe) for one long session in segments. Nothing
 * leaves the phone: it is the on-device recogniser only, never the online one.
 */
@RequiresApi(33)
final class OnDeviceEngine implements CaptionEngine {
    /** Whether this phone can do it: on-device recognition there (the caller has checked for Android 13). */
    static boolean available(Context c) {
        try {
            return SpeechRecognizer.isOnDeviceRecognitionAvailable(c);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BlockingQueue<short[]> queue = new ArrayBlockingQueue<>(40);
    private volatile boolean running;
    private volatile OutputStream sink;
    private SpeechRecognizer rec;
    private ParcelFileDescriptor[] pipe;
    private Listener listener;
    private Thread writer;
    /** Sessions that ended badly one after another (reset by words heard), and when this one began. */
    private int troubles;
    private long startedAt;
    /** Which session is the one now: what an earlier one still says is not passed on. */
    private int session;
    /** Sound fed, and sound written into the recogniser's pipe (samples); whether the pipe was full at the last write. */
    private volatile long fed, written;
    private volatile boolean pipeFull;
    /** The pipe holds this much sound when it is full (64 KB of 16-bit 16 kHz). */
    private static final long PIPE_SAMPLES = 32 * 1024;

    OnDeviceEngine(Context c) {
        app = c.getApplicationContext();
    }

    @Override public void start(Listener l) {
        listener = l;
        running = true;
        writer = new Thread(this::write, "captions-pipe");
        writer.setDaemon(true);
        writer.start();
        main.post(this::begin);
    }

    @Override public boolean feed(short[] pcm, int n) {
        fed += n;
        return running && queue.offer(n == pcm.length ? pcm : java.util.Arrays.copyOf(pcm, n));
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

    /** What it was hearing is dropped: the session is ended and another begun, with none of the sound still waiting. */
    @Override public void reset() {
        queue.clear();
        main.post(() -> {
            if (!running) return;
            main.removeCallbacksAndMessages(null);
            written = fed;
            begin();
        });
    }

    @Override public boolean plain() {
        return false;
    }

    @Override public float load() {
        return 0;
    }

    @Override public String name() {
        return "device";
    }

    /**
     * How much of the sound the recogniser has taken, as near as can be told (ms): what was written into its pipe, less
     * what the pipe holds when it is full (it reads no faster than it listens, then).
     */
    private long heardMs() {
        long s = written - (pipeFull ? PIPE_SAMPLES : 0);
        return Math.max(0, s) * 1000 / Pcm.RATE;
    }

    @Override public void stop() {
        running = false;
        main.removeCallbacksAndMessages(null);
        main.post(this::end);
        if (writer != null) writer.interrupt();
        queue.clear();
    }

    private void write() {
        while (running) {
            short[] b;
            try {
                b = queue.poll(500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return;
            }
            OutputStream o = sink;
            if (b == null) continue;
            if (o == null) {
                // Between sessions: this piece is heard by no one, but it was fed.
                written += b.length;
                continue;
            }
            try {
                long t0 = System.nanoTime();
                o.write(Pcm.bytes(b, b.length));
                // A write that had to wait: the pipe was full, the recogniser behind by all it holds.
                pipeFull = System.nanoTime() - t0 > 20_000_000L;
            } catch (IOException ignored) {
                // the session ended while this was on its way: the next one takes the rest
            }
            written += b.length;
        }
    }

    private void begin() {
        if (!running) return;
        end();
        int mine = ++session;
        try {
            pipe = ParcelFileDescriptor.createPipe();
            rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(app);
        } catch (IOException | RuntimeException e) {
            fail("The phone's speech recognition isn't there", true);
            return;
        }
        rec.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { }

            @Override public void onBeginningOfSpeech() { }

            @Override public void onRmsChanged(float v) { }

            @Override public void onBufferReceived(byte[] b) { }

            @Override public void onEndOfSpeech() { }

            @Override public void onError(int error) {
                if (!running || mine != session) return;
                switch (error) {
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                    case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                    case SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT:
                        fail("The phone's own speech recognition can't do this", true);
                        return;
                    case SpeechRecognizer.ERROR_NO_MATCH:
                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                        // Nothing said for a while (music, a quiet scene): listen again, no harm done.
                        main.postDelayed(OnDeviceEngine.this::begin, 300);
                        return;
                    default:
                        again();
                }
            }

            @Override public void onResults(Bundle b) {
                if (!running || mine != session) return;
                said(first(b), sure(b));
                again();
            }

            @Override public void onPartialResults(Bundle b) {
                if (!running || mine != session) return;
                String t = first(b);
                if (!t.isEmpty() && listener != null) listener.partial(t, null, null, heardMs());
            }

            @Override public void onSegmentResults(Bundle b) {
                if (!running || mine != session) return;
                said(first(b), sure(b));
            }

            @Override public void onEndOfSegmentedSession() {
                if (!running || mine != session) return;
                again();
            }

            @Override public void onEvent(int type, Bundle b) { }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Pcm.RATE)
                .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY);
        sink = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]);
        pipeFull = false;
        startedAt = android.os.SystemClock.elapsedRealtime();
        try {
            rec.startListening(i);
        } catch (RuntimeException e) {
            fail("The phone's speech recognition didn't start", true);
        }
    }

    @Override public int partialLagMs() {
        return 600;
    }

    /** A finished line; one it isn't sure of (music, a crowd) is told as nothing, so what showed of it goes. */
    private void said(String t, boolean sure) {
        if (!t.isEmpty()) troubles = 0;
        if (listener != null) listener.line(sure ? t : "", null, null, heardMs());
    }

    /** The session ended: another, sooner the first times, later after more (one that lasted counts for nothing). */
    private void again() {
        if (!running) return;
        if (android.os.SystemClock.elapsedRealtime() - startedAt > 20_000) troubles = 0;
        if (++troubles > 6) {
            fail("The phone's speech recognition keeps stopping", true);
            return;
        }
        main.postDelayed(this::begin, Math.min(5_000, 250L * troubles * troubles));
    }

    private void fail(String why, boolean tryOther) {
        end();
        running = false;
        if (listener != null) listener.failed(why, tryOther);
    }

    private void end() {
        OutputStream o = sink;
        sink = null;
        if (o != null) {
            try {
                o.close();
            } catch (IOException ignored) {
                // closed
            }
        }
        if (pipe != null) {
            try {
                pipe[0].close();
            } catch (IOException ignored) {
                // closed
            }
            pipe = null;
        }
        if (rec != null) {
            try {
                rec.cancel();
                rec.destroy();
            } catch (RuntimeException ignored) {
                // gone already
            }
            rec = null;
        }
    }

    /** Whether the recogniser stands by what it heard: a short line it is hardly sure of is music or a crowd. */
    static boolean sure(Bundle b) {
        if (b == null) return true;
        float[] c = b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (c == null || c.length == 0 || r == null || r.isEmpty() || r.get(0) == null) return true;
        return c[0] >= 0.2f || r.get(0).trim().split("\\s+").length > 3;
    }

    private static String first(Bundle b) {
        if (b == null) return "";
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r == null || r.isEmpty() || r.get(0) == null ? "" : r.get(0).trim();
    }
}
