package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.*;

/** Match-owned structures: physical entities, no terrain edits or saved-world residue. */
public final class BaseDefenseFacility extends LivingEntity {
    public enum Kind {
        WALL("방벽"),TURRET("자동포탑"),SUPPLY("보급소");
        public final String label;
        Kind(String label){this.label=label;}
        public String key(){return name().toLowerCase(Locale.ROOT);}
        public static Kind parse(String key){try{return valueOf(key.toUpperCase(Locale.ROOT));}catch(RuntimeException e){throw new IllegalArgumentException("없는 시설 종류: "+key);}}
    }
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"gungang");
    public static final RegistryObject<EntityType<BaseDefenseFacility>> TYPE=TYPES.register("base_defense_facility",()->EntityType.Builder.<BaseDefenseFacility>of(BaseDefenseFacility::new,MobCategory.MISC).sized(1,2).clientTrackingRange(10).updateInterval(3).noSave().build("gungang:base_defense_facility"));
    private static final EntityDataAccessor<Integer> KIND=SynchedEntityData.defineId(BaseDefenseFacility.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(BaseDefenseFacility.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> CONSTRUCTION=SynchedEntityData.defineId(BaseDefenseFacility.class,EntityDataSerializers.BOOLEAN);
    public boolean construction(){return entityData.get(CONSTRUCTION);}
    public void construction(boolean value){entityData.set(CONSTRUCTION,value);refreshDimensions();}
    private static final EntityDataAccessor<Boolean> CARGO=SynchedEntityData.defineId(BaseDefenseFacility.class,EntityDataSerializers.BOOLEAN);
    void cargo(boolean value){entityData.set(CARGO,value);}
    public boolean cargo(){return entityData.get(CARGO);}
    void cargoCarrier(UUID id){entityData.set(OWNER,Optional.ofNullable(id));}
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){
        TYPES.register(bus);bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e)->e.put(TYPE.get(),LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH,500).build()));
    }
    public BaseDefenseFacility(EntityType<? extends LivingEntity> type,Level level){super(type,level);setNoGravity(true);}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(KIND,0);entityData.define(OWNER,Optional.empty());entityData.define(CARGO,false);entityData.define(CONSTRUCTION,false);}
    public Kind kind(){return Kind.values()[Math.max(0,Math.min(2,entityData.get(KIND)))];}
    public UUID owner(){return entityData.get(OWNER).orElse(null);}
    public void setup(Kind kind,UUID owner,float maximum,float health){entityData.set(KIND,kind.ordinal());entityData.set(OWNER,Optional.of(owner));getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);setHealth(Math.min(maximum,health));refreshDimensions();}
    @Override public EntityDimensions getDimensions(Pose pose){return EntityDimensions.fixed(1,construction()?1:kind()==Kind.WALL?2:1.25f);}
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key){super.onSyncedDataUpdated(key);if(KIND.equals(key)||CONSTRUCTION.equals(key))refreshDimensions();}
    @Override public void tick(){super.tick();setDeltaMovement(Vec3.ZERO);if(!level().isClientSide&&(MatchManager.baseDefense()==null||!(construction()?MatchManager.baseDefense().supplies().owns(this):cargo()?MatchManager.baseDefense().missions().owns(this):MatchManager.baseDefense().facilities().owns(this))))discard();}
    /** A tower's built-in supply module: fixed to its tower, never damaged or taken back. */
    public static final String MODULE="gungang_supply_module";
    public boolean module(){return getTags().contains(MODULE);}
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){
        if(module()||cargo())return false;
        if(level().isClientSide||!isAlive()||!construction()&&source.getEntity() instanceof net.minecraft.world.entity.player.Player)return false;
        invulnerableTime=0;boolean result=super.hurt(source,amount);if(getHealth()<=0)discard();return result;
    }
    @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
        if(!level().isClientSide&&player instanceof net.minecraft.server.level.ServerPlayer p&&hand==net.minecraft.world.InteractionHand.MAIN_HAND){
            var match=MatchManager.baseDefense();if(match!=null)try{if(construction()){if(!p.isShiftKeyDown()&&CombatGadgets.is(p.getMainHandItem(),"defense_block"))match.supplies().placeBlock(p,p.getMainHandItem());else match.supplies().repairBlock(p,this);}else match.facilities().interact(p,this);}catch(IllegalArgumentException e){p.sendSystemMessage(net.minecraft.network.chat.Component.literal(e.getMessage()));}
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override public boolean isPickable(){return isAlive()&&!cargo();}
    @Override public boolean canBeCollidedWith(){return isAlive()&&!cargo();}
    @Override public boolean isPushable(){return false;}
    @Override public void move(MoverType type,Vec3 movement){setDeltaMovement(Vec3.ZERO);}
    @Override public void knockback(double strength,double x,double z){}
    @Override public void push(double x,double y,double z){}
    @Override public void push(Entity e){}
    @Override protected void pushEntities(){}
    @Override protected void dropAllDeathLoot(net.minecraft.world.damagesource.DamageSource source){}
    @Override public Iterable<ItemStack> getArmorSlots(){return List.of();}
    @Override public ItemStack getItemBySlot(EquipmentSlot slot){return ItemStack.EMPTY;}
    @Override public void setItemSlot(EquipmentSlot slot,ItemStack stack){}
    @Override public HumanoidArm getMainArm(){return HumanoidArm.RIGHT;}
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);}
}
