package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

/**
 * A film or an episode from the family's own playlist or TorBox files (Vod), full screen on its side: the player's own controls (play,
 * pause, the bar to seek along), its name at the top while they show, the same sound as Live TV (FFmpeg for AC-3 and
 * the rest), and where it was left kept, so it carries on from there next time (and on Watch's Continue watching row,
 * VodHistory). When it won't play from one playlist, the same film or episode in the next one is tried, from where it
 * had got to. An episode that ends offers the next one, playing it after ten seconds unless stopped; a sleep timer
 * stops it after 15, 30 or 60 minutes, or at the end of this one. CC: its subtitles, the stream's own or OpenSubtitles'
 * (VodSubtitles).
 */
@OptIn(markerClass = UnstableApi.class)
public final class VodPlayerActivity extends AppCompatActivity {
    private static final String EXTRA_URL = "url", EXTRA_UA = "ua", EXTRA_REF = "ref", EXTRA_TITLE = "title",
            EXTRA_ALTS = "alts", EXTRA_META = "meta", EXTRA_EPS = "eps", EXTRA_LABEL = "label", EXTRA_ABOUT = "about";
    /** The picture's shapes (PlayerView's resize modes) and the ways round it may turn, as the options name them. */
    private static final int[] SHAPES = {androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM, androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL, androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT};
    private static final String[] SHAPE_NAMES = {"Fit", "Fill (crop)", "Fit width", "Stretch", "IMAX"};
    /** The last shape is IMAX: fitted, then grown to fill (ImaxFit). */
    private static final int IMAX = 4;
    private static final int[] TURNS = {android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT};
    private static final String[] TURN_NAMES = {"Turn with the phone", "Landscape", "Portrait"};
    /** The next episode plays after this many seconds unless stopped. */
    private static final int NEXT_IN = 10;
    /** Carried on from where it was left only after a minute in, and not in its last two minutes. */
    private static final long RESUME_AFTER = 60_000L, END_GAP = 120_000L;

    private ExoPlayer player;
    /** The Wi-Fi held while the film plays (PlayLock). */
    private PlayLock lock;
    private String url, resumeKey;
    /** Where it plays ({address as the index has it, user agent, referrer, label, about}), its backups after; which is playing. */
    private final java.util.List<String[]> plays = new java.util.ArrayList<>();
    private int playing;
    /** Its other copies (TorBox's, the playlists') looked for once already, in the background. */
    private boolean lookedForMore;
    /** What Continue watching keeps of it (name, TMDB id, poster, season and episode), and a series' episodes. */
    private org.json.JSONObject meta = new org.json.JSONObject();
    private String episodesJson = "";
    private java.util.List<Vod.Episode> episodes = new java.util.ArrayList<>();
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private FrameLayout root;
    /** The scoreboard and its alerts over the film. */
    private ScoreBoard board;
    private BurnGuard guard;
    private PlayerView view;
    private ImaxFit imax;
    private EnhanceControl enhance;
    private TextView imaxTag;
    /** While it is on its way (opening, buffering after a seek), over the picture: the ring (PlayerView's own is off). */
    private LoadingRing ring;
    private TextView sleepPill, ccPill;
    /** Top right: where it plays from (TorBox's or a playlist's mark) and how many sources; a tap picks another. */
    private LinearLayout sourceButton;
    /** Its subtitles: the stream's own, or a file from OpenSubtitles. */
    private VodSubtitles subs;
    /** The information bar: the name, then where it plays from and the picture's and sound's marks. */
    private LinearLayout infoBar, topRight;
    /** The cutout and the bars, as the controls keep clear of them (FullScreen.controls). */
    private androidx.core.graphics.Insets cut = androidx.core.graphics.Insets.NONE;
    /** Where it plays from, then the picture's and sound's marks (Marks), on to a second line when they don't fit. */
    private Marks.Flow tagRow;
    private View nextCard;
    /** The sleep timer: when it stops it (0: off), or at the end of this one. */
    private long sleepAt;
    private boolean sleepAtEnd;
    private final Runnable sleep = () -> {
        if (player != null) player.pause();
        Toast.makeText(this, "Sleep timer: stopped", Toast.LENGTH_SHORT).show();
        finish();
    };

    /** The player for a film or episode: its address as the index has it (an Xtream one made from the login here). */
    public static Intent intent(Context c, String url, String ua, String ref, String title) {
        return new Intent(c, VodPlayerActivity.class).putExtra(EXTRA_URL, url).putExtra(EXTRA_UA, ua == null ? "" : ua)
                .putExtra(EXTRA_REF, ref == null ? "" : ref).putExtra(EXTRA_TITLE, title == null ? "" : title);
    }

    /** The plays with the one chosen (by its place) first, the rest after it as its backups. */
    public static java.util.List<String[]> chosenFirst(java.util.List<String[]> plays, int chosen) {
        java.util.List<String[]> out = new java.util.ArrayList<>(plays);
        if (chosen > 0 && chosen < out.size()) out.add(0, out.remove(chosen));
        return out;
    }

    /** The same, with where else it plays: {address, user agent, referrer, label, about}, its own first (Vod.Item.plays()). */
    public static Intent intent(Context c, java.util.List<String[]> plays, String title) {
        String[] first = plays.get(0);
        Intent i = intent(c, first[0], first[1], first[2], title).putExtra(EXTRA_LABEL, first.length > 3 && first[3] != null ? first[3] : "")
                .putExtra(EXTRA_ABOUT, first.length > 4 && first[4] != null ? first[4] : "");
        java.util.ArrayList<String> alts = new java.util.ArrayList<>();
        for (int k = 1; k < plays.size(); k++) {
            String[] p = plays.get(k);
            alts.add(p[0] + "\u001f" + (p[1] == null ? "" : p[1]) + "\u001f" + (p[2] == null ? "" : p[2])
                    + "\u001f" + (p.length > 3 && p[3] != null ? p[3] : "") + "\u001f" + (p.length > 4 && p[4] != null ? p[4] : ""));
        }
        return i.putStringArrayListExtra(EXTRA_ALTS, alts);
    }

