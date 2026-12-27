package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TapoAlertsTest {
    @Test public void movementIsPassedOn() {
        assertEquals("motion", TapoAlerts.kind("Front door Motion detected at 17:42"));
        assertEquals("motion", TapoAlerts.kind("Tapo Your camera has detected motion."));
        assertEquals("motion", TapoAlerts.kind("Drive: vehicle detected"));
        assertEquals("person", TapoAlerts.kind("Front door Person Detected"));
        assertEquals("person", TapoAlerts.kind("Motion detected: a person is at the door"));
    }

    @Test public void theAppsOtherNewsIsNot() {
        assertNull(TapoAlerts.kind("Front door is offline"));
        assertNull(TapoAlerts.kind("New firmware with better person detection"));
        assertNull(TapoAlerts.kind("Tapo Care trial: 30 days of motion clips"));
        assertNull(TapoAlerts.kind("Motion detection was turned off"));
        assertNull(TapoAlerts.kind("Welcome"));
        assertNull(TapoAlerts.kind(null));
    }

    @Test public void theTvsAnswerInWords() {
        assertEquals("was sent it", TapoAlerts.said("ok"));
        assertEquals("has Camera motion alerts off", TapoAlerts.said("off"));
        assertEquals("gave no answer", TapoAlerts.said(""));
    }
}
