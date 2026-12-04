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
            AviationCompat.LOGGER.info("[sable] container={} size={}", container.getClass().getSimpleName(),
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
        try {
            Object plot = subLevel.getClass().getMethod("getPlot").invoke(subLevel);
            if (plot == null) {
                return seats;
            }
            Object minObj = plot.getClass().getMethod("getChunkMin").invoke(plot);
            Object maxObj = plot.getClass().getMethod("getChunkMax").invoke(plot);
            // Plot chunk coordinates are relative to the plot origin; blocks live at origin + local.
            Object plotPos = plot.getClass().getField("plotPos").get(plot);
            int originX = (int) plotPos.getClass().getField("x").get(plotPos);
            int originZ = (int) plotPos.getClass().getField("z").get(plotPos);
            int minX = originX + (int) minObj.getClass().getField("x").get(minObj);
            int minZ = originZ + (int) minObj.getClass().getField("z").get(minObj);
            int maxX = originX + (int) maxObj.getClass().getField("x").get(maxObj);
            int maxZ = originZ + (int) maxObj.getClass().getField("z").get(maxObj);
            AviationCompat.LOGGER.info("[sable] scanning plot origin {},{},{} chunks {}..{} / {}..{}",
                    originX, originZ, 0, minX, maxX, minZ, maxZ);
            int budget = 256;
            for (int cx = minX; cx <= maxX && budget > 0; cx++) {
                for (int cz = minZ; cz <= maxZ && budget > 0; cz++) {
                    budget--;
                    var chunk = level.getChunk(cx, cz);
                    var sections = chunk.getSections();
                    for (int si = 0; si < sections.length; si++) {
                        var section = sections[si];
                        if (section == null || section.hasOnlyAir()) {
                            continue;
                        }
                        int baseY = level.getMinBuildHeight() + si * 16;
                        for (int y = 0; y < 16; y++) {
                            for (int x = 0; x < 16; x++) {
                                for (int z = 0; z < 16; z++) {
                                    var state = section.getBlockState(x, y, z);
                                    if (state.getBlock() instanceof com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock) {
                                        seats.add(new net.minecraft.core.BlockPos(cx * 16 + x, baseY + y, cz * 16 + z));
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
