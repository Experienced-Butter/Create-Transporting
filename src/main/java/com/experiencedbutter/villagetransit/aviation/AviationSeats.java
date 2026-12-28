package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Periodic maintenance of the physical-structure side.
 *
 * <p>Travellers are now drawn by the seat block entity (see {@code SeatBlockEntityRenderer}); this class only
 * does bookkeeping: it removes leftover villager entities from older builds, returns travellers of vanished
 * structures, drops entries whose seat no longer exists, and prunes the static state maps so they cannot grow
 * without bound on a long-running server.</p>
 */
public final class AviationSeats {

    /** Grace period before a vanished structure's travellers are returned to a village (10 minutes). */
    private static final long MISSING_GRACE_TICKS = 12_000L;

    // One overworld data object per server. Values must not keep the server or its levels alive.
    private static final Map<VillageTransitData, Maintenance> MAINTENANCE = new WeakHashMap<>();

    private static final class Maintenance {
        final Map<UUID, Long> missingSince = new HashMap<>();
        final Map<UUID, GlobalPos> lastPosition = new HashMap<>();
        long lastTick = Long.MIN_VALUE;
        long lastLegacySweepTick = Long.MIN_VALUE;
        long lastPruneTick = Long.MIN_VALUE;
    }

    private static Maintenance maintenance(VillageTransitData data) {
        return MAINTENANCE.computeIfAbsent(data, ignored -> new Maintenance());
    }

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
                maintenance(data).lastPosition.put(id, GlobalPos.of(level.dimension(), BlockPos.containing(seatWorld)));
                AviationTrack.remember(id, AviationTrack.clearance(level, seatWorld));
            }
        }
    }

    /** Compatibility entry point: a level alone can never prove a structure vanished. */
    public static void reconcile(ServerLevel level, VillageTransitData data) {
        reconcile(level.getServer(), data);
    }

    static boolean due(long tick, long last, long interval) {
        return last == Long.MIN_VALUE || tick < last || tick - last >= interval;
    }

    /** Server thread only. Take the union before making any decision about a world-wide manifest. */
    public static void reconcile(MinecraftServer server, VillageTransitData data) {
        long tick = server.overworld().getGameTime();
        Maintenance state = maintenance(data);
        if (state.lastTick == tick) {
            return;
        }
        if (tick < state.lastTick) {
            state.missingSince.clear();
            state.lastLegacySweepTick = state.lastPruneTick = Long.MIN_VALUE;
        }
        state.lastTick = tick;
        boolean sweep = due(tick, state.lastLegacySweepTick, 100L);
        Map<UUID, ServerLevel> live = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (UUID id : SubLevelIndex.byId(level).keySet()) {
                live.put(id, level);
            }
            if (sweep) {
                purgeLegacyVillagers(level);
            }
        }
        if (sweep) {
            state.lastLegacySweepTick = tick;
        }
        releaseMissing(server, data, live.keySet(), tick, state);
        dropStaleSeats(data, live);

        if (due(tick, state.lastPruneTick, 200L)) {
            state.lastPruneTick = tick;
            prune(data, live.keySet(), tick, state);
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
    private static void releaseMissing(MinecraftServer server, VillageTransitData data, Set<UUID> live, long tick,
                                       Maintenance state) {
        for (Map.Entry<UUID, TrainManifest> entry : data.manifests()) {
            UUID id = entry.getKey();
            TrainManifest manifest = entry.getValue();
            if (live.contains(id) || manifest.isEmpty()) {
                state.missingSince.remove(id);
                continue;
            }
            GlobalPos reference = returnReference(data, id, manifest);
            ServerLevel owner = reference == null ? null : server.getLevel(reference.dimension());
            // A player in a different dimension must not advance the grace period for an unloaded fleet.
            if (owner == null || owner.players().isEmpty()) {
                state.missingSince.remove(id);
                continue;
            }
            long since = state.missingSince.computeIfAbsent(id, key -> tick);
            if (tick - since < MISSING_GRACE_TICKS) {
                continue;
            }
            int moved = returnTravellers(data, manifest, reference);
            if (moved > 0) {
                state.missingSince.remove(id);
                CreateVillageTransit.LOGGER.info(
                        "[aviation] structure {} vanished: returned {} traveller(s) to the village waiting list",
                        id.toString().substring(0, 8), moved);
            }
        }
    }

    /** Drops travellers whose seat no longer exists in the live seat registry of their structure. */
    private static void dropStaleSeats(VillageTransitData data, Map<UUID, ServerLevel> live) {
        for (Map.Entry<UUID, TrainManifest> manifestEntry : data.manifests()) {
            TrainManifest manifest = manifestEntry.getValue();
            if (manifest.isEmpty()) {
                continue;
            }
            UUID id = manifestEntry.getKey();
            ServerLevel owner = live.get(id);
            if (owner == null) {
                continue;
            }
            Set<BlockPos> registered = SeatBlockEntity.BY_STRUCTURE.getOrDefault(id, Set.of());
            if (registered.isEmpty()) {
                continue;
            }
            List<TrainManifest.SeatKey> stale = null;
            for (TrainManifest.SeatKey key : manifest.seats().keySet()) {
                BlockPos pos = key.local();
                if (key.kind() == TrainManifest.SeatKey.KIND_SUB_LEVEL && !registered.contains(pos)
                        && owner.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                        && !(owner.getBlockState(pos).getBlock() instanceof PassengerSeatBlock)) {
                    if (stale == null) {
                        stale = new ArrayList<>();
                    }
                    stale.add(key);
                }
            }
            if (stale != null) {
                for (var key : stale) {
                    manifest.seats().remove(key);
                    removeHistory(manifest, key);
                }
                data.setDirty();
                if (VTConfig.get().logTransfers) {
                    CreateVillageTransit.LOGGER.info(
                            "[aviation] dropped {} traveller(s) sitting on seats that no longer exist", stale.size());
                }
            }
        }
    }

    /** Drops static entries that belong to structures which are neither live nor in a manifest. */
    private static void prune(VillageTransitData data, Set<UUID> live, long tick, Maintenance state) {
        Set<UUID> keep = new HashSet<>(live);
        for (Map.Entry<UUID, TrainManifest> entry : data.manifests()) {
            if (!entry.getValue().isEmpty()) {
                keep.add(entry.getKey());
            }
        }
        SeatBlockEntity.BY_STRUCTURE.keySet().retainAll(keep);
        AviationTrack.retain(keep);
        AviationEconomy.retain(keep);
        state.missingSince.keySet().retainAll(keep);
        state.lastPosition.keySet().retainAll(keep);
        AviationPassengerState.retain(data, keep);
        data.pruneRouteFatigue(tick, VTConfig.get());
    }

    /** Use the last sampled world position, never a Sable plot coordinate. After restart only origin is known. */
    static GlobalPos returnReference(VillageTransitData data, UUID id, TrainManifest manifest) {
        for (var seat : manifest.seats().entrySet()) {
            if (seat.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                continue;
            }
            GlobalPos sampled = maintenance(data).lastPosition.get(id);
            if (sampled != null) {
                return sampled;
            }
            var passenger = Travellers.data(seat.getValue());
            if (passenger != null) {
                return passenger.origin();
            }
        }
        return null;
    }

    static int returnTravellers(VillageTransitData data, TrainManifest manifest, GlobalPos reference) {
        StationRecord village = nearestVillage(data, reference);
        if (village == null) {
            return 0; // Keep the manifest for a later retry, rather than deleting the passengers.
        }
        int moved = 0;
        var it = manifest.seats().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<TrainManifest.SeatKey, ItemStack> entry = it.next();
            if (entry.getKey().kind() == TrainManifest.SeatKey.KIND_SUB_LEVEL && Travellers.isTraveller(entry.getValue())) {
                village.passengers.add(entry.getValue().copy());
                removeHistory(manifest, entry.getKey());
                it.remove();
                moved++;
            }
        }
        if (moved > 0) {
            data.setDirty();
        }
        return moved;
    }

    private static void removeHistory(TrainManifest manifest, TrainManifest.SeatKey key) {
        manifest.mealCount().remove(key);
        manifest.mealBonus().remove(key);
        manifest.mealValues().remove(key);
        manifest.seatTravelDistance().remove(key);
    }

    static StationRecord nearestVillage(VillageTransitData data, GlobalPos reference) {
        StationRecord nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (var entry : data.lampEntries()) {
            GlobalPos village = entry.getValue().village;
            if (village == null || !village.dimension().equals(reference.dimension())
                    || !entry.getKey().dimension().equals(reference.dimension())) {
                continue;
            }
            double distance = village.pos().distSqr(reference.pos());
            StationRecord station = data.get(village);
            if (station != null && distance < best) {
                best = distance;
                nearest = station;
            }
        }
        return nearest;
    }
}
