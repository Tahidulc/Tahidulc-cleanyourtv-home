package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The poster engine's rules, the same on Homefield TV and the phone: which look a game gets and what it falls back to
 * (PosterLooks), which players it shows (PosterPlayers: never the staff, the injured only when too few others are left,
 * each player and photo once), the poster worker's manifest and its plates (PosterArt: every field optional, addresses
 * made whole, kept in memory and on disk), and every look drawn at every moment (MatchdayPoster), or not at all without
 * its photos. The players here are plain shapes standing where a photo would (the tests' stand-ins, never a face).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PosterEngineTest {

    // ---- which look, and what it falls back to ------------------------------------------------------------------------

    @Test public void aLookFallsBackToTheNextInTheFamilysOrderThenRound() {
        // the sofa, the first, is only ever the user's artwork: chosen, a game without it starts at the split panels, then
        // the matchday glow and on down the list
        List<PosterTheme> sofa = PosterLooks.chain(PosterLooks.SOFA, ComingUp.FOOTBALL);
        assertEquals(Arrays.asList(PosterLooks.ORDER).subList(1, PosterLooks.ORDER.length), sofa);
        assertFalse(sofa.contains(PosterTheme.EDITORIAL_CHESTERFIELD));
        // the matchday glow: the looks after it, then round to the split panels (the sofa passed over)
        assertEquals(Arrays.asList(PosterTheme.MATCHDAY_GLOW_SPLIT, PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF,
                PosterTheme.DIAGONAL_SIX_SLICE, PosterTheme.WPAP_POP_ART, PosterTheme.BROADCAST_CHEVRON, PosterTheme.NEON_ENERGY_BEAM,
                PosterTheme.BOKEH_TIERED_COLLAGE, PosterTheme.ARENA_SPOTLIGHT_DUEL,
                PosterTheme.SPLIT_PANEL_CHIAROSCURO), PosterLooks.chain("matchday_glow_split", ComingUp.FOOTBALL));
        // the last: round to the top, each look once, never the sofa
        List<PosterTheme> arena = PosterLooks.chain("arena_spotlight_duel", ComingUp.NBA);
        assertEquals(PosterTheme.ARENA_SPOTLIGHT_DUEL, arena.get(0));
        assertEquals(PosterTheme.SPLIT_PANEL_CHIAROSCURO, arena.get(1));
        assertEquals(10, arena.size());
        assertEquals(10, new HashSet<>(arena).size());
        // the drawn sofa stays a look (its drawing kept), only out of the chain
        assertTrue(PosterLooks.known(PosterLooks.SOFA));
        assertFalse(PosterLooks.drawn(PosterTheme.EDITORIAL_CHESTERFIELD));
        assertTrue(PosterLooks.drawn(PosterTheme.SPLIT_PANEL_CHIAROSCURO));
        // not a matchday look: none (the collage, the posters and compact draw themselves; the pop-ups' plates are not looks)
        assertTrue(PosterLooks.chain(ComingUp.COLLAGE, ComingUp.FOOTBALL).isEmpty());
        assertTrue(PosterLooks.chain(ComingUp.COMPACT, ComingUp.FOOTBALL).isEmpty());
        assertTrue(PosterLooks.chain(null, ComingUp.FOOTBALL).isEmpty());
        assertTrue(PosterLooks.chain("scoreboard_diagonal_banner", ComingUp.FOOTBALL).isEmpty());
    }

    @Test public void aRaceOrAFightGetsTheOneASideLooksOnly() {
        for (String sport : new String[]{ComingUp.F1, ComingUp.FIGHT, ComingUp.TENNIS}) {
            for (String choice : PosterLooks.NAMES) {
                List<PosterTheme> chain = PosterLooks.chain(choice, sport);
                assertEquals(choice + " for " + sport, 5, chain.size());
                for (PosterTheme t : chain) assertEquals(1, t.perSide);
            }
        }
        // three a side chosen, a race on: passed over, the next one-a-side look after it first
        assertEquals(PosterTheme.BROADCAST_CHEVRON, PosterLooks.chain("diagonal_six_slice", ComingUp.F1).get(0));
        assertEquals(PosterTheme.MATCHDAY_GLOW_SPLIT, PosterLooks.chain("split_panel_chiaroscuro", ComingUp.FIGHT).get(0));
        assertEquals(PosterTheme.MATCHDAY_GLOW_SPLIT, PosterLooks.chain(PosterLooks.SOFA, ComingUp.TENNIS).get(0));
    }

    @Test public void autoIsEachGamesOwnTheSameOnEveryDevice() {
        Set<PosterTheme> firsts = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            String id = "4018" + i;
            List<PosterTheme> a = PosterLooks.chain(PosterLooks.AUTO, ComingUp.FOOTBALL, id);
            assertEquals("the same every time", a, PosterLooks.chain(PosterLooks.AUTO, ComingUp.FOOTBALL, id));
            assertEquals(10, new HashSet<>(a).size());
            assertFalse("never the drawn sofa", a.contains(PosterTheme.EDITORIAL_CHESTERFIELD));
            firsts.add(a.get(0));
            // then the looks needing as many players a side or fewer, before any needing more
            int most = a.get(0).perSide;
            boolean more = false;
            for (PosterTheme t : a) {
                if (t.perSide > most) more = true;
                else assertFalse("fewer players before more: " + a, more);
            }
        }
        assertTrue("a look of each game's own: " + firsts, firsts.size() >= 4);
        // without a fixture: the suited looks in the family's order (the sofa only ever as the user's artwork)
        List<PosterTheme> plain = new ArrayList<>(PosterLooks.suited(ComingUp.FOOTBALL));
        plain.remove(PosterTheme.EDITORIAL_CHESTERFIELD);
        assertEquals(plain, PosterLooks.chain(PosterLooks.AUTO, ComingUp.FOOTBALL, ""));
        // a race's Auto: one a side only
        for (PosterTheme t : PosterLooks.chain(PosterLooks.AUTO, ComingUp.F1, "f1-2026-22")) assertEquals(1, t.perSide);
        // a chosen look is not turned round
        assertEquals(PosterLooks.chain(PosterLooks.SOFA, ComingUp.FOOTBALL), PosterLooks.chain(PosterLooks.SOFA, ComingUp.FOOTBALL, "4018"));
    }

    @Test public void eachLookShowsItsOwnNumberOfPlayersASide() {
        Map<PosterTheme, Integer> want = new HashMap<>();
        want.put(PosterTheme.EDITORIAL_CHESTERFIELD, 1);
        want.put(PosterTheme.SPLIT_PANEL_CHIAROSCURO, 2);
        want.put(PosterTheme.MATCHDAY_GLOW_SPLIT, 1);
        want.put(PosterTheme.SPLIT_GRUNGE_PROFILE, 1);
        want.put(PosterTheme.MONOCHROME_FACEOFF, 2);
        want.put(PosterTheme.DIAGONAL_SIX_SLICE, 3);
        want.put(PosterTheme.WPAP_POP_ART, 4);
        want.put(PosterTheme.BROADCAST_CHEVRON, 1);
        want.put(PosterTheme.NEON_ENERGY_BEAM, 1);
        want.put(PosterTheme.BOKEH_TIERED_COLLAGE, 3);
        want.put(PosterTheme.ARENA_SPOTLIGHT_DUEL, 1);
        MatchdayPoster.Data d = data(6);
        for (PosterTheme t : PosterLooks.ORDER) {
            assertEquals(t.name(), want.get(t).intValue(), t.perSide);
            // the first players, that many and no more, each once
            List<MatchdayPoster.Pic> home = MatchdayPoster.pics(t, d.home);
            assertEquals(t.perSide, home.size());
            assertEquals(t.perSide, new HashSet<>(home).size());
            assertEquals(d.home.pics.get(0), home.get(0));
        }
        d.recycle();
    }

    // ---- which players ---------------------------------------------------------------------------------------------------

    private static FixturePosters.Starter player(String name, String id, String pos, double goals, double known) {
        FixturePosters.Starter s = new FixturePosters.Starter(name, pos, "G".equals(pos));
        s.id = id;
        s.goals = goals;
        s.known = known;
        s.starter = false;
        return s;
    }

    private static List<String> names(List<FixturePosters.Starter> in) {
        List<String> out = new ArrayList<>();
        for (FixturePosters.Starter s : in) out.add(s.name);
        return out;
    }

    @Test public void theStaffAreNeverWordsLikeManagerOrCoach() {
        for (String r : new String[]{"Manager", "Head Coach", "Assistant", "Assistant Manager", "Goalkeeping coach", "Fitness Trainer",
                "Staff", "coach"}) {
            assertTrue(r, PosterPlayers.staff(r));
        }
        for (String r : new String[]{"Forward", "Midfielder", "G", "Centre-Back", "LEAD", "", null, "Coachman"}) {
            assertFalse(String.valueOf(r), PosterPlayers.staff(r));
        }
        assertTrue(PosterPlayers.outStatus("Out"));
        assertTrue(PosterPlayers.outStatus("Injured Reserve"));
        assertTrue(PosterPlayers.outStatus("Suspension"));
        assertFalse(PosterPlayers.outStatus("Active"));
        assertFalse(PosterPlayers.outStatus("Day-To-Day"));
        assertFalse(PosterPlayers.outStatus(null));
    }

    @Test public void aManagerIsNeverChosenEvenListedFirst() {
        // before the line-ups: the roster, its manager first with the most goals and fame a list could give him
        List<FixturePosters.Starter> roster = new ArrayList<>();
        roster.add(player("Mikel Arteta", "m1", "Manager", 99, 99));
        FixturePosters.Starter assistant = player("Albert Stuivenberg", "m2", "", 50, 50);
        assistant.role = "Assistant Coach";
        roster.add(assistant);
        roster.add(player("David Raya", "g1", "G", 0, 80));
        roster.add(player("Bukayo Saka", "p1", "F", 9, 90));
        roster.add(player("Declan Rice", "p2", "M", 4, 85));
        roster.add(player("Martin Odegaard", "p3", "M", 3, 88));
        List<FixturePosters.Starter> got = PosterPlayers.order(null, null, roster, 3, 10);
        assertEquals(Arrays.asList("Bukayo Saka", "Declan Rice", "Martin Odegaard"), names(got));
        // with the line-ups: a FotMob coach row first among the starters
        List<FixturePosters.Starter> lineup = new ArrayList<>();
        lineup.add(new FixturePosters.Starter("Mikel Arteta", "Coach", false));
        lineup.add(new FixturePosters.Starter("David Raya", "G", true));
        for (String n : new String[]{"Jurrien Timber", "William Saliba", "Gabriel Magalhaes", "Riccardo Calafiori", "Declan Rice",
                "Martin Odegaard", "Mikel Merino", "Bukayo Saka", "Leandro Trossard", "Viktor Gyokeres"}) {
            lineup.add(new FixturePosters.Starter(n, "M", false));
        }
        got = PosterPlayers.order(lineup, Collections.singletonList("Martin Odegaard"), roster, 4, 10);
        assertFalse(names(got).contains("Mikel Arteta"));
        assertFalse("never the goalkeeper", names(got).contains("David Raya"));
        assertEquals("the top scorer first", "Bukayo Saka", got.get(0).name);
        assertEquals("then the captain", "Martin Odegaard", got.get(1).name);
        assertEquals("then the best known", "Declan Rice", got.get(2).name);
        for (FixturePosters.Starter s : got) assertFalse(PosterPlayers.staff(s));
    }

    @Test public void theInjuredOnlyWhenTooFewOthersAreLeft() {
        List<FixturePosters.Starter> roster = new ArrayList<>();
        FixturePosters.Starter star = player("Kai Havertz", "p9", "F", 20, 95);
        star.out = true;
        roster.add(star);
        roster.add(player("Gabriel Martinelli", "p4", "F", 5, 70));
        roster.add(player("Leandro Trossard", "p5", "F", 3, 60));
        roster.add(player("David Raya", "g1", "G", 0, 80));
        // enough fit players for two a side: not him
        assertEquals(Arrays.asList("Gabriel Martinelli", "Leandro Trossard"), names(PosterPlayers.order(null, null, roster, 2, 10)));
        // three a side and two fit: him, after them
        assertEquals(Arrays.asList("Gabriel Martinelli", "Leandro Trossard", "Kai Havertz"),
                names(PosterPlayers.order(null, null, roster, 3, 10)));
    }

    @Test public void eachPlayerOnceByHisIdElseHisName() {
        List<FixturePosters.Starter> roster = new ArrayList<>();
        roster.add(player("Bukayo Saka", "p1", "F", 9, 90));
        roster.add(player("B. Saka", "p1", "F", 9, 90));
        roster.add(player("Gabriel Magalhães", "", "D", 4, 70));
        roster.add(player("Gabriel Magalhaes", "", "D", 4, 70));
        roster.add(player("William Saliba", "p6", "D", 1, 75));
        List<FixturePosters.Starter> got = PosterPlayers.order(null, null, roster, 3, 10);
        assertEquals(Arrays.asList("Bukayo Saka", "Gabriel Magalhães", "William Saliba"), names(got));
        // at most as many as asked to try
        assertEquals(2, PosterPlayers.order(null, null, roster, 2, 2).size());
    }

    @Test public void theWorkersAthletesFirstThenTheAppsEachPlayerAndPhotoOnce() {
        MatchdayPoster.Pic saka = figure("Bukayo Saka", "p1", 0xFF7A8899), rice = figure("Declan Rice", "p2", 0xFF7A8899);
        rice.url = "https://cdn.example.org/rice.png";
        MatchdayPoster.Pic sakaAgain = figure("bukayo saka", "p1", 0xFF7A8899);
        MatchdayPoster.Pic samePhoto = figure("Martin Odegaard", "p3", 0xFF7A8899);
        samePhoto.url = rice.url;
        MatchdayPoster.Pic odegaard = figure("Martin Odegaard", "p3", 0xFF7A8899);
        List<MatchdayPoster.Pic> got = PosterPlayers.merge(Arrays.asList(saka, rice), Arrays.asList(sakaAgain, samePhoto, odegaard));
        assertEquals(Arrays.asList(saka, rice, odegaard), got);
        // those let go are recycled (never drawn)
        assertNull(sakaAgain.photo);
        assertNull(samePhoto.photo);
        for (MatchdayPoster.Pic p : got) p.recycle();
    }

    @Test public void aPhotoIsTakenOnlyWithOneClearFace() {
        Bitmap b = figureBitmap(0xFF7A8899);
        // {middle x, middle y, apart, confidence, faces}: one face, sure, far enough apart
        assertNotNull(PosterPlayers.pic("A", "1", "u", b, new float[]{150, 100, 44, 1f, 1}));
        assertNull("two faces", PosterPlayers.pic("A", "1", "u", b, new float[]{150, 100, 44, 1f, 2}));
        assertNull("not sure", PosterPlayers.pic("A", "1", "u", b, new float[]{150, 100, 44, 0.1f, 1}));
        assertNull("too small", PosterPlayers.pic("A", "1", "u", b, new float[]{150, 100, 4, 1f, 1}));
        assertNull("no eyes", PosterPlayers.pic("A", "1", "u", b, null));
        MatchdayPoster.Pic p = PosterPlayers.pic("A", "1", "u", b, new float[]{150, 100, 44, 1f, 1});
        assertTrue("see-through round him: a cut-out", p.cutout);
        assertTrue(p.below > 300f);
        b.recycle();
    }

    // ---- the worker's manifest -------------------------------------------------------------------------------------------

    static final String BASE = "https://art.example.org/v3/posters_manifest.json";
    static final String SPLIT_TV = "https://art.example.org/v3/plates/740912-split-tv.webp";
    static final String SPLIT_PHONE = "https://art.example.org/v3/plates/740912-split-phone.webp";
    static final String GOAL_TV = "https://art.example.org/v3/goal/eng1-tv.webp";
    static final String SAKA_FRONTAL = "https://art.example.org/v3/cut/saka-frontal.png";

    static final String MANIFEST = "{\"promptVersion\": \"v3\", \"fixtures\": {"
            + "\"740912\": {\"league\": \"eng.1\", \"sport\": \"soccer\", \"season\": \"2026\","
            + "  \"home\": {\"id\": \"359\", \"name\": \"Arsenal\", \"abbr\": \"ARS\"},"
            + "  \"away\": {\"id\": \"360\", \"name\": \"Manchester United\", \"abbr\": \"MUN\"},"
            + "  \"venue\": {\"name\": \"Emirates Stadium\", \"city\": \"London\"},"
            + "  \"resolvedHomeKit\": {\"primaryHex\": \"#EF0107\", \"secondaryHex\": \"#FFFFFF\", \"kitId\": \"ars-h\", \"type\": \"home\"},"
            + "  \"resolvedAwayKit\": {\"primaryHex\": \"#1D2C5B\", \"type\": \"away\"},"
            + "  \"athletes\": {\"home\": ["
            + "    {\"id\": \"espn:1\", \"fullName\": \"Bukayo Saka\", \"role\": \"LEAD\", \"photo\": \"people/saka.png\","
            + "     \"poses\": {\"frontal\": {\"url\": \"cut/saka-frontal.png\", \"w\": 300, \"h\": 450, \"eyes\": [150, 100, 44]},"
            + "                \"profileLeft\": {\"url\": \"https://cdn.example.org/saka-left.png\"}}},"
            + "    {\"id\": \"espn:2\", \"fullName\": \"Mikel Arteta\", \"role\": \"Head Coach\", \"photo\": \"people/arteta.png\"},"
            + "    {\"id\": \"espn:3\", \"role\": \"LEAD\", \"photo\": \"people/nobody.png\"}],"
            + "   \"away\": [{\"fullName\": \"Bruno Fernandes\", \"photo\": \"../shared/bruno.png\"}]},"
            + "  \"themes\": {"
            + "    \"SPLIT_PANEL_CHIAROSCURO\": {\"tvUrl\": \"plates/740912-split-tv.webp\", \"phoneUrl\": \"plates/740912-split-phone.webp\"},"
            + "    \"EDITORIAL_CHESTERFIELD\": {\"phoneUrl\": \"plates/sofa-phone.webp\"},"
            + "    \"HOLOGRAM_STAGE\": {\"tvUrl\": \"plates/hologram.webp\"}}},"
            + "\"740913\": {}},"
            + "\"competitionGoalPopups\": {\"eng.1\": {\"tvUrl\": \"goal/eng1-tv.webp\"}}}";

    @Test public void theManifestIsReadWithAnyFieldMissing() {
        PosterArt.Manifest m = PosterArt.parse(MANIFEST, BASE);
        assertEquals("v3", m.promptVersion);
        assertEquals(2, m.fixtures.size());
        PosterArt.Fixture f = m.fixtures.get("740912");
        assertEquals("Emirates Stadium", f.venue);
        assertEquals("London", f.city);
        assertEquals("ARS", f.homeAbbr);
        assertEquals("Manchester United", f.awayName);
        assertEquals(0xFFEF0107, f.homeKit);
        assertEquals(0xFFFFFFFF, f.homeTrim);
        assertEquals(0xFF1D2C5B, f.awayKit);
        assertEquals("not given", 0, f.awayTrim);
        assertEquals("away", f.awayKitType);
        // the athletes: never the head coach, never one without a name; poses in the worker's order, the plain photo last
        assertEquals(2, f.athletes.size());
        PosterArt.Athlete saka = f.athletes.get(0);
        assertTrue(saka.home);
        assertEquals("Bukayo Saka", saka.name);
        assertEquals(3, saka.poses.size());
        assertEquals(MatchdayPoster.FRONTAL, saka.poses.get(0).pose);
        assertEquals(SAKA_FRONTAL, saka.poses.get(0).url);
        assertEquals(44f, saka.poses.get(0).eyes[2], 0.01f);
        assertEquals("an address of its own kept as it is", "https://cdn.example.org/saka-left.png", saka.poses.get(1).url);
        assertNull("no eyes given: looked for on the device", saka.poses.get(1).eyes);
        assertEquals("", saka.poses.get(2).pose);
        assertEquals("https://art.example.org/v3/people/saka.png", saka.poses.get(2).url);
        PosterArt.Athlete bruno = f.athletes.get(1);
        assertFalse(bruno.home);
        assertEquals("https://art.example.org/shared/bruno.png", bruno.poses.get(0).url);
        // the looks: one without its TV plate is none; one the app does not know is passed over
        assertEquals(1, f.plates.size());
        assertEquals(SPLIT_TV, f.plates.get(PosterTheme.SPLIT_PANEL_CHIAROSCURO).tvUrl);
        assertEquals(SPLIT_PHONE, f.plates.get(PosterTheme.SPLIT_PANEL_CHIAROSCURO).phoneUrl);
        assertFalse("no people unless the entry says so", f.plates.get(PosterTheme.SPLIT_PANEL_CHIAROSCURO).people);
        // a fixture with nothing in it is still there, empty
        PosterArt.Fixture empty = m.fixtures.get("740913");
        assertTrue(empty.athletes.isEmpty());
        assertTrue(empty.plates.isEmpty());
        assertEquals(0, empty.homeKit);
        assertEquals(GOAL_TV, m.goalPopups.get("eng.1")[0]);
        assertEquals("", m.goalPopups.get("eng.1")[1]);
        // nothing to read: an empty manifest, never a fault
        for (String bad : new String[]{null, "", "{", "[]", "{\"fixtures\": 7}"}) {
            PosterArt.Manifest e = PosterArt.parse(bad, BASE);
            assertTrue(e.fixtures.isEmpty());
            assertTrue(e.goalPopups.isEmpty());
        }
    }

    @Test public void addressesAreMadeWholeAgainstTheManifests() {
        assertEquals("https://art.example.org/v3/plates/a.webp", PosterArt.resolve(BASE, "plates/a.webp"));
        assertEquals("https://art.example.org/root.webp", PosterArt.resolve(BASE, "/root.webp"));
        assertEquals("https://art.example.org/shared/b.webp", PosterArt.resolve(BASE, "../shared/b.webp"));
        assertEquals("https://other.example.org/c.webp", PosterArt.resolve(BASE, "https://other.example.org/c.webp"));
        assertEquals("", PosterArt.resolve("", "plates/a.webp"));
        assertEquals("", PosterArt.resolve(BASE, ""));
        assertEquals("", PosterArt.resolve(BASE, "null"));
        assertEquals("", PosterArt.resolve(BASE, null));
        // the address as saved: only http(s)
        assertEquals("https://art.example.org/m.json", PosterArt.clean("  https://art.example.org/m.json "));
        assertEquals("", PosterArt.clean("file:///sdcard/m.json"));
        assertEquals("", PosterArt.clean("javascript:alert(1)"));
        assertEquals("", PosterArt.clean(null));
        // a Coming up panel's fixture: ESPN's id, the last part of its key on either app
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "football:740912";
        assertEquals("740912", PosterArt.fixtureId(p));
        p.key = "game:nba:401810001";
        assertEquals("401810001", PosterArt.fixtureId(p));
        // decoded down by a power of two, never smaller than drawn
        assertEquals(1, PosterArt.sample(1080, 1350, 1080, 1350));
        assertEquals(2, PosterArt.sample(2160, 2700, 1080, 1350));
        assertEquals(4, PosterArt.sample(2160, 2700, 540, 675));
        assertEquals(1, PosterArt.sample(1000, 1000, 600, 600));
    }

    /** The network as the tests have it: the bytes kept for each address, and every address asked for. */
    static final class FakeNet implements PosterArt.Fetch {
        final Map<String, byte[]> at = new HashMap<>();
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());

        @Override public byte[] get(String url, int max) {
            asked.add(url);
            byte[] b = at.get(url);
            return b == null || b.length > max ? null : b;
        }

        int times(String url) {
            return Collections.frequency(asked, url);
        }
    }

    static byte[] png(int w, int h, int colour) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        b.recycle();
        return out.toByteArray();
    }

    static FakeNet net() {
        FakeNet net = new FakeNet();
        net.at.put(BASE, MANIFEST.getBytes(StandardCharsets.UTF_8));
        net.at.put(SPLIT_TV, png(800, 1000, 0xFF20324A));
        net.at.put(SPLIT_PHONE, png(400, 500, 0xFF20324A));
        net.at.put(GOAL_TV, png(320, 180, 0xFF102040));
        return net;
    }

    @Test public void aPlateComesOnceThenFromMemoryThenFromDisk() {
        Context c = RuntimeEnvironment.getApplication();
        FakeNet net = net();
        PosterArt art = new PosterArt(c, net).at(BASE);
        Bitmap b = art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350);
        assertNotNull(b);
        assertEquals(1, net.times(SPLIT_TV));
        assertEquals("the phone's plate only for a small poster", 0, net.times(SPLIT_PHONE));
        // again: from memory, a copy of its own to recycle
        Bitmap again = art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350);
        assertNotNull(again);
        assertNotSame(b, again);
        assertEquals(1, net.times(SPLIT_TV));
        assertEquals(1, net.times(BASE));
        b.recycle();
        assertFalse("its own copy, still whole", again.isRecycled());
        again.recycle();
        // nothing in memory (a new start): the manifest asked again, the plate read from the disk
        art.forget();
        Bitmap third = art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350);
        assertNotNull(third);
        assertEquals(2, net.times(BASE));
        assertEquals(1, net.times(SPLIT_TV));
        third.recycle();
    }

    @Test public void aPlateIsDecodedToTheSizeDrawnAndThePhonesForASmallPoster() {
        Context c = RuntimeEnvironment.getApplication();
        FakeNet net = net();
        PosterArt art = new PosterArt(c, net).at(BASE);
        // the TV's plate (800 across) drawn at 900: as it is, never decoded smaller than drawn
        Bitmap big = art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 900, 1125);
        assertEquals(800, big.getWidth());
        assertEquals(0, net.times(SPLIT_PHONE));
        big.recycle();
        Bitmap phone = art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 100, 125);
        assertEquals(1, net.times(SPLIT_PHONE));
        assertEquals("the phone's 400 across decoded down to 100", 100, phone.getWidth());
        phone.recycle();
    }

    @Test public void noPlateAndTheLookDrawsItsOwn() {
        Context c = RuntimeEnvironment.getApplication();
        FakeNet net = net();
        PosterArt art = new PosterArt(c, net).at(BASE);
        assertNull("no TV plate for the sofa", art.plate(PosterTheme.EDITORIAL_CHESTERFIELD, "740912", "eng.1", 1080, 1350));
        assertNull("a fixture it has nothing for", art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "999", "eng.1", 1080, 1350));
        assertNull(art.plate(null, "740912", "eng.1", 1080, 1350));
        assertNull(art.plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 0, 0));
        // the goal pop-up's by its competition
        Bitmap goal = art.plate(PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP, "740912", "eng.1", 1600, 900);
        assertNotNull(goal);
        goal.recycle();
        assertNull(art.plate(PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP, "1", "esp.1", 1600, 900));
        // no address set: nothing asked of the network at all
        FakeNet quiet = net();
        assertNull(new PosterArt(c, quiet).at("").plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350));
        assertTrue(quiet.asked.isEmpty());
        // a plate that does not come: none
        net.at.remove(SPLIT_TV);
        assertNull(new PosterArt(c, net).at(BASE).plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350));
        assertEquals(1, net.times(SPLIT_TV));
        // a manifest that does not come (and none kept): none
        assertNull(new PosterArt(c, net).at("https://art.example.org/v4/posters_manifest.json")
                .plate(PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", "eng.1", 1080, 1350));
        // and the drawn poster as its plate: the look made all the same
        MatchdayPoster.Data d = data(2);
        assertNull(d.plate);
        Bitmap made = MatchdayPoster.make(c, PosterTheme.SPLIT_PANEL_CHIAROSCURO, d, MatchdayPoster.PRE, -1, -1, 216, 270, 270);
        assertNotNull(made);
        made.recycle();
        d.recycle();
    }

    @Test public void theManifestFromTheDiskWhenTheNetworkIsDown() {
        Context c = RuntimeEnvironment.getApplication();
        FakeNet net = net();
        assertNotNull(new PosterArt(c, net).at(BASE).manifest(1_000L));
        FakeNet down = new FakeNet();
        PosterArt art = new PosterArt(c, down).at(BASE);
        PosterArt.Manifest m = art.manifest(2_000L);
        assertNotNull(m);
        assertTrue(m.fixtures.containsKey("740912"));
        assertEquals(1, down.times(BASE));
        // not asked again until a while has passed
        assertNotNull(art.manifest(3_000L));
        assertEquals(1, down.times(BASE));
        art.manifest(2_000L + PosterArt.RETRY_MS + 1);
        assertEquals(2, down.times(BASE));
        // a fresh one is kept for half an hour
        FakeNet up = net();
        PosterArt kept = new PosterArt(c, up).at(BASE);
        kept.manifest(10_000L);
        kept.manifest(10_000L + PosterArt.MANIFEST_MS - 1);
        assertEquals(1, up.times(BASE));
        kept.manifest(10_000L + PosterArt.MANIFEST_MS + 1);
        assertEquals(2, up.times(BASE));
    }

    @Test public void theWorkersCutOutsAreItsPlayersWithTheirEyesAsSent() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        FakeNet net = net();
        Bitmap cut = figureBitmap(0xFF7A8899);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        cut.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        cut.recycle();
        net.at.put(SAKA_FRONTAL, bytes.toByteArray());
        PosterArt art = new PosterArt(c, net).at(BASE);
        PosterArt.Fixture fx = art.fixture("740912", 1_000L);
        assertNotNull(fx);
        Set<String> used = new HashSet<>();
        List<MatchdayPoster.Pic> home = PosterPlayers.manifest(art, fx, true, 300, used);
        assertEquals(1, home.size());
        MatchdayPoster.Pic saka = home.get(0);
        assertEquals("Bukayo Saka", saka.name);
        assertEquals(MatchdayPoster.FRONTAL, saka.pose);
        assertTrue(saka.cutout);
        assertEquals(150f, saka.cx, 0.5f);
        assertEquals(44f, saka.ed, 0.5f);
        assertTrue(used.contains(SAKA_FRONTAL));
        // his photo taken: not again for anyone
        assertTrue(PosterPlayers.manifest(art, fx, true, 300, used).isEmpty());
        // the away side's photo does not come: none (the app's own follow)
        assertTrue(PosterPlayers.manifest(art, fx, false, 300, new HashSet<>()).isEmpty());
        saka.recycle();
    }

    // ---- the user's own artwork: full-art plates ---------------------------------------------------------------------------

    static final String ART = "https://art.example.org/v2/posters_manifest.json";

    /** A manifest with a fixture's own artwork and three pairs' (the reverse of one among them, a bad key, an unknown look). */
    static final String ART_MANIFEST = "{"
            + "\"fixtures\": {\"740912\": {\"themes\": {"
            + "  \"SPLIT_GRUNGE_PROFILE\": {\"tvUrl\": \"own/grunge.webp\", \"people\": true, \"w\": 1227, \"h\": 1536, \"keep\": [0, 0, 1, 1]},"
            + "  \"SPLIT_PANEL_CHIAROSCURO\": {\"tvUrl\": \"own/split.webp\", \"keep\": [0.6, 0, 0.4, 1]}"
            + "}}},"
            + "\"pairs\": {"
            + "  \"football:359-360\": {\"homeName\": \"Arsenal\", \"awayName\": \"Manchester United\", \"themes\": {"
            + "    \"SPLIT_GRUNGE_PROFILE\": {\"tvUrl\": \"pair/grunge.webp\", \"people\": true},"
            + "    \"MONOCHROME_FACEOFF\": {\"tvUrl\": \"pair/faceoff.webp\", \"phoneUrl\": \"pair/faceoff-phone.webp\", \"people\": true,"
            + "                             \"w\": 1037, \"h\": 1536, \"keep\": [0.1, 0.2, 0.9, 0.95]},"
            + "    \"NOT_A_LOOK\": {\"tvUrl\": \"pair/x.webp\", \"people\": true}}},"
            + "  \"Football:382-132\": {\"themes\": {\"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"pair/sofa.webp\", \"people\": true, \"keep\": [0, 0, 1, 1, 1]}}},"
            + "  \"football359-360\": {\"themes\": {\"WPAP_POP_ART\": {\"tvUrl\": \"pair/bad.webp\", \"people\": true}}},"
            + "  \"football:86-83\": {\"themes\": {\"DIAGONAL_SIX_SLICE\": {\"people\": true}}}"
            + "}}";

    @Test public void aPlateWithThePlayersInItIsReadWithItsShapeAndThePartToKeep() {
        PosterArt.Manifest m = PosterArt.parse(ART_MANIFEST, ART);
        PosterArt.Plate own = m.fixtures.get("740912").plates.get(PosterTheme.SPLIT_GRUNGE_PROFILE);
        assertTrue(own.people);
        assertEquals("https://art.example.org/v2/own/grunge.webp", own.tvUrl);
        assertEquals(1227, own.w);
        assertEquals(1536, own.h);
        assertEquals(4, own.keep.length);
        assertEquals(1f, own.keep[3], 0f);
        // without people: a background only; a part to keep the wrong way round: none
        PosterArt.Plate split = m.fixtures.get("740912").plates.get(PosterTheme.SPLIT_PANEL_CHIAROSCURO);
        assertFalse(split.people);
        assertNull(split.keep);
        assertEquals(0, split.w);
        // five numbers, or out of 0..1: none
        assertNull(m.pairs.get("football:382-132").plates.get(PosterTheme.EDITORIAL_CHESTERFIELD).keep);
        assertNull(PosterArt.keep(new org.json.JSONArray(Arrays.asList(0, 0, 1.2, 1))));
        assertNull(PosterArt.keep(null));
        // the phone's picture for a small poster, the TV's otherwise
        PosterArt.Plate faceoff = m.pairs.get("football:359-360").plates.get(PosterTheme.MONOCHROME_FACEOFF);
        assertEquals("https://art.example.org/v2/pair/faceoff-phone.webp", faceoff.url(400));
        assertEquals("https://art.example.org/v2/pair/faceoff.webp", faceoff.url(1080));
        assertEquals(0.95f, faceoff.keep[3], 1e-6f);
    }

    @Test public void aPairIsItsHomeSideOnTheLeftNeverTheReverseFixture() {
        assertEquals("football:359-360", PosterArt.pairKey("Football", " 359", "360 "));
        assertEquals("", PosterArt.pairKey("football", "", "360"));
        assertEquals("", PosterArt.pairKey(null, "359", "360"));
        PosterArt.Manifest m = PosterArt.parse(ART_MANIFEST, ART);
        // the keys read in one way (the sport's case), a key without its sport or its two sides let go, an entry without a
        // picture none, a look the app does not know left out
        assertEquals(new HashSet<>(Arrays.asList("football:359-360", "football:382-132")), m.pairs.keySet());
        assertFalse(m.pairs.get("football:359-360").plates.containsKey(null));
        assertEquals(2, m.pairs.get("football:359-360").plates.size());
        assertEquals("Manchester United", m.pairs.get("football:359-360").awayName);
        // Arsenal v Manchester United on any date: the pair's pictures
        String ars = PosterArt.pairKey("football", "359", "360");
        assertEquals("https://art.example.org/v2/pair/faceoff.webp", PosterArt.entry(m, PosterTheme.MONOCHROME_FACEOFF, "401", ars).tvUrl);
        assertEquals(Arrays.asList(PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF), PosterArt.peopleLooks(m, "401", ars));
        // the reverse fixture (United at home): never Arsenal's picture, never mirrored
        String reverse = PosterArt.pairKey("football", "360", "359");
        assertNull(PosterArt.entry(m, PosterTheme.MONOCHROME_FACEOFF, "402", reverse));
        assertTrue(PosterArt.peopleLooks(m, "402", reverse).isEmpty());
        // another sport with the same ids: not theirs
        assertTrue(PosterArt.peopleLooks(m, "403", PosterArt.pairKey("nba", "359", "360")).isEmpty());
    }

    @Test public void aFixturesOwnArtworkWinsOverItsPairs() {
        PosterArt.Manifest m = PosterArt.parse(ART_MANIFEST, ART);
        String key = PosterArt.pairKey("football", "359", "360");
        assertEquals("https://art.example.org/v2/own/grunge.webp", PosterArt.entry(m, PosterTheme.SPLIT_GRUNGE_PROFILE, "740912", key).tvUrl);
        // a look the fixture has none for: the pair's
        assertEquals("https://art.example.org/v2/pair/faceoff.webp", PosterArt.entry(m, PosterTheme.MONOCHROME_FACEOFF, "740912", key).tvUrl);
        // the fixture's background (no people) is not a full-art look
        assertEquals(Arrays.asList(PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF), PosterArt.peopleLooks(m, "740912", key));
        assertNull(PosterArt.entry(m, PosterTheme.BROADCAST_CHEVRON, "740912", key));
        assertNull(PosterArt.entry(null, PosterTheme.BROADCAST_CHEVRON, "740912", key));
    }

    @Test public void theAppsOwnPackIsReadFromItsAssetsUnderTheAddresssManifest() {
        assertEquals("asset:///posters/sofa_rma_bar.webp", PosterArt.resolve(PosterArt.PACK_BASE, "sofa_rma_bar.webp"));
        assertEquals("asset:///posters/sub/a.webp", PosterArt.resolve(PosterArt.PACK_BASE, "./sub/a.webp"));
        assertEquals("posters/sofa_rma_bar.webp", PosterArt.assetPath("asset:///posters/sofa_rma_bar.webp"));
        assertNull("never out of its folder", PosterArt.assetPath("asset:///posters/../secret.json"));
        assertNull(PosterArt.assetPath("https://art.example.org/a.webp"));
        // the pack under the address's: a fixture in both is the address's, the pack's looks it has none for added
        PosterArt.Manifest pack = PosterArt.parse("{\"fixtures\": {\"740912\": {\"themes\": {"
                + "\"SPLIT_GRUNGE_PROFILE\": {\"tvUrl\": \"g.webp\", \"people\": true},"
                + "\"DIAGONAL_SIX_SLICE\": {\"tvUrl\": \"six.webp\", \"people\": true}}}},"
                + "\"pairs\": {\"football:86-83\": {\"themes\": {\"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"sofa.webp\", \"people\": true}}},"
                + "            \"football:359-360\": {\"themes\": {\"BROADCAST_CHEVRON\": {\"tvUrl\": \"chev.webp\", \"people\": true}}}}}",
                PosterArt.PACK_BASE);
        PosterArt.Manifest remote = PosterArt.parse(ART_MANIFEST, ART);
        PosterArt.Manifest both = PosterArt.merge(remote, pack);
        assertEquals("https://art.example.org/v2/own/grunge.webp",
                PosterArt.entry(both, PosterTheme.SPLIT_GRUNGE_PROFILE, "740912", "").tvUrl);
        assertEquals("asset:///posters/six.webp", PosterArt.entry(both, PosterTheme.DIAGONAL_SIX_SLICE, "740912", "").tvUrl);
        assertEquals("asset:///posters/sofa.webp", PosterArt.entry(both, PosterTheme.EDITORIAL_CHESTERFIELD, "1", "football:86-83").tvUrl);
        assertEquals("asset:///posters/chev.webp", PosterArt.entry(both, PosterTheme.BROADCAST_CHEVRON, "1", "football:359-360").tvUrl);
        assertEquals("https://art.example.org/v2/pair/faceoff.webp",
                PosterArt.entry(both, PosterTheme.MONOCHROME_FACEOFF, "1", "football:359-360").tvUrl);
        // the manifests as read are left as they were
        assertNull(PosterArt.entry(remote, PosterTheme.DIAGONAL_SIX_SLICE, "740912", ""));
        assertEquals(1, pack.pairs.get("football:359-360").plates.size());
        // either alone
        assertEquals(pack, PosterArt.merge(null, pack));
        assertEquals(remote, PosterArt.merge(remote, null));
    }

    @Test public void thePackIsUsedWithNoAddressSetAndItsPicturesComeFromTheAssets() {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, byte[]> files = new HashMap<>();
        files.put(PosterArt.PACK, ("{\"pairs\": {\"football:359-360\": {\"themes\": {"
                + "\"MONOCHROME_FACEOFF\": {\"tvUrl\": \"faceoff.webp\", \"people\": true, \"w\": 600, \"h\": 900}}}}}")
                .getBytes(StandardCharsets.UTF_8));
        files.put("posters/faceoff.webp", png(600, 900, 0xFF443322));
        FakeNet quiet = new FakeNet();
        PosterArt art = new PosterArt(c, quiet).at("").assets(path -> files.containsKey(path)
                ? new java.io.ByteArrayInputStream(files.get(path)) : null);
        assertEquals(Arrays.asList(PosterTheme.MONOCHROME_FACEOFF), art.peopleLooks("401", "football", "359", "360"));
        PosterArt.Plate e = art.entry(PosterTheme.MONOCHROME_FACEOFF, "401", "football", "359", "360");
        Bitmap b = art.picture(e, 300, 450);
        assertNotNull(b);
        assertEquals("decoded down to the size drawn", 300, b.getWidth());
        b.recycle();
        assertTrue("never fetched: the pack is the app's own", quiet.asked.isEmpty());
        // a people plate is never handed out as a background (PlateSource)
        assertNull(art.plate(PosterTheme.MONOCHROME_FACEOFF, "401", "eng.1", 300, 450));
        // no pack at all: nothing
        PosterArt none = new PosterArt(c, quiet).at("").assets(null);
        assertTrue(none.peopleLooks("401", "football", "359", "360").isEmpty());
    }

    /** The sports app's poster service's manifest in its own shape (the one with "schemaVersion"): two made-up sides. */
    static final String SERVICE_BASE = "https://posters.example.org/posters/posters_manifest.json";
    static final String SERVICE_MANIFEST = "{"
            + "\"schemaVersion\": 1, \"promptVersion\": \"pv2\", \"season\": \"2026-27\", \"likeness\": \"named\","
            + "\"fixtures\": {"
            + " \"football:740912\": {\"sport\": \"football\", \"competitionId\": \"eng.1\", \"competitionName\": \"Premier League\","
            + "  \"venue\": {\"name\": \"Northbridge Park\", \"city\": \"Northbridge\"},"
            + "  \"home\": {\"id\": \"901\", \"name\": \"Northbridge\", \"abbr\": \"NOR\"},"
            + "  \"away\": {\"id\": \"902\", \"name\": \"Riverside\", \"abbr\": \"RIV\"},"
            + "  \"resolvedHomeKit\": {\"kitId\": \"home\", \"primaryHex\": \"#7A0026\", \"secondaryHex\": \"#9BD3F0\", \"colorName\": \"claret\"},"
            + "  \"resolvedAwayKit\": {\"kitId\": \"third\", \"primaryHex\": \"#F2F2F2\", \"colorName\": \"white\"},"
            + "  \"athletes\": {\"home\": [{\"id\": \"11\", \"shortName\": \"J. Testwell\", \"role\": \"LEAD\"}], \"away\": []},"
            + "  \"curatedTheme\": \"EDITORIAL_CHESTERFIELD\","
            + "  \"themes\": {"
            + "   \"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"art/2026-27/football_740912/sofa_tv.webp\","
            + "     \"phoneUrl\": \"art/2026-27/football_740912/sofa_phone.webp\","
            + "     \"thumbUrl\": \"art/2026-27/football_740912/sofa_thumb.webp\", \"aspect\": \"4:5\", \"w\": 1280, \"h\": 1600,"
            + "     \"dominantColorA\": \"#7A0026\", \"dominantColorB\": \"#F2F2F2\", \"cacheKey\": \"k1\"},"
            + "   \"MONOCHROME_FACEOFF\": {\"tvUrl\": \"art/2026-27/football_740912/faceoff_tv.webp\", \"aspect\": \"2:3\", \"w\": 1067, \"h\": 1600},"
            + "   \"NEON_ENERGY_BEAM\": {\"tvUrl\": \"art/2026-27/football_740912/neon_tv.webp\", \"people\": false},"
            + "   \"SCOREBOARD_DIAGONAL_BANNER\": {\"aspect\": \"21:9\", \"variants\": {\"composed\": {\"tvUrl\": \"art/banner_tv.webp\"}}},"
            + "   \"SCOREBOARD_TROPHY_GOAL_POPUP\": {\"tvUrl\": \"art/odd_tv.webp\"}}},"
            + " \"f1:29950000\": {\"sport\": \"f1\", \"themes\": {"
            + "   \"ARENA_SPOTLIGHT_DUEL\": {\"tvUrl\": \"art/2026-27/f1_29950000/duel_tv.webp\", \"w\": 1280, \"h\": 1600}}},"
            + " \"football:\": {\"themes\": {\"WPAP_POP_ART\": {\"tvUrl\": \"art/none.webp\"}}}},"
            + "\"competitionGoalPopups\": {\"eng.1\": {\"tvUrl\": \"art/2026-27/goal_popups/eng.1/goal_tv.webp\", \"phoneUrl\": \"art/goal_phone.webp\"}}}";

    @Test public void theSportsAppsManifestIsReadAsItIsItsPostersWholePictures() {
        PosterArt.Manifest m = PosterArt.parse(SERVICE_MANIFEST, SERVICE_BASE);
        // a fixture is found by the id the apps ask with, not by its "sport:id" key; a key with no id is none
        assertEquals(2, m.fixtures.size());
        assertNull(m.fixtures.get("football:740912"));
        PosterArt.Fixture f = m.fixtures.get("740912");
        assertEquals("740912", f.id);
        assertEquals("eng.1", f.league);
        assertEquals("Northbridge", f.homeName);
        assertEquals("RIV", f.awayAbbr);
        assertEquals("Northbridge Park", f.venue);
        assertEquals(0xFF7A0026, f.homeKit);
        assertEquals("a kit's type from its id when that is all there is", "home", f.homeKitType);
        assertEquals("third", f.awayKitType);
        // its posters are whole pictures with the players in them: people without being told, their size as sent
        PosterArt.Plate sofa = f.plates.get(PosterTheme.EDITORIAL_CHESTERFIELD);
        assertTrue(sofa.people);
        assertEquals("https://posters.example.org/posters/art/2026-27/football_740912/sofa_tv.webp", sofa.tvUrl);
        assertEquals("https://posters.example.org/posters/art/2026-27/football_740912/sofa_phone.webp", sofa.phoneUrl);
        assertEquals(1280, sofa.w);
        assertEquals(1600, sofa.h);
        assertNull("no part to keep given: the look's own words", sofa.keep);
        assertTrue(f.plates.get(PosterTheme.MONOCHROME_FACEOFF).people);
        assertFalse("an entry that says it is a background is one", f.plates.get(PosterTheme.NEON_ENERGY_BEAM).people);
        // its banner (variants, no picture of its own) and a pop-up's plate among the looks are passed over, and so are
        // its goal pop-ups: they have the players drawn in, where the apps put photos on a background
        assertEquals(3, f.plates.size());
        assertTrue(m.goalPopups.isEmpty());
        assertTrue(m.fixtures.get("29950000").plates.get(PosterTheme.ARENA_SPOTLIGHT_DUEL).people);
        assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.MONOCHROME_FACEOFF), PosterArt.peopleLooks(m, "740912", ""));
        // the apps' own manifest (no "schemaVersion") is read as before: no people unless told, its goal pop-ups kept
        PosterArt.Manifest own = PosterArt.parse(MANIFEST, BASE);
        assertFalse(own.fixtures.get("740912").plates.get(PosterTheme.SPLIT_PANEL_CHIAROSCURO).people);
        assertEquals(GOAL_TV, own.goalPopups.get("eng.1")[0]);
        // the keys and the kits' types
        assertEquals("740912", PosterArt.id("football:740912"));
        assertEquals("401", PosterArt.id("game:nba:401"));
        assertEquals("740912", PosterArt.id(" 740912 "));
        assertEquals("", PosterArt.id("football:"));
        assertEquals("", PosterArt.id(null));
        assertEquals("away", PosterArt.kitType(" Away "));
        assertEquals("", PosterArt.kitType("901-2026-27-home"));
        assertEquals("", PosterArt.kitType(null));
    }

    @Test public void theServicesPicturesBuiltInSitUnderTheUsersOwn() {
        Context c = RuntimeEnvironment.getApplication();
        assertEquals("asset:///posters/service/art/2026-27/football_740912/sofa_tv.webp",
                PosterArt.resolve(PosterArt.SERVICE_BASE, "art/2026-27/football_740912/sofa_tv.webp"));
        assertEquals("posters/service/art/2026-27/football_740912/sofa_tv.webp",
                PosterArt.assetPath("asset:///posters/service/art/2026-27/football_740912/sofa_tv.webp"));
        Map<String, byte[]> files = new HashMap<>();
        files.put(PosterArt.PACK, ("{\"pairs\": {\"football:901-902\": {\"themes\": {"
                + "\"SPLIT_GRUNGE_PROFILE\": {\"tvUrl\": \"grunge.webp\", \"people\": true, \"w\": 600, \"h\": 750}}}}}")
                .getBytes(StandardCharsets.UTF_8));
        files.put(PosterArt.SERVICE, SERVICE_MANIFEST.getBytes(StandardCharsets.UTF_8));
        files.put("posters/grunge.webp", png(600, 750, 0xFF223344));
        files.put("posters/service/art/2026-27/football_740912/sofa_tv.webp", png(640, 800, 0xFF7A0026));
        files.put("posters/service/art/2026-27/football_740912/sofa_phone.webp", png(400, 500, 0xFF7A0026));
        FakeNet quiet = new FakeNet();
        PosterArt.Assets from = path -> files.containsKey(path) ? new java.io.ByteArrayInputStream(files.get(path)) : null;
        PosterArt art = new PosterArt(c, quiet).at("").assets(from);
        // the game's own pictures from the service, its two sides' from the user's own pack, in the family's order
        assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF),
                art.peopleLooks("740912", "football", "901", "902"));
        // another game of the same two sides: only the pair's
        assertEquals(Arrays.asList(PosterTheme.SPLIT_GRUNGE_PROFILE), art.peopleLooks("740999", "football", "901", "902"));
        PosterArt.Plate e = art.entry(PosterTheme.EDITORIAL_CHESTERFIELD, "740912", "football", "901", "902");
        assertEquals("asset:///posters/service/art/2026-27/football_740912/sofa_tv.webp", e.tvUrl);
        Bitmap small = art.picture(e, 400, 500), big = art.picture(e, 1280, 1600);
        assertNotNull("the phone's picture for a small poster", small);
        assertNotNull(big);
        small.recycle();
        big.recycle();
        assertTrue("never fetched: built into the app", quiet.asked.isEmpty());
        assertNull("a picture with the players in it is never a background", art.plate(PosterTheme.EDITORIAL_CHESTERFIELD, "740912", "eng.1", 400, 500));
        // the service's alone, with no pack of the user's own
        files.remove(PosterArt.PACK);
        PosterArt only = new PosterArt(c, quiet).at("").assets(from);
        assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.MONOCHROME_FACEOFF),
                only.peopleLooks("740912", "football", "901", "902"));
        // and from its address: the same manifest, its pictures fetched
        FakeNet net = new FakeNet();
        net.at.put(SERVICE_BASE, SERVICE_MANIFEST.getBytes(StandardCharsets.UTF_8));
        net.at.put("https://posters.example.org/posters/art/2026-27/football_740912/sofa_phone.webp", png(400, 500, 0xFF7A0026));
        PosterArt live = new PosterArt(c, net).at(SERVICE_BASE).assets(null);
        Bitmap got = live.picture(live.entry(PosterTheme.EDITORIAL_CHESTERFIELD, "740912", "football", "901", "902"), 400, 500);
        assertNotNull(got);
        got.recycle();
        assertTrue(net.asked.contains("https://posters.example.org/posters/art/2026-27/football_740912/sofa_phone.webp"));
    }

    /** A network one of whose addresses answers only when let go (the others at once), to hold a read open in a test. */
    static final class SlowNet implements PosterArt.Fetch {
        final Map<String, byte[]> at = new HashMap<>();
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());
        final java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        volatile String slow = "";

        @Override public byte[] get(String url, int max) {
            asked.add(url);
            if (url.equals(slow)) {
                entered.countDown();
                try {
                    release.await(30, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] b = at.get(url);
            return b == null || b.length > max ? null : b;
        }

        int times(String url) {
            return Collections.frequency(asked, url);
        }
    }

    /** Runs work on a thread of its own and waits ms for it; true when it finished in that time. */
    static boolean within(long ms, Runnable work) throws InterruptedException {
        Thread t = new Thread(work, "poster-test");
        t.setDaemon(true);
        t.start();
        t.join(ms);
        return !t.isAlive();
    }

    @Test public void aSlowPictureHoldsNoOtherPictureUpAndIsFetchedOnce() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        String slow = "https://slow.example.org/art/slow_tv.webp", quick = "https://slow.example.org/art/quick_tv.webp";
        SlowNet net = new SlowNet();
        net.at.put(slow, png(80, 100, 0xFF112233));
        net.at.put(quick, png(80, 100, 0xFF445566));
        net.slow = slow;
        PosterArt art = new PosterArt(c, net).at("");
        Bitmap[] first = new Bitmap[1], second = new Bitmap[1], other = new Bitmap[1];
        Thread a = new Thread(() -> first[0] = art.picture(slow, 80, 100), "slow-a");
        a.setDaemon(true);
        a.start();
        assertTrue(net.entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
        // another picture, while that one is still coming: there at once
        assertTrue("held up by the slow one", within(10_000, () -> other[0] = art.picture(quick, 80, 100)));
        assertNotNull(other[0]);
        // what is kept in memory is handed out meanwhile too
        assertTrue(within(10_000, () -> {
            Bitmap again = art.picture(quick, 80, 100);
            if (again != null) again.recycle();
        }));
        // a second thread wanting the slow one waits for the first, and takes what it kept: asked for once
        Thread b = new Thread(() -> second[0] = art.picture(slow, 80, 100), "slow-b");
        b.setDaemon(true);
        b.start();
        Thread.sleep(200);
        assertTrue(a.isAlive());
        assertTrue(b.isAlive());
        net.release.countDown();
        a.join(10_000);
        b.join(10_000);
        assertNotNull(first[0]);
        assertNotNull(second[0]);
        assertNotSame("each its own copy", first[0], second[0]);
        assertEquals(1, net.times(slow));
        first[0].recycle();
        second[0].recycle();
        other[0].recycle();
    }

    @Test public void aPictureThatDidNotComeIsLeftAloneForAWhile() {
        Context c = RuntimeEnvironment.getApplication();
        String gone = "https://gone.example.org/art/gone_tv.webp";
        FakeNet net = new FakeNet();
        long[] now = {50_000L};
        PosterArt art = new PosterArt(c, net).at("").clock(() -> now[0]);
        assertNull(art.picture(gone, 80, 100));
        assertEquals(1, net.times(gone));
        now[0] += PosterArt.RETRY_MS - 1;
        assertNull(art.picture(gone, 80, 100));
        assertNull("at another size too", art.picture(gone, 160, 200));
        assertEquals("not asked for again so soon", 1, net.times(gone));
        // once a while has passed it is asked for again, and comes
        net.at.put(gone, png(80, 100, 0xFF778899));
        now[0] += 2;
        Bitmap b = art.picture(gone, 80, 100);
        assertNotNull(b);
        b.recycle();
        assertEquals(2, net.times(gone));
        // the ahead-of-time fetch leaves a missed one alone too, and stops at the first that does not come
        FakeNet down = new FakeNet();
        down.at.put(SERVICE_BASE, SERVICE_MANIFEST.getBytes(StandardCharsets.UTF_8));
        PosterArt ahead = new PosterArt(c, down).at(SERVICE_BASE).assets(null).clock(() -> now[0]);
        ComingUp.Panel panel = new ComingUp.Panel();
        panel.key = "football:740912";
        panel.sport = ComingUp.FOOTBALL;
        panel.homeTeam = "901";
        panel.awayTeam = "902";
        ahead.prefetch(Collections.singletonList(panel), 1, true);
        int pictures = down.asked.size() - down.times(SERVICE_BASE);
        assertEquals("one tried, the rest left for the next time", 1, pictures);
        ahead.prefetch(Collections.singletonList(panel), 1, true);
        assertEquals("the missed one is left alone, the next one tried", 2, down.asked.size() - down.times(SERVICE_BASE));
    }

    @Test public void theManifestIsAskedByOneThreadTheOthersTakeWhatIsKept() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        String list = "https://lists.example.org/v9/posters_manifest.json";
        // a first read, kept on the disk
        FakeNet first = new FakeNet();
        first.at.put(list, SERVICE_MANIFEST.getBytes(StandardCharsets.UTF_8));
        assertNotNull(new PosterArt(c, first).at(list).assets(null).manifest(1_000L));
        // the app again: its server slow to answer
        SlowNet net = new SlowNet();
        net.at.put(list, SERVICE_MANIFEST.getBytes(StandardCharsets.UTF_8));
        net.slow = list;
        PosterArt art = new PosterArt(c, net).at(list).assets(null);
        PosterArt.Manifest[] asker = new PosterArt.Manifest[1], other = new PosterArt.Manifest[1];
        Thread a = new Thread(() -> asker[0] = art.manifest(2_000L), "list-a");
        a.setDaemon(true);
        a.start();
        assertTrue(net.entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
        // another poster meanwhile takes the one kept on the disk, at once, and does not ask a second time
        assertTrue("held up by the slow server", within(10_000, () -> other[0] = art.manifest(2_001L)));
        assertNotNull(other[0]);
        assertTrue(other[0].fixtures.containsKey("740912"));
        assertEquals(1, net.times(list));
        net.release.countDown();
        a.join(10_000);
        assertNotNull(asker[0]);
        assertEquals(1, net.times(list));
        // fresh now: not asked again for half an hour
        assertNotNull(art.manifest(3_000L));
        assertEquals(1, net.times(list));
    }

    @Test public void theChosenLooksArtworkFirstElseTheFirstInTheFamilysOrder() {
        List<PosterTheme> have = Arrays.asList(PosterTheme.MONOCHROME_FACEOFF, PosterTheme.SPLIT_GRUNGE_PROFILE);
        // chosen and there: it
        assertEquals(PosterTheme.MONOCHROME_FACEOFF, PosterLooks.withPeople("monochrome_faceoff", have, "1"));
        // chosen and not there (the sofa): the first in the family's order that has one
        assertEquals(PosterTheme.SPLIT_GRUNGE_PROFILE, PosterLooks.withPeople(PosterLooks.SOFA, have, "1"));
        assertEquals(Arrays.asList(PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF),
                PosterLooks.peopleChain(PosterLooks.SOFA, have, "1"));
        assertEquals(Arrays.asList(PosterTheme.MONOCHROME_FACEOFF, PosterTheme.SPLIT_GRUNGE_PROFILE),
                PosterLooks.peopleChain("monochrome_faceoff", have, "1"));
        // the sport does not matter (the picture has its players): a race with a three-a-side look's picture
        assertEquals(PosterTheme.DIAGONAL_SIX_SLICE,
                PosterLooks.withPeople("broadcast_chevron", Collections.singletonList(PosterTheme.DIAGONAL_SIX_SLICE), "f1"));
        // Auto: among those with artwork, the game's own, the same every time
        List<PosterTheme> all = Arrays.asList(PosterLooks.ORDER);
        Set<PosterTheme> picked = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            PosterTheme t = PosterLooks.withPeople(PosterLooks.AUTO, have, "4018" + i);
            assertTrue(have.contains(t));
            assertEquals(t, PosterLooks.withPeople(PosterLooks.AUTO, have, "4018" + i));
            picked.add(PosterLooks.withPeople(PosterLooks.AUTO, all, "4018" + i));
        }
        assertTrue("Auto turns among them: " + picked, picked.size() >= 4);
        // none, or a choice that is not a poster look (the collage, compact, the fixture poster): as chosen
        assertNull(PosterLooks.withPeople(PosterLooks.SOFA, Collections.<PosterTheme>emptyList(), "1"));
        assertNull(PosterLooks.withPeople(ComingUp.COLLAGE, have, "1"));
        assertNull(PosterLooks.withPeople(ComingUp.COMPACT, have, "1"));
        assertNull(PosterLooks.withPeople(FixturePosters.POSTER, have, "1"));
        assertTrue(PosterLooks.peopleChain(ComingUp.COLLAGE, have, "1").isEmpty());
    }

    @Test public void aPlateIsShownWholeNeverStretchedItsWordsInSight() {
        // the sofa's tall picture in its own shape: all of it, nothing over
        float[] own = MatchdayPoster.cover(PosterTheme.EDITORIAL_CHESTERFIELD, 1024, 1728, 512, 864, new float[]{0, 0, 1, 1});
        float plateH = 1080f * 1728 / 1024;
        assertEquals(plateH, own[3], 0.01f);
        assertEquals(512f / 1080f, own[0], 1e-4f);
        assertEquals(0f, own[1], 0.5f);
        assertEquals(0f, own[2], 0.5f);
        // in a wider panel: the whole picture in its middle (never cropped, never stretched)
        float[] panel = MatchdayPoster.cover(PosterTheme.EDITORIAL_CHESTERFIELD, 1024, 1728, 380, 540, new float[]{0, 0, 1, 1});
        assertEquals(540f / plateH, panel[0], 1e-4f);
        float seen = 380f / panel[0];
        assertTrue("wider than the picture", seen > 1080f);
        assertEquals((1080f - seen) / 2f, panel[1], 0.01f);
        assertEquals(0f, panel[2], 0.5f);
        // in a shorter one: in its middle the other way
        float[] wide = MatchdayPoster.cover(PosterTheme.SPLIT_PANEL_CHIAROSCURO, 1227, 1536, 1080, 600, new float[]{0, 0, 1, 1});
        assertEquals(600f / (1080f * 1536 / 1227), wide[0], 1e-4f);
        assertTrue(wide[1] < 0f);
        // no part to keep given: cropped round the look's words, all of them in sight, as near the middle as that allows
        float[] crop = MatchdayPoster.cover(PosterTheme.SPLIT_PANEL_CHIAROSCURO, 1227, 1536, 1080, 600, null);
        float ph = 1080f * 1536 / 1227, vh = 600f / crop[0];
        float[] words = MatchdayPoster.wordsBox(PosterTheme.SPLIT_PANEL_CHIAROSCURO);
        assertTrue(crop[2] <= words[1] * ph + 0.5f);
        assertTrue(crop[2] + vh >= words[3] * ph - 0.5f);
        assertTrue("cropped, not squeezed", crop[0] > wide[0]);
        // the window's place along a plate
        assertEquals(10f, MatchdayPoster.place(100f, 40f, 10f, 30f), 1e-4f);
        assertEquals(40f, MatchdayPoster.place(100f, 40f, 50f, 80f), 1e-4f);
        assertEquals(30f, MatchdayPoster.place(100f, 40f, 0f, 100f), 1e-4f);
        assertEquals("as near the middle as keeps 90..99 in", 59f, MatchdayPoster.place(100f, 40f, 90f, 99f), 1e-4f);
        // the pop-up's poster in the picture's own shape
        assertArrayEquals(new int[]{296, 500, 500}, MatchdayPanels.shape(1024, 1728, 400, 500));
        assertArrayEquals(new int[]{400, 225, 225}, MatchdayPanels.shape(1600, 900, 400, 500));
        assertArrayEquals(new int[]{400, 500, 500}, MatchdayPanels.shape(0, 0, 400, 500));
    }

    /** A made-up plate (never a person): bands of colour, a picture pw by ph. */
    static Bitmap artPlate(int pw, int ph) {
        Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        for (int i = 0; i < 12; i++) {
            p.setColor(0xFF000000 | (0x203040 + i * 0x0B0907));
            cv.drawRect(0, ph * i / 12f, pw, ph * (i + 1) / 12f, p);
        }
        return b;
    }

    /**
     * The service's manifest as it now lists a week (22 December 2026): a fixture with its sides, kits and athletes and no
     * plate at all ("themes": {}), one with only the looks drawn for it, and the clubs' portraits at the top level.
     */
    static final String LISTED_MANIFEST = "{"
            + "\"schemaVersion\": 1, \"promptVersion\": \"pv3\", \"season\": \"2026-27\", \"likeness\": \"named\","
            + "\"fixtures\": {"
            + " \"football:740912\": {\"sport\": \"football\", \"competitionId\": \"eng.1\", \"competitionName\": \"Premier League\","
            + "  \"home\": {\"id\": \"359\", \"name\": \"Arsenal\", \"abbr\": \"ARS\"},"
            + "  \"away\": {\"id\": \"360\", \"name\": \"Manchester United\", \"abbr\": \"MUN\"},"
            + "  \"resolvedHomeKit\": {\"kitId\": \"home\", \"primaryHex\": \"#EF0107\", \"secondaryHex\": \"#FFFFFF\"},"
            + "  \"resolvedAwayKit\": {\"kitId\": \"away\", \"primaryHex\": \"#1D2C5B\", \"secondaryHex\": \"#FFFFFF\"},"
            + "  \"athletes\": {\"home\": [{\"id\": \"11\", \"shortName\": \"Saka\", \"role\": \"FW\"}],"
            + "               \"away\": [{\"id\": \"22\", \"shortName\": \"Fernandes\", \"role\": \"MF\"}]},"
            + "  \"curatedTheme\": \"SPLIT_GRUNGE_PROFILE\", \"themes\": {}},"
            + " \"football:740913\": {\"sport\": \"football\", \"competitionId\": \"eng.1\","
            + "  \"home\": {\"id\": \"364\", \"name\": \"Liverpool\", \"abbr\": \"LIV\"},"
            + "  \"away\": {\"id\": \"382\", \"name\": \"Manchester City\", \"abbr\": \"MCI\"},"
            + "  \"curatedTheme\": \"NEON_ENERGY_BEAM\", \"themes\": {"
            + "   \"NEON_ENERGY_BEAM\": {\"tvUrl\": \"football/740913/neon-tv.webp\", \"phoneUrl\": \"football/740913/neon-phone.webp\", \"w\": 1280, \"h\": 1600},"
            + "   \"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"football/740913/sofa-tv.webp\", \"w\": 1280, \"h\": 1600},"
            + "   \"ARENA_SPOTLIGHT_DUEL\": {\"thumbUrl\": \"football/740913/arena-thumb.webp\"},"
            + "   \"SCOREBOARD_DIAGONAL_BANNER\": {\"aspect\": \"21:9\", \"variants\": {}}}}"
            + "},"
            + "\"portraits\": {\"football:359\": {\"players\": [{\"id\": \"11\", \"name\": \"Bukayo Saka\", \"shortName\": \"Saka\","
            + "  \"number\": \"7\", \"kit\": \"home\", \"url\": \"portraits/359/11.webp\", \"thumbUrl\": \"portraits/359/11-thumb.webp\"}]}},"
            + "\"competitionGoalPopups\": {}}";

    @Test public void ofTheServicesPicturesOnlyTheSofasIsTakenWhenToldSo() {
        PosterArt.Manifest m = PosterArt.parse(SERVICE_MANIFEST, SERVICE_BASE);
        PosterArt.Manifest own = PosterArt.parse(MANIFEST, BASE);
        try {
            PosterLooks.onlySofaFromService = true;
            assertTrue(PosterLooks.serviceSofaOnly());
            assertTrue(PosterLooks.fromService(PosterTheme.EDITORIAL_CHESTERFIELD));
            assertFalse(PosterLooks.fromService(PosterTheme.MONOCHROME_FACEOFF));
            // a plate that is no poster look's (a pop-up's) is none of this rule's business
            assertTrue(PosterLooks.fromService(PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP));
            // the service's sofa is the game's one picture; its other looks' are as if they were not there
            assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD), PosterArt.peopleLooks(m, "740912", ""));
            assertNotNull(PosterArt.entry(m, PosterTheme.EDITORIAL_CHESTERFIELD, "740912", ""));
            assertNull(PosterArt.entry(m, PosterTheme.MONOCHROME_FACEOFF, "740912", ""));
            assertNull(PosterArt.entry(m, PosterTheme.NEON_ENERGY_BEAM, "740912", ""));
            assertEquals(PosterTheme.EDITORIAL_CHESTERFIELD,
                    PosterLooks.withPeople(PosterLooks.name(PosterTheme.MONOCHROME_FACEOFF), PosterArt.peopleLooks(m, "740912", ""), "740912"));
            // the household's own pictures are never the service's: every look's is still found
            assertNotNull(PosterArt.entry(own, PosterTheme.SPLIT_PANEL_CHIAROSCURO, "740912", ""));
            PosterLooks.onlySofaFromService = false;
            assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.MONOCHROME_FACEOFF), PosterArt.peopleLooks(m, "740912", ""));
            assertNotNull(PosterArt.entry(m, PosterTheme.NEON_ENERGY_BEAM, "740912", ""));
        } finally {
            PosterLooks.onlySofaFromService = null;
        }
        // with nothing said, the tests keep every look (the apps on a TV or a phone: the sofa alone)
        assertFalse(PosterLooks.serviceSofaOnly());
    }

    @Test public void aFixtureTheServiceListsWithNoPlateIsNoPlateAndHidesNothing() {
        PosterArt.Manifest service = PosterArt.parse(LISTED_MANIFEST, SERVICE_BASE);
        // listed, though nothing is drawn for it: its sides, kits and athletes read, no plate, never an error
        PosterArt.Fixture f = service.fixtures.get("740912");
        assertNotNull(f);
        assertTrue(f.plates.isEmpty());
        assertEquals("359", f.homeId);
        assertEquals("away", f.awayKitType);
        assertEquals(0xFF1D2C5B, f.awayKit);
        for (PosterTheme t : PosterLooks.ORDER) assertNull(t.name(), PosterArt.entry(service, t, "740912", ""));
        assertTrue(PosterArt.peopleLooks(service, "740912", "").isEmpty());
        // its athletes come without pictures: none is kept, none is a poster's photo (the app's own photos follow)
        assertTrue(f.athletes.isEmpty());
        assertTrue(PosterPlayers.manifest(new PosterArt(RuntimeEnvironment.getApplication(), (url, max) -> null), f, true, 512,
                new HashSet<>()).isEmpty());
        // the other fixture: only the looks drawn for it; a look with no picture of its own is no plate
        PosterArt.Fixture g = service.fixtures.get("740913");
        assertEquals(2, g.plates.size());
        assertTrue(g.plates.get(PosterTheme.NEON_ENERGY_BEAM).people);
        assertTrue(g.plates.get(PosterTheme.NEON_ENERGY_BEAM).drawn);
        assertNull(g.plates.get(PosterTheme.ARENA_SPOTLIGHT_DUEL));
        assertEquals(Arrays.asList(PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.NEON_ENERGY_BEAM), PosterArt.peopleLooks(service, "740913", ""));
        // over the household's own pack (the address's manifest over the built-in one): the household's picture for the
        // same game, and its pair's, are still found under the service's empty entry
        PosterArt.Manifest own = PosterArt.parse(ART_MANIFEST, ART);
        PosterArt.Manifest both = PosterArt.merge(service, own);
        String pair = PosterArt.pairKey("football", "359", "360");
        PosterArt.Plate grunge = PosterArt.entry(both, PosterTheme.SPLIT_GRUNGE_PROFILE, "740912", pair);
        assertNotNull(grunge);
        assertTrue(grunge.tvUrl.endsWith("own/grunge.webp"));
        assertFalse("the household's own picture", grunge.drawn);
        PosterArt.Plate faceoff = PosterArt.entry(both, PosterTheme.MONOCHROME_FACEOFF, "740912", pair);
        assertNotNull(faceoff);
        assertTrue(faceoff.tvUrl.endsWith("pair/faceoff.webp"));
        // and the other way up (the household's pack over the service's, as the two built-in packs are merged)
        PosterArt.Manifest packs = PosterArt.merge(own, service);
        assertTrue(PosterArt.entry(packs, PosterTheme.SPLIT_GRUNGE_PROFILE, "740912", pair).tvUrl.endsWith("own/grunge.webp"));
        assertTrue(PosterArt.entry(packs, PosterTheme.NEON_ENERGY_BEAM, "740913", "").drawn);
    }

    // ---- a drawn plate's light, and the ground its words need --------------------------------------------------------

    /** A plate of one colour (a picture that left no room: white under white words, black under dark ones). */
    static Bitmap flat(int pw, int ph, int colour) {
        Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    /** The light of a poster's rows y0 to y1 (fractions), across it: its mean, 0..1. */
    static float meanLight(Bitmap b, float y0, float y1) {
        float sum = 0f;
        int n = 0;
        for (int y = Math.round(y0 * b.getHeight()); y < Math.round(y1 * b.getHeight()); y += 2) {
            for (int x = 2; x < b.getWidth() - 2; x += 3) {
                sum += MatchdayPoster.luma(b.getPixel(x, y));
                n++;
            }
        }
        return n == 0 ? 0f : sum / n;
    }

    static boolean same(Bitmap a, Bitmap b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        int[] x = new int[a.getWidth() * a.getHeight()], y = new int[x.length];
        a.getPixels(x, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        b.getPixels(y, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return java.util.Arrays.equals(x, y);
    }

    /** A look's poster over a plate of one colour, the plate drawn by the service or the household's own. */
    static Bitmap over(PosterTheme t, int colour, boolean drawn, String moment) {
        MatchdayPoster.Data d = data(0);
        d.theme = t;
        PosterArt.Plate e = new PosterArt.Plate();
        e.people = true;
        e.drawn = drawn;
        MatchdayPanels.people(d, flat(600, 750, colour), e);
        Bitmap b = MatchdayPoster.make(RuntimeEnvironment.getApplication(), t, d, moment, 2, 1, 300, 375, 375);
        d.plate.recycle();
        return b;
    }

    @Test public void aGroundIsOnlyAsStrongAsTheLightNeeds() {
        assertEquals(1f, MatchdayPoster.luma(0xFFFFFFFF), 0.001f);
        assertEquals(0f, MatchdayPoster.luma(0xFF000000), 0.001f);
        assertTrue(MatchdayPoster.luma(0xFF00FF00) > MatchdayPoster.luma(0xFFFF0000));
        float[] t = MatchdayPoster.thirds(new float[]{0.9f, 0.1f, 0.5f, 0.2f, 0.8f, 0.6f}, 6);
        assertEquals(0.15f, t[0], 0.001f);
        assertEquals(0.85f, t[1], 0.001f);
        assertEquals(0f, MatchdayPoster.thirds(null, 0)[0], 0f);
        // dark under light words: none on a dark ground, more the lighter it is, never past the most
        assertEquals(0, MatchdayPoster.darkFor(0.1f));
        assertEquals(0, MatchdayPoster.darkFor(MatchdayPoster.GROUND_DARK));
        assertEquals("too little to be worth laying", 0, MatchdayPoster.darkFor(0.36f));
        assertTrue(MatchdayPoster.darkFor(0.6f) > 0);
        assertTrue(MatchdayPoster.darkFor(1f) > MatchdayPoster.darkFor(0.6f));
        assertTrue(MatchdayPoster.darkFor(1f) <= MatchdayPoster.SCRIM_MAX);
        // a white ground under that dark is brought down to what white words can stand on
        assertEquals(MatchdayPoster.GROUND_DARK, 1f - MatchdayPoster.darkFor(1f) / 255f, 0.01f);
        // names in their kits' colours stand on a deeper ground than white words: more is laid, and sooner
        assertTrue(MatchdayPoster.darkFor(0.3f, MatchdayPoster.GROUND_DEEP) > 0);
        assertEquals(0, MatchdayPoster.darkFor(0.3f));
        assertEquals(0, MatchdayPoster.darkFor(0.09f, MatchdayPoster.GROUND_DEEP));
        assertTrue(MatchdayPoster.darkFor(1f, MatchdayPoster.GROUND_DEEP) <= MatchdayPoster.SCRIM_MAX);
        // light under dark words, the same the other way
        assertEquals(0, MatchdayPoster.paleFor(0.9f, 0xEEEAE4));
        assertEquals(0, MatchdayPoster.paleFor(MatchdayPoster.GROUND_LIGHT, 0xEEEAE4));
        assertTrue(MatchdayPoster.paleFor(0.3f, 0xEEEAE4) > 0);
        assertTrue(MatchdayPoster.paleFor(0f, 0xEEEAE4) > MatchdayPoster.paleFor(0.3f, 0xEEEAE4));
        assertTrue(MatchdayPoster.paleFor(0f, 0xEEEAE4) <= MatchdayPoster.VEIL_MAX);
        // the household's own six pictures at their lightest and darkest behind their words: nothing laid
        assertEquals(0, MatchdayPoster.darkFor(0.33f));
        assertEquals(0, MatchdayPoster.paleFor(0.72f, 0xF2F3F5));
    }

    @Test public void aPicturesLightIsReadWhereTheWordsGo() {
        // white above, black below
        Bitmap b = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        p.setColor(0xFFFFFFFF);
        cv.drawRect(0, 0, 200, 150, p);
        p.setColor(0xFF000000);
        cv.drawRect(0, 150, 200, 300, p);
        float[] top = MatchdayPoster.lightIn(b, 0f, 0f, 1f, 0.45f), foot = MatchdayPoster.lightIn(b, 0f, 0.55f, 1f, 1f);
        assertEquals(1f, top[0], 0.01f);
        assertEquals(0f, foot[1], 0.01f);
        // across the two: its darkest third dark, its brightest light
        float[] both = MatchdayPoster.lightIn(b, 0.2f, 0.3f, 0.8f, 0.7f);
        assertEquals(0f, both[0], 0.01f);
        assertEquals(1f, both[1], 0.01f);
        // a part off the picture's edge is read at the edge; a picture let go is not read
        assertNotNull(MatchdayPoster.lightIn(b, 0.9f, 0.9f, 1.4f, 1.3f));
        b.recycle();
        assertNull(MatchdayPoster.lightIn(b, 0f, 0f, 1f, 1f));
        assertNull(MatchdayPoster.lightIn(null, 0f, 0f, 1f, 1f));
    }

    @Test public void theServicesPlatesAreMarkedDrawnTheHouseholdsOwnAreNot() throws Exception {
        PosterArt.Manifest service = PosterArt.parse(SERVICE_MANIFEST, SERVICE_BASE);
        PosterArt.Fixture f = service.fixtures.get("740912");
        assertNotNull(f);
        for (PosterArt.Plate p : f.plates.values()) assertTrue("the service drew it", p.drawn);
        String own = "{\"fixtures\":{\"740912\":{\"themes\":{\"MATCHDAY_GLOW_SPLIT\":{\"tvUrl\":\"glow.webp\",\"people\":true}}}}}";
        PosterArt.Plate mine = PosterArt.parse(own, "asset:///posters/posters_manifest.json").fixtures.get("740912").plates
                .get(PosterTheme.MATCHDAY_GLOW_SPLIT);
        assertTrue(mine.people);
        assertFalse("the household's own picture: never touched", mine.drawn);
        // and it reaches the poster's data
        MatchdayPoster.Data d = data(0);
        MatchdayPanels.people(d, flat(60, 75, 0xFF202020), f.plates.values().iterator().next());
        assertTrue(d.drawn);
        MatchdayPanels.people(d, d.plate, mine);
        assertFalse(d.drawn);
        MatchdayPanels.people(d, d.plate, null);
        assertFalse(d.drawn);
        d.plate.recycle();
    }

    @Test public void aDrawnPlateThatLeftNoRoomGetsTheGroundItsWordsNeed() {
        // where each look's light words go (a band of the poster), over a plate drawn white all over
        Object[][] lightWords = {
                {PosterTheme.MATCHDAY_GLOW_SPLIT, 0.07f, 0.26f}, {PosterTheme.SPLIT_PANEL_CHIAROSCURO, 0.94f, 0.99f},
                {PosterTheme.SPLIT_GRUNGE_PROFILE, 0.88f, 0.99f}, {PosterTheme.MONOCHROME_FACEOFF, 0.7f, 0.99f},
                {PosterTheme.WPAP_POP_ART, 0.87f, 0.99f}, {PosterTheme.BROADCAST_CHEVRON, 0.7f, 0.99f},
                {PosterTheme.NEON_ENERGY_BEAM, 0.8f, 0.99f}, {PosterTheme.BOKEH_TIERED_COLLAGE, 0.82f, 0.99f},
                {PosterTheme.ARENA_SPOTLIGHT_DUEL, 0.85f, 0.99f}};
        for (Object[] row : lightWords) {
            PosterTheme t = (PosterTheme) row[0];
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.FT}) {
                Bitmap guarded = over(t, 0xFFFFFFFF, true, m);
                assertNotNull(t + " " + m, guarded);
                float light = meanLight(guarded, (Float) row[1], (Float) row[2]);
                assertTrue(t + " " + m + ": white words on a ground they can be read on (" + light + ")", light < 0.5f);
                boolean kitNames = t == PosterTheme.MATCHDAY_GLOW_SPLIT || t == PosterTheme.NEON_ENERGY_BEAM;
                if (kitNames) assertTrue(t + " " + m + ": names in kit colours on a deep ground (" + light + ")", light < 0.3f);
                guarded.recycle();
            }
        }
        // where the dark words go, over a plate drawn black all over
        Object[][] darkWords = {{PosterTheme.EDITORIAL_CHESTERFIELD, 0.14f, 0.48f}};
        for (Object[] row : darkWords) {
            PosterTheme t = (PosterTheme) row[0];
            Bitmap guarded = over(t, 0xFF000000, true, MatchdayPoster.PRE);
            float light = meanLight(guarded, (Float) row[1], (Float) row[2]);
            assertTrue(t + ": dark words on a ground they can be read on (" + light + ")", light > 0.5f);
            guarded.recycle();
        }
        // the six slices' two corners, and the split's mist, lifted where the plate is black
        Bitmap six = over(PosterTheme.DIAGONAL_SIX_SLICE, 0xFF000000, true, MatchdayPoster.PRE);
        assertTrue(MatchdayPoster.luma(six.getPixel(Math.round(six.getWidth() * 0.3f), Math.round(six.getHeight() * 0.925f))) > 0.5f);
        assertTrue(MatchdayPoster.luma(six.getPixel(Math.round(six.getWidth() * 0.97f), Math.round(six.getHeight() * 0.115f))) > 0.4f);
        six.recycle();
        Bitmap split = over(PosterTheme.SPLIT_PANEL_CHIAROSCURO, 0xFF000000, true, MatchdayPoster.PRE);
        assertTrue(MatchdayPoster.luma(split.getPixel(Math.round(split.getWidth() * 0.5f), Math.round(split.getHeight() * 0.74f))) > 0.5f);
        split.recycle();
    }

    @Test public void aPlateThatLeftTheRoomIsShownExactlyAsDrawn() {
        // dark where the light words go: nothing is laid, at any moment (the look's own soft darks are there either way)
        PosterTheme[] lightWords = {PosterTheme.MATCHDAY_GLOW_SPLIT, PosterTheme.SPLIT_GRUNGE_PROFILE, PosterTheme.MONOCHROME_FACEOFF,
                PosterTheme.WPAP_POP_ART, PosterTheme.BROADCAST_CHEVRON, PosterTheme.NEON_ENERGY_BEAM, PosterTheme.BOKEH_TIERED_COLLAGE,
                PosterTheme.ARENA_SPOTLIGHT_DUEL};
        for (PosterTheme t : lightWords) {
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT}) {
                Bitmap guarded = over(t, 0xFF14161C, true, m), plain = over(t, 0xFF14161C, false, m);
                assertTrue(t + " " + m + ": as drawn", same(guarded, plain));
                guarded.recycle();
                plain.recycle();
            }
        }
        // light where the dark words go
        for (PosterTheme t : new PosterTheme[]{PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.DIAGONAL_SIX_SLICE}) {
            Bitmap guarded = over(t, 0xFFEEEAE4, true, MatchdayPoster.PRE), plain = over(t, 0xFFEEEAE4, false, MatchdayPoster.PRE);
            assertTrue(t + ": as drawn", same(guarded, plain));
            guarded.recycle();
            plain.recycle();
        }
    }

    @Test public void theHouseholdsOwnPictureIsNeverGivenAGround() {
        // the worst there is (white all over under white words): its words are where the picture had them, its ground its own
        for (PosterTheme t : PosterLooks.ORDER) {
            Bitmap own = over(t, 0xFFFFFFFF, false, MatchdayPoster.PRE);
            assertNotNull(t.name(), own);
            // the plate's corner as it was (no band, no veil)
            int x = 2, y = t == PosterTheme.DIAGONAL_SIX_SLICE ? 2 : own.getHeight() - 3;
            if (t != PosterTheme.SPLIT_GRUNGE_PROFILE && t != PosterTheme.MONOCHROME_FACEOFF) {
                assertEquals(t + ": untouched", 0xFFFFFF, own.getPixel(x, y) & 0xFFFFFF);
            }
            own.recycle();
        }
    }

    @Test public void anArtworkPosterIsItsPictureAndItsWordsAtEveryMoment() {
        Context c = RuntimeEnvironment.getApplication();
        for (PosterTheme t : PosterLooks.ORDER) {
            MatchdayPoster.Data d = data(0);
            d.theme = t;
            int pw = t == PosterTheme.EDITORIAL_CHESTERFIELD ? 512 : 614, ph = t == PosterTheme.EDITORIAL_CHESTERFIELD ? 864 : 768;
            MatchdayPanels.people(d, artPlate(pw, ph), null);
            // no photos at all: the picture has its players
            assertFalse(MatchdayPoster.enough(t, d));
            assertTrue(t.name(), MatchdayPoster.fullArt(d));
            assertTrue(t.name(), MatchdayPoster.ready(d));
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
                Bitmap b = MatchdayPoster.make(c, t, d, m, 2, 1, pw / 2, ph / 2, ph / 2);
                assertNotNull(t + " " + m, b);
                assertTrue("drawn: " + t + " " + m, varied(b));
                // the picture as it is where no words are (the foot's left corner, the top's for the six slices)
                int x = 2, y = t == PosterTheme.DIAGONAL_SIX_SLICE ? 2 : b.getHeight() * 3 / 4;
                if (t == PosterTheme.EDITORIAL_CHESTERFIELD || t == PosterTheme.SPLIT_GRUNGE_PROFILE || t == PosterTheme.DIAGONAL_SIX_SLICE) {
                    assertEquals(t + ": never recoloured", d.plate.getPixel(x * 2, y * 2) & 0xF0F0F0, b.getPixel(x, y) & 0xF0F0F0);
                }
                b.recycle();
            }
            // Coming up's panel, wider than the picture: drawn whole in it, a soft backdrop round it
            Bitmap panel = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 228, 360, 324);
            assertNotNull(t + " as a panel", panel);
            panel.recycle();
            // the card reveal: the picture's own shape, each moment over it
            MatchdayPoster.Reveal r = MatchdayPoster.reveal(c, d, 1280, 720);
            assertNotNull(t + " as the card reveal", r);
            RectF at = r.placed();
            assertEquals(t + ": its picture's shape", (float) pw / ph, at.width() / at.height(), 0.01f);
            Bitmap frame = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
                r.setMoment(c, m, 1, 1);
                r.draw(new Canvas(frame), 1_500L);
            }
            frame.recycle();
            r.recycle();
            d.recycle();
        }
    }

    // ---- the artwork's lettering ---------------------------------------------------------------------------------------

    @Test public void aClubIsNamedAsBroadcastersShortenIt() {
        assertEquals("Man United", MatchdayPoster.shortened("Manchester United"));
        assertEquals("Man City", MatchdayPoster.shortened("Manchester City"));
        assertEquals("Arsenal", MatchdayPoster.shortened("Arsenal"));
        MatchdayPoster.Side s = new MatchdayPoster.Side(false);
        s.name = "Manchester United";
        s.code = "MUN";
        assertEquals("the short name where it fits", "MAN UNITED", MatchdayPoster.nameFor(s, 12));
        assertEquals("the code where it does not", "MUN", MatchdayPoster.nameFor(s, 8));
        s.shortName = "Man Utd";
        assertEquals("the feed's own short name first", "MAN UTD", MatchdayPoster.nameFor(s, 12));
        s.name = "Arsenal";
        assertEquals("ARSENAL", MatchdayPoster.nameFor(s, 12));
    }

    @Test public void aCompetitionsNameHalvesAtItsMiddleSpace() {
        assertArrayEquals(new String[]{"Premier", "League"}, MatchdayPoster.halves("Premier League"));
        assertArrayEquals(new String[]{"UEFA Champions", "League"}, MatchdayPoster.halves("UEFA Champions League"));
        assertArrayEquals("a half under three letters", new String[]{"Serie A"}, MatchdayPoster.halves("Serie A"));
        assertArrayEquals(new String[]{"LaLiga"}, MatchdayPoster.halves("LaLiga"));
        assertArrayEquals(new String[]{""}, MatchdayPoster.halves(null));
    }

    /**
     * A sofa picture as the service draws one: a plaster wall darker at its sides and lighter down it, with a little
     * grain, a hairline crack down it and one across; two heads from top of the way down, in one flat colour (anything
     * drawn on them shows), then the shoulders and the sofa, claret one side and cream the other.
     */
    static Bitmap sofaPicture(int w, int h, float top, int head) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float side = Math.abs(x - w / 2f) / (w / 2f);
                int v = Math.round(214 - 46 * side * side + 14f * y / h);
                if ((x * 7 + y * 13) % 97 == 0) v -= 9;
                px[y * w + x] = 0xFF000000 | v << 16 | (v - 4) << 8 | (v - 12);
            }
        }
        for (int y = h / 20; y < h / 3; y++) px[y * w + w / 3 + y / 9] = 0xFF4A4640;
        for (int x = w / 5; x < w * 4 / 5; x++) px[(h / 4) * w + x] = 0xFF4A4640;
        for (int y = Math.round(top * h); y < h; y++) {
            for (int x = 0; x < w; x++) {
                float fx = (float) x / w, fy = (float) y / h;
                if (fy < top + 0.14f) {
                    if ((fx > 0.27f && fx < 0.39f) || (fx > 0.61f && fx < 0.73f)) px[y * w + x] = head;
                } else if (fx > 0.08f && fx < 0.92f) {
                    px[y * w + x] = fx < 0.5f ? 0xFF6B1F33 : 0xFFE9E4DA;
                }
            }
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }

    /** The sofa's poster over a sofa picture whose heads begin at top, drawn by the service or the household's own. */
    static Bitmap sofaOver(float top, boolean drawn, String moment) {
        MatchdayPoster.Data d = data(0);
        d.theme = PosterTheme.EDITORIAL_CHESTERFIELD;
        PosterArt.Plate e = new PosterArt.Plate();
        e.people = true;
        e.drawn = drawn;
        MatchdayPanels.people(d, sofaPicture(600, 750, top, 0xFFFF00FF), e);
        Bitmap b = MatchdayPoster.make(RuntimeEnvironment.getApplication(), PosterTheme.EDITORIAL_CHESTERFIELD, d, moment, 2, 1, 300, 375, 375);
        d.plate.recycle();
        return b;
    }

    /** How many pixels of the two heads' insides (a poster 300 by 375 of sofaPicture, its heads from top) are not the heads' own colour. */
    static int onTheHeads(Bitmap poster, float top) {
        int n = 0, y0 = Math.round(top * 375) + 3, y1 = Math.round((top + 0.14f) * 375) - 3;
        for (int[] xs : new int[][]{{84, 114}, {186, 216}}) {
            for (int y = y0; y < y1; y++) {
                for (int x = xs[0]; x < xs[1]; x++) if (poster.getPixel(x, y) != 0xFFFF00FF) n++;
            }
        }
        return n;
    }

    /** How many dark pixels (the sofa's words' ink) a poster has between two heights (fractions of it), across its middle. */
    static int inkBetween(Bitmap poster, float y0, float y1) {
        int n = 0;
        for (int y = Math.round(y0 * poster.getHeight()); y < Math.round(y1 * poster.getHeight()); y++) {
            for (int x = poster.getWidth() / 8; x < poster.getWidth() * 7 / 8; x++) {
                if (MatchdayPoster.luma(poster.getPixel(x, y)) < 0.3f) n++;
            }
        }
        return n;
    }

    /**
     * The service draws its sofa pictures with the people as high as it likes: in its first live one their heads began
     * at 0.405 of the picture, and the day's line ran through their hair (the reference picture's words reach 0.505).
     * Over a picture the service drew, the words are fitted in the wall above the heads; the household's own pictures
     * keep their words where the pictures had them.
     */
    @Test public void theSofasWordsAreFittedAboveTheHeadsOfADrawnPicture() {
        // where the people begin: found on a wall with shading, grain and cracks, and nothing found on a bare one
        for (float top : new float[]{0.34f, 0.405f, 0.47f}) {
            Bitmap pic = sofaPicture(600, 750, top, 0xFF2A211D);
            assertEquals("heads from " + top, top, MatchdayPoster.figuresTop(pic), 0.012f);
            pic.recycle();
        }
        Bitmap bare = sofaPicture(600, 750, 2f, 0);
        assertEquals("a bare wall", 1f, MatchdayPoster.figuresTop(bare), 0.0001f);
        bare.recycle();
        assertEquals(1f, MatchdayPoster.figuresTop(null), 0.0001f);
        // a wall that changes all the way across (a second paint, a shadow line) is still wall; one thin line is not a figure
        int nx = 40, ny = 30;
        int[] grid = new int[nx * ny];
        for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++) grid[j * nx + i] = j < 12 ? 0xFFD0CCC4 : 0xFF8A8F96;
        assertEquals("two paints", ny, MatchdayPoster.figuresRow(grid, nx, ny));
        for (int i = 10; i < 18; i++) grid[5 * nx + i] = 0xFF202020;
        assertEquals("a line one row deep", ny, MatchdayPoster.figuresRow(grid, nx, ny));
        for (int j = 20; j < ny; j++) for (int i = 10; i < 18; i++) grid[j * nx + i] = 0xFF202020;
        assertEquals("a head", 20, MatchdayPoster.figuresRow(grid, nx, ny));
        assertEquals(ny, MatchdayPoster.figuresRow(null, nx, ny));

        // the fit: as the reference has them when they clear the heads; moved up; then smaller too; none without room
        float block = MatchdayPoster.WORDS_FOOT - MatchdayPoster.WORDS_TOP;
        assertArrayEquals(new float[]{1f, MatchdayPoster.WORDS_TOP}, MatchdayPoster.sofaFit(1f), 0.0001f);
        assertArrayEquals(new float[]{1f, MatchdayPoster.WORDS_TOP}, MatchdayPoster.sofaFit(0.56f), 0.0001f);
        float[] up = MatchdayPoster.sofaFit(0.5f);
        assertEquals("full size", 1f, up[0], 0.0001f);
        assertEquals("its foot clear of the heads", 0.5f - MatchdayPoster.SOFA_CLEAR, up[1] + block, 0.0001f);
        float[] live = MatchdayPoster.sofaFit(0.405f);
        assertTrue("smaller: " + live[0], live[0] < 0.85f && live[0] >= MatchdayPoster.SOFA_SMALL);
        assertEquals(MatchdayPoster.SOFA_HIGH, live[1], 0.0001f);
        assertEquals("its foot clear of the heads", 0.405f - MatchdayPoster.SOFA_CLEAR, live[1] + block * live[0], 0.0001f);
        assertArrayEquals("no room worth having", new float[]{1f, MatchdayPoster.WORDS_TOP}, MatchdayPoster.sofaFit(0.25f), 0.0001f);

        // drawn: nothing on the heads, the words all there above them; and with room already, exactly as it was
        for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
            Bitmap fitted = sofaOver(0.405f, true, m), own = sofaOver(0.405f, false, m);
            assertNotNull(m, fitted);
            assertEquals(m + ": nothing drawn on the heads", 0, onTheHeads(fitted, 0.405f));
            assertTrue(m + ": the household's own picture keeps its words where it had them", onTheHeads(own, 0.405f) > 0);
            int words = inkBetween(fitted, MatchdayPoster.SOFA_HIGH, 0.39f), all = inkBetween(own, MatchdayPoster.WORDS_TOP, 0.4f);
            assertTrue(m + ": the words are there (" + words + " of ink, " + all + " at full size)", words > all / 3);
            assertEquals(m + ": none left under the fitted words' foot", 0, inkBetween(fitted, 0.39f, 0.4f));
            fitted.recycle();
            own.recycle();
        }
        Bitmap room = sofaOver(0.56f, true, MatchdayPoster.PRE), roomOwn = sofaOver(0.56f, false, MatchdayPoster.PRE);
        assertTrue("with room already: not a pixel moved", same(room, roomOwn));
        room.recycle();
        roomOwn.recycle();

        // a poster shape that crops the picture keeps the fitted words in sight; the moment made later lands with them
        MatchdayPoster.Data d = data(0);
        PosterArt.Plate e = new PosterArt.Plate();
        e.people = true;
        e.drawn = true;
        MatchdayPanels.people(d, sofaPicture(600, 750, 0.405f, 0xFF2A211D), e);
        float[] keep = MatchdayPoster.Frame.keepFor(PosterTheme.EDITORIAL_CHESTERFIELD, d);
        assertNotNull(keep);
        assertEquals(MatchdayPoster.SOFA_HIGH, keep[1], 0.0001f);
        assertSame("another look's picture: its own part", d.keep, MatchdayPoster.Frame.keepFor(PosterTheme.NEON_ENERGY_BEAM, d));
        MatchdayPoster.Data later = MatchdayPoster.words(d);
        d.plate.recycle();
        assertArrayEquals("kept for the moment made when the picture is gone", MatchdayPoster.sofaFit(d), MatchdayPoster.sofaFit(later), 0.0001f);
        assertTrue(MatchdayPoster.sofaFit(later)[0] < 1f);
    }

    @Test public void aCrestFilledLightIsDrawnInWhiteLinesForADarkGround() {
        int navy = 0xFF1C2C5B, sky = 0xFF98C5E9, red = 0xFFDA291C, gold = 0xFFF7C42E;
        // City's way: a sky-blue disc in a white ring, its lettering and outlines navy
        int[] light = new int[100];
        for (int i = 0; i < light.length; i++) light[i] = i % 5 == 0 ? navy : i % 3 == 0 ? 0xFFFFFFFF : sky;
        int[] lines = MatchdayPoster.lineArt(light);
        assertTrue("its navy lines white", (lines[0] >>> 24) > 200);
        assertEquals("its sky-blue fill see-through", 0, lines[1] >>> 24);
        assertTrue(MatchdayPoster.cover(FixturePoster.whiten(light), light) > MatchdayPoster.BLOB);
        // United's way: red, gold and black, whitened as the app's other posters
        int[] dark = new int[100];
        for (int i = 0; i < dark.length; i++) dark[i] = i % 4 == 0 ? 0xFF000000 : i % 3 == 0 ? gold : red;
        assertArrayEquals(FixturePoster.whiten(dark), MatchdayPoster.lineArt(dark));
        // a one-colour mark stays solid white
        int[] mark = new int[16];
        Arrays.fill(mark, red);
        assertArrayEquals(FixturePoster.whiten(mark), MatchdayPoster.lineArt(mark));
    }

    @Test public void aLightFigureOnALightShieldIsKeptInWhite() {
        int sky = 0xFF95BFE5, yellow = 0xFFFDD835, claret = 0xFF670E36;
        // Villa's way: a yellow lion on a sky-blue shield, its rim and lettering claret
        int[] crest = new int[100];
        for (int i = 0; i < crest.length; i++) crest[i] = i % 10 < 6 ? sky : i % 10 < 8 ? yellow : claret;
        assertTrue("whitened, it is a blob", MatchdayPoster.cover(FixturePoster.whiten(crest), crest) > MatchdayPoster.BLOB);
        int[] lines = MatchdayPoster.lineArt(crest);
        assertEquals("the shield's fill see-through", 0, lines[0] >>> 24);
        assertEquals("the lion white", 255, lines[6] >>> 24);
        assertEquals("the rim and lettering white", 255, lines[8] >>> 24);
        assertArrayEquals(MatchdayPoster.offGround(crest), lines);
        // a shaded fill is the ground too: 20 off the sky blue is see-through, and its edge fades in
        int[] shaded = crest.clone();
        shaded[0] = 0xFF8AB4DA;
        assertEquals(0, MatchdayPoster.offGround(shaded)[0] >>> 24);
        // City's way stays in its dark lines: its ring and disc off the ground are over half of it
        int navy = 0xFF1C2C5B, blue = 0xFF98C5E9;
        int[] city = new int[100];
        for (int i = 0; i < city.length; i++) city[i] = i % 10 < 4 ? 0xFFFFFFFF : i % 10 < 8 ? blue : navy;
        int[] cityLines = MatchdayPoster.lineArt(city);
        assertTrue("its navy lines white", (cityLines[8] >>> 24) > 200);
        assertEquals("its sky-blue disc see-through", 0, cityLines[4] >>> 24);
        assertEquals("its white ring see-through", 0, cityLines[0] >>> 24);
        // nothing solid: no ground to go by
        assertNull(MatchdayPoster.offGround(new int[4]));
    }

    @Test public void aLightChannelLogoGetsAPillABoxedOneNone() {
        int w = 20, h = 10;
        int[] white = new int[w * h], boxed = new int[w * h], dark = new int[w * h], disc = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean letter = (x + y) % 3 == 0;
                white[y * w + x] = letter ? 0xFFFFFFFF : 0;
                dark[y * w + x] = letter ? 0xFF101010 : 0;
                boxed[y * w + x] = letter ? 0xFFFFD200 : 0xFF000000;
                disc[y * w + x] = x < 8 ? 0xFFE6007E : letter ? 0xFFFFFFFF : 0;
            }
        }
        assertTrue("white lettering on nothing", MatchdayPoster.lightLogo(white, w, h));
        assertTrue("a coloured disc beside white lettering", MatchdayPoster.lightLogo(disc, w, h));
        assertFalse("a logo with its own black box", MatchdayPoster.lightLogo(boxed, w, h));
        assertFalse("dark lettering", MatchdayPoster.lightLogo(dark, w, h));
        assertFalse("nothing", MatchdayPoster.lightLogo(new int[w * h], w, h));
    }

    @Test public void aLogosLightLetteringOnNothingGoesDarkForALightWall() {
        int w = 12, h = 6, ink = 0xFF101830, red = 0xFFD42321, white = 0xFFFFFFFF, blue = 0xFF2A5BD7;
        // a red box with white letters in it (left); white letters on nothing, one with a soft edge (right)
        int[] logo = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < 6; x++) logo[y * w + x] = red;
        logo[2 * w + 2] = logo[2 * w + 3] = logo[3 * w + 2] = logo[3 * w + 3] = white;
        logo[2 * w + 8] = logo[2 * w + 9] = logo[3 * w + 9] = white;
        logo[3 * w + 10] = 0x80F0F0F0;
        int[] out = MatchdayPoster.onLight(logo, w, h, ink);
        assertNotSame(logo, out);
        assertEquals("the letters on nothing in the wall's ink", ink, out[2 * w + 8]);
        assertEquals(ink, out[3 * w + 9]);
        assertEquals("a soft edge keeps its own alpha", 0x80101830, out[3 * w + 10]);
        assertEquals("the letters in the red box stay white", white, out[2 * w + 2]);
        assertEquals(white, out[3 * w + 3]);
        assertEquals("the box as it was", red, out[0]);
        assertEquals("nothing where nothing was", 0, out[5 * w + 11]);
        assertEquals("the logo given is not written on", white, logo[2 * w + 8]);
        // a shine on the edge of a coloured letter: most of what borders it is the letter, so it stays
        int[] shine = new int[25];
        for (int y = 1; y < 4; y++) for (int x = 0; x < 5; x++) shine[y * 5 + x] = blue;
        shine[5 + 2] = white;                       // on the letter's top edge: clear above, blue either side and below
        assertSame(shine, MatchdayPoster.onLight(shine, 5, 5, ink));
        // dark lettering, a logo on its own black box, nothing at all: each the same array back
        int[] dark = {0xFF101010, 0, 0xFF101010, 0};
        assertSame(dark, MatchdayPoster.onLight(dark, 2, 2, ink));
        int[] boxed = {0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000, white, 0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000};
        assertSame("white on its own black box", boxed, MatchdayPoster.onLight(boxed, 3, 3, ink));
        assertSame(shine, MatchdayPoster.onLight(shine, 0, 0, ink));
        assertNull(MatchdayPoster.onLight(null, 2, 2, ink));
    }

    @Test public void theLightWallLogoIsMadeOnceAndLetGoWithThePoster() {
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        assertNull("no logo: none", d.channelOnLight(0xFF101830));
        // white lettering on nothing: a second bitmap, in the ink, made once
        Bitmap white = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888);
        for (int x = 1; x < 7; x += 2) for (int y = 1; y < 3; y++) white.setPixel(x, y, 0xFFFFFFFF);
        d.channelLogo = white;
        Bitmap on = d.channelOnLight(0xFF101830);
        assertNotSame(white, on);
        assertEquals(0xFF101830, on.getPixel(1, 1));
        assertEquals(0, on.getPixel(0, 0));
        assertSame("made once", on, d.channelOnLight(0xFF101830));
        assertEquals("the logo itself untouched", 0xFFFFFFFF, white.getPixel(1, 1));
        // another ink: made again, the old one let go
        Bitmap navy = d.channelOnLight(0xFF1C2452);
        assertNotSame(on, navy);
        assertTrue(on.isRecycled());
        assertEquals(0xFF1C2452, navy.getPixel(3, 2));
        // dark lettering has nothing to change: the logo itself
        Bitmap dark = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888);
        dark.setPixel(2, 2, 0xFF202020);
        d.channelLogo = dark;
        assertSame(dark, d.channelOnLight(0xFF101830));
        assertTrue("the last logo's version let go", navy.isRecycled());
        d.channelLogo = white;
        Bitmap again = d.channelOnLight(0xFF101830);
        d.recycle();
        assertTrue(again.isRecycled());
        assertTrue(white.isRecycled());
        assertNull(d.channelOnLight(0xFF101830));
        dark.recycle();
    }

    @Test public void aLogosInkIsItsOwnColourNotItsWhite() {
        int[] laLiga = {0xFFFF4B44, 0xFFFF4B44, 0xFFFFFFFF, 0x00000000, 0xFFFF4B44};
        assertEquals(0xFFFF4B44, MatchdayPoster.inkOf(laLiga, 0xFF000000));
        assertEquals("all white: the fallback", 0xFF123456, MatchdayPoster.inkOf(new int[]{0xFFFFFFFF, 0}, 0xFF123456));
    }

    @Test public void theSofaPicturesVIsTwoBarsInItsBox() {
        RectF r = new RectF();
        MatchdayPoster.sofaVee(500f, 300f, 92f, 98f).computeBounds(r, true);
        assertEquals(454f, r.left, 0.5f);
        assertEquals(546f, r.right, 0.5f);
        assertEquals(251f, r.top, 0.5f);
        assertEquals(347.7f, r.bottom, 0.5f);
    }

    // ---- every look drawn ------------------------------------------------------------------------------------------------

    @Test public void everyLookDrawsEveryMomentAndAsAPanel() {
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data d = data(4);
        for (PosterTheme t : PosterLooks.ORDER) {
            d.theme = t;
            assertTrue(t.name(), MatchdayPoster.enough(t, d));
            int w = 324, h = t.heightFor(w);
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
                Bitmap b = MatchdayPoster.make(c, t, d, m, 2, 1, w, h, h);
                assertNotNull(t + " " + m, b);
                assertEquals(w, b.getWidth());
                assertEquals(h, b.getHeight());
                assertTrue("drawn: " + t + " " + m, varied(b));
                b.recycle();
            }
            // Coming up's panel: taller than the look, the bar's room below it
            Bitmap p = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 228, 360, 324);
            assertNotNull(t + " as a panel", p);
            p.recycle();
            // the card reveal: the look and its moment over it, each moment in turn
            MatchdayPoster.Reveal r = MatchdayPoster.reveal(c, d, w, h);
            assertNotNull(t + " as the card reveal", r);
            Bitmap frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
                r.setMoment(c, m, 1, 1);
                r.draw(new Canvas(frame), 1_500L);
            }
            frame.recycle();
            r.recycle();
        }
        d.recycle();
    }

    @Test public void aLookWithoutItsPhotosIsNeverMade() {
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data none = data(0), one = data(1), two = data(2);
        for (PosterTheme t : PosterLooks.ORDER) {
            assertFalse(MatchdayPoster.enough(t, none));
            assertNull("never a poster without its players", MatchdayPoster.make(c, t, none, MatchdayPoster.PRE, -1, -1, 200, 250, 250));
            assertEquals(t.name(), t.perSide == 1, MatchdayPoster.enough(t, one));
            assertEquals(t.name(), t.perSide <= 2, MatchdayPoster.enough(t, two));
        }
        // a match photo (not a cut-out) for the looks that clip one into their column, never for those standing over the art
        MatchdayPoster.Pic photo = figure("A", "1", 0xFF7A8899);
        photo.cutout = false;
        assertTrue(MatchdayPoster.usable(PosterTheme.SPLIT_PANEL_CHIAROSCURO, photo));
        assertFalse(MatchdayPoster.usable(PosterTheme.EDITORIAL_CHESTERFIELD, photo));
        // a head-and-shoulders cut-out too short to stand behind the sofa
        MatchdayPoster.Pic head = figure("B", "2", 0xFF7A8899);
        head.below = head.ed;
        assertFalse(MatchdayPoster.usable(PosterTheme.EDITORIAL_CHESTERFIELD, head));
        assertTrue(MatchdayPoster.usable(PosterTheme.BROADCAST_CHEVRON, head));
        photo.recycle();
        head.recycle();
        none.recycle();
        one.recycle();
        two.recycle();
    }

    @Test public void aBadgeFilledEdgeToEdgeKeepsItsLightLinesInWhite() {
        // a white figure on a red box, the box filled edge to edge (the NBA's kind of badge): all in white it would be a box
        Bitmap badge = Bitmap.createBitmap(60, 120, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(badge);
        Paint p = new Paint();
        p.setColor(0xFFC8102E);
        cv.drawRoundRect(new RectF(0, 0, 60, 120), 12, 12, p);
        p.setColor(0xFFFFFFFF);
        cv.drawRect(24, 20, 36, 100, p);
        int[] px = new int[60 * 120];
        badge.getPixels(px, 0, 60, 0, 0, 60, 120);
        assertTrue(MatchdayPoster.filled(px, 60, 120));
        // a ring is see-through inside: its own white shape says what it is
        Bitmap ring = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        Paint stroke = new Paint();
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(12f);
        stroke.setColor(0xFFFFFFFF);
        new Canvas(ring).drawCircle(50, 50, 40, stroke);
        int[] rp = new int[100 * 100];
        ring.getPixels(rp, 0, 100, 0, 0, 100, 100);
        assertFalse(MatchdayPoster.filled(rp, 100, 100));
        // the badge's mark: its figure white and solid, its red let go most of the way (never a plain white box)
        Bitmap mark = MatchdayPoster.lightMark(new CompIcons.Icon(badge, true));
        assertNotNull(mark);
        assertEquals(255, mark.getPixel(30, 60) >>> 24);
        assertTrue("the red all but see-through", (mark.getPixel(8, 60) >>> 24) < 80);
        mark.recycle();
        badge.recycle();
        ring.recycle();
    }

    // ---- the tests' stand-ins ------------------------------------------------------------------------------------------------

    /** A plain shape where a player would stand: a round top and a body, no face (never a person), see-through round it. */
    static Bitmap figureBitmap(int colour) {
        Bitmap b = Bitmap.createBitmap(300, 450, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        cv.drawCircle(150, 110, 70, p);
        cv.drawRoundRect(new RectF(40, 190, 260, 450), 60, 60, p);
        return b;
    }

    /** The stand-in as a poster's photo, its "eyes" where a face's would be. */
    static MatchdayPoster.Pic figure(String name, String id, int colour) {
        MatchdayPoster.Pic pic = new MatchdayPoster.Pic();
        pic.name = name;
        pic.id = id;
        pic.url = "test://" + id + "/" + name;
        pic.photo = figureBitmap(colour);
        pic.cx = 150;
        pic.cy = 100;
        pic.ed = 44;
        pic.cutout = true;
        pic.below = 449 - 100;
        return pic;
    }

    static Bitmap disc(int colour) {
        Bitmap b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        new Canvas(b).drawCircle(60, 60, 56, p);
        return b;
    }

    /** Arsenal v Manchester United with n stand-ins a side, the kits as Worn picks them. */
    static MatchdayPoster.Data data(int n) {
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        d.fixtureId = "740912";
        d.sport = ComingUp.FOOTBALL;
        d.comp = "Premier League";
        d.compSlug = "eng.1";
        d.compShades = FixturePoster.compShades(null, "eng.1", "Premier League");
        d.compLogo = disc(0xFF3D195B);
        d.round = 16;
        d.venue = "Emirates Stadium";
        d.city = "London";
        d.start = ZonedDateTime.of(2026, 12, 20, 16, 30, 0, 0, ZoneId.of("Europe/London")).toInstant().toEpochMilli();
        d.zone = ZoneId.of("Europe/London");
        d.channel = "Sky Sports Main Event";
        d.home.name = "Arsenal";
        d.home.shortName = "Arsenal";
        d.home.code = "ARS";
        d.away.name = "Manchester United";
        d.away.shortName = "Man United";
        d.away.code = "MUN";
        int[] worn = Worn.pick(null, 0xFFEF0107, 0xFFFFFFFF, 0xFFDA291C, 0xFF1D2C5B);
        d.home.kit = worn[0];
        d.home.trim = worn[1];
        d.away.kit = worn[2];
        d.away.trim = worn[3];
        d.home.crest = disc(0xFFEF0107);
        d.away.crest = disc(0xFFDA291C);
        for (int i = 0; i < n; i++) {
            d.home.pics.add(figure("Home " + (i + 1), "h" + i, 0xFF8899AA));
            d.away.pics.add(figure("Away " + (i + 1), "a" + i, 0xFFAA9988));
        }
        return d;
    }

    /** Whether a picture has something drawn in it (more than a few colours). */
    static boolean varied(Bitmap b) {
        Set<Integer> seen = new HashSet<>();
        for (int y = 0; y < b.getHeight(); y += 7) {
            for (int x = 0; x < b.getWidth(); x += 7) seen.add(b.getPixel(x, y));
        }
        return seen.size() > 20;
    }
}
