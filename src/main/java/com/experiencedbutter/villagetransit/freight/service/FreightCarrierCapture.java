package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.box.FreightPackageItem;
import com.experiencedbutter.villagetransit.license.LicensePlateOwner;
import com.experiencedbutter.villagetransit.license.LicensePlateOwnership;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Runtime capture of first carriers for train and physical-structure transport. */
public final class FreightCarrierCapture {

    private FreightCarrierCapture() {
    }

    /** True when the block/position belongs to a Sable physical structure (or is near one). */
    public static boolean inPhysicalStructure(ServerLevel level, BlockPos pos) {
        try {
            return com.experiencedbutter.villagetransit.aviation.SableBridge.containing(level, pos).isPresent()
                    || com.experiencedbutter.villagetransit.aviation.SableBridge.structureAt(level, pos).isPresent();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    public static boolean playerInPhysicalStructure(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return false;
        try {
            return com.experiencedbutter.villagetransit.aviation.SableBridge.containing(serverPlayer).isPresent();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** Resolves the license-plate owner of the structure at {@code pos}; driver may be null. */
    public static CarrierRef structureCarrier(ServerLevel level, BlockPos pos, Player driver) {
        Optional<LicensePlateOwner> owner = LicensePlateOwnership.resolveOwner(level, pos);
        if (owner.isEmpty()) return null;
        String ownerId = owner.get().uuid().toString();
        String driverId = driver == null ? null : driver.getGameProfile().getName();
        return CarrierRef.structure(ownerId, driverId);
    }

    /** Stamps a train owner's packages in the train storage (called on arrival). */
    public static int stampTrainPackages(ServerLevel level, List<IItemHandler> storages, UUID trainOwner) {
        if (trainOwner == null || storages == null || storages.isEmpty()) return 0;
        CarrierRef carrier = null;
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        int stamped = 0;
        for (IItemHandler handler : storages) {
            if (handler == null) continue;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                // Same guard as isPackage, but keep the id: setFirstCarrier merges only carrier fields.
                if (!(stack.getItem() instanceof FreightPackageItem)) continue;
                String packageId = FreightPackageItem.packageId(stack);
                if (packageId.isBlank() || FreightPackageItem.firstCarrier(stack).isPresent()) continue;
                if (carrier == null) carrier = CarrierRef.train(trainOwner.toString());
                FreightPackageItem.setFirstCarrier(stack, carrier);
                wd.takePackageFromOrigin(packageId, carrier);
                stamped++;
            }
        }
        return stamped;
    }
}
