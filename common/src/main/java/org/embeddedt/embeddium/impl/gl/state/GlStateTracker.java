package org.embeddedt.embeddium.impl.gl.state;

import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferTarget;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

public class GlStateTracker {
    private static final int UNASSIGNED_HANDLE = -1;

    private final int[] bufferState = new int[GlBufferTarget.COUNT];
    private int vertexArrayState;

    public GlStateTracker() {

    }

    public void notifyVertexArrayDeleted(GlVertexArray vertexArray) {
        if (this.vertexArrayState == vertexArray.handle()) {
            this.vertexArrayState = UNASSIGNED_HANDLE;
        }
    }

    public void notifyBufferDeleted(GlBuffer buffer) {
        for (GlBufferTarget target : GlBufferTarget.VALUES) {
            if (this.bufferState[target.ordinal()] == buffer.handle()) {
                this.bufferState[target.ordinal()] = UNASSIGNED_HANDLE;
            }
        }
    }

    public boolean isBufferBound(GlBufferTarget target) {
        int handle = this.bufferState[target.ordinal()];
        return handle != UNASSIGNED_HANDLE && handle != 0;
    }

    public boolean makeBufferActive(GlBufferTarget target, @Nullable GlBuffer buffer) {
        int handle = buffer == null ? 0 : buffer.handle();

        boolean changed = this.bufferState[target.ordinal()] != handle;

        if (changed) {
            this.bufferState[target.ordinal()] = handle;
        }

        return changed;
    }

    public boolean makeVertexArrayActive(GlVertexArray array) {
        int handle = array == null ? GlVertexArray.NULL_ARRAY_ID : array.handle();
        boolean changed = this.vertexArrayState != handle;

        if (changed) {
            this.vertexArrayState = handle;

            this.bufferState[GlBufferTarget.ELEMENT_BUFFER.ordinal()] = UNASSIGNED_HANDLE;
        }

        return changed;
    }

    public void clear() {
        Arrays.fill(this.bufferState, -1);
        this.vertexArrayState = -1;
    }
}
