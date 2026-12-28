package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Watches lamps that are bound to a docking connector and reports when a physical structure is docked.
 */
public final class AviationDocking {

    // World data -> dimension-aware lamp -> structure whose arrival actually ran.
    private static final Map<VillageTransitData, Map<GlobalPos, UUID>> SEEN = new WeakHashMap<>();

    private AviationDocking() {
    }

    public static void poll(MinecraftServer server, VillageTransitData data) {
        long now = server.overworld().getGameTime();
        VTConfig.Snapshot config = VTConfig.get();
        Map<GlobalPos, UUID> seen = SEEN.computeIfAbsent(data, ignored -> new HashMap<>());
        seen.keySet().removeIf(key -> data.getLamp(key) == null);
        for (var entry : data.lampEntries()) {
            GlobalPos key = entry.getKey();
            LampRecord lamp = entry.getValue();
            if (!lamp.hasConnector()) {
                seen.remove(key);
                continue;
            }
            ServerLevel level = server.getLevel(lamp.connectorPos.dimension());
            if (level == null || !level.isLoaded(lamp.connectorPos.pos())) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(lamp.connectorPos.pos());
            if (!DockBridge.isConnector(be)) {
                // The connector block is gone: that is a disconnect, so the disembark hold ends here.
                seen.remove(key);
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
                seen.remove(key);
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
            if (live == null) {
                continue; // The lock can be visible before Sable has indexed the arriving structure.
            }
            if (subLevel.equals(seen.get(key))) {
                // Still docked: keep filling seats that were placed or freed after the arrival.
                if (now % 100L == 0L) {
                    AviationArrival.boardWhileDocked(level, data, lamp, subLevel, live);
                }
                continue;
            }
            AviationArrival.handle(level, data, lamp, subLevel, live, now);
            seen.put(key, subLevel);
            if (config.logTransfers) {
                CreateVillageTransit.LOGGER.info("[aviation] docked at lamp {} structure {} village {}",
                        entry.getKey().pos().toShortString(),
                        subLevel.toString().substring(0, 8),
                        lamp.hasVillage() ? lamp.village.pos().toShortString() : "-");
            }
        }
    }
}
