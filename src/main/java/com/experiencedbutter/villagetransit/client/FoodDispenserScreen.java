package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodDispenserMenu;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Food dispenser screen using Create's own postbox/mailbox window (header + background + player inventory). */
public class FoodDispenserScreen extends AbstractSimiContainerScreen<FoodDispenserMenu> {

    private static final int HEADER_TEXT_COLOR = 4013128;
    private final AllGuiTextures background = AllGuiTextures.FROGPORT_BG;

    public FoodDispenserScreen(FoodDispenserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        setWindowSize(background.getWidth(), background.getHeight() + AllGuiTextures.PLAYER_INVENTORY.getHeight());
        super.init();
        clearWidgets();
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = getGuiLeft();
        int top = getGuiTop();
        AllGuiTextures.POSTBOX_HEADER.render(graphics, left, top - AllGuiTextures.POSTBOX_HEADER.getHeight());
        background.render(graphics, left, top);
        // Read-only address field showing the bound target type and coordinates.
        String target = menu.targetLabel();
        graphics.drawString(font, target, left + (background.getWidth() - font.width(target)) / 2, top - 11,
                HEADER_TEXT_COLOR, false);
        int invLeft = leftPos + 30;
        int invTop = topPos + 8 + imageHeight - AllGuiTextures.PLAYER_INVENTORY.getHeight();
        renderPlayerInventory(graphics, invLeft, invTop);
    }
}