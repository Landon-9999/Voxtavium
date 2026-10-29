package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.renderer.block.model.ModelBakery;
import net.minecraft.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(ModelBakery.class)
public interface CitModelBakeryAccessor {
    @Invoker("getVariantNames")
    List<String> callGetVariantNames(Item item);
}
