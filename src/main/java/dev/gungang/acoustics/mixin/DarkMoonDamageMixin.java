package dev.gungang.acoustics.mixin;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin({LivingEntity.class,net.minecraft.world.entity.player.Player.class})
public abstract class DarkMoonDamageMixin {
    @Unique private float moon$health,moon$absorption;
    @Inject(method="actuallyHurt",at=@At("HEAD"))
    private void moon$before(DamageSource source,float damage,CallbackInfo ci){moon$health=((LivingEntity)(Object)this).getHealth();moon$absorption=((LivingEntity)(Object)this).getAbsorptionAmount();}
    @Inject(method="actuallyHurt",at=@At("RETURN"))
    private void moon$after(DamageSource source,float damage,CallbackInfo ci){dev.gungang.acoustics.server.DarkMoon.dealt((LivingEntity)(Object)this,source,moon$health,moon$absorption);}
}
