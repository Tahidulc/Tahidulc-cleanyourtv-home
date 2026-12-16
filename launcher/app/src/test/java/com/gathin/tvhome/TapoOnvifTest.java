package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** The ONVIF envelopes and answers the motion alerts and the camera's moves use (TapoOnvif), with made-up accounts. */
public class TapoOnvifTest {
    private static final byte[] NONCE = new byte[16];
    static {
        for (int i = 0; i < NONCE.length; i++) NONCE[i] = (byte) i;
    }
    private static final String CREATED = "2026-01-02T03:04:05Z";

    // ---- the account -------------------------------------------------------------------------------------------------

    @Test public void createdIsUtcToTheSecond() {
        assertEquals(CREATED, TapoOnvif.created(1767323045_000L));
    }

    @Test public void theDigestIsSha1OfNonceTimeAndPassword() {
        // Base64(SHA-1(00..0f + "2026-01-02T03:04:05Z" + "made-up-1")), worked out apart from the launcher.
        assertEquals("f74x1O1+kJnOFzZSW+3TsCSO+n0=", TapoOnvif.digest(NONCE, CREATED, "made-up-1"));
    }

    @Test public void theSecurityHeaderCarriesTheDigestNeverThePassword() {
        String s = TapoOnvif.security("watch<er>", "made-up-1", NONCE, CREATED);
        assertTrue(s.contains("<wsse:Username>watch&lt;er&gt;</wsse:Username>"));
        assertTrue(s.contains(">f74x1O1+kJnOFzZSW+3TsCSO+n0=</wsse:Password>"));
        assertTrue(s.contains(">AAECAwQFBgcICQoLDA0ODw==</wsse:Nonce>"));
        assertTrue(s.contains("<wsu:Created>" + CREATED + "</wsu:Created>"));
        assertTrue(s.contains("#PasswordDigest"));
        assertFalse(s.contains("made-up-1"));
    }

    @Test public void theAddresses() {
        assertEquals("http://192.168.1.50:2020/onvif/device_service", TapoOnvif.deviceUrl("192.168.1.50"));
        assertEquals("http://192.168.1.50:2020/onvif/device_service", TapoOnvif.deviceUrl("192.168.1.50:554"));
        assertEquals("http://192.168.1.50:2020/onvif/service", TapoOnvif.defaultEventsUrl("192.168.1.50"));
    }

    // ---- the envelopes -----------------------------------------------------------------------------------------------

    @Test public void theEnvelopesAreSoap12() throws Exception {
        String sec = TapoOnvif.security("watcher", "made-up-1", NONCE, CREATED);
        String[] all = {
                TapoOnvif.getSystemDateAndTime(), TapoOnvif.getCapabilities(sec), TapoOnvif.createPullPoint(sec, 600),
                TapoOnvif.pullMessages(sec, "http://192.168.1.50:2020/event-1", 50, 10),
                TapoOnvif.renew(sec, "http://192.168.1.50:2020/event-1", 600),
                TapoOnvif.unsubscribe(sec, "http://192.168.1.50:2020/event-1"),
                TapoOnvif.getCapabilitiesAll(sec), TapoOnvif.getProfiles(sec),
                TapoOnvif.continuousMove(sec, "profile_1", 0.5f, -0.5f, 1), TapoOnvif.relativeMove(sec, "profile_1", -0.08f, 0f),
                TapoOnvif.stop(sec, "profile_1"),
        };
        for (String e : all) {
            assertTrue(e.contains("xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\""));
            TapoOnvif.parse(e); // well formed
        }
        assertFalse(all[0].contains("Security"));
    }

    @Test public void theSubscriptionAndItsPulls() {
        String sec = TapoOnvif.security("watcher", "made-up-1", NONCE, CREATED);
        assertTrue(TapoOnvif.createPullPoint(sec, 600).contains("<tev:InitialTerminationTime>PT600S</tev:InitialTerminationTime>"));
        String pull = TapoOnvif.pullMessages(sec, "http://192.168.1.50:2020/event-1", 50, 10);
        assertTrue(pull.contains("<tev:Timeout>PT50S</tev:Timeout><tev:MessageLimit>10</tev:MessageLimit>"));
        assertTrue(pull.contains(">http://www.onvif.org/ver10/events/wsdl/PullPointSubscription/PullMessagesRequest</wsa:Action>"));
        assertTrue(pull.contains(">http://192.168.1.50:2020/event-1</wsa:To>"));
        assertTrue(TapoOnvif.renew(sec, "x", 600).contains("<wsnt:TerminationTime>PT600S</wsnt:TerminationTime>"));
    }

