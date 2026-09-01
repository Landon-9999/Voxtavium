// SPDX-License-Identifier: LGPL-3.0-only
package org.embeddedt.embeddium.impl.render.chunk.multidraw;

import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

public final class CachedTerrainBatch {
    private final @Nullable MultiDrawBatch batch;
    private final byte[] sections;
    private final int minCameraX;
    private final int maxCameraX;
    private final int minCameraY;
    private final int maxCameraY;
    private final int minCameraZ;
    private final int maxCameraZ;

    public CachedTerrainBatch(@Nullable MultiDrawBatch batch, byte[] sections, int sectionCount,
                              RenderRegion region, CameraTransform camera, boolean useBlockFaceCulling) {
        this.batch = batch;
        this.sections = Arrays.copyOf(sections, sectionCount);

        if (useBlockFaceCulling) {
            long xInterval = getCameraInterval(camera.intX, region.getChunkX(), RenderRegion.REGION_WIDTH);
            long yInterval = getCameraInterval(camera.intY, region.getChunkY(), RenderRegion.REGION_HEIGHT);
            long zInterval = getCameraInterval(camera.intZ, region.getChunkZ(), RenderRegion.REGION_LENGTH);
            this.minCameraX = intervalMin(xInterval);
            this.maxCameraX = intervalMax(xInterval);
            this.minCameraY = intervalMin(yInterval);
            this.maxCameraY = intervalMax(yInterval);
            this.minCameraZ = intervalMin(zInterval);
            this.maxCameraZ = intervalMax(zInterval);
        } else {
            this.minCameraX = this.minCameraY = this.minCameraZ = Integer.MIN_VALUE;
            this.maxCameraX = this.maxCameraY = this.maxCameraZ = Integer.MAX_VALUE;
        }
    }

    public boolean isValidFor(byte[] sections, int sectionCount, CameraTransform camera) {
        if (camera.intX < this.minCameraX || camera.intX >= this.maxCameraX
                || camera.intY < this.minCameraY || camera.intY >= this.maxCameraY
                || camera.intZ < this.minCameraZ || camera.intZ >= this.maxCameraZ
                || sectionCount != this.sections.length) {
            return false;
        }

        for (int index = 0; index < sectionCount; index++) {
            if (sections[index] != this.sections[index]) {
                return false;
            }
        }

        return true;
    }

    public @Nullable MultiDrawBatch getBatch() {
        return this.batch;
    }

    public void delete() {
        if (this.batch != null) {
            this.batch.delete();
        }
    }

    private static long getCameraInterval(int camera, int firstSection, int sectionCount) {
        int minimum = Integer.MIN_VALUE;
        int maximum = Integer.MAX_VALUE;

        for (int sectionOffset = 0; sectionOffset < sectionCount; sectionOffset++) {
            int section = firstSection + sectionOffset;
            int positiveFaceThreshold = (section << 4) - 2;
            int negativeFaceThreshold = (section << 4) + 19;

            if (positiveFaceThreshold <= camera) {
                minimum = Math.max(minimum, positiveFaceThreshold);
            } else {
                maximum = Math.min(maximum, positiveFaceThreshold);
            }

            if (negativeFaceThreshold <= camera) {
                minimum = Math.max(minimum, negativeFaceThreshold);
            } else {
                maximum = Math.min(maximum, negativeFaceThreshold);
            }
        }

        return (minimum & 0xFFFFFFFFL) | ((long) maximum << 32);
    }

    private static int intervalMin(long interval) {
        return (int) interval;
    }

    private static int intervalMax(long interval) {
        return (int) (interval >>> 32);
    }
}
