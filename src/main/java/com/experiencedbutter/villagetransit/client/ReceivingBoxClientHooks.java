package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.ReceivingBoxDataPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client cache + screen bridge for receiving box market data. */
public final class ReceivingBoxClientHooks {
    private static final Map<BlockPos, ReceivingBoxDataPayload> CACHE = new ConcurrentHashMap<>();

    private ReceivingBoxClientHooks() {
    }

    public static ReceivingBoxDataPayload get(BlockPos pos) {
        return pos == null ? null : CACHE.get(pos);
    }

    public static void apply(ReceivingBoxDataPayload payload) {
        CACHE.put(payload.pos(), payload);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ReceivingBoxScreen screen && screen.pos().equals(payload.pos())) {
            screen.update(payload);
        }
    }
}
