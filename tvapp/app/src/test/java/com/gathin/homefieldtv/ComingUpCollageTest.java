package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpCollage;
import com.gathin.broadcast.ComingUpCollages;
import com.gathin.broadcast.ComingUpPhotos;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * Coming up's collage poster: which game it advertises (one still to come, the soonest, never the one watched, only with
 * both sides' match photos), when (once a match, from 20 minutes in), its words, its size (never more than 45 % of the
 * picture's height) and its sides' light. Made-up games.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpCollageTest {
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private static final long NOW = ZonedDateTime.of(2026, 12, 19, 13, 0, 0, 0, LONDON).toInstant().toEpochMilli();
    private static final long HOUR = 3_600_000L;

    @After public void forget() {
        ComingUpPhotos.forgetHalves();
        ComingUpCollages.forget();
    }

    private static ComingUpPhotos.Found match(String file) {
        return new ComingUpPhotos.Found(file, "https://example.invalid/" + file, "A Player", "ESPN match photo", 100, 100, 40, 400, 600, true, 1L);
    }

    private static ComingUp.Panel game(String key, long start, boolean photos) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = key;
        p.sport = ComingUp.FOOTBALL;
        p.start = start;
        p.home = "Northfield";
        p.away = "Southport";
        p.homeCode = "NOR";
        p.channel = "Sports One";
        p.compSlug = "eng.1";
        p.homeTeam = "11";
        p.awayTeam = "22";
        if (photos) {
            p.homePhoto = match(key + "-h.jpg");
            p.awayPhoto = match(key + "-a.jpg");
        }
        return p;
    }

    @Test public void itAdvertisesTheSoonestGameStillToComeWithBothPhotos() {
        ComingUp.Panel watched = game("football:1", NOW - HOUR, true);
        ComingUp.Panel tomorrow = game("football:2", NOW + 26 * HOUR, true);
        ComingUp.Panel later = game("football:3", NOW + 4 * HOUR, true);
        ComingUp.Panel noPhotos = game("football:4", NOW + 2 * HOUR, false);
        ComingUp.Panel live = game("football:5", NOW - HOUR, true);
        live.live = true;
        List<ComingUp.Panel> all = Arrays.asList(watched, tomorrow, later, noPhotos, live);
        assertSame("later today before tomorrow; no game without its photos, none live", later, ComingUpCollage.pick(all, "football:1", NOW));
        assertSame(tomorrow, ComingUpCollage.pick(Arrays.asList(tomorrow, noPhotos), "football:1", NOW));
        assertNull("never the game watched", ComingUpCollage.pick(Arrays.asList(game("football:9", NOW + HOUR, true)), "football:9", NOW));
        assertNull("none with both photos: it doesn't come", ComingUpCollage.pick(Arrays.asList(noPhotos), "football:1", NOW));
        // an official photo is not a match photo: a crest never stands in for a player
        ComingUp.Panel official = game("football:6", NOW + HOUR, true);
        official.awayPhoto = new ComingUpPhotos.Found("x.png", "u", "P", "official photo", 1, 1, 1, 1, 1, false, 0L);
        assertNull(ComingUpCollage.pick(Arrays.asList(official), "football:1", NOW));
        assertFalse(ComingUpCollages.can(official));
        assertTrue(ComingUpCollages.can(later));
    }

    @Test public void itComesOnceAMatchFromTwentyMinutesIn() {
        long ko = NOW;
        assertFalse(ComingUpCollage.moment(ComingUp.LIVE, ko, ko + 19 * 60_000L));
        assertTrue(ComingUpCollage.moment(ComingUp.LIVE, ko, ko + 20 * 60_000L));
        assertFalse("before kick-off: Coming up's own pop-up", ComingUpCollage.moment(ComingUp.PRE, ko, ko + HOUR));
        assertFalse("after full time", ComingUpCollage.moment(ComingUp.POST, ko, ko + 2 * HOUR));
        ComingUpCollage.Gate gate = new ComingUpCollage.Gate();
        long t = ko + 30 * 60_000L;
        assertFalse("switched off", gate.due("1", ComingUp.LIVE, ko, t, false, false));
        assertFalse("something else out", gate.due("1", ComingUp.LIVE, ko, t, true, true));
        assertTrue(gate.due("1", ComingUp.LIVE, ko, t, true, false));
        gate.had("1");
        assertFalse("once a match", gate.due("1", ComingUp.LIVE, ko, t + HOUR, true, false));
        assertTrue("another match: again", gate.due("2", ComingUp.LIVE, ko, t, true, false));
    }

    @Test public void itsWords() {
        ComingUp.Panel p = game("football:3", NOW + 4 * HOUR + 30 * 60_000L, true);
        assertArrayEquals(new String[]{"COMING UP LATER TODAY", "NOR v SOU"}, ComingUpCollage.label(p, NOW, LONDON));
        p.start = NOW + 28 * HOUR;
        assertEquals("COMING UP TOMORROW", ComingUpCollage.label(p, NOW, LONDON)[0]);
        assertEquals("TUESDAY", ComingUpCollage.day(NOW + 3 * 24 * HOUR, NOW, LONDON));
        assertEquals("SAT 26 DEC", ComingUpCollage.day(NOW + 7 * 24 * HOUR, NOW, LONDON));
        assertEquals("TODAY", ComingUpCollage.when(NOW + 4 * HOUR, NOW, LONDON));
        assertEquals("TOMORROW", ComingUpCollage.when(NOW + 28 * HOUR, NOW, LONDON));
        assertEquals("TUE", ComingUpCollage.when(NOW + 3 * 24 * HOUR, NOW, LONDON));
        assertEquals("Press [OK] to set a reminder", ComingUpCollage.bar(true, false, NOW, LONDON));
        assertEquals("Tap to set a reminder", ComingUpCollage.bar(false, false, NOW, LONDON));
        assertEquals("Reminder set \u00b7 17:30", ComingUpCollage.bar(true, true, NOW + 4 * HOUR + 30 * 60_000L, LONDON));
        assertEquals("LIV", ComingUpCollage.code("liv", "Liverpool"));
        assertEquals("TOT", ComingUpCollage.code("", "Tottenham Hotspur"));
    }

    @Test public void itIsNeverMoreThanItsShareOfThePicture() {
        for (int fh : new int[]{480, 720, 1080, 1440, 2160}) {
            int[] s = ComingUpCollage.size(fh);
            assertTrue(fh + ": " + s[5], s[5] <= ComingUpCollage.MOST_SH * fh);
            assertEquals(s[2] + s[1] + s[3] + s[4], s[5]);
            assertEquals(s[1] * 1080f / 1350f, s[0], 1f);
        }
        assertEquals(400, ComingUpCollage.size(1080)[1]);
    }

    @Test public void aWhiteOrBlackKitIsLitColdBlue() {
        assertEquals(0xFFC8102E, ComingUpCollage.light(0xC8102E));
        assertEquals(ComingUpCollage.ICE, ComingUpCollage.light(0xFFFFFF));
        assertEquals(ComingUpCollage.ICE, ComingUpCollage.light(0x101010));
        assertEquals(ComingUpCollage.ICE, ComingUpCollage.light(0));
    }

    @Test public void itComesInAndGoesOut() {
        assertEquals(0f, ComingUpCollage.in(0), 1e-6f);
        assertEquals(1f, ComingUpCollage.in(ComingUpCollage.IN_MS), 1e-6f);
        assertEquals(1f, ComingUpCollage.out(0), 1e-6f);
        assertEquals(0f, ComingUpCollage.out(ComingUpCollage.OUT_MS), 1e-6f);
    }
}
