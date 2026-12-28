package com.experiencedbutter.villagetransit.data;

import com.experiencedbutter.villagetransit.config.VTConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * World-wide state of the mod: village stations, platform lamps, train manifests, route fatigue
 * and wallets.
 *
 * <p>This is the reason stations and trains keep working while unloaded: block entities are only
 * facades, all long-lived data lives here and is saved with the overworld.</p>
 */
public final class VillageTransitData extends SavedData {

    private static final String DATA_NAME = "create_village_transit";
    private static final int DATA_VERSION = 2; // v0.3: meal bonus / pending containers / food shelf layout (all additive)

    public static final SavedData.Factory<VillageTransitData> FACTORY =
            new SavedData.Factory<>(VillageTransitData::new, VillageTransitData::load);

    private final Map<GlobalPos, StationRecord> stations = new LinkedHashMap<>();
    private final Map<GlobalPos, LampRecord> lamps = new LinkedHashMap<>();
    private final Map<UUID, TrainManifest> manifests = new LinkedHashMap<>();
    private final Map<UUID, Long> wallets = new LinkedHashMap<>();
    /** Structures whose boarding/alighting is paused (passenger-mode tool); persisted so a restart keeps it. */
    private final java.util.Set<UUID> pausedStructures = new java.util.LinkedHashSet<>();
    /** Key: sorted pair of dimension@position strings. Fatigue and tick share one lookup. */
    private final Map<String, RouteState> routeFatigue = new LinkedHashMap<>();

    private static final class RouteState {
        private double fatigue;
        private long tick;

        private RouteState(double fatigue, long tick) {
            this.fatigue = fatigue;
            this.tick = tick;
        }

        private double decayed(long now, VTConfig.Snapshot cfg) {
            // Only pruning clamps negative elapsed time; settlement uses the signed delta.
            return fatigue * Math.pow(0.5, (now - tick) / (cfg.routeFatigueHalfLifeSeconds * 20.0));
        }
    }

    public static VillageTransitData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    // ------------------------------------------------------------------ stations

    public StationRecord get(GlobalPos key) {
        return stations.get(key);
    }

    public StationRecord getOrCreate(ResourceKey<Level> dimension, BlockPos pos) {
        BlockPos immutablePos = pos.immutable();
        GlobalPos key = GlobalPos.of(dimension, immutablePos);
        StationRecord existing = stations.get(key);
        if (existing != null) {
            return existing;
        }
        StationRecord record = new StationRecord(immutablePos);
        stations.put(key, record);
        setDirty();
        return record;
    }

    public void remove(GlobalPos key) {
        if (stations.remove(key) != null) {
            setDirty();
        }
    }

    public Collection<Map.Entry<GlobalPos, StationRecord>> entries() {
        return stations.entrySet();
    }

    public int size() {
        return stations.size();
    }

    // ------------------------------------------------------------------ lamps

    public LampRecord getLamp(GlobalPos key) {
        return lamps.get(key);
    }

    public LampRecord getOrCreateLamp(ResourceKey<Level> dimension, BlockPos pos) {
        BlockPos immutablePos = pos.immutable();
        GlobalPos key = GlobalPos.of(dimension, immutablePos);
        LampRecord existing = lamps.get(key);
        if (existing != null) {
            return existing;
        }
        LampRecord record = new LampRecord(immutablePos);
        lamps.put(key, record);
        setDirty();
        return record;
    }

    public void removeLamp(GlobalPos key) {
        if (lamps.remove(key) != null) {
            setDirty();
        }
    }

    public Collection<Map.Entry<GlobalPos, LampRecord>> lampEntries() {
        return lamps.entrySet();
    }

