package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BuildStampTest {
    @Test public void anUpdateKeepsTheCopies() {
        // The copies' stamp is the data rules' version, not the install time: an update that leaves the rules alone keeps
        // every copy (a big playlist's film store took minutes to make again after each one).
        assertEquals(BuildStamp.DATA, BuildStamp.of(null));
        assertTrue("small, never an install time", BuildStamp.DATA > 0 && BuildStamp.DATA < 1_000_000L);
    }
}
