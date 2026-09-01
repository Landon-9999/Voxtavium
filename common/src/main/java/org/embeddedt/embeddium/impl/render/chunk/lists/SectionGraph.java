// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk.lists;

import it.unimi.dsi.fastutil.longs.LongSet;
import org.embeddedt.embeddium.impl.render.chunk.PackedSectionMetadata;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.LatticeOcclusionCuller;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionLattice;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.ShadowLatticeOcclusionCuller;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Vector3ic;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class SectionGraph {
    private final SectionLattice lattice;
    private final LatticeOcclusionCuller culler;
    @Nullable
    private final ShadowLatticeOcclusionCuller shadowCuller;
    private final ArrayDeque<Runnable> updateTasks = new ArrayDeque<>();
    private final ExecutorService asyncSearchExecutor;
    private int searchesInFlight;

    public SectionGraph(int minSectionY, int maxSectionY, boolean hasShadowPass, boolean useAsyncSearch) {
        this.lattice = new SectionLattice(minSectionY, maxSectionY, hasShadowPass);
        this.culler = new LatticeOcclusionCuller(this.lattice, minSectionY, maxSectionY);
        this.shadowCuller = hasShadowPass ? new ShadowLatticeOcclusionCuller(this.lattice) : null;
        this.asyncSearchExecutor = useAsyncSearch
                ? Executors.newSingleThreadExecutor(runnable -> {
                    Thread thread = new Thread(runnable);
                    thread.setName("Celeritas chunk graph search thread");
                    thread.setDaemon(true);
                    return thread;
                })
                : null;
    }

    public void attachRenderSection(RenderSection section) {
        this.assertSearchNotRunning();
        this.lattice.attach(section);
    }

    public void detachRenderSection(RenderSection section) {
        this.assertSearchNotRunning();
        this.lattice.detach(section);
    }

    public void updateSectionMetadata(int x, int y, int z, long packedMetadata, Runnable onGraphInputChanged) {
        this.submitUpdateTask(() -> {
            if (this.lattice.updateSectionMetadata(x, y, z, packedMetadata)) {
                onGraphInputChanged.run();
            }
        });
    }

    public void ensureWindowCovers(Vector3ic cameraSectionPosition, float searchDistance) {
        this.assertSearchNotRunning();
        this.lattice.ensureWindowCovers(cameraSectionPosition, searchDistance);
    }

    public long getVisibilityData(int x, int y, int z) {
        RenderSection section = this.lattice.getRenderSection(x, y, z);
        return section == null
                ? VisibilityEncoding.NULL
                : PackedSectionMetadata.getVisibilityData(section.getPackedMetadata());
    }

    <T> CompletableFuture<T> submitSearch(Supplier<T> task, boolean async) {
        this.searchesInFlight++;

        try {
            if (async) {
                if (this.asyncSearchExecutor == null) {
                    throw new IllegalStateException("Async lattice search was not configured");
                }

                return CompletableFuture.supplyAsync(task, this.asyncSearchExecutor);
            }

            return CompletableFuture.completedFuture(task.get());
        } catch (RuntimeException | Error exception) {
            this.finishSearch();
            throw exception;
        }
    }

    void finishSearch() {
        if (this.searchesInFlight <= 0) {
            throw new IllegalStateException("No lattice search is in flight");
        }

        this.searchesInFlight--;

        if (this.searchesInFlight == 0) {
            Runnable task;

            while ((task = this.updateTasks.poll()) != null) {
                task.run();
            }
        }
    }

    public void destroy() {
        if (this.asyncSearchExecutor == null) {
            return;
        }

        this.asyncSearchExecutor.shutdown();

        try {
            if (!this.asyncSearchExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                throw new InterruptedException();
            }
        } catch (InterruptedException exception) {
            throw new IllegalStateException("Async graph executor has somehow not shut down");
        }
    }

    public SectionLattice.VisibilitySnapshot snapshotMainVisibility() {
        return this.lattice.snapshotMainVisibility();
    }

    public SectionLattice.VisibilitySnapshot snapshotShadowVisibility() {
        return this.lattice.snapshotShadowVisibility();
    }

    public SectionLattice.VisibilitySnapshot findVisible(LatticeOcclusionCuller.Visitor visitor,
                                                         Viewport viewport,
                                                         float searchDistance,
                                                         boolean useOcclusionCulling,
                                                         int cameraSectionDirections,
                                                         LongSet cameraOcclusionSections,
                                                         int frame) {
        return this.culler.findVisible(visitor, viewport, searchDistance, useOcclusionCulling,
                cameraSectionDirections, cameraOcclusionSections, frame);
    }

    public SectionLattice.VisibilitySnapshot findShadowVisible(LatticeOcclusionCuller.Visitor visitor,
                                                               Viewport viewport,
                                                               float searchDistance,
                                                               float lightX,
                                                               float lightY,
                                                               float lightZ,
                                                               int frame) {
        if (this.shadowCuller == null) {
            throw new IllegalStateException("Shadow traversal was not configured");
        }

        return this.shadowCuller.findVisible(visitor, viewport, searchDistance,
                lightX, lightY, lightZ, frame);
    }

    private void submitUpdateTask(Runnable task) {
        if (this.searchesInFlight == 0) {
            task.run();
        } else {
            this.updateTasks.add(task);
        }
    }

    private void assertSearchNotRunning() {
        if (this.searchesInFlight > 0) {
            throw new IllegalStateException("Attempted to update section lattice during traversal");
        }
    }
}
