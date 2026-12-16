package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The broadcast lower third the scoreboard's notifications pop up as on screen (LowerThird): about 600 px wide at 1080p
 * and scaled with the screen, its label tab, bar and info strip; every kind of event read from the alerts as the apps
 * build them; every scoreboard look its own version; the accent line in the side's main kit colour, its trim only where
 * that clashes with the bar; long names fitting their room, nothing over anything else (the VAR decision's badge never
 * over the name); its motion staged in and out. Made-up clubs (Whitebrook v Riverside) and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LowerThirdTest {
    /** Every look the apps have (BoardBug.Style / OverlayBug.Style), and one no look knows. */
    static final String[] STYLES = {"CLASSIC", "GLASS", "LIGHT", "CLUB", "MINIMAL", "CRESTS", "STACKED", "CARD", "FROSTED", "KITS",
            "FLOODLIGHT", "SPLITKIT", "TICKER", "DUO", "LED", "TILES", "TILES_V2", "STACK_CARD", "BROADCAST_BAR", "TEAM_CAPSULE",
            "SKY_STACK", "SKY_RIBBON", "COMPETITION", "SOMETHING_NEW"};
    static final String LONG = "Maximiliano Alejandro Fernández-Castellanos de la Vega y Montenegro";

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    static LowerThird.Skin skin(String style) {
        return LowerThird.skin(style, CompBug.Kind.PL, "eng.1", "Northern Shield");
    }

    static TilesBoard.Kit kit(int body, int trim) {
        return new TilesBoard.Kit("home", body, trim, TilesBoard.Pattern.PLAIN, 0, false);
    }

    static LowerThird.Match match() {
        LowerThird.Match m = new LowerThird.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.homeCode = "WHI";
        m.awayCode = "RIV";
        m.home = 2;
        m.away = 1;
        m.homeKit = kit(0xFF1B458F, 0xFFF2C230);
        m.awayKit = kit(0xFFC8102E, 0xFFFFFFFF);
        m.stats = "Possession 54% – 46%  ·  Shots 7 – 5  ·  On target 3 – 2";
        LowerThird.Scorer a = new LowerThird.Scorer();
        a.name = "J. Smith";
        a.minute = "23'";
        a.side = 1;
        LowerThird.Scorer b = new LowerThird.Scorer();
        b.name = "M. Okafor";
        b.minute = "51' pen";
        b.side = 2;
        m.scorers.addAll(Arrays.asList(a, b));
        return m;
    }

    /** The board's line-ups as ESPN gives them: a few players with numbers and places. */
    static List<String[]> rows(String... names) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            String[] p = new String[13];
            Arrays.fill(p, "");
            p[LineupsBar.P_NUMBER] = String.valueOf(9 + i);
            p[LineupsBar.P_NAME] = names[i];
            p[LineupsBar.P_POSITION] = i == 0 ? "F" : "CM";
            p[LineupsBar.P_ID] = String.valueOf(100 + i);
            out.add(p);
        }
        return out;
    }

    static LowerThird.Alert alert(String chip, String line) {
        LowerThird.Alert a = new LowerThird.Alert();
        a.chip = chip;
        a.title = line;
        a.line = line;
        a.own = true;
        a.side = 1;
        a.homeRows = rows("Jordan Smith", "Theo Reyes");
        a.awayRows = rows("Marco Okafor", "Eli Brandt");
        return a;
    }

    /** An alert of every kind, as the apps build them (their chips and words). */
    static Map<String, LowerThird.Alert> everyKind(String name) {
        Map<String, LowerThird.Alert> m = new HashMap<>();
        LowerThird.Alert goal = alert("GOAL", name + " 23'");
        goal.assist = "Theo Reyes";
        m.put(LowerThird.GOAL, goal);
        m.put(LowerThird.OWN_GOAL, alert("GOAL", name + " 31' (og)"));
        LowerThird.Alert pen = alert("PENALTY", "Foul in the box");
        pen.player = name;
        m.put(LowerThird.PEN_AWARDED, pen);
        LowerThird.Alert miss = alert("PENALTY MISSED", "Over the bar");
        miss.player = name;
        m.put(LowerThird.PEN_MISSED, miss);
        LowerThird.Alert saved = alert("PENALTY", "Saved by the keeper");
        saved.player = name;
        m.put(LowerThird.PEN_SAVED, saved);
        m.put(LowerThird.YELLOW, alert("YELLOW CARD", name + " 34'"));
        m.put(LowerThird.SECOND_YELLOW, alert("RED CARD", name + " 61' second yellow"));
        m.put(LowerThird.RED, alert("RED CARD", name + " 61'"));
        LowerThird.Alert sub = alert("SUBSTITUTION", "63'");
        sub.on = new String[]{name, "Theo Reyes"};
        sub.off = new String[]{"Jordan Smith", "Ari Long"};
        sub.subsMinute = "63'";
        m.put(LowerThird.SUB, sub);
        LowerThird.Alert check = alert("VAR", "Checking for a penalty");
        check.title = "Possible penalty";
        check.varCheck = true;
        m.put(LowerThird.VAR_CHECK, check);
        LowerThird.Alert decision = alert("VAR", "Penalty overturned");
        decision.title = "No penalty";
        decision.player = name;
        decision.pages = new String[][]{{"No penalty", "Penalty overturned"}, {"Why", "Contact outside the area"}};
        m.put(LowerThird.VAR_DECISION, decision);
        LowerThird.Alert hurt = alert("INJURY", name + " 70'");
        hurt.tag = "Treatment on the pitch";
        m.put(LowerThird.INJURY, hurt);
        m.put(LowerThird.POTM, alert("PLAYER OF THE MATCH", name));
        m.put(LowerThird.KICK_OFF, alert("KICK-OFF", "Whitebrook v Riverside"));
        m.put(LowerThird.SECOND_HALF, alert("SECOND HALF", "Whitebrook 1–0 Riverside"));
        m.put(LowerThird.HALF_TIME, alert("HALF TIME", "Whitebrook 1–0 Riverside"));
        m.put(LowerThird.FULL_TIME, alert("FULL TIME", "Whitebrook 2–1 Riverside"));
        LowerThird.Alert added = alert("ADDED TIME", "+4 minutes");
        added.addedMins = 4;
        m.put(LowerThird.ADDED, added);
        LowerThird.Alert other = alert("WEATHER", "Light rain at the ground");
        other.title = "12°C";
        m.put(LowerThird.OTHER, other);
        return m;
    }

    // ---- the kinds -------------------------------------------------------------------------------------------------------

    @Test public void everyKindIsReadFromTheAlertsAsTheAppsBuildThem() {
        Map<String, LowerThird.Alert> all = everyKind("Jordan Smith");
        for (String kind : LowerThird.KINDS) {
            LowerThird.Alert a = all.get(kind);
            assertNotNull("an alert for " + kind, a);
            assertEquals(kind, kind, LowerThird.kindOf(a));
            LowerThird.Note n = LowerThird.note(a, match());
            assertEquals(kind, n.kind);
            assertFalse(kind, n.label.isEmpty());
            assertFalse(kind, n.pages.isEmpty());
        }
        // A goal: his name apart from the minute, his number from the line-ups, the score after it, the assist after it.
        LowerThird.Note g = LowerThird.note(all.get(LowerThird.GOAL), match());
        assertEquals("23'", g.minute);
        assertEquals("Smith", g.page(0).who.last);
        assertEquals("9", g.page(0).who.number);
        assertEquals("Striker", g.page(0).who.position);
        assertEquals(2, g.scoreHome);
        assertEquals(1, g.changed);
        assertEquals("Reyes", g.page(0).second.last);
        assertEquals("Assist", g.page(0).secondWord);
        // An own goal counts for the other side: the player in his own club's kit.
        LowerThird.Note og = LowerThird.note(all.get(LowerThird.OWN_GOAL), match());
        assertEquals(2, og.page(0).who.side);
        // Two substitutions at once: a page each, the one coming on and the one going off.
        LowerThird.Note sub = LowerThird.note(all.get(LowerThird.SUB), match());
        assertEquals(2, sub.pages.size());
        assertEquals("Smith", sub.page(0).second.last);
        // Half time's figures and full time's scorers.
        assertTrue(LowerThird.note(all.get(LowerThird.HALF_TIME), match()).page(0).note.startsWith("Possession"));
        assertEquals(LowerThird.WHITE, LowerThird.colourOf(LowerThird.FULL_TIME, 0));
        // The decision's line in its strip, its why kept whole for the panel after it; the badge says the decision.
        LowerThird.Note dec = LowerThird.note(all.get(LowerThird.VAR_DECISION), match());
        assertEquals("NO PENALTY", dec.page(0).decision);
        assertEquals("Penalty overturned", dec.page(0).note);
        assertEquals("Contact outside the area", dec.why);
        // A penalty missed as the launcher says it ("M. Okafor 88'", the miss in its tag): the taker, the minute, the miss.
        LowerThird.Alert missed = alert("PENALTY MISSED", "Marco Okafor 88'");
        missed.tag = "Over the bar";
        LowerThird.Note pm = LowerThird.note(missed, match());
        assertEquals(LowerThird.PEN_MISSED, pm.kind);
        assertEquals("Okafor", pm.page(0).who.last);
        assertEquals("88'", pm.minute);
        assertEquals("Over the bar", pm.page(0).note);
        // Another game's goal: its words, its clubs' crests, its own score as its words say it (never this game's).
        LowerThird.Alert away = alert("GOAL", "Harbour Town 1–0 Westmere");
        away.own = false;
        LowerThird.Note other = LowerThird.note(away, match());
        assertEquals(1, other.scoreHome);
        assertEquals(0, other.scoreAway);
        assertEquals("Harbour Town", other.match.homeName);
        assertNull(other.page(0).who);
    }

    @Test public void theBoardsDataReadTheSameWayByBothApps() {
        List<String[]> stats = new ArrayList<>();
        stats.add(new String[]{"Possession", "54%", "46%"});
        stats.add(new String[]{"Player of the match", "C. Player · 2 goals", "", "one"});
        stats.add(new String[]{"Shots", "7", "5"});
        stats.add(new String[]{"On target", "3", "2"});
        stats.add(new String[]{"Corners", "4", "1"});
        assertEquals("Possession 54% – 46%  ·  Shots 7 – 5  ·  On target 3 – 2", LowerThird.statsLine(stats));
        assertEquals("", LowerThird.statsLine(null));
        List<String[]> goals = new ArrayList<>();
        goals.add(new String[]{"G|1|23'|Jordan Smith", "Jordan Smith", "23'", "home", "", "100"});
        goals.add(new String[]{"G|1|51'|Marco Okafor", "Marco Okafor", "51'", "away", "pen", "200"});
        goals.add(new String[]{"G|1|80'|Eli Brandt", "Eli Brandt", "80'", "home", "og", "201"});
        Map<String, Bitmap> faces = new HashMap<>();
        Bitmap face = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        faces.put("Jordan Smith", face);
        List<LowerThird.Scorer> sc = LowerThird.scorersOf(goals, faces);
        assertEquals(3, sc.size());
        assertEquals("Smith", sc.get(0).name);
        assertEquals(face, sc.get(0).photo);
        assertEquals("51' pen", sc.get(1).minute);
        assertEquals(2, sc.get(1).side);
        assertEquals("80' OG", sc.get(2).minute);
        assertNull(sc.get(1).photo);
        assertEquals(2, LowerThird.scoreOf("2–1")[0]);
        assertEquals(1, LowerThird.scoreOf("Whitebrook 2-1 Riverside")[1]);
        assertEquals(-1, LowerThird.scoreOf(null)[0]);
        List<String[]> events = new ArrayList<>();
        events.add(new String[]{"23'", "Goal", "Jordan Smith", "home", "E|1", "Theo Reyes", "100", "101"});
        events.add(new String[]{"40'", "Yellow Card", "Theo Reyes", "home", "E|2", "", "101", ""});
        assertEquals("Theo Reyes", LowerThird.assistOf(events, "Jordan Smith")[0]);
        assertEquals("101", LowerThird.assistOf(events, "J. Smith")[1]);
        assertNull(LowerThird.assistOf(events, "Eli Brandt"));
    }

    // ---- fitting ---------------------------------------------------------------------------------------------------------

    private static void inside(String what, RectF part, RectF room) {
        if (part.isEmpty()) return;
        assertTrue(what + " " + part + " in " + room, part.left >= room.left - 0.5f && part.right <= room.right + 0.5f);
    }

    private static void apart(String what, RectF a, RectF b) {
        if (a.isEmpty() || b.isEmpty()) return;
        assertFalse(what + " " + a + " over " + b, RectF.intersects(a, b));
    }

    @Test public void longNamesFitTheirRoomAndNothingRunsOverAnythingElseInEveryLook() {
        LowerThird lt = new LowerThird(app());
        for (String style : STYLES) {
            LowerThird.Skin s = skin(style);
            for (String name : new String[]{"Jordan Smith", LONG, "Ö"}) {
                Map<String, LowerThird.Alert> all = everyKind(name);
                for (String kind : LowerThird.KINDS) {
                    LowerThird.Note n = LowerThird.note(all.get(kind), match());
                    LowerThird.Geo g = LowerThird.geo(s, n);
                    // about 600 px wide at 1080p, its bar its whole width
                    assertEquals(LowerThird.NW, g.x1 - g.x0, 0f);
                    for (int i = 0; i < n.pages.size(); i++) {
                        String what = style + " " + kind + " page " + i + " " + name.length();
                        LowerThird.Lay l = lt.lay(n, s, i);
                        RectF room = new RectF(g.x0, l.room.top, g.x1, l.room.bottom);
                        inside(what + " name", l.name, room);
                        inside(what + " info", l.info, room);
                        inside(what + " second", l.second, room);
                        inside(what + " strip note", l.note, l.strip);
                        inside(what + " strip detail", l.detail, room);
                        inside(what + " the minute", l.minute, l.strip);
                        inside(what + " the score", l.score, n.team() ? room : l.strip);
                        for (RectF r : l.scorers) inside(what + " a scorer", r, l.strip);
                        // the words stop short of the kind's pictogram, the badge and the score
                        apart(what + " name/pictogram", l.name, l.pictogram);
                        apart(what + " name/badge", l.name, l.badge);
                        apart(what + " info/badge", l.info, l.badge);
                        apart(what + " name/score", l.name, l.score);
                        apart(what + " minute/score", l.minute, l.score);
                        apart(what + " score/note", l.score, l.note);
                        apart(what + " detail/note", l.detail, l.note);
                        assertTrue(what, l.nameSize >= 14f || l.nameSaid.isEmpty());
                    }
                }
            }
        }
    }

    @Test public void aLongNameShrinksThenGoesToAnInitialThenIsCutNeverOverItsRoom() {
        LowerThird lt = new LowerThird(app());
        LowerThird.Skin s = skin("TEAM_CAPSULE");
        LowerThird.Note shortOne = LowerThird.note(everyKind("Jordan Smith").get(LowerThird.GOAL), match());
        LowerThird.Lay a = lt.lay(shortOne, s, 0);
        assertTrue(a.nameSize > LowerThird.NAME_MIN);
        assertTrue(a.nameSaid, "Jordan Smith".equalsIgnoreCase(a.nameSaid));
        LowerThird.Note longOne = LowerThird.note(everyKind(LONG).get(LowerThird.GOAL), match());
        LowerThird.Lay b = lt.lay(longOne, s, 0);
        assertTrue(b.nameSize < a.nameSize);
        assertFalse(LONG.equalsIgnoreCase(b.nameSaid));
        assertTrue(b.nameSaid, b.nameSaid.startsWith("M. ") || b.nameSaid.endsWith("…"));
    }

    @Test public void theVarDecisionsBadgeNeverRunsOverTheName() {
        LowerThird lt = new LowerThird(app());
        String[] decisions = {"Goal", "No penalty", "Goal disallowed for offside in the build-up", "Red card upgraded after review"};
        for (String style : STYLES) {
            for (String dec : decisions) {
                for (String name : new String[]{"Jordan Smith", LONG, "Theo Reyes-Castellanos Hernández"}) {
                    LowerThird.Alert a = alert("VAR", "Overturned");
                    a.title = dec;
                    a.player = name;
                    LowerThird.Note n = LowerThird.note(a, match());
                    LowerThird.Lay l = lt.lay(n, skin(style), 0);
                    String what = style + " " + dec + " " + name;
                    assertFalse(what, l.badge.isEmpty());
                    apart(what + " name/badge", l.name, l.badge);
                    assertTrue(what + " info " + l.info + " badge " + l.badge, l.info.right <= l.badge.left - 8f);
                    apart(what, l.badge, l.pictogram);
                }
            }
        }
    }

    @Test public void theStripsNoteOnlyWhereThereIsRoomForIt() {
        LowerThird lt = new LowerThird(app());
        LowerThird.Skin s = skin("CLASSIC");
        LowerThird.Alert card = alert("YELLOW CARD", "Jordan Smith 34'");
        card.tag = "One more and he's banned";
        LowerThird.Lay l = lt.lay(LowerThird.note(card, match()), s, 0);
        assertTrue(l.noteShown);
        // the assist and a long note: the note left out rather than squeezed
        LowerThird.Alert goal = everyKind("Jordan Smith").get(LowerThird.GOAL);
        goal.assist = "Theo Reyes-Castellanos Hernández de la Vega";
        goal.mark = "pen";
        LowerThird.Lay g = lt.lay(LowerThird.note(goal, match()), s, 0);
        if (g.noteShown) assertTrue(g.note.width() > 0 && g.note.left >= g.detail.right);
    }

    // ---- another game: its crests, its competition ------------------------------------------------------------------------

    /** Another game's goal as the apps hand it over: Harbour Town v Westmere in a competition, both crests asked for. */
    static LowerThird.Alert elsewhere(String slug, String comp, List<String> asked) {
        LowerThird.Alert a = alert("GOAL", "Harbour Town 1–0 Westmere");
        a.line = "K. Adeyemi 23'";
        a.own = false;
        a.side = 1;
        a.homeRows = a.awayRows = null;
        a.other = LowerThird.otherGame("Harbour Town", "Westmere", "HAR", "WES", 0, 0, "https://crests.example/har.png",
                "https://crests.example/wes.png", 0x0F7A3C, 0xF2C230, url -> {
                    asked.add(url);
                    return url.endsWith("har.png") ? Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888) : null;
                });
        a.compSlug = slug;
        a.compName = comp;
        return a;
    }

    @Test public void anotherGamesNotificationAsksForBothCrestsAndShowsItsClubsAndScore() {
        List<String> asked = new ArrayList<>();
        LowerThird.Note n = LowerThird.note(elsewhere("uefa.europa", "UEFA Europa League", asked), match());
        // both crests asked for as it comes, the one in memory used, the other's roundel until it is
        assertEquals(Arrays.asList("https://crests.example/har.png", "https://crests.example/wes.png"), asked);
        assertTrue(n.other);
        assertFalse(n.own);
        assertNotNull(n.crestA);
        assertNull(n.crestB);
        assertEquals("HAR", n.match.code(1));
        assertEquals("Westmere", n.match.name(2));
        // its score as its alert says it, never the board's game's
        assertEquals(1, n.scoreHome);
        assertEquals(0, n.scoreAway);
        assertEquals(1, n.changed);
        LowerThird lt = new LowerThird(app());
        for (String style : STYLES) {
            LowerThird.Skin s = skin(style);
            LowerThird.Lay l = lt.lay(n, s, 0);
            LowerThird.Geo g = LowerThird.geo(LowerThird.skinFor(s, n), n);
            String what = style;
            // the score in the strip (the card styles' header), its clubs' codes and crests, nothing past the bar
            if (!LowerThird.skinFor(s, n).card) assertFalse(what, l.score.isEmpty());
            inside(what + " score", l.score, l.strip);
            assertTrue(what + " tab " + l.tab, l.tab.right <= g.x1 + 0.5f);
            assertTrue(what, LowerThird.size(s, n, 1920, 1080)[0] == LowerThird.size(s, new LowerThird.Note(), 1920, 1080)[0]);
        }
        // drawn, with the crest it has not got yet as a roundel
        LowerThird.Frames f = lt.render(n, skin("TEAM_CAPSULE"), 1920, 1080);
        assertTrue(opaque(f.pages[0]) > 20);
    }

    @Test public void anotherCompetitionsNotificationTakesItsNameAndColours() {
        LowerThird lt = new LowerThird(app());
        List<String> asked = new ArrayList<>();
        LowerThird.Note uel = LowerThird.note(elsewhere("uefa.europa", "UEFA Europa League", asked), match());
        assertEquals(CompBug.Kind.UEL, uel.comp);
        // a look of its own colours: the competition's colour in its tab and ground
        LowerThird.Skin pl = LowerThird.skin("CLASSIC", CompBug.Kind.PL, "eng.1", "Premier League");
        LowerThird.Skin s = LowerThird.skinFor(pl, uel);
        assertNotSame(pl, s);
        assertEquals(TilesBoard.compColour(CompBug.Kind.UEL), s.tabFoot);
        assertEquals("Europa League", lt.lay(uel, pl, 0).compSaid);
        // its words read on it
        assertTrue(BoardColours.contrast(s.ink, s.groundMid()) >= 3.0);
        assertTrue(BoardColours.contrast(s.stripInk, BoardColours.mix(s.stripTop, s.stripFoot, 0.5f)) >= 3.0);
        // a look in its competition's colours already (the kit boards): that look's own colours for this competition
        LowerThird.Skin tiles = LowerThird.skin("TILES_V2", CompBug.Kind.PL, "eng.1", "Premier League");
        assertEquals(LowerThird.skin("TILES_V2", CompBug.Kind.UEL, "uefa.europa", "UEFA Europa League").groundTop, LowerThird.skinFor(tiles, uel).groundTop);
        // every look: its name in the tab, fitted, the tab inside the bar
        for (String style : STYLES) {
            LowerThird.Skin b = LowerThird.skin(style, CompBug.Kind.PL, "eng.1", "Premier League");
            LowerThird.Lay l = lt.lay(uel, b, 0);
            assertFalse(style, l.compSaid.isEmpty());
            assertTrue(style, "Europa League".startsWith(l.compSaid.replace("…", "")));
        }
        // the board's own game, and another game in the board's own competition: the board's colours
        LowerThird.Note own = LowerThird.note(everyKind("Jordan Smith").get(LowerThird.GOAL), match());
        assertSame(pl, LowerThird.skinFor(pl, own));
        assertEquals("", lt.lay(own, pl, 0).compSaid);
        LowerThird.Note samePl = LowerThird.note(elsewhere("eng.1", "English Premier League", asked), match());
        assertSame(pl, LowerThird.skinFor(pl, samePl));
        // a competition with no colours of its own: the board's colours, its name all the same
        LowerThird.Note unknown = LowerThird.note(elsewhere("made.up", "Northern Shield", asked), match());
        assertSame(pl, LowerThird.skinFor(pl, unknown));
        assertEquals("Northern Shield", lt.lay(unknown, pl, 0).compSaid);
    }

    // ---- the accent: the main kit colour ------------------------------------------------------------------------------------

    @Test public void theAccentIsTheSidesMainKitColourItsTrimOnlyWhereThatClashes() {
        int dark = 0xFF12141B, light = 0xFFF4F6FA;
        TilesBoard.Kit blue = kit(0xFF1B458F, 0xFFF2C230);
        TilesBoard.Kit black = kit(0xFF111111, 0xFFF2C230);
        TilesBoard.Kit white = kit(0xFFFFFFFF, 0xFF0B2A6B);
        TilesBoard.Kit allDark = kit(0xFF121318, 0xFF15161C);
        assertEquals(0xFF1B458F, LowerThird.accent(blue, dark));
        assertEquals(0xFF1B458F, LowerThird.accent(blue, light));
        // the main colour too near the bar's ground: the trim
        assertTrue(LowerThird.clashes(0xFF111111, dark));
        assertEquals(0xFFF2C230, LowerThird.accent(black, dark));
        assertEquals(0xFFFFFFFF, LowerThird.accent(white, dark));
        assertEquals(0xFF0B2A6B, LowerThird.accent(white, light));
        // both clash: the main colour moved until it reads, never the bar's own colour
        int moved = LowerThird.accent(allDark, dark);
        assertFalse(LowerThird.clashes(moved, dark) && BoardColours.contrast(moved, dark) < 3.0);
        assertEquals(LowerThird.WHITE, LowerThird.accent(null, dark));
    }

    @Test public void eachLookIsItsOwnVersionAndSkyKeepsItsCompetitionColours() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (String style : STYLES) {
            LowerThird.Skin s = skin(style);
            assertNotNull(style, s);
            assertFalse(style, s.key.isEmpty());
            keys.add(s.key);
        }
        // the mock-ups' eleven and the families the rest follow
        assertTrue(keys.toString(), keys.size() >= 11);
        assertEquals("classic", skin("CLUB").key);
        assertEquals("glass", skin("FROSTED").key);
        assertEquals("light", skin("FLOODLIGHT").key);
        LowerThird.Skin sky = skin("SKY_STACK"), ribbon = skin("SKY_RIBBON");
        assertTrue(sky.card);
        assertEquals(LowerThird.RIBBON, ribbon.shape);
        // the competition's colours, not a club's: the same whatever the clubs' kits are
        assertEquals(sky.tabTop, LowerThird.skin("SKY_STACK", CompBug.Kind.PL, "eng.1", "Northern Shield").tabTop);
        assertNotEquals(skin("TILES_V2").groundTop, LowerThird.skin("TILES_V2", CompBug.Kind.UCL, "uefa.champions", "Champions League").groundTop);
    }

    // ---- drawn ------------------------------------------------------------------------------------------------------------

    private static int opaque(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 3) for (int x = 0; x < b.getWidth(); x += 3) if ((b.getPixel(x, y) >>> 24) > 0xC0) n++;
        return n;
    }

    @Test public void everyKindDrawsInEveryLookAtItsSizeScaledWithTheScreen() {
        LowerThird lt = new LowerThird(app());
        Map<String, LowerThird.Alert> all = everyKind("Jordan Smith");
        for (String style : STYLES) {
            LowerThird.Skin s = skin(style);
            for (String kind : LowerThird.KINDS) {
                LowerThird.Note n = LowerThird.note(all.get(kind), match());
                LowerThird.Frames f = lt.render(n, s, 1920, 1080);
                String what = style + " " + kind;
                int[] size = LowerThird.size(s, n, 1920, 1080);
                assertEquals(what, size[0], f.width);
                // (a VAR decision's explanation: its panel's room under the bar too, and its step after the pages)
                boolean why = !n.why.isEmpty();
                if (why) assertTrue(what, f.height > size[1]);
                else assertEquals(what, size[1], f.height);
                assertEquals(what, f.width, f.base.getWidth());
                assertEquals(what, n.pages.size() + (why ? f.why.length : 0), f.pages.length);
                assertEquals(what, why ? n.pages.size() : -1, f.explainAt);
                assertTrue(what + ": its shapes", opaque(f.base) > 500);
                assertTrue(what + ": its words", opaque(f.pages[0]) > 20);
                // its tab and bar inside it; its corners' outside clear (it stands on its own)
                assertTrue(what, f.tab.left >= 0 && f.tab.right <= f.width && f.bar.right <= f.width);
                assertTrue(what, (f.base.getPixel(0, f.height - 1) >>> 24) < 0x80);
                assertEquals(what, kind.equals(LowerThird.VAR_CHECK), f.scanning);
            }
        }
        // about 600 px of bar at 1080p (31 % of the width); two thirds of that at 720p; never wider than the safe area on a narrow picture
        assertEquals(632, LowerThird.size(skin("CLASSIC"), new LowerThird.Note(), 1920, 1080)[0]);
        assertEquals(421, LowerThird.size(skin("CLASSIC"), new LowerThird.Note(), 1280, 720)[0]);
        assertTrue(LowerThird.size(skin("CLASSIC"), new LowerThird.Note(), 800, 1080)[0] <= 800 * 0.9f + 1);
    }

    // ---- a substitution in its board's own look -------------------------------------------------------------------------------

    private static int near(Bitmap b, int colour) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2) {
                int c = b.getPixel(x, y);
                if ((c >>> 24) < 0xC0) continue;
                int dr = ((c >> 16) & 0xFF) - ((colour >> 16) & 0xFF), dg = ((c >> 8) & 0xFF) - ((colour >> 8) & 0xFF), db = (c & 0xFF) - (colour & 0xFF);
                if (dr * dr + dg * dg + db * db < 30 * 30) n++;
            }
        }
        return n;
    }

    @Test public void aSubstitutionWearsItsBoardsOwnLook() {
        LowerThird lt = new LowerThird(app());
        Map<String, LowerThird.Alert> all = everyKind("Jordan Smith");
        LowerThird.Note sub = LowerThird.note(all.get(LowerThird.SUB), match());
        for (String style : new String[]{"SKY_STACK", "SKY_RIBBON", "TEAM_CAPSULE", "BROADCAST_BAR", "TILES_V2", "CLASSIC"}) {
            LowerThird.Skin board = skin(style);
            // its ground, corners and type the board's: the same look, not one of its own
            assertSame(style, board, LowerThird.skinFor(board, sub));
            // its chip in the tab's own colours, the one coming on in his kit as the bar's accent wears it, the one going
            // off in the board's muted ink: none of the generic green and red
            int[] c = LowerThird.subLook(board, sub);
            int tab = BoardColours.mix(board.tabTop, board.tabFoot, 0.5f);
            assertEquals(style, LowerThird.inkOn(tab), c[LowerThird.SL_CHIP]);
            assertTrue(style, BoardColours.contrast(c[LowerThird.SL_CHIP_INK], c[LowerThird.SL_CHIP]) >= 4.4);
            assertEquals(style, LowerThird.accent(sub.match.kit(1), board.groundMid()), c[LowerThird.SL_ON]);
            assertEquals(style, board.muted, c[LowerThird.SL_OFF]);
            for (int x : c) {
                assertNotEquals(style, LowerThird.GREEN, x);
                assertNotEquals(style, LowerThird.RED_C, x);
            }
            LowerThird.Frames f = lt.render(sub, board, 1920, 1080);
            assertEquals(style + ": no green of its own", 0, near(f.base, LowerThird.GREEN) + near(f.pages[0], LowerThird.GREEN));
        }
        // the boards' own definitions: Sky Stack's white card with its rounded corners, the capsule's round ends in its
        // competition's colour, the Broadcast Bar's charcoal in capitals
        LowerThird.Skin sky = skin("SKY_STACK"), cap = skin("TEAM_CAPSULE"), bar = skin("BROADCAST_BAR");
        assertTrue(sky.card);
        assertEquals(KitBoards.SKY_PANEL, sky.groundTop);
        assertEquals(12f, sky.radius, 0f);
        assertEquals(LowerThird.ROUND, cap.shape);
        assertEquals(KitBoards.pillColour(KitBoards.capColour(CompBug.Kind.PL, "eng.1", "Northern Shield")), cap.tabTop);
        assertEquals(KitBoards.CHARCOAL_TOP, bar.groundTop);
        assertTrue(bar.upper);
        // every other kind keeps its own colour on its chip
        assertEquals(LowerThird.GREEN, LowerThird.note(all.get(LowerThird.GOAL), match()).colour);
    }

    // ---- the VAR decision's explanation -------------------------------------------------------------------------------------

    static final String LONG_WHY = "Goal disallowed: in the build-up Riverside's no. 9 was beyond the last defender when the ball was"
            + " played through, and he then set up the scorer, so he was involved in the move and it can't count.";
    static final String SHORT_WHY = "Offside in the build-up: Riverside's no. 9 was beyond the last defender.";

    static LowerThird.Note decision(String why) {
        LowerThird.Alert a = alert("VAR", "Goal disallowed");
        a.title = "No goal";
        a.player = "Jordan Smith";
        a.pages = why == null ? new String[][]{{"No goal", "Goal disallowed"}} : new String[][]{{"No goal", "Goal disallowed"}, {"Why", why}};
        return LowerThird.note(a, match());
    }

    private static String joined(String[][] steps) {
        StringBuilder b = new StringBuilder();
        for (String[] step : steps) for (String line : step) b.append(b.length() == 0 ? "" : " ").append(line);
        return b.toString();
    }

    @Test public void aLongReasonIsWrappedWholeUnderTheBarNeverCut() {
        LowerThird lt = new LowerThird(app());
        for (String style : STYLES) {
            for (String why : new String[]{SHORT_WHY, LONG_WHY, LONG_WHY + " " + LONG_WHY}) {
                LowerThird.Note n = decision(why);
                assertEquals(why, n.why);
                // its first step as it always was: the decision's line in the strip, never the reason squeezed after it
                assertEquals("Goal disallowed", n.page(0).note);
                LowerThird.Frames f = lt.render(n, skin(style), 1920, 1080);
                String what = style + " " + LowerThird.words(why) + " words";
                assertEquals(what, 1, f.explainAt);
                // every word there, in order, none cut with an ellipsis
                assertEquals(what, why, joined(f.why));
                assertFalse(what, joined(f.why).contains("…"));
                // at most four lines a step at 600 px; a longer one in two steps (the panel then as tall as it needs)
                int lines = 0;
                for (String[] step : f.why) lines += step.length;
                assertTrue(what, f.why.length >= 1 && f.why.length <= 2);
                if (lines <= LowerThird.WHY_LINES) assertEquals(what, 1, f.why.length);
                else assertEquals(what, 2, f.why.length);
                // the panel opens down from the bar's foot past the strip's, inside its frames
                assertTrue(what, f.grow > 0f && f.panelFoot <= f.height && f.foot < f.panelFoot);
                assertNotNull(what, f.panel);
                assertTrue(what + ": the words", opaque(f.pages[f.explainAt]) > 20);
            }
        }
        // a short reason in one step of a line or two; the long in one step of at most four; twice as long in two steps
        LowerThird.Skin classic = skin("CLASSIC");
        assertEquals(1, lt.render(decision(SHORT_WHY), classic, 1920, 1080).why.length);
        assertEquals(1, lt.render(decision(LONG_WHY), classic, 1920, 1080).why.length);
        assertEquals(2, lt.render(decision(LONG_WHY + " " + LONG_WHY), classic, 1920, 1080).why.length);
    }

    @Test public void itStaysUpLongerTheLongerTheReasonCapped() {
        LowerThird lt = new LowerThird(app());
        LowerThird.Skin s = skin("TEAM_CAPSULE");
        long plain = LowerThird.showFor(1);
        // about a second for every four words, three seconds at least, ten at most
        assertEquals(0L, LowerThird.readMs(""));
        assertEquals(3_000L, LowerThird.readMs("Offside."));
        assertEquals(5_000L, LowerThird.readMs("one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen"
                + " seventeen eighteen nineteen twenty"));
        assertEquals(10_000L, LowerThird.readMs(LONG_WHY + " " + LONG_WHY));
        long prev = 0L;
        for (String why : new String[]{SHORT_WHY, LONG_WHY, LONG_WHY + " " + LONG_WHY}) {
            LowerThird.Frames f = lt.render(decision(why), s, 1920, 1080);
            long up = LowerThird.showFor(f);
            assertEquals(why, plain + LowerThird.readMs(why), up);
            assertTrue(why, up >= plain + LowerThird.READ_MIN_MS && up <= plain + LowerThird.READ_MAX_MS);
            assertTrue(why, up >= prev);
            prev = up;
            // its first step held as usual, then the strip opening (EXPAND_MS) into each step: they add up to the reading time
            assertEquals(LowerThird.HOLD_MS, LowerThird.pageMs(f, 0));
            long steps = 0;
            for (int i = f.explainAt; i < f.pageCount(); i++) {
                assertEquals(LowerThird.EXPAND_MS, LowerThird.turnMs(f, i));
                assertTrue(LowerThird.pageMs(f, i) >= 1_000L);
                steps += LowerThird.turnMs(f, i) + LowerThird.pageMs(f, i);
            }
            assertEquals(why, LowerThird.readMs(why), steps);
        }
        assertTrue(LowerThird.showFor(lt.render(decision(LONG_WHY), s, 1920, 1080)) > LowerThird.showFor(lt.render(decision(SHORT_WHY), s, 1920, 1080)));
    }

    @Test public void noReasonIsAsBefore() {
        LowerThird lt = new LowerThird(app());
        for (String style : STYLES) {
            LowerThird.Note n = decision(null);
            assertEquals("", n.why);
            assertEquals("Goal disallowed", n.page(0).note);
            LowerThird.Frames f = lt.render(n, skin(style), 1920, 1080);
            assertEquals(style, -1, f.explainAt);
            assertNull(style, f.panel);
            assertEquals(style, 1, f.pageCount());
            assertEquals(style, LowerThird.size(skin(style), n, 1920, 1080)[1], f.height);
            assertEquals(style, LowerThird.showFor(1), LowerThird.showFor(f));
            assertEquals(style, LowerThird.HOLD_MS, LowerThird.pageMs(f, 0));
        }
    }

    @Test public void theStripOpensIntoThePanelWithTheBarsWordsKept() {
        LowerThird lt = new LowerThird(app());
        LowerThird.Frames f = lt.render(decision(LONG_WHY), skin("SKY_STACK"), 1920, 1080);
        float[] st = LowerThird.stage(1f, -1f, false, new float[4]);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        // (a point in the panel past where the strip ended)
        int x = f.width / 2, y = Math.round(f.panelFoot - f.grow / 2f);
        // its first step: nothing yet where the panel opens to; the panel open: its ground there; half way: opening
        Bitmap first = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888);
        LowerThird.draw(new android.graphics.Canvas(first), f, null, 0, 1f, st, 0f, p, 0L);
        Bitmap open = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888);
        LowerThird.draw(new android.graphics.Canvas(open), f, null, 1, 1f, st, 0f, p, 0L);
        assertTrue((first.getPixel(x, y) >>> 24) < 0x20);
        assertTrue((open.getPixel(x, y) >>> 24) > 0xC0);
        // the bar's words the same on both steps (kept, not faded across)
        int bx = Math.round(f.bar.left + f.bar.width() * 0.4f), by = Math.round(f.foot) - 30;
        assertEquals(first.getPixel(bx, by), open.getPixel(bx, by));
        Bitmap half = Bitmap.createBitmap(f.width, f.height, Bitmap.Config.ARGB_8888);
        LowerThird.draw(new android.graphics.Canvas(half), f, null, 1, 0.5f, st, 0f, p, 0L);
        assertTrue(opaque(half) > opaque(first) && opaque(half) < opaque(open));
    }

    // ---- motion ------------------------------------------------------------------------------------------------------------

    @Test public void itComesInStagedHoldsAndGoesAndTheLighterTiersOnlyFade() {
        float[] st = new float[4];
        LowerThird.stage(0f, -1f, false, st);
        assertEquals(0f, st[LowerThird.S_TAB], 0f);
        assertEquals(0f, st[LowerThird.S_BAR], 0f);
        assertEquals(0f, st[LowerThird.S_WORDS], 0f);
        // the tab first (by 110 ms), the bar opening (60-220 ms), the words and the photo rising last (150-300 ms)
        LowerThird.stage(110f / LowerThird.IN_MS, -1f, false, st);
        assertEquals(1f, st[LowerThird.S_TAB], 1e-4f);
        assertTrue(st[LowerThird.S_BAR] > 0f && st[LowerThird.S_BAR] < 1f);
        assertEquals(0f, st[LowerThird.S_WORDS], 0f);
        assertTrue(st[LowerThird.S_RISE] > 0f);
        LowerThird.stage(1f, -1f, false, st);
        assertEquals(1f, st[LowerThird.S_BAR], 0f);
        assertEquals(1f, st[LowerThird.S_WORDS], 0f);
        assertEquals(0f, st[LowerThird.S_RISE], 0f);
        // going: the words first, the bar, the tab last
        LowerThird.stage(-1f, 130f / LowerThird.OUT_MS, false, st);
        assertEquals(0f, st[LowerThird.S_WORDS], 0f);
        assertTrue(st[LowerThird.S_BAR] > 0f);
        assertEquals(1f, st[LowerThird.S_TAB], 0f);
        LowerThird.stage(-1f, 1f, false, st);
        assertEquals(0f, st[LowerThird.S_TAB], 0f);
        // lighter motion: all there, the view's own fade alone
        LowerThird.stage(0.2f, -1f, true, st);
        assertEquals(1f, st[LowerThird.S_BAR], 0f);
        assertEquals(1f, st[LowerThird.S_WORDS], 0f);
        assertEquals(0f, st[LowerThird.S_RISE], 0f);
        // about 0.3 s in, about 6 s held, 0.25 s out; pages longer
        assertEquals(300L, LowerThird.IN_MS);
        assertEquals(250L, LowerThird.OUT_MS);
        assertEquals(300L + 6_000L + 250L, LowerThird.showFor(1));
        assertTrue(LowerThird.showFor(2) > LowerThird.showFor(1));
    }

    @Test public void anotherGameNotInTheBoardsListIsSaidAsItsAlertSaysItNeverAsTheBoardsGame() {
        LowerThird.Match own = new LowerThird.Match();
        own.homeName = "Whitebrook";
        own.awayName = "Riverside";
        own.home = 1;
        own.away = 0;
        LowerThird.Alert a = new LowerThird.Alert();
        a.chip = "HALF TIME";
        a.title = "Eastvale 2 - 1 Northgate";
        a.line = "Half time";
        LowerThird.Note n = LowerThird.note(a, own);
        assertTrue(n.other);
        assertEquals("Eastvale", n.match.homeName);
        assertEquals("Northgate", n.match.awayName);
        assertEquals(2, n.scoreHome);
        assertEquals(1, n.scoreAway);
        BroadcastPop.Spec s = BroadcastPop.of(n);
        assertEquals("Eastvale", s.title);
        assertEquals("Northgate", s.title2);
        assertEquals("2-1", s.centre);
        // the board's own game left as it was
        assertEquals("Whitebrook", own.homeName);
        assertNull(LowerThird.fromTitle("Half time"));
        assertEquals("Crystal Lake", LowerThird.fromTitle("Crystal Lake 1–0 Sunbury").homeName);
    }
}
