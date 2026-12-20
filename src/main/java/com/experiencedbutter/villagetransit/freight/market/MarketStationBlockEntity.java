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
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        organizationId = tag.getString("OrganizationId");
        marketId = tag.getString("MarketId");
        marketName = tag.getString("MarketName");
        flameTicks = tag.getInt("FlameTicks");
    }
}
