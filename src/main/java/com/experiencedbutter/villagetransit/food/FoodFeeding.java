package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Traveller feeding: while a train (or an undocked physical structure) is travelling, every feeding round
 * (default 10 s) each shelf feeds at most one traveller and each traveller eats/drinks at most one portion.
 * The meal value (see {@link CateringBalance}) is accumulated per seat in the manifest and paid out on arrival.
 */
public final class FoodFeeding {

    /** Default traveller feeding period while travelling: 10 seconds. */
    public static final int FEED_INTERVAL_TICKS = 200;

    private FoodFeeding() {
    }

    /** Bookkeeping for one feeding round (one shelf -> one traveller, one traveller -> one portion). */
    private static final class Round {
        final TrainManifest manifest;
        final TrainManifest.SeatKey[] seats;
        final boolean[] served;
        final int[] carriage;
        final int[] timesServed;

        Round(TrainManifest manifest) {
            this.manifest = manifest;
            // Snapshot in manifest order: seat order breaks ties for the entire round.
            this.seats = manifest.seats().keySet().toArray(TrainManifest.SeatKey[]::new);
            this.served = new boolean[seats.length];
            this.carriage = new int[seats.length];
            this.timesServed = new int[seats.length];
            for (int i = 0; i < seats.length; i++) {
                TrainManifest.SeatKey seat = seats[i];
                carriage[i] = seat.carriage();
                timesServed[i] = manifest.mealCount().getOrDefault(seat, 0);
            }
        }

        TrainManifest.SeatKey pick(int shelfCarriage) {
            int index = CateringBalance.pickRider(carriage, timesServed, served, shelfCarriage);
            if (index < 0) {
                return null;
            }
            served[index] = true;
            timesServed[index]++;
            return seats[index];
        }

        /**
         * Records the feeding. Every portion is stored chronologically in {@code mealValues}; the distance-based
         * full/partial allowance is applied when the traveller gets off (see {@link MealAllowance}). The
         * {@code mealBonus} map keeps the raw sum per seat for diagnostics and legacy saves.
         */
        void commit(TrainManifest.SeatKey rider, ItemStack food, int value) {
            int count = manifest.mealCount().merge(rider, 1, Integer::sum);
            manifest.mealValues().computeIfAbsent(rider, key -> new ArrayList<>()).add(value);
            int rawSeatTotal = manifest.mealBonus().merge(rider, value, Integer::sum);
            com.experiencedbutter.villagetransit.util.CateringLog.feeding(
                    "seat=" + rider.carriage() + "/" + rider.local().toShortString()
                            + " item=" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(food.getItem())
                            + " value=" + value + " mealsThisTrip=" + count
                            + " seatRaw=" + rawSeatTotal);
        }
    }

    /** Computes the payout value of one portion (fill + effects, scaled by recipe complexity and alcohol quality). */
    public static int scoreFood(ItemStack food, MinecraftServer server) {
        if (food == null || food.isEmpty() || server == null) {
            return 0;
        }
        FoodProfile profile = FoodRegistry.profile(food);
        if (profile == null) {
            return 0;
        }
        return scoreFood(food, profile, server);
    }

