package com.gathin.homefieldtv.engine;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;

import com.gathin.homefieldtv.captions.AudioTee;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A stream for Media3, as the live player and the film player both open it: the playlist's own user agent and
 * referrer, redirects followed across http and https, HLS when the address says so (or when a first try says it is).
 * A live channel's MPEG-TS goes through LiveHttp, which connects a dropped stream again itself; its HLS, the archive and
 * films through Media3's own HTTP. Every one of them one stream at a time (StreamGate). The address is never logged: it
 * can hold the login.
 */
@OptIn(markerClass = UnstableApi.class)
public final class Streams {
    private Streams() {}

    /** What a stream is for: a live channel, a programme from the archive, a film or an episode. */
    public static final int LIVE = 0, ARCHIVE = 1, FILM = 2;
    /** The least a live HLS stream plays behind its live edge. */
    public static final long LIVE_MIN_OFFSET_MS = 4_000L;

    public static boolean looksHls(String url) {
        return url != null && url.toLowerCase(Locale.ROOT).contains(".m3u8");
    }

    /** A film's or an episode's stream (VodActivity). */
    public static MediaSource source(String url, String userAgent, String referrer, boolean asHls) {
        return source(url, userAgent, referrer, asHls, FILM);
    }

    public static MediaSource source(String url, String userAgent, String referrer, boolean asHls, int kind) {
        return source(url, userAgent, referrer, asHls, kind, null);
    }

    /**
     * As above; a live HLS stream's segments also copied, as they load, to tee (the break intros' look-ahead), when
     * there is one: no second connection, the player's own bytes.
     */
    public static MediaSource source(String url, String userAgent, String referrer, boolean asHls, int kind,
            @Nullable SegmentTee.Sink tee) {
        return source(url, userAgent, referrer, asHls, kind, tee, null);
    }

