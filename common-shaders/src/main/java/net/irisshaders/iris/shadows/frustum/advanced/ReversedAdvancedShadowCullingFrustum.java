package net.irisshaders.iris.shadows.frustum.advanced;

import net.irisshaders.iris.shadows.frustum.BoxCuller;
import net.irisshaders.iris.shadows.frustum.MCAABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class ReversedAdvancedShadowCullingFrustum extends AdvancedShadowCullingFrustum {
	private final BoxCuller distanceCuller;

	public ReversedAdvancedShadowCullingFrustum(Matrix4f playerView, Matrix4f playerProjection, Vector3f shadowLightVectorFromOrigin, BoxCuller voxelCuller, BoxCuller distanceCuller) {
		super(playerView, playerProjection, shadowLightVectorFromOrigin, voxelCuller);
		this.distanceCuller = distanceCuller;
	}

    @Override
    public Category classifyShadowCoverage(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        if (distanceCuller != null && distanceCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
            return Category.OTHER;
        }
        if (this.checkCornerVisibility(minX, minY, minZ, maxX, maxY, maxZ) > 0) {
            return Category.CASTER;
        }
        return boxCuller != null && !boxCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)
                ? Category.VOXEL_ONLY : Category.OTHER;
    }

	@Override
	public boolean supportsOcclusionSearch() {
		return true;
	}

    @Override
    public boolean hasRequiredCoverage() {
        return boxCuller != null;
    }

    @Override
    public double requiredCoverageRadius() {
        if (boxCuller == null) {
            return 0.0;
        }
        return distanceCuller == null ? boxCuller.getMaxDistance()
                : Math.min(boxCuller.getMaxDistance(), distanceCuller.getMaxDistance());
    }

    @Override
    public boolean isRequiredCoverage(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return boxCuller != null
                && !boxCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)
                && (distanceCuller == null || !distanceCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ));
    }

	@Override
	public void prepare(double cameraX, double cameraY, double cameraZ) {
		if (this.distanceCuller != null) {
			this.distanceCuller.setPosition(cameraX, cameraY, cameraZ);
		}
		super.prepare(cameraX, cameraY, cameraZ);
	}

	@Override
	public boolean isVisible(MCAABB aabb) {
		if (distanceCuller != null && distanceCuller.isCulled(aabb)) {
			return false;
		}

		if (boxCuller != null && !boxCuller.isCulled(aabb)) {
			return true;
		}

		return this.isVisible(aabb.minX(), aabb.minY(), aabb.minZ(), aabb.maxX(), aabb.maxY(), aabb.maxZ()) != 0;
	}

	@Override
	public int fastAabbTest(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		if (distanceCuller != null && distanceCuller.isCulled(minX, minY, minZ, maxX, maxY, maxZ)) {
			return 0;
		}

		if (boxCuller != null && !boxCuller.isCulled(minX, minY, minZ, maxX, maxY, maxZ)) {
			return 2;
		}

		return isVisible(minX, minY, minZ, maxX, maxY, maxZ);
	}

	public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		if (distanceCuller != null && distanceCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
			return false;
		}

		if (boxCuller != null && !boxCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
			return true;
		}

		return this.checkCornerVisibility(minX, minY, minZ, maxX, maxY, maxZ) > 0;
	}

	@Override
	public int intersectAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		if (distanceCuller != null && distanceCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
			return OUTSIDE;
		}

		if (boxCuller != null && !boxCuller.isCulledSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
			boolean fullyInside = boxCuller.isFullyInsideSodium(minX, minY, minZ, maxX, maxY, maxZ)
				&& (distanceCuller == null || distanceCuller.isFullyInsideSodium(minX, minY, minZ, maxX, maxY, maxZ));
			return fullyInside ? FULLY_INSIDE : PARTIALLY_INSIDE;
		}

		int result = intersectCorners(minX, minY, minZ, maxX, maxY, maxZ);
		if (result == FULLY_INSIDE && distanceCuller != null
				&& !distanceCuller.isFullyInsideSodium(minX, minY, minZ, maxX, maxY, maxZ)) {
			return PARTIALLY_INSIDE;
		}

		return result;
	}
}
