package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxMenu;
import com.experiencedbutter.villagetransit.network.ReceivingBoxActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Receiving box GUI in Create Stock-Keeper style: a left sidebar switches configuration tabs
 * (Address / Status & Console / Help), while the 18-slot mailbox storage stays visible below.
 */
public class ReceivingBoxScreen extends AbstractContainerScreen<ReceivingBoxMenu> {

    private static final int PANEL = 0xFF1E2228;
    private static final int HEADER = 0xFF2B3038;
    private static final int SIDEBAR = 0xFF262B33;
    private static final int BORDER = 0xFFC9A227;
    private static final int TAB_ACTIVE = 0xFF3E4754;
    private static final int TAB_IDLE = 0xFF2F353E;
    private static final int TEXT = 0xFFE8E8E8;
    private static final int SUBTLE = 0xFF9A9A9A;
    private static final int GOOD = 0xFF2FD27A;
    private static final int WARN = 0xFFE0B76A;

    private static final int SIDEBAR_W = 60;
    private static final int TAB_X = 4;
    private static final int TAB_W = 52;
    private static final int TAB_H = 20;
    private static final int TAB_Y0 = 24;
    private static final int TAB_GAP = 24;
    private static final String[] TAB_KEYS = {
            "gui.create_village_transit.receiving_box.tab_address",
            "gui.create_village_transit.receiving_box.tab_status",
            "gui.create_village_transit.receiving_box.tab_help"};
    private static final String[] GUIDE_KEYS = {
            "gui.create_village_transit.receiving_box.guide_1",
            "gui.create_village_transit.receiving_box.guide_2",
            "gui.create_village_transit.receiving_box.guide_3",
            "gui.create_village_transit.receiving_box.guide_4",
            "gui.create_village_transit.receiving_box.guide_5"};

    private int tab;
    private EditBox marketBox;
    private EditBox suffixBox;
    private Button bindVillageButton;
    private Button bindOrgButton;
    private Button renameButton;
    private Button unbindButton;
    private Button overviewButton;

    public ReceivingBoxScreen(ReceivingBoxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 300;
        this.imageHeight = 236;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 1000;
    }

