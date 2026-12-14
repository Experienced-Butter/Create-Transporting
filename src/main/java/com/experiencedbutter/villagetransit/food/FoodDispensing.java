package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;

/**
 * Moves food out of food dispensers into a train: first into empty food shelves, then the remaining portions
 * are packed and inserted into the train's item storages (item vaults).
 */
public final class FoodDispensing {

    private FoodDispensing() {
    }

    public static void dispenseAtStation(TrainManifest manifest, List<IItemHandler> trainStorage,
                                         net.minecraft.server.level.ServerLevel level, BlockPos stationPos) {
        dispense(manifest, trainStorage, FoodDispenserBlockEntity.boundTo(level,
                FoodDispenserBlockEntity.TARGET_STATION, stationPos));
    }

    public static int dispense(TrainManifest manifest, List<IItemHandler> trainStorage,
                               List<FoodDispenserBlockEntity> dispensers) {
        if (dispensers.isEmpty()) {
            return 0;
        }
        int moved = 0;
        for (FoodDispenserBlockEntity dispenser : dispensers) {
            for (int slot = 0; slot < dispenser.items().size(); slot++) {
                ItemStack food = dispenser.items().get(slot);
                if (food.isEmpty()) {
                    continue;
                }
                if (placeOnShelf(manifest, food)) {
                    dispenser.removeOne(slot);
                    moved++;
                    continue;
                }
                if (trainStorage != null && placeInStorage(trainStorage, Packaging.pack(food))) {
                    dispenser.removeOne(slot);
                    moved++;
                }
            }
        }
        return moved;
    }

    private static boolean placeOnShelf(TrainManifest manifest, ItemStack food) {
        for (TrainManifest.SeatKey key : manifest.shelfLayout()) {
            ItemStack existing = manifest.shelves().get(key);
            if (existing == null || existing.isEmpty()) {
                manifest.shelves().put(key, food.copyWithCount(1));
                return true;
            }
        }
        return false;
    }

    private static boolean placeInStorage(List<IItemHandler> storages, ItemStack stack) {
        for (IItemHandler handler : storages) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (handler.insertItem(slot, stack, true).isEmpty()) {
                    handler.insertItem(slot, stack, false);
                    return true;
                }
            }
        }
        return false;
    }
}