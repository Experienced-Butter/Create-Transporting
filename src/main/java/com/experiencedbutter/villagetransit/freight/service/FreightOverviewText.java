package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

/** Builds the text snapshot shown by the read-only freight overview screen. */
public final class FreightOverviewText {

    private FreightOverviewText() {
    }

    public static String build(FreightWorldData wd) {
        var state = wd.state();
        StringBuilder text = new StringBuilder();
        text.append("Markets (").append(state.markets().size()).append(")\n");
        state.markets().values().forEach(m -> text.append("  ").append(m.id()).append(" | ").append(m.name())
                .append(" | orgs=").append(m.memberOrganizationIds())
                .append(" | villages=").append(m.joinedVillageIds()).append('\n'));
        text.append("Organizations (").append(state.organizations().size()).append(")\n");
        state.organizations().values().forEach(o -> text.append("  ").append(o.id()).append(" | ").append(o.name())
                .append(" | leader=").append(o.leaderId()).append('\n'));
        text.append("Orders (").append(state.orders().size()).append(")\n");
        state.orders().values().forEach(o -> text.append("  ").append(o.id()).append(" | ").append(o.status())
                .append(" | buyer=").append(o.buyer().id())
                .append(" | seller=").append(o.seller().map(TradeEntityRef::id).orElse("<open>")).append('\n'));
        text.append("Pending actions: ").append(wd.pendingCount()).append('\n');
        return text.toString();
    }
}
