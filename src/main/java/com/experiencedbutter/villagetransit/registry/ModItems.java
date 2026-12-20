package com.experiencedbutter.villagetransit.registry;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.passenger.PassengerItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class ModItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(CreateVillageTransit.MOD_ID);

    public static final DeferredItem<BlockItem> VILLAGE_STATION =
            ITEMS.registerSimpleBlockItem("village_station", ModBlocks.VILLAGE_STATION);

    public static final DeferredItem<BlockItem> PLATFORM_LAMP =
            ITEMS.registerSimpleBlockItem("platform_lamp", ModBlocks.PLATFORM_LAMP);

    public static final DeferredItem<BlockItem> FOOD_SHELF =
            ITEMS.registerSimpleBlockItem("food_shelf", ModBlocks.FOOD_SHELF);

    public static final DeferredItem<BlockItem> TRADE_STATION =
            ITEMS.registerSimpleBlockItem("trade_station", ModBlocks.TRADE_STATION);

    public static final DeferredItem<PassengerItem> PASSENGER =
            ITEMS.register("passenger", () -> new PassengerItem(new PassengerItem.Properties().stacksTo(1)));

    /** Internal marker for "a player is sitting here"; never obtainable in survival. */
    public static final DeferredItem<net.minecraft.world.item.Item> SEAT_MARKER =
            ITEMS.register("seat_occupant_marker",
                    () -> new net.minecraft.world.item.Item(new net.minecraft.world.item.Item.Properties().stacksTo(1)));

    private static final Map<DyeColor, DeferredItem<BlockItem>> PASSENGER_SEATS =
            new EnumMap<>(DyeColor.class);

    static {
        for (DyeColor color : DyeColor.values()) {
            String name = "passenger_seat_" + color.getName().toLowerCase(Locale.ROOT);
            PASSENGER_SEATS.put(color, ITEMS.registerSimpleBlockItem(name, ModBlocks.getPassengerSeat(color)));
        }
    }

    public static Map<DyeColor, DeferredItem<BlockItem>> passengerSeats() {
        return PASSENGER_SEATS;
    }

    public static final Map<DyeColor, DeferredItem<com.experiencedbutter.villagetransit.food.FoodDispenserItem>> FOOD_DISPENSER_ITEMS =
            new EnumMap<>(DyeColor.class);
    static {
        for (DyeColor color : DyeColor.values()) {
            FOOD_DISPENSER_ITEMS.put(color, ITEMS.register(
                    color.name().toLowerCase(Locale.ROOT) + "_food_dispenser",
                    () -> new com.experiencedbutter.villagetransit.food.FoodDispenserItem(
                            ModBlocks.FOOD_DISPENSERS.get(color).get(),
                            new net.minecraft.world.item.Item.Properties())));
        }
    }

    // ------------------------------------------------------------------ v0.4 license plates (16 colours)
    private static final Map<DyeColor, DeferredItem<BlockItem>> LICENSE_PLATES =
            new EnumMap<>(DyeColor.class);

    static {
        for (DyeColor color : DyeColor.values()) {
            String name = color.getName().toLowerCase(Locale.ROOT) + "_license_plate";
            LICENSE_PLATES.put(color, ITEMS.registerSimpleBlockItem(name, ModBlocks.getLicensePlate(color)));
        }
    }

    public static Map<DyeColor, DeferredItem<BlockItem>> licensePlates() {
        return LICENSE_PLATES;
    }

    // ------------------------------------------------------------------ v0.4 receiving box
    public static final Map<DyeColor, DeferredItem<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem>> RECEIVING_BOXES =
            new EnumMap<>(DyeColor.class);
    static {
        for (DyeColor color : DyeColor.values()) {
            String name = color.name().toLowerCase(Locale.ROOT) + "_receiving_box";
            RECEIVING_BOXES.put(color, ITEMS.register(name,
                    () -> new com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem(
                            ModBlocks.RECEIVING_BOXES.get(color).get(), new net.minecraft.world.item.Item.Properties())));
        }
    }

    public static Map<DyeColor, DeferredItem<com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem>> receivingBoxes() {
        return RECEIVING_BOXES;
    }

    public static final DeferredItem<BlockItem> MARKET_STATION =
            ITEMS.registerSimpleBlockItem("market_station", ModBlocks.MARKET_STATION);

    public static final DeferredItem<com.experiencedbutter.villagetransit.freight.box.FreightPackageItem> FREIGHT_PACKAGE =
            ITEMS.register("freight_package",
                    () -> new com.experiencedbutter.villagetransit.freight.box.FreightPackageItem(
                            new net.minecraft.world.item.Item.Properties().stacksTo(1)));

    private ModItems() {
    }
}
