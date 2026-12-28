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
    private static final Component[] TAB_LABELS = translatedComponents(TAB_KEYS);
    private static final Component[] GUIDE_LABELS = translatedComponents(GUIDE_KEYS);
    private static final Component LOADING_LABEL = Component.translatable("gui.create_village_transit.loading");

    // End at y=92: the first container slot border starts at STORAGE_Y - 1 (95).
    private static final int LIST_X = 68, LIST_Y = 42, LIST_W = 200, ROW_H = 10, VISIBLE_ROWS = 5;
    private static final int SEARCH_W = LIST_W - 72;

    private static Component[] translatedComponents(String[] keys) {
        Component[] components = new Component[keys.length];
        for (int i = 0; i < keys.length; i++) {
            components[i] = Component.translatable(keys[i]);
        }
        return components;
    }

    private int tab;
    private int marketScroll;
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
    // Market rows are reused by both the selector and every render frame. Cache the parsed
    // server payload and the filtered view instead of splitting the same text repeatedly.
    private String cachedMarketsSource = "";
    private List<String[]> cachedMarkets = List.of();
    private String cachedFilteredMarketsSource = "";
    private String cachedFilteredMarketsFilter = "";
    private List<String[]> cachedFilteredMarkets = List.of();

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
        // Keep the current window when the server acknowledges SELECT_MARKET.
        if (data == null || !newData.marketsList().equals(data.marketsList())) marketScroll = 0;
        this.data = newData;
        selectedMarketId = "";
        selectedMarketName = "";
        if (!newData.currentMarket().isBlank()) {
            selectMarketByName(newData.currentMarket());
        }
        if (suffixBox != null && suffixBox.getValue().isBlank() && !newData.suffix().isBlank()) {
            suffixBox.setValue(newData.suffix());
        }
    }

    private void selectMarketByName(String name) {
        // currentMarket is a name; a different market's ID can be identical.
        String[] byId = null;
        for (String[] m : markets()) {
            if (m[1].equalsIgnoreCase(name)) {
                selectedMarketId = m[0];
                selectedMarketName = m[1];
                return;
            }
            if (m[0].equalsIgnoreCase(name)) byId = m;
        }
        if (byId != null) {
            selectedMarketId = byId[0];
            selectedMarketName = byId[1];
        } else {
            selectedMarketName = name;
        }
    }

    private List<String[]> markets() {
        if (data == null) return List.of();
        String source = data.marketsList();
        if (source.equals(cachedMarketsSource)) {
            return cachedMarkets;
        }
        List<String[]> out = new ArrayList<>();
        for (String line : source.split("\n")) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);
            if (p.length < 2 || p[0].isBlank() || p[1].isBlank()) continue;
            out.add(new String[]{p[0], p[1], p[1] + "  (" + p[0] + ")"});
        }
        cachedMarketsSource = source;
        cachedMarkets = List.copyOf(out);
        cachedFilteredMarketsSource = "";
        cachedFilteredMarkets = List.of();
        return cachedMarkets;
    }

    private List<String[]> filteredMarkets() {
        String filter = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        if (filter.isEmpty()) return markets();
        String source = data == null ? "" : data.marketsList();
        if (source.equals(cachedFilteredMarketsSource) && filter.equals(cachedFilteredMarketsFilter)) {
            return cachedFilteredMarkets;
        }
        List<String[]> out = new ArrayList<>();
        for (String[] m : markets()) {
            if (m[1].toLowerCase(Locale.ROOT).contains(filter) || m[0].toLowerCase(Locale.ROOT).contains(filter)) {
                out.add(m);
            }
        }
        cachedFilteredMarketsSource = source;
        cachedFilteredMarketsFilter = filter;
        cachedFilteredMarkets = List.copyOf(out);
        return cachedFilteredMarkets;
    }

    @Override
    protected void init() {
        super.init();
        int left = this.leftPos;
        int top = this.topPos;
        data = ReceivingBoxClientHooks.get(menu.pos());
        searchBox = new EditBox(this.font, left + LIST_X, top + 24, SEARCH_W, 14,
                Component.translatable("gui.create_village_transit.receiving_box.tab_market"));
        searchBox.setHint(Component.translatable("gui.create_village_transit.market_station.search")
                .append(" ").append(Component.translatable("gui.create_village_transit.receiving_box.tab_market")));
        searchBox.setMaxLength(64);
        searchBox.setResponder(s -> {
            searchText = s;
            marketScroll = 0;
        });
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
        marketScroll = 0;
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
            Minecraft minecraft = Minecraft.getInstance();
            net.minecraft.world.item.ItemStack stack = this.hoveredSlot.getItem();
            List<Component> lines = new ArrayList<>(stack.getTooltipLines(
                    net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                    minecraft.player,
                    net.minecraft.world.item.TooltipFlag.Default.NORMAL));
            var itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            lines.add(Component.literal("ID: " + itemId + "  x" + stack.getCount())
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            graphics.renderTooltip(this.font, lines, java.util.Optional.empty(), mouseX, mouseY);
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
            Component label = TAB_LABELS[i];
            int ty = TAB_Y0 + i * TAB_GAP + 6;
            graphics.drawString(this.font, label, TAB_X + (TAB_W - this.font.width(label)) / 2, ty,
                    i == tab ? 0xFFFFFFFF : SUBTLE, false);
        }
        ReceivingBoxBlockEntity box = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null
                && minecraft.level.getBlockEntity(menu.pos()) instanceof ReceivingBoxBlockEntity be) {
            box = be;
        }
        if (tab == 0) {
            List<String[]> list = marketWindow();
            if (data == null) {
                graphics.drawString(this.font, LOADING_LABEL, LIST_X, LIST_Y, SUBTLE, false);
            } else if (list.isEmpty()) {
                graphics.drawString(this.font, markets().isEmpty() ? "暂无市场，请先在交易站创建市场" : "没有匹配的市场",
                        LIST_X, LIST_Y, WARN, false);
            }
            int visible = Math.min(VISIBLE_ROWS, list.size() - marketScroll);
            for (int i = 0; i < visible; i++) {
                int idx = marketScroll + i;
                String[] m = list.get(idx);
                int ry = LIST_Y + i * ROW_H;
                boolean hover = mouseX >= leftPos + LIST_X && mouseX < leftPos + LIST_X + LIST_W
                        && mouseY >= topPos + ry && mouseY < topPos + ry + ROW_H;
                graphics.fill(LIST_X, ry, LIST_X + LIST_W, ry + ROW_H - 1,
                        hover ? 0xFF3A4350 : (idx % 2 == 0 ? 0xFF262D36 : 0xFF2B323C));
                int bx = LIST_X + 4, by = ry + 1;
                boolean checked = m[0].equals(selectedMarketId);
                graphics.fill(bx, by, bx + 8, by + 8, checked ? GOOD : 0xFF11151A);
                graphics.drawString(this.font, m[2], LIST_X + 18, ry + 1, TEXT, false);
            }
            if (list.size() > VISIBLE_ROWS) {
                String range = "↕ " + (marketScroll + 1) + "-" + (marketScroll + visible) + "/" + list.size();
                graphics.drawString(this.font, range, LIST_X + SEARCH_W + 6, 27, SUBTLE, false);
            }
        } else if (tab == 1) {
            String full = (selectedMarketName.isBlank() ? "未选择市场" : selectedMarketName) + "/"
                    + (suffixBox == null ? "" : suffixBox.getValue().trim());
            graphics.drawString(this.font, "当前全名：" + full, 68, 50, selectedMarketName.isBlank() ? WARN : GOOD, false);
            graphics.drawString(this.font, "在「市场」页选择市场，在此输入后缀后点击绑定/改名", 68, 94, SUBTLE, false);
        } else if (tab == 2) {
            int line = 22;
            if (box == null) {
                graphics.drawString(this.font, LOADING_LABEL, 68, line, SUBTLE, false);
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
        } else {
            int line = 24;
            for (Component guide : GUIDE_LABELS) {
                graphics.drawString(this.font, guide, 68, line, TEXT, false);
                line += 12;
            }
        }
    }

    private static boolean inMarketList(double x, double y) {
        return x >= LIST_X && x < LIST_X + LIST_W && y >= LIST_Y && y < LIST_Y + VISIBLE_ROWS * ROW_H;
    }

    private void clampMarketScroll(int size) {
        marketScroll = Math.max(0, Math.min(marketScroll, size - VISIBLE_ROWS));
    }

    private List<String[]> marketWindow() {
        List<String[]> list = filteredMarkets();
        clampMarketScroll(list.size());
        return list;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == 0 && scrollY != 0 && inMarketList(mouseX - leftPos, mouseY - topPos)) {
            int size = marketWindow().size();
            marketScroll -= (int) Math.signum(scrollY);
            clampMarketScroll(size);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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
        if (button == 0 && tab == 0 && inMarketList(localX, localY)) {
            List<String[]> list = marketWindow();
            int idx = marketScroll + (int) ((localY - LIST_Y) / ROW_H);
            if (idx >= 0 && idx < list.size()) {
                selectedMarketId = list.get(idx)[0];
                selectedMarketName = list.get(idx)[1];
                PacketDistributor.sendToServer(new ReceivingBoxActionPayload(menu.pos(), selectedMarketName, "", "SELECT_MARKET"));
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
