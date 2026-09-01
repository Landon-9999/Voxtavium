// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk;

import org.jetbrains.annotations.Nullable;

public final class PackedSectionMetadata {
    private static final int VISIBILITY_BITS = 46;
    public static final long VISIBILITY_MASK = (1L << VISIBILITY_BITS) - 1;

    private static final int VISUALS_FLAGS_SHIFT = 46;
    private static final long VISUALS_FLAGS_MASK = 0b111L;

    private static final int PENDING_UPDATE_SHIFT = 49;
    private static final long PENDING_UPDATE_MASK = 0b111L;

    private static final int BUILD_IN_FLIGHT_BIT = 52;
    private static final long BUILD_IN_FLIGHT_FLAG = 1L << BUILD_IN_FLIGHT_BIT;

    private static final int BUILT_BIT = 53;
    private static final long BUILT_FLAG = 1L << BUILT_BIT;

    public static final long GRAPH_INPUT_MASK = VISIBILITY_MASK
            | (VISUALS_FLAGS_MASK << VISUALS_FLAGS_SHIFT)
            | BUILT_FLAG;

    private static final int COMPACT_META_SHIFT = VISUALS_FLAGS_SHIFT;
    private static final long COMPACT_META_FIELDS =
            (VISUALS_FLAGS_MASK << VISUALS_FLAGS_SHIFT)
                    | (PENDING_UPDATE_MASK << PENDING_UPDATE_SHIFT)
                    | BUILD_IN_FLIGHT_FLAG;
    private static final int COMPACT_META_MASK = (int) (COMPACT_META_FIELDS >>> COMPACT_META_SHIFT);
    private static final int COMPACT_PENDING_SHIFT = PENDING_UPDATE_SHIFT - COMPACT_META_SHIFT;
    private static final int COMPACT_BUILD_IN_FLIGHT_BIT = BUILD_IN_FLIGHT_BIT - COMPACT_META_SHIFT;

    private static final ChunkUpdateType[] UPDATE_TYPES = ChunkUpdateType.values();

    private PackedSectionMetadata() {
    }

    public static long getVisibilityData(long packed) {
        return packed & VISIBILITY_MASK;
    }

    public static long withVisibilityData(long packed, long visibilityData) {
        return (packed & ~VISIBILITY_MASK) | (visibilityData & VISIBILITY_MASK);
    }

    public static int getVisualsFlags(long packed) {
        return (int) ((packed >>> VISUALS_FLAGS_SHIFT) & VISUALS_FLAGS_MASK);
    }

    public static long withVisualsFlags(long packed, int flags) {
        return (packed & ~(VISUALS_FLAGS_MASK << VISUALS_FLAGS_SHIFT))
                | (((long) flags & VISUALS_FLAGS_MASK) << VISUALS_FLAGS_SHIFT);
    }

    public static @Nullable ChunkUpdateType getPendingUpdate(long packed) {
        int encoded = (int) ((packed >>> PENDING_UPDATE_SHIFT) & PENDING_UPDATE_MASK);
        return encoded == 0 ? null : UPDATE_TYPES[encoded - 1];
    }

    public static long withPendingUpdate(long packed, @Nullable ChunkUpdateType type) {
        long encoded = type == null ? 0L : type.ordinal() + 1L;
        return (packed & ~(PENDING_UPDATE_MASK << PENDING_UPDATE_SHIFT))
                | (encoded << PENDING_UPDATE_SHIFT);
    }

    public static boolean isBuildInFlight(long packed) {
        return (packed & BUILD_IN_FLIGHT_FLAG) != 0;
    }

    public static long withBuildInFlight(long packed, boolean inFlight) {
        return inFlight ? packed | BUILD_IN_FLIGHT_FLAG : packed & ~BUILD_IN_FLIGHT_FLAG;
    }

    public static boolean isBuilt(long packed) {
        return (packed & BUILT_FLAG) != 0;
    }

    public static long withBuilt(long packed, boolean built) {
        return built ? packed | BUILT_FLAG : packed & ~BUILT_FLAG;
    }

    public static int toCompactMeta(long packed) {
        return (int) (packed >>> COMPACT_META_SHIFT) & COMPACT_META_MASK;
    }

    public static int getCompactVisualsFlags(int metadata) {
        return metadata & (int) VISUALS_FLAGS_MASK;
    }

    public static @Nullable ChunkUpdateType getCompactPendingUpdate(int metadata) {
        int encoded = (metadata >>> COMPACT_PENDING_SHIFT) & (int) PENDING_UPDATE_MASK;
        return encoded == 0 ? null : UPDATE_TYPES[encoded - 1];
    }

    public static boolean isCompactBuildInFlight(int metadata) {
        return (metadata & (1 << COMPACT_BUILD_IN_FLIGHT_BIT)) != 0;
    }
}
