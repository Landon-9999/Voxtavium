package org.embeddedt.embeddium.impl.render.chunk.multidraw;

import org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.bench.BenchPlatform;

import static org.lwjgl.opengl.GL43C.*;

public final class BatchSelectionCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        try {
            check(BatchAssembler.RADEONSI, 0, false);
            check(BatchAssembler.RADEONSI, 191, false);
            check(BatchAssembler.RADEONSI, 192, true);
            check(BatchAssembler.RADEONSI, 193, true);
            check(BatchAssembler.RADEONSI, MultiDrawBatch.MAX_COMMAND_COUNT - 1, true);
            check(BatchAssembler.DIRECT, 192, false);
            check(BatchAssembler.INDIRECT, 1, true);
            check(BatchAssembler.INDIRECT, 0, false);
            if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error during selection");
        } finally {
            RenderDevice.exitManagedCode();
        }
        System.out.println("Passed direct, forced and automatic multidraw selection with empty, merged and full batches");
    }

    private static void check(BatchAssembler policy, int count, boolean indirect) {
        var source = new DirectMultiDrawBatch(MultiDrawBatch.MAX_COMMAND_COUNT - 1);
        for (int i = 0; i < count; i++) {
            source.appendDrawCommand(i * 8, 6, i * 48L);
            source.mergeIntoLastCommand(6);
        }
        source.appendDrawCommand(0, 0, 0);
        var batch = policy.finishBatch(source, RenderDevice.INSTANCE.createCommandList());
        try {
            if (batch.size() != count || batch.getTotalElementCount() != count * 12
                    || (batch instanceof IndirectMultiDrawBatch) != indirect) {
                throw new AssertionError(policy + " selected wrong batch for " + count + " commands");
            }
            if (indirect) {
                int[] command = new int[5];
                glGetBufferSubData(GL_ARRAY_BUFFER, (count - 1) * 20L, command);
                if (command[0] != 12 || command[1] != 1 || command[2] != (count - 1) * 12
                        || command[3] != (count - 1) * 8 || command[4] != 0) {
                    throw new AssertionError("Corrupt command at " + (count - 1));
                }
            }
        } finally {
            batch.delete();
        }
    }
}
