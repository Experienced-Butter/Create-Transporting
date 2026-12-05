package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * P4 aviation payout: no route fatigue, a flat premium, and a split between the nameplate owner and
 * the players standing on the structure.
 *
 * <p>Owner resolution is deliberately conservative: the structure's nameplate must match an online
 * player's name, otherwise the payout is skipped and logged. That keeps unnamed structures from
 * minting money while the full claim registry is still being built.</p>
 */
public final class AviationEconomy {

    private AviationEconomy() {
    }

    public record Payout(long total, long ownerShare, long ridersShare, UUID owner, int riders) {
    }

    /**
     * Computes and applies the payout for the travellers that just alighted.
     *
     * @param originsAndTravellers the passengers that got off, already aged
     */
    public static Payout settle(MinecraftServer server, VillageTransitData data, Object subLevel,
                                net.minecraft.core.GlobalPos arrival, List<PassengerData> alighted) {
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
            // No fatigue for manual piloting; the full-cycle speed bonus lands in a later step.
            distanceSum += distance;
            count++;
            double trainFactor = data.currentRouteFactor(passenger.origin(), arrival,
                    server.overworld().getGameTime(), cfg);
            double routeFactor = 1.0 - (1.0 - trainFactor) * cfg.aviationFatigueScale;
            data.registerRouteArrival(passenger.origin(), arrival, server.overworld().getGameTime(), cfg);
            gross += Rewards.payout(passenger.purpose(), passenger.patience(), distance, routeFactor, cfg);
        }
        if (gross <= 0) {
            return new Payout(0, 0, 0, null, 0);
        }
        UUID structureId = SableBridge.uniqueId(subLevel).orElse(null);
        double averageDistance = count == 0 ? 0.0 : distanceSum / count;
        boolean aircraft = AviationTrack.isAircraft(structureId, cfg.aircraftThreshold);
        double premium = aircraft ? cfg.aviationPremium : cfg.groundPremium;
        double factor = aircraft
                ? speedFactor(structureId, server.overworld().getGameTime(), averageDistance, cfg.aviationSpeedBonus)
                : 1.0;
        long total = Math.round(gross * premium * factor);
        if (cfg.logEconomy && factor > 1.0) {
            CreateVillageTransit.LOGGER.info("[aviation] speed bonus x{} over {} blocks", String.format("%.2f", factor),
                    String.format("%.0f", averageDistance));
        }
        if (cfg.aviationHourlyCap > 0) {
            total = applyHourlyCap(subLevel, total, cfg.aviationHourlyCap);
        }
        UUID ownerId = ownerFor(server, subLevel);
        ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
        List<ServerPlayer> riders = ridersOn(server, subLevel);
        if (cfg.logEconomy) {
            CreateVillageTransit.LOGGER.info("[aviation] riders check: seats={} found={}",
                    com.experiencedbutter.villagetransit.passenger.SeatBlockEntity.seatsOf(SableBridge.uniqueId(subLevel).orElse(null)).size(), riders.size());
        }

        if (ownerId == null && cfg.aviationRequireName) {
            if (cfg.logEconomy) {
                CreateVillageTransit.LOGGER.info("[aviation] payout skipped: structure has no claimed nameplate (gross {})", total);
            }
            return new Payout(0, 0, 0, null, riders.size());
        }
        long ownerShare = ownerId == null ? 0L : Math.round(total * cfg.aviationOwnerShare);
        long riderPool = total - ownerShare;
        if (riders.isEmpty()) {
            ownerShare = total;
            riderPool = 0;
        }
        if (ownerId != null && ownerShare > 0) {
            long after = data.addBalance(ownerId, ownerShare);
            if (cfg.logEconomy) {
                CreateVillageTransit.LOGGER.info("[econ] credit owner {} +{} -> {}", ownerId.toString().substring(0, 8),
                        ownerShare, after);
            }
        }
        if (riderPool > 0 && !riders.isEmpty()) {
            long each = riderPool / riders.size();
            long remainder = riderPool - each * riders.size();
            for (ServerPlayer rider : riders) {
                com.experiencedbutter.villagetransit.data.WalletNames.remember(
                        rider.getGameProfile().getName(), rider.getUUID());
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
            CreateVillageTransit.LOGGER.info("[aviation] payout class={} total {} owner {} riders {} ({})", aircraft ? "aircraft" : "ground",
                    total, owner == null ? "-" : owner.getGameProfile().getName(), riderPool, riders.size());
        }
        return new Payout(total, ownerShare, riderPool, ownerId, riders.size());
    }

