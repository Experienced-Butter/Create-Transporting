package com.experiencedbutter.villagetransit.economy;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.UUID;

/**
 * Holds the owner's wallet in item form.
 *
 * <p>The station has two modes, switched in the GUI: deposit (coins put into the slots are
 * converted into balance) and withdraw (balance is minted into coins). Conversion only happens
 * while the block receives a redstone signal.</p>
 *
 * <p>Safety model: coins in the slots are always already paid for. Minting is the only way to
 * create a coin and it deducts the balance in the same server-thread call.</p>
 */
public class TradeStationBlockEntity extends BlockEntity {

    public final ItemStackHandler inventory = new ItemStackHandler(7) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof CoinItem;
        }
    };

    /** false = coins become balance, true = balance becomes coins. */
    public boolean withdrawMode;
    /** Index into {@link Coins#ALL} of the only denomination minted in withdraw mode. */
    public int outputCoin;
    public UUID owner;
    private String organizationId = "";

    private int tickCounter;

    public TradeStationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRADE_STATION.get(), pos, state);
        this.withdrawMode = VTConfig.get().withdrawModeDefault;
    }

    public boolean isPowered(ServerLevel level) {
        return level.hasNeighborSignal(worldPosition);
    }

    public String organizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId == null ? "" : organizationId.trim();
        setChanged();
    }

    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, TradeStationBlockEntity station) {
        if (level.hasNeighborSignal(pos)) {
            station.tickPowered(level);
        }
    }

    /** Called only with a live signal. Returns whether a conversion was attempted. */
    boolean tickPowered(ServerLevel level) {
        if (withdrawMode) {
            if (++tickCounter < VTConfig.get().refillIntervalTicks) {
                return false;
            }
            tickCounter = 0;
            refill(VillageTransitData.get(level.getServer()));
        } else {
            deposit(VillageTransitData.get(level.getServer()));
        }
        return true;
    }

    /** Coins in the slots are consumed and credited to the owner. */
    public void deposit(VillageTransitData data) {
        if (owner == null) {
            return;
        }
        boolean changed = false;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.getItem() instanceof CoinItem coin) {
                data.addBalance(owner, coin.faceValue() * stack.getCount());
                inventory.setStackInSlot(slot, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (changed) {
            setChanged();
            data.setDirty();
        }
    }

    static int clampOutputCoin(int index) {
        return Math.max(0, Math.min(Coins.ALL.size() - 1, index));
    }

    /**
     * Mints coins from the balance in withdraw mode. Only the coin type selected in {@code outputCoin} is
     * minted; up to {@code economy.maxMintPerRefill} coins are produced per refill tick.
     */
    public void refill(VillageTransitData data) {
        if (data == null || owner == null || level == null || level.isClientSide) {
            return;
        }
        VTConfig.Snapshot cfg = VTConfig.get();
        long balance = data.balance(owner);
        if (balance <= 0) {
            return;
        }
        CoinItem coin = Coins.ALL.get(clampOutputCoin(outputCoin)).get();
        long faceValue = coin.faceValue();
        int stackLimit = coin.getDefaultMaxStackSize();
        int perRefill = Math.max(1, cfg.maxMintPerRefill);
        int minted = 0;
        // Keep slot order: an empty slot can precede a partial stack of the selected coin.
        for (int slot = 0; slot < inventory.getSlots() && minted < perRefill; slot++) {
            if (balance < faceValue) {
                break;
            }
            ItemStack current = inventory.getStackInSlot(slot);
            if (!current.isEmpty() && current.getItem() != coin) {
                continue;
            }
            int room = Math.min(stackLimit - current.getCount(), perRefill - minted);
            int maxCoins = (int) Math.min(room, balance / faceValue);
            for (int c = 0; c < maxCoins && balance >= faceValue; c++) {
                // Debit individually: addBalance also applies the configured wallet cap.
                balance = data.addBalance(owner, -faceValue);
                if (current.isEmpty()) {
                    inventory.setStackInSlot(slot, new ItemStack(coin, 1));
                    if (minted + 1 < perRefill) {
                        // The slot write notifies neighbors; refresh before further minting.
                        current = inventory.getStackInSlot(slot);
                        balance = data.balance(owner);
                    }
                } else {
                    current.grow(1);
                }
                minted++;
            }
        }
        if (minted > 0) {
            setChanged();
            data.setDirty();
        }
    }

    /** Mints a single coin of the given denomination into its slot, if the balance allows it. */
    public boolean mintOne(VillageTransitData data, int index) {
        if (data == null || owner == null || index < 0 || index >= Coins.ALL.size()) {
            return false;
        }
        CoinItem coin = Coins.ALL.get(index).get();
        long balance = data.balance(owner);
        if (balance < coin.faceValue()) {
            return false;
        }
        ItemStack current = inventory.getStackInSlot(index);
        if (!current.isEmpty() && current.getItem() != coin) {
            return false;
        }
        if (current.getCount() >= coin.getDefaultMaxStackSize()) {
            return false;
        }
        data.addBalance(owner, -coin.faceValue());
        if (current.isEmpty()) {
            inventory.setStackInSlot(index, new ItemStack(coin, 1));
        } else {
            current.grow(1);
        }
        setChanged();
        return true;
    }

    public void toggleMode() {
        withdrawMode = !withdrawMode;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Inventory", inventory.serializeNBT(registries));
        if (owner != null) {
            tag.put("Owner", NbtUtils.createUUID(owner));
        }
        tag.putBoolean("WithdrawMode", withdrawMode);
        tag.putInt("OutputCoin", outputCoin);
        tag.putString("OrganizationId", organizationId);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
        owner = tag.contains("Owner") ? NbtUtils.loadUUID(tag.get("Owner")) : null;
        withdrawMode = tag.getBoolean("WithdrawMode");
        outputCoin = clampOutputCoin(tag.getInt("OutputCoin"));
        organizationId = tag.getString("OrganizationId");
    }
}
