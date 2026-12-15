package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Which "OK"s in a hint's words are the remote's key (drawn as the key) and which are a title's own word. */
public class OkKeyWordsTest {
    private static int keys(String s) {
        return OkKey.keysIn(s).length;
    }

    @Test
    public void hintsNameTheKey() {
        assertEquals(1, keys("OK"));
        assertEquals(1, keys("OK to try again"));
        assertEquals(1, keys("Couldn't play this · OK to try again"));
        assertEquals(1, keys("OK: put it here"));
        assertEquals(1, keys("OK  Open the game's page"));
        assertEquals(2, keys("OK  The game's page  ·  Hold OK  Cancel the kick-off reminder"));
        assertEquals(1, keys("Up and Down, Left and Right, OK  ·  Back to close"));
        assertEquals(1, keys("Hold OK on a channel to add it to Favourites"));
        assertEquals(1, keys("Long OK"));
        assertEquals(1, keys("Line-ups are in · press OK"));
        assertEquals(1, keys("While a film or episode plays: OK, then Subtitles"));
        assertEquals(2, keys("(the arrows move it, OK sizes it, OK keeps it)"));
        assertArrayEquals(new int[]{0}, OkKey.keysIn("OK plays it now · Back cancels"));
    }

    @Test
    public void titlesKeepTheirOwnWord() {
        assertEquals(0, keys("OK Computer"));
        assertEquals(0, keys("OK! TV"));
        assertEquals(0, keys("It's OK"));
        assertEquals(0, keys("OKLAHOMA"));
        assertEquals(0, keys("BOOK CLUB"));
        assertEquals(0, keys("[OK]  Set a reminder"));
        assertEquals(0, keys(""));
        assertEquals(0, keys(null));
    }
}
