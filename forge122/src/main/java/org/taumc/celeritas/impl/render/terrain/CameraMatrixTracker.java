package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.taumc.celeritas.CeleritasVintage;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

public final class CameraMatrixTracker {
    private static final int MODELVIEW_MODE = 5888;
    private static final int PROJECTION_MODE = 5889;
    private static final int MODELVIEW_MATRIX = 2982;
    private static final int PROJECTION_MATRIX = 2983;
    private static final Matrix4fStack MODELVIEW = new Matrix4fStack(32);
    private static final Matrix4fStack PROJECTION = new Matrix4fStack(2);
    private static final Matrix4f MULTIPLIER = new Matrix4f();
    private static final float[] MATRIX_VALUES = new float[16];
    private static int matrixMode = MODELVIEW_MODE;
    private static boolean capturing;
    private static boolean valid;
    private static boolean modelViewReady;
    private static boolean projectionReady;

    private CameraMatrixTracker() {
    }

    public static void beginCapture(boolean compatibleCamera) {
        capturing = compatibleCamera && CeleritasVintage.options().advanced.useCpuCameraMatrices;
        valid = false;
        modelViewReady = false;
        projectionReady = false;
        matrixMode = MODELVIEW_MODE;

        if (capturing) {
            MODELVIEW.clear();
            PROJECTION.clear();
        }
    }

    public static void endCapture() {
        valid = capturing && modelViewReady && projectionReady;
        capturing = false;
    }

    public static void matrixMode(int mode) {
        if (capturing) {
            matrixMode = mode;
        }
    }

    public static void loadIdentity() {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            matrix.identity();
            markCurrentReady();
        }
    }

    public static void pushMatrix() {
        Matrix4fStack matrix = currentMatrix();
        if (matrix == null) {
            return;
        }
        if (matrixMode == MODELVIEW_MODE ? !modelViewReady : !projectionReady) {
            capturing = false;
            return;
        }
        try {
            matrix.pushMatrix();
        } catch (IllegalStateException exception) {
            capturing = false;
        }
    }

    public static void popMatrix() {
        Matrix4fStack matrix = currentMatrix();
        if (matrix != null) {
            try {
                matrix.popMatrix();
            } catch (IllegalStateException exception) {
                capturing = false;
            }
        }
    }

    public static void multMatrix(FloatBuffer values) {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            matrix.mul(MULTIPLIER.set(values));
            markCurrentReady();
        }
    }

    public static void ortho(double left, double right, double bottom, double top, double zNear, double zFar) {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            matrix.ortho((float)left, (float)right, (float)bottom, (float)top, (float)zNear, (float)zFar);
            markCurrentReady();
        }
    }

    public static void perspective(float fovY, float aspect, float zNear, float zFar) {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            Minecraft client = Minecraft.getMinecraft();
            float resolvedFov = Float.isFinite(fovY) && fovY > 0.0F ? fovY : client.gameSettings.fovSetting;
            float resolvedAspect = Float.isFinite(aspect) && aspect > 0.0F
                    ? aspect
                    : (float)client.displayWidth / Math.max(client.displayHeight, 1);
            resolvedFov = Math.max(1.0F, Math.min(resolvedFov, 179.0F));
            matrix.perspective((float)Math.toRadians(resolvedFov), resolvedAspect, zNear, zFar);
            projectionReady = matrixMode == PROJECTION_MODE;
        }
    }

    public static void translate(float x, float y, float z) {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            matrix.translate(x, y, z);
            markCurrentReady();
        }
    }

    public static void rotate(float angle, float x, float y, float z) {
        Matrix4f matrix = currentMatrix();
        if (matrix == null) {
            return;
        }
        float lengthSquared = x * x + y * y + z * z;
        if (lengthSquared > 0.0F) {
            float inverseLength = (float)(1.0D / Math.sqrt(lengthSquared));
            matrix.rotate((float)Math.toRadians(angle), x * inverseLength, y * inverseLength, z * inverseLength);
            markCurrentReady();
        }
    }

    public static void scale(float x, float y, float z) {
        Matrix4f matrix = currentMatrix();
        if (matrix != null) {
            matrix.scale(x, y, z);
            markCurrentReady();
        }
    }

    public static boolean copyMatrix(int name, FloatBuffer destination) {
        if (!isFastPathActive() || destination.capacity() - destination.position() < 16) {
            return false;
        }

        Matrix4f matrix;
        if (name == MODELVIEW_MATRIX) {
            matrix = MODELVIEW;
        } else if (name == PROJECTION_MATRIX) {
            matrix = PROJECTION;
        } else {
            return false;
        }

        matrix.get(MATRIX_VALUES);
        int position = destination.position();
        for (int index = 0; index < MATRIX_VALUES.length; index++) {
            destination.put(position + index, MATRIX_VALUES[index]);
        }
        return true;
    }

    public static boolean copyViewport(IntBuffer destination) {
        if (!isFastPathActive() || destination.capacity() - destination.position() < 4) {
            return false;
        }

        Minecraft client = Minecraft.getMinecraft();
        int position = destination.position();
        destination.put(position, 0);
        destination.put(position + 1, 0);
        destination.put(position + 2, client.displayWidth);
        destination.put(position + 3, client.displayHeight);
        return true;
    }

    private static boolean isFastPathActive() {
        return valid && CeleritasVintage.options().advanced.useCpuCameraMatrices;
    }

    private static Matrix4fStack currentMatrix() {
        if (!capturing) {
            return null;
        }
        if (matrixMode == MODELVIEW_MODE) {
            return MODELVIEW;
        }
        if (matrixMode == PROJECTION_MODE) {
            return PROJECTION;
        }
        return null;
    }

    private static void markCurrentReady() {
        if (matrixMode == MODELVIEW_MODE) {
            modelViewReady = true;
        } else if (matrixMode == PROJECTION_MODE) {
            projectionReady = true;
        }
    }
}
