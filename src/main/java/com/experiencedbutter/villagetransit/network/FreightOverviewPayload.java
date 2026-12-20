package com.experiencedbutter.villagetransit.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: text snapshot shown by the read-only freight overview screen. */
public record FreightOverviewPayload(String text) implements CustomPacketPayload {

    public static final Type<FreightOverviewPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "freight_overview"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FreightOverviewPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, FreightOverviewPayload::text, FreightOverviewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
