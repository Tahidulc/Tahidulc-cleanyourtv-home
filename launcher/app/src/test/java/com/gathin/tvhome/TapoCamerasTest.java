package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Tapo cameras' pure parts: the stream's address, the form's checks, config.json, the merged list, the error words. */
public class TapoCamerasTest {
    private static TapoCameras.Cam cam(String name, String host, String user, String password) {
        return new TapoCameras.Cam(name, host, user, password, false);
    }

    @Test public void streamUrlHasTheAccountEscapedAndTheStream() {
        TapoCameras.Cam c = cam("Front Right", "192.168.1.50", "watcher", "pa:ss@w/rd é");
        assertEquals("rtsp://watcher:pa%3Ass%40w%2Frd%20%C3%A9@192.168.1.50:554/stream1", TapoCameras.streamUrl(c, true));
        assertEquals("rtsp://watcher:pa%3Ass%40w%2Frd%20%C3%A9@192.168.1.50:554/stream2", TapoCameras.streamUrl(c, false));
    }

    @Test public void streamUrlKeepsAPortGiven() {
        TapoCameras.Cam c = cam("Garden", "192.168.1.50:8554", "u-1_x.y~", "secret1");
        assertEquals("rtsp://u-1_x.y~:secret1@192.168.1.50:8554/stream1", TapoCameras.streamUrl(c, true));
    }

    @Test public void logNameNeverHasTheAccount() {
        TapoCameras.Cam c = cam("Front Right", "192.168.1.50", "watcher", "hunter22");
        String log = TapoCameras.logName(c, false);
        assertEquals("192.168.1.50 stream2", log);
        assertFalse(log.contains("watcher"));
        assertFalse(log.contains("hunter22"));
    }

    @Test public void hostIsTakenFromWhateverWasTyped() {
        assertEquals("192.168.1.50", TapoCameras.host(" 192.168.1.50 "));
        assertEquals("192.168.1.50", TapoCameras.host("rtsp://a:b@192.168.1.50:554/stream1"));
        assertEquals("192.168.1.50:8554", TapoCameras.host("192.168.1.50:8554"));
        assertEquals("camera.local", TapoCameras.host("Camera.local/"));
        assertEquals("", TapoCameras.host(""));
    }

    @Test public void validHosts() {
        assertTrue(TapoCameras.validHost("192.168.1.50"));
        assertTrue(TapoCameras.validHost("192.168.1.50:8554"));
        assertTrue(TapoCameras.validHost("front-cam.local"));
        assertFalse(TapoCameras.validHost("192.168.1"));
        assertFalse(TapoCameras.validHost("192.168.1.300"));
        assertFalse(TapoCameras.validHost("192.168.1.50:99999"));
        assertFalse(TapoCameras.validHost("my camera"));
        assertFalse(TapoCameras.validHost(""));
    }

    @Test public void theFormSaysWhatIsMissing() {
        assertNull(TapoCameras.check("Front Right", "192.168.1.50", "watcher", "secret1"));
        assertTrue(TapoCameras.check("", "192.168.1.50", "watcher", "secret1").contains("name"));
        assertTrue(TapoCameras.check("Front Right", "", "watcher", "secret1").contains("IP address"));
        assertTrue(TapoCameras.check("Front Right", "192.168.1", "watcher", "secret1").contains("doesn't look like"));
        assertTrue(TapoCameras.check("Front Right", "192.168.1.50", " ", "secret1").contains("username"));
        assertTrue(TapoCameras.check("Front Right", "192.168.1.50", "watcher", "").contains("password"));
    }

    @Test public void readyNeedsHostUserAndPassword() {
        assertTrue(cam("A", "192.168.1.50", "u", "p").ready());
        assertFalse(cam("A", "", "u", "p").ready());
        assertFalse(cam("A", "192.168.1.50", "", "p").ready());
        assertFalse(cam("A", "192.168.1.50", "u", "").ready());
    }

    @Test public void labelsSayCameraOnce() {
        assertEquals("Front Right camera", cam("Front Right", "", "", "").label());
        assertEquals("Garden Camera", cam("Garden Camera", "", "", "").label());
        assertEquals("Tapo camera", TapoCameras.label(" "));
    }

    @Test public void configCamerasAreRead() throws Exception {
        JSONObject theme = new JSONObject("{\"tapo_cameras\": ["
                + "{\"name\": \"Front Right\", \"host\": \"192.168.1.50\", \"user\": \"watcher\", \"password\": \"secret1\"},"
                + "{\"name\": \"Garden\"},"
                + "{\"ip\": \"rtsp://192.168.1.51/stream1\", \"username\": \"w2\", \"password\": \"s2\"},"
                + "{}, 7]}");
        List<TapoCameras.Cam> l = TapoCameras.fromConfig(theme);
        assertEquals(3, l.size());
        assertEquals("Front Right", l.get(0).name);
        assertTrue(l.get(0).ready());
        assertTrue(l.get(0).fromConfig);
        assertEquals("Garden", l.get(1).name);
        assertFalse(l.get(1).ready());
        assertEquals("Tapo", l.get(2).name);
        assertEquals("192.168.1.51", l.get(2).host);
        assertEquals("w2", l.get(2).user);
        assertTrue(TapoCameras.fromConfig(null).isEmpty());
        assertTrue(TapoCameras.fromConfig(new JSONObject("{}")).isEmpty());
    }

    @Test public void prefsRoundTripAndLeaveConfigOut() {
        List<TapoCameras.Cam> l = new ArrayList<>();
        l.add(cam("Front Right", "192.168.1.50", "watcher", "p\"w"));
        l.add(new TapoCameras.Cam("From config", "192.168.1.51", "u", "p", true));
        List<TapoCameras.Cam> back = TapoCameras.fromPrefs(TapoCameras.toPrefs(l));
        assertEquals(1, back.size());
        assertEquals("p\"w", back.get(0).password);
        assertFalse(back.get(0).fromConfig);
        assertTrue(TapoCameras.fromPrefs("not json").isEmpty());
        assertTrue(TapoCameras.fromPrefs(null).isEmpty());
    }

