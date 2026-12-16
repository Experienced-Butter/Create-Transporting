package com.experiencedbutter.villagetransit.train;

import com.experiencedbutter.villagetransit.passenger.PassengerData;
import net.minecraft.core.GlobalPos;

/** Small decision helpers for forced disembarking (schedule action / platform lamp action). */
public final class DisembarkRules {

    private DisembarkRules() {
    }

    /** Whether a traveller leaves at this arrival. */
    public static boolean wantsOff(boolean forceAll, boolean patienceLost, boolean purposeWantsOff) {
        return forceAll || patienceLost || purposeWantsOff;
    }

    /** True when the traveller's origin is this exact station (freshly boarded / native here). */
    public static boolean isOriginAtStation(PassengerData passenger, GlobalPos stationKey) {
        return passenger != null && stationKey != null && passenger.origin() != null
                && passenger.origin().equals(stationKey);
    }
}