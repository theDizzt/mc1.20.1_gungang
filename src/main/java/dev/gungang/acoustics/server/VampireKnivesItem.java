package dev.gungang.acoustics.server;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Primary 38 vampire knives ({@link VampireKnives}). The magazine, reload and orb cooldown live in the stack's tag
 * (synced to the holder for the HUD and, as the held item, to everyone watching).
 * <p>A GeckoLib item: {@code geo/item/vampire_knives.geo.json} has the bones root → hand → fan, the knife fan mesh is
 * drawn at the fan bone ({@code dev.gungang.acoustics.client.VampireKnivesRenderer}) and
 * {@code animations/item/vampire_knives.animation.json} moves them: idle (loop), throw, orb and reload, played by the
 * "main" controller with a short blend between them. Every client triggers them itself from the stack's counters
 * ({@link #THROWS}, {@link #ORBS}, {@link #RELOAD_END}), so the thrower and everyone watching see the same motion and
 * the reload plays over the configured reload time. Each stack gets its own GeckoLib instance id on the server.
 */
public final class VampireKnivesItem extends Item implements GeoItem {
    public static final String AMMO="VampireAmmo",CAPACITY="VampireCapacity",RELOAD_END="VampireReloadEnd",RELOAD_TICKS="VampireReloadTicks",
            ORB_READY="VampireOrbReady",ORB_TOTAL="VampireOrbTotal",INTERVAL="VampireInterval",THROWS="VampireThrows",ORBS="VampireOrbs",ORB_COST="VampireOrbCost",GLOW="VampireGlow",GLOW2="VampireGlow2",FAN="VampireFan";
    /** Fan widths the holder picks from (fire select key, mouse wheel); {@link #FAN_DEFAULT} is the configured fanAngle. */
    public static final int FAN_LEVELS=5,FAN_DEFAULT=2;
    public static final String CONTROLLER="main";
    /** Length of the reload animation as authored (seconds); it is sped up or slowed to the configured reload time. */
    public static final double RELOAD_ANIMATION_SECONDS=1.5;
    private static final RawAnimation IDLE=RawAnimation.begin().thenLoop("idle");
    public static final RawAnimation THROW=RawAnimation.begin().thenPlay("throw"),ORB=RawAnimation.begin().thenPlay("orb"),RELOAD=RawAnimation.begin().thenPlay("reload");
    private final AnimatableInstanceCache cache=GeckoLibUtil.createInstanceCache(this);

    public VampireKnivesItem(){super(new Properties().stacksTo(1));}
    public static boolean is(ItemStack stack){return stack!=null&&stack.getItem() instanceof VampireKnivesItem;}
    /** Ammo, counter and cooldown updates must not lower and re-raise the held knives. */
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){return slotChanged||oldStack.getItem()!=newStack.getItem();}
    @Override public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState state,Level level,net.minecraft.core.BlockPos pos,Player player){return false;}
    @Override public boolean onEntitySwing(ItemStack stack,net.minecraft.world.entity.LivingEntity entity){return true;}

    private static ExtraGadgetConfig.VampireKnives config(){return ExtraGadgetConfig.vampireKnives;}
    public static int ammo(ItemStack stack){return stack.hasTag()&&stack.getTag().contains(AMMO)?Math.max(0,stack.getTag().getInt(AMMO)):capacity(stack);}
    public static int capacity(ItemStack stack){return stack.hasTag()&&stack.getTag().contains(CAPACITY)?Math.max(1,stack.getTag().getInt(CAPACITY)):ExtraGadgetConfig.VAMPIRE_KNIVES_DEFAULTS.magazine();}
    /** Game time the running reload ends (0: not reloading). */
    public static long reloadEnd(ItemStack stack){return stack.hasTag()?stack.getTag().getLong(RELOAD_END):0;}
    public static int reloadTicks(ItemStack stack){return stack.hasTag()?Math.max(1,stack.getTag().getInt(RELOAD_TICKS)):1;}
    public static long orbReady(ItemStack stack){return stack.hasTag()?stack.getTag().getLong(ORB_READY):0;}
    public static int orbTotal(ItemStack stack){return stack.hasTag()?Math.max(1,stack.getTag().getInt(ORB_TOTAL)):1;}
    /** Health one orb costs, as last synced (client: the orb is only predicted when it can be paid). */
    public static double orbCost(ItemStack stack){return stack.hasTag()&&stack.getTag().contains(ORB_COST)?stack.getTag().getDouble(ORB_COST):ExtraGadgetConfig.VAMPIRE_KNIVES_DEFAULTS.orbHealthCost();}
    /** Ticks between throws as last synced (client input pacing). */
    public static int throwTicks(ItemStack stack){return stack.hasTag()&&stack.getTag().contains(INTERVAL)?Math.max(1,stack.getTag().getInt(INTERVAL)):interval(ExtraGadgetConfig.VAMPIRE_KNIVES_DEFAULTS);}
    public static int throwsDone(ItemStack stack){return stack.hasTag()?stack.getTag().getInt(THROWS):0;}
    public static int orbsDone(ItemStack stack){return stack.hasTag()?stack.getTag().getInt(ORBS):0;}
    /** The blades' glow colours {first, second (-1: none)}: the holder's effect colours as last synced. */
    public static int[] glow(ItemStack stack){
        if(!stack.hasTag()||!stack.getTag().contains(GLOW))return EffectColors.server(null,VampireKnives.KNIFE_COLORS);
        return new int[]{stack.getTag().getInt(GLOW)&0xFFFFFF,stack.getTag().contains(GLOW2)?stack.getTag().getInt(GLOW2):-1};
    }
    /** The fan width picked, 0 (narrowest) to {@link #FAN_LEVELS}-1 (widest). */
    public static int fanLevel(ItemStack stack){
        return stack.hasTag()&&stack.getTag().contains(FAN)?Math.max(0,Math.min(FAN_LEVELS-1,stack.getTag().getInt(FAN))):FAN_DEFAULT;
    }
    /** Degrees between neighbouring knives at a fan level: narrowest, halfway, fanAngle, halfway, widest. */
    static double fanAngle(ExtraGadgetConfig.VampireKnives c,int level){
        double low=c.fanAngleNarrowest(),mid=c.fanAngle(),high=c.fanAngleWidest();
        return switch(level){case 0->low;case 1->(low+mid)/2;case 3->(mid+high)/2;case 4->high;default->mid;};
    }
    static int interval(ExtraGadgetConfig.VampireKnives c){return Math.max(1,(int)Math.round(c.attackIntervalSeconds()*20));}

    @Override public void inventoryTick(ItemStack stack,Level level,net.minecraft.world.entity.Entity entity,int slot,boolean selected){
        if(level.isClientSide||!(entity instanceof Player p))return;
        var c=config();var tag=stack.getOrCreateTag();
        // Each stack animates on its own (otherwise every holder would share one animation).
        if(level instanceof net.minecraft.server.level.ServerLevel server)GeoItem.getOrAssignId(stack,server);
        if(tag.getInt(CAPACITY)!=c.magazine())tag.putInt(CAPACITY,c.magazine());
        if(!tag.contains(AMMO)||tag.getInt(AMMO)>c.magazine())tag.putInt(AMMO,c.magazine());
        if(tag.getInt(INTERVAL)!=interval(c))tag.putInt(INTERVAL,interval(c));
        if(!tag.contains(ORB_COST)||tag.getDouble(ORB_COST)!=c.orbHealthCost())tag.putDouble(ORB_COST,c.orbHealthCost());
        // The holder's "vampire_knives" effect colours light the blades for everyone who sees them.
        int[] colors=EffectColors.server(p.getUUID(),VampireKnives.KNIFE_COLORS);
        if(!tag.contains(GLOW)||tag.getInt(GLOW)!=colors[0])tag.putInt(GLOW,colors[0]);
        if(!tag.contains(GLOW2)||tag.getInt(GLOW2)!=colors[1])tag.putInt(GLOW2,colors[1]);
        long end=tag.getLong(RELOAD_END);
        if(end>0){
            // Like a TaCZ gun, putting it away cancels the reload.
            if(p.getMainHandItem()!=stack)tag.remove(RELOAD_END);
            else if(level.getGameTime()>=end){
                tag.remove(RELOAD_END);tag.putInt(AMMO,DefenseReserve.refill(stack,ammo(stack),c.magazine()));
                level.playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON,net.minecraft.sounds.SoundSource.PLAYERS,.7f,1.5f);
            }
        }
    }
    @Override public void appendHoverText(ItemStack stack,Level level,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
        lines.add(net.minecraft.network.chat.Component.literal(ammo(stack)+"/"+capacity(stack)).withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    // --- GeckoLib -------------------------------------------------------------------------------------------------
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers){
        controllers.add(new AnimationController<>(this,CONTROLLER,2,state->{
                    // A triggered reload runs at the configured reload speed; the idle that follows at normal speed.
                    // (GeckoLib does not ask this handler while a triggered animation plays.)
                    if(state.getController().getAnimationSpeed()!=1)state.getController().setAnimationSpeed(1);
                    return state.setAndContinue(IDLE);
                })
                .triggerableAnim("throw",THROW).triggerableAnim("orb",ORB).triggerableAnim("reload",RELOAD));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return cache;}
    @Override public void initializeClient(Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer){
        consumer.accept(new net.minecraftforge.client.extensions.common.IClientItemExtensions(){
            private net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer renderer;
            @Override public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer(){
                if(renderer==null)renderer=new dev.gungang.acoustics.client.VampireKnivesRenderer();
                return renderer;
            }
        });
    }
}
