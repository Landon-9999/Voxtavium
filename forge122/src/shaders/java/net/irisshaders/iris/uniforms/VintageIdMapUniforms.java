/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package net.irisshaders.iris.uniforms;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import org.joml.Vector3f;

import static net.irisshaders.iris.gl.uniform.UniformUpdateFrequency.PER_FRAME;

public class VintageIdMapUniforms implements IdMapUniforms {
    private static final Vector3f WHITE_LIGHT = new Vector3f(1.0F, 1.0F, 1.0F);

    @Override
    public void addIdMapUniforms(FrameUpdateNotifier notifier, UniformHolder uniforms, IdMap idMap, boolean isOldHandLight) {
        HeldItemState mainHand = new HeldItemState(EnumHand.MAIN_HAND, idMap.getItemIdMap());
        HeldItemState offHand = new HeldItemState(EnumHand.OFF_HAND, idMap.getItemIdMap());

        notifier.addListener(() -> {
            EntityPlayerSP player = Minecraft.getMinecraft().player;
            mainHand.update(player);
            offHand.update(player);

            if (isOldHandLight && offHand.lightValue > mainHand.lightValue) {
                mainHand.lightValue = offHand.lightValue;
                mainHand.lightColor = offHand.lightColor;
            }
        });

        uniforms
                .uniform1i(PER_FRAME, "heldItemId", mainHand::getItemId)
                .uniform1i(PER_FRAME, "heldItemId2", offHand::getItemId)
                .uniform1i(PER_FRAME, "heldBlockLightValue", mainHand::getLightValue)
                .uniform1i(PER_FRAME, "heldBlockLightValue2", offHand::getLightValue)
                .uniform3f(PER_FRAME, "heldBlockLightColor", mainHand::getLightColor)
                .uniform3f(PER_FRAME, "heldBlockLightColor2", offHand::getLightColor);
    }

    private static final class HeldItemState {
        private final EnumHand hand;
        private final Object2IntFunction<NamespacedId> itemIdMap;
        private Item lastItem;
        private int itemId = -1;
        private int lightValue;
        private Vector3f lightColor = WHITE_LIGHT;

        private HeldItemState(EnumHand hand, Object2IntFunction<NamespacedId> itemIdMap) {
            this.hand = hand;
            this.itemIdMap = itemIdMap;
        }

        private void update(EntityPlayerSP player) {
            if (player == null) {
                clear();
                return;
            }

            ItemStack stack = player.getHeldItem(this.hand);
            if (stack.isEmpty()) {
                clear();
                return;
            }

            Item item = stack.getItem();
            if (item != this.lastItem) {
                ResourceLocation name = item.getRegistryName();
                NamespacedId mappedName = name == null ? null : new NamespacedId(name.getNamespace(), name.getPath());
                this.itemId = mappedName != null && this.itemIdMap.containsKey(mappedName)
                        ? this.itemIdMap.getInt(mappedName)
                        : Item.getIdFromItem(item);
                this.lastItem = item;
            }
            this.lightValue = getLightValue(item, stack);
            this.lightColor = WHITE_LIGHT;
        }

        private void clear() {
            this.lastItem = null;
            this.itemId = -1;
            this.lightValue = 0;
            this.lightColor = WHITE_LIGHT;
        }

        private static int getLightValue(Item item, ItemStack stack) {
            if (!(item instanceof ItemBlock)) {
                return 0;
            }

            ItemBlock itemBlock = (ItemBlock) item;
            Block block = itemBlock.getBlock();
            IBlockState state = block.getStateFromMeta(item.getMetadata(stack.getMetadata()));
            return Math.max(0, Math.min(15, block.getLightValue(state)));
        }

        private int getItemId() {
            return this.itemId;
        }

        private int getLightValue() {
            return this.lightValue;
        }

        private Vector3f getLightColor() {
            return this.lightColor;
        }
    }
}
