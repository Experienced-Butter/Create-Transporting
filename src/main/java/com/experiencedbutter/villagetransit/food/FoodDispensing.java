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
                                         List<FoodShelfMountedStorage> shelfStorages,
                                         net.minecraft.server.level.ServerLevel level, BlockPos stationPos) {
        dispense(manifest, trainStorage, shelfStorages, FoodDispenserBlockEntity.boundTo(level,
                FoodDispenserBlockEntity.TARGET_STATION, stationPos));
    }

    /** Dispenses connector-bound dispensers into the physical structure currently docked at that connector. */
    public static int dispenseAtConnectors(net.minecraft.server.MinecraftServer server) {
        int moved = 0;
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            for (FoodDispenserBlockEntity dispenser : FoodDispenserBlockEntity.loadedIn(level)) {
                if (dispenser.targetType() != FoodDispenserBlockEntity.TARGET_CONNECTOR
                        || dispenser.filledSlots() == 0 || dispenser.targetDim() != level.dimension()
                        || !level.isLoaded(dispenser.targetPos())) {
                    continue;
                }
                var be = level.getBlockEntity(dispenser.targetPos());
                if (!com.experiencedbutter.villagetransit.aviation.DockBridge.isConnector(be)
                        || !com.experiencedbutter.villagetransit.aviation.DockBridge.isLocked(be)) {
                    continue;
                }
                java.util.UUID structureId = com.experiencedbutter.villagetransit.aviation.DockBridge
                        .dockedSubLevel(be).orElse(null);
                if (structureId == null) {
                    continue;
                }
                java.util.List<net.minecraft.world.level.block.entity.BlockEntity> entities =
                        ContainerReturn.structureBlockEntities(level, structureId);
                if (entities.isEmpty()) {
                    continue;
                }
                moved += dispenseToStructure(dispenser, entities);
            }
        }
        return moved;
    }

    private static int dispenseToStructure(FoodDispenserBlockEntity dispenser,
                                           java.util.List<net.minecraft.world.level.block.entity.BlockEntity> entities) {
        consolidateStructureVaults(entities);
        int moved = 0;
        for (int slot = 0; slot < dispenser.items().size(); slot++) {
            ItemStack food = dispenser.items().get(slot);
            if (food.isEmpty()) {
                continue;
            }
            boolean placed = false;
            for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                if (be instanceof FoodShelfBlockEntity shelf && shelf.held().isEmpty()) {
                    shelf.setHeld(food.copyWithCount(1));
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "dispense: " + itemId(food) + " -> structure shelf");
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                ItemStack packed = Packaging.pack(food);
                for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                    if (be.getClass().getName().endsWith("ItemVaultBlockEntity")
                            && isVaultController(be) && ContainerReturn.insertIntoVault(be, packed)) {
                        placed = true;
                        break;
                    }
                }
            }
            if (placed) {
                dispenser.removeOne(slot);
                moved++;
            }
        }
        return moved;
    }

    private static boolean isVaultController(net.minecraft.world.level.block.entity.BlockEntity be) {
        try {
            return Boolean.TRUE.equals(be.getClass().getMethod("isController").invoke(be));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** After feeding: move packaged food from the train's storages back onto empty shelves and unseal it. */
    public static int refillShelvesFromStorage(TrainManifest manifest, List<IItemHandler> storages,
                                               List<FoodShelfMountedStorage> shelfStorages) {
        if (storages == null || storages.isEmpty()) {
            return 0;
        }
        int moved = 0;
        if (shelfStorages != null && !shelfStorages.isEmpty()) {
            for (FoodShelfMountedStorage shelf : shelfStorages) {
                if (!shelf.getItem().isEmpty()) {
                    continue;
                }
                ItemStack packed = extractPackaged(storages);
                if (packed.isEmpty()) {
                    break;
                }
                ItemStack unsealed = Packaging.unseal(packed).copyWithCount(1);
                shelf.setItem(unsealed);
                com.experiencedbutter.villagetransit.util.CateringLog.refill(
                        "train shelf <- vault: " + itemId(unsealed));
                moved++;
            }
            return moved;
        }
        for (TrainManifest.SeatKey key : manifest.shelfLayout()) {
            ItemStack current = manifest.shelves().get(key);
            if (current != null && !current.isEmpty()) {
                continue;
            }
            ItemStack packed = extractPackaged(storages);
            if (packed.isEmpty()) {
                break;
            }
            ItemStack unsealed = Packaging.unseal(packed).copyWithCount(1);
            manifest.shelves().put(key, unsealed);
            com.experiencedbutter.villagetransit.util.CateringLog.refill(
                    "train shelf(manifest) <- vault: " + itemId(unsealed));
            moved++;
        }
        return moved;
    }

    private static ItemStack extractPackaged(List<IItemHandler> storages) {
        for (IItemHandler handler : storages) {
            if (!(handler instanceof com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage)) {
                continue; // packaged food only ever lives in Create item vaults
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (Packaging.isPackaged(handler.getStackInSlot(slot))) {
                    ItemStack out = handler.extractItem(slot, 1, false);
                    if (!out.isEmpty()) {
                        return out;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** Containers owed from eaten food: into the train storage when possible, otherwise dropped at the station. */
    public static void returnPendingContainers(TrainManifest manifest, List<IItemHandler> storages,
                                               net.minecraft.server.level.ServerLevel level,
                                               net.minecraft.core.BlockPos dropPos) {
        if (manifest.pendingContainers().isEmpty()) {
            return;
        }
        java.util.Iterator<ItemStack> iterator = manifest.pendingContainers().iterator();
        while (iterator.hasNext()) {
            ItemStack container = iterator.next();
            boolean stored = false;
            if (storages != null) {
                for (IItemHandler handler : storages) {
                    for (int slot = 0; slot < handler.getSlots(); slot++) {
                        if (handler.insertItem(slot, container, true).isEmpty()) {
                            handler.insertItem(slot, container.copy(), false);
                            stored = true;
                            break;
                        }
                    }
                    if (stored) {
                        break;
                    }
                }
            }
            if (!stored && level != null) {
                net.minecraft.world.level.block.Block.popResource(level, dropPos, container.copy());
            }
            com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                    "container: " + itemId(container) + (stored ? " -> train storage" : " -> dropped at station"));
            iterator.remove();
        }
    }

    public static int dispense(TrainManifest manifest, List<IItemHandler> trainStorage,
                               List<FoodShelfMountedStorage> shelfStorages,
                               List<FoodDispenserBlockEntity> dispensers) {
        if (dispensers.isEmpty()) {
            return 0;
        }
        boolean hasFood = false;
        for (FoodDispenserBlockEntity dispenser : dispensers) {
            for (ItemStack stack : dispenser.items()) {
                if (!stack.isEmpty()) {
                    hasFood = true;
                    break;
                }
            }
            if (hasFood) {
                break;
            }
        }
        if (hasFood) {
            consolidateVaultStacks(trainStorage);
        }
        int moved = 0;
        for (FoodDispenserBlockEntity dispenser : dispensers) {
            for (int slot = 0; slot < dispenser.items().size(); slot++) {
                ItemStack food = dispenser.items().get(slot);
                if (food.isEmpty()) {
                    continue;
                }
                if (placeOnShelf(manifest, shelfStorages, food)) {
                    dispenser.removeOne(slot);
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "dispense: " + itemId(food) + " -> train shelf");
                    moved++;
                    continue;
                }
                if (trainStorage != null && placeInStorage(trainStorage, Packaging.pack(food))) {
                    dispenser.removeOne(slot);
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "dispense: " + itemId(food) + " -> train vault (packaged)");
                    moved++;
                }
            }
        }
        return moved;
    }

    private static boolean placeOnShelf(TrainManifest manifest, List<FoodShelfMountedStorage> shelfStorages,
                                        ItemStack food) {
        if (shelfStorages != null && !shelfStorages.isEmpty()) {
            for (FoodShelfMountedStorage shelf : shelfStorages) {
                if (shelf.getItem().isEmpty() && shelf.isItemValid(0, food)) {
                    shelf.setItem(food.copyWithCount(1));
                    return true;
                }
            }
            return false;
        }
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
            if (!(handler instanceof com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage)) {
                continue; // only Create item vaults may hold packaged food
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (handler.insertItem(slot, stack, true).isEmpty()) {
                    handler.insertItem(slot, stack, false);
                    return true;
                }
            }
        }
        return false;
    }

    /** Extracts one packaged food portion from the train's non-shelf mounted storages, or EMPTY. */
    public static ItemStack takePackagedFromContraption(com.simibubi.create.content.contraptions.Contraption contraption) {
        if (contraption == null || contraption.getStorage() == null) {
            return ItemStack.EMPTY;
        }
        for (var entry : contraption.getStorage().getAllItemStorages().entrySet()) {
            if (entry.getValue() instanceof FoodShelfMountedStorage) {
                continue;
            }
            if (!(entry.getValue() instanceof com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage)) {
                continue; // only Create item vaults may hold packaged food
            }
            IItemHandler handler = entry.getValue();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (Packaging.isPackaged(handler.getStackInSlot(slot))) {
                    ItemStack out = handler.extractItem(slot, 1, false);
                    if (!out.isEmpty()) {
                        return out;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** Refills one train shelf immediately after a player ate from it (from packaged vault food). */
    public static boolean refillShelfOnTrain(com.simibubi.create.content.contraptions.Contraption contraption,
                                             FoodShelfMountedStorage shelf) {
        if (shelf == null || !shelf.getItem().isEmpty()) {
            return false;
        }
        ItemStack packed = takePackagedFromContraption(contraption);
        if (packed.isEmpty()) {
            return false;
        }
        ItemStack unsealed = Packaging.unseal(packed).copyWithCount(1);
        shelf.setItem(unsealed);
        com.experiencedbutter.villagetransit.util.CateringLog.refill(
                "train shelf <- vault: " + itemId(unsealed));
        return true;
    }

    /** Refills one physical-structure shelf immediately after a player ate from it (from structure vaults). */
    public static boolean refillStructureShelf(net.minecraft.server.level.ServerLevel level, java.util.UUID structureId,
                                               FoodShelfBlockEntity shelf) {
        if (level == null || structureId == null || shelf == null || !shelf.held().isEmpty()) {
            return false;
        }
        for (net.minecraft.world.level.block.entity.BlockEntity be
                : ContainerReturn.structureBlockEntities(level, structureId)) {
            if (!be.getClass().getName().endsWith("ItemVaultBlockEntity")) {
                continue;
            }
            try {
                if (!Boolean.TRUE.equals(be.getClass().getMethod("isController").invoke(be))) {
                    continue;
                }
                var field = be.getClass().getDeclaredField("inventory");
                field.setAccessible(true);
                if (field.get(be) instanceof IItemHandler handler) {
                    for (int slot = 0; slot < handler.getSlots(); slot++) {
                        if (Packaging.isPackaged(handler.getStackInSlot(slot))) {
                            ItemStack out = handler.extractItem(slot, 1, false);
                            if (!out.isEmpty()) {
                                ItemStack unsealed = Packaging.unseal(out).copyWithCount(1);
                                shelf.setHeld(unsealed);
                                com.experiencedbutter.villagetransit.util.CateringLog.refill(
                                        "structure shelf <- vault: " + itemId(unsealed));
                                return true;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Merges identical stackable items (returned empty glass bottles, bowls, buckets, ...) across the slots of
     * the given Create item vault handlers. Called whenever the food dispenser is about to load food so old
     * one-per-slot containers do not waste vault space.
     */
    public static int consolidateVaultStacks(List<IItemHandler> storages) {
        if (storages == null || storages.isEmpty()) {
            return 0;
        }
        int merged = 0;
        for (IItemHandler handler : storages) {
            if (!(handler instanceof com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage)) {
                continue;
            }
            merged += consolidateHandler(handler);
        }
        if (merged > 0) {
            com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                    "stack: merged " + merged + " item(s) in item vaults");
        }
        return merged;
    }

    /** Structure version of {@link #consolidateVaultStacks}: scans controller item vault block entities. */
    private static int consolidateStructureVaults(java.util.List<net.minecraft.world.level.block.entity.BlockEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return 0;
        }
        int merged = 0;
        for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
            if (!be.getClass().getName().endsWith("ItemVaultBlockEntity")) {
                continue;
            }
            try {
                if (!Boolean.TRUE.equals(be.getClass().getMethod("isController").invoke(be))) {
                    continue;
                }
                var field = be.getClass().getDeclaredField("inventory");
                field.setAccessible(true);
                if (field.get(be) instanceof IItemHandler handler) {
                    merged += consolidateHandler(handler);
                }
            } catch (Throwable ignored) {
            }
        }
        if (merged > 0) {
            com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                    "stack: merged " + merged + " item(s) in structure item vaults");
        }
        return merged;
    }

    private static int consolidateHandler(IItemHandler handler) {
        int moved = 0;
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack target = handler.getStackInSlot(i);
            if (target.isEmpty() || target.getMaxStackSize() <= 1) {
                continue;
            }
            int room = target.getMaxStackSize() - target.getCount();
            for (int j = i + 1; j < slots && room > 0; j++) {
                ItemStack other = handler.getStackInSlot(j);
                if (other.isEmpty() || other.getCount() <= 0
                        || !ItemStack.isSameItemSameComponents(target, other)) {
                    continue;
                }
                int want = Math.min(room, other.getCount());
                ItemStack simExtract = handler.extractItem(j, want, true);
                if (simExtract.isEmpty()) {
                    continue;
                }
                int attempt = Math.min(want, simExtract.getCount());
                ItemStack simInsert = handler.insertItem(i, simExtract.copyWithCount(attempt), true);
                int accepted = attempt - simInsert.getCount();
                if (accepted <= 0) {
                    continue;
                }
                ItemStack extracted = handler.extractItem(j, accepted, false);
                if (extracted.isEmpty()) {
                    continue;
                }
                ItemStack remainder = handler.insertItem(i, extracted, false);
                if (!remainder.isEmpty()) {
                    handler.insertItem(j, remainder, false);
                    accepted -= remainder.getCount();
                }
                if (accepted > 0) {
                    moved += accepted;
                }
                target = handler.getStackInSlot(i);
                room = target.getMaxStackSize() - target.getCount();
            }
        }
        return moved;
    }
    private static String itemId(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "-"
                : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
}