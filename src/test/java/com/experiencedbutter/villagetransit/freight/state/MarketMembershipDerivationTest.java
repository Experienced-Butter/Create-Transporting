package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Market membership is derived from ACTIVE/SUSPENDED receiving-box address bindings. */
class MarketMembershipDerivationTest {

    private static final FreightSettings S = FreightSettings.DEFAULTS;
    private static final long T0 = 10_000L;
    private static final TradeEntityRef VILLAGE = TradeEntityRef.village("overworld@1,2,3");
    private static final TradeEntityRef ORG = TradeEntityRef.organization("org-1");

    private static AddressRegistry.Result bind(FreightState state, String suffix, TradeEntityRef owner,
                                               AddressRegistry.Mode mode, String station) {
        return state.addresses().bind("m1", suffix, owner, mode, station, T0, S);
    }

    @Test
    void activeAndSuspendedBindingsGrantMembershipQuarantineRemovesIt() {
        FreightState state = new FreightState();
        assertTrue(state.createMarket("owner", "m1", T0, S).success());
        assertTrue(state.createOrganization("org-1", "Org One", "leader", T0, S).success());
        Market market = state.markets().values().iterator().next();

        // Legacy command-style membership without a box binding is cleared by sync.
        market.joinOrganization("org-1");
        market.joinVillage(VILLAGE.id());
        state.syncMarketMembershipsFromAddresses();
        assertFalse(market.hasOrganization("org-1"));
        assertFalse(market.hasVillage(VILLAGE.id()));

        AddressRegistry.Result village = bind(state, "vbox", VILLAGE, AddressRegistry.Mode.VILLAGE, "conn-1");
        AddressRegistry.Result org = bind(state, "obox", ORG, AddressRegistry.Mode.ORGANIZATION, "conn-2");
        assertTrue(village.accepted(), village.reason());
        assertTrue(org.accepted(), org.reason());
        state.syncMarketMembershipsFromAddresses();
        assertTrue(market.hasVillage(VILLAGE.id()));
        assertTrue(market.hasOrganization("org-1"));

        // SUSPENDED keeps membership (address reservation remains).
        assertTrue(state.addresses().suspend(village.binding().fullAddress(), T0).accepted());
        state.syncMarketMembershipsFromAddresses();
        assertTrue(market.hasVillage(VILLAGE.id()));

        // Quarantined/removed address removes membership.
        assertTrue(state.addresses().remove(org.binding().fullAddress(), T0, S).accepted());
        state.syncMarketMembershipsFromAddresses();
        assertFalse(market.hasOrganization("org-1"));
        assertTrue(market.hasVillage(VILLAGE.id()));
    }

    @Test
    void multipleBoxesKeepMembershipUntilLastBindingRemoved() {
        FreightState state = new FreightState();
        assertTrue(state.createMarket("owner", "m1", T0, S).success());
        assertTrue(state.createOrganization("org-1", "Org One", "leader", T0, S).success());
        Market market = state.markets().values().iterator().next();
        AddressRegistry.Result a = bind(state, "a", ORG, AddressRegistry.Mode.ORGANIZATION, "conn-1");
        AddressRegistry.Result b = bind(state, "b", ORG, AddressRegistry.Mode.ORGANIZATION, "conn-2");
        assertTrue(a.accepted());
        assertTrue(b.accepted());
        state.syncMarketMembershipsFromAddresses();
        assertTrue(market.hasOrganization("org-1"));

        assertTrue(state.addresses().remove(a.binding().fullAddress(), T0, S).accepted());
        state.syncMarketMembershipsFromAddresses();
        assertTrue(market.hasOrganization("org-1"));

        assertTrue(state.addresses().remove(b.binding().fullAddress(), T0, S).accepted());
        state.syncMarketMembershipsFromAddresses();
        assertFalse(market.hasOrganization("org-1"));
    }
}
