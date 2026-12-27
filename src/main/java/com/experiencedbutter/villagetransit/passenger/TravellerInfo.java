package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.train.SeatNpcs;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.UUID;

/** Right-clicking a decorative traveller tells the player who is travelling there. */
@EventBusSubscriber(modid = "create_village_transit")
public final class TravellerInfo {

    private static final String TRAIN_SEAT_TAG = "create_village_transit_seat_v2";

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
        String structure = tag.getString(SeatNpcs.NPC_STRUCTURE);
        if (!structure.isBlank()) {
            try {
                UUID id = UUID.fromString(structure);
                TrainManifest manifest = data.peekManifest(id);
                if (manifest == null) {
                    return null;
                }
                BlockPos local = BlockPos.of(tag.getLong(SeatNpcs.NPC_LOCAL));
                var stack = manifest.seats().get(new TrainManifest.SeatKey(0, local,
                        TrainManifest.SeatKey.KIND_SUB_LEVEL));
                return stack == null ? null : Travellers.data(stack);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        String seat = tag.getString(TRAIN_SEAT_TAG);
        // Parse carriage:index in place. Like split(":"), ignore only trailing empty fields.
        int end = seat.length();
        while (end > 0 && seat.charAt(end - 1) == ':') {
            end--;
        }
        int separator = seat.indexOf(':');
        if (separator < 0 || separator >= end || seat.lastIndexOf(':', end - 1) != separator
                || !(npc.getVehicle() instanceof CarriageContraptionEntity carriage)) {
            return null;
        }
        var contraption = carriage.getContraption();
        if (contraption == null) {
            return null;
        }
        TrainManifest manifest = data.peekManifest(carriage.trainId);
        if (manifest == null) {
            return null;
        }
        int index;
        int carriageIndex;
        try {
            carriageIndex = Integer.parseInt(seat, 0, separator, 10);
            index = Integer.parseInt(seat, separator + 1, end, 10);
        } catch (NumberFormatException e) {
            return null;
        }
        var seats = contraption.getSeats();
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
        if (player.level().isClientSide || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        PassengerData data = ofNpc(event.getTarget(), VillageTransitData.get(level.getServer()));
        player.sendSystemMessage(describe(data));
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
