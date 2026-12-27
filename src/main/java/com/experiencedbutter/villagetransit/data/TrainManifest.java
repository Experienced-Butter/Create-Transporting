package com.experiencedbutter.villagetransit.data;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Travellers currently riding a train. Kept per seat so a train that gets unloaded, reloaded or
 * reassembled keeps its passengers; seats that disappear are cleaned up on the next arrival.
 */
public final class TrainManifest {

    /**
     * Identifies one seat. {@code kind} is 0 for Create trains and 1 for Sable sub-levels (v0.2);
     * older saves only contain carriage+local and load as kind 0.
     */
    public record SeatKey(int carriage, BlockPos local, int kind) {
        public static final int KIND_TRAIN = 0;
        public static final int KIND_SUB_LEVEL = 1;

        public SeatKey(int carriage, BlockPos local) {
            this(carriage, local, KIND_TRAIN);
        }
    }

    private final Map<SeatKey, ItemStack> seats = new LinkedHashMap<>();
    /** Seat layout captured when the carriages were loaded; unchanged until the train is dismantled. */
    private final java.util.List<SeatKey> layout = new java.util.ArrayList<>();
    /** Food shelf positions captured from the loaded carriages (same key shape as seats). */
    private final java.util.List<SeatKey> shelfLayout = new java.util.ArrayList<>();
    /** Food portions currently resting on shelf positions (manifest-backed; synced with block entities). */
    private final Map<SeatKey, ItemStack> shelves = new LinkedHashMap<>();

    public Map<SeatKey, ItemStack> seats() {
        return seats;
    }

    public java.util.List<SeatKey> layout() {
        return layout;
    }

    /** Raw sum of meal values per seat (kept for diagnostics, legacy saves and recomposition compatibility). */
    private final Map<SeatKey, Integer> mealBonus = new LinkedHashMap<>();
    /** Chronological value of every meal portion consumed per seat; the distance-based allowance is applied on alighting. */
    private final Map<SeatKey, java.util.List<Integer>> mealValues = new LinkedHashMap<>();
    /** Actual rail/route distance travelled by the occupant of each seat (blocks), used for the full-meal allowance. */
    private final Map<SeatKey, Double> seatTravelDistance = new LinkedHashMap<>();
    /** How many times each seat was served food/drink on this trip (fair rotation). */
    private final Map<SeatKey, Integer> mealCount = new LinkedHashMap<>();
    /** Containers (bottles, bowls) owed back to the train's storage by the next arrival. */
    private final java.util.List<ItemStack> pendingContainers = new java.util.ArrayList<>();

    public Map<SeatKey, Integer> mealBonus() {
        return mealBonus;
    }

    public Map<SeatKey, java.util.List<Integer>> mealValues() {
        return mealValues;
    }

    public Map<SeatKey, Double> seatTravelDistance() {
        return seatTravelDistance;
    }

    public Map<SeatKey, Integer> mealCount() {
        return mealCount;
    }

    public java.util.List<ItemStack> pendingContainers() {
        return pendingContainers;
    }

    public java.util.List<SeatKey> shelfLayout() {
        return shelfLayout;
    }

    public Map<SeatKey, ItemStack> shelves() {
        return shelves;
    }

    public boolean isEmpty() {
        return seats.isEmpty();
    }

    public int size() {
        return seats.size();
    }