    @Test public void theMoves() {
        String sec = TapoOnvif.security("watcher", "made-up-1", NONCE, CREATED);
        String c = TapoOnvif.continuousMove(sec, "profile_1", 0.5f, -0.5f, 1);
        assertTrue(c.contains("<tptz:ProfileToken>profile_1</tptz:ProfileToken>"));
        assertTrue(c.contains("<tt:PanTilt x=\"0.50\" y=\"-0.50\"/>"));
        assertTrue(c.contains("<tptz:Timeout>PT1S</tptz:Timeout>"));
        assertTrue(TapoOnvif.relativeMove(sec, "profile_1", -0.08f, 0f).contains("<tptz:Translation><tt:PanTilt x=\"-0.08\" y=\"0.00\"/>"));
        assertTrue(TapoOnvif.stop(sec, "profile_1").contains("<tptz:PanTilt>true</tptz:PanTilt><tptz:Zoom>false</tptz:Zoom>"));
    }

    // ---- the answers -------------------------------------------------------------------------------------------------

    private static String pull(String topic, String operation, String name, String value) {
        return "<?xml version=\"1.0\"?><env:Envelope xmlns:env=\"http://www.w3.org/2003/05/soap-envelope\""
                + " xmlns:wsnt=\"http://docs.oasis-open.org/wsn/b-2\" xmlns:tt=\"http://www.onvif.org/ver10/schema\""
                + " xmlns:tev=\"http://www.onvif.org/ver10/events/wsdl\" xmlns:tns1=\"http://www.onvif.org/ver10/topics\">"
                + "<env:Body><tev:PullMessagesResponse><tev:CurrentTime>2026-01-02T03:04:05Z</tev:CurrentTime>"
                + "<wsnt:NotificationMessage><wsnt:Topic Dialect=\"http://www.onvif.org/ver10/tev/topicExpression/ConcreteSet\">"
                + topic + "</wsnt:Topic><wsnt:Message><tt:Message UtcTime=\"2026-01-02T03:04:05Z\" PropertyOperation=\""
                + operation + "\"><tt:Source><tt:SimpleItem Name=\"VideoSourceConfigurationToken\" Value=\"vsconf\"/></tt:Source>"
                + "<tt:Data><tt:SimpleItem Name=\"" + name + "\" Value=\"" + value + "\"/></tt:Data></tt:Message></wsnt:Message>"
                + "</wsnt:NotificationMessage></tev:PullMessagesResponse></env:Body></env:Envelope>";
    }

    @Test public void isMotionTrueIsMotion() {
        List<TapoOnvif.Event> e = TapoOnvif.events(pull("tns1:RuleEngine/CellMotionDetector/Motion", "Changed", "IsMotion", "true"));
        assertEquals(1, e.size());
        assertEquals("tns1:RuleEngine/CellMotionDetector/Motion", e.get(0).topic);
        assertTrue(e.get(0).motion());
        assertEquals("motion", TapoOnvif.motion(e));
    }

    @Test public void isMotionFalseIsNot() {
        assertNull(TapoOnvif.motion(TapoOnvif.events(pull("tns1:RuleEngine/CellMotionDetector/Motion", "Changed", "IsMotion", "false"))));
    }

    @Test public void theStateAtSubscribingIsNotNews() {
        assertNull(TapoOnvif.motion(TapoOnvif.events(pull("tns1:RuleEngine/CellMotionDetector/Motion", "Initialized", "IsMotion", "true"))));
    }

    @Test public void peopleDetectionIsAPerson() {
        assertEquals("person", TapoOnvif.motion(TapoOnvif.events(
                pull("tns1:RuleEngine/PeopleDetector/People", "Changed", "IsPeople", "true"))));
        assertEquals("person", TapoOnvif.motion(TapoOnvif.events(
                pull("tns1:RuleEngine/TPSmartEventDetector/TPSmartEvent", "Changed", "IsPeople", "1"))));
    }

    @Test public void tamperAndSoundAreNotMovement() {
        assertNull(TapoOnvif.motion(TapoOnvif.events(pull("tns1:RuleEngine/TamperDetector/Tamper", "Changed", "IsTamper", "true"))));
        assertNull(TapoOnvif.motion(TapoOnvif.events(pull("tns1:AudioAnalytics/Audio/DetectedSound", "Changed", "IsSoundDetected", "true"))));
    }

    @Test public void anEmptyOrBrokenPullHasNoEvents() {
        assertTrue(TapoOnvif.events("<x/>").isEmpty());
        assertTrue(TapoOnvif.events("not xml").isEmpty());
    }

    @Test public void theSubscriptionsAddress() {
        String xml = "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:tev=\"http://www.onvif.org/ver10/events/wsdl\""
                + " xmlns:wsa=\"http://www.w3.org/2005/08/addressing\"><s:Body><tev:CreatePullPointSubscriptionResponse>"
                + "<tev:SubscriptionReference><wsa:Address>http://192.168.1.50:1024/event-0_1024</wsa:Address></tev:SubscriptionReference>"
                + "</tev:CreatePullPointSubscriptionResponse></s:Body></s:Envelope>";
        assertEquals("http://192.168.1.50:1024/event-0_1024", TapoOnvif.subscriptionAddress(xml));
        assertNull(TapoOnvif.subscriptionAddress("<x/>"));
    }

