package dev.gungang.acoustics.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Server authority for mission interactions and the unarmed cargo carrier. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID)
public final class BaseDefenseMissionEvents {
    private static BaseDefenseMissionWorld world(){var m=MatchManager.baseDefense();return m==null?null:m.missions().world();}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void useBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){
        var w=world();if(w==null||!w.inLevel(e.getLevel())||e.getLevel().isClientSide)return;
        if(e.getEntity() instanceof ServerPlayer p&&w.ownsBlock(e.getPos())){
            if(e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)w.interact(p,e.getPos());
            e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
        }else if(BaseDefenseMissionWorld.blocked(e.getEntity())){e.setCancellationResult(InteractionResult.FAIL);e.setCanceled(true);}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void useItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem e){if(BaseDefenseMissionWorld.blocked(e.getEntity())){e.setCancellationResult(InteractionResult.FAIL);e.setCanceled(true);}}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void useEntity(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract e){if(BaseDefenseMissionWorld.blocked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(net.minecraftforge.event.entity.player.AttackEntityEvent e){if(BaseDefenseMissionWorld.blocked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void using(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Start e){if(BaseDefenseMissionWorld.blocked(e.getEntity()))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void projectile(net.minecraftforge.event.entity.EntityJoinLevelEvent e){if(e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile&&projectile.getOwner() instanceof LivingEntity owner&&BaseDefenseMissionWorld.blocked(owner))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    // 39 발가락 is worn, not wielded: its spikes and body slam keep working while carrying the delivery cargo.
    public static void damage(net.minecraftforge.event.entity.living.LivingAttackEvent e){if(e.getSource().getEntity() instanceof LivingEntity owner&&!(e.getSource().getDirectEntity() instanceof ToeTrailEntity)&&BaseDefenseMissionWorld.blocked(owner))e.setCanceled(true);}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(net.minecraftforge.event.entity.living.LivingDeathEvent e){var w=world();if(w!=null&&!e.isCanceled()&&e.getEntity() instanceof ServerPlayer p)w.leaving(p);}
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){var w=world();if(w!=null&&e.getEntity() instanceof ServerPlayer p)w.leaving(p);}
    @SubscribeEvent public static void dimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e){var w=world();if(w!=null&&e.getEntity() instanceof ServerPlayer p)w.leaving(p);}
    @SubscribeEvent public static void breaking(net.minecraftforge.event.level.BlockEvent.BreakEvent e){var w=world();if(w!=null&&w.inLevel(e.getLevel())&&w.ownsBlock(e.getPos()))e.setCanceled(true);}
    @SubscribeEvent public static void explosion(net.minecraftforge.event.level.ExplosionEvent.Detonate e){var w=world();if(w!=null&&w.inLevel(e.getLevel()))e.getAffectedBlocks().removeIf(w::ownsBlock);}
    /** Cancel before TaCZ creates its projectile or invokes custom hitscan listeners. */
    @SuppressWarnings("unchecked") public static void registerTacz(){
        try{for(String name:new String[]{"GunShootEvent","GunFireEvent","GunMeleeEvent"}){
            var type=(Class<Event>)Class.forName("com.tacz.guns.api.event.common."+name);var shooter=type.getMethod("getShooter");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,false,type,event->{try{if(event.isCancelable()&&BaseDefenseMissionWorld.blocked((LivingEntity)shooter.invoke(event)))event.setCanceled(true);}catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}});
        }}catch(ClassNotFoundException absent){/* Optional TaCZ. */}catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
    private BaseDefenseMissionEvents(){}
}
