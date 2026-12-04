package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class GadgetManager {
    public static int clearAll(net.minecraft.server.MinecraftServer server) {
        Neurotoxin.reset(server);
        DeployableLedger.get(server).clearAll();
        int count=CompoundBow.clearArrows(server);
        for(var level:server.getAllLevels()) {
            var attacks=new ArrayList<net.minecraft.world.entity.Entity>();
            for(var entity:level.getAllEntities())if(entity instanceof CommandFlagEntity||entity instanceof VoidAnchorEntity||entity instanceof OrdnanceEntity||entity instanceof MolotovEntity||entity instanceof ArrowGrenadeEntity||entity instanceof ArrowFragmentEntity)attacks.add(entity);
            attacks.forEach(net.minecraft.world.entity.Entity::discard);
            var entities=new ArrayList<DeployableEntity>();
            for(var entity:level.getAllEntities())if(entity instanceof DeployableEntity placed)entities.add(placed);
            for(var entity:entities) {entity.discard();count++;}
        }
        PLACED.clear();count+=BearTraps.clearAll(server);count+=Turrets.clearAll(server);count+=Voltaic.clearAll(server);
        for(var player:server.getPlayerList().getPlayers()) {cancel(player);AirAssault.clear(player);}
        PREVIEW.clear();return count;
    }
    private record Healing(int remaining,float perTick,int elapsed) { }
    private record Boost(long end) { }
    private record Preview(String kind,int slot) { }
    private static final Map<UUID,Preview> PREVIEW=new HashMap<>();
    private static final Map<UUID,List<Healing>> HEALING=new HashMap<>();
    private static final Map<UUID,Boost> BOOST=new HashMap<>();
    private static final Map<UUID,DeployableEntity> PLACED=new HashMap<>();
    /** Recovery potion health still to come for this player. */
    public static float pendingHeal(UUID id) {var heals=HEALING.get(id);if(heals==null)return 0;float total=0;for(var h:heals)total+=h.remaining()*h.perTick();return total;}
    public static long boostRemaining(ServerPlayer p) {var boost=BOOST.get(p.getUUID());return boost==null?0:Math.max(0,boost.end()-p.level().getGameTime());}
    private static final UUID SPEED=UUID.fromString("e63b9b9f-7490-4c48-aeeb-fc89f52f1bce"),ATTACK=UUID.fromString("4057aaec-a6fa-4694-b849-a5f16f9a065d");
    public static void track(DeployableEntity entity) {
        if(!DeployableLedger.get(entity.level().getServer()).contains(entity.getUUID())) {entity.discard();return;}
        PLACED.put(entity.getUUID(),entity);
    }
    /** 74 Hermes' Boots dash {@code offset} degrees from the view, behind the same gates as {@link #use}. */
    static void dash(ServerPlayer p,ItemStack stack,int offset) {
        if(p.getPersistentData().hasUUID("VoidAnchorTether")||SurvivalGadgets.jetting(p))return;
        if(!p.isAlive()||p.isSpectator()||LobbyManager.respawning(p.getUUID())||!SecondaryRuntime.ready(p,stack))return;
        BotLearning.observedAction(p,"secondary");
        HermesBoots.dash(p,stack,offset);
    }
    public static void use(ServerPlayer p,ItemStack stack,String kind) {
        if(p.getPersistentData().hasUUID("VoidAnchorTether")&&(kind.equals("air_assault")||kind.equals("jetpack")||kind.equals("hermes_boots")))return;
        if(SurvivalGadgets.jetting(p))return;
        if((kind.equals("landmine")||kind.equals("molotov")||kind.equals("arrow_grenade")||kind.equals("orbital_strike")||kind.equals("perimeter_barrage")||kind.equals("bear_trap")||kind.equals("turret"))&&SafeZones.contains(p))return;
        if(!p.isAlive()||p.isSpectator()||LobbyManager.respawning(p.getUUID())||!SecondaryRuntime.ready(p,stack))return;
        BotLearning.observedAction(p,"secondary");
        if(kind.equals("void_anchor")) {
            if(SafeZones.contains(p))return;
            var spear=GadgetItems.VOID_ANCHOR_ENTITY.get().create(p.serverLevel());if(spear==null)return;
            spear.launch(p);if(!p.serverLevel().addFreshEntity(spear))return;
            SecondaryRuntime.commit(p,stack);
            p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.TRIDENT_THROW,net.minecraft.sounds.SoundSource.PLAYERS,1,.7f);return;
        }
        if(kind.equals("air_assault")) {AirAssault.start(p,stack);return;}
        // Hermes' Boots no longer dash on the use key: a double-tapped W/A/S/D does (HermesBoots.request).
        if(kind.equals("hermes_boots")||kind.equals("body_armor"))return;
        if(kind.equals("jetpack")) {
            // Prop hunt seekers fly only while hunting, never from the waiting room.
            var hunt=MatchManager.propHunt();
            if(hunt!=null&&hunt.participant(p.getUUID())&&(!hunt.hunting()||hunt.frozen(p.getUUID())||hunt.hider(p.getUUID())))return;
            SurvivalGadgets.startJet(p,stack);return;
        }
        if(kind.equals("supply_kit")){
            var match=MatchManager.baseDefense();
            if(match!=null&&match.participant(p))try{match.facilities().place(p,BaseDefenseFacility.Kind.SUPPLY);}catch(IllegalArgumentException e){p.displayClientMessage(Component.literal(e.getMessage()),true);}
            return;
        }
        if(kind.equals("defense_block")){var supplies=BaseDefenseSupplies.of(p);if(supplies!=null)try{supplies.placeBlock(p,stack);}catch(IllegalArgumentException e){p.displayClientMessage(Component.literal(e.getMessage()),true);}return;}
        if(CombatGadgets.use(p,stack,kind))return;
        if(GadgetItem.placement(kind)) {
            PREVIEW.put(p.getUUID(),new Preview(kind,p.getInventory().selected));GungangNetwork.send(p,new GungangNetwork.Gadget(kind,p));return;
        }
        if(kind.equals("molotov")||kind.equals("arrow_grenade")) {
            net.minecraft.world.entity.projectile.ThrowableItemProjectile projectile=kind.equals("arrow_grenade")?GadgetItems.ARROW_GRENADE_PROJECTILE.get().create(p.serverLevel()):GadgetItems.MOLOTOV_PROJECTILE.get().create(p.serverLevel());if(projectile==null)return;
            projectile.setOwner(p);projectile.setPos(p.getX(),p.getEyeY()-.1,p.getZ());
            projectile.shootFromRotation(p,p.getXRot(),p.getYRot(),-10,kind.equals("arrow_grenade")?(float)ExtraGadgetConfig.arrowGrenade.throwSpeed():1.1f,1);
            if(!p.serverLevel().addFreshEntity(projectile))return;
            p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.SPLASH_POTION_THROW,net.minecraft.sounds.SoundSource.PLAYERS,.7f,1);
        } else if(kind.equals("recovery_potion")) {
            Neurotoxin.cure(p);
            var c=GadgetConfig.recovery;int ticks=Math.max(1,(int)Math.round(c.durationSeconds()*20));
            HEALING.computeIfAbsent(p.getUUID(),id->new ArrayList<>()).add(new Healing(ticks,(float)c.heal()/ticks,0));
        } else if(kind.equals("adrenaline")) {
            var c=GadgetConfig.adrenaline;float cost=(float)(p.getMaxHealth()*c.healthCostPercent()/100);
            if(p.getHealth()<=cost) {p.displayClientMessage(Component.literal("전투자극제를 사용할 체력이 부족합니다."),true);return;}
            p.setHealth(p.getHealth()-cost);
            modifier(p,Attributes.MOVEMENT_SPEED,SPEED,c.movementBonusPercent()/100);
            modifier(p,Attributes.ATTACK_SPEED,ATTACK,c.attackBonusPercent()/100);
            BOOST.put(p.getUUID(),new Boost(p.level().getGameTime()+Math.max(1,(int)Math.round(c.durationSeconds()*20))));
            HealCue.stim(p);
        } else return;
        SecondaryRuntime.commit(p,stack);
    }
    private static void modifier(Player p,Attribute type,UUID id,double amount) {
        var attr=p.getAttribute(type);attr.removeModifier(id);attr.addTransientModifier(new AttributeModifier(id,"GunGang adrenaline",amount,AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
    public static BlockPos target(Player p,double range) {
        var hit=p.pick(range,0,false);
        if(!(hit instanceof BlockHitResult block)||hit.getType()!=HitResult.Type.BLOCK)return null;
        // At shallow aim angles a half slab is hit on its short side before the ray reaches its top.
        // Resolve those hits to the same top surface instead of suppressing the placement preview entirely.
        if(block.getDirection()!=Direction.UP&&!(block.getDirection().getAxis().isHorizontal()
                &&p.level().getBlockState(block.getBlockPos()).getBlock() instanceof net.minecraft.world.level.block.SlabBlock))return null;
        return block.getBlockPos().above();
    }
    public static AABB bounds(BlockPos pos,boolean wall,boolean east) {
        double x=pos.getX()+.5,z=pos.getZ()+.5,y=pos.getY();
        return wall?new AABB(x-(east?.18:1.5),y,z-(east?1.5:.18),x+(east?.18:1.5),y+3,z+(east?1.5:.18)):new AABB(x-.35,y,z-.35,x+.35,y+.15,z+.35);
    }
    public static AABB bounds(net.minecraft.world.level.Level level,BlockPos pos,boolean wall,boolean east) {
        return bounds(pos,wall,east).move(0,PlacementSurface.height(level,pos)-pos.getY(),0);
    }
    public static boolean valid(Player p,BlockPos pos,boolean wall,boolean east) {
        if(!p.isAlive()||p.isSpectator())return false;
        if(!wall&&(SafeZones.contains(p)||pos!=null&&SafeZones.contains(p.level(),pos.getX()+.5,pos.getY(),pos.getZ()+.5)))return false;
        if(pos==null||!p.level().getWorldBorder().isWithinBounds(pos)||pos.getY()<p.level().getMinBuildHeight()||pos.getY()+(wall?3:1)>p.level().getMaxBuildHeight())return false;
        AABB area=bounds(p.level(),pos,wall,east);
        if(!p.level().noCollision(area)||!p.level().getEntities(p,area,e->!e.isSpectator()).isEmpty()||area.intersects(p.getBoundingBox()))return false;
        int width=wall?1:0;
        for(int offset=-width;offset<=width;offset++) {
            var support=pos.offset(east?0:offset,-1,east?offset:0);
            if(!PlacementSurface.supports(p.level(),support.above(),area.minY))return false;
            // Deployables are entities, not block edits: arena adventure mode must allow them.
        }
        return true;
    }
    public static void action(ServerPlayer p,String action) {
        if(SurvivalGadgets.jetting(p)) {cancel(p);return;}
        var preview=PREVIEW.get(p.getUUID());
        String kind=preview==null?null:preview.kind();
        if(action.equals("cancelplace")) {cancel(p);return;}
        if(kind==null||!validPreview(p,preview)) {cancel(p);return;}
        ItemStack stack=p.getMainHandItem().getItem() instanceof GadgetItem item&&item.kind.equals(kind)?p.getMainHandItem():p.getOffhandItem();
        if(!(stack.getItem() instanceof GadgetItem item)||!item.kind.equals(kind)||!SecondaryRuntime.ready(p,stack)) {cancel(p);return;}
        boolean wall=kind.equals("barrier"),east=p.getDirection().getAxis()==Direction.Axis.X;
        if(kind.equals("turret")) {
            var pos=Turrets.target(p,Turrets.config.placementRange());
            if(!Turrets.valid(p,pos)){p.displayClientMessage(Component.literal("터렛은 블록·반블록 윗면에 설치할 수 있습니다. 위쪽 2×2×2 공간의 블록·물·다른 개체와 안전지대 여부를 확인하세요."),true);return;}
            if(BaseDefenseSupplies.of(p)!=null?BaseDefenseSupplies.placed(p,"turret")>=4:Turrets.owned(p.getUUID())!=null){p.displayClientMessage(Component.literal(BaseDefenseSupplies.of(p)!=null?"팀 전체 터렛은 최대 4개까지 설치할 수 있습니다.":"터렛은 최대 1개만 설치할 수 있습니다."),true);return;}
            var turret=GadgetItems.TURRET_ENTITY.get().create(p.serverLevel());if(turret==null)return;
            turret.setPos(pos.getX()+1,PlacementSurface.height(p.level(),pos),pos.getZ()+1);turret.setYRot(p.getYRot());turret.setup(p);
            if(!Turrets.claim(turret)){turret.discard();return;}
            if(p.serverLevel().addFreshEntity(turret)){turret.deployment(stack);if(BaseDefenseSupplies.of(p)!=null)SecondaryRuntime.commit(p,stack);cancel(p);}
            else turret.discard();
            return;
        }
        if(kind.equals("command_flag")) {
            var pos=target(p,ExtraGadgetConfig.commandFlag.placementRange());
            if(CommandFlags.hasFlag(p)){p.displayClientMessage(Component.literal("지휘 깃발이 1개만 존재할 수 있습니다."),true);return;}
            if(CommandFlags.spawnBlocked(p,pos)){p.displayClientMessage(Component.literal("스폰 지점에는 설치할 수 없습니다."),true);return;}
            if(!CommandFlags.valid(p,pos))return;
            var flag=GadgetItems.COMMAND_FLAG_ENTITY.get().create(p.serverLevel());if(flag==null)return;
            flag.setPos(pos.getX()+.5,PlacementSurface.height(p.level(),pos),pos.getZ()+.5);flag.setup(p);
            if(p.serverLevel().addFreshEntity(flag)){CommandFlags.track(flag);SecondaryRuntime.commit(p,stack);cancel(p);}
            return;
        }
        if(kind.equals("orbital_strike")) {
            var pos=target(p,ExtraGadgetConfig.orbital.range());
            if(!valid(p,pos,false,false)) {p.displayClientMessage(Component.literal("이 위치에는 폭격을 지정할 수 없습니다."),true);return;}
            var strike=GadgetItems.ORDNANCE.get().create(p.serverLevel());if(strike==null)return;
            strike.setPos(pos.getX()+.5,PlacementSurface.height(p.level(),pos),pos.getZ()+.5);strike.setup(p,true);
            if(p.serverLevel().addFreshEntity(strike)) {
                p.serverLevel().playSound(null,pos,net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE,net.minecraft.sounds.SoundSource.PLAYERS,3,1.2f);
                SecondaryRuntime.commit(p,stack);cancel(p);
            }
            return;
        }
        if(kind.equals("perimeter_barrage")) {
            var pos=target(p,ExtraGadgetConfig.barrage.range());
            if(!valid(p,pos,false,false)) {p.displayClientMessage(Component.literal("이 위치에는 포격을 지정할 수 없습니다."),true);return;}
            var barrage=GadgetItems.BARRAGE.get().create(p.serverLevel());if(barrage==null)return;
            barrage.setPos(pos.getX()+.5,PlacementSurface.height(p.level(),pos),pos.getZ()+.5);barrage.setup(p);
            if(p.serverLevel().addFreshEntity(barrage)) {
                p.serverLevel().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(),net.minecraft.sounds.SoundSource.PLAYERS,1.5f,.7f);
                SecondaryRuntime.commit(p,stack);cancel(p);
            }
            return;
        }
        if(kind.equals("bear_trap")) {
            var pos=target(p,GadgetConfig.bearTrap.range());
            if(!valid(p,pos,false,false)) {p.displayClientMessage(Component.literal("이 위치에는 설치할 수 없습니다."),true);return;}
            if(BearTraps.count(p.getUUID())>=GadgetConfig.bearTrap.maxPlaced()) {p.displayClientMessage(Component.literal("설치 가능한 베어트랩 개수를 초과했습니다."),true);return;}
            var trap=GadgetItems.BEAR_TRAP_ENTITY.get().create(p.serverLevel());if(trap==null)return;
            trap.setPos(pos.getX()+.5,PlacementSurface.height(p.level(),pos),pos.getZ()+.5);trap.setYRot(p.getDirection().toYRot());trap.setup(p);
            BearTraps.placed(trap);
            if(p.serverLevel().addFreshEntity(trap)) {
                p.serverLevel().playSound(null,pos,net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,net.minecraft.sounds.SoundSource.PLAYERS,.9f,.7f);
                SecondaryRuntime.commit(p,stack);cancel(p);
            } else trap.discard();
            return;
        }
        var pos=target(p,wall?GadgetConfig.barrier.range():GadgetConfig.mine.range());
        if(!valid(p,pos,wall,east)) {p.displayClientMessage(Component.literal("이 위치에는 설치할 수 없습니다."),true);return;}
        PLACED.values().removeIf(DeployableEntity::isRemoved);
        long count=BaseDefenseSupplies.of(p)!=null?BaseDefenseSupplies.placed(p,wall?"barrier":"landmine"):DeployableLedger.get(p.server).count(p.getUUID(),wall);
        if(count>=(BaseDefenseSupplies.of(p)!=null?(wall?32:24):(wall?GadgetConfig.barrier.maxPlaced():GadgetConfig.mine.maxPlaced()))) {p.displayClientMessage(Component.literal(wall?"설치 가능한 방벽 개수를 초과했습니다.":"설치 가능한 지뢰 개수를 초과했습니다."),true);return;}
        var entity=GadgetItems.DEPLOYABLE.get().create(p.serverLevel());if(entity==null)return;
        entity.setPos(pos.getX()+.5,PlacementSurface.height(p.level(),pos),pos.getZ()+.5);entity.setup(p,wall,east);
        if(p.serverLevel().addFreshEntity(entity)) {track(entity);SecondaryRuntime.commit(p,stack);cancel(p);}else entity.discard();
    }
    public static DeployableEntity aimedMine(Player p) {
        Vec3 eye=p.getEyePosition(),end=eye.add(p.getLookAngle().scale(5));
        return p.level().getEntitiesOfClass(DeployableEntity.class,p.getBoundingBox().inflate(5),e->!e.wall()&&p.getUUID().equals(e.owner())&&e.getBoundingBox().inflate(.2).clip(eye,end).isPresent()).stream()
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
    }
    private static void cancel(ServerPlayer p) {PREVIEW.remove(p.getUUID());GungangNetwork.send(p,new GungangNetwork.Gadget(""));}
    private static boolean validPreview(ServerPlayer p,Preview preview) {
        return p.isAlive()&&!p.isSpectator()&&p.getInventory().selected==preview.slot()
                &&(CombatGadgets.is(p.getMainHandItem(),preview.kind())||CombatGadgets.is(p.getOffhandItem(),preview.kind()));
    }
    public static boolean placing(Player player) {
        if(!(player instanceof ServerPlayer p))return false;
        var preview=PREVIEW.get(p.getUUID());return preview!=null&&validPreview(p,preview);
    }
    public static void clear(ServerPlayer p) {
        SurvivalGadgets.clear(p);
        cancel(p);if(HEALING.remove(p.getUUID())!=null)HealCue.interrupted(p);BOOST.remove(p.getUUID());
        CombatGadgets.clear(p);
        clearDeployables(p);
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED);p.getAttribute(Attributes.ATTACK_SPEED).removeModifier(ATTACK);
    }
    public static void clearDeployables(ServerPlayer p) {
        if(BaseDefenseSupplies.of(p)!=null)return;
        AirAssault.clear(p);
        cancel(p);BearTraps.clear(p);clearOwned(p.server,p.getUUID());
    }
    /** Mines and barriers of one owner, player or bot. */
    static void clearOwned(net.minecraft.server.MinecraftServer server,UUID owner) {
        CommandFlags.clear(owner);
        Turrets.clear(server,owner);Voltaic.clearOwned(server,owner);
        DeployableLedger.get(server).clear(owner);
        for(var level:server.getAllLevels()) {
            var owned=new ArrayList<DeployableEntity>();
            for(var entity:level.getAllEntities())if(entity instanceof DeployableEntity placed&&owner.equals(placed.owner()))owned.add(placed);
            owned.forEach(DeployableEntity::discard);
        }
        PLACED.values().removeIf(e->{if(owner.equals(e.owner())) {e.discard();return true;}return false;});
    }
    public static void changingSecondary(ServerPlayer p,Loadouts.Weapon weapon) {
        for(int i=0;i<p.getInventory().getContainerSize();i++) {
            var stack=p.getInventory().getItem(i);
            if(SecondaryRuntime.secondary(stack)&&!weapon.id().equals(stack.getTag().getString("GunGangSecondaryId"))) {secondarySwitched(p);return;}
        }
    }
    /**
     * Another secondary replaces the current one: what it placed (turrets, mines, barriers, flags, traps) stays out;
     * only a placement still being previewed is dropped. Death and the end of the game still clear everything.
     */
    public static void secondarySwitched(ServerPlayer p){cancel(p);}
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p))return;
        var preview=PREVIEW.get(p.getUUID());if(preview!=null&&!validPreview(p,preview))cancel(p);
        if(!p.isAlive()||p.isSpectator()) {if(HEALING.remove(p.getUUID())!=null)HealCue.interrupted(p);if(PREVIEW.containsKey(p.getUUID()))cancel(p);}
        if(preview!=null&&preview.kind().equals("command_flag")&&validPreview(p,preview)&&p.tickCount%20==0)GungangNetwork.send(p,new GungangNetwork.Gadget("command_flag",p));
        var heals=HEALING.get(p.getUUID());
        if(heals!=null) {var next=new ArrayList<Healing>();for(var h:heals) {HealCue.potion(p,h.elapsed(),h.remaining());float before=p.getHealth();p.heal(h.perTick());MatchManager.heal(p.getUUID(),p,p.getHealth()-before,false);if(h.remaining()>1)next.add(new Healing(h.remaining()-1,h.perTick(),h.elapsed()+1));}if(next.isEmpty())HEALING.remove(p.getUUID());else HEALING.put(p.getUUID(),next);}
        var boost=BOOST.get(p.getUUID());
        if(boost!=null&&p.isAlive()&&!p.isSpectator())GadgetAura.stim(p,p.level().getGameTime());
        if(boost!=null&&(p.level().getGameTime()>=boost.end()||!p.isAlive()||p.isSpectator())) {BOOST.remove(p.getUUID());p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SPEED);p.getAttribute(Attributes.ATTACK_SPEED).removeModifier(ATTACK);}
    }
    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {if(event.getEntity() instanceof ServerPlayer p)clear(p);}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e) {PREVIEW.clear();HEALING.clear();BOOST.clear();PLACED.clear();}
    private GadgetManager() { }
}
