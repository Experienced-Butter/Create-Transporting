package com.experiencedbutter.villagetransit.aviation;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AviationSettlementRegressionTest {
    private static final UUID O = new UUID(0, 9), A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);

    private static class Wallet implements AviationRules.Credit {
        final Map<UUID, Long> entries = new HashMap<>();
        @Override public long apply(UUID id, long amount) {
            assertNotNull(id);
            assertTrue(amount > 0L);
            assertNull(entries.put(id, amount), "duplicate credit");
            return amount;
        }
        long sum() { return entries.values().stream().mapToLong(Long::longValue).reduce(0L, Math::addExact); }
    }

    @Test void unnamedRemainderGoesToFirstDistinctUuids() {
        assertArrayEquals(new long[] {0, 33, 2}, AviationRules.splitTotal(101, 0.6, false, 3));
        Wallet w = new Wallet();
        var p = new AviationRules.HourlyWindow().settle(101, 0, 1, null, false, 0.6,
                Arrays.asList(C, B, A, null, A, C), w);
        assertEquals(Map.of(A, 34L, B, 34L, C, 33L), w.entries);
        assertEquals(new AviationRules.Settlement(0, 101, 3, 0), p);
        assertEquals(101, w.sum());
        Wallet small = new Wallet();
        new AviationRules.HourlyWindow().settle(2, 0, 1, null, false, 1, List.of(B, A, C), small);
        assertEquals(Map.of(A, 1L, B, 1L), small.entries);
    }

    @Test void ownerIsNotAlsoARiderAndGetsRemainderInOneCredit() {
        Wallet w = new Wallet();
        var p = new AviationRules.HourlyWindow().settle(101, 0, 1, O, true, 0.6, List.of(C, O, A, O, B, A), w);
        assertEquals(Map.of(O, 62L, A, 13L, B, 13L, C, 13L), w.entries);
        assertEquals(new AviationRules.Settlement(62, 39, 3, 0), p);
        assertEquals(w.sum(), p.total());
        var alone = new AviationRules.HourlyWindow().settle(101, 0, 1, O, true, 0, List.of(O), new Wallet());
        assertEquals(new AviationRules.Settlement(101, 0, 0, 0), alone);
    }

    @Test void conservationAcrossRiderCountsAndShares() {
        for (int n = 1; n <= 3; n++) {
            for (UUID owner : new UUID[] {null, O}) {
                for (double share : new double[] {-1, 0, .5, .6, 1, 2, Double.NaN, Double.POSITIVE_INFINITY}) {
                    for (long total : new long[] {0, 1, 2, 3, 30, 101, Long.MAX_VALUE - 1, Long.MAX_VALUE}) {
                        Wallet w = new Wallet();
                        var p = new AviationRules.HourlyWindow().settle(total, 0, 0, owner, false, share,
                                List.of(C, A, B).subList(0, n), w);
                        assertEquals(total, w.sum());
                        assertEquals(total, p.total());
                        assertEquals(w.entries.getOrDefault(O, 0L).longValue(), p.ownerTotal());
                        assertEquals(total - p.ownerTotal(), p.ridersShare());
                        assertEquals(0, p.unallocated());
                        assertEquals(n, p.riders());
                    }
                }
            }
        }
    }

    @Test void noPayeeAndRequiredOwnerConsumeNeitherCreditsNorTime() {
        var h = new AviationRules.HourlyWindow();
        AviationRules.Credit unused = (id, amount) -> fail("unexpected wallet write");
        assertEquals(new AviationRules.Settlement(0, 0, 0, 100),
                h.settle(100, 100, 0, null, false, .5, List.of(), unused));
        assertEquals(new AviationRules.Settlement(0, 0, 1, 100),
                h.settle(100, 100, 1, null, true, .5, List.of(A), unused));
        assertEquals(100, h.settle(100, 100, 10, O, true, .5, List.of(), new Wallet()).total());
        assertEquals(0, h.settle(100, 100, 72009, O, true, .5, List.of(), unused).total());
        assertEquals(100, h.settle(100, 100, 72010, O, true, .5, List.of(), new Wallet()).total());
        assertEquals(100, h.settle(100, 100, 5, O, true, .5, List.of(), new Wallet()).total());
    }

    @Test void capConsumesActualIncreasesOnlyAndKeepsUnpaidExplicit() {
        var h = new AviationRules.HourlyWindow();
        var p = h.settle(200, 100, 1, O, true, .5, List.of(A, B),
                (id, due) -> AviationRules.creditable(id.equals(O) ? 99 : id.equals(A) ? 100 : 0, 100, due));
        assertEquals(new AviationRules.Settlement(1, 25, 2, 174), p);
        assertEquals(200, p.total() + p.unallocated());
        var next = h.settle(100, 100, 2, null, false, .5, List.of(C), new Wallet());
        assertEquals(new AviationRules.Settlement(0, 74, 1, 26), next);
        assertEquals(0, h.settle(100, 100, 3, O, true, .5, List.of(), new Wallet()).total());
        assertEquals(1, AviationRules.creditable(Long.MAX_VALUE - 1, Long.MAX_VALUE, 20));
        assertEquals(Long.MAX_VALUE, AviationRules.creditable(Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(0, AviationRules.creditable(101, 100, 20));
        assertEquals(Long.MAX_VALUE, AviationRules.addFare(Long.MAX_VALUE - 2, 10));
        assertEquals(3, AviationRules.addFare(3, -20));
    }

    @Test void ownerLookupHandlesMissingProfileCacheAndRespectsOrder() {
        assertNull(AviationRules.resolveOwner("  ", key -> O, key -> A, null));
        assertNull(AviationRules.resolveOwner("missing", key -> null, key -> null, null));
        assertEquals(O, AviationRules.resolveOwner(" abc ", key -> key.equals("abc") ? O : null, key -> A, key -> B));
        assertEquals(A, AviationRules.resolveOwner("abc", key -> null, key -> A, null));
        assertEquals(B, AviationRules.resolveOwner("abc", key -> null, key -> null, key -> B));
    }

    @Test void edgeRulesDoNotCreateOrLoseCents() {
        assertArrayEquals(new long[3], AviationRules.splitTotal(10, .5, false, -1));
        assertArrayEquals(new long[3], AviationRules.splitTotal(Long.MIN_VALUE, .5, true, 3));
        assertArrayEquals(new long[] {10, 0, 0}, AviationRules.splitTotal(10, 0, true, -1));
        assertArrayEquals(new long[] {51, 25, 0}, AviationRules.splitTotal(101, .5, true, 2));
        assertArrayEquals(new long[] {0, 50, 1}, AviationRules.splitTotal(101, Double.NaN, true, 2));
        assertArrayEquals(new long[] {101, 0, 0}, AviationRules.splitTotal(101, 1.1, true, 2));
        assertEquals(15, AviationRules.splitTotal(50, .29, true, 1)[0]);
        assertEquals(1L << 62, AviationRules.splitTotal(Long.MAX_VALUE, .5, true, 1)[0]);
        assertFalse(AviationRules.isAircraft(Double.POSITIVE_INFINITY, 30));
        assertFalse(AviationRules.isAircraft(0, -1));
        assertFalse(AviationRules.isAircraft(30, 30));
        assertTrue(AviationRules.isAircraft(Math.nextUp(30.0), 30));
        assertEquals(1.0, AviationRules.speedFactor(-1, 100, .6));
        assertEquals(1.0, AviationRules.speedFactor(20, Double.NaN, .6));
        assertEquals(1.0, AviationRules.speedFactor(20, 100, Double.POSITIVE_INFINITY));
        assertEquals(.5, AviationRules.scaledRouteFactor(.5, Double.NaN));
        assertEquals(0.0, AviationRules.scaledRouteFactor(Double.NaN, 1));
        assertEquals(1.0, AviationRules.scaledRouteFactor(2, .5));
    }
}
