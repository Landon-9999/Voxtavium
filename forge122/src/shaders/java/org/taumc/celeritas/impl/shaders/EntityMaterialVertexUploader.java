/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.nio.ByteBuffer;

public final class EntityMaterialVertexUploader {
    private static final VertexFormat FLOAT_NORMAL_FORMAT = new VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.TEX_2F)
            .addElement(new VertexFormatElement(0, VertexFormatElement.EnumType.FLOAT, VertexFormatElement.EnumUsage.NORMAL, 3));
    private static final EntityMaterialVertexData ENCODER = new EntityMaterialVertexData();
    private static ByteBuffer attributes = BufferUtils.createByteBuffer(4096);

    private EntityMaterialVertexUploader() {
    }

    public static boolean begin(BufferBuilder buffer) {
        if (buffer.getDrawMode() != GL11.GL_QUADS) return false;
        VertexFormat format = buffer.getVertexFormat();
        boolean floatNormals = format.equals(FLOAT_NORMAL_FORMAT);
        if (!floatNormals && !format.equals(DefaultVertexFormats.POSITION_TEX_NORMAL)) return false;
        long required = (long) buffer.getVertexCount() * EntityMaterialVertexData.STRIDE;
        if (required <= 0 || required > Integer.MAX_VALUE) return false;
        if (attributes.capacity() < required) attributes = BufferUtils.createByteBuffer((int) required);
        if (!ENCODER.encode(buffer.getByteBuffer(), buffer.getVertexCount(), floatNormals, attributes)) return false;
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
        try {
            attributes.position(0);
            GL20.glVertexAttribPointer(12, 2, GL11.GL_FLOAT, false, EntityMaterialVertexData.STRIDE, attributes);
            attributes.position(8);
            GL20.glVertexAttribPointer(13, 4, GL11.GL_BYTE, true, EntityMaterialVertexData.STRIDE, attributes);
            GL20.glEnableVertexAttribArray(12);
            GL20.glEnableVertexAttribArray(13);
            return true;
        } catch (RuntimeException | Error e) {
            end();
            throw e;
        }
    }

    public static void end() {
        GL11.glPopAttrib();
        GL11.glPopClientAttrib();
    }
}
