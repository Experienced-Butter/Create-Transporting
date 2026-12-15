package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.data.WalletNames;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Aviation payout: vehicle-class premium, softened route fatigue, full-cycle speed bonus, hourly cap and the
 * split between nameplate owner and the players standing on the structure.
 *
 * <p>All time windows use game ticks (from the overworld) so a paused or wall-clock-adjusted server cannot skew
 * them. Decision maths lives in {@link AviationRules}.</p>
 */
public final class AviationEconomy {

    private static final long HOUR_TICKS = 72_000L;

    private AviationEconomy() {
    }

    public record Payout(long total, long ownerShare, long ridersShare, UUID owner, int riders) {
    }

    /**
     * Computes and applies the payout for the travellers that just alighted.
     *
     * @param alighted the passengers that got off, already aged
     * @param nowTick  current game time (overworld)
     */
    public static Payout settle(MinecraftServer server, VillageTransitData data, Object subLevel,
                                net.minecraft.core.GlobalPos arrival, List<PassengerData> alighted, long nowTick) {
        VTConfig.Snapshot cfg = VTConfig.get();
        long gross = 0L;
        double distanceSum = 0.0;
        int count = 0;
        for (PassengerData passenger : alighted) {
            double distance = com.experiencedbutter.villagetransit.train.ArrivalSettlement
                    .distanceBetween(passenger.origin(), arrival, cfg);
            if (distance <= cfg.aviationFreeDistance) {
                continue;
            }
            distanceSum += distance;
            count++;
            double trainFactor = data.currentRouteFactor(passenger.origin(), arrival, nowTick, cfg);
            double routeFactor = AviationRules.scaledRouteFactor(trainFactor, cfg.aviationFatigueScale);
            data.registerRouteArrival(passenger.origin(), arrival, nowTick, cfg);
            gross += Rewards.payout(passenger.purpose(), passenger.patience(), distance, routeFactor, cfg);
        }
        if (gross <= 0) {
            return new Payout(0, 0, 0, null, 0);
        }
        UUID structureId = SableBridge.uniqueId(subLevel).orElse(null);
        double averageDistance = count == 0 ? 0.0 : distanceSum / count;
        boolean aircraft = AviationTrack.isAircraft(structureId, cfg.aircraftThreshold);
        double premium = aircraft ? cfg.aviationPremium : cfg.groundPremium;
        double factor = aircraft ? consumeSpeedFactor(structureId, nowTick, averageDistance, cfg.aviationSpeedBonus) : 1.0;
        long total = Math.round(gross * premium * factor);
        try {
            com.experiencedbutter.villagetransit.data.TrainManifest foodManifest = structureId == null ? null : data.peekManifest(structureId);
            if (foodManifest != null && !foodManifest.mealBonus().isEmpty()) {
                long meal = 0L;
                for (Integer value : foodManifest.mealBonus().values()) {
                    meal += value == null ? 0 : value;
                }
                foodManifest.mealBonus().clear();
                total += meal;
                data.setDirty();
            }
        } catch (Throwable ignored) {
        }
        if (cfg.logEconomy && factor > 1.0) {
            CreateVillageTransit.LOGGER.info("[aviation] speed bonus x{} over {} blocks", String.format("%.2f", factor),
                    String.format("%.0f", averageDistance));
        }
        if (cfg.aviationHourlyCap > 0) {
            total = applyHourlyCap(structureId, total, cfg.aviationHourlyCap, nowTick);
        }
        UUID ownerId = ownerFor(server, subLevel);
        ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
        List<ServerPlayer> riders = ridersOn(server, subLevel);
        if (cfg.logEconomy) {
            CreateVillageTransit.LOGGER.info("[aviation] riders check: seats={} found={}",
                    structureId == null ? 0 : com.experiencedbutter.villagetransit.passenger.SeatBlockEntity
                            .seatsOf(structureId).size(), riders.size());
        }
        if (ownerId == null && cfg.aviationRequireName) {
            if (cfg.logEconomy) {
                CreateVillageTransit.LOGGER.info("[aviation] payout skipped: structure has no claimed nameplate (gross {})", total);
            }
            return new Payout(0, 0, 0, null, riders.size());
        }

        long[] split = AviationRules.splitTotal(total, cfg.aviationOwnerShare, ownerId != null, riders.size());
        long ownerShare = split[0];
        long each = split[1];
        long remainder = split[2];
        long riderPool = each * riders.size() + remainder;

        if (ownerId != null && ownerShare > 0) {
            long after = data.addBalance(ownerId, ownerShare);
            if (cfg.logEconomy) {
                CreateVillageTransit.LOGGER.info("[econ] credit owner {} +{} -> {}", ownerId.toString().substring(0, 8),
                        ownerShare, after);
            }
        }
        if (!riders.isEmpty() && (each > 0 || remainder > 0)) {
            for (ServerPlayer rider : riders) {
                WalletNames.remember(rider.getGameProfile().getName(), rider.getUUID());
                long after = data.addBalance(rider.getUUID(), each);
                if (cfg.logEconomy) {
                    CreateVillageTransit.LOGGER.info("[econ] credit rider {} +{} of {} -> {}",
                            rider.getGameProfile().getName(), each, riderPool, after);
                }
            }
            if (ownerId != null && remainder > 0) {
                data.addBalance(ownerId, remainder);
            }
        }
        if (cfg.logEconomy) {
            CreateVillageTransit.LOGGER.info("[aviation] payout class={} total {} owner {} riders {} ({})",
                    aircraft ? "aircraft" : "ground", total,
                    owner == null ? "-" : owner.getGameProfile().getName(), riderPool, riders.size());
        }
        return new Payout(total, ownerShare, riderPool, ownerId, riders.size());
    }

