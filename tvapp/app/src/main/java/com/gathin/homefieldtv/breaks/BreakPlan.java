package com.gathin.homefieldtv.breaks;

/**
 * Pure: the running order of a break's programme (BreakProgramme), after the competition's intro: a sting in the
 * competition's colours, a first block of short highlights (FIRST_CLIPS_MS at most), a sting, then the stats, which
 * always get their time after the first highlights; while the break goes on, more short highlights and stats pages take
 * turns; as the programme comes back, the hand-back sting, timed to end just as it shows.
 *
 * <p>When the programme comes back (backAt, the wall clock) is known from the look-ahead, everything is fitted to it: the
 * first highlights are cut short so the stats still get at least MIN_STATS_MS (the highlights left out when fewer than
 * MIN_CLIPS_MS would be left), and the hand-back sting starts HAND_BACK_MS before it. Not known, each block runs its own
 * time and the programme ends at once when the channel's own signs say the programme is back (BreakProgramme.backNow);
 * with nothing that could see it come back, never longer than BLIND_MS after the break began, and never longer than CAP_MS
 * whatever happens. Back, a key, another channel: it stops (stop).
 *
 * <p>The clock is whatever the caller's is (the wall clock, ms); nothing here waits or reads it.
 */
public final class BreakPlan {
    /** What plays: a sting (into what, Step.lead), highlights, the stats, the hand-back sting, nothing more. */
    public static final int STING = 0, CLIPS = 1, STATS = 2, HAND_BACK = 3, END = 4;

    /** A sting between blocks; the short one between two clips; the hand-back (its last FADE_MS the picture's return). */
    public static final long STING_MS = 2_400L, GAP_MS = 1_400L, HAND_BACK_MS = 2_200L, FADE_MS = 400L;
    /** The first highlights block at most; later ones; a block (or a clip) shorter than these isn't started. */
    public static final long FIRST_CLIPS_MS = 75_000L, MORE_CLIPS_MS = 45_000L, MIN_CLIPS_MS = 15_000L, MIN_CLIP_MS = 12_000L;
    /** One clip at most (a short highlight, never the whole video). */
    public static final long CLIP_MAX_MS = 40_000L;
    /** The stats' least time after the first highlights (with the return known); a later stats block. */
    public static final long MIN_STATS_MS = 30_000L, REPRISE_MS = 32_000L;
    /** Never over the channel longer than these after the break began: at all; with nothing to see the programme back. */
    public static final long CAP_MS = 5 * 60_000L, BLIND_MS = 2 * 60_000L;

    /** One step of the programme: its kind, what a sting leads to, when it ends at the latest, whether it is the first. */
    public static final class Step {
        public final int kind, lead;
        public final long until;
        /** The stats: the whole set (the first block), else a reprise of some pages. Highlights: the first block. */
        public final boolean first;

        Step(int kind, int lead, long until, boolean first) {
            this.kind = kind;
            this.lead = lead;
            this.until = until;
            this.first = first;
        }

        /** Its time from now (ms, never below 0). */
        public long ms(long now) {
            return Math.max(0, until - now);
        }

        @Override public String toString() {
            return name(kind) + (kind == STING ? " into " + name(lead) : "") + (first ? " (first)" : "") + " until " + until;
        }
    }

    private final boolean clipsOk, statsOk;
    private final long statsFull, breakAt, cap;
    private int clipsLeft;
    private long backAt = -1;
    private boolean ended, statsShown, clipsShown;
    /** The block on now (CLIPS or STATS, -1 none), when it must end, and the clips started in it. */
    private int block = -1;
    private long blockUntil;
    private int clipsInBlock;

    /**
     * breakAt: when the break began on the screen. clips: how many highlights there are to try (0: none, or the TV can't
     * play them over the live channel). statsMs: the whole stats set's length (0: no stats). blind: nothing could see the
     * programme come back (no look-ahead, no logo watched, no cues).
     */
    public BreakPlan(long breakAt, int clips, long statsMs, boolean blind) {
        this.breakAt = breakAt;
        this.clipsLeft = Math.max(0, clips);
        this.clipsOk = clips > 0;
        this.statsFull = Math.max(0, statsMs);
        this.statsOk = statsMs > 0;
        this.cap = breakAt + (blind ? BLIND_MS : CAP_MS);
    }

    /** Whether there is anything at all to play. */
    public boolean any() {
        return clipsOk || statsOk;
    }

    /** The programme's return seen ahead: when it shows (the wall clock); -1 for not known. */
    public void backAt(long wall) {
        backAt = wall;
    }

    public long backAt() {
        return backAt;
    }

    /** When everything must be over: the return when known (and before the cap), else the cap. */
    public long deadline() {
        return backAt > 0 && backAt < cap ? backAt : cap;
    }

    /** When the hand-back sting starts: HAND_BACK_MS before the deadline. */
    public long handBackAt() {
        return deadline() - HAND_BACK_MS;
    }

    /** Stopped (Back, a key, the programme back, another channel): nothing more. */
    public void stop() {
        ended = true;
    }

    public boolean ended() {
        return ended;
    }

    /**
     * The first step, the programme beginning at now (the intro over, or the break just on the screen): a sting into the
     * highlights, or into the stats when no highlights fit; END when neither fits before the programme is back (the
     * channel then shows as it is).
     */
    public Step start(long now) {
        if (!any()) return end();
        long left = handBackAt() - now;
        boolean clips = clipsOk && firstClipsMs(now + STING_MS) >= MIN_CLIPS_MS;
        boolean stats = statsOk && left >= STING_MS + Math.min(statsFull, MIN_STATS_MS) / 2;
        if (!clips && !stats) return end();
        return sting(now, clips ? CLIPS : STATS);
    }

