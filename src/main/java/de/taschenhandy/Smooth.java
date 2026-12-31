package de.taschenhandy;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.util.function.Supplier;

/** Textur mit weicher (linearer) Skalierung statt harter Pixel. */
final class Smooth extends DynamicTexture {
    Smooth(Supplier<String> name, NativeImage image) {
        super(name, image);
        sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }
}
