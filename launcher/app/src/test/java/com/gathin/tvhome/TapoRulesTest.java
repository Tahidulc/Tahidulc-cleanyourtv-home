package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Tapo camera's rules on Home, in the Control Centre and over apps (TapoRules). */
public class TapoRulesTest {
    private static TapoCameras.Cam cam(String name, String host, String user, String password) {
        return new TapoCameras.Cam(name, host, user, password, false);
    }

    // ---- the switches -----------------------------------------------------------------------------------------------

    @Test public void aSwitchIsOnUnlessTheTvOrTheThemeTurnsItOff() {
        assertTrue(TapoRules.setting(null, null));
        assertFalse(TapoRules.setting(null, false));
        assertTrue(TapoRules.setting(null, true));
        // What was chosen on the TV wins over the theme.
        assertTrue(TapoRules.setting(true, false));
        assertFalse(TapoRules.setting(false, true));
        assertFalse(TapoRules.setting(false, null));
    }

    // ---- the tile on Home ------------------------------------------------------------------------------------------

    @Test public void theTileShowsTheFirstCameraThatIsSetUp() {
        TapoCameras.Cam half = cam("Garden", "", "", "");
        TapoCameras.Cam front = cam("Front Right", "192.168.1.50", "watcher", "made-up-1");
        TapoCameras.Cam back = cam("Back", "192.168.1.51", "watcher", "made-up-1");
        assertSame(front, TapoRules.homeCamera(Arrays.asList(half, front, back)));
        assertNull(TapoRules.homeCamera(Collections.singletonList(half)));
        assertNull(TapoRules.homeCamera(Collections.emptyList()));
        assertNull(TapoRules.homeCamera(null));
    }

    @Test public void noCameraOrTheSwitchOffMeansNoTile() {
        TapoCameras.Cam front = cam("Front Right", "192.168.1.50", "watcher", "made-up-1");
        assertTrue(TapoRules.tileShows(true, front));
        assertFalse(TapoRules.tileShows(false, front));
        assertFalse(TapoRules.tileShows(true, null));
        assertFalse(TapoRules.tileShows(true, cam("Front Right", "192.168.1.50", "watcher", "")));
    }

    @Test public void thePlayerRunsOnlyWhileHomeShowsInFrontWithTheScreenOn() {
        assertTrue(TapoRules.tilePlays(true, true, true, true));
        assertFalse(TapoRules.tilePlays(false, true, true, true));
        assertFalse(TapoRules.tilePlays(true, false, true, true));
        assertFalse(TapoRules.tilePlays(true, true, false, true));
        assertFalse(TapoRules.tilePlays(true, true, true, false));
    }

    @Test public void anOfflineCameraIsTriedAgainEvery30To60Seconds() {
        assertEquals(30_000L, TapoRules.retryMs(0));
        assertEquals(30_000L, TapoRules.retryMs(1));
        assertEquals(45_000L, TapoRules.retryMs(2));
        assertEquals(60_000L, TapoRules.retryMs(3));
        assertEquals(60_000L, TapoRules.retryMs(50));
        assertEquals(1_500L, TapoRules.START_DELAY_MS);
    }

    // ---- the Control Centre ----------------------------------------------------------------------------------------

    @Test public void aTapoCameraTakesTheTuyaCameraOfTheSameName() {
        List<TapoCameras.Cam> tapo = Collections.singletonList(cam("Front Right", "192.168.1.50", "watcher", "made-up-1"));
        assertEquals(Collections.singletonList("Back Garden"),
                TapoRules.tuyaLeft(Arrays.asList("front right", " Back Garden ", ""), tapo));
        assertTrue(TapoRules.tuyaLeft(Collections.singletonList("Front Right"), tapo).isEmpty());
        assertEquals(Collections.singletonList("Front Right"), TapoRules.tuyaLeft(Collections.singletonList("Front Right"), null));
        assertTrue(TapoRules.tuyaLeft(null, tapo).isEmpty());
    }

    @Test public void theCamerasRowKeepsAPlaceForTheRest() {
        assertEquals(2, TapoRules.cameraSlots(true));
        assertEquals(3, TapoRules.cameraSlots(false));
        assertEquals(1, TapoRules.ownTiles(1, 2));
        assertEquals(2, TapoRules.ownTiles(2, 2));
        assertEquals(1, TapoRules.ownTiles(3, 2));
        assertEquals(2, TapoRules.ownTiles(5, 3));
        assertEquals(0, TapoRules.ownTiles(0, 3));
    }

    // ---- motion over apps ------------------------------------------------------------------------------------------

    @Test public void oneCardPerCameraAMinute() {
        long now = 1_000_000L;
        assertTrue(TapoRules.alertNow(now, null, true, true, false));
        assertFalse(TapoRules.alertNow(now, now - 59_999L, true, true, false));
        assertTrue(TapoRules.alertNow(now, now - 60_000L, true, true, false));
        // A clock put back never holds the cards off.
        assertTrue(TapoRules.alertNow(now, now + 5_000L, true, true, false));
    }

