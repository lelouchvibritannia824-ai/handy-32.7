package de.taschenhandy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Schach gegen einen Kontakt. Die Zugregeln stehen hier, der Server merkt sich Brett und Reihenfolge. */
final class Chess {
    static JsonArray games = new JsonArray();
    static long open;
    private static int from = -1;
    private static boolean busy;

    // Figuren als kleine Pixelbilder (7x8): Bauer, Turm, Springer, Laeufer, Dame, Koenig
    private static final String TYPES = "prnbqk";
    private static final String[][] SHAPES = {
            {".........","...###...","..#####..","..#####..","...###...","...###...","..#####..","..#####..",".#######.","#########"},
            {".........","##.###.##","#########",".#######.","..#####..","..#####..","..#####..",".#######.","#########","#########"},
            {"...#.#...","...####..","..######.",".##.####.","########.","###.####.","....####.","...####..","..######.",".########"},
            {"....#....","...###...","..##.##..",".##.####.",".#######.","..#####..","...###...","..#####..",".#######.","#########"},
            {"#...#...#","##..#..##",".#.###.#.",".##.#.##.",".#######.","..#####..","..#####..",".#######.","..#####..","#########"},
            {"....#....","..#####..","....#....",".##.#.##.","#########","#########",".#######.","..#####..",".#######.","#########"}};

    private Chess() {}

    static void reset() { from = -1; }

    static void refresh() {
        if (busy || !Net.linked()) return;
        busy = true;
        Net.rpc("chess_list", new JsonObject(), (status, res) -> {
            busy = false;
            if (status == 200 && res.isJsonArray()) {
                games = res.getAsJsonArray();
                fetched = System.currentTimeMillis();
                for (JsonElement e : games) {
                    JsonObject g = e.getAsJsonObject();
                    hear(g.get("id").getAsLong(), g.get("board").getAsString(),
                            g.get("winner").isJsonNull() ? null : g.get("winner").getAsString());
                }
            }
            else if (status == 404) Net.note = L.t("update31.sql fehlt", "update31.sql missing");
        });
    }

    private static void call(String function, JsonObject body) {
        Net.rpc(function, body, (status, res) -> {
            Net.note = status == 200 || status == 204 ? "" : status == 404 ? L.t("update31.sql fehlt", "update31.sql missing")
                    : L.t("Geht nicht", "Not possible");
            busy = false;
            refresh();
        });
    }

    static void create(String other, int minutes) {
        JsonObject body = new JsonObject();
        body.addProperty("p_other", other);
        body.addProperty("p_min", minutes);
        call("chess_create", body);
    }

    private static JsonObject game() {
        for (JsonElement e : games)
            if (e.getAsJsonObject().get("id").getAsLong() == open) return e.getAsJsonObject();
        return null;
    }

