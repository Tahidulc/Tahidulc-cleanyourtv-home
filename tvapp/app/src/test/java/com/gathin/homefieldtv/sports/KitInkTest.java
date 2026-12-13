package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.BoardColours;

import org.junit.Test;

/** The words on a club's kit colour (KitInk): dark on white, yellow and light grey, white on navy and red, a halo between. */
public class KitInkTest {
    @Test(timeout = 10_000) public void lightKitsGetDarkWords() {
        for (int kit : new int[]{0xFFFFFFFF, 0xFFFBEE23, 0xFFFFD700, 0xFFC0C0C0, 0xFFD3D3D3, 0xFFEEEEEE}) {
            assertEquals(Integer.toHexString(kit), KitInk.DARK, KitInk.on(kit));
            assertTrue(BoardColours.contrast(KitInk.on(kit), kit) >= KitInk.READABLE);
            assertFalse(KitInk.halo(KitInk.on(kit), kit));
        }
    }

    @Test(timeout = 10_000) public void darkKitsGetWhiteWords() {
        for (int kit : new int[]{0xFF001F5B, 0xFF1F2A44, 0xFF1F4593, 0xFFC8102E, 0xFFDA291C, 0xFFE20520}) {
            assertEquals(Integer.toHexString(kit), KitInk.LIGHT, KitInk.on(kit));
            assertTrue(BoardColours.contrast(KitInk.on(kit), kit) >= KitInk.READABLE);
        }
    }

    @Test(timeout = 10_000) public void aMidColourGetsAHalo() {
        // A red as light as this reads under 4.5:1 with either: the better one, with a halo of the other.
        int mid = 0xFFE03A3A;
        int ink = KitInk.on(mid);
        assertTrue(KitInk.halo(ink, mid));
        assertEquals(ink == KitInk.DARK ? 0xB3FFFFFF : 0xB3000000, KitInk.haloOf(ink));
    }

    @Test(timeout = 10_000) public void wordsAcrossTwoKits() {
        // White v navy: no ink reads on both, so the one whose worse case is better, with a halo.
        int ink = KitInk.onBoth(0xFFFFFFFF, 0xFF001F5B);
        assertTrue(KitInk.halo(ink, 0xFFFFFFFF, 0xFF001F5B));
        // Yellow v white: dark, readable on both.
        assertEquals(KitInk.DARK, KitInk.onBoth(0xFFFBEE23, 0xFFFFFFFF));
        assertFalse(KitInk.halo(KitInk.DARK, 0xFFFBEE23, 0xFFFFFFFF));
        // Red v navy: white.
        assertEquals(KitInk.LIGHT, KitInk.onBoth(0xFFC8102E, 0xFF001F5B));
    }

    @Test(timeout = 10_000) public void theShadeOverAKit() {
        assertEquals(0xFFFFFFFF, KitInk.shaded(0xFFFFFFFF, 0f));
        assertEquals(0xFF000000, KitInk.shaded(0xFFFFFFFF, 1f));
        // White under the card top's shade where the names are (about 33 % black) is still a light ground: dark words.
        assertEquals(KitInk.DARK, KitInk.on(KitInk.shaded(0xFFFFFFFF, 0.33f)));
    }
}
