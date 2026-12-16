package com.gathin.homefieldtv;

import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Metadata;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.extractor.metadata.scte35.SpliceInsertCommand;
import androidx.media3.extractor.metadata.scte35.TimeSignalCommand;

import com.gathin.broadcast.CoverSpot;
import com.gathin.broadcast.CoverSpots;
import com.gathin.homefieldtv.breaks.BlackWatch;
import com.gathin.homefieldtv.breaks.BreakGate;
import com.gathin.homefieldtv.breaks.BreakProof;
import com.gathin.homefieldtv.breaks.BreakWindows;
import com.gathin.homefieldtv.breaks.HlsCues;
import com.gathin.homefieldtv.breaks.IntroFiles;
import com.gathin.homefieldtv.breaks.IntroKeys;
import com.gathin.homefieldtv.breaks.LogoWatch;
import com.gathin.homefieldtv.breaks.LookAhead;
import com.gathin.homefieldtv.breaks.QuietMeter;
import com.gathin.homefieldtv.breaks.Scte35;
import com.gathin.homefieldtv.breaks.SpliceCues;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;
import com.gathin.homefieldtv.sports.Matching;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Break intros: the competition's own title sequence (the family's ten-second video for it) played over the picture as
 * the channel goes to an ad break around a match, "almost like a title sequence for the programme": in the build-up
 * (from 90 minutes before kick-off until the kick-off shows), at half time (from its whistle shown until the second half
 * starts) and at full time (from its whistle shown until 45 minutes after), all in the picture's time (BreakWindows);
 * never in play, once a break at most, four minutes apart at least (BreakGate). Scoreboard menu → Before kick-off →
 * Break intros (on unless off), and Play intro now.
 *
 * <p>The videos are the family's own, never part of the app: pushed to the app's folder on the TV,
 * /sdcard/Android/data/com.gathin.homefieldtv/files/intros/ (getExternalFilesDir("intros")), named after the
 * competition (IntroKeys: pl, ucl, uel, uecl, laliga, seriea, bundesliga, facup): key.mp4 in 4K, key-1080.mp4 if wanted
 * (IntroFiles). With none for the match's competition nothing plays.
 *
 * <p>How a break is known (each signal and decision written to the log: adb logcat -s HFBreak):
 * <ol>
 *   <li>The channel's own cues: in an HLS stream's playlist (HlsCues: CUE-OUT, SCTE-35 date ranges and tags), and in an
 *       MPEG-TS stream's SCTE-35 track (splice_insert, Scte35). With warning enough the intro is timed to end as the
 *       break starts; with less it starts at once.</li>
 *   <li>The look-ahead (AheadWatch; Scoreboard menu → Before kick-off → Look ahead for breaks, on unless off): a
 *       channel showing a match around now starts its live HLS further behind its live edge than the player would, up
 *       to 25 s behind it (AheadSource: only where its window and the player's buffer let the picture be read at least
 *       14 s before it shows; decided as it starts, never moved while it plays; the scoreboard waits as much longer, as
 *       the first frame measures it), and while a window is open the segments the player has loaded are read before
 *       they show (the player's own bytes, SegmentTee: their sound, and keyframes by a software decoder: AheadReader)
 *       and proved by the picture's rules below (AheadProof; the hand-over a black keyframe in a silent stretch). A
 *       break proved with warning enough is timed so its intro ends as the break shows; with less, the picture's own
 *       watch takes it as it shows. The programme seen back within 30 s of the break (LookAhead.SHORT_MS): no ad break;
 *       its intro, not started yet, goes, and the picture's own proof of it is let go. Where the programme comes back
 *       is told too (programmeBackAt, ProgrammeBack: the highlights to come).</li>
 *   <li>Only while a window is open: the picture itself (PictureWatch, twice a second, tiny copies), and only with proof
 *       (BreakProof), as one sign alone can be a full-screen graphic, a replay, a programme's titles or a fade in it. On
 *       a channel whose logo is watched (its spot lined up, the logo cover's, and the logo seen there: LogoWatch): the
 *       hand-over (the picture black and the sound silent for 300 ms: BlackWatch, QuietMeter) with the logo still gone
 *       2 s after the picture comes back (the logo there as it comes back: a fade, nothing); the logo gone 2.5 s with a
 *       hand-over in the 3 s before it went; the logo gone 10 s with none. With no logo to watch, black and silent for
 *       1 s (black for 1.5 s where the sound's level can't be read). None in a programme's first two minutes by the
 *       guide (opening titles run without the logo). These come as the break starts, so the intro plays over its first
 *       seconds.</li>
 *   <li>By hand: Play intro now.</li>
 * </ol>
 * An intro waits while something else is over the picture (a panel, a menu, the fixture poster, the match card, the
 * line-ups), until a minute after its break began; it plays in IntroOverlay, the live player playing on underneath.
 *
 * <p>After the intro (or from the break itself, with no intro for the competition or Break intros off), the break's
 * programme fills the break (BreakProgramme: a sting, short official highlights in YouTube's own player, the stats drawn
 * here, more of each while the break goes on, and the hand-back as the programme returns), with what BreakPrep gathered
 * ahead. It ends as the programme is seen back (the look-ahead's return, timed to it; the channel's cues; the picture's own
 * watch, begun again inside the break; its window closing), on Back or any key, or with another channel. All of it only
 * with Broadcast mode on (BoardPrefs.broadcastOn): off, the channel plays as it is.
 */
@OptIn(markerClass = UnstableApi.class)
final class BreakIntros {
    static final String TAG = "HFBreak";
    /** The folder the videos are kept in, under the app's own on the TV. */
    static final String FOLDER = "intros";
    /** The menu's words when the folder has none. */
    static final String NO_VIDEOS = "No intro videos on this TV yet";
    /** An intro's length until its file has been read. */
    static final long INTRO_MS = 10_000L;
    /** Before the intro's own start: the sound's dip and its first frame (so it ends as the break starts). */
    static final long LEAD_MS = IntroOverlay.DIP_MS + 300L;
    /** Warning beyond the intro's length needed to time it to the break; with less it starts at once. */
    static final long SPARE_MS = 500L;
    /** An intro held back (a menu, the poster) may still start this long after its break began. */
    static final long LATE_MS = 60_000L;
    /** The build-up's match looked for (before the board has it), the folder listed, the logo spot read: this often. */
    static final long SOON_MS = 60_000L, FILES_MS = 60_000L, SPOT_MS = 5_000L;
    /** Held back: looked at again this soon (and with each of the board's seconds). */
    static final long HELD_MS = 250L;
    /** The sound is decoded ahead of the picture: a quiet run this far before a black one counts (BreakProof.quietMs long). */
    static final long SOUND_AHEAD_MS = 800L;
    /** A break the look-ahead saw end too soon: the picture's own proof let go from this before it until this after. */
    static final long VETO_BEFORE_MS = 3_000L, VETO_AFTER_MS = 1_000L;
    /** The highlights' player made and its first clip cued this long into the intro (after its first frame, well before its end). */
    static final long ARM_MS = 1_500L;

    private final TvActivity tv;
    private final BoardLayer board;
    private final FrameLayout root;
    private final BooleanSupplier plain;
    private final Runnable covered;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final BreakWindows windows = new BreakWindows();
    private final BreakGate gate = new BreakGate();
    /** What the picture's signs prove (each sign and its verdict in the log). */
    private final BreakProof proof = new BreakProof(words -> note("picture: " + words));
    private final QuietMeter quiet = new QuietMeter();
    private final PictureWatch watch;
    /** The look-ahead: breaks, and the programme's return, seen before they show. */
    private final AheadWatch ahead;
    /** The last break and return the look-ahead saw (the player's clock, ms; MIN_VALUE: none). */
    private long breakAheadAt = Long.MIN_VALUE, backAheadAt = Long.MIN_VALUE;
    /** A break the look-ahead saw end too soon: the picture's own proof of it let go between these (wall clock). */
    private long vetoFrom = Long.MIN_VALUE, vetoTo = Long.MIN_VALUE;
    private ProgrammeBack backTo;

    private boolean started, ticking;
    private String chKey = "";
    private BreakWindows.Open open;
    private IntroOverlay overlay;
    private String overlayKey = "";
    /** The break's programme after the intro (or alone): null with none. What it plays was gathered ahead (prep). */
    private BreakProgramme prog;
    private final BreakPrep prep;
    private Pending pending;
    private String heldWhy = "";

    /**
     * The folder's files as last listed (off the main thread, once a minute), whether any is a competition's intro, and the
     * choice made for each competition.
     */
    private volatile File[] listing;
    private volatile boolean anyIntro;
    private long listedAt = Long.MIN_VALUE / 4;
    private boolean listingNow;
    private final Map<String, IntroFiles.Choice> choices = new HashMap<>();
    /** Each video's length as read from its file (off the main thread): by its path, {size, modified, ms}. */
    private final Map<String, long[]> lengths = new ConcurrentHashMap<>();

    /** The match whose build-up the channel may be showing before the board has it, and when it was looked for. */
    private Game soon;
    private long soonAt = Long.MIN_VALUE / 4;
    private boolean looking;

    /** The channel's logo spot (LogoWatch.region) as last read, and when; whether the log has it since the watch began. */
    private float[] region;
    private long regionAt = Long.MIN_VALUE / 4;
    private boolean spotTold;
    private final int[] px = new int[2];

    /** The playlist's cues dealt with, by id: AHEAD (an in still to come), DONE. */
    private static final int AHEAD = 1, DONE = 2;
    private final LinkedHashMap<String, Integer> cues = new LinkedHashMap<String, Integer>(64, 0.75f, false) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Integer> e) {
            return size() > 256;
        }
    };
    private HlsMediaPlaylist lastPlaylist;

    /** A break signalled, its intro (or its programme alone) waiting for its moment (and for the picture to be clear). */
    private static final class Pending {
        final String id, what;
        /** The intro (null: the programme alone). */
        @Nullable final File file;
        /** When the break starts on the picture (wall clock, ms); when the intro starts; when it is too late. */
        long spliceAt, startAt, deadline;
        /** A break seen ahead: where it begins on the player's clock (timed again from it each second); else MIN_VALUE. */
        long display = Long.MIN_VALUE;

        Pending(String id, String what, @Nullable File file) {
            this.id = id;
            this.what = what;
            this.file = file;
        }
    }

    private final Runnable due = () -> consider(System.currentTimeMillis());

    /**
     * tv's live screen: board its scoreboard (its game, what holds an intro back); root the screen's layout (the intro over
     * all of it); plain whether the picture is plain full-screen playback with nothing over it; covered told when an intro
     * comes over the picture and goes (the board and the logo cover away under it, and back).
     */
    BreakIntros(TvActivity tv, BoardLayer board, FrameLayout root, BooleanSupplier plain, Runnable covered) {
        this.tv = tv;
        this.board = board;
        this.root = root;
        this.plain = plain;
        this.covered = covered;
        this.watch = new PictureWatch(source, sink);
        this.ahead = new AheadWatch(tv, board, aheadHost);
        this.prep = new BreakPrep(tv, board);
        tv.live.lookAhead(ahead);
    }

    // ---- the live screen's ----------------------------------------------------------------------------------------------

    void start() {
        if (started) return;
        started = true;
        tv.live.watch(heard);
        ahead.timeline();
        IntroCodecs.warm();
        relist(false);
    }

    void stop() {
        if (!started) return;
        started = false;
        endAll("the live screen went");
        drop("the live screen went");
        stopWatch("the live screen went");
        ahead.stop("the live screen went");
        tv.live.unwatch(heard);
        h.removeCallbacksAndMessages(null);
    }

    /** An intro or the break's programme on the screen (the keys end it). */
    boolean active() {
        return overlay != null && overlay.active() || prog != null && prog.active();
    }

    /** An intro or the break's programme over the picture now: the scoreboard, its pop-ups and the logo cover away. */
    boolean covering() {
        return overlay != null && overlay.covering() || prog != null && prog.covering();
    }

    /** Back: an intro or the break's programme on the screen ends at once, back to the channel (true), else nothing. */
    boolean back() {
        if (!active()) return false;
        endAll("Back pressed");
        return true;
    }

    /** A key pressed (any but the volume's): an intro or the break's programme on the screen ends at once. */
    void key(String what) {
        if (active()) endAll(what + " pressed");
    }

    /** The programme first (the intro's end mustn't hand on to it), then the intro: both gone at once. */
    private void endAll(String why) {
        h.removeCallbacks(arm);
        if (prog != null) prog.cancel(why);
        if (overlay != null) overlay.cancel(why);
    }

    /** Whether the folder holds any intro (the menu's words), listed again if it was a while ago. */
    boolean hasVideos() {
        if (SystemClock.uptimeMillis() - listedAt > 10_000L) relist(true);
        return anyIntro;
    }

    /** Break intros, highlights and stats in breaks all switched off: nothing plays, waits or watches. */
    void off() {
        endAll("everything in breaks switched off");
        drop("break intros switched off");
        stopWatch("break intros switched off");
        ahead.stop("break intros switched off");
        open = null;
    }

    /**
     * Broadcast mode switched off: whatever plays in a break goes at once (the channel as it is), nothing waits, watches or
     * reads ahead (a stream started behind plays on until it starts again).
     */
    void broadcastOff() {
        String why = "Broadcast mode switched off";
        endAll(why);
        drop(why);
        stopWatch(why);
        ahead.stop(why);
        ahead.off();
        open = null;
    }

    /** Look ahead for breaks switched off: no more reading ahead (a stream started behind plays on until it starts again). */
    void lookAheadOff() {
        ahead.off();
        if (pending != null && pending.display != Long.MIN_VALUE) drop("look ahead for breaks switched off");
    }

    /**
     * The highlights to come: when the programme comes back on the screen after the last break, as the look-ahead saw it
     * (the wall clock, ms: still to come as it is seen, and a stall moves it later); -1 for none seen.
     */
    long programmeBackAt() {
        if (backAheadAt == Long.MIN_VALUE) return -1;
        long w = ahead.wallAt(backAheadAt);
        return w == Long.MIN_VALUE ? -1 : w;
    }

    /** Told as the look-ahead sees the programme come back after a break (the highlights to come). */
    interface ProgrammeBack {
        /** at: when it shows (the wall clock, ms), still to come as it is told. */
        void back(long at);
    }

    void programmeBack(@Nullable ProgrammeBack l) {
        backTo = l;
    }

    /**
     * Play intro now (the scoreboard menu, closed first): the board's competition's intro, else the Premier League's.
     * Null as it plays, else the card's two lines on why it can't.
     */
    String[] playNow() {
        relist(true);
        File[] all = listing;
        if (!anyIntro) {
            note("by hand: nothing to play, the folder has no intros");
            return new String[]{NO_VIDEOS, "They go in the app's own intros folder on this TV"};
        }
        if (active()) return new String[]{"An intro is playing", ""};
        if (tv.live.channel() == null || tv.live.state() != LiveTv.PLAYING) {
            return new String[]{"No channel playing", "An intro plays over a channel that's playing"};
        }
        if (!plain.getAsBoolean()) return new String[]{"Something is over the picture", "An intro plays over the picture alone"};
        Game g = board.boardGame();
        String key = g == null ? null : IntroKeys.of(g.slug, BoardLayer.boardComp(g));
        boolean uhd = IntroCodecs.uhd30();
        IntroFiles.Choice c = key == null ? null : IntroFiles.pick(all, key, uhd);
        String why;
        if (c != null && c.file != null) {
            why = "by hand, the match's competition";
        } else {
            String miss = g == null ? "no match on the board" : key == null ? "the match's competition has no intro of its own" : c.words;
            c = IntroFiles.pick(all, IntroKeys.FALLBACK, uhd);
            if (c.file == null) {
                note("by hand: nothing to play (" + miss + "; and " + c.words + ")");
                return new String[]{"No intro for this match", miss + ", and no Premier League intro"};
            }
            key = IntroKeys.FALLBACK;
            why = "by hand, the Premier League's (" + miss + ")";
        }
        drop("an intro played by hand");
        play(c.file, key, why);
        return null;
    }

    // ---- each of the board's seconds ------------------------------------------------------------------------------------

    /** The board's second (BoardLayer.update): the window open, the picture watched or not, an intro due. */
    void tick(long now) {
        if (!started || ticking) return;
        ticking = true;
        try {
            step(now);
        } catch (RuntimeException e) {
            note("its second failed: " + e.getClass().getSimpleName());
        } finally {
            ticking = false;
        }
    }

    private void step(long now) {
        Channel c = tv.live.channel();
        String key = c == null ? "" : c.key;
        if (!key.equals(chKey)) channelChanged(key);
        if (overlay != null || prog != null) {
            // another channel, another player, something over the picture, Broadcast mode off: the intro and the
            // programme go at once
            ExoPlayer over = overlay != null ? overlay.over() : prog.over();
            String gone = !overlayKey.equals(key) ? "another channel"
                    : over != null && tv.live.player() != over ? "the live player changed"
                    : !plain.getAsBoolean() ? "something came over the picture"
                    : !BoardPrefs.broadcastOn(tv) ? "Broadcast mode switched off" : null;
            if (gone != null) {
                endAll(gone);
                return;
            }
            // the intro plays (the programme waiting for it): nothing more until it ends
            if (overlay != null) return;
        }
        relist(false);
        boolean introsOn = BoardPrefs.introsWanted(tv), progOn = BoardPrefs.programmeWanted(tv);
        String none = !BoardPrefs.broadcastOn(tv) ? "Broadcast mode switched off"
                : progOn || introsOn && anyIntro ? null
                : introsOn ? "no intro videos on this TV (and no highlights or stats in breaks)"
                : "break intros, highlights and stats in breaks switched off";
        if (none != null) {
            if (prog != null) endAll(none);
            quietDown(none);
            return;
        }
        long pictureNow = now - InStep.delay(tv, chKey) * 1000L;
        BreakWindows.Seen seen = board.breakSeen();
        if (seen != null) soon = null;
        else if (c != null) lookSoon(c, now, pictureNow);
        // the channel's match kept for the look-ahead as its stream next starts (not a game chosen by hand for every channel)
        if (c != null && !BoardPrefs.handOn(tv)) ahead.remember(c.key, board.boardGame());
        BreakWindows.Open o = windows.at(seen, soon, now, pictureNow);
        if (open == null || o.which != open.which || !eq(o.gameId, open.gameId) || !eq(o.key, open.key) || !o.why.equals(open.why)) {
            note("window: " + BreakWindows.name(o.which) + " (" + o.why + ")" + (!o.open() ? ""
                    : o.key == null ? ", a competition with no intro of its own" : ", its intro " + o.key));
        }
        open = o;
        // what a break's programme will have, gathered ahead (the window's match, else the board's: the first half's)
        prep.step(now, o, o.open() && o.gameId != null ? gameOf(o) : board.boardGame(), tv.live.state() == LiveTv.PLAYING,
                prog != null);
        if (prog != null && !o.open()) prog.backNow("its window closed (" + o.why + ")");
        IntroFiles.Choice f = o.open() && o.key != null && introsOn ? choice(o.key) : null;
        boolean introHere = f != null && f.file != null;
        boolean progHere = progOn && o.open() && o.gameId != null;
        String idle = !o.open() ? "outside the windows"
                : !introHere && !progHere ? (!introsOn ? "break intros switched off" : o.key == null
                ? "no intro for this competition" : f == null ? "no intro" : f.words)
                : tv.live.state() != LiveTv.PLAYING ? "the channel isn't playing"
                : !plain.getAsBoolean() ? "something is over the picture" : null;
        if (idle == null) startWatch();
        else stopWatch(idle);
        if (watch.running() && c != null) programme(c.key, pictureNow);
        boolean windowOpen = o.open() && (introHere || progHere);
        ahead.step(windowOpen, windowOpen ? spot() : null);
        if (pending != null && pending.display != Long.MIN_VALUE) retime(now);
        if (pending != null) consider(now);
    }

    /** A break seen ahead: its intro timed again from the playhead each second (a stall moves the break later). */
    private void retime(long now) {
        Pending p = pending;
        if (now >= p.startAt) return;
        long wall = ahead.wallAt(p.display);
        if (wall == Long.MIN_VALUE || Math.abs(wall - p.spliceAt) <= 300L) return;
        time(p, wall, now);
        h.removeCallbacks(due);
        h.postDelayed(due, Math.max(0, p.startAt - now));
    }

    /** The guide's programme on the picture now, for BreakProof: none of the picture's breaks in its first two minutes. */
    private void programme(String key, long pictureNow) {
        Guide.Schedule s = Library.get(tv).schedule(key);
        int i = s == null ? -1 : s.at(pictureNow);
        proof.programme(i >= 0 ? s.start[i] : -1, pictureNow, SystemClock.uptimeMillis());
    }

    private void quietDown(String why) {
        stopWatch(why);
        ahead.stop(why);
        drop(why);
        open = null;
    }

    private void channelChanged(String key) {
        chKey = key;
        endAll("another channel");
        drop("another channel");
        stopWatch("another channel");
        windows.reset();
        gate.reset();
        proof.reset();
        quiet.reset();
        soon = null;
        soonAt = Long.MIN_VALUE / 4;
        open = null;
        region = null;
        regionAt = Long.MIN_VALUE / 4;
        cues.clear();
        lastPlaylist = null;
        breakAheadAt = backAheadAt = Long.MIN_VALUE;
        vetoFrom = vetoTo = Long.MIN_VALUE;
    }

    /** Whether anything is to be listened for: Broadcast mode on, and an intro in the folder or the programme wanted. */
    private boolean wanted() {
        return anyIntro && BoardPrefs.introsWanted(tv) || BoardPrefs.programmeWanted(tv);
    }

    /** The window's match: the board's, the build-up's found on the guide, or one of today's (null: none known). */
    @Nullable
    private Game gameOf(BreakWindows.Open o) {
        if (o == null || o.gameId == null) return null;
        Game b = board.boardGame();
        if (b != null && o.gameId.equals(b.id)) return b;
        if (soon != null && o.gameId.equals(soon.id)) return soon;
        for (Game g : board.gamesToday()) if (g != null && o.gameId.equals(g.id)) return g;
        return null;
    }

    // ---- the folder and the videos ----------------------------------------------------------------------------------------

    /** The folder listed again: now (sync, a moment's work) or off the main thread, at most once a minute. */
    private void relist(boolean sync) {
        long t = SystemClock.uptimeMillis();
        if (sync) {
            listedAt = t;
            File[] l = list();
            listing = l;
            anyIntro = IntroFiles.any(l);
            choices.clear();
            return;
        }
        if (listingNow || t - listedAt < FILES_MS) return;
        listedAt = t;
        listingNow = true;
        Exec.io(() -> {
            File[] l = list();
            boolean any = IntroFiles.any(l);
            measure(l);
            Exec.main(() -> {
                listingNow = false;
                listing = l;
                anyIntro = any;
                choices.clear();
            });
        });
    }

    private File[] list() {
        try {
            File d = tv.getExternalFilesDir(FOLDER);
            return d == null ? null : d.listFiles();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Off the main thread: each intro's length read from its file (once, and again if the file changes). */
    private void measure(File[] all) {
        if (all == null) return;
        for (String k : IntroKeys.KEYS) {
            for (File f : new File[]{IntroFiles.find(all, k + IntroFiles.UHD), IntroFiles.find(all, k + IntroFiles.HD)}) {
                if (f == null) continue;
                long size = f.length(), mod = f.lastModified();
                long[] known = lengths.get(f.getAbsolutePath());
                if (known != null && known[0] == size && known[1] == mod) continue;
                long ms = INTRO_MS;
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(f.getAbsolutePath());
                    String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (d != null) ms = Long.parseLong(d.trim());
                } catch (RuntimeException e) {
                    ms = INTRO_MS;
                } finally {
                    try {
                        r.release();
                    } catch (Exception ignored) {
                        // let go either way
                    }
                }
                if (ms <= 0 || ms > 120_000L) ms = INTRO_MS;
                lengths.put(f.getAbsolutePath(), new long[]{size, mod, ms});
            }
        }
    }

    /** An intro's length (ms), as read from its file; INTRO_MS until it has been. */
    private long length(File f) {
        long[] known = f == null ? null : lengths.get(f.getAbsolutePath());
        return known == null ? INTRO_MS : known[2];
    }

    /** The video for a competition (4K where the TV's decoder plays it, else 1080), as the folder was last listed. */
    private IntroFiles.Choice choice(String key) {
        IntroFiles.Choice c = choices.get(key);
        if (c == null) {
            c = IntroFiles.pick(listing, key, IntroCodecs.uhd30());
            choices.put(key, c);
        }
        return c;
    }

    // ---- the build-up's match before the board has it ---------------------------------------------------------------------

    /** Once a minute, off the main thread: the match kicking off within the build-up that the channel shows (its guide). */
    private void lookSoon(Channel c, long now, long pictureNow) {
        if (looking || now - soonAt < SOON_MS) return;
        soonAt = now;
        List<Game> games = BreakWindows.soon(board.gamesToday(), pictureNow);
        if (games.isEmpty()) {
            soon = null;
            return;
        }
        looking = true;
        Library lib = Library.get(tv);
        String key = c.key;
        Exec.io(() -> {
            Game g = null;
            try {
                g = Matching.quietly(lib, c, now, games);
            } catch (RuntimeException ignored) {
                // nothing found this time
            }
            Game got = g;
            Exec.main(() -> {
                looking = false;
                if (!started || !key.equals(chKey)) return;
                if (got != null && (soon == null || !eq(got.id, soon.id))) note("the build-up's match on the channel: game " + got.id);
                soon = got;
                if (!BoardPrefs.handOn(tv)) ahead.remember(key, got);
            });
        });
    }

    // ---- the picture watched ----------------------------------------------------------------------------------------------

    private void startWatch() {
        if (watch.running()) return;
        proof.reset();
        quiet.reset();
        if (prog != null && prog.active()) {
            // begun again after the intro, inside the break: what it looks for now is the programme's return
            proof.inBreak();
            note("the break's programme is on: the picture watched for the programme's return");
        }
        regionAt = Long.MIN_VALUE / 4;
        spotTold = false;
        LiveTv.TAP.meter(quiet);
        watch.start();
        note("watching the picture for the break: the channel's logo (where its spot is lined up) and a black, silent"
                + " hand-over, a break only with proof (no logo after the hand-over, or the logo gone 10 s)");
    }

    private void stopWatch(String why) {
        if (!watch.running()) return;
        watch.stop();
        LiveTv.TAP.meter(null);
        note("stopped watching the picture: " + why);
    }

    private final PictureWatch.Source source = new PictureWatch.Source() {
        @Override public SurfaceView picture() {
            View v = tv.live.picture();
            return v instanceof SurfaceView ? (SurfaceView) v : null;
        }

        @Override public int[] videoPixels() {
            ExoPlayer p = tv.live.player();
            VideoSize v = p == null ? VideoSize.UNKNOWN : p.getVideoSize();
            px[0] = v.width;
            px[1] = v.height;
            return px;
        }

        @Override public float[] logoRegion() {
            float[] r = spot();
            proof.spot(r != null);
            return r;
        }
    };

    /** The channel's logo spot and its reference (LogoWatch.region) as lined up, read again every SPOT_MS; null for none. */
    @Nullable
    private float[] spot() {
        long t = SystemClock.uptimeMillis();
        if (t - regionAt >= SPOT_MS) {
            regionAt = t;
            Channel ch = tv.live.channel();
            CoverSpot s = ch == null ? null : CoverSpots.get(tv, CoverHere.id(tv, ch));
            float[] r = s == null ? null : LogoWatch.region(s.left, s.top, s.width, s.height);
            if ((r == null) != (region == null) || !spotTold) {
                spotTold = true;
                note(r != null ? "the channel's logo watched in its spot (the logo cover's)"
                        : "no logo spot lined up on this channel (or none that fits): its logo isn't watched, so the"
                        + " picture black and silent must last " + BreakProof.BARE_SILENT_MS / 1000 + " s");
            }
            region = r;
        }
        return region;
    }

    private final PictureWatch.Sink sink = new PictureWatch.Sink() {
        @Override public void whole(boolean isBlack, long at) {
            int sound = BlackWatch.SOUND_UNKNOWN;
            if (isBlack) {
                long since = proof.blackSince() >= 0 ? proof.blackSince() : at;
                sound = quiet.around(since - SOUND_AHEAD_MS, at, proof.quietMs(), SystemClock.uptimeMillis());
            }
            proved(proof.whole(isBlack, sound, at), at);
        }

        @Override public void logo(float[] measures, long at) {
            proved(proof.logo(LogoWatch.judge(measures), at), at);
        }

        @Override public void unread(String why) {
            note("the picture can't be copied (" + why + "): only the channel's cues can tell of a break");
        }
    };

    /**
     * What BreakProof made of a copy at (its clock): a break signalled, the programme back, or nothing; a break the
     * look-ahead saw end too soon let go.
     */
    private void proved(int what, long at) {
        if (what == BreakProof.BREAK) {
            long now = System.currentTimeMillis();
            if (now >= vetoFrom && now <= vetoTo) {
                note("  nothing: the look-ahead saw the programme back too soon after it for an ad break");
                return;
            }
            signal("picture " + at, proof.words(), now);
        } else if (what == BreakProof.BACK) {
            back(proof.words());
        }
    }

    // ---- the look-ahead's -----------------------------------------------------------------------------------------------

    private final AheadWatch.Host aheadHost = new AheadWatch.Host() {
        @Override public void breakAhead(long at, String words) {
            BreakIntros.this.breakAhead(at, words);
        }

        @Override public void backAhead(long at, String words) {
            BreakIntros.this.backAhead(at, words);
        }

        @Override public boolean introsThere() {
            return BoardPrefs.introsWanted(tv) && (listedAt == Long.MIN_VALUE / 4 || anyIntro) || BoardPrefs.programmeWanted(tv);
        }

        @Override public void note(String words) {
            BreakIntros.this.note(words);
        }
    };

    /** A break the look-ahead proved, beginning at on the player's clock: its intro timed to end as the break shows. */
    private void breakAhead(long at, String words) {
        if (!started) return;
        breakAheadAt = at;
        long now = System.currentTimeMillis(), wall = ahead.wallAt(at);
        if (wall == Long.MIN_VALUE) return;
        BreakWindows.Open o = open;
        IntroFiles.Choice f = o != null && o.open() && o.key != null && BoardPrefs.introsWanted(tv) ? choice(o.key) : null;
        boolean alone = (f == null || f.file == null) && BoardPrefs.programmeWanted(tv);
        // the programme alone: its own dip to black timed to the break
        long len = alone ? 0L : f == null || f.file == null ? INTRO_MS : length(f.file);
        if (LookAhead.introAt(wall, now, len, alone ? BreakProgramme.DIP_MS : LEAD_MS, SPARE_MS) < 0) {
            note("look-ahead: " + words + ", showing in " + secs(Math.max(0, wall - now)) + " s: too soon for the whole"
                    + " intro, so the picture's own watch takes it as it shows");
            return;
        }
        signal("ahead " + at, "look-ahead: " + words, wall, at);
    }

    /**
     * The programme back after a break, as the look-ahead saw it (at: the player's clock): told on (the highlights to
     * come), and the next signal a new break. Back within LookAhead.SHORT_MS of the break: no ad break; its intro, still
     * waiting, goes, and the picture's own proof of it is let go.
     */
    private void backAhead(long at, String words) {
        if (!started) return;
        backAheadAt = at;
        long now = System.currentTimeMillis(), wall = ahead.wallAt(at);
        boolean tooShort = LookAhead.tooShort(breakAheadAt, at);
        note("look-ahead: " + words + (wall == Long.MIN_VALUE ? "" : ", showing in " + secs(Math.max(0, wall - now)) + " s")
                + (tooShort ? ", " + secs(at - breakAheadAt) + " s after the break began: too soon for an ad break" : ""));
        if (wall != Long.MIN_VALUE && backTo != null) backTo.back(wall);
        // the break's programme hands back just as it shows
        if (wall != Long.MIN_VALUE && prog != null && prog.active()) prog.backAt(wall);
        if (tooShort) {
            long from = ahead.wallAt(breakAheadAt);
            vetoFrom = (from == Long.MIN_VALUE ? now : from) - VETO_BEFORE_MS;
            vetoTo = (wall == Long.MIN_VALUE ? now : wall) + VETO_AFTER_MS;
            Pending p = pending;
            if (p != null && p.display != Long.MIN_VALUE && now < p.startAt) drop("the look-ahead saw the programme back first");
        }
        gate.back();
    }

    // ---- the channel's cues -----------------------------------------------------------------------------------------------

    private final Player.Listener heard = new Player.Listener() {
        @Override public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
            if (!started) return;
            try {
                ahead.timeline();
                playlist();
            } catch (RuntimeException e) {
                note("the playlist's cues couldn't be read: " + e.getClass().getSimpleName());
            }
        }

        @Override public void onRenderedFirstFrame() {
            if (started) ahead.firstFrame();
        }

        @Override public void onMetadata(@NonNull Metadata m) {
            if (!started) return;
            try {
                metadata(m);
            } catch (RuntimeException e) {
                note("a cue couldn't be read: " + e.getClass().getSimpleName());
            }
        }
    };

    /** A live HLS playlist refreshed: its cues against the playhead (HlsCues). */
    private void playlist() {
        ExoPlayer p = tv.live.player();
        if (p == null) return;
        Object m = p.getCurrentManifest();
        if (!(m instanceof HlsManifest)) return;
        HlsMediaPlaylist pl = ((HlsManifest) m).mediaPlaylist;
        if (pl == null || pl == lastPlaylist) return;
        lastPlaylist = pl;
        if (!wanted()) return;
        int n = pl.segments.size();
        long[] starts = new long[n], lens = new long[n];
        for (int i = 0; i < n; i++) {
            HlsMediaPlaylist.Segment s = pl.segments.get(i);
            starts[i] = s.relativeStartTimeUs;
            lens[i] = s.durationUs;
        }
        long positionUs = p.getCurrentPosition() * 1000L;
        List<HlsCues.Cue> found = HlsCues.find(pl.tags, starts, lens, pl.mediaSequence,
                pl.hasProgramDateTime ? pl.startTimeUs : HlsCues.UNSET, positionUs);
        long now = System.currentTimeMillis();
        for (HlsCues.Cue c : found) cue(c, now);
    }

    private void cue(HlsCues.Cue c, long now) {
        Integer was = cues.get(c.id);
        String id = "hls " + c.id;
        if (c.kind == HlsCues.OUT) {
            if (was == null) {
                cues.put(c.id, DONE);
                if (!c.ahead()) {
                    note("cue: " + c + ": already behind the playhead, so nothing");
                    return;
                }
                signal(id, "the playlist's cue " + c.tag + " [" + c.id + "]", now + c.untilUs / 1000L);
            } else if (pending != null && pending.id.equals(id) && c.ahead()) {
                // the same cue in the next refresh: its time again (moved, it is timed again)
                signal(id, "the playlist's cue " + c.tag + " [" + c.id + "]", now + c.untilUs / 1000L);
            }
            return;
        }
        if (was != null && was == DONE) return;
        if (c.ahead()) {
            cues.put(c.id, AHEAD);
            // the break's programme hands back as the cue reaches the screen
            if (prog != null && prog.active()) prog.backAt(now + c.untilUs / 1000L);
            return;
        }
        cues.put(c.id, DONE);
        back("the playlist's cue " + c.tag + " [" + c.id + "]: the programme back");
    }

    /** An MPEG-TS stream's SCTE-35 (its metadata track, LiveSelector): a splice_insert out is a break. */
    private void metadata(Metadata m) {
        for (int i = 0; i < m.length(); i++) {
            Metadata.Entry e = m.get(i);
            if (e instanceof SpliceInsertCommand) {
                splice((SpliceInsertCommand) e, m.presentationTimeUs);
            } else if (e instanceof TimeSignalCommand && wanted()) {
                note("signal: SCTE-35 time_signal at " + ((TimeSignalCommand) e).playbackPositionUs + " µs: logged only");
            }
        }
    }

    private void splice(SpliceInsertCommand s, long presentationTimeUs) {
        if (!wanted()) return;
        ExoPlayer p = tv.live.player();
        SpliceCues.Read r = SpliceCues.of(s, presentationTimeUs, p == null ? Scte35.UNSET : periodPositionUs(p));
        String what = "SCTE-35 splice_insert " + s.spliceEventId;
        if (r.kind == Scte35.CANCELLED) {
            note("signal: " + what + " cancelled");
            if (pending != null && pending.id.equals(r.id)) drop("the channel cancelled its cue");
            return;
        }
        if (!r.timed && !s.spliceImmediateFlag) note("signal: " + what + ": its splice time can't be read, so taken as now");
        long now = System.currentTimeMillis(), ms = r.untilUs / 1000L;
        if (r.kind == Scte35.OUT) {
            signal(r.id, what + " (out" + (s.spliceImmediateFlag ? ", at once" : "") + ")", now + ms);
            return;
        }
        String in = what + " (in): the programme back";
        if (ms > 500L && prog != null && prog.active()) prog.backAt(now + ms);
        if (ms <= 500L) back(in);
        else h.postDelayed(() -> back(in), ms);
    }

    /** The playhead in the period's time, as the metadata's times are: the window's position and its place in the period. */
    private long periodPositionUs(ExoPlayer p) {
        long pos = p.getCurrentPosition() * 1000L;
        Timeline t = p.getCurrentTimeline();
        int i = p.getCurrentMediaItemIndex();
        if (t.isEmpty() || i < 0 || i >= t.getWindowCount()) return pos;
        return pos + t.getWindow(i, window).positionInFirstPeriodUs;
    }

    private final Timeline.Window window = new Timeline.Window();

    // ---- a break, and its intro -------------------------------------------------------------------------------------------

    /** A break signalled: what, in words; at spliceAt (the wall clock as the picture has it); id the same cue seen again. */
    private void signal(String id, String what, long spliceAt) {
        signal(id, what, spliceAt, Long.MIN_VALUE);
    }

    /** As above; display, for a break seen ahead, where it begins on the player's clock (MIN_VALUE for others). */
    private void signal(String id, String what, long spliceAt, long display) {
        long now = System.currentTimeMillis();
        if (pending != null && pending.id.equals(id)) {
            if (Math.abs(pending.spliceAt - spliceAt) > 500L) {
                note("signal: " + what + " moved: the break in " + secs(spliceAt - now) + " s");
                time(pending, spliceAt, now);
                h.removeCallbacks(due);
                h.postDelayed(due, Math.max(0, pending.startAt - now));
            }
            return;
        }
        note("signal: " + what + (spliceAt - now > 500L ? ", the break in " + secs(spliceAt - now) + " s" : ""));
        BreakWindows.Open o = open;
        if (o == null || !o.open()) {
            note("  nothing: outside the windows (" + (o == null ? "not read yet" : o.why) + ")");
            return;
        }
        if (prog != null && prog.active()) {
            // a hand-over between two ads inside the break: the break's programme already fills it
            note("  nothing: the break's programme is on");
            return;
        }
        boolean progOk = BoardPrefs.programmeWanted(tv) && o.gameId != null;
        File file = null;
        String fileWords;
        if (!BoardPrefs.introsWanted(tv)) {
            fileWords = "break intros switched off";
        } else if (o.key == null) {
            fileWords = "the match's competition has no intro of its own";
        } else {
            IntroFiles.Choice f = choice(o.key);
            file = f.file;
            fileWords = f.words;
        }
        if (file == null && !progOk) {
            note("  nothing: " + fileWords);
            return;
        }
        if (pending != null && now <= pending.deadline) {
            note(Math.abs(spliceAt - pending.spliceAt) <= BreakGate.JOIN_MS ? "  the same break as the one whose intro waits"
                    : "  another break while one waits: the first kept");
            return;
        }
        int g = gate.signal(spliceAt);
        if (g != BreakGate.PLAY) {
            note("  nothing: " + BreakGate.words(g));
            return;
        }
        if (pending != null) drop("its break went by");
        Pending p = new Pending(id, what, file);
        p.display = display;
        time(p, spliceAt, now);
        pending = p;
        heldWhy = "";
        note("  the " + BreakWindows.name(o.which) + "'s " + (file != null ? "intro, " + fileWords
                : "programme alone (" + fileWords + ")") + (p.startAt > now
                ? ": in " + secs(p.startAt - now) + " s, to " + (file != null ? "end" : "be black") + " as the break starts"
                : ": now"));
        h.removeCallbacks(due);
        h.postDelayed(due, Math.max(0, p.startAt - now));
    }

    /** When the intro starts: so it ends as the break starts, with warning enough; else at once. */
    private void time(Pending p, long spliceAt, long now) {
        // the programme alone: only its own dip to black before the break
        long len = p.file == null ? 0L : length(p.file);
        long lead = p.file == null ? BreakProgramme.DIP_MS : LEAD_MS;
        p.spliceAt = spliceAt;
        p.startAt = spliceAt - now >= len + lead + SPARE_MS ? spliceAt - len - lead : now;
        p.deadline = Math.max(spliceAt, now) + LATE_MS;
    }

    /** The programme is back (its logo again, a cue in): the next signal is a new break; an intro still waiting goes. */
    private void back(String what) {
        if (!started) return;
        note("signal: " + what);
        gate.back();
        if (pending != null && pending.spliceAt <= System.currentTimeMillis()) drop("the programme came back first");
        // the match always wins: the break's programme ends now
        if (prog != null && prog.active()) prog.backNow(what);
    }

    /** The intro waiting: started when its moment has come and nothing holds it back, let go when too late. */
    private void consider(long now) {
        Pending p = pending;
        if (p == null || !started) return;
        if (now > p.deadline) {
            drop("its break went by" + (heldWhy.isEmpty() ? "" : " while " + heldWhy));
            return;
        }
        if (now < p.startAt) {
            h.removeCallbacks(due);
            h.postDelayed(due, p.startAt - now);
            return;
        }
        BreakWindows.Open o = open;
        if (o == null || !o.open()) {
            drop("its window closed (" + (o == null ? "break intros paused" : o.why) + ")");
            return;
        }
        String held = held();
        if (held != null) {
            if (!held.equals(heldWhy)) {
                heldWhy = held;
                note("the intro waits: " + held);
            }
            h.removeCallbacks(due);
            h.postDelayed(due, HELD_MS);
            return;
        }
        IntroFiles.Choice f = p.file == null || o.key == null || !BoardPrefs.introsWanted(tv) ? null : choice(o.key);
        File file = f == null ? null : f.file;
        if (file == null && !(BoardPrefs.programmeWanted(tv) && o.gameId != null)) {
            drop("no intro video for the competition now");
            return;
        }
        pending = null;
        heldWhy = "";
        h.removeCallbacks(due);
        playBreak(file, o, p.what + ", in the " + BreakWindows.name(o.which), p.spliceAt, p.id);
    }

    /** What holds an intro back now, or null for nothing. */
    private String held() {
        if (overlay != null) return "an intro is playing";
        if (prog != null) return "the break's programme is on";
        if (tv.live.state() != LiveTv.PLAYING) return "the channel isn't playing";
        if (!plain.getAsBoolean()) return "something is over the picture (a panel, a menu, a question or another screen)";
        String b = board.introHeld();
        return b.isEmpty() ? null : b;
    }

    private void drop(String why) {
        if (pending == null) return;
        note("the intro for " + pending.what + " let go: " + why);
        pending = null;
        heldWhy = "";
        h.removeCallbacks(due);
    }

    /** By hand (Play intro now): the intro alone, its reveal as it always was. */
    private void play(File f, String key, String why) {
        gate.played(System.currentTimeMillis());
        stopWatch("an intro plays");
        note("playing " + f.getName() + " (" + key + "): " + why);
        overlayKey = chKey;
        IntroOverlay o = new IntroOverlay(tv, root, f, overlayHost);
        overlay = o;
        o.start();
    }

    /**
     * A break: its intro (f; null for none), then its programme with what was gathered for the window's match (none when
     * nothing was, or Highlights and Stats in breaks are off): made now, under the intro, its first clip cued while the
     * intro plays, taking over at the intro's end; with no intro, on its own at once. breakAt: when the break begins on
     * the screen; id: what signalled it (a cue's break will be told its end).
     */
    private void playBreak(@Nullable File f, BreakWindows.Open o, String why, long breakAt, String id) {
        long now = System.currentTimeMillis();
        gate.played(now);
        overlayKey = chKey;
        Game g = BoardPrefs.programmeWanted(tv) ? gameOf(o) : null;
        BreakPrep.Ready r = g == null ? null : prep.ready(o.which, g, now);
        if (BoardPrefs.programmeWanted(tv)) {
            note(r == null ? "the break's programme: nothing gathered for " + (g == null ? "the window's match" : "game " + g.id)
                    : r.any() ? "the break's programme: " + r.pages.size() + " stats pages, " + r.clips.size() + " highlights"
                    + (r.music != null ? ", music" : "") + (r.missing.isEmpty() ? "" : " (left out: " + String.join("; ", r.missing) + ")")
                    : "the break's programme: nothing to play" + (r.missing.isEmpty() ? "" : " (" + String.join("; ", r.missing) + ")"));
        }
        if (r != null && !r.any()) r = null;
        if (f == null && r == null) return;
        if (r != null) {
            ExoPlayer live = tv.live.player();
            String budget = live == null ? "no live player" : IntroOverlay.budget(live.getVideoFormat());
            boolean clips = BoardPrefs.breakClipsOn(tv) && !r.clips.isEmpty();
            if (clips && budget != null) note("the break's programme: no highlights (two pictures at once: " + budget + "), the stats only");
            // whether anything will see the programme come back: the look-ahead, the channel's logo, the channel's cues
            boolean blind = !ahead.reading() && !proof.watched() && !id.startsWith("hls ") && !id.startsWith("splice ");
            prog = new BreakProgramme(tv, root, r, o.which, breakAt, blind, clips && budget == null, progHost);
        }
        if (f != null) {
            stopWatch("an intro plays");
            note("playing " + f.getName() + " (" + o.key + "): " + why);
            IntroOverlay ov = new IntroOverlay(tv, root, f, overlayHost);
            overlay = ov;
            ov.start();
            if (prog != null && prog.waiting()) h.postDelayed(arm, ARM_MS);
        } else {
            note("the break's programme, no intro: " + why);
            prog.startFresh();
        }
    }

    private final Runnable arm = () -> {
        if (prog != null && prog.waiting()) prog.arm();
    };

    private final BreakProgramme.Host progHost = new BreakProgramme.Host() {
        @Override public ExoPlayer live() {
            return tv.live.player();
        }

        @Override public boolean passedThrough() {
            return tv.live.soundPassedThrough();
        }

        @Override public void covering(boolean on) {
            h.post(covered);
        }

        @Override public void done(String why) {
            note("the break's programme ended: " + why);
            if (prog != null && !prog.active()) prog = null;
            h.removeCallbacks(arm);
            h.post(covered);
        }

        @Override public void played(String videoId) {
            prep.played(videoId);
        }

        @Override public void note(String words) {
            BreakIntros.this.note("programme: " + words);
        }
    };

    private final IntroOverlay.Host overlayHost = new IntroOverlay.Host() {
        @Override public ExoPlayer live() {
            return tv.live.player();
        }

        @Override public boolean passedThrough() {
            return tv.live.soundPassedThrough();
        }

        @Override public void covering(boolean on) {
            // told after, never inside what the overlay is doing
            h.post(covered);
        }

        @Override public void done(boolean played, String why) {
            note(played ? "the intro played: " + why : "the intro ended: " + why);
            if (overlay != null && !overlay.active()) overlay = null;
            // the intro couldn't play to its end (Back, a key and the rest end the programme first): the programme alone;
            // played to its end without handing on (the live player changed under it): none
            if (!played && prog != null && prog.waiting()) {
                h.post(() -> {
                    if (prog != null && prog.waiting() && overlay == null) prog.startFresh();
                });
            } else if (played && prog != null && prog.waiting()) {
                prog.cancel("the intro ended over another live player");
            }
            h.post(covered);
        }

        @Override public boolean follows() {
            return prog != null && prog.waiting();
        }

        @Override public void handOn(float liveVolume, boolean audioOff) {
            h.removeCallbacks(arm);
            if (prog != null && prog.waiting()) prog.handOn(liveVolume, audioOff);
        }

        @Override public void note(String words) {
            BreakIntros.this.note("intro: " + words);
        }
    };

    // ---- small things -----------------------------------------------------------------------------------------------------

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String secs(long ms) {
        return String.format(Locale.UK, "%.1f", ms / 1000.0);
    }

    private void note(String words) {
        Log.i(TAG, words);
        // kept in the app's own log too (memlog.txt), so a break that came to nothing can be read back afterwards
        MemLog.note(tv, "break " + words);
    }
}
