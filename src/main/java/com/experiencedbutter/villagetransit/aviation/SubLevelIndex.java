package com.experiencedbutter.villagetransit.aviation;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-tick cache of the structures a level holds.
 *
 * <p>Several aviation subsystems (docking, seat reconciliation, split detection, clearance sampling,
 * rider detection) all need the same list within one tick. This caches the enumeration per level for the
 * current game tick and also exposes an id index, so no caller has to re-enumerate or scan linearly.</p>
 */
public final class SubLevelIndex {

    private record Snapshot(long tick, List<Object> all, Map<UUID, Object> byId) {
    }

    private static final Map<ResourceKey<Level>, Snapshot> CACHE = new ConcurrentHashMap<>();

    private SubLevelIndex() {
    }

    private static Snapshot snapshot(ServerLevel level) {
        if (level == null) {
            return new Snapshot(0L, List.of(), Map.of());
        }
        long tick = level.getGameTime();
        ResourceKey<Level> dimension = level.dimension();
        Snapshot cached = CACHE.get(dimension);
        if (cached != null && cached.tick() == tick) {
            return cached;
        }
        return CACHE.compute(dimension, (ignored, current) -> {
            if (current != null && current.tick() == tick) {
                return current;
            }
            List<Object> all = SableBridge.allSubLevels(level);
            Map<UUID, Object> byId = new HashMap<>(Math.max(4, all.size() * 2));
            for (Object sub : all) {
                SableBridge.uniqueId(sub).ifPresent(id -> byId.put(id, sub));
            }
            return new Snapshot(tick, List.copyOf(all), Map.copyOf(byId));
        });
    }

    public static List<Object> all(ServerLevel level) {
        return snapshot(level).all();
    }

    public static Object find(ServerLevel level, UUID structureId) {
        if (structureId == null) {
            return null;
        }
        return snapshot(level).byId().get(structureId);
    }

    public static Map<UUID, Object> byId(ServerLevel level) {
        return snapshot(level).byId();
    }

    /** Drops cached entries for a level that no longer exists (server stopping or tests). */
    public static void clear() {
        CACHE.clear();
    }
}
