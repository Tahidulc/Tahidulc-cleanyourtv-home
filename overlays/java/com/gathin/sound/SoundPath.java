package com.gathin.sound;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Where a channel's sound goes, and how, decided the same way on the TV and the phone (pure: no Android here, so the
 * tests can hold every case).
 *
 * Surround sound (Dolby Digital, Dolby Digital Plus with or without Atmos, AC-4, DTS) is passed through encoded only to
 * a sound system that says it takes it (an amplifier, soundbar or receiver on HDMI, ARC, eARC or optical). To the TV's
 * own speakers, headphones or Bluetooth it is decoded here and mixed to two with the centre channel (where the
 * commentary is) in both speakers: some TVs' own decoders drop the centre or the dialogue objects of a surround stream
 * sent to their speakers, leaving the crowd and no commentary.
 *
 * Settings: Surround sound passthrough Auto (only to a sound system), Off (always decoded here) or On (whenever the way
 * out takes it, as before); Clear dialogue (the centre a few dB up in the mix to two).
 */
public final class SoundPath {
    private SoundPath() {}

    // ---- the setting ----------------------------------------------------------------------------------------------

    /** Surround sound passthrough: only to a sound system (the default), never, or whenever the way out takes it. */
    public static final int AUTO = 0, OFF = 1, ON = 2;
    public static final String[] MODE_NAMES = {"Auto", "Off", "On"};
    public static final String[] MODE_ABOUT = {
            "Dolby and DTS sent as they are only to a soundbar, amplifier or receiver that plays them. On the TV's own "
                    + "speakers, headphones and Bluetooth the sound is decoded here and mixed to two, so the commentary is always heard.",
            "Always decoded here: surround sound mixed to two on speakers, kept in its channels for a sound system.",
            "Dolby and DTS sent as they are wherever the way out takes them, the TV's own speakers too. Some TVs lose the "
                    + "commentary this way."};

    /** As the app's Settings say (each app sets it before it makes a player). */
    static volatile int mode = AUTO;
    static volatile boolean clearDialogue = true;
    /** The TV's own "Two speakers (stereo)": surround mixed to two even for a sound system. */
    static volatile boolean alwaysTwo;

    /** The app's Settings, handed over before a player is made (and again when they change). */
    public static void configure(int surround, boolean clear, boolean twoAlways) {
        mode = surround < AUTO || surround > ON ? AUTO : surround;
        clearDialogue = clear;
        alwaysTwo = twoAlways;
    }

    public static int mode() {
        return mode;
    }

    /** The passthrough setting as it acts: the TV's Two speakers (stereo) on means everything is decoded here (Off). */
    public static int acting() {
        return alwaysTwo ? OFF : mode;
    }

    public static boolean clearDialogue() {
        return clearDialogue;
    }

    public static boolean alwaysTwo() {
        return alwaysTwo;
    }

    // ---- the way out ----------------------------------------------------------------------------------------------

    public static final int OUT_UNKNOWN = 0, OUT_SPEAKER = 1, OUT_HEADPHONES = 2, OUT_BLUETOOTH = 3, OUT_HDMI = 4,
            OUT_ARC = 5, OUT_OPTICAL = 6;
    private static final String[] OUT_NAMES = {"unknown", "speaker", "headphones", "bluetooth", "hdmi", "hdmi-arc", "optical"};

    public static String outName(int out) {
        return out >= 0 && out < OUT_NAMES.length ? OUT_NAMES[out] : OUT_NAMES[0];
    }

    // AudioDeviceInfo's types, written out so this stays pure (and the newer ones are known on older Androids).
    static final int T_BUILTIN_EARPIECE = 1, T_BUILTIN_SPEAKER = 2, T_WIRED_HEADSET = 3, T_WIRED_HEADPHONES = 4,
            T_LINE_ANALOG = 5, T_LINE_DIGITAL = 6, T_BLUETOOTH_SCO = 7, T_BLUETOOTH_A2DP = 8, T_HDMI = 9, T_HDMI_ARC = 10,
            T_USB_DEVICE = 11, T_USB_ACCESSORY = 12, T_DOCK = 13, T_AUX_LINE = 19, T_USB_HEADSET = 22, T_HEARING_AID = 23,
            T_BUILTIN_SPEAKER_SAFE = 24, T_BLE_HEADSET = 26, T_BLE_SPEAKER = 27, T_HDMI_EARC = 29, T_BLE_BROADCAST = 30;

