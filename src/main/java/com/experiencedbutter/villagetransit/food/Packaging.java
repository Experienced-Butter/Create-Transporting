package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * "Packaged" food: the original food stack marked with the {@code cvtransit:packaged} component, forced to a
 * stack size of one and renamed "Packaged <food>". Restore the original component values when unsealing.
 */
public final class Packaging {

    private static final String ORIGINAL = "cvtransit:unsealed_components";

    private Packaging() {
    }

    public static boolean isPackaged(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(ModDataComponents.PACKAGED.get());
    }

    public static ItemStack pack(ItemStack food) {
        if (food == null || food.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = food.copyWithCount(1);
        if (isPackaged(food)) {
            return copy;
        }
        // The translatable label retains the original Component (including styling) as its argument.
        if (food.has(DataComponents.CUSTOM_NAME) || food.getMaxStackSize() != new ItemStack(food.getItem()).getMaxStackSize()) {
            CustomData data = food.get(DataComponents.CUSTOM_DATA);
            CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
            CompoundTag original = new CompoundTag();
            original.putBoolean("named", food.has(DataComponents.CUSTOM_NAME));
            original.putInt("max", food.getMaxStackSize());
            original.putBoolean("hadData", data != null);
            if (tag.contains(ORIGINAL)) {
                original.put("previous", tag.get(ORIGINAL));
            }
            tag.put(ORIGINAL, original);
            copy.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        copy.set(ModDataComponents.PACKAGED.get(), Unit.INSTANCE);
        copy.set(DataComponents.MAX_STACK_SIZE, 1);
        copy.set(DataComponents.CUSTOM_NAME, packagedName(food.getHoverName()));
        com.experiencedbutter.villagetransit.util.CateringLog.conversion("pack: "
                + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(food.getItem()) + " -> packaged");
        return copy;
    }

    public static ItemStack unseal(ItemStack stack) {
        return unseal(stack, true);
    }

    /** Unseals a packaged stack; {@code logConversion=false} is used for simulated extractions. */
    public static ItemStack unseal(ItemStack stack, boolean logConversion) {
        if (!isPackaged(stack)) {
            return stack == null ? ItemStack.EMPTY : stack;
        }
        ItemStack copy = stack.copy();
        copy.remove(ModDataComponents.PACKAGED.get());
        // Removing a default component creates a negative patch; explicitly restore the item's default.
        ItemStack defaults = new ItemStack(stack.getItem());
        copy.set(DataComponents.MAX_STACK_SIZE, defaults.getMaxStackSize());
        copy.set(DataComponents.CUSTOM_NAME, defaults.get(DataComponents.CUSTOM_NAME));
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag = data.copyTag();
            CompoundTag original = tag.getCompound(ORIGINAL);
            int max = original.getInt("max");
            if (max > 0 && max <= 99 && original.contains("hadData")) {
                copy.set(DataComponents.MAX_STACK_SIZE, max);
                Component label = stack.get(DataComponents.CUSTOM_NAME);
                if (original.getBoolean("named") && label != null
                        && label.getContents() instanceof TranslatableContents translation
                        && translation.getKey().equals("item.create_village_transit.packaged_food")
                        && translation.getArgs().length == 1 && translation.getArgs()[0] instanceof Component name) {
                    copy.set(DataComponents.CUSTOM_NAME, name);
                }
                tag.remove(ORIGINAL);
                if (original.contains("previous")) {
                    tag.put(ORIGINAL, original.get("previous"));
                }
                if (tag.isEmpty() && !original.getBoolean("hadData")) {
                    copy.remove(DataComponents.CUSTOM_DATA);
                } else {
                    copy.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                }
            }
        }
        if (logConversion) {
            com.experiencedbutter.villagetransit.util.CateringLog.conversion("unseal: "
                    + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(copy.getItem()) + " -> normal");
        }
        return copy;
    }

    public static Component packagedName(Component original) {
        return Component.translatable("item.create_village_transit.packaged_food", original);
    }
}
