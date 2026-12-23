package com.gathin.tvhomephone.live;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TeeDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.text.DefaultSubtitleParserFactory;

import com.gathin.tvhomephone.captions.AudioTee;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A channel's stream for Media3, as the players open it, the way the TV opens its own (its Streams, StreamGate and
 * LiveHttp, tuned in TV 4.16): the playlist's own user agent and referrer, redirects followed across http and https,
 * HLS when the address says so (or when a first try says it is). A live channel's MPEG-TS goes through LiveHttp, which
 * connects a dropped stream again itself within a few hundred milliseconds (a read with no data for five seconds is a
 * drop) while the player plays on from its buffer; its HLS and films through Media3's own HTTP, a live stream's dead
 * connection let go sooner than a film's. Every one of them one stream at a time (StreamGate): the stream before is
 * closed before the next connects, so the provider never sees two. The address is never logged: it can hold the login.
 */
@OptIn(markerClass = UnstableApi.class)
final class Streams {
    private Streams() {}

    /** A live channel's HLS: connecting at most this long, a read waiting at most this long (then tried again). */
    static final int LIVE_CONNECT_MS = 8_000, LIVE_READ_MS = 15_000;
    /** A film's or an episode's: longer (a server finding its place in a large file). */
    static final int FILM_CONNECT_MS = 15_000, FILM_READ_MS = 20_000;
    /** A live HLS stream played at least this far behind its live edge, so a segment a moment late doesn't stall it. */
    static final long LIVE_MIN_OFFSET_MS = 4_000L;

    static boolean looksHls(Channel c) {
        return c.url.toLowerCase(Locale.ROOT).contains(".m3u8");
    }

    /** A live channel's stream (Live TV's player). */
    static MediaSource source(Channel c, boolean asHls) {
        return source(c, asHls, null);
    }

    /** As source, with what it reads copied into tee too (the rewind's recording; null for none). */
    static MediaSource source(Channel c, boolean asHls, DataSink tee) {
        return source(c, asHls, tee, true, StreamGate.MAIN, null);
    }

    /**
     * As above; and the stream's sound, as it is read out of what loads, also handed to sound (the automatic
     * subtitles' look-ahead: captions.AudioTee), when there is one: its extractors are wrapped, nothing else changes.
     */
    static MediaSource source(Channel c, boolean asHls, DataSink tee, @Nullable AudioTee sound) {
        return source(c, asHls, tee, true, StreamGate.MAIN, sound);
    }

    /** A film's or an episode's stream (the film player). */
    static MediaSource film(Channel c, boolean asHls) {
        return source(c, asHls, null, false, StreamGate.MAIN, null);
    }

    /** A live channel's stream in a lane of StreamGate (Two games' second picture: SECOND). */
    static MediaSource live(Channel c, boolean asHls, int lane) {
        return source(c, asHls, null, true, lane, null);
    }

    private static MediaSource source(Channel c, boolean asHls, DataSink tee, boolean live, int lane, AudioTee sound) {
        // A stream starting: the playlists' and guide's reads wait a moment (ApiGate), so it has the line to itself.
        ApiGate.streamStarting();
        String agent = c.userAgent.isEmpty() ? Fetch.AGENT : c.userAgent;
        int session = StreamGate.newSession();
        DataSource.Factory f;
        if (live && !asHls) {
            f = new LiveHttp.Factory(agent, c.referrer, session).lane(lane);
        } else {
            DefaultHttpDataSource.Factory http = http(agent, c.referrer, live);
            f = new Gated.Factory(http, session, live, lane);
        }
        DataSource.Factory read = f;
        if (tee != null) read = () -> new TeeDataSource(f.createDataSource(), tee);
        MediaItem.Builder item = new MediaItem.Builder().setUri(c.url);
        if (asHls) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        if (live && asHls) {
            item.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder().setMinOffsetMs(LIVE_MIN_OFFSET_MS).build());
        }
        if (sound != null) {
            try {
                return heard(read, item.build(), asHls, live, sound);
            } catch (RuntimeException | LinkageError e) {
                // The usual way, then: the subtitles listen at the speaker.
            }
        }
        DefaultMediaSourceFactory media = new DefaultMediaSourceFactory(read);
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

    /** Media3's own HTTP for a stream: keep-alive (HttpURLConnection's own pool), live's shorter waits. */
    static DefaultHttpDataSource.Factory http(String agent, String referrer, boolean live) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(live ? LIVE_CONNECT_MS : FILM_CONNECT_MS)
                .setReadTimeoutMs(live ? LIVE_READ_MS : FILM_READ_MS)
                .setUserAgent(agent);
        if (referrer != null && !referrer.isEmpty()) {
            Map<String, String> headers = new HashMap<>();
            headers.put("Referer", referrer);
            http.setDefaultRequestProperties(headers);
        }
        return http;
    }

    /** The rewind's recording from a moment, played as one transport stream (Timeshift). */
    static MediaSource replay(Timeshift.Snapshot s) {
        return new ProgressiveMediaSource.Factory(Timeshift.reader(s))
                .createMediaSource(new MediaItem.Builder().setUri("timeshift://replay/" + s.startWall + ".ts").build());
    }

    /**
     * How a live stream's failed loads are tried again (the TV's). Its MPEG-TS has been connected again by LiveHttp for
     * LiveHttp.AGAIN_FOR_MS already: the player is told at once (Playback's tries, another copy). Its HLS: quickly, 100,
     * 300, 700 ms then every 1.5 s (Media3's own waits a second more each time, up to five), and a segment or playlist
     * not found or refused a few times too (a live one can be a moment early), before the player is told.
     */
    static final class LiveRetries extends DefaultLoadErrorHandlingPolicy {
        private final boolean progressive;

        LiveRetries(boolean progressive) {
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
     * Media3's HTTP for one stream, through StreamGate (one stream at a time: another stream's connections closed or
     * waited for first; this stream's own playlists and segments don't wait for each other), and a live stream's loading
     * thread favoured as LiveHttp's is.
     */
    static final class Gated implements DataSource {
        static final class Factory implements DataSource.Factory {
            private final DataSource.Factory upstream;
            private final int session, lane;
            private final boolean live;

            Factory(DataSource.Factory upstream, int session, boolean live, int lane) {
                this.upstream = upstream;
                this.session = session;
                this.live = live;
                this.lane = lane;
            }

            @NonNull @Override public DataSource createDataSource() {
                return new Gated(upstream.createDataSource(), session, live, lane);
            }
        }

        private final DataSource upstream;
        private final int session, lane;
        private final boolean live;
        private StreamGate.Entry entry;

        Gated(DataSource upstream, int session, boolean live, int lane) {
            this.upstream = upstream;
            this.session = session;
            this.live = live;
            this.lane = lane;
        }

        @Override public void addTransferListener(@NonNull TransferListener l) {
            upstream.addTransferListener(l);
        }

        @Override public long open(@NonNull DataSpec spec) throws IOException {
            if (live) LiveHttp.favour();
            if (entry == null) {
                try {
                    entry = StreamGate.enter(lane, session, null);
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
            int n = upstream.read(buffer, offset, length);
            if (n > 0) StreamStats.bytes(n);
            return n;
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
