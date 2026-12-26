package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferTarget;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlVertexArrayTessellation;
import org.embeddedt.embeddium.impl.gl.tessellation.TessellationBinding;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

import static org.lwjgl.opengl.GL43C.*;

public final class TerrainUploadCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        try (var commands = RenderDevice.INSTANCE.createCommandList()) {
            checkRing(commands);
            checkDraws(commands);
            require(glGetError() == GL_NO_ERROR, "OpenGL error");
        } finally {
            RenderDevice.exitManagedCode();
        }
        System.out.println("Passed staging wrap, overflow, reclamation, indirect draws and binding cleanup on " + HeadlessGl.describe());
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

    private static void checkDraws(CommandList commands) {
        int program = glCreateProgram();
        attach(program, GL_VERTEX_SHADER, "#version 330\nvoid main(){ gl_Position = vec4(float(gl_VertexID) - 0.5,0,0,1); }");
        attach(program, GL_FRAGMENT_SHADER, "#version 330\nout vec4 pixel; void main(){ pixel = vec4(1); }");
        glLinkProgram(program);
        require(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE, glGetProgramInfoLog(program));
        glUseProgram(program);
        int fbo = glGenFramebuffers();
        int color = glGenRenderbuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glBindRenderbuffer(GL_RENDERBUFFER, color);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, 2, 1);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
        glViewport(0, 0, 2, 1);
        var indices = commands.createMutableBuffer();
        commands.uploadData(indices, ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder()).putInt(0).putInt(5).putInt(0).flip(), GlBufferUsage.STATIC_DRAW);
        var tessellation = new GlVertexArrayTessellation(new GlVertexArray(), new TessellationBinding[]{TessellationBinding.forElementBuffer(indices)});
        tessellation.init(commands);
        var direct = new DirectMultiDrawBatch(2);
        direct.appendDrawCommand(0, 1, 0);
        direct.appendDrawCommand(1, 1, 8);
        for (MultiDrawBatch batch : new MultiDrawBatch[]{direct, new IndirectMultiDrawBatch(commands, direct)}) {
            for (int attempt = 0; attempt < 2; attempt++) {
                glClear(GL_COLOR_BUFFER_BIT);
                batch.execute(commands, tessellation, GlPrimitiveType.POINTS);
                int[] pixels = new int[2];
                glReadPixels(0, 0, 2, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                require(Arrays.equals(pixels, new int[]{-1, -1}), "wrong first index or base vertex: " + batch.getClass());
                RenderDevice.exitManagedCode();
                require(glGetInteger(GL_DRAW_INDIRECT_BUFFER_BINDING) == 0, "indirect binding escaped managed code");
                RenderDevice.enterManagedCode();
            }
            batch.delete();
        }
        tessellation.delete(commands);
        commands.deleteBuffer(indices);
        glDeleteRenderbuffers(color);
        glDeleteFramebuffers(fbo);
        glUseProgram(0);
        glDeleteProgram(program);
    }

    private static void attach(int program, int stage, String source) {
        int shader = glCreateShader(stage);
        glShaderSource(shader, source);
        glCompileShader(shader);
        require(glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE, glGetShaderInfoLog(shader));
        glAttachShader(program, shader);
        glDeleteShader(shader);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
