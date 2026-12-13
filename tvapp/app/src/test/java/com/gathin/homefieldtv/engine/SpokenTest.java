package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Voice search's matching (Spoken): what was said made comparable with the playlists' names (case, accents, "UK:", "HD",
 * "FHD", "and" and "&amp;", spoken numbers), scored, grouped into its three columns, and the single-match rule that tunes
 * straight to a channel said alone. Invented names only.
 */
public class SpokenTest {
    @Test(timeout = 20000) public void wordsAreMadePlain() {
        assertEquals("sports 1", Spoken.words("UK: SPORTS ONE HD"));
        assertEquals("sports 1", Spoken.words("|UK| Sports 1 FHD"));
        assertEquals("cafe and co", Spoken.words("Café & Co"));
        assertEquals("harbourside v millbrook", Spoken.words("Harbourside v Millbrook"));
        assertEquals("channel 24", Spoken.words("channel twenty four"));
        assertEquals("sports 20", Spoken.words("sports twenty"));
        assertEquals("last ferry", Spoken.words("The Last Ferry"));
    }

    @Test(timeout = 20000) public void askingWordsAreTakenOff() {
        assertEquals("harbourside game", Spoken.query("play the Harbourside game").words);
        assertEquals("sports 1", Spoken.query("Watch Sports One please").words);
        assertEquals("field tv", Spoken.query("put on field TV").words);
        // A name that is only an asking word is kept.
        assertEquals("watch", Spoken.query("watch").words);
    }

    @Test(timeout = 20000) public void spokenNumbersFindFigures() {
        Spoken.Query q = Spoken.query("sports one");
        assertEquals(Spoken.SAME, Spoken.channelScore(q, "Sports 1"));
        assertEquals(Spoken.SAME, Spoken.channelScore(q, "UK: SPORTS 1 FHD"));
        assertEquals(Spoken.SAME, Spoken.channelScore(q, "Sports One ᴴᴰ"));
        assertTrue(Spoken.channelScore(q, "Sports 1 +1") < Spoken.SAME);
        assertEquals(0, Spoken.channelScore(q, "Field TV"));
    }

    @Test(timeout = 20000) public void andAndAmpersandAreTheSame() {
        Spoken.Query q = Spoken.query("rock and roll classics");
        assertEquals(Spoken.SAME, Spoken.score(q, "Rock & Roll Classics"));
        assertEquals(Spoken.SAME, Spoken.score(Spoken.query("rock & roll classics"), "Rock and Roll Classics"));
    }

    @Test(timeout = 20000) public void accentsAndCaseDoNotMatter() {
        assertEquals(Spoken.SAME, Spoken.score(Spoken.query("CAFE NOIR"), "Café Noir"));
        assertEquals(Spoken.RUN_TOGETHER, Spoken.score(Spoken.query("harbour side"), "Harbourside"));
    }

    @Test(timeout = 20000) public void scoresGoFromSameToAnywhere() {
        Spoken.Query q = Spoken.query("harbour");
        assertEquals(Spoken.SAME, Spoken.score(q, "Harbour"));
        assertEquals(Spoken.STARTS, Spoken.score(q, "Harbour Lights"));
        assertEquals(Spoken.WORDS, Spoken.score(q, "Lights of the Harbour"));
        assertEquals(Spoken.INSIDE, Spoken.score(q, "Harbourside v Millbrook"));
        assertEquals(Spoken.ALL_WORDS, Spoken.score(Spoken.query("ferry last"), "The Last Ferry"));
        assertEquals(0, Spoken.score(q, "Low Tide"));
    }

    @Test(timeout = 20000) public void channelKeysFindFullNames() {
        Spoken.Query q = Spoken.query("sky sports main event");
        assertEquals(Spoken.SAME, Spoken.channelScore(q, "UK: Sky Sports Main Event FHD"));
        assertTrue(Spoken.channelScore(Spoken.query("sky sports"), "UK: Sky Sports Main Event FHD") >= Spoken.STARTS);
    }