    /** Structure id -> game tick of the last undock, used for the full-cycle speed bonus. */
    private static final Map<UUID, Long> UNDOCK_TICK = new ConcurrentHashMap<>();

    /** Records that a structure left its connector; the next arrival can score a speed bonus. */
    public static void noteUndock(UUID structureId, long tick) {
        if (structureId != null) {
            UNDOCK_TICK.put(structureId, tick);
        }
    }

    /** Reads and consumes the undock timestamp, returning the speed multiplier for this arrival. */
    private static double consumeSpeedFactor(UUID structureId, long nowTick, double distance, double bonus) {
        if (structureId == null) {
            return 1.0;
        }
        Long undock = UNDOCK_TICK.remove(structureId);
        if (undock == null) {
            return 1.0;
        }
        return AviationRules.speedFactor(nowTick - undock, distance, bonus);
    }

    private static final Map<UUID, long[]> HOURLY = new ConcurrentHashMap<>();

    /** Independent per-structure hourly window (game ticks); does not consume the train cap budget. */
    private static long applyHourlyCap(UUID id, long total, int cap, long nowTick) {
        if (id == null) {
            return total;
        }
        long[] state = HOURLY.computeIfAbsent(id, key -> new long[] {nowTick, 0L});
        if (nowTick - state[0] >= HOUR_TICKS) {
            state[0] = nowTick;
            state[1] = 0L;
        }
        long room = Math.max(0L, cap - state[1]);
        long allowed = Math.min(total, room);
        state[1] += allowed;
        return allowed;
    }

    /** Drops cached per-structure state that no longer belongs to a live or manifest structure. */
    public static void retain(Set<UUID> keep) {
        HOURLY.keySet().retainAll(keep);
        UNDOCK_TICK.keySet().retainAll(keep);
    }

    private static UUID ownerFor(MinecraftServer server, Object subLevel) {
        String name = SableBridge.name(subLevel).orElse("");
        if (name.isBlank()) {
            return null;
        }
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            WalletNames.remember(online.getGameProfile().getName(), online.getUUID());
            return online.getUUID();
        }
        // Offline owners still get their share; wallets are keyed by uuid. Try the persisted name directory first
        // (works for third-party Yggdrasil accounts too), then the vanilla profile cache.
        return WalletNames.lookup(name)
                .or(() -> server.getProfileCache().get(name).map(profile -> profile.getId()))
                .orElse(null);
    }

    private static List<ServerPlayer> ridersOn(MinecraftServer server, Object subLevel) {
        UUID id = SableBridge.uniqueId(subLevel).orElse(null);
        List<ServerPlayer> riders = new ArrayList<>();
        if (id == null) {
            return riders;
        }
        var seats = com.experiencedbutter.villagetransit.passenger.SeatBlockEntity.seatsOf(id);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Object inside = SableBridge.containing(player).orElse(null);
            if (inside != null && SableBridge.uniqueId(inside).filter(id::equals).isPresent()) {
                riders.add(player);
                continue;
            }
            // Containment is unreliable for players standing on a plot, so fall back to proximity to a seat.
            ServerLevel level = player.serverLevel();
            Object sub = SubLevelIndex.find(level, id);
            if (sub == null) {
                continue;
            }
            if (nearAnySeat(sub, seats, player, level)) {
                riders.add(player);
            }
        }
        return riders;
    }

    private static boolean nearAnySeat(Object sub, Set<BlockPos> seats, ServerPlayer player, ServerLevel level) {
        for (BlockPos seat : seats) {
            var world = SableBridge.worldNearPlayers(sub, seat, level).orElse(null);
            var plot = Vec3.atCenterOf(seat);
            if ((world != null && world.distanceToSqr(player.position()) < 36.0)
                    || plot.distanceToSqr(player.position()) < 36.0) {
                return true;
            }
        }
        return false;
    }
}
