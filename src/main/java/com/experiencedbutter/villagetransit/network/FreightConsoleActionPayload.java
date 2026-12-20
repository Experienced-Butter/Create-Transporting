package com.experiencedbutter.villagetransit.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: market/organization operation from the freight console screen. */
public record FreightConsoleActionPayload(String op, String a, String b) implements CustomPacketPayload {

    public static final Type<FreightConsoleActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "freight_console_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FreightConsoleActionPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, FreightConsoleActionPayload::op,
                    ByteBufCodecs.STRING_UTF8, FreightConsoleActionPayload::a,
                    ByteBufCodecs.STRING_UTF8, FreightConsoleActionPayload::b,
                    FreightConsoleActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
