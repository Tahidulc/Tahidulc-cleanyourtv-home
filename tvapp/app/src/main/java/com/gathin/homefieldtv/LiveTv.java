package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;

import com.gathin.homefieldtv.captions.AudioTap;
import com.gathin.homefieldtv.engine.Catchup;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.History;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Names;
import com.gathin.homefieldtv.engine.PerfMarks;
import com.gathin.homefieldtv.engine.RecentChannels;
import com.gathin.homefieldtv.engine.StreamGate;
import com.gathin.homefieldtv.engine.Streams;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.engine.Versions;
import com.gathin.homefieldtv.engine.ZapAhead;
import com.gathin.homefieldtv.engine.ZapClock;
import com.gathin.homefieldtv.prefs.Abr;
import com.gathin.homefieldtv.prefs.Adaptive;
import com.gathin.homefieldtv.prefs.Afr;
import com.gathin.homefieldtv.prefs.Ladder;
import com.gathin.homefieldtv.prefs.Picture;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.prefs.PlayerSetup;
import com.gathin.homefieldtv.prefs.QualityPicks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The one live picture: the mini TV on Home and in the guide, and full screen when watching. One player, moved and
 * resized rather than started again, because a provider usually allows one stream at a time (and StreamGate closes the
 * stream before when the next one connects). A live MPEG-TS stream that drops is connected again by its own source
 * (LiveHttp) within a few hundred milliseconds, the picture playing on from what was kept; the tries below are for a
 * stream that can't be. How it goes is written to the memory log each minute and at each stall (PlayDiag). The stream's
 * address is never logged.
 *
 * <p>Settings → Player → Picture quality, as the phone plays it (Homefield 5.22). Adaptive (the default): the channel
 * picked stays on screen (its name, number, logo, guide, favourites, recents, scoreboard) while its picture follows the
 * connection through the channel's own versions (Ladder): a step down before it freezes, back up once steady, each step
 * quiet, with the last picture held on the SurfaceView (no shutter, no spinner, no message); a stream that fails is
 * tried again at once twice, then the same version from another playlist, then a step down, then again with back-off.
 * A fixed quality plays that version and only ever connects the same stream again. While a picture is on its way (a
 * start, a stall, between tries) the ring turns over it (LoadingRing), no words; only a stream that has truly failed says
 * so.
 *
 * <p>Behind live (catch-up): a programme from the provider's archive (Catchup), asked for again from wherever the remote
 * moves it to, going on into the next programme when one ends and back to live at the live edge; or, for a stream
 * whose own window reaches back minutes (HLS with a long window), a move inside it.
 *
 * <p>Subtitles over the full-screen picture (LiveSubs): the channel's own from the player's cues, or automatic ones made
 * on the TV from a copy of the sound taken in the player's sound chain (TAP).
 *
 * <p>One row per channel (Settings › Channels &amp; categories): a channel's quality versions are its Ladder at once
 * (Library.versions), its best first (4K, FHD, HD, SD) or the one picked by hand (QualityPicks, the Quality choice): one
 * that doesn't start or keeps stalling falls back to the next with a small note ("Playing ITV 1 HD: FHD wasn't
 * answering"), within the tries above; Picture quality's Adaptive still steps inside what was chosen (never above it).
 */
@OptIn(markerClass = UnstableApi.class)
final class LiveTv {
    static final int IDLE = 0, LOADING = 1, PLAYING = 2, RETRYING = 3, FAILED = 4;
    /** How often a programme from the archive is asked for again once it has played. */
    private static final int RETRIES = 4;
    private static final long STALL_MS = 15_000L;
    /** A copy stepped to that hasn't started this soon is taken as failed (the next copy is tried). */
    private static final long STEP_MS = 8_000L;
    /** A stream's own window counts as one to go back in from five minutes long. */
    static final long MIN_WINDOW_MS = 5 * 60_000L;
    /** Within a minute of now is live: the archive's newest minute may not be in it yet. */
    static final long LIVE_EDGE_MS = 60_000L;
    /** Previews: a still picture stands in for the stream, and its format for the player's. */
    static Bitmap previewStill;
    static int previewWidth, previewHeight;
    static float previewFps;
    /** Previews: the time the picture behind live is of. */
    static long previewShown = -1;
    /** The player's sound, heard by automatic subtitles while they listen (LiveSubs); one player at a time. */
    static final AudioTap TAP = new AudioTap();

    interface Listener {
        void liveChanged();
    }

    /**
     * A programme playing from the archive: the channel, the time the request started at, how far to ask for, and how far
     * into it the picture starts (an Xtream archive starts on the minute: moved on to the second asked for where the
     * stream can be moved in; one that can't plays from the start asked for).
     */
    private static final class Archive {
        final Channel channel;
        long from, end, offset;
        /** The older Xtream address (timeshift.php) in use; whether it has played (later errors pick up where it got to). */
        boolean older, played;
        int retries;

        Archive(Channel channel, long from, long end) {
            this.channel = channel;
            this.from = from;
            this.end = end;
        }

        /** Asked for again from t: the start of t's minute on an Xtream server (else its second), moved on to t. */
        void again(long t) {
            from = Catchup.requestAt(kind(channel), t, 0, 0);
            offset = Math.max(0, t - from);
        }
    }

    private final Context app;
    private final FrameLayout layer;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final View picture;
    private final TextView note;
    /** While the picture is on its way (starting, stalled, between tries), in place of words: the ring. */
    private final LoadingRing ring;
    private final List<Listener> listeners = new ArrayList<>();
    /** Others that hear the live player's own events (the break intros' cues: BreakIntros), on every player made. */
    private final List<Player.Listener> watchers = new ArrayList<>();
    private final Rect where = new Rect();
    private final Timeline.Window tw = new Timeline.Window();
    /** Subtitles over the full-screen picture: the channel's own, or made on this TV (Automatic). */
    final LiveSubs subs;
    private ExoPlayer player;
    /** The Wi-Fi kept at full speed while it plays (PlayLock). */
    private PlayLock lock;
    /*
     * No IMAX and no Enhance on live TV, its catch-up or its archive (the family's: "for films and TV shows only"): the
     * live player is never given video effects (no setVideoEffects, no OpenGL in its path) and never reframed.
     */
    private Channel cur;
    private int retries, state = IDLE;
    private boolean asHls;
    private long bufferingSince;
    private int videoW, videoH, rawW, rawH;
    /** This stream is the provider's HLS form of an MPEG-TS address (Adaptive), not yet seen playing; or it failed. */
    private boolean hlsTried, hlsRefused, everReady;
    /** The last HLS session a provider refused once it had played: its playlist, and when (elapsedRealtime; 0: none). */
    private String refusedList;
    private long refusedAt;
    /**
     * The picture's frames a second (the player's one frame listener): the stream's own, or measured from its frames
     * (FpsMeter); 0 until known. precise keeps 23.976 and 29.97 for Settings → Player → Match frame rate.
     */
    private final FpsMeter meter = new FpsMeter(this::measured);
    private int fpsStream = -1, fps;
    private float precise;
    /** A stream that played this long steadily starts its tries again from the first (one that keeps dropping waits longer each time). */
    private static final long STEADY_MS = 10_000L;
    /** Behind the live window: put back to live this many times in a row at most, then taken as dropped. */
    private int behindLive;
    /** Settings → Player → Picture quality, as last read (it is asked each second while a channel plays). */
    private int quality = -1;
    /** Catch-up: the archive playing (null: the live stream), moved back in the live stream's own window, paused. */
    private Archive arc;
    private boolean inWindow, held;
    /**
     * Settings → Player → Picture quality: the channel's versions (Ladder; the channel alone until they are found, off
     * the main thread) and the one playing. Null behind live (the archive is the archive's).
     */
    private Ladder ladder;
    private int ladderAsked;
    /** A step between the channel's versions under way: the channel stays on screen, its last picture held, no spinner. */
    private boolean stepping;
    /** A version to start on this once (played by its own key: a reminder's, the phone's), not kept as the one picked. */
    private Channel startOn;
    /** The stream that last reached the picture (a version that never has falls back to the next). */
    private Channel playedStream;
    /** The last note on a version fallen back to ("Playing ITV 1 HD: FHD wasn't answering"), for the tests. */
    String lastNote = "";
    private long steppedAt;
    /** The buffer, a second apart (oldest first), while it plays: a steady drain steps down before the picture freezes. */
    private final long[] buffered = new long[5];
    private int bufferedN;
    /** The stalls while it played (their starts, newest last), the one going on, failed tries up, a try up under way. */
    private final long[] stalls = new long[6];
    private int stallCount, failedUps;
    private long stallSince, upTriedAt;

