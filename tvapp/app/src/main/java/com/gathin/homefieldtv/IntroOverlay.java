package com.gathin.homefieldtv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.view.SurfaceView;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.broadcast.OkKey;

import java.io.File;

/**
 * One break intro playing (BreakIntros): the competition's title sequence over the live picture, once, with a player
 * and a picture of its own (a SurfaceView over the live one), the live player playing on and buffering underneath: it is
 * never stopped, released or prepared again. Its sound dips to nothing over DIP_MS as a black veil comes over the
 * picture, the intro comes up out of the black, fades to black over its last OUT_MS (the videos end on black anyway),
 * and the live picture comes back out of the black with its sound over BACK_MS.
 *
 * <p>Where the TV can't decode both at once (the live picture above 1080p, or its decoder saying it runs fewer than two
 * at a time), the live picture's track is turned off while the intro plays and on again after, the veil held until the
 * live picture's first frame is back (a few seconds at most). Encoded sound passed through to an amplifier, which the
 * player's volume may not quieten, has its track turned off the same way. Back (any key) ends it at once; anything that
 * goes wrong ends it quietly, the live player as it was. While it shows, a hint at the foot's right says so: the
 * remote's Back key drawn as on the remote, "Skip intro" (SkipHint).
 */
@OptIn(markerClass = UnstableApi.class)
final class IntroOverlay {
    /** What the overlay needs from the live screen, and tells it. */
    interface Host {
        /** The live player now (null: none). */
        ExoPlayer live();

        /** The live sound goes out encoded, passed through to an amplifier (the player's volume may not quieten it). */
        boolean passedThrough();

        /** The overlay hides the live picture now (the scoreboard and the logo cover away under it), or no longer. */
        void covering(boolean on);

        /** It has gone: played to its end, or not (why, for the log). */
        void done(boolean played, String why);

        /** A step worth the log. */
        void note(String words);

        /**
         * A break's programme follows the intro (BreakProgramme): at the intro's end its black is handed on to it rather
         * than the live picture revealed.
         */
        default boolean follows() {
            return false;
        }

        /**
         * The intro played to its end, the screen black, handed on: the live sound's level before the intro (the programme
         * brings it back), and whether its track is off (passed through to an amplifier: the programme turns it on again).
         */
        default void handOn(float liveVolume, boolean audioOff) {
        }
    }

    /** The sound's dip and the veil coming over the picture; the intro coming up out of the black. */
    static final long DIP_MS = 200L, IN_MS = 150L;
    /** The intro's fade to black at its end; the live picture's and sound's return. */
    static final long OUT_MS = 300L, BACK_MS = 400L;
    /** No first frame of the intro in this long: given up. The live picture not back in this long: shown as it comes. */
    static final long FIRST_FRAME_MS = 4_000L, LIVE_BACK_MS = 4_000L;
    /** Never over the picture longer than this, whatever the video. */
    static final long CAP_MS = 60_000L;
    static final long POLL_MS = 50L;
    /** The Back hint: in a moment after the intro's first frame, over HINT_IN_MS; out with the intro's fade. */
    static final long HINT_AFTER_MS = 600L, HINT_IN_MS = 300L;

    /** Its steps. */
    static final int GONE = 0, DIP = 1, STARTING = 2, SHOWING = 3, ENDING = 4, RETURNING = 5, REVEAL = 6;

    private final Context c;
    private final FrameLayout root;
    private final Host host;
    private final File file;
    private final Handler h = new Handler(Looper.getMainLooper());

    private int phase = GONE;
    private FrameLayout layer;
    private View veil;
    private SkipHint hint;
    private SurfaceView picture;
    private ExoPlayer intro, live;
    private float liveVolume = 1f;
    /** What was turned off on the live player for the intro (and is turned on again after). */
    private boolean videoOff, audioOff;
    private boolean covering;
    private ValueAnimator ramp;

    IntroOverlay(Context c, FrameLayout root, File file, Host host) {
        this.c = c;
        this.root = root;
        this.file = file;
        this.host = host;
    }

    /** Anything of it on the screen (Back and the keys end it). */
    boolean active() {
        return phase != GONE;
    }

    /** It hides the live picture now: the scoreboard and its pop-ups, and the logo cover, away. */
    boolean covering() {
        return covering;
    }

