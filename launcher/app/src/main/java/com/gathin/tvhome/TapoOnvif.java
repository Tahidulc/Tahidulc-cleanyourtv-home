package com.gathin.tvhome;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The little of ONVIF the motion alerts need, spoken to a Tapo camera on its ONVIF port (2020) with the same Camera
 * Account as its live view: the camera's clock (so the password's digest is not refused for a TV clock a little out),
 * where its events are, a PullPoint subscription, its messages long-polled, renewed and ended. SOAP 1.2 over plain
 * HTTP on the home network, the account sent as a WS-Security UsernameToken digest (never the password itself).
 *
 * The envelopes and the reading of the answers are plain functions (TapoOnvifTest); post() is the only network part.
 * Nothing here logs: the caller logs the host and what happened, never the account.
 */
final class TapoOnvif {
    static final int PORT = 2020;

    static final String SOAP = "http://www.w3.org/2003/05/soap-envelope";
    static final String WSSE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";
    static final String WSU = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd";
    static final String DIGEST = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest";
    static final String BASE64 = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary";
    static final String WSA = "http://www.w3.org/2005/08/addressing";
    static final String TEV = "http://www.onvif.org/ver10/events/wsdl";
    static final String TDS = "http://www.onvif.org/ver10/device/wsdl";
    static final String WSNT = "http://docs.oasis-open.org/wsn/b-2";
    static final String TRT = "http://www.onvif.org/ver10/media/wsdl";
    static final String TPTZ = "http://www.onvif.org/ver20/ptz/wsdl";
    static final String TT = "http://www.onvif.org/ver10/schema";

    static final String ACT_TIME = TDS + "/GetSystemDateAndTime";
    static final String ACT_CAPS = TDS + "/GetCapabilities";
    static final String ACT_CREATE = TEV + "/EventPortType/CreatePullPointSubscriptionRequest";
    static final String ACT_PULL = TEV + "/PullPointSubscription/PullMessagesRequest";
    static final String ACT_RENEW = "http://docs.oasis-open.org/wsn/bw-2/SubscriptionManager/RenewRequest";
    static final String ACT_UNSUBSCRIBE = "http://docs.oasis-open.org/wsn/bw-2/SubscriptionManager/UnsubscribeRequest";
    static final String ACT_PROFILES = TRT + "/GetProfiles";
    static final String ACT_CONTINUOUS = TPTZ + "/ContinuousMove";
    static final String ACT_RELATIVE = TPTZ + "/RelativeMove";
    static final String ACT_STOP = TPTZ + "/Stop";

    private TapoOnvif() { }

    // ---- where -------------------------------------------------------------------------------------------------------

    /** The camera's address without the RTSP port a custom one may carry ("192.168.1.50:8554" is 192.168.1.50). */
    static String bareHost(String host) {
        if (host == null) return "";
        String h = host.trim();
        int colon = h.lastIndexOf(':');
        return colon > 0 && h.indexOf(':') == colon ? h.substring(0, colon) : h;
    }

    static String deviceUrl(String host) {
        return "http://" + bareHost(host) + ":" + PORT + "/onvif/device_service";
    }

    /** Where Tapo's events are when the camera does not say: its one ONVIF service address. */
    static String defaultEventsUrl(String host) {
        return "http://" + bareHost(host) + ":" + PORT + "/onvif/service";
    }

    // ---- the account -------------------------------------------------------------------------------------------------

