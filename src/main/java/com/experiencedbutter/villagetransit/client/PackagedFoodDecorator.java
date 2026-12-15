package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.Packaging;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.IItemDecorator;

/** Draws an orange-yellow frame hugging the slot border around packaged food icons. */
public class PackagedFoodDecorator implements IItemDecorator {

    private static final int FRAME = 0xFFE08A1E;

    @Override
    public boolean render(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (!Packaging.isPackaged(stack)) {
            return false;
        }
        graphics.renderOutline(x - 1, y - 1, 18, 18, FRAME);
        return false;
    }
}