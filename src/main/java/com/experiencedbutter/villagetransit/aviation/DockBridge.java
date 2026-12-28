package com.experiencedbutter.villagetransit.aviation;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;
import java.util.UUID;

/**
 * Reflection-only access to Create: Simulated docking connectors.
 *
 * <p>Verified against Create: Simulated 1.3.2 by {@code javap}:
 * {@code DockingConnectorBlockEntity} exposes {@code state} (UNPOWERED/EXTENDED/LOCKING/LOCKED),
 * {@code otherConnectorPosition} and {@code otherConnectorSubLevelId}.</p>
 */
public final class DockBridge {

    private DockBridge() {
    }

    public static boolean isConnector(BlockEntity be) {
        if (be == null) return false;
        // Also accept subclasses whose own name does not mention their connector base.
        for (Class<?> type = be.getClass(); type != null && type != BlockEntity.class;
             type = type.getSuperclass()) {
            String name = type.getName();
            String simple = name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('$')) + 1);
            if (simple.equals("DockingConnectorBlockEntity") || simple.equals("PairedDockingConnectorBlockEntity")
                    || simple.equals("DockingConnector") || simple.equals("PairedDockingConnector")) return true;
        }
        return false;
    }

    public static String beClassName(BlockEntity be) {
        return be == null ? "none" : be.getClass().getName();
    }

    /** True when the connector is locked onto its partner. */
    public static boolean isLocked(BlockEntity be) {
        return "LOCKED".equals(stateName(be));
    }

    public static String stateName(BlockEntity be) {
        if (!isConnector(be)) {
            return "none";
        }
        try {
            Object state = be.getClass().getMethod("getState").invoke(be);
            return state == null ? "none" : state.toString();
        } catch (Throwable ignored) {
            // Older builds may only expose the field.
        }
        for (Class<?> type = be.getClass(); type != null && type != BlockEntity.class;
             type = type.getSuperclass()) {
            try {
                var field = type.getDeclaredField("state");
                if (!field.trySetAccessible()) return "unknown";
                Object state = field.get(be);
                return state == null ? "none" : state.toString();
            } catch (NoSuchFieldException ignored) {
                // Older connectors may inherit the field.
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return "unknown";
            }
        }
        return "unknown";
    }

    /** The sub-level the partner connector belongs to, if any. */
    public static Optional<UUID> dockedSubLevel(BlockEntity be) {
        if (!isConnector(be)) {
            return Optional.empty();
        }
        try {
            java.lang.reflect.Field field = be.getClass().getField("otherConnectorSubLevelId");
            Object value = field.get(be);
            return value instanceof UUID uuid ? Optional.of(uuid) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    public static Optional<BlockPos> partnerPos(BlockEntity be) {
        if (!isConnector(be)) {
            return Optional.empty();
        }
        try {
            java.lang.reflect.Field field = be.getClass().getField("otherConnectorPosition");
            Object value = field.get(be);
            return value instanceof BlockPos pos ? Optional.of(pos) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    /** Convenience for command diagnostics. */
    public static String describe(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!isConnector(be)) {
            return "connector=none be=" + beClassName(be);
        }
        return "connector state=" + stateName(be)
                + " subLevel=" + dockedSubLevel(be).map(u -> u.toString().substring(0, 8)).orElse("-")
                + " partner=" + partnerPos(be).map(BlockPos::toShortString).orElse("-");
    }

    /** Kept so callers can log raw NBT if a field disappears in a future version. */
    public static String debugNbt(BlockEntity be) {
        if (!isConnector(be) || be == null) {
            return "{}";
        }
        try {
            CompoundTag tag = be.saveWithoutMetadata(be.getLevel().registryAccess());
            return tag.toString();
        } catch (RuntimeException | LinkageError ignored) {
            return "{}";
        }
    }
}
