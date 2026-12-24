package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;

import com.gathin.broadcast.BroadcastData;
import com.gathin.broadcast.BroadcastView;
import com.gathin.broadcast.MatchIntro;
import com.gathin.broadcast.Moments;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.TestAlerts;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The classic kick-off pop-up and line-ups over the player's picture, as on the TV (the launcher's ClassicIntro): the
 * line-ups once, from seven minutes before kick-off on the picture (Back closes them, the scoreboard out of their way
 * meanwhile); the pop-up at the kick-off, when play starts again after a goal and at the second half's kick-off. The
 * scoreboard (ScoreOverlay) tells it the channel's own game as the picture shows it. Each has its switch in Options.
 */
final class PlayerIntro {
    private static final String FILE = "classic_intro";

    private final Activity a;
    private final FrameLayout root;
    private final BooleanSupplier canShow;
    private final Consumer<Boolean> lineupsUp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    /** The match intro's gathering (its clubs' squads and pictures: up to a minute), apart from the pop-ups'. */
    private final ExecutorService matchIo = Executors.newSingleThreadExecutor();
    /**
     * The match intro's settings made ahead for one game (its id), written out in each style it can have (megabytes, its
     * pictures: written on the gathering's thread, so that a break only hands them over), when, whether being made; the
     * breaks with an intro so far.
     */
    private String matchNet, matchUcl;
    private String matchFor;
    private long matchAt;
    private boolean matchMaking;
    private final Map<String, Integer> breaksSeen = new HashMap<>();
    /**
     * When each game's last intro started (any: a break's or the matchday's) and its last break's intro (wall clock):
     * never one straight after another, and no matchday intro just after a break has had one (Moments).
     */
    private final Map<String, Long> introAt = new HashMap<>(), breakIntroAt = new HashMap<>();
    private final Set<String> shown = new HashSet<>();
    private final Map<String, String> phases = new HashMap<>();
    private final Map<String, Long> tried = new HashMap<>();
    private BroadcastView view;
    private String viewKind = "";
    /** The full-time lower thirds over the picture (the table, then the stats), and the run due for the game that just ended. */
    private BroadcastView ftView;
    private FtDue ftDue;
    private boolean fetching;
    /** The picture's place in the player (the overlay is put over it). */
    private float px, py, pw = -1, ph = -1;

    PlayerIntro(Activity a, FrameLayout root, BooleanSupplier canShow, Consumer<Boolean> lineupsUp) {
        this.a = a;
        this.root = root;
        this.canShow = canShow;
        this.lineupsUp = lineupsUp;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The line-ups' tab swish as anything slides out beside the scoreboard (the scorer, the stats, alerts): on unless off. */
    static boolean swishOn(Context c) {
        return prefs(c).getBoolean("swish", true);
    }

    static void setSwishOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("swish", on).apply();
        if (on) com.gathin.broadcast.Sfx.play(c, popSfx(c, false, true), 0f, 0.7f);
    }

    /** The pop-up sound chosen (Sfx.POP_SOUNDS: Mixed unless another is chosen), synced as board.pop.sound. */
    static String popSound(Context c) {
        return com.gathin.broadcast.Sfx.popSetting(prefs(c).getString(com.gathin.broadcast.Sfx.KEY_POP, null));
    }

    static void setPopSound(Context c, String sound) {
        prefs(c).edit().putString(com.gathin.broadcast.Sfx.KEY_POP, com.gathin.broadcast.Sfx.popSetting(sound)).apply();
        // heard as it is chosen (a detailed pop-up's, where Mixed differs from the swish), when the swishes are on
        com.gathin.broadcast.Sfx.warm(c, com.gathin.broadcast.Sfx.popWarm(popSound(c)));
        if (swishOn(c)) com.gathin.broadcast.Sfx.play(c, popSfx(c, true, true), 0f, 0.7f);
    }

    /**
     * The sound a pop-out plays as it comes in (in) or goes out, as the pop-up sound chosen has it: detailed, one that
     * stays up to be read (stats, line-ups, Coming up), else a quick one (a goal, a card, an alert).
     */
    static String popSfx(Context c, boolean detailed, boolean in) {
        return com.gathin.broadcast.Sfx.popSound(popSound(c), detailed, in);
    }

    /** The family's swish as a goal's new score comes out on the scoreboard, every look: on unless switched off. */
    static boolean scoreSwishOn(Context c) {
        return prefs(c).getBoolean("score_swish", true);
    }

