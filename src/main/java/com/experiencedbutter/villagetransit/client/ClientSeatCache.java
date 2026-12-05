package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.StructureSeatsPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Client cache of seated travellers with smoothing.
 *
 * <p>The server reports positions several times per second; snapping to each report looks like teleporting, so the
 * cache keeps a smoothed position that eases toward the newest report every client tick.</p>
 */
public final class ClientSeatCache {

    /** One seated traveller: reported target plus the smoothed position actually drawn. */
    public static final class Seat {
        private final int outfit;
        private BlockPos target;
        private Vec3 smooth;

        Seat(BlockPos target, int outfit) {
            this.target = target;
            this.outfit = outfit;
            this.smooth = Vec3.atCenterOf(target);
        }

        public Vec3 smooth() {
            return smooth;
        }

        public BlockPos pos() {
            return BlockPos.containing(smooth);
        }

        public int outfit() {
            return outfit;
        }

        void retarget(BlockPos next) {
            target = next;
        }

        void advance() {
            Vec3 goal = Vec3.atCenterOf(target);
            double distance = smooth.distanceToSqr(goal);
            if (distance < 1.0E-4) {
                smooth = goal;
                return;
            }
            smooth = smooth.lerp(goal, 0.45);
            smooth = new Vec3(smooth.x, goal.y, smooth.z);
        }
    }

    private static volatile List<Seat> seats = List.of();

    private ClientSeatCache() {
    }

    public static void put(StructureSeatsPayload payload) {
        List<Seat> updated = new ArrayList<>(payload.seats().size());
        for (StructureSeatsPayload.SeatView view : payload.seats()) {
            Seat existing = nearest(view.pos());
            if (existing != null) {
                existing.retarget(view.pos());
                updated.add(existing);
            } else {
                updated.add(new Seat(view.pos(), view.outfit()));
            }
        }
        seats = List.copyOf(updated);
    }

    private static Seat nearest(BlockPos pos) {
        Seat best = null;
        double bestDistance = 4.0;
        for (Seat seat : seats) {
            double distance = seat.pos().distSqr(pos);
            if (distance <= bestDistance) {
                best = seat;
                bestDistance = distance;
            }
        }
        return best;
    }

    public static List<Seat> seats() {
        return seats;
    }

    public static void tick() {
        for (Seat seat : seats) {
            seat.advance();
        }
    }

    public static void clear() {
        seats = List.of();
    }
}
