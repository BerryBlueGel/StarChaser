package swordpilot.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swordpilot.SwordPilot;

@Mixin(value = MouseHandler.class, priority = 1200)
abstract class MouseMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow @Final private SmoothDouble smoothTurnX;
    @Shadow @Final private SmoothDouble smoothTurnY;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void swordPilotButtons(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if ((window == 0 || window == mc.getWindow().handle())
                && SwordPilot.INSTANCE.mouse(mc, button.button(), action)) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void swordPilotScroll(long window, double x, double y, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (SwordPilot.INSTANCE.scroll(mc, y) || SwordPilot.INSTANCE.freeCameraLocked(mc) || SwordPilot.INSTANCE.controls(mc)) ci.cancel();
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void swordPilotLook(double elapsed, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        SwordPilot pilot = SwordPilot.INSTANCE;
        if (pilot.turnCamera(mc, elapsed) && !pilot.freeCameraLocked(mc)) {
            accumulatedDX = 0;
            accumulatedDY = 0;
            smoothTurnX.reset();
            smoothTurnY.reset();
            ci.cancel();
        }
    }

    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void swordPilotRedirectLook(LocalPlayer player, double dx, double dy) {
        if (!SwordPilot.INSTANCE.rotateObserver(Minecraft.getInstance(), dx, dy)) player.turn(dx, dy);
    }
}
