package com.gathin.tvhomephone.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.ComingUp;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.GameClock;
import com.gathin.tvhomephone.sports.LiveClock;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home style Cover's choices (Cover), with made-up clubs, titles and channels: what is featured and in what order, each
 * one's words and buttons, the tiles and an empty one's place, which game takes the picture and for how long, where a
 * game is in words, the scorer, the scores list, the count to kick-off and the live clock second by second.
 */
public class CoverTest {
    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final long MIN = 60_000L, NOW = ZonedDateTime.of(2030, 3, 5, 12, 0, 0, 0, UTC).toInstant().toEpochMilli();

    private static Pick pick(int id, boolean tv, String title) {
        Pick p = new Pick();
        p.id = id;
        p.tv = tv;
        p.title = title;
        p.year = "2029";
        p.genre = "Drama";
        p.length = "1h 50m";
        p.cert = "12A";
        p.vote = 7.4;
        p.backdrop = "/pics/" + id + "-wide.png";
        p.poster = "/pics/" + id + ".png";
        return p;
    }

    private static ComingUp.Panel panel(String key, String home, String away, long start, boolean live) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = key;
        p.sport = ComingUp.FOOTBALL;
        p.comp = "Harbour League";
        p.home = home;
        p.away = away;
        p.start = start;
        p.live = live;
        p.channel = "Harbour Sports 1";
        return p;
    }

    private static Game game(String id, String homeId, String awayId, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.homeId = homeId;
        g.awayId = awayId;
        g.homeName = "Club " + homeId;
        g.awayName = "Club " + awayId;
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    @Test public void theGameLeadsThenTheFilmsAndSeriesFiveAtMost() {
        List<Cover.Feature> picks = new ArrayList<>();
        for (int i = 0; i < 7; i++) picks.add(Cover.title(pick(10 + i, i % 2 == 1, "Title " + i), false));
        picks.add(1, Cover.title(pick(10, false, "Title 0"), false));
        List<Cover.Feature> none = Cover.featured(null, picks);
        assertEquals(Cover.MOST, none.size());
        assertEquals("Title 0", none.get(0).title);
        assertEquals("each once", "Title 1", none.get(1).title);
        Cover.Feature g = Cover.game(panel("football:1", "Harbour City", "Northfield", NOW + 3 * 60 * MIN, false), NOW, UTC, false);
        List<Cover.Feature> with = Cover.featured(g, picks);
        assertEquals(Cover.MOST, with.size());
        assertSame(g, with.get(0));
        assertEquals("Title 3", with.get(4).title);
        assertTrue(Cover.featured(null, null).isEmpty());
    }

    @Test public void theNextGameWithinADayLeadsAndOneOnNowFirst() {
        ComingUp.Panel far = panel("a", "A", "B", NOW + 30 * 60 * MIN, false), soon = panel("b", "C", "D", NOW + 5 * 60 * MIN, false),
                sooner = panel("c", "E", "F", NOW + 2 * 60 * MIN, false), on = panel("d", "G", "H", NOW - 20 * MIN, true);
        assertNull(Cover.lead(Arrays.asList(far), NOW));
        assertSame(sooner, Cover.lead(Arrays.asList(far, soon, sooner), NOW));
        assertSame(on, Cover.lead(Arrays.asList(far, soon, sooner, on), NOW));
        ComingUp.Panel done = panel("e", "I", "J", NOW - 3 * 60 * MIN, true);
        done.over = true;
        assertSame(soon, Cover.lead(Arrays.asList(done, soon), NOW));
        assertNull(Cover.lead(null, NOW));
        // the tile under the picture has the next one after it
        assertSame(soon, Cover.after(Arrays.asList(done, sooner, soon), "c"));
        assertNull(Cover.after(Arrays.asList(done), null));
    }

    @Test public void theWordsAndButtonsOfEachKind() {
        Cover.Feature film = Cover.title(pick(1, false, "The Long Harbour"), false);
        assertEquals(Cover.FILM, film.kind);
        assertEquals("TONIGHT'S FILM", film.label);
        assertEquals("Drama", film.sub);
        assertEquals("74%  ·  2029  ·  1h 50m  ·  12A", film.facts);
        assertEquals("/pics/1-wide.png", film.picture);
        assertEquals("Play", film.first());
        assertEquals("My List", film.second());
        Pick p = pick(2, true, "Harbour Lights");
        p.backdrop = null;
        Cover.Feature series = Cover.title(p, true);
        assertEquals("NEW SERIES", series.label);
        assertEquals("its poster when it has no wide picture", "/pics/2.png", series.picture);
        assertTrue(series.listed);

        // Saturday 9 March 2030, 12:30
        long kick = ZonedDateTime.of(2030, 3, 9, 12, 30, 0, 0, UTC).toInstant().toEpochMilli();
        Cover.Feature game = Cover.game(panel("football:7", "Harbour City", "Northfield", kick, false), NOW, UTC, false);
        assertEquals("COMING UP  ·  HARBOUR LEAGUE", game.label);
        assertEquals("Harbour City\nv Northfield", game.title);
        assertEquals("Saturday 9 March  ·  12:30", game.sub);
        assertEquals("Harbour Sports 1", game.channel);
        assertEquals("Remind me", game.first());
        assertEquals("Match page", game.second());
        game.reminded = true;
        assertEquals("Reminder set", game.first());
        Cover.Feature on = Cover.game(panel("football:8", "Eastmoor", "Valdora", NOW - 10 * MIN, true), NOW, UTC, false);
        assertEquals("LIVE NOW  ·  HARBOUR LEAGUE", on.label);
        assertEquals("On now", on.sub);
        assertEquals("Watch", on.first());
        assertEquals("Today", Cover.fullDay(NOW + 60 * MIN, NOW, UTC));
        assertEquals("Tomorrow", Cover.fullDay(NOW + 24 * 60 * MIN, NOW, UTC));
    }

    @Test public void theTilesAndAnEmptyOnesPlace() {
        LiveNow l = new LiveNow("k1", "Harbour TV", "/pics/logo.png", 101, null);
        l.now = "The Evening Table";
        l.picture = "/pics/now.png";
        l.progress = 0.4f;
        Resume.Card k = new Resume.Card();
        k.title = "Harbour Lights";
        k.line = "S2 E4 · 21m left";
        k.poster = "/pics/hl.png";
        k.progress = 0.6f;
        List<Pick> mine = Arrays.asList(pick(1, false, "Salt & Starlight"), pick(2, true, "Coldwater"), pick(3, false, "Glass River"));
        Cover.Tile live = Cover.live(l), resume = Cover.resume(k), list = Cover.list(mine),
                coming = Cover.coming(panel("football:1", "Kestria", "Lowmark", NOW + 26 * 60 * MIN, false), NOW, UTC);
        assertEquals("LIVE NOW", live.label);
        assertEquals("The Evening Table", live.head);
        assertEquals("Harbour TV", live.detail);
        assertEquals("/pics/now.png", live.picture);
        assertEquals(0.4f, live.progress, 0f);
        assertEquals("CONTINUE WATCHING", resume.label);
        assertEquals("S2 E4 · 21m left", resume.detail);
        assertEquals("Kestria v Lowmark", coming.head);
        assertEquals("Tomorrow 14:00  ·  Harbour Sports 1", coming.detail);
        assertEquals("Salt & Starlight and 2 more", list.head);
        assertEquals("3 films and shows", list.detail);
        assertEquals("Coldwater", Cover.list(mine.subList(1, 2)).head);
        assertEquals("1 film or show", Cover.list(mine.subList(1, 2)).detail);
        assertNull(Cover.list(new ArrayList<>()));
        assertNull(Cover.live(null));
        // a channel with no guide: its name, its logo
        LiveNow bare = new LiveNow("k2", "Fieldside Sports", "/pics/fs.png", 102, null);
        assertEquals("Fieldside Sports", Cover.live(bare).head);
        assertEquals("/pics/fs.png", Cover.live(bare).picture);

        List<Cover.Tile> all = Cover.tiles(live, resume, coming, list);
        assertEquals(4, all.size());
        assertEquals(Cover.T_COMING, all.get(2).kind);
        List<Cover.Tile> some = Cover.tiles(null, resume, null, list);
        assertEquals(2, some.size());
        assertEquals("the next takes the empty one's place", Cover.T_CONTINUE, some.get(0).kind);
        assertEquals(Cover.T_LIST, some.get(1).kind);
        assertTrue(Cover.tiles(null, null, null, null).isEmpty());
    }

    @Test public void matchdayTakesThePictureFromAnHourBeforeToAQuarterOfAnHourAfter() {
        List<String> clubs = Arrays.asList("501", "502");
        Game mine = game("1", "501", "777", Game.PRE, NOW + 90 * MIN), other = game("2", "888", "999", Game.LIVE, NOW - 30 * MIN);
        List<Game> games = Arrays.asList(other, mine);
        Map<String, Long> ended = new HashMap<>();
        Set<String> wasLive = new HashSet<>();
        assertNull("more than an hour before", Cover.takeover(games, clubs, ended, NOW));
        assertSame(mine, Cover.takeover(games, clubs, ended, NOW + 31 * MIN));
        assertNull("no club followed", Cover.takeover(games, new ArrayList<>(), ended, NOW + 31 * MIN));
        mine.state = Game.LIVE;
        Cover.noteEnds(games, wasLive, ended, NOW + 100 * MIN);
        assertSame(mine, Cover.takeover(games, clubs, ended, NOW + 100 * MIN));
        assertTrue(ended.isEmpty());
        mine.state = Game.POST;
        Cover.noteEnds(games, wasLive, ended, NOW + 200 * MIN);
        Cover.noteEnds(games, wasLive, ended, NOW + 205 * MIN);
        assertEquals("its full time kept as first seen", Long.valueOf(NOW + 200 * MIN), ended.get("1"));
        assertSame(mine, Cover.takeover(games, clubs, ended, NOW + 214 * MIN));
        assertNull(Cover.takeover(games, clubs, ended, NOW + 216 * MIN));

        // two of the family's clubs: one being played before one about to kick off, whichever club comes first
        Game first = game("3", "501", "700", Game.PRE, NOW + 20 * MIN), second = game("4", "701", "502", Game.LIVE, NOW - 40 * MIN);
        assertSame(second, Cover.takeover(Arrays.asList(first, second), clubs, null, NOW));
        second.state = Game.PRE;
        second.kickoff = NOW + 10 * MIN;
        assertSame("the next to kick off", second, Cover.takeover(Arrays.asList(first, second), clubs, null, NOW));
    }

    @Test public void whereAGameIsInWordsItsScorerAndTheScoresList() {
        Game g = game("1", "501", "502", Game.LIVE, NOW - 30 * MIN);
        g.period = 1;
        assertEquals("First half", Cover.period(g));
        g.halftime = true;
        assertEquals("Half time", Cover.period(g));
        g.halftime = false;
        g.period = 2;
        assertEquals("Second half", Cover.period(g));
        g.period = 3;
        assertEquals("Extra time", Cover.period(g));
        g.period = 5;
        assertEquals("Penalties", Cover.period(g));
        g.state = Game.POST;
        assertEquals("Full time", Cover.period(g));
        g.state = Game.PRE;
        assertEquals("", Cover.period(g));

        assertEquals("", Cover.scorer(g, "home"));
        g.goals.add(new String[]{"a", "Vale", "17'", "home", "", ""});
        g.goals.add(new String[]{"b", "Okoro", "44", "away", "pen", ""});
        g.goals.add(new String[]{"c", "Marsh", "67'", "home", "", ""});
        assertEquals("the latest", "Marsh 67'", Cover.scorer(g, "home"));
        assertEquals("Okoro 44' (pen)", Cover.scorer(g, "away"));

        Game a = game("2", "1", "2", Game.LIVE, NOW), b = game("3", "3", "4", Game.PRE, NOW), c = game("4", "5", "6", Game.LIVE, NOW),
                d = game("5", "7", "8", Game.POST, NOW);
        g.state = Game.LIVE;
        List<Game> others = Cover.others(Arrays.asList(g, a, b, c, d), "1", Cover.SCORES);
        assertEquals("those being played, not the card's own", Arrays.asList(a, c), others);
        assertEquals(1, Cover.others(Arrays.asList(g, a, b, c, d), "1", 1).size());
        assertTrue(Cover.others(null, "1", 4).isEmpty());
        assertEquals(0xFFC8102E, Cover.kit("c8102e"));
        assertEquals(0xFF3A3F4B, Cover.kit(""));
    }

    @Test public void theCountToKickOffInMinutesAndSecondsInsideItsLastHour() {
        long kick = NOW + 38 * MIN + 14_000L;
        assertEquals("38:14", Cover.countdown(kick, NOW));
        assertEquals("38:13", Cover.countdown(kick, NOW + 1000));
        assertEquals("00:01", Cover.countdown(kick, kick - 1));
        assertEquals("", Cover.countdown(kick, kick));
        assertEquals("60:00", Cover.countdown(NOW + 60 * MIN, NOW));
        assertEquals("outside its last hour", "", Cover.countdown(NOW + 61 * MIN, NOW));
        assertEquals("3 h 12 min", Cover.until(NOW + 192 * MIN, NOW));
        assertEquals("2 h", Cover.until(NOW + 120 * MIN, NOW));
        assertEquals("", Cover.until(NOW + 60 * MIN, NOW));
    }

    @Test public void aLiveGamesClockGoesOnSecondBySecond() {
        Game g = game("clock-1", "501", "502", Game.LIVE, NOW - 70 * MIN);
        g.period = 2;
        g.clock = 66 * 60;
        g.displayClock = "67'";
        g.detail = "67'";
        assertEquals("66:00", LiveClock.words(g, NOW));
        assertEquals("66:23", LiveClock.words(g, NOW + 23_000L));
        assertEquals(GameClock.show(g, NOW + 41_000L)[0], LiveClock.words(g, NOW + 41_000L));
        g.halftime = true;
        assertEquals("HT", LiveClock.words(g, NOW + 60_000L));
        g.halftime = false;
        g.state = Game.POST;
        assertEquals("FT", LiveClock.words(g, NOW + 60_000L));
    }
}
