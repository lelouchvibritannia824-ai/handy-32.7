package de.taschenhandy;

import javazoom.jl.decoder.*;
import net.minecraft.client.Minecraft;
import com.google.gson.Gson;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;

/** Schallplatten ueber Minecraft, eigene MP3s ueber JLayer. Laeuft auch bei geschlossenem Handy. */
public final class Music {
    public static final String[] DISCS = {"13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward",
            "11", "wait", "otherside", "5", "pigstep", "relic", "creator", "creator_music_box", "precipice", "tears", "lava_chicken"};
    public static String playing = "";
    private static SoundInstance disc;
    private static volatile int song;
    private static volatile float volume = 1;
    private static class Saved {
        int level = 8;
    }
    private static Saved saved;
    public static long changedAt; // fuer die Lautstaerke-Anzeige
    private static volatile long played, length; // Millisekunden
    private static long discStart;
    private static volatile boolean paused;

    public static boolean paused() { return paused; }

    /** Pause und weiter. Schallplatten koennen nur von vorne weiterspielen. */
    public static void pause() {
        if (playing.isEmpty()) return;
        if (playing.toLowerCase().endsWith(".mp3")) {
            paused = !paused;
        } else if (!paused) {
            played = played();
            Minecraft.getInstance().getSoundManager().stop(disc);
            disc = null;
            paused = true;
        } else disc(playing);
    }

    private static final java.util.Map<String, String> LABELS = new java.util.HashMap<>();

    /** Anzeigename "Interpret - Titel" statt Dateiname. */
    public static String label(String name) {
        if (!name.toLowerCase().endsWith(".mp3")) return name;
        return LABELS.computeIfAbsent(name, n -> SongName.of(dir().resolve(n)));
    }
    private static final java.util.Map<String, Integer> DISC_SECONDS = java.util.Map.ofEntries(
            java.util.Map.entry("13", 178), java.util.Map.entry("cat", 185), java.util.Map.entry("blocks", 345),
            java.util.Map.entry("chirp", 185), java.util.Map.entry("far", 174), java.util.Map.entry("mall", 197),
            java.util.Map.entry("mellohi", 96), java.util.Map.entry("stal", 150), java.util.Map.entry("strad", 188),
            java.util.Map.entry("ward", 251), java.util.Map.entry("11", 71), java.util.Map.entry("wait", 238),
            java.util.Map.entry("otherside", 195), java.util.Map.entry("5", 178), java.util.Map.entry("pigstep", 148),
            java.util.Map.entry("relic", 218), java.util.Map.entry("creator", 176), java.util.Map.entry("creator_music_box", 73),
            java.util.Map.entry("precipice", 299), java.util.Map.entry("tears", 175), java.util.Map.entry("lava_chicken", 135));

    public static boolean active() { return !playing.isEmpty(); }
    public static long length() { return length; }
    public static long played() { return disc != null ? Math.min(length, System.currentTimeMillis() - discStart) : played; }

