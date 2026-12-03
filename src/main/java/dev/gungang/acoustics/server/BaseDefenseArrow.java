package dev.gungang.acoustics.server;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
/** Fixed-damage skeleton arrow; head impact is 1.5x, no pickups or lingering between waves. Fire arrows also burn. */
public final class BaseDefenseArrow extends AbstractArrow {
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> FIRE=net.minecraft.network.syncher.SynchedEntityData.defineId(BaseDefenseArrow.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private double damage;
    @Override protected void defineSynchedData(){super.defineSynchedData();entityData.define(FIRE,true);}
    private boolean fire(){return entityData.get(FIRE);}
    public BaseDefenseArrow(EntityType<? extends BaseDefenseArrow> type,Level level){super(type,level);pickup=Pickup.DISALLOWED;setNoGravity(true);}
    public void launch(BaseDefenseSoldier owner,Vec3 from,Vec3 direction,double damage,boolean fire){entityData.set(FIRE,fire);setOwner(owner);setPos(from);this.damage=damage;shoot(direction.x,direction.y,direction.z,1.6f,2);}
    @Override protected boolean canHitEntity(Entity entity){return !(entity instanceof BaseDefenseSoldier)&&super.canHitEntity(entity);}
    @Override protected void onHitEntity(EntityHitResult hit){
        if(!level().isClientSide){
            var target=hit.getEntity();boolean head=target instanceof LivingEntity&&hit.getLocation().y>=target.getBoundingBox().maxY-target.getBbHeight()*.25;
            if(target.hurt(damageSources().arrow(this,getOwner()),(float)(damage*(head?BaseDefenseMatch.tuning().combat.arrowHeadshotMultiplier:1)))&&fire()&&target instanceof LivingEntity living&&getOwner() instanceof BaseDefenseSoldier owner){
                var match=MatchManager.baseDefense();if(match!=null)match.burn(living,owner,match.config.combat.fireArrowBurnDamage*owner.statScale(),match.config.combat.fireArrowBurnSeconds);
            }
            discard();
        }
    }
    @Override protected void onHitBlock(BlockHitResult hit){super.onHitBlock(hit);if(!level().isClientSide)discard();}
    @Override public void tick(){super.tick();if(level().isClientSide){if(fire())level().addParticle(net.minecraft.core.particles.ParticleTypes.FLAME,getX(),getY(),getZ(),0,0,0);}else if(tickCount>100||MatchManager.baseDefense()==null)discard();}
    @Override protected net.minecraft.world.item.ItemStack getPickupItem(){return net.minecraft.world.item.ItemStack.EMPTY;}
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);}
}