    private static final class Item {
        final String id, name;

        Item(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static List<Item> items(String... idsAndNames) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < idsAndNames.length; i += 2) out.add(new Item(idsAndNames[i], idsAndNames[i + 1]));
        return out;
    }

    private static Spoken.Groups<Item, Item, Item> group(String said, List<Item> ch, List<Item> live, List<Item> titles) {
        return Spoken.group(Spoken.query(said), ch, i -> i.name, i -> i.id, live, i -> i.name, i -> i.id, titles, i -> i.name, i -> i.id);
    }

    @Test(timeout = 20000) public void resultsAreGroupedRankedAndOnce() {
        List<Item> ch = items("c1", "Field TV", "c2", "Harbourside Weekly", "c3", "Harbour TV", "c2", "Harbourside Weekly");
        List<Item> live = items("l1", "Coastline: Harbourside to Fernley Point", "l2", "Harbourside 1-0 Millbrook", "l3", "News");
        List<Item> titles = items("t1", "Low Tide", "t2", "Harbourside", "t3", "Harbour Lights");
        Spoken.Groups<Item, Item, Item> g = group("harbourside", ch, live, titles);
        assertEquals(Collections.singletonList("c2"), ids(g.channels));
        // Starting with the words before having them inside.
        assertEquals(Arrays.asList("l2", "l1"), ids(g.live));
        assertEquals(Collections.singletonList("t2"), ids(g.titles));
        // A film called exactly that: no channel to tune to.
        assertNull(g.tune);
    }

    @Test(timeout = 20000) public void columnsAreCut() {
        List<Item> ch = new ArrayList<>();
        for (int i = 0; i < 20; i++) ch.add(new Item("c" + i, "Sports " + i));
        Spoken.Groups<Item, Item, Item> g = group("sports", ch, new ArrayList<>(), new ArrayList<>());
        assertEquals(Spoken.CHANNELS_MAX, g.channels.size());
        // Ties keep the order the search gave them.
        assertEquals("c0", g.channels.get(0).id);
    }

    @Test(timeout = 20000) public void aChannelSaidAloneIsTunedTo() {
        List<Item> ch = items("a", "UK: Sky Sports Main Event FHD", "b", "UK: Sky Sports Main Event HD", "c", "Sky Sports Premier League");
        Spoken.Groups<Item, Item, Item> g = group("Sky Sports Main Event", ch, new ArrayList<>(), new ArrayList<>());
        assertSame(ch.get(0), g.tune);
        // Spoken numbers too.
        List<Item> one = items("s1", "Sports 1 HD", "s2", "Sports 1 +1", "s3", "Sports 2");
        assertSame(one.get(0), group("sports one", one, new ArrayList<>(), new ArrayList<>()).tune);
    }

    @Test(timeout = 20000) public void noTuneWithoutOneClearMatch() {
        List<Item> ch = items("a", "Sky Sports Main Event", "b", "Sky Sports Premier League");
        // Only part of a name.
        assertNull(group("sky sports", ch, new ArrayList<>(), new ArrayList<>()).tune);
        // A programme on now with that very name.
        assertNull(group("coastline", items("n", "Coastline"), items("p", "Coastline"), new ArrayList<>()).tune);
        // Nothing said, nothing found.
        assertNull(group("", ch, new ArrayList<>(), new ArrayList<>()).tune);
        assertNull(group("weather", ch, new ArrayList<>(), new ArrayList<>()).tune);
        assertEquals(-1, Spoken.tuneTo(Spoken.query("field"), Arrays.asList("Field TV", "Fieldside"), null));
        assertEquals(0, Spoken.tuneTo(Spoken.query("field tv"), Arrays.asList("Field TV", "Fieldside"), null));
    }

    private static List<String> ids(List<Item> items) {
        List<String> out = new ArrayList<>();
        for (Item i : items) out.add(i.id);
        return out;
    }
}
