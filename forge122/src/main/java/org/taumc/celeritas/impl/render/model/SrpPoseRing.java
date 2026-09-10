// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

public final class SrpPoseRing implements AutoCloseable {
    private static final int PAGE_COUNT = 8;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private final long[] pageFrames = new long[PAGE_COUNT];
    private final long[] pageGenerations = new long[PAGE_COUNT];
    private final int poseBytes;
    private final int alignment;
    private final int pageBytes;
    private int buffer;
    private ByteBuffer mapped;
    private int page = -1;
    private int nextPage;
    private int used;
    private boolean exhausted;
    private long frame;
    private long lastFrame;
    private long completedFrame;

    public static final class Binding {
        private SrpPoseRing owner;
        private int page;
        private long generation;
        private long offset;

        public void clear() {
            owner = null;
        }
    }

    public boolean bind(Binding binding) {
        if (binding.owner != this || mapped == null || frame == 0
                || pageGenerations[binding.page] != binding.generation) return false;
        pageFrames[binding.page] = frame;
        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, buffer, binding.offset, poseBytes);
        return true;
    }

    public static boolean supported() {
        var caps = GL.getCapabilities();
        return caps.OpenGL32 && (caps.OpenGL44 || caps.GL_ARB_buffer_storage);
    }

    public SrpPoseRing(int poseBytes) {
        if (!supported()) throw new IllegalStateException("Persistent buffer storage is unavailable");
        if (poseBytes <= 0 || poseBytes > 16384) throw new IllegalArgumentException("Invalid pose block size");
        this.poseBytes = poseBytes;
        alignment = GL11C.glGetInteger(GL31C.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT);
        if (alignment <= 0 || alignment > MAX_BYTES / PAGE_COUNT) throw new IllegalStateException("Invalid UBO alignment");
        pageBytes = MAX_BYTES / PAGE_COUNT / alignment * alignment;
        if (pageBytes < poseBytes) throw new IllegalStateException("Pose blocks exceed ring capacity");
        int bytes = pageBytes * PAGE_COUNT;
        int flags = GL30C.GL_MAP_WRITE_BIT | GL44C.GL_MAP_PERSISTENT_BIT | GL44C.GL_MAP_COHERENT_BIT;
        int previous = GL11C.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
        try {
            buffer = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, buffer);
            GL44C.glBufferStorage(GL31C.GL_UNIFORM_BUFFER, bytes, flags);
            mapped = GL30C.glMapBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, bytes, flags);
            if (mapped == null) throw new IllegalStateException("Could not map pose storage");
        } catch (RuntimeException exception) {
            close();
            throw exception;
        } finally {
            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, previous);
        }
    }

    public void beginFrame(long frame, long completedFrame) {
        if (frame <= lastFrame || completedFrame < this.completedFrame || completedFrame >= frame) {
            throw new IllegalArgumentException("Invalid pose frame completion sequence");
        }
        endFrame();
        this.frame = lastFrame = frame;
        this.completedFrame = completedFrame;
        exhausted = false;
    }

    public boolean uploadAndBind(ByteBuffer poses) {
        return uploadAndBind(poses, null);
    }

    public boolean uploadAndBind(ByteBuffer poses, Binding binding) {
        if (mapped == null) throw new IllegalStateException("Pose ring is closed");
        if (!poses.isDirect() || poses.remaining() <= 0 || poses.remaining() > poseBytes) throw new IllegalArgumentException("Invalid pose data");
        if (frame == 0 || exhausted) return false;
        if (page >= 0 && used + poseBytes > pageBytes) page = -1;
        if (page < 0 && !acquirePage()) {
            exhausted = true;
            return false;
        }
        long offset = (long) page * pageBytes + used;
        used += (poses.remaining() + alignment - 1) / alignment * alignment;
        MemoryUtil.memCopy(MemoryUtil.memAddress(poses), MemoryUtil.memAddress(mapped) + offset, poses.remaining());
        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, buffer, offset, poseBytes);
        if (binding != null) {
            binding.owner = this;
            binding.page = page;
            binding.generation = pageGenerations[page];
            binding.offset = offset;
        }
        return true;
    }

    private boolean acquirePage() {
        for (int i = 0; i < PAGE_COUNT; i++) {
            int candidate = (nextPage + i) % PAGE_COUNT;
            if (pageFrames[candidate] > completedFrame) continue;
            pageFrames[candidate] = frame;
            pageGenerations[candidate]++;
            page = candidate;
            nextPage = (candidate + 1) % PAGE_COUNT;
            used = 0;
            return true;
        }
        return false;
    }

    public void endFrame() {
        frame = 0;
        page = -1;
        used = 0;
    }

    @Override
    public void close() {
        mapped = null;
        frame = 0;
        page = -1;
        if (buffer != 0) GL15C.glDeleteBuffers(buffer);
        buffer = 0;
    }
}
