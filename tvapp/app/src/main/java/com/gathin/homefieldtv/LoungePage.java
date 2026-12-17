package com.gathin.homefieldtv;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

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
import com.gathin.homefieldtv.engine.Tmdb;
import com.gathin.homefieldtv.engine.TmdbLists;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.prefs.Profiles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Home in Home style New (HomeScreen hands it its work): the page LoungeView draws, fed from what the app has already.
 *
 * <pre>
 *   the spotlight        Home's carousel row (PlaylistRows.HERO: the playlists' titles added this week, else their newest,
 *                        Shelves), the first SPOT with a wide picture; its genres and age from the title's details and
 *                        TMDB's extras as far as they are kept (read again when the remote rests on it); its pills from
 *                        the title (its picture, HDR, sound); its rings: TMDB's score where its list gave one, the
 *                        playlist's own rating, how far it was watched (Resume), each only where it is known
 *   Continue watching    PlaylistRows.CONTINUE (Resume, newest first), the episode's picture or the title's backdrop,
 *                        the time left and how far it was watched
 *   Live now             LiveNowRow.pick (the channels watched most with a programme on now, the guide), the programme's
 *                        picture (ProgrammePictures), its channel's number and name, what is next, how far through
 *   Recommended for you  the first of Home's playlist categories in turn (the rows Editorial shows), past the spotlight's
 *                        titles; else the rest of the carousel's row
 * </pre>
 *
 * The rows are made off the main thread (Exec.work; Live now once the start's picture has settled: StartQuiet) and handed
 * to the view on it; made again when the page is shown, the catalogue or the channels change, and each minute for Live
 * now's bars. OK on a card opens the title's page (Continue watching: carrying on, its page on Resume), or watches the
 * channel; OK held puts a title on My List or takes it off, or (Live now) changes the programme's picture. The bar's
 * icons open Search, the guide, Sports, My List, Movies, TV Shows, the Kids profile and Settings. Back goes up to the bar;
 * Back on its Home icon leaves the app (HomeScreen).
 */
final class LoungePage implements LoungeView.Host {
    /** How many titles the spotlight has, and the rows at most. */
    static final int SPOT = 8, ROW = 20;
    /** How long the remote rests on a spotlight card before its details and extras are read. */
    static final long REST_MS = 450;

    private final TvActivity tv;
    private LoungeView view;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** TMDB's extras of the titles read so far, by key (the spotlight's ages). */
    private final Map<String, Tmdb.Extras> extrasKnown = java.util.Collections.synchronizedMap(new HashMap<>());
    /** Raised each time the rows are asked for: an older answer is let go. */
    private int round;
    private boolean making, makeAgain;
    /** Live now's channels as last picked (off the main thread) and whether a pick is under way. */
    private List<LiveNowRow.On> livePicks;
    private boolean livePicking;
    private long liveUntil = Long.MAX_VALUE, livePickedAt;
    private LoungeView.Item restingOn;
    private final Runnable rested = this::rested, liveKnown = this::liveAgain;
    private boolean liveAgainDue;

    LoungePage(TvActivity tv) {
        this.tv = tv;
    }

    View build() {
        Cine.init(tv);
        FrameLayout f = new FrameLayout(tv);
        f.addView(new LoungeView.Panel(tv), new FrameLayout.LayoutParams(-1, -1));
        view = new LoungeView(tv);
        view.setHost(this);
        f.addView(view, new FrameLayout.LayoutParams(-1, -1));
        view.profile(Profiles.active(tv));
        view.bar(barItems());
        fill();
        pickLive();
        return f;
    }

    LoungeView view() {
        return view;
    }

    void shown() {
        if (view == null) return;
        view.profile(Profiles.active(tv));
        view.bar(barItems());
        view.setActive(tv.tabs() == null || !tv.tabs().active());
        fill();
        pickLive();
    }

    void hidden() {
        h.removeCallbacks(rested);
        if (view != null) view.forget();
    }

    /** Each minute: the clock, Live now's bars (its channels picked again once a programme has ended). */
    void tick() {
        if (view == null) return;
        long now = System.currentTimeMillis();
        if (now >= liveUntil || now - livePickedAt > 5 * 60_000L) pickLive();
        else showLive();
        view.invalidate();
    }

    void catalogChanged() {
        fill();
    }

    void channelsChanged() {
        pickLive();
    }

    // ---- the rows -----------------------------------------------------------------------------------------------------

    /** The bar: Home, Search, Live TV, Sports, My List; Movies, TV Shows, Kids (with a Kids profile), Settings. */
    private List<LoungeView.BarItem> barItems() {
        List<LoungeView.BarItem> out = new ArrayList<>();
        if (Profiles.several(tv)) out.add(new LoungeView.BarItem(-1, "Who's watching?", LoungeView.GO_PROFILE, false));
        out.add(new LoungeView.BarItem(Icons07.HOME_LINE, "Home", LoungeView.GO_HOME, false));
        out.add(new LoungeView.BarItem(Icons07.SEARCH, "Search", LoungeView.GO_SEARCH, false));
        out.add(new LoungeView.BarItem(Icons07.CALENDAR, "Live TV", LoungeView.GO_GUIDE, false));
        out.add(new LoungeView.BarItem(Icons07.BALL, "Sports", LoungeView.GO_SPORTS, false));
        out.add(new LoungeView.BarItem(Icons07.BOOKMARK, "My List", LoungeView.GO_MYLIST, false));
        out.add(new LoungeView.BarItem(Icons07.FILM, "Movies", LoungeView.GO_MOVIES, true));
        out.add(new LoungeView.BarItem(Icons07.TV, "TV Shows", LoungeView.GO_SHOWS, false));
        if (kidsProfile() != null) out.add(new LoungeView.BarItem(Icons07.SMILE, "Kids", LoungeView.GO_KIDS, false));
        out.add(new LoungeView.BarItem(Icons07.GEAR, "Settings", LoungeView.GO_SETTINGS, false));
        return out;
    }

    private Profiles.Profile kidsProfile() {
        if (Profiles.kids(tv)) return null;
        for (Profiles.Profile p : Profiles.all(tv)) if (p.kids) return p;
        return null;
    }

    /** What the rows were made of: the spotlight's, Continue watching's and Recommended's cards. */
    private static final class Made {
        final List<LoungeView.Item> spot = new ArrayList<>(), resume = new ArrayList<>(), recs = new ArrayList<>();
    }

    /**
     * The spotlight, Continue watching and Recommended made off the main thread (at once in previews), handed to the view
     * on it; asked again while they are being made, made once more after. While the films and series are let go (live TV
     * played: Catalog.sleep) the rows stay as they were until they are read back (catalogChanged).
     */
    private void fill() {
        if (view == null) return;
        Catalog cat = Catalog.get(tv);
        if (cat.asleep()) return;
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
            Perf.ms("home.new.rows", (System.nanoTime() - t0) / 1_000_000L, m == null ? "failed" : m.spot.size() + "/" + m.resume.size() + "/" + m.recs.size());
            Made got = m;
            Runnable done = () -> {
                making = false;
                if (got != null && was == round && view != null) show(got);
                if (makeAgain) {
                    makeAgain = false;
                    fill();
                }
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    private void show(Made m) {
        view.set(LoungeView.SPOT, m.spot);
        view.set(LoungeView.RESUME, m.resume);
        view.set(LoungeView.RECS, m.recs);
        Library lib = Library.get(tv);
        if (m.spot.isEmpty() && m.resume.isEmpty() && m.recs.isEmpty() && view.list(LoungeView.LIVE).isEmpty()) {
            if (!lib.hasSource()) view.note("Welcome to Homefield", "Add your family's playlist in Settings: live TV, films and shows all come from it.");
            else view.note("Homefield", lib.busy() || lib.status().isEmpty() ? "Loading your films and shows…" : lib.status());
        } else {
            view.note("", "");
        }
        LoungeView.Item c = view.current();
        if (c != null) focused(view.area(), c);
    }

    /** Off the main thread: the rows from Home's own rows (PlaylistRows), as kept for Editorial where they are. */
    private Made make(List<CategorySet.Entry> entries) {
        Made m = new Made();
        Catalog cat = Catalog.get(tv);
        CategorySet.Entry hero = null, going = null;
        List<CategorySet.Entry> cats = new ArrayList<>();
        for (CategorySet.Entry e : entries) {
            if (PlaylistRows.HERO.equals(e.id)) hero = e;
            else if (PlaylistRows.CONTINUE.equals(e.id)) going = e;
            else if (e.category()) cats.add(e);
        }
        Set<String> seen = new HashSet<>();
        Shelves.Shelf heroShelf = hero == null ? null : shelf(hero);
        List<Shelves.Pick> rest = new ArrayList<>();
        if (heroShelf != null) {
            for (Shelves.Pick p : heroShelf.picks) {
                if (p.title == null) continue;
                Catalog.Details d = cat.cachedDetails(p.title);
                String wide = wide(p, d);
                if (m.spot.size() < SPOT && !wide.isEmpty() && seen.add(p.title.key)) {
                    LoungeView.Item it = new LoungeView.Item();
                    it.title = p.title;
                    it.picture = wide;
                    // No landscape picture: its poster at the side of the wide card (never stretched across it).
                    it.posterSide = landscapeOf(p, d).isEmpty();
                    it.name = p.title.name;
                    Tmdb.Extras x = extrasKnown.get(p.title.key);
                    if (x == null) {
                        x = Tmdb.keptExtras(tv, p.title);
                        if (x != null) extrasKnown.put(p.title.key, x);
                    }
                    spotWords(it, p.item, d, x);
                    m.spot.add(it);
                } else {
                    rest.add(p);
                }
            }
        }
        if (going != null) {
            for (Shelves.Pick p : Shelves.local(tv, going).picks) {
                if (p.title == null || p.point == null || m.resume.size() >= ROW) continue;
                LoungeView.Item it = resumeItem(p.title, p.point, cat.cachedDetails(p.title));
                // The title's logo (TMDB's title art) where it is kept on this TV; else its name in spaced capitals.
                Tmdb.Extras x = extrasKnown.get(p.title.key);
                if (x == null) {
                    x = Tmdb.keptExtras(tv, p.title);
                    if (x != null) extrasKnown.put(p.title.key, x);
                }
                if (x != null) it.logo = x.mark;
                m.resume.add(it);
            }
        }
        // Recommended: the first few of Home's playlist categories, a title from each in turn, past the spotlight's.
        List<List<Shelves.Pick>> streams = new ArrayList<>();
        for (int i = 0; i < cats.size() && streams.size() < 3; i++) {
            Shelves.Shelf s = shelf(cats.get(i));
            if (s != null && !s.isEmpty()) streams.add(s.picks);
        }
        if (streams.isEmpty()) streams.add(rest);
        for (int k = 0; m.recs.size() < ROW; k++) {
            boolean any = false;
            for (List<Shelves.Pick> st : streams) {
                if (k >= st.size()) continue;
                any = true;
                Shelves.Pick p = st.get(k);
                if (p.title == null || !seen.add(p.title.key) || m.recs.size() >= ROW) continue;
                LoungeView.Item it = new LoungeView.Item();
                it.title = p.title;
                it.picture = p.poster().isEmpty() ? wide(p, cat.cachedDetails(p.title)) : p.poster();
                it.name = p.title.name;
                m.recs.add(it);
            }
            if (!any) break;
        }
        return m;
    }

    /** A row as kept for Home (Editorial's, made before for this catalogue), else made now (off the main thread). */
    private Shelves.Shelf shelf(CategorySet.Entry e) {
        Shelves.Shelf s = Shelves.kept(tv, e);
        if (s == null) s = e.tmdb() ? Shelves.local(tv, e) : Shelves.make(tv, e);
        return s;
    }

    /** A title's landscape picture: TMDB's backdrop, its page's, the playlist's ("" for none). */
    private static String landscapeOf(Shelves.Pick p, Catalog.Details d) {
        String b = p.backdrop();
        if (b.isEmpty() && d != null) b = d.backdrop;
        return b == null ? "" : b;
    }

    /** A title's wide picture: TMDB's backdrop, its page's, the playlist's, else its poster. */
    private static String wide(Shelves.Pick p, Catalog.Details d) {
        String b = p.backdrop();
        if (b.isEmpty() && d != null) b = d.backdrop;
        if (b.isEmpty() && p.title != null) b = p.title.poster;
        return b == null ? "" : b;
    }

    /** A spotlight card's genres, pills and rings from what is known of it (its details and extras may still be null). */
    private void spotWords(LoungeView.Item it, TmdbLists.Item listed, Catalog.Details d, Tmdb.Extras x) {
        Catalog.Title t = it.title;
        it.genre = genres(t, listed, d, 3);
        it.pills.clear();
        String age = x != null && !x.age.isEmpty() ? x.age : d == null ? "" : d.age.trim();
        if (!age.isEmpty()) it.pills.add(age);
        if (t.picture == Catalog.PICTURE_4K) it.pills.add("4K");
        else if (t.picture == Catalog.PICTURE_1080 || t.picture == Catalog.PICTURE_720) it.pills.add("HD");
        if (t.dolbyVision) it.pills.add("DV");
        else if (!t.hdr.isEmpty()) it.pills.add("HDR");
        String sound = t.sound.toUpperCase(Locale.UK);
        if (t.atmos) it.pills.add("ATMOS");
        else if (sound.contains("7.1")) it.pills.add("7.1");
        else if (sound.contains("5.1")) it.pills.add("5.1");
        it.rings.clear();
        it.ringLabels.clear();
        float tmdb = listed == null ? 0f : Billboard.rating(listed.rating);
        float own = Billboard.rating(d != null && !d.rating.isEmpty() ? d.rating : t.rating);
        if (tmdb > 0f) ring(it, Math.round(tmdb * 10f), "TMDB", -1);
        if (own > 0f && Math.round(own * 10f) != Math.round(tmdb * 10f)) ring(it, Math.round(own * 10f), "RATING", -1);
        Resume.Point p = Resume.latest(tv, t.key);
        if (p != null && p.position > 0 && p.progress() > 0f) ring(it, Math.round(p.progress() * 100f), "WATCHED", LoungeView.VIOLET);
    }

    private static void ring(LoungeView.Item it, int value, String label, int colour) {
        int v = Math.max(0, Math.min(100, value));
        int c = colour != -1 ? colour : v >= 70 ? LoungeView.RING_GOOD : v >= 50 ? LoungeView.RING_MID : LoungeView.RING_LOW;
        it.rings.add(new int[]{v, c});
        it.ringLabels.add(label);
    }

    /** "Action · Adventure · Sci-fi": the title's genres (its details', TMDB's list's, else its category's), n at most. */
    private static String genres(Catalog.Title t, TmdbLists.Item listed, Catalog.Details d, int n) {
        String g = d == null ? "" : Hero07.Facts.genres(d.genre, n).replace(", ", " · ");
        if (g.isEmpty() && listed != null && listed.genres.length > 0) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < listed.genres.length && i < n; i++) {
                String one = TmdbLists.genre(listed.genres[i]);
                if (one.isEmpty()) continue;
                if (b.length() > 0) b.append(" · ");
                b.append(one);
            }
            g = b.toString();
        }
        if (g.isEmpty()) g = PosterArt.genreOf(t.category);
        if (g == null || g.isEmpty()) g = t.series ? "TV show" : "Film";
        return g;
    }

    private LoungeView.Item resumeItem(Catalog.Title t, Resume.Point p, Catalog.Details d) {
        LoungeView.Item it = new LoungeView.Item();
        it.title = t;
        it.point = p;
        // Landscape only: the episode's still, the title's backdrop (its page's), else the picture kept where it was left;
        // with none of those its poster at the card's side on a dark ground (posterSide), the card staying wide.
        String pic = t.series && !p.picture.isEmpty() ? p.picture : landscape(t, d);
        if (pic.isEmpty()) pic = p.picture;
        it.posterSide = pic.isEmpty();
        it.picture = pic.isEmpty() ? t.poster : pic;
        it.name = t.name;
        String code = HomeScreen.episodeCode(p.subtitle), g = genres(t, null, d, 2);
        it.genre = code.isEmpty() ? g : code + " · " + g;
        it.right = p.position > 0 && p.duration > p.position ? hrsMins(p.duration - p.position) : "";
        it.progress = p.position > 0 ? p.progress() : -1f;
        return it;
    }

    /** Pure: what is left in plain words, as the family's other app has it: "2hrs 29mins", "1hr", "38mins", "1min". */
    static String hrsMins(long ms) {
        long m = Math.max(1L, (ms + 59_999L) / 60_000L), h = m / 60, r = m % 60;
        String hours = h == 0 ? "" : h + (h == 1 ? "hr" : "hrs"), mins = r == 0 ? "" : r + (r == 1 ? "min" : "mins");
        return hours.isEmpty() ? mins : mins.isEmpty() ? hours : hours + " " + mins;
    }

    /** A title's own landscape picture: its backdrop, else its page's ("" for none: never its poster). */
    private static String landscape(Catalog.Title t, Catalog.Details d) {
        String b = t.backdrop;
        if (b.isEmpty() && d != null) b = d.backdrop;
        return b == null ? "" : b;
    }

    // ---- Live now ------------------------------------------------------------------------------------------------------

    /** Live now's channels picked off the main thread, once the start's picture has settled (StartQuiet). */
    private void pickLive() {
        if (view == null || livePicking) return;
        livePicking = true;
        StartQuiet.after(() -> {
            long t0 = System.nanoTime();
            List<LiveNowRow.On> picks;
            try {
                picks = LiveNowRow.pick(tv, System.currentTimeMillis());
            } catch (RuntimeException e) {
                picks = new ArrayList<>();
            }
            Perf.ms("home.new.live", (System.nanoTime() - t0) / 1_000_000L, picks.size() + " channels");
            List<LiveNowRow.On> got = picks;
            Runnable done = () -> {
                livePicking = false;
                livePicks = got;
                livePickedAt = System.currentTimeMillis();
                showLive();
            };
            if (Exec.inline) done.run();
            else Exec.main(done);
        });
    }

    /** Live now's cards at now from the channels picked (their bars, what is next), on the main thread. */
    private void showLive() {
        if (view == null || livePicks == null) return;
        long now = System.currentTimeMillis(), until = Long.MAX_VALUE;
        Library lib = Library.get(tv);
        List<LoungeView.Item> out = new ArrayList<>();
        for (LiveNowRow.On o : livePicks) {
            Guide.Schedule s = o.s;
            int i = o.i;
            if (s.stop[i] <= now || out.size() >= ROW) continue;
            until = Math.min(until, s.stop[i]);
            LoungeView.Item it = new LoungeView.Item();
            it.channel = o.ch;
            it.schedule = s;
            it.at = i;
            String pic = ProgrammePictures.get(tv, o.ch, s, i, liveKnown);
            it.picture = pic == null || pic.isEmpty() ? ProgrammePictures.ownPicture(o.ch) : pic;
            int n = lib.number(o.ch);
            it.number = n > 0 ? String.valueOf(n) : "";
            it.genre = ChannelEdits.name(o.ch);
            it.name = s.title[i];
            it.next = i + 1 < s.start.length ? "Next " + LiveText.hm(s.start[i + 1]) + "  " + s.title[i + 1]
                    : LiveText.mins(Math.max(0, s.stop[i] - now)) + " left";
            it.progress = LiveText.progress(now, s.start[i], s.stop[i]);
            out.add(it);
        }
        liveUntil = until;
        view.set(LoungeView.LIVE, out);
        if (!out.isEmpty()) view.note("", "");
    }

    /** A programme's picture came: Live now made again, once for a burst of them. */
    private void liveAgain() {
        if (Exec.inline) {
            showLive();
            return;
        }
        if (liveAgainDue) return;
        liveAgainDue = true;
        h.postDelayed(() -> {
            liveAgainDue = false;
            showLive();
        }, 250);
    }

    // ---- the remote ---------------------------------------------------------------------------------------------------

    @Override public void focused(int area, LoungeView.Item it) {
        h.removeCallbacks(rested);
        restingOn = it;
        if (it == null || it.title == null) return;
        if (Exec.inline) rested();
        else h.postDelayed(rested, REST_MS);
    }

    /** The remote has rested on a title: its details (its genres, age, rating) and TMDB's extras (its age) read. */
    private void rested() {
        LoungeView.Item it = restingOn;
        if (it == null || it.title == null || view == null) return;
        Catalog.Title t = it.title;
        boolean spot = view.list(LoungeView.SPOT).contains(it);
        Catalog.get(tv).details(t, d -> {
            if (d == null || view == null) return;
            if (spot) spotWords(it, null, d, extrasKnown.get(t.key));
            else if (it.point != null) {
                LoungeView.Item again = resumeItem(t, it.point, d);
                it.genre = again.genre;
                // A backdrop its page gave: the card's landscape picture now.
                it.picture = again.picture;
                it.posterSide = again.posterSide;
            }
            view.refresh(it);
        });
        boolean going = it.point != null;
        if ((spot || going) && !extrasKnown.containsKey(t.key)) {
            Exec.io(() -> {
                Tmdb.Extras x = Tmdb.extras(tv, t);
                if (x == null) return;
                Runnable done = () -> {
                    if (extrasKnown.size() > 200) extrasKnown.clear();
                    extrasKnown.put(t.key, x);
                    if (view == null) return;
                    if (spot) spotWords(it, null, Catalog.get(tv).cachedDetails(t), x);
                    else it.logo = x.mark;
                    view.refresh(it);
                };
                if (Exec.inline) done.run();
                else Exec.main(done);
            });
        }
    }

    @Override public void chosen(int area, LoungeView.Item it) {
        if (it.channel != null) {
            tv.watch(it.channel);
        } else if (it.point != null) {
            tv.carryOn(it.point, false);
        } else if (it.title != null) {
            tv.openTitle(it.title);
        }
    }

    @Override public void held(int area, LoungeView.Item it) {
        if (it.channel != null) {
            // Live now's card held: Change picture for the programme on now (as Editorial's Live now).
            Guide.Schedule s = Library.get(tv).schedule(it.channel.key);
            int at = s == null ? -1 : s.at(System.currentTimeMillis());
            if (PictureScreen.can(it.channel, s, at)) tv.push(new PictureScreen(tv, it.channel, s, at));
            return;
        }
        Catalog.Title t = it.title;
        if (t == null) return;
        boolean on = MyList.toggle(tv, t.key);
        Toast.makeText(tv, on ? t.name + " added to My List" : t.name + " taken off My List", Toast.LENGTH_SHORT).show();
    }

    @Override public void go(int action) {
        switch (action) {
            case LoungeView.GO_HOME:
                view.toSpot();
                break;
            case LoungeView.GO_SEARCH:
                tv.openSearch();
                break;
            case LoungeView.GO_GUIDE:
                tv.fromHome(new GuideScreen(tv, null));
                break;
            case LoungeView.GO_SPORTS:
                tv.fromHome(new SportsScreen(tv));
                break;
            case LoungeView.GO_MYLIST:
                tv.fromHome(new MyListScreen(tv));
                break;
            case LoungeView.GO_MOVIES:
                tv.fromHome(new BrowseScreen(tv, false));
                break;
            case LoungeView.GO_SHOWS:
                tv.fromHome(new BrowseScreen(tv, true));
                break;
            case LoungeView.GO_KIDS: {
                Profiles.Profile k = kidsProfile();
                if (k != null) ProfileFlow.switchTo(tv, k, false);
                break;
            }
            case LoungeView.GO_SETTINGS:
                tv.openSettings();
                break;
            case LoungeView.GO_PROFILE:
                ProfileFlow.choose(tv);
                break;
            default:
                break;
        }
    }

    boolean key(int code) {
        return view != null && view.key(code);
    }

    void ok() {
        if (view != null) view.ok();
    }

    void okLong() {
        if (view != null) view.okLong();
    }

    /** Back: up to the bar's Home icon; on the bar, to its Home icon; there, false (the app goes to the background). */
    boolean back() {
        if (view == null) return false;
        if (view.area() != LoungeView.BAR) {
            view.toBar(true);
            return true;
        }
        if (!view.onHomeIcon()) {
            view.toBar(true);
            return true;
        }
        return false;
    }

    /** The remote into the page (the app starting, or from the shell's bar): the spotlight. */
    void fromTabs() {
        if (view == null) return;
        view.setActive(true);
        view.toSpot();
    }

    /** The remote handed over from the shell's bar: this page's own bar, on Home. */
    void toOwnBar() {
        if (view == null) return;
        view.setActive(true);
        view.toBar(true);
    }

    // ---- previews and tests ---------------------------------------------------------------------------------------------

    void previewFocus(int area, int i) {
        view.previewFocus(area, i);
    }
}
