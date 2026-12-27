package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.box.FreightPackageItem;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.station.GlobalPackagePort;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Global mailbox processing hooked around Create's own GlobalStation.runMailTransfer.
 * Works without loading the receiving box chunk or its block entity: Create's
 * GlobalPackagePort.offlineBuffer is the persistent transport buffer for each mailbox port.
 */
public final class VillageMailboxService {

    private VillageMailboxService() {
    }

    private static final Map<String, java.util.Set<String>> KEPT_REPORTED = new java.util.concurrent.ConcurrentHashMap<>();

    public static String packageLogKey(ItemStack stack) {
        if (FreightPackageItem.isPackage(stack)) return "f:" + FreightPackageItem.packageId(stack);
        if (stack.getItem() instanceof PackageItem) {
            var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (data != null) {
                String id = data.copyTag().getString("cv_outbound_id");
                if (!id.isBlank()) return "c:" + id;
            }
            return "c:" + PackageItem.getAddress(stack) + ":" + PackageItem.getOrderId(stack)
                    + ":" + PackageItem.getIndex(stack) + ":" + stack.getCount();
        }
        return "x:" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + ":" + stack.getCount();
    }

    public static boolean isSettledCreatePackage(ItemStack stack) {
        if (!(stack.getItem() instanceof PackageItem)) return false;
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean("cv_settled");
    }

