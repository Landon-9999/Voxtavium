package org.taumc.celeritas.impl.render.sky.custom;

final class CustomSkyClock {
    private static final double NANOS_PER_TICK = 50_000_000.0;
    private static final double MIN_FRAME_BUDGET_TICKS = 1.0;
    private static final double CATCH_UP_RATE = 2.0;

    private boolean initialized;
    private boolean daylightCycle;
    private long previousTime;
    private long previousTotalTime;
    private float previousPartialTicks;
    private long previousFrameTime;
    private double previousFrameTicks;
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
                || timeDelta != totalDelta) {
            lag = 0;
            time = worldTime;
            partialTicks = daylightCycle ? tickDelta : 0;
            previousFrameTicks = 0;
            previousFrameTime = now;
        } else {
            double sourceDelta = timeDelta + (double) tickDelta - previousPartialTicks;
            lag += sourceDelta;
            if (paused) {
                previousFrameTicks = 0;
                previousFrameTime = now;
            } else if (sourceDelta != 0.0) {
                double elapsed = Math.max(0L, now - previousFrameTime) / NANOS_PER_TICK;
                double budget = Math.min(elapsed, Math.max(MIN_FRAME_BUDGET_TICKS, previousFrameTicks)) * CATCH_UP_RATE;
                lag -= Math.max(0.0, Math.min(lag, budget));
                previousFrameTicks = elapsed;
                previousFrameTime = now;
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
    }

    long worldTime() {
        return time;
    }

    float partialTicks() {
        return partialTicks;
    }
}
