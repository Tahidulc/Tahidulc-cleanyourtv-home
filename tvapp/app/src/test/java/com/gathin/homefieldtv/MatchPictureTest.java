package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.Context;

import com.gathin.broadcast.MatchArt;
import com.gathin.broadcast.PicSources;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Squad;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * A football match's own picture where a game is shown whole (the kick-off reminder's card): its crests, kit colours,
 * competition and kick-off, and a featured player of each club where both are found. Invented clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class MatchPictureTest {
    @After public void after() {
        Exec.inline = false;
    }

    private static Game game() {
        Game g = new Game();
        g.id = "4040";
        g.slug = "eng.1";
        g.homeName = "Riverside";
        g.awayName = "Harbour";
        g.homeLogo = "https://example.invalid/crests/riverside.png";
        g.awayLogo = "https://example.invalid/crests/harbour.png";
        g.leagueLogo = "https://example.invalid/comps/cup.png";
        g.homeColor = "c8102e";
        g.awayColor = "db0007";
        g.awayAlt = "0a2240";
        return g;
    }

    private static Squad.Person player(int line, String number, String espn, String photo, boolean face) {
        Squad.Person p = new Squad.Person();
        p.line = line;
        p.number = number;
        p.espn = espn;
        p.photo = photo;
        p.face = face;
        return p;
    }

    @Test public void theFeaturedPlayerIsAForwardWithACutOut() {
        Squad s = new Squad();
        s.players.add(player(Squad.GK, "1", "https://e/1.png", "", false));
        s.players.add(player(Squad.MID, "8", "https://e/8.png", "", false));
        s.players.add(player(Squad.FWD, "11", "https://e/11.png", "", false));
        s.players.add(player(Squad.FWD, "9", "", "https://f/9.png", true));
        s.players.add(player(Squad.FWD, "7", "https://e/7.png", "", false));
        // The 9 has only a face: the 7 is the lowest number with a cut-out among the forwards.
        assertEquals("https://e/7.png", MatchPicture.featured(s));
        // No forward with one: a midfielder; none at all: "".
        Squad m = new Squad();
        m.players.add(player(Squad.FWD, "9", "", "https://f/9.png", true));
        m.players.add(player(Squad.MID, "10", "", "https://f/10-wide.png", false));
        assertEquals("https://f/10-wide.png", MatchPicture.featured(m));
        Squad none = new Squad();
        none.players.add(player(Squad.FWD, "9", "", "https://f/9.png", true));
        assertEquals("", MatchPicture.featured(none));
        assertEquals("", MatchPicture.featured(null));
    }

    @Test public void itsAddressHasTheCrestsTheKitsTheCompetitionAndTheKickOff() {
        Game g = game();
        long ko = java.time.ZonedDateTime.of(2026, 12, 9, 20, 0, 0, 0, java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        String u = MatchPicture.url(g, ko, null, null);
        assertArrayEquals(new String[]{g.homeLogo, g.awayLogo}, PicSources.fixtureCrests(u));
        // Two reds: the away side's second colour.
        assertArrayEquals(MatchArt.kits(0xc8102e, 0xdb0007, 0x0a2240), PicSources.fixtureColours(u));
        assertEquals(0xFF0A2240, PicSources.fixtureColours(u)[1]);
        String[] more = PicSources.matchMore(u);
        assertNotNull(more);
        assertEquals(g.leagueLogo, more[0]);
        assertEquals(LiveText.hm(ko), more[1]);
        assertEquals("", more[2]);
        // The players only both together.
        assertEquals("", PicSources.matchMore(MatchPicture.url(g, ko, "https://e/7.png", ""))[2]);
        String[] both = PicSources.matchMore(MatchPicture.url(g, ko, "https://e/7.png", "https://e/9.png"));
        assertEquals("https://e/7.png", both[2]);
        assertEquals("https://e/9.png", both[3]);
        assertEquals("", MatchPicture.url(null, ko, null, null));
    }

    @Test public void aFootballKickOffCardHasTheMatchsPictureAProgrammesHasNone() {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        ReminderCard.Looks.ready(app);
        ReminderCard.Face.Answer none = new ReminderCard.Face.Answer() {
            @Override public void ok() {}

            @Override public void close() {}

            @Override public void again() {}
        };
        long start = System.currentTimeMillis();
        Game g = game();
        Reminders.Reminder kick = Reminders.Reminder.forGame("football:4040", "football", "Harbour Cup", g.json().toString(),
                "Riverside v Harbour", start, "", "", "");
        String art = new ReminderCard.Face(app, kick, none).art();
        assertArrayEquals(new String[]{g.homeLogo, g.awayLogo}, PicSources.fixtureCrests(art));
        assertEquals(g.leagueLogo, PicSources.matchMore(art)[0]);
        Reminders.Reminder show = new Reminders.Reminder("x:1", "Harbour TV", "", "The Long Tide", start, start + 3_600_000L);
        assertEquals("", new ReminderCard.Face(app, show, none).art());
        // Another sport's game keeps its logo.
        Reminders.Reminder nba = Reminders.Reminder.forGame("nba:77", "nba", "NBA", "", "Rivers v Harbours", start, "", "", "");
        assertEquals("", new ReminderCard.Face(app, nba, none).art());
        assertNull(PicSources.matchMore(""));
    }
}
