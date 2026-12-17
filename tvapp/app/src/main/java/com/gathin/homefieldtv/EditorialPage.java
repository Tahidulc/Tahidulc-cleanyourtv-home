package com.gathin.homefieldtv;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.CategorySet;
import com.gathin.homefieldtv.engine.CopiesAhead;
import com.gathin.homefieldtv.engine.DayRows;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MyList;
import com.gathin.homefieldtv.engine.Perf;
import com.gathin.homefieldtv.engine.PlaylistRows;
import com.gathin.homefieldtv.engine.RowClock;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.Shelves;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.engine.Tmdb;
import com.gathin.homefieldtv.engine.TmdbLists;
import com.gathin.homefieldtv.engine.Videos;
import com.gathin.homefieldtv.engine.StartQuiet;
import com.gathin.homefieldtv.sports.Highlights;
import com.gathin.homefieldtv.sync.Origins;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Editorial page of Home, Movies or TV Shows (Settings › Appearance › Home style: Editorial): the IPTV playlists' own
 * categories as PlaylistRows makes them (Movies every film category, TV Shows every series category, in each provider's
 * order and with its names; Home a mix of the two after Continue Watching, My List and Live now), each made by Shelves
 * and drawn by Editorial. No row is made up from TMDB's lists: TMDB gives the cards' pictures, logos, words and trailers.
 * HomeScreen and BrowseScreen hand it their screen's work when Editorial is chosen.
 *
 * <p>As the page is shown again (the app back in front, a film over) with the playlists' categories changed, its rows
 * are made again; a row's titles past their expiry (DayRows.expiry) are asked for again off the main thread, and while
 * the page is open the minute's tick does the same for the rows the remote isn't on, so nothing jumps under the remote.
 *
 * <p>Built lazily and in pages, so the main thread never goes through the catalogue: the rows from the family's own
 * lists (Continue Watching, My List) are made at once; a category's row (and any TMDB row) is made off the main thread
 * and comes in when it is ready (an empty one never does), the first few as the page opens and the next ones as the
 * remote goes down to them, its first titles at first and the next as the remote nears its end. What was made is kept
 * (Shelves), so the page comes back at once. The card the remote rests on has its page's details read (its
 * length, genre and age) and TMDB's logo; the backdrops either side of it are read ahead at the size they are drawn. OK on
 * a card opens its page (Continue Watching carries on); OK on the carousel is View Details; OK held puts it on My List or
 * takes it off; Back, or Up past the top, goes up to the tab bar.
 *
 * <p>When the remote rests on a row's card its trailer plays in it (Trailer): its trailers are found as its details and
 * TMDB's extras are read (Videos.trailers: TMDB's, the family's language first, then the playlist's own); it stops as the
 * remote moves, goes up to the tab bar, or the page goes.
 *
 * <p>The carousel at the top of Home, Movies and TV Shows ("a carousel of titles that I can move myself and will move
 * automatically") is its featured titles from the living rows (what is trending today with what the playlists added this
 * week, refreshed with the rows): it moves on by itself every AUTO_MS while it is what the page shows (the remote on it,
 * or up on the tab bar over it), never while the remote is in the rows; a move by hand (Left or Right, as far as its
 * ends) holds it PAUSE_MS; and on a title the remote rests on its trailer plays behind its words after 3 s, as on a
 * poster, holding it while it plays and moving on AFTER_MS once it is over.
 */
final class EditorialPage implements Editorial.Host, Trailer.Host, DialogCard.Host {
    /** The category rows made at once, in the frame the page opens in (the rest as the remote goes down). */
    static final int SYNC = 3;
    /** The TMDB rows asked for as the page opens, and how far past the remote's row they are asked for. */
    static final int FIRST = 8, AHEAD = 6;

    private final TvActivity tv;
    private final String page;
    private final List<CategorySet.Entry> entries = new ArrayList<>();
    private CategorySet.Entry heroEntry;
    /** What the rows were made from (PlaylistRows.key: the categories' rows in order). */
    private String dayKey = "";
    private Editorial view;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, Shelves.Shelf> shelves = new HashMap<>();
    private final Map<String, Editorial.Row> made = new HashMap<>();
    private final Set<String> asked = new HashSet<>(), paging = new HashSet<>();
    private List<Editorial.Card> heroCards = new ArrayList<>();
    /** The carousel as shown: Home's full-time card (HighlightsRow.banner) before heroCards when there is one. */
    private List<Editorial.Card> heroShown = new ArrayList<>();
    private Shelves.Shelf heroFrom;
    /**
     * Raised when the catalogue changes: an answer for an older one is let go, and work for it that has not started yet is
     * not done (read off the main thread too).
     */
    private volatile int round;
    /** A catalogue change waiting to make the rows again (several in a burst: once, RELOAD_MS after the last). */
    private final Runnable reloadSoon = this::reloadNow;
    /** How long a change of the catalogue waits for the next before the rows are made again. */
    static final long RELOAD_MS = 250;
    private Editorial.Card restingOn;
    private final Runnable rested = this::rested;
    /** TMDB's extras (the logo, the age) of the titles rested on, read once and kept here. */
    private final Map<String, Tmdb.Extras> extrasKnown = new HashMap<>();
    /** The titles whose extras have been looked for (found or not): their trailers are known as far as they will be. */
    private final Set<String> looked = new HashSet<>();
    /** Coming Soon cards' trailers, by TMDB's id. */
    private final Map<String, List<String>> soonKnown = new HashMap<>();
    private boolean publishing, again;
    /** The trailer in the card the remote rests on. */
    private Trailer trailer;

    /** This opening of the page, timed (RowClock: one line in the memory log). */
    private final RowClock.Open clock;

    EditorialPage(TvActivity tv, String page) {
        this.tv = tv;
        this.page = page;
        Catalog cat = Catalog.get(tv);
        clock = RowClock.begin(page, cat.fromIndex() ? "index" : cat.ready() ? "catalog" : "none");
        pick();
    }

    /** Tests: this opening's timings. */
    RowClock.Open clock() {
        return clock;
    }

    /** The page's rows from the playlists' categories as they are now (PlaylistRows), the rows kept for others let go of. */
    private void pick() {
        List<CategorySet.Entry> now = PlaylistRows.of(tv, page);
        dayKey = PlaylistRows.key(now);
        entries.clear();
        heroEntry = null;
        Set<String> ids = new HashSet<>();
        for (CategorySet.Entry e : now) {
            ids.add(e.id);
            if (e.kind == CategorySet.HERO) heroEntry = e;
            else entries.add(e);
        }
        Shelves.keepOnly(page, ids);
    }

    /** Whether the playlists' categories (or which may show) have changed since the rows were made. */
    private boolean newDay() {
        return !PlaylistRows.key(PlaylistRows.of(tv, page)).equals(dayKey);
    }

    View build() {
        Cine.init(tv);
        PosterArt.init(tv);
        FrameLayout f = new FrameLayout(tv);
        view = new Editorial(tv);
        view.setHost(this);
        f.addView(view, new FrameLayout.LayoutParams(-1, -1));
        // The carousel's words over its trailer: the trailer's window goes under them.
        View over = view.over(tv);
        f.addView(over, new FrameLayout.LayoutParams(-1, -1));
        trailer = new Trailer(tv, f, this);
        trailer.under(over);
        // Continue Watching's card held: Remove from row (and My List), over the page.
        dialog = new DialogCard(tv);
        dialog.setHost(this);
        f.addView(dialog, new FrameLayout.LayoutParams(-1, -1));
        view.firstPicture = clock::poster;
        view.allPictures = clock::shown;
        fill();
        // A page that never draws a poster (none has one, nothing to show) still says how long its rows took.
        h.postDelayed(clock::write, 10_000);
        return f;
    }

    // ---- the carousel's own steps -----------------------------------------------------------------------------------

