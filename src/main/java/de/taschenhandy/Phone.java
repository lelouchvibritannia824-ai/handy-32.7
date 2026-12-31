package de.taschenhandy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.world.level.Level;

import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Apps und Layout. Kleines und grosses Handy zeigen genau dasselbe. */
public final class Phone {
    public enum View { HOME, CONTACTS, CHATS, CHAT, PLACE, GALLERY, PHOTO, LINK, SETTINGS, SEND, MUSIC, CALC, PICK, TIKTOK, YOUTUBE, INSTA, NEWGROUP, NEWPOST, POST, NOTES, STATS, LEAVE, KNOWLEDGE, GAMES }

    public record Hit(int x, int y, int w, int h, Runnable action) {}
    private record Row(String label, int color, Runnable action) {}

    public static final int W = 100, H = 176;
    private static final int GRAY = 0xFF334155, GREEN = 0xFF16A34A, RED = 0xFFDC2626, BLUE = 0xFF2563EB, SPOTIFY = 0xFF1DB954;
    private static final String[] APPS_DE = {"Kontakte", "Chats", "Kamera", "Galerie", "Konto", "Einstellungen", "Musik", "Rechner", "TikTok", "YouTube", "Craftgram", "Notizen", "Statistik", "Knowledge", "Games"};
    private static final String[] APPS_EN = {"Contacts", "Chats", "Camera", "Gallery", "Account", "Settings", "Music", "Calculator", "TikTok", "YouTube", "Craftgram", "Notes", "Statistics", "Knowledge", "Games"};
    static final int[] APP_COLORS = {0xFF2563EB, 0xFF16A34A, 0xFF52525B, 0xFFD97706, 0xFF4F46E5, 0xFF64748B, 0xFF1DB954, 0xFFF97316, 0xFF000000, 0xFFFF0000, 0xFFC13584, 0xFF92400E, 0xFF0EA5E9, 0xFF7C3AED, 0xFF0B7A55};

    /** Eingaben im grossen Handy, gezeichnet direkt auf dem Bildschirm. */
    public static String first_ = "", second = "";
    public static int focus;

    public static View view = View.HOME;
    public static int selected;
    private static int followed = -1; // letzte Auswahl, der die Musikliste gefolgt ist

    /** Mausrad im grossen Handy: die Liste selbst verschieben. false = keine Liste offen. */
    public static boolean scrollList(int step) {
        if (Net.call != null) return false;
        if (view == View.POST || view == View.STATS) scrolled += step;
        else if (view == View.KNOWLEDGE && Knowledge.reading()) Knowledge.scroll(step);
        else if (view == View.MUSIC) first += step; // Grenzen setzt music()
        else return false;
        return true;
    }
    private static int first;
    private static int scrolled; // Kommentare und Statistik
    static boolean searching, searched; // TikTok-Suche
    private static String shareLink;
    private static String peer = "";
    private static final java.util.Set<String> members = new java.util.HashSet<>(); // fuer die neue Gruppe
    private static Path photo;
    private static View photoBack = View.GALLERY;
    private static int nav;
    private static final List<Hit> PICS = new ArrayList<>();
    private static final String WEB = "https://lelouchvibritannia824-ai.github.io/handy-/";
    private static final List<Hit> HITS = new ArrayList<>();

    private Phone() {}

    public static List<Hit> hits() { return HITS; }
    public static boolean typing() { return view == View.CHAT || view == View.LINK || view == View.CONTACTS || view == View.SETTINGS || view == View.NEWGROUP || view == View.NEWPOST || view == View.POST || view == View.INSTA || view == View.NOTES; }

    private static Net.Contact removing;
    private static boolean deleting;

    public static void open(View next) {
        removing = null;
        deleting = false;
        view = next;
        shareLink = null;
        scrolled = 0;
        searching = false;
        if (next == View.MUSIC) Music.refresh();
        if (next == View.INSTA) Craft.refresh();
        if (next == View.KNOWLEDGE) Knowledge.reset();
        if (next == View.GAMES) Games.reset();
        followed = -1;
        selected = 0;
        first = 0;
        first_ = next == View.LINK ? Net.url() : "";
        second = "";
        focus = 0;
        Net.note = "";
    }

    public static void scroll(int step) {
        if ((view == View.POST || view == View.STATS) && Net.call == null) {
            scrolled += step;
            return;
        }
        if (view == View.KNOWLEDGE && Knowledge.reading() && Net.call == null) {
            Knowledge.scroll(step);
            return;
        }
        if (view == View.INSTA && Net.call == null) { // Feed: Beitrag fuer Beitrag
            Craft.move(first_, step);
            return;
        }
        if ((view == View.TIKTOK || view == View.YOUTUBE) && Net.call == null) TikTok.current().scroll(step);
        else selected = Math.max(0, Math.min(nav - 1, selected + step));
    }

    public static void click() {
        if (selected >= 0 && selected < HITS.size()) HITS.get(selected).action().run();
    }

    public static void submit() {
        if (view == View.TIKTOK && searching) {
            if (!first_.isBlank()) {
                TikTok.TT.open("https://www.tiktok.com/tag/" + java.net.URLEncoder.encode(
                        first_.replaceAll("[^\\p{L}\\p{N}_]", ""), java.nio.charset.StandardCharsets.UTF_8));
                searched = true;
            }
            searching = false;
            return;
        }
        if (view == View.CHAT && !first_.isBlank()) Net.send(peer, first_.trim());
        if (view == View.CONTACTS) addFriend();
        if (view == View.SETTINGS) saveSkin();
        if (view == View.NEWGROUP) createGroup();
        if (view == View.NEWPOST && !first_.isBlank()) {
            Craft.publish(photo, first_.trim());
            open(View.INSTA);
        }
        if (view == View.POST && !first_.isBlank() && Craft.current() != null) {
            Craft.comment(Craft.current(), first_.trim());
            first_ = "";
        }
        if (view == View.LINK && !first_.isBlank() && !second.isBlank()) Net.link(first_, second);
    }

    private static void addFriend() {
        if (first_.isBlank()) return;
        Net.addFriend(first_);
        first_ = "";
        if (Minecraft.getInstance().gui.screen() instanceof PhoneScreen s) s.clear();
    }

    private static void saveSkin() {
        if (first_.isBlank()) return;
        Net.setSkin(first_.trim());
        first_ = "";
        if (Minecraft.getInstance().gui.screen() instanceof PhoneScreen s) s.clear();
    }

    private static void createGroup() {
        if (first_.isBlank() || members.isEmpty()) {
            Net.note = L.t("Name und Mitglieder?", "Name and members?");
            return;
        }
        Groups.create(first_.trim(), members);
        open(View.CHATS);
    }

    /** Eingabefeld antippen: grosses Handy oeffnen und Feld aktivieren. */
    private static void focusField(int n) {
        Minecraft mc = Minecraft.getInstance();
        if (Handy.mode == Handy.Mode.SMALL) Handy.openBig(mc);
        if (mc.gui.screen() instanceof PhoneScreen s) s.focus(n);
    }

    private static Row field(int n, String value, String hint) {
        var font = Minecraft.getInstance().font;
        String text = focus == n ? value + "_" : value.isEmpty() ? hint : value;
        while (font.width(text) > W - 14) text = text.substring(1); // Ende zeigen
        return new Row(text, 0xFF020617, () -> focusField(n));
    }

    private static void share(String to) {
        String link = shareLink;
        peer = to;
        open(View.CHAT);
        if (link != null) Net.send(to, link);
        else if (Video.is(photo)) Share.video(to, photo);
        else {
            if (Groups.is(to)) Groups.sendImage(to, photo);
            else Net.sendImage(to, photo);
            Net.note = L.t("Foto wird gesendet", "Sending photo");
        }
    }

    private static void sendLocation(String to) {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player.blockPosition();
        var dim = mc.level.dimension();
        String world = dim == Level.NETHER ? "Nether" : dim == Level.END ? "End" : L.t("Oberwelt", "Overworld");
        Net.send(to, L.t("Ich bin bei ", "I am at ") + p.getX() + " " + p.getY() + " " + p.getZ() + " (" + world + ")");
        open(View.CHAT);
        Net.note = L.t("Standort geteilt", "Location shared");
    }

