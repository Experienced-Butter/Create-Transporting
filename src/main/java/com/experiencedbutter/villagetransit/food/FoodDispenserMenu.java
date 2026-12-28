package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 18-slot (2-row) container menu of the food dispenser, laid out like Create's postbox menu. */
public class FoodDispenserMenu extends AbstractContainerMenu {

    public static final int SLOTS = FoodDispenserBlockEntity.SLOTS;
    private static final int TARGET_DATA_SIZE = 4;

    private final BlockPos pos;
    private final ContainerData targetData;

    public FoodDispenserMenu(int containerId, Inventory inventory, BlockPos pos, Container container,
                             FoodDispenserBlockEntity serverBe) {
        super(ModMenus.FOOD_DISPENSER.get(), containerId);
        this.pos = pos;
        // Create's PackagePortMenu: container 2x9 at (27, 9); player inventory via addPlayerSlots(38, 108).
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(container, col + row * 9, 27 + col * 18, 9 + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return isAcceptedFood(stack);
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 38 + col * 18, 108 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 38 + col * 18, 166));
        }
        final int[] clientValues = new int[TARGET_DATA_SIZE];
        this.targetData = new ContainerData() {
            @Override
            public int get(int index) {
                if (serverBe != null) {
                    return switch (index) {
                        case 0 -> serverBe.targetType();
                        case 1 -> serverBe.targetPos().getX();
                        case 2 -> serverBe.targetPos().getY();
                        case 3 -> serverBe.targetPos().getZ();
                        default -> 0;
                    };
                }
                return index >= 0 && index < clientValues.length ? clientValues[index] : 0;
            }

            @Override
            public void set(int index, int value) {
                if (index >= 0 && index < clientValues.length) {
                    clientValues[index] = value;
                }
            }

            @Override
            public int getCount() {
                return TARGET_DATA_SIZE;
            }
        };
        addDataSlots(targetData);
    }

    /** Server-side constructor (used when the block opens the menu). */
    public FoodDispenserMenu(int containerId, Inventory inventory, BlockPos pos) {
        this(containerId, inventory, pos, findServerBlockEntity(inventory, pos));
    }

    private FoodDispenserMenu(int containerId, Inventory inventory, BlockPos pos,
                              FoodDispenserBlockEntity serverBe) {
        this(containerId, inventory, pos, serverBe != null ? serverBe : new SimpleContainer(SLOTS), serverBe);
    }

    /** Network factory used on the client. */
    public static FoodDispenserMenu create(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        return new FoodDispenserMenu(containerId, inventory, pos, new SimpleContainer(SLOTS), null);
    }

    public BlockPos pos() {
        return pos;
    }

    public int targetType() {
        return targetData.get(0);
    }

    public BlockPos targetPos() {
        return new BlockPos(targetData.get(1), targetData.get(2), targetData.get(3));
    }

    /** Read-only address field text: bound target type + coordinates (or "Not bound"). */
    public String targetLabel() {
        int type = targetType();
        if (type == FoodDispenserBlockEntity.TARGET_NONE) {
            return Component.translatable("gui.create_village_transit.dispenser_target_none").getString();
        }
        BlockPos target = targetPos();
        if (type == FoodDispenserBlockEntity.TARGET_STATION) {
            return Component.translatable("gui.create_village_transit.dispenser_target_station",
                    target.getX(), target.getY(), target.getZ()).getString();
        }
        if (type == FoodDispenserBlockEntity.TARGET_CONNECTOR) {
            return Component.translatable("gui.create_village_transit.dispenser_target_connector",
                    target.getX(), target.getY(), target.getZ()).getString();
        }
        return Component.translatable("gui.create_village_transit.dispenser_target_none").getString();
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
            if (!isAcceptedFood(stack) || !moveItemStackTo(stack, 0, SLOTS, false)) {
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

    private static FoodDispenserBlockEntity findServerBlockEntity(Inventory inventory, BlockPos pos) {
        return inventory.player.level().getBlockEntity(pos) instanceof FoodDispenserBlockEntity be ? be : null;
    }

    private static boolean isAcceptedFood(ItemStack stack) {
        return FoodRegistry.isSupportedFood(stack) && !Packaging.isPackaged(stack);
    }
}
