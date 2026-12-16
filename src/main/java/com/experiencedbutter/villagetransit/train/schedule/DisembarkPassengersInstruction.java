package com.experiencedbutter.villagetransit.train.schedule;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.registry.ModItems;
import com.experiencedbutter.villagetransit.train.TrainDisembark;
import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.createmod.catnip.data.Pair;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Create train schedule action "Disembark Passengers": when executed while the train is stopped at a linked
 * station, every NPC traveller on board gets off at that station; the schedule then advances immediately.
 * Unlinked stations have no effect and leave the passengers on board.
 */
public class DisembarkPassengersInstruction extends ScheduleInstruction {

    /** Also used for the Create schedule editor option translation key:
     *  {@code <namespace>.schedule.instruction.<path>}. */
    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(CreateVillageTransit.MOD_ID, "disembark_passengers");
    public static final String SUMMARY_KEY = "schedule.create_village_transit.disembark_passengers";
    public static final String TOOLTIP_KEY = "schedule.create_village_transit.disembark_passengers.tooltip";

    @Override
    public boolean supportsConditions() {
        return false;
    }

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public Pair<ItemStack, Component> getSummary() {
        return Pair.of(new ItemStack(ModItems.PASSENGER.get()), Component.translatable(SUMMARY_KEY));
    }

    @Override
    public List<Component> getTitleAs(String title) {
        return List.of(Component.translatable(SUMMARY_KEY));
    }

    @Override
    public ItemStack getSecondLineIcon() {
        return ItemStack.EMPTY;
    }

    @Override
    public List<Component> getSecondLineTooltip(int slot) {
        return List.of(Component.translatable(TOOLTIP_KEY));
    }

    @Override
    public DiscoveredPath start(ScheduleRuntime runtime, Level level) {
        if (runtime != null) {
            if (level instanceof ServerLevel serverLevel && runtime.train != null) {
                // Create can invoke an immediate entry in the few ticks between the train arriving and
                // currentStation being assigned (or right as it departs). Wait for the train to actually be
                // stopped at a station; returning null leaves the schedule on this entry so it is retried next tick.
                if (runtime.train.getCurrentStation() == null) {
                    return null;
                }
                TrainDisembark.disembarkAll(runtime.train, serverLevel);
            }
            runtime.state = ScheduleRuntime.State.PRE_TRANSIT;
            runtime.currentEntry++;
        }
        return null;
    }
}