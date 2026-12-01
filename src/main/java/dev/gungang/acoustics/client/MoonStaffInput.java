package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.GungangNetwork;
import dev.gungang.acoustics.server.MoonStaffItem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 41 moon staff controls: the attack and use keys are reported to the server as held or not ({@code staffInput}, on
 * every change and twice a second while held); vanilla attacking and using are suppressed.
 */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class MoonStaffInput {
    private static final int REFRESH=10;
    private static String sent="00";
    private static int sinceSent;

    @SubscribeEvent(priority=EventPriority.HIGH,receiveCanceled=true) public static void keys(InputEvent.InteractionKeyMappingTriggered event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||!MoonStaffItem.is(mc.player.getMainHandItem())||!(event.isAttack()||event.isUseItem()))return;
        event.setCanceled(true);event.setSwingHand(false);
    }
    /** First person: the staff is held alone; the off-hand item is not drawn (third person: RapierOffhandLayerMixin). */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void offhand(net.minecraftforge.client.event.RenderHandEvent event){
        var player=Minecraft.getInstance().player;
        if(event.getHand()==net.minecraft.world.InteractionHand.OFF_HAND&&player!=null&&MoonStaffItem.is(player.getMainHandItem()))event.setCanceled(true);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();var player=mc.player;
        if(player==null||mc.getConnection()==null){sent="00";return;}
        boolean free=MoonStaffItem.is(player.getMainHandItem())&&mc.screen==null&&!player.isSpectator()&&player.isAlive();
        String now=free?(mc.options.keyAttack.isDown()?"1":"0")+(mc.options.keyUse.isDown()?"1":"0"):"00";
        sinceSent++;
        if(!now.equals(sent)||!now.equals("00")&&sinceSent>=REFRESH){
            GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("staffInput",now,""));sent=now;sinceSent=0;
        }
    }
    private MoonStaffInput(){}
}
