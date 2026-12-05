package com.experiencedbutter.villagetransit.train;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Decorative seat villagers are pure decoration: they must never be hurt, killed or removed by players,
 * explosions or environmental damage, because the traveller they represent lives in the manifest.
 */
@EventBusSubscriber(modid = "create_village_transit")
public final class SeatNpcProtection {

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (SeatNpcs.isNpc(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private SeatNpcProtection() {
    }
}