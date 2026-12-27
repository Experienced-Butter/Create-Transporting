package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxMenu;
import com.experiencedbutter.villagetransit.network.ReceivingBoxActionPayload;
import com.experiencedbutter.villagetransit.network.ReceivingBoxDataPayload;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Receiving box GUI: left tabs Market / Address Suffix / Status / Help. Market reuses the trade
 * station search + scroll checkbox list (single select); suffix tab previews the full address.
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
    private static final int TAB_X = 4, TAB_W = 52, TAB_H = 20, TAB_Y0 = 24, TAB_GAP = 24;
    private static final String[] TAB_KEYS = {
            "gui.create_village_transit.receiving_box.tab_market",
            "gui.create_village_transit.receiving_box.tab_suffix",
            "gui.create_village_transit.receiving_box.tab_status",
            "gui.create_village_transit.receiving_box.tab_help"};
    private static final String[] GUIDE_KEYS = {
            "gui.create_village_transit.receiving_box.guide_1",
            "gui.create_village_transit.receiving_box.guide_2",
            "gui.create_village_transit.receiving_box.guide_3",
            "gui.create_village_transit.receiving_box.guide_4",
            "gui.create_village_transit.receiving_box.guide_5"};

    private static final int LIST_X = 68, LIST_Y = 42, LIST_W = 200, ROW_H = 16, VISIBLE_ROWS = 7;

    private int tab;
    private ReceivingBoxDataPayload data;
    private String selectedMarketId = "";
    private String selectedMarketName = "";
    private String searchText = "";
    private EditBox searchBox;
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

    public BlockPos pos() {
        return menu.pos();
    }

    public void update(ReceivingBoxDataPayload newData) {
        this.data = newData;
        if (!newData.currentMarket().isBlank()) {
            selectMarketByName(newData.currentMarket());
        }
        if (suffixBox != null && suffixBox.getValue().isBlank() && !newData.suffix().isBlank()) {
            suffixBox.setValue(newData.suffix());
        }
    }

    private void selectMarketByName(String name) {
        for (String[] m : markets()) {
            if (m[1].equalsIgnoreCase(name) || m[0].equalsIgnoreCase(name)) {
                selectedMarketId = m[0];
                selectedMarketName = m[1];
                return;
            }
        }
        selectedMarketName = name;
    }

    private List<String[]> markets() {
        List<String[]> out = new ArrayList<>();
        if (data == null) return out;
        for (String line : data.marketsList().split("\n")) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);
            if (p.length >= 2) out.add(new String[]{p[0], p[1]});
        }
        return out;
    }

    private List<String[]> filteredMarkets() {
        String filter = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<String[]> out = new ArrayList<>();
        for (String[] m : markets()) {
            if (filter.isEmpty() || m[1].toLowerCase(Locale.ROOT).contains(filter)
                    || m[0].toLowerCase(Locale.ROOT).contains(filter)) {
                out.add(m);
            }
        }
        return out;
    }

    @Override
    protected void init() {
        super.init();
        int left = this.leftPos;
        int top = this.topPos;
        data = ReceivingBoxClientHooks.get(menu.pos());
        searchBox = new EditBox(this.font, left + LIST_X, top + 24, LIST_W, 14,
                Component.translatable("gui.create_village_transit.receiving_box.tab_market"));
        searchBox.setHint(Component.literal("搜索市场"));
        searchBox.setMaxLength(64);
        searchBox.setResponder(s -> searchText = s);
        searchBox.setValue(searchText);
        addRenderableWidget(searchBox);
        suffixBox = new EditBox(this.font, left + 68, top + 26, 150, 14,
                Component.translatable("gui.create_village_transit.receiving_box.label_suffix"));
        suffixBox.setMaxLength(32);
        suffixBox.setHint(Component.translatable("gui.create_village_transit.receiving_box.suffix_hint"));
        addRenderableWidget(suffixBox);
        bindVillageButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.bind_village"),
                        b -> sendAction("VILLAGE")).bounds(left + 68, top + 74, 50, 16).build());
        bindOrgButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.bind_org"),
                        b -> sendAction("ORG")).bounds(left + 122, top + 74, 50, 16).build());
        renameButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.rename"),
                        b -> sendAction("RENAME")).bounds(left + 176, top + 74, 50, 16).build());
        unbindButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.unbind"),
                        b -> sendAction("UNBIND")).bounds(left + 230, top + 74, 50, 16).build());
        overviewButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.receiving_box.open_overview"),
                        b -> sendAction("OVERVIEW")).bounds(left + 68, top + 70, 150, 16).build());
        if (data != null) update(data);
        updateTabVisibility();
    }

    private void setTab(int newTab) {
        this.tab = Math.floorMod(newTab, TAB_KEYS.length);
        updateTabVisibility();
    }

    private void updateTabVisibility() {
        if (searchBox == null) return;
        searchBox.setVisible(tab == 0);
        suffixBox.setVisible(tab == 1);
        bindVillageButton.visible = tab == 1;
        bindOrgButton.visible = tab == 1;
        renameButton.visible = tab == 1;
        unbindButton.visible = tab == 1;
        overviewButton.visible = tab == 2;
    }

    private void sendAction(String mode) {
        String market = selectedMarketName == null ? "" : selectedMarketName.trim();
        String suffix = suffixBox == null ? "" : suffixBox.getValue().trim();
        var player = Minecraft.getInstance().player;
        if (player != null) {
            if (("VILLAGE".equals(mode) || "ORG".equals(mode)) && market.isEmpty()) {
                player.displayClientMessage(Component.literal("收货箱：请先在「市场」标签页选择市场"), false);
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
            net.minecraft.world.item.ItemStack stack = this.hoveredSlot.getItem();
            List<Component> lines = new ArrayList<>(stack.getTooltipLines(
                    net.minecraft.world.item.Item.TooltipContext.of(Minecraft.getInstance().level),
                    Minecraft.getInstance().player,
                    net.minecraft.world.item.TooltipFlag.Default.NORMAL));
            var itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            lines.add(Component.literal("ID: " + itemId + "  x" + stack.getCount())
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            graphics.renderTooltip(this.font, lines, java.util.Optional.empty(),
                    mouseX - this.leftPos, mouseY - this.topPos);
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        // Custom tooltip (name + item ID + package details) is drawn in render().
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
            if (i == tab) graphics.fill(x + TAB_X, ty, x + TAB_X + 2, ty + TAB_H, BORDER);
        }
        for (Slot slot : this.menu.slots) {
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, 0xFF48505B);
            graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF14181E);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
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
            List<String[]> list = filteredMarkets();
            if (data == null) {
                graphics.drawString(this.font, Component.translatable("gui.create_village_transit.loading"), LIST_X, LIST_Y, SUBTLE, false);
            } else if (list.isEmpty()) {
                graphics.drawString(this.font, "暂无市场，请先在交易站创建市场", LIST_X, LIST_Y, WARN, false);
            }
            int visible = Math.min(VISIBLE_ROWS, list.size());
            for (int i = 0; i < visible; i++) {
                String[] m = list.get(i);
                int ry = LIST_Y + i * ROW_H;
                boolean hover = mouseX >= leftPos + LIST_X && mouseX <= leftPos + LIST_X + LIST_W
                        && mouseY >= topPos + ry && mouseY <= topPos + ry + ROW_H - 1;
                graphics.fill(LIST_X, ry, LIST_X + LIST_W, ry + ROW_H - 1,
                        hover ? 0xFF3A4350 : (i % 2 == 0 ? 0xFF262D36 : 0xFF2B323C));
                int bx = LIST_X + 3, by = ry + 3;
                boolean checked = m[1].equals(selectedMarketName);
                if (checked) {
                    graphics.fill(bx, by, bx + 10, by + 10, GOOD);
                } else {
                    graphics.fill(bx, by, bx + 10, by + 10, 0xFF11151A);
                }
                graphics.drawString(this.font, m[1] + "  (" + m[0] + ")", LIST_X + 18, ry + 4, TEXT, false);
            }
            if (list.size() > VISIBLE_ROWS) {
                graphics.drawString(this.font, "共 " + list.size() + " 个市场，使用搜索筛选", LIST_X, LIST_Y + VISIBLE_ROWS * ROW_H + 4, SUBTLE, false);
            }
        } else if (tab == 1) {
            String full = (selectedMarketName.isBlank() ? "未选择市场" : selectedMarketName) + "/"
                    + (suffixBox == null ? "" : suffixBox.getValue().trim());
            graphics.drawString(this.font, "当前全名：" + full, 68, 50, selectedMarketName.isBlank() ? WARN : GOOD, false);
            graphics.drawString(this.font, "在「市场」页选择市场，在此输入后缀后点击绑定/改名", 68, 94, SUBTLE, false);
        } else if (tab == 2) {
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
            }
            if (data != null && data.overflowList() != null && !data.overflowList().isBlank()) {
                int oy = 62;
                graphics.drawString(this.font, "待领取物品（点击取出）", 68, oy, GOOD, false);
                oy += 12;
                int shown = 0;
                for (String row : data.overflowList().split("\\n")) {
                    if (row.isBlank() || shown >= 6) continue;
                    String[] p = row.split("\\|");
                    if (p.length < 2) continue;
                    String name = p[0];
                    var rl = net.minecraft.resources.ResourceLocation.tryParse(p[0]);
                    if (rl != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl)) {
                        name = new net.minecraft.world.item.ItemStack(
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl))
                                .getHoverName().getString();
                    }
                    graphics.drawString(this.font, name + " x" + p[1], 68, oy, TEXT, false);
                    oy += 12;
                    shown++;
                }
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
        if (button == 0 && tab == 0 && localX >= LIST_X && localX <= LIST_X + LIST_W
                && localY >= LIST_Y && localY < LIST_Y + VISIBLE_ROWS * ROW_H) {
            int idx = (int) ((localY - LIST_Y) / ROW_H);
            List<String[]> list = filteredMarkets();
            if (idx >= 0 && idx < list.size()) {
                selectedMarketId = list.get(idx)[0];
                selectedMarketName = list.get(idx)[1];
                PacketDistributor.sendToServer(new ReceivingBoxActionPayload(menu.pos(), selectedMarketName, "", "SELECT_MARKET"));
                return true;
            }
        }
        if (button == 0 && tab == 2 && data != null && data.overflowList() != null
                && localX >= 68 && localX <= 240 && localY >= 74) {
            int idx = (int) ((localY - 74) / 12);
            List<String> rows = new ArrayList<>();
            for (String row : data.overflowList().split("\\n")) {
                if (!row.isBlank() && row.contains("|")) rows.add(row);
            }
            if (idx >= 0 && idx < rows.size() && idx < 6) {
                String itemId = rows.get(idx).split("\\|")[0];
                PacketDistributor.sendToServer(new ReceivingBoxActionPayload(menu.pos(), itemId, "", "WITHDRAW_OVERFLOW"));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
