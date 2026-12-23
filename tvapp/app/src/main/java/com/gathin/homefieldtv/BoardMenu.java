package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import java.util.Locale;

/**
 * The scoreboard and logo menu over Homefield TV's player: the TV launcher's menu over TiviMate copied (BoardCover, "its
 * menu over the match: OK held"), for the family's "hold down ok when I'm in full screen on the homefield tv app and the
 * scoreboard pop up settings menu comes up ..., and then I can turn the scoreboard and logo on and off just like it is on
 * tivimate". OK held while a channel plays full screen with nothing over the picture opens it (LiveScreen.okLong, then
 * BoardLayer.okLong), on every channel, over a match or not; what it sets with no match on the channel is kept for the
 * next one. It is the only place for the scoreboard's and the logo's settings (Settings has no page for them now).
 *
 * <p>Its layout, the one the family chose ("B. Home page with quick controls"): a dark frosted panel in the middle,
 * "Scoreboard and logo" and the match and channel under it, then the quick controls, two rows of four cards the remote
 * starts on (Scoreboard, Board style, Board size, Move board; Logo cover, Logo look, Logo size, Only in matches), then
 * eight tiles, each a short page of its own at the right of the screen (Notifications, Sound, Before kick-off, During
 * the match, After the match, Timing, Logo details, More). Every line of the flat menu before (M_SIZE to M_COMING_UP)
 * is in exactly one place (QUICK, PAGES), each doing what it did (BoardLayer's menuHost, unchanged).
 *
 * <p>The remote: Up, Down, Left and Right go across the cards and tiles; Left and Right on a card that is a choice
 * (Board style, Board size, Logo look, Logo size) change it, as the lines did; OK on a switch turns it over, OK on a tile
 * opens its page, OK on Board size or Logo size opens a small editor of the size, height and width under the card. On a
 * page Up and Down go along its rows, Left and Right change the one the remote is on, OK does it; Back goes back to the
 * home page with that tile on, Back there closes the menu. The focus glides from one to the next (GLIDE_MS). On Board
 * style, My scoreboards, Logo look, Whitebrook Road style and This channel's logo, what Left and Right choose is drawn
 * (MenuPreviews). It closes itself after MENU_MS without a key, and goes away at once when anything comes over the
 * picture or the screen changes (BoardLayer's gate and stop). The channel keys, the numbers and the volume go on to the
 * live screen. It is drawn only when something changes (a key, the glide, a preview's slide) and draws without making
 * anything: its words are cut to fit as they change.
 */
final class BoardMenu extends View {
    /** What the menu asks of the scoreboard over the player (BoardLayer). */
    interface Host {
        /** The lines' values as they stand now (worked out as it opens and after each key, never while drawing). */
        MenuState state();

        /** Left (-1) or Right (1) on a line: a switch turned over, a choice the one before or after. */
        void step(int line, int step);

        /** OK on a line: true when it did something of its own; false, it steps on as Right does. */
        boolean ok(int line);
    }

    /** It closes itself after this long without a key (the launcher's MENU_MS). */
    static final long MENU_MS = 15_000L;
    /** The focus's glide from one card or row to the next, as the Coming up panels'. */
    static final long GLIDE_MS = 180L;

    /** What the menu's lines say: each switch and choice as it stands. */
    static final class MenuState {
        boolean boardShown = true, logoOn = true, lineups = true, ask = true, alerts = true, var = true, swish = true, fullTime = true;
        /** The stats beside the board (BoardStats); the group "Stats to show" is on (SideStats.GROUPS) and whether it is on. */
        boolean stats = true, statOn = true;
        /** The story cards' switches (Stories.SWITCHES, in order). */
        boolean replay = true, liveTable = true, ftCard = true;
        /** Player in focus, cards and bans, the aggregate bar (MatchExtras). */
        boolean spotlight = true, bans = true, aggregate = true;
        /** Coming up's pop-ups (ComingUp), before and after a match. */
        boolean comingUp = true;
        /**
         * Coming up's look (ComingUp.LOOKS: the Studio sofa, the default, another matchday look or Auto, COMPACT, POSTER or
         * COLLAGE: the panels in the pop-up and on Sports' row).
         */
        String comingUpLook = com.gathin.broadcast.ComingUp.DEFAULT;
        /** The poster artwork's address (PosterArt; set on the phone, synced), "" for none. */
        String posterArt = "";
        /** The logo's cover only while a match is on (CoverSpots.matchesOnly). */
        boolean coverMatches;
        String statName = com.gathin.broadcast.SideStats.GROUPS[0][1];
        /** Back to the standard places on every channel (else this channel's); the match on the channel live now. */
        boolean every, live;
        /** The board's and the cover's size, as a share of the standard ones. */
        int boardSize = 100, logoSize = 100;
        /** The board's height and width and the cover's, as a share of the standard ones (the board's width of its natural one). */
        int boardHeight = 100, boardWidth = 100, logoHeight = 100, logoWidth = 100;
        /** The look chosen; the board drawn now (one of My scoreboards, else the look); the looks either side of it. */
        String look = "", lookNow = "", lookBefore = "", lookAfter = "";
        /** One of My scoreboards in use, "" for none. */
        String mine = "";
        /** The logo's look chosen and those either side of it (BoardPrefs.logoLookWords), its picture tag in words. */
        String logoLook = BoardPrefs.logoLookWords(BoardPrefs.CHANNEL_LOGO), logoBefore = "", logoAfter = "",
                logoTag = com.gathin.broadcast.CoverLooks.tagWords(null, "");
        /** This channel's own logo, the style, the wordmark's words, the background, in words. */
        String logoHere = "As the rest", logoStyle = "1 of 54", logoWhat = "Auto, from the game", logoGround = "Plate";
        /** A general channel (the name alone), the competition's logo beside it, LIVE along its foot. */
        boolean logoNameOnly, logoComp = true, logoLive = true;
        /** Event's extras on: Up next, prayer time, clock and weather, the picture and sound marks. */
        boolean next = true, prayer = true, clock = true, marks = true;
        String timing = "", usual = "", popups = "", sound = "";
        /** What the board shows before kick-off (PreKick: the countdown and facts, the countdown, the kick-off's time). */
        String preKick = com.gathin.broadcast.PreKick.FACTS;
        /** The card reveal before a moment's stats (FixturePosters: the fixture poster, a matchday look or Auto, the classic card). */
        String reveal = com.gathin.broadcast.FixturePosters.POSTER;
        /** The moment the card's preview plays at (FixturePosters.MOMENTS): before kick-off, half time, full time. */
        String cardMoment = com.gathin.broadcast.FixturePosters.PRE;
        /** What the card's last preview said beside it ("Example: Inter v Milan"), shown on its row as the menu comes back; "" for nothing. */
        String cardNote = "";
        /** What a try could not show or showed instead ("Example: Inter v Milan"), said on its line as the menu comes back; "" for none. */
        String tryNote = "";
        /** The line that note is said on (-1: none). */
        int tryNoteLine = -1;
        /** Family predictions (BoardPicks): the facts' line, the picker and the leaderboard at full time. */
        boolean predict = true;
        /**
         * Notifications out of the board or up on the screen (PopUps.modeWords), and where a pop-up goes for the board where
         * it is now (at the top or the bottom: each its own choice).
         */
        String notify = com.gathin.broadcast.PopUps.modeWords(com.gathin.broadcast.PopUps.OUT),
                notifyAt = com.gathin.broadcast.PopUps.placeWords(com.gathin.broadcast.PopUps.LOWER_THIRD);
        boolean notifyTop = true;
        /** How big a pop-up on screen is, in words (PopUps.sizeWords). */
        String notifySize = com.gathin.broadcast.PopUps.sizeWords(com.gathin.broadcast.PopUps.SIZE_HALF);
        /** Whether the notifications pop up on the screen (where they go applies only then). */
        boolean notifyScreen;
        /** The pop-ups' look on screen, in words (PopUps.lookWords: Broadcast, the default, or Match my scoreboard). */
        String notifyLook = com.gathin.broadcast.PopUps.lookWords(com.gathin.broadcast.PopUps.LOOK_BROADCAST);
        /** The match card before kick-off, at half time and at full time, its stats after it (MatchCard), on unless off. */
        boolean matchCard = true;
        /** Break intros (BreakIntros), on unless off; whether the TV's intros folder holds any. */
        boolean intros = true, introVideos;
        /** Look ahead for breaks (the break intros' look-ahead), on unless off. */
        boolean lookAhead = true;
        /** Broadcast mode (the ad breaks filled: BreakIntros, BreakProgramme), on unless off; highlights and stats in them. */
        boolean broadcast = true, breakClips = true, breakStats = true;
        /** The match graphics (MatchGfx) by group: before kick-off, in the match, at half time and full time; on unless off. */
        boolean gfxBefore = true, gfxDuring = true, gfxBreak = true;
        /** The pop-up sound, in words (Sfx.popWords: Mixed, the default, or Rush, Matchday or Whoosh for all). */
        String popSound = com.gathin.broadcast.Sfx.popWords(com.gathin.broadcast.Sfx.POP_DEFAULT);
        /** Up by hand, in words (BoardPrefs.handWords). */
        String hand = "Off";
        /** The goal animation chosen, in words (GoalLooks.name). */
        String goalLook = com.gathin.broadcast.GoalLooks.name(com.gathin.broadcast.GoalLooks.DEFAULT);
        /** This channel has the family's logo cover lined up (CoverHere: Remove logo cover is offered). */
        boolean coverHere;
        /** The channel on now ("" when there is none), and the line under the title (BoardLayer.menuLine). */
        String channel = "", note = "";
        /** The score ticker along the bottom, the Up next card by the board, my team (BoardTicker.teamWords). */
        boolean ticker, upNext = true;
        String myTeam = "Off";
    }

