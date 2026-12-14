package com.experiencedbutter.villagetransit.aviation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reflection-only bridge to Sable / Create: Simulated.
 *
 * <p>Deliberately contains no imported Sable types: the mod builds and runs without those jars.
 * Every reflective lookup is cached once in {@link #init()} or on first use — callers are on hot paths and
 * must never pay for {@code Class.forName} / {@code getMethod} again.</p>
 */
public final class SableBridge {

    private static boolean ready;
    private static Object helperRef;

    private static Method getContainingBe;       // ActiveSableCompanion#getContaining(BlockEntity)
    private static Method getContainingEntity;   // ActiveSableCompanion#getContaining(Entity)
    private static Method getContainingLevelPos; // ActiveSableCompanion#getContaining(Level, Vec3i)
    private static Method subLevelGetUniqueId;   // SubLevel#getUniqueId()
    private static Method subLevelGetName;       // SubLevel#getName()
    private static Method subLevelSetName;       // SubLevel#setName(String)
    private static Method subLevelLogicalPose;   // SubLevel#logicalPose()

    // Pose accessors (resolved lazily from the concrete Pose3d class).
    private static volatile Method posePosition;
    private static volatile Method poseOrientation;
    private static volatile Method poseRotationPoint;
    private static volatile Method poseScale;

    // LevelPlot accessors.
    private static volatile Method plotContainsChunk;
    private static volatile Method subLevelGetPlot;

    // Container accessors.
    private static Class<?> holderType;
    private static Method holderGetContainer;
    private static volatile Method containerGetAll;

    private SableBridge() {
    }

    public static boolean init() {
        try {
            Class<?> sable = Class.forName("dev.ryanhcode.sable.Sable");
            helperRef = sable.getField("HELPER").get(null);
            Class<?> companion = Class.forName("dev.ryanhcode.sable.ActiveSableCompanion");
            getContainingBe = companion.getMethod("getContaining", BlockEntity.class);
            getContainingEntity = companion.getMethod("getContaining", Entity.class);
            getContainingLevelPos = companion.getMethod("getContaining", Level.class, net.minecraft.core.Vec3i.class);
            Class<?> subLevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            subLevelGetUniqueId = subLevel.getMethod("getUniqueId");
            subLevelGetName = subLevel.getMethod("getName");
            subLevelSetName = subLevel.getMethod("setName", String.class);
            subLevelLogicalPose = subLevel.getMethod("logicalPose");
            subLevelGetPlot = subLevel.getMethod("getPlot");
            try {
                holderType = Class.forName("dev.ryanhcode.sable.mixinterface.plot.SubLevelContainerHolder");
                holderGetContainer = holderType.getMethod("sable$getPlotContainer");
            } catch (Throwable noHolder) {
                holderType = null;
                holderGetContainer = null;
            }
            ready = true;
            return true;
        } catch (Throwable missing) {
            ready = false;
            return false;
        }
    }

    public static boolean ready() {
        return ready;
    }

    /**
     * Raw enumeration of the structures the server currently holds. Callers on tick paths should go through
     * {@link SubLevelIndex}, which caches this once per tick and per level.
     */
    public static List<Object> allSubLevels(net.minecraft.server.level.ServerLevel level) {
        if (!ready || holderType == null || holderGetContainer == null) {
            return List.of();
        }
        try {
            if (!holderType.isInstance(level)) {
                return List.of();
            }
            Object container = holderGetContainer.invoke(level);
            if (container == null) {
                return List.of();
            }
            Method all = containerGetAll;
            if (all == null) {
                all = container.getClass().getMethod("getAllSubLevels");
                containerGetAll = all;
            }
            Object raw = all.invoke(container);
            if (!(raw instanceof List<?> list) || list.isEmpty()) {
                return List.of();
            }
            return new ArrayList<>(list);
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] enumeration failed: {}", error.toString());
            return List.of();
        }
    }

    /**
     * Seats of a structure: the registry filled by the seat block entities. (Block scanning inside a plot
     * crashed dedicated servers and was removed; see ARCHIVE.md.)
     */
    public static List<BlockPos> scanSeats(net.minecraft.server.level.ServerLevel level, Object subLevel) {
        Optional<UUID> registered = uniqueId(subLevel);
        if (registered.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(com.experiencedbutter.villagetransit.passenger.SeatBlockEntity.seatsOf(registered.get()));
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

    /** Assigns the nameplate shown on a structure; an empty string clears it. */
    public static boolean setName(Object subLevel, String name) {
        if (!ready || subLevel == null) {
            return false;
        }
        try {
            subLevelSetName.invoke(subLevel, name);
            return true;
        } catch (Throwable error) {
            AviationCompat.LOGGER.warn("[sable] setName failed: {}", error.toString());
            return false;
        }
    }

    private static void resolvePoseMethods(Object pose) throws NoSuchMethodException {
        Class<?> type = pose.getClass();
        posePosition = type.getMethod("position");
        poseOrientation = type.getMethod("orientation");
        poseRotationPoint = type.getMethod("rotationPoint");
        poseScale = type.getMethod("scale");
    }

    /**
     * Converts a block position inside a sub-level's plot into world space.
     *
     * <p>Seats, messages and distance checks all use world coordinates; the plot coordinates (millions of
     * blocks away) are only valid inside the structure.</p>
     */
    public static Optional<net.minecraft.world.phys.Vec3> toWorld(Object subLevel, BlockPos local) {
        if (!ready || subLevel == null) {
            return Optional.empty();
        }
        try {
            Object pose = subLevelLogicalPose.invoke(subLevel);
            if (pose == null) {
                return Optional.empty();
            }
            if (posePosition == null) {
                synchronized (SableBridge.class) {
                    if (posePosition == null) {
                        resolvePoseMethods(pose);
                    }
                }
            }
            var position = (org.joml.Vector3dc) posePosition.invoke(pose);
            var orientation = (org.joml.Quaterniondc) poseOrientation.invoke(pose);
            var pivot = (org.joml.Vector3dc) poseRotationPoint.invoke(pose);
            var scale = (org.joml.Vector3dc) poseScale.invoke(pose);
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
     * that chunk. Returns a value only when exactly one structure claims it.
     */
    public static Optional<Object> structureAt(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        if (!ready || level == null) {
            return Optional.empty();
        }
        try {
            var chunk = new net.minecraft.world.level.ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
            Method contains = plotContainsChunk;
            Object match = null;
            for (Object sub : allSubLevels(level)) {
                Object plot = subLevelGetPlot.invoke(sub);
                if (plot == null) {
                    continue;
                }
                if (contains == null) {
                    contains = plot.getClass().getMethod("contains", net.minecraft.world.level.ChunkPos.class);
                    plotContainsChunk = contains;
                }
                Object claimed = contains.invoke(plot, chunk);
                if (Boolean.TRUE.equals(claimed)) {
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
     * translated it, and one of the two guesses is always wrong. A nearby player is the reliable reference.
     * With no players online the pose mapping is used.</p>
     */
    public static Optional<net.minecraft.world.phys.Vec3> worldNearPlayers(Object subLevel, BlockPos pos,
                                                                         net.minecraft.server.level.ServerLevel level) {
        net.minecraft.world.phys.Vec3 raw = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        Optional<net.minecraft.world.phys.Vec3> converted = toWorld(subLevel, pos);
        if (converted.isEmpty()) {
            return Optional.of(raw);
        }
        net.minecraft.world.phys.Vec3 mapped = converted.get();
        boolean rawWins = false;
        boolean anyPlayer = false;
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            anyPlayer = true;
            double toMapped = player.position().distanceToSqr(mapped);
            double toRaw = player.position().distanceToSqr(raw);
            if (toRaw < toMapped) {
                rawWins = true;
            }
        }
        if (!anyPlayer) {
            return Optional.of(mapped);
        }
        return Optional.of(rawWins ? raw : mapped);
    }

    /** World-space posed object of the sub-level, best effort. */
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
