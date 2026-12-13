package com.gathin.homefieldtv.engine;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;

/**
 * A guide's (XMLTV's) digest as Fetch keeps it to tell an unchanged guide: worked out over everything after its opening
 * {@code <tv ...>} tag, so the head a provider makes again for every request (the XML declaration, a comment with the
 * time, {@code <tv date="20261213095100" generator-info-name="...">}) never makes the same programmes look new. A guide
 * with no {@code <tv} tag in its first HEAD_MOST bytes is digested whole, as any other answer is.
 *
 * <pre>
 *   GuideDigest g = new GuideDigest(MessageDigest.getInstance("MD5"));
 *   g.update(buf, 0, n) ...   as the body is read
 *   g.hex()                   once it has been read to its end
 * </pre>
 */
final class GuideDigest {
    /** How far into a guide its {@code <tv} tag is looked for. */
    static final int HEAD_MOST = 64 * 1024;

    private final MessageDigest md;
    private final ByteArrayOutputStream head = new ByteArrayOutputStream(4096);
    /** 0: looking for "<tv"; 1: inside the tag (quote: the quote char open, 0 none); 2: past it (everything digested). */
    private int state;
    private int quote;
    /** The last four bytes of the head (the newest lowest), to find "<tv" and the character after it. */
    private int last4;

    GuideDigest(MessageDigest md) {
        this.md = md;
    }

    void update(byte[] b, int off, int len) {
        for (int i = off; i < off + len; i++) {
            if (state == 2) {
                md.update(b, i, off + len - i);
                return;
            }
            int c = b[i] & 0xFF;
            if (state == 1) {
                if (quote != 0) {
                    if (c == quote) quote = 0;
                } else if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == '>') {
                    state = 2;
                }
                continue;
            }
            head.write(c);
            last4 = (last4 << 8) | c;
            if (head.size() >= 4 && isTvTag(last4)) {
                state = 1;
                head.reset();
                // The tag ended already ("<tv>"): everything after it digested.
                if (c == '>') state = 2;
                continue;
            }
            if (head.size() >= HEAD_MOST) {
                // No <tv> tag where one would be: the whole answer digested, as any other.
                byte[] h = head.toByteArray();
                md.update(h, 0, h.length);
                head.reset();
                state = 2;
            }
        }
    }

    /** Pure: whether four bytes (the newest lowest) are "<tv" and one character that ends a name (a space, '>', '/'). */
    static boolean isTvTag(int four) {
        int last = four & 0xFF, v = (four >>> 8) & 0xFF, t = (four >>> 16) & 0xFF, lt = (four >>> 24) & 0xFF;
        boolean ends = last == ' ' || last == '\t' || last == '\n' || last == '\r' || last == '>' || last == '/';
        return ends && lt == '<' && (t == 't' || t == 'T') && (v == 'v' || v == 'V');
    }

    /** The digest (hex) of what was read; a body that ended in its head: that head digested. */
    String hex() {
        MessageDigest m;
        try {
            m = (MessageDigest) md.clone();
        } catch (CloneNotSupportedException e) {
            m = md;
        }
        if (state == 0 && head.size() > 0) {
            byte[] h = head.toByteArray();
            m.update(h, 0, h.length);
        }
        byte[] d = m.digest();
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return b.toString();
    }

    /** Pure: a guide's digest (hex, MD5) as above, of its whole body. */
    static String of(byte[] body) {
        try {
            GuideDigest g = new GuideDigest(MessageDigest.getInstance("MD5"));
            g.update(body, 0, body.length);
            return g.hex();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }
}
