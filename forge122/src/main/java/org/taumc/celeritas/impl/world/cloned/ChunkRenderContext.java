package org.taumc.celeritas.impl.world.cloned;

import org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.PlacementLight;
import net.minecraft.util.math.BlockPos;
import java.util.Map;
import net.minecraft.world.gen.structure.StructureBoundingBox;
import org.embeddedt.embeddium.impl.util.position.SectionPos;

public class ChunkRenderContext {
    private final Map<BlockPos, PlacementLight> placementLighting;
    private final SectionPos sectionCoord;
    private final ClonedChunkSection[] sections;
    private final StructureBoundingBox volume;

    public ChunkRenderContext(SectionPos sectionCoord, ClonedChunkSection[] sections, StructureBoundingBox volume,
            Map<BlockPos, PlacementLight> placementLighting) {
        this.placementLighting = placementLighting;
        this.sectionCoord = sectionCoord;
        this.sections = sections;
        this.volume = volume;
    }

    public Map<BlockPos, PlacementLight> getPlacementLighting() {
        return this.placementLighting;
    }

    public ClonedChunkSection[] getSections() {
        return this.sections;
    }

    public SectionPos getOrigin() {
        return this.sectionCoord;
    }

    public StructureBoundingBox getVolume() {
        return this.volume;
    }
}