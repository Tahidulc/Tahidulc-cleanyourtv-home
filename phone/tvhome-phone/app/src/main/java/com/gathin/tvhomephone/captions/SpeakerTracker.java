package com.gathin.tvhomephone.captions;

/**
 * Who is talking, without a speaker model. The sound's voice features come in a tenth of a second at a time
 * (VoiceFeatures; null where no voice is heard). Speech between pauses is a stretch; a stretch is one speaker's. Its
 * features averaged (pitch and the spectrum's shape, each measured against how much it varies over the programme) are
 * set against the speakers known so far: it is the nearest when near enough, a new one only when it is long enough to
 * be sure and clearly unlike any (four at most, as broadcast subtitles have colours for). The bar is higher for a short
 * stretch, and the one talking a moment ago has a head start, so the speaker does not flicker; a held note (music, a
 * whistle, a tone) is no voice; a long stretch is cut at a short dip when the voice plainly changes there; and two
 * speakers who turn out to be one (their profiles drift together) become one. Profiles are kept for the programme
 * (until clear()). Anyone may then ask who was talking at a time. Pure Java; any thread.
 */
public final class SpeakerTracker {
    public static final int MAX = 4;
    /** The distance within which a stretch is a speaker's own; the pitch (octaves) and shape (spreads) that make 1.0. */
    static final double SAME = 1.0, PITCH_UNIT = 0.32, SHAPE_UNIT = 0.55;
    /** Tenths without a voice that end a stretch. */
    static final int PAUSE = 3;
    /** The fewest voiced tenths for a stretch to be judged at all, and to start a new speaker. */
    static final int USE_MIN = 4, NEW_MIN = 15;
    /** The first speaker of all is made from less: there is no one to mistake them for. */
    static final int FIRST_MIN = 8;
    /** While a stretch is still being heard it may already look like someone new from this many voiced tenths. */
    static final int GUESS_NEW_MIN = 6;
    /** How far past the bar a new speaker must be; how near two profiles are one; how unlike the sides of a dip. */
    static final double NEW_MARGIN = 1.3, MERGE = 0.5, SPLIT = 1.6;
    /** The one talking a moment ago counts as this much nearer than they are, when choosing among those known. */
    static final double HEAD_START = 0.9;
    /** Voiced tenths wanted each side of a dip before a change is looked for there. */
    static final int DIP_MIN = 10;
    /** A pitch held this steady (octaves) for this many tenths is a note, not a voice. */
    static final double TONE_SPREAD = 0.015;
    static final int TONE_RUN = 5;
    private static final int KEPT = 64, DIM = VoiceFeatures.DIM;

    /** A speaker: the mean of what was heard of them, and how much that was. */
    private final float[][] profile = new float[MAX][];
    private final int[] weight = new int[MAX];
    private final int[] alias = new int[MAX];
    private int count;
    private int last = -1;
    private long lastEnd = Long.MIN_VALUE;

    /** How much each cepstral number varies over the programme (running mean and variance of the voiced tenths). */
    private final double[] mean = new double[DIM], var = new double[DIM];
    private long voiced;

    /** The stretches closed lately (a ring): their first and last tenth and their speaker. */
    private final long[] from = new long[KEPT], to = new long[KEPT];
    private final int[] who = new int[KEPT];
    private long closed;

    /** The stretch being heard: its body (what came before the last dip) and the part since. */
    private boolean open;
    private long start, partStart, lastVoiced, now;
    private final double[] body = new double[DIM], part = new double[DIM];
    private int bodyN, partN, quiet;
    private int guess = -1, guessAt;

    private double tonePitch = Double.NaN;
    private int toneRun;

    public synchronized int count() {
        int n = 0;
        for (int i = 0; i < count; i++) if (profile[i] != null && alias[i] == i) n++;
        return n;
    }

    /** The speaker last decided on (-1: none yet). */
    public synchronized int last() {
        return last < 0 ? -1 : alias[last];
    }

