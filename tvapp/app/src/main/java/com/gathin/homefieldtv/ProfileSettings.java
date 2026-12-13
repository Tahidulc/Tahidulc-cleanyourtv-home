package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.prefs.Categories;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.prefs.Kids;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Profiles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings › Profiles (prefs.Profiles, prefs.Kids):
 *
 * <pre>
 *   profiles                       each profile (OK: its page) · Add profile · Ask who's watching at start · Switch profile
 *   profiles.add                   Name · Colour · Avatar · Kids profile · Add this profile
 *   profiles.p&lt;id&gt;                 Name · Colour · Avatar · Kids profile · What it can watch · Use this profile · Delete
 *   profiles.p&lt;id&gt;.allowed         the categories (by name, or the parents' own answer) · the channels allowed one by one
 *   kidsch:&lt;id&gt;|&lt;category&gt;        the whole category on or off · each of its channels on or off
 * </pre>
 *
 * A Kids profile needs the parents' PIN (Parental controls' own): one is chosen when there is none; making it an ordinary
 * profile again, or deleting it, asks for it.
 */
final class ProfileSettings implements SettingsScreen.Pages {
    static final String PAGE = "profiles", ADD = "profiles.add", CHANNELS = "kidsch:";
    /** A category's channels listed at most (a category of thousands is allowed whole instead). */
    private static final int CHANNELS_MAX = 400;

    private final TvActivity tv;
    private final SettingsScreen s;
    /** A profile to add, as it is being made: kept on this screen only. */
    private String addName = "";
    private int addColour = -1;
    private String addIcon = Profiles.LETTER;
    private boolean addKids;

    ProfileSettings(TvActivity tv, SettingsScreen s) {
        this.tv = tv;
        this.s = s;
    }

    /** Pure: whether a page is one of these. */
    static boolean ownsPage(String page) {
        return page.equals(PAGE) || page.startsWith(PAGE + ".") || page.startsWith(CHANNELS);
    }

    static boolean ownsField(String field) {
        return field.startsWith("pf:");
    }

    @Override public boolean owns(String page) {
        return ownsPage(page);
    }

