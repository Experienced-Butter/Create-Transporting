package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Registers block entity renderers on the client mod bus. */
@EventBusSubscriber(modid = "create_village_transit", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientSetup {

    private ClientSetup() {
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.PASSENGER_SEAT.get(), SeatBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.FOOD_SHELF.get(), FoodShelfRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.MARKET_STATION.get(), MarketStationRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.RECEIVING_BOX.get(), ReceivingBoxFlagRenderer::new);
    }
}