    static void setScoreSwishOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("score_swish", on).apply();
        com.gathin.broadcast.Sfx.warm(c, com.gathin.broadcast.Sfx.SCORE);
        // heard as it is switched on (the first time once it has loaded)
        if (on) new Handler(Looper.getMainLooper()).postDelayed(() -> com.gathin.broadcast.Sfx.play(c, com.gathin.broadcast.Sfx.SCORE, 0f, 0.85f), 250);
    }

    /**
     * The sound over the scoreboard's goal animation (Sfx.GOALS: "off", "swoosh", "roar", ...): the family's swoosh unless
     * another is chosen (a new key, so the swoosh they picked replaces whatever was tried before it).
     */
    static String goalSound(Context c) {
        return prefs(c).getString("goal_sound_pick", com.gathin.broadcast.Sfx.GOAL_DEFAULT);
    }

    static void setGoalSound(Context c, String key) {
        prefs(c).edit().putString("goal_sound_pick", key).apply();
        com.gathin.broadcast.Sfx.warm(c, "goal-" + key);
        // heard as it is chosen (the first time once it has loaded)
        if (!"off".equals(key)) new Handler(Looper.getMainLooper()).postDelayed(() -> com.gathin.broadcast.Sfx.goal(c, key), 250);
    }

    /**
     * The pop-up's style: "strap" (in my scoreboard's look, whichever look the board is in: a new install's), "classic"
     * (crests, trophy and teams), one of the pop-up looks ("look_" and its name: PopLooks) or "off". Once, the family's
     * classic was switched to the strap, as they asked (followBoard). A style picked here or on another device
     * (PopLooks.KEY_PICK, synced) is the one, once there is one.
     */
    static String popupStyle(Context c) {
        SharedPreferences p = prefs(c);
        String pick = com.gathin.broadcast.PopLooks.known(p.getString(com.gathin.broadcast.PopLooks.KEY_PICK, null));
        if (pick != null) return pick;
        if (!p.getBoolean(FOLLOWS_BOARD, false)) {
            p.edit().putString("popup_style", followBoard(p.getString("popup_style", null), p.getBoolean("popup", true)))
                    .putBoolean(FOLLOWS_BOARD, true).apply();
        }
        String s = com.gathin.broadcast.PopLooks.known(p.getString("popup_style", null));
        return s != null ? s : "strap";
    }

    /** Set once the pop-up was switched to follow the board (Nov 2026). */
    private static final String FOLLOWS_BOARD = "popup_follows_board";

    /**
     * Pure: the pop-up's style after the one switch to the board's look: the strap for classic (and for one never chosen,
     * unless the old pop-up switch was off); off stays off; the strap stays.
     */
    static String followBoard(String style, boolean wasOn) {
        if ("off".equals(style)) return "off";
        if (style == null) return wasOn ? "strap" : "off";
        // a look was picked after the switch (there were none before it): kept
        if (com.gathin.broadcast.PopLooks.isLook(style) || com.gathin.broadcast.PopLooks.isPlate(style)) return style;
        return "strap";
    }

    /** The look the strap is drawn in for g: the board's, By competition's resolved as the board resolves it for g. */
    private static String strapLook(Context c, Game g) {
        String name = g.leagueName != null && !g.leagueName.isEmpty() ? g.leagueName : g.league;
        return BroadcastData.strapLook(ScoreBoard.style(c).name(), g.slug, name);
    }

    /**
     * What the strap shows of the board as it is drawn (io thread): the competition's logos the board draws (for dark
     * grounds and for light ones), each side's colour on it and the name it gives the club; and its lettering for the 3D kits.
     */
    private static JSONObject strapCfg(Context c, Game g, BroadcastData.Match m, String kind, int[] score, String scorer, String minute,
                                       float[] board) throws org.json.JSONException {
        m.homeBoard = OverlayBug.colour(g.homeColor, g.homeAlt);
        m.awayBoard = OverlayBug.colour(g.awayColor, g.awayAlt);
        m.homeBoardName = g.homeName == null ? "" : g.homeName;
        m.awayBoardName = g.awayName == null ? "" : g.awayName;
        int px = Math.round(28 * c.getResources().getDisplayMetrics().density * 2);
        String dark = com.gathin.tvhomephone.sports.Competitions.logo(g), light = com.gathin.tvhomephone.sports.Competitions.lightLogo(g.slug);
        m.compLogo = dark == null ? null : com.gathin.tvhomephone.sports.LiveGames.picture(c, dark, px);
        m.compLight = light == null ? null : com.gathin.tvhomephone.sports.LiveGames.picture(c, light, px);
        JSONObject o = BroadcastData.strap(kind, m, score, scorer, minute, strapLook(c, g), board, "", ScoreBoard.custom(c));
        o.put("boardFont", "sans");
        return o;
    }

    /** A style picked: kept, and kept as the pick the family's devices share. */
    static void setPopupStyle(Context c, String style) {
        prefs(c).edit().putString("popup_style", style).putString(com.gathin.broadcast.PopLooks.KEY_PICK, style).apply();
    }

    /**
     * The line-ups' style: "classic" (the beam-in), "stadium" (each eleven on a board over a ground lit for the day), "studio"
     * (each team beside a panel in its competition's colours, its kit turning in 3D, a page a position on the beat) or "off".
     */
    static String lineupsStyle(Context c) {
        String s = prefs(c).getString("lineups_style", null);
        return s != null ? s : prefs(c).getBoolean("lineups", true) ? "classic" : "off";
    }

    static void setLineupsStyle(Context c, String style) {
        prefs(c).edit().putString("lineups_style", style).apply();
    }

    /**
     * The intros (reveal.html) over the ad breaks before kick-off (to eight minutes before it), else twelve minutes before
     * it, and as F1, UFC and boxing begin: on unless off.
     */
    static boolean introOn(Context c) {
        return prefs(c).getBoolean("intro", true);
    }

    static void setIntro(Context c, boolean on) {
        prefs(c).edit().putBoolean("intro", on).apply();
    }

    /**
     * The season intros (the top five leagues: every club in a scene of its own, then the Whitebrook Road Sports ending)
     * over an ad break before the game (ScoreOverlay's break watch), else as its matchday intro: on unless off.
     */
    static boolean seasonOn(Context c) {
        return prefs(c).getBoolean("season", true);
    }

    static void setSeason(Context c, boolean on) {
        prefs(c).edit().putBoolean("season", on).apply();
    }

    /**
     * The match intro (overlays/src/match): the game itself, its clubs and their best-known players in a big network's
     * style (a Champions League game's in its own too), Whitebrook Road Sports to end: over the ad breaks before the
     * game in turn with the competition's own, and as its matchday intro. On unless off.
     */
    static boolean matchOn(Context c) {
        return prefs(c).getBoolean("match", true);
    }

    static void setMatch(Context c, boolean on) {
        prefs(c).edit().putBoolean("match", on).apply();
    }

    /** Whether any intro the breaks before a game can have is on: the match intro, a league's season intro, the competition's film. */
    static boolean breaksOn(Context c) {
        return matchOn(c) || seasonOn(c) || introOn(c);
    }

    /**
     * Whether the channel's logo should be watched now for the intros over g's ad breaks (ScoreOverlay), the ad-break
     * screen on or off: one of them is on and the kick-off is from two hours to seven minutes off (Moments.breaksWatch).
     */
    boolean breaksWatch(Game g, long now) {
        return g != null && g.id != null && g.kickoff > 0 && breaksOn(a) && Moments.breaksWatch(g.kickoff - now);
    }

    private static long at(Map<String, Long> m, String id) {
        Long t = m.get(id);
        return t == null ? 0 : t;
    }

    /** Whether g's matchday intro may come now: no break's intro lately, none started just before (Moments). */
    private boolean matchdayWanted(String id, long now) {
        return Moments.matchdayWanted(at(breakIntroAt, id), now) && Moments.introSpaced(at(introAt, id), now);
    }

    /** The match intro's settings for g made (again) out of sight, ready for its breaks (main thread). */
    private void warmMatch(Game g) {
        if (g == null || g.id == null || matchMaking) return;
        if (g.id.equals(matchFor) && System.currentTimeMillis() - matchAt < Moments.MATCH_REMAKE_MS) return;
        matchMaking = true;
        BroadcastData.Match m = match(g);
        Context app = a.getApplicationContext();
        boolean uclGame = ucl(g);
        matchIo.execute(() -> {
            String net = null, uc = null;
            try {
                int id = FotMob.find(g.id, m.homeName, m.awayName, g.kickoff);
                JSONObject cfg = MatchIntro.build(app.getAssets(), m, id > 0 ? FotMob.raw(id) : null, app.getCacheDir(), BroadcastData.fixture(m.homeName, m.awayName));
                net = cfg.put("style", "network").toString();
                if (uclGame) uc = cfg.put("style", "ucl").toString();
            } catch (Exception ignored) {
                // tried again in a while
            }
            String gotNet = net, gotUcl = uc;
            h.post(() -> {
                matchMaking = false;
                if (gotNet == null) return;
                matchNet = gotNet;
                matchUcl = gotUcl;
                matchFor = g.id;
                matchAt = System.currentTimeMillis();
            });
        });
    }

    /** The match intro's settings for g in a style ("ucl" or "network"), written out, or null when not made for it. */
    private String matchJson(Game g, String style) {
        if (g == null || g.id == null || !g.id.equals(matchFor)) return null;
        return "ucl".equals(style) ? matchUcl : matchNet;
    }

    private static boolean ucl(Game g) {
        BroadcastData.Match m = match(g);
        return "ucl".equals(BroadcastData.introTrophy(m.compId, m.compName));
    }

    static boolean popupOn(Context c) {
        return !"off".equals(popupStyle(c));
    }

    static boolean lineupsOn(Context c) {
        return !"off".equals(lineupsStyle(c));
    }

    /** The full-time table and stats over the picture (lower thirds from its bottom, FullTime): on unless off. */
    static boolean fullTimeOn(Context c) {
        return prefs(c).getBoolean("fulltime", true);
    }

    static void setFullTimeOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("fulltime", on).apply();
    }

    /** Where the scoreboard is over the picture, on a 1920 x 1080 picture {x, y, w, h} (the strap folds into it); null: unknown. */
    private java.util.function.Supplier<float[]> boardAt = () -> null;

    void boardAt(java.util.function.Supplier<float[]> where) {
        boardAt = where == null ? () -> null : where;
    }

    boolean showing() {
        return view != null && !view.isOver() || plateOn() || plateMaking && android.os.SystemClock.uptimeMillis() - plateMakingAt < PLATE_MAKING_MS;
    }

    /**
     * The moments' pop-ups in the classic look: the kick-off, play starting again after a goal, the second half, full
     * time. The scoreboard is away while one is on (never on the picture with it) and comes back in once it has gone, with
     * its swish (ScoreBoard). The strap is the board's own look and folds into it, so it is not one of them.
     */
    static boolean moment(String kind) {
        return com.gathin.broadcast.Moments.boardMoment(kind);
    }

    /** Whether a moment's pop-up is on the picture now: the scoreboard stays away meanwhile. */
    boolean momentShowing() {
        return showing() && moment(viewKind);
    }

    /** Told when a moment's pop-up comes or goes (the scoreboard away or back in now). */
    private Runnable momentChanged = () -> { };

    void momentChanged(Runnable r) {
        momentChanged = r == null ? () -> { } : r;
    }

    // ---- when ---------------------------------------------------------------------------------------------------------

    /**
     * The channel's own game as the picture shows it (each time the scoreboard draws: its full time the board's own, as the
     * whistle reaches the picture, OnScreen); screenNow: the picture's time. Its kick-off, second half and full time bring
     * their pop-ups (Moments), once each.
     */
    void tick(Game g, long screenNow) {
        if (g == null || g.id == null) return;
        if (showing() && !canShow.getAsBoolean()) stop();
        String was = phases.get(g.id);
        String now = phase(g, was);
        if (!now.isEmpty()) phases.put(g.id, now);
        String kind = was == null ? null : Moments.moment(was, now);
        // The full-time graphics: the standings noted while the game is on, and the run due as full time reaches the picture
        // (the scoreboard and the pop-up having no part in it).
        if (!now.isEmpty() && !"ft".equals(now)) com.gathin.broadcast.FullTimeFeed.watch(g.id, g.slug, g.homeId, g.awayId);
        if (com.gathin.broadcast.FullTime.due(kind, true)) {
            fullTimeSeen.accept(g);
            fullTimeDue(g);
        }
        // (full time's left to the match card when it is on: the card, then the full-time stats, say it)
        if (kind != null && popupOn(a) && !com.gathin.broadcast.MatchCard.takesPopup(kind, ScoreBoard.on(a) && ScoreBoard.matchCardOn(a)))
            popup(g, kind, momentScore(kind, g), null, null);
        if ("pre".equals(now) && g.kickoff > 0 && lineupsOn(a) && Moments.lineupsDue(lineupsStyle(a), g.kickoff - screenNow)) lineups(g);
        if ("pre".equals(now) && g.kickoff > 0 && matchOn(a) && Moments.matchWarm(g.kickoff - screenNow)) warmMatch(g);
        if ("pre".equals(now) && g.kickoff > 0 && introOn(a) && Moments.introDue(g.kickoff - screenNow)
                && matchdayWanted(g.id, System.currentTimeMillis())) intro(g);
    }

    /** Pure: the game's phase on the picture after was (Moments.phase); its half from the scores when joined part way. */
    static String phase(Game g, String was) {
        return Moments.phase(false, g.state, g.halftime, was, g.period >= 1 && g.period <= 4 ? g.period : 0);
    }

    /** Pure: the score a moment's pop-up shows (the game's as the picture has it): none at the kick-off. */
    static int[] momentScore(String kind, Game g) {
        return "kickoff".equals(kind) ? null : new int[]{g.homeScore, g.awayScore};
    }

    /**
     * The matchday intro over the picture, once a game, in the style made for its competition: a top-five league's season
     * intro (its clubs one by one), else the competition's film, then the trophy and the Matchday card.
     */
    private void intro(Game g) {
        String key = g.id + "|intro";
        if (shown.contains(key) || showing() || fetching || !canShow.getAsBoolean()) return;
        shown.add(key);
        try {
            BroadcastData.Match m = match(g);
            String mc = matchOn(a) ? matchJson(g, ucl(g) ? "ucl" : "network") : null;
            introAt.put(g.id, System.currentTimeMillis());
            if (mc != null) {
                show(BroadcastView.page(a, "match", mc, this::gone), "intro");
                return;
            }
            String sk = BroadcastData.seasonKey(m.compId, m.compName);
            JSONObject cfg = seasonOn(a) && !sk.isEmpty() && !IntroVideo.useOwn(a)
                    ? BroadcastData.season(sk, BroadcastData.fixture(m.homeName, m.awayName)) : introCfg(a, g);
            show(BroadcastView.page(a, "reveal", cfg, this::gone), "intro");
        } catch (Exception ignored) {
            // not this time
        }
    }

    // ---- the intros over the ad breaks before the game ----------------------------------------------------------------

    /** The intros on are a break's (its end fades them); this break has had them (once a break: the next brings them again). */
    private boolean breakUp, breakDone;

    /** Told when an intro comes over the picture: the ad-break screen goes for it (never on the picture with it). */
    private Runnable introUp = () -> { };

    void introUp(Runnable r) {
        introUp = r == null ? () -> { } : r;
    }

    /** Whether an intro (a break's or the matchday's) is over the picture now: the break's own screen waits. */
    boolean introShowing() {
        return showing() && "intro".equals(viewKind);
    }

    /**
     * An ad break has started (the channel's logo gone), from an hour and a half to eight minutes before the
     * game's kick-off: an intro over it, every break, in the style made for its competition (a top-five league's season
     * intro, else the competition's own film). True when it is on.
     */
    boolean breakIntros(Game g) {
        if (breakDone || g == null || g.id == null || g.kickoff <= 0 || showing() || fetching || !canShow.getAsBoolean()) return false;
        long t = System.currentTimeMillis();
        if (!Moments.breakIntrosDue(g.kickoff - t) || !Moments.introSpaced(at(introAt, g.id), t)) return false;
        BroadcastData.Match m = match(g);
        String sk = seasonOn(a) ? BroadcastData.seasonKey(m.compId, m.compName) : "";
        String ck = introOn(a) ? BroadcastData.introKey(m.compId, m.compName) : "";
        Integer seen = breaksSeen.get(g.id);
        int n = seen == null ? 0 : seen;
        String style = Moments.breakStyle(n, matchOn(a) && matchJson(g, "network") != null, !sk.isEmpty() || !ck.isEmpty(), ucl(g));
        if (style.isEmpty()) return false;
        try {
            if ("other".equals(style)) show(BroadcastView.page(a, "reveal", BroadcastData.breakIntros(sk, ck, BroadcastData.fixture(m.homeName, m.awayName)), this::gone), "intro");
            else show(BroadcastView.page(a, "match", matchJson(g, style), this::gone), "intro");
        } catch (Exception e) {
            return false;
        }
        breaksSeen.put(g.id, n + 1);
        introAt.put(g.id, t);
        breakIntroAt.put(g.id, t);
        shown.add(g.id + "|break");
        breakUp = true;
        breakDone = true;
        return true;
    }

    /** The break is over (the channel's logo back): its intros fade to the programme; the next break gets them again. */
    void breakOver() {
        breakDone = false;
        if (breakUp && showing()) view.back();
    }

    /** The intro's settings for a game: its competition's own film (else plain football's), the two teams under it. */
    private static JSONObject introCfg(Context c, Game g) throws org.json.JSONException {
        BroadcastData.Match m = match(g);
        return cfgFor(c, BroadcastData.introKey(m.compId, m.compName), BroadcastData.fixture(m.homeName, m.awayName));
    }

    /** An intro's settings: key's film (or the family's own video, then the ending), the line under the wordmark. */
    private static JSONObject cfgFor(Context c, String key, String line) throws org.json.JSONException {
        if (IntroVideo.useOwn(c)) return BroadcastData.intro(key, line, "file://" + IntroVideo.file(c).getAbsolutePath(), IntroVideo.durationMs(c));
        return BroadcastData.intro(key, line, null, 0);
    }

    /** The channel's own sound off while an intro plays (the player's volume), back after. */
    private Consumer<Boolean> hush = (on) -> { };

    void hush(Consumer<Boolean> h) {
        hush = h == null ? (on) -> { } : h;
    }

    /** The channel's own sound lowered under the studio line-ups' music (the player's volume), back after. */
    private Consumer<Boolean> duck = (on) -> { };

    void duck(Consumer<Boolean> d) {
        duck = d == null ? (on) -> { } : d;
    }

    /** Pure: the page for a line-ups style ("lineups" the classic's). */
    static String lineupsPage(String style) {
        return "stadium".equals(style) ? "stadium" : "studio".equals(style) ? "studio" : "lineups";
    }

    /** The programmes on the channel now and next: F1's, UFC's and boxing's intros four minutes before they begin. */
    void sportTick(List<OverMatches.Programme> guide) {
        if (guide == null || !introOn(a) || showing() || fetching || !canShow.getAsBoolean()) return;
        long now = System.currentTimeMillis();
        for (OverMatches.Programme p : guide) {
            String sport = Moments.sportOf(p.title);
            if (sport == null || !Moments.programmeDue(p.start, now)) continue;
            String key = sport + "|" + p.start;
            if (shown.contains(key)) continue;
            shown.add(key);
            try {
                show(BroadcastView.page(a, "reveal", cfgFor(a, sport, Moments.eventLine(p.title)), this::gone), "intro");
            } catch (Exception ignored) {
                // not this time
            }
            return;
        }
    }

    /** Tests: a sport's intro ("f1", "ufc", "boxing", "football"), now. */
    void testSport(String key, IntConsumer note) {
        if (showing() || fetching) {
            note.accept(R.string.live7_wait);
            return;
        }
        String line = "f1".equals(key) ? "Abu Dhabi Grand Prix" : "ufc".equals(key) ? "UFC main card"
                : "boxing".equals(key) ? "Tonight's main event" : "England v Spain";
        try {
            show(BroadcastView.page(a, "reveal", cfgFor(a, key, line), this::gone), "intro");
        } catch (Exception e) {
            note.accept(R.string.live7_no_game);
        }
    }

    /** Tests: the matchday intro now, with the game watched (its trophy and teams), else a recent Premier League game. */
    void testIntro(Game watching, IntConsumer note) {
        if (showing() || fetching) {
            note.accept(R.string.live7_wait);
            return;
        }
        fetching = true;
        Context app = a.getApplicationContext();
        io.execute(() -> {
            Game g = null;
            try {
                g = watching != null && watching.id != null ? watching : TestAlerts.candidates(null).get(0);
            } catch (RuntimeException ignored) {
                // the made-up one, then
            }
            if (g == null) g = TestAlerts.sample(app, null);
            JSONObject cfg = null;
            try {
                cfg = introCfg(app, g);
            } catch (Exception ignored) {
                // said below
            }
            JSONObject got = cfg;
            h.post(() -> {
                fetching = false;
                if (got == null) {
                    note.accept(R.string.live7_no_game);
                    return;
                }
                if (showing() || a.isFinishing()) {
                    note.accept(R.string.live7_wait);
                    return;
                }
                show(BroadcastView.page(a, "reveal", got, this::gone), "intro");
            });
        });
    }

    /** A goal reached the picture (1 home, 2 away): the restart's pop-up in a little while, if the half goes on. */
    void goal(Game g, int side) {
        if (g == null || g.id == null || !popupOn(a)) return;
        int[] score = {g.homeScore, g.awayScore};
        String id = g.id;
        long at = android.os.SystemClock.uptimeMillis();
        // What comes out of the scoreboard after the goal waits for this pop-up (restartWaiting), so they never meet.
        restartUntil = at + Moments.RESTART_WAIT_MS;
        restartGame = id;
        restartSide = side;
        h.postDelayed(new Runnable() {
            @Override public void run() {
                String ph = phases.get(id);
                if (!"h1".equals(ph) && !"h2".equals(ph)) {
                    restartUntil = 0;
                    return;
                }
                // Still in the channel's replays of it (the board away, or as the whole picture shows: LivePlay): on the
                // restart, once live play is back.
                int go = Moments.restartNow(android.os.SystemClock.uptimeMillis() - at, inReplay.getAsBoolean(), liveVerdict.getAsInt());
                if (go == 0) {
                    h.postDelayed(this, 1_000L);
                    return;
                }
                if (go < 0) {
                    restartUntil = 0;
                    return;
                }
                // A moment's grace while it is made ready to show (showing() then says so).
                restartUntil = android.os.SystemClock.uptimeMillis() + 3_000L;
                String[] last = Moments.lastGoal(g.goals, side);
                popup(g, "restart", score, Moments.popupScorer(last), last == null ? "" : BroadcastData.minute(last[2]));
            }
        }, com.gathin.broadcast.LivePlay.FIRST_MS);
    }

    /** Until when a goal's restart pop-up may still come (uptime; 0: none waiting). */
    private long restartUntil;
    /** The game and the side of the goal whose restart pop-up may still come. */
    private String restartGame;
    private int restartSide;
    /**
     * The goals whose restart pop-up came up (Moments.restartKey: the game, the side, that side's goals with it): their
     * scorer beside the scoreboard is left out, the pop-up said it (the score, then its scorer).
     */
    private final Set<String> restartsUp = new HashSet<>();

    /** Whether the restart pop-up came up for the side's n-th goal of the game (1 home, 2 away). */
    boolean restartShowed(String gameId, int side, int n) {
        return gameId != null && n > 0 && restartsUp.contains(Moments.restartKey(gameId, side, n));
    }

    /** Whether a goal's restart pop-up is still to come: what comes out of the scoreboard after the goal waits for it. */
    boolean restartWaiting() {
        return android.os.SystemClock.uptimeMillis() < restartUntil;
    }

    /** Whether the channel is in its replays now (the scoreboard away, BugCover): the restart's pop-up waits for live play. */
    private BooleanSupplier inReplay = () -> false;
    /** What the whole picture says after a goal (LivePlay's verdict): BLIND keeps the old timing. */
    private java.util.function.IntSupplier liveVerdict = () -> com.gathin.broadcast.LivePlay.BLIND;

    void liveVerdict(java.util.function.IntSupplier s) {
        liveVerdict = s == null ? () -> com.gathin.broadcast.LivePlay.BLIND : s;
    }

    void inReplay(BooleanSupplier s) {
        inReplay = s == null ? () -> false : s;
    }

    /** Full time reached the picture (the scoreboard's full-time card, BoardStories), and whether that card holds the run. */
    private Consumer<Game> fullTimeSeen = g -> { };
    private java.util.function.Predicate<String> ftHeld = id -> false;

    void fullTimeCard(Consumer<Game> seen, java.util.function.Predicate<String> held) {
        fullTimeSeen = seen == null ? g -> { } : seen;
        ftHeld = held == null ? id -> false : held;
    }

    // ---- showing ------------------------------------------------------------------------------------------------------

    /** Pure: an ESPN colour ("ffff00", "#ff0000") as ARGB; 0 when there is none. */
    static int colour(String hex) {
        if (hex == null) return 0;
        String s = hex.trim().replace("#", "");
        if (s.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static BroadcastData.Match match(Game g) {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = g.homeFull != null && !g.homeFull.isEmpty() ? g.homeFull : g.homeName;
        m.awayName = g.awayFull != null && !g.awayFull.isEmpty() ? g.awayFull : g.awayName;
        m.homeShort = g.home;
        m.awayShort = g.away;
        m.homeColor = colour(g.homeColor);
        m.awayColor = colour(g.awayColor);
        m.homeAlt = colour(g.homeAlt);
        m.awayAlt = colour(g.awayAlt);
        m.homeCrestUrl = g.homeLogo;
        m.awayCrestUrl = g.awayLogo;
        m.compLogoUrl = g.leagueLogo;
        m.compId = g.slug == null ? "" : g.slug;
        m.compName = g.leagueName == null ? "" : g.leagueName;
        m.venue = g.venue == null ? "" : g.venue;
        m.kickoff = g.kickoff;
        m.homeId = g.homeId == null ? "" : g.homeId;
        m.awayId = g.awayId == null ? "" : g.awayId;
        com.gathin.broadcast.Worn.Kit[] kits = com.gathin.broadcast.Worn.get(g.id);
        m.homeKit = kits == null || kits[0] == null ? "" : kits[0].type;
        m.awayKit = kits == null || kits[1] == null ? "" : kits[1].type;
        return m;
    }

    private void popup(Game g, String kind, int[] score, String scorer, String minute) {
        String key = g.id + "|" + kind + (score == null ? "" : "|" + score[0] + "-" + score[1]);
        if (shown.contains(key) || showing() || !canShow.getAsBoolean()) return;
        shown.add(key);
        BroadcastData.Match m = match(g);
        String chosen = popupStyle(a);
        // the card poster as the pop-up (PosterPops): its picture made ahead; when it is not ready, the Classic style plays instead
        boolean poster = com.gathin.broadcast.PosterPops.isPoster(chosen);
        if (poster && posterPopup(g, kind, score, scorer, minute)) return;
        String style = poster ? com.gathin.broadcast.PopLooks.CLASSIC : chosen;
        if (com.gathin.broadcast.LivePopUpPlates.plateFor(style, com.gathin.broadcast.LivePopUpPlates.FOOTBALL) != null) {
            // one of the live plates (the diagonal banner, the trophy goal alert): drawn here, at the family's pop-up place
            platePopup(g, kind, score, scorer, minute, style);
            return;
        }
        boolean strap = "strap".equals(style);
        boolean looks = com.gathin.broadcast.PopLooks.isLook(style);
        // a look's goal ticks from the score before it when the side that scored is known (the restart waited for)
        int side = "restart".equals(kind) && g.id != null && g.id.equals(restartGame) ? restartSide : 0;
        boolean light = com.gathin.tvhomephone.glass.Motion.reduced(a);
        float[] board = boardAt.get();
        android.content.res.AssetManager assets = a.getAssets();
        Context app = a.getApplicationContext();
        io.execute(() -> {
            JSONObject cfg;
            try {
                // the looks play to their own close here: the phone's board takes nothing back
                cfg = strap ? strapCfg(app, g, m, kind, score, scorer, minute, board)
                        : looks ? com.gathin.broadcast.PopLooks.cfg(BroadcastData.kickoff(kind, m, score, scorer, minute), style, side, "",
                                light, false)
                        : BroadcastData.withMark(assets, BroadcastData.kickoff(kind, m, score, scorer, minute));
            } catch (Exception e) {
                return;
            }
            h.post(() -> {
                if (showing() || !canShow.getAsBoolean() || a.isFinishing()) return;
                String page = strap ? "strap" : looks ? com.gathin.broadcast.PopLooks.PAGE : "kickoff";
                show(BroadcastView.page(a, page, cfg, this::gone), strap ? "strap" : kind);
                // A goal's: its scorer beside the scoreboard is left out (ScoreBoard), the pop-up said it.
                if ("restart".equals(kind) && g.id != null && g.id.equals(restartGame)) {
                    String k = Moments.restartKey(g.id, restartSide, score);
                    if (k != null) {
                        if (restartsUp.size() > 200) restartsUp.clear();
                        restartsUp.add(k);
                    }
                }
            });
        });
    }

    private void lineups(Game g) {
        String key = g.id + "|lineups";
        long now = System.currentTimeMillis();
        Long at = tried.get(g.id);
        if (shown.contains(key) || fetching || showing() || at != null && now - at < Moments.RETRY_MS || !canShow.getAsBoolean()) return;
        fetching = true;
        tried.put(g.id, now);
        BroadcastData.Match m = match(g);
        File cache = a.getCacheDir();
        String homeName = g.homeName, awayName = g.awayName;
        String style = lineupsStyle(a);
        io.execute(() -> {
            JSONObject cfg = null;
            try {
                int id = FotMob.find(g.id, homeName, awayName, g.kickoff);
                cfg = BroadcastData.lineups(m, FotMob.raw(id), cache);
                if ("studio".equals(style)) BroadcastData.studio(cfg, m);
            } catch (Exception ignored) {
                // tried again in a minute
            }
            JSONObject got = cfg;
            h.post(() -> {
                fetching = false;
                if (got == null || shown.contains(key) || showing() || !canShow.getAsBoolean() || a.isFinishing()) return;
                shown.add(key);
                String page = lineupsPage(style);
                show(BroadcastView.page(a, page, got, this::gone), page);
            });
        });
    }

    private void show(BroadcastView v, String kind) {
        // One page at a time: one still up is taken down first, so what it put out of the way (the board) comes back.
        BroadcastView was = view;
        if (was != null && was != v && !was.isOver()) was.stop();
        view = v;
        viewKind = kind;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(pw > 0 ? Math.round(pw) : -1, ph > 0 ? Math.round(ph) : -1);
        // just over the picture and the scoreboard: the player's own tile and buttons still come up over it
        root.addView(v, Gestures.over(root, 4), lp);
        v.setTranslationX(pw > 0 ? px : 0);
        v.setTranslationY(ph > 0 ? py : 0);
        if (hidesBoard(kind)) lineupsUp.accept(true);
        if ("intro".equals(kind)) {
            hush.accept(true);
            introUp.run();
        }
        if ("studio".equals(kind)) duck.accept(true);
        if (moment(kind)) momentChanged.run();
    }

    /** Whether a page that puts the board out of the way is up now (ScoreBoard brings it back once none is). */
    boolean hidesBoardNow() {
        return showing() && hidesBoard(viewKind);
    }

    /** The line-ups (either) and the strap (which draws the board itself as it folds into it): the board out of the way. */
    private static boolean hidesBoard(String kind) {
        return "lineups".equals(kind) || "stadium".equals(kind) || "studio".equals(kind) || "strap".equals(kind) || "intro".equals(kind);
    }

    private void gone(BroadcastView v) {
        if (v != view) return;
        boolean wasLineups = hidesBoard(viewKind);
        boolean wasMoment = moment(viewKind);
        breakUp = false;
        if ("intro".equals(viewKind)) hush.accept(false);
        if ("studio".equals(viewKind)) duck.accept(false);
        view = null;
        viewKind = "";
        root.removeView(v);
        if (wasLineups) lineupsUp.accept(false);
        if (wasMoment) momentChanged.run();
    }

    /** The picture laid out again (turned, resized): the overlay kept over it. */
    void place(float x, float y, float w, float h) {
        px = x;
        py = y;
        pw = w;
        ph = h;
        BroadcastView ft = ftView;
        if (ft != null) {
            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) ft.getLayoutParams();
            int fw = w > 0 ? Math.round(w) : -1, fh = h > 0 ? Math.round(h) : -1;
            if (flp.width != fw || flp.height != fh) {
                flp.width = fw;
                flp.height = fh;
                ft.setLayoutParams(flp);
            }
            ft.setTranslationX(w > 0 ? x : 0);
            ft.setTranslationY(h > 0 ? y : 0);
        }
        if (view == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        int ww = w > 0 ? Math.round(w) : -1, hh = h > 0 ? Math.round(h) : -1;
        if (lp.width != ww || lp.height != hh) {
            lp.width = ww;
            lp.height = hh;
            view.setLayoutParams(lp);
        }
        view.setTranslationX(w > 0 ? x : 0);
        view.setTranslationY(h > 0 ? y : 0);
    }

    // ---- the live plates (LivePopUpPlates: the diagonal banner, the trophy goal alert) -----------------------------------

    /** A live plate up now (coming, held or going), or null; one being made, and since when. */
    private com.gathin.broadcast.LivePopUpView plate;
    private boolean plateMaking;
    private long plateMakingAt;
    /** How often a plate made while another pop-up is up looks again, and how many times before it is let go. */
    private static final long PLATE_WAIT_MS = 400L;
    private static final int PLATE_TRIES = 25;
    /** The longest a plate's making keeps the other pop-ups waiting (a picture that never comes). */
    private static final long PLATE_MAKING_MS = 15_000L;
    /** The game whose players were last read for the plates (warm), once a game. */
    private String plateWarmed;
    /** The channel playing as the plates show it ({name, logo}: its 4K version's where the playlist has one), or null. */
    private java.util.function.Supplier<String[]> channel = () -> null;
    /** Whether one of the board's own pop-ups is up (an alert, the stats, a story, the card, Coming up): a plate waits. */
    private BooleanSupplier othersUp = () -> false;

    void channel(java.util.function.Supplier<String[]> s) {
        channel = s == null ? () -> null : s;
    }

    void othersUp(BooleanSupplier s) {
        othersUp = s == null ? () -> false : s;
    }

    private boolean plateOn() {
        return plate != null && plate.isOut();
    }

    /** The plate up now (tests), or null. */
    com.gathin.broadcast.LivePopUpView plateUp() {
        return plateOn() ? plate : null;
    }

    /**
     * Pure: what a moment's plate is made of for game g (LivePopUps.Ask), as the scoreboard has it: the clubs, the kits
     * they wear (Worn.pick), the competition, the score, the goal (the side that scored, its scorer as the pop-up names
     * him, his ESPN id when the game's goals have it), the channel ({name, logo}).
     */
    static com.gathin.broadcast.LivePopUps.Ask plateAsk(Game g, String kind, int[] score, String popScorer, String minute, String style, int side,
            String[] chn) {
        com.gathin.broadcast.LivePopUps.Ask a = new com.gathin.broadcast.LivePopUps.Ask();
        a.style = style;
        a.kind = kind;
        a.gameId = nz(g.id);
        a.slug = nz(g.slug);
        a.compName = nz(g.leagueName);
        a.compLogoUrl = nz(g.leagueLogo);
        a.homeId = nz(g.homeId);
        a.awayId = nz(g.awayId);
        a.homeCode = nz(g.home);
        a.awayCode = nz(g.away);
        a.homeName = g.homeFull != null && !g.homeFull.isEmpty() ? g.homeFull : nz(g.homeName);
        a.awayName = g.awayFull != null && !g.awayFull.isEmpty() ? g.awayFull : nz(g.awayName);
        a.homeCrestUrl = nz(g.homeLogo);
        a.awayCrestUrl = nz(g.awayLogo);
        int[] kit = com.gathin.broadcast.Worn.pick(com.gathin.broadcast.Worn.get(g.id), colour(g.homeColor), colour(g.homeAlt), colour(g.awayColor),
                colour(g.awayAlt));
        a.homeColour = kit[0];
        a.homeTrim = kit[1];
        a.awayColour = kit[2];
        a.awayTrim = kit[3];
        a.homeGoals = score != null && score.length == 2 ? score[0] : g.homeScore;
        a.awayGoals = score != null && score.length == 2 ? score[1] : g.awayScore;
        a.clock = nz(g.displayClock);
        if ("restart".equals(kind)) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)\\s*\\((og|pen)\\)\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(nz(popScorer));
            a.scorer = m.matches() ? m.group(1) : nz(popScorer);
            a.mark = m.matches() ? m.group(2).toLowerCase(java.util.Locale.ROOT) : "";
            a.minute = nz(minute);
            a.scoring = side == 1 || side == 2 ? side : 0;
            // the side that scored from the game's own goals when the board did not say (the last one by him)
            String[] row = a.scoring == 0 ? com.gathin.broadcast.LivePopUps.goalRow(g.goals, a.scorer) : null;
            if (row != null) a.scoring = "away".equals(row[3]) ? 2 : 1;
            String[] last = row != null ? row : a.scoring == 0 ? null : Moments.lastGoal(g.goals, a.scoring);
            a.athleteId = last != null && last.length > 5 && last[5] != null ? last[5] : "";
            if (a.mark.isEmpty() && last != null && last.length > 4 && last[4] != null) a.mark = last[4];
        }
        a.channelName = chn != null && chn.length > 0 ? nz(chn[0]) : "";
        a.channelLogoUrl = chn != null && chn.length > 1 ? nz(chn[1]) : "";
        return a;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * The players the live plates will show for g read now and kept (LivePopUps.warm), once a game, while one of the
     * plates is the pop-up style: its moments' plates then come at once.
     */
    void warmPlates(Game g) {
        if (g == null || g.id == null || g.id.equals(plateWarmed) || g.slug == null || g.slug.isEmpty()) return;
        if (!com.gathin.broadcast.LivePopUpPlates.isPlate(popupStyle(a))) return;
        plateWarmed = g.id;
        Context app = a.getApplicationContext();
        String slug = g.slug, home = nz(g.homeId), away = nz(g.awayId);
        io.execute(() -> com.gathin.broadcast.LivePopUps.warm(app, slug, home, away));
    }

    /**
     * A moment's live plate made off the main thread (LivePopUps), then shown at the family's pop-up place over the
     * picture, clear of the scoreboard (PopUps.at), its width the phone's share of the picture (LivePopUpPlates.size).
     */
    private void platePopup(Game g, String kind, int[] score, String scorer, String minute, String style) {
        int sw = pw > 0 ? Math.round(pw) : root.getWidth(), sh = ph > 0 ? Math.round(ph) : root.getHeight();
        int[] size = com.gathin.broadcast.LivePopUpPlates.size(style, sw, sh, true);
        if (size[0] <= 0 || size[1] <= 0) return;
        int side = "restart".equals(kind) && g.id != null && g.id.equals(restartGame) ? restartSide : 0;
        com.gathin.broadcast.LivePopUps.Ask ask = plateAsk(g, kind, score, scorer, minute, style, side, channel.get());
        ask.width = size[0];
        boolean still = com.gathin.tvhomephone.glass.Motion.reduced(a);
        Context app = a.getApplicationContext();
        plateMaking = true;
        plateMakingAt = android.os.SystemClock.uptimeMillis();
        io.execute(() -> {
            android.graphics.Bitmap made = null;
            try {
                made = com.gathin.broadcast.LivePopUps.make(app, ask);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            android.graphics.Bitmap got = made;
            h.post(() -> plateReady(got, g, kind, score, still, 0, false));
        });
    }

    // ---- the card poster's looks as pop-ups (PosterPops) -----------------------------------------------------------------

    /** The game's poster as a pop-up card's picture, made ahead (posterTick) while a poster style is the pop-up style. */
    private com.gathin.broadcast.PosterPops.Run pops;
    /** The card poster being made or up: its look's way in (LivePopUpView's motions) and its bar's height, px. */
    private int posterMotion, posterBand;

    /** The picture's size as the pop-ups are laid out on it (the player's own when the picture's place is not known yet). */
    private int[] popScreen() {
        return new int[]{pw > 0 ? Math.round(pw) : root.getWidth(), ph > 0 ? Math.round(ph) : root.getHeight()};
    }

    /**
     * Each time the scoreboard draws its game: the picture of the game's poster made ahead for the pop-ups (from
     * FixturePosters.BUILD_MS before kick-off, kept all game), only while one of the card poster's looks is the pop-up
     * style; made off the main thread, in that look with the card reveal's fallbacks, at the Pop-up size the menu has.
     * Its players are the clubs' squads' (the line-ups are the scoreboard's own).
     */
    void posterTick(Game g) {
        String look = com.gathin.broadcast.PosterPops.look(popupStyle(a));
        long now = System.currentTimeMillis();
        if (g == null || g.id == null || look == null || !ScoreBoard.on(a)) {
            if (pops != null) pops.tick(null, false, 0, 0, 1f, now);
            return;
        }
        if (pops == null) pops = new com.gathin.broadcast.PosterPops.Run(a, true);
        int[] screen = popScreen();
        pops.tick(com.gathin.broadcast.FixturePosters.buildDue(g.state == Game.PRE, g.kickoff - now) ? posterInputs(g, look) : null, true,
                screen[0], screen[1], com.gathin.broadcast.PosterPops.scale(ScoreBoard.notifySize(a)), now);
    }

    /** What a game's poster is made from for the pop-ups, copied on the main thread: the match, the look, the channel, the ground's town. */
    private com.gathin.broadcast.FixturePosters.Inputs posterInputs(Game g, String look) {
        com.gathin.broadcast.FixturePosters.Inputs in = new com.gathin.broadcast.FixturePosters.Inputs();
        in.gameId = g.id;
        in.match = match(g);
        in.espnLeague = g.slug == null || g.slug.isEmpty() ? "" : "soccer/" + g.slug;
        in.kind = com.gathin.broadcast.CompBug.forGame(g.slug, g.leagueName);
        String home = g.homeName, away = g.awayName, id = g.id;
        long kick = g.kickoff;
        in.fotmob = () -> FotMob.matchJson(id, home, away, kick);
        in.look = look;
        String[] chn = channel.get();
        in.channel = chn != null && chn.length > 0 ? nz(chn[0]) : "";
        in.channelLogoUrl = chn != null && chn.length > 1 ? nz(chn[1]) : "";
        in.city = g.city == null ? "" : g.city;
        return in;
    }

    /** The board's place on the picture (sw by sh) as the pop-ups keep clear of it: {left, top, width, height}, all 0 for none. */
    private int[] boardOn(int sw, int sh) {
        float[] b = boardAt.get();
        float k = sw / 1920f, kh = sh / 1080f;
        return b == null ? new int[]{0, 0, 0, 0} : new int[]{Math.round(b[0] * k), Math.round(b[1] * kh), Math.round(b[2] * k), Math.round(b[3] * kh)};
    }

    /**
     * A moment's pop-up as the card poster (the pop-up style one of PosterPops'): the picture made ahead for the game,
     * whole, with what the moment says in the band under it, composed off the main thread and shown as the live plates
     * are (plateReady). False when the picture is not ready, or the card has no room clear of the board: the caller
     * plays the Classic style instead.
     */
    private boolean posterPopup(Game g, String kind, int[] score, String scorer, String minute) {
        com.gathin.broadcast.PosterPops.Still s = pops == null ? null : pops.ready(g.id);
        int[] screen = popScreen();
        int sw = screen[0], sh = screen[1];
        if (s == null || sw <= 0 || sh <= 0) return false;
        int[] b = boardOn(sw, sh);
        boolean top = b[2] <= 0 || com.gathin.broadcast.PopUps.boardAtTop(b[1], b[3], sh);
        int[] box = com.gathin.broadcast.PosterPops.fit(ScoreBoard.notifyPlace(a, top), s.aspect(), sw, sh, b[0], b[1], b[2], b[3],
                com.gathin.broadcast.PosterPops.scale(ScoreBoard.notifySize(a)), true);
        if (box == null) return false;
        int side = "restart".equals(kind) && g.id != null && g.id.equals(restartGame) ? restartSide : 0;
        com.gathin.broadcast.LivePopUps.Ask ask = plateAsk(g, kind, score, scorer, minute, "", side, null);
        com.gathin.broadcast.PosterPops.Words w = com.gathin.broadcast.PosterPops.words(kind, ask.homeName, ask.awayName, ask.homeCode, ask.awayCode,
                ask.homeGoals, ask.awayGoals, ask.scorer, ask.mark, ask.minute, ask.compName);
        android.graphics.Bitmap picture = s.picture;
        boolean still = com.gathin.tvhomephone.glass.Motion.reduced(a);
        Context app = a.getApplicationContext();
        // the bar in the competition's colours (the app's blue where it has none), the card in its look's way
        int[] shades = com.gathin.broadcast.BroadcastPop.shades(ask.slug, ask.compName);
        posterMotion = com.gathin.broadcast.PosterPops.motion(s.look);
        posterBand = box[4];
        plateMaking = true;
        plateMakingAt = android.os.SystemClock.uptimeMillis();
        io.execute(() -> {
            android.graphics.Bitmap made = null;
            try {
                android.graphics.Bitmap[] crests = com.gathin.broadcast.LivePopUps.crests(app, ask);
                made = com.gathin.broadcast.PosterPops.compose(app, picture, w, crests[0], crests[1], shades, box[2], box[3], box[4]);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            android.graphics.Bitmap got = made;
            h.post(() -> plateReady(got, g, kind, score, still, 0, true));
        });
        return true;
    }

    /**
     * A plate made (poster: the card poster's, placed by its own rules, PosterPops.at): shown when nothing else is up
     * (waited for a few seconds while something is), else let go.
     */
    private void plateReady(android.graphics.Bitmap got, Game g, String kind, int[] score, boolean still, int tries, boolean poster) {
        boolean wanted = canShow.getAsBoolean() && !a.isFinishing();
        if (got == null || !wanted) {
            plateMaking = false;
            if (got != null && !got.isRecycled()) got.recycle();
            return;
        }
        if (othersUp.getAsBoolean() || view != null && !view.isOver() || plateOn()) {
            if (tries < PLATE_TRIES) {
                h.postDelayed(() -> plateReady(got, g, kind, score, still, tries + 1, poster), PLATE_WAIT_MS);
                return;
            }
            plateMaking = false;
            got.recycle();
            return;
        }
        plateMaking = false;
        int sw = pw > 0 ? Math.round(pw) : root.getWidth(), sh = ph > 0 ? Math.round(ph) : root.getHeight();
        float[] b = boardAt.get();
        float k = sw / 1920f, kh = sh / 1080f;
        int bl = b == null ? 0 : Math.round(b[0] * k), bt = b == null ? 0 : Math.round(b[1] * kh);
        int bw = b == null ? 0 : Math.round(b[2] * k), bh = b == null ? 0 : Math.round(b[3] * kh);
        boolean top = b == null || com.gathin.broadcast.PopUps.boardAtTop(bt, bh, sh);
        int[] at = poster ? com.gathin.broadcast.PosterPops.at(ScoreBoard.notifyPlace(a, top), sw, sh, bl, bt, bw, bh, got.getWidth(), got.getHeight())
                : com.gathin.broadcast.LivePopUpPlates.place(ScoreBoard.notifyPlace(a, top), sw, sh, bl, bt, bw, bh, got.getWidth(), got.getHeight());
        if (at == null) {
            // the board has moved to where the card has no room: let go
            got.recycle();
            return;
        }
        int x = Math.round((pw > 0 ? px : 0) + at[0]), y = Math.round((ph > 0 ? py : 0) + at[1]);
        com.gathin.broadcast.LivePopUpView.Sound sound = in -> {
            // a card poster's is the rush, in and out (the family: "the sound 'rush' for when they pop in and out")
            String name = poster ? (in ? com.gathin.broadcast.Sfx.RUSH_IN : com.gathin.broadcast.Sfx.RUSH_OUT) : popSfx(a, false, in);
            if (swishOn(a)) com.gathin.broadcast.Sfx.play(a, name, 0f, 0.7f);
        };
        com.gathin.broadcast.LivePopUpView[] made = new com.gathin.broadcast.LivePopUpView[1];
        made[0] = com.gathin.broadcast.LivePopUps.show(root, Gestures.over(root, 4), got, kind, x, y, root.getWidth() > 0 ? root.getWidth() : sw,
                root.getHeight() > 0 ? root.getHeight() : sh, com.gathin.broadcast.LivePopUpPlates.hold(kind), still, sound, () -> plateGone(made[0]),
                poster ? posterMotion : com.gathin.broadcast.LivePopUpView.SPRING, poster ? posterBand : 0);
        plate = made[0];
        // A goal's: its scorer beside the scoreboard is left out (ScoreBoard), the plate said it.
        if ("restart".equals(kind) && g.id != null && g.id.equals(restartGame)) {
            String key = Moments.restartKey(g.id, restartSide, score);
            if (key != null) {
                if (restartsUp.size() > 200) restartsUp.clear();
                restartsUp.add(key);
            }
        }
    }

    private void plateGone(com.gathin.broadcast.LivePopUpView v) {
        if (v == null) return;
        if (v == plate) plate = null;
        root.removeView(v);
    }

    /** The plate taken down at once (the player stopping), no sound. */
    private void endPlate() {
        com.gathin.broadcast.LivePopUpView v = plate;
        plate = null;
        plateMaking = false;
        if (v != null) {
            v.stop();
            root.removeView(v);
        }
    }

    /** Back: the line-ups fade away if they are on (true), before anything else Back does. */
    boolean back() {
        if (plateOn() && !plate.isGoing()) {
            plate.dismiss();
            return true;
        }
        if (!showing() || !("lineups".equals(viewKind) || "stadium".equals(viewKind) || "studio".equals(viewKind) || "intro".equals(viewKind))) return false;
        view.back();
        return true;
    }

    /** Taken down at once (the player stopping, the small window). */
    void stop() {
        endPlate();
        if (pops != null && a.isFinishing()) pops.gone();
        if (view != null) view.stop();
        endFullTime();
        restartUntil = 0;
    }

    // ---- the full-time table and stats ---------------------------------------------------------------------------------

    /** The run due for a game: its clubs as they were at the whistle, the final score, the page's settings once made. */
    private static final class FtDue {
        Game g;
        BroadcastData.Match m;
        int[] score;
        long at;
        boolean making, failed;
        JSONObject cfg;
    }

    /** Full time reached the picture: the table and stats made ready now, shown once the player is clear and no pop-up is on. */
    private void fullTimeDue(Game g) {
        if (ftDue != null || ftView != null || !com.gathin.broadcast.FullTime.wanted(fullTimeOn(a), null)) return;
        FtDue d = new FtDue();
        d.g = g;
        d.m = match(g);
        d.score = new int[]{g.homeScore, g.awayScore};
        d.at = System.currentTimeMillis();
        d.making = true;
        ftDue = d;
        // dressed as the scoreboard look chosen now (a family board in use: its base look)
        com.gathin.broadcast.BoardSpec inUse = ScoreBoard.custom(a);
        String ftLook = inUse != null ? inUse.base.name() : ScoreBoard.style(a).name();
        boolean ftSound = swishOn(a);
        io.execute(() -> {
            JSONObject cfg = null;
            try {
                cfg = com.gathin.broadcast.FullTimeFeed.build(d.m, d.g.id, d.score, FotMob.raw(FotMob.find(d.g.id, d.g.homeName, d.g.awayName, d.g.kickoff)), ftLook, ftSound);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            JSONObject got = cfg;
            h.post(() -> {
                d.making = false;
                d.cfg = got;
                d.failed = got == null;
            });
        });
        h.removeCallbacks(fullPoll);
        h.postDelayed(fullPoll, 1_000L);
    }

    /** Each second while a run is due or up: shown when the player is clear (the full-time pop-up gone); let go when stale. */
    private final Runnable fullPoll = new Runnable() {
        @Override public void run() {
            FtDue d = ftDue;
            if (ftView != null) {
                // up: taken down with the player (the small window, stopped)
                if (!canShow.getAsBoolean() || a.isFinishing()) endFullTime();
                else h.postDelayed(this, 1_000L);
                return;
            }
            if (d == null) return;
            if (d.failed || !com.gathin.broadcast.FullTime.fresh(d.at, System.currentTimeMillis())
                    || !com.gathin.broadcast.FullTime.wanted(fullTimeOn(a), null) || a.isFinishing()) {
                endFullTime();
                return;
            }
            if (d.making || d.cfg == null || showing() || fetching || !canShow.getAsBoolean() || ftHeld.test(d.g.id)) {
                h.postDelayed(this, 1_000L);
                return;
            }
            ftDue = null;
            BroadcastView v = BroadcastView.page(a, "fulltime", d.cfg, PlayerIntro.this::ftGone);
            ftView = v;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(pw > 0 ? Math.round(pw) : -1, ph > 0 ? Math.round(ph) : -1);
            root.addView(v, Gestures.over(root, 4), lp);
            v.setTranslationX(pw > 0 ? px : 0);
            v.setTranslationY(ph > 0 ? py : 0);
            h.postDelayed(this, 1_000L);
        }
    };

    private void ftGone(BroadcastView v) {
        if (v == ftView) endFullTime();
    }

    /** The run over, covered or let go: the view away, nothing due. */
    private void endFullTime() {
        BroadcastView v = ftView;
        ftView = null;
        ftDue = null;
        h.removeCallbacks(fullPoll);
        if (v != null) {
            v.stop();
            root.removeView(v);
        }
    }

    // ---- test notifications (the player's options, PlayerTests) ------------------------------------------------------

    /**
     * Tests: the kick-off pop-up in a style ("classic", or "strap" in the scoreboard's look) at a moment ("kickoff",
     * "restart", "second", "full"), now, whatever the style chosen: on the game watched, else a recent Premier League game (as the
     * TV's tries find one), else a made-up one. Nothing is marked shown, so the real moments still come. note: why not now.
     */
    void testPopup(String style, String kind, Game watching, IntConsumer note) {
        if (showing() || fetching) {
            note.accept(R.string.live7_wait);
            return;
        }
        fetching = true;
        boolean strap = "strap".equals(style);
        float[] board = boardAt.get();
        Context app = a.getApplicationContext();
        io.execute(() -> {
            JSONObject cfg = null;
            List<Game> games = new ArrayList<>();
            try {
                games.addAll(watching != null && watching.id != null ? Collections.singletonList(watching) : TestAlerts.candidates(null));
            } catch (RuntimeException ignored) {
                // the made-up one, then
            }
            int looked = 0;
            for (Game g : games) {
                if ("restart".equals(kind) && g.goals.isEmpty() && g != watching) continue;
                if (++looked > 3) break;
                cfg = testPopupCfg(app, g, kind, strap, board);
                if (cfg != null) break;
            }
            if (cfg == null) cfg = testPopupCfg(app, TestAlerts.sample(app, null), kind, strap, board);
            JSONObject got = strap ? cfg : BroadcastData.withMark(app.getAssets(), cfg);
            h.post(() -> {
                fetching = false;
                if (got == null) {
                    note.accept(R.string.live7_no_game);
                    return;
                }
                if (showing() || a.isFinishing()) {
                    note.accept(R.string.live7_wait);
                    return;
                }
                show(BroadcastView.page(a, strap ? "strap" : "kickoff", got, this::gone), strap ? "strap" : kind);
            });
        });
    }

    /** Pure: the score a tried goal pop-up shows: the game's own once it has a goal, else one made up (1–0). */
    static int[] tryScore(int home, int away) {
        return home + away > 0 ? new int[]{home, away} : new int[]{1, 0};
    }

    /**
     * The menu's Try it: the kick-off and goal pop-up in the style chosen, now, at a moment ("kickoff", "restart"). The
     * classic and the strap as their tests play them (the game watched, else a recent or a made-up one); a pop-up look, a
     * live plate or a card poster through the pop-up's own path, on the game watched, else a made-up one (a poster not
     * made for it: the classic plays, as at the moment itself, and say tells so). Nothing stays marked shown, so the real
     * moments still come. note: why not now.
     */
    void tryPopup(String kind, Game watching, IntConsumer note, Consumer<String> say) {
        String style = popupStyle(a);
        if (com.gathin.broadcast.PopLooks.OFF.equals(style)) {
            say.accept("They are off: choose a look first");
            return;
        }
        if ("strap".equals(style) || com.gathin.broadcast.PopLooks.CLASSIC.equals(style)) {
            testPopup(style, kind, watching, note);
            return;
        }
        if (showing() || fetching) {
            note.accept(R.string.live7_wait);
            return;
        }
        fetching = true;
        Context app = a.getApplicationContext();
        io.execute(() -> {
            Game made = null;
            try {
                made = watching != null && watching.id != null ? watching : com.gathin.tvhomephone.sports.TestAlerts.sample(app, null);
            } catch (RuntimeException ignored) {
                // none, then
            }
            Game g = made;
            h.post(() -> {
                fetching = false;
                if (g == null || g.id == null) {
                    note.accept(R.string.live7_no_game);
                    return;
                }
                if (showing() || a.isFinishing() || !canShow.getAsBoolean()) {
                    note.accept(R.string.live7_wait);
                    return;
                }
                boolean goal = "restart".equals(kind);
                int[] score = goal ? tryScore(g.homeScore, g.awayScore) : null;
                String key = g.id + "|" + kind + (score == null ? "" : "|" + score[0] + "-" + score[1]);
                boolean had = shown.remove(key);
                if (com.gathin.broadcast.PosterPops.isPoster(style) && (pops == null || pops.ready(g.id) == null)) {
                    say.accept("This match's poster isn't made yet: the classic plays");
                }
                popup(g, kind, score, goal ? com.gathin.broadcast.TrySamples.SCORER : null, goal ? "67'" : null);
                // (the pop-up's own moment still comes: only what was marked before stays marked)
                if (!had) shown.remove(key);
            });
        });
    }

    /** A test pop-up's settings for game g (its crests read in); null when it can't be made. Off the main thread. */
    private static JSONObject testPopupCfg(Context c, Game g, String kind, boolean strap, float[] board) {
        try {
            BroadcastData.Match m = match(g);
            boolean restart = "restart".equals(kind);
            int[] score = "kickoff".equals(kind) ? null : testScore(g, restart);
            String[] last = g.goals.isEmpty() ? null : g.goals.get(g.goals.size() - 1);
            String scorer = !restart ? null : last == null ? "A. Player" : Moments.popupScorer(last);
            String minute = !restart ? null : last == null ? "23'" : BroadcastData.minute(last[2]);
            return strap ? strapCfg(c, g, m, kind, score, scorer, minute, board)
                    : BroadcastData.kickoff(kind, m, score, scorer, minute);
        } catch (Exception e) {
            return null;
        }
    }

    /** Pure: the score a test pop-up shows: the game's own; 1–0 for a restart when it has no goal yet. */
    static int[] testScore(Game g, boolean restart) {
        if (restart && g.homeScore + g.awayScore == 0) return new int[]{1, 0};
        return new int[]{g.homeScore, g.awayScore};
    }

    /**
     * Tests: the line-ups in a style ("lineups", the classic beam-in, "stadium" or "studio") now, whatever the style chosen: on
     * the game watched when FotMob has its line-ups, else on a recent Premier League game's (as the TV's tries find one).
     * Back closes them, as the real ones. note: why not now.
     */
    void testLineups(String style, Game watching, IntConsumer note) {
        if (showing() || fetching) {
            note.accept(R.string.live7_wait);
            return;
        }
        fetching = true;
        note.accept(R.string.live7_looking);
        File cache = a.getCacheDir();
        io.execute(() -> {
            JSONObject cfg = null;
            try {
                cfg = TestAlerts.tryOn(watching, 5, g -> {
                    try {
                        BroadcastData.Match m = match(g);
                        JSONObject o = BroadcastData.lineups(m, FotMob.raw(FotMob.find(g.id, g.homeName, g.awayName, g.kickoff)), cache);
                        return "studio".equals(style) ? BroadcastData.studio(o, m) : o;
                    } catch (Exception oneGame) {
                        return null;
                    }
                });
            } catch (RuntimeException ignored) {
                // none found: said below
            }
            JSONObject got = cfg;
            h.post(() -> {
                fetching = false;
                if (got == null) {
                    note.accept(R.string.live7_no_lineups);
                    return;
                }
                if (showing() || a.isFinishing()) {
                    note.accept(R.string.live7_wait);
                    return;
                }
                String page = "stadium".equals(style) || "studio".equals(style) ? style : "lineups";
                show(BroadcastView.page(a, page, got, this::gone), page);
            });
        });
    }
}
