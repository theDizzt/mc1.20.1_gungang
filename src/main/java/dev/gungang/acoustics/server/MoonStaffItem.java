package dev.gungang.acoustics.server;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Primary 41 silver moon staff ({@link MoonStaff}). No ammunition: the stack's tag carries what the holder's HUD shows,
 * the beam target's entity id (its health is the ammo count), the targeting mode and when the cure is ready again.
 */
public final class MoonStaffItem extends Item {
    public static final String TARGET="StaffTarget",MODE="StaffMode",CURE_READY="StaffCureReady",CURE_TOTAL="StaffCureTotal";

    public MoonStaffItem(){super(new Properties().stacksTo(1));}
    public static boolean is(ItemStack stack){return stack!=null&&stack.getItem() instanceof MoonStaffItem;}
    /** Target and cooldown updates must not lower and re-raise the held staff. */
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){return slotChanged||oldStack.getItem()!=newStack.getItem();}
    @Override public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState state,Level level,net.minecraft.core.BlockPos pos,Player player){return false;}
    @Override public boolean onEntitySwing(ItemStack stack,net.minecraft.world.entity.LivingEntity entity){return true;}

    /** Entity id of the player in the beam, or -1. */
    public static int target(ItemStack stack){return stack.hasTag()&&stack.getTag().contains(TARGET)?stack.getTag().getInt(TARGET):-1;}
    /** Targeting (조정관): false 근접 (the nearest ally on screen), true 위급 (the ally on screen with the least health). */
    public static boolean critical(ItemStack stack){return stack.hasTag()&&stack.getTag().getInt(MODE)==1;}
    public static long cureReady(ItemStack stack){return stack.hasTag()?stack.getTag().getLong(CURE_READY):0;}
    public static int cureTotal(ItemStack stack){return stack.hasTag()?stack.getTag().getInt(CURE_TOTAL):0;}
}
