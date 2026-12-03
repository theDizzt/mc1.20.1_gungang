package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.BaseDefenseMissionWorld;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class BaseDefenseMissionInput {
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void input(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered e){
        if(BaseDefenseMissionWorld.blocked(Minecraft.getInstance().player)){e.setSwingHand(false);e.setCanceled(true);}
    }
    private BaseDefenseMissionInput(){}
}
