package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.*;
import dev.gungang.acoustics.server.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The 39 toe's trail of spikes, drawn as crystal shards: each a six-sided spike, dark at the root and white-hot at the
 * tip, with a little lean, twist and height of its own (from its position, so it keeps its shape), inside a breathing
 * glow shell, over a pool of light on the ground. A wave of light runs along the trail from the owner to the tail.
 * Colour slot 1 colours the trail, slot 2 the critical spikes of the last blocks (taller, brighter, sparking).
 * Only the look: where spikes stand and what they hit is the server's ({@link ToeTrailEntity}).
 */
public final class ToeTrailRenderer extends EntityRenderer<ToeTrailEntity> {
    private static final ResourceLocation WHITE=new ResourceLocation("gungang","textures/entity/white.png");
    private static final ResourceLocation GLOW=new ResourceLocation("gungang","textures/effect/soft_glow.png");
    private static final int SIDES=6;
    /** Critical spikes stand this much taller and their glow this much stronger. */
    private static final float CRITICAL_HEIGHT=1.25f,CRITICAL_GLOW=1.6f;

    public ToeTrailRenderer(EntityRendererProvider.Context context){super(context);}
    @Override public ResourceLocation getTextureLocation(ToeTrailEntity e){return WHITE;}

    @Override public void render(ToeTrailEntity e,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var data=e.shape();int[] points=data.getIntArray("Points");if(points.length==0||!data.hasUUID("Owner"))return;
        int[] colors=EffectColors.client(data.getUUID("Owner"),"toe");
        int normal=colors[0],critical=colors[1]<0?EffectColors.effect("toe").second():colors[1];
        int[] criticalFlags=data.getIntArray("CriticalFlags");
        int count=points.length/3,criticalTail=data.getInt("Critical");
        float radius=data.getFloat("Width")/2,height=data.getFloat("Height");
        double seconds=(e.tickCount+partial)/20.0;
        pose.pushPose();
        // Shape coordinates have their own snapshot origin, independent of interpolated entity movement.
        double x=e.xOld+(e.getX()-e.xOld)*partial,y=e.yOld+(e.getY()-e.yOld)*partial,z=e.zOld+(e.getZ()-e.zOld)*partial;
        pose.translate(data.getDouble("X")-x,data.getDouble("Y")-y,data.getDouble("Z")-z);
        var matrix=pose.last().pose();var normals=pose.last().normal();
        // One buffer at a time: the entity buffer source shares a builder between these render types, so switching
        // mid-spike would end the one being filled. Three passes over the same per-spike shapes.
        for(int pass=0;pass<3;pass++){
            var out=buffers.getBuffer(pass==0?RenderType.entityCutoutNoCull(WHITE):pass==1?RenderType.lightning():RenderType.eyes(GLOW));
            for(int i=0;i<count;i++){
                float px=points[i*3]/64f,py=points[i*3+1]/64f,pz=points[i*3+2]/64f;
                boolean crit=i<criticalFlags.length?criticalFlags[i]!=0:i>=count-criticalTail;
                int color=crit?critical:normal;
                // Each spike's own shape, fixed by where it stands.
                long seed=(points[i*3]*73856093L)^(points[i*3+2]*19349663L)^(points[i*3+1]*83492791L);
                float r1=unit(seed),r2=unit(seed>>>13),r3=unit(seed>>>27),r4=unit(seed>>>41);
                float tall=height*(.82f+.36f*r1)*(crit?CRITICAL_HEIGHT:1);
                float width=radius*(.85f+.3f*r2);
                float twist=(float)(r3*Math.PI*2);
                float leanX=(r4-.5f)*.22f*tall,leanZ=(unit(seed>>>7)-.5f)*.22f*tall;
                // Light runs down the trail from the owner; criticals flicker on their own beat.
                float wave=(float)Math.max(0,Math.sin(seconds*5-i*.35));wave=wave*wave*wave;
                float flicker=crit?.75f+.25f*(float)Math.sin(seconds*13+r1*20):1;
                switch(pass){
                    case 0->spike(out,matrix,normals,px,py,pz,width,tall,twist,leanX,leanZ,color,wave*.6f*flicker);
                    case 1->glowShell(out,matrix,px,py,pz,width*1.55f,tall*1.12f,twist,leanX,leanZ,color,(.18f+.32f*wave)*(crit?CRITICAL_GLOW:1)*flicker);
                    default->groundPool(out,matrix,normals,px,py+.02f,pz,width*2.6f*(crit?1.3f:1),color,(.35f+.35f*wave)*(crit?1.4f:1));
                }
            }
        }
        pose.popPose();
        particles(e,points,count,criticalFlags,criticalTail,normal,critical,height);
    }

