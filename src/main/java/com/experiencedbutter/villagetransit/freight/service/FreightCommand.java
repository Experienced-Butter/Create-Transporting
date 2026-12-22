package com.experiencedbutter.villagetransit.freight.service;

import com.experiencedbutter.villagetransit.freight.engine.ActionRecord;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.state.Market;
import com.experiencedbutter.villagetransit.freight.state.MarketResult;
import com.experiencedbutter.villagetransit.freight.state.OrganizationResult;
import com.experiencedbutter.villagetransit.freight.state.StateResult;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/** Server-side freight diagnostics/management commands (permission level 2). */
public final class FreightCommand {

    private FreightCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerVillageAuto(dispatcher);
        registerPackageCommands(dispatcher);
        registerTeamCommand(dispatcher);
        registerOverviewCommand(dispatcher);
        dispatcher.register(Commands.literal("cvtransit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("freight")
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(Commands.literal("pending")
                                .executes(ctx -> pending(ctx.getSource()))
                                .then(Commands.literal("cancel")
                                        .then(Commands.argument("actionId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> cancelPending(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "actionId"))))))
                        .then(Commands.literal("market")
                                .then(Commands.literal("list").executes(ctx -> marketList(ctx.getSource())))
                                .then(Commands.literal("create")
                                        .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                                .executes(ctx -> marketCreate(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name")))))
                                .then(Commands.literal("delete")
                                        .then(Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> marketDelete(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "id")))))
                                .then(Commands.literal("joinvillage")
                                        .then(Commands.argument("marketId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("villageId", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                                        .executes(ctx -> joinVillage(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "marketId"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "villageId")))))
                                .then(Commands.literal("leave")
                                        .then(Commands.argument("marketId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("orgId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .executes(ctx -> leaveMarket(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "marketId"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orgId")))))))
                        .then(Commands.literal("org")
                                .then(Commands.literal("list").executes(ctx -> orgList(ctx.getSource())))
                                .then(Commands.literal("create")
                                        .then(Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                                        .executes(ctx -> orgCreate(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "id"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name")))))
                                .then(Commands.literal("station")
                                        .then(Commands.literal("bind")
                                                .then(Commands.argument("orgId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .executes(ctx -> orgStationBind(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orgId")))))
                                        .then(Commands.literal("info").executes(ctx -> orgStationInfo(ctx.getSource())))
                                        .then(Commands.literal("bindlamp").executes(ctx -> orgStationBindLamp(ctx.getSource()))))
                        .then(Commands.literal("join")
                                .then(Commands.argument("marketId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .then(Commands.argument("orgId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> join(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "marketId"),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orgId"))))))
                                .then(Commands.literal("box")
                                        .then(Commands.literal("bind")
                                        .then(Commands.argument("market", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("suffix", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .executes(ctx -> boxBind(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "market"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "suffix"))))))
                                .then(Commands.literal("bindorg")
                                        .then(Commands.argument("market", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("suffix", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .executes(ctx -> boxBindOrg(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "market"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "suffix"))))))
                                .then(Commands.literal("info").executes(ctx -> boxInfo(ctx.getSource())))
                                .then(Commands.literal("unbind").executes(ctx -> boxUnbind(ctx.getSource())))
                                .then(Commands.literal("rename")
                                        .then(Commands.argument("suffix", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> boxRename(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "suffix"))))))
                        .then(Commands.literal("order")
                                .then(Commands.literal("list").executes(ctx -> orderList(ctx.getSource())))
                                .then(Commands.literal("create")
                                        .then(Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("buyerVillage", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .then(Commands.argument("address", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                                .then(Commands.argument("item", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                                        .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000))
                                                                                .executes(ctx -> orderCreate(ctx.getSource(),
                                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "id"),
                                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "buyerVillage"),
                                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "address"),
                                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"),
                                                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count")))))))))
                                .then(Commands.literal("accept")
                                        .then(Commands.argument("orderId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("orgId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .executes(ctx -> orderAccept(ctx.getSource(),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orderId"),
                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orgId"))))))
                                .then(Commands.literal("settle")
                                        .then(Commands.argument("orderId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("item", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000))
                                                                .executes(ctx -> orderSettle(ctx.getSource(),
                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orderId"),
                                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"),
                                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count"))))))))
                        .then(Commands.literal("village")
                                .then(Commands.literal("generate")
                                        .then(Commands.argument("villageId", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("profession", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .then(Commands.argument("population", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 200))
                                                                .then(Commands.argument("market", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                                        .then(Commands.argument("address", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                                                .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 32))
                                                                                        .executes(ctx -> villageGenerate(ctx.getSource(),
                                                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "villageId"),
                                                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "profession"),
                                                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "population"),
                                                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "market"),
                                                                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "address"),
                                                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count"))))))))))))))));
    }

    private static void registerOverviewCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        var overview = Commands.literal("overview").executes(ctx -> overview(ctx.getSource()));
        dispatcher.register(Commands.literal("cvtransit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("freight").then(overview)));
    }

    private static int overview(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("overview needs a player"));
            return 0;
        }
        com.experiencedbutter.villagetransit.network.FreightOverviewPayload payload =
                new com.experiencedbutter.villagetransit.network.FreightOverviewPayload(
                        FreightOverviewText.build(data(source)));
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
        source.sendSuccess(() -> Component.literal("freight overview sent"), false);
        return 1;
    }

    private static void registerTeamCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        var team = Commands.literal("team")
                .then(Commands.literal("info").executes(ctx -> teamInfo(ctx.getSource())));
        dispatcher.register(Commands.literal("cvtransit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("freight").then(team)));
    }

    private static int teamInfo(CommandSourceStack source) {
        boolean available = com.experiencedbutter.villagetransit.compat.FtbTeamsCompat.available();
        String teamId = "";
        var player = source.getPlayer();
        if (available && player != null) {
            teamId = com.experiencedbutter.villagetransit.compat.FtbTeamsCompat.teamId(player.getUUID());
        }
        final String id = teamId;
        source.sendSuccess(() -> Component.literal("ftbteams: available=" + available
                + " playerTeam=" + (id.isEmpty() ? "<none>" : id)), false);
        return 1;
    }

    private static void registerPackageCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var pack = Commands.literal("pack")
                .then(Commands.argument("orderId", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(Commands.argument("item", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000))
                                        .executes(ctx -> orderPack(ctx.getSource(),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "orderId"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"),
                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count"))))));
        var order = Commands.literal("order").then(pack);
        var pkg = Commands.literal("package")
                .then(Commands.literal("info").executes(ctx -> packageInfo(ctx.getSource())))
                .then(Commands.literal("settle").executes(ctx -> packageSettle(ctx.getSource())))
                .then(Commands.literal("carrier")
                        .then(Commands.literal("manual").executes(ctx -> packageCarrier(ctx.getSource(), "manual", null, null)))
                        .then(Commands.literal("train").then(Commands.argument("owner",
                                        com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(ctx -> packageCarrier(ctx.getSource(), "train",
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "owner"), null))))
                        .then(Commands.literal("structure").then(Commands.argument("owner",
                                        com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(ctx -> packageCarrier(ctx.getSource(), "structure",
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "owner"), null))
                                .then(Commands.argument("driver", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> packageCarrier(ctx.getSource(), "structure",
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "owner"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "driver")))))));
        dispatcher.register(Commands.literal("cvtransit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("freight").then(order).then(pkg)));
    }

    private static int orderPack(CommandSourceStack source, String orderId, String item, int count) {
        var player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("order pack needs a player"));
            return 0;
        }
        FreightWorldData wd = data(source);
        var order = wd.state().order(orderId).orElse(null);
        if (order == null) {
            source.sendFailure(Component.literal("unknown order: " + orderId));
            return 0;
        }
        if (order.deliveryAddresses().isEmpty()) {
            source.sendFailure(Component.literal("order has no delivery address: " + orderId));
            return 0;
        }
        String packageId = "pkg-" + System.nanoTime();
        String targetAddress = order.deliveryAddresses().iterator().next();
        var domainPackage = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                packageId, orderId, targetAddress, false, java.util.Map.of(item, count), System.currentTimeMillis());
        if (wd.state().putPackage(domainPackage)) {
            wd.markDirty();
        }
        var stack = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.create(
                packageId, orderId, targetAddress, false, java.util.Map.of(item, count));
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        source.sendSuccess(() -> Component.literal("packed " + packageId + " for order " + orderId
                + " -> " + order.deliveryAddresses().iterator().next()), false);
        return 1;
    }

    private static int packageInfo(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof com.experiencedbutter.villagetransit.freight.box.FreightPackageItem)) {
            source.sendFailure(Component.literal("hold a freight package in your main hand"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("package="
                + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.packageId(stack)
                + " order=" + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.orderId(stack)
                + " target=" + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.targetAddress(stack)
                + " virtual=" + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.virtual(stack)
                + " contents=" + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.contents(stack)
                + " carrier=" + com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.firstCarrier(stack)
                        .map(c -> c.kind() + ":" + c.actorId()).orElse("none")), false);
        return 1;
    }

    private static int packageSettle(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof com.experiencedbutter.villagetransit.freight.box.FreightPackageItem)) {
            source.sendFailure(Component.literal("hold a freight package in your main hand"));
            return 0;
        }
        var result = data(source).settlePackage(
                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.packageId(stack),
                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.orderId(stack),
                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.contents(stack),
                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.virtual(stack),
                com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.targetAddress(stack));
        if (result.settled()) {
            stack.shrink(1);
        }
        source.sendSuccess(() -> Component.literal("package settle: settled=" + result.settled()
                + " completed=" + result.completed() + " status=" + result.orderStatus()
                + " paymentDue=" + result.paymentDue() + " reason=" + result.reason()), false);
        return result.settled() ? 1 : 0;
    }

    private static int packageCarrier(CommandSourceStack source, String kind, String owner, String driver) {
        var player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof com.experiencedbutter.villagetransit.freight.box.FreightPackageItem)
                || !com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.isPackage(stack)) {
            source.sendFailure(Component.literal("hold a freight package in your main hand"));
            return 0;
        }
        com.experiencedbutter.villagetransit.freight.CarrierRef carrier = switch (kind) {
            case "train" -> com.experiencedbutter.villagetransit.freight.CarrierRef.train(owner == null ? player.getGameProfile().getName() : owner);
            case "structure" -> com.experiencedbutter.villagetransit.freight.CarrierRef.structure(
                    owner == null ? player.getGameProfile().getName() : owner, driver);
            default -> com.experiencedbutter.villagetransit.freight.CarrierRef.manualPlayer(player.getGameProfile().getName());
        };
        com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.setFirstCarrier(stack, carrier);
        String id = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.packageId(stack);
        data(source).takePackageFromOrigin(id, carrier);
        source.sendSuccess(() -> Component.literal("package " + id + " carrier=" + carrier.kind() + ":" + carrier.actorId()
                + (driver == null ? "" : " driver=" + driver)), false);
        return 1;
    }

    /** Separate small tree; Brigadier merges the shared literal path into the existing cvtransit command. */
    private static void registerVillageAuto(CommandDispatcher<CommandSourceStack> dispatcher) {
        var auto = Commands.literal("auto");
        auto.then(Commands.literal("list").executes(ctx -> autoList(ctx.getSource())));
        auto.then(Commands.literal("remove")
                .then(Commands.argument("villageId", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(ctx -> autoRemove(ctx.getSource(),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "villageId")))));
        var count = Commands.argument("perCycle", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 8))
                .executes(ctx -> autoSet(ctx.getSource(),
                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "villageId"),
                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "profession"),
                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "population"),
                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "market"),
                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "address"),
                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "perCycle")));
        var set = Commands.literal("set")
                .then(Commands.argument("villageId", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(Commands.argument("profession", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .then(Commands.argument("population", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 200))
                                        .then(Commands.argument("market", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .then(Commands.argument("address", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                        .then(count))))));
        auto.then(set);
        dispatcher.register(Commands.literal("cvtransit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("freight")
                        .then(Commands.literal("village").then(auto))));
    }

    private static int autoSet(CommandSourceStack source, String villageId, String profession, int population,
                               String market, String address, int perCycle) {
        try {
            var p = com.experiencedbutter.villagetransit.freight.village.VillageProfession
                    .valueOf(profession.toUpperCase(java.util.Locale.ROOT));
            data(source).registerAutoVillage(new FreightWorldData.AutoVillage(
                    villageId, p.name(), population, market, address, perCycle));
            source.sendSuccess(() -> Component.literal("auto village " + villageId + " set: profession=" + p
                    + " population=" + population + " market=" + market + " address=" + address
                    + " perCycle=" + perCycle), false);
            return 1;
        } catch (RuntimeException e) {
            source.sendFailure(Component.literal("auto village set failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int autoList(CommandSourceStack source) {
        var all = data(source).autoVillages();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.literal("auto villages: <none>"), false);
        }
        for (var cfg : all) {
            source.sendSuccess(() -> Component.literal(cfg.villageId() + " | " + cfg.profession()
                    + " | pop=" + cfg.population() + " | market=" + cfg.market()
                    + " | address=" + cfg.address() + " | perCycle=" + cfg.perCycle()), false);
        }
        return 1;
    }

    private static int autoRemove(CommandSourceStack source, String villageId) {
        boolean removed = data(source).removeAutoVillage(villageId);
        if (removed) {
            source.sendSuccess(() -> Component.literal("auto village removed: " + villageId), false);
            return 1;
        }
        source.sendFailure(Component.literal("auto village not found: " + villageId));
        return 0;
    }

    private static FreightWorldData data(CommandSourceStack source) {
        return FreightWorldData.get(source.getServer());
    }

    private static String actor(CommandSourceStack source) {
        return source.getTextName() == null || source.getTextName().isBlank() ? "server" : source.getTextName();
    }

    private static int status(CommandSourceStack source) {
        FreightWorldData wd = data(source);
        var state = wd.state();
        String text = "freight: markets=" + state.markets().size()
                + " orgs=" + state.organizations().size()
                + " orders=" + state.orders().size()
                + " packages=" + state.packages().size()
                + " names=" + state.names().snapshot().size()
                + " addresses=" + state.addresses().snapshot().size()
                + " pending=" + wd.pendingCount()
                + " cycle=" + wd.snapshot().currentCycle()
                + " ticksToNext=" + wd.snapshot().ticksUntilNextCycle();
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int pending(CommandSourceStack source) {
        FreightWorldData wd = data(source);
        int count = 0;
        for (ActionRecord record : wd.pendingActions()) {
            final ActionRecord r = record;
            source.sendSuccess(() -> Component.literal(r.actionId() + " " + r.status() + " " + r.action().type()), false);
            count++;
        }
        final int pendingCount = count;
        final long ticksToNext = wd.snapshot().ticksUntilNextCycle();
        source.sendSuccess(() -> Component.literal("pending actions: " + pendingCount + " (next cycle in " + ticksToNext + " ticks)"), false);
        return 1;
    }

    private static int cancelPending(CommandSourceStack source, String actionId) {
        var outcome = data(source).cancelPending(actionId);
        source.sendSuccess(() -> Component.literal("cancel " + actionId + ": " + outcome), false);
        return 1;
    }

    private static int leaveMarket(CommandSourceStack source, String marketId, String orgId) {
        boolean ok = data(source).leaveMarketAsOrganization(marketId, orgId);
        if (ok) {
            source.sendSuccess(() -> Component.literal("left " + orgId + " from " + marketId), false);
            return 1;
        }
        source.sendFailure(Component.literal("leave failed (unknown market/org or not a member)"));
        return 0;
    }

    private static int marketList(CommandSourceStack source) {
        FreightWorldData wd = data(source);
        for (Market market : wd.state().markets().values()) {
            source.sendSuccess(() -> Component.literal(market.id() + " | " + market.name() + " | owner="
                    + market.ownerPlayerId() + " orgs=" + market.memberOrganizationIds()
                    + " villages=" + market.joinedVillageIds()), false);
        }
        return 1;
    }

    private static int marketCreate(CommandSourceStack source, String name) {
        MarketResult result = data(source).createMarket(actor(source), name);
        if (result.success()) {
            source.sendSuccess(() -> Component.literal("created market " + result.marketId() + " (" + result.market().name() + ")"), false);
            return 1;
        }
        source.sendFailure(Component.literal("market create failed: " + result.reason() + " availableAt=" + result.availableAtMillis()));
        return 0;
    }

    private static int marketDelete(CommandSourceStack source, String id) {
        StateResult result = data(source).deleteMarket(id, actor(source));
        if (result.success()) {
            source.sendSuccess(() -> Component.literal("deleted market " + id), false);
            return 1;
        }
        source.sendFailure(Component.literal("market delete failed: " + result.reason()));
        return 0;
    }

    private static int orgList(CommandSourceStack source) {
        FreightWorldData wd = data(source);
        wd.state().organizations().values().forEach(org -> source.sendSuccess(() -> Component.literal(
                org.id() + " | " + org.name() + " | leader=" + org.leaderId()
                        + " members=" + org.members() + " weights=" + org.weightsBasisPoints()), false));
        return 1;
    }

    private static int orgCreate(CommandSourceStack source, String id, String name) {
        OrganizationResult result = data(source).createOrganization(id, name, actor(source));
        if (result.success()) {
            source.sendSuccess(() -> Component.literal("created organization " + id + " (" + result.organization().name() + ")"), false);
            return 1;
        }
        source.sendFailure(Component.literal("organization create failed: " + result.reason()));
        return 0;
    }

    private static int join(CommandSourceStack source, String marketId, String orgId) {
        boolean ok = data(source).joinMarketAsOrganization(marketId, orgId);
        if (ok) {
            source.sendSuccess(() -> Component.literal("joined " + orgId + " to " + marketId), false);
            return 1;
        }
        source.sendFailure(Component.literal("join failed (unknown market/org or already joined)"));
        return 0;
    }

    private static com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity findNearbyBox(
            CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            return null;
        }
        var level = player.serverLevel();
        net.minecraft.core.BlockPos center = player.blockPosition();
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(
                center.offset(-8, -4, -8), center.offset(8, 4, 8))) {
            if (level.getBlockEntity(pos)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity box) {
                return box;
            }
        }
        return null;
    }

    private static int boxInfo(CommandSourceStack source) {
        var box = findNearbyBox(source);
        if (box == null) {
            source.sendFailure(Component.literal("no receiving box within 8 blocks"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("box at " + box.getBlockPos().toShortString()
                + " address=" + (box.hasAddress() ? box.fullAddress() : "<unbound>")
                + " status=" + box.status() + " targetType=" + box.targetType()
                + " targetPos=" + box.targetPos().toShortString()), false);
        return 1;
    }

    private static int joinVillage(CommandSourceStack source, String marketId, String villageId) {
        boolean ok = data(source).joinMarketAsVillage(marketId, villageId.trim());
        if (ok) {
            source.sendSuccess(() -> Component.literal("joined village " + villageId.trim() + " to " + marketId), false);
            return 1;
        }
        source.sendFailure(Component.literal("joinvillage failed (unknown market or already joined)"));
        return 0;
    }

    private static int boxBind(CommandSourceStack source, String market, String suffix) {
        var player = source.getPlayer();
        var box = findNearbyBox(source);
        if (player == null || box == null) {
            source.sendFailure(Component.literal("need a player near a receiving box"));
            return 0;
        }
        String result = box.bindVillageAddress(player.serverLevel(), data(source), market, suffix);
        if (result.startsWith("bound")) {
            source.sendSuccess(() -> Component.literal(result), false);
            return 1;
        }
        source.sendFailure(Component.literal("box bind failed: " + result));
        return 0;
    }

    private static int boxRename(CommandSourceStack source, String suffix) {
        var box = findNearbyBox(source);
        if (box == null) {
            source.sendFailure(Component.literal("no receiving box within 8 blocks"));
            return 0;
        }
        String result = box.renameAddress(data(source), suffix);
        if (result.startsWith("renamed")) {
            source.sendSuccess(() -> Component.literal(result), false);
            return 1;
        }
        source.sendFailure(Component.literal("box rename failed: " + result));
        return 0;
    }

    private static int boxUnbind(CommandSourceStack source) {
        var box = findNearbyBox(source);
        if (box == null) {
            source.sendFailure(Component.literal("no receiving box within 8 blocks"));
            return 0;
        }
        String result = box.unbindAddress(data(source));
        if (result.startsWith("quarantined")) {
            source.sendSuccess(() -> Component.literal(result), false);
            return 1;
        }
        source.sendFailure(Component.literal("box unbind failed: " + result));
        return 0;
    }

    private static int boxBindOrg(CommandSourceStack source, String market, String suffix) {
        var player = source.getPlayer();
        var box = findNearbyBox(source);
        if (player == null || box == null) {
            source.sendFailure(Component.literal("need a player near a receiving box"));
            return 0;
        }
        String result = box.bindOrganizationAddress(player.serverLevel(), data(source), market, suffix);
        if (result.startsWith("bound")) {
            source.sendSuccess(() -> Component.literal(result), false);
            return 1;
        }
        source.sendFailure(Component.literal("box bindorg failed: " + result));
        return 0;
    }

    private static com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity findNearbyTradeStation(
            CommandSourceStack source) {
        var player = source.getPlayer();
        if (player == null) {
            return null;
        }
        var level = player.serverLevel();
        net.minecraft.core.BlockPos center = player.blockPosition();
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(
                center.offset(-8, -4, -8), center.offset(8, 4, 8))) {
            if (level.getBlockEntity(pos)
                    instanceof com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity station) {
                return station;
            }
        }
        return null;
    }

    private static int orgStationBind(CommandSourceStack source, String orgId) {
        var station = findNearbyTradeStation(source);
        if (station == null) {
            source.sendFailure(Component.literal("no trade station within 8 blocks"));
            return 0;
        }
        if (data(source).state().organization(orgId).isEmpty()) {
            source.sendFailure(Component.literal("unknown organization: " + orgId));
            return 0;
        }
        station.setOrganizationId(orgId);
        data(source).markDirty();
        source.sendSuccess(() -> Component.literal("trade station bound to organization " + orgId), false);
        return 1;
    }

    private static int orgStationInfo(CommandSourceStack source) {
        var station = findNearbyTradeStation(source);
        if (station == null) {
            source.sendFailure(Component.literal("no trade station within 8 blocks"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("trade station org="
                + (station.organizationId().isBlank() ? "<none>" : station.organizationId())), false);
        return 1;
    }

    private static int orgStationBindLamp(CommandSourceStack source) {
        var player = source.getPlayer();
        var station = findNearbyTradeStation(source);
        if (player == null || station == null) {
            source.sendFailure(Component.literal("need a player near a trade station"));
            return 0;
        }
        var level = player.serverLevel();
        var center = player.blockPosition();
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(
                center.offset(-8, -4, -8), center.offset(8, 4, 8))) {
            if (level.getBlockEntity(pos)
                    instanceof com.experiencedbutter.villagetransit.village.PlatformLampBlockEntity) {
                var data = com.experiencedbutter.villagetransit.data.VillageTransitData.get(level.getServer());
                var lamp = data.getOrCreateLamp(level.dimension(), pos);
                lamp.bindTradeStation(net.minecraft.core.GlobalPos.of(level.dimension(), station.getBlockPos()));
                data.setDirty();
                source.sendSuccess(() -> Component.literal("lamp " + pos.toShortString()
                        + " linked to org trade station " + station.getBlockPos().toShortString()), false);
                return 1;
            }
        }
        source.sendFailure(Component.literal("no platform lamp within 8 blocks"));
        return 0;
    }

    private static int orderList(CommandSourceStack source) {
        FreightWorldData wd = data(source);
        wd.state().orders().values().forEach(order -> source.sendSuccess(() -> Component.literal(
                order.id() + " | " + order.status() + " | buyer=" + order.buyer().id()
                        + " seller=" + order.seller().map(TradeEntityRef::id).orElse("<open>")
                        + " lines=" + order.lines() + " addresses=" + order.deliveryAddresses()), false));
        return 1;
    }

    private static int orderCreate(CommandSourceStack source, String id, String buyerVillage, String address,
                                   String item, int count) {
        FreightWorldData wd = data(source);
        try {
            com.experiencedbutter.villagetransit.freight.FreightOrder order =
                    com.experiencedbutter.villagetransit.freight.FreightOrder.villageDemand(
                            id, TradeEntityRef.village(buyerVillage),
                            java.util.List.of(com.experiencedbutter.villagetransit.freight.OrderLine.of(item, count)),
                            java.util.Set.of(address), java.util.Set.of(), 0L, 0L,
                            System.currentTimeMillis(), wd.settings());
            var receipt = wd.submitAction(source.getServer(),
                    new com.experiencedbutter.villagetransit.freight.engine.PostOrderAction(
                            TradeEntityRef.village("server"), order));
            source.sendSuccess(() -> Component.literal("queued order " + id + " action=" + receipt.actionId()
                    + " status=" + receipt.status() + " targetCycle=" + receipt.targetCycle()), false);
            return 1;
        } catch (RuntimeException e) {
            source.sendFailure(Component.literal("order create failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int orderAccept(CommandSourceStack source, String orderId, String orgId) {
        FreightWorldData wd = data(source);
        var org = wd.state().organization(orgId).orElse(null);
        if (org == null) {
            source.sendFailure(Component.literal("unknown organization: " + orgId));
            return 0;
        }
        try {
            var receipt = wd.submitAction(source.getServer(),
                    new com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction(
                            orderId, orgId, org.snapshotWeights()));
            source.sendSuccess(() -> Component.literal("queued accept " + orderId + " action=" + receipt.actionId()
                    + " status=" + receipt.status() + " targetCycle=" + receipt.targetCycle()), false);
            return 1;
        } catch (RuntimeException e) {
            source.sendFailure(Component.literal("accept queue failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int orderSettle(CommandSourceStack source, String orderId, String item, int count) {
        FreightWorldData wd = data(source);
        var order = wd.state().order(orderId).orElse(null);
        if (order == null) {
            source.sendFailure(Component.literal("unknown order: " + orderId));
            return 0;
        }
        try {
            var result = wd.settlePackage("cmd-pkg-" + System.nanoTime(), orderId,
                    java.util.Map.of(item, count), false, order.deliveryAddresses().iterator().next());
            source.sendSuccess(() -> Component.literal("settle order " + orderId + ": settled=" + result.settled()
                    + " completed=" + result.completed() + " status=" + result.orderStatus()
                    + " paymentDue=" + result.paymentDue() + " reason=" + result.reason()), false);
            return result.settled() ? 1 : 0;
        } catch (RuntimeException e) {
            source.sendFailure(Component.literal("settle failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int villageGenerate(CommandSourceStack source, String villageId, String profession,
                                       int population, String market, String address, int count) {
        FreightWorldData wd = data(source);
        try {
            var profile = com.experiencedbutter.villagetransit.freight.village.VillageEconomicProfile.builder(villageId)
                    .population(population)
                    .profession(com.experiencedbutter.villagetransit.freight.village.VillageProfession.valueOf(profession.toUpperCase(java.util.Locale.ROOT)), 1)
                    .biome(com.experiencedbutter.villagetransit.freight.village.BiomeCategory.AGRICULTURAL)
                    .markets(market)
                    .hasValidReceivingBox(true)
                    .lastCensusMillis(System.currentTimeMillis())
                    .build();
            com.experiencedbutter.villagetransit.freight.village.VillageOrderGenerator generator =
                    com.experiencedbutter.villagetransit.freight.village.VillageOrderGenerator.builder(
                                    wd.settings(),
                                    com.experiencedbutter.villagetransit.freight.village.FreightCatalog.defaultCatalog(wd.settings()))
                            .addresses(v -> java.util.Set.of(address))
                            .createdAt(System.currentTimeMillis())
                            .build();
            var drafts = generator.generate(profile, System.nanoTime(), count);
            int posted = 0;
            int skipped = 0;
            long stamp = System.currentTimeMillis();
            for (var draft : drafts) {
                if (draft.buyerOptional().isEmpty()) {
                    skipped++;
                    continue;
                }
                try {
                    var order = draft.toFreightOrder("gen-" + villageId + "-" + stamp + "-" + posted, wd.settings());
                    wd.submitAction(source.getServer(),
                            new com.experiencedbutter.villagetransit.freight.engine.PostOrderAction(
                                    TradeEntityRef.village(villageId), order));
                    posted++;
                } catch (RuntimeException e) {
                    skipped++;
                }
            }
            final int p = posted;
            final int s = skipped;
            source.sendSuccess(() -> Component.literal("village generate: drafts=" + drafts.size()
                    + " queued=" + p + " skipped=" + s), false);
            return p > 0 ? 1 : 0;
        } catch (RuntimeException e) {
            source.sendFailure(Component.literal("village generate failed: " + e.getMessage()));
            return 0;
        }
    }
}