    /** Pure: an AudioDeviceInfo type as one of OUT_*. */
    public static int outputOf(int type) {
        switch (type) {
            case T_BUILTIN_SPEAKER:
            case T_BUILTIN_SPEAKER_SAFE:
            case T_BUILTIN_EARPIECE:
                return OUT_SPEAKER;
            case T_WIRED_HEADSET:
            case T_WIRED_HEADPHONES:
            case T_USB_HEADSET:
            case T_LINE_ANALOG:
            case T_AUX_LINE:
            case T_HEARING_AID:
                return OUT_HEADPHONES;
            case T_BLUETOOTH_SCO:
            case T_BLUETOOTH_A2DP:
            case T_BLE_HEADSET:
            case T_BLE_SPEAKER:
            case T_BLE_BROADCAST:
                return OUT_BLUETOOTH;
            case T_HDMI:
                return OUT_HDMI;
            case T_HDMI_ARC:
            case T_HDMI_EARC:
                return OUT_ARC;
            case T_LINE_DIGITAL:
                return OUT_OPTICAL;
            default:
                return OUT_UNKNOWN;
        }
    }

    /**
     * Pure: the way out on an Android too old to say where media goes: from every output it has, the one media takes
     * first (Bluetooth or headphones when connected, then a sound system on ARC, eARC or optical, then the built-in
     * speaker; HDMI only for a box with no speaker of its own).
     */
    public static int pick(int[] types) {
        boolean speaker = false, hdmi = false, arc = false, optical = false, bt = false, phones = false;
        if (types != null) for (int t : types) {
            switch (outputOf(t)) {
                case OUT_SPEAKER: speaker = true; break;
                case OUT_HDMI: hdmi = true; break;
                case OUT_ARC: arc = true; break;
                case OUT_OPTICAL: optical = true; break;
                case OUT_BLUETOOTH: if (t != T_BLUETOOTH_SCO) bt = true; break;
                case OUT_HEADPHONES: phones = true; break;
                default: break;
            }
        }
        if (bt) return OUT_BLUETOOTH;
        if (phones) return OUT_HEADPHONES;
        if (arc) return OUT_ARC;
        if (optical) return OUT_OPTICAL;
        if (speaker) return OUT_SPEAKER;
        if (hdmi) return OUT_HDMI;
        return OUT_UNKNOWN;
    }

    /**
     * Pure: the way out to act on. What Android names for media now wins; for a moment it names none (a box's HDMI
     * re-checked, a hiccup), the last way out it named stands, so a playing stream never flips between passthrough and
     * decoding (which stalls the picture). Only where Android has never named one is the guess from the outputs used
     * (a box can list a built-in speaker it doesn't have).
     */
    public static int steady(int lastRouted, int routedNow, int guess) {
        if (routedNow != OUT_UNKNOWN) return routedNow;
        if (lastRouted != OUT_UNKNOWN) return lastRouted;
        return guess;
    }

    /** Pure: a way out that has a sound system on it (or a box's HDMI to one), which decodes surround itself. */
    public static boolean soundSystem(int out) {
        return out == OUT_HDMI || out == OUT_ARC || out == OUT_OPTICAL;
    }

    // ---- the decisions --------------------------------------------------------------------------------------------

    /**
     * Pure: whether encoded surround goes out as it is. Never where the way out doesn't take it. Where nothing here can
     * decode it to PCM, passed through all the same (else there would be no sound at all). Otherwise as the setting
     * says: On whenever taken, Off never, Auto only to a sound system.
     */
    public static boolean passthrough(int mode, int out, boolean outTakes, boolean canDecode) {
        if (!outTakes) return false;
        if (!canDecode) return true;
        if (mode == ON) return true;
        if (mode == OFF) return false;
        return soundSystem(out);
    }

    /** Pure: whether passthrough could happen at all on this way out (before knowing the sound): for the Info lines. */
    public static boolean passthroughAllowed(int mode, int out) {
        return passthrough(mode, out, true, true);
    }

    /**
     * Pure: decoded surround mixed to two: always for speakers, headphones and Bluetooth (and a way out not known); for a
     * sound system only when the TV's Two speakers (stereo) says so.
     */
    public static boolean mixToTwo(int out, boolean alwaysTwo) {
        return alwaysTwo || !soundSystem(out);
    }

    /** Clear dialogue: the centre channel 3 dB up against the others in the mix to two. */
    public static final float CLEAR_GAIN = 1.4125f;

    public static float centreGain(boolean clear) {
        return clear ? CLEAR_GAIN : 1f;
    }

    private static final float HALF = 0.7071f;

