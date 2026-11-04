package org.embeddedt.embeddium.impl.render.chunk.compile.executor;

final class ChunkSchedulingController {
    private static final int MIN_TASKS_PER_WORKER = 2;
    private static final int MAX_TASKS_PER_WORKER = 8;

    private final int workerCount;
    private final int floor;
    private final int ceiling;
    private int target;
    private int pendingUploads;
    private int remainingAdmissions;

    ChunkSchedulingController(int workerCount) {
        this.workerCount = Math.max(0, workerCount);
        int effectiveWorkers = Math.max(1, this.workerCount);
        this.floor = (int) Math.min(Integer.MAX_VALUE, (long) effectiveWorkers * MIN_TASKS_PER_WORKER);
        this.ceiling = (int) Math.min(Integer.MAX_VALUE, (long) effectiveWorkers * MAX_TASKS_PER_WORKER);
        this.target = this.floor;
        this.remainingAdmissions = this.floor;
    }

    void tick(int retainedJobs, int pendingUploads, boolean workersStarved,
              boolean dispatchBudgetLimited) {
        this.pendingUploads = Math.max(0, pendingUploads);
        int workerJobs = Math.max(0, retainedJobs);

        if (this.workerCount == 0) {
            this.target = this.floor;
        } else if (this.pendingUploads > 0 || workerJobs > this.floor || !dispatchBudgetLimited) {
            int gap = this.target - this.floor;
            this.target -= gap - gap / 2;
        } else if (workersStarved) {
            this.target = (int) Math.min(this.ceiling, (long) this.target + this.workerCount);
        }

        this.remainingAdmissions = (int) Math.max(0L, (long) this.target - workerJobs - this.pendingUploads);
    }

    int getSchedulingBudget(int retainedJobs) {
        long outstanding = (long) Math.max(0, retainedJobs) + this.pendingUploads;
        return Math.min(this.remainingAdmissions, (int) Math.max(0L, this.target - outstanding));
    }

    void onJobScheduled() {
        if (this.remainingAdmissions > 0) {
            this.remainingAdmissions--;
        }
    }

    int getTargetQueueSize() {
        return this.target;
    }
}
