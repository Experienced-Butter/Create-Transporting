package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageStationState;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.economy.Rewards;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Observes Create's trains without touching them: arrival, crash and dismantle are all derived
 * from the public railway manager, which keeps the add-on free of mixins.
 */
public final class TrainTracker {

    private static final Map<UUID, UUID> LAST_STATION = new HashMap<>();
    private static final Map<UUID, Boolean> LAST_DERAILED = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static final Map<UUID, ResourceKey<Level>> LAST_DIM = new HashMap<>();
    /** First tick after (re)start only records the current state, so trains sitting at a station
     *  are not paid out again. */
    private static boolean primed;
    /** Last seat layout seen while the carriage was loaded; used when the train is far away. */
    private static final Map<UUID, List<TrainManifest.SeatKey>> LAST_SEATS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Station at which a forced disembark ran; periodic boarding is suppressed there until the train departs. */
    private static final Map<UUID, UUID> SUPPRESS_BOARDING_STATION = new HashMap<>();
    /** Next game tick at which the stopped-train boarding pass may run (every 5 seconds). */
    private static final Map<UUID, Long> NEXT_BOARDING_TICK = new HashMap<>();
    /** Last observed carriage position per train while moving, used to accumulate route distance per seat. */
    private static final Map<UUID, Vec3> LAST_TICK_POS = new HashMap<>();
    private static final long BOARDING_ATTEMPT_INTERVAL = 100L;
    private static final Comparator<TrainManifest.SeatKey> LAYOUT_ORDER =
            Comparator.comparingInt(TrainManifest.SeatKey::carriage)
                    .thenComparingInt(ref -> ref.local().getY())
                    .thenComparingInt(ref -> ref.local().getX())
                    .thenComparingInt(ref -> ref.local().getZ());
    private static final Comparator<Map.Entry<BlockPos, ?>> SHELF_HEIGHT_ORDER =
            Comparator.comparingInt(entry -> entry.getKey().getY());

    private TrainTracker() {
    }

    /** Called when a server stops so no stale train ids leak into the next world. */
    public static void reset() {
        LAST_STATION.clear();
        LAST_DERAILED.clear();
        LAST_POS.clear();
        LAST_DIM.clear();
        TrainRecomposition.reset();
        SUPPRESS_BOARDING_STATION.clear();
        NEXT_BOARDING_TICK.clear();
        LAST_TICK_POS.clear();
        primed = false;
    }

