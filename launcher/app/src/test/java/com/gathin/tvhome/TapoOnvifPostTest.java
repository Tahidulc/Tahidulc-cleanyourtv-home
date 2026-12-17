package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

/** The camera's ONVIF requests go over a plain socket (Android refuses cleartext HTTP to the launcher). */
public class TapoOnvifPostTest {
    private static int serve(String answer, StringBuilder asked) throws Exception {
        ServerSocket ss = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (Socket s = ss.accept()) {
                InputStream in = s.getInputStream();
                byte[] buf = new byte[4096];
                int n = in.read(buf);
                asked.append(new String(buf, 0, Math.max(0, n), StandardCharsets.UTF_8));
                OutputStream o = s.getOutputStream();
                o.write(answer.getBytes(StandardCharsets.UTF_8));
                o.flush();
                ss.close();
            } catch (Exception ignored) {
            }
        });
        t.start();
        return ss.getLocalPort();
    }

    @Test
    public void aLengthAnswerIsRead() throws Exception {
        StringBuilder asked = new StringBuilder();
        int port = serve("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nhello", asked);
        TapoOnvif.Answer a = TapoOnvif.post("http://127.0.0.1:" + port + "/onvif/device_service", "act", "<x/>", 3_000, null);
        assertEquals(200, a.code);
        assertEquals("hello", a.body);
        assertTrue(asked.toString().startsWith("POST /onvif/device_service HTTP/1.1\r\n"));
        assertTrue(asked.toString().contains("action=\"act\""));
    }

    @Test
    public void aChunkedRefusalIsRead() throws Exception {
        StringBuilder asked = new StringBuilder();
        int port = serve("HTTP/1.1 401 Unauthorized\r\nTransfer-Encoding: chunked\r\n\r\n3\r\nabc\r\n2\r\nde\r\n0\r\n\r\n", asked);
        TapoOnvif.Answer a = TapoOnvif.post("http://127.0.0.1:" + port + "/x", "act", "<x/>", 3_000, null);
        assertEquals(401, a.code);
        assertEquals("abcde", a.body);
    }
}
