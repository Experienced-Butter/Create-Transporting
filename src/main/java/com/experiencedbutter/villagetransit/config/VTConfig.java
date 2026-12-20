package com.experiencedbutter.villagetransit.config;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

import com.experiencedbutter.villagetransit.freight.FreightSettings;

import java.util.List;

/**
 * Every number in the mod lives here so server owners can re-balance without touching code.
 *
 * <p>The spec is registered as a SERVER config (it is part of world balance, not of the client
 * install). Because a spec that has not been loaded yet throws on {@code get()}, all values are
 * baked into an immutable {@link Snapshot} once the config file is read.</p>
 */
public final class VTConfig {

    public enum VillageCheckMode {
        /** Structure start of {@code #minecraft:village} AND enough beds / workstations nearby. */
        STRUCTURE_AND_POI,
        /** Structure start only. */
        STRUCTURE_ONLY,
        /** Bed / workstation POIs only, no structure requirement (self-built villages). */
        POI_ONLY
    }

    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    // ---------------------------------------------------------------- village
    private static final ModConfigSpec.ConfigValue<List<? extends String>> STRUCTURE_TAGS = B
            .comment("Structure tags that count as a village. Default: minecraft:village")
            .defineList("village.structureTags", List.of("minecraft:village"),
                    () -> "minecraft:village", o -> o instanceof String);
    private static final ModConfigSpec.ConfigValue<List<? extends String>> STRUCTURE_IDS = B
            .comment("Exact structure ids that count as a village, for modded villages (e.g. ctov:village_plains).")
            .defineList("village.structureIds", List.of(), () -> "", o -> o instanceof String);
    private static final ModConfigSpec.ConfigValue<List<? extends String>> STRUCTURE_NAME_CONTAINS = B
            .comment("Match any structure whose id contains one of these strings; covers most modded villages.")
            .defineList("village.structureNameContains", List.of("village"), () -> "village", o -> o instanceof String);    private static final ModConfigSpec.BooleanValue KEEP_PREVIOUS_COUNTS = B
            .comment("A survey that only saw part of the area keeps the previous (higher) villager count instead of dropping villagers it could not see.")
            .define("village.keepPreviousCountsWhenTruncated", true);    private static final ModConfigSpec.DoubleValue AVIATION_PREMIUM = B
            .comment("Multiplier applied to aviation payouts (manual piloting premium).")
            .defineInRange("aeronautics.premium", 1.5, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue AVIATION_OWNER_SHARE = B
            .comment("Share of an aviation payout that goes to the structure's nameplate owner.")
            .defineInRange("aeronautics.ownerShare", 0.6, 0.0, 1.0);
    private static final ModConfigSpec.IntValue AVIATION_FREE_DISTANCE = B
            .comment("No aviation payout for trips at or below this distance (blocks).")
            .defineInRange("aeronautics.freeDistance", 256, 0, 10000);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> AVIATION_MAIN_RULE = B
            .comment("Order of rules deciding which half keeps the nameplate after a split.")
            .defineListAllowEmpty("aeronautics.split.mainRule",
                    java.util.List.of("KEEP_UUID", "HAS_NAME", "MORE_BLOCKS", "HAS_CONNECTOR", "ORIGIN_ORDER"),
                    () -> "HAS_NAME", value -> value instanceof String);
    private static final ModConfigSpec.IntValue AVIATION_INHERIT_NAME = B
            .comment("Minutes a non-main half keeps the old nameplate (0 disables inheritance).")
            .defineInRange("aeronautics.split.inheritNameMinutes", 5, 0, 1440);    private static final ModConfigSpec.DoubleValue AVIATION_SPEED_BONUS = B
            .comment("Maximum extra multiplier from a fast full-cycle flight (0 disables the speed bonus).")
            .defineInRange("aeronautics.speedBonus", 0.6, 0.0, 5.0);    private static final ModConfigSpec.DoubleValue AVIATION_FATIGUE_SCALE = B
            .comment("How strongly the shared route fatigue applies to aviation. 1.0 = same as trains, 0 = none.")
            .defineInRange("aeronautics.routeFatigueScale", 0.4, 0.0, 1.0);    private static final ModConfigSpec.IntValue AIRCRAFT_THRESHOLD = B
            .comment("Clearance (blocks above the nearest supporting block, fluids included) above which a structure is treated as an aircraft instead of a car/boat.")
            .defineInRange("classification.aircraftThreshold", 30, 1, 512);
    private static final ModConfigSpec.DoubleValue GROUND_PREMIUM = B
            .comment("Payout multiplier for cars, boats and ground-effect vehicles (they must not earn the flight premium).")
            .defineInRange("classification.groundPremium", 1.25, 0.0, 10.0);    private static final ModConfigSpec.BooleanValue SPAWN_SEAT_VILLAGERS = B
            .comment("Spawn real villager entities on sub-level seats. Off by default: the client draws them instead, which does not lag behind the hull.")
            .define("aeronautics.spawnSeatVillagers", false);    private static final ModConfigSpec.IntValue AVIATION_HOURLY_CAP = B
            .comment("Per-structure aviation payout cap per hour, in cents. 0 = unlimited (independent of the train cap).")
            .defineInRange("aeronautics.hourlyCapPerStructure", 200000, 0, 10_000_000);    private static final ModConfigSpec.BooleanValue AVIATION_REQUIRE_NAME = B
            .comment("Skip aviation payouts when the structure has no nameplate matching a player.")
            .define("aeronautics.requireNameplateOwner", true);    private static final ModConfigSpec.EnumValue<VillageCheckMode> CHECK_MODE = B
            .comment("How a village station decides that it sits inside a village.",
                    "STRUCTURE_AND_POI: #minecraft:village structure start + nearby beds/workstations",
                    "STRUCTURE_ONLY: structure start only",
                    "POI_ONLY: beds/workstations only (player built villages)")
            .defineEnum("village.checkMode", VillageCheckMode.STRUCTURE_AND_POI);
    private static final ModConfigSpec.IntValue CENSUS_RADIUS = B
            .comment("Radius (blocks) around the station that is scanned for villagers and POIs.")
            .defineInRange("village.censusRadius", 64, 8, 128);
    private static final ModConfigSpec.IntValue STRUCTURE_MARGIN = B
            .comment("How far (blocks) the structure bounding box is expanded before scanning.")
            .defineInRange("village.structureMargin", 16, 0, 128);
    private static final ModConfigSpec.IntValue MIN_BEDS = B
            .comment("Minimum bed POIs inside the scan area for STRUCTURE_AND_POI / POI_ONLY.")
            .defineInRange("village.minBeds", 3, 0, 256);
    private static final ModConfigSpec.IntValue MIN_WORKSTATIONS = B
            .comment("Minimum workstation POIs inside the scan area.")
            .defineInRange("village.minWorkstations", 1, 0, 256);
    private static final ModConfigSpec.BooleanValue REQUIRE_FULLY_LOADED = B
            .comment("Only census when every chunk of the scan area is loaded.",
                    "Prevents under-counting a village whose far half is unloaded.")
            .define("village.requireFullyLoadedCensus", false);
    private static final ModConfigSpec.IntValue CENSUS_RETRY_TICKS = B
            .comment("Retry delay after a census was skipped because chunks were missing.")
            .defineInRange("village.censusRetryTicks", 200, 1, 24000);
    private static final ModConfigSpec.IntValue CENSUS_RETRY_MAX_TICKS = B
            .comment("Upper bound of the exponential back-off between census retries.")
            .defineInRange("village.censusRetryMaxTicks", 1200, 20, 24000);
    private static final ModConfigSpec.IntValue STALE_TIMEOUT_MINUTES = B
            .comment("After this many minutes without a successful census the station is marked stale.")
            .defineInRange("village.staleTimeoutMinutes", 30, 1, 1440);
    private static final ModConfigSpec.BooleanValue STOP_GENERATING_WHEN_STALE = B
            .comment("Stop creating travellers once the census is stale. Default false: keep using",
                    "the last known census so unloaded villages keep producing travellers.")
            .define("village.stopGeneratingWhenStale", false);
    private static final ModConfigSpec.BooleanValue INVALID_WHEN_NO_VILLAGERS = B
            .comment("A village station becomes invalid when the village has no villagers left.")
            .define("village.invalidWhenNoVillagers", true);
    private static final ModConfigSpec.IntValue MIN_STATION_SEPARATION = B
            .comment("Minimum distance (blocks, same dimension) between two village stations.")
            .defineInRange("village.minStationSeparation", 48, 0, 512);
    private static final ModConfigSpec.BooleanValue ONE_STATION_PER_VILLAGE = B
            .comment("Only one village station may claim a given village.")
            .define("village.oneStationPerVillage", true);

    // ---------------------------------------------------------------- station
    private static final ModConfigSpec.IntValue CENSUS_BASE_TICKS = B
            .comment("Base delay between two censuses (20 ticks = 1 second).")
            .defineInRange("station.censusBaseTicks", 1200, 200, 24000);
    private static final ModConfigSpec.IntValue CENSUS_PER_VILLAGER_TICKS = B
            .comment("Extra census delay per villager, so large villages are checked less often.")
            .defineInRange("station.censusPerVillagerTicks", 60, 0, 1200);
    private static final ModConfigSpec.IntValue CENSUS_MAX_TICKS = B
            .comment("Cap for the per-villager part of the census delay.")
            .defineInRange("station.censusMaxTicks", 4800, 0, 60000);
    private static final ModConfigSpec.IntValue CENSUS_JITTER_TICKS = B
            .comment("Random jitter added to the census delay.")
            .defineInRange("station.censusJitterTicks", 600, 0, 6000);
    private static final ModConfigSpec.IntValue PASSENGER_CAPACITY = B
            .comment("How many travellers a village station can hold at once.")
            .defineInRange("station.passengerCapacity", 64, 1, 512);
    private static final ModConfigSpec.IntValue REFRESH_COOLDOWN_TICKS = B
            .comment("Cooldown of the manual refresh button.")
            .defineInRange("station.refreshButtonCooldownTicks", 20, 0, 1200);
    private static final ModConfigSpec.BooleanValue LAMP_REQUIRES_ACTIVE_STATION = B
            .comment("A platform lamp only works while its village station is active.")
            .define("station.lampRequiresActiveStation", true);

    // ---------------------------------------------------------------- passenger
    private static final ModConfigSpec.DoubleValue TRAVEL_CHANCE = B
            .comment("Chance per valid villager that a traveller is created during a list update.")
            .defineInRange("passenger.travelChance", 0.10, 0.0, 1.0);
    private static final ModConfigSpec.IntValue PATIENCE_DECAY_EVERY = B
            .comment("How many list updates pass before waiting travellers lose one patience point.")
            .defineInRange("passenger.patienceDecayEveryUpdates", 1, 1, 100);
    private static final ModConfigSpec.IntValue MAX_PER_UPDATE = B
            .comment("Hard cap of new travellers per list update.")
            .defineInRange("passenger.maxPerUpdate", 8, 1, 64);
    private static final ModConfigSpec.IntValue UPDATE_MIN_TICKS = B
            .comment("Minimum delay between two list updates (ticks).")
            .defineInRange("passenger.updateMinTicks", 1200, 100, 24000);
    private static final ModConfigSpec.IntValue UPDATE_MAX_TICKS = B
            .comment("Maximum delay between two list updates (ticks).")
            .defineInRange("passenger.updateMaxTicks", 3600, 100, 24000);
    private static final ModConfigSpec.IntValue ULTRA_RARE_ONE_IN = B
            .comment("Ultra patient travellers appear with a 1/N chance. 0 disables them.")
            .defineInRange("passenger.ultraRareOneIn", 64, 0, 100000);
    private static final ModConfigSpec.IntValue ULTRA_CAP = B
            .comment("How many ultra patient travellers a station may hold.")
            .defineInRange("passenger.ultraCap", 2, 0, 64);
    private static final ModConfigSpec.ConfigValue<List<? extends Integer>> PATIENCE_WEIGHTS = B
            .comment("Weights for patience 1..8. Must contain 8 positive numbers.")
            .defineList("passenger.patienceWeights", List.of(1, 4, 7, 9, 6, 3, 2, 1),
                    () -> 1, o -> o instanceof Number n && n.intValue() > 0);
    private static final ModConfigSpec.ConfigValue<List<? extends Double>> EMPLOYED_WEIGHTS = B
            .comment("Purpose weights for employed villagers: travel, relocate, trade.")
            .defineList("passenger.employedWeights", List.of(0.30, 0.10, 0.60),
                    () -> 0.30, o -> o instanceof Number n && n.doubleValue() >= 0);
    private static final ModConfigSpec.ConfigValue<List<? extends Double>> UNEMPLOYED_WEIGHTS = B
            .comment("Purpose weights for unemployed villagers: travel, relocate, trade.")
            .defineList("passenger.unemployedWeights", List.of(0.30, 0.60, 0.10),
                    () -> 0.30, o -> o instanceof Number n && n.doubleValue() >= 0);

    // ---------------------------------------------------------------- preference
    private static final ModConfigSpec.IntValue TRAVEL_BELOW = B
            .comment("Travel purpose is satisfied in villages with fewer villagers than this.")
            .defineInRange("preference.travelBelow", 15, 1, 200);
    private static final ModConfigSpec.IntValue TRADE_ABOVE = B
            .comment("Trade purpose is satisfied in villages with more villagers than this.")
            .defineInRange("preference.tradeAbove", 15, 1, 200);
    private static final ModConfigSpec.DoubleValue RELOCATE_MAX_UNEMPLOYED = B
            .comment("Relocate purpose is satisfied when the unemployed villager share is at most this.")
            .defineInRange("preference.relocateMaxUnemployedRatio", 0.25, 0.0, 1.0);

    // ---------------------------------------------------------------- reward
    private static final ModConfigSpec.IntValue BASE_TRAVEL = B
            .comment("Base reward (in cents, 10 = 1 copper coin) per purpose.")
            .defineInRange("reward.baseTravel", 20, 0, 100000);
    private static final ModConfigSpec.IntValue BASE_RELOCATE = B
            .defineInRange("reward.baseRelocate", 10, 0, 100000);
    private static final ModConfigSpec.IntValue BASE_TRADE = B
            .defineInRange("reward.baseTrade", 35, 0, 100000);
    private static final ModConfigSpec.DoubleValue PATIENCE_BASE = B
            .comment("Patience multiplier: base + perPoint * patience.")
            .defineInRange("reward.patienceBase", 0.60, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue PATIENCE_PER_POINT = B
            .defineInRange("reward.patiencePerPoint", 0.15, 0.0, 10.0);
    private static final ModConfigSpec.IntValue FREE_DISTANCE = B
            .comment("No distance bonus below this many blocks (anti short-shuttle rule).")
            .defineInRange("reward.freeDistance", 256, 0, 10000);
    private static final ModConfigSpec.IntValue DISTANCE_K = B
            .comment("Saturation constant of the distance curve.")
            .defineInRange("reward.distanceK", 256, 1, 10000);
    private static final ModConfigSpec.DoubleValue CAP_TRAVEL = B
            .comment("Maximum distance multiplier per purpose.")
            .defineInRange("reward.capTravel", 2.0, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CAP_RELOCATE = B
            .defineInRange("reward.capRelocate", 1.0, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CAP_TRADE = B
            .defineInRange("reward.capTrade", 1.5, 0.0, 10.0);
    private static final ModConfigSpec.IntValue CROSS_DIMENSION_DISTANCE = B
            .comment("Distance used when origin and destination are in different dimensions.")
            .defineInRange("reward.crossDimensionDistance", 4096, 0, 1000000);
    private static final ModConfigSpec.DoubleValue ACCIDENT_PENALTY = B
            .comment("Multiplier applied to the calculated payout when a train crashes / is dismantled.")
            .defineInRange("reward.accidentPenaltyFactor", 1.0, 0.0, 10.0);
    private static final ModConfigSpec.IntValue MAX_PAYOUT_PER_ARRIVAL = B
            .comment("Cap of the total payout of a single arrival. 0 disables the cap.")
            .defineInRange("reward.maxPayoutPerArrival", 50000, 0, 10000000);
    private static final ModConfigSpec.IntValue HOURLY_CAP_PER_STATION = B
            .comment("Safety cap of rewards per village station per hour. 0 disables the cap.")
            .defineInRange("reward.hourlyCapPerStation", 300000, 0, 100000000);
    private static final ModConfigSpec.BooleanValue ROUTE_FATIGUE_ENABLED = B
            .comment("Repeated runs between the same two villages pay less (anti farm).")
            .define("reward.routeFatigueEnabled", true);
    private static final ModConfigSpec.IntValue ROUTE_FATIGUE_HALF_LIFE = B
            .defineInRange("reward.routeFatigueHalfLifeSeconds", 1800, 30, 86400);
    private static final ModConfigSpec.DoubleValue ROUTE_FATIGUE_K = B
            .defineInRange("reward.routeFatigueK", 4.0, 0.1, 100.0);
    private static final ModConfigSpec.DoubleValue ROUTE_FATIGUE_FLOOR = B
            .defineInRange("reward.routeFatigueFloor", 0.2, 0.0, 1.0);

    // ---------------------------------------------------------------- lamp
    private static final ModConfigSpec.IntValue MAX_VILLAGE_DISTANCE = B
            .comment("Maximum distance (blocks) between a platform lamp and its village station.")
            .defineInRange("lamp.maxVillageDistance", 64, 1, 512);
    private static final ModConfigSpec.IntValue MAX_STATION_DISTANCE = B
            .comment("Maximum distance (blocks) between a platform lamp and a train station or docking connector.")
            .defineInRange("lamp.maxStationDistance", 64, 1, 512);
    private static final ModConfigSpec.BooleanValue ALLOW_SHARED_LINKS = B
            .comment("Allow several lamps to bind the same train station.")
            .define("lamp.allowSharedLinks", true);

    // ---------------------------------------------------------------- economy
    private static final ModConfigSpec.LongValue MAX_BALANCE = B
            .comment("Upper bound of a wallet. Inserts beyond it are rejected.")
            .defineInRange("economy.maxBalance", 9_000_000_000_000_000L, 0L, Long.MAX_VALUE);
    private static final ModConfigSpec.BooleanValue WITHDRAW_MODE_DEFAULT = B
            .comment("Trade station starts in withdraw mode instead of deposit mode.")
            .define("economy.withdrawModeDefault", false);
    private static final ModConfigSpec.IntValue REFILL_INTERVAL_TICKS = B
            .defineInRange("economy.refillIntervalTicks", 20, 1, 1200);
    private static final ModConfigSpec.IntValue MAX_MINT_PER_REFILL = B
            .defineInRange("economy.maxMintPerRefill", 1, 1, 64);
    private static final ModConfigSpec.IntValue MAX_MANUAL_MINT_PER_SLOT = B
            .defineInRange("economy.maxManualMintPerSlot", 64, 1, 64);
    private static final ModConfigSpec.BooleanValue OWNER_ONLY_GUI = B
            .comment("Only the owner may open the trade station interface.")
            .define("economy.ownerOnlyGui", true);

    // ---------------------------------------------------------------- seat / debug
    private static final ModConfigSpec.BooleanValue BLOCK_PLAYER_SEAT_WHEN_OCCUPIED = B
            .comment("A passenger seat holding a traveller cannot be sat on by players.")
            .define("seat.blockPlayerSeatWhenOccupied", true);
    private static final ModConfigSpec.BooleanValue DROP_ON_NON_TRAIN_DISMANTLE = B
            .comment("Travellers of a non-train contraption are dropped when it is dismantled.")
            .define("seat.dropPassengersOnNonTrainDismantle", true);
    private static final ModConfigSpec.BooleanValue LOG_CENSUS = B.define("debug.logCensus", false);
    private static final ModConfigSpec.BooleanValue LOG_TRANSFERS = B.define("debug.logTransfers", false);
    private static final ModConfigSpec.BooleanValue LOG_ECONOMY = B.define("debug.logEconomy", false);

    private static final ModConfigSpec.IntValue FOOD_FEED_INTERVAL = B
            .comment("Traveller feeding period while travelling, in ticks (200 = 10 seconds).")
            .defineInRange("food.feedIntervalTicks", 200, 20, 72000);

    /** How often travelling travellers are fed from food shelves (ticks); falls back to 200 before config load. */
    public static int foodFeedIntervalTicks() {
        try {
            return Math.max(20, FOOD_FEED_INTERVAL.get());
        } catch (Throwable ignored) {
            return 200;
        }
    }

    // ------------------------------------------------------------------ catering (v0.3 food balance)
    private static final ModConfigSpec.DoubleValue CATERING_FILL_UNIT = B
            .comment("Catering: currency value per point of (nutrition + restored saturation).")
            .defineInRange("catering.fillUnit", 1.0, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue CATERING_FILL_CAP = B
            .comment("Catering: hard cap for the fill (nutrition + saturation) part of one portion.")
            .defineInRange("catering.fillCap", 24.0, 0.0, 10000.0);
    private static final ModConfigSpec.DoubleValue CATERING_EFFECT_DURATION_UNIT_SECONDS = B
            .comment("Catering: seconds of effect that count as one effect unit.")
            .defineInRange("catering.effectDurationUnitSeconds", 30.0, 1.0, 3600.0);
    private static final ModConfigSpec.DoubleValue CATERING_EFFECT_DURATION_CAP_SECONDS = B
            .comment("Catering: maximum seconds of one effect that are scored (long effects are truncated).")
            .defineInRange("catering.effectDurationCapSeconds", 240.0, 1.0, 72000.0);
    private static final ModConfigSpec.DoubleValue CATERING_EFFECT_TOTAL_CAP = B
            .comment("Catering: cap for the sum of all effects of one portion (symmetrical, negative effects count too).")
            .defineInRange("catering.effectTotalCap", 20.0, 0.0, 10000.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_K = B
            .comment("Catering: fill multiplier added per unit of recipe complexity.")
            .defineInRange("catering.complexityK", 0.15, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_CAP = B
            .comment("Catering: maximum recipe complexity counted for the multiplier.")
            .defineInRange("catering.complexityCap", 4.0, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue CATERING_QUALITY_K = B
            .comment("Catering: fill multiplier added per alcohol quality tier above 1.")
            .defineInRange("catering.qualityK", 0.25, 0.0, 10.0);
    private static final ModConfigSpec.IntValue CATERING_QUALITY_MAX_TIER = B
            .comment("Catering: highest alcohol quality tier counted.")
            .defineInRange("catering.qualityMaxTier", 4, 1, 20);
    private static final ModConfigSpec.DoubleValue CATERING_ALCOHOL_FLOOR = B
            .comment("Catering: final value floor for alcoholic drinks (never below a plain sandwich).")
            .defineInRange("catering.alcoholFloor", 24.0, 0.0, 10000.0);
    private static final ModConfigSpec.IntValue CATERING_MAX_MEAL_VALUE = B
            .comment("Catering: absolute cap for a single portion's value.")
            .defineInRange("catering.maxMealValue", 60, 0, 100000);
    private static final ModConfigSpec.DoubleValue CATERING_FULL_MEAL_SPEED = B
            .comment("Catering: train speed in blocks/second used to estimate how many full-value meals fit into the origin-to-destination distance.",
                    "Full-value portions = floor(distance / (speed * food.feedIntervalTicks / 20)).",
                    "Default 28 = Create's default unpowered train top speed (raise to 40 for powered trains or lower for slow modpacks).")
            .defineInRange("catering.fullMealSpeed", 28.0, 1.0, 200.0);
    private static final ModConfigSpec.DoubleValue CATERING_OVER_ALLOWANCE_RATIO = B
            .comment("Catering: payout ratio for meal portions beyond the distance-based full allowance (1.0 = full, 0.5 = half value).")
            .defineInRange("catering.overAllowanceRatio", 0.5, 0.0, 1.0);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> CATERING_EFFECT_WEIGHT_OVERRIDES = B
            .comment("Catering: effect weight overrides, entries like \"minecraft:regeneration=4.0\" (per 30 s unit, amplifier 0).")
            .defineList("catering.effectWeightOverrides", java.util.List.of(),
                    () -> "minecraft:regeneration=4.0", o -> o instanceof String);

    private static final ModConfigSpec.DoubleValue CATERING_QUALITY_MAX_MULTIPLIER = B
            .comment("Catering: maximum alcohol quality multiplier.")
            .defineInRange("catering.qualityMaxMultiplier", 2.0, 1.0, 10.0);
    private static final ModConfigSpec.IntValue CATERING_COMPLEXITY_MAX_DEPTH = B
            .comment("Catering: recipe-graph recursion depth for complexity (1-8).")
            .defineInRange("catering.complexityMaxDepth", 4, 1, 8);
    private static final ModConfigSpec.IntValue CATERING_COMPLEXITY_MAX_RECIPES = B
            .comment("Catering: how many recipes per item are evaluated for complexity.")
            .defineInRange("catering.complexityMaxRecipesPerItem", 4, 1, 16);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_PORTION_PREMIUM = B
            .comment("Catering: flat complexity premium per single-serving portion of a placeable dish.")
            .defineInRange("catering.complexityPortionPremium", 0.5, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_INGREDIENT_WEIGHT = B
            .comment("Catering: complexity added per ingredient slot.")
            .defineInRange("catering.complexityIngredientWeight", 0.25, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_SUB_WEIGHT = B
            .comment("Catering: how strongly intermediate recipes count into a parent recipe.")
            .defineInRange("catering.complexitySubRecipeWeight", 0.5, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_SUB_CAP = B
            .comment("Catering: cap for the summed intermediate-recipe contribution.")
            .defineInRange("catering.complexitySubRecipeCap", 4.0, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_STEP_CRAFTING = B
            .comment("Catering: complexity weight of one crafting step.")
            .defineInRange("catering.complexityStepCrafting", 1.0, 0.0, 20.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_STEP_SMELTING = B
            .comment("Catering: complexity weight of one smelting/smoking/campfire step.")
            .defineInRange("catering.complexityStepSmelting", 1.2, 0.0, 20.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_STEP_CUTTING = B
            .comment("Catering: complexity weight of one cutting/serving/chopping step.")
            .defineInRange("catering.complexityStepCutting", 1.5, 0.0, 20.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_STEP_COOKING = B
            .comment("Catering: complexity weight of one dedicated-cookware step (Farmer's Delight, Kaleidoscope).")
            .defineInRange("catering.complexityStepCooking", 2.0, 0.0, 20.0);
    private static final ModConfigSpec.DoubleValue CATERING_COMPLEXITY_STEP_OTHER = B
            .comment("Catering: complexity weight of any other modded recipe type.")
            .defineInRange("catering.complexityStepOther", 1.5, 0.0, 20.0);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> CATERING_ALCOHOL_WORDS = B
            .comment("Catering: item id substrings treated as alcoholic drinks (in addition to #cvtransit:alcoholic_drinks).")
            .defineList("catering.alcoholWords", java.util.List.of("wine", "cider", "mead", "beer", "ale", "vodka",
                            "whiskey", "whisky", "rum", "brandy", "champagne", "moonshine", "sake", "liquor"),
                    () -> "wine", o -> o instanceof String);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> CATERING_KALEIDOSCOPE_TIERS = B
            .comment("Catering: Kaleidoscope quality name -> tier mapping, entries like \"SUPERB=4\".")
            .defineList("catering.kaleidoscopeQualityTiers",
                    java.util.List.of("SUPERB=4", "EXCELLENT=3", "STANDARD=2", "POOR=1"),
                    () -> "SUPERB=4", o -> o instanceof String);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> CATERING_EFFECT_WEIGHTS = B
            .comment("Catering: base effect weight table, entries like \"minecraft:regeneration=4.0\" (per duration unit, amplifier 0). Empty = built-in defaults.")
            .defineList("catering.effectWeights",
                    com.experiencedbutter.villagetransit.food.CateringBalance.defaultEffectWeightEntries(),
                    () -> "minecraft:regeneration=4.0", o -> o instanceof String);

    private static final ModConfigSpec.IntValue CATERING_DISPENSER_BIND_RANGE = B
            .comment("Catering: maximum distance (blocks) between a train station/docking connector target and the food dispenser placed for it.")
            .defineInRange("catering.dispenserBindRange", 5, 1, 64);
    // ------------------------------------------------------------------ debug (catering records)
    private static final ModConfigSpec.BooleanValue DEBUG_LOG_CATERING_FEEDING = B
            .comment("Debug: log every traveller feeding (seat, food, value, credited).")
            .define("debug.logCateringFeeding", false);
    private static final ModConfigSpec.BooleanValue DEBUG_LOG_CATERING_REFILL = B
            .comment("Debug: log every shelf refill (source storage, food, target).")
            .define("debug.logCateringRefill", false);
    private static final ModConfigSpec.BooleanValue DEBUG_LOG_CATERING_CONVERSION = B
            .comment("Debug: log food conversions (packaging/unsealing, dispensing, player eating, containers).")
            .define("debug.logCateringConversion", false);
    private static final ModConfigSpec.BooleanValue DEBUG_CATERING_SEPARATE_LOG = B
            .comment("Debug: write enabled catering records to a separate log file in the logs folder instead of latest.log (false = latest.log only).")
            .define("debug.separateCateringLogFile", false);
    private static final ModConfigSpec.ConfigValue<String> DEBUG_CATERING_LOG_FILE_NAME = B
            .comment("Debug: file name (inside the logs folder) of the separate catering log.")
            .define("debug.cateringLogFileName", "create_village_transit.log");
    /** Baked catering settings; falls back to code defaults before the config is loaded. */
    public static com.experiencedbutter.villagetransit.food.CateringBalance.Settings cateringSettings() {
        try {
            return new com.experiencedbutter.villagetransit.food.CateringBalance.Settings(
                    CATERING_FILL_UNIT.get(), CATERING_FILL_CAP.get(),
                    CATERING_EFFECT_DURATION_UNIT_SECONDS.get(), CATERING_EFFECT_DURATION_CAP_SECONDS.get(),
                    CATERING_EFFECT_TOTAL_CAP.get(), CATERING_COMPLEXITY_K.get(), CATERING_COMPLEXITY_CAP.get(),
                    CATERING_QUALITY_K.get(), CATERING_QUALITY_MAX_TIER.get(), CATERING_ALCOHOL_FLOOR.get(),
                    CATERING_MAX_MEAL_VALUE.get(), CATERING_QUALITY_MAX_MULTIPLIER.get());
        } catch (Throwable ignored) {
            return new com.experiencedbutter.villagetransit.food.CateringBalance.Settings(
                    1.0, 24.0, 30.0, 240.0, 20.0, 0.15, 4.0, 0.25, 4, 24.0, 60, 2.0);
        }
    }

    /** Baked recipe-complexity settings. */
    public static com.experiencedbutter.villagetransit.food.FoodComplexity.Settings complexitySettings() {
        try {
            return new com.experiencedbutter.villagetransit.food.FoodComplexity.Settings(
                    CATERING_COMPLEXITY_MAX_DEPTH.get(), CATERING_COMPLEXITY_MAX_RECIPES.get(),
                    CATERING_COMPLEXITY_PORTION_PREMIUM.get(), CATERING_COMPLEXITY_INGREDIENT_WEIGHT.get(),
                    CATERING_COMPLEXITY_SUB_WEIGHT.get(), CATERING_COMPLEXITY_SUB_CAP.get(),
                    CATERING_COMPLEXITY_STEP_CRAFTING.get(), CATERING_COMPLEXITY_STEP_SMELTING.get(),
                    CATERING_COMPLEXITY_STEP_CUTTING.get(), CATERING_COMPLEXITY_STEP_COOKING.get(),
                    CATERING_COMPLEXITY_STEP_OTHER.get());
        } catch (Throwable ignored) {
            return com.experiencedbutter.villagetransit.food.FoodComplexity.Settings.DEFAULTS;
        }
    }

    /** Assumed full train speed (blocks/second) for the distance-based full-value meal allowance. */
    public static double cateringFullMealSpeed() {
        try {
            return Math.max(1.0, CATERING_FULL_MEAL_SPEED.get());
        } catch (Throwable ignored) {
            return 28.0;
        }
    }

    /** Payout ratio for meal portions beyond the distance-based full allowance. */
    public static double cateringOverAllowanceRatio() {
        try {
            return Math.max(0.0, Math.min(1.0, CATERING_OVER_ALLOWANCE_RATIO.get()));
        } catch (Throwable ignored) {
            return 0.5;
        }
    }

    /** Effective effect weight table: configured base table (or built-in defaults when empty) plus overrides. */
    public static java.util.Map<String, Double> cateringEffectOverrides() {
        java.util.Map<String, Double> merged = new java.util.LinkedHashMap<>();
        try {
            java.util.List<String> base = new java.util.ArrayList<>();
            for (Object o : CATERING_EFFECT_WEIGHTS.get()) {
                if (o instanceof String s) {
                    base.add(s);
                }
            }
            if (base.isEmpty()) {
                base = com.experiencedbutter.villagetransit.food.CateringBalance.defaultEffectWeightEntries();
            }
            merged.putAll(com.experiencedbutter.villagetransit.food.CateringBalance.parseOverrides(base));
        } catch (Throwable ignored) {
            merged.putAll(com.experiencedbutter.villagetransit.food.CateringBalance.DEFAULT_EFFECT_WEIGHTS);
            merged.putAll(com.experiencedbutter.villagetransit.food.CateringBalance.INSTANT_EFFECT_WEIGHTS);
        }
        try {
            java.util.List<String> overrides = new java.util.ArrayList<>();
            for (Object o : CATERING_EFFECT_WEIGHT_OVERRIDES.get()) {
                if (o instanceof String s) {
                    overrides.add(s);
                }
            }
            merged.putAll(com.experiencedbutter.villagetransit.food.CateringBalance.parseOverrides(overrides));
        } catch (Throwable ignored) {
        }
        return merged;
    }

    public static int cateringDispenserBindRange() {
        try {
            return CATERING_DISPENSER_BIND_RANGE.get();
        } catch (Throwable ignored) {
            return 5;
        }
    }
    public static java.util.List<? extends String> alcoholWords() {
        try {
            return CATERING_ALCOHOL_WORDS.get();
        } catch (Throwable ignored) {
            return java.util.List.of();
        }
    }

    public static java.util.Map<String, Integer> kaleidoscopeTiers() {
        try {
            java.util.List<String> entries = new java.util.ArrayList<>();
            for (Object o : CATERING_KALEIDOSCOPE_TIERS.get()) {
                if (o instanceof String s) {
                    entries.add(s);
                }
            }
            java.util.Map<String, Integer> tiers = new java.util.LinkedHashMap<>();
            for (String entry : entries) {
                int eq = entry.indexOf('=');
                if (eq <= 0 || eq == entry.length() - 1) {
                    continue;
                }
                try {
                    tiers.put(entry.substring(0, eq).trim(), Integer.parseInt(entry.substring(eq + 1).trim()));
                } catch (NumberFormatException ignored) {
                }
            }
            return tiers;
        } catch (Throwable ignored) {
            return java.util.Map.of();
        }
    }

    public static boolean debugLogCateringFeeding() {
        try {
            return DEBUG_LOG_CATERING_FEEDING.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean debugLogCateringRefill() {
        try {
            return DEBUG_LOG_CATERING_REFILL.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean debugLogCateringConversion() {
        try {
            return DEBUG_LOG_CATERING_CONVERSION.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean debugCateringSeparateLog() {
        try {
            return DEBUG_CATERING_SEPARATE_LOG.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String debugCateringLogFileName() {
        try {
            String name = DEBUG_CATERING_LOG_FILE_NAME.get();
            if (name != null && !name.isBlank()) {
                return name;
            }
        } catch (Throwable ignored) {
        }
        return "create_village_transit.log";
    }

    // ------------------------------------------------------------------ freight (v0.4)
    // Defaults must stay identical to FreightSettings.DEFAULTS. Time values are configured in
    // minutes for readability and converted to wall-clock milliseconds (* 60000) when baked.
    private static final ModConfigSpec.IntValue FREIGHT_NAMES_COOLDOWN_MINUTES = B
            .comment("Freight: minutes after a village's name was set before it may be renamed again.",
                    "Stored as wall-clock milliseconds (minutes * 60000), so the cooldown keeps running while chunks are unloaded or the server is offline.")
            .defineInRange("freight.names.cooldownMinutes", 1440, 1, 525600);
    private static final ModConfigSpec.IntValue FREIGHT_PACKAGES_TIMEOUT_MINUTES = B
            .comment("Freight: minutes an undelivered package waits before it times out and is returned/expired.",
                    "Wall-clock minutes (converted to milliseconds, * 60000); default 1440 = 24 hours.")
            .defineInRange("freight.packages.timeoutMinutes", 1440, 1, 525600);
    private static final ModConfigSpec.IntValue FREIGHT_ADDRESSES_QUARANTINE_MINUTES = B
            .comment("Freight: minutes a bad/failed delivery address stays quarantined before it can be used again.",
                    "Wall-clock minutes (converted to milliseconds, * 60000); default 1440 = 24 hours.")
            .defineInRange("freight.addresses.quarantineMinutes", 1440, 1, 525600);
    private static final ModConfigSpec.LongValue FREIGHT_ORDERS_CYCLE_TICKS = B
            .comment("Freight: delay between two order processing cycles, in ticks (20 ticks = 1 second).",
                    "Tick based, unlike the wall-clock minute values above.")
            .defineInRange("freight.orders.cycleTicks", 1200L, 1L, 1_000_000L);
    private static final ModConfigSpec.IntValue FREIGHT_VILLAGES_OUTBOUND_QUEUE_LIMIT = B
            .comment("Freight: maximum number of outbound packages a single village may queue at once. 0 disables queuing.")
            .defineInRange("freight.villages.outboundQueueLimit", 1024, 0, 1_000_000);
    private static final ModConfigSpec.IntValue FREIGHT_VILLAGES_AUTO_REISSUE_LIMIT = B
            .comment("Freight: how many times a village-to-village order is automatically reissued when it fails. 0 disables auto reissue.")
            .defineInRange("freight.villages.villageToVillageAutoReissueLimit", 1, 0, 10_000);
    private static final ModConfigSpec.DoubleValue FREIGHT_PENALTY_MULTIPLIER = B
            .comment("Freight: multiplier applied to the carrier penalty for failed/late freight deliveries (1.0 = normal penalty, 2.0 = double).")
            .defineInRange("freight.penalty.freightMultiplier", 2.0, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue FREIGHT_PENALTY_STRUCTURE_DRIVER_SHARE = B
            .comment("Freight: share of a structure penalty charged to the structure's driver (the rest goes to the owner; 0.8 = 80% driver / 20% owner).")
            .defineInRange("freight.penalty.structureDriverShare", 0.8, 0.0, 1.0);
    private static final ModConfigSpec.IntValue FREIGHT_ORDERS_MAX_LINES = B
            .comment("Freight: maximum number of cargo lines a single freight order may contain.")
            .defineInRange("freight.orders.maxLines", 8, 1, 64);
    private static final ModConfigSpec.LongValue FREIGHT_PRICING_MAX_UNIT_PRICE = B
            .comment("Freight: maximum price per unit of cargo, in cents (10 = 1 copper coin). 0 forces every unit price to 0.")
            .defineInRange("freight.pricing.maxUnitPrice", 2000L, 0L, 1_000_000_000L);
    private static final ModConfigSpec.LongValue FREIGHT_PRICING_MAX_ORDER_VALUE = B
            .comment("Freight: maximum total value of a single freight order, in cents. 0 forces every order value to 0.")
            .defineInRange("freight.pricing.maxOrderValue", 100_000L, 0L, 10_000_000_000L);
    private static final ModConfigSpec.DoubleValue FREIGHT_PASSENGER_BASIC_MULTIPLIER = B
            .comment("Freight: payout multiplier for basic (non-quality) passenger service.")
            .defineInRange("freight.passenger.basicMultiplier", 0.6, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue FREIGHT_PASSENGER_QUALITY_MULTIPLIER = B
            .comment("Freight: payout multiplier for quality passenger service (with catering).")
            .defineInRange("freight.passenger.qualityMultiplier", 1.0, 0.0, 10.0);
    private static final ModConfigSpec.DoubleValue FREIGHT_PASSENGER_TOP_MULTIPLIER = B
            .comment("Freight: payout multiplier for top-tier passenger service (quality requirements met and top catering).")
            .defineInRange("freight.passenger.topMultiplier", 3.0, 0.0, 10.0);
    private static final ModConfigSpec.IntValue FREIGHT_CATERING_TOP_MIN_EXPECTED_MEALS = B
            .comment("Freight: minimum number of expected meals a train must carry to qualify for top-tier passenger service. 0 disables the check.")
            .defineInRange("freight.catering.topMinExpectedMeals", 4, 0, 10_000);
    private static final ModConfigSpec.DoubleValue FREIGHT_CATERING_TOP_MIN_COVERAGE = B
            .comment("Freight: minimum share (0..1) of expected meals that must be served to qualify for top-tier passenger service.")
            .defineInRange("freight.catering.topMinCoverage", 0.8, 0.0, 1.0);
    private static final ModConfigSpec.DoubleValue FREIGHT_CATERING_TOP_MIN_TOP_RATIO = B
            .comment("Freight: minimum share (0..1) of served meals that must be top-quality meals to qualify for top-tier passenger service.")
            .defineInRange("freight.catering.topMinTopRatio", 0.6, 0.0, 1.0);

    // ---------------------------------------------------------------- license plates (v0.4)
    private static final ModConfigSpec.BooleanValue LICENSE_REQUIRE_PLATE = B
            .comment("License plates: require a valid license plate owner for structure owner lookups.",
                    "When true, structures without a plate are treated as having no owner even if the legacy nameplate fallback is enabled.")
            .define("license.requirePlate", false);
    private static final ModConfigSpec.BooleanValue LICENSE_FALLBACK_TO_LEGACY_NAMEPLATE = B
            .comment("License plates: when a structure has no license plate, fall back to the legacy nameplate-name owner rule.",
                    "Ignored when license.requirePlate is true.")
            .define("license.fallbackToLegacyNameplate", true);

    /** License plates: whether a plate is mandatory (no legacy nameplate fallback). Default false. */
    public static boolean licenseRequirePlate() {
        try {
            return LICENSE_REQUIRE_PLATE.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** License plates: whether the legacy nameplate fallback is allowed. Default true. */
    public static boolean licenseFallbackToLegacyNameplate() {
        try {
            return LICENSE_FALLBACK_TO_LEGACY_NAMEPLATE.get();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Bakes the freight settings from the loaded spec, converting minutes to milliseconds. */
    private static FreightSettings bakeFreightSettings() {
        return new FreightSettings(
                FREIGHT_NAMES_COOLDOWN_MINUTES.get() * 60_000L,
                FREIGHT_PACKAGES_TIMEOUT_MINUTES.get() * 60_000L,
                FREIGHT_ADDRESSES_QUARANTINE_MINUTES.get() * 60_000L,
                FREIGHT_ORDERS_CYCLE_TICKS.get(),
                FREIGHT_VILLAGES_OUTBOUND_QUEUE_LIMIT.get(),
                FREIGHT_VILLAGES_AUTO_REISSUE_LIMIT.get(),
                FREIGHT_PENALTY_MULTIPLIER.get(),
                FREIGHT_PENALTY_STRUCTURE_DRIVER_SHARE.get(),
                FREIGHT_ORDERS_MAX_LINES.get(),
                FREIGHT_PRICING_MAX_UNIT_PRICE.get(),
                FREIGHT_PRICING_MAX_ORDER_VALUE.get(),
                FREIGHT_PASSENGER_BASIC_MULTIPLIER.get(),
                FREIGHT_PASSENGER_QUALITY_MULTIPLIER.get(),
                FREIGHT_PASSENGER_TOP_MULTIPLIER.get(),
                FREIGHT_CATERING_TOP_MIN_EXPECTED_MEALS.get(),
                FREIGHT_CATERING_TOP_MIN_COVERAGE.get(),
                FREIGHT_CATERING_TOP_MIN_TOP_RATIO.get());
    }

    static {
        SPEC = B.build();
    }

    private VTConfig() {
    }

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC);
    }

    /** Baked values; replaced whenever the config is loaded or reloaded. */
    public static Snapshot get() {
        return Snapshot.CURRENT;
    }

    public static void bake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        Snapshot.CURRENT = new Snapshot();
    }

    public static final class Snapshot {
        static volatile Snapshot CURRENT = new Snapshot(true);

        public final VillageCheckMode checkMode;
        public final List<String> structureTags;
        public final List<String> structureIds;
        public final List<String> structureNameContains;
        public final int censusRadius;
        public final int structureMargin;
        public final int minBeds;
        public final int minWorkstations;
        public final boolean requireFullyLoadedCensus;
        public final boolean keepPreviousCountsWhenTruncated;
        public final double aviationPremium;
        public final double aviationOwnerShare;
        public final int aviationFreeDistance;
        public final boolean aviationRequireName;
        public final int aviationHourlyCap;
        public final boolean spawnSeatVillagers;
        public final int aircraftThreshold;
        public final double groundPremium;
        public final double aviationFatigueScale;
        public final double aviationSpeedBonus;
        public final java.util.List<String> aviationMainRule;
        public final int aviationInheritNameMinutes;
        public final int censusRetryTicks;
        public final int censusRetryMaxTicks;
        public final int staleTimeoutMinutes;
        public final boolean stopGeneratingWhenStale;
        public final boolean invalidWhenNoVillagers;
        public final int minStationSeparation;
        public final boolean oneStationPerVillage;

        public final int censusBaseTicks;
        public final int censusPerVillagerTicks;
        public final int censusMaxTicks;
        public final int censusJitterTicks;
        public final int passengerCapacity;
        public final int refreshButtonCooldownTicks;
        public final boolean lampRequiresActiveStation;

        public final double travelChance;
        public final int patienceDecayEveryUpdates;
        public final int maxPerUpdate;
        public final int updateMinTicks;
        public final int updateMaxTicks;
        public final int ultraRareOneIn;
        public final int ultraCap;
        public final int[] patienceWeights;
        public final double[] employedWeights;
        public final double[] unemployedWeights;

        public final int travelBelow;
        public final int tradeAbove;
        public final double relocateMaxUnemployedRatio;

        public final int baseTravel;
        public final int baseRelocate;
        public final int baseTrade;
        public final double patienceBase;
        public final double patiencePerPoint;
        public final int freeDistance;
        public final int distanceK;
        public final double capTravel;
        public final double capRelocate;
        public final double capTrade;
        public final int crossDimensionDistance;
        public final double accidentPenaltyFactor;
        public final int maxPayoutPerArrival;
        public final int hourlyCapPerStation;
        public final boolean routeFatigueEnabled;
        public final int routeFatigueHalfLifeSeconds;
        public final double routeFatigueK;
        public final double routeFatigueFloor;

        public final int maxVillageDistance;
        public final int maxStationDistance;
        public final boolean allowSharedLinks;

        public final long maxBalance;
        public final boolean withdrawModeDefault;
        public final int refillIntervalTicks;
        public final int maxMintPerRefill;
        public final int maxManualMintPerSlot;
        public final boolean ownerOnlyGui;

        public final boolean blockPlayerSeatWhenOccupied;
        public final boolean dropOnNonTrainDismantle;
        public final boolean logCensus;
        public final boolean logTransfers;
        public final boolean logEconomy;

        public final FreightSettings freight;

        public final boolean licenseRequirePlate;
        public final boolean licenseFallbackToLegacyNameplate;

        /** Baked v0.4 freight settings (same scale as the former code defaults when unmodified). */
        public FreightSettings freight() {
            return freight;
        }

        /** Defaults-only instance, used before the config file is loaded. */
        Snapshot(boolean defaults) {
            checkMode = VillageCheckMode.STRUCTURE_AND_POI;
            structureTags = List.of("minecraft:village");
            structureIds = List.of();
            structureNameContains = List.of("village");
            censusRadius = 64;
            structureMargin = 16;
            minBeds = 3;
            minWorkstations = 1;
            requireFullyLoadedCensus = false;
            keepPreviousCountsWhenTruncated = true;
            aviationPremium = 1.5;
            aviationOwnerShare = 0.6;
            aviationFreeDistance = 256;
            aviationRequireName = true;
            aviationHourlyCap = 200000;
            spawnSeatVillagers = false;
            aircraftThreshold = 30;
            groundPremium = 1.25;
            aviationFatigueScale = 0.4;
            aviationSpeedBonus = 0.6;
            aviationMainRule = java.util.List.of("KEEP_UUID", "HAS_NAME", "MORE_BLOCKS", "HAS_CONNECTOR", "ORIGIN_ORDER");
            aviationInheritNameMinutes = 5;
            censusRetryTicks = 200;
            censusRetryMaxTicks = 1200;
            staleTimeoutMinutes = 30;
            stopGeneratingWhenStale = false;
            invalidWhenNoVillagers = true;
            minStationSeparation = 48;
            oneStationPerVillage = true;

            censusBaseTicks = 1200;
            censusPerVillagerTicks = 60;
            censusMaxTicks = 4800;
            censusJitterTicks = 600;
            passengerCapacity = 64;
            refreshButtonCooldownTicks = 20;
            lampRequiresActiveStation = true;

            travelChance = 0.10;
            patienceDecayEveryUpdates = 1;
            maxPerUpdate = 8;
            updateMinTicks = 1200;
            updateMaxTicks = 3600;
            ultraRareOneIn = 64;
            ultraCap = 2;
            patienceWeights = new int[] {1, 4, 7, 9, 6, 3, 2, 1};
            employedWeights = new double[] {0.30, 0.10, 0.60};
            unemployedWeights = new double[] {0.30, 0.60, 0.10};

            travelBelow = 15;
            tradeAbove = 15;
            relocateMaxUnemployedRatio = 0.25;

            baseTravel = 20;
            baseRelocate = 10;
            baseTrade = 35;
            patienceBase = 0.60;
            patiencePerPoint = 0.15;
            freeDistance = 256;
            distanceK = 256;
            capTravel = 2.0;
            capRelocate = 1.0;
            capTrade = 1.5;
            crossDimensionDistance = 4096;
            accidentPenaltyFactor = 1.0;
            maxPayoutPerArrival = 50000;
            hourlyCapPerStation = 300000;
            routeFatigueEnabled = true;
            routeFatigueHalfLifeSeconds = 1800;
            routeFatigueK = 4.0;
            routeFatigueFloor = 0.2;

            maxVillageDistance = 64;
            maxStationDistance = 64;
            allowSharedLinks = true;

            maxBalance = 9_000_000_000_000_000L;
            withdrawModeDefault = false;
            refillIntervalTicks = 20;
            maxMintPerRefill = 1;
            maxManualMintPerSlot = 64;
            ownerOnlyGui = true;

            blockPlayerSeatWhenOccupied = true;
            dropOnNonTrainDismantle = true;
            logCensus = false;
            logTransfers = false;
            logEconomy = false;
            freight = FreightSettings.DEFAULTS;
            licenseRequirePlate = false;
            licenseFallbackToLegacyNameplate = true;
        }

        /** Reads the loaded spec. */
        Snapshot() {
            checkMode = CHECK_MODE.get();
            structureTags = List.copyOf(STRUCTURE_TAGS.get());
            structureIds = List.copyOf(STRUCTURE_IDS.get());
            structureNameContains = List.copyOf(STRUCTURE_NAME_CONTAINS.get());
            censusRadius = CENSUS_RADIUS.get();
            structureMargin = STRUCTURE_MARGIN.get();
            minBeds = MIN_BEDS.get();
            minWorkstations = MIN_WORKSTATIONS.get();
            requireFullyLoadedCensus = REQUIRE_FULLY_LOADED.get();
            keepPreviousCountsWhenTruncated = KEEP_PREVIOUS_COUNTS.get();
            aviationPremium = AVIATION_PREMIUM.get();
            aviationOwnerShare = AVIATION_OWNER_SHARE.get();
            aviationFreeDistance = AVIATION_FREE_DISTANCE.get();
            aviationRequireName = AVIATION_REQUIRE_NAME.get();
            aviationHourlyCap = AVIATION_HOURLY_CAP.get();
            spawnSeatVillagers = SPAWN_SEAT_VILLAGERS.get();
            aircraftThreshold = AIRCRAFT_THRESHOLD.get();
            groundPremium = GROUND_PREMIUM.get();
            aviationFatigueScale = AVIATION_FATIGUE_SCALE.get();
            aviationSpeedBonus = AVIATION_SPEED_BONUS.get();
            aviationMainRule = java.util.List.copyOf(AVIATION_MAIN_RULE.get());
            aviationInheritNameMinutes = AVIATION_INHERIT_NAME.get();
            censusRetryTicks = CENSUS_RETRY_TICKS.get();
            censusRetryMaxTicks = CENSUS_RETRY_MAX_TICKS.get();
            staleTimeoutMinutes = STALE_TIMEOUT_MINUTES.get();
            stopGeneratingWhenStale = STOP_GENERATING_WHEN_STALE.get();
            invalidWhenNoVillagers = INVALID_WHEN_NO_VILLAGERS.get();
            minStationSeparation = MIN_STATION_SEPARATION.get();
            oneStationPerVillage = ONE_STATION_PER_VILLAGE.get();

            censusBaseTicks = CENSUS_BASE_TICKS.get();
            censusPerVillagerTicks = CENSUS_PER_VILLAGER_TICKS.get();
            censusMaxTicks = CENSUS_MAX_TICKS.get();
            censusJitterTicks = CENSUS_JITTER_TICKS.get();
            passengerCapacity = PASSENGER_CAPACITY.get();
            refreshButtonCooldownTicks = REFRESH_COOLDOWN_TICKS.get();
            lampRequiresActiveStation = LAMP_REQUIRES_ACTIVE_STATION.get();

            travelChance = TRAVEL_CHANCE.get();
            patienceDecayEveryUpdates = PATIENCE_DECAY_EVERY.get();
            maxPerUpdate = MAX_PER_UPDATE.get();
            updateMinTicks = UPDATE_MIN_TICKS.get();
            updateMaxTicks = Math.max(UPDATE_MIN_TICKS.get(), UPDATE_MAX_TICKS.get());
            ultraRareOneIn = ULTRA_RARE_ONE_IN.get();
            ultraCap = ULTRA_CAP.get();
            patienceWeights = readIntWeights(PATIENCE_WEIGHTS.get(), 8);
            employedWeights = readDoubleWeights(EMPLOYED_WEIGHTS.get(), 3);
            unemployedWeights = readDoubleWeights(UNEMPLOYED_WEIGHTS.get(), 3);

            travelBelow = TRAVEL_BELOW.get();
            tradeAbove = TRADE_ABOVE.get();
            relocateMaxUnemployedRatio = RELOCATE_MAX_UNEMPLOYED.get();

            baseTravel = BASE_TRAVEL.get();
            baseRelocate = BASE_RELOCATE.get();
            baseTrade = BASE_TRADE.get();
            patienceBase = PATIENCE_BASE.get();
            patiencePerPoint = PATIENCE_PER_POINT.get();
            freeDistance = FREE_DISTANCE.get();
            distanceK = Math.max(1, DISTANCE_K.get());
            capTravel = CAP_TRAVEL.get();
            capRelocate = CAP_RELOCATE.get();
            capTrade = CAP_TRADE.get();
            crossDimensionDistance = CROSS_DIMENSION_DISTANCE.get();
            accidentPenaltyFactor = ACCIDENT_PENALTY.get();
            maxPayoutPerArrival = MAX_PAYOUT_PER_ARRIVAL.get();
            hourlyCapPerStation = HOURLY_CAP_PER_STATION.get();
            routeFatigueEnabled = ROUTE_FATIGUE_ENABLED.get();
            routeFatigueHalfLifeSeconds = ROUTE_FATIGUE_HALF_LIFE.get();
            routeFatigueK = Math.max(0.1, ROUTE_FATIGUE_K.get());
            routeFatigueFloor = ROUTE_FATIGUE_FLOOR.get();

            maxVillageDistance = MAX_VILLAGE_DISTANCE.get();
            maxStationDistance = MAX_STATION_DISTANCE.get();
            allowSharedLinks = ALLOW_SHARED_LINKS.get();

            maxBalance = MAX_BALANCE.get();
            withdrawModeDefault = WITHDRAW_MODE_DEFAULT.get();
            refillIntervalTicks = REFILL_INTERVAL_TICKS.get();
            maxMintPerRefill = MAX_MINT_PER_REFILL.get();
            maxManualMintPerSlot = MAX_MANUAL_MINT_PER_SLOT.get();
            ownerOnlyGui = OWNER_ONLY_GUI.get();

            blockPlayerSeatWhenOccupied = BLOCK_PLAYER_SEAT_WHEN_OCCUPIED.get();
            dropOnNonTrainDismantle = DROP_ON_NON_TRAIN_DISMANTLE.get();
            logCensus = LOG_CENSUS.get();
            logTransfers = LOG_TRANSFERS.get();
            logEconomy = LOG_ECONOMY.get();
            freight = bakeFreightSettings();
            licenseRequirePlate = LICENSE_REQUIRE_PLATE.get();
            licenseFallbackToLegacyNameplate = LICENSE_FALLBACK_TO_LEGACY_NAMEPLATE.get();
        }

        private static int[] readIntWeights(List<? extends Integer> list, int expected) {
            int[] out = new int[expected];
            for (int i = 0; i < expected; i++) {
                Integer v = i < list.size() ? list.get(i) : null;
                out[i] = v == null || v <= 0 ? 1 : v;
            }
            return out;
        }

        private static double[] readDoubleWeights(List<? extends Double> list, int expected) {
            double[] out = new double[expected];
            double sum = 0;
            for (int i = 0; i < expected; i++) {
                Double v = i < list.size() ? list.get(i) : null;
                out[i] = v == null || v < 0 ? 0 : v;
                sum += out[i];
            }
            if (sum <= 0) {
                out[0] = 1;
                return out;
            }
            for (int i = 0; i < expected; i++) {
                out[i] /= sum;
            }
            return out;
        }
    }
}
