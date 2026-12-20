package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.engine.AcceptOrderAction;
import com.experiencedbutter.villagetransit.freight.engine.CancelOrderAction;
import com.experiencedbutter.villagetransit.freight.service.FreightWorldData;
import com.experiencedbutter.villagetransit.network.MarketStationDataPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Optional;

/** Server side of the trade station GUI: state snapshot, market/org binding and order actions. */
public final class MarketStationService {

    private MarketStationService() {
    }

    public static MarketStationDataPayload buildData(MarketStationBlockEntity be, FreightWorldData wd,
                                                     ServerPlayer player) {
        StringBuilder markets = new StringBuilder();
        wd.state().markets().values().forEach(m -> markets.append(m.id()).append('|').append(m.name()).append('\n'));
        StringBuilder orgs = new StringBuilder();
        wd.state().organizations().values().forEach(o -> orgs.append(o.id()).append('|').append(o.name())
                .append('|').append(isMember(o, player)).append('\n'));
        StringBuilder orders = new StringBuilder();
        wd.state().orders().values().forEach(o -> orders.append(o.id()).append('|').append(o.status())
                .append('|').append(o.seller().map(TradeEntityRef::id).orElse("<open>"))
                .append('|').append(o.deliveryAddresses()).append('\n'));
        String orgName = wd.state().organization(be.organizationId()).map(o -> o.name()).orElse("");
        return new MarketStationDataPayload(be.getBlockPos(), be.marketId(), be.marketName(),
                be.organizationId(), orgName, markets.toString(), orgs.toString(), orders.toString());
    }

    private static boolean isMember(com.experiencedbutter.villagetransit.freight.TradeOrganization org,
                                    ServerPlayer player) {
        String actor = player.getGameProfile().getName();
        return actor.equals(org.leaderId()) || org.members().contains(actor);
    }

    public static void sendData(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof MarketStationBlockEntity be)) {
            return;
        }
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        PacketDistributor.sendToPlayer(player, buildData(be, wd, player));
    }

    public static void handleAction(ServerPlayer player, BlockPos pos, String op, String value) {
        ServerLevel level = player.serverLevel();
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                || !(level.getBlockEntity(pos) instanceof MarketStationBlockEntity be)) {
            return;
        }
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        String actor = player.getGameProfile().getName();
        String msg;
        try {
            msg = switch (op) {
                case "bind_market" -> {
                    var market = wd.state().markets().get(value);
                    if (market == null) {
                        market = wd.state().marketByName(value).orElse(null);
                    }
                    if (market == null) {
                        yield "市场不存在: " + value;
                    }
                    be.setMarket(market.id(), market.name());
                    wd.markDirty();
                    yield "已绑定市场: " + market.name();
                }
                case "bind_org" -> {
                    var org = wd.state().organization(value).orElse(null);
                    if (org == null) {
                        yield "组织不存在: " + value;
                    }
                    if (!isMember(org, player)) {
                        yield "你必须是该组织成员才能绑定";
                    }
                    be.setOrganizationId(org.id());
                    wd.markDirty();
                    yield "已绑定组织: " + org.name();
                }
                case "order_accept" -> {
                    var org = wd.state().organization(be.organizationId()).orElse(null);
                    if (org == null || be.marketId().isBlank()) {
                        yield "请先绑定市场和组织";
                    }
                    var receipt = wd.submitAction(player.getServer(), new AcceptOrderAction(value, org.id(), org.snapshotWeights()));
                    be.triggerFlameBurst();
                    yield "接单已入队: " + value + " (" + receipt.status() + ", cycle " + receipt.targetCycle() + ")";
                }
                case "order_cancel" -> {
                    var receipt = wd.submitAction(player.getServer(), new CancelOrderAction(value,
                            TradeEntityRef.organization(be.organizationId().isBlank() ? actor : be.organizationId()), actor));
                    yield "取消已入队: " + value + " (" + receipt.status() + ")";
                }
                case "refresh" -> "已刷新";
                default -> "未知操作";
            };
        } catch (RuntimeException e) {
            msg = op + " 失败: " + e.getMessage();
        }
        player.displayClientMessage(Component.literal("交易站：" + msg), false);
        sendData(player, level, pos);
    }
}
