package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: trade station GUI operation: refresh / bind_market / bind_org / order_accept / order_cancel. */
public record MarketStationActionPayload(BlockPos pos, String op, String value) implements CustomPacketPayload {

    public static final Type<MarketStationActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "market_station_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MarketStationActionPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                BlockPos.STREAM_CODEC.encode(buf, p.pos());
                buf.writeUtf(p.op(), 64);
                buf.writeUtf(p.value(), 512);
            }, buf -> new MarketStationActionPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(64), buf.readUtf(512)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
