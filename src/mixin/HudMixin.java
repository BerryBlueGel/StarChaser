package swordpilot.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swordpilot.PilotHud;

@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void swordPilotHud(GuiGraphicsExtractor graphics, DeltaTracker time, CallbackInfo ci) {
        PilotHud.render(Minecraft.getInstance(), graphics, time.getGameTimeDeltaPartialTick(false));
    }
}
