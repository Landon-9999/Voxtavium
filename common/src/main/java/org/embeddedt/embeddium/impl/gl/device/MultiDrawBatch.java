package org.embeddedt.embeddium.impl.gl.device;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
import java.nio.IntBuffer;

/**
 * Provides a fixed-size queue for building a draw-command list usable with
 * {@link org.lwjgl.opengl.GL33C#glMultiDrawElementsBaseVertex(int, IntBuffer, int, PointerBuffer, IntBuffer)}.
 */
public final class MultiDrawBatch {
    public final long pElementPointer;
    public final long pElementCount;
    public final long pBaseVertex;

    private final int capacity;

    public int size;
    private int maxElementCount;

    public MultiDrawBatch(int capacity) {
        this.pElementPointer = MemoryUtil.nmemAlignedAlloc(32, (long) capacity * Pointer.POINTER_SIZE);
        if (this.pElementPointer == MemoryUtil.NULL) {
            throw new OutOfMemoryError("Failed to allocate element pointer array");
        }
        MemoryUtil.memSet(this.pElementPointer, 0x0, (long) capacity * Pointer.POINTER_SIZE);

        this.pElementCount = MemoryUtil.nmemAlignedAlloc(32, (long) capacity * Integer.BYTES);
        if (this.pElementCount == MemoryUtil.NULL) {
            MemoryUtil.nmemAlignedFree(this.pElementPointer);
            throw new OutOfMemoryError("Failed to allocate element count array");
        }
        this.pBaseVertex = MemoryUtil.nmemAlignedAlloc(32, (long) capacity * Integer.BYTES);
        if (this.pBaseVertex == MemoryUtil.NULL) {
            MemoryUtil.nmemAlignedFree(this.pElementPointer);
            MemoryUtil.nmemAlignedFree(this.pElementCount);
            throw new OutOfMemoryError("Failed to allocate base vertex array");
        }

        this.capacity = capacity;
    }

    public int size() {
        return this.size;
    }

    public int capacity() {
        return this.capacity;
    }

    public void clear() {
        this.size = 0;
        this.maxElementCount = 0;
    }

    public void appendDrawCommand(int baseVertex, int elementCount, long elementPointer) {
        int index = this.size;

        MemoryUtil.memPutInt(this.pBaseVertex + ((long) index * Integer.BYTES), baseVertex);
        MemoryUtil.memPutInt(this.pElementCount + ((long) index * Integer.BYTES), elementCount);
        MemoryUtil.memPutAddress(this.pElementPointer + ((long) index * Pointer.POINTER_SIZE), elementPointer);

        this.size = index + ((-elementCount) >>> 31);
        this.maxElementCount = Math.max(this.maxElementCount, elementCount);
    }

    public MultiDrawBatch copy() {
        var copy = new MultiDrawBatch(Math.max(this.size, 1));

        if (this.size > 0) {
            MemoryUtil.memCopy(this.pElementPointer, copy.pElementPointer, (long) this.size * Pointer.POINTER_SIZE);
            MemoryUtil.memCopy(this.pElementCount, copy.pElementCount, (long) this.size * Integer.BYTES);
            MemoryUtil.memCopy(this.pBaseVertex, copy.pBaseVertex, (long) this.size * Integer.BYTES);
        }

        copy.size = this.size;
        copy.maxElementCount = this.maxElementCount;
        return copy;
    }

    public void delete() {
        MemoryUtil.nmemAlignedFree(this.pElementPointer);
        MemoryUtil.nmemAlignedFree(this.pElementCount);
        MemoryUtil.nmemAlignedFree(this.pBaseVertex);
    }

    public boolean isEmpty() {
        return this.size <= 0;
    }

    public int getIndexBufferSize() {
        return this.maxElementCount;
    }
}
