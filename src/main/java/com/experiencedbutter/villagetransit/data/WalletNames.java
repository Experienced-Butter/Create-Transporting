package com.experiencedbutter.villagetransit.data;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Name to uuid directory for wallets.
 *
 * <p>Needed because a server may authenticate players through several Yggdrasil sources at once (AkiYggdrasil):
 * the profile cache only knows Mojang accounts, so an offline lookup by name would miss LittleSkin players. The
 * directory is filled from every real login and from every credit we pay, which makes the ledger work on
 * online-mode, offline-mode and multi-source servers alike.</p>
 */
@EventBusSubscriber(modid = "create_village_transit")
public final class WalletNames {

    private static final Map<String, UUID> DIRECTORY = new ConcurrentHashMap<>();

    private WalletNames() {
    }

    public static void remember(String name, UUID id) {
        if (name != null && !name.isBlank() && id != null) {
            DIRECTORY.put(name.toLowerCase(Locale.ROOT), id);
        }
    }

    public static Optional<UUID> lookup(String name) {
        return name == null ? Optional.empty()
                : Optional.ofNullable(DIRECTORY.get(name.toLowerCase(Locale.ROOT)));
    }

    public static Map<String, UUID> snapshot() {
        return Map.copyOf(DIRECTORY);
    }

    public static void restore(Map<String, UUID> stored) {
        DIRECTORY.clear();
        DIRECTORY.putAll(stored);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        remember(event.getEntity().getGameProfile().getName(), event.getEntity().getUUID());
    }
}