package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.MarketStationActionPayload;
import com.experiencedbutter.villagetransit.network.MarketStationDataPayload;
import com.experiencedbutter.villagetransit.network.OrgActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Trade station GUI: tabs for Trade (default), Market and Organization. Market/Organization tabs
 * use a top search box and a scrollable checkbox list (single selection = bind immediately).
 */
public class MarketStationScreen extends Screen {

    private static final int W = 320, H = 210;
    private static final int TAB_X = 6, TAB_W = 54, TAB_H = 22, TAB_Y = 26;
    private static final int LIST_X = 68, LIST_Y = 46, LIST_W = 242, ROW_H = 16, VISIBLE_ROWS = 7;
    private static final int ORDER_ROWS = 2, ORDER_H = 64, AUTO_ROWS = 5, AUTO_H = 20;
    private static final int CONFIG_ACTION_X = 112;
    private static final String[] CONFIG_ACTION_LABELS = {"改名", "货物", "价格", "删"};
    private static final int[] CONFIG_ACTION_WIDTHS = {30, 30, 30, 24};
    private static final Component[] TAB_LABELS = {
            Component.translatable("gui.create_village_transit.market_station.tab_trade"),
            Component.translatable("gui.create_village_transit.market_station.tab_market"),
            Component.translatable("gui.create_village_transit.market_station.tab_org"),
            Component.translatable("gui.create_village_transit.market_station.tab_create"),
            Component.translatable("gui.create_village_transit.market_station.tab_auto")};

    private MarketStationDataPayload data;
    private int tab;
    private int scroll;
    private String selectedRow = "";
    private final String[] searchTexts = new String[TAB_LABELS.length];
    private net.minecraft.world.item.ItemStack orderGhostStack = net.minecraft.world.item.ItemStack.EMPTY;
    private String orderNameText = "";
    private EditBox searchBox;
    private Button acceptButton;
    private Button cancelButton;
    private Button cancelAcceptButton;
    private Button reissueButton;
    private Button stockAllButton;
    private boolean acceptAllStocked;
    private Button createButton;
    private Button manageOrgButton;
    private EditBox orderItemBox;
    private EditBox orderCountBox;
    private EditBox orderGoodsBox;
    private EditBox orderFreightBox;
    private EditBox orderAddressBox;
    private EditBox orderPriceBox;
    private Button publishOrderButton;
    private EditBox configEditBox;
    private Button configConfirmButton;
    private String editingUuid = "";
    private String editingOp = "";
    private net.minecraft.world.item.ItemStack configHoverStack = net.minecraft.world.item.ItemStack.EMPTY;
    private net.minecraft.world.item.ItemStack tradeHoverStack = net.minecraft.world.item.ItemStack.EMPTY;
    private int left, top;
    // Parsed rows are reused across render/updateButtonStates calls. The server payload is
    // immutable between updates, and the search text/tab are the only local inputs.
    private int cachedRowsTab = -1;
    private String cachedRowsSource = "";
    private String cachedRowsFilter = "";
    private List<String[]> cachedRows = List.of();
    // Both rendering and price editing use the same Locale.ROOT price for this snapshot.
    private record AutoRow(String id, String name, String itemId, String price, boolean enabled, String label) {}
    private String cachedAutoRowsSource = "";
    private String cachedAutoRowsFilter = "";
    private List<AutoRow> cachedAutoRows = List.of();
    // Config item IDs are stable for a payload; reuse the ItemStack while rendering each frame.
    private final java.util.Map<String, net.minecraft.world.item.ItemStack> cachedConfigStacks = new java.util.HashMap<>();

    public MarketStationScreen(MarketStationDataPayload data) {
        super(Component.translatable("block.create_village_transit.market_station"));
        this.data = data;
    }

    public BlockPos pos() {
        return data.pos();
    }

    public void update(MarketStationDataPayload newData) {
        // Snapshot and filter are already part of each row cache key.
        if (!newData.configsList().equals(data.configsList())) {
            if (tab == 4) scroll = 0;
            cachedConfigStacks.clear();
            if (!editingUuid.isBlank() && newData.configsList().lines().noneMatch(s -> s.startsWith(editingUuid + "|"))) {
                editingUuid = "";
                editingOp = "";
                if (configEditBox != null) configEditBox.setFocused(false);
            }
        }
        this.data = newData;
        if (tab == 0 && !selectedRow.isBlank() && selectedOrderRow() == null) selectedRow = "";
        updateVisibility();
    }

    private void refreshStockOption() {
        boolean enabled = false;
        for (String line : data.configsList().split("\n")) {
            if (line.startsWith("option|")) {
                enabled = line.substring("option|".length()).trim().equalsIgnoreCase("true");
                break;
            }
        }
        acceptAllStocked = enabled;
        if (stockAllButton != null) {
            stockAllButton.setMessage(Component.literal("自动接收所有有库存订单: " + (acceptAllStocked ? "开" : "关")));
        }
    }

