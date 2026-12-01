package com.gathin.homefieldtv.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A file's own chapters, for the film player's Skip Intro, Skip Recap and Skip Credits: TorBox's remuxes and web-dls
 * often carry them, named "Intro", "Opening", "OP", "Recap", "Previously", "Credits", "End Credits", "Outro", "ED". Read
 * with a few small reads of the file (Bytes: HTTP range reads of TorBox's copy, which allows a second connection; never
 * a playlist's), never the whole of it:
 *
 * <pre>
 *   Matroska   the EBML header, the Segment, its SeekHead (where Chapters and Info are), else its top-level elements one
 *              header at a time up to the first Cluster; Chapters' default edition, its top-level ChapterAtoms (start,
 *              end, name); Info's Duration for the last one's end
 *   MP4        the top-level boxes one header at a time up to moov (at the start or after mdat), moov read whole: Nero's
 *              chapters (udta/chpl), else a QuickTime chapter track (tref/chap to a text track, its samples' times
 *              from stts and each name read from where stsc, stco or co64 and stsz put it)
 * </pre>
 *
 * Pure apart from the reads asked of Bytes. kind() says which chapters are skippable by their names.
 */
public final class Chapters {
    private Chapters() {}

    public static final int NONE = -1, INTRO = 0, RECAP = 1, CREDITS = 2;
    /** The first read, and the most of a file's moov box read whole. */
    static final int HEAD = 64 * 1024, MOOV_MOST = 12 << 20;

    /** A chapter: from startMs to endMs (-1: to the file's end), its name. */
    public static final class Chapter {
        public final long startMs, endMs;
        public final String name;

        public Chapter(long startMs, long endMs, String name) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.name = name == null ? "" : name;
        }

