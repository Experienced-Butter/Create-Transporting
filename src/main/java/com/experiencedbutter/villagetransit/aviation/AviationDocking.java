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
                // Undocking starts the clock for the full-cycle speed bonus.
                SEEN.remove(key);
                DockBridge.dockedSubLevel(be).ifPresent(id ->
                        AviationEconomy.noteUndock(id, level.getGameTime()));
                continue;
            }
            UUID subLevel = DockBridge.dockedSubLevel(be).orElse(null);
            if (subLevel == null) {
                continue;
            }
            if (!SEEN.add(key)) {
                // Still docked: keep filling seats that were placed or freed after the arrival.
                Object dockedSub = AviationArrival.find(level, subLevel);
                if (dockedSub != null && level.getGameTime() % 100L == 0L) {
                    AviationArrival.boardWhileDocked(level, data, lamp, subLevel, dockedSub);
                }
                continue;
            }
            Object live = AviationArrival.find(level, subLevel);
            if (live != null) {
                AviationArrival.handle(level, data, lamp, subLevel, live,
                        level.getGameTime());
            }
            // Keep the visual passengers in sync with the manifest for sub-level seats.
            var manifest = data.peekManifest(subLevel);
            if (manifest != null) {
                for (var seatEntry : manifest.seats().entrySet()) {
                    if (seatEntry.getKey().kind() != com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                        continue;
                    }
                    var stack = seatEntry.getValue();
                    var seatWorld = SableBridge.worldNearPlayers(live, seatEntry.getKey().local(), level).orElse(null);
                    if (seatWorld == null) {
                        continue;
                    }
                    if (com.experiencedbutter.villagetransit.passenger.Travellers.isTraveller(stack)) {
                        com.experiencedbutter.villagetransit.train.SeatNpcs.spawnOnSeat(level, seatWorld,
                                subLevel, seatEntry.getKey().local(),
                                com.experiencedbutter.villagetransit.passenger.Travellers.data(stack));
                    } else {
                        com.experiencedbutter.villagetransit.train.SeatNpcs.clearSeat(level, seatWorld,
                                seatEntry.getKey().local());
                    }
                }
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
