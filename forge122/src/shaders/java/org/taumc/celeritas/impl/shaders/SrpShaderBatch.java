// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.model.ModelPartPose;
import org.taumc.celeritas.impl.render.model.SrpModelPart;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.nio.ByteBuffer;

public final class SrpShaderBatch {
    private static final VertexFormat FORMAT = new VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.TEX_2F)
            .addElement(new VertexFormatElement(0, VertexFormatElement.EnumType.FLOAT, VertexFormatElement.EnumUsage.NORMAL, 3));
    private int[] stream = new int[0];
    private static final BufferBuilder BUFFER = new BufferBuilder(65536);
    private static final WorldVertexBufferUploader UPLOADER = new WorldVertexBufferUploader();
    private static ByteBuffer attributes = BufferUtils.createByteBuffer(4096);
    private final ModelRenderer root;
    private final List<Part> parts = new ArrayList<>();
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();

    public SrpShaderBatch(ModelRenderer root) {
        this.root = root;
    }

    public boolean render(float scale) {
        if (!Float.isFinite(scale)) return false;
        if (parts.isEmpty() || !matches()) {
            parts.clear();
            if (!collect(root, -1, new IdentityHashMap<>(), 0)) {
                parts.clear();
                return false;
            }
        }
        int vertices = 0;
        for (Part part : parts) {
            ModelRenderer model = part.model;
            part.visible = model.showModel && !model.isHidden
                    && (part.parent < 0 || parts.get(part.parent).visible);
            if (!part.visible) continue;
            SrpModelPart source = (SrpModelPart) model;
            part.geometry = source.celeritas$getGeometry();
            if (!source.celeritas$isGeometryCompiled() || part.geometry == null) return false;
            vertices += part.geometry.length / 8;
            if (vertices > 262144) return false;
            if (part.parent < 0) part.pose.identity();
            else part.pose.set(parts.get(part.parent).pose);
            ModelPartPose.compose(part.pose, model.offsetX, model.offsetY, model.offsetZ,
                    model.rotationPointX, model.rotationPointY, model.rotationPointZ,
                    model.rotateAngleX, model.rotateAngleY, model.rotateAngleZ, scale);
            if (!part.pose.isFinite()) return false;
        }
        if (vertices == 0) return true;
        if (stream.length != vertices * 8) stream = new int[vertices * 8];
        boolean cache = CeleritasVintage.options().advanced.useSrpShaderGeometryCache;
        boolean extended = cache && CeleritasVintage.options().advanced.useShaderEntityTangents;
        boolean prepared = extended;
        if (extended) {
            int required = vertices * EntityMaterialVertexData.STRIDE;
            if (attributes.capacity() < required) attributes = BufferUtils.createByteBuffer(required);
            attributes.clear();
        }
        int offset = 0;
        for (Part part : parts) {
            if (!part.visible) continue;
            float[] geometry = part.geometry;
            if (cache) {
                if (part.cached == null) part.cached = new SrpShaderPartData();
                int revision = ((SrpModelPart) part.model).celeritas$getGeometryRevision();
                if (!part.cached.update(geometry, revision, part.pose, extended)) return false;
                part.cached.copyVertices(stream, offset);
                if (prepared && !part.cached.copyAttributes(attributes)) prepared = false;
                offset += geometry.length;
                continue;
            }
            part.cached = null;
            for (int i = 0; i < geometry.length; i += 8) {
                part.pose.transformPosition(position.set(geometry[i], geometry[i + 1], geometry[i + 2]));
                part.pose.transformDirection(normal.set(geometry[i + 5], geometry[i + 6], geometry[i + 7]));
                if (!position.isFinite() || !normal.isFinite()) {
                    return false;
                }
                stream[offset++] = Float.floatToRawIntBits(position.x);
                stream[offset++] = Float.floatToRawIntBits(position.y);
                stream[offset++] = Float.floatToRawIntBits(position.z);
                stream[offset++] = Float.floatToRawIntBits(geometry[i + 3]);
                stream[offset++] = Float.floatToRawIntBits(geometry[i + 4]);
                stream[offset++] = Float.floatToRawIntBits(normal.x);
                stream[offset++] = Float.floatToRawIntBits(normal.y);
                stream[offset++] = Float.floatToRawIntBits(normal.z);
            }
        }
        BUFFER.begin(GL11.GL_QUADS, FORMAT);
        BUFFER.addVertexData(stream);
        BUFFER.finishDrawing();
        if (prepared) {
            attributes.flip();
            EntityMaterialVertexUploader.drawPrepared(BUFFER, UPLOADER, attributes);
        } else {
            UPLOADER.draw(BUFFER);
        }
        GpuProfiler.count(GpuProfiler.Counter.SRP_SHADER_BATCH_DRAWS);
        GpuProfiler.add(GpuProfiler.Counter.SRP_SHADER_BATCH_VERTICES, vertices);
        return true;
    }

    private boolean matches() {
        for (Part part : parts) {
            List<ModelRenderer> children = part.model.childModels;
            int count = children == null ? 0 : children.size();
            if (count != part.children.length) return false;
            for (int i = 0; i < count; i++) if (children.get(i) != part.children[i]) return false;
        }
        return true;
    }

    private boolean collect(ModelRenderer model, int parent, IdentityHashMap<ModelRenderer, Boolean> seen, int depth) {
        if (model.getClass() != ModelRenderer.class || depth > 128 || parts.size() >= 4096
                || seen.put(model, Boolean.TRUE) != null) return false;
        int index = parts.size();
        Part part = new Part(model, parent);
        parts.add(part);
        for (ModelRenderer child : part.children) {
            if (child == null || !collect(child, index, seen, depth + 1)) return false;
        }
        return true;
    }

    private static final class Part {
        final ModelRenderer model;
        final int parent;
        final ModelRenderer[] children;
        final Matrix4f pose = new Matrix4f();
        boolean visible;
        float[] geometry;
        SrpShaderPartData cached;

        Part(ModelRenderer model, int parent) {
            this.model = model;
            this.parent = parent;
            this.children = model.childModels == null ? new ModelRenderer[0] : model.childModels.toArray(new ModelRenderer[0]);
        }
    }
}
