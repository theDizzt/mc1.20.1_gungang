package dev.gungang.acoustics.server;

import net.minecraft.world.item.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** ID 40. All combat and resource state belongs to the player, never to a swappable stack. */
public final class DarkMoonItem extends Item {
    public DarkMoonItem(){super(new Properties().stacksTo(1));}
    public static boolean is(ItemStack stack){return stack.getItem() instanceof DarkMoonItem;}
    @Override public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState s,Level l,net.minecraft.core.BlockPos pos,Player p){return false;}
    // Input/damage are handled by DarkMoon, but accepted attacks must still animate
    // through LivingEntity.swing() on both server and receiving clients.
    @Override public boolean onEntitySwing(ItemStack stack,net.minecraft.world.entity.LivingEntity entity){return false;}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND)return InteractionResultHolder.pass(player.getItemInHand(hand));
        if(player instanceof net.minecraft.server.level.ServerPlayer p)DarkMoon.use(p);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public boolean shouldCauseReequipAnimation(ItemStack a,ItemStack b,boolean slot){return slot||a.getItem()!=b.getItem();}
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new dev.gungang.acoustics.client.DarkMoonClient());}
}
