package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gungang.acoustics.server.VoltaicCoilEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;

/**
 * 43 coil: the vanilla lightning rod (4 px wide, 16 px tall) stretched to 1 × 1.25 × 1 blocks, so its round top becomes
 * a block-wide knob the currents join. Charged, it glows at full brightness.
 */
public final class VoltaicCoilRenderer extends EntityRenderer<VoltaicCoilEntity> {
    private static final float WIDE=16/4f;
    public VoltaicCoilRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=.4f;}
    @Override public void render(VoltaicCoilEntity coil,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var mc=net.minecraft.client.Minecraft.getInstance();
        boolean charged=coil.chargeLeft(partial)>0;
        var state=Blocks.LIGHTNING_ROD.defaultBlockState().setValue(LightningRodBlock.FACING,Direction.UP).setValue(LightningRodBlock.POWERED,charged);
        pose.pushPose();
        pose.scale(WIDE,VoltaicCoilEntity.HEIGHT,WIDE);
        pose.translate(-.5,0,-.5);
        mc.getBlockRenderer().renderSingleBlock(state,pose,buffers,charged?LightTexture.FULL_BRIGHT:light,OverlayTexture.NO_OVERLAY,
                net.minecraftforge.client.model.data.ModelData.EMPTY,null);
        pose.popPose();
        super.render(coil,yaw,partial,pose,buffers,light);
    }
    @Override public ResourceLocation getTextureLocation(VoltaicCoilEntity coil){return InventoryMenu.BLOCK_ATLAS;}
}
