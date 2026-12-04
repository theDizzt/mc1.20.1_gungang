package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 41 silver moon staff ({@link MoonStaffItem}, item config moon_staff). The client reports the attack and use keys as
 * held or not ({@code staffInput}) and the ally it marks with a green [+] ({@code staffTarget}: the ally nearest the
 * crosshair within aimDegrees and beamRange); everything else runs here on the server tick.
 * <ul>
 * <li>Left (held): the beam latches onto the marked ally and stays on them while the key is held, wherever the holder
 * looks, until they are further than breakRange (or, with lineOfSight, out of sight for lineOfSightGraceSeconds). No
 * cooldown. The ally regenerates regenMultiplier times as fast as the out-of-combat regeneration
 * (health_regeneration percentPerSecond), in combat too, every healIntervalSeconds; their health bar shows the heal,
 * and the recovery potion's heal sounds play on them.</li>
 * <li>Overheal: at full health the beam's heal goes on as absorption up to overhealPercent of maximum health. Once no
 * beam is on them it drains away over overhealDecaySeconds. Only the absorption the beam added is tracked and drained
 * ({@link #OVERHEAL}); other shields (Dark Moon, defibrillator, life support) are left alone.</li>
 * <li>Right: the beamed ally (or, with no beam, the marked one) within cureRange loses their status effects (harmful
 * effects, burning, bleeding, neurotoxin) in a burst of particles and a chime; cureCooldownSeconds, spent only when
 * something was cured.</li>
 * </ul>
 * Allies are teammates (players and bots) during a match; without a team, any other player or bot. Holders are told
 * which allies nearby are ailing ({@link GungangNetwork.StaffPatients}) for the purple [!].
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class MoonStaff {
    /** Keys count as released when the client has not refreshed them for this long (lost packets, lag). */
    private static final int HOLD_TIMEOUT=30;
    /** Degrees the server allows past aimDegrees when latching (the holder's view moves while the packet travels). */
    private static final double AIM_SLACK=20;
    /** Health share at or below which an ally is 위급 (red [!]). */
    public static final float CRITICAL_SHARE=.3f;
    private static final int PATIENT_INTERVAL=10;
    private static final class State {
        boolean left,right,wasRight;long refreshed;UUID target;long nextHeal,beamStart,sightLost=-1;int chosen=-1;
    }
    private static final Map<UUID,State> STATES=new HashMap<>();
    /** Overheal the beam added per body (UUID → absorption): drained once no beam is on them. */
    private static final Map<UUID,Float> OVERHEAL=new HashMap<>();
    /** Bodies in a beam this tick (target UUID → game time): natural regeneration yields to the beam. */
    private static final Map<UUID,Long> BEAMED=new HashMap<>();

    private static ExtraGadgetConfig.MoonStaff config(){return ExtraGadgetConfig.moonStaff;}
    private static int ticks(double seconds){return Math.max(1,(int)Math.round(seconds*20));}

    /** The client's held keys: "LR" digits, e.g. "10" for the left key alone. */
    public static void input(ServerPlayer p,String value){
        if(value==null||value.length()!=2)return;
        var state=STATES.computeIfAbsent(p.getUUID(),id->new State());
        state.left=value.charAt(0)=='1';state.right=value.charAt(1)=='1';state.refreshed=p.level().getGameTime();
    }
    /** The entity id the client marks with [+] ("" for none). */
    static void choose(ServerPlayer p,String value){
        var state=STATES.computeIfAbsent(p.getUUID(),id->new State());
        try{state.chosen=value.isEmpty()?-1:Integer.parseInt(value);}catch(NumberFormatException e){state.chosen=-1;}
    }
    /** Whether a staff beam is healing {@code body} right now (natural regeneration then pauses: the beam replaces it). */
    public static boolean beamed(LivingEntity body){
        Long at=BEAMED.get(body.getUUID());return at!=null&&body.level().getGameTime()-at<=1;
    }
    private static boolean usable(ServerPlayer p){
        return MoonStaffItem.is(p.getMainHandItem())&&p.isAlive()&&!p.isSpectator()&&!LobbyManager.respawning(p.getUUID())
                &&!FreeForAllMatch.blocked(p)&&!SafeZones.contains(p)&&!Cryo.frozen(p);
    }
    /** Teammates (players and bots) in a match; without a team (lobby, testing) any other player or bot. Both sides. */
    public static boolean ally(Player p,LivingEntity e){
        if(e==p||!e.isAlive()||e.isSpectator()||e.isRemoved())return false;
        if(e instanceof BotEntity bot&&bot.disguised())return false;
        if(!p.level().isClientSide()&&LobbyManager.respawning(e.getUUID()))return false;
        if(p.getTeam()==null)return BotEntity.participant(e);
        return Defibrillator.ally(p,e);
    }
    public static boolean critical(LivingEntity e){return e.getHealth()<=e.getMaxHealth()*CRITICAL_SHARE;}
    /** Degrees between the crosshair and the body centre. */
    private static double angle(Player p,LivingEntity target){
        var to=target.getBoundingBox().getCenter().subtract(p.getEyePosition());double length=to.length();
        return length<1e-6?0:Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,p.getLookAngle().dot(to)/length))));
    }
    /** The ally the client marks, if it is still a valid target within {@code range}; else null. */
    private static LivingEntity chosen(ServerPlayer p,State state,double range){
        if(state.chosen<0)return null;
        if(!(p.level().getEntity(state.chosen) instanceof LivingEntity e)||!ally(p,e))return null;
        if(e.distanceToSqr(p)>range*range||angle(p,e)>config().aimDegrees()+AIM_SLACK)return null;
        if(config().lineOfSight()&&!p.hasLineOfSight(e))return null;
        return e;
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var server=event.getServer();
        for(var it=STATES.entrySet().iterator();it.hasNext();){
            var entry=it.next();var p=server.getPlayerList().getPlayer(entry.getKey());
            if(p==null){it.remove();continue;}
            run(p,entry.getValue());
        }
        if(server.getTickCount()%PATIENT_INTERVAL==0)for(var p:server.getPlayerList().getPlayers())
            if(MoonStaffItem.is(p.getMainHandItem())&&GungangNetwork.installed(p))patients(p);
        if(!OVERHEAL.isEmpty())decay(server);
        if(!BEAMED.isEmpty()){long now=server.overworld().getGameTime();BEAMED.values().removeIf(at->now-at>20);}
    }
    /** Overheal drains while no beam is on its body; absorption spent by damage is no longer the beam's to drain. */
    private static void decay(net.minecraft.server.MinecraftServer server){
        var c=config();
        for(var it=OVERHEAL.entrySet().iterator();it.hasNext();){
            var entry=it.next();LivingEntity body=null;
            for(var level:server.getAllLevels())if(level.getEntity(entry.getKey()) instanceof LivingEntity living){body=living;break;}
            if(body==null||!body.isAlive()){it.remove();continue;}
            float ours=Math.min(entry.getValue(),body.getAbsorptionAmount());
            if(!beamed(body)){
                float step=(float)(body.getMaxHealth()*c.overhealPercent()/100/Math.max(1,c.overhealDecaySeconds()*20));
                float drop=Math.min(ours,Math.max(step,.01f));
                body.setAbsorptionAmount(Math.max(0,body.getAbsorptionAmount()-drop));ours-=drop;
            }
            if(ours<=1e-3f)it.remove();else entry.setValue(ours);
        }
    }
    /** Allies within beam range with something to cure, for the holder's purple [!]. */
    private static void patients(ServerPlayer p){
        double range=config().beamRange();
        var ids=((ServerLevel)p.level()).getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(range),e->ally(p,e)&&StatusCure.ailing(e))
                .stream().limit(256).mapToInt(LivingEntity::getId).toArray();
        GungangNetwork.send(p,new GungangNetwork.StaffPatients(ids));
    }
    private static void run(ServerPlayer p,State state){
        long now=p.level().getGameTime();
        if(now-state.refreshed>HOLD_TIMEOUT)state.left=state.right=false;
        if(!usable(p)){
            stopBeam(p,state,null);state.wasRight=false;
            for(var stack:p.getInventory().items)if(MoonStaffItem.is(stack)&&MoonStaffItem.target(stack)>=0){setTarget(p,stack,-1);}
            return;
        }
        var stack=p.getMainHandItem();var c=config();
        LivingEntity target=null;
        if(!state.left)stopBeam(p,state,stack);
        else if(state.target==null){
            // Latch onto the marked ally (pressing, or holding while sweeping the crosshair onto one).
            target=chosen(p,state,c.beamRange());
            // The heal clock keeps running across beam restarts: clicking again does not heal again before the interval.
            if(target!=null){state.target=target.getUUID();state.nextHeal=Math.max(state.nextHeal,now);state.beamStart=now;state.sightLost=-1;}
        }else{
            target=attached(p,state,now);
            if(target==null)stopBeam(p,state,stack);
        }
        if(target!=null){setTarget(p,stack,target.getId());beam(p,target,state,now);}
        if(state.right&&!state.wasRight)cure(p,state,stack,now);
        state.wasRight=state.right;
        if(state.left&&p.tickCount%8==0)p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
    }
    /** The latched ally while the beam holds: alive, an ally, within breakRange and (with lineOfSight) not hidden too long. */
    private static LivingEntity attached(ServerPlayer p,State state,long now){
        var c=config();
        if(!(((ServerLevel)p.level()).getEntity(state.target) instanceof LivingEntity e)||!ally(p,e))return null;
        if(e.distanceToSqr(p)>c.breakRange()*c.breakRange())return null;
        if(c.lineOfSight()){
            if(p.hasLineOfSight(e))state.sightLost=-1;
            else if(state.sightLost<0)state.sightLost=now;
            else if(now-state.sightLost>ticks(c.lineOfSightGraceSeconds()))return null;
        }
        return e;
    }
    /** Ends the beam, if any, with the heal's end sound on the ally it was on. */
    private static void stopBeam(ServerPlayer p,State state,ItemStack stack){
        if(state.target!=null&&((ServerLevel)p.level()).getEntity(state.target) instanceof LivingEntity old&&old.isAlive())HealCue.beamEnded(old);
        state.target=null;
        if(stack!=null)setTarget(p,stack,-1);
    }
    private static void beam(ServerPlayer p,LivingEntity target,State state,long now){
        var c=config();BEAMED.put(target.getUUID(),now);
        if(now>=state.nextHeal){
            int interval=ticks(c.healIntervalSeconds());state.nextHeal=now+interval;
            float amount=(float)(target.getMaxHealth()*ExtraGadgetConfig.regeneration.percentPerSecond()/100*c.regenMultiplier()*interval/20.0);
            if(amount>0){
                float before=target.getHealth(),healed=0;
                if(before<target.getMaxHealth()){target.heal(amount);healed=Math.max(0,target.getHealth()-before);}
                // What full health cannot take becomes overheal (absorption), up to its cap.
                float spare=target.getHealth()>=target.getMaxHealth()?amount-healed:0,over=overheal(target,spare);
                if(healed+over>0){HealCue.mark(target,interval+HealCue.GHOST_TICKS);BaseDefenseMatch.healCredit(p,target,healed+over);MatchManager.heal(p.getUUID(),target,healed+over,true);}
            }
        }
        if(now%2==0)GungangNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new GungangNetwork.StaffBeam(p.getId(),target.getId()));
        HealCue.beam(target,now-state.beamStart);
    }
    /** Adds up to {@code amount} of overheal to {@code body} within its cap; returns what was added. */
    private static float overheal(LivingEntity body,float amount){
        var c=config();
        if(amount<=0||c.overhealPercent()<=0||SurvivalGadgets.lifeSupport(body))return 0;
        float ours=Math.min(OVERHEAL.getOrDefault(body.getUUID(),0f),body.getAbsorptionAmount());
        float add=Math.min(amount,(float)(body.getMaxHealth()*c.overhealPercent()/100)-ours);
        if(add<=0)return 0;
        body.setAbsorptionAmount(body.getAbsorptionAmount()+add);OVERHEAL.put(body.getUUID(),ours+add);
        return add;
    }
    private static void cure(ServerPlayer p,State state,ItemStack stack,long now){
        var c=config();
        if(now<MoonStaffItem.cureReady(stack))return;
        LivingEntity target=null;
        if(state.target!=null&&((ServerLevel)p.level()).getEntity(state.target) instanceof LivingEntity beamed&&ally(p,beamed)&&beamed.distanceToSqr(p)<=c.cureRange()*c.cureRange())target=beamed;
        if(target==null)target=chosen(p,state,c.cureRange());
        if(target==null){p.displayClientMessage(Component.literal("[+] 표시된 아군이 없습니다").withStyle(net.minecraft.ChatFormatting.GRAY),true);return;}
        if(!StatusCure.ailing(target)){p.displayClientMessage(Component.literal(target.getName().getString()+": 해제할 상태 이상이 없습니다").withStyle(net.minecraft.ChatFormatting.GRAY),true);return;}
        StatusCure.cure(target);Neurotoxin.cure(target);
        int total=ticks(c.cureCooldownSeconds());
        var tag=stack.getOrCreateTag();tag.putLong(MoonStaffItem.CURE_READY,now+total);tag.putInt(MoonStaffItem.CURE_TOTAL,total);p.inventoryMenu.broadcastChanges();
        burst(p,target);
        p.displayClientMessage(Component.literal(target.getName().getString()+"의 상태 이상을 해제했습니다").withStyle(net.minecraft.ChatFormatting.WHITE),true);
        if(target instanceof ServerPlayer healed)healed.displayClientMessage(Component.literal(p.getName().getString()+"이(가) 상태 이상을 해제했습니다").withStyle(net.minecraft.ChatFormatting.WHITE),true);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
    }
    /** The cured ally glows with the caster's effect colours (white by default), with a cleansing chime around them. */
    private static void burst(ServerPlayer p,LivingEntity target){
        var level=(ServerLevel)p.level();var colors=EffectColors.server(p.getUUID(),"moon_staff");
        double x=target.getX(),y=target.getY()+target.getBbHeight()/2,z=target.getZ(),w=target.getBbWidth(),h=target.getBbHeight();
        for(int i=0;i<36;i++){
            var dust=new DustParticleOptions(EffectColors.vector(EffectColors.at(colors,i/35f)),1.3f);
            level.sendParticles(dust,x,y,z,1,w*.7,h*.45,w*.7,0);
        }
        level.sendParticles(ParticleTypes.END_ROD,x,y,z,14,w*.5,h*.4,w*.5,.04);
        level.playSound(null,target.blockPosition(),SoundEvents.AMETHYST_BLOCK_RESONATE,SoundSource.PLAYERS,1,1.4f);
        level.playSound(null,target.blockPosition(),SoundEvents.BEACON_POWER_SELECT,SoundSource.PLAYERS,1,1.6f);
        level.playSound(null,target.blockPosition(),SoundEvents.BREWING_STAND_BREW,SoundSource.PLAYERS,.8f,1.5f);
    }
    private static void setTarget(ServerPlayer p,ItemStack stack,int id){
        if(MoonStaffItem.target(stack)==id)return;
        stack.getOrCreateTag().putInt(MoonStaffItem.TARGET,id);p.inventoryMenu.broadcastChanges();
    }

    /** Vanilla melee with the staff does nothing; the client sends its keys instead. */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void swing(net.minecraftforge.event.entity.player.AttackEntityEvent event){
        if(MoonStaffItem.is(event.getEntity().getMainHandItem()))event.setCanceled(true);
    }
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){STATES.remove(event.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){STATES.clear();BEAMED.clear();OVERHEAL.clear();}
    private MoonStaff(){}
}
