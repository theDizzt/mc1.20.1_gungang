package dev.gungang.acoustics.server;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A 43 Voltaic SMG coil ({@link Voltaic}): drawn as a lightning rod blown up to 1 × 1.25 × 1 blocks. Indestructible;
 * a 43 round that hits it charges it for coilChargeSeconds. Charged coils (and charged turrets) within arcRange of each
 * other are joined by a current between their round tops, and the coil and the current shock whoever touches them.
 * <p>The charge's end is synced as the coil's own tick count ({@link #CHARGE_END}), which client and server keep in
 * step, so the client needs no game-time sync to light it up.
 */
public final class VoltaicCoilEntity extends LivingEntity {
    /** Height of the coil: a lightning rod (16 px tall) scaled 1.25 times. */
    public static final float HEIGHT=1.25f;
    /** Height of the centre of the rod's round top (y 12..16 px of 16), where currents meet. */
    public static final double KNOB=14/16.0*HEIGHT;
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(VoltaicCoilEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> CHARGE_END=SynchedEntityData.defineId(VoltaicCoilEntity.class,EntityDataSerializers.INT);
    /** Who charged it last: the current's damage is theirs. */
    private UUID chargedBy;
    /** Server: game time it was placed, to retire the oldest of an owner's coils first. */
    long placedAt;

    public VoltaicCoilEntity(EntityType<? extends LivingEntity> type,Level level){super(type,level);setNoGravity(true);}
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(OWNER,Optional.empty());entityData.define(CHARGE_END,-1);}
    void setup(LivingEntity owner,Vec3 at){
        entityData.set(OWNER,Optional.of(owner.getUUID()));placedAt=level().getGameTime();
        setPos(at.x,at.y,at.z);setYRot(0);yRotO=0;yBodyRot=0;yHeadRot=0;
    }
    /** [10] 점등 mission coil: nobody's, and once joined into a current it stays lit for the round. */
    private boolean mission,lit;
    void mission(Vec3 at){
        mission=true;placedAt=level().getGameTime();setPos(at.x,at.y,at.z);
        setCustomName(net.minecraft.network.chat.Component.literal("미션 코일").withStyle(net.minecraft.ChatFormatting.YELLOW));setCustomNameVisible(true);
    }
    boolean missionCoil(){return mission;}
    boolean lit(){return lit;}
    /** Joined into a current this tick. */
    void joined(){
        if(!mission||lit)return;lit=true;setGlowingTag(true);
        setCustomName(net.minecraft.network.chat.Component.literal("미션 코일 · 점등").withStyle(net.minecraft.ChatFormatting.GOLD));
        level().playSound(null,blockPosition(),net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,net.minecraft.sounds.SoundSource.PLAYERS,1.5f,1.2f);
    }
    public UUID owner(){return entityData.get(OWNER).orElse(null);}
    UUID chargedBy(){return chargedBy!=null?chargedBy:owner();}
    public boolean charged(){return tickCount<entityData.get(CHARGE_END);}
    /** Seconds of charge left (0 when out), for the client's glow. */
    public float chargeLeft(float partial){return Math.max(0,(entityData.get(CHARGE_END)-tickCount-partial)/20f);}
    void charge(int ticks,UUID by){entityData.set(CHARGE_END,Math.max(entityData.get(CHARGE_END),tickCount+ticks));if(by!=null)chargedBy=by;}
    /** The round top the currents join at. */
    public Vec3 knob(){return position().add(0,KNOB,0);}

    /** Only 43 rounds do anything: they charge the coil. Nothing destroys it. */
    @Override public boolean hurt(DamageSource source,float amount){
        if(level().isClientSide||isRemoved())return false;
        if(Voltaic.bullet(source.getDirectEntity()))Voltaic.coilHit(this,source.getEntity());
        return false;
    }
    @Override public boolean isInvulnerableTo(DamageSource source){return !Voltaic.bullet(source.getDirectEntity());}
    @Override public void tick(){
        super.tick();setDeltaMovement(Vec3.ZERO);
        if(level().isClientSide){
            if(charged()&&random.nextInt(4)==0){
                var k=knob();
                level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,k.x+(random.nextDouble()-.5)*.9,k.y+(random.nextDouble()-.5)*.3,k.z+(random.nextDouble()-.5)*.9,0,0,0);
            }
            return;
        }
        if(SafeZones.contains(this))discard();
    }
    @Override public void travel(Vec3 input){}
    @Override public void move(MoverType type,Vec3 movement){}
    @Override public boolean isInWall(){return false;}
    @Override public boolean isPickable(){return !isRemoved();}
    @Override public boolean isPushable(){return false;}
    @Override public boolean canBeCollidedWith(){return false;}
    @Override public void knockback(double strength,double x,double z){}
    @Override public void push(double x,double y,double z){}
    @Override protected void pushEntities(){}
    @Override public boolean shouldShowName(){return isCustomNameVisible();}
    @Override public Iterable<ItemStack> getArmorSlots(){return java.util.List.of();}
    @Override public ItemStack getItemBySlot(EquipmentSlot slot){return ItemStack.EMPTY;}
    @Override public void setItemSlot(EquipmentSlot slot,ItemStack stack){}
    @Override public HumanoidArm getMainArm(){return HumanoidArm.RIGHT;}
    /** Coils belong to a match: not kept with the world. */
    @Override public boolean shouldBeSaved(){return false;}
    @Override public void readAdditionalSaveData(CompoundTag tag){discard();}
    @Override public void addAdditionalSaveData(CompoundTag tag){}
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
