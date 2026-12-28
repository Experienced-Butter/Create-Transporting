package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Periodic maintenance of the physical-structure side.
 *
 * <p>Travellers are now drawn by the seat block entity (see {@code SeatBlockEntityRenderer}); this class only
 * does bookkeeping: it removes leftover villager entities from older builds, returns travellers of vanished
 * structures, drops entries whose seat no longer exists, and prunes the static state maps so they cannot grow
 * without bound on a long-running server.</p>
 */
public final class AviationSeats {

    /** Structure id -> game tick when it was first noticed missing from the live index. */
    private static final Map<UUID, Long> MISSING_SINCE = new ConcurrentHashMap<>();
    /** Grace period before a vanished structure's travellers are returned to a village (10 minutes). */
    private static final long MISSING_GRACE_TICKS = 12_000L;

    private static long lastLegacySweepTick = Long.MIN_VALUE;
    private static long lastPruneTick = Long.MIN_VALUE;

    private AviationSeats() {
    }

    /** Samples how high each travelling structure sits above its support, for car/boat vs aircraft classification. */
    public static void sampleClearance(ServerLevel level, VillageTransitData data) {
        for (Map.Entry<UUID, Object> entry : SubLevelIndex.byId(level).entrySet()) {
            UUID id = entry.getKey();
            var manifest = data.peekManifest(id);
            if (manifest == null || manifest.isEmpty()) {
                continue;
            }
            var seats = SeatBlockEntity.seatsOf(id);
            if (seats.isEmpty()) {
                continue;
            }
            var seatWorld = SableBridge.worldNearPlayers(entry.getValue(), seats.iterator().next(), level).orElse(null);
            if (seatWorld != null) {
                AviationTrack.remember(id, AviationTrack.clearance(level, seatWorld));
            }
        }
    }

    /** Called once per second: per-level maintenance plus periodic map pruning. */
    public static void reconcile(ServerLevel level, VillageTransitData data) {
        long tick = level.getGameTime();
        Map<UUID, Object> live = SubLevelIndex.byId(level);

        if (tick - lastLegacySweepTick >= 100L) {
            lastLegacySweepTick = tick;
            purgeLegacyVillagers(level);
        }
        releaseMissing(level, data, live, tick);
        dropStaleSeats(level, data, live);

        if (tick - lastPruneTick >= 200L) {
            lastPruneTick = tick;
            prune(level, data, live, tick);
        }
    }

    /**
     * Removes villager entities spawned on sub-level seats by older versions. They are invisible now but still
     * have a hitbox. Train seat villagers carry no structure tag and are never touched here.
     */
    private static void purgeLegacyVillagers(ServerLevel level) {
        if (VTConfig.get().spawnSeatVillagers) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            for (Villager npc : level.getEntitiesOfClass(Villager.class,
                    player.getBoundingBox().inflate(96.0),
                    com.experiencedbutter.villagetransit.train.SeatNpcs::isNpc)) {
                String structure = npc.getPersistentData()
                        .getString(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_STRUCTURE);
                if (!structure.isBlank()) {
                    npc.discard();
                }
            }
        }
    }

    /**
     * Returns the travellers of a structure that no longer exists (split, merged away or deleted) back to the
     * nearest platform lamp village after a grace period, so a temporary unload is not mistaken for a loss.
     */
    private static void releaseMissing(ServerLevel level, VillageTransitData data, Map<UUID, Object> live, long tick) {
        if (level.players().isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, TrainManifest> entry : data.manifests()) {
            UUID id = entry.getKey();
            TrainManifest manifest = entry.getValue();
            // Only planes/structures belong here. A train manifest has ordinary carriage seat keys and is never
            // present in the Sable sub-level index; treating it as a vanished structure would eject its riders
            // after the grace period (and clear their seats mid-journey).
            boolean structureManifest = false;
            for (TrainManifest.SeatKey key : manifest.seats().keySet()) {
                if (key.kind() == TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                    structureManifest = true;
                    break;
                }
            }
            if (!structureManifest) {
                MISSING_SINCE.remove(id);
                continue;
            }
            if (manifest.isEmpty() || live.containsKey(id)) {
                MISSING_SINCE.remove(id);
                continue;
            }
            long since = MISSING_SINCE.computeIfAbsent(id, key -> tick);
            if (tick - since < MISSING_GRACE_TICKS) {
                continue;
            }
            StationRecord village = nearestVillage(data);
            int moved = 0;
            for (ItemStack stack : manifest.seats().values()) {
                if (Travellers.isTraveller(stack) && village != null) {
                    village.passengers.add(stack.copy());
                    moved++;
                }
            }
            manifest.seats().clear();
            manifest.mealCount().clear();
            manifest.mealBonus().clear();
            manifest.mealValues().clear();
            manifest.seatTravelDistance().clear();
            data.setDirty();
            MISSING_SINCE.remove(id);
            if (moved > 0) {
                CreateVillageTransit.LOGGER.info(
                        "[aviation] structure {} vanished: returned {} traveller(s) to the village waiting list",
                        id.toString().substring(0, 8), moved);
            }
        }
    }

    /** Drops travellers whose seat no longer exists in the live seat registry of their structure. */
    private static void dropStaleSeats(ServerLevel level, VillageTransitData data, Map<UUID, Object> live) {
        for (Map.Entry<UUID, TrainManifest> manifestEntry : data.manifests()) {
            TrainManifest manifest = manifestEntry.getValue();
            if (manifest.isEmpty()) {
                continue;
            }
            UUID id = manifestEntry.getKey();
            if (!live.containsKey(id)) {
                continue;
            }
            Set<BlockPos> registered = SeatBlockEntity.BY_STRUCTURE.getOrDefault(id, Set.of());
            if (registered.isEmpty()) {
                continue;
            }
            List<TrainManifest.SeatKey> stale = null;
            for (TrainManifest.SeatKey key : manifest.seats().keySet()) {
                if (key.kind() == TrainManifest.SeatKey.KIND_SUB_LEVEL && !registered.contains(key.local())) {
                    if (stale == null) {
                        stale = new ArrayList<>();
                    }
                    stale.add(key);
                }
            }
            if (stale != null) {
                stale.forEach(manifest.seats()::remove);
                data.setDirty();
                if (VTConfig.get().logTransfers) {
                    CreateVillageTransit.LOGGER.info(
                            "[aviation] dropped {} traveller(s) sitting on seats that no longer exist", stale.size());
                }
            }
        }
    }

    /** Drops static entries that belong to structures which are neither live nor in a manifest. */
    private static void prune(ServerLevel level, VillageTransitData data, Map<UUID, Object> live, long tick) {
        Set<UUID> keep = new HashSet<>(live.keySet());
        for (Map.Entry<UUID, TrainManifest> entry : data.manifests()) {
            if (!entry.getValue().isEmpty()) {
                keep.add(entry.getKey());
            }
        }
        SeatBlockEntity.BY_STRUCTURE.keySet().retainAll(keep);
        AviationTrack.retain(keep);
        AviationEconomy.retain(keep);
        MISSING_SINCE.keySet().retainAll(keep);
        AviationPassengerState.retain(data, keep);
        data.pruneRouteFatigue(tick, VTConfig.get());
    }

    private static StationRecord nearestVillage(VillageTransitData data) {
        for (Map.Entry<net.minecraft.core.GlobalPos, com.experiencedbutter.villagetransit.data.LampRecord> entry
                : data.lampEntries()) {
            if (entry.getValue().hasVillage()) {
                StationRecord village = data.get(entry.getValue().village);
                if (village != null) {
                    return village;
                }
            }
        }
        return null;
    }
}
