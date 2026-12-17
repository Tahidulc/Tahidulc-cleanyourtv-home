package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.PicLinks;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * An XMLTV guide read straight from its bytes for Guide.read, into its Collector, as Android's pull parser read it (the
 * same programmes, times, descriptions and pictures) but without a string made for what is not kept: a programme of a
 * channel the playlists don't have, or outside the window, is gone past byte by byte, its times read from the bytes, and
 * a channel's id made a string only where it changes (a guide gives each channel's programmes together). The pull parser
 * made a string of every title, description, credit and attribute of every programme (a 400 MB guide: 1.5 GB of garbage
 * a read, GuideSpeedTest; the TCL's 300 MB one took over ten minutes, the collector running all the while; here 0.3 GB,
 * in half the time), and stopped at the first stray '&amp;' or unknown entity; here those
 * are kept as they are written (or, in a guide with an outside DTD, an unknown entity reads as nothing, as Android's
 * parser reads it).
 *
 * <p>Reads UTF-8 (and ASCII), ISO-8859-1 and windows-1252. Anything else (UTF-16, a DTD with entities of its own) is
 * handed back for the pull parser, with the bytes it looked at first (read()'s answer).
 */
final class XmltvScan {
    private static final byte[] PROGRAMME = ascii("programme"), CHANNEL = ascii("channel"), TITLE = ascii("title"), DESC = ascii("desc"),
            CATEGORY = ascii("category"), ICON = ascii("icon"), IMAGE = ascii("image"), DISPLAY_NAME = ascii("display-name"),
            START = ascii("start"), STOP = ascii("stop"), ID = ascii("id"), SRC = ascii("src"), TYPE = ascii("type"), ORIENT = ascii("orient"),
            COMMENT_END = ascii("-->"), CDATA_END = ascii("]]>"), PI_END = ascii("?>"), CDATA = ascii("<![CDATA[");
    /** How much of the start is looked at for its declaration and DTD before reading. */
    static final int HEAD = 4096;
    /** The most one element may take (a broken guide's never-ending programme): past it, the guide is taken as ended. */
    static final int ELEMENT_MOST = 8 << 20;

    private final InputStream in;
    private final Guide.Collector c;
    private byte[] b = new byte[1 << 16];
    /** The read position, the end of what is in b, and where what must stay in b starts (-1: nothing; more() keeps it). */
    private int p, n, keep = -1;
    private boolean eof;
    /** The charset of the guide's text (its markup is ASCII in all of them). */
    private Charset cs = StandardCharsets.UTF_8;
    /** The guide names an outside DTD (SYSTEM or PUBLIC): an entity not known reads as nothing, as Android's parser has it. */
    private boolean dtd;
    /** Where the last attribute value found (attr) and the last text read (text) end. */
    private int attrEnd, textEnd;
    /** The last tag tagClose() closed ended "/>". */
    private boolean shut;

    /** The last programme's channel attribute (its bytes), and what it gave: the guide channel's id, its keys, how far back. */
    private byte[] lastRaw = new byte[64];
    private int lastLen = -1, lastJoined = -1;
    private String lastLch;
    private List<String> lastKeys;
    private long lastEarliest;
    private final StringBuilder sb = new StringBuilder(256);

    private XmltvScan(InputStream in, Guide.Collector c) {
        this.in = in;
        this.c = c;
    }

    /**
     * The guide in read into c; null when it was read here, else a stream of the whole guide again (the bytes looked at,
     * then the rest) for the pull parser, nothing having been put into c.
     */
    static InputStream read(InputStream in, Guide.Collector c) throws IOException {
        XmltvScan s = new XmltvScan(in, c);
        if (!s.head()) return new SequenceInputStream(new ByteArrayInputStream(s.b, 0, s.n), in);
        s.scan();
        return null;
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    // ---- the buffer -------------------------------------------------------------------------------------------------

    /** More bytes in (what is before keep, or before p, let go; b grown when an element fills it); false at the end. */
    private boolean more() throws IOException {
        if (eof) return false;
        int from = keep >= 0 ? keep : p;
        if (from > 0 && n == b.length) {
            System.arraycopy(b, from, b, 0, n - from);
            n -= from;
            p -= from;
            if (keep >= 0) keep -= from;
        } else if (from == 0 && n == b.length) {
            if (b.length >= ELEMENT_MOST) {
                eof = true;
                return false;
            }
            b = Arrays.copyOf(b, b.length * 2);
        } else if (keep < 0 && p == n) {
            p = n = 0;
        }
        int r = in.read(b, n, b.length - n);
        if (r < 0) {
            eof = true;
            return false;
        }
        n += r;
        return true;
    }

    /** At least k bytes from p in b. */
    private boolean need(int k) throws IOException {
        while (n - p < k) if (!more()) return false;
        return true;
    }

    /** p at the next ch (from p); false at the end. */
    private boolean seek(int ch) throws IOException {
        byte x = (byte) ch;
        while (true) {
            byte[] a = b;
            for (int i = p, m = n; i < m; i++) {
                if (a[i] == x) {
                    p = i;
                    return true;
                }
            }
            p = n;
            if (!more()) return false;
        }
    }

    /** p just past the next pat; false at the end. */
    private boolean past(byte[] pat) throws IOException {
        while (true) {
            if (!seek(pat[0]) || !need(pat.length)) return false;
            if (at(p, pat)) {
                p += pat.length;
                return true;
            }
            p++;
        }
    }

    private boolean at(int i, byte[] pat) {
        if (i + pat.length > n) return false;
        for (int k = 0; k < pat.length; k++) if (b[i + k] != pat[k]) return false;
        return true;
    }

    /**
     * p (inside a tag) at the '>' that closes it, a quoted value's '>' passed over; false at the end. shut: the tag ends
     * "/>" (its bytes before p may be gone from b when nothing is kept).
     */
    private boolean tagClose() throws IOException {
        int quote = 0;
        byte prev = 0;
        while (true) {
            byte[] a = b;
            for (int i = p, m = n; i < m; i++) {
                byte x = a[i];
                if (quote != 0) {
                    if (x == quote) quote = 0;
                } else if (x == '>') {
                    p = i;
                    shut = prev == '/';
                    return true;
                } else if (x == '"' || x == '\'') {
                    quote = x;
                }
                prev = x;
            }
            p = n;
            if (!more()) return false;
        }
    }

    // ---- the document -----------------------------------------------------------------------------------------------

    /** Its declaration and DTD looked at: false for one read by the pull parser (b then holds all that was read). */
    private boolean head() throws IOException {
        keep = 0;
        while (n < HEAD && more()) {
            // as much of the head as there is
        }
        keep = -1;
        int i = 0;
        if (n >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) i = 3;
        else if (n >= 2 && ((b[0] & 0xff) == 0xFE && (b[1] & 0xff) == 0xFF || (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE)) return false;
        else if (n >= 2 && (b[0] == 0 || b[1] == 0)) return false;
        if (startsWith(i, "<?xml")) {
            int end = indexOf(i, n, PI_END);
            if (end < 0) return false;
            String decl = new String(b, i, end - i, StandardCharsets.ISO_8859_1);
            String enc = pseudo(decl, "encoding");
            if (enc != null) {
                String e = enc.trim().toLowerCase(Locale.ROOT);
                if (e.equals("iso-8859-1") || e.equals("iso8859-1") || e.equals("iso_8859-1") || e.equals("latin1") || e.equals("l1")) {
                    cs = StandardCharsets.ISO_8859_1;
                } else if (e.equals("windows-1252") || e.equals("cp1252")) {
                    try {
                        cs = Charset.forName("windows-1252");
                    } catch (RuntimeException unsupported) {
                        return false;
                    }
                } else if (!(e.equals("utf-8") || e.equals("utf8") || e.equals("us-ascii") || e.equals("ascii"))) {
                    return false;
                }
            }
        }
        // A DTD of its own (entities the guide's text may use): the pull parser reads those.
        int dt = indexOf(i, n, ascii("<!DOCTYPE"));
        int first = firstElement(i);
        if (dt >= 0 && (first < 0 || dt < first)) {
            for (int k = dt; k < n && b[k] != '>'; k++) if (b[k] == '[') return false;
        }
        p = i;
        return true;
    }

    /** Where the first element starts in what was read (-1: not in it). */
    private int firstElement(int from) {
        for (int k = from; k + 1 < n; k++) {
            if (b[k] == '<') {
                byte x = b[k + 1];
                if (x != '?' && x != '!' && x != '/') return k;
            }
        }
        return -1;
    }

    private boolean startsWith(int i, String s) {
        if (i + s.length() > n) return false;
        for (int k = 0; k < s.length(); k++) if (b[i + k] != s.charAt(k)) return false;
        return true;
    }

    private int indexOf(int from, int to, byte[] pat) {
        for (int k = from; k + pat.length <= to; k++) {
            boolean hit = true;
            for (int j = 0; j < pat.length && hit; j++) hit = b[k + j] == pat[j];
            if (hit) return k;
        }
        return -1;
    }

    /** Pure: a pseudo-attribute's value in an XML declaration ("encoding"), or null. */
    static String pseudo(String decl, String name) {
        int at = decl.indexOf(name);
        if (at < 0) return null;
        int eq = decl.indexOf('=', at + name.length());
        if (eq < 0) return null;
        int q = eq + 1;
        while (q < decl.length() && decl.charAt(q) <= ' ') q++;
        if (q >= decl.length() || decl.charAt(q) != '"' && decl.charAt(q) != '\'') return null;
        int end = decl.indexOf(decl.charAt(q), q + 1);
        return end < 0 ? null : decl.substring(q + 1, end);
    }

    /** Every element read: the channels' names, the programmes. */
    private void scan() throws IOException {
        while (true) {
            keep = -1;
            if (!seek('<') || !need(2)) return;
            byte x = b[p + 1];
            if (x == '/') {
                if (!seek('>')) return;
                p++;
            } else if (x == '?') {
                p += 2;
                if (!past(PI_END)) return;
            } else if (x == '!') {
                if (!bang()) return;
            } else {
                keep = p;
                p++;
                if (!tagClose()) return;
                int s = keep, end = p;
                int ne = nameEnd(s + 1, end);
                boolean ok;
                if (is(s + 1, ne, PROGRAMME)) ok = programme(s, ne, end);
                else if (is(s + 1, ne, CHANNEL)) ok = channel(s, ne, end);
                else {
                    p = end + 1;
                    ok = true;
                }
                if (!ok) return;
            }
        }
    }

    /** At "<!": a comment, a CDATA section or a declaration (a DOCTYPE: an outside DTD noted) gone past. */
    private boolean bang() throws IOException {
        if (need(4) && b[p + 2] == '-' && b[p + 3] == '-') {
            p += 4;
            return past(COMMENT_END);
        }
        if (need(CDATA.length) && at(p, CDATA)) {
            p += CDATA.length;
            return past(CDATA_END);
        }
        keep = p;
        int depth = 0, quote = 0;
        while (true) {
            if (p >= n && !more()) return false;
            byte x = b[p];
            if (quote != 0) {
                if (x == quote) quote = 0;
            } else if (x == '"' || x == '\'') {
                quote = x;
            } else if (x == '[') {
                depth++;
            } else if (x == ']') {
                depth--;
            } else if (x == '>' && depth <= 0) {
                break;
            }
            p++;
        }
        if (startsWith(keep, "<!DOCTYPE")) {
            String d = new String(b, keep, p - keep, StandardCharsets.ISO_8859_1);
            int sub = d.indexOf('[');
            String outer = sub < 0 ? d : d.substring(0, sub);
            if (outer.contains(" SYSTEM") || outer.contains(" PUBLIC")) dtd = true;
        }
        p++;
        keep = -1;
        return true;
    }

    /**
     * From p (just past an element's start tag) to just past its end tag, the tags inside counted; the index of its end
     * tag's '<' (while keep holds the element, valid until more() is next called), or -1 at the end.
     */
    private int elementEnd() throws IOException {
        int depth = 1;
        while (true) {
            if (!seek('<') || !need(2)) return -1;
            byte x = b[p + 1];
            if (x == '/') {
                int lt = keep >= 0 ? p - keep : 0;
                if (!seek('>')) return -1;
                p++;
                if (--depth == 0) return keep >= 0 ? keep + lt : 0;
            } else if (x == '?') {
                p += 2;
                if (!past(PI_END)) return -1;
            } else if (x == '!') {
                if (need(4) && b[p + 2] == '-' && b[p + 3] == '-') {
                    p += 4;
                    if (!past(COMMENT_END)) return -1;
                } else if (need(CDATA.length) && at(p, CDATA)) {
                    p += CDATA.length;
                    if (!past(CDATA_END)) return -1;
                } else {
                    if (!seek('>')) return -1;
                    p++;
                }
            } else {
                p++;
                if (!tagClose()) return -1;
                if (!shut) depth++;
                p++;
            }
        }
    }

    // ---- a programme ------------------------------------------------------------------------------------------------

    /** A programme's start tag from s to end ('>'), its name ending at ne: kept (into the collector) or gone past. */
    private boolean programme(int s, int ne, int end) throws IOException {
        boolean empty = b[end - 1] == '/';
        int to = empty ? end - 1 : end;
        // Its three attributes, in one pass.
        int ch0 = -1, ch1 = -1, st0 = -1, st1 = -1, sp0 = -1, sp1 = -1;
        for (int i = ne; ; ) {
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to) break;
            int a0 = i;
            while (i < to && b[i] != '=' && (b[i] & 0xff) > ' ') i++;
            int a1 = i;
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to || b[i] != '=') break;
            i++;
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to || b[i] != '"' && b[i] != '\'') break;
            byte q = b[i++];
            int v0 = i;
            while (i < to && b[i] != q) i++;
            if (i >= to) break;
            if (ch0 < 0 && is(a0, a1, CHANNEL)) {
                ch0 = v0;
                ch1 = i;
            } else if (st0 < 0 && is(a0, a1, START)) {
                st0 = v0;
                st1 = i;
            } else if (sp0 < 0 && is(a0, a1, STOP)) {
                sp0 = v0;
                sp1 = i;
            }
            i++;
        }
        p = end + 1;
        List<String> keys = ch0 < 0 ? null : keysOf(ch0, ch1);
        if (keys == null) return gone(empty);
        long a = st0 < 0 ? 0 : time(st0, st1), bt = sp0 < 0 ? 0 : time(sp0, sp1);
        // As Collector.inWindow, how far back found once a channel.
        if (a == 0 || bt <= a || bt < lastEarliest || a > c.to) return gone(empty);
        String lch = lastLch;
        c.chew.step();
        int[] room = c.room(bt);
        String title = "", desc = "", icon = "", image = "", cats = "";
        int imageRank = 0;
        if (!empty) {
            keep = s;
            int tagLen = end - s;
            int close = elementEnd();
            if (close < 0) return false;
            s = keep;
            end = s + tagLen;
            // What is inside, all in b now: the elements it keeps, the rest passed over.
            for (int i = end + 1; i < close; ) {
                int lt = find('<', i, close);
                if (lt < 0) break;
                byte x = b[lt + 1];
                if (x == '/' || x == '?' || x == '!') {
                    i = over(lt, close);
                    continue;
                }
                int te = closeIn(lt + 1, close);
                if (te < 0) break;
                int nm = nameEnd(lt + 1, te);
                boolean leaf = b[te - 1] == '/';
                int ae = leaf ? te - 1 : te;
                i = te + 1;
                if (is(lt + 1, nm, TITLE)) {
                    if (title.isEmpty()) {
                        title = text(leaf, te, close).trim();
                        i = textEnd;
                    }
                } else if (is(lt + 1, nm, DESC)) {
                    // What is on now always keeps its description, past the budget too (as Guide.readPull).
                    if (desc.isEmpty() && (room[0] > 0 || c.onNow(a, bt))) {
                        desc = Guide.shortDesc(text(leaf, te, close));
                        i = textEnd;
                    }
                } else if (is(lt + 1, nm, CATEGORY)) {
                    if (cats.length() < 80) {
                        cats = cats + " | " + text(leaf, te, close).trim();
                        i = textEnd;
                    }
                } else if (is(lt + 1, nm, ICON)) {
                    if (icon.isEmpty()) icon = PicLinks.clean(attr(nm, ae, SRC));
                } else if (is(lt + 1, nm, IMAGE)) {
                    int rank = Guide.imageRank(attr(nm, ae, TYPE), attr(nm, ae, ORIENT));
                    String u = PicLinks.clean(text(leaf, te, close));
                    i = textEnd;
                    if (!u.isEmpty() && rank > imageRank) {
                        image = u;
                        imageRank = rank;
                    }
                }
            }
            keep = -1;
        }
        c.programme(lch, a, bt, title, desc, icon, image, imageRank, cats, room);
        return true;
    }

    /** A programme not kept: what is inside it gone past (nothing kept in b for it). */
    private boolean gone(boolean empty) throws IOException {
        if (empty) return true;
        keep = -1;
        return elementEnd() >= 0;
    }

    /**
     * The keys showing the guide channel of a programme's channel attribute (b[v0, v1)), or null; the same bytes as the
     * programme before give what they gave (a string made only where the channel changes). Sets lastLch and lastEarliest.
     */
    private List<String> keysOf(int v0, int v1) {
        int len = v1 - v0;
        if (len == lastLen && lastJoined == c.joined) {
            boolean same = true;
            for (int k = 0; k < len && same; k++) same = lastRaw[k] == b[v0 + k];
            if (same) return lastKeys;
        }
        String lch = attrString(v0, v1).toLowerCase(Locale.ROOT);
        List<String> keys = c.idKeys.get(lch);
        if (lastRaw.length < len) lastRaw = new byte[Math.max(len, lastRaw.length * 2)];
        System.arraycopy(b, v0, lastRaw, 0, len);
        lastLen = len;
        lastJoined = c.joined;
        lastLch = lch;
        lastKeys = keys;
        lastEarliest = keys == null ? 0 : Guide.earliest(keys, c.from, c.since);
        return keys;
    }

    // ---- a channel --------------------------------------------------------------------------------------------------

    /** A channel's start tag (s to end): its display names matched to the playlists' names (Collector.displayName). */
    private boolean channel(int s, int ne, int end) throws IOException {
        boolean empty = b[end - 1] == '/';
        p = end + 1;
        // Nothing to match it to (every channel has a guide id), or no names: what is inside it read past as any other.
        if (c.byName.isEmpty() || empty) return true;
        int v = attrAt(ne, end, ID);
        if (v < 0) return true;
        String lid = attrString(v, attrEnd).toLowerCase(Locale.ROOT);
        c.chew.step();
        keep = s;
        int tagLen = end - s;
        int close = elementEnd();
        if (close < 0) return false;
        s = keep;
        end = s + tagLen;
        for (int i = end + 1; i < close; ) {
            int lt = find('<', i, close);
            if (lt < 0) break;
            byte x = b[lt + 1];
            if (x == '/' || x == '?' || x == '!') {
                i = over(lt, close);
                continue;
            }
            int te = closeIn(lt + 1, close);
            if (te < 0) break;
            int nm = nameEnd(lt + 1, te);
            i = te + 1;
            if (is(lt + 1, nm, DISPLAY_NAME)) {
                c.displayName(lid, text(b[te - 1] == '/', te, close));
                i = textEnd;
            }
        }
        keep = -1;
        return true;
    }

    // ---- inside an element (all in b) -------------------------------------------------------------------------------

    private int find(int ch, int from, int to) {
        byte x = (byte) ch;
        for (int i = from; i < to; i++) if (b[i] == x) return i;
        return -1;
    }

    /** Past an end tag, a comment, a CDATA section or a processing instruction at lt (within to). */
    private int over(int lt, int to) {
        if (b[lt + 1] == '!' && lt + 3 < to && b[lt + 2] == '-' && b[lt + 3] == '-') {
            int e = indexOf(lt + 4, to, COMMENT_END);
            return e < 0 ? to : e + COMMENT_END.length;
        }
        if (b[lt + 1] == '!' && lt + CDATA.length <= to && at(lt, CDATA)) {
            int e = indexOf(lt + CDATA.length, to, CDATA_END);
            return e < 0 ? to : e + CDATA_END.length;
        }
        if (b[lt + 1] == '?') {
            int e = indexOf(lt + 2, to, PI_END);
            return e < 0 ? to : e + PI_END.length;
        }
        int e = find('>', lt, to);
        return e < 0 ? to : e + 1;
    }

    /** The '>' closing the tag that starts before from (a quoted '>' passed over), or -1 before to. */
    private int closeIn(int from, int to) {
        int quote = 0;
        for (int i = from; i < to; i++) {
            byte x = b[i];
            if (quote != 0) {
                if (x == quote) quote = 0;
            } else if (x == '>') {
                return i;
            } else if (x == '"' || x == '\'') {
                quote = x;
            }
        }
        return -1;
    }

    /** Where a tag's name (from from) ends: at a space, '/' or '>'. */
    private int nameEnd(int from, int to) {
        int i = from;
        while (i < to) {
            byte x = b[i];
            if ((x & 0xff) <= ' ' || x == '/' || x == '>') break;
            i++;
        }
        return i;
    }

    private boolean is(int from, int to, byte[] name) {
        if (to - from != name.length) return false;
        for (int k = 0; k < name.length; k++) if (b[from + k] != name[k]) return false;
        return true;
    }

    /** Where attribute name's value starts in a tag's attributes (from to to), its end in attrEnd; -1 when it has none. */
    private int attrAt(int from, int to, byte[] name) {
        for (int i = from; ; ) {
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to) return -1;
            int a0 = i;
            while (i < to && b[i] != '=' && (b[i] & 0xff) > ' ' && b[i] != '/') i++;
            int a1 = i;
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to || b[i] != '=') return -1;
            i++;
            while (i < to && (b[i] & 0xff) <= ' ') i++;
            if (i >= to || b[i] != '"' && b[i] != '\'') return -1;
            byte q = b[i++];
            int v0 = i;
            while (i < to && b[i] != q) i++;
            if (i >= to) return -1;
            if (is(a0, a1, name)) {
                attrEnd = i;
                return v0;
            }
            i++;
        }
    }

    /** An attribute's value as a string (null when the tag has none), as XmlPullParser.getAttributeValue gives it. */
    private String attr(int from, int to, byte[] name) {
        int v = attrAt(from, to, name);
        return v < 0 ? null : attrString(v, attrEnd);
    }

    /** An attribute's value b[v0, v1): its entities read, a line break as a space (a tab kept), as Android's parser has it. */
    private String attrString(int v0, int v1) {
        boolean plain = true;
        for (int i = v0; i < v1 && plain; i++) {
            byte x = b[i];
            plain = x >= 0 && x != '&' && x != '\r' && x != '\n';
        }
        if (plain) return new String(b, v0, v1 - v0, StandardCharsets.ISO_8859_1);
        sb.setLength(0);
        int run = v0;
        for (int i = v0; i < v1; ) {
            byte x = b[i];
            if (x == '&') {
                chars(run, i);
                i = entity(i, v1);
                run = i;
            } else if (x == '\r' || x == '\n') {
                chars(run, i);
                sb.append(' ');
                i += x == '\r' && i + 1 < v1 && b[i + 1] == '\n' ? 2 : 1;
                run = i;
            } else {
                i++;
            }
        }
        chars(run, v1);
        return sb.toString();
    }

    /**
     * An element's text from just past its start tag's '>' (te) as XmlPullParser.nextText gives it: its characters and
     * CDATA sections, entities read, comments and processing instructions left out, a line break as "\n"; "" for an empty
     * element. Ends at the next tag (textEnd: that tag's '<').
     */
    private String text(boolean shut, int te, int to) {
        if (shut) {
            textEnd = te + 1;
            return "";
        }
        int from = te + 1;
        boolean plain = true, ascii = true;
        int i = from;
        for (; i < to; i++) {
            byte x = b[i];
            if (x == '<') break;
            if (x < 0) ascii = false;
            else if (x == '&' || x == '\r') plain = false;
        }
        // Its end, unless a comment, CDATA or processing instruction is next (read on through those below).
        if (plain && (i >= to || b[i + 1] != '!' && b[i + 1] != '?')) {
            textEnd = i;
            return new String(b, from, i - from, ascii ? StandardCharsets.ISO_8859_1 : cs);
        }
        sb.setLength(0);
        int run = from;
        i = from;
        while (i < to) {
            byte x = b[i];
            if (x == '<') {
                chars(run, i);
                if (i + 3 < to && b[i + 1] == '!' && b[i + 2] == '-' && b[i + 3] == '-') {
                    int e = indexOf(i + 4, to, COMMENT_END);
                    i = e < 0 ? to : e + COMMENT_END.length;
                } else if (i + CDATA.length <= to && at(i, CDATA)) {
                    int e = indexOf(i + CDATA.length, to, CDATA_END);
                    int stop = e < 0 ? to : e;
                    cdata(i + CDATA.length, stop);
                    i = e < 0 ? to : e + CDATA_END.length;
                } else if (i + 1 < to && b[i + 1] == '?') {
                    int e = indexOf(i + 2, to, PI_END);
                    i = e < 0 ? to : e + PI_END.length;
                } else {
                    run = i;
                    break;
                }
                run = i;
            } else if (x == '&') {
                chars(run, i);
                i = entity(i, to);
                run = i;
            } else if (x == '\r') {
                chars(run, i);
                sb.append('\n');
                i += i + 1 < to && b[i + 1] == '\n' ? 2 : 1;
                run = i;
            } else {
                i++;
            }
        }
        if (i >= to) chars(run, to);
        textEnd = Math.min(i, to);
        return sb.toString();
    }

    /** A CDATA section's characters as they are (a line break as "\n"). */
    private void cdata(int from, int to) {
        int run = from;
        for (int i = from; i < to; ) {
            if (b[i] == '\r') {
                chars(run, i);
                sb.append('\n');
                i += i + 1 < to && b[i + 1] == '\n' ? 2 : 1;
                run = i;
            } else {
                i++;
            }
        }
        chars(run, to);
    }

    private void chars(int from, int to) {
        if (to <= from) return;
        boolean ascii = true;
        for (int i = from; i < to && ascii; i++) ascii = b[i] >= 0;
        if (ascii) for (int i = from; i < to; i++) sb.append((char) b[i]);
        else sb.append(new String(b, from, to - from, cs));
    }

    /**
     * The entity at b[amp] ('&') read into sb; where reading goes on. A predefined or numeric one as its character; one
     * not known: nothing in a guide with an outside DTD (as Android's parser), else as written; a stray '&' as itself.
     */
    private int entity(int amp, int to) {
        int i = amp + 1;
        while (i < to) {
            byte x = b[i];
            if (x == ';') break;
            boolean name = x < 0 || x >= '0' && x <= '9' || x >= 'a' && x <= 'z' || x >= 'A' && x <= 'Z' || x == '_' || x == '-' || x == '#';
            if (!name) {
                sb.append('&');
                return amp + 1;
            }
            i++;
        }
        if (i >= to) {
            sb.append('&');
            return amp + 1;
        }
        String code = new String(b, amp + 1, i - amp - 1, cs);
        int end = i + 1;
        if (code.startsWith("#")) {
            try {
                int cp = code.startsWith("#x") ? Integer.parseInt(code.substring(2), 16) : Integer.parseInt(code.substring(1));
                sb.appendCodePoint(cp);
                return end;
            } catch (IllegalArgumentException bad) {
                sb.append('&').append(code).append(';');
                return end;
            }
        }
        switch (code) {
            case "lt": sb.append('<'); return end;
            case "gt": sb.append('>'); return end;
            case "amp": sb.append('&'); return end;
            case "apos": sb.append('\''); return end;
            case "quot": sb.append('"'); return end;
            default:
                if (!dtd) sb.append('&').append(code).append(';');
                return end;
        }
    }

    // ---- times ------------------------------------------------------------------------------------------------------

    /**
     * Guide.time of an attribute's value b[v0, v1), worked out from the bytes in its usual form ("20261104193000 +0000",
     * its seconds and offset optional); anything else as Guide.time reads its string.
     */
    private long time(int v0, int v1) {
        int i = v0, e = v1;
        while (i < e && (b[i] & 0xff) <= ' ') i++;
        while (e > i && (b[e - 1] & 0xff) <= ' ') e--;
        for (int k = i; k < e; k++) {
            byte x = b[k];
            if (!(x >= '0' && x <= '9' || x == ' ' || x == '+' || x == '-')) return Guide.time(attrString(v0, v1));
        }
        long t = timeOf(b, i, e);
        return t != Long.MIN_VALUE ? t : Guide.time(attrString(v0, v1));
    }

    /**
     * Pure: Guide.time of the trimmed ASCII b[i, e) (digits, spaces, signs only) when it is in the form it reads by the
     * numbers ("YYYYMMDDhhmm[ss][ ±hhmm]", the date in range); Long.MIN_VALUE when it is to be read as the string.
     */
    static long timeOf(byte[] b, int i, int e) {
        int len = e - i;
        if (len < 12) return 0;
        for (int k = 0; k < 12; k++) if (!digit(b[i + k])) return Long.MIN_VALUE;
        int y = num(b, i, 4), mo = num(b, i + 4, 2), d = num(b, i + 6, 2), h = num(b, i + 8, 2), mi = num(b, i + 10, 2);
        int sec = 0;
        if (len >= 14 && digit(b[i + 12])) {
            if (!digit(b[i + 13])) return Long.MIN_VALUE;
            sec = num(b, i + 12, 2);
        }
        if (!(y >= 1600 && mo >= 1 && mo <= 12 && d >= 1 && d <= 31 && h <= 23 && mi <= 59 && sec <= 59)) return Long.MIN_VALUE;
        long ms = ((Guide.utcDays(y, mo, d) * 24 + h) * 60 + mi) * 60_000L + sec * 1000L;
        int sp = -1;
        for (int k = i; k < e; k++) {
            if (b[k] == ' ') {
                sp = k;
                break;
            }
        }
        if (sp > i && sp - i + 5 <= len) {
            int o = sp + 1;
            while (o < e && (b[o] & 0xff) <= ' ') o++;
            if (e - o >= 5 && (b[o] == '+' || b[o] == '-')) {
                for (int k = 1; k <= 4; k++) if (!digit(b[o + k])) return Long.MIN_VALUE;
                long off = (num(b, o + 1, 2) * 60L + num(b, o + 3, 2)) * 60_000L;
                ms += b[o] == '+' ? -off : off;
            }
        }
        return ms;
    }

    private static boolean digit(byte x) {
        return x >= '0' && x <= '9';
    }

    private static int num(byte[] b, int from, int len) {
        int v = 0;
        for (int k = 0; k < len; k++) v = v * 10 + (b[from + k] - '0');
        return v;
    }
}
