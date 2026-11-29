package dev.gungang.acoustics.client;
import dev.gungang.acoustics.server.BaseDefenseArrow;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
public final class BaseDefenseArrowRenderer extends ArrowRenderer<BaseDefenseArrow> {
    public BaseDefenseArrowRenderer(EntityRendererProvider.Context context){super(context);}
    @Override public ResourceLocation getTextureLocation(BaseDefenseArrow entity){return new ResourceLocation("minecraft","textures/entity/projectiles/arrow.png");}
}
