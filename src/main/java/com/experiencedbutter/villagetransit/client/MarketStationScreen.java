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

    private static final int W = 320, H = 190;
    private static final int TAB_X = 6, TAB_W = 54, TAB_H = 22, TAB_Y = 26;
    private static final int LIST_X = 68, LIST_Y = 46, LIST_W = 242, ROW_H = 16, VISIBLE_ROWS = 7;
    private static final String[] TAB_KEYS = {
            "gui.create_village_transit.market_station.tab_trade",
            "gui.create_village_transit.market_station.tab_market",
            "gui.create_village_transit.market_station.tab_org",
            "gui.create_village_transit.market_station.tab_create",
            "gui.create_village_transit.market_station.tab_auto"};

    private MarketStationDataPayload data;
    private int tab;
    private int scroll;
    private String selectedRow = "";
    private final String[] searchTexts = new String[5];
    private net.minecraft.world.item.ItemStack orderGhostStack = net.minecraft.world.item.ItemStack.EMPTY;
    private String orderNameText = "";
    private EditBox searchBox;
    private Button acceptButton;
    private Button cancelButton;
    private Button createButton;
    private Button manageOrgButton;
    private EditBox orderItemBox;
    private EditBox orderCountBox;
    private EditBox orderGoodsBox;
    private EditBox orderFreightBox;
    private EditBox orderAddressBox;
    private EditBox orderPriceBox;
    private Button publishOrderButton;
    private Button configRenameButton;
    private Button configItemButton;
    private Button configPriceButton;
    private Button configDeleteButton;
    private int left, top;

    public MarketStationScreen(MarketStationDataPayload data) {
        super(Component.translatable("block.create_village_transit.market_station"));
        this.data = data;
    }

    public BlockPos pos() {
        return data.pos();
    }

    public void update(MarketStationDataPayload newData) {
        this.data = newData;
    }

    @Override
    protected void init() {
        super.init();
        this.left = (this.width - W) / 2;
        this.top = (this.height - H) / 2;
        searchBox = new EditBox(this.font, left + LIST_X, top + 24, LIST_W - 82, 14,
                Component.translatable("gui.create_village_transit.market_station.search"));
        searchBox.setHint(Component.translatable("gui.create_village_transit.market_station.search_hint"));
        searchBox.setResponder(s -> { scroll = 0; });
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
        orderPriceBox.setHint(Component.literal("单价(分)，留空自动"));
        addRenderableWidget(orderPriceBox);
        orderAddressBox = new EditBox(this.font, left + LIST_X + 100, top + 56, 100, 14, Component.literal("address"));
        orderAddressBox.setHint(Component.literal("配送地址（市场后缀）"));
        addRenderableWidget(orderAddressBox);
        publishOrderButton = addRenderableWidget(Button.builder(
                        Component.literal("发布订单"), b -> publishOrder())
                .bounds(left + LIST_X, top + 76, 100, 16).build());
        manageOrgButton = addRenderableWidget(Button.builder(Component.literal("管理组织"), b ->
                        PacketDistributor.sendToServer(new OrgActionPayload("open", "", "")))
                .bounds(left + LIST_X + 148, top + 162, 94, 16).build());
        configRenameButton = addRenderableWidget(Button.builder(Component.literal("改名"), b -> configAction("config_rename", true))
                .bounds(left + LIST_X, top + 158, 56, 16).build());
        configItemButton = addRenderableWidget(Button.builder(Component.literal("编辑货物"), b -> configAction("config_item", true))
                .bounds(left + LIST_X + 60, top + 158, 56, 16).build());
        configPriceButton = addRenderableWidget(Button.builder(Component.literal("最低价格"), b -> configAction("config_price", true))
                .bounds(left + LIST_X + 120, top + 158, 56, 16).build());
        configDeleteButton = addRenderableWidget(Button.builder(Component.literal("删除"), b -> configAction("config_delete", false))
                .bounds(left + LIST_X + 180, top + 158, 56, 16).build());
        acceptButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.market_station.accept"), b -> orderAction("order_accept"))
                .bounds(left + 68, top + H - 24, 90, 16).build());
        cancelButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_village_transit.market_station.cancel"), b -> orderAction("order_cancel"))
                .bounds(left + 164, top + H - 24, 90, 16).build());
        updateVisibility();
    }

    private void setTab(int newTab) {
        if (searchBox != null && tab < searchTexts.length) {
            searchTexts[tab] = searchBox.getValue();
        }
        this.tab = Math.floorMod(newTab, TAB_KEYS.length);
        if (searchBox != null) {
            searchBox.setValue(searchTexts[tab] == null ? "" : searchTexts[tab]);
        }
        this.scroll = 0;
        this.selectedRow = "";
        updateVisibility();
    }

    private void updateVisibility() {
        if (searchBox == null) return;
        searchBox.setVisible(tab != 0);
        boolean listTab = tab == 1 || tab == 2 || tab == 4;
        searchBox.setVisible(listTab);
        createButton.visible = listTab;
        createButton.setMessage(Component.translatable(tab == 1
                ? "gui.create_village_transit.market_station.create_market"
                : tab == 2 ? "gui.create_village_transit.market_station.create_org" : "gui.create_village_transit.market_station.add_config"));
        acceptButton.visible = tab == 0 && bound();
        cancelButton.visible = tab == 0 && bound();
        manageOrgButton.visible = tab == 2 && !data.orgId().isBlank();
        boolean configTab = tab == 4;
        if (configRenameButton != null) {
            configRenameButton.visible = configTab;
            configItemButton.visible = configTab;
            configPriceButton.visible = configTab;
            configDeleteButton.visible = configTab;
        }
        boolean orderTab = tab == 3 && !data.marketId().isBlank();
        if (orderItemBox != null) {
            orderItemBox.setVisible(orderTab);
            orderCountBox.setVisible(orderTab);
            orderAddressBox.setVisible(orderTab);
            orderPriceBox.setVisible(orderTab);
            publishOrderButton.visible = orderTab;
        }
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

    private void configAction(String op, boolean withText) {
        if (selectedRow.isBlank()) return;
        String value = withText ? selectedRow + "|" + (searchBox == null ? "" : searchBox.getValue().trim()) : selectedRow;
        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), op, value));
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

    public net.minecraft.client.renderer.Rect2i ghostSlotArea() {
        return new net.minecraft.client.renderer.Rect2i(left + LIST_X, top + 34, 18, 18);
    }

    public void acceptJeiStack(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty() || orderItemBox == null) return;
        var rl = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        orderItemBox.setValue(rl.toString());
        orderItemBox.setFocused(false);
        updateGhostItem();
    }

    private List<String[]> rows() {
        String raw = switch (tab) {
            case 1 -> data.marketsList();
            case 2 -> data.orgsList();
            case 4 -> data.configsList();
            default -> data.ordersList();
        };
        String filter = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<String[]> out = new ArrayList<>();
        for (String line : raw.split("\\n")) {
            if (line.isBlank()) continue;
            String[] parts = line.split("\\|", -1);
            if (tab == 4) {
                String label = parts.length >= 4
                        ? parts[1] + "  [" + parts[2] + " >= " + parts[3] + "分]  #" + parts[0].substring(0, Math.min(8, parts[0].length()))
                        : parts[0];
                if (!filter.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(filter)) continue;
                out.add(new String[]{parts[0], label});
            } else if (tab == 0) {
                // order line: id|status|seller|addresses
                String label = parts[0] + "  [" + (parts.length > 1 ? parts[1] : "") + "]";
                if (!filter.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(filter)) continue;
                out.add(new String[]{parts[0], label});
            } else {
                String label = parts.length > 1 ? parts[1] + "  (" + parts[0] + ")" : parts[0];
                if (!filter.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(filter)) continue;
                out.add(new String[]{parts[0], label});
            }
        }
        return out;
    }

    private String currentBinding() {
        return tab == 1 ? data.marketId() : tab == 2 ? data.orgId() : tab == 4 ? selectedRow : "";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Panel
        g.fill(left, top, left + W, top + H, 0xFF1E2228);
        g.fill(left, top, left + W, top + 18, 0xFF2B3038);
        g.fill(left, top, left + W, top + 1, 0xFFC9A227);
        g.fill(left, top + H - 1, left + W, top + H, 0xFFC9A227);
        g.fill(left, top, left + 1, top + H, 0xFFC9A227);
        g.fill(left + W - 1, top, left + W, top + H, 0xFFC9A227);
        g.fill(left, top + 18, left + 62, top + H, 0xFF262B33);
        g.drawString(this.font, this.title, left + 8, top + 5, 0xFFE8E8E8, false);
        for (int i = 0; i < TAB_KEYS.length; i++) {
            int y = top + TAB_Y + i * (TAB_H + 4);
            g.fill(left + TAB_X, y, left + TAB_X + TAB_W, y + TAB_H, i == tab ? 0xFF3E4754 : 0xFF2F353E);
            if (i == tab) g.fill(left + TAB_X, y, left + TAB_X + 2, y + TAB_H, 0xFFC9A227);
            Component label = Component.translatable(TAB_KEYS[i]);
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
            drawRows(g, mouseX, mouseY);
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
                g.drawString(this.font, Component.literal("单价留空 = 金融系统自动判定；填写数字 = 按该数字收购（分）"),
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
        String hint = tab == 4 ? "点选配置行；搜索框文本用于改名/编辑货物/最低价格"
                : tab == 3 ? "填写后点击「发布订单」"
                : tab == 0 ? "点击订单后使用下方按钮"
                : "顶部搜索；点击行即选中绑定（只能绑定一个，重新点击其它行会替换）";
        g.drawString(this.font, hint, left + LIST_X, top + H - 12, 0xFF9A9A9A, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawRows(GuiGraphics g, int mouseX, int mouseY) {
        List<String[]> list = rows();
        int maxScroll = Math.max(0, list.size() - VISIBLE_ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        String current = currentBinding();
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int idx = scroll + i;
            if (idx >= list.size()) break;
            String[] row = list.get(idx);
            int y = top + LIST_Y + i * ROW_H;
            boolean hover = mouseX >= left + LIST_X && mouseX <= left + LIST_X + LIST_W
                    && mouseY >= y && mouseY <= y + ROW_H;
            g.fill(left + LIST_X, y, left + LIST_X + LIST_W, y + ROW_H - 1,
                    hover ? 0xFF3A4350 : (idx % 2 == 0 ? 0xFF262D36 : 0xFF2B323C));
            boolean checked = (tab == 0 || tab == 4) ? row[0].equals(selectedRow) : row[0].equals(current);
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double lx = mouseX - left, ly = mouseY - top;
        if (button == 0 && lx >= TAB_X && lx <= TAB_X + TAB_W) {
            for (int i = 0; i < TAB_KEYS.length; i++) {
                int y = TAB_Y + i * (TAB_H + 4);
                if (ly >= y && ly <= y + TAB_H) {
                    setTab(i);
                    return true;
                }
            }
        }
        if (button == 0 && ((tab == 0 && bound()) || tab == 1 || tab == 2 || tab == 4)) {
            if (lx >= LIST_X && lx <= LIST_X + LIST_W && ly >= LIST_Y
                    && ly <= LIST_Y + VISIBLE_ROWS * ROW_H) {
                int rowIdx = scroll + (int) ((ly - LIST_Y) / ROW_H);
                List<String[]> list = rows();
                if (rowIdx >= 0 && rowIdx < list.size()) {
                    String id = list.get(rowIdx)[0];
                    if (tab == 1) {
                        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), "bind_market", id));
                    } else if (tab == 2) {
                        PacketDistributor.sendToServer(new MarketStationActionPayload(data.pos(), "bind_org", id));
                    } else {
                        selectedRow = id;
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if ((tab == 0 && bound()) || tab == 1 || tab == 2 || tab == 4) {
            int max = Math.max(0, rows().size() - VISIBLE_ROWS);
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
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
