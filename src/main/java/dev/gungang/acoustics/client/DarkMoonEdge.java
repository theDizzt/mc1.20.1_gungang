package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.*;
import dev.gungang.acoustics.server.DarkMoon;
import net.minecraft.client.renderer.MultiBufferSource;

/** Thin state-colored bands following the original blade silhouette, without fog or another mesh pass. */
public final class DarkMoonEdge {
    // Y, left X, right X, front/back depth, measured from the original OBJ around its grip.
    private static final float[][] PROFILE={
        {.4721f,-.236f,.2337f,.041f},{.6162f,-.1421f,.133f,.022f},
        {.7604f,-.1282f,.1193f,.022f},{.9046f,-.1237f,.1102f,.022f},
        {1.0488f,-.1192f,.1008f,.023f},{1.1929f,-.1145f,.0962f,.022f},
        {1.3371f,-.1145f,.087f,.022f},{1.4812f,-.1099f,.0871f,.022f},
        {1.6254f,-.1053f,.078f,.023f},{1.7696f,-.1055f,.0733f,.022f},
        {1.9138f,-.0872f,.0551f,.022f},{2.0579f,-.0597f,.0185f,.022f},
        {2.125f,-.025f,-.025f,.012f}};
    public static void render(PoseStack stack,MultiBufferSource buffers,int mode){
        int color=DarkMoon.COLORS[Math.max(0,Math.min(3,mode))];
        var out=buffers.getBuffer(DarkMoonFx.SURFACE);
        for(int i=1;i<PROFILE.length;i++)for(int edge=1;edge<=2;edge++)for(int side=-1;side<=1;side+=2){
            float[] a=PROFILE[i-1],b=PROFILE[i];float width=edge==1?.009f:-.009f;
            point(out,stack,a[edge],a[0],side*a[3],color);
            point(out,stack,b[edge],b[0],side*b[3],color);
            point(out,stack,b[edge]+width,b[0],side*b[3],color);
            point(out,stack,a[edge]+width,a[0],side*a[3],color);
        }
    }
    private static void point(VertexConsumer out,PoseStack stack,float x,float y,float z,int color){
        out.vertex(stack.last().pose(),x,y,z).color(color>>16&255,color>>8&255,color&255,230).endVertex();
    }
    private DarkMoonEdge(){}
}
