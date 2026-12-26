package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class IndirectMultiDrawBatch extends MultiDrawBatch {
    private static final int COMMAND_SIZE = 5 * Integer.BYTES;
    private static final ThreadLocal<ByteBuffer> SCRATCH = ThreadLocal.withInitial(() -> {
        ByteBuffer buffer = ByteBuffer.allocateDirect(MAX_COMMAND_COUNT * COMMAND_SIZE).order(ByteOrder.nativeOrder());
        for (int offset = 0; offset < buffer.capacity(); offset += COMMAND_SIZE) {
            buffer.putInt(offset + 4, 1);
        }
        return buffer;
    });

    private final GlMutableBuffer bufferObject;

    public IndirectMultiDrawBatch(CommandList commands, DirectMultiDrawBatch source) {
        this.size = source.size();
        this.maxElementCount = source.getIndexBufferSize();
        this.totalElementCount = source.getTotalElementCount();

        ByteBuffer data = SCRATCH.get();
        data.limit(this.size * COMMAND_SIZE);
        int pointerSize = LWJGL.getPointerSize();
        for (int i = 0; i < this.size; i++) {
            int offset = i * COMMAND_SIZE;
            data.putInt(offset, LWJGL.memGetInt(source.pElementCount + i * 4L));
            data.putInt(offset + 8, (int) (LWJGL.memGetAddress(source.pElementPointer + i * pointerSize) >>> 2));
            data.putInt(offset + 12, LWJGL.memGetInt(source.pBaseVertex + i * 4L));
        }

        this.bufferObject = commands.createMutableBuffer();
        try {
            commands.uploadData(this.bufferObject, data, GlBufferUsage.STATIC_DRAW);
        } catch (RuntimeException | Error e) {
            commands.deleteBuffer(this.bufferObject);
            throw e;
        }
    }

    @Override
    public void delete() {
        RenderDevice.INSTANCE.createCommandList().deleteBuffer(this.bufferObject);
    }

    @Override
    public void execute(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType) {
        try (DrawCommandList drawCommandList = commandList.beginTessellating(tessellation)) {
            drawCommandList.multiDrawElementsIndirect(this.bufferObject, this.size(), primitiveType, GlIndexType.UNSIGNED_INT);
        }
    }
}
