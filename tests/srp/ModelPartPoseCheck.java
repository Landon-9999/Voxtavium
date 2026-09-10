// SPDX-License-Identifier: LGPL-3.0-only
import java.util.Random;
import org.joml.Matrix4f;
import org.taumc.celeritas.impl.render.model.ModelPartPose;

public final class ModelPartPoseCheck {
    public static void main(String[] args) {
        Random random = new Random(173);
        float worst = 0;
        for (int sample = 0; sample < 2000; sample++) {
            Matrix4f actual = new Matrix4f();
            double[] expected = identity();
            for (int depth = 0; depth < 8; depth++) {
                float[] v = new float[9];
                for (int i = 0; i < v.length; i++) v[i] = random.nextFloat() * 2 - 1;
                float scale = random.nextFloat() * 0.1f;
                ModelPartPose.compose(actual, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], scale);
                double[] translate = identity();
                translate[12] = v[0]; translate[13] = v[1]; translate[14] = v[2];
                expected = multiply(expected, translate);
                translate[12] = v[3] * scale; translate[13] = v[4] * scale; translate[14] = v[5] * scale;
                expected = multiply(expected, translate);
                for (int axis = 2; axis >= 0; axis--) {
                    double radians = Math.toRadians(v[6 + axis] * 57.295776f);
                    double[] rotation = identity();
                    int a = (axis + 1) % 3, b = (axis + 2) % 3;
                    rotation[a * 4 + a] = rotation[b * 4 + b] = Math.cos(radians);
                    rotation[a * 4 + b] = Math.sin(radians);
                    rotation[b * 4 + a] = -Math.sin(radians);
                    expected = multiply(expected, rotation);
                }
                float[] result = new float[16];
                actual.get(result);
                for (int i = 0; i < result.length; i++) {
                    float error = (float) Math.abs(result[i] - expected[i]);
                    worst = Math.max(worst, error);
                    if (error > 0.00002f) throw new AssertionError("Pose mismatch " + error);
                }
            }
        }
        Matrix4f zero = new Matrix4f();
        ModelPartPose.compose(zero, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.0625f);
        if (!zero.equals(new Matrix4f())) throw new AssertionError("Identity pose changed");
        System.out.println("16,000 chained pose comparisons passed; worst component error " + worst);
        checkOriginalPath();
    }

    private static void checkOriginalPath() {
        Random random = new Random(9301030);
        float[] special = {0, -0.0f, 0.000001f, -0.000001f,
                (float) Math.PI / 2, -(float) Math.PI / 2, (float) Math.PI, (float) Math.PI * 2};
        float worst = 0;
        int differentBits = 0;
        for (int mask = 0; mask < 8; mask++) {
            for (int sample = 0; sample < 1000; sample++) {
                Matrix4f actual = new Matrix4f();
                if (sample % 3 != 0) actual.translation(4, -7, 3);
                if (sample % 3 == 2) actual.rotateXYZ(0.3f, -0.8f, 0.2f).scale(-0.7f, 1.3f, 2.1f);
                Matrix4f expected = new Matrix4f(actual);
                for (int depth = 0; depth < 16; depth++) {
                    float[] v = new float[9];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = sample < special.length ? special[sample] : random.nextFloat() * 12 - 6;
                    }
                    if ((sample & 1) == 0) v[0] = v[1] = v[2] = 0;
                    if ((sample & 2) == 0) v[3] = v[4] = v[5] = 0;
                    for (int axis = 0; axis < 3; axis++) if ((mask & (1 << axis)) == 0) v[6 + axis] = 0;
                    float scale = sample % 3 == 0 ? 0 : sample % 3 == 1 ? 0.0625f : -0.0625f;
                    ModelPartPose.compose(actual, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], scale);
                    expected.translate(v[0], v[1], v[2]).translate(v[3] * scale, v[4] * scale, v[5] * scale);
                    if (v[8] != 0) expected.rotateZ((float) Math.toRadians(v[8] * 57.295776F));
                    if (v[7] != 0) expected.rotateY((float) Math.toRadians(v[7] * 57.295776F));
                    if (v[6] != 0) expected.rotateX((float) Math.toRadians(v[6] * 57.295776F));
                    float[] a = new float[16], b = new float[16];
                    actual.get(a);
                    expected.get(b);
                    for (int i = 0; i < a.length; i++) {
                        float error = Math.abs(a[i] - b[i]);
                        if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) differentBits++;
                        worst = Math.max(worst, error);
                        if (!Float.isFinite(a[i]) || error > 0.00005f) {
                            throw new AssertionError("Original path mismatch: mask=" + mask + " depth=" + depth + " error=" + error);
                        }
                    }
                }
            }
        }
        Matrix4f invalid = new Matrix4f();
        ModelPartPose.compose(invalid, 0, 0, 0, 0, 0, 0, 0, 0, 0, Float.POSITIVE_INFINITY);
        if (invalid.isFinite()) throw new AssertionError("Invalid scaled pivot accepted");
        System.out.println("128,000 original-path comparisons passed; worst component error " + worst
                + "; components with differing bits " + differentBits);
    }

    private static double[] identity() {
        double[] result = new double[16];
        for (int i = 0; i < 4; i++) result[i * 5] = 1;
        return result;
    }

    private static double[] multiply(double[] a, double[] b) {
        double[] result = new double[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                for (int k = 0; k < 4; k++) result[col * 4 + row] += a[k * 4 + row] * b[col * 4 + k];
            }
        }
        return result;
    }
}
