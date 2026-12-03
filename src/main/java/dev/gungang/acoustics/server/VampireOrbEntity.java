package dev.gungang.acoustics.server;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 38 vampire knives' dark orb: drifts straight ahead at a steady speed for its range, passing through bodies, and
 * every drain interval takes health from each enemy within its radius, healing its caster
 * ({@link VampireKnives#drain}). Ends at the end of its range, at a wall (when the setting says so) or when its caster
 * leaves. The client draws it ({@code VampireOrbRenderer}) in the caster's "vampire_orb" colours, sent in the spawn
 * data, with the radius as a slow ring of motes.
 */
public final class VampireOrbEntity extends Entity implements net.minecraftforge.entity.IEntityAdditionalSpawnData {
    private UUID owner;
    private Vec3 velocity=Vec3.ZERO;
    private int lifeTicks=160,nextDrain;
    private double radius=8;
    private int[] colors=EffectColors.server(null,VampireKnives.ORB_COLORS);
    public int[] colors(){return colors;}
    public double radius(){return radius;}

    public VampireOrbEntity(EntityType<? extends VampireOrbEntity> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    void configure(LivingEntity caster,Vec3 direction,double blocksPerSecond,double range,double radius){
        owner=caster.getUUID();this.radius=radius;
        velocity=direction.normalize().scale(blocksPerSecond/20);
        lifeTicks=Math.max(1,(int)Math.ceil(range/Math.max(1e-3,blocksPerSecond)*20));
        colors=EffectColors.server(owner,VampireKnives.ORB_COLORS);
        setDeltaMovement(velocity);
    }
    public LivingEntity caster(){
        if(owner==null||!(level() instanceof ServerLevel server))return null;
        return server.getEntity(owner) instanceof LivingEntity living?living:null;
    }
    @Override protected void defineSynchedData(){}
    @Override public void tick(){
        super.tick();
        var from=position();var to=from.add(velocity);
        if(!level().isClientSide){
            var caster=caster();
            if(caster==null||!caster.isAlive()||tickCount>lifeTicks){vanish();return;}
            if(ExtraGadgetConfig.vampireKnives.orbStopsAtWalls()&&level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this)).getType()!=HitResult.Type.MISS){
                vanish();return;
            }
            if(nextDrain--<=0){
                nextDrain=Math.max(1,(int)Math.round(ExtraGadgetConfig.vampireKnives.orbDrainIntervalSeconds()*20))-1;
                VampireKnives.drain(this,caster);
            }
            if(tickCount%30==0)level().playSound(null,getX(),getY(),getZ(),net.minecraft.sounds.SoundEvents.BEACON_AMBIENT,net.minecraft.sounds.SoundSource.PLAYERS,.6f,.55f);
        }else{
            // The orb's own swirl and, on the radius, a few motes so everyone can tell how far it reaches.
            for(int i=0;i<2;i++)level().addParticle(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(EffectColors.at(colors,random.nextFloat())),1.2f),
                    getX()+(random.nextDouble()-.5)*.8,getY()+(random.nextDouble()-.5)*.8,getZ()+(random.nextDouble()-.5)*.8,0,0,0);
            if(random.nextInt(2)==0)level().addParticle(net.minecraft.core.particles.ParticleTypes.SQUID_INK,getX(),getY(),getZ(),(random.nextDouble()-.5)*.05,(random.nextDouble()-.5)*.05,(random.nextDouble()-.5)*.05);
            for(int i=0;i<3;i++){
                double angle=random.nextDouble()*Math.PI*2;
                level().addParticle(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(colors[0]),.9f),
                        getX()+Math.cos(angle)*radius,getY()-.4+random.nextDouble()*.8,getZ()+Math.sin(angle)*radius,0,.01,0);
            }
        }
        setPos(to.x,to.y,to.z);
    }
    private void vanish(){
        if(level() instanceof ServerLevel server){
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK,getX(),getY(),getZ(),16,.3,.3,.3,.05);
            server.sendParticles(new net.minecraft.core.particles.DustParticleOptions(EffectColors.vector(colors[0]),1.4f),getX(),getY(),getZ(),20,.4,.4,.4,0);
            server.playSound(null,getX(),getY(),getZ(),net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE,net.minecraft.sounds.SoundSource.PLAYERS,.8f,.7f);
        }
        discard();
    }
    @Override public boolean isPickable(){return false;}
    @Override public boolean isPushable(){return false;}
    @Override public boolean shouldRenderAtSqrDistance(double distance){return distance<128*128;}
    @Override public void writeSpawnData(FriendlyByteBuf buffer){
        buffer.writeInt(colors[0]);buffer.writeInt(colors[1]);
        buffer.writeDouble(velocity.x);buffer.writeDouble(velocity.y);buffer.writeDouble(velocity.z);buffer.writeDouble(radius);
    }
    @Override public void readSpawnData(FriendlyByteBuf buffer){
        int first=buffer.readInt(),second=buffer.readInt();colors=new int[]{first&0xFFFFFF,second<0?-1:second&0xFFFFFF};
        velocity=new Vec3(buffer.readDouble(),buffer.readDouble(),buffer.readDouble());radius=buffer.readDouble();
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;lifeTicks=tag.getInt("Life");radius=tag.getDouble("Radius");
        velocity=new Vec3(tag.getDouble("VX"),tag.getDouble("VY"),tag.getDouble("VZ"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag){
        if(owner!=null)tag.putUUID("Owner",owner);tag.putInt("Life",lifeTicks);tag.putDouble("Radius",radius);
        tag.putDouble("VX",velocity.x);tag.putDouble("VY",velocity.y);tag.putDouble("VZ",velocity.z);
    }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
    /** Orbs are not saved with the world: a reloaded orb has no caster left to heal. */
    @Override public boolean shouldBeSaved(){return false;}
}
