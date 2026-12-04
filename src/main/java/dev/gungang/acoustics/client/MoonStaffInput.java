package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.GungangNetwork;
import dev.gungang.acoustics.server.MoonStaff;
import dev.gungang.acoustics.server.MoonStaffItem;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 41 moon staff controls: the attack and use keys are reported to the server as held or not ({@code staffInput}, on
 * every change and twice a second while held); vanilla attacking and using are suppressed.
 * <p>While the staff is held, the ally nearest the crosshair (within aimDegrees and beamRange, in sight) is marked with a
 * fluorescent green [+] and reported to the server ({@code staffTarget}); the left key latches the beam onto that ally.
 * While a beam is on, the [+] stays on the beamed ally wherever the holder looks. Holders also see a red [!] over
 * allies in 위급 health and a purple [!] over allies with a status effect to cure.
 */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class MoonStaffInput {
    private static final int REFRESH=10;
    private static final int GREEN=0xFF39FF14,RED=0xFFFF3B3B,PURPLE=0xFFC060FF;
    /** Ailing allies forget the server's list if it stops coming (holder switched weapons, lag). */
    private static final int PATIENTS_TIMEOUT=30;
    private static String sent="00";
    private static int sinceSent,sentTarget=-1;
    private static LivingEntity target;
    private static Set<Integer> ailing=Set.of();
    private static long ailingAt;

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
    /** Server: allies near the holder with a status effect to cure. */
    public static void patients(int[] ids){
        var set=new HashSet<Integer>();for(int id:ids)set.add(id);
        ailing=set;var level=Minecraft.getInstance().level;ailingAt=level==null?0:level.getGameTime();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();var player=mc.player;
        if(player==null||mc.getConnection()==null){sent="00";sentTarget=-1;target=null;return;}
        boolean holding=MoonStaffItem.is(player.getMainHandItem());
        boolean free=holding&&mc.screen==null&&!player.isSpectator()&&player.isAlive();
        String now=free?(mc.options.keyAttack.isDown()?"1":"0")+(mc.options.keyUse.isDown()?"1":"0"):"00";
        // The mark goes out before the keys so the server beams the ally shown.
        target=holding&&!player.isSpectator()&&player.isAlive()?choose(mc,player):null;
        int id=target==null?-1:target.getId();
        if(holding&&id!=sentTarget){GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("staffTarget",id<0?"":Integer.toString(id),""));sentTarget=id;}
        if(!holding)sentTarget=-1;
        sinceSent++;
        if(!now.equals(sent)||!now.equals("00")&&sinceSent>=REFRESH){
            GungangNetwork.CHANNEL.sendToServer(new GungangNetwork.Action("staffInput",now,""));sent=now;sinceSent=0;
        }
    }
    /** The marked ally: the beamed one while a beam is on, otherwise the ally nearest the crosshair within the aim cone. */
    private static LivingEntity choose(Minecraft mc,LocalPlayer p){
        int beamed=MoonStaffItem.target(p.getMainHandItem());
        if(beamed>=0&&mc.level.getEntity(beamed) instanceof LivingEntity e&&e.isAlive())return e;
        var c=dev.gungang.acoustics.server.ExtraGadgetConfig.moonStaff;double range=c.beamRange();
        var eye=p.getEyePosition();var look=p.getViewVector(1);
        LivingEntity best=null;double bestOff=c.aimDegrees();
        for(var e:p.level().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(range),e->MoonStaff.ally(p,e))){
            var to=e.getBoundingBox().getCenter().subtract(eye);double length=to.length();
            if(length<1e-6||length>range)continue;
            // Degrees off the crosshair, less the body's own half width: aiming anywhere on a body close up counts.
            double angle=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,look.dot(to)/length))));
            double off=angle-Math.toDegrees(Math.atan(e.getBbWidth()*.5/length));
            if(off>bestOff||c.lineOfSight()&&!p.hasLineOfSight(e))continue;
            best=e;bestOff=off;
        }
        return best;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||mc.level==null||p.isSpectator()||!MoonStaffItem.is(p.getMainHandItem()))return;
        if(mc.level.getGameTime()-ailingAt>PATIENTS_TIMEOUT)ailing=Set.of();
        double range=dev.gungang.acoustics.server.ExtraGadgetConfig.moonStaff.beamRange();
        var buffers=mc.renderBuffers().bufferSource();
        for(var e:mc.level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(range),e->MoonStaff.ally(p,e))){
            boolean marked=e==target,critical=MoonStaff.critical(e),sick=ailing.contains(e.getId());
            if(!marked&&!critical&&!sick)continue;
            // [+] just above the head, the [!] marks above it (red 위급, purple 상태 이상).
            if(marked)label(event,mc,buffers,e,"[+]",GREEN,0);
            int line=marked?1:0;
            if(critical&&sick){label(event,mc,buffers,e,"[!]",RED,line,-1);label(event,mc,buffers,e,"[!]",PURPLE,line,1);}
            else if(critical)label(event,mc,buffers,e,"[!]",RED,line);
            else if(sick)label(event,mc,buffers,e,"[!]",PURPLE,line);
        }
        buffers.endBatch();
    }
    private static void label(RenderLevelStageEvent event,Minecraft mc,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,LivingEntity e,String text,int color,int line){
        label(event,mc,buffers,e,text,color,line,0);
    }
    /** {@code side}: -1 left half, 1 right half, 0 centred, for two marks on one line. */
    private static void label(RenderLevelStageEvent event,Minecraft mc,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,LivingEntity e,String text,int color,int line,int side){
        var camera=event.getCamera().getPosition();var pose=event.getPoseStack();
        var at=e.getPosition(event.getPartialTick());
        pose.pushPose();
        pose.translate(at.x-camera.x,at.y+e.getBbHeight()+.75-camera.y,at.z-camera.z);
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        // Readable at range like the defibrillator's mark: grows with distance past 8 blocks.
        float scale=.025f*(float)Math.max(1,Math.sqrt(at.distanceToSqr(camera))/8);
        pose.scale(-scale,-scale,scale);
        float width=mc.font.width(text),x=side==0?-width/2:side<0?-width-1:1;
        float y=-line*(mc.font.lineHeight+1);
        // Seen through walls so a partly covered teammate still shows; drawn twice for a solid bright look.
        mc.font.drawInBatch(text,x,y,color,false,pose.last().pose(),buffers,Font.DisplayMode.SEE_THROUGH,0,15728880);
        mc.font.drawInBatch(text,x,y,color,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
        pose.popPose();
    }
    private MoonStaffInput(){}
}
