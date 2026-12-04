package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 43 "Stubby" Voltaic SMG (TaCZ gun {@value #GUN}, item config voltaic_smg).
 * <ul>
 * <li>조정관 (TaCZ fire select key or mouse wheel, {@code voltaicMode}): AUTO fires the gun, BUILD places coils with the
 * attack key ({@code voltaicBuild}) instead of firing. Up to maxCoils coils each; a further one retires the oldest.</li>
 * <li>Each round deals bulletDamage (headshots and distance aside) and 감전 for bulletShockSeconds. The pack's own
 * poison, wither and slowness on hit are dropped.</li>
 * <li>A round that hits a coil charges it for coilChargeSeconds; one that hits a turret charges it for
 * turretChargeSeconds instead of hurting it. Charged coils and turrets no further than arcRange apart are joined by a
 * straight current. Touching a charged coil or a current deals electricDamagePerSecond and 감전 to anyone, allies and
 * the owner included; turrets take none.</li>
 * </ul>
 * Currents are sent to clients as entity id pairs ({@link GungangNetwork.VoltaicArcs}) every other tick.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class Voltaic {
    public static final String GUN="deep_rock_galactic:voltaic";
    public static final String MODE="VoltaicMode";
    public static boolean is(ItemStack stack){return stack!=null&&stack.hasTag()&&GUN.equals(stack.getTag().getString("GunId"));}
    static boolean bullet(Entity direct){return direct instanceof Las5Damage.BulletAccess bullet&&GUN.equals(String.valueOf(bullet.getGunId()));}
    /** 0 AUTO, 1 BUILD. */
    public static boolean building(ItemStack stack){return is(stack)&&stack.getTag().getInt(MODE)==1;}
    private static ExtraGadgetConfig.VoltaicSmg config(){return ExtraGadgetConfig.voltaicSmg;}
    private static int ticks(double seconds){return Math.max(1,(int)Math.round(seconds*20));}

    // ---- modes and building ----
    public static void cycle(ServerPlayer p){
        var stack=p.getMainHandItem();if(!is(stack)||!p.isAlive()||p.isSpectator())return;
        boolean build=!building(stack);
        stack.getOrCreateTag().putInt(MODE,build?1:0);p.inventoryMenu.broadcastChanges();
        p.displayClientMessage(Component.literal(build?"BUILD — 좌클릭으로 코일 설치 ("+owned(p.serverLevel(),p.getUUID()).size()+"/"+config().maxCoils()+")":"AUTO — 사격")
                .withStyle(build?net.minecraft.ChatFormatting.YELLOW:net.minecraft.ChatFormatting.WHITE),true);
        p.level().playSound(null,p.blockPosition(),SoundEvents.UI_BUTTON_CLICK.value(),SoundSource.PLAYERS,.4f,build?1.4f:1.1f);
    }
    /** Where a coil would stand for this player's aim (the block above the aimed top face), or null. */
    public static BlockPos target(net.minecraft.world.entity.player.Player p){return GadgetManager.target(p,config().placeRange());}
    /** The coil's box standing on {@code pos}. */
    public static AABB bounds(net.minecraft.world.level.Level level,BlockPos pos){
        double y=PlacementSurface.height(level,pos);
        return new AABB(pos.getX(),y,pos.getZ(),pos.getX()+1,y+VoltaicCoilEntity.HEIGHT,pos.getZ()+1);
    }
    /** Free, supported, outside safe zones and spawns: the same footing rules as a landmine. */
    public static boolean valid(net.minecraft.world.entity.player.Player p,BlockPos pos){
        if(pos==null||!p.isAlive()||p.isSpectator()||SafeZones.contains(p))return false;
        var level=p.level();
        if(!level.getWorldBorder().isWithinBounds(pos)||pos.getY()<level.getMinBuildHeight()||pos.getY()+2>level.getMaxBuildHeight())return false;
        var box=bounds(level,pos);
        if(SafeZones.contains(level,box.getCenter().x,box.minY,box.getCenter().z)||LobbyManager.inEitherSpawn(level,box))return false;
        // No block, body, coil or turret in the way (coils and turrets are living entities too).
        if(!level.noCollision(box)||!level.getEntities((Entity)null,box,e->!e.isSpectator()&&e instanceof LivingEntity).isEmpty())return false;
        return PlacementSurface.supports(level,pos,box.minY);
    }
    public static void build(ServerPlayer p){
        var stack=p.getMainHandItem();
        if(!building(stack)||!p.isAlive()||p.isSpectator()||LobbyManager.respawning(p.getUUID())||FreeForAllMatch.blocked(p)||Cryo.frozen(p))return;
        var level=p.serverLevel();var pos=target(p);
        if(!valid(p,pos)){p.displayClientMessage(Component.literal("여기에는 코일을 설치할 수 없습니다").withStyle(net.minecraft.ChatFormatting.GRAY),true);return;}
        var coils=owned(level,p.getUUID());
        // Over the limit the oldest coil gives way.
        coils.sort(Comparator.comparingLong(c->c.placedAt));
        while(coils.size()>=config().maxCoils()){coils.remove(0).discard();}
        var coil=GadgetItems.VOLTAIC_COIL.get().create(level);if(coil==null)return;
        var box=bounds(level,pos);
        coil.setup(p,new Vec3(box.getCenter().x,box.minY,box.getCenter().z));
        if(!level.addFreshEntity(coil))return;
        level.playSound(null,pos,SoundEvents.ANVIL_PLACE,SoundSource.PLAYERS,.35f,1.8f);
        level.playSound(null,pos,SoundEvents.COPPER_PLACE,SoundSource.PLAYERS,.8f,.8f);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
        p.displayClientMessage(Component.literal("코일 설치 ("+(coils.size()+1)+"/"+config().maxCoils()+")").withStyle(net.minecraft.ChatFormatting.YELLOW),true);
    }
    static List<VoltaicCoilEntity> owned(ServerLevel level,UUID owner){
        var list=new ArrayList<VoltaicCoilEntity>();
        for(var e:level.getAllEntities())if(e instanceof VoltaicCoilEntity coil&&!coil.isRemoved()&&owner.equals(coil.owner()))list.add(coil);
        return list;
    }
    static void clearOwned(net.minecraft.server.MinecraftServer server,UUID owner){
        for(var level:server.getAllLevels())owned(level,owner).forEach(Entity::discard);
    }
    static int clearAll(net.minecraft.server.MinecraftServer server){
        int count=0;
        for(var level:server.getAllLevels()){
            var coils=new ArrayList<VoltaicCoilEntity>();
            for(var e:level.getAllEntities())if(e instanceof VoltaicCoilEntity coil)coils.add(coil);
            for(var coil:coils){coil.discard();count++;}
        }
        TURRETS.clear();return count;
    }

    // ---- charging ----
    private record Charge(long until,UUID by){}
    /** Charged turrets: the game time their charge ends and who charged them. */
    private static final Map<TurretEntity,Charge> TURRETS=new WeakHashMap<>();
    static void coilHit(VoltaicCoilEntity coil,Entity shooter){
        boolean was=coil.charged();
        coil.charge(ticks(config().coilChargeSeconds()),shooter==null?null:shooter.getUUID());
        if(!was)charged(coil);
    }
    private static void charged(Entity node){
        var level=(ServerLevel)node.level();
        level.playSound(null,node.blockPosition(),SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.7f,1.8f);
        level.playSound(null,node.blockPosition(),SoundEvents.LIGHTNING_BOLT_IMPACT,SoundSource.PLAYERS,.35f,1.9f);
        var at=top(node);level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,at.x,at.y,at.z,16,.4,.2,.4,.2);
    }
    /** Where a node's currents meet it: a coil's round top, a turret's head. */
    public static Vec3 top(Entity node){
        if(node instanceof VoltaicCoilEntity coil)return coil.knob();
        var box=node.getBoundingBox();return new Vec3(box.getCenter().x,box.minY+box.getYsize()*.8,box.getCenter().z);
    }

    // ---- rounds ----
    /** Bodies a 43 round hit this tick: the pack's potion effects are dropped for them. */
    private static final Map<LivingEntity,Long> HIT=new WeakHashMap<>();
    /** Set while this class applies its own slowness, which the filter must let through. */
    private static boolean applying;
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void attack(net.minecraftforge.event.entity.living.LivingAttackEvent event){
        var victim=event.getEntity();var direct=event.getSource().getDirectEntity();
        if(victim.level().isClientSide||!bullet(direct))return;
        if(victim instanceof TurretEntity turret){
            // A 43 round charges a turret instead of hurting it.
            event.setCanceled(true);
            var old=TURRETS.get(turret);long now=turret.level().getGameTime();
            var by=event.getSource().getEntity();
            TURRETS.put(turret,new Charge(Math.max(old==null?0:old.until(),now+ticks(config().turretChargeSeconds())),by==null?turret.owner():by.getUUID()));
            if(old==null||old.until()<=now)charged(turret);
        }
    }
    /** The round's fixed damage replaces the pack's (headshots and distance included); the victim is 감전. */
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        var victim=event.getEntity();if(victim.level().isClientSide||!bullet(event.getSource().getDirectEntity()))return;
        event.setAmount((float)config().bulletDamage());
        HIT.put(victim,victim.level().getGameTime());
        shock(victim,config().bulletShockSeconds());
    }
    /** GunSmithLib's pack effects for this gun (poison, wither, slowness) are not part of 43. */
    @SubscribeEvent public static void effect(net.minecraftforge.event.entity.living.MobEffectEvent.Applicable event){
        var body=event.getEntity();if(applying||body.level().isClientSide)return;
        Long at=HIT.get(body);if(at==null||body.level().getGameTime()-at>1)return;
        var effect=event.getEffectInstance().getEffect();
        if(effect==MobEffects.POISON||effect==MobEffects.WITHER||effect==MobEffects.MOVEMENT_SLOWDOWN)event.setResult(Event.Result.DENY);
    }
    /** 감전: the health bar's shock icon and a brief slowness. */
    static void shock(LivingEntity body,double seconds){
        if(seconds<=0||!body.isAlive())return;
        int ticks=ticks(seconds);
        ArcShock.stun(body,ticks);
        int amplifier=config().shockSlownessLevel()-1;
        if(amplifier<0)return;
        var current=body.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if(current!=null&&(current.getAmplifier()>amplifier||current.getDuration()>ticks))return;
        applying=true;
        try{body.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,ticks,amplifier,false,true,true));}finally{applying=false;}
    }

    // ---- currents ----
    private record Arc(Entity a,Entity b){}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var server=event.getServer();var c=config();
        TURRETS.entrySet().removeIf(e->e.getKey().isRemoved()||!e.getKey().isAlive()||e.getKey().level().getGameTime()>=e.getValue().until());
        int interval=ticks(c.damageIntervalSeconds());
        for(var level:server.getAllLevels()){
            var nodes=new ArrayList<Entity>();
            for(var e:level.getAllEntities())if(e instanceof VoltaicCoilEntity coil&&coil.charged()&&!coil.isRemoved())nodes.add(coil);
            for(var turret:TURRETS.keySet())if(turret.level()==level)nodes.add(turret);
            var arcs=new ArrayList<Arc>();
            double range=c.arcRange();
            for(int i=0;i<nodes.size();i++)for(int j=i+1;j<nodes.size();j++)
                if(top(nodes.get(i)).distanceToSqr(top(nodes.get(j)))<=range*range)arcs.add(new Arc(nodes.get(i),nodes.get(j)));
            if(level.getGameTime()%2==0)sync(level,arcs);
            for(var arc:arcs){if(arc.a() instanceof VoltaicCoilEntity coil)coil.joined();if(arc.b() instanceof VoltaicCoilEntity coil)coil.joined();}
            if(nodes.isEmpty()||level.getGameTime()%interval!=0)continue;
            float amount=(float)(c.electricDamagePerSecond()*interval/20.0);
            var hits=new HashMap<LivingEntity,Entity>();
            for(var node:nodes){
                if(!(node instanceof VoltaicCoilEntity coil))continue;
                for(var body:level.getEntitiesOfClass(LivingEntity.class,coil.getBoundingBox().inflate(.05),Voltaic::conducts))hits.putIfAbsent(body,coil);
            }
            for(var arc:arcs){
                var from=top(arc.a());var to=top(arc.b());double half=c.arcHitWidth()/2;
                var area=new AABB(from,to).inflate(half+.1);
                for(var body:level.getEntitiesOfClass(LivingEntity.class,area,Voltaic::conducts)){
                    if(hits.containsKey(body))continue;
                    // The straight current against the body's box, thickened by the current's width.
                    if(body.getBoundingBox().inflate(half).clip(from,to).isPresent()||body.getBoundingBox().inflate(half).contains(from))hits.put(body,arc.a());
                }
            }
            for(var hit:hits.entrySet())zap(level,hit.getKey(),hit.getValue(),amount);
        }
    }
    /** Bodies a current hurts: players, bots and match NPCs, of any team; never turrets or coils. */
    private static boolean conducts(LivingEntity body){
        return !(body instanceof TurretEntity)&&!(body instanceof VoltaicCoilEntity)&&CombatRules.target(body)&&HiddenWeaponTargets.valid(body)
                &&!LobbyManager.inEitherSpawn(body.level(),body.getBoundingBox());
    }
    private static void zap(ServerLevel level,LivingEntity body,Entity node,float amount){
        UUID by=node instanceof VoltaicCoilEntity coil?coil.chargedBy():node instanceof TurretEntity turret&&TURRETS.get(turret)!=null?TURRETS.get(turret).by():null;
        var attacker=by==null?null:level.getServer().getPlayerList().getPlayer(by)!=null?level.getServer().getPlayerList().getPlayer(by):level.getEntity(by);
        if(amount>0){
            int immunity=body.invulnerableTime;body.invulnerableTime=0;
            // OrdnanceDamage reaches allies and the owner too: the current spares no one. No knockback.
            var type=level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC);
            CombatRules.quietly(()->OrdnanceDamage.hurt(body,new net.minecraft.world.damagesource.DamageSource(type,null,attacker),amount));
            if(body.isAlive())body.invulnerableTime=Math.min(immunity,body.invulnerableTime);
        }
        shock(body,config().contactShockSeconds());
        if(level.getGameTime()%6==0)level.playSound(null,body.getX(),body.getY(),body.getZ(),SoundEvents.BEE_STING,SoundSource.PLAYERS,.5f,1.8f);
        var at=body.getBoundingBox().getCenter();
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,at.x,at.y,at.z,4,body.getBbWidth()*.4,body.getBbHeight()*.3,body.getBbWidth()*.4,.1);
    }
    private static void sync(ServerLevel level,List<Arc> arcs){
        int[] pairs=new int[Math.min(arcs.size(),512)*2];
        for(int i=0;i<pairs.length/2;i++){pairs[i*2]=arcs.get(i).a().getId();pairs[i*2+1]=arcs.get(i).b().getId();}
        boolean any=pairs.length>0;
        for(var p:level.players()){
            if(!GungangNetwork.installed(p))continue;
            // Clients forget currents on their own once the packets stop; an empty list is sent once when they end.
            if(any||LAST_ANY.remove(p.getUUID()))GungangNetwork.send(p,new GungangNetwork.VoltaicArcs(pairs));
            if(any)LAST_ANY.add(p.getUUID());
        }
    }
    private static final Set<UUID> LAST_ANY=new HashSet<>();

    /** BUILD mode does not fire: the attack key places coils instead. Both sides, so no round is predicted. */
    @SuppressWarnings("unchecked") public static void registerShootHook(){
        try{
            var shootType=(Class<Event>)Class.forName("com.tacz.guns.api.event.common.GunShootEvent");
            var shootItem=shootType.getMethod("getGunItemStack");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,false,shootType,event->{
                try{if(shootItem.invoke(event) instanceof ItemStack stack&&building(stack))event.setCanceled(true);}
                catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            });
        }catch(ClassNotFoundException absent){/* Optional TaCZ. */}
        catch(ReflectiveOperationException e){throw new IllegalStateException("TaCZ shoot hook unavailable",e);}
    }
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)clearOwned(p.server,p.getUUID());LAST_ANY.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){TURRETS.clear();HIT.clear();LAST_ANY.clear();}
    private Voltaic(){}
}
