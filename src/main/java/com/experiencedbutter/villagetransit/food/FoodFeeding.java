package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import net.minecraft.world.item.ItemStack;

/**
 * Traveller feeding: while a train is travelling, every 10 seconds each loaded shelf tries to feed one
 * traveller. The meal score is accumulated per seat in the manifest and paid out on arrival.
 */
public final class FoodFeeding {

    /** Traveller feeding period while travelling: 10 seconds. */
    public static final int FEED_INTERVAL_TICKS = 200;

    private FoodFeeding() {
    }

    /** Train feeding using Create's mounted shelf storages (displayed on the train and persisted in its NBT). */
    public static int feed(TrainManifest manifest, java.util.List<FoodShelfMountedStorage> shelfStorages) {
        if (shelfStorages == null || shelfStorages.isEmpty()) {
            return feed(manifest);
        }
        if (manifest.seats().isEmpty()) {
            return 0;
        }
        int served = 0;
        for (FoodShelfMountedStorage shelf : shelfStorages) {
            ItemStack food = shelf.getItem();
            if (food.isEmpty()) {
                continue;
            }
            FoodProfile profile = FoodRegistry.profile(food);
            if (profile == null) {
                continue;
            }
            TrainManifest.SeatKey rider = pickRider(manifest, null);
            if (rider == null) {
                continue;
            }
            int score = FoodRules.mealScore(profile.nutrition(), profile.saturation(), profile.effects().size());
            manifest.mealBonus().merge(rider, score, Integer::sum);
            shelf.setItem(ItemStack.EMPTY);
            ItemStack container = FoodEating.containerOf(profile);
            if (!container.isEmpty()) {
                manifest.pendingContainers().add(container);
            }
            served++;
        }
        return served;
    }

    /** @return number of portions that were served this round. */
    public static int feed(TrainManifest manifest) {
        if (manifest.shelves().isEmpty() || manifest.seats().isEmpty()) {
            return 0;
        }
        int served = 0;
        for (TrainManifest.SeatKey shelfKey : manifest.shelfLayout()) {
            ItemStack food = manifest.shelves().get(shelfKey);
            if (food == null || food.isEmpty()) {
                continue;
            }
            FoodProfile profile = FoodRegistry.profile(food);
            if (profile == null) {
                continue;
            }
            TrainManifest.SeatKey rider = pickRider(manifest, shelfKey);
            if (rider == null) {
                continue;
            }
            int score = FoodRules.mealScore(profile.nutrition(), profile.saturation(), profile.effects().size());
            manifest.mealBonus().merge(rider, score, Integer::sum);
            manifest.shelves().remove(shelfKey);
            ItemStack container = FoodEating.containerOf(profile);
            if (!container.isEmpty()) {
                manifest.pendingContainers().add(container);
            }
            served++;
        }
        return served;
    }

    /**
     * Physical structures: on every 10 s tick each shelf on a structure that is not docked feeds one traveller
     * of that structure's manifest; afterwards empty shelves are refilled from packaged food in structure vaults.
     */
    public static int feedStructures(net.minecraft.server.level.ServerLevel level,
                                     com.experiencedbutter.villagetransit.data.VillageTransitData data) {
        int served = 0;
        for (Object sub : com.experiencedbutter.villagetransit.aviation.SubLevelIndex.all(level)) {
            java.util.UUID structureId = com.experiencedbutter.villagetransit.aviation.SableBridge
                    .uniqueId(sub).orElse(null);
            if (structureId == null) {
                continue;
            }
            TrainManifest manifest = data.peekManifest(structureId);
            if (manifest == null || manifest.seats().isEmpty() || isDocked(level, data, structureId)) {
                continue;
            }
            java.util.List<net.minecraft.world.level.block.entity.BlockEntity> entities =
                    ContainerReturn.structureBlockEntities(level, structureId);
            if (entities.isEmpty()) {
                continue;
            }
            for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                if (!(be instanceof FoodShelfBlockEntity shelf) || shelf.held().isEmpty()) {
                    continue;
                }
                FoodProfile profile = FoodRegistry.profile(shelf.held());
                if (profile == null) {
                    continue;
                }
                TrainManifest.SeatKey rider = pickRider(manifest, null);
                if (rider == null) {
                    break;
                }
                int score = FoodRules.mealScore(profile.nutrition(), profile.saturation(), profile.effects().size());
                manifest.mealBonus().merge(rider, score, Integer::sum);
                shelf.setHeld(ItemStack.EMPTY);
                ItemStack container = FoodEating.containerOf(profile);
                if (!container.isEmpty()) {
                    manifest.pendingContainers().add(container);
                }
                served++;
            }
            // Refill empty shelves with packaged food taken from the structure's vaults (unsealed).
            for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                if (!(be instanceof FoodShelfBlockEntity shelf) || shelf.held().isEmpty()) {
                    if (be instanceof FoodShelfBlockEntity shelf && shelf.held().isEmpty()) {
                        ItemStack packed = takePackagedFromVaults(entities);
                        if (!packed.isEmpty()) {
                            shelf.setHeld(Packaging.unseal(packed).copyWithCount(1));
                        }
                    }
                }
            }
        }
        return served;
    }

    private static boolean isDocked(net.minecraft.server.level.ServerLevel level,
                                    com.experiencedbutter.villagetransit.data.VillageTransitData data,
                                    java.util.UUID structureId) {
        for (var entry : data.lampEntries()) {
            var lamp = entry.getValue();
            if (lamp.connectorPos == null || lamp.connectorPos.dimension() != level.dimension()) {
                continue;
            }
            if (!level.isLoaded(lamp.connectorPos.pos())) {
                continue;
            }
            var connector = level.getBlockEntity(lamp.connectorPos.pos());
            if (com.experiencedbutter.villagetransit.aviation.DockBridge.isConnector(connector)
                    && com.experiencedbutter.villagetransit.aviation.DockBridge.isLocked(connector)
                    && com.experiencedbutter.villagetransit.aviation.DockBridge.dockedSubLevel(connector)
                            .map(structureId::equals).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack takePackagedFromVaults(
            java.util.List<net.minecraft.world.level.block.entity.BlockEntity> entities) {
        for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
            if (!be.getClass().getName().endsWith("ItemVaultBlockEntity")) {
                continue;
            }
            try {
                var controller = be.getClass().getMethod("isController");
                if (!Boolean.TRUE.equals(controller.invoke(be))) {
                    continue;
                }
                var field = be.getClass().getDeclaredField("inventory");
                field.setAccessible(true);
                if (field.get(be) instanceof net.neoforged.neoforge.items.IItemHandler handler) {
                    for (int slot = 0; slot < handler.getSlots(); slot++) {
                        if (Packaging.isPackaged(handler.getStackInSlot(slot))) {
                            ItemStack out = handler.extractItem(slot, 1, false);
                            if (!out.isEmpty()) {
                                return out;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return ItemStack.EMPTY;
    }

    private static TrainManifest.SeatKey pickRider(TrainManifest manifest, TrainManifest.SeatKey shelfKey) {
        TrainManifest.SeatKey fallback = null;
        for (TrainManifest.SeatKey seat : manifest.seats().keySet()) {
            if (seat.carriage() == shelfKey.carriage()) {
                return seat;
            }
            if (fallback == null) {
                fallback = seat;
            }
        }
        return fallback;
    }
}