package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.*;

/**
 * 기지방어: a fallen teammate lies where they died as a mannequin in their skin. A teammate's defibrillator aimed at it
 * brings them back on the spot ({@link BaseDefenseMatch#reviveAt}). It cannot be hurt, picked or pushed, and goes away
 * by itself once its owner is no longer dead (revived, round over, match closed).
 */
public final class DefenseCorpse extends LivingEntity {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"gungang");
    public static final RegistryObject<EntityType<DefenseCorpse>> TYPE=TYPES.register("defense_corpse",()->EntityType.Builder.<DefenseCorpse>of(DefenseCorpse::new,MobCategory.MISC)
            .sized(.9f,.45f).clientTrackingRange(10).updateInterval(20).noSave().build("gungang:defense_corpse"));
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(DefenseCorpse.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> TEAM=SynchedEntityData.defineId(DefenseCorpse.class,EntityDataSerializers.STRING);
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),LivingEntity.createLivingAttributes().build()));
    }
    public DefenseCorpse(EntityType<? extends LivingEntity> type,Level level){super(type,level);setInvulnerable(true);}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(OWNER,Optional.empty());entityData.define(TEAM,"");}
    static DefenseCorpse spawn(net.minecraft.server.level.ServerPlayer dead){
        var corpse=TYPE.get().create(dead.level());if(corpse==null)return null;
        corpse.entityData.set(OWNER,Optional.of(dead.getUUID()));
        corpse.entityData.set(TEAM,dead.getTeam()==null?"":dead.getTeam().getName());
        corpse.setCustomName(net.minecraft.network.chat.Component.literal(ProgressionService.name(dead)+" · 제세동기로 부활"));corpse.setCustomNameVisible(true);
        corpse.moveTo(dead.getX(),Math.max(dead.getY(),dead.level().getMinBuildHeight()+1),dead.getZ(),dead.getYRot(),0);
        corpse.yBodyRot=dead.getYRot();corpse.yHeadRot=dead.getYRot();
        return dead.level().addFreshEntity(corpse)?corpse:null;
    }
    public UUID owner(){return entityData.get(OWNER).orElse(null);}
    /** Whether {@code user} (player or bot) is on the fallen player's team. */
    public boolean allied(Entity user){
        String team=entityData.get(TEAM);
        return user!=null&&!team.isEmpty()&&user.getTeam()!=null&&team.equals(user.getTeam().getName())&&!user.getUUID().equals(owner());
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide)return;
        var match=MatchManager.baseDefense();var owner=owner();
        if(match==null||owner==null||!match.deadMember(owner))discard();
    }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override protected void doPush(Entity entity){}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean canBeSeenAsEnemy(){return false;}
    @Override public boolean shouldShowName(){return true;}
    @Override public Iterable<ItemStack> getArmorSlots(){return List.of();}
    @Override public ItemStack getItemBySlot(EquipmentSlot slot){return ItemStack.EMPTY;}
    @Override public void setItemSlot(EquipmentSlot slot,ItemStack stack){}
    @Override public HumanoidArm getMainArm(){return HumanoidArm.RIGHT;}
}
