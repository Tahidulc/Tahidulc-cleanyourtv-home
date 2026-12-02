package com.gathin.homefieldtv;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;

import com.gathin.homefieldtv.engine.Formats;
import com.gathin.homefieldtv.subs.Langs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What really plays, in words, from the tracks the player chose (their Formats) and the picture's decoded size, not from a
 * copy's name: the family's "when I'm on the player I want to see the video quality, HDR, and audio". Pure.
 *
 * <pre>
 *   quality   from the decoded size, the shorter side or the width as 16:9 (a 3840 x 1608 film is 4K): 4K UHD (2160),
 *             1440p, 1080p, 720p, SD
 *   HDR       Format.colorInfo's transfer: ST2084 is HDR10 (HDR10+ when the copy says so: the player carries no flag for
 *             it), HLG is HLG; Dolby Vision by its mime (video/dolby-vision) or a codecs string starting dvhe, dvh1, dav1
 *             (dvav, dva1); else SDR
 *   sound     by the sample mime and codecs, the source's own (FFmpeg decoding it changes nothing): E-AC-3 JOC
 *             (audio/eac3-joc, codecs ec+3) is Dolby Atmos (E-AC-3); TrueHD whose label or copy says Atmos, Dolby Atmos
 *             (TrueHD); Dolby TrueHD; DTS:X, DTS-HD MA (codecs dtsl, a lossless track, or the copy saying MA), DTS-HD, DTS
 *             Express, DTS; E-AC-3 is Dolby Digital+, AC-3 Dolby Digital; AAC, Opus, FLAC and the rest by name; then
 *             the channels: 7.1, 5.1, Stereo (Mono)
 *   the TV    what the family really gets, kept short: a Dolby Vision picture on a TV without its decoder plays its base
 *             layer ("Dolby Vision → HDR10"); an HDR picture on a screen that doesn't take it is tone-mapped ("HDR10 →
 *             SDR"); encoded sound passed through to the amplifier is as it is, decoded on the TV it is the channels it
 *             goes out as ("Atmos (decoded to 5.1)", "Dolby Digital+ 5.1 → Stereo")
 * </pre>
 *
 * The details for the player's Info: the codec (and its bit depth), the decoded size, the frame rate, the bitrate (the
 * track's own, else the file's size over its length), the sound track's language, and where the sound goes.
 */
@OptIn(markerClass = UnstableApi.class)
final class TrackFormats {
    private TrackFormats() {}

    static final String UHD = "4K UHD", QHD = "1440p", FHD = "1080p", HD = "720p", SD = "SD";
    static final String DOLBY_VISION = "Dolby Vision", HDR10_PLUS = "HDR10+", HDR10 = "HDR10", HLG = "HLG", SDR = "SDR";
    /** The screen's HDR kinds, as Display.HdrCapabilities numbers them. */
    static final int SCREEN_DV = 1, SCREEN_HDR10 = 2, SCREEN_HLG = 3, SCREEN_HDR10_PLUS = 4;

    /** The TV's side of it: its screen, its decoders and its sound's way out. */
    static final class Tv {
        /** The screen's HDR kinds (SCREEN_*); null when not known (taken as all of them). */
        int[] screen;
        /** It has a Dolby Vision decoder. */
        boolean dvDecoder = true;
        /** The picture's decoder as chosen: 1 a Dolby Vision one, 0 another (the base layer), -1 not known yet. */
        int dvDecoding = -1;
        /** Settings › Player: encoded sound passed through, mixed down to two speakers. */
        boolean passthrough = true, downmix;
        /** The way out takes this sound encoded (AudioCapabilities), as far as known before the sound starts. */
        boolean takesEncoded;
        /** The most channels decoded sound goes out as (0: not known). */
        int pcmChannels;
        /** The sound's way out as the player set it up (C.ENCODING_*; INVALID until it has), and its channels. */
        int outEncoding = C.ENCODING_INVALID, outChannels;
    }

    /** What shows: the three words (the TV's notes in them), and the details for Info. */
    static final class Shown {
        static final Shown NONE = new Shown("", "", "", "", "", "", "");
        /** "4K UHD", "Dolby Vision → HDR10", "Dolby Atmos 7.1" ("" for a kind not known, or no such track). */
        final String quality, hdr, audio;
        /** Info: "HEVC 10-bit · 3840 × 2160 · 23.976 fps · ≈ 18.4 Mb/s"; "Dolby Vision profile 8"; "Dolby Atmos (E-AC-3)
         *  · 5.1 · English"; "Passed through to your amplifier or soundbar". */
        final String picture, colour, sound, soundOut;

