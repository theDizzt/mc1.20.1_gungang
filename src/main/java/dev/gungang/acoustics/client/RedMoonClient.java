package dev.gungang.acoustics.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.gungang.acoustics.GungangAcoustics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 기지방어 [11] 붉은 달: while it is this round's mission, a large blood-red full moon hangs high in the east, wrapped
 * in a red halo, and the fog takes a red cast.
 */
@Mod.EventBusSubscriber(modid=GungangAcoustics.ID,value=Dist.CLIENT)
public final class RedMoonClient {
    private static final ResourceLocation MOON=new ResourceLocation("minecraft","textures/environment/moon_phases.png");
    /** Height above the eastern horizon, degrees; distance and half size of the disc in sky units (vanilla moon: 20). */
    private static final float ELEVATION=38,DISTANCE=100,SIZE=24;

    static boolean active(){
        var state=MatchHud.state();
        if(!"BASE_DEFENSE".equals(MatchHud.gateRule())||state==null||state.defense()==null||state.defense().resting()||state.defense().missions()==null)return false;
        return state.defense().missions().stream().anyMatch(m->m.id().equals("red_moon")&&!m.done()&&!m.failed());
    }
    @SubscribeEvent public static void sky(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY||!active())return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        float time=(mc.level.getGameTime()+event.getPartialTick())/20f;
        // Direction to the moon: east (+X) raised by ELEVATION; the disc faces the viewer.
        double el=Math.toRadians(ELEVATION);
        var dir=new Vector3f((float)Math.cos(el),(float)Math.sin(el),0).normalize();
        var right=new Vector3f(0,0,1);
        var up=new Vector3f(dir).cross(right).negate().normalize();
        var center=new Vector3f(dir).mul(DISTANCE);
        var matrix=event.getPoseStack().last().pose();
        RenderSystem.depthMask(false);RenderSystem.enableBlend();
        // Halo: additive, fading out from the disc, breathing slowly.
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        float pulse=.85f+.15f*(float)Math.sin(time*.8);
        halo(matrix,center,right,up,SIZE*3.2f,.5f*pulse);
        halo(matrix,center,right,up,SIZE*1.6f,.6f*pulse);
        // The full moon (first phase of the vanilla sheet), dyed blood red.
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.setShaderTexture(0,MOON);
        var buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        float r=1f,g=.18f,b=.12f;
        corner(buffer,matrix,center,right,up,-SIZE,-SIZE).uv(0,.5f).color(r,g,b,1f).endVertex();
        corner(buffer,matrix,center,right,up,SIZE,-SIZE).uv(.25f,.5f).color(r,g,b,1f).endVertex();
        corner(buffer,matrix,center,right,up,SIZE,SIZE).uv(.25f,0).color(r,g,b,1f).endVertex();
        corner(buffer,matrix,center,right,up,-SIZE,SIZE).uv(0,0).color(r,g,b,1f).endVertex();
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.disableBlend();RenderSystem.depthMask(true);
    }
    private static void halo(Matrix4f matrix,Vector3f center,Vector3f right,Vector3f up,float radius,float alpha){
        var buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);
        buffer.vertex(matrix,center.x,center.y,center.z).color(1f,.12f,.08f,alpha).endVertex();
        for(int i=0;i<=32;i++){
            double a=i*Math.PI*2/32;
            corner(buffer,matrix,center,right,up,(float)Math.cos(a)*radius,(float)Math.sin(a)*radius).color(.6f,0f,0f,0f).endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());
    }
    private static VertexConsumer corner(BufferBuilder buffer,Matrix4f matrix,Vector3f center,Vector3f right,Vector3f up,float x,float y){
        return buffer.vertex(matrix,center.x+right.x*x+up.x*y,center.y+right.y*x+up.y*y,center.z+right.z*x+up.z*y);
    }
    /** A red cast on fog and the horizon. */
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor event){
        if(!active())return;
        event.setRed(Math.min(1,event.getRed()*.7f+.22f));event.setGreen(event.getGreen()*.45f);event.setBlue(event.getBlue()*.45f);
    }
    private RedMoonClient(){}
}
