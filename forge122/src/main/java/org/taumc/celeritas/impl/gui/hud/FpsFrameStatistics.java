package org.taumc.celeritas.impl.gui.hud;

public final class FpsFrameStatistics {
    private boolean started;
    private boolean hasSample;
    private long previousFrame;
    private long elapsed;
    private int frames;
    private long minimum = Long.MAX_VALUE;
    private long maximum;
    private int framesPerSecond;
    private long averageFrameTime;
    private long minimumFrameTime;
    private long maximumFrameTime;

    public boolean recordFrame(long now, int refreshIntervalMillis) {
        if (!this.started) {
            this.started = true;
            this.previousFrame = now;
            return false;
        }

        long duration = now - this.previousFrame;
        if (duration <= 0) {
            return false;
        }
        this.previousFrame = now;
        this.elapsed += duration;
        this.frames++;
        this.minimum = Math.min(this.minimum, duration);
        this.maximum = Math.max(this.maximum, duration);

        if (this.elapsed < refreshIntervalMillis * 1_000_000L) {
            return false;
        }

        this.framesPerSecond = (int) Math.round(this.frames * 1_000_000_000.0 / this.elapsed);
        this.averageFrameTime = this.elapsed / this.frames;
        this.minimumFrameTime = this.minimum;
        this.maximumFrameTime = this.maximum;
        this.hasSample = true;
        this.elapsed = 0;
        this.frames = 0;
        this.minimum = Long.MAX_VALUE;
        this.maximum = 0;
        return true;
    }

    public void reset() {
        this.started = false;
        this.hasSample = false;
        this.previousFrame = 0;
        this.elapsed = 0;
        this.frames = 0;
        this.minimum = Long.MAX_VALUE;
        this.maximum = 0;
        this.framesPerSecond = 0;
        this.averageFrameTime = 0;
        this.minimumFrameTime = 0;
        this.maximumFrameTime = 0;
    }

    public boolean hasSample() {
        return this.hasSample;
    }

    public int framesPerSecond() {
        return this.framesPerSecond;
    }

    public long averageFrameTime() {
        return this.averageFrameTime;
    }

    public long minimumFrameTime() {
        return this.minimumFrameTime;
    }

    public long maximumFrameTime() {
        return this.maximumFrameTime;
    }
}
