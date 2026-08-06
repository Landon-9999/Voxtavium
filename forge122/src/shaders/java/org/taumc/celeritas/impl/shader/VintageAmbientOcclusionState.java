/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader;

public final class VintageAmbientOcclusionState {
    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);

    private VintageAmbientOcclusionState() {
    }

    public static void begin(boolean separateAo, boolean directionalShading) {
        State state = STATE.get();
        state.separateAo = separateAo;
        state.originalDiffuse = directionalShading;
        state.directionalShading = separateAo && directionalShading;
    }

    public static boolean isSeparateAo() {
        return STATE.get().separateAo;
    }

    public static boolean isDirectionalShading() {
        return STATE.get().directionalShading;
    }

    public static boolean wasDiffuse() {
        return STATE.get().originalDiffuse;
    }

    public static void end() {
        State state = STATE.get();
        state.separateAo = false;
        state.directionalShading = false;
        state.originalDiffuse = false;
    }

    private static final class State {
        private boolean separateAo;
        private boolean directionalShading;
        private boolean originalDiffuse;
    }
}
