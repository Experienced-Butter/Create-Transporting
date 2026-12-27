package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import com.experiencedbutter.villagetransit.passenger.PassengerPurpose;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Visual passengers: each traveller in a seat gets an inert villager riding the same seat so
 * occupied seats are readable in the world. Villagers are tagged, ignored by the village census
 * and never mistaken for a player by the seat rules.
 *
 * <p>The outfit tells the traveller's purpose: artisans for trade, gentle or scholarly professions
 * for travel, plain clothes for relocation. The clothing style follows the biome of the origin.</p>
 */
public final class SeatNpcs {

    public static final String TAG = "create_village_transit_passenger";
    public static final String NPC_TRAIN = "create_village_transit_train";
    private static final String SEAT = "create_village_transit_seat_v2";

    private static final VillagerProfession[] ARTISANS = {
            VillagerProfession.ARMORER, VillagerProfession.WEAPONSMITH, VillagerProfession.TOOLSMITH};
    private static final VillagerProfession[] GENTLE = {
            VillagerProfession.LIBRARIAN, VillagerProfession.CARTOGRAPHER, VillagerProfession.SHEPHERD};

    private SeatNpcs() {
    }

    public static boolean isNpc(Entity entity) {
        return entity.getPersistentData().getBoolean(TAG);
    }

