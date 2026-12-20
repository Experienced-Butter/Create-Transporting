package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Trade station (market content) block entity; stores the owning organization id. */
public class MarketStationBlockEntity extends BlockEntity {

    private String organizationId = "";
    private String marketId = "";
    private String marketName = "";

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

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("OrganizationId", organizationId);
        tag.putString("MarketId", marketId);
        tag.putString("MarketName", marketName);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        organizationId = tag.getString("OrganizationId");
        marketId = tag.getString("MarketId");
        marketName = tag.getString("MarketName");
    }
}