    /** Naechster Titel derselben Art, am Ende wieder von vorne. */
    private static void next() {
        if (playing.toLowerCase().endsWith(".mp3")) {
            List<Path> list = files();
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).getFileName().toString().equals(playing)) {
                    mp3(list.get((i + 1) % list.size()));
                    return;
                }
            }
            stop();
        } else disc(DISCS[(java.util.Arrays.asList(DISCS).indexOf(playing) + 1) % DISCS.length]);
    }

    private Music() {}

    private static Path config() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("taschenhandy-musik.json");
    }

    private static Saved saved() {
        if (saved != null) return saved;
        try {
            if (Files.exists(config())) saved = new Gson().fromJson(Files.readString(config()), Saved.class);
        } catch (IOException | RuntimeException e) {
            System.err.println("Taschenhandy: " + e);
        }
        if (saved == null) saved = new Saved();
        return saved;
    }

    private static void save() {
        try {
            Files.createDirectories(config().getParent());
            Files.writeString(config(), new Gson().toJson(saved()));
        } catch (IOException e) {
            System.err.println("Taschenhandy: " + e);
        }
    }

    public static int level() { return saved().level; }

    /** Handy-Lautstaerke 0 bis 10. */
    public static void changeLevel(int step) {
        saved().level = Math.max(0, Math.min(10, level() + step));
        save();
        changedAt = System.currentTimeMillis();
    }

    private static boolean choosing;

    /** Dateiauswahl des Systems; die gewaehlten MP3s werden ins Handy kopiert. */
    /** Oeffnet den Musikordner: MP3s hineinziehen (26.3 hat keinen Dateidialog mehr). */
    static void choose() {
        try {
            String open = System.getProperty("os.name").startsWith("Windows") ? "explorer" : "xdg-open";
            new ProcessBuilder(open, java.nio.file.Files.createDirectories(dir()).toString()).start();
            Net.note = L.t("MP3 in den Ordner ziehen", "Drop MP3 in folder");
        } catch (java.io.IOException e) {
            Net.note = L.t("Ordner geht nicht auf", "Cannot open folder");
        }
    }

    /** MP3 wieder vom Handy loeschen (nur die Kopie, nicht das Original). */
    public static void delete(Path file) {
        if (file.getFileName().toString().equals(playing)) stop();
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            Net.note = L.t("Loeschen ging nicht", "Could not delete");
        }
        refresh();
    }

    /** Schallplatte, deren Lautstaerke sich waehrend des Abspielens aendern laesst. */
    private static final class Disc extends AbstractTickableSoundInstance {
        Disc(SoundEvent sound) {
            super(sound, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = level() / 10f;
        }

        @Override
        public void tick() { volume = level() / 10f; }

        @Override
        public boolean canStartSilent() { return true; }
    }

    private static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("handy_musik");
    }

    private static List<Path> cached;

    /** Ordner nur neu lesen, wenn noetig: diese Liste wird in jedem Bild gebraucht. */
    public static void refresh() { cached = null; }

    public static List<Path> files() {
        if (cached == null) cached = scan();
        return cached;
    }

    private static List<Path> scan() {
        try (var s = Files.list(Files.createDirectories(dir()))) {
            return s.filter(p -> p.toString().toLowerCase().endsWith(".mp3")).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static void add(List<Path> dropped) {
        int n = 0;
        for (Path p : dropped) {
            if (!p.toString().toLowerCase().endsWith(".mp3")) continue;
            try {
                Files.copy(p, Files.createDirectories(dir()).resolve(p.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                n++;
            } catch (IOException e) {
                System.err.println("Taschenhandy: " + e);
            }
        }
        refresh();
        LABELS.clear();
        Net.note = n + L.t(" MP3 hinzugefuegt", " MP3 added");
    }

    public static void stop() {
        song++;
        if (disc != null) Minecraft.getInstance().getSoundManager().stop(disc);
        disc = null;
        playing = "";
        paused = false;
        played = length = 0;
    }

    public static void disc(String name) {
        stop();
        Minecraft mc = Minecraft.getInstance();
        mc.getMusicManager().stopPlaying();
        var sound = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("minecraft", "music_disc." + name));
        disc = new Disc(sound);
        mc.getSoundManager().play(disc);
        playing = name;
        discStart = System.currentTimeMillis();
        length = DISC_SECONDS.getOrDefault(name, 180) * 1000L;
    }

    public static void tick(Minecraft mc) {
        if (disc != null && System.currentTimeMillis() - discStart > length + 1000) next();
        volume = mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(SoundSource.RECORDS) * level() / 10f;
    }

    public static void mp3(Path file) {
        stop();
        Minecraft.getInstance().getMusicManager().stopPlaying();
        playing = file.getFileName().toString();
        int mine = song;
        Thread t = new Thread(() -> {
            SourceDataLine line = null;
            boolean finished = false;
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) { // Laenge bestimmen
                Bitstream scan = new Bitstream(in);
                double total = 0;
                Header h;
                while (mine == song && (h = scan.readFrame()) != null) {
                    total += h.ms_per_frame();
                    scan.closeFrame();
                }
                if (mine == song) length = (long) total;
            } catch (Exception e) {
                System.err.println("Taschenhandy: MP3: " + e);
            }
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
                Bitstream stream = new Bitstream(in);
                Decoder decoder = new Decoder();
                Header header;
                while (mine == song && (header = stream.readFrame()) != null) {
                    if (paused && line != null) {
                        line.stop();
                        while (paused && mine == song) Thread.sleep(50);
                        line.start();
                    }
                    SampleBuffer out = (SampleBuffer) decoder.decodeFrame(header, stream);
                    if (line == null) {
                        AudioFormat format = new AudioFormat(out.getSampleFrequency(), 16, out.getChannelCount(), true, false);
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format);
                        line.start();
                    }
                    byte[] pcm = new byte[out.getBufferLength() * 2];
                    for (int i = 0; i < out.getBufferLength(); i++) {
                        int v = (int) (out.getBuffer()[i] * volume);
                        pcm[2 * i] = (byte) v;
                        pcm[2 * i + 1] = (byte) (v >> 8);
                    }
                    line.write(pcm, 0, pcm.length);
                    stream.closeFrame();
                    if (mine == song) played = line.getMicrosecondPosition() / 1000;
                }
                if (line != null && mine == song) {
                    line.drain();
                    finished = true;
                }
            } catch (Exception e) {
                System.err.println("Taschenhandy: MP3: " + e);
            } finally {
                if (line != null) line.close();
                boolean ok = finished;
                Minecraft.getInstance().execute(() -> {
                    if (mine != song) return;
                    if (ok) next();
                    else stop();
                });
            }
        }, "handy-mp3");
        t.setDaemon(true);
        t.start();
    }
}
