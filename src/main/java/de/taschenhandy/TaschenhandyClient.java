package de.taschenhandy;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.resources.Identifier;

public class TaschenhandyClient implements ClientModInitializer {
    public static KeyMapping pause, open, photo, camera, rotate, back;

    @Override
    public void onInitializeClient() {
        // GLFW_KEY_Y ist auf deutschen Tastaturen die Taste "Z"
        open = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.taschenhandy.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, KeyMapping.Category.register(Identifier.fromNamespaceAndPath("taschenhandy", "main"))));
        // ohne eigene Taste macht weiterhin die mittlere Maustaste das Foto
        photo = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.taschenhandy.photo",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), open.getCategory()));
        camera = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.taschenhandy.camera",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), open.getCategory()));
        rotate = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.taschenhandy.rotate",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_H, open.getCategory()));
        back = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.taschenhandy.back",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_B, open.getCategory()));
        pause = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.taschenhandy.pause",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_K, open.getCategory()));
        Net.load();

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (mc.player == null) return;
            while (open.consumeClick()) {
                if (mc.gui.screen() == null) Handy.cycle(mc);
            }
            while (camera.consumeClick()) {
                if (mc.gui.screen() != null) continue;
                if (Handy.mode == Handy.Mode.CAMERA) Handy.stopCamera(mc);
                else Handy.startCamera(mc);
            }
            while (rotate.consumeClick()) {
                if (mc.gui.screen() == null) Phone.turn();
            }
            if (mc.gui.screen() == null && Handy.mode == Handy.Mode.CAMERA) {
                while (mc.options.keyAttack.consumeClick()) { // Linksklick: Foto <-> Video
                    if (!Video.recording()) Handy.videoMode = !Handy.videoMode;
                }
                mc.options.keyAttack.setDown(false);
            }
            while (pause.consumeClick()) {
                if (mc.gui.screen() == null) Phone.pause();
            }
            while (back.consumeClick()) {
                if (mc.gui.screen() != null) continue;
                if (Handy.mode == Handy.Mode.CAMERA) Handy.stopCamera(mc);
                else if (Handy.mode == Handy.Mode.SMALL) Phone.backOrClose();
            }
            boolean shoot = false;
            while (photo.consumeClick()) shoot = true;
            if (shoot && mc.gui.screen() == null && Handy.mode == Handy.Mode.CAMERA) shutter(mc);
            if (mc.gui.screen() == null && (Handy.mode == Handy.Mode.SMALL || Handy.mode == Handy.Mode.CAMERA)) {
                boolean middle = false;
                while (mc.options.keyPickItem.consumeClick()) middle = true;
                if (middle && Handy.mode == Handy.Mode.CAMERA) {
                    if (photo.isUnbound()) shutter(mc);
                } else if (middle) Phone.click();
            }
            if (Handy.mode == Handy.Mode.BIG) {
                if (mc.gui.screen() == null) Handy.mode = Handy.Mode.SMALL;
                else if (mc.gui.screen() instanceof PhoneScreen s && !s.isTyping()) walk(mc);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null) return;
            Handy.tick(mc);
            Video.tick(mc);
            Net.tick(mc);
            Music.tick(mc);
            Others.tick(mc);
            Games.tick();
            Call.tick(mc);
            TikTok.TT.tick(mc);
            TikTok.YT.tick(mc);
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("taschenhandy", "hud"), Hud::render);

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            if (Handy.mode == Handy.Mode.CAMERA) Handy.stopCamera(mc);
            Handy.mode = Handy.Mode.CLOSED;
            Call.hangUp();
            Music.stop();
            Others.clear();
            TikTok.TT.pause();
            TikTok.YT.pause();
        });
    }

    private static void shutter(Minecraft mc) {
        Phone3D.pressed = System.currentTimeMillis();
        if (Handy.videoMode) Video.toggle(mc);
        else Handy.takePhoto(mc);
    }

    /** Bei offenem grossen Handy die Lauftasten weiterreichen. */
    private static void walk(Minecraft mc) {
        Options o = mc.options;
        for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) {
            // Umschalt-Tasten wuerden bei jedem Tick hin- und herspringen
            if (k == o.keyShift && o.toggleCrouch().get() || k == o.keySprint && o.toggleSprint().get()) continue;
            InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(k);
            if (key.getType() == InputConstants.Type.KEYBOARD && key.getValue() >= 0) {
                k.setDown(InputConstants.isKeyDown(key.getValue()));
            }
        }
    }
}
