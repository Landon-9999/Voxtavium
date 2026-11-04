package org.taumc.celeritas.impl.render.sky.custom;

final class CustomSkyTransition {
    private boolean initialized;
    private float start;
    private float target;
    private long changedAt;

    float value(boolean matches, long now, float seconds) {
        float next = matches ? 1.0F : 0.0F;
        if (!initialized) {
            initialized = true;
            start = target = next;
            changedAt = now;
            return next;
        }
        float progress = seconds <= 0.0F ? 1.0F
                : Math.min(1.0F, Math.max(0.0F, (now - changedAt) / (seconds * 1.0E9F)));
        float current = start + (target - start) * progress;
        if (next != target) {
            start = current;
            target = next;
            changedAt = now;
        }
        return seconds <= 0.0F ? next : current;
    }
}
