package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server platform lamp action (currently only "disembark all passengers of the docked structure"). */
public record LampActionPayload(BlockPos lampPos, int action) implements CustomPacketPayload {

    public static final int ACTION_UNLOAD_PASSENGERS = 1;

    public static final Type<LampActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "lamp_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LampActionPayload> STREAM_CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, LampActionPayload::lampPos,
                    net.minecraft.network.codec.ByteBufCodecs.VAR_INT, LampActionPayload::action,
                    LampActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}