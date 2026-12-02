package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.gungang.acoustics.server.DefenseCorpse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** 기지방어 fallen teammate: a pale mannequin in the player's skin, lying on its back, arms out, with the name above. */
public final class DefenseCorpseRenderer extends EntityRenderer<DefenseCorpse> {
    private final PlayerModel<DefenseCorpse> wide,slim;
    public DefenseCorpseRenderer(EntityRendererProvider.Context context){
        super(context);
        wide=new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER),false);
        slim=new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM),true);
        shadowRadius=.4f;
    }
    @Override public void render(DefenseCorpse corpse,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var info=corpse.owner()==null||Minecraft.getInstance().getConnection()==null?null:Minecraft.getInstance().getConnection().getPlayerInfo(corpse.owner());
        boolean thin=info!=null?"slim".equals(info.getModelName()):corpse.owner()!=null&&"slim".equals(DefaultPlayerSkin.getSkinModelName(corpse.owner()));
        var model=thin?slim:wide;
        pose.pushPose();
        // Lie on the back along the facing, head toward where the player looked, a little above the floor.
        pose.translate(0,.13,0);
        pose.mulPose(Axis.YP.rotationDegrees(180-corpse.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.translate(0,-.9,0);
        pose.scale(-1,-1,1);pose.translate(0,-1.501,0);
        model.young=false;model.crouching=false;model.riding=false;
        model.setupAnim(corpse,0,0,0,0,0);
        model.leftArm.zRot=-.35f;model.rightArm.zRot=.35f;model.leftLeg.zRot=-.08f;model.rightLeg.zRot=.08f;
        model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
        // Pale and slightly see-through: a mannequin, not a living player.
        model.renderToBuffer(pose,buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(corpse))),light,OverlayTexture.NO_OVERLAY,.72f,.72f,.78f,.85f);
        pose.popPose();
        super.render(corpse,yaw,partial,pose,buffers,light);
    }
    @Override public ResourceLocation getTextureLocation(DefenseCorpse corpse){
        var connection=Minecraft.getInstance().getConnection();
        var info=connection==null||corpse.owner()==null?null:connection.getPlayerInfo(corpse.owner());
        return info!=null?info.getSkinLocation():corpse.owner()!=null?DefaultPlayerSkin.getDefaultSkin(corpse.owner()):DefaultPlayerSkin.getDefaultSkin();
    }
}
