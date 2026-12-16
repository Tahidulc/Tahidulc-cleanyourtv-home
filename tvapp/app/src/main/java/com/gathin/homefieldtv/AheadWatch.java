package com.gathin.homefieldtv;

import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.UriUtil;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;

import com.gathin.homefieldtv.breaks.AheadProof;
import com.gathin.homefieldtv.breaks.LookAhead;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.SegmentTee;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;
import com.gathin.homefieldtv.sports.Matching;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The break intros' look-ahead (BreakIntros): Scoreboard menu → Before kick-off → Look ahead for breaks, with Break
 * intros on. A channel showing a match around now (the board's game, the build-up's look, or a look of its own as the
 * stream starts: Matching, as the board's) has its live HLS started further behind its live edge (AheadSource: decided
 * as it starts, never moved while it plays), so the segments the player has loaded run ahead of the picture. While a
 * break window is open, and the channel plays, they are read as they load (AheadReader, from SegmentTee: the player's
 * own bytes) and proved (AheadProof, BreakProof's rules) before they show: a break is told with where it begins on the
 * player's clock, so its intro can end as it starts, and the programme's return too. The scoreboard waits as much
 * longer (InStep.ahead, from the player's own start). Each step to the log, "look-ahead: ..." (adb logcat -s HFBreak).
 *
 * <p>Main thread, but begin() (the player's loading thread: only handed to the reader).
 */
@OptIn(markerClass = UnstableApi.class)
final class AheadWatch implements AheadReader.Host, SegmentTee.Sink {
    /** BreakIntros, told on the main thread. */
    interface Host {
        /** A break proved ahead, beginning at (the player's clock, ms), in words. */
        void breakAhead(long at, String words);

        /** The programme back after one, seen ahead (the player's clock, ms). */
        void backAhead(long at, String words);

        /**
         * Whether a break could get anything at all: an intro (Break intros on, videos in the folder, true until it has been
         * listed), or its programme (Highlights or Stats in breaks on).
         */
        boolean introsThere();

        void note(String words);
    }

    /** A channel found to show no match is looked at again after this long. */
    static final long NO_GAME_MS = 15 * 60_000L;
    /** Readings further apart than this on the player's clock (or going back) leave a gap: the proof starts again. */
    static final long GAP_MS = 1_500L;
    /** How far ahead the readings are, and the gaps: written to the log at most this often. */
    static final long TELL_MS = 60_000L;

    private final TvActivity tv;
    private final BoardLayer board;
    private final Host host;
    private final AheadReader reader = new AheadReader(this);
    private final AheadProof proof;
    private final LookAhead.Segments segments = new LookAhead.Segments();
    private final Timeline.Window window = new Timeline.Window();

    /** The stream playing, as planned when it started (null: none planned). */
    private AheadSource.Plan current;
    /** The playlist last mapped; the last segment read, where it began and ended (the player's clock). */
    private HlsMediaPlaylist mapped;
    private long lastStart = Long.MIN_VALUE, lastEnd = Long.MIN_VALUE;
    private boolean spot;
    private long toldAt = Long.MIN_VALUE / 4;
    private int gaps, unknown;
    /** Channels found to show a match today (their key: its kick-off, 0 for none known), and those found to show none. */
    private final Map<String, Long> games = new HashMap<>(), noGame = new HashMap<>();

    AheadWatch(TvActivity tv, BoardLayer board, Host host) {
        this.tv = tv;
        this.board = board;
        this.host = host;
        proof = new AheadProof(w -> host.note("look-ahead: " + w));
    }

    // ---- the stream's start (LiveTv.prepare) ----------------------------------------------------------------------------

    /**
     * A live stream about to start on channel c (hls: its HLS form): the plan for it, or null for none (the stream as it
     * always was). On when Broadcast mode and the switch are, something could fill a break (an intro, its highlights or
     * stats: Host.introsThere), and the channel shows a match around now, as known now or
     * found (off the main thread) before the stream's window comes. Quick: a look, never a wait.
     */
    @Nullable AheadSource.Plan plan(@Nullable Channel c, boolean hls) {
        stopReading("another stream started");
        current = null;
        mapped = null;
        segments.clear();
        proof.reset();
        lastStart = lastEnd = Long.MIN_VALUE;
        if (c == null) return null;
        if (!hls || !BoardPrefs.broadcastOn(tv) || !BoardPrefs.lookAheadOn(tv) || !host.introsThere()) {
            InStep.ahead(c.key, 0);
            return null;
        }
        long now = System.currentTimeMillis();
        int[] b = PlayerPrefs.bufferMs(true, PlayerPrefs.buffer(tv, true));
        AheadSource.Plan p;
        if (LookAhead.gameNear(kickoff(c.key), now)) {
            p = new AheadSource.Plan(c.key, AheadSource.Plan.YES, b[0], b[1]);
        } else {
            Long no = noGame.get(c.key);
            List<Game> near = no != null && now - no < NO_GAME_MS ? null : LookAhead.near(board.gamesToday(), now);
            if (near == null || near.isEmpty()) {
                InStep.ahead(c.key, 0);
                return null;
            }
            p = new AheadSource.Plan(c.key, AheadSource.Plan.UNKNOWN, b[0], b[1]);
            look(c, near, p, now);
        }
        current = p;
        return p;
    }

    /** Off the main thread: the channel's match among those near now, for the stream starting (and its next start). */
    private void look(Channel c, List<Game> near, AheadSource.Plan p, long now) {
        Library lib = Library.get(tv);
        String key = c.key;
        Exec.io(() -> {
            Game g = null;
            try {
                g = Matching.quietly(lib, c, now, near);
            } catch (RuntimeException ignored) {
                // nothing found this time
            }
            // read by the stream as its window comes, if it hasn't come yet
            p.state = g != null ? AheadSource.Plan.YES : AheadSource.Plan.NO;
            Game got = g;
            Exec.main(() -> {
                if (got != null) remember(key, got);
                else noGame.put(key, System.currentTimeMillis());
            });
        });
    }

    /**
     * The match a channel shows (the board's, the build-up's): kept for its next start, today and after a restart; with
     * Look ahead for breaks off, nothing kept.
     */
    void remember(@Nullable String key, @Nullable Game g) {
        if (key == null || key.isEmpty() || g == null || g.kickoff <= 0 || !BoardPrefs.lookAheadOn(tv)) return;
        noGame.remove(key);
        Long was = games.get(key);
        if (was != null && was == g.kickoff) return;
        games.put(key, g.kickoff);
        BoardPrefs.setAheadGame(tv, key, g.kickoff);
    }

    private long kickoff(String key) {
        Long k = games.get(key);
        if (k == null) {
            k = BoardPrefs.aheadGame(tv, key);
            games.put(key, k);
        }
        return k;
    }

    /** The player's loading thread: a segment opened, handed to the reader (which takes it only while it reads). */
    @Nullable @Override public SegmentTee.Copy begin(String key) {
        return reader.begin(key);
    }

    // ---- the player's events (BreakIntros' listener) ----------------------------------------------------------------------

    /** The stream's window, as it came or was refreshed: the start chosen told once, the segments mapped while reading. */
    void timeline() {
        AheadSource.Plan p = current;
        if (p == null) return;
        LookAhead.Choice c = p.choice;
        if (c != null && !p.told) {
            p.told = true;
            say(c.words + (c.on && c.extraMs > 0 ? "; the scoreboard waits " + secs(c.extraMs) + " s more" : ""));
        }
        if (reader.running()) map();
    }

    /** The stream's first frame: where it really started, against the plan (the scoreboard goes by what was measured). */
    void firstFrame() {
        AheadSource.Plan p = current;
        if (p == null || p.checked || !p.on()) return;
        p.checked = true;
        LookAhead.Choice c = p.choice;
        long at = playhead();
        if (at == Long.MIN_VALUE || c == null) return;
        long planned = c.extraMs, measured = LookAhead.started(p.usualAt, at, planned);
        if (measured == planned) return;
        InStep.ahead(p.key, measured);
        say("the picture started " + secs(measured) + " s later than the player would have started it (" + secs(planned)
                + " s planned): the scoreboard waits " + secs(measured) + " s more");
    }

    // ---- reading (each of the board's seconds) ------------------------------------------------------------------------

    /**
     * BreakIntros' second: reading while a break window is open (with an intro to play) on a stream started further
     * behind, the channel playing live; region the logo's spot as lined up (LogoWatch.region), or null.
     */
    void step(boolean windowOpen, @Nullable float[] region) {
        reader.region(region);
        spot = region != null;
        AheadSource.Plan p = current;
        if (p == null || !p.on()) {
            stopReading("no look-ahead on this stream");
            return;
        }
        String idle = !windowOpen ? "outside the windows" : tv.live.state() != LiveTv.PLAYING ? "the channel isn't playing"
                : tv.live.behind() ? "moved back from live" : null;
        if (idle == null) startReading();
        else stopReading(idle);
    }

    /** The live screen went, or the intros were switched off: no more reading (the stream plays on where it is). */
    void stop(String why) {
        stopReading(why);
    }

    /** Look ahead for breaks switched off: no more reading; the stream playing stays where it is until it starts again. */
    void off() {
        boolean was = reader.running();
        stopReading("look ahead for breaks switched off");
        AheadSource.Plan p = current;
        if (p != null && p.on()) say("the stream plays on as far behind as it started, until the channel starts again");
        else if (!was) say("look ahead for breaks switched off");
    }

    boolean reading() {
        return reader.running();
    }

    private void startReading() {
        if (reader.running()) return;
        proof.gap();
        lastStart = lastEnd = Long.MIN_VALUE;
        mapped = null;
        map();
        reader.start();
        say("reading the stream's segments as they load, before they show (some keyframes and the sound, on a thread of"
                + " its own at the lowest priority)");
    }

    private void stopReading(String why) {
        if (!reader.running()) return;
        reader.stop();
        say("stopped reading ahead: " + why);
    }

    /** The playlist the player has now: where each of its segments falls on the player's clock, and how long it is. */
    private void map() {
        ExoPlayer pl = tv.live.player();
        if (pl == null) return;
        Timeline t = pl.getCurrentTimeline();
        int i = pl.getCurrentMediaItemIndex();
        if (t.isEmpty() || i < 0 || i >= t.getWindowCount()) return;
        t.getWindow(i, window);
        HlsMediaPlaylist mp = window.manifest instanceof HlsManifest ? ((HlsManifest) window.manifest).mediaPlaylist : null;
        if (mp == null || mp == mapped) return;
        mapped = mp;
        map(segments, mp, window.positionInFirstPeriodUs / 1000L);
    }

    /**
     * A playlist's segments put on the player's clock: the window's start there (ms) and each one's start in the window,
     * by the key its load has (its address as the player asks for it, and where in it for a byte range: SegmentTee).
     */
    static void map(LookAhead.Segments into, HlsMediaPlaylist mp, long windowStartMs) {
        for (HlsMediaPlaylist.Segment s : mp.segments) {
            into.put(LookAhead.key(UriUtil.resolve(mp.baseUri, s.url), s.byteRangeOffset, s.byteRangeLength),
                    windowStartMs + s.relativeStartTimeUs / 1000L, s.durationUs / 1000L);
        }
    }

    // ---- the reader's (AheadReader.Host) --------------------------------------------------------------------------------

    /** A segment read: its readings put on the player's clock and proved. */
    @Override public void read(AheadReader.Segment s) {
        if (!reader.running() || current == null) return;
        long start = segments.at(s.key);
        if (start == Long.MIN_VALUE) {
            map();
            start = segments.at(s.key);
        }
        if (start == Long.MIN_VALUE) {
            // not the playlist playing (another rendition's, or a load taken up part way)
            unknown++;
            return;
        }
        long len = Math.max(0, segments.length(s.key));
        if (lastEnd != Long.MIN_VALUE && (start > lastEnd + GAP_MS || start < lastStart)) {
            gaps++;
            proof.gap();
        }
        lastStart = start;
        lastEnd = start + len;
        long playhead = playhead(), now = System.currentTimeMillis();
        if (playhead == Long.MIN_VALUE) return;
        tell(start - playhead);
        proof.spot(spot);
        programme(start, playhead, now);
        int r;
        if (s.quiet != null && s.heardTo > s.heardFrom) {
            long[] q = new long[s.quiet.length];
            for (int i = 0; i < q.length; i++) q[i] = start + s.quiet[i];
            r = proof.sound(start + s.heardFrom, start + s.heardTo, q);
        } else {
            r = proof.sound(start, start + len, null);
        }
        proved(r);
        for (AheadReader.Frame f : s.frames) proved(proof.frame(start + f.at, f.black, f.measures));
    }

    private void proved(int r) {
        if (r == AheadProof.BREAK) host.breakAhead(proof.breakAt(), proof.words());
        else if (r == AheadProof.BACK) host.backAhead(proof.backAt(), proof.words());
    }

    /** The reader's words (already "look-ahead: ..."). */
    @Override public void note(String words) {
        host.note(words);
    }

    private void say(String words) {
        host.note("look-ahead: " + words);
    }

    /** At most once a minute: how far ahead of the picture the segments are read, and what was missed. */
    private void tell(long aheadMs) {
        long t = SystemClock.uptimeMillis();
        if (t - toldAt < TELL_MS) return;
        toldAt = t;
        String w = "readings " + secs(aheadMs) + " s ahead of the picture";
        if (gaps > 0) w += ", " + gaps + " gap" + (gaps == 1 ? "" : "s") + " in them since (the proof started again)";
        if (unknown > 0) w += ", " + unknown + " segment" + (unknown == 1 ? "" : "s") + " not in the playlist playing";
        gaps = unknown = 0;
        say(w);
    }

    /** The guide's programme at the reading's time, for the titles rule (none of its breaks in its first two minutes). */
    private void programme(long t, long playhead, long now) {
        String key = current.key;
        long pictureAt = LookAhead.wallAt(t, playhead, now) - InStep.delayMs(tv, key);
        Guide.Schedule s = Library.get(tv).schedule(key);
        int i = s == null ? -1 : s.at(pictureAt);
        proof.programme(i >= 0 ? s.start[i] : -1, pictureAt, t);
    }

    // ---- the player's clock ---------------------------------------------------------------------------------------------

    /** The picture's moment on the player's clock (its period's time, ms); MIN_VALUE with none. */
    long playhead() {
        ExoPlayer p = tv.live.player();
        if (p == null) return Long.MIN_VALUE;
        Timeline t = p.getCurrentTimeline();
        int i = p.getCurrentMediaItemIndex();
        if (t.isEmpty() || i < 0 || i >= t.getWindowCount()) return Long.MIN_VALUE;
        t.getWindow(i, window);
        return window.positionInFirstPeriodUs / 1000L + p.getCurrentPosition();
    }

    /** When a moment on the player's clock shows (the wall clock, ms; a stall moves it later); MIN_VALUE with no player. */
    long wallAt(long display) {
        long ph = playhead();
        return ph == Long.MIN_VALUE ? Long.MIN_VALUE : LookAhead.wallAt(display, ph, System.currentTimeMillis());
    }

    private static String secs(long ms) {
        return String.format(Locale.UK, "%.1f", ms / 1000.0);
    }
}
