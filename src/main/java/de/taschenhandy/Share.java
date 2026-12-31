package de.taschenhandy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Videos an Spieler und Gruppen: YouTube als Link, eigene Aufnahmen als Datei (videos.sql). */
final class Share {
    static final Pattern YOUTUBE = Pattern.compile("https://www\\.youtube\\.com/watch\\?v=[\\w-]{11}");
    private static final Pattern VIDEO = Pattern.compile("\\[video:([0-9a-f-]+/(?:g-[0-9]+|[0-9a-f-]+)/([0-9a-f-]+\\.avi))]");
    private static final Set<String> loading = new HashSet<>();

    private Share() {}

    static void video(String to, Path file) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            Net.note = L.t("Video nicht lesbar", "Cannot read video");
            return;
        }
        String target = Groups.is(to) ? "g-" + to.substring(2) : to;
        String path = Net.myId() + "/" + target + "/" + UUID.randomUUID() + ".avi";
        Net.note = L.t("Video wird gesendet", "Sending video");
        Net.http("/storage/v1/object/videos/" + path, bytes, "video/x-msvideo", (status, res) -> {
            if (status != 200) Net.note = L.t("Nicht gesendet. videos.sql? ", "Not sent. videos.sql? ") + status;
            else Net.send(to, "[video:" + path + "]");
        });
    }

    /** Lokale Datei zu einer Video-Nachricht (wird bei Bedarf geladen), sonst null. */
    static Path received(String text) {
        Matcher m = VIDEO.matcher(text);
        if (!m.matches()) return null;
        String name = "video/" + m.group(2), remote = m.group(1);
        Path file = Photos.file(name);
        if (!Files.exists(file) && loading.add(remote)) {
            Net.http("/storage/v1/object/authenticated/videos/" + remote, null, null, (status, bytes) -> {
                if (status != 200) return;
                try {
                    Photos.receive(bytes, name);
                } catch (IOException e) {
                    System.err.println("Taschenhandy: " + e);
                }
            });
        }
        return file;
    }
}
