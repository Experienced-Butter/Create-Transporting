package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.StructureSeatsPayload;

import java.util.List;

/** Client cache of the seated travellers the server reported for physical structures. */
public final class ClientSeatCache {

    private static volatile List<StructureSeatsPayload.SeatView> seats = List.of();

    private ClientSeatCache() {
    }

    public static void put(StructureSeatsPayload payload) {
        seats = List.copyOf(payload.seats());
    }

    public static List<StructureSeatsPayload.SeatView> seats() {
        return seats;
    }

    public static void clear() {
        seats = List.of();
    }
}
