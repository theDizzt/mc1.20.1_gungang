package dev.gungang.acoustics.client;
import dev.gungang.acoustics.server.BroadcastTowerBlock;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
public final class BroadcastTowerRenderer implements BlockEntityRenderer<BroadcastTowerBlock.Tower> {
    private static final float[][] COLORS={{1,.05f,.05f},{.1f,1,.1f},{1,1,.05f},{.65f,.1f,1}};
    public BroadcastTowerRenderer(BlockEntityRendererProvider.Context context){}
    @Override public void render(BroadcastTowerBlock.Tower tower,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        if(tower.health<=0||tower.getLevel()==null)return;
        BeaconRenderer.renderBeaconBeam(pose,buffers,new net.minecraft.resources.ResourceLocation("minecraft","textures/entity/beacon_beam.png"),partial,1,tower.getLevel().getGameTime(),0,256,COLORS[Math.floorMod(tower.index,4)],.2f,.25f);
    }
    @Override public boolean shouldRenderOffScreen(BroadcastTowerBlock.Tower tower){return true;}
    @Override public int getViewDistance(){return 256;}
}
