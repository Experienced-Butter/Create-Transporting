package com.experiencedbutter.villagetransit.network;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.data.StationRecord;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.experiencedbutter.villagetransit.service.VillageTransitService;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;

public final class ModNetwork {

    private ModNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(StationDataPayload.TYPE, StationDataPayload.STREAM_CODEC, ModNetwork::handleData);
        registrar.playToServer(StationActionPayload.TYPE, StationActionPayload.STREAM_CODEC, ModNetwork::handleAction);
        registrar.playToClient(LampDataPayload.TYPE, LampDataPayload.STREAM_CODEC, ModNetwork::handleLampData);
        registrar.playToServer(LampBindPayload.TYPE, LampBindPayload.STREAM_CODEC, ModNetwork::handleLampBind);
        registrar.playToServer(LampActionPayload.TYPE, LampActionPayload.STREAM_CODEC, ModNetwork::handleLampAction);
        registrar.playToClient(DispenserTargetRequestPayload.TYPE, DispenserTargetRequestPayload.STREAM_CODEC, ModNetwork::handleDispenserTargetRequest);
        registrar.playToServer(DispenserTargetApplyPayload.TYPE, DispenserTargetApplyPayload.STREAM_CODEC, ModNetwork::handleDispenserTargetApply);
        registrar.playToClient(ShelfSyncPayload.TYPE, ShelfSyncPayload.STREAM_CODEC, ModNetwork::handleShelfSync);
        registrar.playToServer(ReceivingBoxActionPayload.TYPE, ReceivingBoxActionPayload.STREAM_CODEC,
                ModNetwork::handleReceivingBoxAction);
        registrar.playToClient(FreightOverviewPayload.TYPE, FreightOverviewPayload.STREAM_CODEC,
                ModNetwork::handleFreightOverview);
        registrar.playToServer(FreightConsoleActionPayload.TYPE, FreightConsoleActionPayload.STREAM_CODEC,
                ModNetwork::handleFreightConsoleAction);
        registrar.playToClient(MarketStationDataPayload.TYPE, MarketStationDataPayload.STREAM_CODEC,
                ModNetwork::handleMarketStationData);
        registrar.playToServer(MarketStationActionPayload.TYPE, MarketStationActionPayload.STREAM_CODEC,
                ModNetwork::handleMarketStationAction);
        registrar.playToClient(OrgDataPayload.TYPE, OrgDataPayload.STREAM_CODEC, ModNetwork::handleOrgData);
        registrar.playToServer(OrgActionPayload.TYPE, OrgActionPayload.STREAM_CODEC, ModNetwork::handleOrgAction);
        registrar.playToClient(ReceivingBoxDataPayload.TYPE, ReceivingBoxDataPayload.STREAM_CODEC,
                ModNetwork::handleReceivingBoxData);
    }
    private static void handleData(StationDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                com.experiencedbutter.villagetransit.client.ClientStationCache.put(payload);
            }
        });
    }

    private static void handleAction(StationActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            if (player.distanceToSqr(payload.pos().getX() + 0.5, payload.pos().getY() + 0.5, payload.pos().getZ() + 0.5) > 4096) {
                return;
            }
            if (!level.getBlockState(payload.pos()).is(ModBlocks.VILLAGE_STATION.get())) {
                return;
            }
            GlobalPos key = GlobalPos.of(level.dimension(), payload.pos());
            StationRecord record = VillageTransitData.get(level.getServer()).get(key);
            if (record == null) {
                return;
            }
            if (payload.action() == StationActionPayload.Action.REFRESH) {
                VillageTransitService.requestRefresh(level.getServer(), key, record);
            }
            sendData(player, level, record, key);
        });
    }

    public static void sendData(ServerPlayer player, ServerLevel level, StationRecord record, GlobalPos key) {
        int seconds = (int) Math.max(0L, (record.nextCensusTick - level.getGameTime()) / 20L);
        List<ItemStack> copy = new ArrayList<>(record.passengers.size());
        for (ItemStack stack : record.passengers) {
            copy.add(stack.copy());
        }
        String villageId = key.dimension().location() + "@" + key.pos().toShortString();
        var freightData = com.experiencedbutter.villagetransit.freight.service.FreightWorldData
                .get(level.getServer());
        PacketDistributor.sendToPlayer(player, new StationDataPayload(
                key.pos(),
                record.state.ordinal(),
                record.villagers,
                record.employed,
                record.workstations,
                record.beds,
                seconds,
                (int) Math.max(0, (record.nextUpdateTick - level.getGameTime()) / 20L),
                record.refreshInFlight,
                com.experiencedbutter.villagetransit.config.VTConfig.get().passengerCapacity,
                record.lastReason == null ? "" : record.lastReason,
                record.payoutWindowSum,
                com.experiencedbutter.villagetransit.config.VTConfig.get().hourlyCapPerStation,
                freightData.activeOrderCountForVillage(villageId),
                freightData.pendingPackageCountForVillage(villageId),
                copy));
        if (com.experiencedbutter.villagetransit.config.VTConfig.get().logCensus) {
            CreateVillageTransit.LOGGER.info("[sync] sent station data for {}", key.pos());
        }
    }

    private static void handleLampData(LampDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                com.experiencedbutter.villagetransit.client.ClientLampCache.put(payload);
                com.experiencedbutter.villagetransit.client.LampOutline.show(payload.pos(),
                        payload.hasVillage() ? payload.villagePos() : null,
                        payload.hasStation() ? payload.stationPos() : null,
                        net.minecraft.client.Minecraft.getInstance().level.dimension());
            }
        });
    }

    private static void handleLampBind(LampBindPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            if (player.distanceToSqr(payload.lampPos().getX() + 0.5, payload.lampPos().getY() + 0.5,
                    payload.lampPos().getZ() + 0.5) > 4096) {
                return;
            }
            var result = com.experiencedbutter.villagetransit.village.LampBinding.bind(
                    level, payload.lampPos(), payload.slot(), payload.target());
            com.experiencedbutter.villagetransit.village.LampBinding.notify(player, result);
                if (result.success()) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.create_village_transit.bind_success"), true);
                }
            sendLampData(player, level, payload.lampPos());
        });
    }

    private static void handleLampAction(LampActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (payload.action() != LampActionPayload.ACTION_UNLOAD_PASSENGERS) {
                return;
            }
            ServerLevel level = player.serverLevel();
            BlockPos lampPos = payload.lampPos();
            if (player.distanceToSqr(lampPos.getX() + 0.5, lampPos.getY() + 0.5, lampPos.getZ() + 0.5) > 4096) {
                return;
            }
            VillageTransitData data = VillageTransitData.get(player.getServer());
            com.experiencedbutter.villagetransit.data.LampRecord lamp =
                    data.getLamp(GlobalPos.of(level.dimension(), lampPos));
            if (lamp == null) {
                return;
            }
            if (!lamp.hasConnector()) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_no_connector"), true);
                return;
            }
            if (!lamp.hasVillage()) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_no_village"), true);
                return;
            }
            ServerLevel connLevel = player.getServer().getLevel(lamp.connectorPos.dimension());
            if (connLevel == null || !connLevel.isLoaded(lamp.connectorPos.pos())) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_not_docked"), true);
                return;
            }
            net.minecraft.world.level.block.entity.BlockEntity be = connLevel.getBlockEntity(lamp.connectorPos.pos());
            if (!com.experiencedbutter.villagetransit.aviation.DockBridge.isConnector(be)
                    || !com.experiencedbutter.villagetransit.aviation.DockBridge.isLocked(be)) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_not_docked"), true);
                return;
            }
            java.util.UUID structureId = com.experiencedbutter.villagetransit.aviation.DockBridge
                    .dockedSubLevel(be).orElse(null);
            if (structureId == null) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_not_docked"), true);
                return;
            }
            if (!com.experiencedbutter.villagetransit.aviation.AviationPassengerState
                    .allowsTransfer(data, structureId)) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_paused"), true);
                return;
            }
            Object live = com.experiencedbutter.villagetransit.aviation.SubLevelIndex.find(connLevel, structureId);
            if (live == null) {
                player.displayClientMessage(net.minecraft.network.chat.Component
                        .translatable("message.create_village_transit.lamp_unload_not_docked"), true);
                return;
            }
            int removed = com.experiencedbutter.villagetransit.aviation.AviationArrival.disembarkAll(connLevel, data,
                    lamp, structureId, live, player.getServer().overworld().getGameTime());
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    removed > 0 ? "message.create_village_transit.lamp_unload_done"
                            : "message.create_village_transit.lamp_unload_empty", removed), true);
            sendLampData(player, level, lampPos);
        });
    }
    private static void handleShelfSync(ShelfSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.experiencedbutter.villagetransit.client.ClientShelfSync
                .apply(payload.pos(), payload.held()));
    }
    private static void handleReceivingBoxAction(ReceivingBoxActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            BlockPos pos = payload.pos();
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                    || !(level.getBlockEntity(pos)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box)) {
                return;
            }
            var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(level.getServer());
            String mode = payload.mode() == null ? "" : payload.mode();
            String market = payload.market() == null ? "" : payload.market().trim();
            String suffix = payload.suffix() == null ? "" : payload.suffix().trim();
            String actor = player.getGameProfile().getName();
            if ("OVERVIEW".equals(mode)) {
                PacketDistributor.sendToPlayer(player,
                        new FreightOverviewPayload(com.experiencedbutter.villagetransit.freight.service.FreightOverviewText.build(wd)));
                return;
            }
            String result = switch (mode) {
                case "VILLAGE" -> box.bindVillageAddress(level, wd, market, suffix);
                case "ORG" -> box.bindOrganizationAddress(level, wd, market, suffix, actor);
                case "RENAME" -> {
                    yield smartSetOrRename(box, level, wd, market, suffix, actor);
                }
                case "UNBIND" -> box.unbindAddress(wd);
                case "SELECT_MARKET" -> box.selectMarket(wd, market);
                case "WITHDRAW_OVERFLOW" -> {
                    if (!box.hasAddress()) yield "未绑定地址";
                    var rl = net.minecraft.resources.ResourceLocation.tryParse(market);
                    var item = rl == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
                    if (item == null || item == net.minecraft.world.item.Items.AIR) yield "无效物品";
                    int max = Math.min(64, item.getDefaultMaxStackSize());
                    int taken = wd.withdrawOverflow(box.fullAddress(), rl.toString(), max);
                    if (taken <= 0) yield "没有可领取的 " + market;
                    net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item, taken);
                    if (!player.getInventory().add(stack)) player.drop(stack, false);
                    yield "已取出 " + rl + " x" + taken;
                }
                default -> "unknown_action";
            };
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("收货箱：" + result), false);
            com.experiencedbutter.villagetransit.freight.box.ReceivingBoxService.sendData(player, level, pos);
        });
    }

    /**
     * "Set/Rename" for a receiving box: rename when already active, otherwise bind using the
     * selected market+suffix. If the target lamp has a village station bound, village-mode is
     * authoritative (never fall through to an unrelated "lamp needs trade station" error), and
     * vice versa for a bound trade station.
     */
    private static String smartSetOrRename(
            com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box,
            ServerLevel level, com.experiencedbutter.villagetransit.freight.service.FreightWorldData wd,
            String market, String suffix, String actor) {
        if (box.hasAddress()) {
            String renamed = box.renameAddress(wd, suffix);
            if (!"quarantine_expired_rebind".equals(renamed)) {
                return renamed;
            }
        }
        String village = box.bindVillageAddress(level, wd, market, suffix);
        if (village.startsWith("bound ")) {
            return village;
        }
        if (village.equals("market_required") || village.equals("market_not_found")) {
            return village;
        }
        boolean villageLampMatched = !village.equals("target_not_linked_to_lamp")
                && !village.startsWith("lamp_has_no_village_station")
                && !village.equals("target_not_selected");
        if (villageLampMatched) {
            return describeBindFailure("village", village);
        }
        String org = box.bindOrganizationAddress(level, wd, market, suffix, actor);
        if (org.startsWith("bound ")) {
            return org;
        }
        boolean orgLampMatched = !org.equals("target_not_linked_to_lamp")
                && !org.startsWith("lamp_has_no_trade_station")
                && !org.equals("target_not_selected");
        if (orgLampMatched) {
            return describeBindFailure("organization", org);
        }
        if (village.equals("target_not_selected") || org.equals("target_not_selected")) {
            return "target_not_selected";
        }
        if (village.equals("target_not_linked_to_lamp") && org.equals("target_not_linked_to_lamp")) {
            return village;
        }
        return "站台灯第一行需要绑定村庄站点或交易站";
    }

    private static String describeBindFailure(String side, String code) {
        if ("not_organization_member".equals(code)) {
            return "not_organization_member: 你必须是该组织成员才能绑定组织收货箱";
        }
        if (code.startsWith("village_not_in_market:")) {
            String villageId = code.substring("village_not_in_market:".length());
            return "村庄站点尚未加入该市场（村庄ID=" + villageId
                    + "），请先执行 /cvtransit freight market joinvillage <市场> <村庄ID>";
        }
        if (code.startsWith("organization_not_in_market:")) {
            String orgId = code.substring("organization_not_in_market:".length());
            return "组织尚未加入该市场（组织ID=" + orgId + "），请先在交易站市场页加入市场";
        }
        return code;
    }

    private static void handleReceivingBoxData(ReceivingBoxDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                try {
                    Class.forName("com.experiencedbutter.villagetransit.client.ReceivingBoxClientHooks")
                            .getMethod("apply", ReceivingBoxDataPayload.class)
                            .invoke(null, payload);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void handleFreightOverview(FreightOverviewPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                try {
                    Class.forName("com.experiencedbutter.villagetransit.client.FreightOverviewClientHooks")
                            .getMethod("openOverview", String.class)
                            .invoke(null, payload.text());
                } catch (Throwable ignored) {
                    // Client-only helper unavailable; never let it affect the common network handler.
                }
            }
        });
    }

    private static void handleFreightConsoleAction(FreightConsoleActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.hasPermissions(2)) {
                return;
            }
            var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(player.getServer());
            String op = payload.op() == null ? "" : payload.op();
            String a = payload.a() == null ? "" : payload.a().trim();
            String b = payload.b() == null ? "" : payload.b().trim();
            String actor = player.getGameProfile().getName();
            String message;
            try {
                message = switch (op) {
                    case "market_create" -> {
                        var r = wd.createMarket(actor, a);
                        yield r.success() ? "created market " + r.marketId() : "market create failed: " + r.reason();
                    }
                    case "market_delete" -> {
                        var r = wd.deleteMarket(a, actor);
                        yield r.success() ? "deleted market " + a : "market delete failed: " + r.reason();
                    }
                    case "org_create" -> {
                        var r = wd.createOrganization(a, b, actor);
                        yield r.success() ? "created organization " + a : "organization create failed: " + r.reason();
                    }
                    case "join" -> "市场成员资格由收货箱绑定决定：请绑定组织在该市场的收货箱";
                    case "leave" -> "市场成员资格由收货箱绑定决定：请解绑该市场的收货箱地址";
                    case "order_accept" -> {
                        var org = wd.state().organization(b).orElse(null);
                        if (org == null) {
                            yield "unknown organization: " + b;
                        }
                        var receipt = wd.submitAction(player.getServer(),
                                new com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction(
                                        a, b, org.snapshotWeights()));
                        yield "queued accept " + a + " action=" + receipt.actionId()
                                + " status=" + receipt.status() + " targetCycle=" + receipt.targetCycle();
                    }
                    case "order_cancel" -> {
                        var receipt = wd.submitAction(player.getServer(),
                                new com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction(
                                        a, com.experiencedbutter.villagetransit.freight.TradeEntityRef.village(actor), actor));
                        yield "queued cancel " + a + " action=" + receipt.actionId()
                                + " status=" + receipt.status() + " targetCycle=" + receipt.targetCycle();
                    }
                    case "order_pack" -> {
                        var order = wd.state().order(a).orElse(null);
                        if (order == null) {
                            yield "unknown order: " + a;
                        }
                        if (order.deliveryAddresses().isEmpty()) {
                            yield "order has no delivery address: " + a;
                        }
                        String packageId = "pkg-" + System.nanoTime();
                        String targetAddress = order.deliveryAddresses().iterator().next();
                        var domainPackage = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                                packageId, a, targetAddress, false, java.util.Map.of(b, 1),
                                System.currentTimeMillis());
                        if (wd.state().putPackage(domainPackage)) {
                            wd.markDirty();
                        }
                        var stack = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.create(
                                packageId, a, targetAddress, false,
                                java.util.Map.of(b, 1));
                        if (!player.getInventory().add(stack)) {
                            player.drop(stack, false);
                        }
                        yield "packed " + packageId + " (" + b + " x1) for " + a;
                    }
                    case "package_settle" -> {
                        var stack = player.getMainHandItem();
                        if (!(stack.getItem() instanceof com.experiencedbutter.villagetransit.freight.box.FreightPackageItem)) {
                            yield "hold a freight package in your main hand";
                        }
                        var result = wd.settlePackage(
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.packageId(stack),
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.orderId(stack),
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.contents(stack),
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.virtual(stack),
                                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.targetAddress(stack));
                        if (result.settled()) {
                            stack.shrink(1);
                        }
                        yield "settle order " + result.orderId() + " settled=" + result.settled()
                                + " completed=" + result.completed() + " reason=" + result.reason();
                    }
                    case "order_create" -> {
                        // A = orderId|buyerVillage|address ; B = item|count
                        String[] left = a.split("\\|");
                        String[] right = b.split("\\|");
                        if (left.length != 3 || right.length != 2) {
                            yield "format: A=orderId|buyerVillage|address B=item|count";
                        }
                        int count;
                        try {
                            count = Integer.parseInt(right[1].trim());
                        } catch (NumberFormatException e) {
                            yield "invalid count: " + right[1];
                        }
                        if (count <= 0) {
                            yield "count must be positive";
                        }
                        var order = com.experiencedbutter.villagetransit.freight.FreightOrder.villageDemand(
                                left[0].trim(), com.experiencedbutter.villagetransit.freight.TradeEntityRef.village(left[1].trim()),
                                java.util.List.of(com.experiencedbutter.villagetransit.freight.OrderLine.of(right[0].trim(), count)),
                                java.util.Set.of(left[2].trim()), java.util.Set.of(), 0L, 0L,
                                System.currentTimeMillis(), wd.settings());
                        var receipt = wd.submitAction(player.getServer(),
                                new com.experiencedbutter.villagetransit.freight.engine.PostOrderAction(
                                        com.experiencedbutter.villagetransit.freight.TradeEntityRef.village(left[1].trim()), order));
                        yield "queued order " + left[0].trim() + " action=" + receipt.actionId()
                                + " status=" + receipt.status() + " targetCycle=" + receipt.targetCycle();
                    }
                    case "refresh" -> "refreshed";
                    default -> "unknown_action";
                };
            } catch (RuntimeException e) {
                message = op + " failed: " + e.getMessage();
            }
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("货运控制台：" + message), true);
            PacketDistributor.sendToPlayer(player,
                    new FreightOverviewPayload(com.experiencedbutter.villagetransit.freight.service.FreightOverviewText.build(wd)));
        });
    }

    private static void handleMarketStationData(MarketStationDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                try {
                    Class.forName("com.experiencedbutter.villagetransit.client.MarketStationClientHooks")
                            .getMethod("open", MarketStationDataPayload.class)
                            .invoke(null, payload);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void handleMarketStationAction(MarketStationActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                com.experiencedbutter.villagetransit.freight.market.MarketStationService.handleAction(
                        player, payload.pos(), payload.op(), payload.value());
            }
        });
    }

    private static void handleOrgData(OrgDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist.isClient()) {
                try {
                    Class.forName("com.experiencedbutter.villagetransit.client.OrganizationClientHooks")
                            .getMethod("open", OrgDataPayload.class)
                            .invoke(null, payload);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void handleOrgAction(OrgActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                com.experiencedbutter.villagetransit.freight.market.OrganizationService.handleAction(
                        player, payload.op(), payload.orgId(), payload.value(), payload.allowCreate());
            }
        });
    }
    private static void handleDispenserTargetRequest(DispenserTargetRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() != null && context.player().getMainHandItem().getItem()
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem) {
                com.experiencedbutter.villagetransit.client.ReceivingBoxTargeting.flushSettings(payload.placedPos());
            } else {
                com.experiencedbutter.villagetransit.client.FoodDispenserTargeting.flushSettings(payload.placedPos());
            }
        });
    }

    private static void handleDispenserTargetApply(DispenserTargetApplyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            BlockPos dispenserPos = payload.dispenserPos();
            BlockPos targetPos = payload.targetPos();
            if (player.distanceToSqr(dispenserPos.getX() + 0.5, dispenserPos.getY() + 0.5,
                    dispenserPos.getZ() + 0.5) > 4096.0) {
                return;
            }
            int type = payload.targetType();
            if (type == com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity.TARGET_NONE
                    || com.experiencedbutter.villagetransit.food.DispenserTargets.classify(level, targetPos) != type) {
                return;
            }
            double range = com.experiencedbutter.villagetransit.config.VTConfig.cateringDispenserBindRange() + 2.0;
            if (!net.minecraft.world.phys.Vec3.atCenterOf(targetPos).closerThan(
                    net.minecraft.world.phys.Vec3.atBottomCenterOf(dispenserPos), range)) {
                return;
            }
            if (level.getBlockEntity(dispenserPos)
                    instanceof com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity dispenser) {
                dispenser.setTarget(level, type, targetPos);
            } else if (level.getBlockEntity(dispenserPos)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box) {
                box.setTarget(type, targetPos);
            } else {
                return;
            }
            player.displayClientMessage(net.minecraft.network.chat.Component
                    .translatable("message.create_village_transit.bind_success"), true);
        });
    }
    public static void sendLampData(ServerPlayer player, ServerLevel level, BlockPos lampPos) {
        var data = VillageTransitData.get(level.getServer());
        var lamp = data.getLamp(GlobalPos.of(level.dimension(), lampPos));
        if (lamp == null) {
            return;
        }
        int status = com.experiencedbutter.villagetransit.village.LampBinding.status(level, data, lamp);
        boolean lit = com.experiencedbutter.villagetransit.village.PlatformLampBlockEntity.isLit(level, data, lamp);
        PacketDistributor.sendToPlayer(player, new LampDataPayload(lampPos,
                lamp.hasVillage(), lamp.village != null ? lamp.village.pos() : null,
                lamp.hasTrainStation(), lamp.trainStationPos != null ? lamp.trainStationPos.pos() : null,
                lit, status,
                lamp.hasConnector(), lamp.connectorPos != null ? lamp.connectorPos.pos() : null,
                lamp.hasConnector() && level.getBlockEntity(lamp.connectorPos.pos()) != null
                        && com.experiencedbutter.villagetransit.aviation.DockBridge.isLocked(
                        level.getBlockEntity(lamp.connectorPos.pos())),
                lamp.hasTradeStation(), lamp.hasTradeStation() ? lamp.tradeStationPos.pos() : null));
    }
}
