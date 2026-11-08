package org.taumc.celeritas.impl.render.terrain;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

public final class ShaderCameraTransform {
    private final Matrix4f modelView = new Matrix4f();
    private final Vector3f originOffset = new Vector3f();
    private final Vector3f regionOffset = new Vector3f();

    public void set(Matrix4fc modelView, float offsetX, float offsetY, float offsetZ) {
        this.originOffset.set(offsetX, offsetY, offsetZ);
        this.modelView.set(modelView).translate(offsetX, offsetY, offsetZ);
    }

    public Matrix4fc modelView() {
        return this.modelView;
    }

    public Vector3f regionOffset(float x, float y, float z) {
        return this.regionOffset.set(x, y, z).sub(this.originOffset);
    }
}
