package de.taschenhandy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Titel und Interpret aus den ID3-Angaben der MP3, sonst aus dem Dateinamen. */
final class SongName {
    private SongName() {}

    static String of(Path file) {
        String title = "", artist = "";
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(10);
            if (head.length == 10 && head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
                int version = head[3], size = number(head, 6, 4, 7);
                byte[] tag = in.readNBytes(Math.min(size, 10_000_000));
                int idLength = version == 2 ? 3 : 4, header = version == 2 ? 6 : 10;
                for (int at = 0; at + header <= tag.length && tag[at] != 0; ) {
                    String id = new String(tag, at, idLength, StandardCharsets.ISO_8859_1);
                    int length = number(tag, at + idLength, idLength, version == 4 ? 7 : 8);
                    if (length <= 0 || length > tag.length - at - header) break;
                    if (id.equals("TIT2") || id.equals("TT2")) title = text(tag, at + header, length);
                    if (id.equals("TPE1") || id.equals("TP1")) artist = text(tag, at + header, length);
                    at += header + length;
                }
            }
        } catch (IOException e) {
            System.err.println("Taschenhandy: " + e);
        }
        return format(artist, title, file.getFileName().toString());
    }

    static String format(String artist, String title, String fileName) {
        title = clean(title);
        artist = clean(artist);
        if (title.isEmpty()) title = clean(fileName);
        if (title.isEmpty()) return fileName;
        if (artist.isEmpty() || title.toLowerCase().contains(artist.toLowerCase())) return title;
        return artist + " - " + title;
    }

    static String clean(String s) {
        s = s.replaceAll("(?i)\\.mp3$", "").replace('_', ' ');
        s = s.replaceAll("(?i)[\\(\\[\\{][^\\(\\)\\[\\]\\{\\}]*(\\b(download\\w*|official|video|audio|lyrics?|visuali[sz]er|kbps|hd|4k)\\b"
                + "|www\\.|\\.(com|net|org|io|cc|to)\\b)[^\\(\\)\\[\\]\\{\\}]*[\\)\\]\\}]", "");
        s = s.replaceAll("(?i)\\b(download(ed)?\\s+(from|at|by)|free\\s+download)\\b.*$", "");
        s = s.replaceAll("(?i)(https?://\\S+|www\\.\\S+|\\b[\\w-]+\\.(com|net|org|io|cc|to|app)\\b)", "");
        s = s.replaceAll("(?i)\\b\\d{2,3}\\s?kbps\\b", "").replaceAll("\\s{2,}", " ");
        return s.replaceAll("^[\\s\\-|]+|[\\s\\-|]+$", "");
    }

    private static int number(byte[] b, int at, int bytes, int bits) {
        int value = 0;
        for (int i = 0; i < bytes; i++) value = value << bits | b[at + i] & 0xFF;
        return value;
    }

    private static String text(byte[] b, int at, int length) {
        Charset set = switch (b[at]) {
            case 1 -> StandardCharsets.UTF_16;
            case 2 -> StandardCharsets.UTF_16BE;
            case 3 -> StandardCharsets.UTF_8;
            default -> StandardCharsets.ISO_8859_1;
        };
        String s = new String(b, at + 1, length - 1, set);
        int end = s.indexOf('\0');
        return (end < 0 ? s : s.substring(0, end)).trim();
    }
}
