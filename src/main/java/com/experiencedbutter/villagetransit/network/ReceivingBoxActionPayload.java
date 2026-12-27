package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: bind/rename/unbind action from the receiving box GUI. */
public record ReceivingBoxActionPayload(BlockPos pos, String market, String suffix, String mode)
        implements CustomPacketPayload {

    public static final Type<ReceivingBoxActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "receiving_box_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReceivingBoxActionPayload> STREAM_CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, ReceivingBoxActionPayload::pos,
                    ByteBufCodecs.STRING_UTF8, ReceivingBoxActionPayload::market,
                    ByteBufCodecs.STRING_UTF8, ReceivingBoxActionPayload::suffix,
                    ByteBufCodecs.STRING_UTF8, ReceivingBoxActionPayload::mode,
                    ReceivingBoxActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
