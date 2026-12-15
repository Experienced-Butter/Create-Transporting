package com.experiencedbutter.villagetransit.util;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Opens a fresh session when a server starts and flushes/closes the dedicated catering log when it stops. */
@EventBusSubscriber(modid = CreateVillageTransit.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class CateringLogEvents {

    private CateringLogEvents() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        CateringLog.close();
        CateringLog.sessionStart();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CateringLog.close();
    }
}