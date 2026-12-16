package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The look-ahead's tee: a live HLS segment's bytes, as the player reads them, copied to the reader by the segment's key
 * (its address, and where in it for a byte range), finished as the last of them is read; the player's bytes as they
 * were, whatever the copy does. A playlist or a key (asked for gzipped) and anything not a GET are never copied; a copy
 * with no room, or a load let go part way, is let go, and the player reads on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class SegmentTeeTest {
    private static final Uri SEG = Uri.parse("http://provider.invalid/live/hls/1234/seg-42.ts");

    /** A made-up connection: its bytes, read a thousand at a time at most; its length told, or not. */
    private static final class Upstream implements DataSource {
        final byte[] body;
        final boolean told;
        int at, end;

        Upstream(byte[] body, boolean told) {
            this.body = body;
            this.told = told;
        }

        @Override public void addTransferListener(@NonNull TransferListener l) {
            // none
        }

        @Override public long open(@NonNull DataSpec spec) {
            at = (int) spec.position;
            end = spec.length == C.LENGTH_UNSET ? body.length : (int) Math.min(body.length, at + spec.length);
            return told ? end - at : C.LENGTH_UNSET;
        }

        @Override public int read(@NonNull byte[] b, int off, int len) {
            if (at >= end) return C.RESULT_END_OF_INPUT;
            int n = Math.min(Math.min(len, 1_000), end - at);
            System.arraycopy(body, at, b, off, n);
            at += n;
            return n;
        }

        @Nullable @Override public Uri getUri() {
            return SEG;
        }

        @Override public void close() {
            // nothing held
        }
    }

    /** The reader's side: the segments begun, the bytes copied, those finished and let go; room for so many bytes. */
    private static final class Reader implements SegmentTee.Sink {
        final List<String> begun = new ArrayList<>();
        final ByteArrayOutputStream copied = new ByteArrayOutputStream();
        int done, dropped, room = Integer.MAX_VALUE;
        boolean wants = true;

        @Nullable @Override public SegmentTee.Copy begin(String key) {
            begun.add(key);
            if (!wants) return null;
            return new SegmentTee.Copy() {
                @Override public boolean write(byte[] b, int off, int len) {
                    if (copied.size() + len > room) return false;
                    copied.write(b, off, len);
                    return true;
                }

                @Override public void done() {
                    done++;
                }

                @Override public void drop() {
                    dropped++;
                }
            };
        }
    }

    private static byte[] bytes(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (i * 31);
        return b;
    }

    /** The player's read of spec through d: all of it. */
    private static byte[] play(DataSource d, DataSpec spec) throws IOException {
        d.open(spec);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4_096];
        for (int n; (n = d.read(buf, 0, buf.length)) != C.RESULT_END_OF_INPUT; ) out.write(buf, 0, n);
        d.close();
        return out.toByteArray();
    }

    @Test public void aSegmentIsCopiedAsThePlayerReadsIt() throws IOException {
        byte[] seg = bytes(10_000);
        Reader r = new Reader();
        byte[] played = play(new SegmentTee(new Upstream(seg, true), r), new DataSpec.Builder().setUri(SEG).build());
        assertArrayEquals(seg, played);
        assertEquals(Collections.singletonList(SEG.toString()), r.begun);
        assertArrayEquals(seg, r.copied.toByteArray());
        assertEquals(1, r.done);
        assertEquals(0, r.dropped);
    }

    @Test public void aLengthNotToldIsFinishedAtItsEnd() throws IOException {
        byte[] seg = bytes(5_500);
        Reader r = new Reader();
        assertArrayEquals(seg, play(new SegmentTee(new Upstream(seg, false), r), new DataSpec.Builder().setUri(SEG).build()));
        assertArrayEquals(seg, r.copied.toByteArray());
        assertEquals(1, r.done);
        assertEquals(0, r.dropped);
    }

    @Test public void aByteRangeIsKeyedByWhereItStarts() throws IOException {
        byte[] all = bytes(10_000);
        Reader r = new Reader();
        byte[] played = play(new SegmentTee(new Upstream(all, true), r),
                new DataSpec.Builder().setUri(SEG).setPosition(3_760).setLength(2_000).build());
        assertEquals(2_000, played.length);
        assertEquals(Collections.singletonList(SEG + "#3760"), r.begun);
        assertArrayEquals(played, r.copied.toByteArray());
        assertEquals(1, r.done);
    }

    @Test public void aPlaylistAKeyOrAPostIsNeverCopied() throws IOException {
        byte[] body = bytes(3_000);
        Reader r = new Reader();
        SegmentTee tee = new SegmentTee(new Upstream(body, true), r);
        assertArrayEquals(body, play(tee, new DataSpec.Builder().setUri(SEG).setFlags(DataSpec.FLAG_ALLOW_GZIP).build()));
        assertArrayEquals(body, play(tee, new DataSpec.Builder().setUri(SEG).setHttpMethod(DataSpec.HTTP_METHOD_POST).build()));
        assertTrue(r.begun.isEmpty());
        assertEquals(0, r.copied.size());
    }

    @Test public void aCopyWithNoRoomIsLetGoAndThePlayerReadsOn() throws IOException {
        byte[] seg = bytes(10_000);
        Reader r = new Reader();
        r.room = 2_500;
        assertArrayEquals(seg, play(new SegmentTee(new Upstream(seg, true), r), new DataSpec.Builder().setUri(SEG).build()));
        assertEquals(2_000, r.copied.size());
        assertEquals(1, r.dropped);
        assertEquals(0, r.done);
    }

    @Test public void aLoadLetGoPartWayLetsItsCopyGo() throws IOException {
        byte[] seg = bytes(10_000);
        Reader r = new Reader();
        SegmentTee tee = new SegmentTee(new Upstream(seg, true), r);
        tee.open(new DataSpec.Builder().setUri(SEG).build());
        byte[] buf = new byte[1_000];
        for (int i = 0; i < 3; i++) assertEquals(1_000, tee.read(buf, 0, buf.length));
        tee.close();
        assertEquals(3_000, r.copied.size());
        assertEquals(1, r.dropped);
        assertEquals(0, r.done);
        // the next segment on the same connection starts its own copy
        assertArrayEquals(seg, play(tee, new DataSpec.Builder().setUri(SEG).build()));
        assertEquals(2, r.begun.size());
        assertEquals(1, r.done);
    }

    @Test public void noReaderReadingNoCopy() throws IOException {
        byte[] seg = bytes(4_000);
        Reader r = new Reader();
        r.wants = false;
        assertArrayEquals(seg, play(new SegmentTee(new Upstream(seg, true), r), new DataSpec.Builder().setUri(SEG).build()));
        assertEquals(1, r.begun.size());
        assertEquals(0, r.copied.size());
    }
}
