package com.experiencedbutter.villagetransit.aviation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Reflection-only bridge to Sable / Create: Simulated.
 *
 * <p>Deliberately contains no imported Sable types: the mod builds and runs without those jars.
 * If a method cannot be resolved the bridge reports unavailable and every caller degrades to the
 * train-only path.</p>
 *
 * <p>Verified against Sable 2.0.6 and Create: Simulated 1.3.2 by {@code javap}.</p>
 */
public final class SableBridge {

    private static boolean ready;
    /** Seat scans are expensive and can be dangerous; cache them per structure for a minute. */
    private static final java.util.Map<java.util.UUID, java.util.List<net.minecraft.core.BlockPos>> SEAT_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<java.util.UUID, long[]> SEAT_CACHE_TIME = new java.util.concurrent.ConcurrentHashMap<>();

    private static Method getContainingBe;       // ActiveSableCompanion#getContaining(BlockEntity)
    private static Method getContainingEntity;   // ActiveSableCompanion#getContaining(Entity)
    private static Method getContainingLevelPos; // ActiveSableCompanion#getContaining(Level, Vec3i)
    private static Method subLevelGetUniqueId;   // SubLevel#getUniqueId()
    private static Method subLevelGetName;       // SubLevel#getName()
    private static Method subLevelLogicalPose;   // SubLevel#logicalPose()

    private SableBridge() {
    }

    public static boolean init() {
        try {
            Class<?> sable = Class.forName("dev.ryanhcode.sable.Sable");
            Object helper = sable.getField("HELPER").get(null);
            Class<?> companion = Class.forName("dev.ryanhcode.sable.ActiveSableCompanion");
            getContainingBe = companion.getMethod("getContaining", BlockEntity.class);
            getContainingEntity = companion.getMethod("getContaining", Entity.class);
            getContainingLevelPos = companion.getMethod("getContaining", Level.class, net.minecraft.core.Vec3i.class);
            Class<?> subLevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            subLevelGetUniqueId = subLevel.getMethod("getUniqueId");
            subLevelGetName = subLevel.getMethod("getName");
            subLevelLogicalPose = subLevel.getMethod("logicalPose");
            helperRef = helper;
            ready = true;
            return true;
        } catch (Throwable missing) {
            ready = false;
            return false;
        }
    }

    private static Object helperRef;

    private static Method containerGet;
    private static Method allSubLevels;

