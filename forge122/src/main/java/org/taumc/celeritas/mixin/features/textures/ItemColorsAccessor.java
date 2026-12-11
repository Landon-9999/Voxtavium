package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.renderer.color.IItemColor;
import net.minecraft.client.renderer.color.ItemColors;
import net.minecraft.item.Item;
import net.minecraftforge.registries.IRegistryDelegate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ItemColors.class)
public interface ItemColorsAccessor {
    @Accessor(value = "itemColorMap", remap = false)
    Map<IRegistryDelegate<Item>, IItemColor> celeritas$getItemColorHandlers();
}
