package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction;
import com.experiencedbutter.villagetransit.freight.service.FreightWorldData;
import com.experiencedbutter.villagetransit.freight.state.Market;
import com.experiencedbutter.villagetransit.network.MarketStationDataPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;

import java.util.HashMap;
import java.util.Optional;
import java.util.function.Function;

/** Server side of the trade station GUI: state snapshot, market/org binding and order actions. */
public final class MarketStationService {

    private MarketStationService() {
    }

    public static MarketStationDataPayload buildData(MarketStationBlockEntity be, FreightWorldData wd,
                                                     ServerPlayer player) {
        StringBuilder markets = new StringBuilder();
        wd.state().markets().values().forEach(m -> markets.append(m.id()).append('|').append(m.name()).append('\n'));
        StringBuilder orgs = new StringBuilder();
        wd.state().organizations().values().forEach(o -> orgs.append(o.id()).append('|').append(o.name())
                .append('|').append(isMember(o, player)).append('\n'));
        StringBuilder orders = new StringBuilder();
        String marketFilter = be.marketId();
        // Name lookup scans all markets. Share hits and misses only within this snapshot,
        // keeping ID lookup separate because a market name can also be another market's ID.
        var marketsByName = new HashMap<String, Optional<Market>>();
        Function<String, Optional<Market>> lookupName = wd.state()::marketByName;
        java.util.List<com.experiencedbutter.villagetransit.freight.FreightOrder> visible = new java.util.ArrayList<>();
        for (var o : wd.state().orders().values()) {
            if (o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED
                    || o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED
                    || o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED) continue;
            if (!marketFilter.isBlank() && !o.tenderMarkets().isEmpty()) {
                boolean matches = false;
                for (String tender : o.tenderMarkets()) {
                    if (tender.equals(marketFilter) || tender.equalsIgnoreCase(be.marketName())
                            || wd.state().market(tender).map(m -> m.id().equals(marketFilter)).orElse(false)
                            || marketsByName.computeIfAbsent(tender, lookupName)
                                    .map(m -> m.id().equals(marketFilter)).orElse(false)) {
                        matches = true;
                        break;
                    }
                }
                if (!matches) continue;
            }
            visible.add(o);
        }
        visible.sort(java.util.Comparator.comparingInt(o -> orderSortRank(o, be.organizationId())));
        for (var o : visible) {
            TradeEntityRef buyer = o.buyer();
            String buyerKind = partyKind(buyer);
            TradeEntityRef seller = o.seller().orElse(null);
            orders.append(o.id()).append('|').append(o.status()).append('|')
                    .append(buyerKind).append(':').append(buyer.id()).append('|')
                    .append(seller == null ? "<open>" : seller.id()).append('|');
            boolean firstItem = true;
            for (var line : o.lines()) {
                if (!firstItem) orders.append(',');
                orders.append(line.itemId()).append('x').append(line.required());
                firstItem = false;
            }
            if (firstItem) orders.append('-');
            String address = o.deliveryAddresses().isEmpty() ? "-" : o.deliveryAddresses().iterator().next();
            String boxPos = wd.state().addresses().findActive(address)
                    .map(com.experiencedbutter.villagetransit.freight.AddressRegistry.Binding::stationId)
                    .orElse("-");
            StringBuilder orderMarkets = new StringBuilder();
            for (String marketId : o.tenderMarkets()) {
                if (orderMarkets.length() > 0) orderMarkets.append(',');
                orderMarkets.append(wd.state().market(marketId)
                        .or(() -> marketsByName.computeIfAbsent(marketId, lookupName))
                        .map(Market::name).orElse(marketId));
            }
            if (orderMarkets.length() == 0) {
                orderMarkets.append(be.marketName().isBlank() ? "-" : be.marketName());
            }
            orders.append('|').append(o.goodsTotal()).append('|').append(o.freightFee()).append('|')
                    .append(orderMarkets).append('|').append(address).append('|').append(boxPos)
                    .append('|').append(buyerKind).append('|').append(buyer.id())
                    .append('|').append(partyLabel(wd, buyer))
                    .append('|').append(seller == null ? "-" : partyKind(seller))
                    .append('|').append(seller == null ? "-" : seller.id())
                    .append('|').append(seller == null ? "-" : partyLabel(wd, seller))
                    .append('\n');
        }
        StringBuilder configs = new StringBuilder();
        configs.append("option|").append(be.acceptAllStockedOrders()).append('\n');
        be.autoAcceptConfigs().forEach(c -> configs.append(c.uuid()).append('|').append(c.name()).append('|')
                .append(c.itemId()).append('|').append(c.minUnitPrice()).append('|').append(c.enabled()).append('\n'));
        String orgName = wd.state().organization(be.organizationId()).map(o -> o.name()).orElse("");
        return new MarketStationDataPayload(be.getBlockPos(), be.marketId(), be.marketName(),
                be.organizationId(), orgName, markets.toString(), orgs.toString(), orders.toString(),
                configs.toString(), false);
    }

