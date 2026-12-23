package com.gathin.homefieldtv.captions;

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

    @Test public void theRecogniserGivesWayToThePlayerButKeepsItsCores() {
        // Linux nice: above 0 gives way to the player's threads; from 10 Android moves a thread to the background's
        // few cores, where it would fall behind the picture.
        assertTrue(VoskEngine.PRIORITY > 0 && VoskEngine.PRIORITY < 10);
    }
}
