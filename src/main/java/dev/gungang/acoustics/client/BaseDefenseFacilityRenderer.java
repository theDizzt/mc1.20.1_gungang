package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gungang.acoustics.server.BaseDefenseFacility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;

/** Small block-built models match the structure collision volumes without an external asset dependency. */
public final class BaseDefenseFacilityRenderer extends EntityRenderer<BaseDefenseFacility> {
    public BaseDefenseFacilityRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=.5f;}
    @Override public ResourceLocation getTextureLocation(BaseDefenseFacility entity){return TextureAtlas.LOCATION_BLOCKS;}
    private void block(PoseStack pose,MultiBufferSource buffers,int light,Block block,double x,double y,double z,float sx,float sy,float sz){
        pose.pushPose();pose.translate(x,y,z);pose.scale(sx,sy,sz);Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(),pose,buffers,light,OverlayTexture.NO_OVERLAY);pose.popPose();
    }
    /** Damage as vanilla block-breaking cracks (stages 0-9) over the construction block, instead of a health bar. */
    private static void cracks(BaseDefenseFacility entity,PoseStack pose,MultiBufferSource buffers){
        float max=entity.getMaxHealth(),share=max<=0?1:Math.max(0,Math.min(1,entity.getHealth()/max));
        if(share>=.999f)return;
        int stage=Math.max(0,Math.min(9,(int)((1-share)*10)));
        pose.pushPose();pose.translate(-.5,0,-.5);
        var last=pose.last();
        var consumer=new com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator(buffers.getBuffer(net.minecraft.client.resources.model.ModelBakery.DESTROY_TYPES.get(stage)),last.pose(),last.normal(),1f);
        var mc=Minecraft.getInstance();
        mc.getBlockRenderer().renderBreakingTexture(Blocks.IRON_BLOCK.defaultBlockState(),entity.blockPosition(),mc.level,pose,consumer);
        pose.popPose();
    }
    @Override public void render(BaseDefenseFacility entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-entity.getYRot()));
        if(entity.construction()){block(pose,buffers,light,Blocks.IRON_BLOCK,-.5,0,-.5,1,1,1);cracks(entity,pose,buffers);}
        else switch(entity.kind()){
            case WALL->{block(pose,buffers,light,Blocks.POLISHED_DEEPSLATE,-.5,0,-.5,1,1,1);block(pose,buffers,light,Blocks.SMOOTH_SANDSTONE,-.5,1,-.5,1,1,1);}
            case TURRET->{block(pose,buffers,light,Blocks.IRON_BLOCK,-.5,0,-.5,1,.35f,1);block(pose,buffers,light,Blocks.POLISHED_DEEPSLATE,-.25,.35,-.25,.5f,.5f,.5f);block(pose,buffers,light,Blocks.OBSERVER,-.35,.85,-.35,.7f,.4f,.7f);block(pose,buffers,light,Blocks.BLACK_CONCRETE,-.1,.95,-.5,.2f,.2f,.55f);}
            case SUPPLY->{if(entity.cargo()){block(pose,buffers,light,Blocks.CHEST,-.5,0,-.5,1,1,1);break;}block(pose,buffers,light,Blocks.BARREL,-.5,0,-.5,1,1,1);block(pose,buffers,light,Blocks.GREEN_CONCRETE,-.5,1,-.5,1,.25f,1);block(pose,buffers,light,Blocks.WHITE_CONCRETE,-.1,1.251,-.4,.2f,.01f,.8f);block(pose,buffers,light,Blocks.WHITE_CONCRETE,-.4,1.251,-.1,.8f,.01f,.2f);}
        }
        pose.popPose();super.render(entity,yaw,partial,pose,buffers,light);
    }
}
