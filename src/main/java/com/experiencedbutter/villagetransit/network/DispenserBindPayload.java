package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client asks the server to bind a food dispenser to a train station or a docking connector. */
public record DispenserBindPayload(BlockPos dispenserPos, BlockPos targetPos) implements CustomPacketPayload {

    public static final Type<DispenserBindPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "dispenser_bind"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DispenserBindPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DispenserBindPayload::dispenserPos,
            BlockPos.STREAM_CODEC, DispenserBindPayload::targetPos,
            DispenserBindPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}