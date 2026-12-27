package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.registry.ModBlockEntities;
import com.experiencedbutter.villagetransit.data.LampRecord;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.service.FreightWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.UUID;

/**
 * Persistence facade of a receiving box. It keeps the domain fields (market, suffix, mode,
 * owner, station, status, quarantine deadline) plus the Create-mailbox-style 18-slot storage.
 * The pure domain rules in {@link ReceivingBox} are wired to this facade in the GUI/binding step.
 */
public class ReceivingBoxBlockEntity extends BlockEntity implements net.minecraft.world.Container {

    public static final int SLOT_COUNT = 18;

    public final ItemStackHandler inventory = new ItemStackHandler(SLOT_COUNT) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            syncToClient();
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            // Connector-bound boxes pause automated package loading while not redstone-powered,
            // so packages can never be pulled into unintended containers (e.g. fuel chests).
            if (!playerExtraction && isConnectorBound() && getLevel() != null
                    && !getLevel().hasNeighborSignal(worldPosition)
                    && FreightPackageItem.isPackage(getStackInSlot(slot))) {
                return ItemStack.EMPTY;
            }
            ItemStack out = super.extractItem(slot, amount, simulate);
            if (!simulate && !out.isEmpty() && FreightPackageItem.isPackage(out)
                    && FreightPackageItem.firstCarrier(out).isEmpty()
                    && getLevel() instanceof ServerLevel sl
                    && com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                            .inPhysicalStructure(sl, worldPosition)) {
                var carrier = com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                        .structureCarrier(sl, worldPosition, null);
                if (carrier != null) {
                    FreightPackageItem.setFirstCarrier(out, carrier);
                }
            }
            return out;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            ItemStack remainder = super.insertItem(slot, stack, simulate);
            if (!simulate && remainder.getCount() != stack.getCount()) {
                processImmediately();
            }
            return remainder;
        }

    };

    private transient boolean playerExtraction;
    private final java.util.Set<String> portedOutboundIds = new java.util.HashSet<>();
    private transient com.simibubi.create.content.trains.station.GlobalStation linkedStation;
    private String marketName = "";
    private String selectedMarketName = "";
    private String suffix = "";
    private String fullAddress = "";
    private String mode = "";
    private String ownerKind = "";
    private String ownerId = "";
    private String stationId = "";
    private String status = "UNBOUND";
    private long createdAtMillis;
    private long quarantineUntilMillis;
    private String placedBy = "";
    private int targetType = 0;
    private BlockPos targetPos = BlockPos.ZERO;

    public ReceivingBoxBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RECEIVING_BOX.get(), pos, state);
        this.createdAtMillis = System.currentTimeMillis();
    }

    public boolean hasAddress() {
        return fullAddress != null && !fullAddress.isBlank();
    }

    public String marketName() { return marketName; }
    public String selectedMarketName() { return selectedMarketName; }
    public boolean isConnectorBound() { return targetType == 2; }
    public String suffix() { return suffix; }
    public String fullAddress() { return fullAddress; }
    public String mode() { return mode; }
    public String ownerKind() { return ownerKind; }
    public String ownerId() { return ownerId; }
    public String stationId() { return stationId; }
    public String status() { return status; }
    public long createdAtMillis() { return createdAtMillis; }
    public long quarantineUntilMillis() { return quarantineUntilMillis; }
    public String placedBy() { return placedBy; }
    public int targetType() { return targetType; }
    public BlockPos targetPos() { return targetPos; }

    public void setPlacedBy(UUID playerId) {
        this.placedBy = playerId == null ? "" : playerId.toString();
    }

    public void setAddress(String marketName, String suffix, String fullAddress, String mode,
                           String ownerKind, String ownerId, String stationId, String status,
                           long quarantineUntilMillis) {
        this.marketName = safe(marketName);
        if (!this.marketName.isBlank()) {
            this.selectedMarketName = this.marketName;
        }
        this.suffix = safe(suffix);
        this.fullAddress = safe(fullAddress);
        this.mode = safe(mode);
        this.ownerKind = safe(ownerKind);
        this.ownerId = safe(ownerId);
        this.stationId = safe(stationId);
        this.status = status == null || status.isBlank() ? "UNBOUND" : status;
        this.quarantineUntilMillis = Math.max(0L, quarantineUntilMillis);
        setChanged();
        syncToClient();
    }

    public void setStatus(String status) {
        this.status = status == null || status.isBlank() ? "UNBOUND" : status;
        setChanged();
        syncToClient();
    }

    public void setTarget(int type, BlockPos pos) {
        this.targetType = Math.max(0, type);
        this.targetPos = pos == null ? BlockPos.ZERO : pos.immutable();
        setChanged();
        syncToClient();
    }

    /** Persists the market selected in the GUI so closing/reopening the screen keeps it. */
    public String selectMarket(FreightWorldData wd, String rawMarket) {
        var market = findMarket(wd, rawMarket);
        if (market == null) {
            return rawMarket == null || rawMarket.isBlank() ? "market_required" : "market_not_found";
        }
        this.selectedMarketName = market.name();
        setChanged();
        syncToClient();
        return "selected " + market.name();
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

    /**
     * Server-side village-mode binding using the selected Create station/connector and the
     * platform lamp that links it to a village station. Market binding UI/org mode is layered
     * on top later; this gives the block a working end-to-end address path for testing.
     */
    public String bindVillageAddress(ServerLevel level, FreightWorldData wd, String rawMarket, String suffix) {
        if (level == null || wd == null || targetType == 0 || targetPos.equals(BlockPos.ZERO)) {
            return "target_not_selected";
        }
        if (hasAddress()) {
            if (!clearExpiredQuarantine()) {
                return "QUARANTINE".equals(status) ? "address_quarantined" : "already_bound";
            }
        }
        var market = findMarket(wd, rawMarket);
        if (market == null) {
            return rawMarket == null || rawMarket.isBlank() ? "market_required" : "market_not_found";
        }
        VillageTransitData data = VillageTransitData.get(level.getServer());
        boolean matchedTargetLamp = false;
        for (var entry : data.lampEntries()) {
            LampRecord lamp = entry.getValue();
            boolean matches = targetType == 1
                    ? lamp.hasTrainStation() && lamp.trainStationPos.dimension().equals(level.dimension())
                    && lamp.trainStationPos.pos().equals(targetPos)
                    : lamp.hasConnector() && lamp.connectorPos.dimension().equals(level.dimension())
                    && lamp.connectorPos.pos().equals(targetPos);
            if (!matches) {
                continue;
            }
            matchedTargetLamp = true;
            if (!lamp.hasVillage()) {
                continue;
            }
            String ownerId = lamp.village.dimension().location() + "@" + lamp.village.pos().toShortString();
            TradeEntityRef owner = TradeEntityRef.village(ownerId);
            AddressRegistry.Result result = wd.state().addresses().bind(market.name(), suffix, owner,
                    AddressRegistry.Mode.VILLAGE, getBlockPos().toShortString(),
                    System.currentTimeMillis(), wd.settings());
            if (!result.accepted()) {
                return result.reason();
            }
            wd.state().syncMarketMembershipsFromAddresses();
            wd.markDirty();
            setAddress(market.name(), result.binding().suffix(), result.binding().fullAddress(), "VILLAGE",
                    "VILLAGE", ownerId, getBlockPos().toShortString(), "ACTIVE", 0L);
            return "bound " + result.binding().fullAddress();
        }
        com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.warn(
                "[freight] receiving box bind failed: targetType={} target={} matchedTargetLamp={} lamps={}",
                targetType, targetPos, matchedTargetLamp, data.lampEntries().size());
        return matchedTargetLamp
                ? "lamp_has_no_village_station: 站台灯第一行需要绑定村庄站点"
                : "target_not_linked_to_lamp: 请先用站台灯第二行绑定这个站点/连接器";
    }

    /** Organization-mode binding: resolve the lamp -> organization trade station owner and bind the address. */
    public String bindOrganizationAddress(ServerLevel level, FreightWorldData wd, String rawMarket, String suffix) {
        return bindOrganizationAddress(level, wd, rawMarket, suffix, null);
    }

    public String bindOrganizationAddress(ServerLevel level, FreightWorldData wd, String rawMarket,
                                          String suffix, String actor) {
        if (level == null || wd == null || targetType == 0 || targetPos.equals(BlockPos.ZERO)) {
            return "target_not_selected";
        }
        if (hasAddress()) {
            if (!clearExpiredQuarantine()) {
                return "QUARANTINE".equals(status) ? "address_quarantined" : "already_bound";
            }
        }
        var market = findMarket(wd, rawMarket);
        if (market == null) {
            return rawMarket == null || rawMarket.isBlank() ? "market_required" : "market_not_found";
        }
        VillageTransitData data = VillageTransitData.get(level.getServer());
        boolean matchedTargetLamp = false;
        for (var entry : data.lampEntries()) {
            LampRecord lamp = entry.getValue();
            boolean matches = targetType == 1
                    ? lamp.hasTrainStation() && lamp.trainStationPos.dimension().equals(level.dimension())
                    && lamp.trainStationPos.pos().equals(targetPos)
                    : lamp.hasConnector() && lamp.connectorPos.dimension().equals(level.dimension())
                    && lamp.connectorPos.pos().equals(targetPos);
            if (!matches) {
                continue;
            }
            matchedTargetLamp = true;
            if (!lamp.hasTradeStation()) {
                continue;
            }
            var stationLevel = level.getServer().getLevel(lamp.tradeStationPos.dimension());
            if (stationLevel == null || !stationLevel.isLoaded(lamp.tradeStationPos.pos())
                    || !(stationLevel.getBlockEntity(lamp.tradeStationPos.pos())
                    instanceof com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity station)
                    || station.organizationId().isBlank()) {
                return "trade_station_not_bound_to_organization";
            }
            String orgId = station.organizationId();
            var organization = wd.state().organization(orgId).orElse(null);
            if (organization == null) {
                return "organization_not_found";
            }
            if (actor != null && !actor.isBlank()
                    && !organization.leaderId().equals(actor) && !organization.members().contains(actor)) {
                return "not_organization_member";
            }
            TradeEntityRef owner = TradeEntityRef.organization(orgId);
            AddressRegistry.Result result = wd.state().addresses().bind(market.name(), suffix, owner,
                    AddressRegistry.Mode.ORGANIZATION, getBlockPos().toShortString(),
                    System.currentTimeMillis(), wd.settings());
            if (!result.accepted()) {
                return result.reason();
            }
            wd.state().syncMarketMembershipsFromAddresses();
            wd.markDirty();
            setAddress(market.name(), result.binding().suffix(), result.binding().fullAddress(), "ORGANIZATION",
                    "ORGANIZATION", orgId, getBlockPos().toShortString(), "ACTIVE", 0L);
            return "bound " + result.binding().fullAddress();
        }
        com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.warn(
                "[freight] receiving box org bind failed: targetType={} target={} matchedTargetLamp={} lamps={}",
                targetType, targetPos, matchedTargetLamp, data.lampEntries().size());
        return matchedTargetLamp
                ? "lamp_has_no_trade_station: 站台灯第一行需要绑定交易站"
                : "target_not_linked_to_lamp: 请先用站台灯第二行绑定这个站点/连接器";
    }

    /** Renames the address suffix; the old address enters the AddressRegistry quarantine. */
    private static com.experiencedbutter.villagetransit.freight.state.Market findMarket(
            FreightWorldData wd, String rawMarket) {
        if (rawMarket == null || rawMarket.isBlank()) {
            return null;
        }
        String query = rawMarket.trim();
        var named = wd.state().marketByName(query).orElse(null);
        if (named != null) {
            return named;
        }
        var byId = wd.state().markets().get(query);
        if (byId != null) {
            return byId;
        }
        for (var m : wd.state().markets().values()) {
            if (m.id().equalsIgnoreCase(query) || m.name().equalsIgnoreCase(query)) {
                return m;
            }
        }
        return null;
    }

    public String renameAddress(FreightWorldData wd, String newSuffix) {
        if (wd == null) {
            return "invalid_request";
        }
        if (!hasAddress()) {
            return "not_bound";
        }
        if (!"ACTIVE".equals(status)) {
            return "QUARANTINE".equals(status) && System.currentTimeMillis() >= quarantineUntilMillis
                    ? "quarantine_expired_rebind" : "address_not_active";
        }
        AddressRegistry.Result result = wd.state().addresses().rename(fullAddress, newSuffix,
                System.currentTimeMillis(), wd.settings());
        if (!result.accepted()) {
            return result.reason();
        }
        wd.state().syncMarketMembershipsFromAddresses();
        wd.markDirty();
        setAddress(marketName, result.binding().suffix(), result.binding().fullAddress(), mode,
                ownerKind, ownerId, stationId, "ACTIVE", 0L);
        return "renamed " + result.binding().fullAddress();
    }

    /** Clears an expired quarantine so the box can bind a new market/suffix again. */
    private boolean clearExpiredQuarantine() {
        if (!"QUARANTINE".equals(status)) {
            return false;
        }
        if (quarantineUntilMillis > 0L && System.currentTimeMillis() < quarantineUntilMillis) {
            return false;
        }
        marketName = "";
        suffix = "";
        fullAddress = "";
        mode = "";
        ownerKind = "";
        ownerId = "";
        stationId = "";
        status = "UNBOUND";
        quarantineUntilMillis = 0L;
        setChanged();
        syncToClient();
        return true;
    }

    /** Permanently disables this box address (removed/unbound): address enters 24h quarantine. */
    public String unbindAddress(FreightWorldData wd) {
        if (wd == null) {
            return "invalid_request";
        }
        if (!hasAddress()) {
            return "not_bound";
        }
        if ("QUARANTINE".equals(status)) {
            return "already_quarantined";
        }
        AddressRegistry.Result result = wd.state().addresses().remove(fullAddress,
                System.currentTimeMillis(), wd.settings());
        if (!result.accepted()) {
            return result.reason();
        }
        wd.state().syncMarketMembershipsFromAddresses();
        wd.markDirty();
        long until = result.binding() == null ? 0L : result.binding().quarantineUntilMillis();
        this.quarantineUntilMillis = until;
        setStatus("QUARANTINE");
        return "quarantined " + fullAddress + " until " + until;
    }

    private int linkCheckCounter;

    /**
     * Periodically re-validates the bound target when its chunk is loaded: a removed target
     * suspends the address (reserved, no receive), and a restored target resumes it.
     */
    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, ReceivingBoxBlockEntity box) {
        if (++box.linkCheckCounter < 20) {
            return;
        }
        box.linkCheckCounter = 0;
        FreightWorldData wdForPackages = FreightWorldData.get(level.getServer());
        box.processPackages(wdForPackages);
        try {
            box.syncMailboxPort(level, wdForPackages);
        } catch (RuntimeException e) {
            com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.warn(
                    "[freight] mailbox port sync failed at {}: {}", pos, e.getMessage());
        }
        if (!box.hasAddress() || box.targetType == 0 || box.targetPos.equals(BlockPos.ZERO)) {
            return;
        }
        if (!"ACTIVE".equals(box.status()) && !"SUSPENDED".equals(box.status())) {
            return;
        }
        if (!level.isLoaded(box.targetPos)) {
            return;
        }
        boolean valid = com.experiencedbutter.villagetransit.food.DispenserTargets.classify(level, box.targetPos) == box.targetType;
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        if (!valid && "ACTIVE".equals(box.status())) {
            var result = wd.state().addresses().suspend(box.fullAddress(), System.currentTimeMillis());
            if (result.accepted()) {
                box.setStatus("SUSPENDED");
                wd.markDirty();
            }
        } else if (valid && "SUSPENDED".equals(box.status())) {
            var result = wd.state().addresses().resume(box.fullAddress(), System.currentTimeMillis());
            if (result.accepted()) {
                box.setStatus("ACTIVE");
                wd.markDirty();
            }
        }
    }

    /**
     * Processes freight packages currently in the box slots. Only packages whose target
     * matches this box's active address are settled (at most once); successfully settled
     * packages are consumed, failures/wrong addresses remain stored.
     */
    public int processPackages(FreightWorldData wd) {
        if (wd == null || !hasAddress() || !"ACTIVE".equals(status)) {
            return 0;
        }
        PackageSettlement callback = wd.settlementCallbackFor(fullAddress);
        int processed = 0;
        // FreightState.orders() returns a defensive snapshot. Plain Create packages may
        // inspect it for several inventory slots, so lazily take one snapshot per processing
        // pass instead of copying the complete order map once per slot.
        java.util.Map<String, com.experiencedbutter.villagetransit.freight.FreightOrder> orderSnapshot = null;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (FreightPackageItem.isPackage(stack) && FreightPackageItem.virtual(stack)) {
                var linked = wd.state().order(FreightPackageItem.orderId(stack)).orElse(null);
                if (linked == null
                        || linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED
                        || linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED
                        || linked.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED) {
                    inventory.setStackInSlot(i, ItemStack.EMPTY);
                    setChanged();
                    wd.markDirty();
                    continue;
                }
            }
            if (!FreightPackageItem.isPackage(stack)) {
                // Plain Create logistics packages (e.g. produced by a Stock Ticker request) can also
                // settle an order whose delivery address matches this box.
                if (stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem
                        && com.simibubi.create.content.logistics.box.PackageItem.matchAddress(stack, fullAddress)) {
                    if (com.experiencedbutter.villagetransit.freight.service.VillageMailboxService
                            .isSettledCreatePackage(stack)) {
                        continue;
                    }
                    java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
                    var handler = com.simibubi.create.content.logistics.box.PackageItem.getContents(stack);
                    for (int s = 0; s < handler.getSlots(); s++) {
                        ItemStack part = handler.getStackInSlot(s);
                        if (part.isEmpty()) continue;
                        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(part.getItem()).toString();
                        contents.merge(id, part.getCount(), Integer::sum);
                    }
                    if (!contents.isEmpty()) {
                        if (orderSnapshot == null) {
                            orderSnapshot = wd.state().orders();
                        }
                        var order = orderSnapshot.values().stream()
                                .filter(o -> o.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED
                                        && o.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED
                                        && o.status() != com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED
                                        && o.deliveryAddresses().contains(fullAddress))
                                .filter(o -> com.experiencedbutter.villagetransit.freight.service.VillageMailboxService
                                        .packageMatchesOrder(o, contents))
                                .findFirst().orElse(null);
                        if (order != null) {
                            long now = System.currentTimeMillis();
                            String newId = "pkg-create-" + java.util.UUID.randomUUID();
                            var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                                    newId, order.id(), fullAddress, false, contents, now);
                            pkg.takeFromOrigin(com.experiencedbutter.villagetransit.freight.CarrierRef
                                    .manualPlayer("create_logistics"), now, wd.settings());
                            pkg.markArrivedAtDestination();
                            if (wd.state().putPackage(pkg)) wd.markDirty();
                            var result = wd.settlePackage(pkg);
                            if (result.settled()) {
                                com.experiencedbutter.villagetransit.freight.service.VillageMailboxService
                                        .markSettledCreatePackage(stack);
                                inventory.setStackInSlot(i, stack);
                                processed++;
                            }
                        }
                    }
                }
                continue;
            }
            if (!fullAddress.equals(FreightPackageItem.targetAddress(stack))) {
                continue;
            }
            wd.markPackageArrived(FreightPackageItem.packageId(stack));
            var packageCallback = wd.settlementCallbackFor(fullAddress,
                    FreightPackageItem.firstCarrier(stack).orElse(null));
            SettlementOutcome outcome = packageCallback.settle(FreightPackageItem.packageId(stack),
                    FreightPackageItem.orderId(stack), FreightPackageItem.virtual(stack));
            if (outcome.settled()) {
                inventory.setStackInSlot(i, ItemStack.EMPTY);
                processed++;
            }
        }
        if (processed > 0) {
            setChanged();
            wd.markDirty();
        }
        return processed;
    }

    /**
     * Stamps the first carrier onto a package item taken out of a box by a player. Only boxes
     * that are not the package's destination (origin/storage boxes) stamp the carrier once.
     */
    public static void stampCarrierOnPlayerTake(net.minecraft.world.level.Level level, BlockPos pos,
                                                ItemStack stack, net.minecraft.world.entity.player.Player player) {
        if (!(level instanceof ServerLevel serverLevel) || player == null) {
            return;
        }
        if (!FreightPackageItem.isPackage(stack)) {
            return;
        }
        if (!(serverLevel.getBlockEntity(pos) instanceof ReceivingBoxBlockEntity box)) {
            return;
        }
        if (box.fullAddress().equals(FreightPackageItem.targetAddress(stack))) {
            return;
        }
        var existing = FreightPackageItem.firstCarrier(stack);
        boolean inStructure = com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                .inPhysicalStructure(serverLevel, pos)
                || com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                        .playerInPhysicalStructure(player);
        com.experiencedbutter.villagetransit.freight.CarrierRef carrier;
        if (existing.isPresent()) {
            var old = existing.get();
            boolean upgradeToDriver = inStructure
                    && old.kind() == com.experiencedbutter.villagetransit.freight.CarrierRef.Kind.PHYSICAL_STRUCTURE
                    && old.driverId() == null;
            if (!upgradeToDriver) {
                return;
            }
            carrier = com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                    .structureCarrier(serverLevel, pos, player);
            if (carrier == null) {
                return;
            }
        } else if (inStructure) {
            carrier = com.experiencedbutter.villagetransit.freight.service.FreightCarrierCapture
                    .structureCarrier(serverLevel, pos, player);
            if (carrier == null) {
                carrier = com.experiencedbutter.villagetransit.freight.CarrierRef.manualPlayer(
                        player.getGameProfile().getName());
            }
        } else {
            carrier = com.experiencedbutter.villagetransit.freight.CarrierRef.manualPlayer(
                    player.getGameProfile().getName());
        }
        FreightPackageItem.setFirstCarrier(stack, carrier);
        com.experiencedbutter.villagetransit.freight.service.FreightWorldData
                .get(serverLevel.getServer())
                .takePackageFromOrigin(FreightPackageItem.packageId(stack), carrier);
    }

    // ------------------------------------------------------------------ Container (GUI slots)
    @Override
    public int getContainerSize() {
        return inventory.getSlots();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (!inventory.getStackInSlot(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < inventory.getSlots() ? inventory.getStackInSlot(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= inventory.getSlots() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        playerExtraction = true;
        try {
            return inventory.extractItem(slot, amount, false);
        } finally {
            playerExtraction = false;
        }
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= inventory.getSlots()) {
            return ItemStack.EMPTY;
        }
        ItemStack out = inventory.getStackInSlot(slot);
        inventory.setStackInSlot(slot, ItemStack.EMPTY);
        return out;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot >= 0 && slot < inventory.getSlots()) {
            inventory.setStackInSlot(slot, stack);
            processImmediately();
        }
    }

    private void processImmediately() {
        if (getLevel() instanceof ServerLevel sl && sl.getServer() != null) {
            try {
                var wd = FreightWorldData.get(sl.getServer());
                processPackages(wd);
                syncMailboxPort(sl, wd);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * Registers this receiving box as a real Create package port on its bound station and
     * mirrors outbound packages into the port's offline buffer. Create's own
     * GlobalStation.runMailTransfer then loads/unloads mail at station stops without any
     * chunk scanning (and works while the box chunk is unloaded through offlineBuffer).
     */
    private void syncMailboxPort(ServerLevel level, FreightWorldData wd) {
        if (fullAddress.isBlank() || !"ACTIVE".equals(status)) {
            deregisterPort();
            return;
        }
        wd.registerMailbox(fullAddress, worldPosition);
        com.simibubi.create.content.trains.station.GlobalStation station = findBoundStation(level);
        if (station == null) station = linkedStation;
        if (station == null) return;
        if (linkedStation != station) {
            deregisterPort();
            linkedStation = station;
        }
        var port = linkedStation.connectedPorts.computeIfAbsent(worldPosition,
                p -> new com.simibubi.create.content.trains.station.GlobalPackagePort());
        if (port.offlineBuffer == null) {
            port.offlineBuffer = new net.neoforged.neoforge.items.ItemStackHandler(SLOT_COUNT);
        }
        port.address = fullAddress;
        var buffer = port.offlineBuffer;
        // 1) Deliveries inserted by Create's mail transfer into offlineBuffer -> box inventory.
        for (int i = 0; i < buffer.getSlots(); i++) {
            ItemStack stack = buffer.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            String target = null;
            if (FreightPackageItem.isPackage(stack)) target = FreightPackageItem.targetAddress(stack);
            else if (stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem)
                target = com.simibubi.create.content.logistics.box.PackageItem.getAddress(stack);
            if (target == null || !target.equals(fullAddress)) continue;
            int empty = -1;
            for (int b = 0; b < inventory.getSlots(); b++) {
                if (inventory.getStackInSlot(b).isEmpty()) { empty = b; break; }
            }
            if (empty < 0) continue;
            ItemStack extracted = buffer.extractItem(i, stack.getCount(), false);
            ItemStack remainder = inventory.insertItem(empty, extracted, false);
            if (!remainder.isEmpty()) buffer.insertItem(i, remainder, false);
            setChanged();
            syncToClient();
        }
        // 2) Mirror outbound package copies (custom FreightPackageItem + Create PackageItem) into
        // offlineBuffer so Create's runMailTransfer can load them onto a train.
        java.util.Set<String> bufferIds = new java.util.HashSet<>();
        for (int i = 0; i < buffer.getSlots(); i++) {
            ItemStack st = buffer.getStackInSlot(i);
            String key = packageKey(st);
            if (key != null) bufferIds.add(key);
        }
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!isAnyPackage(stack)) continue;
            String target = packageTarget(stack);
            if (target == null || target.isBlank() || target.equals(fullAddress)) continue;
            String pid = packageKey(stack);
            if (pid == null && stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem) {
                pid = "cv-create-" + java.util.UUID.randomUUID();
                String assigned = pid;
                stack.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        net.minecraft.world.item.component.CustomData.EMPTY,
                        data -> data.update(tag -> tag.putString("cv_outbound_id", assigned)));
                inventory.setStackInSlot(slot, stack);
                setChanged();
                syncToClient();
            }
            if (pid == null) continue;
            if (portedOutboundIds.contains(pid)) {
                if (!bufferIds.contains(pid)) {
                    // Create mail transfer removed it from offlineBuffer -> loaded onto the train.
                    inventory.setStackInSlot(slot, ItemStack.EMPTY);
                    portedOutboundIds.remove(pid);
                    setChanged();
                    syncToClient();
                    com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                            "[freight] mailbox port {} handed package {} to Create mail transfer",
                            fullAddress, pid);
                }
            } else if (!bufferIds.contains(pid)) {
                int empty = -1;
                for (int i = 0; i < buffer.getSlots(); i++) {
                    if (buffer.getStackInSlot(i).isEmpty()) { empty = i; break; }
                }
                if (empty >= 0) {
                    buffer.setStackInSlot(empty, stack.copy());
                    portedOutboundIds.add(pid);
                    bufferIds.add(pid);
                }
            }
        }
        // Player removed an outbound package from the box before any train took it.
        java.util.Set<String> boxIds = new java.util.HashSet<>();
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack st = inventory.getStackInSlot(slot);
            String key = packageKey(st);
            if (key != null) boxIds.add(key);
        }
        for (String pid : new java.util.ArrayList<>(portedOutboundIds)) {
            if (!boxIds.contains(pid)) {
                for (int i = 0; i < buffer.getSlots(); i++) {
                    ItemStack st = buffer.getStackInSlot(i);
                    if (pid.equals(packageKey(st))) {
                        buffer.setStackInSlot(i, ItemStack.EMPTY);
                    }
                }
                portedOutboundIds.remove(pid);
            }
        }
    }

    private static boolean isAnyPackage(ItemStack stack) {
        return FreightPackageItem.isPackage(stack)
                || stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem;
    }

    private static String packageTarget(ItemStack stack) {
        if (FreightPackageItem.isPackage(stack)) return FreightPackageItem.targetAddress(stack);
        if (stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem) {
            return com.simibubi.create.content.logistics.box.PackageItem.getAddress(stack);
        }
        return null;
    }

    private static String packageKey(ItemStack stack) {
        if (FreightPackageItem.isPackage(stack)) return FreightPackageItem.packageId(stack);
        if (stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem) {
            var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (data != null) {
                String id = data.copyTag().getString("cv_outbound_id");
                if (!id.isBlank()) return id;
            }
        }
        return null;
    }

    private void deregisterPort() {
        if (linkedStation != null) {
            linkedStation.connectedPorts.remove(worldPosition);
            linkedStation = null;
        }
    }

    /** Debug addon access to the currently linked Create mailbox port/station. */
    public com.simibubi.create.content.trains.station.GlobalPackagePort debugPort() {
        return linkedStation == null ? null : linkedStation.connectedPorts.get(worldPosition);
    }

    public com.simibubi.create.content.trains.station.GlobalStation debugStation() {
        return linkedStation;
    }

    private com.simibubi.create.content.trains.station.GlobalStation findBoundStation(ServerLevel level) {
        if (targetPos.equals(BlockPos.ZERO)) return null;
        if (level.getBlockEntity(targetPos)
                instanceof com.simibubi.create.content.trains.station.StationBlockEntity st) {
            return st.getStation();
        }
        com.simibubi.create.content.trains.station.StationBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(targetPos.offset(-16, -8, -16), targetPos.offset(16, 8, 16))) {
            if (level.getBlockEntity(p)
                    instanceof com.simibubi.create.content.trains.station.StationBlockEntity st) {
                double d = p.distSqr(targetPos);
                if (d < bestDist) { bestDist = d; best = st; }
            }
        }
        return best == null ? null : best.getStation();
    }

    /** True when the box holds any package whose destination is not this box's own address. */
    public boolean hasOutboundPackages() {
        String own = fullAddress == null ? "" : fullAddress;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            String target = null;
            if (FreightPackageItem.isPackage(stack)) {
                target = FreightPackageItem.targetAddress(stack);
            } else if (stack.getItem() instanceof com.simibubi.create.content.logistics.box.PackageItem) {
                target = com.simibubi.create.content.logistics.box.PackageItem.getAddress(stack);
            }
            if (target != null && !target.isBlank() && !target.equals(own)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < inventory.getSlots(); i++) {
            inventory.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    @Override
    public boolean stillValid(net.minecraft.world.entity.player.Player player) {
        return level != null && !level.isClientSide
                && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5) <= 64.0;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Inventory", inventory.serializeNBT(registries));
        tag.putString("MarketName", safe(marketName));
        tag.putString("SelectedMarketName", safe(selectedMarketName));
        tag.putString("Suffix", safe(suffix));
        tag.putString("FullAddress", safe(fullAddress));
        tag.putString("Mode", safe(mode));
        tag.putString("OwnerKind", safe(ownerKind));
        tag.putString("OwnerId", safe(ownerId));
        tag.putString("StationId", safe(stationId));
        tag.putString("Status", safe(status));
        tag.putLong("CreatedAtMillis", createdAtMillis);
        tag.putLong("QuarantineUntilMillis", quarantineUntilMillis);
        tag.putString("PlacedBy", safe(placedBy));
        tag.putInt("TargetType", targetType);
        tag.putLong("TargetPos", targetPos.asLong());
        var ported = new net.minecraft.nbt.ListTag();
        for (String id : portedOutboundIds) ported.add(net.minecraft.nbt.StringTag.valueOf(id));
        tag.put("PortedOutboundIds", ported);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
        marketName = tag.getString("MarketName");
        selectedMarketName = tag.getString("SelectedMarketName");
        suffix = tag.getString("Suffix");
        fullAddress = tag.getString("FullAddress");
        mode = tag.getString("Mode");
        ownerKind = tag.getString("OwnerKind");
        ownerId = tag.getString("OwnerId");
        stationId = tag.getString("StationId");
        status = tag.contains("Status") ? tag.getString("Status") : "UNBOUND";
        createdAtMillis = tag.getLong("CreatedAtMillis");
        quarantineUntilMillis = tag.getLong("QuarantineUntilMillis");
        placedBy = tag.getString("PlacedBy");
        targetType = tag.getInt("TargetType");
        targetPos = BlockPos.of(tag.getLong("TargetPos"));
        portedOutboundIds.clear();
        var ported = tag.getList("PortedOutboundIds", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < ported.size(); i++) portedOutboundIds.add(ported.getString(i));
    }

    /** Called when the block is actually broken/replaced (not when the chunk merely unloads). */
    public void deregisterPortOnBreak() {
        deregisterPort();
    }
}
