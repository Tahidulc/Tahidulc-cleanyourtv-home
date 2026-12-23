package com.gathin.homefieldtv;

import com.gathin.broadcast.PlaylistOrder;
import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings › Playlists: a playlist edited, the playlists put in order, and how each one's last refresh went.
 *
 * <pre>
 *   playlists            each playlist's line says how it last went ("Refreshed today at 14:05", or what is wrong, with
 *                        the amber dot). One lifted to be moved (its page's Move playlist) is carried by Up and Down;
 *                        OK puts it there, Back leaves it where it was
 *   playlist:ID          Status first (OK on a problem opens Edit playlist) · Edit playlist › · Move playlist
 *   playlist.edit:ID     Name · Server address · Username · Password (as dots) · Show password; or, for an M3U
 *                        playlist, Playlist address · EPG address · Show the addresses in full; then Save changes
 * </pre>
 *
 * Saving checks the new login first, in the background: when it works the playlist is saved and read again; when it
 * doesn't, nothing is changed and the family is asked whether to save it anyway. Only a name changed is saved at once.
 * An edited playlist is the same playlist (its id stays, and with it its channels' keys), so its favourites, hidden
 * channels, order, history and reminders stay. A password shows as dots and an address by its server alone unless the
 * family asks to see them; hidden, they are never put back in the keyboard's field.
 */
final class PlaylistSettings implements SettingsScreen.Pages {
    /** A playlist's edit page: this and its id. */
    static final String EDIT = "playlist.edit:";
    /** What is typed on the edit page: this and the field's name. */
    private static final String FIELD = "pe:";

    private final TvActivity tv;
    private final SettingsScreen s;
    /** The playlist being edited ("" none), and what its fields hold now: kept on this screen only until it is saved. */
    private String editing = "";
    private String name = "", server = "", user = "", pass = "", url = "", guide = "";
    private boolean xtream, reveal, checking;
    /** The last word under Save changes. */
    private String said = "";
    /** Move mode: every playlist's id in the order being arranged, and the one lifted; null while nothing moves. */
    private List<String> moving;
    private String lifted;

    PlaylistSettings(TvActivity tv, SettingsScreen s) {
        this.tv = tv;
        this.s = s;
    }

    static boolean ownsPage(String page) {
        return page.startsWith(EDIT);
    }

    static boolean ownsField(String field) {
        return field.startsWith(FIELD);
    }

    /** Pure: the playlist an edit page is for. */
    static String idOf(String page) {
        return page.startsWith(EDIT) ? page.substring(EDIT.length()) : "";
    }

    @Override public boolean owns(String page) {
        return ownsPage(page);
    }

    @Override public String title(String page) {
        Sources.Entry e = Sources.get(tv, idOf(page));
        return e == null ? "Edit playlist" : "Edit " + e.name;
    }

    // ---- Settings › Playlists: the list, and each playlist's own page ---------------------------------------------------

    /** Whether any playlist in use has something wrong with it now: the dot on Settings' Playlists. */
    static boolean anyTroubled(android.content.Context c) {
        for (Sources.Entry e : Sources.inUse(c)) if (PlaylistStatus.kept(c, e.id).troubled()) return true;
        return false;
    }

    /** The playlists as Settings lists them: in the family's order, or the one being arranged while one is moving. */
    List<Sources.Entry> listed() {
        List<Sources.Entry> all = Sources.list(tv);
        if (moving == null) return all;
        List<Sources.Entry> out = new ArrayList<>(all.size());
        for (String id : moving) for (Sources.Entry e : all) if (e.id.equals(id)) out.add(e);
        // (One that came while it was being arranged, from another device: after the rest.)
        for (Sources.Entry e : all) if (!moving.contains(e.id)) out.add(e);
        return out;
    }

    /** The playlists' rows on Settings › Playlists: each one's name, and how its last refresh went under it. */
    void playlistRows(List<RowList.Row> out) {
        String active = Sources.active(tv);
        long now = System.currentTimeMillis();
        for (Sources.Entry e : listed()) {
            boolean used = active.isEmpty() || active.equals(e.id);
            PlaylistStatus.Kept k = PlaylistStatus.kept(tv, e.id);
            RowList.Row r = MoreSettings.page("playlist:" + e.id, e.name + (used ? "" : "  (not in use)"), line(e, k, used, now));
            r.dot = used && k.troubled();
            r.lifted = e.id.equals(lifted);
            out.add(r);
        }
    }

    /**
     * Pure: a playlist's line: how its last refresh went ("Refreshed today at 14:05", or what is wrong). One not in
     * use, or not read yet, says what kind it is and where it comes from (as its own page always does).
     */
    static String line(Sources.Entry e, PlaylistStatus.Kept k, boolean used, long now) {
        String status = used ? PlaylistStatus.line(k, now) : "";
        return status.isEmpty() ? e.source.describe() : status;
    }

    /** A playlist's own page: how it is first, then the ways in to editing and moving it (ExtraSettings adds the rest). */
    void statusRows(Sources.Entry e, List<RowList.Row> out) {
        long now = System.currentTimeMillis();
        String active = Sources.active(tv);
        boolean used = active.isEmpty() || active.equals(e.id);
        PlaylistStatus.Kept k = PlaylistStatus.kept(tv, e.id);
        String status = used ? PlaylistStatus.line(k, now) : "Not in use";
        if (!status.isEmpty()) {
            // Something wrong: OK on it opens the page to put it right.
            boolean wrong = used && k.troubled();
            RowList.Row r = RowList.Row.item(wrong ? "page:" + EDIT + e.id : "info:status", "Status", status);
            r.dot = wrong;
            out.add(r);
        }
    }

    void editRows(Sources.Entry e, List<RowList.Row> out) {
        boolean m3u = Source.M3U.equals(e.source.type);
        out.add(MoreSettings.page(EDIT + e.id, "Edit playlist", m3u ? "Its name and its address" : "Its name and its login"));
        if (Sources.list(tv).size() > 1) out.add(RowList.Row.item("do:move", "Move playlist", "Up or down your list of playlists"));
    }

    // ---- move mode ------------------------------------------------------------------------------------------------------

    /** Move playlist, from a playlist's own page: back on Settings › Playlists with it lifted, for Up and Down to carry. */
    void move(String id) {
        Sources.Entry e = Sources.get(tv, id);
        if (e == null) return;
        moving = new ArrayList<>();
        for (Sources.Entry x : Sources.list(tv)) moving.add(x.id);
        lifted = id;
        s.up();
        s.lift("page:playlist:" + id, e.name, new SettingsScreen.Mover() {
            @Override public void carry(int dir) {
                if (moving == null) return;
                int at = moving.indexOf(lifted);
                if (at >= 0) moving = PlaylistOrder.moved(moving, at, at + dir);
            }

            @Override public void put(boolean here) {
                List<String> order = moving;
                moving = null;
                lifted = null;
                // Kept once, where it was put: how the playlists are listed everywhere from now on.
                if (here && order != null && Sources.reorder(tv, order)) Library.get(tv).listed();
            }
        });
    }

    // ---- the edit page --------------------------------------------------------------------------------------------------

    /** The fields as the playlist has them, the first time its page is made. */
    private void begin(Sources.Entry e) {
        if (e.id.equals(editing)) return;
        editing = e.id;
        xtream = Source.XTREAM.equals(e.source.type);
        name = e.name;
        server = e.source.server;
        user = e.source.user;
        pass = e.source.pass;
        url = e.source.m3uUrl;
        guide = e.source.guideUrl;
        reveal = false;
        checking = false;
        said = "";
    }

    /** The playlist's source with the fields as they are now: the same kind (a playlist never changes kind). */
    private Source typed(Sources.Entry e) {
        return xtream ? new Source(Source.XTREAM, null, e.source.guideUrl, server, user, pass) : new Source(Source.M3U, url, guide, null, null, null);
    }

    /** Pure: whether two sources are the same login (their kind, their addresses, the username and the password). */
    static boolean same(Source a, Source b) {
        return a.type.equals(b.type) && a.m3uUrl.equals(b.m3uUrl) && a.guideUrl.equals(b.guideUrl) && a.server.equals(b.server)
                && a.user.equals(b.user) && a.pass.equals(b.pass);
    }

    /** An address as the page shows it: its server alone unless the family asked to see it in full. */
    private String shown(String address) {
        return reveal ? address : PlaylistStatus.addressShown(address);
    }

    @Override public List<RowList.Row> rows(String page) {
        List<RowList.Row> out = new ArrayList<>();
        Sources.Entry e = Sources.get(tv, idOf(page));
        if (e == null) {
            out.add(RowList.Row.note("This playlist has gone from this TV."));
            return out;
        }
        begin(e);
        out.add(RowList.Row.item("type:name", "Name", name));
        if (xtream) {
            out.add(RowList.Row.item("type:server", "Server address", shown(server)));
            out.add(RowList.Row.item("type:user", "Username", user));
            out.add(RowList.Row.item("type:pass", "Password", pass.isEmpty() ? "" : reveal ? pass : ExtraSettings.dots(pass.length())));
            out.add(MoreSettings.tog("reveal", "Show password", reveal ? "Shown here and while it is typed" : "Hidden: it is typed as dots", reveal));
        } else {
            out.add(RowList.Row.item("type:url", "Playlist address", shown(url)));
            out.add(RowList.Row.item("type:guide", "EPG address (XMLTV)", guide.isEmpty() ? "Optional: the playlist's own is used" : shown(guide)));
            out.add(MoreSettings.tog("reveal", "Show the addresses in full", reveal ? "Shown here and while they are typed"
                    : "Hidden: an address can hold your login", reveal));
        }
        boolean changed = !same(typed(e), e.source) || !name.trim().equals(e.name);
        out.add(RowList.Row.item("do:save", "Save changes", checking ? "Checking the login…" : !changed ? "Nothing has been changed"
                : same(typed(e), e.source) ? "Only its name has changed" : "The login is checked first"));
        if (!said.isEmpty()) out.add(RowList.Row.note(said));
        out.add(RowList.Row.note("It stays the same playlist: its favourites, hidden channels, order and history are kept."));
        return out;
    }

    @Override public void chosen(String page, RowList.Row row) {
        String t = row.tag instanceof String ? (String) row.tag : "";
        // A check under way: nothing changes under it.
        if (checking) return;
        if (t.equals("tog:reveal")) {
            reveal = !reveal;
            s.refresh();
        } else if (t.startsWith("type:")) {
            String f = t.substring(5);
            s.type(FIELD + f, row.title, value(FIELD + f), f.equals("pass") && !reveal);
        } else if (t.equals("do:save")) {
            save(idOf(page));
        }
    }

    /** What a field starts with on the keyboard: a hidden password or address is typed afresh, never put back. */
    @Override public String value(String field) {
        switch (field.substring(FIELD.length())) {
            case "name": return name;
            case "user": return user;
            case "pass": return reveal ? pass : "";
            case "server": return reveal || PlaylistStatus.plain(server) ? server : "";
            case "url": return reveal || PlaylistStatus.plain(url) ? url : "";
            case "guide": return reveal || PlaylistStatus.plain(guide) ? guide : "";
            default: return "";
        }
    }

    /** Pure: nothing typed for an address (or only what the field starts with). */
    static boolean blank(String v) {
        return v.isEmpty() || v.equals("http://") || v.equals("https://");
    }

    @Override public void typed(String field, String text) {
        String v = text.trim();
        switch (field.substring(FIELD.length())) {
            case "name": name = v; break;
            // Nothing typed leaves what was there: a field that started empty only because it was hidden is not emptied.
            case "server": if (!blank(v)) server = v; break;
            case "user": if (!v.isEmpty()) user = v; break;
            case "pass": if (!v.isEmpty()) pass = v; break;
            case "url": if (!blank(v)) url = v; break;
            case "guide":
                // (Optional: emptied on purpose, with the address in view, it is the playlist's own guide again.)
                if (!blank(v)) guide = v;
                else if (reveal || PlaylistStatus.plain(guide)) guide = "";
                break;
            default: break;
        }
        said = "";
    }

    @Override public SettingsScreen.Picker picker(String key) {
        return null;
    }

    @Override public void picked(String key, int index) {}

    /**
     * Save changes: a name alone is kept at once; a login is tried first, off the main thread, and kept only when it
     * works (the playlist then read again). When it doesn't, nothing has changed, and the family is asked.
     */
    private void save(String id) {
        Sources.Entry e = Sources.get(tv, id);
        if (e == null) return;
        Source src = typed(e);
        String page = EDIT + id;
        if (!src.usable()) {
            said = xtream ? "Type the server's address, the username and the password first." : "Type the playlist's address first.";
            s.refresh();
            return;
        }
        String named = name.trim();
        if (named.isEmpty()) {
            said = "Type a name for it first.";
            s.refresh();
            return;
        }
        if (same(src, e.source)) {
            if (named.equals(e.name)) {
                said = "Nothing has been changed.";
                s.refresh();
                return;
            }
            Sources.put(tv, id, named, e.source);
            Library.get(tv).listed();
            done(page, "Saved.");
            return;
        }
        checking = true;
        said = "";
        s.refresh();
        Library.get(tv).test(id, named, src, (n, error, end) -> {
            checking = false;
            if (error == null) {
                done(page, xtream ? "Saved. The login works." : "Saved. The address works.");
                return;
            }
            if (end == null) {
                // Nothing was tried (the playlists were being read just then): its own words.
                said = error;
                if (s.on(page)) s.refresh();
                return;
            }
            String[] words = PlaylistStatus.tried(end, System.currentTimeMillis());
            said = words[0] + ". " + words[1] + " Nothing has been changed.";
            if (!s.on(page)) return;
            s.refresh();
            s.ask(words[0], words[1] + " Nothing has been changed. Save it anyway?", "Save it anyway", "Keep it as it was", () -> {
                // They know how it stands: the refresh that follows doesn't tell them again.
                PlaylistStatus.known(tv, id, end, System.currentTimeMillis());
                Sources.put(tv, id, named, src);
                Library.get(tv).refresh(null);
                Catalog.get(tv).refresh(true);
                done(page, "Saved as typed.");
            });
        });
    }

    /** Saved: said, and back to the playlist's page (the fields read afresh the next time its edit page opens). */
    private void done(String page, String words) {
        editing = "";
        said = "";
        s.toast(words);
        if (s.on(page)) s.up();
        else s.refresh();
    }
}
