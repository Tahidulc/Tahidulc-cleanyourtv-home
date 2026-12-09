package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The kit boards' rules (Tiles V2, Stacked card, Broadcast Bar, Team Capsule, Sky Stack, Sky Ribbon): pure, so the launcher's tests run them too. */
public class KitBoardsTest {
    private static final CompBug.Kind[] NEW = {CompBug.Kind.TILES_V2, CompBug.Kind.STACK_CARD, CompBug.Kind.BROADCAST_BAR,
            CompBug.Kind.TEAM_CAPSULE, CompBug.Kind.SKY_STACK, CompBug.Kind.SKY_RIBBON};

    @Test public void theyAreLabLooksAfterTilesWithTilesData() {
        int tiles = CompBug.Kind.TILES.ordinal();
        for (int i = 0; i < NEW.length; i++) {
            CompBug.Kind k = NEW[i];
            assertEquals(tiles + 1 + i, k.ordinal());
            assertTrue(k.name(), k.lab());
            assertTrue(k.name(), k.kitted());
            assertTrue(k.name(), KitBoards.is(k));
            assertFalse(k.name(), k.rolls());
            // the boards' pickers and sync name them by the kind's own name (TV and phone alike)
            assertEquals(k.name(), BroadcastData.lookName(k));
            assertSame(k, BroadcastData.kindOf(k.name()));
            // they draw the minutes added by their own clocks
            assertTrue(AddedTime.drawsOwn(k));
        }
        assertTrue(CompBug.Kind.TILES.kitted());
        assertFalse(KitBoards.is(CompBug.Kind.TILES));
        assertFalse(CompBug.Kind.LED.kitted());
        assertFalse(AddedTime.drawsOwn(CompBug.Kind.LED));
        assertFalse(AddedTime.drawsOwn(null));
        assertEquals("Tiles V2", CompBug.Kind.TILES_V2.label);
        assertEquals("Broadcast Bar", CompBug.Kind.BROADCAST_BAR.label);
        assertEquals("Team Capsule", CompBug.Kind.TEAM_CAPSULE.label);
        assertEquals("Sky Stack", CompBug.Kind.SKY_STACK.label);
        assertEquals("Sky Ribbon", CompBug.Kind.SKY_RIBBON.label);
        // only the two light ones are the Sky boards
        for (CompBug.Kind k : CompBug.Kind.values()) {
            assertEquals(k.name(), k == CompBug.Kind.SKY_STACK || k == CompBug.Kind.SKY_RIBBON, KitBoards.sky(k));
        }
        assertFalse(KitBoards.sky(null));
        // By competition never picks one
        for (CompBug.Kind k : NEW) assertNull(TilesBoard.compOf(k, ""));
    }

    @Test public void theirHeightsKeepRoomForTheirClocks() {
        assertEquals(1.5f, CompBug.tall(CompBug.Kind.TILES_V2), 1e-4f);
        assertEquals(2.4f, CompBug.tall(CompBug.Kind.STACK_CARD), 1e-4f);
        assertEquals(1.3f, CompBug.tall(CompBug.Kind.BROADCAST_BAR), 1e-4f);
        assertEquals(2.0f, CompBug.tall(CompBug.Kind.TEAM_CAPSULE), 1e-4f);
        // the Sky boards are the card's and the bar's shapes: as tall, the band along the same rows
        assertEquals(CompBug.tall(CompBug.Kind.STACK_CARD), CompBug.tall(CompBug.Kind.SKY_STACK), 0f);
        assertEquals(CompBug.tall(CompBug.Kind.BROADCAST_BAR), CompBug.tall(CompBug.Kind.SKY_RIBBON), 0f);
        assertArrayEquals(new float[]{0, 60}, CompBug.bar(CompBug.Kind.SKY_RIBBON, 78), 1e-3f);
        assertArrayEquals(new float[]{0, 144}, CompBug.bar(CompBug.Kind.SKY_STACK, 144), 1e-3f);
        // the goal's band and VAR's scan run along the bar's own row, never the pill or tab under it
        assertArrayEquals(new float[]{0, 60}, CompBug.bar(CompBug.Kind.TILES_V2, 90), 1e-3f);
        assertArrayEquals(new float[]{0, 60}, CompBug.bar(CompBug.Kind.BROADCAST_BAR, 78), 1e-3f);
        assertArrayEquals(new float[]{0, 144}, CompBug.bar(CompBug.Kind.STACK_CARD, 144), 1e-3f);
        // the capsule is 1.6 rows high: the band runs along the capsule, never the clock pill under it
        assertArrayEquals(new float[]{0, 80}, CompBug.bar(CompBug.Kind.TEAM_CAPSULE, 100), 1e-3f);
    }

