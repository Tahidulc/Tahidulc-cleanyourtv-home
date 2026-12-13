package com.gathin.homefieldtv;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;

import com.gathin.homefieldtv.prefs.PlayerPrefs;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The player's tracks as they really play (TrackFormats), for the film player's chips, its tag and its Info, and the live
 * player's card and tag. It hears the player (the tracks chosen, the picture's decoded size) and its analytics (the sound's
 * way out as it was set up: passed through or decoded, and its channels; the picture's decoder: Dolby Vision's or its base
 * layer's), and reads the TV once a start (its screen's HDR kinds, whether it has a Dolby Vision decoder, what its sound's
 * way out takes, Settings' passthrough and mixing down).
 *
 * <p>Nothing a frame: the words are made again only when one of those changes, and the host told only when they differ.
 * A start (fresh: a film, another copy, a channel) lets go of what was known; the first tracks known after it, and another
 * sound track chosen, ask for the tag (tag true).
 */
@OptIn(markerClass = UnstableApi.class)
final class FormatWatch implements Player.Listener, AnalyticsListener {
    interface Host {
        /** On the main thread: the words now; tag: show them for a moment too (a start, another sound track). */
        void formats(TrackFormats.Shown now, boolean tag);
    }

    private final Context app;
    private final Host host;
    private ExoPlayer player;
    private Format video, audio;
    private int decodedW, decodedH;
    private String says = "";
    private long fileBytes;
    private final TrackFormats.Tv tv = new TrackFormats.Tv();
    private TrackFormats.Shown shown = TrackFormats.Shown.NONE;
    /** A start not yet told with its tag; the tracks heard since it. */
    private boolean fresh, heard;
    /** The sound track chosen (its kind, language, label, channels), to tell another one chosen. */
    private String audioKey = "";
    private AudioCapabilities caps;
    private Set<String> dvDecoders;
    /** Tests: the TV as given, not read. */
    private boolean tvGiven;

    FormatWatch(Context c, Host host) {
        this.app = c.getApplicationContext();
        this.host = host;
    }

    /** Hears this player (another one let go). */
    void attach(ExoPlayer p) {
        if (p == player) return;
        detach();
        player = p;
        if (p == null) return;
        p.addListener(this);
        p.addAnalyticsListener(this);
    }

    void detach() {
        if (player == null) return;
        player.removeListener(this);
        player.removeAnalyticsListener(this);
        player = null;
    }

    /**
     * A start (a film or episode, another copy, another channel): what was known let go, the TV read again; says: what
     * the copy says of itself (its name, its words), fileBytes its size (0: not known).
     */
    void fresh(String says, long fileBytes) {
        this.says = says == null ? "" : says;
        this.fileBytes = Math.max(0, fileBytes);
        video = null;
        audio = null;
        decodedW = decodedH = 0;
        audioKey = "";
        fresh = true;
        heard = false;
        ad = subs = false;
        tv.outEncoding = C.ENCODING_INVALID;
        tv.outChannels = 0;
        tv.dvDecoding = -1;
        readTv();
        if (!shown.equals(TrackFormats.Shown.NONE)) {
            shown = TrackFormats.Shown.NONE;
            host.formats(shown, false);
        }
    }

    TrackFormats.Shown shown() {
        return shown;
    }

    /** Tests: the TV as given (its screen, decoders and sound's way out), never read from this one. */
    TrackFormats.Tv tv() {
        tvGiven = true;
        return tv;
    }

    // ---- what the player says --------------------------------------------------------------------------------------

    @Override public void onTracksChanged(@NonNull Tracks tracks) {
        Format v = null, a = null;
        boolean anyVideo = false, anyAudio = false, describes = false, text = false;
        for (Tracks.Group g : tracks.getGroups()) {
            int type = g.getType();
            if (type == C.TRACK_TYPE_TEXT) text |= g.length > 0;
            if (type == C.TRACK_TYPE_AUDIO) for (int i = 0; i < g.length; i++) describes |= TrackFormats.describes(g.getTrackFormat(i));
            if (type != C.TRACK_TYPE_VIDEO && type != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSelected(i)) continue;
                if (type == C.TRACK_TYPE_VIDEO && v == null) v = g.getTrackFormat(i);
                if (type == C.TRACK_TYPE_AUDIO && a == null) a = g.getTrackFormat(i);
            }
            anyVideo |= type == C.TRACK_TYPE_VIDEO;
            anyAudio |= type == C.TRACK_TYPE_AUDIO;
        }
        // Nothing chosen yet (the tracks still being read): not a stream without them.
        if (!anyVideo && !anyAudio) return;
        ad = describes;
        subs = text;
        tracks(v, a);
    }

    /** An audio-described track is offered, subtitles are (the live card's AD and S). */
    private boolean ad, subs;

    /** Previews and tests: as if the stream offered an audio-described track, subtitles. */
    void extras(boolean ad, boolean subs) {
        this.ad = ad;
        this.subs = subs;
    }

    /**
     * The live card's badge row from what really plays (TrackFormats.badges: UHD · HDR10 · 50 FPS · 5.1 · AD · S);
     * LIVE); empty until its tracks are known.
     */
    List<String> badges(int fps) {
        if (!heard) return new java.util.ArrayList<>();
        return TrackFormats.badges(video, decodedW, decodedH, audio, says, fps, ad, subs);
    }

    @Override public void onVideoSizeChanged(@NonNull VideoSize size) {
        if (size.width <= 0 || size.height <= 0) return;
        size(size.width, size.height);
    }

    @Override public void onAudioTrackInitialized(@NonNull EventTime t, @NonNull AudioSink.AudioTrackConfig c) {
        tv.outEncoding = c.encoding;
        tv.outChannels = Integer.bitCount(c.channelConfig);
        update(false);
    }

    @Override public void onVideoDecoderInitialized(@NonNull EventTime t, @NonNull String name, long initializedMs, long durationMs) {
        if (video == null || !TrackFormats.dolbyVision(video.sampleMimeType, video.codecs)) return;
        tv.dvDecoding = dvDecoders().contains(name) ? 1 : 0;
        update(false);
    }

    /** The tracks chosen (the player's, or a preview's): the picture's and the sound's formats, either null for none. */
    void tracks(Format v, Format a) {
        String key = a == null ? "" : a.sampleMimeType + "|" + a.language + "|" + a.label + "|" + a.channelCount + "|" + a.id;
        boolean otherSound = heard && !audioKey.isEmpty() && !key.equals(audioKey);
        if (!key.equals(audioKey)) {
            // Another sound: its way out is set up again (until then, as the TV says it would be).
            tv.outEncoding = C.ENCODING_INVALID;
            tv.outChannels = 0;
            if (a != null && caps != null && !tvGiven) tv.takesEncoded = passes(a);
        }
        if (v != video && (v == null || video == null || !v.equals(video))) {
            if (v != null && TrackFormats.dolbyVision(v.sampleMimeType, v.codecs) && !tvGiven) tv.dvDecoder = !dvDecoders().isEmpty();
            tv.dvDecoding = -1;
        }
        video = v;
        audio = a;
        audioKey = key;
        heard = true;
        update(otherSound);
    }

    /** The picture's decoded size. */
    void size(int w, int h) {
        if (w == decodedW && h == decodedH) return;
        decodedW = w;
        decodedH = h;
        if (heard) update(false);
    }

    private void update(boolean otherSound) {
        if (!heard) return;
        long dur = player == null ? 0 : player.getDuration();
        TrackFormats.Shown now = TrackFormats.read(video, decodedW, decodedH, audio, says, fileBytes, dur == C.TIME_UNSET ? 0 : dur, tv);
        boolean tag = otherSound;
        if (fresh && now.known()) {
            fresh = false;
            tag = true;
        }
        if (!tag && now.equals(shown)) return;
        shown = now;
        host.formats(now, tag);
    }

    // ---- the TV --------------------------------------------------------------------------------------------------

    /** Its screen's HDR kinds, Settings' sound, what the sound's way out takes: read once a start. */
    @SuppressWarnings("deprecation")
    private void readTv() {
        if (tvGiven) return;
        // As SoundSink will do it on the way out the sound takes now: passed through only where allowed, mixed to two for
        // the TV's own speakers, headphones and Bluetooth.
        int out = com.gathin.sound.SoundRoute.now(app);
        tv.passthrough = com.gathin.sound.SoundPath.passthroughAllowed(PlayerPrefs.downmix(app)
                ? com.gathin.sound.SoundPath.OFF : PlayerPrefs.surround(app), out);
        tv.downmix = com.gathin.sound.SoundPath.mixToTwo(out, PlayerPrefs.downmix(app));
        try {
            DisplayManager dm = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
            Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            Display.HdrCapabilities hc = d == null ? null : d.getHdrCapabilities();
            tv.screen = hc == null ? null : hc.getSupportedHdrTypes();
        } catch (RuntimeException e) {
            tv.screen = null;
        }
        try {
            caps = AudioCapabilities.getCapabilities(app, AudioAttributes.DEFAULT, null);
        } catch (RuntimeException e) {
            caps = null;
        }
    }

    private boolean passes(Format a) {
        try {
            return TrackFormats.encoded(a.sampleMimeType) && caps.isPassthroughPlaybackSupported(a, AudioAttributes.DEFAULT);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The TV's Dolby Vision decoders' names (asked of the player's own list, which it has already read for the film). */
    private Set<String> dvDecoders() {
        if (dvDecoders != null) return dvDecoders;
        Set<String> names = new HashSet<>();
        try {
            List<MediaCodecInfo> infos = MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_DOLBY_VISION, false, false);
            for (MediaCodecInfo i : infos) names.add(i.name);
        } catch (MediaCodecUtil.DecoderQueryException | RuntimeException e) {
            // None known: its base layer.
        }
        dvDecoders = names;
        return names;
    }
}