    private String[] selectedOrderRow() {
        if (tab != 0 || selectedRow.isBlank()) return null;
        for (String[] row : rows()) {
            if (row.length >= 7 && row[0].equals(selectedRow)) return row;
        }
        return null;
    }

    private void updateButtonStates() {
        if (acceptButton == null || cancelButton == null || cancelAcceptButton == null
                || reissueButton == null) return;
        String[] row = selectedOrderRow();
        boolean open = row != null && "OPEN".equals(row[1]);
        acceptButton.active = tab == 0 && bound() && open;
        boolean ownOrgOrder = row != null && row[2].equals("organization:" + data.orgId())
                && !data.orgId().isBlank();
        boolean editable = row != null && !"COMPLETED".equals(row[1]) && !"CANCELLED".equals(row[1]);
        cancelButton.active = tab == 0 && bound() && ownOrgOrder && editable;
        boolean acceptedByUs = row != null && row.length >= 9
                && row[7].equals(data.orgId()) && !data.orgId().isBlank()
                && "organization".equals(row[8])
                && ("LOCKED".equals(row[1]) || "PARTIAL".equals(row[1]));
        cancelAcceptButton.active = tab == 0 && bound() && acceptedByUs;
        reissueButton.active = tab == 0 && bound() && acceptedByUs;
    }

