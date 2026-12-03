package dev.gungang.acoustics.server;

import java.util.ArrayDeque;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/**
 * One thrown 38 vampire knife: straight, gravity-free flight for its life, one hit, then gone. A knife that hurts a
 * body heals its thrower ({@link VampireKnives#lifesteal}): the hit sound, the thrower's hit confirmation and the
 * crimson drain beam from the victim to the thrower follow.
 */
public final class VampireKnifeEntity extends ThrowableItemProjectile implements net.minecraftforge.entity.IEntityAdditionalSpawnData {
    private double damage,lifesteal;
    private int lifeTicks=40;
    /** Client only: recent positions for the crimson glow trail, newest first. */
    public final ArrayDeque<Vec3> trail=new ArrayDeque<>();
    public static final int TRAIL_POINTS=8;
    /**
     * The thrower's "vampire_knives" effect colours ({@link EffectColors}), sent in the spawn data: Forge's spawn
     * packet does not carry the projectile owner, so the client cannot look them up itself.
     */
    private int[] colors=EffectColors.server(null,VampireKnives.KNIFE_COLORS);
    public int[] colors(){return colors;}
    @Override public void writeSpawnData(net.minecraft.network.FriendlyByteBuf buffer){
        var owner=getOwner();int[] c=EffectColors.server(owner==null?null:owner.getUUID(),VampireKnives.KNIFE_COLORS);
        buffer.writeInt(c[0]);buffer.writeInt(c[1]);
    }
    @Override public void readSpawnData(net.minecraft.network.FriendlyByteBuf buffer){
        int first=buffer.readInt(),second=buffer.readInt();
        colors=new int[]{first&0xFFFFFF,second<0?-1:second&0xFFFFFF};
    }

    public VampireKnifeEntity(EntityType<? extends VampireKnifeEntity> type,Level level){super(type,level);setNoGravity(true);}
    @Override protected Item getDefaultItem(){return GadgetItems.VAMPIRE_DAGGER.get();}
    @Override protected float getGravity(){return 0;}
    void configure(double damage,double lifesteal,int lifeTicks){this.damage=damage;this.lifesteal=lifesteal;this.lifeTicks=Math.max(1,lifeTicks);}
    private boolean ally(Entity entity){
        if(!(getOwner() instanceof LivingEntity owner))return false;
        if(entity==owner)return true;
        if(owner instanceof Player thrower&&entity instanceof Player victim&&!thrower.canHarmPlayer(victim))return true;
        return owner.isAlliedTo(entity);
    }
    @Override protected boolean canHitEntity(Entity entity){
        return super.canHitEntity(entity)&&entity instanceof LivingEntity&&!entity.isSpectator()&&!ally(entity)
                &&!(entity instanceof VampireKnifeEntity);
    }
    @Override protected void onHitEntity(EntityHitResult result){
        super.onHitEntity(result);
        if(level().isClientSide)return;
        var target=(LivingEntity)result.getEntity();
        boolean[] damaged={false};
        if(!SafeZones.contains(target)&&!LobbyManager.respawning(target.getUUID())){
            // All the knives of a throw can land in the same tick: each one is its own hit.
            target.invulnerableTime=0;
            CombatRules.quietly(()->damaged[0]=target.hurt(damageSources().thrown(this,getOwner()),(float)damage));
        }
        if(damaged[0]&&getOwner() instanceof LivingEntity owner)VampireKnives.lifesteal(owner,target,lifesteal,true);
        impact(result.getLocation(),false);
        discard();
    }
    @Override protected void onHitBlock(BlockHitResult result){
        super.onHitBlock(result);
        if(level().isClientSide)return;
        GimmickEntity.hit(level(),result.getBlockPos(),(float)damage);
        impact(result.getLocation(),true);
        discard();
    }
    private void impact(Vec3 at,boolean block){
        if(!(level() instanceof net.minecraft.server.level.ServerLevel server))return;
        server.playSound(null,at.x,at.y,at.z,block?net.minecraft.sounds.SoundEvents.TRIDENT_HIT_GROUND:net.minecraft.sounds.SoundEvents.TRIDENT_HIT,
                net.minecraft.sounds.SoundSource.PLAYERS,.45f,block?1.7f:1.5f);
        if(block)server.sendParticles(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(colors[0]),.7f),at.x,at.y,at.z,4,.05,.05,.05,0);
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            trail.addFirst(position());
            while(trail.size()>TRAIL_POINTS)trail.removeLast();
            if(random.nextInt(3)==0)level().addParticle(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(EffectColors.at(colors,random.nextFloat())),.6f),getX(),getY(),getZ(),0,0,0);
        }else if(tickCount>lifeTicks)discard();
    }
    @Override public boolean isOnFire(){return false;}
    @Override public void addAdditionalSaveData(CompoundTag tag){
        super.addAdditionalSaveData(tag);
        tag.putDouble("Damage",damage);tag.putDouble("Lifesteal",lifesteal);tag.putInt("Life",lifeTicks);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag){
        super.readAdditionalSaveData(tag);
        damage=tag.getDouble("Damage");lifesteal=tag.getDouble("Lifesteal");lifeTicks=Math.max(1,tag.getInt("Life"));
    }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