    /**
     * Every setting the menu has, by id (the flat list's order before, kept so each keeps its id): sizes and places, the
     * two switches, the logo's cover and its looks, the board's look, and the rest; M_COVER_MATCHES the newest.
     */
    static final int M_SIZE = 0, M_HEIGHT = 1, M_WIDTH = 2, M_MOVE = 3, M_LOGO_SIZE = 4, M_LOGO_HEIGHT = 5, M_LOGO_WIDTH = 6,
            M_MOVE_LOGO = 7, M_RESET_SIZE = 8, M_HAND = 9,
            M_BOARD = 10, M_LOGO = 11, M_COVER_LINE_UP = 12, M_COVER_REMOVE = 13,
            M_LOGO_LOOK = 14, M_LOGO_HERE = 15, M_LOGO_STYLE = 16, M_LOGO_WHAT = 17,
            M_LOGO_CHANNEL = 18, M_LOGO_TAG = 19, M_LOGO_GROUND = 20, M_LOGO_COMP = 21, M_LOGO_LIVE = 22, M_LOGO_NEXT = 23,
            M_LOGO_PRAYER = 24, M_LOGO_CLOCK = 25, M_LOGO_MARKS = 26, M_LOOK = 27,
            M_LINEUPS = 28, M_PREKICK = 29, M_MINE = 30, M_NEW = 31, M_TIMING = 32, M_USUAL = 33, M_NOW = 34, M_ASK = 35, M_ALERTS = 36,
            M_NOTIFY = 37, M_NOTIFY_AT = 38, M_NOTIFY_SIZE = 39, M_VAR = 40,
            M_POPUPS = 41, M_GOAL = 42, M_SOUND = 43, M_SWISH = 44, M_FULLTIME = 45, M_STATS = 46, M_STAT_PICK = 47,
            M_SPOT = 48, M_BANS = 49, M_AGG = 50,
            M_RESET = 51, M_TRY = 52, M_MATCH = 53, M_PREDICT = 54,
            // the story cards (Stories): a goal's How it happened, the live table, the full-time summary
            M_REPLAY = 55, M_LIVE_TABLE = 56, M_FT_CARD = 57,
            M_TICKER = 58, M_UPNEXT = 59, M_MYTEAM = 60,
            // Coming up: the games on the family's channels, in the build-up and after the match (ComingUp)
            M_COMING_UP = 61,
            // the logo's cover only while a match is on
            M_COVER_MATCHES = 62,
            // the pop-ups' look on screen (PopUps.LOOKS), and the match card with its stats (MatchCard)
            M_NOTIFY_LOOK = 63, M_MATCH_CARD = 64,
            // the card reveal at the match card's moments: the fixture poster, a matchday look or Auto, or the classic card
            // (FixturePosters)
            M_REVEAL = 65,
            // the pop-up sound as a pop-out comes in and goes out (Sfx.POP_SOUNDS)
            M_POP_SOUND = 66,
            // break intros: the competition's title sequence as the channel goes to an ad break, and one played by hand
            // (BreakIntros)
            M_INTROS = 67, M_INTRO_NOW = 68,
            // the break intros' look-ahead: the picture read a little before it is shown, so an intro ends as the break
            // starts (AheadWatch)
            M_LOOK_AHEAD = 69,
            // Coming up's look: the Studio sofa (the default) or another matchday look or Auto, the compact panels, the posters
            // with the players' photos, or the collage (ComingUp)
            M_COMING_UP_LOOK = 70,
            // Broadcast mode: the ad breaks around a match filled (the intro, highlights, the stats, the look-ahead), and
            // its highlights and stats each (BreakProgramme)
            M_BROADCAST = 71, M_BREAK_CLIPS = 72, M_BREAK_STATS = 73,
            // the match graphics (MatchGfx) by group: before kick-off, in the match, at half time and full time
            M_GFX_BEFORE = 74, M_GFX_DURING = 75, M_GFX_BREAK = 76,
            // the matchday posters' artwork (PosterArt): set on the phone, shown here
            M_POSTER_ART = 77,
            // the card's preview (the family: "a setting where I can preview the card posters and they'll come up on
            // screen"): Left and Right choose its moment, OK plays it over the picture now in the look Card reveal has
            M_CARD_NOW = 78,
            // the tries of their own (the family: "give me the option to press ok for the scoreboards, pop ups, logos etc
            // to come up to test what it looks like"), where OK already does something on the setting itself: the board
            // in the style and size chosen, and the logo cover, over the picture for a few seconds, then the menu again
            M_BOARD_NOW = 79, M_LOGO_NOW = 80;
    static final int LINES = 81;

    // ---- where each setting is ------------------------------------------------------------------------------------------

    /** The home page (no page open), and the pages: the eight tiles' and the two size editors under their cards. */
    static final int HOME = -1, P_NOTIFY = 0, P_SOUND = 1, P_BEFORE = 2, P_DURING = 3, P_AFTER = 4, P_TIMING = 5, P_LOGO = 6,
            P_MORE = 7, P_BOARD_SIZE = 8, P_LOGO_SIZE = 9;
    static final int TILES = 8, COLS = 4;
    /** A tile on the home page, as `at` names it: TILE + its page. */
    static final int TILE = 1000;
    /** The quick controls, two rows of four, in order. */
    static final int[] QUICK = {M_BOARD, M_LOOK, M_SIZE, M_MOVE, M_LOGO, M_LOGO_LOOK, M_LOGO_SIZE, M_COVER_MATCHES};
    static final String[] TILE_NAMES = {"Notifications", "Sound", "Before kick-off", "During the match", "After the match",
            "Timing", "Logo details", "More"};
    static final String[] TILE_WORDS = {"Pop-ups, where, size, VAR", "Goal sound, swishes", "Broadcast mode, countdown, line-ups",
            "Stats, spotlight, ticker, bans", "Full time, summary, table", "In step with your picture",
            "Words, tag, background, extras", "Choose a game, my team, reset"};
    /** Each page's rows, in order (the two editors' first row is their card's own line). */
    static final int[][] PAGES = {
            {M_NOTIFY, M_NOTIFY_AT, M_NOTIFY_SIZE, M_NOTIFY_LOOK, M_VAR, M_POPUPS, M_GOAL, M_ALERTS, M_COMING_UP, M_COMING_UP_LOOK,
                    M_POSTER_ART},
            {M_SOUND, M_SWISH, M_POP_SOUND},
            {M_BROADCAST, M_PREKICK, M_MATCH_CARD, M_REVEAL, M_CARD_NOW, M_INTROS, M_INTRO_NOW, M_LOOK_AHEAD, M_BREAK_CLIPS, M_BREAK_STATS,
                    M_LINEUPS, M_PREDICT, M_ASK, M_GFX_BEFORE},
            {M_STATS, M_STAT_PICK, M_SPOT, M_BANS, M_AGG, M_REPLAY, M_TICKER, M_UPNEXT, M_LIVE_TABLE, M_MATCH, M_GFX_DURING},
            {M_FULLTIME, M_FT_CARD, M_GFX_BREAK},
            {M_TIMING, M_USUAL, M_NOW},
            {M_COVER_LINE_UP, M_COVER_REMOVE, M_MOVE_LOGO, M_LOGO_NOW, M_LOGO_HERE, M_LOGO_STYLE, M_LOGO_WHAT, M_LOGO_CHANNEL, M_LOGO_TAG,
                    M_LOGO_GROUND, M_LOGO_COMP, M_LOGO_LIVE, M_LOGO_NEXT, M_LOGO_PRAYER, M_LOGO_CLOCK, M_LOGO_MARKS},
            {M_HAND, M_MYTEAM, M_MINE, M_NEW, M_BOARD_NOW, M_TRY, M_RESET_SIZE, M_RESET},
            {M_SIZE, M_HEIGHT, M_WIDTH},
            {M_LOGO_SIZE, M_LOGO_HEIGHT, M_LOGO_WIDTH}};

    /** Pure: where a setting is, in words ("Quick controls", "Board size editor", "Notifications"); "" for none. */
    static String where(int line) {
        for (int q : QUICK) if (q == line) return "Quick controls";
        for (int p = 0; p < PAGES.length; p++) {
            for (int i = p >= TILES ? 1 : 0; i < PAGES[p].length; i++) {
                if (PAGES[p][i] == line) return p == P_BOARD_SIZE ? "Board size editor" : p == P_LOGO_SIZE ? "Logo size editor" : TILE_NAMES[p];
            }
        }
        return "";
    }

    /** Pure: how many places a setting is in (each is in one: the editors' first rows are their cards). */
    static int places(int line) {
        int n = 0;
        for (int q : QUICK) if (q == line) n++;
        for (int p = 0; p < PAGES.length; p++) for (int i = p >= TILES ? 1 : 0; i < PAGES[p].length; i++) if (PAGES[p][i] == line) n++;
        return n;
    }

    /** Pure: the page a setting is found on first (HOME for a quick control). */
    static int pageOf(int at) {
        if (at >= TILE) return HOME;
        for (int q : QUICK) if (q == at) return HOME;
        for (int p = 0; p < PAGES.length; p++) for (int line : PAGES[p]) if (line == at) return p;
        return HOME;
    }

    /** Pure: whether `at` is on page (a tile or a quick control on the home page). */
    static boolean onPage(int page, int at) {
        if (page == HOME) return at >= TILE && at < TILE + TILES || pageOf(at) == HOME;
        if (page < 0 || page >= PAGES.length) return false;
        for (int line : PAGES[page]) if (line == at) return true;
        return false;
    }

    /** Pure: the home page's place of `at` (0 to 7 the quick controls, 8 to 15 the tiles), -1 for none. */
    static int homeIndex(int at) {
        if (at >= TILE && at < TILE + TILES) return QUICK.length + at - TILE;
        for (int i = 0; i < QUICK.length; i++) if (QUICK[i] == at) return i;
        return -1;
    }

    /** Pure: what is at a place on the home page. */
    static int homeAt(int index) {
        return index < QUICK.length ? QUICK[index] : TILE + index - QUICK.length;
    }

    /** Pure: whether a quick control is a choice (stepped while choosing; its size opens its editor). */
    static boolean stepsOnHome(int line) {
        return line == M_LOOK || line == M_SIZE || line == M_LOGO_LOOK || line == M_LOGO_SIZE;
    }

    /** Pure: whether OK on a quick control starts (or stops) choosing it with Left and Right. */
    static boolean choosesOnOk(int line) {
        return line == M_LOOK || line == M_LOGO_LOOK;
    }

    /**
     * Pure: whether Left and Right change the quick control the remote is on. Only while choosing (OK pressed on Board
     * style or Logo's look); otherwise the arrows always go to the card beside it, so the remote moves freely on the home
     * page.
     */
    static boolean sideSteps(int at, boolean choosing) {
        return choosing && choosesOnOk(at);
    }

