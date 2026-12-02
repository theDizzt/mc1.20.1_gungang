package dev.gungang.acoustics.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(net.minecraft.client.multiplayer.ClientLevel.ClientLevelData.class)
public abstract class DarkMoonTimeMixin {
    @Inject(method="getDayTime",at=@At("RETURN"),cancellable=true)
    private void moon$time(CallbackInfoReturnable<Long> ci){
        // Cover all render passes without feeding the artificial time back into client ticking.
        if(!dev.gungang.acoustics.client.DarkMoonClient.renderingFrame)return;
        float blend=dev.gungang.acoustics.client.DarkMoonClient.skyBlend(net.minecraft.client.Minecraft.getInstance().getFrameTime());if(blend<=0)return;
        long original=ci.getReturnValue(),day=Math.floorMod(original,24000L);
        long delta=Math.floorMod(18000-day+12000,24000)-12000;
        long time=day+Math.round(delta*blend);
        ci.setReturnValue(Math.floorMod(time,24000L));
    }
}