    /** Pure: the profile a page (or a setting's key) is for: "profiles.p3", "profiles.p3.allowed", "kidsch:3|Kids". */
    static int idOf(String page) {
        String p = page.startsWith(CHANNELS) ? page.substring(CHANNELS.length()) : page.startsWith(PAGE + ".p") ? page.substring(PAGE.length() + 2) : page;
        int end = 0;
        while (end < p.length() && Character.isDigit(p.charAt(end))) end++;
        if (end == 0) {
            int c = p.lastIndexOf(':');
            return c >= 0 ? idOf("profiles.p" + p.substring(c + 1)) : -1;
        }
        try {
            return Integer.parseInt(p.substring(0, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Pure: a category's channels page's category ("kidsch:3|Kids & Family" → "Kids & Family"). */
    static String groupOf(String page) {
        int bar = page.indexOf('|');
        return bar < 0 ? "" : page.substring(bar + 1);
    }

    static String profilePage(int id) {
        return PAGE + ".p" + id;
    }

    /** The page a setting's choices are under (SettingsScreen.chain). */
    static String pageOfKey(String key) {
        if (key.startsWith("pr.add")) return ADD;
        return profilePage(idOf(key));
    }

    @Override public String title(String page) {
        if (page.equals(PAGE)) return "Profiles";
        if (page.equals(ADD)) return "Add profile";
        if (page.startsWith(CHANNELS)) return Categories.label(tv, groupOf(page));
        Profiles.Profile p = Profiles.get(tv, idOf(page));
        if (p == null) return "Profile";
        return page.endsWith(".allowed") ? "What " + p.name + " can watch" : p.name;
    }

    @Override public List<RowList.Row> rows(String page) {
        List<RowList.Row> out = new ArrayList<>();
        if (page.equals(PAGE)) list(out);
        else if (page.equals(ADD)) adding(out);
        else if (page.startsWith(CHANNELS)) channels(out, idOf(page), groupOf(page));
        else if (page.endsWith(".allowed")) allowed(out, idOf(page));
        else one(out, idOf(page));
        return out;
    }

    // ---- the pages ----------------------------------------------------------------------------------------------------

    private void list(List<RowList.Row> out) {
        int in = Profiles.activeId(tv);
        List<Profiles.Profile> all = Profiles.all(tv);
        for (Profiles.Profile p : all) out.add(MoreSettings.page(profilePage(p.id), p.name, about(p, in)));
        if (all.size() < Profiles.MAX) out.add(RowList.Row.item("page:" + ADD, "Add profile", ""));
        out.add(RowList.Row.item("do:pr.switch", "Switch profile", Profiles.active(tv).name));
        out.add(MoreSettings.tog("pr.ask", "Ask who's watching at start", "", Profiles.asks(tv)));
        out.add(RowList.Row.note(all.size() > 1
                ? "Each profile keeps its own favourites, recent channels, History and Continue watching. Playlists, the "
                        + "player and the scoreboard are the same for everyone."
                : "Add a profile for each person: their own favourites, recent channels and Continue watching. Up to "
                        + Profiles.MAX + "."));
    }

    /** Pure: a profile's line in the list: In use, Kids. */
    static String about(Profiles.Profile p, int inUse) {
        String a = p.id == inUse ? "In use" : "";
        if (p.kids) a = a.isEmpty() ? "Kids" : a + "  ·  Kids";
        return a;
    }

    private void adding(List<RowList.Row> out) {
        int colour = addColour >= 0 ? addColour : Profiles.all(tv).size();
        out.add(RowList.Row.item("f:pf:addname", "Name", addName.isEmpty() ? "Type a name" : addName));
        out.add(MoreSettings.pick("pr.addcolour", "Colour", Profiles.COLOUR_NAMES[Math.floorMod(colour, Profiles.COLOURS.length)]));
        out.add(MoreSettings.pick("pr.addicon", "Avatar", iconName(addIcon)));
        out.add(MoreSettings.tog("pr.addkids", "Kids profile", "Only children's channels, films and series", addKids));
        RowList.Row add = RowList.Row.item("do:pr.add", "Add this profile", "");
        add.enabled = !addName.trim().isEmpty() && Profiles.all(tv).size() < Profiles.MAX;
        out.add(add);
        out.add(RowList.Row.note(addKids ? "A Kids profile opens Kids Home, with only what you allow. Leaving it, or opening "
                + "Settings from it, asks for the parents' PIN." : "A new profile starts with no favourites or history of its own."));
    }

    private void one(List<RowList.Row> out, int id) {
        Profiles.Profile p = Profiles.get(tv, id);
        if (p == null) return;
        out.add(RowList.Row.item("f:pf:name:" + id, "Name", p.name));
        out.add(MoreSettings.pick("pr.colour:" + id, "Colour", Profiles.COLOUR_NAMES[p.colour]));
        out.add(MoreSettings.pick("pr.icon:" + id, "Avatar", iconName(p.icon)));
        if (id != Profiles.DEFAULT) {
            out.add(MoreSettings.tog("pr.kids:" + id, "Kids profile", "Only children's channels, films and series", p.kids));
            if (p.kids) out.add(MoreSettings.page(profilePage(id) + ".allowed", "What it can watch", ""));
        }
        if (id != Profiles.activeId(tv)) out.add(RowList.Row.item("do:pr.use:" + id, "Use this profile", ""));
        if (id != Profiles.DEFAULT) out.add(RowList.Row.item("do:pr.delete:" + id, "Delete profile", ""));
        else out.add(RowList.Row.note("The first profile holds what Homefield TV kept before there were profiles. It can't be deleted."));
    }

    /** A Kids profile's categories (approved by name unless taken away; any other allowed by the parents) and channels. */
    private void allowed(List<RowList.Row> out, int id) {
        Kids.Rules r = Kids.rulesOf(tv, id);
        Library lib = Library.get(tv);
        List<String> every = Categories.every(tv, lib.groups());
        out.add(RowList.Row.header("Categories"));
        for (String g : every) {
            String v = r.group(g) ? (Kids.kidsName(g) ? "Allowed" : "Allowed by you") : r.groupTakenAway(g) ? "Taken away" : "";
            out.add(RowList.Row.item("page:" + CHANNELS + id + "|" + g, Categories.label(tv, g), v));
        }
        if (every.isEmpty()) out.add(RowList.Row.note("No channels yet: add a playlist in Settings › Playlists."));
        Set<String> keys = Kids.allowedChannels(tv, id);
        if (!keys.isEmpty()) out.add(RowList.Row.header("Channels allowed one by one"));
        Set<String> seen = new HashSet<>();
        for (String k : keys) {
            Channel c = lib.byKey(k);
            if (c == null || !seen.add(c.key)) continue;
            out.add(RowList.Row.toggle("kc:" + id + "|" + c.key, ChannelEdits.name(c), Categories.label(tv, c.group), true));
        }
        out.add(RowList.Row.note("Categories with kids, children, cartoons, junior or family in their names are allowed as "
                + "they come. Films and series show when their category is allowed, or their genre is family or kids."));
    }

    private void channels(List<RowList.Row> out, int id, String group) {
        Kids.Rules r = Kids.rulesOf(tv, id);
        out.add(RowList.Row.toggle("kg:" + id + "|" + group, "The whole category", "", r.group(group)));
        List<Channel> in = inGroup(Library.get(tv).every(), group, CHANNELS_MAX);
        if (!in.isEmpty()) out.add(RowList.Row.header("Channels"));
        for (Channel c : in) out.add(RowList.Row.toggle("kc:" + id + "|" + c.key, ChannelEdits.name(c), "", r.channel(c)));
        out.add(RowList.Row.note("A channel on here can be watched from the Kids profile, whatever its category."));
    }

    /** Pure: a category's channels, one line per channel (its quality versions are one), at most max. */
    static List<Channel> inGroup(List<Channel> every, String group, int max) {
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Channel c : every) {
            if (out.size() >= max) break;
            if (!group.equals(c.group)) continue;
            Channel first = c.versions != null && c.versions.all.length > 0 ? c.versions.all[0] : c;
            if (!seen.add(first.key)) continue;
            out.add(c);
        }
        return out;
    }

    private static String iconName(String icon) {
        for (int i = 0; i < Profiles.ICONS.length; i++) if (Profiles.ICONS[i].equals(icon)) return Profiles.ICON_NAMES[i];
        return Profiles.ICON_NAMES[0];
    }

    private static int iconIndex(String icon) {
        for (int i = 0; i < Profiles.ICONS.length; i++) if (Profiles.ICONS[i].equals(icon)) return i;
        return 0;
    }

    // ---- OK on a row ------------------------------------------------------------------------------------------------

    @Override public void chosen(String page, RowList.Row row) {
        String t = row.tag instanceof String ? (String) row.tag : "";
        if (!row.enabled) return;
        if (t.startsWith("page:")) {
            s.open(t.substring(5));
        } else if (t.startsWith("pick:")) {
            s.open(SettingsScreen.PICK + t.substring(5));
        } else if (t.startsWith("f:")) {
            String f = t.substring(2);
            s.type(f, row.title, value(f), false);
        } else if (t.startsWith("tog:")) {
            toggle(t.substring(4));
        } else if (t.startsWith("kg:")) {
            int bar = t.indexOf('|');
            int id = idOf("profiles.p" + t.substring(3, bar));
            String g = t.substring(bar + 1);
            Kids.setGroup(tv, id, g, !Kids.rulesOf(tv, id).group(g));
            s.refresh();
        } else if (t.startsWith("kc:")) {
            int bar = t.indexOf('|');
            int id = idOf("profiles.p" + t.substring(3, bar));
            Channel c = Library.get(tv).byKey(t.substring(bar + 1));
            if (c != null) Kids.setChannel(tv, id, c, !Kids.rulesOf(tv, id).channel(c));
            s.refresh();
        } else if (t.equals("do:pr.switch")) {
            ProfileFlow.choose(tv);
        } else if (t.equals("do:pr.add")) {
            add();
        } else if (t.startsWith("do:pr.use:")) {
            Profiles.Profile p = Profiles.get(tv, idOf(t));
            if (p != null) ProfileFlow.switchTo(tv, p, false);
        } else if (t.startsWith("do:pr.delete:")) {
            delete(idOf(t));
        }
    }

    private void toggle(String key) {
        if (key.equals("pr.ask")) {
            Profiles.setAsks(tv, !Profiles.asks(tv));
        } else if (key.equals("pr.addkids")) {
            if (!addKids && !Parental.hasPin(tv)) {
                withPin(() -> {
                    addKids = true;
                    s.refresh();
                });
                return;
            }
            addKids = !addKids;
        } else if (key.startsWith("pr.kids:")) {
            Profiles.Profile p = Profiles.get(tv, idOf(key));
            if (p == null) return;
            if (p.kids) {
                // An ordinary profile again: the parents' PIN first.
                PinScreen.parent(tv, "To make " + p.name + " an ordinary profile", () -> setKids(p, false));
            } else if (!Parental.hasPin(tv)) {
                withPin(() -> setKids(p, true));
            } else {
                setKids(p, true);
            }
            return;
        }
        s.refresh();
    }

    /** A Kids profile needs the parents' PIN: one chosen first (Parental controls' own), then go. */
    private void withPin(Runnable go) {
        PinScreen.choose(tv, "Choose the parents' PIN", pin -> {
            Parental.setPin(tv, pin);
            s.toast("The parents' PIN is set: it also turns Parental controls on");
            go.run();
        });
    }

    private void setKids(Profiles.Profile p, boolean kids) {
        Profiles.edit(tv, p.id, p.name, p.colour, p.icon, kids);
        if (p.id == Profiles.activeId(tv)) {
            // The profile in use: Kids Home, or out of it, at once.
            if (kids) {
                tv.enterKids();
                return;
            }
            tv.leaveKids();
        }
        s.refresh();
    }

    private void add() {
        if (addName.trim().isEmpty()) return;
        int colour = addColour >= 0 ? addColour : Profiles.all(tv).size();
        Profiles.Profile made = Profiles.add(tv, addName.trim(), colour, addIcon, addKids);
        if (made == null) {
            s.toast("There are " + Profiles.MAX + " profiles already");
            return;
        }
        addName = "";
        addColour = -1;
        addIcon = Profiles.LETTER;
        addKids = false;
        s.up();
        s.refresh();
        s.toast(made.name + " added");
    }

    private void delete(int id) {
        Profiles.Profile p = Profiles.get(tv, id);
        if (p == null || id == Profiles.DEFAULT) return;
        Runnable gone = () -> {
            boolean wasInUse = Profiles.activeId(tv) == id, wasKids = Profiles.kids(tv);
            Profiles.delete(tv, id);
            com.gathin.homefieldtv.sync.TvSync.changed();
            if (wasInUse && wasKids) {
                tv.leaveKids();
                tv.home();
                return;
            }
            s.up();
            s.refresh();
            s.toast(p.name + " deleted");
        };
        Runnable ask = () -> s.ask("Delete " + p.name + "?", "Their favourites, recent channels, History and Continue watching "
                + "go with them.", "Delete", "Keep", gone);
        if (p.kids) PinScreen.parent(tv, "To delete " + p.name, ask);
        else ask.run();
    }

    // ---- choices ------------------------------------------------------------------------------------------------------

    @Override public SettingsScreen.Picker picker(String key) {
        if (key.equals("pr.addcolour")) {
            int colour = addColour >= 0 ? addColour : Profiles.all(tv).size();
            return new SettingsScreen.Picker("Colour", Profiles.COLOUR_NAMES, Math.floorMod(colour, Profiles.COLOURS.length), "");
        }
        if (key.equals("pr.addicon")) return new SettingsScreen.Picker("Avatar", Profiles.ICON_NAMES, iconIndex(addIcon), "");
        if (key.startsWith("pr.colour:") || key.startsWith("pr.icon:")) {
            Profiles.Profile p = Profiles.get(tv, idOf(key));
            if (p == null) return null;
            return key.startsWith("pr.colour:") ? new SettingsScreen.Picker("Colour", Profiles.COLOUR_NAMES, p.colour, "")
                    : new SettingsScreen.Picker("Avatar", Profiles.ICON_NAMES, iconIndex(p.icon), "The first letter of the name, or a picture.");
        }
        return null;
    }

    @Override public void picked(String key, int i) {
        if (key.equals("pr.addcolour")) {
            if (i >= 0 && i < Profiles.COLOURS.length) addColour = i;
            return;
        }
        if (key.equals("pr.addicon")) {
            if (i >= 0 && i < Profiles.ICONS.length) addIcon = Profiles.ICONS[i];
            return;
        }
        Profiles.Profile p = Profiles.get(tv, idOf(key));
        if (p == null) return;
        if (key.startsWith("pr.colour:") && i >= 0 && i < Profiles.COLOURS.length) Profiles.edit(tv, p.id, p.name, i, p.icon, p.kids);
        if (key.startsWith("pr.icon:") && i >= 0 && i < Profiles.ICONS.length) Profiles.edit(tv, p.id, p.name, p.colour, Profiles.ICONS[i], p.kids);
    }

    // ---- typed in -----------------------------------------------------------------------------------------------------

    @Override public String value(String field) {
        if (field.equals("pf:addname")) return addName;
        if (field.startsWith("pf:name:")) {
            Profiles.Profile p = Profiles.get(tv, idOf(field));
            return p == null ? "" : p.name;
        }
        return "";
    }

    @Override public void typed(String field, String text) {
        String v = text == null ? "" : text.trim();
        if (v.length() > 20) v = v.substring(0, 20);
        if (field.equals("pf:addname")) {
            addName = v;
            return;
        }
        if (field.startsWith("pf:name:") && !v.isEmpty()) {
            Profiles.Profile p = Profiles.get(tv, idOf(field));
            if (p != null) Profiles.edit(tv, p.id, v, p.colour, p.icon, p.kids);
        }
    }
}
