package swordpilot.mixin;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swordpilot.SwordPilot;

@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
    private void swordPilotHold(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        Boolean held = SwordPilot.INSTANCE.held((KeyMapping) (Object) this, mc);
        if (held != null) cir.setReturnValue(held);
    }

    @Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
    private void swordPilotClick(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && SwordPilot.INSTANCE.consume((KeyMapping) (Object) this, mc)) {
            cir.setReturnValue(true);
        }
    }
}
