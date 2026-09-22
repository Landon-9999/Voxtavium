// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.compat.dh.DistantHorizonsClipPlanes;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class DistantHorizonsClipPlanesTest {
    public static void main(String[] args) {
        DistantHorizonsClipPlanes state = new DistantHorizonsClipPlanes();
        float[] live = {24.0f, 6516.696f};
        int[] reads = {0};
        var early = state.get(10, () -> { reads[0]++; return live[0]; }, () -> live[1]);
        Matrix4f fogInverse = projection(early).invert();
        live[0] = 19.2f;
        var terrain = state.get(10, () -> { reads[0]++; return live[0]; }, () -> live[1]);
        var water = state.get(10, () -> live[0], () -> live[1]);
        if (reads[0] != 1 || early != terrain || terrain != water) {
            throw new AssertionError("Frame did not retain one set of clip planes");
        }
        Matrix4f oldDraw = projection(new DistantHorizonsClipPlanes.Planes(live[0], live[1]));
        float oldError = error(oldDraw, fogInverse, new Vector3f(40, 20, -512));
        if (oldError < 50) throw new AssertionError("Missing original distance mismatch: " + oldError);
        for (Vector3f position : new Vector3f[]{
                new Vector3f(40, 20, -512), new Vector3f(-250, 80, -2048), new Vector3f(0, 0, -64)}) {
            float error = error(projection(terrain), fogInverse, position);
            if (error > 0.1f) throw new AssertionError("Incorrect reconstructed position: " + error);
        }
        live[1] = 4096;
        var next = state.get(11, () -> live[0], () -> live[1]);
        equal(19.2f, next.near());
        equal(4096, next.far());
        equal(24, early.near());
        state.clear();
        live[0] = 8;
        equal(8, state.get(11, () -> live[0], () -> live[1]).near());
        state.get(720719, () -> live[0], () -> live[1]);
        live[0] = 12;
        equal(12, state.get(0, () -> live[0], () -> live[1]).near());
        System.out.println("PASS: movement depth reconstruction, opaque/translucent agreement, next frame, reload and counter wrap; original error=" + oldError);
    }

    private static Matrix4f projection(DistantHorizonsClipPlanes.Planes planes) {
        return new Matrix4f().setPerspective((float) Math.toRadians(70), 16.0f / 9, planes.near(), planes.far());
    }

    private static float error(Matrix4f draw, Matrix4f inverse, Vector3f position) {
        Vector3f reconstructed = draw.transformProject(position, new Vector3f());
        inverse.transformProject(reconstructed);
        return reconstructed.distance(position);
    }

    private static void equal(float expected, float actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }
}