    /**
     * Pure: n channels to two (ITU style: L' = L + 0.707·C + 0.707·Ls, R' likewise; the low frequencies left out), the
     * centre times centreGain, then each speaker's sum kept at most 1 so nothing clips. Android's order: front left,
     * front right, centre, low frequency, then back left and right (5.1), back centre (6.1) or side left and right
     * (7.1); quad is front and back pairs; three is left, right and centre. Flat, input by input: [in * 2 + out].
     */
    public static float[] toStereo(int n, float centreGain) {
        float[][] m = new float[n][2];
        float c = HALF * centreGain;
        switch (n) {
            case 1:
                m[0] = new float[]{1f, 1f};
                break;
            case 2:
                m[0] = new float[]{1f, 0f};
                m[1] = new float[]{0f, 1f};
                break;
            case 3:
                m[0] = new float[]{1f, 0f};
                m[1] = new float[]{0f, 1f};
                m[2] = new float[]{c, c};
                break;
            case 4:
                m[0] = new float[]{1f, 0f};
                m[1] = new float[]{0f, 1f};
                m[2] = new float[]{HALF, 0f};
                m[3] = new float[]{0f, HALF};
                break;
            case 5:
                m[0] = new float[]{1f, 0f};
                m[1] = new float[]{0f, 1f};
                m[2] = new float[]{c, c};
                m[3] = new float[]{HALF, 0f};
                m[4] = new float[]{0f, HALF};
                break;
            default:
                m[0] = new float[]{1f, 0f};
                m[1] = new float[]{0f, 1f};
                m[2] = new float[]{c, c};
                m[3] = new float[]{0f, 0f};
                if (n >= 6) {
                    m[4] = new float[]{HALF, 0f};
                    m[5] = new float[]{0f, HALF};
                }
                if (n == 7) m[6] = new float[]{0.5f, 0.5f};
                if (n == 8) {
                    m[6] = new float[]{HALF, 0f};
                    m[7] = new float[]{0f, HALF};
                }
                for (int i = 8; i < n; i++) m[i] = new float[]{0f, 0f};
        }
        for (int out = 0; out < 2; out++) {
            float sum = 0f;
            for (int in = 0; in < n; in++) sum += m[in][out];
            if (sum > 1f) for (int in = 0; in < n; in++) m[in][out] /= sum;
        }
        float[] flat = new float[n * 2];
        for (int in = 0; in < n; in++) for (int out = 0; out < 2; out++) flat[in * 2 + out] = m[in][out];
        return flat;
    }

    /** Pure: one frame of 16-bit samples mixed with toStereo's matrix (the processor's sum, for the tests). */
    public static short mix16(short[] frame, float[] m, int out) {
        float s = 0f;
        for (int in = 0; in < frame.length; in++) s += frame[in] * m[in * 2 + out];
        return clamp16(s);
    }

    static short clamp16(float s) {
        if (s > Short.MAX_VALUE) return Short.MAX_VALUE;
        if (s < Short.MIN_VALUE) return Short.MIN_VALUE;
        return (short) Math.round(s);
    }

    // ---- the kinds of sound ---------------------------------------------------------------------------------------

    /** Pure: sound that can go out encoded (Dolby, DTS): what passthrough is about. */
    public static boolean encoded(String mime) {
        if (mime == null) return false;
        switch (mime) {
            case "audio/ac3":
            case "audio/eac3":
            case "audio/eac3-joc":
            case "audio/ac4":
            case "audio/vnd.dts":
            case "audio/vnd.dts.hd":
            case "audio/vnd.dts.hd;profile=lbr":
            case "audio/vnd.dts.uhd;profile=p2":
            case "audio/true-hd":
                return true;
            default:
                return false;
        }
    }

    /** Pure: the sound's kind in a word or two, for the log. */
    public static String kind(String mime) {
        if (mime == null) return "?";
        switch (mime) {
            case "audio/ac3": return "AC-3";
            case "audio/eac3": return "E-AC-3";
            case "audio/eac3-joc": return "E-AC-3-JOC";
            case "audio/ac4": return "AC-4";
            case "audio/true-hd": return "TrueHD";
            case "audio/raw": return "PCM";
            case "audio/mp4a-latm": return "AAC";
            case "audio/mpeg": return "MPEG";
            case "audio/mpeg-L2": return "MP2";
            default: return mime.startsWith("audio/vnd.dts") ? "DTS" : mime.startsWith("audio/") ? mime.substring(6) : mime;
        }
    }

