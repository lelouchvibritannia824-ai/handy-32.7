package de.taschenhandy;

import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Bild in die Zwischenablage. Java kann das in Minecraft nicht selbst, daher ueber das Betriebssystem. */
public final class Clip {
    private Clip() {}

    public static void copy(Path photo) {
        String path = photo.toAbsolutePath().toString();
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        ProcessBuilder command = os.contains("win")
                ? new ProcessBuilder("powershell", "-NoProfile", "-STA", "-Command",
                        "$ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Windows.Forms,System.Drawing; "
                        + "$i=[System.Drawing.Image]::FromFile($env:HANDY_FOTO); "
                        + "[System.Windows.Forms.Clipboard]::SetImage($i); $i.Dispose()")
                : os.contains("mac")
                ? new ProcessBuilder("osascript", "-e", "on run a", "-e",
                        "set the clipboard to (read (POSIX file (item 1 of a)) as \u00abclass PNGf\u00bb)", "-e", "end run", path)
                : new ProcessBuilder("xclip", "-selection", "clipboard", "-t", "image/png", "-i", path);
        command.environment().put("HANDY_FOTO", path); // so muss der Pfad nicht in Anfuehrungszeichen
        command.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
        Net.note = L.t("Kopiere...", "Copying...");
        CompletableFuture.supplyAsync(() -> {
            try {
                Process p = command.start();
                if (p.waitFor(15, TimeUnit.SECONDS)) return p.exitValue() == 0;
                p.destroy();
            } catch (Exception e) {
                System.err.println("Taschenhandy: " + e);
            }
            return false;
        }).thenAccept(ok -> Minecraft.getInstance().execute(() ->
                Net.note = ok ? L.t("Bild kopiert", "Image copied") : L.t("Kopieren ging nicht", "Copy failed")));
    }
}
