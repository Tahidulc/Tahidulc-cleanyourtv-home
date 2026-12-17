package com.gathin.homefieldtv;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Copies;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.SkipDb;
import com.gathin.homefieldtv.engine.SkipLearn;
import com.gathin.homefieldtv.engine.SkipTimes;
import com.gathin.homefieldtv.engine.Streams;
import com.gathin.homefieldtv.engine.Tmdb;
import com.gathin.homefieldtv.engine.TorBox;
import com.gathin.homefieldtv.prefs.Afr;
import com.gathin.homefieldtv.prefs.OtherPrefs;
import com.gathin.homefieldtv.prefs.Picture;
import com.gathin.homefieldtv.prefs.PlayerPrefs;
import com.gathin.homefieldtv.prefs.PlayerSetup;
import com.gathin.homefieldtv.subs.OpenSubtitles;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A film or an episode from the family's own playlists or TorBox, full screen, as the family asked: "improve the player
 * whilst watching movies and TV shows to have all the features you'd expect and you can choose different sources,
 * subtitles with open subtitles support"), in the Glass look the family then asked for ("make the player look like
 * this", VodOverlay draws it):
 *
 * <pre>
 *   any key            the overlay, the remote on the bar: the title large at the bottom left, the bar with the time
 *                      gone under the playhead and the time left at its end, round buttons at the right (Sources with
 *                      several, Subtitles, Audio, Speed, Picture: VodMenu's frosted menus) and the tabs under the bar
 *                      (Info, Episodes for a series, More Like This, Chapters where there are any: VodTabs). On the
 *                      bar OK plays and pauses and Left and Right move the spot (as on the plain picture); Up goes to
 *                      the buttons (each one's menu shows as the remote rests on it; Up or OK goes into it), Down to
 *                      the tabs and their card. It goes after OVERLAY_MS untouched while playing; Back goes back a step
 *   Left and Right     on the plain picture: back and on at once, with the scrubber, its bubble and the picture at the
 *                      spot over it (ScrubFrames; Settings › VOD › Skip steps a press, then 30 s, a minute and five
 *                      minutes the longer the key is held); the picture plays on where it was until the remote rests,
 *                      then jumps there by itself (SEEK_REST_MS after the last press, never while the key is held: the
 *                      family's "I don't want to press ok"); OK jumps at once, Back stays where the picture is
 *   media keys         play/pause, play, pause, rewind and fast forward (as Left and Right), next and previous episode,
 *                      stop; CC opens the Subtitles menu, the audio key Audio's, INFO the Info card; MENU the buttons
 *   Up / Down          on the plain picture: the sources (when there are several) / the overlay
 *   Back               closes what is open, then stops and keeps the place (Resume and Continue watching)
 * </pre>
 *
 * <p>A film's own page is its cover (TitleScreen: cover B with every source), so a film chosen there plays straight
 * away: Resume and From the start from the copy it was started on, a source chosen from that copy (it is kept as the
 * one started on first). An episode chosen (a series' episodes, Home's row of them, a series' Play and From the start)
 * opens on its own cover first (choose: CoverPage, the episode's line and story over its series' poster): Resume and
 * From the start first where it was left part-way, then PLAY FROM with every source, the best first, each one's facts
 * filled in as they come (CopyFacts); with a single source and nothing to resume it plays at once. Back goes back to
 * the page. The next episode starts straight away from its best copy, as do a source changed and an episode from the
 * player's own Episodes.
 *
 * <p>Sources (SourcePicker): every copy it can play from, the best first (Formats: 4K, then 1080p, 720p and the rest;
 * HDR before SDR; Atmos or surround before stereo; the bigger file), each with its mark (TorBox's green, a playlist's
 * blue), its picture's, HDR's and sound's logos, its file's name and size, the one playing ticked; another chosen carries
 * on from the same moment. The family's own TorBox files of it come first (every one of them, found before anything
 * plays, unless Settings put them last), then the playlists' copies. A copy that fails, before or while it plays, gives
 * way to the next from the same moment, with a short note at the top.
 *
 * <p>Subtitles (VodSubs, VodPanels): Off, the stream's own tracks, or OpenSubtitles (by the title's IMDb or TMDB id, the
 * season and episode for an episode, in the family's languages), their timing nudged half a second at a time, their size,
 * colour and background; remembered for the title. Audio: its tracks and the sound's delay. Speed 0.75× to 2×. Picture:
 * the live player's Display mode. Info (VodTabs): its picture, story, kind, length, age, rating and marks, From
 * Beginning and View Details (the title's page, in the app's own TvActivity). Episodes: each season's in a row, how far
 * each was watched, the one playing marked; another plays from where it was left. Near an episode's end, Up next: a
 * card with a countdown (Settings › Other › VOD › Autoplay next episode; without it, OK starts it), OK plays it now,
 * Back cancels; the next starts from its best copy and skips the credits.
 *
 * <p>What really plays, from the tracks the player chose (FormatWatch, TrackFormats: "4K UHD · Dolby Vision · Dolby Atmos
 * 7.1", and what this TV makes of it): Info's marks and its whole story's Playing now, and a tag at the top right (FormatTag) for a
 * few seconds as it starts and when its source or its sound track changes.
 *
 * <p>Skip Intro, Skip Recap and Skip Credits (Skipper): a white pill at the bottom right as playback goes into the part,
 * the remote on it (OK skips: to the part's end; Skip Credits plays the next episode, or ends a film or a series' last
 * episode as watched; Back puts it away); where the parts are from SkipTimes: TorBox's file's own chapters, the public
 * databases (SkipDb), what was learned from the family's jumps and Next presses (SkipLearn), a guess for the credits.
 *
 * The address is made from the login here and never kept or logged. Nothing is made a frame: the overlay's words are
 * kept until what they say changes; subtitles are read and network asked off the main thread, with their timeouts.
 */
@OptIn(markerClass = UnstableApi.class)
public final class VodActivity extends Activity implements VodSubs.Listener, GlassMarks.Picture {
    static final String TITLE = "title", EPISODE = "episode", START = "start", CHOOSE = "choose";
    /** A clip to play that is no title (Home's goals and highlights): its https address, its name and its line. */
    static final String CLIP = "clip", CLIP_NAME = "clip_name", CLIP_LINE = "clip_line";
    /** What TvActivity is asked to open (View Details): a title's key. */
    static final String DETAILS = "vod.details";
    static final long OVERLAY_MS = 4000, NOTE_MS = 4500, COUNTDOWN_MS = 10_000, ROW_GLIDE_MS = 320;
    /** The spot moved jumps once the remote has rested this long; a key taken as let go after this long without word. */
    static final long SEEK_REST_MS = 600, HELD_LOST_MS = 1500;
    /** The overlay's rows (the bar, the round buttons over its end, the tabs under it), and the buttons. */
    static final int ROW_SEEK = 0, ROW_BUTTONS = 1, ROW_TABS = 2;
    static final int B_SOURCES = 0, B_SUBTITLES = 1, B_AUDIO = 2, B_SPEED = 3, B_PICTURE = 4, B_IMAX = 5, B_ENHANCE = 6;
    static final String[] BUTTON_NAMES = {"Sources", "Subtitles", "Audio", "Speed", "Picture", "IMAX", "Enhance"};
    private static final int[] ONE_COPY = {B_SUBTITLES, B_AUDIO, B_IMAX, B_ENHANCE, B_SPEED, B_PICTURE},
            COPIES = {B_SOURCES, B_SUBTITLES, B_AUDIO, B_IMAX, B_ENHANCE, B_SPEED, B_PICTURE};
    /** The sources' list's left edge (design px): the subtitles keep left of it. */
    static final float PICKER_X = 1032f;
    /** Up next: not shown, counting down, waiting for OK, put away with Back. */
    static final int NEXT_NONE = 0, NEXT_COUNTING = 1, NEXT_WAITING = 2, NEXT_CANCELLED = 3;

    private ExoPlayer player;
    /** The Wi-Fi kept at full speed while it plays (PlayLock). */
    private PlayLock lock;
    private SurfaceView surface;
    /** IMAX: the black around its frame, the change over 300 ms, the tag, the look for bars baked into the video. */
    private ImaxStage.Bars bars;
    private ImaxStage.Tween tween;
    private ImaxStage.Tag imaxTag;
    private ImaxScan scan;
    /** Waiting on the catalogue for this title (the app started afresh): removed when the player closes. */
    private Runnable waitingForTitle;
    private float imaxShape;
    private boolean imaxAnimate;
    private int shapeSeen = -1;
    /** Enhance picture on this player. */
    private EnhanceControl enhance;
    private VodOverlay overlay;
    /** While it is on its way (finding it, opening, buffering), in place of words: the ring (LoadingRing). */
    LoadingRing ring;
    private VodSubs subs;
    private VodPanels panels;
    /** The Glass look's frost, the round buttons' menus and the tabs' card. */
    private final VodGlass glass = new VodGlass();
    private VodMenu menu;
    private VodTabs tabs;
    /** More Like This (the title's page's), and the chapters, worked out when first asked for (null: not yet). */
    private List<Catalog.Title> like;
    private List<Chapter> chapters;
    /** The cover an episode chosen opens on (null when it plays straight away: a film from its page, Resume, the next). */
    private CoverPage cover;
    /** Where it was left (START): the cover's Resume and its sources carry on from there, From the start from 0. */
    private long resumeAt;
    /** A choice made on the cover before its sources were found (CHOSE_RESUME, CHOSE_START), made as they come. */
    private int pending;
    static final int CHOSE_NONE = 0, CHOSE_RESUME = 1, CHOSE_START = 2;
    /** The cover's sources' facts being filled in (stopped as one is chosen). */
    private com.gathin.homefieldtv.engine.CopyFacts.Look facts;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Catalog.Title title;
    private Catalog.Episode episode, nextUp;
    private Catalog.Details details;
    private String cast = "";
    /** Every copy it can play from, in the order tried; the one playing. */
    private final List<Catalog.Play> plays = new ArrayList<>();
    private int at;
    /** The look in TorBox for this film or episode (a newer one makes an older answer moot). */
    private int looking;
    /** The copies listed, to play from another one. */
    private SourcePicker picker;
    private boolean asHls, ended, ready, overlayOn;
    /**
     * Play from a title's page: every source shown first (choose). Resume and Continue watching (resume): the copy it was
     * started on first. The next episode: neither, its best copy first.
     */
    private boolean choose, resume;
    /** Previews: where the overlay shows it is, as no stream plays there. */
    static long previewPos, previewDur;
    static boolean previewPlaying = true;
    private long startAt, seekTo = -1, lastSave, lastPos;
    private int seekSteps;
    /** The spot moved on the plain picture (or with rewind and fast forward) goes by itself once the key is let go. */
    private boolean seekGoes;
    /** A seek key down and not yet let go, and when the last word came from it (uptime). */
    private boolean seekHeld;
    private long seekKeyAt;
    /** The scrubber's picture over its knob (ScrubFrames). */
    private ScrubFrames scrub;
    /** Skip Intro, Skip Recap and Skip Credits (Skipper), and what the file's chapters and the databases said of it. */
    private Skipper skipper;
    private SkipDb.Found skipChapters, skipDb;
    /** The length the times were chosen for (chosen again once it is known or changes), and the look under way. */
    private long skipsFor = -1;
    private int skipLook;
    private int row = ROW_SEEK, item;
    private float speed = 1f;
    private String error = "", note = "";
    private long noteUntil;
    private int upNext = NEXT_NONE;
    private long countdownEnd;
    private long videoAspectW, videoAspectH;
    /** Settings → Player → Match frame rate: the film's rate being read. */
    private Afr.Probe probe;
    /** The words the overlay shows, made again only when what they say changes. */
    private String head = "", sub = "", headFit = "", subFit = "", copies = "";
    private float headFor = -1f, subFor = -1f;
    private final List<String> chips = new ArrayList<>();
    private String nextTitle = "", nextSub = "", nextTitleFit = "", nextSubFit = "";
    private float nextTitleFor = -1f, nextSubFor = -1f;
    /** How far each episode of the series was watched (Resume: the one watched last and those before it). */
    private final java.util.Map<String, Float> watched = new java.util.HashMap<>();
    /** What really plays (the tracks chosen: TrackFormats), for the foot's chips, Info and the tag at the top right. */
    private FormatWatch formats;
    private FormatTag tag;

    private final Runnable hideOverlay = () -> {
        if (seekTo >= 0 || !playingNow()) return;
        setOverlay(false);
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) {
                lastPos = player.getCurrentPosition();
                if (SystemClock.elapsedRealtime() - lastSave > 15_000) save();
                // The picture playing copied every ten seconds for the scrubber (not while it is being moved).
                if (seekTo < 0) scrub().capture(surface, lastPos);
            }
            checkUpNext();
            // Skip Intro, Skip Recap and Skip Credits: the times chosen once the length is known, the pill as it plays.
            if (ready) {
                chooseSkips();
                skipper().tick(SystemClock.uptimeMillis());
            }
            // A picker that went by itself: the subtitles back in their place.
            placeSubs();
            h.postDelayed(this, upNext == NEXT_COUNTING ? 250 : 500);
        }
    };
    private final Runnable applySeek = this::applySeek, restSeek = this::restSeek;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        Theme.apply(this);
        // Outfit for the menus, also when Android starts the player again on its own.
        Dark.init(this);
        Pics.init(this);
        OpenSubtitles.version = versionName();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(bars = new ImaxStage.Bars(this), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tween = new ImaxStage.Tween(this::placeSurface);
        scan = new ImaxScan(surface, new ImaxScan.Host() {
            @Override public float videoAspect() {
                return videoAspectH > 0 ? videoAspectW / (float) videoAspectH : 0f;
            }

            @Override public void shape(float contentAspect) {
                imaxShape = contentAspect;
                imaxAnimate = true;
                fitSurface();
            }
        });
        if (Exec.inline && LiveTv.previewStill != null) {
            android.widget.ImageView still = new android.widget.ImageView(this);
            still.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            still.setImageBitmap(LiveTv.previewStill);
            root.addView(still, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        subs = new VodSubs(this, root, this::position, this);
        root.addView(ring = new LoadingRing(this), LoadingRing.over());
        overlay = new VodOverlay(this, this);
        root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(imaxTag = new ImaxStage.Tag(this), ImaxStage.Tag.where());
        menu = new VodMenu(this);
        tabs = new VodTabs(this, overlay::invalidate);
        PickerCard card = new PickerCard(this);
        root.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panels = new VodPanels(this, card);
        if (getIntent().getBooleanExtra(CHOOSE, false)) {
            // An episode chosen: its cover first, over everything, until Resume, From the start or a source is chosen.
            cover = new CoverPage(this, new CoverPage.Host() {
                @Override public void play(int index) {
                    playChosen(index);
                }

                @Override public void action(int index) {
                    if (index == 0) resumeChosen();
                    else fromStartChosen();
                }

                @Override public void back() {
                    finish();
                }
            });
            root.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitSurface());
        setContentView(root);
        // Films' own sound delay (Settings and the player's Audio), not the last channel's.
        PlayerPrefs.useDelay(this, null);
        startAt = getIntent().getLongExtra(START, 0);
        resumeAt = startAt;
        choose = getIntent().getBooleanExtra(CHOOSE, false);
        resume = !choose;
        String clip = getIntent().getStringExtra(CLIP);
        if (clip != null && clip.startsWith("https://")) clip(clip, getIntent().getStringExtra(CLIP_NAME), getIntent().getStringExtra(CLIP_LINE));
        else open(getIntent().getStringExtra(TITLE), getIntent().getStringExtra(EPISODE));
    }

    /**
     * A clip (Home's goals and highlights) played as it is: no title, so nothing of it is kept (Resume, its copies, its
     * skips), its name and line in the overlay. Its address is never shown or logged.
     */
    private void clip(String url, String name, String line) {
        title = null;
        episode = null;
        head = name == null ? "" : name;
        sub = line == null ? "" : line;
        headFor = subFor = -1f;
        resume = false;
        resumeAt = startAt = 0;
        plays.clear();
        plays.add(Catalog.previewPlay(url, ""));
        at = 0;
        error = "";
        prepare(true);
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null || v.isEmpty() ? "1.0" : v;
        } catch (Exception e) {
            return "1.0";
        }
    }

    /** The title found (the catalogue read first if the app was started afresh), its details for an episode, then play. */
    private void open(String key, String episodeId) {
        Catalog cat = Catalog.get(this);
        title = cat.title(key);
        if (title == null) {
            // One of the family's own TorBox titles waits for TorBox to be read (after the app starts afresh).
            boolean torbox = key != null && key.startsWith("torbox|"), own = torbox && TorBox.on(this);
            if (!cat.ready() || own) {
                error = own ? "Looking in your TorBox…" : "Finding it…";
                int tries = cat.ownTries();
                if (own) cat.ownTitles();
                if (waitingForTitle != null) cat.removeListener(waitingForTitle);
                waitingForTitle = new Runnable() {
                    @Override public void run() {
                        if (isDestroyed()) {
                            cat.removeListener(this);
                            return;
                        }
                        if (cat.title(key) == null) {
                            // TorBox read (or tried) without it: said, not waited on for ever.
                            if (own && cat.ownTries() != tries) {
                                cat.removeListener(this);
                                waitingForTitle = null;
                                error = "It isn't in your TorBox any more, or TorBox couldn't be asked.";
                                overlay.invalidate();
                            }
                            return;
                        }
                        cat.removeListener(this);
                        waitingForTitle = null;
                        open(key, episodeId);
                    }
                };
                cat.addListener(waitingForTitle);
                cat.ensure();
            } else {
                error = torbox ? "TorBox is turned off in Settings." : "That isn't in your playlist any more.";
            }
            overlay.invalidate();
            return;
        }
        if (episodeId == null || episodeId.isEmpty()) {
            // A film plays at once (its cover shows at once); its page (its story, cast, and the ids its subtitles are
            // looked for by) as it comes.
            Catalog.Title t = title;
            if (cover != null) cover.show(t, null, cat.cachedDetails(t));
            coverActions();
            readCast();
            start();
            cat.details(t, d -> {
                if (t != title || d == null) return;
                details = d;
                if (cover != null && cover.isOpen()) {
                    cover.show(t, null, d);
                    coverActions();
                }
                readCast();
                sub = VodPanels.facts(title, details);
                subFor = -1f;
                subs.details(d);
                tabs.refresh();
                overlay.invalidate();
            });
            return;
        }
        cat.details(title, d -> {
            details = d;
            episode = d == null ? null : d.episode(episodeId);
            if (episode == null) {
                error = "That episode isn't in your playlist any more.";
                if (cover != null) {
                    cover.show(title, null, d);
                    cover.status(error);
                }
                overlay.invalidate();
                return;
            }
            if (cover != null) cover.show(title, episode, d);
            coverActions();
            readCast();
            start();
        });
    }

    /**
     * The cover's Resume and From the start, for a film or an episode left part-way (started from where it was left):
     * Resume's words ("S2 E5  ·  23 min left", "1h 12m left") and how far it was watched, From the start's (its length).
     */
    private void coverActions() {
        if (cover == null || !cover.isOpen() || resumeAt <= 0 || title == null) return;
        Resume.Point p = Resume.get(this, title.key, episodeId());
        Catalog.Details d = details != null ? details : Catalog.get(this).cachedDetails(title);
        int minutes = episode != null ? episode.minutes : d != null && !title.series ? d.minutes : 0;
        long length = p != null && p.duration > 0 ? p.duration : minutes * 60_000L;
        String code = episode == null ? "" : "S" + episode.season + " E" + episode.number;
        List<CoverPage.Action> rows = new ArrayList<>();
        rows.add(new CoverPage.Action(CoverPage.RESUME_NAME, CoverPage.resumeWords(code, resumeAt, length),
                length > 0 ? resumeAt / (float) length : 0f, false));
        rows.add(new CoverPage.Action(CoverPage.FROM_START_NAME, CoverPage.startWords(code, length), 0f, true));
        cover.actions(rows);
        if (!plays.isEmpty()) cover.resumeFrom(startedOn());
    }

    /**
     * The cast for Info and the cover: the provider's, else TMDB's kept on this TV (with their photos, for the cover),
     * and TMDB's logo for the cover's title; read off the main thread.
     */
    private void readCast() {
        cast = details != null ? details.cast : "";
        if (title == null) return;
        Catalog.Title t = title;
        android.content.Context app = getApplicationContext();
        Exec.io(() -> {
            Tmdb.Extras x = Tmdb.keptExtras(app, t);
            List<String> names = new ArrayList<>();
            List<String[]> faces = new ArrayList<>();
            if (x != null) {
                for (String[] p : x.cast) {
                    if (p.length == 0 || p[0].isEmpty()) continue;
                    if (names.size() < 8) names.add(p[0]);
                    if (faces.size() < 6) faces.add(new String[]{p[0], p.length > 2 ? p[2] : ""});
                }
            }
            String got = String.join(", ", names), logo = x == null ? "" : x.logo;
            Exec.main(() -> {
                if (t != title) return;
                if (cast.isEmpty()) cast = got;
                if (cover != null) {
                    if (!faces.isEmpty()) cover.cast(faces);
                    cover.logo(logo);
                }
            });
        });
    }

    private void start() {
        Catalog cat = Catalog.get(this);
        if (details == null) details = cat.cachedDetails(title);
        error = "";
        ended = false;
        ready = false;
        upNext = NEXT_NONE;
        plays.clear();
        episodeChanged();
        int token = ++looking;
        // TorBox's copies all found before anything plays, as they come first: at once from the library read lately.
        if (TorBox.on(this) && !TorBox.fresh(this)) {
            error = "Looking in your TorBox…";
            if (cover != null) cover.status(error);
            overlay.invalidate();
        }
        copies(this, title, episode, found -> begin(token, found));
    }

    /**
     * Every copy of a film or an episode, in the order they are tried (TorBox's first unless Settings put them last, the
     * playlists' the best first): the playlists' at once without TorBox, else with TorBox's found first (off the main
     * thread, at once from the library read lately). Answered on the main thread. The title's page shares it.
     */
    static void copies(android.content.Context c, Catalog.Title t, Catalog.Episode e, java.util.function.Consumer<List<Catalog.Play>> done) {
        Catalog cat = Catalog.get(c);
        Catalog.Play mine = e == null ? cat.play(t) : cat.play(t, e);
        boolean first = TorBox.first(c);
        if (!TorBox.on(c)) {
            done.accept(TorBox.order(new ArrayList<>(), mine, first));
            return;
        }
        android.content.Context app = c.getApplicationContext();
        Exec.io(() -> {
            List<Catalog.Play> found = TorBox.plays(app, t, e);
            Exec.main(() -> done.accept(TorBox.order(found, mine, first)));
        });
    }

    /** A new film or episode: its words, its next episode, its subtitles as chosen for the title. */
    private void episodeChanged() {
        head = title == null ? "" : title.name;
        if (episode != null) {
            sub = "S" + episode.season + " E" + episode.number + (episode.title.isEmpty() ? "" : "  ·  " + episode.title);
        } else {
            sub = title == null ? "" : VodPanels.facts(title, details);
        }
        headFor = subFor = -1f;
        nextUp = details == null || episode == null ? null : details.after(episode);
        nextTitle = nextUp == null ? "" : "S" + nextUp.season + " E" + nextUp.number + (nextUp.title.isEmpty() ? "" : "  ·  " + nextUp.title);
        nextSub = nextUp == null ? "" : nextUp.minutes > 0 ? Ui.duration(nextUp.minutes) : "";
        nextTitleFor = nextSubFor = -1f;
        readWatched();
        subs.open(title, episode, details);
        like = null;
        chapters = null;
        refreshValues();
        tabs.refresh();
    }

    /** How far each episode was watched: those before the one watched last, whole; that one, as far as it got. */
    private void readWatched() {
        watched.clear();
        if (title == null || details == null || !title.series) return;
        Resume.Point last = Resume.latest(this, title.key);
        if (last == null || last.episode.isEmpty()) return;
        for (Catalog.Episode e : details.episodes()) {
            if (e.id.equals(last.episode)) {
                watched.put(e.id, last.position <= 0 ? -1f : last.progress());
                break;
            }
            watched.put(e.id, 1f);
        }
    }

    /** The copies in the order they are tried, and the first one started (or every one on the cover). */
    private void begin(int token, List<Catalog.Play> found) {
        if (token != looking || isFinishing() || isDestroyed()) return;
        plays.clear();
        plays.addAll(found);
        if (plays.isEmpty()) {
            error = title != null && title.torbox() ? "It isn't in your TorBox any more, or TorBox is turned off."
                    : "Its playlist has gone from this TV.";
            if (cover != null) cover.status(error);
            overlay.invalidate();
            return;
        }
        at = 0;
        error = "";
        if (choose && cover != null) {
            choose = false;
            int wanted = pending;
            pending = CHOSE_NONE;
            if (wanted == CHOSE_RESUME) {
                resumeChosen();
            } else if (wanted == CHOSE_START) {
                fromStartChosen();
            } else if (plays.size() == 1 && resumeAt <= 0) {
                // One source and nothing to carry on from: no choice to make, it plays.
                playChosen(0);
            } else {
                // Every source on the cover before it plays, the best first, its facts filled in as they come.
                cover.sources(plays);
                if (resumeAt > 0) cover.resumeFrom(startedOn());
                facts = com.gathin.homefieldtv.engine.CopyFacts.fill(this, plays, this::factsCame);
            }
            return;
        }
        if (resume) {
            // Resume and Continue watching: the copy it was started on first, the others after it in their order.
            int was = Copies.find(this, title.key, episodeId(), plays);
            if (was > 0) {
                List<Catalog.Play> order = Copies.chosenFirst(plays, was);
                plays.clear();
                plays.addAll(order);
            }
        }
        Copies.started(this, title.key, episodeId(), plays.get(0));
        prepare(true);
    }

    private String episodeId() {
        return episode == null ? "" : episode.id;
    }

    private SourcePicker picker() {
        if (picker == null) {
            picker = new SourcePicker(this);
            ((ViewGroup) surface.getParent()).addView(picker, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return picker;
    }

    /** A source chosen on the cover: it plays from where it was left, the rest kept as its backups in their order. */
    private void playChosen(int i) {
        playFrom(i, resumeAt);
    }

    /** Resume on the cover: on from where it was left, from the copy it was started on (the others its backups). */
    private void resumeChosen() {
        if (plays.isEmpty()) {
            pending = CHOSE_RESUME;
            return;
        }
        playFrom(startedOn(), resumeAt);
    }

    /** From the start on the cover: from 0, from the copy it was started on. */
    private void fromStartChosen() {
        if (plays.isEmpty()) {
            pending = CHOSE_START;
            return;
        }
        playFrom(startedOn(), 0);
    }

    /** Where among the copies the one it was started on is (the best, the first, when none was kept). */
    private int startedOn() {
        int was = title == null ? -1 : Copies.find(this, title.key, episodeId(), plays);
        return Math.max(0, was);
    }

    /** A choice on the cover: that copy first (the rest its backups in their order), from `from` ms in. */
    private void playFrom(int i, long from) {
        if (i < 0 || i >= plays.size() || title == null) return;
        if (facts != null) facts.stop();
        pending = CHOSE_NONE;
        List<Catalog.Play> order = Copies.chosenFirst(plays, i);
        plays.clear();
        plays.addAll(order);
        at = 0;
        startAt = from;
        // Tried again after a failure (OK), it carries on from the copy chosen.
        resume = true;
        Copies.started(this, title.key, episodeId(), plays.get(0));
        cover.close();
        prepare(true);
    }

    /** More is known of the cover's sources (their picture, HDR, sound, size): their rows again, the best first. */
    private void factsCame() {
        if (cover == null || !cover.isOpen()) return;
        com.gathin.homefieldtv.engine.CopyFacts.rank(plays);
        cover.sources(plays);
        if (resumeAt > 0) cover.resumeFrom(startedOn());
    }

    /** Tests and previews: the cover (null when it isn't shown). */
    CoverPage cover() {
        return cover;
    }

    private Catalog.Play current() {
        return plays.get(Math.max(0, Math.min(at, plays.size() - 1)));
    }

    private void prepare(boolean fresh) {
        copyChanged();
        if (fresh) freshFormats();
        if (Exec.inline) {
            if (fresh && !plays.isEmpty()) {
                scrubFrom(current(), current().url);
                findSkips(current(), current().url);
            }
            ready = true;
            setOverlay(true);
            return;
        }
        // A TorBox copy's address made only now (the key in it goes to TorBox alone); one that can't be is passed over.
        Catalog.Play p = current();
        String url = TorBox.ours(p.url) ? TorBox.address(this, p.url) : p.url;
        if (url == null) {
            if (at + 1 < plays.size()) {
                at++;
                prepare(true);
            } else {
                error = "TorBox is turned off or its key has gone. OK to try again.";
                release();
                overlay.invalidate();
            }
            return;
        }
        if (player == null) {
            // As Settings → Player and Sound say (films' and episodes' own buffer).
            player = PlayerSetup.builder(this, false)
                    .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
            player.setHandleAudioBecomingNoisy(true);
            player.setVideoSurfaceView(surface);
            player.addListener(listener);
            if (lock == null) lock = new PlayLock(this, "film");
            player.addListener(lock.follow(player));
            enhance = new EnhanceControl(this, player, Motion::lite);
            formats().attach(player);
            player.addListener(ring.follower());
            subs.attach(player);
            // Its clock again (a player let go after it failed took it with it).
            h.removeCallbacks(tick);
            h.post(tick);
        }
        if (fresh) asHls = Streams.looksHls(url);
        // The scrubber's pictures from this copy: TorBox's read by a second reader, a playlist's never (its one connection).
        if (fresh) {
            scrubFrom(p, url);
            // Where its intro, recap and credits are (its own chapters only from TorBox's file, which allows a second look).
            findSkips(p, url);
        }
        // The TV's refresh rate matched to this film (Settings → Player), read afresh for each one.
        if (probe != null) player.clearVideoFrameMetadataListener(probe);
        probe = PlayerPrefs.matchFrameRate(this) ? new Afr.Probe(this) : null;
        if (probe != null) player.setVideoFrameMetadataListener(probe);
        long from = player.getCurrentPosition() > 0 && !fresh ? player.getCurrentPosition() : startAt;
        player.setMediaSource(Streams.source(url, p.userAgent, p.referrer, asHls), from);
        player.setPlaybackSpeed(speed);
        player.prepare();
        player.setPlayWhenReady(true);
        setOverlay(true);
    }

    /** The copy playing changed: what the overlay says of it (its name's marks until its tracks say what really plays). */
    private void copyChanged() {
        chips.clear();
        if (plays.isEmpty()) return;
        Catalog.Play p = current();
        for (String m : SourcePicker.marks(p)) chips.add(TrackFormats.chipCase(m));
        copies = plays.size() > 1 ? (at + 1) + " of " + plays.size() + " sources" : "";
        subs.quality(Catalog.pictureName(p.picture));
        chapters = null;
        if (item >= buttons().length) item = 0;
        refreshValues();
    }

    private FormatWatch formats() {
        if (formats == null) formats = new FormatWatch(this, this::formatsChanged);
        return formats;
    }

    /** A start or another copy: what plays read afresh from its tracks (its name adding HDR10+ and Atmos), the tag once known. */
    private void freshFormats() {
        if (plays.isEmpty()) return;
        Catalog.Play c = current();
        formats().fresh(c.name + " " + c.hdr + " " + c.sound, c.size);
    }

    /** The tag at the top right, made the first time it shows (over everything but the cover, which has gone by then). */
    private FormatTag tag() {
        if (tag == null) {
            tag = new FormatTag(this);
            ((ViewGroup) surface.getParent()).addView(tag, FormatTag.params());
            // The Glass overlay has nothing at the top: the tag stays at the very top.
            tag.place(FormatTag.TOP);
        }
        return tag;
    }

    /**
     * What really plays, from its tracks: the foot's chips ("4K UHD", "DOLBY VISION", "DOLBY ATMOS 7.1"; the name's marks
     * while they aren't known), Info's details, and the tag at the top right for a few seconds as it starts or its sound
     * track changes.
     */
    private void formatsChanged(TrackFormats.Shown now, boolean showTag) {
        if (now.known()) {
            chips.clear();
            for (String w : now.words()) chips.add(TrackFormats.chipCase(w));
        } else if (!plays.isEmpty()) {
            chips.clear();
            for (String m : SourcePicker.marks(current())) chips.add(TrackFormats.chipCase(m));
        }
        if (showTag) tag().show(now.words());
        else if (tag != null && !now.known()) tag.hide(false);
        else if (tag != null) tag.update(now.words());
        if (panels.kind() == VodPanels.INFO) panels.refresh();
        if (tabs.shown() == VodTabs.INFO) tabs.refresh();
        overlay.invalidate();
    }

    /** What really plays (TrackFormats.Shown.NONE until its tracks are known). */
    TrackFormats.Shown playing() {
        return formats == null ? TrackFormats.Shown.NONE : formats.shown();
    }

    /** A picker or the episodes over the picture's right: the tag goes (back at the very top for next time). */
    private void panelOver() {
        if (tag == null) return;
        tag.hide(true);
        tag.place(FormatTag.TOP);
    }

    /** The tag at the top right is up (the overlay's second line keeps clear of it). */
    boolean tagShowing() {
        return tag != null && tag.showing();
    }

    /** Tests and previews: the tracks as if the player had chosen them, the picture at its decoded size. */
    void previewTracks(androidx.media3.common.Format video, androidx.media3.common.Format audio, int w, int h) {
        formats().tracks(video, audio);
        if (w > 0 && h > 0) formats().size(w, h);
    }

    /** Tests: the TV as the mapper is to take it. */
    TrackFormats.Tv previewTv() {
        return formats().tv();
    }

    /** Tests and previews: the tag (null before it first showed). */
    FormatTag formatTag() {
        return tag;
    }

    @Override protected void onResume() {
        super.onResume();
        Cast.hold(this);
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        Cast.release();
        h.removeCallbacks(tick);
        save();
        if (player != null) player.pause();
    }

    @Override protected void onStop() {
        super.onStop();
        save();
        release();
        finish();
    }

    @Override protected void onDestroy() {
        if (facts != null) facts.stop();
        // A wait for the catalogue is not left on the singleton (it would hold this closed player and open the
        // title in it later), and the picture scanner's own thread is ended, not left behind for every film.
        if (waitingForTitle != null) Catalog.get(this).removeListener(waitingForTitle);
        waitingForTitle = null;
        release();
        if (scan != null) scan.release();
        subs.release();
        super.onDestroy();
    }

    private void release() {
        h.removeCallbacksAndMessages(null);
        probe = null;
        Afr.reset(this);
        subs.detach();
        if (scrub != null) scrub.release();
        if (scan != null) scan.stop();
        if (tween != null) tween.cancel();
        if (lock != null) lock.release();
        if (player != null) {
            if (enhance != null) enhance.detach();
            enhance = null;
            player.removeListener(listener);
            player.release();
            player = null;
        }
    }

    /** Where it was left, for Continue watching and Resume. */
    private void save() {
        if (player == null || title == null || !ready) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        if (dur == C.TIME_UNSET || dur <= 0) return;
        lastSave = SystemClock.elapsedRealtime();
        Resume.save(this, point(pos, dur));
    }

    private Resume.Point point(long pos, long dur) {
        return point(episode, pos, dur);
    }

    private Resume.Point point(Catalog.Episode e, long pos, long dur) {
        String picture = e != null && !e.still.isEmpty() ? e.still
                : details != null && !details.backdrop.isEmpty() ? details.backdrop : title.backdrop;
        String line = e == null ? "" : "S" + e.season + " E" + e.number + (e.title.isEmpty() ? "" : "  ·  " + e.title);
        return new Resume.Point(title.key, e == null ? "" : e.id, title.name, line, picture, pos, dur, System.currentTimeMillis());
    }

    long position() {
        return Exec.inline ? previewPos : player == null ? 0 : player.getCurrentPosition();
    }

    long duration() {
        long d = Exec.inline ? previewDur : player == null ? C.TIME_UNSET : player.getDuration();
        return d == C.TIME_UNSET ? 0 : Math.max(0, d);
    }

    long buffered() {
        return Exec.inline ? previewPos + 4 * 60_000L : player == null ? 0 : player.getBufferedPosition();
    }

    boolean playingNow() {
        return Exec.inline ? previewPlaying : player != null && player.isPlaying();
    }

    private String titleKey() {
        return title == null ? null : title.key;
    }

    private void fitSurface() {
        View root = (View) surface.getParent();
        int w = root.getWidth(), hh = root.getHeight();
        if (w == 0 || hh == 0) return;
        // The shape the player's Picture chose for this film or series (Fit, Fill, Zoom, IMAX and the rest), else the one
        // every film starts with.
        int mode = PlayerPrefs.vodAspectFor(this, titleKey());
        int[] p = Picture.place(mode, (int) videoAspectW, (int) videoAspectH, imaxShape, 0, 0, w, hh);
        int[] f = {0, 0, w, hh};
        if (PlayerPrefs.isImax(mode)) {
            int[] fr = com.gathin.homefieldtv.prefs.Imax.frame(mode == PlayerPrefs.IMAX_FULL, w, hh);
            f = new int[]{(w - fr[0]) / 2, (hh - fr[1]) / 2, fr[0], fr[1]};
        }
        boolean animate = imaxAnimate && (PlayerPrefs.isImax(mode) || PlayerPrefs.isImax(shapeSeen));
        imaxAnimate = false;
        shapeSeen = mode;
        tween.go(new int[]{p[0], p[1], p[2], p[3], f[0], f[1], f[2], f[3]}, animate);
        if (PlayerPrefs.isImax(mode)) scan.start();
        else scan.stop();
    }

    /** The picture and its frame put where the tween has them (eight numbers: the video's x, y, w, h, then the frame's). */
    private void placeSurface(int[] r) {
        View root = (View) surface.getParent();
        int w = root.getWidth(), hh = root.getHeight();
        int sw = r[2], sh = r[3];
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width != sw || lp.height != sh) {
            lp.width = sw;
            lp.height = sh;
            lp.gravity = android.view.Gravity.CENTER;
            surface.setLayoutParams(lp);
        }
        bars.frame(r[4], r[5], r[6], r[7]);
        // A copy's own pictures of words go on the picture's frame, never off the screen.
        boolean imax = PlayerPrefs.isImax(PlayerPrefs.vodAspectFor(this, titleKey()));
        int fw = imax ? r[6] : sw, fh = imax ? r[7] : sh;
        int l = Math.max(0, (w - fw) / 2), t = Math.max(0, (hh - fh) / 2);
        subs.frame(l, t, Math.min(w, fw), Math.min(hh, fh));
    }

    // ---- what the overlay and the pickers read -------------------------------------------------------------------------

    String error() {
        return error;
    }

    String note() {
        if (note.isEmpty()) return note;
        if (!Exec.inline && SystemClock.elapsedRealtime() > noteUntil) note = "";
        return note;
    }

    /** A short word at the top for a few seconds. */
    private void say(String words) {
        note = words == null ? "" : words;
        noteUntil = SystemClock.elapsedRealtime() + NOTE_MS;
        overlay.invalidate();
    }

    boolean overlayOn() {
        return overlayOn;
    }

    long seekTarget() {
        return seekTo;
    }

    boolean ready() {
        return ready;
    }

    float speed() {
        return speed;
    }

    int focusRow() {
        return row;
    }

    int focusItem() {
        return item;
    }

    /** The round buttons over the bar's end: Sources only when there are several copies. */
    int[] buttons() {
        return plays.size() > 1 ? COPIES : ONE_COPY;
    }

    /** Where a button is among them (-1 when it isn't). */
    int buttonAt(int b) {
        int[] items = buttons();
        for (int k = 0; k < items.length; k++) if (items[k] == b) return k;
        return -1;
    }

    /** IMAX and Enhance: whether the button is on (its dot). */
    boolean buttonOn(int b) {
        if (b == B_IMAX) return PlayerPrefs.isImax(PlayerPrefs.vodAspectFor(this, titleKey()));
        if (b == B_ENHANCE) return PlayerPrefs.enhance(this) > com.gathin.homefieldtv.prefs.Enhance.OFF;
        return false;
    }

    /** OK on IMAX: Normal (the shape every film starts with, else Fit) and IMAX in turn; its menu has IMAX Full (GlassMarks). */
    void toggleImax() {
        GlassMarks.toggleImax(this);
    }

    @Override public int aspectNow() {
        return PlayerPrefs.vodAspectFor(this, titleKey());
    }

    @Override public int aspectDefault() {
        return PlayerPrefs.vodAspect(this);
    }

    @Override public int enhanceNow() {
        return PlayerPrefs.enhance(this);
    }

    /** A shape chosen from IMAX's button or menu, with a word at the top. */
    @Override public void chooseImax(int mode) {
        setAspect(mode);
        say(GlassMarks.imaxWords(mode));
    }

    /** OK on Enhance: Off, Auto, Strong in turn. */
    void cycleEnhance() {
        chooseEnhance(GlassMarks.enhanceNext(PlayerPrefs.enhance(this)));
    }

    /** Enhance chosen from its button or menu, with a word at the top: its mode, or why it can't be on for this picture. */
    @Override public void chooseEnhance(int mode) {
        setEnhance(mode);
        say(enhanceWords(mode));
    }

    /** "Enhance: Auto", or why it isn't applied ("Enhance not available for HDR"). */
    String enhanceWords(int mode) {
        String why;
        if (enhance != null) {
            why = enhance.on() ? "" : EnhanceControl.why();
        } else {
            // No player (previews): decided from what is known to play, as EnhanceControl decides it.
            TrackFormats.Shown s = playing();
            boolean hdr = s != null && s.known() && !s.hdr.isEmpty() && !s.hdr.startsWith("SDR");
            why = GlassMarks.whyFor(mode, hdr);
        }
        return GlassMarks.enhanceWords(mode, why);
    }

    static int buttonIcon(int b) {
        switch (b) {
            case B_SOURCES: return Dark.STACK;
            case B_SUBTITLES: return Dark.CAPTIONS;
            case B_AUDIO: return Dark.SPEAKER;
            case B_SPEED: return Dark.TIMER;
            default: return Dark.SHAPE;
        }
    }

    Catalog.Play source() {
        return plays.isEmpty() ? null : current();
    }

    List<String> chips() {
        return chips;
    }

    String copiesWords() {
        return copies;
    }

    String headWords(TextPaint p, float w) {
        if (w != headFor) {
            headFit = Ui.fit(head, p, w);
            headFor = w;
        }
        return headFit;
    }

    String subWords(TextPaint p, float w) {
        if (w != subFor) {
            subFit = Ui.fit(sub, p, w);
            subFor = w;
        }
        return subFit;
    }

    /** Something the menus show changed: the one open made again. */
    private void refreshValues() {
        if (menu != null) menu.refresh();
        overlay.invalidate();
    }

    VodMenu menu() {
        return menu;
    }

    VodTabs tabs() {
        return tabs;
    }

    VodGlass glass() {
        return glass;
    }

    SurfaceView surface() {
        return surface;
    }

    /** A sound track chosen from Audio's menu (its place among the player's). */
    void chooseAudio(int index) {
        VodPanels.chooseAudio(player, index);
    }

    /**
     * More Like This: the titles the title's page has under it (TitleScreen.likeThis: its category's, the first 30),
     * worked out once for the title.
     */
    List<Catalog.Title> likeThis() {
        if (like == null) like = title == null ? new ArrayList<>() : TitleScreen.likeThis(this, title);
        return like;
    }

    /** A chapter: where it starts and its name. */
    static final class Chapter {
        final long startMs;
        final String name;

        Chapter(long startMs, String name) {
            this.startMs = startMs;
            this.name = name;
        }
    }

    /**
     * The chapters for the Chapters tab: the file's own (TorBox's, two or more), else marks made from what is really known
     * of its recap, intro and credits (the chapters', the databases' or learned: never a guess); none, no tab.
     */
    List<Chapter> chapters() {
        if (chapters != null) return chapters;
        List<Chapter> out = new ArrayList<>();
        Catalog.Play p = plays.isEmpty() ? null : current();
        List<com.gathin.homefieldtv.engine.Chapters.Chapter> own = p == null ? null : SkipTimes.keptChapters(this, p);
        if (own != null && own.size() >= 2) {
            for (int i = 0; i < own.size(); i++) {
                com.gathin.homefieldtv.engine.Chapters.Chapter ch = own.get(i);
                out.add(new Chapter(ch.startMs, ch.name.isEmpty() ? "Chapter " + (i + 1) : ch.name));
            }
        } else if (skipper != null) {
            out.addAll(marks(skipper.times(), episode != null));
        }
        chapters = out;
        return out;
    }

    /**
     * Pure: chapter-like marks from the times known (a guess's left out): the start, then the recap, the intro, the
     * story after them and the credits, in order; none when nothing is really known.
     */
    static List<Chapter> marks(SkipTimes.Times t, boolean episode) {
        List<Chapter> out = new ArrayList<>();
        if (t == null) return out;
        com.gathin.homefieldtv.engine.SkipDb.Range recap = real(t.recap), intro = real(t.intro), credits = real(t.credits);
        if (recap == null && intro == null && credits == null) return out;
        long first = Math.min(recap == null ? Long.MAX_VALUE : recap.start, intro == null ? Long.MAX_VALUE : intro.start);
        if (first > 1000 || first == Long.MAX_VALUE) out.add(new Chapter(0, "Beginning"));
        if (recap != null) out.add(new Chapter(recap.start, "Recap"));
        if (intro != null) out.add(new Chapter(intro.start, "Intro"));
        long story = Math.max(recap == null || recap.end < 0 ? -1 : recap.end, intro == null || intro.end < 0 ? -1 : intro.end);
        if (story > 0) out.add(new Chapter(story, episode ? "The episode" : "The film"));
        if (credits != null) out.add(new Chapter(credits.start, "Credits"));
        out.sort((x, y) -> Long.compare(x.startMs, y.startMs));
        return out;
    }

    private static com.gathin.homefieldtv.engine.SkipDb.Range real(com.gathin.homefieldtv.engine.SkipDb.Range r) {
        return r == null || SkipTimes.GUESS.equals(r.from) ? null : r;
    }

    /** From Beginning (Info): back to its start, the card and the overlay gone, playing. */
    void fromBeginning() {
        long from = position();
        if (player != null) {
            player.seekTo(0);
            player.play();
        }
        if (Exec.inline) {
            previewPos = 0;
            previewPlaying = true;
        }
        moved(from, 0);
        setOverlay(false);
    }

    /** A chapter chosen: there, the card and the overlay gone. */
    void seekChapter(long ms) {
        long from = position();
        if (player != null) player.seekTo(ms);
        if (Exec.inline) previewPos = ms;
        moved(from, ms);
        setOverlay(false);
    }

    /**
     * View Details (Info, or a title in More Like This): that title's own page in the app (TvActivity: the page already
     * open for it if it is the one under the player), the place here kept for Resume.
     */
    void viewDetails(Catalog.Title t) {
        if (t == null) return;
        save();
        startActivity(new android.content.Intent(this, TvActivity.class).putExtra(DETAILS, t.key)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    VodSubs subs() {
        return subs;
    }

    VodPanels panels() {
        return panels;
    }


    Player player() {
        return player;
    }

    Catalog.Title title() {
        return title;
    }

    Catalog.Episode episode() {
        return episode;
    }

    Catalog.Details details() {
        return details;
    }

    boolean isEpisode() {
        return episode != null;
    }

    String titleName() {
        return title == null ? "Info" : title.name;
    }

    String castWords() {
        return cast;
    }

    void setSpeed(float s) {
        speed = s;
        if (player != null) player.setPlaybackSpeed(s);
        refreshValues();
    }

    /** The picture's shape for this film or series (kept for it; Settings sets the one every film starts with). */
    void setAspect(int mode) {
        PlayerPrefs.setVodAspectFor(this, titleKey(), mode);
        imaxAnimate = true;
        fitSurface();
        refreshValues();
        if (PlayerPrefs.isImax(mode)) imaxTag.flash(mode == PlayerPrefs.IMAX_FULL ? "IMAX FULL" : "IMAX");
    }

    /** Enhance picture: Off, Auto or Strong (Settings keeps it for every channel and film). */
    void setEnhance(int mode) {
        PlayerPrefs.setEnhance(this, mode);
        if (enhance != null) enhance.changed();
        refreshValues();
    }

    boolean enhanceOn() {
        return enhance != null && enhance.on();
    }

    long startAtForTests() {
        return startAt;
    }

    int upNextState() {
        return upNext;
    }

    // ---- the overlay ------------------------------------------------------------------------------------------------

    private void setOverlay(boolean on) {
        overlayOn = on;
        if (!on) {
            // Gone: its menu and card with it, the remote back on the bar for next time.
            menu.hide();
            tabs.lower();
            row = ROW_SEEK;
            item = 0;
        }
        if (!on && seekTo >= 0 && !seekGoes) seekTo = -1;
        if (on) {
            // Up next stays on its own card, out of the overlay's way.
            if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) {
                if (!ended) upNext = NEXT_CANCELLED;
            }
        }
        poke();
        placeSubs();
        overlay.invalidate();
    }

    /** The overlay with the remote on a row and an item in it. */
    private void showOverlay(int r, int i) {
        row = r;
        item = i;
        setOverlay(true);
    }

    /** The overlay with the remote on the bar. */
    private void showOverlayOnBar() {
        showOverlay(ROW_SEEK, 0);
    }

    /** The overlay with the remote on a round button, its menu shown (entered: the remote in it). */
    private void showMenu(int button, boolean enter) {
        int k = buttonAt(button);
        if (k < 0) return;
        if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) upNext = NEXT_CANCELLED;
        cancelSeek();
        tabs.lower();
        row = ROW_BUTTONS;
        item = k;
        glass.snap(surface, overlay::invalidate);
        menu.show(button);
        if (enter) menu.enter();
        setOverlay(true);
    }

    /** The overlay with a tab's card raised (inside: the remote in the card). */
    private void showTab(int kind, boolean inside) {
        if (title == null) return;
        if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) upNext = NEXT_CANCELLED;
        cancelSeek();
        menu.hide();
        row = ROW_TABS;
        if (!tabs.raise(kind, inside)) tabs.raise(VodTabs.INFO, inside);
        setOverlay(true);
    }

    /**
     * Something touched: the overlay goes after a while (not while paused, the spot is being moved, a card is raised or
     * the remote is in a menu).
     */
    void poke() {
        h.removeCallbacks(hideOverlay);
        if (overlayOn && playingNow() && !Exec.inline && !tabs.raised() && !menu.inside()) h.postDelayed(hideOverlay, OVERLAY_MS);
    }

    /** The subtitles' foot kept above whatever is over the picture's foot, and left of a menu or picker at the right. */
    private void placeSubs() {
        float above = seekTo >= 0 ? VodOverlay.PREVIEW_TOP - 10f : overlayOn ? (tabs.raised() ? VodTabs.top() : VodOverlay.TOP)
                : skipper != null && skipper.showing() != Skipper.NONE && !upNextShowing() ? VodOverlay.SKIP_CY - VodOverlay.SKIP_H / 2f - 10f
                : upNextShowing() ? VodOverlay.NEXT_FOOT - VodOverlay.NEXT_H - 10f : 0f;
        subs.keepAbove(above);
        boolean wide = picker != null && picker.isOpen();
        float menuLeft = overlayOn && row == ROW_BUTTONS && menu.showing()
                ? Math.min(VodOverlay.SEEK_X1, VodOverlay.iconX(item, buttons().length) + VodMenu.W / 2f) - VodMenu.W - 20f : 0f;
        subs.keepLeftOf(panels.open() ? PickerCard.X : wide ? PICKER_X : menuLeft);
    }

    /** A picker shut: the overlay again (back), else the plain picture. */
    void panelClosed(boolean back) {
        if (back) setOverlay(true);
        else {
            setOverlay(false);
            refreshValues();
        }
    }

    @Override public void subsChanged() {
        if (panels != null) panels.subsChanged();
        if (menu != null && menu.kind() == B_SUBTITLES) menu.refresh();
        overlay.invalidate();
    }

    // ---- the remote ---------------------------------------------------------------------------------------------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        // The cover, the copies' list, the episodes, then the pickers take the keys while open (the volume keys go on to
        // the TV).
        if (cover != null && cover.isOpen()) return cover.key(e) || super.dispatchKeyEvent(e);
        if (picker != null && picker.isOpen()) {
            boolean took = picker.key(e);
            if (!picker.isOpen() && e.getAction() == KeyEvent.ACTION_DOWN && isBack(code)) setOverlay(true);
            return took || super.dispatchKeyEvent(e);
        }
        if (panels.open()) return panels.key(e) || super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (isSeekKey(code)) {
                // The spot moved (the plain picture's scrubber, the seek line, rewind and fast forward) goes once the
                // key is let go and the remote rests.
                seekKeyUp();
                return true;
            }
            return isBack(code) || isOk(code) || super.dispatchKeyEvent(e);
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        int repeat = e.getRepeatCount();
        poke();
        // Skip Intro, Skip Recap or Skip Credits has the remote: OK skips, Back puts it away (Skip Credits beside Up next's
        // countdown: Back puts both away, the credits watched); the rest of the keys as they are without it.
        if (skipper != null && skipper.showing() != Skipper.NONE && !overlayOn) {
            if (isOk(code) && code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && code != KeyEvent.KEYCODE_SPACE) {
                if (repeat == 0) skipper.ok();
                return true;
            }
            if (isBack(code)) {
                if (repeat > 0) return true;
                boolean credits = skipper.showing() == SkipTimes.CREDITS;
                skipper.back();
                if (credits && upNextShowing() && !ended) {
                    upNext = NEXT_CANCELLED;
                    placeSubs();
                }
                overlay.invalidate();
                return true;
            }
        }
        // Up next's card: OK plays it now, Back puts it away; the rest of the keys as they are without it.
        if (upNextShowing() && !overlayOn) {
            if (isOk(code) && code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (repeat == 0) {
                    endPressed();
                    playNext();
                }
                return true;
            }
            if (isBack(code)) {
                if (repeat > 0) return true;
                if (ended) {
                    stop();
                } else {
                    upNext = NEXT_CANCELLED;
                    placeSubs();
                    overlay.invalidate();
                }
                return true;
            }
        }
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (repeat > 0) return true;
                if (overlayOn) {
                    if (seekTo >= 0) {
                        // The spot moved and not jumped to: left where the picture is.
                        cancelSeek();
                        return true;
                    }
                    // A step back: out of the card (then off the tabs), out of a menu (then off the buttons), then away.
                    if (row == ROW_TABS) {
                        if (!tabs.back()) row = ROW_SEEK;
                    } else if (row == ROW_BUTTONS && menu.inside()) {
                        menu.leave();
                    } else if (row == ROW_BUTTONS) {
                        menu.hide();
                        row = ROW_SEEK;
                    } else {
                        setOverlay(false);
                        return true;
                    }
                    poke();
                    placeSubs();
                    overlay.invalidate();
                    return true;
                }
                if (seekTo >= 0) {
                    cancelSeek();
                    return true;
                }
                stop();
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                stop();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (repeat > 0) return true;
                if (player == null && !Exec.inline) {
                    if (!error.isEmpty() && !plays.isEmpty()) start();
                    return true;
                }
                togglePlay();
                if (!overlayOn) showOverlayOnBar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (player != null) player.play();
                if (Exec.inline) previewPlaying = true;
                if (!overlayOn) showOverlayOnBar();
                poke();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (player != null) player.pause();
                if (Exec.inline) previewPlaying = false;
                save();
                if (!overlayOn) showOverlayOnBar();
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekGoes = true;
                if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) upNext = NEXT_CANCELLED;
                seek(code == KeyEvent.KEYCODE_MEDIA_REWIND ? -1 : 1, repeat);
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (repeat == 0 && nextUp != null) {
                    endPressed();
                    playNext();
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if (repeat == 0) previous();
                return true;
            case KeyEvent.KEYCODE_CAPTIONS:
                if (repeat == 0) showMenu(B_SUBTITLES, true);
                return true;
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK:
                if (repeat == 0) showMenu(B_AUDIO, true);
                return true;
            case KeyEvent.KEYCODE_INFO:
                if (repeat == 0) showTab(VodTabs.INFO, true);
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS:
                if (repeat == 0) showMenu(B_SUBTITLES, false);
                return true;
            default:
                break;
        }
        if (overlayOn) return overlayKey(code, repeat) || super.dispatchKeyEvent(e);
        return plainKey(code, repeat) || super.dispatchKeyEvent(e);
    }

    /** The plain picture: OK the overlay, Left and Right seek at once, Up the sources, Down the overlay's buttons. */
    private boolean plainKey(int code, int repeat) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (repeat > 0) return true;
                if (player == null && !Exec.inline) {
                    if (!error.isEmpty() && !plays.isEmpty()) start();
                    return true;
                }
                if (seekTo >= 0) {
                    applySeek();
                    return true;
                }
                showOverlayOnBar();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) upNext = NEXT_CANCELLED;
                seekGoes = true;
                seek(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, repeat);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (repeat > 0) return true;
                if (plays.size() > 1) openPicker();
                else showOverlayOnBar();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (repeat == 0) showOverlayOnBar();
                return true;
            default:
                return false;
        }
    }

    /** The overlay's rows: the round buttons (and their menus), the bar, the tabs (and their card). */
    private boolean overlayKey(int code, int repeat) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean nav = ok || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT
                || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!nav) return false;
        if (ok && repeat > 0) return true;
        int dir = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        if (row == ROW_SEEK) {
            if (dir != 0) {
                // The family's: no OK needed, it goes there by itself once the remote rests (OK still jumps at once).
                seekGoes = true;
                seek(dir, repeat);
                return true;
            }
            if (ok) {
                if (seekTo >= 0) applySeek();
                else togglePlay();
            } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (repeat > 0) return true;
                cancelSeek();
                int k = buttonAt(B_SUBTITLES);
                showMenu(buttons()[Math.max(0, k)], false);
            } else {
                if (repeat > 0) return true;
                cancelSeek();
                showTab(VodTabs.INFO, false);
            }
        } else if (row == ROW_BUTTONS) {
            int[] items = buttons();
            if (menu.inside()) {
                if (ok) menu.pick();
                else if (dir == 0) menu.move(code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
            } else if (dir != 0) {
                item = Math.max(0, Math.min(items.length - 1, item + dir));
                glass.snap(surface, overlay::invalidate);
                menu.show(items[item]);
            } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                menu.hide();
                row = ROW_SEEK;
            } else if (items[item] == B_SOURCES) {
                if (ok) openPicker();
            } else if (ok && items[item] == B_IMAX) {
                toggleImax();
                menu.refresh();
            } else if (ok && items[item] == B_ENHANCE) {
                cycleEnhance();
                menu.refresh();
            } else {
                menu.enter();
            }
        } else if (!tabs.key(code)) {
            row = ROW_SEEK;
        }
        poke();
        placeSubs();
        overlay.invalidate();
        return true;
    }

    /** A menu's row for the full page (Subtitles' More…, Audio's Sound delay…): the picker in the menu's place. */
    void openPanelFromMenu(int kind) {
        openPanel(kind);
    }

    private void togglePlay() {
        if (player == null && !Exec.inline) {
            // It didn't play: OK tries again.
            if (!error.isEmpty() && !plays.isEmpty()) start();
            return;
        }
        if (Exec.inline) {
            previewPlaying = !previewPlaying;
        } else if (player != null) {
            if (player.isPlaying()) {
                player.pause();
                save();
            } else {
                player.play();
            }
        }
        poke();
        overlay.invalidate();
    }

    /** Stops, the place kept. */
    private void stop() {
        save();
        finish();
    }

    /** A picker over the picture (the overlay going while it is up). */
    private void openPanel(int kind) {
        if (kind == VodPanels.INFO && title == null) return;
        if (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) upNext = NEXT_CANCELLED;
        cancelSeek();
        overlayOn = false;
        menu.hide();
        tabs.lower();
        row = ROW_SEEK;
        panelOver();
        panels.show(kind);
        placeSubs();
        overlay.invalidate();
    }

    /** The copies it can play from, the one playing ticked; another one chosen carries on from the same moment. */
    private void openPicker() {
        if (plays.isEmpty()) return;
        cancelSeek();
        overlayOn = false;
        menu.hide();
        tabs.lower();
        row = ROW_SEEK;
        panelOver();
        picker().open(plays, at, this::switchTo);
        placeSubs();
        overlay.invalidate();
    }

    /** Another copy chosen: it plays from the moment the one before had reached. */
    private void switchTo(int i) {
        if (i < 0 || i >= plays.size() || i == at && player != null && error.isEmpty()) return;
        long pos = Exec.inline ? previewPos : player != null && player.getCurrentPosition() > 0 ? player.getCurrentPosition() : startAt;
        at = i;
        startAt = pos;
        error = "";
        ended = false;
        ready = false;
        Copies.started(this, title.key, episodeId(), plays.get(at));
        prepare(true);
    }

    /** Previews and tests: these copies as if found, on the cover as an episode chosen shows them. */
    void previewChoose(List<Catalog.Play> copies) {
        plays.clear();
        plays.addAll(copies);
        at = 0;
        error = "";
        choose = false;
        if (cover != null) {
            // Shown again where its one source had played at once.
            if (!cover.isOpen() && title != null) {
                cover.show(title, episode, details);
                coverActions();
            }
            cover.sources(plays);
            if (resumeAt > 0) cover.resumeFrom(startedOn());
        }
    }

    /** Previews: these copies as if found, the one at now playing; the list of them opened when asked. */
    void previewSources(List<Catalog.Play> copies, int now, boolean list) {
        plays.clear();
        plays.addAll(copies);
        at = now;
        error = "";
        ready = true;
        copyChanged();
        freshFormats();
        scrubFrom(current(), current().url);
        if (list) openPicker();
        else showOverlayOnBar();
    }

    /** Previews: the overlay with the remote on a row and item. */
    void previewOverlay(int r, int i) {
        showOverlay(r, i);
    }

    /** Previews: a picker open. */
    void previewPanel(int kind) {
        openPanel(kind);
    }

    /** Previews and tests: a round button's menu (entered: the remote in it). */
    void previewMenu(int button, boolean enter) {
        showMenu(button, enter);
    }

    /** Previews and tests: a tab's card raised (inside: the remote in it). */
    void previewTab(int kind, boolean inside) {
        showTab(kind, inside);
    }

    /** Previews and tests: Up next's card counting down. */
    void previewUpNext() {
        setOverlay(false);
        startUpNext();
    }

    private static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_SPACE;
    }

    private static boolean isBack(int code) {
        return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE;
    }

    private static boolean isSeekKey(int code) {
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_REWIND
                || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD;
    }

    // ---- moving through it ------------------------------------------------------------------------------------------

    /**
     * Pure: a seek's step: Settings › VOD › Skip steps for the first presses, then further the longer the key is held
     * (at least 30 s, a minute, five minutes).
     */
    static long step(long first, int steps) {
        return steps < 6 ? first : steps < 16 ? Math.max(first, 30_000) : steps < 30 ? Math.max(first, 60_000) : 300_000;
    }

    /**
     * Back or on: a step a press, more the longer it is held; the picture plays on where it was meanwhile, and jumps once
     * the remote rests (SEEK_REST_MS after the last press, never while the key is held), or at once on OK.
     */
    private void seek(int dir, int repeat) {
        if (player == null && !Exec.inline) return;
        long dur = duration();
        long from = seekTo >= 0 ? seekTo : position();
        if (repeat == 0 && seekTo < 0) seekSteps = 0;
        seekSteps++;
        long to = from + dir * step(OtherPrefs.skipMs(this), seekSteps);
        if (to < 0) to = 0;
        if (dur > 0 && to > dur - 2000) to = dur - 2000;
        seekTo = Math.max(0, to);
        seekHeld = true;
        seekKeyAt = SystemClock.uptimeMillis();
        h.removeCallbacks(restSeek);
        if (seekGoes) h.postDelayed(restSeek, SEEK_REST_MS);
        placeSubs();
        poke();
        overlay.invalidate();
    }

    /** The seek key let go: the jump SEEK_REST_MS after it, unless another press comes first. */
    private void seekKeyUp() {
        seekHeld = false;
        seekKeyAt = SystemClock.uptimeMillis();
        h.removeCallbacks(restSeek);
        if (seekGoes && seekTo >= 0) h.postDelayed(restSeek, SEEK_REST_MS);
    }

    /** The remote may have come to rest: the jump, or a while longer while the key is still held. */
    private void restSeek() {
        long quiet = SystemClock.uptimeMillis() - seekKeyAt;
        if (seekTo < 0) return;
        if (!rests(seekHeld, quiet)) {
            h.postDelayed(restSeek, Math.max(50L, (seekHeld ? HELD_LOST_MS : SEEK_REST_MS) - quiet));
            return;
        }
        applySeek();
    }

    /**
     * Pure: the spot moved jumps now: the remote quiet for SEEK_REST_MS with the key let go (a key still held only when
     * nothing has come from it for HELD_LOST_MS: its letting go was missed).
     */
    static boolean rests(boolean held, long quietMs) {
        return quietMs >= SEEK_REST_MS && (!held || quietMs >= HELD_LOST_MS);
    }

    /** The spot jumped to (the picture there at once where it is already loaded). */
    private void applySeek() {
        h.removeCallbacks(applySeek);
        h.removeCallbacks(restSeek);
        long from = position(), to = seekTo;
        if (seekTo >= 0) {
            if (player != null) player.seekTo(seekTo);
            if (Exec.inline) previewPos = seekTo;
        }
        seekTo = -1;
        seekSteps = 0;
        seekGoes = false;
        seekHeld = false;
        scrub().rest();
        if (to >= 0) moved(from, to);
        placeSubs();
        poke();
        overlay.invalidate();
    }

    /**
     * The family moved from one spot to another (a seek or a jump): the skip buttons may come again where it lands; a
     * jump forward early in an episode kept, for its season's intro (SkipLearn).
     */
    private void moved(long from, long to) {
        if (episode != null && title != null) SkipLearn.jumped(this, title.key, episode.season, episode.id, from, to);
        if (skipper != null) skipper.seeked();
    }

    /** The spot moved let go of (Back): the picture stays where it is. */
    private void cancelSeek() {
        h.removeCallbacks(applySeek);
        h.removeCallbacks(restSeek);
        seekTo = -1;
        seekSteps = 0;
        seekGoes = false;
        seekHeld = false;
        scrub().rest();
        placeSubs();
        overlay.invalidate();
    }

    // ---- the scrubber's picture ---------------------------------------------------------------------------------------

    private ScrubFrames scrub() {
        if (scrub == null) scrub = new ScrubFrames(this, overlay::invalidate);
        return scrub;
    }

    /**
     * The picture over the knob at the spot being moved to (ScrubFrames: TorBox's file read by a second reader; a
     * playlist's copies of the picture that played), or null (the overlay draws the backdrop dimmed with the time over it).
     */
    android.graphics.Bitmap scrubFrame(long at) {
        return scrub().frame(at, duration());
    }

    /** The title's backdrop for the scrubber's picture when it has none of the spot ("" for none). */
    String scrubBackdrop() {
        if (episode != null && !episode.still.isEmpty()) return episode.still;
        if (details != null && !details.backdrop.isEmpty()) return details.backdrop;
        return title == null ? "" : title.backdrop;
    }

    /** Tests and previews: the scrubber's pictures. */
    ScrubFrames scrubFrames() {
        return scrub();
    }

    /** The copy that starts: the scrubber's pictures from it (its address for the reader where it allows one). */
    private void scrubFrom(Catalog.Play p, String url) {
        if (title == null) return;
        scrub().use(p, url, title.key + "|" + episodeId());
    }

    // ---- Skip Intro, Skip Recap, Skip Credits ---------------------------------------------------------------------------

    private Skipper skipper() {
        if (skipper == null) skipper = new Skipper(skipHost);
        return skipper;
    }

    /**
     * A copy starts: where its intro, recap and credits are, off the main thread (SkipTimes): its own chapters (TorBox's
     * file only: a playlist's copy is never opened a second time), the public databases by the title's ids, and then,
     * once the length is known, what was learned and the guess (chooseSkips).
     */
    private void findSkips(Catalog.Play p, String url) {
        skipper().reset();
        skipChapters = skipDb = null;
        skipsFor = -1;
        if (title == null) return;
        int token = ++skipLook;
        Catalog.Title t = title;
        Catalog.Episode e = episode;
        Catalog.Details d = details;
        android.content.Context app = getApplicationContext();
        boolean second = ScrubFrames.allowsSecond(p);
        Exec.io(() -> {
            SkipDb.Found ch = second ? SkipTimes.chapters(app, p, url, 0) : null;
            String imdb = d == null ? "" : d.imdb;
            int tmdb = d == null ? 0 : d.tmdb;
            if (imdb.isEmpty() && tmdb <= 0 && !Exec.inline) tmdb = Tmdb.idOf(app, t);
            SkipDb.Found db = imdb.isEmpty() && tmdb <= 0 ? null
                    : SkipDb.find(app, imdb, tmdb, e != null, e == null ? 0 : e.season, e == null ? 0 : e.number);
            Exec.main(() -> {
                if (token != skipLook || isFinishing()) return;
                skipChapters = ch;
                skipDb = db;
                skipsFor = -1;
                chooseSkips();
            });
        });
    }

    /** The times shown, chosen again when the length is known or changes (the chapters', the databases', learned, a guess). */
    private void chooseSkips() {
        long dur = duration();
        if (dur == skipsFor || title == null) return;
        skipsFor = dur;
        long[] intro = episode == null ? null : SkipLearn.intro(this, title.key, episode.season);
        long beforeEnd = episode == null ? -1 : SkipLearn.creditsBeforeEnd(this, title.key);
        skipper().times(SkipTimes.choose(skipChapters, skipDb, intro, beforeEnd, episode != null, dur));
        skipsChanged();
    }

    /** What is known of its parts changed: the Chapters tab worked out again. */
    private void skipsChanged() {
        chapters = null;
        if (tabs != null) tabs.refresh();
    }

    private final Skipper.Host skipHost = new Skipper.Host() {
        @Override public long position() {
            return VodActivity.this.position();
        }

        @Override public long duration() {
            return VodActivity.this.duration();
        }

        @Override public boolean blocked(int kind) {
            // The overlay, the scrubber, a picker, the cover; Up next's card, except for Skip Credits beside it.
            return overlayOn || seekTo >= 0 || panels.open() || picker != null && picker.isOpen()
                    || cover != null && cover.isOpen() || !error.isEmpty() || kind != SkipTimes.CREDITS && upNextShowing();
        }

        @Override public void skipTo(long ms, int kind, boolean byItself) {
            if (player != null) player.seekTo(ms);
            if (Exec.inline) previewPos = ms;
            if (byItself) say("Skipped the " + (kind == SkipTimes.RECAP ? "recap" : "intro") + "  ·  Settings › Player");
            overlay.invalidate();
        }

        @Override public void skipCredits() {
            creditsSkipped();
        }

        @Override public boolean auto(int kind) {
            return kind == SkipTimes.INTRO ? OtherPrefs.skipIntros(VodActivity.this) : kind == SkipTimes.RECAP && OtherPrefs.skipRecaps(VodActivity.this);
        }

        @Override public void changed() {
            placeSubs();
            overlay.invalidate();
        }
    };

    /**
     * Skip Credits: an episode with one after it: the next now (where it was pressed learned for the series); a film, or
     * a series' last episode: its end (watched: off Continue watching) and back to where it came from.
     */
    private void creditsSkipped() {
        endPressed();
        if (episode != null && nextUp != null) {
            playNext();
            return;
        }
        if (title != null) Resume.save(this, point(Long.MAX_VALUE / 4, Long.MAX_VALUE / 4));
        finish();
    }

    /** Next episode or Skip Credits pressed here: how long before the end that is, kept for the series' credits. */
    private void endPressed() {
        if (episode != null && title != null) SkipLearn.endPressed(this, title.key, position(), duration());
    }

    /** The skip pill's words ("Skip Intro"), "" while none shows. */
    String skipWords() {
        return skipper == null ? "" : skipper.words();
    }

    /** Tests: the times known. */
    SkipTimes.Times skipTimes() {
        return skipper().times();
    }

    /** Previews and tests: these times, as if found for this length. */
    void previewSkips(SkipTimes.Times t) {
        skipLook++;
        skipsFor = duration();
        skipper().times(t);
        skipsChanged();
    }

    /** Tests: the times looked for again as for this copy (its chapters only where it allows a second connection). */
    void previewSkipsFrom(Catalog.Play p) {
        findSkips(p, p.url);
    }

    /** |◀: the episode from its start when it is some way in, else the one before it. */
    private void previous() {
        if (position() > 10_000 || details == null || episode == null) {
            if (player != null) player.seekTo(0);
            if (Exec.inline) previewPos = 0;
            overlay.invalidate();
            return;
        }
        List<Catalog.Episode> all = details.episodes();
        for (int i = 1; i < all.size(); i++) {
            if (all.get(i).id.equals(episode.id)) {
                play(all.get(i - 1));
                return;
            }
        }
        if (player != null) player.seekTo(0);
    }

    // ---- episodes -----------------------------------------------------------------------------------------------

    /** An episode chosen in the Episodes card: from where it was left (its start if new); the one playing: back to it. */
    void play(Catalog.Episode e) {
        if (e == null || episode != null && e.id.equals(episode.id)) {
            setOverlay(false);
            return;
        }
        // The place in this one kept; that one from where it was left (or its start), from the copy it was started on.
        save();
        Resume.Point p = Resume.get(this, title.key, e.id);
        long from = p != null && p.duration > 0 && p.position < p.duration * 0.95f ? p.position : 0;
        switchEpisode(e, from, true);
    }

    /** How far an episode was watched (1 whole, -1 not started). */
    float progress(Catalog.Episode e) {
        Float p = watched.get(e.id);
        return p == null ? -1f : p;
    }

    private void switchEpisode(Catalog.Episode e, long from, boolean fromItsCopy) {
        episode = e;
        startAt = from;
        choose = false;
        resume = fromItsCopy;
        upNext = NEXT_NONE;
        ended = false;
        cancelSeek();
        // The last one's skip buttons gone until this one's are known.
        skipLook++;
        if (skipper != null) skipper.reset();
        skipChapters = skipDb = null;
        skipsFor = -1;
        if (player != null) player.stop();
        if (Exec.inline) previewPos = from;
        setOverlay(false);
        start();
    }

    /** The next episode, now: this one counted as watched (skipping its credits), the next straight from its best copy. */
    private void playNext() {
        if (nextUp == null || title == null) {
            stop();
            return;
        }
        Catalog.Episode next = nextUp;
        if (!ended) {
            // Off Continue watching, the next episode on it instead.
            Resume.save(this, point(Long.MAX_VALUE / 4, Long.MAX_VALUE / 4));
            Resume.upNext(this, point(next, 0, next.minutes * 60_000L));
        }
        switchEpisode(next, 0, false);
    }

    /** Pure: how long before an episode's end Up next comes (its credits): a fortieth of it, between 25 s and a minute. */
    static long credits(long durationMs) {
        return Math.max(25_000L, Math.min(60_000L, durationMs / 40));
    }

    /** Up next's card once the credits come (or at the end); its countdown run out: the next one plays. */
    private void checkUpNext() {
        if (nextUp == null || !ready) return;
        long dur = duration(), pos = position();
        if (dur <= 0) return;
        long credits = credits(dur);
        boolean inCredits = pos >= dur - credits;
        if (upNext == NEXT_NONE && inCredits && !ended && !overlayOn && !panels.open()
                && (picker == null || !picker.isOpen()) && seekTo < 0) {
            startUpNext();
        } else if (upNext != NEXT_NONE && !ended && pos < dur - credits - 5_000) {
            // Gone back before the credits: it may come again.
            upNext = NEXT_NONE;
            placeSubs();
            overlay.invalidate();
        }
        if (upNext == NEXT_COUNTING && SystemClock.elapsedRealtime() >= countdownEnd) playNext();
    }

    private void startUpNext() {
        if (nextUp == null) return;
        boolean auto = OtherPrefs.autoplayNext(this);
        upNext = auto ? NEXT_COUNTING : NEXT_WAITING;
        countdownEnd = SystemClock.elapsedRealtime() + COUNTDOWN_MS;
        placeSubs();
        overlay.invalidate();
    }

    boolean upNextShowing() {
        return (upNext == NEXT_COUNTING || upNext == NEXT_WAITING) && nextUp != null;
    }

    Catalog.Episode upNextEpisode() {
        return nextUp;
    }

    String upNextPicture() {
        if (nextUp == null) return "";
        if (!nextUp.still.isEmpty()) return nextUp.still;
        return details != null && !details.backdrop.isEmpty() ? details.backdrop : title == null ? "" : title.backdrop;
    }

    /** The countdown's seconds left, or -1 without one. */
    int upNextSeconds() {
        if (upNext != NEXT_COUNTING) return -1;
        long left = Math.max(0, countdownEnd - SystemClock.elapsedRealtime());
        return (int) ((left + 999) / 1000);
    }

    /** How far the countdown has gone (0 to 1), or -1 without one. */
    float upNextShare() {
        if (upNext != NEXT_COUNTING) return -1f;
        long left = Math.max(0, countdownEnd - SystemClock.elapsedRealtime());
        return 1f - left / (float) COUNTDOWN_MS;
    }

    String upNextTitle(TextPaint p, float w) {
        if (w != nextTitleFor) {
            nextTitleFit = Ui.fit(nextTitle, p, w);
            nextTitleFor = w;
        }
        return nextTitleFit;
    }

    String upNextSub(TextPaint p, float w) {
        if (w != nextSubFor) {
            nextSubFit = Ui.fit(nextSub, p, w);
            nextSubFor = w;
        }
        return nextSubFit;
    }

    // ---- what the player says ---------------------------------------------------------------------------------------

    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int s) {
            if (s == Player.STATE_READY) {
                ready = true;
                error = "";
            } else if (s == Player.STATE_ENDED) {
                ended = true;
                // Watched to the end: off Continue watching, the next episode on it instead.
                if (title != null) {
                    Resume.save(VodActivity.this, point(Long.MAX_VALUE / 4, Long.MAX_VALUE / 4));
                    if (nextUp != null) {
                        Resume.upNext(VodActivity.this, point(nextUp, 0, nextUp.minutes * 60_000L));
                        // Settings → Other → VOD → Autoplay next episode: on by itself after the countdown, else on OK.
                        if (upNext == NEXT_CANCELLED) {
                            upNext = NEXT_WAITING;
                        } else if (upNext != NEXT_COUNTING) {
                            startUpNext();
                        }
                        setOverlay(false);
                    } else {
                        h.postDelayed(VodActivity.this::finish, 1500);
                    }
                }
            }
            overlay.invalidate();
        }

        @Override public void onIsPlayingChanged(boolean playing) {
            poke();
            overlay.invalidate();
        }

        @Override public void onTracksChanged(@NonNull Tracks tracks) {
            subs.tracksChanged();
            if (menu.kind() == B_AUDIO || menu.kind() == B_SUBTITLES) menu.refresh();
            if (panels.kind() == VodPanels.AUDIO) panels.refresh();
            overlay.invalidate();
        }

        @Override public void onCues(@NonNull CueGroup cueGroup) {
            subs.cues(cueGroup.cues);
        }

        @Override public void onPlayerError(@NonNull PlaybackException e) {
            // Only the kind of error: the address (with the login in it) is never written out.
            android.util.Log.w("HomefieldTv", "film: " + e.getErrorCodeName());
            if (player == null) return;
            if (!asHls && (e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                    || e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
                asHls = true;
                prepare(false);
                return;
            }
            // The next copy (TorBox's others, then the playlists'), from the moment this one had reached.
            if (at + 1 < plays.size()) {
                long reached = player.getCurrentPosition() > 0 ? player.getCurrentPosition() : lastPos;
                if (ready && reached > 0) startAt = reached;
                at++;
                ready = false;
                say(sourceStopped(current()));
                prepare(true);
                return;
            }
            error = e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    ? "Your provider didn't send it. OK to try again." : "It didn't play. OK to try again.";
            release();
            overlay.invalidate();
        }

        @Override public void onVideoSizeChanged(@NonNull VideoSize size) {
            if (size.width <= 0 || size.height <= 0) return;
            float was = videoAspectH > 0 ? videoAspectW / (float) videoAspectH : 0f;
            videoAspectW = Math.round(size.width * size.pixelWidthHeightRatio);
            videoAspectH = size.height;
            // A picture of another shape has other bars (a new film, or the stream stepping to another copy).
            if (Math.abs(was - videoAspectW / (float) videoAspectH) > 0.01f) {
                imaxShape = 0f;
                scan.reset();
            }
            fitSurface();
        }
    };

    /** Pure: the note when a copy stops: "That copy stopped  ·  carrying on from TorBox · 4K". */
    static String sourceStopped(Catalog.Play next) {
        String from = next.torbox ? TorBox.NAME : next.playlist.isEmpty() ? "another playlist" : next.playlist;
        String q = Catalog.pictureName(next.picture);
        return "That copy stopped  ·  carrying on from " + from + (q.isEmpty() ? "" : "  ·  " + q);
    }

    /** Pure: a sound track's words for the Audio button: "English · 5.1" (the codec left to the picker). */
    static String shortAudio(String words) {
        String[] parts = words.split("  ·  ");
        return parts.length >= 2 ? parts[0] + " " + parts[1] : parts[0];
    }

}