    /** Another programme: everyone forgotten, and what they said; the count of the sound given runs on. */
    public synchronized void clear() {
        for (int i = 0; i < MAX; i++) {
            profile[i] = null;
            weight[i] = 0;
            alias[i] = i;
        }
        count = 0;
        last = -1;
        voiced = 0;
        java.util.Arrays.fill(mean, 0);
        java.util.Arrays.fill(var, 0);
        forgetStretches();
    }

    /** The sound starts again from nought (the recogniser was started again): the speakers are kept, the times not. */
    public synchronized void restart() {
        forgetStretches();
        now = 0;
    }

    private void forgetStretches() {
        closed = 0;
        open = false;
        quiet = 0;
        guess = -1;
        lastEnd = Long.MIN_VALUE;
        toneRun = 0;
        tonePitch = Double.NaN;
    }

    public SpeakerTracker() {
        for (int i = 0; i < MAX; i++) alias[i] = i;
    }

    // ---- the sound coming in ------------------------------------------------------------------------------------

    /** The next tenth of a second's features (null: no voice in it). */
    public synchronized void push(float[] f) {
        long t = now++;
        if (f != null) {
            // A held note: the same pitch tenth after tenth, as no one talks.
            if (!Double.isNaN(tonePitch) && Math.abs(f[0] - tonePitch) < TONE_SPREAD) {
                toneRun++;
            } else {
                toneRun = 1;
                tonePitch = f[0];
            }
            if (toneRun >= TONE_RUN) {
                f = null;
                // What was taken for the start of someone talking was the note's own start: no stretch at all.
                if (open && bodyN + partN < TONE_RUN) {
                    open = false;
                    quiet = 0;
                    guess = -1;
                }
            }
        } else {
            toneRun = 0;
            tonePitch = Double.NaN;
        }
        if (f == null) {
            if (open && ++quiet >= PAUSE) close();
            return;
        }
        learnSpread(f);
        if (!open) {
            open = true;
            start = partStart = t;
            bodyN = partN = 0;
            java.util.Arrays.fill(body, 0);
            java.util.Arrays.fill(part, 0);
            guess = -1;
            guessAt = 0;
        } else if (quiet > 0 && partN >= DIP_MIN) {
            // Talk again after a short dip: was that a change of speaker? If not, what came before it is one body.
            if (bodyN >= DIP_MIN && unlike()) {
                cut();
            } else {
                for (int d = 0; d < DIM; d++) body[d] += part[d];
                bodyN += partN;
            }
            java.util.Arrays.fill(part, 0);
            partN = 0;
            partStart = t;
        }
        for (int d = 0; d < DIM; d++) part[d] += f[d];
        partN++;
        lastVoiced = t;
        quiet = 0;
    }

    private void learnSpread(float[] f) {
        voiced++;
        double w = Math.min(voiced, 3_000);
        for (int d = 1; d < DIM; d++) {
            double was = mean[d];
            mean[d] += (f[d] - was) / w;
            var[d] += ((f[d] - was) * (f[d] - mean[d]) - var[d]) / w;
        }
    }

    /** How much the d'th cepstral number varies: what was measured, leaning on a usual figure until enough is heard. */
    private double spread(int d) {
        double usual = 4.0 / (1 + 0.45 * d);
        double n = Math.min(voiced, 3_000), n0 = 30;
        return Math.sqrt((n * Math.max(0, var[d]) + n0 * usual * usual) / (n + n0));
    }

    /** Whether the part since the last dip is plainly another voice than the body before it. */
    private boolean unlike() {
        float[] a = meanOf(body, bodyN), b = meanOf(part, partN);
        return distance(a, b) > SPLIT * bar(Math.min(bodyN, partN));
    }

