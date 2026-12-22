package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which match the menus' Preview card shows (PosterPreviews), the same on Homefield TV and the phone: the look chosen
 * whenever any picture for it exists (the family: "The preview card isn't showing the sofa look even though I've
 * selected that I wanted to see it"). Made-up manifests and matches throughout.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PosterPreviewsTest {
    private static final String BASE = "https://art.example.org/v2/posters_manifest.json";
    private static final String SOFA = PosterLooks.name(PosterTheme.EDITORIAL_CHESTERFIELD),
            GRUNGE = PosterLooks.name(PosterTheme.SPLIT_GRUNGE_PROFILE);
    /** 26 December 2026, 15:00 GMT. */
    private static final long NOW = 1_798_297_200_000L;
    private static final long DAY = 24 * 3_600_000L;

    private static String sofa(String file) {
        return "\"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"" + file + "\", \"people\": true, \"w\": 1022, \"h\": 1728}";
    }

    private static String grunge(String file) {
        return "\"SPLIT_GRUNGE_PROFILE\": {\"tvUrl\": \"" + file + "\", \"people\": true}";
    }

    /** The household's pack as it is laid out: pairs of sides whatever the date, the sofa for three of them. */
    private static final String PAIRS = "{\"version\": 2, \"pairs\": {"
            + "\"football:86-83\": {\"homeName\": \"Rovers\", \"awayName\": \"Athletic\", \"themes\": {" + sofa("sofa_rov_ath.webp") + "}},"
            + "\"football:382-132\": {\"homeName\": \"Harbour City\", \"awayName\": \"Old Town\", \"themes\": {" + sofa("sofa_har_old.webp") + "}},"
            + "\"football:110-103\": {\"homeName\": \"Northgate\", \"awayName\": \"Southbank\", \"themes\": {" + sofa("sofa_nor_sou.webp") + "}},"
            + "\"football:359-360\": {\"homeName\": \"Mill Lane\", \"awayName\": \"United Park\", \"themes\": {" + grunge("grunge_mil_uni.webp") + "}},"
            + "\"basketball:5-6\": {\"homeName\": \"Hoops\", \"awayName\": \"Nets\", \"themes\": {" + sofa("sofa_hoops.webp") + "}},"
            + "\"football:7-8\": {\"themes\": {" + sofa("sofa_unnamed.webp") + "}}"
            + "}}";

    /** A service's list: fixtures by id with their start, one of another sport, one with no players in its picture. */
    private static String fixtures() {
        return "{\"fixtures\": {"
                + "\"f-next\": {\"league\": \"eng.1\", \"kickoff\": \"2026-12-28T15:00:00Z\","
                + "  \"home\": {\"id\": \"11\", \"name\": \"Westfield\", \"abbr\": \"WES\"}, \"away\": {\"id\": \"12\", \"name\": \"Eastfield\", \"abbr\": \"EAS\"},"
                + "  \"venue\": {\"name\": \"Field Road\", \"city\": \"Westfield\"},"
                + "  \"resolvedHomeKit\": {\"primaryHex\": \"#112233\", \"secondaryHex\": \"#FFFFFF\", \"kitId\": \"home\"},"
                + "  \"resolvedAwayKit\": {\"primaryHex\": \"#AA0000\", \"secondaryHex\": \"#000000\", \"kitId\": \"away\"},"
                + "  \"themes\": {" + sofa("f-next.webp") + "}},"
                + "\"f-soon\": {\"league\": \"esp.1\", \"kickoff\": \"2026-12-27T20:00:00+01:00\","
                + "  \"home\": {\"id\": \"21\", \"name\": \"Riverside\"}, \"away\": {\"id\": \"22\", \"name\": \"Hillside\"},"
                + "  \"themes\": {" + sofa("f-soon.webp") + "}},"
                + "\"f-played\": {\"kickoff\": \"2026-12-20T15:00:00Z\","
                + "  \"home\": {\"id\": \"31\", \"name\": \"Lakeside\"}, \"away\": {\"id\": \"32\", \"name\": \"Seaside\"},"
                + "  \"themes\": {" + sofa("f-played.webp") + "}},"
                + "\"f-long-ago\": {\"kickoff\": \"2026-11-01T15:00:00Z\","
                + "  \"home\": {\"id\": \"41\", \"name\": \"Oldham Road\"}, \"away\": {\"id\": \"42\", \"name\": \"Newham Road\"},"
                + "  \"themes\": {" + sofa("f-long-ago.webp") + "}},"
                + "\"f-undated\": {\"home\": {\"id\": \"51\", \"name\": \"Anytime\"}, \"away\": {\"id\": \"52\", \"name\": \"Whenever\"},"
                + "  \"themes\": {" + sofa("f-undated.webp") + "}},"
                + "\"f-hoops\": {\"sport\": \"basketball\", \"kickoff\": \"2026-12-27T15:00:00Z\","
                + "  \"home\": {\"id\": \"61\", \"name\": \"Hoops\"}, \"away\": {\"id\": \"62\", \"name\": \"Nets\"},"
                + "  \"themes\": {" + sofa("f-hoops.webp") + "}},"
                + "\"f-no-people\": {\"kickoff\": \"2026-12-27T12:00:00Z\","
                + "  \"home\": {\"id\": \"71\", \"name\": \"Backdrop\"}, \"away\": {\"id\": \"72\", \"name\": \"Only\"},"
                + "  \"themes\": {\"EDITORIAL_CHESTERFIELD\": {\"tvUrl\": \"plate.webp\"}}}"
                + "}, \"pairs\": {"
                + "\"football:110-103\": {\"homeName\": \"Northgate\", \"awayName\": \"Southbank\", \"themes\": {" + sofa("sofa_nor_sou.webp") + "}}"
                + "}}";
    }

    private static PosterPreviews.Match match(String id, String home, String away) {
        return new PosterPreviews.Match(id, home, away);
    }

    private static List<String> kinds(List<PosterPreviews.Try> plan) {
        List<String> out = new ArrayList<>();
        for (PosterPreviews.Try e : plan) {
            String what = e.kind == PosterPreviews.Try.PICKED ? "picked" : e.kind == PosterPreviews.Try.OTHER ? "other" + e.index
                    : e.fixture != null ? e.fixture.id : e.pair.key;
            out.add(what + (e.art ? "*" : ""));
        }
        return out;
    }

    @Test public void theSofaIsShownWithAnExampleWhenTheMatchPickedHasNoPictureOfIt() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        // the match on the channel has no sofa picture: the three sofas of the pack come first, by their keys, the match last
        List<PosterPreviews.Try> plan = PosterPreviews.plan(SOFA, match("900", "1", "2"), new ArrayList<>(), m, NOW);
        assertEquals(Arrays.asList("football:110-103*", "football:382-132*", "football:86-83*", "picked"), kinds(plan));
        assertTrue(plan.get(0).example());
        assertArrayEquals(new String[]{"Northgate", "Southbank"}, PosterPreviews.names(plan.get(0)));
        // the one of another sport, and the one with no names to show, are never examples
        for (PosterPreviews.Try e : PosterPreviews.examples(m, PosterTheme.EDITORIAL_CHESTERFIELD, NOW)) {
            assertTrue(e.pair.key.startsWith("football:"));
            assertFalse(e.pair.homeName.isEmpty());
        }
    }

    @Test public void theMatchPickedShowsItsOwnPictureAndNothingElseIsTried() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        List<PosterPreviews.Try> plan = PosterPreviews.plan(SOFA, match("900", "382", "132"), Arrays.asList(match("901", "86", "83")), m, NOW);
        assertEquals(Arrays.asList("picked*"), kinds(plan));
        assertFalse(PosterPreviews.wantsOthers(SOFA, match("900", "382", "132"), m));
        assertTrue(PosterPreviews.wantsOthers(SOFA, match("900", "1", "2"), m));
        assertTrue(PosterPreviews.wantsOthers(SOFA, null, m));
    }

    @Test public void anotherOfTheDaysMatchesWithThePictureComesBeforeAnExample() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        List<PosterPreviews.Match> day = Arrays.asList(match("900", "1", "2"), match("901", "3", "4"), match("902", "86", "83"),
                match("902", "86", "83"), match("", "110", "103"));
        List<PosterPreviews.Try> plan = PosterPreviews.plan(SOFA, match("900", "1", "2"), day, m, NOW);
        // the day's match with the sofa (its place in the list handed in), then examples up to MOST_ART in all, the match last
        assertEquals(Arrays.asList("other2*", "football:110-103*", "football:382-132*", "picked"), kinds(plan));
        assertEquals(PosterPreviews.MOST_ART + 1, plan.size());
    }

    @Test public void aLookDrawnFromPhotosTriesTheMatchPickedFirstThenThePictures() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        List<PosterPreviews.Try> plan = PosterPreviews.plan(GRUNGE, match("900", "1", "2"), new ArrayList<>(), m, NOW);
        // its photos may make it; if they fall to another look, the pack's own picture of it shows it
        assertEquals(Arrays.asList("picked", "football:359-360*"), kinds(plan));
        // a look with no picture anywhere: the match as it would come, as before
        String glow = PosterLooks.name(PosterTheme.MATCHDAY_GLOW_SPLIT);
        assertEquals(Arrays.asList("picked"), kinds(PosterPreviews.plan(glow, match("900", "1", "2"), new ArrayList<>(), m, NOW)));
    }

    @Test public void theFixturePosterAutoAndTheClassicCardShowTheMatchPickedAsItWouldCome() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        for (String look : new String[]{FixturePosters.POSTER, PosterLooks.AUTO, FixturePosters.CLASSIC, "", null, "not a look"}) {
            assertEquals(look, Arrays.asList("picked"), kinds(PosterPreviews.plan(look, match("900", "1", "2"), new ArrayList<>(), m, NOW)));
            assertTrue(look, PosterPreviews.plan(look, null, new ArrayList<>(), m, NOW).isEmpty());
            assertFalse(look, PosterPreviews.wantsOthers(look, match("900", "1", "2"), m));
        }
    }

    @Test public void withNoFootballAtAllAnExampleStillShowsTheLook() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        assertEquals(Arrays.asList("football:110-103*", "football:382-132*", "football:86-83*"),
                kinds(PosterPreviews.plan(SOFA, null, null, m, NOW)));
        // and with no artwork there is nothing to show: the host says no match was found
        assertTrue(PosterPreviews.plan(SOFA, null, null, new PosterArt.Manifest(), NOW).isEmpty());
        assertTrue(PosterPreviews.plan(SOFA, null, null, null, NOW).isEmpty());
        // the sofa is never drawn from photos: with no picture of it the match picked comes as it would (the next look)
        assertEquals(Arrays.asList("picked"), kinds(PosterPreviews.plan(SOFA, match("900", "1", "2"), null, null, NOW)));
    }

    @Test public void examplesComeSoonestFirstThenThePlayedThenTheUndated() {
        PosterArt.Manifest m = PosterArt.parse(fixtures(), BASE);
        List<String> order = kinds(PosterPreviews.examples(m, PosterTheme.EDITORIAL_CHESTERFIELD, NOW));
        // still to play, the soonest first; then played, the latest first; then no date, then a pair of sides
        assertEquals(Arrays.asList("f-soon*", "f-next*", "f-played*", "f-long-ago*", "f-undated*", "football:110-103*"), order);
        // a day on, the soonest has been played: it leads the played ones
        assertEquals(Arrays.asList("f-next*", "f-soon*", "f-played*", "f-long-ago*", "f-undated*", "football:110-103*"),
                kinds(PosterPreviews.examples(m, PosterTheme.EDITORIAL_CHESTERFIELD, NOW + 2 * DAY - 3_600_000L)));
        // a look with no picture: none
        assertTrue(PosterPreviews.examples(m, PosterTheme.SPLIT_GRUNGE_PROFILE, NOW).isEmpty());
        assertTrue(PosterPreviews.examples(null, PosterTheme.EDITORIAL_CHESTERFIELD, NOW).isEmpty());
        // a fixture that is the match picked is not tried twice
        assertEquals(Arrays.asList("picked*"), kinds(PosterPreviews.plan(SOFA, match("f-soon", "21", "22"), null, m, NOW)));
    }

    @Test public void anExamplesPosterIsMadeFromItsOwnEntry() {
        PosterArt.Manifest m = PosterArt.parse(fixtures(), BASE);
        List<PosterPreviews.Try> ex = PosterPreviews.examples(m, PosterTheme.EDITORIAL_CHESTERFIELD, NOW);
        FixturePosters.Inputs in = PosterPreviews.inputs(ex.get(1), SOFA);
        assertEquals("f-next", in.gameId);
        assertEquals(SOFA, in.look);
        assertEquals("Westfield", in.match.homeName);
        assertEquals("Eastfield", in.match.awayName);
        assertEquals("WES", in.match.homeShort);
        assertEquals("11", in.match.homeId);
        assertEquals("12", in.match.awayId);
        assertEquals(0xFF112233, in.match.homeColor);
        assertEquals(0xFFAA0000, in.match.awayColor);
        assertEquals("Field Road", in.match.venue);
        assertEquals("Westfield", in.city);
        assertEquals("eng.1", in.match.compId);
        assertEquals(PosterArt.when("2026-12-28T15:00:00Z"), in.match.kickoff);
        assertEquals(PicSources.crest("11"), in.match.homeCrestUrl);
        // nothing read for it beyond its picture: no league for the squads, no match details
        assertEquals("", in.espnLeague);
        assertNull(in.fotmob);
        // a pair of sides whatever the date: its names and the two ids of its key
        FixturePosters.Inputs pair = PosterPreviews.inputs(ex.get(ex.size() - 1), SOFA);
        assertEquals("", pair.gameId);
        assertEquals("Northgate", pair.match.homeName);
        assertEquals("110", pair.match.homeId);
        assertEquals("103", pair.match.awayId);
        assertEquals(PicSources.crest("103"), pair.match.awayCrestUrl);
        // and the artwork finds its picture again by those ids
        assertTrue(PosterPreviews.has(m, PosterTheme.EDITORIAL_CHESTERFIELD, match(pair.gameId, pair.match.homeId, pair.match.awayId)));
    }

    @Test public void theNoteSaysWhenItIsAnExampleOrNotTheLookChosen() {
        PosterArt.Manifest m = PosterArt.parse(PAIRS, BASE);
        List<PosterPreviews.Try> plan = PosterPreviews.plan(SOFA, match("900", "1", "2"), Arrays.asList(match("901", "86", "83")), m, NOW);
        PosterPreviews.Try other = plan.get(0), example = plan.get(1), picked = plan.get(plan.size() - 1);
        assertArrayEquals(new String[]{"Card preview", "Example: Northgate v Southbank"}, PosterPreviews.exampleNote(" Northgate", "Southbank "));
        assertArrayEquals(new String[]{"Card preview", "Example: Northgate v Southbank"},
                PosterPreviews.note(SOFA, SOFA, example, "Northgate", "Southbank"));
        assertArrayEquals(new String[]{"Card preview", "Shown with Rovers v Athletic"}, PosterPreviews.note(SOFA, SOFA, other, "Rovers", "Athletic"));
        // the look chosen for the match picked: nothing to say
        assertNull(PosterPreviews.note(SOFA, SOFA, picked, "Home", "Away"));
        assertNull(PosterPreviews.note(PosterLooks.AUTO, GRUNGE, picked, "Home", "Away"));
        // another look stood in: that is what it says, whichever match it is
        assertArrayEquals(FixturePosters.previewNote(SOFA, GRUNGE), PosterPreviews.note(SOFA, GRUNGE, picked, "Home", "Away"));
        assertArrayEquals(FixturePosters.previewNote(SOFA, GRUNGE), PosterPreviews.note(SOFA, GRUNGE, example, "Home", "Away"));
    }

    @Test public void aPosterInTheLookChosenIsShownTheMatchPickedInAnotherIsKeptInHand() {
        int picked = PosterPreviews.Try.PICKED, other = PosterPreviews.Try.OTHER, example = PosterPreviews.Try.EXAMPLE;
        assertEquals(PosterPreviews.SHOW, PosterPreviews.verdict(SOFA, SOFA, example, false));
        assertEquals(PosterPreviews.SHOW, PosterPreviews.verdict(SOFA, SOFA, picked, true));
        // the match picked came in the next look: kept for when nothing comes in the look chosen, once
        assertEquals(PosterPreviews.KEEP, PosterPreviews.verdict(SOFA, GRUNGE, picked, false));
        assertEquals(PosterPreviews.DROP, PosterPreviews.verdict(SOFA, GRUNGE, picked, true));
        // an example whose picture did not come (it fell to another look) is no use
        assertEquals(PosterPreviews.DROP, PosterPreviews.verdict(SOFA, GRUNGE, example, false));
        assertEquals(PosterPreviews.DROP, PosterPreviews.verdict(SOFA, FixturePosters.POSTER, other, false));
        // no one look chosen (the fixture poster, Auto): whatever is made is what the moment would show
        assertEquals(PosterPreviews.SHOW, PosterPreviews.verdict(PosterLooks.AUTO, GRUNGE, picked, false));
        assertEquals(PosterPreviews.SHOW, PosterPreviews.verdict(FixturePosters.POSTER, FixturePosters.POSTER, picked, false));
    }

    @Test public void aFixturesStartIsReadAsWrittenOrLeftAtNone() {
        assertEquals(1_798_297_200_000L, PosterArt.when("2026-12-26T15:00:00Z"));
        assertEquals(1_798_297_200_000L, PosterArt.when(" 2026-12-26T16:00:00+01:00 "));
        assertEquals(1_798_297_200_000L, PosterArt.when("1798297200000"));
        assertEquals(0L, PosterArt.when(""));
        assertEquals(0L, PosterArt.when(null));
        assertEquals(0L, PosterArt.when("Boxing Day"));
        assertEquals(0L, PosterArt.when("-5"));
        PosterArt.Manifest m = PosterArt.parse(fixtures(), BASE);
        assertEquals(PosterArt.when("2026-12-28T15:00:00Z"), m.fixtures.get("f-next").kickoff);
        assertEquals(0L, m.fixtures.get("f-undated").kickoff);
        // a copy keeps it
        assertEquals(m.fixtures.get("f-next").kickoff, new PosterArt.Fixture(m.fixtures.get("f-next")).kickoff);
    }
}
