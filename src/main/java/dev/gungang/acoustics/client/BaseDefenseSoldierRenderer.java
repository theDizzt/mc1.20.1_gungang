package dev.gungang.acoustics.client;

import dev.gungang.acoustics.server.BaseDefenseSoldier;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;

public final class BaseDefenseSoldierRenderer extends HumanoidMobRenderer<BaseDefenseSoldier,HumanoidModel<BaseDefenseSoldier>> {
    public BaseDefenseSoldierRenderer(EntityRendererProvider.Context context){super(context,new net.minecraft.client.model.PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER),false),.5f);}
    @Override public ResourceLocation getTextureLocation(BaseDefenseSoldier entity){return new ResourceLocation("minecraft","textures/entity/player/wide/steve.png");}
}