    /** Pure: the line the log keeps for a stream's sound (HFAudio), once per stream. */
    public static String describe(String source, int channels, boolean passedThrough, int outChannels, boolean clear, int out) {
        StringBuilder b = new StringBuilder(source == null ? "?" : source).append(' ').append(channels).append("ch → ");
        if (passedThrough) b.append("passthrough");
        else {
            b.append("decoded to PCM ").append(outChannels).append("ch");
            if (outChannels == 2 && channels > 2) b.append(clear ? " (stereo mix, clear dialogue)" : " (stereo mix)");
        }
        return b.append(" → ").append(outName(out)).toString();
    }

    // ---- which sound track --------------------------------------------------------------------------------------

    /**
     * Pure: a track labelled as having no commentary (a clean feed, the ground's sound, the international feed, music
     * and effects): never taken on its own while there is another, only when chosen.
     */
    public static boolean avoided(String label) {
        if (label == null || label.isEmpty()) return false;
        String l = label.toLowerCase(Locale.ROOT);
        if (l.contains("m&e") || l.contains("music & effects") || l.contains("music and effects")) return true;
        if (l.contains("no commentary") || l.contains("without commentary") || l.contains("no comm") || l.contains("commentary off")
                || l.contains("clean feed") || l.contains("cleanfeed") || l.contains("natural sound") || l.contains("stadium sound")
                || l.contains("pitch sound") || l.contains("world feed") || l.contains("crowd only")) return true;
        for (String w : l.split("[^a-z']+")) {
            switch (w) {
                case "clean":
                case "ambient":
                case "ambience":
                case "atmosphere":
                case "nat":
                case "natsound":
                case "intl":
                case "int'l":
                case "international":
                    return true;
                default:
                    break;
            }
        }
        return false;
    }

    /** ISO 639-2 codes to 639-1 (eng → en, ger → de), made once. */
    private static Map<String, String> threeToTwo;

    /** Pure: a language as two letters, lower case ("en-GB", "eng" and "EN" all "en"); "" for none or undetermined. */
    public static String lang(String code) {
        if (code == null) return "";
        String c = code.trim().toLowerCase(Locale.ROOT);
        int cut = c.indexOf('-');
        if (cut < 0) cut = c.indexOf('_');
        if (cut > 0) c = c.substring(0, cut);
        if (c.isEmpty() || c.equals("und") || c.equals("mul") || c.equals("zxx")) return "";
        if (c.length() == 3) {
            Map<String, String> m = threes();
            String two = m.get(c);
            if (two != null) return two;
        }
        return c;
    }

    private static synchronized Map<String, String> threes() {
        if (threeToTwo != null) return threeToTwo;
        Map<String, String> m = new HashMap<>();
        for (String two : Locale.getISOLanguages()) {
            try {
                m.put(new Locale(two).getISO3Language(), two);
            } catch (RuntimeException ignored) {
                // no three-letter code for it
            }
        }
        String[][] biblio = {{"ger", "de"}, {"fre", "fr"}, {"dut", "nl"}, {"chi", "zh"}, {"cze", "cs"}, {"gre", "el"},
                {"rum", "ro"}, {"slo", "sk"}, {"per", "fa"}, {"wel", "cy"}, {"ice", "is"}, {"alb", "sq"}, {"arm", "hy"},
                {"baq", "eu"}, {"bur", "my"}, {"geo", "ka"}, {"mac", "mk"}, {"may", "ms"}, {"mao", "mi"}, {"tib", "bo"}};
        for (String[] p : biblio) m.put(p[0], p[1]);
        threeToTwo = m;
        return m;
    }

    /** Media3's role and selection flags this needs (C.ROLE_FLAG_MAIN, C.SELECTION_FLAG_DEFAULT), written out. */
    static final int ROLE_MAIN = 1, ROLE_COMMENTARY = 1 << 3, SELECTION_DEFAULT = 1;

    /**
     * Pure: how much a sound track is wanted when the player's own pick was a track without commentary: -1 never (also
     * without commentary); else the wanted languages first (in their order, then the device's), then the main or default
     * track, then commentary marked as such.
     */
    public static int score(String language, String label, int roleFlags, int selectionFlags, List<String> wanted, String device) {
        if (avoided(label)) return -1;
        String l = lang(language);
        int s = 1;
        if (!l.isEmpty()) {
            int at = -1;
            if (wanted != null) for (int i = 0; i < wanted.size(); i++) if (l.equals(lang(wanted.get(i)))) {
                at = i;
                break;
            }
            if (at >= 0) s += 1000 - at * 10;
            else if (l.equals(lang(device))) s += 500;
        }
        if ((roleFlags & ROLE_MAIN) != 0) s += 50;
        if ((selectionFlags & SELECTION_DEFAULT) != 0) s += 40;
        if ((roleFlags & ROLE_COMMENTARY) != 0) s += 20;
        return s;
    }
}
