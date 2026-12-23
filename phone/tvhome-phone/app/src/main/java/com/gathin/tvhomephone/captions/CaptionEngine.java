package com.gathin.tvhomephone.captions;

/**
 * Something that turns speech into words as it is heard, on the device: the phone's own recogniser (OnDeviceEngine) or
 * an offline model (VoskEngine). Fed 16 kHz mono 16-bit sound by one thread at a time; tells its listener on the main
 * thread. Places in the sound are counted in ms of everything it was fed since it started (what it had to drop too).
 */
interface CaptionEngine {
    interface Listener {
        /**
         * The words of what is being said now, as far as they go (they may still change): with when each begins and
         * ends where the engine knows (null where it doesn't), and how much sound it had taken in when it said so.
         */
        void partial(String text, long[] starts, long[] ends, long heardMs);

        /**
         * What was just said, finished, the same way. "" when it was nothing worth keeping (noise, music, words it is
         * not sure of): whatever was shown of it as it was being said is to go.
         */
        void line(String text, long[] starts, long[] ends, long heardMs);

        /** It can't go on: why, and whether the other engine should try instead. */
        void failed(String why, boolean tryOther);
    }

    void start(Listener l);

    /** A piece of sound. False when there was no room for it (it counts as fed all the same) or it has stopped. */
    boolean feed(short[] pcm, int n);

    /** Waits, at most this long, until a piece can be taken; false when none can (still full, or stopped). */
    boolean room(long waitMs);

    /** What it has heard so far is dropped (a jump, another channel): nothing of it is told after this. */
    void reset();

    void stop();

    /** Roughly how long after a word is said the engine shows it in a partial result (ms). */
    int partialLagMs();

    /** Whether its words come bare: no capitals, no full stops, numbers spelt out. */
    boolean plain();

    /** The work it takes: seconds of processing for a second of sound (0 when it can't be measured). */
    float load();

    /** Its name, for the log. */
    String name();
}
