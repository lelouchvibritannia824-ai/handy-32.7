package de.taschenhandy;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

public final class Hud {
    private Hud() {}

    /** Oben links: Titel, Fortschritt und Restzeit. */
    private static void nowPlaying(GuiGraphicsExtractor g, Minecraft mc) {
        long length = Math.max(1, Music.length()), played = Math.max(0, Math.min(length, Music.played()));
        String title = mc.font.plainSubstrByWidth(Music.label(Music.playing), 132);
        long rest = (length - played) / 1000;
        g.fill(4, 4, 150, 38, 0xC0121212);
        g.fill(9, 9, 13, 13, 0xFF1DB954);
        g.text(mc.font, title, 16, 7, 0xFFFFFFFF, false);
        g.fill(9, 20, 145, 23, 0xFF535353);
        g.fill(9, 20, 9 + (int) (136 * played / length), 23, 0xFF1DB954);
        g.text(mc.font, String.format(Locale.ROOT, "%d:%02d", played / 60000, played / 1000 % 60), 9, 27, 0xFFB3B3B3, false);
        String left = String.format(Locale.ROOT, "-%d:%02d", rest / 60, rest % 60);
        g.text(mc.font, left, 145 - mc.font.width(left), 27, 0xFFB3B3B3, false);
    }

    /** Abgerundetes Gehaeuse mit ausgespartem Sucher. */
    private static void ring(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int[] hole, int round, int color) {
        for (int y = y0; y < y1; ) {
            int edge = Math.min(y - y0, y1 - 1 - y), inset = 0;
            if (edge < round) {
                double d = round - edge - 0.5;
                inset = round - (int) Math.sqrt(Math.max(0, round * round - d * d));
            }
            boolean open = y >= hole[1] && y < hole[1] + hole[3];
            int next = y + 1; // gerade Teile in einem Stueck zeichnen
            if (edge >= round) {
                next = y1 - round;
                if (y < hole[1]) next = Math.min(next, hole[1]);
                else if (open) next = Math.min(next, hole[1] + hole[3]);
                next = Math.max(next, y + 1);
            }
            if (open) {
                g.fill(x0 + inset, y, hole[0], next, color);
                g.fill(hole[0] + hole[2], y, x1 - inset, next, color);
            } else g.fill(x0 + inset, y, x1 - inset, next, color);
            y = next;
        }
    }

    /** Eine Stange von der Hand bis in die Klammer am unteren Rand des Handys. */
    private static void stick(GuiGraphicsExtractor g, Minecraft mc, int w, int h, int left, int right, int bottom) {
        float[] a = Phone3D.stick[0], b = Phone3D.stick[1];
        if (a == null || b == null) return;
        double k = h / 2.0 / Math.tan(Math.toRadians(mc.options.fov().get() / Handy.zoom) / 2);
        double ax = w / 2.0 + a[0] * k, ay = h / 2.0 - a[1] * k, bx = w / 2.0 + b[0] * k, by = h / 2.0 - b[1] * k;
        if (by - ay < 1 || ay >= bottom) return;
        int r = Math.max(2, h / 140);
        int ex = (int) Math.max(left + 6 * r, Math.min(right - 6 * r, ax + (bx - ax) * (bottom - ay) / (by - ay)));
        int steps = (int) Math.max(1, Math.max(Math.abs(ex - ax), bottom - ay));
        for (int i = 0; i <= steps; i++) {
            int x = (int) (ax + (ex - ax) * i / steps), y = (int) (ay + (bottom - ay) * i / steps);
            g.fill(x - r, y - r, x + r, y + r, 0xFF52525B);
            g.fill(x - r, y - r, x - r / 2, y + r, 0xFF71717A); // Glanzkante
        }
        g.fill(ex - 2 * r, bottom, ex + 2 * r, bottom + 2 * r, 0xFF3F3F46); // Gelenk
        g.fill(ex - 6 * r, bottom - r, ex + 6 * r, bottom + r / 2, 0xFF18181B); // Schiene
        g.fill(ex - 6 * r, bottom - 3 * r, ex - 5 * r, bottom - r, 0xFF18181B); // Backen
        g.fill(ex + 5 * r, bottom - 3 * r, ex + 6 * r, bottom - r, 0xFF18181B);
    }

