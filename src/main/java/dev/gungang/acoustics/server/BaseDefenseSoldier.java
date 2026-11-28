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
    boolean gunFailed(){return failed;}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH,100).add(Attributes.MOVEMENT_SPEED,.23).add(Attributes.FOLLOW_RANGE,48).build()));
    }
    public BaseDefenseSoldier(EntityType<? extends PathfinderMob> type,Level level){super(type,level);setPersistenceRequired();setMaxUpStep(1);}
    @Override protected void registerGoals(){}
    @Override protected void dropAllDeathLoot(net.minecraft.world.damagesource.DamageSource source){/* Rewards belong to the match economy. */}
    void fight(net.minecraft.server.level.ServerPlayer target){
        if(failed||target==null||!hasLineOfSight(target))return;
        var d=target.getEyePosition().subtract(getEyePosition());
        float yaw=(float)(Math.toDegrees(Math.atan2(d.z,d.x))-90);
        float pitch=(float)-Math.toDegrees(Math.atan2(d.y,Math.sqrt(d.x*d.x+d.z*d.z)));
        setYRot(yaw);setYHeadRot(yaw);setXRot(pitch);
        try{
            if(gun==null)gun=new BotGun(this);
            // Deliberate spread keeps the basic rifleman imperfect; TaCZ supplies real projectiles/reloads.
            gun.fire(pitch+(random.nextFloat()-.5f)*5,yaw+(random.nextFloat()-.5f)*5);
        }catch(ReflectiveOperationException|RuntimeException error){
            failed=true;com.mojang.logging.LogUtils.getLogger().error("[GunGang] PVE soldier gun failed",error);
        }
    }
}
