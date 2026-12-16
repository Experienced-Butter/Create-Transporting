package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.registry.ModDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

/**
 * "Packaged" food: the original food stack marked with the {@code cvtransit:packaged} component, forced to a
 * stack size of one and renamed "Packaged <food>". Unsealing simply removes the three components again.
 */
public final class Packaging {

    private Packaging() {
    }

    public static boolean isPackaged(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(ModDataComponents.PACKAGED.get());
    }

    public static ItemStack pack(ItemStack food) {
        if (food == null || food.isEmpty() || isPackaged(food)) {
            return food == null ? ItemStack.EMPTY : food;
        }
        ItemStack copy = food.copyWithCount(1);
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
        copy.remove(DataComponents.MAX_STACK_SIZE);
        copy.remove(DataComponents.CUSTOM_NAME);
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