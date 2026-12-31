package de.taschenhandy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Wer haelt gerade sein Handy? Abgleich ueber die Datenbank (SQL: halten.sql). */
public final class Others {
    public static final int NONE = 0, HOLD = 1, CAMERA = 2, SELFIE = 3;
    private static Map<UUID, Integer> others = new HashMap<>();
    private static int ticks, lastSent;
    private static boolean busy;

    private Others() {}

    private static int ownMode(Minecraft mc) {
        if (Handy.mode == Handy.Mode.CAMERA)
            return mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT ? SELFIE : CAMERA;
        return Handy.mode == Handy.Mode.CLOSED ? NONE : HOLD;
    }

    /** Was das Modell dieses Spielers halten soll. */
    public static int mode(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) return Handy.mode == Handy.Mode.BIG ? NONE : ownMode(mc);
        return others.getOrDefault(player.getUUID(), NONE) & 15;
    }

    private static final int MUSIC = 16, TALL = 32; // zusaetzliche Bits neben der Haltung

    public static boolean tall(Player player) {
        if (player == Minecraft.getInstance().player) return Handy.tall;
        return (others.getOrDefault(player.getUUID(), NONE) & TALL) != 0;
    }

    public static boolean airpods(Player player) {
        if (player == Minecraft.getInstance().player) return Music.active();
        return (others.getOrDefault(player.getUUID(), NONE) & MUSIC) != 0;
    }

    public static void clear() {
        others = new HashMap<>();
        lastSent = NONE;
    }

    public static void tick(Minecraft mc) {
        if (++ticks % 40 != 0 || busy || mc.level == null || !Net.linked()) return;
        int mode = ownMode(mc) | (Music.active() ? MUSIC : 0) | (Handy.tall ? TALL : 0);
        JsonArray players = new JsonArray();
        for (Player p : mc.level.players()) if (p != mc.player) players.add(p.getUUID().toString());
        if (players.isEmpty() && mode == lastSent) {
            others.clear();
            if (mode == NONE) return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("p_mc", mc.player.getUUID().toString());
        body.addProperty("p_mode", mode);
        body.add("p_players", players);
        busy = true;
        Net.rpc("halten", body, (status, res) -> {
            busy = false;
            Map<UUID, Integer> next = new HashMap<>();
            if (status == 200 && res.isJsonArray()) {
                lastSent = mode;
                for (JsonElement e : res.getAsJsonArray()) {
                    JsonObject o = e.getAsJsonObject();
                    next.put(UUID.fromString(o.get("mc").getAsString()), o.get("mode").getAsInt());
                }
            }
            others = next;
        });
    }
}
