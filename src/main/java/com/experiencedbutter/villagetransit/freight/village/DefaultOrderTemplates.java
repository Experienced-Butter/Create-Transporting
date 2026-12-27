package com.experiencedbutter.villagetransit.freight.village;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Built-in, data-driven template tables for {@link VillageOrderGenerator}
 * (v0.4-RULES 5.2 / 5.3). Every table is an ordinary map/list so servers can
 * copy and edit the defaults through {@link #toBuilder()} or build their own
 * {@link OrderTemplateProvider}.
 *
 * <p>Template summary:</p>
 * <ul>
 *   <li><b>Professions</b>: each employed profession has a supply pool (what it
 *       makes) and a demand pool (what it needs). NONE / UNEMPLOYED / NITWIT
 *       have no profession templates: they only contribute population and the
 *       generic daily demand pool.</li>
 *   <li><b>Biomes</b>: every {@link BiomeCategory} has a supply pool (regional
 *       produce) and a demand pool (regional needs). Desert/badlands notably
 *       buys water buckets, water bottles ({@code minecraft:potion}) and food
 *       while selling sand, sandstone and glass; taiga/snow buys food, fuel,
 *       leather and wool while selling spruce and berries; agricultural sells
 *       crops; forest/jungle sells logs/saplings/berries; mountain sells
 *       stone/ore/coal; ocean/beach sells fish.</li>
 *   <li><b>Generic daily demand</b>: bread, cooked beef, apples, coal and oak
 *       logs are wanted by every village (population-wide demand), with the
 *       same conflict rule: an item the village itself sells is removed from
 *       demand by the generator.</li>
 * </ul>
 *
 * <p>All item ids are standard {@code minecraft:} ids and all of them exist in
 * {@link FreightCatalog#defaultCatalog}; custom catalogs simply filter out
 * entries they do not define.</p>
 */
public final class DefaultOrderTemplates implements OrderTemplateProvider {

    private static final VillageProfession[] PROFESSIONS = VillageProfession.values();

    private final Map<VillageProfession, List<TemplateEntry>> professionSupply;
    private final Map<VillageProfession, List<TemplateEntry>> professionDemand;
    private final Map<BiomeCategory, List<TemplateEntry>> biomeSupply;
    private final Map<BiomeCategory, List<TemplateEntry>> biomeDemand;
    private final List<TemplateEntry> genericDemand;

    private DefaultOrderTemplates(Builder builder) {
        this.professionSupply = copyEnumMap(builder.professionSupply);
        this.professionDemand = copyEnumMap(builder.professionDemand);
        this.biomeSupply = copyEnumMap(builder.biomeSupply);
        this.biomeDemand = copyEnumMap(builder.biomeDemand);
        this.genericDemand = List.copyOf(builder.genericDemand);
    }

    /** Fresh instance loaded with the built-in tables. */
    public static DefaultOrderTemplates defaults() {
        return new Builder().loadDefaults().build();
    }

    /** Empty builder; use {@link Builder#professionSupply} etc. to fill it. */
    public static Builder builder() {
        return new Builder();
    }

    /** Builder preloaded with this instance's tables for selective overrides. */
    public Builder toBuilder() {
        return new Builder(this);
    }

    /** Raw profession supply table (immutable lists; missing profession -> empty list). */
    public List<TemplateEntry> professionSupply(VillageProfession profession) {
        return professionSupply.getOrDefault(profession, List.of());
    }

    public List<TemplateEntry> professionDemand(VillageProfession profession) {
        return professionDemand.getOrDefault(profession, List.of());
    }

    public List<TemplateEntry> biomeSupply(BiomeCategory biome) {
        return biomeSupply.getOrDefault(biome, List.of());
    }

    public List<TemplateEntry> biomeDemand(BiomeCategory biome) {
        return biomeDemand.getOrDefault(biome, List.of());
    }

    public List<TemplateEntry> genericDemand() {
        return genericDemand;
    }

    @Override
    public List<TradeTemplate> supplyTemplates(VillageEconomicProfile profile) {
        Objects.requireNonNull(profile, "profile");
        List<TradeTemplate> out = new ArrayList<>();
        for (VillageProfession profession : PROFESSIONS) {
            if (!profession.isEmployed() || profile.count(profession) <= 0) {
                continue;
            }
            List<TemplateEntry> entries = professionSupply.get(profession);
            if (entries != null && !entries.isEmpty()) {
                out.add(new TradeTemplate("profession:" + profession.id() + ":supply",
                        OrderKind.VILLAGE_SUPPLY, profession, null, false, 1, entries));
            }
        }
        BiomeCategory biome = profile.biome();
        List<TemplateEntry> regional = biomeSupply.get(biome);
        if (regional != null && !regional.isEmpty()) {
            out.add(new TradeTemplate("biome:" + biome.id() + ":supply",
                    OrderKind.VILLAGE_SUPPLY, null, biome, false, 1, regional));
        }
        return Collections.unmodifiableList(out);
    }

    @Override
    public List<TradeTemplate> demandTemplates(VillageEconomicProfile profile) {
        Objects.requireNonNull(profile, "profile");
        List<TradeTemplate> out = new ArrayList<>();
        for (VillageProfession profession : PROFESSIONS) {
            if (!profession.isEmployed() || profile.count(profession) <= 0) {
                continue;
            }
            List<TemplateEntry> entries = professionDemand.get(profession);
            if (entries != null && !entries.isEmpty()) {
                out.add(new TradeTemplate("profession:" + profession.id() + ":demand",
                        OrderKind.VILLAGE_PURCHASE, profession, null, false, 1, entries));
            }
        }
        BiomeCategory biome = profile.biome();
        List<TemplateEntry> regional = biomeDemand.get(biome);
        if (regional != null && !regional.isEmpty()) {
            out.add(new TradeTemplate("biome:" + biome.id() + ":demand",
                    OrderKind.VILLAGE_PURCHASE, null, biome, false, 1, regional));
        }
        if (!genericDemand.isEmpty()) {
            out.add(new TradeTemplate("generic:daily_demand", OrderKind.VILLAGE_PURCHASE,
                    null, null, true, 1, genericDemand));
        }
        return Collections.unmodifiableList(out);
    }

    private static <K extends Enum<K>> Map<K, List<TemplateEntry>> copyEnumMap(Map<K, List<TemplateEntry>> source) {
        Map<K, List<TemplateEntry>> frozen = new LinkedHashMap<>(source.size());
        for (Map.Entry<K, List<TemplateEntry>> entry : source.entrySet()) {
            frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return Collections.unmodifiableMap(frozen);
    }

    private static TemplateEntry e(String itemId, int min, int max) {
        return new TemplateEntry(itemId, min, max);
    }

    /** Mutable builder; each setter replaces the whole entry list for its key. */
    public static final class Builder {
        private final Map<VillageProfession, List<TemplateEntry>> professionSupply =
                new EnumMap<>(VillageProfession.class);
        private final Map<VillageProfession, List<TemplateEntry>> professionDemand =
                new EnumMap<>(VillageProfession.class);
        private final Map<BiomeCategory, List<TemplateEntry>> biomeSupply = new EnumMap<>(BiomeCategory.class);
        private final Map<BiomeCategory, List<TemplateEntry>> biomeDemand = new EnumMap<>(BiomeCategory.class);
        private List<TemplateEntry> genericDemand = new ArrayList<>();

        private Builder() {
        }

        private Builder(DefaultOrderTemplates source) {
            professionSupply.putAll(source.professionSupply);
            professionDemand.putAll(source.professionDemand);
            biomeSupply.putAll(source.biomeSupply);
            biomeDemand.putAll(source.biomeDemand);
            genericDemand = new ArrayList<>(source.genericDemand);
        }

        public Builder professionSupply(VillageProfession profession, List<TemplateEntry> entries) {
            professionSupply.put(Objects.requireNonNull(profession, "profession"), nonNull(entries));
            return this;
        }

        public Builder professionSupply(VillageProfession profession, TemplateEntry... entries) {
            return professionSupply(profession, Arrays.asList(entries));
        }

        public Builder professionDemand(VillageProfession profession, List<TemplateEntry> entries) {
            professionDemand.put(Objects.requireNonNull(profession, "profession"), nonNull(entries));
            return this;
        }

        public Builder professionDemand(VillageProfession profession, TemplateEntry... entries) {
            return professionDemand(profession, Arrays.asList(entries));
        }

        public Builder biomeSupply(BiomeCategory biome, List<TemplateEntry> entries) {
            biomeSupply.put(Objects.requireNonNull(biome, "biome"), nonNull(entries));
            return this;
        }

        public Builder biomeSupply(BiomeCategory biome, TemplateEntry... entries) {
            return biomeSupply(biome, Arrays.asList(entries));
        }

        public Builder biomeDemand(BiomeCategory biome, List<TemplateEntry> entries) {
            biomeDemand.put(Objects.requireNonNull(biome, "biome"), nonNull(entries));
            return this;
        }

        public Builder biomeDemand(BiomeCategory biome, TemplateEntry... entries) {
            return biomeDemand(biome, Arrays.asList(entries));
        }

        public Builder genericDemand(List<TemplateEntry> entries) {
            genericDemand = new ArrayList<>(nonNull(entries));
            return this;
        }

        public Builder genericDemand(TemplateEntry... entries) {
            return genericDemand(Arrays.asList(entries));
        }

        private static List<TemplateEntry> nonNull(List<TemplateEntry> entries) {
            Objects.requireNonNull(entries, "entries");
            return new ArrayList<>(entries);
        }

        public DefaultOrderTemplates build() {
            return new DefaultOrderTemplates(this);
        }

        private Builder loadDefaults() {
            // ------------------------------------------------ profession supply
            professionSupply(FARMER, FARMER_SUPPLY);
            professionSupply(FISHERMAN, FISHERMAN_SUPPLY);
            professionSupply(SHEPHERD, SHEPHERD_SUPPLY);
            professionSupply(BUTCHER, BUTCHER_SUPPLY);
            professionSupply(TOOLSMITH, TOOLSMITH_SUPPLY);
            professionSupply(WEAPONSMITH, WEAPONSMITH_SUPPLY);
            professionSupply(ARMORER, ARMORER_SUPPLY);
            professionSupply(MASON, MASON_SUPPLY);
            professionSupply(FLETCHER, FLETCHER_SUPPLY);
            professionSupply(CARTOGRAPHER, CARTOGRAPHER_SUPPLY);
            professionSupply(LIBRARIAN, LIBRARIAN_SUPPLY);
            professionSupply(LEATHERWORKER, LEATHERWORKER_SUPPLY);
            professionSupply(CLERIC, CLERIC_SUPPLY);
            // ------------------------------------------------ profession demand
            professionDemand(FARMER, FARMER_DEMAND);
            professionDemand(FISHERMAN, FISHERMAN_DEMAND);
            professionDemand(SHEPHERD, SHEPHERD_DEMAND);
            professionDemand(BUTCHER, BUTCHER_DEMAND);
            professionDemand(TOOLSMITH, TOOLSMITH_DEMAND);
            professionDemand(WEAPONSMITH, WEAPONSMITH_DEMAND);
            professionDemand(ARMORER, ARMORER_DEMAND);
            professionDemand(MASON, MASON_DEMAND);
            professionDemand(FLETCHER, FLETCHER_DEMAND);
            professionDemand(CARTOGRAPHER, CARTOGRAPHER_DEMAND);
            professionDemand(LIBRARIAN, LIBRARIAN_DEMAND);
            professionDemand(LEATHERWORKER, LEATHERWORKER_DEMAND);
            professionDemand(CLERIC, CLERIC_DEMAND);
            // ------------------------------------------------ biome supply
            biomeSupply(AGRICULTURAL, AGRICULTURAL_SUPPLY);
            biomeSupply(DESERT_BADLANDS, DESERT_SUPPLY);
            biomeSupply(TAIGA_SNOW, TAIGA_SUPPLY);
            biomeSupply(FOREST_JUNGLE, FOREST_SUPPLY);
            biomeSupply(MOUNTAIN_STONE, MOUNTAIN_SUPPLY);
            biomeSupply(OCEAN_BEACH, OCEAN_SUPPLY);
            biomeSupply(GENERIC, GENERIC_SUPPLY);
            // ------------------------------------------------ biome demand
            biomeDemand(AGRICULTURAL, AGRICULTURAL_DEMAND);
            biomeDemand(DESERT_BADLANDS, DESERT_DEMAND);
            biomeDemand(TAIGA_SNOW, TAIGA_DEMAND);
            biomeDemand(FOREST_JUNGLE, FOREST_DEMAND);
            biomeDemand(MOUNTAIN_STONE, MOUNTAIN_DEMAND);
            biomeDemand(OCEAN_BEACH, OCEAN_DEMAND);
            biomeDemand(GENERIC, GENERIC_DEMAND);
            // ------------------------------------------------ generic
            genericDemand(GENERIC_DAILY_DEMAND);
            return this;
        }
    }

    // ------------------------------------------------------------------ built-in data
    // (Declared as constants so loadDefaults stays readable; all entries use
    //  minecraft: ids mirrored by FreightCatalog default specs.)

    private static final VillageProfession FARMER = VillageProfession.FARMER;
    private static final VillageProfession FISHERMAN = VillageProfession.FISHERMAN;
    private static final VillageProfession SHEPHERD = VillageProfession.SHEPHERD;
    private static final VillageProfession BUTCHER = VillageProfession.BUTCHER;
    private static final VillageProfession TOOLSMITH = VillageProfession.TOOLSMITH;
    private static final VillageProfession WEAPONSMITH = VillageProfession.WEAPONSMITH;
    private static final VillageProfession ARMORER = VillageProfession.ARMORER;
    private static final VillageProfession MASON = VillageProfession.MASON;
    private static final VillageProfession FLETCHER = VillageProfession.FLETCHER;
    private static final VillageProfession CARTOGRAPHER = VillageProfession.CARTOGRAPHER;
    private static final VillageProfession LIBRARIAN = VillageProfession.LIBRARIAN;
    private static final VillageProfession LEATHERWORKER = VillageProfession.LEATHERWORKER;
    private static final VillageProfession CLERIC = VillageProfession.CLERIC;

    private static final BiomeCategory AGRICULTURAL = BiomeCategory.AGRICULTURAL;
    private static final BiomeCategory DESERT_BADLANDS = BiomeCategory.DESERT_BADLANDS;
    private static final BiomeCategory TAIGA_SNOW = BiomeCategory.TAIGA_SNOW;
    private static final BiomeCategory FOREST_JUNGLE = BiomeCategory.FOREST_JUNGLE;
    private static final BiomeCategory MOUNTAIN_STONE = BiomeCategory.MOUNTAIN_STONE;
    private static final BiomeCategory OCEAN_BEACH = BiomeCategory.OCEAN_BEACH;
    private static final BiomeCategory GENERIC = BiomeCategory.GENERIC;

    private static final TemplateEntry[] FARMER_SUPPLY = {
            e("minecraft:wheat", 8, 16), e("minecraft:bread", 6, 12), e("minecraft:potato", 8, 16),
            e("minecraft:carrot", 8, 16), e("minecraft:beetroot", 6, 12), e("minecraft:wheat_seeds", 6, 12),
            e("minecraft:apple", 6, 10), e("minecraft:pumpkin", 4, 8), e("minecraft:melon_slice", 6, 12)
    };
    private static final TemplateEntry[] FARMER_DEMAND = {
            e("minecraft:iron_hoe", 1, 2), e("minecraft:shears", 1, 2), e("minecraft:bone_meal", 4, 8)
    };
    private static final TemplateEntry[] FISHERMAN_SUPPLY = {
            e("minecraft:cod", 6, 12), e("minecraft:salmon", 4, 8), e("minecraft:tropical_fish", 1, 3),
            e("minecraft:pufferfish", 2, 4), e("minecraft:ink_sac", 3, 6)
    };
    private static final TemplateEntry[] FISHERMAN_DEMAND = {
            e("minecraft:iron_pickaxe", 1, 2), e("minecraft:coal", 4, 8), e("minecraft:bread", 6, 10),
            e("minecraft:apple", 4, 8)
    };
    private static final TemplateEntry[] SHEPHERD_SUPPLY = {
            e("minecraft:white_wool", 4, 10), e("minecraft:black_wool", 4, 8), e("minecraft:red_wool", 3, 6),
            e("minecraft:blue_wool", 3, 6), e("minecraft:white_carpet", 4, 8), e("minecraft:red_dye", 3, 6),
            e("minecraft:blue_dye", 3, 6), e("minecraft:yellow_dye", 3, 6)
    };
    private static final TemplateEntry[] SHEPHERD_DEMAND = {
            e("minecraft:shears", 1, 2), e("minecraft:bread", 6, 10), e("minecraft:apple", 4, 8),
            e("minecraft:carrot", 4, 8)
    };
    private static final TemplateEntry[] BUTCHER_SUPPLY = {
            e("minecraft:beef", 6, 12), e("minecraft:porkchop", 6, 12), e("minecraft:mutton", 6, 12),
            e("minecraft:chicken", 6, 12), e("minecraft:rabbit", 4, 8), e("minecraft:cooked_beef", 4, 8),
            e("minecraft:cooked_porkchop", 4, 8), e("minecraft:cooked_mutton", 4, 8),
            e("minecraft:cooked_chicken", 4, 8), e("minecraft:cooked_rabbit", 3, 6)
    };
    private static final TemplateEntry[] BUTCHER_DEMAND = {
            e("minecraft:coal", 4, 8), e("minecraft:charcoal", 4, 8), e("minecraft:bread", 4, 8),
            e("minecraft:apple", 4, 8)
    };
    private static final TemplateEntry[] TOOLSMITH_SUPPLY = {
            e("minecraft:iron_axe", 1, 2), e("minecraft:iron_pickaxe", 1, 2), e("minecraft:iron_shovel", 1, 3),
            e("minecraft:iron_hoe", 1, 2), e("minecraft:shears", 1, 3)
    };
    private static final TemplateEntry[] TOOLSMITH_DEMAND = {
            e("minecraft:iron_ingot", 6, 12), e("minecraft:diamond", 1, 2), e("minecraft:stick", 6, 12),
            e("minecraft:coal", 6, 12)
    };
    private static final TemplateEntry[] WEAPONSMITH_SUPPLY = {
            e("minecraft:iron_sword", 1, 2), e("minecraft:iron_axe", 1, 2), e("minecraft:bow", 1, 3),
            e("minecraft:arrow", 8, 16)
    };
    private static final TemplateEntry[] WEAPONSMITH_DEMAND = {
            e("minecraft:iron_ingot", 6, 12), e("minecraft:oak_log", 6, 12), e("minecraft:leather", 4, 8)
    };
    private static final TemplateEntry[] ARMORER_SUPPLY = {
            e("minecraft:iron_helmet", 1, 2), e("minecraft:iron_chestplate", 1, 1),
            e("minecraft:iron_leggings", 1, 1), e("minecraft:iron_boots", 1, 2),
            e("minecraft:leather_helmet", 1, 3), e("minecraft:leather_chestplate", 1, 2),
            e("minecraft:leather_leggings", 1, 2), e("minecraft:leather_boots", 1, 3)
    };
    private static final TemplateEntry[] ARMORER_DEMAND = {
            e("minecraft:iron_ingot", 8, 16), e("minecraft:leather", 4, 8), e("minecraft:coal", 6, 12)
    };
    private static final TemplateEntry[] MASON_SUPPLY = {
            e("minecraft:stone", 8, 16), e("minecraft:cobblestone", 8, 16), e("minecraft:stone_bricks", 6, 12),
            e("minecraft:smooth_stone", 6, 12), e("minecraft:andesite", 6, 12), e("minecraft:diorite", 6, 12),
            e("minecraft:granite", 6, 12)
    };
    private static final TemplateEntry[] MASON_DEMAND = {
            e("minecraft:clay", 4, 8), e("minecraft:coal", 6, 12), e("minecraft:gravel", 6, 12)
    };
    private static final TemplateEntry[] FLETCHER_SUPPLY = {
            e("minecraft:arrow", 8, 16), e("minecraft:bow", 1, 3), e("minecraft:stick", 6, 12)
    };
    private static final TemplateEntry[] FLETCHER_DEMAND = {
            e("minecraft:stick", 8, 16), e("minecraft:flint", 4, 8), e("minecraft:feather", 4, 8)
    };
    private static final TemplateEntry[] CARTOGRAPHER_SUPPLY = {
            e("minecraft:map", 1, 2)
    };
    private static final TemplateEntry[] CARTOGRAPHER_DEMAND = {
            e("minecraft:paper", 6, 12), e("minecraft:compass", 1, 2)
    };
    private static final TemplateEntry[] LIBRARIAN_SUPPLY = {
            e("minecraft:book", 3, 6), e("minecraft:writable_book", 2, 4)
    };
    private static final TemplateEntry[] LIBRARIAN_DEMAND = {
            e("minecraft:paper", 6, 12), e("minecraft:ink_sac", 3, 6)
    };
    private static final TemplateEntry[] LEATHERWORKER_SUPPLY = {
            e("minecraft:leather_helmet", 1, 3), e("minecraft:leather_chestplate", 1, 2),
            e("minecraft:leather_leggings", 1, 2), e("minecraft:leather_boots", 1, 3)
    };
    private static final TemplateEntry[] LEATHERWORKER_DEMAND = {
            e("minecraft:leather", 4, 8), e("minecraft:rabbit_hide", 3, 6), e("minecraft:coal", 4, 8)
    };
    private static final TemplateEntry[] CLERIC_SUPPLY = {
            e("minecraft:redstone_lamp", 1, 2), e("minecraft:glowstone_dust", 3, 6),
            e("minecraft:blaze_powder", 2, 4)
    };
    private static final TemplateEntry[] CLERIC_DEMAND = {
            e("minecraft:gold_ingot", 2, 4), e("minecraft:redstone", 4, 8), e("minecraft:glass_bottle", 4, 8)
    };

    private static final TemplateEntry[] AGRICULTURAL_SUPPLY = {
            e("minecraft:wheat", 8, 16), e("minecraft:carrot", 8, 16), e("minecraft:potato", 8, 16),
            e("minecraft:apple", 6, 12), e("minecraft:sweet_berries", 6, 12), e("minecraft:pumpkin", 4, 8),
            e("minecraft:melon_slice", 6, 12), e("minecraft:sugar_cane", 6, 12), e("minecraft:egg", 6, 12)
    };
    private static final TemplateEntry[] AGRICULTURAL_DEMAND = {
            e("minecraft:iron_hoe", 1, 2), e("minecraft:shears", 1, 2), e("minecraft:coal", 6, 12),
            e("minecraft:charcoal", 4, 8)
    };
    private static final TemplateEntry[] DESERT_SUPPLY = {
            e("minecraft:sand", 8, 16), e("minecraft:sandstone", 6, 12), e("minecraft:red_sand", 6, 12),
            e("minecraft:glass", 6, 12), e("minecraft:terracotta", 4, 8), e("minecraft:cactus", 4, 8),
            e("minecraft:sugar_cane", 4, 8)
    };
    private static final TemplateEntry[] DESERT_DEMAND = {
            e("minecraft:water_bucket", 1, 2), e("minecraft:potion", 4, 8), e("minecraft:bread", 6, 12),
            e("minecraft:cooked_beef", 4, 8), e("minecraft:cooked_chicken", 4, 8), e("minecraft:apple", 6, 12)
    };
    private static final TemplateEntry[] TAIGA_SUPPLY = {
            e("minecraft:spruce_log", 6, 12), e("minecraft:spruce_sapling", 4, 8),
            e("minecraft:sweet_berries", 6, 12), e("minecraft:glow_berries", 4, 8)
    };
    private static final TemplateEntry[] TAIGA_DEMAND = {
            e("minecraft:bread", 6, 12), e("minecraft:cooked_beef", 4, 8), e("minecraft:coal", 6, 12),
            e("minecraft:charcoal", 6, 12), e("minecraft:leather", 4, 8), e("minecraft:white_wool", 4, 8),
            e("minecraft:apple", 6, 12)
    };
    private static final TemplateEntry[] FOREST_SUPPLY = {
            e("minecraft:oak_log", 6, 12), e("minecraft:jungle_log", 6, 12), e("minecraft:oak_sapling", 4, 8),
            e("minecraft:sweet_berries", 6, 12), e("minecraft:glow_berries", 4, 8), e("minecraft:apple", 6, 12)
    };
    private static final TemplateEntry[] FOREST_DEMAND = {
            e("minecraft:iron_pickaxe", 1, 2), e("minecraft:iron_axe", 1, 2), e("minecraft:raw_iron", 4, 8),
            e("minecraft:bread", 6, 12), e("minecraft:apple", 6, 12)
    };
    private static final TemplateEntry[] MOUNTAIN_SUPPLY = {
            e("minecraft:cobblestone", 8, 16), e("minecraft:stone", 8, 16), e("minecraft:coal", 6, 12),
            e("minecraft:raw_iron", 4, 8), e("minecraft:raw_copper", 4, 8), e("minecraft:raw_gold", 2, 4),
            e("minecraft:andesite", 6, 12), e("minecraft:diorite", 6, 12), e("minecraft:granite", 6, 12)
    };
    private static final TemplateEntry[] MOUNTAIN_DEMAND = {
            e("minecraft:bread", 6, 12), e("minecraft:apple", 6, 12), e("minecraft:cooked_mutton", 4, 8),
            e("minecraft:iron_pickaxe", 1, 2), e("minecraft:iron_axe", 1, 2), e("minecraft:oak_log", 6, 12)
    };
    private static final TemplateEntry[] OCEAN_SUPPLY = {
            e("minecraft:cod", 6, 12), e("minecraft:salmon", 4, 8), e("minecraft:tropical_fish", 1, 3),
            e("minecraft:pufferfish", 2, 4), e("minecraft:ink_sac", 3, 6)
    };
    private static final TemplateEntry[] OCEAN_DEMAND = {
            e("minecraft:iron_axe", 1, 2), e("minecraft:shears", 1, 2), e("minecraft:oak_log", 6, 12),
            e("minecraft:bread", 6, 12), e("minecraft:apple", 6, 12)
    };
    private static final TemplateEntry[] GENERIC_SUPPLY = {
            e("minecraft:oak_log", 6, 12), e("minecraft:apple", 6, 12), e("minecraft:sweet_berries", 6, 12),
            e("minecraft:stone", 8, 16), e("minecraft:coal", 6, 12)
    };
    private static final TemplateEntry[] GENERIC_DEMAND = {
            e("minecraft:bread", 6, 12), e("minecraft:apple", 6, 12), e("minecraft:coal", 6, 12),
            e("minecraft:oak_log", 6, 12), e("minecraft:iron_pickaxe", 1, 2)
    };
    private static final TemplateEntry[] GENERIC_DAILY_DEMAND = {
            e("minecraft:bread", 6, 12), e("minecraft:cooked_beef", 4, 8), e("minecraft:apple", 4, 8),
            e("minecraft:coal", 6, 12), e("minecraft:oak_log", 6, 12)
    };

    /**
     * Shared immutable default instance. Declared after the data tables so the
     * static initializer can read them.
     */
    public static final DefaultOrderTemplates INSTANCE = defaults();
}