    private static void disc(GuiGraphicsExtractor g, float x, float y, float r, int color) {
        for (int row = (int) -r; row < r; row++) {
            int half = (int) Math.sqrt(Math.max(0, r * r - (row + 0.5f) * (row + 0.5f)));
            g.fill(Math.round(x) - half, Math.round(y) + row, Math.round(x) + half, Math.round(y) + row + 1, color);
        }
    }

    private static String notice = "";
    private static long noticeUntil;

    static void notify(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 6000;
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                .forUI(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f));
    }

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Call.hud(g);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (Music.active() && Handy.mode != Handy.Mode.CAMERA && (mc.gui.screen() == null || mc.gui.screen() instanceof PhoneScreen))
            nowPlaying(g, mc);
        if (System.currentTimeMillis() < noticeUntil) {
            int half = mc.font.width(notice) / 2 + 8, mid = g.guiWidth() / 2, y = g.guiHeight() - 78;
            g.fill(mid - half, y, mid + half, y + 15, 0xE0111827);
            g.fill(mid - half, y, mid - half + 2, y + 15, 0xFF22C55E);
            g.text(mc.font, notice, mid - half + 8, y + 4, 0xFFFFFFFF, false);
        }
        if (mc.gui.screen() != null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (Handy.mode == Handy.Mode.CAMERA) {
            // Gehaeuse wie Phone3D.camera: 1.008 Einheiten = Bildschirmhoehe
            float bw = Handy.tall ? 0.27f : 0.56f, bh = Handy.tall ? 0.40f : 0.31f, bt = 0.045f;
            float u = h / 1.008f, cx = w / 2f, cy = h / 2f + 0.03f * u;
            int left = Math.round(cx - bw * u), right = Math.round(cx + bw * u);
            int top = Math.round(cy - bh * u), bottom = Math.round(cy + bh * u);
            if (!mc.options.getCameraType().isFirstPerson() && !Handy.handsInF5) {
                boolean tall = Handy.tall;
                float low = tall ? 0.10f : bt, side = tall ? bt : 2 * bt;
                int x0 = Math.round(cx + (-bw + bt) * u), x1 = Math.round(cx + (bw - side) * u);
                int y0 = Math.round(cy - (bh - bt) * u), y1 = Math.round(cy + (bh - low) * u);
                int depth = Math.max(6, h / 45);
                for (int d = depth; d > 0; d--) { // sichtbare Seitenkanten: das Gehaeuse hat Dicke
                    int shade = d > depth / 2 ? 0xFF0C0C0E : 0xFF161618;
                    g.fill(right, top + d, right + d, bottom + d, shade);
                    g.fill(left + d, bottom, right + d, bottom + d, shade);
                }
                g.fill(left, top, right, y0, 0xFF2A2A2E);
                g.fill(left, y1, right, bottom, 0xFF2A2A2E);
                g.fill(left, y0, x0, y1, 0xFF2A2A2E);
                g.fill(x1, y0, right, y1, 0xFF2A2A2E);
                g.fill(left, top, right, top + 3, 0xFF4A4A52); // Licht von oben links
                g.fill(left, top, left + 3, bottom, 0xFF3A3A40);
                int b = Math.max(4, h / 60); // schraege Innenkante
                for (int d = 0; d < b; d++) {
                    g.fill(x0 + d, y0 + d, x1 - d, y0 + d + 1, 0xFF38383E);
                    g.fill(x0 + d, y1 - d - 1, x1 - d, y1 - d, 0xFF121214);
                    g.fill(x0 + d, y0 + d, x0 + d + 1, y1 - d, 0xFF19191C);
                    g.fill(x1 - d - 1, y0 + d, x1 - d, y1 - d, 0xFF19191C);
                }
                boolean down = System.currentTimeMillis() - Phone3D.pressed < 160;
                float sx = tall ? cx : cx + (bw - bt) * u, sy = tall ? cy + (bh - low / 2) * u : cy;
                disc(g, sx + 3, sy + 3, 0.040f * u, 0x90000000);
                disc(g, sx, sy, 0.040f * u, 0xFFF4F4F5);
                disc(g, sx, sy, 0.033f * u, 0xFF2A2A2E);
                disc(g, sx, sy, (down ? 0.023f : 0.027f) * u, Handy.videoMode ? 0xFFEF4444 : 0xFFFFFFFF);
                if (tall) {
                    disc(g, cx, cy - (bh - bt / 2) * u, 0.012f * u, 0xFF9CA3AF);
                    g.fill(right, Math.round(cy - (bh - 0.1f) * u), right + Math.round(0.02f * u),
                            Math.round(cy - (bh - 0.2f) * u), 0xFF9CA3AF);
                } else {
                    disc(g, cx - (bw - bt / 2) * u, cy, 0.012f * u, 0xFF9CA3AF);
                    g.fill(Math.round(cx + (bw - 0.2f) * u), top - Math.round(0.02f * u), Math.round(cx + (bw - 0.1f) * u), top,
                            0xFF9CA3AF);
                }
                // FOTO / VIDEO auf dem Gehaeuse
                int ly = Math.round(cy + (bh - (Handy.tall ? 0.10f : bt) / 2) * u) - 4;
                float lx = Handy.tall ? 0.14f : 0.07f;
                g.centeredText(mc.font, L.t("FOTO", "PHOTO"), Math.round(cx - lx * u), ly, Handy.videoMode ? 0xFFA1A1AA : 0xFFFDE047);
                g.centeredText(mc.font, "VIDEO", Math.round(cx + lx * u), ly, Handy.videoMode ? 0xFFFDE047 : 0xFFA1A1AA);
            }
            if (mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT)
                stick(g, mc, w, h, left, right, bottom);
            String shot = TaschenhandyClient.photo.isUnbound() ? L.t("Mittelklick", "Middle click")
                    : TaschenhandyClient.photo.getTranslatedKeyMessage().getString();
            String[][] keys = {{shot, L.t("Ausloesen", "Shoot")}, {L.t("Linksklick", "Left"), L.t("Modus", "Mode")},
                    {L.t("Rad", "Wheel"), String.format(Locale.GERMANY, "%.1fx", Handy.zoom)},
                    {TaschenhandyClient.rotate.getTranslatedKeyMessage().getString(), L.t("Drehen", "Rotate")}, {"F5", "Selfie"}};
            int total = 0;
            for (String[] k : keys) total += mc.font.width(k[0]) + mc.font.width(k[1]) + 18;
            int x = (w - total) / 2, y = Math.max(4, top - 18);
            g.fill(x - 5, y - 2, x + total, y + 13, 0xC0101012);
            for (String[] k : keys) {
                int kw = mc.font.width(k[0]);
                g.fill(x - 2, y, x + kw + 2, y + 11, 0xFFE4E4E7);
                g.text(mc.font, k[0], x, y + 2, 0xFF18181B, false);
                g.text(mc.font, k[1], x + kw + 5, y + 2, 0xFFFFFFFF, false);
                x += kw + mc.font.width(k[1]) + 18;
            }
            if (Video.recording()) g.centeredText(mc.font, "REC", w / 2, 22, 0xFFEF4444);
        } else if (Handy.mode == Handy.Mode.CLOSED && Net.call != null && Net.call.incoming()) {
            g.centeredText(mc.font, L.t("Anruf von ", "Call from ") + Net.call.name() + L.t(" - Z druecken", " - press Z"), w / 2, 12, 0xFFFDE047);
        }
    }
}
