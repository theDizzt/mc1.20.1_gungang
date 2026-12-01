package dev.gungang.acoustics.client;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Baked poses from the approved bbmodel files. No per-frame JSON parsing or mesh rebuilding. */
@Mod.EventBusSubscriber(modid=dev.gungang.acoustics.GungangAcoustics.ID,value=Dist.CLIENT)
public final class DarkMoonMotion {
    public record Frame(float time,float[][] bones){}
    public record Clip(String name,float length,Frame[] frames){}
    public record Rig(String[] bones,Clip[] clips){}
    private record Playback(Clip clip,float time,float fade,int mode,Clip from,float fromTime,float fromFade,float transition){
        private Playback(Clip clip,float time,float fade,int mode){this(clip,time,fade,mode,null,0,0,1);}
    }
    private record Bone(Vector3f position,Quaternionf rotation){}
    private static Rig first,third;
    private static boolean attempted;
    private record Clock(long attack,double born,float initial){}
    private static final Map<Integer,Clock> CLOCKS=new HashMap<>();
    private static double renderSeconds;
    private static long lastNanos;
    @SubscribeEvent public static void renderClock(net.minecraftforge.event.TickEvent.RenderTickEvent event){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.START)return;
        long now=System.nanoTime();var mc=Minecraft.getInstance();
        if(lastNanos!=0&&mc.level!=null&&!mc.isPaused())renderSeconds+=(now-lastNanos)/1_000_000_000.0;
        lastNanos=now;
    }
    public static double renderTime(){return renderSeconds;}
    public static void resetClock(){CLOCKS.clear();renderSeconds=0;lastNanos=0;}
    public static void observe(DarkMoon.View view){
        var mc=Minecraft.getInstance();var clock=CLOCKS.get(view.entity());
        if(view.animationStart()<0){CLOCKS.remove(view.entity());return;}
        if(mc.level!=null&&(clock==null||clock.attack!=view.animationStart())){
            float age=Math.max(0,(mc.level.getGameTime()+mc.getFrameTime()-view.animationStart())/20f*view.animationRate());
            CLOCKS.put(view.entity(),new Clock(view.animationStart(),renderSeconds,age));
        }
    }
    public static void retainClocks(Set<Integer> entities){CLOCKS.keySet().retainAll(entities);}
    private static final ModelPart[][] ARMS=new ModelPart[2][6];
    private static final Map<PlayerModel<?>,boolean[]> HIDDEN=new IdentityHashMap<>();
    static {
        for(int overlay=0;overlay<2;overlay++)for(int i=0;i<6;i++){
            boolean left=i>=3;int segment=i%3;
            float width=segment==0?3.4f:segment==1?2.8f:2.7f;
            float height=segment==2?1.8f:6;
            float y=segment==2?-.9f:-6;
            int u=left?32:40,v=left?48:16;
            if(overlay==1){u=left?48:40;v=left?48:32;}
            // Split the skin's 12-pixel arm at its elbow, with the hand using the cuff.
            var mesh=new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("arm",CubeListBuilder.create().texOffs(u,v+(segment==0?0:6))
                .addBox(-width/2,y,-width/2,width,height,width,new CubeDeformation(overlay==0?0:.12f)),PartPose.ZERO);
            ARMS[overlay][i]=LayerDefinition.create(mesh,64,64).bakeRoot().getChild("arm");
        }
    }
    public static void reload(ResourceManager resources){
        attempted=true;
        try{
            Rig f=read(resources,"dark_moon_first.json"),t=read(resources,"dark_moon_third.json");
            first=f;third=t;
        }catch(Exception e){first=third=null;LogUtils.getLogger().error("Could not load Dark Moon motion rigs",e);}
    }
    private static Rig read(ResourceManager resources,String name)throws Exception{
        try(var stream=resources.open(new ResourceLocation("gungang","motions/"+name));var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            Rig rig=new Gson().fromJson(reader,Rig.class);
            if(rig==null||rig.bones.length!=8||rig.clips.length!=4)throw new IllegalArgumentException("Invalid Dark Moon rig: "+name);
            for(var clip:rig.clips)if(clip.frames.length==0)throw new IllegalArgumentException("Empty clip: "+clip.name);
            return rig;
        }
    }
    public static boolean active(LivingEntity player){
        if(!attempted)reload(Minecraft.getInstance().getResourceManager());
        return first!=null&&third!=null&&player instanceof AbstractClientPlayer&&player.isAlive()&&DarkMoonItem.is(player.getMainHandItem());
    }
    private static Playback playback(AbstractClientPlayer player,Rig rig,float partial){
        var view=DarkMoonClient.view(player.getId());
        if(view==null||view.animationStart()<0)return new Playback(rig.clips[0],0,0,view==null?0:view.mode());
        observe(view);var clock=CLOCKS.get(player.getId());
        // Advance at display refresh rate. World-time packets must not rewind
        // the arms or quantize their movement to simulation ticks.
        float time=clock.initial+(float)(renderSeconds-clock.born)*view.animationRate();
        Clip clip=rig.clips[1+Math.max(0,Math.min(2,view.swing()))];
        if(time<0||time>=clip.length+DarkMoonMotionTiming.RECOVERY)return new Playback(rig.clips[0],0,0,view.mode());
        Clip from=rig.clips[0];float fromTime=0,fromFade=0;
        var old=DarkMoonClient.previousView(player.getId());
        if(old!=null&&old.animationStart()>=0&&old.animationStart()<view.animationStart()){
            Clip previous=rig.clips[1+Math.max(0,Math.min(2,old.swing()))];
            float age=(view.animationStart()-old.animationStart())/20f*old.animationRate();
            // Tick rounding and delayed clicks can land inside the recovery blend.
            // Preserve that actual pose instead of snapping the transition origin to idle.
            if(age<previous.length+DarkMoonMotionTiming.RECOVERY){from=previous;fromTime=age;fromFade=DarkMoonMotionTiming.recovery(age,previous.length);}
        }
        float transition=Math.min(1,time/.10f);transition=transition*transition*(3-2*transition);
        return new Playback(clip,time,DarkMoonMotionTiming.recovery(time,clip.length),view.mode(),from,fromTime,fromFade,transition);
    }
    private static Bone sample(Clip clip,float t,int bone){
        Frame[] frames=clip.frames;int lo=0,hi=frames.length-1;
        while(lo+1<hi){int mid=(lo+hi)/2;if(frames[mid].time<=t)lo=mid;else hi=mid;}
        Frame a=frames[lo],b=frames[hi];float f=a.time==b.time?0:Math.max(0,Math.min(1,(t-a.time)/(b.time-a.time)));
        float[] x=a.bones[bone],y=b.bones[bone];
        return new Bone(new Vector3f(x[0],x[1],x[2]).lerp(new Vector3f(y[0],y[1],y[2]),f),
            new Quaternionf(x[3],x[4],x[5],x[6]).slerp(new Quaternionf(y[3],y[4],y[5],y[6]),f));
    }
    private static Bone pose(Rig rig,Playback play,int bone){
        Bone value=sample(play.clip,play.time,bone);
        if(play.from!=null&&play.transition<1){
            Bone prior=sample(play.from,play.fromTime,bone);
            if(play.fromFade>0){Bone idle=sample(rig.clips[0],0,bone);prior.position.lerp(idle.position,play.fromFade);prior.rotation.slerp(idle.rotation,play.fromFade);}
            prior.position.lerp(value.position,play.transition);prior.rotation.slerp(value.rotation,play.transition);value=prior;
        }
        if(play.fade>0){Bone idle=sample(rig.clips[0],0,bone);value.position.lerp(idle.position,play.fade);value.rotation.slerp(idle.rotation,play.fade);}
        return value;
    }
    private static void transform(PoseStack stack,Bone bone){
        stack.translate(bone.position.x/16,bone.position.y/16,bone.position.z/16);stack.mulPose(bone.rotation);
    }
    private static void draw(PoseStack stack,MultiBufferSource buffers,int light,AbstractClientPlayer player,float partial,boolean fp){
        Rig rig=fp?first:third;Playback play=playback(player,rig,partial);
        var skin=buffers.getBuffer(RenderType.entityCutoutNoCull(player.getSkinTextureLocation()));
        for(int i=0;i<6;i++){
            stack.pushPose();transform(stack,pose(rig,play,i+1));
            ARMS[0][i].render(stack,skin,light,OverlayTexture.NO_OVERLAY);
            if(player.isModelPartShown(i<3?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE))ARMS[1][i].render(stack,skin,light,OverlayTexture.NO_OVERLAY);
            stack.popPose();
        }
        stack.pushPose();transform(stack,pose(rig,play,7));
        Minecraft.getInstance().getItemRenderer().renderStatic(player.getMainHandItem(),ItemDisplayContext.NONE,light,OverlayTexture.NO_OVERLAY,stack,buffers,player.level(),player.getId());
        DarkMoonEdge.render(stack,buffers,play.mode);
        stack.popPose();
        trail(stack,buffers,play);
    }
    private static Vector3f edge(Bone b,float y){return b.rotation.transform(new Vector3f(0,y,0)).add(b.position).div(16);}
    private static void trailVertex(VertexConsumer out,PoseStack stack,Vector3f v,int color,int alpha){
        out.vertex(stack.last().pose(),v.x,v.y,v.z).color(color>>16&255,color>>8&255,color&255,alpha).endVertex();
    }
    private static void trail(PoseStack stack,MultiBufferSource buffers,Playback play){
        if(play.clip.name.equals("idle_twohand"))return;
        float start=play.clip.name.equals("attack_3")?.40f:.22f,end=play.clip.name.equals("attack_3")?.6f:.45f;
        float lo=Math.max(start,play.time-.15f),hi=Math.min(end,play.time);
        if(hi<=lo)return;
        var out=buffers.getBuffer(DarkMoonFx.SURFACE);int color=DarkMoon.COLORS[Math.max(0,Math.min(3,play.mode))];
        Bone initial=sample(play.clip,lo,7);Vector3f inner=edge(initial,5),outer=edge(initial,32);
        for(int i=0;i<6;i++){
            float b=lo+(hi-lo)*(i+1)/6;
            int alpha=Math.max(0,(int)(100*(1-(play.time-b)/.15f)));
            Bone next=sample(play.clip,b,7);Vector3f nextInner=edge(next,5),nextOuter=edge(next,32);
            trailVertex(out,stack,inner,color,alpha);trailVertex(out,stack,outer,color,alpha);
            trailVertex(out,stack,nextOuter,color,alpha);trailVertex(out,stack,nextInner,color,alpha);
            inner=nextInner;outer=nextOuter;
        }
    }
    @SubscribeEvent public static void hand(RenderHandEvent event){
        var player=Minecraft.getInstance().player;if(player==null||!active(player))return;
        event.setCanceled(true);
        if(event.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||player.isInvisible())return;
        var stack=event.getPoseStack();stack.pushPose();
        if(player.getMainArm()==HumanoidArm.LEFT)stack.scale(-1,1,1);
        draw(stack,event.getMultiBufferSource(),event.getPackedLight(),player,event.getPartialTick(),true);stack.popPose();
    }
    @SubscribeEvent public static void pre(RenderPlayerEvent.Pre event){
        var previous=HIDDEN.remove(event.getRenderer().getModel());
        if(previous!=null){var model=event.getRenderer().getModel();model.rightArm.skipDraw=previous[0];model.leftArm.skipDraw=previous[1];model.rightSleeve.skipDraw=previous[2];model.leftSleeve.skipDraw=previous[3];}
        if(!active(event.getEntity())||event.getEntity().isSpectator())return;
        var m=event.getRenderer().getModel();
        HIDDEN.put(m,new boolean[]{m.rightArm.skipDraw,m.leftArm.skipDraw,m.rightSleeve.skipDraw,m.leftSleeve.skipDraw});
        m.rightArm.skipDraw=m.leftArm.skipDraw=m.rightSleeve.skipDraw=m.leftSleeve.skipDraw=true;
    }
    @SubscribeEvent public static void post(RenderPlayerEvent.Post event){
        var m=event.getRenderer().getModel();var saved=HIDDEN.remove(m);if(saved==null)return;
        m.rightArm.skipDraw=saved[0];m.leftArm.skipDraw=saved[1];m.rightSleeve.skipDraw=saved[2];m.leftSleeve.skipDraw=saved[3];
    }
    public static void body(HumanoidModel<?> model,LivingEntity entity){
        if(!active(entity))return;var player=(AbstractClientPlayer)entity;float partial=Minecraft.getInstance().getFrameTime();
        Bone root=pose(third,playback(player,third,partial),0);Vector3f angles=root.rotation.getEulerAnglesZYX(new Vector3f());
        // The rig is reflected across Y for model space. Yaw commutes with that
        // reflection; only the optional left-handed X mirror reverses yaw.
        model.body.yRot=angles.y*(player.getMainArm()==HumanoidArm.LEFT?-1:1);
    }
    public static final class Layer extends RenderLayer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
        public Layer(RenderLayerParent<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> parent){super(parent);}
        @Override public void render(PoseStack stack,MultiBufferSource buffers,int light,AbstractClientPlayer player,float walk,float amount,float partial,float age,float yaw,float pitch){
            if(!active(player)||player.isInvisible()||player.isSpectator())return;
            stack.pushPose();stack.translate(0,1.5,0);if(player.isCrouching())stack.translate(0,.2,0);
            stack.scale(1,-1,1);if(player.getMainArm()==HumanoidArm.LEFT)stack.scale(-1,1,1);
            draw(stack,buffers,light,player,partial,false);stack.popPose();
        }
    }
    private DarkMoonMotion(){}
}
