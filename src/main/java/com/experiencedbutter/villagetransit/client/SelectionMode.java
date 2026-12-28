package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.village.PlatformLampBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * In-world block picking mode used by the platform lamp: the player clicks a slot, the screen
 * closes, and the next block they right click becomes the link target (same idea as choosing a
 * package port target in Create).
 */
public final class SelectionMode {

    private static BlockPos lampPos;
    private static int slot = -1;

    private SelectionMode() {
    }

    public static void start(BlockPos pos, int slotIndex) {
        if (pos == null || slotIndex < 0) {
            clear();
            return;
        }
        lampPos = pos.immutable();
        slot = slotIndex;
    }

    /** The lamp screen closes when picking starts. A subsequent screen ends that interaction. */
    static boolean validate(Minecraft minecraft) {
        if (!isActive()) {
            return false;
        }
        if (minecraft.screen != null || minecraft.level == null || !minecraft.level.hasChunkAt(lampPos)
                || !(minecraft.level.getBlockState(lampPos).getBlock() instanceof PlatformLampBlock)) {
            clear();
            return false;
        }
        return true;
    }

    public static boolean isActive() {
        return lampPos != null && slot >= 0;
    }

    public static BlockPos lampPos() {
        return lampPos;
    }

    public static int slot() {
        return slot;
    }

    public static void clear() {
        lampPos = null;
        slot = -1;
    }
}
