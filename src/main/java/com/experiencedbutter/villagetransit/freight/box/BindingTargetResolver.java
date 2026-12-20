package com.experiencedbutter.villagetransit.freight.box;

import java.util.Optional;

/**
 * Resolves a station reference chosen by the player into a {@link BindingTarget}.
 *
 * <p>The Minecraft wiring layer implements this against the world: the target must
 * be a Create train station or docking connector connected to track, and platform
 * lamps must resolve it to a village station (village mode) or an organization trade
 * station (organization mode). Unknown, unloaded or unconnected targets return
 * {@link Optional#empty()} (or a target with {@code connected == false} when the
 * owner is known but the link is gone).</p>
 *
 * <p>The domain layer treats a thrown {@link RuntimeException} as {@code resolver_error}
 * and does not change box state, so an adapter bug cannot corrupt a binding.</p>
 */
@FunctionalInterface
public interface BindingTargetResolver {

    Optional<BindingTarget> resolve(String stationId);
}
