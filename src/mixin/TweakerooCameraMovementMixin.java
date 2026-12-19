package swordpilot.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swordpilot.SwordPilot;

@Pseudo
@Mixin(targets = "fi.dy.masa.tweakeroo.util.CameraEntity", remap = false)
abstract class TweakerooCameraMovementMixin {
    @Inject(method = "movementTick", at = @At("HEAD"), require = 0)
    private static void swordPilotBeginCameraInput(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        SwordPilot.INSTANCE.readObserverMovement(mc != null && SwordPilot.INSTANCE.freeCameraLocked(mc));
    }

    @Inject(method = "movementTick", at = @At("RETURN"), require = 0)
    private static void swordPilotEndCameraInput(CallbackInfo ci) {
        SwordPilot.INSTANCE.readObserverMovement(false);
    }
}
