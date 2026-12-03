package dev.gungang.acoustics.mixin;

import dev.gungang.acoustics.server.SmartLock;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GunsmithLib's lock-on search: a candidate that is not a foe ({@link SmartLock}) yields no hit position, so it is skipped. */
@Pseudo
@Mixin(targets="mod.chloeprime.gunsmithlib.api.util.TargetSearcher",remap=false)
public abstract class SmartLockTargetMixin {
    @Inject(method="getEstimatedHitPos",at=@At("HEAD"),cancellable=true,require=0)
    private static void gungang$foesOnly(LivingEntity shooter,Entity target,float partial,CallbackInfoReturnable<Optional<?>> cir){
        if(!SmartLock.lockable(shooter,target))cir.setReturnValue(Optional.empty());
    }
}