    @Test public void theCompetitionsColourIsThePremierLeaguesPurpleByDefault() {
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(CompBug.Kind.PL, null));
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(null, "English Premier League"));
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(null, ""));
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.LALIGA), KitBoards.compColour(CompBug.Kind.LALIGA, null));
        int[] s = KitBoards.strip(CompBug.Kind.PL, null);
        assertEquals(4, s.length);
        for (int c : s) assertEquals(0xFF, c >>> 24);
        assertEquals(TextInk.WHITE, s[1]);
    }

    @Test public void theClockIsAsWideWhateverItSays() {
        for (String c : new String[]{"01:30", "12:07", "88:59", "HT", "FT", "", "9:05"}) assertEquals(c, "88:88", KitBoards.sample(c));
        assertEquals("105:12", KitBoards.sample("105:12"));
        CompBug.Data d = new CompBug.Data();
        d.score = "1–1 (4–3)";
        d.clock = "FT";
        assertArrayEquals(new String[]{"4", "3"}, KitBoards.pens(d.score));
        assertEquals("PEN 4–3", KitBoards.clockText(d));
        d.score = "10–11";
        assertNull(KitBoards.pens(d.score));
        assertEquals("FT", KitBoards.clockText(d));
        assertArrayEquals(new String[]{"10", "11"}, CompBug.scores(d.score));
        assertNull(KitBoards.pens("19:45"));
        assertNull(KitBoards.pens(null));
    }

    @Test public void fullTimeFollowsTheirLook() {
        String[] ids = new String[NEW.length];
        for (int i = 0; i < NEW.length; i++) {
            FullTimeSkin.Skin s = FullTimeSkin.of(NEW[i].name(), CompBug.Kind.PL);
            assertTrue(s.kits && s.mark);
            ids[i] = s.id;
        }
        assertArrayEquals(new String[]{"tiles-v2", "stack-card", "broadcast-bar", "team-capsule", "sky-stack", "sky-ribbon"}, ids);
        // the Sky boards' page keeps their own blue (white reading on it) whatever the competition, their corners and entrances
        // the card's and the bar's
        for (CompBug.Kind game : new CompBug.Kind[]{CompBug.Kind.PL, CompBug.Kind.LALIGA, CompBug.Kind.UCL, null}) {
            FullTimeSkin.Skin stack = FullTimeSkin.of("SKY_STACK", game), ribbon = FullTimeSkin.of("SKY_RIBBON", game);
            for (FullTimeSkin.Skin s : new FullTimeSkin.Skin[]{stack, ribbon}) {
                assertEquals(KitBoards.SKY_ROYAL, s.head);
                assertEquals(KitBoards.SKY_ELECTRIC, s.panelTop);
                assertEquals(KitBoards.SKY_ROYAL, s.panelFoot);
                assertTrue(BoardColours.contrast(0xFFFFFFFF, s.panelTop) >= TextInk.MIN);
            }
            assertEquals(FullTimeSkin.of("STACK_CARD", game).radius, stack.radius);
            assertEquals(FullTimeSkin.of("STACK_CARD", game).enter, stack.enter);
            assertEquals(FullTimeSkin.of("BROADCAST_BAR", game).radius, ribbon.radius);
            assertEquals(FullTimeSkin.of("BROADCAST_BAR", game).enter, ribbon.enter);
        }
        // and Tiles keeps its own
        assertEquals("tiles", FullTimeSkin.of("TILES", CompBug.Kind.PL).id);
    }

    @Test public void theSkyBoardsHaveTheirOwnLightPalette() {
        assertEquals(0xFF0033A0, KitBoards.SKY_ROYAL);
        assertEquals(0xFF0052CC, KitBoards.SKY_ELECTRIC);
        assertEquals(0xFFFFFFFF, KitBoards.SKY_PANEL);
        assertEquals(0xFF121316, KitBoards.OBSIDIAN);
        assertEquals(0xFFEAECEF, KitBoards.SKY_WELL_TOP);
        assertEquals(0xFFE2E4E9, KitBoards.SKY_WELL_FOOT);
        // white reads on the blue, obsidian on the white and in the wells
        assertTrue(BoardColours.contrast(0xFFFFFFFF, KitBoards.SKY_ELECTRIC) >= TextInk.MIN);
        assertTrue(BoardColours.contrast(KitBoards.OBSIDIAN, KitBoards.SKY_WELL_FOOT) >= 7.0);
        // their pop-outs: their own white, obsidian ink, a quieter grey that still reads, a royal-blue chip, whatever the game
        for (CompBug.Kind board : new CompBug.Kind[]{CompBug.Kind.SKY_STACK, CompBug.Kind.SKY_RIBBON}) {
            for (CompBug.Kind game : new CompBug.Kind[]{CompBug.Kind.PL, CompBug.Kind.LALIGA, null}) {
                int[] s = KitBoards.strip(board, game, null);
                assertArrayEquals(new int[]{KitBoards.SKY_PANEL, KitBoards.OBSIDIAN, KitBoards.SKY_DIM, KitBoards.SKY_ROYAL}, s);
                assertTrue(BoardColours.contrast(s[2], s[0]) >= TextInk.MIN);
            }
        }
        // the other kit boards' pop-outs stay their competition's colour
        assertArrayEquals(KitBoards.strip(CompBug.Kind.LALIGA, null), KitBoards.strip(CompBug.Kind.STACK_CARD, CompBug.Kind.LALIGA, null));
        assertArrayEquals(KitBoards.strip(CompBug.Kind.PL, null), KitBoards.strip(CompBug.Kind.BROADCAST_BAR, CompBug.Kind.PL, null));
    }

    @Test public void theCapsulesEmblemStandsBetweenTheFiguresNeverOnThem() {
        float u = 100f, size = u * 0.66f, room = u * KitBoards.CAP_CENTRE - u * 0.2f;
        // one figure a side (a nought about 0.56 of the size wide), two a side ("10", "11") and wider still
        for (float perSize : new float[]{0.56f, 0.62f, 1.12f, 1.3f}) {
            float num = size * perSize;
            float[] at = KitBoards.capScore(size, num, room);
            float scaled = num * at[0] / size, inner = at[1] - scaled / 2f, outer = at[1] + scaled / 2f;
            // the emblem's box is as high as the figures (about their capitals), the room either side of it kept
            assertEquals(at[0] * KitBoards.CAP_EMBLEM_H, at[3], 1e-3f);
            assertTrue(perSize + ": clear of the emblem", inner - at[2] / 2f >= at[0] * KitBoards.CAP_EMBLEM_GAP - 1e-3f);
            // the whole score fits the centre as it is (set smaller for two figures, never wider)
            assertTrue(perSize + ": fits " + outer * 2f + " in " + room, outer * 2f <= room + 1e-3f);
            assertTrue(at[0] <= size && at[0] >= size * 0.5f);
        }
        // the emblem stands about 80 % of the figures' height or more (their capitals are about 0.7 of their size)
        assertTrue(KitBoards.CAP_EMBLEM_H >= 0.7f * 0.8f);
        // the EFL Cup's emblem is its whole logo (no clean icon of its own); the others their white icon
        assertTrue(KitBoards.wholeLogo("eng.league_cup", "Carabao Cup"));
        assertTrue(KitBoards.wholeLogo("", "Carabao Cup"));
        assertTrue(KitBoards.wholeLogo("", "FIFA Club World Cup"));
        assertFalse(KitBoards.wholeLogo("eng.1", "Premier League"));
        assertFalse(KitBoards.wholeLogo("uefa.champions", "UEFA Champions League"));
        // one figure a side keeps its full size
        assertEquals(size, KitBoards.capScore(size, size * 0.56f, room)[0], 1e-4f);
        // two a side are set smaller to fit
        assertTrue(KitBoards.capScore(size, size * 1.12f, room)[0] < size);
    }

    @Test public void theCapsulesCentreHasEachCompetitionsOwnColour() {
        assertEquals(0xFF37003C, KitBoards.capColour(CompBug.Kind.PL, "eng.1", "Premier League"));
        String[][] comps = {{"uefa.champions", "UEFA Champions League"}, {"uefa.europa", "UEFA Europa League"}, {"eng.fa", "FA Cup"},
                {"eng.league_cup", "Carabao Cup"}, {"", "FIFA Club World Cup"}};
        int[] want = {0xFF0A1A4F, 0xFF1F2024, 0xFF8C1027, 0xFF0B7A3E, 0xFF1E44B0};
        for (int i = 0; i < comps.length; i++) {
            int got = KitBoards.capColour(CompBug.forGame(comps[i][0], comps[i][1]), comps[i][0], comps[i][1]);
            assertEquals(comps[i][1], want[i], got);
            // white reads on every centre
            assertTrue(comps[i][1], BoardColours.contrast(0xFFFFFFFF, got) >= TextInk.MIN);
        }
        // the Europa League's centre is its dark charcoal: the other kit boards keep the competition's own colour
        assertTrue(KitBoards.capColour(CompBug.Kind.UEL, "uefa.europa", "UEFA Europa League")
                != KitBoards.compColour(CompBug.Kind.UEL, "UEFA Europa League"));
        // any other competition: its colour as the other kit boards have it
        assertEquals(KitBoards.compColour(CompBug.Kind.LALIGA, "LaLiga"), KitBoards.capColour(CompBug.Kind.LALIGA, "esp.1", "LaLiga"));
    }

    @Test public void theCapsulesClockPillIsTheCompetitionsColourDeepened() {
        int pill = KitBoards.pillColour(KitBoards.PL_PURPLE);
        // the PL's purple (#38003C) to about #220026
        assertEquals(0xFF, pill >>> 24);
        assertTrue(Math.abs(((pill >> 16) & 0xFF) - 0x22) <= 2);
        assertTrue((pill >> 8 & 0xFF) <= 2);
        assertTrue(Math.abs((pill & 0xFF) - 0x26) <= 2);
    }

    @Test public void skyBoardsTakeTheCompetitionsColourButThePremierLeagueKeepsSkyBlue() {
        assertArrayEquals(new int[]{KitBoards.SKY_TOP, KitBoards.SKY_FOOT}, KitBoards.skyShades(KitBoards.SKY_PREMIER));
        int[] green = KitBoards.skyShades(0xFF0B7A3E);
        assertTrue(BoardColours.luminance(green[0]) > BoardColours.luminance(0xFF0B7A3E));
        assertTrue(BoardColours.luminance(green[1]) < BoardColours.luminance(0xFF0B7A3E));
        assertEquals(0xFF000000, green[0] & 0xFF000000);
    }

    @Test public void skyBoardsEuropaOrangeConferenceGreenPremierLeagueSkyBlue() {
        assertEquals(0xFFE8650F, KitBoards.skyColour(null, "uefa.europa", "UEFA Europa League"));
        assertEquals(0xFF16A34A, KitBoards.skyColour(null, "uefa.europa.conf", "UEFA Conference League"));
        assertEquals(KitBoards.SKY_PREMIER, KitBoards.skyColour(null, "eng.1", "Premier League"));
        assertEquals(0xFF0B7A3E, KitBoards.skyColour(null, "eng.league_cup", "Carabao Cup"));
        // Team Capsule keeps the Europa League's charcoal
        assertEquals(0xFF1F2024, KitBoards.capColour(null, "uefa.europa", "UEFA Europa League"));
    }

    @Test public void skyRibbonInTheChampionsLeagueIsTheBroadcastBarsColour() {
        int bar = KitBoards.compColour(CompBug.Kind.UCL, "UEFA Champions League");
        assertEquals(0xFF132A86, bar);
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.UCL), bar);
        // by its slug, by the competition the board was told, or by its name alone
        assertEquals(bar, KitBoards.ribbonColour(null, "uefa.champions", "UEFA Champions League"));
        assertEquals(bar, KitBoards.ribbonColour(CompBug.Kind.UCL, "", ""));
        assertEquals(bar, KitBoards.ribbonColour(null, "", "UEFA Champions League"));
        // never Team Capsule's navy, which Sky Stack keeps for it
        assertEquals(0xFF0A1A4F, KitBoards.capColour(null, "uefa.champions", "UEFA Champions League"));
        assertEquals(0xFF0A1A4F, KitBoards.skyColour(null, "uefa.champions", "UEFA Champions League"));
        assertTrue(KitBoards.ribbonColour(null, "uefa.champions", "") != KitBoards.skyColour(null, "uefa.champions", ""));
        // its endcaps shaded as the Broadcast Bar shades its own: a touch lighter at the top, a touch deeper at the foot
        int[] shades = KitBoards.ribbonShades(bar, null, "uefa.champions", "UEFA Champions League");
        assertArrayEquals(new int[]{CompBug.lighter(bar, 0.07f), CompBug.darker(bar, 0.08f)}, shades);
        // every other competition as before: the Sky blue for the Premier League, the Europa League's orange
        assertEquals(KitBoards.SKY_PREMIER, KitBoards.ribbonColour(null, "eng.1", "Premier League"));
        assertEquals(0xFFE8650F, KitBoards.ribbonColour(null, "uefa.europa", "UEFA Europa League"));
        assertArrayEquals(KitBoards.skyShades(KitBoards.SKY_PREMIER),
                KitBoards.ribbonShades(KitBoards.SKY_PREMIER, null, "eng.1", "Premier League"));
    }
}
