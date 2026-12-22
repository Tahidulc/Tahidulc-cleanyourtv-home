package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.Stories;
import com.gathin.broadcast.StoryArt;
import com.gathin.broadcast.StoryRun;
import com.gathin.broadcast.StoryView;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.PlayerPhotos;

import java.util.ArrayList;
import java.util.function.Supplier;

/**
 * The story cards over the player's picture, as Homefield TV's (Stories, StoryRun: when; StoryArt: how they look;
 * StoryView: the card up), for the board's own game: a goal's "How it happened" and the live table beside the board, the
 * full-time summary in the middle, in the board's look. What they say comes from what the board has read already (ESPN's
 * summary, FotMob's read of the game: nothing read for them alone); each drawn off the main thread. One at a time, never
 * with anything else of the board's out (ScoreBoard's busy). A tap on a card puts it away.
 */
final class BoardStories {
    /** What it asks of the board (ScoreBoard). */
    interface Host {
        /** The board's own game as on the picture (null: none). */
        Game game();

        /** The board up over the picture. */
        boolean boardUp();

        /** The picture can take a card (the full player, the board's layer up, nothing over the picture). */
        boolean clear();

        /** Something of the board's out or due (a pop-up, a goal's restart, the stats, an alert, the line-ups, a page). */
        boolean busy();

        AsSeen.Picture picture();

        /** ESPN's summary for the game (null: none read). */
        Espn.Summary summary();

        /** FotMob's read for the game (null: none). */
        FotMob.Match match();

        /** The picture's frame {x, y, w, h} on the root, and the board's place in it {x, y, w, h} (w 0: none). */
        Rect frame();

        Rect board();

        StoryArt.Look look();

        Bitmap crest(boolean home);

        /** Whether FotMob's pictures may be fetched. */
        boolean photos();

        /** The card's view at x, y (on the root), w by h. */
        void place(StoryView v, int x, int y, int w, int h);

        /** Reduced motion: a plain fade. */
        boolean still();

        /** Where the family puts the pop-ups for the board where it is (PopUps' place); null: the cards' own places. */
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

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    /** A card's switch (Stories.KEY_*): on unless switched off. */
    static boolean on(Context c, String key) {
        android.content.SharedPreferences p = prefs(c);
        // The full-time summary in the middle (score, scorers, man of the match) off: the fixture poster says full time
        // instead (asked for). Switched off once; on again only if chosen in the menu.
        if (!p.getBoolean("story_ft_off_once", false)) {
            p.edit().putBoolean(com.gathin.broadcast.Stories.KEY_FT, false).putBoolean("story_ft_off_once", true).apply();
        }
        return p.getBoolean(key, !com.gathin.broadcast.Stories.KEY_FT.equals(key));
    }

    static void setOn(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).apply();
    }

    final StoryView view;
    final StoryRun run;
    private final Host host;
    private final Context c;
    private StoryArt art;
    private long lastTick;

    BoardStories(Context c, Host host) {
        this.c = c.getApplicationContext();
        this.host = host;
        view = new StoryView(c);
        view.setOnClickListener(v -> dismiss());
        run = new StoryRun(new StoryRun.Host() {
            @Override public boolean on(String key) {
                return BoardStories.on(BoardStories.this.c, key);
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
                return BoardStories.facts(host.game(), host.summary(), host.match());
            }

            @Override public boolean show(String kind, Object card) {
                return make(kind, card);
            }
        });
    }

    /** Pure but for the game: what the cards are given (the board's game, ESPN's summary, FotMob's read). */
    static StoryRun.Facts facts(Game g, Espn.Summary s, FotMob.Match m) {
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
        if (m != null) {
            f.shots = m.shotsRaw;
            f.fmHome = m.homeTeamId;
            f.potm = m.potm;
        }
        return f;
    }

    private static String name(String name, String code) {
        return name != null && !name.isEmpty() ? name : code == null ? "" : code;
    }

    /** Each look at the board (main thread, a few times a second): the card whose time has come, once a second. */
    void tick(long now) {
        if (now - lastTick < 1_000L && now >= lastTick) return;
        lastTick = now;
        run.tick(now);
    }

    /** A goal of the board's game reached the picture. */
    void goal(Game g, int side, long now) {
        if (g == null || g.id == null) return;
        String[] row = com.gathin.broadcast.Moments.lastGoal(g.goals, side);
        if (row != null) run.goal(g.id, row, side, now);
    }

    /** Full time reached the picture for the board's game (PlayerIntro, as its full-time run is due). */
    void fullTime(Game g) {
        if (g == null || g.id == null) return;
        Game own = host.game();
        if (own != null && g.id.equals(own.id)) run.fullTime(g.id, System.currentTimeMillis());
    }

