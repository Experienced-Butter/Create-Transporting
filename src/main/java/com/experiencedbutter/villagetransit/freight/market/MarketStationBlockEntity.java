package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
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
        if (level.getGameTime() % 20L == 0L && !be.autoAcceptConfigs.isEmpty()) {
            runAutoAccept(level, be);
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
        for (var order : wd.state().orders().values()) {
            if (order.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.OPEN) {
                continue;
            }
            if (be.autoAcceptedOrders.contains(order.id())) {
                continue;
            }
            if (!order.tenderMarkets().isEmpty() && !order.tenderMarkets().contains(be.marketId())) {
                continue;
            }
            int totalUnits = 0;
            for (var line : order.lines()) {
                totalUnits += line.required();
            }
            long unitPrice = totalUnits <= 0 ? 0L : order.goodsTotal() / totalUnits;
            boolean match = false;
            for (AutoAcceptConfig cfg : be.autoAcceptConfigs) {
                if (!cfg.enabled() || cfg.itemId().isBlank() || unitPrice < cfg.minUnitPrice()) {
                    continue;
                }
                for (var line : order.lines()) {
                    if (line.itemId().equalsIgnoreCase(cfg.itemId()) && line.remaining() > 0) {
                        match = true;
                        break;
                    }
                }
                if (match) break;
            }
            if (match) {
                be.autoAcceptedOrders.add(order.id());
                wd.submitAction(level.getServer(),
                        new com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction(
                                order.id(), org.id(), org.snapshotWeights()));
                be.triggerFlameBurst();
                break;
            }
        }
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
        autoAcceptConfigs.clear();
        for (int i = 0; i < tag.getList("AutoAcceptConfigs", 10).size(); i++) {
            CompoundTag t = tag.getList("AutoAcceptConfigs", 10).getCompound(i);
            autoAcceptConfigs.add(new AutoAcceptConfig(t.getString("Uuid"), t.getString("Name"),
                    t.getString("ItemId"), t.getLong("MinPrice"), t.getBoolean("Enabled")));
        }
    }
}
