package com.experiencedbutter.villagetransit.aviation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides whether a physical structure is a ground/water craft or an aircraft.
 *
 * <p>Between two stations the structure is sampled; the largest gap between it and the nearest block below (fluids
 * included, so a boat hull counts as supported by water) decides the class. Up to {@code classification.aircraftThreshold}
 * blocks it is a car/boat/ground-effect vehicle, above it an aircraft. The distinction matters because an aircraft can
 * earn the aviation premium and speed bonus, while a road vehicle must not be judged by flight speed.</p>
 */
public final class AviationTrack {

    /** structure id -> largest clearance seen since the last arrival, in blocks. */
    private static final Map<UUID, Double> MAX_CLEARANCE = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SAMPLES = new ConcurrentHashMap<>();

    private AviationTrack() {
    }

    public static void remember(UUID structureId, Double clearance) {
        if (structureId == null || clearance == null) {
            return;
        }
        MAX_CLEARANCE.merge(structureId, clearance, Math::max);
        SAMPLES.merge(structureId, 1, Integer::sum);
    }

    /** Largest clearance recorded since the last arrival (0 when nothing was sampled). */
    public static double maxClearance(UUID structureId) {
        return structureId == null ? 0.0 : MAX_CLEARANCE.getOrDefault(structureId, 0.0);
    }

    public static boolean isAircraft(UUID structureId, int threshold) {
        return maxClearance(structureId) > threshold;
    }

    public static void reset(UUID structureId) {
        if (structureId != null) {
            MAX_CLEARANCE.remove(structureId);
            SAMPLES.remove(structureId);
        }
    }

    /**
     * Height of a structure above the nearest supporting block, fluids included.
     *
     * <p>Uses the world column height under the structure centre, so water and ground both count as support.</p>
     */
    public static Double clearance(ServerLevel level, net.minecraft.world.phys.Vec3 centre) {
        BlockPos pos = BlockPos.containing(centre);
        int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(),
                pos.getZ());
        if (level.getBlockState(new BlockPos(pos.getX(), surface - 1, pos.getZ())).getFluidState().is(Fluids.WATER)) {
            surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, pos.getX(),
                    pos.getZ());
        }
        return (double) (pos.getY() - surface);
    }
}
