package com.gathin.tvhome;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TapoCompactPullTest {
    @Test
    public void theCompactSignedPullStaysUnderOneKilobyte() {
        byte[] nonce = new byte[16];
        String sec = TapoOnvif.compactSecurity("someone-long-name", "a-password", nonce, "2026-12-17T21:00:00.000Z");
        String body = TapoOnvif.compactPull(sec, TapoRules.PULL_S, 10);
        assertTrue("compact pull is " + body.length() + " bytes", body.length() < 1000);
        assertTrue(body.contains("<Nonce>") && body.contains("PasswordDigest") && body.contains("PullMessages"));
        assertTrue(!body.startsWith("<?xml"));
    }
}
