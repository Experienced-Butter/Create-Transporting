package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.MarketStationDataPayload;
import net.minecraft.client.Minecraft;

/** Client-only bridge loaded reflectively from the common network handler. */
public final class MarketStationClientHooks {

    private MarketStationClientHooks() {
    }

    public static void open(MarketStationDataPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MarketStationScreen screen && screen.pos().equals(payload.pos())) {
            screen.update(payload);
        } else if (payload.refreshOnly()) {
            // Periodic refresh must never reopen a screen the player closed.
            return;
        } else {
            mc.setScreen(new MarketStationScreen(payload));
        }
    }
}
