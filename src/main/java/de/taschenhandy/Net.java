package de.taschenhandy;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.BiConsumer;

/** Verbindung zu Supabase (dieselben Konten wie die Website). Zustand nur im Client-Thread aendern. */
public final class Net {
    public record Contact(String id, String name) {}

    private static final java.util.Map<String, Integer> zones = new java.util.HashMap<>();
    private static int sentZone = Integer.MIN_VALUE;

    /** Aktuelle Uhrzeit auf dem Handy des Kontakts, sonst leer. */
    static String time(String id) {
        Integer minutes = zones.get(id);
        if (minutes == null) return "";
        return java.time.LocalTime.ofInstant(java.time.Instant.now().plusSeconds(minutes * 60L), java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
    }
    public record Msg(String peer, String text, boolean mine, long time, String image) {}
    public record Call(String id, String name, String url, boolean incoming, boolean accepted, long since) {}

    private static final String BASE = "https://jdvkrlyotmawkcqnbtzm.supabase.co";
    private static final String KEY = "sb_publishable_zmNbloepmZ1e21XF3Sdogg_Vw2z0xNl";
    static final int MAX_PER_CHAT = 300; // aeltere verschwinden nur aus dem Handy, nicht aus der Website
    private static final long KEEP = 30L * 24 * 60 * 60 * 1000;
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private static class Data {
        boolean catchingUp;
        String refresh = "", id = "", name = "";
        boolean english;
        int offset; // Minuten, die die Handy-Uhr verstellt ist
        long seq;
        List<Msg> messages = new ArrayList<>();
        Set<String> unread = new HashSet<>();
        Map<String, Long> pending = new HashMap<>(); // Fotos, die noch geladen werden muessen
    }

    private static Data data = new Data();
    private static String access = "";
    private static long expires;
    public static List<Contact> contacts = new ArrayList<>();
    public static List<String> asks = new ArrayList<>(); // Namen offener Anfragen an mich
    public static Call call;
    public static String note = "";
    private static boolean syncing;
    private static final Set<String> loading = new HashSet<>();
    private static int ticks;

    private Net() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("taschenhandy-web.json");
    }

