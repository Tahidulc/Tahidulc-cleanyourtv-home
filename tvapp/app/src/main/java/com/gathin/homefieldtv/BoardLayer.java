package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.BroadcastData;
import com.gathin.broadcast.BroadcastView;
import com.gathin.broadcast.LivePlay;
import com.gathin.broadcast.Moments;
import com.gathin.broadcast.Sfx;
import com.gathin.broadcast.TrySamples;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.BoardTime;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.FotMob;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.engine.LogoPack;

import org.json.JSONObject;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The scoreboard over Homefield TV's own player, with the TV launcher's logic for its board over TiviMate (BoardCover):
 * the game is found from the channel playing (its name, else its guide entry: Matching.gameOn), and the board shows it as
 * the picture does, not as the scores are: each reading of the scores is kept with when it was seen and the board shows
 * the one the channel has reached, its wait behind (InStep), its clock counting on in minutes and seconds with the
 * minutes added beside it (BoardClock), half time and full time as soon as the whistle reaches the picture (BoardTime:
 * Whistle, the launcher's and the phone's one rule from the data), never early. At each kick-off a card asks for OK as it
 * happens on the screen: from then the clock is the channel's own and the wait is set. It comes and goes as a broadcaster's does (BoardBug, the launcher's
 * board copied whole, in the Scoreboard Lab's looks or By competition): up twenty minutes before kick-off, resting at
 * half time once its moment has passed, gone a minute after full time; a goal sweeps across it with the family's sounds
 * (or plays the goal animation chosen in the hold-OK menu: GoalLooks, each club's own among them).
 *
 * <p>Out of it, in its look (BoardDrop): the cards, the substitutions, VAR explained, the minutes added, half and full
 * time, each once the picture reaches it (AsSeen: the channel's delay since the scores had it, and the board's clock past
 * its minute; with no delay set for the channel and its clock not set at kick-off, the longest a channel runs behind),
 * "Checking VAR" off when play goes on (BoardVar: VarCheck);
 * the +N beside the clock by the shared rule for every look (AddedTime); the kick-off pop-up, the pop-up after a goal and at the second half, and the
 * classic line-ups seven minutes before kick-off (the shared broadcast pages, BroadcastView), the board away while a
 * moment's pop-up is on. The pop-ups in my scoreboard's look unless set otherwise: a strap in the board's own look that
 * folds into it where the family put it on this channel, at its size (boardAt; the board away at once while the strap
 * draws it, back at once there after). Over the channel's
 * own logo, a cover (top right, where most broadcasters put theirs).
 *
 * <p>Where they sit: the standard places (the board top left over the broadcaster's own, the cover top right) until moved
 * for a channel. OK held while the channel plays full screen with nothing over it opens the scoreboard and logo menu
 * (BoardMenu, the launcher's over TiviMate: "hold down ok when I'm in full screen ... and then I can turn the scoreboard
 * and logo on and off just like it is on tivimate"), on every channel, over a match or not: Scoreboard and Logo's cover
 * first, then the look, moving and sizing, the line-ups, My scoreboards (the editor, Generate, Ask AI) and a new one,
 * timing, the alerts, VAR, the pop-ups, the sounds and the standard places. It is the only place for these settings.
 * Scoreboard off is the launcher's boardShown: the board, what slides out beside it and its pop-ups away at once and until
 * it is on again, the cover staying as its own switch says, the game followed underneath; Logo's cover off, the cover
 * goes. One of My scoreboards in use (MyBoardStore, a BoardSpec) is drawn by the board in its base look, as the
 * launcher's and the phone's boards draw it, the strap too; the editor (BoardEditor) sits down the right over the match,
 * the board changing with it as it is edited. Kind to the screen: once a minute both step a pixel or two round a
 * circle, and after five minutes without a goal they dim.
 *
 * <p>As the launcher's over TiviMate in two more ways: the other games' goals, red cards and full times the family
 * follows come out of this board, handed over by the launcher (the one source of them; BoardInbox, BoardAlert), so the
 * launcher shows no card of its own meanwhile; and the cover over the channel's logo has every look the launcher's has
 * (the channel's own logo first, as it came; CoverLooks, LogoExtras), with this board's own game's alerts held back by
 * the launcher's Notifications switches (AlertSwitches).
 *
 * <p>All of it shows only while the channel plays full screen with nothing over it (BoardGate: the live screen says
 * when, showOnlyWhen and coverChanged): the info card, the OK overlay, the bar, the channel list or anything else over
 * the picture takes it away at once, and it comes back with plain playback; its pop-ups wait for then, or are let go
 * when stale; after the live screen was away (another screen over it) for longer than that, it catches up quietly.
 */
final class BoardLayer extends FrameLayout implements LiveTv.Listener {
    /** How often the scores are read: live (the launcher's poll), in the half hour before kick-off, otherwise; the summary's. */
    static final long POLL_LIVE_MS = 20_000L, POLL_SOON_MS = 30_000L, POLL_IDLE_MS = 60_000L, SUMMARY_MS = 45_000L;
    /** Looking for the channel's game: while none is found, and now and then while one is. */
    static final long FIND_MS = 60_000L, REFIND_MS = 5 * 60_000L;
    /** An alert out beside the board this long at least (the launcher's DROP_MS). */
    static final long DROP_MS = 8_000L;
    /** The in-step card waits this long for OK, and says what OK did for this long. */
    static final long CARD_WAIT_MS = 4 * 60_000L, CARD_DONE_MS = 4_500L;
    /** What slides out beside it: its words TEXT of the board's height, never longer than SHORT of its heights, nor wider than STRIP_W. */
    static final float TEXT = 0.86f, SHORT = 8f, STRIP_W = 15f;
    /** Each press of an arrow while moving, as a share of the screen; each step of a size. */
    static final float MOVE_STEP = 0.005f, SIZE_STEP = 1.08f;
    /** Alert chips' colours, as the launcher's kindColour: the minutes added's in added time's one red (AddedTime.RED). */
    static final int GOAL = 0xFF3DDC84, RED = 0xFFFF5A5F, SUB = 0xFF5CC8FF, ADDED = com.gathin.broadcast.AddedTime.RED;

    private final TvActivity tv;
    private final Handler h = new Handler(Looper.getMainLooper());
    final BoardBug bug;
    final BoardDrop drop;
    /** The stats beside the board a few times a game (BoardStats), and when they come out (BoardStatsRun). */
    final BoardStatsRun statsRun;
    /** Family predictions: the leaderboard by the board at full time, and the score picker from the menu (BoardPicks). */
    final BoardPicks picks;
    /** The story cards: a goal's How it happened, the live table, the full-time summary (BoardStories). */
    final BoardStories stories;
    /** Coming up: the games on the family's channels, in the match's build-up and after it (BoardComingUp). */
    final BoardComingUp comingUp;
    private final LogoCover logo;
    private final Card card;
    /** The scoreboard and logo menu (OK held in plain playback). */
    final BoardMenu menu;
    /** Event's extras beside the cover (LogoExtras: Up next to the left of its name's box, the prayer pill under it). */
    private final com.gathin.broadcast.LogoExtras.Extras extras;
    /** The menu's Back to the standard places: on every channel (else this one's). */
    private boolean resetEvery;
    /** The scoreboard editor over the match (My scoreboards), down the right; the board shows the board being edited. */
    final BoardEditor editor;
    /** The custom board drawn now (null: the look as chosen): the one in use, or the editor's. */
    private com.gathin.broadcast.BoardSpec shownCustom;
    private BroadcastView popup;
    private String popupKind = "";
    /**
     * A goal's pop-up (GoalPop, native in both styles), its making (since when), and the goal it is for (its side, the
     * scorer's ESPN id for his photo, his name, minute and mark, from the goal as it reached the picture).
     */
    private GoalPop goalPop;
    /** How many goal pop-ups have been shown (the tests: one with the animations off is over within its first frame). */
    int goalPopsShown;
    private boolean goalMaking;
    private long goalMakingAt;
    private GoalInfo goalInfo;
    /** The summary's events as last read (a goal's assist is found in them). */
    private List<String[]> lastEvents = new ArrayList<>();
    /** A moment's page handing back to the board (its strap or bar shrinking into the board's place, the board fading in). */
    private android.animation.ValueAnimator pageBack;
    /** The page ended by handing its strap or bar back to the board (the board up already, as it was). */
    private boolean pageHanded;

    /** A goal as its pop-up needs it. */
    static final class GoalInfo {
        String game = "", athlete = "", name = "", minute = "", mark = "";
        int side;
    }

    /** The level of a pop-up's own sound under the programme (its commentary): about -12 dB. */
    static final float POPUP_LEVEL = 0.25f;

    /** Pure: the gain that plays a pop-up's sound at POPUP_LEVEL with every board sound scaled by level (Sfx.level). */
    static float popupGain(float level) {
        return level <= 0f ? 0f : Math.min(1f, POPUP_LEVEL / level);
    }
    /** The full-time lower thirds (table, then stats) playing over the picture, and the run due for the game that just ended. */
    private BroadcastView ftView;
    private FtDue ftDue;
    private boolean started, popupMaking, lineupsMaking;

    // ---- the channel and its game ----------------------------------------------------------------------------------------

    private Channel ch;
    private String chKey = "";
    private Game game;
    /** The match centre over the picture (made when first opened) for the game the board follows. */
    private com.gathin.broadcast.MatchCentre centre;
    /**
     * The game as the picture shows it (BoardTime): the readings kept, the clock as last shown, the clock set at a kick-off
     * on the screen (OK at the card), and half and full time as the whistle reaches the picture (Whistle).
     */
    private final BoardTime time = new BoardTime();
    /** How much later the look-ahead plays the channel (InStep.aheadMs) as time.anchor has it; the anchor is kept without. */
    private long anchorAhead;
    private final ArrayDeque<BoardClock.Reading> readings = time.readings;
    private final BoardClock.Steady steady = time.steady;
    private final int[] announced = new int[4];
    /** "Checking VAR" out beside the board, and when it comes off (VarCheck). */
    private final BoardVar varOut = new BoardVar();
    /** The check whose game was seen gone on past it (the commentary's next line), once each. */
    private String varMovedKey;
    private long nextFind, nextPoll, nextSummary;
    private boolean finding, polling, summarising, firstSummary = true;
    /** When the scores last saw the game change (a goal, a card, the kick-off): "It's just happened" goes by it. */
    private long changeSeen;
    /** When the scores saw the kick-off (or the second half's), for the card; whether it was the second half's. */
    private long kickSeen;
    private boolean kickSecond;
    /** ESPN's elevens and shapes, for the line-ups beside the board when FotMob has none. */
    private List<String[]> espnHome = new ArrayList<>(), espnAway = new ArrayList<>();
    /** The football graphics (MatchGfx): the build-up's, a goal's, the summary's and the whistle's, where the pop-ups go. */
    private final BoardGraphics graphics = new BoardGraphics(new BoardGraphics.Host() {
        @Override public Context context() {
            return getContext();
        }

        @Override public boolean wanted(String group) {
            Context c = getContext();
            return BoardPrefs.on(c) && BoardPrefs.dropsOn(c) && BoardPrefs.gfxOn(c, group);
        }

        @Override public List<String[]> lineup(boolean home) {
            return home ? espnHome : espnAway;
        }

        @Override public String shape(boolean home) {
            return home ? homeShape : awayShape;
        }

        @Override public Bitmap crest(boolean home) {
            return home ? crestHome : crestAway;
        }

        @Override public Bitmap comp() {
            return compPic;
        }

        @Override public com.gathin.broadcast.TilesBoard.Kit kit(boolean home) {
            return bug.lineupsKit(home);
        }

        @Override public Bitmap photo(String name, String club, String espnId) {
            if (noNetwork()) return com.gathin.broadcast.LineupPhotos.inMemory(espnId, name, club);
            try {
                return photoOf(getContext().getApplicationContext(), name, club, espnId);
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override public void show(com.gathin.broadcast.BroadcastPop.Spec sp, Game g, boolean quick) {
            panelDrop(sp, g, false, quick);
        }

        @Override public void showAt(com.gathin.broadcast.BroadcastPop.Spec sp, Game g, boolean quick, long seen, String minute) {
            if (g == null) return;
            pending.add(g.id, stamp(g, seen, com.gathin.broadcast.AsSeen.minuteAt(minute)), () -> panelDrop(sp, game, false, quick));
        }
    });
    private String homeShape = "", awayShape = "";

    // ---- what the screen has shown -------------------------------------------------------------------------------------

    private String shownScore, phaseWas;
    private long htSince = -1, ftSince = -1, lastChange, lineupsTried;
    /** When full time was first shown (ftSince waits for the scores to have it too: BoardKeep.ftCounts). */
    private long ftSaid = -1;
    /** The channel last seen playing: a reconnect on it keeps the board (BoardKeep.playing). */
    private String playedKey = "";
    private boolean up, swishBack, dimmed;
    /** The board coming back as the strap that folded into it goes: at once, all there. */
    private boolean strapBack;
    private final Set<String> shown = new HashSet<>(), eventKeys = new HashSet<>(), varKeys = new HashSet<>();
    /**
     * The alerts the summary brings (cards, substitutions, VAR), each held until the picture reaches it (AsSeen); the
     * minutes added as read, a few minutes of them, the same way; where the picture is now (each look at the board).
     */
    private final com.gathin.broadcast.AsSeen.Held pending = new com.gathin.broadcast.AsSeen.Held();
    /** Each side's red cards as the picture has shown them (RedCards): the summary's reads, held as the red card's pop-up is. */
    private final com.gathin.broadcast.RedCards.Tally reds = new com.gathin.broadcast.RedCards.Tally();
    private final com.gathin.broadcast.AsSeen.Reads<int[]> addedReads = new com.gathin.broadcast.AsSeen.Reads<>();
    private com.gathin.broadcast.AsSeen.Picture picture = new com.gathin.broadcast.AsSeen.Picture();
    private final ArrayDeque<BoardDrop.Drop> drops = new ArrayDeque<>();
    private boolean dropping;
    /** The halves (1 to 4, as bits) whose minutes added have come out beside the board: once each. */
    private int addedOutFor;
    /** A goal's pop-up still to come: until when (uptime), and its words. */
    private long restartUntil;
    /**
     * The goal's pop-up due now (its making begun): until when (uptime). Only this holds the board away before it comes;
     * the whole wait for play to start again (restartUntil, up to two minutes) holds back the alerts, never the board.
     */
    private long restartDueUntil;

    // ---- the board's return after a moment (keepBoard) ------------------------------------------------------------------

    /** When the board went away for a moment's pop-up, the strap or a page (uptime; -1: it hasn't, or it is back since). */
    private long momentAwayAt = -1;
    /** When a pop-up or a page was last up (uptime; -1: none yet). */
    private long pageSeenAt = -1;
    /** When the pop-up's and the line-ups' making began (uptime): counted as up for BoardKeep.MAKING_MS at most. */
    private long popupMakingAt, lineupsMakingAt;
    /** The board's own reasons want it up, as last worked out (show): playing, a plain picture, switched on, in play or due. */
    private boolean wantBase;
    private final Runnable keeper = this::keepBoard;
    private final Runnable nextDropRun = this::nextDrop, hideDropRun = this::hideDrop;

    // ---- where it sits ----------------------------------------------------------------------------------------------------

    private BoardPrefs.Place place;
    private int edge = 2, boardH = 48, tuck = 6, sideGap, sideMax = 600;
    private boolean sideLeft;
    private final Rect boardRect = new Rect(), logoRect = new Rect();
    /** Before kick-off: the countdown on the board and the facts' strip under it. */
    private final BoardPreKick preKick;
    /** The match card's view, and the card due ({card, game id, home, away}; null: none), drawn ready off the main thread. */
    private final com.gathin.broadcast.MatchCardView cardView;
    private String cardDue, cardGame;
    private int[] cardScore;
    private long cardAt;
    private boolean cardMaking;
    private com.gathin.broadcast.MatchCard.Frames cardFrames;
    /** Player in focus, cards and bans, a tie's aggregate (BoardExtras: MatchExtras). */
    private final BoardExtras matchExtras;
    /** Moving with the arrows: 0 not, 1 the board, 2 the logo's cover. */
    private int moving;

    /** The family's logo cover over the channel's own logo (the live screen's CoverHere), lined up from the menu. */
    interface BadgeCover {
        /** Whether the channel on now has one lined up. */
        boolean has();

        /** On for this channel and being lined up (the remote is the cover's until OK keeps it or Back). */
        void lineUp();

        /** Off for this channel and all its versions. */
        void remove();
    }

    /** The live screen's logo cover, null where there is none (the menu's cover lines then do nothing). */
    BadgeCover badgeCover;
    /**
     * The live screen's break intros (BreakIntros), null where there are none: told each second, the board and its pop-ups
     * away while one plays over the picture.
     */
    BreakIntros intros;
    /** The board's game as the picture has it this second, for the break intros' windows (null: none, or not playing). */
    private com.gathin.homefieldtv.breaks.BreakWindows.Seen breakSeen;
    private final Paint dimPaint = new Paint();

    BoardLayer(TvActivity tv) {
        super(tv);
        this.tv = tv;
        setClipChildren(false);
        logo = new LogoCover(tv);
        logo.setVisibility(INVISIBLE);
        addView(logo, new LayoutParams(1, 1));
        extras = new com.gathin.broadcast.LogoExtras.Extras(tv, logo);
        extras.setVisibility(INVISIBLE);
        addView(extras, new LayoutParams(-1, -1));
        drop = new BoardDrop(tv);
        drop.notes = notes;
        addView(drop, new LayoutParams(1, 1));
        // The match card before kick-off, at half time and at full time, over the picture's middle (MatchCard)
        cardView = new com.gathin.broadcast.MatchCardView(tv);
        addView(cardView, new LayoutParams(-1, -1));
        statsRun = new BoardStatsRun(tv, statsHost);
        addView(statsRun.view, new LayoutParams(1, 1));
        posters = new com.gathin.broadcast.FixturePosters.Run(tv);
        pops = new com.gathin.broadcast.PosterPops.Run(tv, false);
        // Before kick-off: the strip of match facts under the board, behind it (BoardPreKick)
        preKick = new BoardPreKick(tv);
        addView(preKick.strip, new LayoutParams(1, 1));
        picks = new BoardPicks(tv);
        addView(picks.card, new LayoutParams(1, 1));
        preKick.extra = picks::fact;
        // Player in focus, cards and bans, the aggregate bar (BoardExtras): by the board, or where the pop-ups go
        matchExtras = new BoardExtras(tv, this::extrasFace);
        for (View v : matchExtras.x.views()) addView(v, new LayoutParams(1, 1));
        bug = new BoardBug(tv);
        bug.setVisibility(INVISIBLE);
        addView(bug, new LayoutParams(1, 1));
        stories = new BoardStories(tv, storiesHost);
        addView(stories.view, new LayoutParams(1, 1));
        comingUp = new BoardComingUp(tv, comingUpHost);
        addView(comingUp.view, new LayoutParams(-1, -1));
        addView(comingUp.collage, new LayoutParams(-1, -1));
        card = new Card(tv);
        addView(card, new LayoutParams(-1, -1));
        // The score ticker, the Up next card and my team's marks (BoardTicker), under the board's cards
        ticker = new BoardTicker(extrasHost);
        ticker.addTo(this, indexOfChild(card));
        menu = new BoardMenu(tv, menuHost, menuPainter);
        addView(menu, new LayoutParams(-1, -1));
        addView(picks.panel, new LayoutParams(-1, -1));
        editor = new BoardEditor(tv, new BoardEditor.Host() {
            @Override public void showing(com.gathin.broadcast.BoardSpec live) {
                restyle(live == null ? MyBoardStore.inUse(getContext()) : live);
            }

            @Override public com.gathin.broadcast.BoardDesigner.Brief brief() {
                return briefNow();
            }

            @Override public void closed() {
                restyle(MyBoardStore.inUse(getContext()));
                if (started) update();
            }
        });
        addView(editor, new LayoutParams(-1, -1));
        ColorMatrix m = new ColorMatrix();
        m.setScale(BoardClock.DIM, BoardClock.DIM, BoardClock.DIM, 1f);
        dimPaint.setColorFilter(new ColorMatrixColorFilter(m));
        restyle(MyBoardStore.inUse(tv));
    }

    /** What the board is drawn as: a custom board (in its base look), or null for the look as chosen. */
    void restyle(com.gathin.broadcast.BoardSpec custom) {
        if (custom == null) {
            bug.custom(null);
            bug.style(BoardPrefs.style(getContext()));
        } else {
            bug.custom(custom);
        }
        shownCustom = custom;
        layoutAll();
        bug.invalidate();
    }

    /** The match on the board for the editor (its clubs' colours and names, the competition), else the invented clubs. */
    com.gathin.broadcast.BoardDesigner.Brief briefNow() {
        com.gathin.broadcast.BoardDesigner.Brief b = new com.gathin.broadcast.BoardDesigner.Brief();
        Game g = game;
        if (g != null) {
            b.home = hex(g.homeColor);
            b.away = hex(g.awayColor);
            b.homeName = full(g.homeFull, g.homeName);
            b.awayName = full(g.awayFull, g.awayName);
            b.comp = boardComp(g);
            b.compSlug = g.slug == null ? "" : g.slug;
        } else {
            b.home = com.gathin.broadcast.EditorStill.HOME_COLOUR;
            b.away = com.gathin.broadcast.EditorStill.AWAY_COLOUR;
            b.homeName = com.gathin.broadcast.EditorStill.HOME_NAME;
            b.awayName = com.gathin.broadcast.EditorStill.AWAY_NAME;
            b.comp = "Northern Shield";
        }
        return b;
    }

    // ---- shown only over plain full-screen playback (BoardGate) -----------------------------------------------------

    /** Whether the picture is full screen with nothing over it (the live screen says); null: always (previews). */
    private java.util.function.BooleanSupplier plain;
    /** Something covers the picture: everything of the board is away (at once) until it is clear again. */
    private boolean covered;
    /** A moment's pop-up held back while covered: shown once the picture is clear, if still fresh. */
    private BoardGate.Held held;
    /** When each alert waiting to slide out was queued, and when the board was last covered. */
    private final java.util.IdentityHashMap<BoardDrop.Drop, Long> queuedAt = new java.util.IdentityHashMap<>();

    /** The live screen's test for plain full-screen playback with nothing over the picture. */
    void showOnlyWhen(java.util.function.BooleanSupplier s) {
        plain = s;
    }

    /** The live screen's panels came or went (or a number, or a question): away at once, or back. */
    void coverChanged() {
        if (started) update();
    }

    private boolean clear() {
        return (plain == null || plain.getAsBoolean()) && (intros == null || !intros.covering());
    }

    /**
     * When the live screen last went (another screen over it); back after longer than a moment stays fresh, the board
     * catches up (the first reading and summary since) without popping up what happened meanwhile.
     */
    private long stoppedAt;
    private boolean catchingUp, summaryCatchUp, readSinceStart;

    /** Still catching up after coming back: a goal, a kick-off or an event seen now is not popped up. */
    private boolean staleSinceStop(long now) {
        return catchingUp;
    }

    /**
     * Covered now: everything away at once (the layer hidden, a moment's pop-up let go, the menu closed, a move kept).
     * Clear again: shown, alerts gone stale meanwhile let go, and a pop-up held back shown if it is still fresh.
     */
    private boolean gate(long now) {
        boolean clear = clear();
        if (!clear && !covered) {
            covered = true;
            noteHide(intros != null && intros.covering() ? "covered: a break intro or the break's programme plays over the picture"
                    : "covered: a panel, a number or a question over the picture, or it is not full screen or live");
            setVisibility(INVISIBLE);
            menu.close();
            editor.close();
            closeCentre();
            endMove(true);
            // a card's preview goes with the picture (nothing of it left playing unseen), and a try
            previewStop(false);
            tryStop(false);
            if (popup != null) {
                BroadcastView v = popup;
                popup = null;
                popupKind = "";
                v.stop();
                removeView(v);
            }
            barAway(false);
            // The lower thirds going up are let go with the rest (not shown again from the start); one still due waits.
            if (ftView != null) endFullTime();
            picks.away();
            // What was out beside the board goes with it (the launcher's over TiviMate as its menu opens); what waits its
            // turn waits for the picture (stale ones let go then).
            if (drop.isOut()) {
                h.removeCallbacks(hideDropRun);
                h.removeCallbacks(nextDropRun);
                varOut.off();
                drop.gone();
                dropping = false;
            }
            publish(now);
        } else if (clear && covered) {
            covered = false;
            setVisibility(VISIBLE);
            // Back with the plain picture: the board comes in again as a broadcaster's does at its first showing, as the
            // launcher's does when TiviMate's menu closes over its channel (no swish: nothing popped up meanwhile).
            if (up && moving == 0) {
                up = false;
                bug.setVisibility(INVISIBLE);
            }
            for (Iterator<BoardDrop.Drop> it = drops.iterator(); it.hasNext(); ) {
                BoardDrop.Drop d = it.next();
                if (BoardGate.stale(queuedAt.get(d), now)) {
                    it.remove();
                    queuedAt.remove(d);
                }
            }
            if (!drops.isEmpty() && !dropping) h.post(nextDropRun);
        }
        if (clear && held != null && game != null && !popupShowing()) {
            BoardGate.Held p = held;
            held = null;
            if (BoardGate.fresh(p.kind, p.at, now)) popup(p.kind, p.score, p.scorer, p.minute);
        }
        return clear;
    }

    // ---- on and off ----------------------------------------------------------------------------------------------------

    /** The live screen is up: the board looks after the channel playing. */
    void start() {
        if (started) return;
        started = true;
        // Back after longer than a moment stays fresh: what changed meanwhile is caught up with, not popped up.
        boolean longAway = stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > BoardGate.MOMENT_MS;
        catchingUp = longAway;
        summaryCatchUp = longAway;
        readSinceStart = false;
        // The channel's places read again (Settings may have put them back to the standard ones meanwhile): the board, and
        // the strap folding into it, where the family put it.
        place = null;
        tv.live.addListener(this);
        restyle(MyBoardStore.inUse(getContext()));
        Sfx.warm(getContext(), Sfx.SCORE, "goal-" + BoardPrefs.goalSound(getContext()));
        Sfx.warm(getContext(), Sfx.popWarm(BoardPrefs.popSound(getContext())));
        // The logo's extras with this cover, nothing out to begin with (the clock's five minutes from now).
        com.gathin.broadcast.LogoExtras.view(extras);
        com.gathin.broadcast.LogoExtras.reset(System.currentTimeMillis());
        h.post(tick);
    }

    /** The live screen gone: everything away at once. */
    void stop() {
        started = false;
        BoardInbox.gone(this);
        com.gathin.broadcast.LogoExtras.view(null);
        stoppedAt = System.currentTimeMillis();
        tv.live.removeListener(this);
        h.removeCallbacksAndMessages(null);
        // The goal's pop-up still to come went with the handler's messages: nothing holds the board for it now.
        restartUntil = restartDueUntil = 0;
        momentAwayAt = -1;
        endFullTime();
        if (popup != null) popup.stop();
        menu.close();
        editor.close();
        closeCentre();
        card.away();
        picks.away();
        endMove(false);
        hideAll("the live screen went (another screen, or the app left)");
        // Covered by whatever came over the live screen: shown again once it is back and the picture is clear.
        covered = true;
        setVisibility(INVISIBLE);
    }

    @Override public void liveChanged() {
        if (started) update();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!started) return;
            // A reading that comes back wrong never closes the app: noted (If something goes wrong, and the board's log),
            // and the board goes on; whatever happened in it, the board is looked after (keepBoard) and the next second comes.
            try {
                update();
            } catch (RuntimeException e) {
                Exec.trouble(e);
                noteError("its second", e);
            } finally {
                if (started) {
                    keepBoard();
                    h.postDelayed(this, 1000L);
                }
            }
        }
    };

    /** An error in the board's second, written to its log (HFBoard) once until it changes: where, never what it read. */
    private void noteError(String where, RuntimeException e) {
        try {
            StackTraceElement[] st = e.getStackTrace();
            String at = st == null || st.length == 0 ? "" : " at " + st[0].getClassName().replaceAll(".*\\.", "") + "." + st[0].getMethodName()
                    + ":" + st[0].getLineNumber();
            com.gathin.broadcast.BoardLog.note(getContext(), "error", where + ": " + e.getClass().getSimpleName() + at);
        } catch (RuntimeException ignored) {
            // the log is not what matters
        }
    }

    /**
     * The board's drawing (the bug, the cover, what slides out, the cards): an error in any of it is noted and the board
     * put away until its next reading, never the app closed. Nothing is made here.
     */
    @Override protected void dispatchDraw(Canvas c) {
        int saved = c.getSaveCount();
        try {
            super.dispatchDraw(c);
        } catch (RuntimeException e) {
            c.restoreToCount(saved);
            Exec.trouble(e);
            drawFailed = true;
            h.post(drawAway);
        }
    }

    /** The board's drawing failed: away until the channel changes or the board comes back. */
    private boolean drawFailed;
    private final Runnable drawAway = () -> {
        if (!drawFailed) return;
        drawFailed = false;
        hideAll("its drawing failed (back at the next second)");
    };

    private void update() {
        long now = System.currentTimeMillis();
        Channel c = tv.live.channel();
        String key = c == null ? "" : c.key;
        if (!key.equals(chKey)) channelChanged(c, now);
        ch = c;
        // The look-ahead playing the channel later (or no longer): the clock set at a kick-off moves with the picture.
        long ahead = InStep.aheadMs(key);
        if (ahead != anchorAhead) {
            time.anchor = BoardClock.moved(time.anchor, ahead - anchorAhead);
            anchorAhead = ahead;
        }
        boolean really = c != null && tv.live.state() == LiveTv.PLAYING;
        if (really) playedKey = key;
        // A stall or a dropped stream tried again on the same channel keeps the board, with what it last knew (BoardKeep).
        boolean playing = c != null && BoardKeep.playing(tv.live.state(), key, playedKey);
        playingNow = playing;
        // The hub holds a game back to the channel watched now (or just before it was opened).
        if (really) InStep.watching(c.key, now);
        if (c != null && !finding && now >= nextFind) find(c, now);
        if (game != null && !polling && now >= nextPoll) poll();
        if (game != null && !summarising && now >= nextSummary && (game.state != Game.PRE || game.kickoff - now < 3_600_000L)) summary();
        if (!editor.open) {
            com.gathin.broadcast.BoardSpec want = MyBoardStore.inUse(getContext());
            if (want != shownCustom) restyle(want);
        }
        show(now, playing);
        // The break intros' second: the board's game as the picture has it (show), the window, an intro due.
        if (intros != null) intros.tick(now);
        tickerTick(now);
        fullTimeStep(now);
        cardStep(now);
        picks.step(now, picksBusy(), boardRect, getWidth(), getHeight(), bug::preStripLook);
        storiesTick(now);
        comingUpTick(now);
        varTick(now);
        // The family's alert switches for this game, from the launcher (AlertSwitches), now and then while there is one.
        if (game != null) AlertSwitches.refresh(getContext(), game.id, game.slug);
        publish(now);
        // The menu up as the match is found or read: its line under the title says so.
        if (menu.open && !noteNow().equals(menuNote)) menu.refresh();
        // Caught up once a reading taken since coming back has been shown (what it brought was not popped up).
        if (catchingUp && readSinceStart) catchingUp = false;
    }

    private void channelChanged(Channel c, long now) {
        chKey = c == null ? "" : c.key;
        playedKey = "";
        place = null;
        if (game != null) noteHide("another channel");
        endFullTime();
        picks.away();
        stories.gone();
        comingUp.gone();
        letGo();
        nextFind = now;
        card.away();
        endMove(false);
    }

    // ---- the game: found, read, summarised (off the main thread) ---------------------------------------------------

    /** Pure: the games a channel can be showing for the board: live, or kicking off soon (twenty minutes, or a little late). */
    static List<Game> relevant(List<Game> games, long now) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (g == null || g.id == null) continue;
            if (g.state == Game.LIVE) out.add(g);
            else if (g.state == Game.PRE && g.kickoff > 0 && g.kickoff - now <= BoardClock.PRE_MS + 5 * 60_000L
                    && now - g.kickoff <= BoardClock.LATE_MS) out.add(g);
        }
        return out;
    }

    private void find(Channel c, long now) {
        finding = true;
        Library lib = Library.get(tv);
        String key = c.key;
        boolean byHand = BoardPrefs.handOn(getContext());
        String handGame = byHand ? BoardPrefs.handGame(getContext()) : "";
        Game mine = game;
        Exec.io(() -> {
            Game g = null;
            try {
                // The board's own game in a competition followed for it: followed on while it is the board's.
                if (mine != null) com.gathin.homefieldtv.sports.Espn.follow(mine.slug);
                List<Game> first = SportsData.football(5 * 60_000L);
                // A game chosen by hand from a competition not read all day (Choose a game lists every game of the day):
                // found in the day's whole list, and its competition followed, so it is among today's from here on.
                if (byHand && !handGame.isEmpty() && !BoardPrefs.NO_GAME.equals(handGame) && byId(first, handGame) == null) {
                    Game w = byId(SportsData.world(first, 5 * 60_000L), handGame);
                    if (w != null) {
                        com.gathin.homefieldtv.sports.Espn.follow(w.slug);
                        first = SportsData.football(5 * 60_000L);
                        if (byId(first, handGame) == null) first.add(w);
                    }
                }
                List<Game> all = first;
                handGames = pickable(all);
                // The Premier League's clubs, for the Champions League games with line-ups (LineupsDue, as the launcher's).
                for (Game x : all) com.gathin.broadcast.LineupsDue.seen(x.slug, x.league, x.homeId, x.awayId);
                todayGames = all;
                if (byHand && BoardPrefs.NO_GAME.equals(handGame)) g = null;
                else if (byHand && !handGame.isEmpty()) {
                    // A game chosen (Choose a game: GamePickerScreen) stays on every channel until it has been over a
                    // while (GamePick.KEEP_MS): then it goes, and the channel's own game is found again.
                    g = GamePick.choose(handGame, all, () -> channelGame(lib, c, now, relevant(all, now), all), GamePick.OVER,
                            System.currentTimeMillis(), () -> BoardPrefs.setHand(getContext(), false, null, null));
                }
                else g = channelGame(lib, c, now, byHand ? all : relevant(all, now), all);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // nothing found this time
            }
            Game got = g;
            Exec.main(() -> {
                finding = false;
                if (!started || !key.equals(chKey)) return;
                long t = System.currentTimeMillis();
                nextFind = t + (got == null && game == null ? FIND_MS : REFIND_MS);
                // Another game on the channel now (a double-header): taken once the one on is no longer live. Nothing
                // found (a read that failed, the guide moved on) keeps the game on (BoardKeep).
                if (BoardKeep.takes(got, game, byHand)) take(got, t);
            });
        });
    }

    /**
     * The game the channel shows: among the competitions read all day first (Matching.gameOn), else among every game of
     * the day (Matching.worldGameOn: a game in League One, the National League, the Women's Super League, a league
     * abroad), "so it always comes up". Off the main thread.
     */
    static Game channelGame(Library lib, Channel c, long now, List<Game> among, List<Game> all) {
        Game g = Matching.gameOn(lib, c, now, among);
        return g != null ? g : Matching.worldGameOn(lib, c, now, all);
    }

    /** Today's games the by-hand line steps through (read off the main thread, with the match finding): those not over. */
    private volatile List<Game> handGames = new ArrayList<>();
    /** Today's football as last read, over or not: another game's notification finds its clubs and competition here. */
    private volatile List<Game> todayGames = new ArrayList<>();

    /** Pure: the games by hand can choose among: not over, live first. */
    static List<Game> pickable(List<Game> all) {
        List<Game> out = new ArrayList<>();
        if (all == null) return out;
        for (Game g : all) if (g != null && g.id != null && g.state != Game.POST) out.add(g);
        out.sort((x, y) -> x.state != y.state ? (x.state == Game.LIVE ? -1 : y.state == Game.LIVE ? 1 : 0) : Long.compare(x.kickoff, y.kickoff));
        return out;
    }

    private static Game byId(List<Game> all, String id) {
        if (all != null) for (Game g : all) if (g != null && id.equals(g.id)) return g;
        return null;
    }

    /** A game picked (or Automatic) in Choose a game: the board's game found again now, the old one let go. */
    void handPicked() {
        letGo();
        nextFind = 0;
        if (started) update();
    }

    /** The by-hand line stepped: off, or up by hand for its next choice (BoardPrefs.nextHand); the match found again at once. */
    private void stepHand(int step) {
        Context c = getContext();
        List<String> ids = new ArrayList<>();
        for (Game g : handGames) ids.add(g.id);
        String now = BoardPrefs.handOn(c) ? BoardPrefs.handGame(c) : null;
        String next = BoardPrefs.nextHand(now, ids, step);
        if (next == null) {
            BoardPrefs.setHand(c, false, null, null);
        } else {
            String label = "";
            for (Game g : handGames) if (next.equals(g.id)) label = g.homeName + " v " + g.awayName;
            BoardPrefs.setHand(c, true, next, label);
        }
        // the board for the new choice: found again now, the old one let go
        letGo();
        nextFind = 0;
        if (started) update();
    }

    /** The board on for this game from now. */
    private void take(Game g, long now) {
        letGo();
        game = g;
        anchorAhead = InStep.aheadMs(chKey);
        time.anchor = BoardClock.moved(BoardClock.anchorOf(BoardPrefs.anchor(getContext()), g.id), anchorAhead);
        lastChange = now;
        bug.game(g.id);
        bug.competition(g.slug, boardComp(g));
        bug.names(full(g.homeFull, g.homeName), full(g.awayFull, g.awayName));
        bug.clubNames(g.homeFull, g.homeName, g.awayFull, g.awayName);
        bug.teams(g.homeId, g.awayId);
        bug.goalLook(BoardPrefs.goalLook(getContext()));
        bug.crests(g.homeLogo != null || g.awayLogo != null);
        loadImages();
        nextPoll = 0;
        nextSummary = 0;
    }

    /** The game let go (another channel, or its day done): what was kept of it too. */
    private void letGo() {
        game = null;
        ticker.letGo();
        closeCentre();
        time.reset();
        Arrays.fill(announced, 0);
        varOut.off();
        varMovedKey = null;
        shownScore = null;
        phaseWas = null;
        htSince = ftSince = ftSaid = -1;
        changeSeen = kickSeen = 0;
        firstSummary = true;
        eventKeys.clear();
        varKeys.clear();
        pending.clear();
        reds.clear();
        addedReads.clear();
        drops.clear();
        queuedAt.clear();
        held = null;
        espnHome = new ArrayList<>();
        espnAway = new ArrayList<>();
        restartUntil = 0;
        addedOutFor = 0;
        lineupsTried = 0;
        h.removeCallbacks(nextDropRun);
        h.removeCallbacks(hideDropRun);
        dropping = false;
        drop.gone();
        statsRun.gone();
        previewStop(false);
        endPoster();
        posters.gone();
        pops.gone();
        cardGone();
        lastSummary = null;
        preKick.reset();
        matchExtras.reset();
    }

    private static String full(String a, String b) {
        return a != null && !a.isEmpty() ? a : b == null ? "" : b;
    }

    /**
     * Pure: the competition's name the board is given for g (By competition's look picks by it, the competitions' looks
     * title it), and the strap with it: its name, else its tag.
     */
    static String boardComp(Game g) {
        return full(g.leagueName, g.league);
    }

    private void poll() {
        polling = true;
        Game g0 = game;
        // Near the end of the game (MatchEnd: from 85:00, through the minutes added) a read no older than a few seconds,
        // so full time is caught soon after the whistle.
        long freshMs = time.nearEnd(System.currentTimeMillis()) ? com.gathin.broadcast.MatchEnd.FAST_FRESH_MS : 15_000L;
        Exec.io(() -> {
            Game fresh = null;
            try {
                LocalDate day = g0.kickoff > 0 ? Instant.ofEpochMilli(g0.kickoff).atZone(ZoneId.systemDefault()).toLocalDate() : LocalDate.now();
                for (Game x : Espn.scoreboard(g0.slug, day, freshMs)) {
                    if (g0.id.equals(x.id)) {
                        fresh = x;
                        break;
                    }
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // read again next time
            }
            Game got = fresh;
            long seen = System.currentTimeMillis();
            Exec.main(() -> {
                polling = false;
                if (game == null || !game.id.equals(g0.id)) return;
                if (got != null) took(got, seen);
                long t = System.currentTimeMillis();
                Game cur = game;
                nextPoll = t + pollEvery(cur, time.nearEnd(t), t);
            });
        });
    }

    /**
     * Pure: how long to the next read of the scores: live every POLL_LIVE_MS, near the end (from 85:00, through the minutes
     * added: MatchEnd) every MatchEnd.FAST_POLL_MS so full time is caught soon after the whistle; before kick-off and after.
     */
    static long pollEvery(Game g, boolean nearEnd, long now) {
        if (g == null) return POLL_IDLE_MS;
        if (g.state == Game.LIVE) return nearEnd ? Math.min(POLL_LIVE_MS, com.gathin.broadcast.MatchEnd.FAST_POLL_MS) : POLL_LIVE_MS;
        return g.state == Game.PRE && g.kickoff - now < 30 * 60_000L ? POLL_SOON_MS : POLL_IDLE_MS;
    }

    /** A reading of the scores, seen at seen (main thread). */
    void took(Game g, long seen) {
        BoardClock.Reading last = readings.peekLast();
        BoardClock.Reading r = BoardClock.Reading.of(g, seen);
        if (last != null) {
            // The scores saw a kick-off (or the second half's): the card asks for OK as it happens on the screen.
            if (last.state == Game.PRE && r.state == Game.LIVE) kickoffSeen(seen, false);
            // (Not extra time's: the end of normal time is a break too now, Whistle.atBreak, and the card sets the second half.)
            else if (last.halftime && r.state == Game.LIVE && !r.halftime && periodOf(g) == 2) kickoffSeen(seen, true);
            if (last.home != r.home || last.away != r.away || last.state != r.state || last.halftime != r.halftime) changeSeen = seen;
        }
        // Kept, and for the whistle: its flip (half time, full time) as it came; the board puts the channel's wait on it.
        time.took(g, seen);
        SportsData.note(g, seen);
        game = g;
        readSinceStart = true;
    }

    private void summary() {
        summarising = true;
        Game g0 = game;
        // FotMob only while the game is on and the board or the cover shows (its clock is what the whistle stops; with
        // the board switched off it goes on underneath, so it is right when it comes back).
        boolean live = g0.state == Game.LIVE && (BoardPrefs.on(getContext()) || BoardPrefs.logoOn(getContext()));
        // Near the end, FotMob's status read sooner and the summary more often (its full time, the minutes added).
        boolean ending = live && time.nearEnd(System.currentTimeMillis());
        Context app = getContext().getApplicationContext();
        Exec.io(() -> {
            Espn.Summary s = null;
            try {
                s = Espn.summary(g0.slug, g0.id, ending ? 10_000L : 30_000L);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // read again next time
            }
            Espn.Summary got = s;
            // the kits ESPN's line-ups name for the game (Worn: an away side in its away kit), noted and kept
            boolean recoloured = Espn.wornRead(app, g0.id, got);
            long seen = System.currentTimeMillis();
            // FotMob's status while the game is on (its own times give each half's length to the second: the whistle) and
            // its flag on a VAR check; its once-a-minute read, shared with the game's page.
            BoardTime.FotMobRead fm = null;
            if (live) {
                try {
                    fm = ending ? BoardTime.readFotMob(g0, com.gathin.broadcast.MatchEnd.FAST_SUMMARY_MS) : BoardTime.readFotMob(g0);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // read again next time
                }
            }
            BoardTime.FotMobRead fotmob = fm;
            Exec.main(() -> {
                summarising = false;
                nextSummary = System.currentTimeMillis() + (ending ? com.gathin.broadcast.MatchEnd.FAST_SUMMARY_MS
                        : g0.state == Game.LIVE ? SUMMARY_MS : 120_000L);
                if (game == null || !game.id.equals(g0.id)) return;
                // the board, its pop-ups and the line-ups in the kits worn, from the next look on
                if (recoloured) Espn.wornOn(game);
                if (fotmob != null) fotmobRead(fotmob, seen);
                if (got == null) return;
                summarised(got, seen);
            });
        });
    }

    /**
     * FotMob's read for the board's game (main thread): its status for the whistle (as it came: the whistle puts the
     * channel's wait on it), and its flag on a VAR check once the picture has reached the read (FotMob runs ahead).
     */
    void fotmobRead(BoardTime.FotMobRead fm, long seen) {
        Game g = game;
        if (g == null || fm == null) return;
        long at = fm.at > 0 ? fm.at : seen;
        time.fotmob(at, g.id, fm.status);
        matchExtras.fotmob(g, fm, stamp(g, at, -1));
        boolean flag = fm.varPending;
        String id = g.id;
        if (flag || varOut.isOut(id)) pending.add(id, stamp(g, at, -1), () -> varOut.flag(id, flag));
    }

    /** The game's summary read at seen: the minutes added, the elevens, and what happened, each waiting for the picture. */
    void summarised(Espn.Summary s, long seen) {
        for (int i = 0; i < 4; i++) if (s.added[i] > 0) announced[i] = s.added[i];
        // The referee plays at least the minutes added: the whistle never has a half over on the channel's clock before them.
        if (game != null) time.added(game.id, announced);
        // The minutes added as this read had them: on the board once the picture reaches it (they give nothing else away).
        Game g0 = game;
        addedReads.add(new com.gathin.broadcast.AsSeen.Stamp(seen, phaseOf(g0), periodOf(g0), -1, -1, -1), announced.clone());
        lastEvents = new ArrayList<>(s.events);
        lastSummary = s;
        // The red cards in this read (second yellows too, less any VAR took back): on the board as their pop-up comes, at
        // the same stamp (its latest red card's minute), never before.
        if (g0 != null) reds.read(g0.id, stamp(g0, seen, com.gathin.broadcast.RedCards.latest(s.events)), s.events);
        // (shots and on target left out together where they do not add up: SideStats.coherent)
        if (!s.stats.isEmpty()) lastStats = com.gathin.broadcast.SideStats.coherent(s.stats);
        if (!s.homeLineup.isEmpty()) espnHome = new ArrayList<>(s.homeLineup);
        if (!s.awayLineup.isEmpty()) espnAway = new ArrayList<>(s.awayLineup);
        if (game != null && (!s.homeLineup.isEmpty() || !s.awayLineup.isEmpty())) prefetchFaces(game.id, espnHome, espnAway, game.homeName, game.awayName);
        homeShape = s.homeFormation == null ? "" : s.homeFormation;
        awayShape = s.awayFormation == null ? "" : s.awayFormation;
        // The match extras: this read, once the picture has reached it (its latest moment passed on the board's clock).
        if (g0 != null) matchExtras.summarised(getContext(), g0, s, new com.gathin.broadcast.AsSeen.Stamp(seen, phaseOf(g0), periodOf(g0),
                com.gathin.broadcast.AsSeen.latestMinute(s.events, 0), -1, -1));
        // The first summary after a long time away is caught up with too (its events not said again).
        boolean first = firstSummary || summaryCatchUp;
        firstSummary = false;
        summaryCatchUp = false;
        if (g0 != null) graphics.summarised(g0, s, seen, first);
        List<String[]> subs = new ArrayList<>();
        // Each substitution's count of its side's changes up to it (the quick line after it).
        java.util.Map<String[], Integer> subsUsed = new java.util.IdentityHashMap<>();
        for (int i = 0; i < s.events.size(); i++) {
            String[] e = s.events.get(i);
            if (e == null || e.length < 6 || !eventKeys.add(e[4])) continue;
            // What happened before the board came on is not said again.
            if (first) continue;
            changeSeen = seen;
            String what = e[1] == null ? "" : e[1].toLowerCase(Locale.ROOT);
            if (what.contains("substitution")) {
                String[] row = {"sub", e[0], e[3], e[2], e.length > 6 ? e[6] : "", e[5], e.length > 7 ? e[7] : ""};
                subs.add(row);
                subsUsed.put(row, com.gathin.broadcast.SideStats.countUpTo(s.events, i, 3, nz(e[3]), 1, "substitution"));
            } else if (what.contains("red card") || what.contains("yellow card")) {
                boolean red = what.contains("red card");
                // a second yellow comes as his yellow and his red at one minute: said once, as the second yellow
                if (!red && redWithIt(s.events, i)) continue;
                BoardDrop.Drop cd = cardDrop(red ? "RED CARD" : "YELLOW CARD", red ? RED : BoardPrefs.YELLOW, e);
                if (red && yellowBefore(s.events, i)) {
                    cd.mark = "second yellow";
                    cd.what = "RED CARD second yellow " + cd.line;
                }
                cd.nth = com.gathin.broadcast.SideStats.countUpTo(s.events, i, 3, nz(e[3]), 1, red ? "red card" : "yellow card");
                face(cd, e[2], e.length > 6 ? e[6] : "", clubOf(e[3]));
                pend(seen, cd, e[0]);
            }
        }
        for (List<String[]> grp : SubsPage.group(subs)) {
            int used = 0;
            for (String[] row : grp) used = Math.max(used, subsUsed.containsKey(row) ? subsUsed.get(row) : 0);
            // a club's change of the same minute read after its first is still waiting: one pop-up for them all
            if (joinSubs(grp, used)) continue;
            BoardDrop.Drop sd = subsDrop(grp);
            if (sd == null) continue;
            sd.nth = used;
            faces(sd, clubOf(grp.get(0)[2]));
            pendSubs(seen, sd, grp);
        }
        if (BoardPrefs.varExplainedOn(getContext())) {
            List<VarExplained.Seen> seenVar = VarExplained.scan(s.varLines);
            // The commentary gone on past a check read before (its next line is not VAR's): once the picture reaches this
            // read, the check out beside the board is over (VarCheck); a check new in this read comes out first.
            String check = null;
            for (VarExplained.Seen v : seenVar) if (v != null && v.about != null) check = v.key;
            if (check != null && varKeys.contains(check) && !check.equals(varMovedKey) && com.gathin.broadcast.VarCheck.movedOn(s.varLines)) {
                varMovedKey = check;
                String id = g0 == null ? null : g0.id;
                if (id != null) pending.add(id, stamp(g0, seen, -1), () -> varOn(id));
            }
            for (VarExplained.Seen v : seenVar) {
                if (v == null || !varKeys.add(v.key) || first) continue;
                BoardDrop.Drop d = varDrop(v);
                if (d != null) pend(seen, d, v.call != null ? v.call.minute : null);
            }
        }
    }

    /** Pure: whether a yellow card's player (events' i) is sent off at the same minute (his second yellow, its red). */
    static boolean redWithIt(List<String[]> events, int i) {
        String[] y = events.get(i);
        for (String[] e : events) {
            if (e == null || e == y || e.length < 4) continue;
            String w = nz(e[1]).toLowerCase(Locale.ROOT);
            if (w.contains("red card") && nz(e[2]).equals(nz(y[2])) && nz(e[3]).equals(nz(y[3])) && nz(e[0]).equals(nz(y[0]))) return true;
        }
        return false;
    }

    /** Pure: whether a red card's player (events' i) was booked before it, or at its minute (a second yellow). */
    static boolean yellowBefore(List<String[]> events, int i) {
        String[] r = events.get(i);
        for (int j = 0; j < events.size(); j++) {
            String[] e = events.get(j);
            if (e == null || j == i || e.length < 4) continue;
            String w = nz(e[1]).toLowerCase(Locale.ROOT);
            if (!w.contains("yellow card") || w.contains("red") || !nz(e[2]).equals(nz(r[2])) || !nz(e[3]).equals(nz(r[3]))) continue;
            if (j < i || nz(e[0]).equals(nz(r[0]))) return true;
        }
        return false;
    }

    /**
     * An alert the summary read at seen brought, held until the picture reaches it (AsSeen): the channel's delay since then
     * (the longest a channel runs behind while it has none of its own and its clock was not set at kick-off), and the
     * board's clock past its minute when it has one; one gone stale meanwhile is let go.
     */
    private void pend(long seen, BoardDrop.Drop d, String minute) {
        Game g = game;
        if (d == null || g == null) return;
        pending.add(g.id, stamp(g, seen, com.gathin.broadcast.AsSeen.minuteAt(minute)), () -> dropWhenFaces(d, System.currentTimeMillis()));
    }

    /** A club's substitutions waiting for the picture to reach them (pendSubs): the rows they were made from, the game's id. */
    static final class SubsWait {
        final BoardDrop.Drop drop;
        final String game;
        final long since = System.currentTimeMillis();
        List<String[]> rows;

        SubsWait(BoardDrop.Drop drop, String game, List<String[]> rows) {
            this.drop = drop;
            this.game = game;
            this.rows = rows;
        }
    }

    /** Those waiting now (each let go as it comes out): a change of theirs read later joins them (joinSubs). */
    private final List<SubsWait> subsWaiting = new ArrayList<>();

    /** A club's substitutions held until the picture reaches them (pend), kept meanwhile so a change read later joins them. */
    private void pendSubs(long seen, BoardDrop.Drop d, List<String[]> rows) {
        Game g = game;
        if (d == null || g == null) return;
        SubsWait w = new SubsWait(d, g.id, new ArrayList<>(rows));
        for (java.util.Iterator<SubsWait> it = subsWaiting.iterator(); it.hasNext(); ) if (!java.util.Objects.equals(it.next().game, g.id)) it.remove();
        subsWaiting.add(w);
        pending.add(g.id, stamp(g, seen, com.gathin.broadcast.AsSeen.minuteAt(rows.get(0)[1])), () -> {
            subsWaiting.remove(w);
            dropWhenFaces(d, System.currentTimeMillis());
        });
    }

    /**
     * A club's substitutions just read put with its own of the same minute still waiting to come out (SubsTiming.joins):
     * the double or triple change the data gave one read at a time said in one pop-up. Whether they were.
     */
    boolean joinSubs(List<String[]> grp, int used) {
        Game g = game;
        if (g == null || grp == null || grp.isEmpty()) return false;
        for (SubsWait w : subsWaiting) {
            if (!java.util.Objects.equals(w.game, g.id) || System.currentTimeMillis() - w.since > com.gathin.broadcast.SubsTiming.JOIN_MS
                    || !com.gathin.broadcast.SubsTiming.joins(grp.get(0), w.rows.get(0))) continue;
            List<String[]> all = com.gathin.broadcast.SubsTiming.joined(w.rows, grp, SubsPage.MOST);
            if (all == null) return false;
            BoardDrop.Drop now = subsDrop(all);
            if (now == null) return false;
            BoardDrop.Drop d = w.drop;
            // the photos already found kept, the new players' looked for
            SubsPage.carryFaces(d.subs, now.subs);
            d.subs = now.subs;
            d.title = now.title;
            d.line = now.line;
            d.what = now.what;
            d.nth = Math.max(d.nth, used);
            w.rows = all;
            faces(d, clubOf(all.get(0)[2]));
            return true;
        }
        return false;
    }

    /** Pure: what a read of game g at seen could give away (AsSeen): the game as the scores had it, its moment (upTo). */
    static com.gathin.broadcast.AsSeen.Stamp stamp(Game g, long seen, int upTo) {
        return new com.gathin.broadcast.AsSeen.Stamp(seen, phaseOf(g), periodOf(g), upTo, -1, -1);
    }

    /** Pure: the game's state for AsSeen (BEFORE, PLAY, BREAK, OVER). */
    static int phaseOf(Game g) {
        if (g == null) return com.gathin.broadcast.AsSeen.PLAY;
        return g.state == Game.POST ? com.gathin.broadcast.AsSeen.OVER : g.state == Game.PRE ? com.gathin.broadcast.AsSeen.BEFORE
                : g.halftime ? com.gathin.broadcast.AsSeen.BREAK : com.gathin.broadcast.AsSeen.PLAY;
    }

    /** Pure: the game's half for AsSeen: ESPN's own, else its minute's (1 when neither says). */
    static int periodOf(Game g) {
        if (g == null) return 0;
        if (g.period >= 1 && g.period <= 4) return g.period;
        int p = BoardClock.periodOfDetail(g.detail);
        return p > 0 ? p : 1;
    }

    /**
     * Pure: where the picture is for AsSeen: the reading the screen has reached (before kick-off, in play, half time, full
     * time), the board's clock in step with it (seconds; none at a break), whether that clock is the channel's own (set at
     * kick-off, or the channel's delay set for it), the channel's delay, the board's score.
     */
    static com.gathin.broadcast.AsSeen.Picture picture(BoardClock.Reading r, String clock, long now, boolean known, long waitMs) {
        com.gathin.broadcast.AsSeen.Picture p = new com.gathin.broadcast.AsSeen.Picture();
        p.now = now;
        p.known = known;
        p.lagMs = waitMs;
        if (r == null) return p;
        p.state = r.state == Game.POST ? com.gathin.broadcast.AsSeen.OVER : r.state == Game.PRE ? com.gathin.broadcast.AsSeen.BEFORE
                : r.halftime ? com.gathin.broadcast.AsSeen.BREAK : com.gathin.broadcast.AsSeen.PLAY;
        p.period = BoardClock.periodOf(clock, r.detail);
        p.secs = p.state == com.gathin.broadcast.AsSeen.PLAY ? com.gathin.broadcast.SubsTiming.clockSeconds(clock) : -1;
        p.home = r.state == Game.PRE ? 0 : r.home;
        p.away = r.state == Game.PRE ? 0 : r.away;
        return p;
    }

    /** The minutes added as they stood when the picture was where it is now (none put up until a read is reached). */
    private int[] addedNow() {
        int[] a = addedReads.pick(picture);
        return a == null ? new int[4] : a;
    }

    // ---- the alerts' words (as the launcher's) ------------------------------------------------------------------------

    private BoardDrop.Drop own(String chip, int colour) {
        BoardDrop.Drop d = new BoardDrop.Drop();
        Game g = game;
        d.gameId = g == null ? null : g.id;
        d.chip = chip;
        d.colour = colour;
        d.own = true;
        if (g != null) {
            d.homeColour = BoardBug.colour(hex(g.homeColor), hex(g.homeAlt));
            d.awayColour = BoardBug.colour(hex(g.awayColor), hex(g.awayAlt));
            d.homeCrest = crestHome;
            d.awayCrest = crestAway;
        }
        return d;
    }

    /** A card ({minute, what, player, side, key, second}): who and when, the club's colour at its far end. */
    BoardDrop.Drop cardDrop(String chip, int colour, String[] e) {
        BoardDrop.Drop d = own(chip, colour);
        d.side = "home".equals(e[3]) ? 1 : "away".equals(e[3]) ? 2 : 0;
        d.line = (nz(e[2]) + " " + nz(e[0])).trim();
        d.title = d.line;
        d.what = chip + " " + d.line;
        d.playerId = e.length > 6 ? nz(e[6]) : "";
        return d;
    }

    /** A player's picture by ESPN's id (its head and shoulders, on no background). */
    static String faceUrl(String espnId) {
        return com.gathin.broadcast.PlayerFaces.espnUrl(espnId);
    }

    /** The pictures a substitution's players need by their ids, by address (the ON players', then the OFF ones'; none for a player with no id). */
    static List<String> faceUrls(SubsPage.Subs s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String id : s.onIds) if (faceUrl(id) != null) out.add(faceUrl(id));
        for (String id : s.offIds) if (faceUrl(id) != null) out.add(faceUrl(id));
        return out;
    }

    /** Where a player's photo comes from (the whole order: his id's pictures, then the name search); replaced in the tests. */
    interface FaceSource {
        android.graphics.Bitmap get(android.content.Context c, String name, String club, String espnId);
    }

    private static final FaceSource NETWORK = (c, name, club, espnId) -> com.gathin.broadcast.PlayerFaces.photo(c, name, club, espnId, null);
    static volatile FaceSource faceSource = NETWORK;

    /** In the JVM tests (work runs at once) the network is never asked unless a test has put its own source in. */
    private static boolean noNetwork() {
        return Exec.inline && faceSource == NETWORK;
    }

    /** How long an alert waits for its pictures when it is due, before it goes without what has not come (they swap in as they do). */
    static final long FACE_WAIT_MS = 1500L;

    /** One player's photo, asked for off the main thread: set when it arrives (the alert drawn again), the alert counted waiting meanwhile. */
    private void askFace(BoardDrop.Drop d, String name, String club, String id, java.util.function.Consumer<android.graphics.Bitmap> set) {
        if ((name == null || name.isEmpty()) && (id == null || id.isEmpty())) return;
        // the photo the line-ups fetched ahead for him (LineupPhotos), there at once
        android.graphics.Bitmap ready = com.gathin.broadcast.LineupPhotos.inMemory(id, name, club);
        if (ready != null) {
            set.accept(ready);
            return;
        }
        if (noNetwork()) return;
        d.facesLeft.incrementAndGet();
        android.content.Context c = getContext().getApplicationContext();
        Exec.io(() -> {
            android.graphics.Bitmap b = null;
            try {
                b = photoOf(c, name, club, id);
            } catch (RuntimeException ignored) {
                // his initials then
            }
            android.graphics.Bitmap got = b;
            Exec.main(() -> {
                if (got != null) {
                    set.accept(got);
                    drop.invalidate();
                }
                d.facesLeft.decrementAndGet();
            });
        });
    }

    /**
     * A player's photo for a pop-up (off the main thread): the one the line-ups fetched ahead for him (LineupPhotos: the
     * same sources and lookup, kept in memory and on the disk) first, else the same sources asked now (faceSource); null
     * when none (the club's crest then).
     */
    static android.graphics.Bitmap photoOf(android.content.Context c, String name, String club, String id) {
        android.graphics.Bitmap b = com.gathin.broadcast.LineupPhotos.known(c, id, name, club);
        return b != null ? b : faceSource.get(c, name, club, id);
    }

    /** A substitution's players' photos (the one coming on, the one going off): their ids first, else their names, each as it arrives. */
    void faces(BoardDrop.Drop d, String club) {
        if (d == null || d.subs == null) return;
        SubsPage.Subs s = d.subs;
        for (int i = 0; i < s.onFull.length && i < s.onFaces.length; i++) {
            if (s.onFaces[i] != null) continue;
            int k = i;
            askFace(d, s.onFull[i], club, s.onIds[i], b -> s.onFaces[k] = b);
        }
        for (int i = 0; i < s.offFull.length && i < s.offFaces.length; i++) {
            if (s.offFaces[i] != null) continue;
            int k = i;
            askFace(d, s.offFull[i], club, s.offIds[i], b -> s.offFaces[k] = b);
        }
    }

    /** A card's or a goal's player's photo: his id first, else his name. */
    void face(BoardDrop.Drop d, String name, String id, String club) {
        if (d == null) return;
        askFace(d, name, club, id, b -> d.photo = b);
    }

    /** The club of a game's side ("home"/"away") by its name. */
    private String clubOf(String side) {
        Game g = game;
        return g == null ? "" : "home".equals(side) ? g.homeName : g.awayName;
    }

    /** An alert shown when it is due, or once its pictures have come (at most FACE_WAIT_MS after it is due): then without them. */
    private void dropWhenFaces(BoardDrop.Drop d, long since) {
        if (d.facesLeft.get() <= 0 || System.currentTimeMillis() - since >= FACE_WAIT_MS) {
            drop(d);
            return;
        }
        postDelayed(() -> dropWhenFaces(d, since), 100L);
    }

    private final java.util.HashSet<String> prefetched = new java.util.HashSet<>();

    /**
     * Both clubs' line-ups' photos fetched and kept when a match's board first appears (once for a game), so a card or a
     * substitution later has its photo at once: each player by his id, else his name, off the main thread, a few at a time.
     */
    void prefetchFaces(String gameId, List<String[]> home, List<String[]> away, String homeClub, String awayClub) {
        if (gameId == null || noNetwork() || !prefetched.add(gameId)) return;
        // Every player of both line-ups (starters and subs), several at a time at background priority (LineupPhotos), kept
        // on disk and decoded small, so the line-ups' bar has them when it comes up.
        com.gathin.broadcast.LineupsBar.Data d = OtherLineups.everyone(homeClub, home, awayClub, away);
        Game g = game;
        if (g != null && gameId.equals(g.id)) d.fotmob = OtherLineups.fotmob(g.id, g.homeName, g.awayName, g.kickoff);
        com.gathin.broadcast.LineupPhotos.fill(getContext(), d, lineupSource(), Exec.inline ? Runnable::run : null, null);
    }

    /** A goal beside the board with its scorer's photo (by his name), waiting for it a little when it is due. */
    private void goalAlert(int side, String scorer, String minute) {
        BoardDrop.Drop gd = goalDrop(side, scorer, minute);
        String club = clubOf(side == 2 ? "away" : "home");
        // for the lower third: how it went (the scores' penalty or own goal), his id, and who made it with his photo
        String[] row = goalRow(game == null ? null : game.goals, side, scorer);
        if (row != null) {
            gd.mark = row.length > 4 ? nz(row[4]) : "";
            gd.playerId = row.length > 5 ? nz(row[5]) : "";
        }
        String[] assist = com.gathin.broadcast.LowerThird.assistOf(lastEvents, scorer);
        if (assist != null && !"og".equals(gd.mark)) {
            gd.assist = assist[0];
            askFace(gd, assist[0], club, assist[1], b -> gd.assistPhoto = b);
        }
        // an own goal's scorer plays for the other club (his photo looked up there)
        face(gd, scorer, gd.playerId, "og".equals(gd.mark) ? clubOf(side == 2 ? "home" : "away") : club);
        dropWhenFaces(gd, System.currentTimeMillis());
    }

    /** Pure: the scores' row of a side's goal by its scorer (the latest of his), else null. */
    static String[] goalRow(List<String[]> goals, int side, String scorer) {
        if (goals == null || scorer == null || scorer.isEmpty()) return null;
        String want = side == 2 ? "away" : "home";
        String[] found = null;
        for (String[] g : goals) if (g != null && g.length > 3 && want.equals(g[3]) && scorer.equals(g[1])) found = g;
        return found;
    }

    /** One club's substitutions at once ({type, minute, side, on, on id, off, off id}): OFF, then ON. */
    BoardDrop.Drop subsDrop(List<String[]> group) {
        if (group == null || group.isEmpty()) return null;
        BoardDrop.Drop d = own("SUBSTITUTION", SUB);
        String side = group.get(0)[2];
        d.side = "home".equals(side) ? 1 : "away".equals(side) ? 2 : 0;
        d.subs = SubsPage.of(group);
        d.subs.colour = d.side == 2 ? d.awayColour : d.homeColour;
        d.title = String.join(", ", d.subs.on);
        d.line = d.subs.minute;
        d.what = "SUBSTITUTION " + d.title;
        return d;
    }

    /** VAR explained: a check under way (out until its decision), or a decision with its why on the page after. */
    BoardDrop.Drop varDrop(VarExplained.Seen v) {
        BoardDrop.Drop d = own("VAR", VarExplained.CYAN);
        if (v.call != null) {
            String why = VarExplained.whyOf(v.call, 0).text;
            String head = VarExplained.outcome(v.call), line = VarExplained.callLine(v.call.onField);
            d.title = head;
            d.line = line;
            d.pages = why == null || why.isEmpty() ? new String[][]{{head, line}} : new String[][]{{head, line}, {"Why", why}};
            d.what = "VAR " + head;
            return d;
        }
        if (v.about == null || v.about.length < 3) return null;
        d.varCheck = true;
        d.title = VarExplained.checkTitle(v.about[0]);
        d.line = VarExplained.checkLine(v.about[1], v.about[2]);
        d.what = "VAR " + d.title;
        return d;
    }

    /** A goal beside the board (the pop-up after it switched off, or it didn't come): the scorer and the minute. */
    BoardDrop.Drop goalDrop(int side, String scorer, String minute) {
        BoardDrop.Drop d = own("GOAL", GOAL);
        d.side = side;
        d.line = (nz(scorer) + " " + nz(minute)).trim();
        d.title = d.line.isEmpty() ? "GOAL" : d.line;
        d.key = game == null ? null : game.id + "|" + shownScore;
        d.what = "GOAL " + d.line;
        d.alone = aloneScore(shownScore, game);
        return d;
    }

    /**
     * Pure: the score a goal or full time of the board's game says standing on its own (a pop-up on screen): "2–1" from
     * the score shown, else the game's (null: none known).
     */
    static String aloneScore(String shown, Game g) {
        int[] sc = com.gathin.broadcast.LowerThird.scoreOf(shown);
        if (sc[0] < 0 && g != null) {
            sc[0] = g.homeScore;
            sc[1] = g.awayScore;
        }
        return sc[0] < 0 || sc[1] < 0 ? null : sc[0] + "\u2013" + sc[1];
    }

    /** The kick-off, half time, the second half or full time beside the board (the pop-ups switched off for the first). */
    BoardDrop.Drop momentDrop(String chip, String score) {
        BoardDrop.Drop d = own(chip, BoardDrop.PLAIN);
        Game g = game;
        String home = g == null ? "" : full(g.homeName, g.home), away = g == null ? "" : full(g.awayName, g.away);
        d.title = score == null ? home + " v " + away : home + " " + score + " " + away;
        d.what = chip + " " + d.title;
        if ("FULL TIME".equals(chip) && score != null) d.alone = aloneScore(score, g);
        return d;
    }

    /**
     * The minutes added (an ADDED TIME alert, its +N counting up), in added time's one red as the board paints it: its tab's
     * (AddedTime.RED, or one of My scoreboards' own), so the board and what comes out of it are the same red.
     */
    BoardDrop.Drop addedDrop(int n) {
        if (n <= 0) return null;
        BoardDrop.Drop d = own("ADDED TIME", bug.addedRed());
        d.addedMins = n;
        d.title = "+" + n + (n == 1 ? " minute" : " minutes");
        d.what = "ADDED TIME " + d.title;
        return d;
    }

    /** Both starting elevens beside the board (ESPN's, when FotMob has no line-ups for the pages yet); null without. */
    BoardDrop.Drop lineupsDrop() {
        Game g = game;
        if (g == null || starters(espnHome) < 11 || starters(espnAway) < 11) return null;
        BoardDrop.Drop d = own("LINE-UPS", BoardDrop.PLAIN);
        d.own = false;
        d.lineups = true;
        String home = full(g.homeName, g.home), away = full(g.awayName, g.away);
        d.title = home + " v " + away + (g.kickoff > 0 ? " · " + hhmm(g.kickoff) : "");
        d.line = eleven(espnHome, home, homeShape);
        d.line2 = eleven(espnAway, away, awayShape);
        d.what = "line-ups " + d.title;
        return d;
    }

    private static int starters(List<String[]> side) {
        int n = 0;
        for (String[] p : side) if (p != null && p.length > Espn.P_STARTER && "1".equals(p[Espn.P_STARTER])) n++;
        return n;
    }

    /** Pure: a club's eleven as the line-ups beside the board say it: "Arsenal (4-3-3): Raya, White, Saliba…". */
    static String eleven(List<String[]> side, String club, String shape) {
        StringBuilder b = new StringBuilder();
        for (String[] p : side) {
            if (p == null || p.length <= Espn.P_SHORT || !"1".equals(p[Espn.P_STARTER])) continue;
            String n = p[Espn.P_SHORT] != null && !p[Espn.P_SHORT].isEmpty() ? p[Espn.P_SHORT] : nz(p[Espn.P_NAME]);
            if (n.isEmpty()) continue;
            if (b.length() > 0) b.append(", ");
            b.append(n);
        }
        return club + (shape == null || shape.isEmpty() ? "" : " (" + shape + ")") + ": " + b;
    }

    // ---- the board as the screen shows it ---------------------------------------------------------------------------------

    /** Pure: an ESPN colour ("ffff00", "#ff0000") as ARGB; 0 when there is none. */
    static int hex(String hex) {
        if (hex == null) return 0;
        String s = hex.trim().replace("#", "");
        if (s.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static BoardBug.Look base(Game g) {
        BoardBug.Look l = new BoardBug.Look();
        l.home = BoardClock.code(g.home, g.homeName);
        l.away = BoardClock.code(g.away, g.awayName);
        l.tag = BoardClock.tag(g.leagueName);
        int hc = hex(g.homeColor), ha = hex(g.homeAlt), ac = hex(g.awayColor), aa = hex(g.awayAlt);
        l.homeColour = BoardBug.colour(hc, ha);
        l.awayColour = BoardBug.colour(ac, aa);
        l.homeOwn = BoardBug.onWhite(hc, ha);
        l.awayOwn = BoardBug.onWhite(ac, aa);
        l.homeBody = hc;
        l.homeAlt = ha;
        l.awayBody = ac;
        l.awayAlt = aa;
        return l;
    }

    /** Pure: the board for game g as reading r shows it (its running clock is set after, as the screen has it). */
    static BoardBug.Look look(Game g, BoardClock.Reading r) {
        BoardBug.Look l = base(g);
        l.score = r.home + "–" + r.away;
        if (r.state == Game.POST) {
            l.clock = "FT";
        } else if (r.halftime) {
            l.clock = "HT";
        } else {
            l.live = true;
            l.clock = r.detail;
        }
        return l;
    }

    /** Pure: the board before kick-off: the clubs, "v", and the kick-off's time on its clock. */
    static BoardBug.Look preLook(Game g) {
        BoardBug.Look l = base(g);
        l.score = "v";
        l.clock = g.kickoff > 0 ? hhmm(g.kickoff) : "";
        return l;
    }

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private static String hhmm(long t) {
        return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(HH_MM);
    }

    /** The wait for the channel playing, in ms. */
    private long waitMs() {
        return InStep.delayMs(getContext(), chKey);
    }

    private void show(long now, boolean playing) {
        Context c = getContext();
        Game g = game;
        // Not until this channel's game is read below as the picture has it.
        matchOnPicture = false;
        // Only over plain full-screen playback: covered, all of it away at once (BoardGate); the game is still followed.
        boolean clear = gate(now);
        // The menu's two switches, as the launcher's over TiviMate: Scoreboard off (boardShown), the cover alone (as its
        // own switch says), nothing popping up, the game still followed underneath so it is right when it comes back.
        boolean only = !BoardPrefs.on(c);
        // Up by hand with no game: the logo's cover alone, over the channel.
        if (g == null && playing && BoardPrefs.handOn(c) && BoardPrefs.NO_GAME.equals(BoardPrefs.handGame(c))) {
            breakSeen = null;
            wantBase = false;
            matchExtras.x.tick(null);
            if (moving == 0) {
                boardUp(false, "up by hand with no game");
                logoUp(BoardPrefs.logoOn(c));
            }
            return;
        }
        if (g == null || !playing) {
            breakSeen = null;
            wantBase = false;
            matchExtras.x.tick(null);
            if (moving == 0) {
                boardUp(false, g == null ? "no game on this channel" : "the channel is not playing (state " + tv.live.state() + ")");
                logoUp(false);
            }
            return;
        }
        long screenNow = now - waitMs();
        // The reading the screen has reached, with half time or full time as soon as the whistle reaches the picture
        // (BoardTime: Whistle, as the launcher's board), never before the half's end; and the clock while the half runs.
        BoardTime.Shown at = time.at(g.id, now, waitMs());
        BoardClock.Reading r = at.r;
        matchOnPicture = matchOn(r);
        if (r != null && r.halftime) {
            if (htSince < 0) htSince = now;
        } else {
            htSince = -1;
        }
        // Full time counts towards the board going only once the scores have it too (or one source alone has said so
        // for a long while): FotMob ahead of ESPN, or a read gone wrong, never takes it off in play (BoardKeep).
        if (r != null && r.state == Game.POST) {
            if (ftSaid < 0) ftSaid = now;
            if (ftSince < 0 && BoardKeep.ftCounts(r, readings.peekLast(), now - ftSaid)) ftSince = now;
        } else {
            ftSaid = -1;
            ftSince = -1;
        }
        // The break intros' windows (BreakIntros): the game as the picture has it, half time shown, full time confirmed.
        breakSeen = new com.gathin.homefieldtv.breaks.BreakWindows.Seen(g.id, g.slug, boardComp(g), g.kickoff,
                r == null ? com.gathin.homefieldtv.breaks.BreakWindows.UNREAD : r.state, r != null && r.halftime, ftSince);
        int phase = BoardClock.phase(r, g.kickoff, now, htSince < 0 ? -1 : now - htSince, ftSince < 0 ? -1 : now - ftSince,
                dropping || drop.isOut() || statsRun.view.isOut());
        if (phase == BoardClock.AWAY && r != null && r.state == Game.POST) {
            // Its day done: the board lets the game go (another may come on the channel).
            wantBase = false;
            boardUp(false, "full time (confirmed), its grace over: game " + g.id + " let go");
            logoUp(false);
            letGo();
            nextFind = now + REFIND_MS;
            return;
        }
        // What the board's own reasons want, worked out before anything else this second can go wrong (keepBoard).
        wantBase = clear && !only && (phase == BoardClock.PRE || phase == BoardClock.UP);
        BoardBug.Look l = r == null || r.state == Game.PRE ? preLook(g) : look(g, r);
        // The clock: counted from the kick-off on the screen (OK at the card), the channel's own; else the scores', counting
        // on through the minutes added too, never stopping or stepping back by a little (BoardTime).
        if (l.live && r != null && at.secs >= 0) l.clock = BoardClock.clockWords(at.secs);
        // Where the picture is (its clock the channel's own once set at kick-off, or the channel's delay set for it): what
        // waits for it (the minutes added, the summary's alerts) comes once it has reached it, never as the scores have it.
        picture = picture(r, l.clock, now, time.anchor != null || InStep.own(c, chKey), waitMs());
        BoardClock.Reading latest = readings.peekLast();
        if (latest != null && latest.state != Game.PRE) {
            picture.scoresHome = latest.home;
            picture.scoresAway = latest.away;
        }
        // Each side's red cards beside its name, as far as the picture has shown them (RedCards).
        int[] sentOff = reds.now(g.id, picture, now, null);
        l.homeReds = sentOff[0];
        l.awayReds = sentOff[1];
        if (l.live && r != null) {
            // The minutes added as the scores had them when the picture was where it is now, in the board's tab (AddedTime:
            // the same for every look; no panel stands out here, so the tab keeps them).
            l.added = com.gathin.broadcast.AddedTime.boardAdded(BoardClock.addedWords(l.clock, r.detail, addedNow()), false);
            l.stoppage = BoardClock.inAddedTime(l.clock, r.detail);
            // In extra time the kit boards' clock goes amber and says which half (TwoLegs), as the picture's clock has it.
            l.et = com.gathin.broadcast.TwoLegs.etWords(BoardClock.periodOf(l.clock, r.detail), com.gathin.broadcast.Spotlight.minute(l.clock), true);
            if (!l.added.isEmpty()) addedOut(BoardClock.periodOf(l.clock, r.detail), l.added);
        }
        String preMode = BoardPrefs.preKick(c);
        // What this second brings (the moments, the alerts, a goal): an error in any of it is noted and the board's own up
        // or away below still decided, never left as the last pop-up had it.
        try {
            // Followed with the board off too (nothing popped up then), so nothing stale pops up when it is on again.
            moments(r, screenNow, now, l.score, !only);
            pending.release(g.id, picture);
            if (r != null && r.state != Game.PRE) {
                String was = shownScore;
                // Taken as shown first: a goal whose moment goes wrong is not played again each second.
                shownScore = l.score;
                if (was != null && !was.equals(l.score)) {
                    // The score changed on the board (a goal, or one ruled out): a VAR check out is over (VarCheck).
                    varOn(g.id);
                    int side = BoardClock.goalSide(was, l.score);
                    if (side > 0 && !staleSinceStop(now) && !only) goalNow(side, l.score, r, now);
                }
            }
            bug.style(BoardPrefs.style(c));
            // Before kick-off: the countdown in the clock's place as the picture goes (BoardPreKick), only its words each second
            bug.set(preKick.dress(g, l, preMode, now, screenNow, r != null && r.state != Game.PRE,
                    latest != null && latest.state != Game.PRE));
            preKick.facts(c, g, lastSummary, preMode, now);
        } catch (RuntimeException e) {
            Exec.trouble(e);
            noteError("its moments", e);
        }
        boolean popupOn = popup != null && !popup.isOver();
        boolean strap = popupOn && "strap".equals(popupKind);
        boolean moment = popupOn && Moments.boardMoment(popupKind), lineupsOn = popupOn && !moment && !strap;
        // Away already, the board waits only for the goal's pop-up being made now, not for the whole wait for play.
        boolean awayForPopup = Moments.boardAwayForPopup(moment, restartDue(), !up);
        // The strap draws the board itself as it folds into it: the board away at once from the strap's first frame.
        boolean strapOver = strap && popup.started();
        // A goal's pop-up, or a page handing back: it moves the board itself (away as it opens, back on its path at the end).
        boolean goalOn = goalOn(), handing = goalOn || pageBack != null;
        if (strapOver && moving != 1 && !handing) boardAway("the strap pop-up draws it");
        boolean want = moving == 1 || (phase == BoardClock.PRE || phase == BoardClock.UP) && !awayForPopup && !lineupsOn && !strapOver;
        if (awayForPopup) swishBack = true;
        layoutAll();
        String why = !clear ? "covered" : only && moving != 1 ? "Scoreboard switched off in the menu"
                : strapOver ? "the strap pop-up draws it" : lineupsOn ? "line-ups over the picture"
                : awayForPopup ? "a moment's pop-up" : phase == BoardClock.REST ? (r != null && r.halftime ? "half time (back for the second half)" : "full time shown")
                : phase == BoardClock.AWAY ? (r == null ? "no reading of the game yet" : "before kick-off, not soon") : "";
        if (!handing) {
            boardUp(want && clear && (!only || moving == 1), want && clear && (!only || moving == 1)
                    ? "game " + g.id + (r == null || r.state == Game.PRE ? " before kick-off" : r.state == Game.POST ? " FT" : r.halftime ? " HT" : " live") : why);
        }
        preKick.place(bug, boardRect, boardH, getWidth(), getHeight(), up && !bug.closing() && moving == 0 && !popupOn && !handing,
                preMode, now);
        // Player in focus, cards and bans, the aggregate bar: only while nothing of the board's own is out (BoardExtras)
        matchExtras.game(c, g, bug);
        matchExtras.tick(c, now, picture, l, r, g, bug, boardRect, boardH, getWidth(), getHeight(), up && bug.getVisibility() == VISIBLE,
                extrasBusy(popupOn, handing), BoardPrefs.notifyPlace(c, boardAtTop()), lastSummary);
        // Away for a moment only (the board's own reasons want it): looked after until it is back (keepBoard).
        boolean goalAway = goalOn && !goalPop.handingBack();
        if (wantBase && moving == 0 && (awayForPopup || lineupsOn || strapOver || goalAway) && momentAwayAt < 0) momentAwayAt = SystemClock.uptimeMillis();
        // The logo's look on this channel (its own, else the general one; Leave the channel's own: no cover on it).
        logo.look = BoardPrefs.logoLookHere(c, chKey);
        boolean leave = BoardPrefs.LEAVE.equals(logo.look);
        logoUp(clear && (moving == 2 || phase != BoardClock.AWAY && BoardPrefs.logoOn(c) && !leave));
        logo.live = l.live;
        logoParts(logo.parts);
        // Drawn again only when something it shows changed (its look, LIVE, the tag, the competition's logo...): still,
        // it costs the TV nothing, and the board's clock each second is drawn alone (the family's TCL drew both, and
        // the strip between them, every second).
        String drawn = logoKey();
        if (!drawn.equals(logoDrawn)) {
            logoDrawn = drawn;
            logo.invalidate();
        }
        // The kits' sway (Full) only while something is happening on the board.
        bug.lively(popupOn || drop.isOut() || dropping);
        statsTick(now);
        extrasTick(now);
        guard(now);
    }

    /** Whether anything of the board's own is out or moving: the match extras wait (and what of theirs is out goes). */
    private boolean extrasBusy(boolean popupOn, boolean handing) {
        return popupOn || handing || popupShowing() || dropping || drop.isOut() || !drops.isEmpty() || statsRun.view.isOut()
                || moving != 0 || bug.closing() || menu.open || editor.open || centreOpen() || preKick.strip.getVisibility() == VISIBLE;
    }

    /** A player's photo for the match extras (off the main thread, handed back on it); none in the JVM tests. */
    private void extrasFace(String name, String club, String id, java.util.function.Consumer<android.graphics.Bitmap> got) {
        if ((name == null || name.isEmpty()) && (id == null || id.isEmpty())) return;
        android.graphics.Bitmap ready = com.gathin.broadcast.LineupPhotos.inMemory(id, name, club);
        if (ready != null) {
            got.accept(ready);
            return;
        }
        if (noNetwork()) return;
        android.content.Context c = getContext().getApplicationContext();
        Exec.io(() -> {
            android.graphics.Bitmap b = null;
            try {
                b = photoOf(c, name, club, id);
            } catch (RuntimeException ignored) {
                // the silhouette then
            }
            android.graphics.Bitmap photo = b;
            if (photo != null) Exec.main(() -> got.accept(photo));
        });
    }

    /** What the cover was last drawn with (logoKey). */
    private String logoDrawn = "";

    /** What the cover shows now, in a few words: when it changes, the cover is drawn again. */
    private String logoKey() {
        com.gathin.broadcast.CoverLooks.Parts p = logo.parts;
        return logo.look + '|' + logo.live + '|' + logo.ringed + '|' + p.tag + '|' + p.liveBar + '|' + p.compOn + '|'
                + System.identityHashCode(p.comp) + '|' + p.compName + '|' + p.nameOnly + '|' + p.ground + '|' + p.what + '|'
                + p.style + '|' + p.sub + '|' + p.marks + '|' + System.identityHashCode(bug.stripLook()) + '|'
                + (ch == null ? "" : ch.key + '|' + ChannelEdits.name(ch));
    }

    /**
     * Event's extras each second while its cover is up (LogoExtras, as the launcher's over TiviMate): Up next from this
     * app's guide, the prayer pill and the clock's weather from the launcher; still while nothing of the board's moments
     * is out and it is not being moved; kept clear of the board.
     */
    private void extrasTick(long now) {
        Context c = getContext();
        boolean shown = logo.getVisibility() == VISIBLE;
        if (!shown) {
            logo.clock(false, null, null, "");
            return;
        }
        LogoHere.channelKey = chKey;
        if (logo.event()) LogoHere.refresh(c);
        boolean still = !popupShowing() && moving == 0 && !menu.open && !editor.open;
        float[] board = bug.getVisibility() == VISIBLE
                ? new float[]{boardRect.left, boardRect.top, boardRect.right, boardRect.bottom} : null;
        com.gathin.broadcast.LogoExtras.tick(c, LogoHere.SOURCE, logo, logo.event(), still, board);
    }

    /**
     * The minutes added out beside the board once a half (extra time's too), as soon as the picture has them (their tab
     * beside it after), as on the launcher and the phone.
     */
    private void addedOut(int period, String added) {
        if (period < 1 || period > 4 || (addedOutFor & (1 << period)) != 0) return;
        addedOutFor |= 1 << period;
        try {
            drop(addedDrop(Integer.parseInt(added.replace("+", "").trim())));
        } catch (NumberFormatException ignored) {
            // no minutes in it
        }
    }

    /**
     * The moments as the picture reaches them: the kick-off, half time, the second half, full time (the board's own, as
     * BoardTime has the whistle on the picture: its pop-up once, then the board goes as it does after it); the line-ups.
     * Followed always; popped up (or out beside the board) only when pop (the board shown).
     */
    private void moments(BoardClock.Reading r, long screenNow, long now, String score, boolean pop) {
        Game g = game;
        if (g == null) return;
        Context c = getContext();
        String was = phaseWas;
        String ph = r == null ? (g.state == Game.PRE ? "pre" : "")
                : Moments.phase(false, r.state, r.halftime, was, BoardClock.periodOfDetail(r.detail));
        if (!ph.isEmpty()) phaseWas = ph;
        String kind = was == null || ph.isEmpty() ? null : Moments.moment(was, ph);
        // Seen only now after the live screen was away too long (BoardGate): not popped up stale.
        boolean stale = staleSinceStop(now) || !pop;
        // The full-time graphics: the standings noted while the game is on (the table then knows whether ESPN has the result
        // in it), and the run due as full time reaches the picture, the scoreboard on or off (never one seen only now, stale).
        if (!ph.isEmpty() && !"ft".equals(ph)) com.gathin.broadcast.FullTimeFeed.watch(g.id, g.slug, g.homeId, g.awayId);
        if (com.gathin.broadcast.FullTime.due(kind, !staleSinceStop(now))) fullTimeDue(g, r == null ? new int[]{g.homeScore, g.awayScore} : new int[]{r.home, r.away}, now);
        // the family's predictions: the result as the picture shows it, their leaderboard once the rest has gone (BoardPicks)
        if (com.gathin.broadcast.FullTime.due(kind, !staleSinceStop(now))) picks.fullTime(g, r == null ? new int[]{g.homeScore, g.awayScore} : new int[]{r.home, r.away}, now);
        if (com.gathin.broadcast.FullTime.due(kind, !staleSinceStop(now))) stories.fullTime(g, now);
        if (!stale) {
            if (kind != null) lastChange = now;
            String[] out = momentOut(was, ph, kind, BoardPrefs.popupOn(c));
            // The match card at half time and at full time says the moment, then its stats: the board's own left out.
            String mc = matchCardWanted() ? com.gathin.broadcast.MatchCard.at(was, ph) : null;
            if (mc != null) {
                out = com.gathin.broadcast.MatchCard.replace(out, mc);
                matchCard(mc, g, r == null ? new int[]{g.homeScore, g.awayScore} : new int[]{r.home, r.away}, now);
            }
            if (out[0] != null) popup(out[0], "kickoff".equals(kind) || r == null ? null : new int[]{r.home, r.away}, null, null);
            if (out[1] != null) {
                BoardDrop.Drop md = momentDrop(out[1], "KICK-OFF".equals(out[1]) ? null : score);
                // full time's lower third: its scorers' photos asked for (most kept from the line-ups), waited for a little
                if ("FULL TIME".equals(out[1]) && popsOnScreen()) {
                    scorerFaces(md, g);
                    dropWhenFaces(md, System.currentTimeMillis());
                } else {
                    drop(md);
                }
            }
        }
        // The football graphics: the build-up's in their windows before kick-off; the expected goals as half time and full
        // time reach the picture (never one seen only now, stale).
        if ("pre".equals(ph) && g.kickoff > 0) graphics.before(g, g.kickoff - screenNow, pop && !staleSinceStop(now));
        if (!stale && was != null && !was.equals(ph) && ("ht".equals(ph) || "ft".equals(ph))) graphics.whistle(g, "ft".equals(ph));
        // The match card before kick-off, once, as the board is up in the last minutes before it on the picture.
        if (pop && "pre".equals(ph) && g.kickoff > 0 && matchCardWanted() && com.gathin.broadcast.MatchCard.preDue(g.kickoff - screenNow)) {
            matchCard(com.gathin.broadcast.MatchCard.PRE, g, null, now);
        }
        // The line-ups as the launcher's: once, in the last fifteen minutes before kick-off on the picture, for the games
        // it gives them to (LineupsDue), only with the board up.
        if (pop && "pre".equals(ph) && g.kickoff > 0 && BoardPrefs.lineupsOn(c) && com.gathin.broadcast.LineupsDue.due(g.kickoff - screenNow)
                && com.gathin.broadcast.LineupsDue.game(g.league, g.slug, g.homeId, g.awayId)) {
            lineups(false);
        }
        // Their photos fetched ahead as the launcher's are, once the line-ups are out (from about eighty minutes before
        // kick-off), a lookup at a time (LineupSources.prefetch), so they are all there when the line-ups come.
        if ("pre".equals(ph) && g.kickoff > 0 && !lineupsFetched.contains(g.id) && BoardPrefs.lineupsOn(c) && BoardPrefs.on(c) && !noNetwork()
                && com.gathin.broadcast.LineupSources.prefetchDue(g.kickoff - System.currentTimeMillis())
                && com.gathin.broadcast.LineupsDue.game(g.league, g.slug, g.homeId, g.awayId) && starters(espnHome) >= 11 && starters(espnAway) >= 11) {
            com.gathin.broadcast.LineupsBar.Data d = OtherLineups.data(full(g.homeName, g.home), homeShape, espnHome, null, null,
                    full(g.awayName, g.away), awayShape, espnAway, null, null, "", null);
            lineupsFetched.add(g.id);
            com.gathin.broadcast.LineupSources.prefetch(c, g.id, com.gathin.broadcast.LineupSources.jobs(d, g.slug, g.homeId, g.awayId), com.gathin.broadcast.LineupSources.DISK);
        }
    }

    /**
     * Pure: what a change of phase on the picture (was to now; kind the pop-up it brings: Moments.moment) puts up: the
     * moment's pop-up when they are on (popups), else its alert beside the board; half time's alert, and full time's unless
     * its pop-up says it. {the pop-up's kind or null, the alert's chip or null}.
     */
    static String[] momentOut(String was, String now, String kind, boolean popups) {
        String pop = kind != null && popups ? kind : null, chip = null;
        if (kind != null && !popups) chip = "kickoff".equals(kind) ? "KICK-OFF" : "second".equals(kind) ? "SECOND HALF" : null;
        if (was != null && !was.equals(now)) {
            if ("ht".equals(now)) chip = "HALF TIME";
            else if ("ft".equals(now) && pop == null) chip = "FULL TIME";
        }
        return new String[]{pop, chip};
    }

    // ---- the full-time table and stats: lower thirds from the bottom of the picture, the scoreboard on or off ------------------

    /** The run due for a game: its clubs as they were at the whistle, the final score, the page's settings once made. */
    private static final class FtDue {
        Game g;
        com.gathin.broadcast.BroadcastData.Match m;
        int[] score;
        long at;
        boolean making;
        org.json.JSONObject cfg;
        boolean failed;
    }

    /** Whether the family wants them: their switch in the board's menu, and the launcher's full-time switch where it gave one. */
    private boolean fullTimeWanted() {
        return com.gathin.broadcast.FullTime.wanted(BoardPrefs.fullTimeOn(getContext()), AlertSwitches.switches());
    }

    /** Full time reached the picture: the table and stats made ready now, shown once the picture is clear and the pop-up has gone. */
    private void fullTimeDue(Game g, int[] score, long now) {
        if (ftDue != null || ftView != null || !fullTimeWanted()) return;
        FtDue d = new FtDue();
        d.g = g;
        d.m = match(g);
        d.score = score;
        d.at = now;
        d.making = true;
        ftDue = d;
        // The launcher's own full time and table for this game are let go while these are due or up (BoardInbox).
        BoardInbox.hold(g.id);
        // dressed as the scoreboard look chosen now (a family board in use: its base look)
        com.gathin.broadcast.BoardSpec inUse = shownCustom;
        String ftLook = inUse != null ? inUse.base.name() : BoardPrefs.style(getContext()).name();
        boolean ftSound = BoardPrefs.swishOn(getContext());
        Exec.io(() -> {
            org.json.JSONObject cfg = null;
            try {
                cfg = com.gathin.broadcast.FullTimeFeed.build(d.m, d.g.id, d.score, FotMob.detailsFor(d.g), ftLook, ftSound);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            org.json.JSONObject got = cfg;
            Exec.main(() -> {
                d.making = false;
                d.cfg = got;
                d.failed = got == null;
            });
        });
    }

    /** Each second: a run made ready goes up when the picture is plain and clear and no pop-up is on; let go when stale or unwanted. */
    private void fullTimeStep(long now) {
        FtDue d = ftDue;
        if (d == null || ftView != null) return;
        if (d.failed || !com.gathin.broadcast.FullTime.fresh(d.at, now) || !fullTimeWanted()) {
            endFullTime();
            BoardInbox.hold(null);
            return;
        }
        if (d.making || d.cfg == null || !started || !clear() || popupShowing() || stories.holdsFullTime(d.g.id)) return;
        ftDue = null;
        // at the family's pop-up place, a little smaller, as the other big panels
        try {
            com.gathin.broadcast.FullTime.box(d.cfg, BoardPrefs.notifyPlace(getContext(), boardAtTop()), getWidth(), getHeight(),
                    boardRect.left, boardRect.top, boardRect.width(), boardRect.height());
        } catch (org.json.JSONException ignored) {
            // the lower third's left, as always
        }
        ftView = BroadcastView.page(getContext(), "fulltime", d.cfg, this::fullTimeGone);
        addView(ftView, indexOfChild(card), new LayoutParams(-1, -1));
    }

    /** Anything else on the picture, or the remote busy: the predictions' card waits for it (or goes as it comes). */
    private boolean picksBusy() {
        return !started || covered || !clear() || popupShowing() || restartWaiting() || ftDue != null || ftView != null || dropping
                || drop.isOut() || !drops.isEmpty() || lineupsOut() || statsRun.view.isOut() || menu.open || editor.open
                || centreOpen() || moving != 0 || picks.panel.open || card.getVisibility() == VISIBLE;
    }

    private void fullTimeGone(BroadcastView v) {
        if (v != ftView) return;
        endFullTime();
        pageGone();
    }

    /** The run over, let go or covered: the view away, nothing due, and the launcher's alerts for the game as before (a little later). */
    private void endFullTime() {
        BroadcastView v = ftView;
        ftView = null;
        ftDue = null;
        if (v != null) {
            v.stop();
            removeView(v);
        }
        // The launcher's own may arrive a moment after: held a little longer.
        final String was = BoardInbox.holding();
        if (was != null) h.postDelayed(() -> { if (ftDue == null && ftView == null) BoardInbox.hold(null); }, 20_000L);
    }

    /** A goal on the screen: its moment on the board, its sound, and what it brings (the pop-up after it, or its scorer). */
    private void goalNow(int side, String score, BoardClock.Reading r, long now) {
        Context c = getContext();
        lastChange = now;
        if (up) {
            // drawn as the family chose (GoalLooks), the clubs' own animations found by ESPN's ids
            bug.goalLook(BoardPrefs.goalLook(c));
            if (game != null) bug.teams(game.homeId, game.awayId);
            bug.goal(side);
            Sfx.goal(c, BoardPrefs.goalSound(c));
            // my team's goal: its celebration at the board's edge (BoardTicker)
            ticker.goal(side);
        }
        String[] goal = nthGoal(game == null ? null : game.goals, side, score);
        String scorer = Moments.scorer(goal), minute = goal == null || goal.length < 3 ? "" : BroadcastData.minute(goal[2]);
        statsGoal(goal, side, now);
        if (!staleSinceStop(now)) stories.goal(game, goal, side, now);
        if (!staleSinceStop(now) && game != null) graphics.goal(game, goal, side);
        if (BoardPrefs.popupOn(c) && game != null) {
            // what its pop-up shows: the side, the scorer (his photo fetched now, kept for when it comes), the sound ready
            GoalInfo gi = new GoalInfo();
            gi.game = game.id;
            gi.side = side;
            gi.name = goal == null || goal.length < 2 || goal[1] == null ? "" : goal[1];
            gi.minute = minute;
            gi.mark = goal != null && goal.length > 4 && goal[4] != null ? goal[4] : "";
            gi.athlete = goal != null && goal.length > 5 && goal[5] != null ? goal[5] : "";
            goalInfo = gi;
            String id = gi.athlete;
            if (!id.isEmpty() && !Exec.inline) Exec.io(() -> {
                try {
                    com.gathin.broadcast.LineupsBar.headshot(c, id);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // the crest then
                }
            });
            try {
                Sfx.warm(c, goalSound(c, game));
            } catch (RuntimeException e) {
                Exec.trouble(e);
            }
            restartLater(side, new int[]{r.home, r.away}, Moments.popupScorer(goal), scorer, minute);
        } else {
            goalAlert(side, scorer, goal == null || goal.length < 3 ? "" : nz(goal[2]));
        }
    }

    /** Pure: the goal a new score brings for a side (its n-th, n the side's goals now), else its latest; null for none. */
    static String[] nthGoal(List<String[]> goals, int side, String score) {
        if (goals == null) return null;
        String want = side == 1 ? "home" : "away";
        int n = 0;
        try {
            String[] p = score.split("–");
            n = Integer.parseInt(p[side == 1 ? 0 : 1].trim());
        } catch (RuntimeException ignored) {
            // the latest, then
        }
        int k = 0;
        for (String[] g : goals) {
            if (g == null || g.length < 4 || !want.equals(g[3])) continue;
            if (++k == n) return g;
        }
        return Moments.lastGoal(goals, side);
    }

    /**
     * The pop-up after a goal, once play starts again (Moments: forty seconds after the goal reached the picture): the score,
     * then its scorer as the pop-up names them (popScorer); the alert beside the board (scorer) when it does not come.
     */
    private void restartLater(int side, int[] score, String popScorer, String scorer, String minute) {
        long at = SystemClock.uptimeMillis();
        restartUntil = at + Moments.RESTART_WAIT_MS;
        String id = game.id;
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!started || game == null || !id.equals(game.id)) {
                    restartUntil = 0;
                    return;
                }
                int go = Moments.restartNow(SystemClock.uptimeMillis() - at, false, LivePlay.BLIND);
                if (go == 0) {
                    h.postDelayed(this, 1_000L);
                    return;
                }
                restartUntil = go > 0 ? SystemClock.uptimeMillis() + 3_000L : 0;
                restartDueUntil = restartUntil;
                if (go > 0) popup("restart", score, popScorer, minute);
                // Held back while the picture is covered: the pop-up comes then (or not at all), not an alert as well.
                if (go < 0 || popup == null && !popupMaking && goalPop == null && !goalMaking && held == null && !plateOn() && !plateMaking) {
                    goalAlert(side, scorer, minute);
                }
            }
        }, LivePlay.FIRST_MS);
    }

    private boolean restartWaiting() {
        return SystemClock.uptimeMillis() < restartUntil;
    }

    /** The goal's pop-up due now: its making begun these few seconds (restartDueUntil). */
    private boolean restartDue() {
        return SystemClock.uptimeMillis() < restartDueUntil;
    }

    // ---- the pop-ups and the line-ups (the shared broadcast pages) ----------------------------------------------------

    static BroadcastData.Match match(Game g) {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = full(g.homeFull, g.homeName);
        m.awayName = full(g.awayFull, g.awayName);
        m.homeShort = g.home;
        m.awayShort = g.away;
        m.homeColor = hex(g.homeColor);
        m.awayColor = hex(g.awayColor);
        m.homeAlt = hex(g.homeAlt);
        m.awayAlt = hex(g.awayAlt);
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

    private boolean popupShowing() {
        return popup != null && !popup.isOver() || popupMaking || lineupsMaking || lineupsOut() || goalOn() || goalMaking || cardView.busy()
                || posterUp() || plateOn() || plateMaking && SystemClock.uptimeMillis() - plateMakingAt < PLATE_MAKING_MS;
    }

    // ---- the match card (MatchCard): before kick-off, at half time, at full time, then its stats -------------------------------

    /** The card is wanted: the board on, its switch on. */
    private boolean matchCardWanted() {
        return BoardPrefs.on(getContext()) && BoardPrefs.matchCardOn(getContext());
    }

    /** The card due for g at this moment (once each), drawn ready off the main thread; up once the picture is quiet (cardStep). */
    private void matchCard(String card, Game g, int[] score, long now) {
        if (g == null || g.id == null || !shown.add(g.id + "|card|" + card)) return;
        // once a game for the app, not only for this board (a channel changed back, the app back from the background)
        if (!BoardOnce.first(g.id + "|card|" + card, System.currentTimeMillis())) return;
        cardGone();
        cardDue = card;
        cardGame = g.id;
        cardScore = score;
        cardAt = now;
        // The fixture poster in the classic card's place at every moment when it is chosen: taken now if made, else waited
        // for (cardStep) up to POSTER_WAIT_MS, its making hurried; the classic card only if it never comes.
        if (com.gathin.broadcast.FixturePosters.usePoster(BoardPrefs.cardReveal(getContext()), card, true)) {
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
        int sw0 = getWidth(), sh0 = getHeight();
        if (g == null || !posters.ready(g.id, sw0, sh0)) return false;
        cardPoster = posters.take(g.id, card, sw0, sh0);
        if (cardPoster == null) return false;
        cardPoster.setMoment(getContext(), card, score == null ? -1 : score[0], score == null ? -1 : score[1]);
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
        mc.home = full(g.homeName, g.home);
        mc.away = full(g.awayName, g.away);
        mc.slug = nz(g.slug);
        mc.comp = boardComp(g);
        com.gathin.broadcast.TilesBoard.Kit hk = mine ? bug.lineupsKit(true) : null, ak = mine ? bug.lineupsKit(false) : null;
        mc.homeKit = hk != null ? 0xFF000000 | hk.body : kit(g.homeColor, 0xFFC8102E);
        mc.awayKit = ak != null ? 0xFF000000 | ak.body : kit(g.awayColor, 0xFF1B3F8F);
        if (mine) {
            mc.homeCrest = crestHome;
            mc.awayCrest = crestAway;
            mc.logo = bug.lineupsPicture(null);
        }
        return mc;
    }

    /** The classic match card drawn ready off the main thread (the poster not chosen, or never made in time). */
    private void classicCard(String card, Game g) {
        cardMaking = true;
        com.gathin.broadcast.MatchCard.Card mc = classicOf(g, true);
        Context c = getContext().getApplicationContext();
        int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
        String id = g.id;
        Exec.io(() -> {
            com.gathin.broadcast.MatchCard.Frames f = null;
            try {
                f = com.gathin.broadcast.MatchCard.render(c, mc, sw, sh);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then: its stats alone
            }
            com.gathin.broadcast.MatchCard.Frames got = f;
            Exec.main(() -> {
                if (!id.equals(cardGame) || !card.equals(cardDue)) {
                    if (got != null) got.recycle();
                    return;
                }
                cardMaking = false;
                cardFrames = got;
            });
        });
    }

    /** Each second: the card drawn ready goes up once the picture is quiet, then its stats; let go once stale. */
    private void cardStep(long now) {
        // a moment waiting for its fixture poster: taken as soon as it is made, the classic card once the wait is over
        if (posterWaitUntil > 0 && cardDue != null) {
            Game w = game;
            if (w == null || !nz(w.id).equals(cardGame)) {
                cardGone();
                return;
            }
            if (!takePoster(cardDue, w, cardScore)) {
                if (now < posterWaitUntil) return;
                posterWaitUntil = -1;
                cardAt = now;
                classicCard(cardDue, w);
                return;
            }
        }
        if (cardDue == null || cardMaking || cardView.busy()) return;
        Game g = game;
        if (g == null || !nz(g.id).equals(cardGame) || !matchCardWanted() || now - cardAt > 90_000L) {
            cardGone();
            return;
        }
        if (!started || !up || covered || !clear() || popupShowing() || drop.isOut() || dropping || menu.open || editor.open
                || ftView != null || stories.busy() || previewOn) return;
        if (statsRun.view.isOut()) {
            statsRun.view.fold(null);
            return;
        }
        String card = cardDue;
        int[] score = cardScore;
        com.gathin.broadcast.MatchCard.Frames f = cardFrames;
        cardFrames = null;
        cardDue = null;
        com.gathin.broadcast.FixturePoster p = cardPoster;
        cardPoster = null;
        if (p != null && !p.recycled() && p.fits(getWidth(), getHeight())) {
            playPoster(p, () -> cardStats(card, game, score));
            return;
        }
        if (p != null) p.recycle();
        if (f == null || !f.usable()) {
            cardStats(card, g, score);
            return;
        }
        cardView.play(f, Motion.light(), () -> cardSwish(true), () -> cardSwish(false), () -> cardStats(card, game, score));
    }

    /** The card's swish as it opens (in) and as it fades: the pop-up sound chosen. */
    private void cardSwish(boolean in) {
        if (!BoardPrefs.swishOn(getContext())) return;
        com.gathin.broadcast.Sfx.play(getContext(), BoardPrefs.popSfx(getContext(), true, in), 0f, popupGain(com.gathin.broadcast.Sfx.level));
    }

    /** The fixture poster's own sound (its rush), once as it starts, at the card's gain, behind the swish switch. */
    private void cardSound(String name) {
        if (!BoardPrefs.swishOn(getContext())) return;
        com.gathin.broadcast.Sfx.play(getContext(), name, 0f, popupGain(com.gathin.broadcast.Sfx.level));
    }

    /** Straight after the card: its stats as a broadcast panel (the score in its header), first in line. */
    private void cardStats(String card, Game g, int[] score) {
        if (g == null || !BoardPrefs.on(getContext())) return;
        java.util.List<String[]> rows = com.gathin.broadcast.MatchCard.PRE.equals(card)
                ? com.gathin.broadcast.MatchCard.factRows(preKick.factsFor(g.id), 5) : new ArrayList<>();
        // the figures as the picture has them (the stats' reads, AsSeen), else the summary's as last read
        if (rows.isEmpty()) rows = com.gathin.broadcast.BroadcastPop.statRows(statsRun.basicsAsSeen(), 5);
        if (rows.isEmpty()) rows = com.gathin.broadcast.BroadcastPop.statRows(lastStats, 5);
        if (rows.isEmpty() && score != null) rows.add(new String[]{String.valueOf(score[0]), "Goals", String.valueOf(score[1])});
        if (rows.isEmpty()) rows.add(new String[]{"", nz(g.venue).isEmpty() ? boardComp(g) : g.venue, ""});
        String head = com.gathin.broadcast.MatchCard.header(card, score == null ? -1 : score[0], score == null ? -1 : score[1]);
        com.gathin.broadcast.BroadcastPop.Spec s = com.gathin.broadcast.BroadcastPop.panel(head, full(g.homeName, g.home) + " v " + full(g.awayName, g.away),
                rows, crestHome, crestAway, nz(g.slug), boardComp(g));
        s.hold = com.gathin.broadcast.BroadcastPop.PANEL_HOLD_MS;
        panelDrop(s, g, true);
    }

    /** A broadcast panel (the stats, the card's stats) queued as a pop-up on screen, first in line or last. */
    void panelDrop(com.gathin.broadcast.BroadcastPop.Spec s, Game g, boolean first) {
        panelDrop(s, g, first, false);
    }

    /** quick: the quick line after a card or a substitution, a quick pop-up for its sound (the stats a detailed one). */
    private void panelDrop(com.gathin.broadcast.BroadcastPop.Spec s, Game g, boolean first, boolean quick) {
        BoardDrop.Drop d = new BoardDrop.Drop();
        // the stats' panels a fifth smaller than they were, as the other big panels (the graphics have their own sizes)
        if (s.panel()) s.size = com.gathin.broadcast.BroadcastPop.SMALLER_PANEL;
        d.panel = s;
        d.quick = quick;
        d.chip = "STATS";
        d.title = s.title;
        d.what = s.title;
        d.own = true;
        d.checked = true;
        d.gameId = g == null ? null : g.id;
        queuedAt.put(d, System.currentTimeMillis());
        if (first) drops.addFirst(d);
        else drops.addLast(d);
        trimDrops(d, first);
        if (!dropping) nextDrop();
    }

    /** The most waiting their turn at once. */
    static final int QUEUE_MOST = 4;

    /**
     * The queue kept to QUEUE_MOST: the stats' panels go first (they come again at their next moment; an event does not),
     * never the one just put in (kept); then the newest (fromEnd) or the oldest.
     */
    private void trimDrops(BoardDrop.Drop kept, boolean fromEnd) {
        while (drops.size() > QUEUE_MOST) {
            BoardDrop.Drop gone = null;
            for (BoardDrop.Drop q : drops) {
                if (q.panel != null && q != kept) {
                    gone = q;
                    break;
                }
            }
            if (gone != null) drops.remove(gone);
            else gone = fromEnd ? drops.removeLast() : drops.removeFirst();
            queuedAt.remove(gone);
        }
    }


    /** The card let go (switched off, the game gone): its view stopped, its pictures freed. */
    private void cardGone() {
        // a preview playing goes with it (a moment's own card is coming, or the board is going), and a try
        previewStop(false);
        tryStop(false);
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

    /** Whether the pop-ups on screen are drawn in the broadcast look (Pop-up look). */
    boolean broadcastPops() {
        return popsOnScreen() && com.gathin.broadcast.PopUps.broadcast(BoardPrefs.notifyLook(getContext()));
    }

    /** The stats as broadcast panels on screen, in line with the pop-ups (their figures together, who is on top its pitch). */
    private void statsPanels(List<String[]> pick, Game g, boolean quick) {
        String sub = full(g.homeName, g.home) + " v " + full(g.awayName, g.away);
        // One panel a moment, like the scoreboard's other pop-ups: the figures, else who is on top (never both in a row).
        List<Object[]> all = com.gathin.broadcast.BroadcastPop.fromStats(pick);
        if (all.size() > 1) all = all.subList(0, 1);
        for (Object[] o : all) {
            com.gathin.broadcast.BroadcastPop.Spec s;
            if ("areas".equals(o[0])) {
                s = com.gathin.broadcast.BroadcastPop.areas(nz((String) o[1]).isEmpty() ? "Who's on top" : (String) o[1], sub, (int[]) o[3],
                        crestHome, crestAway, nz(g.slug), boardComp(g));
            } else {
                @SuppressWarnings("unchecked") List<String[]> rows = (List<String[]>) o[1];
                s = com.gathin.broadcast.BroadcastPop.panel("Match stats", sub, com.gathin.broadcast.BroadcastPop.statRows(rows, 5),
                        crestHome, crestAway, nz(g.slug), boardComp(g));
            }
            panelDrop(s, g, false, quick);
        }
    }

    /**
     * A moment's pop-up ("kickoff", "restart", "second", "full"), once each: in my scoreboard's look (the strap, which folds
     * into the board where it is), the classic, or one of the pop-up looks (looks.html, PopLooks: a goal's opening on the
     * score before it and ticking, each handing its bar back to the board as the classic does).
     */
    private void popup(String kind, int[] score, String scorer, String minute) {
        Game g = game;
        // The board's own pop-ups go with it: none while the menu's Scoreboard is off.
        if (g == null || !BoardPrefs.on(getContext())) return;
        String key = g.id + "|" + kind + (score == null ? "" : "|" + score[0] + "-" + score[1]);
        if (shown.contains(key)) return;
        // a real moment's comes before a try's (the menu's): the try goes, this one plays (held a moment if the try's is
        // still being taken away)
        if (tryOn) {
            tryStop(false);
            if (popupShowing()) {
                held = new BoardGate.Held(kind, score, scorer, minute, System.currentTimeMillis());
                return;
            }
        }
        if (popupShowing()) return;
        if (!clear()) {
            // Something covers the picture: held until it is clear (shown then while still fresh: BoardGate).
            held = new BoardGate.Held(kind, score, scorer, minute, System.currentTimeMillis());
            return;
        }
        shown.add(key);
        popupNow(g, kind, score, scorer, minute, false);
    }

    /**
     * The pop-up itself, in the style chosen (sample: the menu's try, a made-up goal's scorer: nothing of it counted as
     * the game's own, so the real moment still plays when it comes).
     */
    private void popupNow(Game g, String kind, int[] score, String scorer, String minute, boolean sample) {
        Context c = getContext();
        GoalInfo gi = sample ? sampleGoal(g, kind) : goalInfo;
        int tried = tryGen;
        String chosen = BoardPrefs.popupStyle(c);
        // the card poster as the pop-up (PosterPops): its picture made ahead; when it is not ready, the Classic style plays instead
        boolean poster = com.gathin.broadcast.PosterPops.isPoster(chosen);
        if (poster && posterPopup(g, kind, score, scorer, minute)) return;
        String popStyle = poster ? com.gathin.broadcast.PopLooks.CLASSIC : chosen;
        if (com.gathin.broadcast.LivePopUpPlates.plateFor(popStyle, com.gathin.broadcast.LivePopUpPlates.FOOTBALL) != null) {
            // one of the live plates (the diagonal banner, the trophy goal alert): drawn here, at the family's pop-up place
            platePopup(g, kind, score, scorer, minute, popStyle);
            return;
        }
        boolean strap = "strap".equals(popStyle);
        boolean looks = com.gathin.broadcast.PopLooks.isLook(popStyle);
        if (goalRoute(kind, popStyle) == GOAL_NATIVE) {
            // a goal's in my scoreboard's look: native (the score ticking from the one before, the scorer, the hand-back)
            goalPopup(g, score, scorer, minute, gi, sample);
            return;
        }
        // a goal's in the classic look: the classic page made quick (its "tick": no kick-off opening, the score before the
        // goal ticking, the scorer's tab, the bar handed back to the board), with what it shows found off the main thread
        int route = goalRoute(kind, popStyle);
        boolean quick = route == GOAL_CLASSIC_PAGE, lookGoal = route == GOAL_LOOK_PAGE;
        int goalSide = quick || lookGoal ? goalSide(g, gi) : 0;
        String assist = lookGoal ? GoalPop.assistFor(lastEvents, scorer, minute) : "";
        String athlete = quick && gi != null && g.id != null && g.id.equals(gi.game) ? gi.athlete : "";
        List<String[]> events = lastEvents;
        boolean quickLight = Motion.light();
        popupMaking = true;
        popupMakingAt = SystemClock.uptimeMillis();
        BroadcastData.Match m = match(g);
        BoardBug.Style style = BoardPrefs.style(c);
        com.gathin.broadcast.BoardSpec custom = shownCustom;
        Bitmap comp = compPic, light = bug.competitionLight();
        float[] at = strap ? boardAt() : null;
        android.content.res.AssetManager assets = c.getAssets();
        Exec.io(() -> {
            JSONObject cfg = null;
            try {
                cfg = strap ? strapCfg(g, m, kind, score, scorer, minute, style, comp, light, at, custom)
                        : looks ? com.gathin.broadcast.PopLooks.cfg(BroadcastData.kickoff(kind, m, score, scorer, minute), popStyle,
                                goalSide, assist, quickLight, true)
                        : BroadcastData.withMark(assets, BroadcastData.kickoff(kind, m, score, scorer, minute));
                if (quick && cfg != null) {
                    Bitmap photo = null;
                    try {
                        if (!athlete.isEmpty()) photo = com.gathin.broadcast.LineupsBar.headshot(c, athlete);
                    } catch (RuntimeException | OutOfMemoryError ignored) {
                        // the crest then
                    }
                    BroadcastData.quickGoal(cfg, goalSide, GoalPop.before(score, goalSide),
                            GoalPop.assistFor(events, scorer, minute), photo, quickLight);
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // none, then
            }
            JSONObject got = cfg;
            Exec.main(() -> {
                popupMaking = false;
                // (a try's whose try has gone meanwhile: not shown)
                if (sample && (tried != tryGen || !tryOn)) return;
                if (got == null || !started || popup != null || !BoardPrefs.on(getContext())) return;
                if (strap) clockFromBoard(got);
                try {
                    // the page hands its strap or bar back to the board here (pageHandBack) rather than closing it itself
                    got.put("handback", true);
                } catch (org.json.JSONException ignored) {
                    // its own ending, then
                }
                String page = strap ? "strap" : looks ? com.gathin.broadcast.PopLooks.PAGE : "kickoff";
                showPopup(BroadcastView.page(getContext(), page, got, this::popupGone), strap ? "strap" : kind);
                if ((quick || lookGoal) && !sample) goalPopsShown++;
            });
        });
    }

    /**
     * How a moment's pop-up is made (goalRoute): not a goal's (its page as the style is), native (GoalPop), the classic page
     * quick, or a pop-up look's page (looks.html: opening on the score before the goal, ticking, handing back).
     */
    static final int GOAL_NONE = 0, GOAL_NATIVE = 1, GOAL_CLASSIC_PAGE = 2, GOAL_LOOK_PAGE = 3;

    /**
     * Pure: how a moment's pop-up of kind is made in pop-up style: a goal's ("restart") in my scoreboard's look natively
     * (GoalPop), in the classic look by the classic page made quick (kickoff.html's "tick", keeping its look), in one of
     * the pop-up looks by its page; any other moment's by its page.
     */
    static int goalRoute(String kind, String style) {
        if (!"restart".equals(kind)) return GOAL_NONE;
        if (com.gathin.broadcast.PopLooks.isLook(style)) return GOAL_LOOK_PAGE;
        return "strap".equals(style) ? GOAL_NATIVE : GOAL_CLASSIC_PAGE;
    }

    /** Pure: the side that scored the goal now on the board for game g (1 home, 2 away), as gi has it; 0 when not known. */
    static int goalSide(Game g, GoalInfo gi) {
        if (g == null || gi == null || g.id == null || !g.id.equals(gi.game)) return 0;
        return gi.side == 1 || gi.side == 2 ? gi.side : 0;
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

    /**
     * The players the live plates will show for g read now and kept (LivePopUps.warm: the match's two clubs', the table's
     * top clubs'), once a game, while one of the plates is the pop-up style: its moments' plates then come at once.
     */
    private void warmPlates(Game g) {
        Context c = getContext();
        if (g == null || g.id == null || g.id.equals(plateWarmed) || Exec.inline || g.slug == null || g.slug.isEmpty()) return;
        if (!com.gathin.broadcast.LivePopUpPlates.isPlate(BoardPrefs.popupStyle(c))) return;
        plateWarmed = g.id;
        String slug = g.slug, home = nz(g.homeId), away = nz(g.awayId);
        Exec.io(() -> com.gathin.broadcast.LivePopUps.warm(c, slug, home, away));
    }

    /** A live plate up now (not gone). */
    private boolean plateOn() {
        return plate != null && plate.isOut();
    }

    /** The plate up now (tests), or null. */
    com.gathin.broadcast.LivePopUpView plateUp() {
        return plateOn() ? plate : null;
    }

    /** Another pop-up up or on its way (the plate waits for it rather than cover it). */
    private boolean plateBlocked() {
        return popup != null && !popup.isOver() || popupMaking || lineupsMaking || lineupsOut() || goalOn() || goalMaking || cardView.busy()
                || posterUp() || stories.busy() || comingUp.busy() || ftView != null;
    }

    /**
     * Pure: what a moment's plate is made of for game g, as the board has it: the clubs (ESPN's ids, codes, names, crests'
     * addresses), the kits they wear in this game (Worn.pick: the kits named for it, else the clubs' colours with the away
     * side's second on a clash), the competition, the score (the goal's, else the game's), the goal (gi, when it is this
     * game's: the side, the scorer, his mark, minute and ESPN id), the clock as the board shows it, the channel (its name
     * and logo: the 4K version's when it has one).
     */
    static com.gathin.broadcast.LivePopUps.Ask plateAsk(Game g, String kind, int[] score, String popScorer, String minute, String style, GoalInfo gi,
            String clock, String channelName, String channelLogo) {
        com.gathin.broadcast.LivePopUps.Ask a = new com.gathin.broadcast.LivePopUps.Ask();
        a.style = style;
        a.kind = kind;
        a.gameId = nz(g.id);
        a.slug = nz(g.slug);
        a.compName = boardComp(g);
        a.compLogoUrl = nz(g.leagueLogo);
        a.homeId = nz(g.homeId);
        a.awayId = nz(g.awayId);
        a.homeCode = nz(g.home);
        a.awayCode = nz(g.away);
        a.homeName = full(g.homeFull, g.homeName);
        a.awayName = full(g.awayFull, g.awayName);
        a.homeCrestUrl = nz(g.homeLogo);
        a.awayCrestUrl = nz(g.awayLogo);
        int[] kit = com.gathin.broadcast.Worn.pick(com.gathin.broadcast.Worn.get(g.id), hex(own(g.homeOwn, g.homeColor)), hex(own(g.homeOwnAlt, g.homeAlt)),
                hex(own(g.awayOwn, g.awayColor)), hex(own(g.awayOwnAlt, g.awayAlt)));
        a.homeColour = kit[0];
        a.homeTrim = kit[1];
        a.awayColour = kit[2];
        a.awayTrim = kit[3];
        a.homeGoals = score != null && score.length == 2 ? score[0] : g.homeScore;
        a.awayGoals = score != null && score.length == 2 ? score[1] : g.awayScore;
        a.clock = clock == null ? "" : clock;
        if ("restart".equals(kind) && gi != null && g.id != null && g.id.equals(gi.game) && (gi.side == 1 || gi.side == 2)) {
            a.scoring = gi.side;
            a.scorer = nz(gi.name);
            a.mark = nz(gi.mark);
            a.minute = nz(gi.minute).isEmpty() ? nz(minute) : nz(gi.minute);
            a.athleteId = nz(gi.athlete);
        } else if ("restart".equals(kind)) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)\\s*\\((og|pen)\\)\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(nz(popScorer));
            a.scorer = m.matches() ? m.group(1) : nz(popScorer);
            a.mark = m.matches() ? m.group(2).toLowerCase(Locale.ROOT) : "";
            a.minute = nz(minute);
            // the side that scored, and his ESPN id, from the game's own goals (the last one by him)
            String[] row = com.gathin.broadcast.LivePopUps.goalRow(g.goals, a.scorer);
            if (row != null) {
                a.scoring = "away".equals(row[3]) ? 2 : 1;
                if (a.mark.isEmpty() && row.length > 4) a.mark = nz(row[4]);
                if (row.length > 5) a.athleteId = nz(row[5]);
            }
        }
        a.channelName = nz(channelName);
        a.channelLogoUrl = nz(channelLogo);
        return a;
    }

    /** A club's own colour where ESPN gave it, else the one the game has. */
    private static String own(String own, String game) {
        return own == null || own.isEmpty() ? game : own;
    }

    /** The channel being watched as the plates show it: its 4K version (best first: Versions) where it has one. */
    private Channel plateChannel() {
        Channel c = ch;
        if (c == null) return null;
        com.gathin.homefieldtv.engine.Versions v = c.versions;
        Channel best = v != null && v.all != null && v.all.length > 0 && v.all[0] != null ? v.all[0] : c;
        return best.logo == null || best.logo.isEmpty() ? c : best;
    }

    /**
     * A moment's live plate made off the main thread (LivePopUps: the crests large, the clubs' players, the scorer's own
     * photo when it comes in time, the channel's logo), then shown at the family's pop-up place, clear of the board; a goal's
     * that cannot be made gives the alert beside the board instead (never both).
     */
    private void platePopup(Game g, String kind, int[] score, String scorer, String minute, String style) {
        Context c = getContext();
        int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
        int[] size = com.gathin.broadcast.LivePopUpPlates.size(style, sw, sh, false);
        if (size[0] <= 0 || size[1] <= 0) return;
        BoardBug.Look l = bug.look();
        Channel chn = plateChannel();
        com.gathin.broadcast.LivePopUps.Ask a = plateAsk(g, kind, score, scorer, minute, style, goalInfo, l.live ? l.clock : "",
                chn == null ? "" : chn.name, chn == null ? "" : chn.logo);
        a.width = size[0];
        a.homeCrest = crestHome;
        a.awayCrest = crestAway;
        a.compLogo = compPic;
        String id = g.id;
        boolean still = Motion.light();
        plateMaking = true;
        plateMakingAt = SystemClock.uptimeMillis();
        Exec.io(() -> {
            Bitmap made = null;
            try {
                made = com.gathin.broadcast.LivePopUps.make(c, a);
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            Bitmap got = made;
            Exec.main(() -> plateReady(got, id, kind, a.scoring, scorer, minute, still, 0, false));
        });
    }

    // ---- the card poster's looks as pop-ups (PosterPops) -----------------------------------------------------------------

    /** The game's poster as a pop-up card's picture, made ahead (popTick) while a poster style is the pop-up style. */
    private final com.gathin.broadcast.PosterPops.Run pops;
    /** The card poster being made or up: its look's way in (LivePopUpView's motions) and its bar's height, px. */
    private int posterMotion, posterBand;

    /**
     * Each second: the picture of the game's poster made ahead for the pop-ups (from FixturePosters.BUILD_MS before
     * kick-off, kept all game), only while one of the card poster's looks is the pop-up style and the board is on; made
     * off the main thread, in that look with the card reveal's fallbacks, at the Pop-up size the menu has.
     */
    private void popTick(long now) {
        Context c = getContext();
        Game g = game;
        // (a try of the menu's makes its own)
        if (tryOn) return;
        String look = com.gathin.broadcast.PosterPops.look(BoardPrefs.popupStyle(c));
        if (g == null || g.id == null || look == null || !BoardPrefs.on(c)) {
            pops.tick(null, false, 0, 0, 1f, now);
            return;
        }
        com.gathin.broadcast.FixturePosters.Inputs in = com.gathin.broadcast.FixturePosters.buildDue(g.state == Game.PRE, g.kickoff - now)
                ? posterInputs(g, look, true) : null;
        pops.tick(in, true, getWidth(), getHeight(), com.gathin.broadcast.PosterPops.scale(BoardPrefs.notifySize(c)), now);
    }

    /**
     * A moment's pop-up as the card poster (the pop-up style one of PosterPops'): the picture made ahead for the game,
     * whole, with what the moment says in the band under it (the fixture at kick-off; the new score, the scorer and his
     * minute after a goal), composed off the main thread (a copy and a few lines) and shown as the live plates are
     * (plateReady: the same waiting for another pop-up, sounds, time up and Back). False when the picture is not ready,
     * or the card has no room clear of the board: the caller plays the Classic style instead.
     */
    private boolean posterPopup(Game g, String kind, int[] score, String scorer, String minute) {
        Context c = getContext();
        int sw = getWidth(), sh = getHeight();
        com.gathin.broadcast.PosterPops.Still s = pops.ready(g.id);
        if (s == null || sw <= 0 || sh <= 0) return false;
        int[] box = com.gathin.broadcast.PosterPops.fit(BoardPrefs.notifyPlace(c, boardAtTop()), s.aspect(), sw, sh, boardRect.left, boardRect.top,
                boardRect.width(), boardRect.height(), com.gathin.broadcast.PosterPops.scale(BoardPrefs.notifySize(c)), false);
        if (box == null) return false;
        // the goal as the plates read it: the side that scored, the scorer, his mark and minute
        com.gathin.broadcast.LivePopUps.Ask a = plateAsk(g, kind, score, scorer, minute, "", goalInfo, "", "", "");
        com.gathin.broadcast.PosterPops.Words w = com.gathin.broadcast.PosterPops.words(kind, a.homeName, a.awayName, a.homeCode, a.awayCode,
                a.homeGoals, a.awayGoals, a.scorer, a.mark, a.minute, a.compName);
        Bitmap picture = s.picture;
        String id = g.id;
        boolean still = Motion.light();
        // the bar in the competition's colours (the app's blue where it has none), the card in its look's way
        int[] shades = com.gathin.broadcast.BroadcastPop.shades(a.slug, a.compName);
        posterMotion = com.gathin.broadcast.PosterPops.motion(s.look);
        posterBand = box[4];
        plateMaking = true;
        plateMakingAt = SystemClock.uptimeMillis();
        Exec.io(() -> {
            Bitmap made = null;
            try {
                Bitmap[] crests = com.gathin.broadcast.LivePopUps.crests(c, a);
                made = com.gathin.broadcast.PosterPops.compose(c, picture, w, crests[0], crests[1], shades, box[2], box[3], box[4]);
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            Bitmap got = made;
            Exec.main(() -> plateReady(got, id, kind, a.scoring, scorer, minute, still, 0, true));
        });
        return true;
    }

    /**
     * A plate made (poster: the card poster's, placed by its own rules): shown when nothing else is up (waited for a few
     * seconds while something is), else let go.
     */
    private void plateReady(Bitmap got, String id, String kind, int side, String scorer, String minute, boolean still, int tries, boolean poster) {
        boolean wanted = started && game != null && id != null && id.equals(game.id) && BoardPrefs.on(getContext()) && !covered;
        if (got == null || !wanted) {
            plateMaking = false;
            if (got != null && !got.isRecycled()) got.recycle();
            else if (wanted && "restart".equals(kind) && side != 0) goalAlert(side, scorer, minute);
            return;
        }
        if (plateBlocked() || plateOn()) {
            if (tries < PLATE_TRIES) {
                h.postDelayed(() -> plateReady(got, id, kind, side, scorer, minute, still, tries + 1, poster), PLATE_WAIT_MS);
                return;
            }
            plateMaking = false;
            got.recycle();
            return;
        }
        plateMaking = false;
        showPlate(got, kind, still, poster);
    }

    /**
     * The plate up at the family's pop-up place for the board where it is (PopUps.at: clear of it), under the menu; the
     * card poster's by its own rules (PosterPops.at: a tall card's, the board as it stands now), let go if the board has
     * since moved to where it has no room.
     */
    private void showPlate(Bitmap got, String kind, boolean still, boolean poster) {
        int sw = getWidth(), sh = getHeight();
        String place = BoardPrefs.notifyPlace(getContext(), boardAtTop());
        int[] at = sw <= 0 || sh <= 0 ? null
                : poster ? com.gathin.broadcast.PosterPops.at(place, sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(),
                        got.getWidth(), got.getHeight())
                : com.gathin.broadcast.LivePopUpPlates.place(place, sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(),
                        got.getWidth(), got.getHeight());
        if (at == null) {
            got.recycle();
            return;
        }
        drop.fold(null);
        Context c = getContext();
        com.gathin.broadcast.LivePopUpView.Sound sound = in -> {
            if (!BoardPrefs.swishOn(c)) return;
            try {
                // a card poster's is the rush, in and out (the family: "the sound 'rush' for when they pop in and out")
                String name = poster ? (in ? Sfx.RUSH_IN : Sfx.RUSH_OUT) : BoardPrefs.popSfx(c, false, in);
                Sfx.play(c, name, 0f, popupGain(Sfx.level));
            } catch (RuntimeException e) {
                Exec.trouble(e);
            }
        };
        com.gathin.broadcast.LivePopUpView[] made = new com.gathin.broadcast.LivePopUpView[1];
        made[0] = com.gathin.broadcast.LivePopUps.show(this, indexOfChild(card), got, kind, at[0], at[1], sw, sh,
                com.gathin.broadcast.LivePopUpPlates.hold(kind), still, sound, () -> plateGone(made[0]),
                poster ? posterMotion : com.gathin.broadcast.LivePopUpView.SPRING, poster ? posterBand : 0);
        plate = made[0];
        if ("restart".equals(kind)) goalPopsShown++;
    }

    private void plateGone(com.gathin.broadcast.LivePopUpView v) {
        if (v == null) return;
        if (v == plate) plate = null;
        removeView(v);
        pageGone();
    }

    /** The plate taken down at once (the screen going, the board switched off), no sound. */
    private void endPlate() {
        com.gathin.broadcast.LivePopUpView v = plate;
        plate = null;
        plateMaking = false;
        if (v != null) {
            v.stop();
            removeView(v);
        }
    }

    /** The strap's clock from the board's own as it shows now, while it runs: the two agree as the strap folds into it. */
    private void clockFromBoard(JSONObject cfg) {
        BoardBug.Look l = bug.look();
        int secs = l.live ? clockSecs(l.clock) : -1;
        if (secs < 0) return;
        try {
            cfg.put("clock", secs);
        } catch (org.json.JSONException ignored) {
            // the strap's own clock, then
        }
    }

    private static final java.util.regex.Pattern MM_SS = java.util.regex.Pattern.compile("^(\\d{1,3}):(\\d{2})$");

    /** Pure: a running clock's words in seconds ("23:41": 1421, "90:05": 5405); -1 for any other ("HT", "FT", "1'", ""). */
    static int clockSecs(String clock) {
        java.util.regex.Matcher m = MM_SS.matcher(clock == null ? "" : clock.trim());
        return m.matches() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    /**
     * The strap's settings for game g: its board as it is drawn (the look, By competition's as the board resolves it for g;
     * the competition's logos it draws, for dark grounds and for light ones, null for none yet; the competition's name it
     * is given; each side's colour on it and the name it gives the club) and where it is (at: the board itself on a
     * 1920 x 1080 picture; null for the standard place). Off the main thread.
     */
    static JSONObject strapCfg(Game g, BroadcastData.Match m, String kind, int[] score, String scorer, String minute, BoardBug.Style style,
                               Bitmap compLogo, Bitmap compLight, float[] at) throws org.json.JSONException {
        return strapCfg(g, m, kind, score, scorer, minute, style, compLogo, compLight, at, null);
    }

    /** The same for one of My scoreboards in use (null: the look's own strap): Classic's strap in its colours (strap.js S.custom). */
    static JSONObject strapCfg(Game g, BroadcastData.Match m, String kind, int[] score, String scorer, String minute, BoardBug.Style style,
                               Bitmap compLogo, Bitmap compLight, float[] at, com.gathin.broadcast.BoardSpec custom)
            throws org.json.JSONException {
        m.compLogo = compLogo;
        m.compLight = compLight;
        m.compName = boardComp(g);
        m.homeBoard = BoardBug.colour(hex(g.homeColor), hex(g.homeAlt));
        m.awayBoard = BoardBug.colour(hex(g.awayColor), hex(g.awayAlt));
        m.homeBoardName = full(g.homeFull, g.homeName);
        m.awayBoardName = full(g.awayFull, g.awayName);
        return BroadcastData.strap(kind, m, score, scorer, minute, strapLook(style, g.slug, m.compName), at, "", custom);
    }

    /** Pure: the look the strap is drawn in: the board's own, By competition's as the board resolves it for the game. */
    static String strapLook(BoardBug.Style style, String slug, String leagueName) {
        return BroadcastData.strapLook(style.name(), slug, leagueName);
    }

    /**
     * The board itself on a 1920 x 1080 picture, for the strap to fold into and the board to come back to: where this
     * channel's places put it (the family's own from Move and resize first, else the last set on any channel, else the
     * standard place), at the size set, with the step it takes against burn-in, whether the board is up now or away (half
     * time resting, a pop-up, the live screen just back); never the strap page's own corner.
     */
    float[] boardAt() {
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0) {
            // Not laid out yet: the place on the picture's own size.
            sw = 1920;
            sh = 1080;
        }
        int e = Math.max(2, Math.round(2f * sw / 1920f));
        int[] r = placeOf(place(), sw, sh, bug.tall(), bug::natural);
        int[] d = moving != 0 ? new int[]{0, 0} : BoardClock.drift(System.currentTimeMillis(), e);
        float k = 1920f / sw, kh = 1080f / sh;
        return new float[]{(r[0] + d[0]) * k, (r[1] + d[1]) * kh, r[2] * k, r[3] * kh};
    }

    /**
     * Pure: the board's place on a w x h screen from the channel's places p, as layoutAll puts it there: {x, y, width,
     * height}; tall its look's height for the height set (Stacked's taller), natural its own width for a height.
     */
    static int[] placeOf(BoardPrefs.Place p, int w, int h, float tall, java.util.function.IntUnaryOperator natural) {
        int bh = Math.max(8, Math.round(p.bh * h * tall));
        int bw = Math.max(1, Math.min(Math.round(w * 0.5f), Math.round(natural.applyAsInt(bh) * p.ww)));
        int bx = Math.max(0, Math.min(Math.round(p.bx * w), w - bw)), by = Math.max(0, Math.min(Math.round(p.by * h), h - bh));
        return new int[]{bx, by, bw, bh};
    }

    /**
     * The line-ups as the launcher shows them (LineupsCard), once, when due (moments: LineupsDue), or now, asked (the
     * menu, the facts' LINE-UPS IN tab): ESPN's elevens beside the board in its style's colours, the photos fetched since
     * the line-ups came (LineupPhotos) on them, a silhouette in the kit where one has not come. Only with the scoreboard
     * switched on and up: off, the launcher's own notifications have them (no claim: AlertRoute).
     */
    void lineups(boolean asked) {
        Game g = game;
        // Not over a covered picture: asked for again each minute while they are due.
        if (g == null || !asked && !clear()) return;
        String key = g.id + "|lineups";
        long now = System.currentTimeMillis();
        if (!asked && (shown.contains(key) || now - lineupsTried < Moments.RETRY_MS)) return;
        // Coming up's panel in the same corner: due ones wait for it to go (asked again each minute); asked for, it goes
        if (comingUp.busy()) {
            if (!asked) return;
            comingUp.gone();
        }
        if (popupShowing() || lineupsOut() || !asked && drop.isOut() && !drop.showingLineups()) return;
        lineupsTried = now;
        if (!lineupsRoom()) {
            if (asked && !BoardPrefs.on(getContext())) card.note("The line-ups come with the scoreboard", "The scoreboard is off: switch it on to see them");
            return;
        }
        if (starters(espnHome) < 11 || starters(espnAway) < 11) {
            if (asked) card.note("No line-ups yet", "The line-ups come about an hour before kick-off.");
            return;
        }
        com.gathin.broadcast.LineupsBar.Data d = OtherLineups.data(full(g.homeName, g.home), homeShape, espnHome, bug.lineupsKit(true),
                bug.lineupsPicture(true), full(g.awayName, g.away), awayShape, espnAway, bug.lineupsKit(false), bug.lineupsPicture(false),
                g.kickoff > 0 ? hhmm(g.kickoff) : "", bug.lineupsPicture(null));
        shown.add(key);
        if (noNetwork()) {
            showLineups(d, g.venue, g.kickoff, true);
            return;
        }
        // Every player's photo and flag first, from the launcher's own sources in its order (LineupSources.fill: a minute
        // at most, mostly kept since they were fetched ahead), then up, as the launcher's card comes up.
        lineupsMaking = true;
        lineupsMakingAt = SystemClock.uptimeMillis();
        Context app = getContext().getApplicationContext();
        Exec.io(() -> {
            try {
                com.gathin.broadcast.LineupSources.fill(app, com.gathin.broadcast.LineupSources.jobs(d, g.slug, g.homeId, g.awayId), com.gathin.broadcast.LineupSources.DISK);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // without what has not come
            }
            Exec.main(() -> {
                lineupsMaking = false;
                if (!started || game == null || !game.id.equals(g.id) || lineupsOut() || popup != null || !lineupsRoom()) return;
                showLineups(d, g.venue, g.kickoff, true);
            });
        });
    }

    /** The line-ups card up now, or null; the poster before it (LineupsIntro), or null. */
    private com.gathin.broadcast.LineupsCard lineupsBar;
    private com.gathin.broadcast.LineupsIntro lineupsIntro;

    /** Whether the line-ups (their poster or their card) are out. */
    private boolean lineupsOut() {
        return lineupsBar != null || lineupsIntro != null;
    }

    /**
     * The line-ups with their poster first (LineupsIntro: the two sides, the countdown to kick-off on the picture's clock
     * (own: the watched game's, behind the broadcast by the picture's delay; else real time), LINE-UPS NEXT) in the
     * bottom-left corner (LineupsIntro.place: not where the pop-ups go; smaller there where it would take over the
     * picture; just above the board when the board is in that corner, else right of it); the card straight after it, in
     * the same corner. After kick-off, or with no kick-off, the card alone.
     */
    void showLineups(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt, boolean own) {
        int sw = getWidth(), sh = getHeight();
        com.gathin.broadcast.LineupsIntro.Clock clock = own ? () -> System.currentTimeMillis() - waitMs() : System::currentTimeMillis;
        if (sw <= 0 || sh <= 0 || kickoffAt <= clock.now()) {
            showBar(d, venue, kickoffAt);
            return;
        }
        barAway(false);
        int[] at = com.gathin.broadcast.LineupsIntro.place(sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(),
                com.gathin.broadcast.LineupsIntro.scaleFor(sw));
        com.gathin.broadcast.LineupsIntro intro = new com.gathin.broadcast.LineupsIntro(getContext(),
                com.gathin.broadcast.LineupsIntro.from(d, kickoffAt), lineupsFaces(getContext()), clock);
        LayoutParams lp = new LayoutParams(at[2], at[3]);
        lp.leftMargin = at[0];
        lp.topMargin = at[1];
        addView(intro, indexOfChild(card), lp);
        lineupsIntro = intro;
        drop.fold(null);
        // from its left edge, as a pop-up in the bottom-left corner unfolds, the swish on the left
        boolean right = com.gathin.broadcast.PopUps.unfoldsFromRight(com.gathin.broadcast.PopUps.BOTTOM_LEFT, boardAtTop(), at[0], at[2], sw);
        float pan = right ? 0.4f : -0.4f;
        introSwish(pan, true);
        // the card straight after, without the fixture page the poster has just said
        intro.play(right, () -> introGone(intro, () -> {
            if (lineupsRoom()) showBar(d, venue, kickoffAt, true);
        }));
        h.postDelayed(() -> introSwish(pan, false), com.gathin.broadcast.LineupsIntro.SHOW_MS - com.gathin.broadcast.PopUps.UNFOLD_MS);
        // its fold ends it; this, whatever has happened to it
        h.postDelayed(() -> introGone(intro, null), com.gathin.broadcast.LineupsIntro.SHOW_MS + 1_000L);
    }

    /** The line-ups' poster coming in (in) or folding away: the pop-up sound chosen. */
    private void introSwish(float pan, boolean in) {
        if (lineupsIntro != null && BoardPrefs.swishOn(getContext())) Sfx.play(getContext(), BoardPrefs.popSfx(getContext(), true, in), pan, popupGain(Sfx.level));
    }

    private void introGone(com.gathin.broadcast.LineupsIntro intro, Runnable then) {
        if (intro != lineupsIntro) return;
        lineupsIntro = null;
        intro.stop();
        removeView(intro);
        if (then != null) then.run();
    }

    /** The line-ups' poster up now (tests), or null. */
    View lineupsIntroUp() {
        return lineupsIntro;
    }
    /** The games whose line-ups' photos have been fetched ahead (LineupSources.prefetch). */
    private final java.util.Set<String> lineupsFetched = new java.util.HashSet<>();

    /**
     * Whether the line-ups may come up now: the scoreboard switched on and up over the picture, its line-ups switch on,
     * and the family's kick-off and line-ups switch in the launcher's Notifications (LineupsDue.shows).
     */
    boolean lineupsRoom() {
        Context c = getContext();
        return com.gathin.broadcast.LineupsDue.shows(BoardPrefs.on(c), up && boardThere() && !bug.closing(), BoardPrefs.lineupsOn(c),
                AlertSwitches.allowed("kickoff"));
    }

    /** Where the line-ups' photos come from: the network's whole order, or a test's faceSource. */
    private static com.gathin.broadcast.LineupPhotos.Source lineupSource() {
        FaceSource f = faceSource;
        if (f == NETWORK) return com.gathin.broadcast.LineupPhotos.NETWORK;
        return (c, name, shortName, club, espnId, px) -> f.get(c, name, club, espnId);
    }

    /**
     * The line-ups card (the launcher's line-ups over apps, LineupsCard) in the bottom-left corner as the cover before it
     * (LineupsCard.corner: just above the board when the board is in that corner, else right of it; smaller only where it
     * would take over the picture, LineupsCard.fit), in the board's style's colours, its pages
     * turning by themselves (LineupsCard.showFor), in and out as the launcher's. Tests call it with line-ups made already.
     */
    void showBar(com.gathin.broadcast.LineupsBar.Data d) {
        showBar(d, null, 0L);
    }

    void showBar(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt) {
        showBar(d, venue, kickoffAt, false);
    }

    /** afterCover: the players' poster has just been up (the fixture page left out: LineupsCard.fixture). */
    void showBar(com.gathin.broadcast.LineupsBar.Data d, String venue, long kickoffAt, boolean afterCover) {
        int sw = getWidth(), sh = getHeight();
        com.gathin.broadcast.LineupsCard.Data data = com.gathin.broadcast.LineupsCard.from(d, venue, kickoffAt);
        data.afterCover = afterCover;
        long shows = com.gathin.broadcast.LineupsCard.showFor(data);
        if (sw <= 0 || sh <= 0 || shows <= 0) return;
        barAway(false);
        float k = com.gathin.broadcast.LineupsCard.fit(com.gathin.broadcast.LineupsCard.scaleFor(sw), sw, sh);
        int[] size = com.gathin.broadcast.LineupsCard.size(k);
        int[] at = com.gathin.broadcast.LineupsCard.corner(sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(), k);
        com.gathin.broadcast.LineupsCard bar = new com.gathin.broadcast.LineupsCard(getContext(), data, bug.lineupsLook(), lineupsFaces(getContext()), k);
        LayoutParams lp = new LayoutParams(size[0], size[1]);
        lp.leftMargin = at[0];
        lp.topMargin = at[1];
        // over the picture and the board, under the menu and the card
        addView(bar, indexOfChild(card), lp);
        lineupsBar = bar;
        drop.fold(null);
        // in from the left, as the cover unfolds from its left edge in that corner
        bar.play(false, false, null, () -> barAway(true));
        // its own pages end it; this, whatever has happened to them
        h.postDelayed(() -> barGone(bar), shows + com.gathin.broadcast.LineupsCard.OUT_MS);
    }

    /** The app's own Inter for the line-ups. */
    static com.gathin.broadcast.LineupsCard.Faces lineupsFaces(Context c) {
        android.graphics.Typeface semi = null, display = null, regular = null;
        try {
            semi = c.getResources().getFont(R.font.inter_semibold);
            display = c.getResources().getFont(R.font.inter_display_semibold);
            regular = c.getResources().getFont(R.font.inter_regular);
        } catch (RuntimeException ignored) {
            // the shared assets' Inter then
        }
        return com.gathin.broadcast.LineupsCard.Faces.of(c, semi, display, regular);
    }

    private void barGone(com.gathin.broadcast.LineupsCard bar) {
        if (bar != lineupsBar) return;
        lineupsBar = null;
        pageGone();
        bar.stop();
        removeView(bar);
    }

    /** The line-ups away: out as the launcher's (out: Back, or their end), or at once. */
    private void barAway(boolean out) {
        // the poster goes at once, and no card after it
        if (lineupsIntro != null) introGone(lineupsIntro, null);
        com.gathin.broadcast.LineupsCard bar = lineupsBar;
        if (bar == null) return;
        if (!out || !bar.isAttachedToWindow()) {
            barGone(bar);
            return;
        }
        bar.leave(() -> barGone(bar));
    }

    /** The line-ups' bar up now (tests), or null. */
    View lineupsBarUp() {
        return lineupsBar;
    }

    private void showPopup(BroadcastView v, String kind) {
        popup = v;
        popupKind = kind;
        // its sound under the commentary
        v.setVolume(popupGain(Sfx.level));
        if ("strap".equals(kind) || Moments.boardMoment(kind)) v.setHandback(this::pageHandBack);
        // Over the picture and the board, under the menu and the card.
        addView(v, indexOfChild(card), new LayoutParams(-1, -1));
        drop.fold(null);
        if ("strap".equals(kind)) h.postDelayed(strapWatch, STRAP_WATCH_MS);
    }

    /** How often a strap loading is looked at, for its first frame on the screen. */
    private static final long STRAP_WATCH_MS = 40L;

    /** The strap's first frame on the screen (its page loading meanwhile): the board away then, at once (show). */
    private final Runnable strapWatch = new Runnable() {
        @Override public void run() {
            BroadcastView v = popup;
            if (!started || v == null || v.isOver() || !"strap".equals(popupKind)) return;
            if (!v.started()) {
                h.postDelayed(this, STRAP_WATCH_MS);
                return;
            }
            try {
                update();
            } catch (RuntimeException e) {
                Exec.trouble(e);
                noteError("the strap's first frame", e);
            }
        }
    };

    private void popupGone(BroadcastView v) {
        if (v != popup) return;
        boolean wasStrap = "strap".equals(popupKind) || pageHanded;
        pageHanded = false;
        popup = null;
        popupKind = "";
        pageGone();
        removeView(v);
        h.removeCallbacks(strapWatch);
        if (wasStrap && started) {
            // The strap folded into the board and ends on its drawing of it: the board itself back at once, as it was.
            strapBack = true;
            try {
                update();
            } catch (RuntimeException e) {
                Exec.trouble(e);
                noteError("the strap's end", e);
            } finally {
                strapBack = false;
            }
        }
    }

    // ---- a goal's pop-up (GoalPop: native, either style) and a moment's page handing back to the board ------------------

    /** A goal's pop-up up now (not over). */
    private boolean goalOn() {
        return goalPop != null && !goalPop.isOver();
    }

    /** The goal pop-up up now (tests), or null. */
    GoalPop goalPopUp() {
        return goalOn() ? goalPop : null;
    }

    /** A goal pop-up's sound: the strap's look's own, the classic's the second half's (its tab's soft change). */
    private static String goalSound(Context c, Game g) {
        if (!"strap".equals(BoardPrefs.popupStyle(c))) return "popup-second";
        return BroadcastData.strapSound(strapLook(BoardPrefs.style(c), g.slug, boardComp(g)));
    }

    private static int kit(String hex, int fallback) {
        int v = hex(hex);
        return v == 0 ? fallback : v;
    }

    /**
     * Pure: the goal pop-up's words and pictures for game g (the score after the goal; the goal as it reached the picture,
     * or null; the scorer as the pop-up names them, with (pen) or (og), when the goal is not known), the board's own pictures.
     */
    static GoalPop.Data goalData(Game g, int[] score, GoalInfo gi, String popScorer, String minute, String style, Bitmap home, Bitmap away,
                                 Bitmap comp, int clockSecs, boolean light) {
        GoalPop.Data d = new GoalPop.Data();
        d.style = "classic".equals(style) ? "classic" : "strap";
        d.homeName = full(g.homeFull, g.homeName).toUpperCase(Locale.ROOT);
        d.awayName = full(g.awayFull, g.awayName).toUpperCase(Locale.ROOT);
        d.compName = boardComp(g);
        d.homeColour = kit(g.homeColor, 0xFFC8102E);
        d.awayColour = kit(g.awayColor, 0xFF1B3F8F);
        d.homeCrest = home;
        d.awayCrest = away;
        d.compLogo = comp;
        d.score = score == null ? new int[]{g.homeScore, g.awayScore} : score.clone();
        if (gi != null && g.id != null && g.id.equals(gi.game)) {
            d.side = gi.side;
            d.scorer = gi.name;
            d.minute = gi.minute;
            d.mark = gi.mark;
        } else {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)\\s*\\((og|pen)\\)\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(popScorer == null ? "" : popScorer.trim());
            d.scorer = m.matches() ? m.group(1) : popScorer == null ? "" : popScorer.trim();
            d.mark = m.matches() ? m.group(2).toLowerCase(Locale.ROOT) : "";
            d.minute = minute == null ? "" : minute;
        }
        d.clockSecs = "strap".equals(d.style) ? clockSecs : -1;
        d.light = light;
        return d;
    }

    /** A goal's pop-up made (its parts drawn off the main thread: the scorer's photo, the assist), then shown. */
    private void goalPopup(Game g, int[] score, String popScorer, String minute, GoalInfo goalInfo, boolean sample) {
        Context c = getContext();
        int tried = tryGen;
        goalMaking = true;
        goalMakingAt = SystemClock.uptimeMillis();
        BoardBug.Look l = bug.look();
        int secs = l.live ? clockSecs(l.clock) : -1;
        GoalPop.Data d = goalData(g, score, goalInfo, popScorer, minute, BoardPrefs.popupStyle(c), crestHome, crestAway, compPic, secs, Motion.light());
        String athlete = goalInfo != null && g.id.equals(goalInfo.game) ? goalInfo.athlete : "";
        List<String[]> events = lastEvents;
        int w = getWidth() > 0 ? getWidth() : 1920, h = getHeight() > 0 ? getHeight() : 1080;
        float k = Math.min(w / 1920f, h / 1080f);
        String sound = goalSound(c, g);
        Exec.io(() -> {
            GoalPop.Parts parts = null;
            try {
                if (!athlete.isEmpty()) d.photo = com.gathin.broadcast.LineupsBar.headshot(c, athlete);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // the crest then
            }
            d.assist = GoalPop.assistFor(events, d.scorer, d.minute);
            try {
                parts = GoalPop.make(c, d, k);
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            GoalPop.Parts got = parts;
            Exec.main(() -> {
                goalMaking = false;
                if (sample && (tried != tryGen || !tryOn) || got == null || !started || goalPop != null || popup != null && !popup.isOver()
                        || !BoardPrefs.on(getContext())) {
                    pageGone();
                    return;
                }
                showGoalPop(got, w, h, sound);
            });
        });
    }

    private void showGoalPop(GoalPop.Parts parts, int w, int h, String sound) {
        GoalPop p = new GoalPop(getContext(), parts, w, h, bug, goalHost);
        goalPop = p;
        goalPopsShown++;
        // over the picture and the board, under the menu and the card
        addView(p, indexOfChild(card), new LayoutParams(-1, -1));
        drop.fold(null);
        if (wantBase && moving == 0 && momentAwayAt < 0) momentAwayAt = SystemClock.uptimeMillis();
        try {
            Sfx.play(getContext(), sound, 0f, popupGain(Sfx.level));
        } catch (RuntimeException e) {
            Exec.trouble(e);
        }
        p.start();
    }

    /** What a goal's pop-up (and a page's hand-back) asks of the board. */
    private final GoalPop.Host goalHost = new GoalPop.Host() {
        @Override public void boardGone() {
            if (up || bug.getVisibility() == VISIBLE) {
                up = false;
                noteHide("the goal's pop-up draws it");
                drop.fold(null);
                bug.setVisibility(INVISIBLE);
            }
            if (wantBase && moving == 0 && momentAwayAt < 0) momentAwayAt = SystemClock.uptimeMillis();
        }

        @Override public boolean boardBack() {
            boolean wanted = started && !covered && clear() && wantBase && game != null && moving == 0 && BoardPrefs.on(getContext());
            if (!wanted) return false;
            bug.animate().cancel();
            bug.setAlpha(0f);
            bug.setVisibility(VISIBLE);
            // all there at once (no coming in, no swish): it arrives on the pop-up's path
            bug.allThere();
            up = true;
            swishBack = false;
            noteShow("handed back by the pop-up");
            return true;
        }

        @Override public void boardAt(RectF out) {
            int[] d = moving != 0 ? new int[]{0, 0} : BoardClock.drift(System.currentTimeMillis(), edge);
            int l = bug.getLeft(), t = bug.getTop();
            if (bug.getWidth() <= 0) {
                l = boardRect.left;
                t = boardRect.top;
            }
            int bw = bug.getWidth() > 0 ? bug.getWidth() : boardRect.width(), bh = bug.getHeight() > 0 ? bug.getHeight() : boardRect.height();
            out.set(l + d[0], t + d[1], l + d[0] + bw, t + d[1] + bh);
        }

        @Override public void done(GoalPop p) {
            if (p != goalPop) return;
            goalPop = null;
            removeView(p);
            pageGone();
            try {
                update();
            } catch (RuntimeException e) {
                Exec.trouble(e);
                noteError("the goal pop-up's end", e);
            }
        }
    };

    /** The board's own size, alpha and pivot back (a hand-back cut short); where it sits is the board's second's. */
    private void boardAsItWas() {
        bug.setAlpha(1f);
        bug.setScaleX(1f);
        bug.setScaleY(1f);
        bug.setPivotX(bug.getWidth() / 2f);
        bug.setPivotY(bug.getHeight() / 2f);
    }

    /** A goal's pop-up taken down now (the screen going, the board switched off): the board as it was, looked after. */
    private void endGoalPop() {
        GoalPop p = goalPop;
        goalPop = null;
        if (p == null) return;
        p.stop();
        removeView(p);
        boardAsItWas();
        pageGone();
    }

    /**
     * A moment's page (the strap, the classic pop-up) at its end, held there: its strap or bar (x, y, w, h on its 1920 x
     * 1080 stage) shrinks along the goal pop-up's curve into the board's place while the board fades in on the same path
     * (GoalPop.morph), then the page goes. No empty frame, no second swap.
     */
    private void pageHandBack(BroadcastView v, float x, float y, float w, float h) {
        if (v != popup || v.isOver() || pageBack != null) return;
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0 || w <= 0 || h <= 0) {
            v.stop();
            return;
        }
        float k = Math.min(sw / 1920f, sh / 1080f), ox = (sw - 1920f * k) / 2f, oy = (sh - 1080f * k) / 2f;
        RectF from = new RectF(ox + x * k, oy + y * k, ox + (x + w) * k, oy + (y + h) * k), to = new RectF(), at = new RectF();
        boolean comes = goalHost.boardBack();
        goalHost.boardAt(to);
        boolean light = Motion.light();
        v.setPivotX(0f);
        v.setPivotY(0f);
        v.setLayerType(LAYER_TYPE_HARDWARE, null);
        if (comes) {
            bug.setPivotX(0f);
            bug.setPivotY(0f);
        }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.round((GoalPop.MORPH1 - GoalPop.MORPH0) * 1000f));
        a.setInterpolator(new android.view.animation.LinearInterpolator());
        a.addUpdateListener(an -> {
            float t = GoalPop.MORPH0 + an.getAnimatedFraction() * (GoalPop.MORPH1 - GoalPop.MORPH0);
            GoalPop.morph(t, from, to, light, at);
            float s = at.width() / from.width(), sy = at.height() / from.height();
            v.setScaleX(s);
            v.setScaleY(sy);
            v.setTranslationX(at.left - from.left * s);
            v.setTranslationY(at.top - from.top * sy);
            v.setAlpha(GoalPop.popAlphaAt(t));
            if (comes) {
                bug.setScaleX(at.width() / Math.max(1f, bug.getWidth()));
                bug.setScaleY(at.height() / Math.max(1f, bug.getHeight()));
                bug.setTranslationX(at.left - bug.getLeft());
                bug.setTranslationY(at.top - bug.getTop());
                bug.setAlpha(GoalPop.boardAlphaAt(t));
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(android.animation.Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (cancelled || pageBack != a) return;
                pageBack = null;
                if (comes) {
                    boardAsItWas();
                    bug.setTranslationX(to.left - bug.getLeft());
                    bug.setTranslationY(to.top - bug.getTop());
                }
                pageHanded = comes;
                v.stop();
            }
        });
        pageBack = a;
        a.start();
    }

    /** A page's hand-back cut short (the screen going): the board as it was, the page let go. */
    private void endPageBack() {
        android.animation.ValueAnimator a = pageBack;
        pageBack = null;
        if (a == null) return;
        a.cancel();
        boardAsItWas();
    }

    // ---- the launcher's alerts: the other games', out of this board as out of the launcher's over TiviMate ------------

    /** Its full time this late in its minute: an alert with pages (the ratings) is the launcher's card instead (its FT_GONE_MS - 35 s). */
    static final long FT_LATE_MS = 60_000L - 35_000L;

    /**
     * The board's state for the launcher's alerts (BoardInbox), as it is drawn: up to take one (the live screen up, the
     * picture plain, the board up and not going, not being moved, switched on with its alerts beside it, as the launcher's
     * BoardCover.up), its game, and whether its full time is late in its minute.
     */
    private void publish(long now) {
        Context c = getContext();
        boolean takes = started && !covered && up && bug.getVisibility() == VISIBLE && !bug.closing() && moving == 0
                && BoardPrefs.on(c) && BoardPrefs.dropsOn(c);
        Game g = game;
        BoardInbox.state(this, takes, g == null ? null : g.id, ftSince >= 0 && now - ftSince > FT_LATE_MS);
        // The match the board is showing, even away a moment (its own pop-up, the strap, half time): the launcher's card
        // for the same event is let go (BoardInbox.saidByBoard). Not while switched off, gone, or shown long ago.
        if (started && up && bug.getVisibility() == VISIBLE && g != null && g.id != null) {
            shownGame = g.id;
            shownAt = now;
        }
        BoardInbox.following(following(started && BoardPrefs.on(c), g == null ? null : g.id, shownGame, shownAt, now));
        // Every match alert claimed from the launcher while the board is on over a channel playing, a game on it or not
        // (AlertRoute): they come out of the board (or pop up on the screen) and the launcher shows none of its own.
        boolean on = BoardPrefs.on(c) && BoardPrefs.dropsOn(c);
        boolean claims = com.gathin.broadcast.AlertRoute.claims(started, playingNow, !covered, on);
        BoardInbox.claim(c, this, claims, g == null ? null : g.id, claims ? "" : !started ? "the live screen went"
                : !playingNow ? "the channel isn't playing" : covered ? "something is over the picture" : "the scoreboard or its alerts are switched off");
    }

    /** The channel playing, as last read (each second). */
    private boolean playingNow;

    /** Whether the board takes the launcher's alerts now (the tests). */
    boolean takesAlerts() {
        return BoardInbox.takes();
    }

    /** The alerts waiting their turn beside the board, first first (the tests). */
    List<BoardDrop.Drop> queued() {
        return new ArrayList<>(drops);
    }

    /** Whether the picture is covered now (the tests). */
    boolean covered() {
        return covered;
    }

    /**
     * An alert the launcher handed over (main thread): another game's goal, card or full time, or this game's kind the
     * board does not say itself (the ratings, the weather), queued with the board's own and sliding out beside it in its
     * look, after the board's own goal and its pop-up as the launcher's waits (nextDrop). Already through the family's
     * switches in the launcher.
     */
    void fromLauncher(com.gathin.broadcast.BoardAlert a) {
        if (a == null || !started) return;
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.gameId = a.gameId;
        d.chip = a.chip;
        d.title = a.title;
        d.line = a.line;
        d.line2 = a.line2;
        d.key = a.key;
        d.what = a.what;
        d.tag = a.tag;
        d.colour = a.colour;
        d.homeColour = a.homeColour;
        d.awayColour = a.awayColour;
        d.side = a.side;
        if (a.tag != null) {
            d.tagColour = a.tagColour;
            d.tagMark = a.tagMark;
        }
        d.lineups = a.lineups;
        d.photo = a.photo;
        d.homeCrest = a.homeCrest;
        d.awayCrest = a.awayCrest;
        d.pages = a.pages;
        d.photos = a.photos;
        // The board's own game: the board beside it says the clubs and the score already.
        Game g = game;
        d.own = a.own || g != null && g.id != null && g.id.equals(a.gameId);
        d.checked = true;
        // another game's: its crests and its competition's logo asked for now, in memory by the time it pops up
        if (!d.own) elsewhere(null, d.gameId);
        if (d.lineups && !d.own) {
            otherLineups(d);
            return;
        }
        // Another game's goal with the score ticker on and carrying it: it flashes there, not beside the board as well.
        if (!d.own && "goal".equals(a.kind) && ticker.otherGoal(a.gameId, a.key, a.line)) return;
        drop(d);
    }

    /**
     * Another game's line-ups (the launcher's) in the same bar as this game's (OtherLineups, showBar): the same design,
     * size, photos and behaviour, its elevens read from ESPN off the main thread. Beside the board as before when ESPN has
     * not both elevens, or the bar can't come up now.
     */
    private void otherLineups(BoardDrop.Drop d) {
        // Only with the scoreboard on and up (the launcher hands them over only then: AlertRoute).
        if (!lineupsRoom() || noNetwork() || d.gameId == null) return;
        String slug = OtherLineups.slugFor(handGames, d.gameId), id = d.gameId, title = d.title;
        int hc = d.homeColour, ac = d.awayColour;
        android.graphics.Bitmap hCrest = d.homeCrest, aCrest = d.awayCrest;
        Exec.io(() -> {
            com.gathin.broadcast.LineupsBar.Data got = null;
            try {
                got = OtherLineups.forGame(slug, id, title, hc, ac, hCrest, aCrest);
                // its players' photos and flags from the launcher's own sources, in its order (LineupSources.fill)
                if (got != null) com.gathin.broadcast.LineupSources.fill(getContext().getApplicationContext(),
                        com.gathin.broadcast.LineupSources.jobs(got, slug), com.gathin.broadcast.LineupSources.DISK);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // beside the board then
            }
            com.gathin.broadcast.LineupsBar.Data data = got;
            Exec.main(() -> {
                if (!started) return;
                if (data != null) otherLineupsUp(data, id, 0);
            });
        });
    }

    /**
     * Another game's line-ups up as soon as nothing else is out (a pop-up, the line-ups of another, an alert beside the
     * board), a second and a half at a time for a minute at most; only with the board on and up.
     */
    private void otherLineupsUp(com.gathin.broadcast.LineupsBar.Data data, String id, int tries) {
        if (!started || !lineupsRoom() || shown.contains(id + "|lineups")) return;
        if (popupShowing() || lineupsOut() || dropping || drop.isOut() || comingUp.busy()) {
            if (tries < 40) h.postDelayed(() -> otherLineupsUp(data, id, tries + 1), 1_500L);
            return;
        }
        shown.add(id + "|lineups");
        Game other = null;
        for (Game x : handGames) if (id.equals(x.id)) other = x;
        showLineups(data, other == null ? null : other.venue, other == null ? 0L : other.kickoff, false);
    }

    // ---- what slides out beside it ---------------------------------------------------------------------------------------

    void drop(BoardDrop.Drop d) {
        if (d == null) return;
        if (!d.lineups && !BoardPrefs.dropsOn(getContext())) return;
        // What slides out beside the board goes with it: nothing queued while the menu's Scoreboard is off.
        if (!BoardPrefs.on(getContext())) return;
        // The board's own alert of a kind the family switched off in the launcher's Notifications (or held back now: Do not
        // disturb, Match mode's quiet, the competition's switch): not said, as the launcher's board would not (AlertSwitches).
        if (!d.checked && d.gameId != null && !AlertSwitches.allowed(com.gathin.broadcast.BoardAlert.kindOfChip(d.chip))) return;
        // A goal is said once.
        if (d.key != null && !shown.add("drop|" + d.key)) return;
        // Every event once, however it came (the launcher's two paths for one half time, a new board after a channel
        // change or the app back from the background): by what happened, never by the words a path used (BoardOnce).
        if (!BoardOnce.first(BoardOnce.eventKey(d), System.currentTimeMillis())) {
            com.gathin.broadcast.BoardLog.note(null, "dedupe", "said already: " + d.chip + " for game " + d.gameId);
            return;
        }
        // Another event of the game (a card, a substitution, a goal, half or full time) while its VAR check is out or
        // waiting: play went on, the check is over (VarCheck).
        if (!"VAR".equals(d.chip) && d.addedMins <= 0 && !d.lineups && d.gameId != null) varOn(d.gameId);
        queuedAt.put(d, System.currentTimeMillis());
        boolean var = "VAR".equals(d.chip);
        if (var) drops.addFirst(d);
        else drops.addLast(d);
        trimDrops(d, var);
        // A VAR decision while its check is out: the check turns into it now, not after the check's longest.
        if ("VAR".equals(d.chip) && !d.varCheck && varOut.isOut(d.gameId) && drop.isOut()) {
            hideDrop();
            return;
        }
        if (!dropping) nextDrop();
    }

    /**
     * The game has gone on past its VAR check, as the picture has it (the commentary's next line, FotMob's flag gone,
     * another event of the game, the score changing on the board): the check out comes off (VarCheck, never before its
     * least), and one still waiting its turn is let go.
     */
    private void varOn(String gameId) {
        if (gameId == null) return;
        varOut.movedOn(gameId);
        if (varOut.isOut(gameId)) return;
        boolean gone = false;
        for (Iterator<BoardDrop.Drop> it = drops.iterator(); it.hasNext(); ) {
            BoardDrop.Drop q = it.next();
            if (q.varCheck && gameId.equals(q.gameId)) {
                it.remove();
                queuedAt.remove(q);
                gone = true;
            }
        }
        if (gone) VarExplained.checkEnded(gameId, System.currentTimeMillis());
    }

    /** The VAR check out beside the board, each second: off as soon as it is over (VarCheck), or turned into its decision. */
    private void varTick(long now) {
        BoardDrop.Drop out = drop.isOut() ? drop.showing() : null;
        if (out == null) varOut.off();
        // None out, or the one out already going (hideDrop let it go).
        if (out == null || !out.varCheck || !varOut.isOut(out.gameId)) return;
        BoardDrop.Drop next = drops.peekFirst();
        boolean decided = next != null && "VAR".equals(next.chip) && !next.varCheck && out.gameId != null && out.gameId.equals(next.gameId);
        if (!varOut.over(now, decided)) return;
        if (!decided) VarExplained.checkEnded(out.gameId, now);
        varOut.off();
        hideDrop();
    }

    /** Pure: the longest a pop-out beside a board bh high may be, within room. */
    static int shortRoom(int bh, int room) {
        return Math.max(bh * 3, Math.min(room, Math.round(bh * SHORT)));
    }

    private void nextDrop() {
        h.removeCallbacks(nextDropRun);
        if (drops.isEmpty()) {
            dropping = false;
            return;
        }
        dropping = true;
        BoardDrop.Drop first = drops.peekFirst();
        boolean var = first != null && first.varCheck;
        // No board to come out of and none coming (no game on the channel, half time resting): the alert pops up on the
        // screen instead (claimed from the launcher, it shows here or nowhere).
        boolean boardless = !up && !covered && !(game != null && wantBase) && BoardPrefs.on(getContext());
        // The board away a moment (its own pop-up), or a goal's pop-up still to come: the alert waits for it.
        if (covered || !up && !boardless || bug.closing() || popup != null && !popup.isOver() || goalOn() || pageBack != null || !var && restartWaiting()
                || lineupsOut() || stories.busy() || cardView.busy()) {
            h.postDelayed(nextDropRun, 1_500L);
            return;
        }
        long wait = bug.bandLeft(System.currentTimeMillis());
        if (wait > 0) {
            h.postDelayed(nextDropRun, wait);
            return;
        }
        // The stats out beside the board give way to an alert: back in first, then it comes.
        if (statsRun.view.isOut()) {
            statsRun.view.fold(this::nextDrop);
            return;
        }
        BoardDrop.Drop d = drops.pollFirst();
        if (d == null) {
            dropping = false;
            return;
        }
        queuedAt.remove(d);
        LayoutParams b = (LayoutParams) bug.getLayoutParams();
        int bh = b.height;
        BoardDrop.Drop out = drop.showing();
        boolean many = d.subs != null && Math.max(d.subs.on.length, d.subs.off.length) > 1;
        int dh = dropHeight(bh);
        // Notifications up on the screen (PopUps): a card of its own in the board's look, where the family put it for a
        // board where this one is; else out of the board as always. Chosen as each comes, never while one is out.
        boolean pop = out == null ? popsOnScreen() || boardless || d.panel != null : drop.detached();
        if (pop) {
            // (a VAR check turning over into its decision keeps its place)
            turningOver = out != null && out.varCheck && "VAR".equals(d.chip) && !d.varCheck;
            popUp(d, dh, many ? Math.max(shortRoom(bh, popRoom()), Math.min(popRoom(), bh * 16)) : shortRoom(bh, popRoom()));
            turningOver = false;
        } else {
            drop.detach(false, true, false);
            drop.place(bug.stripLook(), boardH * TEXT, tuck, sideLeft, dropHead());
            int dw = drop.widthFor(d, dh, many ? Math.max(shortRoom(bh, sideMax), Math.min(sideMax, bh * 16)) : shortRoom(bh, sideMax));
            beside(dw);
        }
        // A VAR check out now turns over into its decision.
        if (out != null && out.varCheck && "VAR".equals(d.chip) && !d.varCheck) drop.turnTo(d);
        else drop.show(d);
        // A check out from now until it is over (varTick: VarCheck), its longest at most.
        if (d.varCheck) varOut.out(d.gameId, System.currentTimeMillis());
        else varOut.off();
        h.removeCallbacks(hideDropRun);
        // (a pop-up on screen: in, then held about six seconds, its pages as long as they need)
        long least = pop ? com.gathin.broadcast.PopUps.IN_MS + com.gathin.broadcast.PopUps.HOLD_MS : DROP_MS;
        h.postDelayed(hideDropRun, d.varCheck ? VarExplained.CHECK_MAX_MS
                : "VAR".equals(d.chip) ? Math.max(VarExplained.WHY_MS, drop.showFor(least)) : drop.showFor(least));
    }

    private void hideDrop() {
        h.removeCallbacks(hideDropRun);
        // A check whose decision is waiting: the decision turns it over in place.
        BoardDrop.Drop next = drops.peekFirst(), out = drop.showing();
        // The check out goes (folded away, or turned into its decision): nothing more to wait for on it.
        if (out != null && out.varCheck) varOut.off();
        if (out != null && out.varCheck && next != null && "VAR".equals(next.chip) && !next.varCheck) {
            nextDrop();
            return;
        }
        if (!drop.isOut()) {
            nextDrop();
            return;
        }
        // A card or a substitution of the board's game: a quick line of its stats in the same place once it has gone; in the
        // broadcast look it was said in the card's own pop-up (quickNote), never a "Match stats" pop-up after it.
        if (out != null && !out.broadcastShown) statsRun.after(out, System.currentTimeMillis());
        drop.fold(this::nextDrop);
    }

    // ---- notifications up on the screen (PopUps) ---------------------------------------------------------------------------

    /** The room over a pop-up's strip for a player's picture standing up out of it, a share of its height. */
    static final float POP_HEAD = 0.5f;
    /** A pop-up on screen is no wider than this share of the screen. */
    static final float POP_W = 0.6f;

    /** Whether the notifications pop up on the screen (the family's choice; out of the board unless set). */
    boolean popsOnScreen() {
        return com.gathin.broadcast.PopUps.onScreen(BoardPrefs.notifyMode(getContext()));
    }

    /** Whether the board stands in the top half of the screen (where the pop-ups go is chosen for each half). */
    boolean boardAtTop() {
        int sh = getHeight();
        if (sh <= 0 || boardRect.isEmpty()) return true;
        return com.gathin.broadcast.PopUps.boardAtTop(boardRect.top, boardRect.height(), sh);
    }

    /** The widest a pop-up on screen may be. */
    private int popRoom() {
        int sw = getWidth() > 0 ? getWidth() : 1920;
        return Math.max(boardH * 3, Math.min(Math.round(sw * POP_W), Math.round(boardH * STRIP_W)));
    }

    private static boolean pictured(BoardDrop.Drop d) {
        if (d.photo != null) return true;
        // A substitution's players stand above its strip too, as tall as a scorer (their faces, or their initials' disc).
        if (d.subs != null) return true;
        if (d.photos != null) for (Bitmap b : d.photos) if (b != null) return true;
        return false;
    }

    /**
     * A pop-up on screen set for d, where it goes: the broadcast lower third (LowerThird) drawn whole for this screen in the
     * board's look, all but the line-ups; they keep their strip, dh high and up to room wide, its photo's head over it.
     */
    private void popUp(BoardDrop.Drop d, int dh, int room) {
        // The broadcast look (Pop-up look, the default; a panel always): drawn whole now, only moved as it comes and goes.
        if (d.panel != null || com.gathin.broadcast.PopUps.broadcast(BoardPrefs.notifyLook(getContext())) && BoardDrop.broadcastable(d)) {
            int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
            drop.place(bug.stripLook(), boardH * TEXT, 0, false, 0);
            drop.detach(true, true, Motion.light());
            drop.panel(0);
            // a card's or a substitution's quick facts said in its own pop-up (never a stats pop-up after it)
            if (d.panel == null) {
                String q = statsRun.quickWords(d);
                if (q != null) d.quickNote = q;
            }
            int[] wh = drop.broadcast(d, sw, sh, com.gathin.broadcast.BroadcastPop.sizeFactor(BoardPrefs.notifySize(getContext())));
            if (wh != null) {
                d.broadcastShown = true;
                onScreen(wh[0], wh[1], 0);
                return;
            }
        }
        // Drawn at its size (its words and shapes sized from it, never a picture scaled up), once, as it is set.
        float k = popScale();
        int sh = Math.max(1, Math.round(dh * k)), sw = getWidth() > 0 ? getWidth() : 1920;
        int head = pictured(d) ? Math.round(sh * POP_HEAD) : 0;
        drop.place(bug.stripLook(), boardH * TEXT * k, 0, false, head);
        drop.detach(true, true, Motion.light());
        int w = drop.widthFor(d, sh, Math.max(1, Math.min(Math.round(room * k), Math.round(sw * (1f - 2 * com.gathin.broadcast.PopUps.SAFE)))));
        // VAR's explanation: room under the strip for it to grow down into
        int panel = drop.explain(d, w);
        onScreen(w, sh + head + panel, head);
    }

    /** A pop-up being set to turn over from the one out in its place (a VAR check into its decision). */
    private boolean turningOver;

    /** How many times the board's strip a pop-up on screen is drawn (Pop-up size: the board's, 1.5x, 2x). */
    float popScale() {
        return com.gathin.broadcast.PopUps.scale(BoardPrefs.notifySize(getContext()));
    }

    // ---- the lower third's words (LowerThird) ------------------------------------------------------------------------------

    /** The summary's figures as last read ({name, home, away}), for half time's strip. */
    private List<String[]> lastStats = new ArrayList<>();
    /** Full time's scorers' photos as they came, by their names (the game's own; let go with it). */
    private final java.util.Map<String, Bitmap> scorerFaces = new java.util.HashMap<>();
    private String scorerFacesFor;

    /** What an alert says as the lower third reads it, about the board's game as the board has it. */
    private final BoardDrop.Notes notes = new BoardDrop.Notes() {
        @Override public com.gathin.broadcast.LowerThird.Note note(BoardDrop.Drop d) {
            com.gathin.broadcast.LowerThird.Alert a = alertOf(d, espnHome, espnAway);
            if (!d.own) elsewhere(a, d.gameId);
            else if (game != null) {
                // the board's game's competition, for the broadcast look's colours
                a.compSlug = nz(game.slug);
                a.compName = boardComp(game);
            }
            return com.gathin.broadcast.LowerThird.note(a, lowerThirdMatch());
        }

        @Override public com.gathin.broadcast.LowerThird.Skin skin() {
            return bug.lowerThirdSkin();
        }
    };

    /**
     * Another game's notification (gameId's, from today's football): its clubs, colours and competition into a (null: only
     * its crests and competition's logo asked for, so they are in memory when it pops up). Never waits for a picture: one
     * not in yet is a roundel with the club's code, or the competition's letters.
     */
    private void elsewhere(com.gathin.broadcast.LowerThird.Alert a, String gameId) {
        Game g = gameId == null ? null : byId(todayGames, gameId);
        if (g == null) return;
        int px = Math.max(48, Ui.px(96)), lp = Math.max(96, Ui.px(TryBoardsScreen.LOGO_PX));
        if (a == null) {
            Pics.prefetch(g.homeLogo, px, px, Pics.FIT);
            Pics.prefetch(g.awayLogo, px, px, Pics.FIT);
            Pics.prefetch(g.leagueLogo, lp, lp, Pics.FIT);
            return;
        }
        a.other = com.gathin.broadcast.LowerThird.otherGame(full(g.homeName, g.home), full(g.awayName, g.away), nz(g.home), nz(g.away),
                g.homeScore, g.awayScore, g.homeLogo, g.awayLogo, hex(g.homeColor), hex(g.awayColor), url -> Pics.get(url, px, px, Pics.FIT, null));
        a.compSlug = nz(g.slug);
        a.compName = boardComp(g);
        a.compIcon = Pics.get(g.leagueLogo, lp, lp, Pics.FIT, null);
    }

    /** Pure: an alert as the lower third reads it, with the line-ups (ESPN's rows) for its players' numbers and places. */
    static com.gathin.broadcast.LowerThird.Alert alertOf(BoardDrop.Drop d, List<String[]> home, List<String[]> away) {
        com.gathin.broadcast.LowerThird.Alert a = new com.gathin.broadcast.LowerThird.Alert();
        a.chip = nz(d.chip);
        a.title = nz(d.title);
        a.line = nz(d.line);
        a.line2 = nz(d.line2);
        a.what = nz(d.what);
        a.tag = nz(d.tag);
        a.side = d.side;
        a.colour = d.colour == BoardDrop.PLAIN ? 0 : d.colour;
        a.own = d.own;
        a.varCheck = d.varCheck;
        a.addedMins = d.addedMins;
        a.photo = d.photo;
        a.homeCrest = d.homeCrest;
        a.awayCrest = d.awayCrest;
        a.pages = d.pages;
        a.photos = d.photos;
        a.playerId = nz(d.playerId);
        a.mark = nz(d.mark);
        a.assist = nz(d.assist);
        a.assistPhoto = d.assistPhoto;
        if (d.subs != null) {
            a.on = d.subs.onFull.length > 0 ? d.subs.onFull : d.subs.on;
            a.off = d.subs.offFull.length > 0 ? d.subs.offFull : d.subs.off;
            a.onFaces = d.subs.onFaces;
            a.offFaces = d.subs.offFaces;
            a.subsMinute = nz(d.subs.minute);
        }
        a.homeRows = home;
        a.awayRows = away;
        return a;
    }

    /** The board's game for the lower third: its clubs, the score it shows, the kits and crests it wears, the figures, the scorers. */
    private com.gathin.broadcast.LowerThird.Match lowerThirdMatch() {
        com.gathin.broadcast.LowerThird.Match m = new com.gathin.broadcast.LowerThird.Match();
        Game g = game;
        m.homeKit = bug.lineupsKit(true);
        m.awayKit = bug.lineupsKit(false);
        m.homeCrest = crestHome;
        m.awayCrest = crestAway;
        m.compIcon = bug.lineupsPicture(null);
        m.stats = com.gathin.broadcast.LowerThird.statsLine(lastStats);
        if (g == null) return m;
        m.homeName = full(g.homeName, g.home);
        m.awayName = full(g.awayName, g.away);
        m.homeCode = nz(g.home);
        m.awayCode = nz(g.away);
        int[] sc = com.gathin.broadcast.LowerThird.scoreOf(shownScore);
        m.home = sc[0] >= 0 ? sc[0] : g.homeScore;
        m.away = sc[0] >= 0 ? sc[1] : g.awayScore;
        m.scorers.addAll(com.gathin.broadcast.LowerThird.scorersOf(g.goals, g.id != null && g.id.equals(scorerFacesFor) ? scorerFaces : null));
        return m;
    }

    /** Full time's scorers' photos asked for (each by his id, else his name), the alert waiting for them a little. */
    private void scorerFaces(BoardDrop.Drop d, Game g) {
        if (g == null || g.goals == null) return;
        if (!nz(g.id).equals(scorerFacesFor)) {
            scorerFaces.clear();
            scorerFacesFor = g.id;
        }
        for (String[] row : g.goals) {
            if (row == null || row.length < 4 || nz(row[1]).isEmpty() || scorerFaces.containsKey(row[1])) continue;
            String name = row[1];
            askFace(d, name, "away".equals(row[3]) ? g.awayName : g.homeName, row.length > 5 ? row[5] : "", b -> scorerFaces.put(name, b));
        }
    }

    /** The pop-up, w x hh (its strip at its foot, head over it), where the family put it for the board where it is: clear of it. */
    private void onScreen(int w, int hh, int head) {
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0) return;
        boolean top = boardAtTop();
        String place = BoardPrefs.notifyPlace(getContext(), top);
        int[] at = com.gathin.broadcast.PopUps.at(place, sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(), w, hh);
        // One turning over in place (a VAR check into its decision, taller with its explanation): its strip stays where it
        // was when there is room under it.
        LayoutParams was = (LayoutParams) drop.getLayoutParams();
        int my = Math.round(sh * com.gathin.broadcast.PopUps.SAFE);
        if (turningOver && drop.isOut() && drop.detached() && was.height > 0 && was.height < hh && was.topMargin + hh <= sh - my
                && !com.gathin.broadcast.PopUps.overlaps(at[0], was.topMargin, w, hh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height())) {
            at[1] = was.topMargin;
        }
        drop.detach(true, com.gathin.broadcast.PopUps.slidesUp(at[1] + head, hh - head, sh), Motion.light());
        drop.unfoldFrom(com.gathin.broadcast.PopUps.unfoldsFromRight(place, top, at[0], w, sw));
        size(drop, w, hh, at[0], at[1]);
    }

    /** Where the pop-up out now is on the screen (tests): empty when none is up. */
    Rect popAt() {
        Rect r = new Rect();
        if (!drop.isOut() || !drop.detached()) return r;
        LayoutParams l = (LayoutParams) drop.getLayoutParams();
        r.set(l.leftMargin, l.topMargin, l.leftMargin + l.width, l.topMargin + l.height);
        return r;
    }

    /** Where the board is on the screen, its edge round it (tests). */
    Rect boardBox() {
        return new Rect(boardRect);
    }

    /** How far the pop-outs' near end tucks under the board (tests). */
    int dropTuck() {
        return tuck;
    }

    /** Tiles: how far a player's cut-out stands up above the pop-out (the room above it on the screen; 0 for the other looks). */
    private int dropHead(int stripTop, float stripH) {
        return com.gathin.broadcast.TilesBoard.standUp(stripH, stripTop);
    }

    private int dropHead() {
        if (bug.kind() != com.gathin.broadcast.CompBug.Kind.TILES) return 0;
        LayoutParams b = (LayoutParams) bug.getLayoutParams();
        com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join((b.height - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL);
        return dropHead(b.topMargin + edge + Math.round(j.top), j.height);
    }

    /** The pop-out's height beside a board bh high: the board's, or a Tiles board's middle panel's. */
    private int dropHeight(int bh) {
        if (bug.kind() != com.gathin.broadcast.CompBug.Kind.TILES) return bh;
        return Math.round(com.gathin.broadcast.TilesBoard.join((bh - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL).height);
    }

    /** What slides out w wide, as high as the board and beside it, its near end tucked under it. */
    // ---- the stats beside the board (BoardStatsRun) -----------------------------------------------------------------

    /** The game's summary as last read (for the stats beside the board). */
    private Espn.Summary lastSummary;
    /** The stats group the menu's "Stats to show" is on (SideStats.GROUPS). */
    private int statPick;

    /** What the stats beside the board ask of it. */
    private final BoardStatsRun.Host statsHost = new BoardStatsRun.Host() {
        @Override
        public Game game() {
            return game;
        }

        @Override
        public boolean boardUp() {
            return up && boardThere() && BoardPrefs.on(getContext()) && !bug.closing();
        }

        @Override
        public boolean sideBusy() {
            return dropping || drop.isOut() || !drops.isEmpty() || lineupsOut() || ticker.cardUp();
        }

        @Override
        public boolean pageUp() {
            return BoardLayer.this.pageUp(SystemClock.uptimeMillis()) || restartWaiting();
        }

        @Override
        public com.gathin.broadcast.AsSeen.Picture picture() {
            return picture;
        }

        @Override
        public int minute() {
            com.gathin.broadcast.AsSeen.Picture p = picture;
            return p == null || p.secs < 0 ? -1 : p.secs / 60;
        }

        @Override
        public Espn.Summary summary() {
            return lastSummary;
        }

        @Override
        public void out(List<String[]> pick) {
            statsOut(pick, false);
        }

        @Override
        public void outQuick(List<String[]> pick) {
            statsOut(pick, true);
        }

        @Override
        public boolean broadcastLook() {
            return broadcastPops();
        }

        @Override
        public void face(String name, String club, java.util.function.Consumer<android.graphics.Bitmap> then) {
            if (name == null || name.isEmpty()) return;
            android.graphics.Bitmap ready = com.gathin.broadcast.LineupPhotos.inMemory(null, name, club);
            if (ready != null) {
                then.accept(ready);
                return;
            }
            if (noNetwork()) return;
            android.content.Context c = getContext().getApplicationContext();
            Exec.io(() -> {
                android.graphics.Bitmap b = null;
                try {
                    b = photoOf(c, name, club, null);
                } catch (RuntimeException ignored) {
                    // his initials then
                }
                android.graphics.Bitmap got = b;
                if (got != null) Exec.main(() -> then.accept(got));
            });
        }
    };

    // ---- the story cards (BoardStories) ------------------------------------------------------------------------------

    /** What the story cards ask of the board. */
    private final BoardStories.Host storiesHost = new BoardStories.Host() {
        @Override public Game game() {
            return game;
        }

        @Override public String popPlace() {
            return BoardPrefs.notifyPlace(getContext(), boardAtTop());
        }

        @Override public boolean boardUp() {
            return up && boardThere() && BoardPrefs.on(getContext()) && !bug.closing();
        }

        @Override public boolean clear() {
            return started && !covered && BoardLayer.this.clear() && !menu.open && !editor.open && moving == 0 && !centreOpen();
        }

        @Override public boolean busy() {
            long t = SystemClock.uptimeMillis();
            return pageUp(t) || restartWaiting() || popupShowing() || statsRun.view.isOut() || dropping || drop.isOut() || !drops.isEmpty()
                    || lineupsOut() || ftDue != null && !stories.holdsFullTime(ftDue.g.id) || comingUp.busy();
        }

        @Override public com.gathin.broadcast.AsSeen.Picture picture() {
            return picture;
        }

        @Override public Espn.Summary summary() {
            return lastSummary;
        }

        @Override public Rect board() {
            return up && bug.getVisibility() == VISIBLE ? new Rect(boardRect) : new Rect();
        }

        @Override public int width() {
            return getWidth();
        }

        @Override public int height() {
            return getHeight();
        }

        @Override public com.gathin.broadcast.StoryArt.Look look() {
            BoardBug.StripLook s = bug.stripLook();
            Game g = game;
            return com.gathin.broadcast.StoryArt.Look.of(s.ground, s.ink, s.dim, s.block, s.light,
                    kit(g == null ? null : g.homeColor, 0xFFC8102E), kit(g == null ? null : g.awayColor, 0xFF1B3F8F));
        }

        @Override public android.graphics.Bitmap crest(boolean home) {
            return home ? crestHome : crestAway;
        }

        @Override public android.graphics.Bitmap compLogo() {
            return compPic;
        }

        @Override public com.gathin.broadcast.LivePopUpView.Sound sound(String kind) {
            // the live table is a detailed panel: the pop-up sound chosen for those (Rush by default), in and out
            if (!com.gathin.broadcast.Stories.TABLE.equals(kind)) return null;
            Context c = getContext();
            return in -> {
                if (BoardPrefs.swishOn(c)) Sfx.play(c, BoardPrefs.popSfx(c, true, in), 0f, popupGain(Sfx.level));
            };
        }

        @Override public void face(String name, String club, String id, java.util.function.Consumer<android.graphics.Bitmap> then) {
            android.graphics.Bitmap ready = com.gathin.broadcast.LineupPhotos.inMemory(id, name, club);
            if (ready != null) {
                then.accept(ready);
                return;
            }
            if ((name == null || name.isEmpty()) && (id == null || id.isEmpty()) || noNetwork()) {
                then.accept(null);
                return;
            }
            android.content.Context c = getContext().getApplicationContext();
            Exec.io(() -> {
                android.graphics.Bitmap b = null;
                try {
                    b = photoOf(c, name, club, id == null || id.isEmpty() ? null : id);
                } catch (RuntimeException ignored) {
                    // his initials then
                }
                android.graphics.Bitmap got = b;
                Exec.main(() -> then.accept(got));
            });
        }

        @Override public void place(com.gathin.broadcast.StoryView v, int x, int y, int w, int hh) {
            size(v, w, hh, x, y);
        }

        @Override public boolean still() {
            return Motion.light();
        }
    };

    // ---- Coming up (BoardComingUp) -------------------------------------------------------------------------------------

    /** What Coming up asks of the board. */
    private final BoardComingUp.Host comingUpHost = new BoardComingUp.Host() {
        @Override public Game game() {
            return game;
        }

        @Override public boolean clear() {
            return started && !covered && BoardLayer.this.clear() && !menu.open && !editor.open && moving == 0 && !centreOpen()
                    && !picks.panel.open && !card.asking;
        }

        @Override public boolean busy() {
            long t = SystemClock.uptimeMillis();
            return pageUp(t) || restartWaiting() || popupShowing() || statsRun.view.isOut() || dropping || drop.isOut() || !drops.isEmpty()
                    || lineupsBar != null || ftDue != null || stories.busy() || drop.showingLineups();
        }

        @Override public Channel playing() {
            return ch;
        }

        @Override public com.gathin.broadcast.ComingUpCollageView.Place place() {
            return collagePlace;
        }
    };

    /** The collage poster's place: the family's pop-up place for the board where it is, clear of it (PopUps.at). */
    private final com.gathin.broadcast.ComingUpCollageView.Place collagePlace = new com.gathin.broadcast.ComingUpCollageView.Place() {
        @Override public int frameHeight() {
            return getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        }

        @Override public int[] at(int w, int h) {
            int sw = getWidth(), sh = getHeight();
            if (sw <= 0 || sh <= 0) return new int[]{0, 0};
            return com.gathin.broadcast.PopUps.at(BoardPrefs.notifyPlace(getContext(), boardAtTop()), sw, sh, boardRect.left, boardRect.top,
                    boardRect.width(), boardRect.height(), w, h);
        }
    };

    /** Each second: Coming up when its time has come (never the board's own second if it fails). */
    private void comingUpTick(long now) {
        try {
            comingUp.tick(now);
        } catch (RuntimeException e) {
            Exec.trouble(e);
            comingUp.gone();
        }
    }

    /** Each second: the story card whose time has come (never the board's own second if it fails). */
    private void storiesTick(long now) {
        try {
            stories.tick(now);
        } catch (RuntimeException e) {
            Exec.trouble(e);
            stories.gone();
        }
    }

    // ---- the fixture poster, the match card's reveal in the classic card's place (FixturePoster) -----------------------

    /** The poster made ahead (off the main thread) and taken at the moment. */
    private final com.gathin.broadcast.FixturePosters.Run posters;
    /** The poster playing over the picture (null: none), and its bitmaps, let go once it has gone. */
    private com.gathin.broadcast.FixturePosterView posterView;
    private com.gathin.broadcast.FixturePoster posterPlaying;
    /** The poster taken at the match card's moment, waiting to go up in its place (cardStep). */
    private com.gathin.broadcast.FixturePoster cardPoster;

    private boolean posterUp() {
        return posterView != null && posterView.playing();
    }

    /**
     * Each second: the poster made ahead for the game on the board (from FixturePosters.BUILD_MS before kick-off, kept for
     * half and full time), only while it is wanted (the scoreboard and its match card on, "Fixture poster" the card reveal). What it
     * needs is copied here, its pictures fetched and its bitmaps made off the main thread (FixturePosters.Run).
     */
    private void posterTick(long now) {
        Context c = getContext();
        Game g = game;
        String reveal = BoardPrefs.cardReveal(c);
        boolean wanted = g != null && g.id != null && matchCardWanted() && com.gathin.broadcast.FixturePosters.poster(reveal);
        if (!wanted) {
            posters.tick(null, false, false, 0, false, false, 0, -1, 0, 0, now);
            return;
        }
        com.gathin.broadcast.AsSeen.Picture p = picture;
        int st = p == null ? -1 : p.state;
        boolean pre = g.state == Game.PRE, over = st == com.gathin.broadcast.AsSeen.OVER || g.state == Game.POST;
        long toKick = g.kickoff - now;
        int minute = p == null || p.secs < 0 ? -1 : p.secs / 60;
        com.gathin.broadcast.FixturePosters.Inputs in = com.gathin.broadcast.FixturePosters.buildDue(pre, toKick) ? posterInputs(g, reveal, true) : null;
        posters.tick(in, true, pre, toKick, st == com.gathin.broadcast.AsSeen.BREAK || g.halftime, over, periodOf(g), minute,
                getWidth(), getHeight(), now);
    }

    /**
     * What a game's poster is made from, copied on the main thread for the builder: the match, its look, the channel it
     * is watched on (its logo), the ground's town; the line-ups as read only for the board's own game (mine), another
     * game's poster (the preview's, with no match on the channel) from the clubs' squads.
     */
    private com.gathin.broadcast.FixturePosters.Inputs posterInputs(Game g, String look, boolean mine) {
        com.gathin.broadcast.FixturePosters.Inputs in = new com.gathin.broadcast.FixturePosters.Inputs();
        in.gameId = g.id;
        in.match = match(g);
        in.espnLeague = g.slug == null || g.slug.isEmpty() ? "" : "soccer/" + g.slug;
        in.kind = com.gathin.broadcast.CompBug.forGame(g.slug, g.leagueName);
        if (mine) {
            in.homeLineup.addAll(com.gathin.broadcast.FixturePosters.lineup(espnHome, Espn.P_NAME, Espn.P_POSITION, Espn.P_STARTER, Espn.P_PLACE, Espn.P_ID));
            in.awayLineup.addAll(com.gathin.broadcast.FixturePosters.lineup(espnAway, Espn.P_NAME, Espn.P_POSITION, Espn.P_STARTER, Espn.P_PLACE, Espn.P_ID));
        }
        in.fotmob = () -> FotMob.detailsFor(g);
        // a matchday look's poster: its look, the channel it is watched on (its logo), the ground's town
        in.look = look;
        Channel on = ch;
        in.channel = on == null || on.name == null ? "" : on.name;
        in.channelLogoUrl = on == null || on.logo == null ? "" : on.logo;
        in.city = g.city == null ? "" : g.city;
        return in;
    }

    // ---- the card's preview (the menu's Preview card) ----------------------------------------------------------------

    /** The moment the preview plays at (the menu's Preview card: Left and Right); not kept between launches. */
    private String previewSlot = com.gathin.broadcast.FixturePosters.PRE;
    /** A preview being made or played; each its own (one let go drops what comes back for it). */
    private boolean previewOn;
    private int previewGen;
    /** The menu's line it was asked from: the menu comes back on it once the card has gone (-1: none). */
    private int previewFrom = -1;
    /** With no match on the channel: football is looked for today, then this many days ahead. */
    static final int PREVIEW_DAYS = 5;

    // ---- the menu's tries (BoardMenu.tryOf): OK plays the real thing over the picture, then the menu again --------------

    /** How long a try stays in sight when nothing of its own ends it: the board or the cover, a goal's animation; the most any waits. */
    static final long TRY_LOOK_MS = 5_000L, TRY_GOAL_MS = 6_500L, TRY_COMING_MS = 45_000L, TRY_MOST_MS = 30_000L;
    /** A try playing (each its own: one let go drops what comes back for it), the line it was asked from, what takes it away. */
    private boolean tryOn;
    private int tryGen, tryFrom = -1;
    private Runnable tryEnd;
    /** The sample pop-ups in turn (a goal, a card, a substitution), and the kick-off and goal pop-ups' (kick-off, then a goal). */
    private int tryTurn, tryPopTurn;
    /** What a try could not show, said on its line as the menu comes back ("" for nothing), and the line it is said on. */
    private String tryNote = "";
    private int tryNoteLine = -1;
    /** The logo cover held up by its try, whatever its switches say. */
    private boolean tryLogo;
    /** The sample board of a try with no match on the channel (made-up clubs), over the picture for its few seconds. */
    private BoardBug tryBug;

    /** Whether one of the menu's tries is playing over the picture: the card's preview waits for it. */
    private boolean trying() {
        return tryOn;
    }

    /** Pure: the sample pop-up tried in its turn: a goal, a yellow card, a substitution, round again. */
    static TrySamples.Moment trySample(int turn) {
        switch (Math.floorMod(turn, 3)) {
            case 0: return TrySamples.Moment.GOAL_HOME;
            case 1: return TrySamples.Moment.YELLOW;
            default: return TrySamples.Moment.SUB;
        }
    }

    /** Pure: the kick-off and goal pop-ups' moment tried in its turn: the kick-off, then a goal ("restart"), round again. */
    static String tryPopKind(int turn) {
        return Math.floorMod(turn, 2) == 0 ? "kickoff" : "restart";
    }

    /** OK on a line that tries something: the menu away, it plays as it really would, the menu back on the line. */
    private void tryPlay(int line) {
        if (previewOn || tryOn) return;
        tryNote = "";
        tryNoteLine = -1;
        menu.close();
        switch (BoardMenu.tryOf(line)) {
            case BoardMenu.T_BOARD: tryBoard(line, false); break;
            case BoardMenu.T_GOAL: tryBoard(line, true); break;
            case BoardMenu.T_ALERT: tryAlert(line); break;
            case BoardMenu.T_POPUP: tryPopup(line); break;
            case BoardMenu.T_LOGO: tryCover(line); break;
            case BoardMenu.T_COMING: tryComing(line); break;
            default: tryBack(line); break;
        }
    }

    /** A try under way from line `from`, away after ms at the latest (end takes what it put up away). */
    private int tryStart(int from, long ms, Runnable end) {
        tryOn = true;
        int gen = ++tryGen;
        tryFrom = from;
        tryEnd = end;
        h.postDelayed(() -> tryDone(gen), ms);
        return gen;
    }

    /** The try has played: what it put up taken away, the menu back on the line it was asked from. */
    private void tryDone(int gen) {
        if (gen != tryGen || !tryOn) return;
        tryOn = false;
        Runnable end = tryEnd;
        tryEnd = null;
        if (end != null) end.run();
        int from = tryFrom;
        tryFrom = -1;
        tryBack(from);
    }

    /** The menu back on a line (unless something else has the screen now). */
    private void tryBack(int from) {
        if (from < 0 || !started || covered || menu.open || editor.open || moving != 0) return;
        resetEvery = false;
        menu.show();
        menu.at = from;
        menu.refresh();
    }

    /** The try taken away now (Back: the menu again; the board going or a real moment coming: not). */
    private void tryStop(boolean menuBack) {
        if (!tryOn) return;
        if (menuBack) {
            tryDone(tryGen);
            return;
        }
        tryOn = false;
        tryGen++;
        tryFrom = -1;
        Runnable end = tryEnd;
        tryEnd = null;
        if (end != null) end.run();
    }

    /** A try that cannot play: said on its line, the menu back at once. */
    private void tryNone(int from, String why) {
        tryNote = why;
        tryNoteLine = from;
        tryBack(from);
    }

    /** A try that could not play after all (gen's): what it put up away, said on its line, the menu back. */
    private void tryFail(int gen, String why) {
        if (gen != tryGen || !tryOn) return;
        int line = tryFrom;
        tryStop(false);
        card.away();
        tryNone(line, why);
    }

    /**
     * The scoreboard tried: the match's own board coming in again in the style and size chosen (goal: its goal animation
     * and sound, as a goal brings them); with the board not up (no match on the channel, or the scoreboard off) a board
     * in its place for those seconds: the match's, else made-up clubs.
     */
    private void tryBoard(int from, boolean goal) {
        Context c = getContext();
        if (popupShowing() || !clear()) {
            tryNone(from, "Can't show it just now");
            return;
        }
        boolean real = game != null && up && bug.getVisibility() == VISIBLE && BoardPrefs.on(c) && !bug.closing();
        BoardBug b = real ? bug : sampleBug();
        if (b == null) {
            tryNone(from, "Can't show it just now");
            return;
        }
        b.shownAt(goal ? 1f : 0f);
        if (!goal) b.open();
        long ms = TRY_LOOK_MS;
        if (goal) {
            b.goalLook(BoardPrefs.goalLook(c));
            b.goal(1);
            if (!Exec.inline) {
                try {
                    Sfx.goal(c, BoardPrefs.goalSound(c));
                } catch (RuntimeException e) {
                    Exec.trouble(e);
                }
            }
            ms = Math.max(TRY_LOOK_MS, BoardBug.goalMs(b.goalSetNow()) + 1_200L);
        }
        tryStart(from, ms, this::endTryBug);
    }

    /** A board over the picture where the board goes (the style, the saved board and the size chosen); null with no room. */
    private BoardBug sampleBug() {
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0) return null;
        endTryBug();
        Context c = getContext();
        BoardBug b = new BoardBug(c);
        if (shownCustom != null) b.custom(shownCustom);
        else b.style(BoardPrefs.style(c));
        Game g = game;
        BoardBug.Look l = bug.look();
        if (g != null && l != null && !l.home.isEmpty()) {
            b.game(g.id);
            b.competition(g.slug, boardComp(g));
            b.names(full(g.homeFull, g.homeName), full(g.awayFull, g.awayName));
            b.clubNames(g.homeFull, g.homeName, g.awayFull, g.awayName);
            b.teams(g.homeId, g.awayId);
            b.crests(g.homeLogo != null || g.awayLogo != null);
            b.images(crestHome, crestAway, compPic);
            b.set(l);
        } else {
            b.competition(null, null);
            b.names("Home", "Away");
            b.crests(false);
            b.images(null, null, null);
            b.set(sampleLook());
        }
        b.goalLook(BoardPrefs.goalLook(c));
        int e = Math.max(2, Math.round(2f * sw / 1920f));
        b.inset(e);
        int[] at = placeOf(place(), sw, sh, b.tall(), b::natural);
        LayoutParams lp = new LayoutParams(at[2] + 2 * e, at[3] + 2 * e);
        lp.leftMargin = at[0] - e;
        lp.topMargin = at[1] - e;
        addView(b, Math.max(0, indexOfChild(bug)) + 1, lp);
        tryBug = b;
        return b;
    }

    private void endTryBug() {
        BoardBug b = tryBug;
        tryBug = null;
        if (b != null) removeView(b);
    }

    /**
     * A sample pop-up (a goal, a card, a substitution in turn, made-up names) where the pop-ups go now: out of the board,
     * or on the screen in the place, size and look chosen (with no board up: on the screen, as a real one would be).
     */
    private void tryAlert(int from) {
        Context c = getContext();
        // (as nextDrop has it: out of the board, or on the screen with none; nowhere with the scoreboard off)
        if (!up && !(!covered && !(game != null && wantBase) && BoardPrefs.on(c))) {
            tryNone(from, BoardPrefs.on(c) ? "Can't show it just now" : "Pop-ups show with the scoreboard on");
            return;
        }
        BoardDrop.Drop d = sampleDrop(trySample(tryTurn++));
        int gen = tryStart(from, TRY_MOST_MS, () -> {
            // not out yet (the board was busy): never after the menu is back; out: folded away
            if (drops.remove(d)) queuedAt.remove(d);
            else if (drop.showing() == d) hideDrop();
        });
        queuedAt.put(d, System.currentTimeMillis());
        drops.addLast(d);
        if (!dropping) nextDrop();
        tryWatchDrop(gen, d);
    }

    /** Each half second while a tried alert waits or is out: once it has gone, the menu again. */
    private void tryWatchDrop(int gen, BoardDrop.Drop d) {
        h.postDelayed(() -> {
            if (gen != tryGen || !tryOn) return;
            if (!drops.contains(d) && drop.showing() != d) {
                tryDone(gen);
                return;
            }
            tryWatchDrop(gen, d);
        }, 500L);
    }

    /** A sample alert in the match's colours (the try's own with no match): never queued as a real one, never the game's own. */
    private BoardDrop.Drop sampleDrop(TrySamples.Moment m) {
        BoardDrop.Drop d;
        int px = Math.max(64, Ui.px(160));
        boolean none = game == null;
        switch (m) {
            case YELLOW:
                d = own("YELLOW CARD", BoardPrefs.YELLOW);
                d.side = 2;
                d.line = TrySamples.BOOKED + " 67'";
                d.title = d.line;
                break;
            case SUB:
                d = own("SUBSTITUTION", SUB);
                d.side = 1;
                d.subs = SubsPage.of(TrySamples.subRows("home"));
                d.title = String.join(", ", d.subs.on);
                d.line = d.subs.minute;
                break;
            default:
                d = own("GOAL", GOAL);
                d.side = 1;
                d.line = TrySamples.SCORER + " 67'";
                d.title = d.line;
                break;
        }
        // (not the board's game's: no line of its stats after it, none of its facts said in it)
        d.gameId = TrySamples.GAME_ID;
        if (none) {
            d.homeColour = 0xFF1E5BB8;
            d.awayColour = 0xFFC8102E;
        }
        if (d.subs != null) {
            d.subs.colour = d.homeColour;
            if (d.subs.onFaces.length > 0) d.subs.onFaces[0] = TrySamples.player(d.homeColour, px);
        } else if ("GOAL".equals(d.chip)) {
            d.photo = TrySamples.player(d.homeColour, px);
        }
        d.what = d.chip + " " + d.title;
        d.checked = true;
        return d;
    }

    /**
     * The kick-off and goal pop-up tried in the style chosen (the kick-off, then a goal, in turn): for the match on the
     * channel as its moments play it (a made-up scorer); a card poster's look as the card preview chooses (the match's
     * own when the look can be made for it, else a fixture there is artwork for, said as an example). With no match on
     * the channel only the posters can play (the other styles fold into the match's board).
     */
    private void tryPopup(int from) {
        Context c = getContext();
        Game g = game;
        String style = BoardPrefs.popupStyle(c);
        if (com.gathin.broadcast.PopLooks.OFF.equals(style)) {
            tryNone(from, "They are off: choose a look first");
            return;
        }
        if (popupShowing() || !clear()) {
            tryNone(from, "Can't show it just now");
            return;
        }
        String kind = tryPopKind(tryPopTurn++);
        if (com.gathin.broadcast.PosterPops.isPoster(style)) {
            tryPosterPop(from, com.gathin.broadcast.PosterPops.look(style), kind);
            return;
        }
        if (g == null || !up || !BoardPrefs.on(c)) {
            tryNone(from, "This look shows with a match on the channel");
            return;
        }
        boolean goal = "restart".equals(kind);
        if (com.gathin.broadcast.LivePopUpPlates.plateFor(style, com.gathin.broadcast.LivePopUpPlates.FOOTBALL) != null) {
            tryPlate(from, g, kind, style);
            return;
        }
        int gen = tryStart(from, TRY_MOST_MS, this::tryPopEnd);
        popupNow(g, kind, sampleScore(g, kind), goal ? TrySamples.SCORER : "", goal ? "67'" : "", true);
        tryWatchPop(gen, SystemClock.uptimeMillis());
    }

    /** Pure: the score a tried pop-up shows: nil-nil at kick-off, a home goal more than the game's for a goal. */
    static int[] sampleScore(Game g, String kind) {
        if (g == null || "kickoff".equals(kind)) return new int[]{0, 0};
        return new int[]{Math.max(0, g.homeScore) + 1, Math.max(0, g.awayScore)};
    }

    /** Pure: the made-up goal a tried pop-up shows for g: the home side's, by the samples' scorer (no one's photo); null at kick-off. */
    static GoalInfo sampleGoal(Game g, String kind) {
        if (g == null || !"restart".equals(kind)) return null;
        GoalInfo gi = new GoalInfo();
        gi.game = nz(g.id);
        gi.side = 1;
        gi.name = TrySamples.SCORER;
        gi.minute = "67'";
        return gi;
    }

    /** A tried pop-up taken away with its try (Back, the board going, a real moment's coming). */
    private void tryPopEnd() {
        endPlate();
        endGoalPop();
        endPageBack();
        if (popup != null && !popup.isOver()) popup.back();
    }

    /** Each half second while a tried pop-up plays: once it has come and gone (or never came), the menu again. */
    private void tryWatchPop(int gen, long since) {
        h.postDelayed(() -> {
            if (gen != tryGen || !tryOn) return;
            boolean out = popupShowing() || pageBack != null;
            if (!out && SystemClock.uptimeMillis() - since > 1_500L) {
                tryDone(gen);
                return;
            }
            tryWatchPop(gen, since);
        }, 500L);
    }

    /** One of the live plates as the tried pop-up: made now with the made-up goal, shown as at its moments. */
    private void tryPlate(int from, Game g, String kind, String style) {
        Context c = getContext();
        int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
        int[] size = com.gathin.broadcast.LivePopUpPlates.size(style, sw, sh, false);
        if (size[0] <= 0 || size[1] <= 0) {
            tryNone(from, "Can't show it just now");
            return;
        }
        boolean goal = "restart".equals(kind), still = Motion.light();
        BoardBug.Look l = bug.look();
        Channel chn = plateChannel();
        com.gathin.broadcast.LivePopUps.Ask a = plateAsk(g, kind, sampleScore(g, kind), goal ? TrySamples.SCORER : "", goal ? "67'" : "", style,
                sampleGoal(g, kind), l.live ? l.clock : "", chn == null ? "" : chn.name, chn == null ? "" : chn.logo);
        a.width = size[0];
        a.homeCrest = crestHome;
        a.awayCrest = crestAway;
        a.compLogo = compPic;
        int gen = tryStart(from, TRY_MOST_MS, this::tryPopEnd);
        plateMaking = true;
        plateMakingAt = SystemClock.uptimeMillis();
        Exec.io(() -> {
            Bitmap made = null;
            try {
                made = com.gathin.broadcast.LivePopUps.make(c, a);
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            Bitmap got = made;
            Exec.main(() -> {
                if (gen != tryGen || !tryOn) {
                    if (got != null) got.recycle();
                    return;
                }
                plateMaking = false;
                if (got == null || popupShowing()) {
                    if (got != null) got.recycle();
                    tryFail(gen, got == null ? "It could not be made just now" : "Can't show it just now");
                    return;
                }
                showPlate(got, kind, still, false);
                tryWatchPop(gen, SystemClock.uptimeMillis());
            });
        });
    }

    /**
     * A card poster's look as the tried pop-up: its picture made now (the try does not wait for kick-off), for the match
     * on the channel when the look can be made for it, else a fixture the artwork has in that look (an example, said so
     * on the line), else the look the match really gets; composed and shown as at a real moment.
     */
    private void tryPosterPop(int from, String look, String kind) {
        Context c = getContext();
        Context app = c.getApplicationContext();
        Game g = game;
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0) {
            tryNone(from, "Can't show it just now");
            return;
        }
        float scale = com.gathin.broadcast.PosterPops.scale(BoardPrefs.notifySize(c));
        String place = BoardPrefs.notifyPlace(c, boardAtTop());
        android.graphics.Rect board = new android.graphics.Rect(boardRect);
        com.gathin.broadcast.FixturePosters.Inputs mine = g == null ? null : posterInputs(g, look, true);
        com.gathin.broadcast.PosterPreviews.Match picked = g == null ? null : previewMatch(g);
        String channel = ch == null || ch.name == null ? "" : ch.name, logoUrl = ch == null || ch.logo == null ? "" : ch.logo;
        boolean goal = "restart".equals(kind), still = Motion.light();
        int[] own = sampleScore(g, kind), other = goal ? new int[]{1, 0} : new int[]{0, 0};
        int gen = tryStart(from, TRY_MOST_MS, this::tryPopEnd);
        int[] tryMotion = {com.gathin.broadcast.LivePopUpView.RISE, 0};
        card.hold("Pop-up", "Making the poster…");
        com.gathin.broadcast.FixturePosters.worker().execute(() -> {
            Bitmap made = null;
            String[] note = null;
            try {
                PosterShot shot = posterShot(app, look, picked, mine, channel, logoUrl, sw, sh, scale);
                com.gathin.broadcast.PosterPops.Still got = shot == null ? null : shot.still;
                String[] names = shot == null ? null : shot.names;
                if (shot != null) note = shot.note;
                if (got != null) {
                    int[] box = com.gathin.broadcast.PosterPops.fit(place, got.aspect(), sw, sh, board.left, board.top, board.width(), board.height(), scale, false);
                    boolean example = names != null;
                    int[] sc = example ? other : own;
                    com.gathin.broadcast.PosterPops.Words w = com.gathin.broadcast.PosterPops.words(kind,
                            example ? names[0] : g == null ? "" : full(g.homeName, g.home), example ? names[1] : g == null ? "" : full(g.awayName, g.away),
                            example || g == null ? "" : nz(g.home), example || g == null ? "" : nz(g.away), sc[0], sc[1],
                            goal ? TrySamples.SCORER : "", "", goal ? "67'" : "", example || g == null ? "" : boardComp(g));
                    if (box != null) {
                        String[] cr = shot.crests;
                        if (!example && mine != null && cr[0].isEmpty() && cr[1].isEmpty()) cr = new String[]{nz(mine.match.homeCrestUrl), nz(mine.match.awayCrestUrl)};
                        int[] shades = example || g == null ? null : com.gathin.broadcast.BroadcastPop.shades(nz(g.slug), boardComp(g));
                        made = com.gathin.broadcast.PosterPops.compose(app, got.picture, w, com.gathin.broadcast.PosterPops.crest(app, cr[0]),
                                com.gathin.broadcast.PosterPops.crest(app, cr[1]), shades, box[2], box[3], box[4]);
                        tryMotion[0] = com.gathin.broadcast.PosterPops.motion(got.look);
                        tryMotion[1] = box[4];
                    }
                    got.recycle();
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            Bitmap card0 = made;
            String[] say = note;
            Exec.main(() -> {
                if (gen != tryGen || !tryOn) {
                    if (card0 != null) card0.recycle();
                    return;
                }
                card.away();
                if (card0 == null || popupShowing()) {
                    if (card0 != null) card0.recycle();
                    tryFail(gen, card0 == null ? "No poster could be made just now" : "Can't show it just now");
                    return;
                }
                if (say != null && say.length > 1) {
                    tryNote = previewLine(say);
                    tryNoteLine = tryFrom;
                }
                posterMotion = tryMotion[0];
                posterBand = tryMotion[1];
                showPlate(card0, kind, still, true);
                tryWatchPop(gen, SystemClock.uptimeMillis());
            });
        });
    }

    /**
     * The logo cover tried: up over the channel's logo for a few seconds in the look and with the parts chosen, whatever
     * its switches say (a channel that keeps its own logo has none to show).
     */
    private void tryCover(int from) {
        Context c = getContext();
        String look = BoardPrefs.logoLookHere(c, chKey);
        if (BoardPrefs.LEAVE.equals(look)) {
            tryNone(from, "This channel keeps its own logo");
            return;
        }
        if (getWidth() <= 0 || !clear()) {
            tryNone(from, "Can't show it just now");
            return;
        }
        logo.look = look;
        logoParts(logo.parts);
        tryLogo = true;
        layoutAll();
        logoUp(true);
        logo.invalidate();
        tryStart(from, TRY_LOOK_MS, () -> {
            tryLogo = false;
            // as its switches have it again
            logoUp(game != null && BoardPrefs.logoOn(getContext()) && logo.getVisibility() == VISIBLE && up);
        });
    }

    /** The Coming up panels tried now in the look chosen (the games on the family's channels, read as at its moments). */
    private void tryComing(int from) {
        if (comingUp.busy() || !clear()) {
            tryNone(from, "Can't show it just now");
            return;
        }
        int gen = tryStart(from, TRY_COMING_MS, () -> {
            comingUp.tryOver();
            comingUp.gone();
        });
        comingUp.tryNow(() -> tryFail(gen, "No games coming up on your channels to show"), () -> tryDone(gen));
    }

    /** The preview's walk down what it tries (PosterPreviews.Walk), let go with the preview. */
    private com.gathin.broadcast.PosterPreviews.Walk previewWalk;
    /** What the last preview said beside its card (its note in one line), for the menu's row as it comes back; "" for nothing. */
    private String previewSaid = "";

    /**
     * The card over the picture now, as it comes at its moments (the family: "a setting where I can preview the card
     * posters and they'll come up on screen"): in the look Card reveal has, at the moment the menu's line has. The look
     * chosen is shown whenever any picture for it exists (the family: "The preview card isn't showing the sofa look even
     * though I've selected that I wanted to see it"): the match on the channel (else the best of the day's football,
     * FixturePosters.previewRank, else the next days'), another of those with artwork in the look, an example from the
     * artwork itself (PosterPreviews.plan); only then what the moment itself would show for the match: the next look
     * that can be made, the fixture poster, the classic card. The note says when it is an example or not the look chosen.
     * Its stats do not follow, and the match's own moments are not touched (FixturePosters.Run.preview). Back takes it away.
     */
    private void previewCard(int from) {
        if (trying()) return;
        if (previewOn || posterPlaying != null || cardDue != null || cardMaking || cardView.busy()) {
            card.note("A card is on its way", "Preview it once it has gone");
            return;
        }
        if (getWidth() <= 0 || getHeight() <= 0) return;
        previewOn = true;
        previewFrom = from;
        previewSaid = "";
        int gen = ++previewGen;
        Game on = game;
        Context app = getContext().getApplicationContext();
        String reveal = BoardPrefs.cardReveal(app);
        boolean poster = com.gathin.broadcast.FixturePosters.poster(reveal);
        if (on != null && !poster) {
            previewClassic(on, gen, null);
            return;
        }
        card.hold(com.gathin.broadcast.PosterPreviews.HEADING, on == null ? "Finding a match to show"
                : com.gathin.broadcast.FixturePosters.words(reveal) + " · " + full(on.homeName, on.home) + " v " + full(on.awayName, on.away));
        com.gathin.broadcast.PosterPreviews.Match mine = on == null ? null : previewMatch(on);
        Exec.io(() -> {
            // the artwork there is (the household's pack, the service's list) and, where another match may be shown, the
            // day's football: both read here, never on the main thread
            com.gathin.broadcast.PosterArt.Manifest m = null;
            if (poster) {
                try {
                    m = com.gathin.broadcast.PosterArt.shared(app).manifest(System.currentTimeMillis());
                } catch (RuntimeException ignored) {
                    // no artwork, then
                }
            }
            List<Game> all = com.gathin.broadcast.PosterPreviews.wantsOthers(reveal, mine, m) ? previewGames() : new ArrayList<>();
            com.gathin.broadcast.PosterArt.Manifest art = m;
            Exec.main(() -> {
                if (gen != previewGen || !previewOn) return;
                previewFor(on != null ? on : previewPick(all, System.currentTimeMillis()), all, art, gen);
            });
        });
    }

    /** Pure: a game as the preview's choice has it (its id, its two sides' ESPN ids). */
    static com.gathin.broadcast.PosterPreviews.Match previewMatch(Game g) {
        return g == null ? null : new com.gathin.broadcast.PosterPreviews.Match(g.id, g.homeId, g.awayId);
    }

    /** Off the main thread: football to preview with when the channel has none: today's, else the next day's that has any. */
    private static List<Game> previewGames() {
        List<Game> out = new ArrayList<>();
        try {
            out.addAll(SportsData.football(5 * 60_000L));
        } catch (RuntimeException ignored) {
            // the next days' then
        }
        for (int d = 1; out.isEmpty() && d <= PREVIEW_DAYS; d++) {
            try {
                for (SportsData.Item it : SportsData.footballOn(d, 30 * 60_000L)) if (it.game != null) out.add(it.game);
            } catch (RuntimeException ignored) {
                // the day after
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
            if (g == null || g.id == null || g.id.isEmpty() || nz(g.homeName).isEmpty() || nz(g.awayName).isEmpty()) continue;
            long rank = com.gathin.broadcast.FixturePosters.previewRank(g.slug, g.state == Game.LIVE, g.state == Game.PRE, g.kickoff - now);
            if (rank < least) {
                least = rank;
                best = g;
            }
        }
        return best;
    }

    /**
     * The preview for the match picked (null: no football found), the day's matches and the artwork read: the classic
     * card when that is the reveal; else the plan walked (PosterPreviews.Walk), each try's poster made off the main thread
     * until one comes up in the look chosen, and what it ends on played with its note.
     */
    private void previewFor(Game g, List<Game> all, com.gathin.broadcast.PosterArt.Manifest art, int gen) {
        Context c = getContext();
        String reveal = BoardPrefs.cardReveal(c), slot = previewSlot;
        if (!com.gathin.broadcast.FixturePosters.poster(reveal)) {
            if (g == null) previewNone();
            else previewClassic(g, gen, null);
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
        card.hold(com.gathin.broadcast.PosterPreviews.HEADING, com.gathin.broadcast.FixturePosters.words(reveal)
                + (g == null ? "" : " · " + full(g.homeName, g.home) + " v " + full(g.awayName, g.away)));
        // never left waiting: the classic card once the posters have had as long as a moment gives one
        postDelayed(() -> {
            if (gen != previewGen || !previewOn || posterPlaying != null || cardView.busy()) return;
            if (previewWalk != null) previewWalk.stop();
            previewWalk = null;
            if (g == null) previewNone();
            else previewClassic(g, gen, com.gathin.broadcast.FixturePosters.previewNote(reveal, com.gathin.broadcast.FixturePosters.CLASSIC));
        }, POSTER_WAIT_MS);
        int sw = getWidth(), sh = getHeight();
        previewWalk = com.gathin.broadcast.PosterPreviews.Walk.start(posters, plan, reveal, sw, sh, e -> {
            if (e.kind == com.gathin.broadcast.PosterPreviews.Try.PICKED) return g == null ? null : posterInputs(g, reveal, g == game);
            if (e.kind == com.gathin.broadcast.PosterPreviews.Try.OTHER) {
                return e.index < 0 || e.index >= all.size() ? null : posterInputs(all.get(e.index), reveal, false);
            }
            // an example from the artwork: its words from its own entry, the channel on now as where it is watched
            com.gathin.broadcast.FixturePosters.Inputs in = com.gathin.broadcast.PosterPreviews.inputs(e, reveal);
            Channel on = ch;
            in.channel = on == null || on.name == null ? "" : on.name;
            in.channelLogoUrl = on == null || on.logo == null ? "" : on.logo;
            return in;
        }, (p, of) -> {
            previewWalk = null;
            if (gen != previewGen || !previewOn || posterPlaying != null || cardView.busy()) {
                if (p != null) p.recycle();
                return;
            }
            if (p == null || !p.fits(getWidth(), getHeight())) {
                if (p != null) p.recycle();
                if (g == null) previewNone();
                else previewClassic(g, gen, com.gathin.broadcast.FixturePosters.previewNote(reveal, com.gathin.broadcast.FixturePosters.CLASSIC));
                return;
            }
            // whose poster it is: the match picked, another of the day's, or the artwork's own example
            Game shown = of.kind == com.gathin.broadcast.PosterPreviews.Try.PICKED ? g
                    : of.kind == com.gathin.broadcast.PosterPreviews.Try.OTHER ? all.get(of.index) : null;
            String[] sides = shown != null ? new String[]{full(shown.homeName, shown.home), full(shown.awayName, shown.away)}
                    : com.gathin.broadcast.PosterPreviews.names(of);
            int[] score = com.gathin.broadcast.FixturePosters.previewScore(slot,
                    shown != null && shown == game && shown.state != Game.PRE ? new int[]{shown.homeScore, shown.awayScore} : null);
            p.setMoment(c, slot, score == null ? -1 : score[0], score == null ? -1 : score[1]);
            previewSay(com.gathin.broadcast.PosterPreviews.note(reveal, p.lookName(), of, sides[0], sides[1]));
            playPoster(p, () -> previewDone(gen));
        });
    }

    /** Nothing to preview with: no football found, and no artwork in the look to show as an example. */
    private void previewNone() {
        previewOn = false;
        previewFrom = -1;
        card.note("No match to preview", "No football found in the next " + PREVIEW_DAYS + " days");
    }

    /**
     * A preview's note as its card comes up (null: nothing to say, the note away): in the note card's bigger, brighter
     * form, held for as long as the card plays (it was easy to miss as a small note gone in a few seconds), and kept in
     * one line for the menu's row as the menu comes back.
     */
    private void previewSay(String[] note) {
        previewSaid = note == null ? "" : previewLine(note);
        if (note == null) card.away();
        else card.tell(note[0], note[1]);
    }

    /** Pure: a preview's note in one line for the menu's row: its line, with its heading before it when that says more than "Card preview". */
    static String previewLine(String[] note) {
        if (note == null || note.length < 2) return "";
        return com.gathin.broadcast.PosterPreviews.HEADING.equals(note[0]) ? note[1] : note[0] + ": " + BoardMenu.lower(note[1]);
    }

    /** The classic card as the preview (the classic chosen, or no poster could be made: note says so), drawn off the main thread. */
    private void previewClassic(Game g, int gen, String[] note) {
        if (gen != previewGen || !previewOn) return;
        boolean mine = g == game;
        com.gathin.broadcast.MatchCard.Card mc = classicOf(g, mine);
        Context app = getContext().getApplicationContext();
        int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
        if (note == null) card.hold("Card preview", "Classic card · " + full(g.homeName, g.home) + " v " + full(g.awayName, g.away));
        Exec.io(() -> {
            com.gathin.broadcast.MatchCard.Frames f = null;
            try {
                if (!mine) {
                    // another game's crests and its competition's logo: fetched here (the board's own are its match's)
                    com.gathin.broadcast.FixturePosters.World w = com.gathin.broadcast.FixturePosters.live(app);
                    mc.homeCrest = w.picture(nz(g.homeLogo), 256);
                    mc.awayCrest = w.picture(nz(g.awayLogo), 256);
                    mc.logo = w.picture(nz(g.leagueLogo), 256);
                }
                f = com.gathin.broadcast.MatchCard.render(app, mc, sw, sh);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none, then
            }
            com.gathin.broadcast.MatchCard.Frames got = f;
            Exec.main(() -> {
                if (gen != previewGen || !previewOn || posterPlaying != null || cardView.busy() || got == null || !got.usable()) {
                    if (got != null) got.recycle();
                    if (gen == previewGen && previewOn && posterPlaying == null && !cardView.busy()) {
                        previewOn = false;
                        card.note("Card preview", "The card couldn't be made just now");
                    }
                    return;
                }
                previewSay(note);
                cardView.play(got, Motion.light(), () -> cardSwish(true), () -> cardSwish(false), () -> previewDone(gen));
            });
        });
    }

    /** The preview has played: the menu back on the line it was asked from, for the next look or moment. */
    private void previewDone(int gen) {
        if (gen != previewGen) return;
        previewOn = false;
        card.away();
        int from = previewFrom;
        previewFrom = -1;
        if (from < 0 || !started || covered || menu.open || editor.open || moving != 0) return;
        resetEvery = false;
        menu.show();
        menu.at = from;
        menu.refresh();
    }

    /** The preview taken away now (Back, or the board going): what is being made let go, what is playing stopped. */
    private void previewStop(boolean menuBack) {
        if (!previewOn) return;
        int gen = ++previewGen;
        if (previewWalk != null) previewWalk.stop();
        previewWalk = null;
        posters.previewGone();
        endPoster();
        cardView.stop();
        card.away();
        if (menuBack) {
            previewDone(gen);
        } else {
            previewOn = false;
            previewFrom = -1;
        }
    }

    /**
     * The fixture poster over the picture in the classic match card's place (taken at the card's moment, its middle set
     * then: the score as the picture shows it), the card's stats straight after it (then). The channel's sound plays on;
     * the swishes on top (the card's own swish).
     */
    private void playPoster(com.gathin.broadcast.FixturePoster p, Runnable then) {
        endPoster();
        posterPlaying = p;
        posterView = new com.gathin.broadcast.FixturePosterView(getContext());
        int at = indexOfChild(cardView);
        addView(posterView, at < 0 ? getChildCount() : at + 1, new LayoutParams(-1, -1));
        posterView.play(p, this::cardSound, () -> {
            endPoster();
            then.run();
        });
    }

    /** The poster away now (if out) and its bitmaps let go. */
    private void endPoster() {
        com.gathin.broadcast.FixturePosterView v = posterView;
        posterView = null;
        if (v != null) {
            v.stop();
            removeView(v);
        }
        com.gathin.broadcast.FixturePoster p = posterPlaying;
        posterPlaying = null;
        if (p != null) p.recycle();
    }

    /** Each second: the stats beside the board, when their time comes. */
    private void statsTick(long now) {
        try {
            posterTick(now);
        } catch (RuntimeException e) {
            // never the board's own second: the classic card at the moment
            posters.gone();
        }
        try {
            popTick(now);
        } catch (RuntimeException e) {
            // nor the pop-ups' picture: the Classic style at the moment
            pops.gone();
        }
        try {
            statsRun.tick(now);
        } catch (RuntimeException e) {
            // never the board's own second: the stats wait for the next one
            statsRun.view.gone();
        }
    }

    /** A goal on the board: the stats out go back in, the goal's own page later (the scorer's season). */
    private void statsGoal(String[] goal, int side, long now) {
        statsRun.goal(game, goal == null ? null : Moments.scorer(goal), side == 1, now);
    }

    /** These stats out beside the board, sized for them, in the board's colours. */
    /** quick: the quick line after a card or a substitution (a quick pop-up for its sound; the stats a detailed one). */
    private void statsOut(List<String[]> pick, boolean quick) {
        Game g = game;
        if (g == null || pick == null || pick.isEmpty()) return;
        // Pop-ups on screen in the broadcast look: the stats as its panels, in line with the pop-ups; the quick line after a
        // card or a substitution is said in that pop-up itself there (quickNote), never as a "Match stats" panel after it.
        if (broadcastPops()) {
            if (!quick) statsPanels(pick, g, false);
            return;
        }
        statsRun.view.colours(kit(g.homeColor, 0xFFC8102E), kit(g.awayColor, 0xFF1B3F8F));
        placeStats(pick);
        statsRun.view.show(pick, quick);
        guard(SystemClock.uptimeMillis());
    }

    /**
     * The stats beside the board as its own pop-outs sit (tucked under its near end, on the side with room), or under it
     * (over it when it is at the foot of the screen), on its left edge, when there is no room beside for them.
     */
    private void placeStats(List<String[]> list) {
        BoardStats v = statsRun.view;
        if (list == null || list.isEmpty() || getWidth() <= 0 || bug.getLayoutParams() == null) return;
        LayoutParams b = (LayoutParams) bug.getLayoutParams();
        // Notifications up on the screen: the stats come out where they do (popStats).
        if (popsOnScreen() && getHeight() > 0 && !boardRect.isEmpty()) {
            popStats(list, dropHeight(b.height));
            return;
        }
        v.place(bug.stripLook(), boardH * TEXT, tuck, sideLeft);
        int need = v.widthFor(list, b.height, Integer.MAX_VALUE / 4);
        if (need <= sideMax || bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
            v.detach(false, false, false);
            int w = Math.min(need, sideMax);
            if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
                com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join((b.height - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL);
                int inset = Math.round(j.tileInset);
                int at = sideLeft ? b.leftMargin + edge + inset : b.leftMargin + b.width - edge - inset;
                size(v, w, Math.round(j.height), sideLeft ? at + tuck - w : at - tuck, b.topMargin + edge + Math.round(j.top));
                return;
            }
            size(v, w, b.height, sideLeft ? b.leftMargin + tuck - sideGap - w : b.leftMargin + b.width - tuck + sideGap, b.topMargin);
            return;
        }
        int sw = getWidth(), sh = getHeight(), margin = Math.round(sw * 0.02f), gap = Math.max(2, Math.round(boardH * 0.15f));
        boolean top = boardAtTop();
        v.place(bug.stripLook(), boardH * TEXT, 0, false);
        v.detach(true, !top, Motion.light());
        int w = Math.min(need, sw - 2 * margin), x = Math.max(margin, Math.min(sw - margin - w, boardRect.left));
        int y = top ? boardRect.bottom + gap : boardRect.top - gap - b.height;
        size(v, w, b.height, x, Math.max(0, Math.min(sh - b.height, y)));
    }

    /**
     * The stats as a pop-up on screen, where the family put the notifications for a board where this one is (PopUps.at:
     * above or under it, the lower-third centre, the top-centre banner, a corner), in the 5 % safe area and clear of the
     * board, unfolding from the edge PopUps says with the pop-ups' motion: at the board's own strip height, each page
     * hugging its stat as beside the board (a long line in two rather than wider).
     */
    private void popStats(List<String[]> list, int h) {
        BoardStats v = statsRun.view;
        int sw = getWidth(), sh = getHeight();
        boolean top = boardAtTop();
        String place = BoardPrefs.notifyPlace(getContext(), top);
        v.place(bug.stripLook(), boardH * TEXT, 0, false);
        v.detach(true, !top, Motion.light());
        int room = Math.max(1, Math.round(sw * (1f - 2 * com.gathin.broadcast.PopUps.SAFE)));
        int w = Math.min(room, v.widthFor(list, h, room));
        int[] at = com.gathin.broadcast.PopUps.at(place, sw, sh, boardRect.left, boardRect.top, boardRect.width(), boardRect.height(), w, h);
        v.detach(true, com.gathin.broadcast.PopUps.slidesUp(at[1], h, sh), Motion.light());
        v.unfoldFrom(com.gathin.broadcast.PopUps.unfoldsFromRight(place, top, at[0], w, sw));
        size(v, w, h, at[0], at[1]);
    }

    /** Previews and tests: these stats out beside the board now, the index'th part way in (howFar 0..1 to the next). */
    void previewStats(List<String[]> list, int index, float howFar) {
        Game g = game;
        if (g != null) statsRun.view.colours(kit(g.homeColor, 0xFFC8102E), kit(g.awayColor, 0xFF1B3F8F));
        placeStats(list);
        statsRun.view.showNow(list, index, howFar);
        measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.EXACTLY));
        layout(getLeft(), getTop(), getRight(), getBottom());
    }

    /** Where the stats out now are on the screen (tests): empty when none are out. */
    Rect statsAt() {
        Rect r = new Rect();
        if (!statsRun.view.isOut()) return r;
        LayoutParams l = (LayoutParams) statsRun.view.getLayoutParams();
        r.set(l.leftMargin, l.topMargin, l.leftMargin + l.width, l.topMargin + l.height);
        return r;
    }

    private void beside(int w) {
        LayoutParams b = (LayoutParams) bug.getLayoutParams();
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
            // Tiles: joined to the board, as high as the middle panel and in line with it, emerging from under the tile
            com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join((b.height - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL);
            int inset = Math.round(j.tileInset);
            int at = sideLeft ? b.leftMargin + edge + inset : b.leftMargin + b.width - edge - inset;
            int stripTop = b.topMargin + edge + Math.round(j.top), up = dropHead(stripTop, j.height);
            size(drop, w, Math.round(j.height) + up, sideLeft ? at + tuck - w : at - tuck, stripTop - up);
            return;
        }
        int left = sideLeft ? b.leftMargin + tuck - sideGap - w : b.leftMargin + b.width - tuck + sideGap;
        size(drop, w, b.height, left, b.topMargin);
    }

    // ---- up and away ----------------------------------------------------------------------------------------------------

    // ---- the board back after a moment, whatever happened (the TCL: "the scoreboard doesn't come back up") --------------

    /** A pop-up or a page just went: the board is looked at again once its grace is over, not only at the next second. */
    private void pageGone() {
        long t = SystemClock.uptimeMillis();
        pageSeenAt = t;
        h.removeCallbacks(keeper);
        if (started) h.postDelayed(keeper, BoardKeep.BACK_GRACE_MS + 100L);
    }

    /** Something of the board's moments up now, or on its way: a pop-up or page, one being made (for a while), the goal's due. */
    private boolean pageUp(long t) {
        return popup != null && !popup.isOver() || posterUp() || ftView != null || lineupsOut() || restartDue() || goalOn() || pageBack != null
                || stories.busy() || comingUp.busy() || plateOn() || plateMaking && t - plateMakingAt < BoardKeep.MAKING_MS
                || popupMaking && t - popupMakingAt < BoardKeep.MAKING_MS || lineupsMaking && t - lineupsMakingAt < BoardKeep.MAKING_MS
                || goalMaking && t - goalMakingAt < BoardKeep.MAKING_MS;
    }

    /** The board there: up, visible on a visible layer, all of it shown or coming in, not closing, at alpha 1, its own size. */
    private boolean boardThere() {
        return up && getVisibility() == VISIBLE && getAlpha() == 1f && bug.getVisibility() == VISIBLE && bug.getAlpha() == 1f
                && !bug.closing() && !bug.stuck() && bug.getScaleX() == 1f && bug.getScaleY() == 1f;
    }

    /**
     * The one keeper of the board's coming back after a moment (each second, whatever the second did, and once a pop-up's
     * grace is over): away for a pop-up, the strap or a page, with nothing of them up for BoardKeep.BACK_GRACE_MS and the
     * board's own reasons wanting it, it is put back at once, all there, where it sits, and the reason written to its log
     * (HFBoard). Never throws.
     */
    private void keepBoard() {
        try {
            if (!started) return;
            long t = SystemClock.uptimeMillis();
            boolean pageUp = pageUp(t);
            if (pageUp) pageSeenAt = t;
            if (momentAwayAt < 0) return;
            if (boardThere()) {
                momentAwayAt = -1;
                return;
            }
            boolean wanted = !covered && clear() && wantBase && game != null && moving == 0 && BoardPrefs.on(getContext());
            String why = BoardKeep.forceBack(momentAwayAt, pageSeenAt, t, pageUp, wanted, false);
            if (why != null) forceBack(why);
        } catch (RuntimeException e) {
            Exec.trouble(e);
        }
    }

    /** The board back by force: up, visible, all there at once (no coming in, no swish), alpha 1, its own size, in its place. */
    private void forceBack(String why) {
        String was = "up " + up + ", layer " + vis(getVisibility()) + " " + getAlpha() + ", board " + vis(bug.getVisibility()) + " "
                + bug.getAlpha() + " shown " + bug.shownNow() + (bug.closing() ? " closing" : "") + (bug.stuck() ? " stuck" : "")
                + (restartWaiting() ? ", the goal's pop-up still to come" : "");
        momentAwayAt = -1;
        swishBack = false;
        if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
        if (getAlpha() != 1f) setAlpha(1f);
        bug.animate().cancel();
        bug.setAlpha(1f);
        bug.setScaleX(1f);
        bug.setScaleY(1f);
        try {
            layoutAll();
        } catch (RuntimeException e) {
            Exec.trouble(e);
        }
        int[] d = BoardClock.drift(System.currentTimeMillis(), edge);
        bug.setTranslationX(d[0]);
        bug.setTranslationY(d[1]);
        bug.setVisibility(VISIBLE);
        bug.allThere();
        up = true;
        loggedUp = true;
        com.gathin.broadcast.BoardLog.note(getContext(), "forced back", why + " (" + was + ")");
    }

    private static String vis(int v) {
        return v == VISIBLE ? "visible" : v == INVISIBLE ? "invisible" : "gone";
    }

    /** The board up or away with no reason given (kept for the tests that call it). */
    private void boardUp(boolean want) {
        boardUp(want, want ? "up" : "away");
    }

    private void boardUp(boolean want, String why) {
        if (want) {
            noteShow(why);
            if (bug.getVisibility() != VISIBLE || bug.closing() || bug.stuck()) {
                boolean fresh = bug.getVisibility() != VISIBLE;
                bug.setVisibility(VISIBLE);
                // Back after the strap: all there at once, where the strap's drawing of it ended (no coming in, no swish).
                if (fresh) bug.shownAt(strapBack ? 1f : 0f);
                bug.open();
                // Back after a moment's pop-up: with the swish.
                // (a swish that cannot play never leaves the board half decided)
                if (fresh && swishBack && !strapBack && BoardPrefs.swishOn(getContext())) {
                    try {
                        Sfx.play(getContext(), BoardPrefs.popSfx(getContext(), false, true), -0.5f, 0.7f);
                    } catch (RuntimeException e) {
                        Exec.trouble(e);
                    }
                }
            }
            swishBack = false;
            up = true;
            return;
        }
        if (!up) return;
        up = false;
        preKick.strip.show(false);
        noteHide(why);
        drop.fold(null);
        if (!bug.closing()) bug.close(() -> {
            if (!up) bug.setVisibility(INVISIBLE);
        });
    }

    /** The game the board last showed, and when (the launcher's alerts for it are let go while it is still showing it). */
    private String shownGame;
    private long shownAt;
    /** A board that showed its match this recently is showing it still (away a moment for a pop-up, half time). */
    static final long FOLLOWING_MS = 3 * 60_000L;

    /** Pure: the match the board is showing now (null: none): on, its game the one it last showed, that recently. */
    static String following(boolean on, String game, String shownGame, long shownAt, long now) {
        if (!on || game == null || !game.equals(shownGame) || now - shownAt > FOLLOWING_MS || now < shownAt) return null;
        return game;
    }

    /** Whether the board was last noted up (BoardLog: only its comings and goings are written down). */
    private boolean loggedUp;

    private void noteShow(String why) {
        if (loggedUp) return;
        loggedUp = true;
        com.gathin.broadcast.BoardLog.show(getContext(), why);
    }

    private void noteHide(String why) {
        if (!loggedUp) return;
        loggedUp = false;
        com.gathin.broadcast.BoardLog.hide(getContext(), why);
    }

    /** The board away at once, not closing as a broadcaster's goes (the strap over it draws it itself). */
    /** The board away with no reason given (kept for the tests that call it). */
    private void boardAway() {
        boardAway("away");
    }

    private void boardAway(String why) {
        if (!up && bug.getVisibility() != VISIBLE) return;
        up = false;
        noteHide(why);
        drop.fold(null);
        bug.setVisibility(INVISIBLE);
    }

    private void logoUp(boolean want) {
        // (its try holds it up, whatever its switches say)
        if (tryLogo) want = true;
        logo.setVisibility(want ? VISIBLE : INVISIBLE);
        // Event's extras go with the cover.
        extras.setVisibility(want ? VISIBLE : INVISIBLE);
    }

    private void hideAll(String why) {
        endGoalPop();
        endPlate();
        endPageBack();
        noteHide(why);
        up = false;
        bug.setVisibility(INVISIBLE);
        drop.gone();
        statsRun.gone();
        previewStop(false);
        tryStop(false);
        tryLogo = false;
        endPoster();
        cardView.stop();
        logoUp(false);
        if (popup != null) {
            BroadcastView v = popup;
            popup = null;
            popupKind = "";
            v.stop();
            removeView(v);
        }
        barAway(false);
        ticker.hide();
    }

    /** Burn-in: a step round a slow circle each minute; dimmer after five minutes without a goal. */
    private void guard(long now) {
        int[] d = moving != 0 ? new int[]{0, 0} : BoardClock.drift(now, edge);
        // (a goal's pop-up or a page handing back moves the board itself meanwhile)
        if (!goalOn() && pageBack == null) {
            bug.setTranslationX(d[0]);
            bug.setTranslationY(d[1]);
        }
        drop.setTranslationX(d[0]);
        drop.setTranslationY(d[1]);
        statsRun.view.setTranslationX(d[0]);
        statsRun.view.setTranslationY(d[1]);
        logo.setTranslationX(d[0]);
        logo.setTranslationY(d[1]);
        boolean dim = moving == 0 && !menu.open && !editor.open && BoardClock.dimmed(now - lastChange);
        if (dim != dimmed) {
            dimmed = dim;
            bug.setLayerType(LAYER_TYPE_HARDWARE, dim ? dimPaint : null);
            logo.setLayerType(dim ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, dim ? dimPaint : null);
        }
    }

    // ---- where it sits ----------------------------------------------------------------------------------------------------

    private BoardPrefs.Place place() {
        if (place == null) place = BoardPrefs.place(getContext(), chKey);
        return place;
    }

    /** The board as wide as its words need for its height, the cover where it goes, and the room beside the board. */
    private void layoutAll() {
        int sw = getWidth(), sh = getHeight();
        if (sw <= 0 || sh <= 0) return;
        BoardPrefs.Place p = place();
        edge = Math.max(2, Math.round(2f * sw / 1920f));
        bug.inset(edge);
        int[] at = placeOf(p, sw, sh, bug.tall(), bug::natural);
        int bx = at[0], by = at[1], bw = at[2], bh = at[3];
        boardH = Math.max(8, Math.round(p.bh * sh));
        int vw = bw + 2 * edge, vh = bh + 2 * edge;
        size(bug, vw, vh, bx - edge, by - edge);
        boardRect.set(bx - edge, by - edge, bx + bw + edge, by + bh + edge);
        int lx = Math.round(p.lx * sw), ly = Math.round(p.ly * sh), lw = Math.round(p.lw * sw), lh = Math.round(p.lh * sh);
        size(logo, lw + 2 * edge, lh + 2 * edge, lx - edge, ly - edge);
        logoRect.set(lx - edge, ly - edge, lx + lw + edge, ly + lh + edge);
        // Event's extras: the cover's corner of the screen (Up next out to its left, the prayer pill under it), so what
        // they draw again is that corner, never the whole picture.
        int ew = Math.min(sw, Math.round(lw + 2 * edge + lh * 12f)), eh = Math.min(sh, Math.round(ly + lh * 2.4f + edge));
        size(extras, ew, eh, Math.max(0, Math.min(sw - ew, lx + lw + edge - ew)), 0);
        BoardBug.StripLook look = bug.stripLook();
        tuck = look.apart ? 0 : Math.max(2, Math.round(vh * look.round)) + 1;
        sideGap = look.apart ? Math.max(2, Math.round(boardH * 0.1f)) : 0;
        // Tiles: the pop-out runs on under the tile, no gap, as high as the middle panel
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) {
            tuck = Math.round(com.gathin.broadcast.TilesBoard.join(bh / com.gathin.broadcast.TilesBoard.TALL).plug);
            sideGap = 0;
        }
        int margin = Math.round(sw * 0.02f), left = bx - edge, right = bx + bw + edge;
        int roomR = sw - margin - right, roomL = left - margin;
        boolean level = ly < by + bh && ly + lh > by;
        if (logo.getVisibility() == VISIBLE && level && lx >= right) roomR = Math.min(roomR, lx - margin / 2 - right);
        if (logo.getVisibility() == VISIBLE && level && lx + lw <= left) roomL = Math.min(roomL, left - lx - lw - margin / 2);
        sideLeft = roomR < boardH * 6 && roomL > roomR;
        int room = Math.max(boardH * 3, Math.min(Math.round(boardH * STRIP_W), sideLeft ? roomL : roomR) - sideGap);
        // Tiles: a pop-out is no wider than about 45 % of the screen (its words shrink up to 15 %, then end with an ellipsis)
        if (bug.kind() == com.gathin.broadcast.CompBug.Kind.TILES) room = Math.min(room, Math.max(boardH * 3, Math.round(sw * 0.45f)));
        sideMax = room + tuck;
        if (drop.isOut() && drop.detached()) {
            LayoutParams dl = (LayoutParams) drop.getLayoutParams();
            onScreen(dl.width, dl.height, drop.head);
        } else if (drop.isOut()) {
            beside(drop.getLayoutParams().width);
        }
        if (statsRun.view.isOut()) placeStats(statsRun.view.showing());
        if (ticker != null) ticker.layout();
    }

    private static void size(View v, int w, int hh, int left, int top) {
        LayoutParams l = (LayoutParams) v.getLayoutParams();
        if (l.width == w && l.height == hh && l.leftMargin == left && l.topMargin == top) return;
        l.width = w;
        l.height = hh;
        l.leftMargin = left;
        l.topMargin = top;
        v.setLayoutParams(l);
    }

    private void moveBy(int dx, int dy) {
        BoardPrefs.Place p = place();
        float aspect = boardRect.height() > 0 && getHeight() > 0
                ? boardRect.width() / (float) boardRect.height() * getHeight() / (float) Math.max(1, getWidth()) : 3f;
        if (moving == 1) p.moveBoard(dx * MOVE_STEP, dy * MOVE_STEP, aspect);
        else p.moveLogo(dx * MOVE_STEP, dy * MOVE_STEP);
        layoutAll();
    }

    private void startMove(int what) {
        moving = what;
        bug.outline(what == 1);
        logo.ringed = what == 2;
        logo.invalidate();
        card.note(what == 1 ? "Move the scoreboard" : "Move the logo cover", "The arrows move it · OK when it's in place, Back to keep it");
        update();
    }

    private void endMove(boolean keep) {
        if (moving == 0) return;
        moving = 0;
        bug.outline(false);
        logo.ringed = false;
        logo.invalidate();
        if (keep && place != null) BoardPrefs.setPlace(getContext(), chKey, place);
        card.away();
    }

    // ---- the crests --------------------------------------------------------------------------------------------------------

    /** The crests and the competition's logo as the board draws them (the strap draws the same logo). */
    private Bitmap crestHome, crestAway, compPic;

    /** Previews and tests: made-up crests and competition logo, kept as they are (loadImages leaves them). */
    private boolean madeUpPictures;

    void madeUpPictures(Bitmap home, Bitmap away, Bitmap comp) {
        madeUpPictures = true;
        crestHome = home;
        crestAway = away;
        compPic = comp;
        bug.images(home, away, comp);
    }

    private void loadImages() {
        Game g = game;
        if (g == null) return;
        if (madeUpPictures) {
            bug.images(crestHome, crestAway, compPic);
            return;
        }
        int px = Math.max(48, Ui.px(96));
        Runnable again = () -> {
            if (game == g) loadImages();
        };
        crestHome = Pics.get(g.homeLogo, px, px, Pics.FIT, again);
        crestAway = Pics.get(g.awayLogo, px, px, Pics.FIT, again);
        warmPlates(g);
        // the competition's logo larger: the boards cut its icon from part of it (CompIcons), once, and draw that
        int lp = Math.max(96, Ui.px(TryBoardsScreen.LOGO_PX));
        compPic = Pics.get(g.leagueLogo, lp, lp, Pics.FIT, again);
        bug.images(crestHome, crestAway, compPic);
        // and where its icon is solid only on its logo for light grounds (the Premier League's lion), that one too
        String light = com.gathin.broadcast.CompIcons.wantsLight(g.slug, boardComp(g)) ? com.gathin.broadcast.CompIcons.lightUrl(g.leagueLogo) : null;
        if (light != null) {
            Bitmap l = Pics.get(light, lp, lp, Pics.FIT, again);
            if (l != null) bug.competitionLight(l);
        }
    }

    // ---- the in-step card at each kick-off ---------------------------------------------------------------------------------

    private void kickoffSeen(long seen, boolean second) {
        kickSeen = seen;
        kickSecond = second;
        Context c = getContext();
        if (!InStep.asking(c) || !BoardPrefs.on(c) || ch == null || game == null) return;
        card.ask(second);
    }

    /** OK at the kick-off on the screen: the channel's wait from the scores' kick-off, the board's clock from this moment. */
    private void lineUp() {
        Context c = getContext();
        long pressed = System.currentTimeMillis();
        int d = InStep.justHappened(c, chKey, kickSeen);
        if (game != null) {
            long[] anchor = new long[]{kickSecond ? 45 * 60 : 0, pressed, kickSecond ? 2 : 1};
            time.anchor = anchor;
            // kept as it would be without the look-ahead's later picture
            anchorAhead = InStep.aheadMs(chKey);
            BoardPrefs.setAnchor(c, BoardClock.anchorWords(game.id, anchor[0], anchor[1] - anchorAhead, (int) anchor[2]));
            steady.reset();
        }
        card.note("Clock set", "The scoreboard's clock is your channel's from here" + (d >= 0 ? " · " + InStep.words(d) : ""));
    }

    // ---- the match centre --------------------------------------------------------------------------------------------------

    /**
     * Where its shape (the picture squeezed back into its window, the see-through overlay or the column down the right)
     * is kept on this TV; a new key, so the window is every TV's first shape.
     */
    static final String CENTRE_PREFS = "match_centre", CENTRE_SHAPE = "layout";

    /** Whether the match centre is up over the picture. */
    boolean centreOpen() {
        return centre != null && centre.isOpen();
    }

    /** The match centre the board's synced data is shown in (the tests). */
    com.gathin.broadcast.MatchCentre centre() {
        return centre;
    }

    /**
     * The match centre over the playing match for the game the board follows (the one chosen in Choose a game too): its
     * stats, line-ups, table, other scores and timeline in time with the picture, the channel's wait (InStep) the board's
     * own. False with no game on the channel (a note says so).
     */
    boolean openCentre() {
        if (covered) return false;
        Game g = game;
        if (g == null || g.id == null || g.id.isEmpty() || g.slug == null) {
            card.note("No match on this channel now", "The match centre opens on the game the scoreboard follows");
            return false;
        }
        if (centre == null) {
            centre = new com.gathin.broadcast.MatchCentre(getContext(), centreHost);
            // the launcher's Match Centre in its own lettering: Inter for the words (Outfit stays on the score and the cards)
            centre.view.fonts(Type.face(400), Type.face(600));
            centreBack = new com.gathin.broadcast.GlassBackdrop(getContext());
            centreBack.source((into, done) -> com.gathin.broadcast.GlassBackdrop.grab(tv.live.picture(), into, h, done));
            centreBack.setVisibility(GONE);
        }
        View v = centre.view;
        if (v.getParent() == null) {
            addView(centreBack, indexOfChild(card), new LayoutParams(-1, -1));
            addView(v, indexOfChild(card), new LayoutParams(-1, -1));
        }
        v.setVisibility(VISIBLE);
        centre.view.shape(centreShape(getContext().getSharedPreferences(CENTRE_PREFS, Context.MODE_PRIVATE)
                .getInt(CENTRE_SHAPE, com.gathin.broadcast.MatchCentreView.TV_PIP)), false);
        centre.open(g.slug, g.id);
        boolean pip = centre.view.shape() == com.gathin.broadcast.MatchCentreView.TV_PIP;
        if (!pip) v.setAlpha(1f);
        squeeze(pip);
        return true;
    }

    /** Pure: a kept shape as the TV has it (the window when it is none of the TV's). */
    static int centreShape(int kept) {
        return kept == com.gathin.broadcast.MatchCentreView.TV_FULL || kept == com.gathin.broadcast.MatchCentreView.TV_COMPACT
                ? kept : com.gathin.broadcast.MatchCentreView.TV_PIP;
    }

    /** The match centre away at once (its reads stop); the picture whole again. */
    void closeCentre() {
        closeCentre(false);
    }

    /**
     * The match centre away (its reads stop at once); glide: the picture grows back from its window to the whole screen
     * (MatchWindow.MS) and the match centre fades with it, else both at once.
     */
    void closeCentre(boolean glide) {
        if (centre == null || !centre.isOpen()) return;
        centre.close();
        if (glide && squeezeAt > 0f) {
            squeezeTo(0f);
        } else {
            endSqueeze();
            squeezeSet(0f);
            centre.view.setVisibility(GONE);
            centreBack.setVisibility(GONE);
            centreBack.stop();
        }
    }

    // ---- the squeeze-back: the live picture into its window beside the match centre ------------------------------------

    /** The backdrop behind the match centre's glass (a blurred still of the match), round the picture's window. */
    private com.gathin.broadcast.GlassBackdrop centreBack;
    /** How far the picture is into its window (0 the whole screen, 1 the window), its glide, and the squeeze as drawn. */
    private float squeezeAt;
    private android.animation.ValueAnimator squeezeGlide;
    private final float[] squeezeNow = new float[3], squeezeRect = new float[4];

    /** In: the picture into its window (gliding there), the backdrop and the glass up; out: the picture whole. */
    private void squeeze(boolean in) {
        if (in) {
            int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
            int hh = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
            centreBack.window(com.gathin.broadcast.MatchWindow.window(w, hh), com.gathin.broadcast.MatchWindow.RADIUS * hh);
            centreBack.setVisibility(VISIBLE);
            centreBack.start();
            squeezeTo(1f);
        } else {
            centreBack.stop();
            centreBack.setVisibility(GONE);
            if (squeezeAt > 0f) squeezeTo(0f);
        }
    }

    /** The picture glides to f (MatchWindow.MS for the whole way); the glass drawn once, into a layer, and faded. */
    private void squeezeTo(float f) {
        endSqueeze();
        float from = squeezeAt;
        if (from == f) {
            squeezeSet(f);
            squeezeDone(f);
            return;
        }
        squeezeSet(from);
        // Drawn once into a layer each, faded with the glide: the glass is not drawn again on each frame.
        centre.view.setLayerType(LAYER_TYPE_HARDWARE, null);
        centreBack.setLayerType(LAYER_TYPE_HARDWARE, null);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.max(1L, Math.round(com.gathin.broadcast.MatchWindow.MS * Math.abs(f - from))));
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        // the eased fraction (never the boxed animated value: nothing made on a frame)
        a.addUpdateListener(an -> squeezeSet(from + (f - from) * an.getAnimatedFraction()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(android.animation.Animator an) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (squeezeGlide == an) squeezeGlide = null;
                if (!cancelled) squeezeDone(f);
            }
        });
        squeezeGlide = a;
        a.start();
    }

    private void endSqueeze() {
        android.animation.ValueAnimator a = squeezeGlide;
        squeezeGlide = null;
        if (a != null) a.cancel();
        if (centre != null) centre.view.setLayerType(LAYER_TYPE_NONE, null);
        if (centreBack != null) centreBack.setLayerType(LAYER_TYPE_NONE, null);
    }

    /** At the glide's end: the layers let go; back whole, the match centre and its backdrop away. */
    private void squeezeDone(float f) {
        centre.view.setLayerType(LAYER_TYPE_NONE, null);
        centreBack.setLayerType(LAYER_TYPE_NONE, null);
        if (f <= 0f && !centre.isOpen()) {
            centre.view.setVisibility(GONE);
            centreBack.setVisibility(GONE);
            centreBack.stop();
        }
    }

    /** The picture (the live layer) and what the board draws over it at f, the glass faded with it. Nothing made. */
    private void squeezeSet(float f) {
        squeezeAt = f;
        int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int hh = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        com.gathin.broadcast.MatchWindow.at(w, hh, f, squeezeNow);
        com.gathin.broadcast.MatchWindow.rect(w, hh, f, squeezeRect);
        tv.live.squeeze(squeezeNow[0], squeezeNow[1], squeezeNow[2]);
        if (centre != null && centre.view.getVisibility() == VISIBLE) {
            boolean glass = centre.view.shape() == com.gathin.broadcast.MatchCentreView.TV_PIP;
            centre.view.setAlpha(glass ? Math.min(1f, f) : 1f);
            centreBack.setAlpha(Math.min(1f, f));
        }
        invalidate();
    }

    /** How far the picture is into its window (the tests). */
    float squeezeAt() {
        return squeezeAt;
    }

    /** What the board draws over the picture (not the match centre, its card, menu or editor). */
    private boolean onPicture(View v) {
        return v != card && v != menu && v != editor && (centre == null || v != centre.view && v != centreBack);
    }

    /** Squeezed: what the board draws over the picture is drawn into the picture's window with it, at its scale. */
    @Override protected boolean drawChild(Canvas c, View child, long drawingTime) {
        float sc = squeezeNow[0];
        if (squeezeAt <= 0f || sc >= 0.9999f || !onPicture(child)) return super.drawChild(c, child, drawingTime);
        int n = c.save();
        c.clipRect(squeezeRect[0], squeezeRect[1], squeezeRect[2], squeezeRect[3]);
        c.scale(sc, sc, squeezeNow[1], squeezeNow[2]);
        boolean more = super.drawChild(c, child, drawingTime);
        c.restoreToCount(n);
        return more;
    }

    /**
     * Pure: the channel's own clock as the board has it, set at a kick-off on the screen (OK at the card, kept moved with
     * each nudge): {half, seconds, 0 running, now}, which PictureSync takes for the picture's moment; null without one.
     */
    static double[] centreClock(long[] anchor, long now) {
        double secs = BoardClock.anchoredSecs(anchor, now, "");
        if (secs < 0) return null;
        int p = anchor.length > 2 && anchor[2] > 0 ? (int) anchor[2] : secs < 2700 ? 1 : secs < 5400 ? 2 : secs < 6300 ? 3 : 4;
        return new double[]{p, secs, 0, now};
    }

    private final com.gathin.broadcast.MatchCentre.Host centreHost = new com.gathin.broadcast.MatchCentre.Host() {
        @Override public long delayMs() {
            return waitMs();
        }

        @Override public long nudge(int steps) {
            // the board's own Timing on this channel: the scoreboard, its alerts and the match centre move together
            timing(steps);
            return waitMs();
        }

        @Override public double[] pictureClock(long now) {
            return centreClock(time.anchor, now);
        }

        @Override public Bitmap[] crests() {
            return new Bitmap[]{crestHome, crestAway};
        }

        @Override public Bitmap compLogo() {
            return compPic;
        }

        @Override public void quiet(Runnable start) {
            // after the channel's stream has settled (4.73's quiet start), never during it
            com.gathin.homefieldtv.engine.StartQuiet.after(start);
        }

        @Override public void shapeChanged(int shape) {
            getContext().getSharedPreferences(CENTRE_PREFS, Context.MODE_PRIVATE).edit().putInt(CENTRE_SHAPE, shape).apply();
            // the window's shape: the picture into it; the others over the whole picture
            squeeze(shape == com.gathin.broadcast.MatchCentreView.TV_PIP);
        }
    };

    // ---- the remote (the live screen asks first) ---------------------------------------------------------------------------

    /** Whether the board has the remote now: its menu is up, the editor, or it is being moved. */
    boolean takesKeys() {
        return !covered && (moving != 0 || menu.open || editor.open || centreOpen() || picks.panel.open || comingUp.busy());
    }

    /** Whether the scoreboard and logo menu is up. */
    boolean menuOpen() {
        return menu.open;
    }

    // ---- what the break intros ask (BreakIntros) ---------------------------------------------------------------------------

    /** The board's game as the picture has it this second (null: none, or the channel not playing). */
    com.gathin.homefieldtv.breaks.BreakWindows.Seen breakSeen() {
        return breakSeen;
    }

    /** The game on the board (null: none). */
    Game boardGame() {
        return game;
    }

    /** Today's games as last read (the build-up's match looked for among them before the board has it). */
    List<Game> gamesToday() {
        return todayGames;
    }

    /**
     * The board's game's summary as last read (null: none yet): a break's stats at half and full time are made from it
     * (BreakPrep), nothing read again for them. Only for the game on the board now.
     */
    @androidx.annotation.Nullable
    Espn.Summary lastSummary() {
        return game == null ? null : lastSummary;
    }

    /**
     * What on the board holds a break intro back now, in words ("" for nothing): it waits for the menu, the editor, the
     * match centre or the predictions to close, the board to be put down, and the fixture poster, the match card, the
     * line-ups, the full-time graphics or a story card to finish.
     */
    String introHeld() {
        if (menu.open) return "the scoreboard menu is up";
        if (editor.open) return "the scoreboard editor is up";
        if (centreOpen()) return "the match centre is up";
        if (picks.panel.open) return "the predictions are up";
        if (moving != 0) return "the board is being moved";
        if (posterUp()) return "the fixture poster is up";
        if (cardView.busy()) return "the match card is up";
        if (lineupsOut() || lineupsMaking) return "the line-ups are up";
        if (ftView != null) return "the full-time graphics are up";
        if (stories.busy()) return "a story card is up";
        return "";
    }

    /** A live match on the channel watched, as its picture has reached it (the logo cover's "only during matches"). */
    private boolean matchOnPicture;

    boolean matchOnPicture() {
        return matchOnPicture;
    }

    /**
     * Pure: whether the reading the picture has reached (BoardTime, the channel's delay honoured) is a match being played:
     * from the kick-off on the picture to its full time, half time, extra time and penalties too; none before or after.
     */
    static boolean matchOn(BoardClock.Reading r) {
        return r != null && (r.state == Game.LIVE || r.halftime && r.state != Game.POST);
    }

    /** What the menu's lines say now (its values as they stand). */
    BoardMenu.MenuState menuState() {
        return menuHost.state();
    }

    /**
     * OK held while the channel plays full screen with nothing over it (the live screen says when): the scoreboard and logo
     * menu, on every channel, over a match or not, as the launcher's holdInPlayer over TiviMate (with no match on the
     * channel what it sets is kept for the next one: "No match on this channel now", "Reading the match", "Reading the
     * scores" until there is one). False when it is up already, or the editor or a move has the remote (OK held does
     * nothing more then).
     */
    boolean okLong() {
        // The picture's state as it is now (a panel just gone, say), so the layer is there to draw the menu.
        coverChanged();
        if (covered || menu.open || editor.open || moving != 0) return false;
        resetEvery = false;
        menu.show();
        return true;
    }

    /** Pure: the menu's line under its title, for a game (null: none found) and whether it is being looked for / read. */
    static String menuLine(Game g, boolean finding, boolean read) {
        if (g == null) return finding ? "Reading the match" : "No match on this channel now";
        if (!read) return "Reading the scores";
        return full(g.homeName, g.home) + " v " + full(g.awayName, g.away);
    }

    boolean ok() {
        // Covered (a panel over the picture): the remote is the live screen's.
        if (covered) return false;
        if (moving != 0) {
            endMove(true);
            return true;
        }
        if (editor.open) {
            editor.ok();
            return true;
        }
        if (picks.panel.open) {
            if (!picks.panel.ok()) card.note("Not saved", "Picks lock at kick-off");
            return true;
        }
        if (menu.open) {
            menu.ok();
            return true;
        }
        if (centreOpen()) return centre.view.ok();
        if (comingUp.ok()) return true;
        if (stories.dismiss()) return true;
        if (card.asking) {
            lineUp();
            return true;
        }
        // The Up next card's ON NOW up: OK to that channel (only while it is up)
        if (ticker.ok()) return true;
        // Before kick-off with the line-ups in: OK on the facts' LINE-UPS IN tab opens them (hold-OK stays the menu's)
        // (a pop-up up at that moment: OK still taken here, and the line-ups follow as soon as it goes)
        if (preKick.ok(() -> askLineups(30))) return true;
        return false;
    }

    /** OK on the LINE-UPS IN tab: the line-ups now, or as soon as the pop-up up goes (tried each second, tries times). */
    private void askLineups(int tries) {
        if (lineupsOut() || lineupsMaking) return;
        if (popupShowing() && tries > 0) {
            postDelayed(() -> askLineups(tries - 1), 1000L);
            return;
        }
        lineups(true);
    }

    boolean key(int code) {
        if (covered) return false;
        if (moving != 0) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT: moveBy(-1, 0); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: moveBy(1, 0); return true;
                case KeyEvent.KEYCODE_DPAD_UP: moveBy(0, -1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: moveBy(0, 1); return true;
                default: return false;
            }
        }
        if (editor.open) return editor.key(code);
        if (picks.panel.open) return picks.panel.key(code);
        if (menu.open) return menu.key(code);
        // Coming up's panels: Left and Right choose while they are up.
        if (comingUp.key(code)) return true;
        // The match centre: the remote's while it is up; the info (TV data) key opens and closes it.
        if (code == KeyEvent.KEYCODE_TV_DATA_SERVICE) {
            if (centreOpen()) closeCentre(true);
            else openCentre();
            return true;
        }
        return centreOpen() && centre.view.key(code);
    }

    boolean back() {
        if (covered) return false;
        if (moving != 0) {
            endMove(true);
            return true;
        }
        if (editor.open) {
            editor.back();
            return true;
        }
        if (picks.panel.open) {
            picks.panel.close();
            return true;
        }
        // A page of the menu back to its home page; the home page closes it.
        if (menu.open) return menu.back();
        // The card's preview: away now, the menu back on its line.
        if (previewOn) {
            previewStop(true);
            return true;
        }
        // One of the menu's tries: away now, the menu back on its line.
        if (tryOn) {
            tryStop(true);
            return true;
        }
        if (centreOpen()) {
            closeCentre(true);
            return true;
        }
        if (comingUp.dismiss()) return true;
        if (plateOn() && !plate.isGoing()) {
            plate.dismiss();
            return true;
        }
        if (stories.dismiss()) return true;
        if (card.getVisibility() == VISIBLE) {
            card.away();
            return true;
        }
        // The line-ups fade away; a moment's pop-up (either style: the strap too) is short and Back is the live screen's.
        if (popup != null && !popup.isOver() && !Moments.boardMoment(popupKind) && !"strap".equals(popupKind)) {
            popup.back();
            return true;
        }
        if (drop.showingLineups()) {
            hideDrop();
            return true;
        }
        if (lineupsOut()) {
            barAway(true);
            return true;
        }
        return false;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    // ---- the cover over the channel's logo ---------------------------------------------------------------------------------

    /** The cover's logo is read at most this many pixels across (it is never drawn much larger on a 1080p picture). */
    static final int LOGO_MAX = 320;

    /** Pure: a size rounded up to a step of 16 pixels (at least 16). */
    static int step16(float px) {
        return Math.max(16, (int) Math.ceil(px / 16f) * 16);
    }

    /**
     * The cover's drawing: a plate in the board's own look, the channel's own mark on it (else its name), LIVE under it
     * while the match is, a white ring while it is being moved. The cover over the picture draws it, and the menu's picture
     * of the cover the same, smaller.
     */
    static final class CoverArt {
        private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                bmp = new Paint(Paint.FILTER_BITMAP_FLAG), pill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint name = new TextPaint(Paint.ANTI_ALIAS_FLAG), tag = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        /** The launcher's looks over TiviMate, drawn by the shared CoverLooks: the same pixels as its cover's. */
        private final com.gathin.broadcast.CoverLooks looks;
        private final com.gathin.broadcast.CoverLooks.Parts parts = new com.gathin.broadcast.CoverLooks.Parts();

        CoverArt(Context c) {
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(0xFFFFFFFF);
            name.setTypeface(BoardPrefs.outfit(c, 700));
            tag.setTypeface(BoardPrefs.outfit(c, 800));
            pill.setColor(0xFFE3061B);
            looks = new com.gathin.broadcast.CoverLooks(c, BoardPrefs.outfit(c, 700), BoardPrefs.outfit(c, 800));
        }

        /** Pure: the board's look's colours as the shared covers take them (Broadcast in the scoreboard's colours). */
        static com.gathin.broadcast.CoverLooks.Board boardOf(BoardBug.StripLook s) {
            return s == null ? null : new com.gathin.broadcast.CoverLooks.Board(s.ground, s.block, s.ink, s.light);
        }

        /**
         * The cover w x hh at (0, 0) in the logo's look chosen (BoardPrefs.logoLook: the channel's own logo on its plate, as
         * below, or one of the launcher's looks: CoverLooks, every one of them, in the board's look's colours where it takes
         * them), for channel c, its edge e, live or not, ringed while moved, with the rest of what the look shows as the
         * family set it (p: the picture tag, LIVE's foot, the competition's logo, the background, the wordmark's words, the
         * style, Event's marks and clock). True while something in it moves (Event's clock turning over).
         */
        boolean draw(Canvas cv, float w, float hh, String logoLook, BoardBug.StripLook look, Channel c, float e, boolean live,
                     boolean ringed, Runnable again, com.gathin.broadcast.CoverLooks.Parts p) {
            com.gathin.broadcast.CoverLooks.Look l = com.gathin.broadcast.CoverLooks.Look.find(logoLook);
            if (l == null || p == null) {
                draw(cv, w, hh, look, c, e, live, ringed, again);
                return false;
            }
            p.live = live;
            p.board = boardOf(look);
            p.inset = e;
            p.outlined = ringed;
            return looks.draw(cv, l, w, hh, p);
        }

        /** Event's name's box as last drawn (the cover's pixels); false for none. */
        boolean nameBox(RectF out) {
            return looks.nameBox(out);
        }

        /** The cover w x hh at (0, 0) in look, for channel c (null: the plate alone), e its edge; again when its logo comes. */
        void draw(Canvas cv, float w, float hh, BoardBug.StripLook look, Channel c, float e, boolean live, boolean ringed, Runnable again) {
            if (w <= 0 || hh <= 0) return;
            ground.setColor(0xFF000000 | look.ground);
            float round = Math.min(hh, w) * Math.max(0.12f, look.round);
            r.set(0, 0, w, hh);
            cv.drawRoundRect(r, round, round, ground);
            float tagH = live ? hh * 0.26f : 0f;
            String url = c == null ? null : LogoPack.url(c);
            int bw = Math.max(1, Math.round(w - 4 * e - w * 0.16f)), bh = Math.max(1, Math.round(hh - 4 * e - tagH - hh * 0.12f));
            // Read at most LOGO_MAX across and in steps of 16 (a cover made bigger a press at a time reads its logo once, not
            // at every size), then drawn to the size it is.
            float k = Math.min(1f, (float) LOGO_MAX / Math.max(bw, bh));
            Bitmap b = Pics.get(url, step16(bw * k), step16(bh * k), Pics.FIT, again);
            float midY = (hh - tagH) / 2f;
            if (b != null) {
                float s = Math.min((float) bw / b.getWidth(), (float) bh / b.getHeight());
                float dw = b.getWidth() * s, dh = b.getHeight() * s;
                r.set((w - dw) / 2f, midY - dh / 2f, (w + dw) / 2f, midY + dh / 2f);
                cv.drawBitmap(b, null, r, bmp);
            } else if (c != null) {
                name.setColor(look.ink);
                name.setTextSize(Math.min(hh * 0.3f, w * 0.16f));
                String n = TextFit.fit(ChannelEdits.name(c), name, w - 4 * e);
                OkKey.text(cv, n, (w - name.measureText(n)) / 2f, midY + name.getTextSize() * 0.35f, name);
            }
            if (live) {
                tag.setTextSize(tagH * 0.62f);
                tag.setColor(0xFFFFFFFF);
                String t = "LIVE";
                float tw = tag.measureText(t) + tagH * 0.8f;
                r.set((w - tw) / 2f, hh - tagH - 2 * e, (w + tw) / 2f, hh - 2 * e);
                cv.drawRoundRect(r, tagH * 0.2f, tagH * 0.2f, pill);
                OkKey.text(cv, t, (w - tag.measureText(t)) / 2f, r.bottom - tagH * 0.28f, tag);
            }
            if (ringed) {
                ring.setStrokeWidth(Math.max(2f, e));
                r.set(e / 2f, e / 2f, w - e / 2f, hh - e / 2f);
                cv.drawRoundRect(r, round, round, ring);
            }
        }
    }

    /**
     * The cover over where the channel's logo is (CoverArt), in the logo's look chosen on this channel and the board's look
     * now; Event's extras go with it (LogoExtras: the clock it turns over to, its name's box for Up next and the prayer).
     */
    private final class LogoCover extends View implements com.gathin.broadcast.LogoExtras.Cover {
        boolean live, ringed;
        /** The logo's look on this channel (BoardPrefs.logoLookHere), read as the board is looked at each second. */
        String look = BoardPrefs.CHANNEL_LOGO;
        /** What the look shows as the family set it, worked out each second (logoParts), and Event's clock turning over. */
        final com.gathin.broadcast.CoverLooks.Parts parts = new com.gathin.broadcast.CoverLooks.Parts();
        private final com.gathin.broadcast.CoverLooks.ClockTurn turn = new com.gathin.broadcast.CoverLooks.ClockTurn();
        private final CoverArt art;
        private final Runnable again = this::invalidate;

        LogoCover(Context c) {
            super(c);
            art = new CoverArt(c);
        }

        @Override protected void onDraw(Canvas cv) {
            parts.turned = turn.turned();
            if (art.draw(cv, getWidth(), getHeight(), look, bug.stripLook(), ch, edge, live, ringed, again, parts)) postInvalidateOnAnimation();
        }

        /** Whether the look is Event (the one the extras go with). */
        boolean event() {
            com.gathin.broadcast.CoverLooks.Look l = com.gathin.broadcast.CoverLooks.Look.find(look);
            return l != null && l.event();
        }

        @Override public void clock(boolean on, String hm, android.graphics.drawable.Drawable icon, String temp) {
            if (turn.set(parts, on, hm, icon, temp) && event()) invalidate();
        }

        @Override public boolean nameBox(RectF out) {
            return event() && art.nameBox(out);
        }

        @Override public View view() {
            return this;
        }
    }

    /** The competition's short name for the cover's looks that show it (no logo read yet): the board's tag. */
    private String compShort() {
        Game g = game;
        return g == null ? "" : BoardClock.tag(g.leagueName);
    }

    /** The picture tag the cover shows on this channel: as chosen, else from the channel's own name (CoverLooks.tagOf). */
    private String pictureTag() {
        return com.gathin.broadcast.CoverLooks.tagShown(BoardPrefs.logoTag(getContext()), ch == null ? "" : ch.name);
    }

    /** Previews only (as LiveTv.previewStill): the channel's name as the cover reads it (Event's name, its marks); null: the channel's own. */
    static volatile String previewChannelName;

    /** Pure: what the Sports wordmark says is on: as chosen, else from the game's competition (SportsMark.auto), football with none. */
    static String whatOn(String chosen, Game g) {
        if (chosen != null && !chosen.isEmpty()) return chosen;
        return com.gathin.broadcast.SportsMark.auto(g == null ? null : g.slug, false);
    }

    /**
     * Everything the cover's looks show besides the look itself, as the family set it in the menu (the launcher's
     * Scoreboard card's and its hold-OK menu's): the picture tag, LIVE along the foot, the competition's logo beside it,
     * the background of the looks drawn whole, the Sports wordmark's words and whether a sports or general channel, the
     * style, Event's channel name and its picture and sound marks.
     */
    private void logoParts(com.gathin.broadcast.CoverLooks.Parts p) {
        Context c = getContext();
        String name = previewChannelName != null ? previewChannelName : ch == null ? "" : ch.name;
        p.tag = pictureTag();
        p.liveBar = BoardPrefs.logoLive(c);
        p.compOn = BoardPrefs.logoComp(c);
        p.comp = compPic;
        p.compName = compShort();
        p.nameOnly = BoardPrefs.logoNameOnly(c);
        p.ground = BoardPrefs.logoGround(c);
        // Transparent needs the channel's own logo learned from the picture (the launcher's LogoShape): on smoked glass
        // here, as the launcher's stands while it learns a channel's.
        p.filled = false;
        p.what = whatOn(BoardPrefs.logoWhat(c), game);
        p.style = BoardPrefs.logoStyle(c);
        p.sub = com.gathin.broadcast.ChannelMark.subOf(name);
        p.sport = "";
        p.marks = com.gathin.broadcast.LogoExtras.on(c, com.gathin.broadcast.LogoExtras.MARKS) ? com.gathin.broadcast.LogoExtras.marks(name) : null;
    }

    /** Words cut to a width with an ellipsis. */
    private static final class TextFit {
        static String fit(String s, TextPaint p, float w) {
            if (s == null) return "";
            if (p.measureText(s) <= w) return s;
            String t = s;
            while (t.length() > 1 && p.measureText(t + "…") > w) t = t.substring(0, t.length() - 1);
            return t + "…";
        }
    }

    // ---- the card: lining the board up with the channel, and short notes -----------------------------------------------

    /**
     * Top right, a small two-line card of dark glass (no live blur: a translucent fill, a thin white rim, a soft shadow): at
     * a kick-off by the scores, "Sync the clock · Press OK at kick-off" (or at the second half), a green clock at its left;
     * OK sets it and says so for a few seconds; Back, or four minutes with no OK, takes it away with nothing changed. Also a
     * short note (what OK did, how to move the board) in the same card, its words fitted, a little wider where they need it.
     * Its words are fitted as they are set, so a frame only draws.
     */
    private final class Card extends View {
        /** Design pixels at 1080 lines: its size, the widest a note makes it, its corners, its place from the top right. */
        private static final float W = 340f, H = 84f, MOST = 420f, RAD = 20f, EDGE = 60f;
        boolean asking;
        private String title = "", line = "", after = "";
        private boolean key;
        private final Paint glass = Dark.fill(0xCC0E1222), rim = Dark.line(0x3DFFFFFF, 2f), shade = Dark.fill(0),
                clock = Dark.line(0xFF3DDC84, 2.6f), pill = Dark.fill(0xFFFFFFFF);
        private final TextPaint titleP = Dark.text(23, 700, 0xFFFFFFFF), lineP = Dark.text(18, 500, 0xB3FFFFFF),
                keyP = Dark.text(11, 800, 0xFF0E1222);
        /**
         * The bigger form (tell), for a note that must be read from the sofa while something plays under it (a preview's
         * "Example: Inter v Milan"): everything BIG times the size, its line in full white, its rim in the accent.
         */
        private static final float BIG = 1.45f, BIG_MOST = 760f;
        private final TextPaint bigTitleP = Dark.text(23 * BIG, 700, 0xFFFFFFFF), bigLineP = Dark.text(18 * BIG, 600, 0xFFFFFFFF);
        private final Paint bigRim = Dark.line(Dark.ACCENT, 3f);
        private boolean big;
        private final RectF r = new RectF(), k = new RectF();
        private final Runnable gone = this::away;
        private float w = Ui.f(W);

        Card(Context c) {
            super(c);
            setVisibility(GONE);
            keyP.setTextAlign(Paint.Align.CENTER);
        }

        void ask(boolean second) {
            asking = true;
            big = false;
            set("Sync the clock", "Press ", second ? " at the second half" : " at kick-off", true);
            h.removeCallbacks(gone);
            h.postDelayed(gone, CARD_WAIT_MS);
        }

        void note(String t, String l) {
            asking = false;
            big = false;
            set(t, l, "", false);
            h.removeCallbacks(gone);
            if (moving == 0) h.postDelayed(gone, CARD_DONE_MS);
        }

        /** A note that stays until the next one, or away (the card's preview while its poster is made). */
        void hold(String t, String l) {
            asking = false;
            big = false;
            set(t, l, "", false);
            h.removeCallbacks(gone);
        }

        /** A note in the bigger form, that stays until the next one, or away (what a preview is showing, while it plays). */
        void tell(String t, String l) {
            asking = false;
            big = true;
            set(t, l, "", false);
            h.removeCallbacks(gone);
        }

        /** Its words, fitted once: the card as wide as they need, W to MOST (the bigger form's to BIG_MOST). */
        private void set(String t, String l, String a, boolean withKey) {
            key = withKey;
            float s = big ? BIG : 1f;
            TextPaint tp = big ? bigTitleP : titleP, lp = big ? bigLineP : lineP;
            float pad = Ui.f((68 + 22) * s), keyW = withKey ? Ui.f(36) : 0f;
            float need = Math.max(tp.measureText(t), lp.measureText(l) + keyW + lp.measureText(a)) + pad;
            w = Math.max(Ui.f(W * s), Math.min(Ui.f(big ? BIG_MOST : MOST), need));
            float room = w - pad;
            title = TextFit.fit(t, tp, room);
            line = withKey ? l : TextFit.fit(l, lp, room);
            after = withKey ? TextFit.fit(a, lp, Math.max(0f, room - lp.measureText(l) - keyW)) : "";
            setVisibility(VISIBLE);
            invalidate();
        }

        void away() {
            asking = false;
            h.removeCallbacks(gone);
            setVisibility(GONE);
        }

        @Override protected void onDraw(Canvas c) {
            float s = big ? BIG : 1f;
            TextPaint titleP = big ? bigTitleP : this.titleP, lineP = big ? bigLineP : this.lineP;
            Paint rim = big ? bigRim : this.rim;
            float right = getWidth() - Ui.f(EDGE), top = Ui.f(EDGE), rad = Ui.f(RAD * s);
            r.set(right - w, top, right, top + Ui.f(H * s));
            // the soft shadow: a few faint layers under it, lower and wider each time
            for (int i = 3; i >= 1; i--) {
                shade.setColor((14 * (4 - i)) << 24);
                float d = Ui.f(3f * i);
                c.drawRoundRect(r.left - d, r.top + d, r.right + d, r.bottom + d * 2f, rad + d, rad + d, shade);
            }
            c.drawRoundRect(r, rad, rad, glass);
            float in = rim.getStrokeWidth() / 2f;
            c.drawRoundRect(r.left + in, r.top + in, r.right - in, r.bottom - in, rad, rad, rim);
            // the clock: a ring and its two hands
            float cx = r.left + Ui.f(38 * s), cy = r.centerY(), cr = Ui.f(14 * s);
            clock.setColor(asking ? 0xFF3DDC84 : Dark.ACCENT);
            c.drawCircle(cx, cy, cr, clock);
            c.drawLine(cx, cy, cx, cy - cr * 0.6f, clock);
            c.drawLine(cx, cy, cx + cr * 0.45f, cy, clock);
            float tx = r.left + Ui.f(68 * s);
            OkKey.text(c, title, tx, r.top + Ui.f(34 * s), titleP);
            float base = r.top + Ui.f(62 * s);
            OkKey.text(c, line, tx, base, lineP);
            if (!key) return;
            // the remote's OK key, drawn
            float kx = tx + lineP.measureText(line), kh = Ui.f(26), kc = base - Ui.f(6);
            k.set(kx, kc - kh / 2f, kx + kh, kc + kh / 2f);
            OkKey.draw(c, k.centerX(), kc, kh, 0xFFFFFFFF, 0, 0xFF11131A);
            OkKey.text(c, after, k.right + Ui.f(3), base, lineP);
        }
    }

    // ---- the scoreboard and logo menu (BoardMenu): what its lines say and do -------------------------------------------------

    /** The menu's line under its title as it was last worked out (worked out again as the match is found or read). */
    private String menuNote = "";

    /** The line under the menu's title now: the match, or that there is none yet (what is set is kept for the next one). */
    private String noteNow() {
        String line = menuLine(game, finding, !readings.isEmpty());
        return game == null ? line + "  ·  what you set here is kept for the next match" : line;
    }

    /** The menu's size, height or width line stepped (the board or cover on the screen shows it as it steps). */
    void resize(int line, int step, float aspect) {
        float k = step > 0 ? SIZE_STEP : 1f / SIZE_STEP;
        BoardPrefs.Place p = place();
        switch (line) {
            case BoardMenu.M_SIZE: p.sizeBoard(k, aspect); break;
            case BoardMenu.M_HEIGHT: p.heightBoard(k, aspect); break;
            case BoardMenu.M_WIDTH: p.widthBoard(k, aspect); break;
            case BoardMenu.M_LOGO_SIZE: p.sizeLogo(k); break;
            case BoardMenu.M_LOGO_HEIGHT: p.heightLogo(k); break;
            case BoardMenu.M_LOGO_WIDTH: p.widthLogo(k); break;
            default: break;
        }
    }

    /** The board's looks in the menu's order, the one step away from the look chosen (wrapping round). */
    private BoardBug.Style lookAt(int step) {
        BoardBug.Style[] all = BoardPrefs.looks();
        BoardBug.Style now = BoardPrefs.style(getContext());
        int i = 0;
        for (int k = 0; k < all.length; k++) if (all[k] == now) i = k;
        return all[Math.floorMod(i + step, all.length)];
    }

    /** The menu's My scoreboards: the look as chosen (none) or one of the saved boards, step on from the one in use. */
    private void stepMine(int step) {
        Context c = getContext();
        java.util.List<com.gathin.broadcast.MyBoards.Saved> all = MyBoardStore.all(c);
        if (all.isEmpty()) return;
        String id = BoardPrefs.customId(c);
        int i = -1;
        for (int k = 0; k < all.size(); k++) if (all.get(k).id.equals(id)) i = k;
        int n = Math.floorMod(i + 1 + step, all.size() + 1) - 1;
        BoardPrefs.setCustom(c, n < 0 ? null : all.get(n).id);
        restyle(MyBoardStore.inUse(c));
    }

    /**
     * The menu's Scoreboard switch, the launcher's boardShown: off, the board, what slides out beside it and its pop-ups
     * (the strap, a moment's, the line-ups, one held back) away at once and until it is on again, the kick-off's card too;
     * the cover stays as its own switch says and the game is followed underneath. On, the board comes back as it does.
     */
    void boardShown(boolean on) {
        BoardPrefs.setOn(getContext(), on);
        // Switched off: a game chosen by hand goes with it (Choose a game).
        if (!on && BoardPrefs.handOn(getContext())) BoardPrefs.setHand(getContext(), false, null, null);
        if (!on) {
            held = null;
            drops.clear();
            queuedAt.clear();
            h.removeCallbacks(nextDropRun);
            h.removeCallbacks(hideDropRun);
            h.removeCallbacks(strapWatch);
            dropping = false;
            restartUntil = 0;
            varOut.off();
            drop.gone();
            if (popup != null) {
                BroadcastView v = popup;
                popup = null;
                popupKind = "";
                v.stop();
                removeView(v);
            }
            barAway(false);
            if (card.asking) card.away();
            boardAway("Scoreboard switched off in the menu");
        }
        if (started) update();
    }

    // ---- the score ticker, Up next and my team's colours (BoardTicker) -------------------------------------------------------

    final BoardTicker ticker;

    private void tickerTick(long now) {
        try {
            ticker.tick(now);
        } catch (RuntimeException e) {
            Exec.trouble(e);
            noteError("its extras", e);
        }
    }

    private final BoardTicker.Host extrasHost = new BoardTicker.Host() {
        @Override public Context context() {
            return getContext();
        }

        @Override public Game game() {
            return game;
        }

        @Override public boolean boardShown() {
            return statsHost.boardUp();
        }

        @Override public Rect board() {
            return boardRect;
        }

        @Override public int minute() {
            return statsHost.minute();
        }

        @Override public boolean fullTime() {
            return ftSince >= 0;
        }

        @Override public boolean busy() {
            return overPicture() || dropping || drop.isOut() || !drops.isEmpty() || statsRun.view.isOut() || restartWaiting() || moving != 0;
        }

        @Override public boolean overPicture() {
            return popupShowing() || pageUp(SystemClock.uptimeMillis()) || menu.open || editor.open || centreOpen() || card.asking;
        }

        @Override public boolean clear() {
            return started && !covered && BoardLayer.this.clear() && playingNow;
        }

        @Override public Channel channel() {
            return ch;
        }

        @Override public List<Game> today() {
            return todayGames;
        }

        @Override public View[] around() {
            return new View[]{drop, statsRun.view, preKick.strip, logo};
        }

        @Override public boolean lightMotion() {
            return Motion.light() || Motion.lite();
        }

        @Override public int[] look() {
            BoardBug.StripLook l = bug.stripLook();
            return new int[]{l.ground, l.ink, l.dim, l.block, l.light ? 1 : 0};
        }

        @Override public void teamColour(int c) {
            if (bug.teamColour() != c) bug.teamColour(c);
        }
    };

    private final BoardMenu.Host menuHost = new BoardMenu.Host() {
        @Override public BoardMenu.MenuState state() {
            Context c = getContext();
            BoardMenu.MenuState m = new BoardMenu.MenuState();
            m.boardShown = BoardPrefs.on(c);
            m.logoOn = BoardPrefs.logoOn(c);
            String logoLook = BoardPrefs.logoLook(c);
            m.logoLook = BoardPrefs.logoLookWords(logoLook);
            m.logoBefore = BoardPrefs.logoLookWords(BoardPrefs.nextLogoLook(logoLook, -1));
            m.logoAfter = BoardPrefs.logoLookWords(BoardPrefs.nextLogoLook(logoLook, 1));
            m.logoTag = com.gathin.broadcast.CoverLooks.tagWords(BoardPrefs.logoTag(c), ch == null ? "" : ch.name);
            m.logoHere = chKey.isEmpty() ? "No channel on" : BoardPrefs.channelLogoWords(BoardPrefs.channelLogo(c, chKey), logoLook);
            int st = BoardPrefs.logoStyle(c);
            m.logoStyle = (st + 1) + " of " + com.gathin.broadcast.BrandStyles.COUNT + "  ·  " + com.gathin.broadcast.BrandStyles.name(st);
            String w = BoardPrefs.logoWhat(c);
            m.logoWhat = w.isEmpty() ? "Auto, from the game (" + whatOn("", game) + ")" : w;
            m.logoNameOnly = BoardPrefs.logoNameOnly(c);
            m.logoGround = com.gathin.broadcast.CoverLooks.groundWords(BoardPrefs.logoGround(c));
            m.logoComp = BoardPrefs.logoComp(c);
            m.logoLive = BoardPrefs.logoLive(c);
            m.next = com.gathin.broadcast.LogoExtras.on(c, com.gathin.broadcast.LogoExtras.NEXT);
            m.prayer = com.gathin.broadcast.LogoExtras.on(c, com.gathin.broadcast.LogoExtras.PRAYER);
            m.clock = com.gathin.broadcast.LogoExtras.on(c, com.gathin.broadcast.LogoExtras.CLOCK);
            m.marks = com.gathin.broadcast.LogoExtras.on(c, com.gathin.broadcast.LogoExtras.MARKS);
            BoardBug.Style look = BoardPrefs.style(c);
            m.look = look.label;
            String id = BoardPrefs.customId(c);
            com.gathin.broadcast.MyBoards.Saved mine = id == null ? null : MyBoardStore.get(c, id);
            m.mine = mine == null ? "" : mine.name;
            m.lookNow = shownCustom != null ? (mine != null ? mine.name : shownCustom.name) : look.label;
            m.lookBefore = lookAt(-1).label;
            m.lookAfter = lookAt(1).label;
            BoardPrefs.Place p = place(), std = BoardPrefs.Place.standard();
            m.boardSize = Math.round(p.bh / std.bh * 100);
            m.logoSize = Math.round(p.lw / std.lw * 100);
            m.hand = BoardPrefs.handWords(BoardPrefs.handOn(c), BoardPrefs.handGame(c), BoardPrefs.handLabel(c));
            m.boardHeight = Math.round(p.bh / std.bh * 100);
            m.boardWidth = Math.round(p.ww * 100);
            m.logoHeight = Math.round(p.lh / std.lh * 100);
            m.logoWidth = Math.round(p.lw / std.lw * 100);
            m.lineups = BoardPrefs.lineupsOn(c);
            m.preKick = BoardPrefs.preKick(c);
            m.reveal = BoardPrefs.cardReveal(c);
            m.cardMoment = previewSlot;
            m.cardNote = previewSaid;
            m.tryNote = tryNote;
            m.tryNoteLine = tryNoteLine;
            m.predict = PicksStore.on(c);
            int d = InStep.delay(c, chKey);
            m.timing = d <= 0 ? "Live" : d + " s behind";
            m.usual = BoardMenu.usualWords(InStep.usual(c));
            m.ask = InStep.asking(c);
            m.alerts = BoardPrefs.dropsOn(c);
            m.notify = com.gathin.broadcast.PopUps.modeWords(BoardPrefs.notifyMode(c));
            m.notifyTop = boardAtTop();
            m.notifyScreen = popsOnScreen();
            m.notifyAt = com.gathin.broadcast.PopUps.placeWords(BoardPrefs.notifyPlace(c, m.notifyTop));
            m.notifySize = com.gathin.broadcast.PopUps.sizeWords(BoardPrefs.notifySize(c));
            m.notifyLook = com.gathin.broadcast.PopUps.lookWords(BoardPrefs.notifyLook(c));
            m.matchCard = BoardPrefs.matchCardOn(c);
            m.intros = BoardPrefs.breakIntrosOn(c);
            m.introVideos = intros != null && intros.hasVideos();
            m.lookAhead = BoardPrefs.lookAheadOn(c);
            m.broadcast = BoardPrefs.broadcastOn(c);
            m.breakClips = BoardPrefs.breakClipsOn(c);
            m.breakStats = BoardPrefs.breakStatsOn(c);
            m.gfxBefore = BoardPrefs.gfxOn(c, com.gathin.broadcast.MatchGfx.GROUP_BEFORE);
            m.gfxDuring = BoardPrefs.gfxOn(c, com.gathin.broadcast.MatchGfx.GROUP_DURING);
            m.gfxBreak = BoardPrefs.gfxOn(c, com.gathin.broadcast.MatchGfx.GROUP_BREAK);
            m.var = BoardPrefs.varExplainedOn(c);
            m.spotlight = BoardPrefs.spotlightOn(c);
            m.bans = BoardPrefs.bansOn(c);
            m.aggregate = BoardPrefs.aggregateOn(c);
            m.popups = BoardPrefs.popupWords(BoardPrefs.popupStyle(c));
            m.sound = Sfx.goalName(BoardPrefs.goalSound(c));
            m.goalLook = com.gathin.broadcast.GoalLooks.name(BoardPrefs.goalLook(c));
            m.swish = BoardPrefs.swishOn(c);
            m.popSound = Sfx.popWords(BoardPrefs.popSound(c));
            m.fullTime = BoardPrefs.fullTimeOn(c);
            m.replay = BoardPrefs.storyOn(c, com.gathin.broadcast.Stories.KEY_REPLAY);
            m.liveTable = BoardPrefs.storyOn(c, com.gathin.broadcast.Stories.KEY_TABLE);
            m.ftCard = BoardPrefs.storyOn(c, com.gathin.broadcast.Stories.KEY_FT);
            m.comingUp = BoardPrefs.comingUpOn(c);
            m.comingUpLook = BoardPrefs.comingUpLook(c);
            m.posterArt = com.gathin.broadcast.PosterArt.url(c);
            m.coverMatches = com.gathin.broadcast.CoverSpots.matchesOnly(c);
            m.stats = BoardPrefs.statsOn(c);
            String[] group = com.gathin.broadcast.SideStats.GROUPS[Math.floorMod(statPick, com.gathin.broadcast.SideStats.GROUPS.length)];
            m.statName = group[1];
            m.statOn = BoardPrefs.statOn(c, group[0]);
            m.every = resetEvery;
            m.live = game != null && logo.live;
            m.channel = ch == null ? "" : ChannelEdits.name(ch);
            m.coverHere = badgeCover != null && badgeCover.has();
            ticker.state(m);
            menuNote = noteNow();
            m.note = menuNote;
            return m;
        }

        @Override public void step(int line, int step) {
            Context c = getContext();
            if (ticker.step(line, step)) {
                if (started) update();
                return;
            }
            switch (line) {
                case BoardMenu.M_BOARD: boardShown(!BoardPrefs.on(c)); return;
                case BoardMenu.M_LOGO: BoardPrefs.setLogoOn(c, !BoardPrefs.logoOn(c)); break;
                case BoardMenu.M_LOGO_LOOK:
                    // the launcher's looks over TiviMate (CoverLooks), the channel's own logo first, kept on this TV
                    BoardPrefs.setLogoLook(c, BoardPrefs.nextLogoLook(BoardPrefs.logoLook(c), step));
                    logo.look = BoardPrefs.logoLook(c);
                    logo.invalidate();
                    break;
                case BoardMenu.M_LOGO_TAG:
                    BoardPrefs.setLogoTag(c, com.gathin.broadcast.CoverLooks.nextTag(BoardPrefs.logoTag(c), step));
                    logo.invalidate();
                    break;
                case BoardMenu.M_LOGO_HERE:
                    BoardPrefs.setChannelLogo(c, chKey, BoardPrefs.nextChannelLogo(BoardPrefs.channelLogo(c, chKey), step));
                    break;
                case BoardMenu.M_LOGO_STYLE: BoardPrefs.setLogoStyle(c, BoardPrefs.nextStyle(BoardPrefs.logoStyle(c), step)); break;
                case BoardMenu.M_LOGO_WHAT: BoardPrefs.setLogoWhat(c, BoardPrefs.nextWhat(BoardPrefs.logoWhat(c), step)); break;
                case BoardMenu.M_LOGO_CHANNEL: BoardPrefs.setLogoNameOnly(c, !BoardPrefs.logoNameOnly(c)); break;
                case BoardMenu.M_LOGO_GROUND: BoardPrefs.setLogoGround(c, BoardPrefs.nextGround(BoardPrefs.logoGround(c), step)); break;
                case BoardMenu.M_LOGO_COMP: BoardPrefs.setLogoComp(c, !BoardPrefs.logoComp(c)); break;
                case BoardMenu.M_LOGO_LIVE: BoardPrefs.setLogoLive(c, !BoardPrefs.logoLive(c)); break;
                case BoardMenu.M_LOGO_NEXT:
                case BoardMenu.M_LOGO_PRAYER:
                case BoardMenu.M_LOGO_CLOCK:
                case BoardMenu.M_LOGO_MARKS: {
                    String which = BoardMenu.extraOf(line);
                    com.gathin.broadcast.LogoExtras.set(c, which, !com.gathin.broadcast.LogoExtras.on(c, which));
                    break;
                }
                case BoardMenu.M_LOOK:
                    BoardPrefs.setStyle(c, lookAt(step));
                    restyle(null);
                    break;
                case BoardMenu.M_SIZE:
                case BoardMenu.M_HEIGHT:
                case BoardMenu.M_WIDTH:
                case BoardMenu.M_LOGO_SIZE:
                case BoardMenu.M_LOGO_HEIGHT:
                case BoardMenu.M_LOGO_WIDTH: {
                    float aspect = boardRect.height() > 0 ? boardRect.width() / (float) boardRect.height() * getHeight() / (float) Math.max(1, getWidth()) : 3f;
                    resize(line, step, aspect);
                    BoardPrefs.setPlace(c, chKey, place());
                    break;
                }
                case BoardMenu.M_RESET_SIZE: resetEvery = !resetEvery; return;
                case BoardMenu.M_HAND: stepHand(step); break;
                case BoardMenu.M_LINEUPS: BoardPrefs.setLineupsOn(c, !BoardPrefs.lineupsOn(c)); break;
                case BoardMenu.M_PREKICK: BoardPrefs.setPreKick(c, com.gathin.broadcast.PreKick.step(BoardPrefs.preKick(c), step)); break;
                case BoardMenu.M_CARD_NOW:
                    previewSlot = com.gathin.broadcast.FixturePosters.stepMoment(previewSlot, step);
                    previewSaid = "";
                    break;
                case BoardMenu.M_REVEAL:
                    previewSaid = "";
                    BoardPrefs.setCardReveal(c, com.gathin.broadcast.FixturePosters.step(BoardPrefs.cardReveal(c), step));
                    // the classic card: nothing made ahead any more (another look: made again in it, FixturePosters.Run)
                    if (!com.gathin.broadcast.FixturePosters.poster(BoardPrefs.cardReveal(c))) posters.gone();
                    break;
                case BoardMenu.M_FULLTIME: BoardPrefs.setFullTimeOn(c, !BoardPrefs.fullTimeOn(c)); break;
                case BoardMenu.M_PREDICT:
                    PicksStore.setOn(c, !PicksStore.on(c));
                    if (!PicksStore.on(c)) picks.away();
                    break;
                case BoardMenu.M_REPLAY:
                case BoardMenu.M_LIVE_TABLE:
                case BoardMenu.M_FT_CARD: {
                    String key = line == BoardMenu.M_REPLAY ? com.gathin.broadcast.Stories.KEY_REPLAY
                            : line == BoardMenu.M_LIVE_TABLE ? com.gathin.broadcast.Stories.KEY_TABLE : com.gathin.broadcast.Stories.KEY_FT;
                    BoardPrefs.setStoryOn(c, key, !BoardPrefs.storyOn(c, key));
                    break;
                }
                case BoardMenu.M_COVER_MATCHES:
                    com.gathin.broadcast.CoverSpots.setMatchesOnly(c, !com.gathin.broadcast.CoverSpots.matchesOnly(c));
                    break;
                case BoardMenu.M_COMING_UP:
                    BoardPrefs.setComingUpOn(c, !BoardPrefs.comingUpOn(c));
                    if (!BoardPrefs.comingUpOn(c)) comingUp.gone();
                    break;
                case BoardMenu.M_COMING_UP_LOOK:
                    BoardPrefs.setComingUpLook(c, com.gathin.broadcast.ComingUp.stepLook(BoardPrefs.comingUpLook(c), step));
                    comingUp.look(BoardPrefs.comingUpLook(c));
                    break;
                case BoardMenu.M_STATS:
                    BoardPrefs.setStatsOn(c, !BoardPrefs.statsOn(c));
                    if (!BoardPrefs.statsOn(c)) statsRun.gone();
                    break;
                case BoardMenu.M_STAT_PICK: statPick += step; return;
                case BoardMenu.M_MINE: stepMine(step); break;
                case BoardMenu.M_TIMING: timing(step); break;
                case BoardMenu.M_USUAL: InStep.setUsual(c, BoardMenu.nextUsual(InStep.usual(c), step)); break;
                case BoardMenu.M_ASK: InStep.setAsking(c, !InStep.asking(c)); break;
                case BoardMenu.M_ALERTS: BoardPrefs.setDropsOn(c, !BoardPrefs.dropsOn(c)); break;
                case BoardMenu.M_NOTIFY:
                    BoardPrefs.setNotifyMode(c, com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.MODES, BoardPrefs.notifyMode(c), step));
                    break;
                case BoardMenu.M_NOTIFY_AT: {
                    boolean top = boardAtTop();
                    BoardPrefs.setNotifyPlace(c, top, com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.places(top),
                            BoardPrefs.notifyPlace(c, top), step));
                    // A place is only used on screen: choosing one pops them up there.
                    BoardPrefs.setNotifyMode(c, com.gathin.broadcast.PopUps.SCREEN);
                    break;
                }
                case BoardMenu.M_NOTIFY_SIZE:
                    BoardPrefs.setNotifySize(c, com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.SIZES, BoardPrefs.notifySize(c), step));
                    break;
                case BoardMenu.M_NOTIFY_LOOK:
                    BoardPrefs.setNotifyLook(c, com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.LOOKS, BoardPrefs.notifyLook(c), step));
                    break;
                case BoardMenu.M_MATCH_CARD:
                    BoardPrefs.setMatchCardOn(c, !BoardPrefs.matchCardOn(c));
                    if (!BoardPrefs.matchCardOn(c)) cardGone();
                    break;
                case BoardMenu.M_INTROS:
                    BoardPrefs.setBreakIntrosOn(c, !BoardPrefs.breakIntrosOn(c));
                    if (!BoardPrefs.breaksWanted(c) && intros != null) intros.off();
                    break;
                case BoardMenu.M_BROADCAST:
                    // off: nothing in the breaks from now (anything waiting or playing goes), nothing read ahead
                    BoardPrefs.setBroadcastOn(c, !BoardPrefs.broadcastOn(c));
                    if (!BoardPrefs.broadcastOn(c) && intros != null) intros.broadcastOff();
                    break;
                case BoardMenu.M_BREAK_CLIPS:
                    BoardPrefs.setBreakClipsOn(c, !BoardPrefs.breakClipsOn(c));
                    if (!BoardPrefs.breaksWanted(c) && intros != null) intros.off();
                    break;
                case BoardMenu.M_BREAK_STATS:
                    BoardPrefs.setBreakStatsOn(c, !BoardPrefs.breakStatsOn(c));
                    if (!BoardPrefs.breaksWanted(c) && intros != null) intros.off();
                    break;
                case BoardMenu.M_GFX_BEFORE:
                case BoardMenu.M_GFX_DURING:
                case BoardMenu.M_GFX_BREAK: {
                    String grp = line == BoardMenu.M_GFX_BEFORE ? com.gathin.broadcast.MatchGfx.GROUP_BEFORE
                            : line == BoardMenu.M_GFX_DURING ? com.gathin.broadcast.MatchGfx.GROUP_DURING : com.gathin.broadcast.MatchGfx.GROUP_BREAK;
                    BoardPrefs.setGfxOn(c, grp, !BoardPrefs.gfxOn(c, grp));
                    break;
                }
                case BoardMenu.M_LOOK_AHEAD:
                    // off: the reading stops at once, and the channel plays as it would from its next start
                    BoardPrefs.setLookAheadOn(c, !BoardPrefs.lookAheadOn(c));
                    if (!BoardPrefs.lookAheadOn(c) && intros != null) intros.lookAheadOff();
                    break;
                case BoardMenu.M_VAR: BoardPrefs.setVarExplainedOn(c, !BoardPrefs.varExplainedOn(c)); break;
                case BoardMenu.M_SPOT: BoardPrefs.setSpotlightOn(c, !BoardPrefs.spotlightOn(c)); break;
                case BoardMenu.M_BANS: BoardPrefs.setBansOn(c, !BoardPrefs.bansOn(c)); break;
                case BoardMenu.M_AGG: BoardPrefs.setAggregateOn(c, !BoardPrefs.aggregateOn(c)); break;
                case BoardMenu.M_POPUPS: BoardPrefs.setPopupStyle(c, BoardPrefs.nextPopup(BoardPrefs.popupStyle(c), step)); break;
                case BoardMenu.M_GOAL:
                    // the goal's animation on the board (GoalLooks; no 3D shirt here), for the goals to come
                    BoardPrefs.setGoalLook(c, com.gathin.broadcast.GoalLooks.next(BoardPrefs.goalLook(c), step, false));
                    bug.goalLook(BoardPrefs.goalLook(c));
                    break;
                case BoardMenu.M_SOUND: {
                    String now = BoardPrefs.goalSound(c);
                    int i = 0;
                    for (int k = 0; k < Sfx.GOALS.length; k++) if (Sfx.GOALS[k].equals(now)) i = k;
                    String next = Sfx.GOALS[Math.floorMod(i + step, Sfx.GOALS.length)];
                    BoardPrefs.setGoalSound(c, next);
                    Sfx.goal(c, next);
                    break;
                }
                case BoardMenu.M_SWISH: {
                    boolean on = !BoardPrefs.swishOn(c);
                    BoardPrefs.setSwishOn(c, on);
                    BoardPrefs.setScoreSwishOn(c, on);
                    break;
                }
                case BoardMenu.M_POP_SOUND:
                    BoardPrefs.setPopSound(c, Sfx.nextPop(BoardPrefs.popSound(c), step));
                    // heard as it is chosen (a detailed pop-up's, where Mixed differs from the swish), when the swishes are on
                    Sfx.warm(c, Sfx.popWarm(BoardPrefs.popSound(c)));
                    if (BoardPrefs.swishOn(c)) Sfx.play(c, BoardPrefs.popSfx(c, true, true), 0f, 0.7f);
                    break;
                case BoardMenu.M_RESET: resetEvery = !resetEvery; return;
                default:
                    // New scoreboard and It's just happened: OK only.
                    return;
            }
            if (started) update();
            else layoutAll();
        }

        @Override public boolean ok(int line) {
            Context c = getContext();
            // Preview card: the card over the picture now, in the look chosen, the menu back on this line after it.
            if (line == BoardMenu.M_CARD_NOW) {
                menu.close();
                previewCard(line);
                return true;
            }
            // A line that tries its choice over the picture (BoardMenu.tryOf): the real thing now, then the menu again.
            if (BoardMenu.tryOf(line) != BoardMenu.T_NONE) {
                tryPlay(line);
                return true;
            }
            // Choose a game: every game today, whatever the channel shows; the one picked pinned (GamePickerScreen).
            if (line == BoardMenu.M_HAND) {
                menu.close();
                tv.push(new GamePickerScreen(tv, ch, BoardLayer.this::handPicked));
                return true;
            }
            // What needs the match itself, with none on this channel now.
            if (line == BoardMenu.M_RESET_SIZE) {
                BoardPrefs.resetSizes(c, chKey, resetEvery);
                place = null;
                if (started) update();
                else layoutAll();
                menu.refresh();
                return true;
            }
            if (game == null && (line == BoardMenu.M_NOW || line == BoardMenu.M_MOVE || line == BoardMenu.M_MOVE_LOGO
                    || line == BoardMenu.M_LINEUPS)) {
                menu.close();
                card.note("No match on this channel now", "The match on this channel, when there is one");
                return true;
            }
            // The family's logo cover (CoverHere), on any channel, a match or not.
            if (line == BoardMenu.M_COVER_LINE_UP) {
                menu.close();
                if (badgeCover != null) badgeCover.lineUp();
                return true;
            }
            if (line == BoardMenu.M_COVER_REMOVE) {
                menu.close();
                if (badgeCover != null && badgeCover.has()) {
                    badgeCover.remove();
                    card.note("Logo cover removed", "This channel's own logo again");
                }
                return true;
            }
            if (line == BoardMenu.M_STAT_PICK) {
                String key = com.gathin.broadcast.SideStats.GROUPS[Math.floorMod(statPick, com.gathin.broadcast.SideStats.GROUPS.length)][0];
                BoardPrefs.setStatOn(c, key, !BoardPrefs.statOn(c, key));
                menu.refresh();
                return true;
            }
            switch (line) {
                case BoardMenu.M_MOVE: menu.close(); startMove(1); return true;
                case BoardMenu.M_MOVE_LOGO: menu.close(); startMove(2); return true;
                case BoardMenu.M_LINEUPS: menu.close(); lineups(true); return true;
                case BoardMenu.M_MINE:
                    // The board in use (or the look's own colours) in the editor, the board over the match changing with it.
                    menu.close();
                    editor.show(BoardPrefs.customId(c), false);
                    return true;
                case BoardMenu.M_NEW:
                    menu.close();
                    editor.show(null, true);
                    return true;
                case BoardMenu.M_MATCH:
                    menu.close();
                    openCentre();
                    return true;
                case BoardMenu.M_INTRO_NOW: {
                    // the board's competition's intro, else the Premier League's, over the picture (BreakIntros)
                    menu.close();
                    String[] why = intros == null ? new String[]{BreakIntros.NO_VIDEOS, ""} : intros.playNow();
                    if (why != null) card.note(why[0], why[1]);
                    return true;
                }
                case BoardMenu.M_PREDICT: {
                    // the score picker for the profile in use, before kick-off (BoardPicks)
                    menu.close();
                    String[] why = picks.openPicker(game, System.currentTimeMillis(),
                            words -> card.note("Pick saved", words + " · hidden from the family until kick-off"), null);
                    if (why != null) card.note(why[0], why[1]);
                    return true;
                }
                case BoardMenu.M_TRY:
                    // the test screen over the channel, its place this channel's when saved
                    menu.close();
                    tv.push(new TryBoardsScreen(tv, chKey));
                    return true;
                case BoardMenu.M_NOW: {
                    int d = InStep.justHappened(c, chKey, changeSeen);
                    steady.reset();
                    menu.close();
                    card.note(d >= 0 ? "Lined up" : "Nothing to line up with",
                            d >= 0 ? InStep.words(d) + " · the scoreboard and alerts wait for your channel" : "Press it as a goal, a card or the kick-off shows");
                    return true;
                }
                case BoardMenu.M_TIMING:
                    return true;
                case BoardMenu.M_RESET:
                    if (resetEvery) BoardPrefs.resetAllPlaces(c);
                    else BoardPrefs.resetPlace(c, chKey);
                    place = null;
                    if (started) update();
                    else layoutAll();
                    card.note("Back in the standard places", "The scoreboard and the logo's cover, " + (resetEvery ? "on every channel" : "on this channel"));
                    return true;
                default:
                    return false;
            }
        }

    };

    // ---- the menu's previews (MenuPreviews): the board and the cover in what Left and Right choose ---------------------------

    /** What a board preview needs, taken on the main thread: the three looks (or saved boards) and the match as it shows. */
    private static final class BoardSnap {
        final BoardBug.Style[] styles = new BoardBug.Style[3];
        final com.gathin.broadcast.BoardSpec[] specs = new com.gathin.broadcast.BoardSpec[3];
        BoardBug.Look look;
        String gameId, slug, comp, home, away, homeFull, homeShort, awayFull, awayShort, homeId, awayId, goalLook;
        boolean crests;
        Bitmap homeCrest, awayCrest, compPic, compLight;
        /** Goal animation's previews: each one's look, the board drawn this far into a home goal (-1: no goal). */
        String[] goalLooks;
        long goalAt = -1;
    }

    /** How far into its goal the board is drawn for Goal animation's previews: its moment well under way. */
    static final long PREVIEW_GOAL_MS = 900L;

    /** The small screens' pop-up kinds: none; out of the board; a strip on screen in the board's look; the broadcast
     * lower third; the classic pop-up's bar; a page only OK can show; a live plate; a card poster; the card itself. */
    static final int MAP_OFF = 0, MAP_OUT = 1, MAP_STRIP = 2, MAP_BROADCAST = 3, MAP_BAR = 4, MAP_PAGE = 5, MAP_PLATE = 6, MAP_POSTER = 7,
            MAP_CARD = 8;

    /** What a small-screen preview needs: the screen, the board where it stands, and for each of the three what pops up and where. */
    private static final class MapSnap {
        int sw, sh, dropW, dropH;
        final Rect board = new Rect();
        BoardSnap bs;
        final int[] type = new int[3];
        final String[] place = new String[3], style = new String[3];
        final float[] factor = new float[3], scale = new float[3];
        final Bitmap[] thumb = new Bitmap[3];
        com.gathin.broadcast.BroadcastPop.Spec spec;
        BoardBug.StripLook strip;
        boolean sideLeft;
    }

    /** Pure: the small screen's pop-up kind for a kick-off and goal pop-up style. */
    static int mapOf(String style) {
        if (com.gathin.broadcast.PopLooks.OFF.equals(style)) return MAP_OFF;
        if (com.gathin.broadcast.PosterPops.isPoster(style)) return MAP_POSTER;
        if (com.gathin.broadcast.LivePopUpPlates.plateFor(style, com.gathin.broadcast.LivePopUpPlates.FOOTBALL) != null) return MAP_PLATE;
        return com.gathin.broadcast.PopLooks.CLASSIC.equals(style) ? MAP_BAR : MAP_PAGE;
    }

    /** Pure: a poster look's name under its small picture: as it is, an example fixture's, or the look really shown in its place. */
    static String thumbName(String words, String wanted, String made, boolean example, boolean tried) {
        if (!tried) return words;
        if (made == null || made.isEmpty()) return words + "  ·  no picture for it";
        if (com.gathin.broadcast.PosterLooks.known(wanted) && !com.gathin.broadcast.PosterLooks.AUTO.equals(wanted) && !wanted.equals(made)) {
            return words + "  ·  shows " + com.gathin.broadcast.FixturePosters.words(made);
        }
        return example ? words + "  ·  an example" : words;
    }

    /** The poster looks' small pictures for the menu's previews ({picture or null, the look made, "1" for an example}), the last few. */
    final java.util.LinkedHashMap<String, Object[]> posterThumbs = new java.util.LinkedHashMap<>(8, 0.75f, true);
    private final java.util.HashSet<String> thumbsMaking = new java.util.HashSet<>();
    static final int THUMBS_MOST = 8;

    /**
     * A poster look's small picture for the menu (main thread): the one kept, else asked for now on the posters' thread
     * (the match's own when the look can be made for it, else an example the artwork has, else the look it really gets)
     * and null until it is in, when the previews are drawn again.
     */
    private Object[] posterThumb(String look) {
        Game g = game;
        String key = look + "|" + (g == null ? "" : g.id);
        Object[] have = posterThumbs.get(key);
        int sw = getWidth(), sh = getHeight();
        if (have != null || thumbsMaking.contains(key) || Exec.inline || sw <= 0 || sh <= 0) return have;
        thumbsMaking.add(key);
        Context app = getContext().getApplicationContext();
        com.gathin.broadcast.FixturePosters.Inputs mine = g == null ? null : posterInputs(g, look, true);
        com.gathin.broadcast.PosterPreviews.Match picked = g == null ? null : previewMatch(g);
        String channel = ch == null || ch.name == null ? "" : ch.name, logoUrl = ch == null || ch.logo == null ? "" : ch.logo;
        int tall = Math.max(64, Ui.px(MenuPreviews.SCREEN_H));
        com.gathin.broadcast.FixturePosters.worker().execute(() -> {
            Object[] got = {null, "", ""};
            try {
                PosterShot shot = posterShot(app, look, picked, mine, channel, logoUrl, sw, sh, 1f);
                if (shot != null) {
                    Bitmap big = shot.still.picture;
                    int w = Math.max(8, Math.round(tall * shot.still.aspect()));
                    got = new Object[]{Bitmap.createScaledBitmap(big, w, tall, true), shot.still.look, shot.names != null ? "1" : ""};
                    shot.still.recycle();
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                Exec.trouble(e);
            }
            Object[] made = got;
            Exec.main(() -> {
                thumbsMaking.remove(key);
                posterThumbs.put(key, made);
                java.util.Iterator<String> it = posterThumbs.keySet().iterator();
                while (posterThumbs.size() > THUMBS_MOST && it.hasNext()) {
                    it.next();
                    it.remove();
                }
                if (menu.open && menu.previews != null) menu.previews.again();
            });
        });
        return null;
    }

    /** A poster made for the menu (a try, a small picture): its picture, the example fixture's clubs (null: the match's own), what to say of it. */
    private static final class PosterShot {
        com.gathin.broadcast.PosterPops.Still still;
        String[] names, note;
        /** The two sides' crests (their addresses), and their competition (its slug, its name), for the card's bar. */
        String[] crests = {"", ""}, comp = {"", ""};
    }

    /**
     * The posters' thread: the poster in look at the pop-up's size, as the card preview chooses: the match's own (mine,
     * picked) when the look can be made for it, else a fixture the artwork has in that look (an example), else the look
     * the match really gets; null when none can be made.
     */
    private static PosterShot posterShot(Context app, String look, com.gathin.broadcast.PosterPreviews.Match picked,
            com.gathin.broadcast.FixturePosters.Inputs mine, String channel, String logoUrl, int sw, int sh, float scale) {
        long now = System.currentTimeMillis();
        com.gathin.broadcast.PosterArt.Manifest art = com.gathin.broadcast.PosterArt.shared(app).manifest(now);
        com.gathin.broadcast.FixturePosters.World world = com.gathin.broadcast.FixturePosters.live(app);
        List<com.gathin.broadcast.PosterPreviews.Try> plan = com.gathin.broadcast.PosterPreviews.plan(look, picked, new ArrayList<>(), art, now);
        boolean free = !com.gathin.broadcast.PosterLooks.known(look) || com.gathin.broadcast.PosterLooks.AUTO.equals(look);
        PosterShot out = new PosterShot();
        com.gathin.broadcast.PosterPops.Still kept = null;
        for (com.gathin.broadcast.PosterPreviews.Try t : plan) {
            com.gathin.broadcast.FixturePosters.Inputs in = t.example() ? com.gathin.broadcast.PosterPreviews.inputs(t, look) : mine;
            if (in == null) continue;
            if (t.example()) {
                in.channel = channel;
                in.channelLogoUrl = logoUrl;
            }
            com.gathin.broadcast.PosterPops.Still st = com.gathin.broadcast.PosterPops.make(app, in, world, sw, sh, scale, false);
            if (st == null) continue;
            if (free || look.equals(st.look)) {
                out.still = st;
                out.names = t.example() ? com.gathin.broadcast.PosterPreviews.names(t) : null;
                out.crests = new String[]{nz(in.match.homeCrestUrl), nz(in.match.awayCrestUrl)};
                break;
            }
            // the match's own in the next look: kept in hand, shown if no picture in the look chosen is found
            if (!t.example() && kept == null) kept = st;
            else st.recycle();
        }
        if (out.still == null) {
            out.still = kept;
            kept = null;
            if (out.still != null) out.note = com.gathin.broadcast.FixturePosters.previewNote(look, out.still.look);
        } else if (out.names != null) {
            out.note = com.gathin.broadcast.PosterPreviews.exampleNote(out.names[0], out.names[1]);
        }
        if (kept != null) kept.recycle();
        return out.still == null ? null : out;
    }

    /** What a cover preview needs: the three looks (or styles), what the cover shows besides, the board's colours, its shape. */
    private static final class LogoSnap {
        final String[] looks = new String[3];
        final int[] styles = new int[3];
        final com.gathin.broadcast.CoverLooks.Parts parts = new com.gathin.broadcast.CoverLooks.Parts();
        /** The cover's details' previews: each one's own parts (null: the same for all three). */
        com.gathin.broadcast.CoverLooks.Parts[] partsAt;
        BoardBug.StripLook strip;
        Channel ch;
        boolean live;
        float aspect, edge;
    }

    /** The board and the cover the previews are drawn with: made on the main thread, then used only on the worker's. */
    private BoardBug previewBug;
    private CoverArt previewArt;

    /** A made-up match for a board's preview with none on the channel. */
    private static BoardBug.Look sampleLook() {
        BoardBug.Look l = new BoardBug.Look();
        l.home = "HOM";
        l.away = "AWY";
        l.score = "1–0";
        l.clock = "67'";
        l.live = true;
        l.homeColour = 0xFF1E5BB8;
        l.awayColour = 0xFFC8102E;
        return l;
    }

    private final MenuPreviews.Painter menuPainter = new MenuPreviews.Painter() {
        @Override public Object snapshot(int kind, String[] names) {
            Context c = getContext();
            // (the preview beside the line keeps off the board itself: where it stands now)
            menu.avoid.set(boardRect);
            if (MenuPreviews.screens(kind)) return mapSnap(kind, names);
            if (kind == MenuPreviews.GOAL) {
                // the board as it is, mid-goal, in each goal animation
                BoardSnap s = boardNow();
                String now = BoardPrefs.goalLook(c);
                s.goalLooks = new String[3];
                for (int i = 0; i < 3; i++) {
                    s.goalLooks[i] = i == 1 ? now : com.gathin.broadcast.GoalLooks.next(now, i - 1, false);
                    names[i] = com.gathin.broadcast.GoalLooks.name(s.goalLooks[i]);
                }
                s.goalAt = PREVIEW_GOAL_MS;
                return s;
            }
            if (kind == MenuPreviews.BOARD || kind == MenuPreviews.MINE) {
                if (previewBug == null) previewBug = new BoardBug(c);
                BoardSnap s = new BoardSnap();
                if (kind == MenuPreviews.BOARD) {
                    for (int i = 0; i < 3; i++) {
                        s.styles[i] = lookAt(i - 1);
                        names[i] = s.styles[i].label;
                    }
                } else {
                    java.util.List<com.gathin.broadcast.MyBoards.Saved> all = MyBoardStore.all(c);
                    String id = BoardPrefs.customId(c);
                    int at = -1;
                    for (int k = 0; k < all.size(); k++) if (all.get(k).id.equals(id)) at = k;
                    for (int i = 0; i < 3; i++) {
                        // as stepMine steps: none (the look as chosen), then each saved board, round again
                        int n = all.isEmpty() ? -1 : Math.floorMod(at + 1 + i - 1, all.size() + 1) - 1;
                        s.specs[i] = n < 0 ? null : all.get(n).spec;
                        s.styles[i] = BoardPrefs.style(c);
                        names[i] = n < 0 ? "None (" + s.styles[i].label + ")" : all.get(n).name;
                    }
                }
                matchInto(s);
                return s;
            }
            if (previewArt == null) previewArt = new CoverArt(c);
            LogoSnap s = new LogoSnap();
            logoParts(s.parts);
            String general = BoardPrefs.logoLook(c), here = BoardPrefs.logoLookHere(c, chKey);
            int style = BoardPrefs.logoStyle(c);
            boolean detail = kind >= MenuPreviews.COVER_WHAT && kind <= MenuPreviews.COVER_GROUND;
            if (detail) s.partsAt = new com.gathin.broadcast.CoverLooks.Parts[3];
            String chName = ch == null ? "" : ch.name;
            for (int i = 0; i < 3; i++) {
                int step = i - 1;
                s.styles[i] = style;
                if (detail) {
                    // the cover as it is on this channel, with each choice of the detail the line sets
                    com.gathin.broadcast.CoverLooks.Parts p = new com.gathin.broadcast.CoverLooks.Parts();
                    logoParts(p);
                    s.partsAt[i] = p;
                    s.looks[i] = BoardPrefs.LEAVE.equals(here) ? general : here;
                    if (kind == MenuPreviews.COVER_WHAT) {
                        String now = BoardPrefs.logoWhat(c), v = step == 0 ? now : BoardPrefs.nextWhat(now, step);
                        p.what = whatOn(v, game);
                        names[i] = v.isEmpty() ? "Auto (" + p.what + ")" : v;
                    } else if (kind == MenuPreviews.COVER_TAG) {
                        String now = BoardPrefs.logoTag(c), v = step == 0 ? now : com.gathin.broadcast.CoverLooks.nextTag(now, step);
                        p.tag = com.gathin.broadcast.CoverLooks.tagShown(v, chName);
                        names[i] = com.gathin.broadcast.CoverLooks.tagWords(v, chName);
                    } else if (kind == MenuPreviews.COVER_GROUND) {
                        int now = BoardPrefs.logoGround(c), v = step == 0 ? now : BoardPrefs.nextGround(now, step);
                        p.ground = v;
                        names[i] = com.gathin.broadcast.CoverLooks.groundWords(v);
                    } else {
                        // two choices: the one now, and the other once
                        boolean only = step == 0 ? p.nameOnly : !p.nameOnly;
                        p.nameOnly = only;
                        names[i] = step < 0 ? "" : only ? "General" : "Sports";
                    }
                    continue;
                }
                if (kind == MenuPreviews.LOGO) {
                    s.looks[i] = BoardPrefs.nextLogoLook(general, step);
                    names[i] = BoardPrefs.logoLookWords(s.looks[i]);
                } else if (kind == MenuPreviews.STYLE) {
                    // the styles drawn in their own look, whatever the look chosen
                    s.looks[i] = com.gathin.broadcast.CoverLooks.Look.STYLES.name();
                    s.styles[i] = BoardPrefs.nextStyle(style, step);
                    names[i] = com.gathin.broadcast.BrandStyles.name(s.styles[i]);
                } else {
                    if (chKey.isEmpty()) return null;
                    String own = BoardPrefs.nextChannelLogo(BoardPrefs.channelLogo(c, chKey), step);
                    s.looks[i] = own == null ? general : own;
                    names[i] = BoardPrefs.channelLogoWords(own, general);
                }
            }
            if (BoardPrefs.LEAVE.equals(here) && kind == MenuPreviews.LOGO) {
                // this channel keeps its own logo: the looks still drawn, as they would be on the rest
                s.looks[1] = general;
            }
            s.strip = bug.stripLook();
            s.ch = ch;
            s.live = game != null && logo.live;
            BoardPrefs.Place p = place();
            int sw = getWidth() > 0 ? getWidth() : 1920, sh = getHeight() > 0 ? getHeight() : 1080;
            s.aspect = Math.max(0.2f, p.lw * sw / Math.max(1f, p.lh * sh));
            s.edge = Math.max(2f, Ui.f(2));
            return s;
        }

        @Override public void paint(Canvas cv, int w, int hh, int kind, int step, Object snap) {
            if (snap instanceof BoardSnap) {
                BoardSnap s = (BoardSnap) snap;
                BoardBug b = previewBug;
                int i = step + 1;
                dress(b, s, i);
                // as big as fits, at its own shape (as placeOf sizes it over the picture)
                float tall = b.tall();
                int bh = Math.max(8, Math.round(hh * 0.9f));
                int bw = b.natural(Math.round(bh / Math.max(1f, tall) * tall));
                if (bw > w * 0.96f) {
                    bh = Math.max(8, Math.round(bh * w * 0.96f / bw));
                    bw = b.natural(bh);
                }
                bw = Math.min(bw, w);
                b.layout(0, 0, bw, bh);
                int saved = cv.save();
                cv.translate((w - bw) / 2f, (hh - bh) / 2f);
                b.draw(cv);
                cv.restoreToCount(saved);
                return;
            }
            if (snap instanceof MapSnap) {
                paintMap(cv, w, hh, step + 1, (MapSnap) snap);
                return;
            }
            LogoSnap s = (LogoSnap) snap;
            int i = step + 1;
            if (BoardPrefs.LEAVE.equals(s.looks[i])) return;
            float cw = Math.min(w * 0.94f, hh * 0.92f * s.aspect), ch2 = cw / s.aspect;
            com.gathin.broadcast.CoverLooks.Parts parts = s.partsAt != null ? s.partsAt[i] : s.parts;
            parts.style = s.styles[i];
            int saved = cv.save();
            cv.translate((w - cw) / 2f, (hh - ch2) / 2f);
            previewArt.draw(cv, cw, ch2, s.looks[i], s.strip, s.ch, s.edge, s.live, false, menu.previews::again, parts);
            cv.restoreToCount(saved);
        }
    };

    /** The worker's thread: the previews' board dressed as its i-th preview (the look or saved board, the match, the goal). */
    private static void dress(BoardBug b, BoardSnap s, int i) {
        if (s.specs[i] != null) b.custom(s.specs[i]);
        else {
            b.custom(null);
            b.style(s.styles[i]);
        }
        if (s.gameId != null) {
            b.game(s.gameId);
            b.competition(s.slug, s.comp);
            b.names(s.home, s.away);
            b.clubNames(s.homeFull, s.homeShort, s.awayFull, s.awayShort);
            b.teams(s.homeId, s.awayId);
            b.crests(s.crests);
            b.images(s.homeCrest, s.awayCrest, s.compPic);
            if (s.compLight != null) b.competitionLight(s.compLight);
        } else {
            b.competition(null, null);
            b.names("Home", "Away");
            b.crests(false);
            b.images(null, null, null);
        }
        b.goalLook(s.goalLooks != null ? s.goalLooks[i] : s.goalLook);
        b.set(s.look);
        b.shownAt(1f);
        // (the one board draws every preview: a goal only where it is asked for)
        b.goalNow(s.goalAt >= 0 ? 1 : -1, s.goalAt);
    }

    /** The match as the previews' board shows it (main thread): the game on the channel, else a made-up one. */
    private void matchInto(BoardSnap s) {
        Game g = game;
        BoardBug.Look l = bug.look();
        s.look = g == null || l == null || l.home.isEmpty() ? sampleLook() : l;
        if (g != null) {
            s.gameId = g.id;
            s.slug = g.slug;
            s.comp = boardComp(g);
            s.home = full(g.homeFull, g.homeName);
            s.away = full(g.awayFull, g.awayName);
            s.homeFull = g.homeFull;
            s.homeShort = g.homeName;
            s.awayFull = g.awayFull;
            s.awayShort = g.awayName;
            s.homeId = g.homeId;
            s.awayId = g.awayId;
            s.crests = g.homeLogo != null || g.awayLogo != null;
            s.homeCrest = crestHome;
            s.awayCrest = crestAway;
            s.compPic = compPic;
            s.compLight = bug.competitionLight();
        }
        s.goalLook = BoardPrefs.goalLook(getContext());
    }

    /** The board as it is now, for a preview that only shows it (all three the same). */
    private BoardSnap boardNow() {
        if (previewBug == null) previewBug = new BoardBug(getContext());
        BoardSnap s = new BoardSnap();
        for (int i = 0; i < 3; i++) {
            s.styles[i] = BoardPrefs.style(getContext());
            s.specs[i] = shownCustom;
        }
        matchInto(s);
        return s;
    }

    /** A small-screen preview's three (main thread): what each of the line's choices pops up, and where. */
    private MapSnap mapSnap(int kind, String[] names) {
        Context c = getContext();
        MapSnap s = new MapSnap();
        s.sw = getWidth() > 0 ? getWidth() : 1920;
        s.sh = getHeight() > 0 ? getHeight() : 1080;
        s.board.set(boardRect);
        s.bs = boardNow();
        s.strip = bug.stripLook();
        s.sideLeft = sideLeft;
        boolean top = boardAtTop();
        String mode = BoardPrefs.notifyMode(c), place = BoardPrefs.notifyPlace(c, top), size = BoardPrefs.notifySize(c),
                look = BoardPrefs.notifyLook(c);
        s.dropH = dropHeight(Math.max(8, boardRect.height()));
        s.dropW = Math.min(popRoom(), Math.round(s.dropH * 7.5f));
        int onScreen = com.gathin.broadcast.PopUps.broadcast(look) ? MAP_BROADCAST : MAP_STRIP;
        for (int i = 0; i < 3; i++) {
            int step = i - 1;
            s.place[i] = place;
            s.factor[i] = com.gathin.broadcast.BroadcastPop.sizeFactor(size);
            s.scale[i] = com.gathin.broadcast.PopUps.scale(size);
            s.type[i] = onScreen;
            switch (kind) {
                case MenuPreviews.NOTIFY: {
                    String m = step == 0 ? mode : com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.MODES, mode, 1);
                    if (!com.gathin.broadcast.PopUps.onScreen(m)) s.type[i] = MAP_OUT;
                    names[i] = com.gathin.broadcast.PopUps.modeWords(m);
                    break;
                }
                case MenuPreviews.PLACE:
                    if (step != 0) s.place[i] = com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.places(top), place, step);
                    names[i] = com.gathin.broadcast.PopUps.placeWords(s.place[i]);
                    break;
                case MenuPreviews.SIZE: {
                    String z = step == 0 ? size : com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.SIZES, size, step);
                    s.factor[i] = com.gathin.broadcast.BroadcastPop.sizeFactor(z);
                    s.scale[i] = com.gathin.broadcast.PopUps.scale(z);
                    names[i] = com.gathin.broadcast.PopUps.sizeWords(z);
                    break;
                }
                case MenuPreviews.NOTIFY_LOOK: {
                    String l = step == 0 ? look : com.gathin.broadcast.PopUps.step(com.gathin.broadcast.PopUps.LOOKS, look, 1);
                    s.type[i] = com.gathin.broadcast.PopUps.broadcast(l) ? MAP_BROADCAST : MAP_STRIP;
                    names[i] = com.gathin.broadcast.PopUps.lookWords(l);
                    break;
                }
                case MenuPreviews.POPUP: {
                    String now = BoardPrefs.popupStyle(c), st = step == 0 ? now : BoardPrefs.nextPopup(now, step);
                    s.style[i] = st;
                    s.type[i] = mapOf(st);
                    s.scale[i] = com.gathin.broadcast.PosterPops.scale(size);
                    names[i] = BoardPrefs.popupWords(st);
                    if (s.type[i] == MAP_POSTER) names[i] = thumbInto(s, i, com.gathin.broadcast.PosterPops.look(st), names[i]);
                    break;
                }
                default: {
                    String now = BoardPrefs.cardReveal(c), md = step == 0 ? now : com.gathin.broadcast.FixturePosters.step(now, step);
                    s.style[i] = md;
                    names[i] = com.gathin.broadcast.FixturePosters.words(md);
                    if (com.gathin.broadcast.FixturePosters.CLASSIC.equals(md)) s.type[i] = MAP_PAGE;
                    else {
                        s.type[i] = MAP_CARD;
                        names[i] = thumbInto(s, i, md, names[i]);
                    }
                    break;
                }
            }
        }
        // a line of two choices: the one now, and the other once
        if (kind == MenuPreviews.NOTIFY || kind == MenuPreviews.NOTIFY_LOOK) names[0] = "";
        boolean lower = false;
        for (int i = 0; i < 3; i++) lower |= s.type[i] == MAP_BROADCAST && names[i] != null && !names[i].isEmpty();
        if (lower) {
            // the sample goal's lower third, as the pop-ups read it (rendered on the worker's thread, for this screen)
            BoardDrop.Drop d = own("GOAL", GOAL);
            d.side = 1;
            d.line = TrySamples.SCORER + " 67'";
            d.title = d.line;
            d.gameId = TrySamples.GAME_ID;
            try {
                com.gathin.broadcast.LowerThird.Note n = notes.note(d);
                s.spec = n == null ? null : com.gathin.broadcast.BroadcastPop.of(n);
            } catch (RuntimeException e) {
                Exec.trouble(e);
            }
        }
        return s;
    }

    /** A poster look's small picture into the i-th of s (asked for when it is not in yet); its name as it then reads. */
    private String thumbInto(MapSnap s, int i, String look, String words) {
        Object[] t = posterThumb(look);
        if (t == null) return words;
        s.thumb[i] = (Bitmap) t[0];
        return thumbName(words, look, (String) t[1], "1".equals(t[2]), true);
    }

    /** The small screens' own paints and shapes (the worker's thread only). */
    private final Paint mapP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mapT = Dark.text(40, Type.SEMIBOLD, 0xFFFFFFFF);
    private final RectF mapR = new RectF();

    /** The worker's thread: the i-th small screen: the picture, the board where it stands, what pops up and where (screen pixels, scaled). */
    private void paintMap(Canvas cv, int w, int hh, int i, MapSnap s) {
        Context c = getContext();
        float k = Math.min(w / (float) s.sw, hh / (float) s.sh), ox = (w - s.sw * k) / 2f, oy = (hh - s.sh * k) / 2f;
        Paint p = mapP;
        TextPaint tp = mapT;
        int type = s.type[i], sw = s.sw, sh = s.sh;
        Rect b = s.board;
        // the picture: a dark ground, a paler band low down as a pitch would be, a thin edge
        mapR.set(ox, oy, ox + sw * k, oy + sh * k);
        int saved = cv.save();
        cv.clipRect(mapR);
        cv.translate(ox, oy);
        cv.scale(k, k);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF15222C);
        cv.drawRect(0, 0, sw, sh, p);
        p.setColor(0xFF1D3A33);
        cv.drawRect(0, sh * 0.56f, sw, sh, p);
        if (type != MAP_CARD && s.bs != null && !b.isEmpty()) {
            dress(previewBug, s.bs, i);
            previewBug.layout(0, 0, b.width(), b.height());
            int at = cv.save();
            cv.translate(b.left, b.top);
            previewBug.draw(cv);
            cv.restoreToCount(at);
        }
        tp.setTextSize(sh * 0.062f);
        tp.setColor(0xFFFFFFFF);
        switch (type) {
            case MAP_OUT: {
                float x = s.sideLeft ? b.left - s.dropW : b.right;
                paintStrip(cv, s, x, b.top, s.dropW, s.dropH);
                break;
            }
            case MAP_BROADCAST: {
                com.gathin.broadcast.BroadcastPop.Frames f = s.spec == null ? null
                        : com.gathin.broadcast.BroadcastPop.render(c, s.spec, sw, sh, s.factor[i]);
                if (f != null && f.usable()) {
                    int[] at = com.gathin.broadcast.PopUps.at(s.place[i], sw, sh, b.left, b.top, b.width(), b.height(), f.width, f.height);
                    if (at != null) {
                        int in = cv.save();
                        cv.translate(at[0], at[1]);
                        com.gathin.broadcast.BroadcastPop.draw(cv, f, 1f);
                        cv.restoreToCount(in);
                    }
                    f.recycle();
                    break;
                }
                if (f != null) f.recycle();
            }
            // fall through: the lower third can't be drawn just now: the strip where it would be
            case MAP_STRIP: {
                int pw = Math.round(s.dropW * s.scale[i]), ph = Math.round(s.dropH * s.scale[i]);
                int[] at = com.gathin.broadcast.PopUps.at(s.place[i], sw, sh, b.left, b.top, b.width(), b.height(), pw, ph);
                if (at != null) paintStrip(cv, s, at[0], at[1], pw, ph);
                break;
            }
            case MAP_BAR: {
                // the classic pop-up's bar where its page draws it (kickoff.js: its 1920 x 1080 stage, centred)
                float ks = Math.min(sw / 1920f, sh / 1080f), bx = (sw - 1920f * ks) / 2f, by = (sh - 1080f * ks) / 2f;
                mapR.set(bx + 411f * ks, by + 824f * ks, bx + 1509f * ks, by + 1012f * ks);
                plate(cv, mapR, "Home v Away", tp, p);
                break;
            }
            case MAP_PLATE: {
                int[] size = com.gathin.broadcast.LivePopUpPlates.size(s.style[i], sw, sh, false);
                int[] at = size[0] <= 0 ? null
                        : com.gathin.broadcast.LivePopUpPlates.place(s.place[i], sw, sh, b.left, b.top, b.width(), b.height(), size[0], size[1]);
                if (at != null) {
                    mapR.set(at[0], at[1], at[0] + size[0], at[1] + size[1]);
                    plate(cv, mapR, "Home v Away", tp, p);
                }
                break;
            }
            case MAP_POSTER: {
                Bitmap t = s.thumb[i];
                float aspect = t != null && !t.isRecycled() ? t.getWidth() / (float) Math.max(1, t.getHeight()) : 0.5f;
                int[] box = com.gathin.broadcast.PosterPops.fit(s.place[i], aspect, sw, sh, b.left, b.top, b.width(), b.height(), s.scale[i], false);
                if (box == null) break;
                mapR.set(box[0], box[1], box[0] + box[2], box[1] + box[3]);
                p.setColor(0xFF0E1222);
                cv.drawRoundRect(mapR, box[2] * 0.05f, box[2] * 0.05f, p);
                mapR.bottom -= box[4];
                if (t != null && !t.isRecycled()) cv.drawBitmap(t, null, mapR, p);
                p.setColor(Dark.ACCENT);
                cv.drawRect(mapR.left, mapR.bottom, mapR.right, mapR.bottom + Math.max(2f, box[4] * 0.06f), p);
                break;
            }
            case MAP_CARD: {
                // the card: over the whole picture, dimmed; the look's poster in its tall form
                Bitmap t = s.thumb[i];
                p.setColor(0xB3000000);
                cv.drawRect(0, 0, sw, sh, p);
                float th = sh * 0.94f, tw = t != null && !t.isRecycled() ? th * t.getWidth() / Math.max(1, t.getHeight()) : th * 0.5f;
                mapR.set((sw - tw) / 2f, (sh - th) / 2f, (sw + tw) / 2f, (sh + th) / 2f);
                if (t != null && !t.isRecycled()) cv.drawBitmap(t, null, mapR, p);
                else {
                    p.setColor(0xFF1B2433);
                    cv.drawRoundRect(mapR, tw * 0.05f, tw * 0.05f, p);
                }
                break;
            }
            case MAP_PAGE:
                words(cv, "Try it to see this one", sw / 2f, sh * 0.5f, tp);
                break;
            default:
                words(cv, "Off", sw / 2f, sh * 0.5f, tp);
                break;
        }
        cv.restoreToCount(saved);
        // its edge
        mapR.set(ox + 1f, oy + 1f, ox + sw * k - 1f, oy + sh * k - 1f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(0x4DFFFFFF);
        cv.drawRect(mapR, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** A pop-up's strip in the board's look, with the sample goal: its chip, the scorer and the minute. */
    private void paintStrip(Canvas cv, MapSnap s, float x, float y, float w, float h) {
        Paint p = mapP;
        TextPaint tp = mapT;
        mapR.set(x, y, x + w, y + h);
        p.setColor(s.strip.ground | 0xFF000000);
        cv.drawRoundRect(mapR, h * 0.16f, h * 0.16f, p);
        float pad = h * 0.16f, cw = h * 1.5f;
        mapR.set(x + pad, y + h * 0.22f, x + pad + cw, y + h * 0.78f);
        p.setColor(GOAL);
        cv.drawRoundRect(mapR, h * 0.1f, h * 0.1f, p);
        tp.setTextSize(h * 0.34f);
        tp.setColor(0xFF06210F);
        words(cv, "GOAL", mapR.centerX(), mapR.centerY(), tp);
        tp.setColor(s.strip.ink);
        tp.setTextSize(h * 0.36f);
        String who = TrySamples.SCORER + " 67'";
        float tx = mapR.right + pad, room = x + w - pad - tx;
        if (tp.measureText(who) > room) tp.setTextSize(tp.getTextSize() * Math.max(0.5f, room / tp.measureText(who)));
        cv.drawText(who, tx, y + h / 2f - (tp.ascent() + tp.descent()) / 2f, tp);
        tp.setColor(0xFFFFFFFF);
    }

    /** A dark plate with a line across it and words in its middle: a pop-up shown by where it is and how big. */
    private static void plate(Canvas cv, RectF r, String say, TextPaint tp, Paint p) {
        p.setColor(0xF2101828);
        cv.drawRoundRect(r, r.height() * 0.12f, r.height() * 0.12f, p);
        p.setColor(Dark.ACCENT);
        cv.drawRect(r.left + r.height() * 0.12f, r.bottom - r.height() * 0.1f, r.right - r.height() * 0.12f, r.bottom - r.height() * 0.06f, p);
        tp.setTextSize(Math.min(r.height() * 0.4f, r.width() * 0.09f));
        words(cv, say, r.centerX(), r.centerY() - r.height() * 0.06f, tp);
    }

    /** Words centred on a point. */
    private static void words(Canvas cv, String say, float cx, float cy, TextPaint tp) {
        cv.drawText(say, cx - tp.measureText(say) / 2f, cy - (tp.ascent() + tp.descent()) / 2f, tp);
    }

    /** Timing: the board (its clock, its score and its alerts) a step later (1) or sooner (-1), as the launcher's. */
    private void timing(int step) {
        Context c = getContext();
        InStep.nudge(c, chKey, step * InStep.STEP_S);
        steady.reset();
        if (time.anchor != null && game != null) {
            long[] anchor = BoardClock.moved(time.anchor, step * InStep.STEP_S * 1000L);
            time.anchor = anchor;
            BoardPrefs.setAnchor(c, BoardClock.anchorWords(game.id, anchor[0], anchor[1] - anchorAhead, (int) anchor[2]));
        }
    }

    // ---- previews ------------------------------------------------------------------------------------------------------------

    /**
     * Tests and previews: game g taken as the one found for the channel playing now, with the readings so far (as the
     * scores' poll had them), and the board shown as the screen has it; not looked for or read again for a while.
     */
    void found(Game g, List<BoardClock.Reading> rs) {
        Channel c = tv.live.channel();
        long now = System.currentTimeMillis();
        chKey = c == null ? "" : c.key;
        ch = c;
        place = null;
        take(g, now);
        for (BoardClock.Reading r : rs) BoardClock.add(readings, r);
        nextFind = now + REFIND_MS;
        nextPoll = now + POLL_IDLE_MS;
        nextSummary = now + SUMMARY_MS;
        if (started) update();
    }

    /** Whether the cover over the channel's logo is on the screen now. */
    boolean coverUp() {
        return logo.getVisibility() == VISIBLE;
    }

    /** Previews: game g with these readings, as the screen shows it at now (delayS behind), what's out beside it, the menu. */
    void preview(Game g, List<BoardClock.Reading> rs, long now, int delayS, BoardDrop.Drop d, boolean withMenu, boolean withCard) {
        chKey = "preview";
        InStep.setDelay(getContext(), chKey, delayS);
        take(g, now);
        for (BoardClock.Reading r : rs) BoardClock.add(readings, r);
        announced[1] = 4;
        long screenNow = now - delayS * 1000L;
        BoardClock.Reading r = BoardClock.atScreen(readings, screenNow);
        BoardBug.Look l = r == null || r.state == Game.PRE ? preLook(g) : look(g, r);
        if (l.live && r != null) {
            double secs = BoardClock.clockSecs(r, screenNow);
            if (secs >= 0) l.clock = BoardClock.clockWords(secs);
            l.added = com.gathin.broadcast.AddedTime.boardAdded(BoardClock.addedWords(l.clock, r.detail, announced), false);
            l.stoppage = BoardClock.inAddedTime(l.clock, r.detail);
            l.et = com.gathin.broadcast.TwoLegs.etWords(BoardClock.periodOf(l.clock, r.detail), com.gathin.broadcast.Spotlight.minute(l.clock), true);
        }
        bug.set(l);
        layoutAll();
        bug.setVisibility(VISIBLE);
        bug.shownAt(1f);
        up = true;
        logo.setVisibility(BoardPrefs.logoOn(getContext()) ? VISIBLE : INVISIBLE);
        logo.live = l.live;
        logo.look = BoardPrefs.logoLookHere(getContext(), chKey);
        logoParts(logo.parts);
        layoutAll();
        if (d != null && popsOnScreen()) {
            // Notifications up on the screen: the pop-up where it goes, all there.
            LayoutParams b = (LayoutParams) bug.getLayoutParams();
            popUp(d, dropHeight(b.height), shortRoom(b.height, popRoom()));
            drop.showNow(d, 0, 0f, 1f);
        } else if (d != null) {
            LayoutParams b = (LayoutParams) bug.getLayoutParams();
            drop.detach(false, true, false);
            drop.place(bug.stripLook(), boardH * TEXT, tuck, sideLeft, dropHead());
            beside(drop.widthFor(d, dropHeight(b.height), shortRoom(b.height, sideMax)));
            drop.showNow(d, 0, 0f, 1f);
        }
        if (withMenu) {
            resetEvery = false;
            menu.show();
        }
        if (withCard) card.ask(false);
    }
}
