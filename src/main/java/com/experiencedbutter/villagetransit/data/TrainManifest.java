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
            java.util.List<SeatKey> keys = new java.util.ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                keys.add(new SeatKey(entry.getInt("Carriage"), BlockPos.of(entry.getLong("Seat")), entry.getInt("Kind")));
            }
            return keys;
        }
    }
}
