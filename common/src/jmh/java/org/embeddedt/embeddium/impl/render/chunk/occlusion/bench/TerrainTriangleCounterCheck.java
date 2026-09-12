package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;

public final class TerrainTriangleCounterCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        check(new DirectMultiDrawBatch(4));
        check(new IndirectMultiDrawBatch(4));
        System.out.println("Triangle totals passed for direct/indirect batches: empty commands, merges, upload retention and reset.");
    }

    private static void check(MultiDrawBatch batch) {
        try {
            require(batch.getTotalElementCount() == 0);
            batch.appendDrawCommand(0, 6, 0);
            batch.appendDrawCommand(4, 0, 0);
            batch.appendDrawCommand(4, 12, 24);
            batch.mergeIntoLastCommand(6);
            require(batch.size() == 2);
            require(batch.getIndexBufferSize() == 18);
            require(batch.getTotalElementCount() == 24);
            require(batch.getTotalElementCount() / 3 == 8);
            try (var commands = RenderDevice.INSTANCE.createCommandList()) {
                batch.upload(commands);
            }
            require(batch.getTotalElementCount() == 24);
            batch.clear();
            require(batch.getTotalElementCount() == 0 && batch.size() == 0);
        } finally {
            batch.delete();
        }
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Incorrect submitted element count");
    }
}
