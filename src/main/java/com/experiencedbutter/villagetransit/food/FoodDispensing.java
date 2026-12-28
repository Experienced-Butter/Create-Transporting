package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.simibubi.create.content.logistics.vault.ItemVaultMountedStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.ArrayList;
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
                        || dispenser.isEmpty() || dispenser.targetDim() != level.dimension()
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
                List<BlockEntity> entities = ContainerReturn.structureBlockEntities(level, structureId);
                if (entities.isEmpty()) {
                    continue;
                }
                moved += dispenseToStructure(dispenser, entities);
            }
        }
        return moved;
    }

    private static int dispenseToStructure(FoodDispenserBlockEntity dispenser, List<BlockEntity> entities) {
        // Only classify the fixed entity snapshot. Occupancy and controller status can change after each move.
        List<FoodShelfBlockEntity> shelves = new ArrayList<>();
        List<BlockEntity> vaults = new ArrayList<>();
        for (BlockEntity be : entities) {
            if (be instanceof FoodShelfBlockEntity shelf) {
                shelves.add(shelf);
            }
            if (isVaultBlock(be)) {
                vaults.add(be);
            }
        }
        consolidateStructureVaults(vaults);
        int moved = 0;
        var items = dispenser.items();
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack food = items.get(slot);
            if (food.isEmpty()) {
                continue;
            }
            boolean placed = false;
            for (int i = 0; i < shelves.size(); i++) {
                FoodShelfBlockEntity shelf = shelves.get(i);
                if (shelf.held().isEmpty()) {
                    shelf.setHeld(food.copyWithCount(1));
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "dispense: " + itemId(food) + " -> structure shelf");
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                ItemStack packed = Packaging.pack(food);
                for (int i = 0; i < vaults.size(); i++) {
                    BlockEntity be = vaults.get(i);
                    if (isVaultController(be) && ContainerReturn.insertIntoVault(be, packed)) {
                        placed = true;
                        break;
                    }
                }
            }
            if (placed) {
                dispenser.removeItem(slot, 1);
                moved++;
            }
        }
        return moved;
    }

    private static boolean isVaultBlock(BlockEntity be) {
        return be.getClass().getName().endsWith("ItemVaultBlockEntity");
    }

    private static boolean isVaultController(BlockEntity be) {
        try {
            return Boolean.TRUE.equals(be.getClass().getMethod("isController").invoke(be));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static IItemHandler controllerInventory(BlockEntity be) throws ReflectiveOperationException {
        if (!isVaultController(be)) {
            return null;
        }
        var field = be.getClass().getDeclaredField("inventory");
        field.setAccessible(true);
        return field.get(be) instanceof IItemHandler handler ? handler : null;
    }

    private static ItemStack unsealPortion(ItemStack packed) {
        ItemStack unsealed = Packaging.unseal(packed);
        // unseal copies packaged stacks but may pass other stacks through. Never share the latter with a shelf.
        return unsealed != packed && unsealed.getCount() == 1 ? unsealed : unsealed.copyWithCount(1);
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
                ItemStack unsealed = unsealPortion(packed);
                shelf.setItem(unsealed);
                com.experiencedbutter.villagetransit.util.CateringLog.refill(
                        "train shelf <- vault: " + itemId(unsealed));
                moved++;
            }
            return moved;
        }
        var shelves = manifest.shelves();
        for (TrainManifest.SeatKey key : manifest.shelfLayout()) {
            ItemStack current = shelves.get(key);
            if (current != null && !current.isEmpty()) {
                continue;
            }
            ItemStack packed = extractPackaged(storages);
            if (packed.isEmpty()) {
                break;
            }
            ItemStack unsealed = unsealPortion(packed);
            shelves.put(key, unsealed);
            com.experiencedbutter.villagetransit.util.CateringLog.refill(
                    "train shelf(manifest) <- vault: " + itemId(unsealed));
            moved++;
        }
        return moved;
    }

    private static ItemStack extractPackaged(List<IItemHandler> storages) {
        for (IItemHandler handler : storages) {
            if (!(handler instanceof ItemVaultMountedStorage)) {
                continue; // packaged food only ever lives in Create item vaults
            }
            ItemStack out = extractPackagedFromVault(handler);
            if (!out.isEmpty()) {
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    static ItemStack extractPackagedFromVault(IItemHandler handler) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack source = handler.getStackInSlot(slot);
            if (!Packaging.isPackaged(source)) {
                continue;
            }
            // Extraction mixins may already unseal both previews and real results.
            ItemStack before = source.copy();
            ItemStack preview = handler.extractItem(slot, 1, true);
            if (preview == null || preview.getCount() != 1 || !ItemStack.isSameItem(preview, before)) {
                continue;
            }
            ItemStack out = extractChecked(handler, slot, before, 1);
            if (!out.isEmpty()) {
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    /** The item count removed from the source, not a simulated quantity, determines the transfer. */
    private static ItemStack extractChecked(IItemHandler handler, int slot, ItemStack before, int amount) {
        ItemStack out;
        try {
            out = handler.extractItem(slot, amount, false);
        } catch (RuntimeException failure) {
            out = ItemStack.EMPTY;
        }
        ItemStack after = handler.getStackInSlot(slot);
        if (!after.isEmpty() && !ItemStack.isSameItemSameComponents(before, after)) {
            return ItemStack.EMPTY; // never overwrite an unrelated replacement
        }
        int taken = before.getCount() - after.getCount();
        if (taken <= 0) {
            return ItemStack.EMPTY;
        }
        if (out != null && out.getCount() == taken && taken <= amount && ItemStack.isSameItem(out, before)) {
            return out.copy();
        }
        restore(handler, slot, before, taken);
        return ItemStack.EMPTY;
    }

    private static void restore(IItemHandler handler, int slot, ItemStack source, int amount) {
        int returned = ContainerReturn.insertReal(handler, slot, source.copyWithCount(amount));
        if (returned < amount && handler instanceof IItemHandlerModifiable modifiable) {
            ItemStack current = handler.getStackInSlot(slot);
            if (current.isEmpty() || ItemStack.isSameItemSameComponents(source, current)) {
                modifiable.setStackInSlot(slot, source.copyWithCount(current.getCount() + amount - returned));
            }
        }
    }

    /** Containers owed from eaten food: into the train storage when possible, otherwise dropped at the station. */
    public static void returnPendingContainers(TrainManifest manifest, List<IItemHandler> storages,
                                               net.minecraft.server.level.ServerLevel level,
                                               net.minecraft.core.BlockPos dropPos) {
        var pending = manifest.pendingContainers();
        if (pending.isEmpty()) {
            return;
        }
        var iterator = pending.listIterator();
        while (iterator.hasNext()) {
            ItemStack container = iterator.next().copy();
            if (container.isEmpty()) {
                iterator.remove();
                continue;
            }
            boolean stored = false;
            if (storages != null) {
                for (IItemHandler handler : storages) {
                    if (ContainerReturn.insertIntoHandler(handler, container, false)) {
                        stored = true;
                        break;
                    }
                }
            }
            if (!stored) {
                iterator.set(container);
                if (level == null || dropPos == null
                        || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS)) {
                    continue;
                }
                net.minecraft.world.level.block.Block.popResource(level, dropPos, container.copy());
            }
            iterator.remove();
            com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                    "container: " + itemId(container) + (stored ? " -> train storage" : " -> dropped at station"));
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
            if (!dispenser.isEmpty()) {
                hasFood = true;
                break;
            }
        }
        if (!hasFood) {
            return 0;
        }
        consolidateVaultStacks(trainStorage);
        int moved = 0;
        for (FoodDispenserBlockEntity dispenser : dispensers) {
            var items = dispenser.items();
            for (int slot = 0; slot < items.size(); slot++) {
                ItemStack food = items.get(slot);
                if (food.isEmpty()) {
                    continue;
                }
                if (placeOnShelf(manifest, shelfStorages, food)) {
                    dispenser.removeItem(slot, 1);
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "dispense: " + itemId(food) + " -> train shelf");
                    moved++;
                    continue;
                }
                if (trainStorage != null && placeInStorage(trainStorage, Packaging.pack(food))) {
                    dispenser.removeItem(slot, 1);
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
                    // Our setter copies one portion; retain the defensive copy for custom setters.
                    shelf.setItem(shelf.getClass() == FoodShelfMountedStorage.class ? food : food.copyWithCount(1));
                    ItemStack placed = shelf.getItem();
                    if (placed.getCount() == 1 && ItemStack.isSameItemSameComponents(placed, food)) {
                        return true;
                    }
                }
            }
            return false;
        }
        var shelves = manifest.shelves();
        for (TrainManifest.SeatKey key : manifest.shelfLayout()) {
            ItemStack existing = shelves.get(key);
            if (existing == null || existing.isEmpty()) {
                shelves.put(key, food.copyWithCount(1));
                return true;
            }
        }
        return false;
    }

    private static boolean placeInStorage(List<IItemHandler> storages, ItemStack stack) {
        for (IItemHandler handler : storages) {
            if (!(handler instanceof ItemVaultMountedStorage)) {
                continue; // only Create item vaults may hold packaged food
            }
            if (ContainerReturn.insertIntoHandler(handler, stack, false)) {
                return true;
            }
        }
        return false;
    }

    /** Extracts one packaged food portion from the train's non-shelf mounted storages, or EMPTY. */
    public static ItemStack takePackagedFromContraption(com.simibubi.create.content.contraptions.Contraption contraption) {
        var storage = contraption == null ? null : contraption.getStorage();
        if (storage == null) {
            return ItemStack.EMPTY;
        }
        for (var entry : storage.getAllItemStorages().entrySet()) {
            IItemHandler handler = entry.getValue();
            if (!(handler instanceof ItemVaultMountedStorage)) {
                continue; // only Create item vaults may hold packaged food
            }
            ItemStack out = extractPackagedFromVault(handler);
            if (!out.isEmpty()) {
                return out;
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
        ItemStack unsealed = unsealPortion(packed);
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
        for (BlockEntity be : ContainerReturn.structureBlockEntities(level, structureId)) {
            if (!isVaultBlock(be)) {
                continue;
            }
            try {
                IItemHandler handler = controllerInventory(be);
                if (handler == null) {
                    continue;
                }
                ItemStack out = extractPackagedFromVault(handler);
                if (!out.isEmpty()) {
                    ItemStack unsealed = unsealPortion(out);
                    shelf.setHeld(unsealed);
                    com.experiencedbutter.villagetransit.util.CateringLog.refill(
                            "structure shelf <- vault: " + itemId(unsealed));
                    return true;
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
            if (!(handler instanceof ItemVaultMountedStorage)) {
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

    /** Structure version of {@link #consolidateVaultStacks}: candidates are in structure traversal order. */
    private static int consolidateStructureVaults(List<BlockEntity> vaults) {
        int merged = 0;
        for (BlockEntity be : vaults) {
            try {
                IItemHandler handler = controllerInventory(be);
                if (handler != null) {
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
        // Merging is optional. Without a writable source slot a failed rollback has no safe destination.
        if (!(handler instanceof IItemHandlerModifiable)) {
            return 0;
        }
        int moved = 0;
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack target = handler.getStackInSlot(i);
            if (target.isEmpty()) {
                continue;
            }
            int maxStackSize = target.getMaxStackSize();
            if (maxStackSize <= 1 || Packaging.isPackaged(target)) {
                continue;
            }
            int room = maxStackSize - target.getCount();
            for (int j = i + 1; j < slots && room > 0; j++) {
                ItemStack other = handler.getStackInSlot(j);
                if (other.isEmpty() || other.getCount() <= 0
                        || !ItemStack.isSameItemSameComponents(target, other)) {
                    continue;
                }
                int want = Math.min(room, other.getCount());
                ItemStack simExtract = handler.extractItem(j, want, true);
                if (simExtract == null || simExtract.isEmpty() || !ItemStack.isSameItemSameComponents(simExtract, other)) {
                    continue;
                }
                int attempt = Math.min(want, simExtract.getCount());
                ItemStack simInsert = handler.insertItem(i, simExtract.copyWithCount(attempt), true);
                if (simInsert == null || (!simInsert.isEmpty() && !ItemStack.isSameItemSameComponents(simInsert, other))) {
                    continue;
                }
                int accepted = attempt - simInsert.getCount();
                if (accepted <= 0) {
                    continue;
                }
                ItemStack source = other.copy();
                ItemStack extracted = extractChecked(handler, j, source, accepted);
                if (extracted.isEmpty()) {
                    continue;
                }
                int inserted = ContainerReturn.insertReal(handler, i, extracted);
                if (inserted < extracted.getCount()) {
                    restore(handler, j, source, extracted.getCount() - inserted);
                }
                moved += inserted;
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