        Shown(String quality, String hdr, String audio, String picture, String colour, String sound, String soundOut) {
            this.quality = quality;
            this.hdr = hdr;
            this.audio = audio;
            this.picture = picture;
            this.colour = colour;
            this.sound = sound;
            this.soundOut = soundOut;
        }

        /** Something of it is known (a picture or a sound). */
        boolean known() {
            return !quality.isEmpty() || !hdr.isEmpty() || !audio.isEmpty();
        }

        /** The words that are known, in order: quality, HDR, sound. */
        List<String> words() {
            List<String> out = new ArrayList<>(3);
            if (!quality.isEmpty()) out.add(quality);
            if (!hdr.isEmpty()) out.add(hdr);
            if (!audio.isEmpty()) out.add(audio);
            return out;
        }

        /** "4K UHD · Dolby Vision · Dolby Atmos 7.1". */
        String line() {
            return String.join("  ·  ", words());
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Shown)) return false;
            Shown s = (Shown) o;
            return quality.equals(s.quality) && hdr.equals(s.hdr) && audio.equals(s.audio) && picture.equals(s.picture)
                    && colour.equals(s.colour) && sound.equals(s.sound) && soundOut.equals(s.soundOut);
        }

        @Override public int hashCode() {
            return (quality + hdr + audio).hashCode();
        }

        @Override public String toString() {
            return line();
        }
    }

    // ---- all of it --------------------------------------------------------------------------------------------------

    /**
     * Pure: what shows for the picture and sound playing: the video track's format and its decoded size (0: not known, its
     * format's then), the sound track's format (either null when there is none), what the copy says of itself (its file's
     * name and its words: they only add what the player can't tell, HDR10+ and Atmos on TrueHD), its file's size and the
     * length (for a bitrate the track doesn't carry), and the TV.
     */
    static Shown read(Format video, int decodedW, int decodedH, Format audio, String says, long fileBytes, long durationMs, Tv tv) {
        Tv t = tv == null ? new Tv() : tv;
        String quality = "", hdr = "", picture = "", colour = "";
        if (video != null) {
            int w = decodedW > 0 ? decodedW : video.width, h = decodedH > 0 ? decodedH : video.height;
            quality = quality(w, h);
            // The players' words: the lines (2160p, 576p) unless Settings says names (4K UHD, 1080p, SD as before).
            if (!quality.isEmpty()) quality = FormatMarks.quality(quality, lines(w, h));
            String source = hdr(video.sampleMimeType, video.codecs, video.colorInfo, says);
            String base = DOLBY_VISION.equals(source) ? dvBase(video.codecs, video.colorInfo) : source;
            hdr = hdrShown(source, base, t);
            picture = pictureWords(video, w, h, bitrate(video.averageBitrate, video.peakBitrate, fileBytes, durationMs));
            colour = colourWords(source, dvProfile(video.codecs), hdr);
        }
        String sound = "", soundWords = "", out = "";
        if (audio != null) {
            String label = audio.label == null ? "" : audio.label;
            String name = soundName(audio.sampleMimeType, audio.codecs, label, says);
            boolean atmos = atmos(audio.sampleMimeType, audio.codecs, label, says);
            int ch = audio.channelCount;
            sound = atmos && ch > 8 ? name : join(name, channels(ch));
            int heard = heard(audio.sampleMimeType, atmos, ch, t);
            String shown = soundShown(sound, atmos, ch, heard);
            soundWords = join(join(atmos ? name + " (" + atmosBase(audio.sampleMimeType) + ")" : name, atmos && ch > 8 ? "" : channels(ch), "  ·  "),
                    Langs.name(audio.language), "  ·  ");
            out = heard < 0 ? "Passed through to your amplifier or soundbar"
                    : encoded(audio.sampleMimeType) || heard < ch ? "Decoded on the TV" + (heard > 0 ? " to " + lower(channels(heard)) : "") : "";
            sound = shown;
        }
        return new Shown(quality, hdr, sound, picture, colour, soundWords, out);
    }

    // ---- the picture ------------------------------------------------------------------------------------------------

    /** Pure: the picture's quality from its decoded size: "4K UHD", "1440p", "1080p", "720p", "SD"; "" when not known. */
    /** Pure: the picture's lines, as its quality is read (a scope film by its width: 3840 x 1608 is 2160); 0 unknown. */
    static int lines(int w, int h) {
        if (w <= 0 || h <= 0) return 0;
        return Math.max(Math.min(w, h), Math.round(Math.max(w, h) * 9f / 16f));
    }

    static String quality(int w, int h) {
        if (w <= 0 || h <= 0) return "";
        int wide = Math.max(w, h), high = Math.min(w, h);
        // A film wider than 16:9 (3840 x 1608) by its width; a 4:3 one (1440 x 1080) by its height.
        int k = Math.max(high, Math.round(wide * 9f / 16f));
        if (k >= 1800) return UHD;
        if (k >= 1300) return QHD;
        if (k >= 900) return FHD;
        if (k >= 650) return HD;
        return SD;
    }

    /** Pure: the source's HDR: "Dolby Vision", "HDR10+" (when the copy says it), "HDR10", "HLG", or "SDR". */
    static String hdr(String mime, String codecs, ColorInfo color, String says) {
        if (dolbyVision(mime, codecs)) return DOLBY_VISION;
        int t = color == null ? Format.NO_VALUE : color.colorTransfer;
        if (t == C.COLOR_TRANSFER_ST2084) return HDR10_PLUS.equals(Formats.hdr(says)) ? HDR10_PLUS : HDR10;
        if (t == C.COLOR_TRANSFER_HLG) return HLG;
        return SDR;
    }

    /** Pure: a Dolby Vision picture: its mime, or a codecs string starting dvhe, dvh1, dav1, dvav or dva1. */
    static boolean dolbyVision(String mime, String codecs) {
        if (MimeTypes.VIDEO_DOLBY_VISION.equals(mime)) return true;
        if (codecs == null) return false;
        for (String c : codecs.split(",")) {
            String k = c.trim().toLowerCase(Locale.ROOT);
            if (k.startsWith("dvhe") || k.startsWith("dvh1") || k.startsWith("dav1") || k.startsWith("dvav") || k.startsWith("dva1")) return true;
        }
        return false;
    }

    /** Pure: a Dolby Vision picture's profile from its codecs ("dvhe.08.06" is 8), -1 when not known. */
    static int dvProfile(String codecs) {
        if (codecs == null) return -1;
        for (String c : codecs.split(",")) {
            String k = c.trim().toLowerCase(Locale.ROOT);
            if (!(k.startsWith("dvhe") || k.startsWith("dvh1") || k.startsWith("dav1") || k.startsWith("dvav") || k.startsWith("dva1"))) continue;
            String[] p = k.split("\\.");
            if (p.length < 2) return -1;
            try {
                return Integer.parseInt(p[1]);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    /**
     * Pure: what a Dolby Vision picture plays as on a TV without its decoder: its base layer (HDR10 for profiles 7 and
     * 8.1, the usual; HLG or SDR as its colour says; SDR for profile 9's H.264); "" for profile 5, which has none.
     */
    static String dvBase(String codecs, ColorInfo color) {
        int profile = dvProfile(codecs);
        if (profile == 5) return "";
        if (profile == 9) return SDR;
        int t = color == null ? Format.NO_VALUE : color.colorTransfer;
        if (t == C.COLOR_TRANSFER_HLG) return HLG;
        if (t == C.COLOR_TRANSFER_SDR || t == C.COLOR_TRANSFER_GAMMA_2_2 || t == C.COLOR_TRANSFER_SRGB) return SDR;
        return HDR10;
    }

    /**
     * Pure: the HDR as the family sees it: the source's, or where the TV changes it, "source → what shows" (Dolby Vision on
     * its base layer without the decoder; HDR the screen doesn't take, tone-mapped: HDR10+ to HDR10, the rest to SDR);
     * "Dolby Vision (not supported)" for one with no base layer on a TV without its decoder.
     */
    static String hdrShown(String source, String base, Tv tv) {
        if (source == null || source.isEmpty()) return "";
        String now = source;
        if (DOLBY_VISION.equals(now)) {
            boolean decoded = tv.dvDecoding >= 0 ? tv.dvDecoding == 1 : tv.dvDecoder;
            if (!decoded) now = base;
            else if (!screen(tv, SCREEN_DV)) now = screen(tv, SCREEN_HDR10) ? HDR10 : SDR;
        }
        if (now.isEmpty()) return source + " (not supported)";
        if (HDR10_PLUS.equals(now) && !screen(tv, SCREEN_HDR10_PLUS)) now = screen(tv, SCREEN_HDR10) ? HDR10 : SDR;
        else if (HDR10.equals(now) && !screen(tv, SCREEN_HDR10)) now = SDR;
        else if (HLG.equals(now) && !screen(tv, SCREEN_HLG)) now = SDR;
        return now.equals(source) ? source : source + " → " + now;
    }

    private static boolean screen(Tv tv, int kind) {
        if (tv.screen == null) return true;
        for (int k : tv.screen) if (k == kind) return true;
        return false;
    }

    /** Pure: the picture's codec in words: "HEVC", "H.264", "AV1", "VP9", "MPEG-2", "VC-1"; Dolby Vision's its base's. */
    static String codecName(String mime, String codecs) {
        if (dolbyVision(mime, codecs)) {
            String c = codecs == null ? "" : codecs.trim().toLowerCase(Locale.ROOT);
            return c.startsWith("dav1") ? "AV1" : c.startsWith("dvav") || c.startsWith("dva1") ? "H.264" : "HEVC";
        }
        if (mime == null) return "";
        switch (mime) {
            case MimeTypes.VIDEO_H265: return "HEVC";
            case MimeTypes.VIDEO_H264: return "H.264";
            case MimeTypes.VIDEO_AV1: return "AV1";
            case MimeTypes.VIDEO_VP9: return "VP9";
            case MimeTypes.VIDEO_VP8: return "VP8";
            case MimeTypes.VIDEO_MPEG2: return "MPEG-2";
            case MimeTypes.VIDEO_VC1: return "VC-1";
            case MimeTypes.VIDEO_MP4V: return "MPEG-4";
            default: return "";
        }
    }

    /** Pure: Info's picture line: "HEVC 10-bit · 3840 × 2160 · 23.976 fps · ≈ 18.4 Mb/s" (what isn't known left out). */
    static String pictureWords(Format v, int w, int h, String rate) {
        String codec = codecName(v.sampleMimeType, v.codecs);
        int depth = v.colorInfo == null ? Format.NO_VALUE : v.colorInfo.lumaBitdepth;
        if (!codec.isEmpty() && depth > 8) codec += " " + depth + "-bit";
        String size = w > 0 && h > 0 ? w + " × " + h : "";
        return join(join(join(codec, size, "  ·  "), fps(v.frameRate), "  ·  "), rate, "  ·  ");
    }

    /** Pure: Info's HDR line: "Dolby Vision profile 8 → HDR10 on this TV", "HDR10", "SDR". */
    static String colourWords(String source, int profile, String shown) {
        String s = DOLBY_VISION.equals(source) && profile > 0 ? source + " profile " + profile : source;
        int arrow = shown.indexOf(" → ");
        if (arrow >= 0) return s + " → " + shown.substring(arrow + 3) + " on this TV";
        if (shown.endsWith("(not supported)")) return s + ": this TV can't show it";
        return s;
    }

    /** Pure: frames a second as Info writes them: "25 fps", "23.976 fps", "59.94 fps"; "" when not known. */
    static String fps(float rate) {
        if (rate <= 0f || Float.isNaN(rate)) return "";
        float r = Math.round(rate * 1000f) / 1000f;
        if (Math.abs(r - Math.round(r)) < 0.01f) return Math.round(r) + " fps";
        String s = String.format(Locale.ROOT, "%.3f", r);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s + " fps";
    }

    /**
     * Pure: the bitrate as Info writes it: the track's own (its average, else its peak), else the file's size over its
     * length (picture and sound together), marked as about ("≈ 18.4 Mb/s"); "" when neither is known.
     */
    static String bitrate(int average, int peak, long fileBytes, long durationMs) {
        long bps = average > 0 ? average : peak > 0 ? peak : 0;
        if (bps > 0) return rate(bps);
        if (fileBytes > 0 && durationMs > 60_000L) return "≈ " + rate(fileBytes * 8_000L / durationMs);
        return "";
    }

    private static String rate(long bps) {
        if (bps >= 1_000_000L) return String.format(Locale.ROOT, "%.1f Mb/s", bps / 1_000_000.0);
        return Math.max(1L, bps / 1000L) + " kb/s";
    }

    // ---- the sound ----------------------------------------------------------------------------------------------------

    /** Pure: the channels in words: "7.1", "5.1", "Stereo", "Mono"; "" for others or not known. */
    static String channels(int n) {
        return n >= 8 ? "7.1" : n >= 6 ? "5.1" : n == 2 ? "Stereo" : n == 1 ? "Mono" : "";
    }

    /**
     * Pure: Dolby Atmos, only when it genuinely is: E-AC-3 JOC (its mime, or codecs ec+3 or naming JOC), or TrueHD whose
     * track's label or the copy says Atmos (the player can't tell TrueHD's Atmos itself). A plain E-AC-3 or AC-3 track is
     * never Atmos, whatever a channel's or a copy's name says (a channel called "… ATMOS" sending DD+ 5.1 is DD+ 5.1).
     */
    static boolean atmos(String mime, String codecs, String label, String says) {
        if (MimeTypes.AUDIO_E_AC3_JOC.equals(mime)) return true;
        String c = codecs == null ? "" : codecs.toLowerCase(Locale.ROOT);
        boolean eac3 = MimeTypes.AUDIO_E_AC3.equals(mime), truehd = MimeTypes.AUDIO_TRUEHD.equals(mime);
        if (eac3) return c.contains(MimeTypes.CODEC_E_AC3_JOC) || c.contains("joc");
        if (!truehd) return false;
        return mentions(label, "atmos") || Formats.sound(says).contains("Atmos");
    }

    /** Pure: Atmos's carrier: "E-AC-3" or "TrueHD". */
    static String atmosBase(String mime) {
        return MimeTypes.AUDIO_TRUEHD.equals(mime) ? "TrueHD" : "E-AC-3";
    }

    /**
     * Pure: the sound's kind by its mime and codecs (the source's), its label and the copy's words adding only what those
     * can't say (Atmos, DTS:X, DTS-HD MA): "Dolby Atmos", "Dolby TrueHD", "DTS:X", "DTS-HD MA", "DTS-HD", "DTS Express",
     * "DTS", "Dolby Digital+", "Dolby Digital", "Dolby AC-4", "AAC", "Opus", "FLAC", …; "" when not known.
     */
    static String soundName(String mime, String codecs, String label, String says) {
        if (atmos(mime, codecs, label, says)) return "Dolby Atmos";
        String c = codecs == null ? "" : codecs.trim().toLowerCase(Locale.ROOT);
        String hint = Formats.sound(label) + " " + Formats.sound(says);
        boolean ma = mentions(label, "master audio") || hint.contains("DTS-HD MA");
        String m = mime == null ? "" : mime;
        if (m.startsWith("audio/vnd.dts") || c.startsWith("dts")) {
            if (MimeTypes.AUDIO_DTS_X.equals(m) || c.startsWith("dtsx") || c.startsWith("dtsy") || hint.contains("DTS:X")) return "DTS:X";
            if (MimeTypes.AUDIO_DTS_EXPRESS.equals(m) || c.startsWith("dtse")) return "DTS Express";
            if (c.startsWith("dtsl") || ma) return "DTS-HD MA";
            if (MimeTypes.AUDIO_DTS_HD.equals(m)) return "DTS-HD MA";
            if (c.startsWith("dtsh") || hint.contains("DTS-HD")) return "DTS-HD";
            return "DTS";
        }
        switch (m) {
            case MimeTypes.AUDIO_TRUEHD: return "Dolby TrueHD";
            case MimeTypes.AUDIO_E_AC3: return "Dolby Digital+";
            case MimeTypes.AUDIO_AC3: return "Dolby Digital";
            case MimeTypes.AUDIO_AC4: return "Dolby AC-4";
            case MimeTypes.AUDIO_AAC: return "AAC";
            case MimeTypes.AUDIO_OPUS: return "Opus";
            case MimeTypes.AUDIO_VORBIS: return "Vorbis";
            case MimeTypes.AUDIO_MPEG: return "MP3";
            case MimeTypes.AUDIO_MPEG_L2: return "MP2";
            case MimeTypes.AUDIO_MPEG_L1: return "MP1";
            case MimeTypes.AUDIO_FLAC: return "FLAC";
            case MimeTypes.AUDIO_ALAC: return "ALAC";
            case MimeTypes.AUDIO_RAW: return "PCM";
            case MimeTypes.AUDIO_MPEGH_MHA1:
            case MimeTypes.AUDIO_MPEGH_MHM1: return "MPEG-H";
            case MimeTypes.AUDIO_IAMF: return "IAMF";
            default: break;
        }
        if (c.startsWith("ec-3")) return "Dolby Digital+";
        if (c.startsWith("ac-3")) return "Dolby Digital";
        if (c.startsWith("mp4a")) return "AAC";
        return "";
    }

    /** Pure: sound the TV can pass on encoded to an amplifier (Dolby's and DTS's kinds), as opposed to PCM or AAC. */
    static boolean encoded(String mime) {
        if (mime == null) return false;
        switch (mime) {
            case MimeTypes.AUDIO_AC3:
            case MimeTypes.AUDIO_E_AC3:
            case MimeTypes.AUDIO_E_AC3_JOC:
            case MimeTypes.AUDIO_AC4:
            case MimeTypes.AUDIO_TRUEHD:
            case MimeTypes.AUDIO_DTS:
            case MimeTypes.AUDIO_DTS_HD:
            case MimeTypes.AUDIO_DTS_EXPRESS:
            case MimeTypes.AUDIO_DTS_X:
                return true;
            default:
                return false;
        }
    }

    /**
     * Pure: the channels the family hears the sound as: -1 passed through encoded (the amplifier has all of it); else the
     * channels it is decoded to: the way out as set up when known (PCM: its channels), else as Settings and the TV say
     * (mixed down: two; else the source's, no more than the way out takes; an Atmos stream's objects as its 5.1 bed).
     */
    static int heard(String mime, boolean atmos, int channels, Tv tv) {
        int ch = atmos && channels > 8 ? 6 : channels;
        if (tv.outEncoding != C.ENCODING_INVALID) {
            if (!pcm(tv.outEncoding)) return -1;
            int out = tv.outChannels > 0 ? tv.outChannels : ch;
            return tv.pcmChannels > 0 ? Math.min(out, tv.pcmChannels) : out;
        }
        if (encoded(mime) && tv.passthrough && !tv.downmix && tv.takesEncoded) return -1;
        if (tv.downmix) return Math.min(2, Math.max(1, ch));
        return tv.pcmChannels > 0 && ch > 0 ? Math.min(ch, tv.pcmChannels) : ch;
    }

    private static boolean pcm(int encoding) {
        return encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT || encoding == C.ENCODING_PCM_24BIT
                || encoding == C.ENCODING_PCM_32BIT || encoding == C.ENCODING_PCM_8BIT || encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN
                || encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN || encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN;
    }

    /**
     * Pure: the sound's words with what the TV does to it: as they are passed through (or decoded keeping its channels);
     * "Atmos (decoded to 5.1)" for Atmos decoded on the TV; "Dolby Digital+ 5.1 → Stereo" for fewer channels.
     */
    static String soundShown(String words, boolean atmos, int channels, int heard) {
        if (heard < 0 || channels <= 0) return words;
        String to = channels(heard);
        if (atmos) return to.isEmpty() ? "Atmos (decoded)" : "Atmos (decoded to " + lower(to) + ")";
        if (heard < channels && !to.isEmpty() && !to.equals(channels(channels))) return words + " → " + to;
        return words;
    }

    // ---- the live card's badges (mock-up Q1) --------------------------------------------------------------------------

    /**
     * Pure: the classic guide's badge row for what really plays, from the same reading: its quality (UHD, QHD, FHD, HD,
     * SD), its HDR as the stream has it (DV, HDR10+, HDR10, HLG; none for SDR), its frames a second ("50 FPS"), its sound
     * (ATMOS; Dolby's or DTS's mark, then 7.1, 5.1, STEREO, MONO), AD where an audio-described track is offered and S
     * where subtitles are; each left out where not known (no LIVE: the family's "get rid of the live box"). Drawn as
     * marks (FormatMarks: the formats' logos where there are some).
     */
    static List<String> badges(Format video, int decodedW, int decodedH, Format audio, String says, int fps, boolean ad,
                               boolean subs) {
        List<String> out = new ArrayList<>(7);
        if (video != null) {
            int w = decodedW > 0 ? decodedW : video.width, h = decodedH > 0 ? decodedH : video.height;
            String q = quality(w, h);
            // Its lines (1080p, 900p, 2160p) or its name (FHD, UHD), as Settings › Playback › Picture says.
            if (!q.isEmpty()) out.add(FormatMarks.quality(q.equals(UHD) ? "UHD" : q.equals(QHD) ? "QHD" : q.equals(FHD) ? "FHD" : q.equals(HD) ? "HD" : "SD",
                    lines(w, h)));
            String hdr = hdr(video.sampleMimeType, video.codecs, video.colorInfo, says);
            if (DOLBY_VISION.equals(hdr)) out.add("DV");
            else if (!SDR.equals(hdr)) out.add(hdr);
        }
        if (fps > 0) out.add(fps + " FPS");
        if (audio != null) {
            String label = audio.label == null ? "" : audio.label;
            out.addAll(soundBoxes(audio.sampleMimeType, audio.codecs, label, says, audio.channelCount));
        }
        if (ad) out.add("AD");
        if (subs) out.add("S");
        return out;
    }

    /**
     * Pure: the selected sound track's boxes, as it really is: Atmos (only JOC or TrueHD Atmos); Dolby's own kinds by name
     * ("DOLBY DIGITAL" for AC-3, "DOLBY DIGITAL+" for E-AC-3: Dolby's mark and DD or DD+; TrueHD, AC-4), DTS's; AAC, MP2
     * and the rest no box of their own; then its channels when known ("STEREO" 2, "5.1" 6, "7.1" 8; nothing while a TS
     * stream hasn't said them yet).
     */
    static List<String> soundBoxes(String mime, String codecs, String label, String says, int channelCount) {
        List<String> out = new ArrayList<>(2);
        if (atmos(mime, codecs, label, says)) {
            out.add("ATMOS");
            return out;
        }
        String name = soundName(mime, codecs, label, says);
        if (name.equals("Dolby Digital") || name.equals("Dolby Digital+") || name.equals("Dolby TrueHD") || name.equals("Dolby AC-4")) {
            out.add(name.toUpperCase(Locale.ROOT));
        } else if (name.startsWith("DTS")) {
            out.add(name.toUpperCase(Locale.ROOT));
        }
        String ch = channels(channelCount);
        if (!ch.isEmpty()) out.add(ch.toUpperCase(Locale.ROOT));
        return out;
    }

    /** Pure: a sound track that describes the picture for those who can't see it (its role, or its label saying so). */
    static boolean describes(Format a) {
        if (a == null) return false;
        if ((a.roleFlags & C.ROLE_FLAG_DESCRIBES_VIDEO) != 0) return true;
        String l = a.label == null ? "" : " " + a.label.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ") + " ";
        return l.contains("audio description") || l.contains(" described ") || l.contains(" ad ");
    }

    // ---- words -------------------------------------------------------------------------------------------------------

    /** Pure: a chip's case: capitals, but a "p" after digits kept small ("1080p", "4K UHD", "DOLBY ATMOS 7.1"). */
    static String chipCase(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean keep = (ch == 'p' || ch == 'i') && i > 0 && Character.isDigit(s.charAt(i - 1)) && (i + 1 == s.length() || !Character.isLetter(s.charAt(i + 1)));
            b.append(keep ? ch : Character.toUpperCase(ch));
        }
        return b.toString();
    }

    private static boolean mentions(String s, String what) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(what);
    }

    private static String lower(String s) {
        return s.equals("Stereo") || s.equals("Mono") ? s.toLowerCase(Locale.ROOT) : s;
    }

    private static String join(String a, String b) {
        return join(a, b, " ");
    }

    private static String join(String a, String b, String sep) {
        if (a == null || a.isEmpty()) return b == null ? "" : b;
        if (b == null || b.isEmpty()) return a;
        return a + sep + b;
    }
}
