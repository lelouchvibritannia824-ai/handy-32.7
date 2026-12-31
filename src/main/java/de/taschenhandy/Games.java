package de.taschenhandy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.HashSet;
import java.util.Set;

/** Spiele gegen Kontakte. Regeln und Karten liegen auf dem Server (spiele.sql). */
final class Games {
    private enum Page { MENU, NEW, PLAY, CHESSNEW, CHESS, TETRIS }

    private static final Set<Long> running = new HashSet<>(); // fuer den Sieger-Sound

    private static Page page = Page.MENU;
    private static JsonArray games = new JsonArray();
    private static final Set<String> invited = new HashSet<>();
    private static long open;
    private static int offset, ticks, wild = -1, minutes = 3;
    private static boolean busy;

    private Games() {}

    static void reset() {
        page = Page.MENU;
        offset = 0;
        wild = -1;
        refresh();
        Chess.reset();
        Chess.refresh();
    }

    static boolean back() {
        if (page == Page.MENU) return false;
        reset();
        return true;
    }

    static boolean tetris() { return page == Page.TETRIS && Phone.view == Phone.View.GAMES && Handy.mode != Handy.Mode.CLOSED; }

    static void tick() {
        if (tetris()) Tetris.tick();
        if (Phone.view == Phone.View.GAMES && Handy.mode != Handy.Mode.CLOSED && ++ticks % 40 == 0) {
            refresh();
            Chess.refresh();
        }
    }