    @Test public void theTvsOwnWinOverConfigOfTheSameName() {
        List<TapoCameras.Cam> prefs = Arrays.asList(cam("Front Right", "192.168.1.60", "tv", "tvpw"));
        List<TapoCameras.Cam> config = Arrays.asList(
                new TapoCameras.Cam("front right", "192.168.1.50", "cfg", "cfgpw", true),
                new TapoCameras.Cam("Garden", "192.168.1.51", "cfg", "cfgpw", true));
        List<TapoCameras.Cam> all = TapoCameras.merge(prefs, config, Collections.emptyList());
        assertEquals(2, all.size());
        assertEquals("192.168.1.60", all.get(0).host);
        assertEquals("Garden", all.get(1).name);
    }

    @Test public void theThemesOrderComesFirst() {
        List<TapoCameras.Cam> prefs = Arrays.asList(cam("Drive", "192.168.1.52", "u", "p"), cam("Front Right", "192.168.1.50", "u", "p"));
        List<TapoCameras.Cam> all = TapoCameras.merge(prefs, Collections.emptyList(), Arrays.asList("Back Door", "Front Right"));
        assertEquals("Front Right", all.get(0).name);
        assertEquals("Drive", all.get(1).name);
    }

    @Test public void putReplacesRenamesOrAdds() {
        List<TapoCameras.Cam> l = Arrays.asList(cam("A", "192.168.1.50", "u", "p"), cam("B", "192.168.1.51", "u", "p"));
        List<TapoCameras.Cam> renamed = TapoCameras.put(l, "A", cam("Porch", "192.168.1.50", "u", "p2"));
        assertEquals(2, renamed.size());
        assertEquals("Porch", renamed.get(0).name);
        assertEquals("B", renamed.get(1).name);
        List<TapoCameras.Cam> added = TapoCameras.put(l, null, cam("C", "192.168.1.53", "u", "p"));
        assertEquals(3, added.size());
        assertEquals("C", added.get(2).name);
        List<TapoCameras.Cam> same = TapoCameras.put(l, null, cam("b", "192.168.1.54", "u", "p"));
        assertEquals(2, same.size());
        assertEquals("192.168.1.54", same.get(1).host);
        assertEquals(1, TapoCameras.remove(l, " a ").size());
    }

    @Test public void theFirstCameraForTheControlCentre() {
        List<TapoCameras.Cam> tapo = Arrays.asList(cam("Front Right", "192.168.1.50", "u", "p"), cam("Drive", "192.168.1.52", "u", "p"));
        assertSame(tapo.get(0), TapoCameras.first(tapo, Collections.emptyList(), false));
        assertNull(TapoCameras.first(tapo, Collections.emptyList(), true));
        assertNull(TapoCameras.first(tapo, Arrays.asList("Back Door"), true));
        assertSame(tapo.get(1), TapoCameras.first(tapo, Arrays.asList("drive", "Front Right"), true));
        assertNull(TapoCameras.first(Collections.emptyList(), Collections.emptyList(), false));
    }

    @Test public void troubleIsSortedFromWhatThePlayerSaid() {
        assertEquals(TapoCameras.AUTH, TapoCameras.kind("ERROR_CODE_IO_UNSPECIFIED | RtspPlaybackException: DESCRIBE 401"));
        assertEquals(TapoCameras.NO_STREAM, TapoCameras.kind("ERROR_CODE_IO_UNSPECIFIED | RtspPlaybackException: DESCRIBE 404"));
        assertEquals(TapoCameras.REFUSED, TapoCameras.kind("x | ConnectException: failed to connect to /192.168.1.50 (port 554): connect failed: ECONNREFUSED (Connection refused)"));
        assertEquals(TapoCameras.UNREACHABLE, TapoCameras.kind("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED | SocketTimeoutException: failed to connect to /192.168.1.50 (port 554) after 8000ms"));
        assertEquals(TapoCameras.UNREACHABLE, TapoCameras.kind("x | ConnectException: failed to connect: EHOSTUNREACH (No route to host)"));
        assertEquals(TapoCameras.PLAYBACK, TapoCameras.kind("ERROR_CODE_DECODER_INIT_FAILED | MediaCodecRenderer$DecoderInitializationException: x"));
        assertEquals(TapoCameras.OTHER, TapoCameras.kind("ERROR_CODE_UNSPECIFIED | IllegalStateException: null"));
        assertEquals(TapoCameras.OTHER, TapoCameras.kind(null));
    }

    @Test public void troubleHasWordsAndChecks() {
        assertEquals("Front Right camera turned down the password", TapoCameras.title(TapoCameras.AUTH, "Front Right"));
        assertEquals("Can't reach Front Right camera", TapoCameras.title(TapoCameras.UNREACHABLE, "Front Right"));
        assertTrue(TapoCameras.checks(TapoCameras.AUTH, "192.168.1.50").get(0).contains("Camera Account"));
        assertTrue(TapoCameras.checks(TapoCameras.UNREACHABLE, "192.168.1.50").get(1).contains("192.168.1.50"));
        assertTrue(TapoCameras.checks(TapoCameras.REFUSED, "192.168.1.50").get(0).contains("Privacy mode"));
        for (int k = TapoCameras.AUTH; k <= TapoCameras.OTHER; k++) {
            assertNotNull(TapoCameras.title(k, "Garden"));
            assertFalse(TapoCameras.checks(k, "192.168.1.50").isEmpty());
        }
    }
}
