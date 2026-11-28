package dev.gungang.acoustics.server;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.*;

/** PVE hostile, deliberately unrelated to BotEntity and BotManager participant identities. */
public final class BaseDefenseSoldier extends PathfinderMob {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"gungang");
    public static final RegistryObject<EntityType<BaseDefenseSoldier>> TYPE=TYPES.register("base_defense_soldier",()->EntityType.Builder.<BaseDefenseSoldier>of(BaseDefenseSoldier::new,MobCategory.MISC)
            .sized(.6f,1.8f).clientTrackingRange(10).updateInterval(2).noSave().build("gungang:base_defense_soldier"));

    private String role="rifleman";
    private long nextAttack;
    void role(String role){this.role=role;if(role.equals("heavy"))getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(.75);}
    double detectionRange(){return 32;}
    @Override public MobType getMobType(){return MobType.UNDEAD;}
    boolean inMeleeRange(LivingEntity target){double reach=(getBbWidth()+target.getBbWidth())*.5+1.1;return distanceToSqr(target)<=reach*reach;}
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return super.hurt(source,role.equals("heavy")&&source.getEntity()!=null?amount*.65f:amount);}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),Mob.createMobAttributes()
                .add(Attributes.ATTACK_DAMAGE,6).add(Attributes.MAX_HEALTH,100).add(Attributes.MOVEMENT_SPEED,.23).add(Attributes.FOLLOW_RANGE,48).build()));
    }
    public BaseDefenseSoldier(EntityType<? extends PathfinderMob> type,Level level){super(type,level);setPersistenceRequired();setMaxUpStep(1);}
    @Override protected void registerGoals(){}
    @Override protected void dropAllDeathLoot(net.minecraft.world.damagesource.DamageSource source){/* Rewards belong to the match economy. */}
    void fight(LivingEntity target){
        if(target==null||!target.isAlive()||!inMeleeRange(target)||!hasLineOfSight(target)||level().getGameTime()<nextAttack)return;
        nextAttack=level().getGameTime()+20;
        getLookControl().setLookAt(target,30,30);
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        target.hurt(damageSources().mobAttack(this),role.equals("heavy")?10:6);
    }
}
