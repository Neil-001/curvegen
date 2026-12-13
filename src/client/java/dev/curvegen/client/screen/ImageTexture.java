package dev.curvegen.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** A texture registered under {@code id} whose pixels the mod draws and uploads itself. */
final class ImageTexture implements AutoCloseable {
    private final Identifier id;
    private final NativeImage pixels;
    private final TextureResources gpu;

    ImageTexture(Identifier id, int width, int height) {
        this.id = id;
        pixels = new NativeImage(width, height, false);
        gpu = TextureResources.from2dImage(id::toString, pixels);
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(gpu));
    }

    NativeImage pixels() { return pixels; }

    void upload() { pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), gpu.texture()); }

    /** The texture manager leaves an external texture's resources to their owner, so this closes them too. */
    @Override
    public void close() {
        Minecraft.getInstance().getTextureManager().release(id);
        gpu.close();
        pixels.close();
    }
}
