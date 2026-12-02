package dev.gungang.acoustics.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
public abstract class DarkMoonSkyMixin {
    @Inject(method="renderSky",at=@At("HEAD")) private void moon$start(CallbackInfo ci){dev.gungang.acoustics.client.DarkMoonClient.renderingSky=true;}
    @Inject(method="renderSky",at=@At("RETURN")) private void moon$end(CallbackInfo ci){dev.gungang.acoustics.client.DarkMoonClient.renderingSky=false;}
}
