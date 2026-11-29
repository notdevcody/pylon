package pl.tomgirl.pylon.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pl.tomgirl.pylon.window.DirectWindowAlpha;

@Pseudo
@Mixin(targets = "net.minecraft.unmapped.C_03140863", remap = false)
abstract class DirectWorldMixin {
    @WrapOperation(method = "m_63866511(IFJ)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/unmapped/C_37925375;m_10221654(I)V"), require = 0)
    private void pylon$clearOpaqueDirectWorld(int bits, Operation<Void> original) {
        DirectWindowAlpha.clearWorld(bits, () -> original.call(bits));
    }
}
