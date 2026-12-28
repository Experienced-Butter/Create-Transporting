package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.data.WalletNames;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.food.MealAllowance;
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

    private AviationEconomy() {
    }

    /** Actual wallet increases; riders counts distinct eligible non-owner players. */
    public record Payout(long total, long ownerShare, long ridersShare, UUID owner, int riders) {
    }

    /**
     * Computes and applies the payout for the travellers that just alighted.
     *
     * @param alighted the passengers that got off, already aged
     * @param nowTick  current game time (overworld)
     */
    public static Payout settle(MinecraftServer server, VillageTransitData data, Object subLevel,
                                net.minecraft.core.GlobalPos arrival, List<PassengerData> alighted,
                                List<java.util.List<Integer>> mealPortions, long nowTick) {
        VTConfig.Snapshot cfg = VTConfig.get();
        long gross = 0L;
        long mealTotal = 0L;
        double distanceSum = 0.0;
        int count = 0;
        for (int i = 0; i < alighted.size(); i++) {
            PassengerData passenger = alighted.get(i);
            double distance = com.experiencedbutter.villagetransit.train.ArrivalSettlement
                    .distanceBetween(passenger.origin(), arrival, cfg);
            if (!Double.isFinite(distance) || distance <= cfg.aviationFreeDistance) {
                continue;
            }
            distanceSum += distance;
            count++;
            double trainFactor = data.currentRouteFactor(passenger.origin(), arrival, nowTick, cfg);
            double routeFactor = AviationRules.scaledRouteFactor(trainFactor, cfg.aviationFatigueScale);
            data.registerRouteArrival(passenger.origin(), arrival, nowTick, cfg);
            gross = AviationRules.addFare(gross, Rewards.payout(passenger.purpose(), passenger.patience(), distance, routeFactor, cfg));
            java.util.List<Integer> portions = mealPortions != null && i < mealPortions.size()
                    ? mealPortions.get(i) : java.util.List.of();
            mealTotal = AviationRules.addFare(mealTotal, MealAllowance.payout(portions, distance));
        }
        if (gross <= 0) {
            return new Payout(0, 0, 0, null, 0);
        }
        UUID structureId = SableBridge.uniqueId(subLevel).orElse(null);
        if (structureId == null) {
            if (cfg.logEconomy) CreateVillageTransit.LOGGER.info("[aviation] payout skipped: missing structure id");
            return new Payout(0, 0, 0, null, 0);
        }
        Set<BlockPos> seats = com.experiencedbutter.villagetransit.passenger.SeatBlockEntity.seatsOf(structureId);
        double averageDistance = count == 0 ? 0.0 : distanceSum / count;
        boolean aircraft = AviationRules.isAircraft(AviationTrack.maxClearance(structureId), cfg.aircraftThreshold);
        double premium = aircraft ? cfg.aviationPremium : cfg.groundPremium;
        double factor = aircraft ? consumeSpeedFactor(structureId, nowTick, averageDistance, cfg.aviationSpeedBonus) : 1.0;
        long total = AviationRules.addFare(mealTotal, Math.round(gross * premium * factor));
        if (cfg.logEconomy && factor > 1.0) {
            CreateVillageTransit.LOGGER.info("[aviation] speed bonus x{} over {} blocks", String.format("%.2f", factor),
                    String.format("%.0f", averageDistance));
        }
        UUID ownerId = ownerFor(server, subLevel);
        List<UUID> riders = ridersOn(server, structureId, seats);
        AviationRules.HourlyWindow window = cfg.aviationHourlyCap > 0
                ? HOURLY.computeIfAbsent(structureId, key -> new AviationRules.HourlyWindow())
                : new AviationRules.HourlyWindow();
        AviationRules.Settlement paid = window.settle(total, cfg.aviationHourlyCap, nowTick, ownerId,
                cfg.aviationRequireName, cfg.aviationOwnerShare, riders,
                (id, due) -> credit(server, data, cfg, id, due, id.equals(ownerId)));
        if (cfg.logEconomy) {
            CreateVillageTransit.LOGGER.info("[aviation] riders check: seats={} found={}", seats.size(), paid.riders());
            if (ownerId == null && (cfg.aviationRequireName || paid.riders() == 0)) {
                CreateVillageTransit.LOGGER.info("[aviation] payout skipped: {} (unallocated {})",
                        cfg.aviationRequireName ? "no claimed nameplate" : "no payee", paid.unallocated());
            } else {
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
                String ownerName = ownerId == null ? "-" : owner == null ? ownerId.toString().substring(0, 8)
                        : owner.getGameProfile().getName();
                CreateVillageTransit.LOGGER.info("[aviation] payout class={} total {} owner {} riders {} ({}) ownerPaid {} unallocated {}",
                        aircraft ? "aircraft" : "ground", paid.total(), ownerName, paid.ridersShare(), paid.riders(),
                        paid.ownerTotal(), paid.unallocated());
            }
        }
        return new Payout(paid.total(), paid.ownerTotal(), paid.ridersShare(), ownerId, paid.riders());
    }

    private static long credit(MinecraftServer server, VillageTransitData data, VTConfig.Snapshot cfg,
                               UUID id, long due, boolean owner) {
        long before = data.balance(id);
        long amount = AviationRules.creditable(before, cfg.maxBalance, due);
        if (amount == 0L) return 0L;
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null) WalletNames.remember(player.getGameProfile().getName(), id);
        long after = data.addBalance(id, amount);
        long credited = after - before;
        if (cfg.logEconomy) {
            CreateVillageTransit.LOGGER.info("[econ] credit {} {} +{} -> {} (due {})", owner ? "owner" : "rider",
                    owner || player == null ? id.toString().substring(0, 8) : player.getGameProfile().getName(),
                    credited, after, due);
        }
        return credited;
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
        if (undock == null || nowTick < undock) {
            return 1.0;
        }
        return AviationRules.speedFactor(nowTick - undock, distance, bonus);
    }

    private static final Map<UUID, AviationRules.HourlyWindow> HOURLY = new ConcurrentHashMap<>();

    /** Drops cached per-structure state that no longer belongs to a live or manifest structure. */
    public static void retain(Set<UUID> keep) {
        HOURLY.keySet().retainAll(keep);
        UNDOCK_TICK.keySet().retainAll(keep);
    }

    private static UUID ownerFor(MinecraftServer server, Object subLevel) {
        var cache = server.getProfileCache();
        return AviationRules.resolveOwner(SableBridge.name(subLevel).orElse(""), name -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(name);
            if (online == null) return null;
            WalletNames.remember(online.getGameProfile().getName(), online.getUUID());
            return online.getUUID();
        }, name -> WalletNames.lookup(name).orElse(null),
                cache == null ? null : name -> cache.get(name).map(profile -> profile.getId()).orElse(null));
    }

    private static List<UUID> ridersOn(MinecraftServer server, UUID id, Set<BlockPos> seats) {
        List<UUID> riders = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            Object inside = SableBridge.containing(player).orElse(null);
            if (inside != null) {
                if (SableBridge.uniqueId(inside).filter(id::equals).isPresent()) {
                    riders.add(player.getUUID());
                }
                // Never award a second structure's fare by proximity when containment is known.
                continue;
            }
            ServerLevel level = player.serverLevel();
            Object sub = SubLevelIndex.find(level, id);
            if (sub != null && nearAnySeat(sub, seats, player, level)) {
                riders.add(player.getUUID());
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