    /** The channel changed to has drawn its first frame (its picture is up; until then the last one's is held). */
    private boolean framedNow;
    /**
     * The channels either side made ready ahead (ZapAhead) this long after a change's first frame (off the moment the
     * picture comes up); the one before's key, so the next change's way (on or back) is known; the live stream's address now
     * (its host only is compared: never logged).
     */
    static final long AHEAD_AFTER_MS = 400L;
    private String aheadPrev, liveUrl;
    private int lastDir = 1;
    private final Runnable ahead = this::ahead;
    /** Tests: the streams started (each prepared on the one player, never a new one), counted as prepare is called. */
    int streamsStarted;
    /** The break intros' look-ahead (BreakIntros: AheadWatch), asked as each live stream starts; null for none. */
    private AheadWatch look;

    /** The play log (PlayDiag): a line a minute while a channel plays, and one for each stall, in the memory log. */
    private final PlayDiag diag = new PlayDiag(this::note);
    /** Just put back to live from behind an HLS stream's window: the buffering that follows isn't the connection's stall. */
    private boolean catchingUp;
    /**
     * What really plays (TrackFormats: quality, HDR, sound from the tracks chosen), for the card's chips and the tag at the
     * top right; a new channel's first known counted (formatsStarted), Adaptive's steps between versions not.
     */
    private final FormatWatch formats;
    private int formatsStarted;