    /** What comes after a step ended at now (its kind as it was). */
    public Step next(int ended, long now) {
        if (this.ended) return end();
        if (ended == HAND_BACK || now >= deadline()) return end();
        if (now >= handBackAt() - Math.min(GAP_MS, 600L)) return handBack(now);
        switch (ended) {
            case STING:
                return block == CLIPS ? clipsBlock(now) : block == STATS ? statsBlock(now) : handBack(now);
            case CLIPS:
                block = -1;
                return afterClips(now);
            case STATS:
                block = -1;
                return afterStats(now);
            default:
                return handBack(now);
        }
    }

    /** A sting into lead: the block it leads to is set now, begun when the sting ends. */
    private Step sting(long now, int lead) {
        block = lead;
        long until = Math.min(now + STING_MS, handBackAt());
        return new Step(STING, lead, until, false);
    }

    private Step clipsBlock(long now) {
        boolean first = !clipsShown;
        long most = first ? FIRST_CLIPS_MS : MORE_CLIPS_MS;
        long ms = first ? firstClipsMs(now) : Math.min(most, handBackAt() - now - (statsOk ? STING_MS : 0));
        if (!clipsOk || clipsLeft <= 0 || ms < (first ? MIN_CLIPS_MS : MIN_CLIP_MS)) {
            block = -1;
            return afterClips(now);
        }
        clipsShown = true;
        block = CLIPS;
        blockUntil = now + ms;
        clipsInBlock = 0;
        return new Step(CLIPS, CLIPS, blockUntil, first);
    }

    /**
     * The first highlights block's time if it began at from: FIRST_CLIPS_MS at most, and short enough that the stats still
     * get MIN_STATS_MS (or all of theirs, if less) after a sting, before the hand-back.
     */
    long firstClipsMs(long from) {
        long left = handBackAt() - from;
        long stats = statsOk ? STING_MS + Math.min(statsFull, MIN_STATS_MS) : 0;
        return Math.max(0, Math.min(FIRST_CLIPS_MS, left - stats));
    }

    private Step afterClips(long now) {
        if (statsOk && handBackAt() - now >= STING_MS + Math.min(statsFull, MIN_STATS_MS) / 2) return sting(now, STATS);
        if (clipsOk && clipsLeft > 0 && handBackAt() - now >= STING_MS + MIN_CLIP_MS) return sting(now, CLIPS);
        return handBack(now);
    }

    private Step statsBlock(long now) {
        boolean first = !statsShown;
        long room = handBackAt() - now;
        long ms = first ? Math.min(statsFull, room) : Math.min(Math.min(REPRISE_MS, statsFull), room);
        if (!statsOk || ms < Math.min(statsFull, MIN_STATS_MS) / 2) {
            block = -1;
            return afterStats(now);
        }
        statsShown = true;
        block = STATS;
        blockUntil = now + ms;
        return new Step(STATS, STATS, blockUntil, first);
    }

    private Step afterStats(long now) {
        long room = handBackAt() - now;
        if (clipsOk && clipsLeft > 0 && room >= STING_MS + MIN_CLIP_MS) return sting(now, CLIPS);
        if (statsOk && room >= STING_MS + Math.min(statsFull, MIN_STATS_MS) / 2) return sting(now, STATS);
        return handBack(now);
    }

    /**
     * The hand-back sting, ending at the deadline: HAND_BACK_MS as a rule, longer when too little is left for anything else
     * (it holds, counting down to the programme's return when that is known).
     */
    private Step handBack(long now) {
        block = -1;
        return new Step(HAND_BACK, END, Math.max(now, deadline()), false);
    }

    private Step end() {
        ended = true;
        block = -1;
        return new Step(END, END, 0, false);
    }

    // ---- inside a highlights block ----------------------------------------------------------------------------------

    /**
     * In a highlights block: the next clip's time (ms) if it began at now, after the short sting between two clips when one
     * played before it in the block; 0 for none (the block over: no clips left, or too little time).
     */
    public long clipSlot(long now) {
        if (block != CLIPS || clipsLeft <= 0) return 0;
        long room = Math.min(blockUntil, handBackAt()) - now - (clipsInBlock > 0 ? GAP_MS : 0);
        long slot = Math.min(CLIP_MAX_MS, room);
        return slot >= MIN_CLIP_MS ? slot : 0;
    }

    /** Whether the next clip comes after the short sting (one has played in this block). */
    public boolean gapFirst() {
        return clipsInBlock > 0;
    }

    /** A clip began to play (counted against those there are). */
    public void clipPlayed() {
        clipsInBlock++;
        clipsLeft--;
    }

    /** A clip that never played (an error, a stall, the video's owner not letting it play here): one fewer to try. */
    public void clipFailed() {
        clipsLeft--;
    }

    public int clipsLeft() {
        return clipsLeft;
    }

    /**
     * The return newly known (or moved) while a highlights block is on: the block fitted to it, the first highlights cut
     * short so the stats still get their time after them (as start and firstClipsMs fit them). Its end (the wall clock).
     */
    public long refit(long now) {
        if (block != CLIPS) return blockUntil();
        if (statsOk && !statsShown) {
            blockUntil = Math.min(blockUntil, Math.max(now, handBackAt() - STING_MS - Math.min(statsFull, MIN_STATS_MS)));
        }
        return blockUntil();
    }

    /** When the block on now ends (the wall clock); 0 with none. */
    public long blockUntil() {
        return block < 0 ? 0 : Math.min(blockUntil, handBackAt());
    }

    public static String name(int kind) {
        switch (kind) {
            case STING: return "a sting";
            case CLIPS: return "highlights";
            case STATS: return "the stats";
            case HAND_BACK: return "the hand-back";
            default: return "the end";
        }
    }
}
