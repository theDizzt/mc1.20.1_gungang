package dev.gungang.acoustics.server;

import java.util.*;
import dev.gungang.acoustics.GungangAcoustics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class ToeWeapon {
    private static final Map<UUID,ToeTrailEntity> TRAILS=new HashMap<>();
    /** Players holding left click (sprint), with the fraction of a block of length consumed so far. */
    private static final Map<UUID,Double> SPRINTING=new HashMap<>();
    private static final UUID SPRINT_SPEED=UUID.fromString("5f0b7f4e-3c1a-4d8e-9b62-0c7d1e9a4b37");
    /** Growth pauses while sprinting, so the length drops exactly at the configured rate. */
    public static boolean sprinting(LivingEntity owner){return owner!=null&&SPRINTING.containsKey(owner.getUUID());}
    private static int length(net.minecraft.world.item.ItemStack stack){
        var tag=stack.getOrCreateTag();return tag.contains("ToeLength")?tag.getInt("ToeLength"):ExtraGadgetConfig.toe.initialLength();
    }
    /** Left click pressed or released. Starts only on a press, off cooldown and above the minimum length. */
    public static void sprint(net.minecraft.server.level.ServerPlayer player,boolean down){
        if(!down){stopSprint(player,true);return;}
        if(sprinting(player))return;
        var stack=player.getMainHandItem();
        if(!ToeItem.is(stack)||!allowed(player)||Cryo.frozen(player)||GluedEffect.glued(player)||ToeItem.cooldown(player.level(),stack)>0||length(stack)<=ExtraGadgetConfig.toe.initialLength())return;
        SPRINTING.put(player.getUUID(),0.0);
        var speed=player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if(speed!=null){
            // On top of the primary's own speed: 150% total from the loadout's 120%.
            speed.removeModifier(SPRINT_SPEED);
            speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SPRINT_SPEED,"GunGang toe sprint",
                    ExtraGadgetConfig.toe.sprintMovementSpeed()/100/LoadoutAttributes.primarySpeed(player)-1,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }
    /** Ends the sprint; {@code cooldown} starts the left-click cooldown on the carried toe. */
    static void stopSprint(LivingEntity owner,boolean cooldown){
        if(SPRINTING.remove(owner.getUUID())==null)return;
        var speed=owner.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);if(speed!=null)speed.removeModifier(SPRINT_SPEED);
        var stack=ToeItem.carried(owner);
        if(cooldown&&!stack.isEmpty()){
            int ticks=ExtraGadgetConfig.ticks(ExtraGadgetConfig.toe.sprintCooldownSeconds());var tag=stack.getOrCreateTag();
            tag.putLong("ToeCooldownEnd",owner.level().getGameTime()+ticks);tag.putInt("ToeCooldownTicks",ticks);
        }
    }
    /** One tick of sprinting: spends length, and stops (forced) at the minimum length or off the toe. */
    private static void sprintTick(net.minecraft.server.MinecraftServer server){
        var c=ExtraGadgetConfig.toe;
        for(var id:new ArrayList<>(SPRINTING.keySet())){
            var player=server.getPlayerList().getPlayer(id);
            if(player==null){SPRINTING.remove(id);continue;}
            var stack=player.getMainHandItem();
            // 42 빙결 ends a sprint (the trail behind stays).
            if(!ToeItem.is(stack)||!allowed(player)||Cryo.frozen(player)||GluedEffect.glued(player)){stopSprint(player,true);continue;}
            double spent=SPRINTING.get(id)+c.sprintLengthPerSecond()/20;
            var tag=stack.getOrCreateTag();long interval=Math.max(1,Math.round(c.growthSeconds()*20));
            long growth=tag.contains("ToeGrowthTicks")?tag.getLong("ToeGrowthTicks"):Math.max(0,length(stack)-c.initialLength())*interval;
            while(spent>=1&&growth>0){spent-=1;growth=Math.max(0,growth-interval);}
            tag.putLong("ToeGrowthTicks",growth);
            int length=Math.min(c.maximumLength(),c.initialLength()+(int)(growth/interval));tag.putInt("ToeLength",length);
            if(length<=c.initialLength())stopSprint(player,true);else SPRINTING.put(id,spent);
        }
    }
    static boolean aliveEquipped(LivingEntity owner){
        return owner!=null&&owner.isAlive()&&!owner.isDeadOrDying()&&!owner.isRemoved()&&!owner.isSpectator()
                &&!ToeItem.carried(owner).isEmpty()&&!LobbyManager.respawning(owner.getUUID());
    }
    static boolean allowed(LivingEntity owner){
        return aliveEquipped(owner)&&!SafeZones.contains(owner)&&!FreeForAllMatch.blocked(owner)
                &&!LobbyManager.inEitherSpawn(owner.level(),owner.getBoundingBox());
    }
    public static void reset(LivingEntity owner){
        stopSprint(owner,false);
        var trail=TRAILS.remove(owner.getUUID());if(trail!=null)trail.discard();
        resetStack(ToeItem.carried(owner));
        if(owner instanceof net.minecraft.world.entity.player.Player player)for(var stack:player.getInventory().items)resetStack(stack);
    }
    private static void resetStack(net.minecraft.world.item.ItemStack stack){
        if(ToeItem.is(stack)){var tag=stack.getOrCreateTag();tag.putInt("ToeLength",ExtraGadgetConfig.toe.initialLength());tag.putLong("ToeGrowthTicks",0);tag.remove("ToeCooldownEnd");tag.remove("ToeCooldownTicks");}
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void death(net.minecraftforge.event.entity.living.LivingDeathEvent event){reset(event.getEntity());}
    @SubscribeEvent public static void respawn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent event){reset(event.getEntity());}
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){reset(event.getEntity());}
    static void ensureLoadout(java.nio.file.Path directory)throws java.io.IOException{DefaultWeapons.ensure(directory,"39","39_toe.json");}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        // Do not rely on entity ticks: an old trail can be in an unloaded chunk after death/teleport.
        sprintTick(event.getServer());
        TRAILS.entrySet().removeIf(e->{var trail=e.getValue();if(trail.validOwner())return false;trail.discard();return true;});
        var bodies=new ArrayList<LivingEntity>(event.getServer().getPlayerList().getPlayers());bodies.addAll(BotManager.entities());
        for(var owner:bodies){
            if(!aliveEquipped(owner)){reset(owner);continue;}
            // Protected areas remove the geometry but preserve both length and partial growth progress.
            if(!allowed(owner))continue;
            var existing=TRAILS.get(owner.getUUID());
            if(existing!=null){if(existing.ownedBy(owner))continue;reset(owner);}
            var level=(ServerLevel)owner.level();var trail=GadgetItems.TOE_TRAIL.get().create(level);
            if(trail!=null){trail.start(owner);if(level.addFreshEntity(trail))TRAILS.put(owner.getUUID(),trail);}
        }
        slams(bodies);
    }

    // ---- body slam: running into an enemy hits them for the spike length and shoves them back ----
    /** Each body's position at the end of the last tick, for its own movement (players move on their client). */
    private static final Map<UUID,net.minecraft.world.phys.Vec3> LAST_POSITION=new HashMap<>();
    /** Game time a rammer may hit a target again: rammer UUID → target UUID → time. */
    private static final Map<UUID,Map<UUID,Long>> SLAMMED=new HashMap<>();
    private static void slams(List<LivingEntity> bodies){
        var c=ExtraGadgetConfig.toe;var seen=new HashSet<UUID>();
        for(var owner:bodies){
            var position=owner.position();var previous=LAST_POSITION.put(owner.getUUID(),position);seen.add(owner.getUUID());
            if(previous==null||!ToeItem.is(owner.getMainHandItem())||!allowed(owner))continue;
            var trail=TRAILS.get(owner.getUUID());if(trail==null)continue;
            var motion=new net.minecraft.world.phys.Vec3(position.x-previous.x,0,position.z-previous.z);
            double speed=motion.length()*20;
            // A teleport or respawn is not a charge.
            if(speed<c.slamMinimumSpeed()||speed>60)continue;
            var heading=motion.normalize();long now=owner.level().getGameTime();
            var reach=owner.getBoundingBox().inflate(.15,0,.15);
            for(var target:owner.level().getEntitiesOfClass(LivingEntity.class,reach,t->t!=owner&&HiddenWeaponTargets.valid(t))){
                if(!VampireKnives.enemy(owner,target)||SafeZones.contains(target)||FreeForAllMatch.blocked(target)
                        ||LobbyManager.respawning(target.getUUID())||LobbyManager.inEitherSpawn(owner.level(),target.getBoundingBox()))continue;
                var away=new net.minecraft.world.phys.Vec3(target.getX()-owner.getX(),0,target.getZ()-owner.getZ());
                if(away.lengthSqr()<1e-6)away=heading;else away=away.normalize();
                // Only a charge into them: moving toward the target, not brushing past or backing off.
                if(heading.dot(away)<.5)continue;
                var times=SLAMMED.computeIfAbsent(owner.getUUID(),id->new HashMap<>());
                if(now<times.getOrDefault(target.getUUID(),Long.MIN_VALUE))continue;
                times.put(target.getUUID(),now+ExtraGadgetConfig.ticks(c.slamCooldownSeconds()));
                // Two toes colliding bounce off each other once, not once for each one's own charge.
                if(steady(target))SLAMMED.computeIfAbsent(target.getUUID(),id->new HashMap<>()).put(owner.getUUID(),now+ExtraGadgetConfig.ticks(c.slamCooldownSeconds()));
                slam(owner,trail,target,away,length(ToeItem.carried(owner)));
            }
        }
        LAST_POSITION.keySet().retainAll(seen);SLAMMED.keySet().retainAll(seen);
    }
    private static void slam(LivingEntity owner,ToeTrailEntity trail,LivingEntity target,net.minecraft.world.phys.Vec3 away,int length){
        var c=ExtraGadgetConfig.toe;var level=(ServerLevel)owner.level();
        float amount=(float)(c.slamDamagePerLength()*length);
        if(amount>0){
            int immunity=target.invulnerableTime;target.invulnerableTime=0;
            // Through the trail like the spikes (the toe's own melee is cancelled); our shove replaces vanilla knockback.
            CombatRules.quietly(()->target.hurt(owner.damageSources().indirectMagic(trail,owner),amount));
            if(target.isAlive())target.invulnerableTime=Math.min(immunity,target.invulnerableTime);
        }
        if(!target.isAlive())return;
        // Two toes colliding push each other apart: the steady stance (no knockback) gives way to another toe.
        boolean bothToes=steady(target);
        var resistance=target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        double strength=c.slamKnockback()*(bothToes?1:1-Math.max(0,Math.min(1,resistance==null?0:resistance.getValue())));
        if(strength>0){
            // The rammer owns a fall the shove causes (kill and damage credit), and in a toe clash the other way too.
            DamageCredit.wind(target,owner);shove(target,away,strength);
            if(bothToes&&owner.isAlive()){DamageCredit.wind(owner,target);shove(owner,away.reverse(),strength);}
        }
        level.playSound(null,target.getX(),target.getY(),target.getZ(),net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_KNOCKBACK,net.minecraft.sounds.SoundSource.PLAYERS,1,.8f);
        level.playSound(null,target.getX(),target.getY(),target.getZ(),net.minecraft.sounds.SoundEvents.IRON_GOLEM_ATTACK,net.minecraft.sounds.SoundSource.PLAYERS,.7f,1.1f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,target.getX(),target.getY()+target.getBbHeight()*.5,target.getZ(),10,.3,.3,.3,.2);
    }
    /** Integrate vanilla vertical drag/gravity to find a velocity whose apex is the configured height. */
    public static double jumpVelocity(double height){
        double low=0,high=3;
        for(int i=0;i<30;i++){double v=(low+high)/2,y=0;for(double step=v;step>0;step=(step-.08)*.98)y+=step;if(y<height)low=v;else high=v;}
        return (low+high)/2;
    }
    @SubscribeEvent public static void jump(net.minecraftforge.event.entity.living.LivingEvent.LivingJumpEvent event){
        var entity=event.getEntity();var stack=ToeItem.carried(entity);if(stack.isEmpty())return;
        double height=entity.level().isClientSide?stack.getOrCreateTag().getDouble("ToeJumpHeight"):ExtraGadgetConfig.toe.jumpHeight();
        if(entity.level().isClientSide&&!stack.getOrCreateTag().contains("ToeJumpHeight"))height=3;
        var velocity=entity.getDeltaMovement();entity.setDeltaMovement(velocity.x,jumpVelocity(height),velocity.z);entity.hasImpulse=true;
    }
    @SubscribeEvent public static void attack(net.minecraftforge.event.entity.player.AttackEntityEvent event){
        var p=event.getEntity();if(ToeItem.is(p.getMainHandItem())||ToeItem.blocksSecondary(p,p.getMainHandItem()))event.setCanceled(true);
    }
    @SubscribeEvent public static void use(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event){
        if(ToeItem.blocksSecondary(event.getEntity(),event.getItemStack()))event.setCanceled(true);
    }
    @SubscribeEvent public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        if(event.getSource().getEntity() instanceof LivingEntity owner&&event.getSource().getDirectEntity()==owner
                &&(ToeItem.is(owner.getMainHandItem())||ToeItem.blocksSecondary(owner,owner.getMainHandItem())))event.setCanceled(true);
    }
    /** Shoves {@code body} along {@code direction} (horizontal, unit) with a little lift, past its knockback resistance. */
    private static void shove(LivingEntity body,net.minecraft.world.phys.Vec3 direction,double strength){
        var velocity=body.getDeltaMovement();
        var push=new net.minecraft.world.phys.Vec3(velocity.x*.3+direction.x*strength,Math.max(velocity.y,.3*Math.min(1,strength)+.1),velocity.z*.3+direction.z*strength);
        if(body instanceof net.minecraft.server.level.ServerPlayer player)PlayerImpulse.apply(player,push);
        else{body.setDeltaMovement(push);body.hasImpulse=true;body.hurtMarked=true;}
    }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){TRAILS.clear();SPRINTING.clear();LAST_POSITION.clear();SLAMMED.clear();}
    // ---- steady stance: 39 in the main hand ignores knockback and pushes ----
    private static final java.util.UUID STEADY=java.util.UUID.fromString("0b6f3d52-9c1e-4e57-a3a8-2d4e7c915b60");
    /** Holding 39 in the main hand: knockback and pushes (wind, slams, jet impacts, shotgun shoves) do not move this body. */
    public static boolean steady(net.minecraft.world.entity.Entity entity){return entity instanceof LivingEntity living&&ToeItem.is(living.getMainHandItem());}
    /**
     * Full knockback resistance while 39 is held: vanilla knockback and every GunGang push that scales by the
     * knockback-resistance attribute (CombatRules, knockback shotgun, arc shock, the blower's blast) drops to zero.
     */
    @SubscribeEvent public static void stance(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event){
        var body=event.getEntity();if(body.level().isClientSide)return;
        var attribute=body.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);if(attribute==null)return;
        boolean held=steady(body),has=attribute.getModifier(STEADY)!=null;
        if(held&&!has)attribute.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(STEADY,"gungang toe steady",1,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
        else if(!held&&has)attribute.removeModifier(STEADY);
    }
    private ToeWeapon(){}
}