        @Override public String toString() {
            return name + "@" + startMs + "-" + endMs;
        }
    }

    /** Where a file's bytes come from. */
    public interface Bytes {
        /** Up to length bytes from offset (fewer at the file's end, none past it). */
        byte[] read(long offset, int length) throws IOException;
    }

    /** The chapters of the file Bytes reads (none when it has none, or is neither Matroska nor MP4). */
    public static List<Chapter> read(Bytes b) throws IOException {
        byte[] head = b.read(0, HEAD);
        if (head.length >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45 && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3) {
            return mkv(b, head);
        }
        if (head.length >= 8 && isBox(head, 4)) return mp4(b, head);
        return Collections.emptyList();
    }

    /**
     * Pure: which kind of skippable part a chapter's name says: INTRO ("Intro", "Opening", "Opening Credits", "Title
     * Sequence", "OP", "OP1"), RECAP ("Recap", "Previously", "Previously on …"), CREDITS ("Credits", "End Credits",
     * "Closing Credits", "Outro", "ED", "Ending"); NONE for the rest ("Chapter 3", "The Lighthouse").
     */
    public static int kind(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_\\-.:]+", " ").trim();
        if (n.isEmpty()) return NONE;
        if (n.startsWith("recap") || n.startsWith("previously")) return RECAP;
        if (n.equals("op") || n.matches("op ?\\d{1,2}") || n.startsWith("intro") || n.startsWith("opening") || n.equals("title sequence")
                || n.equals("main titles") || n.equals("main title") || n.equals("theme") || n.equals("theme song")) return INTRO;
        if (n.equals("ed") || n.matches("ed ?\\d{1,2}") || n.startsWith("ending") || n.startsWith("outro") || n.equals("end")
                || n.equals("credits") || n.endsWith(" credits") && !n.startsWith("opening") || n.equals("end titles") || n.equals("closing")) {
            return CREDITS;
        }
        return NONE;
    }

    // ---- Matroska ---------------------------------------------------------------------------------------------------

    static final int EBML = 0x1A45DFA3, SEGMENT = 0x18538067, SEEK_HEAD = 0x114D9B74, SEEK = 0x4DBB, SEEK_ID = 0x53AB,
            SEEK_POSITION = 0x53AC, INFO = 0x1549A966, DURATION = 0x4489, TIMECODE_SCALE = 0x2AD7B1, CHAPTERS = 0x1043A770,
            EDITION = 0x45B9, EDITION_DEFAULT = 0x45DB, EDITION_HIDDEN = 0x45BD, ATOM = 0xB6, TIME_START = 0x91, TIME_END = 0x92,
            FLAG_HIDDEN = 0x98, FLAG_ENABLED = 0x4598, DISPLAY = 0x80, STRING = 0x85, CLUSTER = 0x1F43B675;

    /** An element's header: its id, where its data starts, its size (-1: not known). */
    static final class El {
        int id;
        long data, size;
        int head;
    }

    /** Reads an element's header at off in buf (whose first byte is at base in the file); null when it doesn't fit. */
    static El el(byte[] buf, int off) {
        if (off >= buf.length) return null;
        int first = buf[off] & 0xFF;
        int idLen = first >= 0x80 ? 1 : first >= 0x40 ? 2 : first >= 0x20 ? 3 : first >= 0x10 ? 4 : 0;
        if (idLen == 0 || off + idLen >= buf.length) return null;
        int id = 0;
        for (int i = 0; i < idLen; i++) id = id << 8 | buf[off + i] & 0xFF;
        int s = buf[off + idLen] & 0xFF, len = 1, mask = 0x80;
        while (len <= 8 && (s & mask) == 0) {
            len++;
            mask >>= 1;
        }
        if (len > 8 || off + idLen + len > buf.length) return null;
        long size = s & (mask - 1);
        boolean unknown = size == mask - 1;
        for (int i = 1; i < len; i++) {
            int x = buf[off + idLen + i] & 0xFF;
            size = size << 8 | x;
            if (x != 0xFF) unknown = false;
        }
        El e = new El();
        e.id = id;
        e.head = idLen + len;
        e.data = off + e.head;
        e.size = unknown ? -1 : size;
        return e;
    }

    private static long uint(byte[] b, long from, long size) {
        long v = 0;
        for (long i = 0; i < size && from + i < b.length; i++) v = v << 8 | b[(int) (from + i)] & 0xFF;
        return v;
    }

    private static double fl(byte[] b, long from, long size) {
        long bits = uint(b, from, size);
        return size == 4 ? Float.intBitsToFloat((int) bits) : size == 8 ? Double.longBitsToDouble(bits) : 0;
    }

    private static byte[] bytesAt(Bytes b, byte[] head, long offset, long size) throws IOException {
        if (size < 0 || size > MOOV_MOST) return null;
        if (offset + size <= head.length) {
            byte[] out = new byte[(int) size];
            System.arraycopy(head, (int) offset, out, 0, (int) size);
            return out;
        }
        byte[] got = b.read(offset, (int) size);
        return got.length < size ? null : got;
    }

    private static List<Chapter> mkv(Bytes b, byte[] head) throws IOException {
        El ebml = el(head, 0);
        if (ebml == null || ebml.id != EBML || ebml.size < 0) return Collections.emptyList();
        El seg = el(head, (int) (ebml.data + ebml.size));
        if (seg == null || seg.id != SEGMENT) return Collections.emptyList();
        long segStart = seg.data;
        long chaptersAt = -1, infoAt = -1;
        double duration = 0;
        long scale = 1_000_000L;
        byte[] chapters = null;
        // The Segment's top-level elements, one header at a time (from the first read while it lasts).
        long at = segStart;
        for (int n = 0; n < 64; n++) {
            byte[] h = at + 16 <= head.length ? head : b.read(at, 16);
            int off = h == head ? (int) at : 0;
            El e = el(h, off);
            if (e == null || e.size < 0) break;
            long data = at + e.head;
            if (e.id == SEEK_HEAD) {
                byte[] d = bytesAt(b, head, data, e.size);
                if (d != null) {
                    long[] found = seekHead(d);
                    if (found[0] >= 0) chaptersAt = segStart + found[0];
                    if (found[1] >= 0) infoAt = segStart + found[1];
                }
            } else if (e.id == INFO) {
                byte[] d = bytesAt(b, head, data, e.size);
                if (d != null) {
                    double[] di = info(d);
                    duration = di[0];
                    scale = (long) di[1];
                }
                infoAt = -2;
            } else if (e.id == CHAPTERS) {
                chapters = bytesAt(b, head, data, e.size);
                chaptersAt = -2;
            } else if (e.id == CLUSTER) {
                break;
            }
            if (chapters != null && infoAt == -2) break;
            at = data + e.size;
        }
        // Where the SeekHead put them (after the Clusters, or past where the headers were looked at).
        if (chapters == null && chaptersAt >= 0) chapters = element(b, head, chaptersAt, CHAPTERS);
        if (infoAt >= 0) {
            byte[] d = element(b, head, infoAt, INFO);
            if (d != null) {
                double[] di = info(d);
                duration = di[0];
                scale = (long) di[1];
            }
        }
        if (chapters == null) return Collections.emptyList();
        long durationMs = duration > 0 ? Math.round(duration * scale / 1_000_000.0) : -1;
        return chaptersOf(chapters, durationMs);
    }

    /** An element's data at the file's offset where its header starts (checked to be id); null when it isn't. */
    private static byte[] element(Bytes b, byte[] head, long offset, int id) throws IOException {
        byte[] h = offset + 16 <= head.length ? head : b.read(offset, 16);
        El e = el(h, h == head ? (int) offset : 0);
        if (e == null || e.id != id || e.size < 0) return null;
        return bytesAt(b, head, offset + e.head, e.size);
    }

    /** Pure: the SeekHead's positions of Chapters and Info (relative to the Segment's data; -1 for none). */
    static long[] seekHead(byte[] d) {
        long[] out = {-1, -1};
        int off = 0;
        while (off < d.length) {
            El s = el(d, off);
            if (s == null || s.size < 0) break;
            if (s.id == SEEK) {
                int id = 0;
                long pos = -1;
                int o = (int) s.data;
                while (o < s.data + s.size) {
                    El c = el(d, o);
                    if (c == null || c.size < 0) break;
                    if (c.id == SEEK_ID) id = (int) uint(d, c.data, c.size);
                    else if (c.id == SEEK_POSITION) pos = uint(d, c.data, c.size);
                    o = (int) (c.data + c.size);
                }
                if (id == CHAPTERS) out[0] = pos;
                else if (id == INFO) out[1] = pos;
            }
            off = (int) (s.data + s.size);
        }
        return out;
    }

    /** Pure: Info's Duration (in its timecode scale's units) and the scale (ns, 1 000 000 when not given). */
    static double[] info(byte[] d) {
        double dur = 0;
        double scale = 1_000_000;
        int off = 0;
        while (off < d.length) {
            El e = el(d, off);
            if (e == null || e.size < 0) break;
            if (e.id == DURATION) dur = fl(d, e.data, e.size);
            else if (e.id == TIMECODE_SCALE) scale = uint(d, e.data, e.size);
            off = (int) (e.data + e.size);
        }
        return new double[]{dur, scale <= 0 ? 1_000_000 : scale};
    }

    /** Pure: the chapters in Chapters' data: the default edition's (else the first shown), its top-level atoms in order. */
    static List<Chapter> chaptersOf(byte[] d, long durationMs) {
        List<byte[]> editions = new ArrayList<>();
        int chosen = -1, off = 0;
        while (off < d.length) {
            El e = el(d, off);
            if (e == null || e.size < 0) break;
            if (e.id == EDITION) {
                byte[] ed = new byte[(int) e.size];
                System.arraycopy(d, (int) e.data, ed, 0, ed.length);
                boolean def = false, hidden = false;
                int o = 0;
                while (o < ed.length) {
                    El c = el(ed, o);
                    if (c == null || c.size < 0) break;
                    if (c.id == EDITION_DEFAULT) def = uint(ed, c.data, c.size) != 0;
                    if (c.id == EDITION_HIDDEN) hidden = uint(ed, c.data, c.size) != 0;
                    o = (int) (c.data + c.size);
                }
                if (def && chosen < 0) chosen = editions.size();
                if (!hidden || editions.isEmpty()) editions.add(ed);
            }
            off = (int) (e.data + e.size);
        }
        if (editions.isEmpty()) return Collections.emptyList();
        byte[] ed = editions.get(chosen >= 0 && chosen < editions.size() ? chosen : 0);
        List<long[]> times = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int o = 0;
        while (o < ed.length) {
            El c = el(ed, o);
            if (c == null || c.size < 0) break;
            if (c.id == ATOM) {
                long start = -1, end = -1;
                boolean shown = true;
                String name = "";
                int a = (int) c.data;
                while (a < c.data + c.size) {
                    El x = el(ed, a);
                    if (x == null || x.size < 0) break;
                    if (x.id == TIME_START) start = uint(ed, x.data, x.size);
                    else if (x.id == TIME_END) end = uint(ed, x.data, x.size);
                    else if (x.id == FLAG_HIDDEN) shown &= uint(ed, x.data, x.size) == 0;
                    else if (x.id == FLAG_ENABLED) shown &= uint(ed, x.data, x.size) != 0;
                    else if (x.id == DISPLAY && name.isEmpty()) name = display(ed, x);
                    a = (int) (x.data + x.size);
                }
                if (start >= 0 && shown) {
                    times.add(new long[]{start / 1_000_000L, end >= 0 ? end / 1_000_000L : -1});
                    names.add(name);
                }
            }
            o = (int) (c.data + c.size);
        }
        return ordered(times, names, durationMs);
    }

    private static String display(byte[] d, El display) {
        int o = (int) display.data;
        while (o < display.data + display.size) {
            El s = el(d, o);
            if (s == null || s.size < 0) break;
            if (s.id == STRING) return new String(d, (int) s.data, (int) s.size, StandardCharsets.UTF_8).trim();
            o = (int) (s.data + s.size);
        }
        return "";
    }

    /** Chapters in order of their starts, each ending where it says, else where the next starts (the last: at the file's end). */
    private static List<Chapter> ordered(List<long[]> times, List<String> names, long durationMs) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) idx.add(i);
        idx.sort((x, y) -> Long.compare(times.get(x)[0], times.get(y)[0]));
        List<Chapter> out = new ArrayList<>(idx.size());
        for (int k = 0; k < idx.size(); k++) {
            long[] t = times.get(idx.get(k));
            long end = t[1] > t[0] ? t[1] : k + 1 < idx.size() ? times.get(idx.get(k + 1))[0] : durationMs > t[0] ? durationMs : -1;
            out.add(new Chapter(t[0], end, names.get(idx.get(k))));
        }
        return out;
    }

    // ---- MP4 --------------------------------------------------------------------------------------------------------

    private static boolean isBox(byte[] b, int typeAt) {
        for (int i = 0; i < 4; i++) {
            int c = b[typeAt + i] & 0xFF;
            if (c < 0x20 || c > 0x7E) return false;
        }
        String t = new String(b, typeAt, 4, StandardCharsets.ISO_8859_1);
        return t.equals("ftyp") || t.equals("moov") || t.equals("mdat") || t.equals("free") || t.equals("wide") || t.equals("skip");
    }

    private static List<Chapter> mp4(Bytes b, byte[] head) throws IOException {
        long at = 0;
        for (int n = 0; n < 32; n++) {
            byte[] h = at + 16 <= head.length ? head : b.read(at, 16);
            int off = h == head ? (int) at : 0;
            if (h.length < off + 8) break;
            long size = uint(h, off, 4);
            String type = new String(h, off + 4, 4, StandardCharsets.ISO_8859_1);
            int hl = 8;
            if (size == 1) {
                if (h.length < off + 16) break;
                size = uint(h, off + 8, 8);
                hl = 16;
            }
            if (size == 0 || size < hl) break;
            if (type.equals("moov")) {
                byte[] moov = bytesAt(b, head, at + hl, size - hl);
                return moov == null ? Collections.<Chapter>emptyList() : moovChapters(b, moov);
            }
            at += size;
        }
        return Collections.emptyList();
    }

    /** A box inside a parent's data: its type, where its data starts and its end; found by path ("udta/chpl"). */
    static int[] box(byte[] d, int from, int to, String type) {
        int at = from;
        while (at + 8 <= to) {
            long size = uint(d, at, 4);
            int hl = 8;
            if (size == 1 && at + 16 <= to) {
                size = uint(d, at + 8, 8);
                hl = 16;
            } else if (size == 0) {
                size = to - at;
            }
            if (size < hl || at + size > to) return null;
            String t = new String(d, at + 4, 4, StandardCharsets.ISO_8859_1);
            if (t.equals(type)) return new int[]{at + hl, (int) (at + size)};
            at += (int) size;
        }
        return null;
    }

    private static List<int[]> boxes(byte[] d, int from, int to, String type) {
        List<int[]> out = new ArrayList<>();
        int at = from;
        while (at + 8 <= to) {
            long size = uint(d, at, 4);
            if (size < 8 || at + size > to) break;
            String t = new String(d, at + 4, 4, StandardCharsets.ISO_8859_1);
            if (t.equals(type)) out.add(new int[]{at + 8, (int) (at + size)});
            at += (int) size;
        }
        return out;
    }

    private static int[] path(byte[] d, int from, int to, String... types) {
        int[] r = {from, to};
        for (String t : types) {
            r = box(d, r[0], r[1], t);
            if (r == null) return null;
        }
        return r;
    }

    /** moov's chapters: Nero's chpl, else a QuickTime chapter track. */
    static List<Chapter> moovChapters(Bytes b, byte[] moov) throws IOException {
        long durationMs = -1;
        int[] mvhd = box(moov, 0, moov.length, "mvhd");
        if (mvhd != null) {
            int v = moov[mvhd[0]] & 0xFF;
            long scale = v == 1 ? uint(moov, mvhd[0] + 20, 4) : uint(moov, mvhd[0] + 12, 4);
            long dur = v == 1 ? uint(moov, mvhd[0] + 24, 8) : uint(moov, mvhd[0] + 16, 4);
            if (scale > 0) durationMs = dur * 1000L / scale;
        }
        int[] chpl = path(moov, 0, moov.length, "udta", "chpl");
        if (chpl != null) {
            List<Chapter> c = chpl(moov, chpl[0], chpl[1], durationMs);
            if (!c.isEmpty()) return c;
        }
        return chapterTrack(b, moov, durationMs);
    }

    /** Pure: Nero's chapters (its start times in 100 ns, each name after its length). */
    static List<Chapter> chpl(byte[] d, int from, int to, long durationMs) {
        int at = from;
        if (at + 5 > to) return Collections.emptyList();
        int version = d[at] & 0xFF;
        at += 4;
        if (version != 0) at += 4;
        if (at >= to) return Collections.emptyList();
        int n = d[at++] & 0xFF;
        List<long[]> times = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < n && at + 9 <= to; i++) {
            long start = uint(d, at, 8) / 10_000L;
            int len = d[at + 8] & 0xFF;
            at += 9;
            if (at + len > to) break;
            names.add(new String(d, at, len, StandardCharsets.UTF_8).trim());
            times.add(new long[]{start, -1});
            at += len;
        }
        return ordered(times, names, durationMs);
    }

    /** A QuickTime chapter track: the track another's tref/chap names; its samples' names read where they are. */
    private static List<Chapter> chapterTrack(Bytes b, byte[] moov, long durationMs) throws IOException {
        List<int[]> traks = boxes(moov, 0, moov.length, "trak");
        long chapterId = -1;
        for (int[] t : traks) {
            int[] chap = path(moov, t[0], t[1], "tref", "chap");
            if (chap != null && chap[1] - chap[0] >= 4) {
                chapterId = uint(moov, chap[0], 4);
                break;
            }
        }
        if (chapterId < 0) return Collections.emptyList();
        for (int[] t : traks) {
            int[] tkhd = box(moov, t[0], t[1], "tkhd");
            if (tkhd == null) continue;
            int v = moov[tkhd[0]] & 0xFF;
            long id = uint(moov, tkhd[0] + (v == 1 ? 20 : 12), 4);
            if (id != chapterId) continue;
            int[] mdhd = path(moov, t[0], t[1], "mdia", "mdhd");
            int[] stbl = path(moov, t[0], t[1], "mdia", "minf", "stbl");
            if (mdhd == null || stbl == null) return Collections.emptyList();
            int mv = moov[mdhd[0]] & 0xFF;
            long scale = uint(moov, mdhd[0] + (mv == 1 ? 20 : 12), 4);
            if (scale <= 0) return Collections.emptyList();
            long[] starts = sampleStarts(moov, stbl, scale);
            long[] offsets = sampleOffsets(moov, stbl);
            int[] sizes = sampleSizes(moov, stbl);
            int n = Math.min(starts.length, Math.min(offsets.length, sizes.length));
            List<long[]> times = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < n && i < 200; i++) {
                byte[] s = b.read(offsets[i], Math.min(Math.max(2, sizes[i]), 1024));
                names.add(sampleText(s));
                times.add(new long[]{starts[i], -1});
            }
            return ordered(times, names, durationMs);
        }
        return Collections.emptyList();
    }

    /** Pure: a text sample's words (its 16-bit length, then UTF-8, or UTF-16 after its byte-order mark). */
    static String sampleText(byte[] s) {
        if (s == null || s.length < 2) return "";
        int len = (int) Math.min(uint(s, 0, 2), s.length - 2);
        if (len >= 2 && (s[2] & 0xFF) == 0xFE && (s[3] & 0xFF) == 0xFF) return new String(s, 4, len - 2, StandardCharsets.UTF_16BE).trim();
        if (len >= 2 && (s[2] & 0xFF) == 0xFF && (s[3] & 0xFF) == 0xFE) return new String(s, 4, len - 2, StandardCharsets.UTF_16LE).trim();
        return new String(s, 2, len, StandardCharsets.UTF_8).trim();
    }

    private static long[] sampleStarts(byte[] d, int[] stbl, long scale) {
        int[] stts = box(d, stbl[0], stbl[1], "stts");
        if (stts == null) return new long[0];
        long entries = uint(d, stts[0] + 4, 4);
        List<Long> out = new ArrayList<>();
        long t = 0;
        for (int e = 0; e < entries && stts[0] + 8 + e * 8 + 8 <= stts[1]; e++) {
            long count = uint(d, stts[0] + 8 + e * 8, 4), delta = uint(d, stts[0] + 12 + e * 8, 4);
            for (long i = 0; i < count && out.size() < 1000; i++) {
                out.add(t * 1000L / scale);
                t += delta;
            }
        }
        long[] a = new long[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    private static int[] sampleSizes(byte[] d, int[] stbl) {
        int[] stsz = box(d, stbl[0], stbl[1], "stsz");
        if (stsz == null) return new int[0];
        long fixed = uint(d, stsz[0] + 4, 4), count = Math.min(1000, uint(d, stsz[0] + 8, 4));
        int[] out = new int[(int) count];
        for (int i = 0; i < count; i++) out[i] = (int) (fixed != 0 ? fixed : uint(d, stsz[0] + 12 + i * 4L, 4));
        return out;
    }

    private static long[] sampleOffsets(byte[] d, int[] stbl) {
        int[] stco = box(d, stbl[0], stbl[1], "stco");
        int[] co64 = stco == null ? box(d, stbl[0], stbl[1], "co64") : null;
        int[] stsc = box(d, stbl[0], stbl[1], "stsc");
        int[] sizes = sampleSizes(d, stbl);
        if (stco == null && co64 == null || stsc == null) return new long[0];
        int[] co = stco != null ? stco : co64;
        int w = stco != null ? 4 : 8;
        long chunks = uint(d, co[0] + 4, 4);
        long entries = uint(d, stsc[0] + 4, 4);
        List<Long> out = new ArrayList<>();
        int sample = 0;
        for (long c = 1; c <= chunks && sample < sizes.length; c++) {
            long perChunk = 1;
            for (int e = 0; e < entries; e++) {
                long first = uint(d, stsc[0] + 8 + e * 12, 4);
                if (first <= c) perChunk = uint(d, stsc[0] + 12 + e * 12, 4);
            }
            long off = uint(d, co[0] + 8 + (c - 1) * w, w);
            for (long i = 0; i < perChunk && sample < sizes.length; i++) {
                out.add(off);
                off += sizes[sample++];
            }
        }
        long[] a = new long[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }
}