    /**
     * As above; and the stream's sound, as it is read out of what loads, also handed to sound (the automatic
     * subtitles' look-ahead: captions.AudioTee), when there is one: its extractors are wrapped, nothing else changes.
     */
    public static MediaSource source(String url, String userAgent, String referrer, boolean asHls, int kind,
            @Nullable SegmentTee.Sink tee, @Nullable AudioTee sound) {
        String agent = userAgent == null || userAgent.isEmpty() ? Fetch.AGENT : userAgent;
        int session = StreamGate.newSession();
        boolean live = kind == LIVE;
        DataSource.Factory f;
        if (live && !asHls) {
            f = new LiveHttp.Factory(agent, referrer, session);
        } else {
            // A live HLS stream's playlists and segments: a dead connection let go sooner than a film's (8 s, not 20).
            DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(live ? 8_000 : 15_000)
                    .setReadTimeoutMs(live ? 8_000 : 20_000)
                    .setUserAgent(agent);
            if (referrer != null && !referrer.isEmpty()) {
                Map<String, String> headers = new HashMap<>();
                headers.put("Referer", referrer);
                http.setDefaultRequestProperties(headers);
            }
            f = new Gated.Factory(http, session, live);
            // A live HLS stream's playlists fetched ahead for the channels either side (ZapAhead) read from memory first.
            if (live) f = new Ahead.Factory(f);
            if (live && asHls && tee != null) f = new SegmentTee.Factory(f, tee);
        }
        MediaItem.Builder item = new MediaItem.Builder().setUri(url);
        if (asHls) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        // A live HLS stream played at least LIVE_MIN_OFFSET_MS behind its edge (a playlist asking for less, a low-latency
        // one, would sit where a segment a moment late stalls it).
        if (live && asHls) {
            item.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder().setMinOffsetMs(LIVE_MIN_OFFSET_MS).build());
        }
        if (sound != null) {
            try {
                return heard(f, item.build(), asHls, live, sound);
            } catch (RuntimeException | LinkageError e) {
                // The usual way, then: the subtitles listen at the speaker.
            }
        }
        DefaultMediaSourceFactory media = new DefaultMediaSourceFactory(f);
        if (live) media.setLoadErrorHandlingPolicy(new LiveRetries(!asHls));
        return media.createMediaSource(item.build());
    }

    /**
     * The same source as Media3's default factory makes for the item, with its extractors wrapped so the sound they
     * read is also handed on. HLS is given its extractors only by its own factory, set up here as the default one
     * sets it up (subtitles parsed as they are read).
     */
    private static MediaSource heard(DataSource.Factory f, MediaItem item, boolean asHls, boolean live, AudioTee sound) {
        if (asHls) {
            HlsMediaSource.Factory hls = new HlsMediaSource.Factory(f)
                    .setExtractorFactory(sound.wrap(new DefaultHlsExtractorFactory()))
                    .setSubtitleParserFactory(new DefaultSubtitleParserFactory())
                    .experimentalParseSubtitlesDuringExtraction(true);
            if (live) hls.setLoadErrorHandlingPolicy(new LiveRetries(false));
            return hls.createMediaSource(item);
        }
        DefaultMediaSourceFactory media = new DefaultMediaSourceFactory(f, sound.wrap(new DefaultExtractorsFactory()));
        if (live) media.setLoadErrorHandlingPolicy(new LiveRetries(true));
        return media.createMediaSource(item);
    }

    /**
     * How a live stream's failed loads are tried again. Its MPEG-TS has been connected again by LiveHttp for
     * LiveHttp.AGAIN_FOR_MS already: the player is told at once (LiveTv's tries, another copy). Its HLS: quickly, 100,
     * 300, 700 ms then every 1.5 s (Media3's own waits a second more each time, up to five), and a segment or playlist
     * not found or refused a few times too (a live one can be a moment early), before the player is told.
     */
    public static final class LiveRetries extends DefaultLoadErrorHandlingPolicy {
        private final boolean progressive;

        public LiveRetries(boolean progressive) {
            super(progressive ? 1 : 8);
            this.progressive = progressive;
        }

        @Override public long getRetryDelayMsFor(@NonNull LoadErrorHandlingPolicy.LoadErrorInfo info) {
            return delay(progressive, info.exception, info.errorCount, super.getRetryDelayMsFor(info));
        }

        /** Pure: the wait before the errorCount'th try again (C.TIME_UNSET: none; Media3's own answer given). */
        static long delay(boolean progressive, IOException e, int errorCount, long media3) {
            if (progressive) return C.TIME_UNSET;
            if (media3 == C.TIME_UNSET) {
                int code = StreamStats.http(e);
                boolean early = code == 403 || code == 404 || code == 410 || code >= 500;
                return early && errorCount <= 3 ? 300L * errorCount : C.TIME_UNSET;
            }
            long[] waits = {100, 300, 700, 1_500};
            return waits[Math.max(0, Math.min(waits.length - 1, errorCount - 1))];
        }
    }

    /**
     * A live HLS stream's playlist fetched ahead (ZapAhead, while the channel before played) read from memory: only a
     * whole GET of exactly the address kept, once, while still fresh (AheadCache); its address after redirects given as
     * its own, so the playlist's relative addresses resolve as they would have. Anything else goes to the network.
     */
    static final class Ahead implements DataSource {
        static final class Factory implements DataSource.Factory {
            private final DataSource.Factory upstream;

            Factory(DataSource.Factory upstream) {
                this.upstream = upstream;
            }

            @NonNull @Override public DataSource createDataSource() {
                return new Ahead(upstream.createDataSource());
            }
        }

        private final DataSource upstream;
        private byte[] kept;
        private int at;
        private Uri keptUri;

        Ahead(DataSource upstream) {
            this.upstream = upstream;
        }

        @Override public void addTransferListener(@NonNull TransferListener l) {
            upstream.addTransferListener(l);
        }

        @Override public long open(@NonNull DataSpec spec) throws IOException {
            kept = null;
            if (whole(spec)) {
                AheadCache.Entry e = ZapAhead.CACHE.take(spec.uri.toString(), StreamGate.now());
                if (e != null) {
                    kept = e.bytes;
                    at = 0;
                    keptUri = Uri.parse(e.finalUrl);
                    return kept.length;
                }
            }
            return upstream.open(spec);
        }

        /** Pure enough: a plain GET of a whole resource (a playlist as Media3 asks for one). */
        static boolean whole(DataSpec spec) {
            return spec.httpMethod == DataSpec.HTTP_METHOD_GET && spec.position == 0 && spec.length == C.LENGTH_UNSET
                    && spec.httpBody == null;
        }

        @Override public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
            if (kept == null) return upstream.read(buffer, offset, length);
            if (length == 0) return 0;
            if (at >= kept.length) return C.RESULT_END_OF_INPUT;
            int n = Math.min(length, kept.length - at);
            System.arraycopy(kept, at, buffer, offset, n);
            at += n;
            return n;
        }

        @Nullable @Override public Uri getUri() {
            return kept != null ? keptUri : upstream.getUri();
        }

        @NonNull @Override public Map<String, List<String>> getResponseHeaders() {
            return kept != null ? java.util.Collections.emptyMap() : upstream.getResponseHeaders();
        }

        @Override public void close() throws IOException {
            if (kept != null) {
                kept = null;
                keptUri = null;
                return;
            }
            upstream.close();
        }
    }

    /**
     * Media3's HTTP for one stream, through StreamGate (one stream at a time: another stream's connections closed or
     * waited for first; this stream's own playlists and segments don't wait for each other), its bytes counted for the
     * play log, and a live stream's loading thread favoured as LiveHttp's is. A live stream's connection can be told to
     * stop by the next stream (StreamGate kill): its next read ends it, so a channel change waits for one read of the
     * last channel's segment rather than for the rest of it (up to StreamGate.WAIT_MS before).
     */
    static final class Gated implements DataSource, StreamGate.Closable {
        static final class Factory implements DataSource.Factory {
            private final DataSource.Factory upstream;
            private final int session;
            private final boolean live;

            Factory(DataSource.Factory upstream, int session, boolean live) {
                this.upstream = upstream;
                this.session = session;
                this.live = live;
            }

            @NonNull @Override public DataSource createDataSource() {
                return new Gated(upstream.createDataSource(), session, live);
            }
        }

        private final DataSource upstream;
        private final int session;
        private final boolean live;
        private StreamGate.Entry entry;
        /** A newer stream wants the connection: the next read ends this one. */
        private volatile boolean killed;

        Gated(DataSource upstream, int session, boolean live) {
            this.upstream = upstream;
            this.session = session;
            this.live = live;
        }

        @Override public void addTransferListener(@NonNull TransferListener l) {
            upstream.addTransferListener(l);
        }

        @Override public long open(@NonNull DataSpec spec) throws IOException {
            if (live) LiveHttp.favour();
            if (entry == null) {
                try {
                    // Live: closable by the next stream (its next read ends); a film's and the archive's waited for.
                    entry = StreamGate.enter(session, live ? this : null);
                    killed = false;
                } catch (InterruptedException e) {
                    if (!(e instanceof StreamGate.Superseded)) Thread.currentThread().interrupt();
                    throw HttpDataSource.HttpDataSourceException.createForIOException(new InterruptedIOException(), spec,
                            HttpDataSource.HttpDataSourceException.TYPE_OPEN);
                }
            }
            try {
                return upstream.open(spec);
            } catch (IOException | RuntimeException e) {
                leave();
                throw e;
            }
        }

        @Override public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
            if (killed) throw new InterruptedIOException("a newer stream has the connection");
            int n = upstream.read(buffer, offset, length);
            if (n > 0) StreamStats.bytes(n);
            return n;
        }

        @Override public void kill() {
            killed = true;
        }

        /** Never told it has gone quiet (Media3's own timeouts and tries look after an HLS stream). */
        @Override public long quietMs(long now) {
            return 0;
        }

        @Override public void quiet() {
            // Media3's own read timeout covers it
        }

        @Nullable @Override public Uri getUri() {
            return upstream.getUri();
        }

        @NonNull @Override public Map<String, List<String>> getResponseHeaders() {
            return upstream.getResponseHeaders();
        }

        @Override public void close() throws IOException {
            try {
                upstream.close();
            } finally {
                leave();
            }
        }

        private void leave() {
            StreamGate.leave(entry);
            entry = null;
        }
    }
}
