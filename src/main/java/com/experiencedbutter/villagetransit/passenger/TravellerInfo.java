package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.train.SeatNpcs;
import com.google.common.collect.Lists;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Right-clicking a decorative traveller tells the player who is travelling there. */
@EventBusSubscriber(modid = "create_village_transit")
public final class TravellerInfo {

    private TravellerInfo() {
    }

    public static Component describe(PassengerData data) {
        if (data == null) {
            return Component.translatable("message.create_village_transit.traveller_unknown");
        }
        return Component.translatable("message.create_village_transit.traveller_info",
                Component.translatable(data.purpose().getDescriptionId()),
                data.patience(),
                Travellers.originText(data));
    }

    /** Reads the traveller sitting on the seat a decorative villager occupies. */
    public static PassengerData ofNpc(Entity npc, VillageTransitData data) {
        CompoundTag tag = npc.getPersistentData();
        // Sub-level seats are plain blocks: the villager carries the structure id and plot position.
        String structure = tag.getString("create_village_transit_structure");
        if (!structure.isBlank()) {
            try {
                var id = java.util.UUID.fromString(structure);
                var local = net.minecraft.core.BlockPos.of(tag.getLong("create_village_transit_local"));
                TrainManifest manifest = data.peekManifest(id);
                if (manifest == null) {
                    return null;
                }
                var stack = manifest.seats().get(new TrainManifest.SeatKey(0, local,
                        TrainManifest.SeatKey.KIND_SUB_LEVEL));
                return stack == null ? null : com.experiencedbutter.villagetransit.passenger.Travellers.data(stack);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        String seat = tag.getString("create_village_transit_seat_v2");
        String[] parts = seat.split(":");
        if (parts.length != 2 || !(npc.getVehicle() instanceof CarriageContraptionEntity carriage)
                || carriage.getContraption() == null) {
            return null;
        }
        TrainManifest manifest = data.peekManifest(carriage.trainId);
        if (manifest == null) {
            return null;
        }
        int index;
        int carriageIndex;
        try {
            carriageIndex = Integer.parseInt(parts[0]);
            index = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        var seats = carriage.getContraption().getSeats();
        if (index < 0 || index >= seats.size()) {
            return null;
        }
        BlockPos local = seats.get(index);
        ItemStack stack = manifest.seats().get(new TrainManifest.SeatKey(carriageIndex, local));
        return stack == null ? null : Travellers.data(stack);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!SeatNpcs.isNpc(event.getTarget())) {
            return;
        }
        Player player = event.getEntity();
        if (player.level().isClientSide || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        PassengerData data = ofNpc(event.getTarget(), VillageTransitData.get(level.getServer()));
        player.sendSystemMessage(describe(data));
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