    private static void refresh() {
        if (busy || !Net.linked()) return;
        busy = true;
        Net.rpc("uno_list", new JsonObject(), (status, res) -> {
            busy = false;
            if (status == 200 && res.isJsonArray()) {
                games = res.getAsJsonArray();
                for (JsonElement e : games) {
                    JsonObject g = e.getAsJsonObject();
                    long id = g.get("id").getAsLong();
                    if (g.get("winner").isJsonNull()) running.add(id);
                    else if (running.remove(id)) Minecraft.getInstance().getSoundManager()
                            .play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f));
                }
            }
            else if (status == 404) Net.note = L.t("update.sql fehlt", "update.sql missing");
        });
    }

    private static void call(String function, JsonObject body) {
        Net.rpc(function, body, (status, res) -> {
            Net.note = status == 200 || status == 204 ? "" : status == 404 ? L.t("update.sql fehlt", "update.sql missing")
                    : L.t("Geht nicht", "Not possible");
            busy = false;
            refresh();
        });
    }

    private static JsonObject game() {
        for (JsonElement e : games)
            if (e.getAsJsonObject().get("id").getAsLong() == open) return e.getAsJsonObject();
        return null;
    }

    static void draw(Canvas c) {
        c.rect(0, 14, Phone.W, Phone.H - 14, 0xFF0B3D2E);
        if (page == Page.TETRIS) {
            Tetris.draw(c);
            return;
        }
        if (!Net.linked()) {
            Phone.center(c, L.t("Bitte anmelden", "Please sign in"), 70, 0xFFFFFFFF);
            return;
        }
        if (page == Page.MENU) menu(c);
        else if (page == Page.NEW) invite(c);
        else if (page == Page.CHESS) Chess.draw(c);
        else if (page == Page.CHESSNEW) opponent(c);
        else play(c);
        if (!Net.note.isEmpty()) c.text(Phone.fit(Net.note, Phone.W - 6), 3, Phone.H - 9, 0xFFFDE047);
    }

    private static void menu(Canvas c) {
        c.text(L.t("Spiele", "Games"), 4, 18, 0xFFFFFFFF);
        // Symbol-Kacheln: Uno-Karte und Schachbrett
        Phone.key(c, "", 4, 30, 44, 48, 0xFFDC2626, () -> { invited.clear(); offset = 0; page = Page.NEW; });
        c.rect(10, 42, 32, 24, 0xFFFFFFFF);
        c.rect(12, 44, 28, 20, 0xFFFDE047);
        c.text("UNO", 17, 50, 0xFFDC2626);
        Phone.key(c, "", 52, 30, 44, 48, 0xFF1E293B, () -> { offset = 0; page = Page.CHESSNEW; });
        for (int i = 0; i < 16; i++)
            c.rect(58 + (i % 4) * 8, 38 + (i / 4) * 8, 8, 8, (i + i / 4) % 2 == 0 ? 0xFFE7D3B0 : 0xFF8B5E3C);
        Phone.key(c, "TETRIS", 4, 81, 92, 13, 0xFF7C3AED, () -> { Tetris.start(); page = Page.TETRIS; });
        int y = 98;
        for (int i = Chess.games.size() - 1; i >= 0 && y < 130; i--, y += 15) {
            JsonObject g = Chess.games.get(i).getAsJsonObject();
            long id = g.get("id").getAsLong();
            boolean mine = g.get("mine").getAsBoolean() && g.get("winner").isJsonNull();
            Phone.key(c, Phone.fit(L.t("Schach ", "Chess ") + g.get("other").getAsString(), 88), 4, y, 92, 13,
                    mine ? 0xFF16A34A : 0xFF1E293B, () -> { Chess.open = id; Chess.reset(); page = Page.CHESS; });
        }
        for (int i = games.size() - 1; i >= 0 && y < 155; i--, y += 15) {
            JsonObject g = games.get(i).getAsJsonObject();
            long id = g.get("id").getAsLong();
            boolean mine = g.get("mine").getAsBoolean(), over = !g.get("winner").isJsonNull();
            String label = "UNO #" + id + " " + (over ? L.t("vorbei", "over") : mine ? L.t("Du!", "You!") : "");
            Phone.key(c, Phone.fit(label, 88), 4, y, 92, 13, mine && !over ? 0xFF16A34A : 0xFF1E293B,
                    () -> { open = id; offset = 0; wild = -1; page = Page.PLAY; });
        }
    }

    private static void opponent(Canvas c) {
        c.text(L.t("Gegner waehlen", "Pick opponent"), 4, 18, 0xFFFFFFFF);
        int[] times = {1, 3, 10};
        for (int i = 0; i < 3; i++) {
            int m = times[i];
            Phone.key(c, m + " min", 4 + i * 31, 29, 29, 12, m == minutes ? 0xFF16A34A : 0xFF334155, () -> minutes = m);
        }
        int size = Net.contacts.size();
        if (offset >= size) offset = 0;
        for (int i = offset; i < Math.min(size, offset + 7); i++) {
            Net.Contact p = Net.contacts.get(i);
            Phone.key(c, Phone.fit(p.name(), 88), 4, 45 + (i - offset) * 15, 92, 13, 0xFF1E293B, () -> {
                Chess.create(p.id(), minutes);
                page = Page.MENU;
            });
        }
        if (size > 7) Phone.key(c, "\u25BC", 4, 152, 92, 11, 0xFF334155, () -> offset += 7);
    }

    /** Spielkarte mit weissem Rand und hellem Feld in der Mitte. */
    private static void card(Canvas c, String card, int x, int y, int w, int h, int shade) {
        c.rect(x, y, w, h, 0xFFFFFFFF);
        c.rect(x + 1, y + 1, w - 2, h - 2, shade);
        c.rect(x + 3, y + 4, w - 6, h - 8, 0x40FFFFFF);
        String face = face(card);
        c.text(face, x + (w - Minecraft.getInstance().font.width(face) + 1) / 2, y + (h - 7) / 2, 0xFFFFFFFF);
    }

    private static void invite(Canvas c) {
        c.text(L.t("Mitspieler ", "Players ") + (invited.size() + 1) + "/16", 4, 18, 0xFFFFFFFF);
        int size = Net.contacts.size();
        if (offset >= size) offset = 0;
        for (int i = offset; i < Math.min(size, offset + 7); i++) {
            Net.Contact p = Net.contacts.get(i);
            Phone.key(c, Phone.fit((invited.contains(p.id()) ? "[x] " : "[ ] ") + p.name(), 88), 4, 30 + (i - offset) * 15,
                    92, 13, 0xFF1E293B, () -> {
                        if (!invited.remove(p.id()) && invited.size() < 15) invited.add(p.id());
                    });
        }
        if (size > 7) Phone.key(c, "\u25BC", 4, 137, 92, 11, 0xFF334155, () -> offset += 7);
        Phone.key(c, L.t("Starten", "Start"), 4, 151, 92, 14, 0xFF16A34A, () -> {
            if (invited.isEmpty()) return;
            JsonArray ids = new JsonArray();
            invited.forEach(ids::add);
            JsonObject body = new JsonObject();
            body.add("p_players", ids);
            call("uno_create", body);
            page = Page.MENU;
        });
    }

    static void cross(Canvas c, int x, int y) {
        for (int i = 0; i < 5; i++) {
            c.rect(x + 3 + i, y + 3 + i, 1, 1, 0xFFFFFFFF);
            c.rect(x + 7 - i, y + 3 + i, 1, 1, 0xFFFFFFFF);
        }
    }

    private static int color(char c) {
        return switch (c) {
            case 'r' -> 0xFFDC2626;
            case 'g' -> 0xFF16A34A;
            case 'b' -> 0xFF2563EB;
            case 'y' -> 0xFFCA8A04;
            default -> 0xFF18181B;
        };
    }

    private static String face(String card) {
        return switch (card.charAt(1)) {
            case 'S' -> "\u00D8";
            case 'R' -> "\u21C4";
            case 'D' -> "+2";
            case 'F' -> "+4";
            case 'W' -> "W";
            default -> card.substring(1);
        };
    }

    private static void send(int card, char chosen) {
        JsonObject body = new JsonObject();
        body.addProperty("p_id", open);
        body.addProperty("p_card", card);
        body.addProperty("p_color", String.valueOf(chosen));
        wild = -1;
        call("uno_play", body);
    }

    private static void play(Canvas c) {
        JsonObject g = game();
        if (g == null) {
            Phone.center(c, L.t("Laedt...", "Loading..."), 70, 0xFFFFFFFF);
            return;
        }
        c.text("UNO #" + open, 4, 18, 0xFFFFFFFF);
        Phone.key(c, "", 86, 15, 11, 11, 0xFF52525B, () -> {
            JsonObject body = new JsonObject();
            body.addProperty("p_id", open);
            call("uno_leave", body);
            page = Page.MENU;
        });
        cross(c, 86, 15);
        JsonArray players = g.getAsJsonArray("players");
        for (int i = 0; i < players.size(); i++) { // zwei Spalten, bis 16 Spieler
            JsonObject p = players.get(i).getAsJsonObject();
            String name = p.get("name").getAsString();
            if (name.length() > 9) name = name.substring(0, 9);
            c.small(name + " " + p.get("n").getAsInt(), 4 + (i % 2) * 48, 29 + (i / 2) * 8,
                    p.get("turn").getAsBoolean() ? 0xFFFDE047 : 0xFFD1D5DB);
        }
        String top = g.get("top").getAsString();
        char now = g.get("color").getAsString().charAt(0);
        c.rect(2, 93, Phone.W - 4, 72, 0xFF146C43); // Filz
        card(c, top, 8, 90, 24, 32, color(now));
        if (!g.get("winner").isJsonNull()) {
            Phone.center(c, L.t("Sieger:", "Winner:"), 130, 0xFFFDE047);
            Phone.center(c, g.get("winner").getAsString(), 142, 0xFFFFFFFF);
            return;
        }
        boolean mine = g.get("mine").getAsBoolean();
        if (mine) Phone.key(c, L.t("Ziehen", "Draw"), 40, 100, 54, 14, 0xFF334155, () -> {
            JsonObject body = new JsonObject();
            body.addProperty("p_id", open);
            call("uno_draw", body);
        });
        if (wild >= 0) {
            int i = 0, card = wild;
            for (char chosen : new char[]{'r', 'g', 'b', 'y'}) {
                Phone.key(c, "", 6 + i++ * 23, 130, 20, 26, color(chosen), () -> send(card, chosen));
            }
            Phone.key(c, L.t("Abbrechen", "Cancel"), 6, 160, 88, 12, 0xFF52525B, () -> wild = -1);
            return;
        }
        JsonArray hand = g.getAsJsonArray("hand");
        if (offset >= hand.size()) offset = 0;
        for (int i = offset; i < Math.min(hand.size(), offset + 12); i++) {
            String card = hand.get(i).getAsString();
            int at = i - offset, index = i;
            boolean fits = card.charAt(0) == 'w' || card.charAt(0) == now || card.charAt(1) == top.charAt(1);
            int shade = fits && mine ? color(card.charAt(0)) : (color(card.charAt(0)) & 0xFEFEFE) >> 1 | 0xFF000000;
            Phone.key(c, "", 3 + (at % 6) * 16, 123 + (at / 6) * 21, 14, 19, shade, () -> {
                if (!mine || !fits) return;
                if (card.charAt(0) == 'w') wild = index;
                else send(index, card.charAt(0));
            });
            card(c, card, 3 + (at % 6) * 16, 123 + (at / 6) * 21, 14, 19, shade);
        }
        if (hand.size() > 12) Phone.key(c, L.t("Mehr", "More"), 40, 114, 54, 8, 0xFF334155, () -> offset += 12);
    }
}
