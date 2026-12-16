package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.MediaRecorder;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/**
 * Talking through a Tapo camera (TapoTalk): the sign-in, the parts, the MPEG-TS muxer and the A-law encoder, each
 * compared with what go2rtc's own code (pkg/tapo, pkg/mpegts, pkg/pcm) gives for the same made-up inputs, and the
 * microphone's order. Made-up passwords only.
 */
public class TapoTalkTest {
    private static final String CLOUD = "made-up-cloud-1";

    private static final String HEADER =
            "474000100000b00d0001c100000001f0002ab104b2000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000475000100002b0120001c10000fffff00090e100f0005631e8cd0000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "00000000000000000000000000000000";
    private static final String PES0 =
            "4741003009000000000000000000000001c000a8808005210001000100070e151c232a31383f464d545b626970777e858c939aa1a8afb6bdc4cbd2d9" +
            "e0e7eef5fc030a11181f262d343b424950575e656c737a81888f969da4abb2b9c0c7ced5dce3eaf1f8ff060d141b222930373e454c535a61686f767d" +
            "848b9299a0a7aeb5bcc3cad1d8dfe6edf4fb020910171e252c333a41484f565d646b727980878e959ca3aab1b8bfc6cdd4dbe2e9f0f7fe050c131a21" +
            "282f363d444b5259";
    private static final String PES1 =
            "474100314500000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000000000000000000001c0006c8080052100010e1100070e151c232a31383f464d545b626970777e858c939aa1a8afb6bdc4cbd2d9" +
            "e0e7eef5fc030a11181f262d343b424950575e656c737a81888f969da4abb2b9c0c7ced5dce3eaf1f8ff060d141b222930373e454c535a61686f767d" +
            "848b9299a0a7aeb5";
    private static final String PES2 =
            "47410032a600000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000001c0000b808005" +
            "2100010e5300070e";

    private static String hex(byte[] b) {
        return TapoTalk.hex(b, false);
    }

    // ---- signing in ------------------------------------------------------------------------------------------------

    @Test public void theCameraPasswordIsTheCloudPasswordsHash() {
        // go2rtc: fmt.Sprintf("%32X", sha256.Sum256(...)) with encrypt_type="3", else "%16X" of md5.Sum.
        assertEquals("1C734EAD780F1413FCFE8D7E5833E02B6274A13B953B972909911E10C5018383", TapoTalk.cameraPassword(CLOUD, "Digest realm=\"x\", encrypt_type=\"3\""));
        assertEquals("52908B9E2FF821E469F1A38650B5C717", TapoTalk.cameraPassword(CLOUD, "Digest realm=\"x\""));
        assertEquals("52908B9E2FF821E469F1A38650B5C717", TapoTalk.cameraPassword(CLOUD, null));
    }

    @Test public void theDigestAnswer() {
        String challenge = "Digest realm=\"TP-LINK IP-Camera\", qop=\"auth\", nonce=\"0123456789abcdef0123456789abcdef\", encrypt_type=\"3\"";
        String cnonce = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdef";
        assertEquals("Digest username=\"admin\", realm=\"TP-LINK IP-Camera\", nonce=\"0123456789abcdef0123456789abcdef\", "
                + "uri=\"/stream\", qop=auth, nc=00000001, cnonce=\"" + cnonce + "\", response=\"0e433b72d7b20f4b8205633ded21032a\"",
                TapoTalk.authorization(challenge, CLOUD, "/stream", cnonce));
        String withOpaque = TapoTalk.authorization(challenge + ", opaque=\"op1\"", CLOUD, "/stream", cnonce);
        assertTrue(withOpaque.endsWith(", opaque=\"op1\", algorithm=MD5"));
        assertFalse(withOpaque.contains(CLOUD));
    }

