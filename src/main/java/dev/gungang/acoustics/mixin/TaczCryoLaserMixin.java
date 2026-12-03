package dev.gungang.acoustics.mixin;

import dev.gungang.acoustics.server.Cryo;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cover the functional muzzle laser, including TaCZ's accelerated renderer. */
@Pseudo
@Mixin(targets = "com.tacz.guns.util.LaserColorUtil", remap = false)
public abstract class TaczCryoLaserMixin {
    @Inject(method = "getLaserColor(Lnet/minecraft/world/item/ItemStack;Lcom/tacz/guns/client/resource/pojo/display/LaserConfig;)I",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void gungang$cryoLaser(ItemStack stack, @Coerce Object config, CallbackInfoReturnable<Integer> cir) {
        if (Cryo.is(stack)) cir.setReturnValue(0x66D1FF);
    }

    @Inject(method = "getLaserColor(Lnet/minecraft/world/item/ItemStack;)I",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void gungang$cryoLaserDefault(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (Cryo.is(stack)) cir.setReturnValue(0x66D1FF);
    }
}
