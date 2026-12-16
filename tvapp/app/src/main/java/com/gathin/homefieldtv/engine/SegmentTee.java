package com.gathin.homefieldtv.engine;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import com.gathin.homefieldtv.breaks.LookAhead;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * The break intros' look-ahead (AheadWatch): a live HLS stream's segments, as the player loads them, copied to its
 * reader while it wants them, so the picture and the sound are read before they reach the screen with no second
 * connection (an account's one stream: StreamGate). The player's loading thread only copies: into the reader's own
 * pieces, a bounded few, and a segment it has no room for is let go, never waited for. A playlist or a key (asked for
 * gzipped) is never copied; nor is anything that isn't plain MPEG-TS (the reader looks at its first bytes).
 */
@OptIn(markerClass = UnstableApi.class)
public final class SegmentTee implements DataSource {
    /** Where the segments go. */
    public interface Sink {
        /** A segment opened (key: LookAhead.key): its copy, or null for none (not wanted now, no room). Quick: never waits. */
        @Nullable Copy begin(String key);
    }

    /** One segment's copy, filled on the player's loading thread. */
    public interface Copy {
        /** Bytes read; false when no more are wanted (no room, or not MPEG-TS). Quick: never waits. */
        boolean write(byte[] b, int off, int len);

        /** Read to its end: the reader has it. */
        void done();

        /** Not read to its end (the load let go, or failed): let go. */
        void drop();
    }

    static final class Factory implements DataSource.Factory {
        private final DataSource.Factory upstream;
        private final Sink sink;

        Factory(DataSource.Factory upstream, Sink sink) {
            this.upstream = upstream;
            this.sink = sink;
        }

        @NonNull @Override public DataSource createDataSource() {
            return new SegmentTee(upstream.createDataSource(), sink);
        }
    }

    private final DataSource upstream;
    private final Sink sink;
    private Copy copy;
    /** Bytes still to come as opened (C.LENGTH_UNSET: not known). */
    private long left;

    SegmentTee(DataSource upstream, Sink sink) {
        this.upstream = upstream;
        this.sink = sink;
    }

    @Override public void addTransferListener(@NonNull TransferListener l) {
        upstream.addTransferListener(l);
    }

    @Override public long open(@NonNull DataSpec spec) throws IOException {
        letGo();
        long n = upstream.open(spec);
        // a segment: never gzipped (a playlist and a key are asked for so)
        if ((spec.flags & DataSpec.FLAG_ALLOW_GZIP) == 0 && spec.httpMethod == DataSpec.HTTP_METHOD_GET) {
            try {
                copy = sink.begin(LookAhead.key(spec.uri.toString(), spec.position, spec.length));
            } catch (RuntimeException e) {
                copy = null;
            }
            left = n;
        }
        return n;
    }

    @Override public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
        int n = upstream.read(buffer, offset, length);
        Copy c = copy;
        if (c == null) return n;
        if (n == C.RESULT_END_OF_INPUT) {
            copy = null;
            c.done();
        } else if (n > 0) {
            if (!c.write(buffer, offset, n)) {
                copy = null;
                c.drop();
            } else if (left != C.LENGTH_UNSET && (left -= n) <= 0) {
                copy = null;
                c.done();
            }
        }
        return n;
    }

    @Nullable @Override public Uri getUri() {
        return upstream.getUri();
    }

    @NonNull @Override public Map<String, List<String>> getResponseHeaders() {
        return upstream.getResponseHeaders();
    }

    @Override public void close() throws IOException {
        letGo();
        upstream.close();
    }

    /** A copy not read to its end goes. */
    private void letGo() {
        Copy c = copy;
        copy = null;
        if (c != null) c.drop();
    }
}
