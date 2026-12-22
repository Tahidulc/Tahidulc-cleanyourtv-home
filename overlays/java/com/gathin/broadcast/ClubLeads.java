package com.gathin.broadcast;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Each club's lead player for the live pop-ups (LivePopUpPlates: the diagonal banner's two sides, the trophy goal alert's
 * six clubs), and the competition's clubs in the table's order: real players and their real photos only, from the app's
 * own pipeline (the club's ESPN roster, read as FixturePosters reads it; FixturePosters.choose's order: the top scorer
 * this season, else the best known; never a goalkeeper, never a coach or manager), each with his photo's address as
 * PlayerFaces finds it (ESPN's headshot, else the Premier League's cut-out, TheSportsDB's or his Wikipedia photo): the
 * first of the club's CANDIDATES with a photo found is its lead, a club with none is left out.
 *
 * <p>Kept on disk per competition (cacheDir/club_leads/&lt;slug&gt;.json) for the season it was read in, and looked at again
 * once a week (RECHECK_MS), so a goal's pop-up has its players at once: warm() reads what is missing or old while the game
 * is on, before any goal; the pop-up itself only reads what is kept (kept()). The photos are kept by PlayerFaces' own
 * picture cache, read once in warm().
 */
public final class ClubLeads {
    private ClubLeads() {}

    /** How long what was read is trusted before it is read again: a week. */
    public static final long RECHECK_MS = 7L * 24 * 3_600_000L;
    /** The clubs at the top of the table read beside the match's two (enough for six clubs whichever two play). */
    public static final int TOP = 8;
    /** The photos read for the pop-ups, decoded to about this many pixels across. */
    public static final int PHOTO_PX = 256;
    static final String DIR = "club_leads";
    static final String STANDINGS = "https://site.api.espn.com/apis/v2/sports/soccer/", TEAMS = "https://site.api.espn.com/apis/site/v2/sports/soccer/";

    /** A club's lead player: the club (ESPN's id and name), his name, his ESPN id, his headshot's address, his goals. */
    public static final class Lead {
        public String club = "", clubName = "", name = "", id = "", headshot = "";
        public double goals;

        @Override public String toString() {
            return name + " (" + clubName + ")";
        }
    }

    /** What is kept for a competition: its season, when it was read, the clubs in the table's order, each club's lead. */
    public static final class Kept {
        public int season;
        public long checked;
        public final List<String> order = new ArrayList<>();
        public final Map<String, String> names = new HashMap<>();
        public final Map<String, Lead> leads = new LinkedHashMap<>();
    }

    // ---- the rules (pure) ---------------------------------------------------------------------------------------------

    /** Pure: the season a time falls in, by the year it began: August to July (December 2026 and March 2027: 2026). */
    public static int season(long now) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.setTimeInMillis(now);
        int y = c.get(Calendar.YEAR);
        return c.get(Calendar.MONTH) >= Calendar.JULY ? y : y - 1;
    }

    /** Pure: whether what was kept still holds: read this season, within the week. */
    public static boolean fresh(Kept k, long now) {
        return k != null && k.season == season(now) && now - k.checked >= 0 && now - k.checked < RECHECK_MS;
    }

    /** Pure: whether a position is a coach's or a manager's (never shown as a player). */
    static boolean staff(String pos) {
        String p = pos == null ? "" : pos.trim().toLowerCase(Locale.ROOT);
        return p.contains("coach") || p.contains("manager") || p.equals("hc") || p.equals("mgr") || p.equals("ac");
    }

    /** How many of a club's players are tried, best first, for one whose photo is found. */
    public static final int CANDIDATES = 4;

    /**
     * Pure: a club's players to try for its lead, best first, from its roster (FixturePosters.roster): FixturePosters.choose's
     * order (its top scorer this season, else the best known), never a goalkeeper, a coach or a manager; each with his
     * ESPN headshot's address (the roster's, else by his id; "" for none), at most n.
     */
    public static List<Lead> candidates(String club, String clubName, List<FixturePosters.Starter> roster, int n) {
        List<Lead> out = new ArrayList<>();
        if (roster == null || roster.isEmpty() || n <= 0) return out;
        List<FixturePosters.Starter> players = new ArrayList<>();
        for (FixturePosters.Starter s : roster) if (s != null && !staff(s.pos) && !s.keeper) players.add(s);
        for (FixturePosters.Starter s : FixturePosters.choose(null, null, players, players.size())) {
            if (out.size() >= n) break;
            if (s.name == null || s.name.isEmpty()) continue;
            Lead l = new Lead();
            l.club = club == null ? "" : club;
            l.clubName = clubName == null ? "" : clubName;
            l.name = s.name;
            l.id = s.id == null ? "" : s.id;
            l.headshot = s.headshot != null && !s.headshot.isEmpty() ? s.headshot : FixturePosters.headshot(s.id);
            l.goals = s.goals;
            out.add(l);
        }
        return out;
    }

    /**
     * Pure: a club's lead from its roster when only ESPN's headshots count: the first of its candidates with a headshot's
     * address; null for none.
     */
    public static Lead lead(String club, String clubName, List<FixturePosters.Starter> roster) {
        for (Lead l : candidates(club, clubName, roster, Integer.MAX_VALUE)) if (!l.headshot.isEmpty()) return l;
        return null;
    }

    /**
     * Pure: the clubs of ESPN's standings in the table's order ({ids}, and each one's name into names): each group's
     * entries by their rank, the groups as ESPN lists them (a league has one).
     */
    public static List<String> order(JSONObject standings, Map<String, String> names) {
        List<String> out = new ArrayList<>();
        if (standings == null) return out;
        List<JSONObject> groups = new ArrayList<>();
        JSONArray children = standings.optJSONArray("children");
        for (int i = 0; children != null && i < children.length(); i++) {
            JSONObject st = children.optJSONObject(i) == null ? null : children.optJSONObject(i).optJSONObject("standings");
            if (st != null) groups.add(st);
        }
        if (groups.isEmpty() && standings.optJSONObject("standings") != null) groups.add(standings.optJSONObject("standings"));
        for (JSONObject st : groups) {
            JSONArray entries = st.optJSONArray("entries");
            List<Object[]> rows = new ArrayList<>();
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject e = entries.optJSONObject(i);
                JSONObject team = e == null ? null : e.optJSONObject("team");
                String id = team == null ? "" : team.optString("id", "");
                if (id.isEmpty()) continue;
                double rank = i + 1;
                JSONArray stats = e.optJSONArray("stats");
                for (int k = 0; stats != null && k < stats.length(); k++) {
                    JSONObject s = stats.optJSONObject(k);
                    if (s != null && "rank".equals(s.optString("name")) && s.has("value")) rank = s.optDouble("value", rank);
                }
                rows.add(new Object[]{id, team.optString("displayName", team.optString("name", "")), rank, i});
            }
            rows.sort((a, b) -> {
                int r = Double.compare((Double) a[2], (Double) b[2]);
                return r != 0 ? r : Integer.compare((Integer) a[3], (Integer) b[3]);
            });
            for (Object[] r : rows) {
                String id = (String) r[0];
                if (out.contains(id)) continue;
                out.add(id);
                if (names != null) names.put(id, (String) r[1]);
            }
        }
        return out;
    }

    /** Pure: the clubs of ESPN's teams list, as it gives them (a competition with no table: a cup). */
    public static List<String> teams(JSONObject json, Map<String, String> names) {
        List<String> out = new ArrayList<>();
        JSONArray sports = json == null ? null : json.optJSONArray("sports");
        JSONObject sport = sports == null ? null : sports.optJSONObject(0);
        JSONArray leagues = sport == null ? null : sport.optJSONArray("leagues");
        JSONObject league = leagues == null ? null : leagues.optJSONObject(0);
        JSONArray teams = league == null ? null : league.optJSONArray("teams");
        for (int i = 0; teams != null && i < teams.length(); i++) {
            JSONObject t = teams.optJSONObject(i);
            JSONObject team = t == null ? null : t.optJSONObject("team");
            String id = team == null ? "" : team.optString("id", "");
            if (id.isEmpty() || out.contains(id)) continue;
            out.add(id);
            if (names != null) names.put(id, team.optString("displayName", team.optString("name", "")));
        }
        return out;
    }

    /** Pure: the clubs whose leads are wanted: the match's two, then the table's top TOP (each once). */
    public static List<String> wanted(List<String> order, String homeId, String awayId) {
        List<String> out = new ArrayList<>();
        for (String id : new String[]{homeId, awayId}) if (id != null && !id.isEmpty() && !out.contains(id)) out.add(id);
        int top = 0;
        for (String id : order == null ? new ArrayList<String>() : order) {
            if (top >= TOP) break;
            top++;
            if (!out.contains(id)) out.add(id);
        }
        return out;
    }

    // ---- kept on disk ---------------------------------------------------------------------------------------------------

    /** Pure: what is kept as JSON. */
    static JSONObject json(Kept k) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("season", k.season);
        o.put("checked", k.checked);
        JSONArray order = new JSONArray();
        for (String id : k.order) order.put(id);
        o.put("order", order);
        JSONObject names = new JSONObject();
        for (Map.Entry<String, String> e : k.names.entrySet()) names.put(e.getKey(), e.getValue());
        o.put("names", names);
        JSONObject leads = new JSONObject();
        for (Map.Entry<String, Lead> e : k.leads.entrySet()) {
            Lead l = e.getValue();
            leads.put(e.getKey(), new JSONObject().put("clubName", l.clubName).put("name", l.name).put("id", l.id)
                    .put("headshot", l.headshot).put("goals", l.goals));
        }
        o.put("leads", leads);
        return o;
    }

    /** Pure: what was kept, read back (null for nothing readable). */
    static Kept kept(JSONObject o) {
        if (o == null) return null;
        Kept k = new Kept();
        k.season = o.optInt("season");
        k.checked = o.optLong("checked");
        JSONArray order = o.optJSONArray("order");
        for (int i = 0; order != null && i < order.length(); i++) if (!order.optString(i).isEmpty()) k.order.add(order.optString(i));
        JSONObject names = o.optJSONObject("names");
        if (names != null) {
            for (java.util.Iterator<String> it = names.keys(); it.hasNext(); ) {
                String id = it.next();
                k.names.put(id, names.optString(id));
            }
        }
        JSONObject leads = o.optJSONObject("leads");
        if (leads != null) {
            for (java.util.Iterator<String> it = leads.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject x = leads.optJSONObject(id);
                if (x == null || x.optString("name").isEmpty() || x.optString("headshot").isEmpty()) continue;
                Lead l = new Lead();
                l.club = id;
                l.clubName = x.optString("clubName");
                l.name = x.optString("name");
                l.id = x.optString("id");
                l.headshot = x.optString("headshot");
                l.goals = x.optDouble("goals", 0);
                k.leads.put(id, l);
            }
        }
        return k;
    }

    private static File file(Context c, String slug) {
        String safe = slug == null ? "" : slug.replaceAll("[^a-z0-9._-]", "_");
        return new File(new File(c.getCacheDir(), DIR), safe + ".json");
    }

    /** What is kept for a competition (whatever its age; null: nothing). Off the main thread. */
    public static synchronized Kept kept(Context c, String slug) {
        if (c == null || slug == null || slug.isEmpty()) return null;
        File f = file(c, slug);
        if (!f.isFile()) return null;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return kept(new JSONObject(new String(b, StandardCharsets.UTF_8)));
        } catch (IOException | JSONException | RuntimeException e) {
            return null;
        }
    }

    private static synchronized void keep(Context c, String slug, Kept k) {
        File f = file(c, slug);
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
        File tmp = new File(f.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(json(k).toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }

    // ---- read (off the main thread) -------------------------------------------------------------------------------------

    /**
     * Reads what the pop-ups will want for a game, once and kept: the competition's clubs in order (its table, else its
     * teams), the leads of the match's two clubs and of the top TOP, their photos into the picture cache. What is kept
     * and fresh is not read again; a week on, or a new season, it is. Off the main thread; returns what is kept then.
     */
    public static Kept warm(Context c, String slug, String homeId, String awayId) {
        if (c == null || slug == null || slug.isEmpty()) return null;
        long now = System.currentTimeMillis();
        Kept k = kept(c, slug), old = k;
        boolean fresh = fresh(k, now);
        if (k == null || !fresh) {
            Kept n = new Kept();
            n.season = season(now);
            n.checked = now;
            try {
                n.order.addAll(order(new JSONObject(Net.text(STANDINGS + slug + "/standings")), n.names));
            } catch (IOException | JSONException | RuntimeException ignored) {
                // a cup: its teams
            }
            if (n.order.isEmpty()) {
                try {
                    n.order.addAll(teams(new JSONObject(Net.text(TEAMS + slug + "/teams")), n.names));
                } catch (IOException | JSONException | RuntimeException ignored) {
                    // none: the match's two only
                }
            }
            if (n.order.isEmpty() && k != null) n.order.addAll(k.order);
            k = n;
        }
        boolean changed = !fresh;
        for (String club : wanted(k.order, homeId, awayId)) {
            if (k.leads.containsKey(club)) continue;
            String name = k.names.get(club);
            Lead l = null;
            try {
                l = found(c, candidates(club, name, FixturePosters.roster(Net.text(FixturePosters.rosterUrl("soccer/" + slug, club))), CANDIDATES));
            } catch (IOException | RuntimeException ignored) {
                // tried again next time
            }
            // not read now (no network, no roster): the one kept before, until a read finds another
            if (l == null && old != null && old != k) l = old.leads.get(club);
            if (l != null) {
                k.leads.put(club, l);
                changed = true;
            }
        }
        if (changed) keep(c, slug, k);
        // their photos into the picture cache, so the pop-up reads them from the disk
        for (String club : wanted(k.order, homeId, awayId)) {
            Lead l = k.leads.get(club);
            if (l != null) PlayerFaces.picture(c, l.headshot, PHOTO_PX);
        }
        return k;
    }

    /**
     * The first of a club's candidates whose real photo is found through the app's own pipeline (PlayerFaces: ESPN's
     * headshot by his id, else the Premier League's cut-out, a name search at his club, his Wikipedia photo) and read into
     * the picture cache, with that photo's address; null when none of them has one. Off the main thread.
     */
    static Lead found(Context c, List<Lead> candidates) {
        PlayerFaces.Store store = PlayerFaces.store(c);
        long now = System.currentTimeMillis();
        for (Lead l : candidates) {
            String url;
            try {
                url = PlayerFaces.resolve(PlayerFaces.NET, store, now, l.name, l.clubName, l.id.isEmpty() ? null : l.id, null);
            } catch (RuntimeException e) {
                url = "";
            }
            if (url == null || url.isEmpty() || PlayerFaces.picture(c, url, PHOTO_PX) == null) continue;
            l.headshot = url;
            return l;
        }
        return null;
    }

    /** The leads kept for these clubs (none read now), by club. Off the main thread. */
    public static Map<String, Lead> leads(Context c, String slug, Collection<String> clubs) {
        Map<String, Lead> out = new LinkedHashMap<>();
        Kept k = kept(c, slug);
        if (k == null || clubs == null) return out;
        for (String id : clubs) {
            Lead l = k.leads.get(id);
            if (l != null) out.put(id, l);
        }
        return out;
    }
}