    private static void openCall(String url) {
        if (url.startsWith("https://discord.com/channels/")) {
            Minecraft mc = Minecraft.getInstance();
            ConfirmLinkScreen.confirmLinkNow(mc.gui.screen(), java.net.URI.create(url));
        }
    }

    private static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        switch (view) {
            case PLACE -> { // Bestaetigung, bevor der Standort geteilt wird
                rows.add(new Row(L.t("Ja, teilen", "Yes, share"), GREEN, () -> sendLocation(peer)));
                rows.add(new Row(L.t("Abbrechen", "Cancel"), RED, () -> open(View.CHAT)));
            }
            case NEWGROUP -> {
                rows.add(field(1, first_, L.t("Gruppenname...", "Group name...")));
                for (Net.Contact c : Net.contacts)
                    rows.add(new Row((members.contains(c.id()) ? "[x] " : "[ ] ") + c.name(), GRAY, () -> {
                        if (!members.remove(c.id())) members.add(c.id());
                    }));
                rows.add(new Row(L.t("Erstellen", "Create"), GREEN, Phone::createGroup));
            }
            case CONTACTS, CHATS, SEND -> {
                if (view == View.CHATS) {
                    rows.add(new Row(L.t("+ Neue Gruppe", "+ New group"), GREEN, () -> { members.clear(); open(View.NEWGROUP); }));
                    for (Groups.Group g : Groups.list)
                        rows.add(new Row((Groups.unread.contains(g.id()) ? "* " : "") + "# " + g.name(), BLUE,
                                () -> { peer = g.id(); open(View.CHAT); }));
                }
                if (view == View.CONTACTS && removing != null) {
                    rows.add(new Row(removing.name() + L.t(" loeschen?", " - delete?"), GRAY, () -> {}));
                    rows.add(new Row(L.t("Ja, loeschen", "Yes, delete"), RED, () -> {
                        Net.removeFriend(removing.id());
                        removing = null;
                        deleting = false;
                    }));
                    rows.add(new Row(L.t("Abbrechen", "Cancel"), GREEN, () -> removing = null));
                    break;
                }
                if (view == View.CONTACTS && deleting) {
                    rows.add(new Row(L.t("Fertig", "Done"), GREEN, () -> deleting = false));
                    for (Net.Contact c : Net.contacts) rows.add(new Row("x " + c.name(), RED, () -> removing = c));
                    break;
                }
                if (view == View.CONTACTS) {
                    rows.add(field(1, first_, L.t("Name zum Adden...", "Name to add...")));
                    rows.add(new Row(L.t("Adden", "Add"), GREEN, Phone::addFriend));
                    for (String n : Net.asks)
                        rows.add(new Row("+ " + n, BLUE, () -> Net.addFriend(n)));
                }
                if (view == View.SEND)
                    for (Groups.Group g : Groups.list)
                        rows.add(new Row("# " + g.name(), BLUE, () -> share(g.id())));
                for (Net.Contact c : Net.contacts) {
                    if (view == View.CHATS && Net.history(c.id()).isEmpty()) continue;
                    String label = (Net.unread(c.id()) ? "* " : "") + c.name();
                    rows.add(new Row(label, GRAY, () -> {
                        if (view == View.SEND) share(c.id());
                        else { peer = c.id(); open(View.CHAT); }
                    }));
                }
                if (view == View.CONTACTS && !Net.contacts.isEmpty())
                    rows.add(new Row(L.t("Kontakt loeschen", "Delete contact"), RED, () -> deleting = true));
            }
            case CHAT -> {
                rows.add(field(1, first_, L.t("Nachricht...", "Message...")));
                if (!Groups.is(peer)) rows.add(new Row("#call", BLUE, () -> Net.startCall(peer)));
                rows.add(new Row("#photo", 0xFFD97706, () -> open(View.PICK)));
                rows.add(new Row("#place", 0xFFE11D48, () -> open(View.PLACE)));
                if (Groups.is(peer)) rows.add(new Row("#leave", 0xFF52525B, () -> open(View.LEAVE)));
            }
            case LEAVE -> {
                rows.add(new Row(L.t("Ja, loeschen", "Yes, delete"), RED, () -> {
                    Groups.leave(peer);
                    open(View.CHATS);
                }));
                rows.add(new Row(L.t("Abbrechen", "Cancel"), GRAY, () -> open(View.CHAT)));
            }
            case PICK -> {
                for (Path p : Photos.list()) rows.add(new Row("", GRAY, () -> {
                    if (Video.is(p)) {
                        open(View.CHAT);
                        Share.video(peer, p);
                        return;
                    }
                    if (Groups.is(peer)) Groups.sendImage(peer, p);
                    else Net.sendImage(peer, p);
                    open(View.CHAT);
                    Net.note = L.t("Foto wird gesendet", "Sending photo");
                }));
            }
            case GALLERY -> {
                for (Path p : Photos.list()) rows.add(new Row("", GRAY, () -> { photo = p; photoBack = View.GALLERY; open(View.PHOTO); }));
            }
            case MUSIC -> {
                rows.add(new Row(L.t("+ MP3 hinzufuegen", "+ Add MP3"), SPOTIFY, Music::choose));
                for (Path p : Music.files())
                    rows.add(new Row(p.getFileName().toString(), BLUE, () -> Music.mp3(p)));
                for (String n : Music.DISCS)
                    rows.add(new Row(n, GRAY, () -> Music.disc(n)));
                rows.add(new Row("#stop", SPOTIFY, Music::stop));
            }
            case PHOTO -> {
                if (!Video.is(photo)) {
                    rows.add(new Row(L.t("Senden", "Send"), GREEN, () -> open(View.SEND)));
                    rows.add(new Row(L.t("Kopieren", "Copy"), BLUE, () -> Clip.copy(photo)));
                    rows.add(new Row(L.t("Auf Craftgram", "Post on Craftgram"), 0xFFC13584, () -> open(View.NEWPOST)));
                }
                else {
                    rows.add(new Row(L.t("Teilen", "Share"), 0xFF0D9488, () -> open(Net.linked() ? View.SEND : View.LINK)));
                    rows.add(new Row(L.t("Als GIF laden", "Save as GIF"), GREEN, () -> Video.export(photo, true)));
                    rows.add(new Row(L.t("Als Video laden", "Save as video"), BLUE, () -> Video.export(photo, false)));
                }
                boolean sure = photo.equals(confirm);
                rows.add(new Row(sure ? L.t("Wirklich? Ja", "Sure? Yes") : L.t("Loeschen", "Delete"), RED, () -> {
                    if (!sure) { confirm = photo; return; }
                    confirm = null;
                    Photos.delete(photo);
                    open(View.GALLERY);
                }));
            }
            case LINK -> {
                if (Net.linked()) rows.add(new Row(L.t("Trennen", "Disconnect"), RED, Net::unlink));
                else {
                    rows.add(field(1, first_, L.t("E-Mail...", "Email...")));
                    rows.add(field(2, "*".repeat(second.length()), L.t("Passwort...", "Password...")));
                    rows.add(new Row(L.t("Verbinden", "Connect"), GREEN, Phone::submit));
                }
            }
            default -> {}
        }
        return rows;
    }

    static String fit(String s, int max) {
        var font = Minecraft.getInstance().font;
        return font.width(s) <= max ? s : font.plainSubstrByWidth(s, max - 6) + "..";
    }

    static void center(Canvas c, String s, int y, int color) {
        s = fit(s, W - 8);
        c.text(s, (W - Minecraft.getInstance().font.width(s)) / 2, y, color);
    }

    private static Row section(String title) { return new Row(title, 0, () -> {}); }

    private static void card(Canvas c, int x, int y, int w, int h, int color) {
        c.rect(x + 2, y, w - 4, 1, color);
        c.rect(x + 1, y + 1, w - 2, 1, color);
        c.rect(x, y + 2, w, h - 4, color);
        c.rect(x + 1, y + h - 2, w - 2, 1, color);
        c.rect(x + 2, y + h - 1, w - 4, 1, color);
    }

    /** Text auf die Breite umbrechen, moeglichst an Leerzeichen. */
    static List<String> wrap(String text, int width) {
        var font = Minecraft.getInstance().font;
        List<String> lines = new ArrayList<>();
        String rest = text.replace('\n', ' ').strip();
        while (!rest.isEmpty()) {
            String part = font.plainSubstrByWidth(rest, width);
            if (part.isEmpty()) break;
            int space = part.lastIndexOf(' ');
            if (part.length() < rest.length() && space > 0) part = part.substring(0, space);
            lines.add(part);
            rest = rest.substring(part.length()).stripLeading();
        }
        return lines;
    }

    private static void craftgram(Canvas c) {
        int white = 0xFFFFFFFF, grey = 0xFFA1A1AA;
        c.rect(0, 14, W, H - 14, 0xFF000000);
        var p = Craft.current();
        if (view == View.INSTA) p = Craft.filtered(first_);
        var post = p;
        if (view == View.NEWPOST) {
            center(c, L.t("Neuer Beitrag", "New post"), 18, white);
            picture(c, photo, 4, 30, 92, 70);
            input(c, field(1, first_, L.t("Titel...", "Title...")), 106);
            key(c, L.t("Posten", "Share"), 4, 124, 92, 14, 0xFF0095F6, Phone::submit);
        } else if (p == null && view == View.INSTA && !first_.isBlank()) {
            searchBar(c);
            center(c, L.t("Kein Treffer", "No match"), 80, grey);
        } else if (p == null) {
            searchBar(c);
            center(c, Net.linked() ? L.t("Noch nichts da", "Nothing yet") : L.t("Bitte anmelden", "Please sign in"), 80, grey);
            key(c, L.t("+ Foto posten", "+ Post photo"), 4, 150, 92, 14, 0xFFC13584, () -> open(View.GALLERY));
        } else if (view == View.POST) {
            List<String> lines = new ArrayList<>(wrap(p.title(), W - 8));
            int heading = lines.size();
            for (String[] m : p.comments()) lines.addAll(wrap(Craft.nameOf(m[0]) + ": " + m[1], W - 8));
            int visible = 11;
            scrolled = Math.max(0, Math.min(scrolled, lines.size() - visible));
            for (int i = scrolled; i < Math.min(lines.size(), scrolled + visible); i++)
                c.text(lines.get(i), 4, 29 + (i - scrolled) * 10, i < heading ? white : grey);
            if (scrolled > 0) key(c, "\u25B2", W - 14, 15, 11, 11, 0xFF262626, () -> scrolled--);
            if (scrolled + visible < lines.size()) key(c, "\u25BC", W - 27, 15, 11, 11, 0xFF262626, () -> scrolled++);
            input(c, field(1, first_, L.t("Kommentar...", "Comment...")), 150);
        } else {
            searchBar(c);
            card(c, 3, 32, 11, 11, 0xFFC13584);
            var face = Skins.face(p.name());
            if (face != null) c.image(face, 4, 33, 9, 9);
            boolean unknown = Craft.stranger(p.author()) && !p.name().equals("?");
            c.text(fit(p.name(), unknown ? W - 58 : W - 34), 17, 34, white);
            if (unknown) key(c, "Add", 59, 32, 23, 11, GREEN, () -> Net.addFriend(post.name()));
            key(c, "+", 84, 32, 12, 11, 0xFF7C3AED, () -> open(View.GALLERY));
            picture(c, Craft.image(p), 0, 45, W, 56);
            key(c, "\u2665 " + p.likes(), 3, 103, 30, 13, p.liked() ? 0xFFE11D48 : 0xFF9F1239, () -> Craft.like(post));
            key(c, "\u270E " + p.comments().size(), 35, 103, 30, 13, 0xFF2563EB, () -> { Craft.show(post); open(View.POST); });
            key(c, "\u25B2", 68, 103, 12, 13, 0xFFEA580C, () -> scroll(-1));
            key(c, "\u25BC", 82, 103, 15, 13, 0xFFEA580C, () -> scroll(1));
            List<String> title = wrap(p.title(), W - 8);
            int ty = 120;
            for (int i = 0; i < Math.min(2, title.size()); i++, ty += 9) c.text(title.get(i), 4, ty, 0xFFFDE047);
            List<String> said = new ArrayList<>();
            for (String[] m : p.comments()) said.addAll(wrap(Craft.nameOf(m[0]) + ": " + m[1], W - 8));
            int room = (172 - ty - 1) / 9;
            for (int i = Math.max(0, said.size() - room); i < said.size(); i++, ty += 9) c.text(said.get(i), 4, ty + 1, grey);
            PICS.add(new Hit(0, 119, W, 52, () -> { Craft.show(post); open(View.POST); })); // antippen: alles lesen
        }
        if (!Net.note.isEmpty()) c.text(fit(Net.note, W - 6), 3, H - 10, 0xFFFDE047);
        nav = HITS.size();
        backArrow(c);
    }

    private static void searchBar(Canvas c) {
        int[] colors = {0xFF7C3AED, 0xFF9333EA, 0xFFC026D3, 0xFFDB2777, 0xFFE11D48, 0xFFEA580C, 0xFFF59E0B};
        for (int i = 0; i < colors.length; i++) c.rect(i * 15, 14, Math.min(15, W - i * 15), 16, colors[i]);
        input(c, field(1, first_, L.t("Kontakt suchen...", "Search contact...")), 15);
    }

    private static void input(Canvas c, Row row, int y) {
        card(c, 4, y, W - 8, 14, 0xFF262626);
        c.text(row.label(), 7, y + 3, 0xFFFFFFFF);
        HITS.add(new Hit(4, y, W - 8, 14, row.action()));
    }

    private static void button(Canvas c, Row row, int x, int y, int w) {
        if (row.color() == 0 && row.label().startsWith("Publisher")) { // klein, bleibt im Handy
            int px = x + (w - Minecraft.getInstance().font.width(row.label()) * 3 / 4) / 2;
            c.small(row.label(), px, y + 4, HITS.size() == selected ? 0xFFFFFFFF : 0xFF60A5FA);
            HITS.add(new Hit(x, y, w, 13, row.action()));
            return;
        }
        if (row.color() == 0) { // Abteilungs-Ueberschrift
            c.text(row.label(), x + 2, y + 4, HITS.size() == selected ? 0xFFFFFFFF : 0xFF60A5FA);
            HITS.add(new Hit(x, y, w, 13, row.action()));
            return;
        }
        if (HITS.size() == selected) frame(c, x, y, w, 13);
        boolean list = row.color() == GRAY && w > 60;
        card(c, x, y, w, 13, list ? 0xFF1E293B : row.color());
        if (list) c.text(">", x + w - 7, y + 3, 0xFF64748B);
        int white = 0xFFFFFFFF, m = x + w / 2;
        boolean person = (view == View.CONTACTS || view == View.CHATS || view == View.SEND)
                && row.color() == GRAY && Net.call == null;
        switch (row.label()) {
            case "#photo" -> { // Bild
                c.rect(m - 6, y + 2, 12, 9, white);
                c.rect(m - 4, y + 7, 8, 3, row.color());
                c.rect(m + 2, y + 3, 2, 2, row.color());
            }
            case "#place" -> { // Stecknadel
                c.rect(m - 3, y + 2, 7, 6, white);
                c.rect(m - 1, y + 7, 3, 4, white);
                c.rect(m - 1, y + 3, 3, 3, row.color());
            }
            case "#leave" -> c.text("x", m - 2, y + 2, white);
            case "#send" -> { // Papierflieger
                for (int i = 0; i < 5; i++) c.rect(m - 5 + i * 2, y + 2 + i, 2, 9 - i * 2, white);
            }
            case "#call" -> { // Hoerer
                c.rect(m - 5, y + 2, 4, 4, white);
                c.rect(m - 3, y + 5, 3, 3, white);
                c.rect(m - 1, y + 7, 3, 3, white);
                c.rect(m + 1, y + 8, 4, 4, white);
            }
            default -> {
                if (row.color() == BLUE && row.label().contains("# ") && (view == View.CHATS || view == View.SEND) && Net.call == null) {
                    boolean fresh = row.label().startsWith("* ");
                    String group = row.label().substring(row.label().indexOf("# ") + 2);
                    letter(c, group, x + 1, y + 1, 11, fresh ? 0xFFEF4444 : 0xFF0D9488);
                    c.text(fit(group, w - 18), x + 15, y + 3, white);
                } else if (person) {
                    String initial = row.label().replace("* ", "");
                    c.rect(x + 1, y + 1, 11, 11, row.label().startsWith("* ") ? 0xFFEF4444 : 0xFF6366F1);
                    var face = Skins.face(initial);
                    if (face != null) c.image(face, x + 2, y + 2, 9, 9);
                    else if (!initial.isEmpty()) c.text(initial.substring(0, 1).toUpperCase(), x + 4, y + 3, white);
                    String clock = "";
                    for (Net.Contact other : Net.contacts) if (other.name().equals(initial)) clock = Net.time(other.id());
                    c.text(fit(initial, clock.isEmpty() ? w - 26 : w - 48), x + 15, y + 3, white);
                    if (!clock.isEmpty()) c.small(clock, x + w - 29, y + 4, 0xFFD1D5DB);
                } else c.text(fit(row.label(), w - 6), x + 3, y + 3, white);
            }
        }
        HITS.add(new Hit(x, y, w, 13, row.action()));
    }

    private static void letter(Canvas c, String name, int x, int y, int size, int color) {
        c.rect(x, y, size, size, color);
        if (name.isEmpty()) return;
        String first = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
        c.text(first, x + (size - Minecraft.getInstance().font.width(first) + 1) / 2, y + (size - 7) / 2, 0xFFFFFFFF);
    }

    public static void draw(Canvas c) {
        screen(c);
        if (System.currentTimeMillis() - Music.changedAt < 1500) { // wie beim echten Handy
            int x = sw() - 11, fill = Music.level() * 6;
            c.rect(x - 1, 27, 10, 74, 0xFF52525B);
            c.rect(x, 28, 8, 72, 0xFF18181B);
            c.rect(x + 1, 32 + 60 - fill, 6, fill, 0xFFFFFFFF);
            c.rect(x + 2, 94, 2, 3, 0xFFFFFFFF); // Lautsprecher
            c.rect(x + 4, 92, 2, 7, 0xFFFFFFFF);
        }
    }

    /** Klingeln, Sprachanruf und FaceTime. */
    private static void callScreen(Canvas c, Net.Call call) {
        var video = Call.remote();
        if (call.accepted() && video != null) { // Bild des anderen, ganz sichtbar
            int w = W, h = w * Call.remoteHeight() / Call.remoteWidth();
            if (h > 118) { h = 118; w = h * Call.remoteWidth() / Call.remoteHeight(); }
            c.rect(0, 14, W, 120, 0xFF000000);
            c.image(video, (W - w) / 2, 15 + (118 - h) / 2, w, h);
            center(c, call.name(), 136, 0xFFFFFFFF);
        } else {
            center(c, call.incoming() ? L.t("Anruf von", "Call from") : call.accepted() ? L.t("Im Gespraech", "In call")
                    : L.t("Rufe an...", "Calling..."), 40, 0xFFA5B4FC);
            center(c, call.name(), 54, 0xFFFFFFFF);
        }
        if (!Call.state.isEmpty()) center(c, fit(Call.state, W - 6), call.accepted() && video != null ? 17 : 70, 0xFFFDE047);
        if (call.accepted()) {
            key(c, Call.muted() ? L.t("Stumm an", "Unmute") : L.t("Stumm", "Mute"), 4, 147, 44, 12,
                    Call.muted() ? 0xFFB45309 : GRAY, Call::mute);
            key(c, "FaceTime", 52, 147, 44, 12, BLUE, () -> Handy.startCamera(Minecraft.getInstance()));
        } else if (call.incoming()) {
            key(c, L.t("Annehmen", "Accept"), 14, 120, 72, 14, GREEN, () -> Call.answer(true));
        }
        key(c, call.incoming() && !call.accepted() ? L.t("Ablehnen", "Decline") : L.t("Auflegen", "Hang up"), 14, 161, 72, 12,
                RED, Call::hangUp);
    }

    private static void screen(Canvas c) {
        HITS.clear();
        PICS.clear();
        nav = -1;
        if (wide()) c.rect(0, 0, sw(), sh(), 0xFF000000); // quer: kein Hochkant-Hintergrund
        else for (int i = 0; i < 11; i++) c.rect(0, i * 16, W, 16, 0xFF0F172A + i * 0x030207);
        c.rect(0, 0, sw(), 14, 0xFF312E81);
        boolean arrow = view != View.HOME && Net.call == null;
        if (!arrow) c.rect(34, 2, 32, 8, 0xFF000000);
        if (!(view == View.YOUTUBE && TikTok.YT.watching))
            c.text(LocalTime.now().plusMinutes(Net.offset()).format(DateTimeFormatter.ofPattern("HH:mm")), arrow ? 40 : 3, 3, 0xFFFFFFFF);
        c.rect(sw() - 16, 4, 12, 6, Net.linked() ? 0xFF4ADE80 : 0xFF71717A);

        if (wide() && view == View.PHOTO) { // quer: nur das Bild
            c.rect(0, 0, sw(), sh(), 0xFF000000);
            var moving = Video.is(photo) ? Video.play(photo) : null;
            if (moving != null) c.image(moving, 0, 3, 176, 94);
            else picture(c, photo, 0, 0, 176, 100);
            backArrow(c);
            nav = HITS.size();
            selected = 0;
            return;
        }
        Net.Call call = Net.call;
        if (call != null) {
            callScreen(c, call);
        } else if (view == View.HOME) {
            var font = Minecraft.getInstance().font;
            for (int i = 0; i < APP_COLORS.length; i++) {
                int cols = wide() ? 6 : 3, x = 5 + (i % cols) * (wide() ? 29 : 32), y = 16 + (i / cols) * (wide() ? 28 : 30), app = i;
                String label = Net.english() ? APPS_EN[i] : APPS_DE[i];
                if (HITS.size() == selected) c.rect(x - 2, y - 2, 30, 30, 0xFFFFFFFF);
                c.rect(x, y, 26, 26, APP_COLORS[i]);
                symbol(c, i < 4 ? i : i + 1, x, y); // Nummer 4 war die Ort-App
                if (HITS.size() == selected) center(c, label, 166, 0xFFFFFFFF);
                if (i == 0 && !Net.asks.isEmpty() || i == 1 && Net.anyUnread()) c.rect(x + 21, y - 2, 7, 7, 0xFFEF4444);
                HITS.add(new Hit(x, y, 26, 26, () -> openApp(app)));
            }
        } else {
            body(c);
            if (!full()) backArrow(c);
        }
        nav = HITS.size();
        HITS.addAll(PICS); // nur mit der Maus anklickbar
        if (selected >= HITS.size()) selected = Math.max(0, HITS.size() - 1);
    }

    /** Eine Ebene zurueck (Pfeil oder Zurueck-Taste). */
    private static java.nio.file.Path confirm;

    public static void back() {
        confirm = null;
        if (view == View.HOME) return;
        if (view == View.KNOWLEDGE && Knowledge.back()) return;
        if (view == View.GAMES && Games.back()) return;
        if (view == View.YOUTUBE && TikTok.YT.full) { // erst Vollbild schliessen
            TikTok.YT.toggleFull();
            return;
        }
        if (view == View.YOUTUBE && (TikTok.YT.watching || TikTok.YT.deep)) { // eine Seite zurueck
            TikTok.YT.goBack();
            return;
        }
        if (view == View.TIKTOK && (searching || searched)) {
            if (searched) TikTok.TT.open("https://www.tiktok.com/foryou");
            searching = searched = false;
            return;
        }
        if (view == View.SEND && shareLink != null) { open(View.YOUTUBE); return; }
        if (view == View.NEWPOST) { open(View.PHOTO); return; }
        if (view == View.POST) { open(View.INSTA); return; }
        open(view == View.CHAT ? View.CHATS : view == View.PHOTO ? photoBack : view == View.SEND ? View.PHOTO
                : view == View.PICK || view == View.PLACE || view == View.LEAVE ? View.CHAT : view == View.NEWGROUP ? View.CHATS : View.HOME);
    }

    /** Pfeil oben links. */
    private static void backArrow(Canvas c) {
        if (HITS.size() == selected) c.rect(1, 1, 16, 12, 0xFF6366F1);
        for (int i = 0; i < 4; i++) c.rect(4 + i, 6 - i, 1, 1 + 2 * i, 0xFFFFFFFF);
        c.rect(8, 6, 6, 1, 0xFFFFFFFF);
        HITS.add(new Hit(1, 1, 16, 12, Phone::back));
    }

    private static void openApp(int app) {
        if (app == 2) Handy.startCamera(Minecraft.getInstance());
        else if (!Net.linked() && (app == 0 || app == 1)) open(View.LINK);
        else open(new View[]{View.CONTACTS, View.CHATS, View.HOME, View.GALLERY, View.LINK, View.SETTINGS, View.MUSIC, View.CALC, View.TIKTOK, View.YOUTUBE, View.INSTA, View.NOTES, View.STATS, View.KNOWLEDGE, View.GAMES}[app]);
    }

    private static void body(Canvas c) {
        if (view == View.MUSIC) { music(c); return; }
        if (view == View.KNOWLEDGE) { Knowledge.draw(c); return; }
        if (view == View.GAMES) { Games.draw(c); return; }
        if (view == View.SETTINGS) { settings(c); return; }
        if (view == View.NOTES) { notes(c); return; }
        if (view == View.STATS) { statistics(c); return; }
        if (view == View.CALC) { calculator(c); return; }
        if (view == View.TIKTOK || view == View.YOUTUBE) { tiktok(c); return; }
        if ((view == View.INSTA || view == View.NEWPOST || view == View.POST) && Net.call == null) { craftgram(c); return; }
        String title = switch (view) {
            case CONTACTS -> L.t("Kontakte", "Contacts");
            case CHATS -> "Chats";
            case PLACE -> L.t("Standort", "Location");
            case LEAVE -> L.t("Gruppe loeschen", "Delete group");
            case NEWGROUP -> L.t("Neue Gruppe", "New group");
            case GALLERY -> L.t("Galerie", "Gallery");
            case SEND -> L.t("Foto senden an", "Send photo to");
            case PHOTO -> L.t("Foto", "Photo");
            case PICK -> L.t("Foto/Video", "Photo/Video");
            case LINK -> L.t("Konto", "Account");
            default -> Net.name(peer);
        };
        int titleX = 4;
        boolean group = view == View.CHAT && Groups.is(peer);
        var face = view == View.CHAT && !group ? Skins.face(title) : null;
        if (group) { letter(c, title, 4, 17, 10, 0xFF0D9488); titleX = 17; }
        else if (face != null) { c.image(face, 4, 17, 10, 10); titleX = 17; }
        c.text(fit(title, W - titleX - 4), titleX, 18, 0xFFFFFFFF);
        List<Row> rows = rows();
        int visible = view == View.CHAT || view == View.PHOTO ? 4 : 7;
        int top = view == View.CHAT ? 104 : view == View.PLACE || view == View.LEAVE ? 100 : view == View.PHOTO ? 104 : view == View.LINK ? 96 : 30;

        if (view == View.CHAT) {
            Net.markRead(peer);
            messages(c);
        } else if (view == View.PHOTO) {
            var moving = Video.is(photo) ? Video.play(photo) : null;
            if (moving != null) c.image(moving, 4, 42, 92, 50);
            else picture(c, photo, 4, 30, 92, 71);
        } else if (view == View.PLACE) {
            center(c, L.t("Standort wirklich", "Really share your"), 44, 0xFFFFFFFF);
            center(c, L.t("teilen mit", "location with"), 56, 0xFFFFFFFF);
            center(c, Net.name(peer) + "?", 70, 0xFFFDE047);
        } else if (view == View.LEAVE) {
            center(c, L.t("Wirklich loeschen?", "Really delete?"), 44, 0xFFFFFFFF);
            center(c, Net.name(peer), 58, 0xFFFDE047);
            center(c, L.t("Du verlaesst sie.", "You will leave it."), 72, 0xFFA1A1AA);
        } else if (view == View.LINK) {
            String[] lines = Net.linked()
                    ? new String[]{L.t("Verbunden als", "Connected as"), Net.ownName()}
                    : new String[]{L.t("Anmelden mit", "Sign in with"), L.t("deinem Konto", "your account"), L.t("von der Website", "from the website")};
            for (int i = 0; i < lines.length; i++) center(c, lines[i], 40 + i * 12, 0xFFA5B4FC);
        }

        if (view == View.CHAT) {
            button(c, rows.get(0), 4, 112, W - 8);
            int n = rows.size() - 1, bw = (W - 8 - (n - 1) * 2) / n;
            for (int i = 1; i <= n; i++) button(c, rows.get(i), 4 + (i - 1) * (bw + 2), 130, bw);
        } else if (view == View.GALLERY || view == View.PICK) {
            gallery(c, rows);
        } else {
            // Ausschnitt nur verschieben, wenn die Auswahl ihn verlaesst
            first = Math.min(first, selected);
            first = Math.max(first, selected - visible + 1);
            first = Math.max(0, Math.min(first, rows.size() - visible));
            for (int i = 0; i < first; i++) HITS.add(new Hit(0, 0, 0, 0, rows.get(i).action()));
            for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
                button(c, rows.get(i), 4, top + (i - first) * 16, W - 8);
            }
            for (int i = first + visible; i < rows.size(); i++) HITS.add(new Hit(0, 0, 0, 0, rows.get(i).action()));
        }
        if (!Net.note.isEmpty()) c.text(fit(Net.note, W - 6), 3, H - 9, 0xFFFDE047);
    }

    /** Lage des Bildes {x, y, Breite, Hoehe}: ganz sichtbar, Seitenverhaeltnis bleibt. */
    /** Quer nur bei Fotos, Videos, TikTok und YouTube. */
    static boolean wide() {
        return Handy.wide && Net.call == null && (view == View.HOME || view == View.PHOTO || view == View.TIKTOK || view == View.YOUTUBE);
    }
    static boolean full() { return view == View.YOUTUBE && TikTok.YT.full && Net.call == null; }

    /** Zurueck-Taste am kleinen Handy: erst aus der App, dann wegstecken. */
    static void backOrClose() {
        if (Net.call != null) return;
        if (view == View.HOME) Handy.mode = Handy.Mode.CLOSED;
        else back();
    }

    /** Dreh-Taste: bei einem YouTube-Video Vollbild, sonst quer/hoch. */
    static void turn() {
        if (Handy.mode == Handy.Mode.CAMERA) {
            if (!Video.recording()) Handy.tall = !Handy.tall;
            return;
        }
        if (view == View.YOUTUBE && (TikTok.YT.watching || TikTok.YT.full) && Net.call == null) TikTok.YT.toggleFull();
        else Handy.wide = !Handy.wide;
    }

    public static int sw() { return wide() ? H : W; }
    public static int sh() { return wide() ? W : H; }

    static int[] videoBox() {
        var app = TikTok.current();
        int bar = full() ? 0 : view == View.TIKTOK ? 28 : 14, areaW = sw(), areaH = sh() - bar, w = areaW, h = Math.max(1, areaW * app.height() / app.width());
        if (h > areaH) { h = areaH; w = Math.max(1, areaH * app.width() / app.height()); }
        return new int[]{(areaW - w) / 2, bar + (areaH - h) / 2, w, h};
    }

    /** Ladebildschirm mit App-Symbol und kreisenden Punkten. */
    private static void loading(Canvas c) {
        boolean yt = view == View.YOUTUBE;
        int cx = sw() / 2, cy = sh() / 2, accent = yt ? 0xFFFF0000 : 0xFFFE2C55;
        var font = Minecraft.getInstance().font;
        int icon = yt ? 10 : 9, x = cx - 13, y = cy - 36;
        c.rect(x, y, 26, 26, APP_COLORS[icon - 1]);
        symbol(c, icon, x, y);
        String name = yt ? "YouTube" : "TikTok";
        c.text(name, cx - font.width(name) / 2, cy - 5, 0xFFFFFFFF);
        int step = (int) (System.currentTimeMillis() / 100 % 8);
        int[][] ring = {{0, -9}, {6, -6}, {9, 0}, {6, 6}, {0, 9}, {-6, 6}, {-9, 0}, {-6, -6}};
        for (int i = 0; i < 8; i++) {
            int age = (step - i + 8) % 8;
            c.rect(cx + ring[i][0] - 1, cy + 20 + ring[i][1] - 1, 3, 3, age == 0 ? accent : age < 3 ? 0xFFA1A1AA : 0xFF3F3F46);
        }
        String status = fit(TikTok.current().status, sw() - 8);
        c.text(status, cx - font.width(status) / 2, Math.min(sh() - 10, cy + 36), 0xFFA1A1AA);
    }

    private static void tiktok(Canvas c) {
        c.rect(0, full() ? 0 : 14, sw(), sh() - (full() ? 0 : 14), 0xFF000000);
        var image = TikTok.current().image();
        int[] v = videoBox();
        if (image != null) c.image(image, v[0], v[1], v[2], v[3]);
        else loading(c);
        // im kleinen Handy: mittlere Maustaste = Pause
        HITS.add(new Hit(v[0], v[1], v[2], v[3], () -> TikTok.current().click(0.5, 0.5)));
        if (view == View.TIKTOK) { // Suchleiste
            c.rect(3, 15, sw() - 6, 12, HITS.size() == selected ? 0xFF6366F1 : 0xFF262626);
            String q = searching ? first_ + "_" : L.t("Suchen...", "Search...");
            var font = Minecraft.getInstance().font;
            while (font.width(q) > sw() - 14) q = q.substring(1);
            c.text(q, 7, 17, searching ? 0xFFFFFFFF : 0xFFA1A1AA);
            HITS.add(new Hit(3, 15, sw() - 6, 12, () -> {
                searching = true;
                first_ = "";
                focusField(1);
            }));
        }
        if (view == View.YOUTUBE && TikTok.YT.watching && !full()) { // Neu laden und Teilen
            int x = sw() - 52; // Neu laden an derselben Stelle
            c.rect(x, 1, 15, 12, HITS.size() == selected ? 0xFF6366F1 : 0xFF18181B);
            c.rect(x + 4, 3, 6, 1, 0xFFFFFFFF); c.rect(x + 3, 4, 1, 5, 0xFFFFFFFF); c.rect(x + 4, 9, 6, 1, 0xFFFFFFFF);
            c.rect(x + 10, 7, 1, 2, 0xFFFFFFFF); c.rect(x + 8, 4, 4, 1, 0xFFFFFFFF); c.rect(x + 10, 2, 1, 2, 0xFFFFFFFF);
            HITS.add(new Hit(x, 1, 15, 12, TikTok.YT::reloadHere));
            int sx = sw() - 70; // Teilen: Pfeil
            c.rect(sx, 1, 15, 12, HITS.size() == selected ? 0xFF6366F1 : 0xFF18181B);
            for (int i = 0; i < 4; i++) c.rect(sx + 7 + i, 3 + i, 1, 8 - 2 * i, 0xFFFFFFFF);
            c.rect(sx + 3, 6, 4, 2, 0xFFFFFFFF);
            HITS.add(new Hit(sx, 1, 15, 12, () -> {
                var m = Share.YOUTUBE.matcher(TikTok.YT.href);
                if (!Net.linked()) open(View.LINK);
                else if (m.find()) {
                    String link = m.group();
                    open(View.SEND);
                    shareLink = link;
                }
            }));
        }
        if (view == View.YOUTUBE && TikTok.YT.watching && !full()) { // Vollbild-Knopf: vier Ecken
            int x = sw() - 34, w = 0xFFFFFFFF;
            c.rect(x, 1, 15, 12, HITS.size() == selected ? 0xFF6366F1 : 0xFF18181B);
            for (int left : new int[]{x + 3, x + 9}) { c.rect(left, 3, 3, 1, w); c.rect(left, 10, 3, 1, w); }
            for (int left : new int[]{x + 3, x + 11}) { c.rect(left, 3, 1, 3, w); c.rect(left, 8, 1, 3, w); }
            HITS.add(new Hit(x, 1, 15, 12, TikTok.YT::toggleFull));
        }
    }

    private static void settings(Canvas c) {
        c.rect(0, 14, W, H - 14, 0xFF0B1120);
        c.text(L.t("Einstellungen", "Settings"), 4, 18, 0xFFFFFFFF);
        heading(c, L.t("Sprache", "Language"), 29);
        key(c, "Deutsch", 4, 38, 45, 13, Net.english() ? 0xFF1E293B : BLUE, () -> Net.setEnglish(false));
        key(c, "English", 51, 38, 45, 13, Net.english() ? BLUE : 0xFF1E293B, () -> Net.setEnglish(true));
        heading(c, L.t("Uhrzeit", "Time"), 53);
        key(c, "-1h", 4, 62, 22, 12, 0xFF1E293B, () -> Net.shift(-60));
        key(c, "-1m", 27, 62, 22, 12, 0xFF1E293B, () -> Net.shift(-1));
        key(c, "+1m", 51, 62, 22, 12, 0xFF1E293B, () -> Net.shift(1));
        key(c, "+1h", 74, 62, 22, 12, 0xFF1E293B, () -> Net.shift(60));
        key(c, L.t("Automatisch", "Automatic"), 4, 76, 92, 12, Net.offset() == 0 ? BLUE : 0xFF1E293B, () -> Net.shift(-Net.offset()));
        card(c, 4, 90, 92, 13, 0xFF1E293B); // Schalter
        c.text(L.t("Werbung skip", "Skip ads"), 7, 93, 0xFFFFFFFF);
        boolean on = Notes.skipAds();
        key(c, "", 74, 93, 18, 8, on ? GREEN : 0xFF52525B, Notes::toggleAds);
        c.rect(on ? 84 : 75, 94, 7, 6, 0xFFFFFFFF);
        key(c, "FaceTime: " + Call.qualityName(), 4, 105, 92, 13, 0xFF1E293B, Call::nextQuality);
        if (Net.linked()) {
            input(c, field(1, first_, L.t("Skin-Name...", "Skin name...")), 120);
            key(c, L.t("Bild speichern", "Save picture"), 4, 136, 92, 12, GREEN, Phone::saveSkin);
        }
        key(c, L.t("Website oeffnen", "Open website"), 4, 150, 92, 12, 0xFF334155,
                () -> ConfirmLinkScreen.confirmLinkNow(Minecraft.getInstance().gui.screen(), java.net.URI.create(WEB)));
        if (Net.note.isEmpty()) c.small("Publisher: Entlein14", 17, 166, 0xFF60A5FA);
        else c.text(fit(Net.note, W - 6), 3, H - 9, 0xFFFDE047);
    }

    private static void heading(Canvas c, String title, int y) {
        c.text(title, 4, y, 0xFF60A5FA);
    }

    /** Auswahlrahmen nur am Rand: eine weisse Flaeche darunter schimmert in 3D als Punkte durch. */
    static void frame(Canvas c, int x, int y, int w, int h) {
        c.rect(x + 1, y - 1, w - 2, 1, 0xFFFFFFFF);
        c.rect(x + 1, y + h, w - 2, 1, 0xFFFFFFFF);
        c.rect(x - 1, y + 1, 1, h - 2, 0xFFFFFFFF);
        c.rect(x + w, y + 1, 1, h - 2, 0xFFFFFFFF);
    }

    /** Aufgeschlagenes Buch: Ledereinband, Pergament, Seitenzahl und Pfeile wie in Minecraft. */
    private static void notes(Canvas c) {
        var font = Minecraft.getInstance().font;
        c.rect(0, 14, W, H - 14, 0xFF1C140C);
        card(c, 2, 17, 96, 156, 0xFF5C3A1E);
        c.rect(5, 20, 90, 150, 0xFFF4E9C8);
        c.rect(5, 20, 3, 150, 0xFFD6C398); // Falz
        c.rect(92, 22, 1, 146, 0xFFDCCB9F);
        String count = L.t("Seite ", "Page ") + (Notes.page + 1) + "/" + Notes.count();
        c.text(count, 90 - font.width(count), 24, 0xFF3F2712);
        List<String> lines = new ArrayList<>();
        for (String part : (Notes.text() + "_").split("\n", -1)) {
            do {
                String line = font.plainSubstrByWidth(part, 78);
                if (line.isEmpty() && !part.isEmpty()) break;
                int space = line.lastIndexOf(' ');
                if (line.length() < part.length() && space > 0) line = line.substring(0, space + 1);
                lines.add(line);
                part = part.substring(line.length());
            } while (!part.isEmpty());
        }
        int from = Math.max(0, lines.size() - 12); // das Ende bleibt sichtbar
        for (int i = from; i < lines.size(); i++) c.text(lines.get(i), 12, 36 + (i - from) * 10, 0xFF1A1208);
        for (int side : new int[]{-1, 1}) { // Blaetter-Pfeile
            int x = side < 0 ? 12 : 70;
            if (HITS.size() == selected) c.rect(x - 1, 157, 20, 11, 0xFFD6C398);
            for (int i = 0; i < 4; i++) {
                int col = side < 0 ? x + 1 + i : x + 17 - i;
                c.rect(col, 162 - i, 1, 1 + 2 * i, 0xFF7F1D1D);
            }
            c.rect(side < 0 ? x + 5 : x + 2, 161, 12, 3, 0xFF7F1D1D);
            HITS.add(new Hit(x - 1, 157, 20, 11, () -> Notes.turn(side)));
        }
        nav = HITS.size();
    }

    private static void statistics(Canvas c) {
        c.text(L.t("Statistik", "Statistics"), 4, 18, 0xFFFFFFFF);
        c.text(fit(Statistics.place(), W - 8), 4, 29, 0xFF38BDF8);
        List<String[]> all = Statistics.lines();
        scrolled = Math.max(0, Math.min(scrolled, all.size() - 9));
        int y = 42;
        for (String[] line : all.subList(scrolled, Math.min(all.size(), scrolled + 9))) {
            card(c, 3, y, W - 6, 13, 0xFF1E293B);
            c.text(line[0], 6, y + 3, 0xFFA1A1AA);
            c.text(line[1], W - 6 - Minecraft.getInstance().font.width(line[1]), y + 3, 0xFFFFFFFF);
            y += 14;
        }
        if (scrolled + 9 < all.size()) c.text("\u25BC", W - 9, 18, 0xFFA1A1AA);
        nav = HITS.size();
    }

    /** Pause-Taste: das offene Video, sonst die Musik. */
    static void pause() {
        if ((view == View.TIKTOK || view == View.YOUTUBE) && Handy.mode != Handy.Mode.CLOSED && Handy.mode != Handy.Mode.CAMERA)
            TikTok.current().togglePause();
        else Music.pause();
    }

    static void key(Canvas c, String label, int x, int y, int w, int h, int color, Runnable action) {
        if (HITS.size() == selected) frame(c, x, y, w, h);
        c.rect(x, y, w, h, color);
        c.text(label, x + (w - Minecraft.getInstance().font.width(label)) / 2, y + (h - 7) / 2, 0xFFFFFFFF);
        HITS.add(new Hit(x, y, w, h, action));
    }

    private static void calculator(Canvas c) {
        var font = Minecraft.getInstance().font;
        c.rect(0, 14, W, H - 14, 0xFF000000);
        c.text(Calc.pending(), W - 5 - font.width(Calc.pending()), 20, 0xFF9CA3AF);
        c.text(Calc.shown, W - 5 - font.width(Calc.shown), 34, 0xFFFFFFFF);
        String[] keys = {"C", "<", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "-", "1", "2", "3", "+", "+/-", "0", ".", "="};
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            int color = i % 4 == 3 ? 0xFFF97316 : i < 3 ? 0xFF6B7280 : 0xFF374151;
            key(c, k, 3 + (i % 4) * 24, 47 + (i / 4) * 21, 22, 19, color, () -> Calc.press(k));
        }
    }

    /** Musik-App im Stil von Spotify: Bibliothek mit Covern und Leiste "laeuft gerade". */
    private static void music(Canvas c) {
        List<Row> rows = rows(); // Hinzufuegen, Titel..., Stopp
        List<Path> files = Music.files();
        int count = rows.size() - 2;
        c.rect(0, 14, W, H - 14, 0xFF121212);
        c.text(L.t("Deine Bibliothek", "Your Library"), 4, 18, 0xFFFFFFFF);
        key(c, rows.get(0).label(), 3, 29, W - 6, 13, SPOTIFY, rows.get(0).action());

        int visible = 4, at = selected - 1;
        if (selected != followed && at >= 0 && at < count) { // Auswahl geaendert: sichtbar halten
            first = Math.min(first, at);
            first = Math.max(first, at - visible + 1);
        }
        followed = selected;
        first = Math.max(0, Math.min(first, count - visible));
        for (int i = 0; i < count; i++) {
            Row row = rows.get(i + 1);
            if (i < first || i >= first + visible) {
                HITS.add(new Hit(0, 0, 0, 0, row.action()));
                continue;
            }
            int y = 45 + (i - first) * 22;
            boolean active = row.label().equals(Music.playing);
            String shown = Music.label(row.label());
            if (HITS.size() == selected) c.rect(2, y - 1, W - 4, 22, 0xFF2A2A2A);
            c.rect(4, y + 1, 18, 18, row.color());
            c.rect(9, y + 13, 5, 4, 0xFFFFFFFF); // Note
            c.rect(13, y + 5, 2, 9, 0xFFFFFFFF);
            c.rect(15, y + 5, 3, 3, 0xFFFFFFFF);
            c.text(fit(shown, 62), 26, y + 2, active ? SPOTIFY : 0xFFFFFFFF);
            c.text(row.color() == BLUE ? "MP3" : "Disc", 26, y + 11, 0xFFB3B3B3);
            if (i < files.size()) { // eigene MP3s stehen vorne
                Path file = files.get(i);
                c.text("x", 90, y + 7, 0xFFB3B3B3);
                PICS.add(new Hit(88, y + 3, 10, 14, () -> Music.delete(file)));
            }
            HITS.add(new Hit(4, y, 82, 20, row.action()));
        }
        c.rect(0, 134, W, 17, 0xFF282828);
        boolean on = !Music.playing.isEmpty();
        c.rect(0, 134, W, 1, on ? SPOTIFY : 0xFF535353);
        String now = on ? Music.label(Music.playing) : L.t("Nichts laeuft", "Nothing playing");
        c.text(fit(now, 58), 4, 139, on ? 0xFFFFFFFF : 0xFFB3B3B3);
        if (HITS.size() == selected) c.rect(66, 136, 15, 14, 0xFFFFFFFF);
        c.rect(67, 137, 13, 12, SPOTIFY);
        if (Music.paused()) { // Abspiel-Dreieck
            for (int i = 0; i < 4; i++) c.rect(71 + i, 139 + i, 1, 8 - 2 * i, 0xFF000000);
        } else {
            c.rect(70, 140, 2, 6, 0xFF000000);
            c.rect(75, 140, 2, 6, 0xFF000000);
        }
        HITS.add(new Hit(67, 137, 13, 12, Music::pause));
        if (HITS.size() == selected) c.rect(82, 136, 15, 14, 0xFFFFFFFF);
        c.rect(83, 137, 13, 12, SPOTIFY);
        c.rect(87, 140, 5, 6, 0xFF000000); // Stopp
        HITS.add(new Hit(83, 137, 13, 12, rows.get(count + 1).action()));
        if (!Net.note.isEmpty()) c.text(fit(Net.note, W - 6), 3, H - 9, 0xFFFDE047);
    }

    private static void picture(Canvas c, Path file, int x, int y, int w, int h) {
        var t = Photos.texture(file);
        if (t == null) { c.rect(x, y, w, h, GRAY); return; }
        int pw = w, ph = Math.max(1, w * t.height() / t.width());
        if (ph > h) { ph = h; pw = Math.max(1, h * t.width() / t.height()); }
        c.image(t.id(), x + (w - pw) / 2, y + (h - ph) / 2, pw, ph);
    }

    /** Vorschaubilder in drei Spalten. */
    private static void gallery(Canvas c, List<Row> rows) {
        List<Path> shownFiles = Photos.list();
        int count = rows.size(), row = Math.min(selected, Math.max(0, count - 1)) / 3;
        first = Math.max(Math.min(first, row), row - 3);
        for (int i = 0; i < count; i++) {
            int x = 4 + (i % 3) * 31, y = 30 + (i / 3 - first) * 30;
            boolean seen = i / 3 >= first && i / 3 < first + 4;
            if (seen) {
                if (HITS.size() == selected) c.rect(x - 1, y - 1, 32, 30, 0xFFFFFFFF);
                c.rect(x, y, 30, 28, 0xFF020617);
                picture(c, shownFiles.get(i), x, y, 30, 28);
                if (Video.is(shownFiles.get(i))) { // Abspiel-Dreieck
                    for (int t = 0; t < 4; t++) c.rect(x + 13 + t, y + 10 + t, 1, 7 - 2 * t, 0xFFFFFFFF);
                }
            }
            HITS.add(seen ? new Hit(x, y, 30, 28, rows.get(i).action()) : new Hit(0, 0, 0, 0, rows.get(i).action()));
        }
    }

    /** Sprechblasen von unten nach oben, eigene rechts. */
    private static void messages(Canvas c) {
        var font = Minecraft.getInstance().font;
        List<Net.Msg> history = Net.history(peer);
        int y = 109;
        for (int i = history.size() - 1; i >= 0; i--) {
            Net.Msg m = history.get(i);
            List<String> lines = new ArrayList<>();
            String rest = m.text().replace('\n', ' ');
            while (!rest.isEmpty() && lines.size() < 4) {
                String part = font.plainSubstrByWidth(rest, 74);
                if (part.isEmpty()) break;
                int space = part.lastIndexOf(' ');
                if (part.length() < rest.length() && space > 0) part = part.substring(0, space);
                lines.add(part);
                rest = rest.substring(part.length()).stripLeading();
            }
            var video = m.image() == null ? Share.received(m.text()) : null;
            var link = Share.YOUTUBE.matcher(m.text());
            if (video != null || link.matches()) { // Video-Karte zum Antippen
                y -= 18;
                if (y < 28) return;
                int px = m.mine() ? W - 70 : 4;
                card(c, px, y, 66, 16, m.mine() ? GREEN : GRAY);
                for (int t = 0; t < 4; t++) c.rect(px + 5 + t, y + 4 + t, 1, 8 - 2 * t, 0xFFFFFFFF);
                c.text(video != null ? "Video" : "YouTube", px + 14, y + 4, 0xFFFFFFFF);
                String url = m.text();
                Path file = video;
                PICS.add(new Hit(px, y, 66, 16, () -> {
                    if (file == null) {
                        open(View.YOUTUBE);
                        TikTok.YT.open(url);
                    } else if (java.nio.file.Files.exists(file)) {
                        photo = file;
                        photoBack = View.CHAT;
                        open(View.PHOTO);
                    }
                }));
                continue;
            }
            if (m.image() != null) {
                y -= 36;
                if (y < 28) return;
                int px = m.mine() ? W - 50 : 4;
                Path file = Photos.file(m.image());
                card(c, px, y, 46, 34, m.mine() ? GREEN : GRAY);
                picture(c, file, px + 2, y + 2, 42, 30);
                if (!m.text().isEmpty()) c.text(fit(m.text(), 46), px + 50, y + 13, 0xFFA1A1AA);
                PICS.add(new Hit(px, y, 46, 34, () -> { photo = file; photoBack = View.CHAT; open(View.PHOTO); }));
                continue;
            }
            int h = lines.size() * 9 + 3;
            y -= h + 2;
            if (y < 28) return;
            int w = lines.stream().mapToInt(font::width).max().orElse(0) + 6;
            int x = m.mine() ? W - 4 - w : 4;
            card(c, x, y, w, h, m.mine() ? GREEN : GRAY);
            for (int l = 0; l < lines.size(); l++) c.text(lines.get(l), x + 3, y + 2 + l * 9, 0xFFFFFFFF);
        }
    }

    private static void symbol(Canvas c, int app, int x, int y) {
        int w = 0xFFFFFFFF, b = APP_COLORS[app < 4 ? app : app - 1];
        switch (app) {
            case 0 -> { c.rect(x + 9, y + 5, 8, 8, w); c.rect(x + 6, y + 15, 14, 7, w); }
            case 1 -> { c.rect(x + 5, y + 6, 16, 11, w); c.rect(x + 8, y + 17, 3, 3, w); }
            case 2 -> { c.rect(x + 4, y + 8, 18, 13, w); c.rect(x + 8, y + 5, 6, 3, w); c.rect(x + 9, y + 11, 8, 8, b); }
            case 3 -> { c.rect(x + 5, y + 5, 16, 16, w); c.rect(x + 7, y + 13, 12, 5, b); c.rect(x + 15, y + 7, 3, 3, b); }
            case 5 -> { c.rect(x + 6, y + 8, 14, 10, w); c.rect(x + 8, y + 11, 3, 3, b); c.rect(x + 15, y + 11, 3, 3, b); }
            case 7 -> { c.rect(x + 5, y + 7, 16, 2, 0xFF000000); c.rect(x + 6, y + 12, 14, 2, 0xFF000000); c.rect(x + 7, y + 17, 12, 2, 0xFF000000); }
            case 9 -> { // Note mit farbigem Schatten
                int[][] shade = {{-1, 0, 0xFF25F4EE}, {1, 1, 0xFFFE2C55}, {0, 0, w}};
                for (int[] s : shade) {
                    c.rect(x + 13 + s[0], y + 5 + s[1], 3, 13, s[2]);
                    c.rect(x + 16 + s[0], y + 7 + s[1], 4, 3, s[2]);
                    c.rect(x + 8 + s[0], y + 15 + s[1], 6, 6, s[2]);
                }
            }
            case 10 -> {
                c.rect(x + 4, y + 7, 18, 12, w);
                for (int i = 0; i < 4; i++) c.rect(x + 11 + i, y + 10 + i, 1, 7 - 2 * i, b);
            }
            case 11 -> { // Kamera-Umriss wie bei Instagram
                c.rect(x + 5, y + 5, 16, 16, w); c.rect(x + 7, y + 7, 12, 12, b);
                c.rect(x + 10, y + 10, 6, 6, w); c.rect(x + 12, y + 12, 2, 2, b); c.rect(x + 16, y + 8, 2, 2, w);
            }
            case 12 -> { // Buch und Feder
                c.rect(x + 4, y + 6, 14, 17, 0xFF5C3A1E); c.rect(x + 6, y + 7, 11, 14, 0xFFE8D9B0);
                c.rect(x + 4, y + 6, 3, 17, 0xFF3F2712);
                for (int i = 0; i < 11; i++) c.rect(x + 11 + i, y + 16 - i, 3, 2, w);
                c.rect(x + 9, y + 17, 3, 2, 0xFF27272A);
            }
            case 14 -> { // Buch mit Flaschenhals
                c.rect(x + 5, y + 6, 16, 15, w); c.rect(x + 12, y + 6, 2, 15, b); c.rect(x + 7, y + 9, 4, 1, b); c.rect(x + 15, y + 9, 4, 1, b);
            }
            case 15 -> { // Steuerkreuz und Knoepfe
                c.rect(x + 3, y + 8, 20, 11, w); c.rect(x + 7, y + 10, 2, 7, b); c.rect(x + 5, y + 12, 6, 2, b);
                c.rect(x + 16, y + 11, 2, 2, b); c.rect(x + 19, y + 14, 2, 2, b);
            }
            case 13 -> { // Saeulen
                c.rect(x + 5, y + 14, 4, 8, w); c.rect(x + 11, y + 8, 4, 14, w); c.rect(x + 17, y + 4, 4, 18, w);
            }
            case 8 -> {
                c.rect(x + 6, y + 4, 14, 18, w);
                c.rect(x + 8, y + 6, 10, 4, b);
                for (int i = 0; i < 6; i++) c.rect(x + 8 + (i % 3) * 4, y + 12 + (i / 3) * 4, 2, 2, b);
            }
            default -> { c.rect(x + 7, y + 7, 12, 12, w); c.rect(x + 11, y + 4, 4, 18, w); c.rect(x + 4, y + 11, 18, 4, w); c.rect(x + 11, y + 11, 4, 4, b); }
        }
    }
}
