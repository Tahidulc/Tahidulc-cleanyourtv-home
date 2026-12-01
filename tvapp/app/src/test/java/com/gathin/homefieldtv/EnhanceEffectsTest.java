package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Enhance picture off means no effects handed to the player at all: Media3 sends every frame through OpenGL once any list
 * of effects has been set, an empty one too, which a 4K channel on a TV's chip can't keep up with (the picture lags).
 */
public class EnhanceEffectsTest {
    @Test public void offNeverSetsAnEmptyListOnAPlayerThatHadNone() {
        // The first decision for a picture with Enhance off (or a 4K one, which it never enhances): nothing at all.
        assertEquals(EnhanceControl.LEAVE, EnhanceControl.effectsCall(false, false));
    }

    @Test public void onSetsTheEffectsAndOffAfterwardsClearsThemForANewPlayer() {
        assertEquals(EnhanceControl.SET, EnhanceControl.effectsCall(true, false));
        assertEquals(EnhanceControl.SET, EnhanceControl.effectsCall(true, true));
        // Off after being on (a 4K channel after an HD one): cleared, and the host plays on with a new player.
        assertEquals(EnhanceControl.CLEAR, EnhanceControl.effectsCall(false, true));
    }
}
