package de.taschenhandy;

import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Nachschlagewerk mit Symbolen: Braukunst als Karten, Verzaubern als Ausruestungs-Raster. */
final class Knowledge {
    private static int page, top, gear = -1; // 0 = Auswahl, 1 = Brauen, 2 = Verzaubern

    // Symbol ; Name ; Zutat
    private static final String[] BREWING = {
            "nether_wart;Awkward;Water + wart", "glistering_melon_slice;Healing;Glist. melon",
            "ghast_tear;Regeneration;Ghast tear", "blaze_powder;Strength;Blaze powder", "sugar;Swiftness;Sugar",
            "magma_cream;Fire Resist;Magma cream", "golden_carrot;Night Vision;Gold carrot",
            "pufferfish;Water Breath;Pufferfish", "rabbit_foot;Leaping;Rabbit foot",
            "phantom_membrane;Slow Falling;Membrane", "spider_eye;Poison;Spider eye",
            "turtle_helmet;Turtle Master;Turtle shell", "breeze_rod;Wind Charged;Breeze rod",
            "!cobweb;Weaving;Cobweb", "!slime_block;Oozing;Slime block", "!stone;Infestation;Stone",
            "fermented_spider_eye;Weakness;Water+f.eye", "fermented_spider_eye;Slowness;Swift+f.eye",
            "fermented_spider_eye;Harming;Poison+f.eye", "fermented_spider_eye;Invisibility;Night v.+f.eye",
            "redstone;Longer;Redstone", "glowstone_dust;Stronger;Glowstone", "gunpowder;Splash;Gunpowder",
            "dragon_breath;Lingering;Splash+breath"};

    // Symbol ; Name ; Kosten ; Verzauberungen ; Schritte
    private static final String[] GEAR = {
            "netherite_helmet;Helmet;27;Protection IV,Respiration III,Aqua Affinity,Unbreaking III,Mending;Helmet + Resp,Prot + Aqua,Unbr + Mend,(1) + (2),(4) + (3)",
            "netherite_chestplate;Chestplate;13;Protection IV,Unbreaking III,Mending;Chest + Prot,Unbr + Mend,(1) + (2)",
            "netherite_leggings;Leggings;29;Protection IV,Swift Sneak III,Unbreaking III,Mending;Legs + Sneak,Prot + Unbr,(1) + (2),(3) + Mend",
            "netherite_boots;Boots;30;Protection IV,Feather Fall IV,Depth Str. III,Unbreaking III,Mending;Boots + Depth,Prot + Unbr,Feath. + Mend,(1) + (2),(4) + (3)",
            "netherite_sword;Sword;45;Sharpness V,Fire Aspect II,Looting III,Sweeping III,Unbreaking III,Mending;Sword + Sweep,Loot + Sharp,Fire + Unbr,(1) + (2),(3) + Mend,(4) + (5)",
            "netherite_axe;Axe;22;Sharpness V,Efficiency V,Unbreaking III,Mending;Axe + Eff,Sharp + Mend,(1) + (2),(3) + Unbr",
            "netherite_pickaxe;Pickaxe;23;Efficiency V,Fortune III,(or Silk Touch),Unbreaking III,Mending;Pick + Fort,Eff + Mend,(1) + (2),(3) + Unbr",
            "netherite_shovel;Shovel;23;Efficiency V,Fortune III,(or Silk Touch),Unbreaking III,Mending;Shovel + Fort,Eff + Mend,(1) + (2),(3) + Unbr",
            "mace;Mace;31;Density V,Wind Burst III,Fire Aspect II,Unbreaking III,Mending;Mace + Wind,Dens. + Unbr,Fire + Mend,(1) + (2),(4) + (3)",
            "netherite_spear;Spear;-;Sharpness V,Lunge III,Fire Aspect II,Looting III,Unbreaking III,Mending;Spear + Loot,Sharp + Lunge,Fire + Unbr,(1) + (2),(3) + Mend,(4) + (5)",
            "bow;Bow;29;Power V,Flame,Punch II,Unbreaking III,Infinity,(or Mending);Bow + Power,Punch + Unbr,Infin. + Flame,(1) + (2),(4) + (3)",
            "crossbow_standby;Crossbow;-;Quick Charge III,Multishot,(or Piercing),Unbreaking III,Mending;Bow + Quick,Multi + Unbr,(1) + (2),(3) + Mend",
            "trident;Trident;-;Loyalty III,Impaling V,Channeling,Unbreaking III,Mending;Trid. + Impal,Loyal + Unbr,Chann. + Mend,(1) + (2),(4) + (3)",
            "elytra;Elytra;6;Unbreaking III,Mending;Elytra + Unbr,(1) + Mend"};

    private Knowledge() {}

    static void reset() { page = top = 0; gear = -1; }
    static boolean reading() { return page == 1 || gear >= 0; }
    static void scroll(int step) { top = Math.max(0, top + step); }

    static boolean back() {
        if (page == 0) return false;
        if (gear >= 0) {
            gear = -1;
            top = 0;
        } else reset();
        return true;
    }

    private static void icon(Canvas c, String name, int x, int y, int size) {
        String path = name.startsWith("!") ? "textures/block/" + name.substring(1) : "textures/item/" + name;
        c.image(Identifier.withDefaultNamespace(path + ".png"), x, y, size, size);
    }

