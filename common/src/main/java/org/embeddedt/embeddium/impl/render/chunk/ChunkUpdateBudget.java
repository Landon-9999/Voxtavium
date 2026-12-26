package org.embeddedt.embeddium.impl.render.chunk;

public final class ChunkUpdateBudget {
    private static final long MIN_BUDGET_NANOS = 250_000L;
    private static final long MAX_BUDGET_NANOS = 2_000_000L;
    private static final long RECOVERY_STEP_NANOS = 125_000L;
    private boolean initialized;
    private long previousFrameStart;
    private long baselineFrameNanos = 16_666_667L;
    private long budgetNanos = 1_000_000L;
    private long preparationNanos;
    private long uploadNanos;
    private long preparationEstimate = 250_000L;
    private long uploadEstimate = 250_000L;
    private int deferredPreparations;

    public void beginFrame(long now) {
        if (this.initialized) {
            long elapsed = Math.max(1L, now - this.previousFrameStart);
            long otherWork = Math.max(1_000_000L, Math.min(100_000_000L,
                    elapsed - this.preparationNanos - this.uploadNanos));
            if (otherWork < this.baselineFrameNanos) {
                this.baselineFrameNanos = otherWork;
            } else {
                this.baselineFrameNanos += (otherWork - this.baselineFrameNanos) / 64;
            }
            long target = Math.max(MIN_BUDGET_NANOS, Math.min(MAX_BUDGET_NANOS, this.baselineFrameNanos / 10));
            if (otherWork > this.baselineFrameNanos + this.baselineFrameNanos / 2) {
                this.budgetNanos = Math.max(MIN_BUDGET_NANOS, this.budgetNanos / 2);
            } else {
                this.budgetNanos = Math.min(target, this.budgetNanos + RECOVERY_STEP_NANOS);
            }
        }
        this.initialized = true;
        this.previousFrameStart = now;
        this.preparationNanos = 0L;
        this.uploadNanos = 0L;
        this.deferredPreparations = 0;
    }

    public boolean canPrepare() {
        return this.deferredPreparations == 0 || this.preparationNanos + this.preparationEstimate <= this.budgetNanos / 2;
    }

    public void recordPreparation(long durationNanos, boolean immediate) {
        long duration = Math.max(1L, durationNanos);
        this.preparationNanos += duration;
        if (!immediate) {
            this.preparationEstimate = estimate(this.preparationEstimate, duration);
            this.deferredPreparations++;
        }
    }

    public int uploadLimit(int available) {
        if (available <= 0) return 0;
        long remaining = Math.max(0L, this.budgetNanos - this.preparationNanos - this.uploadNanos);
        return (int) Math.min(available, Math.max(1L, remaining / this.uploadEstimate));
    }

    public void recordUpload(long durationNanos, int count) {
        if (count <= 0) return;
        long duration = Math.max(1L, durationNanos);
        this.uploadNanos += duration;
        this.uploadEstimate = estimate(this.uploadEstimate, Math.max(1L, duration / count));
    }

    private static long estimate(long previous, long observed) {
        return Math.max(1L, previous + (observed - previous) / 4);
    }
}