    @Test public void theRequestNeverCarriesThePassword() {
        String r = TapoTalk.request("192.168.1.50", null);
        assertTrue(r.startsWith("POST /stream HTTP/1.1\r\nHost: 192.168.1.50:8800\r\n"));
        assertTrue(r.contains("Content-Type: multipart/mixed; boundary=--client-stream-boundary--\r\n"));
        assertTrue(r.endsWith("\r\n\r\n"));
        assertFalse(TapoTalk.request("192.168.1.50", "Digest x").contains(CLOUD));
        assertEquals(32, TapoTalk.cnonce(32).length());
    }

    // ---- the parts -------------------------------------------------------------------------------------------------

    @Test public void theTalkRequestPart() {
        String p = new String(TapoTalk.jsonPart(TapoTalk.TALK_JSON), StandardCharsets.UTF_8);
        assertEquals("----client-stream-boundary--\r\nContent-Type: application/json\r\nContent-Length: 74\r\n\r\n"
                + "{\"params\":{\"talk\":{\"mode\":\"aec\"},\"method\":\"get\"},\"seq\":3,\"type\":\"request\"}\r\n", p);
    }

    @Test public void theAudioPart() {
        byte[] p = TapoTalk.audioPart("12", new byte[]{1, 2, 3});
        String head = "----client-stream-boundary--\r\nContent-Type: audio/mp2t\r\nX-If-Encrypt: 0\r\nX-Session-Id: 12\r\n"
                + "Content-Length: 3\r\n\r\n";
        assertEquals(head, new String(p, 0, p.length - 3, StandardCharsets.US_ASCII));
        assertEquals(3, p[p.length - 1]);
    }

    @Test public void theSessionFromTheCamerasAnswer() throws Exception {
        String answer = "HTTP/1.1 200 OK\r\n\r\n"; // already read by then; the parts follow
        assertEquals("", TapoTalk.sessionId("{}"));
        assertEquals("", TapoTalk.sessionId("not json"));
        String body = "{\"type\":\"response\",\"seq\":3,\"params\":{\"error_code\":0,\"session_id\":\"7\"}}";
        String parts = "--device-stream-boundary--\r\nContent-Type: application/json\r\nContent-Length: " + body.length()
                + "\r\n\r\n" + body + "\r\n";
        assertEquals("7", TapoTalk.sessionId(TapoTalk.part(new ByteArrayInputStream(parts.getBytes(StandardCharsets.UTF_8)))));
        // Without a Content-Length: to the last brace.
        String loose = "--device-stream-boundary--\r\nContent-Type: application/json\r\n\r\n" + body + "\r\n--device";
        assertEquals("7", TapoTalk.sessionId(TapoTalk.part(new ByteArrayInputStream(loose.getBytes(StandardCharsets.UTF_8)))));
        TapoTalk.Head h = TapoTalk.head(new ByteArrayInputStream(("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Digest realm=\"r\"\r\n"
                + "Content-Length: 5\r\n\r\n" + answer).getBytes(StandardCharsets.US_ASCII)));
        assertEquals(401, h.code);
        assertEquals(5, h.length);
        assertEquals("Digest realm=\"r\"", h.auth);
    }

    // ---- MPEG-TS -----------------------------------------------------------------------------------------------------

    @Test public void theHeaderIsGo2rtcs() {
        assertEquals(HEADER, hex(new TapoTalk.Muxer(8000).header()));
    }

    @Test public void thePacketsAreGo2rtcs() {
        // go2rtc: GetPayload(pid, 1000, p), (1160, p[:100]), (1163, p[:3]) with p[i] = byte(i * 7).
        byte[] p = new byte[160];
        for (int i = 0; i < p.length; i++) p[i] = (byte) (i * 7);
        TapoTalk.Muxer m = new TapoTalk.Muxer(8000);
        assertEquals(PES0, hex(m.payload(1000, p)));
        assertEquals(PES1, hex(m.payload(1160, java.util.Arrays.copyOf(p, 100))));
        assertEquals(PES2, hex(m.payload(1163, java.util.Arrays.copyOf(p, 3))));
    }

