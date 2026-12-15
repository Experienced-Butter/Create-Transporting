package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: a food dispenser was just placed at {@code placedPos}; finish the target selection (postbox flow). */
public record DispenserTargetRequestPayload(BlockPos placedPos) implements CustomPacketPayload {

    public static final Type<DispenserTargetRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "dispenser_target_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DispenserTargetRequestPayload> STREAM_CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, DispenserTargetRequestPayload::placedPos,
                    DispenserTargetRequestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}