    public LampRecord findLampForStation(UUID stationId) {
        for (LampRecord lamp : lamps.values()) {
            if (stationId.equals(lamp.trainStationId)) {
                return lamp;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ trains

    public TrainManifest manifest(UUID trainId) {
        TrainManifest manifest = manifests.get(trainId);
        if (manifest == null) {
            manifest = new TrainManifest();
            manifests.put(trainId, manifest);
        }
        return manifest;
    }

    public TrainManifest peekManifest(UUID trainId) {
        return manifests.get(trainId);
    }

    public void removeManifest(UUID trainId) {
        if (manifests.remove(trainId) != null) {
            setDirty();
        }
    }

    public Collection<Map.Entry<UUID, TrainManifest>> manifests() {
        return manifests.entrySet();
    }

    // ------------------------------------------------------------------ wallets

    public long balance(UUID player) {
        return wallets.getOrDefault(player, 0L);
    }

    public void setBalance(UUID player, long value) {
        wallets.put(player, value);
        setDirty();
    }

    /** Adds money or debt; saturate at the configured ceiling or the signed debt floor. */
    public long addBalance(UUID player, long delta) {
        long next = adjustedBalance(balance(player), delta, VTConfig.get().maxBalance);
        wallets.put(player, next);
        setDirty();
        return next;
    }

    static long adjustedBalance(long balance, long delta, long max) {
        if (delta > 0 && balance > Long.MAX_VALUE - delta) return max;
        if (delta < 0 && balance < Long.MIN_VALUE - delta) return Long.MIN_VALUE;
        return Math.min(max, balance + delta);
    }

    // ------------------------------------------------------------------ route fatigue

    private static String routeKey(GlobalPos a, GlobalPos b) {
        String ka = a.dimension().location() + "@" + a.pos().asLong();
        String kb = b.dimension().location() + "@" + b.pos().asLong();
        return ka.compareTo(kb) <= 0 ? ka + "|" + kb : kb + "|" + ka;
    }

    public double currentRouteFactor(GlobalPos a, GlobalPos b, long now, VTConfig.Snapshot cfg) {
        if (!cfg.routeFatigueEnabled || a.equals(b)) {
            return 1.0;
        }
        RouteState state = routeFatigue.get(routeKey(a, b));
        if (state == null) {
            return 1.0;
        }
        return com.experiencedbutter.villagetransit.economy.Rewards.routeFactor(state.decayed(now, cfg), cfg);
    }

    public void registerRouteArrival(GlobalPos a, GlobalPos b, long now, VTConfig.Snapshot cfg) {
        if (!cfg.routeFatigueEnabled || a.equals(b)) {
            return;
        }
        String key = routeKey(a, b);
        RouteState state = routeFatigue.get(key);
        if (state == null) {
            routeFatigue.put(key, new RouteState(1.0, now));
        } else {
            state.fatigue = state.decayed(now, cfg) + 1.0;
            state.tick = now;
        }
        setDirty();
    }

    /**
     * Drops route-fatigue entries that have decayed below a negligible level, so a long-running server with many
     * distinct routes does not keep them forever.
     */
    public void pruneRouteFatigue(long now, VTConfig.Snapshot cfg) {
        if (routeFatigue.isEmpty()) {
            return;
        }
        double halfLifeTicks = Math.max(1.0, cfg.routeFatigueHalfLifeSeconds * 20.0);
        java.util.Iterator<RouteState> it = routeFatigue.values().iterator();
        while (it.hasNext()) {
            RouteState state = it.next();
            double decayed = state.fatigue * Math.pow(0.5, Math.max(0L, now - state.tick) / halfLifeTicks);
            if (decayed < 0.01) {
                it.remove();
            }
        }
    }

    public java.util.Set<UUID> pausedStructures() {
        return pausedStructures;
    }

    // ------------------------------------------------------------------ persistence

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("DataVersion", DATA_VERSION);

        ListTag stationList = new ListTag();
        stations.forEach((key, record) -> {
            CompoundTag entry = record.save(registries);
            entry.putString("Dimension", key.dimension().location().toString());
            stationList.add(entry);
        });
        tag.put("Stations", stationList);

        ListTag lampList = new ListTag();
        lamps.forEach((key, record) -> {
            CompoundTag entry = record.save();
            entry.putString("Dimension", key.dimension().location().toString());
            lampList.add(entry);
        });
        tag.put("Lamps", lampList);
        ListTag nameList = new ListTag();
        com.experiencedbutter.villagetransit.data.WalletNames.snapshot().forEach((name, id) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", name);
            entry.putString("Id", id.toString());
            nameList.add(entry);
        });
        tag.put("WalletNames", nameList);

        ListTag manifestList = new ListTag();
        manifests.forEach((trainId, manifest) -> {
            if (!manifest.isEmpty()) {
                manifestList.add(manifest.save(registries, trainId));
            }
        });
        tag.put("Manifests", manifestList);

        ListTag walletList = new ListTag();
        wallets.forEach((player, amount) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Player", NbtUtils.createUUID(player));
            entry.putLong("Balance", amount);
            walletList.add(entry);
        });
        tag.put("Wallets", walletList);

        ListTag fatigueList = new ListTag();
        routeFatigue.forEach((key, state) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("Pair", key);
            entry.putDouble("Fatigue", state.fatigue);
            entry.putLong("Tick", state.tick);
            fatigueList.add(entry);
        });
        tag.put("RouteFatigue", fatigueList);

