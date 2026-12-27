package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Registers the seat traveller renderer. Client only, so a dedicated server never loads it. */
@EventBusSubscriber(modid = "create_village_transit", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientSetup {

    private ClientSetup() {
    }

    @SuppressWarnings("unchecked")
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                (net.minecraft.world.level.block.entity.BlockEntityType<com.experiencedbutter.villagetransit.passenger.SeatBlockEntity>)
                        (net.minecraft.world.level.block.entity.BlockEntityType<?>) ModBlockEntities.PASSENGER_SEAT.get(),
                SeatBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(
                (net.minecraft.world.level.block.entity.BlockEntityType<com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity>)
                        (net.minecraft.world.level.block.entity.BlockEntityType<?>) com.experiencedbutter.villagetransit.registry.ModBlockEntities.FOOD_SHELF.get(),
                FoodShelfRenderer::new);
        event.registerBlockEntityRenderer(
                (net.minecraft.world.level.block.entity.BlockEntityType<com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity>)
                        (net.minecraft.world.level.block.entity.BlockEntityType<?>) com.experiencedbutter.villagetransit.registry.ModBlockEntities.MARKET_STATION.get(),
                MarketStationRenderer::new);
        event.registerBlockEntityRenderer(
                (net.minecraft.world.level.block.entity.BlockEntityType<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity>)
                        (net.minecraft.world.level.block.entity.BlockEntityType<?>) com.experiencedbutter.villagetransit.registry.ModBlockEntities.RECEIVING_BOX.get(),
                ReceivingBoxFlagRenderer::new);
    }
}
