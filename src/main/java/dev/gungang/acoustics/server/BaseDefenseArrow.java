package dev.gungang.acoustics.server;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
/** Fixed-damage skeleton arrow; head impact is 1.5x, no pickups or lingering between waves. */
public final class BaseDefenseArrow extends AbstractArrow {
    private double damage;
    public BaseDefenseArrow(EntityType<? extends BaseDefenseArrow> type,Level level){super(type,level);pickup=Pickup.DISALLOWED;setNoGravity(true);}
    public void launch(BaseDefenseSoldier owner,Vec3 from,Vec3 direction,double damage){setOwner(owner);setPos(from);this.damage=damage;shoot(direction.x,direction.y,direction.z,1.6f,2);}
    @Override protected boolean canHitEntity(Entity entity){return !(entity instanceof BaseDefenseSoldier)&&super.canHitEntity(entity);}
    @Override protected void onHitEntity(EntityHitResult hit){
        if(!level().isClientSide){
            var target=hit.getEntity();boolean head=target instanceof LivingEntity&&hit.getLocation().y>=target.getBoundingBox().maxY-target.getBbHeight()*.25;
            target.hurt(damageSources().arrow(this,getOwner()),(float)(damage*(head?1.5:1)));
            discard();
        }
    }
    @Override protected void onHitBlock(BlockHitResult hit){super.onHitBlock(hit);if(!level().isClientSide)discard();}
    @Override public void tick(){super.tick();if(!level().isClientSide&&(tickCount>100||MatchManager.baseDefense()==null))discard();}
    @Override protected net.minecraft.world.item.ItemStack getPickupItem(){return net.minecraft.world.item.ItemStack.EMPTY;}
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(){return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);}
}
