package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.aviation.SubLevelIndex;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;

/**
 * Hands a returned food container (glass bottle, bowl, bucket...) back to the containers of the physical
 * structure the shelf stands on: Create item vaults first, then any other non-food container. Food shelves,
 * food dispensers and other food-only storages are never used: returned empty containers are not food.
 * Uses Sable's safe enumeration (loaded plot chunks only); never scans plot blocks or chunks by coordinate.
 */
public final class ContainerReturn {

    private static Method getPlot;
    private static Method getLoadedChunks;
    private static Method getChunk;
    private static Method isController;

    private ContainerReturn() {
    }

    /** @return true when the container was stored on the structure; false means the caller should drop it. */
    public static boolean offer(ServerLevel level, UUID structureId, ItemStack container) {
        if (container == null || container.isEmpty()) {
            return true;
        }
        if (structureId == null) {
            return false;
        }
        Object sub = SubLevelIndex.find(level, structureId);
        if (sub == null) {
            return false;
        }
        try {
            resolve();
            Object plot = getPlot.invoke(sub);
            Collection<?> holders = (Collection<?>) getLoadedChunks.invoke(plot);
            ItemStack remaining = container.copy();
            for (Object holder : holders) {
                Object chunkObject = getChunk.invoke(holder);
                if (!(chunkObject instanceof LevelChunk chunk)) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be.getClass().getName().endsWith("ItemVaultBlockEntity") && isVaultController(be)) {
                        if (insertIntoVault(be, remaining)) {
                            return true;
                        }
                    }
                }
            }
            for (Object holder : holders) {
                Object chunkObject = getChunk.invoke(holder);
                if (!(chunkObject instanceof LevelChunk chunk)) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof FoodShelfBlockEntity
                            || be instanceof FoodDispenserBlockEntity) {
                        continue; // food-only storages: never accept returned containers
                    }
                    if (be instanceof net.minecraft.world.Container other) {
                        if (insertIntoContainer(other, remaining)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } catch (Throwable failure) {
            return false;
        }
    }

    /** All block entities in the loaded plot chunks of a Sable structure (safe enumeration, no block scans). */
    public static java.util.List<BlockEntity> structureBlockEntities(ServerLevel level, UUID structureId) {
        java.util.List<BlockEntity> result = new java.util.ArrayList<>();
        if (structureId == null) {
            return result;
        }
        Object sub = SubLevelIndex.find(level, structureId);
        if (sub == null) {
            return result;
        }
        try {
            resolve();
            Object plot = getPlot.invoke(sub);
            Collection<?> holders = (Collection<?>) getLoadedChunks.invoke(plot);
            for (Object holder : holders) {
                Object chunkObject = getChunk.invoke(holder);
                if (chunkObject instanceof LevelChunk chunk) {
                    result.addAll(chunk.getBlockEntities().values());
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static void resolve() throws Exception {
        if (getPlot != null) {
            return;
        }
        getPlot = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel").getMethod("getPlot");
        Class<?> plotClass = getPlot.getReturnType();
        getLoadedChunks = plotClass.getMethod("getLoadedChunks");
        Class<?> holderClass = Class.forName("dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder");
        getChunk = holderClass.getMethod("getChunk");
    }

    private static boolean isVaultController(BlockEntity be) {
        try {
            if (isController == null) {
                isController = be.getClass().getMethod("isController");
            }
            Object result = isController.invoke(be);
            return Boolean.TRUE.equals(result);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean insertIntoVault(BlockEntity be, ItemStack stack) {
        try {
            var field = be.getClass().getDeclaredField("inventory");
            field.setAccessible(true);
            Object inventory = field.get(be);
            if (!(inventory instanceof net.neoforged.neoforge.items.IItemHandler handler)) {
                return false;
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (!handler.isItemValid(slot, stack)) {
                    continue;
                }
                // insertItem(slot, ..., simulate) accepts both an empty slot and an existing partial stack of
                // the same item, so returned containers merge instead of occupying one slot per bottle/bowl.
                if (handler.insertItem(slot, stack, true).isEmpty()) {
                    handler.insertItem(slot, stack.copy(), false);
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean insertIntoContainer(net.minecraft.world.Container container, ItemStack stack) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, stack)) {
                container.setItem(slot, stack.copyWithCount(1));
                container.setChanged();
                return true;
            }
        }
        return false;
    }
}