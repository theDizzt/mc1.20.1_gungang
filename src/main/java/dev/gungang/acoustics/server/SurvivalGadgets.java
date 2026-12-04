package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class SurvivalGadgets {
    public record View(UUID player,long lifeEnd,long jetEnd,int color) { }
    /**
     * A running life support. Mk. I ({@code step} 0) drains {@link SurvivalRules#drain} and survives on what is left;
     * Mk. II drains {@code step} per interval down to nothing and dies at {@code end} unless its holder kills an enemy.
     */
    private record Life(long end,long nextDrain,DamageSource source,float step) {
        Life(long end,long nextDrain,DamageSource source){this(end,nextDrain,source,0);}
        boolean mk2(){return step>0;}
        Life next(long nextDrain){return new Life(end,nextDrain,source,step);}
    }
    private record Jet(long end,Vec3 previous,boolean originalNoGravity,boolean verticalFlight) { }
    private record Trail(ServerLevel level,UUID owner,Vec3 position,long end) { }
    private static final Map<UUID,Life> LIFE=new HashMap<>();
    private static final Map<UUID,Jet> JETS=new HashMap<>();
    private static final List<Trail> TRAILS=new ArrayList<>();
    private static final Map<UUID,View> CLIENT=new HashMap<>();
    public static long jetRemaining(ServerPlayer p){var jet=JETS.get(p.getUUID());return jet==null?0:Math.max(0,jet.end()-p.level().getGameTime());}
    public static void receive(View state) {if(state.lifeEnd()==0&&state.jetEnd()==0)CLIENT.remove(state.player());else CLIENT.put(state.player(),state);}
    public static View clientState(Player p) {return CLIENT.get(p.getUUID());}
    /** A life support is running on this entity (its absorption is the support's reserve). */
    static boolean lifeSupport(LivingEntity e) {return LIFE.containsKey(e.getUUID());}
    public static boolean needsRecovery(ServerPlayer p) {return LIFE.containsKey(p.getUUID())&&!SurvivalRules.recovered(p.getHealth());}
    public static void clearClient() {CLIENT.clear();}
    public static boolean jetting(LivingEntity entity) {
        if(!(entity instanceof Player p))return false;
        if(!p.level().isClientSide)return JETS.containsKey(p.getUUID());
        var state=CLIENT.get(p.getUUID());return state!=null&&state.jetEnd()>p.level().getGameTime();
    }
    private static void sync(ServerPlayer p) {
        var life=LIFE.get(p.getUUID());var jet=JETS.get(p.getUUID());
        var team=p.getTeam();Integer fallback=team==null?null:team.getColor().getColor();
        int color=team==null?0xFFFFFF:team.getName().equals("Red")?LobbyManager.options().color("ALPHA"):team.getName().equals("Blue")?LobbyManager.options().color("BRAVO"):fallback==null?0xFFFFFF:fallback;
        var packet=new GungangNetwork.Ability(new View(p.getUUID(),life==null?0:life.end(),jet==null?0:jet.end(),color));
        for(var viewer:p.server.getPlayerList().getPlayers())if(viewer.level()==p.level())GungangNetwork.send(viewer,packet);
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if(event.getTarget() instanceof ServerPlayer p)sync(p);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void death(LivingDeathEvent event) {
        if(!(event.getEntity() instanceof ServerPlayer p)||p.isSpectator()||LIFE.containsKey(p.getUUID())||event.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL))return;
        var stack=p.getOffhandItem();
        if(CombatGadgets.is(stack,"life_support_mk2")&&SecondaryRuntime.ready(p,stack)){mk2(p,stack,event);return;}
        if(!CombatGadgets.is(stack,"life_support")||!SecondaryRuntime.ready(p,stack))return;
        event.setCanceled(true);p.setHealth(SurvivalRules.LIFE_HEALTH);p.setAbsorptionAmount((float)ExtraGadgetConfig.life.absorption());
        long now=p.level().getGameTime();LIFE.put(p.getUUID(),new Life(now+ExtraGadgetConfig.ticks(ExtraGadgetConfig.life.durationSeconds()),now+ExtraGadgetConfig.ticks(ExtraGadgetConfig.life.drainIntervalSeconds()),event.getSource()));
        SecondaryRuntime.commit(p,stack);StatusCure.cure(p);sync(p); // clears every debuff: harmful effects, burning, bleeding
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.TOTEM_USE,net.minecraft.sounds.SoundSource.PLAYERS,.8f,1.3f);
    }
    /** 83 Mk. II catches lethal damage: 0 health and draining temporary health, a kill away from surviving. */
    private static void mk2(ServerPlayer p,ItemStack stack,LivingDeathEvent event) {
        var c=ExtraGadgetConfig.lifeMk2;
        event.setCanceled(true);p.setHealth(SurvivalRules.LIFE_HEALTH);p.setAbsorptionAmount((float)c.temporaryHealth());
        int duration=Math.max(1,ExtraGadgetConfig.ticks(c.durationSeconds())),interval=Math.max(1,ExtraGadgetConfig.ticks(c.drainIntervalSeconds()));
        // Even steps that empty the temporary health exactly when the time runs out.
        float step=(float)Math.max(1e-4,c.temporaryHealth()*interval/duration);
        long now=p.level().getGameTime();LIFE.put(p.getUUID(),new Life(now+duration,now+interval,event.getSource(),step));
        SecondaryRuntime.commit(p,stack);StatusCure.cure(p);sync(p);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.TOTEM_USE,net.minecraft.sounds.SoundSource.PLAYERS,.8f,.9f);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT,net.minecraft.sounds.SoundSource.PLAYERS,1.2f,1.2f);
        countdown(p,now+duration);
    }
    private static void countdown(ServerPlayer p,long end) {
        double left=Math.max(0,end-p.level().getGameTime())/20.0;
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("생명 유지 장치 Mk. II · 적을 처치하세요 "+String.format(java.util.Locale.ROOT,"%.1f",left)+"초")
                .withStyle(net.minecraft.ChatFormatting.RED),true);
    }
    /** A Mk. II holder (player) killed an enemy player or bot in time: the countdown stops and the kill heals. */
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void kill(LivingDeathEvent event) {
        if(event.isCanceled())return;
        var victim=event.getEntity();var killer=DamageCredit.attacker(victim,event.getSource());
        if(killer instanceof BotEntity bot&&bot!=victim&&BotEntity.participant(victim)&&!bot.isAlliedTo(victim)&&BotManager.mk2Kill(bot)){
            bot.level().playSound(null,bot.blockPosition(),net.minecraft.sounds.SoundEvents.TOTEM_USE,net.minecraft.sounds.SoundSource.PLAYERS,.9f,1.5f);
            ((ServerLevel)bot.level()).sendParticles(ParticleTypes.HEART,bot.getX(),bot.getY()+bot.getBbHeight()+.3,bot.getZ(),6,.35,.2,.35,0);
            return;
        }
        if(!(killer instanceof ServerPlayer p)||p==victim)return;
        var life=LIFE.get(p.getUUID());
        if(life==null||!life.mk2()||!p.isAlive()||!BotEntity.participant(victim)||p.isAlliedTo(victim))return;
        var c=ExtraGadgetConfig.lifeMk2;
        LIFE.remove(p.getUUID());
        if(!c.keepTemporaryHealthOnKill())p.setAbsorptionAmount(0);
        p.heal((float)c.killHeal());HealCue.received(p);sync(p);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.TOTEM_USE,net.minecraft.sounds.SoundSource.PLAYERS,.9f,1.5f);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,net.minecraft.sounds.SoundSource.PLAYERS,.8f,1.4f);
        p.serverLevel().sendParticles(ParticleTypes.HEART,p.getX(),p.getY()+p.getBbHeight()+.3,p.getZ(),6,.35,.2,.35,0);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("생명 유지 장치 Mk. II · 처치로 생존 · 체력 +"+Math.round(c.killHeal()))
                .withStyle(net.minecraft.ChatFormatting.GREEN),true);
    }
    public static boolean startJet(ServerPlayer p,ItemStack stack) {
        if(jetting(p)||p.isPassenger()||p.isFallFlying()||SafeZones.contains(p)||GluedEffect.glued(p))return false;
        p.stopUsingItem();p.setSprinting(false);
        JETS.put(p.getUUID(),new Jet(p.level().getGameTime()+ExtraGadgetConfig.ticks(ExtraGadgetConfig.jet.durationSeconds()),p.position(),p.isNoGravity(),
                stack.hasTag()&&stack.getTag().getBoolean("GunGangJetpackVerticalFlight")));
        p.setNoGravity(true);p.fallDistance=0;
        // Ignition: spark, whoosh of the burner catching, then a low thrust bark.
        var sounds=net.minecraft.sounds.SoundSource.PLAYERS;
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.FLINTANDSTEEL_USE,sounds,1,.8f);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.FIRECHARGE_USE,sounds,1.2f,.7f);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.BLAZE_SHOOT,sounds,.9f,.6f);
        SecondaryRuntime.commit(p,stack);sync(p);return true;
    }
    private static void velocity(ServerPlayer p,Vec3 velocity) {
        p.setDeltaMovement(velocity);p.hasImpulse=true;
        if(p.connection!=null)p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
    }
    static void stopJet(ServerPlayer p) {
        var jet=JETS.remove(p.getUUID());if(jet==null)return;
        p.setNoGravity(jet.originalNoGravity());p.fallDistance=0;
        // Burner cut-off.
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,net.minecraft.sounds.SoundSource.PLAYERS,.6f,1.4f);
        velocity(p,Vec3.ZERO);
        long end=p.level().getGameTime()+ExtraGadgetConfig.ticks(ExtraGadgetConfig.jet.trailSeconds());
        TRAILS.replaceAll(t->t.owner().equals(p.getUUID())?new Trail(t.level(),t.owner(),t.position(),Math.min(t.end(),end)):t);
        sync(p);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void heal(LivingHealEvent event) {if(jetting(event.getEntity()))event.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void use(LivingEntityUseItemEvent.Start event) {if(jetting(event.getEntity()))event.setCanceled(true);}
    @SubscribeEvent public static void jump(LivingEvent.LivingJumpEvent event) {
        var jet=JETS.get(event.getEntity().getUUID());
        if(jet!=null)event.getEntity().setDeltaMovement(jetDirection(event.getEntity(),jet.verticalFlight()).scale(ExtraGadgetConfig.jet.speed()));
    }
    private static Vec3 jetDirection(LivingEntity entity,boolean verticalFlight) {
        return verticalFlight?entity.getLookAngle().normalize():Vec3.directionFromRotation(0,entity.getYRot()).normalize();
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p))return;
        long now=p.level().getGameTime();var life=LIFE.get(p.getUUID());
        if(life!=null) {
            if(!p.isAlive()||p.isSpectator()||LobbyManager.respawning(p.getUUID())) {LIFE.remove(p.getUUID());p.setAbsorptionAmount(0);sync(p);}
            else {
                if(life.mk2()) {
                    // Mk. II: the temporary health runs down to death; only a kill (see kill) stops it.
                    if(now>=life.nextDrain()) {
                        p.setAbsorptionAmount(Math.max(0,p.getAbsorptionAmount()-life.step()));
                        LIFE.put(p.getUUID(),life.next(now+Math.max(1,ExtraGadgetConfig.ticks(ExtraGadgetConfig.lifeMk2.drainIntervalSeconds()))));
                    }
                    if(now>=life.end()||p.getAbsorptionAmount()<=0) {
                        p.setAbsorptionAmount(0);p.setHealth(0);p.die(life.source());
                        LIFE.remove(p.getUUID());sync(p);
                    }else if(now%5==0)countdown(p,life.end());
                }
                else {
                if(now>=life.nextDrain()) {
                    p.setAbsorptionAmount(SurvivalRules.drain(p.getAbsorptionAmount()));
                    LIFE.put(p.getUUID(),new Life(life.end(),now+ExtraGadgetConfig.ticks(ExtraGadgetConfig.life.drainIntervalSeconds()),life.source()));
                }
                if(now>=life.end()||p.getAbsorptionAmount()<=0) {
                    // Keep LIFE present while die() dispatches events, so the same device cannot revive twice.
                    // Whatever reserve outlasts the timer becomes real health; only an emptied reserve is fatal.
                    float rest=p.getAbsorptionAmount();p.setAbsorptionAmount(0);
                    if(!SurvivalRules.recovered(p.getHealth())) {if(rest>0)p.setHealth(rest);else {p.setHealth(0);p.die(life.source());}}
                    LIFE.remove(p.getUUID());sync(p);
                }
                }
            }
        }
        var jet=JETS.get(p.getUUID());if(jet==null)return;
        if(now>=jet.end()||!p.isAlive()||p.isSpectator()||p.isPassenger()||SafeZones.contains(p)||GluedEffect.glued(p)) {stopJet(p);return;}
        p.setNoGravity(true);p.fallDistance=0;
        Vec3 direction=jetDirection(p,jet.verticalFlight()),motion=direction.scale(ExtraGadgetConfig.jet.speed());
        var swept=p.getBoundingBox().expandTowards(jet.previous().subtract(p.position())).expandTowards(motion).inflate(.1);
        var hit=p.serverLevel().getEntitiesOfClass(LivingEntity.class,swept,q->q!=p&&target(q)).stream()
                .min(Comparator.comparingDouble(q->q.position().distanceToSqr(jet.previous()))).orElse(null);
        if(hit!=null) {
            OrdnanceDamage.hurt(hit,p.damageSources().playerAttack(p),(float)ExtraGadgetConfig.jet.collisionDamage());
            Vec3 knockback=direction.horizontalDistanceSqr()<1e-6?Vec3.directionFromRotation(0,p.getYRot()):direction;
            jetImpact(hit,knockback);stopJet(p);return;
        }
        JETS.put(p.getUUID(),new Jet(jet.end(),p.position(),jet.originalNoGravity(),jet.verticalFlight()));
        TRAILS.add(new Trail(p.serverLevel(),p.getUUID(),p.position().subtract(direction.scale(.4)),jet.end()+ExtraGadgetConfig.ticks(ExtraGadgetConfig.jet.trailSeconds())));
        velocity(p,motion);
        // Sustained burn while active: a crackling roar under rapid, slightly detuned ignition pops.
        var sounds=net.minecraft.sounds.SoundSource.PLAYERS;
        if(now%8==0)p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.BLAZE_BURN,sounds,.9f,.8f);
        if(now%5==0)p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.FIRECHARGE_USE,sounds,.55f,1.2f+p.getRandom().nextFloat()*.3f);
    }
    @SubscribeEvent public static void trails(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        TRAILS.removeIf(t->t.end()<=t.level().getGameTime());
        for(var trail:TRAILS) {
            var pos=trail.position();var level=trail.level();
            if(level.getGameTime()%4==0)level.sendParticles(ParticleTypes.FLAME,pos.x,pos.y+.3,pos.z,2,.2,.15,.2,.015);
            for(var victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(pos.x-.65,pos.y,pos.z-.65,pos.x+.65,pos.y+1,pos.z+.65),
                    p->!p.getUUID().equals(trail.owner())&&target(p))) {
                victim.setSecondsOnFire(ExtraGadgetConfig.jet.burnSeconds());AdrenalineDamage.burning(victim,trail.owner(),ExtraGadgetConfig.jet.burnSeconds(),ExtraGadgetConfig.jet.burnDamage());
            }
        }
    }
    /**
     * Who a jet ram or flame trail can touch. Prop hunt players never: there the jetpack only moves the seeker, and a
     * bump or flames on an invisible hider would give it away.
     */
    private static boolean target(LivingEntity q){
        var hunt=MatchManager.propHunt();
        return CombatRules.target(q)&&!SafeZones.contains(q)&&(hunt==null||!hunt.participant(q.getUUID()));
    }
    /** Jet flame trail of a non-player owner (the bot); same damage and lifetime as a player's trail. */
    static void trail(ServerLevel level,UUID owner,Vec3 position,long end){TRAILS.add(new Trail(level,owner,position,end));}
    static void endTrail(UUID owner,long end){TRAILS.replaceAll(t->t.owner().equals(owner)?new Trail(t.level(),t.owner(),t.position(),Math.min(t.end(),end)):t);}
    static void jetImpact(LivingEntity target,Vec3 direction){
        if(ToeWeapon.steady(target))return;
        if(target instanceof ServerPlayer player){jetImpact(player,direction);return;}
        // The bot: no client to sync, so set its motion directly.
        double strength=ExtraGadgetConfig.jet.knockback();if(strength<=0)return;
        var horizontal=new Vec3(direction.x,0,direction.z).normalize();var old=target.getDeltaMovement();
        target.setDeltaMovement(old.x*.5+horizontal.x*strength,Math.max(old.y,.35),old.z*.5+horizontal.z*strength);target.hurtMarked=true;
    }
    static void jetImpact(ServerPlayer target,Vec3 direction){
        if(ToeWeapon.steady(target))return;
        // A skill impulse must survive gun mods cancelling vanilla LivingKnockBackEvent.
        if(jetting(target))stopJet(target);
        double strength=ExtraGadgetConfig.jet.knockback();if(strength<=0||CombatGadgets.shieldBlocked(target))return;
        var horizontal=new Vec3(direction.x,0,direction.z).normalize();var old=target.getDeltaMovement();
        velocity(target,new Vec3(old.x*.5+horizontal.x*strength,Math.max(old.y,.35),old.z*.5+horizontal.z*strength));
        target.hurtMarked=true;
    }
    public static void clear(ServerPlayer p) {if(LIFE.remove(p.getUUID())!=null)p.setAbsorptionAmount(0);stopJet(p);sync(p);}
    public static void reset(net.minecraft.server.MinecraftServer server) {for(var p:server.getPlayerList().getPlayers())clear(p);LIFE.clear();JETS.clear();TRAILS.clear();}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {if(event.getEntity() instanceof ServerPlayer p)clear(p);}
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent event) {LIFE.clear();JETS.clear();TRAILS.clear();}
    private SurvivalGadgets() { }
}
