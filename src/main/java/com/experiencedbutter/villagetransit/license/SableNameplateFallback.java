package com.experiencedbutter.villagetransit.license;

import com.experiencedbutter.villagetransit.aviation.SableBridge;
import com.experiencedbutter.villagetransit.data.WalletNames;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * Default legacy fallback: reads the structure's nameplate name from Sable (via the reflection-only
 * {@link SableBridge}) and matches it to a player, exactly like the existing aviation payout
 * ({@code AviationEconomy.ownerFor}): online player first, then the persisted wallet name
 * directory, then the vanilla profile cache. Offline owners are still resolved by UUID.
 *
 * <p>No Aeronautics / Simulated class is referenced directly; if either mod is missing the bridge
 * simply returns empty and this fallback does nothing.</p>
 */
public final class SableNameplateFallback implements LegacyNameplateFallback {

    public static final SableNameplateFallback INSTANCE = new SableNameplateFallback();

    @Override
    public Optional<LicensePlateOwner> resolve(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel) || pos == null) {
            return Optional.empty();
        }
        try {
            Object structure = SableBridge.containing(serverLevel, pos)
                    .or(() -> SableBridge.structureAt(serverLevel, pos))
                    .orElse(null);
            if (structure == null) {
                return Optional.empty();
            }
            Optional<String> name = SableBridge.name(structure);
            if (name.isEmpty()) {
                return Optional.empty();
            }
            String plateName = name.get().trim();
            MinecraftServer server = serverLevel.getServer();
            if (server == null) {
                return Optional.empty();
            }
            ServerPlayer online = server.getPlayerList().getPlayerByName(plateName);
            if (online != null) {
                String resolvedName = online.getGameProfile().getName();
                WalletNames.remember(resolvedName, online.getUUID());
                return Optional.of(LicensePlateOwner.ofLegacy(online.getUUID(), resolvedName));
            }
            Optional<UUID> stored = WalletNames.lookup(plateName);
            if (stored.isEmpty() && server.getProfileCache() != null) {
                stored = server.getProfileCache().get(plateName).map(profile -> profile.getId());
            }
            return stored.map(id -> LicensePlateOwner.ofLegacy(id, plateName));
        } catch (Throwable ignored) {
            // Optional soft dependency: any failure simply means "no legacy owner available".
            return Optional.empty();
        }
    }
}
