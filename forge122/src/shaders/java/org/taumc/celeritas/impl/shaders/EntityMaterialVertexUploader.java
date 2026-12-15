/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.model.DisplayListState;

import java.nio.ByteBuffer;

public final class EntityMaterialVertexUploader {
    private static final VertexFormat FLOAT_NORMAL_FORMAT = new VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.TEX_2F)
            .addElement(new VertexFormatElement(0, VertexFormatElement.EnumType.FLOAT, VertexFormatElement.EnumUsage.NORMAL, 3));
    private static final EntityMaterialVertexData ENCODER = new EntityMaterialVertexData();
    private static ByteBuffer attributes = BufferUtils.createByteBuffer(4096);
    private static BufferBuilder preparedBuffer;
    private static int preparedMask;
    private static ByteBuffer preparedAttributes;

    private EntityMaterialVertexUploader() {
    }

    public static void drawPrepared(BufferBuilder buffer, WorldVertexBufferUploader uploader, int mask, ByteBuffer attributes) {
        BufferBuilder previousBuffer = preparedBuffer;
        int previousMask = preparedMask;
        ByteBuffer previousAttributes = preparedAttributes;
        preparedBuffer = buffer;
        preparedMask = mask;
        preparedAttributes = attributes;
        try {
            uploader.draw(buffer);
        } finally {
            preparedBuffer = previousBuffer;
            preparedMask = previousMask;
            preparedAttributes = previousAttributes;
        }
    }

    public static boolean begin(BufferBuilder buffer) {
        if (buffer.getDrawMode() != GL11.GL_QUADS || !CeleritasShadersApi.getInstance().isShaderPackInUse()) return false;
        VertexFormat format = buffer.getVertexFormat();
        EntityMaterialVertexData.Layout layout;
        boolean prepared = false;
        if (format.equals(DefaultVertexFormats.ITEM)) {
            if (!CeleritasVintage.options().advanced.useShaderItemTangents) return false;
            layout = EntityMaterialVertexData.Layout.ITEM;
        } else {
            if (!CeleritasVintage.options().advanced.useShaderEntityTangents) return false;
            if (format.equals(DefaultVertexFormats.POSITION_TEX_NORMAL)) {
                layout = EntityMaterialVertexData.Layout.MODEL;
            } else if (format.equals(DefaultVertexFormats.BLOCK)) {
                layout = EntityMaterialVertexData.Layout.BLOCK;
            } else if (format.equals(FLOAT_NORMAL_FORMAT)) {
                layout = EntityMaterialVertexData.Layout.SRP_MODEL;
                prepared = buffer == preparedBuffer;
            } else {
                return false;
            }
        }
        int mask;
        if (DisplayListState.isCompiling()) {
            prepared = false;
            mask = EntityMaterialProgramAttributes.ALL;
        } else {
            mask = prepared ? preparedMask : EntityMaterialProgramAttributes.current();
        }
        if (mask == 0) return false;
        boolean midTexCoord = (mask & EntityMaterialProgramAttributes.MID_UV) != 0;
        boolean tangents = (mask & EntityMaterialProgramAttributes.TANGENT) != 0;
        int stride = layout.attributeStride(tangents);
        long required = (long) buffer.getVertexCount() * stride;
        if (required <= 0 || required > Integer.MAX_VALUE) return false;
        ByteBuffer data;
        int tangentOffset = 8;
        if (prepared && preparedAttributes != null
                && preparedAttributes.limit() == SrpShaderPartData.attributeBytes(mask, buffer.getVertexCount())) {
            data = preparedAttributes;
            stride = 0;
            tangentOffset = SrpShaderPartData.tangentOffset(mask, buffer.getVertexCount());
        } else {
            if (attributes.capacity() < required) attributes = BufferUtils.createByteBuffer((int) required);
            if (!ENCODER.encode(buffer.getByteBuffer(), buffer.getVertexCount(), layout, attributes, midTexCoord, tangents)) return false;
            data = attributes;
        }
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
        try {
            if (midTexCoord) {
                data.position(0);
                GL20.glVertexAttribPointer(12, 2, GL11.GL_FLOAT, false, stride, data);
                GL20.glEnableVertexAttribArray(12);
            }
            if (tangents) {
                data.position(tangentOffset);
                GL20.glVertexAttribPointer(13, 4, GL11.GL_BYTE, true, stride, data);
                GL20.glEnableVertexAttribArray(13);
                if (layout == EntityMaterialVertexData.Layout.BLOCK) {
                    data.position(EntityMaterialVertexData.STRIDE);
                    GL11.glNormalPointer(GL11.GL_BYTE, stride, data);
                    GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
                }
            }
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
