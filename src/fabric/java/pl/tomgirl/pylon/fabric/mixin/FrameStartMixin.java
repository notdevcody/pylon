package pl.tomgirl.pylon.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.tomgirl.pylon.window.DirectWindowAlpha;

@Mixin(targets = "net.minecraft.client.Minecraft", remap = false)
abstract class FrameStartMixin {
    @Inject(method = "m_97212553()V", at = @At("HEAD"), require = 0)
    private void pylon$resetDirectAlpha(CallbackInfo ci) {
        DirectWindowAlpha.resetFrame(this);
    }
}
