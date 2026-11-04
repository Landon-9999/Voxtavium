package org.taumc.celeritas.impl.render.sky.custom;

final class CustomSkyClock {
    private static final double NANOS_PER_TICK = 50_000_000.0;
    private static final double MAX_FRAME_TICKS = 1.0;
    private static final double CATCH_UP_RATE = 2.0;
    private static final long MAX_TIME_CORRECTION_TICKS = 20;

    private boolean initialized;
    private boolean daylightCycle;
    private long previousTime;
    private long previousTotalTime;
    private float previousPartialTicks;
    private long previousFrameTime;
    private double lag;
    private long time;
    private float partialTicks;

    void reset() {
        initialized = false;
    }

    void update(long worldTime, long totalTime, float tickDelta, long now, boolean paused, boolean daylightCycle) {
        long timeDelta = worldTime - previousTime;
        long totalDelta = totalTime - previousTotalTime;
        if (!initialized || !daylightCycle || daylightCycle != this.daylightCycle
                || Math.abs((double) timeDelta - totalDelta) > MAX_TIME_CORRECTION_TICKS) {
            lag = 0;
            time = worldTime;
            partialTicks = daylightCycle ? tickDelta : 0;
        } else {
            lag += timeDelta + (double) tickDelta - previousPartialTicks;
            if (!paused) {
                double elapsed = Math.max(0L, now - previousFrameTime) / NANOS_PER_TICK;
                double advance = Math.max(0.0, Math.min(lag, Math.min(elapsed, MAX_FRAME_TICKS) * CATCH_UP_RATE));
                lag -= advance;
            }
            double relativeTime = tickDelta - lag;
            long wholeTicks = (long) Math.floor(relativeTime);
            time = worldTime + wholeTicks;
            partialTicks = (float) (relativeTime - wholeTicks);
        }
        initialized = true;
        this.daylightCycle = daylightCycle;
        previousTime = worldTime;
        previousTotalTime = totalTime;
        previousPartialTicks = tickDelta;
        previousFrameTime = now;
    }

    long worldTime() {
        return time;
    }

    float partialTicks() {
        return partialTicks;
    }
}
