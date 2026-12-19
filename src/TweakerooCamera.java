package swordpilot;

import fi.dy.masa.tweakeroo.config.FeatureToggle;
import fi.dy.masa.tweakeroo.util.CameraEntity;
import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

final class TweakerooCamera {
    private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded("tweakeroo");

    private TweakerooCamera() {}

    static boolean active(Minecraft mc) {
        return INSTALLED && mc.player != null && mc.getCameraEntity() instanceof CameraEntity;
    }

    static boolean handleKey(Minecraft mc, Set<Integer> down, int key, int action) {
        if (!INSTALLED || mc.player == null || mc.gui.screen() != null) return false;
        var toggle = FeatureToggle.TWEAK_FREE_CAMERA;
        var keys = toggle.getKeybind().getKeys();
        if (!keys.contains(key)) return false;
        if (action == InputConstants.RELEASE) down.remove(key);
        if (action == InputConstants.PRESS && down.add(key) && down.containsAll(keys)) {
            if (active(mc)) exit(mc);
            else toggle.setBooleanValue(true);
        }
        return true;
    }

    static void rotate(Minecraft mc, double dx, double dy) {
        if (mc.getCameraEntity() instanceof CameraEntity camera) {
            camera.updateCameraRotations((float) dx, (float) dy);
        }
    }

    static void exit(Minecraft mc) {
        if (!active(mc)) return;
        FeatureToggle.TWEAK_FREE_CAMERA.setBooleanValue(false);
        if (active(mc)) CameraEntity.setCameraState(false, null);
    }
}