    /** How often the carousel moves on by itself, and how long a move by hand holds it. */
    static final long AUTO_MS = 7000, PAUSE_MS = 15_000;
    private final Runnable auto = this::autoStep;

    /** Its next own step in ms (a full AUTO_MS from now, or PAUSE_MS after a move by hand). */
    private void autoIn(long ms) {
        h.removeCallbacks(auto);
        // Light: the carousel moves only by hand (no slide every 7 seconds drawing the page again).
        if (heroEntry != null && !Motion.light()) h.postDelayed(auto, ms);
    }

    /** On to its next title, while it is what the page shows and no trailer plays in it; then the next step. */
    private void autoStep() {
        if (view == null) return;
        if (mayShow() && !trailer.busy()) view.heroNext();
        autoIn(AUTO_MS);
    }

    @Override public void heroMoved() {
        autoIn(PAUSE_MS);
    }

    /** How soon the carousel moves on once the trailer that held it is over. */
    static final long AFTER_MS = 2000;

    /** A carousel card's trailer over (it ended, or none of its trailers would play): on to the next shortly after. */
    @Override public void finished(boolean played) {
        if (played && view != null && view.heroInSight()) autoIn(AFTER_MS);
    }

    /** The carousel's next own step a full AUTO_MS after a title comes to its front (by hand: heroMoved, after this). */
    @Override public void heroOn() {
        autoIn(AUTO_MS);
    }

    /** Tests: the trailer of the card the remote rests on. */
    Trailer trailer() {
        return trailer;
    }

    Editorial view() {
        return view;
    }

    void shown() {
        if (view == null) return;
        view.setActive(tv.tabs() == null || !tv.tabs().active());
        // The films and series let go while live TV played (Catalog.sleep): the rows as they were until they are read
        // back (the page is told then, and made again).
        if (Catalog.get(tv).asleep()) {
            publish();
            autoIn(AUTO_MS);
            return;
        }
        if (newDay()) {
            // The categories changed: the rows made again, the remote's place kept where its row still is.
            pick();
            reload();
            return;
        }
        // Continue Watching may have changed while a film played: made again (quick, or off the main thread from the
        // lean store); old TMDB rows asked again.
        List<CategorySet.Entry> local = new ArrayList<>();
        for (CategorySet.Entry e : entries) {
            if (!e.lazy()) local.add(e);
            else if (asked.contains(e.id) && Shelves.stale(shelves.get(e.id))) {
                asked.remove(e.id);
                request(e);
            }
        }
        make(new ArrayList<>(), local);
        if (heroEntry != null && Shelves.stale(shelves.get(heroEntry.id)) && asked.remove(heroEntry.id)) request(heroEntry);
        askHighlights();
        publish();
        autoIn(AUTO_MS);
    }

    /**
     * The minute's tick while the page is open: the rows (but the remote's) whose titles are past their expiry asked for
     * again off the main thread, coming in as they are made.
     */
    void tick() {
        if (view == null || !mayShow()) return;
        // Home's own rows: the highlights read again now and then, What's on now as its bars move and programmes end.
        askHighlights();
        if (CategorySet.HOME.equals(page) && !LiveNowRow.fresh(liveRow, System.currentTimeMillis())) buildLive();
        Editorial.Row on = view.current();
        long now = DayRows.now();
        // The carousel's titles too, with the rows (the remote kept on its title).
        if (heroEntry != null && asked.contains(heroEntry.id) && Shelves.expired(shelves.get(heroEntry.id), now)) {
            asked.remove(heroEntry.id);
            request(heroEntry);
        }
        for (CategorySet.Entry e : entries) {
            if (!e.lazy() || !asked.contains(e.id) || on != null && on.id.equals(e.id)) continue;
            Shelves.Shelf s = shelves.get(e.id);
            if (s != null && Shelves.expired(s, now)) {
                asked.remove(e.id);
                request(e);
            }
        }
    }

    /** Whether this page's screen is the one on top, with the app in front. */
    private boolean mayShow() {
        Screen top = tv.top();
        boolean mine = top instanceof HomeScreen ? ((HomeScreen) top).editorial() == this
                : top instanceof BrowseScreen && ((BrowseScreen) top).editorial() == this;
        return mine && tv.showing(top);
    }

    void hidden() {
        h.removeCallbacks(rested);
        h.removeCallbacks(auto);
        h.removeCallbacks(groundSoon);
        groundFor = null;
        MarksAhead.hold(false);
        if (trailer != null) trailer.hidden();
    }

    /**
     * The catalogue changed: the rows made again, once for a burst of changes (a refresh tells each playlist's part as it
     * comes), RELOAD_MS after the last; the main thread never goes through the catalogue for them (fill). The rows kept
     * are let go at once, and answers already on their way for the catalogue before are let go as they come.
     */
    void catalogChanged() {
        Shelves.forget();
        round++;
        h.removeCallbacks(reloadSoon);
        if (Exec.inline) {
            reloadNow();
            return;
        }
        reloadWaiting = true;
        h.postDelayed(reloadSoon, RELOAD_MS);
    }

    private boolean reloadWaiting;

    private void reloadNow() {
        h.removeCallbacks(reloadSoon);
        reloadWaiting = false;
        pick();
        reload();
    }

    /** Tests: whether a catalogue change is waiting to make the rows again. */
    boolean reloadPending() {
        return reloadWaiting;
    }

    /** Every row made again (from what Shelves keeps, where it is still for this catalogue). */
    private void reload() {
        if (trailer != null) trailer.moved();
        round++;
        shelves.clear();
        made.clear();
        asked.clear();
        paging.clear();
        heroFrom = null;
        fill();
    }

    // ---- the rows ---------------------------------------------------------------------------------------------------

    /**
     * Every row as far as it can be made now: kept ones, the local ones, a row's local choice; TMDB's asked for. The
     * kept rows are shown at once; the others are made in this frame only while the catalogue is held in memory (or its
     * light row index: a few lists copied), else off the main thread (the lean store reads its titles from the disk and
     * looks for each one's copies: the Streamer's "Input dispatching timed out", 10 Dec), coming in as they are made.
     */
    private void fill() {
        if (view == null) return;
        MainWatch.tag("editorial.fill");
        long t0 = System.nanoTime();
        try {
            fillNow();
        } finally {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (ms > Library.SLOW_LISTENER_MS) Perf.ms("editorial.fill", ms, page);
        }
    }

    private void fillNow() {
        int sync = 0;
        List<CategorySet.Entry> all = new ArrayList<>(entries);
        if (heroEntry != null) all.add(0, heroEntry);
        List<CategorySet.Entry> make = new ArrayList<>(), local = new ArrayList<>();
        for (CategorySet.Entry e : all) {
            Shelves.Shelf kept = Shelves.kept(tv, e);
            if (kept != null) {
                shelves.put(e.id, kept);
                if (e.lazy()) {
                    asked.add(e.id);
                    if (Shelves.stale(kept)) {
                        asked.remove(e.id);
                        request(e);
                    }
                }
                continue;
            }
            if (e.category()) {
                // The first few at once (their first Shelves.ROW titles: from the light row index or the catalogue's
                // list); the rest off the main thread as the remote goes down (ahead()).
                if (sync < SYNC) {
                    sync++;
                    asked.add(e.id);
                    make.add(e);
                }
                continue;
            }
            // The family's own lists; a row's own local choice too (the newest) while TMDB's is read.
            local.add(e);
        }
        make(make, local);
        if (heroEntry != null) request(heroEntry);
        ahead(-1);
        askHighlights();
        publish();
    }

    /**
     * Whether rows may be made on the main thread now: the catalogue held in memory, or its light row index. Never the
     * lean store (a small-memory TV's titles on the disk): each of its titles is read from the disk.
     */
    private boolean quick() {
        return !Catalog.get(tv).lean();
    }

