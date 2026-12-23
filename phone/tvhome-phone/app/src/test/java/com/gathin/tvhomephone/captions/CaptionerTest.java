package com.gathin.tvhomephone.captions;

import static com.gathin.tvhomephone.captions.TeeKit.sound;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The whole of the automatic subtitles around a made-up recogniser, a made-up player and a made-up decoder: listening
 * starts at the speaker and is handed to the look-ahead; words known ahead wait for their sound on the player's clock;
 * a jump in the programme or another channel drops everything in flight; and trouble in the look-ahead puts the sound
 * back on the speaker's way without a word lost on the player's side. What a real recogniser and a real decoder do
 * needs a device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class CaptionerTest {
    private static final Format AAC = sound("audio/mp4a-latm", "1/257");

    /** A recogniser that takes everything and says what the test tells it to. */
    private static final class Engine implements CaptionEngine {
        Listener listener;
        volatile long fed;
        volatile int resets, stops;

        @Override public void start(Listener l) {
            listener = l;
        }

        @Override public boolean feed(short[] pcm, int n) {
            fed += n;
            return true;
        }

        @Override public boolean room(long waitMs) {
            return true;
        }

        @Override public void reset() {
            resets++;
        }

        @Override public void stop() {
            stops++;
        }

        @Override public int partialLagMs() {
            return 500;
        }

        @Override public boolean plain() {
            return false;
        }

        @Override public float load() {
            return 0.2f;
        }

        @Override public String name() {
            return "made-up";
        }

        long fedMs() {
            return fed * 1000 / Pcm.RATE;
        }
    }

    /** A player that plays on with the clock from where it was put. */
    private static final class Player implements Captioner.Deck {
        long base, since = SystemClock.elapsedRealtime();
        boolean playing = true, known = true;
        Format format = AAC;
        long delay;

        void put(long posMs) {
            base = posMs;
            since = SystemClock.elapsedRealtime();
        }

        @Override public long positionMs() {
            if (!known) return Long.MIN_VALUE;
            return playing ? base + SystemClock.elapsedRealtime() - since : base;
        }

        @Override public boolean playing() {
            return playing;
        }

        @Override public float speed() {
            return 1f;
        }

        @Override public Format audioFormat() {
            return format;
        }

        @Override public long soundDelayMs() {
            return delay;
        }
    }

    private static final class Shown implements Captioner.Screen {
        final List<String> all = new ArrayList<>();
        String now = "", notice;

        @Override public void words(CharSequence text) {
            now = text.toString();
            all.add(now);
        }

        @Override public void notice(String words) {
            notice = words;
        }

        @Override public void needModel() {
            notice = "model";
        }

        boolean ever(String part) {
            for (String s : all) if (s.contains(part)) return true;
            return false;
        }
    }

    private final Context app = RuntimeEnvironment.getApplication();
    private final Shown screen = new Shown();
    private final Engine engine = new Engine();
    private final Player player = new Player();
    private final TeeKit.Plain decoder = new TeeKit.Plain();
    private final AudioTap tap = new AudioTap();
    private Captioner captioner;
    private AudioTee tee;
    private TeeKit.Line line;
    private double loadedTo;
    private boolean speaker;
    private int opened;

    @Before public void setUp() throws Exception {
        tap.configure(new AudioProcessor.AudioFormat(16_000, 1, C.ENCODING_PCM_16BIT));
        tap.flush();
        captioner = new Captioner(app, screen);
        captioner.decoders = f -> {
            opened++;
            return decoder;
        };
        captioner.deck(player);
    }

    @After public void tearDown() {
        captioner.stop();
    }

    /** A stream in the player from this place on, with its tee: loaded a second behind and some way ahead. */
    private void stream(long posMs) {
        tee = new AudioTee();
        tee.arm(true);
        line = new TeeKit.Line(tee).track(257);
        line.out.format(AAC);
        player.put(posMs);
        loadedTo = posMs / 1000.0 - 2;
        keepLoaded();
        captioner.source(tee);
    }

    /** The player loads on: ten seconds ahead of where it plays. */
    private void keepLoaded() {
        if (line == null) return;
        double want = Math.floor(player.positionMs() / 1000.0 + 10);
        if (want > loadedTo) {
            TeeKit.load(line, loadedTo, want);
            loadedTo = want;
        }
    }

    /** Time passes: the main thread's work done as it comes due, the player loading on, the speaker playing. */
    private void run(long ms) throws InterruptedException {
        for (long t = 0; t < ms; t += 50) {
            keepLoaded();
            if (speaker) {
                // The sound on its way to the speaker: 50 ms of it.
                ByteBuffer b = ByteBuffer.allocate(800 * 2).order(ByteOrder.nativeOrder());
                for (int i = 0; i < 800; i++) b.putShort((short) (i * 13));
                b.flip();
                tap.queueInput(b);
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            Thread.sleep(12);
        }
    }

    /**
     * The recogniser says two words it has just heard, and that they are all there is of it: the second ended 50 ms
     * before the newest sound it was given.
     */
    private void say(String two) {
        long pos = engine.fedMs();
        long[] starts = {pos - 600, pos - 300}, ends = {pos - 350, pos - 50};
        engine.listener.partial(two, starts, ends, pos);
        engine.listener.line(two, starts, ends, pos);
    }

    /** Runs until the screen shows this, and says how long that took (ms), or -1 when it never did in that time. */
    private long until(String words, long atMost) throws InterruptedException {
        long from = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - from <= atMost) {
            if (screen.now.contains(words)) return SystemClock.elapsedRealtime() - from;
            run(50);
        }
        return -1;
    }

    private void handedOver() throws InterruptedException {
        long before = engine.fed;
        for (int i = 0; i < 100 && engine.fedMs() - before * 1000 / Pcm.RATE < 3_500; i++) run(100);
        assertTrue("the look-ahead never took over", engine.fedMs() - before * 1000 / Pcm.RATE >= 3_500);
    }

    @Test public void wordsReadAheadWaitForTheirSoundOnThePlayersClock() throws Exception {
        stream(600_000);
        captioner.begin(tap, engine, false);
        assertTrue(captioner.running());
        handedOver();
        // Hardly begun when the look-ahead was ready: the recogniser was started afresh, a second back.
        assertEquals(1, engine.resets);
        run(1_000);
        // It has been given the sound about four seconds past what is heard, and no further.
        long fed = engine.fedMs();
        run(1_000);
        assertEquals(1_000, engine.fedMs() - fed, 250);
        // Words it says now were said about 0.6 s before the newest sound it has: they are heard some 3.4 s from now.
        say("hello there");
        assertEquals("", screen.now);
        long after = until("Hello there", 6_000);
        assertTrue("shown after " + after, after >= 2_900 && after <= 3_900);
        assertEquals(0, captioner.lateMs());
        // The player held (buffering): its clock stops, and so do the words.
        say("still waiting");
        player.put(player.positionMs());
        player.playing = false;
        run(5_000);
        assertFalse(screen.ever("Still waiting"));
        player.put(player.positionMs());
        player.playing = true;
        after = until("Still waiting", 6_000);
        assertTrue("shown after " + after, after >= 2_500 && after <= 3_900);
        assertEquals(1, engine.resets);
        assertEquals(0, decoder.released);
    }

    @Test public void theFamilysTimingAndSoundDelayMoveTheWords() throws Exception {
        // The sound is heard 300 ms after the player's place says (a soundbar), and the family asked for the words
        // half a second later still.
        player.delay = 300;
        CaptionPrefs.setTimingMs(app, 500);
        try {
            stream(40_000);
            captioner.begin(tap, engine, false);
            handedOver();
            run(1_500);
            say("hello there");
            long after = until("Hello there", 8_000);
            // 3.4 s as before, and the half second asked for (the delay moves what is "heard", and the due time with it).
            assertTrue("shown after " + after, after >= 3_400 && after <= 4_400);
        } finally {
            CaptionPrefs.setTimingMs(app, 0);
        }
    }

    @Test public void aJumpInTheProgrammeDropsWhatWasWaiting() throws Exception {
        stream(600_000);
        captioner.begin(tap, engine, false);
        handedOver();
        run(1_000);
        say("before the jump");
        // Back two minutes, before the words were due.
        run(500);
        AudioTee old = tee;
        player.put(480_000);
        loadedTo = 478;
        run(400);
        // The recogniser was told to forget what it had heard, and nothing of it is shown, then or later.
        assertTrue(engine.resets >= 2);
        run(6_000);
        assertFalse(screen.ever("Before the jump"));
        // The look-ahead found the new place: words said there come on at their time.
        long fed = engine.fedMs();
        run(1_000);
        assertEquals(1_000, engine.fedMs() - fed, 250);
        say("after it");
        long after = until("After it", 6_000);
        assertTrue("shown after " + after, after >= 2_900 && after <= 3_900);
        assertFalse(old.dead());
    }

    @Test public void anotherChannelNeverShowsTheLastOnesWords() throws Exception {
        stream(600_000);
        captioner.begin(tap, engine, false);
        handedOver();
        run(1_000);
        say("first words");
        assertTrue(until("First words", 6_000) >= 0);
        say("second words");
        // On screen or still waiting: gone the moment the channel changes.
        captioner.clear();
        assertEquals("", screen.now);
        int resets = engine.resets;
        assertTrue(resets >= 2);
        long fed = engine.fed;
        stream(55_000);
        run(300);
        // What the old channel's look-ahead still had in hand goes nowhere: only the new stream's sound is given.
        run(6_000);
        assertFalse(screen.ever("Second words"));
        assertEquals("", screen.now);
        assertTrue(engine.fed > fed);
        say("new channel");
        long after = until("New channel", 6_000);
        assertTrue("shown after " + after, after >= 2_900 && after <= 3_900);
    }

    @Test public void troubleInTheLookAheadGoesBackToTheSpeakerForTheRestOfTheStream() throws Exception {
        speaker = true;
        stream(600_000);
        captioner.begin(tap, engine, false);
        handedOver();
        run(1_000);
        say("known ahead");
        // The decoder dies: the words in hand still come on at their time, the sound comes from the speaker again
        // once the picture has caught up with what the recogniser was given, and it is not tried again.
        int resets = engine.resets;
        decoder.broken = true;
        long after = until("Known ahead", 6_000);
        assertTrue("shown after " + after, after >= 2_700 && after <= 4_000);
        run(4_000);
        long fed = engine.fedMs();
        run(2_000);
        assertEquals(2_000, engine.fedMs() - fed, 300);
        assertEquals(resets, engine.resets);
        assertEquals(1, decoder.released);
        // Words now follow the sound: said 0.6 s back, they are due at once.
        say("as before");
        after = until("As before", 2_000);
        assertTrue("shown after " + after, after >= 0 && after <= 400);
        decoder.broken = false;
        run(3_000);
        assertEquals(1, decoder.released);
        assertEquals(1, opened);
        // The next stream may read ahead again.
        speaker = false;
        stream(700_000);
        handedOver();
        assertEquals(2, opened);
    }

    @Test public void withNothingToReadAheadItListensAtTheSpeakerAsItAlwaysDid() throws Exception {
        speaker = true;
        captioner.source(null);
        captioner.begin(tap, engine, false);
        run(3_000);
        assertEquals(3_000, engine.fedMs(), 200);
        assertEquals(0, engine.resets);
        say("good evening");
        long after = until("Good evening", 2_000);
        assertTrue("shown after " + after, after >= 0 && after <= 400);
        // Stopping lets the recogniser go; the words on screen stay their time.
        captioner.stop();
        assertEquals(1, engine.stops);
        assertFalse(captioner.running());
        assertEquals("Good evening", screen.now);
        run(8_000);
        assertEquals("", screen.now);
    }

    @Test public void aPlayerThatWillNotSayWhereItIsLeavesTheSpeakersWay() throws Exception {
        speaker = true;
        player.known = false;
        stream(600_000);
        captioner.begin(tap, engine, false);
        run(4_000);
        // No place known: no look-ahead, no decoder even made; the speaker's sound all the while.
        assertEquals(4_000, engine.fedMs(), 300);
        assertEquals(0, opened);
        say("good evening");
        long after = until("Good evening", 2_000);
        assertTrue("shown after " + after, after >= 0 && after <= 400);
    }
}
