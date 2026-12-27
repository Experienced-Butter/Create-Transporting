package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: receiving box market list and current binding. */
public record ReceivingBoxDataPayload(BlockPos pos, String marketsList, String currentMarket,
                                      String suffix, String fullAddress, String overflowList) implements CustomPacketPayload {
    public static final Type<ReceivingBoxDataPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "receiving_box_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReceivingBoxDataPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                BlockPos.STREAM_CODEC.encode(buf, p.pos());
                buf.writeUtf(p.marketsList(), 32767);
                buf.writeUtf(p.currentMarket(), 256);
                buf.writeUtf(p.suffix(), 128);
                buf.writeUtf(p.fullAddress(), 256);
                buf.writeUtf(p.overflowList(), 32767);
            }, buf -> new ReceivingBoxDataPayload(BlockPos.STREAM_CODEC.decode(buf), buf.readUtf(32767),
                    buf.readUtf(256), buf.readUtf(128), buf.readUtf(256), buf.readUtf(32767)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
