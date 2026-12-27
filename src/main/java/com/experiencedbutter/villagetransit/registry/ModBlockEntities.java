package com.experiencedbutter.villagetransit.registry;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.village.VillageStationBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateVillageTransit.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VillageStationBlockEntity>> VILLAGE_STATION =
            BLOCK_ENTITIES.register("village_station", () -> BlockEntityType.Builder
                    .of(VillageStationBlockEntity::new, ModBlocks.VILLAGE_STATION.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.village.PlatformLampBlockEntity>> PLATFORM_LAMP =
            BLOCK_ENTITIES.register("platform_lamp", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.village.PlatformLampBlockEntity::new, ModBlocks.PLATFORM_LAMP.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.economy.TradeStationBlockEntity>> TRADE_STATION =
            BLOCK_ENTITIES.register("trade_station", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.economy.TradeStationBlockEntity::new, ModBlocks.TRADE_STATION.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.passenger.SeatBlockEntity>> PASSENGER_SEAT =
            BLOCK_ENTITIES.register("passenger_seat", () -> {
                var blocks = java.util.Arrays.stream(net.minecraft.world.item.DyeColor.values())
                        .map(color -> ModBlocks.seat(color).get())
                        .toArray(net.minecraft.world.level.block.Block[]::new);
                return BlockEntityType.Builder.of(com.experiencedbutter.villagetransit.passenger.SeatBlockEntity::new, blocks)
                        .build(null);
            });
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity>> FOOD_SHELF =
            BLOCK_ENTITIES.register("food_shelf", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity::new, ModBlocks.FOOD_SHELF.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity>> FOOD_DISPENSER =
            BLOCK_ENTITIES.register("food_dispenser", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity::new,
                            ModBlocks.FOOD_DISPENSERS.values().stream()
                                    .map(holder -> holder.get()).toArray(net.minecraft.world.level.block.Block[]::new))
                    .build(null));

    /** One shared block entity type for all 16 license plate colours. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.license.LicensePlateBlockEntity>> LICENSE_PLATE =
            BLOCK_ENTITIES.register("license_plate", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.license.LicensePlateBlockEntity::new,
                            ModBlocks.LICENSE_PLATES.values().stream()
                                    .map(holder -> holder.get()).toArray(net.minecraft.world.level.block.Block[]::new))
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity>> RECEIVING_BOX =
            BLOCK_ENTITIES.register("receiving_box", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity::new,
                            ModBlocks.RECEIVING_BOXES.values().stream()
                                    .map(holder -> holder.get()).toArray(net.minecraft.world.level.block.Block[]::new))
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity>> MARKET_STATION =
            BLOCK_ENTITIES.register("market_station", () -> BlockEntityType.Builder
                    .of(com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity::new,
                            ModBlocks.MARKET_STATION.get())
                    .build(null));

    private ModBlockEntities() {
    }
}
