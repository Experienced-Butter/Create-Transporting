package com.experiencedbutter.villagetransit.village;

import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.experiencedbutter.villagetransit.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class VillageStationMenu extends AbstractContainerMenu {

    private static final double MAX_INTERACTION_DISTANCE_SQR = 64.0 * 64.0;
    private final BlockPos pos;

    public VillageStationMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(ModMenus.VILLAGE_STATION.get(), containerId);
        this.pos = pos;
    }

    public static VillageStationMenu create(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        return new VillageStationMenu(containerId, inventory, buffer.readBlockPos());
    }

    public BlockPos pos() {
        return pos;
    }

    @Override
    public boolean stillValid(Player player) {
        // Distance first: reading the block state of a far away position would load its chunk.
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                > MAX_INTERACTION_DISTANCE_SQR) {
            return false;
        }
        return player.level().getBlockState(pos).is(ModBlocks.VILLAGE_STATION.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
