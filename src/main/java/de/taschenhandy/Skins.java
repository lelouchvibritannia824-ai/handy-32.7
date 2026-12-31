package de.taschenhandy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Skin-Gesichter zu Spielnamen, direkt von Mojang. */
public final class Skins {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Map<String, Identifier> FACES = new HashMap<>();
    private static final Set<String> ASKED = new HashSet<>();

    /** Selbst gewaehlte Profilbilder: Kontoname -> Minecraft-Name. */
    public static final Map<String, String> CHOSEN = new HashMap<>();

    private Skins() {}

    /** null, solange geladen wird oder wenn es keinen Skin gibt. */
    public static Identifier face(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        key = CHOSEN.getOrDefault(key, key).toLowerCase(Locale.ROOT);
        if (key.matches("[a-z0-9_]{3,16}") && ASKED.add(key)) load(key);
        return FACES.get(key);
    }

    private static CompletableFuture<byte[]> get(String url) {
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(r -> {
                    if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
                    return r.body();
                });
    }

    private static JsonObject json(byte[] b) {
        return JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static void load(String name) {
        get("https://api.mojang.com/users/profiles/minecraft/" + name)
                .thenCompose(b -> get("https://sessionserver.mojang.com/session/minecraft/profile/" + json(b).get("id").getAsString()))
                .thenCompose(b -> {
                    String value = json(b).getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
                    String url = json(Base64.getDecoder().decode(value)).getAsJsonObject("textures")
                            .getAsJsonObject("SKIN").get("url").getAsString();
                    return get(url.replace("http://", "https://"));
                })
                .thenAccept(png -> Minecraft.getInstance().execute(() -> register(name, png)))
                .exceptionally(e -> null); // ohne Skin bleibt der Anfangsbuchstabe
    }

    private static void register(String name, byte[] png) {
        try (NativeImage skin = NativeImage.read(new ByteArrayInputStream(png))) {
            NativeImage face = new NativeImage(8, 8, false);
            for (int x = 0; x < 8; x++) {
                for (int y = 0; y < 8; y++) {
                    int hat = skin.getPixel(40 + x, 8 + y);
                    face.setPixel(x, y, (hat >>> 24) >= 128 ? hat : skin.getPixel(8 + x, 8 + y) | 0xFF000000);
                }
            }
            Identifier id = Identifier.fromNamespaceAndPath("taschenhandy", "face/" + name);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "taschenhandy_face", face));
            FACES.put(name, id);
        } catch (Exception e) {
            System.err.println("Taschenhandy: Skin: " + e);
        }
    }
}
