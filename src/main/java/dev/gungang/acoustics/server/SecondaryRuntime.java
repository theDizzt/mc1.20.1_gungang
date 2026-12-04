package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class SecondaryRuntime {
    private static final Map<UUID,Map<String,Long>> DEADLINES=new HashMap<>();
    private static final Map<ItemCooldowns,java.lang.ref.WeakReference<Player>> OWNERS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Scope> CURRENT=new ThreadLocal<>();
    private static final class Scope { final ItemStack stack; boolean consumed; Scope(ItemStack stack) { this.stack=stack; } }
    public static boolean secondary(ItemStack stack) {
        if(stack.getTag()==null)return false;
        var tag=stack.getTag();
        return (tag.contains("GunGangIssued",3)&&tag.getInt("GunGangIssued")==40)||(tag.contains("GunGangFreeSlot",3)&&tag.getInt("GunGangFreeSlot")==40);
    }
    public static void configure(Player player,ItemStack stack,Loadouts.Weapon weapon) {
        OWNERS.put(player.getCooldowns(),new java.lang.ref.WeakReference<>(player));
        var tag=stack.getOrCreateTag();tag.putString("GunGangSecondaryId",weapon.id());
        tag.putInt("GunGangCooldownTicks",(int)Math.ceil(weapon.cooldownSeconds()*20));
        if(CombatGadgets.is(stack,"arrow_grenade"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.arrowGrenade.cooldownSeconds()));
        if(CombatGadgets.is(stack,"turret"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(Turrets.config.cooldownSeconds()));
        if(CombatGadgets.is(stack,"molotov"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.molotov.cooldownSeconds()));
        if(HandAxeItem.is(stack)) {
            tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.handAxe.cooldownSeconds()));
            HandAxeItem.configurePreview(stack);
        }
        if(CombatGadgets.is(stack,"life_support_mk2"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.lifeMk2.cooldownSeconds()));
        if(CombatGadgets.is(stack,"life_support"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.life.cooldownSeconds()));
        if(CombatGadgets.is(stack,"jetpack")) {
            tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.jet.cooldownSeconds()));
            tag.putBoolean("GunGangJetpackVerticalFlight",weapon.jetpackVerticalFlight()||ExtraGadgetConfig.jet.verticalFlight());
        }
        if(CombatGadgets.is(stack,"hermes_boots")) {
            tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.hermes.chargeSeconds()));
            tag.putInt(CHARGES,ExtraGadgetConfig.hermes.maxCharges());
        }else tag.remove(CHARGES);
        // 73 경계 감시 포격 shares the orbital strike's rules: its item setting's cooldown, and a full wait on first equip.
        boolean barrage=CombatGadgets.is(stack,"perimeter_barrage");
        if(CombatGadgets.is(stack,"orbital_strike")||barrage) {
            double cooldown=barrage?ExtraGadgetConfig.barrage.cooldownSeconds():ExtraGadgetConfig.orbital.cooldownSeconds();
            tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(cooldown));
            // The first equip waits a full cooldown, except in 랜덤 무기, where weapons change every few minutes and
            // that wait would use up most of the turn. A cooldown from actually firing it still carries over.
            if(!player.level().isClientSide&&!LobbyManager.randomWeaponMatch())DEADLINES.computeIfAbsent(player.getUUID(),id->new HashMap<>())
                    .computeIfAbsent(weapon.id(),id->player.level().getGameTime()+ExtraGadgetConfig.ticks(cooldown));
        }
        tag.putLong("GunGangCooldownEnd",DEADLINES.getOrDefault(player.getUUID(),Map.of()).getOrDefault(weapon.id(),0L));
        if(CombatGadgets.is(stack,"command_flag"))tag.putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(ExtraGadgetConfig.commandFlag.cooldownSeconds()));
        CombatGadgets.configure(player,stack);
        var supplies=BaseDefenseSupplies.of(player);if(supplies!=null)supplies.configure(player,stack,weapon.id());
    }
    /**
     * Stored uses of a charged secondary (74 Hermes' Boots). Its {@code GunGangCooldownEnd} is then the time every
     * charge is back: one use is ready while that lies at most (charges - 1) intervals ahead, and each use pushes it
     * one interval further, so spent charges refill one after another.
     */
    public static final String CHARGES="GunGangCharges";
    public static int maxCharges(ItemStack stack){return secondary(stack)?Math.max(1,stack.getTag().getInt(CHARGES)):1;}
    /** Ticks until every charge is back (the plain cooldown for single-use secondaries). */
    public static long refill(Player player,ItemStack stack) {
        return secondary(stack)&&stack.getTag().getInt("GunGangCooldownTicks")>0?Math.max(0,stack.getTag().getLong("GunGangCooldownEnd")-player.level().getGameTime()):0;
    }
    /** Charges ready now, and how far (0..1) the next one has refilled; {@code partial} smooths the HUD. */
    public static int charges(Player player,ItemStack stack) {
        int max=maxCharges(stack),interval=Math.max(1,secondary(stack)?stack.getTag().getInt("GunGangCooldownTicks"):1);
        return (int)Math.max(0,max-(refill(player,stack)+interval-1)/interval);
    }
    public static float nextCharge(Player player,ItemStack stack,float partial) {
        int interval=Math.max(1,secondary(stack)?stack.getTag().getInt("GunGangCooldownTicks"):1);
        float left=refill(player,stack)-partial;if(left<=0)return 1;
        return 1-(left%interval==0?interval:left%interval)/interval;
    }
    public static long remaining(Player player,ItemStack stack) {
        long refill=refill(player,stack);
        if(refill==0||maxCharges(stack)<=1)return refill;
        return Math.max(0,refill-(long)(maxCharges(stack)-1)*stack.getTag().getInt("GunGangCooldownTicks"));
    }
    /** The 38 magic book locks every secondary while it is carried. */
    public static boolean ready(Player player,ItemStack stack) { return BaseDefenseSupplies.ready(player,stack)&&!FreeForAllMatch.blocked(player)&&!MagicBookItem.carried(player)&&!ToeItem.blocksSecondary(player,stack)&&remaining(player,stack)==0; }
    public static void commit(Player player,ItemStack stack) {
        if(!secondary(stack)||player.level().isClientSide)return;
        BotLearning.event(player,"secondary_cooldown_commit:"+BotLearning.weapon(stack));
        var tag=stack.getOrCreateTag();long now=player.level().getGameTime();
        long end=(maxCharges(stack)>1?Math.max(now,tag.getLong("GunGangCooldownEnd")):now)+tag.getInt("GunGangCooldownTicks");
        tag.putLong("GunGangCooldownEnd",end);
        DEADLINES.computeIfAbsent(player.getUUID(),id->new HashMap<>()).put(tag.getString("GunGangSecondaryId"),end);
        BaseDefenseSupplies.consumed(player,stack,end);
        player.inventoryMenu.broadcastChanges();
    }
    static void turretDestroyed(Player player,ItemStack deployed) {
        if(!secondary(deployed)||BaseDefenseSupplies.of(player)!=null)return;
        deployed.getOrCreateTag().putInt("GunGangCooldownTicks",ExtraGadgetConfig.ticks(Turrets.config.cooldownSeconds()));
        commit(player,deployed);
        var tag=deployed.getTag();
        for(int i=0;i<player.getInventory().getContainerSize();i++) {
            var stack=player.getInventory().getItem(i);
            if(secondary(stack)&&tag.getString("GunGangSecondaryId").equals(stack.getTag().getString("GunGangSecondaryId"))) {
                stack.getTag().putInt("GunGangCooldownTicks",tag.getInt("GunGangCooldownTicks"));
                stack.getTag().putLong("GunGangCooldownEnd",tag.getLong("GunGangCooldownEnd"));
            }
        }
        player.inventoryMenu.broadcastChanges();
    }
    public static <T> T use(ItemStack stack,LivingEntity entity,Supplier<T> action,T blocked) {
        if(FreeForAllMatch.blocked(entity))return blocked;
        if(SurvivalGadgets.jetting(entity))return blocked;
        if(entity instanceof Player p&&CombatGadgets.holdingShield(p)&&!CombatGadgets.is(stack,"shield"))return blocked;
        if(SafeZones.contains(entity)&&SafeZones.offensive(stack))return blocked;
        if(!(entity instanceof Player player)||!secondary(stack))return action.get();
        if(!ready(player,stack)&&!(stack.getItem() instanceof GadgetItem))return blocked;
        BotLearning.observedAction(player,"secondary");
        Scope before=CURRENT.get(),scope=new Scope(stack);CURRENT.set(scope);
        try { return action.get(); }
        finally { CURRENT.set(before); if(before==null)CURRENT.remove(); if(scope.consumed)commit(player,stack); }
    }
    public static boolean preventDecrease(ItemStack stack,int next) {
        Scope scope=CURRENT.get();
        if(scope!=null&&scope.stack==stack&&next<stack.getCount()) { scope.consumed=true;return true; }
        return false;
    }
    /** Set while the HUD's weapon slots draw item decorations: they show a clock wipe instead of vanilla's cooldown bar. */
    public static boolean hideCooldownOverlay;
    public static boolean overriding() { return CURRENT.get()!=null; }
    public static void requestedCooldown() { var scope=CURRENT.get();if(scope!=null)scope.consumed=true; }
    @SuppressWarnings("unchecked")
    public static void registerTacz() {
        PropAwn.registerReload();
        AcidSprayer.registerReload();
        Voltaic.registerShootHook();
        for(String name:List.of("GunFireEvent","GunMeleeEvent"))try {
            Class<net.minecraftforge.eventbus.api.Event> type=(Class<net.minecraftforge.eventbus.api.Event>)Class.forName("com.tacz.guns.api.event.common."+name);
            var shooter=type.getMethod("getShooter");var item=type.getMethod("getGunItemStack");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,false,type,event->{
                try {
                    if(shooter.invoke(event) instanceof Player player&&(FreeForAllMatch.blocked(player)||CombatGadgets.holdingShield(player)||SurvivalGadgets.jetting(player)||GadgetManager.placing(player)||TwinBlades.guarding(player))) {if(event.isCancelable())event.setCanceled(true);return;}
                    if(shooter.invoke(event) instanceof Player player&&item.invoke(event) instanceof ItemStack stack&&secondary(stack)&&MagicBookItem.carried(player)) {if(event.isCancelable())event.setCanceled(true);return;}
                    if(shooter.invoke(event) instanceof Player player&&item.invoke(event) instanceof ItemStack stack&&secondary(stack)) {
                        if(PropAwn.is(stack)){
                            var match=MatchManager.propHunt();
                            if(name.equals("GunMeleeEvent")||!ready(player,stack)||player instanceof net.minecraft.server.level.ServerPlayer&&(match==null||!match.hunting()||!match.participant(player.getUUID())||match.hider(player.getUUID())||match.frozen(player.getUUID()))){if(event.isCancelable())event.setCanceled(true);}
                            else PropAwn.fired(player,stack);
                            return;
                        }
                        if(!ready(player,stack)) {if(event.isCancelable())event.setCanceled(true);}
                        else commit(player,stack);
                    }
                }catch(ReflectiveOperationException failure) {com.mojang.logging.LogUtils.getLogger().error("GunGang TaCZ cooldown hook failed",failure);}
            });
        }catch(ClassNotFoundException absent) { /* TaCZ is optional. */ }
        catch(ReflectiveOperationException incompatible) {com.mojang.logging.LogUtils.getLogger().warn("GunGang TaCZ cooldown event unavailable",incompatible);}
    }
    public static Float cooldown(ItemCooldowns cooldowns,Item item,float partial) {
        if(overriding()||hideCooldownOverlay) return 0f;
        var ref=OWNERS.get(cooldowns);Player p=ref==null?null:ref.get();if(p==null)return null;
        ItemStack stack=p.getOffhandItem();
        if(!stack.is(item)||!secondary(stack)) {
            stack=ItemStack.EMPTY;
            for(int i=0;i<p.getInventory().getContainerSize();i++) {
                var candidate=p.getInventory().getItem(i);
                if(candidate.is(item)&&secondary(candidate)) {stack=candidate;break;}
            }
        }
        if(stack.isEmpty())return null;
        if(item instanceof GadgetItem gadget&&gadget.kind.equals("landmine")&&GadgetManager.aimedMine(p)!=null)return 0f;
        if(item instanceof GadgetItem gadget&&gadget.kind.equals("bear_trap")&&BearTraps.recallable(p))return 0f;
        int total=stack.getTag().getInt("GunGangCooldownTicks");
        return total==0?0f:Math.max(0,Math.min(1,(remaining(p,stack)-partial)/total));
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if(e.phase==TickEvent.Phase.START)OWNERS.put(e.player.getCooldowns(),new java.lang.ref.WeakReference<>(e.player));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { DEADLINES.remove(e.getEntity().getUUID());OWNERS.remove(e.getEntity().getCooldowns()); }
    public static void clear(Player p) { DEADLINES.remove(p.getUUID()); }
    /** /gungang cooldown reset: secondary/gadget deadlines, the item tags the HUD reads, and vanilla item cooldowns. */
    public static void resetCooldowns(net.minecraft.server.level.ServerPlayer p) {
        DEADLINES.remove(p.getUUID());CombatGadgets.resetScan(p);
        var inventory=p.getInventory();
        for(int i=0;i<inventory.getContainerSize();i++) {
            var stack=inventory.getItem(i);if(stack.isEmpty())continue;
            p.getCooldowns().removeCooldown(stack.getItem());
            if(stack.getTag()!=null&&stack.getTag().contains("GunGangCooldownEnd"))stack.getTag().putLong("GunGangCooldownEnd",0);
        }
        p.inventoryMenu.broadcastChanges();
    }
    private SecondaryRuntime() { }
}
