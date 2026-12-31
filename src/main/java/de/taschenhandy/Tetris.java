package de.taschenhandy;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/** Tetris allein auf Highscore. Pfeiltasten oder die Knoepfe. */
final class Tetris {
    private static final int W = 10, H = 20;
    // je Stein 4 Felder in einem 4x4-Kasten (x + 4*y)
    private static final int[][] SHAPES = {{4, 5, 6, 7}, {1, 2, 5, 6}, {1, 4, 5, 6}, {1, 2, 4, 5}, {0, 1, 5, 6},
            {0, 4, 5, 6}, {2, 4, 5, 6}};
    private static final int[] COLORS = {0xFF22D3EE, 0xFFFACC15, 0xFFA855F7, 0xFF22C55E, 0xFFEF4444, 0xFF3B82F6,
            0xFFF97316};
    private static final Random random = new Random();
    private static final int[][] field = new int[H][W];
    private static int[] piece;
    private static int kind, next, px, py, score, lines, ticks, best = -1;
    private static boolean over;

    private Tetris() {}

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("taschenhandy-tetris.txt"); }

    static void start() {
        if (best < 0) {
            try {
                best = Integer.parseInt(Files.readString(file()).trim());
            } catch (IOException | NumberFormatException e) {
                best = 0;
            }
        }
        for (int[] row : field) java.util.Arrays.fill(row, 0);
        score = lines = ticks = 0;
        over = false;
        next = random.nextInt(7);
        spawn();
    }

    private static void spawn() {
        kind = next;
        next = random.nextInt(7);
        piece = SHAPES[kind].clone();
        px = 3;
        py = 0;
        if (!fits(piece, px, py)) {
            over = true;
            if (score > best) {
                best = score;
                try {
                    Files.writeString(file(), String.valueOf(best));
                } catch (IOException e) {
                    System.err.println("Taschenhandy: " + e);
                }
            }
        }
    }

    private static boolean fits(int[] cells, int x, int y) {
        for (int cell : cells) {
            int cx = x + cell % 4, cy = y + cell / 4;
            if (cx < 0 || cx >= W || cy >= H || cy >= 0 && field[cy][cx] != 0) return false;
        }
        return true;
    }

    static void tick() {
        if (over || piece == null) return;
        if (++ticks >= Math.max(3, 12 - lines / 8)) {
            ticks = 0;
            down();
        }
    }

    private static void move(int step) {
        if (!over && fits(piece, px + step, py)) px += step;
    }

    private static void turn() {
        if (over || kind == 1) return;
        int size = kind == 0 ? 4 : 3;
        int[] turned = new int[4];
        for (int i = 0; i < 4; i++) turned[i] = size - 1 - piece[i] / 4 + 4 * (piece[i] % 4);
        for (int kick : new int[]{0, -1, 1, -2, 2})
            if (fits(turned, px + kick, py)) {
                piece = turned;
                px += kick;
                return;
            }
    }

    private static boolean down() {
        if (over) return false;
        if (fits(piece, px, py + 1)) {
            py++;
            return true;
        }
        for (int cell : piece) if (py + cell / 4 >= 0) field[py + cell / 4][px + cell % 4] = COLORS[kind];
        int cleared = 0;
        for (int y = H - 1; y >= 0; y--) {
            boolean full = true;
            for (int v : field[y]) full &= v != 0;
            if (!full) continue;
            for (int k = y; k > 0; k--) field[k] = field[k - 1].clone();
            field[0] = new int[W];
            cleared++;
            y++;
        }
        lines += cleared;
        score += new int[]{0, 100, 300, 500, 800}[cleared];
        spawn();
        return false;
    }

    private static void drop() {
        while (down()) score += 2;
    }

    static boolean key(int code) {
        if (code == InputConstants.KEY_LEFT) move(-1);
        else if (code == InputConstants.KEY_RIGHT) move(1);
        else if (code == InputConstants.KEY_UP) turn();
        else if (code == InputConstants.KEY_DOWN) down();
        else if (code == InputConstants.KEY_SPACE) drop();
        else return false;
        return true;
    }

    static void draw(Canvas c) {
        c.rect(0, 14, Phone.W, Phone.H - 14, 0xFF111027);
        c.rect(3, 17, W * 7 + 2, H * 7 + 2, 0xFF4C1D95);
        c.rect(4, 18, W * 7, H * 7, 0xFF09090B);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) if (field[y][x] != 0) block(c, x, y, field[y][x]);
        if (!over && piece != null) for (int cell : piece) block(c, px + cell % 4, py + cell / 4, COLORS[kind]);
        c.small("SCORE", 76, 20, 0xFFA5B4FC);
        c.small(String.valueOf(score), 76, 29, 0xFFFFFFFF);
        c.small("BEST", 76, 42, 0xFFA5B4FC);
        c.small(String.valueOf(Math.max(best, score)), 76, 51, 0xFFFDE047);
        c.small("NEXT", 76, 66, 0xFFA5B4FC);
        for (int cell : SHAPES[next]) c.rect(77 + cell % 4 * 5, 76 + cell / 4 * 5, 4, 4, COLORS[next]);
        if (over) {
            c.rect(6, 70, 66, 34, 0xE0000000);
            c.text("Game over", 13, 74, 0xFFEF4444);
            Phone.key(c, L.t("Neu", "Again"), 14, 88, 50, 13, 0xFF16A34A, Tetris::start);
        }
        Phone.key(c, "<", 3, 161, 22, 13, 0xFF334155, () -> move(-1));
        Phone.key(c, "O", 27, 161, 22, 13, 0xFF7C3AED, Tetris::turn);
        Phone.key(c, ">", 51, 161, 22, 13, 0xFF334155, () -> move(1));
        Phone.key(c, "v", 75, 161, 22, 13, 0xFF334155, Tetris::drop);
    }

    private static void block(Canvas c, int x, int y, int color) {
        if (y < 0) return;
        c.rect(4 + x * 7, 18 + y * 7, 7, 7, color);
        c.rect(5 + x * 7, 19 + y * 7, 5, 1, 0x80FFFFFF);
        c.rect(5 + x * 7, 23 + y * 7, 5, 1, 0x60000000);
    }
}
