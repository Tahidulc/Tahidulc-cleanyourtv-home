package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A programme's own pictures, looked for the same way by Homefield TV (ProgrammePictures) and the phone app (ProgArt),
 * off the main thread: the programme found in each UK guide catalogue for its channel at its time (Catalogues: the
 * channel by its name, HD, UK, regions and +1 tidied, a +1 channel as its own an hour on; the programme by its time and
 * its title together, never another programme in the same slot), then by its title, in this order:
 *
 * <pre>
 *   1 the guide's own        its {@code <icon>} or {@code <image>} (not a placeholder, not the channel's logo)
 *   2 Sky                    the episode's own picture (SkyListing; Sky's "Image unavailable" card passed over)
 *   3 Freeview               the broadcaster's picture of it (BBC, ITV, Channel 4, 5, E4, Dave, CBeebies...)
 *   4 Virgin Media           its picture by its id (pay channels too: Sky Sports, TNT Sports, Sky Cinema, Gold...)
 *   5 Sky's series           the season's, then the series' picture
 *   6 a game                 TheSportsDB's picture of the game itself (on its day, the same two sides)
 *   7 by its title           TVMaze's episode that day, TMDB's episode still (the app's own key), then the series'
 *                            picture (TMDB's backdrop, TVMaze's poster); never for a game, a live event or a bulletin
 *   8 by its keywords        (PicKeywords) the title tidied ("Live:", "S5 E3", "Special", "Xtra", the channel's name
 *                            taken off) and its key phrases: Sky's picture of a programme on the same channel that day
 *                            whose title has the same keywords, a game's own picture any day (the same two sides) and the
 *                            competition's (TheSportsDB), then TMDB and TVMaze by the show's name, most specific first;
 *                            three searches at most, every answer scored (an answer's every word one the programme has),
 *                            what was found kept by the keywords
 * </pre>
 *
 * On Sky's family (PicVersions.skyFamily: every Sky channel, Sky Sports, Sky Cinema, Sky Atlantic, Sky News... and TNT
 * Sports, BT Sport's old names too), as it comes (Automatic: PicChoice.Prefs.orderFor) Sky comes first: Sky's episode
 * picture, then Sky's series picture, then the guide's own, then the rest as above. There the programme is found in
 * Sky's schedule for the channel by its title when one agrees, else by its slot alone (Catalogues.inSlot: Sky's
 * programme starting within ten minutes of the guide's, covering most of it and its middle), as guides word sport
 * otherwise ("Premier League Football" for "Live: Arsenal v Chelsea"); never one from another slot. Elsewhere the title
 * must agree. A preset or an order of the family's own, and a picture chosen by hand, still come first.
 *
 * <p>It stops at the first of 2 to 6 it finds. Found: the pictures found, best first (one chain: each place takes the first
 * large enough for it), where the first came from, and whether to ask again later (a source couldn't be asked now). Every
 * answer is kept: the catalogues' listings by channel and day (PicFetch on disk, and small in memory), each picture
 * checked once (its answer kept on disk too, so the next start asks nothing again). Nothing is made or asked for while
 * the screens draw.
 *
 * <p>Every version of a channel the same: a channel is known by its identity (PicVersions: "Sky Sports Main Event",
 * "UK: Sky Sports Main Event FHD", its HD, UHD, 4K, ᴿᴬᵂ, backup, VIP and +1 copies one channel), and the apps give each
 * programme with the same programme on the channel's other versions (Programme.versions). Each step above is tried for
 * every version (the guide's pictures of any of them, each one's title and times in the catalogues), in one order
 * whichever version asks (Programme.all()), and with other versions a game named by any of their titles (MatchArt) comes
 * after what was found, before the app's own last resort; what is found is shared by every version (sharedKey). So a
 * version whose guide has no picture, or names the programme otherwise, shows the same picture as the rest.
 *
 * <p>Quick: find() checks Sky's and Virgin Media's pictures (a HEAD: never their "unavailable" card) before it answers;
 * quick() answers at once with what isn't known to be a card (Found.unvetted: those not checked yet), and vet() checks
 * them later, in the background, giving the programme's pictures again only when one was a card. Each catalogue's page
 * is read once at a time, and different pages (another day, another catalogue) at the same time; prefetch() reads a
 * screen's worth of them ahead, a few at once.
 */
public final class PicFinder {
    /** TMDB by the app's own client and key. */
    public interface ByTitle {
        /** TMDB's pictures of a programme: {its episode's still, its series' picture} ("" for none), null if not asked now. */
        String[] tmdb(Programme p, int season, int episode);
    }

    /** TMDB's search by words, by the app's own client and key (the keyword search: PicKeywords). */
    public interface ByKeywords {
        /**
         * TMDB's answer to search/multi for these words ({"results": [...]}); an empty answer when TMDB can't be asked at
         * all (no key), null when not now (the searches spaced out, away from the network: asked again later).
         */
        JSONObject tmdb(String words);
    }

    /**
     * A programme as the apps' guides have it, with the same programme on the channel's other versions (versions: their
     * names, titles, times and guide pictures, PicVersions), so every version of a channel finds the same picture.
     */
    public static final class Programme {
        public final String channel, group, title, desc, category, epg, logo;
        public final long start, stop;
        /** The same programme on the channel's other versions (UK:, HD, FHD, UHD, 4K, ᴿᴬᵂ, backup, VIP, +1); empty for none. */
        public final List<Programme> versions;

        public Programme(String channel, String group, String title, String desc, String category, long start, long stop, String epg,
                         String logo) {
            this(channel, group, title, desc, category, start, stop, epg, logo, Collections.emptyList());
        }

        private Programme(String channel, String group, String title, String desc, String category, long start, long stop, String epg,
                          String logo, List<Programme> versions) {
            this.channel = channel == null ? "" : channel;
            this.group = group == null ? "" : group;
            this.title = title == null ? "" : title;
            this.desc = desc == null ? "" : desc;
            this.category = category == null ? "" : category;
            this.start = start;
            this.stop = stop;
            this.epg = epg == null ? "" : epg;
            this.logo = logo == null ? "" : logo;
            this.versions = versions;
        }

        /** This programme with the same programme on the channel's other versions (each with its own name and times). */
        public Programme withVersions(List<Programme> others) {
            List<Programme> v = new ArrayList<>(others == null ? 0 : others.size());
            if (others != null) for (Programme o : others) if (o != null && o != this) v.add(o.versions.isEmpty() ? o : o.withVersions(null));
            return new Programme(channel, group, title, desc, category, start, stop, epg, logo,
                    v.isEmpty() ? Collections.<Programme>emptyList() : Collections.unmodifiableList(v));
        }

        /**
         * Pure: this programme and its versions in one order whichever version asks (a channel before its +1, then by
         * name, then by guide picture), so every version looks in the same places in the same order.
         */
        public List<Programme> all() {
            List<Programme> had = sorted;
            if (had != null) return had;
            // Worked out once (a look-up asks several times): it never changes.
            List<Programme> out = Collections.unmodifiableList(order());
            sorted = out;
            return out;
        }

        private volatile List<Programme> sorted;

        private List<Programme> order() {
            List<Programme> out = new ArrayList<>(1 + versions.size());
            out.add(this);
            out.addAll(versions);
            if (out.size() > 1) {
                java.util.Collections.sort(out, (x, y) -> {
                    int c = Integer.compare(Catalogues.plusHours(x.channel), Catalogues.plusHours(y.channel));
                    if (c == 0) c = x.channel.toLowerCase(Locale.ROOT).compareTo(y.channel.toLowerCase(Locale.ROOT));
                    if (c == 0) c = x.channel.compareTo(y.channel);
                    if (c == 0) c = x.epg.compareTo(y.epg);
                    if (c == 0) c = x.title.compareTo(y.title);
                    return c;
                });
            }
            return out;
        }
    }

    /**
     * What was found: the pictures (a chain, best first; "" for none), the first's source, whether to ask again later,
     * and (quick()) the catalogues' pictures given before they were checked (vet() checks them; empty for none).
     */
    public static final class Found {
        public final String chain, source;
        public final boolean later;
        public final List<String> unvetted;
        /** Each picture's source in the chain, as the family names them (PicChoice: "guide", "sky"...). */
        public final List<String> kinds;

        Found(String chain, String source, boolean later) {
            this(chain, source, later, Collections.emptyList(), Collections.emptyList());
        }

        Found(String chain, String source, boolean later, List<String> unvetted, List<String> kinds) {
            this.chain = chain;
            this.source = source;
            this.later = later;
            this.unvetted = unvetted.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(unvetted));
            this.kinds = kinds.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(kinds));
        }

        /** The same, checked since (nothing left to check). */
        Found vetted() {
            return new Found(chain, source, later, Collections.emptyList(), kinds);
        }
    }

    public static final String EPG = "epg", SKY = "sky", FREEVIEW = "freeview", VIRGIN = "virgin", SKY_SERIES = "sky-series",
            SPORTSDB = "sportsdb", TVMAZE = "tvmaze", TMDB = "tmdb", KEYWORDS = "keywords", NONE = "";
    /** A game's crests on their colours (drawn by the apps: MatchArt), as a source of the chain. */
    public static final String CREST = "crest";

    static final long HOUR = 3600_000L, LISTINGS_MS = 6 * HOUR, CHANNELS_MS = 7 * 24 * HOUR, TITLES_MS = 7 * 24 * HOUR, DAY_MS = 24 * HOUR;
    /** A picture checked: its answer kept this long (on disk and in memory). */
    static final long HEADS_MS = 7 * 24 * HOUR;
    /** How many catalogue pages prefetch() reads at once. */
    public static final int PREFETCH_AT_ONCE = 3;

    private final PicFetch fetch;
    private final ByTitle byTitle;
    private volatile ByKeywords byKeywords;
    private final int skyWidth, virginWidth;
    /** One lock a catalogue page (its kind and day): a page is read once at a time, different pages side by side. */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private volatile Map<String, String> skyServices, virginIds;
    private volatile long skyAt, virginAt;
    private final Map<String, Catalogues.Listing> skyDays = lru(48);
    private final Map<Long, Map<String, Catalogues.Listing>> freeviewDays = lru(2);
    private final Map<String, Map<String, Catalogues.Listing>> virginSegments = lru(5);
    private final Map<String, Boolean> heads = lru(2000);
    private final Map<String, String> titles = lru(600);
    /** Each programme's pictures as found, shared by every version of its channel (sharedKey). */
    private final Map<String, Found> shared = lru(1500);
    /** The time spent on each source and the pictures checked, for the apps' log lines (Stats.take()). */
    public final Stats stats = new Stats();
    /** Which pictures the family prefers (Settings › Programme pictures): the order every version's pictures are ranked by. */
    private volatile PicChoice.Prefs prefs = PicChoice.Prefs.DEFAULT;

    /** The family's preference (each app's Settings): what was found before let go, so it takes effect at once. */
    public void prefer(PicChoice.Prefs p) {
        PicChoice.Prefs now = p == null ? PicChoice.Prefs.DEFAULT : p;
        if (now.equals(prefs)) return;
        prefs = now;
        shared.clear();
    }

    public PicChoice.Prefs prefs() {
        return prefs;
    }

    /** TMDB's search by words for the keyword search (each app's own client and key); null: TVMaze and TheSportsDB only. */
    public void keywords(ByKeywords k) {
        byKeywords = k;
    }

    /** Where the time went (ms, summed over the threads that looked), and how many pictures were checked. */
    public static final class Stats {
        final AtomicLong sky = new AtomicLong(), freeview = new AtomicLong(), virgin = new AtomicLong(), title = new AtomicLong(),
                heads = new AtomicLong(), headMs = new AtomicLong(), found = new AtomicLong();

        /** "sky=120 freeview=40 virgin=0 title=0 heads=3/410": ms each source took, the pictures checked (and their ms); then from 0. */
        public String take() {
            return String.format(Locale.ROOT, "sky=%d freeview=%d virgin=%d title=%d heads=%d/%d", sky.getAndSet(0), freeview.getAndSet(0),
                    virgin.getAndSet(0), title.getAndSet(0), heads.getAndSet(0), headMs.getAndSet(0));
        }
    }

    /**
     * A finder keeping its pages in cacheDir (null: memory only), TMDB through byTitle (null: none), Sky's and Virgin
     * Media's pictures asked for at these widths (the TV's 640, a phone's whole panel 1280; the apps ask for each at the
     * size it is drawn: PicSources.atWidth).
     */
    public PicFinder(File cacheDir, ByTitle byTitle, int skyWidth, int virginWidth) {
        this.fetch = new PicFetch(cacheDir);
        this.byTitle = byTitle;
        this.skyWidth = skyWidth;
        this.virginWidth = virginWidth;
    }

    private static <K, V> Map<K, V> lru(int max) {
        return java.util.Collections.synchronizedMap(new LinkedHashMap<K, V>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) {
                return size() > max;
            }
        });
    }

    private Object lock(String page) {
        return locks.computeIfAbsent(page, k -> new Object());
    }

    private static long since(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    /** Android is short of memory: the listings kept in memory let go (read again from disk when wanted). */
    public void trim() {
        skyDays.clear();
        freeviewDays.clear();
        virginSegments.clear();
        heads.clear();
        shared.clear();
        locks.clear();
    }

    /** A programme's own pictures, each catalogue's picture checked first (off the main thread; asks as it needs to). */
    public Found find(Programme p) {
        return search(p, true, true);
    }

    /**
     * A programme's own pictures at once: as find(), but a catalogue's picture not checked yet is given unchecked
     * (Found.unvetted), so it can be shown now; vet() checks it later (off the main thread).
     */
    public Found quick(Programme p) {
        return search(p, false, true);
    }

    /**
     * The pictures quick() gave without checking them, checked now (a HEAD each, its answer kept): null when every one is
     * a picture (or can't be told now: what is shown stays), else the programme's pictures found again without the card
     * (off the main thread).
     */
    public Found vet(Found f, Programme p) {
        if (f == null || f.unvetted.isEmpty()) return null;
        boolean bad = false;
        for (String u : f.unvetted) {
            Boolean ok = head(u);
            if (Boolean.FALSE.equals(ok)) bad = true;
        }
        return bad ? search(p, true, false) : null;
    }

    /**
     * Pure: where a programme's pictures are shared between the versions of its channel: the channel's identity
     * (PicVersions: UK:, HD, FHD, UHD, 4K, ᴿᴬᵂ, backup, VIP and +1 left out), the programme's time on the channel itself
     * (a +1's an hour back) and its title, each taken from the first of Programme.all() so every version has the same;
     * null for a channel with no name to tell.
     */
    static String sharedKey(Programme p) {
        Programme first = p.all().get(0);
        String id = PicVersions.identity(first.channel);
        if (id.isEmpty()) return null;
        long base = first.start - Catalogues.plusHours(first.channel) * HOUR;
        return id + "|" + Math.floorDiv(base, 60_000L) + "|" + Catalogues.tidyTitle(first.title);
    }

    private Found search(Programme p, boolean vetFirst, boolean useShared) {
        String shareAt = sharedKey(p);
        if (useShared && shareAt != null) {
            // Another version of the channel found this programme's pictures already: the same ones, so every version
            // shows the same picture (one checked first when this look must check).
            Found had = shared.get(shareAt);
            if (had != null && !had.unvetted.isEmpty()) {
                // Given before it was checked: as checked since (a card found out: looked for again).
                boolean bad = false, open = false;
                for (String u : had.unvetted) {
                    Boolean ok = known(u);
                    if (ok == null) open = true;
                    else if (!ok) bad = true;
                }
                if (bad || open && vetFirst) {
                    had = null;
                } else if (!open) {
                    had = had.vetted();
                    shared.put(shareAt, had);
                }
            }
            if (had != null) return had;
        }
        Found f = searchAll(p, vetFirst);
        if (shareAt != null && !f.later) shared.put(shareAt, f);
        return f;
    }

    private Found searchAll(Programme p, boolean vetFirst) {
        List<Programme> all = p.all();
        String key = PicVersions.identity(p.channel);
        Gather g = new Gather(p, all, key, vetFirst, false);
        List<String> out = new ArrayList<>(4), kinds = new ArrayList<>(4);
        String source = NONE;
        boolean paid = false;
        // Every source in the family's order (PicChoice.Prefs: as it comes, the guide's first, Sky's episode and series
        // pictures before it on Sky's family), every version's pictures of each together: the best by its source,
        // whichever version asks. The places that are asked (the catalogues, a game's, the title's) stop at the first
        // that has one.
        List<String> order = prefs.orderFor(key);
        for (int k = 0; k < order.size(); k++) {
            String src = order.get(k);
            boolean asks = asks(src);
            if (asks && paid) {
                // A game's crests are drawn, not asked for: still in their place.
                String c = PicChoice.MATCH.equals(src) ? g.crest() : null;
                if (c != null && !out.contains(c)) {
                    out.add(c);
                    kinds.add(PicChoice.MATCH);
                }
                continue;
            }
            // The generic picture last: each app's own last resort is that already.
            if (PicChoice.GENERIC.equals(src) && k == order.size() - 1) continue;
            List<String[]> got = g.of(src);
            for (String[] u : got) {
                if (out.contains(u[0])) continue;
                out.add(u[0]);
                kinds.add(PicChoice.sourceOf(u[1]));
                if (source.equals(NONE)) source = u[1];
            }
            if (asks && g.found(src)) paid = true;
        }
        // Only those used are left to check (those passed over were known cards).
        g.unvetted.retainAll(out);
        int at = g.crest() == null ? -1 : out.indexOf(g.crest());
        if (at > 0 && p.versions.isEmpty()) {
            // One version: its game's crests are the app's own last resort already (unless preferred first).
            out.remove(at);
            kinds.remove(at);
        }
        return new Found(PicSources.chain(out.toArray(new String[0])), source, g.later, g.unvetted, kinds);
    }

    /** Whether a source is asked of the network (a catalogue, a game's picture, the title's): the first found is used. */
    private static boolean asks(String src) {
        return !PicChoice.GUIDE.equals(src) && !PicChoice.GENERIC.equals(src);
    }

    /**
     * Every picture found for a programme on every version of its channel, by source (PicChoice's), each checked first
     * (off the main thread): what the family chooses from (Change picture), best first in their order.
     */
    public List<Candidate> candidates(Programme p) {
        List<Programme> all = p.all();
        String key = PicVersions.identity(p.channel);
        Gather g = new Gather(p, all, key, true, true);
        List<Candidate> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String src : prefs.orderFor(key)) {
            for (String[] u : g.of(src)) {
                if (seen.contains(u[0])) continue;
                seen.add(u[0]);
                out.add(new Candidate(u[0], PicChoice.sourceOf(u[1])));
            }
        }
        return out;
    }

    /** One picture the family may choose: its address and its source (PicChoice's: "guide", "sky"...). */
    public static final class Candidate {
        public final String url, source;

        public Candidate(String url, String source) {
            this.url = url;
            this.source = source;
        }

        @Override public String toString() {
            return source + " " + url;
        }
    }

    /**
     * One look's sources, each asked once and only when its turn comes (every: every picture of every version, for the
     * family to choose from; else the first each source has, as the screens want). Each picture with its finder source.
     */
    private final class Gather {
        final Programme p;
        final List<Programme> all;
        final String key;
        final boolean vetFirst, every;
        final List<String> unvetted = new ArrayList<>(2);
        final Map<String, List<String[]>> got = new java.util.HashMap<>();
        boolean later;
        private String crest;
        private boolean crestKnown;
        private List<String[]> skies;

        Gather(Programme p, List<Programme> all, String key, boolean vetFirst, boolean every) {
            this.p = p;
            this.all = all;
            this.key = key;
            this.vetFirst = vetFirst;
            this.every = every;
        }

        /** Whether a source gave a picture of the programme itself (a game's crests are drawn, not found). */
        boolean found(String src) {
            List<String[]> l = got.get(src);
            if (l == null) return false;
            for (String[] u : l) if (!u[0].equals(crest())) return true;
            return false;
        }

        List<String[]> of(String src) {
            List<String[]> had = got.get(src);
            if (had != null) return had;
            List<String[]> out = new ArrayList<>(2);
            long t0 = System.nanoTime();
            switch (src) {
                case PicChoice.GUIDE:
                    // The guide's own picture of the programme: this version's, or another version's of the same programme.
                    for (Programme v : all) if (usable(v.epg, v)) add(out, v.epg, EPG);
                    break;
                case PicChoice.SKY:
                    for (String[] sky : skies()) {
                        if (accept(sky[0], p, vetFirst, unvetted)) {
                            add(out, sky[0], SKY);
                            if (!every) break;
                        }
                    }
                    stats.sky.addAndGet(since(t0));
                    break;
                case PicChoice.FREEVIEW:
                    for (Programme v : all) {
                        long shift = Catalogues.plusHours(v.channel) * HOUR;
                        String f = freeview(key, v.start - shift, v.stop - shift, v.title, p);
                        if (!f.isEmpty()) {
                            add(out, f, FREEVIEW);
                            if (!every) break;
                        }
                    }
                    stats.freeview.addAndGet(since(t0));
                    break;
                case PicChoice.VIRGIN:
                    for (Programme v : all) {
                        long shift = Catalogues.plusHours(v.channel) * HOUR;
                        String f = virgin(key, v.start - shift, v.stop - shift, v.title, p, vetFirst, unvetted);
                        if (!f.isEmpty()) {
                            add(out, f, VIRGIN);
                            if (!every) break;
                        }
                    }
                    stats.virgin.addAndGet(since(t0));
                    break;
                case PicChoice.SERIES:
                    series:
                    for (String[] sky : skies()) {
                        for (int i = 1; i < sky.length; i++) {
                            if (accept(sky[i], p, vetFirst, unvetted)) {
                                add(out, sky[i], SKY_SERIES);
                                if (!every) break series;
                            }
                        }
                    }
                    stats.sky.addAndGet(since(t0));
                    break;
                case PicChoice.MATCH:
                    match(out);
                    stats.title.addAndGet(since(t0));
                    break;
                case PicChoice.TITLE:
                    title(out);
                    stats.title.addAndGet(since(t0));
                    break;
                case PicChoice.KEYWORDS:
                    boolean[] wait = new boolean[1];
                    for (PicKeywords.Hit h : keywordHits(p, all, null, every, wait)) {
                        if (accept(h.url, p, vetFirst, unvetted)) {
                            add(out, h.url, KEYWORDS);
                            if (!every) break;
                        }
                    }
                    if (wait[0]) later = true;
                    stats.title.addAndGet(since(t0));
                    break;
                default:
                    // The generic picture: the programme's kind's (football, news, film, kids...), drawn by the apps.
                    for (Programme v : all) {
                        String kind = PicSources.kindOf(v.channel, v.group, v.title, v.desc, v.category);
                        if (kind != null) {
                            add(out, PicSources.genre(kind), NONE);
                            break;
                        }
                    }
                    break;
            }
            got.put(src, out);
            return out;
        }

        private void add(List<String[]> out, String url, String source) {
            for (String[] u : out) if (u[0].equals(url)) return;
            out.add(new String[]{url, source});
        }

        /**
         * Sky's pictures of the programme on each version (episode, season, series), each version's title and times tried;
         * on Sky's family, when no version's title agrees with Sky's, the programme in each version's slot on Sky's
         * schedule for the channel (the guide words a game or a show otherwise: "Premier League Football" for "Live:
         * Arsenal v Chelsea"), never one from another slot.
         */
        private List<String[]> skies() {
            if (skies != null) return skies;
            List<String[]> out = new ArrayList<>(2);
            for (int pass = 0; pass < 2 && out.isEmpty(); pass++) {
                boolean bySlot = pass == 1;
                if (bySlot && !skyChannel(key)) break;
                for (Programme v : all) {
                    long shift = Catalogues.plusHours(v.channel) * HOUR;
                    String[] sky = skyPictures(key, v.start - shift, v.stop - shift, v.title, bySlot);
                    if (sky.length > 0) out.add(sky);
                }
            }
            skies = out;
            return out;
        }

        /** A game: TheSportsDB's picture of it (on its day, the same two sides), then its clubs' crests on their colours. */
        private void match(List<String[]> out) {
            String[] sides = null;
            Programme game = p;
            for (Programme v : all) {
                sides = PicSources.sides(v.title);
                if (sides != null) {
                    game = v;
                    break;
                }
            }
            if (sides != null) {
                String f = sportsdb(sides[0], sides[1], game.start - Catalogues.plusHours(game.channel) * HOUR);
                if (!f.isEmpty()) add(out, f, SPORTSDB);
            }
            if (crest() != null) add(out, crest, CREST);
        }

        /** The game's crests on their colours (MatchArt), named by any version's title; null for none. Drawn, not asked. */
        String crest() {
            if (crestKnown) return crest;
            crestKnown = true;
            for (Programme v : all) {
                String kind = PicSources.kindOf(v.channel, v.group, v.title, v.desc, v.category);
                String c = PicSources.fixtureOf(v.title, PicSources.sporting(kind));
                if (c != null) {
                    crest = c;
                    break;
                }
            }
            return crest;
        }

        /** By its title (the first version whose title is worth it): the episode's own picture first, then the series'. */
        private void title(List<String[]> out) {
            for (Programme v : all) {
                String kind = PicSources.kindOf(v.channel, v.group, v.title, v.desc, v.category);
                if (!PicQuery.worth(v.title, v.channel, kind)) continue;
                String name = PicQuery.name(v.title);
                int[] se = PicQuery.episode(v.title, v.desc);
                String[] maze = tvmaze(name, v.start);
                String[] tmdb = byTitle == null ? new String[]{"", ""} : byTitle.tmdb(v, se[0], se[1]);
                if (tmdb == null) {
                    later = true;
                    tmdb = new String[]{"", ""};
                }
                String[] order = {maze[1], tmdb[0], tmdb.length > 1 ? tmdb[1] : "", maze[0]};
                String[] src = {TVMAZE, TMDB, TMDB, TVMAZE};
                for (int i = 0; i < order.length; i++) if (usable(order[i], p)) add(out, order[i], src[i]);
                return;
            }
        }
    }

    /**
     * Pure: whether a channel (its key: Catalogues.channelKey, or its identity) is one of Sky's family (PicVersions.
     * skyFamilyKey: every Sky channel, and TNT Sports): its programmes take Sky's pictures before the guide's own as it
     * comes (Automatic), and are found in Sky's schedule by their slot.
     */
    public static boolean skyChannel(String key) {
        return PicVersions.skyFamilyKey(key);
    }

    /**
     * Pure: the version of the way a channel's programmes are looked for, the end of the apps' kept keys: "v4" on Sky's
     * family (Sky's pictures first, matched by slot: what was kept before is looked for again once), "v3" elsewhere.
     */
    public static String keptVersion(String channel) {
        return PicVersions.skyFamily(channel) ? "v4" : "v3";
    }

    /** Whether an address may be a programme's picture: not a known placeholder, not the channel's logo. */
    private static boolean usable(String url, Programme p) {
        return url != null && !url.isEmpty() && (url.startsWith("http") || url.startsWith("file:")) && !PicVet.placeholderUrl(url)
                && !PicVet.logo(url, p.logo);
    }

    /**
     * A catalogue's picture taken: usable, and a picture as checked before; one not checked yet is checked now (vetFirst),
     * else taken as it is and noted in unvetted (checked later: vet()).
     */
    private boolean accept(String url, Programme p, boolean vetFirst, List<String> unvetted) {
        if (!usable(url, p)) return false;
        Boolean known = known(url);
        if (known != null) return known;
        if (vetFirst) return checked(url, p);
        unvetted.add(url);
        return true;
    }

    /** Whether a picture was found to be one before (in memory, else on disk), without asking; null when not known. */
    private Boolean known(String url) {
        Boolean had = heads.get(url);
        if (had != null) return had;
        had = fetch.keptHead(url, HEADS_MS);
        if (had != null) heads.put(url, had);
        return had;
    }

    /** A picture checked once (a HEAD: a JPEG or WebP, never a placeholder card), and usable. */
    private boolean checked(String url, Programme p) {
        if (!usable(url, p)) return false;
        Boolean ok = head(url);
        return Boolean.TRUE.equals(ok);
    }

    /** A picture's HEAD, its answer kept (memory and disk); null when it can't be told now (nothing kept then). */
    private Boolean head(String url) {
        Boolean had = known(url);
        if (had != null) return had;
        long t0 = System.nanoTime();
        Boolean ok = fetch.head(url);
        stats.heads.incrementAndGet();
        stats.headMs.addAndGet(since(t0));
        if (ok != null) heads.put(url, ok);
        return ok;
    }

    // ---- reading the catalogues ahead --------------------------------------------------------------------------------

    private static final ExecutorService PREFETCH = new ThreadPoolExecutor(PREFETCH_AT_ONCE, PREFETCH_AT_ONCE, 20, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), r -> {
                Thread t = new Thread(r, "pic-catalogues");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            });

    static {
        ((ThreadPoolExecutor) PREFETCH).allowCoreThreadTimeOut(true);
    }

    /**
     * The catalogues' pages a guide screen (those channels, from to to) needs, read now, PREFETCH_AT_ONCE at a time
     * (each kept on disk with its own time: listings hours, the lists of channels a week): Sky's and Virgin Media's lists,
     * Freeview's days, Virgin Media's segments, then each channel's day on Sky. Waits for them (off the main thread).
     */
    public void prefetch(Collection<String> channels, long from, long to) {
        List<Future<?>> all = new ArrayList<>();
        all.add(PREFETCH.submit(this::skyServices));
        all.add(PREFETCH.submit(this::virginIds));
        for (long day = Catalogues.dayStart(from); day <= Catalogues.dayStart(to); day += 86_400L) {
            long d = day;
            all.add(PREFETCH.submit(() -> freeviewDay(d)));
        }
        for (long t = Math.floorDiv(from, 6 * HOUR) * 6 * HOUR; t < to; t += 6 * HOUR) {
            String stamp = Catalogues.virginSegment(t);
            all.add(PREFETCH.submit(() -> virginSegment(stamp)));
        }
        waitFor(all);
        all.clear();
        Map<String, String> s = skyServices();
        java.util.Set<String> asked = new java.util.HashSet<>();
        for (String ch : channels) {
            String key = PicVersions.identity(ch);
            long shift = Catalogues.plusHours(ch) * HOUR;
            String sid = s.get(SkyListing.keyOf(key));
            if (sid == null) continue;
            for (String date : days(from - shift, to - shift)) {
                if (asked.add(sid + "|" + date)) all.add(PREFETCH.submit(() -> skyDay(sid, date)));
            }
        }
        waitFor(all);
    }

    private static void waitFor(List<Future<?>> all) {
        for (Future<?> f : all) {
            try {
                f.get(60, TimeUnit.SECONDS);
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    return;
                }
                // that page asked for again when it is wanted
            }
        }
    }

    // ---- Sky ---------------------------------------------------------------------------------------------------------

    /**
     * Sky's pictures of the programme (episode, season, series), none when Sky doesn't have it: by its time and title
     * together (Catalogues.match), or (bySlot, for Sky's family) by its slot alone (Catalogues.inSlot: the same start
     * within ten minutes, most of it covered, its middle on), whatever the guide calls it.
     */
    String[] skyPictures(String key, long a, long b, String title, boolean bySlot) {
        Map<String, String> s = skyServices();
        String sid = s.get(SkyListing.keyOf(key));
        if (sid == null) return new String[0];
        String[] out = new String[0];
        for (String date : days(a, b)) {
            Catalogues.Listing l = skyDay(sid, date);
            int i = bySlot ? Catalogues.inSlot(l, a, b) : Catalogues.match(l, a, b, title);
            if (i >= 0) return SkyListing.pictures(l.pic[i], skyWidth);
        }
        return out;
    }

    /** A catalogue's list of channels kept in memory: while it has any, or for ten minutes after one came back empty. */
    private static boolean fresh(Map<String, String> m, long at) {
        return m != null && (!m.isEmpty() || System.currentTimeMillis() - at < 10 * 60_000L);
    }

    private Map<String, String> skyServices() {
        Map<String, String> had = skyServices;
        if (fresh(had, skyAt)) return had;
        synchronized (lock("sky-services")) {
            had = skyServices;
            if (fresh(had, skyAt)) return had;
            String json = fetch.text(SkyListing.SERVICES, CHANNELS_MS);
            Map<String, String> m = json == null ? new java.util.HashMap<>() : SkyListing.services(json, Catalogues::channelKey);
            skyAt = System.currentTimeMillis();
            skyServices = m;
            return m;
        }
    }

    private Catalogues.Listing skyDay(String sid, String date) {
        String k = sid + "|" + date;
        Catalogues.Listing had = skyDays.get(k);
        if (had != null) return had;
        synchronized (lock("sky|" + k)) {
            had = skyDays.get(k);
            if (had != null) return had;
            String json = fetch.text(String.format(SkyListing.SCHEDULE, date, sid), LISTINGS_MS);
            JSONArray ev = json == null ? new JSONArray() : SkyListing.events(json, sid);
            Catalogues.Listing l = SkyListing.listing(ev);
            skyDays.put(k, l);
            return l;
        }
    }

    /** Pure: the days (UTC, "20261125") a programme from a to b is listed on. */
    static List<String> days(long a, long b) {
        List<String> out = new ArrayList<>(2);
        for (long t = a; ; t += DAY_MS) {
            long at = Math.min(t, Math.max(a, b - 1));
            java.time.LocalDate d = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).toLocalDate();
            String s = String.format(Locale.ROOT, "%04d%02d%02d", d.getYear(), d.getMonthValue(), d.getDayOfMonth());
            if (!out.contains(s)) out.add(s);
            if (at >= Math.max(a, b - 1)) break;
        }
        return out;
    }

    // ---- Freeview and Virgin Media -----------------------------------------------------------------------------------

    private String freeview(String key, long a, long b, String title, Programme p) {
        for (long day : new long[]{Catalogues.dayStart(a), Catalogues.dayStart(Math.max(a, b - 1))}) {
            Map<String, Catalogues.Listing> m = freeviewDay(day);
            Catalogues.Listing l = m.get(key);
            int i = Catalogues.match(l, a, b, title);
            if (i >= 0 && usable(l.pic[i], p)) return l.pic[i];
        }
        return "";
    }

    private Map<String, Catalogues.Listing> freeviewDay(long day) {
        Map<String, Catalogues.Listing> had = freeviewDays.get(day);
        if (had != null) return had;
        synchronized (lock("freeview|" + day)) {
            had = freeviewDays.get(day);
            if (had != null) return had;
            String json = fetch.text(String.format(Locale.ROOT, Catalogues.FREEVIEW, day), LISTINGS_MS);
            Map<String, Catalogues.Listing> raw = json == null ? new java.util.HashMap<>() : Catalogues.freeview(json);
            // By the channels' own keys (Freeview's "BBC ONE Lon", "U&Dave"), the family's region or London first.
            Map<String, String> names = new java.util.HashMap<>();
            for (String n : raw.keySet()) names.put(n, n);
            Map<String, Catalogues.Listing> out = new java.util.HashMap<>();
            for (Map.Entry<String, String> e : Catalogues.byKey(names).entrySet()) out.put(e.getKey(), raw.get(e.getValue()));
            freeviewDays.put(day, out);
            return out;
        }
    }

    private String virgin(String key, long a, long b, String title, Programme p, boolean vetFirst, List<String> unvetted) {
        String id = virginIds().get(key);
        if (id == null) return "";
        String[] segs = {Catalogues.virginSegment(a), Catalogues.virginSegment(Math.max(a, b - 1))};
        for (int s = 0; s < segs.length; s++) {
            if (s == 1 && segs[1].equals(segs[0])) break;
            Catalogues.Listing l = virginSegment(segs[s]).get(id);
            int i = Catalogues.match(l, a, b, title);
            if (i >= 0) {
                String u = Catalogues.virginImage(l.pic[i], virginWidth);
                return accept(u, p, vetFirst, unvetted) ? u : "";
            }
        }
        return "";
    }

    private Map<String, String> virginIds() {
        Map<String, String> had = virginIds;
        if (fresh(had, virginAt)) return had;
        synchronized (lock("virgin-channels")) {
            had = virginIds;
            if (fresh(had, virginAt)) return had;
            String json = fetch.text(Catalogues.VIRGIN_CHANNELS, CHANNELS_MS);
            Map<String, String> m = json == null ? new java.util.HashMap<>() : Catalogues.byKey(Catalogues.virginChannels(json));
            virginAt = System.currentTimeMillis();
            virginIds = m;
            return m;
        }
    }

    private Map<String, Catalogues.Listing> virginSegment(String stamp) {
        Map<String, Catalogues.Listing> had = virginSegments.get(stamp);
        if (had != null) return had;
        synchronized (lock("virgin|" + stamp)) {
            had = virginSegments.get(stamp);
            if (had != null) return had;
            String json = fetch.text(String.format(Catalogues.VIRGIN_SEGMENT, stamp), LISTINGS_MS);
            Map<String, Catalogues.Listing> m = json == null ? new java.util.HashMap<>() : Catalogues.virgin(json);
            virginSegments.put(stamp, m);
            return m;
        }
    }

    // ---- by keywords -------------------------------------------------------------------------------------------------

    /**
     * Pure: what Change picture's Search by keywords starts with: the programme's title tidied (PicKeywords.clean: no
     * "Live:", no "S5 E3", no "Special", the channel's name taken off).
     */
    public static String keywordsOf(Programme p) {
        if (p == null) return "";
        String w = PicKeywords.clean(p.title, p.channel);
        return w.isEmpty() ? p.title.trim() : w;
    }

    /**
     * The pictures found by the family's own words (Change picture's Search by keywords; off the main thread): every
     * answer that fits them (PicKeywords.score, looser than the app's own), best first, each checked; a few searches at
     * most, each answer kept.
     */
    public List<Candidate> searchKeywords(Programme p, String words) {
        List<Candidate> out = new ArrayList<>();
        if (p == null || words == null || words.trim().isEmpty()) return out;
        List<String> seen = new ArrayList<>();
        for (PicKeywords.Hit h : keywordHits(p, p.all(), words, true, new boolean[1])) {
            if (seen.contains(h.url) || !checked(h.url, p)) continue;
            seen.add(h.url);
            out.add(new Candidate(h.url, PicChoice.KEYWORDS));
            if (out.size() >= 12) break;
        }
        return out;
    }

    /**
     * A programme's pictures by its keywords (typed: the family's own words instead), best first: Sky's picture of a
     * programme on the same channel that day with the same keywords (no search: Sky's day is read for its own step), then
     * the searches, most specific first, at most PicKeywords.MOST_ASKED (by hand MOST_ASKED_BY_HAND), stopping at the
     * first that fits unless every. What the searches found is kept by the keywords (another programme with the same
     * keywords asks nothing); later[0] set when TMDB couldn't be asked now (nothing kept then).
     */
    List<PicKeywords.Hit> keywordHits(Programme p, List<Programme> all, String typed, boolean every, boolean[] later) {
        boolean byHand = typed != null;
        float least = byHand ? PicKeywords.BY_HAND : PicKeywords.AUTO;
        List<PicKeywords.Hit> out = new ArrayList<>();
        PicKeywords.Keys k = null;
        Programme from = p;
        if (byHand) {
            k = PicKeywords.typed(typed, p.desc);
        } else {
            for (Programme v : all) {
                String kind = PicSources.kindOf(v.channel, v.group, v.title, v.desc, v.category);
                PicKeywords.Keys kv = PicKeywords.of(v.title, v.desc, v.channel, kind);
                if (!kv.isEmpty()) {
                    k = kv;
                    from = v;
                    break;
                }
            }
        }
        if (k == null || k.isEmpty()) return out;
        long at = from.start - Catalogues.plusHours(from.channel) * HOUR;
        // Sky's day for the channel: another of its programmes with the same keywords (asked for its own step already).
        if (!byHand && !k.queries.isEmpty()) {
            for (PicKeywords.Hit h : skyByKeywords(PicVersions.identity(from.channel), at, from.stop - Catalogues.plusHours(from.channel) * HOUR,
                    k, least, from.title)) {
                out.add(h);
                if (!every) return out;
            }
        }
        String cacheKey = "kw|" + (byHand ? "h|" : "a|") + k.cacheKey();
        String had = titles.get(cacheKey);
        if (had != null) {
            for (String line : had.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) out.add(new PicKeywords.Hit(line.substring(0, tab), "", line.substring(tab + 1), 1f));
            }
            return out;
        }
        int most = byHand ? PicKeywords.MOST_ASKED_BY_HAND : PicKeywords.MOST_ASKED, asked = 0;
        List<PicKeywords.Hit> found = new ArrayList<>();
        boolean wait = false;
        // A game: its own picture any day (the same two sides), then the competition's.
        if (k.sides != null && asked < most) {
            asked++;
            String q = Catalogues.sportsdbQuery(k.sides[0], k.sides[1]);
            String json = fetch.text(String.format(Catalogues.SPORTSDB_EVENTS, enc(q)), DAY_MS);
            if (json != null) found.addAll(PicKeywords.events(json, k.sides[0], k.sides[1], at));
        }
        for (String league : k.leagues) {
            if (asked >= most || !every && !found.isEmpty()) break;
            asked++;
            String json = fetch.text(String.format(PicKeywords.SPORTSDB_LEAGUE, league), TITLES_MS);
            if (json != null) {
                List<PicKeywords.Hit> l = PicKeywords.league(json);
                found.addAll(every ? l : l.subList(0, Math.min(1, l.size())));
            }
        }
        // By the show's name, most specific first: TMDB (the app's key), then TVMaze.
        ByKeywords tmdb = byKeywords;
        // The title search asked TMDB for the title's own name already: not asked again by the same words.
        String titled = "";
        if (!byHand) {
            String kind = PicSources.kindOf(from.channel, from.group, from.title, from.desc, from.category);
            if (PicQuery.worth(from.title, from.channel, kind)) titled = PicQuery.norm(PicQuery.name(from.title));
        }
        for (String q : k.queries) {
            if (asked >= most || !every && !found.isEmpty()) break;
            if (tmdb != null && !PicQuery.norm(q).equals(titled)) {
                asked++;
                JSONObject j = tmdb.tmdb(q);
                if (j == null) wait = true;
                else found.addAll(PicKeywords.tmdb(j, q, k.support, byHand));
            }
            if (asked >= most || !every && best(found, least) != null) break;
            asked++;
            String json = fetch.text(String.format(PicKeywords.TVMAZE_SEARCH, enc(q)), TITLES_MS);
            if (json != null) found.addAll(PicKeywords.tvmaze(json, q, k.support, byHand));
        }
        StringBuilder keep = new StringBuilder();
        for (PicKeywords.Hit h : found) {
            if (h.score < least || !usable(h.url, from)) continue;
            out.add(h);
            keep.append(h.url).append('\t').append(h.from).append('\n');
        }
        if (!wait) titles.put(cacheKey, keep.toString());
        later[0] |= wait;
        return out;
    }

    private static PicKeywords.Hit best(List<PicKeywords.Hit> hits, float least) {
        for (PicKeywords.Hit h : hits) if (h.score >= least) return h;
        return null;
    }

    /**
     * Sky's pictures of the programmes on the channel's day (around the programme's time) whose titles have its keywords
     * (PicKeywords.score both ways: "UCL Goals Show" at 10pm for "Live: UCL Goals Show Xtra" at 7pm; never a companion,
     * "Harbour Extra" for "Harbour"), nearest first.
     */
    private List<PicKeywords.Hit> skyByKeywords(String key, long a, long b, PicKeywords.Keys k, float least, String title) {
        List<PicKeywords.Hit> out = new ArrayList<>();
        String sid = skyServices().get(SkyListing.keyOf(key));
        if (sid == null) return out;
        String q = k.queries.get(0);
        List<Long> gaps = new ArrayList<>();
        for (String date : days(a, b)) {
            Catalogues.Listing l = skyDay(sid, date);
            for (int i = 0; l != null && i < l.title.length; i++) {
                // "Harbour Extra" is another programme than "Harbour".
                if (PicKeywords.companion(l.title[i], title)) continue;
                String other = PicKeywords.clean(l.title[i], key);
                float sc = Math.min(PicKeywords.score(other, q, k.support, false),
                        PicKeywords.score(q, other, new java.util.HashSet<>(PicKeywords.tokens(other)), false));
                if (sc < least) continue;
                String[] pics = SkyListing.pictures(l.pic[i], skyWidth);
                if (pics.length == 0) continue;
                long gap = Math.abs(l.start[i] - a);
                int at = 0;
                while (at < gaps.size() && gaps.get(at) <= gap) at++;
                gaps.add(at, gap);
                out.add(at, new PicKeywords.Hit(pics[0], l.title[i], SKY, sc));
            }
        }
        return out;
    }

    // ---- by title and by game ----------------------------------------------------------------------------------------

    /** TVMaze's {show's picture, the episode's on the day} for a name ("" for none). */
    private String[] tvmaze(String name, long at) {
        String k = "maze|" + PicQuery.norm(name);
        String had = titles.get(k);
        String[] show;
        if (had == null) {
            String json = fetch.text(String.format(Catalogues.TVMAZE_SHOW, enc(name)), TITLES_MS);
            show = json == null ? null : Catalogues.tvmazeShow(json, name);
            titles.put(k, show == null ? "" : show[0] + " " + show[1]);
        } else {
            int sp = had.indexOf(' ');
            show = had.isEmpty() || sp < 0 ? null : new String[]{had.substring(0, sp), had.substring(sp + 1)};
        }
        if (show == null) return new String[]{"", ""};
        String ep = "";
        try {
            int id = Integer.parseInt(show[0]);
            String date = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString();
            String json = fetch.text(String.format(Locale.ROOT, Catalogues.TVMAZE_DAY, id, date), DAY_MS);
            ep = json == null ? "" : Catalogues.tvmazeEpisode(json, at);
        } catch (NumberFormatException e) {
            ep = "";
        }
        return new String[]{show[1], ep};
    }

    /** TheSportsDB's picture of a game between two sides on its day ("" for none). */
    private String sportsdb(String home, String away, long at) {
        String q = Catalogues.sportsdbQuery(home, away);
        String k = "tsdb|" + q + "|" + Math.floorDiv(at, DAY_MS);
        String had = titles.get(k);
        if (had != null) return had;
        String json = fetch.text(String.format(Catalogues.SPORTSDB_EVENTS, enc(q)), DAY_MS);
        String t = json == null ? "" : Catalogues.sportsdbThumb(json, home, away, at);
        titles.put(k, t);
        return t;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }
}
