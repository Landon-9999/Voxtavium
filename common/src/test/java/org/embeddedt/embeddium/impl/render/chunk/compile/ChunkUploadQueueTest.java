package org.embeddedt.embeddium.impl.render.chunk.compile;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceMaps;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkUploadQueueTest {
    @Test
    void distantMeshesProgressDespiteContinuousNearerAndUrgentCompletions() {
        var queue = new ChunkUploadQueue();
        var first = mesh(new RenderSection(null, 32, 0, 0), 0);
        var second = mesh(new RenderSection(null, 16, 0, 0), 0);
        queue.add(first);
        queue.add(second);
        boolean uploadedFirst = false;
        boolean uploadedSecond = false;
        for (int frame = 0; frame < 32 && !uploadedSecond; frame++) {
            var nearby = mesh(new RenderSection(null, frame % 8, 0, 0), 0);
            var urgent = mesh(new RenderSection(null, 48, 0, 0), 0);
            queue.add(nearby);
            queue.addUrgent(urgent);
            var batch = queue.take(1, 8, 8, 8);
            assertEquals(2, batch.size());
            assertSame(urgent, batch.get(0));
            var ordinary = batch.get(1);
            if (frame == 0) assertSame(nearby, ordinary);
            if (ordinary == first) uploadedFirst = true;
            if (ordinary == second) {
                assertTrue(uploadedFirst);
                uploadedSecond = true;
            }
            queue.releaseBatch();
        }
        assertTrue(uploadedSecond);
        queue.clear();
    }

    @Test
    void staleAndPromotedResultsLeaveTheOrdinarySlotAvailable() {
        var queue = new ChunkUploadQueue();
        var obsolete = new RenderSection(null, 0, 0, 0);
        var promoted = new RenderSection(null, 1, 0, 0);
        var waiting = mesh(new RenderSection(null, 16, 0, 0), 0);
        queue.add(mesh(obsolete, 0));
        queue.add(mesh(promoted, 0));
        queue.add(waiting);
        var urgent = mesh(promoted, 1);
        queue.addUrgent(urgent);
        obsolete.setLastBuiltFrame(0);

        var batch = queue.take(0, 8, 8, 8);
        assertEquals(1, batch.size());
        assertSame(urgent, batch.get(0));
        queue.releaseBatch();
        assertEquals(1, queue.ordinarySize());
        assertSame(waiting, queue.take(1, 8, 8, 8).get(0));
        queue.releaseBatch();
    }

    private static ChunkJobResult.Success<ChunkBuildOutput> mesh(RenderSection section, int sequence) {
        return new ChunkJobResult.Success<>(new ChunkBuildOutput(section, null, Reference2ReferenceMaps.emptyMap(), sequence), 1);
    }
}