    /** Pure: an arrow on the home page from `at`, stopping at the edges of the grid. */
    static int gridMove(int at, int code) {
        int i = Math.max(0, homeIndex(at)), n = QUICK.length + TILES, col = i % COLS;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: i = i - COLS >= 0 ? i - COLS : i; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: i = i + COLS < n ? i + COLS : i; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: i = col > 0 ? i - 1 : i; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: i = col < COLS - 1 && i + 1 < n ? i + 1 : i; break;
            default: break;
        }
        return homeAt(i);
    }

    /** Whether a line is in the menu as things stand: Remove logo cover only where this channel has one. */
    static boolean shown(MenuState m, int line) {
        return line != M_COVER_REMOVE || m.coverHere;
    }

    /** Pure: the row Up (-1) or Down (1) goes to on a page, past rows not shown, stopping at the ends. */
    static int rowMove(MenuState m, int page, int at, int step) {
        int[] rows = PAGES[page];
        int i = 0;
        for (int k = 0; k < rows.length; k++) if (rows[k] == at) i = k;
        for (int k = i + step; k >= 0 && k < rows.length; k += step) if (shown(m, rows[k])) return rows[k];
        return shown(m, rows[i]) ? rows[i] : firstRow(m, page);
    }

    /** Pure: a page's first row shown. */
    static int firstRow(MenuState m, int page) {
        for (int line : PAGES[page]) if (shown(m, line)) return line;
        return PAGES[page][0];
    }

    /** Pure: where Back from a page leaves the remote on the home page: its tile, or an editor's card. */
    static int backTo(int page) {
        if (page == P_BOARD_SIZE) return M_SIZE;
        if (page == P_LOGO_SIZE) return M_LOGO_SIZE;
        return TILE + page;
    }

    /** Whether a line sizes or places the scoreboard or the logo (the board or cover on the screen shows it live as it steps). */
    static boolean sizeLine(int line) {
        return line >= M_SIZE && line <= M_HAND;
    }

    /** Event's extra a line switches (LogoExtras), or null for a line that is none of them. */
    static String extraOf(int line) {
        switch (line) {
            case M_LOGO_NEXT: return com.gathin.broadcast.LogoExtras.NEXT;
            case M_LOGO_PRAYER: return com.gathin.broadcast.LogoExtras.PRAYER;
            case M_LOGO_CLOCK: return com.gathin.broadcast.LogoExtras.CLOCK;
            case M_LOGO_MARKS: return com.gathin.broadcast.LogoExtras.MARKS;
            default: return null;
        }
    }

    // ---- what each says --------------------------------------------------------------------------------------------------

    /** The family's logo cover (Homefield's badge over the channel's own logo, CoverHere): line it up, take it off. */
    static final String COVER_LINE_UP = "Line up logo cover  ·  OK: Homefield's badge over this channel's logo",
            COVER_LINE_UP_AGAIN = "Line up logo cover  ·  OK: line it up again over this channel's logo",
            COVER_REMOVE = "Remove logo cover  ·  OK: this channel's own logo again";

    /** Try scoreboards, the test screen (TryBoardsScreen). */
    static final String TRY_LINE = "Try scoreboards  ·  OK: every look, size and competition, kept only if you save";

    /** The match centre over the picture (MatchCentre): stats, line-ups, table, other scores, the timeline, in step. */
    static final String MATCH_LINE = "Match centre  ·  OK: stats, line-ups, table and timeline, in step with your picture";

    static final String HEAD = "Scoreboard and logo";

    /** Break intros' words (BreakIntros): what the switch does, what OK on Play intro now does, and with no videos. */
    static final String INTROS_WORDS = "The competition's title sequence as the channel goes to an ad break",
            INTRO_NOW_WORDS = "OK: the match's competition's intro, else the Premier League's",
            INTROS_NONE = BreakIntros.NO_VIDEOS;
    /** Look ahead for breaks' words: what it does, and with Break intros off. */
    static final String LOOK_AHEAD_WORDS = "Reads the picture a little before it shows, so an intro ends as the break starts",
            LOOK_AHEAD_OFF = "Only with Broadcast mode on";
    /** Broadcast mode's words on and off, and its finer switches' (BreakProgramme). */
    static final String BROADCAST_WORDS = "Fills a match's ad breaks: the intro, highlights, then the stats",
            BROADCAST_WORDS_OFF = "Off: the channel plays live as normal in its breaks",
            BROADCAST_OFF = LOOK_AHEAD_OFF,
            CLIPS_WORDS = "Official highlights in YouTube's own player, then the stats",
            STATS_WORDS = "The match's facts and figures, with quiet music if the TV has it",
            GFX_BEFORE_WORDS = "Formations, officials, the tunnel, milestones in reach",
            GFX_DURING_WORDS = "Penalties, milestones, Golden Boot, streaks, the table late on, injuries, shoot-outs",
            GFX_BREAK_WORDS = "The expected goals graph, where your pop-ups go";

    /** Pure: words with their first letter small, to follow a "·" in a flat line. */
    static String lower(String words) {
        return words.isEmpty() ? words : Character.toLowerCase(words.charAt(0)) + words.substring(1);
    }

    /** A row's kind: a switch (drawn as one), a choice (Left and Right), something OK does. */
    static final int SWITCH = 0, CHOICE = 1, ACTION = 2;

    /** Pure: the kind of a line. */
    static int kind(int line) {
        switch (line) {
            case M_BOARD: case M_LOGO: case M_LOGO_COMP: case M_LOGO_LIVE: case M_LOGO_NEXT: case M_LOGO_PRAYER: case M_LOGO_CLOCK:
            case M_LOGO_MARKS: case M_LINEUPS: case M_ASK: case M_ALERTS: case M_VAR: case M_SWISH: case M_FULLTIME: case M_STATS:
            case M_SPOT: case M_BANS: case M_AGG: case M_PREDICT: case M_REPLAY: case M_LIVE_TABLE: case M_FT_CARD: case M_TICKER:
            case M_UPNEXT: case M_COMING_UP: case M_COVER_MATCHES: case M_MATCH_CARD: case M_INTROS: case M_LOOK_AHEAD:
            case M_BROADCAST: case M_BREAK_CLIPS: case M_BREAK_STATS: case M_GFX_BEFORE: case M_GFX_DURING: case M_GFX_BREAK:
                return SWITCH;
            case M_MOVE: case M_MOVE_LOGO: case M_COVER_LINE_UP: case M_COVER_REMOVE: case M_NEW: case M_NOW: case M_TRY: case M_MATCH:
            case M_INTRO_NOW: case M_BOARD_NOW: case M_LOGO_NOW:
                return ACTION;
            default:
                return CHOICE;
        }
    }

    /** Pure: a switch's state. */
    static boolean switchOn(MenuState m, int line) {
        switch (line) {
            case M_BOARD: return m.boardShown;
            case M_LOGO: return m.logoOn;
            case M_LOGO_COMP: return m.logoComp;
            case M_LOGO_LIVE: return m.logoLive;
            case M_LOGO_NEXT: return m.next;
            case M_LOGO_PRAYER: return m.prayer;
            case M_LOGO_CLOCK: return m.clock;
            case M_LOGO_MARKS: return m.marks;
            case M_LINEUPS: return m.lineups;
            case M_ASK: return m.ask;
            case M_ALERTS: return m.alerts;
            case M_VAR: return m.var;
            case M_SWISH: return m.swish;
            case M_FULLTIME: return m.fullTime;
            case M_STATS: return m.stats;
            case M_SPOT: return m.spotlight;
            case M_BANS: return m.bans;
            case M_AGG: return m.aggregate;
            case M_PREDICT: return m.predict;
            case M_REPLAY: return m.replay;
            case M_LIVE_TABLE: return m.liveTable;
            case M_FT_CARD: return m.ftCard;
            case M_TICKER: return m.ticker;
            case M_UPNEXT: return m.upNext;
            case M_COMING_UP: return m.comingUp;
            case M_COVER_MATCHES: return m.coverMatches;
            case M_MATCH_CARD: return m.matchCard;
            case M_INTROS: return m.intros;
            case M_LOOK_AHEAD: return m.lookAhead;
            case M_BROADCAST: return m.broadcast;
            case M_BREAK_CLIPS: return m.breakClips;
            case M_BREAK_STATS: return m.breakStats;
            case M_GFX_BEFORE: return m.gfxBefore;
            case M_GFX_DURING: return m.gfxDuring;
            case M_GFX_BREAK: return m.gfxBreak;
            default: return false;
        }
    }

    /** Pure: a line's name, on its card or its row. */
    static String title(MenuState m, int line) {
        switch (line) {
            case M_SIZE: return "Board size";
            case M_HEIGHT: case M_LOGO_HEIGHT: return "Height";
            case M_WIDTH: case M_LOGO_WIDTH: return "Width";
            case M_MOVE: return "Move board";
            case M_LOGO_SIZE: return "Logo size";
            case M_MOVE_LOGO: return "Move the logo cover";
            case M_RESET_SIZE: return "Reset size";
            case M_HAND: return "Choose a game";
            case M_BOARD: return "Scoreboard";
            case M_LOGO: return "Logo cover";
            case M_COVER_LINE_UP: return m.coverHere ? "Line up logo cover again" : "Line up logo cover";
            case M_COVER_REMOVE: return "Remove logo cover";
            case M_LOGO_LOOK: return "Logo look";
            case M_LOGO_HERE: return "This channel's logo";
            case M_LOGO_STYLE: return "Whitebrook Road style";
            case M_LOGO_WHAT: return "On the logo";
            case M_LOGO_CHANNEL: return "Channel";
            case M_LOGO_TAG: return "Picture tag";
            case M_LOGO_GROUND: return "Background";
            case M_LOGO_COMP: return "Competition logo";
            case M_LOGO_LIVE: return "LIVE on the logo";
            case M_LOGO_NEXT: return "Up next on the logo";
            case M_LOGO_PRAYER: return "Prayer time on the logo";
            case M_LOGO_CLOCK: return "Clock and weather on the logo";
            case M_LOGO_MARKS: return "Picture and sound marks";
            case M_LOOK: return "Board style";
            case M_LINEUPS: return "Line-ups on screen";
            case M_PREKICK: return "Before kick-off";
            case M_REVEAL: return "Card reveal";
            case M_MINE: return "My scoreboards";
            case M_NEW: return "New scoreboard";
            case M_TIMING: return "Timing on this channel";
            case M_USUAL: return "A channel not lined up yet";
            case M_NOW: return "It's just happened";
            case M_ASK: return "Ask at each kick-off";
            case M_ALERTS: return "Alerts beside the board";
            case M_NOTIFY: return "Notifications";
            case M_NOTIFY_AT: return "Pop-up position";
            case M_NOTIFY_SIZE: return "Pop-up size";
            case M_VAR: return "VAR explained";
            case M_POPUPS: return "Kick-off and goal pop-ups";
            case M_GOAL: return "Goal animation";
            case M_SOUND: return "Goal sound";
            case M_SWISH: return "Swishes";
            case M_POP_SOUND: return "Pop-up sound";
            case M_FULLTIME: return "Full-time table and stats";
            case M_STATS: return "Stats beside the scoreboard";
            case M_STAT_PICK: return "Stats to show";
            case M_SPOT: return "Player spotlight";
            case M_BANS: return "Cards and bans";
            case M_AGG: return "Aggregate bar";
            case M_RESET: return "Back to the standard places";
            case M_TRY: return "Try scoreboards";
            case M_MATCH: return "Match centre";
            case M_PREDICT: return "Family predictions";
            case M_REPLAY: return "Goal replay card";
            case M_LIVE_TABLE: return "Live table";
            case M_FT_CARD: return "Full-time summary";
            case M_TICKER: return "Score ticker";
            case M_UPNEXT: return "Up next";
            case M_MYTEAM: return "My team";
            case M_COMING_UP: return "Coming up pop-ups";
            case M_COMING_UP_LOOK: return "Coming up look";
            case M_POSTER_ART: return "Poster artwork";
            case M_CARD_NOW: return "Preview card";
            case M_BOARD_NOW: return "Preview scoreboard";
            case M_LOGO_NOW: return "Preview logo cover";
            case M_COVER_MATCHES: return "Only in matches";
            case M_NOTIFY_LOOK: return "Pop-up look";
            case M_MATCH_CARD: return "Match card";
            case M_INTROS: return "Break intros";
            case M_INTRO_NOW: return "Play intro now";
            case M_LOOK_AHEAD: return "Look ahead for breaks";
            case M_BROADCAST: return "Broadcast mode";
            case M_BREAK_CLIPS: return "Highlights in breaks";
            case M_BREAK_STATS: return "Stats in breaks";
            case M_GFX_BEFORE: return "Graphics before kick-off";
            case M_GFX_DURING: return "Graphics in the match";
            case M_GFX_BREAK: return "xG at half and full time";
            default: return "";
        }
    }

    /** Pure: a choice's value as it stands ("" for a switch or an action). */
    static String value(MenuState m, int line) {
        switch (line) {
            case M_SIZE: return m.boardSize + "%";
            case M_HEIGHT: return m.boardHeight + "%";
            case M_WIDTH: return m.boardWidth + "%";
            case M_LOGO_SIZE: return m.logoSize + "%";
            case M_LOGO_HEIGHT: return m.logoHeight + "%";
            case M_LOGO_WIDTH: return m.logoWidth + "%";
            case M_RESET_SIZE: case M_RESET: return m.every ? "Every channel" : "This channel";
            case M_HAND: return m.hand;
            case M_LOGO_LOOK: return m.logoLook;
            case M_LOGO_HERE: return m.logoHere;
            case M_LOGO_STYLE: return m.logoStyle;
            case M_LOGO_WHAT: return m.logoWhat;
            case M_LOGO_CHANNEL: return m.logoNameOnly ? "General" : "Sports";
            case M_LOGO_TAG: return m.logoTag;
            case M_LOGO_GROUND: return m.logoGround;
            case M_LOOK: return m.look;
            case M_PREKICK: return com.gathin.broadcast.PreKick.words(m.preKick);
            case M_REVEAL: return com.gathin.broadcast.FixturePosters.words(m.reveal);
            case M_COMING_UP_LOOK: return com.gathin.broadcast.ComingUp.lookWords(m.comingUpLook);
            case M_POSTER_ART: return m.posterArt.isEmpty() ? "None" : "Set";
            case M_CARD_NOW: return com.gathin.broadcast.FixturePosters.momentWords(m.cardMoment);
            case M_MINE: return m.mine.isEmpty() ? "None" : m.mine;
            case M_TIMING: return m.timing;
            case M_USUAL: return m.usual;
            case M_NOTIFY: return m.notify;
            case M_NOTIFY_AT: return m.notifyAt;
            case M_NOTIFY_SIZE: return m.notifySize;
            case M_NOTIFY_LOOK: return m.notifyLook;
            case M_POPUPS: return m.popups;
            case M_GOAL: return m.goalLook;
            case M_SOUND: return m.sound;
            case M_POP_SOUND: return m.popSound;
            case M_STAT_PICK: return m.statName + ": " + onOff(m.statOn);
            case M_MYTEAM: return m.myTeam;
            default: return kind(line) == SWITCH ? onOff(switchOn(m, line)) : "";
        }
    }

    /** Pure: a quick control's value on its card (Board size with its width beside it, Move board with OK's key). */
    static String cardValue(MenuState m, int line) {
        if (line == M_SIZE) return m.boardSize + "%  ·  W " + m.boardWidth + "%";
        if (line == M_MOVE) return "OK  Arrows";
        return value(m, line);
    }

    /** Pure: the grey line under a row's name ("" for none). */
    static String desc(MenuState m, int line) {
        // what the last try on this line could not show, or showed instead, said in its place until the next
        if (m.tryNoteLine == line && !m.tryNote.isEmpty()) return m.tryNote;
        switch (line) {
            case M_SIZE: return "The whole board, as you step it";
            case M_HEIGHT: case M_WIDTH: return "The scoreboard's own";
            case M_LOGO_SIZE: return "The whole cover, as you step it";
            case M_LOGO_HEIGHT: case M_LOGO_WIDTH: return "The logo cover's own";
            case M_MOVE: case M_MOVE_LOGO: return "OK: move it with the arrows";
            case M_RESET_SIZE: return "OK: the sizes back, the places kept";
            case M_HAND: return "OK: every game today, on any channel";
            case M_BOARD: return "The board over the match";
            case M_LOGO: return "Homefield's badge over the channel's logo";
            case M_COVER_LINE_UP: return m.coverHere ? "OK: line it up again over this channel's logo" : "OK: Homefield's badge over this channel's logo";
            case M_COVER_REMOVE: return "OK: this channel's own logo again";
            case M_LOGO_LOOK: return "The channel's own logo, or one of the looks";
            case M_LOGO_HERE: return tried("Just on this channel");
            case M_LOGO_STYLE: return tried("Whitebrook Road's styles");
            case M_LOGO_WHAT: return tried("Whitebrook Road Sports' words");
            case M_LOGO_CHANNEL: return tried(m.logoNameOnly ? "Whitebrook Road, the name alone" : "Whitebrook Road Sports");
            case M_LOGO_TAG: return tried("HD, UHD or 4K on the logo");
            case M_LOGO_GROUND: return tried("Behind the looks drawn whole");
            case M_LOGO_COMP: return "Beside the logo";
            case M_LOGO_LIVE: return "Along its foot";
            case M_LOGO_NEXT: case M_LOGO_PRAYER: case M_LOGO_CLOCK: case M_LOGO_MARKS: return "On Event's logo";
            case M_LOOK: return "Left and Right, the board changes as you go";
            case M_LINEUPS: return "OK: show them now";
            case M_PREKICK: return "The countdown, and facts under the board";
            case M_REVEAL: return revealWords(m.reveal);
            case M_MINE: return "OK: the editor, Generate, Ask AI";
            case M_NEW: return "OK: a new one in the editor";
            case M_TIMING: return "Left sooner, Right later";
            case M_USUAL: return "How far behind live it is taken to be";
            case M_NOW: return "OK: as a goal, a card or the kick-off shows";
            case M_ASK: return "Line the timing up as each match kicks off";
            case M_ALERTS: return "Goals and cards slide out beside it";
            case M_NOTIFY: return tried("Every kind, in the board's look");
            case M_NOTIFY_AT: return tried((m.notifyTop ? "Board at the top" : "Board at the bottom")
                    + (m.notifyScreen ? "" : "  ·  only with Pop up on screen: choosing one turns it on"));
            case M_NOTIFY_SIZE: return tried(m.notifyScreen ? "Against the board's own" : "Only with Pop up on screen");
            case M_VAR: return "A check, then its decision";
            case M_POPUPS: return tried("At each kick-off and after goals");
            case M_GOAL: return tried("On the board, for the goals to come");
            case M_SOUND: return "It plays as it is chosen";
            case M_SWISH: return "As things slide out, and on a new score";
            case M_POP_SOUND: return m.swish ? "As a pop-up comes in and goes out" : "Only with Swishes on";
            case M_FULLTIME: return "When the game ends";
            case M_STATS: return "A few times a game, in step with your picture";
            case M_STAT_PICK: return "Left and Right choose, OK turns it on or off";
            case M_SPOT: return "A player in focus, about every 20 minutes";
            case M_BANS: return "One yellow from a ban, a side's yellows";
            case M_AGG: return "A two-legged tie's score";
            case M_RESET: return "OK: put them back";
            case M_TRY: return "OK: every look, size and competition, kept only if you save";
            case M_MATCH: return "OK: stats, line-ups, table and timeline, in step";
            case M_PREDICT: return "OK: predict the score before kick-off";
            case M_REPLAY: return "How a goal happened, half a minute after it";
            case M_LIVE_TABLE: return "Once a game, late on or after a big goal";
            case M_FT_CARD: return "The score, scorers, man of the match, the table";
            case M_TICKER: return "Other games today along the bottom";
            case M_UPNEXT: return "The next game, near the end";
            case M_MYTEAM: return "The board in its colours when it plays";
            case M_COMING_UP: return "Games on your channels, before and after a match";
            case M_COMING_UP_LOOK: return tried(comingUpWords(m.comingUpLook));
            case M_POSTER_ART: return POSTER_ART_WORDS;
            case M_CARD_NOW: return m.cardNote.isEmpty() ? CARD_NOW_WORDS : m.cardNote;
            case M_BOARD_NOW: return BOARD_NOW_WORDS;
            case M_LOGO_NOW: return LOGO_NOW_WORDS;
            case M_COVER_MATCHES: return "The logo cover only while a match is on";
            case M_NOTIFY_LOOK: return tried(m.notifyScreen ? "Broadcast, or in the board's own look" : "Only with Pop up on screen");
            case M_MATCH_CARD: return "Before kick-off, half time and full time, then the stats";
            case M_INTROS: return !m.broadcast ? BROADCAST_OFF : m.introVideos ? INTROS_WORDS : INTROS_NONE;
            case M_INTRO_NOW: return m.introVideos ? INTRO_NOW_WORDS : INTROS_NONE;
            case M_LOOK_AHEAD: return m.broadcast ? LOOK_AHEAD_WORDS : BROADCAST_OFF;
            case M_BROADCAST: return m.broadcast ? BROADCAST_WORDS : BROADCAST_WORDS_OFF;
            case M_BREAK_CLIPS: return m.broadcast ? CLIPS_WORDS : BROADCAST_OFF;
            case M_BREAK_STATS: return m.broadcast ? STATS_WORDS : BROADCAST_OFF;
            case M_GFX_BEFORE: return GFX_BEFORE_WORDS;
            case M_GFX_DURING: return GFX_DURING_WORDS;
            case M_GFX_BREAK: return GFX_BREAK_WORDS;
            default: return "";
        }
    }

    /** Pure: the menu's lines in words, one per setting, as the switches stand (what each says, all in one line). */
    static String[] menuLines(MenuState m) {
        return new String[]{
                "Scoreboard size:  ‹  " + m.boardSize + "%  ›  ·  the whole board, as you step it",
                "Scoreboard height:  ‹  " + m.boardHeight + "%  ›",
                "Scoreboard width:  ‹  " + m.boardWidth + "%  ›",
                "Scoreboard position  ·  OK: move it with the arrows",
                "Logo's size:  ‹  " + m.logoSize + "%  ›  ·  the whole cover, as you step it",
                "Logo's height:  ‹  " + m.logoHeight + "%  ›",
                "Logo's width:  ‹  " + m.logoWidth + "%  ›",
                "Logo's position  ·  OK: move it with the arrows",
                "Reset size:  ‹  " + (m.every ? "Every channel" : "This channel") + "  ›  ·  OK: the sizes back, the places kept",
                "Choose a game:  ‹  " + m.hand + "  ›  ·  OK: every game today, on any channel",
                "Scoreboard:  ‹  " + onOff(m.boardShown) + "  ›",
                "Logo's cover:  ‹  " + onOff(m.logoOn) + "  ›",
                m.coverHere ? COVER_LINE_UP_AGAIN : COVER_LINE_UP,
                COVER_REMOVE,
                "Logo's look:  ‹  " + m.logoLook + "  ›",
                "This channel's logo:  ‹  " + m.logoHere + "  ›",
                "Style (Whitebrook Road styles):  ‹  " + m.logoStyle + "  ›",
                "On the logo (Whitebrook Road Sports):  ‹  " + m.logoWhat + "  ›",
                "Channel:  ‹  " + (m.logoNameOnly ? "General · Whitebrook Road" : "Sports · Whitebrook Road Sports") + "  ›",
                "Picture tag on the logo:  ‹  " + m.logoTag + "  ›",
                "Logo's background:  ‹  " + m.logoGround + "  ›",
                "Competition logo on the logo:  ‹  " + onOff(m.logoComp) + "  ›",
                "LIVE on the logo:  ‹  " + onOff(m.logoLive) + "  ›",
                "Up next on the logo (Event):  ‹  " + onOff(m.next) + "  ›",
                "Prayer time on the logo (Event):  ‹  " + onOff(m.prayer) + "  ›",
                "Clock and weather on the logo (Event):  ‹  " + onOff(m.clock) + "  ›",
                "Picture and sound marks on the logo (Event):  ‹  " + onOff(m.marks) + "  ›",
                "Scoreboard look:  ‹  " + m.look + "  ›",
                "Line-ups on screen:  ‹  " + onOff(m.lineups) + "  ›  ·  OK: show them now",
                "Before kick-off:  ‹  " + com.gathin.broadcast.PreKick.words(m.preKick) + "  ›  ·  the countdown, and facts under the board",
                "My scoreboards:  ‹  " + (m.mine.isEmpty() ? "None (the look above)" : m.mine) + "  ›  ·  OK: the editor, Generate, Ask AI",
                "New scoreboard  ·  OK: a new one in the editor",
                "Timing on this channel:  ‹  " + m.timing + "  ›  ·  Left sooner, Right later",
                "A channel not lined up yet:  ‹  " + m.usual + "  ›",
                "It's just happened  ·  OK: as a goal, a card or the kick-off shows",
                "Ask at each kick-off:  ‹  " + onOff(m.ask) + "  ›",
                "Alerts beside the board:  ‹  " + onOff(m.alerts) + "  ›",
                "Notifications:  ‹  " + m.notify + "  ›" + "  ·  every kind, in the board's look",
                (m.notifyTop ? "Pop-ups, board at the top:  ‹  " : "Pop-ups, board at the bottom:  ‹  ") + m.notifyAt + "  ›"
                        + (m.notifyScreen ? "" : "  ·  only with Pop up on screen: choosing one turns it on"),
                "Pop-up size:  ‹  " + m.notifySize + "  ›" + (m.notifyScreen ? "  ·  against the board's own" : "  ·  only with Pop up on screen"),
                "VAR explained:  ‹  " + onOff(m.var) + "  ›",
                "Kick-off and goal pop-ups:  ‹  " + m.popups + "  ›",
                "Goal animation:  ‹  " + m.goalLook + "  ›",
                "Goal sound:  ‹  " + m.sound + "  ›  ·  it plays as it is chosen",
                "Swishes:  ‹  " + onOff(m.swish) + "  ›",
                "Full-time table and stats:  ‹  " + onOff(m.fullTime) + "  ›",
                "Stats beside the scoreboard:  ‹  " + onOff(m.stats) + "  ›  ·  a few times a game, in step with your picture",
                "Stats to show:  ‹  " + m.statName + ": " + onOff(m.statOn) + "  ›  ·  Left and Right choose, OK turns it on or off",
                "Player spotlight:  ‹  " + onOff(m.spotlight) + "  ›  ·  a player in focus, about every 20 minutes",
                "Cards and bans:  ‹  " + onOff(m.bans) + "  ›  ·  one yellow from a ban, a side's yellows",
                "Aggregate bar:  ‹  " + onOff(m.aggregate) + "  ›  ·  a two-legged tie's score",
                "Back to the standard places:  ‹  " + (m.every ? "Every channel" : "This channel") + "  ›  ·  OK: put them back",
                TRY_LINE,
                MATCH_LINE,
                "Family predictions:  ‹  " + onOff(m.predict) + "  ›  ·  OK: predict the score before kick-off",
                "Goal replay card:  ‹  " + onOff(m.replay) + "  ›  ·  how a goal happened, half a minute after it",
                "Live table:  ‹  " + onOff(m.liveTable) + "  ›  ·  as it stands, once a game, late on or after a big goal",
                "Full-time summary:  ‹  " + onOff(m.ftCard) + "  ›  ·  the score, scorers, man of the match and the table",
                "Score ticker:  ‹  " + onOff(m.ticker) + "  ›  ·  other games today along the bottom",
                "Up next:  ‹  " + onOff(m.upNext) + "  ›  ·  the next game, near the end",
                "My team:  ‹  " + m.myTeam + "  ›  ·  the board in its colours when it plays",
                "Coming up pop-ups:  ‹  " + onOff(m.comingUp) + "  ›  ·  games on your channels, before and after a match",
                "Logo cover only in matches:  ‹  " + onOff(m.coverMatches) + "  ›",
                "Pop-up look:  ‹  " + m.notifyLook + "  ›" + (m.notifyScreen ? "" : "  ·  only with Pop up on screen"),
                "Match card:  ‹  " + onOff(m.matchCard) + "  ›  ·  before kick-off, half time and full time, then the stats",
                "Card reveal:  ‹  " + com.gathin.broadcast.FixturePosters.words(m.reveal) + "  ›  ·  " + lower(revealWords(m.reveal)),
                "Pop-up sound:  ‹  " + m.popSound + "  ›" + (m.swish ? "  ·  as a pop-up comes in and goes out" : "  ·  only with Swishes on"),
                "Break intros:  ‹  " + onOff(m.intros) + "  ›  ·  " + lower(!m.broadcast ? BROADCAST_OFF : m.introVideos ? INTROS_WORDS : INTROS_NONE),
                "Play intro now  ·  " + (m.introVideos ? INTRO_NOW_WORDS : lower(INTROS_NONE)),
                "Look ahead for breaks:  ‹  " + onOff(m.lookAhead) + "  ›  ·  " + lower(m.broadcast ? LOOK_AHEAD_WORDS : LOOK_AHEAD_OFF),
                "Coming up look:  ‹  " + com.gathin.broadcast.ComingUp.lookWords(m.comingUpLook)
                        + "  ›  ·  " + lower(comingUpWords(m.comingUpLook)),
                "Broadcast mode:  ‹  " + onOff(m.broadcast) + "  ›  ·  " + lower(desc(m, M_BROADCAST)),
                "Highlights in breaks:  ‹  " + onOff(m.breakClips) + "  ›  ·  " + lower(m.broadcast ? CLIPS_WORDS : BROADCAST_OFF),
                "Stats in breaks:  ‹  " + onOff(m.breakStats) + "  ›  ·  " + lower(m.broadcast ? STATS_WORDS : BROADCAST_OFF),
                "Graphics before kick-off:  ‹  " + onOff(m.gfxBefore) + "  ›  ·  " + lower(GFX_BEFORE_WORDS),
                "Graphics in the match:  ‹  " + onOff(m.gfxDuring) + "  ›  ·  " + lower(GFX_DURING_WORDS),
                "xG at half and full time:  ‹  " + onOff(m.gfxBreak) + "  ›  ·  " + lower(GFX_BREAK_WORDS),
                "Poster artwork:  ‹  " + (m.posterArt.isEmpty() ? "None" : "Set") + "  ›  ·  " + lower(POSTER_ART_WORDS),
                "Preview card:  ‹  " + com.gathin.broadcast.FixturePosters.momentWords(m.cardMoment) + "  ›  ·  " + CARD_NOW_WORDS,
                "Preview scoreboard  ·  " + BOARD_NOW_WORDS,
                "Preview logo cover  ·  " + LOGO_NOW_WORDS};
    }

    // ---- OK tries it over the picture ------------------------------------------------------------------------------------

    /**
     * What OK tries over the picture on a line (the menu closes, it plays as it really would, the menu comes back on
     * the line): nothing; the board in the style and size chosen; a sample pop-up (a goal, a card, a substitution in
     * turn) in the kind, place, size and look chosen; a kick-off and goal pop-up; the goal's animation on the board; the
     * logo cover; a Coming up panel.
     */
    static final int T_NONE = 0, T_BOARD = 1, T_ALERT = 2, T_POPUP = 3, T_GOAL = 4, T_LOGO = 5, T_COMING = 6;

    /**
     * Pure: what OK tries on a line. The settings Left and Right choose take it on themselves (OK no longer steps them
     * on: Right does); where OK already does something (a switch, a card of the home page that opens its choice) the
     * try is a line of its own (Preview scoreboard, Preview logo cover, as Preview card is the card's).
     */
    static int tryOf(int line) {
        switch (line) {
            case M_BOARD_NOW: return T_BOARD;
            case M_NOTIFY: case M_NOTIFY_AT: case M_NOTIFY_SIZE: case M_NOTIFY_LOOK: return T_ALERT;
            case M_POPUPS: return T_POPUP;
            case M_GOAL: return T_GOAL;
            case M_LOGO_NOW: case M_LOGO_HERE: case M_LOGO_STYLE: case M_LOGO_WHAT: case M_LOGO_CHANNEL: case M_LOGO_TAG:
            case M_LOGO_GROUND:
                return T_LOGO;
            case M_COMING_UP_LOOK: return T_COMING;
            default: return T_NONE;
        }
    }

    /**
     * A line OK tries says so first under its name (the end of a long line may be cut); OK is drawn as the remote's key.
     * (menuLines, the menu as flat text, keeps each setting's line as it was.)
     */
    static final String TRY_HINT = "OK tries it";

    /** Pure: a tried line's words under its name: the hint, then what it said before. */
    static String tried(String words) {
        if (words == null || words.isEmpty()) return TRY_HINT;
        // (a name or letters at its start keep their capital: Whitebrook Road, HD)
        boolean name = words.startsWith("Whitebrook") || words.length() > 1 && Character.isUpperCase(words.charAt(1));
        return TRY_HINT + "  ·  " + (name ? words : lower(words));
    }

    /** The tries of their own: what OK shows. */
    static final String BOARD_NOW_WORDS = "OK shows it over the picture now, in the style and size chosen",
            LOGO_NOW_WORDS = "OK shows it over the channel's logo now";

    /**
     * The card's preview: OK plays the card over the picture now, in the look Card reveal has, at the moment Left and
     * Right choose (OK on Card reveal plays it too), for the match on the channel, else one of today's.
     */
    static final String CARD_NOW_WORDS = "OK plays it over the picture now, in the look above";

    /** The poster artwork's line: its address is typed on the phone (the TV has no keyboard to speak of), synced here. */
    static final String POSTER_ART_WORDS = "Set on the phone";

    /** Pure: the card reveal's line for a choice: what the chosen look shows (a matchday look's own words), else the choices. */
    static String revealWords(String reveal) {
        String v = com.gathin.broadcast.FixturePosters.of(reveal);
        if (com.gathin.broadcast.PosterLooks.known(v)) {
            return com.gathin.broadcast.PosterLooks.about(v) + "; the next look, then the fixture poster, when it can't be made";
        }
        return "At the match card's moments: the fixture poster, a poster look, or the classic card";
    }

    /** Pure: Coming up's line for a look: what the chosen look shows (a matchday look's own words), else the choices. */
    static String comingUpWords(String look) {
        String v = com.gathin.broadcast.ComingUp.look(look);
        if (com.gathin.broadcast.PosterLooks.known(v)) {
            return com.gathin.broadcast.PosterLooks.about(v) + "; the next look, then the collage, when it can't be made";
        }
        return "Poster looks with the players, the collage, or compact panels with the crests";
    }

    private static String onOff(boolean on) {
        return on ? "On" : "Off";
    }

    /** What is kept for the channel on ("" with none). */
    static String keptFor(String channel) {
        return channel == null || channel.isEmpty() ? "" : "The places, sizes and timing are kept for " + channel;
    }

    /** Pure: the line under the title: the match (or that there is none) and the channel. */
    static String subtitle(MenuState m) {
        if (m.channel.isEmpty()) return m.note;
        return m.note.isEmpty() ? m.channel : m.note + "  ·  " + m.channel;
    }

    /** "A channel not lined up yet": how far behind it is taken to be, the choices Left and Right step through. */
    static final int[] USUAL = {0, 15, 30, 45, 60, 90, 120};

    /** Pure: a delay in words: "Live, no delay", "60 s behind live". */
    static String usualWords(int s) {
        return s <= 0 ? "Live, no delay" : String.format(Locale.UK, "%d s behind live", s);
    }

    /** Pure: the choice step away from the one nearest seconds (1 the next, -1 the one before), stopping at the ends. */
    static int nextUsual(int seconds, int step) {
        int at = 0;
        for (int i = 0; i < USUAL.length; i++) if (Math.abs(USUAL[i] - seconds) < Math.abs(USUAL[at] - seconds)) at = i;
        return USUAL[Math.max(0, Math.min(USUAL.length - 1, at + step))];
    }

    /** Pure: the first of count rows in sight with the remote on row at, shown of them at once. */
    static int menuFirst(int at, int count, int shown) {
        return Math.max(0, Math.min(at - shown / 2, count - shown));
    }

    // ---- the menu ----------------------------------------------------------------------------------------------------------

    private final Host host;
    /** The previews of what Left and Right choose (null: none, in tests that make the menu alone). */
    final MenuPreviews previews;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable away = this::close;
    boolean open;
    /** What the remote is on: a setting's line (M_*), or a tile on the home page (TILE + its page). */
    int at = M_BOARD;
    /** The page open (HOME for none). */
    int page = HOME;
    /** The last step Left or Right made (the previews slide that way). */
    private int lastDir;
    /** Choosing a style or look: OK on Board style or Logo's look, Left and Right step it, OK or Back stops. */
    boolean choosing;
    private MenuState state = new MenuState();

    BoardMenu(Context c, Host host, MenuPreviews.Painter painter) {
        super(c);
        this.host = host;
        previews = painter == null ? null : new MenuPreviews(this, painter);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(YELLOW);
        knob.setColor(0xFFFFFFFF);
        setVisibility(GONE);
    }

    /** Up, the remote on its first quick control; the wait to close starts. */
    void show() {
        open = true;
        page = HOME;
        at = QUICK[0];
        lastDir = 0;
        choosing = false;
        snap = true;
        setVisibility(VISIBLE);
        refresh();
        poke();
    }

    void close() {
        h.removeCallbacks(away);
        if (!open) return;
        open = false;
        page = HOME;
        if (previews != null) previews.drop();
        setVisibility(GONE);
    }

    /** The page as `at` says (a test, or the host, may set `at` to any setting: its page opens). */
    private void sync() {
        if (!onPage(page, at)) {
            page = pageOf(at);
            snap = true;
        }
        if (page != HOME && !shown(state, at)) at = rowMove(state, page, at, -1);
    }

    /** The values worked out again (a switch changed, or the match found), and what is drawn with them. */
    void refresh() {
        if (!open) return;
        state = host.state();
        sync();
        prepare();
        if (previews != null) previews.want(page == HOME || page < TILES ? MenuPreviews.kindOf(at) : MenuPreviews.NONE, lastDir);
        invalidate();
    }

    /** A key: the wait to close starts again. */
    private void poke() {
        h.removeCallbacks(away);
        h.postDelayed(away, MENU_MS);
    }

    /** The arrows; false for the rest (the live screen's own). */
    boolean key(int code) {
        boolean arrow = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        // Channel up and down, the numbers, the volume: the live screen's own.
        if (!arrow) return false;
        poke();
        sync();
        boolean side = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
        if (page == HOME) {
            if (side && sideSteps(at, choosing)) {
                lastDir = dir;
                host.step(at, dir);
            } else {
                at = gridMove(at, code);
                choosing = false;
                lastDir = 0;
            }
        } else if (side) {
            lastDir = dir;
            host.step(at, dir);
        } else {
            at = rowMove(state, page, at, dir);
            lastDir = 0;
        }
        refresh();
        return true;
    }

    /** OK: a tile's page or a size's editor opened, else what the line does (a switch turned over, a choice stepped on). */
    void ok() {
        poke();
        sync();
        lastDir = 0;
        if (page == HOME && at >= TILE) {
            page = at - TILE;
            at = firstRow(state, page);
            snap = true;
        } else if (page == HOME && choosesOnOk(at)) {
            choosing = !choosing;
        } else if (page == HOME && (at == M_SIZE || at == M_LOGO_SIZE)) {
            page = at == M_SIZE ? P_BOARD_SIZE : P_LOGO_SIZE;
            snap = true;
        } else if (page == P_BOARD_SIZE || page == P_LOGO_SIZE) {
            at = backTo(page);
            page = HOME;
            snap = true;
        } else {
            int line = at;
            if (!host.ok(line)) {
                lastDir = 1;
                host.step(line, 1);
            }
        }
        refresh();
    }

    /** Back: from a page to the home page (its tile on), from the home page closed. */
    boolean back() {
        if (!open) return false;
        sync();
        if (page == HOME && choosing) {
            poke();
            choosing = false;
            lastDir = 0;
            refresh();
            return true;
        }
        if (page == HOME) {
            close();
            return true;
        }
        poke();
        at = backTo(page);
        page = HOME;
        snap = true;
        lastDir = 0;
        refresh();
        return true;
    }

    // ---- drawn (design pixels, Ui.f) ---------------------------------------------------------------------------------------

    private static final int YELLOW = 0xFFF5C518, FOCUS = 0xFFF3F4F6, CARD = 0xF0222730, INK = 0xFFFFFFFF, INK_DARK = 0xFF11131A,
            GREY = 0xFFAEB4BE, GREY_DARK = 0xFF50555E, SWITCH_ON = 0xFF34C759, SWITCH_OFF = 0xFF5A606B;

    private final TextPaint titleP = Dark.text(38, Type.SEMIBOLD, INK), subP = Dark.text(21, Type.REGULAR, 0xCCFFFFFF),
            labelP = Dark.text(19, Type.REGULAR, GREY), valueP = Dark.text(25, Type.SEMIBOLD, INK),
            tileP = Dark.text(26, Type.SEMIBOLD, INK), tileWordsP = Dark.text(18, Type.REGULAR, GREY),
            headP = Dark.text(32, Type.SEMIBOLD, INK), rowP = Dark.text(25, Type.MEDIUM, INK), descP = Dark.text(17, Type.REGULAR, GREY),
            choiceP = Dark.text(23, Type.MEDIUM, INK);
    private final Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG), edge = Dark.line(0x8CFFFFFF, 1.5f), card = Dark.fill(CARD),
            focus = Dark.fill(FOCUS), ring = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG),
            knob = new Paint(Paint.ANTI_ALIAS_FLAG), shade = Dark.fill(0x73000000), chev = Dark.line(GREY, 3f),
            chevDark = Dark.line(GREY_DARK, 3f), hint = Dark.line(0x80FFFFFF, 2f), solid = Dark.fill(0xFF131A18);
    /** The panel's gradient (made again only when the panel moves). */
    LinearGradient panelShade;
    private final RectF panelFor = new RectF(), box = new RectF(), sub = new RectF(), pop = new RectF(), r = new RectF(),
            strip = new RectF();
    /** The home page's cards and tiles (16), and the page's rows in sight, where they are and what they say, cut to fit. */
    private static final int MAX_ROWS = 16;
    private final RectF[] cells = rects(QUICK.length + TILES), rows = rects(MAX_ROWS), editRows = rects(3);
    private final String[] cellTitle = new String[QUICK.length + TILES], cellValue = new String[QUICK.length + TILES],
            rowTitle = new String[MAX_ROWS], rowDesc = new String[MAX_ROWS], rowValue = new String[MAX_ROWS],
            editTitle = new String[3], editValue = new String[3];
    private final int[] rowLine = new int[MAX_ROWS];
    private int rowCount, rowFirst, rowTotal;
    private String head = "", subLine = "", pageHead = "";
    /** The focus: where it glides from and to, and where it is now; jumped to at once on a new page. */
    private final RectF from = new RectF(), to = new RectF(), now = new RectF();
    private long glideAt;
    private boolean snap = true;
    private float lastW = -1, lastH = -1;

    private static RectF[] rects(int n) {
        RectF[] out = new RectF[n];
        for (int i = 0; i < n; i++) out[i] = new RectF();
        return out;
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        if (open) {
            snap = true;
            prepare();
        }
    }

    /** Where everything goes and its words, cut to fit (on each change, never while drawing). */
    private void prepare() {
        float w = getWidth(), hh = getHeight();
        if (w <= 0 || hh <= 0) {
            w = 1920f * Ui.f(1);
            hh = 1080f * Ui.f(1);
        }
        lastW = w;
        lastH = hh;
        MenuState m = state;
        boolean home = page == HOME || page >= TILES;
        // The home page: in the middle, below the board's standard place.
        float pw = Math.min(w - Ui.f(32), Ui.f(1296)), pad = Ui.f(40), gap = Ui.f(18);
        float top = Math.max(Ui.f(12), hh * 0.105f);
        float cardH = Ui.f(112), tileH = Ui.f(150), titleH = Ui.f(112);
        float ph = pad + titleH + 2 * cardH + gap + Ui.f(34) + 2 * tileH + gap + pad;
        ph = Math.min(ph, hh - top - Ui.f(12));
        box.set((w - pw) / 2f, top, (w + pw) / 2f, top + ph);
        float cw = (pw - 2 * pad - (COLS - 1) * gap) / COLS;
        head = HEAD;
        subLine = Ui.fit(subtitle(m), subP, pw - 2 * pad);
        for (int i = 0; i < QUICK.length + TILES; i++) {
            int row = i / COLS, col = i % COLS;
            float x = box.left + pad + col * (cw + gap);
            float y = row < 2 ? box.top + pad + titleH + row * (cardH + gap)
                    : box.top + pad + titleH + 2 * cardH + gap + Ui.f(34) + (row - 2) * (tileH + gap);
            cells[i].set(x, y, x + cw, y + (row < 2 ? cardH : tileH));
            if (i < QUICK.length) {
                int line = QUICK[i];
                cellTitle[i] = Ui.fit(title(m, line), labelP, cw - Ui.f(40));
                float room = cw - Ui.f(40) - (kind(line) == SWITCH ? Ui.f(76) : 0f) - (line == at && sideSteps(line, choosing) ? Ui.f(44) : 0f);
                cellValue[i] = Ui.fit(cardValue(m, line), valueP, room);
            } else {
                int t = i - QUICK.length;
                cellTitle[i] = Ui.fit(TILE_NAMES[t], tileP, cw - Ui.f(64));
                cellValue[i] = Ui.fit(TILE_WORDS[t], tileWordsP, cw - Ui.f(36));
            }
        }
        // The previews on the home page: over the tiles.
        strip.set(cells[QUICK.length].left, cells[QUICK.length].top, cells[QUICK.length + COLS - 1].right,
                cells[QUICK.length + TILES - 1].bottom);
        if (page >= TILES) {
            // A size's editor: under its card, inside the panel.
            RectF c = cells[homeIndex(backTo(page))];
            float ew = Math.max(c.width() * 1.35f, Ui.f(400)), rh = Ui.f(70), eh = Ui.f(24) + 3 * rh;
            float ex = Math.min(c.left, box.right - pad - ew);
            pop.set(ex, c.bottom + Ui.f(10), ex + ew, c.bottom + Ui.f(10) + eh);
            for (int i = 0; i < 3; i++) {
                int line = PAGES[page][i];
                editRows[i].set(pop.left + Ui.f(12), pop.top + Ui.f(12) + i * rh, pop.right - Ui.f(12), pop.top + Ui.f(12) + (i + 1) * rh);
                editTitle[i] = Ui.fit(i == 0 ? "Size" : title(m, line), rowP, ew * 0.45f);
                editValue[i] = value(m, line);
            }
        }
        if (!home) {
            // A tile's page: at the right of the screen, as tall as it, the picture left in sight.
            float sw = Math.min(Ui.f(720), w * 0.4f), sp = Ui.f(24);
            sub.set(w - sw - Ui.f(24), Ui.f(24), w - Ui.f(24), hh - Ui.f(24));
            pageHead = Ui.fit("‹  " + TILE_NAMES[page], headP, sw - 2 * sp);
            int[] all = PAGES[page];
            int total = 0, pos = 0;
            for (int line : all) {
                if (!shown(m, line)) continue;
                if (line == at) pos = total;
                total++;
            }
            float rh = Ui.f(84), rowsTop = sub.top + Ui.f(104), room = sub.bottom - Ui.f(28) - rowsTop;
            int fit = Math.max(1, Math.min(MAX_ROWS, (int) (room / rh)));
            rowTotal = total;
            rowCount = Math.min(fit, total);
            rowFirst = menuFirst(pos, total, rowCount);
            int k = 0, n = 0;
            for (int line : all) {
                if (!shown(m, line)) continue;
                if (k++ < rowFirst || n >= rowCount) continue;
                float y = rowsTop + n * rh;
                rows[n].set(sub.left + Ui.f(16), y, sub.right - Ui.f(16), y + rh - Ui.f(6));
                rowLine[n] = line;
                int kd = kind(line);
                boolean on = line == at;
                float right = kd == SWITCH ? Ui.f(96) : kd == ACTION ? Ui.f(72) : Math.min(Ui.f(300), sw * 0.42f);
                String v = kd == CHOICE ? (on ? "‹  " + value(m, line) + "  ›" : value(m, line)) : "";
                rowValue[n] = kd == CHOICE ? Ui.fit(v, choiceP, right - Ui.f(8)) : "";
                float textW = rows[n].width() - Ui.f(40) - (kd == CHOICE ? Math.min(right, choiceP.measureText(rowValue[n]) + Ui.f(16)) : right);
                rowTitle[n] = Ui.fit(title(m, line), rowP, textW);
                rowDesc[n] = Ui.fit(desc(m, line), descP, textW);
                n++;
            }
        }
        // Where the focus goes.
        RectF target = page == HOME ? cells[Math.max(0, homeIndex(at))] : page >= TILES ? editRows[Math.max(0, indexIn(PAGES[page], at))]
                : rowFor(at);
        if (target != null) glideTo(target);
    }

    private static int indexIn(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    private RectF rowFor(int line) {
        for (int i = 0; i < rowCount; i++) if (rowLine[i] == line) return rows[i];
        return null;
    }

    private void glideTo(RectF target) {
        if (snap || now.isEmpty()) {
            now.set(target);
            from.set(target);
            to.set(target);
            glideAt = 0;
            snap = false;
            return;
        }
        if (to.equals(target)) return;
        from.set(now);
        to.set(target);
        glideAt = SystemClock.uptimeMillis();
    }

    /** Pure: the glide's share done (eased out) t ms in. */
    static float glide(long t) {
        float p = Math.min(1f, Math.max(0f, t / (float) GLIDE_MS));
        return 1f - (1f - p) * (1f - p) * (1f - p);
    }

    @Override protected void onDraw(Canvas c) {
        if (!open) return;
        if (getWidth() != lastW || getHeight() != lastH) prepare();
        boolean moving = false;
        if (glideAt > 0) {
            float e = glide(SystemClock.uptimeMillis() - glideAt);
            now.set(from.left + (to.left - from.left) * e, from.top + (to.top - from.top) * e,
                    from.right + (to.right - from.right) * e, from.bottom + (to.bottom - from.bottom) * e);
            if (e >= 1f) glideAt = 0;
            else moving = true;
        }
        if (page == HOME || page >= TILES) {
            drawHome(c);
            if (page >= TILES) drawEditor(c);
            else if (previews != null && previews.showing()) {
                // Opaque, so the tiles under it don't show through the boards.
                c.drawRoundRect(strip, Ui.f(18), Ui.f(18), solid);
                r.set(strip.left + Ui.f(16), strip.top + Ui.f(16), strip.right - Ui.f(16), strip.bottom - Ui.f(12));
                moving |= previews.draw(c, r);
            }
        } else {
            drawPage(c);
            if (previews != null && previews.showing()) {
                // beside the line the remote rests on (the small screens taller than the strips), popping out from
                // under the page: slid out to the left, never over the page itself
                boolean screens = previews.screensShown();
                // (the cover's details are small words on a wide cover: their strip wider, to read them)
                int shownKind = previews.shownKind();
                boolean cover = shownKind >= MenuPreviews.COVER_WHAT && shownKind <= MenuPreviews.COVER_GROUND;
                float sw = Math.min(Ui.f(screens ? 940 : cover ? 900 : 640), sub.left - Ui.f(48)), sh = Ui.f(screens ? 300 : cover ? 170 : 150);
                float sl = sub.left - Ui.f(20) - sw, sr = sub.left - Ui.f(20);
                float st = stripTop(now.centerY(), sh, getHeight(), Ui.f(24), sl, sr, avoid.left, avoid.top, avoid.right, avoid.bottom);
                strip.set(sl, st, sr, st + sh);
                float out = Motion.light() ? 1f : previews.popped();
                int saved = c.save();
                c.clipRect(0f, 0f, sub.left - Ui.f(6), getHeight());
                c.translate((1f - out) * Math.min(sw * 0.35f, Ui.f(180)), 0f);
                plain(c, strip, Ui.f(22));
                r.set(strip.left + Ui.f(16), strip.top + Ui.f(14), strip.right - Ui.f(16), strip.bottom - Ui.f(10));
                moving |= previews.draw(c, r);
                c.restoreToCount(saved);
                moving |= out < 1f;
            }
        }
        if (moving) postInvalidateOnAnimation();
    }

    /** The scoreboard where it stands on the picture (its host's): a preview beside a line keeps off it. Empty: none up. */
    final android.graphics.Rect avoid = new android.graphics.Rect();

    /**
     * Pure: the top of a preview sh tall beside a line whose middle is at cy, on a screen screenH tall: centred on the
     * line, kept gap inside the screen, and moved clear of the scoreboard (al, at, ar, ab; empty: none) when it would lie
     * over it: under it when it fits there, else over it, else where it was.
     */
    static float stripTop(float cy, float sh, float screenH, float gap, float left, float right, float al, float at, float ar, float ab) {
        float top = Math.max(gap, Math.min(screenH - sh - gap, cy - sh / 2f));
        boolean over = ar > al && ab > at && left < ar && right > al && top < ab && top + sh > at;
        if (!over) return top;
        if (ab + gap + sh <= screenH - gap) return ab + gap;
        if (at - gap - sh >= gap) return at - gap - sh;
        return top;
    }

    /** The frosted panel: dark, a touch see-through, rounded, a thin light edge. */
    private void drawPanel(Canvas c, RectF p, float round) {
        if (panelShade == null || !panelFor.equals(p)) {
            panelShade = new LinearGradient(p.left, p.top, p.right, p.bottom, 0xF2172420, 0xF20E1614, Shader.TileMode.CLAMP);
            panelFor.set(p);
        }
        panel.setShader(panelShade);
        c.drawRoundRect(p, round, round, panel);
        float e = edge.getStrokeWidth() / 2f;
        r.set(p.left + e, p.top + e, p.right - e, p.bottom - e);
        c.drawRoundRect(r, round, round, edge);
    }

    /** A smaller panel over the big one (the editor, the previews beside a page): one solid colour, the same edge. */
    private void plain(Canvas c, RectF p, float round) {
        c.drawRoundRect(p, round, round, solid);
        float e = edge.getStrokeWidth() / 2f;
        r.set(p.left + e, p.top + e, p.right - e, p.bottom - e);
        c.drawRoundRect(r, round, round, edge);
    }

    private void drawHome(Canvas c) {
        drawPanel(c, box, Ui.f(28));
        float pad = Ui.f(40);
        float base = box.top + pad - titleP.ascent();
        c.drawText(head, box.left + pad, base, titleP);
        OkKey.text(c, subLine, box.left + pad, base + titleP.descent() + Ui.f(14) - subP.ascent(), subP);
        int focused = page == HOME ? homeIndex(at) : -1;
        // The focus under the one it is on (gliding), then the cards and tiles over it.
        for (int i = 0; i < QUICK.length + TILES; i++) {
            if (i != focused) c.drawRoundRect(cells[i], Ui.f(16), Ui.f(16), card);
        }
        if (focused >= 0) focusAt(c, now, Ui.f(16));
        for (int i = 0; i < QUICK.length; i++) drawCard(c, i, i == focused);
        for (int i = QUICK.length; i < QUICK.length + TILES; i++) drawTile(c, i, i == focused);
    }

    private void focusAt(Canvas c, RectF f, float round) {
        c.drawRoundRect(f, round, round, focus);
        float rw = Math.max(2f, Math.round(Ui.f(3)));
        ring.setStrokeWidth(rw);
        r.set(f.left + rw / 2f, f.top + rw / 2f, f.right - rw / 2f, f.bottom - rw / 2f);
        c.drawRoundRect(r, round, round, ring);
    }

    private void drawCard(Canvas c, int i, boolean on) {
        RectF b = cells[i];
        int line = QUICK[i];
        float x = b.left + Ui.f(20);
        labelP.setColor(on ? GREY_DARK : GREY);
        c.drawText(cellTitle[i], x, b.top + Ui.f(20) - labelP.ascent(), labelP);
        float vy = b.bottom - Ui.f(22) - valueP.descent();
        valueP.setColor(on ? INK_DARK : INK);
        if (kind(line) == SWITCH) {
            float sh = Ui.f(32), sw = Ui.f(58), cy = vy + (valueP.ascent() + valueP.descent()) / 2f;
            drawSwitch(c, x, cy - sh / 2f, sw, sh, switchOn(state, line));
            x += sw + Ui.f(14);
        }
        if (on && sideSteps(line, choosing)) {
            c.drawText("‹", x, vy, valueP);
            x += valueP.measureText("‹  ");
            OkKey.text(c, cellValue[i], x, vy, valueP);
            c.drawText("›", x + valueP.measureText(cellValue[i]) + valueP.measureText("  "), vy, valueP);
        } else {
            OkKey.text(c, cellValue[i], x, vy, valueP);
        }
    }

    private void drawTile(Canvas c, int i, boolean on) {
        RectF b = cells[i];
        float x = b.left + Ui.f(20), base = b.top + Ui.f(30) - tileP.ascent();
        tileP.setColor(on ? INK_DARK : INK);
        c.drawText(cellTitle[i], x, base, tileP);
        Ui.chevron(c, b.right - Ui.f(26), base - tileP.getTextSize() * 0.34f, Ui.f(11), Ui.RIGHT, on ? chevDark : chev);
        tileWordsP.setColor(on ? GREY_DARK : GREY);
        c.drawText(cellValue[i], x, base + Ui.f(28) - tileWordsP.ascent(), tileWordsP);
    }

    private void drawSwitch(Canvas c, float x, float y, float w, float hh, boolean on) {
        track.setColor(on ? SWITCH_ON : SWITCH_OFF);
        r.set(x, y, x + w, y + hh);
        c.drawRoundRect(r, hh / 2f, hh / 2f, track);
        float k = hh / 2f - Ui.f(3);
        c.drawCircle(on ? x + w - hh / 2f : x + hh / 2f, y + hh / 2f, k, knob);
    }

    private void drawEditor(Canvas c) {
        c.drawRoundRect(box, Ui.f(28), Ui.f(28), shade);
        plain(c, pop, Ui.f(18));
        int at2 = indexIn(PAGES[page], at);
        focusAt(c, now, Ui.f(14));
        for (int i = 0; i < 3; i++) {
            RectF b = editRows[i];
            boolean on = i == at2;
            rowP.setColor(on ? INK_DARK : INK);
            choiceP.setColor(on ? INK_DARK : INK);
            float base = b.centerY() - (rowP.ascent() + rowP.descent()) / 2f;
            c.drawText(editTitle[i], b.left + Ui.f(18), base, rowP);
            String v = editValue[i];
            float vw = choiceP.measureText(v), right = b.right - Ui.f(18);
            if (on) {
                float aw = choiceP.measureText("›");
                c.drawText("›", right - aw, base, choiceP);
                c.drawText(v, right - aw - Ui.f(14) - vw, base, choiceP);
                c.drawText("‹", right - aw - Ui.f(28) - vw - choiceP.measureText("‹"), base, choiceP);
            } else {
                c.drawText(v, right - vw, base, choiceP);
            }
        }
    }

    private void drawPage(Canvas c) {
        drawPanel(c, sub, Ui.f(26));
        float sp = Ui.f(24);
        c.drawText(pageHead, sub.left + sp, sub.top + Ui.f(30) - headP.ascent(), headP);
        int focused = -1;
        for (int i = 0; i < rowCount; i++) if (rowLine[i] == at) focused = i;
        if (focused >= 0) focusAt(c, now, Ui.f(16));
        for (int i = 0; i < rowCount; i++) {
            RectF b = rows[i];
            int line = rowLine[i], kd = kind(line);
            boolean on = i == focused;
            rowP.setColor(on ? INK_DARK : INK);
            descP.setColor(on ? GREY_DARK : GREY);
            boolean words = !rowDesc[i].isEmpty();
            float x = b.left + Ui.f(20);
            float tBase = words ? b.top + Ui.f(12) - rowP.ascent() : b.centerY() - (rowP.ascent() + rowP.descent()) / 2f;
            c.drawText(rowTitle[i], x, tBase, rowP);
            if (words) OkKey.text(c, rowDesc[i], x, tBase + rowP.descent() + Ui.f(4) - descP.ascent(), descP);
            float right = b.right - Ui.f(20), cy = b.centerY();
            if (kd == SWITCH) {
                drawSwitch(c, right - Ui.f(58), cy - Ui.f(16), Ui.f(58), Ui.f(32), switchOn(state, line));
            } else if (kd == ACTION) {
                float d = Ui.f(40);
                OkKey.draw(c, right - d / 2f, cy, d, on ? INK_DARK : 0xFF2C323C, on ? 0 : OkKey.RING, 0xFFFFFFFF);
            } else {
                choiceP.setColor(on ? INK_DARK : 0xE6FFFFFF);
                c.drawText(rowValue[i], right - choiceP.measureText(rowValue[i]),
                        cy - (choiceP.ascent() + choiceP.descent()) / 2f, choiceP);
            }
        }
        // More rows above or below: a small chevron where they go on.
        if (rowFirst > 0) Ui.chevron(c, sub.centerX(), rows[0].top - Ui.f(10), Ui.f(12), Ui.UP, hint);
        if (rowFirst + rowCount < rowTotal) Ui.chevron(c, sub.centerX(), rows[rowCount - 1].bottom + Ui.f(12), Ui.f(12), Ui.DOWN, hint);
    }
}
