package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.gungang.acoustics.server.VampireKnifeEntity;
import java.util.ArrayList;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/**
 * A flying 38 vampire knife: the dagger model ({@code models/item/vampire_dagger.json}) flies tip first, full-bright,
 * trailing a crimson light ribbon in the thrower's "vampire_knives" colours (a wide glow and a pale core).
 */
public final class VampireKnifeRenderer extends EntityRenderer<VampireKnifeEntity> {
    private static final float SCALE=.75f,WIDTH=.13f,CORE=.04f;
    /** Beyond this distance (blocks) a knife is a pixel or two: only its light trail is drawn, not the dagger mesh. */
    private static final double MESH_DISTANCE=24;
    private final ItemRenderer items;
    public VampireKnifeRenderer(EntityRendererProvider.Context context){super(context);items=context.getItemRenderer();}
    @Override public void render(VampireKnifeEntity knife,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        trail(knife,partial,pose,buffers);
        if(entityRenderDispatcher.distanceToSqr(knife)>MESH_DISTANCE*MESH_DISTANCE)return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partial,knife.yRotO,knife.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial,knife.xRotO,knife.getXRot())));
        // The dagger points +Y: lay it along the flight (+Z here) and let it roll slowly about its blade.
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.mulPose(Axis.YP.rotationDegrees((knife.tickCount+partial)*18));
        pose.scale(SCALE,SCALE,SCALE);
        items.renderStatic(knife.getItem(),ItemDisplayContext.FIXED,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,pose,buffers,knife.level(),knife.getId());
        pose.popPose();
        super.render(knife,yaw,partial,pose,buffers,light);
    }
    private void trail(VampireKnifeEntity knife,float partial,PoseStack pose,MultiBufferSource buffers){
        if(knife.trail.size()<2)return;
        var origin=new Vec3(Mth.lerp(partial,knife.xo,knife.getX()),Mth.lerp(partial,knife.yo,knife.getY()),Mth.lerp(partial,knife.zo,knife.getZ()));
        var points=new ArrayList<Vec3>();points.add(origin);
        boolean first=true;
        for(var point:knife.trail){if(first){first=false;continue;}points.add(point);}
        var camera=entityRenderDispatcher.camera.getPosition();
        var buffer=buffers.getBuffer(RenderType.lightning());
        var matrix=pose.last().pose();
        int[] colors=knife.colors();
        ShurikenRenderer.ribbon(buffer,matrix,points,origin,camera,WIDTH,colors,0,.7f);
        ShurikenRenderer.ribbon(buffer,matrix,points,origin,camera,CORE,colors,.45f,.85f);
    }
    @Override public ResourceLocation getTextureLocation(VampireKnifeEntity entity){return TextureAtlas.LOCATION_BLOCKS;}
}