    /** Whether the full-time card is due or out for the game (the full-time table and stats wait for it). */
    boolean holdsFullTime(String gameId) {
        return run.holdsFullTime(gameId, System.currentTimeMillis());
    }

    /** A card out or being made. */
    boolean busy() {
        return view.isOut() || run.out(System.currentTimeMillis());
    }

    /** A tap (or Back): a card out goes (true: it was). */
    boolean dismiss() {
        if (!view.isOut()) return false;
        view.fold();
        return true;
    }

    /** Away at once (another channel, the small window). */
    void gone() {
        view.gone();
        run.closed();
    }

    private boolean previewing;

    /** Previews and tests: this card made and out now, as its time would bring it. */
    boolean preview(String kind, Object card) {
        previewing = true;
        return make(kind, card);
    }

    /** The card drawn off the main thread (its pictures first), then out where it goes. */
    private boolean make(String kind, Object card) {
        Rect fr = host.frame();
        int sh = fr.height();
        if (fr.width() <= 0 || sh <= 0) return false;
        StoryArt.Look look = host.look();
        Bitmap hc = host.crest(true), ac = host.crest(false);
        if (art == null) art = new StoryArt(c);
        StoryArt a = art;
        boolean photos = host.photos();
        if (card instanceof Stories.Replay) {
            Stories.Replay d = (Stories.Replay) card;
            int[] wh = Stories.size(Stories.REPLAY, sh);
            int id = d.shot != null ? d.shot.playerId : 0;
            drawThen(kind, () -> a.replay(d, look, photos ? photo(id, d.scorer) : null, d.home ? hc : ac, wh[0], wh[1]), false, wh);
            return true;
        }
        if (card instanceof Stories.Table) {
            // the live table in the Sky look (SkyTable): ten rows round the match's two clubs, about a third of the picture,
            // where the family puts the pop-ups
            Stories.Table d = (Stories.Table) card;
            Game g = host.game();
            com.gathin.broadcast.SkyTable.Data td = com.gathin.broadcast.SkyTable.ofStory(d, g == null ? "" : g.slug,
                    g == null ? "" : g.leagueName, host.compLogo());
            float k = com.gathin.broadcast.SkyTable.popScale(fr.width(), sh);
            int[] wh = com.gathin.broadcast.SkyTable.popSize(td, k);
            drawThen(kind, () -> {
                com.gathin.broadcast.SkyTable.readCrests(c, td, com.gathin.broadcast.SkyTable.POP_CREST_PX);
                return com.gathin.broadcast.SkyTable.popUp(c, td, k);
            }, false, wh);
            return true;
        }
        if (card instanceof Stories.Summary) {
            Stories.Summary d = (Stories.Summary) card;
            int[] wh = Stories.size(Stories.FT, sh);
            drawThen(kind, () -> a.fullTime(d, look, hc, ac, photos && !d.motm.isEmpty() ? photo(d.motmId, d.motm) : null, wh[0], wh[1]), true, wh);
            return true;
        }
        return false;
    }

    /** A player's FotMob picture by his id, else his name as FotMob has read it (off the main thread; null: none). */
    private Bitmap photo(int id, String name) {
        try {
            int pid = id > 0 ? id : name == null || name.isEmpty() ? 0 : FotMob.playerId(name);
            return pid > 0 ? PlayerPhotos.picture(c, FotMob.photoUrl(pid)) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void drawThen(String kind, Supplier<Bitmap> draw, boolean middle, int[] wh) {
        App.io.execute(() -> {
            Bitmap b = null;
            try {
                b = draw.get();
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none then
            }
            Bitmap got = b;
            App.main.post(() -> {
                if (got == null || !previewing && !host.clear()) {
                    if (got != null) got.recycle();
                    run.closed();
                    return;
                }
                Rect fr = host.frame(), bd = host.board();
                // the live table where the family puts the pop-ups (the board kept clear); the other cards in their own places
                String place = Stories.TABLE.equals(kind) ? host.popPlace() : null;
                int[] at = place != null ? com.gathin.broadcast.PopUps.at(place, fr.width(), fr.height(), bd.left, bd.top, bd.width(), bd.height(), wh[0], wh[1])
                        : Stories.at(middle, fr.width(), fr.height(), bd.left, bd.top, bd.width(), bd.height(), wh[0], wh[1]);
                host.place(view, fr.left + at[0], fr.top + at[1], wh[0], wh[1]);
                long hold = Stories.FT.equals(kind) ? Stories.FT_MS : Stories.TABLE.equals(kind) ? Stories.TABLE_MS : Stories.REPLAY_MS;
                view.show(kind, got, hold, host.still(), host.sound(kind), run::closed);
            });
        });
    }
}