    public static void sync(Train train, TrainManifest manifest) {
        for (int carriageIndex = 0; carriageIndex < train.carriages.size(); carriageIndex++) {
            Carriage carriage = train.carriages.get(carriageIndex);
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null || !(entity.level() instanceof ServerLevel level)) {
                continue;
            }
            Contraption contraption = entity.getContraption();
            if (contraption == null) {
                continue;
            }

            List<Entity> passengers = entity.getPassengers();
            List<Entity> stale = new ArrayList<>();
            boolean noTravellers = manifest.seats().isEmpty();
            for (Entity passenger : passengers) {
                if (!isNpc(passenger)) {
                    continue;
                }
                if (noTravellers) {
                    stale.add(passenger);
                    continue;
                }
                String seat = passenger.getPersistentData().getString(SEAT);
                ItemStack stack = seatOf(manifest, carriageIndex, contraption, seat);
                if (stack == null || Travellers.isMarker(stack)) {
                    stale.add(passenger);
                }
            }
            stale.forEach(Entity::discard);
            if (noTravellers) {
                continue;
            }
            Set<String> occupiedPassengerSeats = new HashSet<>();
            for (Entity passenger : entity.getPassengers()) {
                occupiedPassengerSeats.add(passenger.getPersistentData().getString(SEAT));
            }
            Set<Integer> riddenSeatIndexes = new HashSet<>(contraption.getSeatMapping().values());
            Map<BlockPos, Integer> seatIndexes = new HashMap<>();
            List<BlockPos> seats = contraption.getSeats();
            for (int i = 0; i < seats.size(); i++) {
                seatIndexes.putIfAbsent(seats.get(i), i);
            }

            for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : manifest.seats().entrySet()) {
                TrainManifest.SeatKey key = entry.getKey();
                if (key.carriage() != carriageIndex || Travellers.isMarker(entry.getValue())) {
                    continue;
                }
                Integer seatIndex = seatIndexes.get(key.local());
                if (seatIndex == null) {
                    continue;
                }
                int index = seatIndex;
                String seat = carriageIndex + ":" + index;
                boolean present = occupiedPassengerSeats.contains(seat);
                // Never spawn onto a seat that already has a rider (a player may have taken it);
                // addSittingPassenger would eject them.
                boolean ridden = riddenSeatIndexes.contains(index);
                if (!present && !ridden) {
                    spawn(level, entity, index, seat, Travellers.data(entry.getValue()), train.id);
                    // Reflect any passenger/mapping changes made by spawn before later manifest entries.
                    occupiedPassengerSeats.clear();
                    for (Entity passenger : entity.getPassengers()) {
                        occupiedPassengerSeats.add(passenger.getPersistentData().getString(SEAT));
                    }
                    riddenSeatIndexes.clear();
                    riddenSeatIndexes.addAll(contraption.getSeatMapping().values());
                }
            }
        }
    }

    private static ItemStack seatOf(TrainManifest manifest, int carriageIndex, Contraption contraption, String seat) {
        String[] parts = seat.split(":");
        if (parts.length != 2) {
            return null;
        }
        int index;
        try {
            index = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (index < 0 || index >= contraption.getSeats().size()) {
            return null;
        }
        BlockPos local = contraption.getSeats().get(index);
        return manifest.seats().get(new TrainManifest.SeatKey(carriageIndex, local));
    }

    private static void spawn(ServerLevel level, CarriageContraptionEntity entity, int index, String seat,
                              PassengerData data, UUID trainId) {
        Villager villager = EntityType.VILLAGER.create(level);
        if (villager == null) {
            return;
        }
        BlockPos pos = entity.blockPosition();
        villager.moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0, 0);
        villager.setNoAi(true);
        villager.setSilent(true);
        villager.setInvulnerable(true);
        villager.setPersistenceRequired();
        villager.setHealth(villager.getMaxHealth());
        villager.getPersistentData().putBoolean(TAG, true);
        villager.getPersistentData().putString(SEAT, seat);
        villager.getPersistentData().putString(NPC_TRAIN, trainId.toString());
        dress(villager, level, data);
        level.addFreshEntity(villager);
        entity.addSittingPassenger(villager, index);
    }

    /** Discards every decorative passenger belonging to a train that has been dismantled / vanished. */
    public static int discardForTrain(ServerLevel level, UUID trainId) {
        if (level == null || trainId == null) {
            return 0;
        }
        List<Entity> snapshot = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            snapshot.add(entity);
        }
        int removed = 0;
        for (Entity entity : snapshot) {
            if (!isNpc(entity)) {
                continue;
            }
            Entity vehicle = entity.getVehicle();
            boolean matches = (vehicle instanceof CarriageContraptionEntity carriage
                    && trainId.equals(carriage.trainId))
                    || trainId.toString().equals(entity.getPersistentData().getString(NPC_TRAIN));
            if (matches) {
                entity.stopRiding();
                entity.discard();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Removes decorative passengers left behind by a dismantled train or any orphaned NPC whose carriage entity is
     * gone. Called periodically for loaded levels so already-existing stray entities from older builds are cleaned
     * as well.
     */
    public static int discardOrphans(ServerLevel level) {
        if (level == null) {
            return 0;
        }
        List<Entity> snapshot = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            snapshot.add(entity);
        }
        int removed = 0;
        for (Entity entity : snapshot) {
            if (!isNpc(entity) || !isOrphan(entity)) {
                continue;
            }
            entity.stopRiding();
            entity.discard();
            removed++;
        }
        return removed;
    }

    private static boolean isOrphan(Entity npc) {
        Entity vehicle = npc.getVehicle();
        if (vehicle == null || vehicle.isRemoved() || !vehicle.isAlive()) {
            return true;
        }
        if (!(vehicle instanceof CarriageContraptionEntity carriage) || carriage.trainId == null) {
            return true;
        }
        try {
            return !com.simibubi.create.Create.RAILWAYS.trains.containsKey(carriage.trainId);
        } catch (Throwable ignored) {
            return true;
        }
    }
    /** Tag holding the structure id a sub-level seat villager belongs to (legacy cleanup only). */
    public static final String NPC_STRUCTURE = "create_village_transit_structure";
    /** Tag holding the plot position of the seat, packed by BlockPos#asLong (legacy cleanup only). */
    public static final String NPC_LOCAL = "create_village_transit_local";

    private static void dress(Villager villager, ServerLevel level, PassengerData data) {
        VillagerProfession profession = VillagerProfession.NONE;
        if (data != null) {
            PassengerPurpose purpose = data.purpose();
            if (purpose == PassengerPurpose.TRADE) {
                profession = ARTISANS[level.getRandom().nextInt(ARTISANS.length)];
            } else if (purpose == PassengerPurpose.TRAVEL) {
                profession = GENTLE[level.getRandom().nextInt(GENTLE.length)];
            }
        }
        BlockPos reference = data != null && data.origin() != null
                && level.hasChunk(data.origin().pos().getX() >> 4, data.origin().pos().getZ() >> 4)
                ? data.origin().pos() : villager.blockPosition();
        VillagerType type = VillagerType.byBiome(level.getBiome(reference));
        VillagerData villagerData = villager.getVillagerData();
        villager.setVillagerData(villagerData
                .setType(type)
                .setProfession(profession)
                .setLevel(1));
    }
}