    public CompoundTag save(HolderLookup.Provider registries, UUID trainId) {
        CompoundTag tag = new CompoundTag();
        tag.put("Train", NbtUtils.createUUID(trainId));
        ListTag list = new ListTag();
        seats.forEach((key, stack) -> {
            if (stack.isEmpty()) {
                return;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            entry.put("Stack", stack.save(registries));
            list.add(entry);
        });
        tag.put("Seats", list);
        ListTag layoutTag = new ListTag();
        layout.forEach(key -> {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            layoutTag.add(entry);
        });
        tag.put("Layout", layoutTag);
        tag.put("ShelfLayout", SeatKeyList.save(shelfLayout));
        ListTag shelfTag = new ListTag();
        shelves.forEach((key, stack) -> {
            if (stack.isEmpty()) {
                return;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            entry.put("Stack", stack.save(registries));
            shelfTag.add(entry);
        });
        tag.put("Shelves", shelfTag);
        ListTag bonusTag = new ListTag();
        mealBonus.forEach((key, value) -> {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            entry.putInt("Value", value);
            bonusTag.add(entry);
        });
        tag.put("MealBonus", bonusTag);
        ListTag mealValuesTag = new ListTag();
        mealValues.forEach((key, values) -> {
            if (values == null || values.isEmpty()) {
                return;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            int[] rawValues = new int[values.size()];
            int valueIndex = 0;
            for (Integer value : values) {
                rawValues[valueIndex++] = value;
            }
            entry.putIntArray("Values", rawValues);
            mealValuesTag.add(entry);
        });
        tag.put("MealValues", mealValuesTag);
        ListTag seatDistanceTag = new ListTag();
        seatTravelDistance.forEach((key, distance) -> {
            if (distance == null || distance <= 0.0) {
                return;
            }
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            entry.putDouble("Distance", distance);
            seatDistanceTag.add(entry);
        });
        tag.put("SeatDistance", seatDistanceTag);
        ListTag mealCountTag = new ListTag();
        mealCount.forEach((key, value) -> {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Carriage", key.carriage());
            entry.putInt("Kind", key.kind());
            entry.putLong("Seat", key.local().asLong());
            entry.putInt("Value", value);
            mealCountTag.add(entry);
        });
        tag.put("MealCount", mealCountTag);
        ListTag containers = new ListTag();
        for (ItemStack stack : pendingContainers) {
            containers.add(stack.save(registries));
        }
        tag.put("PendingContainers", containers);
        return tag;
    }

    public static UUID trainId(CompoundTag tag) {
        return NbtUtils.loadUUID(tag.get("Train"));
    }

    public static TrainManifest load(CompoundTag tag, HolderLookup.Provider registries) {
        TrainManifest manifest = new TrainManifest();
        ListTag list = tag.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("Stack"));
            if (stack.isEmpty()) {
                continue;
            }
            manifest.seats.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                    entry.getInt("Kind")), stack);
        }
        ListTag layoutTag = tag.getList("Layout", Tag.TAG_COMPOUND);
        for (int i = 0; i < layoutTag.size(); i++) {
            CompoundTag entry = layoutTag.getCompound(i);
            manifest.layout.add(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat"))));
        }
        manifest.shelfLayout.addAll(SeatKeyList.load(tag.getList("ShelfLayout", Tag.TAG_COMPOUND)));
        ListTag shelfTag = tag.getList("Shelves", Tag.TAG_COMPOUND);
        for (int i = 0; i < shelfTag.size(); i++) {
            CompoundTag entry = shelfTag.getCompound(i);
            ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("Stack"));
            if (!stack.isEmpty()) {
                manifest.shelves.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                        entry.getInt("Kind")), stack);
            }
        }
        ListTag bonusTag = tag.getList("MealBonus", Tag.TAG_COMPOUND);
        for (int i = 0; i < bonusTag.size(); i++) {
            CompoundTag entry = bonusTag.getCompound(i);
            manifest.mealBonus.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                    entry.getInt("Kind")), entry.getInt("Value"));
        }
        ListTag mealValuesTag = tag.getList("MealValues", Tag.TAG_COMPOUND);
        for (int i = 0; i < mealValuesTag.size(); i++) {
            CompoundTag entry = mealValuesTag.getCompound(i);
            int[] raw = entry.getIntArray("Values");
            java.util.List<Integer> values = new java.util.ArrayList<>(raw.length);
            for (int value : raw) {
                values.add(value);
            }
            manifest.mealValues.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                    entry.getInt("Kind")), values);
        }
        // Legacy saves (0.3.5-beta and earlier) only stored the capped meal total; keep it as one portion.
        for (Map.Entry<SeatKey, Integer> entry : manifest.mealBonus.entrySet()) {
            if (!manifest.mealValues.containsKey(entry.getKey()) && entry.getValue() != null && entry.getValue() > 0) {
                java.util.List<Integer> legacy = new java.util.ArrayList<>();
                legacy.add(entry.getValue());
                manifest.mealValues.put(entry.getKey(), legacy);
            }
        }
        ListTag seatDistanceTag = tag.getList("SeatDistance", Tag.TAG_COMPOUND);
        for (int i = 0; i < seatDistanceTag.size(); i++) {
            CompoundTag entry = seatDistanceTag.getCompound(i);
            manifest.seatTravelDistance.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                    entry.getInt("Kind")), entry.getDouble("Distance"));
        }
        ListTag mealCountTag = tag.getList("MealCount", Tag.TAG_COMPOUND);
        for (int i = 0; i < mealCountTag.size(); i++) {
            CompoundTag entry = mealCountTag.getCompound(i);
            manifest.mealCount.put(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")),
                    entry.getInt("Kind")), entry.getInt("Value"));
        }
        ListTag containers = tag.getList("PendingContainers", Tag.TAG_COMPOUND);
        for (int i = 0; i < containers.size(); i++) {
            ItemStack stack = ItemStack.parseOptional(registries, containers.getCompound(i));
            if (!stack.isEmpty()) {
                manifest.pendingContainers.add(stack);
            }
        }
        return manifest;
    }

    /** Shared helper for layout lists of SeatKey. */
    private static final class SeatKeyList {
        static ListTag save(java.util.List<SeatKey> keys) {
            ListTag list = new ListTag();
            keys.forEach(key -> {
                CompoundTag entry = new CompoundTag();
                entry.putInt("Carriage", key.carriage());
                entry.putInt("Kind", key.kind());
                entry.putLong("Seat", key.local().asLong());
                list.add(entry);
            });
            return list;
        }

        static java.util.List<SeatKey> load(ListTag list) {
            java.util.List<SeatKey> keys = new java.util.ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                keys.add(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")), entry.getInt("Kind")));
            }
            return keys;
        }
    }
}
