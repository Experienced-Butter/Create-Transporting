package com.experiencedbutter.villagetransit.registry;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.food.FoodShelfMountedStorageType;
import com.simibubi.create.api.contraption.storage.item.MountedItemStorageType;
import com.simibubi.create.api.registry.CreateRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registers the food shelf's mounted storage type (Create registry) and maps the shelf block to it. */
@EventBusSubscriber(modid = CreateVillageTransit.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ModMountedStorageTypes {

    private static volatile FoodShelfMountedStorageType foodShelf;

    private ModMountedStorageTypes() {
    }

    /** The registered type; falls back to a detached instance if queried before registration (e.g. in tests). */
    public static FoodShelfMountedStorageType foodShelfType() {
        FoodShelfMountedStorageType type = foodShelf;
        return type != null ? type : new FoodShelfMountedStorageType();
    }

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        if (!event.getRegistryKey().equals(CreateRegistries.MOUNTED_ITEM_STORAGE_TYPE)) {
            return;
        }
        event.register(CreateRegistries.MOUNTED_ITEM_STORAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(CreateVillageTransit.MOD_ID, "food_shelf"),
                () -> {
                    FoodShelfMountedStorageType type = new FoodShelfMountedStorageType();
                    foodShelf = type;
                    return type;
                });
    }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            FoodShelfMountedStorageType type = foodShelf;
            if (type != null) {
                MountedItemStorageType.REGISTRY.register(ModBlocks.FOOD_SHELF.get(), type);
            }
        });
    }
}