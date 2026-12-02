package dev.gungang.acoustics.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Recolour the Z-150 pack texture without changing other guns or the installed pack. */
public final class CryoVisuals {
    private static final ResourceLocation TEXTURE = new ResourceLocation("gungang_acoustics", "dynamic/cryo_gun");
    private static ResourceLocation source;
    private static boolean ready;

    public static void reload(ResourceManager resources) {
        source = null;
        ready = false;
    }

    public static ResourceLocation texture(ResourceLocation original) {
        if (original == null) return null;
        if (original.equals(source)) return ready ? TEXTURE : original;
        source = original;
        ready = false;
        var mc = Minecraft.getInstance();
        // TaCZ versions may expose the short gun texture ID or the full resource path.
        ResourceLocation resource = original;
        if (mc.getResourceManager().getResource(resource).isEmpty()) {
            String path = original.getPath();
            if (!path.startsWith("textures/")) path = "textures/" + path;
            if (!path.endsWith(".png")) path += ".png";
            resource = new ResourceLocation(original.getNamespace(), path);
        }
        try (var stream = mc.getResourceManager().open(resource)) {
            NativeImage pixels = NativeImage.read(stream);
            try {
                for (int y = 0; y < pixels.getHeight(); y++) {
                    for (int x = 0; x < pixels.getWidth(); x++) {
                        int pixel = pixels.getPixelRGBA(x, y);
                        int r = pixel & 255, g = (pixel >>> 8) & 255, b = (pixel >>> 16) & 255;
                        // Warm saturated paint/emission becomes light blue. Keep neutral metal,
                        // alpha and the original brightness/shading, including pale yellow lights.
                        if (r > b + 12 && g > b + 6 && r >= g * .85f) {
                            int brightness = Math.max(r, g);
                            int red = Math.round(brightness * .40f);
                            int green = Math.round(brightness * .82f);
                            pixels.setPixelRGBA(x, y, (pixel & 0xff000000) | (brightness << 16) | (green << 8) | red);
                        }
                    }
                }
            } catch (RuntimeException failure) {
                pixels.close();
                throw failure;
            }
            mc.getTextureManager().register(TEXTURE, new DynamicTexture(pixels));
            ready = true;
        } catch (java.io.IOException | RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().warn("[GunGang] Could not recolour the Z-150 texture {}", original, failure);
        }
        return ready ? TEXTURE : original;
    }

    private CryoVisuals() {}
}
