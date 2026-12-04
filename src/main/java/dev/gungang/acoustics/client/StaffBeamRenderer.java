package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gungang.acoustics.GungangAcoustics;
import dev.gungang.acoustics.server.EffectColors;
import dev.gungang.acoustics.server.GungangNetwork;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 41 moon staff heal beam: a thick medical beam from the staff's head to the latched ally, in the caster's "moon_staff"
 * colours. It leaves the staff along the caster's aim and bends onto the ally, so a beam held while looking away
 * visibly curves to its patient. A soft glow wobbles along it around a pale core, two thin strands spiral around it and
 * small "+" marks flow from the caster to the ally. A new beam shoots out to the ally over {@link #CONNECT_TICKS}.
 * <p>The server refreshes each beam every other tick ({@link GungangNetwork.StaffBeam}); a beam not refreshed for
 * {@link #LIFE} ticks is gone.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public final class StaffBeamRenderer {
    private static final class Link {int target;long born,seen;}
    /** Caster entity id → their beam. */
    private static final Map<Integer,Link> LINKS=new HashMap<>();
    private static final int LIFE=4,CONNECT_TICKS=4,SEGMENTS=28,PLUSES=6;
    /** Layers, outermost first: half width, alpha, wash toward white. */
    private static final float[][] LAYERS={{.14f,.18f,0},{.07f,.45f,.15f},{.028f,.95f,.7f}};

    public static void receive(GungangNetwork.StaffBeam beam){
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        long now=mc.level.getGameTime();
        var link=LINKS.get(beam.owner());
        if(link==null||link.target!=beam.target()||now-link.seen>LIFE){link=new Link();link.target=beam.target();link.born=now;LINKS.put(beam.owner(),link);}
        link.seen=now;
    }

    /** The staff's head: beside the view in first person, above the right hand otherwise. */
    private static Vec3 head(Minecraft mc,LivingEntity caster,float partial){
        var look=caster.getViewVector(partial);
        if(caster==mc.player&&mc.getCameraEntity()==mc.player&&mc.options.getCameraType().isFirstPerson()){
            var right=new Vec3(-look.z,0,look.x);right=right.lengthSqr()<1e-6?Vec3.ZERO:right.normalize();
            return caster.getEyePosition(partial).add(right.scale(.32)).add(look.scale(.7)).add(0,-.12,0);
        }
        // The staff stands up from the right hand: its crescent head is about level with the caster's head.
        float yaw=(float)Math.toRadians(caster.yBodyRot);var right=new Vec3(-Math.cos(yaw),0,-Math.sin(yaw));
        return caster.getPosition(partial).add(right.scale(.38)).add(0,caster.getBbHeight()*.95,0).add(look.multiply(1,0,1).scale(.3));
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||LINKS.isEmpty())return;
        var mc=Minecraft.getInstance();if(mc.level==null){LINKS.clear();return;}
        long now=mc.level.getGameTime();float partial=event.getPartialTick();
        LINKS.values().removeIf(l->now-l.seen>LIFE||now<l.born);
        if(LINKS.isEmpty())return;
        var camera=event.getCamera().getPosition();var matrix=event.getPoseStack().last().pose();
        var buffers=mc.renderBuffers().bufferSource();var buffer=buffers.getBuffer(RenderType.lightning());
        float time=(now+partial)/20f;
        for(var entry:LINKS.entrySet()){
            var link=entry.getValue();
            if(!(mc.level.getEntity(entry.getKey()) instanceof LivingEntity caster)||!(mc.level.getEntity(link.target) instanceof LivingEntity target))continue;
            var from=head(mc,caster,partial);
            var to=target.getPosition(partial).add(0,target.getBbHeight()*.55,0);
            double length=from.distanceTo(to);if(length<.2)continue;
            // Bezier control point along the aim: the beam leaves the staff where the caster looks.
            var control=from.add(caster.getViewVector(partial).scale(length*.4));
            float reach=Math.min(1,(now-link.born+partial)/CONNECT_TICKS);
            int[] colors=EffectColors.client(caster.getUUID(),"moon_staff");
            int glow=EffectColors.pulse(colors,time);
            float fade=Math.min(1,Math.max(0,LIFE-(now-link.seen+partial))/2f);
            // Points along the beam, relative to the camera, with a wobble that travels toward the ally.
            var points=new Vector3f[SEGMENTS+1];var tangents=new Vector3f[SEGMENTS+1];
            for(int i=0;i<=SEGMENTS;i++){
                float t=reach*i/SEGMENTS;
                var p=bezier(from,control,to,t);var d=bezierTangent(from,control,to,t);
                points[i]=new Vector3f((float)(p.x-camera.x),(float)(p.y-camera.y),(float)(p.z-camera.z));
                tangents[i]=new Vector3f((float)d.x,(float)d.y,(float)d.z).normalize();
            }
            for(int i=1;i<SEGMENTS;i++){
                float t=(float)i/SEGMENTS,taper=(float)Math.sin(Math.PI*t);
                var side=side(tangents[i],points[i]);
                points[i].add(side.mul(.05f*taper*(float)Math.sin(t*length*1.6-time*14)));
            }
            for(var layer:LAYERS){
                int color=EffectColors.at(new int[]{glow,0xFFFFFF},layer[2]);
                float breathe=1+.12f*(float)Math.sin(time*9);
                ribbon(buffer,matrix,points,tangents,layer[0]*(layer[2]>.5f?1:breathe),color,layer[1]*fade);
            }
            // Two strands spiralling around the beam.
            for(int strand=0;strand<2;strand++){
                var helix=new Vector3f[SEGMENTS+1];
                for(int i=0;i<=SEGMENTS;i++){
                    float t=(float)i/SEGMENTS,taper=(float)Math.sin(Math.PI*t);
                    double angle=t*length*2.2-time*10+strand*Math.PI;
                    var side=side(tangents[i],points[i]);var up=new Vector3f(tangents[i]).cross(side).normalize();
                    helix[i]=new Vector3f(points[i]).add(side.mul(.1f*taper*(float)Math.cos(angle))).add(up.mul(.1f*taper*(float)Math.sin(angle)));
                }
                ribbon(buffer,matrix,helix,tangents,.014f,EffectColors.at(new int[]{glow,0xFFFFFF},.45f),.75f*fade);
            }
            // "+" marks flowing from the staff to the ally.
            if(reach>=1)for(int k=0;k<PLUSES;k++){
                float t=(float)((time*.9+k/(double)PLUSES)%1.0);
                var p=bezier(from,control,to,t);
                var at=new Vector3f((float)(p.x-camera.x),(float)(p.y-camera.y),(float)(p.z-camera.z));
                float size=.075f*(float)Math.sin(Math.PI*t)+.02f;
                plus(buffer,matrix,at,size,EffectColors.at(new int[]{glow,0xFFFFFF},.6f),.9f*fade*(float)Math.sin(Math.PI*t));
            }
        }
        buffers.endBatch(RenderType.lightning());
    }

    private static Vec3 bezier(Vec3 a,Vec3 c,Vec3 b,float t){
        float u=1-t;return a.scale(u*u).add(c.scale(2*u*t)).add(b.scale(t*t));
    }
    private static Vec3 bezierTangent(Vec3 a,Vec3 c,Vec3 b,float t){
        var d=c.subtract(a).scale(2*(1-t)).add(b.subtract(c).scale(2*t));
        return d.lengthSqr()<1e-8?b.subtract(a):d;
    }
    /** Unit vector across the beam, facing the camera (the camera is the origin). */
    private static Vector3f side(Vector3f tangent,Vector3f at){
        var side=new Vector3f(tangent).cross(at);
        if(side.lengthSquared()<1e-8f)side.set(0,1,0);
        return side.normalize();
    }
    /** A camera-facing band through {@code points}, narrowing at both ends, seen from either side. */
    private static void ribbon(VertexConsumer buffer,Matrix4f matrix,Vector3f[] points,Vector3f[] tangents,float width,int rgb,float alpha){
        float r=EffectColors.red(rgb),g=EffectColors.green(rgb),b=EffectColors.blue(rgb);
        int n=points.length-1;
        for(int i=0;i<n;i++){
            float w0=width*taper(i/(float)n),w1=width*taper((i+1)/(float)n);
            var s0=side(tangents[i],points[i]).mul(w0);var s1=side(tangents[i+1],points[i+1]).mul(w1);
            var a=new Vector3f(points[i]).add(s0);var bb=new Vector3f(points[i]).sub(s0);
            var c=new Vector3f(points[i+1]).sub(s1);var d=new Vector3f(points[i+1]).add(s1);
            quad(buffer,matrix,a,bb,c,d,r,g,b,alpha);
            quad(buffer,matrix,d,c,bb,a,r,g,b,alpha);
        }
    }
    /** Thin where it leaves the staff (close to a first-person camera), full width from a quarter on, a point at the ally. */
    private static float taper(float t){return Math.min(1,Math.min(.25f+t*3,(1-t)*10+.15f));}
    /** A "+" facing the camera at {@code at}: two crossed bars. */
    private static void plus(VertexConsumer buffer,Matrix4f matrix,Vector3f at,float size,int rgb,float alpha){
        if(alpha<=.01f)return;
        float r=EffectColors.red(rgb),g=EffectColors.green(rgb),b=EffectColors.blue(rgb);
        var toCamera=new Vector3f(at).negate().normalize();
        var right=new Vector3f(0,1,0).cross(toCamera);if(right.lengthSquared()<1e-6f)right.set(1,0,0);right.normalize();
        var up=new Vector3f(toCamera).cross(right).normalize();
        float thick=size*.32f;
        bar(buffer,matrix,at,new Vector3f(right).mul(size),new Vector3f(up).mul(thick),r,g,b,alpha);
        bar(buffer,matrix,at,new Vector3f(right).mul(thick),new Vector3f(up).mul(size),r,g,b,alpha);
    }
    private static void bar(VertexConsumer buffer,Matrix4f matrix,Vector3f at,Vector3f x,Vector3f y,float r,float g,float b,float alpha){
        var a=new Vector3f(at).sub(x).sub(y);var bb=new Vector3f(at).add(x).sub(y);
        var c=new Vector3f(at).add(x).add(y);var d=new Vector3f(at).sub(x).add(y);
        quad(buffer,matrix,a,bb,c,d,r,g,b,alpha);
        quad(buffer,matrix,d,c,bb,a,r,g,b,alpha);
    }
    private static void quad(VertexConsumer buffer,Matrix4f matrix,Vector3f a,Vector3f b,Vector3f c,Vector3f d,float r,float g,float bl,float alpha){
        buffer.vertex(matrix,a.x,a.y,a.z).color(r,g,bl,alpha).endVertex();
        buffer.vertex(matrix,b.x,b.y,b.z).color(r,g,bl,alpha).endVertex();
        buffer.vertex(matrix,c.x,c.y,c.z).color(r,g,bl,alpha).endVertex();
        buffer.vertex(matrix,d.x,d.y,d.z).color(r,g,bl,alpha).endVertex();
    }
    private StaffBeamRenderer(){}
}
