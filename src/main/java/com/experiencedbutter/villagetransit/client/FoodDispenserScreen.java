package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodDispenserMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Minimal 18-slot (2-row) dispenser screen (dark panel drawn in code, vanilla slot rendering). */
public class FoodDispenserScreen extends AbstractContainerScreen<FoodDispenserMenu> {

    private static final int PANEL = 0xFF2B2B2B;
    private static final int BORDER = 0xFFD98A1F;

    public FoodDispenserScreen(FoodDispenserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 220;
        this.imageHeight = 184;
        this.titleLabelX = 44;
        this.titleLabelY = 6;
        this.inventoryLabelX = 44;
        this.inventoryLabelY = 92;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.renderOutline(x, y, imageWidth, imageHeight, BORDER);
    }
}