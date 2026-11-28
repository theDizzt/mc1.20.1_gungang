package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.BaseDefenseSoldier;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;

public final class BaseDefenseSoldierRenderer extends HumanoidMobRenderer<BaseDefenseSoldier,HumanoidModel<BaseDefenseSoldier>> {
    public BaseDefenseSoldierRenderer(EntityRendererProvider.Context context){super(context,new HumanoidModel<BaseDefenseSoldier>(context.bakeLayer(ModelLayers.ZOMBIE)){
        @Override public void setupAnim(BaseDefenseSoldier entity,float limbSwing,float limbSwingAmount,float age,float yaw,float pitch){
            super.setupAnim(entity,limbSwing,limbSwingAmount,age,yaw,pitch);
            net.minecraft.client.model.AnimationUtils.animateZombieArms(leftArm,rightArm,true,attackTime,age);
        }
    },.5f);}
    @Override public ResourceLocation getTextureLocation(BaseDefenseSoldier entity){return new ResourceLocation("minecraft","textures/entity/zombie/zombie.png");}
}