    static void draw(Canvas c) {
        JsonObject g = game();
        if (g == null) {
            Phone.center(c, L.t("Laedt...", "Loading..."), 70, 0xFFFFFFFF);
            return;
        }
        boolean white = g.get("white").getAsBoolean(), mine = g.get("mine").getAsBoolean();
        char[] board = g.get("board").getAsString().toCharArray();
        String meta = g.get("meta").getAsString();
        boolean over = !g.get("winner").isJsonNull();
        c.text(Phone.fit(g.get("other").getAsString(), 56), 3, 17, 0xFFFFFFFF);
        Phone.key(c, "", 86, 15, 11, 11, 0xFF52525B, () -> {
            JsonObject body = new JsonObject();
            body.addProperty("p_id", open);
            call("chess_leave", body);
            Games.reset();
        });
        Games.cross(c, 86, 15);
        // Uhren: nur die Seite am Zug laeuft
        long mineMs = g.get("my_ms").getAsLong(), otherMs = g.get("other_ms").getAsLong();
        if (!over && g.get("running").getAsBoolean()) {
            long gone = System.currentTimeMillis() - fetched;
            if (mine) mineMs -= gone;
            else otherMs -= gone;
        }
        if (!over && (mineMs <= 0 || otherMs <= 0) && System.currentTimeMillis() - fetched > 500) {
            JsonObject body = new JsonObject();
            body.addProperty("p_id", open);
            fetched = System.currentTimeMillis();
            call("chess_flag", body);
        }
        c.text(clock(otherMs), 62, 17, mine ? 0xFF9CA3AF : 0xFFFDE047);
        StringBuilder myLost = new StringBuilder(), otherLost = new StringBuilder();
        int myValue = taken(board, white, myLost), otherValue = taken(board, !white, otherLost);
        row(c, myLost.toString(), white, 27, otherValue - myValue);
        row(c, otherLost.toString(), !white, 138, myValue - otherValue);
        String result = !over ? "" : g.get("result").isJsonNull() ? "mate" : g.get("result").getAsString();
        String status = over ? result.equals("draw") ? L.t("Remis", "Draw")
                : (result.equals("time") ? L.t("Zeit! ", "Time! ") : "Checkmate! ") + g.get("winner").getAsString()
                : mine ? check(board, white) ? L.t("Schach! Du", "Check! You") : L.t("Du bist dran", "Your turn")
                : L.t("Warten...", "Waiting...");
        c.text(clock(mineMs), 3, 150, mine && !over ? 0xFFFDE047 : 0xFF9CA3AF);
        c.small(Phone.fit(status, 90), 3, 162, mine || over ? 0xFFFDE047 : 0xFFD1D5DB);
        String[] parts = meta.split(":");
        int last0 = parts.length > 3 ? Integer.parseInt(parts[2]) : -1, last1 = parts.length > 3 ? Integer.parseInt(parts[3]) : -1;
        List<Integer> targets = from >= 0 && mine && !over ? moves(board, meta, from) : List.of();
        for (int shown = 0; shown < 64; shown++) {
            int sq = white ? shown : 63 - shown; // eigene Seite unten
            int x = 2 + (shown % 8) * 12, y = 39 + (shown / 8) * 12;
            boolean light = (sq / 8 + sq % 8) % 2 == 0;
            int color = sq == from ? 0xFF38BDF8 : sq == last0 || sq == last1 ? light ? 0xFFF5F682 : 0xFFB9CA43
                    : light ? 0xFFEBECD0 : 0xFF739552;
            Phone.key(c, "", x, y, 12, 12, color, () -> click(sq, white, mine && !over));
            if (board[sq] != '.') piece(c, board[sq], x + 1, y + 1);
            if (targets.contains(sq)) c.rect(x + 4, y + 4, 4, 4, 0x90111111);
        }
    }

    private static void row(Canvas c, String lost, boolean white, int y, int lead) {
        for (int i = 0; i < lost.length(); i++) {
            // kleine Silhouette (halbe Groesse)
            String[] shape = SHAPES[TYPES.indexOf(Character.toLowerCase(lost.charAt(i)))];
            for (int r = 0; r < 10; r += 2)
                for (int k = 0; k < 9; k += 2)
                    if (shape[r].charAt(k) == '#') c.rect(3 + i * 5 + k / 2, y + 2 + r / 2, 1, 1, white ? 0xFFFFFFFF : 0xFF0A0A0A);
        }
        if (lead > 0) c.small("+" + lead, 6 + lost.length() * 5, y + 2, 0xFF4ADE80);
    }

    private static void piece(Canvas c, char piece, int x, int y) {
        String[] shape = SHAPES[TYPES.indexOf(Character.toLowerCase(piece))];
        boolean white = Character.isUpperCase(piece);
        int edge = white ? 0xFF27272A : 0xFFD4D4D8;
        for (int r = 0; r < 10; r++) // Rand, dann Flaeche mit Schatten rechts
            for (int k = 0; k < 9; k++)
                if (shape[r].charAt(k) == '#') c.rect(x + k - 1, y + r - 1, 3, 3, edge);
        for (int r = 0; r < 10; r++)
            for (int k = 0; k < 9; k++) {
                if (shape[r].charAt(k) != '#') continue;
                boolean right = k == 8 || shape[r].charAt(k + 1) != '#';
                c.rect(x + k, y + r, 1, 1, white ? right ? 0xFFD6D3D1 : 0xFFFFFFFF : right ? 0xFF18181B : 0xFF3F3F46);
            }
    }

