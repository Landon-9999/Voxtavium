package org.taumc.celeritas.impl.render.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

public final class VanillaHeldBlockLighting {
    private static final FloatBuffer AMBIENT = BufferUtils.createFloatBuffer(4).put(0, 1).put(1, 1).put(2, 1).put(3, 1);
    private static final FloatBuffer DIFFUSE = BufferUtils.createFloatBuffer(4).put(3, 1);

    private VanillaHeldBlockLighting() {
    }

    public static void render(RenderItem renderer, ItemStack item, EntityLivingBase entity,
            ItemCameraTransforms.TransformType transform, boolean leftHand, Operation<Void> draw) {
        try (var stack = MemoryStack.stackPush()) {
            var ambient = stack.mallocFloat(4);
            var diffuse0 = stack.mallocFloat(4);
            var diffuse1 = stack.mallocFloat(4);
            GL11.glGetFloatv(GL11.GL_LIGHT_MODEL_AMBIENT, ambient);
            GL11.glGetLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, diffuse0);
            GL11.glGetLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, diffuse1);
            try {
                GL11.glLightModelfv(GL11.GL_LIGHT_MODEL_AMBIENT, AMBIENT);
                GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, DIFFUSE);
                GL11.glLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, DIFFUSE);
                draw.call(renderer, item, entity, transform, leftHand);
            } finally {
                GL11.glLightModelfv(GL11.GL_LIGHT_MODEL_AMBIENT, ambient);
                GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, diffuse0);
                GL11.glLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, diffuse1);
            }
        }
    }
}
