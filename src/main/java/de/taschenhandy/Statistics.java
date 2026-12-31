package de.taschenhandy;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;

/** Statistiken der aktuellen Welt bzw. des Servers, so wie Minecraft selbst sie zaehlt. */
public final class Statistics {
    private static long asked;

    private Statistics() {}

    private static int custom(Identifier id) {
        return Minecraft.getInstance().player.getStats().getValue(Stats.CUSTOM.get(id));
    }

    public static String place() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCurrentServer() != null) return mc.getCurrentServer().ip;
        if (mc.getSingleplayerServer() != null) return mc.getSingleplayerServer().getWorldData().getLevelName();
        return L.t("Diese Welt", "This world");
    }

    /** Zeilen als {Bezeichnung, Wert}. */
    public static List<String[]> lines() {
        Minecraft mc = Minecraft.getInstance();
        List<String[]> list = new ArrayList<>();
        if (mc.player == null || mc.getConnection() == null) return list;
        if (System.currentTimeMillis() - asked > 5000) { // der Server schickt sie nur auf Anfrage
            asked = System.currentTimeMillis();
            mc.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
        }
        int minutes = custom(Stats.PLAY_TIME) / 1200;
        long walked = (long) custom(Stats.WALK_ONE_CM) + custom(Stats.SPRINT_ONE_CM);
        long mined = 0;
        for (Block block : BuiltInRegistries.BLOCK) mined += mc.player.getStats().getValue(Stats.BLOCK_MINED, block);
        list.add(new String[]{L.t("Spielzeit", "Playtime"), minutes / 60 + "h " + minutes % 60 + "m"});
        list.add(new String[]{L.t("Tode", "Deaths"), "" + custom(Stats.DEATHS)});
        list.add(new String[]{L.t("Mobs", "Mob kills"), "" + custom(Stats.MOB_KILLS)});
        list.add(new String[]{L.t("Spieler", "PvP kills"), "" + custom(Stats.PLAYER_KILLS)});
        list.add(new String[]{L.t("Abgebaut", "Mined"), "" + mined});
        list.add(new String[]{L.t("Gelaufen", "Walked"), walked / 100 >= 1000 ? walked / 100_000 + " km" : walked / 100 + " m"});
        list.add(new String[]{L.t("Spruenge", "Jumps"), "" + custom(Stats.JUMP)});
        list.add(new String[]{L.t("Geschwommen", "Swum"), custom(Stats.SWIM_ONE_CM) / 100 + " m"});
        list.add(new String[]{"Elytra", custom(Stats.AVIATE_ONE_CM) / 100 + " m"});
        list.add(new String[]{L.t("Schaden aus", "Damage out"), "" + custom(Stats.DAMAGE_DEALT) / 10});
        list.add(new String[]{L.t("Schaden ein", "Damage in"), "" + custom(Stats.DAMAGE_TAKEN) / 10});
        list.add(new String[]{L.t("Geschlafen", "Slept"), "" + custom(Stats.SLEEP_IN_BED)});
        list.add(new String[]{L.t("Fische", "Fish"), "" + custom(Stats.FISH_CAUGHT)});
        list.add(new String[]{L.t("Gezuechtet", "Bred"), "" + custom(Stats.ANIMALS_BRED)});
        list.add(new String[]{L.t("Handel", "Trades"), "" + custom(Stats.TRADED_WITH_VILLAGER)});
        list.add(new String[]{L.t("Truhen", "Chests"), "" + custom(Stats.OPEN_CHEST)});
        list.add(new String[]{"Online", "" + mc.getConnection().getOnlinePlayers().size()});
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (info != null) list.add(new String[]{"Ping", info.getLatency() + " ms"});
        return list;
    }
}
