package de.taschenhandy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Craftgram: Beitraege von dir und deinen Kontakten. */
final class Craft {
    record Post(long id, String author, String title, String image, int likes, boolean liked, List<String[]> comments) {
        String name() { return nameOf(author); }
    }

    static List<Post> posts = new ArrayList<>();
    static int index;
    private static long last;
    private static String owner = "";
    private static final Set<String> loading = new HashSet<>();

    private static final java.util.Map<String, String> names = new java.util.HashMap<>();

    static boolean stranger(String id) {
        return !id.equals(Net.myId()) && Net.contacts.stream().noneMatch(c -> c.id().equals(id));
    }

    static String nameOf(String id) {
        if (id.equals(Net.myId())) return Net.ownName();
        return stranger(id) ? names.getOrDefault(id, "?") : Net.name(id);
    }

    private static void lookUp(List<Post> list) {
        JsonArray ids = new JsonArray();
        Set<String> wanted = new HashSet<>();
        for (Post p : list) {
            wanted.add(p.author());
            p.comments().forEach(m -> wanted.add(m[0]));
        }
        wanted.removeIf(id -> !stranger(id) || names.containsKey(id));
        if (wanted.isEmpty()) return;
        wanted.forEach(ids::add);
        JsonObject body = new JsonObject();
        body.add("p_ids", ids);
        Net.rpc("craft_namen", body, (status, res) -> {
            if (status != 200 || !res.isJsonArray()) return;
            for (JsonElement e : res.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                names.put(o.get("id").getAsString(), o.get("name").getAsString());
            }
        });
    }

    static Post current() {
        if (!owner.equals(Net.myId())) { posts = new ArrayList<>(); owner = Net.myId(); last = 0; }
        if (Net.linked() && System.currentTimeMillis() - last > 10_000) refresh();
        return posts.isEmpty() ? null : posts.get(Math.max(0, Math.min(index, posts.size() - 1)));
    }

    private static int shown;

    /** Beitraege, deren Verfasser zur Suche passt; index blaettert darin. */
    static Post filtered(String query) {
        String q = query.trim().toLowerCase();
        List<Post> list = posts.stream().filter(p -> p.name().toLowerCase().contains(q)).toList();
        shown = list.size();
        index = Math.max(0, Math.min(index, shown - 1));
        return list.isEmpty() ? null : list.get(index);
    }

    /** Blaettern innerhalb der Beitraege, die zur Suche passen. */
    static void move(String query, int step) {
        filtered(query);
        index = Math.max(0, Math.min(shown - 1, index + step));
    }

    /** Vor dem Oeffnen der Kommentare: genau diesen Beitrag behalten. */
    static void show(Post post) {
        for (int i = 0; i < posts.size(); i++) if (posts.get(i).id() == post.id()) index = i;
    }

    static void refresh() {
        if (!Net.linked()) return;
        last = System.currentTimeMillis();
        String me = Net.myId();
        Net.json("/rest/v1/posts?select=*,likes(user_id),comments(id,author,body)&order=id.desc&limit=50", null, (status, res) -> {
            if (status != 200) { Net.note = "Craftgram: " + status; return; }
            List<Post> list = new ArrayList<>();
            for (JsonElement e : res.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                JsonArray likes = o.getAsJsonArray("likes");
                boolean liked = false;
                for (JsonElement l : likes) liked |= l.getAsJsonObject().get("user_id").getAsString().equals(me);
                List<JsonObject> raw = new ArrayList<>();
                o.getAsJsonArray("comments").forEach(c -> raw.add(c.getAsJsonObject()));
                raw.sort(Comparator.comparingLong(c -> c.get("id").getAsLong()));
                List<String[]> comments = raw.stream()
                        .map(c -> new String[]{c.get("author").getAsString(), c.get("body").getAsString()}).toList();
                list.add(new Post(o.get("id").getAsLong(), o.get("author").getAsString(), o.get("title").getAsString(),
                        o.get("image").getAsString(), likes.size(), liked, comments));
            }
            // denselben Beitrag behalten, auch wenn oben neue dazugekommen sind
            long at = index >= 0 && index < posts.size() ? posts.get(index).id() : -1;
            posts = list;
            lookUp(list);
            for (int i = 0; i < list.size(); i++) if (list.get(i).id() == at) index = i;
        });
    }

    /** Lokale Kopie des Bildes, wird beim ersten Ansehen geladen. */
    static Path image(Post post) {
        String remote = post.image();
        String name = "craft/" + remote.substring(remote.lastIndexOf('/') + 1);
        Path file = Photos.file(name);
        if (!Files.exists(file) && remote.matches("[0-9a-f-]+/[0-9a-f-]+\\.png") && loading.add(remote)) {
            Net.http("/storage/v1/object/authenticated/posts/" + remote, null, null, (status, bytes) -> {
                if (status != 200) return; // nicht sofort wieder versuchen
                try {
                    Photos.receive(bytes, name);
                } catch (IOException e) {
                    System.err.println("Taschenhandy: " + e);
                }
            });
        }
        return file;
    }

    private static void post(String path, JsonObject body) {
        Net.json(path, body, (status, res) -> {
            if (status >= 300 || status == 0) Net.note = "Craftgram: " + status;
            else refresh();
        });
    }

    static void like(Post p) {
        JsonObject body = new JsonObject();
        body.addProperty("post_id", p.id());
        post("/rest/v1/rpc/toggle_like", body);
    }

    static void comment(Post p, String text) {
        JsonObject body = new JsonObject();
        body.addProperty("post", p.id());
        body.addProperty("body", text);
        post("/rest/v1/comments", body);
    }

    static void publish(Path photo, String title) {
        byte[] png;
        try {
            png = Photos.small(photo);
        } catch (IOException e) {
            Net.note = L.t("Foto nicht lesbar", "Cannot read photo");
            return;
        }
        String path = Net.myId() + "/" + UUID.randomUUID() + ".png";
        Net.note = L.t("Poste...", "Posting...");
        Net.http("/storage/v1/object/posts/" + path, png, "image/png", (status, res) -> {
            if (status != 200) { Net.note = L.t("Nicht gepostet: ", "Not posted: ") + status; return; }
            JsonObject body = new JsonObject();
            body.addProperty("title", title);
            body.addProperty("image", path);
            index = 0;
            post("/rest/v1/posts", body);
        });
    }
}