    private final Runnable retry = this::prepare;
    /** Played steadily for STEADY_MS: the tries start from the first again. */
    private final Runnable steady = () -> {
        retries = 0;
        behindLive = 0;
    };
    private final Runnable bufferTick = this::bufferTick;
    private final Runnable upCheck = this::tryUp;
    private final Runnable stallStep = this::stallStep;
    private final Runnable stallCheck = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            long limit = stepping ? STEP_MS : STALL_MS;
            if ((state == LOADING || stepping) && !held && bufferingSince > 0 && SystemClock.elapsedRealtime() - bufferingSince > limit) {
                // The provider's HLS form that never started: its MPEG-TS (only this channel; a slow start says
                // nothing of the playlist). Else the stream failed.
                if (arc == null && hlsTried && !everReady) refuseHls(false);
                else dropped();
                return;
            }
            h.postDelayed(this, 2000);
        }
    };

    LiveTv(Context c, FrameLayout layer) {
        this.app = c.getApplicationContext();
        this.layer = layer;
        // A new live screen: its first channel is the start's (PlayerSetup's cushion while StartQuiet holds).
        PlayerSetup.zapped(false);
        if (Exec.inline) {
            ImageView still = new ImageView(c);
            still.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (previewStill != null) still.setImageBitmap(previewStill);
            picture = still;
        } else {
            picture = new SurfaceView(c);
        }
        picture.setVisibility(View.GONE);
        layer.addView(picture, new FrameLayout.LayoutParams(1, 1));
        note = new TextView(c);
        note.setTypeface(Type.face(Type.MEDIUM));
        note.setTextColor(Dark.TEXT);
        note.setGravity(Gravity.CENTER);
        note.setVisibility(View.GONE);
        layer.addView(note, new FrameLayout.LayoutParams(1, 1));
        // A plain small spinner, only for a picture genuinely stuck (no logo, nothing for a change: LoadingRing).
        ring = new LoadingRing(c);
        layer.addView(ring, new FrameLayout.LayoutParams(1, 1));
        subs = new LiveSubs(c, layer);
        subs.again = this::subsAgain;
        formats = new FormatWatch(app, (now, tag) -> {
            if (tag) formatsStarted++;
            rememberMarks();
            tell();
        });
    }

    /**
     * The channel playing live's real boxes kept for it (ChannelMarks), so the guide and the card show them for it later
     * in preference to its name; not from the archive or behind live.
     */
    private void rememberMarks() {
        if (cur == null || arc != null || inWindow || !formats.shown().known()) return;
        ChannelMarks.remember(app, cur.key, badges());
    }

    /** The app (for the format boxes kept per channel). */
    Context context() {
        return app;
    }

    /** What really plays on the channel now, from its tracks (TrackFormats.Shown.NONE until they are known). */
    TrackFormats.Shown formats() {
        return formats.shown();
    }

    /**
     * The sound goes out encoded, passed through to an amplifier or soundbar as the player set it up (FormatWatch): the
     * player's volume may not quieten it (a break intro turns its track off instead: IntroOverlay).
     */
    boolean soundPassedThrough() {
        int e = formats.tv().outEncoding;
        return e != C.ENCODING_INVALID && !androidx.media3.common.util.Util.isEncodingLinearPcm(e);
    }

    /**
     * The info card's badge row for the channel playing, from its real tracks (TrackFormats.badges: UHD · HDR10 · 50 FPS
     * · 5.1 · AD · S); empty until they are known.
     */
    List<String> badges() {
        return formats.badges(fps());
    }

    /** Previews: the stand-in stream offers an audio-described track and subtitles. */
    static boolean previewAd, previewSubs;

    /** How many channels' tracks have become known since the app started: one more is a channel just started. */
    int formatsStarted() {
        return formatsStarted;
    }

    void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    /**
     * The break intros' look-ahead: each live stream from now asked of it as it starts (a channel showing a match around
     * now plays further behind its live edge, its segments read as they load); null for none.
     */
    void lookAhead(AheadWatch w) {
        look = w;
    }

    /** l hears the live player's events from now, this player's and every one made after it (until unwatch). */
    void watch(Player.Listener l) {
        if (watchers.contains(l)) return;
        watchers.add(l);
        if (player != null) player.addListener(l);
    }

    void unwatch(Player.Listener l) {
        watchers.remove(l);
        if (player != null) player.removeListener(l);
    }

    /**
     * The match centre's squeeze-back (BoardLayer, MatchWindow): the whole picture layer (the picture, its subtitles, its
     * note) drawn at scale about a fixed point, the picture's own place and the player untouched, so the stream goes on
     * as it was (on a SurfaceView the surface follows the view's scale in step with the frame). 1 is the picture as placed.
     */
    void squeeze(float scale, float pivotX, float pivotY) {
        if (scale >= 0.9999f) {
            if (layer.getScaleX() != 1f) {
                layer.setScaleX(1f);
                layer.setScaleY(1f);
            }
            return;
        }
        if (layer.getPivotX() != pivotX) layer.setPivotX(pivotX);
        if (layer.getPivotY() != pivotY) layer.setPivotY(pivotY);
        layer.setScaleX(scale);
        layer.setScaleY(scale);
    }

    /** The squeeze now (1: none). */
    float squeezed() {
        return layer.getScaleX();
    }

    /** Where the picture shows, in screen pixels; null or empty hides it (the stream carries on). */
    void place(Rect r) {
        // Somewhere else (the guide's picture, Home's): never left squeezed by the match centre.
        if (r == null || r.isEmpty() || layer.getWidth() > 0 && (r.width() < layer.getWidth() - 1 || r.height() < layer.getHeight() - 1)) {
            squeeze(1f, 0f, 0f);
        }
        if (r == null || r.isEmpty()) {
            where.setEmpty();
            picture.setVisibility(View.GONE);
            note.setVisibility(View.GONE);
            ring.hide();
            subs.frame(where, 0, 0, 0, 0);
            return;
        }
        where.set(r);
        layout();
        picture.setVisibility(cur == null ? View.GONE : View.VISIBLE);
        showNote();
        frameRate();
    }

    /**
     * Whether the live picture is up over the whole screen (its view shown, filling it): then nothing of the window's own
     * ground can show (TvActivity leaves it undrawn under a screen over the picture).
     */
    boolean covering() {
        return picture.getVisibility() == View.VISIBLE && picture.getAlpha() >= 0.999f && full();
    }

    /** Whether the picture has the whole screen (its shape and the TV's refresh rate are Settings' only then). */
    private boolean full() {
        int lw = layer.getWidth() > 0 ? layer.getWidth() : layer.getResources().getDisplayMetrics().widthPixels;
        int lh = layer.getHeight() > 0 ? layer.getHeight() : layer.getResources().getDisplayMetrics().heightPixels;
        return !where.isEmpty() && where.width() >= lw - 1 && where.height() >= lh - 1;
    }

    /** Full screen: the TV's refresh rate matched to the stream's (Settings); else the TV's own. */
    private void frameRate() {
        android.app.Activity a = layer.getContext() instanceof android.app.Activity ? (android.app.Activity) layer.getContext() : null;
        if (player == null || !full() || !PlayerPrefs.matchFrameRate(app)) {
            Afr.reset(a);
            return;
        }
        if (precise > 0f) Afr.match(a, precise);
    }

    /** The meter's answer for a stream (the main thread): kept for this stream and, live, for its channel (FrameRates). */
    private void measured(int stream, float rate, boolean sure) {
        if (stream != meter.stream() || player == null) return;
        if (!sure) {
            // A first run's guess: only the TV's refresh rate set early (full screen, Match frame rate), no chip yet.
            if (precise <= 0f && full() && PlayerPrefs.matchFrameRate(app)) {
                Afr.match(layer.getContext() instanceof android.app.Activity ? (android.app.Activity) layer.getContext() : null, rate);
            }
            return;
        }
        fpsStream = stream;
        precise = rate;
        fps = FpsMeter.chip(rate);
        // Kept by the stream's own key: a channel's FHD and its SD each have theirs.
        Channel s = stream();
        if (arc == null && !inWindow && s != null && fps > 0) FrameRates.put(app, s.key, fps);
        frameRate();
        rememberMarks();
        tell();
    }

    /**
     * The picture's frames a second, whole (24, 25, 30, 50, 60) as the chips show them: this stream's once known; before
     * that, live, as last seen on the channel (FrameRates); 0 when not known (no chip).
     */
    int fps() {
        if (Exec.inline) return cur == null ? 0 : FpsMeter.chip(previewFps);
        if (fps > 0 && fpsStream == meter.stream()) return fps;
        if (cur == null || arc != null || inWindow) return 0;
        Channel s = stream();
        int f = s == null ? 0 : FrameRates.of(app, s.key);
        return f > 0 ? f : FrameRates.of(app, cur);
    }

    /** The picture placed again (its shape changed in the player's menu). */
    void refit() {
        layout();
    }

    // ---- what the player's bar and banner say of the picture and the sound -------------------------------------------

    /** The picture's size as the player has it, as the player's bar writes it: "1920 × 1080" ("" when not known). */
    String sizeWords() {
        String[] f = chips();
        String w = f[0];
        return w.isEmpty() ? "" : w.replace("×", " × ");
    }

    /** The sound playing (its language and channels), null when nothing does or it isn't known yet. */
    Format audioFormat() {
        if (Exec.inline) return cur == null ? null : new Format.Builder().setLanguage("en").setChannelCount(2).build();
        return player == null ? null : player.getAudioFormat();
    }

    /** Settings' or the bar's picture quality changed: the channel's versions chosen again, at once. */
    void requality() {
        quality = -1;
        if (cur == null || arc != null || inWindow) return;
        tryAgain();
    }

    // ---- History: a programme on screen ADD_MS is kept (engine.History) -------------------------------------------

    private String historyKey;
    private long historyStart, historySince;
    private boolean historyKept;
    private final Runnable historyTick = this::historyTick;

    private void historyTick() {
        h.removeCallbacks(historyTick);
        if (cur == null || state != PLAYING || !full()) {
            historyKey = null;
            return;
        }
        long at = shownAt(), now = SystemClock.elapsedRealtime();
        // The channel playing, its guide run out: its own few programmes asked of its server (GuideFill).
        com.gathin.homefieldtv.engine.GuideFill.want(Library.get(app), cur, System.currentTimeMillis());
        // Its description and those of the channels either side read ahead, for the information panel (ShortEpg).
        com.gathin.homefieldtv.engine.ShortEpg.ahead(Library.get(app), cur, true, System.currentTimeMillis());
        Guide.Schedule s = Library.get(app).schedule(cur.key);
        int i = s == null ? -1 : s.at(at);
        long start = i >= 0 ? s.start[i] : 0L;
        if (!cur.key.equals(historyKey) || start != historyStart) {
            historyKey = cur.key;
            historyStart = start;
            historySince = now;
            historyKept = false;
        } else if (!historyKept && now - historySince >= History.ADD_MS) {
            historyKept = true;
            String title = i >= 0 ? s.title[i] : cur.name;
            History.add(app, new History.Entry(cur.key, title, start, i >= 0 ? s.stop[i] : 0L, System.currentTimeMillis(), behind()));
        }
        h.postDelayed(historyTick, 2_000L);
    }

    /** The player's buffer ahead now (ms), for the memory log; 0 when nothing plays. Main thread. */
    long buffered() {
        return player == null ? 0 : Math.max(0, player.getTotalBufferedDuration());
    }

    /** A stall's line, into the memory log (off the main thread). */
    private void note(String line) {
        MemLog.note(app, line);
    }

    /** The play log's line for the minute (PlayDiag; null when nothing played). Main thread. */
    String playLine() {
        String[] names = {"idle", "loading", "playing", "retrying", "failed"};
        return diag.minute(state >= 0 && state < names.length ? names[state] : "?", buffered());
    }

    /** The player now, for the player's menu (its sound tracks); null when nothing plays. */
    ExoPlayer player() {
        return player;
    }

    Rect where() {
        return where;
    }

    /**
     * The picture kept to its own shape inside where it goes (a 4:3 channel with bars at its sides); full screen, in the
     * shape Settings or the player's menu chose for the channel (Fit, Fill, Zoom, 16:9, 4:3).
     */
    private void layout() {
        if (where.isEmpty()) return;
        int x = where.left, y = where.top, w = where.width(), hh = where.height();
        if (!Exec.inline) {
            // Live's shapes only (PlayerPrefs.live: a channel that had IMAX kept plays as Normal).
            int mode = full() && cur != null ? PlayerPrefs.live(PlayerPrefs.aspectFor(app, cur.key)) : PlayerPrefs.FIT;
            int[] p = Picture.place(mode, videoW, videoH, x, y, w, hh);
            x = p[0];
            y = p[1];
            w = p[2];
            hh = p[3];
        }
        place(picture, x, y, w, hh);
        subs.frame(where, x, y, w, hh);
        place(note, where.left, where.top, where.width(), where.height());
        place(ring, where.left, where.top, where.width(), where.height());
        note.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(Ui.f(22), where.height() / 14f));
    }

    /**
     * A view put at (x, y), w by h: laid out again only for a new size; the same size somewhere else (the guide pushed
     * right by its groups, frame by frame) is a move (its translation), with no layout pass, the video's surface
     * following on the same frame.
     */
    private static void place(View v, int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            lp.leftMargin = x;
            lp.topMargin = y;
            v.setLayoutParams(lp);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            return;
        }
        float tx = x - lp.leftMargin, ty = y - lp.topMargin;
        if (v.getTranslationX() != tx) v.setTranslationX(tx);
        if (v.getTranslationY() != ty) v.setTranslationY(ty);
    }

    Channel channel() {
        return cur;
    }

    int state() {
        return state;
    }

    /**
     * The picture as the player has it, for the banner's chips: its quality badge ("4K", "FHD", "HD", "SD": the one
     * thing that changes when Adaptive steps between the channel's versions), its size ("1280×720") and frames a second
     * ("25 fps"), each "" when the player doesn't know it (or nothing is playing).
     */
    String[] format() {
        String[] f = chips();
        int hh = f.length > 3 ? Integer.parseInt(f[3]) : 0;
        Channel s = stream();
        int level = ladder != null ? ladder.level() : s == null ? -1 : Names.info(s.name, s.group).quality;
        return new String[]{s == null ? "" : Ladder.badge(hh, level), f[0], f[1]};
    }

    /** The picture's size and frames a second as chips, and its height ("0" when unknown). */
    private String[] chips() {
        int w = 0, hh = 0;
        float fps = 0f;
        if (Exec.inline) {
            if (cur != null) {
                w = previewWidth;
                hh = previewHeight;
                fps = previewFps;
            }
        } else if (player != null && (state == PLAYING || state == LOADING)) {
            Format f = player.getVideoFormat();
            if (f != null) {
                w = f.width;
                hh = f.height;
            }
            if (w <= 0 || hh <= 0) {
                w = rawW;
                hh = rawH;
            }
        }
        // The frames a second as the chips show them ("50 FPS"): known, or left out (never a guess).
        return new String[]{LiveText.size(w, hh), FrameRates.chip(cur == null ? 0 : fps()), "", String.valueOf(Math.max(0, hh))};
    }

    /**
     * The stream under the channel: the channel picked, or (Picture quality) one of its versions or their copies, which
     * plays as the channel picked — the screens only ever show channel().
     */
    Channel stream() {
        if (cur == null) return null;
        return ladder != null ? ladder.stream() : cur;
    }

    /**
     * The version of the channel playing that plays now (its Ladder's), or null when nothing plays live; for the Quality
     * choice's tick.
     */
    Channel version() {
        if (cur == null || arc != null) return null;
        return ladder != null ? ladder.base() : cur;
    }

    /** Whether the channel playing is the one picked by hand for its quality (not its best, automatically). */
    boolean pickedByHand() {
        return cur != null && QualityPicks.pickedKey(app, cur) != null;
    }

    /**
     * The Quality choice made for the channel playing (QualityPicks already says which): its versions chosen again at
     * once and the one chosen opened, the last picture held meanwhile, as a step between versions is.
     */
    void repick() {
        if (cur == null || arc != null || inWindow) return;
        versions(cur);
        if (Exec.inline) {
            tell();
            return;
        }
        hlsRefused = false;
        asHls = Streams.looksHls(stream().url);
        if (player == null) ensure();
        step();
        tell();
    }

    /** A channel played live; the same channel already playing live carries on (behind live, it goes back to live). */
    void play(Channel c) {
        if (c == null) return;
        // One row per channel: one of a channel's versions plays as its channel's row, starting on that version.
        Channel row = Library.get(app).row(c);
        if (row != null && row != c && !row.key.equals(c.key)) {
            startOn = c;
            c = row;
        }
        boolean same = cur != null && cur.key.equals(c.key);
        if (same && arc == null && player != null && state != FAILED) {
            startOn = null;
            cur = c;
            if (inWindow || held) {
                // Moved back in the stream's own window: to its live edge.
                inWindow = false;
                held = false;
                player.seekToDefaultPosition();
                player.setPlayWhenReady(true);
                tell();
            }
            if (!where.isEmpty()) picture.setVisibility(View.VISIBLE);
            return;
        }
        arc = null;
        inWindow = false;
        held = false;
        if (!same) {
            // A change: timed from its key to its first frame (ZapClock, debug only; PerfMarks' HFPerf line always);
            // its picture not up yet.
            ZapClock.tune();
            PerfMarks.zapTuned();
            // Which way it went (the channel after or before the last one), so the right one is made ready first next.
            lastDir = c.key.equals(aheadPrev) ? -1 : 1;
            // The start's cushion is the first channel's only: every change after it starts as changes do.
            if (streamsStarted > 0) PlayerSetup.zapped(true);
            h.removeCallbacks(ahead);
            framedNow = false;
            subs.channelChanged();
            diag.channel();
            formats.fresh(c.name, 0);
        }
        cur = c;
        PlayerPrefs.useDelay(app, c.key);
        retries = 0;
        versions(c);
        // Kept for the next start (QuickStart): it plays this at once, before the channels are read.
        QuickStart.remember(app, c, stream());
        hlsRefused = false;
        asHls = Streams.looksHls(stream().url);
        videoW = videoH = rawW = rawH = 0;
        tunedTo(c);
        if (!where.isEmpty()) {
            layout();
            picture.setVisibility(View.VISIBLE);
        }
        if (Exec.inline) {
            // Previews: the still's size and the stand-in sound as the tracks.
            if (!same) formats.extras(previewAd, previewSubs);
            if (!same) formats.tracks(new Format.Builder().setSampleMimeType(androidx.media3.common.MimeTypes.VIDEO_H264)
                    .setWidth(previewWidth).setHeight(previewHeight).build(), audioFormat());
            // The stream started here, as prepare() would, before the card pops up over the change; the
            // still is its first frame.
            streamsStarted++;
            ZapClock.mark(ZapClock.PREPARE);
            set(PLAYING);
            shownFirstFrame();
            return;
        }
        streamsStarted++;
        // The one player, given the new stream (setMediaSource and prepare): never released and made again, its
        // SurfaceView kept (no new surface).
        ensure();
        prepare();
    }

    /**
     * The quick start's channel (QuickStart: played from what was kept, before the channels were read) given its place
     * in the channels now they are in: row is the library's copy of it. The same stream (it, or one of its versions):
     * nothing starts again, the channel playing is now the library's with its versions. Another stream (the playlist
     * changed it): that one, the last picture held meanwhile as a change of quality is. False when it had to start again.
     */
    boolean adopt(Channel row) {
        if (row == null || cur == null || arc != null || !cur.key.equals(row.key)) return false;
        Channel playing = stream();
        List<Channel> vs = Library.get(app).versions(row);
        Channel match = null;
        for (Channel v : vs) {
            if (QuickStart.sameStream(v, playing)) {
                match = v;
                break;
            }
        }
        if (match == null && QuickStart.sameStream(row, playing)) match = row;
        if (counting != null && counting.key.equals(row.key)) counting = row;
        if (match == null) {
            // Changed in the playlist: its versions chosen again and the one that starts opened (repick).
            cur = row;
            repick();
            QuickStart.remember(app, row, stream());
            return false;
        }
        // Any look-up of versions still on its way for the copy that was kept is let go.
        ++ladderAsked;
        cur = row;
        ladder = vs.size() > 1 ? Ladder.picked(vs, match) : Ladder.single(row);
        tell();
        return true;
    }

    /** The picture's view (its SurfaceView on the TV): the frosted menus' copy of the picture is taken from it. */
    View picture() {
        return picture;
    }

    /** Whether the channel changed to has drawn its first frame (its picture is up). */
    boolean framed() {
        return framedNow;
    }

    private void shownFirstFrame() {
        framedNow = true;
        ZapClock.mark(ZapClock.FIRST_FRAME);
        PerfMarks.zapFramed();
        // The channels either side made ready a moment after this picture is up (not on the frame that brings it).
        h.removeCallbacks(ahead);
        if (!Exec.inline) h.postDelayed(ahead, AHEAD_AFTER_MS);
        ring.firstFrame();
        // The start's held work (StartQuiet) goes once this first picture has played a few seconds.
        com.gathin.homefieldtv.engine.StartQuiet.framed();
    }

    // ---- the channels either side made ready ahead (ZapAhead) -----------------------------------------------------------

    /**
     * The channels either side of the one playing live (in the order Up and Down go, past hidden and locked ones), the
     * way the last change went first, handed to ZapAhead with their streams' addresses as prepare() would ask for them:
     * the version that would start, the provider's HLS form where it is tried first. Their playlists are fetched only
     * where the provider allows another connection (Sources' max_connections; a plain M3U on another server). Main
     * thread, a moment after a change's first frame.
     */
    private void ahead() {
        if (Exec.inline || cur == null || arc != null || inWindow || player == null) return;
        if (!PlayerPrefs.zapAhead(app)) {
            ZapAhead.set(null);
            return;
        }
        Library lib = Library.get(app);
        Channel next = lib.step(cur, 1), prev = lib.step(cur, -1);
        aheadPrev = prev == null ? null : prev.key;
        String playingHost = ZapAhead.host(liveUrl);
        List<ZapAhead.Target> out = new ArrayList<>(2);
        int fetching = 0;
        for (Channel c : ZapAhead.pick(cur, next, prev, lastDir, ch -> ch.key)) {
            if (com.gathin.homefieldtv.prefs.Parental.blocks(app, c)) continue;
            Channel s = firstStream(c);
            String url = s.url;
            if (url == null || url.isEmpty()) continue;
            boolean hls = Streams.looksHls(url);
            String hlsUrl = !PlayerPrefs.hlsFirst(app) || Adaptive.hlsFailed(app, PlayerPrefs.playlistOf(s.key)) ? null
                    : Adaptive.hlsFor(url);
            if (hlsUrl != null) {
                url = hlsUrl;
                hls = true;
            }
            Sources.Info info = Sources.info(app, PlayerPrefs.playlistOf(s.key));
            int slots = ZapAhead.playlistSlots(info != null, info == null ? 0 : info.maxConnections,
                    info == null ? 0 : info.activeConnections, ZapAhead.host(url).equals(playingHost));
            boolean fetch = hls && fetching < slots;
            if (fetch) fetching++;
            out.add(new ZapAhead.Target(url, PlayerPrefs.agent(app, s.key, s.userAgent), s.referrer, hls, fetch));
        }
        ZapAhead.set(out);
    }

    /** The stream a channel would start on (versions() at once: its best, or the one picked by hand), without the look-up. */
    private Channel firstStream(Channel c) {
        List<Channel> vs = Library.get(app).versions(c);
        if (vs.size() <= 1) return c;
        Channel pick = QualityPicks.of(app, c, vs);
        Ladder l = pick != null ? Ladder.picked(vs, pick) : Ladder.of(vs, vs.get(0), PlayerPrefs.quality(app));
        Channel s = l.stream();
        return s == null ? c : s;
    }

    // ---- the recent channels: a channel counts once it has played RecentChannels.COUNT_MS -------------------------------

    /** The channel tuned to that is still to count as watched (null: none, or counted). */
    private Channel counting;
    private final Runnable count = this::count;

    /**
     * A channel tuned to (zapping, the guide, a card, the launcher's channel, catch-up): the last one and the one before
     * it kept at once (Start on, Right); it joins the recent channels once it has played RecentChannels.COUNT_MS (5 s), so
     * Up and Down passing through the channels don't fill the row; one left while playing before then still counts.
     */
    private void tunedTo(Channel c) {
        Library.get(app).tuned(c);
        counting = c;
        h.removeCallbacks(count);
        h.postDelayed(count, RecentChannels.COUNT_MS);
    }

    private void count() {
        Channel c = counting;
        if (c == null || cur == null || !cur.key.equals(c.key)) return;
        if (state != PLAYING) {
            // Still starting or dropped: counted once it plays.
            h.postDelayed(count, 2_000L);
            return;
        }
        counting = null;
        Library.get(app).watched(c);
    }

    /** Let go of the stream (another screen, a film, the TV leaving the app); the channel is kept for next time. */
    void stop() {
        h.removeCallbacks(retry);
        // Nothing plays live: nothing kept ready either side.
        h.removeCallbacks(ahead);
        ZapAhead.stop();
        h.removeCallbacks(stallCheck);
        h.removeCallbacks(bufferTick);
        com.gathin.homefieldtv.engine.PlayHealth.clear();
        h.removeCallbacks(upCheck);
        h.removeCallbacks(stallStep);
        stepDone();
        stallSince = 0;
        h.removeCallbacks(steady);
        Afr.reset(layer.getContext() instanceof android.app.Activity ? (android.app.Activity) layer.getContext() : null);
        if (arc != null && player != null) {
            // Picked up again where it got to.
            arc.again(shownAt());
            arc.played = false;
        }
        inWindow = false;
        subs.detach();
        h.removeCallbacks(historyTick);
        historyKey = null;
        // Let go before its five seconds were up: the channel settled on (it was playing, not passed by while zapping)
        // still counts as watched.
        h.removeCallbacks(count);
        if (counting != null && cur != null && cur.key.equals(counting.key) && state == PLAYING) Library.get(app).watched(counting);
        counting = null;
        // Films play with every channel's sound offset.
        PlayerPrefs.useDelay(app, null);
        diag.stopped();
        if (lock != null) lock.release();
        if (player != null) {
            player.removeListener(listener);
            for (Player.Listener w : watchers) player.removeListener(w);
            player.removeAnalyticsListener(diag);
            formats.detach();
            player.release();
            player = null;
            // A live connection still waiting on a read is closed now, so nothing lingers on the provider's one
            // connection (the launcher's tile or a film may want it next); a stream started since is left alone.
            int upTo = StreamGate.lastSession();
            Exec.io(() -> StreamGate.killUpTo(upTo));
        }
        picture.setVisibility(View.GONE);
        set(IDLE);
    }

    /** The playlists were removed or changed: no channel to go back to. */
    void forget() {
        stop();
        arc = null;
        held = false;
        cur = null;
    }

    /** Played again after a stop (the same channel, live). */
    void resume() {
        if (cur == null || player != null) return;
        Channel c = cur;
        cur = null;
        play(c);
    }

    void tryAgain() {
        if (cur == null) return;
        retries = 0;
        hlsRefused = false;
        // Asked to try again: the channel's versions afresh, as when it was picked.
        if (arc == null) versions(cur);
        if (arc != null) {
            arc.retries = 0;
            arc.older = false;
            asHls = false;
        } else {
            asHls = Streams.looksHls(stream().url);
        }
        if (player == null) ensure();
        prepare();
    }

    // ---- behind live -------------------------------------------------------------------------------------------------

    /** Whether the picture is behind live: from the archive, or moved back in the stream's own window. */
    boolean behind() {
        return arc != null || inWindow;
    }

    /** Whether it plays from the provider's archive. */
    boolean archived() {
        return arc != null;
    }

    /** Paused behind live. */
    boolean held() {
        return held;
    }

    /** The time the picture is of (now when live). */
    long shownAt() {
        long now = System.currentTimeMillis();
        if (Exec.inline) return previewShown >= 0 && behind() ? previewShown : now;
        if (arc != null) return arc.from + (player == null ? 0 : Math.max(0, player.getCurrentPosition()));
        if (inWindow && player != null) {
            long[] w = window();
            if (w != null) return Math.min(now, w[0] + Math.max(0, player.getCurrentPosition()));
        }
        return now;
    }

    /** The live stream's own window as times {from, to}, when it reaches back far enough to move in (null: it doesn't). */
    long[] window() {
        if (player == null || arc != null || cur == null) return null;
        Timeline t = player.getCurrentTimeline();
        if (t.isEmpty()) return null;
        t.getWindow(player.getCurrentMediaItemIndex(), tw);
        if (!tw.isLive() || !tw.isSeekable) return null;
        long dur = tw.getDurationMs();
        if (dur == C.TIME_UNSET || dur < MIN_WINDOW_MS) return null;
        // Its own times where the stream gives them (EXT-X-PROGRAM-DATE-TIME), else its end taken as now.
        long from = tw.windowStartTimeMs != C.TIME_UNSET ? tw.windowStartTimeMs : System.currentTimeMillis() - dur;
        return new long[]{from, from + dur};
    }

    /** The earliest time channel c can be shown from (its archive, or its stream's window while it plays); MAX_VALUE: none. */
    long earliest(Channel c) {
        if (c == null) return Long.MAX_VALUE;
        long e = Catchup.earliest(c, System.currentTimeMillis());
        long[] w = cur != null && cur.key.equals(c.key) ? window() : null;
        return w == null ? e : Math.min(e, w[0]);
    }

    /** Whether time t on channel c can be shown: its archive has it, or its stream's window does while it plays. */
    boolean canShow(Channel c, long t) {
        return c != null && t >= earliest(c) && t < System.currentTimeMillis();
    }

    /**
     * Channel c shown from time t: inside its stream's window when that reaches back to it (no new request), else from
     * its archive (asked for again, ending a little after the programme ending at programmeEnd); within a minute of
     * now, live. dir: the way the remote moved it (+1 on, -1 back, 0 neither).
     */
    void showAt(Channel c, long t, long programmeEnd, int dir) {
        if (c == null) return;
        long now = System.currentTimeMillis();
        if (t >= now - LIVE_EDGE_MS) {
            play(c);
            return;
        }
        boolean same = cur != null && cur.key.equals(c.key);
        if (Exec.inline) {
            // As a stream that can be moved in: asked for from the minute (its second), the picture at t.
            if (!same) cur = c;
            Channel src = Catchup.source(c);
            if (src != null) {
                long[] ask = Catchup.ask(src.catchup, t, shownAt(), dir, true);
                arc = new Archive(c, ask[0], programmeEnd > ask[0] ? programmeEnd : programmeEnd(c, ask[0]));
                arc.offset = ask[1];
            } else {
                inWindow = true;
            }
            previewShown = t;
            if (!where.isEmpty()) {
                layout();
                picture.setVisibility(View.VISIBLE);
            }
            set(PLAYING);
            tell();
            return;
        }
        // Inside the live stream's own window: a move, nothing asked for again.
        long[] w = same && arc == null ? window() : null;
        if (w != null && t >= w[0] && player != null) {
            inWindow = true;
            player.seekTo(Math.max(0, t - w[0]));
            player.setPlayWhenReady(!held);
            tell();
            return;
        }
        Channel src = Catchup.source(c);
        if (src == null) return;
        // Already playing from an archive whose stream can be moved in (HLS): moved, not asked for again.
        if (same && arc != null && player != null && player.isCurrentMediaItemSeekable()) {
            long d = player.getDuration();
            if (d != C.TIME_UNSET && t >= arc.from && t < arc.from + d - 5000) {
                player.seekTo(t - arc.from);
                player.setPlayWhenReady(!held);
                tell();
                return;
            }
        }
        // Asked for again: from the minute (Xtream) and moved on to t, unless the archive playing can't be moved in (then
        // from the start asked for, never behind where it plays when moving on).
        boolean movable = !(same && arc != null && player != null && !player.isCurrentMediaItemSeekable());
        long[] ask = Catchup.ask(src.catchup, t, shownAt(), dir, movable);
        long start = ask[0];
        if (!same) {
            cur = c;
            framedNow = false;
            ladder = null;
            retries = 0;
            formats.fresh(c.name, 0);
            tunedTo(c);
            PlayerPrefs.useDelay(app, c.key);
        }
        inWindow = false;
        asHls = false;
        videoW = videoH = rawW = rawH = 0;
        arc = new Archive(c, start, programmeEnd > start ? programmeEnd : programmeEnd(c, start));
        arc.offset = ask[1];
        if (!where.isEmpty()) {
            layout();
            picture.setVisibility(View.VISIBLE);
        }
        ensure();
        prepare();
    }

    /** What was last asked of the archive: {the start asked for, how far into it the picture starts, the programme's end}; null: none. */
    long[] asked() {
        return arc == null ? null : new long[]{arc.from, arc.offset, arc.end};
    }

    /** Paused (or played on) behind live. */
    void hold(boolean pause) {
        held = pause;
        showRing();
        if (player != null) player.setPlayWhenReady(!pause);
        if (Exec.inline || player != null) tell();
    }

    /** After a stop, the archive asked for again from where it got to. */
    void resumeBehind() {
        if (arc == null || player != null || Exec.inline) return;
        ensure();
        prepare();
    }

    private static String kind(Channel c) {
        Channel s = Catchup.source(c);
        return s == null ? "" : s.catchup;
    }

    /** The end of the programme on channel c at time t, from the guide (half an hour on when it has none). */
    private long programmeEnd(Channel c, long t) {
        Guide.Schedule s = Library.get(app).schedule(c.key);
        int i = s == null ? -1 : s.at(t);
        return i >= 0 ? s.stop[i] : t + 30 * 60_000L;
    }

    // ---- the player ------------------------------------------------------------------------------------------------

    private void ensure() {
        if (player != null) return;
        // As Settings → Player and Sound say (PlayerSetup): the buffer (Normal starts a channel as soon as 0.75 s is
        // in, five after a stall), the TV's own decoders first with FFmpeg for the sound it can't play (AC-3, E-AC-3,
        // MP2), the sound's way out. Automatic subtitles hear a copy while they listen (TAP, after the mixing down to two
        // speakers when that's on).
        player = PlayerSetup.builder(app, true, TAP).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.addListener(listener);
        if (lock == null) lock = new PlayLock(app, "live");
        player.addListener(lock.follow(player));
        formats.attach(player);
        // The play log hears the player's own events (stalls, failed loads, errors, dropped frames).
        ExoPlayer p = player;
        diag.attach(new PlayDiag.Now() {
            @Override public boolean wants() {
                return p.getPlayWhenReady();
            }

            @Override public long bufferedMs() {
                return Math.max(0, p.getTotalBufferedDuration());
            }
        });
        player.addAnalyticsListener(diag);
        if (picture instanceof SurfaceView) player.setVideoSurfaceView((SurfaceView) picture);
        // The picture's frames a second, for its chip and Match frame rate (one listener, on the player's thread).
        player.setVideoFrameMetadataListener(meter);
        subs.attach(player);
        for (Player.Listener w : watchers) player.addListener(w);
    }

    private void prepare() {
        if (player == null || cur == null) return;
        h.removeCallbacks(stallCheck);
        h.removeCallbacks(retry);
        everReady = false;
        hlsTried = false;
        if (arc != null) {
            // The archive's address, made now from the channel's live one (it holds the login: never logged).
            long end = Catchup.requestEnd(arc.from, arc.end);
            String url = arc.older ? Catchup.olderUrl(arc.channel, arc.from, end) : Catchup.url(arc.channel, arc.from, end,
                    System.currentTimeMillis());
            Channel s = Catchup.source(arc.channel);
            if (url == null || s == null) {
                set(FAILED);
                return;
            }
            // From how far into it the picture starts (a stream that can't be moved in starts at its own start).
            boolean hls = asHls || Streams.looksHls(url);
            diag.starting(hls ? "archive-HLS" : "archive-TS");
            player.setMediaSource(Streams.source(url, PlayerPrefs.agent(app, s.key, s.userAgent), s.referrer, hls,
                    Streams.ARCHIVE, null, subs.sound()), arc.offset);
        } else {
            Channel s = stream();
            // The provider's HLS form of an MPEG-TS channel first, so a drop is ridden out on its segments and the
            // picture can adapt; MPEG-TS again where it doesn't play (Adaptive, Settings → Stream problems).
            String url = s.url;
            boolean hls = asHls;
            String hlsUrl = hlsRefused || !PlayerPrefs.hlsFirst(app) || Adaptive.hlsFailed(app, PlayerPrefs.playlistOf(s.key))
                    ? null : Adaptive.hlsFor(s.url);
            hlsTried = hlsUrl != null;
            if (hlsTried) {
                url = hlsUrl;
                hls = true;
            }
            // A playlist's own user agent (Settings → Stream problems) over the channel's. Live MPEG-TS connects a dropped
            // stream again itself (LiveHttp), the player playing on from what it kept.
            diag.starting(hlsTried ? "HLS-for-TS" : hls ? "HLS" : "TS");
            liveUrl = url;
            // The break intros' look-ahead (AheadWatch): a channel showing a match around now started further behind its
            // live edge, its segments copied to the look-ahead's reader as they load; any other, as it always was.
            AheadSource.Plan plan = look == null ? null : look.plan(cur, hls);
            MediaSource live = Streams.source(url, PlayerPrefs.agent(app, s.key, s.userAgent), s.referrer, hls, Streams.LIVE,
                    plan == null ? null : look, subs.sound());
            player.setMediaSource(plan == null ? live : new AheadSource(live, plan));
        }
        player.prepare();
        player.setPlayWhenReady(!held);
        ZapClock.mark(ZapClock.PREPARE);
        // As the app starts, what can wait waits for this stream's first frame (StartQuiet).
        com.gathin.homefieldtv.engine.StartQuiet.streamAsked();
        bufferingSince = SystemClock.elapsedRealtime();
        // A step between the channel's versions keeps it playing on screen (its last picture held): no ring.
        if (!stepping) set(LOADING);
        // Another channel already loading: its own wait starts (a quick change of channel shows no ring).
        showRing();
        h.postDelayed(stallCheck, 2000);
        h.removeCallbacks(bufferTick);
        if (arc == null) h.postDelayed(bufferTick, 1000);
        // A new stream: its frame rate read again (its channel's last one shows meanwhile).
        meter.reset();
        fps = 0;
        precise = 0f;
        h.removeCallbacks(steady);
    }

    // ---- Picture quality: the channel's versions -----------------------------------------------------------------

    /**
     * The channel's versions for Settings → Player → Picture quality: the channel alone at once (its copies in the other
     * playlists behind it), then all of them, found off the main thread from the playlists; a fixed quality or Data
     * saver goes on to its version when that isn't the one picked.
     */
    private void versions(Channel c) {
        stepDone();
        h.removeCallbacks(upCheck);
        h.removeCallbacks(stallStep);
        stallCount = 0;
        stallSince = 0;
        failedUps = 0;
        upTriedAt = 0;
        bufferedN = 0;
        steppedAt = SystemClock.elapsedRealtime();
        ladder = Ladder.single(c);
        playedStream = null;
        // One row per channel: its quality versions, known at once; its best first, or the one picked by hand.
        Channel once = startOn;
        startOn = null;
        List<Channel> vs = Library.get(app).versions(c);
        if (vs.size() > 1) {
            ++ladderAsked;
            Channel pick = once != null && vs.contains(once) ? once : QualityPicks.of(app, c, vs);
            ladder = pick != null ? Ladder.picked(vs, pick) : Ladder.of(vs, vs.get(0), PlayerPrefs.quality(app));
            return;
        }
        if (Exec.inline || Versions.of(c) != null) return;
        final int asked = ++ladderAsked;
        final Set<String> favourites = new HashSet<>(Library.get(app).favourites());
        Exec.io(() -> {
            // Every copy, in hidden categories too: they are the same channel's quality levels. Only the channels whose
            // names read as this one's are looked at (the library's index of names), not every channel at each change.
            List<Channel> found = Ladder.variants(Library.get(app).named(c.name), c, favourites);
            Exec.main(() -> {
                if (asked != ladderAsked || ladder == null || cur == null || !cur.key.equals(c.key) || arc != null
                        || found.size() <= 1) return;
                Ladder was = ladder, now = Ladder.of(found, c, PlayerPrefs.quality(app));
                int start = now.rung();
                // Already moved on to another playlist's copy, or connecting again: the stream it is on stays.
                if (was.alt() > 0 || retries > 0 || start == now.picked()) {
                    now.at(now.picked(), was.alt());
                    ladder = now;
                    return;
                }
                ladder = now;
                now.at(start, 0);
                hlsRefused = false;
                asHls = Streams.looksHls(stream().url);
                step();
            });
        });
    }

    /** Settings → Player → Picture quality is Adaptive or Data saver (read once, again when it changes). */
    private boolean adaptiveQuality() {
        if (quality < 0) quality = PlayerPrefs.quality(app);
        return PlayerPrefs.adaptive(quality);
    }

    /** Adaptive (or Data saver): the picture follows the connection through the channel's versions, live, as it plays on. */
    private boolean adaptive() {
        return ladder != null && arc == null && !inWindow && !held && adaptiveQuality();
    }

    /**
     * A step to another of the channel's versions (down when it can't keep up, back up once steady): the channel stays
     * as it is on screen, its last picture held on the SurfaceView while the stream opens (it has no shutter), with no
     * spinner and no message.
     */
    private void step() {
        stepping = true;
        steppedAt = SystemClock.elapsedRealtime();
        bufferedN = 0;
        retries = 0;
        diag.step();
        prepare();
    }

    private void stepDone() {
        stepping = false;
    }

    /**
     * Automatic subtitles chosen with this stream already playing (LiveSubs.again): the live stream is opened again as
     * a step is, its last picture held, so its sound is copied as it loads. Not behind live: the place would be lost.
     */
    private void subsAgain() {
        if (player == null || cur == null || arc != null || Exec.inline) return;
        stepping = true;
        steppedAt = SystemClock.elapsedRealtime();
        prepare();
    }

    /** Each second while it plays: the buffer draining steadily (the connection falling behind) steps down at once. */
    private void bufferTick() {
        h.removeCallbacks(bufferTick);
        if (player == null || cur == null || arc != null) return;
        h.postDelayed(bufferTick, 1000);
        com.gathin.homefieldtv.engine.PlayHealth.buffered(player.getTotalBufferedDuration());
        if (state != PLAYING || stepping || !adaptive() || !ladder.canDown() || !player.getPlayWhenReady()
                || SystemClock.elapsedRealtime() - steppedAt < Abr.SETTLE_MS) {
            bufferedN = 0;
            return;
        }
        System.arraycopy(buffered, 1, buffered, 0, buffered.length - 1);
        buffered[buffered.length - 1] = player.getTotalBufferedDuration();
        bufferedN = Math.min(buffered.length, bufferedN + 1);
        if (bufferedN == buffered.length && Abr.draining(buffered)) {
            bufferedN = 0;
            down();
        }
    }

    private void stallBegan() {
        long now = System.currentTimeMillis();
        stallSince = now;
        System.arraycopy(stalls, 1, stalls, 0, stalls.length - 1);
        stalls[stalls.length - 1] = now;
        stallCount = Math.min(stalls.length, stallCount + 1);
        h.removeCallbacks(stallStep);
        h.postDelayed(stallStep, Abr.STALL_STEP_MS);
    }

    private void stallEnded() {
        h.removeCallbacks(stallStep);
        long now = System.currentTimeMillis(), longest = stallSince > 0 ? now - stallSince : 0;
        stallSince = 0;
        long[] recent = Arrays.copyOfRange(stalls, stalls.length - stallCount, stalls.length);
        if (adaptive() && Abr.struggling(recent, recent.length, now, longest)) down(true);
    }

    /** Still stalled after 5 s: down a step now rather than wait. */
    private void stallStep() {
        if (stallSince > 0 && adaptive()) down(true);
    }

    private void down() {
        down(false);
    }

    /** A step down; stalling: one row per channel, with the small note of the version it falls back to. */
    private void down(boolean stalling) {
        if (ladder == null || !ladder.canDown()) return;
        boolean wasTry = upTriedAt > 0 && System.currentTimeMillis() - upTriedAt < Abr.TRY_HOLDS_MS;
        if (wasTry) failedUps++;
        upTriedAt = 0;
        Channel was = ladder.base();
        ladder.down();
        if (stalling) fellBack(was);
        stallCount = 0;
        hlsRefused = false;
        asHls = Streams.looksHls(stream().url);
        // No message: the channel stays as it is on screen, only its picture steps down (and back up once steady).
        step();
        h.removeCallbacks(upCheck);
        h.postDelayed(upCheck, Abr.upAfter(failedUps));
    }

    /** Steady for a while below the best allowed: one step back up (back down at once if it stalls). */
    private void tryUp() {
        if (!adaptive() || !ladder.canUp()) return;
        long now = System.currentTimeMillis();
        long last = stallCount > 0 ? stalls[stalls.length - 1] : 0;
        if (state != PLAYING || now - last < Abr.upAfter(failedUps)) {
            long wait = state != PLAYING ? 10_000L : Abr.upAfter(failedUps) - (now - last);
            h.postDelayed(upCheck, wait);
            return;
        }
        ladder.up();
        stallCount = 0;
        upTriedAt = now;
        hlsRefused = false;
        asHls = Streams.looksHls(stream().url);
        step();
        if (ladder.canUp()) h.postDelayed(upCheck, Abr.upAfter(failedUps));
    }

    /**
     * Dropped. Adaptive (the default), the channel staying on screen throughout, as the phone does: its stream tried
     * again at once twice, then the same version from the next playlist, then the version a step down, then tried
     * again 1, 2, 4, 8, then 10 s apart for as long as Settings → Stream problems say. A fixed quality: the exact stream
     * tried again, the same way, never another copy.
     */
    private void dropped() {
        if (cur == null) return;
        h.removeCallbacks(retry);
        diag.retry();
        if (arc != null) {
            archiveFailed(null);
            return;
        }
        stepDone();
        h.removeCallbacks(steady);
        if (ladder != null && adaptiveQuality()) {
            if (retries < Abr.QUICK_TRIES) {
                retries++;
                set(RETRYING);
                h.postDelayed(retry, Abr.retryDelay(retries, false));
                return;
            }
            if (ladder.nextAlt()) {
                retries = 0;
                hlsRefused = false;
                asHls = Streams.looksHls(stream().url);
                set(RETRYING);
                prepare();
                return;
            }
            if (ladder.canDown()) {
                Channel was = ladder.base();
                ladder.down();
                retries = 0;
                hlsRefused = false;
                asHls = Streams.looksHls(stream().url);
                set(RETRYING);
                prepare();
                fellBack(was);
                h.removeCallbacks(upCheck);
                h.postDelayed(upCheck, Abr.upAfter(failedUps));
                return;
            }
        } else if (fallsBack(ladder != null && ladder.canDown() && Versions.of(cur) != null, playedStream == stream(), retries)) {
            // A fixed quality, one row per channel: a version that never started falls back to the next one too.
            Channel was = ladder.base();
            ladder.down();
            retries = 0;
            hlsRefused = false;
            asHls = Streams.looksHls(stream().url);
            set(RETRYING);
            prepare();
            fellBack(was);
            return;
        }
        int tries = PlayerPrefs.retries(app);
        if (tries < 0 || retries < tries) reconnect();
        else set(FAILED);
    }

    /** What the player's error leads to (afterError). */
    static final int DROPPED = 0, ARCHIVE = 1, BACK_TO_LIVE = 2, AS_TS = 3, AS_HLS = 4;
    /** Put back to live from behind the window this many times running at most (STEADY_MS of playing starts it again). */
    static final int BEHIND_MOST = 3;

    /**
     * Pure: what the player's error leads to. From the archive: its own tries. Behind an HLS stream's live window: back
     * to its live position at once, the same stream (BEHIND_MOST times running). The provider's HLS form of a TS channel
     * that never played, or whose session the provider refused once it had (Adaptive.sessionRefused: the same form
     * again would be refused again a minute on): its MPEG-TS. An address read as MPEG-TS that turned out not to be: as
     * HLS. Else dropped (the channel's tries: the same stream again, another copy, a step down).
     */
    static int afterError(int errorCode, boolean archive, int behindLive, boolean hlsTried, boolean everReady, boolean asHls) {
        return afterError(errorCode, 0, archive, behindLive, hlsTried, everReady, asHls);
    }

    /** afterError with the HTTP status the error carries (0: none). */
    static int afterError(int errorCode, int http, boolean archive, int behindLive, boolean hlsTried, boolean everReady,
            boolean asHls) {
        if (archive) return ARCHIVE;
        if (errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && behindLive < BEHIND_MOST) return BACK_TO_LIVE;
        if (hlsTried && !everReady) return AS_TS;
        if (hlsTried && Adaptive.sessionRefused(errorCode, http)) return AS_TS;
        if (!asHls && (errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
            return AS_HLS;
        }
        return DROPPED;
    }

    /**
     * Pure: whether a fixed quality's dropped stream falls back to the channel's next version: it has one, it never
     * started, and it was tried again quickly as often as Adaptive tries it.
     */
    static boolean fallsBack(boolean hasNext, boolean played, int retries) {
        return hasNext && !played && retries >= Abr.QUICK_TRIES;
    }

    /** The small note: the version it plays now, and the one that didn't answer. */
    private void fellBack(Channel was) {
        if (ladder == null || Versions.of(cur) == null) return;
        lastNote = Ladder.fellBack(was, ladder.base());
        if (!lastNote.isEmpty() && !Exec.inline) Toast.makeText(app, lastNote, Toast.LENGTH_LONG).show();
    }

    /** This channel back on its MPEG-TS address (the HLS form didn't play); the playlist's HLS skipped a while too if so. */
    private void refuseHls(boolean forPlaylist) {
        Channel s = stream();
        if (forPlaylist && s != null) Adaptive.markHlsFailed(app, PlayerPrefs.playlistOf(s.key));
        hlsRefused = true;
        prepare();
    }

    /** The same stream connected again after a wait (1, 2, 4, 8, then 10 s), the ring on the picture meanwhile (no words). */
    private void reconnect() {
        retries++;
        set(RETRYING);
        h.postDelayed(retry, Abr.retryDelay(retries, true));
    }

    /** The archive ran out: on from where it got to (into the next programme), or live when that is now. */
    private void archiveEnded() {
        if (arc == null) return;
        long t = shownAt(), now = System.currentTimeMillis();
        if (t >= now - LIVE_EDGE_MS) {
            play(arc.channel);
            return;
        }
        arc.from = Catchup.requestAt(kind(arc.channel), t + 5000, 0, 0);
        arc.offset = 0;
        arc.end = programmeEnd(arc.channel, arc.from);
        arc.played = false;
        prepare();
    }

    /**
     * The archive didn't play: once more as HLS for an address that is; before it has played, the older Xtream address,
     * then once more a moment later; after it has, from where it got to, a few times; then it can't.
     */
    private void archiveFailed(PlaybackException e) {
        if (arc == null) return;
        if (e != null && !asHls && (e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
            asHls = true;
            prepare();
            return;
        }
        if (!arc.played && !arc.older && Catchup.XC.equals(kind(arc.channel))) {
            arc.older = true;
            asHls = false;
            prepare();
            return;
        }
        int most = arc.played ? RETRIES : 1;
        if (arc.retries < most) {
            arc.retries++;
            if (arc.played) arc.again(shownAt());
            arc.played = false;
            arc.older = false;
            asHls = false;
            set(RETRYING);
            h.postDelayed(retry, Math.min(8000, 1000L << (arc.retries - 1)));
            return;
        }
        set(FAILED);
    }

    /**
     * The player's state now: the screens are told only when it changes (a stall, a reconnect or a step in quality
     * flips it often while a connection struggles; telling them each time would draw every overlay again for nothing).
     */
    private void set(int s) {
        if (s == state) return;
        state = s;
        // The channels either side are made ready only while this one plays (a stall or a try again pauses it).
        ZapAhead.playing(s == PLAYING);
        if (s == PLAYING) {
            h.removeCallbacks(historyTick);
            h.post(historyTick);
        }
        showNote();
        tell();
    }

    /** The screens told that something of the picture changed (its state, behind live, paused, its frames a second). */
    private void tell() {
        for (int i = listeners.size() - 1; i >= 0; i--) {
            if (i < listeners.size()) listeners.get(i).liveChanged();
        }
    }

    private String noteText = "";

    /** Over the picture: words only once it has truly failed; while it is on its way, the ring (no words). */
    private void showNote() {
        String t = state == FAILED ? (arc != null ? "This programme couldn't be played from the provider's archive"
                : "This channel isn't working right now") : "";
        if (!t.equals(noteText)) {
            noteText = t;
            note.setText(t);
        }
        int vis = t.isEmpty() || where.isEmpty() ? View.GONE : View.VISIBLE;
        if (note.getVisibility() != vis) note.setVisibility(vis);
        showRing();
    }

    /**
     * The ring over the picture while it waits for one: a channel or a programme starting (until its first frame), a
     * stall, or between tries. Never while it plays: LiveHttp connecting a dropped stream again under a picture still
     * playing from what was kept leaves it PLAYING, as does a step between the channel's versions (its last picture
     * held); nor paused behind live, nor once it has failed (its words say so).
     */
    private void showRing() {
        ring.follow(arc != null ? arc : cur, state == LOADING, state == RETRYING, cur == null || held || where.isEmpty());
    }

    /** Tests (no stream plays on the JVM): the player's state as it would come, and its first frame shown. */
    void previewState(int s) {
        set(s);
    }

    void previewFirstFrame() {
        shownFirstFrame();
    }

    /** Tests and previews: the ring over the picture. */
    LoadingRing ring() {
        return ring;
    }

    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int s) {
            if (player == null) return;
            if (s == Player.STATE_READY) {
                // Its tries start from the first again only once it has played steadily for a while: a stream that
                // drops as soon as it starts waits longer each time (1, 2, 4, 8, 10 s), never a loop of quick tries.
                h.removeCallbacks(steady);
                h.postDelayed(steady, STEADY_MS);
                bufferingSince = 0;
                everReady = true;
                catchingUp = false;
                playedStream = stream();
                ZapClock.mark(ZapClock.READY);
                stepDone();
                if (stallSince > 0) stallEnded();
                if (arc != null) {
                    arc.played = true;
                    arc.retries = 0;
                }
                set(PLAYING);
            } else if (s == Player.STATE_BUFFERING) {
                bufferingSince = SystemClock.elapsedRealtime();
                // A step between the channel's versions opening is not a stall: the channel plays on, its picture held;
                // nor is the picture put back to live from behind an HLS stream's window (not the connection's doing).
                if (state == PLAYING && !stepping) {
                    if (arc == null && !inWindow && !held && !catchingUp) stallBegan();
                    set(LOADING);
                }
            } else if (s == Player.STATE_ENDED) {
                if (arc != null) archiveEnded();
                // A live stream doesn't end: the provider closed it.
                else dropped();
            }
        }

        @Override public void onPlayerError(@NonNull PlaybackException e) {
            // Only the kind of error: the stream's address (with the login in it) is never written out.
            android.util.Log.w("HomefieldTv", (arc != null ? "archive: " : "live: ") + e.getErrorCodeName());
            if (player == null) return;
            // Failed outright: the ring may come for the tries that follow, even just after a change (after its delay).
            ring.erred();
            int http = com.gathin.homefieldtv.engine.StreamStats.http(e);
            switch (afterError(e.errorCode, http, arc != null, behindLive, hlsTried, everReady, asHls)) {
                case ARCHIVE:
                    archiveFailed(e);
                    return;
                case BACK_TO_LIVE:
                    // Fallen behind the start of the HLS stream's window (a stall, a pause): straight back to its live
                    // position, the same stream, no wait, no try again and no step down (a few times running at
                    // most: a stream that keeps falling behind is taken as dropped, and tried again with its waits).
                    behindLive++;
                    inWindow = false;
                    catchingUp = true;
                    diag.behind();
                    player.seekToDefaultPosition();
                    player.prepare();
                    player.setPlayWhenReady(!held);
                    tell();
                    return;
                case AS_TS:
                    // The provider's HLS form never played: its MPEG-TS at once; HLS left alone for the whole playlist a
                    // while when the provider plainly doesn't offer it (refused, not found, not HLS), not for a dropped
                    // connection.
                    if (everReady) {
                        // It had played and its session was refused: MPEG-TS for this channel; for its playlist too (a
                        // few days) when that is the second time within the hour.
                        Channel s = stream();
                        String list = s == null ? null : PlayerPrefs.playlistOf(s.key);
                        long at = SystemClock.elapsedRealtime();
                        boolean twice = Adaptive.refusedTwice(list, at, refusedList, refusedAt);
                        refusedList = list;
                        refusedAt = at;
                        android.util.Log.w("HomefieldTv", "live: HLS session refused (http " + http + "): MPEG-TS for "
                                + (twice ? "this playlist" : "this channel"));
                        // The last picture held while its MPEG-TS opens, as for a step: no ring, no message.
                        stepping = true;
                        steppedAt = at;
                        refuseHls(twice);
                        return;
                    }
                    refuseHls(Adaptive.notOffered(e.errorCode));
                    return;
                case AS_HLS:
                    // An address with no extension that is really HLS: once more as HLS.
                    asHls = true;
                    prepare();
                    return;
                default:
                    dropped();
            }
        }

        @Override public void onIsPlayingChanged(boolean playing) {
            // Paused or played on behind live: the bar and its knob drawn again.
            if (behind()) tell();
        }

        @Override public void onTracksChanged(@NonNull Tracks tracks) {
            // Whether the channel sends subtitles of its own: shown, or listened for (LiveSubs).
            if (player != null) subs.tracksChanged();
        }

        @Override public void onCues(@NonNull CueGroup cues) {
            subs.cues(cues.cues);
        }

        @Override public void onRenderedFirstFrame() {
            // The picture is up (straight from the last channel's held last frame): the ring goes at once.
            shownFirstFrame();
        }

        @Override public void onVideoSizeChanged(@NonNull VideoSize size) {
            if (size.width <= 0 || size.height <= 0) return;
            rawW = size.width;
            rawH = size.height;
            videoW = Math.round(size.width * size.pixelWidthHeightRatio);
            videoH = size.height;
            layout();
        }
    };
}
