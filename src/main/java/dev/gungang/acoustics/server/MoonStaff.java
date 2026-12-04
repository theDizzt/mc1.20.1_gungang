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
 * held or not ({@code staffInput}) and the ally it marks with a green [+] ({@code staffTarget}, chosen among the allies
 * on its screen by the targeting mode, {@link #pick}); everything else runs here on the server tick.
 * <ul>
 * <li>조정관 (fire select key or mouse wheel, {@code staffMode}): 근접 marks the nearest ally on screen, 위급 the one with
 * the least health (share of maximum).</li>
 * <li>Left (held): a white beam on the marked ally within beamRange, no cooldown. The ally regenerates regenMultiplier
 * times as fast as the out-of-combat regeneration (health_regeneration percentPerSecond), in combat too, every
 * healIntervalSeconds; their health bar shows the heal, and the recovery potion's heal sounds play on them.</li>
 * <li>Right: the marked ally within cureRange loses their status effects (harmful effects, burning, bleeding,
 * neurotoxin) in a burst of particles and a chime; cureCooldownSeconds, spent only when something was cured.</li>
 * </ul>
 * Allies are teammates (players and bots) during a match; without a team, any other player or bot. Holders are told
 * which allies nearby are ailing ({@link GungangNetwork.StaffPatients}) for the purple [!].
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class MoonStaff {
    /** Keys count as released when the client has not refreshed them for this long (lost packets, lag). */
    private static final int HOLD_TIMEOUT=30;
    /** A marked ally further than this from the crosshair cannot be on the client's screen (generous for wide views). */
    private static final double SERVER_ANGLE=100;
    /** Health share at or below which an ally is 위급 (red [!]). */
    public static final float CRITICAL_SHARE=.3f;
    private static final int PATIENT_INTERVAL=10;
    private static final class State {
        boolean left,right,wasRight;long refreshed;UUID target;long nextHeal,beamStart;int chosen=-1;
    }
    private static final Map<UUID,State> STATES=new HashMap<>();
    /** 조정관 per player, kept across respawns (the issued staff is a new stack): true 위급. */
    private static final Set<UUID> CRITICAL=new HashSet<>();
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
    /** 조정관: 근접 ↔ 위급. */
    static void mode(ServerPlayer p){
        if(!MoonStaffItem.is(p.getMainHandItem()))return;
        boolean critical=!CRITICAL.remove(p.getUUID());
        if(critical)CRITICAL.add(p.getUUID());
        syncMode(p,p.getMainHandItem());
        p.displayClientMessage(Component.literal(critical?"조정관: 위급 — 화면에서 체력이 가장 적은 아군":"조정관: 근접 — 화면에서 가장 가까운 아군")
                .withStyle(critical?net.minecraft.ChatFormatting.RED:net.minecraft.ChatFormatting.GREEN),true);
        p.level().playSound(null,p.blockPosition(),SoundEvents.UI_BUTTON_CLICK.value(),SoundSource.PLAYERS,.4f,critical?1.4f:1.1f);
    }
    private static void syncMode(ServerPlayer p,ItemStack stack){
        boolean critical=CRITICAL.contains(p.getUUID());
        if(MoonStaffItem.critical(stack)==critical)return;
        stack.getOrCreateTag().putInt(MoonStaffItem.MODE,critical?1:0);p.inventoryMenu.broadcastChanges();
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
    /**
     * The ally the mode marks among {@code candidates}: 근접 the nearest, 위급 the lowest share of maximum health (the
     * nearer on a tie). Shared by the client, which passes the allies on its screen.
     */
    public static LivingEntity pick(Player p,Collection<? extends LivingEntity> candidates,boolean critical){
        LivingEntity best=null;double bestHealth=Double.MAX_VALUE,bestDistance=Double.MAX_VALUE;
        for(var e:candidates){
            double health=critical?e.getHealth()/Math.max(1,e.getMaxHealth()):0,distance=e.distanceToSqr(p);
            if(health<bestHealth-1e-6||Math.abs(health-bestHealth)<=1e-6&&distance<bestDistance){best=e;bestHealth=health;bestDistance=distance;}
        }
        return best;
    }
    /** Degrees between the crosshair and the body centre. */
    private static double angle(Player p,LivingEntity target){
        var to=target.getBoundingBox().getCenter().subtract(p.getEyePosition());double length=to.length();
        return length<1e-6?0:Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,p.getLookAngle().dot(to)/length))));
    }
    /** The ally the client marks, if it is still a valid target within {@code range}; else null. */
    private static LivingEntity chosen(ServerPlayer p,State state,double range){
        if(state.chosen<0)return null;
        if(!(p.level().getEntity(state.chosen) instanceof LivingEntity e)||!ally(p,e))return null;
        if(e.distanceToSqr(p)>range*range||angle(p,e)>SERVER_ANGLE)return null;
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
        if(!BEAMED.isEmpty()){long now=server.overworld().getGameTime();BEAMED.values().removeIf(at->now-at>20);}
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
        syncMode(p,stack);
        var target=state.left?chosen(p,state,c.beamRange()):null;
        if(target==null)stopBeam(p,state,stack);
        else{
            // The beam moves straight to a newly marked ally: no cooldown.
            if(state.target!=null&&!state.target.equals(target.getUUID()))stopBeam(p,state,stack);
            // The heal clock keeps running across beam restarts: clicking again does not heal again before the interval.
            if(state.target==null){state.target=target.getUUID();state.nextHeal=Math.max(state.nextHeal,now);state.beamStart=now;}
            setTarget(p,stack,target.getId());beam(p,target,state,now);
        }
        if(state.right&&!state.wasRight)cure(p,state,stack,now);
        state.wasRight=state.right;
        if(state.left&&p.tickCount%8==0)p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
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
            if(amount>0&&target.getHealth()<target.getMaxHealth()){
                float before=target.getHealth();target.heal(amount);
                if(target.getHealth()>before){HealCue.mark(target,interval+HealCue.GHOST_TICKS);BaseDefenseMatch.healCredit(p,target,target.getHealth()-before);MatchManager.heal(p.getUUID(),target,target.getHealth()-before,true);}
            }
        }
        if(now%2==0)GungangNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new GungangNetwork.StaffBeam(p.getId(),target.getId()));
        HealCue.beam(target,now-state.beamStart);
    }
    private static void cure(ServerPlayer p,State state,ItemStack stack,long now){
        var c=config();
        if(now<MoonStaffItem.cureReady(stack))return;
        var target=chosen(p,state,c.cureRange());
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
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){STATES.remove(event.getEntity().getUUID());CRITICAL.remove(event.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){STATES.clear();BEAMED.clear();CRITICAL.clear();}
    private MoonStaff(){}
}
