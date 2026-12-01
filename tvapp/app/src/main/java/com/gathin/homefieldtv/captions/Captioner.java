package com.gathin.homefieldtv.captions;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.ArrayList;
import java.util.List;

/**
 * Automatic subtitles from what is said on the channel, made on the device: the sound taken from the player (AudioTap),
 * cleaned (AudioClean), heard by the device's own on-device recogniser where it has one (Android 13 and later),
 * otherwise by the offline model once it is there (VoskModel); and the words made readable (CaptionText), set in lines
 * and pages (CaptionLines), told apart by speaker (VoiceFeatures, SpeakerTracker) and put on the screen at the time the
 * sound is heard (CaptionClock, CaptionTimeline), shifted by the family's timing. Words still being said show as they
 * come; what is kept is what the engine finished. Nothing heard leaves the device. Main thread, apart from the sound.
 */
public final class Captioner {
    /** What the screen is told: the words to show, a line about how it is going, and that the model is wanted. */
    public interface Screen {
        void words(CharSequence text);

        void notice(String words);

        /** No recogniser on the device and no model yet: ask the family before fetching it (VoskModel.SIZE_MB). */
        void needModel();

        /** How many letters fit on a line of the picture (the lines are set to it). */
        default int lineChars() {
            return CaptionLines.DEFAULT_CHARS;
        }

        /** Whether the family's look is yellow, which takes the first speaker's colour. */
        default boolean yellow() {
            return false;
        }
    }

    private static final String PREFS = "captions";
    /** A first word takes this long to say and be heard, before a partial shows it. */
    private static final long FIRST_WORD_MS = 500;
    /** Letters a second of speech, for a line the engine gave no times for. */
    private static final int SPEECH_CPS = 14;

    private final Context app;
    private final Screen screen;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CaptionClock clock = new CaptionClock();
    private final VoiceFeatures voice = new VoiceFeatures();
    private final VoiceFeatures.Log log = new VoiceFeatures.Log();
    private final SpeakerTracker speakers = new SpeakerTracker();
    private final CaptionTimeline timeline = new CaptionTimeline();
    private final Runnable tick = this::render;
    private CaptionEngine engine;
    private AudioTap tap;
    private AudioClean clean;
    /** Where the engine's own time starts on the clock (ms). */
    private long engineBase;
    /** The words being said now: when they began, when they last changed (ms on the clock), what they are. */
    private long uStart = -1, uChange = -1;
    private String uText = "";
    /** The last finished line's end (ms on the clock) and its speaker. */
    private long lastEnd = -1;
    private int lastSpeaker = -1;
    /** How long after being said the engine gives words (ms), as measured from lines it times. */
    private long lagMs = 600;

    public Captioner(Context c, Screen screen) {
        app = c.getApplicationContext();
        this.screen = screen;
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Whether the device's own recogniser does it here (Android 13 and later, on the device, and it hasn't failed). */
    public static boolean deviceListens(Context c) {
        Context app = c.getApplicationContext();
        return android.os.Build.VERSION.SDK_INT >= 33
                && !app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("own_failed", false)
                && OnDeviceEngine.available(app);
    }

    /** Whether listening can start now without asking: the device's own recogniser, or the offline model is here. */
    public static boolean canListen(Context c) {
        return deviceListens(c) || VoskModel.ready(c.getApplicationContext());
    }

    public boolean running() {
        return engine != null;
    }

    /** How late the words have been against the sound heard, smoothed (ms), for what is shown about it. */
    public long lateMs() {
        return clock.lateMs();
    }

    /** Listening starts on this player's sound (the engine the device can do); needModel() when there is none yet. */
    public void start(AudioTap from) {
        stop();
        tap = from;
        CaptionEngine e;
        boolean own = false;
        if (android.os.Build.VERSION.SDK_INT >= 33 && deviceListens(app)) {
            e = new OnDeviceEngine(app);
            own = true;
        } else if (VoskModel.ready(app)) {
            e = new VoskEngine(VoskModel.dir(app));
        } else {
            screen.needModel();
            return;
        }
        engine = e;
        boolean deviceOwn = own;
        lagMs = e.partialLagMs();
        engineBase = clock.posMs();
        clean = new AudioClean(null);
        e.start(new CaptionEngine.Listener() {
            @Override public void partial(String words) {
                if (engine != e) return;
                said(words);
            }

            @Override public void line(String words, long startMs, long endMs) {
                if (engine != e) return;
                finished(words, startMs < 0 ? -1 : engineBase + startMs, endMs < 0 ? -1 : engineBase + endMs);
            }

            @Override public void failed(String why, boolean tryOther) {
                if (engine != e) return;
                stop();
                if (tryOther && deviceOwn) {
                    // The device's own can't do it here: the offline model from now on.
                    prefs().edit().putBoolean("own_failed", true).apply();
                    if (tap != null) start(tap);
                } else {
                    screen.notice(why);
                }
            }
        });
        AudioClean c = clean;
        from.listen((pcm, n) -> heard(c, e, pcm, n));
    }

    /** The sound, on the audio thread: cleaned, its clock moved on, its voice noted, and on to the engine. */
    private void heard(AudioClean c, CaptionEngine e, short[] pcm, int n) {
        long wall = SystemClock.elapsedRealtime();
        c.process(pcm, n);
        log.add(voice.push(pcm, n));
        clock.fed(n, wall);
        e.feed(pcm, n);
    }

