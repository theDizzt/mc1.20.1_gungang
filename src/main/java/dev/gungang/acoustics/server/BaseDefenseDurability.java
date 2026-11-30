package dev.gungang.acoustics.server;

import dev.gungang.acoustics.GungangAcoustics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Match-owned attack charges; vanilla item damage must never destroy a purchased weapon. */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID)
public final class BaseDefenseDurability {
    public static final String MAX="GunGangDefenseDurabilityMax",LEFT="GunGangDefenseDurability",CHARGE="GunGangDefenseRechargeable";
    private static final String LAST="GunGangDefenseAttackTick",FACTOR="GunGangDefenseAttackFactor";
    public static boolean managed(ItemStack stack){return stack!=null&&stack.hasTag()&&stack.getTag().getInt(MAX)>0;}
    public static int maximum(ItemStack stack){return managed(stack)?stack.getTag().getInt(MAX):0;}
    public static int remaining(ItemStack stack){return managed(stack)?Math.max(0,Math.min(maximum(stack),stack.getTag().getInt(LEFT))):0;}
    public static boolean rechargeable(ItemStack stack){return managed(stack)&&stack.getTag().getBoolean(CHARGE);}
    public static boolean blocked(ItemStack stack){return rechargeable(stack)&&remaining(stack)==0;}
    static void initialize(ItemStack stack,String id,BaseDefenseConfig config){
        int max=config.weaponDurability.getOrDefault(id,0);if(max<=0)return;
        var tag=stack.getOrCreateTag();tag.putInt(MAX,max);tag.putInt(LEFT,max);
        tag.putBoolean(CHARGE,config.rechargeableWeapons.contains(id));tag.putBoolean("Unbreakable",true);tag.putInt("Damage",0);
        // TaCZ supplies the attack animation/projectile; our charges replace its magazine and reserve.
        if(tag.contains("GunId")){tag.putInt("GunCurrentAmmoCount",9999);tag.putInt("DummyAmmo",9999);tag.putBoolean("HasBulletInBarrel",true);}
    }
    public static void attack(LivingEntity owner,ItemStack stack){
        if(owner==null||owner.level().isClientSide||!managed(stack))return;
        var match=MatchManager.baseDefense();if(match==null||!match.member(owner))return;
        var tag=stack.getTag();int left=remaining(stack);
        tag.putLong(LAST,owner.level().getGameTime());tag.putFloat(FACTOR,left>0?1:.4f);
        tag.putInt(LEFT,Math.max(0,left-1));
        if(owner instanceof net.minecraft.server.level.ServerPlayer p)p.inventoryMenu.broadcastChanges();
    }
    /** Capture the attack's multiplier before spending its last charge, including all targets of a swing. */
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        if(!(event.getSource().getEntity() instanceof LivingEntity owner)||event.getSource().getDirectEntity()!=owner)return;
        var stack=owner.getMainHandItem();if(!managed(stack)||rechargeable(stack))return;
        var match=MatchManager.baseDefense();if(match==null||!match.member(owner))return;
        var tag=stack.getTag();float factor=tag.contains(LAST)&&tag.getLong(LAST)==owner.level().getGameTime()?tag.getFloat(FACTOR):remaining(stack)>0?1:.4f;
        event.setAmount(event.getAmount()*factor);
    }
    @SuppressWarnings("unchecked") public static void registerTacz(){
        try{
            for(String name:new String[]{"GunShootEvent","GunFireEvent"}){
                var type=(Class<Event>)Class.forName("com.tacz.guns.api.event.common."+name);
                var item=type.getMethod("getGunItemStack");var shooter=type.getMethod("getShooter");
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,type,event->{
                    try{
                        var stack=(ItemStack)item.invoke(event);var owner=(LivingEntity)shooter.invoke(event);
                        if(!managed(stack))return;
                        if(owner.level().isClientSide){if(name.equals("GunShootEvent")&&blocked(stack))event.setCanceled(true);return;}
                        if(blocked(stack)){event.setCanceled(true);return;}
                        if(name.equals("GunFireEvent")&&!TwinBlades.is(stack))attack(owner,stack);
                    }catch(ReflectiveOperationException e){throw new IllegalStateException("Defense durability hook",e);}
                });
            }
        }catch(ClassNotFoundException absent){/* TaCZ is optional. */}
        catch(ReflectiveOperationException e){throw new IllegalStateException("TaCZ durability hook unavailable",e);}
    }
    private BaseDefenseDurability(){}
}
