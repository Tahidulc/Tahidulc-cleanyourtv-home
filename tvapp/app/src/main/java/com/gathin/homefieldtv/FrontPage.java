package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.gathin.broadcast.ComingUp;
import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.CategorySet;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MyList;
import com.gathin.homefieldtv.engine.Perf;
import com.gathin.homefieldtv.engine.PlaylistRows;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.Shelves;
import com.gathin.homefieldtv.engine.StartQuiet;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.sports.Competitions;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;
import com.gathin.homefieldtv.sports.TodayFeed;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home style Cover (the family: "Build The Cover with Matchday when my teams play"): one page under the shell's bar.
 * The big picture is one of up to five featured things (the next game on the family's channels when it starts within a
 * day, the films and series Home's spotlight picks, then programmes on now), with its buttons; under it a strip of four
 * tiles (Live now, Continue watching, Coming up, My List; one with nothing to show gives its place to the next best
 * thing). While a club the family follows plays (from an hour before kick-off to a quarter of an hour after full time:
 * MatchdayTakeover) the Matchday panel takes the picture's place, with the other games' scores in a line over the strip.
 *
 * <p>It comes up at once from what is already known (the films and series from the catalogue's rows as kept, the
 * fixtures as read last, the games as the hub read them last); everything else is found off the main thread. The games
 * are read as the Sports hub reads them (TodayFeed, its cadence) and only while Home is on show; the clocks tick in the
 * view (FrontView), nothing here runs by the second.
 */
final class FrontPage implements FrontView.Host {
    /** The games are read again this long after a read ended while a game of the family's has the picture (the hub's own pace). */
    static final long REFRESH_MS = 30_000L;
    /** And otherwise only when what was read is this old (a minute's tick asks). */
    static final long IDLE_REFRESH_MS = 10 * 60_000L;
    /** The posters' name on the shelf, and their size here (ComingUpPoster's shape at this many px a design px). */
    static final String ROW = "tv-cover";
    static final float POSTER_K = 620f / com.gathin.broadcast.ComingUpArt.H;

    private final TvActivity tv;
    private FrontView view;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ZoneId zone = ZoneId.systemDefault();

    /** The spotlight's films and series, and the tiles made from the catalogue (off the main thread: fill). */
    private List<Front.Feature> picks = new ArrayList<>();
    private Front.Tile resumeTile, listTile;
    private List<Front.Tile> titleTiles = new ArrayList<>();
    private boolean making, makeAgain;
    private int round;

    /** The channels with a programme on now (picked off the main thread), when, and until when their cards hold. */
    private List<LiveNowRow.On> livePicks;
    private boolean livePicking;
    private long livePickedAt, liveUntil = Long.MAX_VALUE;
    private final Runnable liveKnown = this::liveAgain;
    private boolean liveAgainDue;

    /** Coming up's panels as read (or as kept last), and the posters made of them. */
    private List<ComingUp.Panel> comingAll = new ArrayList<>();
    private boolean comingAsking;
    private ComingUpRow posters;
    private final Runnable comingShelved = this::comingChanged;
    private final com.gathin.broadcast.ComingUpPhotos.Listener comingPhotos = () -> {
        if (view != null) view.postersChanged();
    };

    /** Today's football as read last, and when; each game's full time as first seen here, and the channel found for it. */
    private List<Game> games = new ArrayList<>();
    private long gamesAt;
    private boolean reading, onShow;
    private static final Map<String, Long> ENDED = new HashMap<>();
    private static final Set<String> WAS_LIVE = new HashSet<>();
    private final Map<String, Matching.Row> watchOn = new HashMap<>();
    private final Set<String> lookedUp = new HashSet<>();
    private final Runnable readAgain = this::readGames;
    private long previewNow;
    private Set<String> previewClubs;
    /** Previews and tests gave the fixtures or the games: nothing is read after that. */
    private boolean previewed;

    FrontPage(TvActivity tv) {
        this.tv = tv;
    }

    View build() {
        FrameLayout f = new FrameLayout(tv);
        view = new FrontView(tv);
        view.setHost(this);
        f.addView(view, new FrameLayout.LayoutParams(-1, -1));
        view.addClocks(f);
        shown();
        return f;
    }

    FrontView view() {
        return view;
    }

    void shown() {
        if (view == null) return;
        view.setActive(tv.tabs() == null || !tv.tabs().active());
        view.setShowing(true);
        fill();
        pickLive();
        listen(true);
        compose();
        askComing();
        gamesAtOnce();
    }

    void hidden() {
        listen(false);
        h.removeCallbacks(readAgain);
        if (view != null) {
            view.setShowing(false);
            view.forget();
        }
    }

    /** Each minute: the tiles' times left, the featured game's count, whether a game takes the picture, older reads again. */
    void tick() {
        if (view == null) return;
        long now = now();
        if (now >= liveUntil || now - livePickedAt > 5 * 60_000L) pickLive();
        if (ComingUpTv.kept(now).isEmpty()) askComing();
        compose();
        matchday();
        if (onShow && now - gamesAt > IDLE_REFRESH_MS) readGames();
        view.postersChanged();
    }

    void catalogChanged() {
        fill();
    }

    void channelsChanged() {
        pickLive();
    }

    private long now() {
        return previewNow > 0 ? previewNow : System.currentTimeMillis();
    }

    // ---- the films and series -------------------------------------------------------------------------------------------

    private static final class Made {
        final List<Front.Feature> picks = new ArrayList<>();
        final List<Front.Tile> titles = new ArrayList<>();
        Front.Tile resume, list;
    }

    /**
     * The spotlight's picks, Continue watching and My List made off the main thread (at once in previews), handed over
     * on it. While the films and series are let go (live TV played) they stay as they were until read back.
     */
    private void fill() {
        if (view == null) return;
        if (Catalog.get(tv).asleep()) return;
        if (making) {
            makeAgain = true;
            return;
        }
        making = true;
        int was = ++round;
        List<CategorySet.Entry> entries = PlaylistRows.of(tv, CategorySet.HOME);
        Exec.work(() -> {
            long t0 = System.nanoTime();
            Made m;
            try {
                m = make(entries);
            } catch (RuntimeException e) {
                m = null;
            }
            Perf.ms("home.cover.rows", (System.nanoTime() - t0) / 1_000_000L, m == null ? "failed" : m.picks.size() + " picks");
            Made got = m;
            Runnable done = () -> {
                making = false;
                if (got != null && was == round && view != null) {
                    picks = got.picks;
                    titleTiles = got.titles;
                    resumeTile = got.resume;
                    listTile = got.list;
                    compose();
                }
                if (makeAgain) {
                    makeAgain = false;
                    fill();
                }
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** Off the main thread: what Home's spotlight picks (its hero row's titles with a wide picture), and the tiles. */
    private Made make(List<CategorySet.Entry> entries) {
        Made m = new Made();
        Catalog cat = Catalog.get(tv);
        CategorySet.Entry hero = null;
        for (CategorySet.Entry e : entries) if (PlaylistRows.HERO.equals(e.id)) hero = e;
        Shelves.Shelf shelf = null;
        if (hero != null) {
            shelf = Shelves.kept(tv, hero);
            if (shelf == null) shelf = hero.tmdb() ? Shelves.local(tv, hero) : Shelves.make(tv, hero);
        }
        Set<String> seen = new HashSet<>();
        if (shelf != null) {
            for (Shelves.Pick p : shelf.picks) {
                if (p.title == null || !seen.add(p.title.key)) continue;
                Catalog.Details d = cat.cachedDetails(p.title);
                String wide = LoungePage.wide(p, d);
                if (wide.isEmpty()) continue;
                if (m.picks.size() < Front.MOST) m.picks.add(feature(p, d, wide));
                else if (m.titles.size() < Front.TILES) m.titles.add(titleTile(p, d, wide));
            }
        }
        // Continue watching: the latest thing part-watched that the playlists still have
        for (Resume.Point p : Resume.all(tv)) {
            Catalog.Title t = cat.title(p.title);
            if (t == null || p.position <= 0) continue;
            Front.Tile tile = new Front.Tile();
            tile.kind = Front.T_CONTINUE;
            tile.key = t.key;
            tile.label = "CONTINUE WATCHING";
            tile.head = t.name;
            String left = p.duration > p.position ? Front.left(p.duration - p.position) : "";
            tile.detail = p.subtitle == null || p.subtitle.isEmpty() ? left : left.isEmpty() ? p.subtitle : p.subtitle + "  ·  " + left;
            tile.progress = p.progress();
            Catalog.Details d = cat.cachedDetails(t);
            tile.picture = p.picture != null && !p.picture.isEmpty() ? p.picture : !t.backdrop.isEmpty() ? t.backdrop
                    : d != null && !d.backdrop.isEmpty() ? d.backdrop : t.poster;
            tile.what = p;
            m.resume = tile;
            break;
        }
        // My List: its first title "and N more", three of its posters
        List<Catalog.Title> mine = new ArrayList<>();
        for (String k : MyList.keys(tv)) {
            Catalog.Title t = cat.title(k);
            if (t != null) mine.add(t);
        }
        if (!mine.isEmpty()) {
            Front.Tile tile = new Front.Tile();
            tile.kind = Front.T_LIST;
            tile.key = "mylist";
            tile.label = "MY LIST";
            tile.head = Front.andMore(mine.get(0).name, mine.size());
            tile.detail = Front.listCount(mine.size());
            List<String> pics = new ArrayList<>();
            for (Catalog.Title t : mine) {
                if (pics.size() >= 3) break;
                if (!t.poster.isEmpty()) pics.add(t.poster);
            }
            tile.posters = pics.toArray(new String[0]);
            if (pics.isEmpty()) tile.picture = mine.get(0).backdrop;
            m.list = tile;
        }
        return m;
    }

    private Front.Feature feature(Shelves.Pick p, Catalog.Details d, String wide) {
        Catalog.Title t = p.title;
        Front.Feature f = new Front.Feature();
        f.kind = t.series ? Front.SERIES : Front.FILM;
        f.key = t.key;
        f.label = Front.label(f.kind, false, "");
        f.title = t.name;
        f.sub = LoungePage.genres(t, p.item, d, 3);
        float tmdb = p.item == null ? 0f : Billboard.rating(p.item.rating);
        float own = Billboard.rating(d != null && !d.rating.isEmpty() ? d.rating : t.rating);
        float rating = tmdb > 0f ? tmdb : own;
        f.rating = Front.percent(rating);
        f.ratingValue = Math.round(rating * 10f);
        String length = t.series ? "Series" : d != null && d.minutes > 0 ? Front.span(d.minutes * 60_000L) : "Film";
        String age = d == null || d.age == null ? "" : d.age.trim();
        f.facts = new String[]{t.year, length, age};
        String plot = d != null && d.plot != null && !d.plot.isEmpty() ? d.plot : t.plot;
        f.desc = plot == null ? "" : plot.trim();
        f.picture = wide;
        f.upright = LoungePage.landscapeOf(p, d).isEmpty();
        Resume.Point at = Resume.latest(tv, t.key);
        f.resume = at != null && at.position > 0;
        f.listed = MyList.has(tv, t.key);
        f.what = t;
        return f;
    }

    private static Front.Tile titleTile(Shelves.Pick p, Catalog.Details d, String wide) {
        Catalog.Title t = p.title;
        Front.Tile tile = new Front.Tile();
        tile.kind = Front.T_TITLE;
        tile.key = t.key;
        tile.label = t.series ? "A SERIES TO START" : "A FILM FOR TONIGHT";
        tile.head = t.name;
        String genre = LoungePage.genres(t, p.item, d, 1);
        tile.detail = t.year.isEmpty() ? genre : t.year + "  ·  " + genre;
        tile.picture = wide;
        tile.what = t;
        return tile;
    }

    // ---- on now -----------------------------------------------------------------------------------------------------

    /** The channels with a programme on now picked off the main thread, once the start has settled (StartQuiet). */
    private void pickLive() {
        if (view == null || livePicking) return;
        livePicking = true;
        StartQuiet.after(() -> {
            List<LiveNowRow.On> got;
            try {
                got = LiveNowRow.pick(tv, System.currentTimeMillis());
            } catch (RuntimeException e) {
                got = new ArrayList<>();
            }
            List<LiveNowRow.On> list = got;
            Runnable done = () -> {
                livePicking = false;
                livePicks = list;
                livePickedAt = System.currentTimeMillis();
                compose();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** A programme's picture came: the page put together again, once for a burst of them. */
    private void liveAgain() {
        if (Exec.inline) {
            compose();
            return;
        }
        if (liveAgainDue) return;
        liveAgainDue = true;
        h.postDelayed(() -> {
            liveAgainDue = false;
            compose();
        }, 250);
    }

    private String programmePicture(Channel ch, Guide.Schedule s, int i) {
        String pic = ProgrammePictures.get(tv, ch, s, i, liveKnown);
        return pic == null || pic.isEmpty() ? ProgrammePictures.ownPicture(ch) : pic;
    }

    private Front.Tile liveTile(Channel ch, Guide.Schedule s, int i, long now, boolean lead) {
        Front.Tile t = new Front.Tile();
        t.kind = lead ? Front.T_LIVE : Front.T_ON_NOW;
        t.key = ch.key;
        t.label = lead ? "LIVE NOW" : "ALSO ON NOW";
        t.dot = true;
        String name = ChannelEdits.name(ch);
        if (s != null && i >= 0) {
            t.head = s.title[i];
            t.detail = name + "  ·  " + Front.left(Math.max(0, s.stop[i] - now));
            t.progress = LiveText.progress(now, s.start[i], s.stop[i]);
            t.picture = programmePicture(ch, s, i);
        } else {
            t.head = name;
            t.detail = "Watch it again";
            String own = ProgrammePictures.ownPicture(ch);
            t.picture = own == null ? "" : own;
        }
        if (t.picture == null) t.picture = "";
        t.what = ch;
        return t;
    }

    // ---- Coming up on the family's channels -----------------------------------------------------------------------------

    private void listen(boolean on) {
        com.gathin.broadcast.ComingUpPhotos.removeListener(comingPhotos);
        com.gathin.broadcast.ComingUpShelf.removeListener(comingShelved);
        if (on) {
            com.gathin.broadcast.ComingUpPhotos.addListener(comingPhotos);
            com.gathin.broadcast.ComingUpShelf.addListener(comingShelved);
        }
    }

    private void comingChanged() {
        compose();
        if (view != null) view.postersChanged();
    }

    /** The panels read again (off the main thread, once the start has settled), then the page put together again. */
    private void askComing() {
        if (view == null || comingAsking || Exec.inline || previewed) return;
        comingAsking = true;
        StartQuiet.after(() -> {
            List<ComingUp.Panel> got;
            try {
                got = ComingUpTv.load(tv, null);
            } catch (RuntimeException e) {
                got = null;
            }
            List<ComingUp.Panel> list = got;
            Exec.main(() -> {
                comingAsking = false;
                if (list == null || view == null) return;
                comingAll = new ArrayList<>(list);
                compose();
                matchday();
            });
        });
    }

    /** The fixtures to come on the family's channels, not over: as read a moment ago, else as kept last. */
    private List<ComingUp.Panel> coming(long now) {
        if (comingAll.isEmpty()) {
            List<ComingUp.Panel> had = ComingUpTv.kept(now);
            if (had.isEmpty()) had = com.gathin.broadcast.ComingUpShelf.panels(tv, now);
            comingAll = new ArrayList<>(had);
        }
        List<ComingUp.Panel> out = new ArrayList<>();
        for (ComingUp.Panel p : com.gathin.broadcast.ComingUpShelf.fresh(comingAll, now)) {
            if (p.channel != null && !p.channel.trim().isEmpty()) out.add(p);
        }
        return out;
    }

    private Front.Feature gameFeature(ComingUp.Panel p, long now) {
        Front.Feature f = new Front.Feature();
        f.kind = Front.GAME;
        f.key = p.key;
        f.live = p.live;
        f.label = Front.label(Front.GAME, p.live, p.comp);
        f.title = p.solo() ? p.title() : p.home + "\nv " + p.away;
        f.kickOff = p.start;
        String starts = ComingUp.FOOTBALL.equals(p.sport) ? "Kicks off in" : "Starts in";
        if (p.live) {
            f.sub = "On " + p.channel;
        } else {
            f.sub = ComingUp.day(p.start, now, zone, false) + " " + ComingUp.time(p.start, zone) + "  ·  " + p.channel;
            // inside its last hour the count ticks in minutes and seconds after these words (FrontView's clock)
            String until = Front.until(p.start, now);
            f.facts = new String[]{p.start <= now ? "Starting now" : until.isEmpty() ? starts : starts + " " + until};
        }
        f.desc = p.venue == null || p.venue.isEmpty() ? "" : p.city == null || p.city.isEmpty() ? p.venue : p.venue + ", " + p.city;
        f.crestA = p.homeCrest == null ? "" : p.homeCrest;
        f.crestB = p.awayCrest == null ? "" : p.awayCrest;
        f.kitA = p.homeKit;
        f.kitB = p.awayKit;
        f.reminded = ComingUpTv.isSet(tv, p);
        f.what = p;
        return f;
    }

    @Override public Bitmap poster(Front.Feature f) {
        if (!(f.what instanceof ComingUp.Panel)) return null;
        ComingUp.Panel p = (ComingUp.Panel) f.what;
        if (posters == null) posters = new ComingUpRow(tv, ROW, () -> {
            if (posters != null) posters.picturesCame();
            if (view != null) view.postersChanged();
        });
        String look = BoardPrefs.comingUpLook(tv);
        float k = Ui.f(1f) * POSTER_K;
        try {
            List<ComingUp.Panel> one = new ArrayList<>();
            one.add(p);
            // only a poster the look can draw now (its photos in) or has kept: never half a poster
            if (posters.shown(one, look, k).isEmpty()) return null;
            return posters.bitmap(p, look, k, false, now());
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    // ---- the page put together ------------------------------------------------------------------------------------------

    /** The featured things and the strip's tiles from everything known now (on the main thread; nothing is read). */
    private void compose() {
        if (view == null) return;
        long now = now();
        Library lib = Library.get(tv);
        List<ComingUp.Panel> coming = coming(now);
        String matchKey = view.match() == null ? "" : SportsData.FOOTBALL + ":" + view.match().game.id;

        // the game that leads: one on now on the family's channels, else the next within a day
        boolean[] live = new boolean[coming.size()];
        long[] start = new long[coming.size()];
        for (int i = 0; i < live.length; i++) {
            live[i] = coming.get(i).live;
            start[i] = coming.get(i).start;
        }
        int lead = Front.nextGame(live, start, now);
        Front.Feature game = lead < 0 ? null : gameFeature(coming.get(lead), now);

        // programmes on now: features while there is room, and tiles to stand in
        List<Front.Feature> onNow = new ArrayList<>();
        List<Front.Tile> standIns = new ArrayList<>();
        long until = Long.MAX_VALUE;
        Channel last = lib.lastChannel();
        Front.Tile liveTile = null;
        if (last != null && !ChannelEdits.hidden(last.key)) {
            Guide.Schedule s = lib.schedule(last.key);
            int i = s == null ? -1 : s.at(now);
            if (i >= 0) until = Math.min(until, s.stop[i]);
            liveTile = liveTile(last, s, i, now, true);
        }
        if (livePicks != null) {
            for (LiveNowRow.On o : livePicks) {
                if (o.s.stop[o.i] <= now) continue;
                until = Math.min(until, o.s.stop[o.i]);
                if (liveTile == null) {
                    liveTile = liveTile(o.ch, o.s, o.i, now, true);
                    continue;
                }
                if (o.ch.key.equals(liveTile.key)) continue;
                if (standIns.size() < Front.TILES) standIns.add(liveTile(o.ch, o.s, o.i, now, false));
                String pic = programmePicture(o.ch, o.s, o.i);
                if (onNow.size() < Front.MOST && pic != null && !pic.isEmpty()) {
                    Front.Feature f = new Front.Feature();
                    f.kind = Front.ON_NOW;
                    f.key = "channel:" + o.ch.key;
                    f.label = Front.label(Front.ON_NOW, true, "");
                    f.title = o.s.title[o.i];
                    f.sub = ChannelEdits.name(o.ch);
                    f.facts = new String[]{LiveText.hm(o.s.start[o.i]) + " – " + LiveText.hm(o.s.stop[o.i]), Front.left(o.s.stop[o.i] - now)};
                    String d = o.s.desc == null ? null : o.s.desc[o.i];
                    f.desc = d == null ? "" : d;
                    f.picture = pic;
                    f.what = o.ch;
                    onNow.add(f);
                }
            }
        }
        liveUntil = until;

        // Coming up's tile: the next fixture still to start (after the game that has the picture)
        Front.Tile comingTile = null;
        for (ComingUp.Panel p : coming) {
            if (p.live || p.start <= now || p.key.equals(matchKey)) continue;
            if (comingTile != null && p.start >= ((ComingUp.Panel) comingTile.what).start) continue;
            Front.Tile t = new Front.Tile();
            t.kind = Front.T_COMING;
            t.key = p.key;
            t.label = "COMING UP";
            t.head = p.title();
            t.detail = ComingUp.day(p.start, now, zone, false) + " " + ComingUp.time(p.start, zone) + "  ·  " + p.channel;
            t.crestA = p.homeCrest == null ? "" : p.homeCrest;
            t.crestB = p.awayCrest == null ? "" : p.awayCrest;
            if (t.crestA.isEmpty() && t.crestB.isEmpty()) t.crestA = p.compLogo == null ? "" : p.compLogo;
            t.kitA = p.homeKit;
            t.kitB = p.awayKit;
            t.what = p;
            comingTile = t;
        }
        standIns.addAll(titleTiles);

        List<Front.Feature> featured = Front.featured(game, picks, onNow);
        view.setFeatures(featured);
        view.setTiles(Front.tiles(liveTile, resumeTile, comingTile, listTile, standIns));
        if (featured.isEmpty() && view.tiles().length == 0) {
            if (!lib.hasSource()) view.note("Welcome to Homefield", "Add your family's playlist in Settings: live TV, films and shows all come from it.");
            else view.note("Homefield", lib.busy() || lib.status().isEmpty() ? "Loading your films and shows…" : lib.status());
        } else {
            view.note("", "");
        }
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    /** The clubs the family follows, in their own order (the hub's starred clubs, then the scoreboard's team). */
    private Set<String> clubs() {
        if (previewClubs != null) return previewClubs;
        Set<String> out = new LinkedHashSet<>(HighlightsRow.starred(tv));
        String[] mine = BoardTicker.myTeam(tv);
        if (mine != null && mine[0] != null && !mine[0].isEmpty()) out.add(mine[0]);
        return out;
    }

    /** Home on show (FrontView says): the games as the hub read them last at once, then read as it reads them. */
    @Override public void showing(boolean on) {
        onShow = on;
        h.removeCallbacks(readAgain);
        if (on) gamesAtOnce();
    }

    private void gamesAtOnce() {
        if (previewed) return;
        if (games.isEmpty()) took(TodayFeed.last());
        else matchday();
        if (onShow) readGames();
    }

    /** One read of today's games (TodayFeed: the hub's own, kept between them), only while Home is on show. */
    private void readGames() {
        h.removeCallbacks(readAgain);
        if (view == null || !onShow || reading || Exec.inline || previewed) return;
        reading = true;
        StartQuiet.after(() -> TodayFeed.open(tv.getCacheDir(), TodayFeed.FRESH_MS, (items, source, done) -> Exec.main(() -> {
            if (view == null) return;
            took(items);
            if (!done) return;
            reading = false;
            gamesAt = System.currentTimeMillis();
            // while a game of the family's has the picture: again at the hub's pace; otherwise a minute's tick asks
            if (onShow && view.match() != null) h.postDelayed(readAgain, REFRESH_MS);
        })));
    }

    private void took(List<SportsData.Item> items) {
        if (items == null || items.isEmpty()) return;
        List<Game> out = new ArrayList<>();
        for (SportsData.Item it : items) if (it != null && it.game != null && SportsData.FOOTBALL.equals(it.kind)) out.add(it.game);
        games = out;
        matchday();
    }

    /** Whether a game of the family's takes the picture now, its panel and the scores line made of the games as read. */
    private void matchday() {
        if (view == null) return;
        long now = now();
        for (Game g : games) {
            if (g.id == null) continue;
            if (g.state == Game.LIVE) WAS_LIVE.add(g.id);
            else if (g.state == Game.POST && WAS_LIVE.contains(g.id) && !ENDED.containsKey(g.id)) ENDED.put(g.id, now);
        }
        Game g = Front.takeover(games, clubs(), ENDED, now);
        boolean was = view.match() != null;
        if (g == null) {
            if (was) {
                view.setMatch(null, null);
                compose();
            }
            return;
        }
        Front.Match m = Front.match(g, now, zone);
        Matching.Row row = channel(g, now);
        if (row != null && row.ch != null) {
            m.channel = row.name == null || row.name.isEmpty() ? ChannelEdits.name(row.ch) : row.name;
            m.watch = row.ch;
        }
        List<Front.Score> scores = new ArrayList<>();
        for (Game o : Front.others(games, g.id, slug -> Competitions.on(tv, slug), Front.SCORES)) scores.add(Front.score(o, now));
        view.setMatch(m, scores);
        if (!was) compose();
    }

    /**
     * The channel in the family's playlists that has the game: as Coming up found it when its panels were read, else
     * looked up once as the hub's "Watch on" does (Matching, off the main thread), the panel made again when it is known.
     */
    private Matching.Row channel(Game g, long now) {
        Matching.Row r = ComingUpTv.channelOf(SportsData.FOOTBALL + ":" + g.id);
        if (r != null) return r;
        if (watchOn.containsKey(g.id)) return watchOn.get(g.id);
        if (Exec.inline || !lookedUp.add(g.id)) return null;
        Exec.io(() -> {
            Matching.Row found;
            try {
                found = ComingUpTv.channelFor(Matching.rows(tv, g, null, Math.max(now, g.kickoff)));
            } catch (RuntimeException e) {
                found = null;
            }
            Matching.Row got = found;
            Exec.main(() -> {
                watchOn.put(g.id, got);
                if (got != null) matchday();
            });
        });
        return null;
    }

    // ---- the remote -----------------------------------------------------------------------------------------------------

    @Override public void button(Front.Feature f, int button) {
        if (f == null) {
            // the Matchday panel's
            Front.Match m = view.match();
            if (m == null) return;
            if (button == Front.WATCH && m.watch instanceof Channel) tv.watch((Channel) m.watch);
            else tv.push(new GameScreen(tv, SportsData.item(m.game), null));
            return;
        }
        switch (button) {
            case Front.PLAY:
                play((Catalog.Title) f.what);
                break;
            case Front.LIST: {
                Catalog.Title t = (Catalog.Title) f.what;
                f.listed = MyList.toggle(tv, t.key);
                Toast.makeText(tv, f.listed ? t.name + " added to My List" : t.name + " taken off My List", Toast.LENGTH_SHORT).show();
                view.changed(f);
                fill();
                break;
            }
            case Front.DETAILS:
                tv.openTitle((Catalog.Title) f.what);
                break;
            case Front.WATCH:
                if (f.what instanceof Channel) tv.watch((Channel) f.what);
                else if (f.what instanceof ComingUp.Panel) ComingUpTv.press(tv, (ComingUp.Panel) f.what);
                break;
            case Front.GUIDE:
                tv.openGuide(null);
                break;
            case Front.REMIND: {
                ComingUp.Panel p = (ComingUp.Panel) f.what;
                ComingUpTv.press(tv, p);
                f.reminded = ComingUpTv.isSet(tv, p);
                if (posters != null) posters.changed(p);
                view.changed(f);
                break;
            }
            default:
                if (f.what instanceof ComingUp.Panel) openGame((ComingUp.Panel) f.what);
        }
    }

    /** Play, or Resume: a film from where it was left; a series' episode last watched, else its first, else its page. */
    private void play(Catalog.Title t) {
        Resume.Point p = Resume.latest(tv, t.key);
        long from = p != null && p.position > 0 ? p.position : 0;
        if (!t.series) {
            tv.play(t, null, from, false);
            return;
        }
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        Catalog.Episode e = d == null || p == null || p.episode == null || p.episode.isEmpty() ? null : d.episode(p.episode);
        if (e != null) {
            tv.play(t, e, from, false);
            return;
        }
        List<Catalog.Episode> all = d == null ? null : d.episodes();
        if (all != null && !all.isEmpty()) tv.play(t, all.get(0), 0, true);
        else tv.openTitle(t);
    }

    /** A game's page (the hub's): from the game as read, or (a panel kept from before) found among today's games. */
    private void openGame(ComingUp.Panel p) {
        SportsData.Item it = p.tag instanceof SportsData.Item ? (SportsData.Item) p.tag : null;
        if (it == null) {
            for (Game g : games) if ((SportsData.FOOTBALL + ":" + g.id).equals(p.key)) it = SportsData.item(g);
        }
        if (it != null) {
            tv.push(new GameScreen(tv, it, null));
            return;
        }
        // not read this run yet: its reminder's toggle and the hub are what there is; the hub lists it
        tv.push(new SportsScreen(tv));
    }

    @Override public void tile(Front.Tile t) {
        switch (t.kind) {
            case Front.T_LIVE:
            case Front.T_ON_NOW:
                tv.watch((Channel) t.what);
                break;
            case Front.T_CONTINUE: {
                Resume.Point p = (Resume.Point) t.what;
                Catalog.Title title = Catalog.get(tv).title(p.title);
                if (title == null) return;
                if (!title.series) {
                    tv.play(title, null, p.position, false);
                    return;
                }
                Catalog.Details d = Catalog.get(tv).cachedDetails(title);
                Catalog.Episode e = d == null || p.episode == null || p.episode.isEmpty() ? null : d.episode(p.episode);
                if (e != null) tv.play(title, e, p.position, false);
                else tv.carryOn(p, false);
                break;
            }
            case Front.T_COMING:
                openGame((ComingUp.Panel) t.what);
                break;
            case Front.T_LIST:
                tv.push(new MyListScreen(tv));
                break;
            default:
                tv.openTitle((Catalog.Title) t.what);
        }
    }

    /** Up past the buttons: the remote up to the shell's bar. */
    @Override public void top() {
        toBar();
    }

    void toBar() {
        if (tv.tabs() == null) return;
        tv.tabs().enter();
        if (view != null) view.setActive(false);
    }

    boolean key(int code) {
        return view != null && view.key(code);
    }

    void ok() {
        if (view != null) view.ok();
    }

    void okLong() {
        ok();
    }

    /** Back: up to the shell's bar, as on the other Home styles. */
    boolean back() {
        if (tv.tabs() != null) {
            toBar();
            return true;
        }
        return false;
    }

    /** Down from the shell's bar: the first button. */
    void fromTabs() {
        if (view == null) return;
        view.setActive(true);
        view.fromBar();
    }

    // ---- previews and tests ---------------------------------------------------------------------------------------------

    /** Tests: the full times seen so far forgotten. */
    static void forgetEnds() {
        ENDED.clear();
        WAS_LIVE.clear();
    }

    /** Coming up's panels as if read. */
    void previewComing(List<ComingUp.Panel> list) {
        previewed = true;
        comingAll = new ArrayList<>(list);
        compose();
    }

    /**
     * Today's games as if read at now (0: the clock's own time again), the clubs followed (ESPN's ids, in the family's
     * order) and the channel that has each game (by its id).
     */
    void previewGames(List<Game> list, List<String> clubs, Map<String, Matching.Row> channels, long now) {
        previewed = true;
        previewNow = now;
        previewClubs = new LinkedHashSet<>(clubs);
        games = new ArrayList<>(list);
        watchOn.clear();
        if (channels != null) watchOn.putAll(channels);
        compose();
        matchday();
        if (view != null) {
            view.previewNow(now);
            view.tick(now());
        }
    }
}