    private static boolean isMember(com.experiencedbutter.villagetransit.freight.TradeOrganization org,
                                    ServerPlayer player) {
        String actor = player.getGameProfile().getName();
        return actor.equals(org.leaderId()) || org.members().contains(actor);
    }

    private static String partyKind(TradeEntityRef ref) {
        return ref.kind().name().toLowerCase(java.util.Locale.ROOT);
    }

    private static String partyLabel(FreightWorldData wd, TradeEntityRef ref) {
        if (ref.isOrganization()) {
            return wd.state().organization(ref.id()).map(o -> o.name()).orElse(ref.id());
        }
        String id = ref.id();
        int at = id.indexOf('@');
        return "村庄(" + (at >= 0 ? id.substring(at + 1) : id) + ")";
    }

    /**
     * 0 accepted by our org; 1 posted by our org; 2 open other-org orders; 3 open village orders;
     * 4 accepted by other organization; 5 accepted by village.
     */
    private static int orderSortRank(com.experiencedbutter.villagetransit.freight.FreightOrder o, String orgId) {
        boolean ourOrg = orgId != null && !orgId.isBlank();
        boolean acceptedByUs = ourOrg && o.lockedOrganizationId().map(id -> id.equals(orgId)).orElse(false);
        if (acceptedByUs) return 0;
        if (ourOrg && o.buyer().isOrganization() && o.buyer().id().equals(orgId)) return 1;
        boolean open = o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.OPEN;
        if (open && o.buyer().isOrganization()) return 2;
        if (open && o.buyer().isVillage()) return 3;
        if (o.seller().isPresent() && o.seller().get().isOrganization()) return 4;
        if (o.seller().isPresent() && o.seller().get().isVillage()) return 5;
        return 4;
    }

