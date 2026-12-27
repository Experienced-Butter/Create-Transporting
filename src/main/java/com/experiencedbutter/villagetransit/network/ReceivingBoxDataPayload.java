package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: receiving box market list and current binding. */
public record ReceivingBoxDataPayload(BlockPos pos, String marketsList, String currentMarket,
                                      String suffix, String fullAddress) implements CustomPacketPayload {
    private static final int MAX_MARKETS_LIST_LENGTH = 32767;
    private static final int MAX_MARKET_LENGTH = 256;
    private static final int MAX_SUFFIX_LENGTH = 128;
    private static final int MAX_ADDRESS_LENGTH = 256;
    public static final Type<ReceivingBoxDataPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "receiving_box_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReceivingBoxDataPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                BlockPos.STREAM_CODEC.encode(buf, p.pos());
                buf.writeUtf(p.marketsList(), MAX_MARKETS_LIST_LENGTH);
                buf.writeUtf(p.currentMarket(), MAX_MARKET_LENGTH);
                buf.writeUtf(p.suffix(), MAX_SUFFIX_LENGTH);
                buf.writeUtf(p.fullAddress(), MAX_ADDRESS_LENGTH);
            }, buf -> new ReceivingBoxDataPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(MAX_MARKETS_LIST_LENGTH), buf.readUtf(MAX_MARKET_LENGTH),
                    buf.readUtf(MAX_SUFFIX_LENGTH), buf.readUtf(MAX_ADDRESS_LENGTH)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
