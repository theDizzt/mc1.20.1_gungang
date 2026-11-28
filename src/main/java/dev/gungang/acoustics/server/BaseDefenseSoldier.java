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
    private BotGun gun;
    private boolean failed;
    private String role="rifleman";
    private long nextShot;
    void role(String role){this.role=role;if(role.equals("heavy"))getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(.75);}
    double detectionRange(){return role.equals("sniper")?72:48;}
    double holdRange(){return switch(role){case "assault"->8;case "sniper"->36;case "heavy"->16;default->24;};}
    boolean sniper(){return role.equals("sniper");}
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return super.hurt(source,role.equals("heavy")&&source.getEntity()!=null?amount*.65f:amount);}
    boolean gunFailed(){return failed;}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH,100).add(Attributes.MOVEMENT_SPEED,.23).add(Attributes.FOLLOW_RANGE,48).build()));
    }
    public BaseDefenseSoldier(EntityType<? extends PathfinderMob> type,Level level){super(type,level);setPersistenceRequired();setMaxUpStep(1);}
    @Override protected void registerGoals(){}
    @Override protected void dropAllDeathLoot(net.minecraft.world.damagesource.DamageSource source){/* Rewards belong to the match economy. */}
    void fight(LivingEntity target){
        if(failed||target==null||!hasLineOfSight(target)||level().getGameTime()<nextShot)return;
        nextShot=level().getGameTime()+(role.equals("sniper")?32:role.equals("heavy")?8:4);
        var d=target.getEyePosition().subtract(getEyePosition());
        float yaw=(float)(Math.toDegrees(Math.atan2(d.z,d.x))-90);
        float pitch=(float)-Math.toDegrees(Math.atan2(d.y,Math.sqrt(d.x*d.x+d.z*d.z)));
        setYRot(yaw);setYHeadRot(yaw);setXRot(pitch);
        try{
            if(gun==null)gun=new BotGun(this);
            // Deliberate spread keeps the basic rifleman imperfect; TaCZ supplies real projectiles/reloads.
            float spread=role.equals("sniper")?.4f:role.equals("assault")?7:role.equals("heavy")?6:5;
            gun.fire(pitch+(random.nextFloat()-.5f)*spread,yaw+(random.nextFloat()-.5f)*spread);
        }catch(ReflectiveOperationException|RuntimeException error){
            failed=true;com.mojang.logging.LogUtils.getLogger().error("[GunGang] PVE soldier gun failed",error);
        }
    }
}
