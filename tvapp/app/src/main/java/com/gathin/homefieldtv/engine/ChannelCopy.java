package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The channels' disk copy in Packed's binary form (channels.bin), drawn at once as the app starts: every channel as
 * the playlists gave them, in their order (the hidden playlists' too: Show in Homefield), each with its part in the
 * lists as they were made: a channel of the lists (with its name for search and its guide category: Lists.Index), a
 * backup of one (Library.merged), or left out (its playlist hidden). Read back with the same playlists hidden, the lists
 * are made again without matching every name or reading every name's words; with others hidden, from the channels as
 * before (and after an update: what was worked out is this build's to work out again, BuildStamp). Only for these very
 * playlists (their fingerprint); channels.tsv,
 * the text copy before it, is still read once when it is all there is.
 */
final class ChannelCopy {
    private ChannelCopy() {}

    static final int MAGIC = 0x48464c33, MAGIC_V2 = 0x48464c32; // "HFL3"; "HFL2": Packed's table before SHARE_MAX
    private static final int MAIN = 0, BACKUP = 1, LEFT_OUT = 2;

    /** A copy read back: every channel as read, and (made with these playlists hidden) the lists' channels made one. */
    static final class Got {
        final List<Channel> raw;
        /** The lists' channels, each with its backups, and what was worked out from each; null: made again from raw. */
        final List<Channel> mains;
        final String[] lower;
        final byte[] genre;
        final String guideUrl;
        final long at;

        Got(List<Channel> raw, List<Channel> mains, String[] lower, byte[] genre, String guideUrl, long at) {
            this.raw = raw;
            this.mains = mains;
            this.lower = lower;
            this.genre = genre;
            this.guideUrl = guideUrl;
            this.at = at;
        }
    }

    /** The playlists hidden, as one string (in the copy's head). */
    static String hiddenKey(Set<String> hidden) {
        return hidden == null || hidden.isEmpty() ? "" : String.join(",", new TreeSet<>(hidden));
    }

    static void write(File f, long stamp, String fingerprint, String hidden, long at, String guideUrl, List<Channel> raw, Lists.Index ix)
            throws IOException {
        List<Channel> ch = ix.channels;
        // Every channel as the playlists gave it (raw), or the lists' own with their backups (no raw kept: the previews).
        List<Channel> all = raw;
        if (all.isEmpty()) {
            all = new ArrayList<>();
            for (Channel m : ch) {
                all.add(m);
                all.addAll(m.alternates);
            }
        }
        Map<Channel, Integer> place = new IdentityHashMap<>(ch.size() * 2);
        Map<Channel, Integer> backupOf = new IdentityHashMap<>();
        for (int i = 0; i < ch.size(); i++) {
            place.put(ch.get(i), i);
            for (Channel a : ch.get(i).alternates) backupOf.put(a, i);
        }
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.l(stamp);
            o.s(fingerprint);
            o.s(hidden);
            o.l(at);
            o.s(guideUrl);
            o.i(all.size());
            o.i(ch.size());
            for (Channel c : all) {
                Integer main = place.get(c), backup = main == null ? backupOf.get(c) : null;
                if (main != null) {
                    o.b(MAIN);
                    o.s(ix.lower[main]);
                    o.b(ix.genre[main] & 0xff);
                } else if (backup != null) {
                    o.b(BACKUP);
                    o.i(backup);
                } else {
                    o.b(LEFT_OUT);
                }
                channel(o, c);
            }
            o.commit();
        }
    }

    private static void channel(Packed.Out o, Channel c) throws IOException {
        o.s(c.key);
        o.s(c.name);
        o.s(c.group);
        o.s(c.logo);
        o.s(c.url);
        o.s(c.tvgId);
        o.s(c.userAgent);
        o.s(c.referrer);
        o.i(c.number);
        o.s(c.catchup);
        o.s(c.catchupSource);
        o.i(c.archiveDays);
        o.s(c.zone);
    }

    private static Channel channel(Packed.In in) throws IOException {
        // Java reads the arguments left to right: in the order they were written.
        return new Channel(in.s(), in.s(), in.s(), in.s(), in.s(), in.s(), in.s(), in.s(), in.i(), in.s(), in.s(), in.i(), in.s());
    }

    /**
     * The copy read back, null when there is none for these playlists made by this build (or it is broken); its lists'
     * channels only when it was made with these very playlists hidden.
     */
    static Got read(File f, long stamp, String fingerprint, String hidden) {
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            int magic = in.i();
            if (magic == MAGIC_V2) in.legacy();
            else if (magic != MAGIC) return null;
            // Made by another build (an update): the channels as they were all the same, the lists made again from them
            // (what this build works out from the names may differ). Never a start with no channels after an update.
            boolean sameBuild = in.l() == stamp;
            if (!in.s().equals(fingerprint)) return null;
            boolean same = in.s().equals(hidden) && sameBuild;
            long at = in.l();
            String guideUrl = in.s();
            int n = in.i(), mainsN = in.i();
            List<Channel> raw = new ArrayList<>(n), mains = new ArrayList<>(mainsN);
            String[] lower = new String[mainsN];
            byte[] genre = new byte[mainsN];
            for (int i = 0; i < n; i++) {
                int role = in.b();
                String low = null;
                byte g = 0;
                int backup = -1;
                if (role == MAIN) {
                    low = in.s();
                    g = (byte) in.b();
                } else if (role == BACKUP) {
                    backup = in.i();
                }
                Channel c = channel(in);
                raw.add(c);
                if (role == MAIN && mains.size() < mainsN) {
                    lower[mains.size()] = low;
                    genre[mains.size()] = g;
                    mains.add(c);
                } else if (role == BACKUP && backup >= 0 && backup < mains.size()) {
                    mains.get(backup).alternates.add(c);
                } else if (role != LEFT_OUT) {
                    same = false;
                }
            }
            if (mains.size() != mainsN) same = false;
            if (!same) {
                for (Channel m : mains) m.alternates.clear();
                return new Got(raw, null, null, null, guideUrl, at);
            }
            return new Got(raw, mains, lower, genre, guideUrl, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
