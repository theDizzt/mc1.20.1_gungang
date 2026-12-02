package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Server-authoritative four-phase greatsword. Timers keep running with a secondary equipped. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class DarkMoon {
    // Width (left/right) x depth (flight direction) x height (up/down): 2.5 x 1.5 x 0.2 blocks.
    public static final double WAVE_WIDTH=2.5,WAVE_DEPTH=1.5,WAVE_HEIGHT=.2,WAVE_RANGE=15;
    public static final int NONE=0,DARK=1,FULL=2,BLOOD=3;
    public static final int[] COLORS={0xFFFFFF,0x251A38,0x597BEE,0xB51638};
    /** Skill and re-entry timings in ticks: shadow lasts 10 s (30 s cooldown), domain lasts 10 s (20 s cooldown after it ends), 무 → 암월 re-entry 15 s. */
    public static final int SHADOW_TICKS=200,SHADOW_COOLDOWN=600,DOMAIN_TICKS=200,DOMAIN_COOLDOWN=400,MODE_COOLDOWN=300;
    private static final UUID SPEED=UUID.fromString("b82c9564-8e94-4a42-985a-8967bf4e0f40");
    private static final Map<UUID,State> STATES=new HashMap<>();
    private static final Map<ServerPlayer,String> LAST_FRAME=new WeakHashMap<>();
    private static final List<Wave> WAVES=new ArrayList<>();
    private static final List<Echo> ECHOES=new ArrayList<>();
    private static final Map<UUID,Map<UUID,Long>> WAVE_MARKS=new HashMap<>(),BLOOD_MARKS=new HashMap<>();
    private static final ThreadLocal<UUID> WAVE_OWNER=new ThreadLocal<>();
    private static final ThreadLocal<Wave> ACTIVE_WAVE=new ThreadLocal<>();
    private static int nextWave;
    private static DarkMoonConfig.Values cfg(){return DarkMoonConfig.values;}
    private static int ticks(double seconds){return DarkMoonConfig.ticks(seconds);}
    static final class State {
        boolean locked;
        int mode,remaining,fullAge,combo;long nextAttack,swingAt=-1,modeReady,shadowEnd,shadowReady,domainEnd,domainReady,guardEnd;
        int swing,modeAtSwing;long animationStart=-1;float animationRate=1,shield;
        String guardKey="";long guardGroupEnd,lastDamageWarning=-200;
        final Map<UUID,Long> extensions=new HashMap<>();
        final Set<UUID> meleeHits=new HashSet<>();
        final List<DarkMoonSweep.Segment> meleeTrail=new ArrayList<>();
        final Set<net.minecraft.core.BlockPos> meleeObjects=new HashSet<>();
    }
    public record View(int entity,int mode,int remaining,int fullAge,long shadowEnd,long domainEnd,long modeReady,long skillReady,long guardEnd,int swing,long animationStart,float animationRate,int modeMax,int guardMax){}
    public record Mark(double x,double y,double z){}
    public record Frame(List<View> players,List<Mark> prey){}
    public record MeleeFx(double x,double y,double z,double dx,double dy,double dz,double width,double height,double depth,int color){}
    public record WaveFx(int id,double x,double y,double z,double dx,double dy,double dz,int color,float scale,boolean ended,double speed,double range){}
    private record Echo(UUID owner,ServerLevel level,Vec3 origin,Vec3 direction,float damage,int mode,long due,boolean shadow,boolean grantsDuration){}
    private static final class Wave {
        final int id=++nextWave;final UUID owner;final ServerLevel level;final Vec3 direction;final float damage;final int mode;final Set<UUID> hit=new HashSet<>();
        final Set<net.minecraft.core.BlockPos> hitObjects=new HashSet<>();
        Vec3 at;double distance;boolean throughWall,bonusGranted;final boolean bonusEligible;final double speed=cfg().waveSpeed()/20,range=cfg().waveRange();
        Wave(Echo e){owner=e.owner;level=e.level;at=e.origin;direction=e.direction;damage=e.damage;mode=e.mode;bonusEligible=e.grantsDuration;}
    }
    @SubscribeEvent public static void commands(net.minecraftforge.event.RegisterCommandsEvent event){
        var root=net.minecraft.commands.Commands.literal("moon").requires(source->source.hasPermission(2));
        var lock=net.minecraft.commands.Commands.literal("lock");
        String[] names={"무","암월","만월","적월"};
        String[] aliases={"none","dark","full","blood"};
        for(int i=0;i<names.length;i++){
            final int mode=i;
            for(String name:java.util.List.of(names[i],aliases[i])){
                lock.then(net.minecraft.commands.Commands.literal(name)
                    .executes(c->setFixed(c.getSource(),java.util.List.of(c.getSource().getPlayerOrException()),mode))
                    .then(net.minecraft.commands.Commands.argument("targets",net.minecraft.commands.arguments.EntityArgument.players())
                        .executes(c->setFixed(c.getSource(),net.minecraft.commands.arguments.EntityArgument.getPlayers(c,"targets"),mode))));
            }
        }
        root.then(lock).then(net.minecraft.commands.Commands.literal("unlock")
            .executes(c->setFixed(c.getSource(),java.util.List.of(c.getSource().getPlayerOrException()),-1))
            .then(net.minecraft.commands.Commands.argument("targets",net.minecraft.commands.arguments.EntityArgument.players())
                .executes(c->setFixed(c.getSource(),net.minecraft.commands.arguments.EntityArgument.getPlayers(c,"targets"),-1))));
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("gungang").then(root));
    }
    private static int setFixed(net.minecraft.commands.CommandSourceStack source,Collection<ServerPlayer> targets,int mode){
        String[] names={"무","암월","만월","적월"};
        for(var p:targets){
            var s=state(p);
            if(mode<0){s.locked=false;}
            else{
                // Clear prior attacks, summons and state bonuses before applying the requested state.
                reset(p);
                s.mode=mode;s.remaining=mode==NONE?0:mode==DARK?ticks(cfg().darkDurationSeconds()):mode==FULL?ticks(cfg().fullThresholdSeconds()):ticks(cfg().bloodDurationSeconds());
                s.fullAge=0;s.modeReady=0;s.locked=true;
                modifiers(p,s);updateItemState(p,s);
            }
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(mode<0?
                "암월의 대검 상태 고정을 해제했습니다.":"암월의 대검 상태: ["+names[mode]+"] 고정"),false);
        }
        sync(source.getServer());
        source.sendSuccess(()->net.minecraft.network.chat.Component.literal("암월의 대검 상태 설정 완료: "+targets.size()+"명"),true);
        return targets.size();
    }
    private static State state(ServerPlayer p){return STATES.computeIfAbsent(p.getUUID(),id->new State());}
    private static boolean equipped(ServerPlayer p){return DarkMoonItem.is(p.getMainHandItem());}
    private static boolean allowed(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&!LobbyManager.respawning(p.getUUID())&&!SafeZones.contains(p)&&!FreeForAllMatch.blocked(p)&&!SurvivalGadgets.jetting(p)&&!GadgetManager.placing(p);}
    private static long now(LivingEntity p){return p.level().getGameTime();}
    public static boolean enemy(ServerPlayer p,LivingEntity target){
        if(target==p||!target.isAlive()||target.isSpectator()||target instanceof Player v&&v.isCreative()||SafeZones.contains(target)||LobbyManager.respawning(target.getUUID())||FreeForAllMatch.blocked(target))return false;
        return opponent(p,target);
    }
    private static boolean opponent(ServerPlayer p,LivingEntity target){
        if(p==target)return false;
        if(target instanceof Player||target instanceof BotEntity){
            var ffa=MatchManager.freeForAll();if(ffa!=null)return ffa.participant(p.getUUID())&&ffa.participant(target.getUUID());
            String a=BotManager.side(p),b=BotManager.side(target);
            if(BotManager.combatant(a)&&BotManager.combatant(b))return !a.equals(b);
            return !p.isAlliedTo(target);
        }
        // Match other custom melee weapons: normal creatures and valid training NPCs can be struck too.
        if(PropHuntMatch.npc(target)&&!CombatRules.npcTarget(target))return false;
        if(target instanceof net.minecraft.world.entity.TamableAnimal pet&&pet.isOwnedBy(p))return false;
        return !target.isAlliedTo(p);
    }
    public static void mode(ServerPlayer p){
        if(!equipped(p)||!allowed(p))return;var s=state(p);
        if(!s.locked&&s.mode==NONE&&now(p)>=s.modeReady){s.mode=DARK;s.remaining=ticks(cfg().darkDurationSeconds());s.fullAge=0;s.extensions.clear();sync(p.getServer());}
    }
    @SubscribeEvent public static void melee(net.minecraftforge.event.entity.player.AttackEntityEvent event){
        if(!DarkMoonItem.is(event.getEntity().getMainHandItem()))return;
        event.setCanceled(true);if(event.getEntity() instanceof ServerPlayer p)attack(p);
    }
    public static void attack(ServerPlayer p){
        if(!equipped(p)||!allowed(p))return;var s=state(p);long now=now(p);if(now<s.nextAttack)return;
        if(s.animationStart>=0&&now>Math.max(s.animationStart+20,s.nextAttack+5))s.combo=0;
        s.swing=s.combo;s.combo=(s.combo+1)%3;s.animationRate=DarkMoonConfig.attackRate(cfg(),s.mode==BLOOD);
        s.animationStart=now;s.modeAtSwing=s.mode;
        BaseDefenseDurability.attack(p,p.getMainHandItem()); // 기지방어: one swing spends one durability
        s.meleeHits.clear();s.meleeObjects.clear();s.meleeTrail.clear();
        s.swingAt=now+DarkMoonMotionTiming.hitTicks(s.swing,s.animationRate);
        s.nextAttack=now+DarkMoonMotionTiming.nextAttackTicks(s.swing,s.animationRate);
        updateItemState(p,s);sync(p.getServer());
    }
    public static void use(ServerPlayer p){
        if(!equipped(p)||!allowed(p))return;var s=state(p);long now=now(p);
        if(s.mode==DARK&&now>=s.shadowReady){s.shadowEnd=now+SHADOW_TICKS;s.shadowReady=now+SHADOW_COOLDOWN;}
        else if(s.mode==FULL&&now>=s.domainReady&&s.domainEnd<=now){s.domainEnd=now+DOMAIN_TICKS;}
        else if(s.mode==BLOOD&&!s.locked){clear(p,s,false);s.guardEnd=now+ticks(cfg().emptyGuardSeconds());heal(p,p.getMaxHealth()*.1f,false);}
        sync(p.getServer());
    }
    private static void endDomain(ServerPlayer p,State s){if(s.domainEnd>0){s.domainEnd=0;s.domainReady=now(p)+DOMAIN_COOLDOWN;}}
    private static void clear(ServerPlayer p,State s,boolean death){
        s.locked=false;s.mode=NONE;s.remaining=0;s.fullAge=0;s.shadowEnd=0;endDomain(p,s);s.modeReady=now(p)+MODE_COOLDOWN;
        s.swingAt=-1;s.animationStart=-1;s.combo=0;s.extensions.clear();updateItemState(p,s);
        if(death){s.guardEnd=0;s.guardGroupEnd=0;s.guardKey="";s.shadowReady=0;s.domainReady=0;s.modeReady=0;p.setAbsorptionAmount(Math.max(0,p.getAbsorptionAmount()-s.shield));s.shield=0;}
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED);
        p.getAttribute(Attributes.ATTACK_SPEED).removeModifier(SPEED);
    }
    public static void reset(LivingEntity entity){
        if(!(entity instanceof ServerPlayer p))return;var s=STATES.get(p.getUUID());if(s!=null)clear(p,s,true);
        for(var wave:List.copyOf(WAVES))if(wave.owner.equals(p.getUUID())){endWave(wave);WAVES.remove(wave);}ECHOES.removeIf(e->e.owner.equals(p.getUUID()));
        WAVE_MARKS.values().forEach(m->m.remove(p.getUUID()));BLOOD_MARKS.values().forEach(m->m.remove(p.getUUID()));
    }
    private static void extend(ServerPlayer p,UUID victim,int ticks,boolean hit){
        var s=STATES.get(p.getUUID());if(s==null||s.locked||(s.mode!=DARK&&s.mode!=FULL))return;
        // Each Wave owns its one-hit extension flag; rapid separate waves may each add one second.
        s.remaining+=ticks;
        promote(p,s);
    }
    private static void promote(ServerPlayer p,State s){
        if(s.locked)return;
        if(s.mode==DARK&&s.remaining>=ticks(cfg().fullThresholdSeconds())){s.mode=FULL;s.fullAge=0;s.shadowEnd=0;}
        if(s.mode==FULL&&s.remaining>=ticks(cfg().bloodThresholdSeconds())){s.mode=BLOOD;s.remaining=ticks(cfg().bloodDurationSeconds());endDomain(p,s);}
    }
    private static boolean inside(LivingEntity owner,Vec3 at){return Math.abs(at.x-owner.getX())<=10&&Math.abs(at.y-owner.getY())<=10&&Math.abs(at.z-owner.getZ())<=10;}
    private static boolean insideDomain(LivingEntity entity){
        var server=entity.getServer();if(server==null)return false;
        for(var entry:STATES.entrySet())if(entry.getValue().domainEnd>now(entity)){
            var owner=server.getPlayerList().getPlayer(entry.getKey());if(owner!=null&&owner.level()==entity.level()&&inside(owner,entity.position()))return true;
        }return false;
    }
    private static void modifiers(ServerPlayer p,State s){
        modifier(p,Attributes.MOVEMENT_SPEED,s.mode==FULL?cfg().fullMovementPercent()/100:s.mode==BLOOD?cfg().bloodMovementPercent()/100:0);
        modifier(p,Attributes.ATTACK_SPEED,s.mode==BLOOD?cfg().bloodAttackSpeedPercent()/100:0);
    }
    private static void modifier(ServerPlayer p,Attribute type,double value){
        var attribute=p.getAttribute(type);var old=attribute.getModifier(SPEED);
        if(old!=null&&old.getAmount()==value)return;if(old!=null)attribute.removeModifier(SPEED);
        if(value!=0)attribute.addTransientModifier(new AttributeModifier(SPEED,"Dark Moon speed",value,AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;var server=event.getServer();
        for(var p:server.getPlayerList().getPlayers()){
            if(equipped(p))state(p);var s=STATES.get(p.getUUID());if(s==null)continue;
            if(!p.isAlive()||p.isSpectator()||LobbyManager.respawning(p.getUUID())){reset(p);continue;}
            long now=now(p);
            if(!equipped(p)){s.swingAt=-1;s.animationStart=-1;s.combo=0;}
            if(s.domainEnd>0&&now>=s.domainEnd)endDomain(p,s);
            if(s.mode!=NONE&&!s.locked){
                promote(p,s);
                if(!insideDomain(p)||s.mode==BLOOD)s.remaining--;
                if(s.remaining<=0)clear(p,s,false);
            }
            if(s.swingAt>=0&&now>=s.swingAt){s.swingAt=-1;if(equipped(p)&&allowed(p))strike(p,s);}
            if(s.animationStart>=0&&equipped(p)&&allowed(p))sweep(p,s,now);
            modifiers(p,s);s.shield=Math.min(s.shield,p.getAbsorptionAmount());
            if(now%20==0)s.extensions.entrySet().removeIf(e->now-e.getValue()>20);
            updateItemState(p,s);
            if(s.domainEnd>now&&now%10==0)boundary(p);
        }
        for(var it=ECHOES.iterator();it.hasNext();){var e=it.next();if(e.level.getGameTime()<e.due)continue;it.remove();
            var p=server.getPlayerList().getPlayer(e.owner);var s=STATES.get(e.owner);
            if(p!=null&&allowed(p)&&p.level()==e.level&&s!=null&&(!e.shadow||s.shadowEnd>now(p)&&s.mode==DARK))launch(e);
        }
        // Death handlers can remove another owner's waves during hurt(). Iterate a stable snapshot.
        for(var w:List.copyOf(WAVES)){
            if(!WAVES.contains(w))continue;var p=server.getPlayerList().getPlayer(w.owner);
            if(p==null||!p.isAlive()||LobbyManager.respawning(p.getUUID())||p.level()!=w.level||!advance(p,w)){endWave(w);WAVES.remove(w);}
        }
        if(server.getTickCount()%5==0)sync(server);
        if(server.getTickCount()%20==0){prune(WAVE_MARKS,server,60);prune(BLOOD_MARKS,server,40);}
    }
    private static void prune(Map<UUID,Map<UUID,Long>> marks,net.minecraft.server.MinecraftServer server,int ticks){
        marks.values().forEach(m->m.entrySet().removeIf(e->{var p=server.getPlayerList().getPlayer(e.getKey());return p==null||now(p)-e.getValue()>ticks;}));marks.values().removeIf(Map::isEmpty);
    }
    private static void updateItemState(ServerPlayer p,State s){
        boolean ready=s.combo%3==2;
        for(var stack:p.getInventory().items)if(DarkMoonItem.is(stack)){
            var tag=stack.getOrCreateTag();
            if(tag.getInt("DarkMoonMode")!=s.mode)tag.putInt("DarkMoonMode",s.mode);
            if(tag.getBoolean("DarkMoonReady")!=ready)tag.putBoolean("DarkMoonReady",ready);
        }
    }
    private static void strike(ServerPlayer p,State s){
        // Projectile/sound emission happens once; the blade sweep runs independently every tick.
        int mode=s.mode;
        var dir=p.getLookAngle().normalize();
        var origin=p.getEyePosition();
        boolean emitsWave=mode!=NONE||s.swing==2;
        if(!emitsWave)p.serverLevel().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,
            net.minecraft.sounds.SoundSource.PLAYERS,1,.7f);
        if(mode==NONE&&s.swing!=2)return;
        launch(new Echo(p.getUUID(),p.serverLevel(),origin,dir,(float)cfg().waveDamage(),mode,now(p),false,true));
        if(mode>=FULL)ECHOES.add(new Echo(p.getUUID(),p.serverLevel(),origin,dir,(float)cfg().firstExtraDamage(),mode,now(p)+cfg().waveIntervalTicks(),false,false));
        if(mode==BLOOD)ECHOES.add(new Echo(p.getUUID(),p.serverLevel(),origin,dir,(float)cfg().secondExtraDamage(),mode,now(p)+2L*cfg().waveIntervalTicks(),false,false));
        if(mode==DARK&&s.shadowEnd>now(p))ECHOES.add(new Echo(p.getUUID(),p.serverLevel(),origin.subtract(dir),dir,(float)(cfg().waveDamage()*.3),DARK,now(p)+cfg().shadowDelayTicks(),true,true));
    }
    private static void sweep(ServerPlayer p,State s,long now){
        float time=(now-s.animationStart)/20f*s.animationRate;
        float duration=DarkMoonMotionTiming.duration(s.swing);
        float previous=Math.max(0,time-s.animationRate/20);
        if(time<0||previous>duration){s.meleeTrail.clear();return;}
        var segments=DarkMoonSweep.segments(s.swing,previous,Math.min(time,duration),p.position(),p.yBodyRot,p.getMainArm()==HumanoidArm.LEFT,(s.swing<2?cfg().meleeRange():cfg().thirdMeleeRange())-2.5);
        if(s.swing<2){
            for(var segment:segments){
                var last=s.meleeTrail.isEmpty()?null:s.meleeTrail.get(s.meleeTrail.size()-1);
                if(last==null||last.base().distanceToSqr(segment.base())>1e-10||last.tip().distanceToSqr(segment.tip())>1e-10)s.meleeTrail.add(segment);
            }
            segments=s.meleeTrail;
        }
        double reach=(s.swing<2?cfg().meleeRange():cfg().thirdMeleeRange())+.18;
        var eye=p.getEyePosition();float amount=(float)(s.swing==0?cfg().firstDamage():s.swing==1?cfg().secondDamage():cfg().thirdDamage());
        for(var target:p.serverLevel().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(reach+1),e->e!=p&&e.isAlive()&&!e.isSpectator()&&enemy(p,e)&&!s.meleeHits.contains(e.getUUID()))){
            if(!p.isAlive())return;
            for(var segment:segments){
                var hit=DarkMoonSweep.combatContact(segment,target.getBoundingBox());
                if(hit.isEmpty()||eye.distanceToSqr(hit.get())>reach*reach)continue;
                var obstruction=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(eye,hit.get(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
                if(obstruction.getType()!=HitResult.Type.MISS)continue;
                s.meleeHits.add(target.getUUID());damage(p,target,amount,false);break;
            }
        }
        for(var segment:segments){
            var block=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(segment.base(),segment.tip(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
            if(block.getType()!=HitResult.Type.BLOCK||eye.distanceToSqr(block.getLocation())>reach*reach)continue;
            var visible=p.serverLevel().clip(new net.minecraft.world.level.ClipContext(eye,block.getLocation(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
            if(visible.getType()!=HitResult.Type.MISS&&!visible.getBlockPos().equals(block.getBlockPos()))continue;
            if(s.meleeObjects.add(block.getBlockPos().immutable()))GimmickEntity.hit(p.serverLevel(),block.getBlockPos(),amount);
        }
    }
    /** Full SAT: view-oriented box against a world AABB, including the nine cross axes. */
    static boolean boxHits(AABB box,Vec3 centre,Vec3 right,Vec3 up,Vec3 forward,double width,double height,double depth){
        Vec3 delta=box.getCenter().subtract(centre);double x=box.getXsize()/2,y=box.getYsize()/2,z=box.getZsize()/2;
        Vec3[] axes={right,up,forward,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1)};
        for(var axis:axes)if(separates(axis,delta,right,up,forward,width,height,depth,x,y,z))return false;
        for(int i=0;i<3;i++)for(int j=3;j<6;j++)if(separates(axes[i].cross(axes[j]),delta,right,up,forward,width,height,depth,x,y,z))return false;
        return true;
    }
    private static boolean separates(Vec3 axis,Vec3 d,Vec3 r,Vec3 u,Vec3 f,double w,double h,double depth,double x,double y,double z){
        if(axis.lengthSqr()<1e-10)return false;
        double extent=Math.abs(axis.dot(r))*w+Math.abs(axis.dot(u))*h+Math.abs(axis.dot(f))*depth+Math.abs(axis.x)*x+Math.abs(axis.y)*y+Math.abs(axis.z)*z;
        return Math.abs(d.dot(axis))>=extent-1e-7;
    }
    private static void launch(Echo e){
        // Play the supplied state sound for every actual emission, including delayed and shadow waves.
        e.level.playSound(null,e.origin.x,e.origin.y,e.origin.z,TurretSounds.moonWave(e.mode),net.minecraft.sounds.SoundSource.PLAYERS,.8f,1f);
        var w=new Wave(e);WAVES.add(w);sendLevel(e.level,new GungangNetwork.MoonWave(new WaveFx(w.id,e.origin.x,e.origin.y,e.origin.z,e.direction.x,e.direction.y,e.direction.z,COLORS[e.mode],1,false,w.speed,w.range)));
    }
    private static void endWave(Wave w){sendLevel(w.level,new GungangNetwork.MoonWave(new WaveFx(w.id,w.at.x,w.at.y,w.at.z,0,0,0,0,0,true,w.speed,w.range)));}
    private static boolean advance(ServerPlayer p,Wave w){
        var s=STATES.get(p.getUUID());var right=new Vec3(w.direction.z,0,-w.direction.x).normalize();if(right.lengthSqr()<.01)right=new Vec3(1,0,0);var up=w.direction.cross(right).normalize();
        // Quarter-block steps; damage bounds match the horizontal moonlight blade.
        int steps=Math.max(1,(int)Math.ceil(w.speed/.25));double distance=w.speed/steps;
        for(int step=0;step<steps;step++){
            var next=w.at.add(w.direction.scale(distance));boolean wall=false;
            var broad=new AABB(next,next).inflate(2.1,3.2,2.1);
            // Trace only the flight path, never the terrain beneath the visual/damage bounds.
            var block=w.level.clip(new net.minecraft.world.level.ClipContext(w.at.subtract(w.direction.scale(WAVE_DEPTH/2)),next.subtract(w.direction.scale(WAVE_DEPTH/2)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
            boolean domain=s!=null&&s.domainEnd>now(p)&&inside(p,next);
            hitWaveObjects(p,w,next,right,up,domain);
            if(block.getType()!=HitResult.Type.MISS){
                if(!domain||!inside(p,block.getLocation())){
                    w.at=block.getLocation();
                    return false;
                }
                wall=true;
            }
            if(wall)w.throughWall=true;
            for(var target:w.level.getEntitiesOfClass(LivingEntity.class,broad,e->!w.hit.contains(e.getUUID())&&enemy(p,e))){
                if(!boxHits(DarkMoonSweep.jumpBounds(target.getBoundingBox()),next,right,up,w.direction,WAVE_WIDTH/2,WAVE_HEIGHT/2,WAVE_DEPTH/2))continue;
                if(!domain&&!w.level.clip(new net.minecraft.world.level.ClipContext(w.at.subtract(w.direction.scale(WAVE_DEPTH/2)),target.getBoundingBox().getCenter(),net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p)).getType().equals(HitResult.Type.MISS))continue;
                var previousWave=ACTIVE_WAVE.get();ACTIVE_WAVE.set(w);
                try{if(damage(p,target,w.damage*(w.throughWall?.65f:1),true))w.hit.add(target.getUUID());}
                finally{if(previousWave==null)ACTIVE_WAVE.remove();else ACTIVE_WAVE.set(previousWave);}
            }
            w.at=next;w.distance+=distance;if(w.distance-WAVE_DEPTH/2>=w.range)return false;
        }return true;
    }
    private static void hitWaveObjects(ServerPlayer owner,Wave wave,Vec3 centre,Vec3 right,Vec3 up,boolean penetrate){
        double hw=WAVE_WIDTH/2,hh=WAVE_HEIGHT/2,hd=WAVE_DEPTH/2;
        double ex=Math.abs(right.x)*hw+Math.abs(up.x)*hh+Math.abs(wave.direction.x)*hd;
        double ey=Math.abs(right.y)*hw+Math.abs(up.y)*hh+Math.abs(wave.direction.y)*hd;
        double ez=Math.abs(right.z)*hw+Math.abs(up.z)*hh+Math.abs(wave.direction.z)*hd;
        var min=net.minecraft.core.BlockPos.containing(centre.x-ex,centre.y-ey,centre.z-ez);
        var max=net.minecraft.core.BlockPos.containing(centre.x+ex,centre.y+ey,centre.z+ez);
        for(var cursor:net.minecraft.core.BlockPos.betweenClosed(min,max)){
            if(!wave.level.hasChunkAt(cursor))continue;
            var gimmick=GimmickEntity.at(wave.level,cursor);
            if(gimmick==null||wave.hitObjects.contains(gimmick.getBlockPos()))continue;
            var state=wave.level.getBlockState(cursor);
            boolean contact=false;
            for(var box:state.getShape(wave.level,cursor).toAabbs()){
                var worldBox=box.move(cursor);
                if(!boxHits(worldBox,centre,right,up,wave.direction,hw,hh,hd))continue;
                if(!penetrate){
                    var obstruction=wave.level.clip(new net.minecraft.world.level.ClipContext(wave.at,worldBox.getCenter(),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,owner));
                    if(obstruction.getType()!=HitResult.Type.MISS&&GimmickEntity.at(wave.level,obstruction.getBlockPos())!=gimmick)continue;
                }
                contact=true;break;
            }
            if(!contact)continue;
            wave.hitObjects.add(gimmick.getBlockPos().immutable());
            gimmick.damage(wave.damage*(wave.throughWall?.65f:1));
        }
    }
    private static boolean damage(ServerPlayer p,LivingEntity target,float amount,boolean wave){
        int immunity=target.invulnerableTime;target.invulnerableTime=0;boolean hurt=false;
        UUID previous=WAVE_OWNER.get();
        if(wave)WAVE_OWNER.set(p.getUUID());else WAVE_OWNER.remove();
        try{
            // Suppress both vanilla knockback and CombatRules' deferred knockback repair.
            boolean[] result={false};
            CombatRules.quietly(()->result[0]=target.hurt(p.damageSources().playerAttack(p),amount));
            hurt=result[0];
        }
        finally{
            if(previous==null)WAVE_OWNER.remove();else WAVE_OWNER.set(previous);
            target.invulnerableTime=hurt?0:immunity;
        }
        if(!hurt){
            var state=state(p);
            if(now(p)-state.lastDamageWarning>=100){
                state.lastDamageWarning=now(p);
                com.mojang.logging.LogUtils.getLogger().warn("Dark Moon hit rejected: attacker={}, target={} ({}), wave={}, amount={}, invulnerable={}, safeZone={}, respawning={}",
                    p.getScoreboardName(),target.getScoreboardName(),target.getType(),wave,amount,target.isInvulnerable(),SafeZones.contains(target),LobbyManager.respawning(target.getUUID()));
            }
        }
        return hurt;
    }
    /** Called immediately after vanilla actuallyHurt, before match respawn can restore the victim's health. */
    public static void dealt(LivingEntity victim,DamageSource source,float before,float absorption){
        if(victim.level().isClientSide)return;
        float actual=Math.max(0,before-victim.getHealth()),absorbed=Math.max(0,absorption-victim.getAbsorptionAmount());
        var own=STATES.get(victim.getUUID());if(own!=null)own.shield=Math.max(0,own.shield-absorbed);
        if(actual+absorbed<=0)return;
        var attacker=responsible(victim,source);if(!(attacker instanceof ServerPlayer p)||!opponent(p,victim))return;
        var s=STATES.get(p.getUUID());if(s==null||!p.isAlive())return;
        var wave=ACTIVE_WAVE.get();
        if(actual>0&&(s.mode==DARK||s.mode==FULL)&&p.getUUID().equals(WAVE_OWNER.get())&&wave!=null&&wave.bonusEligible){
            WAVE_MARKS.computeIfAbsent(victim.getUUID(),id->new HashMap<>()).put(p.getUUID(),now(p));
            if(!wave.bonusGranted){wave.bonusGranted=true;extend(p,victim.getUUID(),ticks(cfg().hitDurationSeconds()),true);}
        }
        if(s.mode==BLOOD){BLOOD_MARKS.computeIfAbsent(victim.getUUID(),id->new HashMap<>()).put(p.getUUID(),now(p));heal(p,(float)(actual*cfg().bloodLifestealPercent()/100),true);}
    }
    private static void heal(ServerPlayer p,float amount,boolean shield){
        float before=p.getHealth();p.heal(amount);float restored=Math.max(0,p.getHealth()-before);
        if(shield&&p.getHealth()>=p.getMaxHealth()){
            var s=state(p);float extra=Math.min(Math.max(0,amount-restored),(float)cfg().bloodMaxShield()-s.shield);
            if(extra>0){s.shield+=extra;p.setAbsorptionAmount(p.getAbsorptionAmount()+extra);}
        }
    }
    private static Entity controller(Entity entity){
        if(entity==null)return null;
        UUID owner=entity instanceof TurretEntity t?t.owner():entity instanceof CommandFlagEntity f?f.owner():entity instanceof BearTrapEntity b?b.owner():entity instanceof DeployableEntity d?d.owner():null;
        if(owner!=null&&entity.getServer()!=null)return entity.getServer().getPlayerList().getPlayer(owner);
        if(entity instanceof net.minecraft.world.entity.TamableAnimal pet&&pet.getOwner()!=null)return pet.getOwner();
        return entity;
    }
    private static Entity responsible(LivingEntity victim,DamageSource source){
        Entity e=DamageCredit.attacker(victim,source);
        if(e instanceof TurretEntity turret&&turret.owner()!=null)return victim.getServer().getPlayerList().getPlayer(turret.owner());
        if(e instanceof net.minecraft.world.entity.TamableAnimal pet&&pet.getOwner()!=null)return pet.getOwner();
        return e;
    }
    private static boolean domainBlocks(LivingEntity victim,DamageSource source){
        if(victim.level().isClientSide||victim.getServer()==null)return false;
        Entity attacker=DamageCredit.attacker(victim,source);
        Entity victimOwner=controller(victim),attackOwner=controller(attacker);
        Vec3 position=attacker==null?source.getSourcePosition():attacker.position();
        if(source.getDirectEntity() instanceof TurretEntity turret)position=turret.position();
        for(var entry:STATES.entrySet())if(entry.getValue().domainEnd>now(victim)){
            var owner=victim.getServer().getPlayerList().getPlayer(entry.getKey());
            if(owner==null||owner.level()!=victim.level())continue;
            if(victimOwner==owner&&position!=null&&!inside(owner,position))return true;
            if(attackOwner==owner&&(!inside(owner,victim.position())||position!=null&&!inside(owner,position)))return true;
        }
        return false;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void domainHurt(LivingHurtEvent event){
        if(domainBlocks(event.getEntity(),event.getSource()))event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void gate(LivingAttackEvent event){
        var victim=event.getEntity();if(victim.level().isClientSide)return;var attacker=responsible(victim,event.getSource());long now=now(victim);
        if(domainBlocks(victim,event.getSource())){event.setCanceled(true);return;}
        var s=STATES.get(victim.getUUID());if(s==null)return;
        var source=event.getSource();String key=attackKey(victim,source,attacker);
        if(now<=s.guardGroupEnd&&!key.isEmpty()&&key.equals(s.guardKey)){event.setCanceled(true);return;}
        if(s.guardEnd>now&&(attacker!=null&&attacker!=victim||source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION))&&!source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)){
            s.guardEnd=0;s.guardKey=key;s.guardGroupEnd=now+60;event.setCanceled(true);
            if(DarkMoonItem.is(victim.getMainHandItem()))BaseDefenseDurability.attack(victim,victim.getMainHandItem()); // 기지방어: a block spends durability too
        }
    }
    @SubscribeEvent public static void projectile(net.minecraftforge.event.entity.EntityJoinLevelEvent event){
        if(!event.getLevel().isClientSide&&event.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile p)
            p.getPersistentData().putLong("DarkMoonShotTick",event.getLevel().getGameTime());
    }
    private static String attackKey(LivingEntity victim,DamageSource source,Entity attacker){
        var direct=source.getDirectEntity();
        if(direct instanceof net.minecraft.world.entity.projectile.Projectile p&&p.getPersistentData().contains("DarkMoonShotTick"))
            return "shot:"+(attacker==null?"":attacker.getUUID())+":"+p.getType().toString()+":"+p.getPersistentData().getLong("DarkMoonShotTick");
        if(source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION))return "blast:"+(direct==null?attacker==null?"world":attacker.getUUID():direct.getUUID())+":"+now(victim);
        return "";
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void hurt(LivingHurtEvent event){
        var s=STATES.get(event.getEntity().getUUID());if(s==null)return;
        if(s.mode==FULL)event.setAmount(event.getAmount()*.85f);else if(s.mode==BLOOD)event.setAmount(event.getAmount()*(float)(1+cfg().bloodDamageTakenPercent()/100));
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void death(LivingDeathEvent event){
        var victim=event.getEntity();if(victim.level().isClientSide)return;
        var marks=WAVE_MARKS.remove(victim.getUUID());if(marks!=null)for(var entry:marks.entrySet()){
            var p=victim.getServer().getPlayerList().getPlayer(entry.getKey());if(p!=null&&now(p)-entry.getValue()<=60)extend(p,victim.getUUID(),160,false);
        }
        marks=BLOOD_MARKS.remove(victim.getUUID());if(marks!=null)for(var entry:marks.entrySet()){
            var p=victim.getServer().getPlayerList().getPlayer(entry.getKey());var s=STATES.get(entry.getKey());if(p!=null&&s!=null&&s.mode==BLOOD&&now(p)-entry.getValue()<=40)heal(p,p.getMaxHealth()*.05f,false);
        }
        reset(victim);
    }
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){reset(event.getEntity());STATES.remove(event.getEntity().getUUID());}
    @SubscribeEvent public static void dimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event){reset(event.getEntity());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){STATES.clear();LAST_FRAME.clear();WAVES.clear();ECHOES.clear();WAVE_MARKS.clear();BLOOD_MARKS.clear();}
    private static void boundary(ServerPlayer p){
        var dust=new DustParticleOptions(new org.joml.Vector3f(.35f,.48f,1),1.1f);
        for(int i=-10;i<=10;i+=2)for(int a:new int[]{-10,10})for(int b:new int[]{-10,10}){
            p.serverLevel().sendParticles(dust,p.getX()+i,p.getY()+a,p.getZ()+b,1,0,0,0,0);
            p.serverLevel().sendParticles(dust,p.getX()+a,p.getY()+i,p.getZ()+b,1,0,0,0,0);
            p.serverLevel().sendParticles(dust,p.getX()+a,p.getY()+b,p.getZ()+i,1,0,0,0,0);
        }
    }
    private static void sendLevel(ServerLevel level,Object packet){for(var p:level.players())GungangNetwork.send(p,packet);}
    private static void sync(net.minecraft.server.MinecraftServer server){
        for(var level:server.getAllLevels()){
            var views=new ArrayList<View>();for(var p:level.players()){
                var s=STATES.get(p.getUUID());if(s==null)continue;
                if(s.mode==NONE&&!equipped(p)&&s.guardEnd<=now(p)&&s.modeReady<=now(p))continue;
                views.add(new View(p.getId(),s.mode,s.remaining,s.fullAge,s.shadowEnd,s.domainEnd,s.modeReady,s.mode==DARK?s.shadowReady:s.domainReady,s.guardEnd,s.swing,s.animationStart,s.animationRate,
                    s.mode==DARK?ticks(cfg().fullThresholdSeconds()):s.mode==FULL?ticks(cfg().bloodThresholdSeconds()):s.mode==BLOOD?ticks(cfg().bloodDurationSeconds()):MODE_COOLDOWN,
                    ticks(cfg().emptyGuardSeconds())));
            }
            for(var p:level.players()){
                var marks=new ArrayList<Mark>();var s=STATES.get(p.getUUID());
                if(s!=null&&s.mode==BLOOD)for(var target:level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(25),e->(e instanceof Player||e instanceof BotEntity)&&e.getHealth()<=20&&enemy(p,e)&&p.distanceToSqr(e)<=625))marks.add(new Mark(target.getX(),target.getY()+target.getBbHeight()/2,target.getZ()));
                String json=ServerFiles.GSON.toJson(new Frame(views,marks));
                if(!json.equals(LAST_FRAME.put(p,json)))GungangNetwork.send(p,new GungangNetwork.MoonFrame(json));
            }
        }
    }
    private DarkMoon(){}
}
