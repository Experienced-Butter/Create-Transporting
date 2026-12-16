package com.experiencedbutter.villagetransit.registry;

import com.experiencedbutter.villagetransit.train.schedule.DisembarkPassengersInstruction;
import com.simibubi.create.content.trains.schedule.Schedule;
import net.createmod.catnip.data.Pair;

/** Registers our custom Create train schedule instructions (must run on both client and server). */
public final class ModScheduleInstructions {

    private static boolean registered;

    private ModScheduleInstructions() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        var scheduleClass = Schedule.class; // force Create's static registration first
        boolean present = Schedule.INSTRUCTION_TYPES.stream()
                .anyMatch(pair -> DisembarkPassengersInstruction.ID.equals(pair.getFirst()));
        if (!present) {
            Schedule.INSTRUCTION_TYPES.add(Pair.of(DisembarkPassengersInstruction.ID,
                    DisembarkPassengersInstruction::new));
            com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                    "[schedule] registered Create schedule instruction {}", DisembarkPassengersInstruction.ID);
        }
    }
}