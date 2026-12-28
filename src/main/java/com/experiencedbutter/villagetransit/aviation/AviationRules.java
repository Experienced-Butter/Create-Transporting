package com.experiencedbutter.villagetransit.aviation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

/** Aviation economy decisions, independent of Minecraft. */
public final class AviationRules {
    private AviationRules() {}

    public static boolean isAircraft(double maxClearance, int threshold) {
        return threshold >= 0 && Double.isFinite(maxClearance) && maxClearance > threshold;
    }

    /** Scale zero disables fatigue; one uses the full train penalty. */
    public static double scaledRouteFactor(double trainFactor, double scale) {
        trainFactor = Double.isFinite(trainFactor) ? Math.clamp(trainFactor, 0.0, 1.0) : 0.0;
        if (scale <= 0.0) return 1.0;
        if (!Double.isFinite(scale) || scale >= 1.0) return trainFactor;
        return 1.0 - (1.0 - trainFactor) * scale;
    }

    /** At least one second per cycle; invalid measurements cannot earn a bonus. */
    public static double speedFactor(long ticks, double distance, double bonus) {
        if (ticks < 0L || !Double.isFinite(bonus) || !Double.isFinite(distance) || bonus <= 0.0 || distance <= 0.0) {
            return 1.0;
        }
        double speed = distance / Math.max(1.0, ticks / 20.0);
        if (speed <= 6.0) return 1.0;
        double factor = 1.0 + bonus * (1.0 - Math.exp(-(speed - 6.0) / 16.0));
        return Math.min(1.0 + bonus, factor);
    }

    /**
     * Returns {ownerBase, eachRider, remainder}. Owner receives base + remainder, or the
     * whole amount if alone. Without an owner the first remainder riders in UUID natural
     * order receive one extra cent each. No recipient or non-positive total: all zero.
     */
    public static long[] splitTotal(long total, double ownerShare, boolean hasOwner, int riders) {
        if (total <= 0L || (!hasOwner && riders <= 0)) return new long[3];
        if (riders <= 0) return new long[] {total, 0L, 0L};
        long owner = 0L;
        if (hasOwner && ownerShare > 0.0) {
            // Round the configured decimal once without losing cents above 2^53.
            owner = ownerShare >= 1.0 ? total : BigDecimal.valueOf(total).multiply(BigDecimal.valueOf(ownerShare))
                    .setScale(0, RoundingMode.HALF_UP).longValueExact();
        }
        long pool = total - owner;
        return new long[] {owner, pool / riders, pool % riders};
    }

    /** Online identity wins, then the persisted directory, then the optional vanilla cache. */
    static UUID resolveOwner(String name, Function<String, UUID> online, Function<String, UUID> directory,
                             Function<String, UUID> cache) {
        if (name == null || name.isBlank()) return null;
        String key = name.strip();
        UUID id = online.apply(key);
        if (id == null) id = directory.apply(key);
        return id != null || cache == null ? id : cache.apply(key);
    }

    /** Add non-negative fare components without wrapping into debt. */
    static long addFare(long total, long amount) {
        if (amount <= 0L) return total;
        return total > Long.MAX_VALUE - amount ? Long.MAX_VALUE : total + amount;
    }

    /** Both balance + amount and maxBalance - balance can overflow for wallets in debt. */
    static long creditable(long balance, long maxBalance, long amount) {
        if (amount <= 0L || balance >= maxBalance || maxBalance < 0L) return 0L;
        return balance <= maxBalance - amount ? amount : maxBalance - balance;
    }

    @FunctionalInterface
    interface Credit {
        /** Return the actual wallet increase in [0, amount]. */
        long apply(UUID id, long amount);
    }

    record Settlement(long ownerTotal, long ridersShare, int riders, long unallocated) {
        long total() { return ownerTotal + ridersShare; }
    }

    /** One server-thread window per structure. Only real credits start or consume the window. */
    static final class HourlyWindow {
        private static final long HOUR_TICKS = 72_000L;
        private long start;
        private long credited;

        Settlement settle(long requested, int cap, long nowTick, UUID owner, boolean requireOwner,
                          double ownerShare, Collection<UUID> aboard, Credit credit) {
            TreeSet<UUID> riders = new TreeSet<>();
            for (UUID id : aboard) {
                if (id != null && !id.equals(owner)) riders.add(id);
            }
            requested = Math.max(0L, requested);
            if (requested == 0L || (owner == null && (requireOwner || riders.isEmpty()))) {
                return new Settlement(0L, 0L, riders.size(), requested);
            }
            if (nowTick < start || Long.compareUnsigned(nowTick - start, HOUR_TICKS) >= 0) {
                credited = 0L;
            }
            long total = cap > 0 ? Math.min(requested, Math.max(0L, cap - credited)) : requested;
            long[] split = splitTotal(total, ownerShare, owner != null, riders.size());
            long ownerDue = owner == null ? 0L : split[0] + split[2];
            long ownerPaid = ownerDue == 0L ? 0L : credit.apply(owner, ownerDue);
            long ridersPaid = 0L;
            int index = 0;
            for (UUID id : riders) {
                long due = split[1] + (owner == null && index < split[2] ? 1L : 0L);
                if (due > 0L) ridersPaid += credit.apply(id, due);
                index++;
            }
            long paid = ownerPaid + ridersPaid;
            if (cap > 0 && paid > 0L) {
                if (credited == 0L) start = nowTick;
                credited += paid;
            }
            return new Settlement(ownerPaid, ridersPaid, riders.size(), requested - paid);
        }
    }
}
