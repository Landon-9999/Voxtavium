package org.taumc.celeritas.impl.render.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

public final class VanillaHeldBlockLighting {
    private VanillaHeldBlockLighting() {
    }

    public static void render(RenderItem renderer, ItemStack item, EntityLivingBase entity,
            ItemCameraTransforms.TransformType transform, boolean leftHand, Operation<Void> draw) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer ambient = stack.mallocFloat(4);
            FloatBuffer light0 = stack.mallocFloat(4);
            FloatBuffer light1 = stack.mallocFloat(4);
            FloatBuffer color = stack.mallocFloat(4);
            GL11.glGetFloatv(GL11.GL_LIGHT_MODEL_AMBIENT, ambient);
            GL11.glGetLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, light0);
            GL11.glGetLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, light1);
            try {
                color.put(0, 1.0F).put(1, 1.0F).put(2, 1.0F).put(3, 1.0F);
                GlStateManager.glLightModel(GL11.GL_LIGHT_MODEL_AMBIENT, color);
                color.put(0, 0.0F).put(1, 0.0F).put(2, 0.0F);
                GlStateManager.glLight(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, color);
                GlStateManager.glLight(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, color);
                draw.call(renderer, item, entity, transform, leftHand);
            } finally {
                GlStateManager.glLightModel(GL11.GL_LIGHT_MODEL_AMBIENT, ambient);
                GlStateManager.glLight(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, light0);
                GlStateManager.glLight(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, light1);
            }
        }
    }
}
