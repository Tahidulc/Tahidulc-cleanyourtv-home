package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.Stories;
import com.gathin.broadcast.StoryArt;
import com.gathin.broadcast.StoryRun;
import com.gathin.broadcast.StoryView;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.StoryFeed;

import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * The story cards over Homefield TV's picture (Stories, StoryRun: when; StoryArt: how they look; StoryView: the card up),
 * for the board's own game: a goal's "How it happened" and the live table beside the board, the full-time summary in the
 * middle; in the board's look. What they say comes from what the board already has (its summary, FotMob's shared read at
 * most once a minute, only while a goal's or the full-time card is due); each card drawn off the main thread, its
 * pictures asked for first. One at a time, never with anything else of the board's out (BoardLayer's busy).
 */
final class BoardStories {
    /** What it asks of the board (BoardLayer). */
    interface Host {
        Game game();

        /** The board up over the plain live picture. */
        boolean boardUp();

        /** The plain live picture, nothing of the app's over it. */
        boolean clear();

        /** Something of the board's out or due (a pop-up, a goal's restart, the stats, an alert, the line-ups, a page). */
        boolean busy();

        AsSeen.Picture picture();

        Espn.Summary summary();

        /** The board's place on the screen (empty: none), the screen's size. */
        Rect board();

        int width();

        int height();

        /** The board's pop-outs' look, the clubs' colours. */
        StoryArt.Look look();

        /** A club's crest as the board draws it (null: none). */
        Bitmap crest(boolean home);

        /** A player's picture by his name, club and ESPN id, off the main thread; then() on the main thread (null: none). */
        void face(String name, String club, String id, Consumer<Bitmap> then);

        /** The card's view at x, y, w by h. */
        void place(StoryView v, int x, int y, int w, int h);

        /** The family's lighter tier: a plain fade. */
        boolean still();

        /** Where the family puts the pop-ups (PopUps' place); null: the cards' own places beside the board and in the middle. */
        default String popPlace() {
            return null;
        }

        /** The competition's logo as the board has it (the live table's header draws it in white; null: none). */
        default Bitmap compLogo() {
            return null;
        }

        /** A card's sound as it comes in and goes (the pop-up sound chosen); null: none. */
        default com.gathin.broadcast.LivePopUpView.Sound sound(String kind) {
            return null;
        }
    }

    /**
     * The cards' size on the screen, a share of Stories' own: about a fifth smaller, as the family asked of the big panels,
     * so they cover less of the picture.
     */
    static final float SMALLER = 0.8f;

    /** Pure: a size {w, h} made SMALLER. */
    static int[] smaller(int[] wh) {
        return new int[]{Math.round(wh[0] * SMALLER), Math.round(wh[1] * SMALLER)};
    }

    /**
     * Pure: where a card w by h goes: where the family puts the pop-ups (place, PopUps.at), the board kept clear, as every
     * other pop-up; without a place, Stories' own (beside the board, the summary in the middle).
     */
    static int[] where(String place, boolean middle, int sw, int sh, Rect bd, int w, int h) {
        if (place != null) return com.gathin.broadcast.PopUps.at(place, sw, sh, bd.left, bd.top, bd.width(), bd.height(), w, h);
        return Stories.at(middle, sw, sh, bd.left, bd.top, bd.width(), bd.height(), w, h);
    }

    final StoryView view;
    final StoryRun run;
    private final Host host;
    private final Context c;
    private StoryArt art;
    private StoryFeed.Read fm;
    private String fmFor = "";
    private long nextRead;
    private boolean reading;
    /** Checks only: FotMob's reads asked for; false: none (the tests hand them in). */
    int readsAsked;
    boolean readsOn = true;

    BoardStories(Context c, Host host) {
        this.c = c;
        this.host = host;
        view = new StoryView(c);
        run = new StoryRun(new StoryRun.Host() {
            @Override public boolean on(String key) {
                return BoardPrefs.storyOn(c, key);
            }

            @Override public String gameId() {
                Game g = host.game();
                return g == null ? null : g.id;
            }

            @Override public boolean busy() {
                return host.busy();
            }

            @Override public boolean room(boolean board) {
                return host.clear() && (!board || host.boardUp());
            }

            @Override public AsSeen.Picture picture() {
                return host.picture();
            }

            @Override public StoryRun.Facts facts() {
                return BoardStories.facts(host.game(), host.summary(), fm != null && host.game() != null && host.game().id.equals(fmFor) ? fm : null);
            }

            @Override public boolean show(String kind, Object card) {
                return make(kind, card);
            }
        });
    }

    /** Pure but for the game: what the cards are given ({the board's game, its summary, FotMob's part}). */
    static StoryRun.Facts facts(Game g, Espn.Summary s, StoryFeed.Read fm) {
        if (g == null || g.id == null) return null;
        StoryRun.Facts f = new StoryRun.Facts();
        f.gameId = g.id;
        f.homeId = g.homeId == null ? "" : g.homeId;
        f.awayId = g.awayId == null ? "" : g.awayId;
        f.homeName = name(g.homeName, g.home);
        f.awayName = name(g.awayName, g.away);
        f.league = com.gathin.broadcast.FullTimeFeed.hasTable(g.slug);
        f.goals = g.goals == null ? new ArrayList<>() : new ArrayList<>(g.goals);
        if (s != null) {
            f.standings = s.standings;
            f.events = new ArrayList<>(s.events);
            f.stats = new ArrayList<>(s.stats);
        }
        if (fm != null) {
            f.shots = fm.shots;
            f.fmHome = fm.homeTeamId;
            f.potm = fm.potm;
        }
        return f;
    }

    private static String name(String name, String code) {
        return name != null && !name.isEmpty() ? name : code == null ? "" : code;
    }

