package com.experiencedbutter.villagetransit.client;

import net.minecraft.client.Minecraft;

/** Client-only entry point, loaded reflectively from common network code so the server never resolves Screen. */
public final class FreightOverviewClientHooks {

    private FreightOverviewClientHooks() {
    }

    public static void openOverview(String text) {
        Minecraft.getInstance().setScreen(new FreightOverviewScreen(text));
    }
}
