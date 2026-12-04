package dev.gungang.acoustics.mixin;

import dev.gungang.acoustics.client.WindBlowerVisuals;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The 35 classic blower (bf1:wex) shows wind instead of fire; see {@link WindBlowerVisuals}. */
@Pseudo
@Mixin(targets="com.tacz.guns.client.resource.GunDisplayInstance",remap=false)
public abstract class TaczWindDisplayMixin {
    @Shadow @Final private ResourceLocation displayId;
    @Inject(method="getGunModel",at=@At("RETURN"),require=0)
    private void gungang$tridentModel(CallbackInfoReturnable<Object> cir){
        if(dev.gungang.acoustics.server.Trident.display(displayId))dev.gungang.acoustics.client.TridentVisuals.prepare(cir.getReturnValue());
        // 42 Z-150: the pack's orange view-model beam goes; Cryo broadcasts a white-blue beam (not drawn in the shooter's own first person).
        if(dev.gungang.acoustics.server.Cryo.display(displayId))dev.gungang.acoustics.client.TridentVisuals.prepare(cir.getReturnValue(),"beam_illuminated");
    }
    @Inject(method="getMuzzleFlash",at=@At("RETURN"),cancellable=true,require=0)
    private void gungang$windFlash(CallbackInfoReturnable<Object> cir) {
        // The pack's separate orange muzzle flash otherwise overlays the cold server beam.
        if(dev.gungang.acoustics.server.Cryo.display(displayId)){cir.setReturnValue(null);return;}
        if(dev.gungang.acoustics.server.Trident.display(displayId)){cir.setReturnValue(null);return;}
        if(displayId!=null&&displayId.getNamespace().equals("hlm")&&displayId.getPath().equals("dis_display")){
            cir.setReturnValue(null);return;
        }
        if(WindBlowerVisuals.blower(displayId)){var wind=WindBlowerVisuals.muzzleFlash();if(wind!=null)cir.setReturnValue(wind);}
    }
    @Inject(method="getParticle",at=@At("RETURN"),cancellable=true,require=0)
    private void gungang$windParticle(CallbackInfoReturnable<Object> cir) {
        if(WindBlowerVisuals.blower(displayId)){var wind=WindBlowerVisuals.particle();if(wind!=null)cir.setReturnValue(wind);}
    }
    @Inject(method="getModelTexture",at=@At("RETURN"),cancellable=true,require=0)
    private void gungang$cryoTexture(CallbackInfoReturnable<ResourceLocation> cir) {
        if(dev.gungang.acoustics.server.Cryo.display(displayId))
            cir.setReturnValue(dev.gungang.acoustics.client.CryoVisuals.texture(cir.getReturnValue()));
    }
    @Inject(method="getTracerColor",at=@At("RETURN"),cancellable=true,require=0)
    private void gungang$windTracer(CallbackInfoReturnable<float[]> cir) {
        if(dev.gungang.acoustics.server.Trident.display(displayId)){cir.setReturnValue(new float[]{0,1,1});return;}
        // 42 Z-150: the pack's orange-red beam becomes a cold, bluish white.
        if(dev.gungang.acoustics.server.Cryo.display(displayId)){cir.setReturnValue(new float[]{.84f,.95f,1f});return;}
        if(WindBlowerVisuals.blower(displayId))cir.setReturnValue(WindBlowerVisuals.tracer());
    }
}
