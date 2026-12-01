package dev.gungang.acoustics.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
public abstract class DarkMoonSkyColorMixin {
    @Inject(method="getSkyColor",at=@At("RETURN"),cancellable=true)
    private void moon$color(net.minecraft.world.phys.Vec3 at,float partial,CallbackInfoReturnable<net.minecraft.world.phys.Vec3> ci){
        float b=dev.gungang.acoustics.client.DarkMoonClient.skyBlend(partial);if(b>0)ci.setReturnValue(ci.getReturnValue().lerp(new net.minecraft.world.phys.Vec3(.015,.02,.07),b));
    }
    @Inject(method="getSkyDarken(F)F",at=@At("RETURN"),cancellable=true)
    private void moon$light(float partial,CallbackInfoReturnable<Float> ci){
        float b=dev.gungang.acoustics.client.DarkMoonClient.skyBlend(partial);if(b>0)ci.setReturnValue(net.minecraft.util.Mth.lerp(b,ci.getReturnValue(),.2f));
    }
    @Inject(method="getStarBrightness",at=@At("RETURN"),cancellable=true)
    private void moon$stars(float partial,CallbackInfoReturnable<Float> ci){
        float b=dev.gungang.acoustics.client.DarkMoonClient.skyBlend(partial);if(b>0)ci.setReturnValue(net.minecraft.util.Mth.lerp(b,ci.getReturnValue(),.5f));
    }
}