    public static void tick(MinecraftServer server, VillageTransitData data) {
        VTConfig.Snapshot cfg = VTConfig.get();
        long now = server.overworld().getGameTime();
        boolean firstTick = !primed;
        primed = true;

        List<Train> liveTrains = new ArrayList<>(Create.RAILWAYS.trains.values());
        TrainRecomposition.reconcile(data, liveTrains, firstTick);
        Set<UUID> seen = HashSet.newHashSet(liveTrains.size());
        for (Train train : liveTrains) {
            seen.add(train.id);
            GlobalStation station = safeCurrentStation(train);
            UUID stationId = station == null ? null : station.id;
            UUID previous = LAST_STATION.put(train.id, stationId);
            if (stationId == null || !stationId.equals(SUPPRESS_BOARDING_STATION.get(train.id))) {
                SUPPRESS_BOARDING_STATION.remove(train.id);
            }
            if (stationId == null) {
                NEXT_BOARDING_TICK.remove(train.id);
            }

            if (!firstTick && stationId != null && !stationId.equals(previous)) {
                onArrival(server, data, train, station, now, cfg);
            }

            boolean derailed = train.derailed;
            if (!firstTick && derailed && !LAST_DERAILED.getOrDefault(train.id, false)) {
                penalise(server, data, train, cfg, "crash");
                data.removeManifest(train.id);
            }
            LAST_DERAILED.put(train.id, derailed);

            trackSeatTravelDistance(train, data, now);

            if (firstTick || now % 20L == 0L) {
                cachePosition(train);
                syncSeatMarkers(server, data, train);
                List<TrainManifest.SeatKey> scanned = findSeats(train);
                if (!scanned.isEmpty()) {
                    TrainManifest cached = data.manifest(train.id);
                    // Carriages in unloaded chunks are invisible, so the layout can be captured in
                    // several steps: keep the largest set seen and only write when it grows.
                    if (scanned.size() > cached.layout().size()) {
                        cached.layout().clear();
                        cached.layout().addAll(scanned);
                        data.setDirty();
                    }
                }
                List<TrainManifest.SeatKey> shelfScanned = findShelves(train);
                if (!shelfScanned.isEmpty()) {
                    TrainManifest shelfManifest = data.manifest(train.id);
                    if (shelfScanned.size() > shelfManifest.shelfLayout().size()) {
                        shelfManifest.shelfLayout().clear();
                        shelfManifest.shelfLayout().addAll(shelfScanned);
                        data.setDirty();
                    }
                }
                if (stationId != null) {
                    dispenseFood(server, data, train, station);
                    Long nextBoard = NEXT_BOARDING_TICK.get(train.id);
                    if (nextBoard == null) {
                        nextBoard = now + BOARDING_ATTEMPT_INTERVAL;
                        NEXT_BOARDING_TICK.put(train.id, nextBoard);
                    }
                    if (now >= nextBoard) {
                        boardWhileStopped(server, data, train, station, scanned);
                        NEXT_BOARDING_TICK.put(train.id, now + BOARDING_ATTEMPT_INTERVAL);
                    }
                }
                if (now % com.experiencedbutter.villagetransit.config.VTConfig.foodFeedIntervalTicks() == 0L) {
                    TrainManifest feedManifest = data.peekManifest(train.id);
                    boolean moving;
                    try {
                        moving = train.getCurrentStation() == null;
                    } catch (Throwable ignored) {
                        moving = false;
                    }
                    List<com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage> feedShelves =
                            trainShelfStorages(train);
                    if (moving && feedManifest != null
                            && (!feedShelves.isEmpty() || !feedManifest.shelves().isEmpty())
                            && !feedManifest.seats().isEmpty()
                            && com.experiencedbutter.villagetransit.food.FoodFeeding.feed(feedManifest, feedShelves, server) > 0) {
                        if (!feedShelves.isEmpty()) {
                            com.experiencedbutter.villagetransit.food.FoodDispensing.refillShelvesFromStorage(
                                    feedManifest, trainItemStorage(train), feedShelves);
                        }
                        data.setDirty();
                    }
                }
            }
        }

        for (Iterator<UUID> iterator = LAST_STATION.keySet().iterator(); iterator.hasNext(); ) {
            UUID id = iterator.next();
            if (seen.contains(id)) {
                continue;
            }
            TrainManifest manifest = data.peekManifest(id);
            if (!firstTick && manifest != null && !manifest.isEmpty()) {
                penaliseById(server, data, id, cfg, "dismantle");
                data.removeManifest(id);
            }
            if (!firstTick) {
                for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
                    try {
                        SeatNpcs.discardForTrain(level, id);
                    } catch (Throwable ignored) {
                    }
                }
            }
            iterator.remove();
            LAST_DERAILED.remove(id);
            LAST_POS.remove(id);
            LAST_DIM.remove(id);
        }
    }

    /** Suppresses periodic boarding at the train's current station after a forced disembark action. */
    public static void suppressBoardingAtCurrentStation(Train train) {
        if (train == null) {
            return;
        }
        try {
            GlobalStation station = safeCurrentStation(train);
            if (station != null) {
                SUPPRESS_BOARDING_STATION.put(train.id, station.id);
            }
        } catch (Throwable ignored) {
        }
    }

    /** While a train is stopped at a linked active village station, waiting travellers can fill free seats. */
    private static void boardWhileStopped(MinecraftServer server, VillageTransitData data, Train train,
                                          GlobalStation station, List<TrainManifest.SeatKey> scanned) {
        if (station == null || station.id.equals(SUPPRESS_BOARDING_STATION.get(train.id))) {
            return;
        }
        LampRecord lamp = data.findLampForStation(station.id);
        if (lamp == null || !lamp.hasVillage()) {
            return;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null || village.state != VillageStationState.ACTIVE || village.passengers.isEmpty()) {
            return;
        }
        TrainManifest manifest = data.manifest(train.id);
        List<TrainManifest.SeatKey> seats = scanned == null || scanned.isEmpty()
                ? List.copyOf(manifest.layout()) : scanned;
        if (seats.isEmpty()) {
            return;
        }
        Set<TrainManifest.SeatKey> playerSeats = findPlayerSeats(train);
        int boarded = SeatBoarding.board(manifest, seats, playerSeats, village);
        if (boarded > 0) {
            data.setDirty();
            try {
                SeatNpcs.sync(train, manifest);
            } catch (Throwable ignored) {
            }
            if (VTConfig.get().logTransfers) {
                CreateVillageTransit.LOGGER.info("[boarding] train {} at {} -> boarded {} onboard {} waiting {}",
                        train.id, lamp.village.pos(), boarded, manifest.size(), village.passengers.size());
            }
        }
    }
    /**
     * Accumulates the actual rail distance travelled by each occupied NPC seat while the train is moving.
     * This is used for the distance-based full-meal allowance (so loop routes count their full path, not
     * just the straight-line distance between the two stations). Teleports/chunk reloads are ignored.
     */
    private static void trackSeatTravelDistance(Train train, VillageTransitData data, long now) {
        Vec3 position = null;
        for (Carriage carriage : train.carriages) {
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity != null) {
                position = entity.position();
                break;
            }
        }
        boolean atStation;
        try {
            atStation = train.getCurrentStation() != null;
        } catch (Throwable ignored) {
            atStation = true;
        }
        if (atStation || position == null) {
            LAST_TICK_POS.remove(train.id);
            return;
        }
        Vec3 previous = LAST_TICK_POS.put(train.id, position);
        if (previous == null) {
            return;
        }
        double moved = previous.distanceTo(position);
        if (!(moved > 0.0) || moved > 12.0) {
            return; // teleport / reload jump
        }
        TrainManifest manifest = data.peekManifest(train.id);
        if (manifest == null || manifest.seats().isEmpty()) {
            return;
        }
        for (Map.Entry<TrainManifest.SeatKey, ItemStack> entry : manifest.seats().entrySet()) {
            if (Travellers.isMarker(entry.getValue())) {
                continue;
            }
            manifest.seatTravelDistance().merge(entry.getKey(), moved, Double::sum);
        }
        if (now % 20L == 0L) {
            data.setDirty();
        }
    }
    /** Periodic food loading while a train is stopped at a linked village station (also covers trains already parked on load). */
    private static void dispenseFood(MinecraftServer server, VillageTransitData data, Train train, GlobalStation station) {
        if (station == null) {
            return;
        }
        LampRecord lamp = data.findLampForStation(station.id);
        if (lamp == null || !lamp.hasVillage()) {
            return;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null || village.state != VillageStationState.ACTIVE) {
            return;
        }
        ServerLevel level = server.getLevel(lamp.village.dimension());
        if (level != null) {
            dispenseFood(server, data, train, lamp, level);
        }
    }

    private static void dispenseFood(MinecraftServer server, VillageTransitData data, Train train,
                                     LampRecord lamp, ServerLevel level) {
        BlockPos targetPos = stationDispenserTarget(lamp, level);
        if (targetPos == null) {
            return;
        }
        TrainManifest manifest = data.manifest(train.id);
        try {
            List<net.neoforged.neoforge.items.IItemHandler> storage = trainItemStorage(train);
            List<com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage> shelves = trainShelfStorages(train);
            com.experiencedbutter.villagetransit.food.FoodDispensing.dispenseAtStation(manifest,
                    storage, shelves, level, targetPos);
            com.experiencedbutter.villagetransit.food.FoodDispensing.refillShelvesFromStorage(manifest, storage, shelves);
            com.experiencedbutter.villagetransit.food.FoodDispensing.returnPendingContainers(manifest, storage,
                    level, lamp.village.pos().above());
        } catch (Throwable ignored) {
        }
    }

    /** Food dispensers are bound to the Create station block, not to the village station block. */
    private static BlockPos stationDispenserTarget(LampRecord lamp, ServerLevel level) {
        if (lamp.trainStationPos != null && lamp.trainStationPos.dimension().equals(level.dimension())) {
            return lamp.trainStationPos.pos();
        }
        return null;
    }
    private static GlobalStation safeCurrentStation(Train train) {
        try {
            return train.getCurrentStation();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void cachePosition(Train train) {
        for (Carriage carriage : train.carriages) {
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity != null) {
                LAST_POS.put(train.id, entity.position());
                LAST_DIM.put(train.id, entity.level().dimension());
                return;
            }
        }
    }

    // ------------------------------------------------------------------ arrival

    private static void onArrival(MinecraftServer server, VillageTransitData data, Train train,
                                  GlobalStation station, long now, VTConfig.Snapshot cfg) {
        try {
            com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture.stampTrainPackages(
                    server.overworld(), trainItemStorage(train), train.owner);
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.warn("[freight] train carrier capture failed for train {}: {}",
                    train.id, e.getMessage());
        }
        LampRecord lamp = data.findLampForStation(station.id);
        if (lamp == null || !lamp.hasVillage()) {
            if (cfg.logTransfers) {
                CreateVillageTransit.LOGGER.info("[arrival] train {} at station {} but no lamp is bound", train.id, station.id);
            }
            return;
        }
        StationRecord village = data.get(lamp.village);
        if (village == null || village.state != VillageStationState.ACTIVE) {
            if (cfg.logTransfers) {
                CreateVillageTransit.LOGGER.info("[arrival] train {} at {} but village station is {}", train.id, lamp.village.pos(), village == null ? "missing" : village.state);
            }
            return;
        }
        ServerLevel level = server.getLevel(lamp.village.dimension());
        if (level == null) {
            return;
        }
        TrainManifest manifest = data.manifest(train.id);
        // Food: dispensers bound to this train station load food, then shelves refill from packaged vault
        // food, and containers owed from meals eaten en route are handed back (or dropped at the station).
        dispenseFood(server, data, train, lamp, level);
        int waitingBefore = village.passengers.size();
        int freeSeatsBefore = 0;

        List<TrainManifest.SeatKey> scanned = findSeats(train);
        List<TrainManifest.SeatKey> seats = scanned.isEmpty()
                ? List.copyOf(manifest.layout())
                : scanned;
        if (!scanned.isEmpty() && scanned.size() > manifest.layout().size()) {
            // Carriages load progressively; keep the largest layout seen.
            manifest.layout().clear();
            manifest.layout().addAll(scanned);
            data.setDirty();
        }
        Set<TrainManifest.SeatKey> playerSeats = findPlayerSeats(train);
        if (cfg.logTransfers) {
            for (TrainManifest.SeatKey seat : seats) {
                if (!manifest.seats().containsKey(seat) && !playerSeats.contains(seat)) {
                    freeSeatsBefore++;
                }
            }
        }

        // Seats that disappeared (contraption rebuilt) must not keep travellers forever. Only trust
        // a real scan here: a partial layout would delete travellers on carriages we cannot see.
        if (!scanned.isEmpty()) {
            Set<TrainManifest.SeatKey> valid = new HashSet<>(scanned);
            manifest.seats().keySet().removeIf(key -> !valid.contains(key));
                manifest.mealBonus().keySet().removeIf(key -> !valid.contains(key));
                manifest.mealValues().keySet().removeIf(key -> !valid.contains(key));
                manifest.seatTravelDistance().keySet().removeIf(key -> !valid.contains(key));
                manifest.mealCount().keySet().removeIf(key -> !valid.contains(key));
        }

        ArrivalPipeline.Outcome outcome = ArrivalPipeline.apply(data, village, lamp.village, manifest,
                seats, playerSeats, train.owner, now, cfg);

        NEXT_BOARDING_TICK.put(train.id, now + BOARDING_ATTEMPT_INTERVAL);
        if (cfg.logTransfers) {
            CreateVillageTransit.LOGGER.info("[transfer] train {} at {} -> alighted {} stayed {} boarded {} paid {} waiting {} seats {} free {}",
                    train.id, lamp.village.pos(), outcome.alighted(), outcome.stayed(), outcome.boarded(), outcome.paid(), waitingBefore, seats.size(), freeSeatsBefore);
        }
    }

    /** On arrival, loads packages waiting in nearby receiving boxes into the train's storages. */
    private static void loadOutboundPackagesToTrain(MinecraftServer server, Train train, GlobalStation station) {
        if (station == null || station.blockEntityPos == null || train.owner == null) return;
        ServerLevel level = server.getLevel(station.blockEntityDimension);
        if (level == null) level = server.overworld();
        BlockPos center = station.blockEntityPos;
        List<net.neoforged.neoforge.items.IItemHandler> storages = trainItemStorage(train);
        if (storages.isEmpty()) return;
        var carrier = com.experiencedbutter.villagetransit.freight.CarrierRef.train(train.owner.toString());
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(server);
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-16, -8, -16), center.offset(16, 8, 16))) {
            if (!(level.getBlockEntity(p)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box)) {
                continue;
            }
            if (box.targetType() == 0 || box.targetPos().equals(BlockPos.ZERO)) continue;
            if (!box.targetPos().closerThan(center, 17.0)) continue;
            if (!"ACTIVE".equals(box.status())) continue;
            for (int slot = 0; slot < box.inventory.getSlots(); slot++) {
                ItemStack stack = box.inventory.getStackInSlot(slot);
                String target = null;
                boolean freight = false;
                if (com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.isPackage(stack)) {
                    target = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.targetAddress(stack);
                    freight = true;
                } else if (stack.getItem()
                        instanceof com.simibubi.create.content.logistics.box.PackageItem) {
                    target = com.simibubi.create.content.logistics.box.PackageItem.getAddress(stack);
                }
                if (target == null || target.isBlank() || target.equals(box.fullAddress())) continue;
                int original = stack.getCount();
                ItemStack remaining = stack.copy();
                for (var handler : storages) {
                    if (remaining.isEmpty()) break;
                    for (int s = 0; s < handler.getSlots() && !remaining.isEmpty(); s++) {
                        ItemStack offer = remaining.copy();
                        if (freight) {
                            com.experiencedbutter.villagetransit.freight.box.FreightPackageItem
                                    .setFirstCarrier(offer, carrier);
                        }
                        ItemStack leftover = handler.insertItem(s, offer, false);
                        int inserted = offer.getCount() - leftover.getCount();
                        if (inserted > 0) remaining = leftover.copy();
                    }
                }
                if (remaining.getCount() >= original) continue;
                int loaded = original - remaining.getCount();
                if (freight) {
                    wd.takePackageFromOrigin(
                            com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.packageId(stack),
                            carrier);
                }
                box.inventory.setStackInSlot(slot, remaining.isEmpty() ? ItemStack.EMPTY : remaining);
                box.setChanged();
                CreateVillageTransit.LOGGER.info("[freight] loaded {} outbound package(s) from box {} ({}) onto train {} -> {}",
                        loaded, box.fullAddress(), p.toShortString(), train.id, target);
            }
        }
    }

    /** On arrival, unloads train packages whose destination matches a nearby active receiving box. */
    private static void unloadPackagesAtStation(MinecraftServer server, Train train, GlobalStation station) {
        if (station == null || station.blockEntityPos == null) return;
        ServerLevel level = server.getLevel(station.blockEntityDimension);
        if (level == null) level = server.overworld();
        BlockPos center = station.blockEntityPos;
        List<net.neoforged.neoforge.items.IItemHandler> storages = trainItemStorage(train);
        if (storages.isEmpty()) return;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-16, -8, -16), center.offset(16, 8, 16))) {
            if (!(level.getBlockEntity(p)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box)) {
                continue;
            }
            if (!"ACTIVE".equals(box.status()) || !box.hasAddress()) continue;
            if (box.targetType() == 0 || box.targetPos().equals(BlockPos.ZERO)) continue;
            if (!box.targetPos().closerThan(center, 17.0)) continue;
            for (var handler : storages) {
                for (int s = 0; s < handler.getSlots(); s++) {
                    ItemStack stack = handler.getStackInSlot(s);
                    if (stack.isEmpty()) continue;
                    boolean matches;
                    if (com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.isPackage(stack)) {
                        matches = box.fullAddress().equals(
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.targetAddress(stack));
                    } else if (stack.getItem()
                            instanceof com.simibubi.create.content.logistics.box.PackageItem) {
                        matches = com.simibubi.create.content.logistics.box.PackageItem.matchAddress(stack,
                                box.fullAddress());
                    } else {
                        continue;
                    }
                    if (!matches) continue;
                    int slot = -1;
                    for (int i = 0; i < box.inventory.getSlots(); i++) {
                        if (box.inventory.getStackInSlot(i).isEmpty()) {
                            slot = i;
                            break;
                        }
                    }
                    if (slot < 0) continue;
                    ItemStack extracted = handler.extractItem(s, stack.getCount(), false);
                    if (extracted.isEmpty()) continue;
                    ItemStack remainder = box.inventory.insertItem(slot, extracted, false);
                    if (!remainder.isEmpty()) {
                        // Box rejected part/all (e.g. no space); try to return it to the train and drop leftovers.
                        for (var back : storages) {
                            if (remainder.isEmpty()) break;
                            remainder = back.insertItem(0, remainder, false);
                        }
                        if (!remainder.isEmpty()) net.minecraft.world.Containers.dropItemStack(level,
                                p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, remainder);
                    }
                    CreateVillageTransit.LOGGER.info("[freight] unloaded package from train {} into box {} ({})",
                            train.id, box.fullAddress(), p.toShortString());
                }
            }
        }
    }

    private static List<TrainManifest.SeatKey> findSeats(Train train) {
        List<TrainManifest.SeatKey> seats = new ArrayList<>();
        for (int carriageIndex = 0; carriageIndex < train.carriages.size(); carriageIndex++) {
            Carriage carriage = train.carriages.get(carriageIndex);
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null) {
                continue;
            }
            Contraption contraption = entity.getContraption();
            if (contraption == null) {
                continue;
            }
            for (BlockPos local : contraption.getSeats()) {
                StructureTemplate.StructureBlockInfo info = contraption.getBlocks().get(local);
                if (info != null && info.state().getBlock() instanceof PassengerSeatBlock) {
                    seats.add(new TrainManifest.SeatKey(carriageIndex, local.immutable()));
                }
            }
        }
        seats.sort(LAYOUT_ORDER);
        return seats;
    }

    /** Food shelf positions on the loaded carriages (same key shape as seats). */
    private static List<TrainManifest.SeatKey> findShelves(Train train) {
        List<TrainManifest.SeatKey> shelves = new ArrayList<>();
        for (int carriageIndex = 0; carriageIndex < train.carriages.size(); carriageIndex++) {
            Carriage carriage = train.carriages.get(carriageIndex);
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null) {
                continue;
            }
            Contraption contraption = entity.getContraption();
            if (contraption == null) {
                continue;
            }
            for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> entry : contraption.getBlocks().entrySet()) {
                if (entry.getValue().state().getBlock()
                        instanceof com.experiencedbutter.villagetransit.food.FoodShelfBlock) {
                    shelves.add(new TrainManifest.SeatKey(carriageIndex, entry.getKey().immutable()));
                }
            }
        }
        shelves.sort(LAYOUT_ORDER);
        return shelves;
    }
    /** Combined item handler of all mounted item storages (item vaults) of the train, or null if none are loaded. */
    static List<net.neoforged.neoforge.items.IItemHandler> trainItemStorage(Train train) {
        List<net.neoforged.neoforge.items.IItemHandler> handlers = new ArrayList<>();
        for (Carriage carriage : train.carriages) {
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null || entity.getContraption() == null) {
                continue;
            }
            var storage = entity.getContraption().getStorage();
            if (storage == null) {
                continue;
            }
            for (var entry : storage.getAllItemStorages().entrySet()) {
                if (entry.getValue() instanceof com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage) {
                    // food shelves are filled with normal portions separately, never with packaged food
                    continue;
                }
                handlers.add(entry.getValue());
            }
        }
        return handlers;
    }

    /** Mounted food shelf storages on the loaded carriages, in carriage/local order. */
    private static List<com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage> trainShelfStorages(Train train) {
        List<com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage> shelves = new ArrayList<>();
        for (Carriage carriage : train.carriages) {
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null || entity.getContraption() == null) {
                continue;
            }
            var storage = entity.getContraption().getStorage();
            if (storage == null) {
                continue;
            }
            // Only shelves need ordering. Collect just the shelf entries in one pass, then
            // perform the same stable Y-order sort without copying or comparing vaults.
            var shelfEntries = new java.util.ArrayList<java.util.Map.Entry<
                    net.minecraft.core.BlockPos, ?>>();
            for (var entry : storage.getAllItemStorages().entrySet()) {
                if (entry.getValue() instanceof com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage) {
                    shelfEntries.add(entry);
                }
            }
            shelfEntries.sort(SHELF_HEIGHT_ORDER);
            for (var entry : shelfEntries) {
                shelves.add((com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage) entry.getValue());
            }
        }
        return shelves;
    }

    private static Set<TrainManifest.SeatKey> findPlayerSeats(Train train) {
        return findPlayerSeatOwners(train).keySet();
    }

    /** Seat -> the player sitting on it, read from Create's seat mapping. */
    private static Map<TrainManifest.SeatKey, UUID> findPlayerSeatOwners(Train train) {
        Map<TrainManifest.SeatKey, UUID> occupied = new HashMap<>();
        for (int carriageIndex = 0; carriageIndex < train.carriages.size(); carriageIndex++) {
            Carriage carriage = train.carriages.get(carriageIndex);
            CarriageContraptionEntity entity = carriage.anyAvailableEntity();
            if (entity == null) {
                continue;
            }
            Contraption contraption = entity.getContraption();
            if (contraption == null) {
                continue;
            }
            final int carriageIndexFinal = carriageIndex;
            contraption.getSeatMapping().forEach((rider, index) -> {
                if (index == null || index < 0 || index >= contraption.getSeats().size()) {
                    return;
                }
                // Only real players occupy a seat for boarding purposes. Our decorative villagers
                // ride the seats of travellers; if their traveller is gone they must not block boarding.
                var ridden = entity.level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                        ? serverLevel.getEntity(rider) : null;
                if (ridden instanceof net.minecraft.server.level.ServerPlayer && !SeatNpcs.isNpc(ridden)) {
                    occupied.put(new TrainManifest.SeatKey(carriageIndexFinal, contraption.getSeats().get(index)), rider);
                }
            });        }
        return occupied;
    }

    private static void syncSeatMarkers(MinecraftServer server, VillageTransitData data, Train train) {
        Map<TrainManifest.SeatKey, UUID> owners = findPlayerSeatOwners(train);
        TrainManifest manifest = data.peekManifest(train.id);
        if (manifest == null) {
            if (owners.isEmpty()) {
                return;
            }
            manifest = data.manifest(train.id);
        }
        if (!owners.isEmpty() || SeatMarkers.hasMarkers(manifest)) {
            SeatMarkers.sync(manifest, owners, server);
            data.setDirty();
        }
        // Visual passengers are reconciled whenever the carriage is loaded, markers or not.
        SeatNpcs.sync(train, manifest);
    }

    // ------------------------------------------------------------------ penalties

    private static void penalise(MinecraftServer server, VillageTransitData data, Train train,
                                 VTConfig.Snapshot cfg, String reason) {
        penaliseById(server, data, train.id, cfg, reason);
    }

    private static void penaliseById(MinecraftServer server, VillageTransitData data, UUID trainId,
                                     VTConfig.Snapshot cfg, String reason) {
        TrainManifest manifest = data.peekManifest(trainId);
        if (manifest == null || manifest.isEmpty()) {
            return;
        }
        Vec3 pos = LAST_POS.get(trainId);
        ResourceKey<Level> dimension = LAST_DIM.get(trainId);
        // Without a known position fall back to "no distance", never to the world origin.
        GlobalPos accident = pos == null ? null
                : GlobalPos.of(dimension == null ? Level.OVERWORLD : dimension, BlockPos.containing(pos));
        long total = AccidentPenalty.total(manifest, accident, cfg);

        UUID owner = null;
        Train train = Create.RAILWAYS.trains.get(trainId);
        if (train != null) {
            owner = train.owner;
        }
        if (owner != null && total > 0) {
            data.addBalance(owner, -total);
            CreateVillageTransit.LOGGER.info("[penalty:{}] train {} owner {} -{}", reason, trainId, owner, total);
        }
    }
}