    /** The time as the UsernameToken carries it: UTC, to the second. */
    static String created(long utcMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(utcMs));
    }

    /** WS-Security's PasswordDigest: Base64(SHA-1(nonce + created + password)). */
    static String digest(byte[] nonce, String created, String password) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-1");
            sha.update(nonce);
            sha.update(created.getBytes(StandardCharsets.UTF_8));
            sha.update(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sha.digest());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The Security header with the account as a digest, for this nonce and time. */
    static String security(String user, String password, byte[] nonce, String created) {
        return "<wsse:Security s:mustUnderstand=\"1\" xmlns:wsse=\"" + WSSE + "\" xmlns:wsu=\"" + WSU + "\">"
                + "<wsse:UsernameToken>"
                + "<wsse:Username>" + escape(user) + "</wsse:Username>"
                + "<wsse:Password Type=\"" + DIGEST + "\">" + digest(nonce, created, password) + "</wsse:Password>"
                + "<wsse:Nonce EncodingType=\"" + BASE64 + "\">" + Base64.getEncoder().encodeToString(nonce) + "</wsse:Nonce>"
                + "<wsu:Created>" + created + "</wsu:Created>"
                + "</wsse:UsernameToken></wsse:Security>";
    }

    /**
     * The same account digest made as small as it can be (no mustUnderstand, no Nonce encoding attribute, which is
     * base64 by default): a Tapo's event server on its own port drops a request much past 1 KB without an answer.
     */
    static String compactSecurity(String user, String password, byte[] nonce, String created) {
        return "<Security xmlns=\"" + WSSE + "\"><UsernameToken>"
                + "<Username>" + escape(user) + "</Username>"
                + "<Password Type=\"" + DIGEST + "\">" + digest(nonce, created, password) + "</Password>"
                + "<Nonce>" + Base64.getEncoder().encodeToString(nonce) + "</Nonce>"
                + "<Created xmlns=\"" + WSU + "\">" + created + "</Created>"
                + "</UsernameToken></Security>";
    }

    /** A pull as small as it can be: no XML declaration, no addressing, the compact digest. */
    static String compactPull(String security, int timeoutS, int limit) {
        return "<s:Envelope xmlns:s=\"" + SOAP + "\"><s:Header>" + security + "</s:Header><s:Body>"
                + "<PullMessages xmlns=\"" + TEV + "\"><Timeout>PT" + timeoutS + "S</Timeout><MessageLimit>" + limit
                + "</MessageLimit></PullMessages></s:Body></s:Envelope>";
    }

    /** WS-Addressing's Action and To, which a subscription's own address wants. */
    static String addressing(String action, String to) {
        return "<wsa:Action xmlns:wsa=\"" + WSA + "\">" + action + "</wsa:Action>"
                + "<wsa:To xmlns:wsa=\"" + WSA + "\">" + escape(to) + "</wsa:To>";
    }

    static String envelope(String header, String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<s:Envelope xmlns:s=\"" + SOAP + "\">"
                + (header == null || header.isEmpty() ? "" : "<s:Header>" + header + "</s:Header>")
                + "<s:Body>" + body + "</s:Body></s:Envelope>";
    }

    static String escape(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&apos;"); break;
                default: b.append(ch);
            }
        }
        return b.toString();
    }

    // ---- the requests ------------------------------------------------------------------------------------------------

    /** The camera's clock, asked without the account (ONVIF allows it), to put the TV's in step for the digest. */
    static String getSystemDateAndTime() {
        return envelope(null, "<tds:GetSystemDateAndTime xmlns:tds=\"" + TDS + "\"/>");
    }

    /** Where the camera's events service is (its Events capability). */
    static String getCapabilities(String security) {
        return envelope(security, "<tds:GetCapabilities xmlns:tds=\"" + TDS + "\"><tds:Category>Events</tds:Category></tds:GetCapabilities>");
    }

    /** A PullPoint subscription for every event, kept for seconds unless renewed. */
    static String createPullPoint(String security, int seconds) {
        return envelope(security, "<tev:CreatePullPointSubscription xmlns:tev=\"" + TEV + "\">"
                + "<tev:InitialTerminationTime>PT" + seconds + "S</tev:InitialTerminationTime>"
                + "</tev:CreatePullPointSubscription>");
    }

    /** The messages since the last pull, the camera holding the answer up to timeout seconds until one comes. */
    static String pullMessages(String security, String to, int timeoutS, int limit) {
        return pullMessages(security, true, to, timeoutS, limit);
    }

    /** The pull with or without WS-Addressing (some cameras close on one or the other); security may be "". */
    static String pullMessages(String security, boolean addressed, String to, int timeoutS, int limit) {
        return envelope((security == null ? "" : security) + (addressed ? addressing(ACT_PULL, to) : ""), "<tev:PullMessages xmlns:tev=\"" + TEV + "\">"
                + "<tev:Timeout>PT" + timeoutS + "S</tev:Timeout><tev:MessageLimit>" + limit + "</tev:MessageLimit>"
                + "</tev:PullMessages>");
    }

    static String renew(String security, String to, int seconds) {
        return envelope(security + addressing(ACT_RENEW, to), "<wsnt:Renew xmlns:wsnt=\"" + WSNT + "\">"
                + "<wsnt:TerminationTime>PT" + seconds + "S</wsnt:TerminationTime></wsnt:Renew>");
    }

    static String unsubscribe(String security, String to) {
        return envelope(security + addressing(ACT_UNSUBSCRIBE, to), "<wsnt:Unsubscribe xmlns:wsnt=\"" + WSNT + "\"/>");
    }

    // ---- moving the camera (PTZ) -------------------------------------------------------------------------------------

    /** Every capability (Media and PTZ among them): where to ask for the profiles and where to send the moves. */
    static String getCapabilitiesAll(String security) {
        return envelope(security, "<tds:GetCapabilities xmlns:tds=\"" + TDS + "\"><tds:Category>All</tds:Category></tds:GetCapabilities>");
    }

    static String getProfiles(String security) {
        return envelope(security, "<trt:GetProfiles xmlns:trt=\"" + TRT + "\"/>");
    }

    /** A number as ONVIF writes it: a dot, at most two decimals, whatever the TV's language. */
    static String num(float v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /**
     * Pan and tilt at a speed (-1 to 1 each; x right, y up) until Stop, or for timeoutS seconds at most: a Stop lost
     * on the way never leaves the camera turning.
     */
    static String continuousMove(String security, String token, float x, float y, int timeoutS) {
        return envelope(security, "<tptz:ContinuousMove xmlns:tptz=\"" + TPTZ + "\" xmlns:tt=\"" + TT + "\">"
                + "<tptz:ProfileToken>" + escape(token) + "</tptz:ProfileToken>"
                + "<tptz:Velocity><tt:PanTilt x=\"" + num(x) + "\" y=\"" + num(y) + "\"/></tptz:Velocity>"
                + "<tptz:Timeout>PT" + timeoutS + "S</tptz:Timeout>"
                + "</tptz:ContinuousMove>");
    }

    /** One step of pan and tilt (a share of the whole range, -1 to 1 each), for cameras without ContinuousMove. */
    static String relativeMove(String security, String token, float x, float y) {
        return envelope(security, "<tptz:RelativeMove xmlns:tptz=\"" + TPTZ + "\" xmlns:tt=\"" + TT + "\">"
                + "<tptz:ProfileToken>" + escape(token) + "</tptz:ProfileToken>"
                + "<tptz:Translation><tt:PanTilt x=\"" + num(x) + "\" y=\"" + num(y) + "\"/></tptz:Translation>"
                + "</tptz:RelativeMove>");
    }

    static String stop(String security, String token) {
        return envelope(security, "<tptz:Stop xmlns:tptz=\"" + TPTZ + "\">"
                + "<tptz:ProfileToken>" + escape(token) + "</tptz:ProfileToken>"
                + "<tptz:PanTilt>true</tptz:PanTilt><tptz:Zoom>false</tptz:Zoom></tptz:Stop>");
    }

    /** The PTZ service's address in GetCapabilities' answer; null when the camera has none (a fixed camera). */
    static String ptzAddress(String xml) {
        return capability(xml, "PTZ");
    }

    /** The media service's address in GetCapabilities' answer; null without one. */
    static String mediaAddress(String xml) {
        return capability(xml, "Media");
    }

    private static String capability(String xml, String which) {
        try {
            Element caps = first(parse(xml), "Capabilities");
            if (caps == null) return null;
            for (Node n = caps.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n.getNodeType() != Node.ELEMENT_NODE || !which.equals(n.getLocalName())) continue;
                String a = text(n, "XAddr");
                return a == null || a.isEmpty() ? null : a;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The profile to move with: the first one with a PTZ configuration (the camera can turn); null when none has one,
     * as on a fixed camera.
     */
    static String ptzProfile(String xml) {
        try {
            for (Element p : all(parse(xml), "Profiles")) {
                if (first(p, "PTZConfiguration") != null && !p.getAttribute("token").isEmpty()) return p.getAttribute("token");
            }
        } catch (Exception ignored) { }
        return null;
    }

    // ---- the answers -------------------------------------------------------------------------------------------------

    /** One event from a pull: its topic, whether it is news (Changed) or the state at subscribing (Initialized), its data. */
    static final class Event {
        final String topic, operation;
        final List<String[]> data = new ArrayList<>();

        Event(String topic, String operation) {
            this.topic = topic == null ? "" : topic.trim();
            this.operation = operation == null ? "" : operation;
        }

        /** "person" for people detection, "motion" for any other movement; null when this is no movement at all. */
        String kind() {
            String t = topic.toLowerCase(Locale.ROOT);
            if (t.contains("tamper") || t.contains("audio") || t.contains("sound")) return null;
            boolean movement = t.contains("motion") || t.contains("people") || t.contains("person") || t.contains("human")
                    || t.contains("tpsmartevent") || t.contains("fielddetector") || t.contains("linedetector")
                    || t.contains("intrusion") || t.contains("vehicle") || t.contains("pet");
            if (!movement) return null;
            if (t.contains("people") || t.contains("person") || t.contains("human")) return "person";
            for (String[] d : data) {
                String v = (d[0] + " " + d[1]).toLowerCase(Locale.ROOT);
                if (v.contains("people") || v.contains("person") || v.contains("human")) return "person";
            }
            return "motion";
        }

        /** Movement now: one of its data's yes/no items says yes (IsMotion, IsPeople, IsTPSmartEvent, State...). */
        boolean active() {
            for (String[] d : data) {
                String v = d[1].trim().toLowerCase(Locale.ROOT);
                if (v.equals("true") || v.equals("1")) return true;
            }
            return false;
        }

        /** News of movement: active, and not merely the state the camera was in when the subscription began. */
        boolean motion() {
            return kind() != null && active() && !"initialized".equalsIgnoreCase(operation);
        }
    }

    static Document parse(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        f.setExpandEntityReferences(false);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<Element> all(Node root, String local) {
        List<Element> out = new ArrayList<>();
        collect(root, local, out);
        return out;
    }

    private static void collect(Node n, String local, List<Element> out) {
        for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c.getNodeType() != Node.ELEMENT_NODE) continue;
            if (local.equals(c.getLocalName())) out.add((Element) c);
            collect(c, local, out);
        }
    }

    private static Element first(Node root, String local) {
        List<Element> l = all(root, local);
        return l.isEmpty() ? null : l.get(0);
    }

    private static String text(Node root, String local) {
        Element e = first(root, local);
        return e == null ? null : e.getTextContent().trim();
    }

    /** The events in a PullMessages answer (none for anything unreadable). */
    static List<Event> events(String xml) {
        List<Event> out = new ArrayList<>();
        try {
            Document d = parse(xml);
            for (Element m : all(d, "NotificationMessage")) {
                Element msg = null;
                Element wrap = first(m, "Message");
                // wsnt:Message holds tt:Message; the inner one has the attributes.
                if (wrap != null) {
                    Element inner = first(wrap, "Message");
                    msg = inner != null ? inner : wrap;
                }
                Event e = new Event(text(m, "Topic"), msg == null ? "" : msg.getAttribute("PropertyOperation"));
                Element data = msg == null ? null : first(msg, "Data");
                if (data != null) {
                    for (Element item : all(data, "SimpleItem")) {
                        e.data.add(new String[]{item.getAttribute("Name"), item.getAttribute("Value")});
                    }
                }
                out.add(e);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** The first movement among events that is news: "motion" or "person"; null for none. */
    static String motion(List<Event> events) {
        String kind = null;
        for (Event e : events) {
            if (!e.motion()) continue;
            String k = e.kind();
            if ("person".equals(k)) return k;
            kind = k;
        }
        return kind;
    }

    /** The subscription's own address, from CreatePullPointSubscription's answer; null without one. */
    static String subscriptionAddress(String xml) {
        try {
            Element ref = first(parse(xml), "SubscriptionReference");
            String a = ref == null ? null : text(ref, "Address");
            return a == null || a.isEmpty() ? null : a;
        } catch (Exception e) {
            return null;
        }
    }

    /** The events service's address in GetCapabilities' answer; null without one. */
    static String eventsAddress(String xml) {
        try {
            Element ev = first(parse(xml), "Events");
            String a = ev == null ? null : text(ev, "XAddr");
            return a == null || a.isEmpty() ? null : a;
        } catch (Exception e) {
            return null;
        }
    }

    /** The camera's clock in GetSystemDateAndTime's answer (its UTC time), as epoch ms; -1 when it says none. */
    static long cameraTime(String xml) {
        try {
            Element utc = first(parse(xml), "UTCDateTime");
            if (utc == null) return -1;
            Element date = first(utc, "Date"), time = first(utc, "Time");
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
            c.clear();
            c.set(Integer.parseInt(text(date, "Year")), Integer.parseInt(text(date, "Month")) - 1, Integer.parseInt(text(date, "Day")),
                    Integer.parseInt(text(time, "Hour")), Integer.parseInt(text(time, "Minute")), Integer.parseInt(text(time, "Second")));
            return c.getTimeInMillis();
        } catch (Exception e) {
            return -1;
        }
    }

    /** A SOAP fault's code and reason run together ("ter:NotAuthorized Sender not Authorized"); null when none. */
    static String fault(String xml) {
        if (xml == null || !xml.contains("Fault")) return null;
        try {
            Element f = first(parse(xml), "Fault");
            if (f == null) return null;
            StringBuilder b = new StringBuilder();
            for (Element v : all(f, "Value")) b.append(v.getTextContent().trim()).append(' ');
            for (Element t : all(f, "Text")) b.append(t.getTextContent().trim()).append(' ');
            return b.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Why a request was turned down, as TapoRules counts it: the account (HTTP 401, or a fault saying NotAuthorized)
     * or no events here (any other refusal); the caller treats a failed connection as UNREACHABLE.
     */
    static int refusal(int http, String body) {
        String f = fault(body);
        String s = ((f == null ? "" : f) + " " + http).toLowerCase(Locale.ROOT);
        if (http == 401 || s.contains("notauthorized") || s.contains("not authorized") || s.contains("authority")) return TapoRules.PASSWORD;
        return TapoRules.NO_EVENTS;
    }

    // ---- the network -------------------------------------------------------------------------------------------------

    /** An answer: its HTTP code and body. */
    static final class Answer {
        final int code;
        final String body;

        Answer(int code, String body) {
            this.code = code;
            this.body = body;
        }

        boolean ok() {
            return code >= 200 && code < 300 && fault(body) == null;
        }
    }

    /** The connection a long pull is waiting on, so it can be cut from another thread (stop). */
    interface Holder {
        void hold(java.net.Socket c);
    }

    /**
     * One SOAP request, straight to the camera (never through a proxy), answered within readMs. Plain HTTP/1.1 over a
     * socket: the camera speaks only plain HTTP on the home network, which Android's HTTP stack refuses for an app that
     * allows no cleartext (the launcher keeps that rule for everything else); a socket to the camera is not covered by it.
     */
    static Answer post(String url, String action, String envelope, int readMs, Holder holder) throws IOException {
        return post(url, action, envelope, readMs, holder, false);
    }

    /** The URL with its host hidden, for the log. */
    static String masked(String url) {
        try {
            URL u = new URL(url);
            return u.getProtocol() + "://<camera>" + (u.getPort() > 0 ? ":" + u.getPort() : "") + u.getFile();
        } catch (Exception e) {
            return "<unreadable address>";
        }
    }

    static Answer post(String url, String action, String envelope, int readMs, Holder holder, boolean http10) throws IOException {
        URL u = new URL(url);
        if (!"http".equalsIgnoreCase(u.getProtocol())) throw new IOException("not http: " + u.getProtocol());
        String host = u.getHost();
        int port = u.getPort() > 0 ? u.getPort() : 80;
        String path = u.getFile() == null || u.getFile().isEmpty() ? "/" : u.getFile();
        byte[] body = envelope.getBytes(StandardCharsets.UTF_8);
        java.net.Socket c = new java.net.Socket(Proxy.NO_PROXY);
        if (holder != null) holder.hold(c);
        try {
            c.connect(new java.net.InetSocketAddress(host, port), 5_000);
            c.setSoTimeout(readMs);
            String head = "POST " + path + (http10 ? " HTTP/1.0\r\n" : " HTTP/1.1\r\n")
                    + "Host: " + host + ":" + port + "\r\n"
                    + "Content-Type: application/soap+xml; charset=utf-8; action=\"" + action + "\"\r\n"
                    + "Content-Length: " + body.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream o = c.getOutputStream();
            // Head and body in one write (one packet where it fits): a Tapo's small event server reads the first
            // packet only, and a body that comes after it is answered with a 400 or the connection dropped.
            byte[] headBytes = head.getBytes(StandardCharsets.ISO_8859_1);
            byte[] all = new byte[headBytes.length + body.length];
            System.arraycopy(headBytes, 0, all, 0, headBytes.length);
            System.arraycopy(body, 0, all, headBytes.length, body.length);
            c.setTcpNoDelay(true);
            o.write(all);
            o.flush();
            InputStream in = new java.io.BufferedInputStream(c.getInputStream());
            String status = line(in);
            if (status == null || !status.trim().startsWith("HTTP/")) {
                throw new IOException(status == null ? "closed without an answer" : "not HTTP: " + (status.length() > 40 ? status.substring(0, 40) : status));
            }
            status = status.trim();
            String[] parts = status.split(" ");
            int code = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
            int length = -1;
            boolean chunked = false;
            for (String h; (h = line(in)) != null && !h.isEmpty(); ) {
                String l = h.toLowerCase(Locale.ROOT);
                if (l.startsWith("content-length:")) length = Integer.parseInt(h.substring(15).trim());
                else if (l.startsWith("transfer-encoding:") && l.contains("chunked")) chunked = true;
            }
            return new Answer(code, chunked ? chunks(in) : read(in, length));
        } finally {
            if (holder != null) holder.hold(null);
            try {
                c.close();
            } catch (IOException ignored) {
                // gone already
            }
        }
    }

    /** One header line (without its CR LF), or null at the end. */
    private static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        int ch;
        while ((ch = in.read()) != -1) {
            if (ch == '\n') return b.toString();
            if (ch != '\r') b.append((char) ch);
            if (b.length() > 8192) throw new IOException("header too long");
        }
        return b.length() == 0 ? null : b.toString();
    }

    private static String chunks(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (String size; (size = line(in)) != null; ) {
            int semi = size.indexOf(';');
            int n = Integer.parseInt((semi >= 0 ? size.substring(0, semi) : size).trim(), 16);
            if (n == 0) break;
            byte[] buf = new byte[n];
            int got = 0;
            while (got < n) {
                int r = in.read(buf, got, n - got);
                if (r < 0) throw new IOException("chunk cut short");
                got += r;
            }
            b.write(buf, 0, n);
            line(in);
            if (b.size() > 256 * 1024) break;
        }
        return b.toString("UTF-8");
    }

    private static String read(InputStream i, int length) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        // An answer is a few KB; a camera that keeps talking is cut off at 256 KB.
        while ((length < 0 || b.size() < length) && (n = i.read(buf)) > 0 && b.size() < 256 * 1024) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }
}
