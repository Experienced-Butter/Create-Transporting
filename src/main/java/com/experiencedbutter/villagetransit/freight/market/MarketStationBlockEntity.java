package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.particles.ParticleTypes;

/** Trade station (market content) block entity; stores the owning organization id. */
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

    /** Triggers one short emerald-green particle burst (called on order accept/placement). */
    public void triggerFlameBurst() {
        this.flameTicks = Math.max(this.flameTicks, 24);
    }

    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, MarketStationBlockEntity be) {
        boolean powered = level.hasNeighborSignal(pos);
        if (!powered && be.flameTicks <= 0) {
            return;
        }
        if (!powered && be.flameTicks > 0) {
            be.flameTicks--;
        }
        // Server-side particles are broadcast to all nearby clients (emerald-green ring).
        int count = 8;
        for (int i = 0; i < count; i++) {
            double a = (level.getGameTime() * 0.35D + i * (Math.PI * 2.0D / count));
            double x = pos.getX() + 0.5D + Math.cos(a) * 0.45D;
            double z = pos.getZ() + 0.5D + Math.sin(a) * 0.45D;
            double y = pos.getY() + 0.55D + (i % 2) * 0.15D;
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 1, 0.0D, 0.05D, 0.0D, 0.0D);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.COMPOSTER, x, y + 0.1D, z, 1, 0.0D, 0.03D, 0.0D, 0.0D);
            }
        }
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