    /** Geschlagene Figuren der Farbe als kleine Punkte-Liste; gibt ihren Wert zurueck. */
    private static int taken(char[] board, boolean white, StringBuilder out) {
        String types = "qrbnp";
        int[] start = {1, 2, 2, 2, 8}, value = {9, 5, 3, 3, 1};
        int sum = 0;
        for (int t = 0; t < 5; t++) {
            char want = white ? Character.toUpperCase(types.charAt(t)) : types.charAt(t);
            int left = 0;
            for (char p : board) if (p == want) left++;
            for (int i = left; i < start[t]; i++) out.append(Character.toUpperCase(types.charAt(t) == 'n' ? 'n' : types.charAt(t)));
            sum += left * value[t];
        }
        return sum;
    }

    private static String clock(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    private static void sound(net.minecraft.sounds.SoundEvent event, float pitch) {
        net.minecraft.client.Minecraft.getInstance().getSoundManager()
                .play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(event, pitch));
    }

    private static final java.util.Map<Long, String> seen = new java.util.HashMap<>();
    private static long fetched;

    private static int count(String board) {
        int n = 0;
        for (char p : board.toCharArray()) if (p != '.') n++;
        return n;
    }

    /** Klang zum neuen Brett: Zug, Schlagen, Schach, Matt. */
    private static void hear(long id, String board, String end) {
        String state = board + (end == null ? "" : "!" + end), old = seen.put(id, state);
        if (old == null || old.equals(state)) return;
        char[] now = board.toCharArray();
        if (end != null) sound(net.minecraft.sounds.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        else if (check(now, true) || check(now, false)) sound(net.minecraft.sounds.SoundEvents.ARROW_HIT_PLAYER, 1f);
        else if (count(board) < count(old.substring(0, 64))) sound(net.minecraft.sounds.SoundEvents.WOOD_BREAK, 1.2f);
        else sound(net.minecraft.sounds.SoundEvents.WOOD_PLACE, 1.5f);
    }

    private static void click(int sq, boolean white, boolean may) {
        JsonObject g = game();
        if (!may || g == null) return;
        String old = g.get("board").getAsString(), meta = g.get("meta").getAsString();
        char[] board = old.toCharArray();
        if (board[sq] != '.' && Character.isUpperCase(board[sq]) == white) {
            from = sq;
            return;
        }
        if (from < 0 || !moves(board, meta, from).contains(sq)) return;
        int ep = Integer.parseInt(meta.split(":")[1]);
        String rights = meta.substring(0, meta.indexOf(':'));
        int origin = from;
        char piece = Character.toLowerCase(board[from]);
        int next = piece == 'p' && Math.abs(sq - from) == 16 ? (sq + from) / 2 : -1;
        apply(board, from, sq, ep);
        for (int corner : new int[]{from, sq}) { // Rochaderecht verfaellt
            if (corner == 60) rights = rights.replace("K", "").replace("Q", "");
            if (corner == 4) rights = rights.replace("k", "").replace("q", "");
            if (corner == 63) rights = rights.replace("K", "");
            if (corner == 56) rights = rights.replace("Q", "");
            if (corner == 7) rights = rights.replace("k", "");
            if (corner == 0) rights = rights.replace("q", "");
        }
        from = -1;
        String nextMeta = rights + ":" + next + ":" + origin + ":" + sq;
        boolean stuck = true;
        for (int i = 0; i < 64 && stuck; i++)
            if (board[i] != '.' && Character.isUpperCase(board[i]) != white) stuck = moves(board, nextMeta, i).isEmpty();
        JsonObject body = new JsonObject();
        body.addProperty("p_id", open);
        body.addProperty("p_old", old);
        body.addProperty("p_board", new String(board));
        body.addProperty("p_meta", nextMeta);
        if (stuck) body.addProperty("p_end", check(board, !white) ? "win" : "draw");
        else body.add("p_end", JsonNull.INSTANCE);
        g.addProperty("board", new String(board)); // sofort zeigen
        g.addProperty("meta", nextMeta);
        hear(open, new String(board), stuck ? "x" : null);
        g.addProperty("mine", false);
        call("chess_move", body);
    }

    private static void apply(char[] board, int a, int b, int ep) {
        char piece = board[a];
        if (Character.toLowerCase(piece) == 'p' && b == ep) board[b + (piece == 'P' ? 8 : -8)] = '.';
        if (Character.toLowerCase(piece) == 'k' && Math.abs(b - a) == 2) { // Rochade: Turm mitnehmen
            int rook = b > a ? a + 3 : a - 4;
            board[(a + b) / 2] = board[rook];
            board[rook] = '.';
        }
        board[b] = piece == 'P' && b < 8 ? 'Q' : piece == 'p' && b >= 56 ? 'q' : piece;
        board[a] = '.';
    }

    /** Alle erlaubten Zielfelder (ohne den eigenen Koenig ins Schach zu stellen). */
    private static List<Integer> moves(char[] board, String meta, int a) {
        List<Integer> out = new ArrayList<>();
        if (board[a] == '.') return out;
        boolean white = Character.isUpperCase(board[a]);
        int ep = Integer.parseInt(meta.split(":")[1]);
        for (int b = 0; b < 64; b++) {
            if (b == a || board[b] != '.' && Character.isUpperCase(board[b]) == white) continue;
            boolean ok = reaches(board, a, b, ep);
            if (!ok && Character.toLowerCase(board[a]) == 'k') ok = castle(board, meta, a, b, white);
            if (!ok) continue;
            char[] copy = board.clone();
            apply(copy, a, b, ep);
            if (!check(copy, white)) out.add(b);
        }
        return out;
    }

    private static boolean reaches(char[] board, int a, int b, int ep) {
        int dr = b / 8 - a / 8, dc = b % 8 - a % 8, r = Math.abs(dr), k = Math.abs(dc);
        boolean white = Character.isUpperCase(board[a]);
        return switch (Character.toLowerCase(board[a])) {
            case 'p' -> {
                int ahead = white ? -1 : 1;
                if (dc == 0 && board[b] == '.')
                    yield dr == ahead || dr == 2 * ahead && a / 8 == (white ? 6 : 1) && board[a + 8 * ahead] == '.';
                yield k == 1 && dr == ahead && (board[b] != '.' || b == ep);
            }
            case 'n' -> r * k == 2;
            case 'b' -> r == k && clear(board, a, b);
            case 'r' -> (r == 0 || k == 0) && clear(board, a, b);
            case 'q' -> (r == k || r == 0 || k == 0) && clear(board, a, b);
            default -> r <= 1 && k <= 1;
        };
    }

    private static boolean clear(char[] board, int a, int b) {
        int step = Integer.signum(b / 8 - a / 8) * 8 + Integer.signum(b % 8 - a % 8);
        for (int i = a + step; i != b; i += step) if (board[i] != '.') return false;
        return true;
    }

    private static boolean castle(char[] board, String meta, int a, int b, boolean white) {
        if (a != (white ? 60 : 4) || Math.abs(b - a) != 2) return false;
        String right = b > a ? "K" : "Q";
        if (!meta.substring(0, meta.indexOf(':')).contains(white ? right : right.toLowerCase())) return false;
        int rook = b > a ? a + 3 : a - 4;
        if (board[rook] != (white ? 'R' : 'r') || !clear(board, a, rook) || check(board, white)) return false;
        char[] copy = board.clone(); // Koenig darf nicht durchs Schach ziehen
        apply(copy, a, (a + b) / 2, -1);
        return !check(copy, white);
    }

    private static boolean check(char[] board, boolean white) {
        int king = -1;
        for (int i = 0; i < 64; i++) if (board[i] == (white ? 'K' : 'k')) king = i;
        if (king < 0) return false;
        for (int i = 0; i < 64; i++)
            if (board[i] != '.' && Character.isUpperCase(board[i]) != white && reaches(board, i, king, -1)) return true;
        return false;
    }
}
