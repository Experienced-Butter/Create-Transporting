package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 18-slot (2-row) receiving box container menu, laid out like Create's postbox/mailbox menu. */
public class ReceivingBoxMenu extends AbstractContainerMenu {

    public static final int SLOTS = ReceivingBoxBlockEntity.SLOT_COUNT;
    /** Slot layout shared with the screen (left sidebar 60px, main area starts at x=68). */
    public static final int STORAGE_X = 68;
    public static final int STORAGE_Y = 96;
    public static final int INVENTORY_X = 68;
    public static final int INVENTORY_Y = 144;
    public static final int HOTBAR_Y = 198;
    private final BlockPos pos;

    public ReceivingBoxMenu(int containerId, Inventory inventory, BlockPos pos, Container container) {
        super(ModMenus.RECEIVING_BOX.get(), containerId);
        this.pos = pos;
        // Same 2x9 layout as Create's PackagePortMenu / mailbox.
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(container, col + row * 9, STORAGE_X + col * 18, STORAGE_Y + row * 18) {
                    @Override
                    public void onTake(Player player, ItemStack stack) {
                        super.onTake(player, stack);
                        ReceivingBoxBlockEntity.stampCarrierOnPlayerTake(player.level(), pos, stack, player);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, HOTBAR_Y));
        }
    }

    /** Server-side constructor used when the block opens the menu. */
    public ReceivingBoxMenu(int containerId, Inventory inventory, BlockPos pos) {
        this(containerId, inventory, pos,
                inventory.player.level().getBlockEntity(pos) instanceof ReceivingBoxBlockEntity be
                        ? be : new SimpleContainer(SLOTS));
    }

    /** Network factory used on the client. */
    public static ReceivingBoxMenu create(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        return new ReceivingBoxMenu(containerId, inventory, pos, new SimpleContainer(SLOTS));
    }

    public BlockPos pos() {
        return pos;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                && player.level().getBlockState(pos).getBlock() instanceof ReceivingBoxBlock;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < SLOTS) {
            ReceivingBoxBlockEntity.stampCarrierOnPlayerTake(player.level(), pos, stack, player);
            if (!moveItemStackTo(stack, SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, SLOTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }
}
