package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.F1;
import com.gathin.tvhomephone.sports.F1Live;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.Kinds;
import com.gathin.tvhomephone.sports.LiveClock;
import com.gathin.tvhomephone.sports.LiveGames;
import com.gathin.tvhomephone.sports.OnScreen;
import com.gathin.tvhomephone.sports.PlayerPhotos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The scoreboard while something is watched, and the alerts that drop from it: in the player over the picture
 * (ScoreOverlay) and over other apps (FloatService). It shows the channel's own game when it has one, read every 15
 * seconds and shown as the stream shows it (OnScreen: the score changes as the goal goes in on the screen, the clock is
 * the screen's); on an F1 channel, the session (F1Live), in step the same way; otherwise the first followed club's game
 * on now. Goals and the other football alerts, F1 and the other sport, and breaking news slide out sideways beside it,
 * in line with it and in its own look (BoardDrop), each as switched on here; a goal on it is shown first, as
 * broadcasters do, then its scorer standing up out of the caption. The line-ups come as the TV's line-up card beside it,
 * top to top (BoardLineups). Its stats and facts a few times a game (BoardStats). Its clock counts on through added
 * time, the minutes put up beside it from the half's last minute; full time shows a little under a minute, then it goes.
 */
public final class ScoreBoard implements LiveAlerts.Listener {
    /** What it is shown over. */
    interface Source {
        /** The channel being watched; null over other apps or a film. */
        Channel channel();

        /** The channel's own game, from its tile; null when none. */
        Game game();

        /** How far the picture runs behind the real game, in ms: the channel's game (true) or anything else. */
        long behindMs(boolean channelGame);

        /** The scoreboard tapped; held. */
        void tapped();

        void held();

        /** An alert's drop tapped (a goal elsewhere: its game, to watch). */
        void alertTapped(Events.Alert a);

        /** The channel's own game as the picture shows it, each time the board draws (the classic pop-up follows it). */
        default void shown(Game g, long screenNow) {}

        /** A goal of the channel's own game reached the picture: 1 home, 2 away. */
        default void goalShown(Game g, int side) {}

        /** The player's layout, for the 3D kits' hidden page and a goal's shirt turning over the picture; null: none. */
        default FrameLayout kitRoot() { return null; }
    }

    static final String FOOTBALL = "football", SPORT = "sport", NEWS = "news";
    private static final long READ_MS = 15_000L, DROP_MS = 7_000L;
    /** Full time on the screen: up this long (its alert, its stats), then away; never longer than the most, an alert or not. */
    static final long FT_SHOWN_MS = 50_000L, FT_MOST_MS = 60_000L;
    /** Half time: shown this long for its alert, or this long at most whatever is out of it, then away till the second half. */
    static final long HT_SHOWN_MS = 25_000L, HT_MOST_MS = 60_000L;
    /** A goal's scorer's photo is waited for this long before the caption goes without it. */
    private static final long PHOTO_WAIT_MS = 1_500L;
    /** The match summary (stats, facts, the added time put up) is read again this often, and near the ends of halves this often. */
    static final long STATS_READ_MS = 120_000L, ENDS_READ_MS = 30_000L;
    /** The first of the stats' moments: this long before kick-off at most. */
    static final long PRE_STATS_MS = 10 * 60_000L;
    /** During a penalty shootout the game is read this often (each kick in step with the picture). */
    static final long PENS_READ_MS = 10_000L;
    /** The shootout's strip stays this long after the game ends on the screen. */
    static final long PENS_STAY_MS = 60_000L;
    private static final Pattern F1_CHANNEL = Pattern.compile("(?i)\\bf1\\b|formula ?(1|one)");

    // ---- the switches -------------------------------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    /** The matchday posters' artwork (PosterArt): its manifest's address, "" for none (synced to the TVs as board.poster_art_url). */
    static String posterArt(Context c) {
        return com.gathin.broadcast.PosterArt.clean(prefs(c).getString(com.gathin.broadcast.PosterArt.KEY, ""));
    }

    /** Pure: the artwork's address as typed, kept only when it is an http(s) one; anything else clears it. */
    static void setPosterArt(Context c, String url) {
        prefs(c).edit().putString(com.gathin.broadcast.PosterArt.KEY, com.gathin.broadcast.PosterArt.clean(url)).apply();
    }

    /** The scoreboard over the player's picture (on until switched off). */
    static boolean on(Context c) { return prefs(c).getBoolean("on", true); }

    /**
     * The board's goal animation (GoalLooks: as today unless the family chooses another: the GOAL band, the flip, the
     * burst, the 3D shirt, each club's own, the generic), from the scoreboard's pop-up menu.
     */
    static String goalLook(Context c) {
        return com.gathin.broadcast.GoalLooks.of(prefs(c).getString("goal_look", com.gathin.broadcast.GoalLooks.DEFAULT));
    }

    static void setGoalLook(Context c, String key) {
        prefs(c).edit().putString("goal_look", com.gathin.broadcast.GoalLooks.of(key)).apply();
    }

    static void setOn(Context c, boolean v) { prefs(c).edit().putBoolean("on", v).apply(); }

    /**
     * Up by hand (the player's options): the scoreboard and the mark over the logo over the picture now, whatever is
     * found on the channel, until switched off (twelve hours at most); the board for the game chosen ("": the channel's
     * own, NO_GAME: none, the mark alone).
     */
    static final long HAND_MS = 12 * 3_600_000L;
    static final String NO_GAME = "-";

    static boolean handOn(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean("hand", false) && System.currentTimeMillis() < p.getLong("hand_until", 0);
    }

    static String handGame(Context c) {
        return prefs(c).getString("hand_game", "");
    }

    static String handLabel(Context c) {
        return prefs(c).getString("hand_label", "");
    }

    static void setHand(Context c, boolean on, String gameId, String label) {
        prefs(c).edit().putBoolean("hand", on).putString("hand_game", gameId == null ? "" : gameId)
                .putString("hand_label", label == null ? "" : label)
                .putLong("hand_until", on ? System.currentTimeMillis() + HAND_MS : 0).apply();
    }

    /** Settings' "Scoreboard over matches" as chosen for when it is on: "auto" or "ask" ("" until chosen: OverMatches). */
    static String overMatches(Context c) { return prefs(c).getString("over_matches", ""); }

    static void setOverMatches(Context c, String v) { prefs(c).edit().putString("over_matches", v).apply(); }

    /** Over the channel's own scoreboard, its size, when one is found (on until switched off). */
    static boolean cover(Context c) { return prefs(c).getBoolean("cover", true); }

    static void setCover(Context c, boolean v) { prefs(c).edit().putBoolean("cover", v).apply(); }

    /**
     * Kept still: the scoreboard and the mark over the logo stay where they are put (no burn-in drifting, and once
     * over the channel's own they aren't moved when it is looked for again). On until switched off.
     */
    static boolean still(Context c) { return prefs(c).getBoolean("still", true); }

    static void setStill(Context c, boolean v) { prefs(c).edit().putBoolean("still", v).apply(); }

    /** The scoreboard's size in its own corner (not over the channel's, nor placed by hand): 1 as it was. */
    static float size(Context c) { return prefs(c).getFloat("size", 1f); }

    static void setSize(Context c, float v) { prefs(c).edit().putFloat("size", v).apply(); }

    /** The sizes offered, with their names. */
    static final float[] SIZES = {0.8f, 1f, 1.25f, 1.5f};
    static final String[] SIZE_NAMES = {"Small", "Medium", "Large", "Extra large"};

    /** Which alerts drop from it: FOOTBALL, SPORT (F1 and the rest), NEWS (breaking news, the weather). */
    static boolean shows(Context c, String group) { return prefs(c).getBoolean("a." + group, true); }

    static void setShows(Context c, String group, boolean v) { prefs(c).edit().putBoolean("a." + group, v).apply(); }

    /** Over other apps (off until switched on; Android's "Display over other apps" with it). */
    static boolean floating(Context c) { return prefs(c).getBoolean("float", false); }

    static void setFloating(Context c, boolean v) { prefs(c).edit().putBoolean("float", v).apply(); }

    /** Its look (OverlayBug.Style). */
    static OverlayBug.Style style(Context c) { return OverlayBug.Style.of(prefs(c).getString("style", "CLASSIC")); }

    /** A look chosen: one of the boards' own (any custom board of the family's let go). */
    static void setStyle(Context c, OverlayBug.Style s) { prefs(c).edit().putString("style", s.name()).remove("custom").apply(); }

    /** The family's own board in use (My scoreboards: its id), or null for the look as chosen. */
    static String customId(Context c) { return prefs(c).getString("custom", null); }

    /** One of My scoreboards in use (its id; the look stays as it was, for when it is let go), or null to let it go. */
    static void setCustom(Context c, String id) {
        if (id == null || id.isEmpty()) prefs(c).edit().remove("custom").apply();
        else prefs(c).edit().putString("custom", id).apply();
    }

    /** The custom board in use, or null. */
    static com.gathin.broadcast.BoardSpec custom(Context c) { return MyBoardStore.inUse(c); }

    /** A board shown in the look in use: the chosen look, and the family's own board over it when one is in use. */
    static void dress(OverlayBug bug, Context c) {
        bug.style(style(c));
        bug.custom(custom(c));
    }

    /** The channel's logo covered with Homefield's, and how (LogoCover.Look; Badge until chosen). */
    static LogoCover.Look logoCover(Context c) { return LogoCover.Look.of(prefs(c).getString("logo", "BADGE")); }

    static void setLogoCover(Context c, LogoCover.Look l) {
        SharedPreferences.Editor e = prefs(c).edit().putString("logo", l.name());
        // Its look kept, so switching it back on (Move and resize) puts the same one back.
        if (l != LogoCover.Look.OFF) e.putString("logo_last", l.name());
        e.apply();
    }

    /** What is on the Whitebrook Road Sports wordmark: "" (from the game) or one chosen ("premier league", "f1"). */
    static String logoWhat(Context c) {
        return prefs(c).getString("what", "");
    }

    static void setLogoWhat(Context c, String what) {
        prefs(c).edit().putString("what", what == null ? "" : what).apply();
    }

    /** Pure: what is on, the one chosen or from the board's competition (its name) and whether F1 is on it. */
    static String whatFor(String chosen, String compName, boolean f1) {
        if (chosen != null && !chosen.isEmpty()) return chosen;
        if (f1) return "f1";
        String n = compName == null ? "" : compName.toLowerCase(java.util.Locale.ROOT);
        return n.contains("premier league") && !n.contains("scottish") ? "premier league" : "football";
    }

    /** The family's name alone on the logo's cover (WHITEBROOK ROAD), or with SPORTS (as it was). */
    static boolean logoNameOnly(Context c) {
        return prefs(c).getBoolean("name_only", false);
    }

    static void setLogoNameOnly(Context c, boolean on) {
        prefs(c).edit().putBoolean("name_only", on).apply();
    }

    /** See-through: Whitebrook Road Sports and the styles over the picture itself, the channel's logo filled in (LogoShape). */
    static boolean logoSeeThrough(Context c) {
        return prefs(c).getBoolean("see_through", false);
    }

    static void setLogoSeeThrough(Context c, boolean on) {
        prefs(c).edit().putBoolean("see_through", on).apply();
    }

    /** Which of the 54 Whitebrook Road styles the cover shows in that look. */
    static int logoStyle(Context c) {
        return BrandStyles.clamp(prefs(c).getInt("brand_style", 0));
    }

    static void setLogoStyle(Context c, int n) {
        prefs(c).edit().putInt("brand_style", BrandStyles.clamp(n)).apply();
    }

    /** The line-ups on screen (out of the board, before kick-off): on unless switched off. */
    /** Back over the player: the line-ups closed if they are out (true), so the press goes no further. */
    boolean closeLineups() {
        if (lineupsIntro != null) {
            introGone(lineupsIntro, true);
            return true;
        }
        if (lineupsPop != null) {
            popGone(lineupsPop, true, true);
            return true;
        }
        if (!lineups.isOut()) return false;
        lineups.close();
        return true;
    }

    static boolean lineupsOn(Context c) {
        return prefs(c).getBoolean("lineups", true);
    }

    static void setLineupsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("lineups", on).apply();
    }

    /** FotMob's figures added to the stats (expected goals, big chances, ratings, momentum) and its players' pictures. */
    public static boolean fotmobOn(Context c) {
        return prefs(c).getBoolean("fotmob", true);
    }

    static void setFotmobOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("fotmob", on).apply();
    }

    /** Each substitution slides out beside the board, with the picture of who comes on. */
    static boolean subsOn(Context c) {
        return prefs(c).getBoolean("subs", true);
    }

    static void setSubsOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("subs", on).apply();
    }

    /** LIVE along the logo cover's foot while the game is live (on unless switched off). */
    static boolean logoLive(Context c) {
        return prefs(c).getBoolean("logo_live", true);
    }

    static void setLogoLive(Context c, boolean on) {
        prefs(c).edit().putBoolean("logo_live", on).apply();
    }

    /** The competition's logo beside the logo cover's look (on unless switched off). */
    static boolean logoComp(Context c) {
        return prefs(c).getBoolean("logo_comp", true);
    }

    static void setLogoComp(Context c, boolean on) {
        prefs(c).edit().putBoolean("logo_comp", on).apply();
    }

    /** The picture tag on the logo's cover: Auto (from the channel's name), none, or one set (HD, UHD, 4K, with HDR or not). */
    static ChannelMark.Tag logoTag(Context c) {
        return ChannelMark.Tag.of(prefs(c).getString("logo_tag", ""));
    }

    static void setLogoTag(Context c, ChannelMark.Tag t) {
        prefs(c).edit().putString("logo_tag", t.name()).apply();
    }

    /** The mark over the channel's logo as it was before it was switched off. */
    static LogoCover.Look lastLogo(Context c) {
        LogoCover.Look l = LogoCover.Look.of(prefs(c).getString("logo_last", "BADGE"));
        return l == LogoCover.Look.OFF ? LogoCover.Look.BADGE : l;
    }

    /**
     * The scoreboard itself over the picture (Move and resize's switch): off, it is hidden while its clock and score
     * still run and the mark over the logo stays as it is.
     */
    static boolean boardShown(Context c) { return prefs(c).getBoolean("board_shown", true); }

    static void setBoardShown(Context c, boolean v) { prefs(c).edit().putBoolean("board_shown", v).apply(); }

    /** Whether the board reads the channel's own scoreboard to keep its time and score (on until switched off). */
    static boolean reads(Context c) { return prefs(c).getBoolean("read", true); }

    static void setReads(Context c, boolean v) { prefs(c).edit().putBoolean("read", v).apply(); }

    /**
     * The ad-break screen: when the channel goes to its adverts around a game (its logo gone: the build-up, half time,
     * after the game), the widgets, the line-ups and the fans' posts over the adverts (AdBreakView), the channel playing
     * on; at half time its half-time widgets too (the quiz, fun facts, prayer times). On until switched off.
     */
    static boolean adBreak(Context c) { return prefs(c).getBoolean("ad_break", true); }

    static void setAdBreak(Context c, boolean v) { prefs(c).edit().putBoolean("ad_break", v).apply(); }

    /** Your logo over the channel's popping out while the channel's is gone (its adverts) and back with it: on unless off. */
    static boolean logoAway(Context c) { return prefs(c).getBoolean("logo_away", true); }

    /** The board away in the channel's replays (its own scoreboard gone), back for live play: on unless switched off. */
    static boolean awayInReplays(Context c) { return prefs(c).getBoolean("replays_away", true); }

    static void setAwayInReplays(Context c, boolean v) { prefs(c).edit().putBoolean("replays_away", v).apply(); }

    /** What grows out of the channel's own scoreboard covered where it is, in the board's look: on unless switched off. */
    static boolean coverPopOuts(Context c) { return prefs(c).getBoolean("pop_outs", true); }

    static void setCoverPopOuts(Context c, boolean v) { prefs(c).edit().putBoolean("pop_outs", v).apply(); }

    static void setLogoAway(Context c, boolean v) { prefs(c).edit().putBoolean("logo_away", v).apply(); }

    /** The minutes added stay out beside the board until the half is over (over the channel's own): on unless switched off. */
    static boolean addedStays(Context c) { return prefs(c).getBoolean("added_stays", true); }

    static void setAddedStays(Context c, boolean v) { prefs(c).edit().putBoolean("added_stays", v).apply(); }

    /**
     * Notifications (PopUps): out of the board as always (OUT, the default) or up on the screen as a card of their own
     * (SCREEN); every kind the same way. Synced with Homefield TV and the other phones as board.notify.
     */
    static String notifyMode(Context c) {
        return com.gathin.broadcast.PopUps.mode(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_MODE, null));
    }

    static void setNotifyMode(Context c, String mode) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_MODE, com.gathin.broadcast.PopUps.mode(mode)).apply();
    }

    /** Where a pop-up on screen goes with the board at the top (true) or at the bottom: each kept apart (board.notify.top, .bottom). */
    static String notifyPlace(Context c, boolean boardTop) {
        String key = boardTop ? com.gathin.broadcast.PopUps.KEY_TOP : com.gathin.broadcast.PopUps.KEY_BOTTOM;
        return com.gathin.broadcast.PopUps.place(prefs(c).getString(key, null), boardTop);
    }

    static void setNotifyPlace(Context c, boolean boardTop, String place) {
        String key = boardTop ? com.gathin.broadcast.PopUps.KEY_TOP : com.gathin.broadcast.PopUps.KEY_BOTTOM;
        prefs(c).edit().putString(key, com.gathin.broadcast.PopUps.place(place, boardTop)).apply();
    }

    /** How big a pop-up on screen is against the board's own strip (PopUps.SIZES; 1.5x unless chosen), synced as board.notify.size. */
    static String notifySize(Context c) {
        return com.gathin.broadcast.PopUps.size(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_SIZE, null));
    }

    static void setNotifySize(Context c, String size) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_SIZE, com.gathin.broadcast.PopUps.size(size)).apply();
    }

    /** The look of a pop-up on screen (PopUps.LOOKS: the broadcast pop-ups unless the board's own style is chosen), synced as board.notify.look. */
    static String notifyLook(Context c) {
        return com.gathin.broadcast.PopUps.look(prefs(c).getString(com.gathin.broadcast.PopUps.KEY_LOOK, null));
    }

    static void setNotifyLook(Context c, String look) {
        prefs(c).edit().putString(com.gathin.broadcast.PopUps.KEY_LOOK, com.gathin.broadcast.PopUps.look(look)).apply();
    }

    /** The match card before kick-off, at half time and at full time, then the stats (MatchCard; synced as board.matchcard): on unless off. */
    static boolean matchCardOn(Context c) {
        return prefs(c).getBoolean(com.gathin.broadcast.MatchCard.KEY, true);
    }

    static void setMatchCardOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(com.gathin.broadcast.MatchCard.KEY, on).apply();
    }

    /**
     * Stride's "Sponsored by" strap under the alerts (the family's made-up sponsor): off unless switched on (taken off at
     * the family's ask in 4.98, under a new key so it is off whatever the old one held).
     */
    static boolean sponsored(Context c) { return prefs(c).getBoolean("sponsor_on", false); }

    static void setSponsored(Context c, boolean v) { prefs(c).edit().putBoolean("sponsor_on", v).apply(); }

    /** The shot map beside the board at half time and full time: on unless switched off. */
    static boolean shotMap(Context c) { return prefs(c).getBoolean("shot_map", true); }

    static void setShotMap(Context c, boolean v) { prefs(c).edit().putBoolean("shot_map", v).apply(); }

    /** The referee's name and country beside the board at kick-off: on unless switched off. */
    static boolean referee(Context c) { return prefs(c).getBoolean("referee", true); }

    static void setReferee(Context c, boolean v) { prefs(c).edit().putBoolean("referee", v).apply(); }

    /** The penalty card: a penalty given in the game, out of the board until its kick (on unless switched off). */
    static boolean penaltyCard(Context c) { return prefs(c).getBoolean("penalty_card", true); }

    static void setPenaltyCard(Context c, boolean v) { prefs(c).edit().putBoolean("penalty_card", v).apply(); }

    /** VAR explained: the check out of the board, then its decision with a WHY under it: on unless switched off. */
    static boolean varExplained(Context c) { return prefs(c).getBoolean("var_explained", true); }

    static void setVarExplained(Context c, boolean v) { prefs(c).edit().putBoolean("var_explained", v).apply(); }

    /** How far behind the other apps' pictures run (their streams' delay), in seconds. */
    static int otherDelay(Context c) { return prefs(c).getInt("other_delay", 0); }

    static void setOtherDelay(Context c, int s) { prefs(c).edit().putInt("other_delay", LiveAlerts.clamp(s)).apply(); }

    /** A penalty shootout's kicks under the board. */
    static boolean pensOn(Context c) { return prefs(c).getBoolean("pens", true); }

    static void setPensOn(Context c, boolean v) { prefs(c).edit().putBoolean("pens", v).apply(); }

    /** The milestones on the pop-outs: a goal's place in the season, a yellow card's ban. */
    static boolean milestonesOn(Context c) { return prefs(c).getBoolean("milestones", true); }

    /** Player in focus (Spotlight), cards and bans (Bans), the aggregate bar (TwoLegs): each on unless switched off. */
    static boolean spotlightOn(Context c) { return prefs(c).getBoolean(com.gathin.broadcast.Spotlight.KEY, true); }

    static void setSpotlightOn(Context c, boolean on) { prefs(c).edit().putBoolean(com.gathin.broadcast.Spotlight.KEY, on).apply(); }

    static boolean bansOn(Context c) { return prefs(c).getBoolean(com.gathin.broadcast.Bans.KEY, true); }

    static void setBansOn(Context c, boolean on) { prefs(c).edit().putBoolean(com.gathin.broadcast.Bans.KEY, on).apply(); }

    static boolean aggregateOn(Context c) { return prefs(c).getBoolean(com.gathin.broadcast.TwoLegs.KEY, true); }

    static void setAggregateOn(Context c, boolean on) { prefs(c).edit().putBoolean(com.gathin.broadcast.TwoLegs.KEY, on).apply(); }

    static void setMilestonesOn(Context c, boolean v) { prefs(c).edit().putBoolean("milestones", v).apply(); }

    /** One of the board's stats (BoardLab.KEYS, by its key, as the TV's) shown: on unless switched off ("": no switch). */
    static boolean statOn(Context c, String key) {
        return key == null || key.isEmpty() || prefs(c).getBoolean("stat_" + key, true);
    }

    /** The stats beside the scoreboard at all (a few times a game, each group under its own switch): on unless switched off. */
    static boolean statsSideOn(Context c) {
        return prefs(c).getBoolean("stats_side", true);
    }

    /**
     * The card reveal before a moment's stats (FixturePosters): the fixture poster (the default) or the classic card (the
     * stats at once). Homefield TV's "Card reveal" sets it too (board.card_reveal).
     */
    static String cardReveal(Context c) {
        android.content.SharedPreferences p = prefs(c);
        // once: the fixture poster back as the choice for every moment (the owner asked for it as the default everywhere)
        if (!p.getBoolean("card_reveal_poster_once", false)) {
            p.edit().putString(com.gathin.broadcast.FixturePosters.KEY, com.gathin.broadcast.FixturePosters.POSTER)
                    .putBoolean("card_reveal_poster_once", true).apply();
        }
        return com.gathin.broadcast.FixturePosters.of(p.getString(com.gathin.broadcast.FixturePosters.KEY, null));
    }

    static void setCardReveal(Context c, String mode) {
        prefs(c).edit().putString(com.gathin.broadcast.FixturePosters.KEY, com.gathin.broadcast.FixturePosters.of(mode)).apply();
    }

    static void setStatsSideOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("stats_side", on).apply();
    }

    static void setStatOn(Context c, String key, boolean on) { prefs(c).edit().putBoolean("stat_" + key, on).apply(); }

    /** Pure: the switch group an alert's kind is under. */
    static String group(String kind) {
        String g = Kinds.group(kind);
        return Kinds.SPORT.equals(g) ? SPORT : Kinds.NEWS.equals(g) ? NEWS : FOOTBALL;
    }

    /** Whether a channel's name says F1. */
    static boolean f1Channel(Channel ch) {
        return ch != null && ch.name != null && F1_CHANNEL.matcher(ch.name).find();
    }

    // ---- the parts ----------------------------------------------------------------------------------------------

    private final Context c;
    private final Source src;
    private final Handler h = new Handler(Looper.getMainLooper());
    /**
     * The scoreboard and, beside it in line with it, what slides out of it (the stats, an alert) and the line-ups' card;
     * the board drawn over their tucked ends. The host places it at the board's place less (boardDx(), boardDy()).
     */
    final FrameLayout view;
    final OverlayBug bug;
    /** The alert sliding out beside it, in its look. */
    final BoardDrop strip;
    /**
     * The alert as a pop-up on screen (PopUps), in the board's look: in the player's layout, not beside the board (the host
     * adds it just over the board's view and says where the picture is: frame). Not added: out of the board always.
     */
    final BoardDrop pop;
    /** The one the alerts come out of now: strip, or pop (chosen as each comes out, never while one is). */
    private BoardDrop cur;
    /** The picture's place in the player's layout and the board's there, px (frame); 0 wide: not said yet. */
    private int frameX, frameY, frameW, frameH, boardX, boardY;
    /** The game's stats beside it, a few times a game. */
    final BoardStats stats;
    /**
     * The same stats as a pop-up on screen, where the notifications go (PopUps), when they are set to pop up on screen:
     * in the player's layout beside pop (the host adds it just over the board's view). Not added: beside the board always.
     */
    final BoardStats statsPop;
    /** The match card's view (MatchCard), on the host's root over the picture; the card due, drawn ready off the main thread. */
    final com.gathin.broadcast.MatchCardView cardView;
    private String cardDue, cardGame;
    private int[] cardScore;
    private long cardAt;
    private boolean cardMaking;
    private com.gathin.broadcast.MatchCard.Frames cardFrames;
    private final java.util.Set<String> cardsShown = new java.util.HashSet<>();
    /** The story cards over the picture (BoardStories), added to the root by the host after the stats' pop-up. */
    final BoardStories stories;
    /** Coming up: the games on the family's channels, in the match's build-up and after it (BoardComingUp), on the host's root. */
    final BoardComingUp comingUp;
    /**
     * The fixture poster before a moment's stats, the whole picture (FixturePosterView), on the host's root over Coming
     * up; not added (the board over other apps): the classic card always.
     */
    final com.gathin.broadcast.FixturePosterView poster;
    /** The poster made ahead (off the main thread) and taken at the moment; the one playing, let go once it has gone. */
    private final com.gathin.broadcast.FixturePosters.Run posters;
    private com.gathin.broadcast.FixturePoster posterPlaying;
    /** The poster taken at the match card's moment, waiting to go up in its place (cardsNow). */
    private com.gathin.broadcast.FixturePoster cardPoster;
    private long posterTickAt;
    /** The line-ups, as the TV's card, beside it. */
    final BoardLineups lineups;
    /** Under it: a penalty shootout's kicks while one is on. */
    final BoardUnder under;
    /** Before kick-off: the countdown on the board and the facts' strip under it (PreKickBoard). */
    final PreKickBoard preKick;
    /** Player in focus, cards and bans, the aggregate bar (BoardExtras: MatchExtras), in the player's layout (ScoreOverlay). */
    /** The frame and the board as the extras are placed by: kept, not made each tick. */
    private final int[] extrasFrame = new int[4], extrasBoard = new int[4];
    final BoardExtras extras;
    /** The added time put up in each half (minutes; -1 until it is), for the game read. */
    private int[] addedUp = {-1, -1, -1, -1};
    private String statsFor = "";
    private long statsReadAt, goalShownAt;
    private boolean statsReading;
    /** The stats moments shown, "game|moment": each once a game. */
    private final Set<String> statsShown = new java.util.HashSet<>();
    /** The goals captioned (their keys): each once, by its alert or by the board itself. */
    private final Set<String> captioned = new java.util.HashSet<>();
    /** Full time: the game it showed for, and since when. */
    private String ftFor = "";
    /** Half time as the screen shows it: for which game, since when. */
    private String htFor = "";
    private long htAt;
    private long ftAt;
    /** The minute the board's clock shows (-1: none), for how often the summary is read. */
    private int boardMinute = -1;
    /** The board's clock in seconds into the game (in step with the picture; -1 none): a substitution waits for its minute. */
    private int boardSecs = -1;
    /** The game as last read, to read its summary again at once when the channel shows a substitution. */
    private Game lastGot;
    /** Until when the channel has just shown a substitution (its graphic): the data read often, one found out at once. */
    private long subsSeenUntil;
    private final Runnable subsLook = this::subsLook;
    private final OnScreen screen = new OnScreen();
    /** F1 reads as they came: {when, session}. */
    private final ArrayDeque<Object[]> f1Reads = new ArrayDeque<>();
    private final BreakingNews news = BreakingNews.shared();
    private final ArrayDeque<Drop> drops = new ArrayDeque<>();
    private final Map<String, String> f1Teams = new HashMap<>();
    private boolean running, dropping, channelGame;
    /** Something new on it (a goal shown, an alert dropped): the burn-in guard brightens it again. */
    Runnable changed;
    private int mode;
    private static final int NONE = 0, FOOTBALL_MODE = 1, F1_MODE = 2;
    private String crestsFor = "";
    private int lastHome = -1, lastAway = -1;
    private String lastId = "";
    /**
     * Where the board stands in view (from its left, and the room above it for a scorer standing up); what slides out:
     * on the board's left or right, its widest, how far it tucks under the board, the gap beside a pill.
     */
    private int boardAt, head, sideMax, tuck, sideGap;
    private boolean sideLeft;
    /** The room round the board as the host last said, in pixels: to its left, right, above and below. */
    private int roomLeft, roomRight = 100_000, roomAbove, roomBelow = 100_000;

    /** One alert's drop. */
    static final class Drop {
        String chip = "", title = "", line = "", line2 = "";
        int colour;
        /** The game's clubs' colours (0 when it is no game's), and the side it is about: 1 home, 2 away, 0 both or neither. */
        int homeColour, awayColour, side;
        /** Both starting elevens, the home side's in line and the away side's in line2, each led by its club and shape. */
        boolean lineups;
        /** A panel saying the quick line after a card or a substitution: a quick pop-up for its sound, not a detailed one. */
        boolean quick;
        /** The board's own game: the board beside it already shows the clubs and the score. */
        boolean own;
        /** The goal it captions (its key), to caption each goal once; null for the rest. */
        String key;
        /** A goal's caption: which of its side's goals it is (its after-goal pop-up's, Moments.restartKey); 0 for the rest. */
        int goalN;
        /** The scorer's (or the player's) photo, head and shoulders; both clubs' crests; each may be null. */
        Bitmap photo, homeCrest, awayCrest;
        /** Another game's competition's logo (null: not in, or the board's own game). */
        Bitmap compLogo;
        Events.Alert alert;
        /** A substitution (or several at once): its OFF page, then its ON page, each player with picture and name. */
        SubsPage.Subs subs;
        /**
         * A card's place among its side's cards of its colour, or a substitution's count of its side's changes, as the
         * data had them up to it (the quick line after it, SideStats.afterCard and afterSubs); 0: not known.
         */
        int nth;
        /** The minutes added (an ADDED TIME alert): a big +N counting up to them as it comes out, MINUTES ADDED by it. */
        int addedMins;
        /** A milestone's tag at the end of its words ("3rd of the season", "One more and he's banned"), its kind (BoardDrop.TAG_*). */
        String tag = "";
        int tagKind;
        /** Its milestone, looked up off the main thread before it comes out: {tag, kind}, or null for none. */
        java.util.concurrent.Callable<Object[]> milestone;
        /** VAR explained: a check under way (its title, three dots beating beside it), out until its decision. */
        boolean varCheck;
        /** VAR explained: the decision's WHY, folding down under it (null for any other alert). */
        VarExplained.Why why;
        /** VAR explained: the game it is about. */
        String gameId;
        /** The penalty card: out until its kick is in (PENALTY_MAX_MS at most), turning over to each of turns in order. */
        boolean penalty;
        Drop[] turns;
        /** For the lower third on screen (LowerThird): who made a goal (the summary's), and his photo; "" and null when not known. */
        String assist = "";
        Bitmap assistPhoto;
        /**
         * The board's own goal or full time standing on its own (a pop-up on screen, no board beside it to say the clubs
         * and the score): the score it says between both crests, as another game's does (null: as it is).
         */
        String alone;
        /**
         * A panel of its own in the broadcast look (BroadcastPop: the stats, the match card's stats after it), popping up
         * on screen whatever it says; null: an alert as above.
         */
        com.gathin.broadcast.BroadcastPop.Spec panel;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            if (!running) return;
            long now = System.currentTimeMillis();
            // Out of the way of a page over the picture (the line-ups, an intro, the strap): back by itself as soon as no
            // page is up, even one that went without saying so (PlayerIntro).
            if (view.getAlpha() < 1f && !pageUp.getAsBoolean()) {
                view.setAlpha(1f);
                com.gathin.broadcast.BoardLog.show(c, "a page over the picture went: the board back by itself");
            }
            draw(now);
            varTick(now);
            stories.tick(now);
            comingUp.tick(now);
            if (now - posterTickAt >= 1_000L || now < posterTickAt) {
                posterTickAt = now;
                posterTick(now);
            }
            // A pop-up on screen goes with the board's layer (the small window, the picture's own pop-ups over it).
            if (cur == pop && pop.isOut() && (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f)) hideDrop();
            h.postDelayed(this, 250);
        }
    };

    /** VAR explained's WHY under a decision. */
    private final VarWhy why;
    /**
     * The VAR check out of the board (VarCheck): since when, for which game, whether the game has gone on past it (the
     * commentary's next line, FotMob's flag gone, another event of the game), and whether it came from FotMob's flag.
     */
    private long varOutAt;
    private String varOutGame;
    private boolean varMoved, varFlag;
    private final Runnable read = this::read;
    private final Runnable hide = this::hideDrop;
    private final Runnable nextDrop = this::next;

    ScoreBoard(Context ctx, Source src) {
        this.c = ctx;
        this.src = src;
        float d = ctx.getResources().getDisplayMetrics().density;
        view = new FrameLayout(ctx);
        view.setClipChildren(false);
        // What slides out first, the board over it: their near ends tuck under the board.
        stats = new BoardStats(ctx);
        view.addView(stats, new FrameLayout.LayoutParams(Math.round(260 * d), Math.round(30 * d)));
        strip = new BoardDrop(ctx);
        strip.setOnClickListener(v -> {
            Drop now = strip.drop();
            hideDrop();
            if (now != null && now.alert != null) src.alertTapped(now.alert);
        });
        view.addView(strip, new FrameLayout.LayoutParams(Math.round(280 * d), Math.round(30 * d)));
        pop = new BoardDrop(ctx);
        pop.notes = notes;
        pop.setLayoutParams(new FrameLayout.LayoutParams(Math.round(280 * d), Math.round(30 * d), android.view.Gravity.TOP | android.view.Gravity.START));
        pop.setOnClickListener(v -> {
            Drop now = pop.drop();
            hideDrop();
            if (now != null && now.alert != null) src.alertTapped(now.alert);
        });
        statsPop = new BoardStats(ctx);
        cardView = new com.gathin.broadcast.MatchCardView(ctx);
        statsPop.setLayoutParams(new FrameLayout.LayoutParams(Math.round(260 * d), Math.round(30 * d), android.view.Gravity.TOP | android.view.Gravity.START));
        cur = strip;
        // VAR explained's WHY, folding down under a decision beside the board.
        why = new VarWhy(ctx);
        view.addView(why, new FrameLayout.LayoutParams(Math.round(280 * d), Math.round(60 * d)));
        lineups = new BoardLineups(ctx);
        view.addView(lineups, new FrameLayout.LayoutParams(Math.round(300 * d), Math.round(100 * d)));
        // Under the board, its top tucked under the board's foot.
        under = new BoardUnder(ctx);
        view.addView(under, new FrameLayout.LayoutParams(Math.round(200 * d), Math.round(20 * d)));
        // Before kick-off, under the board: the facts' strip, a tap on its LINE-UPS IN tab opening the line-ups.
        preKick = new PreKickBoard(ctx);
        preKick.strip.setOnClickListener(v -> preKickTapped());
        view.addView(preKick.strip, new FrameLayout.LayoutParams(Math.round(200 * d), Math.round(16 * d)));
        extras = new BoardExtras(ctx);
        for (View v : extras.x.views()) v.setLayoutParams(new FrameLayout.LayoutParams(1, 1, android.view.Gravity.TOP | android.view.Gravity.START));
        bug = new OverlayBug(ctx);
        dress(bug, ctx);
        bug.setVisibility(View.GONE);
        bug.setOnClickListener(v -> src.tapped());
        bug.setOnLongClickListener(v -> {
            src.held();
            return true;
        });
        view.addView(bug, new FrameLayout.LayoutParams(-2, Math.round(30 * d)));
        // The story cards (a goal's "How it happened", the live table, the full-time summary): on the host's root.
        stories = new BoardStories(ctx, storiesHost());
        comingUp = new BoardComingUp(ctx, comingUpHost());
        poster = new com.gathin.broadcast.FixturePosterView(ctx);
        posters = new com.gathin.broadcast.FixturePosters.Run(ctx);
    }

    // ---- where it stands, and the room round it -------------------------------------------------------------------

    /**
     * The room round the board where it stands, in pixels (to its left, right, above and below: the host's own edges,
     * short of the logo's mark where it is level with the board): what slides out goes beside it on the side with room
     * (its right, else its left when there's more room there), its scorer standing up into the room above it. The host
     * then places view at the board's place less (boardDx(), boardDy()).
     */
    void room(int left, int right, int above, int below) {
        roomLeft = Math.max(0, left);
        roomRight = Math.max(0, right);
        roomAbove = Math.max(0, above);
        roomBelow = Math.max(0, below);
        layoutSide();
    }

    /** The board's own height inside, in pixels (its 3D kits' frames are made a little taller). */
    private int kitInner() {
        android.view.ViewGroup.LayoutParams lp = bug.getLayoutParams();
        int h = bug.getHeight() > 0 ? bug.getHeight() : lp != null ? lp.height : 0;
        return Math.max(1, h);
    }

    /** How far the board stands from view's left and top. */
    int boardDx() {
        return boardAt;
    }

    int boardDy() {
        return head;
    }

    /** The board's height in pixels. */
    private int boardH() {
        ViewGroup.LayoutParams lp = bug.getLayoutParams();
        if (lp != null && lp.height > 0) return lp.height;
        return bug.getHeight() > 0 ? bug.getHeight() : Math.round(30 * c.getResources().getDisplayMetrics().density);
    }

    /** Its width, as drawn or as its words need. */
    private int boardW() {
        ViewGroup.LayoutParams lp = bug.getLayoutParams();
        if (lp != null && lp.width > 0) return lp.width;
        return bug.getWidth() > 0 ? bug.getWidth() : bug.natural(boardH());
    }

    /** What the strips' words are sized from: the board's height as set (Stacked and Card are drawn taller). */
    private float unit() {
        // (Tiles: its tiles' row, the board's height less the room kept for the tab under them)
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) return boardH() / com.gathin.broadcast.TilesBoard.TALL;
        return boardH() / Math.max(1f, bug.tall());
    }

    /** Pure: which side what slides out goes: its left only when there's little on its right and more on its left. */
    static boolean outLeft(int roomLeft, int roomRight, float unit) {
        return roomRight < unit * 6 && roomLeft > roomRight;
    }

    private void layoutSide() {
        int bh = boardH();
        float unit = unit();
        OverlayBug.StripLook look = bug.stripLook();
        float dp = c.getResources().getDisplayMetrics().density;
        tuck = look.apart ? 0 : Math.round(Math.min(8 * dp, bh * look.round)) + 1;
        sideGap = look.apart ? Math.round(3 * dp) : 0;
        // Tiles: the pop-out runs on under the tile, no gap, as high as the middle panel
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
            tuck = Math.round(com.gathin.broadcast.TilesBoard.join(unit).plug);
            sideGap = 0;
        }
        sideLeft = outLeft(roomLeft, roomRight, unit);
        int room = Math.max(Math.round(unit * 3), Math.min(Math.round(unit * 15), sideLeft ? roomLeft : roomRight) - sideGap);
        // Tiles: a pop-out is no wider than about 45 % of the screen (its words shrink up to 15 %, then end with an ellipsis)
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) room = Math.min(room, Math.max(Math.round(unit * 3), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.45f)));
        sideMax = room + tuck;
        int at = sideLeft ? room + sideGap : 0, up = Math.min(Math.round(bh * 0.55f), roomAbove);
        if (at != boardAt || up != head) {
            boardAt = at;
            head = up;
        }
        FrameLayout.LayoutParams bl = (FrameLayout.LayoutParams) bug.getLayoutParams();
        if (bl.leftMargin != boardAt || bl.topMargin != head) {
            bl.leftMargin = boardAt;
            bl.topMargin = head;
            bug.setLayoutParams(bl);
        }
        if (stats.isOut()) beside(stats, stats.getLayoutParams().width, false);
        if (strip.isOut()) beside(strip, strip.getLayoutParams().width, strip.head > 0);
    }

    /**
     * How far what slides out tucks under the board, and the gap beside it: on its right with the added time in a tab
     * beside it, none and a little gap, so it starts after the tab; else as laid out.
     */
    private int nearTuck() {
        return tabOut() ? 0 : tuck;
    }

    private int nearGap() {
        return tabOut() ? Math.round(boardH() * 0.06f) : sideGap;
    }

    private boolean tabOut() {
        return !sideLeft && bug.tabIn(boardW(), boardH()) > 0;
    }

    /**
     * The alerts and stats beside the board: as high as the board, in line with it whatever size it is set to, their
     * words a little smaller than its own (TEXT of its height), and never longer than SHORT of its heights (longer words
     * run along instead).
     */
    static final float TEXT = 0.86f, SHORT = 8f;

    /** Pure: the longest a pop-out beside a board bh high may be, within room. */
    static int shortRoom(int bh, int room) {
        return Math.max(bh * 3, Math.min(room, Math.round(bh * SHORT)));
    }

    // ---- notifications up on the screen (PopUps) ---------------------------------------------------------------------

    /** The room over a pop-up's strip for a player's picture standing up out of it, a share of its height. */
    static final float POP_HEAD = 0.5f;
    /** A pop-up on screen is no wider than this share of the picture. */
    static final float POP_W = 0.6f;
    /** A pop-up on screen is out this long at least: in, then held (PopUps). */
    static final long POP_LEAST = com.gathin.broadcast.PopUps.IN_MS + com.gathin.broadcast.PopUps.HOLD_MS;

    /**
     * The host's word on where the picture is in the player's layout (x, y, w, h) and where the board stands there (its
     * left and top), px: what the pop-ups on screen are placed by.
     */
    void frame(int x, int y, int w, int h, int bx, int by) {
        frameX = x;
        frameY = y;
        frameW = w;
        frameH = h;
        boardX = bx;
        boardY = by;
        if (cur == pop && pop.isOut()) {
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) pop.getLayoutParams();
            onScreen(l.width, l.height, pop.head);
        }
        if (statsPop.isOut()) {
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) statsPop.getLayoutParams();
            statsOnScreen(l.width, l.height);
        }
    }

    /** Whether the notifications pop up on the screen now: chosen so, the host has a place for them, and said where the picture is. */
    boolean popsOnScreen() {
        return com.gathin.broadcast.PopUps.onScreen(notifyMode(c)) && pop.getParent() != null && frameW > 0 && frameH > 0
                && view.getVisibility() == View.VISIBLE && view.getAlpha() > 0f;
    }

    /** Whether the board stands in the top half of the picture (where the pop-ups go is chosen for each half). */
    boolean boardAtTop() {
        if (frameH <= 0) return true;
        return com.gathin.broadcast.PopUps.boardAtTop(boardY - frameY, boardH(), frameH);
    }

    /** A pop-up's strip's height: the board's (a Tiles board's middle panel's). */
    private int popHeight() {
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) return Math.max(1, Math.round(com.gathin.broadcast.TilesBoard.join(unit()).height));
        return boardH();
    }

    /** A pop-up being set to turn over from the one out in its place (a VAR check into its decision). */
    private boolean turningOver;

    /** How many times the board's strip a pop-up on screen is drawn (Pop-up size: the board's, 1.5x, 2x). */
    float popScale() {
        return com.gathin.broadcast.PopUps.scale(notifySize(c));
    }

    /** The widest a pop-up on screen may be. */
    private int popRoom() {
        int bh = boardH();
        return Math.max(bh * 3, Math.min(Math.round(frameW * POP_W), Math.round(unit() * 15)));
    }

    // ---- the lower third's words (LowerThird) --------------------------------------------------------------------------

    /** The board's game's summary as last read (its game's id), for the lower third: its events and both line-ups. */
    private String ltFor = "";
    private List<String[]> ltEvents = new ArrayList<>(), ltHomeRows = new ArrayList<>(), ltAwayRows = new ArrayList<>();
    /** Full time's scorers' photos as they came, by their names (the game's own, ltFacesFor). */
    private final Map<String, Bitmap> scorerFaces = new HashMap<>();
    private String ltFacesFor = "";

    /** What an alert says as the lower third reads it, about its game as the board has it. */
    private final BoardDrop.Notes notes = new BoardDrop.Notes() {
        @Override public com.gathin.broadcast.LowerThird.Note note(Drop d) {
            Game g = d.alert != null && d.alert.game != null ? d.alert.game : screen.game(System.currentTimeMillis());
            boolean rows = g != null && g.id != null && g.id.equals(ltFor);
            com.gathin.broadcast.LowerThird.Alert a = alertOf(d, rows ? ltHomeRows : null, rows ? ltAwayRows : null);
            // the board's own game's competition, for the broadcast look's colours
            if (a.compSlug.isEmpty() && a.compName.isEmpty() && g != null) {
                a.compSlug = g.slug == null ? "" : g.slug;
                a.compName = compName(g);
            }
            return com.gathin.broadcast.LowerThird.note(a, lowerThirdMatch(g));
        }

        @Override public com.gathin.broadcast.LowerThird.Skin skin() {
            return bug.lowerThirdSkin();
        }
    };

    /** Pure: an alert as the lower third reads it, with the line-ups (ESPN's rows) for its players' numbers and places. */
    static com.gathin.broadcast.LowerThird.Alert alertOf(Drop d, List<String[]> home, List<String[]> away) {
        com.gathin.broadcast.LowerThird.Alert a = new com.gathin.broadcast.LowerThird.Alert();
        a.chip = d.chip == null ? "" : d.chip;
        a.title = d.title == null ? "" : d.title;
        a.line = d.line == null ? "" : d.line;
        a.line2 = d.line2 == null ? "" : d.line2;
        a.tag = d.tag == null ? "" : d.tag;
        a.side = d.side;
        a.colour = d.colour == PLAIN ? 0 : d.colour;
        a.own = d.own;
        a.varCheck = d.varCheck;
        a.addedMins = d.addedMins;
        a.photo = d.photo;
        a.homeCrest = d.homeCrest;
        a.awayCrest = d.awayCrest;
        a.assist = d.assist == null ? "" : d.assist;
        a.assistPhoto = d.assistPhoto;
        // VAR's decision: its why after its line
        if (d.why != null && d.why.text != null && !d.why.text.isEmpty()) a.pages = new String[][]{{a.title, a.line}, {"Why", d.why.text}};
        if (d.subs != null) {
            a.on = d.subs.onFull.length > 0 ? d.subs.onFull : d.subs.on;
            a.off = d.subs.offFull.length > 0 ? d.subs.offFull : d.subs.off;
            a.onFaces = d.subs.onFaces;
            a.offFaces = d.subs.offFaces;
            a.subsMinute = d.subs.minute == null ? "" : d.subs.minute;
        }
        a.homeRows = home;
        a.awayRows = away;
        // another game's: its clubs, score, colours, crests and competition (the crests and logo as enrich got them)
        Game og = !d.own && d.alert != null ? d.alert.game : null;
        if (og != null) {
            a.other = com.gathin.broadcast.LowerThird.otherGame(og.homeName != null && !og.homeName.isEmpty() ? og.homeName : og.home,
                    og.awayName != null && !og.awayName.isEmpty() ? og.awayName : og.away, og.home, og.away, og.homeScore, og.awayScore,
                    null, null, d.homeColour & 0xFFFFFF, d.awayColour & 0xFFFFFF, null);
            a.other.homeCrest = d.homeCrest;
            a.other.awayCrest = d.awayCrest;
            a.compSlug = og.slug == null ? "" : og.slug;
            a.compName = og.leagueName != null && !og.leagueName.isEmpty() ? og.leagueName : og.league == null ? "" : og.league;
            a.compIcon = d.compLogo;
        }
        return a;
    }

    /** A game for the lower third: its clubs, its score, the kits and crests the board wears, the half's figures, its scorers. */
    private com.gathin.broadcast.LowerThird.Match lowerThirdMatch(Game g) {
        com.gathin.broadcast.LowerThird.Match m = new com.gathin.broadcast.LowerThird.Match();
        m.homeKit = bug.lineupsKit(true);
        m.awayKit = bug.lineupsKit(false);
        m.homeCrest = bug.homeCrest;
        m.awayCrest = bug.awayCrest;
        m.compIcon = bug.comp;
        m.stats = com.gathin.broadcast.LowerThird.statsLine(statsFor("ht", statsNow()));
        if (g == null) return m;
        m.homeName = g.homeName != null && !g.homeName.isEmpty() ? g.homeName : g.home == null ? "" : g.home;
        m.awayName = g.awayName != null && !g.awayName.isEmpty() ? g.awayName : g.away == null ? "" : g.away;
        m.homeCode = g.home == null ? "" : g.home;
        m.awayCode = g.away == null ? "" : g.away;
        m.home = g.homeScore;
        m.away = g.awayScore;
        m.scorers.addAll(com.gathin.broadcast.LowerThird.scorersOf(g.goals, g.id != null && g.id.equals(ltFacesFor) ? scorerFaces : null));
        return m;
    }

    /** Full time's scorers' photos (each by his name), off the main thread; d out once they have come, PHOTO_WAIT_MS at most. */
    private void scorerFaces(Drop d, Game g) {
        if (g.id != null && !g.id.equals(ltFacesFor)) {
            scorerFaces.clear();
            ltFacesFor = g.id;
        }
        List<String[]> want = new ArrayList<>();
        if (g.goals != null) for (String[] row : g.goals) {
            if (row != null && row.length > 3 && row[1] != null && !row[1].isEmpty() && !scorerFaces.containsKey(row[1])) want.add(row);
        }
        if (want.isEmpty()) {
            drop(d);
            return;
        }
        boolean[] done = {false};
        Runnable go = () -> {
            if (done[0]) return;
            done[0] = true;
            drop(d);
        };
        h.postDelayed(go, PHOTO_WAIT_MS);
        String home = g.homeName, away = g.awayName, id = g.id;
        App.io.execute(() -> {
            Map<String, Bitmap> got = new HashMap<>();
            for (String[] row : want) {
                try {
                    Bitmap b = PlayerPhotos.get(c, row[1], "away".equals(row[3]) ? away : home, null);
                    if (b != null) got.put(row[1], b);
                } catch (RuntimeException ignored) {
                    // his crest then
                }
            }
            App.main.post(() -> {
                if (id != null && id.equals(ltFacesFor)) scorerFaces.putAll(got);
                h.removeCallbacks(go);
                go.run();
            });
        });
    }

    /** The pop-up, w x hh (its strip at its foot, head over it), where the family put it for the board where it is: clear of it. */
    private void onScreen(int w, int hh, int popHead) {
        if (frameW <= 0 || frameH <= 0) return;
        boolean top = boardAtTop();
        String place = notifyPlace(c, top);
        int[] at = com.gathin.broadcast.PopUps.at(place, frameW, frameH, boardX - frameX, boardY - frameY, boardW(), boardH(), w, hh);
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) pop.getLayoutParams();
        // One turning over in place (a VAR check into its decision, taller with its explanation): its strip stays where it
        // was when there is room under it.
        int was = l.topMargin - frameY, my = Math.round(frameH * com.gathin.broadcast.PopUps.SAFE);
        if (turningOver && pop.isOut() && l.height > 0 && l.height < hh && was + hh <= frameH - my
                && !com.gathin.broadcast.PopUps.overlaps(at[0], was, w, hh, boardX - frameX, boardY - frameY, boardW(), boardH())) {
            at[1] = was;
        }
        pop.detach(true, com.gathin.broadcast.PopUps.slidesUp(at[1] + popHead, hh - popHead, frameH),
                com.gathin.tvhomephone.glass.Motion.reduced(c));
        pop.unfoldFrom(com.gathin.broadcast.PopUps.unfoldsFromRight(place, top, at[0], w, frameW));
        int left = frameX + at[0], topPx = frameY + at[1];
        if (l.width == w && l.height == hh && l.leftMargin == left && l.topMargin == topPx) return;
        l.width = w;
        l.height = hh;
        l.leftMargin = left;
        l.topMargin = topPx;
        pop.setLayoutParams(l);
    }

    /** Where the pop-up out now is in the player's layout (tests): empty when none is up. */
    android.graphics.Rect popAt() {
        android.graphics.Rect r = new android.graphics.Rect();
        if (cur != pop || !pop.isOut()) return r;
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) pop.getLayoutParams();
        r.set(l.leftMargin, l.topMargin, l.leftMargin + l.width, l.topMargin + l.height);
        return r;
    }

    /** The drop view out now (tests). */
    BoardDrop current() {
        return cur;
    }

    /** Tiles: how far a player's cut-out stands up above the pop-out (the room above the panel's top; see TilesBoard.standUp). */
    int tilesHead() {
        com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join(unit());
        return com.gathin.broadcast.TilesBoard.standUp(j.height, head + Math.round(j.top));
    }

    /** What slides out (the stats, an alert) w wide, as high as the board and in line with it, its near end tucked under it. */
    private void beside(View v, int w, boolean withHead) {
        int bh = boardH(), bw = boardW();
        boolean onBoard = boardUp();
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (onBoard && bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
            // Tiles: joined to the board, as high as the middle panel and in line with it, emerging from under the tile
            com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join(unit());
            int inset = Math.round(j.tileInset), at = sideLeft ? boardAt + inset : boardAt + bw - inset;
            int stripTop = head + Math.round(j.top), up = withHead ? tilesHead() : 0;
            int tl = sideLeft ? at + tuck - w : at - tuck, th = Math.round(j.height) + up, tt = stripTop - up;
            if (l.width == w && l.height == th && l.leftMargin == tl && l.topMargin == tt) return;
            l.width = w;
            l.height = th;
            l.leftMargin = tl;
            l.topMargin = tt;
            v.setLayoutParams(l);
            return;
        }
        int left = !onBoard ? boardAt : sideLeft ? boardAt + tuck - sideGap - w : boardAt + bw - nearTuck() + nearGap();
        int height = bh + (withHead ? head : 0) + (v == strip ? strip.strap : 0), top = withHead ? 0 : head;
        if (l.width == w && l.height == height && l.leftMargin == left && l.topMargin == top) return;
        l.width = w;
        l.height = height;
        l.leftMargin = left;
        l.topMargin = top;
        v.setLayoutParams(l);
    }

    private boolean live;

    /** Whether the board shows a game being played now (the logo's Broadcast mark says LIVE). */
    boolean live() {
        return live && bug.getVisibility() == View.VISIBLE;
    }

    /** Whether the board itself is up to come out of. */
    private boolean boardUp() {
        return bug.getVisibility() == View.VISIBLE && !bug.closing() && bug.getWidth() > 0;
    }

    void start() {
        dress(bug, c);
        if (running) return;
        running = true;
        LiveAlerts.addListener(this);
        h.post(read);
        h.post(tick);
    }

    void stop() {
        running = false;
        noteHide(src instanceof FloatService ? "the board over other apps stopped" : "the player stopped (left, or the screen off)");
        if (lastId != null && !lastId.isEmpty()) SHOWING.remove(lastId);
        testUntil = 0;
        addedUntil = 0;
        ScreenTime.clear(screen);
        LiveAlerts.removeListener(this);
        h.removeCallbacksAndMessages(null);
        drops.clear();
        standing = null;
        strip.gone();
        pop.gone();
        dropping = false;
        stats.gone();
        statsPop.gone();
        cardGone();
        lineupsGone();
        under.gone();
        yellowsWaiting.clear();
        held.clear();
        varHeld.clear();
        reds.clear();
        stories.gone();
        comingUp.gone();
        endPoster();
        posters.gone();
        PhoneKits.stop(src.kitRoot());
    }

    /** The small window: the board alone, no drops (they'd cover the picture). */
    void small(boolean on) {
        small = on;
        // The small window drops nothing: the alerts over other apps for its game are said as ever.
        if (on && lastId != null && !lastId.isEmpty()) SHOWING.remove(lastId);
        if (on) {
            drops.clear();
            h.removeCallbacks(hide);
            h.removeCallbacks(nextDrop);
            strip.gone();
            pop.gone();
            dropping = false;
            foldStats(null);
            lineupsGone();
            under.gone();
            stories.gone();
            comingUp.gone();
            endPoster();
            PhoneKits.stop(src.kitRoot());   // a goal's shirt would cover the small picture
        }
    }

    private boolean small;

    /** The channel or its game changed: everything read again at once. */
    void changed() {
        if (lastId != null && !lastId.isEmpty()) SHOWING.remove(lastId);
        noteHide("another channel or game");
        confirmedId = "";
        ScreenTime.clear(screen);
        screen.clear();
        f1Reads.clear();
        mode = NONE;
        lastId = "";
        bug.setVisibility(View.GONE);
        under.gone();
        yellowsWaiting.clear();
        held.clear();
        varHeld.clear();
        reds.clear();
        h.removeCallbacks(read);
        if (running) h.post(read);
    }

    /** The next of the followed games on now (a tap over other apps). */
    void cycle() {
        cycle = true;
        h.removeCallbacks(read);
        if (running) h.post(read);
    }

    private boolean cycle;

    /** Whether a football game is on the board (the channel's own or a followed club's). */
    boolean football() {
        return mode == FOOTBALL_MODE;
    }

    /** The competition on the board: its logo (null while read, or none) and its name, for the logo cover's Competition look. */
    private Bitmap compPic;
    private String compName = "";

    Bitmap compPic() {
        return compPic;
    }

    String compName() {
        return compName;
    }

    /** Whether a Formula 1 session is on the board (the channel looks' Matchday says GRAND PRIX). */
    boolean f1() {
        return mode == F1_MODE;
    }

    /**
     * The game on the board is the one the channel shows (its scoreboard read off the picture fits it): from now it is
     * shown as the channel shows it, with the channel's delay, until another game or channel.
     */
    void confirm() {
        confirmedId = lastId;
        channelGame = true;
        screen.behind(src.behindMs(true));
        if (src instanceof ScoreOverlay) ScreenTime.set(screen, lastId);
    }

    private String confirmedId = "";

    /** Something out of the board now (an alert, the stats, the line-ups, VAR's why, what is under it): the logo's extras wait. */
    boolean outNow() {
        return cur.isOut() || statsUp() || lineups.getVisibility() == View.VISIBLE || under.getVisibility() == View.VISIBLE
                || why.getVisibility() == View.VISIBLE;
    }

    // ---- for the score ticker, Up next and my team's colours (MatchExtras) ------------------------------------------------

    /**
     * Another game's goal alert: true when the score ticker took it (it flashes there, and is not dropped beside the board
     * as well); null or false: as ever.
     */
    java.util.function.Predicate<Events.Alert> tickerTakes;

    /** The football game on the board as the picture shows it (null: none). */
    Game shownGame() {
        return mode == FOOTBALL_MODE ? screen.game(System.currentTimeMillis()) : null;
    }

    /** The minute the board's clock shows (-1: none), and whether its full time is shown. */
    int minuteShown() {
        return boardMinute;
    }

    boolean fullTimeShown() {
        Game g = shownGame();
        return g != null && g.id != null && g.id.equals(ftFor);
    }

    /** A live match on the channel watched, as its picture has reached it (the channel's delay honoured). */
    boolean matchOnPicture() {
        return matchOn(channelGame(), shownGame());
    }

    /**
     * Pure: whether the channel's own game, as the picture has reached it, is being played: kick-off to full time, half
     * time, extra time and penalties too; none before or after, nor a game elsewhere.
     */
    static boolean matchOn(boolean channelGame, Game g) {
        return channelGame && g != null && g.state == Game.LIVE;
    }

    /** Whether the board's own game is the channel's (the picture's: in step with it). */
    boolean pictureGame() {
        return channelGame();
    }

    /** Whether it shows a scoreboard now (not only alerts). */
    boolean showing() {
        return bug.getVisibility() == View.VISIBLE;
    }

    /** Whether the board is the channel's own game (the one the picture shows: worth covering its scoreboard). */
    boolean channelGame() {
        return mode == FOOTBALL_MODE && channelGame;
    }

    OnScreen screen() {
        return screen;
    }

    /** The clubs' crests as the board has them {home, away} (either null), for the match centre. */
    android.graphics.Bitmap[] crests() {
        return new android.graphics.Bitmap[]{bug.homeCrest, bug.awayCrest};
    }

    /** The competition's logo as the board has it (null: none), for the match centre's table. */
    android.graphics.Bitmap compLogo() {
        return bug.comp;
    }

    /** The picture's delay changed (the alerts' chips): the board follows. */
    void behind() {
        screen.behind(src.behindMs(channelGame));
    }

    // ---- reading ---------------------------------------------------------------------------------------------------

    private void read() {
        h.removeCallbacks(read);
        if (!running) return;
        Channel ch = src.channel();
        Game own = src.game();
        boolean f1 = own == null && f1Channel(ch);
        boolean news = Kinds.on(c, "news") && this.news.due(System.currentTimeMillis());
        int px = Math.round(28 * c.getResources().getDisplayMetrics().density * 2);
        String had = crestsFor, was = lastId;
        boolean next = cycle;
        cycle = false;
        long readAt = System.currentTimeMillis();
        // Near the end of the game (MatchEnd: from 85:00, through the minutes added): a read no older than a few seconds.
        long fresh = screen.nearEnd(readAt) ? com.gathin.broadcast.MatchEnd.FAST_FRESH_MS : LiveGames.FRESH_MS;
        // A followed game the board shows, gone from the games on now (over): kept until its full time has been shown.
        Game finishing = keepFinishing(lastGot, was, ftFor, ftAt, readAt) ? lastGot : null;
        Game last = lastGot;
        App.io.execute(() -> {
            Game g = null;
            F1Live.Session s = null;
            boolean mine = false;
            try {
                if (own != null) {
                    // Not read again this time (ESPN not answering): the last read stands (notReadAgain).
                    Game again = LiveGames.again(own, fresh);
                    g = again != null ? again : notReadAgain(own, last);
                    mine = true;
                } else if (f1) {
                    s = F1Live.now();
                } else {
                    List<Game> followed = LiveGames.followed(c, fresh);
                    int at = -1;
                    for (int i = 0; i < followed.size(); i++) if (was.equals(followed.get(i).id)) at = i;
                    if (next && followed.size() > 1) g = followed.get((at + 1) % followed.size());
                    else if (at >= 0) g = followed.get(at);
                    else if (finishing != null && !next) {
                        // Over (no longer among the games on): read again so the board goes to full time, not away.
                        Game over = LiveGames.again(finishing, fresh);
                        g = over != null && over.state != Game.PRE ? over : !followed.isEmpty() ? followed.get(0) : null;
                    }
                    else if (!followed.isEmpty()) g = followed.get(0);
                    if (g == null && shows(c, SPORT)) s = F1Live.now();
                }
                if (s != null && f1Teams.isEmpty()) {
                    for (F1.Standing d : F1.drivers()) f1Teams.put(F1Live.code(d.family), d.teamId);
                }
            } catch (RuntimeException ignored) {
                // nothing this time
            }
            Bitmap[] crests = null;
            if (g != null && g.id != null && !g.id.equals(had)) {
                String light = com.gathin.tvhomephone.sports.Competitions.lightLogo(g.slug);
                crests = new Bitmap[]{LiveGames.picture(c, LiveGames.homeCrest(g), px), LiveGames.picture(c, LiveGames.awayCrest(g), px),
                        LiveGames.picture(c, com.gathin.tvhomephone.sports.Competitions.logo(g), px),
                        light == null ? null : LiveGames.picture(c, light, px)};
            }
            List<String[]> stories = news ? this.news.read(System.currentTimeMillis()) : null;
            Game got = g;
            F1Live.Session session = s;
            boolean channel = mine;
            Bitmap[] pics = crests;
            App.main.post(() -> {
                if (!running) return;
                long now = System.currentTimeMillis();
                if (got != null) {
                    // The channel's own game: its tile's, or a followed one its scoreboard was read showing.
                    boolean mineNow = channel || (got.id != null && got.id.equals(confirmedId));
                    channelGame = mineNow;
                    screen.behind(src.behindMs(mineNow));
                    // A new read only: the last one kept (not read again) is not added to the board's reads a second time.
                    if (got != last) screen.add(got, now);
                    lastGot = got;
                    readStats(got, now);
                    mode = FOOTBALL_MODE;
                    lastId = got.id == null ? "" : got.id;
                    // The player's board on the channel's own game: the tile and the small window read the same time.
                    if (src instanceof ScoreOverlay) {
                        if (mineNow) ScreenTime.set(screen, lastId);
                        else ScreenTime.clear(screen);
                    }
                    if (pics != null) {
                        crestsFor = lastId;
                        bug.crests(pics[0], pics[1], pics[2]);
                        compPic = pics[2];
                        if (pics.length > 3) bug.competitionLight(pics[3]);
                    }
                    compName = got.leagueName == null ? "" : got.leagueName;
                    // The game's competition: By competition draws its own look, and its logo with it; the retro looks name the clubs.
                    bug.competition(got.slug, got.leagueName != null && !got.leagueName.isEmpty() ? got.leagueName : got.league);
                    bug.names(got.homeName, got.awayName);
                    bug.clubNames(got.homeFull, got.homeName, got.awayFull, got.awayName);
                    bug.teams(got.homeId, got.awayId);
                    // the 3D kits: the look's two shirts made for the kits worn, a new goal's shirt made ahead of its moment
                    FrameLayout kitRoot = src.kitRoot();
                    if (style(c) == OverlayBug.Style.KITS) PhoneKits.board(c, got, bug, kitInner(), kitRoot);
                    PhoneKits.feed(c, got, kitRoot);
                    prefetchGoals(got);
                } else if (session != null) {
                    channelGame = false;
                    f1Reads.addLast(new Object[]{now, session});
                    while (f1Reads.size() > 40) f1Reads.removeFirst();
                    mode = F1_MODE;
                    compPic = null;
                    compName = "F1";
                } else if (own == null) {
                    mode = NONE;
                }
                // A breaking story: an alert like the rest (its notification, its pop-up, its drop here, once).
                if (stories != null) BreakingNews.post(c, stories);
                draw(now);
                // A shootout's kicks read more often, each in step with the picture.
                // Near the end (from 85:00, through the minutes added) every MatchEnd.FAST_POLL_MS: full time caught soon.
                h.postDelayed(read, got != null && inShootout(got) ? PENS_READ_MS : readEvery(got, screen.nearEnd(System.currentTimeMillis())));
            });
        });
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------

    private void draw(long now) {
        // Why the board is away when it is (BoardLog), set below as it is decided.
        String away = null;
        OverlayBug.Look l = null;
        Game shown = null;
        if (mode == FOOTBALL_MODE) {
            Game g = screen.game(now);
            if (g != null) {
                shown = g;
                // Its goals' set, half time's face and the shootout's place are the game's own (BoardFx.pick).
                bug.game(g.id);
                if (channelGame) src.shown(g, now - src.behindMs(true));
                l = look(g, screen.boardClock(now));
                // From the half's last minute, the added time put up beside the clock (the channel's own when it shows it).
                if (l.live) l.added = addedBox(period(g, l.clock), minuteOfClock(l.clock), addedNow(), l.added);
                // The minutes added, once known for this half: out beside the board once as an alert, then in its tab.
                if (l.live && !l.added.isEmpty()) addedOut(g, l.added, period(g, l.clock));
                keepAdded(g, l);
                // The minutes added standing out beside the board for the rest of the half (their panel says them): no tab
                // of the board's own meanwhile, the panel tucked under its end as the other pop-outs are.
                l.added = boardAdded(l.added, standing != null && g.id != null && g.id.equals(standingGame));
                // Another game on the board, half time, full time: nothing after a goal waits any more (LivePlay).
                if (g.id == null || !g.id.equals(lastShownId) || g.halftime || g.state != Game.LIVE) play.clear();
                else play.var(VarExplained.checking(g.id, now));
                // A goal as the screen shows it: that side lit, then its scorer captioned once live play is back.
                if (g.id != null && g.id.equals(lastShownId)) {
                    // The score changed on the board (a goal, or one ruled out): a VAR check out is over (VarCheck).
                    if (g.homeScore != lastHome || g.awayScore != lastAway) varOn(g.id);
                    int side = g.homeScore > lastHome && lastHome >= 0 ? 1 : g.awayScore > lastAway && lastAway >= 0 ? 2 : 0;
                    if (side > 0) {
                        play.goal(now);
                        labGoal(g, side, l.clock, lastHome, lastAway);
                        // drawn as the family chose (GoalLooks), the clubs' own animations found by ESPN's ids
                        bug.goalLook(goalLook(c));
                        bug.teams(g.homeId, g.awayId);
                        bug.goal(side);
                        com.gathin.broadcast.Sfx.goal(c, PlayerIntro.goalSound(c));
                        // the scorer's shirt out of the board and round to his name and number (its own switch)
                        PhoneKits.goal(c, g, side, bug, small ? null : src.kitRoot());
                        goalShownAt = now;
                        if (changed != null) changed.run();
                        caption(g, side);
                        if (channelGame) src.goalShown(g, side);
                        if (g.id.equals(lastId)) stories.goal(g, side, now);
                    }
                }
                lastShownId = g.id;
                lastHome = g.homeScore;
                lastAway = g.awayScore;
                boardMinute = minuteOfClock(l.clock);
                boardSecs = com.gathin.broadcast.SubsTiming.clockSeconds(l.clock);
                releaseYellows(g, l.clock);
                // Where the picture is (its clock the channel's own while it is read off it): what waits for it comes now.
                if (g.id != null && g.id.equals(lastId)) {
                    picture = picture(g, l.clock, now, channelGame && screen.reading(now), screen.behind());
                    storyGame = g;
                    if (lastGot != null && g.id.equals(lastGot.id) && lastGot.state != Game.PRE) {
                        picture.scoresHome = lastGot.homeScore;
                        picture.scoresAway = lastGot.awayScore;
                    }
                    held.release(g.id, picture);
                    varHeld.release(g.id, picture);
                    // each side's red cards beside its name, as far as the picture has shown them (RedCards)
                    int[] sentOff = reds.now(g.id, picture, now, g.reds);
                    l.homeReds = sentOff[0];
                    l.awayReds = sentOff[1];
                }
                // Full time on the screen: shown a little under a minute (its alert, its stats), then away.
                String id = g.id == null ? "" : g.id;
                if (g.state == Game.POST) {
                    if (!id.equals(ftFor)) {
                        ftFor = id;
                        ftAt = now;
                        if (changed != null) changed.run();
                    }
                    // Away only once the scores' latest read has it over too (or one source alone has said so a long
                    // while): the channel's "FT" read off a graphic, or FotMob ahead, never takes it off in play.
                    if (ftGone(now - ftAt, dropping || lineupsUp() || under.mode() == BoardUnder.PENS || bug.pensShown() || mapView != null)
                            && ftConfirmed(lastGot, id, now - ftAt)) {
                        l = null;
                        away = "full time (confirmed), shown its while";
                    }
                } else if (id.equals(ftFor)) {
                    ftFor = "";
                }
                // Half time on the screen: shown a little (its alert, the half's stats), then away until the second half
                // kicks off on the screen (the screen's own game, in step), whether it came by itself or was put up by hand.
                if (g.state != Game.POST && g.halftime) {
                    if (!id.equals(htFor)) {
                        htFor = id;
                        htAt = now;
                        if (changed != null) changed.run();
                    }
                    if (htGone(now - htAt, dropping || lineupsUp() || statsUp() || mapView != null)) {
                        l = null;
                        away = "half time (back for the second half)";
                    }
                } else if (id.equals(htFor)) {
                    htFor = "";
                }
            }
        } else if (mode == F1_MODE && !f1Reads.isEmpty()) {
            long at = now - src.behindMs(false);
            Object[] pick = f1Reads.peekFirst();
            for (Object[] r : f1Reads) if ((Long) r[0] <= at) pick = r;
            l = f1Look((F1Live.Session) pick[1], at);
        }
        if (l == null && preview) l = sample();
        // A test from the player's options with nothing on the board: its made-up game, until what it put out is back in.
        if (l == null && testing(now)) {
            l = look(testGame, null);
            if (testGame != null) bug.game(testGame.id);
        }
        if (l != null && !l.f1 && now < addedUntil) testAdded(l, now);
        // A replay on the channel (its own scoreboard gone, BugCover): away the same way, never in its own goal moment;
        // and never longer than a replay can be (REPLAY_MOST_MS): back by itself, until the channel's is seen again.
        if (replayAway && !replayCapped && replaySince > 0 && now - replaySince > REPLAY_MOST_MS) replayCapped = true;
        boolean replay = replayAway() && l != null && !l.f1 && bug.bandLeft(now) <= 0;
        // A moment's pop-up (PlayerIntro: the kick-off, the restart after a goal, the second half) the same: the board is
        // never on the picture with it. Away in a goal's replays with the restart's pop-up still to come, it stays away until
        // that has been and gone, so it never comes back only to go again; then in with its swish.
        boolean popup = l != null && !l.f1 && bug.bandLeft(now) <= 0 && com.gathin.broadcast.Moments.boardAwayForPopup(
                momentUp.getAsBoolean(), restartNext.getAsBoolean(), bug.getVisibility() != View.VISIBLE);
        if (popup) swishBack = true;
        if (l == null || hidden || replay || popup) {
            noteHide(hidden ? "hidden by hand" : replay ? "the channel's own scoreboard gone (a replay)"
                    : popup ? "a moment's pop-up (back once it has gone)" : away != null ? away
                    : mode == NONE ? "no game for this channel" : "nothing to show");
            // Away as a broadcaster's goes: what is out beside it back in, wiped back into its first block, closed to a line.
            under.away();
            preKick.strip.show(false);
            extras.x.tick(null);
            hideMap();
            if (bug.getVisibility() == View.VISIBLE && !bug.closing()) {
                foldStats(null);
                if (cur.isOut()) cur.fold(null);
                lineupsGone();
                bug.close(() -> bug.setVisibility(View.GONE));
            }
            return;
        }
        // Before kick-off: the countdown in the clock's place as the picture goes (PreKickBoard), its words alone each tick
        String preMode = PreKickBoard.mode(c);
        if (mode == FOOTBALL_MODE && shown != null) {
            boolean scoresOn = lastGot != null && shown.id != null && shown.id.equals(lastGot.id) && lastGot.state != Game.PRE;
            l = preKick.dress(shown, l, preMode, now, now - screen.behind(), scoresOn);
        }
        bug.set(l);
        live = l.live;
        noteShow(shown == null ? (l.f1 ? "F1" : "a made-up game") : "game " + shown.id + (shown.state == Game.PRE ? " before kick-off"
                : shown.state == Game.POST ? " FT" : shown.halftime ? " HT" : " live") + (channelGame ? "" : " (followed)"));
        if (!small && shown != null && shown.id != null && mode == FOOTBALL_MODE) SHOWING.put(shown.id, now);
        if (bug.getVisibility() != View.VISIBLE || bug.closing() || bug.stuck()) {
            boolean fresh = bug.getVisibility() != View.VISIBLE;
            // From nothing when it was away (a new channel, switched back on); from where it was if it was going.
            if (fresh) bug.shownAt(0f);
            bug.setVisibility(View.VISIBLE);
            bug.open();
            // back after a moment's pop-up: with the swish, as what slides out beside it comes
            if (fresh && swishBack) swishIn();
        }
        swishBack = false;
        stats.colours(l.homeColour, l.awayColour);
        statsPop.colours(l.homeColour, l.awayColour);
        mapHome = l.homeColour;
        mapAway = l.awayColour;
        if (mode == FOOTBALL_MODE && shown != null) {
            maybeStats(shown, now);
            labTick(shown, now);
            maybeShotMap(shown);
        }
        underNow(mode == FOOTBALL_MODE ? shown : null, l, now);
        preKickNow(shown, preMode, now);
        if (mode == FOOTBALL_MODE && shown != null) lineupsDue(shown, now - screen.behind());
        if (mode == FOOTBALL_MODE && shown != null) cardsNow(shown, now - screen.behind(), now);
        extrasNow(mode == FOOTBALL_MODE ? shown : null, l, now);
    }

    /**
     * Player in focus, cards and bans, the aggregate bar (BoardExtras): only on a full board in the player's layout, while
     * nothing of the board's own is out (an alert, a pop-up, the stats, the line-ups, the shootout, the map).
     */
    private void extrasNow(Game g, OverlayBug.Look l, long now) {
        boolean placed = extras.x.spot.getParent() != null && frameW > 0 && frameH > 0;
        if (g == null || l == null || l.f1 || small || preview || hidden || !placed) {
            extras.x.tick(null);
            return;
        }
        extras.game(c, g, bug);
        boolean shootout = inShootout(g) || under.mode() == BoardUnder.PENS || bug.pensShown();
        boolean busy = dropping || cur.isOut() || statsUp() || lineupsUp() || mapView != null || bug.closing() || bug.bandLeft(now) > 0
                || momentUp.getAsBoolean() || preKick.strip.getVisibility() == View.VISIBLE;
        extrasFrame[0] = frameX;
        extrasFrame[1] = frameY;
        extrasFrame[2] = frameW;
        extrasFrame[3] = frameH;
        extrasBoard[0] = boardX;
        extrasBoard[1] = boardY;
        extrasBoard[2] = boardW();
        extrasBoard[3] = boardH();
        extras.tick(c, now, picture, l, g, bug, boardUp(), busy, shootout, extrasFrame, extrasBoard, Math.round(unit()),
                notifyPlace(c, boardAtTop()));
    }

    /** The facts' strip under the board before kick-off (over it when there is no room under it); never on a small board. */
    private void preKickNow(Game g, String preMode, long now) {
        boolean up = g != null && !small && !preview && !hidden && !lineupsUp() && boardUp() && !bug.closing()
                && under.mode() != BoardUnder.PENS;
        int bh = boardH(), bw = boardW(), vw = view.getWidth();
        preKick.words(bug, g == null ? null : g.id, preMode);
        // as wide as its facts need, up to PreStrip.MOST_W of the picture (never narrower than most of the board), a
        // fact wider than that on two lines; its words never smaller
        int u = Math.max(8, Math.round(bh * PreKickBoard.TALL)), tuck = Math.round(u * PreKickBoard.TUCK);
        int span = vw > 0 ? vw : bw * 2, least = Math.round(bw * 0.8f);
        int[] size = preKick.strip.sizeFor(u, com.gathin.broadcast.PreStrip.most(span, least));
        int w = Math.min(span, Math.max(least, size[0])), h = size[1];
        int left = Math.max(0, Math.min((vw > 0 ? vw : bw) - w, boardAt + bw / 2 - w / 2));
        int top = head + bh - tuck;
        if (roomBelow < h - tuck) {
            if (head < h - tuck) up = false;
            top = head - h + tuck;
        }
        preKick.place(bug, g == null ? null : g.id, preMode, up, left, top, w, h, now);
    }

    /** A tap on the facts' strip: its LINE-UPS IN tab opens the line-ups (the board's own card). */
    private void preKickTapped() {
        if (!preKick.strip.tabShown() || lastSum == null || lastGot == null || lastGot.id == null || !lastGot.id.equals(sumFor)) return;
        Events.Alert a = Events.lineups(lastGot, lastSum);
        if (a != null) lineupsCard(a);
    }

    // ---- the shot map at half time and full time, the referee at kick-off ----------------------------------------------

    private String shotsFor = "";
    private List<com.gathin.broadcast.ShotMap.Shot> shots = new java.util.ArrayList<>();
    private int mapHome = 0xFFDDE3FF, mapAway = 0xFF9AA4C8;
    private final Set<String> mapShown = new java.util.HashSet<>(), refShown = new java.util.HashSet<>();
    private android.widget.ImageView mapView;
    private final Runnable mapGone = this::hideMap;

    /**
     * At half time and full time, once the stats beside the board have had their turn (or have none): the shot map
     * beside the board (under it where there is no room beside), the half's at half time, the game's at full time.
     */
    private void maybeShotMap(Game g) {
        if (small || preview || hidden || !shotMap(c) || g == null || g.id == null || !g.id.equals(shotsFor) || shots.isEmpty()) return;
        if (dropping || mapView != null || lineupsUp() || statsUp() || bug.closing() || !boardUp() || stories.busy() || comingUp.busy()) return;
        String half = g.state == Game.POST ? "ft" : g.halftime ? "ht" : null;
        if (half == null || holdBreak) return;
        boolean statsDone = statsShown.contains(lastId + "|" + half) || statsPick(half).isEmpty();
        if (!statsDone || !mapShown.add(g.id + "|" + half)) return;
        if (mapShown.size() > 60) mapShown.clear();
        List<com.gathin.broadcast.ShotMap.Shot> these = com.gathin.broadcast.ShotMap.of(shots, "ht".equals(half));
        if (these.isEmpty()) return;
        int bh = boardH(), mh = Math.max(Math.round(bh * 5.2f), Math.round(150 * c.getResources().getDisplayMetrics().density));
        int mw = Math.round(mh * 1.4f);
        int roomRight = view.getWidth() - (boardAt + boardW() + sideGap), roomLeft = boardAt - sideGap;
        boolean left = sideLeft ? roomLeft >= mw : roomRight < mw && roomLeft >= mw;
        boolean beside = (left ? roomLeft : roomRight) >= mw;
        if (!beside && view.getHeight() - (head + bh + sideGap) < mh) return;
        int ground = bug.stripLook().ground | 0xFF000000;
        android.graphics.Bitmap map = com.gathin.broadcast.ShotMap.draw(these, mw, mh, (0xF0 << 24) | (ground & 0xFFFFFF),
                "ht".equals(half) ? "First half" : "Full time", code(g.home, g.homeName), mapHome, code(g.away, g.awayName), mapAway);
        android.widget.ImageView v = new android.widget.ImageView(c);
        v.setImageBitmap(map);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(mw, mh);
        lp.leftMargin = beside ? (left ? boardAt - sideGap - mw : boardAt + boardW() + sideGap) : Math.max(0, Math.min(boardAt, view.getWidth() - mw));
        lp.topMargin = beside ? head : head + bh + sideGap;
        view.addView(v, lp);
        mapView = v;
        if (changed != null) changed.run();
        v.setAlpha(0f);
        v.setTranslationX(left ? mw * 0.18f : -mw * 0.18f);
        v.animate().alpha(1f).translationX(0f).setDuration(380).start();
        if (PlayerIntro.swishOn(c)) com.gathin.broadcast.Sfx.play(c, PlayerIntro.popSfx(c, true, true), left ? -0.4f : 0.4f, 0.7f);
        h.postDelayed(mapGone, 12_000L);
    }

    /** The shot map away (its time up, or the board going). */
    private void hideMap() {
        h.removeCallbacks(mapGone);
        android.widget.ImageView v = mapView;
        mapView = null;
        if (v == null) return;
        v.animate().alpha(0f).setDuration(300).withEndAction(() -> view.removeView(v)).start();
    }

    // ---- the penalty card ---------------------------------------------------------------------------------------------

    /** A penalty's card out at most this long; each of its pages this long before it turns over to the next. */
    static final long PENALTY_MAX_MS = 180_000L, PENALTY_PAGE_MS = 6_000L;
    /** Penalties carded, "game|minute|side": each comes out once. */
    private static final java.util.Set<String> pensCarded = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** A penalty given and its kick not yet read: the summary read every few seconds until then (penaltyFor's). */
    private long penaltyUntil;
    private String penaltyFor;
    private Runnable penaltyTurn;

    /**
     * Off the main thread: the penalty given in the game whose kick is still to come, {its key ("" for none), its card's
     * pages when new (records and pictures looked up), else null}; null when the card is off.
     */
    private Object[] penaltyLook(Game g, Espn.Summary s, int state) {
        if (s == null || !penaltyCard(c) || state != Game.LIVE || small || !shows(c, FOOTBALL)) return null;
        String hn = g.homeFull != null && !g.homeFull.isEmpty() ? g.homeFull : g.homeName;
        String an = g.awayFull != null && !g.awayFull.isEmpty() ? g.awayFull : g.awayName;
        com.gathin.broadcast.Penalty.Given pen = com.gathin.broadcast.Penalty.pending(s.penaltyLines, hn, an);
        int side = com.gathin.broadcast.Penalty.side(pen, hn, an);
        if (pen == null || side == 0) return new Object[]{"", null};
        String key = g.id + "|" + pen.key();
        if (!pensCarded.add(key)) return new Object[]{key, null};
        if (pensCarded.size() > 60) pensCarded.clear();
        com.gathin.broadcast.Penalty.Records r = Espn.penaltyRecords(g.slug, g.id, side == 1);
        Drop[] pages = penaltyDrops(g, pen, side, r);
        String team = side == 1 ? g.homeName : g.awayName, other = side == 1 ? g.awayName : g.homeName;
        for (Drop p : pages) {
            if (p == pages[0]) continue;
            boolean taker = p.line.startsWith("Likely taker");
            p.photo = face(taker ? r.taker : r.keeper, "", taker ? team : other);
        }
        return new Object[]{key, pages};
    }

    /**
     * Pure: the penalty card's pages: PENALTY, the side it is for, who won it and who gave it away; then the likely
     * taker's record and the keeper's, each where ESPN has it.
     */
    static Drop[] penaltyDrops(Game g, com.gathin.broadcast.Penalty.Given pen, int side, com.gathin.broadcast.Penalty.Records r) {
        java.util.List<Drop> out = new java.util.ArrayList<>();
        String team = side == 1 ? g.homeName : g.awayName;
        out.add(penaltyPage(g, side, team == null ? "" : team, com.gathin.broadcast.Penalty.wonLine(pen)));
        // The board's own game: its pop-outs show their line, not their title, so each name is in its line.
        if (r != null && r.takerLine != null) {
            String who = com.gathin.broadcast.Penalty.surname(r.taker);
            out.add(penaltyPage(g, side, who, "Likely taker " + who + " · " + lower(r.takerLine)));
        }
        if (r != null && r.keeperLine != null) {
            String who = com.gathin.broadcast.Penalty.surname(r.keeper);
            out.add(penaltyPage(g, side == 1 ? 2 : 1, who, who + " in goal · " + lower(r.keeperLine)));
        }
        return out.toArray(new Drop[0]);
    }

    private static String lower(String s) {
        return s == null || s.isEmpty() ? "" : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static Drop penaltyPage(Game g, int side, String title, String line) {
        Drop d = new Drop();
        d.chip = "PENALTY";
        d.title = title;
        d.line = line == null ? "" : line;
        d.side = side;
        d.penalty = true;
        d.own = true;
        d.gameId = g.id;
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        return d;
    }

    /** The penalty read (main thread): a new one's card out of the board; once its kick is in, the card goes. */
    private void penaltyRead(Game g, String key, Drop[] pages) {
        long now = System.currentTimeMillis();
        if (!key.isEmpty()) {
            penaltyFor = g.id;
            penaltyUntil = now + PENALTY_MAX_MS;
            if (pages != null && pages.length > 0) {
                Drop d = pages[0];
                d.turns = pages.length > 1 ? java.util.Arrays.copyOfRange(pages, 1, pages.length) : null;
                for (Drop p : pages) {
                    p.homeCrest = bug.homeCrest;
                    p.awayCrest = bug.awayCrest;
                }
                drop(d);
            }
            return;
        }
        if (g.id.equals(penaltyFor)) penaltyTaken(g.id);
    }

    /** The penalty card's first page as it last came out (it comes out again after a VAR moment that stepped it aside). */
    private Drop penaltyCard;

    /**
     * A VAR moment for the game while its penalty card is out: the card goes in for it, and comes out again after it
     * (until its kick), rather than the check waiting behind a card that stays out until the kick.
     */
    private void penaltyAside(String gameId) {
        Drop out = cur.isOut() ? cur.drop() : null;
        if (out == null || !out.penalty || gameId == null || !gameId.equals(out.gameId)) return;
        drops.addFirst(penaltyCard != null && gameId.equals(penaltyCard.gameId) ? penaltyCard : out);
        if (penaltyTurn != null) h.removeCallbacks(penaltyTurn);
        hideDrop();
    }

    /** VAR took the penalty away: its card (waiting to come out again) goes, and nothing waits for its kick. */
    private void penaltyGone(String gameId) {
        drops.removeIf(q -> q.penalty && gameId.equals(q.gameId));
        if (gameId.equals(penaltyFor)) {
            penaltyFor = null;
            penaltyUntil = 0;
        }
    }

    /** The kick is in (or a goal came first): the card goes, whether out or waiting its turn. */
    private void penaltyTaken(String gameId) {
        if (gameId.equals(penaltyFor)) {
            penaltyFor = null;
            penaltyUntil = 0;
        }
        drops.removeIf(q -> q.penalty && gameId.equals(q.gameId));
        Drop out = cur.isOut() ? cur.drop() : null;
        if (out != null && out.penalty && gameId.equals(out.gameId)) {
            if (penaltyTurn != null) h.removeCallbacks(penaltyTurn);
            hideDrop();
        }
    }

    /** The card turning over to its next page every PENALTY_PAGE_MS, while it is still the one out. */
    private void turnPenalty(Drop first, int i) {
        if (penaltyTurn != null) h.removeCallbacks(penaltyTurn);
        if (first.turns == null || i >= first.turns.length) return;
        penaltyTurn = () -> {
            Drop out = cur.isOut() ? cur.drop() : null;
            if (!running || out == null || !out.penalty || first.gameId == null || !first.gameId.equals(out.gameId)) return;
            cur.turnTo(first.turns[i]);
            turnPenalty(first, i + 1);
        };
        h.postDelayed(penaltyTurn, PENALTY_PAGE_MS);
    }

    /** At kick-off (its first ten minutes, once): the referee's name and country out beside the board as an alert. */
    private void refereeOut(Game g, FotMob.Match m) {
        if (!referee(c) || m.referee.isEmpty() || g.state != Game.LIVE || small || !shows(c, FOOTBALL)) return;
        long since = System.currentTimeMillis() - g.kickoff;
        if (since < 0 || since > 10 * 60_000L || !refShown.add(g.id)) return;
        if (refShown.size() > 60) refShown.clear();
        Drop d = refereeDrop(g, m.referee, m.refereeCountry);
        d.own = true;
        d.homeCrest = bug.homeCrest;
        d.awayCrest = bug.awayCrest;
        drop(d);
    }

    /** Pure: the referee's alert ("REFEREE", the name, the country under it). */
    static Drop refereeDrop(Game g, String name, String country) {
        Drop d = new Drop();
        d.chip = "REFEREE";
        d.title = name;
        d.line = country == null ? "" : country;
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        return d;
    }

    /** Pure: whether half time has been shown long enough: 25 seconds, or a minute at most whatever is out of it. */
    static boolean htGone(long sinceHt, boolean busy) {
        return sinceHt > HT_MOST_MS || (sinceHt > HT_SHOWN_MS && !busy);
    }

    /** Pure: whether full time has been shown long enough: a little under a minute, or a minute at most whatever is out. */
    static boolean ftGone(long sinceFt, boolean busy) {
        return sinceFt > FT_MOST_MS || (sinceFt > FT_SHOWN_MS && !busy);
    }

    /**
     * Pure: the period a clock is in (1, 2; 3 and 4 in extra time): the game's own as ESPN gives it; else its minute's
     * first number ("90'+3'": the second half's, not the 93rd minute's); else, knowing neither, the clock's own minute.
     */
    static int period(Game g, String clock) {
        if (g.period >= 1 && g.period <= 4) return g.period;
        int n = firstNumber(g.displayClock);
        if (n <= 0) n = firstNumber(g.detail);
        if (n > 0) return n <= 45 ? 1 : n <= 90 ? 2 : n <= 105 ? 3 : 4;
        int m = minuteOfClock(clock);
        return m < 45 ? 1 : m < 90 ? 2 : m < 105 ? 3 : 4;
    }

    /** Pure: the minute a period ends at: 45, 90; 105 and 120 in extra time. */
    static int periodEnd(int period) {
        return period <= 1 ? 45 : period == 2 ? 90 : period == 3 ? 105 : 120;
    }

    /**
     * Pure: whether the board is in added time: the game running (not at half time, nor in a shoot-out) and its clock
     * past its period's end ("45:47" in the first half, "92:15" in the second; not "45:30" as the second begins).
     */
    static boolean stoppage(Game g, String clock) {
        if (g == null || g.state != Game.LIVE || g.halftime || g.period >= 5) return false;
        int m = minuteOfClock(clock);
        return m >= 0 && m >= periodEnd(period(g, clock));
    }

    /** "90'+3'" as 90: its first run of digits; 0 when it has none. */
    private static int firstNumber(String s) {
        if (s == null) return 0;
        int n = 0, i = 0;
        while (i < s.length() && !Character.isDigit(s.charAt(i))) i++;
        for (; i < s.length() && Character.isDigit(s.charAt(i)) && n < 1000; i++) n = n * 10 + (s.charAt(i) - '0');
        return n;
    }

    /**
     * Pure: the "+N" beside the clock: from the half's last minute (the 45th, the 90th; 105th and 120th in extra time),
     * the added time put up once known (the channel's own when it shows one); before then, or until it is known, none.
     */
    static String addedBox(int half, int minute, int[] put, String channels) {
        int last = half <= 1 ? 44 : half == 2 ? 89 : half == 3 ? 104 : 119;
        if (minute < last) return "";
        if (channels != null && !channels.isEmpty()) return channels;
        int n = put != null && half >= 1 && half <= put.length ? put[half - 1] : -1;
        return n > 0 ? "+" + n : "";
    }

    /** Pure: the minute a clock shows ("67:23": 67); -1 when it shows none ("HT", ""). */
    static int minuteOfClock(String clock) {
        int colon = clock == null ? -1 : clock.indexOf(':');
        if (colon <= 0) return -1;
        try {
            return Integer.parseInt(clock.substring(0, colon).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** How long a followed game over is kept on the board after its full time showed (its while, and a little more). */
    static final long FT_KEEP_MS = 3 * 60_000L;

    /**
     * Pure: whether the followed game last read (last, the board's game was) is kept when it is no longer among the games
     * on: it was live, or over with its full time not shown yet (ftFor, from ftAt) or shown less than FT_KEEP_MS ago.
     */
    static boolean keepFinishing(Game last, String was, String ftFor, long ftAt, long now) {
        if (last == null || last.id == null || !last.id.equals(was)) return false;
        if (last.state == Game.LIVE) return true;
        if (last.state != Game.POST) return false;
        return !was.equals(ftFor) || now - ftAt < FT_KEEP_MS;
    }

    /**
     * Pure: the channel's game to go on with when it could not be read again (ESPN not answering): the last read of it
     * (last, the same game), kept and not added again; the channel's own copy only when none has been read yet. That copy
     * is the tile's, read when it was made (before kick-off, before a goal): added as the newest read, its older score
     * took a goal on the board off again and held the next one back.
     */
    static Game notReadAgain(Game own, Game last) {
        if (own == null) return null;
        return last != null && last.id != null && last.id.equals(own.id) ? last : own;
    }

    /** Pure: how long to the next read of the scores: READ_MS, near the end of a game MatchEnd.FAST_POLL_MS. */
    static long readEvery(Game g, boolean nearEnd) {
        return g != null && g.state == Game.LIVE && nearEnd ? Math.min(READ_MS, com.gathin.broadcast.MatchEnd.FAST_POLL_MS) : READ_MS;
    }

    /** Pure: how often the summary is read: every half minute near the ends of halves (for the added time), else every two. */
    static long readEvery(int minute) {
        boolean ends = minute >= 42 && minute <= 52 || minute >= 87 && minute <= 100 || minute >= 102 && minute <= 110
                || minute >= 117 && minute <= 126;
        return ends ? ENDS_READ_MS : STATS_READ_MS;
    }

    /**
     * Pure: which of the game's few stats moments it is (null: none): its last ten minutes before kick-off ("pre"), the
     * middle of the first half ("h1", minutes 25 to 41), half time ("ht"), the middle of the second half ("h2", 64 to
     * 82) and full time ("ft"). Each comes once a game: enough to tell its story, never so often it is in the way.
     */
    static String statsSlot(boolean pre, long toKickoff, int state, boolean halftime, int minute) {
        if (pre) return toKickoff > 60_000L && toKickoff <= PRE_STATS_MS ? "pre" : null;
        if (state == Game.POST) return "ft";
        if (halftime) return "ht";
        if (state != Game.LIVE) return null;
        if (minute >= 25 && minute <= 41) return "h1";
        if (minute >= 64 && minute <= 82) return "h2";
        return null;
    }

    /**
     * Pure: what a stats moment shows, from the stats and facts there are, by name: before kick-off the chances, the
     * form and the table; in the first half the possession and the shots; at half time five of the half's; in the second
     * half the player of the match so far; at full time the game's in short. Empty when too few are there yet.
     */
    static List<String[]> statsFor(String slot, Map<String, String[]> by) {
        String[] want;
        int most = 3, least = 2;
        switch (slot == null ? "" : slot) {
            case "pre":
                want = new String[]{"Win chance", "Form", "League table", "Head to head", "Streak home", "Streak away"};
                least = 1;
                most = 5;
                break;
            case "h1":
                want = new String[]{"Possession", "Expected goals", "Shots", "On target", "Momentum", "Corners", "Who's on top",
                        "Big chances", "Touches in box"};
                most = 4;
                break;
            case "ht":
                want = new String[]{"Possession", "Expected goals", "Shots", "Big chances", "On target", "Top rated", "Corners",
                        "Pass accuracy", "Fouls", "Who's on top", "Shot map", "xG story", "Saves", "Duels won"};
                most = 6;
                break;
            case "h2":
                want = new String[]{"Expected goals", "Momentum", "Possession", "Touches in box", "Player of the match", "Corners",
                        "On target", "Shots", "Who's on top", "Since the goal", "Top rated"};
                most = 4;
                break;
            case "ft":
                want = new String[]{"Expected goals", "Possession", "Shots", "Big chances", "Player of the match", "xG story",
                        "Distance run", "Longest spell on top", "Shot map", "Saves", "Insight", "Pass accuracy", "On target"};
                most = 6;
                break;
            default:
                return new ArrayList<>();
        }
        List<String[]> out = new ArrayList<>();
        for (String w : want) {
            String[] s = by.get(w);
            if (s != null && out.size() < most) out.add(s);
        }
        return out.size() >= least ? out : new ArrayList<>();
    }

    /**
     * The game's stats sliding out beside it at one of its few moments (statsSlot). Never while an alert or the line-ups
     * are out, just after a goal, in the small window or while it is placed by hand; and never while the scores have a
     * goal the picture hasn't shown yet (its shot on target would give it away). What they say is as it stood at the
     * moment on the picture (statsNow): no total moves, no name comes, before the goal or chance behind it is seen.
     */
    private void maybeStats(Game g, long now) {
        if (!statsSideOn(c)) return;
        if (small || preview || hidden || dropping || lineupsUp() || statsUp() || bug.closing() || !boardUp() || stories.busy() || comingUp.busy()) return;
        if (!lastId.equals(statsFor) || now - goalShownAt < 90_000L || statsNow().isEmpty()) return;
        boolean pre = g.state == Game.PRE;
        if (!pre && screen.ahead(now)) return;
        String slot = statsSlot(pre, g.kickoff - now, g.state, g.halftime, boardMinute);
        String key = lastId + "|" + slot;
        if (slot == null || statsShown.contains(key)) return;
        // Half time's and full time's wait while the ad-break screen is up (shown once it has gone, still in their time).
        if (holdBreak && waitsForAdBreak(slot)) return;
        List<String[]> pick = statsPick(slot);
        if (pick.isEmpty()) return;
        if (statsShown.size() > 60) statsShown.clear();
        statsShown.add(key);
        showStats(pick);
    }

    // ---- the fixture poster, the match card's reveal in the classic card's place (FixturePoster) ------------------------

    /** Whether the poster is out over the picture now. */
    boolean posterUp() {
        return poster.playing();
    }

    /** The poster's room: the picture's place, wide (none in portrait or the board over other apps). */
    private int[] posterRoom() {
        int w = frameW, hh = frameH;
        if (poster.getParent() == null || w <= 0 || hh <= 0 || w < hh * 1.3f) return new int[]{0, 0};
        return new int[]{w, hh};
    }

    /** The poster's view over the picture's place (as the match card's). */
    private void placePoster() {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) poster.getLayoutParams();
        if (l != null && (l.width != frameW || l.height != frameH || l.leftMargin != frameX || l.topMargin != frameY)) {
            l.width = frameW;
            l.height = frameH;
            l.leftMargin = frameX;
            l.topMargin = frameY;
            poster.setLayoutParams(l);
        }
    }

    /**
     * Each second: the poster made ahead for the board's game (from FixturePosters.BUILD_MS before kick-off, kept for half
     * and full time) while it is wanted (football, the board and its match card on, "Fixture poster"); its pictures and
     * bitmaps made off the main thread.
     */
    private void posterTick(long now) {
        Game g = mode == FOOTBALL_MODE && channelGame ? lastGot : null;
        int[] room = posterRoom();
        String reveal = cardReveal(c);
        boolean wanted = g != null && g.id != null && !small && !preview && on(c) && matchCardOn(c)
                && com.gathin.broadcast.FixturePosters.poster(reveal) && poster.getParent() != null;
        try {
            if (!wanted) {
                posters.tick(null, false, false, 0, false, false, 0, -1, 0, 0, now);
                return;
            }
            com.gathin.broadcast.AsSeen.Picture p = picture;
            boolean pre = g.state == Game.PRE, over = g.state == Game.POST;
            long toKick = g.kickoff - now;
            com.gathin.broadcast.FixturePosters.Inputs in = com.gathin.broadcast.FixturePosters.buildDue(pre, toKick) ? posterInputs(g, reveal) : null;
            posters.tick(in, true, pre, toKick, g.halftime || p != null && p.state == com.gathin.broadcast.AsSeen.BREAK, over,
                    Math.max(1, g.period), boardMinute, room[0], room[1], now);
        } catch (RuntimeException e) {
            // never the board's own tick: the classic card at the moment
            posters.gone();
        }
    }

    /**
     * What a game's poster is made from, copied on the main thread for the builder: the match, its look, the channel it
     * is watched on (its logo), the ground's town; the line-ups as read when they are this game's (the board's own),
     * another game's poster (the preview's, with no match on the channel) from the clubs' squads.
     */
    private com.gathin.broadcast.FixturePosters.Inputs posterInputs(Game g, String look) {
        com.gathin.broadcast.FixturePosters.Inputs in = new com.gathin.broadcast.FixturePosters.Inputs();
        in.gameId = g.id;
        in.match = PlayerIntro.match(g);
        in.espnLeague = g.slug == null || g.slug.isEmpty() ? "" : "soccer/" + g.slug;
        in.kind = com.gathin.broadcast.CompBug.forGame(g.slug, g.leagueName);
        Espn.Summary sum = g.id.equals(sumFor) ? lastSum : null;
        if (sum != null) {
            in.homeLineup.addAll(com.gathin.broadcast.FixturePosters.lineup(sum.homeLineup, Espn.P_NAME, Espn.P_POSITION, Espn.P_STARTER, Espn.P_PLACE, Espn.P_ID));
            in.awayLineup.addAll(com.gathin.broadcast.FixturePosters.lineup(sum.awayLineup, Espn.P_NAME, Espn.P_POSITION, Espn.P_STARTER, Espn.P_PLACE, Espn.P_ID));
        }
        String home = g.homeName, away = g.awayName, id = g.id;
        long kick = g.kickoff;
        in.fotmob = () -> FotMob.matchJson(id, home, away, kick);
        // a matchday look's poster: its look, the channel it is watched on (its logo), the ground's town
        in.look = look;
        Channel on = src.channel();
        in.channel = on == null || on.name == null ? "" : on.name;
        in.channelLogoUrl = on == null || on.logo == null ? "" : on.logo;
        in.city = g.city == null ? "" : g.city;
        return in;
    }

    // ---- the card's preview (the menu's Preview card) ----------------------------------------------------------------

    /** A preview being made or played; each its own (one let go drops what comes back for it). */
    private boolean previewOn;
    private int previewGen;
    /** With no match on the channel: football is looked for today, then this many days ahead. */
    static final int PREVIEW_DAYS = 5;

    /** The preview's walk down what it tries (PosterPreviews.Walk), let go with the preview. */
    private com.gathin.broadcast.PosterPreviews.Walk previewWalk;

    /**
     * The card over the picture now, as it comes at its moments (the family: "a setting where I can preview the card
     * posters and they'll come up on screen"): in the look Card reveal has, at the moment tapped (FixturePosters.MOMENTS).
     * The look chosen is shown whenever any picture for it exists (the family: "The preview card isn't showing the sofa
     * look even though I've selected that I wanted to see it"): the match on the channel (else the best of today's
     * football, FixturePosters.previewRank, else the next days'), another of those with artwork in the look, an example
     * from the artwork itself (PosterPreviews.plan); only then what the moment itself would show for the match: the next
     * look that can be made, the fixture poster, the classic card. A line says when it is an example or not the look
     * chosen. Its stats do not follow, and the match's own moments are not touched (FixturePosters.Run.preview).
     */
    void previewCard(String slot) {
        if (previewOn || posterUp() || cardDue != null || cardMaking || cardView.busy()) {
            say("A card is on its way: preview it once it has gone");
            return;
        }
        if (small || frameW <= 0 || frameH <= 0 || cardView.getParent() == null) {
            say("The preview needs the picture at its full size");
            return;
        }
        previewOn = true;
        int gen = ++previewGen;
        Game on = mode == FOOTBALL_MODE && channelGame && lastGot != null && lastGot.id != null ? lastGot : null;
        String reveal = cardReveal(c);
        boolean poster = com.gathin.broadcast.FixturePosters.poster(reveal) && posterRoom()[0] > 0;
        if (on != null && !poster) {
            previewClassic(on, true, gen, null);
            return;
        }
        if (on == null) say("Card preview: finding a match to show");
        com.gathin.broadcast.PosterPreviews.Match mine = on == null ? null : previewMatch(on);
        App.io.execute(() -> {
            // the artwork there is (the household's pack, the service's list) and, where another match may be shown, the
            // day's football: both read here, never on the main thread
            com.gathin.broadcast.PosterArt.Manifest m = null;
            if (poster) {
                try {
                    m = com.gathin.broadcast.PosterArt.shared(c).manifest(System.currentTimeMillis());
                } catch (RuntimeException ignored) {
                    // no artwork, then
                }
            }
            List<Game> all = com.gathin.broadcast.PosterPreviews.wantsOthers(reveal, mine, m) ? previewGames() : new ArrayList<>();
            com.gathin.broadcast.PosterArt.Manifest art = m;
            App.main.post(() -> {
                if (gen != previewGen || !previewOn) return;
                previewFor(on != null ? on : previewPick(all, System.currentTimeMillis()), on != null, all, art, slot, gen);
            });
        });
    }

    /** Pure: a game as the preview's choice has it (its id, its two sides' ESPN ids). */
    static com.gathin.broadcast.PosterPreviews.Match previewMatch(Game g) {
        return g == null ? null : new com.gathin.broadcast.PosterPreviews.Match(g.id, g.homeId, g.awayId);
    }

    private void say(String words) {
        android.widget.Toast.makeText(c, words, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** What a preview is showing when it is not the plain thing asked for (an example, another look): up for longer, to be read. */
    private void tell(String[] note) {
        if (note == null) return;
        String words = com.gathin.broadcast.PosterPreviews.HEADING.equals(note[0]) ? note[0] + " · " + note[1] : note[0] + ": " + note[1];
        android.widget.Toast.makeText(c, words, android.widget.Toast.LENGTH_LONG).show();
    }

    /** Off the main thread: football to preview with when the channel has none: today's, else the next day's that has any. */
    private static List<Game> previewGames() {
        List<Game> out = new ArrayList<>();
        try {
            out.addAll(com.gathin.tvhomephone.sports.OnAir.today(5 * 60_000L));
        } catch (RuntimeException ignored) {
            // the next days' then
        }
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.systemDefault());
        for (int d = 1; out.isEmpty() && d <= PREVIEW_DAYS; d++) {
            for (String[] l : Espn.LEAGUES) {
                try {
                    out.addAll(Espn.scoreboard(l[0], today.plusDays(d), 30 * 60_000L));
                } catch (RuntimeException ignored) {
                    // the next competition
                }
            }
        }
        return out;
    }

    /** Pure: the game a preview shows from a list (FixturePosters.previewRank: the big leagues first, one on now, the next); null for none. */
    static Game previewPick(List<Game> games, long now) {
        Game best = null;
        long least = Long.MAX_VALUE;
        if (games == null) return null;
        for (Game g : games) {
            if (g == null || g.id == null || g.id.isEmpty() || g.homeName == null || g.homeName.isEmpty() || g.awayName == null || g.awayName.isEmpty()) continue;
            long rank = com.gathin.broadcast.FixturePosters.previewRank(g.slug, g.state == Game.LIVE, g.state == Game.PRE, g.kickoff - now);
            if (rank < least) {
                least = rank;
                best = g;
            }
        }
        return best;
    }

    /**
     * The preview for the match picked (null: no football found; mine: the board's own), the day's matches and the artwork
     * read: the classic card when that is the reveal (or the screen has no room for a poster); else the plan walked
     * (PosterPreviews.Walk), each try's poster made off the main thread until one comes up in the look chosen, and what
     * it ends on played with its line.
     */
    private void previewFor(Game g, boolean mine, List<Game> all, com.gathin.broadcast.PosterArt.Manifest art, String slot, int gen) {
        String reveal = cardReveal(c);
        int[] room = posterRoom();
        // the classic card chosen, or no room for a poster on this screen (as at the moment itself)
        if (!com.gathin.broadcast.FixturePosters.poster(reveal) || room[0] <= 0) {
            if (g == null) previewNone();
            else previewClassic(g, mine, gen, null);
            return;
        }
        List<com.gathin.broadcast.PosterPreviews.Match> others = new ArrayList<>();
        for (Game o : all) others.add(previewMatch(o));
        List<com.gathin.broadcast.PosterPreviews.Try> plan = com.gathin.broadcast.PosterPreviews.plan(reveal, previewMatch(g), others, art,
                System.currentTimeMillis());
        if (plan.isEmpty()) {
            previewNone();
            return;
        }
        say("Card preview: " + com.gathin.broadcast.FixturePosters.words(reveal)
                + (g == null ? "" : " · " + name(g.homeName, g.home) + " v " + name(g.awayName, g.away)));
        // never left waiting: the classic card once the posters have had as long as a moment gives one
        App.main.postDelayed(() -> {
            if (gen != previewGen || !previewOn || posterUp() || cardView.busy()) return;
            if (previewWalk != null) previewWalk.stop();
            previewWalk = null;
            if (g == null) previewNone();
            else previewClassic(g, mine, gen, com.gathin.broadcast.FixturePosters.previewNote(reveal, com.gathin.broadcast.FixturePosters.CLASSIC));
        }, POSTER_WAIT_MS);
        previewWalk = com.gathin.broadcast.PosterPreviews.Walk.start(posters, plan, reveal, room[0], room[1], e -> {
            if (e.kind == com.gathin.broadcast.PosterPreviews.Try.PICKED) return g == null ? null : posterInputs(g, reveal);
            if (e.kind == com.gathin.broadcast.PosterPreviews.Try.OTHER) {
                return e.index < 0 || e.index >= all.size() ? null : posterInputs(all.get(e.index), reveal);
            }
            // an example from the artwork: its words from its own entry, the channel on now as where it is watched
            com.gathin.broadcast.FixturePosters.Inputs in = com.gathin.broadcast.PosterPreviews.inputs(e, reveal);
            Channel on = src.channel();
            in.channel = on == null || on.name == null ? "" : on.name;
            in.channelLogoUrl = on == null || on.logo == null ? "" : on.logo;
            return in;
        }, (p, of) -> {
            previewWalk = null;
            if (gen != previewGen || !previewOn || posterUp() || cardView.busy()) {
                if (p != null) p.recycle();
                return;
            }
            if (p == null || !p.fits(frameW, frameH)) {
                if (p != null) p.recycle();
                if (g == null) previewNone();
                else previewClassic(g, mine, gen, com.gathin.broadcast.FixturePosters.previewNote(reveal, com.gathin.broadcast.FixturePosters.CLASSIC));
                return;
            }
            // whose poster it is: the match picked, another of the day's, or the artwork's own example
            Game shown = of.kind == com.gathin.broadcast.PosterPreviews.Try.PICKED ? g
                    : of.kind == com.gathin.broadcast.PosterPreviews.Try.OTHER ? all.get(of.index) : null;
            String[] sides = shown != null ? new String[]{name(shown.homeName, shown.home), name(shown.awayName, shown.away)}
                    : com.gathin.broadcast.PosterPreviews.names(of);
            int[] score = com.gathin.broadcast.FixturePosters.previewScore(slot,
                    shown != null && shown == g && mine && shown.state != Game.PRE ? new int[]{shown.homeScore, shown.awayScore} : null);
            p.setMoment(c, slot, score == null ? -1 : score[0], score == null ? -1 : score[1]);
            tell(com.gathin.broadcast.PosterPreviews.note(reveal, p.lookName(), of, sides[0], sides[1]));
            playPoster(p, () -> previewDone(gen));
        });
    }

    /** Nothing to preview with: no football found, and no artwork in the look to show as an example. */
    private void previewNone() {
        previewOn = false;
        say("No football found in the next " + PREVIEW_DAYS + " days to preview");
    }

    /** The classic card as the preview (the classic chosen, or no poster could be made: note says so), drawn off the main thread. */
    private void previewClassic(Game g, boolean mine, int gen, String[] note) {
        if (gen != previewGen || !previewOn) return;
        com.gathin.broadcast.MatchCard.Card mc = classicOf(g, mine);
        int w = frameW, hh = frameH;
        App.io.execute(() -> {
            com.gathin.broadcast.MatchCard.Frames f = null;
            try {
                if (!mine) {
                    // another game's crests and its competition's logo: fetched here (the board's own are its match's)
                    com.gathin.broadcast.FixturePosters.World world = com.gathin.broadcast.FixturePosters.live(c);
                    mc.homeCrest = world.picture(g.homeLogo == null ? "" : g.homeLogo, 256);
                    mc.awayCrest = world.picture(g.awayLogo == null ? "" : g.awayLogo, 256);
                    mc.logo = world.picture(g.leagueLogo == null ? "" : g.leagueLogo, 256);
                }
                f = com.gathin.broadcast.MatchCard.render(c, mc, w, hh);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            com.gathin.broadcast.MatchCard.Frames got = f;
            App.main.post(() -> {
                boolean free = gen == previewGen && previewOn && !posterUp() && !cardView.busy();
                if (!free || got == null || !got.usable() || frameW <= 0 || frameH <= 0) {
                    if (got != null) got.recycle();
                    if (free) {
                        previewOn = false;
                        say("The card couldn't be made just now");
                    }
                    return;
                }
                tell(note);
                placeCard();
                cardView.play(got, com.gathin.tvhomephone.glass.Motion.reduced(c), () -> cardSwish(true), () -> cardSwish(false),
                        () -> previewDone(gen));
            });
        });
    }

    private void previewDone(int gen) {
        if (gen == previewGen) previewOn = false;
    }

    /** The preview let go (the board going, another channel): what is being made dropped, what is playing stopped. */
    private void previewStop() {
        if (!previewOn) return;
        previewGen++;
        previewOn = false;
        if (previewWalk != null) previewWalk.stop();
        previewWalk = null;
        posters.previewGone();
        endPoster();
        cardView.stop();
    }

    /**
     * The fixture poster over the picture in the classic match card's place (taken at the card's moment, its middle set
     * then: the score the card says), the card's stats straight after it (then). The channel's sound plays on; the
     * swishes on top (the card's own).
     */
    private void playPoster(com.gathin.broadcast.FixturePoster p, Runnable then) {
        endPoster();
        posterPlaying = p;
        placePoster();
        poster.play(p, this::cardSound, () -> {
            endPoster();
            then.run();
        });
    }

    /** The poster away now (if out) and its bitmaps let go. */
    private void endPoster() {
        poster.stop();
        poster.invalidate();
        com.gathin.broadcast.FixturePoster p = posterPlaying;
        posterPlaying = null;
        if (p != null) p.recycle();
    }

    // ---- the Scoreboard Lab's moments: the weather touch, the momentum wave, its stats (as the TV's) ------------------

    /** The Lab's moments shown, by "game|moment" (each once a game); the stats waiting for their turn, each {game, stat...}. */
    private final Set<String> labShown = new java.util.HashSet<>();
    private final List<String[]> labQueue = new ArrayList<>();
    /** The board's game and FotMob's match for it (head to head, runs, the referee), and the sky over each game's ground. */
    private String labFor = "";
    private FotMob.Match labMatch;
    private final Map<String, com.gathin.broadcast.BoardFx.Sky> labSky = new HashMap<>();
    /** The shots and the games whose first read has been seen (a big save from before the board came up is never news). */
    private final Set<String> labShots = new java.util.HashSet<>(), labGames = new java.util.HashSet<>();

    // ---- no spoilers: what the board says from the live data waits for the picture (AsSeen) ---------------------------

    /** Where the picture is now: the board's own game as it shows it, its clock, the channel's lag (each look at the board). */
    private com.gathin.broadcast.AsSeen.Picture picture = new com.gathin.broadcast.AsSeen.Picture();
    /** The game's stats and facts as read, a few minutes of them: a stats moment says them as they stood on the picture. */
    private final com.gathin.broadcast.AsSeen.Reads<Map<String, String[]>> statsReads = new com.gathin.broadcast.AsSeen.Reads<>();
    /** FotMob's reads for the Lab's moments, {momentum, the cards so far}, as they stood. */
    private final com.gathin.broadcast.AsSeen.Reads<Object[]> labReads = new com.gathin.broadcast.AsSeen.Reads<>();
    /** FotMob's shot map as read last (for a big save or a great finish once the picture has it), when each shot came, its home side. */
    private org.json.JSONArray labShotsNow;
    private final Map<String, Long> labFirstSeen = new HashMap<>();
    private int labHomeTeamId;
    /** What a read says at once (a penalty's card, VAR's check and decision), held until the picture reaches its read. */
    private final com.gathin.broadcast.AsSeen.Held held = new com.gathin.broadcast.AsSeen.Held(), varHeld = new com.gathin.broadcast.AsSeen.Held();
    /**
     * Each side's red cards on the board as the picture has shown them (RedCards): the summary's reads held for it, and the
     * board's game's red card alerts as they are shown (their own wait for the stream).
     */
    private final com.gathin.broadcast.RedCards.Tally reds = new com.gathin.broadcast.RedCards.Tally();

    /**
     * Pure: where the picture is for AsSeen: the board's game as it shows it (before kick-off, in play, half time, full
     * time), its half, its clock in step with the picture (seconds; none at a break), whether that clock is the channel's
     * own (read off it), how far the channel runs behind the scores, and the board's score.
     */
    static com.gathin.broadcast.AsSeen.Picture picture(Game g, String clock, long now, boolean known, long lagMs) {
        com.gathin.broadcast.AsSeen.Picture p = new com.gathin.broadcast.AsSeen.Picture();
        p.now = now;
        p.known = known;
        p.lagMs = lagMs;
        if (g == null) return p;
        p.state = g.state == Game.POST ? com.gathin.broadcast.AsSeen.OVER : g.state == Game.PRE ? com.gathin.broadcast.AsSeen.BEFORE
                : g.halftime ? com.gathin.broadcast.AsSeen.BREAK : com.gathin.broadcast.AsSeen.PLAY;
        p.period = g.state == Game.LIVE && g.period >= 5 ? g.period : period(g, clock);
        p.secs = p.state == com.gathin.broadcast.AsSeen.PLAY ? com.gathin.broadcast.SubsTiming.clockSeconds(clock) : -1;
        p.home = g.state == Game.PRE ? 0 : g.homeScore;
        p.away = g.state == Game.PRE ? 0 : g.awayScore;
        return p;
    }

    /** Pure: a read's stamp for AsSeen: when it came, the game as the scores had it then, its latest moment, its goals. */
    static com.gathin.broadcast.AsSeen.Stamp stamp(Game g, long at, int upTo, int home, int away) {
        int phase = g == null ? com.gathin.broadcast.AsSeen.PLAY : g.state == Game.POST ? com.gathin.broadcast.AsSeen.OVER
                : g.state == Game.PRE ? com.gathin.broadcast.AsSeen.BEFORE : g.halftime ? com.gathin.broadcast.AsSeen.BREAK
                : com.gathin.broadcast.AsSeen.PLAY;
        int period = g == null ? 0 : period(g, "");
        int h = g == null ? home : Math.max(home, g.state == Game.PRE ? 0 : g.homeScore);
        int a = g == null ? away : Math.max(away, g.state == Game.PRE ? 0 : g.awayScore);
        return new com.gathin.broadcast.AsSeen.Stamp(at, phase, period, upTo, h, a, true);
    }

    /** The minutes added put up in each half, as read (ESPN's commentary, FotMob's where it has none), a few minutes of them. */
    private final com.gathin.broadcast.AsSeen.Reads<int[]> addedReads = new com.gathin.broadcast.AsSeen.Reads<>();

    /**
     * The minutes added as they stood at the moment on the picture: part of the board's own clock, so by its own lag (the
     * channel's, as the board's clock is held), not the longest one; none put up until a read has been reached.
     */
    private int[] addedNow() {
        int[] a = addedReads.pick(picture.inStep());
        return a == null ? new int[]{-1, -1, -1, -1} : a;
    }

    /** Pure: the minutes added's stamp: the read's time and game, nothing else (they give no goal or chance away). */
    static com.gathin.broadcast.AsSeen.Stamp addedStamp(com.gathin.broadcast.AsSeen.Stamp st) {
        return new com.gathin.broadcast.AsSeen.Stamp(st.at, st.phase, st.period, -1, -1, -1);
    }

    /** The stats and facts as they stood at the moment on the picture (none until a read has been reached). */
    private Map<String, String[]> statsNow() {
        Map<String, String[]> m = statsReads.pick(picture);
        return m == null ? new HashMap<>() : m;
    }
    /** The board's game's goals as they came ({side}, {minute}), when it has been seen from 0-0 (a comeback needs them all). */
    private String labGoalsFor = "";
    private final List<Integer> labSides = new ArrayList<>(), labMinutes = new ArrayList<>();
    private boolean labFromStart;

    /**
     * FotMob's read for the board's game (main thread): its momentum and cards kept as they stood with the read (AsSeen),
     * its match for the Lab's moments, the sky over its ground (FotMob's weather only: none when it gives none), and its
     * shots with when each was first read. A big save or a great finish, and the referee's first booking, come in their
     * turn once the picture has shown them (labTick; none from before the board came up), never as soon as FotMob has
     * them: the picture runs behind it.
     */
    private void labRead(Game g, FotMob.Match m) {
        long now = System.currentTimeMillis();
        if (!g.id.equals(labFor)) {
            labReads.clear();
            labFirstSeen.clear();
        }
        labFor = g.id;
        labMatch = m;
        labShotsNow = m.shotsRaw;
        labHomeTeamId = m.homeTeamId;
        com.gathin.broadcast.MatchStats.firstSeen(m.shotsRaw, labFirstSeen, now);
        int[] goals = com.gathin.broadcast.AsSeen.goals(m.shotsRaw, m.homeTeamId);
        labReads.add(stamp(g, now, com.gathin.broadcast.AsSeen.latest(m.shotsRaw, m.events), goals[0], goals[1]),
                new Object[]{new ArrayList<>(m.momentum), BoardLab.cards(m.events)});
        com.gathin.broadcast.BoardFx.Sky sky = FotMob.sky(m);
        if (sky != null) labSky.put(g.id, sky);
        else labSky.remove(g.id);
        if (labSky.size() > 20) labSky.clear();
        boolean first = labGames.add(g.id);
        if (labGames.size() > 40) labGames.clear();
        if (first) {
            // What was there before the board came up: seen, not news.
            while (com.gathin.broadcast.MatchStats.shotMoment(m.shotsRaw, labShots) != null) {
                // each call marks one shot seen
            }
            int[] cards = BoardLab.cards(m.events);
            if (cards[0] + cards[1] > 0) labShown.add(g.id + "|referee");
        }
        if (labShots.size() > 600) labShots.clear();
    }

    /** FotMob's momentum as it stood at the moment on the picture (null until a read has been reached). */
    @SuppressWarnings("unchecked")
    private List<int[]> labMomentumNow() {
        Object[] r = labReads.pick(picture);
        return r == null ? null : (List<int[]>) r[0];
    }

    /** The referee's cards so far as they stood at the moment on the picture, {yellows, reds} (null until a read is). */
    private int[] labCardsNow() {
        Object[] r = labReads.pick(picture);
        return r == null ? null : (int[]) r[1];
    }

    /** A Lab stat waiting for its turn beside the board (a few at most). */
    private void labWait(String gameId, String[] stat) {
        String[] q = new String[stat.length + 1];
        q[0] = gameId;
        System.arraycopy(stat, 0, q, 1, stat.length);
        labQueue.add(q);
        while (labQueue.size() > 4) labQueue.remove(0);
    }

    /**
     * A goal on the board (main thread, before its moment): the Lab's early goal (inside the first five minutes) and
     * comeback (a side back level or ahead from behind), waiting for their turn after the goal's own moment. A comeback
     * only for a game seen from 0-0, so every goal is known.
     */
    private void labGoal(Game g, int side, String clock, int homeBefore, int awayBefore) {
        if (g.id == null) return;
        int had = homeBefore >= 0 && awayBefore >= 0 ? homeBefore + awayBefore : -1;
        if (!g.id.equals(labGoalsFor)) {
            labGoalsFor = g.id;
            labSides.clear();
            labMinutes.clear();
            labFromStart = had == 0;
        }
        labSides.add(side);
        labMinutes.add(Math.max(0, minuteOfClock(clock)));
        String[] early = com.gathin.broadcast.MatchStats.early(clock);
        if (early != null) labWait(g.id, early);
        // Every goal of the game seen (none missed while the board was away, none taken back since), as the TV's: else no
        // comeback all game.
        if (everyGoalSeen(labFromStart, labSides.size(), had)) {
            int[] sides = new int[labSides.size()], minutes = new int[labMinutes.size()];
            for (int i = 0; i < sides.length; i++) {
                sides[i] = labSides.get(i);
                minutes[i] = labMinutes.get(i);
            }
            String[] back = com.gathin.broadcast.MatchStats.comeback(sides, minutes, code(g.home, g.homeName), code(g.away, g.awayName));
            if (back != null) labWait(g.id, back);
        }
    }

    /**
     * Pure: whether every goal of a game is known at its latest: seen from 0-0 (fromStart), the goals seen (this one's
     * with them) one more than the goals there were before it.
     */
    static boolean everyGoalSeen(boolean fromStart, int seen, int had) {
        return fromStart && had >= 0 && seen == had + 1;
    }

    /** The Lab's stats for the game now, by name (BoardLab.pick): the head to head and runs, each side's drought, the table as it stands. */
    private Map<String, String[]> labStatsNow(Game g, int minute) {
        Map<String, String[]> out = new HashMap<>();
        String hc = code(g.home, g.homeName), ac = code(g.away, g.awayName);
        int hg = g.homeScore, ag = g.awayScore;
        if (g.id.equals(labFor) && labMatch != null) {
            out.putAll(BoardLab.before(labMatch, hc, ac));
            String[] dh = com.gathin.broadcast.MatchStats.drought(labMatch.homeForm, hc, hg, minute);
            String[] da = com.gathin.broadcast.MatchStats.drought(labMatch.awayForm, ac, ag, minute);
            if (dh != null) out.put("Goal drought home", dh);
            if (da != null) out.put("Goal drought away", da);
        }
        if (lastSum != null && g.id.equals(sumFor) && lastSum.standings != null && hg >= 0 && ag >= 0
                && com.gathin.broadcast.StoryRun.keepStat("As it stands", BoardStories.on(c, com.gathin.broadcast.Stories.KEY_TABLE))) {
            String[] t = com.gathin.broadcast.MatchStats.asItStands(lastSum.standings, g.homeId, g.awayId, hg, ag, hc, ac);
            if (t != null) out.put("As it stands", t);
        }
        return out;
    }

    /**
     * Each look at the board for its game (main thread): the Scoreboard Lab's moments, as the TV's. The ground's weather
     * lightly over the board two or three times a game (BoardFx.weatherMinutes), the sky as FotMob has it then; the
     * momentum wave once a half; the Lab stats' own moments (early on, after the break, late on); and what
     * happened worth a word (an early goal, a comeback, a big save or great finish, the referee's first booking), each in
     * its turn. Each under its own switch (Stats to show); never in the small window, over an alert or just after a goal.
     */
    private void labTick(Game g, long now) {
        if (g == null || g.id == null || small || preview || hidden || !boardUp()) return;
        int minute = boardMinute;
        boolean live = g.state == Game.LIVE && !g.halftime;
        if (labShown.size() > 300) labShown.clear();
        // The weather touch, the sky as it is now: its minute kept open (within its few minutes) until FotMob has a sky.
        com.gathin.broadcast.BoardFx.Sky sky = labSky.get(g.id);
        if (live && minute >= 0 && sky != null && statOn(c, "weather") && com.gathin.broadcast.BoardFx.weatherDue(g.id, minute, labShown)) {
            bug.weather(sky);
        }
        // The stats wait: something out beside the board, a goal just in, the scores ahead of the picture.
        if (!statsSideOn(c) || dropping || lineupsUp() || statsUp() || bug.closing() || stories.busy() || comingUp.busy()) return;
        if (now - goalShownAt < 90_000L || screen.ahead(now)) return;
        // The quick line after a card or a substitution, its fouls as the picture has them.
        if (quick != null) {
            Object[] q = quick;
            quick = null;
            if (quickOut(g, q, now)) return;
        }
        String hc = code(g.home, g.homeName), ac = code(g.away, g.awayName);
        // The momentum wave once a half: FotMob's momentum as it stood at the moment on the picture, its minutes up to the
        // one before the board's (a minute's pressure before a goal is no hint of it).
        if (live && minute >= 0 && statOn(c, "momentum") && g.id.equals(labFor)) {
            List<int[]> mom = labMomentumNow();
            String[] w = mom == null ? null : BoardLab.wave(mom, minute - 1, hc, ac);
            if (w != null && com.gathin.broadcast.BoardFx.waveDue(g.id, minute, labShown) != null) {
                showStats(java.util.Collections.singletonList(w));
                return;
            }
        }
        // The Lab stats' own moments.
        String slot = BoardLab.slot(g.state, g.halftime, minute);
        if (slot != null && labShown.add(g.id + "|" + slot)) {
            List<String[]> pick = BoardLab.pick(slot, labStatsNow(g, minute));
            pick.removeIf(st -> !statOn(c, BoardLab.statKey(st[0])));
            if (!pick.isEmpty()) {
                showStats(pick);
                return;
            }
        }
        // What happened worth a word, in turn.
        for (int i = 0; i < labQueue.size(); i++) {
            String[] q = labQueue.get(i);
            if (!g.id.equals(q[0])) continue;
            labQueue.remove(i);
            String[] st = java.util.Arrays.copyOfRange(q, 1, q.length);
            if (statOn(c, BoardLab.statKey(st[0]))) showStats(java.util.Collections.singletonList(st));
            return;
        }
        labQueue.removeIf(q -> !g.id.equals(q[0]));
        if (!g.id.equals(labFor)) return;
        // A big save or a great finish once the picture has shown it (its minute over on the board's clock, a goal on the
        // board), never as FotMob has it: the picture runs behind (AsSeen). One gone stale is dropped.
        if (statOn(c, "shots")) {
            String[] shot = com.gathin.broadcast.MatchStats.shotMoment(labShotsNow, labShots, picture, labFirstSeen, labHomeTeamId);
            if (shot != null) {
                showStats(java.util.Collections.singletonList(shot));
                return;
            }
        }
        // The referee's first booking, with the cards so far, once the picture has shown them.
        int[] cards = labCardsNow();
        if (cards != null && cards[0] + cards[1] > 0 && labMatch != null && !labMatch.referee.isEmpty() && labShown.add(g.id + "|referee")) {
            String[] ref = com.gathin.broadcast.MatchStats.refCards(labMatch.referee, cards[0], cards[1]);
            if (ref != null && statOn(c, "referee")) showStats(java.util.Collections.singletonList(ref));
        }
    }

    /**
     * A stats moment's stats now: statsFor's, as they stood at the moment on the picture (statsNow), each under its own
     * switch (the settings' Stats to show).
     */
    private List<String[]> statsPick(String slot) {
        List<String[]> pick = statsFor(slot, statsNow());
        pick.removeIf(st -> !statOn(c, BoardLab.statKey(st[0])));
        return pick;
    }

    // ---- a quick line after a card or a substitution (SideStats.afterCard, afterSubs), as the TV's ----------------------

    /** The quick line waiting after a card's or a substitution's pop-up: {game, red card, card (else subs), side, nth, since}. */
    private Object[] quick;
    /** When the last quick line came out (-1: none yet); how many have (tests). */
    private long quickAt = -1;
    int quicksShown;

    /**
     * A card's or a substitution's pop-out for the board's game just went: its quick line comes next, where the stats come
     * out, once nothing else is out (at most one each SideStats.QUICK_EVERY_MS, under "After cards and subs").
     */
    void after(Drop d, long now) {
        if (d == null || !d.own || mode != FOOTBALL_MODE || lastId.isEmpty() || d.side < 1 || d.side > 2) return;
        boolean red = "RED CARD".equals(d.chip), card = red || "YELLOW CARD".equals(d.chip);
        if (!card && !"SUBSTITUTION".equals(d.chip)) return;
        if (!statsSideOn(c) || !statOn(c, com.gathin.broadcast.SideStats.AFTER) || !com.gathin.broadcast.SideStats.quickDue(now, quickAt)) return;
        quick = new Object[]{lastId, red, card, d.side, d.nth, now};
    }

    /** The quick line out now if it says anything (true: out); let go when it does not, or has waited too long. */
    private boolean quickOut(Game g, Object[] q, long now) {
        if (g == null || !q[0].equals(g.id) || now - (Long) q[5] > com.gathin.broadcast.SideStats.QUICK_WAIT_MS
                || !com.gathin.broadcast.SideStats.quickDue(now, quickAt)) return false;
        String[] line = quickLine(g, (Boolean) q[1], (Boolean) q[2], (Integer) q[3], (Integer) q[4], statsNow());
        if (line == null) return false;
        showStats(java.util.Collections.singletonList(line), true);
        quickAt = now;
        quicksShown++;
        return true;
    }

    /** Pure: the quick line after a side's card (its place among them, its side's fouls as read) or substitution; null: none. */
    static String[] quickLine(Game g, boolean red, boolean card, int side, int nth, Map<String, String[]> by) {
        if (g == null) return null;
        String team = side == 2 ? (g.awayName != null && !g.awayName.isEmpty() ? g.awayName : g.away)
                : (g.homeName != null && !g.homeName.isEmpty() ? g.homeName : g.home);
        if (card) return com.gathin.broadcast.SideStats.afterCard(team, red, nth, com.gathin.broadcast.SideStats.fouls(by, side));
        return com.gathin.broadcast.SideStats.afterSubs(team, nth, g.period > 2);
    }

    // ---- the story cards (BoardStories) ------------------------------------------------------------------------------

    /** The board's own game as last drawn on the picture (the story cards'). */
    private Game storyGame;

    private BoardStories.Host storiesHost() {
        return new BoardStories.Host() {
            @Override public Game game() {
                Game g = storyGame;
                return mode == FOOTBALL_MODE && g != null && g.id != null && g.id.equals(lastId) ? g : null;
            }

            @Override public boolean boardUp() {
                return ScoreBoard.this.boardUp();
            }

            @Override public boolean clear() {
                return !small && !preview && !hidden && view.getVisibility() == View.VISIBLE && view.getAlpha() > 0f
                        && stories.view.getParent() != null && frameW > 0 && frameH > 0;
            }

            @Override public boolean busy() {
                return dropping || cur.isOut() || statsUp() || lineupsUp() || mapView != null || bug.closing()
                        || why.getVisibility() == View.VISIBLE || introBusy.getAsBoolean() || play.holding(System.currentTimeMillis())
                        || replayAway || view.getAlpha() < 1f || comingUp.busy();
            }

            @Override public com.gathin.broadcast.AsSeen.Picture picture() {
                return picture;
            }

            @Override public Espn.Summary summary() {
                Game g = game();
                return g != null && g.id.equals(sumFor) ? lastSum : null;
            }

            @Override public FotMob.Match match() {
                Game g = game();
                return g != null && g.id.equals(labFor) ? labMatch : null;
            }

            @Override public android.graphics.Rect frame() {
                return new android.graphics.Rect(frameX, frameY, frameX + frameW, frameY + frameH);
            }

            @Override public android.graphics.Rect board() {
                if (!ScoreBoard.this.boardUp()) return new android.graphics.Rect();
                int x = boardX - frameX, y = boardY - frameY;
                return new android.graphics.Rect(x, y, x + boardW(), y + boardH());
            }

            @Override public com.gathin.broadcast.StoryArt.Look look() {
                OverlayBug.StripLook s = bug.stripLook();
                return com.gathin.broadcast.StoryArt.Look.of(s.ground, s.ink, s.dim, s.block, s.light, mapHome, mapAway);
            }

            @Override public Bitmap crest(boolean home) {
                return home ? bug.homeCrest : bug.awayCrest;
            }

            @Override public boolean photos() {
                return fotmobOn(c);
            }

            @Override public void place(com.gathin.broadcast.StoryView v, int x, int y, int w, int hh) {
                ViewGroup.LayoutParams p = v.getLayoutParams();
                FrameLayout.LayoutParams l = p instanceof FrameLayout.LayoutParams ? (FrameLayout.LayoutParams) p
                        : new FrameLayout.LayoutParams(w, hh, android.view.Gravity.TOP | android.view.Gravity.START);
                l.width = w;
                l.height = hh;
                l.leftMargin = x;
                l.topMargin = y;
                l.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
                v.setLayoutParams(l);
            }

            @Override public boolean still() {
                return com.gathin.tvhomephone.glass.Motion.reduced(c);
            }

            @Override public String popPlace() {
                return notifyPlace(c, boardAtTop());
            }

            @Override public Bitmap compLogo() {
                return bug.comp;
            }

            @Override public com.gathin.broadcast.LivePopUpView.Sound sound(String kind) {
                // the live table is a detailed panel: the pop-up sound chosen for those (Rush by default), in and out
                if (!com.gathin.broadcast.Stories.TABLE.equals(kind)) return null;
                return in -> {
                    if (PlayerIntro.swishOn(c)) com.gathin.broadcast.Sfx.play(c, PlayerIntro.popSfx(c, true, in), 0f, 0.7f);
                };
            }
        };
    }

    // ---- Coming up (BoardComingUp) ------------------------------------------------------------------------------------

    private BoardComingUp.Host comingUpHost() {
        return new BoardComingUp.Host() {
            @Override public Game game() {
                Game g = storyGame;
                return mode == FOOTBALL_MODE && g != null && g.id != null && g.id.equals(lastId) ? g : null;
            }

            @Override public boolean clear() {
                return !small && !preview && !hidden && view.getVisibility() == View.VISIBLE && comingUp.view.getParent() != null
                        && frameW > 0 && frameH > 0;
            }

            @Override public boolean busy() {
                return dropping || cur.isOut() || statsUp() || lineupsUp() || mapView != null || bug.closing()
                        || why.getVisibility() == View.VISIBLE || introBusy.getAsBoolean() || play.holding(System.currentTimeMillis())
                        || replayAway || view.getAlpha() < 1f || stories.busy();
            }

            @Override public com.gathin.broadcast.ComingUpCollageView.Place place() {
                return collagePlace;
            }
        };
    }

    /** The collage poster's place: where the notifications go for the board where it is, on the picture, clear of the board. */
    private final com.gathin.broadcast.ComingUpCollageView.Place collagePlace = new com.gathin.broadcast.ComingUpCollageView.Place() {
        @Override public int frameHeight() {
            return frameH;
        }

        @Override public int[] at(int w, int h) {
            if (frameW <= 0 || frameH <= 0) return new int[]{0, 0};
            int[] at = com.gathin.broadcast.PopUps.at(notifyPlace(c, boardAtTop()), frameW, frameH, boardX - frameX, boardY - frameY, boardW(),
                    boardH(), w, h);
            return new int[]{frameX + at[0], frameY + at[1]};
        }
    };

    /**
     * One of the board's own pop-ups up now (an alert popped up on screen, the stats, a story card, the match card, Coming
     * up, the fixture poster): a live plate (PlayerIntro) waits for it rather than cover it.
     */
    boolean popUpsOut() {
        return pop.isOut() || statsUp() || stories.busy() || cardView.busy() || comingUp.busy() || posterUp();
    }

    /** The stats out now, beside the board or popped up on screen. */
    boolean statsUp() {
        return stats.isOut() || statsPop.isOut() || posterUp();
    }

    /** The stats out now back in (beside the board or popped up on screen); then() once they are away (at once when none are). */
    private void foldStats(Runnable then) {
        BoardStats out = statsPop.isOut() ? statsPop : stats;
        if (out == statsPop && stats.isOut()) stats.fold(null);
        out.fold(then);
    }

    /** Whether the stats pop up on screen now, where the notifications do: chosen so, and the host has a place for them. */
    boolean statsOnScreen() {
        return popsOnScreen() && statsPop.getParent() != null;
    }

    /** These stats out beside the board now, in its look (or, with the notifications on screen, where they pop up). */
    private void showStats(List<String[]> pick) {
        showStats(pick, false);
    }

    /** quick: the quick line after a card or a substitution (a quick pop-up for its sound; the stats a detailed one). */
    private void showStats(List<String[]> pick, boolean quick) {
        if (changed != null) changed.run();
        // Pop-ups on screen in the broadcast look: the stats as its panels, in line with the pop-ups
        if (statsOnScreen() && broadcastPops()) {
            statsPanels(pick, quick);
            return;
        }
        BoardStats v = stats;
        if (statsOnScreen()) {
            v = statsPop;
            popStats(pick);
        } else {
            stats.place(bug.stripLook(), unit() * TEXT, nearTuck(), sideLeft, 0);
            stats.alone(false);
            beside(stats, stats.widthFor(pick, boardH(), shortRoom(boardH(), sideMax)), false);
        }
        v.show(pick, quick);
        BoardStats shown = v;
        // a player's picture (FotMob's), off the main thread, drawn as it comes (his initials until then)
        for (String[] s : pick) {
            if (!"player".equals(com.gathin.broadcast.SideStats.kind(s)) || s.length < 6 || shown.hasPhoto(s[5]) || !fotmobOn(c)) continue;
            String name = s[5];
            App.io.execute(() -> {
                Bitmap b = null;
                try {
                    b = fotmobPhoto(c, FotMob.playerId(name));
                } catch (RuntimeException ignored) {
                    // his initials then
                }
                Bitmap got = b;
                if (got != null) App.main.post(() -> shown.photo(name, got));
            });
        }
    }

    /**
     * The stats as a pop-up on screen, where the family put the notifications for a board where this one is (PopUps.at):
     * at the board's strip height, each page hugging its stat as beside the board, inside the safe area, clear of it.
     */
    private void popStats(List<String[]> pick) {
        int hh = popHeight(), room = Math.max(1, Math.round(frameW * (1f - 2 * com.gathin.broadcast.PopUps.SAFE)));
        statsPop.place(bug.stripLook(), unit() * TEXT, 0, false, 0);
        statsPop.detach(true, !boardAtTop(), com.gathin.tvhomephone.glass.Motion.reduced(c));
        statsOnScreen(Math.min(room, statsPop.widthFor(pick, hh, room)), hh);
    }

    /** The stats' pop-up, w x hh, where the family put the notifications for the board where it is: clear of it. */
    private void statsOnScreen(int w, int hh) {
        if (frameW <= 0 || frameH <= 0) return;
        boolean top = boardAtTop();
        String place = notifyPlace(c, top);
        int[] at = com.gathin.broadcast.PopUps.at(place, frameW, frameH, boardX - frameX, boardY - frameY, boardW(), boardH(), w, hh);
        statsPop.detach(true, com.gathin.broadcast.PopUps.slidesUp(at[1], hh, frameH), com.gathin.tvhomephone.glass.Motion.reduced(c));
        statsPop.unfoldFrom(com.gathin.broadcast.PopUps.unfoldsFromRight(place, top, at[0], w, frameW));
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) statsPop.getLayoutParams();
        int left = frameX + at[0], topPx = frameY + at[1];
        if (l.width == w && l.height == hh && l.leftMargin == left && l.topMargin == topPx) return;
        l.width = w;
        l.height = hh;
        l.leftMargin = left;
        l.topMargin = topPx;
        statsPop.setLayoutParams(l);
    }

    /** Previews and tests: these stats out now, where they come out (beside the board, or popped up with the notifications). */
    void previewStats(List<String[]> pick) {
        if (pick != null && !pick.isEmpty()) showStats(pick);
    }

    /** Where the stats out now are in the player's layout (tests): the pop-up's, else beside the board in view; empty when none are. */
    android.graphics.Rect statsAt() {
        android.graphics.Rect r = new android.graphics.Rect();
        BoardStats v = statsPop.isOut() ? statsPop : stats.isOut() ? stats : null;
        if (v == null) return r;
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
        r.set(l.leftMargin, l.topMargin, l.leftMargin + l.width, l.topMargin + l.height);
        return r;
    }

    /** The game's summary read again now and then (off the main thread): its stats and facts, the added time put up. */
    private void readStats(Game g, long now) {
        if (g == null || g.id == null || g.slug == null || statsReading) return;
        // A shootout: every ten seconds. While VAR checks, every half a minute: its decision comes out of the board soon after.
        // In play: every half minute, so a substitution is known soon after it is made; just after the channel showed one:
        // every few seconds until it is in the data (SubsTiming).
        boolean ending = g.state == Game.LIVE && screen.nearEnd(now);
        long every = pensDue(g) ? PENS_READ_MS
                : now < subsSeenUntil || now < penaltyUntil ? com.gathin.broadcast.SubsTiming.SEEN_READ_MS
                : ending ? com.gathin.broadcast.MatchEnd.FAST_SUMMARY_MS
                : g.state == Game.LIVE || VarExplained.checking(g.id, now) ? Math.min(com.gathin.broadcast.SubsTiming.LIVE_READ_MS, readEvery(boardMinute))
                : readEvery(boardMinute);
        if (g.id.equals(statsFor) && now - statsReadAt < every) return;
        statsReadAt = now;
        statsReading = true;
        String id = g.id, slug = g.slug;
        String homeCode = code(g.home, g.homeName), awayCode = code(g.away, g.awayName);
        int state = g.state;
        boolean fotmob = fotmobOn(c), varOn = varExplained(c);
        String homeName = g.homeName, awayName = g.awayName;
        long kickoff = g.kickoff;
        boolean last = state == Game.POST;
        App.io.execute(() -> {
            Espn.Summary sum = null;
            try {
                sum = Espn.summary(slug, id, every - 5_000L);
            } catch (RuntimeException ignored) {
                // another time
            }
            Espn.Summary got = sum;
            boolean recoloured = Espn.wornRead(c, id, got);
            Object[] pen = penaltyLook(g, got, state);
            Map<String, String[]> by = got == null ? new HashMap<>() : statsOf(got, state, homeCode, awayCode);
            // FotMob's figures on top: expected goals, big chances, ratings, who is on top, its player of the match.
            FotMob.Match fm = null;
            // Before kick-off only in its last quarter of an hour: the head to head and each side's run for its stats.
            if (fotmob && (state != Game.PRE || kickoff - System.currentTimeMillis() <= PRE_STATS_MS + 5 * 60_000L)) {
                // Near the end its status read sooner (its full time for the whistle).
                fm = FotMob.forGame(id, homeName, awayName, kickoff, ending ? com.gathin.broadcast.MatchEnd.FAST_SUMMARY_MS : FotMob.READ_FRESH_MS);
                if (fm != null) {
                    by.putAll(FotMob.statsOf(fm, homeCode, awayCode));
                    by.putAll(BoardLab.before(fm, homeCode, awayCode));
                    // and the rest FotMob has, as Homefield TV's: who's on top, spells, since the goal, the xG story, the map
                    by.putAll(BoardLab.more(fm, by, homeCode, awayCode, homeName == null || homeName.isEmpty() ? homeCode : homeName,
                            awayName == null || awayName.isEmpty() ? awayCode : awayName, state == Game.PRE, last, g.halftime));
                    // who's on top says what the momentum's own line did, and more
                    if (by.containsKey("Who's on top")) by.remove("Momentum");
                }
            }
            FotMob.Match read = fm;
            // Before kick-off: the facts under the board from this read (PreKickBoard), nothing more read for them
            List<com.gathin.broadcast.PreFacts.Fact> preFacts = state == Game.PRE && got != null
                    ? PreKickBoard.facts(c, g, got, fm, System.currentTimeMillis()) : null;
            boolean preLineups = got != null && !got.homeLineup.isEmpty() && !got.awayLineup.isEmpty();
            List<VarExplained.Seen> var = got == null ? null : VarExplained.scan(got.varLines);
            // The commentary gone on past its latest VAR check (play restarted): the check out of the board comes off.
            boolean movedOn = got != null && com.gathin.broadcast.VarCheck.movedOn(got.varLines);
            // FotMob's live commentary while the game is on: the quick VAR checks that change nothing have a line only there.
            List<VarExplained.Seen> ltc = null;
            if (fm != null && fm.ticker && state == Game.LIVE && varOn) {
                List<String[]> tick = FotMob.ticker(fm.id);
                if (tick != null) ltc = VarExplained.notInEspn(VarExplained.ticker(tick, got == null ? null : got.varLines), var);
            }
            List<VarExplained.Seen> ltcSeen = ltc;
            // What the read could give away (its latest moment, FotMob's goals), for what waits for the picture (AsSeen).
            int upTo = Math.max(fm == null ? -1 : com.gathin.broadcast.AsSeen.latest(fm.shotsRaw, fm.events),
                    got == null ? -1 : com.gathin.broadcast.AsSeen.latestMinute(got.events, 0));
            int[] fg = fm == null ? new int[]{-1, -1} : com.gathin.broadcast.AsSeen.goals(fm.shotsRaw, fm.homeTeamId);
            App.main.post(() -> {
                statsReading = false;
                if (got != null) {
                    // the lower third's: who made a goal, the players' numbers and places
                    ltFor = id;
                    ltEvents = new ArrayList<>(got.events);
                    if (!got.homeLineup.isEmpty()) ltHomeRows = new ArrayList<>(got.homeLineup);
                    if (!got.awayLineup.isEmpty()) ltAwayRows = new ArrayList<>(got.awayLineup);
                }
                com.gathin.broadcast.AsSeen.Stamp st = stamp(g, System.currentTimeMillis(), upTo, fg[0], fg[1]);
                if (recoloured) Espn.wornOn(g);   // the kits they wear in this game, from the next look on
                // the red cards in this read (second yellows too, less any VAR took back), on the board once the picture
                // reaches its latest red card's minute
                if (got != null && id.equals(lastId)) {
                    reds.read(id, stamp(g, st.at, com.gathin.broadcast.RedCards.latest(got.events), -1, -1), got.events);
                }
                // A penalty given (its card out until the kick) and VAR's checks and decisions: once the picture reaches this read.
                if (pen != null) held.add(id, st, () -> penaltyRead(g, (String) pen[0], (Drop[]) pen[1]));
                if (read != null) fotmobRead(g, read, st);
                // When the half is over on the picture (Whistle): FotMob's status, the minutes added, for the board's game.
                if (id.equals(lastId)) {
                    com.gathin.broadcast.Whistle w = screen.whistle();
                    if (read != null) {
                        w.fotmob(read.readAt > 0 ? read.readAt : st.at, id, read.status);
                        for (int i = 0; i < 4; i++) if (read.added[i] > 0) w.added(id, i + 1, read.added[i]);
                    }
                    if (got != null) for (int i = 0; i < 4; i++) if (got.added[i] > 0) w.added(id, i + 1, got.added[i]);
                }
                if (movedOn) varHeld.add(id, st, () -> varOn(id));
                if (var != null) varFromEspn(g, var, st);
                if (ltcSeen != null) varFromTicker(g, ltcSeen, st);
                // Another game: the reads before it go.
                if (!id.equals(statsFor)) {
                    statsReads.clear();
                    addedReads.clear();
                }
                if (got == null) {
                    if (!by.isEmpty()) {
                        statsFor = id;
                        statsReads.add(st, by);
                        addedReads.add(addedStamp(st), addedUp.clone());
                    }
                    return;
                }
                if (!id.equals(statsFor)) addedUp = new int[]{-1, -1, -1, -1};
                for (int i = 0; i < 4; i++) if (got.added[i] > 0) addedUp[i] = got.added[i];
                addedReads.add(addedStamp(st), addedUp.clone());
                if (!by.isEmpty()) statsReads.add(st, by);
                statsFor = id;
                lastSum = got;
                sumFor = id;
                preKick.facts(id, preFacts, preLineups);
                pensRead(id, got, System.currentTimeMillis(), last);
                yellowsRead(g, got);
                // the match extras: this read and FotMob's, once the picture has reached them (BoardExtras)
                extras.read(c, g, got, read, st);
            });
        });
    }

    // ---- under the board: a penalty shootout; the milestones on the pop-outs -----------------------------------------

    /** A shootout's kicks as read for one game, each side's with when each came; whether the last read was after it ended. */
    private final List<Boolean> pensHome = new ArrayList<>(), pensAway = new ArrayList<>();
    private final List<Long> pensHomeAt = new ArrayList<>(), pensAwayAt = new ArrayList<>();
    private String pensFor = "", pensEndFor = "", pensShownFor = "";
    private boolean pensFinal;
    private long pensEndAt;
    /** The kicks the strip shows (to pop the newest in): for which shootout, how many a side. */
    private int pensShownHome, pensShownAway;
    /** The game's summary read last (its line-ups for ESPN's player ids, its table for the matchweek), and for which game. */
    private Espn.Summary lastSum;
    private String sumFor = "";
    /** The yellow cards seen ("E|…" keys) and the games read for them; those waiting for the picture: {minute, Drop}. */
    private final Set<String> yellowsSeen = new java.util.HashSet<>(), yellowGames = new java.util.HashSet<>();
    private final ArrayDeque<Object[]> yellowsWaiting = new ArrayDeque<>();
    /** The goals whose scorer's season has been asked for, and the games seen for it. */
    private final Set<String> milestoneAsked = new java.util.HashSet<>(), milestoneGames = new java.util.HashSet<>();
    /** Each player's season read for a game, "game|player": {goals, yellow cards, tonight in it 1/0}, or none (empty). */
    private static final Map<String, int[]> SEASONS = new HashMap<>();
    /** The shootout's test under the board: from when, until when. */
    private long pensTestFrom, pensTestUntil;

    /**
     * Pure: whether a game is in its penalty shootout: ESPN's fifth period, or its words say so while it is on.
     */
    static boolean inShootout(Game g) {
        if (g == null || g.state != Game.LIVE) return false;
        if (g.period >= 5) return true;
        String d = g.detail == null ? "" : g.detail.toLowerCase(Locale.ROOT);
        return d.contains("pen") || d.contains("shootout");
    }

    /** Whether the game's summary is wanted often: in its shootout, or just over with the shootout's last read not in. */
    private boolean pensDue(Game g) {
        if (inShootout(g)) return true;
        return g.state == Game.POST && g.id != null && g.id.equals(pensFor) && !pensFinal && !(pensHome.isEmpty() && pensAway.isEmpty());
    }

    /** A summary read (main thread): its shootout's kicks, each new one kept with when it came. */
    private void pensRead(String id, Espn.Summary s, long at, boolean last) {
        if (!id.equals(pensFor)) {
            pensFor = id;
            pensHome.clear();
            pensAway.clear();
            pensHomeAt.clear();
            pensAwayAt.clear();
            pensFinal = false;
        }
        Shootout.arrived(pensHome, pensHomeAt, Shootout.kicks(s.homePens), at);
        Shootout.arrived(pensAway, pensAwayAt, Shootout.kicks(s.awayPens), at);
        if (last && !(pensHome.isEmpty() && pensAway.isEmpty())) pensFinal = true;
    }

    /**
     * What the strip under the board shows now, in the board's look: a shootout's kicks as the picture shows them (a
     * test's made-up ones); nothing in the small window, the preview, while the line-ups are out or with no room below
     * the board.
     */
    private void underNow(Game g, OverlayBug.Look l, long now) {
        if (l == null || l.f1 || small || preview || hidden || lineupsUp() || !boardUp()) {
            under.away();
            bug.pens(null, null);
            return;
        }
        under.clubs(l.home, l.away, l.homeColour, l.awayColour, bug.homeCrest, bug.awayCrest);
        if (now < pensTestUntil) {
            List<Boolean>[] k = Shootout.test(now - pensTestFrom);
            if (!pensOut("TEST", k[0], k[1])) {
                under.away();
                bug.pens(null, null);
            }
            return;
        }
        if (g == null || !pensNow(g, now)) {
            under.away();
            bug.pens(null, null);
        }
    }

    /** The shootout under the board for g, its kicks in step with the picture; false when there's none to show. */
    private boolean pensNow(Game g, long now) {
        if (g.id == null || !pensOn(c)) return false;
        boolean ours = g.id.equals(pensFor), on = inShootout(g);
        if (g.state == Game.POST) {
            if (!ours || pensHome.isEmpty() && pensAway.isEmpty()) return false;
            // Over on the screen: it stays a minute, then goes with the board.
            if (!g.id.equals(pensEndFor)) {
                pensEndFor = g.id;
                pensEndAt = now;
            }
            on = now - pensEndAt < PENS_STAY_MS;
        }
        if (!on) return false;
        long seen = now - screen.behind();
        List<Boolean> hk = ours ? Shootout.shown(pensHome, pensHomeAt, seen) : new ArrayList<>();
        List<Boolean> ak = ours ? Shootout.shown(pensAway, pensAwayAt, seen) : new ArrayList<>();
        return pensOut(g.id, hk, ak);
    }

    /**
     * These kicks under the board: the newest popping in with the swish (none for those there when it came). The games
     * that have it (BoardFx.pensInClock, as the TV's) show them beside the clock on the board instead, in a tab of their
     * own, each new kick in with the swish.
     */
    private boolean pensOut(String key, List<Boolean> hk, List<Boolean> ak) {
        if (bug.pensInClock()) {
            boolean fresh = key.equals(pensShownFor) && (hk.size() > pensShownHome || ak.size() > pensShownAway);
            pensShownFor = key;
            pensShownHome = hk.size();
            pensShownAway = ak.size();
            under.away();
            bug.pens(hk, ak);
            if (fresh) swishIn();
            return true;
        }
        bug.pens(null, null);
        if (!placeUnder(Math.max(5, Math.max(hk.size(), ak.size())))) return false;
        int newSide = -1, newIndex = -1;
        if (!key.equals(pensShownFor)) {
            pensShownFor = key;
        } else {
            if (ak.size() > pensShownAway) {
                newSide = 1;
                newIndex = ak.size() - 1;
            }
            if (hk.size() > pensShownHome) {
                newSide = 0;
                newIndex = hk.size() - 1;
            }
        }
        pensShownHome = hk.size();
        pensShownAway = ak.size();
        under.pens(Shootout.dots(hk, ak), Shootout.scored(hk), Shootout.scored(ak), newSide, newIndex);
        return true;
    }

    /**
     * The strip under the board placed for a shootout of so many dots a row: its top tucked under the board's foot (a
     * little apart under a pill), as wide as its dots; drawn smaller rather than past the screen's edge. False when
     * there's no room below.
     */
    private boolean placeUnder(int dots) {
        float u = unit(), dp = c.getResources().getDisplayMetrics().density;
        int bh = boardH(), bw = boardW(), most = bw + Math.max(0, roomRight);
        OverlayBug.StripLook look = bug.stripLook();
        int need = BoardUnder.pensWidth(u, dots);
        if (need > most) u = Math.max(u * 0.6f, u * most / (float) need);
        int w = Math.min(BoardUnder.pensWidth(u, dots), Math.max(most, bw));
        int h = BoardUnder.heightFor(BoardUnder.PENS, u);
        int into = look.apart ? -Math.round(3 * dp) : Math.round(Math.min(8 * dp, bh * look.round)) + 1;
        if (roomBelow < h - into) return false;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) under.getLayoutParams();
        int top = head + bh - into;
        if (lp.width != w || lp.height != h || lp.leftMargin != boardAt || lp.topMargin != top) {
            lp.width = w;
            lp.height = h;
            lp.leftMargin = boardAt;
            lp.topMargin = top;
            under.setLayoutParams(lp);
        }
        under.place(look, u, bw);
        return true;
    }

    // ---- milestones ------------------------------------------------------------------------------------------------

    /** ESPN's id for a player of the board's game by his name and side, from its line-ups read last; null when not known. */
    private String athlete(Game g, String name, String side) {
        if (lastSum == null || g == null || g.id == null || !g.id.equals(sumFor)) return null;
        List<String[]> lineup = "home".equals(side) ? lastSum.homeLineup : "away".equals(side) ? lastSum.awayLineup : null;
        return Milestones.athleteId(lineup, name, Espn.P_NAME, Espn.P_SHORT, Espn.P_ID);
    }

    /**
     * Each new goal of the board's game (as the scores have it, ahead of the picture): its scorer's season looked up now,
     * off the main thread, so his caption has it when the picture gets there. Those before the board came up: never.
     */
    private void prefetchGoals(Game g) {
        if (!milestonesOn(c) || g.id == null || !g.id.equals(sumFor) || lastSum == null) return;
        boolean first = milestoneGames.add(g.id);
        for (String[] goal : g.goals) {
            if (goal.length < 4 || !milestoneAsked.add(goal[0]) || first) continue;
            if (milestoneAsked.size() > 400) milestoneAsked.clear();
            if (goal.length > 4 && "og".equals(goal[4])) continue;
            String aid = athlete(g, goal[1], goal[3]);
            if (aid == null) continue;
            String slug = g.slug, id = g.id, league = g.leagueName;
            App.io.execute(() -> seasonOf(slug, id, league, aid));
        }
    }

    /** A goal's milestone, looked up off the main thread: {"3rd of the season", TAG_GOAL}, or null for none. */
    private java.util.concurrent.Callable<Object[]> goalMilestone(Game g, String[] goal) {
        if (!milestonesOn(c) || g == null || g.id == null || goal == null || goal.length < 4) return null;
        if (goal.length > 4 && "og".equals(goal[4])) return null;
        int inGame = Milestones.inGame(g.goals, goal[0], goal[1]);
        String aid = inGame >= 2 ? null : athlete(g, goal[1], goal[3]);
        String slug = g.slug, id = g.id, league = g.leagueName;
        return () -> {
            int season = -1;
            boolean counted = false;
            int[] s = aid == null ? null : seasonOf(slug, id, league, aid);
            if (s != null && s.length == 3) {
                season = s[0];
                counted = s[2] == 1;
            }
            String t = Milestones.goal(inGame, Milestones.seasonWithTonight(season, counted, inGame), false);
            return t.isEmpty() ? null : new Object[]{t, BoardDrop.TAG_GOAL};
        };
    }

    /** A player's season in the game's competition (off the main thread), read once a game: null when ESPN has none. */
    private static int[] seasonOf(String slug, String gameId, String league, String athleteId) {
        String key = gameId + "|" + athleteId;
        synchronized (SEASONS) {
            if (SEASONS.containsKey(key)) {
                int[] had = SEASONS.get(key);
                return had == null || had.length == 0 ? null : had;
            }
        }
        org.json.JSONObject o = Espn.athleteOverview(slug, athleteId);
        int[] s = o == null ? null : Milestones.season(o, gameId, Espn.name(slug), league == null ? "" : league);
        synchronized (SEASONS) {
            if (SEASONS.size() > 200) SEASONS.clear();
            // Not read (no answer): asked again next time; read with no figures: none for the game.
            if (o != null) SEASONS.put(key, s == null ? new int[0] : s);
        }
        return s;
    }

    /**
     * A summary read (main thread): each new yellow card of the board's game where the competition counts them; its
     * player's yellows this season looked up, and out beside the board once the picture has shown it, only when it says
     * something (one more and he's banned; banned for the next game). Those before the board came up: never.
     */
    private void yellowsRead(Game g, Espn.Summary s) {
        if (g.id == null) return;
        boolean own = g.id.equals(lastId) && mode == FOOTBALL_MODE, first = yellowGames.add(g.id);
        for (int i = 0; i < s.events.size(); i++) {
            String[] e = s.events.get(i);
            if (e.length < 5 || !"yellow card".equalsIgnoreCase(e[1])) continue;
            if (!yellowsSeen.add(e[4]) || first) continue;
            // its place among its side's yellows so far (the quick line after it)
            int nth = com.gathin.broadcast.SideStats.countUpTo(s.events, i, 3, e[3], 1, "yellow card");
            if (yellowsSeen.size() > 400) yellowsSeen.clear();
            if (!own || small || !milestonesOn(c) || !shows(c, FOOTBALL) || !Milestones.counts(g.slug)) continue;
            String aid = athlete(g, e[2], e[3]);
            if (aid == null) continue;
            int played = 0;
            String team = "home".equals(e[3]) ? g.homeId : g.awayId;
            for (String[] row : s.table) if (row.length > 4 && row[0].equals(team)) played = parse(row[4]);
            int week = Milestones.matchweek(played, java.util.Calendar.getInstance());
            String slug = g.slug, id = g.id, league = g.leagueName;
            int minute = cardMinute(e[0]);
            App.io.execute(() -> {
                int[] season = seasonOf(slug, id, league, aid);
                if (season == null || season.length < 3) return;
                int yellows = Milestones.seasonWithTonight(season[1], season[2] == 1, 1);
                int kind = Milestones.yellow(slug, yellows, week);
                if (kind == Milestones.NONE) return;
                App.main.post(() -> {
                    if (!running || !id.equals(lastId)) return;
                    Drop d = yellowDrop(g, e, kind);
                    d.nth = nth;
                    d.homeCrest = bug.homeCrest;
                    d.awayCrest = bug.awayCrest;
                    yellowsWaiting.addLast(new Object[]{minute, d, id});
                });
            });
        }
    }

    /** The yellow cards waiting for the picture: out once the board's clock (in step with it) has passed their minute. */
    private void releaseYellows(Game g, String clock) {
        if (yellowsWaiting.isEmpty()) return;
        int m = minuteOfClock(clock);
        for (java.util.Iterator<Object[]> it = yellowsWaiting.iterator(); it.hasNext(); ) {
            Object[] w = it.next();
            if (g.id == null || !g.id.equals(w[2]) || g.state == Game.POST) {
                it.remove();
                continue;
            }
            if (m < 0 || m < (Integer) w[0] || g.halftime) continue;
            it.remove();
            if (!small) drop((Drop) w[1]);
        }
    }

    /** Pure: a card's minute as the board's clock passes it ("34'": 34; "45'+2'": 47); 0 when it has none. */
    static int cardMinute(String minute) {
        if (minute == null) return 0;
        String[] parts = minute.split("\\+");
        int base = firstNumber(parts[0]), extra = parts.length > 1 ? firstNumber(parts[1]) : 0;
        return base + extra;
    }

    /** Pure: a yellow card's pop-out with its ban's words: YELLOW CARD, the player and his minute, the tag. */
    static Drop yellowDrop(Game g, String[] e, int kind) {
        Drop d = new Drop();
        d.chip = "YELLOW CARD";
        d.colour = BoardDrop.CARD_YELLOW;
        d.own = true;
        d.side = "home".equals(e[3]) ? 1 : "away".equals(e[3]) ? 2 : 0;
        d.line = (e[2] + " " + e[0]).trim();
        d.tag = Milestones.yellowWords(kind);
        d.tagKind = kind == Milestones.BANNED ? BoardDrop.TAG_BAN : BoardDrop.TAG_WARN;
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        return d;
    }

    /** The substitutions seen, "game|minute|who came on": each slides out once, those before the board came up never. */
    private final Set<String> subsSeen = new java.util.HashSet<>(), subsGames = new java.util.HashSet<>();

    /** FotMob's game read (main thread): its VAR check on the board, and each new substitution beside it. */
    private void fotmobRead(Game g, FotMob.Match m, com.gathin.broadcast.AsSeen.Stamp st) {
        boolean own = g.id != null && g.id.equals(lastId) && mode == FOOTBALL_MODE;
        // FotMob's VAR events kept for VAR explained (the reason and the on-field call ESPN's words lack).
        VarExplained.fotmob(g.id, m.vars, m.reds);
        // Its check under way, its decisions: on the board once the picture has reached this read.
        if (own) varFromFotMob(g, m, st);
        // The minutes added FotMob has where ESPN's commentary has none (not every game has commentary).
        if (own) for (int i = 0; i < 4; i++) if (addedUp[i] <= 0 && m.added[i] > 0) addedUp[i] = m.added[i];
        if (own) {
            shotsFor = g.id;
            shots = new java.util.ArrayList<>(m.shots);
            refereeOut(g, m);
            labRead(g, m);
        }
        boolean first = subsGames.add(g.id);
        List<String[]> fresh = new java.util.ArrayList<>();
        // each substitution's count of its side's changes up to it (the quick line after it)
        java.util.Map<String[], Integer> used = new java.util.IdentityHashMap<>();
        for (int i = 0; i < m.events.size(); i++) {
            String[] e = m.events.get(i);
            if (!"Substitution".equals(e[0])) continue;
            if (e.length > 2) used.put(e, com.gathin.broadcast.SideStats.countUpTo(m.events, i, 2, e[2], 0, "substitution"));
            // known by its two players, never the minute (the data can put it right a minute later)
            if (!subsSeen.add(com.gathin.broadcast.SubsTiming.key(g.id, e)) || first) continue;
            if (subsSeen.size() > 400) subsSeen.clear();
            if (!own || small || !subsOn(c) || !shows(c, FOOTBALL)) continue;
            fresh.add(e);
        }
        // A club's changes in the same minute together: a double, triple or more on one OFF page and one ON page.
        for (List<String[]> group : SubsPage.group(fresh)) {
            int n = 0;
            for (String[] e : group) n = Math.max(n, used.containsKey(e) ? used.get(e) : 0);
            // a club's change of the same minute read after its first is still waiting: one pop-up for them all
            if (joinSubs(g, group, n)) continue;
            subsOut(g, group, n);
        }
    }

    /** A club's substitutions waiting to come out (subsOut, subDue): the rows they were made from, the game's id. */
    static final class SubsWait {
        final Drop drop;
        final String game;
        final long since = System.currentTimeMillis();
        List<String[]> rows;

        SubsWait(Drop drop, String game, List<String[]> rows) {
            this.drop = drop;
            this.game = game;
            this.rows = rows;
        }
    }

    /** Those waiting now (each let go as it comes out): a change of theirs read later joins them (joinSubs). */
    private final List<SubsWait> subsWaiting = new java.util.ArrayList<>();

    /**
     * A club's substitutions just read put with its own of the same minute still waiting to come out (SubsTiming.joins):
     * the double or triple change the data gave one read at a time said in one pop-up. Whether they were.
     */
    private boolean joinSubs(Game g, List<String[]> group, int used) {
        long now = System.currentTimeMillis();
        for (SubsWait w : subsWaiting) {
            if (!java.util.Objects.equals(w.game, g.id) || now - w.since > com.gathin.broadcast.SubsTiming.JOIN_MS
                    || !com.gathin.broadcast.SubsTiming.joins(group.get(0), w.rows.get(0))) continue;
            List<String[]> all = com.gathin.broadcast.SubsTiming.joined(w.rows, group, SubsPage.MOST);
            if (all == null) return false;
            Drop d = w.drop, made = subDrop(g, all);
            // the photos already found kept, the new players' looked for (off the main thread)
            SubsPage.carryFaces(d.subs, made.subs);
            d.subs = made.subs;
            d.title = made.title;
            d.line = made.line;
            d.nth = Math.max(d.nth, used);
            w.rows = all;
            SubsPage.Subs s = made.subs;
            String club = "1".equals(all.get(0)[2]) ? g.homeName : g.awayName;
            App.io.execute(() -> {
                for (int i = 0; i < s.on.length; i++) if (s.onFaces[i] == null) s.onFaces[i] = face(s.onFull[i], s.onIds[i], club);
                for (int i = 0; i < s.off.length; i++) if (s.offFaces[i] == null) s.offFaces[i] = face(s.offFull[i], s.offIds[i], club);
                App.main.post(() -> cur.postInvalidate());
            });
            return true;
        }
        return false;
    }

    /** One club's substitution(s) out beside the board, once every player's picture has been looked for (off the main thread). */
    private void subsOut(Game g, List<String[]> group, int used) {
        Drop d = subDrop(g, group);
        d.own = true;
        d.nth = used;
        for (java.util.Iterator<SubsWait> it = subsWaiting.iterator(); it.hasNext(); ) if (!java.util.Objects.equals(it.next().game, g.id)) it.remove();
        subsWaiting.add(new SubsWait(d, g.id, new java.util.ArrayList<>(group)));
        d.homeCrest = bug.homeCrest;
        d.awayCrest = bug.awayCrest;
        String club = "1".equals(group.get(0)[2]) ? g.homeName : g.awayName;
        SubsPage.Subs s = d.subs;
        String minute = group.get(0)[1];
        long known = System.currentTimeMillis();
        boolean[] out = {false};
        Runnable due = () -> {
            if (out[0]) return;
            out[0] = true;
            subDue(d, minute, known);
        };
        // at most PHOTO_WAIT_MS for the pictures once it is known; they swap in as they come after
        h.postDelayed(due, PHOTO_WAIT_MS);
        App.io.execute(() -> {
            for (int i = 0; i < s.on.length; i++) {
                Bitmap b = face(s.onFull[i], s.onIds[i], club);
                s.onFaces[i] = b;
            }
            for (int i = 0; i < s.off.length; i++) {
                Bitmap b = face(s.offFull[i], s.offIds[i], club);
                s.offFaces[i] = b;
            }
            App.main.post(() -> {
                cur.postInvalidate();
                h.removeCallbacks(due);
                due.run();
            });
        });
    }

    /**
     * A substitution out beside the board once the picture has reached it: the board's clock at its minute (it can be
     * known before the channel shows it), at once when the channel has just shown one (its graphic), or after waiting
     * its longest (SubsTiming).
     */
    private void subDue(Drop d, String minute, long known) {
        if (!running) return;
        long now = System.currentTimeMillis();
        if (com.gathin.broadcast.SubsTiming.due(minute, boardSecs, now < subsSeenUntil, now - known)) {
            for (java.util.Iterator<SubsWait> it = subsWaiting.iterator(); it.hasNext(); ) if (it.next().drop == d) it.remove();
            drop(d);
            return;
        }
        h.postDelayed(() -> subDue(d, minute, known), 1_000L);
    }

    /**
     * The channel's own graphic for a substitution seen (the words BugCover read off what grew out of its scoreboard):
     * the match data read now and every few seconds for a while, and the substitution out as soon as it is in it.
     */
    void subOnScreen() {
        long now = System.currentTimeMillis();
        boolean fresh = now >= subsSeenUntil;
        subsSeenUntil = now + com.gathin.broadcast.SubsTiming.SEEN_MS;
        if (!fresh) return;
        android.util.Log.i("ScoreBoard", "the channel shows a substitution: its data read now");
        statsReadAt = 0;
        subsLook();
    }

    /** While the channel's substitution is fresh: the summary read as often as SubsTiming says (readStats keeps the pace). */
    private void subsLook() {
        h.removeCallbacks(subsLook);
        long now = System.currentTimeMillis();
        if (!running || now >= subsSeenUntil) return;
        if (lastGot != null && lastGot.state == Game.LIVE) readStats(lastGot, now);
        h.postDelayed(subsLook, 2_000L);
    }

    /** A player's picture (off the main thread): the cut-out the cards use, else FotMob's; null when there is neither. */
    private Bitmap face(String name, String id, String club) {
        try {
            // the feed's own id first (FotMob's), then the name lookup, then none
            Bitmap b = fotmobPhoto(c, parse(id));
            return b != null ? b : name == null || name.isEmpty() ? null : PlayerPhotos.get(c, name, club, null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Pure: a substitution's alert ({type, minute, home, on, on id, off, off id}): who came on, who went off, when. */
    static Drop subDrop(Game g, String[] e) {
        return subDrop(g, java.util.Collections.singletonList(e));
    }

    /**
     * Pure: a club's substitution or substitutions at once: its OFF page (who goes off, each with their picture and
     * name) and its ON page (who comes on), the whole name for one, the surname for more (SubsPage).
     */
    static Drop subDrop(Game g, List<String[]> group) {
        Drop d = new Drop();
        String[] e = group.get(0);
        boolean home = "1".equals(e[2]);
        d.subs = SubsPage.of(group);
        d.subs.colour = home ? OverlayBug.colour(g.homeColor, g.homeAlt) : OverlayBug.colour(g.awayColor, g.awayAlt);
        d.chip = "SUBSTITUTION";
        d.colour = 0xFF5CC8FF;
        String team = home ? (g.homeName != null ? g.homeName : g.home) : (g.awayName != null ? g.awayName : g.away);
        d.title = team == null ? "" : team;
        StringBuilder line = new StringBuilder("On ");
        for (int i = 0; i < d.subs.onFull.length; i++) line.append(i > 0 ? ", " : "").append(d.subs.onFull[i].trim());
        for (int i = 0; i < d.subs.offFull.length; i++) line.append(i > 0 ? ", " : " · off ").append(d.subs.offFull[i].trim());
        if (!d.subs.minute.isEmpty()) line.append(" · ").append(d.subs.minute).append("'");
        d.line = line.toString();
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        d.side = home ? 1 : 2;
        return d;
    }

    private static int parse(String n) {
        try {
            return Integer.parseInt(n == null ? "" : n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A player's FotMob picture by its id (off the main thread); null when there is none. */
    private static Bitmap fotmobPhoto(Context c, int id) {
        return id > 0 ? PlayerPhotos.picture(c, FotMob.photoUrl(id)) : null;
    }

    /**
     * Pure: the stats and facts worth a strip from the game's summary, by name: the match's (its possession, shots, on
     * target, corners, fouls), the pass accuracy, each side's form (its last five), its place in the table, the chances
     * before kick-off and the player of the match so far. Before kick-off only the facts.
     */
    static Map<String, String[]> statsOf(Espn.Summary s, int state, String homeCode, String awayCode) {
        Map<String, String[]> by = new HashMap<>();
        if (state != Game.PRE) {
            for (String[] x : s.stats) {
                if (x.length < 3) continue;
                String name = x[0], hv = x[1], av = x[2];
                if ("Possession".equals(name)) {
                    hv = pct(hv);
                    av = pct(av);
                }
                by.put(name, new String[]{name, hv, av});
            }
            String ph = passes(s.homeNumbers), pa = passes(s.awayNumbers);
            if (!ph.isEmpty() && !pa.isEmpty()) by.put("Pass accuracy", new String[]{"Pass accuracy", ph, pa});
            // the keepers' saves (and the share of the shots on target they kept out), as the summary counts them
            String hs = s.homeNumbers.get("saves"), as = s.awayNumbers.get("saves");
            String[] on = by.get("On target");
            String[] sv = hs == null || as == null ? null
                    : com.gathin.broadcast.SideStats.saves(new String[]{hs, as}, on == null ? null : new String[]{on[1], on[2]});
            if (sv != null) by.put("Saves", sv);
            String[] star = star(s, homeCode, awayCode);
            if (star != null) by.put(star[0], star);
        }
        String fh = form(s.homeLast), fa = form(s.awayLast);
        if (!fh.isEmpty() && !fa.isEmpty()) by.put("Form", new String[]{"Form", fh, fa, "form"});
        String th = place(s.table, s.homeId), ta = place(s.table, s.awayId);
        if (!th.isEmpty() && !ta.isEmpty()) by.put("League table", new String[]{"League table", th, ta, "text"});
        if (!s.winHome.isEmpty() && !s.winAway.isEmpty()) by.put("Win chance", new String[]{"Win chance", s.winHome, s.winAway});
        return by;
    }

    private static String pct(String v) {
        try {
            return Math.round(Float.parseFloat(v.replace("%", "").trim())) + "%";
        } catch (RuntimeException e) {
            return v == null ? "" : v;
        }
    }

    /** Pure: the share of a side's passes that found a team-mate ("84%"); "" without its figures. */
    static String passes(Map<String, String> m) {
        int ok = number(m.get("accuratePasses")), all = number(m.get("totalPasses"));
        return all > 0 ? Math.round(ok * 100f / all) + "%" : "";
    }

    private static int number(String v) {
        try {
            return v == null ? 0 : (int) Float.parseFloat(v.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Pure: a side's last five as their letters, oldest first ("WWDLW"); "" without them. */
    static String form(List<String[]> last) {
        StringBuilder b = new StringBuilder();
        for (String[] g : last) {
            if (g.length == 0 || g[0] == null || g[0].isEmpty()) continue;
            if (b.length() < 5) b.append(Character.toUpperCase(g[0].charAt(0)));
        }
        return b.toString();
    }

    /** Pure: a side's place in the table and its points ("2nd · 61 pts"); "" when it isn't in it. */
    static String place(List<String[]> table, String teamId) {
        for (String[] t : table) {
            if (teamId == null || teamId.isEmpty() || !teamId.equals(t[0])) continue;
            int rank = number(t[2]);
            if (rank <= 0) return "";
            return ordinal(rank) + " · " + (t[3] == null || t[3].isEmpty() ? "0" : t[3]) + " pts";
        }
        return "";
    }

    /** Pure: 1st, 2nd, 3rd, 4th, 11th, 21st. */
    static String ordinal(int n) {
        int t = n % 100;
        String s = t >= 11 && t <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + s;
    }

    /**
     * Pure: the player of the match so far, from both line-ups (goals count most, then his live rating): "Saka (ARS) ·
     * 2 goals"; null until someone has done enough (a goal, or a rating of 7.8 or more).
     */
    static String[] star(Espn.Summary s, String homeCode, String awayCode) {
        double best = 0;
        String pick = null;
        for (int side = 0; side < 2; side++) {
            for (String[] p : side == 0 ? s.homeLineup : s.awayLineup) {
                if (p.length <= Espn.P_RATING) continue;
                int goals = number(p[Espn.P_GOALS]);
                double rating = 0;
                try {
                    rating = p[Espn.P_RATING] == null || p[Espn.P_RATING].isEmpty() ? 0 : Double.parseDouble(p[Espn.P_RATING]);
                } catch (NumberFormatException ignored) {
                    // no rating
                }
                if (goals == 0 && rating < 7.8) continue;
                double score = goals * 10 + rating;
                if (score <= best) continue;
                best = score;
                String name = p[Espn.P_SHORT] != null && !p[Espn.P_SHORT].isEmpty() ? p[Espn.P_SHORT] : p[Espn.P_NAME];
                pick = name + " (" + (side == 0 ? homeCode : awayCode) + ")"
                        + (goals > 0 ? " · " + goals + (goals == 1 ? " goal" : " goals") : " · rated " + String.format(Locale.UK, "%.1f", rating));
            }
        }
        return pick == null ? null : new String[]{"Player of the match", pick, "", "one"};
    }

    private String lastShownId;

    /** Being moved and sized with no game on: a made-up game shows, to place. */
    private boolean preview;
    /** Switched off by hand (boardShown): drawn no more, its clock and score going on underneath. */
    private boolean hidden;

    void hidden(boolean on) {
        hidden = on;
        // Hidden by hand: the alerts over other apps for its game are the family's again.
        if (on && lastId != null && !lastId.isEmpty()) SHOWING.remove(lastId);
        draw(System.currentTimeMillis());
    }

    /** The channel's own scoreboard gone (a replay, BugCover): the board away as a broadcaster's goes, back with it. */
    private boolean replayAway;
    /**
     * Whether the picture is back in live play after a goal (LivePlay, from the whole frame twice a second: ScoreOverlay),
     * so what a goal brings (its scorer, the restart's pop-up) never comes over its replays, also where the channel's
     * own scoreboard stays up in them.
     */
    final com.gathin.broadcast.LivePlay play = new com.gathin.broadcast.LivePlay();
    /** The classic pop-up up, or a goal's restart pop-up still to come (PlayerIntro): what comes out of the board waits. */
    private java.util.function.BooleanSupplier introBusy = () -> false;

    /** A page over the picture the board is out of the way of now (the host's: PlayerIntro.hidesBoardNow). */
    private java.util.function.BooleanSupplier pageUp = () -> true;

    void pageUp(java.util.function.BooleanSupplier s) {
        pageUp = s == null ? () -> true : s;
    }

    void introBusy(java.util.function.BooleanSupplier s) {
        introBusy = s == null ? () -> false : s;
    }

    /** Whether the after-goal pop-up showed a side's n-th goal of a game (PlayerIntro.restartShowed). */
    interface GoalShown {
        boolean showed(String gameId, int side, int n);
    }

    /** The after-goal pop-up's goals: their scorer beside the board is left out (only with it switched off does it come). */
    private GoalShown afterGoal = (id, side, n) -> false;

    void afterGoal(GoalShown s) {
        afterGoal = s == null ? (id, side, n) -> false : s;
    }

    /** A moment's pop-up on the picture now (PlayerIntro): the board away meanwhile. */
    private java.util.function.BooleanSupplier momentUp = () -> false;
    /** A goal's restart pop-up still to come (PlayerIntro): away in the replays, the board stays away until it has been. */
    private java.util.function.BooleanSupplier restartNext = () -> false;
    /** Away for a moment's pop-up: back in with the swish. */
    private boolean swishBack;

    void moments(java.util.function.BooleanSupplier up, java.util.function.BooleanSupplier next) {
        momentUp = up == null ? () -> false : up;
        restartNext = next == null ? () -> false : next;
    }

    /** A moment's pop-up came or went (PlayerIntro): the board away or back in now. */
    void momentChanged() {
        draw(System.currentTimeMillis());
    }

    /** The swish as the board comes back in, panned to where it is on the screen; not with the switch off. */
    private void swishIn() {
        if (!PlayerIntro.swishOn(bug.getContext())) return;
        int[] at = new int[2];
        bug.getLocationOnScreen(at);
        int sw = bug.getResources().getDisplayMetrics().widthPixels;
        float pan = sw > 0 ? Math.max(-0.6f, Math.min(0.6f, ((at[0] + bug.getWidth() / 2f) / sw * 2f - 1f) * 0.6f)) : 0f;
        com.gathin.broadcast.Sfx.play(bug.getContext(), PlayerIntro.popSfx(bug.getContext(), false, true), pan, 0.7f);
    }

    void replay(boolean away) {
        if (away == replayAway) return;
        replayAway = away;
        replaySince = away ? System.currentTimeMillis() : 0;
        replayCapped = false;
        play.bug(away, System.currentTimeMillis());
        draw(System.currentTimeMillis());
        // Back for live play: what waited comes out.
        if (!away && !drops.isEmpty()) h.post(nextDrop);
    }

    /** Whether the board is away in a replay now (never longer than REPLAY_MOST_MS at a time). */
    boolean replayAway() {
        return replayAway && !replayCapped;
    }

    /** A replay is never longer than this: away for the channel's scoreboard gone longer, the board comes back by itself. */
    static final long REPLAY_MOST_MS = 90_000L;
    /** Since when the channel's own scoreboard has been gone (0: it is there), and whether its longest is up. */
    private long replaySince;
    private boolean replayCapped;

    /** Full time said by one source alone counts for going after this long at most. */
    static final long FT_UNCONFIRMED_MS = 15 * 60_000L;

    /**
     * Pure: whether full time on the board is confirmed by the data for game id: the scores' latest read (latest) has it
     * over, or it has been shown unconfirmed for FT_UNCONFIRMED_MS.
     */
    static boolean ftConfirmed(Game latest, String id, long shownFor) {
        if (latest != null && latest.id != null && latest.id.equals(id) && latest.state == Game.POST) return true;
        return shownFor >= FT_UNCONFIRMED_MS;
    }

    // ---- why it went and came (BoardLog), and what it shows for the alerts over other apps ------------------------------

    /** Whether the board was last noted up: only its comings and goings are written down. */
    private boolean loggedUp;

    private void noteShow(String why) {
        if (loggedUp) return;
        loggedUp = true;
        com.gathin.broadcast.BoardLog.show(c, (src instanceof FloatService ? "over other apps: " : "") + why);
    }

    private void noteHide(String why) {
        if (!loggedUp) return;
        loggedUp = false;
        com.gathin.broadcast.BoardLog.hide(c, (src instanceof FloatService ? "over other apps: " : "") + why);
    }

    /** Each game a board shows (the player's, the one over other apps) and when it last showed it (any thread reads it). */
    static final java.util.concurrent.ConcurrentHashMap<String, Long> SHOWING = new java.util.concurrent.ConcurrentHashMap<>();
    /** A board that showed the match this recently is showing it still (away a moment for a pop-up, a replay, half time). */
    static final long SHOWING_MS = 3 * 60_000L;

    /**
     * Whether a board is showing the alert's match now and says this kind of event itself (its own drop or pop-up): then the
     * alert's notification and its pop-up over other apps are let go, so the same goal (card, VAR, full time) never shows
     * twice. Keyed by the match: another match's goal still notifies.
     */
    public static boolean saysItself(Context c, Events.Alert a, long now) {
        if (a == null || a.game == null || a.game.id == null) return false;
        return saysItself(SHOWING.get(a.game.id), now, shows(c, group(a.kind)) && !"lineups".equals(a.kind));
    }

    /** Pure: the board last showed the match at seenAt (null: never), now, and it says this kind itself (kindOn). */
    static boolean saysItself(Long seenAt, long now, boolean kindOn) {
        return kindOn && seenAt != null && now - seenAt >= 0 && now - seenAt <= SHOWING_MS;
    }

    void preview(boolean on) {
        preview = on;
        draw(System.currentTimeMillis());
    }

    private static OverlayBug.Look sample() {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "HOM";
        l.away = "AWY";
        l.score = "1–0";
        l.clock = "45:00";
        l.live = true;
        l.tag = "PL";
        l.homeColour = 0xFFE5333B;
        l.awayColour = 0xFF4F8BFF;
        return l;
    }

    /** The board's look for a game as the screen shows it; clock as OnScreen gives it (null: not running). */
    static OverlayBug.Look look(Game g, String[] clock) {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = code(g.home, g.homeName);
        l.away = code(g.away, g.awayName);
        l.tag = g.league == null ? "" : g.league;
        l.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        l.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        l.homeBody = com.gathin.broadcast.Worn.hex(g.homeColor);
        l.homeAlt = com.gathin.broadcast.Worn.hex(g.homeAlt);
        l.awayBody = com.gathin.broadcast.Worn.hex(g.awayColor);
        l.awayAlt = com.gathin.broadcast.Worn.hex(g.awayAlt);
        if (g.state == Game.PRE) {
            l.score = "v";
            l.clock = g.kickoff > 0 ? java.time.Instant.ofEpochMilli(g.kickoff).atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) : "";
            return l;
        }
        l.score = g.homeScore + "–" + g.awayScore;
        if (g.state == Game.POST) {
            l.clock = "FT";
        } else if (g.halftime) {
            l.clock = "HT";
        } else if (clock != null) {
            l.live = true;
            l.clock = clock[0];
            l.added = clock[1];
        } else {
            l.live = true;
            l.clock = LiveClock.words(g, System.currentTimeMillis());
        }
        // In added time every look's score comes alive (decided here, where the clock's words are made).
        l.stoppage = stoppage(g, l.clock);
        // In extra time the kit boards' clock goes amber and says which half (TwoLegs), as the board's clock has it.
        l.et = com.gathin.broadcast.TwoLegs.etWords(period(g, l.clock), minuteOfClock(l.clock), l.live);
        return l;
    }

    /** "EVE" from ESPN's abbreviation, else the name's first three letters. */
    static String code(String abbr, String name) {
        if (abbr != null && !abbr.isEmpty() && abbr.length() <= 4) return abbr.toUpperCase(Locale.ROOT);
        String n = name == null ? "" : name.replaceAll("[^\\p{L}]", "");
        return (n.length() > 3 ? n.substring(0, 3) : n).toUpperCase(Locale.ROOT);
    }

    /** F1's tower read off the picture (ScoreOverlay): its lap and laps, or its time left, at the moment at. */
    void f1Screen(int lap, int laps, int left, long at) {
        f1Lap = lap;
        f1Laps = laps;
        f1Left = left;
        f1At = at;
    }

    private int f1Lap = -1, f1Laps = -1, f1Left = -1;
    private long f1At;

    private OverlayBug.Look f1Look(F1Live.Session s, long at) {
        OverlayBug.Look l = new OverlayBug.Look();
        l.f1 = true;
        l.live = true;
        l.label = F1Live.label(s.abbr);
        String[] corner = F1Live.corner(s, at);
        l.cornerA = corner[0];
        l.cornerB = corner[1];
        // What the tower itself shows, read within the last 20 seconds: its lap of its laps, its time left going down.
        long now = System.currentTimeMillis();
        if (now - f1At < 20_000L) {
            if (f1Lap > 0 && s.race()) {
                l.cornerA = "LAP";
                l.cornerB = f1Lap + (f1Laps > 0 ? "/" + f1Laps : "");
            } else if (f1Left >= 0 && !s.race()) {
                long left = Math.max(0, f1Left * 1000L - (now - f1At));
                l.cornerB = String.format(Locale.UK, "%02d:%02d", left / 60_000, left / 1000 % 60);
            }
        }
        for (int i = 0; i < Math.min(3, s.top.size()); i++) {
            String code = F1Live.code(s.top.get(i));
            l.codes.add(code);
            l.colours.add(F1.colour(f1Teams.get(code)));
        }
        return l;
    }

    // ---- alerts --------------------------------------------------------------------------------------------------

    @Override public void onGoalElsewhere(Events.Alert a) {
        // Shown as it goes up (onShown), like every other alert.
    }

    @Override public void onShown(Events.Alert a) {
        // the board's own game's red card, shown now after its wait for the stream: its card beside the name from now on
        // (whether or not the alert drops out of the board)
        if (a != null && "red".equals(a.kind) && a.game != null && a.game.id != null && a.game.id.equals(lastId)) reds.alerted(a.game.id, a.key);
        if (!running || a == null || !shows(c, group(a.kind))) return;
        // Over a film or another app, the alert pops up instead (Popups); only the live player's board drops it.
        if (!(src instanceof ScoreOverlay) && com.gathin.tvhomephone.sports.Popups.wants(c, a)
                && !saysItself(c, a, System.currentTimeMillis())) return;
        if (small) return;
        Drop d = drop(a);
        Game g = a.game;
        d.own = g != null && g.id != null && g.id.equals(lastId) && mode == FOOTBALL_MODE;
        // Another game's goal with the score ticker on and carrying it: it flashes there instead (MatchExtras).
        if (!d.own && "goal".equals(a.kind) && tickerTakes != null && tickerTakes.test(a)) return;
        // standing on its own as a pop-up on screen, the board's goal and full time say both crests round the score
        if (d.own && ("goal".equals(a.kind) || "ft".equals(a.kind))) d.alone = aloneScore(g);
        // VAR explained has the board's own game's checks and decisions from the commentary: the plain alert not as well.
        if (d.own && "var".equals(a.kind) && varExplained(c) && (VarExplained.decidedLately(g.id, System.currentTimeMillis())
                || VarExplained.checking(g.id, System.currentTimeMillis()) || varHeld.waiting(g.id))) return;
        if (d.own && "var".equals(a.kind)) bug.varCheck(8_000L);
        // The line-ups, as the TV launcher's card beside the board, only while it is up: the board's own game's when due
        // on its own picture (lineupsDue); another game's in the last fifteen minutes before its kick-off, as the
        // launcher's (LineupsDue), held till then.
        if (d.lineups) {
            if (d.own || g == null || a.summary == null || src instanceof FloatService) return;
            if (!com.gathin.broadcast.LineupsDue.game(g.league, g.slug, g.homeId, g.awayId)) return;
            long until = g.kickoff - System.currentTimeMillis();
            if (until <= 0) return;
            long wait = com.gathin.broadcast.LineupsDue.waitFor(until);
            if (wait <= 0) {
                if (lineupsNow()) lineupsCard(a);
            } else {
                h.postDelayed(() -> { if (lineupsNow()) lineupsCard(a); }, wait);
            }
            return;
        }
        if ("goal".equals(a.kind) || "red".equals(a.kind)) {
            String[] who = player(a);
            if ("goal".equals(a.kind)) {
                d.key = a.key;
                if (d.key != null && !captioned.add(d.key)) return;
            }
            // The board's own game: its scorer and minute (the board says the clubs and the score).
            if (d.own && who != null) d.line = who[1] + " " + who[2] + kindWords(who[4]);
            // a red card's place among its side's (the quick line after it)
            if (d.own && "red".equals(a.kind)) d.nth = nthRed(g.reds, a.key);
            // who made it (the summary's), for the lower third on screen
            if (d.own && who != null && "goal".equals(a.kind) && !"og".equals(who[4]) && g.id.equals(ltFor)) {
                String[] made = com.gathin.broadcast.LowerThird.assistOf(ltEvents, who[1]);
                if (made != null) d.assist = made[0];
            }
            if (d.own) {
                d.homeCrest = bug.homeCrest;
                d.awayCrest = bug.awayCrest;
                if ("goal".equals(a.kind) && who != null) d.milestone = goalMilestone(g, who);
            }
            enrich(d, g, who == null ? null : who[1], who == null ? null : "home".equals(who[3]) ? g.homeName : g.awayName);
            return;
        }
        // Half time and full time with the match card on: the card, then its stats, say them (the board's own alert left out).
        if (d.own && g != null && ("ht".equals(a.kind) || "ft".equals(a.kind)) && cardWanted()) {
            matchCard("ht".equals(a.kind) ? com.gathin.broadcast.MatchCard.HT : com.gathin.broadcast.MatchCard.FT, g,
                    new int[]{g.homeScore, g.awayScore}, System.currentTimeMillis());
            return;
        }
        if (d.own) {
            d.homeCrest = bug.homeCrest;
            d.awayCrest = bug.awayCrest;
            // full time's lower third: its scorers' photos first, PHOTO_WAIT_MS at most
            if ("FULL TIME".equals(d.chip) && popsOnScreen() && g != null) scorerFaces(d, g);
            else drop(d);
            return;
        }
        enrich(d, g, null, null);
    }

    /** Pure: what a goal's (or a red card's) alert is about: its entry in the game's goals or reds, {key, player, minute, side, kind}. */
    static String[] player(Events.Alert a) {
        if (a == null || a.game == null || a.key == null) return null;
        for (String[] x : "red".equals(a.kind) ? a.game.reds : a.game.goals) if (a.key.equals(x[0])) return x;
        return null;
    }

    /** Pure: a red card's place among its side's red cards so far ({key, player, minute, side, kind} each), by its key; 0: not there. */
    static int nthRed(List<String[]> reds, String key) {
        if (reds == null || key == null) return 0;
        for (int i = 0; i < reds.size(); i++) {
            String[] r = reds.get(i);
            if (r != null && r.length > 3 && key.equals(r[0])) return com.gathin.broadcast.SideStats.countUpTo(reds, i, 3, r[3], 0, "");
        }
        return 0;
    }

    /** Pure: a goal's kind as words after its minute (" (pen)", " (og)"). */
    static String kindWords(String kind) {
        return "pen".equals(kind) ? " (pen)" : "og".equals(kind) ? " (og)" : "";
    }

    /**
     * The alert's pictures fetched off the main thread (the player's photo, another game's crests) and its milestone
     * looked up beside them, then it slides out; after PHOTO_WAIT_MS it goes without what hasn't come.
     */
    private void enrich(Drop d, Game g, String who, String club) {
        boolean crests = !d.own && g != null && (d.homeCrest == null || d.awayCrest == null || d.compLogo == null);
        if (who == null && !crests && d.milestone == null) {
            drop(d);
            return;
        }
        boolean[] done = {false};
        Runnable go = () -> {
            if (done[0]) return;
            done[0] = true;
            drop(d);
        };
        h.postDelayed(go, PHOTO_WAIT_MS);
        // Out once both have come (the pictures, the milestone), or at PHOTO_WAIT_MS without what hasn't.
        int[] left = {d.milestone != null ? 2 : 1};
        Runnable one = () -> {
            if (done[0] || --left[0] > 0) return;
            h.removeCallbacks(go);
            go.run();
        };
        if (d.milestone != null) {
            java.util.concurrent.Callable<Object[]> work = d.milestone;
            App.io.execute(() -> {
                Object[] mark = null;
                try {
                    mark = work.call();
                } catch (Exception ignored) {
                    // without it
                }
                Object[] m = mark;
                App.main.post(() -> {
                    if (done[0]) return;
                    if (m != null) {
                        d.tag = (String) m[0];
                        d.tagKind = (Integer) m[1];
                    }
                    one.run();
                });
            });
        }
        int px = Math.round(28 * c.getResources().getDisplayMetrics().density * 2);
        App.io.execute(() -> {
            Bitmap photo = null, home = null, away = null, made = null, comp = null;
            try {
                if (!d.assist.isEmpty()) made = PlayerPhotos.get(c, d.assist, club, null);
                // his id's picture first (FotMob's), then the name lookup (TheSportsDB's), then none (his initials)
                if (who != null && fotmobOn(c)) photo = fotmobPhoto(c, FotMob.playerId(who));
                if (photo == null && who != null) photo = PlayerPhotos.get(c, who, club, null);
                if (crests) {
                    home = LiveGames.picture(c, LiveGames.homeCrest(g), px);
                    away = LiveGames.picture(c, LiveGames.awayCrest(g), px);
                    // and its competition's logo, for the pop-up's tab
                    comp = LiveGames.picture(c, com.gathin.tvhomephone.sports.Competitions.logo(g), px);
                }
            } catch (RuntimeException ignored) {
                // without them
            }
            Bitmap p = photo, hc = home, ac = away, mp = made, cl = comp;
            App.main.post(() -> {
                if (done[0]) {
                    // out already without it: it swaps in as it comes
                    if (p != null && d.photo == null) {
                        d.photo = p;
                        cur.postInvalidate();
                    }
                    return;
                }
                d.photo = p;
                if (mp != null) d.assistPhoto = mp;
                if (hc != null) d.homeCrest = hc;
                if (ac != null) d.awayCrest = ac;
                if (cl != null) d.compLogo = cl;
                one.run();
            });
        });
    }

    /**
     * A goal on the board for side: once its band has gone and a little more, its scorer captioned beside it from the
     * scores' own goals (who, when, a penalty or own goal), unless its alert has captioned it already.
     */
    private void caption(Game g, int side) {
        String[] goal = lastGoal(g, side);
        if (goal == null || captioned.contains(goal[0])) return;
        long wait = bug.bandLeft(System.currentTimeMillis()) + 2_000L;
        Game at = g;
        h.postDelayed(() -> {
            if (!running || small || !captioned.add(goal[0])) return;
            Drop d = goalDrop(at, goal);
            d.homeCrest = bug.homeCrest;
            d.awayCrest = bug.awayCrest;
            d.milestone = goalMilestone(at, goal);
            enrich(d, at, goal[1], "home".equals(goal[3]) ? at.homeName : at.awayName);
        }, wait);
    }

    /** Pure: the latest goal for a side in a game's goals ({key, player, minute, side, kind}); null when none. */
    static String[] lastGoal(Game g, int side) {
        String want = side == 1 ? "home" : "away";
        String[] last = null;
        for (String[] x : g.goals) if (x.length > 3 && want.equals(x[3])) last = x;
        return last;
    }

    /** Pure: the board's own caption for one of its game's goals: GOAL, the scorer and his minute, his side's colour. */
    static Drop goalDrop(Game g, String[] goal) {
        Drop d = new Drop();
        d.chip = chip("goal");
        d.colour = colour("goal");
        d.own = true;
        d.key = goal[0];
        d.gameId = g.id;
        d.goalN = com.gathin.broadcast.Moments.goalNumber(g.goals, goal);
        d.side = "home".equals(goal[3]) ? 1 : 2;
        d.title = g.homeName + " " + g.homeScore + "–" + g.awayScore + " " + g.awayName;
        d.line = goal[1] + " " + goal[2] + kindWords(goal.length > 4 ? goal[4] : "");
        d.alone = aloneScore(g);
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        return d;
    }

    /** Pure: the score the board's goal or full time says standing on its own (a pop-up on screen): "2–1" (null: no game). */
    static String aloneScore(Game g) {
        return g == null ? null : g.homeScore + "\u2013" + g.awayScore;
    }

    /**
     * The line-ups as the TV launcher's card (LineupsCard) beside the board in its style's colours: ESPN's elevens, the
     * crests and competition's icon fetched first (off the main thread), the photos swapped in as they come
     * (LineupPhotos), the alerts and stats waiting while it shows.
     */
    private void lineupsCard(Events.Alert a) {
        if (dropping || lineupsUp() || comingUp.busy()) {
            // After what is out now: queued as a drop that turns into the card when its turn comes.
            Drop d = drop(a);
            d.own = true;
            drops.addLast(d);
            // Coming up's panel (the same corner) out and nothing else going: the queue looked at again once a second
            if (!dropping) {
                dropping = true;
                h.postDelayed(nextDrop, 1000);
            }
            return;
        }
        Game g = a.game;
        Espn.Summary sum = a.summary;
        if (g == null || sum == null) return;
        dropping = true;
        float dp = c.getResources().getDisplayMetrics().density;
        int px = Math.round(28 * dp * 2);
        com.gathin.broadcast.LineupsBar.Data d = barData(g, sum);
        if (g.id == null || !g.id.equals(lastId)) {
            // Another game: its own clubs' colours and crests, not the board's.
            d.home.kit = com.gathin.broadcast.TilesBoard.orPlain(null, OverlayBug.colour(g.homeColor, g.homeAlt), true);
            d.away.kit = com.gathin.broadcast.TilesBoard.orPlain(null, OverlayBug.colour(g.awayColor, g.awayAlt), false);
            d.home.crest = null;
            d.away.crest = null;
            d.compIcon = null;
        }
        App.io.execute(() -> {
            barPictures(c, g, d, px);
            // Every player's photo and flag from the TV launcher's own sources, in its order (LineupSources.fill: a
            // minute at most, mostly kept since they were fetched ahead), before it comes up, as the launcher's card.
            try {
                com.gathin.broadcast.LineupSources.fill(c, com.gathin.broadcast.LineupSources.jobs(d, g.slug, g.homeId, g.awayId), com.gathin.broadcast.LineupSources.DISK);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // without what has not come
            }
            App.main.post(() -> showLineupsIntro(d, g.venue, g.kickoff, g.id != null && g.id.equals(lastId)));
        });
    }

    /** Whether the line-ups may come up now: the board running and up, its line-ups switch and the family's on (LineupsDue.shows). */
    private boolean lineupsNow() {
        return com.gathin.broadcast.LineupsDue.shows(running && !small, boardUp(), lineupsOn(c), Kinds.on(c, "lineups"));
    }

    /** The board's own games whose line-ups have come up, and whose photos have been fetched ahead. */
    private final java.util.Set<String> lineupsShown = new java.util.HashSet<>(), lineupsFetched = new java.util.HashSet<>();

    // ---- the match card (MatchCard): before kick-off, at half time, at full time, then its stats ------------------------

    /** The card is wanted now: the board on and up, its switch on, a place on the picture for it. */
    private boolean cardWanted() {
        return on(c) && matchCardOn(c) && bug.getVisibility() == View.VISIBLE && cardView.getParent() != null && frameW > 0 && frameH > 0;
    }

    /** Whether the broadcast panels can pop up on the picture now (the host has a place for them). */
    private boolean panelsFit() {
        return pop.getParent() != null && frameW > 0 && frameH > 0;
    }

    /** Whether the pop-ups on screen are drawn in the broadcast look (Pop-up look). */
    boolean broadcastPops() {
        return popsOnScreen() && com.gathin.broadcast.PopUps.broadcast(notifyLook(c));
    }

    /** The competition's name for a game (as the lower third has another game's). */
    private static String compName(Game g) {
        return g.leagueName != null && !g.leagueName.isEmpty() ? g.leagueName : g.league == null ? "" : g.league;
    }

    private static String name(String full, String code) {
        return full != null && !full.isEmpty() ? full : code == null ? "" : code;
    }

    /** Each tick: the card before kick-off when due, and the card drawn ready up once the picture is quiet, then its stats. */
    private void cardsNow(Game g, long screenNow, long now) {
        if (g == null || g.id == null) return;
        if (g.state == Game.PRE && g.kickoff > 0 && cardWanted() && com.gathin.broadcast.MatchCard.preDue(g.kickoff - screenNow)) {
            matchCard(com.gathin.broadcast.MatchCard.PRE, g, null, now);
        }
        // a moment waiting for its fixture poster: taken as soon as it is made, the classic card once the wait is over
        if (posterWaitUntil > 0 && cardDue != null) {
            if (!g.id.equals(cardGame)) {
                cardGone();
                return;
            }
            if (!takePoster(cardDue, g, cardScore)) {
                if (now < posterWaitUntil) return;
                posterWaitUntil = -1;
                cardAt = now;
                classicCard(cardDue, g);
                return;
            }
        }
        if (cardDue == null || cardMaking || cardView.busy() || posterUp() || previewOn) return;
        if (!g.id.equals(cardGame) || !cardWanted() || now - cardAt > 90_000L) {
            cardGone();
            return;
        }
        if (dropping || cur.isOut() || lineupsUp() || introBusy.getAsBoolean() || stories.busy() || replayAway) return;
        if (statsUp()) {
            foldStats(null);
            return;
        }
        String card = cardDue;
        int[] score = cardScore;
        com.gathin.broadcast.MatchCard.Frames f = cardFrames;
        cardFrames = null;
        cardDue = null;
        com.gathin.broadcast.FixturePoster fp = cardPoster;
        cardPoster = null;
        if (fp != null && !fp.recycled() && fp.fits(frameW, frameH)) {
            playPoster(fp, () -> cardStats(card, g, score));
            return;
        }
        if (fp != null) fp.recycle();
        if (f == null || !f.usable()) {
            cardStats(card, g, score);
            return;
        }
        placeCard();
        cardView.play(f, com.gathin.tvhomephone.glass.Motion.reduced(c), () -> cardSwish(true), () -> cardSwish(false),
                () -> cardStats(card, g, score));
    }

    /** The classic card's view over the picture's place. */
    private void placeCard() {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) cardView.getLayoutParams();
        if (l != null && (l.width != frameW || l.height != frameH || l.leftMargin != frameX || l.topMargin != frameY)) {
            l.width = frameW;
            l.height = frameH;
            l.leftMargin = frameX;
            l.topMargin = frameY;
            cardView.setLayoutParams(l);
        }
    }

    /** The card due for g at this moment (once each), drawn ready off the main thread. */
    private void matchCard(String card, Game g, int[] score, long now) {
        if (g == null || g.id == null || !cardsShown.add(g.id + "|" + card)) return;
        cardGone();
        cardDue = card;
        cardGame = g.id;
        cardScore = score;
        cardAt = now;
        // The fixture poster in the classic card's place at every moment when it is chosen: taken now if made, else waited
        // for (cardsNow) up to POSTER_WAIT_MS, its making hurried; the classic card only if it never comes.
        if (com.gathin.broadcast.FixturePosters.usePoster(cardReveal(c), card, true)) {
            if (takePoster(card, g, score)) return;
            cardMaking = true;
            posterWaitUntil = now + POSTER_WAIT_MS;
            posters.hurry();
            return;
        }
        classicCard(card, g);
    }

    /** How long a moment waits for its fixture poster before the classic card stands in. */
    static final long POSTER_WAIT_MS = 60_000L;
    /** While a moment waits for its poster: until when (-1 none). */
    private long posterWaitUntil = -1;

    /** The poster made for g taken for this moment (true), or false when it isn't made yet for this screen. */
    private boolean takePoster(String card, Game g, int[] score) {
        int[] room = posterRoom();
        if (g == null || room[0] <= 0 || !posters.ready(g.id, room[0], room[1])) return false;
        cardPoster = posters.take(g.id, card, room[0], room[1]);
        if (cardPoster == null) return false;
        cardPoster.setMoment(c, card, score == null ? -1 : score[0], score == null ? -1 : score[1]);
        cardMaking = false;
        posterWaitUntil = -1;
        return true;
    }

    /**
     * The classic card's words, kits and pictures for a game: the board's own kits, crests and competition logo when it
     * is the board's game (mine); another game's (the preview's) from its own colours, its pictures fetched by the caller.
     */
    private com.gathin.broadcast.MatchCard.Card classicOf(Game g, boolean mine) {
        com.gathin.broadcast.MatchCard.Card mc = new com.gathin.broadcast.MatchCard.Card();
        mc.home = name(g.homeName, g.home);
        mc.away = name(g.awayName, g.away);
        mc.slug = g.slug == null ? "" : g.slug;
        mc.comp = compName(g);
        com.gathin.broadcast.TilesBoard.Kit hk = mine ? bug.lineupsKit(true) : null, ak = mine ? bug.lineupsKit(false) : null;
        mc.homeKit = hk != null ? 0xFF000000 | hk.body : OverlayBug.colour(g.homeColor, g.homeAlt);
        mc.awayKit = ak != null ? 0xFF000000 | ak.body : OverlayBug.colour(g.awayColor, g.awayAlt);
        if (mine) {
            mc.homeCrest = bug.homeCrest;
            mc.awayCrest = bug.awayCrest;
            mc.logo = bug.comp;
        }
        return mc;
    }

    /** The classic match card drawn ready off the main thread (the poster not chosen, or never made in time). */
    private void classicCard(String card, Game g) {
        cardMaking = true;
        com.gathin.broadcast.MatchCard.Card mc = classicOf(g, true);
        int w = frameW, hh = frameH;
        String id = g.id;
        App.io.execute(() -> {
            com.gathin.broadcast.MatchCard.Frames f = null;
            try {
                f = com.gathin.broadcast.MatchCard.render(c, mc, w, hh);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then: its stats alone
            }
            com.gathin.broadcast.MatchCard.Frames got = f;
            App.main.post(() -> {
                if (!id.equals(cardGame) || !card.equals(cardDue)) {
                    if (got != null) got.recycle();
                    return;
                }
                cardMaking = false;
                cardFrames = got;
            });
        });
    }

    /** The card's swish as it opens (in) and as it fades: the pop-up sound chosen. */
    private void cardSwish(boolean in) {
        if (!PlayerIntro.swishOn(c)) return;
        com.gathin.broadcast.Sfx.play(c, PlayerIntro.popSfx(c, true, in), 0f, com.gathin.broadcast.PopUps.gain(com.gathin.broadcast.Sfx.level));
    }

    /** The fixture poster's own sound (its rush), once as it starts, at the card's gain, behind the swish switch. */
    private void cardSound(String name) {
        if (!PlayerIntro.swishOn(c)) return;
        com.gathin.broadcast.Sfx.play(c, name, 0f, com.gathin.broadcast.PopUps.gain(com.gathin.broadcast.Sfx.level));
    }

    /** Straight after the card: its stats as a broadcast panel (the score in its header), first in line. */
    private void cardStats(String card, Game g, int[] score) {
        if (g == null || !running) return;
        List<String[]> rows = com.gathin.broadcast.MatchCard.PRE.equals(card)
                ? com.gathin.broadcast.MatchCard.factRows(preKick.factsFor(g.id), 5) : new ArrayList<>();
        if (rows.isEmpty()) rows = com.gathin.broadcast.BroadcastPop.statRows(statsFor(com.gathin.broadcast.MatchCard.FT.equals(card) ? "ft" : "ht", statsNow()), 5);
        if (rows.isEmpty() && score != null) rows.add(new String[]{String.valueOf(score[0]), "Goals", String.valueOf(score[1])});
        if (rows.isEmpty()) rows.add(new String[]{"", g.venue != null && !g.venue.isEmpty() ? g.venue : compName(g), ""});
        String head = com.gathin.broadcast.MatchCard.header(card, score == null ? -1 : score[0], score == null ? -1 : score[1]);
        com.gathin.broadcast.BroadcastPop.Spec s = com.gathin.broadcast.BroadcastPop.panel(head, name(g.homeName, g.home) + " v " + name(g.awayName, g.away),
                rows, bug.homeCrest, bug.awayCrest, g.slug == null ? "" : g.slug, compName(g));
        s.hold = com.gathin.broadcast.BroadcastPop.PANEL_HOLD_MS;
        panelDrop(s, g, true);
    }

    /** A broadcast panel (the stats, the card's stats) queued as a pop-up on screen, first in line or last. */
    private void panelDrop(com.gathin.broadcast.BroadcastPop.Spec s, Game g, boolean first) {
        panelDrop(s, g, first, false);
    }

    /** quick: the quick line after a card or a substitution, a quick pop-up for its sound (the stats a detailed one). */
    private void panelDrop(com.gathin.broadcast.BroadcastPop.Spec s, Game g, boolean first, boolean quick) {
        if (small || !panelsFit()) return;
        Drop d = new Drop();
        d.panel = s;
        d.quick = quick;
        d.chip = "STATS";
        d.title = s.title;
        d.own = true;
        d.gameId = g == null ? null : g.id;
        if (first) {
            drops.addFirst(d);
            while (drops.size() > 4) drops.removeLast();
        } else {
            drops.addLast(d);
            while (drops.size() > 4) drops.removeFirst();
        }
        if (!dropping) next();
    }

    /** The stats as broadcast panels on screen, in line with the pop-ups (their figures together, who is on top its pitch). */
    private void statsPanels(List<String[]> pick, boolean quick) {
        Game g = screen.game(System.currentTimeMillis());
        if (g == null) return;
        String sub = name(g.homeName, g.home) + " v " + name(g.awayName, g.away), slug = g.slug == null ? "" : g.slug;
        for (Object[] o : com.gathin.broadcast.BroadcastPop.fromStats(pick)) {
            com.gathin.broadcast.BroadcastPop.Spec s;
            if ("areas".equals(o[0])) {
                String t = (String) o[1];
                s = com.gathin.broadcast.BroadcastPop.areas(t == null || t.isEmpty() ? "Who's on top" : t, sub, (int[]) o[3],
                        bug.homeCrest, bug.awayCrest, slug, compName(g));
            } else {
                @SuppressWarnings("unchecked") List<String[]> rows = (List<String[]>) o[1];
                s = com.gathin.broadcast.BroadcastPop.panel("Match stats", sub, com.gathin.broadcast.BroadcastPop.statRows(rows, 5),
                        bug.homeCrest, bug.awayCrest, slug, compName(g));
            }
            panelDrop(s, g, false, quick);
        }
    }

    /** The card let go (switched off, the board stopped): its view stopped, its pictures freed. */
    private void cardGone() {
        previewStop();
        posterWaitUntil = -1;
        cardDue = null;
        cardGame = null;
        cardMaking = false;
        if (cardFrames != null) cardFrames.recycle();
        cardFrames = null;
        cardView.stop();
        if (cardPoster != null) cardPoster.recycle();
        cardPoster = null;
        endPoster();
    }

    /**
     * The board's own game's line-ups, as the launcher's: once, in the last fifteen minutes before kick-off on the
     * picture's clock (screenNow), for the games it gives them to, while the board is up and its summary has both elevens.
     */
    private void lineupsDue(Game g, long screenNow) {
        if (g == null || g.id == null || g.state != Game.PRE || g.kickoff <= 0 || lineupsShown.contains(g.id)) return;
        // Their photos fetched ahead as the launcher's are, once the line-ups are out (from about eighty minutes before
        // kick-off), a lookup at a time (LineupSources.prefetch).
        if (!lineupsFetched.contains(g.id) && lastSum != null && g.id.equals(sumFor) && lineupsOn(c) && com.gathin.broadcast.LineupsDue.game(g.league, g.slug, g.homeId, g.awayId)
                && com.gathin.broadcast.LineupSources.prefetchDue(g.kickoff - System.currentTimeMillis()) && Events.lineups(g, lastSum) != null) {
            lineupsFetched.add(g.id);
            com.gathin.broadcast.LineupSources.prefetch(c, g.id, com.gathin.broadcast.LineupSources.jobs(barData(g, lastSum), g.slug, g.homeId, g.awayId),
                    com.gathin.broadcast.LineupSources.DISK);
        }
        if (!com.gathin.broadcast.LineupsDue.due(g.kickoff - screenNow) || !com.gathin.broadcast.LineupsDue.game(g.league, g.slug, g.homeId, g.awayId)) return;
        if (!lineupsNow() || lastSum == null || !g.id.equals(sumFor) || dropping || lineupsUp() || comingUp.busy()) return;
        Events.Alert a = Events.lineups(g, lastSum);
        if (a == null) return;
        lineupsShown.add(g.id);
        lineupsCard(a);
    }

    /** Everything the card shows: each side's eleven in its lines with their photos, crests, kits and shapes. */
    public static BoardLineups.Data lineupsData(Context c, Game g, Espn.Summary sum, int px) {
        return lineupsData(c, g, sum, px, true);
    }

    /**
     * Everything the card shows, the players' photos only when asked for (the pitch alone, as a notification draws it,
     * needs none). Off the main thread.
     */
    public static BoardLineups.Data lineupsData(Context c, Game g, Espn.Summary sum, int px, boolean photos) {
        BoardLineups.Data d = new BoardLineups.Data();
        int[] kits = com.gathin.tvhomephone.sports.Glyphs.kits(sum.homeKit, sum.homeKitAlt, g.homeColor, sum.awayKit, sum.awayKitAlt, g.awayColor);
        d.home.name = g.homeName == null ? "" : g.homeName;
        d.away.name = g.awayName == null ? "" : g.awayName;
        d.home.formation = sum.homeFormation;
        d.away.formation = sum.awayFormation;
        d.home.kit = kits[0];
        d.away.kit = kits[1];
        d.home.rows.addAll(BoardLineups.rows(sum.homeFormation, sum.homeLineup));
        d.away.rows.addAll(BoardLineups.rows(sum.awayFormation, sum.awayLineup));
        d.competition = g.leagueName == null ? "" : g.leagueName;
        try {
            d.home.crest = LiveGames.picture(c, LiveGames.homeCrest(g), px);
            d.away.crest = LiveGames.picture(c, LiveGames.awayCrest(g), px);
            d.leagueLogo = LiveGames.picture(c, com.gathin.tvhomephone.sports.Competitions.logo(g), px);
        } catch (RuntimeException ignored) {
            // without them
        }
        if (!photos) return d;
        // Each starter's photo: a few at a time, eight seconds at most for them all.
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        List<java.util.concurrent.Callable<Void>> jobs = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            BoardLineups.Team t = side == 0 ? d.home : d.away;
            List<String[]> lineup = side == 0 ? sum.homeLineup : sum.awayLineup;
            List<String[]> starters = new ArrayList<>();
            for (String[] p : lineup) if ("1".equals(p[Espn.P_STARTER])) starters.add(p);
            for (List<BoardLineups.Player> row : t.rows) {
                for (BoardLineups.Player pl : row) {
                    String[] p = null;
                    for (String[] x : starters) if (pl.number.equals(x[Espn.P_NUMBER]) && BoardLineups.player(x).last.equals(pl.last)) p = x;
                    if (p == null) continue;
                    String name = p[Espn.P_NAME], id = p.length > Espn.P_ID ? p[Espn.P_ID] : null;
                    jobs.add(() -> {
                        pl.photo = PlayerPhotos.get(c, name, t.name, id);
                        return null;
                    });
                }
            }
        }
        try {
            pool.invokeAll(jobs, 8, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            // with what has come
        }
        pool.shutdownNow();
        return d;
    }

    /**
     * The line-ups' bar's words and kits, on the main thread (the board's kits, Tiles', and its crests and competition's
     * logo when it has them): each side's starters by line from ESPN's rows, its subs, the kick-off's time.
     */
    com.gathin.broadcast.LineupsBar.Data barData(Game g, Espn.Summary sum) {
        com.gathin.broadcast.LineupsBar.Data d = new com.gathin.broadcast.LineupsBar.Data();
        d.home = com.gathin.broadcast.LineupsBar.team(g.homeName, sum.homeFormation, sum.homeLineup, bug.lineupsKit(true), bug.homeCrest);
        d.away = com.gathin.broadcast.LineupsBar.team(g.awayName, sum.awayFormation, sum.awayLineup, bug.lineupsKit(false), bug.awayCrest);
        d.kickoff = g.kickoff > 0 ? java.time.Instant.ofEpochMilli(g.kickoff).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) : "";
        d.compIcon = bug.comp;
        // FotMob's ids (more photos by id) and the captains, read when the photos are fetched
        if (g.id != null && g.homeName != null && g.awayName != null) {
            d.fotmob = () -> FotMob.lineupRows(g.id, g.homeName, g.awayName, g.kickoff);
        }
        return d;
    }

    /**
     * The bar's pictures the board has not got: the crests and the competition's logo. Off the main thread. The players'
     * photos are never waited for: showLineupsPop shows the bar at once and they swap in as they come (LineupPhotos).
     */
    static void barPictures(Context c, Game g, com.gathin.broadcast.LineupsBar.Data d, int px) {
        try {
            if (d.home.crest == null) d.home.crest = LiveGames.picture(c, LiveGames.homeCrest(g), px);
            if (d.away.crest == null) d.away.crest = LiveGames.picture(c, LiveGames.awayCrest(g), px);
            if (d.compIcon == null) d.compIcon = LiveGames.picture(c, com.gathin.tvhomephone.sports.Competitions.logo(g), px);
        } catch (RuntimeException ignored) {
            // without them
        }
    }

    /** The line-ups card on screen now, or null. */
    private com.gathin.broadcast.LineupsCard lineupsPop;

    /** Whether the line-ups are out: beside the board, or popped up on the screen. */
    private boolean lineupsUp() {
        return lineups.isOut() || lineupsPop != null || lineupsIntro != null;
    }

    /** The poster before the line-ups (LineupsIntro) on screen now, or null. */
    private com.gathin.broadcast.LineupsIntro lineupsIntro;

    /**
     * The line-ups with their poster first (LineupsIntro: the two sides, the countdown to kick-off on the picture's clock
     * (own: the board's game, behind the broadcast as the picture is; else real time), LINE-UPS NEXT) in the bottom-left
     * corner of the picture (LineupsIntro.place: not where the pop-ups go; smaller there where it would take over the
     * picture; just above the board when the board is in that corner, else right of it), the card straight after it in the
     * same corner, as on the TV. After kick-off, or with no kick-off, the card alone.
     */
    private void showLineupsIntro(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt, boolean own) {
        ViewGroup parent = pop.getParent() instanceof ViewGroup ? (ViewGroup) pop.getParent() : null;
        com.gathin.broadcast.LineupsIntro.Clock clock = own ? () -> System.currentTimeMillis() - screen.behind() : System::currentTimeMillis;
        if (d == null || parent == null || !running || small || !boardUp() || frameW <= 0 || kickoffAt <= clock.now()) {
            showLineupsPop(d, venue, kickoffAt);
            return;
        }
        int bl = boardX - frameX, bt = boardY - frameY;
        int[] at = com.gathin.broadcast.LineupsIntro.place(frameW, frameH, bl, bt, boardW(), boardH(),
                com.gathin.broadcast.LineupsIntro.scaleFor(frameW));
        com.gathin.broadcast.LineupsIntro intro = new com.gathin.broadcast.LineupsIntro(c, com.gathin.broadcast.LineupsIntro.from(d, kickoffAt),
                lineupsFaces(c), clock);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(at[2], at[3]);
        lp.leftMargin = frameX + at[0];
        lp.topMargin = frameY + at[1];
        parent.addView(intro, lp);
        lineupsIntro = intro;
        if (changed != null) changed.run();
        foldStats(null);
        // from its left edge, as a pop-up in the bottom-left corner unfolds, the swish on the left
        boolean right = com.gathin.broadcast.PopUps.unfoldsFromRight(com.gathin.broadcast.PopUps.BOTTOM_LEFT, boardAtTop(), at[0], at[2], frameW);
        introSwish(right, true);
        intro.play(right, () -> {
            if (intro != lineupsIntro) return;
            introGone(intro, false);
            // the card straight after, without the fixture page the poster has just said
            showLineupsPop(d, venue, kickoffAt, true);
        });
        h.postDelayed(() -> { if (intro == lineupsIntro) introSwish(right, false); },
                com.gathin.broadcast.LineupsIntro.SHOW_MS - com.gathin.broadcast.PopUps.UNFOLD_MS);
        // its fold ends it; this, whatever has happened to it
        h.postDelayed(() -> { if (intro == lineupsIntro) introGone(intro, true); }, com.gathin.broadcast.LineupsIntro.SHOW_MS + 1_000L);
    }

    /** The line-ups' poster coming in (in) or folding away: the pop-up sound chosen. */
    private void introSwish(boolean right, boolean in) {
        if (PlayerIntro.swishOn(c)) com.gathin.broadcast.Sfx.play(c, PlayerIntro.popSfx(c, true, in), right ? 0.4f : -0.4f, 0.7f);
    }

    /** The poster away at once; next: what waits comes (no card after it). */
    private void introGone(com.gathin.broadcast.LineupsIntro intro, boolean next) {
        if (intro == null || intro != lineupsIntro) return;
        lineupsIntro = null;
        intro.stop();
        if (intro.getParent() instanceof ViewGroup) ((ViewGroup) intro.getParent()).removeView(intro);
        if (changed != null) changed.run();
        if (!next) return;
        dropping = false;
        h.post(nextDrop);
    }

    /** The line-ups' poster on the screen now (tests): null when none is up. */
    View lineupsIntroUp() {
        return lineupsIntro;
    }

    /** Tests: the line-ups with their poster, as real ones come up (own: the board's game). */
    void testLineupsIntro(com.gathin.broadcast.LineupsBar.Data d, long kickoffAt) {
        running = true;
        dropping = true;
        showLineupsIntro(d, null, kickoffAt, false);
    }

    /** The line-ups away at once, beside the board or popped up. */
    private void lineupsGone() {
        lineups.gone();
        if (lineupsIntro != null) introGone(lineupsIntro, false);
        if (lineupsPop != null) popGone(lineupsPop, false, false);
    }

    /**
     * The line-ups card in the picture's bottom-left corner as the cover before it (LineupsCard.corner: just above the board
     * when the board is in that corner, else right of it; smaller only where it would take over the picture,
     * LineupsCard.fit), in the board's style's colours, its pages turning by themselves
     * (LineupsCard.showFor), in and out as the launcher's.
     */
    private void showLineupsPop(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt) {
        showLineupsPop(d, venue, kickoffAt, false);
    }

    /** afterCover: the players' poster has just been up (the fixture page left out: LineupsCard.fixture). */
    private void showLineupsPop(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt, boolean afterCover) {
        ViewGroup parent = pop.getParent() instanceof ViewGroup ? (ViewGroup) pop.getParent() : null;
        com.gathin.broadcast.LineupsCard.Data data = d == null ? null : com.gathin.broadcast.LineupsCard.from(d, venue, kickoffAt);
        if (data != null) data.afterCover = afterCover;
        long shows = data == null ? 0 : com.gathin.broadcast.LineupsCard.showFor(data);
        if (shows <= 0 || parent == null || !running || small || !boardUp() || frameW <= 0) {
            dropping = false;
            h.post(nextDrop);
            return;
        }
        float k = com.gathin.broadcast.LineupsCard.fit(com.gathin.broadcast.LineupsCard.scaleFor(frameW), frameW, frameH);
        int[] size = com.gathin.broadcast.LineupsCard.size(k);
        int bl = boardX - frameX, bt = boardY - frameY;
        int[] at = com.gathin.broadcast.LineupsCard.corner(frameW, frameH, bl, bt, boardW(), boardH(), k);
        com.gathin.broadcast.LineupsCard bar = new com.gathin.broadcast.LineupsCard(c, data, bug.lineupsLook(), lineupsFaces(c), k);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size[0], size[1]);
        lp.leftMargin = frameX + at[0];
        lp.topMargin = frameY + at[1];
        parent.addView(bar, lp);
        lineupsPop = bar;
        if (changed != null) changed.run();
        foldStats(null);
        // in from the left, as the cover unfolds from its left edge in that corner
        bar.play(false, false, null, () -> popGone(bar, true, true));
        // its own pages end it; this, whatever has happened to them
        h.postDelayed(() -> popGone(bar, false, true), shows + com.gathin.broadcast.LineupsCard.OUT_MS);
    }

    /** The app's own Inter for the line-ups. */
    static com.gathin.broadcast.LineupsCard.Faces lineupsFaces(Context c) {
        android.graphics.Typeface semi = null, regular = null;
        try {
            semi = c.getResources().getFont(com.gathin.tvhomephone.R.font.inter_semibold);
            regular = c.getResources().getFont(com.gathin.tvhomephone.R.font.inter_regular);
        } catch (RuntimeException ignored) {
            // the shared assets' Inter then
        }
        return com.gathin.broadcast.LineupsCard.Faces.of(c, semi, semi, regular);
    }

    /** The line-ups card going: out as the launcher's (out), or at once; then (next) what waits comes. */
    private void popGone(com.gathin.broadcast.LineupsCard bar, boolean out, boolean next) {
        if (bar == null || bar != lineupsPop) return;
        lineupsPop = null;
        Runnable away = () -> {
            bar.stop();
            if (bar.getParent() instanceof ViewGroup) ((ViewGroup) bar.getParent()).removeView(bar);
        };
        if (out && bar.isAttachedToWindow()) {
            bar.leave(away);
        } else {
            away.run();
        }
        if (changed != null) changed.run();
        if (!next) return;
        dropping = false;
        h.post(nextDrop);
    }

    /**
     * Tests: line-ups made already up on the screen as real ones come up, on a board that is up and running but reads
     * nothing (no ticks to take it down for want of a game).
     */
    void testLineupsPop(com.gathin.broadcast.LineupsBar.Data d) {
        running = true;
        dropping = true;
        showLineupsPop(d, null, 0L);
    }

    /** The line-ups' bar on the screen now (tests): null when none is up. */
    View lineupsPopUp() {
        return lineupsPop;
    }

    /** The card in line with the board, top to top: on its right, else its left, else under it. */
    private void showLineups(BoardLineups.Data data) {
        if (!running || small || !boardUp()) {
            dropping = false;
            h.post(nextDrop);
            return;
        }
        float dp = c.getResources().getDisplayMetrics().density;
        int bh = boardH(), bw = boardW(), gap = Math.round(4 * dp);
        int ch = Math.max(Math.round(84 * dp), Math.min(Math.round(150 * dp), Math.round(unit() * 4.2f)));
        int cw = BoardLineups.widthFor(ch);
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) lineups.getLayoutParams();
        if (roomRight >= cw + gap) {
            l.leftMargin = boardAt + bw + gap;
            l.topMargin = head;
        } else if (sideLeft && boardAt >= cw + gap) {
            l.leftMargin = boardAt - gap - cw;
            l.topMargin = head;
        } else {
            // Under it, as wide as there is room for.
            cw = Math.min(cw, bw + roomRight);
            ch = Math.round(cw / 2.95f);
            l.leftMargin = boardAt;
            l.topMargin = head + bh + gap;
        }
        l.width = cw;
        l.height = ch;
        lineups.setLayoutParams(l);
        if (changed != null) changed.run();
        foldStats(null);
        lineups.show(data, () -> {
            dropping = false;
            h.post(nextDrop);
        });
    }

    /**
     * Pure: an alert as its drop: the kind's chip, the title without its "GOAL · " head, the first line (the line-ups:
     * both, one for each club), and the game's clubs' colours with the side it is about.
     */
    static Drop drop(Events.Alert a) {
        Drop d = new Drop();
        d.alert = a;
        d.chip = chip(a.kind);
        d.colour = colour(a.kind);
        String t = a.title == null ? "" : a.title;
        int dot = t.indexOf(" · ");
        d.title = dot > 0 && dot < 24 && t.substring(0, dot).equals(t.substring(0, dot).toUpperCase(Locale.ROOT)) ? t.substring(dot + 3) : t;
        String[] lines = a.text == null ? new String[]{""} : a.text.split("\n");
        d.line = lines.length > 0 ? lines[0] : "";
        d.lineups = a.key != null && a.key.startsWith("L|");
        if (d.lineups) {
            d.chip = "LINE-UPS";
            d.line2 = lines.length > 1 ? lines[1] : "";
        }
        Game g = a.game;
        if (g != null) {
            d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
            d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
            d.side = side(a, g);
        }
        return d;
    }

    /** Pure: the side an alert is about: a goal's scorers ("… for Everton"), a red card's club; 0 for both or neither. */
    static int side(Events.Alert a, Game g) {
        String about = "goal".equals(a.kind) && a.text != null ? a.text.split("\n")[0] : "red".equals(a.kind) ? a.title : null;
        if (about == null) return 0;
        String lead = "goal".equals(a.kind) ? " for " : "· ";
        if (g.homeName != null && !g.homeName.isEmpty() && about.endsWith(lead + g.homeName)) return 1;
        if (g.awayName != null && !g.awayName.isEmpty() && about.endsWith(lead + g.awayName)) return 2;
        return 0;
    }

    /** Whether Homefield's own player has its scoreboard up (it drops the alerts itself). */
    public static boolean playerUp() {
        return ScoreOverlay.up;
    }

    public static String chip(String kind) {
        switch (kind == null ? "" : kind) {
            case "goal": return "GOAL";
            case "red": return "RED CARD";
            case "var": return "VAR";
            case "ht": return "HALF TIME";
            case "ft": return "FULL TIME";
            case "kickoff": return "KICK-OFF";
            case "lineups": return "LINE-UPS";
            case "drama": return "LATE DRAMA";
            case "table": return "LIVE TABLE";
            case "milestone": return "MILESTONE";
            case "f1live": return "F1 · LIGHTS OUT";
            case "f1grid": return "F1 · GRID";
            case "f1result": return "F1 · RESULT";
            case "weather": return "WEATHER";
            case "reminder": return "STARTS SOON";
            case "news": return "BREAKING NEWS";
            default: return kind == null ? "" : kind.toUpperCase(Locale.ROOT);
        }
    }

    public static int colour(String kind) {
        switch (kind == null ? "" : kind) {
            case "news": return 0xFFFFC21A;
            case "goal": return 0xFF3DDC84;
            case "red": return 0xFFFF5A5F;
            case "var": case "drama": return 0xFFFFB547;
            case "weather": return 0xFF8FC3FF;
            default: return kind != null && kind.startsWith("f1") ? 0xFFE10600 : PLAIN;
        }
    }

    /** The colour of the kinds with none of their own (half time, the line-ups, the table…): the board's block instead. */
    public static final int PLAIN = 0xFFDDE3FF;

    /** The ad-break screen up: the half-time and full-time pop-outs (alerts and stats) wait until it has gone. */
    private boolean holdBreak;

    /** The ad-break screen up (true) or gone (false): what waited comes out then. */
    void holdBreakMoments(boolean hold) {
        if (holdBreak == hold) return;
        holdBreak = hold;
        if (!hold && !dropping && !drops.isEmpty()) next();
    }

    /** Pure: whether an alert's kind (or a stats moment) waits while the ad-break screen is up: half time's and full time's. */
    static boolean waitsForAdBreak(String kind) {
        return "ht".equals(kind) || "ft".equals(kind);
    }

    private static boolean waits(Drop d) {
        return d != null && d.alert != null && waitsForAdBreak(d.alert.kind);
    }

    /** The halves whose minutes added have come out beside the board, "game|half": each once. */
    private final Set<String> addedShown = new java.util.HashSet<>();

    /** The minutes added out beside the board as an alert, once a half (the tab beside the board keeps them after). */
    private void addedOut(Game g, String added, int half) {
        if (g.id == null || !addedShown.add(g.id + "|" + half)) return;
        if (addedShown.size() > 200) addedShown.clear();
        if (small || !shows(c, FOOTBALL)) return;
        Drop d = addedDrop(g, added);
        if (d == null) return;
        d.own = true;
        d.homeCrest = bug.homeCrest;
        d.awayCrest = bug.awayCrest;
        // Kept out for the rest of the half (over the channel's own added-time board), unless switched off; a pop-up on
        // screen comes and goes as the rest.
        if (addedStays(c) && !popsOnScreen()) {
            standing = d;
            standingGame = g.id;
            standingPeriod = half;
        }
        drop(d);
    }

    // ---- the minutes added kept out beside the board until the half is over -------------------------------------------

    /** The minutes added out beside the board for the rest of their half: the alert, its game, its half. */
    private Drop standing;
    private String standingGame;
    private int standingPeriod;
    /** The alert out beside the board last; whether the minutes added are on their way in for another alert. */
    private Drop lastOut;
    private boolean addedGoing;

    /** Pure: whether the minutes added stay out now: the game live, not half or full time, still the half they came in. */
    /** Pure: the minutes added in the board's own tab: none while their panel stands out beside it (it says them). */
    static String boardAdded(String added, boolean panelStands) {
        return com.gathin.broadcast.AddedTime.boardAdded(added, panelStands);
    }

    static boolean addedStands(int state, boolean halftime, boolean live, int period, int standingPeriod) {
        return com.gathin.broadcast.AddedTime.stands(state == Game.LIVE, halftime, live, period, standingPeriod);
    }

    /**
     * Each frame drawn: the minutes added kept out beside the board (in for another alert and back out after it, back
     * out with the board after a replay), or let go once the half is over on the screen.
     */
    private void keepAdded(Game g, OverlayBug.Look l) {
        Drop s = standing;
        if (s == null) return;
        boolean on = !small && g != null && l != null && g.id != null && g.id.equals(standingGame)
                && addedStands(g.state, g.halftime, l.live, period(g, l.clock), standingPeriod);
        if (!on) {
            endAdded();
            return;
        }
        if (!dropping) {
            next();
            return;
        }
        boolean out = cur.isOut() && cur.drop() == s;
        if (out && !drops.isEmpty() && !addedGoing) {
            addedGoing = true;
            hideDrop();
        } else if (!out && lastOut == s && !cur.isOut()) {
            next();
        }
    }

    /** The half is over (or the game another): the minutes added go back in under the board. */
    private void endAdded() {
        Drop s = standing;
        standing = null;
        if (s != null && cur.isOut() && cur.drop() == s && !addedGoing) {
            addedGoing = true;
            hideDrop();
        }
    }

    /** Pure: the minutes added's alert ("ADDED TIME", "+4 minutes"), in added time's red; null for words that are no minutes. */
    static Drop addedDrop(Game g, String added) {
        int n;
        try {
            n = Integer.parseInt(added.replace("+", "").trim());
        } catch (RuntimeException e) {
            return null;
        }
        if (n <= 0) return null;
        Drop d = new Drop();
        d.chip = "ADDED TIME";
        d.colour = com.gathin.broadcast.AddedTime.RED;
        d.addedMins = n;
        d.title = "+" + n + (n == 1 ? " minute" : " minutes");
        d.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
        d.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        return d;
    }

    private void drop(Drop d) {
        if (small) return;
        // Another event of the game (a goal, a card, a substitution) while its VAR check is out or waiting: play went on.
        if (!"VAR".equals(d.chip) && d.addedMins <= 0 && !d.lineups && (d.own || d.gameId != null && d.gameId.equals(varOutGame))) {
            varOn(d.gameId != null ? d.gameId : varOutGame);
        }
        // A goal in the game: its penalty waiting for the kick is taken (scored, or play went on).
        if (d.key != null && penaltyFor != null && (d.own || penaltyFor.equals(d.gameId))) penaltyTaken(penaltyFor);
        if ("VAR".equals(d.chip)) {
            // VAR's check and decision go first: they are about now, and over in a minute or two.
            drops.addFirst(d);
            while (drops.size() > 4) drops.removeLast();
        } else {
            drops.addLast(d);
            while (drops.size() > 4) drops.removeFirst();
        }
        if (!dropping) next();
    }

    private void next() {
        h.removeCallbacks(nextDrop);
        addedGoing = false;
        // Nothing else to say: the minutes added back out, while their half lasts.
        if (!small && drops.isEmpty() && standing != null && !popsOnScreen()) drops.addLast(standing);
        if (small || drops.isEmpty()) {
            drops.clear();
            dropping = false;
            return;
        }
        dropping = true;
        // In a replay (the board away), or after a goal until play is back (its replays the channel's scoreboard stays
        // up in): the alert waits for live play. A VAR check's own comes at once.
        Drop first = drops.peekFirst();
        boolean var = first != null && (first.varCheck || first.why != null);
        // And while the classic pop-up is up, or a goal's restart pop-up is still to come: that first, then this.
        // The line-ups wait for Coming up's panel too: both go in the bottom-left corner, one at a time.
        if (replayAway || !var && (play.holding(System.currentTimeMillis()) || introBusy.getAsBoolean() || stories.busy() || cardView.busy() || posterUp())
                || first != null && first.lineups && comingUp.busy()) {
            h.postDelayed(nextDrop, 1000);
            return;
        }
        // The stats back in beside the board first, the alert coming out in their place.
        if (statsUp()) {
            foldStats(() -> h.post(nextDrop));
            return;
        }
        // A goal on the board: the alert once its band has gone, as broadcasters caption a goal after showing it.
        long wait = bug.getVisibility() == View.VISIBLE ? bug.bandLeft(System.currentTimeMillis()) : 0;
        if (wait > 0) {
            h.postDelayed(nextDrop, wait);
            return;
        }
        // The ad-break screen up: half time's and full time's wait (in their place), the rest come out.
        Drop d = null;
        if (holdBreak) {
            for (Drop x : drops) if (!waits(x)) { d = x; break; }
            if (d == null) {
                dropping = false;
                return;
            }
            drops.remove(d);
        } else {
            d = drops.pollFirst();
        }
        // A VAR check over before its turn came (its decision, or play went on): let go.
        if (d.varCheck && !VarExplained.checking(d.gameId, System.currentTimeMillis())) {
            h.post(nextDrop);
            return;
        }
        // A goal's scorer, when the after-goal pop-up showed that goal (its score, then its scorer): left out, the pop-up
        // said it.
        if (d.own && d.goalN > 0 && d.gameId != null && afterGoal.showed(d.gameId, d.side, d.goalN)) {
            h.post(nextDrop);
            return;
        }
        if (d.lineups && d.alert != null && d.alert.summary != null && d.alert.game != null && boardUp() && !(src instanceof FloatService)) {
            dropping = false;
            lineupsCard(d.alert);
            return;
        }
        lastOut = d;
        if (changed != null) changed.run();
        boolean onBoard = boardUp();
        // Notifications up on the screen (PopUps): a card of its own in the board's look, where the family put it for a
        // board where this one is; else out of the board as always.
        BoardDrop was = cur;
        cur = popsOnScreen() || d.panel != null && panelsFit() ? pop : strip;
        if (was != cur && was.isOut()) was.gone();
        boolean popUp = cur == pop;
        // A pop-up on screen drawn at its size (its words and shapes sized from it, not a picture scaled up), once, as set.
        float k = popUp ? popScale() : 1f;
        int bh = popUp ? Math.max(1, Math.round(popHeight() * k)) : boardH();
        // A player's picture standing up out of it (on any of its pages): the room above the strip for it.
        boolean pictured = d.photo != null || d.subs != null;
        if (d.turns != null) for (Drop t : d.turns) pictured |= t.photo != null;
        int popHead = pictured ? Math.round(bh * POP_HEAD) : 0;
        // The board's own strip, exactly what slides out of it, standing on its own (not the lower third, LowerThird).
        int[] lt = null;
        if (popUp) {
            cur.place(bug.stripLook(), unit() * TEXT * k, 0, false, popHead);
            cur.detach(true, true, com.gathin.tvhomephone.glass.Motion.reduced(c));
            // The broadcast look (Pop-up look, the default; a panel always): drawn whole now, only moved as it comes and goes.
            if (d.panel != null || com.gathin.broadcast.PopUps.broadcast(notifyLook(c)) && d.turns == null && BoardDrop.broadcastable(d)) {
                cur.place(bug.stripLook(), unit() * TEXT, 0, false, 0);
                cur.panel(0);
                lt = pop.broadcast(d, frameW, frameH, com.gathin.broadcast.BroadcastPop.sizeFactor(notifySize(c)));
            }
        } else {
            strip.detach(false, true, false);
            // On its own (no board up): where the board would be, round at both ends.
            cur.place(bug.stripLook(), unit() * TEXT, onBoard ? nearTuck() : 0, onBoard && sideLeft,
                    pictured ? (onBoard && bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES ? tilesHead() : head) : 0);
            cur.alone(!onBoard);
        }
        if (lt != null) {
            cur.strap(0);
            onScreen(lt[0], lt[1], 0);
        } else {
            sized(d, popUp, onBoard, bh, popHead, pictured);
        }
        cur.show(d);
        held(d, popUp, lt != null);
    }

    /** The strip's (or the old pop-up's) size for d, and where it goes: its words' width, the strap under it. */
    private void sized(Drop d, boolean popUp, boolean onBoard, int bh, int popHead, boolean pictured) {
        int room = popUp ? Math.max(1, Math.min(Math.round(popRoom() * popScale()), Math.round(frameW * (1f - 2 * com.gathin.broadcast.PopUps.SAFE))))
                : onBoard ? sideMax : Math.max(Math.round(unit() * 6), sideMax - tuck);
        // Two or more substitutions at once: the room beside the board, wider than an alert's, for every player on a page.
        boolean many = d.subs != null && Math.max(d.subs.on.length, d.subs.off.length) > 1;
        int w = cur.widthFor(d, bh, many ? Math.max(shortRoom(bh, room), Math.min(room, bh * 16)) : shortRoom(bh, room));
        // The penalty card as wide as its widest page, so it turns over without changing size (the widest measured last:
        // the strip keeps the last width it measured for its lines' runs).
        if (d.turns != null) {
            Drop widest = d;
            for (Drop t : d.turns) {
                int tw = cur.widthFor(t, bh, shortRoom(bh, room));
                if (tw > w) {
                    w = tw;
                    widest = t;
                }
            }
            w = cur.widthFor(widest, bh, shortRoom(bh, room));
        }
        // Stride's strap under it: the alert at least as wide as the strap.
        boolean strap = sponsored(c);
        cur.strap(strap ? BoardSide.strapRoom(bh) : 0);
        if (strap) w = Math.min(room, Math.max(w, tuck + Math.round(com.gathin.broadcast.Stride.width(com.gathin.broadcast.Stride.strapHeight(bh)))));
        if (popUp) onScreen(w, bh + popHead + cur.strap + pop.explain(d, w), popHead);
        else beside(strip, w, pictured);
    }

    /** How long d stays out once it is (lt: as the lower third, its WHY in its own words), and what it waits for. */
    private void held(Drop d, boolean popUp, boolean lt) {
        // The minutes added: out until their half is over (keepAdded takes them in), not for a few seconds; as a pop-up
        // on screen, held as the rest.
        if (d == standing && !popUp) return;
        // VAR explained: a check stays out until its decision, or until it is over (play on again, the data gone on past
        // it: varTick, VarCheck), CHECK_MAX_MS at most; a decision with its WHY under it.
        if (d.varCheck) {
            varOutAt = System.currentTimeMillis();
            varOutGame = d.gameId;
            varMoved = false;
            h.postDelayed(hide, VarExplained.CHECK_MAX_MS);
            return;
        }
        // The penalty card: out until its kick is in (penaltyRead takes it in), turning over to the taker and the keeper.
        if (d.penalty) {
            if (d.turns != null || penaltyCard == null || !java.util.Objects.equals(penaltyCard.gameId, d.gameId)) penaltyCard = d;
            turnPenalty(d, 0);
            h.postDelayed(hide, PENALTY_MAX_MS);
            return;
        }
        if (d.why != null) {
            Drop shown = d;
            // (a pop-up on screen grows its own explanation under it: BoardDrop.explain)
            if (!lt && !popUp) h.postDelayed(() -> showWhy(shown), BoardSide.SLIDE_MS);
            h.postDelayed(hide, Math.max(VarExplained.WHY_MS, cur.showFor(popUp ? POP_LEAST : DROP_MS)));
            return;
        }
        // (a pop-up on screen: in, then held about six seconds, its pages as long as they need)
        h.postDelayed(hide, cur.showFor(popUp ? POP_LEAST : DROP_MS));
    }

    private void hideDrop() {
        h.removeCallbacks(hide);
        if (!cur.isOut()) {
            why.gone();
            next();
            return;
        }
        Drop out = cur.drop();
        // A card or a substitution of the board's game: a quick line of its stats once it has gone.
        after(out, System.currentTimeMillis());
        // A check gone without its decision: the scan along the board stops with it.
        if (out != null && out.varCheck) bug.varCheck(0L);
        // The WHY folds back up under the decision first, then the decision goes in.
        if (why.isUp()) {
            why.close(() -> cur.fold(this::next));
            return;
        }
        cur.fold(this::next);
    }

    // ---- VAR explained: the check out of the board, then its decision with a WHY --------------------------------------

    /** Pure: VAR explained's alert beside the board: the chip in VAR's cyan, the game's clubs' colours at its far end. */
    static Drop varDrop(Game g, String title, String line) {
        Drop o = new Drop();
        o.chip = "VAR";
        o.colour = VarExplained.CYAN;
        o.title = title;
        o.line = line == null ? "" : line;
        o.own = true;
        if (g != null) {
            o.gameId = g.id;
            o.homeColour = OverlayBug.colour(g.homeColor, g.homeAlt);
            o.awayColour = OverlayBug.colour(g.awayColor, g.awayAlt);
        }
        return o;
    }

    /** A check under way ({about, reason, player}): out of the board until its decision, the scan along the board with it. */
    private void varCheckOut(Game g, String[] about) {
        varCheckOut(g, about, false);
    }

    /** The same; flag: from FotMob's flag alone (no words), which does not put a check out again soon after one came off. */
    private void varCheckOut(Game g, String[] about, boolean flag) {
        if (g == null || g.id == null || small) return;
        long now = System.currentTimeMillis();
        if (VarExplained.decidedLately(g.id, now) && !VarExplained.checking(g.id, now)) return;
        if (flag && VarExplained.endedLately(g.id, now)) return;
        varFlag = flag;
        Drop out = cur.isOut() ? cur.drop() : null;
        if (out != null && out.varCheck && g.id.equals(out.gameId)) return;
        for (Drop q : drops) if (q.varCheck && g.id.equals(q.gameId)) return;
        VarExplained.checkStarted(g.id, now);
        bug.varCheck(VarExplained.CHECK_MAX_MS);
        Drop d = varDrop(g, VarExplained.checkTitle(about[0]), VarExplained.checkLine(about[1], about[2]));
        d.varCheck = true;
        penaltyAside(g.id);
        drop(d);
    }

    /** A decision: in its check's place (turning over), else out of the board; its WHY folding down under it. */
    private void varDecisionOut(Game g, VarExplained.Call call) {
        if (g == null || g.id == null || small || call == null) return;
        long now = System.currentTimeMillis();
        // One decision a moment, whichever of ESPN and FotMob has it first.
        if (VarExplained.decidedLately(g.id, now) && !VarExplained.checking(g.id, now)) return;
        VarExplained.decided(g.id, now);
        long took = VarExplained.checkLength(g.id, now);
        bug.varCheck(0L);
        Drop d = varDrop(g, VarExplained.outcome(call), VarExplained.callLine(call.onField));
        d.why = VarExplained.whyOf(call, took);
        Drop out = cur.isOut() ? cur.drop() : null;
        if (out != null && out.varCheck && g.id.equals(out.gameId)) {
            // The check out now turns over into its decision, wider or narrower as its words need.
            h.removeCallbacks(hide);
            int bh = boardH();
            boolean onBoard = boardUp();
            int room = onBoard ? sideMax : Math.max(Math.round(unit() * 6), sideMax - tuck);
            if (cur == pop) {
                // in its place, its strip where it was where there is room for its explanation under it
                int ph = Math.max(1, Math.round(popHeight() * popScale()));
                int pw = cur.widthFor(d, ph, shortRoom(ph, Math.round(popRoom() * popScale())));
                turningOver = true;
                onScreen(pw, ph + pop.head + pop.strap + pop.explain(d, pw), pop.head);
                turningOver = false;
            } else {
                beside(strip, cur.widthFor(d, bh, shortRoom(bh, room)), false);
            }
            cur.turnTo(d);
            if (cur != pop) h.postDelayed(() -> showWhy(d), 360L);
            h.postDelayed(hide, cur == pop ? Math.max(VarExplained.WHY_MS, cur.showFor(POP_LEAST)) : VarExplained.WHY_MS);
            if ("no_penalty".equals(call.kind)) penaltyGone(g.id);
            return;
        }
        // A check still waiting its turn: the decision in its place.
        drops.removeIf(q -> q.varCheck && g.id.equals(q.gameId));
        penaltyAside(g.id);
        drop(d);
        if ("no_penalty".equals(call.kind)) penaltyGone(g.id);
    }

    /** The decision's WHY folding down from under it, in the board's look, while it is still the one out. */
    private void showWhy(Drop d) {
        if (!running || small || !cur.isOut() || cur.drop() != d || d.why == null) return;
        FrameLayout.LayoutParams sl = (FrameLayout.LayoutParams) cur.getLayoutParams();
        if (cur == pop) {
            // A pop-up on screen: the WHY under it, in the board's view's own terms (it folds down there only where that
            // view reaches; else the decision says it alone).
            int vx = boardX - boardAt, vy = boardY - head;
            sl = new FrameLayout.LayoutParams(sl.width, sl.height);
            sl.leftMargin = ((FrameLayout.LayoutParams) cur.getLayoutParams()).leftMargin - vx;
            sl.topMargin = ((FrameLayout.LayoutParams) cur.getLayoutParams()).topMargin - vy;
            if (sl.leftMargin < 0 || sl.topMargin < 0) return;
        }
        float u = unit() * TEXT;
        boolean left = cur != pop && boardUp() && sideLeft;
        int tk = cur != pop && boardUp() ? nearTuck() : 0;
        int width = VarWhy.widthFor(u, sl.width - tk);
        int height = why.set(bug.stripLook(), d.why, u, width, left);
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) why.getLayoutParams();
        l.width = width;
        l.height = height;
        l.leftMargin = left ? sl.leftMargin + sl.width - tk - width : sl.leftMargin + tk;
        l.topMargin = sl.topMargin + sl.height;
        why.setLayoutParams(l);
        if (changed != null) changed.run();
        why.open();
    }

    /**
     * ESPN's commentary as the board read it (main thread): a VAR check or decision for its own game not seen before, on
     * the board once the picture has reached the read (st): the data has it before the picture shows it.
     */
    private void varFromEspn(Game g, List<VarExplained.Seen> all, com.gathin.broadcast.AsSeen.Stamp st) {
        List<VarExplained.Seen> fresh = VarExplained.fresh(g.id, all);
        boolean own = g.id != null && g.id.equals(lastId) && mode == FOOTBALL_MODE;
        if (!own || !running || !varExplained(c) || !shows(c, FOOTBALL) || fresh.isEmpty()) return;
        varHeld.add(g.id, st, () -> sayVar(g, fresh));
    }

    /**
     * FotMob's live commentary as the board read it (main thread): a VAR check or decision for its own game not seen
     * before (none from before the board came up), once the picture has reached the read. A quick check that leaves the
     * referee's call as it was is written up there and nowhere else: neither ESPN's commentary nor FotMob's events have it.
     */
    private void varFromTicker(Game g, List<VarExplained.Seen> all, com.gathin.broadcast.AsSeen.Stamp st) {
        List<VarExplained.Seen> fresh = VarExplained.fresh(g.id + "|ltc", all);
        boolean own = g.id != null && g.id.equals(lastId) && mode == FOOTBALL_MODE;
        if (!own || !running || !varExplained(c) || !shows(c, FOOTBALL) || fresh.isEmpty()) return;
        varHeld.add(g.id, st, () -> sayVar(g, fresh));
    }

    /** VAR's checks and decisions read before, out of the board now the picture has reached them (still its own game). */
    private void sayVar(Game g, List<VarExplained.Seen> fresh) {
        boolean own = g.id != null && g.id.equals(lastId) && mode == FOOTBALL_MODE;
        if (!own || !running || !varExplained(c) || !shows(c, FOOTBALL)) return;
        for (VarExplained.Seen s : fresh) {
            if (s.call != null) {
                VarExplained.enrich(s.call, VarExplained.fotmobVars(g.id));
                varDecisionOut(g, s.call);
            } else if (s.about != null) {
                varCheckOut(g, s.about);
            }
        }
    }

    /**
     * FotMob's read for the board's own game (main thread): a check FotMob has under way (its scan along the board without
     * VAR explained), and a decision only it has; on the board once the picture has reached the read (st).
     */
    private void varFromFotMob(Game g, FotMob.Match m, com.gathin.broadcast.AsSeen.Stamp st) {
        List<String[]> fresh = VarExplained.freshFotmob(g.id, m.vars);
        boolean pending = m.varPending;
        List<String[]> reds = new ArrayList<>(m.reds);
        // FotMob no longer flagging the check its flag put out: over, once the picture reaches the read.
        boolean flagOff = !pending && varFlag && g.id.equals(varOutGame) && varOutAt > 0;
        if (!pending && fresh.isEmpty() && !flagOff) return;
        varHeld.add(g.id, st, () -> {
            if (flagOff) varOn(g.id);
            if (!running || !g.id.equals(lastId) || mode != FOOTBALL_MODE) return;
            if (!varExplained(c)) {
                if (pending) bug.varCheck(8_000L);
                return;
            }
            if (!shows(c, FOOTBALL)) return;
            long now = System.currentTimeMillis();
            if (pending) varCheckOut(g, VarExplained.noCheck(), true);
            for (String[] e : fresh) {
                VarExplained.Call call = VarExplained.fromFotMob(e, reds);
                if (call == null || VarExplained.decidedLately(g.id, now) && !VarExplained.checking(g.id, now)) continue;
                varDecisionOut(g, call);
            }
        });
    }

    /** The game has gone on past its VAR check (another event, the commentary's next line, FotMob's flag gone, a goal). */
    private void varOn(String gameId) {
        if (gameId == null) return;
        Drop out = cur.isOut() ? cur.drop() : null;
        boolean waiting = false;
        for (Drop q : drops) waiting |= q.varCheck && gameId.equals(q.gameId);
        if ((out == null || !out.varCheck || !gameId.equals(out.gameId)) && !waiting) return;
        varMoved = true;
        // One still waiting its turn goes with it.
        if (waiting && (out == null || !out.varCheck)) VarExplained.checkEnded(gameId, System.currentTimeMillis());
    }

    /**
     * The check out of the board, each tick: off as soon as it is over (VarCheck: the game gone on past it, the picture
     * back in live play, the channel's scoreboard back after the replays, or its longest), the scan along the board with it.
     */
    private void varTick(long now) {
        Drop out = cur.isOut() ? cur.drop() : null;
        if (out == null || !out.varCheck || varOutAt <= 0) return;
        if (!com.gathin.broadcast.VarCheck.over(now - varOutAt, false, varMoved, play.wideMs(now), play.backSince(varOutAt, now))) return;
        VarExplained.checkEnded(out.gameId, now);
        varOutAt = 0;
        varMoved = false;
        bug.varCheck(0L);
        hideDrop();
    }

    /** For the tests and the previews: an alert dropped now. */
    void show(Drop d) {
        drop(d);
    }

    // ---- test notifications (the player's options, PlayerTests): each moment on demand, nothing kept ----------------

    /** A test's made-up game, shown while nothing else is on the board; how long the board stays up for a test at least. */
    private Game testGame;
    private long testUntil, addedFrom, addedUntil;
    private static final long TEST_MS = 12_000L, ADDED_MS = 12_000L, OPEN_MS = 700L;

    /** Whether a test keeps the board up with its made-up game: a while, and until what it put out is back in. */
    private boolean testing(long now) {
        if (testGame == null || testUntil == 0) return false;
        if (now < testUntil || dropping || statsUp() || lineupsUp() || bug.bandLeft(now) > 0) return true;
        testUntil = 0;
        return false;
    }

    /** The game a test is shown on: the board's own when it shows a football game, else a made-up one (TestAlerts). */
    private Game testGame(long now) {
        Game g = mode == FOOTBALL_MODE ? screen.game(now) : null;
        if (g != null) return g;
        if (testGame == null) testGame = com.gathin.tvhomephone.sports.TestAlerts.sample(c, null);
        return testGame;
    }

    /** A test on the board: at once when it is up, else once the made-up game has come up on it. False: not now. */
    private boolean test(Runnable r) {
        if (!running || small || hidden) return false;
        long now = System.currentTimeMillis();
        testGame(now);
        testUntil = Math.max(testUntil, now + TEST_MS);
        if (boardUp()) {
            r.run();
            return true;
        }
        draw(now);
        h.postDelayed(() -> {
            if (running && !small) r.run();
        }, OPEN_MS);
        return true;
    }

    /** Tests: a goal for side (1 home, 2 away) on the board with the goal sound chosen, then its scorer beside it. */
    boolean testGoal(int side) {
        if (bug.bandLeft(System.currentTimeMillis()) > 0) return false;
        return test(() -> {
            long now = System.currentTimeMillis();
            Game g = testGame(now);
            bug.goalLook(goalLook(c));
            if (g != null) bug.teams(g.homeId, g.awayId);
            bug.goal(side);
            com.gathin.broadcast.Sfx.goal(c, PlayerIntro.goalSound(c));
            if (changed != null) changed.run();
            h.postDelayed(() -> testScorer(g, side), bug.bandLeft(now) + 2_000L);
        });
    }

    /** Tests: a goal's scorer beside the board, standing up out of it when he has a photo. */
    boolean testScorer(int side) {
        return test(() -> testScorer(testGame(System.currentTimeMillis()), side));
    }

    /** The side's latest scorer in g (else a made-up one) beside the board, as the board captions a goal. */
    private void testScorer(Game g, int side) {
        if (!running || small) return;
        String[] goal = lastGoal(g, side);
        if (goal == null) goal = new String[]{"TEST|scorer", side == 1 ? "A. Player" : "B. Player", "67'", side == 1 ? "home" : "away", ""};
        Drop d = goalDrop(g, goal);
        d.homeCrest = bug.homeCrest;
        d.awayCrest = bug.awayCrest;
        enrich(d, g, goal[1], "home".equals(goal[3]) ? g.homeName : g.awayName);
    }

    /** Tests: the game's stats out beside the board, one after another. False while something else is out. */
    boolean testStats() {
        if (dropping || statsUp() || lineupsUp()) return false;
        return test(() -> {
            if (dropping || statsUp() || lineupsUp()) return;
            showStats(testStats(mode == FOOTBALL_MODE && lastId.equals(statsFor) ? statsNow() : new HashMap<>()));
        });
    }

    /**
     * Pure: the stats a test shows: the game's own at half time's moment when they have been read, else made-up ones,
     * one of each kind a stat can be (a bar, the form, two places, one line).
     */
    static List<String[]> testStats(Map<String, String[]> by) {
        List<String[]> pick = statsFor("ht", by);
        if (!pick.isEmpty()) return pick;
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{"Possession", "58%", "42%"});
        out.add(new String[]{"Shots", "12", "7"});
        out.add(new String[]{"Form", "WWDLW", "LDWWD", "form"});
        out.add(new String[]{"League table", "4th · 31 pts", "9th · 22 pts", "text"});
        out.add(new String[]{"Player of the match", "C. Player · 2 goals", "", "one"});
        return out;
    }

    /** Tests: a line-ups alert's card beside the board (after what is out now, as a real one). */
    boolean testCard(Events.Alert a) {
        if (a == null || a.summary == null || a.game == null) return false;
        return test(() -> lineupsCard(a));
    }

    /** Tests: a substitution beside the board (OFF, then ON), then three at once (made up). */
    boolean testSub() {
        return test(() -> {
            Game g = testGame(System.currentTimeMillis());
            Drop d = subDrop(g, new String[]{"Substitution", "71", "1", "Alex Player", "", "Ben Example", ""});
            Drop three = subDrop(g, java.util.Arrays.asList(
                    new String[]{"Substitution", "78", "2", "Carl Sample", "", "Dan van Test", ""},
                    new String[]{"Substitution", "78", "2", "Eli Demo", "", "Finn Trial", ""},
                    new String[]{"Substitution", "78", "2", "Gus Mock", "", "Hal Pilot", ""}));
            for (Drop x : new Drop[]{d, three}) {
                x.own = mode != F1_MODE;
                x.homeCrest = bug.homeCrest;
                x.awayCrest = bug.awayCrest;
                drop(x);
            }
        });
    }

    /**
     * Tests: VAR checking, its line scanning across the board; with VAR explained on, its check out of the board ("Checking a
     * penalty", possible handball) and 8 s later its decision turning over in its place with the WHY folding down (made up).
     */
    boolean testVar() {
        return test(() -> {
            if (!varExplained(c) || mode == F1_MODE) {
                bug.varCheck(8_000L);
                if (changed != null) changed.run();
                return;
            }
            long now = System.currentTimeMillis();
            Game g = testGame(now);
            g.id = "test-var";
            varCheckOut(g, new String[]{"penalty", VarExplained.HANDBALL, "Sam Okafor"});
            // As if the check began 85 s before its decision (the test shows it for 8 s).
            VarExplained.checkBegan(g.id, now - 77_000L);
            if (changed != null) changed.run();
            h.postDelayed(() -> {
                VarExplained.Call call = new VarExplained.Call();
                call.kind = "no_penalty";
                call.reason = VarExplained.HANDBALL;
                call.player = "Sam Okafor";
                call.onField = 1;
                varDecisionOut(g, call);
            }, 8_000L);
        });
    }

    /** Tests: the added time put up beside the clock for a few seconds (the board red, steady), and its alert beside it. */
    boolean testAdded() {
        if (System.currentTimeMillis() < addedUntil) return false;
        return test(() -> {
            long now = System.currentTimeMillis();
            addedFrom = now;
            addedUntil = now + ADDED_MS;
            testUntil = Math.max(testUntil, addedUntil);
            if (changed != null) changed.run();
            draw(now);
            Drop d = addedDrop(testGame(now), "+4");
            if (d != null && mode != F1_MODE) {
                d.own = true;
                d.homeCrest = bug.homeCrest;
                d.awayCrest = bug.awayCrest;
                drop(d);
            }
        });
    }

    /** Tests: a made-up penalty shootout under the board, a kick every few seconds, into sudden death. */
    boolean testPens() {
        if (System.currentTimeMillis() < pensTestUntil) return false;
        return test(() -> {
            long now = System.currentTimeMillis();
            pensShownFor = "";
            pensTestFrom = now;
            pensTestUntil = now + (Shootout.TEST_HOME.length + Shootout.TEST_AWAY.length + 2) * Shootout.TEST_EVERY_MS;
            testUntil = Math.max(testUntil, pensTestUntil);
            if (changed != null) changed.run();
            draw(now);
        });
    }

    /** Tests: a goal's milestone ("3rd of the season"), then a yellow card's ("One more and he's banned"), beside the board. */
    boolean testMilestones() {
        return test(() -> {
            Game g = testGame(System.currentTimeMillis());
            Drop goal = goalDrop(g, new String[]{"TEST|milestone", "A. Player", "67'", "home", ""});
            goal.tag = Milestones.goal(1, 3, false);
            goal.tagKind = BoardDrop.TAG_GOAL;
            Drop card = yellowDrop(g, new String[]{"71'", "Yellow Card", "B. Player", "away", "TEST|yellow", ""}, Milestones.ONE_MORE);
            for (Drop x : new Drop[]{goal, card}) {
                x.own = mode != F1_MODE;
                x.homeCrest = bug.homeCrest;
                x.awayCrest = bug.awayCrest;
                drop(x);
            }
        });
    }

    private void testAdded(OverlayBug.Look l, long now) {
        addedTest(l, (now - addedFrom) / 1000);
        // As in a game (AddedTime): no +N tab of the board's own while its panel is out with Added time stays on.
        l.added = boardAdded(l.added, addedStays(c) && cur.isOut() && cur.drop() != null && cur.drop().addedMins > 0);
    }

    /**
     * Pure: a look in the added time's test, secs into it: "+4" beside the clock, the clock going on from its half's end
     * (the first half's before the 45th minute, else the second's), the score alive as in added time.
     */
    static void addedTest(OverlayBug.Look l, long secs) {
        int m = minuteOfClock(l.clock);
        int end = m >= 0 && m < 45 ? 45 : 90;
        long s = Math.max(0, secs);
        l.clock = String.format(Locale.UK, "%d:%02d", end + s / 60, s % 60);
        l.added = "+4";
        l.live = true;
        l.stoppage = true;
    }

    List<Drop> waiting() {
        return new ArrayList<>(drops);
    }
}