    /** Each second (main thread): FotMob's shared read when a card wants it, then the card whose time has come. */
    void tick(long now) {
        Game g = host.game();
        if (g != null && g.id != null && !g.id.equals(fmFor)) {
            fmFor = g.id;
            fm = null;
            nextRead = 0;
        }
        if (readsOn && g != null && run.wantsRead() && !reading && now >= nextRead) read(g, now);
        run.tick(now);
    }

    /** FotMob's part for the cards (its read shared with the board's, at most once a minute), off the main thread. */
    private void read(Game g, long now) {
        reading = true;
        readsAsked++;
        nextRead = now + 60_000L;
        Exec.io(() -> {
            StoryFeed.Read r = null;
            try {
                r = StoryFeed.read(g);
            } catch (RuntimeException ignored) {
                // read again next time
            }
            StoryFeed.Read got = r;
            Exec.main(() -> {
                reading = false;
                if (got != null && g.id.equals(fmFor)) fm = got;
            });
        });
    }

    /** Tests and previews: FotMob's part as if read now. */
    void readNow(String gameId, StoryFeed.Read r) {
        fmFor = gameId;
        fm = r;
    }

    /** A goal of the board's game reached the picture. */
    void goal(Game g, String[] goal, int side, long now) {
        if (g != null) run.goal(g.id, goal, side, now);
    }

    /** Full time reached the picture for the board's game. */
    void fullTime(Game g, long now) {
        if (g != null) run.fullTime(g.id, now);
    }

    /** Whether the full-time card is due or out for the game (the full-time table and stats wait for it). */
    boolean holdsFullTime(String gameId) {
        return run.holdsFullTime(gameId, System.currentTimeMillis());
    }

    /** A card out or being made. */
    boolean busy() {
        return view.isOut() || run.out(System.currentTimeMillis());
    }

    /** OK or Back: a card out goes (true: it was). */
    boolean dismiss() {
        if (!view.isOut()) return false;
        view.fold();
        return true;
    }

    /** Away at once (another channel, the board away for good). */
    void gone() {
        view.gone();
        run.closed();
    }

    /** Previews and tests: this card made and out now, as its time would bring it. */
    boolean preview(String kind, Object card) {
        previewing = true;
        return make(kind, card);
    }

    private boolean previewing;

    /** The card drawn off the main thread (its pictures first), then out where it goes. */
    private boolean make(String kind, Object card) {
        Game g = host.game();
        int sw = host.width(), sh = host.height();
        if (sw <= 0 || sh <= 0) return false;
        StoryArt.Look look = host.look();
        Bitmap hc = host.crest(true), ac = host.crest(false);
        if (art == null) art = new StoryArt(c);
        StoryArt a = art;
        if (card instanceof Stories.Replay) {
            Stories.Replay d = (Stories.Replay) card;
            int[] wh = smaller(Stories.size(Stories.REPLAY, sh));
            Consumer<Bitmap> draw = photo -> drawThen(kind, () -> a.replay(d, look, photo, d.home ? hc : ac, wh[0], wh[1]), false, wh);
            host.face(d.scorer, d.home ? name(g == null ? null : g.homeName, null) : name(g == null ? null : g.awayName, null), d.athlete, draw);
            return true;
        }
        if (card instanceof Stories.Table) {
            // the live table in the Sky look (SkyTable): ten rows round the match's two clubs, about a third of the screen,
            // at the family's pop-up place
            Stories.Table d = (Stories.Table) card;
            com.gathin.broadcast.SkyTable.Data td = com.gathin.broadcast.SkyTable.ofStory(d, g == null ? "" : g.slug,
                    g == null ? "" : BoardLayer.boardComp(g), host.compLogo());
            float k = com.gathin.broadcast.SkyTable.popScale(sw, sh);
            int[] wh = com.gathin.broadcast.SkyTable.popSize(td, k);
            drawThen(kind, () -> {
                com.gathin.broadcast.SkyTable.readCrests(c, td, com.gathin.broadcast.SkyTable.POP_CREST_PX);
                return com.gathin.broadcast.SkyTable.popUp(c, td, k);
            }, false, wh);
            return true;
        }
        if (card instanceof Stories.Summary) {
            Stories.Summary d = (Stories.Summary) card;
            int[] wh = smaller(Stories.size(Stories.FT, sh));
            Consumer<Bitmap> draw = photo -> drawThen(kind, () -> a.fullTime(d, look, hc, ac, photo, wh[0], wh[1]), true, wh);
            if (d.motm.isEmpty()) draw.accept(null);
            else host.face(d.motm, d.motmHome ? name(g == null ? null : g.homeName, null) : name(g == null ? null : g.awayName, null), "", draw);
            return true;
        }
        return false;
    }

    private void drawThen(String kind, java.util.function.Supplier<Bitmap> draw, boolean middle, int[] wh) {
        Exec.io(() -> {
            Bitmap b = null;
            try {
                b = draw.get();
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none then
            }
            Bitmap got = b;
            Exec.main(() -> {
                if (got == null || !previewing && !host.clear()) {
                    if (got != null) got.recycle();
                    run.closed();
                    return;
                }
                Rect bd = host.board();
                int[] at = where(host.popPlace(), middle, host.width(), host.height(), bd, wh[0], wh[1]);
                host.place(view, at[0], at[1], wh[0], wh[1]);
                long hold = Stories.FT.equals(kind) ? Stories.FT_MS : Stories.TABLE.equals(kind) ? Stories.TABLE_MS : Stories.REPLAY_MS;
                view.show(kind, got, hold, host.still(), host.sound(kind), run::closed);
            });
        });
    }
}