    /** The stretch cut at the last dip: its body closed as a stretch of its own, the part since the body of the next. */
    private void cut() {
        record(start, partStart - 1, decide(meanOf(body, bodyN), bodyN, start, partStart - 1, true));
        start = partStart;
        System.arraycopy(part, 0, body, 0, DIM);
        bodyN = partN;
        guess = -1;
        guessAt = 0;
    }

    private void close() {
        open = false;
        quiet = 0;
        if (bodyN >= DIP_MIN && partN >= DIP_MIN && unlike()) {
            cut();
        } else {
            for (int d = 0; d < DIM; d++) body[d] += part[d];
            bodyN += partN;
        }
        java.util.Arrays.fill(part, 0);
        partN = 0;
        record(start, lastVoiced, decide(meanOf(body, bodyN), bodyN, start, lastVoiced, true));
    }

    private void record(long first, long end, int speaker) {
        int i = (int) (closed % KEPT);
        from[i] = first;
        to[i] = end;
        who[i] = speaker;
        closed++;
    }

    private static float[] meanOf(double[] sum, int n) {
        float[] m = new float[DIM];
        if (n > 0) for (int d = 0; d < DIM; d++) m[d] = (float) (sum[d] / n);
        return m;
    }

    // ---- telling them apart -------------------------------------------------------------------------------------

    /** How far apart two mean feature vectors are, 1.0 being about as far as one voice strays from itself. */
    synchronized double distance(float[] a, float[] b) {
        double dp = (a[0] - b[0]) / PITCH_UNIT;
        double ds = 0;
        for (int d = 1; d < DIM; d++) {
            double x = (a[d] - b[d]) / spread(d);
            ds += x * x;
        }
        ds = Math.sqrt(ds / (DIM - 1)) / SHAPE_UNIT;
        return Math.sqrt(dp * dp + ds * ds);
    }

    /** Pure: the bar for a stretch of n voiced tenths: higher for a short one, whose mean says less. */
    static double bar(int n) {
        return SAME * (1 + 1.5 / Math.sqrt(Math.max(1, n)));
    }

    /** The speaker of a stretch with this mean over n voiced tenths, from one tenth to another; learnt from when keep. */
    private int decide(float[] m, int n, long startsAt, long endsAt, boolean keep) {
        if (n < USE_MIN) return last < 0 ? -1 : alias[last];
        if (count == 0) {
            // The first speaker there is: made of enough voice to know them again by.
            if (n < (keep ? FIRST_MIN : GUESS_NEW_MIN)) return -1;
            if (!keep) return 0;
            return create(m, n, endsAt);
        }
        int near = -1;
        double d = Double.MAX_VALUE;
        // Someone new only when unlike everyone, as they are (the head start is for choosing, not for this), and by
        // more where little has been heard of the one they are nearest to: one stretch says little of a voice.
        boolean unlikeAll = true;
        for (int i = 0; i < count; i++) {
            if (profile[i] == null || alias[i] != i) continue;
            double x = distance(m, profile[i]);
            if (x <= NEW_MARGIN * SAME * (1 + 1.5 / Math.sqrt(Math.max(1, n)) + 1.5 / Math.sqrt(Math.max(1, weight[i])))) unlikeAll = false;
            // The one talking a moment ago is the likelier of those known.
            if (last >= 0 && i == alias[last] && startsAt - lastEnd < 15) x *= HEAD_START;
            if (x < d) {
                d = x;
                near = i;
            }
        }
        double bar = bar(n);
        boolean fresh = unlikeAll && n >= (keep ? NEW_MIN : GUESS_NEW_MIN) && free() >= 0;
        if (fresh) {
            if (!keep) return free();
            return create(m, n, endsAt);
        }
        if (keep) {
            // Learnt from only when it is plainly theirs: a doubtful stretch is given to them but teaches nothing.
            if (d <= bar) {
                int w = Math.min(weight[near], 400);
                for (int k = 0; k < DIM; k++) profile[near][k] = (profile[near][k] * w + m[k] * n) / (w + n);
                weight[near] += n;
                merge(near);
            }
            last = near;
            lastEnd = endsAt;
        }
        return near;
    }

