package com.experiencedbutter.villagetransit.license;

import com.experiencedbutter.villagetransit.config.VTConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only owner lookup API for license plates (v0.4-RULES.md section 7).
 *
 * <p>Resolution order used by structure integration:</p>
 * <ol>
 *   <li>{@link #findOwner(Level, BlockPos)} / {@link #findOwnerIn(Level, Collection)}: a license plate
 *       block that carries an owner UUID (the plate's {@link LicensePlateBlockEntity} is written when
 *       the plate is placed);</li>
 *   <li>{@link #nearestOwner(Level, BlockPos, int)}: a plate within a caller-chosen radius of a point
 *       (handy while the structure block set is not available yet);</li>
 *   <li>{@link LegacyNameplateFallback}: only when {@code license.fallbackToLegacyNameplate} is true
 *       (default true) — the old nameplate-name matching rule, provided by default through
 *       {@link SableNameplateFallback} (reflection only, no hard Aeronautics dependency).</li>
 * </ol>
 *
 * <p>Gameplay rule: one structure may only have one valid plate. When several plates are present,
 * callers that pass an ordered collection get the first owned plate in that order; the "one plate per
 * structure" enforcement itself belongs to the structure system and is not implemented here.</p>
 *
 * <p>All methods are safe on the client and on a dedicated server; nothing here touches Sable or
 * Aeronautics classes directly.</p>
 */
public final class LicensePlateOwnership {

    /** Radius (blocks) used by {@link #resolveOwner(Level, BlockPos)} for the "nearby plate" check. */
    public static final int DEFAULT_NEARBY_RADIUS = 4;

    private static volatile LegacyNameplateFallback legacyFallback = SableNameplateFallback.INSTANCE;

    private LicensePlateOwnership() {
    }

    // ------------------------------------------------------------------ plate lookups

    /** Predicate-only queries need neither an owner record nor a snapshot of the position. */
    private static LicensePlateBlockEntity ownedPlateAt(Level level, BlockPos pos) {
        return level == null || pos == null ? null : ownedPlate(level.getBlockEntity(pos));
    }

    private static LicensePlateBlockEntity ownedPlate(BlockEntity be) {
        return be instanceof LicensePlateBlockEntity plate && plate.hasOwner() ? plate : null;
    }

    /**
     * Reads the owner stored in the license plate block entity at exactly {@code pos}.
     * Returns empty when the block is not a license plate, the plate has no owner, or the chunk is
     * not loaded.
     */
    public static Optional<LicensePlateOwner> findOwner(Level level, BlockPos pos) {
        LicensePlateBlockEntity plate = ownedPlateAt(level, pos);
        if (plate != null) {
            return Optional.of(LicensePlateOwner.ofPlate(plate.owner(), plate.ownerName(), pos));
        }
        return Optional.empty();
    }

    /** True when the block at {@code pos} is a license plate carrying a valid owner UUID. */
    public static boolean hasValidPlate(Level level, BlockPos pos) {
        return ownedPlateAt(level, pos) != null;
    }

    /**
     * First owned plate among the given block positions. Iteration order defines priority, so pass a
     * deterministic collection (e.g. a {@code List}) when a structure may contain several plates.
     */
    public static Optional<LicensePlateOwner> findOwnerIn(Level level,
                                                          Collection<BlockPos> positions) {
        if (level == null || positions == null) {
            return Optional.empty();
        }
        for (BlockPos pos : positions) {
            Optional<LicensePlateOwner> owner = findOwner(level, pos);
            if (owner.isPresent()) {
                return owner;
            }
        }
        return Optional.empty();
    }

    /**
     * Owned plate closest to {@code center} inside a cube of the given radius (0 checks only the
     * centre block). Ties are broken deterministically by block coordinates.
     */
    public static Optional<LicensePlateOwner> nearestOwner(Level level, BlockPos center,
                                                           int radius) {
        if (level == null || center == null || radius < 0) {
            return Optional.empty();
        }
        BlockPos min = center.offset(-radius, -radius, -radius);
        BlockPos max = center.offset(radius, radius, radius);
        // betweenClosed reuses its cursor. Snapshot values, not the cursor or the live block entity,
        // so only the final winner needs an immutable position and an owner record.
        UUID bestId = null;
        String bestName = null;
        int bestX = 0, bestY = 0, bestZ = 0;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos cursor : BlockPos.betweenClosed(min, max)) {
            LicensePlateBlockEntity plate = ownedPlate(level.getBlockEntity(cursor));
            if (plate == null) {
                continue;
            }
            double dist = cursor.distSqr(center);
            if (bestId == null || dist < bestDist
                    || (dist == bestDist && comparePositions(cursor, bestX, bestY, bestZ) < 0)) {
                bestId = plate.owner();
                bestName = plate.ownerName();
                bestX = cursor.getX();
                bestY = cursor.getY();
                bestZ = cursor.getZ();
                bestDist = dist;
            }
        }
        return bestId == null ? Optional.empty()
                : Optional.of(LicensePlateOwner.ofPlate(bestId, bestName, new BlockPos(bestX, bestY, bestZ)));
    }

    // ------------------------------------------------------------------ structure-level helpers

    /**
     * Convenience resolution for one point: exact plate at {@code pos}, then the nearest plate within
     * {@link #DEFAULT_NEARBY_RADIUS}, then the legacy nameplate fallback when enabled.
     */
    public static Optional<LicensePlateOwner> resolveOwner(Level level, BlockPos pos) {
        return resolveOwner(level, pos, DEFAULT_NEARBY_RADIUS);
    }

    /** Same as {@link #resolveOwner(Level, BlockPos)} with an explicit nearby search radius. */
    public static Optional<LicensePlateOwner> resolveOwner(Level level, BlockPos pos,
                                                           int nearbyRadius) {
        Optional<LicensePlateOwner> direct = findOwner(level, pos);
        if (direct.isPresent()) {
            return direct;
        }
        Optional<LicensePlateOwner> nearby = nearestOwner(level, pos, nearbyRadius);
        if (nearby.isPresent()) {
            return nearby;
        }
        return legacyOwner(level, pos);
    }

    /**
     * Structure-level lookup entry point: first a plate in the given block set, otherwise the legacy
     * nameplate fallback (when enabled) using the first block as the probe position.
     */
    public static Optional<LicensePlateOwner> ownerOfStructure(Level level,
                                                              Collection<BlockPos> structureBlocks) {
        Optional<LicensePlateOwner> plate = findOwnerIn(level, structureBlocks);
        if (plate.isPresent()) {
            return plate;
        }
        if (structureBlocks == null || structureBlocks.isEmpty()) {
            return Optional.empty();
        }
        return legacyOwner(level, structureBlocks.iterator().next());
    }

    /** True when the server config forces a license plate ({@code license.requirePlate}). */
    public static boolean isPlateRequired() {
        try {
            return VTConfig.get().licenseRequirePlate;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * True when the legacy nameplate fallback is allowed: {@code license.fallbackToLegacyNameplate}
     * is true and {@code license.requirePlate} is false.
     */
    public static boolean isLegacyFallbackAllowed() {
        try {
            VTConfig.Snapshot cfg = VTConfig.get();
            return !cfg.licenseRequirePlate && cfg.licenseFallbackToLegacyNameplate;
        } catch (Throwable ignored) {
            return true;
        }
    }

    // ------------------------------------------------------------------ legacy fallback hook

    /**
     * Runs the legacy nameplate fallback if it is enabled in the config
     * ({@code license.fallbackToLegacyNameplate}, default true).
     */
    public static Optional<LicensePlateOwner> legacyOwner(Level level, BlockPos pos) {
        if (level == null || pos == null || !isLegacyFallbackAllowed()) {
            return Optional.empty();
        }
        LegacyNameplateFallback fallback = legacyFallback;
        if (fallback == null || fallback == LegacyNameplateFallback.NONE) {
            return Optional.empty();
        }
        try {
            return fallback.resolve(level, pos);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /**
     * Replaces the legacy fallback resolver (e.g. a structure system with its own nameplate store).
     * Pass {@link LegacyNameplateFallback#NONE} to disable the hook entirely; the config switch
     * {@code license.fallbackToLegacyNameplate} still applies on top of it.
     */
    public static void setLegacyFallback(LegacyNameplateFallback fallback) {
        legacyFallback = fallback == null ? LegacyNameplateFallback.NONE : fallback;
    }

    /** Convenience: whether {@code playerId} is the owner of the plate at {@code pos}. */
    public static boolean isOwner(Level level, BlockPos pos, UUID playerId) {
        if (playerId == null) {
            return false;
        }
        LicensePlateBlockEntity plate = ownedPlateAt(level, pos);
        return plate != null && playerId.equals(plate.owner());
    }

    private static int comparePositions(BlockPos a, int x, int y, int z) {
        int cmp = Integer.compare(a.getX(), x);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(a.getY(), y);
        return cmp != 0 ? cmp : Integer.compare(a.getZ(), z);
    }
}
