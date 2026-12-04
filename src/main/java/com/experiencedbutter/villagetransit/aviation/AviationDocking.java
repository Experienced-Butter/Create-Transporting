package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * P3: watches lamps that are bound to a docking connector and reports when a physical structure is
 * docked. Boarding/payout for sub-levels is layered on top of this once the seat scan lands.
 */
public final class AviationDocking {

    private static final Set<String> SEEN = new HashSet<>();

    private AviationDocking() {
    }

    public static void poll(MinecraftServer server, VillageTransitData data) {
        for (var entry : data.lampEntries()) {
            LampRecord lamp = entry.getValue();
            if (!lamp.hasConnector()) {
                continue;
            }
            ServerLevel level = server.getLevel(lamp.connectorPos.dimension());
            if (level == null || !level.isLoaded(lamp.connectorPos.pos())) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(lamp.connectorPos.pos());
            if (!DockBridge.isConnector(be)) {
                continue;
            }
            String state = DockBridge.stateName(be);
            String key = entry.getKey().pos().asLong() + ":" + state;
            if (!"LOCKED".equals(state)) {
                SEEN.remove(key);
                continue;
            }
            UUID subLevel = DockBridge.dockedSubLevel(be).orElse(null);
            if (subLevel == null || !SEEN.add(key)) {
                continue;
            }
            Object live = AviationArrival.find(level, subLevel);
            if (live != null) {
                AviationArrival.handle(level, data, lamp, subLevel, live,
                        level.getGameTime());
            }
            boolean log = VTConfig.get().logTransfers;
            if (log) {
                CreateVillageTransit.LOGGER.info("[aviation] docked at lamp {} structure {} village {}",
                        entry.getKey().pos().toShortString(),
                        subLevel.toString().substring(0, 8),
                        lamp.hasVillage() ? lamp.village.pos().toShortString() : "-");
            }
        }
    }
}
