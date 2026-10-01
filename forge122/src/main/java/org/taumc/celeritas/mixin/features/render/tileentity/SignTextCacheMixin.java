// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.features.render.tileentity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.tileentity.TileEntitySignRenderer;
import net.minecraft.util.text.ITextComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.SignTextCache;

import java.util.List;

@Mixin(TileEntitySignRenderer.class)
public class SignTextCacheMixin {
    @Unique
    private SignTextCache.Entry celeritas$signLine;

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntitySign;DDDFIF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiUtilRenderComponents;splitText(Lnet/minecraft/util/text/ITextComponent;ILnet/minecraft/client/gui/FontRenderer;ZZ)Ljava/util/List;"))
    private List<ITextComponent> celeritas$cacheSignLine(ITextComponent text, int width, FontRenderer font,
            boolean keepSpace, boolean forceColor, Operation<List<ITextComponent>> original) {
        this.celeritas$signLine = null;
        if (CeleritasVintage.options().advanced.useBlockEntityOptimizations && width == 90 && !keepSpace && forceColor) {
            this.celeritas$signLine = SignTextCache.get(text, font,
                    () -> original.call(text, width, font, keepSpace, forceColor));
        }
        return this.celeritas$signLine == null ? original.call(text, width, font, keepSpace, forceColor)
                : this.celeritas$signLine.lines();
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntitySign;DDDFIF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/text/ITextComponent;getFormattedText()Ljava/lang/String;"))
    private String celeritas$reuseFormattedSignLine(ITextComponent text, Operation<String> original) {
        SignTextCache.Entry entry = this.celeritas$signLine;
        this.celeritas$signLine = null;
        return entry != null && entry.first() == text ? entry.formatted() : original.call(text);
    }
}
