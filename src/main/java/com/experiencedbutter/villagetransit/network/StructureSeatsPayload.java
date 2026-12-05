package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Seated travellers of physical structures, for the client-side renderer.
 *
 * <p>Villager entities cannot follow a structure smoothly because the server pose lags the client's prediction.
 * The client instead draws the passengers itself from this snapshot, which is always in sync with the hull it sees.</p>
 */
public record StructureSeatsPayload(List<SeatView> seats) implements CustomPacketPayload {

    public record SeatView(BlockPos pos, int outfit) {
    }

    public static final Type<StructureSeatsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "structure_seats"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StructureSeatsPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.seats().size());
                for (SeatView seat : payload.seats()) {
                    BlockPos.STREAM_CODEC.encode(buffer, seat.pos());
                    buffer.writeVarInt(seat.outfit());
                }
            },
            buffer -> {
                int size = buffer.readVarInt();
                List<SeatView> seats = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    seats.add(new SeatView(BlockPos.STREAM_CODEC.decode(buffer), buffer.readVarInt()));
                }
                return new StructureSeatsPayload(seats);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
