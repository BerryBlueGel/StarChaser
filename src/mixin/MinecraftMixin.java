package swordpilot.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swordpilot.SwordPilot;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Shadow private void pick(float partialTick) {}
    @Unique private boolean swordPilotBodyPick;
    @Unique private HitResult swordPilotPreviousHit;
    @Unique private Entity swordPilotPreviousEntity;

    @Inject(method = "tick", at = @At("HEAD"))
    private void swordPilotBeginTick(CallbackInfo ci) {
        SwordPilot.INSTANCE.beginTick((Minecraft) (Object) this);
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void swordPilotPrepareInput(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        SwordPilot.INSTANCE.prepareInput(mc, () -> {
            if (SwordPilot.INSTANCE.freeCameraLocked(mc)) {
                if (!swordPilotBodyPick) {
                    swordPilotPreviousHit = mc.hitResult;
                    swordPilotPreviousEntity = mc.crosshairPickEntity;
                    swordPilotBodyPick = true;
                }
                mc.hitResult = mc.player.raycastHitResult(1, mc.player);
                mc.crosshairPickEntity = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
            } else pick(1.0F);
        });
    }

    @Inject(method = "handleKeybinds", at = @At("TAIL"))
    private void swordPilotRestoreCameraPick(CallbackInfo ci) {
        if (!swordPilotBodyPick) return;
        Minecraft mc = (Minecraft) (Object) this;
        mc.hitResult = swordPilotPreviousHit;
        mc.crosshairPickEntity = swordPilotPreviousEntity;
        swordPilotBodyPick = false;
        swordPilotPreviousHit = null;
        swordPilotPreviousEntity = null;
    }
}