    @Override
    protected void init() {
        super.init();
        // Left-align the panel, leaving the right side free for JEI's item list overlay.
        this.left = 4;
        this.top = Math.max(4, (this.height - H) / 2);
        searchBox = new EditBox(this.font, left + LIST_X, top + 24, LIST_W - 82, 14,
                Component.translatable("gui.create_village_transit.market_station.search"));
        searchBox.setHint(Component.translatable("gui.create_village_transit.market_station.search_hint"));
        searchBox.setValue(searchTexts[tab] == null ? "" : searchTexts[tab]);
        searchBox.setResponder(s -> {
            searchTexts[tab] = s;
            scroll = 0;
            if (tab == 0) updateButtonStates();
        });
        addRenderableWidget(searchBox);
        createButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.market_station.create_market"),
                        b -> createFromSearch())
                .bounds(left + LIST_X + LIST_W - 78, top + 23, 78, 15).build());
        orderItemBox = new EditBox(this.font, left + LIST_X + 20, top + 36, 124, 14,
                Component.literal("item"));
        orderItemBox.setHint(Component.literal("物品 ID (minecraft:bread)"));
        orderItemBox.setResponder(s -> updateGhostItem());
        addRenderableWidget(orderItemBox);
        orderCountBox = new EditBox(this.font, left + LIST_X + 148, top + 36, 46, 14, Component.literal("count"));
        orderCountBox.setValue("1");
        addRenderableWidget(orderCountBox);
        orderPriceBox = new EditBox(this.font, left + LIST_X, top + 56, 96, 14, Component.literal("price"));
        orderPriceBox.setHint(Component.literal("单价(铜币)，留空自动"));
        addRenderableWidget(orderPriceBox);
        orderAddressBox = new EditBox(this.font, left + LIST_X + 100, top + 56, 100, 14, Component.literal("address"));
        orderAddressBox.setHint(Component.literal("配送地址（市场后缀）"));
        addRenderableWidget(orderAddressBox);
        publishOrderButton = addRenderableWidget(Button.builder(
                        Component.literal("发布订单"), b -> publishOrder())
                .bounds(left + LIST_X, top + 76, 100, 16).build());
        manageOrgButton = addRenderableWidget(Button.builder(Component.literal("管理组织"), b ->
                        PacketDistributor.sendToServer(new OrgActionPayload("open", data.orgId(), "", false)))
                .bounds(left + LIST_X + 148, top + 162, 94, 16).build());
        configEditBox = new EditBox(this.font, left + LIST_X + 22, top + 152, 128, 14, Component.literal("edit"));
        addRenderableWidget(configEditBox);
        configConfirmButton = addRenderableWidget(Button.builder(Component.literal("确定"), b -> confirmEdit())
                .bounds(left + LIST_X + 154, top + 151, 60, 16).build());
        configEditBox.setVisible(false);
        configConfirmButton.visible = false;
        acceptButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.market_station.accept"), b -> orderAction("order_accept"))
                .bounds(left + LIST_X, top + H - 24, 56, 16).build());
        cancelButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.market_station.cancel"), b -> orderAction("order_cancel"))
                .bounds(left + LIST_X + 58, top + H - 24, 58, 16).build());
        cancelAcceptButton = addRenderableWidget(Button.builder(Component.literal("取消接单"), b -> orderAction("order_cancel_accept"))
                .bounds(left + LIST_X + 118, top + H - 24, 58, 16).build());
        reissueButton = addRenderableWidget(Button.builder(Component.literal("货物补发"), b -> orderAction("order_reissue_goods"))
                .bounds(left + LIST_X + 178, top + H - 24, 62, 16).build());
        stockAllButton = addRenderableWidget(Button.builder(Component.literal("自动接收所有有库存订单: 关"), b ->
                        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(),
                                "auto_accept_stock_toggle", "")))
                .bounds(left + LIST_X, top + 168, LIST_W, 16).build());
        stockAllButton.visible = false;
        updateVisibility();
    }

    private void setTab(int newTab) {
        if (searchBox != null && tab < searchTexts.length) {
            searchTexts[tab] = searchBox.getValue();
        }
        this.tab = Math.floorMod(newTab, TAB_LABELS.length);
        if (searchBox != null) {
            searchBox.setValue(searchTexts[tab] == null ? "" : searchTexts[tab]);
        }
        this.scroll = 0;
        this.selectedRow = "";
        updateVisibility();
    }

    private void updateVisibility() {
        if (searchBox == null) return;
        boolean listTab = tab == 0 || tab == 1 || tab == 2 || tab == 4;
        searchBox.setVisible(listTab);
        createButton.visible = tab == 1 || tab == 2 || tab == 4;
        createButton.setMessage(Component.translatable(tab == 1
                ? "gui.create_village_transit.market_station.create_market"
                : tab == 2 ? "gui.create_village_transit.market_station.create_org" : "gui.create_village_transit.market_station.add_config"));
        acceptButton.visible = tab == 0 && bound();
        cancelButton.visible = tab == 0 && bound();
        cancelAcceptButton.visible = tab == 0 && bound();
        reissueButton.visible = tab == 0 && bound();
        stockAllButton.visible = tab == 4;
        refreshStockOption();
        manageOrgButton.visible = tab == 2 && !data.orgId().isBlank();
        boolean editing = tab == 4 && !editingUuid.isBlank();
        if (configEditBox != null) {
            configEditBox.setVisible(editing);
            configConfirmButton.visible = editing;
        }
        if (searchBox != null) {
            searchBox.setHint(Component.literal(tab == 4 ? "搜索配置 / 输入新配置名称"
                    : tab == 0 ? "搜索订单物品（中/英文）" : "搜索市场 / 组织"));
        }
        boolean orderTab = tab == 3 && !data.marketId().isBlank();
        if (orderItemBox != null) {
            orderItemBox.setVisible(orderTab);
            orderCountBox.setVisible(orderTab);
            orderAddressBox.setVisible(orderTab);
            orderPriceBox.setVisible(orderTab);
            publishOrderButton.visible = orderTab;
        }
        updateButtonStates();
    }

    private boolean bound() {
        return !data.marketId().isBlank() && !data.orgId().isBlank();
    }

    private void orderAction(String op) {
        if (selectedRow.isBlank()) return;
        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), op, selectedRow));
    }

    private void createFromSearch() {
        if (searchBox == null) return;
        String name = searchBox.getValue().trim();
        if (name.isEmpty()) return;
        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(),
                tab == 1 ? "create_market" : tab == 2 ? "create_org" : "config_create", name));
    }

    private void openEditor(String op, String uuid, String currentValue) {
        editingUuid = uuid;
        editingOp = op;
        configEditBox.setValue(currentValue == null ? "" : currentValue);
        configEditBox.setHint(Component.literal(op.equals("config_rename") ? "新名称"
                : op.equals("config_item") ? "物品 ID（如 minecraft:bread）" : "最低价格（铜币/件）"));
        this.setFocused(configEditBox);
        configEditBox.setFocused(true);
        configEditBox.setCursorPosition(configEditBox.getValue().length());
        configEditBox.setHighlightPos(configEditBox.getValue().length());
        if (configConfirmButton != null) configConfirmButton.setFocused(false);
        updateVisibility();
    }

    private void confirmEdit() {
        if (editingUuid.isBlank() || editingOp.isBlank()) return;
        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), editingOp,
                editingUuid + "|" + configEditBox.getValue().trim()));
        editingUuid = "";
        editingOp = "";
        configEditBox.setFocused(false);
        updateVisibility();
    }

    private void publishOrder() {
        if (orderItemBox == null) return;
        String value = String.join("|", orderItemBox.getValue().trim(), orderCountBox.getValue().trim(),
                orderAddressBox.getValue().trim(),
                "player-" + (net.minecraft.client.Minecraft.getInstance().player == null ? "unknown"
                        : net.minecraft.client.Minecraft.getInstance().player.getGameProfile().getName()),
                orderPriceBox == null ? "" : orderPriceBox.getValue().trim());
        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), "create_order", value));
    }

    private void updateGhostItem() {
        String id = orderItemBox == null ? "" : orderItemBox.getValue().trim();
        orderGhostStack = net.minecraft.world.item.ItemStack.EMPTY;
        orderNameText = "";
        if (id.isEmpty()) return;
        var rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (rl == null) rl = net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + id);
        if (rl == null) return;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
        if (item == net.minecraft.world.item.Items.AIR) return;
        orderGhostStack = new net.minecraft.world.item.ItemStack(item);
        orderNameText = orderGhostStack.getHoverName().getString();
    }

    public boolean isOrderTab() {
        return tab == 3;
    }

    public int guiLeft() { return left; }
    public int guiTop() { return top; }
    public int guiWidth() { return W; }
    public int guiHeight() { return H; }

    public net.minecraft.client.renderer.Rect2i ghostSlotArea() {
        return new net.minecraft.client.renderer.Rect2i(left + LIST_X, top + 34, 18, 18);
    }

    public void acceptJeiStack(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        var rl = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (isEditingConfigItem() && configEditBox != null) {
            configEditBox.setValue(rl.toString());
            configEditBox.setCursorPosition(configEditBox.getValue().length());
            configEditBox.setHighlightPos(configEditBox.getValue().length());
            return;
        }
        if (orderItemBox == null) return;
        orderItemBox.setValue(rl.toString());
        orderItemBox.setFocused(false);
        updateGhostItem();
    }

    public boolean isEditingConfigItem() {
        return tab == 4 && !editingUuid.isBlank() && "config_item".equals(editingOp);
    }

    public net.minecraft.client.renderer.Rect2i configGhostSlotArea() {
        return new net.minecraft.client.renderer.Rect2i(left + LIST_X, top + 150, 18, 18);
    }

    private List<String[]> rows() {
        if (tab != 0 && tab != 1 && tab != 2) return List.of();
        refreshItemLanguage();
        String source = switch (tab) {
            case 1 -> data.marketsList();
            case 2 -> data.orgsList();
            default -> data.ordersList();
        };
        String filter = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        if (tab == cachedRowsTab && java.util.Objects.equals(source, cachedRowsSource)
                && filter.equals(cachedRowsFilter)) {
            return cachedRows;
        }
        String raw = tab == 0 ? data.ordersText() : source;
        List<String[]> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (line.isBlank()) continue;
            String[] parts = line.split("\\|", -1);
            if (parts[0].isBlank()) continue;
            if (tab == 0) {
                // id|status|buyer|seller|items|goods|freight|markets|address|boxPos|
                // buyerKind|buyerId|buyerLabel|sellerKind|sellerId|sellerLabel
                if (parts.length < 16) continue;
                if ("COMPLETED".equals(parts[1]) || "CANCELLED".equals(parts[1])
                        || "EXPIRED".equals(parts[1])) continue;
                String line1 = "下单方: " + parts[12] + " [" + parts[1] + "]";
                String line2 = "物品: " + localizedItems(parts[4]);
                String line3;
                try {
                    line3 = "货款" + formatCoins(Long.parseLong(parts[5]))
                            + "+运费" + formatCoins(Long.parseLong(parts[6])) + " | 市场:" + parts[7]
                            + " | 箱:" + parts[9];
                } catch (NumberFormatException invalidAmount) {
                    continue;
                }
                String sellerLine = parts[13].equals("-") ? "" : "接单方: " + parts[15];
                if (!filter.isEmpty()) {
                    String all = (line1 + " " + line2 + " " + line3 + " " + sellerLine).toLowerCase(Locale.ROOT);
                    if (!all.contains(filter) && !matchesItemName(parts[4], filter)) continue;
                }
                out.add(new String[]{parts[0], parts[1], parts[2], parts[4], line1, line2, line3,
                        parts[14], parts[13], sellerLine});
            } else {
                String label = parts.length > 1 ? parts[1] + "  (" + parts[0] + ")" : parts[0];
                if (!filter.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(filter)) continue;
                out.add(new String[]{parts[0], label});
            }
        }
        cachedRowsTab = tab;
        cachedRowsSource = source;
        cachedRowsFilter = filter;
        cachedRows = List.copyOf(out);
        return cachedRows;
    }

    private void invalidateRowsCache() {
        cachedRowsTab = -1;
        cachedRowsSource = "";
        cachedRowsFilter = "";
        cachedRows = List.of();
        cachedAutoRowsSource = "";
        cachedAutoRowsFilter = "";
        cachedAutoRows = List.of();
        cachedConfigStacks.clear();
    }

    private void clampScroll(int size, int visible) {
        scroll = Math.max(0, Math.min(scroll, size - visible));
    }

    // As in TradeStationScreen, resource reload installs a new Language even for the same locale.
    private boolean refreshItemLanguage() {
        var language = net.minecraft.locale.Language.getInstance();
        if (itemLanguage == language) return false;
        itemLanguage = language;
        englishItemNames.clear();
        cachedRowsTab = -1;
        cachedRows = List.of();
        if (tab == 0) scroll = 0;
        if (!orderGhostStack.isEmpty()) orderNameText = orderGhostStack.getHoverName().getString();
        return true;
    }

    private String currentBinding() {
        return tab == 1 ? data.marketId() : tab == 2 ? data.orgId() : tab == 4 ? selectedRow : "";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (refreshItemLanguage()) updateButtonStates();
        configHoverStack = net.minecraft.world.item.ItemStack.EMPTY;
        tradeHoverStack = net.minecraft.world.item.ItemStack.EMPTY;
        // Panel
        g.fill(left, top, left + W, top + H, 0xFF1E2228);
        g.fill(left, top, left + W, top + 18, 0xFF2B3038);
        g.fill(left, top, left + W, top + 1, 0xFFC9A227);
        g.fill(left, top + H - 1, left + W, top + H, 0xFFC9A227);
        g.fill(left, top, left + 1, top + H, 0xFFC9A227);
        g.fill(left + W - 1, top, left + W, top + H, 0xFFC9A227);
        g.fill(left, top + 18, left + 62, top + H, 0xFF262B33);
        g.drawString(this.font, this.title, left + 8, top + 5, 0xFFE8E8E8, false);
        for (int i = 0; i < TAB_LABELS.length; i++) {
            int y = top + TAB_Y + i * (TAB_H + 4);
            g.fill(left + TAB_X, y, left + TAB_X + TAB_W, y + TAB_H, i == tab ? 0xFF3E4754 : 0xFF2F353E);
            if (i == tab) g.fill(left + TAB_X, y, left + TAB_X + 2, y + TAB_H, 0xFFC9A227);
            Component label = TAB_LABELS[i];
            g.drawString(this.font, label, left + TAB_X + (TAB_W - this.font.width(label)) / 2, y + 7,
                    i == tab ? 0xFFFFFFFF : 0xFF9A9A9A, false);
        }
        // Current binding header
        String bind = switch (tab) {
            case 1 -> "市场: " + (data.marketId().isBlank() ? "未绑定" : data.marketName());
            case 2 -> "组织: " + (data.orgId().isBlank() ? "未绑定" : data.orgName());
            case 3 -> "下单  市场: " + (data.marketId().isBlank() ? "未绑定" : data.marketName());
            case 4 -> "自动接单配置（搜索框输入名称 / 物品 ID / 最低价）";
            default -> "市场: " + (data.marketId().isBlank() ? "未绑定" : data.marketName())
                    + "   组织: " + (data.orgId().isBlank() ? "未绑定" : data.orgName());
        };
        g.drawString(this.font, bind, left + LIST_X, top + 9, 0xFFE0B76A, false);
        if (tab == 4) {
            drawConfigRows(g, mouseX, mouseY);
        } else if (tab == 3) {
            if (data.marketId().isBlank()) {
                g.drawCenteredString(this.font, Component.literal("请先在「市场」标签页绑定市场"),
                        left + W / 2 + 20, top + 80, 0xFFE0B76A);
            } else {
                g.drawString(this.font, orderNameText.isEmpty() ? "（在下方输入物品 ID，或从 JEI 拖入物品）" : orderNameText,
                        left + LIST_X, top + 22, orderNameText.isEmpty() ? 0xFF9A9A9A : 0xFFFFFFFF, false);
                g.fill(left + LIST_X, top + 34, left + LIST_X + 18, top + 52, 0xFF48505B);
                g.fill(left + LIST_X + 1, top + 35, left + LIST_X + 17, top + 51, 0xFF14181E);
                if (!orderGhostStack.isEmpty()) {
                    g.renderItem(orderGhostStack, left + LIST_X + 1, top + 35);
                }
                g.drawString(this.font, Component.literal("单价留空 = 金融系统自动判定；填写数字 = 按该数字收购（铜币）"),
                        left + LIST_X, top + 100, 0xFF9A9A9A, false);
                g.drawString(this.font, Component.literal("运费自动 = 货物总价 × 10% / 包裹数 × 包裹数"),
                        left + LIST_X, top + 112, 0xFF9A9A9A, false);
                g.drawString(this.font, Component.literal("发布后订单进入当前市场，等待组织接单"),
                        left + LIST_X, top + 124, 0xFF9A9A9A, false);
            }
        } else if (tab == 0) {
            if (!bound()) {
                g.drawCenteredString(this.font, Component.literal("请先在「市场」和「组织」标签页绑定市场和 组织"), left + W / 2 + 20, top + 70, 0xFFE0B76A);
                g.drawCenteredString(this.font, Component.literal("绑定后才能在这里接单/取消订单"), left + W / 2 + 20, top + 86, 0xFF9A9A9A);
            } else {
                drawRows(g, mouseX, mouseY);
            }
        } else {
            drawRows(g, mouseX, mouseY);
        }
        String hint = tab == 4 ? "点击方框启用/取消；行右侧按钮可直接编辑该项属性"
                : tab == 3 ? "填写后点击「发布订单」"
                : tab == 0 ? "点击订单后使用下方按钮"
                : "顶部搜索；点击行即选中绑定（只能绑定一个，重新点击其它行会替换）";
        g.drawString(this.font, hint, left + LIST_X, top + H - 12, 0xFF9A9A9A, false);
        if (tab == 4 && !editingUuid.isBlank()) {
            int sx = left + LIST_X, sy = top + 150;
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF48505B);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF14181E);
            if ("config_item".equals(editingOp) && configEditBox != null) {
                var st = stackFromId(configEditBox.getValue());
                if (!st.isEmpty()) {
                    g.renderItem(st, sx + 1, sy + 1);
                    if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                        configHoverStack = st;
                    }
                }
            }
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (!configHoverStack.isEmpty()) {
            g.renderTooltip(this.font, configHoverStack, mouseX, mouseY);
        }
        if (!tradeHoverStack.isEmpty()) {
            g.renderTooltip(this.font, tradeHoverStack, mouseX, mouseY);
        }
    }

    private void drawRows(GuiGraphics g, int mouseX, int mouseY) {
        List<String[]> list = rows();
        if (tab == 0) {
            final int rowH = ORDER_H;
            int visible = ORDER_ROWS;
            clampScroll(list.size(), visible);
            for (int i = 0; i < visible && scroll + i < list.size(); i++) {
                String[] row = list.get(scroll + i);
                int y = top + LIST_Y + i * rowH;
                boolean hover = mouseX >= left + LIST_X && mouseX < left + LIST_X + LIST_W
                        && mouseY >= y && mouseY < y + rowH;
                boolean selected = row[0].equals(selectedRow);
                g.fill(left + LIST_X, y, left + LIST_X + LIST_W, y + rowH - 2,
                        selected ? 0xFF3D5068 : (hover ? 0xFF3A4350
                                : ((scroll + i) % 2 == 0 ? 0xFF262D36 : 0xFF2B323C)));
                int bx = left + LIST_X + 3, by = y + 3;
                boolean accepted = !"OPEN".equals(row[1]) && !"CANCELLED".equals(row[1]);
                if (accepted) {
                    // Accepted / locked orders use a blue marker.
                    g.fill(bx, by, bx + 10, by + 10, 0xFF3B82F6);
                    if (selected) {
                        g.fill(bx + 2, by + 2, bx + 8, by + 8, 0xFFFFFFFF);
                    }
                } else if (selected) {
                    g.fill(bx, by, bx + 10, by + 10, 0xFF2FD27A);
                } else {
                    g.fill(bx, by, bx + 10, by + 10, 0xFF11151A);
                    g.fill(bx + 1, by + 1, bx + 9, by + 9, 0xFF1E2228);
                }
                // Read-only item slots for the required items (same item display as the order page).
                int sx = left + LIST_X + 18, sy = y + 3;
                String[] tokens = row[3].split(",");
                for (int k = 0; k < tokens.length && k < 7; k++) {
                    String token = tokens[k].trim();
                    int ix = token.lastIndexOf('x');
                    if (ix <= 0) continue;
                    var st = stackFromId(token.substring(0, ix));
                    int count = 1;
                    try {
                        count = Integer.parseInt(token.substring(ix + 1).trim());
                    } catch (NumberFormatException ignored) {
                    }
                    if (!st.isEmpty()) {
                        st = st.copy();
                        st.setCount(Math.max(1, count));
                    }
                    int px = sx + k * 20;
                    g.fill(px, sy, px + 18, sy + 18, 0xFF48505B);
                    g.fill(px + 1, sy + 1, px + 17, sy + 17, 0xFF14181E);
                    if (!st.isEmpty()) {
                        g.renderItem(st, px + 1, sy + 1);
                        g.renderItemDecorations(this.font, st, px + 1, sy + 1);
                        if (mouseX >= px && mouseX < px + 18 && mouseY >= sy && mouseY < sy + 18) {
                            tradeHoverStack = st;
                        }
                    }
                }
                g.drawString(this.font, row[4], left + LIST_X + 18, y + 23, 0xFFE8E8E8, false);
                g.drawString(this.font, row[5], left + LIST_X + 18, y + 33, 0xFFC9D4E0, false);
                g.drawString(this.font, row[6], left + LIST_X + 18, y + 43, 0xFF9FB4C8, false);
                if (row.length >= 10 && !row[9].isBlank()) {
                    g.drawString(this.font, row[9], left + LIST_X + 18, y + 53, 0xFF9ED6FF, false);
                }
            }
            return;
        }
        clampScroll(list.size(), VISIBLE_ROWS);
        String current = currentBinding();
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scroll + i;
            if (idx >= list.size()) break;
            String[] row = list.get(idx);
            int y = top + LIST_Y + i * ROW_H;
            boolean hover = mouseX >= left + LIST_X && mouseX < left + LIST_X + LIST_W
                    && mouseY >= y && mouseY < y + ROW_H;
            g.fill(left + LIST_X, y, left + LIST_X + LIST_W, y + ROW_H - 1,
                    hover ? 0xFF3A4350 : (idx % 2 == 0 ? 0xFF262D36 : 0xFF2B323C));
            boolean checked = row[0].equals(current);
            int bx = left + LIST_X + 3, by = y + 3;
            if (checked) {
                g.fill(bx, by, bx + 10, by + 10, 0xFF2FD27A);
            } else {
                g.fill(bx, by, bx + 10, by + 10, 0xFF11151A);
                g.fill(bx + 1, by + 1, bx + 9, by + 9, 0xFF1E2228);
            }
            g.drawString(this.font, row[1], left + LIST_X + 18, y + 3, 0xFFE8E8E8, false);
        }
        if (list.size() > VISIBLE_ROWS) {
            g.drawString(this.font, (scroll + 1) + "-" + Math.min(list.size(), scroll + VISIBLE_ROWS)
                    + "/" + list.size() + " (滚轮)", left + LIST_X, top + H - 12, 0xFF9A9A9A, false);
        }
    }

    private List<AutoRow> autoRows() {
        String source = data.configsList();
        String filter = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        if (filter.equals(cachedAutoRowsFilter) && source.equals(cachedAutoRowsSource)) {
            return cachedAutoRows;
        }
        List<AutoRow> out = new ArrayList<>();
        for (String line : source.split("\n")) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);
            if (p.length < 5 || p[0].isBlank() || "option".equals(p[0])
                    || !("true".equalsIgnoreCase(p[4]) || "false".equalsIgnoreCase(p[4]))) continue;
            String price;
            try {
                price = formatCoins(Long.parseLong(p[3]));
            } catch (NumberFormatException invalidPrice) {
                continue;
            }
            if (!filter.isEmpty()) {
                String label = p[1] + (p[2].isBlank() ? " [未设货物]" : " [" + p[2] + "]")
                        + " >= " + price + "铜";
                if (!(label + " " + p[0]).toLowerCase(Locale.ROOT).contains(filter)) continue;
            }
            out.add(new AutoRow(p[0], p[1], p[2], price, Boolean.parseBoolean(p[4]),
                    p[1] + "  " + price + "铜"));
        }
        cachedAutoRowsSource = source;
        cachedAutoRowsFilter = filter;
        cachedAutoRows = List.copyOf(out);
        return cachedAutoRows;
    }

    private net.minecraft.locale.Language itemLanguage = net.minecraft.locale.Language.getInstance();
    private final java.util.Map<String, String> englishItemNames = new java.util.HashMap<>();

    private boolean matchesItemName(String itemsCsv, String filter) {
        for (String token : itemsCsv.split(",")) {
            String t = token.trim();
            int ix = t.lastIndexOf('x');
            if (ix <= 0) continue;
            String id = t.substring(0, ix);
            var st = stackFromId(id);
            if (st.isEmpty()) continue;
            if (st.getHoverName().getString().toLowerCase(Locale.ROOT).contains(filter)) return true;
            if (englishItemName(id).contains(filter)) return true;
        }
        return false;
    }

    private String localizedItems(String itemsCsv) {
        StringBuilder out = new StringBuilder();
        for (String token : itemsCsv.split(",")) {
            String t = token.trim();
            int ix = t.lastIndexOf('x');
            if (ix <= 0) continue;
            String id = t.substring(0, ix);
            String count = t.substring(ix + 1).trim();
            var st = stackFromId(id);
            String name = st.isEmpty() ? id : st.getHoverName().getString();
            if (out.length() > 0) out.append(", ");
            out.append(name).append(" x").append(count);
        }
        return out.length() == 0 ? itemsCsv : out.toString();
    }

    private String englishItemName(String itemId) {
        String key = itemId.contains(":") ? itemId : "minecraft:" + itemId;
        String cached = englishItemNames.get(key);
        if (cached != null) return cached;
        String result = "";
        try {
            var rl = net.minecraft.resources.ResourceLocation.tryParse(key);
            if (rl != null) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
                if (item != null) {
                    String desc = item.getDescriptionId();
                    var res = net.minecraft.client.Minecraft.getInstance().getResourceManager()
                            .getResource(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                    rl.getNamespace(), "lang/en_us.json"));
                    if (res.isPresent()) {
                        try (var reader = res.get().openAsReader()) {
                            var obj = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                            if (obj.has(desc)) result = obj.get(desc).getAsString();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        result = result.toLowerCase(Locale.ROOT);
        englishItemNames.put(key, result);
        return result;
    }

    private static String formatCoins(long cents) {
        return cents % 10L == 0L ? String.valueOf(cents / 10L)
                : String.format(Locale.ROOT, "%.1f", cents / 10.0);
    }

    private void drawConfigRows(GuiGraphics g, int mouseX, int mouseY) {
        configHoverStack = net.minecraft.world.item.ItemStack.EMPTY;
        List<AutoRow> list = autoRows();
        clampScroll(list.size(), AUTO_ROWS);
        for (int i = 0; i < AUTO_ROWS && scroll + i < list.size(); i++) {
            AutoRow row = list.get(scroll + i);
            int y = top + LIST_Y + i * AUTO_H;
            g.fill(left + LIST_X, y, left + LIST_X + LIST_W, y + AUTO_H - 1,
                    (scroll + i) % 2 == 0 ? 0xFF262D36 : 0xFF2B323C);
            int bx = left + LIST_X + 2, by = y + 4;
            if (row.enabled()) {
                g.fill(bx, by, bx + 11, by + 11, 0xFF2FD27A);
            } else {
                g.fill(bx, by, bx + 11, by + 11, 0xFF48505B);
                g.fill(bx + 1, by + 1, bx + 10, by + 10, 0xFF14181E);
            }
            int sx = left + LIST_X + 16, sy = y + 1;
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF48505B);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF14181E);
            net.minecraft.world.item.ItemStack stack = cachedConfigStack(row.itemId());
            if (!stack.isEmpty()) {
                g.renderItem(stack, sx + 1, sy + 1);
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                    configHoverStack = stack;
                }
            }
            g.drawString(font, row.label(), left + LIST_X + 38, y + 6, 0xFFE8E8E8, false);
            int x = left + LIST_X + CONFIG_ACTION_X;
            for (int k = 0; k < CONFIG_ACTION_WIDTHS.length; k++) {
                boolean hover = mouseX >= x && mouseX < x + CONFIG_ACTION_WIDTHS[k] && mouseY >= y + 3 && mouseY < y + 17;
                g.fill(x, y + 3, x + CONFIG_ACTION_WIDTHS[k], y + 17, hover ? 0xFF4A5563 : 0xFF3E4754);
                g.drawString(font, CONFIG_ACTION_LABELS[k], x + 2, y + 6, 0xFFFFFFFF, false);
                x += CONFIG_ACTION_WIDTHS[k] + 1;
            }
        }
    }

    private static net.minecraft.world.item.ItemStack stackFromId(String id) {
        if (id == null || id.isBlank()) return net.minecraft.world.item.ItemStack.EMPTY;
        var rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (rl == null) rl = net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + id);
        if (rl == null) return net.minecraft.world.item.ItemStack.EMPTY;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
        return item == net.minecraft.world.item.Items.AIR ? net.minecraft.world.item.ItemStack.EMPTY
                : new net.minecraft.world.item.ItemStack(item);
    }

    private net.minecraft.world.item.ItemStack cachedConfigStack(String id) {
        if (id == null || id.isBlank()) return net.minecraft.world.item.ItemStack.EMPTY;
        return cachedConfigStacks.computeIfAbsent(id, MarketStationScreen::stackFromId);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double lx = mouseX - left, ly = mouseY - top;
        if (button == 0 && lx >= TAB_X && lx <= TAB_X + TAB_W) {
            for (int i = 0; i < TAB_LABELS.length; i++) {
                int y = TAB_Y + i * (TAB_H + 4);
                if (ly >= y && ly <= y + TAB_H) {
                    setTab(i);
                    return true;
                }
            }
        }
        if (button == 0 && lx >= LIST_X && lx < LIST_X + LIST_W && ly >= LIST_Y) {
            double dy = ly - LIST_Y;
            if (tab == 4 && dy < AUTO_ROWS * AUTO_H) {
                List<AutoRow> list = autoRows();
                clampScroll(list.size(), AUTO_ROWS);
                int idx = scroll + (int) (dy / AUTO_H);
                if (idx >= 0 && idx < list.size()) {
                    AutoRow row = list.get(idx);
                    double x = lx - LIST_X, y = dy % AUTO_H;
                    if (x >= 2 && x < 13 && y >= 4 && y < 15) {
                        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), "config_toggle", row.id()));
                        return true;
                    }
                    int start = CONFIG_ACTION_X;
                    for (int k = 0; k < CONFIG_ACTION_WIDTHS.length; k++) {
                        if (y >= 3 && y < 17 && x >= start && x < start + CONFIG_ACTION_WIDTHS[k]) {
                            switch (k) {
                                case 0 -> openEditor("config_rename", row.id(), row.name());
                                case 1 -> openEditor("config_item", row.id(), row.itemId());
                                case 2 -> openEditor("config_price", row.id(), row.price());
                                case 3 -> PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), "config_delete", row.id()));
                            }
                            return true;
                        }
                        start += CONFIG_ACTION_WIDTHS[k] + 1;
                    }
                    selectedRow = row.id();
                    return true;
                }
            } else if ((tab == 0 && bound()) || tab == 1 || tab == 2) {
                int visible = tab == 0 ? ORDER_ROWS : VISIBLE_ROWS;
                int height = tab == 0 ? ORDER_H : ROW_H;
                if (dy < visible * height) {
                    List<String[]> list = rows();
                    clampScroll(list.size(), visible);
                    int idx = scroll + (int) (dy / height);
                    if (idx >= 0 && idx < list.size()) {
                        String id = list.get(idx)[0];
                        if (tab == 0) {
                            selectedRow = id;
                            updateButtonStates();
                        } else {
                            PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(),
                                    tab == 1 ? "bind_market" : "bind_org", id));
                        }
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && ((tab == 0 && bound()) || tab == 1 || tab == 2 || tab == 4)) {
            int visible = tab == 4 ? AUTO_ROWS : tab == 0 ? ORDER_ROWS : VISIBLE_ROWS;
            int size = tab == 4 ? autoRows().size() : rows().size();
            clampScroll(size, visible);
            scroll -= (int) Math.signum(scrollY);
            clampScroll(size, visible);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No vanilla menu blur / dark mask; the dark panel is drawn directly in render().
    }
}
