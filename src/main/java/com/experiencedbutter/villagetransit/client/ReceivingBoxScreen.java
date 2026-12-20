package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxMenu;
import com.experiencedbutter.villagetransit.network.ReceivingBoxActionPayload;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/** Receiving box screen using Create's mailbox/frogport window (header + 2x9 slots + player inventory). */
public class ReceivingBoxScreen extends AbstractSimiContainerScreen<ReceivingBoxMenu> {

    private static final int HEADER_TEXT_COLOR = 4013128;
    private final AllGuiTextures background = AllGuiTextures.FROGPORT_BG;
    private EditBox marketBox;
    private EditBox suffixBox;

    public ReceivingBoxScreen(ReceivingBoxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        setWindowSize(background.getWidth(), background.getHeight() + AllGuiTextures.PLAYER_INVENTORY.getHeight());
        super.init();
        clearWidgets();
        IconButton confirm = new IconButton(getGuiLeft() + background.getWidth() - 33,
                getGuiTop() + background.getHeight() - 24, AllIcons.I_CONFIRM);
        confirm.withCallback(this::onClose);
        addRenderableWidget(confirm);
        int left = getGuiLeft();
        int top = getGuiTop();
        marketBox = new EditBox(font, left + 30, top + 50, 140, 14,
                Component.translatable("gui.create_village_transit.receiving_box.market"));
        marketBox.setMaxLength(64);
        marketBox.setHint(Component.translatable("gui.create_village_transit.receiving_box.market_hint"));
        addRenderableWidget(marketBox);
        suffixBox = new EditBox(font, left + 30, top + 68, 140, 14,
                Component.translatable("gui.create_village_transit.receiving_box.suffix"));
        suffixBox.setMaxLength(32);
        suffixBox.setHint(Component.translatable("gui.create_village_transit.receiving_box.suffix_hint"));
        addRenderableWidget(suffixBox);
        String[] modes = {"VILLAGE", "ORG", "RENAME", "UNBIND", "OVERVIEW"};
        String[] labels = {"bind_village", "bind_org", "rename", "unbind", "overview"};
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i];
            addRenderableWidget(Button.builder(
                    Component.translatable("gui.create_village_transit.receiving_box." + labels[i]), b -> sendAction(mode))
                    .bounds(left + 27 + i * 35, top + 86, 33, 16).build());
        }
    }

    private void sendAction(String mode) {
        String market = marketBox == null ? "" : marketBox.getValue().trim();
        String suffix = suffixBox == null ? "" : suffixBox.getValue().trim();
        PacketDistributor.sendToServer(new ReceivingBoxActionPayload(menu.pos(), market, suffix, mode));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = getGuiLeft();
        int top = getGuiTop();
        AllGuiTextures.POSTBOX_HEADER.render(graphics, left, top - AllGuiTextures.POSTBOX_HEADER.getHeight());
        background.render(graphics, left, top);
        Component labelComponent = Component.translatable("block.create_village_transit.receiving_box");
        if (Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(menu.pos()) instanceof ReceivingBoxBlockEntity be) {
            if (be.hasAddress()) {
                labelComponent = Component.literal(be.fullAddress() + " [" + be.status() + "]");
            } else {
                labelComponent = Component.translatable("gui.create_village_transit.receiving_box.unbound");
            }
        }
        String label = labelComponent.getString();
        graphics.drawString(font, label, left + (background.getWidth() - font.width(label)) / 2, top - 11,
                HEADER_TEXT_COLOR, false);
        int invLeft = leftPos + 30;
        int invTop = topPos + 8 + imageHeight - AllGuiTextures.PLAYER_INVENTORY.getHeight();
        renderPlayerInventory(graphics, invLeft, invTop);
    }
}
