package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: bind the freshly placed dispenser at {@code dispenserPos} to a train station / connector. */
public record DispenserTargetApplyPayload(int targetType, BlockPos targetPos, BlockPos dispenserPos)
        implements CustomPacketPayload {

    public static final Type<DispenserTargetApplyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "dispenser_target_apply"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DispenserTargetApplyPayload> STREAM_CODEC =
            StreamCodec.composite(net.minecraft.network.codec.ByteBufCodecs.VAR_INT,
                    DispenserTargetApplyPayload::targetType,
                    BlockPos.STREAM_CODEC, DispenserTargetApplyPayload::targetPos,
                    BlockPos.STREAM_CODEC, DispenserTargetApplyPayload::dispenserPos,
                    DispenserTargetApplyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}