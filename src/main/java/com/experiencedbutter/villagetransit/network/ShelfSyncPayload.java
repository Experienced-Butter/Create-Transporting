package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server -> client: the held food on a world/structure shelf changed (set, taken, eaten or cleared). */
public record ShelfSyncPayload(BlockPos pos, ItemStack held) implements CustomPacketPayload {

    public static final Type<ShelfSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "shelf_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShelfSyncPayload> STREAM_CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, ShelfSyncPayload::pos,
                    ItemStack.OPTIONAL_STREAM_CODEC, ShelfSyncPayload::held,
                    ShelfSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}