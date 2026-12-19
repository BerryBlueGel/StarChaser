package swordpilot.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swordpilot.SwordPilot;

@Pseudo
@Mixin(targets = "fi.dy.masa.tweakeroo.util.CameraUtils", remap = false)
abstract class TweakerooFreeCameraRulesMixin {
    @Inject(method = {"shouldPreventPlayerInputs", "shouldPreventPlayerMovement"},
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void swordPilotAllowBody(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        SwordPilot pilot = SwordPilot.INSTANCE;
        if (mc != null && pilot.freeCameraLocked(mc) && pilot.controls(mc)) cir.setReturnValue(false);
    }
}
