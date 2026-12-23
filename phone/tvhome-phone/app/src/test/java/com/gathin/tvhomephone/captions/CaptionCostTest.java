package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What keeps the words cheap and on time: where the look-ahead starts, and who gives way to whom. */
public class CaptionCostTest {
    @Test public void theLookAheadStartsCloseBehindWhatIsHeard() {
        // A second back, a slow recogniser (a TV's, taking 0.5 to 0.8 s for a second of sound) was ten seconds and
        // more getting ahead of the picture; a third of a second is enough for it to find its feet.
        assertTrue(Captioner.START_BACK_MS >= 200 && Captioner.START_BACK_MS <= 400);
        assertTrue(Captioner.FRESH_MS > Captioner.START_BACK_MS);
    }

    @Test public void theRecogniserGoesBeforeTheAppsLoadingAndAfterThePictureAndSound() {
        // Linux nice. It must do a second's work every second: before the app's own loading (0), where it fell 14 s
        // behind at 5 while playlists refreshed; after the screen's threads (-10) and the sound's (-16).
        assertTrue(VoskEngine.PRIORITY < 0 && VoskEngine.PRIORITY > -10);
    }

    @Test public void fallenBehindTheLookAheadIsTriedAgainOnTheSameChannelAFewTimes() {
        // The device busy for a while (the app starting): not given up until the next channel, which on a TV that
        // passes its sound through undecoded would mean no words at all.
        assertTrue(Captioner.retrySlow(AheadFeed.SLOW, 0));
        assertTrue(Captioner.retrySlow(AheadFeed.SLOW, Captioner.SLOW_RETRIES - 1));
        assertFalse(Captioner.retrySlow(AheadFeed.SLOW, Captioner.SLOW_RETRIES));
        // Anything else that stops it (no decoder, the stream's times running back) stays stopped for the stream.
        assertFalse(Captioner.retrySlow("the stream's times ran back", 0));
        assertFalse(Captioner.retrySlow(null, 0));
        assertTrue(Captioner.SLOW_RETRY_MS >= 10_000 && Captioner.SLOW_RETRY_MS <= 60_000);
    }
}