    @Override
    protected void init() {
        super.init();
        int left = this.leftPos;
        int top = this.topPos;
        marketBox = new EditBox(this.font, left + 114, top + 24, 116, 14,
                Component.translatable("gui.create_village_transit.receiving_box.label_market"));
        marketBox.setMaxLength(64);
        marketBox.setHint(Component.translatable("gui.create_village_transit.receiving_box.market_hint"));
        addRenderableWidget(marketBox);
        suffixBox = new EditBox(this.font, left + 114, top + 42, 116, 14,
                Component.translatable("gui.create_village_transit.receiving_box.label_suffix"));
        suffixBox.setMaxLength(32);
        suffixBox.setHint(Component.translatable("gui.create_village_transit.receiving_box.suffix_hint"));
        addRenderableWidget(suffixBox);
        if (Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(menu.pos()) instanceof ReceivingBoxBlockEntity be) {
            if (!be.marketName().isBlank()) marketBox.setValue(be.marketName());
            if (!be.suffix().isBlank()) suffixBox.setValue(be.suffix());
        }
        bindVillageButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.bind_village"),
                        b -> sendAction("VILLAGE"))
                .bounds(left + 68, top + 64, 50, 16).build());
        bindOrgButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.bind_org"),
                        b -> sendAction("ORG"))
                .bounds(left + 122, top + 64, 50, 16).build());
        renameButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.rename"),
                        b -> sendAction("RENAME"))
                .bounds(left + 176, top + 64, 50, 16).build());
        unbindButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.unbind"),
                        b -> sendAction("UNBIND"))
                .bounds(left + 230, top + 64, 50, 16).build());
        overviewButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.open_overview"),
                        b -> sendAction("OVERVIEW"))
                .bounds(left + 68, top + 70, 150, 16).build());
        updateTabVisibility();
    }

    private void setTab(int newTab) {
        this.tab = Math.floorMod(newTab, TAB_KEYS.length);
        updateTabVisibility();
    }

    private void updateTabVisibility() {
        boolean address = tab == 0;
        if (marketBox != null) {
            marketBox.setVisible(address);
            suffixBox.setVisible(address);
            bindVillageButton.visible = address;
            bindOrgButton.visible = address;
            renameButton.visible = address;
            unbindButton.visible = address;
            overviewButton.visible = tab == 1;
        }
    }

    private void sendAction(String mode) {
        String market = marketBox == null ? "" : marketBox.getValue().trim();
        String suffix = suffixBox == null ? "" : suffixBox.getValue().trim();
        var player = Minecraft.getInstance().player;
        if (player != null) {
            if (("VILLAGE".equals(mode) || "ORG".equals(mode)) && market.isEmpty()) {
                player.displayClientMessage(Component.literal("收货箱：请先填写市场名或市场 ID"), false);
                return;
            }
            if (("VILLAGE".equals(mode) || "ORG".equals(mode) || "RENAME".equals(mode)) && suffix.isEmpty()) {
                player.displayClientMessage(Component.literal("收货箱：请先填写地址后缀"), false);
                return;
            }
        }
        PacketDistributor.sendToServer(new ReceivingBoxActionPayload(menu.pos(), market, suffix, mode));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.fill(x, y, x + imageWidth, y + 18, HEADER);
        graphics.fill(x, y, x + SIDEBAR_W, y + imageHeight, SIDEBAR);
        graphics.fill(x, y, x + imageWidth, y + 1, BORDER);
        graphics.fill(x, y + imageHeight - 1, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(x, y, x + 1, y + imageHeight, BORDER);
        graphics.fill(x + imageWidth - 1, y, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(x + SIDEBAR_W, y + 18, x + SIDEBAR_W + 1, y + imageHeight, 0xFF11151A);
        for (int i = 0; i < TAB_KEYS.length; i++) {
            int ty = y + TAB_Y0 + i * TAB_GAP;
            graphics.fill(x + TAB_X, ty, x + TAB_X + TAB_W, ty + TAB_H, i == tab ? TAB_ACTIVE : TAB_IDLE);
            if (i == tab) {
                graphics.fill(x + TAB_X, ty, x + TAB_X + 2, ty + TAB_H, BORDER);
            }
        }
        // Slot frames (storage slots + player inventory slots are drawn by the container screen).
        for (Slot slot : this.menu.slots) {
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF48505B);
            graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF14181E);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No menu blur / mosaic, but 1.21.1 calls renderBg from renderBackground, so draw the panel here.
        this.renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, TEXT, false);
        for (int i = 0; i < TAB_KEYS.length; i++) {
            Component label = Component.translatable(TAB_KEYS[i]);
            int ty = TAB_Y0 + i * TAB_GAP + 6;
            graphics.drawString(this.font, label, TAB_X + (TAB_W - this.font.width(label)) / 2, ty,
                    i == tab ? 0xFFFFFFFF : SUBTLE, false);
        }
        ReceivingBoxBlockEntity box = null;
        if (Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(menu.pos()) instanceof ReceivingBoxBlockEntity be) {
            box = be;
        }
        if (tab == 0) {
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.receiving_box.label_market"),
                    68, 28, TEXT, false);
            graphics.drawString(this.font, Component.translatable("gui.create_village_transit.receiving_box.label_suffix"),
                    68, 46, TEXT, false);
            String summary = box == null ? "-" : ("状态 " + box.status() + "  |  地址 " + (box.hasAddress() ? box.fullAddress() : "未绑定"));
            graphics.drawString(this.font, summary, 68, 84, box != null && box.hasAddress() ? GOOD : WARN, false);
        } else if (tab == 1) {
            int line = 22;
            if (box == null) {
                graphics.drawString(this.font, Component.translatable("gui.create_village_transit.loading"), 68, line, SUBTLE, false);
            } else {
                graphics.drawString(this.font, Component.translatable("gui.create_village_transit.receiving_box.status_line",
                        box.status(), box.hasAddress() ? box.fullAddress() : "-"), 68, line, TEXT, false);
                line += 12;
                graphics.drawString(this.font, Component.translatable("gui.create_village_transit.receiving_box.mode_line",
                        box.mode().isBlank() ? "-" : box.mode(), box.ownerId().isBlank() ? "-" : box.ownerId()), 68, line, TEXT, false);
                line += 12;
                String target = box.targetType() == 0 || box.targetPos().equals(BlockPos.ZERO)
                        ? Component.translatable("gui.create_village_transit.receiving_box.target_none").getString()
                        : Component.translatable("gui.create_village_transit.receiving_box.target_selected",
                        box.targetType() == 1 ? "站点" : "连接器", box.targetPos().getX(), box.targetPos().getY(),
                        box.targetPos().getZ()).getString();
                graphics.drawString(this.font, target, 68, line, box.targetType() == 0 ? WARN : TEXT, false);
                line += 12;
            }
        } else {
            int line = 24;
            for (String key : GUIDE_KEYS) {
                graphics.drawString(this.font, Component.translatable(key), 68, line, TEXT, false);
                line += 12;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double localX = mouseX - this.leftPos;
        double localY = mouseY - this.topPos;
        if (button == 0 && localX >= TAB_X && localX <= TAB_X + TAB_W) {
            for (int i = 0; i < TAB_KEYS.length; i++) {
                int ty = TAB_Y0 + i * TAB_GAP;
                if (localY >= ty && localY <= ty + TAB_H) {
                    setTab(i);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
