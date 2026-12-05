package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.experiencedbutter.villagetransit.train.SeatNpcs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the decorative villagers of sub-level seats in sync with the manifest.
 *
 * <p>Docking only reconciles the structure that just arrived, so a seat placed or occupied while the
 * vehicle sits still would never get its villager. This runs on a slow tick instead and is throttled per
 * structure.</p>
 */
public final class AviationSeats {

    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    private static final long INTERVAL_MS = 2_000L;

    private AviationSeats() {
    }

    /**
     * Removes seat villagers whose traveller no longer exists (dropped stale seat, broken seat, or a
     * previously mis-placed spawn). Only entities near a player are inspected, which keeps it cheap.
     */
    private static void purgeOrphans(ServerLevel level, VillageTransitData data) {
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            for (net.minecraft.world.entity.npc.Villager npc : level.getEntitiesOfClass(
                    net.minecraft.world.entity.npc.Villager.class,
                    player.getBoundingBox().inflate(96.0),
                    com.experiencedbutter.villagetransit.train.SeatNpcs::isNpc)) {
                var tag = npc.getPersistentData();
                String structure = tag.getString(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_STRUCTURE);
                if (structure.isBlank()) {
                    npc.discard();
                    continue;
                }
                UUID id;
                try {
                    id = UUID.fromString(structure);
                } catch (IllegalArgumentException error) {
                    npc.discard();
                    continue;
                }
                TrainManifest manifest = data.peekManifest(id);
                BlockPos local = BlockPos.of(tag.getLong(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_LOCAL));
                var occupied = manifest == null ? null : manifest.seats()
                        .get(new TrainManifest.SeatKey(0, local, TrainManifest.SeatKey.KIND_SUB_LEVEL));
                if (occupied == null || !Travellers.isTraveller(occupied)) {
                    npc.discard();
                }
            }
        }
    }
    public static void reconcile(ServerLevel level, VillageTransitData data) {
        long now = System.currentTimeMillis();
        purgeOrphans(level, data);
        // The manifest is the source of truth for occupancy: a seat that never registered itself (or was
        // placed after assembly) still gets its villager this way.
        for (Map.Entry<UUID, TrainManifest> manifestEntry : data.manifests()) {
            TrainManifest manifest = manifestEntry.getValue();
            if (manifest.isEmpty()) {
                continue;
            }
            UUID id = manifestEntry.getKey();
            Long lastSeen = LAST.get(id);
            if (lastSeen != null && now - lastSeen < INTERVAL_MS) {
                continue;
            }
            LAST.put(id, now);
            Object sub = AviationArrival.find(level, id);
            if (sub == null) {
                continue;
            }
            java.util.Set<BlockPos> registered = SeatBlockEntity.BY_STRUCTURE.getOrDefault(id, java.util.Set.of());
            java.util.List<TrainManifest.SeatKey> stale = new java.util.ArrayList<>();
            for (Map.Entry<TrainManifest.SeatKey, net.minecraft.world.item.ItemStack> seatEntry
                    : manifest.seats().entrySet()) {
                if (seatEntry.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL) {
                    continue;
                }
                if (!registered.isEmpty() && !registered.contains(seatEntry.getKey().local())) {
                    // The seat no longer exists (broken or replaced); a traveller parked there would show up
                    // as a villager in empty space.
                    stale.add(seatEntry.getKey());
                    continue;
                }
                if (!Travellers.isTraveller(seatEntry.getValue())) {
                    continue;
                }
                Vec3 world = SableBridge.worldNearPlayers(sub, seatEntry.getKey().local(), level).orElse(null);
                if (world == null) {
                    continue;
                }
                SeatNpcs.spawnOnSeat(level, world, id, seatEntry.getKey().local(),
                        Travellers.data(seatEntry.getValue()));
            }
            if (!stale.isEmpty()) {
                for (TrainManifest.SeatKey key : stale) {
                    manifest.seats().remove(key);
                }
                data.setDirty();
                if (com.experiencedbutter.villagetransit.config.VTConfig.get().logTransfers) {
                    com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                            "[aviation] dropped {} traveller(s) sitting on seats that no longer exist", stale.size());
                }
            }
        }
        for (Map.Entry<UUID, java.util.Set<BlockPos>> entry : SeatBlockEntity.BY_STRUCTURE.entrySet()) {
            UUID id = entry.getKey();
            Long last = LAST.get(id);
            if (last != null && now - last < INTERVAL_MS) {
                continue;
            }
            LAST.put(id, now);
            TrainManifest manifest = data.peekManifest(id);
            Object sub = AviationArrival.find(level, id);
            if (sub == null) {
                continue;
            }
            for (BlockPos seat : entry.getValue()) {
                Vec3 world = SableBridge.worldNearPlayers(sub, seat, level).orElse(null);
                if (world == null) {
                    continue;
                }
                var stack = manifest == null ? null : manifest.seats()
                        .get(new TrainManifest.SeatKey(0, seat, TrainManifest.SeatKey.KIND_SUB_LEVEL));
                if (stack != null && Travellers.isTraveller(stack)) {
                    SeatNpcs.spawnOnSeat(level, world, id, seat, Travellers.data(stack));
                } else {
                    SeatNpcs.clearSeat(level, world, seat);
                }
            }
        }
    }
}
