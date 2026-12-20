package com.experiencedbutter.villagetransit.license;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * Hook for the "no license plate" fallback rule (v0.4-RULES.md section 7): when a structure has no
 * license plate and {@code license.fallbackToLegacyNameplate} is enabled, the owner is resolved with
 * the legacy nameplate-name matching rule instead.
 *
 * <p>The default implementation is {@link SableNameplateFallback}, which only reads the structure
 * name through the existing reflection bridge ({@code SableBridge}) and never links against
 * Aeronautics / Simulated classes. Callers that integrate another structure system can install
 * their own resolver via {@link LicensePlateOwnership#setLegacyFallback(LegacyNameplateFallback)}.</p>
 */
@FunctionalInterface
public interface LegacyNameplateFallback {

    /** No legacy lookup at all (used when the fallback feature is disabled by a caller or a test). */
    LegacyNameplateFallback NONE = (level, pos) -> Optional.empty();

    /**
     * Resolves the legacy structure owner at or around {@code pos}.
     *
     * @return an owner with a {@code null} plate position ({@link LicensePlateOwner#legacy()}), or empty
     */
    Optional<LicensePlateOwner> resolve(Level level, BlockPos pos);
}
