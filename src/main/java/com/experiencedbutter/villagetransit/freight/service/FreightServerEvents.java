package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Game-bus subscriber that drives {@link FreightWorldData#tick(MinecraftServer)} once
 * per server tick. Registered automatically through {@code @EventBusSubscriber}
 * (game bus), so no change to the mod entry point is required.
 *
 * <p>{@link ServerTickEvent.Post} fires once per server tick regardless of how many
 * dimensions are loaded, which keeps the market cycle engine single-stepped. A
 * runtime failure inside the freight tick is logged (throttled to at most once every
 * {@value #ERROR_LOG_INTERVAL_MILLIS} ms) and swallowed so it can never crash the
 * server tick loop.</p>
 */
@EventBusSubscriber(modid = CreateVillageTransit.MOD_ID)
public final class FreightServerEvents {

    private static final long ERROR_LOG_INTERVAL_MILLIS = 10_000L;
    private static long lastErrorLogMillis;

    private FreightServerEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        try {
            FreightWorldData.get(server).tick(server);
        } catch (RuntimeException e) {
            long now = System.currentTimeMillis();
            if (now - lastErrorLogMillis >= ERROR_LOG_INTERVAL_MILLIS) {
                lastErrorLogMillis = now;
                CreateVillageTransit.LOGGER.error("[freight] server tick failed; freight tick skipped", e);
            }
        }
    }
}