    private static final String CAPS_PTZ = "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\""
            + " xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\" xmlns:tt=\"http://www.onvif.org/ver10/schema\"><s:Body>"
            + "<tds:GetCapabilitiesResponse><tds:Capabilities>"
            + "<tt:Device><tt:XAddr>http://192.168.1.50:2020/onvif/device_service</tt:XAddr></tt:Device>"
            + "<tt:Events><tt:XAddr>http://192.168.1.50:2020/onvif/service</tt:XAddr></tt:Events>"
            + "<tt:Media><tt:XAddr>http://192.168.1.50:2020/onvif/service</tt:XAddr></tt:Media>"
            + "<tt:PTZ><tt:XAddr>http://192.168.1.50:2020/onvif/ptz</tt:XAddr></tt:PTZ>"
            + "</tds:Capabilities></tds:GetCapabilitiesResponse></s:Body></s:Envelope>";

    @Test public void theCapabilities() {
        assertEquals("http://192.168.1.50:2020/onvif/service", TapoOnvif.eventsAddress(CAPS_PTZ));
        assertEquals("http://192.168.1.50:2020/onvif/service", TapoOnvif.mediaAddress(CAPS_PTZ));
        assertEquals("http://192.168.1.50:2020/onvif/ptz", TapoOnvif.ptzAddress(CAPS_PTZ));
        // A fixed camera has no PTZ capability.
        assertNull(TapoOnvif.ptzAddress(CAPS_PTZ.replace("<tt:PTZ><tt:XAddr>http://192.168.1.50:2020/onvif/ptz</tt:XAddr></tt:PTZ>", "")));
    }

    private static String profiles(boolean ptz) {
        return "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:trt=\"http://www.onvif.org/ver10/media/wsdl\""
                + " xmlns:tt=\"http://www.onvif.org/ver10/schema\"><s:Body><trt:GetProfilesResponse>"
                + "<trt:Profiles fixed=\"true\" token=\"profile_1\"><tt:Name>mainStream</tt:Name>"
                + (ptz ? "<tt:PTZConfiguration token=\"PTZConfigurationToken\"><tt:Name>PTZ</tt:Name></tt:PTZConfiguration>" : "")
                + "</trt:Profiles><trt:Profiles fixed=\"true\" token=\"profile_2\"><tt:Name>minorStream</tt:Name></trt:Profiles>"
                + "</trt:GetProfilesResponse></s:Body></s:Envelope>";
    }

    @Test public void theProfileToMoveWith() {
        assertEquals("profile_1", TapoOnvif.ptzProfile(profiles(true)));
        assertNull(TapoOnvif.ptzProfile(profiles(false)));
        assertNull(TapoOnvif.ptzProfile("broken"));
    }

    @Test public void theCamerasClock() {
        String xml = "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:tds=\"http://www.onvif.org/ver10/device/wsdl\""
                + " xmlns:tt=\"http://www.onvif.org/ver10/schema\"><s:Body><tds:GetSystemDateAndTimeResponse><tds:SystemDateAndTime>"
                + "<tt:UTCDateTime><tt:Time><tt:Hour>3</tt:Hour><tt:Minute>4</tt:Minute><tt:Second>5</tt:Second></tt:Time>"
                + "<tt:Date><tt:Year>2026</tt:Year><tt:Month>1</tt:Month><tt:Day>2</tt:Day></tt:Date></tt:UTCDateTime>"
                + "</tds:SystemDateAndTime></tds:GetSystemDateAndTimeResponse></s:Body></s:Envelope>";
        assertEquals(1767323045_000L, TapoOnvif.cameraTime(xml));
        assertEquals(-1L, TapoOnvif.cameraTime("<x/>"));
    }

    private static String fault(String code) {
        return "<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:ter=\"http://www.onvif.org/ver10/error\">"
                + "<s:Body><s:Fault><s:Code><s:Value>s:Sender</s:Value><s:Subcode><s:Value>" + code + "</s:Value></s:Subcode></s:Code>"
                + "<s:Reason><s:Text xml:lang=\"en\">refused</s:Text></s:Reason></s:Fault></s:Body></s:Envelope>";
    }

    @Test public void faultsAndRefusals() {
        assertEquals("s:Sender ter:NotAuthorized refused", TapoOnvif.fault(fault("ter:NotAuthorized")));
        assertNull(TapoOnvif.fault("<ok/>"));
        assertEquals(TapoRules.PASSWORD, TapoOnvif.refusal(400, fault("ter:NotAuthorized")));
        assertEquals(TapoRules.PASSWORD, TapoOnvif.refusal(401, ""));
        assertEquals(TapoRules.NO_EVENTS, TapoOnvif.refusal(400, fault("ter:ActionNotSupported")));
        assertEquals(TapoRules.NO_EVENTS, TapoOnvif.refusal(500, ""));
        assertFalse(new TapoOnvif.Answer(200, fault("ter:ActionNotSupported")).ok());
        assertTrue(new TapoOnvif.Answer(200, "<ok/>").ok());
    }
}
