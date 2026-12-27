package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Trade station block entity: bound market/organization + transient flame activation synced to clients. */
public class MarketStationBlockEntity extends BlockEntity {

    private String organizationId = "";
    private String marketId = "";
    private String marketName = "";
    private int flameTicks;
    private final java.util.List<AutoAcceptConfig> autoAcceptConfigs = new java.util.ArrayList<>();
    private final java.util.Set<String> autoAcceptedOrders = new java.util.HashSet<>();
    private boolean acceptAllStockedOrders;

    public record AutoAcceptConfig(String uuid, String name, String itemId, long minUnitPrice, boolean enabled) {
    }

    public MarketStationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MARKET_STATION.get(), pos, state);
    }

    public String organizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId == null ? "" : organizationId.trim();
        setChanged();
    }

    public String marketId() {
        return marketId;
    }

    public String marketName() {
        return marketName;
    }

    public void setMarket(String marketId, String marketName) {
        this.marketId = marketId == null ? "" : marketId;
        this.marketName = marketName == null ? "" : marketName;
        setChanged();
    }

    /** Triggers one short emerald-green flame (order accept/placement). */
    public void triggerFlameBurst() {
        this.flameTicks = Math.max(this.flameTicks, 28);
        setChanged();
        syncToClient();
    }

    public java.util.List<AutoAcceptConfig> autoAcceptConfigs() {
        return java.util.List.copyOf(autoAcceptConfigs);
    }

    public boolean acceptAllStockedOrders() {
        return acceptAllStockedOrders;
    }

    public void setAcceptAllStockedOrders(boolean value) {
        this.acceptAllStockedOrders = value;
        setChanged();
        syncToClient();
    }

    public void toggleAcceptAllStockedOrders() {
        setAcceptAllStockedOrders(!acceptAllStockedOrders);
    }

    public void addAutoAcceptConfig(String name) {
        autoAcceptConfigs.add(new AutoAcceptConfig(java.util.UUID.randomUUID().toString(),
                name == null || name.isBlank() ? "配置" : name.trim(), "", 0L, false));
        setChanged();
        syncToClient();
    }

    public void renameAutoAcceptConfig(String uuid, String name) {
        for (int i = 0; i < autoAcceptConfigs.size(); i++) {
            AutoAcceptConfig c = autoAcceptConfigs.get(i);
            if (c.uuid().equals(uuid)) {
                autoAcceptConfigs.set(i, new AutoAcceptConfig(c.uuid(), name, c.itemId(), c.minUnitPrice(), c.enabled()));
                setChanged();
                syncToClient();
                return;
            }
        }
    }

    public void setAutoAcceptItem(String uuid, String itemId) {
        for (int i = 0; i < autoAcceptConfigs.size(); i++) {
            AutoAcceptConfig c = autoAcceptConfigs.get(i);
            if (c.uuid().equals(uuid)) {
                autoAcceptConfigs.set(i, new AutoAcceptConfig(c.uuid(), c.name(), itemId, c.minUnitPrice(), c.enabled()));
                setChanged();
                syncToClient();
                return;
            }
        }
    }

    public void setAutoAcceptPrice(String uuid, long minPrice) {
        for (int i = 0; i < autoAcceptConfigs.size(); i++) {
            AutoAcceptConfig c = autoAcceptConfigs.get(i);
            if (c.uuid().equals(uuid)) {
                autoAcceptConfigs.set(i, new AutoAcceptConfig(c.uuid(), c.name(), c.itemId(), Math.max(0L, minPrice), c.enabled()));
                setChanged();
                syncToClient();
                return;
            }
        }
    }

    public void removeAutoAcceptConfig(String uuid) {
        if (autoAcceptConfigs.removeIf(c -> c.uuid().equals(uuid))) {
            setChanged();
            syncToClient();
        }
    }

    public void toggleAutoAcceptConfig(String uuid) {
        for (int i = 0; i < autoAcceptConfigs.size(); i++) {
            AutoAcceptConfig c = autoAcceptConfigs.get(i);
            if (c.uuid().equals(uuid)) {
                autoAcceptConfigs.set(i, new AutoAcceptConfig(c.uuid(), c.name(), c.itemId(), c.minUnitPrice(), !c.enabled()));
                setChanged();
                syncToClient();
                return;
            }
        }
    }

    /** True while the green flame should render: active redstone signal OR a burst in progress. */
    public boolean isBurning(Level level) {
        return flameTicks > 0 || (level != null && level.hasNeighborSignal(worldPosition));
    }

    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, MarketStationBlockEntity be) {
        if (be.flameTicks > 0) {
            be.flameTicks--;
            if (be.flameTicks == 0) {
                be.setChanged();
                be.syncToClient();
            }
        }
        if (level.getGameTime() % 20L == 0L
                && (!be.autoAcceptConfigs.isEmpty() || be.acceptAllStockedOrders)) {
            runAutoAccept(level, be);
        }
        if (level.getGameTime() % 20L == 0L) {
            // Keep open trade station screens in sync with order completions/cancellations.
            for (var player : level.players()) {
                if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0 * 64.0) {
                    MarketStationService.sendDataRefresh(player, level, pos);
                }
            }
        }
    }

    private static void runAutoAccept(ServerLevel level, MarketStationBlockEntity be) {
        if (be.marketId().isBlank() || be.organizationId().isBlank()) {
            return;
        }
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(level.getServer());
        var org = wd.state().organization(be.organizationId()).orElse(null);
        if (org == null) {
            return;
        }
        StockTickerBlockEntity keeper = null;
        com.simibubi.create.content.logistics.packager.InventorySummary summary = null;
        boolean keeperResolved = false;
        java.util.Map<String, Long> minimumUnitPriceByItem = new java.util.HashMap<>();
        if (!be.acceptAllStockedOrders) {
            for (AutoAcceptConfig cfg : be.autoAcceptConfigs) {
                if (!cfg.enabled() || cfg.itemId().isBlank()) continue;
                String key = normalizeItemId(cfg.itemId()).toLowerCase(java.util.Locale.ROOT);
                minimumUnitPriceByItem.merge(key, cfg.minUnitPrice(), Math::min);
            }
        }
        for (var order : wd.state().orders().values()) {
            if (order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.OPEN) {
                continue;
            }
            if (be.autoAcceptedOrders.contains(order.id())) {
                continue;
            }
            if (!orderInStationMarket(order, be, wd)) {
                continue;
            }
            boolean match;
            if (be.acceptAllStockedOrders) {
                if (!keeperResolved) {
                    keeperResolved = true;
                    keeper = MarketStationService.findStockKeeper(level, be.getBlockPos());
                    summary = keeper == null ? null : keeper.getRecentSummary();
                }
                if (summary == null) continue;
                match = true;
                for (var line : order.lines()) {
                    if (line.remaining() <= 0) continue;
                    var stack = itemStackFor(line.itemId());
                    if (stack == null || summary.getCountOf(stack) < line.remaining()) {
                        match = false;
                        break;
                    }
                }
            } else {
                // Default rule: every order item must be in the enabled auto-accept list, and the
                // order's goods value must exceed the sum of each item's minimum accepted value.
                match = true;
                long minimumTotal = 0L;
                for (var line : order.lines()) {
                    if (line.remaining() <= 0) continue;
                    String key = normalizeItemId(line.itemId()).toLowerCase(java.util.Locale.ROOT);
                    Long minimumUnit = minimumUnitPriceByItem.get(key);
                    if (minimumUnit == null || minimumUnit < 0L) {
                        match = false;
                        break;
                    }
                    minimumTotal += minimumUnit * line.remaining();
                }
                if (match && order.goodsTotal() <= minimumTotal) {
                    match = false;
                }
            }
            if (!match) continue;
            boolean locked;
            try {
                locked = order.lockOrganization(org.id(), org.snapshotWeights());
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!locked) continue;
            var dispatch = MarketStationService.dispatchViaStockKeeper(level, be.getBlockPos(), order);
            if (!dispatch.success()) {
                order.reopenByAccepterCancel(System.currentTimeMillis());
                continue;
            }
            be.autoAcceptedOrders.add(order.id());
            wd.markDirty();
            be.triggerFlameBurst();
            for (var player : level.players()) {
                if (player.distanceToSqr(be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + 0.5,
                        be.getBlockPos().getZ() + 0.5) <= 64.0 * 64.0) {
                    MarketStationService.sendDataRefresh(player, level, be.getBlockPos());
                }
            }
            break;
        }
    }

    private static boolean orderInStationMarket(
            com.experiencedbutter.villagetransit.freight.FreightOrder order, MarketStationBlockEntity be,
            com.experiencedbutter.villagetransit.freight.service.FreightWorldData wd) {
        if (order.tenderMarkets().isEmpty() || be.marketId().isBlank()) return true;
        for (String tender : order.tenderMarkets()) {
            if (tender.equals(be.marketId()) || tender.equalsIgnoreCase(be.marketName())
                    || wd.state().market(tender).map(m -> m.id().equals(be.marketId())).orElse(false)
                    || wd.state().marketByName(tender).map(m -> m.id().equals(be.marketId())).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeItemId(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        return s.contains(":") ? s : "minecraft:" + s;
    }

    private static ItemStack itemStackFor(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(normalizeItemId(itemId));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        var item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == net.minecraft.world.item.Items.AIR ? null : new ItemStack(item);
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("OrganizationId", organizationId);
        tag.putString("MarketId", marketId);
        tag.putString("MarketName", marketName);
        tag.putInt("FlameTicks", flameTicks);
        tag.putBoolean("AcceptAllStockedOrders", acceptAllStockedOrders);
        var list = new net.minecraft.nbt.ListTag();
        for (AutoAcceptConfig c : autoAcceptConfigs) {
            CompoundTag t = new CompoundTag();
            t.putString("Uuid", c.uuid());
            t.putString("Name", c.name());
            t.putString("ItemId", c.itemId());
            t.putLong("MinPrice", c.minUnitPrice());
            t.putBoolean("Enabled", c.enabled());
            list.add(t);
        }
        tag.put("AutoAcceptConfigs", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        organizationId = tag.getString("OrganizationId");
        marketId = tag.getString("MarketId");
        marketName = tag.getString("MarketName");
        flameTicks = tag.getInt("FlameTicks");
        acceptAllStockedOrders = tag.getBoolean("AcceptAllStockedOrders");
        autoAcceptConfigs.clear();
        for (int i = 0; i < tag.getList("AutoAcceptConfigs", 10).size(); i++) {
            CompoundTag t = tag.getList("AutoAcceptConfigs", 10).getCompound(i);
            autoAcceptConfigs.add(new AutoAcceptConfig(t.getString("Uuid"), t.getString("Name"),
                    t.getString("ItemId"), t.getLong("MinPrice"), t.getBoolean("Enabled")));
        }
    }
}