    /**
     * The same, with what Continue watching keeps of it (meta(): its name, TMDB id, poster, season and episode) and, for
     * an episode, its series' episodes (Vod.episodesJson) to go on with.
     */
    public static Intent intent(Context c, java.util.List<String[]> plays, String title, org.json.JSONObject meta, String episodes) {
        return intent(c, plays, title).putExtra(EXTRA_META, meta == null ? "" : meta.toString())
                .putExtra(EXTRA_EPS, episodes == null ? "" : episodes);
    }

    /** What Continue watching keeps of a film or episode (any of it may be empty or 0). */
    public static org.json.JSONObject meta(String name, int tmdb, boolean tv, String poster, int season, int episode, String episodeTitle) {
        return meta(name, tmdb, tv, poster, season, episode, episodeTitle, "", "");
    }

    /** The same, with its year and original title, for the player to look for its other copies by. */
    public static org.json.JSONObject meta(String name, int tmdb, boolean tv, String poster, int season, int episode, String episodeTitle,
                                           String year, String alt) {
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            o.put("name", name == null ? "" : name).put("tmdb", tmdb).put("tv", tv).put("poster", poster == null ? "" : poster)
                    .put("s", season).put("e", episode).put("ept", episodeTitle == null ? "" : episodeTitle)
                    .put("year", year == null ? "" : year).put("alt", alt == null ? "" : alt);
        } catch (org.json.JSONException ignored) {
            // what there is
        }
        return o;
    }

    /** A film or episode from Continue watching, played again from where it was left. */
    public static Intent intent(Context c, VodHistory.Entry e) {
        return intent(c, e.plays, e.title, meta(e.name, e.tmdb, e.tv, e.poster, e.season, e.episode, e.episodeTitle, e.year, e.alt), e.episodes);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String stored = getIntent().getStringExtra(EXTRA_URL);
        String firstLabel = getIntent().getStringExtra(EXTRA_LABEL);
        String firstAbout = getIntent().getStringExtra(EXTRA_ABOUT);
        plays.add(new String[]{stored, getIntent().getStringExtra(EXTRA_UA), getIntent().getStringExtra(EXTRA_REF), firstLabel == null ? "" : firstLabel,
                firstAbout == null ? "" : firstAbout});
        java.util.ArrayList<String> alts = getIntent().getStringArrayListExtra(EXTRA_ALTS);
        if (alts != null) for (String a : alts) plays.add(a.split("\u001f", -1));
        // The first that is still in a playlist.
        playing = -1;
        for (int k = 0; k < plays.size() && playing < 0; k++) {
            String u = Vod.address(this, plays.get(k)[0]);
            if (u != null && !u.isEmpty()) playing = k;
        }
        if (stored == null || playing < 0) {
            Toast.makeText(this, "This one isn't in " + TorBox.where(this) + " any more", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        url = Vod.address(this, plays.get(playing)[0]);
        resumeKey = Integer.toHexString(stored.hashCode());
        try {
            String m = getIntent().getStringExtra(EXTRA_META);
            if (m != null && !m.isEmpty()) meta = new org.json.JSONObject(m);
        } catch (org.json.JSONException ignored) {
            // nothing kept of it
        }
        episodesJson = getIntent().getStringExtra(EXTRA_EPS) == null ? "" : getIntent().getStringExtra(EXTRA_EPS);
        episodes = Vod.episodesFrom(episodesJson);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        view = new PlayerView(this);
        view.setShowNextButton(false);
        view.setShowPreviousButton(false);
        view.setKeepScreenOn(true);
        imax = new ImaxFit(view);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        ring = new LoadingRing(this);
        root.addView(ring, LoadingRing.over());
        // The information bar, top left: the name, then where it plays from and the picture's and sound's marks.
        infoBar = new LinearLayout(this);
        infoBar.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, getIntent().getStringExtra(EXTRA_TITLE), 18, Ui.TEXT, true);
        title.setShadowLayer(Ui.dp(this, 4), 0, 0, 0xCC000000);
        title.setMaxLines(2);
        infoBar.addView(title);
        tagRow = new Marks.Flow(this, Ui.dp(this, 6), Ui.dp(this, 5));
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-2, -2);
        trp.topMargin = Ui.dp(this, 6);
        infoBar.addView(tagRow, trp);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tp.leftMargin = tp.topMargin = Ui.dp(this, 22);
        tp.rightMargin = Ui.dp(this, 200);
        // The Glass look (VodGlass) has no bar at the top: the marks go in its Info sheet, the buttons at its foot.
        // Top right, with the controls: the sources (when there are several), the sleep timer, the small window, more.
        topRight = new LinearLayout(this);
        topRight.setGravity(Gravity.CENTER_VERTICAL);
        ccPill = pill("CC");
        ccPill.setContentDescription("Subtitles");
        ccPill.setOnClickListener(v -> {
            if (subs != null) subs.menu();
        });
        topRight.addView(ccPill, pillParams());
        sourceButton = new LinearLayout(this);
        sourceButton.setGravity(Gravity.CENTER_VERTICAL);
        sourceButton.setMinimumHeight(Ui.dp(this, 44));
        sourceButton.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 14), 0);
        sourceButton.setBackground(Ui.touch(this, false, 0x66000000, 22));
        sourceButton.setOnClickListener(v -> sourcesMenu());
        topRight.addView(sourceButton, pillParams());
        sleepPill = pill("");
        sleepPill.setOnClickListener(v -> sleepMenu());
        topRight.addView(sleepPill, pillParams());
        if (pipSupported()) {
            TextView pip = pill("▣");
            pip.setContentDescription("Small window");
            pip.setOnClickListener(v -> pipAndLeave());
            topRight.addView(pip, pillParams());
        }
        TextView more = pill("⋮");
        more.setContentDescription("Picture and turning");
        more.setOnClickListener(v -> moreMenu());
        topRight.addView(more, pillParams());
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        sp.rightMargin = sp.topMargin = Ui.dp(this, 16);
        showSleep();
        // The player's own controls off: the Glass overlay instead, a tap anywhere on the picture bringing it up.
        view.setUseController(false);
        View tap = new View(this);
        tap.setOnClickListener(v -> glass.show(!glass.shown()));
        root.addView(tap, new FrameLayout.LayoutParams(-1, -1));
        glass = new VodGlass(this, glassHost);
        root.addView(glass, new FrameLayout.LayoutParams(-1, -1));
        // The followed clubs' game on now and the alerts, over the film (ScoreBoard), out of the controls' way.
        board = new ScoreBoard(this, new ScoreBoard.Source() {
            @Override public Channel channel() { return null; }

            @Override public com.gathin.tvhomephone.sports.Game game() { return null; }

            @Override public long behindMs(boolean channelGame) { return 0; }

            @Override public void tapped() {
                glass.show(true);
            }

            @Override public void held() {
                ScoreBoard.setOn(VodPlayerActivity.this, false);
                board.stop();
                board.view.setVisibility(View.GONE);
                android.widget.Toast.makeText(VodPlayerActivity.this, com.gathin.tvhomephone.R.string.live4_board_off, android.widget.Toast.LENGTH_LONG).show();
            }

            @Override public void alertTapped(com.gathin.tvhomephone.sports.Events.Alert a) {}
        });
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        bp.leftMargin = Ui.dp(this, 22);
        bp.topMargin = Ui.dp(this, 18);
        root.addView(board.view, 1, bp);
        guard = new BurnGuard(this, 2f, new View[]{board.view}, new BurnGuard.Dims[]{board.bug});
        board.changed = guard::poke;
        board.view.setVisibility(ScoreBoard.on(this) ? View.VISIBLE : View.GONE);
        setRequestedOrientation(TURNS[Math.max(0, Math.min(TURNS.length - 1, look().getInt("turn", 0)))]);
        // Under the camera's cutout, edge to edge with the bars away (FullScreen): the film reaches the very edge (fitted,
        // centred, at its own shape unless Fill or Zoom is chosen, which fill under the cutout too). The video is never
        // padded; the controls (the Glass overlay, the scoreboard, Up next) keep clear of the cutout and the bars.
        FullScreen.enter(this);
        FullScreen.padControls(root, ins -> {
            cut = FullScreen.controls(ins);
            clearCutout();
        }, glass);
        setContentView(root);

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true);
        // One stream at a time: Live TV's (in its small window, or about to be let go) stops for the film.
        Playback.get(this).stop();
        // A film's buffer (Playback.filmLoad: 2.5 s to start, up to a minute ahead), the Wi-Fi held while it plays.
        player = new ExoPlayer.Builder(this, renderers).setLoadControl(Playback.filmLoad()).build();
        lock = new PlayLock(this, "film");
        player.addListener(lock.follow(player));
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        NightSound.follow(this, player);
        view.setPlayer(player);
        enhance = new EnhanceControl(this, player, () -> new int[]{view.getWidth(), view.getHeight()});
        applyShape(shape(), false);
        player.addListener(ring.follower());
        subs = new VodSubtitles(this, player, view, resumeKey, meta, getIntent().getStringExtra(EXTRA_TITLE), this::subsChanged);
        subs.start();
        subsChanged();
        load(0);
        long at = prefs().getLong(resumeKey, 0);
        if (at > RESUME_AFTER) {
            player.seekTo(at);
            Toast.makeText(this, "Carrying on from " + clock(at), Toast.LENGTH_SHORT).show();
        }
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException e) {
                if (next()) {
                    Toast.makeText(VodPlayerActivity.this, TorBox.from(plays.get(playing)[0]) ? "Trying TorBox's copy"
                            : "Trying your other playlist", Toast.LENGTH_SHORT).show();
                    return;
                }
                ring.hide();
                Toast.makeText(VodPlayerActivity.this, TorBox.from(plays.get(playing)[0]) ? "It wouldn't play from TorBox"
                        : "It wouldn't play from your playlist", Toast.LENGTH_LONG).show();
            }

            @Override public void onTracksChanged(@NonNull androidx.media3.common.Tracks tracks) {
                showTags();
            }

            @Override public void onVideoSizeChanged(@NonNull androidx.media3.common.VideoSize size) {
                imax.videoChanged();
                showTags();
                if (pipSupported()) setPictureInPictureParams(pipParams());
            }

            // Android 12 and later: straight into the small window as the app is left, only while it plays.
            @Override public void onIsPlayingChanged(boolean playing) {
                if (pipSupported() && !isFinishing()) setPictureInPictureParams(pipParams());
            }

            @Override public void onPlaybackStateChanged(int s) {
                if (s != Player.STATE_ENDED) return;
                prefs().edit().remove(resumeKey).apply();
                VodHistory.remove(VodPlayerActivity.this, resumeKey);
                if (sleepAtEnd) {
                    sleep.run();
                    return;
                }
                offerNext();
            }
        });
        player.prepare();
        player.setPlayWhenReady(true);
        showSources();
        showTags();
        if (pipSupported()) setPictureInPictureParams(pipParams());
        lookForMore();
        glass.show(true);
    }

    // ---- the Glass overlay (VodGlass) ---------------------------------------------------------------------------

    private VodGlass glass;
    /** What the Info sheet shows, read once from TMDB (details and More Like This) when first asked for. */
    private VodGlass.Sheet sheet;
    private boolean sheetAsked;

    private final VodGlass.Host glassHost = new VodGlass.Host() {
        @Override public String title() {
            String n = meta.optString("name", "");
            return n.isEmpty() ? String.valueOf(getIntent().getStringExtra(EXTRA_TITLE)) : n;
        }

        @Override public String kicker() {
            return episodeLine();
        }

        @Override public long position() {
            return player == null ? 0 : Math.max(0, player.getCurrentPosition());
        }

        @Override public long duration() {
            long d = player == null ? C.TIME_UNSET : player.getDuration();
            return d == C.TIME_UNSET ? 0 : Math.max(0, d);
        }

        @Override public long buffered() {
            return player == null ? 0 : player.getBufferedPosition();
        }

        @Override public boolean playing() {
            return player != null && player.isPlaying();
        }

        @Override public void toggle() {
            if (player == null) return;
            if (player.isPlaying()) player.pause();
            else player.play();
        }

        @Override public void seekTo(long ms) {
            if (player != null) player.seekTo(Math.max(0, ms));
        }

        @Override public void subtitles() {
            if (subs != null) subs.menu();
        }

        @Override public void audio() {
            audioMenu();
        }

        @Override public boolean pipAvailable() {
            return pipSupported();
        }

        @Override public void pip() {
            pipAndLeave();
        }

        @Override public void more() {
            glassMore();
        }

        @Override public boolean imaxOn() {
            return shape() == IMAX;
        }

        @Override public void imax() {
            toggleImax();
        }

        @Override public void imaxMenu() {
            List<VodGlass.Row> rows = new ArrayList<>();
            boolean on = shape() == IMAX;
            rows.add(new VodGlass.Row("Off", "", !on, () -> {
                if (shape() == IMAX) toggleImax();
            }));
            rows.add(new VodGlass.Row("IMAX", getString(com.gathin.tvhomephone.R.string.live_imax_note), on, () -> {
                if (shape() != IMAX) toggleImax();
            }));
            VodGlass.menu(VodPlayerActivity.this, "IMAX", rows);
        }

        @Override public boolean enhanceOn() {
            return EnhanceControl.mode(VodPlayerActivity.this) > Enhance.OFF;
        }

        @Override public void enhance() {
            chooseEnhance(VodGlass.nextEnhance(EnhanceControl.mode(VodPlayerActivity.this)));
        }

        @Override public boolean series() {
            return !episodes.isEmpty();
        }

        @Override public void tab(int which) {
            openSheet(which);
        }
    };

    /** An episode's "S1 E3 · Arrival", a film's year. */
    private String episodeLine() {
        int s = meta.optInt("s"), e = meta.optInt("e");
        String ept = meta.optString("ept", "");
        if (e > 0) return (s > 0 ? "S" + s + " " : "") + "E" + e + (ept.isEmpty() ? "" : "  ·  " + ept);
        return meta.optString("year", "");
    }

    /** IMAX's button: Normal (the shape films start with) and IMAX in turn, kept for this film or series. */
    private void toggleImax() {
        int global = Math.max(0, Math.min(SHAPES.length - 1, look().getInt("shape", 0)));
        int to = shape() == IMAX ? (global == IMAX ? 0 : global) : IMAX;
        Imax.remember(shapes(), titleKey(), to, global);
        applyShape(to, false);
        VodGlass.toast(root, to == IMAX ? "IMAX on" : "IMAX off");
        glass.lights();
    }

    /** Enhance's button: the next of Off, Auto, Strong (or its menu's choice), with a word of what it is now. */
    private void chooseEnhance(int mode) {
        EnhanceControl.setMode(this, mode);
        if (enhance != null) enhance.changed();
        VodGlass.toast(root, VodGlass.enhanceWords(mode, enhance != null && enhance.on(), EnhanceControl.why()));
        glass.lights();
    }

    /** The film's sound tracks in a frosted menu, the one playing ticked; Night sound under them. */
    private void audioMenu() {
        if (player == null) return;
        List<VodGlass.Row> rows = new ArrayList<>();
        for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                androidx.media3.common.Format f = g.getTrackFormat(i);
                String lang = f.language == null || f.language.isEmpty() || f.language.equals("und") ? "Sound"
                        : new java.util.Locale(f.language).getDisplayLanguage(java.util.Locale.UK);
                String ch = f.channelCount >= 8 ? "7.1" : f.channelCount >= 6 ? "5.1" : f.channelCount == 2 ? "Stereo" : f.channelCount == 1 ? "Mono" : "";
                String label = f.label == null ? "" : f.label;
                int index = i;
                rows.add(new VodGlass.Row(lang + (ch.isEmpty() ? "" : "  ·  " + ch), label, g.isTrackSelected(i), () ->
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), index)).build())));
            }
        }
        if (rows.isEmpty()) rows.add(new VodGlass.Row("The film's sound", "Its tracks show once it plays", true, null));
        if (NightSound.available()) rows.add(new VodGlass.Row("Night sound", NightSound.on(this) ? "On" : "Off", false,
                () -> NightSound.set(this, !NightSound.on(this))));
        VodGlass.menu(this, "Audio", rows);
    }

    /** More: the sources, the sleep timer, the picture's shape and turning, Enhance's three. */
    private void glassMore() {
        List<VodGlass.Row> rows = new ArrayList<>();
        rows.add(new VodGlass.Row(plays.size() > 1 ? "Sources  ·  " + plays.size() : "Source", SourceInfo.of(plays.get(playing)).from(), false,
                this::sourcesMenu));
        rows.add(new VodGlass.Row("Sleep timer", sleepPill == null ? "" : String.valueOf(sleepPill.getText()), false, this::sleepMenu));
        rows.add(new VodGlass.Row("Picture and turning", SHAPE_NAMES[shape()], false, this::moreMenu));
        for (int m = Enhance.OFF; m <= Enhance.STRONG; m++) {
            int mode = m;
            rows.add(new VodGlass.Row("Enhance  ·  " + Enhance.NAMES[m], m == Enhance.OFF ? "" : Enhance.ABOUT_EACH[m],
                    EnhanceControl.mode(this) == m, () -> chooseEnhance(mode)));
        }
        VodGlass.menu(this, "More", rows);
    }

    /** A tab's sheet: Info, Episodes, More Like This (TMDB's details and recommendations read once, off the main thread). */
    private void openSheet(int which) {
        if (sheet == null) sheet = baseSheet();
        int tmdb = meta.optInt("tmdb");
        boolean tv = meta.optBoolean("tv");
        if (sheetAsked || tmdb <= 0) {
            VodGlass.sheet(this, sheet, which, glass.tabs());
            return;
        }
        sheetAsked = true;
        Context app = getApplicationContext();
        com.gathin.tvhomephone.App.io.execute(() -> {
            org.json.JSONObject d = null;
            List<com.gathin.tvhomephone.watch.Title> like = new ArrayList<>();
            try {
                d = com.gathin.tvhomephone.watch.Tmdb.detailsKept(app, tmdb, tv);
                like.addAll(com.gathin.tvhomephone.watch.Tmdb.list(app, (tv ? "tv/" : "movie/") + tmdb + "/recommendations", tv, 1));
            } catch (java.io.IOException | RuntimeException ignored) {
                // what there is
            }
            org.json.JSONObject got = d;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (got != null) {
                    sheet.story = got.optString("overview", sheet.story);
                    sheet.meta = com.gathin.tvhomephone.watch.CoverText.meta(got, tv);
                }
                for (com.gathin.tvhomephone.watch.Title t : like) {
                    if (t.id == tmdb || sheet.like.size() >= 20) continue;
                    sheet.like.add(new String[]{t.poster, t.title, String.valueOf(t.id), t.tv ? "tv" : "movie"});
                }
                VodGlass.sheet(this, sheet, which, glass.tabs());
            });
        });
    }

    private VodGlass.Sheet baseSheet() {
        VodGlass.Sheet s = new VodGlass.Sheet();
        s.name = glassHost.title();
        s.line = meta.optInt("e") > 0 ? episodeLine() : "";
        s.picture = meta.optString("poster", "");
        s.marks = tagRow;
        s.beginning = () -> {
            if (player != null) {
                player.seekTo(0);
                player.play();
            }
        };
        s.details = () -> {
            int tmdb = meta.optInt("tmdb");
            if (tmdb <= 0) {
                Toast.makeText(this, "No page for this one", Toast.LENGTH_SHORT).show();
                return;
            }
            com.gathin.tvhomephone.watch.Title t = new com.gathin.tvhomephone.watch.Title();
            t.id = tmdb;
            t.tv = meta.optBoolean("tv");
            t.title = s.name;
            t.poster = s.picture.isEmpty() ? null : s.picture;
            com.gathin.tvhomephone.watch.TitleActivity.open(this, t);
        };
        for (Vod.Episode e : episodes) {
            s.episodes.add(new int[]{e.season, e.number});
            s.episodeTitles.add(e.title == null || e.title.isEmpty() ? "Episode " + e.number : e.title);
        }
        s.playingSeason = meta.optInt("s");
        s.playingNumber = meta.optInt("e");
        s.playEpisode = (season, number) -> {
            for (Vod.Episode e : episodes) {
                if (e.season == season && e.number == number) {
                    if (season == s.playingSeason && number == s.playingNumber) return;
                    playEpisode(e);
                    return;
                }
            }
        };
        s.openLike = i -> {
            String[] t = s.like.get(i);
            com.gathin.tvhomephone.watch.Title x = new com.gathin.tvhomephone.watch.Title();
            x.id = Integer.parseInt(t[2]);
            x.tv = "tv".equals(t[3]);
            x.title = t[1];
            x.poster = t[0];
            com.gathin.tvhomephone.watch.TitleActivity.open(this, x);
        };
        return s;
    }

    // ---- the sources --------------------------------------------------------------------------------------------

    /** The source button: the mark of where it plays from (TorBox's, or which playlist's), and how many sources there are. */
    private void showSources() {
        if (sourceButton == null || plays.isEmpty()) return;
        sourceButton.removeAllViews();
        SourceInfo s = SourceInfo.of(plays.get(playing));
        sourceButton.addView(SourceSheet.mark(this, s, Ui.dp(this, 28)));
        TextView t = Ui.text(this, plays.size() > 1 ? "Sources · " + plays.size() : "Source", 14, Ui.TEXT, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 9);
        sourceButton.addView(t, lp);
        sourceButton.setContentDescription("Playing from " + s.from() + (plays.size() > 1 ? ". " + plays.size() + " sources: choose another" : ""));
    }

    /**
     * Every source for it in a sheet: TorBox's and the playlists' marked as such, each with its picture's and sound's
     * logos and its file; the one playing ticked. Another one picked carries on from the same moment.
     */
    private void sourcesMenu() {
        if (plays.isEmpty() || isFinishing()) return;
        long pos = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        String note = plays.size() > 1 ? "Pick another and it carries on from " + clock(pos) + "."
                : lookedForMore ? "No other copy in " + TorBox.where(this) + "." : "Looking for other copies in " + TorBox.where(this) + "…";
        SourceSheet.show(this, "Play from", note, plays, playing, this::switchTo);
    }

    /** That source from the same moment (or a word that it has gone). */
    private void switchTo(int w) {
        if (w == playing || player == null || w < 0 || w >= plays.size()) return;
        String u = Vod.address(this, plays.get(w)[0]);
        if (u == null || u.isEmpty()) {
            Toast.makeText(this, "That one isn't in " + TorBox.where(this) + " any more", Toast.LENGTH_SHORT).show();
            return;
        }
        long pos = Math.max(0, player.getCurrentPosition());
        playing = w;
        url = u;
        load(pos);
        player.prepare();
        player.setPlayWhenReady(true);
        showSources();
        showTags();
        Toast.makeText(this, "Playing from " + SourceInfo.of(plays.get(w)).from(), Toast.LENGTH_SHORT).show();
    }

    /**
     * Its other copies, looked for once in the background (TorBox's and every playlist's, as its page looks), added to
     * the sources: so one started from Continue watching, or before TorBox was set up, can still change source.
     */
    private void lookForMore() {
        String name = meta.optString("name", "");
        if (lookedForMore || name.isEmpty()) {
            lookedForMore = true;
            return;
        }
        boolean tv = meta.optBoolean("tv");
        int season = meta.optInt("s"), number = meta.optInt("e"), tmdb = meta.optInt("tmdb");
        String year = meta.optString("year", ""), alt = meta.optString("alt", "");
        Context app = getApplicationContext();
        com.gathin.tvhomephone.App.io.execute(() -> {
            java.util.List<String[]> found = new java.util.ArrayList<>();
            try {
                Vod.Item it = Vod.find(app, name, alt, year, tmdb, tv);
                if (it != null && !tv) found.addAll(it.plays());
                if (it != null && tv) {
                    for (Vod.Episode ep : Vod.episodes(app, it)) if (ep.season == season && ep.number == number) found.addAll(ep.plays());
                }
            } catch (RuntimeException ignored) {
                // none more this time
            }
            runOnUiThread(() -> {
                lookedForMore = true;
                if (isFinishing() || isDestroyed()) return;
                if (Vod.mergePlays(plays, found) > 0) showSources();
                showTags();
            });
        });
    }

    // ---- the information bar ------------------------------------------------------------------------------------

    /**
     * Where it plays from (TorBox's mark, or the playlist's), then the picture's and sound's marks with their logos: as the
     * stream itself says them once its tracks are known, as its name says them until then.
     */
    private void showTags() {
        if (tagRow == null || plays.isEmpty()) return;
        tagRow.removeAllViews();
        SourceInfo s = SourceInfo.of(plays.get(playing));
        tagRow.addView(SourceSheet.mark(this, s, Ui.dp(this, 24)));
        String video = "", hdr = "", audio = "";
        if (player != null) {
            video = MediaTags.video(player.getVideoFormat());
            hdr = MediaTags.hdr(player.getVideoFormat());
            audio = MediaTags.audio(player.getAudioFormat());
        }
        boolean picture = !video.isEmpty();
        java.util.List<Marks.Mark> marks = new java.util.ArrayList<>(Marks.of(picture ? video : s.video, !picture && s.hd,
                picture ? hdr : s.hdr, audio.isEmpty() ? s.audio : audio, false));
        if (subs != null && subs.hasOwn()) marks.add(new Marks.Mark(0, "CC", "Subtitles"));
        // The same marks as Live TV's, with the logos of the formats that have them (4K UHD, Dolby Vision, Dolby Atmos…).
        for (Marks.Mark m : marks) tagRow.addView(Marks.box(this, m, Ui.dp(this, 24), 12f));
        tagRow.setContentDescription(s.from() + (marks.isEmpty() ? "" : ", " + Marks.spoken(marks)));
    }

    /** The CC button lit while subtitles are on, and the information bar's marks again. */
    private void subsChanged() {
        if (ccPill == null || subs == null) return;
        ccPill.setBackground(Ui.touch(this, subs.isOn(), 0x66000000, 22));
        showTags();
    }

    // ---- the picture's shape, which way round, the small window -------------------------------------------------

    private SharedPreferences look() {
        return getApplicationContext().getSharedPreferences("vod_look", Context.MODE_PRIVATE);
    }

    private TextView pill(String words) {
        TextView t = Ui.text(this, words, 14, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(this, 44));
        t.setMinWidth(Ui.dp(this, 44));
        t.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        t.setBackground(Ui.touch(this, false, 0x66000000, 22));
        return t;
    }

    private LinearLayout.LayoutParams pillParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 8);
        return lp;
    }

    /** This film's or series' own key for what is remembered of it: its TMDB id, else its name. */
    private String titleKey() {
        int tmdb = meta.optInt("tmdb");
        String name = meta.optString("name", getIntent().getStringExtra(EXTRA_TITLE));
        return tmdb > 0 ? "tmdb:" + tmdb : name == null || name.isEmpty() ? null : "name:" + name;
    }

    private Imax.Store shapes() {
        SharedPreferences p = look();
        return new Imax.Store() {
            @Override public String get(String key) { return p.getString(key, null); }

            @Override public void put(String key, String value) { p.edit().putString(key, value).apply(); }
        };
    }

    /** The shape for this film or series: its own pick, else the one films start with (Fit unless changed). */
    private int shape() {
        int global = Math.max(0, Math.min(SHAPES.length - 1, look().getInt("shape", 0)));
        return Math.max(0, Math.min(SHAPES.length - 1, Imax.modeFor(shapes(), titleKey(), global)));
    }

    private void applyShape(int shape, boolean tell) {
        view.setResizeMode(SHAPES[shape]);
        imax.set(shape == IMAX, true);
        if (tell && shape == IMAX) {
            if (imaxTag == null) {
                imaxTag = Ui.text(this, "IMAX", 14, 0xFFFFFFFF, true);
                imaxTag.setLetterSpacing(0.12f);
                imaxTag.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
                imaxTag.setBackground(Ui.touch(this, false, 0xAA000000, 8));
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
                lp.topMargin = Ui.dp(this, 70);
                lp.rightMargin = Ui.dp(this, 16);
                root.addView(imaxTag, lp);
            }
            imaxTag.animate().cancel();
            imaxTag.setAlpha(1f);
            imaxTag.setVisibility(View.VISIBLE);
            imaxTag.animate().alpha(0f).setStartDelay(2000).setDuration(300).start();
        }
    }

    /** The picture's shape (for this film or series) and which way round it turns, and Enhance picture. */
    private void moreMenu() {
        String[] items = new String[SHAPE_NAMES.length + TURN_NAMES.length + 3];
        int shape = shape(), turn = look().getInt("turn", 0);
        for (int i = 0; i < SHAPE_NAMES.length; i++) items[i] = (i == shape ? "✓  " : "     ") + "Picture: " + SHAPE_NAMES[i];
        for (int i = 0; i < TURN_NAMES.length; i++) items[SHAPE_NAMES.length + i] = (i == turn ? "✓  " : "     ") + TURN_NAMES[i];
        int e = items.length - 3;
        items[e] = "     " + Enhance.TITLE + ": " + Enhance.value(EnhanceControl.mode(this), enhance.on() ? "" : EnhanceControl.why());
        items[e + 1] = "     " + Enhance.noteFor(EnhanceControl.mode(this), enhance.on(), EnhanceControl.why());
        items[items.length - 1] = "     " + (NightSound.available() ? (NightSound.on(this) ? "Night sound: on" : "Night sound: off") : "Night sound (Android 9 and later)");
        new androidx.appcompat.app.AlertDialog.Builder(this).setItems(items, (d, w) -> {
            if (w < SHAPE_NAMES.length) {
                // Kept for this film or series; the picture IMAX reframes can't add what was never filmed (the note says so).
                Imax.remember(shapes(), titleKey(), w, Math.max(0, Math.min(SHAPES.length - 1, look().getInt("shape", 0))));
                applyShape(w, true);
                if (w == IMAX) android.widget.Toast.makeText(this, getString(com.gathin.tvhomephone.R.string.live_imax_note), android.widget.Toast.LENGTH_LONG).show();
            } else if (w == e) {
                int next = (EnhanceControl.mode(this) + 1) % (Enhance.STRONG + 1);
                EnhanceControl.setMode(this, next);
                enhance.changed();
                android.widget.Toast.makeText(this, Enhance.TITLE + ": " + Enhance.NAMES[next] + ". " + Enhance.noteFor(next, enhance.on(), EnhanceControl.why()),
                        android.widget.Toast.LENGTH_LONG).show();
            } else if (w == e + 1) {
                return;
            } else if (w < SHAPE_NAMES.length + TURN_NAMES.length) {
                int t = w - SHAPE_NAMES.length;
                look().edit().putInt("turn", t).apply();
                setRequestedOrientation(TURNS[t]);
            } else if (NightSound.available()) {
                NightSound.set(this, !NightSound.on(this));
            }
        }).show();
    }

    private boolean pipSupported() {
        return android.os.Build.VERSION.SDK_INT >= 26
                && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private android.app.PictureInPictureParams pipParams() {
        android.app.PictureInPictureParams.Builder b = new android.app.PictureInPictureParams.Builder();
        androidx.media3.common.VideoSize vs = player == null ? null : player.getVideoSize();
        if (vs != null && vs.width > 0 && vs.height > 0) {
            float r = vs.width * vs.pixelWidthHeightRatio / vs.height;
            r = Math.max(0.42f, Math.min(2.39f, r));
            b.setAspectRatio(new android.util.Rational(Math.round(r * 1000), 1000));
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(player != null && player.isPlaying());
        return b.build();
    }

    /** The film on in a small window over other apps (it carries on playing there); false when it can't go. */
    private boolean enterPip() {
        if (!pipSupported()) return false;
        try {
            return enterPictureInPictureMode(pipParams());
        } catch (IllegalStateException e) {
            Toast.makeText(this, "This phone has the small window turned off for Homefield", Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** The small window asked for with its button: once the film is in it, the app goes to the home screen. */
    private boolean leaveOnPip;

    private void pipAndLeave() {
        leaveOnPip = true;
        if (!enterPip()) leaveOnPip = false;
    }

    /** The phone's home screen, with the small window over it. */
    private void goHome() {
        if (!isInPictureInPictureMode()) return;
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) {
            // no home screen to go to: the app stays behind the small window
        }
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (android.os.Build.VERSION.SDK_INT < 31 && pipSupported() && player != null && player.isPlaying()) enterPip();
    }

    /** The scoreboard and Up next, in from the cutout's side and the bars as much as they cover. */
    private void clearCutout() {
        if (board != null && board.view.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams bp = (FrameLayout.LayoutParams) board.view.getLayoutParams();
            bp.leftMargin = Ui.dp(this, 22) + cut.left;
            bp.topMargin = Ui.dp(this, 18) + cut.top;
            board.view.setLayoutParams(bp);
        }
        if (nextCard != null && nextCard.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) nextCard.getLayoutParams();
            lp.rightMargin = Ui.dp(this, 24) + cut.right;
            lp.bottomMargin = Ui.dp(this, 24) + cut.bottom;
            nextCard.setLayoutParams(lp);
        }
    }

    /** Back in front (a dialog or sheet gone, the small window closed): the bars put away again. */
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) FullScreen.hideBars(this);
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip, @NonNull android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        if (!inPip) FullScreen.enter(this);
        if (board != null) board.view.setVisibility(inPip || !ScoreBoard.on(this) ? View.GONE : View.VISIBLE);
        if (inPip) {
            if (leaveOnPip) {
                leaveOnPip = false;
                view.postDelayed(this::goHome, 150);
            }
            glass.show(false);
            if (nextCard != null) nextCard.setVisibility(View.GONE);
        } else if (getLifecycle().getCurrentState() == androidx.lifecycle.Lifecycle.State.CREATED) {
            // The small window was closed: so is the film (where it got to is kept).
            finish();
        } else {
            if (nextCard != null) nextCard.setVisibility(View.VISIBLE);
        }
    }

    /** The one playing now given to the player, from position (ms). */
    private void load(long position) {
        String[] p = plays.get(playing);
        Channel as = new Channel("vod:" + resumeKey, getIntent().getStringExtra(EXTRA_TITLE), "", "", url, "", p[1], p[2], 0);
        player.setMediaSource(Streams.film(as, url.contains(".m3u8")), position);
    }

    /** On to the next playlist (or TorBox) that has it, from where it had got to; false when there is none left. */
    private boolean next() {
        if (player == null) return false;
        long pos = Math.max(0, player.getCurrentPosition());
        for (int k = playing + 1; k < plays.size(); k++) {
            String u = Vod.address(this, plays.get(k)[0]);
            if (u == null || u.isEmpty()) continue;
            playing = k;
            url = u;
            load(pos);
            player.prepare();
            player.setPlayWhenReady(true);
            showSources();
            showTags();
            return true;
        }
        return false;
    }

    @Override protected void onStart() {
        super.onStart();
        if (board != null && ScoreBoard.on(this)) {
            board.start();
            guard.start();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (board != null && !isInPictureInPictureMode()) {
            board.stop();
            guard.stop();
        }
        if (player == null || isInPictureInPictureMode()) return;
        // Where it was left: kept unless it was nearly over.
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        SharedPreferences.Editor e = prefs().edit();
        if (pos > RESUME_AFTER && (dur <= 0 || dur - pos > END_GAP)) e.putLong(resumeKey, pos);
        else if (dur > 0 && dur - pos <= END_GAP) e.remove(resumeKey);
        e.apply();
        if (pos > RESUME_AFTER || (dur > 0 && dur - pos <= END_GAP)) {
            VodHistory.Entry v = entry(pos, dur);
            VodHistory.record(this, v);
            // And Home's Recently watched, played to its end or not.
            Watched.vod(this, v, dur > 0 && dur - pos <= END_GAP);
        }
        player.pause();
    }

    /** What Continue watching keeps of this one, at this position. */
    private VodHistory.Entry entry(long pos, long dur) {
        VodHistory.Entry v = new VodHistory.Entry();
        v.key = resumeKey;
        v.title = getIntent().getStringExtra(EXTRA_TITLE) == null ? "" : getIntent().getStringExtra(EXTRA_TITLE);
        v.name = meta.optString("name", v.title);
        if (v.name.isEmpty()) v.name = v.title;
        v.tmdb = meta.optInt("tmdb");
        v.tv = meta.optBoolean("tv");
        v.poster = meta.optString("poster");
        v.season = meta.optInt("s");
        v.episode = meta.optInt("e");
        v.episodeTitle = meta.optString("ept");
        v.year = meta.optString("year");
        v.alt = meta.optString("alt");
        v.position = pos;
        v.duration = Math.max(0, dur);
        v.at = System.currentTimeMillis();
        v.plays.addAll(plays);
        v.episodes = episodesJson;
        return v;
    }

    // ---- the next episode ---------------------------------------------------------------------------------------

    /** At an episode's end: the next one offered, playing after NEXT_IN seconds unless stopped. */
    private void offerNext() {
        if (episodes.isEmpty() || isFinishing()) return;
        int at = Vod.nextIndex(episodes, meta.optInt("s"), meta.optInt("e"));
        if (at < 0) return;
        Vod.Episode ep = episodes.get(at);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        card.setPadding(pad, pad, pad, Ui.dp(this, 12));
        card.setBackground(Ui.round(this, 0xEB0B0C21, 18));
        TextView label = Ui.text(this, "NEXT EPISODE", 11, Ui.DIM, true);
        label.setLetterSpacing(0.08f);
        card.addView(label);
        String own = ep.title == null ? "" : ep.title.trim();
        String name = meta.optString("name");
        TextView what = Ui.text(this, (ep.season > 0 ? "S" + ep.season + " " : "") + "E" + ep.number
                + (own.isEmpty() || own.equalsIgnoreCase(name) ? "" : " · " + own), 16, Ui.TEXT, true);
        what.setMaxLines(2);
        what.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        card.addView(what);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView play = Ui.text(this, "", 14, Ui.NAVY_INK, true);
        play.setGravity(Gravity.CENTER);
        play.setMinHeight(Ui.dp(this, 44));
        play.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        play.setBackground(Ui.touch(this, false, Ui.TEXT, 22));
        TextView cancel = Ui.text(this, "Cancel", 14, Ui.TEXT, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(Ui.dp(this, 44));
        cancel.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 8), 0);
        row.addView(play);
        row.addView(cancel);
        card.addView(row);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 300), -2, Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = lp.bottomMargin = Ui.dp(this, 24);
        root.addView(card, lp);
        nextCard = card;
        clearCutout();
        int[] left = {NEXT_IN};
        Runnable[] count = new Runnable[1];
        count[0] = () -> {
            if (nextCard != card) return;
            if (left[0] <= 0) {
                playEpisode(ep);
                return;
            }
            play.setText("Play now · " + left[0]);
            left[0]--;
            h.postDelayed(count[0], 1000);
        };
        count[0].run();
        play.setOnClickListener(v -> playEpisode(ep));
        cancel.setOnClickListener(v -> {
            h.removeCallbacks(count[0]);
            root.removeView(card);
            nextCard = null;
        });
    }

    /** That episode in a new player (its own resume and Continue watching entry), this one closed. */
    private void playEpisode(Vod.Episode ep) {
        if (isFinishing()) return;
        nextCard = null;
        String name = meta.optString("name");
        String title = (name.isEmpty() ? "" : name + " · ") + (ep.season > 0 ? "S" + ep.season + " " : "") + "E" + ep.number;
        org.json.JSONObject m = meta(name, meta.optInt("tmdb"), true, meta.optString("poster"), ep.season, ep.number, ep.title,
                meta.optString("year"), meta.optString("alt"));
        startActivity(intent(this, ep.plays(), title, m, episodesJson));
        finish();
    }

    // ---- the sleep timer ----------------------------------------------------------------------------------------

    private void sleepMenu() {
        boolean episode = meta.optBoolean("tv") || !episodes.isEmpty();
        String[] items = {"Off", "15 minutes", "30 minutes", "60 minutes", episode ? "End of this episode" : "End of this film"};
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Sleep timer").setItems(items, (d, w) -> {
            h.removeCallbacks(sleep);
            sleepAt = 0;
            sleepAtEnd = w == 4;
            if (w >= 1 && w <= 3) {
                int min = w == 1 ? 15 : w == 2 ? 30 : 60;
                sleepAt = System.currentTimeMillis() + min * 60_000L;
                h.postDelayed(sleep, min * 60_000L);
            }
            if (w > 0) Toast.makeText(this, w == 4 ? "Stops at the end" : "Stops in " + items[w], Toast.LENGTH_SHORT).show();
            showSleep();
        }).show();
    }

    private void showSleep() {
        if (sleepPill == null) return;
        if (sleepAtEnd) sleepPill.setText("Sleep · at the end");
        else if (sleepAt > 0) sleepPill.setText("Sleep · " + Math.max(1, (sleepAt - System.currentTimeMillis() + 59_999) / 60_000) + " min");
        else sleepPill.setText("Sleep");
        if (sleepAt > 0) h.postDelayed(this::showSleep, 30_000);
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (subs != null) subs.release();
        if (imax != null) imax.stop();
        if (lock != null) lock.release();
        if (player != null) {
            if (enhance != null) enhance.detach();
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    private SharedPreferences prefs() {
        return getApplicationContext().getSharedPreferences("vod_resume", Context.MODE_PRIVATE);
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.UK, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.UK, "%d:%02d", s / 60, s % 60);
    }
}
