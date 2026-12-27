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
 * Watches lamps that are bound to a docking connector and reports when a physical structure is docked.
 */
public final class AviationDocking {

    private static final Set<Long> SEEN = new HashSet<>();

    private AviationDocking() {
    }

    public static void poll(MinecraftServer server, VillageTransitData data) {
        long now = server.overworld().getGameTime();
        VTConfig.Snapshot config = VTConfig.get();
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
            long key = entry.getKey().pos().asLong();
            if (!DockBridge.isConnector(be)) {
                // The connector block is gone: that is a disconnect, so the disembark hold ends here.
                SEEN.remove(key);
                if (lamp.boardingSuppressedUntilUndock) {
                    lamp.boardingSuppressedUntilUndock = false;
                    data.setDirty();
                    if (config.logTransfers) {
                        CreateVillageTransit.LOGGER.info(
                                "[aviation] boarding hold cleared: connector removed at lamp {}",
                                entry.getKey().pos().toShortString());
                    }
                }
                continue;
            }
            String state = DockBridge.stateName(be);
            UUID docked = DockBridge.dockedSubLevel(be).orElse(null);
            if (!"LOCKED".equals(state)) {
                // Undocking starts the clock for the full-cycle speed bonus.
                SEEN.remove(key);
                // Only an actual disconnect (no docked structure anymore) ends a disembark hold. A transient
                // connector state (e.g. LOCKING/EXTENDED) while it still holds the structure must not re-enable
                // boarding before the connector is really disconnected.
                if (lamp.boardingSuppressedUntilUndock && docked == null) {
                    lamp.boardingSuppressedUntilUndock = false;
                    data.setDirty();
                    if (config.logTransfers) {
                        CreateVillageTransit.LOGGER.info(
                                "[aviation] boarding hold cleared: connector disconnected at lamp {}",
                                entry.getKey().pos().toShortString());
                    }
                }
                if (docked != null) {
                    AviationEconomy.noteUndock(docked, now);
                }
                continue;
            }
            UUID subLevel = docked;
            if (subLevel == null) {
                continue;
            }
            Object live = SubLevelIndex.find(level, subLevel);
            if (!SEEN.add(key)) {
                // Still docked: keep filling seats that were placed or freed after the arrival.
                if (live != null && now % 100L == 0L) {
                    AviationArrival.boardWhileDocked(level, data, lamp, subLevel, live);
                }
                continue;
            }
            if (live != null) {
                AviationArrival.handle(level, data, lamp, subLevel, live, now);
            }
            if (config.logTransfers) {
                CreateVillageTransit.LOGGER.info("[aviation] docked at lamp {} structure {} village {}",
                        entry.getKey().pos().toShortString(),
                        subLevel.toString().substring(0, 8),
                        lamp.hasVillage() ? lamp.village.pos().toShortString() : "-");
            }
        }
    }
}