    /** A six-sided shard: dark root, saturated body, white-hot tip; alternate facets lit and shaded. */
    private static void spike(VertexConsumer out,Matrix4f matrix,Matrix3f normals,float x,float y,float z,float radius,float height,
                              float twist,float leanX,float leanZ,int color,float flash){
        int root=scale(color,.28f),tip=blend(color,0xFFFFFF,.55f+.4f*flash);
        float tx=x+leanX,ty=y+height,tz=z+leanZ;
        // A waist a third of the way up gives the shard a crystal's facets rather than a cone's.
        float waistY=y+height*.32f,waistR=radius*.78f;
        for(int s=0;s<SIDES;s++){
            double a0=twist+s*Math.PI*2/SIDES,a1=twist+(s+1)*Math.PI*2/SIDES;
            float c0=(float)Math.cos(a0),s0=(float)Math.sin(a0),c1=(float)Math.cos(a1),s1=(float)Math.sin(a1);
            float facet=s%2==0?1:.72f;
            int body=scale(blend(color,0xFFFFFF,.12f+.5f*flash),facet),dark=scale(root,facet);
            float wl=.32f;
            // Root ring to waist.
            quad(out,matrix,normals,
                    x+c0*radius,y,z+s0*radius,dark, x+c1*radius,y,z+s1*radius,dark,
                    x+leanX*wl+c1*waistR,waistY,z+leanZ*wl+s1*waistR,body, x+leanX*wl+c0*waistR,waistY,z+leanZ*wl+s0*waistR,body,
                    (c0+c1)/2,.2f,(s0+s1)/2);
            // Waist to tip.
            quad(out,matrix,normals,
                    x+leanX*wl+c0*waistR,waistY,z+leanZ*wl+s0*waistR,body, x+leanX*wl+c1*waistR,waistY,z+leanZ*wl+s1*waistR,body,
                    tx,ty,tz,scale(tip,facet), tx,ty,tz,scale(tip,facet),
                    (c0+c1)/2,.45f,(s0+s1)/2);
        }
    }
    /** The same shard, larger and additive: a halo that brightens with the passing light. */
    private static void glowShell(VertexConsumer out,Matrix4f matrix,float x,float y,float z,float radius,float height,float twist,
                                  float leanX,float leanZ,int color,float strength){
        int base=scale(color,strength),tip=scale(blend(color,0xFFFFFF,.35f),strength*.6f);
        for(int s=0;s<SIDES;s++){
            double a0=twist+s*Math.PI*2/SIDES,a1=twist+(s+1)*Math.PI*2/SIDES;
            float c0=(float)Math.cos(a0),s0=(float)Math.sin(a0),c1=(float)Math.cos(a1),s1=(float)Math.sin(a1);
            additive(out,matrix,x+c0*radius,y,z+s0*radius,base);additive(out,matrix,x+c1*radius,y,z+s1*radius,base);
            additive(out,matrix,x+leanX,y+height,z+leanZ,tip);additive(out,matrix,x+leanX,y+height,z+leanZ,tip);
        }
    }
    /** A soft pool of light on the ground around the root, as if the spike burst out of it. */
    private static void groundPool(VertexConsumer out,Matrix4f matrix,Matrix3f normals,float x,float y,float z,float size,int color,float strength){
        int tint=scale(color,Math.min(1,strength));
        float r=(tint>>16&255)/255f,g=(tint>>8&255)/255f,b=(tint&255)/255f;
        float[][] corners={{-size,-size,0,0},{-size,size,0,1},{size,size,1,1},{size,-size,1,0}};
        for(var c:corners)out.vertex(matrix,x+c[0],y,z+c[1]).color(r,g,b,1).uv(c[2],c[3]).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normals,0,1,0).endVertex();
    }
    /** Motes drift up from the spikes; critical spikes throw an occasional spark. Once per game tick. */
    private static void particles(ToeTrailEntity e,int[] points,int count,int[] criticalFlags,int criticalTail,int normal,int critical,float height){
        if(e.lastParticleTick==e.tickCount)return;
        e.lastParticleTick=e.tickCount;
        var level=e.level();var random=level.random;
        double ox=e.shape().getDouble("X"),oy=e.shape().getDouble("Y"),oz=e.shape().getDouble("Z");
        int motes=Math.min(3,1+count/40);
        for(int n=0;n<motes;n++){
            int i=random.nextInt(count);
            boolean crit=i<criticalFlags.length?criticalFlags[i]!=0:i>=count-criticalTail;
            double px=ox+points[i*3]/64.0,py=oy+points[i*3+1]/64.0+height*random.nextFloat(),pz=oz+points[i*3+2]/64.0;
            level.addParticle(new DustParticleOptions(EffectColors.vector(crit?critical:normal),.55f+.35f*random.nextFloat()),px,py,pz,0,.03,0);
            if(crit&&random.nextInt(3)==0)level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,px,py+height*.5,pz,
                    (random.nextDouble()-.5)*.15,.12,(random.nextDouble()-.5)*.15);
        }
    }

    private static void quad(VertexConsumer out,Matrix4f matrix,Matrix3f normals,
                             float x0,float y0,float z0,int c0,float x1,float y1,float z1,int c1,
                             float x2,float y2,float z2,int c2,float x3,float y3,float z3,int c3,float nx,float ny,float nz){
        solid(out,matrix,normals,x0,y0,z0,c0,nx,ny,nz);solid(out,matrix,normals,x1,y1,z1,c1,nx,ny,nz);
        solid(out,matrix,normals,x2,y2,z2,c2,nx,ny,nz);solid(out,matrix,normals,x3,y3,z3,c3,nx,ny,nz);
    }
    private static void solid(VertexConsumer out,Matrix4f matrix,Matrix3f normals,float x,float y,float z,int color,float nx,float ny,float nz){
        out.vertex(matrix,x,y,z).color(color>>16&255,color>>8&255,color&255,255).uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normals,nx,ny,nz).endVertex();
    }
    private static void additive(VertexConsumer out,Matrix4f matrix,float x,float y,float z,int color){
        out.vertex(matrix,x,y,z).color(color>>16&255,color>>8&255,color&255,255).endVertex();
    }
    private static float unit(long bits){return (bits&0xFFFF)/65535f;}
    private static int scale(int rgb,float f){
        return Math.min(255,(int)((rgb>>16&255)*f))<<16|Math.min(255,(int)((rgb>>8&255)*f))<<8|Math.min(255,(int)((rgb&255)*f));
    }
    private static int blend(int a,int b,float t){
        t=Math.max(0,Math.min(1,t));
        return (int)((a>>16&255)+((b>>16&255)-(a>>16&255))*t)<<16|(int)((a>>8&255)+((b>>8&255)-(a>>8&255))*t)<<8|(int)((a&255)+((b&255)-(a&255))*t);
    }
}
