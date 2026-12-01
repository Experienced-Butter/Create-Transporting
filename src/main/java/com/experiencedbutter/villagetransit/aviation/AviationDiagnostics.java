package com.experiencedbutter.villagetransit.aviation;

import com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Bounded, command-driven scan of our seats inside Sable sub-levels.
 *
 * <p>Only runs when an operator asks for it: scanning loaded blocks is far too expensive to do on a
 * tick. Used by {@code /cvtransit sable} to prove that seat detection works before the docking
 * pipeline lands.</p>
 */
public final class AviationDiagnostics {

    private AviationDiagnostics() {
    }

    public record Group(UUID subLevel, String name, int seats) {
    }

    /** Scans a cube around the centre and groups our seats by the sub-level that contains them. */
    public static Map<UUID, Group> scan(ServerLevel level, BlockPos center, int radius) {
        Map<UUID, Group> groups = new LinkedHashMap<>();
        if (!SableBridge.ready()) {
            return groups;
        }
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius),
                center.offset(radius, radius, radius))) {
            if (!(level.getBlockState(pos).getBlock() instanceof PassengerSeatBlock)) {
                continue;
            }
            Optional<Object> subLevel = SableBridge.containing(level, pos.immutable());
            if (subLevel.isEmpty()) {
                continue;
            }
            Optional<UUID> id = SableBridge.uniqueId(subLevel.get());
            if (id.isEmpty()) {
                continue;
            }
            String name = SableBridge.name(subLevel.get()).orElse("");
            Group group = groups.get(id.get());
            groups.put(id.get(), new Group(id.get(), name, group == null ? 1 : group.seats() + 1));
        }
        return groups;
    }
}