    /** Cheap: returns the structures the server currently holds (no block scanning). */
    /**
     * Cheap: returns the structures the server currently holds (no block scanning).
     *
     * <p>Deliberately avoids {@code SubLevelContainer}: that class has a {@code ClientLevel}
     * overload and merely loading it aborts on a dedicated server. The container is taken from the
     * level itself through Sable's mixin interface instead.</p>
     */
    public static java.util.List<Object> allSubLevels(net.minecraft.server.level.ServerLevel level) {
        if (!ready) {
            return java.util.List.of();
        }
        try {
            Class<?> holderType = Class.forName("dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder");
            if (!holderType.isInstance(level)) {
                return java.util.List.of();
            }
            Method getContainer = holderType.getMethod("sable$getPlotContainer");
            Object container = getContainer.invoke(level);
            if (container == null) {
                AviationCompat.LOGGER.info("[sable] no plot container for this level");
                return java.util.List.of();
            }
            Method all = container.getClass().getMethod("getAllSubLevels");
            java.util.List<?> list = (java.util.List<?>) all.invoke(container);
            AviationCompat.LOGGER.debug("[sable] container={} size={}", container.getClass().getSimpleName(),
                    list == null ? -1 : list.size());
            return list == null ? java.util.List.of() : new java.util.ArrayList<>(list);
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] enumeration failed: {}", error.toString());
            return java.util.List.of();
        }
    }
    /**
     * Scans a sub-level's own plot chunks for our passenger seats.
     *
     * <p>Blocks of an assembled structure live in plot coordinates, so a world-space scan never
     * finds them. Chunk and section iteration is bounded (at most 256 chunks) and skips empty
     * sections, which keeps a vehicle-sized structure cheap.</p>
     */
    public static java.util.List<net.minecraft.core.BlockPos> scanSeats(net.minecraft.server.level.ServerLevel level,
                                                                        Object subLevel) {
        java.util.List<net.minecraft.core.BlockPos> seats = new java.util.ArrayList<>();
        if (!ready || subLevel == null) {
            return seats;
        }
        // Primary source: the seat block entities register themselves through Sable's O(1) containment
        // lookup, so no plot block is ever read (that path crashed servers).
        java.util.Optional<java.util.UUID> registered = uniqueId(subLevel);
        if (registered.isPresent()) {
            var tracked = com.experiencedbutter.villagetransit.passenger.SeatBlockEntity.seatsOf(registered.get());
            if (!tracked.isEmpty()) {
                seats.addAll(tracked);
                return seats;
            }
        }
        // DISABLED: reading blocks inside a plot crashed dedicated servers (out-of-range chunk
        // generation). Seat detection moves to a BlockEntity registry; keep this path off.
        if (true) {
            return seats;
        }
        java.util.UUID cacheId = uniqueId(subLevel).orElse(null);
        if (cacheId != null) {
            long now = System.currentTimeMillis();
            long[] stamp = SEAT_CACHE_TIME.get(cacheId);
            java.util.List<net.minecraft.core.BlockPos> cached = SEAT_CACHE.get(cacheId);
            if (cached != null && stamp != null && now - stamp[0] < 60_000L) {
                return cached;
            }
        }
        try {
            Object plot = subLevel.getClass().getMethod("getPlot").invoke(subLevel);
            if (plot == null) {
                return seats;
            }
            Object accessor = plot.getClass().getMethod("getEmbeddedLevelAccessor").invoke(plot);
            if (!(accessor instanceof net.minecraft.world.level.BlockGetter getter)) {
                return seats;
            }
            net.minecraft.core.BlockPos centre = (net.minecraft.core.BlockPos)
                    plot.getClass().getMethod("getCenterBlock").invoke(plot);
            int radius = 10;
            java.lang.reflect.Method containsChunk = plot.getClass().getMethod("contains", net.minecraft.world.level.ChunkPos.class);
            java.util.Map<Long, Boolean> allowedChunks = new java.util.HashMap<>();
            long deadline = System.nanoTime() + 20_000_000L;
            scan:
            for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(
                    centre.offset(-radius, -radius, -radius), centre.offset(radius, radius, radius))) {
                if (System.nanoTime() > deadline) {
                    AviationCompat.LOGGER.warn("[sable] seat scan hit its 20ms budget, returning {} so far", seats.size());
                    break scan;
                }
                long chunkKey = (((long) (p.getX() >> 4)) << 32) ^ ((p.getZ() >> 4) & 0xFFFFFFFFL);
                Boolean owned = allowedChunks.get(chunkKey);
                if (owned == null) {
                    owned = (Boolean) containsChunk.invoke(plot,
                            new net.minecraft.world.level.ChunkPos(p.getX() >> 4, p.getZ() >> 4));
                    allowedChunks.put(chunkKey, owned);
                }
                if (!owned) {
                    continue;
                }
                if (getter.getBlockState(p).getBlock() instanceof com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock) {
                    seats.add(p.immutable());
                }
            }
            AviationCompat.LOGGER.info("[sable] plot scan centre {} radius {} -> seats {}", centre.toShortString(), radius, seats.size());
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] seat scan failed: {}", error.toString());
        }
        return seats;
    }
    public static boolean ready() {
        return ready;
    }

    /** The Sable sub-level containing this block entity, or empty when unassembled / unavailable. */
    public static Optional<Object> containing(BlockEntity be) {
        if (!ready) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(getContainingBe.invoke(helperRef, be));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<Object> containing(Entity entity) {
        if (!ready) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(getContainingEntity.invoke(helperRef, entity));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<Object> containing(Level level, BlockPos pos) {
        if (!ready) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(getContainingLevelPos.invoke(helperRef, level, pos));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<UUID> uniqueId(Object subLevel) {
        if (!ready || subLevel == null) {
            return Optional.empty();
        }
        try {
            return Optional.of((UUID) subLevelGetUniqueId.invoke(subLevel));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<String> name(Object subLevel) {
        if (!ready || subLevel == null) {
            return Optional.empty();
        }
        try {
            String name = (String) subLevelGetName.invoke(subLevel);
            return name == null || name.isBlank() ? Optional.empty() : Optional.of(name);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /**
     * Converts a block position inside a sub-level's plot into world space.
     *
     * <p>Seats, villagers and messages must all use world coordinates; the plot coordinates (millions
     * of blocks away) are only valid inside the structure.</p>
     */
    public static Optional<net.minecraft.world.phys.Vec3> toWorld(Object subLevel, net.minecraft.core.BlockPos local) {
        if (!ready || subLevel == null) {
            return Optional.empty();
        }
        try {
            Object pose = subLevelLogicalPose.invoke(subLevel);
            if (pose == null) {
                return Optional.empty();
            }
            var position = (org.joml.Vector3dc) pose.getClass().getMethod("position").invoke(pose);
            var orientation = (org.joml.Quaterniondc) pose.getClass().getMethod("orientation").invoke(pose);
            var pivot = (org.joml.Vector3dc) pose.getClass().getMethod("rotationPoint").invoke(pose);
            var scale = (org.joml.Vector3dc) pose.getClass().getMethod("scale").invoke(pose);
            var point = new org.joml.Vector3d(
                    local.getX() + 0.5 - pivot.x(),
                    local.getY() + 0.5 - pivot.y(),
                    local.getZ() + 0.5 - pivot.z());
            point.mul(scale);
            orientation.transform(point);
            point.add(position);
            return Optional.of(new net.minecraft.world.phys.Vec3(point.x, point.y, point.z));
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] toWorld failed: {}", error.toString());
            return Optional.empty();
        }
    }
    /**
     * Finds the structure that owns a block position by asking each sub-level's plot whether it contains
     * that chunk. Returns a value only when exactly one structure claims it, so a shared plot region can
     * never be guessed wrong.
     */
    public static Optional<Object> structureAt(net.minecraft.server.level.ServerLevel level,
                                               net.minecraft.core.BlockPos pos) {
        if (!ready || level == null) {
            return Optional.empty();
        }
        try {
            var chunk = new net.minecraft.world.level.ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
            Object match = null;
            for (Object sub : allSubLevels(level)) {
                Object plot = sub.getClass().getMethod("getPlot").invoke(sub);
                if (plot == null) {
                    continue;
                }
                Object contains = plot.getClass()
                        .getMethod("contains", net.minecraft.world.level.ChunkPos.class)
                        .invoke(plot, chunk);
                if (Boolean.TRUE.equals(contains)) {
                    if (match != null) {
                        return Optional.empty();
                    }
                    match = sub;
                }
            }
            return Optional.ofNullable(match);
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] structureAt failed: {}", error.toString());
            return Optional.empty();
        }
    }
    /**
     * Picks the world position for a seat by choosing whichever candidate sits closest to a nearby player.
     *
     * <p>A block entity inside a plot may report either plot or world coordinates depending on how Sable
     * translated it, and one of the two guesses is always wrong. The player standing on the structure is
     * the reliable reference: the correct candidate is the one next to them.</p>
     */
    public static Optional<net.minecraft.world.phys.Vec3> worldNearPlayers(Object subLevel,
                                                                         net.minecraft.core.BlockPos pos,
                                                                         net.minecraft.server.level.ServerLevel level) {
        net.minecraft.world.phys.Vec3 raw = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        Optional<net.minecraft.world.phys.Vec3> converted = toWorld(subLevel, pos);
        if (converted.isEmpty()) {
            return Optional.of(raw);
        }
        net.minecraft.world.phys.Vec3 mapped = converted.get();
        double best = Double.MAX_VALUE;
        boolean rawWins = false;
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            double toMapped = player.position().distanceToSqr(mapped);
            double toRaw = player.position().distanceToSqr(raw);
            best = Math.min(best, Math.min(toMapped, toRaw));
            if (toRaw < toMapped) {
                rawWins = true;
            }
        }
        return Optional.of(rawWins ? raw : mapped);
    }
    /** Assigns the nameplate shown on a structure; an empty string clears it. */
    public static boolean setName(Object subLevel, String name) {
        if (!ready || subLevel == null) {
            return false;
        }
        try {
            subLevel.getClass().getMethod("setName", String.class).invoke(subLevel, name);
            return true;
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] setName failed: {}", error.toString());
            return false;
        }
    }
    /** World-space centre of the sub-level origin, best effort (used for distance display). */
    public static Optional<Object> logicalPose(Object subLevel) {
        if (!ready || subLevel == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(subLevelLogicalPose.invoke(subLevel));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }
}