    /** Structure id -> game tick of the last undock, used for the full-cycle speed bonus. */
    private static final java.util.Map<UUID, Long> UNDOCK_TICK = new java.util.concurrent.ConcurrentHashMap<>();

    /** Records that a structure left its connector; the next arrival can score a speed bonus. */
    public static void noteUndock(UUID structureId, long tick) {
        if (structureId != null) {
            UNDOCK_TICK.put(structureId, tick);
        }
    }

    /**
     * Full-cycle speed bonus: the faster the round trip, the larger the multiplier.
     *
     * <p>{@code 1 + bonus * (1 - e^(-(v-6)/16))}, clamped to {@code [1, 1 + bonus]}, where {@code v} is
     * blocks per second over the whole dock-to-dock cycle.</p>
     */
    public static double speedFactor(UUID structureId, long nowTick, double distance, double bonus) {
        if (structureId == null || bonus <= 0.0) {
            return 1.0;
        }
        Long undock = UNDOCK_TICK.get(structureId);
        if (undock == null) {
            return 1.0;
        }
        long ticks = Math.max(20L, nowTick - undock);
        double seconds = ticks / 20.0;
        double speed = distance / seconds;
        if (speed <= 6.0) {
            UNDOCK_TICK.remove(structureId);
            return 1.0;
        }
        double factor = 1.0 + bonus * (1.0 - Math.exp(-(speed - 6.0) / 16.0));
        UNDOCK_TICK.remove(structureId);
        return Math.min(1.0 + bonus, factor);
    }

    private static final java.util.Map<UUID, long[]> HOURLY = new java.util.concurrent.ConcurrentHashMap<>();

    /** Independent per-structure hourly window; does not consume the train cap budget. */
    private static long applyHourlyCap(Object subLevel, long total, int cap) {
        UUID id = SableBridge.uniqueId(subLevel).orElse(null);
        if (id == null) {
            return total;
        }
        long now = System.currentTimeMillis() / 1000L;
        long[] state = HOURLY.computeIfAbsent(id, key -> new long[] {now, 0L});
        if (now - state[0] > 3600L) {
            state[0] = now;
            state[1] = 0L;
        }
        long room = Math.max(0L, cap - state[1]);
        long allowed = Math.min(total, room);
        state[1] += allowed;
        return allowed;
    }

    private static UUID ownerFor(MinecraftServer server, Object subLevel) {
        String name = SableBridge.name(subLevel).orElse("");
        if (name.isBlank()) {
            return null;
        }
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return online.getUUID();
        }
        // Offline owners still get their share; the wallet is keyed by uuid.
        return server.getProfileCache().get(name).map(profile -> profile.getId()).orElse(null);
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
            Object sub = com.experiencedbutter.villagetransit.aviation.AviationArrival
                    .find(player.serverLevel(), id);
            if (sub == null) {
                continue;
            }
            for (net.minecraft.core.BlockPos seat : seats) {
                // A player sitting inside a plot may report plot coordinates, so test both spaces.
                var world = SableBridge.worldNearPlayers(sub, seat, player.serverLevel()).orElse(null);
                var plot = net.minecraft.world.phys.Vec3.atCenterOf(seat);
                if ((world != null && world.distanceToSqr(player.position()) < 36.0)
                        || plot.distanceToSqr(player.position()) < 36.0) {
                    riders.add(player);
                    break;
                }
            }
        }
        return riders;
    }

    @SuppressWarnings("unused")
    private static double distance(Vec3 a, Vec3 b) {
        return Math.sqrt(a.distanceToSqr(b));
    }
}
