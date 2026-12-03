package dev.gungang.acoustics.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.gungang.acoustics.AcousticConfig;
import dev.gungang.acoustics.GungangAcoustics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Overwatch-style depth for the corner HUD panels (the player card bottom left, the ammo bottom right): each panel is
 * drawn as if turned toward the middle of the screen, its outer edge nearer (larger) and its inner edge farther
 * (smaller). The panel is drawn flat into an offscreen buffer as usual, then laid onto the screen as one quad in
 * perspective (the GPU divides by w), so text, items and bars follow without the depth-test fighting that drawing
 * each element in perspective causes. Only the look: layout is unchanged. Off with the "hudTilt" option.
 */
@Mod.EventBusSubscriber(modid = GungangAcoustics.ID, value = Dist.CLIENT)
public final class HudTilt {
    /** The outer edge draws (1 + DEPTH) / (1 - DEPTH) times the inner edge's height (about 1.2). */
    private static final float DEPTH = .09f;
    private static final Layer LEFT = new Layer(), RIGHT = new Layer();

    private HudTilt() { }

    public static boolean enabled() { return AcousticConfig.HUD_TILT.get(); }

    /**
     * The bottom-left card: everything until {@link #endLeft} goes to the layer, which is then laid on the screen
     * turned about the given box (in the current pose's coordinates). Returns whether it started.
     */
    public static boolean beginLeft(GuiGraphics g, float left, float top, float right, float bottom) {
        if (!enabled()) return false;
        return LEFT.open(g, tilt(g, left, top, right, bottom, true));
    }

    public static void endLeft(GuiGraphics g, boolean begun) {
        if (!begun) return;
        LEFT.pause(g);
        LEFT.composite();
    }

    /**
     * An overlay drawn in the bottom-right ammo panel. Several overlays draw there (one per weapon kind, and TaCZ's
     * guns): they share one layer, composited once after the HUD.
     */
    public static IGuiOverlay right(IGuiOverlay overlay) {
        return (gui, g, partial, width, height) -> {
            boolean begun = beginRight(g);
            try { overlay.render(gui, g, partial, width, height); }
            finally { endRight(g, begun); }
        };
    }

    static boolean beginRight(GuiGraphics g) {
        if (!enabled()) return false;
        var box = TaczAmmoHud.tiltBox();
        return RIGHT.open(g, tilt(g, box[0], box[1], box[2], box[3], false));
    }

    static void endRight(GuiGraphics g, boolean begun) {
        if (begun) RIGHT.pause(g);
    }

    @SubscribeEvent public static void afterHud(RenderGuiEvent.Post event) {
        RIGHT.composite();
    }

    /** Perspective about the box's centre: w = 1 + s (x - centre), below 1 (nearer, larger) toward the outer edge. */
    private static Matrix4f tilt(GuiGraphics g, float left, float top, float right, float bottom, boolean outerLeft) {
        var pose = g.pose().last().pose();
        Vector4f a = pose.transform(new Vector4f(left, top, 0, 1)), b = pose.transform(new Vector4f(right, bottom, 0, 1));
        float px = (a.x + b.x) / 2, py = (a.y + b.y) / 2, half = Math.max(1, Math.abs(b.x - a.x) / 2);
        float s = (outerLeft ? 1 : -1) * DEPTH / half;
        return new Matrix4f().translation(px, py, 0).mul(new Matrix4f().m03(s)).translate(-px, -py, 0);
    }

    /** A window-sized offscreen buffer collecting one panel (premultiplied colour) and the tilt it is shown with. */
    private static final class Layer {
        private TextureTarget target;
        private Matrix4f tilt;
        /** Holds something not yet laid on the screen (cleared again before the next frame's first draw). */
        private boolean pending;

        boolean open(GuiGraphics g, Matrix4f tilt) {
            g.flush();
            var window = Minecraft.getInstance().getWindow();
            int w = window.getWidth(), h = window.getHeight();
            if (target == null) {
                target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
                target.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
            } else if (target.width != w || target.height != h) target.resize(w, h, Minecraft.ON_OSX);
            if (!pending) target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            this.tilt = tilt;
            pending = true;
            return true;
        }

        void pause(GuiGraphics g) {
            g.flush();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }

        void composite() {
            if (!pending) return;
            pending = false;
            var mc = Minecraft.getInstance();
            var window = mc.getWindow();
            float w = (float) (window.getWidth() / window.getGuiScale()), h = (float) (window.getHeight() / window.getGuiScale());
            var stack = RenderSystem.getModelViewStack();
            stack.pushPose();
            stack.mulPoseMatrix(tilt);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(1, 1, 1, 1);
            var identity = new Matrix4f();
            var b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.vertex(identity, 0, h, 0).uv(0, 0).endVertex();
            b.vertex(identity, w, h, 0).uv(1, 0).endVertex();
            b.vertex(identity, w, 0, 0).uv(1, 1).endVertex();
            b.vertex(identity, 0, 0, 0).uv(0, 1).endVertex();
            BufferUploader.drawWithShader(b.end());
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            stack.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }
}
