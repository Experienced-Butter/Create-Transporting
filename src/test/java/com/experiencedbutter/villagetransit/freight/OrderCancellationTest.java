package com.experiencedbutter.villagetransit.freight;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Organization demand can be accepted, withdrawn by accepter back to OPEN, then accepted again. */
class OrderCancellationTest {

    @Test
    void accepterWithdrawalReopensOrderForAnotherAcceptor() {
        FreightSettings s = FreightSettings.DEFAULTS;
        FreightOrder order = FreightOrder.organizationDemand("ord-1",
                TradeEntityRef.organization("buyer-org"),
                List.of(OrderLine.of("minecraft:bread", 10)),
                Set.of("m1/box"), Set.of("m1"), 1000L, 100L, 10_000L, s);
        assertEquals(OrderStatus.OPEN, order.status());
        assertTrue(order.lockOrganization("seller-a", Map.of("alice", 10000)));
        assertEquals(OrderStatus.LOCKED, order.status());
        assertTrue(order.lockedOrganizationId().isPresent());
        assertTrue(order.reopenByAccepterCancel(11_000L));
        assertEquals(OrderStatus.OPEN, order.status());
        assertFalse(order.seller().isPresent());
        assertFalse(order.lockedOrganizationId().isPresent());
        assertTrue(order.lockOrganization("seller-b", Map.of("bob", 10000)));
        assertEquals("seller-b", order.lockedOrganizationId().orElseThrow());
        assertTrue(order.cancel(12_000L));
        assertEquals(OrderStatus.CANCELLED, order.status());
        assertFalse(order.reopenByAccepterCancel(13_000L));
    }
}
