package de.taschenhandy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.*;

/** Gruppenchats (SQL: gruppen.sql). Kennung eines Gruppenchats: "g:" + Nummer. */
public final class Groups {
    public record Group(String id, String name) {}

    public static List<Group> list = new ArrayList<>();
    public static final Set<String> unread = new HashSet<>();
    private static final Map<String, List<Net.Msg>> messages = new HashMap<>();
    private static long after;
    private static boolean busy, loaded;

    private Groups() {}

    public static boolean is(String id) { return id.startsWith("g:"); }

    public static List<Net.Msg> history(String id) { return messages.getOrDefault(id, List.of()); }

    public static String name(String id) {
        return list.stream().filter(g -> g.id().equals(id)).map(Group::name).findFirst().orElse("Gruppe");
    }

    public static void clear() {
        list = new ArrayList<>();
        unread.clear();
        messages.clear();
        after = 0;
        busy = loaded = false;
    }

    public static void sync() {
        if (busy) return;
        busy = true;
        long asked = after;
        JsonObject body = new JsonObject();
        body.addProperty("p_after", asked);
        Net.rpc("group_sync", body, (status, res) -> {
            busy = false;
            if (status != 200 || asked != after || !res.isJsonObject()) return;
            JsonObject o = res.getAsJsonObject();
            List<Group> next = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("groups")) {
                JsonObject g = e.getAsJsonObject();
                next.add(new Group("g:" + g.get("id").getAsLong(), g.get("name").getAsString()));
            }
            list = next;
            JsonArray fresh = o.getAsJsonArray("messages");
            for (JsonElement e : fresh) {
                JsonObject m = e.getAsJsonObject();
                after = Math.max(after, m.get("id").getAsLong());
                String id = "g:" + m.get("grp").getAsLong();
                boolean mine = m.get("mine").getAsBoolean();
                String text = (mine ? "" : m.get("name").getAsString() + ": ") + m.get("body").getAsString();
                long time = OffsetDateTime.parse(m.get("created_at").getAsString()).toInstant().toEpochMilli();
                List<Net.Msg> chat = messages.computeIfAbsent(id, k -> new ArrayList<>());
                String picture = null;
                JsonElement image = m.get("image");
                if (image != null && !image.isJsonNull()) {
                    picture = picture(image.getAsString());
                    text = mine ? "" : m.get("name").getAsString();
                }
                chat.add(new Net.Msg(id, text, mine, time, picture));
                if (chat.size() > Net.MAX_PER_CHAT) chat.remove(0);
                if (loaded && !mine) {
                    if (unread.add(id)) Hud.notify(L.t("Neue Gruppennachricht", "New group message"));
                }
            }
            if (fresh.size() < 200) loaded = true;
        });
    }

    private static void call(String function, JsonObject body) {
        Net.note = L.t("Sende...", "Sending...");
        Net.rpc(function, body, (status, res) -> {
            Net.note = status == 200 || status == 204 ? "" : status == 404 ? L.t("gruppen.sql fehlt", "gruppen.sql missing")
                    : L.t("Fehler ", "Error ") + status;
            sync();
        });
    }

    public static void send(String id, String text) {
        JsonObject body = new JsonObject();
        body.addProperty("p_grp", Long.parseLong(id.substring(2)));
        body.addProperty("p_body", text);
        call("group_send", body);
    }

    /** Lokaler Name eines Gruppenbilds; laedt es beim ersten Mal. */
    private static String picture(String remote) {
        if (!remote.matches("[0-9]+/[0-9a-f-]+\\.png")) return null;
        String name = "gruppe/" + remote.substring(remote.lastIndexOf('/') + 1);
        if (!Files.exists(Photos.file(name))) {
            Net.http("/storage/v1/object/authenticated/gruppen/" + remote, null, null, (status, bytes) -> {
                if (status != 200) return;
                try {
                    Photos.receive(bytes, name);
                } catch (IOException e) {
                    System.err.println("Taschenhandy: " + e);
                }
            });
        }
        return name;
    }

    public static void sendImage(String id, Path photo) {
        byte[] png;
        try {
            png = Photos.small(photo);
        } catch (IOException e) {
            Net.note = L.t("Foto nicht gesendet", "Photo not sent");
            return;
        }
        String path = id.substring(2) + "/" + UUID.randomUUID() + ".png";
        Net.http("/storage/v1/object/gruppen/" + path, png, "image/png", (status, res) -> {
            if (status != 200) {
                Net.note = L.t("Foto nicht gesendet: ", "Photo not sent: ") + status;
                return;
            }
            JsonObject body = new JsonObject();
            body.addProperty("p_grp", Long.parseLong(id.substring(2)));
            body.addProperty("p_image", path);
            call("group_send_image", body);
        });
    }

    public static void create(String name, Collection<String> members) {
        JsonArray ids = new JsonArray();
        members.forEach(ids::add);
        JsonObject body = new JsonObject();
        body.addProperty("p_name", name);
        body.add("p_members", ids);
        call("create_group", body);
    }

    public static void leave(String id) {
        JsonObject body = new JsonObject();
        body.addProperty("p_grp", Long.parseLong(id.substring(2)));
        messages.remove(id);
        unread.remove(id);
        list.removeIf(g -> g.id().equals(id));
        call("leave_group", body);
    }
}
