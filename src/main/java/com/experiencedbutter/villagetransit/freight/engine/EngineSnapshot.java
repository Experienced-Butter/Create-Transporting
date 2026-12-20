package com.experiencedbutter.villagetransit.freight.engine;

import java.util.List;

/**
 * Point-in-time view of the cycle clock and queues, intended for GUIs ("下一处理周期
 * 倒计时") and diagnostic commands.
 */
public record EngineSnapshot(
        long currentGameTick,
        long cycleTicks,
        long currentCycle,
        long nextCycle,
        long ticksUntilNextCycle,
        double cycleProgress,
        int maxActionsPerTick,
        int pendingCount,
        int dueCount,
        int queuedResultCount,
        int totalActions,
        List<ActionRecord> actions
) {

    public EngineSnapshot {
        actions = List.copyOf(actions);
    }
}
