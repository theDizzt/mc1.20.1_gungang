package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 냉기 (cold) and 빙결 (frozen), first dealt by 42 Z-150 Cryogenic Beam (item config cryo_beam).
 * <ul>
 * <li>Each accepted beam hit deals a fixed damage with no knockback, slows the body by slowPercent for slowSeconds and
 * counts as contact. Contact (hits no further apart than contactGraceSeconds) raises 냉기 from 0 to 100 % over
 * freezeContactSeconds.</li>
 * <li>At 100 % the body is 빙결 for freezeSeconds: encased in ice, unable to move or act (it still falls), then thaws
 * back to 0 %.</li>
 * <li>Without contact for decayDelaySeconds, 냉기 drops by decayPercentPerSecond. While burning (molotov, flamethrower,
 * any fire) both the drop and the frozen time run fireMultiplier times as fast.</li>
 * <li>A health pack clears 냉기 unless the body is already frozen; recovery potions and defibrillators do not.</li>
 * </ul>
 * The victim and the attacker see 냉기 % on a blue 보조 체력바; only the frozen body sees the 빙결 countdown.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class Cryo {
    public static final String GUN="halor6:sentinel_beam_h5";
    public static boolean is(ItemStack stack){return stack!=null&&stack.hasTag()&&GUN.equals(stack.getTag().getString("GunId"));}
    public static boolean display(net.minecraft.resources.ResourceLocation id){return id!=null&&id.getNamespace().equals("halor6")&&id.getPath().equals("sentinel_beam_h5_display");}
    static boolean bullet(Entity direct){return direct instanceof Las5Damage.BulletAccess bullet&&GUN.equals(String.valueOf(bullet.getGunId()));}

    private static final UUID SLOW=UUID.fromString("5b0e2f6c-6a37-4c1e-9d2b-1f7d0c3a42c1"),FROZEN=UUID.fromString("9c4a7e21-3b55-4f0e-8a61-2d9f3e6b7a10");
    private static final class Chill {
        double cold;long contact=Long.MIN_VALUE/2,slowUntil;double frozenLeft;int frozenTotal;long fireAt=Long.MIN_VALUE/2;
        /** Facing when frozen: mobs (Custom NPCs, vanilla) keep it instead of turning toward targets. */
        float yaw,pitch;
        UUID attacker;
    }
    private static final Map<LivingEntity,Chill> CHILL=new WeakHashMap<>();
    /** The body each attacker chilled last, and when: the attacker's 냉기 bar follows it for a few seconds. */
    private record Mark(LivingEntity victim,long at){}
    private static final Map<UUID,Mark> CHILLING=new HashMap<>();
    /** Beam bullets that already struck a body: TaCZ's armour-piercing second hit does nothing. */
    private static final Map<Entity,Set<UUID>> STRUCK=new WeakHashMap<>();
    /** Bodies a beam hit this tick: their knockback is dropped. */
    private static final Map<LivingEntity,Long> NO_KNOCKBACK=new WeakHashMap<>();

    private static ExtraGadgetConfig.CryoBeam config(){return ExtraGadgetConfig.cryoBeam;}
    private static int ticks(double seconds){return Math.max(1,(int)Math.round(seconds*20));}

    /** Frozen bodies in {@code level} (any living entity, not only players and bots), for the client status sync. */
    static List<LivingEntity> frozenIn(ServerLevel level){
        var list=new ArrayList<LivingEntity>();
        for(var e:CHILL.entrySet())if(e.getValue().frozenLeft>0&&e.getKey().level()==level&&e.getKey().isAlive())list.add(e.getKey());
        return list;
    }
    public static boolean frozen(LivingEntity body){var c=CHILL.get(body);return c!=null&&c.frozenLeft>0;}
    /** 0..100. */
    public static double cold(LivingEntity body){var c=CHILL.get(body);return c==null?0:c.frozenLeft>0?100:c.cold;}

    /** Adds 냉기 contact from {@code attacker}; any cold source (weapon, entity) may call this every tick it touches. */
    public static void contact(LivingEntity body,LivingEntity attacker){
        if(body.level().isClientSide||!body.isAlive()||body.isSpectator()||LobbyManager.respawning(body.getUUID()))return;
        long now=body.level().getGameTime();var c=CHILL.computeIfAbsent(body,b->new Chill());
        c.contact=now;if(attacker!=null&&attacker!=body){c.attacker=attacker.getUUID();CHILLING.put(attacker.getUUID(),new Mark(body,now));}
    }
    /** Health pack: clears 냉기 unless already frozen. Returns whether there was any. */
    public static boolean warm(LivingEntity body){
        var c=CHILL.get(body);if(c==null||c.frozenLeft>0||c.cold<=0)return false;
        c.cold=0;c.contact=Long.MIN_VALUE/2;return true;
    }
    public static boolean warmable(LivingEntity body){var c=CHILL.get(body);return c!=null&&c.frozenLeft<=0&&c.cold>0;}
    public static void clear(LivingEntity body){var c=CHILL.remove(body);if(c!=null)release(body);}

    /** Beam reach in blocks. */
    private static final double BEAM_RANGE=96;
    /**
     * The pack's orange view-model beam is stripped ({@link dev.gungang.acoustics.client.TridentVisuals}); every shot
     * is traced here and broadcast so the shooter (either view) and everyone watching see a white-blue beam.
     */
    @SubscribeEvent public static void beam(net.minecraftforge.event.entity.EntityJoinLevelEvent event){
        if(event.getLevel().isClientSide||!(event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile bullet)||!bullet(bullet))return;
        var motion=bullet.getDeltaMovement();if(motion.lengthSqr()<1e-6)return;
        var owner=bullet.getOwner();var start=bullet.position();var end=start.add(motion.normalize().scale(BEAM_RANGE));
        var block=bullet.level().clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,bullet));
        if(block.getType()!=net.minecraft.world.phys.HitResult.Type.MISS)end=block.getLocation();
        var hit=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(bullet.level(),bullet,start,end,bullet.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e->e!=owner&&e.isPickable()&&!e.isSpectator(),.3f);
        if(hit!=null)end=hit.getLocation();
        var packet=new GungangNetwork.CryoShot(owner==null?-1:owner.getId(),start.x,start.y,start.z,end.x,end.y,end.z);
        var target=owner!=null?net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->owner)
                :net.minecraftforge.network.PacketDistributor.NEAR.with(()->new net.minecraftforge.network.PacketDistributor.TargetPoint(start.x,start.y,start.z,BEAM_RANGE,bullet.level().dimension()));
        GungangNetwork.CHANNEL.send(target,packet);
    }

    // ---- hits ----
    @SubscribeEvent(priority=EventPriority.HIGH) public static void attack(net.minecraftforge.event.entity.living.LivingAttackEvent event){
        var victim=event.getEntity();var direct=event.getSource().getDirectEntity();
        if(victim.level().isClientSide||!bullet(direct))return;
        var struck=STRUCK.get(direct);if(struck!=null&&struck.contains(victim.getUUID()))event.setCanceled(true);
    }
    /** The beam's fixed damage replaces the pack's (headshots and distance included). */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        var victim=event.getEntity();var direct=event.getSource().getDirectEntity();if(victim.level().isClientSide)return;
        if(event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FIRE)){var c=CHILL.get(victim);if(c!=null)c.fireAt=victim.level().getGameTime();}
        if(!bullet(direct))return;
        if(!STRUCK.computeIfAbsent(direct,d->new HashSet<>()).add(victim.getUUID())){event.setCanceled(true);return;}
        event.setAmount((float)config().damage());
        NO_KNOCKBACK.put(victim,victim.level().getGameTime());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void struck(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        var victim=event.getEntity();var direct=event.getSource().getDirectEntity();
        if(event.isCanceled()||victim.level().isClientSide||!bullet(direct))return;
        var attacker=event.getSource().getEntity() instanceof LivingEntity living?living:null;
        contact(victim,attacker);
        var c=CHILL.get(victim);if(c!=null)c.slowUntil=victim.level().getGameTime()+ticks(config().slowSeconds());
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void knockback(net.minecraftforge.event.entity.living.LivingKnockBackEvent event){
        var body=event.getEntity();Long at=NO_KNOCKBACK.get(body);
        if(at!=null&&!body.level().isClientSide&&at==body.level().getGameTime())event.setCanceled(true);
    }

    // ---- ticking ----
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||CHILL.isEmpty())return;
        var c=config();
        for(var it=CHILL.entrySet().iterator();it.hasNext();){
            var entry=it.next();var body=entry.getKey();var chill=entry.getValue();
            if(body.isRemoved()||!body.isAlive()||body.isSpectator()||LobbyManager.respawning(body.getUUID())){release(body);it.remove();continue;}
            long now=body.level().getGameTime();
            double rate=body.isOnFire()||now-chill.fireAt<=20?c.fireMultiplier():1;
            if(chill.frozenLeft>0){
                chill.frozenLeft-=rate;
                hold(body,chill);
                if(chill.frozenLeft<=0){thaw(body);chill.cold=0;chill.contact=Long.MIN_VALUE/2;}
            }else{
                long since=now-chill.contact;
                if(since<=ticks(c.contactGraceSeconds()))chill.cold+=100.0/ticks(c.freezeContactSeconds());
                else if(since>=ticks(c.decayDelaySeconds()))chill.cold-=c.decayPercentPerSecond()/20*rate;
                chill.cold=Math.max(0,Math.min(100,chill.cold));
                if(chill.cold>=100){chill.frozenTotal=ticks(c.freezeSeconds());chill.frozenLeft=chill.frozenTotal;chill.yaw=body.getYRot();chill.pitch=body.getXRot();freeze(body);}
            }
            slow(body,chill.frozenLeft<=0&&now<chill.slowUntil);
            if(chill.frozenLeft<=0&&chill.cold<=0&&now>=chill.slowUntil){release(body);it.remove();}
        }
    }
    private static void freeze(LivingEntity body){
        modifier(body,FROZEN,-1,true);
        if(body instanceof net.minecraft.world.entity.Mob mob)mob.getNavigation().stop();
        body.stopUsingItem();
        if(body.level() instanceof ServerLevel level){
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,Blocks.ICE.defaultBlockState()),body.getX(),body.getY()+body.getBbHeight()/2,body.getZ(),60,body.getBbWidth()*.6,body.getBbHeight()*.4,body.getBbWidth()*.6,.15);
            level.sendParticles(ParticleTypes.SNOWFLAKE,body.getX(),body.getY()+body.getBbHeight()/2,body.getZ(),30,body.getBbWidth()*.6,body.getBbHeight()*.4,body.getBbWidth()*.6,.05);
            level.playSound(null,body.blockPosition(),SoundEvents.GLASS_PLACE,SoundSource.PLAYERS,1,.6f);
            level.playSound(null,body.blockPosition(),SoundEvents.POWDER_SNOW_STEP,SoundSource.PLAYERS,1,.8f);
        }
    }
    private static void thaw(LivingEntity body){
        modifier(body,FROZEN,0,false);
        if(body.level() instanceof ServerLevel level){
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,Blocks.ICE.defaultBlockState()),body.getX(),body.getY()+body.getBbHeight()/2,body.getZ(),80,body.getBbWidth()*.6,body.getBbHeight()*.45,body.getBbWidth()*.6,.25);
            level.playSound(null,body.blockPosition(),SoundEvents.GLASS_BREAK,SoundSource.PLAYERS,1,1.1f);
        }
    }
    /** While frozen: no walking (it still falls), no AI movement, no held use. */
    private static void hold(LivingEntity body,Chill chill){
        var motion=body.getDeltaMovement();
        if(motion.x!=0||motion.z!=0){
            var still=new net.minecraft.world.phys.Vec3(0,Math.min(0,motion.y),0);
            if(body instanceof ServerPlayer player)PlayerImpulse.apply(player,still);
            else{body.setDeltaMovement(still);body.hurtMarked=true;}
        }
        if(body instanceof net.minecraft.world.entity.Mob mob){
            mob.getNavigation().stop();mob.setJumping(false);
            // Mobs and Custom NPCs keep their AI running: hold the frozen facing so they do not track anyone.
            mob.setYRot(chill.yaw);mob.setXRot(chill.pitch);mob.setYHeadRot(chill.yaw);mob.setYBodyRot(chill.yaw);mob.yRotO=chill.yaw;mob.yHeadRotO=chill.yaw;mob.yBodyRotO=chill.yaw;
        }
        if(body.isUsingItem())body.stopUsingItem();
        body.setSprinting(false);
    }
    private static void slow(LivingEntity body,boolean on){
        double amount=-config().slowPercent()/100;
        // Path-walking bots move attribute squared, so they take the root to slow down by the same share.
        if(body instanceof net.minecraft.world.entity.Mob)amount=-(1-Math.sqrt(Math.max(0,1+amount)));
        modifier(body,SLOW,amount,on);
    }
    private static void modifier(LivingEntity body,UUID id,double amount,boolean on){
        var speed=body.getAttribute(Attributes.MOVEMENT_SPEED);if(speed==null)return;
        var current=speed.getModifier(id);
        if(!on){if(current!=null)speed.removeModifier(id);return;}
        if(current!=null&&current.getAmount()==amount)return;
        if(current!=null)speed.removeModifier(id);
        speed.addTransientModifier(new AttributeModifier(id,"GunGang cryo",amount,AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
    private static void release(LivingEntity body){modifier(body,SLOW,0,false);modifier(body,FROZEN,0,false);}

    // ---- what a frozen body cannot do ----
    private static boolean locked(Entity entity){return entity instanceof LivingEntity living&&!living.level().isClientSide&&frozen(living);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void swing(net.minecraftforge.event.entity.player.AttackEntityEvent e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void useItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void useBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void hitBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void useEntity(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void using(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Start e){if(locked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent public static void jump(net.minecraftforge.event.entity.living.LivingEvent.LivingJumpEvent e){
        if(locked(e.getEntity())){var m=e.getEntity().getDeltaMovement();e.getEntity().setDeltaMovement(m.x,Math.min(0,m.y),m.z);}
    }
    /** A frozen mob's (Custom NPC's) melee hit: the attacker is the direct source and is frozen. */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void frozenMelee(net.minecraftforge.event.entity.living.LivingAttackEvent e){
        var source=e.getSource();var attacker=source.getEntity();
        if(attacker!=null&&attacker==source.getDirectEntity()&&npc(attacker)&&locked(attacker))e.setCanceled(true);
    }
    /** Arrows, Custom NPC projectiles and the like fired by a frozen body never leave its hands. */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void frozenShot(net.minecraftforge.event.entity.EntityJoinLevelEvent e){
        if(e.getLevel().isClientSide()||!(e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot))return;
        if(shot.tickCount==0&&npc(shot.getOwner())&&locked(shot.getOwner()))e.setCanceled(true);
    }
    /**
     * Mobs and Custom NPCs, whose own AI keeps attacking. Players (inputs) and bots (BotAgent) are stopped elsewhere,
     * and their deployables (turrets) fire with them as owner, which a frozen body must not silence.
     */
    private static boolean npc(Entity entity){return entity instanceof net.minecraft.world.entity.Mob&&!(entity instanceof BotEntity);}
    /** TaCZ fire, reload and melee are refused for frozen shooters (players and bots). */
    @SuppressWarnings("unchecked") public static void registerTacz(){
        for(String name:List.of("GunShootEvent","GunFireEvent","GunReloadEvent","GunMeleeEvent"))try{
            var type=(Class<Event>)Class.forName("com.tacz.guns.api.event.common."+name);var shooter=type.getMethod(name.equals("GunReloadEvent")?"getEntity":"getShooter");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,false,type,event->{
                try{if(event.isCancelable()&&shooter.invoke(event) instanceof LivingEntity body&&(body.level().isClientSide?clientFrozen.test(body):frozen(body)))event.setCanceled(true);}
                catch(ReflectiveOperationException failure){com.mojang.logging.LogUtils.getLogger().error("Cryo gun hook failed",failure);}
            });
        }catch(ClassNotFoundException|NoSuchMethodException absent){/* TaCZ is optional, and older builds lack some events. */}
    }
    /** Client side of {@link #frozen}: set by the client from the synced health-bar statuses. */
    public static java.util.function.Predicate<LivingEntity> clientFrozen=e->false;

    // ---- HUD ----
    /** 냉기 % or the 빙결 countdown for the body itself, and the 냉기 % of whoever the player chilled last. */
    static void gauges(ServerPlayer p,List<CombatGadgets.Gauge> gauges){
        var own=CHILL.get(p);
        if(own!=null&&own.frozenLeft>0)gauges.add(new CombatGadgets.Gauge("cryo_frozen",(float)own.frozenLeft,own.frozenTotal,true));
        else if(own!=null&&own.cold>0)gauges.add(new CombatGadgets.Gauge("cryo_cold",(float)Math.round(own.cold),100,false));
        var mark=CHILLING.get(p.getUUID());
        if(mark!=null){
            long now=p.level().getGameTime();var victim=mark.victim();var chill=CHILL.get(victim);
            if(victim.isRemoved()||!victim.isAlive()||chill==null||now-mark.at()>ticks(config().decayDelaySeconds())+100)CHILLING.remove(p.getUUID());
            else if(chill.frozenLeft<=0&&chill.cold>0)gauges.add(new CombatGadgets.Gauge("cryo_target",(float)Math.round(chill.cold),100,false));
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void death(net.minecraftforge.event.entity.living.LivingDeathEvent e){if(!e.isCanceled())clear(e.getEntity());}
    @SubscribeEvent public static void respawn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e){clear(e.getEntity());}
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){clear(e.getEntity());CHILLING.remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){CHILL.clear();CHILLING.clear();STRUCK.clear();NO_KNOCKBACK.clear();}
    private Cryo(){}
}
