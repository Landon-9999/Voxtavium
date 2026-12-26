package org.embeddedt.embeddium.impl.gl.arena.staging;

import it.unimi.dsi.fastutil.PriorityQueue;
import it.unimi.dsi.fastutil.objects.ObjectArrayFIFOQueue;
import org.embeddedt.embeddium.impl.gl.buffer.*;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.functions.BufferCopyFunctions;
import org.embeddedt.embeddium.impl.gl.functions.BufferMapRangeFunctions;
import org.embeddedt.embeddium.impl.gl.sync.GlFence;
import org.embeddedt.embeddium.impl.gl.util.EnumBitField;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.taumc.celeritas.lwjgl.GLExtension;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public class MappedStagingBuffer implements StagingBuffer {
    private static final EnumBitField<GlBufferStorageFlags> STORAGE_FLAGS =
            EnumBitField.of(GlBufferStorageFlags.PERSISTENT, GlBufferStorageFlags.CLIENT_STORAGE, GlBufferStorageFlags.MAP_WRITE);

    private static final EnumBitField<GlBufferMapFlags> MAP_FLAGS =
            EnumBitField.of(GlBufferMapFlags.PERSISTENT, GlBufferMapFlags.INVALIDATE_BUFFER, GlBufferMapFlags.WRITE, GlBufferMapFlags.EXPLICIT_FLUSH);

    private final FallbackStagingBuffer fallbackStagingBuffer;

    private final MappedBuffer mappedBuffer;
    private final List<CopyCommand> pendingCopies = new ArrayList<>();
    private final PriorityQueue<FencedMemoryRegion> fencedRegions = new ObjectArrayFIFOQueue<>();

    private int start = 0;
    private int pos = 0;

    private final int capacity;
    private int remaining;
    private int unfencedBytes;

    public MappedStagingBuffer(CommandList commandList) {
        this(commandList, 1024 * 1024 * 16 /* 16 MB */);
    }

    public MappedStagingBuffer(CommandList commandList, int capacity) {
        GlImmutableBuffer buffer = commandList.createImmutableBuffer(capacity, STORAGE_FLAGS);
        GlBufferMapping map = commandList.mapBuffer(buffer, 0, capacity, MAP_FLAGS);

        this.mappedBuffer = new MappedBuffer(buffer, map);
        this.fallbackStagingBuffer = new FallbackStagingBuffer(commandList, 0);
        this.capacity = capacity;
        this.remaining = this.capacity;
    }

    public static boolean isSupported(RenderDevice instance) {
        var functions = instance.getDeviceFunctions();
        return (LWJGL.isOpenGLVersionSupported(4, 4)
                || LWJGL.isExtensionSupported(GLExtension.ARB_buffer_storage))
                && functions.bufferCopyFunctions() != BufferCopyFunctions.PIXEL_PACK
                && functions.bufferMapRangeFunctions() == BufferMapRangeFunctions.CORE;
    }

    @Override
    public void enqueueCopy(CommandList commandList, ByteBuffer data, GlBuffer dst, long writeOffset) {
        int length = data.remaining();
        if (length == 0) return;

        if (length > this.remaining) {
            this.fallbackStagingBuffer.enqueueCopy(commandList, data, dst, writeOffset);

            return;
        }

        int remaining = this.capacity - this.pos;

        // Split the transfer in two if we have enough available memory at the end and start of the buffer
        if (length > remaining) {
            int split = length - remaining;

            this.addTransfer(data.slice(data.position(), remaining), dst, this.pos, writeOffset);
            this.addTransfer(data.slice(data.position() + remaining, split), dst, 0, writeOffset + remaining);

            this.pos = split;
        } else {
            this.addTransfer(data, dst, this.pos, writeOffset);
            this.pos += length;
        }

        if (this.pos == this.capacity) this.pos = 0;
        this.remaining -= length;
    }

    private void addTransfer(ByteBuffer data, GlBuffer dst, long readOffset, long writeOffset) {
        this.mappedBuffer.map.write(data, (int) readOffset);
        if (!this.pendingCopies.isEmpty()) {
            CopyCommand last = this.pendingCopies.get(this.pendingCopies.size() - 1);
            if (last.buffer == dst && last.writeOffset + last.bytes == writeOffset && last.readOffset + last.bytes == readOffset) {
                last.bytes += data.remaining();
                return;
            }
        }
        this.pendingCopies.add(new CopyCommand(dst, readOffset, writeOffset, data.remaining()));
    }

    @Override
    public void flush(CommandList commandList) {
        if (this.pendingCopies.isEmpty()) {
            return;
        }

        int end = this.pos > this.start ? this.pos : this.capacity;
        commandList.flushMappedRange(this.mappedBuffer.map, this.start, end - this.start);
        if (this.pos != 0 && this.pos <= this.start) {
            commandList.flushMappedRange(this.mappedBuffer.map, 0, this.pos);
        }

        for (int i = 0; i < this.pendingCopies.size(); i++) {
            CopyCommand command = this.pendingCopies.get(i);
            commandList.copyBufferSubData(this.mappedBuffer.buffer, command.buffer, command.readOffset, command.writeOffset, command.bytes);
            this.unfencedBytes += command.bytes;
        }
        this.pendingCopies.clear();
        this.start = this.pos;
    }

    public void finishUploads(CommandList commandList) {
        if (this.unfencedBytes == 0) return;
        this.fencedRegions.enqueue(new FencedMemoryRegion(commandList.createFence(), this.unfencedBytes));
        this.unfencedBytes = 0;
    }

    @Override
    public void delete(CommandList commandList) {
        this.mappedBuffer.delete(commandList);
        this.fallbackStagingBuffer.delete(commandList);
        this.pendingCopies.clear();

        while (!this.fencedRegions.isEmpty()) {
            this.fencedRegions.dequeue().fence().delete();
        }
    }

    @Override
    public void flip() {
        while (!this.fencedRegions.isEmpty()) {
            var region = this.fencedRegions.first();
            var fence = region.fence();

            if (!fence.isCompleted()) {
                break;
            }

            fence.delete();

            this.fencedRegions.dequeue();
            this.remaining += region.length();
        }
    }

    private static final class CopyCommand {
        private final GlBuffer buffer;
        private final long readOffset;
        private final long writeOffset;

        private int bytes;

        private CopyCommand(GlBuffer buffer, long readOffset, long writeOffset, int bytes) {
            this.buffer = buffer;
            this.readOffset = readOffset;
            this.writeOffset = writeOffset;
            this.bytes = bytes;
        }
    }

    private record MappedBuffer(GlImmutableBuffer buffer,
                                GlBufferMapping map) {
        public void delete(CommandList commandList) {
            commandList.unmap(this.map);
            commandList.deleteBuffer(this.buffer);
        }
    }

    private record FencedMemoryRegion(GlFence fence, int length) {

    }

    @Override
    public String toString() {
        return "Mapped (%s/%s MiB)".formatted(MathUtil.toMib(this.remaining), MathUtil.toMib(this.capacity));
    }
}
