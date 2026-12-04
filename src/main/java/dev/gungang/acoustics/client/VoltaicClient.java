package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.Las5Damage;
import dev.gungang.acoustics.server.Voltaic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * 43 Voltaic SMG client: the 조정관 key, BUILD-mode clicks, the currents between charged coils/turrets
 * ({@link dev.gungang.acoustics.server.GungangNetwork.VoltaicArcs}) and the yellow electric glow on its rounds.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public final class VoltaicClient {
    private static int[] arcs=new int[0];
    /** Vertices are drawn relative to the camera, for float precision far from the origin. */
    private static Vec3 CAMERA=Vec3.ZERO;
    private static long arcsSeen;
    /** Currents not refreshed for this many ticks are gone (the server sends every other tick). */
    private static final int LIFE=6;

    public static void arcs(int[] pairs){var mc=Minecraft.getInstance();arcs=pairs;arcsSeen=mc.level==null?0:mc.level.getGameTime();}

    /** The fire select key toggles AUTO / BUILD instead of TaCZ's own mode. */
    public static boolean key(int key,int scan,int action){
        var mc=Minecraft.getInstance();
        if(key!=GLFW.GLFW_KEY_T||mc.screen!=null||mc.player==null||!mc.player.isAlive()||mc.player.isSpectator()||!Voltaic.is(mc.player.getMainHandItem()))return false;
        if(action==GLFW.GLFW_PRESS)LobbyClient.action("voltaicMode","","");
        return true;
    }
    private static boolean attackWas;
    private static long nextBuild;
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        boolean down=mc.options.keyAttack.isDown();
        if(mc.player!=null&&mc.screen==null&&down&&!attackWas&&Voltaic.building(mc.player.getMainHandItem())&&mc.level.getGameTime()>=nextBuild){
            LobbyClient.action("voltaicBuild","","");nextBuild=mc.level.getGameTime()+4;
        }
        attackWas=down;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        float partial=event.getPartialTick();long now=mc.level.getGameTime();
        Vec3 camera=event.getCamera().getPosition();
        var pose=event.getPoseStack();pose.pushPose();
        var matrix=pose.last().pose();CAMERA=camera;
        var buffers=mc.renderBuffers().bufferSource();var buffer=buffers.getBuffer(RenderType.lightning());
        if(now-arcsSeen>LIFE)arcs=new int[0];
        for(int i=0;i+1<arcs.length;i+=2){
            Entity a=mc.level.getEntity(arcs[i]),b=mc.level.getEntity(arcs[i+1]);
            if(a==null||b==null)continue;
            current(buffer,matrix,camera,Voltaic.top(a),Voltaic.top(b),now,i);
        }
        for(var entity:mc.level.entitiesForRendering())
            if(entity instanceof Las5Damage.BulletAccess bullet&&Voltaic.GUN.equals(String.valueOf(bullet.getGunId())))round(buffer,matrix,camera,entity,partial);
        pose.popPose();
        buffers.endBatch(RenderType.lightning());
    }
    /** A jagged bolt re-drawn every other tick: a wide yellow glow around a white-hot core, plus a thinner side strand. */
    private static void current(VertexConsumer buffer,Matrix4f matrix,Vec3 camera,Vec3 from,Vec3 to,long now,int salt){
        double length=from.distanceTo(to);int segments=Math.max(4,(int)(length*2.5));
        for(int strand=0;strand<2;strand++){
            var random=new java.util.Random((now/2)*31+salt*977+strand*7919L);
            double wander=strand==0?.22:.32;
            Vec3[] points=new Vec3[segments+1];
            for(int s=0;s<=segments;s++){
                double t=s/(double)segments;Vec3 at=from.lerp(to,t);
                if(s>0&&s<segments)at=at.add((random.nextDouble()-.5)*wander*2,(random.nextDouble()-.5)*wander*2,(random.nextDouble()-.5)*wander*2);
                points[s]=at;
            }
            if(strand==0){
                ribbon(buffer,matrix,camera,points,.16f,1f,.85f,.15f,.22f);
                ribbon(buffer,matrix,camera,points,.07f,1f,.95f,.35f,.55f);
                ribbon(buffer,matrix,camera,points,.025f,1f,1f,.9f,.95f);
            }else ribbon(buffer,matrix,camera,points,.03f,1f,.9f,.3f,.6f);
        }
    }
    /** A round's glow: a short yellow streak behind it and a bright head. */
    private static void round(VertexConsumer buffer,Matrix4f matrix,Vec3 camera,Entity round,float partial){
        Vec3 at=round.getPosition(partial).add(0,round.getBbHeight()/2,0);
        Vec3 motion=round.getDeltaMovement();
        Vec3 tail=motion.lengthSqr()<1e-6?at:at.subtract(motion.normalize().scale(Math.min(2.5,motion.length()*.5)));
        Vec3[] streak={tail,at};
        ribbon(buffer,matrix,camera,streak,.14f,1f,.85f,.1f,.25f);
        ribbon(buffer,matrix,camera,streak,.05f,1f,.97f,.5f,.8f);
        Vec3[] head={at.subtract(motion.lengthSqr()<1e-6?Vec3.ZERO:motion.normalize().scale(.15)),at.add(motion.lengthSqr()<1e-6?new Vec3(0,.01,0):motion.normalize().scale(.15))};
        ribbon(buffer,matrix,camera,head,.22f,1f,.9f,.2f,.35f);
    }
    /** Camera-facing strip through the points. */
    private static void ribbon(VertexConsumer buffer,Matrix4f matrix,Vec3 camera,Vec3[] points,float half,float r,float g,float b,float alpha){
        for(int i=0;i+1<points.length;i++){
            Vec3 a=points[i],c=points[i+1];
            Vec3 along=c.subtract(a);Vec3 view=a.add(c).scale(.5).subtract(camera);
            Vec3 side=along.cross(view);if(side.lengthSqr()<1e-9)continue;
            side=side.normalize().scale(half);
            vertex(buffer,matrix,a.add(side),r,g,b,alpha);vertex(buffer,matrix,a.subtract(side),r,g,b,alpha);
            vertex(buffer,matrix,c.subtract(side),r,g,b,alpha);vertex(buffer,matrix,c.add(side),r,g,b,alpha);
        }
    }
    private static void vertex(VertexConsumer buffer,Matrix4f matrix,Vec3 at,float r,float g,float b,float a){
        buffer.vertex(matrix,(float)(at.x-CAMERA.x),(float)(at.y-CAMERA.y),(float)(at.z-CAMERA.z)).color(r,g,b,a).endVertex();
    }
    private VoltaicClient(){}
}
