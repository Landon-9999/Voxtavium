package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferTarget;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL43C.*;

public final class TerrainUploadCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        try (var commands = RenderDevice.INSTANCE.createCommandList()) {
            checkRing(commands);
            require(glGetError() == GL_NO_ERROR, "OpenGL error");
        } finally {
            RenderDevice.exitManagedCode();
        }
        System.out.println("Passed staging wrap, overflow and reclamation on " + HeadlessGl.describe());
    }

    private static void checkRing(CommandList device) {
        int[] counters = new int[2];
        var commands = (CommandList) Proxy.newProxyInstance(CommandList.class.getClassLoader(), new Class[]{CommandList.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("createFence")) counters[0]++;
                    if (method.getName().equals("uploadData")) counters[1]++;
                    return method.invoke(device, args);
                });
        var ring = new MappedStagingBuffer(commands, 16);
        var target = commands.createMutableBuffer();
        commands.allocateStorage(target, 32, GlBufferUsage.STATIC_DRAW);
        var bytes = ByteBuffer.allocateDirect(32);
        for (int i = 0; i < bytes.capacity(); i++) bytes.put(i, (byte) (i + 1));
        try {
            for (int offset = 0; offset < 12; offset += 4) {
                ring.enqueueCopy(commands, bytes.slice(offset, 4), target, offset);
                ring.flush(commands);
            }
            ring.enqueueCopy(commands, bytes.slice(12, 8), target, 12);
            ring.flush(commands);
            require(counters[0] == 0 && counters[1] == 1, "early fence or incorrect overflow");
            ring.finishUploads(commands);
            ring.finishUploads(commands);
            require(counters[0] == 1, "expected one fence for three flushes");
            glFinish();
            ring.flip();
            ring.enqueueCopy(commands, bytes.position(16), target, 16);
            ring.flush(commands);
            ring.finishUploads(commands);
            require(counters[0] == 2 && counters[1] == 1, "ring was not reclaimed");
            commands.bindBuffer(GlBufferTarget.ARRAY_BUFFER, target);
            var actual = ByteBuffer.allocateDirect(32);
            glGetBufferSubData(GL_ARRAY_BUFFER, 0L, actual);
            require(actual.equals(bytes.rewind()), "incorrect wrapped copy or fallback data");
        } finally {
            ring.delete(commands);
            commands.deleteBuffer(target);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
