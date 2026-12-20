package com.experiencedbutter.villagetransit.registry;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
import com.experiencedbutter.villagetransit.village.PlatformLampBlock;
import com.experiencedbutter.villagetransit.village.VillageStationBlock;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class ModBlocks {

    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(CreateVillageTransit.MOD_ID);

    public static final DeferredBlock<VillageStationBlock> VILLAGE_STATION = BLOCKS.register(
            "village_station",
            () -> new VillageStationBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .strength(3.5F, 6.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(VillageStationBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<PlatformLampBlock> PLATFORM_LAMP = BLOCKS.register(
            "platform_lamp",
            () -> new PlatformLampBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .strength(2.5F, 4.0F)
                    .sound(SoundType.LANTERN)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(PlatformLampBlock.LIT) ? 15 : 0)));

    public static final DeferredBlock<com.experiencedbutter.villagetransit.economy.TradeStationBlock> TRADE_STATION =
            BLOCKS.register("trade_station",
                    () -> new com.experiencedbutter.villagetransit.economy.TradeStationBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_GREEN)
                                    .strength(3.0F, 6.0F)
                                    .sound(SoundType.WOOD)));

    private static final Map<DyeColor, DeferredBlock<PassengerSeatBlock>> PASSENGER_SEATS =
            new EnumMap<>(DyeColor.class);

    static {
        for (DyeColor color : DyeColor.values()) {
            String name = "passenger_seat_" + color.getName().toLowerCase(Locale.ROOT);
            PASSENGER_SEATS.put(color, BLOCKS.register(name,
                    () -> new PassengerSeatBlock(BlockBehaviour.Properties.of()
                            .mapColor(color.getMapColor())
                            .strength(0.5F)
                            .sound(SoundType.WOOL)
                            .noOcclusion(), color)));
        }
    }

    public static DeferredBlock<PassengerSeatBlock> getPassengerSeat(DyeColor color) {
        return PASSENGER_SEATS.get(color);
    }

    public static Map<DyeColor, DeferredBlock<PassengerSeatBlock>> passengerSeats() {
        return PASSENGER_SEATS;
    }

    /** Public accessor so other systems (block entity types, ponder, addons) can reach a seat by colour. */
    public static DeferredBlock<PassengerSeatBlock> seat(net.minecraft.world.item.DyeColor color) {
        return PASSENGER_SEATS.get(color);
    }

    public static final DeferredBlock<com.experiencedbutter.villagetransit.food.FoodShelfBlock> FOOD_SHELF = BLOCKS.register(
            "food_shelf",
            () -> new com.experiencedbutter.villagetransit.food.FoodShelfBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(2.0F, 4.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()));

    public static final Map<DyeColor, DeferredBlock<com.experiencedbutter.villagetransit.food.FoodDispenserBlock>> FOOD_DISPENSERS =
            new EnumMap<>(DyeColor.class);
    static {
        for (DyeColor color : DyeColor.values()) {
            FOOD_DISPENSERS.put(color, BLOCKS.register(color.name().toLowerCase(Locale.ROOT) + "_food_dispenser",
                    () -> new com.experiencedbutter.villagetransit.food.FoodDispenserBlock(BlockBehaviour.Properties.of()
                            .mapColor(color.getMapColor())
                            .strength(1.5F, 3.0F)
                            .sound(SoundType.WOOD)
                            .noOcclusion(), color)));
        }
    }

    public static DeferredBlock<com.experiencedbutter.villagetransit.food.FoodDispenserBlock> getFoodDispenser(DyeColor color) {
        return FOOD_DISPENSERS.get(color);
    }

    // ------------------------------------------------------------------ v0.4 license plates (16 colours)
    public static final Map<DyeColor, DeferredBlock<com.experiencedbutter.villagetransit.license.LicensePlateBlock>> LICENSE_PLATES =
            new EnumMap<>(DyeColor.class);

    static {
        for (DyeColor color : DyeColor.values()) {
            String name = color.getName().toLowerCase(Locale.ROOT) + "_license_plate";
            LICENSE_PLATES.put(color, BLOCKS.register(name,
                    () -> new com.experiencedbutter.villagetransit.license.LicensePlateBlock(BlockBehaviour.Properties.of()
                            .mapColor(color.getMapColor())
                            .strength(1.0F, 3.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion(), color)));
        }
    }

    public static DeferredBlock<com.experiencedbutter.villagetransit.license.LicensePlateBlock> getLicensePlate(DyeColor color) {
        return LICENSE_PLATES.get(color);
    }

    // ------------------------------------------------------------------ v0.4 receiving box
    public static final Map<DyeColor, DeferredBlock<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock>> RECEIVING_BOXES =
            new EnumMap<>(DyeColor.class);
    static {
        for (DyeColor color : DyeColor.values()) {
            String name = color.name().toLowerCase(Locale.ROOT) + "_receiving_box";
            RECEIVING_BOXES.put(color, BLOCKS.register(name,
                    () -> new com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(color.getMapColor())
                                    .strength(2.0F, 4.0F)
                                    .sound(SoundType.WOOD)
                                    .noOcclusion())));
        }
    }

    public static DeferredBlock<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock> getReceivingBox(DyeColor color) {
        return RECEIVING_BOXES.get(color);
    }

    public static final DeferredBlock<com.experiencedbutter.villagetransit.freight.market.MarketStationBlock> MARKET_STATION =
            BLOCKS.register("market_station",
                    () -> new com.experiencedbutter.villagetransit.freight.market.MarketStationBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                                    .strength(2.0F, 4.0F)
                                    .sound(SoundType.WOOD)
                                    .noOcclusion()));

    // Render-only helper blocks for the animated trade station block entity renderer.
    public static final DeferredBlock<Block> MARKET_STATION_CAGE = BLOCKS.register("market_station_cage",
            () -> new Block(BlockBehaviour.Properties.of().noOcclusion().noCollission()));
    public static final DeferredBlock<Block> MARKET_STATION_BODY = BLOCKS.register("market_station_body",
            () -> new Block(BlockBehaviour.Properties.of().noOcclusion().noCollission()));
    public static final DeferredBlock<Block> MARKET_STATION_RODS_SMALL = BLOCKS.register("market_station_rods_small",
            () -> new Block(BlockBehaviour.Properties.of().noOcclusion().noCollission()));
    public static final DeferredBlock<Block> MARKET_STATION_RODS_LARGE = BLOCKS.register("market_station_rods_large",
            () -> new Block(BlockBehaviour.Properties.of().noOcclusion().noCollission()));
    public static final DeferredBlock<Block> MARKET_STATION_FLAME = BLOCKS.register("market_station_flame",
            () -> new Block(BlockBehaviour.Properties.of().noOcclusion().noCollission()));

    private ModBlocks() {
    }
}
