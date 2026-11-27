package org.embeddedt.embeddium.impl.gl.arena.staging;

import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;

import java.nio.ByteBuffer;
import java.util.ArrayList;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public class FallbackStagingBuffer implements StagingBuffer {
    private static final int MAX_SCRATCH_CAPACITY = 16 * 1024 * 1024;
    private final ArrayList<CopyCommand> pendingCopies = new ArrayList<>();
    private final int maxScratchCapacity;
    private long scratch;
    private int scratchCapacity;
    private int scratchUsed;
    private final GlMutableBuffer fallbackBufferObject;

    public FallbackStagingBuffer(CommandList commandList) {
        this(commandList, MAX_SCRATCH_CAPACITY);
    }

    FallbackStagingBuffer(CommandList commandList, int maxScratchCapacity) {
        this.maxScratchCapacity = maxScratchCapacity;
        this.fallbackBufferObject = commandList.createMutableBuffer();
    }

    @Override
    public void enqueueCopy(CommandList commandList, ByteBuffer data, GlBuffer dst, long writeOffset) {
        int length = data.remaining();
        if (length == 0) return;
        if (length > this.maxScratchCapacity - this.scratchUsed) {
            this.flush(commandList);
            if (length > this.maxScratchCapacity) {
                commandList.uploadData(this.fallbackBufferObject, data, GlBufferUsage.STREAM_COPY);
                commandList.copyBufferSubData(this.fallbackBufferObject, dst, 0, writeOffset, length);
                commandList.allocateStorage(this.fallbackBufferObject, 0L, GlBufferUsage.STREAM_COPY);
                return;
            }
        }

        int readOffset = this.scratchUsed;
        int required = readOffset + length;
        if (required > this.scratchCapacity) {
            int capacity = Math.max(1024 * 1024, this.scratchCapacity);
            while (capacity < required) capacity *= 2;
            long ptr = LWJGL.nmemRealloc(this.scratch, capacity);
            if (ptr == 0L) throw new OutOfMemoryError("Failed to allocate " + capacity + " bytes for staging");
            this.scratch = ptr;
            this.scratchCapacity = capacity;
        }
        LWJGL.memCopy(LWJGL.memAddress(data), this.scratch + readOffset, length);
        this.scratchUsed = required;

        if (!this.pendingCopies.isEmpty()) {
            CopyCommand last = this.pendingCopies.get(this.pendingCopies.size() - 1);
            if (last.buffer == dst && last.writeOffset + last.bytes == writeOffset) {
                last.bytes += length;
                return;
            }
        }
        this.pendingCopies.add(new CopyCommand(dst, readOffset, writeOffset, length));
    }

    @Override
    public void flush(CommandList commandList) {
        if (this.pendingCopies.isEmpty()) return;
        commandList.uploadData(this.fallbackBufferObject, this.scratch, this.scratchUsed, GlBufferUsage.STREAM_COPY);
        for (int i = 0; i < this.pendingCopies.size(); i++) {
            CopyCommand copy = this.pendingCopies.get(i);
            commandList.copyBufferSubData(this.fallbackBufferObject, copy.buffer, copy.readOffset, copy.writeOffset, copy.bytes);
        }
        commandList.allocateStorage(this.fallbackBufferObject, 0L, GlBufferUsage.STREAM_COPY);
        this.pendingCopies.clear();
        this.scratchUsed = 0;
    }

    @Override
    public void delete(CommandList commandList) {
        commandList.deleteBuffer(this.fallbackBufferObject);
        this.pendingCopies.clear();
        if (this.scratch != 0L) {
            LWJGL.nmemFree(this.scratch);
            this.scratch = 0L;
            this.scratchCapacity = 0;
            this.scratchUsed = 0;
        }
    }

    @Override
    public void flip() {

    }

    @Override
    public String toString() {
        return "Fallback";
    }

    private static final class CopyCommand {
        final GlBuffer buffer;
        final int readOffset;
        final long writeOffset;
        int bytes;

        CopyCommand(GlBuffer buffer, int readOffset, long writeOffset, int bytes) {
            this.buffer = buffer;
            this.readOffset = readOffset;
            this.writeOffset = writeOffset;
            this.bytes = bytes;
        }
    }
}
