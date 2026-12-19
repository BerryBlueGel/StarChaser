package swordpilot.mixin;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swordpilot.PilotHud;
@Mixin(LevelExtractor.class)
abstract class SkyMixin {
    @Shadow @Final private LevelRenderState levelRenderState;
    @Inject(method="extract",at=@At("RETURN"))
    private void starTide(CallbackInfo ci){PilotHud.sky(levelRenderState);}
}