    private int free() {
        for (int i = 0; i < MAX; i++) if (profile[i] == null) return i;
        return -1;
    }

    private int create(float[] m, int n, long endsAt) {
        int i = free();
        if (i < 0) return last < 0 ? 0 : alias[last];
        profile[i] = m.clone();
        weight[i] = n;
        alias[i] = i;
        count = Math.max(count, i + 1);
        last = i;
        lastEnd = endsAt;
        return i;
    }

    /** Two speakers whose profiles have come together are one: the later takes the earlier's number from now on. */
    private void merge(int i) {
        for (int j = 0; j < count; j++) {
            if (j == i || alias[j] != j || profile[j] == null) continue;
            if (distance(profile[i], profile[j]) >= MERGE) continue;
            int keep = Math.min(i, j), drop = Math.max(i, j);
            int a = weight[keep], b = weight[drop];
            for (int k = 0; k < DIM; k++) profile[keep][k] = (profile[keep][k] * a + profile[drop][k] * b) / Math.max(1, a + b);
            weight[keep] = a + b;
            // The number let go is free for a new voice; what was said under it counts as the other's.
            profile[drop] = null;
            weight[drop] = 0;
            for (int x = 0; x < MAX; x++) if (alias[x] == drop) alias[x] = keep;
            if (last == drop) last = keep;
            return;
        }
    }

    // ---- who was talking when ------------------------------------------------------------------------------------

    /** The speaker of the stretch being heard, as far as can be told yet (looked at afresh every half second). */
    private int guessed() {
        int n = bodyN + partN;
        if (n < USE_MIN) return -1;
        if (guess >= 0 && n < guessAt + 5) return guess;
        double[] sum = new double[DIM];
        for (int d = 0; d < DIM; d++) sum[d] = body[d] + part[d];
        int g = decide(meanOf(sum, n), n, start, lastVoiced, false);
        guess = g;
        guessAt = n;
        return g;
    }

    /** Where a time falls: the index of the closed stretch (0…), -2 for the one being heard, -1 for none near. */
    private long find(long posMs) {
        long c = posMs / 100;
        if (open && c >= start - 2) return -2;
        long best = -1, bestGap = Long.MAX_VALUE;
        if (open && c >= start - 5) {
            best = -2;
            bestGap = start - c;
        }
        for (long k = closed - 1; k >= Math.max(0, closed - KEPT); k--) {
            int i = (int) (k % KEPT);
            if (c >= from[i] - 2 && c <= to[i] + 2) return k;
            // Not inside one: the one that starts just after (a word's first sound may not be voiced), else the one
            // that ended not long before.
            long gap = c < from[i] ? (from[i] - c <= 5 ? from[i] - c : Long.MAX_VALUE) : (c - to[i] <= 15 ? 4 + c - to[i] : Long.MAX_VALUE);
            if (gap < bestGap) {
                bestGap = gap;
                best = k;
            }
            if (c > to[i] + 15) break;
        }
        return best;
    }

    /** Who is talking at this time (ms of the sound given): 0, 1, 2, 3; -1 when no one is known to be. */
    public synchronized int at(long posMs) {
        long k = find(posMs);
        if (k == -1) return -1;
        int w = k == -2 ? guessed() : who[(int) (k % KEPT)];
        // A number no one has yet (the stretch being heard looks like someone new) stands as it is.
        return w < 0 ? -1 : profile[w] == null && k == -2 ? w : alias[w];
    }

    /** The stretch of speech a time falls in: a number of its own (-1: none). Words of one stretch are one speaker's. */
    public synchronized long stretchAt(long posMs) {
        long k = find(posMs);
        if (k == -1) return -1;
        return k == -2 ? start : from[(int) (k % KEPT)];
    }
}
