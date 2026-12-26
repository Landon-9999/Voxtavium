package org.taumc.celeritas.mixin.features.mipmaps;

import net.minecraft.client.renderer.texture.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.taumc.celeritas.impl.render.terrain.SpriteMipmaps;

@Mixin(value = TextureUtil.class, priority = 900)
public class TextureUtilMixin {
    /**
     * @author coderbot
     * @reason replace the vanilla blending function with our improved function
     */
    @Overwrite
    private static int blendColors(int one, int two, int three, int four, boolean checkAlpha) {
        return SpriteMipmaps.blend(one, two, three, four);
    }
}
