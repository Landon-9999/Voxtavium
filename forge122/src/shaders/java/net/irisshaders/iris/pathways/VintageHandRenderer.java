// SPDX-License-Identifier: LGPL-3.0-or-later

package net.irisshaders.iris.pathways;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public final class VintageHandRenderer {
    public enum Phase {
        NONE,
        LEGACY,
        SOLID,
        TRANSLUCENT
    }

    private static Phase phase = Phase.NONE;
    private static int tessellationProgram;

    private VintageHandRenderer() {
    }

    public static Phase getPhase() {
        return phase;
    }

    public static void setPhase(Phase phase) {
        VintageHandRenderer.phase = phase;
    }

    public static void clearPhase() {
        phase = Phase.NONE;
    }

    public static void setTessellationProgram(int program) {
        tessellationProgram = program;
    }

    public static boolean isTessellating() {
        return tessellationProgram != 0 && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == tessellationProgram;
    }

    public static boolean shouldRender(ItemStack stack) {
        if (phase == Phase.SOLID) {
            return !isTranslucent(stack);
        }
        if (phase == Phase.TRANSLUCENT) {
            return isTranslucent(stack);
        }
        return true;
    }

    private static boolean isTranslucent(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ItemBlock)) {
            return false;
        }
        Block block = ((ItemBlock) stack.getItem()).getBlock();
        return block.getRenderLayer() == BlockRenderLayer.TRANSLUCENT;
    }
}