    /** Listening stops (the words on screen stay until their time is up). */
    public void stop() {
        if (tap != null) tap.listen(null);
        if (engine != null) engine.stop();
        engine = null;
        timeline.clearPartial();
        uStart = uChange = -1;
        uText = "";
        render();
    }

    /** Another channel: what was said on the last one goes, and so do its speakers. */
    public void clear() {
        timeline.clear();
        speakers.clear();
        log.clear();
        uStart = uChange = -1;
        uText = "";
        lastEnd = -1;
        lastSpeaker = -1;
        main.removeCallbacks(tick);
        screen.words("");
    }

    // ---- what the engine says ---------------------------------------------------------------------------------

    private boolean colours() {
        return CaptionPrefs.speakerColours(app);
    }

    private long offset() {
        return CaptionPrefs.timingMs(app);
    }

    private VoiceFeatures.Mean voiceOf(long fromMs, long toMs) {
        return log.mean(fromMs / 100, toMs / 100);
    }

    /** Words still being said: shown (not kept) from when they are heard, in the likely speaker's colour. */
    private void said(String words) {
        String t = CaptionText.tidy(words);
        if (t.isEmpty() || t.equals(uText)) return;
        long pos = clock.posMs();
        if (uStart < 0) uStart = Math.max(lastEnd < 0 ? 0 : lastEnd, pos - FIRST_WORD_MS - lagMs);
        uChange = pos;
        uText = t;
        int who = colours() ? speakers.peek(voiceOf(uStart, pos), gapBefore(uStart)) : 0;
        List<String> ls = CaptionLines.lines(CaptionText.finish(t), screen.lineChars());
        List<CaptionTimeline.Line> out = new ArrayList<>();
        for (int i = Math.max(0, ls.size() - CaptionLines.MAX_LINES); i < ls.size(); i++) out.add(new CaptionTimeline.Line(ls.get(i), who));
        // The words are heard from the sound they cover, a moment before the engine showed them.
        timeline.partial(out, clock.wallFor(pos - lagMs) + offset());
        render();
    }

    private long gapBefore(long startMs) {
        return lastEnd < 0 ? 0 : Math.max(0, startMs - lastEnd);
    }

    /** What was said, finished (and when, on the clock, if the engine knows): kept, and put in pages at their times. */
    private void finished(String words, long from, long to) {
        long pos = clock.posMs();
        long first = uStart, change = uChange;
        uStart = uChange = -1;
        uText = "";
        timeline.clearPartial();
        if (!CaptionText.worthShowing(words)) {
            render();
            return;
        }
        String t = CaptionText.finish(words);
        long start, end;
        if (from >= 0 && to > from) {
            start = from;
            end = to;
            // The engine's own times show how long it takes to give words: the partial's lag follows.
            lagMs = Math.max(100, Math.min(3_000, Math.round(lagMs * 0.7 + 0.3 * Math.max(0, pos - to))));
        } else {
            long speech = Math.max(800, t.length() * 1000L / SPEECH_CPS);
            start = first >= 0 ? first : pos - lagMs - speech;
            end = change >= 0 ? Math.max(change - lagMs, start + 800) : pos - lagMs;
            end = Math.max(end, start + Math.min(speech, 6_000));
        }
        if (lastEnd >= 0 && start < lastEnd && end - lastEnd >= 400) start = lastEnd;
        if (end <= start) end = start + 800;
        boolean on = colours();
        int who = on ? speakers.assign(voiceOf(start, end), gapBefore(start)) : 0;
        boolean dash = on && lastSpeaker >= 0 && who != lastSpeaker;
        lastEnd = end;
        lastSpeaker = who;

        List<String[]> pages = CaptionLines.pages(t, screen.lineChars());
        int total = 0;
        for (String[] p : pages) total += CaptionLines.letters(p);
        long off = offset();
        clock.shown(start, SystemClock.elapsedRealtime());
        int done = 0;
        for (int i = 0; i < pages.size(); i++) {
            String[] p = pages.get(i);
            long at = start + (end - start) * done / Math.max(1, total);
            done += CaptionLines.letters(p) + 1;
            List<CaptionTimeline.Line> ls = new ArrayList<>();
            for (int k = 0; k < p.length; k++) ls.add(new CaptionTimeline.Line(dash && i == 0 && k == 0 ? "- " + p[k] : p[k], who));
            timeline.add(ls, clock.wallFor(at) + off);
        }
        render();
    }

    // ---- the screen ----------------------------------------------------------------------------------------------

    private void render() {
        main.removeCallbacks(tick);
        long now = SystemClock.elapsedRealtime();
        CaptionTimeline.Frame f = timeline.at(now);
        screen.words(paint(f));
        long next = timeline.nextChange(now);
        if (next >= 0) main.postDelayed(tick, Math.max(16, next - now));
    }

    /** The frame as words for the screen: a line to a row, each speaker's in their colour (the first in the look's own). */
    private CharSequence paint(CaptionTimeline.Frame f) {
        if (f.isEmpty()) return "";
        boolean on = colours();
        boolean yellow = screen.yellow();
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (CaptionTimeline.Line l : f.lines) {
            if (b.length() > 0) b.append('\n');
            int at = b.length();
            b.append(l.text);
            if (on && l.speaker > 0) {
                b.setSpan(new ForegroundColorSpan(SpeakerColours.colour(l.speaker, yellow)), at, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return b;
    }
}
