// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;

import java.util.Arrays;

final class RegionCullCache {
    static final int OUTSIDE = 0;
    static final int PARTIAL = 1;
    static final int DISTANCE_INSIDE = 2;

    private static final int INITIAL_CAPACITY = 64;
    private static final int REGION_BLOCK_WIDTH = RenderRegion.REGION_WIDTH * 16;
    private static final int REGION_BLOCK_HEIGHT = RenderRegion.REGION_HEIGHT * 16;
    private static final int REGION_BLOCK_LENGTH = RenderRegion.REGION_LENGTH * 16;
    private static final float FRUSTUM_PADDING = 1.125f;
    private static final float DISTANCE_EPSILON = 0.001f;

    private byte[] classification = new byte[INITIAL_CAPACITY];
    private int[] searchStamp = new int[INITIAL_CAPACITY];
    private int currentSearch;

    private Viewport viewport;
    private CameraTransform camera;
    private float maximumDistance;

    void begin(Viewport viewport, float maximumDistance) {
        if (this.currentSearch == Integer.MAX_VALUE) {
            Arrays.fill(this.searchStamp, 0);
            this.currentSearch = 1;
        } else {
            this.currentSearch++;
        }

        this.viewport = viewport;
        this.camera = viewport.getTransform();
        this.maximumDistance = maximumDistance;
    }

    int classify(RenderRegion region) {
        int id = region.getId();
        this.ensureCapacity(id + 1);

        if (this.searchStamp[id] != this.currentSearch) {
            this.classification[id] = (byte) this.compute(region);
            this.searchStamp[id] = this.currentSearch;
        }

        return this.classification[id];
    }

    private int compute(RenderRegion region) {
        float minX = (region.getOriginX() - this.camera.intX) - this.camera.fracX;
        float minY = (region.getOriginY() - this.camera.intY) - this.camera.fracY;
        float minZ = (region.getOriginZ() - this.camera.intZ) - this.camera.fracZ;
        float maxX = minX + REGION_BLOCK_WIDTH;
        float maxY = minY + REGION_BLOCK_HEIGHT;
        float maxZ = minZ + REGION_BLOCK_LENGTH;

        float nearX = Math.max(0.0f, distanceToZero(minX, maxX) - DISTANCE_EPSILON);
        float nearY = Math.max(0.0f, distanceToZero(minY, maxY) - DISTANCE_EPSILON);
        float nearZ = Math.max(0.0f, distanceToZero(minZ, maxZ) - DISTANCE_EPSILON);
        float maximumDistanceSquared = this.maximumDistance * this.maximumDistance;

        if ((nearX * nearX) + (nearZ * nearZ) >= maximumDistanceSquared
                || nearY >= this.maximumDistance) {
            return OUTSIDE;
        }

        if (!this.viewport.isBoxVisible(
                region.getOriginX() - FRUSTUM_PADDING,
                region.getOriginY() - FRUSTUM_PADDING,
                region.getOriginZ() - FRUSTUM_PADDING,
                region.getOriginX() + REGION_BLOCK_WIDTH + FRUSTUM_PADDING,
                region.getOriginY() + REGION_BLOCK_HEIGHT + FRUSTUM_PADDING,
                region.getOriginZ() + REGION_BLOCK_LENGTH + FRUSTUM_PADDING)) {
            return OUTSIDE;
        }

        float farX = Math.max(Math.abs(minX), Math.abs(maxX)) + DISTANCE_EPSILON;
        float farY = Math.max(Math.abs(minY), Math.abs(maxY)) + DISTANCE_EPSILON;
        float farZ = Math.max(Math.abs(minZ), Math.abs(maxZ)) + DISTANCE_EPSILON;

        return (farX * farX) + (farZ * farZ) < maximumDistanceSquared
                && farY < this.maximumDistance
                ? DISTANCE_INSIDE
                : PARTIAL;
    }

    private void ensureCapacity(int minimumCapacity) {
        if (minimumCapacity <= this.classification.length) {
            return;
        }

        int capacity = Math.max(minimumCapacity, this.classification.length * 2);
        this.classification = Arrays.copyOf(this.classification, capacity);
        this.searchStamp = Arrays.copyOf(this.searchStamp, capacity);
    }

    private static float distanceToZero(float minimum, float maximum) {
        if (minimum > 0.0f) {
            return minimum;
        }

        if (maximum < 0.0f) {
            return -maximum;
        }

        return 0.0f;
    }
}