    int phase() {
        return phase;
    }

    /** The intro's picture and player were made over this live player (null before). */
    ExoPlayer over() {
        return live;
    }

    void start() {
        live = host.live();
        if (live == null) {
            phase = GONE;
            host.done(false, "no live player");
            return;
        }
        liveVolume = live.getVolume();
        layer = new FrameLayout(c);
        veil = new View(c);
        veil.setBackgroundColor(Color.BLACK);
        veil.setAlpha(0f);
        layer.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        // over the intro's picture and the veil: the way out, Back
        hint = new SkipHint(c);
        layer.addView(hint, new FrameLayout.LayoutParams(-1, -1));
        // over everything on the live screen, the board and the cover included
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        phase = DIP;
        h.postDelayed(capped, CAP_MS);
        ramp(0f, 1f, DIP_MS, liveVolume, 0f, DIP_MS, this::dipped);
    }

    /** The picture under the black, the sound at nothing: the intro made and started. */
    private void dipped() {
        if (phase != DIP) return;
        phase = STARTING;
        setCovering(true);
        // ended meanwhile (what it told may have ended it): nothing more is made
        if (phase != STARTING || !same()) {
            if (phase != GONE) cancel("the live player changed as it started");
            return;
        }
        try {
            TrackSelectionParameters t = live.getTrackSelectionParameters();
            String budget = t.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO) ? null : budget(live.getVideoFormat());
            if (budget != null) {
                host.note("the live picture's decoder let go while the intro plays: " + budget);
                setOff(live, C.TRACK_TYPE_VIDEO, true);
                videoOff = true;
            }
            if (host.passedThrough() && !t.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) {
                host.note("the live sound is passed through to an amplifier: its track off while the intro plays");
                setOff(live, C.TRACK_TYPE_AUDIO, true);
                audioOff = true;
            }
            picture = new SurfaceView(c);
            // over the live picture's own surface, under the veil (a later view in the window draws over it)
            picture.setZOrderMediaOverlay(true);
            layer.addView(picture, 0, new FrameLayout.LayoutParams(-1, -1));
            // A small buffer: a 4K file at its full rate needs a couple of seconds of it, not the default's 100+ MB.
            DefaultLoadControl load = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(2_000, 4_000, 500, 1_000)
                    .setTargetBufferBytes(24 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build();
            // No audio focus of its own (the default): taking it would pause the live player.
            intro = new ExoPlayer.Builder(c).setLoadControl(load).build();
            intro.addListener(introHeard);
            intro.setVideoSurfaceView(picture);
            intro.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)));
            intro.prepare();
            intro.play();
            h.postDelayed(noFirstFrame, FIRST_FRAME_MS);
        } catch (RuntimeException e) {
            abort("couldn't start it: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Pure but for the decoders' own answers (IntroCodecs): why the live picture's decoder must be let go while an intro
     * plays (above 1080p, or a decoder that runs fewer than two at once), or null when the TV can run both.
     */
    static String budget(Format v) {
        if (v == null) return null;
        if (v.width > 1920 || v.height > 1088) return "the live picture is " + v.width + "x" + v.height + ", above 1080p";
        int avc = IntroCodecs.instances(MimeTypes.VIDEO_H264);
        if (avc < 2) return "the TV's AVC decoder runs " + avc + " at once";
        String m = v.sampleMimeType;
        if (m != null && m.startsWith("video/") && !m.equals(MimeTypes.VIDEO_H264)) {
            int n = IntroCodecs.instances(m);
            if (n < 2) return "the live picture's decoder (" + m + ") runs " + n + " at once";
        }
        return null;
    }

    private final Player.Listener introHeard = new Player.Listener() {
        @Override public void onRenderedFirstFrame() {
            if (phase != STARTING) return;
            phase = SHOWING;
            h.removeCallbacks(noFirstFrame);
            ramp(1f, 0f, IN_MS, 0f, 0f, 0, null);
            if (hint != null) hint.animate().alpha(1f).setStartDelay(HINT_AFTER_MS).setDuration(HINT_IN_MS).start();
            h.post(poll);
        }

        @Override public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_ENDED && (phase == SHOWING || phase == ENDING || phase == STARTING)) finish();
        }

        @Override public void onPlayerError(@NonNull PlaybackException e) {
            abort("the intro's player failed: " + e.getErrorCodeName());
        }
    };

    /** While it shows: its last OUT_MS fade to black. */
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (phase != SHOWING || intro == null) return;
            long d = intro.getDuration(), p = intro.getCurrentPosition();
            if (d != C.TIME_UNSET && d > 0 && d - p <= OUT_MS) {
                phase = ENDING;
                hideHint(Math.max(POLL_MS, d - p));
                ramp(veil.getAlpha(), 1f, Math.max(POLL_MS, d - p), 0f, 0f, 0, IntroOverlay.this::finish);
                return;
            }
            h.postDelayed(this, POLL_MS);
        }
    };

    private final Runnable noFirstFrame = () -> {
        if (phase == STARTING) abort("no picture from the intro in " + FIRST_FRAME_MS / 1000 + " s");
    };

    private final Runnable capped = () -> {
        if (phase != GONE) cancel("over the picture " + CAP_MS / 1000 + " s: let go");
    };

    /** Played: the black held, the intro let go, the live picture back (its first frame, where it was off), then shown. */
    private void finish() {
        if (phase != SHOWING && phase != ENDING && phase != STARTING) return;
        stopRamp();
        veil.setAlpha(1f);
        hideHint(0);
        phase = RETURNING;
        h.removeCallbacks(poll);
        h.removeCallbacks(noFirstFrame);
        releaseIntro();
        if (same() && host.follows()) {
            handOn();
            return;
        }
        boolean waitPicture = videoOff && same();
        restoreTracks();
        if (waitPicture) {
            live.addListener(liveBack);
            h.postDelayed(liveLate, LIVE_BACK_MS);
        } else {
            reveal();
        }
    }

    /**
     * Played, a programme following: the live picture's decoder back under the black (where it was let go), the sound left
     * at nothing and its track as it is, both the programme's to bring back; then gone, nothing revealed.
     */
    private void handOn() {
        boolean a = audioOff;
        if (videoOff) {
            videoOff = false;
            try {
                setOff(live, C.TRACK_TYPE_VIDEO, false);
            } catch (RuntimeException e) {
                host.note("the live picture couldn't be turned on again: " + e.getClass().getSimpleName());
            }
        }
        audioOff = false;
        host.handOn(liveVolume, a);
        end(true, "played to its end, handed on to the break's programme");
    }

    private final Player.Listener liveBack = new Player.Listener() {
        @Override public void onRenderedFirstFrame() {
            reveal();
        }
    };

    private final Runnable liveLate = this::liveIsLate;

    private void liveIsLate() {
        if (phase != RETURNING) return;
        host.note("the live picture not back in " + LIVE_BACK_MS / 1000 + " s: shown as it comes");
        reveal();
    }

    /** The live picture (and the board) back out of the black, the sound back up. */
    private void reveal() {
        if (phase != RETURNING) return;
        phase = REVEAL;
        h.removeCallbacks(liveLate);
        unlistenLive();
        setCovering(false);
        if (phase != REVEAL) return;
        ramp(1f, 0f, OUT_MS, 0f, liveVolume, BACK_MS, () -> end(true, "played to its end"));
    }

    /** At once (Back, a key, another channel, the screen gone): everything as it was, nothing waited for. */
    void cancel(String why) {
        if (phase == GONE) return;
        stopRamp();
        h.removeCallbacksAndMessages(null);
        releaseIntro();
        restoreTracks();
        unlistenLive();
        setLiveVolume(liveVolume);
        end(false, why);
    }

    /** Something went wrong: torn down quietly, the live player as it was. */
    private void abort(String why) {
        cancel(why);
    }

    private void end(boolean played, String why) {
        if (phase == GONE) return;
        phase = GONE;
        h.removeCallbacksAndMessages(null);
        stopRamp();
        releaseIntro();
        if (hint != null) {
            hint.animate().cancel();
            hint = null;
        }
        if (layer != null) {
            root.removeView(layer);
            layer = null;
        }
        setCovering(false);
        host.done(played, why);
    }

    /** The Back hint away over ms (at once for 0). */
    private void hideHint(long ms) {
        if (hint == null) return;
        hint.animate().cancel();
        if (ms <= 0) hint.setAlpha(0f);
        else hint.animate().alpha(0f).setStartDelay(0).setDuration(ms).start();
    }

    private void setCovering(boolean on) {
        if (covering == on) return;
        covering = on;
        host.covering(on);
    }

    /** The live player is still the one the intro was started over (a channel change or a new player: hands off). */
    private boolean same() {
        return live != null && host.live() == live;
    }

    private void restoreTracks() {
        if (!videoOff && !audioOff) return;
        boolean v = videoOff, a = audioOff;
        videoOff = audioOff = false;
        if (!same()) return;
        try {
            TrackSelectionParameters t = live.getTrackSelectionParameters();
            TrackSelectionParameters.Builder b = t.buildUpon();
            if (v) b.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false);
            if (a) b.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false);
            live.setTrackSelectionParameters(b.build());
        } catch (RuntimeException e) {
            host.note("the live tracks couldn't be turned on again: " + e.getClass().getSimpleName());
        }
    }

    private static void setOff(ExoPlayer p, int type, boolean off) {
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, off).build());
    }

    private void releaseIntro() {
        if (intro != null) {
            ExoPlayer p = intro;
            intro = null;
            try {
                p.removeListener(introHeard);
                p.clearVideoSurfaceView(picture);
                p.release();
            } catch (RuntimeException ignored) {
                // gone either way
            }
        }
        if (picture != null) {
            if (layer != null) layer.removeView(picture);
            picture = null;
        }
    }

    private void unlistenLive() {
        if (live != null) live.removeListener(liveBack);
    }

    private void setLiveVolume(float v) {
        if (!same()) return;
        try {
            live.setVolume(Math.max(0f, Math.min(1f, v)));
        } catch (RuntimeException ignored) {
            // a player going away
        }
    }

    /** The veil from one opacity to another over veilMs, and the live sound from one level to another over soundMs. */
    private void ramp(float veilFrom, float veilTo, long veilMs, float soundFrom, float soundTo, long soundMs, Runnable then) {
        stopRamp();
        long total = Math.max(1, Math.max(veilMs, soundMs));
        boolean sound = soundMs > 0;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(total);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            long t = x.getCurrentPlayTime();
            float fv = veilMs <= 0 ? 1f : Math.min(1f, t / (float) veilMs);
            if (veil != null) veil.setAlpha(veilFrom + (veilTo - veilFrom) * fv);
            if (sound) setLiveVolume(soundFrom + (soundTo - soundFrom) * Math.min(1f, t / (float) soundMs));
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                if (cancelled || ramp != x) return;
                ramp = null;
                if (veil != null) veil.setAlpha(veilTo);
                if (sound) setLiveVolume(soundTo);
                if (then != null) then.run();
            }
        });
        ramp = a;
        a.start();
    }

    private void stopRamp() {
        ValueAnimator a = ramp;
        ramp = null;
        if (a != null) a.cancel();
    }

    /**
     * "Skip intro" with the remote's Back key drawn before it (OkKey's [BACK]: the disc with the curved arrow), in a dark
     * pill at the foot's right: the way out of an intro, which Back (or any key) takes at once (BreakIntros.back).
     */
    static final class SkipHint extends View {
        static final String WORDS = OkKey.BACK + "  Skip intro";
        private final TextPaint p = Type.paint(17f, Type.MEDIUM, Look07.L1);
        private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final String words;

        SkipHint(Context c) {
            this(c, WORDS);
        }

        /** The same hint in other words (the break's programme: Back to the channel). */
        SkipHint(Context c, String words) {
            super(c);
            this.words = words;
            pill.setColor(0x99000000);
            setAlpha(0f);
            setWillNotDraw(false);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float gap = Ui.f(7f), padX = Ui.f(16f), padY = Ui.f(9f);
            float w = OkKey.width(words, p, gap);
            float h = Math.max(OkKey.size(p), p.getTextSize()) + 2f * padY;
            float right = getWidth() - Ui.f(48f), bottom = getHeight() - Ui.f(44f);
            r.set(right - w - 2f * padX, bottom - h, right, bottom);
            c.drawRoundRect(r, h / 2f, h / 2f, pill);
            OkKey.line(c, words, r.left + padX, Type.centred(p, r.centerY()), p, gap, 0xFFFFFFFF, 0, 0xFF111318);
        }
    }
}
