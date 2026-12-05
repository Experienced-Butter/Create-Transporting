package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.experiencedbutter.villagetransit.train.SeatNpcs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;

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
    /** Structure id -> epoch millis until which its villagers stay hidden because it is moving. */
    private static final Map<UUID, Long> MOVING_UNTIL = new ConcurrentHashMap<>();
    private static final long INTERVAL_MS = 2_000L;

    private AviationSeats() {
    }

    /**
     * Removes seat villagers whose traveller no longer exists (dropped stale seat, broken seat, or a
     * previously mis-placed spawn). Only entities near a player are inspected, which keeps it cheap.
     */
    private static void purgeOrphans(ServerLevel level, VillageTransitData data) {
        boolean legacyEntitiesOff = !com.experiencedbutter.villagetransit.config.VTConfig.get().spawnSeatVillagers;
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            for (net.minecraft.world.entity.npc.Villager npc : level.getEntitiesOfClass(
                    net.minecraft.world.entity.npc.Villager.class,
                    player.getBoundingBox().inflate(96.0),
                    com.experiencedbutter.villagetransit.train.SeatNpcs::isNpc)) {
                var tag = npc.getPersistentData();
                String structure = tag.getString(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_STRUCTURE);
                if (legacyEntitiesOff && !structure.isBlank()) {
                    // Travellers are drawn by the seat block entity now; leftover entities are invisible hitboxes.
                    npc.discard();
                    continue;
                }
                if (structure.isBlank()) {
                    // Train contraption villagers carry no structure tag; they are reconciled by SeatNpcs.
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
    private static final Map<UUID, Long> MISSING_SINCE = new ConcurrentHashMap<>();
    private static final long MISSING_GRACE_MS = 600_000L;

    /**
     * Releases travellers of a structure that no longer exists (split, merged away or deleted) back to the
     * nearest platform lamp village, after a grace period so a temporary unload is not mistaken for a loss.
     */
    private static void releaseMissing(ServerLevel level, VillageTransitData data) {
        if (level.players().isEmpty()) {
            // The structure cannot be enumerated without a nearby player, so nothing counts as missing.
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, TrainManifest> entry : data.manifests()) {
            UUID id = entry.getKey();
            if (entry.getValue().isEmpty() || AviationArrival.find(level, id) != null) {
                MISSING_SINCE.remove(id);
                continue;
            }
            long since = MISSING_SINCE.computeIfAbsent(id, key -> now);
            if (now - since < MISSING_GRACE_MS) {
                continue;
            }
            var village = nearestVillage(data, id);
            int moved = 0;
            for (var stack : entry.getValue().seats().values()) {
                if (Travellers.isTraveller(stack) && village != null) {
                    village.passengers.add(stack.copy());
                    moved++;
                }
            }
            entry.getValue().seats().clear();
            data.setDirty();
            MISSING_SINCE.remove(id);
            if (moved > 0) {
                com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                        "[aviation] structure {} vanished: returned {} traveller(s) to the village waiting list",
                        id.toString().substring(0, 8), moved);
            }
        }
    }

    private static com.experiencedbutter.villagetransit.data.StationRecord nearestVillage(VillageTransitData data,
                                                                                         UUID structureId) {
        for (Map.Entry<net.minecraft.core.GlobalPos, com.experiencedbutter.villagetransit.data.LampRecord> entry
                : data.lampEntries()) {
            if (entry.getValue().hasVillage()) {
                var village = data.get(entry.getValue().village);
                if (village != null) {
                    return village;
                }
            }
        }
        return null;
    }
    /**
     * Keeps decorative villagers glued to their seat every other tick.
     *
     * <p>They are ordinary world entities, so Sable does not carry them while a structure is pushed around;
     * without this they would stay behind and only snap back when the two-second reconcile runs.</p>
     */
    public static void follow(ServerLevel level, VillageTransitData data) {
        if (level.players().isEmpty()) {
            return;
        }
        Map<UUID, Object> live = new java.util.HashMap<>();
        for (Object sub : SableBridge.allSubLevels(level)) {
            SableBridge.uniqueId(sub).ifPresent(id -> live.put(id, sub));
        }
        if (live.isEmpty()) {
            return;
        }
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            var nearby = level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                    player.getBoundingBox().inflate(128.0),
                    com.experiencedbutter.villagetransit.train.SeatNpcs::isNpc);
            for (net.minecraft.world.entity.npc.Villager npc : nearby) {
                var tag = npc.getPersistentData();
                String structure = tag.getString(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_STRUCTURE);
                if (!com.experiencedbutter.villagetransit.config.VTConfig.get().spawnSeatVillagers && !structure.isBlank()) {
                    // Travellers are drawn by the seat block entity now; leftover entities are invisible hitboxes.
                    npc.discard();
                    continue;
                }
                if (structure.isBlank()) {
                    continue;
                }
                Object sub;
                try {
                    sub = live.get(UUID.fromString(structure));
                } catch (IllegalArgumentException error) {
                    continue;
                }
                if (sub == null) {
                    continue;
                }
                BlockPos local = BlockPos.of(tag.getLong(com.experiencedbutter.villagetransit.train.SeatNpcs.NPC_LOCAL));
                Vec3 target = SableBridge.toWorld(sub, local).orElse(null);
                if (target == null) {
                    continue;
                }
                if (SableBridge.containing(npc).isPresent()) {
                    // Sable already carries this villager with the structure; do not fight it.
                    continue;
                }
                double dx = target.x - npc.getX();
                double dy = target.y + 0.05 - npc.getY();
                double dz = target.z - npc.getZ();
                double jump = dx * dx + dy * dy + dz * dz;
                if (jump > 0.0025) {
                    // Any motion means the server pose trails the client's prediction; show nothing until the
                    // structure has been still for a moment.
                    MOVING_UNTIL.merge(UUID.fromString(structure), System.currentTimeMillis() + 800L, Math::max);
                }
                if (MOVING_UNTIL.getOrDefault(UUID.fromString(structure), 0L) > System.currentTimeMillis()) {
                    // The structure is being pushed: the server pose lags the client's prediction, so anything we
                    // send here trails behind. Hide the villager until it settles instead of drawing a streak.
                    if (!npc.isInvisible()) {
                        npc.setInvisible(true);
                    }
                    continue;
                }
                if (npc.isInvisible()) {
                    npc.setInvisible(false);
                }
                if (jump > 0.0025) {
                    // Move with a velocity so the client interpolates instead of seeing a hard teleport.
                    npc.setPos(target.x, target.y + 0.05, target.z);
                    npc.setDeltaMovement(dx, dy, dz);
                    npc.hasImpulse = true;
                    npc.hurtMarked = true;
                }
            }
        }
    }
    /** Samples how high each travelling structure sits above its support, for car/boat vs aircraft classification. */
    public static void sampleClearance(ServerLevel level, VillageTransitData data) {
        for (Object sub : SableBridge.allSubLevels(level)) {
            UUID id = SableBridge.uniqueId(sub).orElse(null);
            if (id == null) {
                continue;
            }
            var manifest = data.peekManifest(id);
            if (manifest == null || manifest.isEmpty()) {
                continue;
            }
            var seats = SeatBlockEntity.seatsOf(id);
            if (seats.isEmpty()) {
                continue;
            }
            var seatWorld = SableBridge.worldNearPlayers(sub, seats.iterator().next(), level).orElse(null);
            if (seatWorld != null) {
                AviationTrack.remember(id, AviationTrack.clearance(level, seatWorld));
            }
        }
    }
    public static void syncSeats(ServerLevel level, VillageTransitData data) {
        if (level.players().isEmpty()) {
            return;
        }
        Map<UUID, Object> live = new java.util.HashMap<>();
        for (Object sub : SableBridge.allSubLevels(level)) {
            SableBridge.uniqueId(sub).ifPresent(id -> live.put(id, sub));
        }
        for (Map.Entry<UUID, Object> structure : live.entrySet()) {
            TrainManifest manifest = data.peekManifest(structure.getKey());
            if (manifest == null || manifest.isEmpty()) {
                continue;
            }
            java.util.List<com.experiencedbutter.villagetransit.network.StructureSeatsPayload.SeatView> views =
                    new java.util.ArrayList<>();
            for (Map.Entry<TrainManifest.SeatKey, ItemStack> seat : manifest.seats().entrySet()) {
                if (seat.getKey().kind() != TrainManifest.SeatKey.KIND_SUB_LEVEL
                        || !Travellers.isTraveller(seat.getValue())) {
                    continue;
                }
                Vec3 world = SableBridge.worldNearPlayers(structure.getValue(), seat.getKey().local(), level)
                        .orElse(null);
                if (world == null) {
                    continue;
                }
                var passenger = Travellers.data(seat.getValue());
                int outfit = passenger == null ? 0 : passenger.purpose().ordinal();
                views.add(new com.experiencedbutter.villagetransit.network.StructureSeatsPayload.SeatView(
                        BlockPos.containing(world), outfit));
            }
            var payload = new com.experiencedbutter.villagetransit.network.StructureSeatsPayload(views);
            for (net.minecraft.server.level.ServerPlayer player : level.players()) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    public static void reconcile(ServerLevel level, VillageTransitData data) {
        long now = System.currentTimeMillis();
        purgeOrphans(level, data);
        releaseMissing(level, data);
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
