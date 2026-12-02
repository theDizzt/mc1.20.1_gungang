package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.*;
import dev.gungang.acoustics.server.DarkMoon;
import dev.gungang.acoustics.server.DarkMoonItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Soft moving fog around the original blade; never recolors the sword mesh. */
public final class DarkMoonMist {
    private static final RenderType TYPE=RenderType.entityTranslucent(new ResourceLocation("gungang","textures/effect/moon_fog.png"));
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(8192));
    // The animated renderer supplies the scene's shared buffer to avoid a GPU
    // flush for every visible sword. Vanilla item rendering keeps its fallback.
    private static boolean deferred;
    public static boolean defer(boolean value){boolean previous=deferred;deferred=value;return previous;}
    public static void render(PoseStack pose,ItemStack stack){
        if(deferred||!DarkMoonItem.is(stack))return;
        renderBuffered(pose,stack,BUFFER);
        BUFFER.endBatch(TYPE);
    }
    public static void renderBuffered(PoseStack pose,ItemStack stack,MultiBufferSource buffers){
        if(!DarkMoonItem.is(stack))return;
        int mode=stack.hasTag()?Math.max(0,Math.min(3,stack.getTag().getInt("DarkMoonMode"))):0;
        int color=DarkMoon.COLORS[mode];var mc=Minecraft.getInstance();
        double time=mc.level==null?0:mc.level.getGameTime()+mc.getFrameTime();
        var out=buffers.getBuffer(TYPE);
        for(int i=0;i<9;i++){
            double phase=time*.07+i*1.7;
            float x=.5f+(float)Math.sin(phase)*.16f,y=.7f+i*.23f,z=.5f+(float)Math.cos(phase)*.16f;
            float radius=.25f+(float)Math.sin(phase*.6)*.06f;
            int alpha=mode==DarkMoon.DARK?110:65;
            for(int plane=0;plane<2;plane++){
                point(out,pose,x-radius,y-radius,z,0,1,color,alpha,plane,x);
                point(out,pose,x+radius,y-radius,z,1,1,color,alpha,plane,x);
                point(out,pose,x+radius,y+radius,z,1,0,color,alpha,plane,x);
                point(out,pose,x-radius,y+radius,z,0,0,color,alpha,plane,x);
            }
        }
    }
    private static void point(VertexConsumer out,PoseStack pose,float x,float y,float z,float u,float v,int color,int alpha,int plane,float centreX){
        float px=plane==0?x:centreX,pz=plane==0?z:z+x-centreX;
        out.vertex(pose.last().pose(),px,y,pz).color(color>>16&255,color>>8&255,color&255,alpha).uv(u,v)
            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).normal(pose.last().normal(),0,0,1).endVertex();
    }
    private DarkMoonMist(){}
}
