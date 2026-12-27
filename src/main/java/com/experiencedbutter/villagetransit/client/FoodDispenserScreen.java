package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodDispenserMenu;
import com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Food dispenser screen using Create's own postbox/mailbox window (header + background + player inventory). */
public class FoodDispenserScreen extends AbstractSimiContainerScreen<FoodDispenserMenu> {

    private static final int HEADER_TEXT_COLOR = 4013128;
    private final AllGuiTextures background = AllGuiTextures.FROGPORT_BG;
    private int cachedTargetType = Integer.MIN_VALUE;
    private int cachedTargetX;
    private int cachedTargetY;
    private int cachedTargetZ;
    private Component cachedTargetLabel;

    public FoodDispenserScreen(FoodDispenserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Component targetLabel() {
        int targetType = menu.targetType();
        BlockPos target = menu.targetPos();
        int x = target.getX();
        int y = target.getY();
        int z = target.getZ();
        if (cachedTargetLabel == null
                || cachedTargetType != targetType
                || cachedTargetX != x || cachedTargetY != y || cachedTargetZ != z) {
            cachedTargetType = targetType;
            cachedTargetX = x;
            cachedTargetY = y;
            cachedTargetZ = z;
            cachedTargetLabel = switch (targetType) {
                case FoodDispenserBlockEntity.TARGET_STATION -> Component.translatable(
                        "gui.create_village_transit.dispenser_target_station", x, y, z);
                case FoodDispenserBlockEntity.TARGET_CONNECTOR -> Component.translatable(
                        "gui.create_village_transit.dispenser_target_connector", x, y, z);
                default -> Component.translatable(
                        "gui.create_village_transit.dispenser_target_none");
            };
        }
        return cachedTargetLabel;
    }

    @Override
    protected void init() {
        setWindowSize(background.getWidth(), background.getHeight() + AllGuiTextures.PLAYER_INVENTORY.getHeight());
        super.init();
        clearWidgets();
        // Same confirm checkmark as Create's package port / postbox screen; the window is read-only so it just closes.
        IconButton confirm = new IconButton(getGuiLeft() + background.getWidth() - 33,
                getGuiTop() + background.getHeight() - 24, AllIcons.I_CONFIRM);
        confirm.withCallback(this::onClose);
        addRenderableWidget(confirm);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = getGuiLeft();
        int top = getGuiTop();
        AllGuiTextures.POSTBOX_HEADER.render(graphics, left, top - AllGuiTextures.POSTBOX_HEADER.getHeight());
        background.render(graphics, left, top);
        // Read-only address field showing the bound target type and coordinates.
        Component target = targetLabel();
        graphics.drawString(font, target, left + (background.getWidth() - font.width(target)) / 2, top - 11,
                HEADER_TEXT_COLOR, false);
        int invLeft = leftPos + 30;
        int invTop = topPos + 8 + imageHeight - AllGuiTextures.PLAYER_INVENTORY.getHeight();
        renderPlayerInventory(graphics, invLeft, invTop);
    }
}
