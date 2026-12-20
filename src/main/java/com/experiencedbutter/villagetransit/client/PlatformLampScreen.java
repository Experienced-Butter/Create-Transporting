package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.LampBindPayload;
import com.experiencedbutter.villagetransit.network.LampDataPayload;
import com.experiencedbutter.villagetransit.village.PlatformLampMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Platform lamp: ONE station slot (village station OR trade station, same role/two forms) + one train station/connector slot. */
public class PlatformLampScreen extends AbstractContainerScreen<PlatformLampMenu> {

    private static final int PANEL = 0xFF2B2B2B;
    private static final int BORDER = 0xFFC9A227;
    private static final int HEADER = 0xFF3A3A3A;
    private static final int TEXT = 0xFFE8E8E8;
    private static final int SUBTLE = 0xFF9A9A9A;
    private static final int GOOD = 0xFF2FD27A;
    private static final int WARN = 0xFFE0B76A;

    private static final int ROW_Y = 24;
    private static final int ROW_H = 34;
    private static final int SLOT_X = 10;
    private static final int SLOT_SIZE = 20;
    private static final int BUTTON_X = 8;
    private static final int BUTTON_Y = 112;
    private static final int BUTTON_W = 160;
    private static final int BUTTON_H = 15;

    public PlatformLampScreen(PlatformLampMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 140;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 1000;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.fill(x, y, x + imageWidth, y + 18, HEADER);
        graphics.fill(x, y, x + imageWidth, y + 1, BORDER);
        graphics.fill(x, y + imageHeight - 1, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(x, y, x + 1, y + imageHeight, BORDER);
        graphics.fill(x + imageWidth - 1, y, x + imageWidth, y + imageHeight, BORDER);

        LampDataPayload cacheData = ClientLampCache.get(menu.pos());
        if (cacheData != null && cacheData.hasConnector()) {
            boolean hover = mouseX >= x + BUTTON_X && mouseX <= x + BUTTON_X + BUTTON_W
                    && mouseY >= y + BUTTON_Y && mouseY <= y + BUTTON_Y + BUTTON_H;
            int fill = hover ? 0xFF3F6B4F : 0xFF2F4F3F;
            graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, fill);
            graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + 1, BORDER);
            graphics.fill(x + BUTTON_X, y + BUTTON_Y + BUTTON_H - 1, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, BORDER);
            graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + 1, y + BUTTON_Y + BUTTON_H, BORDER);
            graphics.fill(x + BUTTON_X + BUTTON_W - 1, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, BORDER);
        }
        for (int i = 0; i < 2; i++) {
            int rowY = y + ROW_Y + i * ROW_H;
            graphics.fill(x + SLOT_X - 2, rowY - 2, x + SLOT_X + SLOT_SIZE + 2, rowY + SLOT_SIZE + 2, 0xFF3A3A3A);
            graphics.fill(x + SLOT_X - 1, rowY - 1, x + SLOT_X + SLOT_SIZE + 1, rowY + SLOT_SIZE + 1, 0xFF8A8A8A);
            graphics.fill(x + SLOT_X, rowY, x + SLOT_X + SLOT_SIZE, rowY + SLOT_SIZE, 0xFF1E1E1E);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, TEXT, false);
        LampDataPayload data = ClientLampCache.get(menu.pos());

        // Row 0: one station slot shared by Village Station and Trade Station (same role, two forms).
        graphics.drawString(this.font, Component.translatable("gui.create_village_transit.lamp.station_mode"),
                40, ROW_Y + 2, TEXT, false);
        boolean aviation = com.experiencedbutter.villagetransit.aviation.AviationCompat.available();
        graphics.drawString(this.font, Component.translatable(aviation
                        ? "gui.create_village_transit.lamp.station_or_connector"
                        : "gui.create_village_transit.lamp.station"),
                40, ROW_Y + ROW_H + 2, TEXT, false);

        if (data == null) {
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.loading"),
                    8, 96, SUBTLE, false);
            return;
        }

        if (data.hasTradeStation()) {
            graphics.renderItem(new ItemStack(com.experiencedbutter.villagetransit.registry.ModBlocks.MARKET_STATION.get()),
                    SLOT_X + 2, ROW_Y + 2);
            graphics.drawString(this.font, coords(data.tradeStationPos()), 40, ROW_Y + 13, SUBTLE, false);
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.lamp.mode_trade"),
                    40, ROW_Y + 23, GOOD, false);
        } else if (data.hasVillage()) {
            graphics.renderItem(new ItemStack(com.experiencedbutter.villagetransit.registry.ModBlocks.VILLAGE_STATION.get()),
                    SLOT_X + 2, ROW_Y + 2);
            graphics.drawString(this.font, coords(data.villagePos()), 40, ROW_Y + 13, SUBTLE, false);
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.lamp.mode_village"),
                    40, ROW_Y + 23, GOOD, false);
        } else {
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.lamp.click_to_bind"),
                    40, ROW_Y + 13, WARN, false);
        }

        if (data.hasConnector()) {
            var connectorItem = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("simulated", "docking_connector"));
            if (connectorItem != net.minecraft.world.item.Items.AIR) {
                graphics.renderItem(new ItemStack(connectorItem), SLOT_X + 2, ROW_Y + ROW_H + 2);
            }
            graphics.drawString(this.font, coords(data.connectorPos()), 40, ROW_Y + ROW_H + 13, SUBTLE, false);
            Component dock = data.docked()
                    ? Component.translatable("gui.create_village_transit.lamp.docked")
                    : Component.translatable("gui.create_village_transit.lamp.not_docked");
            graphics.drawString(this.font, dock, 40, ROW_Y + ROW_H + 25, data.docked() ? GOOD : WARN, false);
        } else if (data.hasStation()) {
            graphics.renderItem(new ItemStack(com.simibubi.create.AllBlocks.TRACK_STATION.get().asItem()),
                    SLOT_X + 2, ROW_Y + ROW_H + 2);
            graphics.drawString(this.font, coords(data.stationPos()), 40, ROW_Y + ROW_H + 13, SUBTLE, false);
        } else {
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.lamp.click_to_bind"),
                    40, ROW_Y + ROW_H + 13, WARN, false);
        }

        Component status = switch (data.status()) {
            case LampDataPayload.STATUS_COMPLETE -> Component.translatable("gui.create_village_transit.lamp.ready");
            case LampDataPayload.STATUS_NO_VILLAGE -> Component.translatable("gui.create_village_transit.lamp.need_village");
            case LampDataPayload.STATUS_NO_STATION -> Component.translatable("gui.create_village_transit.lamp.need_station");
            case LampDataPayload.STATUS_STATION_MISSING -> Component.translatable("gui.create_village_transit.lamp.station_missing");
            case LampDataPayload.STATUS_TRADE_STATION_MISSING -> Component.translatable("gui.create_village_transit.lamp.trade_station_missing");
            default -> Component.translatable("gui.create_village_transit.lamp.village_inactive");
        };
        graphics.drawString(this.font, status, 8, 96, data.status() == LampDataPayload.STATUS_COMPLETE ? GOOD : WARN, false);
        if (data.hasConnector()) {
            Component label = Component.translatable("gui.create_village_transit.lamp.disembark");
            graphics.drawString(this.font, label, BUTTON_X + (BUTTON_W - this.font.width(label)) / 2,
                    BUTTON_Y + 3, TEXT, false);
        }
    }

    private String coords(net.minecraft.core.BlockPos pos) {
        return pos == null ? "-" : pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double localX = mouseX - this.leftPos;
        double localY = mouseY - this.topPos;
        LampDataPayload cache = ClientLampCache.get(menu.pos());
        if (button == 0 && cache != null && cache.hasConnector()
                && localX >= BUTTON_X && localX <= BUTTON_X + BUTTON_W
                && localY >= BUTTON_Y && localY <= BUTTON_Y + BUTTON_H) {
            PacketDistributor.sendToServer(new com.experiencedbutter.villagetransit.network.LampActionPayload(
                    menu.pos(), com.experiencedbutter.villagetransit.network.LampActionPayload.ACTION_UNLOAD_PASSENGERS));
            return true;
        }
        if (button == 0 && localX >= SLOT_X - 2 && localX <= SLOT_X + SLOT_SIZE + 2) {
            for (int i = 0; i < 2; i++) {
                int rowY = ROW_Y + i * ROW_H;
                if (localY >= rowY - 2 && localY <= rowY + SLOT_SIZE + 2) {
                    SelectionMode.start(menu.pos(), i);
                    if (this.minecraft != null) {
                        this.minecraft.setScreen(null);
                        this.minecraft.player.displayClientMessage(
                                Component.translatable("message.create_village_transit.pick_target"), true);
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