    public static void load() {
        try {
            if (Files.exists(file())) {
                Data d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
                if (d != null) data = d;
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Taschenhandy: Laden fehlgeschlagen: " + e);
        }
        purge();
    }

    private static void save() {
        try {
            Files.writeString(file(), GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Taschenhandy: Speichern fehlgeschlagen: " + e);
        }
    }

    private static void purge() {
        if (data.messages.removeIf(m -> m.time() < System.currentTimeMillis() - KEEP)) save();
    }

    public static boolean english() { return data.english; }
    public static void setEnglish(boolean english) { data.english = english; save(); }
    public static int offset() { return data.offset; }
    public static void shift(int minutes) { data.offset = (data.offset + minutes) % 1440; save(); }
    public static boolean linked() { return !data.refresh.isEmpty(); }
    public static String ownName() { return data.name; }
    public static String url() { return ""; }
    public static boolean unread(String id) { return data.unread.contains(id); }
    public static boolean anyUnread() { return !data.unread.isEmpty() || !Groups.unread.isEmpty(); }
    public static void markRead(String id) {
        Groups.unread.remove(id);
        if (data.unread.remove(id)) save();
    }

    public static List<Msg> history(String peer) {
        if (Groups.is(peer)) return Groups.history(peer);
        return data.messages.stream().filter(m -> m.peer().equals(peer)).toList();
    }

    static String myId() { return data.id; }

    public static String name(String id) {
        if (Groups.is(id)) return Groups.name(id);
        return contacts.stream().filter(c -> c.id().equals(id)).map(Contact::name).findFirst().orElse(L.t("Unbekannt", "Unknown"));
    }

    /** Antwort kommt im Client-Thread an, Status 0 = nicht erreichbar. */
    static void http(String path, byte[] body, String type, BiConsumer<Integer, byte[]> done) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(30))
                .header("apikey", KEY);
        if (!access.isEmpty()) b.header("Authorization", "Bearer " + access);
        if (body != null) b.header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofByteArray(body));
        HTTP.sendAsync(b.build(), HttpResponse.BodyHandlers.ofByteArray()).whenComplete((res, err) ->
                Minecraft.getInstance().execute(() -> {
                    try {
                        done.accept(err != null ? 0 : res.statusCode(), err != null ? new byte[0] : res.body());
                    } catch (RuntimeException e) {
                        syncing = false;
                        note = L.t("Ungueltige Antwort", "Invalid reply");
                        System.err.println("Taschenhandy: " + e);
                    }
                }));
    }

    static void json(String path, JsonObject body, BiConsumer<Integer, JsonElement> done) {
        http(path, body == null ? null : body.toString().getBytes(StandardCharsets.UTF_8), "application/json", (status, bytes) -> {
            String text = new String(bytes, StandardCharsets.UTF_8);
            done.accept(status, text.isBlank() ? new JsonObject() : JsonParser.parseString(text));
        });
    }

    public static void setSkin(String skin) {
        if (!skin.matches("[A-Za-z0-9_]{3,16}")) {
            note = L.t("Ungueltiger Name", "Invalid name");
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("p_name", skin);
        rpc("set_skin", body, (status, res) -> {
            if (status == 200 || status == 204) {
                note = L.t("Gespeichert", "Saved");
                Skins.CHOSEN.put(ownName().toLowerCase(java.util.Locale.ROOT), skin);
            } else note = status == 404 ? L.t("skin.sql fehlt", "skin.sql missing") : L.t("Fehler ", "Error ") + status;
        });
    }

    static void rpc(String name, JsonObject body, BiConsumer<Integer, JsonElement> done) {
        json("/rest/v1/rpc/" + name, body, done);
    }

    private static void session(JsonObject o) {
        access = o.get("access_token").getAsString();
        data.refresh = o.get("refresh_token").getAsString();
        data.id = o.getAsJsonObject("user").get("id").getAsString();
        expires = System.currentTimeMillis() + o.get("expires_in").getAsLong() * 1000;
        save();
    }

    private static void reset() {
        boolean english = data.english;
        int offset = data.offset;
        data = new Data();
        data.english = english;
        data.offset = offset;
        access = "";
        expires = 0;
        syncing = false;
        contacts = new ArrayList<>();
        asks = new ArrayList<>();
        call = null;
        loading.clear();
        Groups.clear();
    }

    /** Anmelden mit E-Mail und Passwort. Das Passwort wird nicht gespeichert. */
    public static void link(String email, String password) {
        reset();
        JsonObject body = new JsonObject();
        body.addProperty("email", email.trim());
        body.addProperty("password", password);
        note = L.t("Melde an...", "Signing in...");
        json("/auth/v1/token?grant_type=password", body, (status, res) -> {
            if (status == 200) {
                session(res.getAsJsonObject());
                note = L.t("Verbunden", "Connected");
                ticks = 0;
            } else note = status == 0 ? L.t("Server nicht erreichbar", "Server unreachable")
                    : L.t("E-Mail/Passwort falsch", "Wrong email/password");
        });
    }

    public static void unlink() {
        reset();
        save();
    }

    public static void send(String to, String text) {
        if (Groups.is(to)) {
            Groups.send(to, text.length() > 500 ? text.substring(0, 500) : text);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("receiver", to);
        body.addProperty("body", text);
        note = L.t("Sende...", "Sending...");
        json("/rest/v1/messages", body, (status, res) -> {
            note = status == 201 ? "" : L.t("Nicht gesendet: ", "Not sent: ") + status;
            ticks = 0;
        });
    }

    /** Anfrage senden; hat der andere schon angefragt, wird sie damit angenommen. */
    static void removeFriend(String id) {
        JsonObject body = new JsonObject();
        body.addProperty("p_id", id);
        rpc("remove_friend", body, (status, res) -> {
            if (status >= 300 || status == 0) note = L.t("update31.sql fehlt?", "update31.sql missing?");
            else contacts = contacts.stream().filter(c -> !c.id().equals(id)).collect(java.util.stream.Collectors.toList());
        });
    }

    public static void addFriend(String friend) {
        JsonObject body = new JsonObject();
        body.addProperty("friend_name", friend.trim());
        note = L.t("Sende...", "Sending...");
        json("/rest/v1/rpc/add_friend", body, (status, res) -> {
            if (status == 200 || status == 204) {
                note = L.t("Erledigt", "Done");
                asks.removeIf(n -> n.equalsIgnoreCase(friend.trim()));
            } else note = status == 400 ? L.t("Name gibt es nicht", "Name not found")
                    : L.t("Fehler ", "Error ") + status;
            ticks = 0;
        });
    }

    public static void sendImage(String to, Path photo) {
        byte[] png;
        try {
            png = Photos.small(photo);
        } catch (IOException e) {
            note = L.t("Foto nicht gesendet", "Photo not sent");
            return;
        }
        String path = data.id + "/" + to + "/" + UUID.randomUUID() + ".png";
        http("/storage/v1/object/fotos/" + path, png, "image/png", (status, res) -> {
            if (status != 200) {
                note = L.t("Foto nicht gesendet: ", "Photo not sent: ") + status;
                return;
            }
            JsonObject body = new JsonObject();
            body.addProperty("receiver", to);
            body.addProperty("image", path);
            json("/rest/v1/messages", body, (s, r) -> {
                note = s == 201 ? "" : L.t("Foto nicht gesendet: ", "Photo not sent: ") + s;
                ticks = 0;
            });
        });
    }
   
    public static void startCall(String to) { de.taschenhandy.Call.start(to); }

        public static void answer(boolean accept) { de.taschenhandy.Call.answer(accept); }

    public static void tick(Minecraft mc) {
        if (++ticks % 1200 == 0) purge();
        if (!linked() || syncing || ticks % 60 != 1) return;
        Groups.sync();
        syncing = true;
        Data session = data;
        if (System.currentTimeMillis() > expires - 60_000) {
            refresh(session);
            return;
        }
        // eigene Anfrage: fehlt die Spalte (skin.sql), laeuft der Rest trotzdem weiter
        json("/rest/v1/profiles?select=name,skin&skin=not.is.null", null, (status, res) -> {
            if (session != data || status != 200) return;
            Skins.CHOSEN.clear();
            for (JsonElement e : res.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                Skins.CHOSEN.put(o.get("name").getAsString().toLowerCase(java.util.Locale.ROOT), o.get("skin").getAsString());
            }
        });
        // Uhrzeit: eigene melden, die der anderen holen (update.sql)
        int zone = java.time.ZoneId.systemDefault().getRules().getOffset(java.time.Instant.now()).getTotalSeconds() / 60
                + data.offset;
        if (zone != sentZone) {
            sentZone = zone;
            JsonObject body = new JsonObject();
            body.addProperty("p_min", zone);
            rpc("set_tz", body, (status, res) -> {});
        }
        json("/rest/v1/profiles?select=id,tz&tz=not.is.null", null, (status, res) -> {
            if (session != data || status != 200) return;
            for (JsonElement e : res.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                zones.put(o.get("id").getAsString(), o.get("tz").getAsInt());
            }
        });
        json("/rest/v1/profiles?select=id,name", null, (s1, profiles) -> {
            if (session != data) return;
            if (s1 != 200) { failed(s1); return; }
            json("/rest/v1/friends?select=a,b,ok", null, (s2, friends) -> {
                if (session != data) return;
                if (s2 != 200) { failed(s2); return; }
                contacts(profiles, friends);
                json("/rest/v1/messages?select=*&order=id&limit=200&id=gt." + data.seq, null, (s3, messages) -> {
                    if (session != data) return;
                    if (s3 != 200) { failed(s3); return; }
                    // Erstabgleich laeuft in 200er-Paketen: bis zum letzten Paket still bleiben
                    if (data.seq == 0) data.catchingUp = true;
                    boolean first = data.catchingUp;
                    for (JsonElement e : messages.getAsJsonArray()) message(mc, e.getAsJsonObject(), first);
                    boolean done = data.catchingUp && messages.getAsJsonArray().size() < 200;
                    if (done) data.catchingUp = false;
                    trim();
                    if (done || !messages.getAsJsonArray().isEmpty()) save();
                    downloads(mc);
                    syncing = false;
                });
            });
        });
    }

    /** Je Chat nur die neuesten Nachrichten behalten. */
    private static void trim() {
        Map<String, Integer> count = new HashMap<>();
        for (int i = data.messages.size() - 1; i >= 0; i--) {
            if (count.merge(data.messages.get(i).peer(), 1, Integer::sum) > MAX_PER_CHAT) data.messages.remove(i);
        }
    }

    private static void failed(int status) {
        syncing = false;
        if (status == 401) expires = 0;
        note = status == 0 ? L.t("Server nicht erreichbar", "Server unreachable") : L.t("Fehler ", "Error ") + status;
    }

    private static void refresh(Data session) {
        JsonObject body = new JsonObject();
        body.addProperty("refresh_token", data.refresh);
        access = "";
        json("/auth/v1/token?grant_type=refresh_token", body, (status, res) -> {
            if (session != data) return;
            syncing = false;
            if (status == 200) session(res.getAsJsonObject());
            else if (status == 400 || status == 401) {
                unlink();
                note = L.t("Bitte neu anmelden", "Please sign in again");
            }
        });
    }

    private static void contacts(JsonElement profiles, JsonElement friends) {
        Map<String, String> names = new HashMap<>();
        for (JsonElement e : profiles.getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            names.put(o.get("id").getAsString(), o.get("name").getAsString());
        }
        List<Contact> list = new ArrayList<>();
        List<String> open = new ArrayList<>();
        for (JsonElement e : friends.getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            if (!o.get("ok").getAsBoolean()) {
                if (o.get("b").getAsString().equals(data.id))
                    open.add(names.getOrDefault(o.get("a").getAsString(), "?"));
                continue;
            }
            String a = o.get("a").getAsString();
            String other = a.equals(data.id) ? o.get("b").getAsString() : a;
            list.add(new Contact(other, names.getOrDefault(other, "?")));
        }
        list.sort(Comparator.comparing(Contact::name, String.CASE_INSENSITIVE_ORDER));
        contacts = list;
        for (String n : open)
            if (!asks.contains(n)) Hud.notify(L.t("Neue Anfrage von ", "New request from ") + n);
        asks = open;
        data.name = names.getOrDefault(data.id, "");
    }

    private static void message(Minecraft mc, JsonObject o, boolean first) {
        data.seq = Math.max(data.seq, o.get("id").getAsLong());
        boolean mine = o.get("sender").getAsString().equals(data.id);
        String peer = o.get(mine ? "receiver" : "sender").getAsString();
        long time = OffsetDateTime.parse(o.get("created_at").getAsString()).toInstant().toEpochMilli();
        if (time < System.currentTimeMillis() - KEEP) return;
        boolean image = !o.get("image").isJsonNull();
        data.messages.add(new Msg(peer, image ? "[Foto]" : o.get("body").isJsonNull() ? "" : o.get("body").getAsString(), mine, time,
                image ? Photos.localName(mine, o.get("image").getAsString(), time) : null));
        if (image) data.pending.put(o.get("image").getAsString(), time);
        if (mine) return;
        if (!first) {
            data.unread.add(peer);
            toast(mc, L.t("Handy: neue Nachricht von ", "Phone: new message from ") + name(peer));
        }
    }

    /** Fehlgeschlagene Downloads werden beim naechsten Abgleich wiederholt. */
    private static void downloads(Minecraft mc) {
        Data session = data;
        data.pending.forEach((path, time) -> {
            if (!path.matches("[0-9a-f-]+/[0-9a-f-]+/[0-9a-f-]+\\.png") || !loading.add(path)) return;
            http("/storage/v1/object/authenticated/fotos/" + path, null, null, (status, bytes) -> {
                loading.remove(path);
                if (session != data || status != 200) return;
                try {
                    boolean mine = path.startsWith(data.id + "/");
                    Photos.receive(bytes, Photos.localName(mine, path, time));
                    data.pending.remove(path);
                    save();
                    if (!mine) toast(mc, L.t("Neues Foto im Chat", "New photo in chat"));
                } catch (IOException e) {
                    System.err.println("Taschenhandy: " + e);
                }
            });
        });
    }

    private static void toast(Minecraft mc, String text) {
        Hud.notify(text);
    }
}
