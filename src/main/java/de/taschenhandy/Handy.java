package de.taschenhandy;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/** Zustand des Handys: zu, klein (in der Hand), gross (Mitte) oder Kamera. */
public final class Handy {
    public enum Mode { CLOSED, SMALL, BIG, CAMERA }

    public static Mode mode = Mode.CLOSED;
    public static float zoom = 1f;
    public static boolean wide, videoMode, tall;
    public static boolean handsInF5; // Kamera wird auch in F5 als 3D-Handy gezeichnet
    private static CameraType before = CameraType.FIRST_PERSON;
    private static int shot;
    private static boolean hudBefore;

    private Handy() {}

    /** Z: zu -> klein -> gross -> zu */
    public static void cycle(Minecraft mc) {
        switch (mode) {
            case CLOSED -> mode = Mode.SMALL;
            case SMALL -> openBig(mc);
            case BIG -> { mode = Mode.CLOSED; mc.gui.setScreen(null); }
            case CAMERA -> stopCamera(mc);
        }
    }

    public static void openBig(Minecraft mc) {
        mode = Mode.BIG;
        mc.gui.setScreen(new PhoneScreen());
    }

    public static void startCamera(Minecraft mc) {
        before = mc.options.getCameraType();
        zoom = 1f;
        mode = Mode.CAMERA;
        mc.gui.setScreen(null);
    }

    public static void stopCamera(Minecraft mc) {
        if (shot > 0) hideHud(mc, hudBefore);
        shot = 0;
        mc.options.setCameraType(before);
        zoom = 1f;
        mode = Mode.SMALL;
    }

    public static void zoom(double step) {
        zoom = (float) Math.max(1, Math.min(8, zoom * (step > 0 ? 1.25 : 0.8)));
    }

    public static void takePhoto(Minecraft mc) {
        if (shot > 0 || Video.recording()) return;
        hudBefore = mc.gui.hud.isHidden();
        hideHud(mc, true);
        shot = 4; // ein paar Ticks warten, bis ein Bild ohne HUD gezeichnet ist
    }

    public static void tick(Minecraft mc) {
        if (shot > 0 && --shot == 0) {
            Photos.capture(mc);
            hideHud(mc, hudBefore);
        }
    }

    // 26.3 kennt nur noch "umschalten" fuer F1
    private static void hideHud(Minecraft mc, boolean hidden) {
        if (mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
    }
}