    @Test public void noCardWithTheSwitchOffTheScreenOffOrTheCameraOnScreen() {
        long now = 1_000_000L;
        assertFalse(TapoRules.alertNow(now, null, false, true, false));
        assertFalse(TapoRules.alertNow(now, null, true, false, false));
        assertFalse(TapoRules.alertNow(now, null, true, true, true));
        assertEquals(20_000L, TapoRules.ALERT_SHOW_MS);
    }

    @Test public void aCameraWithoutEventsIsLeftAloneForAnHour() {
        assertEquals(3_600_000L, TapoRules.backoffMs(TapoRules.NO_EVENTS, 1));
        assertEquals(3_600_000L, TapoRules.backoffMs(TapoRules.PASSWORD, 7));
        assertEquals(30_000L, TapoRules.backoffMs(TapoRules.UNREACHABLE, 1));
        assertEquals(60_000L, TapoRules.backoffMs(TapoRules.UNREACHABLE, 2));
        assertEquals(120_000L, TapoRules.backoffMs(TapoRules.UNREACHABLE, 3));
        assertEquals(600_000L, TapoRules.backoffMs(TapoRules.UNREACHABLE, 30));
    }

    @Test public void theSubscriptionIsRenewedTwoMinutesBeforeItEnds() {
        assertFalse(TapoRules.renewNow(0L, 600_000L));
        assertFalse(TapoRules.renewNow(480_000L, 600_000L));
        assertTrue(TapoRules.renewNow(480_001L, 600_000L));
        assertTrue(TapoRules.renewNow(700_000L, 600_000L));
    }

    @Test public void onlyACleanLivePictureIsShown() {
        int[] green = new int[576], scene = new int[576], black = new int[576];
        java.util.Arrays.fill(green, 0xFF10C020);
        java.util.Arrays.fill(black, 0xFF000000);
        for (int i = 0; i < scene.length; i++) scene[i] = i % 3 == 0 ? 0xFF6A7F95 : i % 3 == 1 ? 0xFF3C5A3A : 0xFF8C7A66;
        assertFalse("a decoder's green start-up frame", TapoRules.cleanFrame(green));
        assertFalse("all black", TapoRules.cleanFrame(black));
        assertTrue("a real scene, trees and all", TapoRules.cleanFrame(scene));
        assertFalse(TapoRules.cleanFrame(null));
    }

    @org.junit.Test
    public void aPaddedFrameIsZoomedToItsPicture() {
        int w = 64, h = 36, green = 0xFF008700, real = 0xFF7A6B5C;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = (x < 24 && y < 16) ? real : green;
        float[] box = TapoRules.pictureBox(px, w, h);
        org.junit.Assert.assertEquals(24 / 64f, box[0], 0.02f);
        org.junit.Assert.assertEquals(16 / 36f, box[1], 0.02f);
        org.junit.Assert.assertFalse(TapoRules.cleanFrame(px));
        org.junit.Assert.assertTrue(TapoRules.cleanFrame(TapoRules.corner(px, w, h, box[0], box[1])));
        java.util.Arrays.fill(px, real);
        float[] whole = TapoRules.pictureBox(px, w, h);
        org.junit.Assert.assertEquals(1f, whole[0], 0f);
        org.junit.Assert.assertEquals(1f, whole[1], 0f);
        java.util.Arrays.fill(px, green);
        org.junit.Assert.assertEquals(1f, TapoRules.pictureBox(px, w, h)[0], 0f);
    }

    @org.junit.Test
    public void aDarkOrGreenCornerOfARealSceneNeverZooms() {
        int w = 64, h = 36, real = 0xFF7A6B5C;
        int[] px = new int[w * h];
        // the camera's own picture with a dark car bottom-right and a green bin top-right
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
            px[y * w + x] = (x >= 40 && y >= 20) ? 0xFF040404 : (x >= 56 && y < 8) ? 0xFF10A020 : real;
        float[] box = TapoRules.pictureBox(px, w, h);
        org.junit.Assert.assertEquals(1f, box[0], 0f);
        org.junit.Assert.assertEquals(1f, box[1], 0f);
    }

    @org.junit.Test public void aPhonesAlertFindsItsCamera() {
        java.util.List<String> two = java.util.Arrays.asList("Front", "Front right");
        org.junit.Assert.assertEquals(1, TapoRules.about(two, "Front right: motion detected"));
        org.junit.Assert.assertEquals(0, TapoRules.about(two, "FRONT motion detected"));
        org.junit.Assert.assertEquals("which of two is not said", -1, TapoRules.about(two, "Motion detected"));
        org.junit.Assert.assertEquals("the only one", 0, TapoRules.about(java.util.Arrays.asList("Garden"), "Motion detected"));
        org.junit.Assert.assertEquals(-1, TapoRules.about(new java.util.ArrayList<>(), "Garden"));
    }

    @org.junit.Test public void aMarkHoldsForItsTimeOnly() {
        long now = 1_000_000_000L;
        org.junit.Assert.assertFalse("never made", TapoRules.holds(now, 0, 1000));
        org.junit.Assert.assertTrue(TapoRules.holds(now, now - 999, 1000));
        org.junit.Assert.assertFalse(TapoRules.holds(now, now - 1000, 1000));
        org.junit.Assert.assertFalse("the clock went back", TapoRules.holds(now, now + 5, 1000));
    }
}
