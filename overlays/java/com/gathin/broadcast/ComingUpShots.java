package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coming up's poster look: which of ESPN's news photos may stand for a footballer (pure, for the tests; ComingUpPhotos
 * fetches and trims the one chosen). ESPN's news carries its agencies' match photos, no watermark, each with the agency's
 * words for it (its "caption" and its "alt"). A photo is his only when one of them names him first, as a member of his
 * club now ("Martin Odegaard of Arsenal celebrates ...", "Arsenal's Martin Odegaard ...", "Liverpool's German midfielder
 * #07 Florian Wirtz ..."), accents aside, and it was taken this season (since 1 July). The newest such photo is tried
 * first; ComingUpPhotos then wants his face in it, big enough never to be enlarged more than MAX_UP. Read from the club's
 * news and its competitions' (feeds), each at its most (NEWS_MAX).
 */
public final class ComingUpShots {
    private ComingUpShots() {}

    /** The most a photo is ever enlarged on the poster, and the gap between his eyes there (ComingUpPoster's design px). */
    public static final float MAX_UP = 1.5f, EYE_GAP = 37f;
    /**
     * How far above his eyes the top of his head (his hair too) can reach, in eye gaps: the poster leaves this much room
     * above the eye line, and a match photo is used only when it has this much above his eyes (his whole head in it).
     */
    public static final float HEAD_UP = 2.3f;

    /** One news photo: its whole size's address, the words for it, when it was taken (its own day, else its article's). */
    public static final class Shot {
        public final String url;
        public final List<String> captions = new ArrayList<>();
        public final long at;
        /** ESPN's number for it ("r1759429"): the later the higher, for photos of one day. */
        final long serial;

        Shot(String url, long at) {
            this.url = url;
            this.at = at;
            this.serial = serial(url);
        }

        /** The same photo with its words as a list of its own (merge adds to the first list's). */
        Shot copy() {
            Shot s = new Shot(url, at);
            s.captions.addAll(captions);
            return s;
        }

        @Override public String toString() {
            return url;
        }
    }

    // ---- the photo's whole size --------------------------------------------------------------------------------------

    /** ESPN's photo at a size ("…/photo/2026/1213/r1759429_1296x729_16-9.jpg"), its version ("_2") kept. */
    private static final Pattern SIZED = Pattern.compile(
            "^https?://a\\.espncdn\\.com/photo/(\\d{4})/(\\d{4})/(r\\d+(?:_\\d+)?)_\\d+x\\d+(?:_\\d+-\\d+)?\\.(jpe?g|png|webp)$",
            Pattern.CASE_INSENSITIVE);
    /** ESPN's photo whole ("…/photo/2026/1213/r1759429.jpg"). */
    private static final Pattern WHOLE = Pattern.compile(
            "^https?://a\\.espncdn\\.com/photo/(\\d{4})/(\\d{4})/(r\\d+(?:_\\d+)?)\\.(jpe?g|png|webp)$", Pattern.CASE_INSENSITIVE);

    /**
     * Pure: an ESPN news photo's whole size, the address without its size ("_1296x729") and its shape ("_16-9"), its
     * version ("_2") and its own kind of file kept: "…/r1759429_1296x729_16-9.jpg" is "…/r1759429.jpg",
     * "…/r1742512_2_1296x729_16-9.jpg" "…/r1742512_2.jpg", "…/r1739598_1296x864_3-2.png" "…/r1739598.png". "" for anything
     * else (a video's still, another site's picture).
     */
    public static String original(String url) {
        String u = url == null ? "" : url.trim();
        Matcher m = SIZED.matcher(u);
        if (!m.matches()) m = WHOLE.matcher(u);
        if (!m.matches()) return "";
        return "https://a.espncdn.com/photo/" + m.group(1) + "/" + m.group(2) + "/" + m.group(3) + "." + m.group(4).toLowerCase(Locale.ROOT);
    }

    /** Pure: the day a photo's address says it was taken ("/photo/2026/1213/": 13 December 2026, midnight UTC); 0 for none. */
    public static long photoDay(String url) {
        Matcher m = Pattern.compile("/photo/(\\d{4})/(\\d{2})(\\d{2})/").matcher(url == null ? "" : url);
        if (!m.find()) return 0L;
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)))
                    .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    private static long serial(String url) {
        Matcher m = Pattern.compile("/r(\\d+)").matcher(url == null ? "" : url);
        try {
            return m.find() ? Long.parseLong(m.group(1)) : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Pure: when the football season holding now began: 1 July (UTC) this year from July on, last year's before. */
    public static long seasonStart(long now) {
        LocalDate d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate();
        int year = d.getMonthValue() >= 7 ? d.getYear() : d.getYear() - 1;
        return LocalDate.of(year, 7, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    /** Pure: taken this season (and not said to be from days ahead). */
    public static boolean thisSeason(long at, long now) {
        return at > 0 && at >= seasonStart(now) && at <= now + 2 * 86_400_000L;
    }

    /** Pure: how much a photo with his eyes ed px apart is enlarged on a poster drawn k px a design px (over 1: bigger). */
    public static float up(float ed, float k) {
        return ed <= 0f ? Float.MAX_VALUE : EYE_GAP * k / ed;
    }

    // ---- the feeds ---------------------------------------------------------------------------------------------------

    /** The most articles ESPN's news gives at once (a higher limit still gives fifty; it has no pages). */
    public static final int NEWS_MAX = 50;

    /** The competitions a Premier League club plays in besides it this season: Europe and the two cups. */
    static final List<String> PL_OTHERS = Arrays.asList("uefa.champions", "uefa.europa", "uefa.europa.conf", "eng.league_cup", "eng.fa");

    /** Pure: a club's news on ESPN in a league ("eng.1", "uefa.champions"), its newest fifty; "" for none. */
    public static String newsUrl(String league, String team) {
        if (!slug(league) || team == null || !team.trim().matches("\\d{1,7}")) return "";
        return "https://site.api.espn.com/apis/site/v2/sports/soccer/" + league + "/news?team=" + team.trim() + "&limit=" + NEWS_MAX;
    }

    /** Pure: a competition's own news on ESPN (every club's), its newest fifty; "" for none. */
    public static String leagueNewsUrl(String league) {
        if (!slug(league)) return "";
        return "https://site.api.espn.com/apis/site/v2/sports/soccer/" + league + "/news?limit=" + NEWS_MAX;
    }

    private static boolean slug(String league) {
        return league != null && league.matches("[a-z0-9._]{2,40}");
    }

    /**
     * Pure: where a club's photos are read, its own news first (the first: the one that must be read): its news in the
     * game's competition (and in the Premier League for one of its clubs playing elsewhere, mostly the same list), then
     * the competition's own news, and for a Premier League club the Premier League's, Europe's and the two cups'. Each
     * photo is kept once (merge); a competition's news is read once for all its clubs a while (ComingUpPhotos).
     */
    public static List<String> feeds(String league, String team) {
        List<String> out = new ArrayList<>();
        String first = newsUrl(league, team);
        if (first.isEmpty()) return out;
        out.add(first);
        boolean pl = PlClubs.byEspnId(team.trim()) != null;
        if (pl && !"eng.1".equals(league)) add(out, newsUrl("eng.1", team));
        add(out, leagueNewsUrl(league));
        if (pl) {
            add(out, leagueNewsUrl("eng.1"));
            for (String other : PL_OTHERS) add(out, leagueNewsUrl(other));
        }
        return out;
    }

    private static void add(List<String> out, String url) {
        if (!url.isEmpty() && !out.contains(url)) out.add(url);
    }

    /** Pure: a club's name in its ESPN roster ("Arsenal"); "" for none. */
    public static String rosterClub(String json) {
        try {
            JSONObject team = new JSONObject(json == null ? "" : json).optJSONObject("team");
            return team == null ? "" : team.optString("displayName", "");
        } catch (org.json.JSONException | RuntimeException e) {
            return "";
        }
    }

    /**
     * Pure: the photos in ESPN's news (its articles' images, in order): each of ESPN's own photos once, at its whole size,
     * with the words for it, and when it was taken. Videos' stills and other sites' pictures are left out.
     */
    public static List<Shot> shots(String json) {
        Map<String, Shot> out = new LinkedHashMap<>();
        if (json == null || json.isEmpty()) return new ArrayList<>();
        try {
            JSONArray arts = new JSONObject(json).optJSONArray("articles");
            for (int i = 0; arts != null && i < arts.length(); i++) {
                JSONObject a = arts.optJSONObject(i);
                if (a == null) continue;
                long published = 0L;
                try {
                    published = Instant.parse(a.optString("published", "")).toEpochMilli();
                } catch (RuntimeException ignored) {
                    // the photo's own day, then
                }
                JSONArray ims = a.optJSONArray("images");
                for (int j = 0; ims != null && j < ims.length(); j++) {
                    JSONObject im = ims.optJSONObject(j);
                    if (im == null) continue;
                    String whole = original(im.optString("url", ""));
                    if (whole.isEmpty()) continue;
                    Shot s = out.get(whole);
                    if (s == null) {
                        long day = photoDay(whole);
                        s = new Shot(whole, day > 0 ? day : published);
                        out.put(whole, s);
                    }
                    for (String key : new String[]{"caption", "alt"}) {
                        String words = clean(im.optString(key, ""));
                        if (!words.isEmpty() && !s.captions.contains(words)) s.captions.add(words);
                    }
                }
            }
        } catch (org.json.JSONException | RuntimeException e) {
            return new ArrayList<>(out.values());
        }
        return new ArrayList<>(out.values());
    }

    /** Pure: shots with no repeats (by address, their words put together), in the order first seen. */
    public static List<Shot> merge(List<List<Shot>> lists) {
        Map<String, Shot> out = new LinkedHashMap<>();
        for (List<Shot> l : lists) {
            if (l == null) continue;
            for (Shot s : l) {
                Shot had = out.get(s.url);
                if (had == null) out.put(s.url, s);
                else for (String c : s.captions) if (!had.captions.contains(c)) had.captions.add(c);
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Pure: his photos among shots: named first as one of club's, taken this season; the newest first. */
    public static List<Shot> his(List<Shot> shots, String player, String club, long now) {
        List<Shot> out = new ArrayList<>();
        if (shots == null) return out;
        for (Shot s : shots) {
            if (!thisSeason(s.at, now)) continue;
            for (String c : s.captions) {
                if (namesFirst(c, player, club)) {
                    out.add(s);
                    break;
                }
            }
        }
        out.sort((a, b) -> a.at != b.at ? Long.compare(b.at, a.at) : Long.compare(b.serial, a.serial));
        return out;
    }

    // ---- the words for a photo ---------------------------------------------------------------------------------------

    /**
     * Pure: whether the words for a photo name the player first, as one of the club's: "NAME of CLUB …" (his position
     * may follow his name: "Erling Haaland centre-forward of …") or "CLUB's NAME …" (his country, his position and his
     * shirt may come first: "Liverpool's German midfielder #07 Florian Wirtz …"); accents aside, his name as the roster
     * has it or his first name's initial. Another player named first, another club, or neither shape: false.
     */
    public static boolean namesFirst(String caption, String player, String club) {
        String c = clean(caption);
        if (c.isEmpty() || LineupSources.plain(player).isEmpty() || clubKey(club).isEmpty()) return false;
        int of = c.indexOf(" of ");
        if (of > 0) {
            String who = c.substring(0, of);
            if (who.indexOf('\'') < 0 && who.indexOf(',') < 0 && who.indexOf('(') < 0 && count(who) <= 8) {
                String name = undescribed(who);
                if (name.isEmpty() || count(name) > 5 || !same(name, player)) return false;
                return clubFirst(c.substring(of + 4), club);
            }
        }
        int s = c.indexOf("'s ");
        if (s > 1 && s <= 40) {
            if (!sameClub(c.substring(0, s), club)) return false;
            String name = nameAfter(c.substring(s + 3));
            return !name.isEmpty() && same(name, player);
        }
        return false;
    }

    /** Pure: the words made plain: curly and broken apostrophes ("teamâ€™s") straight, spaces single. */
    static String clean(String s) {
        String t = s == null ? "" : s;
        t = t.replace("â€™", "'").replace("â\u0080\u0099", "'");
        t = t.replace('’', '\'').replace('‘', '\'').replace('ʼ', '\'').replace('`', '\'').replace('´', '\'');
        t = t.replaceAll("[\\u0080-\\u009f]", "").replaceAll("â(?=s\\b)", "'");
        return t.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }

    private static int count(String s) {
        String t = s == null ? "" : s.trim();
        return t.isEmpty() ? 0 : t.split(" ").length;
    }

    /** A player's role and the like, before or after his name ("midfielder", "centre-forward", "captain"). */
    private static final Set<String> ROLES = new HashSet<>(Arrays.asList(
            "midfielder", "forward", "defender", "striker", "goalkeeper", "keeper", "winger", "captain", "skipper", "fullback",
            "centreback", "centerback", "wingback", "playmaker", "attacker", "substitute", "star", "player", "teenager",
            "youngster", "centreforward", "centerforward", "leftback", "rightback", "sweeper", "midfield", "loanee",
            "debutant", "frontman", "stopper"));
    /** Words that go with a role ("left winger", "attacking midfielder"). */
    private static final Set<String> WITH_ROLES = new HashSet<>(Arrays.asList(
            "left", "right", "centre", "center", "central", "attacking", "defensive", "holding", "wide", "former", "new", "young",
            "veteran", "teenage", "academy", "loan", "box", "to", "the", "and"));
    /** The small words of a name ("Virgil van Dijk", "Kevin De Bruyne"). */
    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList(
            "van", "von", "de", "da", "dos", "das", "del", "della", "di", "le", "la", "el", "al", "ter", "ten", "den", "der", "du",
            "do", "y", "bin", "ben", "mac", "st"));

    private static String bare(String w) {
        return w.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private static boolean shirt(String w) {
        return w.matches("[#Nn]o?\\.?\\d{1,3}[,.]?|#\\d{1,3}[,.]?|\\d{1,3}[,.]?");
    }

    private static boolean capital(String w) {
        return !w.isEmpty() && Character.isUpperCase(w.codePointAt(0));
    }

    /** A name with what follows it in "NAME … of CLUB" taken off its end ("Vinicius Junior left winger", "Hugo Lloris #1"). */
    static String undescribed(String who) {
        List<String> t = new ArrayList<>(Arrays.asList(who.trim().split(" ")));
        while (!t.isEmpty()) {
            String last = t.get(t.size() - 1), b = bare(last);
            if (ROLES.contains(b) || shirt(last) || WITH_ROLES.contains(b) && t.size() > 1 && !capital(last)) t.remove(t.size() - 1);
            else break;
        }
        return String.join(" ", t).trim();
    }

    /**
     * The name in "CLUB's …": his country, his role and his shirt passed over ("German midfielder #07"), then the words
     * of his name (capitals, and the small words between them), up to a word in lower case, a bracket or a comma.
     */
    static String nameAfter(String rest) {
        String[] t = rest.trim().split(" ");
        int i = 0;
        while (i < t.length && i < 7) {
            String w = t[i], b = bare(w);
            if (ROLES.contains(b) || shirt(w) || WITH_ROLES.contains(b) && !capital(w)) {
                i++;
                continue;
            }
            // a word in capitals just before a role ("German midfielder", "English left-back"): his country
            boolean described = capital(w) && i + 1 < t.length && (ROLES.contains(bare(t[i + 1]))
                    || WITH_ROLES.contains(bare(t[i + 1])) && i + 2 < t.length && ROLES.contains(bare(t[i + 2])));
            if (described) {
                i++;
                continue;
            }
            break;
        }
        List<String> name = new ArrayList<>();
        for (; i < t.length && name.size() < 5; i++) {
            String raw = t[i], w = raw.replaceAll("[,.;:!?)\\]]+$", "");
            if (w.isEmpty() || w.startsWith("(") || w.startsWith("[")) break;
            boolean particle = !name.isEmpty() && PARTICLES.contains(w.toLowerCase(Locale.ROOT));
            if (!capital(w) && !particle) break;
            name.add(w);
            if (!w.equals(raw)) break;
        }
        while (!name.isEmpty() && PARTICLES.contains(name.get(name.size() - 1).toLowerCase(Locale.ROOT))) name.remove(name.size() - 1);
        return String.join(" ", name);
    }

    /** Pure: one player's name two ways: the same words (accents aside), else the same surname and first name or initial. */
    static boolean same(String name, String player) {
        String a = LineupSources.plain(name), b = LineupSources.plain(player);
        if (a.isEmpty() || b.isEmpty()) return false;
        return a.equals(b) || LineupSources.sameName(name, player);
    }

    /** Whether the words after " of " start with the club's name ("Arsenal celebrates", "Tottenham Hotspur scores"). */
    static boolean clubFirst(String after, String club) {
        String[] t = after.trim().split(" ");
        StringBuilder b = new StringBuilder();
        for (int n = 0; n < t.length && n < 6; n++) {
            String raw = t[n], w = raw.replaceAll("[,.;:!?)]+$", "");
            if (w.isEmpty()) break;
            b.append(b.length() > 0 ? " " : "").append(w);
            if (sameClub(b.toString(), club)) return true;
            if (!w.equals(raw) && !w.matches("(?i)[a-z]{1,3}")) break;
        }
        return false;
    }

    /** Pure: one club named two ways: the same name without its FC or AC, or one Premier League club by any of its names. */
    static boolean sameClub(String named, String club) {
        String a = clubKey(named), b = clubKey(club);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        return PlClubs.known(named, club) && PlClubs.same(named, club);
    }

    private static final Set<String> CLUB_MARKS = new HashSet<>(Arrays.asList("the", "fc", "afc", "cf", "sc", "ac", "as", "ssc"));

    private static String clubKey(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : LineupSources.plain(s == null ? "" : s.replace("&", " and ")).split(" ")) {
            if (w.isEmpty() || CLUB_MARKS.contains(w)) continue;
            b.append(b.length() > 0 ? " " : "").append(w);
        }
        return b.toString();
    }
}
