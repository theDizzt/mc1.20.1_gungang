package dev.gungang.acoustics.client;

import java.util.UUID;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class BaseDefensePlacement {
    private static UUID session;
    private static int sequence,waiting,arming;
    private static boolean useHeld;
    private static String selected="";
    static void receive(BaseDefenseShop.View view){
        if(!view.active()){if(view.session().equals(session)){selected="";session=null;waiting=0;}return;}
        if(!view.session().equals(session)){session=view.session();sequence=0;selected="";}
        sequence=Math.max(sequence,view.sequence());waiting=0;if(view.placed())selected="";
    }
    /** A 기지방어 match this client takes part in (the server has sent its shop session). */
    static boolean active(){return session!=null;}
    static void request(String action,String kind,String id){if(session!=null)GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.DefenseShopAction(session,++sequence,action,kind,id));}
    static void select(String kind){selected=kind;waiting=0;arming=4;useHeld=false;}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void input(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event){
        var mc=Minecraft.getInstance();if(selected.isEmpty()||mc.screen!=null)return;
        if(event.isAttack()){event.setCanceled(true);event.setSwingHand(false);if(arming==0)selected="";return;}
        if(event.isUseItem()){
            event.setCanceled(true);event.setSwingHand(false);
            if(arming==0&&waiting==0&&!useHeld){useHeld=true;request("place","facility",selected);waiting=60;}
        }
    }
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null){selected="";session=null;return;}
        if(waiting>0)waiting--;
        if(arming>0)arming--;
        if(!mc.options.keyUse.isDown())useHeld=false;
        if(!mc.player.isAlive()||mc.player.isSpectator()||mc.screen!=null)selected="";
    }
    @SubscribeEvent public static void hud(net.minecraftforge.client.event.RenderGuiEvent.Post event){
        if(selected.isEmpty())return;var mc=Minecraft.getInstance();if(mc.options.hideGui)return;
        event.getGuiGraphics().drawCenteredString(mc.font,BaseDefenseFacility.Kind.parse(selected).label+" 배치 · 바닥 우클릭 / 좌클릭 취소",event.getGuiGraphics().guiWidth()/2,event.getGuiGraphics().guiHeight()-65,0xFFFFD36B);
    }
    @SubscribeEvent public static void preview(net.minecraftforge.client.event.RenderLevelStageEvent event){
        if(selected.isEmpty()||event.getStage()!=net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return;
        var pos=GadgetManager.target(mc.player,6);if(pos==null)return;
        var box=BaseDefenseFacilities.bounds(mc.level,pos,BaseDefenseFacility.Kind.parse(selected));boolean valid=PlacementSurface.supports(mc.level,pos,box.minY)&&mc.level.noCollision(box.deflate(.001))&&mc.level.getEntities(mc.player,box,e->!e.isSpectator()).isEmpty()&&!box.intersects(mc.player.getBoundingBox());
        var pose=event.getPoseStack();var camera=event.getCamera().getPosition();pose.pushPose();pose.translate(-camera.x,-camera.y,-camera.z);
        var buffers=mc.renderBuffers().bufferSource();net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose,buffers.getBuffer(net.minecraft.client.renderer.RenderType.lines()),box,valid?.3f:1f,valid?1f:.2f,.2f,1f);
        buffers.endBatch(net.minecraft.client.renderer.RenderType.lines());pose.popPose();
    }
    private BaseDefensePlacement(){}
}
