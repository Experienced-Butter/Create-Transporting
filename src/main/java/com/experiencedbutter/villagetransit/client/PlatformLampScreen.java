package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.aviation.AviationCompat;
import com.experiencedbutter.villagetransit.network.LampDataPayload;
import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.experiencedbutter.villagetransit.village.PlatformLampMenu;
import com.simibubi.create.AllBlocks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    private static final Component STATION_MODE = Component.translatable("gui.create_village_transit.lamp.station_mode");
    private static final Component STATION_OR_CONNECTOR = Component.translatable("gui.create_village_transit.lamp.station_or_connector");
    private static final Component STATION = Component.translatable("gui.create_village_transit.lamp.station");
    private static final Component LOADING = Component.translatable("gui.create_village_transit.loading");
    private static final Component MODE_TRADE = Component.translatable("gui.create_village_transit.lamp.mode_trade");
    private static final Component MODE_VILLAGE = Component.translatable("gui.create_village_transit.lamp.mode_village");
    private static final Component CLICK_TO_BIND = Component.translatable("gui.create_village_transit.lamp.click_to_bind");
    private static final Component DOCKED = Component.translatable("gui.create_village_transit.lamp.docked");
    private static final Component NOT_DOCKED = Component.translatable("gui.create_village_transit.lamp.not_docked");
    private static final Component DISEMBARK = Component.translatable("gui.create_village_transit.lamp.disembark");
    private static final ResourceLocation CONNECTOR_ID = ResourceLocation.fromNamespaceAndPath("simulated", "docking_connector");

    private record LampDisplay(LampDataPayload source, ItemStack stationIcon, String stationCoords,
                               ItemStack transportIcon, String transportCoords, Component status) {}

    private LampDisplay display;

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
            boolean hover = overButton(mouseX - x, mouseY - y);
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
        graphics.drawString(this.font, STATION_MODE, 40, ROW_Y + 2, TEXT, false);
        graphics.drawString(this.font, AviationCompat.available() ? STATION_OR_CONNECTOR : STATION,
                40, ROW_Y + ROW_H + 2, TEXT, false);

        if (data == null) {
            display = null;
            graphics.drawString(this.font, LOADING, 8, 96, SUBTLE, false);
            return;
        }
        if (display == null || display.source() != data) {
            display = buildDisplay(data);
        }

        if (data.hasTradeStation() || data.hasVillage()) {
            graphics.renderItem(display.stationIcon(), SLOT_X + 2, ROW_Y + 2);
            graphics.drawString(this.font, display.stationCoords(), 40, ROW_Y + 13, SUBTLE, false);
            graphics.drawString(this.font, data.hasTradeStation() ? MODE_TRADE : MODE_VILLAGE,
                    40, ROW_Y + 23, GOOD, false);
        } else {
            graphics.drawString(this.font, CLICK_TO_BIND, 40, ROW_Y + 13, WARN, false);
        }

        if (data.hasConnector() || data.hasStation()) {
            if (!display.transportIcon().isEmpty()) {
                graphics.renderItem(display.transportIcon(), SLOT_X + 2, ROW_Y + ROW_H + 2);
            }
            graphics.drawString(this.font, display.transportCoords(), 40, ROW_Y + ROW_H + 13, SUBTLE, false);
            if (data.hasConnector()) {
                graphics.drawString(this.font, data.docked() ? DOCKED : NOT_DOCKED,
                        40, ROW_Y + ROW_H + 25, data.docked() ? GOOD : WARN, false);
            }
        } else {
            graphics.drawString(this.font, CLICK_TO_BIND, 40, ROW_Y + ROW_H + 13, WARN, false);
        }

        graphics.drawString(this.font, display.status(), 8, 96, data.status() == LampDataPayload.STATUS_COMPLETE ? GOOD : WARN, false);
        if (data.hasConnector()) {
            graphics.drawString(this.font, DISEMBARK, BUTTON_X + (BUTTON_W - this.font.width(DISEMBARK)) / 2,
                    BUTTON_Y + 3, TEXT, false);
        }
    }

    private static LampDisplay buildDisplay(LampDataPayload data) {
        ItemStack station = ItemStack.EMPTY;
        if (data.hasTradeStation()) {
            station = new ItemStack(ModBlocks.MARKET_STATION.get());
        } else if (data.hasVillage()) {
            station = new ItemStack(ModBlocks.VILLAGE_STATION.get());
        }
        ItemStack transport = ItemStack.EMPTY;
        if (data.hasConnector()) {
            var connectorItem = BuiltInRegistries.ITEM.get(CONNECTOR_ID);
            if (connectorItem != Items.AIR) {
                transport = new ItemStack(connectorItem);
            }
        } else if (data.hasStation()) {
            transport = new ItemStack(AllBlocks.TRACK_STATION.get().asItem());
        }
        Component status = switch (data.status()) {
            case LampDataPayload.STATUS_COMPLETE -> Component.translatable("gui.create_village_transit.lamp.ready");
            case LampDataPayload.STATUS_NO_VILLAGE -> Component.translatable("gui.create_village_transit.lamp.need_village");
            case LampDataPayload.STATUS_NO_STATION -> Component.translatable("gui.create_village_transit.lamp.need_station");
            case LampDataPayload.STATUS_STATION_MISSING -> Component.translatable("gui.create_village_transit.lamp.station_missing");
            case LampDataPayload.STATUS_TRADE_STATION_MISSING -> Component.translatable("gui.create_village_transit.lamp.trade_station_missing");
            default -> Component.translatable("gui.create_village_transit.lamp.village_inactive");
        };
        return new LampDisplay(data, station, coords(data.hasTradeStation() ? data.tradeStationPos() : data.villagePos()),
                transport, coords(data.hasConnector() ? data.connectorPos() : data.stationPos()), status);
    }

    private static String coords(BlockPos pos) {
        return pos == null ? "-" : pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static boolean overButton(double localX, double localY) {
        return localX >= BUTTON_X && localX <= BUTTON_X + BUTTON_W
                && localY >= BUTTON_Y && localY <= BUTTON_Y + BUTTON_H;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        var client = this.minecraft;
        if (client == null || client.screen != this || client.player == null || client.level == null
                || client.getConnection() == null) return false;
        double localX = mouseX - this.leftPos;
        double localY = mouseY - this.topPos;
        LampDataPayload cache = ClientLampCache.get(menu.pos());
        if (button == 0 && cache != null && cache.hasConnector() && overButton(localX, localY)) {
            PacketDistributor.sendToServer(new com.experiencedbutter.villagetransit.network.LampActionPayload(
                    menu.pos(), com.experiencedbutter.villagetransit.network.LampActionPayload.ACTION_UNLOAD_PASSENGERS));
            return true;
        }
        if (button == 0 && localX >= SLOT_X - 2 && localX <= SLOT_X + SLOT_SIZE + 2) {
            for (int i = 0; i < 2; i++) {
                int rowY = ROW_Y + i * ROW_H;
                if (localY >= rowY - 2 && localY <= rowY + SLOT_SIZE + 2) {
                    var player = client.player;
                    var level = client.level;
                    SelectionMode.start(menu.pos(), i);
                    client.setScreen(null);
                    if (client.player == player && client.level == level && client.getConnection() != null) {
                        player.displayClientMessage(
                                Component.translatable("message.create_village_transit.pick_target"), true);
                    } else {
                        SelectionMode.clear();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
