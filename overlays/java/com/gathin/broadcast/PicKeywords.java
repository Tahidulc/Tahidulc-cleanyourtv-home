package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A programme's picture looked for by its keywords, when its exact title finds nothing (PicFinder's step after the title
 * search, and Change picture's Search by keywords), the same in Homefield TV and the phone app, pure: the title tidied
 * of what isn't its name ("Live:", "LIVE", "New:", "(HD)", "S5 E3", "Special", "Xtra", a year, the channel's own name,
 * punctuation), its key phrases (the show's name, the part before a colon, a game's two sides "X v Y", the competition
 * or sport it names, the names in its description), the searches made of them, most specific first (TMDB and TVMaze by
 * the show's name, TheSportsDB by the game and by the competition), and each answer scored against the keywords so a
 * picture of another show is never taken: every word of the answer's name must be one the programme has (its title or
 * its description's names), and most of the keywords must be in the answer's name.
 *
 * <pre>
 *   Live: UCL Goals Show Xtra                       "UCL Goals Show", the Champions League's own picture
 *   Premier League Football: Arsenal v Chelsea      the game Arsenal v Chelsea (TheSportsDB), else the Premier League's
 *   The Big Bang Theory - S5 E3                     "The Big Bang Theory" (never "The Big Bang")
 *   Ski Sunday Special                              "Ski Sunday"
 * </pre>
 */
public final class PicKeywords {
    private PicKeywords() {}

    /** TVMaze's search by words (several shows, each with its score). */
    public static final String TVMAZE_SEARCH = "https://api.tvmaze.com/search/shows?q=%s";
    /** TheSportsDB's competition by its id (its pictures: fanart 16:9), with its free public test key ("123"). */
    public static final String SPORTSDB_LEAGUE = "https://www.thesportsdb.com/api/v1/json/123/lookupleague.php?id=%s";
    /** TMDB's pictures at the width the apps' programme pictures use. */
    public static final String TMDB_IMAGES = "https://image.tmdb.org/t/p/w780";
    /** The most searches one programme asks for (its keywords' answers are kept: asked once). */
    public static final int MOST_ASKED = 3, MOST_ASKED_BY_HAND = 5;
    /** How alike an answer must be: looked for by the app, and typed by the family (Change picture). */
    public static final float AUTO = 0.75f, BY_HAND = 0.5f;

    private static final Pattern LEAD = Pattern.compile("(?i)^\\s*(?:live|new|premiere|film|movie|brand new|tv premiere|"
            + "sky cinema premiere|season premiere|series premiere|repeat|catch up|exclusive|first on \\w+)\\s*[:\\-–|]\\s*");
    /** A guide's "LIVE Premier League" (in capitals: "Live at the Apollo" is a name). */
    private static final Pattern LEAD_CAPS = Pattern.compile("^\\s*LIVE\\s+(?=\\p{L})");
    private static final Pattern BRACKETS = Pattern.compile("\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}");
    private static final Pattern EPISODE = Pattern.compile("(?i)\\b(?:s|series|season)\\s*\\.?\\s*\\d{1,2}\\s*[,:/-]?\\s*"
            + "(?:e|ep|episode)\\s*\\.?\\s*\\d{1,3}\\b|\\b(?:series|season|episode|ep|part|pt)\\.?\\s*\\d{1,3}\\b|\\b\\d{1,2}/\\d{1,2}\\b");
    private static final Pattern YEAR = Pattern.compile("\\b(?:19|20)\\d{2}\\b");
    private static final Pattern TAIL_NOISE = Pattern.compile("(?i)[\\s:\\-–|,.]*\\b(?:special|specials|xtra|extra|live|hd|uhd|fhd|sd|4k|"
            + "uncut|repeat|omnibus|highlights)\\b[\\s:\\-–|,.!]*$");
    private static final Pattern SEPARATOR = Pattern.compile("\\s*(?::|\\s[-–|]\\s)\\s*");
    private static final Pattern EDGES = Pattern.compile("^[\\s:\\-–|,.!?'\"]+|[\\s:\\-–|,.!?'\"]+$");
    private static final Pattern BULLETIN = Pattern.compile("(?i)\\b(?:news|headlines|bulletin|weather)\\b");
    private static final Pattern NOT_A_PROGRAMME = Pattern.compile("(?i)^(?:the )?(?:news|weather|close|closedown|off air|"
            + "teleshopping|shopping|to be announced|tba|tbc|no information|no programme information|programmes start soon|"
            + "programmes resume|paid programming|adverts?|film|movie|live|sport|sports|football|coverage|live coverage|"
            + "highlights|tv shop|[^a-z0-9]*)$");

    /** Words that never tell one programme from another (both sides set them aside). */
    static final Set<String> STOP = new HashSet<>(Arrays.asList("the", "a", "an", "of", "and", "in", "on", "at", "to", "for", "with",
            "from", "by", "v", "vs", "versus", "is", "its"));
    /** Words a guide adds to a title that aren't its name (set aside both sides too). */
    static final Set<String> NOISE = new HashSet<>(Arrays.asList("live", "new", "hd", "uhd", "fhd", "sd", "4k", "special", "specials",
            "xtra", "extra", "episode", "ep", "series", "season", "part", "repeat", "premiere", "film", "movie", "uncut", "omnibus",
            "uk", "us", "usa", "gb", "tv"));

    /**
     * Words a guide adds to a show's name for one airing ("Countryfile Winter Special", "The One Show: Christmas"): an
     * answer need not have them (they still may not be its own words unless the programme has them).
     */
    static final Set<String> ASIDE = new HashSet<>(Arrays.asList("christmas", "xmas", "festive", "easter", "halloween", "summer",
            "winter", "spring", "autumn", "unseen", "revisited", "compilation", "edition"));

    /**
     * Words that make a programme another of its own ("Harbour Extra" is not "Harbour"): a programme of the day with one
     * the guide's title hasn't is passed over (PicFinder's Sky day by keywords).
     */
    public static final Set<String> COMPANION = new HashSet<>(Arrays.asList("extra", "xtra", "special", "specials", "highlights",
            "uncut", "omnibus", "unseen", "preview", "review", "behind", "making", "decides", "talk", "aftershow", "reaction"));

    /** Pure: whether another programme's title has a word that makes it a companion this title isn't ("Harbour Extra"). */
    public static boolean companion(String other, String title) {
        Set<String> own = new HashSet<>(Arrays.asList(plain(title).split(" ")));
        for (String w : plain(other).split(" ")) if (COMPANION.contains(w) && !own.contains(w)) return true;
        return false;
    }

    /**
     * The competitions TheSportsDB has pictures of (their fanart, 16:9), by the words guides name them with: the more
     * particular before the general ("Premier League Darts" before "Premier League", "Women's Super League" before
     * "Super League").
     */
    static final Object[][] LEAGUES = {
            {"4849", "women ?s super league|\\bwsl\\b"},
            {"4554", "(?:premier league |world |grand slam of )?darts|\\bpdc\\b"},
            {"4460", "indian premier league|\\bipl\\b"},
            {"4714", "six nations|6 nations"},
            {"4414", "premiership rugby|gallagher premiership|prem rugby"},
            {"4986", "rugby championship"},
            {"4415", "super league"},
            {"5071", "conference league|\\buecl\\b"},
            {"4481", "europa league|\\buel\\b"},
            {"4480", "champions league|\\bucl\\b"},
            {"4482", "\\bfa cup\\b"},
            {"4570", "carabao cup|\\befl cup\\b|\\bleague cup\\b"},
            {"4329", "(?:sky bet |efl )championship"},
            {"4396", "\\bleague one\\b"},
            {"4397", "\\bleague two\\b"},
            {"4330", "scottish premiership|scottish premier|\\bspfl\\b"},
            {"4328", "premier league|\\bepl\\b"},
            {"4335", "\\bla ?liga\\b"},
            {"4332", "\\bserie a\\b"},
            {"4331", "\\bbundesliga\\b"},
            {"4334", "\\bligue 1\\b"},
            {"4502", "\\beuro 20\\d\\d\\b|\\bthe euros\\b|\\buefa euro\\b"},
            {"4429", "fifa world cup|world cup qualif|(?<!rugby |cricket |t20 |darts )world cup"},
            {"4407", "\\bmotogp\\b"},
            {"4370", "formula 1|formula one|\\bf1\\b"},
            {"4391", "\\bnfl\\b"},
            {"4387", "\\bnba\\b"},
            {"4424", "\\bmlb\\b"},
            {"4380", "\\bnhl\\b"},
            {"4443", "\\bufc\\b"},
            {"4555", "snooker"},
            {"4425", "\\bpga tour\\b"},
            {"4464", "\\batp\\b"},
            {"4517", "\\bwta\\b"}};
    private static final Pattern[] LEAGUE_WORDS = new Pattern[LEAGUES.length];

    static {
        for (int i = 0; i < LEAGUES.length; i++) LEAGUE_WORDS[i] = Pattern.compile((String) LEAGUES[i][1]);
    }

    /** A game named in a description ("Arsenal v Chelsea in the Premier League"): two runs of capitalised words. */
    private static final Pattern DESC_GAME = Pattern.compile("((?:[A-Z][\\p{L}.'&-]*\\s){0,3}[A-Z][\\p{L}.'&-]*)\\s+(?:v|vs\\.?|versus)\\s+"
            + "((?:[A-Z][\\p{L}.'&-]*\\s){0,3}[A-Z][\\p{L}.'&-]*)");
    /** Capitalised words that start sentences, not names. */
    private static final Set<String> COMMON_CAPS = new HashSet<>(Arrays.asList("the", "a", "an", "in", "on", "this", "that", "when",
            "after", "as", "with", "today", "tonight", "his", "her", "their", "our", "we", "they", "it", "there", "while", "but", "and",
            "also", "plus", "then", "now", "here", "what", "who", "how", "why", "where", "join", "follow", "live", "new", "coverage",
            "highlights", "action", "latest", "all", "can", "will", "is", "are", "series", "episode", "part", "documentary", "drama",
            "comedy", "film", "presented", "featuring", "including", "from", "at", "for", "of", "to", "by", "hd", "subtitles", "sign"));

    /**
     * A programme's keywords: the title tidied (shown, and what Change picture's search starts with), the searches by
     * name (most specific first; none for a game), a game's two sides, the competitions named, the words that may
     * explain an answer's name, and whether it is sport.
     */
    public static final class Keys {
        /** The title tidied, as the family would type it ("Premier League Football: Arsenal v Chelsea"). */
        public final String words;
        /** The searches by name, most specific first (TMDB, TVMaze); empty for a game. */
        public final List<String> queries;
        /** A game's two sides, else null. */
        public final String[] sides;
        /** TheSportsDB's ids of the competitions named, the most particular first. */
        public final List<String> leagues;
        /** Every word the programme has (its title, its description's names): an answer's words must be among them. */
        public final Set<String> support;
        public final boolean sport;

        Keys(String words, List<String> queries, String[] sides, List<String> leagues, Set<String> support, boolean sport) {
            this.words = words;
            this.queries = Collections.unmodifiableList(queries);
            this.sides = sides;
            this.leagues = Collections.unmodifiableList(leagues);
            this.support = Collections.unmodifiableSet(support);
            this.sport = sport;
        }

        /** Nothing to search with. */
        public boolean isEmpty() {
            return queries.isEmpty() && sides == null && leagues.isEmpty();
        }

        /** Pure: what its answers are kept by: the same keywords give the same answers, on any channel, any day. */
        public String cacheKey() {
            StringBuilder b = new StringBuilder();
            for (String q : queries) b.append(String.join(" ", new TreeSet<>(tokens(q)))).append('/');
            b.append('|');
            if (sides != null) b.append(ClubGoals.norm(sides[0])).append('~').append(ClubGoals.norm(sides[1]));
            b.append('|').append(String.join(",", leagues)).append(sport ? "|s" : "|t");
            return b.toString();
        }
    }

    /**
     * Pure: a programme's keywords from its title, description, channel and kind (PicSources.kindOf); empty Keys when
     * there is nothing worth searching (a bulletin on a news channel, a closedown, "To Be Announced", the channel's name).
     */
    public static Keys of(String title, String desc, String channel, String kind) {
        String words = clean(title, channel);
        boolean sport = PicSources.sporting(kind);
        Set<String> support = new LinkedHashSet<>(tokens(title));
        support.addAll(tokens(words));
        String d = desc == null ? "" : desc.length() > 400 ? desc.substring(0, 400) : desc;
        support.addAll(names(d));
        String[] sides = PicSources.sides(title);
        if (sides == null && sport) sides = descGame(d);
        if (sides != null && !sport && ClubGoals.find(null, sides[0]) == null && ClubGoals.find(null, sides[1]) == null) {
            // "Alien v Predator" is a film's name, not a game: searched by its name.
            sides = null;
        }
        if (sides != null) sport = true;
        List<String> leagues = leagues(title);
        if (sport && leagues.isEmpty()) {
            List<String> inDesc = leagues(d);
            if (!inDesc.isEmpty()) leagues.add(inDesc.get(0));
        }
        if (!sport) leagues.clear();
        List<String> queries = new ArrayList<>(2);
        boolean bulletin = PicSources.NEWS.equals(kind) && (BULLETIN.matcher(words).find() || BULLETIN.matcher(title == null ? "" : title).find());
        if (sides == null && !bulletin && worthName(words, channel)) {
            addQuery(queries, SEPARATOR.matcher(words).replaceAll(" "));
            Matcher sep = SEPARATOR.matcher(words);
            if (sep.find()) {
                String head = EDGES.matcher(TAIL_NOISE.matcher(words.substring(0, sep.start())).replaceFirst("")).replaceAll("");
                if (worthName(head, channel)) addQuery(queries, head);
            }
            // "Countryfile Winter Special": the airing's own words (ASIDE) dropped, the show itself.
            String plainer = withoutAside(queries.isEmpty() ? "" : queries.get(0));
            if (plainer != null && worthName(plainer, channel)) addQuery(queries, plainer);
        }
        return new Keys(words, queries, sides, leagues, support, sport);
    }

    /** Pure: the family's own words (Change picture's search): searched as they are, a game or a competition in them too. */
    public static Keys typed(String words, String desc) {
        String w = words == null ? "" : words.trim();
        Set<String> support = new LinkedHashSet<>(tokens(w));
        String[] sides = PicSources.sides(w);
        List<String> leagues = leagues(w);
        List<String> queries = new ArrayList<>(1);
        if (sides == null) addQuery(queries, SEPARATOR.matcher(w).replaceAll(" "));
        return new Keys(w, queries, sides, leagues, support, sides != null || !leagues.isEmpty());
    }

    /** The query without its ASIDE words, or null when it has none. */
    private static String withoutAside(String q) {
        StringBuilder b = new StringBuilder();
        boolean dropped = false;
        for (String w : q.trim().split("\\s+")) {
            if (ASIDE.contains(w.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""))) { dropped = true; continue; }
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return dropped ? b.toString() : null;
    }

    private static void addQuery(List<String> queries, String q) {
        String t = q.replaceAll("\\s+", " ").trim();
        if (tokens(t).isEmpty()) return;
        Set<String> mine = new HashSet<>(tokens(t));
        for (String had : queries) if (new HashSet<>(tokens(had)).equals(mine)) return;
        queries.add(t);
    }

    private static boolean worthName(String name, String channel) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || NOT_A_PROGRAMME.matcher(n).matches()) return false;
        List<String> t = tokens(n);
        if (t.isEmpty()) return false;
        int letters = 0;
        for (String s : t) letters += s.length();
        if (letters < 3) return false;
        return channel == null || !PicQuery.norm(n).equals(PicQuery.norm(PicVersions.identity(channel)))
                && !PicQuery.norm(n).equals(PicQuery.norm(channel));
    }

    /**
     * Pure: a title without what isn't its name ("Live: UCL Goals Show Xtra" "UCL Goals Show", "The Big Bang Theory - S5
     * E3" "The Big Bang Theory", "Ski Sunday Special" "Ski Sunday", "BBC Two: Gardeners' World (HD)" on BBC Two
     * "Gardeners' World"); a colon between its parts kept.
     */
    public static String clean(String title, String channel) {
        String t = title == null ? "" : title.trim();
        for (int i = 0; i < 3; i++) t = LEAD_CAPS.matcher(LEAD.matcher(t).replaceFirst("")).replaceFirst("");
        t = BRACKETS.matcher(t).replaceAll(" ");
        t = EPISODE.matcher(t).replaceAll(" ");
        t = YEAR.matcher(t).replaceAll(" ");
        t = t.replaceAll("\\s+", " ").trim();
        for (int i = 0; i < 3; i++) t = TAIL_NOISE.matcher(t).replaceFirst("");
        t = EDGES.matcher(t).replaceAll("");
        t = withoutChannel(t, channel);
        // "Premier League Football: : Arsenal" from what was taken out: one colon.
        t = t.replaceAll("\\s*:\\s*(?::\\s*)+", ": ").replaceAll("\\s+([,.])", "$1").replaceAll("\\s+", " ");
        t = EDGES.matcher(t).replaceAll("");
        return t.trim();
    }

    /** The channel's own name at the start of a title ("BBC Two: ...", "Sky Sports News: ...") taken off when more follows. */
    private static String withoutChannel(String t, String channel) {
        if (channel == null || channel.isEmpty()) return t;
        String id = PicVersions.identity(channel);
        for (String name : new String[]{channel, id}) {
            List<String> ch = tokens(name);
            if (ch.isEmpty()) continue;
            String[] words = t.split("\\s+");
            int k = 0, w = 0;
            while (w < words.length && k < ch.size()) {
                String tok = plain(words[w]).trim();
                if (tok.isEmpty()) {
                    w++;
                    continue;
                }
                if (!tok.equals(ch.get(k))) break;
                k++;
                w++;
            }
            if (k == ch.size() && w < words.length) {
                String rest = String.join(" ", Arrays.copyOfRange(words, w, words.length));
                rest = EDGES.matcher(rest).replaceAll("");
                if (!tokens(rest).isEmpty()) return rest;
            }
        }
        return t;
    }

    private static String[] descGame(String d) {
        Matcher m = DESC_GAME.matcher(d);
        while (m.find()) {
            String a = dropCommon(m.group(1)), b = m.group(2).trim();
            if (a.isEmpty() || b.isEmpty()) continue;
            if (ClubGoals.find(null, a) != null || ClubGoals.find(null, b) != null) return new String[]{a, b};
        }
        return null;
    }

    private static String dropCommon(String s) {
        String[] w = s.trim().split("\\s+");
        int i = 0;
        while (i < w.length && COMMON_CAPS.contains(w[i].toLowerCase(Locale.ROOT))) i++;
        return String.join(" ", Arrays.copyOfRange(w, i, w.length));
    }

    /** Pure: the names in a description (its capitalised words that don't start a sentence), as plain words. */
    static List<String> names(String desc) {
        List<String> out = new ArrayList<>();
        if (desc == null || desc.isEmpty()) return out;
        String[] w = desc.split("\\s+");
        boolean start = true;
        for (String raw : w) {
            String clean = raw.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
            boolean caps = !clean.isEmpty() && Character.isUpperCase(clean.codePointAt(0));
            if (caps && !(start && COMMON_CAPS.contains(clean.toLowerCase(Locale.ROOT)))
                    && !COMMON_CAPS.contains(clean.toLowerCase(Locale.ROOT))) {
                for (String t : tokens(clean)) if (!out.contains(t)) out.add(t);
            }
            start = raw.endsWith(".") || raw.endsWith("!") || raw.endsWith("?") || raw.endsWith(":");
        }
        return out;
    }

    /** Pure: words made plain to compare: no accents or case, "&" as "and", letters and digits, single spaces. */
    static String plain(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace("&", " and ");
        t = t.replace("'", "").replace("’", "");
        return t.replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Pure: the words that tell a name ("The Big Bang Theory" big, bang, theory): no stop words, no guide's noise, no years. */
    public static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        String p = plain(s);
        if (p.isEmpty()) return out;
        for (String t : p.split(" ")) {
            if (t.isEmpty() || STOP.contains(t) || NOISE.contains(t) || YEAR.matcher(t).matches()) continue;
            if (t.length() == 1 && !Character.isDigit(t.charAt(0))) continue;
            out.add(t);
        }
        return out;
    }

    private static boolean same(String a, String b) {
        if (a.equals(b)) return true;
        String x = stem(a), y = stem(b);
        return x.equals(y) && x.length() >= 3;
    }

    private static String stem(String t) {
        if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) return t.substring(0, t.length() - 1);
        return t;
    }

    private static boolean in(String t, java.util.Collection<String> set) {
        for (String s : set) if (same(t, s)) return true;
        return false;
    }

    private static final Pattern TAG = Pattern.compile("\\s*[\\[(](?:uk|us|usa|gb|au|nz|ca|ie|(?:19|20)\\d{2})[\\])]\\s*$", Pattern.CASE_INSENSITIVE);

    /**
     * Pure: how well an answer's name fits the keywords, 0 to 1: every word of the name must be one the programme has
     * (its title's, its description's names; byHand: half of them), most of the query's words must be in the name
     * (three in four; byHand: three in five), the airing's own words (ASIDE) set aside, else 0; then the two together (2PR / (P + R)). The same name (PicQuery.same) is 1.
     */
    public static float score(String answer, String query, Set<String> support, boolean byHand) {
        if (answer == null || query == null) return 0f;
        String a = TAG.matcher(answer.trim()).replaceFirst("");
        if (PicQuery.same(a, query)) return 1f;
        List<String> c = tokens(a), q = tokens(query);
        if (c.isEmpty() || q.isEmpty()) return 0f;
        // The airing's own words ("Winter", "Christmas") needn't be in the show's name, unless the name has them.
        List<String> q2 = new ArrayList<>(q.size());
        for (String t : q) if (!ASIDE.contains(t) || in(t, c)) q2.add(t);
        if (!q2.isEmpty()) q = q2;
        Set<String> s = new HashSet<>(q);
        if (support != null) s.addAll(support);
        int explained = 0;
        for (String t : c) if (in(t, s)) explained++;
        int covered = 0;
        for (String t : q) if (in(t, c)) covered++;
        if (covered == 0) return 0f;
        float p = explained / (float) c.size(), r = covered / (float) q.size();
        float minP = byHand ? 0.5f : c.size() >= 4 ? 0.75f : 1f, minR = byHand ? 0.6f : 0.75f;
        if (p < minP || r < minR) return 0f;
        if (!byHand && c.size() == 1 && c.get(0).length() < 3) return 0f;
        return 2f * p * r / (p + r);
    }

    /** One picture an answer gave: its address, the name it answered with, its place, its score. */
    public static final class Hit {
        public final String url, name, from;
        public final float score;

        Hit(String url, String name, String from, float score) {
            this.url = url;
            this.name = name;
            this.from = from;
            this.score = score;
        }

        @Override public String toString() {
            return from + " " + name + " " + score + " " + url;
        }
    }

    /** Pure: TMDB's search (search/multi) answers that fit the query, best first: each one's backdrop, else poster. */
    public static List<Hit> tmdb(JSONObject found, String query, Set<String> support, boolean byHand) {
        List<Hit> out = new ArrayList<>();
        JSONArray r = found == null ? null : found.optJSONArray("results");
        for (int k = 0; r != null && k < r.length(); k++) {
            JSONObject o = r.optJSONObject(k);
            if (o == null || o.optBoolean("adult")) continue;
            String media = o.optString("media_type", "");
            if (!media.isEmpty() && !"tv".equals(media) && !"movie".equals(media)) continue;
            String name = o.optString("name", o.optString("title", "")), orig = o.optString("original_name", o.optString("original_title", ""));
            float sc = Math.max(score(name, query, support, byHand), score(orig, query, support, byHand));
            String path = o.optString("backdrop_path", "");
            if (path.isEmpty() || "null".equals(path)) path = o.optString("poster_path", "");
            if (sc <= 0f || path.isEmpty() || "null".equals(path)) continue;
            out.add(new Hit(TMDB_IMAGES + (path.startsWith("/") ? "" : "/") + path, name, "tmdb", sc));
        }
        sort(out);
        return out;
    }

    /** Pure: TVMaze's search answers ([{score, show: {name, image}}]) that fit the query, best first. */
    public static List<Hit> tvmaze(String json, String query, Set<String> support, boolean byHand) {
        List<Hit> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject s = a.optJSONObject(i) == null ? null : a.optJSONObject(i).optJSONObject("show");
                if (s == null) continue;
                JSONObject im = s.optJSONObject("image");
                String url = im == null ? "" : im.optString("original", im.optString("medium", ""));
                float sc = score(s.optString("name"), query, support, byHand);
                if (sc <= 0f || url.isEmpty() || "null".equals(url)) continue;
                out.add(new Hit(url, s.optString("name"), "tvmaze", sc));
            }
        } catch (JSONException | RuntimeException e) {
            // none
        }
        sort(out);
        return out;
    }

    /**
     * Pure: TheSportsDB's games (searchevents) between the same two sides, either way round, any day, the one nearest
     * the programme's time first: each one's 16:9 thumbnail.
     */
    public static List<Hit> events(String json, String home, String away, long at) {
        List<Hit> out = new ArrayList<>();
        List<Long> gaps = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).optJSONArray("event");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject e = a.optJSONObject(i);
                if (e == null) continue;
                String thumb = e.optString("strThumb", "");
                if (thumb.isEmpty() || "null".equals(thumb)) continue;
                String h = e.optString("strHomeTeam"), w = e.optString("strAwayTeam");
                if (!(side(h, home) && side(w, away) || side(h, away) && side(w, home))) continue;
                long t = Catalogues.isoTime(e.optString("dateEvent") + "T12:00:00Z");
                long gap = t <= 0 ? Long.MAX_VALUE : Math.abs(t - at);
                int k = 0;
                while (k < gaps.size() && gaps.get(k) <= gap) k++;
                gaps.add(k, gap);
                out.add(k, new Hit(thumb, e.optString("strEvent", h + " v " + w), "sportsdb", 1f));
            }
        } catch (JSONException | RuntimeException e) {
            // none
        }
        return out;
    }

    /** Pure: a competition's pictures (lookupleague: its fanart, 16:9), the first first. */
    public static List<Hit> league(String json) {
        List<Hit> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).optJSONArray("leagues");
            JSONObject l = a == null ? null : a.optJSONObject(0);
            if (l == null) return out;
            for (int k = 1; k <= 4; k++) {
                String u = l.optString("strFanart" + k, "");
                if (!u.isEmpty() && !"null".equals(u)) out.add(new Hit(u, l.optString("strLeague"), "sportsdb-league", 0.9f));
            }
        } catch (JSONException | RuntimeException e) {
            // none
        }
        return out;
    }

    private static boolean side(String a, String b) {
        String x = ClubGoals.norm(a), y = ClubGoals.norm(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || x.contains(y) && y.length() >= 4 || y.contains(x) && x.length() >= 4);
    }

    private static void sort(List<Hit> out) {
        // Stable: the source's own order among equals.
        java.util.Collections.sort(out, (x, y) -> Float.compare(y.score, x.score));
    }

    /** Pure: a competition's id by the words that name it ("" for none). */
    public static String leagueOf(String words) {
        List<String> l = leagues(words);
        return l.isEmpty() ? "" : l.get(0);
    }

    /**
     * Pure: the competitions words name, the most particular first, each name used once ("Premier League Darts" is the
     * darts', not the Premier League's too).
     */
    static List<String> leagues(String words) {
        List<String> out = new ArrayList<>(2);
        String hay = plain(words);
        for (int i = 0; i < LEAGUES.length; i++) {
            Matcher m = LEAGUE_WORDS[i].matcher(hay);
            if (!m.find()) continue;
            if (!out.contains((String) LEAGUES[i][0])) out.add((String) LEAGUES[i][0]);
            hay = m.replaceAll(" ");
        }
        return out;
    }
}
