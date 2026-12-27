package com.experiencedbutter.villagetransit.freight.engine;

import com.experiencedbutter.villagetransit.freight.FreightSettings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Pure-Java market order operation queue for v0.4: submit, wait, execute in the next
 * 1200-tick cycle, shard across ticks, report feedback.
 *
 * <h2>Cycle clock</h2>
 * <p>Let {@code L = settings.orderCycleTicks()} (default 1200). Cycle {@code C} covers
 * game ticks {@code [C*L, (C+1)*L)}; {@code currentCycle = floor(currentGameTick / L)}.
 * The engine owns no thread and no timer: the integration calls {@link #tick(long)}
 * once per game tick on the server main thread. Before the first {@code tick} call the
 * clock is at the constructor's {@code initialGameTick} (default 0).</p>
 *
 * <h2>Exact submission rule ("本周期提交何时执行")</h2>
 * <p>An action submitted while the engine clock is at tick {@code t} (cycle
 * {@code C = floor(t/L)}) is <strong>never</strong> executed in cycle {@code C}. It gets
 * {@code targetCycle = C + 1}, {@code targetCycleStartTick = (C+1)*L}, and a countdown of
 * {@code (C+1)*L - t} ticks (always in {@code [1, L]}). A submission made right after
 * {@code tick(1200)} (clock already in cycle 1) therefore targets cycle 2 and runs at
 * tick 2400, not in the cycle that is currently in progress.</p>
 *
 * <h2>Execution rule</h2>
 * <p>On each {@code tick(gameTick)} the clock advances to {@code gameTick}, then at most
 * {@code maxActionsPerTick} (default 8) PENDING actions with
 * {@code targetCycle <= currentCycle} are executed through the {@link ActionHandler},
 * lowest sequence first (FIFO). Because submission ticks never decrease, target cycles
 * never decrease with sequence; the eligible set of cycle {@code C} is therefore fixed
 * the moment cycle {@code C} starts, and a backlog from earlier cycles always runs
 * before newer actions. Big clock jumps still get only one tick's budget; the rest of
 * the backlog continues on following ticks.</p>
 *
 * <h2>Idempotency</h2>
 * <p>Each action is removed from the pending queue before the handler is invoked and is
 * never re-queued, so it is applied at most once. Calling {@code tick} again with the
 * same {@code gameTick} is a no-op ({@code advanced=false}, nothing applied, budget not
 * reused). Terminal actions (APPLIED / FAILED / CANCELLED) can never be cancelled or
 * retried.</p>
 *
 * <h2>Threading / integration boundary</h2>
 * <p>This class is not thread-safe on purpose: {@link #submit}, {@link #tick},
 * {@link #cancelPending} and all queries are meant to be called from the server main
 * thread, and the handler runs synchronously inside {@code tick} on that thread. A
 * future optimization may compute pure cycle math or snapshots on a worker thread, but
 * the contract stays: submit on the main thread -&gt; queue -&gt; next cycle -&gt; handler
 * applies world/wallet/order changes in FIFO order on the main thread. Only immutable
 * values ({@link ActionRecord}, {@link ApplyResult}, ids) cross that boundary; mutable
 * domain objects such as {@code FreightOrder} must only be touched by the main thread
 * (build them before submitting, do not mutate them while the action is queued).</p>
 */
public final class MarketCycleEngine {

    /** Default per-tick shard budget. */
    public static final int DEFAULT_MAX_ACTIONS_PER_TICK = 8;

    public static final String MESSAGE_PENDING = "等待处理";
    public static final String MESSAGE_PROCESSING = "处理中";
    public static final String MESSAGE_APPLIED = "已生效";
    public static final String MESSAGE_CANCELLED = "已取消";
    /** Failure reason used when the handler returns {@code null}. */
    public static final String REASON_HANDLER_RETURNED_NULL = "handler_returned_null";
    /** Prefix of the failure reason used when the handler throws a RuntimeException. */
    public static final String REASON_HANDLER_EXCEPTION_PREFIX = "handler_exception: ";

    private static final class Entry {
        final long sequence;
        final String actionId;
        final String type;
        final String orderId;
        final MarketAction action;
        final long submittedGameTick;
        final long submittedCycle;
        final long targetCycle;
        final long targetCycleStartTick;
        ActionStatus status = ActionStatus.PENDING;
        String message = MESSAGE_PENDING;
        Object result;
        Long processedGameTick;

        Entry(long sequence, String actionId, String type, String orderId, MarketAction action,
              long submittedGameTick, long submittedCycle, long targetCycle, long targetCycleStartTick) {
            this.sequence = sequence;
            this.actionId = actionId;
            this.type = type;
            this.orderId = orderId;
            this.action = action;
            this.submittedGameTick = submittedGameTick;
            this.submittedCycle = submittedCycle;
            this.targetCycle = targetCycle;
            this.targetCycleStartTick = targetCycleStartTick;
        }

        ActionRecord snapshot() {
            return new ActionRecord(actionId, sequence, action, type, orderId, submittedGameTick,
                    submittedCycle, targetCycle, targetCycleStartTick, status, message, result,
                    processedGameTick);
        }
    }

    private final FreightSettings settings;
    private final ActionHandler handler;
    private final long cycleTicks;
    private final int maxActionsPerTick;

    /** Every action ever submitted, in sequence order. */
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Entry> byId = new LinkedHashMap<>();
    /** PENDING actions keyed by sequence (ascending = FIFO). */
    private final TreeMap<Long, Entry> pendingBySequence = new TreeMap<>();
    /** Terminal snapshots not yet taken by {@link #drainCompletedResults()}, oldest first. */
    private final Deque<ActionRecord> completedReceipts = new ArrayDeque<>();

    private long currentGameTick;
    private long sequenceCounter;
    private Consumer<ActionRecord> completionListener;

    public MarketCycleEngine(FreightSettings settings, ActionHandler handler) {
        this(settings, handler, DEFAULT_MAX_ACTIONS_PER_TICK, 0L);
    }

    public MarketCycleEngine(FreightSettings settings, ActionHandler handler, int maxActionsPerTick) {
        this(settings, handler, maxActionsPerTick, 0L);
    }

    /**
     * @param settings           supplies {@code orderCycleTicks} (1200 by default)
     * @param handler            applies actions on the calling (main) thread
     * @param maxActionsPerTick  shard budget per {@code tick} call, must be &gt; 0
     * @param initialGameTick    engine clock before the first {@code tick} call, must be &gt;= 0
     */
    public MarketCycleEngine(FreightSettings settings, ActionHandler handler, int maxActionsPerTick,
                             long initialGameTick) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.handler = Objects.requireNonNull(handler, "handler");
        if (maxActionsPerTick <= 0) {
            throw new IllegalArgumentException("maxActionsPerTick must be > 0, got " + maxActionsPerTick);
        }
        if (initialGameTick < 0L) {
            throw new IllegalArgumentException("initialGameTick must be >= 0, got " + initialGameTick);
        }
        this.cycleTicks = settings.orderCycleTicks();
        this.maxActionsPerTick = maxActionsPerTick;
        this.currentGameTick = initialGameTick;
    }

    // ------------------------------------------------------------------ clock

    public FreightSettings settings() {
        return settings;
    }

    /** Cycle length in game ticks ({@code FreightSettings.orderCycleTicks}, default 1200). */
    public long cycleTicks() {
        return cycleTicks;
    }

    public int maxActionsPerTick() {
        return maxActionsPerTick;
    }

    /** Last game tick the engine has advanced to (or the initial tick before any tick call). */
    public long currentGameTick() {
        return currentGameTick;
    }

    /** Cycle containing the current engine tick. Cycle 0 starts at game tick 0. */
    public long currentCycle() {
        return currentGameTick / cycleTicks;
    }

    /** The next cycle that will start: {@code currentCycle() + 1}. */
    public long nextCycle() {
        return currentCycle() + 1L;
    }

    /** Ticks remaining until the next cycle starts, in {@code [1, cycleTicks]}. */
    public long ticksUntilNextCycle() {
        return (currentCycle() + 1L) * cycleTicks - currentGameTick;
    }

    /** Progress through the current cycle, in {@code [0, 1)}. */
    public double cycleProgress() {
        return (double) (currentGameTick % cycleTicks) / (double) cycleTicks;
    }

    /** Cycle number that contains the given absolute game tick. */
    public long cycleOf(long gameTick) {
        if (gameTick < 0L) {
            throw new IllegalArgumentException("gameTick must be >= 0, got " + gameTick);
        }
        return gameTick / cycleTicks;
    }

    /** First game tick of the given cycle. */
    public long cycleStartTick(long cycle) {
        if (cycle < 0L) {
            throw new IllegalArgumentException("cycle must be >= 0, got " + cycle);
        }
        return cycle * cycleTicks;
    }

    /** Ticks from the current clock until the given cycle starts; 0 if it has already started. */
    public long ticksUntilCycle(long targetCycle) {
        if (targetCycle < 0L) {
            throw new IllegalArgumentException("targetCycle must be >= 0, got " + targetCycle);
        }
        long remaining = targetCycle * cycleTicks - currentGameTick;
        return Math.max(0L, remaining);
    }

    // ------------------------------------------------------------------ submit / cancel

    /**
     * Queues an action for the <strong>next</strong> processing cycle and returns immediate
     * PENDING feedback. Never applies anything by itself.
     *
     * @throws NullPointerException     if {@code action} is null
     * @throws IllegalArgumentException if {@code action.type()} is null or blank
     */
    public SubmissionReceipt submit(MarketAction action) {
        Objects.requireNonNull(action, "action");
        String type = action.type();
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("action.type() must not be blank");
        }
        String orderId = action.orderId();
        if (orderId != null && orderId.isBlank()) {
            orderId = null;
        }
        long submittedTick = currentGameTick;
        long submittedCycle = submittedTick / cycleTicks;
        long targetCycle = submittedCycle + 1L;
        long targetStartTick = targetCycle * cycleTicks;
        long sequence = ++sequenceCounter;
        String actionId = "act-" + sequence;
        Entry entry = new Entry(sequence, actionId, type, orderId, action, submittedTick, submittedCycle,
                targetCycle, targetStartTick);
        entries.add(entry);
        byId.put(actionId, entry);
        pendingBySequence.put(sequence, entry);
        long countdown = targetStartTick - submittedTick;
        return new SubmissionReceipt(actionId, sequence, type, orderId, ActionStatus.PENDING,
                MESSAGE_PENDING, submittedTick, submittedCycle, targetCycle, targetStartTick, countdown,
                entry.snapshot());
    }

    /**
     * Cancels a PENDING action so it is never applied. Terminal actions (APPLIED, FAILED,
     * CANCELLED), an action currently inside the handler, and unknown ids are rejected
     * with a {@link CancelOutcome} describing why. A successful cancellation also emits
     * a CANCELLED receipt to {@link #drainCompletedResults()} / the completion listener.
     */
    public CancelOutcome cancelPending(String actionId) {
        Objects.requireNonNull(actionId, "actionId");
        Entry entry = byId.get(actionId);
        if (entry == null) {
            return CancelOutcome.rejected(actionId, null, CancelOutcome.REASON_NOT_FOUND);
        }
        switch (entry.status) {
            case PENDING -> {
                pendingBySequence.remove(entry.sequence);
                entry.status = ActionStatus.CANCELLED;
                entry.message = MESSAGE_CANCELLED;
                ActionRecord snapshot = entry.snapshot();
                recordCompleted(snapshot);
                return CancelOutcome.cancelled(snapshot);
            }
            case PROCESSING -> {
                return CancelOutcome.rejected(actionId, entry.snapshot(), CancelOutcome.REASON_PROCESSING);
            }
            case APPLIED -> {
                return CancelOutcome.rejected(actionId, entry.snapshot(),
                        CancelOutcome.REASON_ALREADY_APPLIED);
            }
            case FAILED -> {
                return CancelOutcome.rejected(actionId, entry.snapshot(),
                        CancelOutcome.REASON_ALREADY_FAILED);
            }
            case CANCELLED -> {
                return CancelOutcome.rejected(actionId, entry.snapshot(),
                        CancelOutcome.REASON_ALREADY_CANCELLED);
            }
            default -> throw new IllegalStateException("unknown action status: " + entry.status);
        }
    }

    // ------------------------------------------------------------------ tick

    /**
     * Advances the cycle clock to {@code gameTick} and applies up to
     * {@code maxActionsPerTick} due PENDING actions (FIFO) through the handler.
     *
     * @throws IllegalArgumentException if {@code gameTick} is negative or earlier than the
     *                                  current engine tick
     */
    public TickResult tick(long gameTick) {
        if (gameTick < 0L) {
            throw new IllegalArgumentException("gameTick must be >= 0, got " + gameTick);
        }
        if (gameTick < currentGameTick) {
            throw new IllegalArgumentException(
                    "gameTick must not move backwards: " + gameTick + " < " + currentGameTick);
        }
        long cycle = gameTick / cycleTicks;
        if (gameTick == currentGameTick) {
            // Repeated call for the same tick: never re-apply, never grant extra budget.
            return new TickResult(gameTick, cycle, false, maxActionsPerTick, 0, 0, 0,
                    countDue(cycle), pendingBySequence.size(), List.of());
        }
        currentGameTick = gameTick;
        List<ActionRecord> outcomes = new ArrayList<>();
        int attempted = 0;
        int applied = 0;
        int failed = 0;
        while (attempted < maxActionsPerTick) {
            Map.Entry<Long, Entry> head = pendingBySequence.firstEntry();
            if (head == null) {
                break;
            }
            Entry entry = head.getValue();
            if (entry.targetCycle > cycle) {
                // Target cycle is non-decreasing with sequence, so nothing behind the head is due.
                break;
            }
            pendingBySequence.remove(head.getKey());
            ActionRecord outcome = process(entry, gameTick);
            outcomes.add(outcome);
            attempted++;
            if (outcome.status() == ActionStatus.APPLIED) {
                applied++;
            } else {
                failed++;
            }
        }
        return new TickResult(gameTick, cycle, true, maxActionsPerTick, attempted, applied, failed,
                countDue(cycle), pendingBySequence.size(), outcomes);
    }

    private ActionRecord process(Entry entry, long gameTick) {
        entry.status = ActionStatus.PROCESSING;
        entry.message = MESSAGE_PROCESSING;
        ApplyResult result;
        try {
            result = handler.apply(entry.action);
        } catch (RuntimeException ex) {
            result = ApplyResult.failed(REASON_HANDLER_EXCEPTION_PREFIX + describeException(ex));
        }
        if (result == null) {
            result = ApplyResult.failed(REASON_HANDLER_RETURNED_NULL);
        }
        entry.processedGameTick = gameTick;
        if (result.success()) {
            entry.status = ActionStatus.APPLIED;
            entry.message = MESSAGE_APPLIED;
            entry.result = result.result();
        } else {
            entry.status = ActionStatus.FAILED;
            entry.message = result.reason();
            entry.result = result.result() != null ? result.result() : result.reason();
        }
        ActionRecord snapshot = entry.snapshot();
        recordCompleted(snapshot);
        return snapshot;
    }

    private static String describeException(RuntimeException ex) {
        String message = ex.getMessage();
        String name = ex.getClass().getSimpleName();
        return message == null || message.isBlank() ? name : name + ": " + message;
    }

    private void recordCompleted(ActionRecord snapshot) {
        completedReceipts.addLast(snapshot);
        Consumer<ActionRecord> listener = completionListener;
        if (listener != null) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException ignored) {
                // A misbehaving listener must never corrupt the queue or lose the receipt.
            }
        }
    }

    private int countDue(long cycle) {
        int due = 0;
        for (Entry entry : pendingBySequence.values()) {
            if (entry.targetCycle > cycle) {
                break;
            }
            due++;
        }
        return due;
    }

    // ------------------------------------------------------------------ queries

    /** Snapshot of one action by id, or empty if the id is unknown. */
    public Optional<ActionRecord> action(String actionId) {
        Objects.requireNonNull(actionId, "actionId");
        Entry entry = byId.get(actionId);
        return entry == null ? Optional.empty() : Optional.of(entry.snapshot());
    }

    /** Like {@link #action(String)} but throws {@link NoSuchElementException} for unknown ids. */
    public ActionRecord requireAction(String actionId) {
        return action(actionId)
                .orElseThrow(() -> new NoSuchElementException("unknown actionId: " + actionId));
    }

    /** Current status of one action, or empty if the id is unknown. */
    public Optional<ActionStatus> status(String actionId) {
        Objects.requireNonNull(actionId, "actionId");
        Entry entry = byId.get(actionId);
        return entry == null ? Optional.empty() : Optional.of(entry.status);
    }

    /** PENDING actions in FIFO (sequence) order; does not include PROCESSING or terminal actions. */
    public List<ActionRecord> pendingActions() {
        List<ActionRecord> out = new ArrayList<>(pendingBySequence.size());
        for (Entry entry : pendingBySequence.values()) {
            out.add(entry.snapshot());
        }
        return Collections.unmodifiableList(out);
    }

    public int pendingCount() {
        return pendingBySequence.size();
    }

    /** Number of PENDING actions whose target cycle has already started (waiting for budget). */
    public int dueCount() {
        return countDue(currentCycle());
    }

    /** True when the action exists, is PENDING, and its target cycle has already started. */
    public boolean isDue(String actionId) {
        Objects.requireNonNull(actionId, "actionId");
        Entry entry = byId.get(actionId);
        return entry != null && entry.status == ActionStatus.PENDING
                && entry.targetCycle <= currentCycle();
    }

    /**
     * Countdown in ticks until the action becomes eligible (0 when its cycle has already
     * started); empty when the id is unknown or the action is no longer PENDING.
     */
    public OptionalLong ticksUntilProcessing(String actionId) {
        Objects.requireNonNull(actionId, "actionId");
        Entry entry = byId.get(actionId);
        if (entry == null || entry.status != ActionStatus.PENDING) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.max(0L, entry.targetCycleStartTick - currentGameTick));
    }

    /** All actions ever submitted, in sequence (FIFO) order. */
    public List<ActionRecord> allActions() {
        List<ActionRecord> out = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            out.add(entry.snapshot());
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Takes (and clears) the terminal receipts — APPLIED, FAILED and CANCELLED — in the
     * order they completed. Used by GUIs / notifications to show "已生效" or the failure
     * reason exactly once.
     */
    public List<ActionRecord> drainCompletedResults() {
        if (completedReceipts.isEmpty()) {
            return List.of();
        }
        List<ActionRecord> out = new ArrayList<>(completedReceipts);
        completedReceipts.clear();
        return Collections.unmodifiableList(out);
    }

    /** Non-destructive view of the receipts waiting in {@link #drainCompletedResults()}. */
    public List<ActionRecord> peekCompletedResults() {
        return Collections.unmodifiableList(new ArrayList<>(completedReceipts));
    }

    public int queuedResultCount() {
        return completedReceipts.size();
    }

    /**
     * Optional callback invoked for every terminal outcome (APPLIED / FAILED / CANCELLED)
     * at the moment it completes, on the same thread. Pass {@code null} to clear.
     */
    public void setCompletionListener(Consumer<ActionRecord> completionListener) {
        this.completionListener = completionListener;
    }

    /** Point-in-time view of clock and queues for GUIs and status commands. */
    public EngineSnapshot snapshot() {
        long cycle = currentCycle();
        return new EngineSnapshot(currentGameTick, cycleTicks, cycle, cycle + 1L, ticksUntilNextCycle(),
                cycleProgress(), maxActionsPerTick, pendingBySequence.size(), countDue(cycle),
                completedReceipts.size(), entries.size(), allActions());
    }
}
