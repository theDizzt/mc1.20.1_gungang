package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.gungang.acoustics.server.EffectColors;
import dev.gungang.acoustics.server.VampireOrbEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The 38 vampire knives' dark orb: a near-black core that breathes, wrapped in a rim glow (brightest at the edge as seen
 * from the camera) and two thin rings turning around it, all in the caster's "vampire_orb" colours (the first lights
 * the glow, the second tints the core).
 */
public final class VampireOrbRenderer extends EntityRenderer<VampireOrbEntity> {
    private static final ResourceLocation WHITE=new ResourceLocation("gungang","textures/entity/white.png");
    private static final int RINGS=12,SEGMENTS=18;
    public VampireOrbRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public void render(VampireOrbEntity orb,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        float time=orb.tickCount+partial;
        int[] colors=orb.colors();
        int glow=EffectColors.pulse(colors,time/20.0),core=colors[1]<0?scale(colors[0],.12f):colors[1];
        float breath=1+.06f*Mth.sin(time*.25f);
        var camera=entityRenderDispatcher.camera.getPosition();
        var toOrb=new Vector3f((float)(Mth.lerp(partial,orb.xo,orb.getX())-camera.x),(float)(Mth.lerp(partial,orb.yo,orb.getY())-camera.y),(float)(Mth.lerp(partial,orb.zo,orb.getZ())-camera.z));
        pose.pushPose();
        var dark=buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        sphere(dark,pose,.34f*breath,core,.94f,false,toOrb);
        var additive=buffers.getBuffer(RenderType.lightning());
        sphere(additive,pose,.42f*breath,glow,.85f,true,toOrb);
        sphere(additive,pose,.62f*breath,glow,.35f,true,toOrb);
        for(int i=0;i<2;i++){
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(time*(i==0?9:-13)));
            pose.mulPose(Axis.XP.rotationDegrees(i==0?70:-55));
            ring(additive,pose.last().pose(),.55f+.1f*i,.035f,glow,.6f);
            pose.popPose();
        }
        pose.popPose();
        super.render(orb,yaw,partial,pose,buffers,light);
    }
    /** {@code rim}: alpha follows the edge as seen from the camera (additive glow); else solid (lit core). */
    private static void sphere(VertexConsumer buffer,PoseStack pose,float radius,int rgb,float alpha,boolean rim,Vector3f toOrb){
        Matrix4f matrix=pose.last().pose();Matrix3f normals=pose.last().normal();
        float r=EffectColors.red(rgb),g=EffectColors.green(rgb),b=EffectColors.blue(rgb);
        for(int i=0;i<RINGS;i++)for(int j=0;j<SEGMENTS;j++){
            Vector3f[] corner={point(i,j),point(i+1,j),point(i+1,j+1),point(i,j+1)};
            for(var n:corner){
                float a=alpha;
                if(rim){
                    var view=new Vector3f(toOrb).add(n.x*radius,n.y*radius,n.z*radius).normalize();
                    float facing=Math.abs(view.dot(n));
                    a=alpha*(1-facing)*(1-facing);
                }
                if(rim)buffer.vertex(matrix,n.x*radius,n.y*radius,n.z*radius).color(r,g,b,a).endVertex();
                else buffer.vertex(matrix,n.x*radius,n.y*radius,n.z*radius).color(r,g,b,a).uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(LightTexture.FULL_BRIGHT).normal(normals,n.x,n.y,n.z).endVertex();
            }
        }
    }
    private static Vector3f point(int ring,int segment){
        float theta=(float)(Math.PI*ring/RINGS),phi=(float)(Math.PI*2*segment/SEGMENTS);
        return new Vector3f(Mth.sin(theta)*Mth.cos(phi),Mth.cos(theta),Mth.sin(theta)*Mth.sin(phi));
    }
    /** A flat band around the Y axis, seen from both sides. */
    private static void ring(VertexConsumer buffer,Matrix4f matrix,float radius,float width,int rgb,float alpha){
        float r=EffectColors.red(rgb),g=EffectColors.green(rgb),b=EffectColors.blue(rgb);
        int n=32;
        for(int i=0;i<n;i++){
            float a0=(float)(Math.PI*2*i/n),a1=(float)(Math.PI*2*(i+1)/n);
            float x0=Mth.cos(a0),z0=Mth.sin(a0),x1=Mth.cos(a1),z1=Mth.sin(a1);
            float in=radius-width,out=radius+width;
            float[][] quad={{x0*in,z0*in},{x0*out,z0*out},{x1*out,z1*out},{x1*in,z1*in}};
            for(int k=0;k<4;k++)buffer.vertex(matrix,quad[k][0],0,quad[k][1]).color(r,g,b,alpha).endVertex();
            for(int k=3;k>=0;k--)buffer.vertex(matrix,quad[k][0],0,quad[k][1]).color(r,g,b,alpha).endVertex();
        }
    }
    private static int scale(int rgb,float f){
        return Math.round(((rgb>>16)&255)*f)<<16|Math.round(((rgb>>8)&255)*f)<<8|Math.round((rgb&255)*f);
    }
    @Override public ResourceLocation getTextureLocation(VampireOrbEntity orb){return WHITE;}
}