    public static void markSettledCreatePackage(ItemStack stack) {
        stack.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY,
                data -> data.update(tag -> tag.putBoolean("cv_settled", true)));
    }

    private static boolean firstKeptReport(java.util.Set<String> reported, String key) {
        return reported.add(key);
    }

    /**
     * A Create package may contain only part of a multi-package order (e.g. 1024 bread split
     * into 576 + 448 by packagers). Match when every contained item belongs to the order and
     * at least one line still needs some of it; FreightOrder.applyDelivery handles PARTIAL.
     */
    public static boolean packageMatchesOrder(com.experiencedbutter.villagetransit.freight.FreightOrder order,
                                               Map<String, Integer> contents) {
        boolean anyNeeded = false;
        for (var entry : contents.entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) continue;
            var line = order.lines().stream()
                    .filter(l -> l.itemId().equals(entry.getKey())).findFirst().orElse(null);
            if (line == null) return false;
            if (line.remaining() > 0) anyNeeded = true;
        }
        return anyNeeded;
    }

    /** Organization receiving boxes keep physical goods of settled packages for withdrawal. */
    public static void recordSettledGoods(FreightWorldData wd, String address, String packageKey,
                                          Map<String, Integer> contents) {
        if (wd == null || address == null || address.isBlank() || contents == null || contents.isEmpty()) return;
        boolean orgBox = wd.state().addresses().findActive(address)
                .map(b -> b.mode() == com.experiencedbutter.villagetransit.freight.AddressRegistry.Mode.ORGANIZATION)
                .orElse(false);
        if (orgBox) {
            boolean credited = wd.creditOverflowOnce(address, packageKey, contents);
            int total = contents.values().stream().mapToInt(Integer::intValue).sum();
            CreateVillageTransit.LOGGER.info("[freight] mailbox {} {} {} settled item(s) into withdrawable overflow: {}",
                    address, credited ? "recorded" : "already recorded", total, contents);
        }
    }

    public static void beforeMailTransfer(GlobalStation station) {
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null || station == null) return;
            FreightWorldData wd = FreightWorldData.get(server);
            Train train = station.getPresentTrain();
            CarrierRef carrier = train != null && train.owner != null
                    ? CarrierRef.train(train.owner.toString())
                    : CarrierRef.manualPlayer("create_train");
            for (Map.Entry<BlockPos, GlobalPackagePort> entry : station.connectedPorts.entrySet()) {
                GlobalPackagePort port = entry.getValue();
                if (port == null || port.offlineBuffer == null) continue;
                if (!wd.isMailboxPort(entry.getKey(), port.address)) continue;
                for (var pending : wd.pendingWaybillsForSeller(port.address)) {
                    if (wd.state().packageById(pending.packageId()).isEmpty()) {
                        var pkg = FreightPackage.inBox(pending.packageId(), pending.orderId(),
                                pending.targetAddress(), true, Map.of(), System.currentTimeMillis());
                        wd.state().putPackage(pkg);
                    }
                    ItemStack stack = FreightPackageItem.create(pending.packageId(), pending.orderId(),
                            pending.targetAddress(), true, Map.of());
                    FreightPackageItem.setFirstCarrier(stack, carrier);
                    ItemStackHandler buffer = port.offlineBuffer;
                    int slot = -1;
                    for (int i = 0; i < buffer.getSlots(); i++) {
                        if (buffer.getStackInSlot(i).isEmpty()) { slot = i; break; }
                    }
                    if (slot < 0) break;
                    buffer.setStackInSlot(slot, stack);
                    wd.takePackageFromOrigin(pending.packageId(), carrier);
                    wd.removePendingWaybill(pending.packageId());
                    CreateVillageTransit.LOGGER.info(
                            "[freight] mailbox {} offered waybill {} to Create mail transfer -> {}",
                            port.address, pending.packageId(), pending.targetAddress());
                    break;
                }
            }
            wd.markDirty();
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.warn("[freight] mailbox beforeMailTransfer failed: {}", e.getMessage());
        }
    }

    public static void afterMailTransfer(GlobalStation station) {
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null || station == null) return;
            FreightWorldData wd = FreightWorldData.get(server);
            for (Map.Entry<BlockPos, GlobalPackagePort> entry : station.connectedPorts.entrySet()) {
                GlobalPackagePort port = entry.getValue();
                if (port == null || port.offlineBuffer == null) continue;
                if (!wd.isMailboxPort(entry.getKey(), port.address)) continue;
                ItemStackHandler buffer = port.offlineBuffer;
                java.util.Set<String> reported = KEPT_REPORTED.computeIfAbsent(port.address,
                        k -> new java.util.HashSet<>());
                java.util.Set<String> keptNow = new java.util.HashSet<>();
                for (int i = 0; i < buffer.getSlots(); i++) {
                    ItemStack stack = buffer.getStackInSlot(i);
                    if (stack.isEmpty()) continue;
                    if (FreightPackageItem.isPackage(stack)) {
                        String target = FreightPackageItem.targetAddress(stack);
                        if (!port.address.equals(target)) continue;
                        String packageId = FreightPackageItem.packageId(stack);
                        String orderId = FreightPackageItem.orderId(stack);
                        boolean virtual = FreightPackageItem.virtual(stack);
                        wd.markPackageArrived(packageId);
                        var result = wd.settleIncomingPackage(packageId, orderId, virtual, port.address,
                                FreightPackageItem.firstCarrier(stack).orElse(null));
                        if (result.settled()) {
                            buffer.setStackInSlot(i, ItemStack.EMPTY);
                            CreateVillageTransit.LOGGER.info(
                                    "[freight] mailbox {} received package {} for order {}: settled completed={}",
                                    port.address, packageId, orderId, result.completed());
                        } else {
                            String key = "f:" + packageId;
                            keptNow.add(key);
                            if (firstKeptReport(reported, key)) {
                                CreateVillageTransit.LOGGER.info(
                                        "[freight] mailbox {} kept package {} for order {}: not settled reason={}",
                                        port.address, packageId, orderId, result.reason());
                            }
                        }
                    } else if (stack.getItem() instanceof PackageItem && PackageItem.matchAddress(stack, port.address)) {
                        if (isSettledCreatePackage(stack)) continue;
                        Map<String, Integer> contents = new LinkedHashMap<>();
                        var handler = PackageItem.getContents(stack);
                        for (int s = 0; s < handler.getSlots(); s++) {
                            ItemStack part = handler.getStackInSlot(s);
                            if (part.isEmpty()) continue;
                            String id = BuiltInRegistries.ITEM.getKey(part.getItem()).toString();
                            contents.merge(id, part.getCount(), Integer::sum);
                        }
                        var order = wd.state().orders().values().stream()
                                .filter(o -> (o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED
                                        || o.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.PARTIAL)
                                        && o.deliveryAddresses().contains(port.address))
                                .filter(o -> packageMatchesOrder(o, contents))
                                .findFirst().orElse(null);
                        if (order == null) {
                            String key = packageLogKey(stack);
                            keptNow.add(key);
                            if (firstKeptReport(reported, key)) {
                                CreateVillageTransit.LOGGER.info(
                                        "[freight] mailbox {} kept Create package for {}: no matching accepted order",
                                        port.address, PackageItem.getAddress(stack));
                            }
                            continue;
                        }
                        long now = System.currentTimeMillis();
                        String packageId = "pkg-create-" + UUID.randomUUID();
                        var pkg = FreightPackage.inBox(packageId, order.id(), port.address, false, contents, now);
                        pkg.takeFromOrigin(CarrierRef.manualPlayer("create_logistics"), now, wd.settings());
                        pkg.markArrivedAtDestination();
                        wd.state().putPackage(pkg);
                        var result = wd.settlePackage(pkg);
                        if (result.settled()) {
                            markSettledCreatePackage(stack);
                            buffer.setStackInSlot(i, stack);
                            CreateVillageTransit.LOGGER.info(
                                    "[freight] mailbox {} received Create package for order {}: settled completed={} (original package kept)",
                                    port.address, order.id(), result.completed());
                        } else {
                            String key = packageLogKey(stack);
                            keptNow.add(key);
                            if (firstKeptReport(reported, key)) {
                                CreateVillageTransit.LOGGER.info(
                                        "[freight] mailbox {} kept Create package for order {}: not settled reason={}",
                                        port.address, order.id(), result.reason());
                            }
                        }
                    }
                }
                reported.retainAll(keptNow);
            }
            wd.markDirty();
        } catch (RuntimeException e) {
            CreateVillageTransit.LOGGER.warn("[freight] mailbox afterMailTransfer failed: {}", e.getMessage());
        }
    }
}
