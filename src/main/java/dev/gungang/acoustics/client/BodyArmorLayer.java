package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.gungang.acoustics.server.GadgetItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Secondary 60 is worn on the torso, using the same synced equipment as the jetpack. */
public final class BodyArmorLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    public BodyArmorLayer(RenderLayerParent<T, M> parent) { super(parent); }

    private static ItemStack worn(LivingEntity entity) {
        if (entity.getOffhandItem().is(GadgetItems.BODY_ARMOR.get())) return entity.getOffhandItem();
        if (entity.getMainHandItem().is(GadgetItems.BODY_ARMOR.get())) return entity.getMainHandItem();
        return ItemStack.EMPTY;
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity,
                                 float swing, float amount, float partial, float age, float yaw, float pitch) {
        ItemStack stack = worn(entity);
        if (stack.isEmpty() || entity.isInvisible() || !getParentModel().body.visible) return;
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        // Imported neck pivot is the item centre. Y points up in the GLB; the front is -Z.
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        // Keep the inner plate faces clear of the skin and jacket layer.
        pose.scale(1.04f, 1.0f, 1.08f);
        Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack, ItemDisplayContext.NONE, false,
                pose, buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId());
        pose.popPose();
    }
}