    /**
     * The category rows to make (make: their first titles) and the family's own lists (local), put in shelves: at once
     * where that is quick(), else off the main thread and the page made again with them. The carousel's own row is left
     * to request() then (it is made off the main thread already).
     */
    private void make(List<CategorySet.Entry> make, List<CategorySet.Entry> local) {
        if (make.isEmpty() && local.isEmpty()) return;
        if (quick()) {
            // The family's own lists at once (a few titles each); a category's row goes through the catalogue's list of it:
            // off the main thread (the Streamer: a second as Movies opened), at once only in previews and tests.
            for (CategorySet.Entry e : local) {
                Shelves.Shelf s = Shelves.local(tv, e);
                if (!e.tmdb() || !s.isEmpty()) shelves.put(e.id, s);
            }
            if (Exec.inline) {
                for (CategorySet.Entry e : make) shelves.put(e.id, Shelves.make(tv, e));
                return;
            }
            local = new ArrayList<>();
            if (make.isEmpty()) return;
        }
        List<CategorySet.Entry> rows = new ArrayList<>(make), own = new ArrayList<>(local);
        if (heroEntry != null) own.remove(heroEntry);
        if (rows.isEmpty() && own.isEmpty()) return;
        int was = round;
        Exec.io(() -> {
            if (was != round) return;
            Map<String, Shelves.Shelf> got = new java.util.LinkedHashMap<>();
            for (CategorySet.Entry e : rows) {
                if (was != round) return;
                got.put(e.id, Shelves.make(tv, e));
            }
            for (CategorySet.Entry e : own) {
                if (was != round) return;
                Shelves.Shelf s = Shelves.local(tv, e);
                if (!e.tmdb() || !s.isEmpty()) got.put(e.id, s);
            }
            Runnable done = () -> {
                if (was != round || view == null) return;
                shelves.putAll(got);
                publish();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** The lazy rows from the first to AHEAD past the table's place of the remote's row (at least the first FIRST). */
    private void ahead(int at) {
        int until = Math.max(FIRST, at + AHEAD), n = 0;
        for (int i = 0; i < entries.size(); i++) {
            CategorySet.Entry e = entries.get(i);
            if (!e.lazy()) continue;
            if (i > until && n >= FIRST) break;
            n++;
            request(e);
        }
    }

    /** A lazy row (a category's, TMDB's) made off the main thread, once; the page made again with it. */
    private void request(CategorySet.Entry e) {
        if (!asked.add(e.id)) return;
        int was = round;
        Exec.io(() -> {
            // Asked for a catalogue since changed: not made (the rows are made again for the new one).
            if (was != round) return;
            Shelves.Shelf s = Shelves.make(tv, e);
            Runnable done = () -> {
                if (was != round || view == null) return;
                shelves.put(e.id, s);
                publish();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** The rows made (each from its shelf, made again only when its shelf is new) and given to the view in order. */
    private void publish() {
        if (view == null) return;
        if (publishing) {
            // Asked again while the view was being told (a preview's rows made at once): once more after this one.
            again = true;
            return;
        }
        publishing = true;
        publishes++;
        MainWatch.tag("editorial.publish");
        long t0 = System.nanoTime();
        try {
            do {
                again = false;
                publishOnce();
            } while (again);
        } finally {
            publishing = false;
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (ms > Library.SLOW_LISTENER_MS) Perf.ms("editorial.publish", ms, page + " rows=" + made.size());
            // A stall after it (the frame drawn with the new rows) says so.
            MainWatch.tag("editorial.publish.after");
        }
    }

    /**
     * The most one publish spends making rows' cards on the main thread (ms): the rows not made by then are made in the
     * next message (a row already shown stays as it was until then; a new one comes in then), so a frame goes between.
     * At least one row each time; all at once in previews and tests.
     */
    static final long PUBLISH_SLICE_MS = 8;
    /** Tests: the slice's time in ns (0: one row a message). */
    static long sliceNanos = PUBLISH_SLICE_MS * 1_000_000L;
    private final Runnable publishRest = () -> {
        restDue = false;
        publish();
    };
    private boolean restDue;

    /** Tests: whether rows are still waiting to be made in a later message. */
    boolean publishPending() {
        return restDue;
    }

    private void publishOnce() {
        List<Editorial.Row> rows = new ArrayList<>();
        long t0 = System.nanoTime(), slice = sliceNanos;
        boolean more = false;
        int built = 0;
        for (CategorySet.Entry e : entries) {
            Shelves.Shelf s = shelves.get(e.id);
            if (s == null || s.isEmpty() || s.title.contains("{")) continue;
            Editorial.Row r = made.get(e.id);
            if (r == null || r.from != s) {
                if (!Exec.inline && built > 0 && System.nanoTime() - t0 >= slice) {
                    // Out of this message's time: made in the next one (meanwhile as it was, or not yet shown).
                    more = true;
                    if (r != null) rows.add(r);
                    continue;
                }
                r = row(e, s);
                // Its cards' names fitted to the posters here, in the slice's time (not all of them as the view takes them).
                view.fitNames(r);
                made.put(e.id, r);
                built++;
            }
            rows.add(r);
        }
        if (more && !restDue) {
            restDue = true;
            h.post(publishRest);
        }
        if (CategorySet.HOME.equals(page)) {
            // Home's What's on now among the films and series, after the first row (Continue Watching): made off the main
            // thread (the one made before shown meanwhile), at once in a preview.
            if (!LiveNowRow.fresh(liveRow, System.currentTimeMillis())) buildLive();
            if (liveRow != null) rows.add(Math.min(1, rows.size()), liveRow);
            // Today's goals and highlights before it, once games are over (none: no row).
            if (highlightRow != null) rows.add(Math.min(1, rows.size()), highlightRow);
        }
        Shelves.Shelf hs = heroEntry == null ? null : shelves.get(heroEntry.id);
        if (hs != heroFrom) {
            heroFrom = hs;
            heroCards = heroCards(hs);
        }
        List<Editorial.Card> carousel = heroCards;
        if (banner != null) {
            carousel = new ArrayList<>(heroCards.size() + 1);
            carousel.add(banner);
            carousel.addAll(heroCards);
        }
        heroShown = carousel;
        view.set(heroShown, rows);
        int cats = 0, all = 0;
        for (Editorial.Row r : rows) if (r.id.startsWith("cat.")) cats++;
        for (CategorySet.Entry e : entries) if (e.category()) all++;
        clock.rows(cats, all);
        if (rows.isEmpty() && heroShown.isEmpty()) view.note(emptyHead(), emptyWhy());
        else view.note("", "");
    }

    /** Home's What's on now row (LiveNowRow), its cards made again as a programme's picture comes. */
    private Editorial.Row liveRow;
    /** Its channels as last picked (off the main thread), and whether a pick is under way. */
    private List<LiveNowRow.On> livePicks;
    private boolean liveBuilding;
    private long liveAskedAt;
    private int liveAskedIn = -1, publishes;
    static final long LIVE_AGAIN_MS = 5_000L;
    /** Its programmes' pictures come in a burst: the page made again once for them, after what came in this pass. */
    private final Runnable liveAgain = this::liveAgain;
    private final Runnable liveKnown = this::liveKnown;

    /** The programmes' pictures coming in one burst: the row made again at most once in this long (one publish, not one each). */
    static final long LIVE_BURST_MS = 250L;
    private boolean liveAgainDue;

    private void liveAgain() {
        liveAgainDue = false;
        if (livePicks != null) liveRow = LiveNowRow.row(tv, livePicks, System.currentTimeMillis(), liveKnown);
        publish();
    }

    private void liveKnown() {
        if (Exec.inline) {
            liveAgain();
            return;
        }
        // Once for the pictures that come within LIVE_BURST_MS (each made the row and the page again, on the main thread).
        if (liveAgainDue) return;
        liveAgainDue = true;
        h.postDelayed(liveAgain, LIVE_BURST_MS);
    }

    /**
     * What's on now's channels picked off the main thread (History read, the guide looked through: LiveNowRow.pick), its
     * cards made on it and the page published with them; the row made before stays meanwhile.
     */
    private void buildLive() {
        if (liveBuilding || view == null) return;
        // Once a publish in a preview (made at once: never round again within it); else at most every LIVE_AGAIN_MS
        // while nothing is on (no guide yet).
        long now = System.currentTimeMillis();
        if (Exec.inline ? liveAskedIn == publishes : now - liveAskedAt < LIVE_AGAIN_MS) return;
        liveAskedIn = publishes;
        liveAskedAt = now;
        liveBuilding = true;
        // Not before the start's picture settles (StartQuiet), then on the quiet thread (background priority).
        StartQuiet.after(() -> {
            long t0 = System.nanoTime();
            List<LiveNowRow.On> picks;
            try {
                picks = LiveNowRow.pick(tv, System.currentTimeMillis());
            } catch (RuntimeException e) {
                picks = new ArrayList<>();
            }
            Perf.ms("home.onNow.pick", (System.nanoTime() - t0) / 1_000_000L, picks.size() + " channels");
            List<LiveNowRow.On> got = picks;
            Runnable done = () -> {
                liveBuilding = false;
                livePicks = got;
                liveRow = LiveNowRow.row(tv, got, System.currentTimeMillis(), liveKnown);
                if (view != null) publish();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    // ---- today's goals and highlights (Home) --------------------------------------------------------------------------

    /** The games over today with clips (HighlightsRow), when last read, and whether a read is under way. */
    private List<Highlights.Match> highlights;
    private long highlightsAt;
    private boolean highlightsAsking;
    private Editorial.Row highlightRow;
    private Editorial.Card banner;

    /**
     * Home's goals and highlights read (again, AGAIN_MS after the last): once the start's stream has settled
     * (StartQuiet), on the quiet thread; the row and the carousel's full-time card made from them on the main thread.
     */
    private void askHighlights() {
        if (!CategorySet.HOME.equals(page) || highlightsAsking || view == null) return;
        if (highlights != null && System.currentTimeMillis() - highlightsAt < HighlightsRow.AGAIN_MS) return;
        highlightsAsking = true;
        android.content.Context app = tv.getApplicationContext();
        StartQuiet.after(() -> {
            long t0 = System.nanoTime();
            List<Highlights.Match> read;
            try {
                read = HighlightsRow.read(app);
            } catch (RuntimeException e) {
                read = new ArrayList<>();
            }
            Perf.ms("home.highlights.read", (System.nanoTime() - t0) / 1_000_000L, read.size() + " games");
            List<Highlights.Match> got = read;
            Runnable done = () -> {
                highlightsAsking = false;
                highlights = got;
                highlightsAt = System.currentTimeMillis();
                Editorial.Row was = highlightRow;
                highlightRow = HighlightsRow.row(got, highlightsAt);
                banner = HighlightsRow.banner(got, highlightsAt);
                if (view != null && (was != null || highlightRow != null)) publish();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** Previews and tests: the highlights as if read now. */
    void previewHighlights(List<Highlights.Match> got) {
        highlights = got;
        highlightsAt = System.currentTimeMillis();
        highlightRow = HighlightsRow.row(got, highlightsAt);
        banner = HighlightsRow.banner(got, highlightsAt);
        publish();
    }

    private Editorial.Row row(CategorySet.Entry e, Shelves.Shelf s) {
        List<Editorial.Card> cards = new ArrayList<>(s.picks.size());
        for (Shelves.Pick p : s.picks) {
            // Only titles the family can play; a Coming Soon row's titles to come, too (its title says so).
            if (p.title != null) cards.add(card(p));
            else if (e.soon() && p.item != null) cards.add(soonCard(p));
        }
        Editorial.Row r = new Editorial.Row(e.id, s.title, cards, s.total());
        r.more = s.more();
        r.from = s;
        if (PlaylistRows.CONTINUE.equals(e.id)) synced(r);
        return r;
    }

    /**
     * Continue Watching's cards last watched on another of the family's devices marked "From phone" or "From TV"
     * (sync.Origins), and the row's note saying it is synced when any is.
     */
    private void synced(Editorial.Row r) {
        boolean phone = false, other = false;
        List<Resume.Point> unknown = new ArrayList<>();
        for (Editorial.Card c : r.cards) {
            if (c.pick.point == null) continue;
            String o = origins.get(originKey(c.pick.point));
            if (o == null) {
                unknown.add(c.pick.point);
                continue;
            }
            c.corner = o;
            phone |= Origins.PHONE.equals(o);
            other |= !o.isEmpty();
        }
        r.note = phone ? "Synced with your phone" : other ? "Synced with your TVs" : "";
        if (!unknown.isEmpty()) askOrigins(unknown);
    }

    /** The marks found so far (title and when watched → "From phone", "From TV" or ""), and whether a look is under way. */
    private final Map<String, String> origins = new HashMap<>();
    private boolean originsAsking;

    private static String originKey(Resume.Point p) {
        return p.title + "@" + p.at;
    }

    /**
     * The sync store looked in for points not yet marked: after the start settles (StartQuiet), on the quiet thread (it
     * may read the store from the disk); the page made again once if any is marked. At once in a preview.
     */
    private void askOrigins(List<Resume.Point> points) {
        if (originsAsking) return;
        android.content.Context app = tv.getApplicationContext();
        if (Exec.inline) {
            for (Resume.Point p : points) origins.put(originKey(p), Origins.of(app, p));
            return;
        }
        originsAsking = true;
        StartQuiet.after(() -> {
            long t0 = System.nanoTime();
            Map<String, String> got = new HashMap<>();
            for (Resume.Point p : points) got.put(originKey(p), Origins.of(app, p));
            Perf.ms("home.continue.origins", (System.nanoTime() - t0) / 1_000_000L, got.size() + " points");
            Exec.main(() -> {
                originsAsking = false;
                // Bounded: the row's own points and those since, cleared now and then.
                if (origins.size() > 200) origins.clear();
                origins.putAll(got);
                boolean any = false;
                for (String o : got.values()) any |= !o.isEmpty();
                if (any && view != null) publish();
            });
        });
    }

    /** A row's card: its poster and backdrop, and its words under the row. */
    private Editorial.Card card(Shelves.Pick p) {
        Catalog.Title t = p.title;
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        String wide = wide(p, d);
        if (p.point != null && t.series && !p.point.picture.isEmpty()) wide = p.point.picture;
        Editorial.Card c = new Editorial.Card(p, p.poster(), wide);
        c.name = t.name;
        if (p.point != null) {
            c.progress = p.point.position > 0 ? p.point.progress() : -1f;
            String code = HomeScreen.episodeCode(p.point.subtitle);
            if (!code.isEmpty()) c.episode = code.replace(" ", ":");
        }
        words(c, d, extrasKnown.get(t.key));
        return c;
    }

    /** A Coming Soon card no playlist has yet: TMDB's poster and backdrop, its score, when it comes, its genre, its story. */
    private Editorial.Card soonCard(Shelves.Pick p) {
        TmdbLists.Item it = p.item;
        Editorial.Card c = new Editorial.Card(p, it.poster, it.backdrop.isEmpty() ? it.poster : it.backdrop);
        c.name = it.name;
        c.year = comes(it.date);
        c.genre = it.genres.length > 0 ? TmdbLists.genre(it.genres[0]) : "";
        c.story = it.plot;
        return c;
    }

    /** Pure: when a title to come comes, as its card says it: "Coming 18 Dec", "Coming soon". */
    static String comes(String date) {
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) return "Coming soon";
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(date);
            return "Coming " + d.getDayOfMonth() + " " + d.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, Locale.UK);
        } catch (RuntimeException e) {
            return "Coming soon";
        }
    }

    /** A card's words: its score, year, genre, length, story and TMDB's logo, from all that is known of it so far. */
    private void words(Editorial.Card c, Catalog.Details d, Tmdb.Extras x) {
        Catalog.Title t = c.title();
        TmdbLists.Item it = c.pick.item;
        // Found for this title on any page before (MarksAhead keeps them): at once.
        if (x == null) x = MarksAhead.known(t);
        c.details = d;
        c.extras = x;
        // Its logo: TMDB's (its logos in the family's language; Pics.MARK takes a light one). None drawn while it is still
        // looked for, never the name first; the name in lettering only once TMDB has said there is none (or can't say).
        boolean pending = !looked.contains(t.key) && !MarksAhead.looked(t);
        c.logoFade |= c.logoPending && !pending;
        c.logoPending = pending;
        float r = Billboard.rating(d != null && !d.rating.isEmpty() ? d.rating : !t.rating.isEmpty() ? t.rating : it != null ? it.rating : "");
        c.score = r > 0f ? Math.round(r * 10f) + "%" : "";
        c.year = !t.year.isEmpty() ? t.year : it != null ? it.year : "";
        String g = d == null ? "" : Hero07.Facts.genres(d.genre, 1);
        if (g.isEmpty() && it != null && it.genres.length > 0) g = TmdbLists.genre(it.genres[0]);
        if (g.isEmpty()) g = PosterArt.genreOf(t.category);
        c.genre = g;
        if (!c.episode.isEmpty()) c.length = c.episode;
        else if (d != null && d.minutes > 0) c.length = Ui.duration(d.minutes);
        else if (t.series && d != null && !d.seasons.isEmpty()) c.length = d.seasons.size() == 1 ? "1 Season" : d.seasons.size() + " Seasons";
        else c.length = "";
        c.story = d != null && !d.plot.isEmpty() ? d.plot : !t.plot.isEmpty() ? t.plot : it != null ? it.plot : "";
        c.logo = x == null ? "" : x.mark;
    }

    /** A title's wide picture: TMDB's backdrop, its page's, the playlist's, else its poster. */
    private static String wide(Shelves.Pick p, Catalog.Details d) {
        String b = p.backdrop();
        if (b.isEmpty() && d != null) b = d.backdrop;
        if (b.isEmpty() && p.title != null) b = p.title.poster;
        return b == null ? "" : b;
    }

    /** The carousel: the first ten of its row with a wide picture, each with its words. */
    private List<Editorial.Card> heroCards(Shelves.Shelf s) {
        List<Editorial.Card> out = new ArrayList<>();
        if (s == null) return out;
        for (Shelves.Pick p : s.picks) {
            if (p.title == null || out.size() >= 10) continue;
            Catalog.Details d = Catalog.get(tv).cachedDetails(p.title);
            String pic = wide(p, d);
            if (pic.isEmpty()) continue;
            Editorial.Card c = new Editorial.Card(p, p.poster(), pic);
            c.name = p.title.name;
            heroWords(c);
            out.add(c);
        }
        return out;
    }

    /** A carousel card's words: what it is, its facts (with its age), My List, its story, TMDB's logo where known. */
    private void heroWords(Editorial.Card c) {
        Catalog.Title t = c.title();
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        words(c, d, extrasKnown.get(t.key));
        Tmdb.Extras x = c.extras;
        c.age = x != null && !x.age.isEmpty() ? x.age : d == null ? "" : d.age.trim();
        c.kicker = t.torbox() ? (t.series ? "TV SHOW · " : "FILM · ") + Catalog.TORBOX.toUpperCase(Locale.UK) : t.series ? "TV SHOW" : "FILM";
        c.onList = MyList.has(tv, t.key);
    }

    // ---- the remote moving ------------------------------------------------------------------------------------------

    @Override public void focused(Editorial.Row row, Editorial.Card card) {
        h.removeCallbacks(rested);
        if (card == null) {
            trailer.moved();
            return;
        }
        // A key held: the page's picture and the read-ahead wait until it is let go (landed), so nothing is read for the
        // titles the remote only passes (the logos looked for ahead wait too).
        boolean passing = view.holding();
        MarksAhead.hold(passing);
        // (Live now's cards keep the page's picture: a channel's logo is no page ground.) Full: the page's picture follows
        // once the remote rests (GROUND_REST_MS), so a run of presses along a row is not a full screen cross-fading (and a
        // blurred picture read) for every card passed; the first comes at once, Lite's ground rests on its own (Ground).
        h.removeCallbacks(groundSoon);
        groundFor = null;
        if (!passing && card.channel == null) {
            if (groundAtOnce(view.previewGround().isEmpty(), Motion.lite(), Exec.inline)) view.ground(card.wide);
            else {
                groundFor = card;
                h.postDelayed(groundSoon, GROUND_REST_MS);
            }
        }
        restingOn = card;
        // Its trailer, after a rest, the remote in the page (the carousel's behind its words).
        if (!view.active()) trailer.moved();
        else {
            trailer.rest(trailerKey(card));
            trailers(card);
        }
        if (Exec.inline) rested();
        else h.postDelayed(rested, RESTED_MS);
        if (!passing) {
            readAhead(row == null);
            marksAhead();
        }
        if (row != null) {
            // The rows past the remote's, asked for now.
            int at = -1;
            for (int i = 0; i < entries.size(); i++) if (entries.get(i).id.equals(row.id)) at = i;
            ahead(at);
        }
    }

    /** A held key let go on a card: the page's picture and the pictures either side of it, as a press would have them. */
    @Override public void landed(Editorial.Row row, Editorial.Card card) {
        MarksAhead.hold(false);
        if (view == null || card == null) return;
        h.removeCallbacks(groundSoon);
        groundFor = null;
        if (card.channel == null) view.ground(card.wide);
        readAhead(row == null);
        marksAhead();
    }

    /** How long the remote rests on a card before its page's details and extras are read (not for the cards it passes). */
    static final long RESTED_MS = 450;
    /** Full: how long the remote rests on a card before the page's picture follows it (Ground's own rest in Lite). */
    static final long GROUND_REST_MS = Ground.REST_MS;
    /** The card whose picture the page takes once the remote has rested on it (null: none waiting). */
    private Editorial.Card groundFor;
    private final Runnable groundSoon = () -> {
        Editorial.Card c = groundFor;
        groundFor = null;
        if (view != null && c != null && c == restingOn) view.ground(c.wide);
    };

    /**
     * Pure: whether the page's picture follows the remote's card at once: the page's first picture, Lite (its ground
     * shows the picture's colour while the remote moves and the picture once it rests: Ground), or a preview; else
     * (Full) once the remote has rested GROUND_REST_MS.
     */
    static boolean groundAtOnce(boolean first, boolean lite, boolean inline) {
        return first || lite || inline;
    }
    /** The logos looked for ahead: this many either side of the remote along its row, and of the rows above and below. */
    static final int AROUND = 6, IN_VIEW = 5;
    /** The titles opened lately from these pages (their logos kept looked for), the last RECENT_MAX. */
    private static final ArrayDeque<Catalog.Title> RECENT = new ArrayDeque<>();
    static final int RECENT_MAX = 8;

    /** The logos (and trailers) of the titles near the remote looked for ahead (MarksAhead), the nearest first. */
    private void marksAhead() {
        List<Catalog.Title> ts = marksWindow();
        if (!ts.isEmpty()) MarksAhead.want(tv, ts, got);
    }

    private final MarksAhead.Got got = this::got;

    /**
     * The titles whose logos are looked for ahead now, the nearest first: the remote's row, its card and AROUND either
     * side; the carousel's cards from its front (first when the remote is on it); the rows above and below, their first
     * IN_VIEW cards from where each is; all of Continue Watching; the titles opened lately. Titles looked for already are
     * left to MarksAhead (told at once).
     */
    List<Catalog.Title> marksWindow() {
        java.util.LinkedHashSet<Catalog.Title> out = new java.util.LinkedHashSet<>();
        if (view == null) return new ArrayList<>(out);
        Editorial.Row on = view.current();
        List<Editorial.Row> rows = view.rows();
        if (on == null) hero(out);
        if (on != null) {
            int f = on.focus;
            add(out, on, f);
            for (int d = 1; d <= AROUND; d++) {
                add(out, on, f + d);
                add(out, on, f - d);
            }
        }
        int r = on == null ? -1 : rows.indexOf(on);
        for (int rr : new int[]{r + 1, r - 1}) {
            if (rr < 0 || rr >= rows.size() || rr == r) continue;
            Editorial.Row x = rows.get(rr);
            for (int k = x.focus; k < x.focus + IN_VIEW; k++) add(out, x, k);
        }
        if (on != null) hero(out);
        for (Editorial.Row x : rows) {
            if (!x.id.equals("continue")) continue;
            for (Editorial.Card c : x.cards) if (c.title() != null) out.add(c.title());
        }
        synchronized (RECENT) {
            out.addAll(RECENT);
        }
        return new ArrayList<>(out);
    }

    private void hero(java.util.Set<Catalog.Title> out) {
        int n = heroShown.size(), at = Math.max(0, Math.min(view.heroAt(), n - 1));
        for (int d = 0; d < n; d++) {
            Catalog.Title t = heroShown.get((at + d) % n).title();
            if (t != null) out.add(t);
        }
    }

    private static void add(java.util.Set<Catalog.Title> out, Editorial.Row rw, int k) {
        if (k < 0 || k >= rw.cards.size()) return;
        Catalog.Title t = rw.cards.get(k).title();
        if (t != null) out.add(t);
    }

    /** A title's extras found (MarksAhead; null: none, or TMDB couldn't be asked): kept, and its cards' words made again. */
    private void got(Catalog.Title t, Tmdb.Extras x) {
        if (view == null) return;
        boolean had = looked.contains(t.key) && (x == null || x == extrasKnown.get(t.key));
        if (looked.size() > 400) looked.clear();
        looked.add(t.key);
        if (x != null) {
            if (extrasKnown.size() > 200) extrasKnown.clear();
            extrasKnown.put(t.key, x);
        }
        if (!had) known(t);
    }

    /** The backdrops a key either side of the remote's card, read after what is on screen, at the size they are drawn. */
    private void readAhead(boolean carousel) {
        for (int along : new int[]{1, -1, 2}) {
            Editorial.Card c = carousel ? view.heroNear(along) : view.near(along);
            if (c == null || c.wide.isEmpty()) continue;
            if (carousel) Pics.prefetch(c.wide, Ui.px(Editorial.HERO_W), Ui.px(Editorial.HERO_H), Pics.FACE);
            else Pics.prefetch(c.wide, Ui.px(Editorial.WIDE_W), Ui.px(Editorial.CARD_H), Pics.CROP);
            if (view.getWidth() > 0 && along == 1) Pics.prefetch(c.wide, view.getWidth(), view.getHeight(), Pics.BLUR);
        }
        if (!carousel) {
            // The posters just past the right of the screen (the next to slide into sight), read before they are needed.
            for (int along = 5; along <= 6; along++) {
                Editorial.Card c = view.near(along);
                if (c != null && !c.poster.isEmpty()) Pics.prefetch(c.poster, Ui.px(Editorial.POSTER_W), Ui.px(Editorial.CARD_H), Pics.CROP);
            }
        }
        // The rows a press of Down or Up brings into sight, read after what is on screen: the row under the next (it
        // comes up from the foot) and the one above, their cards in sight from where each is; the next row's and the
        // one above's own wide card (they grow as the remote gets there).
        List<Editorial.Row> rows = view.rows();
        Editorial.Row on = view.current();
        int at = on == null ? -1 : rows.indexOf(on);
        int[] counts = new int[rows.size()], focus = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            counts[i] = rows.get(i).cards.size();
            focus[i] = rows.get(i).focus;
        }
        // (Light reads ahead a few only, PREFETCH_LIGHT: the wide cards, not the rows' posters.)
        for (int[] p : rowsAhead(at, counts, focus, Motion.light() ? 0 : IN_SIGHT)) {
            Editorial.Card c = rows.get(p[0]).cards.get(p[1]);
            if (p[2] == 1) {
                if (!c.wide.isEmpty()) Pics.prefetch(c.wide, Ui.px(Editorial.WIDE_W), Ui.px(Editorial.CARD_H), Pics.CROP);
            } else if (!c.poster.isEmpty()) {
                Pics.prefetch(c.poster, Ui.px(Editorial.POSTER_W), Ui.px(Editorial.CARD_H), Pics.CROP);
            }
        }
    }

    /** A row's cards in sight from the one in focus: its wide card and the posters after it across the screen. */
    static final int IN_SIGHT = 6;

    /**
     * Pure: the pictures a press of Down or Up brings into sight, nearest first, as {row, card, wide (1) or poster (0)}:
     * from the remote's row at (-1: on the carousel, the first row then being the one under it), the next row's and the
     * one above's wide card (each grows as the remote lands there), then the posters of the row two down (it comes up
     * from the foot) and of the one above, each from its card in focus, inSight of them. counts and focus: each row's
     * cards and its card in focus.
     */
    static List<int[]> rowsAhead(int at, int[] counts, int[] focus, int inSight) {
        List<int[]> out = new ArrayList<>();
        int n = counts.length;
        int next = at + 1, after = at + 2, above = at - 1;
        for (int r : new int[]{next, above}) {
            if (r < 0 || r >= n || counts[r] == 0) continue;
            out.add(new int[]{r, Math.min(Math.max(0, focus[r]), counts[r] - 1), 1});
        }
        for (int r : new int[]{after, above}) {
            if (r < 0 || r >= n || r == at || counts[r] == 0) continue;
            int f = Math.min(Math.max(0, focus[r]), counts[r] - 1);
            for (int k = f; k < Math.min(counts[r], f + inSight); k++) out.add(new int[]{r, k, 0});
        }
        return out;
    }

    /**
     * The remote rested on a card: its page's details (length, genre, age, the playlist's trailer) and TMDB's extras (its
     * logo, its videos), read off the main thread; extras kept from before videos were are asked for again. A Coming Soon
     * card no playlist has: its videos, by TMDB's id.
     */
    private void rested() {
        Editorial.Card card = restingOn;
        Catalog.Title t = card == null ? null : card.title();
        if (t == null) {
            if (card != null && card.pick.item != null) soonVideos(card);
            return;
        }
        Catalog.Details known = Catalog.get(tv).cachedDetails(t);
        if (known == null) {
            Catalog.get(tv).details(t, d -> {
                if (d != null) known(t);
            });
        }
        // Its copies gathered now (a series': the episode its page would play first, its details known), so OK lists them at once.
        CopiesAhead.want(tv, t, t.series ? firstEpisode(tv, t, known) : null);
        // An episode on Continue Watching: its season's own trailer looked for too.
        int season = seasonOf(card);
        if (season > 0) seasonVideos(t, season);
        Tmdb.Extras had = extrasKnown.get(t.key);
        if (looked.contains(t.key) && (had == null || !had.old)) return;
        // Its extras first of all (MarksAhead: kept ones at once, else TMDB asked), as the logos ahead are.
        MarksAhead.first(tv, t, got);
    }

    /** The episode a series' page plays first (the one to carry on with, else its first), as far as known; else null. */
    static Catalog.Episode firstEpisode(TvActivity tv, Catalog.Title t, Catalog.Details d) {
        if (d == null) return null;
        Resume.Point p = Resume.latest(tv, t.key);
        Catalog.Episode e = p == null ? null : d.episode(p.episode);
        if (e != null) return e;
        List<Catalog.Episode> all = d.episodes();
        return all.isEmpty() ? null : all.get(0);
    }

    /** A Continue Watching card's season (an episode of a series to carry on), 0 for any other card. */
    private static int seasonOf(Editorial.Card c) {
        Catalog.Title t = c.title();
        if (t == null || !t.series || c.pick.point == null || c.pick.point.episode.isEmpty()) return 0;
        int s = Videos.seasonOf(HomeScreen.episodeCode(c.pick.point.subtitle));
        return s > 0 ? s : Videos.seasonOf(c.episode.replace(":", " "));
    }

    /** Series' seasons' own videos (TMDB's: a season's trailer), by the series' key and the season, once looked for. */
    private final Map<String, List<Videos.Video>> seasons = new HashMap<>();

    /** A series' season's videos read off the main thread once; its card's trailers handed on again. */
    private void seasonVideos(Catalog.Title t, int season) {
        String k = t.key + "|" + season;
        if (seasons.containsKey(k)) return;
        Exec.io(() -> {
            List<Videos.Video> vs = Videos.ofSeason(tv, t, season);
            Runnable done = () -> {
                if (seasons.size() > 100) seasons.clear();
                seasons.put(k, vs);
                Editorial.Card on = restingOn;
                if (on != null && on.title() == t) trailers(on);
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    // ---- its trailer ----------------------------------------------------------------------------------------------

    /** What a card's trailer is kept by: its title's key, or a Coming Soon card's TMDB id (null for none). */
    private static Object trailerKey(Editorial.Card c) {
        Catalog.Title t = c.title();
        if (t != null) return t.key;
        String k = c.pick.key();
        return k.isEmpty() ? null : k;
    }

    /** A Coming Soon card's videos (by TMDB's id), read off the main thread once; its trailers handed on. */
    private void soonVideos(Editorial.Card c) {
        TmdbLists.Item it = c.pick.item;
        String k = c.pick.key();
        if (soonKnown.containsKey(k)) {
            trailer.keys(k, soonKnown.get(k));
            return;
        }
        Exec.io(() -> {
            List<String> keys = Videos.trailers(Videos.of(tv, it.tv, it.id), Tmdb.language(tv), "");
            Runnable done = () -> {
                if (soonKnown.size() > 100) soonKnown.clear();
                soonKnown.put(k, keys);
                trailer.keys(k, keys);
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** A card's trailers as far as they are known now (once its extras have been looked for), handed to the trailer. */
    private void trailers(Editorial.Card c) {
        Catalog.Title t = c.title();
        if (t == null || !looked.contains(t.key) && !MarksAhead.looked(t)) return;
        Tmdb.Extras x = extrasKnown.get(t.key);
        if (x == null) x = MarksAhead.known(t);
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        List<Videos.Video> series = x == null ? null : x.videos;
        String own = d == null ? "" : d.trailer;
        int season = seasonOf(c);
        if (season > 0) {
            // An episode: its season's trailer where TMDB has one, then its series' (once its season has been looked for).
            List<Videos.Video> vs = seasons.get(t.key + "|" + season);
            if (vs == null) return;
            trailer.keys(t.key, Videos.episode(vs, series, Tmdb.language(tv), own));
            return;
        }
        trailer.keys(t.key, Videos.trailers(series, Tmdb.language(tv), own));
    }

    /** Tests: the trailers a card would hand on now (as trailers() does), empty while they aren't known. */
    List<String> previewTrailers(Editorial.Card c) {
        Catalog.Title t = c.title();
        if (t == null) return new ArrayList<>();
        Tmdb.Extras x = extrasKnown.get(t.key);
        if (x == null) x = MarksAhead.known(t);
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        int season = seasonOf(c);
        List<Videos.Video> vs = season > 0 ? seasons.get(t.key + "|" + season) : null;
        if (season > 0 && vs == null) return new ArrayList<>();
        return season > 0 ? Videos.episode(vs, x == null ? null : x.videos, Tmdb.language(tv), d == null ? "" : d.trailer)
                : Videos.trailers(x == null ? null : x.videos, Tmdb.language(tv), d == null ? "" : d.trailer);
    }

    /** Previews and tests: a series' season's own videos as if TMDB had answered. */
    void previewSeason(Catalog.Title t, int season, List<Videos.Video> vs) {
        seasons.put(t.key + "|" + season, vs);
        Editorial.Card on = restingOn;
        if (on != null && on.title() == t) trailers(on);
    }

    /** The remote's card's place for its trailer, once it has grown and the page has settled (never while a key is held). */
    @Override public boolean spot(android.graphics.RectF out) {
        return view != null && !view.holding() && view.trailerSpot(out);
    }

    /** Whether this page is on screen in front (its screen on top, the app in front) with the remote in its rows. */
    @Override public boolean mayPlay() {
        Screen top = tv.top();
        boolean mine = top instanceof HomeScreen ? ((HomeScreen) top).editorial() == this
                : top instanceof BrowseScreen && ((BrowseScreen) top).editorial() == this;
        return mine && tv.showing(top) && view != null && view.active();
    }

    /**
     * A trailer shows in the card now (or no longer): over the carousel's, its words are drawn again; over a row's card,
     * its logo, its episode and its progress.
     */
    @Override public void showing(boolean on) {
        if (view == null) return;
        view.heroTrailer(on && view.area() == Editorial.HERO);
        view.rowTrailer(on && view.area() == Editorial.ROWS);
    }

    /** The trailer's window up over the card, or gone: the page kept as one picture meanwhile (Editorial.still). */
    @Override public void window(boolean up) {
        if (view != null) view.still(up);
    }

    /** The card's corners as lifted: the carousel's, or a row's. */
    @Override public float corner() {
        return view != null && view.area() == Editorial.HERO ? Ui.f(Editorial.HERO_R) * 1.018f : Ui.f(Editorial.CARD_R) * 1.02f;
    }

    /** More is known of a title (its details, its extras): its cards' words made again where they are shown. */
    private void known(Catalog.Title t) {
        if (view == null) return;
        Catalog.Details d = Catalog.get(tv).cachedDetails(t);
        for (Editorial.Card c : heroCards) {
            if (c.title() == t) {
                heroWords(c);
                view.refresh(c);
            }
        }
        for (Editorial.Row r : view.rows()) {
            for (Editorial.Card c : r.cards) {
                if (c.title() != t) continue;
                words(c, d, extrasKnown.get(t.key));
                view.refresh(c);
            }
        }
        Editorial.Card on = restingOn;
        if (on != null && on.title() == t) trailers(on);
    }

    @Override public void more(Editorial.Row row) {
        Shelves.Shelf s = shelves.get(row.id);
        if (s == null || !s.more() || !paging.add(row.id)) return;
        int was = round;
        Exec.io(() -> {
            if (was != round) {
                Runnable gone = () -> paging.remove(row.id);
                if (Exec.inline) gone.run();
                else Exec.main(gone);
                return;
            }
            Shelves.Shelf next = Shelves.more(tv, s);
            Runnable done = () -> {
                paging.remove(row.id);
                if (was != round || view == null) return;
                shelves.put(row.id, next);
                publish();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    // ---- OK -----------------------------------------------------------------------------------------------------------

    @Override public void chosen(Editorial.Row row, Editorial.Card card) {
        if (card.clip instanceof Highlights.Clip) {
            // A highlight: its clip in the app's own player.
            trailer.moved();
            Highlights.Clip clip = (Highlights.Clip) card.clip;
            tv.playClip(clip.url, card.name, clip.headline);
            return;
        }
        if (card.channel != null) {
            // Live now: the channel full screen.
            tv.watch(card.channel);
            return;
        }
        CoverFlight.arm(view.flight());
        Shelves.Pick p = card.pick;
        if (p.point != null && carryOn(p.point)) return;
        if (p.title != null) {
            synchronized (RECENT) {
                RECENT.remove(p.title);
                RECENT.addFirst(p.title);
                while (RECENT.size() > RECENT_MAX) RECENT.removeLast();
            }
            tv.openTitle(p.title);
            return;
        }
        if (p.item == null) return;
        // A title still to come: its trailer full screen here (the TV's YouTube app only if none will play), else when it comes.
        List<String> keys = soonKnown.get(p.key());
        if (keys != null && !keys.isEmpty()) {
            trailer.moved();
            Trailer.fullScreen(tv, keys);
        } else {
            Toast.makeText(tv, p.item.name + ": " + comes(p.item.date).replace("Coming", "coming"), Toast.LENGTH_SHORT).show();
        }
    }

    /** Continue Watching: the title's page (its cover B) with the remote on Resume. */
    private boolean carryOn(Resume.Point p) {
        return tv.carryOn(p, false);
    }

    @Override public void held(Editorial.Row row, Editorial.Card card) {
        if (card.channel != null) {
            // Live now's card held: Change picture for the programme on now (every version of the channel the same).
            com.gathin.homefieldtv.engine.Guide.Schedule s = com.gathin.homefieldtv.engine.Library.get(tv).schedule(card.channel.key);
            int at = s == null ? -1 : s.at(System.currentTimeMillis());
            if (PictureScreen.can(card.channel, s, at)) tv.push(new PictureScreen(tv, card.channel, s, at));
            return;
        }
        Catalog.Title t = card.pick.title;
        if (t == null) return;
        if (row != null && PlaylistRows.CONTINUE.equals(row.id) && card.pick.point != null) {
            askRemove(card);
            return;
        }
        boolean on = MyList.toggle(tv, t.key);
        Toast.makeText(tv, on ? t.name + " added to My List" : t.name + " taken off My List", Toast.LENGTH_SHORT).show();
        for (Editorial.Card c : heroCards) {
            if (c.title() == t) {
                heroWords(c);
                view.refresh(c);
            }
        }
    }

    @Override public boolean edge(int dir) {
        if (dir == Ui.UP && tv.tabs() != null) {
            toBar();
            return true;
        }
        return false;
    }

    /** The remote up to the tab bar (nothing on the page lifted meanwhile, no trailer). */
    void toBar() {
        if (tv.tabs() == null) return;
        trailer.moved();
        tv.tabs().enter();
        view.setActive(false);
    }

    /** Down from the tab bar: the carousel, or the row it was on. */
    void fromTabs() {
        if (view == null) return;
        view.setActive(true);
        view.fromAbove();
    }

    boolean key(int code) {
        if (dialog != null && dialog.showing()) return dialog.key(code);
        return view.key(code);
    }

    /** A key with its repeat count (held: its repeats), as the remote sends it. */
    boolean key(int code, android.view.KeyEvent e) {
        if (dialog != null && dialog.showing()) return dialog.key(code);
        return view.key(code, e == null ? 0 : e.getRepeatCount());
    }

    void ok() {
        if (dialog != null && dialog.showing()) {
            dialog.ok();
            return;
        }
        view.ok();
    }

    void okLong() {
        if (dialog != null && dialog.showing()) return;
        view.okLong();
    }

    /** Back: the question put away, else up to the tab bar, the page where it was (as the other app has it). */
    boolean back() {
        if (dialog != null && dialog.showing()) {
            asking = null;
            dialog.hide(null);
            return true;
        }
        toBar();
        return true;
    }

    // ---- Continue Watching's card held ----------------------------------------------------------------------------

    private DialogCard dialog;
    /** The card the question is about (null: none open). */
    private Editorial.Card asking;

    /** OK held on a Continue Watching card: Remove from row, My List, Cancel. */
    private void askRemove(Editorial.Card card) {
        if (dialog == null) return;
        trailer.moved();
        asking = card;
        Catalog.Title t = card.pick.title;
        boolean on = MyList.has(tv, t.key);
        List<RowList.Row> answers = new ArrayList<>();
        answers.add(RowList.Row.item("remove", "Remove from row", ""));
        answers.add(RowList.Row.item("list", on ? "Take off My List" : "Add to My List", ""));
        answers.add(RowList.Row.item("cancel", "Cancel", ""));
        String code = HomeScreen.episodeCode(card.pick.point.subtitle);
        dialog.show(t.name, code.isEmpty() ? "Continue watching" : "Continue watching · " + code, answers, 0);
    }

    @Override public void answered(DialogCard d, RowList.Row answer) {
        Editorial.Card card = asking;
        asking = null;
        dialog.hide(null);
        if (card == null || card.pick.title == null) return;
        Catalog.Title t = card.pick.title;
        if ("remove".equals(answer.tag)) {
            // Every episode's place for a series; the family's other devices told at the next sync.
            Resume.remove(tv, t.key);
            Toast.makeText(tv, t.name + " taken off Continue watching", Toast.LENGTH_SHORT).show();
            List<CategorySet.Entry> local = new ArrayList<>();
            for (CategorySet.Entry e : entries) if (!e.lazy()) local.add(e);
            make(new ArrayList<>(), local);
            publish();
        } else if ("list".equals(answer.tag)) {
            boolean on = MyList.toggle(tv, t.key);
            Toast.makeText(tv, on ? t.name + " added to My List" : t.name + " taken off My List", Toast.LENGTH_SHORT).show();
        }
    }

    /** Tests: whether Continue Watching's question is open. */
    boolean previewAsking() {
        return dialog != null && dialog.showing();
    }

    // ---- nothing to show ----------------------------------------------------------------------------------------------

    private String emptyHead() {
        if (Sources.list(tv).isEmpty()) return "Welcome to Homefield";
        return page.equals(CategorySet.SHOWS) ? "TV Shows" : page.equals(CategorySet.MOVIES) ? "Movies" : "Homefield";
    }

    private String emptyWhy() {
        Catalog cat = Catalog.get(tv);
        if (Sources.list(tv).isEmpty()) return "Add your family's playlist in Settings";
        if (cat.busy() || Library.get(tv).busy()) return "Loading your playlists…";
        if (!cat.status().isEmpty() && !cat.ready()) return cat.status();
        return page.equals(CategorySet.SHOWS) ? "Your playlists' TV shows come up here" : "Your playlists' films come up here";
    }

    // ---- previews and tests -----------------------------------------------------------------------------------------

    /** Previews and tests: TMDB's extras for a title as if it had answered. */
    void previewExtras(Catalog.Title t, Tmdb.Extras x) {
        MarksAhead.keep(t, x);
        extrasKnown.put(t.key, x);
        looked.add(t.key);
        known(t);
    }

    /** Tests: the day's rows as picked (their ids), and the day they were picked for. */
    List<String> previewDay() {
        List<String> out = new ArrayList<>();
        if (heroEntry != null) out.add(heroEntry.id);
        for (CategorySet.Entry e : entries) out.add(e.id);
        return out;
    }

    String previewDayKey() {
        return dayKey;
    }

    /** Previews and tests: the remote on the carousel's card i (row -1) or a row's card. */
    void previewFocus(int row, int i) {
        view.focus(row, i);
    }

    /** Previews and tests: the place of a row by its id among those shown (-1: left out). */
    int previewRow(String id) {
        List<Editorial.Row> rows = view.rows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).id.equals(id)) return i;
        return -1;
    }

    /** Previews: the remote's row caught part way through its last move along it. */
    void previewBetween(float k) {
        view.previewBetween(k);
    }

    /** Tests: how many TMDB rows have been asked for so far. */
    int previewAsked() {
        return asked.size();
    }
}
