package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.aviation.SubLevelIndex;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.items.IItemHandler;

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

    /** Returns true on complete storage; on partial failure the caller owns only the remaining count. */
    public static boolean offer(ServerLevel level, UUID structureId, ItemStack container) {
        if (container == null || container.isEmpty()) {
            return true;
        }
        if (level == null || structureId == null) {
            return false;
        }
        try {
            Object sub = SubLevelIndex.find(level, structureId);
            if (sub == null) {
                return false;
            }
            resolve();
            Object plot = getPlot.invoke(sub);
            Collection<?> holders = (Collection<?>) getLoadedChunks.invoke(plot);
            for (Object holder : holders) {
                Object chunkObject = getChunk.invoke(holder);
                if (!(chunkObject instanceof LevelChunk chunk)) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be.getClass().getName().endsWith("ItemVaultBlockEntity") && isVaultController(be)) {
                        if (insertIntoVault(be, container)) {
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
                        if (insertIntoContainer(other, container)) {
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
            return inventory instanceof IItemHandler handler && insertIntoHandler(handler, stack, true);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Offer copies, not the owner's stack. Only an actual partial insertion reduces the caller's remainder. */
    static boolean insertIntoHandler(IItemHandler handler, ItemStack stack, boolean validate) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        try {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (validate && !handler.isItemValid(slot, stack.copy())) {
                    continue;
                }
                ItemStack preview = handler.insertItem(slot, stack.copy(), true);
                if (preview == null || !preview.isEmpty()) {
                    continue;
                }
                int accepted = insertReal(handler, slot, stack);
                if (accepted == stack.getCount()) {
                    return true;
                }
                stack.shrink(accepted);
            }
        } catch (RuntimeException ignored) {
            // Invalid slots or failed simulations have not been committed.
        }
        return false;
    }

    /** On a broken return value or a post-write exception, reconcile against the visible slot delta. */
    static int insertReal(IItemHandler handler, int slot, ItemStack offered) {
        int before = matchingCount(handler.getStackInSlot(slot), offered);
        try {
            ItemStack rest = handler.insertItem(slot, offered.copy(), false);
            if (rest != null && rest.isEmpty()) {
                return offered.getCount();
            }
            if (rest != null && ItemStack.isSameItemSameComponents(rest, offered)
                    && rest.getCount() <= offered.getCount()) {
                return offered.getCount() - rest.getCount();
            }
        } catch (RuntimeException ignored) {
            // A handler can throw after storing the input, including from onContentsChanged.
        }
        int after = matchingCount(handler.getStackInSlot(slot), offered);
        return Math.clamp(after - before, 0, offered.getCount());
    }

    private static int matchingCount(ItemStack actual, ItemStack expected) {
        return actual != null && !actual.isEmpty() && ItemStack.isSameItemSameComponents(actual, expected)
                ? actual.getCount() : 0;
    }

    private static boolean insertIntoContainer(net.minecraft.world.Container container, ItemStack stack) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, stack.copy())) {
                int amount = Math.min(stack.getCount(), Math.min(stack.getMaxStackSize(), container.getMaxStackSize()));
                if (amount <= 0) {
                    continue;
                }
                try {
                    container.setItem(slot, stack.copyWithCount(amount));
                } catch (RuntimeException ignored) {
                    // A setter may throw after writing; check the slot before trying the next destination.
                }
                int stored = Math.min(amount, matchingCount(container.getItem(slot), stack));
                if (stored == 0) {
                    continue;
                }
                boolean complete = stored == stack.getCount();
                if (!complete) {
                    stack.shrink(stored);
                }
                try {
                    container.setChanged();
                } catch (RuntimeException ignored) {
                    // The slot already owns the verified items, even if notification failed.
                }
                if (complete) {
                    return true;
                }
            }
        }
        return false;
    }
}
