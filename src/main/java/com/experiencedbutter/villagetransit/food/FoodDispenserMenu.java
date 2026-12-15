package com.experiencedbutter.villagetransit.food;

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

/** 18-slot (2-row) container menu of the food dispenser (server uses the block entity, client a mirrored simple container). */
public class FoodDispenserMenu extends AbstractContainerMenu {

    public static final int SLOTS = FoodDispenserBlockEntity.SLOTS;

    private final BlockPos pos;

    public FoodDispenserMenu(int containerId, Inventory inventory, BlockPos pos, Container container) {
        super(ModMenus.FOOD_DISPENSER.get(), containerId);
        this.pos = pos;
        for (int i = 0; i < SLOTS; i++) {
            int row = i / 9;
            int col = i % 9;
            addSlot(new Slot(container, i, 8 + col * 18 + 36, 20 + row * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return FoodRegistry.isSupportedFood(stack) && !Packaging.isPackaged(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18 + 36, 102 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18 + 36, 160));
        }
    }

    /** Server-side constructor (used when the block opens the menu). */
    public FoodDispenserMenu(int containerId, Inventory inventory, BlockPos pos) {
        this(containerId, inventory, pos,
                inventory.player.level().getBlockEntity(pos) instanceof FoodDispenserBlockEntity be
                        ? be : new SimpleContainer(SLOTS));
    }

    /** Network factory used on the client. */
    public static FoodDispenserMenu create(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        return new FoodDispenserMenu(containerId, inventory, pos, new SimpleContainer(SLOTS));
    }

    public BlockPos pos() {
        return pos;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                && player.level().getBlockState(pos).getBlock() instanceof FoodDispenserBlock;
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
            if (!moveItemStackTo(stack, SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!FoodRegistry.isSupportedFood(stack) || Packaging.isPackaged(stack)
                    || !moveItemStackTo(stack, 0, SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }
}