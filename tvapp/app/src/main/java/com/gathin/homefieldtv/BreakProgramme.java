package com.gathin.homefieldtv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.broadcast.OkKey;
import com.gathin.broadcast.Sfx;
import com.gathin.homefieldtv.breaks.BreakPlan;
import com.gathin.homefieldtv.breaks.BreakWindows;
import com.gathin.homefieldtv.breaks.ClipFeeds;
import com.gathin.homefieldtv.breaks.Promo;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A break's programme (BreakIntros): after the competition's intro (handOn, from its black), or from the break itself
 * when there is none (startFresh, its own dip to black), the break filled as a broadcast would, in BreakPlan's order: a
 * sting in the competition's colours with the Homefield mark (BreakSting) and a swish, a first block of short highlights
 * (75 s at most) in YouTube's own player (ClipPlayer), a sting, the stats (PromoView, with the competition's music quietly
 * under them when the TV has it), then highlights and stats pages in turn while the break goes on, and as the programme
 * comes back the hand-back sting, ending as it shows when the look-ahead or the channel's cues know when (backAt); when
 * only the picture can tell, the programme ends as the picture's own watch sees it back (backNow). The match always wins:
 * whatever plays then ends.
 *
 * <p>YouTube's player is drawn as YouTube draws it: it is the programme's top view, shown only while a clip plays, with
 * nothing of the programme's over it (the stings, the stats and the Back hint show only while it is hidden), its sound
 * and its ads untouched (never skipped, muted or seeked). Each clip is trimmed by the player itself, with the start and
 * the end it is cued with (the end before YouTube's end screen when the cued video's length is known), so its ads run
 * as they come; the programme stops a clip only at its block's end, at the hand-back, on Back, or when it stalls. A clip
 * that can't play here (an error, no answer, a stall before it began) is let go for the next; three in a row and the rest
 * are left for the stats.
 *
 * <p>The live channel plays on underneath the whole time, its sound at nothing (its track off where it is passed through
 * to an amplifier, as the intro's), its own handling of the sound's focus off while YouTube's player could take it (so it
 * is never paused), all of it as it was again at the end: its sound back exactly where it was. Back returns to the
 * channel at once and ends this break's programme, as with the intro, the remote's Back key drawn at the foot ("Back to
 * the channel"); any other key ends it too and does its own thing.
 */
@OptIn(markerClass = UnstableApi.class)
final class BreakProgramme {
    /** What the programme needs from the live screen, and tells it. */
    interface Host {
        /** The live player now (null: none). */
        @Nullable ExoPlayer live();

        /** The live sound goes out encoded, passed through to an amplifier (the player's volume may not quieten it). */
        boolean passedThrough();

        /** The programme hides the live picture now (the scoreboard and the logo cover away under it), or no longer. */
        void covering(boolean on);

        /** It has gone (why, for the log). */
        void done(String why);

        /** A highlight began to play (never again today). */
        void played(String videoId);

        /** A step worth the log. */
        void note(String words);
    }

    /** Its steps: made while the intro plays, its own dip to black, on, the picture coming back, gone. */
    static final int WAITING = 0, DIP = 1, ON = 2, RETURNING = 3, GONE = 4;
    /** Its own dip, with no intro before it: the sound to nothing and the black up, as the intro's. */
    static final long DIP_MS = IntroOverlay.DIP_MS;
    /** The live sound's return (as the intro's); the black away when the programme is seen back with no warning. */
    static final long BACK_MS = IntroOverlay.BACK_MS, NOW_MS = 250L;
    /**
     * A clip that says nothing in this long once asked to play; one on its way (loading, or YouTube's own ad first) that
     * hasn't begun in this long; one that stalls this long once playing: the next.
     */
    static final long CLIP_START_MS = 9_000L, LOADING_MS = 40_000L, STALL_MS = 8_000L;
    /** A clip's end kept well clear of YouTube's end screen: its last 20 s (less of a short video). */
    static final int END_SPARE_S = 20;
    /** Clips failing one after another in a break: the rest left, the stats instead. */
    static final int MAX_FAILS = 3;
    /** The music: its level under the stats (the intro plays at 1), its fade in, its dip between blocks, its fade away. */
    static final float MUSIC_LEVEL = 0.2f;
    static final long MUSIC_IN_MS = 900L, MUSIC_PAUSE_MS = 350L, MUSIC_OUT_MS = 1_800L;
    /** The swishes: into a block, between two clips, a page's wipe, the hand-back; and their gains. */
    static final String STING_SFX = "stadium-whoosh", GAP_SFX = "studio-swish", PAGE_SFX = "swish-tab", BACK_SFX = "stadium-wipe";
    static final float STING_GAIN = 1f, GAP_GAIN = 0.6f, PAGE_GAIN = 0.35f;
    /** The way out, drawn at the foot as the intro's is. */
    static final String HINT = OkKey.BACK + "  Back to the channel";
    /** Beyond the plan's own cap, a last guard. */
    static final long GUARD_MS = 10_000L;
    /** The wall clock the break's times are on (breakAt, the return): System's, a test's own in tests. */
    static java.util.function.LongSupplier wall = System::currentTimeMillis;

    private final Context c;
    private final FrameLayout root;
    private final BreakPrep.Ready ready;
    private final int which;
    private final long breakAt;
    private final boolean blind;
    private final boolean clipsOk;
    private final Host host;
    private final Handler h = new Handler(Looper.getMainLooper());

    private int phase = WAITING;
    private FrameLayout layer;
    private final View ground;
    private final PromoView promo;
    private final BreakSting sting;
    private final IntroOverlay.SkipHint hint;
    private ClipPlayer player;
    private BreakPlan plan;
    private BreakPlan.Step step;
    /** When the step on now ends (the wall clock; its timer), when the programme is back (-1 not known). */
    private long stepEndAt, backAt = -1;

    private ExoPlayer live;
    private float liveVolume = 1f;
    private boolean audioOff, focusOff, covering;
    private ValueAnimator ramp;

    /**
     * The clips: the next to try, the one cued (its start and end, s), the one on now and its time, how they do, and the
     * videos' lengths as the player told them when cued (s).
     */
    private int clipAt;
    private String cuedId;
    private int cuedStart, cuedEnd;
    private ClipFeeds.Clip clip;
    private long clipMs;
    private boolean clipPlaying, clipsBefore, clipsDead;
    private int fails;
    private final Set<String> bad = new HashSet<>();
    private final Map<String, Float> lengths = new HashMap<>();

    /** The stats: where a later block goes on from. The music: its player, whether it is ready, wanted, over. */
    private int reprise;
    private MediaPlayer music;
    private boolean musicReady, musicWanted, musicOver;
    private float musicVolume;
    private ValueAnimator musicRamp;

    /**
     * ready: what the break has (BreakPrep); which: its window (BreakWindows); breakAt: when the break began on the screen
     * (the wall clock); blind: nothing could see the programme come back (no look-ahead, no logo watched, no cues); clipsOk:
     * the highlights may play (switched on, and the TV runs two decoders at once: IntroOverlay.budget).
     */
    BreakProgramme(Context c, FrameLayout root, BreakPrep.Ready ready, int which, long breakAt, boolean blind, boolean clipsOk,
                   Host host) {
        this.c = c;
        this.root = root;
        this.ready = ready;
        this.which = which;
        this.breakAt = breakAt;
        this.blind = blind;
        this.clipsOk = clipsOk && !ready.clips.isEmpty();
        this.host = host;
        layer = new FrameLayout(c);
        // under the intro (added before it), hidden until the programme takes over
        layer.setVisibility(View.INVISIBLE);
        ground = new View(c);
        ground.setBackgroundColor(Color.BLACK);
        layer.addView(ground, new FrameLayout.LayoutParams(-1, -1));
        promo = new PromoView(c);
        promo.facts(ready.facts, ready.pictures);
        promo.setVisibility(View.INVISIBLE);
        layer.addView(promo, new FrameLayout.LayoutParams(-1, -1));
        sting = new BreakSting(c);
        sting.colours(ready.shades);
        sting.setVisibility(View.INVISIBLE);
        layer.addView(sting, new FrameLayout.LayoutParams(-1, -1));
        hint = new IntroOverlay.SkipHint(c, HINT);
        layer.addView(hint, new FrameLayout.LayoutParams(-1, -1));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        if (BoardPrefs.swishOn(c)) Sfx.warm(c, STING_SFX, GAP_SFX, PAGE_SFX, BACK_SFX);
        if (!ready.pages.isEmpty()) prepareMusic();
    }

    // ---- what the break intros ask ---------------------------------------------------------------------------------------

    /** Anything of it there (Back and the keys end it), made and waiting for the intro included. */
    boolean active() {
        return phase != GONE;
    }

    /** Made, the intro still playing: it takes over as the intro ends. */
    boolean waiting() {
        return phase == WAITING;
    }

    /** It hides the live picture now: the scoreboard and its pop-ups, and the logo cover, away. */
    boolean covering() {
        return covering;
    }

    /** The live player it was started over (null before). */
    @Nullable ExoPlayer over() {
        return live;
    }

    int phase() {
        return phase;
    }

    /**
     * The highlights' player made (a WebView, only now, as the break begins: never at the app's start) and the first clip
     * cued behind everything, hidden: while the intro plays, or just before the programme's own start.
     */
    void arm() {
        if (phase == GONE || player != null || !clipsOk || clipsDead) return;
        try {
            player = new ClipPlayer(c);
        } catch (RuntimeException e) {
            // a TV without a working WebView: the stats alone
            clipsDead = true;
            player = null;
            host.note("no web view for YouTube's player here (" + e.getClass().getSimpleName() + "): the stats only");
            return;
        }
        player.listen(heard);
        // the programme's top view: shown only while a clip plays, nothing of the programme's ever over it
        layer.addView(player.view(), new FrameLayout.LayoutParams(-1, -1));
        ClipFeeds.Clip first = upcoming();
        if (first != null) cue(first, BreakPlan.CLIP_MAX_MS);
    }

    /** The intro played to its end, the screen black: the programme takes over (the live sound's level before the intro). */
    void handOn(float volumeBefore, boolean audioTrackOff) {
        if (phase != WAITING) return;
        live = host.live();
        if (live == null) {
            end("no live player");
            return;
        }
        liveVolume = volumeBefore;
        audioOff = audioTrackOff;
        setLiveVolume(0f);
        arm();
        ground.setAlpha(1f);
        layer.setAlpha(1f);
        layer.setVisibility(View.VISIBLE);
        host.note("taking over from the intro");
        on();
    }

    /** No intro before it: its own dip, the sound to nothing as the black comes up, then on. */
    void startFresh() {
        if (phase != WAITING) return;
        live = host.live();
        if (live == null) {
            end("no live player");
            return;
        }
        liveVolume = live.getVolume();
        // the web view made first, the black after (its making holds the main thread a moment; the live picture plays on)
        arm();
        phase = DIP;
        ground.setAlpha(0f);
        layer.setVisibility(View.VISIBLE);
        try {
            if (host.passedThrough() && !live.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) {
                host.note("the live sound is passed through to an amplifier: its track off while the programme plays");
                setTrackOff(C.TRACK_TYPE_AUDIO, true);
                audioOff = true;
            }
        } catch (RuntimeException e) {
            host.note("the live sound's track couldn't be turned off: " + e.getClass().getSimpleName());
        }
        ramp(0f, 1f, DIP_MS, liveVolume, 0f, DIP_MS, () -> {
            if (phase == DIP) on();
        });
    }

    /** When the programme comes back on the screen (the wall clock), as the look-ahead or a cue tells it: fitted to it. */
    void backAt(long at) {
        if (at <= 0 || phase == GONE || phase == RETURNING) return;
        boolean moved = backAt < 0 || Math.abs(backAt - at) > 300L;
        backAt = at;
        if (plan == null || phase != ON || !moved) return;
        plan.backAt(at);
        long now = wall.getAsLong();
        host.note("the programme back in " + secs(at - now) + " s: the hand-back fitted to it");
        if (step == null) return;
        if (step.kind == BreakPlan.HAND_BACK) {
            // the hand-back holds (counting down) until the new return, the picture back with it
            sting.backAt(plan.backAt());
            h.removeCallbacks(revealer);
            h.postDelayed(revealer, Math.max(0, plan.deadline() - BreakPlan.FADE_MS - now));
            return;
        }
        long hb = plan.handBackAt();
        if (hb - now <= 600L) {
            h.removeCallbacks(stepEnd);
            go(plan.next(step.kind, now));
            return;
        }
        // a highlights block cut short so the stats still get their time; anything else ends by the hand-back
        long until = step.kind == BreakPlan.CLIPS ? Math.min(hb, plan.refit(now)) : hb;
        if (stepEndAt > until) after(until - now);
    }

    /** The programme is back on the screen now (the picture's watch, a cue reached, the window closed): away at once. */
    void backNow(String why) {
        if (phase == GONE || phase == RETURNING) return;
        if (phase == WAITING) {
            end("the programme back before it began (" + why + ")");
            return;
        }
        if (plan != null) plan.stop();
        host.note(why + ": back to the channel now");
        reveal(why, NOW_MS);
    }

    /** At once (Back, a key, another channel, the screen gone): everything as it was, nothing waited for. */
    void cancel(String why) {
        if (phase == GONE) return;
        if (plan != null) plan.stop();
        boolean dipped = phase != WAITING;
        stopRamp();
        h.removeCallbacksAndMessages(null);
        stopClip();
        releasePlayer();
        releaseMusic();
        restoreLive(dipped);
        end(why);
    }

    // ---- the running order ---------------------------------------------------------------------------------------------

    private void on() {
        phase = ON;
        setCovering(true);
        if (clipsOk && player != null && live != null && same()) {
            try {
                // YouTube's player may take the sound's focus as it plays: the live player mustn't pause for it
                live.setAudioAttributes(live.getAudioAttributes(), false);
                focusOff = true;
            } catch (RuntimeException e) {
                host.note("the live player's sound focus couldn't be let go: " + e.getClass().getSimpleName());
            }
        }
        long now = wall.getAsLong();
        plan = new BreakPlan(breakAt, clipsOk && player != null ? ready.clips.size() : 0, Promo.length(ready.pages), blind);
        if (backAt > 0) plan.backAt(backAt);
        h.postDelayed(guard, Math.max(0, breakAt + BreakPlan.CAP_MS + GUARD_MS - now));
        host.note("on: " + (clipsOk && player != null ? ready.clips.size() + " highlights to try" : "no highlights")
                + ", " + (ready.pages.isEmpty() ? "no stats" : ready.pages.size() + " stats pages (" + secs(Promo.length(ready.pages)) + " s)")
                + (ready.music != null ? ", music" : "") + (backAt > 0 ? ", the programme back in " + secs(backAt - now) + " s"
                : blind ? ", nothing to see the programme back: " + BreakPlan.BLIND_MS / 1000 + " s at most" : ""));
        go(plan.start(now));
    }

    private final Runnable guard = () -> {
        if (phase != GONE) cancel("over the picture too long: let go");
    };

    private void go(BreakPlan.Step s) {
        if (phase != ON) return;
        h.removeCallbacks(stepEnd);
        step = s;
        long now = wall.getAsLong();
        host.note(describe(s, now));
        switch (s.kind) {
            case BreakPlan.STING: sting(s, now); break;
            case BreakPlan.CLIPS: clips(s, now); break;
            case BreakPlan.STATS: stats(s, now); break;
            case BreakPlan.HAND_BACK: handBack(s, now); break;
            default: reveal("nothing more fits before the programme is back", IntroOverlay.OUT_MS); break;
        }
    }

    /** Pure: a step in words, for the log. */
    static String describe(BreakPlan.Step s, long now) {
        String w = BreakPlan.name(s.kind) + (s.kind == BreakPlan.STING ? " into " + BreakPlan.name(s.lead) : "")
                + (s.first ? " (the first)" : "");
        return s.kind == BreakPlan.END ? w : w + ", " + secs(s.ms(now)) + " s";
    }

    private final Runnable stepEnd = () -> next(step == null ? BreakPlan.END : step.kind);

    /** The step on now ends in ms. */
    private void after(long ms) {
        h.removeCallbacks(stepEnd);
        stepEndAt = wall.getAsLong() + Math.max(0, ms);
        h.postDelayed(stepEnd, Math.max(0, ms));
    }

    private void next(int ended) {
        if (phase != ON || plan == null) return;
        if (ended == BreakPlan.CLIPS) stopClip();
        go(plan.next(ended, wall.getAsLong()));
    }

    private void sting(BreakPlan.Step s, long now) {
        stopClip();
        hidePromo();
        pauseMusic();
        long ms = s.ms(now);
        if (s.lead == BreakPlan.CLIPS) {
            showSting(clipsBefore ? BreakSting.TO_CLIPS : BreakSting.OPEN, ready.comp, clipsBefore ? "More highlights" : "Highlights",
                    ready.fixture(), ms, -1);
            // the clip to come cued behind the sting
            ClipFeeds.Clip nx = upcoming();
            if (nx != null) cue(nx, BreakPlan.CLIP_MAX_MS);
        } else {
            showSting(BreakSting.TO_STATS, ready.comp, statsTitle(which), ready.fixture(), ms, -1);
        }
        swish(STING_SFX, STING_GAIN);
        showHint(true);
        after(ms);
    }

    /** Pure: the stats' sting's title for a window. */
    static String statsTitle(int which) {
        switch (which) {
            case BreakWindows.HALF_TIME: return "The first half";
            case BreakWindows.FULL_TIME: return "Full time";
            default: return "The stats";
        }
    }

    // ---- the highlights ------------------------------------------------------------------------------------------------

    private void clips(BreakPlan.Step s, long now) {
        clipsBefore = true;
        // the block's end: whatever plays then is stopped, a sting follows
        after(s.ms(now));
        nextClip();
    }

    /** The next clip that hasn't failed, without taking it (null: none left). */
    @Nullable
    private ClipFeeds.Clip upcoming() {
        while (clipAt < ready.clips.size()) {
            ClipFeeds.Clip x = ready.clips.get(clipAt);
            if (!bad.contains(x.id)) return x;
            clipAt++;
            if (plan != null) plan.clipFailed();
        }
        return null;
    }

    /** In a highlights block: the next clip (after the short sting when one played before it), or the block over. */
    private void nextClip() {
        if (phase != ON || step == null || step.kind != BreakPlan.CLIPS) return;
        if (player == null || clipsDead) {
            blockOver();
            return;
        }
        long now = wall.getAsLong();
        long slot = plan.clipSlot(now);
        ClipFeeds.Clip nx = slot > 0 ? upcoming() : null;
        if (nx == null) {
            blockOver();
            return;
        }
        clipAt++;
        clip = nx;
        clipMs = slot;
        clipPlaying = false;
        cue(nx, slot);
        if (plan.gapFirst()) {
            showHint(true);
            showSting(BreakSting.GAP, ready.comp, "Highlights", "", BreakPlan.GAP_MS, -1);
            swish(GAP_SFX, GAP_GAIN);
            h.postDelayed(playNow, BreakPlan.GAP_MS);
        } else {
            playClip();
        }
    }

    private final Runnable playNow = this::playClip;

    /** The cued clip shown and played: nothing of the programme's over it (the hint away, the sting behind it stopped). */
    private void playClip() {
        if (phase != ON || clip == null || player == null) return;
        hint.animate().cancel();
        hint.setAlpha(0f);
        hideSting();
        pauseMusic();
        player.play();
        h.removeCallbacks(noAnswer);
        h.removeCallbacks(stalled);
        h.postDelayed(noAnswer, CLIP_START_MS);
        host.note("highlight: " + clip + " (from " + clip.start + " s, " + secs(clipMs) + " s at most)");
    }

    /**
     * A clip cued: from its start, to its end the player itself keeps (the time it may have, and clear of YouTube's end
     * screen when its length is known); cued again only when that differs from the one cued.
     */
    private void cue(ClipFeeds.Clip x, long slotMs) {
        if (player == null) return;
        Float length = lengths.get(x.id);
        int end = endFor(x.start, slotMs, length == null ? 0f : length);
        if (x.id.equals(cuedId) && end == cuedEnd) return;
        cuedId = x.id;
        cuedStart = x.start;
        cuedEnd = end;
        player.cue(x.id, x.start, end);
    }

    private final ClipPlayer.Listener heard = new ClipPlayer.Listener() {
        @Override public void cued(float length) {
            String id = cuedId;
            if (id == null || player == null || length <= 0f) return;
            lengths.put(id, length);
            if (!playable(cuedStart, length)) {
                host.note("highlight " + id + " is " + Math.round(length) + " s long: " + ClipPlayer.error(ClipPlayer.TOO_SHORT));
                bad.add(id);
                cuedId = null;
                // the clip about to play after the short sting: the next instead
                if (clip != null && clip.id.equals(id) && !clipPlaying) clipFailed(ClipPlayer.TOO_SHORT);
                return;
            }
            int end = endFor(cuedStart, (cuedEnd - cuedStart) * 1000L, length);
            if (end < cuedEnd) {
                // short: its end brought forward, clear of YouTube's end screen
                cuedEnd = end;
                player.cue(id, cuedStart, end);
            }
        }

        @Override public void playing(float length) {
            if (phase != ON || clip == null) return;
            h.removeCallbacks(noAnswer);
            h.removeCallbacks(stalled);
            if (clipPlaying) return;
            clipPlaying = true;
            plan.clipPlayed();
            fails = 0;
            host.played(clip.id);
        }

        @Override public void ended() {
            if (clip != null && clipPlaying) clipDone("it ended");
        }

        @Override public void failed(int code) {
            if (clip != null && (clip.id.equals(cuedId) || clipPlaying)) {
                clipFailed(code);
            } else if (cuedId != null) {
                // the clip cued ahead can't play: left out before its turn
                host.note("highlight " + cuedId + " can't play here (" + ClipPlayer.error(code) + "): left out");
                bad.add(cuedId);
                cuedId = null;
            }
        }

        @Override public void buffering() {
            if (clip == null) return;
            h.removeCallbacks(noAnswer);
            h.removeCallbacks(stalled);
            h.postDelayed(stalled, STALL_MS);
        }

        @Override public void loading() {
            if (clip == null || clipPlaying) return;
            // alive: given its time (an ad of YouTube's own may come first, and plays as it comes)
            h.removeCallbacks(noAnswer);
            h.removeCallbacks(stalled);
            h.postDelayed(stalled, LOADING_MS);
        }
    };

    /** The least of a clip worth showing (s). */
    static final int MIN_SHOWN_S = 8;

    /**
     * Pure: where a clip cued at start (s) is stopped by the player: after its slot's time, and well before YouTube's end
     * screen when the video's length is known (s; 0 not known).
     */
    static int endFor(int start, long slotMs, float length) {
        int end = start + (int) Math.max(1L, slotMs / 1000L);
        if (length > 0f) end = Math.min(end, Math.round(length) - spare(length));
        return Math.max(start + 1, end);
    }

    /** Pure: whether a video of this length (s) has MIN_SHOWN_S from start clear of its end screen. */
    static boolean playable(int start, float length) {
        return length <= 0f || Math.round(length) - spare(length) - start >= MIN_SHOWN_S;
    }

    /** Pure: how much of a video's end is kept clear of YouTube's end screen: 20 s, less of a short one (4 s at least). */
    static int spare(float length) {
        return Math.round(Math.min(END_SPARE_S, Math.max(4f, length * 0.15f)));
    }

    private final Runnable noAnswer = () -> clipFailed(ClipPlayer.NO_ANSWER);

    private final Runnable stalled = () -> {
        if (clipPlaying) clipDone("stalled " + STALL_MS / 1000 + " s");
        else clipFailed(ClipPlayer.NO_ANSWER);
    };

    private void clipDone(String why) {
        if (clip == null) return;
        host.note("highlight over: " + why);
        stopClip();
        nextClip();
    }

    private void clipFailed(int code) {
        if (clip == null) return;
        boolean was = clipPlaying;
        host.note("highlight " + clip.id + (was ? " stopped: " : " can't play here: ") + ClipPlayer.error(code));
        if (!was) {
            plan.clipFailed();
            bad.add(clip.id);
            // a video too short is no sign the player can't play here
            if (code != ClipPlayer.TOO_SHORT) fails++;
        }
        stopClip();
        if (fails >= MAX_FAILS) {
            clipsDead = true;
            host.note(fails + " highlights in a row wouldn't play: the rest left, the stats instead");
            while (plan.clipsLeft() > 0) plan.clipFailed();
        }
        nextClip();
    }

    /** The block over before its time (no clip left, too little time): what comes after it. */
    private void blockOver() {
        h.removeCallbacks(stepEnd);
        next(BreakPlan.CLIPS);
    }

    private void stopClip() {
        h.removeCallbacks(playNow);
        h.removeCallbacks(noAnswer);
        h.removeCallbacks(stalled);
        if (player != null && (clip != null || player.showing())) {
            player.stop();
            cuedId = null;
        }
        clip = null;
        clipPlaying = false;
    }

    private void releasePlayer() {
        if (player == null) return;
        ClipPlayer p = player;
        player = null;
        cuedId = null;
        p.release();
    }

    // ---- the stats ------------------------------------------------------------------------------------------------------

    private void stats(BreakPlan.Step s, long now) {
        long ms = s.ms(now);
        List<Integer> block = s.first ? Promo.fit(ready.pages, ms) : Promo.reprise(ready.pages, reprise, ms);
        if (!s.first) reprise += block.size();
        if (block.isEmpty()) {
            next(BreakPlan.STATS);
            return;
        }
        hideSting();
        promo.setVisibility(View.VISIBLE);
        promo.play(block, pageTold);
        showHint(true);
        musicWanted = true;
        musicUp();
        host.note("the stats: " + Promo.words(block));
        after(Math.min(ms, Promo.length(block)));
    }

    private final PromoView.Listener pageTold = (page, index) -> {
        if (index > 0) swish(PAGE_SFX, PAGE_GAIN);
        if (page == Promo.END) {
            // the music away under the end card: played once, never again in this break
            musicOver = true;
            fadeMusic(MUSIC_OUT_MS);
        }
    };

    private void hidePromo() {
        promo.stop();
        promo.setVisibility(View.INVISIBLE);
    }

    // ---- the hand-back ------------------------------------------------------------------------------------------------------

    private void handBack(BreakPlan.Step s, long now) {
        stopClip();
        hidePromo();
        fadeMusic(Math.min(MUSIC_OUT_MS, Math.max(200L, s.ms(now))));
        long ms = Math.max(s.ms(now), BreakPlan.FADE_MS);
        showSting(BreakSting.HAND_BACK, "Back to", ready.fixture(), ready.comp, ms, plan.backAt());
        swish(BACK_SFX, STING_GAIN);
        showHint(true);
        h.removeCallbacks(revealer);
        h.postDelayed(revealer, Math.max(0, ms - BreakPlan.FADE_MS));
    }

    private final Runnable revealer = () -> reveal("handed back to the channel", BreakPlan.FADE_MS);

    /** The live picture (and the board) back out of the black over fadeMs, its sound back up as it was; then gone. */
    private void reveal(String why, long fadeMs) {
        if (phase != ON && phase != DIP) return;
        phase = RETURNING;
        h.removeCallbacks(stepEnd);
        h.removeCallbacks(revealer);
        h.removeCallbacks(guard);
        stopClip();
        // YouTube's player let go before the sound comes back (its decoder freed)
        releasePlayer();
        fadeMusic(Math.min(MUSIC_OUT_MS, fadeMs + 200L));
        hint.animate().cancel();
        hint.animate().alpha(0f).setDuration(Math.max(1L, fadeMs / 2)).start();
        restoreTracks();
        restoreFocus();
        setCovering(false);
        if (phase != RETURNING) return;
        rampLayer(fadeMs, () -> end(why));
    }

    private void end(String why) {
        if (phase == GONE) return;
        phase = GONE;
        h.removeCallbacksAndMessages(null);
        stopRamp();
        promo.stop();
        sting.stop();
        stopClip();
        releasePlayer();
        releaseMusic();
        // whatever happened, the live player as it was (nothing again if it is already)
        restoreTracks();
        restoreFocus();
        hint.animate().cancel();
        if (layer != null) {
            root.removeView(layer);
            layer = null;
        }
        setCovering(false);
        host.done(why);
    }

    // ---- the live player ----------------------------------------------------------------------------------------------

    private boolean same() {
        return live != null && host.live() == live;
    }

    private void setLiveVolume(float v) {
        if (!same()) return;
        try {
            live.setVolume(Math.max(0f, Math.min(1f, v)));
        } catch (RuntimeException ignored) {
            // a player going away
        }
    }

    private void setTrackOff(int type, boolean off) {
        live.setTrackSelectionParameters(live.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, off).build());
    }

    private void restoreTracks() {
        if (!audioOff) return;
        audioOff = false;
        if (!same()) return;
        try {
            setTrackOff(C.TRACK_TYPE_AUDIO, false);
        } catch (RuntimeException e) {
            host.note("the live sound's track couldn't be turned on again: " + e.getClass().getSimpleName());
        }
    }

    private void restoreFocus() {
        if (!focusOff) return;
        focusOff = false;
        if (!same()) return;
        try {
            live.setAudioAttributes(live.getAudioAttributes(), true);
        } catch (RuntimeException e) {
            host.note("the live player's sound focus couldn't be taken back: " + e.getClass().getSimpleName());
        }
    }

    /** At once: the live player's sound, its tracks and its focus as they were (its sound only if the programme dipped it). */
    private void restoreLive(boolean dipped) {
        restoreTracks();
        restoreFocus();
        if (dipped) setLiveVolume(liveVolume);
    }

    private void setCovering(boolean on) {
        if (covering == on) return;
        covering = on;
        host.covering(on);
    }

    // ---- what shows ----------------------------------------------------------------------------------------------------

    private void showSting(int kind, String eyebrow, String title, String sub, long ms, long back) {
        sting.setVisibility(View.VISIBLE);
        sting.play(kind, eyebrow, title, sub, ms, back);
    }

    private void hideSting() {
        sting.stop();
        sting.setVisibility(View.INVISIBLE);
    }

    private void showHint(boolean on) {
        hint.animate().cancel();
        hint.animate().alpha(on ? 1f : 0f).setStartDelay(0).setDuration(on ? 300L : 150L).start();
    }

    private void swish(String name, float gain) {
        if (BoardPrefs.swishOn(c)) Sfx.play(c, name, 0f, gain);
    }

    // ---- the music ------------------------------------------------------------------------------------------------------

    /** The competition's track made ready (the family's own file), quiet, to start under the first stats page. */
    private void prepareMusic() {
        if (ready.music == null) return;
        MediaPlayer m = new MediaPlayer();
        try {
            m.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
            m.setDataSource(ready.music.getAbsolutePath());
            m.setVolume(0f, 0f);
            m.setOnPreparedListener(p -> {
                if (music != p) return;
                musicReady = true;
                if (musicWanted) musicUp();
            });
            m.setOnErrorListener((p, what, extra) -> {
                host.note("the music couldn't play (" + what + ", " + extra + "): the stats without it");
                releaseMusic();
                return true;
            });
            // once through, never again from its start
            m.setOnCompletionListener(p -> musicOver = true);
            music = m;
            m.prepareAsync();
        } catch (IOException | RuntimeException e) {
            host.note("the music couldn't be read: " + e.getClass().getSimpleName());
            music = m;
            releaseMusic();
        }
    }

    /** Under the stats: on (from where it was), faded up to its quiet level. */
    private void musicUp() {
        if (music == null || !musicReady || musicOver || phase != ON) return;
        try {
            if (!music.isPlaying()) music.start();
        } catch (RuntimeException e) {
            releaseMusic();
            return;
        }
        rampMusic(MUSIC_LEVEL, MUSIC_IN_MS, null);
    }

    /** Between blocks: down and paused (kept where it was). */
    private void pauseMusic() {
        musicWanted = false;
        fadeMusic(MUSIC_PAUSE_MS);
    }

    private void fadeMusic(long ms) {
        if (music == null || !musicReady) return;
        rampMusic(0f, ms, () -> {
            try {
                if (music != null && music.isPlaying()) music.pause();
            } catch (RuntimeException ignored) {
                // let go below
            }
        });
    }

    private void rampMusic(float to, long ms, @Nullable Runnable then) {
        if (musicRamp != null) musicRamp.cancel();
        musicRamp = null;
        float from = musicVolume;
        if (Math.abs(from - to) < 0.001f) {
            if (then != null) then.run();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(Math.max(1L, ms));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> setMusicVolume((Float) x.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                if (cancelled || musicRamp != x) return;
                musicRamp = null;
                setMusicVolume(to);
                if (then != null) then.run();
            }
        });
        musicRamp = a;
        a.start();
    }

    private void setMusicVolume(float v) {
        musicVolume = v;
        if (music == null) return;
        try {
            music.setVolume(v, v);
        } catch (RuntimeException ignored) {
            // let go
        }
    }

    private void releaseMusic() {
        if (musicRamp != null) musicRamp.cancel();
        musicRamp = null;
        MediaPlayer m = music;
        music = null;
        musicReady = false;
        if (m == null) return;
        try {
            m.release();
        } catch (RuntimeException ignored) {
            // gone either way
        }
    }

    // ---- the ramps -------------------------------------------------------------------------------------------------------

    /** The ground's opacity and the live sound together (the dip), then what follows. */
    private void ramp(float groundFrom, float groundTo, long groundMs, float soundFrom, float soundTo, long soundMs, Runnable then) {
        stopRamp();
        long total = Math.max(1, Math.max(groundMs, soundMs));
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(total);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            long t = x.getCurrentPlayTime();
            ground.setAlpha(groundFrom + (groundTo - groundFrom) * Math.min(1f, groundMs <= 0 ? 1f : t / (float) groundMs));
            if (soundMs > 0) setLiveVolume(soundFrom + (soundTo - soundFrom) * Math.min(1f, t / (float) soundMs));
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                if (cancelled || ramp != x) return;
                ramp = null;
                ground.setAlpha(groundTo);
                if (soundMs > 0) setLiveVolume(soundTo);
                if (then != null) then.run();
            }
        });
        ramp = a;
        a.start();
    }

    /** The whole layer away over fadeMs and the live sound back up to where it was over BACK_MS, then what follows. */
    private void rampLayer(long fadeMs, Runnable then) {
        stopRamp();
        FrameLayout l = layer;
        long total = Math.max(1, Math.max(fadeMs, BACK_MS));
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(total);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            long t = x.getCurrentPlayTime();
            if (l != null) l.setAlpha(1f - Math.min(1f, fadeMs <= 0 ? 1f : t / (float) fadeMs));
            setLiveVolume(liveVolume * Math.min(1f, t / (float) BACK_MS));
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                if (cancelled || ramp != x) return;
                ramp = null;
                setLiveVolume(liveVolume);
                then.run();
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

    private static String secs(long ms) {
        return String.format(Locale.UK, "%.1f", ms / 1000.0);
    }
}