    /** Scores a portion with a profile already resolved by the caller. */
    private static int scoreFood(ItemStack food, FoodProfile profile, MinecraftServer server) {
        if (food == null || food.isEmpty() || profile == null || server == null) {
            return 0;
        }
        double complexity = FoodComplexity.complexityOf(food, server);
        boolean alcohol = FoodQuality.isAlcohol(food);
        int tier = alcohol ? FoodQuality.qualityTier(food) : 1;
        CateringBalance.MealInput input = new CateringBalance.MealInput(profile.nutrition(),
                profile.saturation(), profile.effects(), complexity, tier, alcohol);
        CateringBalance.Breakdown breakdown = CateringBalance.evaluate(input,
                VTConfig.cateringSettings(), VTConfig.cateringEffectOverrides());
        if (VTConfig.get().logTransfers) {
            com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                    "[catering] item={} fill={} fillValue={} effects={} complexity={} x{} qualityTier={} x{} raw={} value={}",
                    profile.itemId(), String.format("%.1f", breakdown.fill()),
                    String.format("%.1f", breakdown.fillValue()), String.format("%.1f", breakdown.effectValue()),
                    String.format("%.2f", complexity), String.format("%.2f", breakdown.complexityMultiplier()),
                    tier, String.format("%.2f", breakdown.qualityMultiplier()),
                    String.format("%.1f", breakdown.rawTotal()), breakdown.finalValue());
        }
        return breakdown.finalValue();
    }

    /** Train feeding using Create's mounted shelf storages (displayed on the train and persisted in its NBT). */
    public static int feed(TrainManifest manifest, List<FoodShelfMountedStorage> shelfStorages, MinecraftServer server) {
        if (shelfStorages == null || shelfStorages.isEmpty()) {
            return feed(manifest, server);
        }
        if (manifest.seats().isEmpty()) {
            return 0;
        }
        Round round = new Round(manifest);
        int served = 0;
        for (FoodShelfMountedStorage shelf : shelfStorages) {
            ItemStack food = shelf.getItem();
            if (food.isEmpty()) {
                continue;
            }
            FoodProfile profile = FoodRegistry.profile(food);
            if (profile == null) {
                // Defensive: a returned empty container or other non-food item must never stay on a food shelf.
                shelf.setItem(ItemStack.EMPTY);
                manifest.pendingContainers().add(food.copyWithCount(1));
                com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                        "container: " + food.getItem() + " -> removed from food shelf");
                continue;
            }
            TrainManifest.SeatKey rider = round.pick(-1);
            if (rider == null) {
                break;
            }
            round.commit(rider, food, scoreFood(food, profile, server));
            shelf.setItem(ItemStack.EMPTY);
            addContainer(manifest, profile);
            served++;
        }
        return served;
    }

    /** Manifest-backed train feeding (fallback when no mounted shelf storage is loaded). */
    public static int feed(TrainManifest manifest, MinecraftServer server) {
        if (manifest.shelves().isEmpty() || manifest.seats().isEmpty()) {
            return 0;
        }
        Round round = new Round(manifest);
        int served = 0;
        for (TrainManifest.SeatKey shelfKey : manifest.shelfLayout()) {
            ItemStack food = manifest.shelves().get(shelfKey);
            if (food == null || food.isEmpty()) {
                continue;
            }
            FoodProfile profile = FoodRegistry.profile(food);
            if (profile == null) {
                manifest.shelves().remove(shelfKey);
                manifest.pendingContainers().add(food.copyWithCount(1));
                com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                        "container: " + food.getItem() + " -> removed from food shelf");
                continue;
            }
            TrainManifest.SeatKey rider = round.pick(shelfKey.carriage());
            if (rider == null) {
                break;
            }
            round.commit(rider, food, scoreFood(food, profile, server));
            manifest.shelves().remove(shelfKey);
            addContainer(manifest, profile);
            served++;
        }
        return served;
    }

    private static void addContainer(TrainManifest manifest, FoodProfile profile) {
        if (profile == null) {
            return;
        }
        ItemStack container = FoodEating.containerOf(profile);
        if (!container.isEmpty()) {
            manifest.pendingContainers().add(container);
        }
    }

    /**
     * Physical structures: on every feeding round each shelf on a structure that is not docked feeds one
     * traveller of that structure's manifest; afterwards empty shelves are refilled from packaged food in
     * structure vaults.
     */
    public static int feedStructures(ServerLevel level,
                                     com.experiencedbutter.villagetransit.data.VillageTransitData data) {
        int served = 0;
        MinecraftServer server = level.getServer();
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
            List<net.minecraft.world.level.block.entity.BlockEntity> entities =
                    ContainerReturn.structureBlockEntities(level, structureId);
            if (entities.isEmpty()) {
                continue;
            }
            Round round = new Round(manifest);
            for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                if (!(be instanceof FoodShelfBlockEntity shelf) || shelf.held().isEmpty()) {
                    continue;
                }
                FoodProfile profile = FoodRegistry.profile(shelf.held());
                if (profile == null) {
                    // Move stray non-food items (e.g. old returned empty containers) off the shelf; they will be
                    // returned to structure storage on arrival instead of blocking the shelf.
                    ItemStack stray = shelf.held().copy();
                    shelf.setHeld(ItemStack.EMPTY);
                    manifest.pendingContainers().add(stray.copyWithCount(1));
                    com.experiencedbutter.villagetransit.util.CateringLog.conversion(
                            "container: " + stray.getItem() + " -> removed from food shelf");
                    continue;
                }
                TrainManifest.SeatKey rider = round.pick(-1);
                if (rider == null) {
                    break;
                }
                round.commit(rider, shelf.held(), scoreFood(shelf.held(), profile, server));
                shelf.setHeld(ItemStack.EMPTY);
                addContainer(manifest, profile);
                served++;
            }
            // Refill empty shelves with packaged food taken from the structure's vaults (unsealed).
            for (net.minecraft.world.level.block.entity.BlockEntity be : entities) {
                if (be instanceof FoodShelfBlockEntity shelf && shelf.held().isEmpty()) {
                    ItemStack packed = takePackagedFromVaults(entities);
                    if (!packed.isEmpty()) {
                        shelf.setHeld(Packaging.unseal(packed).copyWithCount(1));
                    }
                }
            }
        }
        return served;
    }

    private static boolean isDocked(ServerLevel level,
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
            List<net.minecraft.world.level.block.entity.BlockEntity> entities) {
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
}