    @Test public void aLongPayloadSpansPacketsWithTheCounterGoingRound() {
        TapoTalk.Muxer m = new TapoTalk.Muxer(8000);
        byte[] ts = m.payload(0, new byte[600]);
        assertEquals(0, ts.length % 188);
        assertEquals(4, ts.length / 188);
        assertEquals(0x41, ts[1] & 0xFF); // the first starts the PES
        assertEquals(0x01, ts[188 + 1] & 0xFF);
        assertEquals(0x12, ts[2 * 188 + 3] & 0xFF); // the third: payload only, counter 2
        assertEquals(0x33, ts[3 * 188 + 3] & 0xFF); // the last: padded, counter 3
    }

    // ---- A-law -------------------------------------------------------------------------------------------------------

    @Test public void aLawIsGo2rtcsPcmToPcma() {
        assertEquals((byte) 0xd5, TapoTalk.alaw((short) 0));
        assertEquals((byte) 0xd5, TapoTalk.alaw((short) 1));
        assertEquals((byte) 0x55, TapoTalk.alaw((short) -1));
        assertEquals((byte) 0xd5, TapoTalk.alaw((short) 7));
        assertEquals((byte) 0x55, TapoTalk.alaw((short) -8));
        assertEquals((byte) 0xd5, TapoTalk.alaw((short) 15));
        assertEquals((byte) 0xd4, TapoTalk.alaw((short) 16));
        assertEquals((byte) 0xd3, TapoTalk.alaw((short) 100));
        assertEquals((byte) 0x53, TapoTalk.alaw((short) -100));
        assertEquals((byte) 0xda, TapoTalk.alaw((short) 255));
        assertEquals((byte) 0xc5, TapoTalk.alaw((short) 256));
        assertEquals((byte) 0xfa, TapoTalk.alaw((short) 1000));
        assertEquals((byte) 0x7a, TapoTalk.alaw((short) -1000));
        assertEquals((byte) 0x9a, TapoTalk.alaw((short) 4095));
        assertEquals((byte) 0x85, TapoTalk.alaw((short) 4096));
        assertEquals((byte) 0xbd, TapoTalk.alaw((short) 12345));
        assertEquals((byte) 0x3d, TapoTalk.alaw((short) -12345));
        assertEquals((byte) 0xaa, TapoTalk.alaw((short) 32767));
        assertEquals((byte) 0x2a, TapoTalk.alaw((short) -32767));
        assertEquals((byte) 0x2a, TapoTalk.alaw((short) -32768));
        assertArrayEquals(new byte[]{(byte) 0xd5, (byte) 0x55}, TapoTalk.alaw(new short[]{0, -1, 9}, 2));
    }

    // ---- the microphone ----------------------------------------------------------------------------------------------

    @Test public void theMicrophonesAreTriedCallsFirst() {
        assertArrayEquals(new int[]{MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION}, TapoTalk.SOURCES);
        assertEquals(8000, TapoTalk.RATES[0]);
    }

    @Test public void aHigherRateIsBroughtDownTo8kHz() {
        short[] in = {10, 20, 30, 40, -10, -30};
        short[] out = new short[3];
        assertEquals(3, TapoTalk.downsample(in, 6, 16000, out));
        assertArrayEquals(new short[]{15, 35, -20}, out);
        assertEquals(1, TapoTalk.downsample(in, 6, 48000, out));
        assertEquals((short) 10, out[0]);
    }

    @Test public void theMeter() {
        assertEquals(0f, TapoTalk.level(new short[160], 160), 0f);
        short[] loud = new short[160];
        java.util.Arrays.fill(loud, (short) 32000);
        assertEquals(1f, TapoTalk.level(loud, 160), 0f);
        assertEquals(0f, TapoTalk.level(loud, 0), 0f);
    }

    @Test public void theMessages() {
        assertEquals("No microphone the TV lets apps use: a USB or Bluetooth microphone works", TapoTalk.message(TapoTalk.NO_MIC));
        assertEquals("", TapoTalk.message(TapoTalk.DONE));
    }
}
