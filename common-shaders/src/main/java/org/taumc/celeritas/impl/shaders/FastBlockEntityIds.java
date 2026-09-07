// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

public final class FastBlockEntityIds {
    private int[] ids = new int[0];
    private int[] sorted = new int[0];
    private IntBuffer upload;
    private int count;
    private int currentId;
    private boolean active;
    private boolean valid;

    public void begin() {
        this.count = 0;
        this.currentId = 0;
        this.active = true;
        this.valid = true;
    }

    public void reset() {
        this.active = false;
        this.valid = false;
        this.count = 0;
        this.currentId = 0;
    }

    public int setCurrentId(int id) {
        int previous = this.currentId;
        this.currentId = id;
        return previous;
    }

    public void invalidate() {
        this.valid = false;
    }

    public void capture(int vertexCount) {
        if (!this.active || !this.valid) {
            return;
        }
        if (vertexCount < this.count) {
            this.invalidate();
            return;
        }
        if (vertexCount > this.ids.length) {
            this.ids = Arrays.copyOf(this.ids, Math.max(vertexCount, Math.max(256, this.ids.length * 2)));
        }
        Arrays.fill(this.ids, this.count, vertexCount, this.currentId);
        this.count = vertexCount;
    }

    public boolean isValid(int vertexCount) {
        return this.active && this.valid && this.count == vertexCount && vertexCount % 4 == 0;
    }

    public void sortQuads(Object[] order, int vertexCount) {
        if (!this.isValid(vertexCount) || order.length != vertexCount / 4) {
            this.invalidate();
            return;
        }
        if (this.sorted.length < this.count) {
            this.sorted = new int[this.ids.length];
        }
        for (int quad = 0; quad < order.length; quad++) {
            if (!(order[quad] instanceof Integer source) || source < 0 || source >= order.length) {
                this.invalidate();
                return;
            }
            System.arraycopy(this.ids, source * 4, this.sorted, quad * 4, 4);
        }
        int[] previous = this.ids;
        this.ids = this.sorted;
        this.sorted = previous;
    }

    public IntBuffer uploadBuffer() {
        if (!this.isValid(this.count)) {
            throw new IllegalStateException("Invalid FastTESR ID batch");
        }
        if (this.upload == null || this.upload.capacity() < this.count) {
            this.upload = ByteBuffer.allocateDirect(Math.multiplyExact(this.ids.length, Integer.BYTES))
                    .order(ByteOrder.nativeOrder()).asIntBuffer();
        }
        this.upload.clear();
        this.upload.put(this.ids, 0, this.count);
        this.upload.flip();
        return this.upload;
    }
}
