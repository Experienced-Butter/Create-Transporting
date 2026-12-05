package com.experiencedbutter.villagetransit.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client-only visuals. Registered only on the physical client, so a dedicated server never class-loads it.
 */
public final class VTClientConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    /** Whether travellers sitting on a physical structure are drawn at all. */
    public static final ModConfigSpec.BooleanValue RENDER_STRUCTURE_VILLAGERS = BUILDER
            .comment("Render travellers seated on physical structures (Sable sub-levels). Client side only.")
            .define("aesthetics.renderStructureVillagers", true);

    /** Whether those travellers keep their villager model instead of a simple marker. */
    public static final ModConfigSpec.BooleanValue RENDER_SEATED_MODEL = BUILDER
            .comment("Draw the full villager model; disable to use a lightweight marker instead.")
            .define("aesthetics.renderSeatedVillagerModel", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private VTClientConfig() {
    }

    public static boolean renderStructureVillagers() {
        try {
            return RENDER_STRUCTURE_VILLAGERS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean renderSeatedVillagerModel() {
        try {
            return RENDER_SEATED_MODEL.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }
}