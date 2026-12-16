package com.gathin.tvhome;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Talking through a Tapo camera from the TV: the TV's microphone, 8 kHz mono, sent as G.711 A-law to the camera's
 * speaker, walkie-talkie style, all on the home network straight to the camera (nothing goes to TP-Link's cloud).
 *
 * Tapo cameras take sound only on their own protocol, an HTTP multipart stream on port 8800, signed in with the TP-Link
 * account's password (hashed), not with the Camera Account. The part of it used here is reimplemented from go2rtc's
 * pkg/tapo (client.go, backchannel.go), pkg/mpegts (muxer.go, checksum.go) and pkg/pcm (pcma.go):
 * https://github.com/AlexxIT/go2rtc, MIT licence, Copyright (c) 2022 Alexey Khit. As there:
 *  - POST /stream with "Content-Type: multipart/mixed; boundary=--client-stream-boundary--"; the camera answers 401
 *    with a Digest challenge, and the request is sent again on the same connection with HTTP Digest (MD5, qop) for the
 *    user "admin" and, as the password, the TP-Link password's SHA-256 in upper-case hex when the challenge says
 *    encrypt_type="3", else its MD5;
 *  - a JSON part {"params":{"talk":{"mode":"aec"},"method":"get"},"seq":3,"type":"request"} whose answer (a part
 *    after "--device-stream-boundary--") holds the session_id;
 *  - then "audio/mp2t" parts (X-If-Encrypt: 0, X-Session-Id), the first the MPEG-TS header (PAT and PMT with the
 *    Tapo A-law stream type 0x90), each next one PES packets of A-law at a 90 kHz PTS.
 * The stream's own decryption (Key-Exchange) is not needed for talking and is not here.
 *
 * The pure parts (hashes, Digest header, parts, muxer, A-law, the microphone's order) are static and tested
 * (TapoTalkTest) against values go2rtc's own code gives; the rest runs on one thread while talking. Logs say only what
 * kind of failure it was: never the password, a hash of it, the session or the address with an account.
 */
final class TapoTalk {
    private static final String TAG = "TvHome.Tapo";
    static final int PORT = 8800, RATE = 8000, CHUNK = 160; // 20 ms of 8 kHz
    /** Talking stops by itself after this long. */
    static final long MAX_MS = 60_000L;

    /** Why talking stopped. */
    static final int DONE = 0, NO_MIC = 1, UNREACHABLE = 2, REFUSED = 3, OTHER = 4;

    interface Listener {
        /** The camera took the talk: the TV's voice goes to it now. */
        void talking();

        /** How loud, 0 to 1, a few times a second. */
        void level(float level);

        /** It ended (DONE when stopped, else why). Main thread. */
        void ended(int why);
    }

    // ---- the microphone --------------------------------------------------------------------------------------------

    /**
     * The microphone sources to try, in order: the one made for calls (echo cancelled, as the camera's "aec" mode
     * expects), the plain microphone, then the one for voice search, which some TV remotes' microphones answer to.
     */
    static final int[] SOURCES = {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
    };
    /** The rates to ask for, 8 kHz first; a higher one is brought down to 8 kHz (every n-th average). */
    static final int[] RATES = {8000, 16000, 48000};

    /** samples at rate brought down to 8 kHz, averaged in steps of rate / 8000; returns how many there are now. */
    static int downsample(short[] in, int n, int rate, short[] out) {
        int step = Math.max(1, rate / RATE);
        int m = 0;
        for (int i = 0; i + step <= n; i += step) {
            int sum = 0;
            for (int k = 0; k < step; k++) sum += in[i + k];
            out[m++] = (short) (sum / step);
        }
        return m;
    }

    /** How loud a chunk is, 0 to 1 (its RMS, scaled so speech fills the meter). */
    static float level(short[] pcm, int n) {
        if (n <= 0) return 0f;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) pcm[i] * pcm[i];
        double rms = Math.sqrt(sum / n) / 32768.0;
        return (float) Math.min(1.0, rms * 4.0);
    }

    // ---- G.711 A-law (go2rtc pkg/pcm PCMtoPCMA) --------------------------------------------------------------------

    static byte alaw(short sample) {
        int pcm = sample;
        int a = 0;
        if (pcm < 0) {
            pcm = -Math.max(pcm, -32767);
            a = 0x80;
        }
        if (pcm > 0x7FFF) pcm = 0x7FFF;
        int exponent = 7;
        for (int mask = 0x4000; (pcm & mask) == 0 && exponent > 0; mask >>= 1) exponent--;
        if (exponent == 0) a |= (pcm >> 4) & 0x0F;
        else a |= (exponent << 4) | ((pcm >> (exponent + 3)) & 0x0F);
        return (byte) (a ^ 0xD5);
    }

    static byte[] alaw(short[] pcm, int n) {
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) out[i] = alaw(pcm[i]);
        return out;
    }

    // ---- signing in (go2rtc pkg/tapo dial) -------------------------------------------------------------------------

    static String hex(byte[] b, boolean upper) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format(Locale.ROOT, upper ? "%02X" : "%02x", x & 0xFF));
        return s.toString();
    }

    private static byte[] hash(String algorithm, String s) {
        try {
            return MessageDigest.getInstance(algorithm).digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The password the camera expects for "admin": the TP-Link password's SHA-256 (encrypt_type 3) or MD5, upper hex. */
    static String cameraPassword(String cloud, String challenge) {
        boolean sha = challenge != null && challenge.contains("encrypt_type=\"3\"");
        return hex(hash(sha ? "SHA-256" : "MD5", cloud), true);
    }

    /** MD5 of the parts joined with ":", lower hex (go2rtc tcp.HexMD5). */
    static String hexMd5(String... parts) {
        return hex(hash("MD5", String.join(":", parts)), false);
    }

    /** What lies between a and b in s ("" when it doesn't). */
    static String between(String s, String a, String b) {
        if (s == null) return "";
        int i = s.indexOf(a);
        if (i < 0) return "";
        i += a.length();
        int j = s.indexOf(b, i);
        return j < 0 ? s.substring(i) : s.substring(i, j);
    }

    /** The Authorization header answering the camera's Digest challenge, for POST uri, with this cnonce. */
    static String authorization(String challenge, String cloud, String uri, String cnonce) {
        String user = "admin";
        String pass = cameraPassword(cloud, challenge);
        String realm = between(challenge, "realm=\"", "\"");
        String nonce = between(challenge, "nonce=\"", "\"");
        String qop = between(challenge, "qop=\"", "\"");
        String nc = "00000001";
        String ha1 = hexMd5(user, realm, pass);
        String ha2 = hexMd5("POST", uri);
        String response = hexMd5(ha1, nonce, nc, cnonce, qop, ha2);
        String h = "Digest username=\"" + user + "\", realm=\"" + realm + "\", nonce=\"" + nonce + "\", uri=\"" + uri
                + "\", qop=" + qop + ", nc=" + nc + ", cnonce=\"" + cnonce + "\", response=\"" + response + "\"";
        String opaque = between(challenge, "opaque=\"", "\"");
        if (!opaque.isEmpty()) h += ", opaque=\"" + opaque + "\", algorithm=MD5";
        return h;
    }

    /** A random cnonce of n letters and digits. */
    static String cnonce(int n) {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom r = new SecureRandom();
        StringBuilder s = new StringBuilder(n);
        for (int i = 0; i < n; i++) s.append(abc.charAt(r.nextInt(abc.length())));
        return s.toString();
    }

    /** The request line and headers (go's http.Request.Write for a POST without a body), with an Authorization or not. */
    static String request(String host, String authorization) {
        return "POST /stream HTTP/1.1\r\n"
                + "Host: " + host + ":" + PORT + "\r\n"
                + "User-Agent: Go-http-client/1.1\r\n"
                + "Content-Length: 0\r\n"
                + (authorization == null ? "" : "Authorization: " + authorization + "\r\n")
                + "Content-Type: multipart/mixed; boundary=--client-stream-boundary--\r\n"
                + "\r\n";
    }

    // ---- the parts (go2rtc Request, WriteBackchannel) --------------------------------------------------------------

    static final String TALK_JSON = "{\"params\":{\"talk\":{\"mode\":\"aec\"},\"method\":\"get\"},\"seq\":3,\"type\":\"request\"}";

    static byte[] jsonPart(String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        String head = "----client-stream-boundary--\r\nContent-Type: application/json\r\nContent-Length: " + body.length + "\r\n\r\n";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(head.getBytes(StandardCharsets.US_ASCII), 0, head.length());
        o.write(body, 0, body.length);
        o.write('\r');
        o.write('\n');
        return o.toByteArray();
    }

    static byte[] audioPart(String session, byte[] ts) {
        String head = "----client-stream-boundary--\r\nContent-Type: audio/mp2t\r\nX-If-Encrypt: 0\r\nX-Session-Id: " + session
                + "\r\nContent-Length: " + ts.length + "\r\n\r\n";
        byte[] h = head.getBytes(StandardCharsets.US_ASCII);
        byte[] out = new byte[h.length + ts.length];
        System.arraycopy(h, 0, out, 0, h.length);
        System.arraycopy(ts, 0, out, h.length, ts.length);
        return out;
    }

    /** The session_id in the camera's JSON answer ("" without one). */
    static String sessionId(String json) {
        try {
            return new JSONObject(json).optJSONObject("params").optString("session_id", "");
        } catch (Exception e) {
            return "";
        }
    }

    // ---- MPEG-TS (go2rtc pkg/mpegts Muxer, one A-law track) --------------------------------------------------------

    static final class Muxer {
        static final int PACKET = 188, PAT_PID = 0, PMT_PID = 0x1000, PES_PID = 0x100, STREAM_TYPE = 0x90, STREAM_ID = 0xC0;
        private final long clockRate;
        private long timestamp, remainder, pts;
        private boolean hasTimestamp;
        private int sequence;

        Muxer(int clockRate) {
            this.clockRate = clockRate;
        }

        /**
         * MPEG-2's CRC-32 (polynomial 0x04C11DB7, not reflected, from all ones, no final xor), the bytes in the usual
         * big-endian order: the same four bytes as go2rtc's byte-swapped table written little-endian.
         */
        static int crc(byte[] b, int from, int to) {
            int crc = 0xFFFFFFFF;
            for (int i = from; i < to; i++) {
                crc ^= (b[i] & 0xFF) << 24;
                for (int k = 0; k < 8; k++) crc = (crc & 0x80000000) != 0 ? (crc << 1) ^ 0x04C11DB7 : crc << 1;
            }
            return crc;
        }

        /** The PAT and PMT, one TS packet each. */
        byte[] header() {
            byte[] out = new byte[2 * PACKET];
            psi(out, 0, PAT_PID, 0, new byte[]{0x00, 0x01, (byte) (0xE0 | (PMT_PID >> 8)), (byte) PMT_PID});
            psi(out, PACKET, PMT_PID, 2, new byte[]{
                    (byte) 0xFF, (byte) 0xFF, // reserved + PCR PID 0x1FFF
                    (byte) 0xF0, 0x00, // reserved + no program info
                    (byte) STREAM_TYPE, (byte) (0xE0 | (PES_PID >> 8)), (byte) PES_PID, (byte) 0xF0, 0x00});
            return out;
        }

        private static void psi(byte[] out, int at, int pid, int table, byte[] content) {
            int i = at;
            out[i++] = 0x47;
            out[i++] = (byte) (0x40 | (pid >> 8));
            out[i++] = (byte) pid;
            out[i++] = 0x10; // payload only, counter 0
            out[i++] = 0; // pointer field
            int crcFrom = i;
            int length = 5 + content.length + 4;
            out[i++] = (byte) table;
            out[i++] = (byte) (0xB0 | (length >> 8));
            out[i++] = (byte) length;
            out[i++] = 0x00;
            out[i++] = 0x01; // table id extension 1
            out[i++] = (byte) 0xC1; // version 0, current
            out[i++] = 0;
            out[i++] = 0;
            System.arraycopy(content, 0, out, i, content.length);
            i += content.length;
            int c = crc(out, crcFrom, i);
            out[i++] = (byte) (c >>> 24);
            out[i++] = (byte) (c >>> 16);
            out[i++] = (byte) (c >>> 8);
            out[i] = (byte) c;
        }

        /** One PES of payload at timestamp (in the clock rate's units), as TS packets. */
        byte[] payload(long ts, byte[] data) {
            if (hasTimestamp) {
                long delta = ((ts - timestamp) & 0xFFFFFFFFL) * 90000L + remainder;
                pts = (pts + delta / clockRate) & 0xFFFFFFFFL;
                remainder = delta % clockRate;
            } else {
                hasTimestamp = true;
            }
            timestamp = ts & 0xFFFFFFFFL;

            int size = 3 + 5 + data.length;
            byte[] pes = new byte[14 + data.length];
            pes[2] = 1;
            pes[3] = (byte) STREAM_ID;
            if (size <= 0xFFFF) {
                pes[4] = (byte) (size >> 8);
                pes[5] = (byte) size;
            }
            pes[6] = (byte) 0x80;
            pes[7] = (byte) 0x80;
            pes[8] = 5;
            long t = pts;
            // go2rtc's WriteTime, bit for bit (a 32-bit PTS).
            pes[9] = (byte) (0x20 | ((t >> 29) & 0x07) | 1);
            pes[10] = (byte) (t >> 22);
            pes[11] = (byte) ((t >> 14) | 1);
            pes[12] = (byte) (t >> 7);
            pes[13] = (byte) ((t << 1) | 1);
            System.arraycopy(data, 0, pes, 14, data.length);

            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int pos = 0;
            boolean first = true;
            while (pos < pes.length) {
                int left = pes.length - pos;
                o.write(0x47);
                o.write((first ? 0x40 : 0) | (PES_PID >> 8));
                o.write(PES_PID & 0xFF);
                int counter = sequence & 0xF;
                if (left < PACKET - 4) {
                    o.write(0x30 | counter);
                    int ad = PACKET - 4 - 1 - left;
                    o.write(ad);
                    for (int k = 0; k < ad; k++) o.write(0);
                    o.write(pes, pos, left);
                    pos += left;
                } else {
                    o.write(0x10 | counter);
                    o.write(pes, pos, PACKET - 4);
                    pos += PACKET - 4;
                }
                sequence++;
                first = false;
            }
            return o.toByteArray();
        }
    }

    // ---- a talk ----------------------------------------------------------------------------------------------------

    private final TapoCameras.Cam cam;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stop;
    private volatile Socket socket;
    private Thread thread;

    TapoTalk(TapoCameras.Cam cam, Listener listener) {
        this.cam = cam;
        this.listener = listener;
    }

    void start() {
        stop = false;
        thread = new Thread(this::run, "tapo-talk");
        thread.start();
    }

    /** Ends it: the microphone and the connection go at once. */
    void stop() {
        stop = true;
        Socket s = socket;
        if (s != null) {
            new Thread(() -> {
                try { s.close(); } catch (IOException ignored) { }
            }, "tapo-talk-close").start();
        }
    }

    /**
     * A microphone that records: the first source and rate that work, started; null when none. The live view asks for
     * RECORD_AUDIO before a talk starts; without it AudioRecord fails and this gives null.
     */
    @android.annotation.SuppressLint("MissingPermission")
    static AudioRecord microphone() {
        for (int source : SOURCES) {
            for (int rate : RATES) {
                AudioRecord r = null;
                try {
                    int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    if (min <= 0) continue;
                    r = new AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate / 5 * 2));
                    if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                        r.release();
                        continue;
                    }
                    r.startRecording();
                    if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                        r.release();
                        continue;
                    }
                    Log.i(TAG, "talk: microphone source " + source + " at " + rate + " Hz");
                    return r;
                } catch (RuntimeException e) {
                    if (r != null) r.release();
                }
            }
        }
        return null;
    }

    private void run() {
        int why = OTHER;
        AudioRecord mic = null;
        try {
            mic = microphone();
            if (mic == null) {
                why = NO_MIC;
                return;
            }
            String host = TapoOnvif.bareHost(cam.host);
            Socket s = new Socket(java.net.Proxy.NO_PROXY);
            socket = s;
            try {
                s.connect(new InetSocketAddress(host, PORT), 5_000);
            } catch (IOException e) {
                why = UNREACHABLE;
                return;
            }
            s.setSoTimeout(8_000);
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();

            out.write(request(host, null).getBytes(StandardCharsets.US_ASCII));
            out.flush();
            Head first = head(in);
            skip(in, first.length);
            if (first.code != 401 || !first.auth.startsWith("Digest")) {
                why = OTHER;
                Log.w(TAG, "talk: no sign-in asked (" + first.code + ")");
                return;
            }
            out.write(request(host, authorization(first.auth, cam.cloud, "/stream", cnonce(32))).getBytes(StandardCharsets.US_ASCII));
            out.flush();
            Head ok = head(in);
            if (ok.code == 401 || ok.code == 403) {
                why = REFUSED;
                return;
            }
            if (ok.code != 200) {
                why = OTHER;
                Log.w(TAG, "talk: camera answered " + ok.code);
                return;
            }
            out.write(jsonPart(TALK_JSON));
            out.flush();
            String session = sessionId(part(in));
            if (session.isEmpty()) {
                why = OTHER;
                Log.w(TAG, "talk: no session");
                return;
            }
            // The camera may send on this connection too: read and drop it, so it never waits on the TV.
            Thread drain = new Thread(() -> {
                byte[] b = new byte[4096];
                try {
                    s.setSoTimeout(0);
                    while (!stop && in.read(b) >= 0) { /* dropped */ }
                } catch (IOException ignored) { }
            }, "tapo-talk-in");
            drain.setDaemon(true);
            drain.start();

            Muxer muxer = new Muxer(RATE);
            out.write(audioPart(session, muxer.header()));
            out.flush();
            main.post(listener::talking);
            Log.i(TAG, "talk: talking to " + TapoCameras.logName(cam, false).split(" ")[0]);

            int rate = mic.getSampleRate();
            int step = Math.max(1, rate / RATE);
            short[] raw = new short[CHUNK * step];
            short[] pcm = new short[CHUNK];
            long samples = 0, started = System.currentTimeMillis(), lastLevel = 0;
            while (!stop && System.currentTimeMillis() - started < MAX_MS) {
                int got = 0;
                while (got < raw.length && !stop) {
                    int n = mic.read(raw, got, raw.length - got);
                    if (n < 0) throw new IOException("microphone");
                    got += n;
                }
                int n = downsample(raw, got, rate, pcm);
                if (n == 0) continue;
                out.write(audioPart(session, muxer.payload(samples, alaw(pcm, n))));
                samples += n;
                long now = System.currentTimeMillis();
                if (now - lastLevel > 100) {
                    lastLevel = now;
                    float l = level(pcm, n);
                    main.post(() -> listener.level(l));
                }
            }
            why = DONE;
        } catch (SocketTimeoutException e) {
            why = stop ? DONE : UNREACHABLE;
        } catch (IOException e) {
            why = stop ? DONE : OTHER;
        } catch (RuntimeException e) {
            why = OTHER;
        } finally {
            if (mic != null) {
                try { mic.stop(); } catch (RuntimeException ignored) { }
                mic.release();
            }
            Socket s = socket;
            socket = null;
            if (s != null) try { s.close(); } catch (IOException ignored) { }
            if (why != DONE) Log.w(TAG, "talk: ended, " + kind(why));
            final int w = why;
            main.post(() -> listener.ended(w));
        }
    }

    static String kind(int why) {
        switch (why) {
            case DONE: return "stopped";
            case NO_MIC: return "no microphone";
            case UNREACHABLE: return "camera unreachable";
            case REFUSED: return "password refused";
            default: return "camera refused the talk";
        }
    }

    /** The words shown when talking stops for a reason. */
    static String message(int why) {
        switch (why) {
            case NO_MIC: return "No microphone the TV lets apps use: a USB or Bluetooth microphone works";
            case UNREACHABLE: return "Couldn't reach the camera to talk";
            case REFUSED: return "The camera turned down the TP-Link password: change it in the camera's details";
            case DONE: return "";
            default: return "The camera didn't take the talk";
        }
    }

    // ---- reading the camera's answers ------------------------------------------------------------------------------

    static final class Head {
        int code;
        int length;
        String auth = "";
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("line");
        }
        if (c < 0 && b.size() == 0) throw new IOException("closed");
        return b.toString("ISO-8859-1");
    }

    /** An HTTP answer's status and the headers this needs. */
    static Head head(InputStream in) throws IOException {
        Head h = new Head();
        String status = line(in);
        String[] p = status.split(" ");
        if (p.length < 2) throw new IOException("status");
        try {
            h.code = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            throw new IOException("status");
        }
        for (String l = line(in); !l.isEmpty(); l = line(in)) {
            int i = l.indexOf(':');
            if (i < 0) continue;
            String k = l.substring(0, i).trim().toLowerCase(Locale.ROOT), v = l.substring(i + 1).trim();
            if (k.equals("content-length")) {
                try { h.length = Integer.parseInt(v); } catch (NumberFormatException ignored) { }
            } else if (k.equals("www-authenticate")) h.auth = v;
        }
        return h;
    }

    private static void skip(InputStream in, int n) throws IOException {
        while (n > 0) {
            long k = in.skip(n);
            if (k <= 0) {
                if (in.read() < 0) return;
                k = 1;
            }
            n -= (int) k;
        }
    }

    /** The body of the next part after a "--device-stream-boundary--" line (its Content-Length, or to its last brace). */
    static String part(InputStream in) throws IOException {
        String l;
        do {
            l = line(in);
        } while (!l.contains("device-stream-boundary"));
        int length = -1;
        for (l = line(in); !l.isEmpty(); l = line(in)) {
            int i = l.indexOf(':');
            if (i > 0 && l.substring(0, i).trim().equalsIgnoreCase("content-length")) {
                try { length = Integer.parseInt(l.substring(i + 1).trim()); } catch (NumberFormatException ignored) { }
            }
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (length >= 0 && length < 65536) {
            byte[] buf = new byte[length];
            int got = 0;
            while (got < length) {
                int n = in.read(buf, got, length - got);
                if (n < 0) break;
                got += n;
            }
            b.write(buf, 0, got);
        } else {
            int depth = 0, c;
            boolean started = false;
            while ((c = in.read()) >= 0 && b.size() < 65536) {
                b.write(c);
                if (c == '{') { depth++; started = true; }
                if (c == '}' && --depth == 0 && started) break;
            }
        }
        return b.toString("UTF-8");
    }
}
