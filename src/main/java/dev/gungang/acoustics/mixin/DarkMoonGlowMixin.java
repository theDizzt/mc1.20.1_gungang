package dev.gungang.acoustics.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gungang.acoustics.client.DarkMoonFx;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Render state-colored fog without modifying the sword material. */
@Mixin(ItemRenderer.class)
public abstract class DarkMoonGlowMixin {
    @Unique private boolean gungang$moonOverlay;
    @Shadow public abstract void renderModelLists(BakedModel model,ItemStack stack,int light,int overlay,PoseStack pose,VertexConsumer vertices);
    @Inject(method="renderModelLists",at=@At("RETURN"))
    private void gungang$ready(BakedModel model,ItemStack stack,int light,int overlay,PoseStack pose,VertexConsumer vertices,CallbackInfo ci){
        // State tint is now a narrow blade-edge overlay in DarkMoonMotion;
        // do not issue an additional fog pass from the item renderer.
    }
}
