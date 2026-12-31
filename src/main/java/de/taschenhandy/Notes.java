package de.taschenhandy;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Notizbuch wie "Buch und Feder"; speichert auch die Einstellung zum Werbung-Ueberspringen. */
public final class Notes {
    private static final int PAGES = 50, MAX = 320;

    private static class Data {
        List<String> pages = new ArrayList<>();
        boolean skipAds = true;
    }

    private static Data data;
    public static int page;

    private Notes() {}

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("taschenhandy-notizen.json");
    }

    private static Data data() {
        if (data != null) return data;
        try {
            if (Files.exists(file())) data = new Gson().fromJson(Files.readString(file()), Data.class);
        } catch (IOException | RuntimeException e) {
            System.err.println("Taschenhandy: " + e);
            // unlesbare Datei aufheben, statt sie spaeter zu ueberschreiben
            try {
                Files.move(file(), file().resolveSibling("taschenhandy-notizen.defekt-" + System.currentTimeMillis()));
            } catch (IOException ignored) {}
        }
        if (data == null) data = new Data();
        if (data.pages.isEmpty()) data.pages.add("");
        return data;
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), new Gson().toJson(data()));
        } catch (IOException e) {
            System.err.println("Taschenhandy: " + e);
        }
    }

    public static String text() { return data().pages.get(page); }
    public static int count() { return data().pages.size(); }

    public static void add(String chars) {
        String next = text() + chars;
        if (next.length() > MAX) next = next.substring(0, MAX);
        data().pages.set(page, next);
        save();
    }

    public static void erase() {
        String t = text();
        if (t.isEmpty()) return;
        data().pages.set(page, t.substring(0, t.length() - 1));
        save();
    }

    /** Blaettern; hinter der letzten beschriebenen Seite kommt eine neue. */
    public static void turn(int step) {
        int next = page + step;
        if (next < 0 || next >= PAGES) return;
        if (next >= count()) {
            if (text().isEmpty()) return;
            data().pages.add("");
        }
        page = next;
    }

    public static boolean skipAds() { return data().skipAds; }

    public static void toggleAds() {
        data().skipAds = !data().skipAds;
        save();
    }
}
