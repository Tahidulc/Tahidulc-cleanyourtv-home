package com.gathin.homefieldtv.captions;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;

import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Automatic subtitles from what is said on the channel, made on the device: heard by the device's own on-device
 * recogniser where it has one (Android 13 and later), otherwise by the offline model once it is there (VoskModel); the
 * words made readable (CaptionText), set in lines (CaptionFlow), told apart by speaker (VoiceFeatures, SpeakerTracker)
 * and put on the screen when their sound is heard (CaptionTimeline), shifted by the family's timing.
 *
 * <p>The sound comes one of two ways. Read ahead of the picture, from what the player has loaded but not yet played
 * (AudioTee, AheadFeed): the words are then known seconds before they are heard and wait for their moment on the
 * player's own clock. Or, where that can't be (no decoder beside the player's, too little loaded ahead, any trouble),
 * taken as it goes to the speaker (AudioTap), as it always was: the words then follow the sound by the recogniser's
 * lag. Listening always starts at the speaker and is handed to the look-ahead once that is ready; any failure hands it
 * back, for the rest of that stream. A jump in the programme or another stream drops everything in flight: words of
 * what was playing before never show. Nothing heard leaves the device. Main thread, apart from the sound.
 */
@OptIn(markerClass = UnstableApi.class)
public final class Captioner implements CaptionFlow.Host, AheadFeed.Host {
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

    /** The player, as the look-ahead needs to know it. Asked on the main thread only. */
    public interface Deck {
        /** Where the player is, on its stream's own time (the time its samples carry; ms), or Long.MIN_VALUE. */
        long positionMs();

        boolean playing();

        float speed();

        /** The format of the sound being played (null: none yet). */
        @Nullable Format audioFormat();

        /** How much later than the player's place says the sound is heard (the family's sound delay; ms). */
        long soundDelayMs();
    }

    private static final String PREFS = "captions";
    private static final String TAG = "HomefieldTv";
    private static final int SINK = 0, AHEAD = 1;
    /**
     * Handed over this soon after starting, the look-ahead begins this far back: far enough for the recogniser to find
     * its feet in the sentence being said, near enough that it has little to catch up before its words are on time
     * (a second back, a TV's recogniser took ten seconds and more to get ahead of the picture).
     */
    static final long FRESH_MS = 1_500, START_BACK_MS = 300;
    private static final long SAMPLE_MS = 200, LOG_MS = 30_000;
    /**
     * The look-ahead stopped because the recogniser fell behind (the device busy: playlists refreshing as the app
     * starts): tried again this long after, this many times a stream, rather than given up until the next channel.
     */
    static final long SLOW_RETRY_MS = 30_000;
    static final int SLOW_RETRIES = 3;

    private final Context app;
    private final Screen screen;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CaptionClock clock = new CaptionClock();
    private final VoiceFeatures voice = new VoiceFeatures();
    private final SpeakerTracker speakers = new SpeakerTracker();
    private final CaptionTimeline timeline = new CaptionTimeline();
    private final CaptionFlow flow = new CaptionFlow(timeline, this);
    private final FeedLog feedLog = new FeedLog();
    private final Playhead playhead = new Playhead();
    private final Runnable tick = this::render, sampler = this::sample, retryAhead = this::aheadAgain;
    /** How many times the look-ahead was tried again on this stream after falling behind. */
    private int slowTries;
    /** Held while the sound is counted and given on, and while it changes hands; never while anything waits. */
    private final ReentrantLock lock = new ReentrantLock();
    private volatile CaptionEngine engine;
    private AudioTap tap;
    private AudioClean clean;
    private LagMeter lag = new LagMeter(500);
    /** Which way the sound comes; how much of it the recogniser was given, and how much since it last started afresh. */
    private volatile int path = SINK;
    private volatile long samples;
    private long sinceReset;
    /** The speaker's way stays quiet until then (wall ms): the recogniser has already heard that far, read ahead. */
    private volatile long muteUntil;
    private Deck deck;
    private AudioTee tee;
    private AheadFeed ahead;
    /** The look-ahead failed on this stream: not tried again until another. */
    private boolean aheadOff;
    private volatile Format played;
    private volatile long delayMs;
    /** For the lag: whether words are being said, and the newest word's start as last seen. */
    private boolean talking;
    private long newestWord = Long.MIN_VALUE;
    /** How long before it is heard a word is known (ms, smoothed; negative: after). */
    private double lead;
    private boolean leadKnown;
    private long loggedAt;
    private String shownKey = "";
    /** Who makes the look-ahead's decoders (the tests make their own). */
    AheadDecoder.Maker decoders = AheadDecoder.DEVICE;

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

    /** How late the words have come on against the sound heard, smoothed (ms), for what is shown about it. */
    public long lateMs() {
        return timeline.lateMs();
    }

    /** Who to ask about the player (null: no one; the sound is then only ever taken at the speaker). */
    public void deck(Deck d) {
        deck = d;
    }

    /**
     * Another stream in the player (another channel, or the same one prepared again), with the tee its sound is
     * copied through as it loads (null: none). Everything of the stream before is dropped.
     */
    public void source(@Nullable AudioTee t) {
        tee = t;
        aheadOff = false;
        slowTries = 0;
        playhead.clear();
        speakers.clear();
        afresh();
    }

    /**
     * What will be wanted soon made ready: the offline model read into memory, off the main thread, so listening
     * starts at once when it is asked for.
     */
    public void warm() {
        if (engine == null && !deviceListens(app) && VoskModel.ready(app)) VoskModel.warm(app);
    }

    /** Automatic subtitles are no longer wanted: what was kept ready for them is let go. */
    public void release() {
        if (engine == null) VoskModel.trim();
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
            e = new VoskEngine(app);
        } else {
            screen.needModel();
            return;
        }
        begin(from, e, own);
    }

    /** Listening with this recogniser (the tests bring their own). */
    void begin(AudioTap from, CaptionEngine e, boolean deviceOwn) {
        tap = from;
        lag = new LagMeter(e.partialLagMs());
        lock.lock();
        try {
            engine = e;
            path = SINK;
            samples = 0;
            sinceReset = 0;
            muteUntil = 0;
            clock.restart(0);
            feedLog.clear();
        } finally {
            lock.unlock();
        }
        speakers.restart();
        flow.clear();
        timeline.clear();
        talking = false;
        newestWord = Long.MIN_VALUE;
        leadKnown = false;
        loggedAt = SystemClock.elapsedRealtime();
        clean = new AudioClean(null);
        e.start(new CaptionEngine.Listener() {
            @Override public void partial(String words, long[] starts, long[] ends, long heardMs) {
                if (engine != e) return;
                said(e, words, starts, ends, heardMs, false);
            }

            @Override public void line(String words, long[] starts, long[] ends, long heardMs) {
                if (engine != e) return;
                said(e, words, starts, ends, heardMs, true);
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
        from.listen((pcm, n) -> heard(e, pcm, n));
        sample();
        startAhead();
    }

    /** Listening stops (the words on screen stay until their time is up). */
    public void stop() {
        if (tap != null) tap.listen(null);
        stopAhead();
        main.removeCallbacks(sampler);
        CaptionEngine e;
        lock.lock();
        try {
            e = engine;
            engine = null;
            toSpeakerClock();
        } finally {
            lock.unlock();
        }
        if (e != null) e.stop();
        flow.clear();
        timeline.dropWaiting();
        render();
    }

    /** Another channel: what was said on the last one goes, and so do its speakers. */
    public void clear() {
        speakers.clear();
        playhead.clear();
        afresh();
        main.removeCallbacks(tick);
        shownKey = "";
        screen.words("");
    }

    /** Everything in flight dropped: the recogniser starts afresh at the speaker, and the look-ahead is sought again. */
    private void afresh() {
        stopAhead();
        CaptionEngine e;
        lock.lock();
        try {
            e = engine;
            path = SINK;
            muteUntil = 0;
            sinceReset = 0;
            clock.restart(samples);
            feedLog.clear();
            if (e != null) e.reset();
        } finally {
            lock.unlock();
        }
        flow.clear();
        timeline.clear();
        talking = false;
        newestWord = Long.MIN_VALUE;
        if (e == null) return;
        startAhead();
        render();
    }

    // ---- the sound ------------------------------------------------------------------------------------------------

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    private long fedMs() {
        return samples * 1000 / Pcm.RATE;
    }

    /** A piece of sound for the recogniser, whichever way it came (the lock held): cleaned, its voice noted, counted. */
    private void take(CaptionEngine e, short[] pcm, int n) {
        clean.process(pcm, n);
        speakers.push(voice.push(pcm, n));
        samples += n;
        sinceReset += n;
        e.feed(pcm, n);
    }

    /** The sound on its way to the speaker, on the audio thread: never kept waiting. */
    private void heard(CaptionEngine e, short[] pcm, int n) {
        if (path != SINK || engine != e) return;
        long wall = now();
        if (wall < muteUntil || !lock.tryLock()) return;
        try {
            if (path != SINK || engine != e) return;
            take(e, pcm, n);
            clock.fed(n, wall);
        } finally {
            lock.unlock();
        }
    }

    private void startAhead() {
        stopAhead();
        AudioTee t = tee;
        if (engine == null || deck == null || t == null || aheadOff || !t.armed() || t.dead()) return;
        ahead = new AheadFeed(t, this, decoders);
        ahead.start();
    }

    /** Pure: whether a look-ahead that stopped for this reason is tried again on the same stream, after a wait. */
    static boolean retrySlow(String why, int tries) {
        return AheadFeed.SLOW.equals(why) && tries < SLOW_RETRIES;
    }

    private void aheadAgain() {
        if (engine != null && ahead == null && path != AHEAD && !aheadOff) startAhead();
    }

    private void stopAhead() {
        main.removeCallbacks(retryAhead);
        AheadFeed f = ahead;
        ahead = null;
        if (f != null) f.stop();
    }

    /** The stream time of the sound heard now (µs), for the look-ahead's thread. */
    @Override public long heardUs() {
        long p = playhead.at(now());
        return p == Long.MIN_VALUE ? Long.MIN_VALUE : (p - delayMs) * 1000L;
    }

    @Override public Format playing() {
        return played;
    }

    @Override public void ready(AheadFeed f) {
        main.post(() -> handOver(f));
    }

    /** Sound read ahead, on the look-ahead's thread: it waits here for the recogniser, with nothing held. */
    @Override public boolean pcm(AheadFeed f, short[] chunk, int n, long firstUs) {
        CaptionEngine e = engine;
        while (true) {
            if (e == null || ahead != f || engine != e || path != AHEAD) return false;
            if (e.room(300)) break;
        }
        lock.lock();
        try {
            if (ahead != f || engine != e || path != AHEAD) return false;
            // Where this piece is in the stream, noted whenever it isn't where the last ran on to.
            long expect = feedLog.expectUs(samples);
            if (expect == Long.MIN_VALUE || Math.abs(expect - firstUs) > 30_000L) feedLog.mark(samples, firstUs);
            take(e, chunk, n);
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override public void failed(AheadFeed f, String why, boolean again) {
        main.post(() -> handBack(f, why, again));
    }

    /** The look-ahead is ready: from here the recogniser hears the sound ahead of the picture. */
    private void handOver(AheadFeed f) {
        CaptionEngine e = engine;
        if (ahead != f || e == null || !f.running() || path == AHEAD) return;
        long wall = now(), at = playhead.at(wall);
        if (at == Long.MIN_VALUE) {
            main.postDelayed(() -> handOver(f), 150);
            return;
        }
        long heardNow = at - delayMs;
        boolean fresh;
        lock.lock();
        try {
            fresh = sinceReset < FRESH_MS * Pcm.RATE / 1000;
            long from;
            feedLog.clear();
            if (fresh) {
                // Hardly begun: begun again a little back, so the sentence being said is caught whole.
                e.reset();
                from = heardNow - START_BACK_MS;
            } else {
                // On from where the speaker's way got to: what it was given last is heard a moment from now.
                long inHand = Math.max(0, Math.min(1_000, fedMs() - clock.posAt(wall)));
                from = heardNow + inHand;
                feedLog.mark(samples, from * 1000L);
            }
            path = AHEAD;
            f.begin(from * 1000L);
        } finally {
            lock.unlock();
        }
        if (fresh) {
            flow.clear();
            timeline.clear();
            talking = false;
            newestWord = Long.MIN_VALUE;
        } else {
            // The words in hand were timed by the wall clock: now by the player's.
            timeline.shift(at - wall);
        }
        Log.i(TAG, "captions: reading ahead via " + via());
        render();
    }

    /** The look-ahead can't go on: back to the sound at the speaker, from where the look-ahead got to. */
    private void handBack(AheadFeed f, String why, boolean again) {
        if (ahead != f) return;
        ahead = null;
        boolean slow = !again && retrySlow(why, slowTries);
        aheadOff = !again && !slow;
        lock.lock();
        try {
            toSpeakerClock();
        } finally {
            lock.unlock();
        }
        Log.i(TAG, "captions: look-ahead off (" + why + "); " + numbers());
        if (again) startAhead();
        else if (slow) {
            slowTries++;
            main.removeCallbacks(retryAhead);
            main.postDelayed(retryAhead, SLOW_RETRY_MS);
        }
        render();
    }

    /** The lock held: when reading ahead, the speaker's way takes over without a break in the places or the times. */
    private void toSpeakerClock() {
        if (path != AHEAD) return;
        long wall = now(), at = playhead.at(wall);
        long fedUs = feedLog.expectUs(samples);
        // How far past what is heard the recogniser has been given: the speaker's way waits that long.
        long aheadBy = at == Long.MIN_VALUE || fedUs == Long.MIN_VALUE ? 0
                : Math.max(0, Math.min(8_000, fedUs / 1000 - (at - delayMs)));
        path = SINK;
        clock.restart(samples, wall + aheadBy);
        muteUntil = wall + aheadBy - CaptionClock.SINK_MS;
        if (at != Long.MIN_VALUE) timeline.shift(wall - at);
    }

    /** The player read, a few times a second: where it is, what it plays; a jump drops what was in flight. */
    private void sample() {
        main.removeCallbacks(sampler);
        CaptionEngine e = engine;
        if (e == null) return;
        Deck d = deck;
        long wall = now();
        if (d != null) {
            try {
                played = d.audioFormat();
                delayMs = d.soundDelayMs();
                long pos = d.positionMs();
                if (pos == Long.MIN_VALUE) playhead.clear();
                else if (playhead.set(wall, pos, d.playing(), d.speed())) afresh();
            } catch (RuntimeException ex) {
                // The player wouldn't say: the speaker's way needs nothing from it.
                playhead.clear();
            }
        }
        if (wall - loggedAt >= LOG_MS) {
            loggedAt = wall;
            Log.i(TAG, "captions: " + numbers());
        }
        main.postDelayed(sampler, SAMPLE_MS);
    }

    private String via() {
        CaptionEngine e = engine;
        AheadFeed f = ahead;
        return (e == null ? "none" : e.name()) + "+" + (path == AHEAD && f != null ? f.decoder() : "speaker");
    }

    /** The one line that says how it is going: how far ahead the words are known, the recogniser's lag, its work. */
    private String numbers() {
        CaptionEngine e = engine;
        return String.format(Locale.UK, "lead %dms lag %dms late %dms cpu %d%% via %s", leadKnown ? Math.round(lead) : 0,
                lag.ms(), timeline.lateMs(), e == null ? 0 : Math.round(e.load() * 100), via());
    }

    // ---- what the engine says ---------------------------------------------------------------------------------

    @Override public boolean colours() {
        return CaptionPrefs.speakerColours(app);
    }

    @Override public int lineChars() {
        return screen.lineChars();
    }

    @Override public long lagMs() {
        return lag.ms();
    }

    @Override public int speakerAt(long posMs) {
        return speakers.at(posMs);
    }

    @Override public long stretchAt(long posMs) {
        return speakers.stretchAt(posMs);
    }

    /** The time on the words' clock now: the player's place when reading ahead, else the wall's (MIN: not known). */
    private long clockNow() {
        long wall = now();
        return path == AHEAD ? playhead.at(wall) : wall;
    }

    /** When the sound at a place is heard, on the words' clock, moved by the family's timing. */
    @Override public long due(long posMs) {
        long nudge = CaptionPrefs.timingMs(app);
        if (path == AHEAD) {
            long at = feedLog.streamMs(posMs);
            if (at != Long.MIN_VALUE) return at + delayMs + nudge;
            long t = playhead.at(now());
            return t == Long.MIN_VALUE ? 0 : t;
        }
        return clock.started() ? clock.wallFor(posMs) + nudge : now();
    }

    /** Words from the recogniser, still being said or finished: the lag measured, the lines made, the screen told. */
    private void said(CaptionEngine e, String words, long[] starts, long[] ends, long heardMs, boolean finished) {
        long heard = heardMs >= 0 ? heardMs : fedMs();
        String t = CaptionText.tidy(words);
        if (!t.isEmpty()) {
            long at;
            if (starts != null && ends != null && starts.length > 0 && ends.length == starts.length) {
                int last = starts.length - 1;
                at = starts[last];
                if (at != newestWord) {
                    // A word it hadn't given before: how long after it was said?
                    newestWord = at;
                    lag.add(heard - ends[last]);
                }
            } else {
                if (!talking && !finished) {
                    // The first words of something, from an engine that gives no times: against when the voice began.
                    long stretch = speakers.stretchAt(heard);
                    String[] w = t.split(" ");
                    long say = 0;
                    for (String x : w) say += CaptionFlow.sayMs(x);
                    long onset = stretch * 100;
                    if (stretch >= 0 && w.length <= 4 && heard - onset < 5_000) lag.add(heard - onset - say);
                }
                at = heard - lag.ms();
            }
            long clockNow = clockNow();
            if (clockNow != Long.MIN_VALUE) {
                long by = due(at) - clockNow;
                lead = leadKnown ? lead + (by - lead) * 0.1 : by;
                leadKnown = true;
            }
        }
        talking = !finished;
        if (finished) flow.line(words, starts, ends, heard, e.plain());
        else flow.partial(words, starts, ends, heard, e.plain());
        render();
    }

    // ---- the screen ----------------------------------------------------------------------------------------------

    private void render() {
        main.removeCallbacks(tick);
        boolean byPlayer = path == AHEAD;
        long t = clockNow();
        if (t == Long.MIN_VALUE) {
            main.postDelayed(tick, 250);
            return;
        }
        CaptionTimeline.Frame f = timeline.at(t);
        String key = key(f);
        if (!key.equals(shownKey)) {
            shownKey = key;
            screen.words(paint(f));
        }
        long next = timeline.nextChange(t);
        if (next < 0) return;
        long wait = next - t;
        if (byPlayer) {
            // The player's clock stops and starts and is put right: looked at again soon, however far off the change.
            wait = playhead.playing() ? Math.min(500, Math.round(wait / (double) playhead.speed())) : 250;
        }
        main.postDelayed(tick, Math.max(16, wait));
    }

    private static String key(CaptionTimeline.Frame f) {
        if (f.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        for (CaptionTimeline.Line l : f.lines) b.append(l.speaker).append(':').append(l.text).append('\n');
        return b.toString();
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
