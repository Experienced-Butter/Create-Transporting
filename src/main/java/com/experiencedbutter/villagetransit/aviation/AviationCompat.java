package com.experiencedbutter.villagetransit.aviation;

import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gate for everything aviation related.
 *
 * <p>Sable / Create: Simulated are <b>optional</b> dependencies: when either is missing this class
 * never touches their types, registers nothing and all aviation features stay invisible. All access
 * to their APIs goes through {@link SableBridge}, which only uses reflection, so the dedicated
 * server can never crash with {@code NoClassDefFoundError} on a vanilla+Create setup.</p>
 */
@EventBusSubscriber(modid = "create_village_transit")
public final class AviationCompat {

    public static final Logger LOGGER = LoggerFactory.getLogger("create_village_transit/aviation");

    private static boolean available;

    private AviationCompat() {
    }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            available = SableBridge.init();
            if (available) {
                LOGGER.info("[aviation] Sable + Create: Simulated detected, aviation transport enabled");
            } else {
                LOGGER.info("[aviation] Sable or Create: Simulated missing, aviation transport disabled");
            }
        });
    }

    /** True when both optional dependencies are installed and their API resolved. */
    public static boolean available() {
        return available;
    }

    public static String statusLine() {
        if (available) {
            return "aviation=ready sable=" + ModList.get().getModContainerById("sable")
                    .map(c -> c.getModInfo().getVersion().toString()).orElse("?");
        }
        boolean sable = ModList.get().isLoaded("sable");
        boolean simulated = ModList.get().isLoaded("simulated");
        return "aviation=disabled sable=" + sable + " simulated=" + simulated;
    }
}