    static void draw(Canvas c) {
        c.rect(0, 14, Phone.W, Phone.H - 14, 0xFF14110F);
        if (page == 0) {
            Phone.center(c, "Knowledge", 18, 0xFFFDE047);
            tile(c, 1, L.t("Brauen", "Brewing"), "brewing_stand", 32, 0xFF7C3AED);
            tile(c, 2, L.t("Verzaubern", "Enchanting"), "enchanted_book", 92, 0xFF0D9488);
        } else if (page == 1) brewing(c);
        else if (gear < 0) grid(c);
        else detail(c);
    }

    private static void arrows(Canvas c, int step) {
        Phone.key(c, "\u25B2", 4, 162, 44, 11, 0xFF334155, () -> scroll(-step));
        Phone.key(c, "\u25BC", 52, 162, 44, 11, 0xFF334155, () -> scroll(step));
    }

    private static final String[] TABS = {"Basis", "+", "-", "Mod"};
    private static int tab;

    private static void brewing(Canvas c) {
        int[] from = {0, 1, 16, 20}, to = {1, 16, 20, 24};
        int[] colors = {0xFF2563EB, 0xFF16A34A, 0xFFDC2626, 0xFFD97706};
        for (int i = 0; i < 4; i++) {
            int t = i;
            Phone.key(c, TABS[i], 2 + i * 24, 16, 22, 13, i == tab ? colors[i] : 0xFF27221E,
                    () -> { tab = t; top = 0; });
        }
        String[] head = {L.t("Zuerst: Wasser + Warze", "First: water + wart"), L.t("In Awkward-Trank", "Into awkward potion"),
                L.t("Mit ferm. Auge", "With fermented eye"), L.t("Verbessern", "Upgrades")};
        c.small(head[tab], 4, 33, colors[tab]);
        int size = to[tab] - from[tab];
        top = Math.max(0, Math.min(top, size - 5));
        for (int i = top; i < Math.min(size, top + 5); i++) {
            String[] p = BREWING[from[tab] + i].split(";");
            int y = 41 + (i - top) * 24;
            c.rect(3, y, Phone.W - 6, 22, 0xFF27221E);
            c.rect(3, y, 2, 22, colors[tab]);
            icon(c, p[0], 7, y + 3, 16);
            c.text(Phone.fit(p[1], 68), 26, y + 2, 0xFFFFFFFF);
            c.small(p[2], 26, y + 13, 0xFFA8A29E);
        }
        if (size > 5) arrows(c, 5);
    }

    private static void grid(Canvas c) {
        c.rect(0, 14, Phone.W, 13, 0xFF0D9488);
        Phone.center(c, L.t("Verzaubern", "Enchanting"), 17, 0xFFFFFFFF);
        for (int i = 0; i < GEAR.length; i++) {
            String[] g = GEAR[i].split(";");
            int x = 5 + (i % 3) * 31, y = 30 + (i / 3) * 28, index = i;
            Phone.key(c, "", x, y, 28, 25, 0xFF27221E, () -> { gear = index; top = 0; });
            icon(c, g[0], x + 6, y + 4, 16);
        }
    }

    private static void detail(Canvas c) {
        String[] g = GEAR[gear].split(";", -1);
        c.rect(3, 16, Phone.W - 6, 24, 0xFF27221E);
        icon(c, g[0], 6, 20, 16);
        c.text(Phone.fit(g[1], 68), 26, 19, 0xFFFDE047);
        if (!g[2].equals("-")) c.small("Max: " + g[2] + " levels", 26, 30, 0xFF4ADE80);
        List<String[]> lines = new ArrayList<>(); // Art, Text
        for (String e : g[3].split(",")) {
            String kind = "e";
            for (String part : Phone.wrap(e, 76)) {
                lines.add(new String[]{kind, part});
                kind = "c"; // Fortsetzung ohne Buch
            }
        }
        if (!g[4].isEmpty()) {
            lines.add(new String[]{"h", L.t("Reihenfolge", "Order")});
            int n = 1;
            for (String s : g[4].split(",")) lines.add(new String[]{String.valueOf(n++), s});
        }
        top = Math.max(0, Math.min(top, lines.size() - 9));
        for (int i = top; i < Math.min(lines.size(), top + 9); i++) {
            String[] line = lines.get(i);
            int y = 43 + (i - top) * 13;
            if (line[0].equals("h")) {
                c.text(line[1], 4, y + 2, 0xFF38BDF8);
                continue;
            }
            boolean ench = line[0].equals("e") || line[0].equals("c");
            c.rect(3, y, Phone.W - 6, 12, ench ? 0xFF3B2A5C : 0xFF27221E);
            if (line[0].equals("e")) icon(c, "enchanted_book", 4, y + 1, 10);
            else if (!ench) c.text(line[0], 6, y + 2, 0xFFFDE047);
            c.text(Phone.fit(line[1], 78), 16, y + 2, 0xFFFFFFFF);
        }
        if (lines.size() > 9) arrows(c, 4);
    }

    private static void tile(Canvas c, int target, String name, String item, int y, int color) {
        Phone.key(c, "", 8, y, 84, 52, color, () -> { page = target; top = 0; });
        icon(c, item, 34, y + 4, 32);
        Phone.center(c, name, y + 40, 0xFFFFFFFF);
    }
}