    public static void sendData(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof MarketStationBlockEntity be)) {
            return;
        }
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        PacketDistributor.sendToPlayer(player, buildData(be, wd, player).withCompressedOrders());
    }

    /** Live GUI refresh: updates an open trade station screen without reopening a closed one. */
    public static void sendDataRefresh(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof MarketStationBlockEntity be)) {
            return;
        }
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        PacketDistributor.sendToPlayer(player,
                buildData(be, wd, player).withCompressedOrders().withRefreshOnly());
    }

    public static void handleAction(ServerPlayer player, BlockPos pos, String op, String value) {
        ServerLevel level = player.serverLevel();
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                || !(level.getBlockEntity(pos) instanceof MarketStationBlockEntity be)) {
            return;
        }
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        String actor = player.getGameProfile().getName();
        String msg;
        try {
            msg = switch (op) {
                case "bind_market" -> {
                    var market = wd.state().markets().get(value);
                    if (market == null) {
                        market = wd.state().marketByName(value).orElse(null);
                    }
                    if (market == null) {
                        yield "市场不存在: " + value;
                    }
                    be.setMarket(market.id(), market.name());
                    wd.markDirty();
                    yield "已绑定市场: " + market.name();
                }
                case "bind_org" -> {
                    var org = wd.state().organization(value).orElse(null);
                    if (org == null) {
                        yield "组织不存在: " + value;
                    }
                    if (!isMember(org, player)) {
                        yield "你必须是该组织成员才能绑定";
                    }
                    be.setOrganizationId(org.id());
                    wd.markDirty();
                    yield "已绑定组织: " + org.name();
                }
                case "order_accept" -> {
                    var org = wd.state().organization(be.organizationId()).orElse(null);
                    if (org == null || be.marketId().isBlank()) {
                        yield "请先绑定市场和组织";
                    }
                    var order = wd.state().order(value).orElse(null);
                    if (order == null) {
                        yield "订单不存在: " + value;
                    }
                    if (order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.OPEN
                            || order.lockedOrganizationId().isPresent()) {
                        yield "订单已被接取或不可接: " + order.status();
                    }
                    boolean locked;
                    try {
                        locked = order.lockOrganization(org.id(), org.snapshotWeights());
                    } catch (IllegalArgumentException e) {
                        yield "组织成员权重无效，无法接单";
                    }
                    if (!locked) {
                        yield "接单失败：订单已被接取或状态已变化";
                    }
                    var dispatch = dispatchViaStockKeeper(level, pos, order);
                    if (!dispatch.success()) {
                        order.reopenByAccepterCancel(System.currentTimeMillis());
                        yield "接单失败：" + dispatch.message();
                    }
                    wd.markDirty();
                    be.triggerFlameBurst();
                    yield "已接单: " + value + " | " + dispatch.message();
                }
                case "order_cancel" -> {
                    var order = wd.state().order(value).orElse(null);
                    if (order == null) yield "订单不存在: " + value;
                    if (!order.buyer().isOrganization() || !order.buyer().id().equals(be.organizationId())) {
                        yield "只有本组织下发的订单可以取消";
                    }
                    if (order.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED) {
                        yield "订单已取消";
                    }
                    if (order.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED) {
                        wd.settleCancelledAcceptedOrder(order, true);
                        order.cancel(System.currentTimeMillis());
                        wd.markDirty();
                        yield "已取消订单并按货物全部到达结算（货款给发货方、运费给承运方）: " + value;
                    }
                    if (!order.cancel(System.currentTimeMillis())) {
                        yield "当前状态无法取消: " + order.status();
                    }
                    wd.markDirty();
                    yield "已取消订单: " + value;
                }
                case "order_cancel_accept" -> {
                    var order = wd.state().order(value).orElse(null);
                    if (order == null) yield "订单不存在: " + value;
                    if (order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED
                            || order.lockedOrganizationId().isEmpty()
                            || !order.lockedOrganizationId().get().equals(be.organizationId())) {
                        yield "只能取消本组织已经接下的订单";
                    }
                    wd.settleCancelledAcceptedOrder(order, false);
                    if (!order.reopenByAccepterCancel(System.currentTimeMillis())) {
                        yield "取消失败：订单状态已变化";
                    }
                    wd.markDirty();
                    yield "已取消接单：赔偿货款给下单方、运费给承运方，订单回到市场等待接单: " + value;
                }
                case "order_reissue_goods" -> {
                    var order = wd.state().order(value).orElse(null);
                    if (order == null) yield "订单不存在: " + value;
                    boolean acceptedByUs = order.lockedOrganizationId().isPresent()
                            && order.lockedOrganizationId().get().equals(be.organizationId());
                    if (!acceptedByUs
                            || (order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED
                            && order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.PARTIAL)) {
                        yield "只有本组织已接下的订单可以补发货物";
                    }
                    java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
                    for (var line : order.lines()) {
                        int remaining = line.remaining();
                        if (remaining > 0) contents.merge(line.itemId(), remaining, Integer::sum);
                    }
                    if (contents.isEmpty()) {
                        yield "订单货物已全部送达，无需补发";
                    }
                    var dispatch = dispatchViaStockKeeper(level, pos, order);
                    yield dispatch.success() ? dispatch.message() : "补发失败：" + dispatch.message();
                }
                case "refresh" -> "已刷新";
                case "create_market" -> {
                    var r = wd.createMarket(actor, value);
                    yield r.success() ? "已创建市场: " + r.marketId() : "创建市场失败: " + r.reason();
                }
                case "create_org" -> {
                    String orgId = "org-" + Long.toString(System.currentTimeMillis(), 36);
                    var r = wd.createOrganization(orgId, value, actor);
                    yield r.success() ? "已创建组织: " + r.organization().name() : "创建组织失败: " + r.reason();
                }
                case "create_order" -> {
                    if (be.marketId().isBlank()) {
                        yield "请先绑定市场";
                    }
                    String[] p = value.split("\\|", -1);
                    if (p.length < 4) {
                        yield "订单参数不完整";
                    }
                    String itemId = p[0].trim();
                    int count;
                    try {
                        count = Integer.parseInt(p[1].trim());
                    } catch (NumberFormatException e) {
                        yield "数量必须是数字";
                    }
                    String address = (p.length >= 6 ? p[4] : p[2]).trim();
                    String buyerVillage = (p.length >= 6 ? p[5] : p[3]).trim();
                    if (buyerVillage.isEmpty()) {
                        buyerVillage = "player-" + actor;
                    }
                    if (itemId.isEmpty() || count <= 0 || address.isEmpty()) {
                        yield "请填写物品 ID、正数数量与配送地址";
                    }
                    var itemRl = net.minecraft.resources.ResourceLocation.tryParse(itemId);
                    if (itemRl == null) itemRl = net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + itemId);
                    if (itemRl != null) itemId = itemRl.toString();
                    var addressBinding = wd.state().addresses().findActive(address).orElse(null);
                    if (addressBinding == null && !be.marketName().isBlank()) {
                        // Allow typing just the suffix when the station is already bound to a market.
                        addressBinding = wd.state().addresses().findActive(be.marketName().trim() + "/" + address)
                                .orElse(null);
                        if (addressBinding != null) {
                            address = addressBinding.fullAddress();
                        }
                    }
                    if (addressBinding == null) {
                        yield "配送地址无效：没有找到已绑定的收货箱地址 " + address + "（请填写 市场/后缀）";
                    }
                    if (!be.marketName().isBlank()
                            && !addressBinding.market().equalsIgnoreCase(be.marketName().trim())) {
                        yield "配送地址不属于当前市场: " + address;
                    }
                    var catalog = com.experiencedbutter.villagetransit.freight.village.FreightCatalog
                            .defaultCatalog(wd.settings());
                    String manualPrice = p.length >= 5 ? p[4].trim() : "";
                    long unitPrice;
                    if (!manualPrice.isEmpty()) {
                        try {
                            long coins = Long.parseLong(manualPrice);
                            if (coins <= 0L) yield "手动单价必须大于 0 铜币";
                            unitPrice = coins * 10L;
                        } catch (NumberFormatException e) {
                            yield "手动单价必须是正整数（单位：铜币）";
                        }
                    } else {
                        unitPrice = catalog.buyUnitPrice(itemId);
                    }
                    if (unitPrice <= 0L) {
                        var rl = net.minecraft.resources.ResourceLocation.tryParse(itemId);
                        if (rl == null) rl = net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + itemId);
                        if (rl == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl)) {
                            yield "未知物品: " + itemId;
                        }
                        // Items outside the pricing catalog still get a base financial value of 1 copper coin.
                        unitPrice = 10L;
                    }
                    long goodsTotal = catalog.capOrderValue(unitPrice * count);
                    int packages = Math.max(1, (count + 63) / 64);
                    // Freight fee is automatic: 10% of the goods value per package, times package count.
                    long perPackageFee = Math.round(goodsTotal * 0.10D / packages);
                    long freightFee = perPackageFee * packages;
                    String orderId = "ord-" + Long.toString(System.currentTimeMillis(), 36);
                    var boundOrg = wd.state().organization(be.organizationId()).orElse(null);
                    var buyer = boundOrg != null
                            ? TradeEntityRef.organization(boundOrg.id())
                            : TradeEntityRef.village(buyerVillage);
                    var order = boundOrg != null
                            ? com.experiencedbutter.villagetransit.freight.FreightOrder.organizationDemand(
                                    orderId, buyer,
                                    java.util.List.of(com.experiencedbutter.villagetransit.freight.OrderLine.of(itemId, count)),
                                    java.util.Set.of(address), java.util.Set.of(be.marketId()),
                                    goodsTotal, freightFee, System.currentTimeMillis(), wd.settings())
                            : com.experiencedbutter.villagetransit.freight.FreightOrder.villageDemand(
                                    orderId, buyer,
                                    java.util.List.of(com.experiencedbutter.villagetransit.freight.OrderLine.of(itemId, count)),
                                    java.util.Set.of(address), java.util.Set.of(be.marketId()),
                                    goodsTotal, freightFee, System.currentTimeMillis(), wd.settings());
                    if (!wd.state().putOrder(order)) {
                        yield "订单创建失败：订单ID冲突";
                    }
                    wd.markDirty();
                    be.triggerFlameBurst();
                    yield "已创建订单: " + orderId + " 单价" + coinsText(unitPrice) + "铜币 总价" + coinsText(goodsTotal)
                            + "铜币 运费" + coinsText(freightFee) + "铜币（" + packages + "包）";
                }
                case "config_create" -> {
                    if (value.isBlank()) yield "请输入配置名称";
                    be.addAutoAcceptConfig(value);
                    yield "已添加自动接单配置: " + value;
                }
                case "config_rename" -> {
                    String[] p = value.split("\\|", -1);
                    if (p.length < 2 || p[1].trim().isEmpty()) yield "请选择配置并在搜索框输入新名称";
                    be.renameAutoAcceptConfig(p[0], p[1].trim());
                    yield "已改名";
                }
                case "config_item" -> {
                    String[] p = value.split("\\|", -1);
                    if (p.length < 2 || p[1].trim().isEmpty()) yield "请选择配置并在搜索框输入物品 ID";
                    String itemId = p[1].trim();
                    var rl = net.minecraft.resources.ResourceLocation.tryParse(itemId);
                    if (rl == null) rl = net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + itemId);
                    if (rl == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl)) {
                        yield "未知物品: " + itemId;
                    }
                    be.setAutoAcceptItem(p[0], rl.toString());
                    yield "已设置配置货物: " + rl;
                }
                case "config_price" -> {
                    String[] p = value.split("\\|", -1);
                    if (p.length < 2) yield "请先选择配置";
                    long price;
                    try {
                        price = Long.parseLong(p[1].trim()) * 10L;
                    } catch (NumberFormatException e) {
                        yield "最低价格必须是整数（单位：铜币）";
                    }
                    be.setAutoAcceptPrice(p[0], price);
                    yield "已设置最低价格/件: " + coinsText(price) + " 铜币";
                }
                case "config_toggle" -> {
                    be.toggleAutoAcceptConfig(value.trim());
                    yield "已切换配置启用状态";
                }
                case "auto_accept_stock_toggle" -> {
                    be.toggleAcceptAllStockedOrders();
                    yield "自动接收所有有库存订单: " + (be.acceptAllStockedOrders() ? "开" : "关");
                }
                case "config_delete" -> {
                    be.removeAutoAcceptConfig(value.trim());
                    yield "已删除配置";
                }
                default -> "未知操作";
            };
        } catch (RuntimeException e) {
            msg = op + " 失败: " + e.getMessage();
        }
        player.displayClientMessage(Component.literal("交易站：" + msg), false);
        sendData(player, level, pos);
    }

    private static String coinsText(long cents) {
        return cents % 10L == 0L ? String.valueOf(cents / 10L)
                : String.format(java.util.Locale.ROOT, "%.1f", cents / 10.0D);
    }

    /**
     * If a Create Stock Keeper (stock ticker) is adjacent to the trade station, submit the
     * accepted order's remaining item lines to it so packages are dispatched automatically.
     */
    record StockDispatch(boolean success, String message) {
        static StockDispatch ok(String message) { return new StockDispatch(true, message); }
        static StockDispatch fail(String message) { return new StockDispatch(false, message); }
    }

    /**
     * Sends a real Create logistics package request through an adjacent Stock Ticker. Never creates
     * or teleports items: the stock keeper must exist and hold enough stock, and Create's own
     * packagers/frogports produce and route the package.
     */
    static StockDispatch dispatchViaStockKeeper(ServerLevel level, BlockPos pos,
                                                com.experiencedbutter.villagetransit.freight.FreightOrder order) {
        if (order.deliveryAddresses().isEmpty()) {
            return StockDispatch.fail("订单没有配送地址");
        }
        StockTickerBlockEntity keeper = findStockKeeper(level, pos);
        if (keeper == null) {
            return StockDispatch.fail("没有可用的仓储管理员（请在交易站相邻位置放置仓储管理员）");
        }
        java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
        for (var line : order.lines()) {
            if (line.remaining() > 0) contents.merge(line.itemId(), line.remaining(), Integer::sum);
        }
        if (contents.isEmpty()) {
            return StockDispatch.fail("没有需要发出的货物");
        }
        var summary = keeper.getRecentSummary();
        java.util.List<BigItemStack> requested = new java.util.ArrayList<>();
        for (var entry : contents.entrySet()) {
            ResourceLocation id = ResourceLocation.tryParse(entry.getKey());
            if (id == null) id = ResourceLocation.tryParse("minecraft:" + entry.getKey());
            var item = id == null ? null : BuiltInRegistries.ITEM.get(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return StockDispatch.fail("未知物品 " + entry.getKey());
            }
            ItemStack sample = new ItemStack(item);
            int available = summary == null ? 0 : summary.getCountOf(sample);
            if (available < entry.getValue()) {
                return StockDispatch.fail("仓储管理员库存不足：" + entry.getKey() + " 需要 "
                        + entry.getValue() + "，可用 " + available);
            }
            requested.add(new BigItemStack(sample, entry.getValue()));
        }
        String address = order.deliveryAddresses().iterator().next();
        boolean sent;
        try {
            sent = keeper.broadcastPackageRequest(LogisticallyLinkedBehaviour.RequestType.PLAYER,
                    PackageOrderWithCrafts.simple(requested), null, address);
        } catch (RuntimeException e) {
            return StockDispatch.fail("Create 物流请求异常: " + e.getMessage());
        }
        if (!sent) {
            return StockDispatch.fail("仓储管理员拒绝了打包请求（请检查物流网络连接与库存）");
        }
        return StockDispatch.ok("已提交打包请求: 物品=" + contents + " 目标=" + address
                + "（由 Create 物流仓储管理员打包发出）");
    }

    /**
     * Finds the Stock Ticker / stock keeper block serving a market station. It may sit a
     * couple of blocks away from the station when a Blaze Burner (the visual stock keeper)
     * is placed between the station and the Stock Ticker block.
     */
    public static StockTickerBlockEntity findStockKeeper(ServerLevel level, BlockPos pos) {
        StockTickerBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-3, -2, -3), pos.offset(3, 2, 3))) {
            if (level.getBlockEntity(p) instanceof StockTickerBlockEntity ticker) {
                double d = p.distSqr(pos);
                if (d < bestDist) {
                    bestDist = d;
                    best = ticker;
                }
            }
        }
        return best;
    }

    /** Debug addon entry point: expose adjacent Stock Keeper dispatch result as text. */
    public static String dispatchViaStockKeeperForDebug(ServerLevel level, BlockPos pos,
                                                        com.experiencedbutter.villagetransit.freight.FreightOrder order) {
        StockDispatch result = dispatchViaStockKeeper(level, pos, order);
        return (result.success() ? "OK " : "FAIL ") + result.message();
    }
}
