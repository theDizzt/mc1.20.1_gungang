package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.*;
import dev.gungang.acoustics.server.DarkMoon;
import dev.gungang.acoustics.server.DarkMoonItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.ItemStack;

/** Alpha blending preserves the void-black outline; emissive overlays ignore world light. */
public final class DarkMoonFx extends RenderType {
    public static final RenderType SURFACE=create("gungang_moon_surface",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,262144,false,true,
        CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    private static final RenderType GLOW=create("gungang_moon_ready",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,262144,false,true,
        CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).setLayeringState(VIEW_OFFSET_Z_LAYERING).createCompositeState(false));
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(262144));
    private DarkMoonFx(String name,VertexFormat format,VertexFormat.Mode mode,int size,boolean crumbling,boolean sorted,Runnable setup,Runnable clear){super(name,format,mode,size,crumbling,sorted,setup,clear);}
    public static boolean ready(ItemStack stack){return DarkMoonItem.is(stack)&&stack.hasTag()&&stack.getTag().getBoolean("DarkMoonReady");}
    public static VertexConsumer glow(ItemStack stack){
        int mode=Math.max(0,Math.min(3,stack.getTag().getInt("DarkMoonMode"))),color=DarkMoon.COLORS[mode];
        var mc=Minecraft.getInstance();double time=mc.level==null?0:mc.level.getGameTime()+mc.getFrameTime();
        int alpha=100+(int)(35*Math.sin(time*.4));return new Solid(BUFFER.getBuffer(GLOW),color,alpha);
    }
    public static void flush(){BUFFER.endBatch();}
    private static final class Solid implements VertexConsumer {
        private final VertexConsumer target;private final int color,alpha;
        Solid(VertexConsumer target,int color,int alpha){this.target=target;this.color=color;this.alpha=alpha;}
        @Override public VertexConsumer vertex(double x,double y,double z){target.vertex(x,y,z);return this;}
        @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer uv(float u,float v){return this;}
        @Override public VertexConsumer overlayCoords(int u,int v){return this;}
        @Override public VertexConsumer uv2(int u,int v){return this;}
        @Override public VertexConsumer normal(float x,float y,float z){return this;}
        @Override public void endVertex(){target.color(color>>16&255,color>>8&255,color&255,alpha).endVertex();}
        @Override public void defaultColor(int r,int g,int b,int a){}
        @Override public void unsetDefaultColor(){}
    }
}