        ListTag pausedList = new ListTag();
        pausedStructures.forEach(id -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Id", NbtUtils.createUUID(id));
            pausedList.add(entry);
        });
        tag.put("PausedStructures", pausedList);

        return tag;
    }

    public static VillageTransitData load(CompoundTag tag, HolderLookup.Provider registries) {
        VillageTransitData data = new VillageTransitData();

        ListTag stationList = tag.getList("Stations", Tag.TAG_COMPOUND);
        for (int i = 0; i < stationList.size(); i++) {
            CompoundTag entry = stationList.getCompound(i);
            ResourceKey<Level> dimension = dimension(entry.getString("Dimension"));
            if (dimension == null) {
                continue;
            }
            StationRecord record = StationRecord.load(entry, registries);
            data.stations.put(GlobalPos.of(dimension, record.pos), record);
        }

        ListTag lampList = tag.getList("Lamps", Tag.TAG_COMPOUND);
        for (int i = 0; i < lampList.size(); i++) {
            CompoundTag entry = lampList.getCompound(i);
            ResourceKey<Level> dimension = dimension(entry.getString("Dimension"));
            if (dimension == null) {
                continue;
            }
            LampRecord record = LampRecord.load(entry);
            data.lamps.put(GlobalPos.of(dimension, record.pos), record);
        }

        ListTag nameList = tag.getList("WalletNames", Tag.TAG_COMPOUND);
        java.util.Map<String, java.util.UUID> stored = new java.util.HashMap<>();
        for (int i = 0; i < nameList.size(); i++) {
            CompoundTag entry = nameList.getCompound(i);
            try {
                stored.put(entry.getString("Name"), java.util.UUID.fromString(entry.getString("Id")));
            } catch (IllegalArgumentException ignored) {
                // ignore malformed entries from hand-edited data
            }
        }
        com.experiencedbutter.villagetransit.data.WalletNames.restore(stored);

        ListTag manifestList = tag.getList("Manifests", Tag.TAG_COMPOUND);
        for (int i = 0; i < manifestList.size(); i++) {
            CompoundTag entry = manifestList.getCompound(i);
            UUID trainId = TrainManifest.trainId(entry);
            if (trainId != null) {
                data.manifests.put(trainId, TrainManifest.load(entry, registries));
            }
        }

        ListTag walletList = tag.getList("Wallets", Tag.TAG_COMPOUND);
        for (int i = 0; i < walletList.size(); i++) {
            CompoundTag entry = walletList.getCompound(i);
            data.wallets.put(NbtUtils.loadUUID(entry.get("Player")), entry.getLong("Balance"));
        }

        ListTag fatigueList = tag.getList("RouteFatigue", Tag.TAG_COMPOUND);
        for (int i = 0; i < fatigueList.size(); i++) {
            CompoundTag entry = fatigueList.getCompound(i);
            data.routeFatigue.put(entry.getString("Pair"), new RouteState(entry.getDouble("Fatigue"), entry.getLong("Tick")));
        }

        ListTag pausedList = tag.getList("PausedStructures", Tag.TAG_COMPOUND);
        for (int i = 0; i < pausedList.size(); i++) {
            try {
                data.pausedStructures.add(NbtUtils.loadUUID(pausedList.getCompound(i).get("Id")));
            } catch (RuntimeException ignored) {
                // malformed entry from hand-edited data
            }
        }

        return data;
    }

    private static ResourceKey<Level> dimension(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : ResourceKey.create(Registries.DIMENSION, location);
    }
}
