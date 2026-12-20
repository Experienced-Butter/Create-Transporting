package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: trade station GUI state (bindings + selectable markets/orgs + order lines). */
public record MarketStationDataPayload(BlockPos pos, String marketId, String marketName,
                                       String orgId, String orgName,
                                       String marketsList, String orgsList, String ordersList,
                                       String configsList)
        implements CustomPacketPayload {

    public static final Type<MarketStationDataPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "market_station_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MarketStationDataPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                BlockPos.STREAM_CODEC.encode(buf, p.pos());
                buf.writeUtf(p.marketId(), 256);
                buf.writeUtf(p.marketName(), 256);
                buf.writeUtf(p.orgId(), 256);
                buf.writeUtf(p.orgName(), 256);
                buf.writeUtf(p.marketsList(), 32767);
                buf.writeUtf(p.orgsList(), 32767);
                buf.writeUtf(p.ordersList(), 32767);
                buf.writeUtf(p.configsList(), 32767);
            }, buf -> new MarketStationDataPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(256), buf.readUtf(256), buf.readUtf(256), buf.readUtf(256),
                    buf.readUtf(32767), buf.readUtf(32767), buf.readUtf(32767), buf.readUtf(32767)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
