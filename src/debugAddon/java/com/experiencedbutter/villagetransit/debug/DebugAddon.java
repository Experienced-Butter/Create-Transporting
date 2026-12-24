package com.experiencedbutter.villagetransit.debug;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.food.CateringBalance;
import com.experiencedbutter.villagetransit.food.FoodComplexity;
import com.experiencedbutter.villagetransit.food.FoodEffect;
import com.experiencedbutter.villagetransit.food.FoodProfile;
import com.experiencedbutter.villagetransit.food.FoodQuality;
import com.experiencedbutter.villagetransit.food.FoodRegistry;
import com.experiencedbutter.villagetransit.food.Packaging;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Debug-only addon for Create: Village Transit. Never ship this mod.
 *
 * <p>Test helpers:</p>
 * <ul>
 *   <li>{@code /cvdebug pack} - package one of the item in the main hand;</li>
 *   <li>{@code /cvdebug packitem <item_id>} - create a packaged copy of any item directly in the inventory;</li>
 *   <li>{@code /cvdebug unseal} - unseal the packaged item in the main hand;</li>
 *   <li>{@code /cvdebug config list [filter]} / {@code get <key>} / {@code set <key> <value>} / {@code reset <key>}
 *       - inspect and change any Create: Village Transit server config value at runtime (saved and re-baked
 *       immediately);</li>
 *   <li>On server start the addon also relaxes village station placement for testing:
 *       {@code village.minStationSeparation = 0} (place at any distance) and
 *       {@code village.oneStationPerVillage = false} (multiple stations in one village). Both can still be
 *       changed back with {@code /cvdebug config set}.</li>
 * </ul>
 */
@Mod(DebugAddon.MOD_ID)
public class DebugAddon {

    public static final String MOD_ID = "create_village_transit_debug";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** All VTConfig ConfigValue fields, keyed by their dotted config path. */
    private static final Map<String, ModConfigSpec.ConfigValue<?>> CONFIG_VALUES = buildConfigValues();
    private static boolean placementRelaxationApplied;

    public DebugAddon(IEventBus modBus) {
        LOGGER.warn("[DEBUG ADDON] Create: Village Transit debug addon active - /cvdebug commands: pack, packitem, unseal, config");
        NeoForge.EVENT_BUS.addListener(DebugAddon::registerCommands);
        NeoForge.EVENT_BUS.addListener(DebugAddon::onServerStarting);
        NeoForge.EVENT_BUS.addListener(DebugAddon::onServerStarted);
    }

    private static Map<String, ModConfigSpec.ConfigValue<?>> buildConfigValues() {
        Map<String, ModConfigSpec.ConfigValue<?>> values = new TreeMap<>();
        for (Field field : VTConfig.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(null);
                if (value instanceof ModConfigSpec.ConfigValue<?> configValue) {
                    values.put(String.join(".", configValue.getPath()), configValue);
                }
            } catch (Throwable ignored) {
            }
        }
        return values;
    }

    // ------------------------------------------------------------------ server config helpers for testing

    private static void onServerStarting(ServerStartingEvent event) {
        applyPlacementRelaxation("ServerStartingEvent");
    }

    private static void onServerStarted(ServerStartedEvent event) {
        applyPlacementRelaxation("ServerStartedEvent");
    }

    private static synchronized void applyPlacementRelaxation(String phase) {
        if (placementRelaxationApplied) {
            return;
        }
        if (!VTConfig.SPEC.isLoaded()) {
            LOGGER.warn("[DEBUG ADDON] {}: server config is not loaded yet; placement relaxations deferred", phase);
            return;
        }
        boolean a = setConfigSilently("village.minStationSeparation", "0");
        boolean b = setConfigSilently("village.oneStationPerVillage", "false");
        placementRelaxationApplied = a && b;
        if (placementRelaxationApplied) {
            LOGGER.warn("[DEBUG ADDON] Test placement relaxations applied ({}): village.minStationSeparation=0, village.oneStationPerVillage=false",
                    phase);
        } else {
            LOGGER.warn("[DEBUG ADDON] Failed to apply placement relaxations ({}); use /cvdebug config set manually", phase);
        }
    }

    private static boolean setConfigSilently(String key, String rawValue) {
        ModConfigSpec.ConfigValue<?> configValue = CONFIG_VALUES.get(key);
        if (configValue == null) {
            return false;
        }
        try {
            Object parsed = parseConfigValue(configValue, rawValue);
            if (!configValue.getSpec().test(parsed)) {
                return false;
            }
            setRaw(configValue, parsed);
            configValue.save();
            VTConfig.bake();
            return true;
        } catch (Throwable error) {
            LOGGER.warn("[DEBUG ADDON] Could not set {}={}: {}", key, rawValue, error.toString());
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static void setRaw(ModConfigSpec.ConfigValue<?> configValue, Object value) {
        ((ModConfigSpec.ConfigValue<Object>) configValue).set(value);
    }

    private static Object parseConfigValue(ModConfigSpec.ConfigValue<?> configValue, String raw) {
        Class<?> type = configValue.getSpec().getClazz();
        Object current = configValue.get();
        String trimmed = raw.trim();
        if (configValue instanceof ModConfigSpec.BooleanValue || current instanceof Boolean
                || type == boolean.class || type == Boolean.class) {
            if (!trimmed.equalsIgnoreCase("true") && !trimmed.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException("expected true or false");
            }
            return Boolean.parseBoolean(trimmed);
        }
        if (configValue instanceof ModConfigSpec.IntValue || current instanceof Integer
                || type == int.class || type == Integer.class) {
            return Integer.parseInt(trimmed);
        }
        if (configValue instanceof ModConfigSpec.LongValue || current instanceof Long
                || type == long.class || type == Long.class) {
            return Long.parseLong(trimmed);
        }
        if (configValue instanceof ModConfigSpec.DoubleValue || current instanceof Double
                || type == double.class || type == Double.class) {
            return Double.parseDouble(trimmed);
        }
        if (current instanceof Enum<?> enumValue) {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object parsed = Enum.valueOf((Class<? extends Enum>) enumValue.getDeclaringClass(),
                    trimmed.toUpperCase(Locale.ROOT));
            return parsed;
        }
        if (current instanceof List<?> || configValue.getDefault() instanceof List<?>
                || List.class.isAssignableFrom(type)) {
            Object sample = current instanceof List<?> list && !list.isEmpty() ? current : configValue.getDefault();
            Object sampleElement = sample instanceof List<?> list && !list.isEmpty() ? list.get(0) : null;
            if (trimmed.isEmpty()) {
                return new ArrayList<>();
            }
            List<Object> parsed = new ArrayList<>();
            for (String part : trimmed.split(",")) {
                String element = part.trim();
                if (sampleElement instanceof Integer) {
                    parsed.add(Integer.parseInt(element));
                } else if (sampleElement instanceof Long) {
                    parsed.add(Long.parseLong(element));
                } else if (sampleElement instanceof Double) {
                    parsed.add(Double.parseDouble(element));
                } else {
                    parsed.add(element);
                }
            }
            return parsed;
        }
        return raw;
    }
    private static String formatValue(Object value) {
        if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object element : list) {
                parts.add(String.valueOf(element));
            }
            return String.join(", ", parts);
        }
        return String.valueOf(value);
    }

    // ------------------------------------------------------------------ commands

    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cvdebug")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("pack").executes(DebugAddon::packHeld))
                .then(Commands.literal("packitem")
                        .then(Commands.argument("item", ResourceLocationArgument.id())
                                .executes(DebugAddon::packItem)))
                .then(Commands.literal("unseal").executes(DebugAddon::unsealHeld))
                .then(Commands.literal("village")
                        .then(Commands.literal("info")
                                .executes(context -> villageInfo(context.getSource(), ""))
                                .then(Commands.argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> villageInfo(context.getSource(),
                                                StringArgumentType.getString(context, "filter")))))
                        .then(Commands.literal("pack")
                                .then(Commands.argument("orderId", StringArgumentType.word())
                                        .executes(DebugAddon::villagePack)))
                        .then(Commands.literal("deliver")
                                .then(Commands.argument("orderId", StringArgumentType.word())
                                        .executes(DebugAddon::villageDeliver))))
                .then(Commands.literal("fooddump")
                        .executes(context -> dumpFoods(context.getSource(), ""))
                        .then(Commands.argument("filter", StringArgumentType.greedyString())
                                .executes(context -> dumpFoods(context.getSource(),
                                        StringArgumentType.getString(context, "filter")))))
                .then(Commands.literal("config")
                        .then(Commands.literal("list")
                                .executes(context -> listConfig(context.getSource(), ""))
                                .then(Commands.argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> listConfig(context.getSource(),
                                                StringArgumentType.getString(context, "filter")))))
                        .then(Commands.literal("get")
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .executes(DebugAddon::getConfig)))
                        .then(Commands.literal("set")
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                .executes(DebugAddon::setConfig))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .executes(DebugAddon::resetConfig)))));
    }

    private static int listConfig(CommandSourceStack source, String filter) {
        if (!VTConfig.SPEC.isLoaded()) {
            source.sendFailure(Component.literal("[cvdebug] Server config is not loaded."));
            return 0;
        }
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        List<String> lines = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, ModConfigSpec.ConfigValue<?>> entry : CONFIG_VALUES.entrySet()) {
            if (!needle.isEmpty() && !entry.getKey().toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            total++;
            if (lines.size() < 60) {
                lines.add(entry.getKey() + " = " + formatValue(entry.getValue().get()));
            }
        }
        if (total == 0) {
            source.sendFailure(Component.literal("[cvdebug] No config key matches '" + filter + "'."));
            return 0;
        }
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal("[cvdebug] " + line), false);
        }
        if (total > lines.size()) {
            int remaining = total - lines.size();
            source.sendSuccess(() -> Component.literal("[cvdebug] ... " + remaining
                    + " more keys; add a filter, e.g. /cvdebug config list passenger."), false);
        }
        return total;
    }

    private static int getConfig(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!VTConfig.SPEC.isLoaded()) {
            source.sendFailure(Component.literal("[cvdebug] Server config is not loaded."));
            return 0;
        }
        String key = StringArgumentType.getString(context, "key");
        ModConfigSpec.ConfigValue<?> configValue = CONFIG_VALUES.get(key);
        if (configValue == null) {
            source.sendFailure(Component.literal("[cvdebug] Unknown config key: " + key));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[cvdebug] " + key + " = " + formatValue(configValue.get())
                + " (default " + formatValue(configValue.getDefault()) + ")"), false);
        return 1;
    }

    private static int setConfig(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!VTConfig.SPEC.isLoaded()) {
            source.sendFailure(Component.literal("[cvdebug] Server config is not loaded."));
            return 0;
        }
        String key = StringArgumentType.getString(context, "key");
        String rawValue = StringArgumentType.getString(context, "value");
        ModConfigSpec.ConfigValue<?> configValue = CONFIG_VALUES.get(key);
        if (configValue == null) {
            source.sendFailure(Component.literal("[cvdebug] Unknown config key: " + key));
            return 0;
        }
        try {
            Object oldValue = configValue.get();
            Object parsed = parseConfigValue(configValue, rawValue);
            if (!configValue.getSpec().test(parsed)) {
                source.sendFailure(Component.literal("[cvdebug] Invalid value for " + key + ": '" + rawValue
                        + "' (out of range or wrong type; fieldType=" + configValue.getSpec().getClazz().getName()
                        + ", parsed=" + (parsed == null ? "null" : parsed + ":" + parsed.getClass().getSimpleName())
                        + "). Current: " + formatValue(oldValue)));
                return 0;
            }
            setRaw(configValue, parsed);
            configValue.save();
            VTConfig.bake();
            source.sendSuccess(() -> Component.literal("[cvdebug] " + key + ": " + formatValue(oldValue)
                    + " -> " + formatValue(configValue.get()) + " (saved and applied)"), false);
            return 1;
        } catch (Throwable error) {
            source.sendFailure(Component.literal("[cvdebug] Invalid value for " + key + ": '" + rawValue
                    + "' (" + error.getMessage() + ")"));
            return 0;
        }
    }

    private static int resetConfig(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!VTConfig.SPEC.isLoaded()) {
            source.sendFailure(Component.literal("[cvdebug] Server config is not loaded."));
            return 0;
        }
        String key = StringArgumentType.getString(context, "key");
        ModConfigSpec.ConfigValue<?> configValue = CONFIG_VALUES.get(key);
        if (configValue == null) {
            source.sendFailure(Component.literal("[cvdebug] Unknown config key: " + key));
            return 0;
        }
        try {
            Object oldValue = configValue.get();
            Object defaultValue = configValue.getDefault();
            setRaw(configValue, defaultValue);
            configValue.save();
            VTConfig.bake();
            source.sendSuccess(() -> Component.literal("[cvdebug] " + key + ": " + formatValue(oldValue)
                    + " -> " + formatValue(configValue.get()) + " (reset to default)"), false);
            return 1;
        } catch (Throwable error) {
            source.sendFailure(Component.literal("[cvdebug] Could not reset " + key + ": " + error.getMessage()));
            return 0;
        }
    }

    // ------------------------------------------------------------------ village freight debug helpers

    private static int villageInfo(CommandSourceStack source, String filter) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var transit = com.experiencedbutter.villagetransit.data.VillageTransitData.get(source.getServer());
        String needle = filter == null ? "" : filter.trim();
        int shown = 0;
        for (var binding : wd.state().addresses().snapshot()) {
            if (binding.state() != com.experiencedbutter.villagetransit.freight.AddressRegistry.State.ACTIVE
                    || binding.mode() != com.experiencedbutter.villagetransit.freight.AddressRegistry.Mode.VILLAGE
                    || !binding.owner().isVillage()) continue;
            String villageId = binding.owner().id();
            if (!needle.isEmpty() && !villageId.contains(needle) && !binding.fullAddress().contains(needle)) continue;
            int pop = 0;
            for (var entry : transit.entries()) {
                if ((entry.getKey().dimension().location() + "@" + entry.getKey().pos().toShortString())
                        .equals(villageId)) {
                    pop = entry.getValue().villagers;
                    break;
                }
            }
            int active = wd.activeOrderCountForVillage(villageId);
            int pending = wd.pendingPackageCountForVillage(villageId);
            String line = "[cvdebug] village=" + villageId + " pop=" + pop + " activeOrders=" + active
                    + "/32 pendingPackages=" + pending + " market=" + binding.market()
                    + " box=" + binding.fullAddress() + " coords=" + binding.stationId();
            source.sendSuccess(() -> Component.literal(line), false);
            int count = 0;
            for (var order : wd.state().orders().values()) {
                boolean involved = (order.buyer().isVillage() && order.buyer().id().equals(villageId))
                        || order.seller().filter(s -> s.isVillage() && s.id().equals(villageId)).isPresent();
                if (!involved) continue;
                if (count++ >= 8) {
                    source.sendSuccess(() -> Component.literal("[cvdebug]   ... more orders omitted"), false);
                    break;
                }
                String s = "[cvdebug]   order=" + order.id() + " status=" + order.status()
                        + " buyer=" + order.buyer().kind() + ":" + order.buyer().id()
                        + " seller=" + order.seller().map(x -> x.kind() + ":" + x.id()).orElse("-")
                        + " lines=" + order.lines() + " addr=" + order.deliveryAddresses();
                source.sendSuccess(() -> Component.literal(s), false);
            }
            shown++;
        }
        if (shown == 0) {
            source.sendFailure(Component.literal("[cvdebug] No active village receiving-box binding matches '"
                    + needle + "'. Use /cvdebug village info without arguments to list all."));
            return 0;
        }
        return shown;
    }

    private static int villagePack(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String orderId = StringArgumentType.getString(context, "orderId");
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var order = wd.state().order(orderId).orElse(null);
        if (order == null) {
            source.sendFailure(Component.literal("[cvdebug] Unknown order: " + orderId));
            return 0;
        }
        java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
        for (var line : order.lines()) {
            if (line.remaining() > 0) contents.merge(line.itemId(), line.remaining(), Integer::sum);
        }
        if (contents.isEmpty()) {
            source.sendFailure(Component.literal("[cvdebug] Order has no remaining goods: " + orderId));
            return 0;
        }
        if (order.deliveryAddresses().isEmpty()) {
            source.sendFailure(Component.literal("[cvdebug] Order has no delivery address: " + orderId));
            return 0;
        }
        var existing = wd.state().packages().values().stream()
                .filter(p -> p.orderId().equals(orderId)
                        && p.state() == com.experiencedbutter.villagetransit.freight.FreightPackage.State.IN_BOX)
                .findFirst().orElse(null);
        if (existing != null) {
            var result = wd.settlePackage(existing);
            String msg = "[cvdebug] Delivered existing package " + existing.packageId() + " for " + orderId
                    + " settled=" + result.settled() + " completed=" + result.completed()
                    + " reason=" + result.reason() + " orderStatus=" + order.status();
            source.sendSuccess(() -> Component.literal(msg), false);
            return result.settled() ? 1 : 0;
        }
        String target = order.deliveryAddresses().iterator().next();
        String packageId = "dbg-" + System.nanoTime();
        var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                packageId, orderId, target, false, contents, System.currentTimeMillis());
        if (wd.state().putPackage(pkg)) wd.markDirty();
        var stack = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.create(
                packageId, orderId, target, false, contents);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        source.sendSuccess(() -> Component.literal("[cvdebug] Packed " + contents + " -> package " + packageId
                + " for " + orderId + " target=" + target + " (in inventory)"), false);
        return 1;
    }

    private static int villageDeliver(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String orderId = StringArgumentType.getString(context, "orderId");
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var order = wd.state().order(orderId).orElse(null);
        if (order == null) {
            source.sendFailure(Component.literal("[cvdebug] Unknown order: " + orderId));
            return 0;
        }
        java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
        for (var line : order.lines()) {
            if (line.remaining() > 0) contents.merge(line.itemId(), line.remaining(), Integer::sum);
        }
        if (contents.isEmpty()) {
            source.sendFailure(Component.literal("[cvdebug] Order has no remaining goods: " + orderId));
            return 0;
        }
        if (order.deliveryAddresses().isEmpty()) {
            source.sendFailure(Component.literal("[cvdebug] Order has no delivery address: " + orderId));
            return 0;
        }
        String target = order.deliveryAddresses().iterator().next();
        String packageId = "dbg-" + System.nanoTime();
        long now = System.currentTimeMillis();
        var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                packageId, orderId, target, false, contents, now);
        pkg.takeFromOrigin(com.experiencedbutter.villagetransit.freight.CarrierRef
                .manualPlayer(player.getGameProfile().getName()), now, wd.settings());
        if (wd.state().putPackage(pkg)) wd.markDirty();
        var result = wd.settlePackage(packageId, orderId, contents, false, target);
        String msg = "[cvdebug] Delivered " + orderId + " package=" + packageId + " result settled="
                + result.settled() + " completed=" + result.completed() + " reason=" + result.reason()
                + " orderStatus=" + order.status();
        source.sendSuccess(() -> Component.literal(msg), false);
        return result.settled() ? 1 : 0;
    }

    // ------------------------------------------------------------------ integration food dump

    private static final java.util.Set<String> FOOD_DUMP_NAMESPACES = java.util.Set.of(
            "farmersdelight", "kaleidoscope_cookery", "kaleidoscope_tavern", "vinery",
            "createfood", "create_central_kitchen");

    private static int dumpFoods(CommandSourceStack source, String filter) {
        MinecraftServer server = source.getServer();
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        Path logDir;
        try {
            logDir = server.getServerDirectory().resolve("logs");
        } catch (Throwable ignored) {
            logDir = Path.of("logs");
        }
        Path out = logDir.resolve("cvdebug-food-dump.tsv");
        StringBuilder sb = new StringBuilder();
        sb.append("namespace\titem_id\tsupported\thas_food_component\tnutrition\tsaturation\tcan_always_eat\tdrink")
                .append("\teffects_count\teffects\tcontainer\tadapter\tsource_item\talcohol\tquality_tier")
                .append("\tcomplexity\tfill\tfill_value\teffect_value\tcomplexity_mult\tquality_mult\traw_total\tfinal_value\tnotes\n");
        int total = 0;
        int supportedCount = 0;
        Map<String, int[]> perNamespace = new TreeMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            String namespace = id.getNamespace();
            boolean matches = needle.isEmpty() || namespace.equalsIgnoreCase(needle)
                    || id.toString().toLowerCase(Locale.ROOT).contains(needle);
            if (!matches) {
                continue;
            }
            ItemStack stack = new ItemStack(item);
            boolean hasFoodComponent = stack.get(DataComponents.FOOD) != null;
            FoodProfile profile = FoodRegistry.profile(stack);
            boolean supported = profile != null;
            boolean integrationNamespace = FOOD_DUMP_NAMESPACES.contains(namespace);
            if (!supported && !hasFoodComponent && !integrationNamespace && !namespace.equals("minecraft")) {
                continue;
            }
            if (namespace.equals("minecraft") && !supported && !hasFoodComponent) {
                continue;
            }
            int nutrition = profile != null ? profile.nutrition()
                    : (hasFoodComponent ? stack.get(DataComponents.FOOD).nutrition() : 0);
            float saturation = profile != null ? profile.saturation()
                    : (hasFoodComponent ? stack.get(DataComponents.FOOD).saturation() : 0.0F);
            boolean canAlwaysEat = profile != null ? profile.canAlwaysEat()
                    : (hasFoodComponent && stack.get(DataComponents.FOOD).canAlwaysEat());
            boolean drink = profile != null && profile.drink();
            java.util.List<FoodEffect> effects = profile != null
                    ? profile.effects() : rawEffects(stack);
            boolean alcohol = FoodQuality.isAlcohol(stack);
            int qualityTier = FoodQuality.qualityTier(stack);
            double complexity = 0.0;
            if (supported) {
                try {
                    complexity = FoodComplexity.complexityOf(stack, server);
                } catch (Throwable ignored) {
                }
            }
            double fill = 0.0, fillValue = 0.0, effectValue = 0.0;
            double complexityMult = 1.0, qualityMult = 1.0, rawTotal = 0.0;
            int finalValue = 0;
            if (supported) {
                try {
                    CateringBalance.MealInput input = new CateringBalance.MealInput(
                            profile.nutrition(), profile.saturation(), profile.effects(), complexity,
                            alcohol ? qualityTier : 1, alcohol);
                    CateringBalance.Breakdown breakdown = CateringBalance.evaluate(input,
                            VTConfig.cateringSettings(), VTConfig.cateringEffectOverrides());
                    fill = breakdown.fill();
                    fillValue = breakdown.fillValue();
                    effectValue = breakdown.effectValue();
                    complexityMult = breakdown.complexityMultiplier();
                    qualityMult = breakdown.qualityMultiplier();
                    rawTotal = breakdown.rawTotal();
                    finalValue = breakdown.finalValue();
                } catch (Throwable ignored) {
                }
            }
            StringBuilder effectsText = new StringBuilder();
            for (FoodEffect effect : effects) {
                if (effectsText.length() > 0) {
                    effectsText.append(';');
                }
                effectsText.append(effect.effectId()).append(':').append(effect.durationTicks())
                        .append(':').append(effect.amplifier()).append(':').append(effect.chance());
            }
            java.util.List<String> notes = new ArrayList<>();
            if (!hasFoodComponent && !supported) {
                notes.add("no FOOD component");
            } else if (!supported) {
                notes.add("FOOD component but unsupported");
            }
            if (profile != null && profile.hasCodeDrivenEffects()) {
                notes.add("code-driven effects=" + profile.effectAdapter());
            }
            if (profile != null && profile.sourceItemId() != null) {
                notes.add("serving of " + profile.sourceItemId());
            }
            if (!alcohol && qualityTier > 1) {
                notes.add("quality tier from component");
            }
            sb.append(namespace).append('\t')
                    .append(id).append('\t')
                    .append(supported).append('\t')
                    .append(hasFoodComponent).append('\t')
                    .append(nutrition).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", saturation)).append('\t')
                    .append(canAlwaysEat).append('\t')
                    .append(drink).append('\t')
                    .append(effects.size()).append('\t')
                    .append(clean(effectsText.toString())).append('\t')
                    .append(profile == null || profile.containerItemId() == null ? "" : profile.containerItemId()).append('\t')
                    .append(profile == null || profile.effectAdapter() == null ? "" : profile.effectAdapter()).append('\t')
                    .append(profile == null || profile.sourceItemId() == null ? "" : profile.sourceItemId()).append('\t')
                    .append(alcohol).append('\t')
                    .append(qualityTier).append('\t')
                    .append(String.format(Locale.ROOT, "%.3f", complexity)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", fill)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", fillValue)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", effectValue)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", complexityMult)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", qualityMult)).append('\t')
                    .append(String.format(Locale.ROOT, "%.2f", rawTotal)).append('\t')
                    .append(finalValue).append('\t')
                    .append(clean(String.join("; ", notes))).append('\n');
            total++;
            if (supported) {
                supportedCount++;
            }
            int[] counts = perNamespace.computeIfAbsent(namespace, k -> new int[2]);
            counts[0]++;
            if (supported) {
                counts[1]++;
            }
        }
        try {
            Files.createDirectories(logDir);
            Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        } catch (Throwable error) {
            source.sendFailure(Component.literal("[cvdebug] Could not write food dump: " + error));
            return 0;
        }
        StringBuilder summary = new StringBuilder("[cvdebug] Food dump: ").append(total)
                .append(" items, ").append(supportedCount).append(" supported -> ").append(out.toAbsolutePath());
        for (Map.Entry<String, int[]> entry : perNamespace.entrySet()) {
            summary.append(" | ").append(entry.getKey()).append('=')
                    .append(entry.getValue()[1]).append('/').append(entry.getValue()[0]);
        }
        String text = summary.toString();
        source.sendSuccess(() -> Component.literal(text), false);
        LOGGER.info(text);
        return total;
    }

    private static java.util.List<FoodEffect> rawEffects(ItemStack stack) {
        java.util.List<FoodEffect> result = new ArrayList<>();
        try {
            var food = stack.get(DataComponents.FOOD);
            if (food == null) {
                return result;
            }
            for (var possible : food.effects()) {
                var instance = possible.effect();
                result.add(new FoodEffect(
                        net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value()).toString(),
                        instance.getDuration(), instance.getAmplifier(), possible.probability()));
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }
    // ------------------------------------------------------------------ packaged food commands

    private static int packHeld(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendFailure(Component.literal("[cvdebug] Hold an item to package first."));
            return 0;
        }
        ItemStack packed = Packaging.pack(held.copyWithCount(1));
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        player.getInventory().placeItemBackInInventory(packed);
        source.sendSuccess(() -> Component.literal("[cvdebug] Gave packaged item to inventory: "
                + BuiltInRegistries.ITEM.getKey(packed.getItem())), false);
        return 1;
    }

    private static int packItem(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(id)) {
            source.sendFailure(Component.literal("[cvdebug] Unknown item id: " + id));
            return 0;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null || item == Items.AIR) {
            source.sendFailure(Component.literal("[cvdebug] Unknown item id: " + id));
            return 0;
        }
        ItemStack packed = Packaging.pack(new ItemStack(item));
        player.getInventory().placeItemBackInInventory(packed);
        source.sendSuccess(() -> Component.literal("[cvdebug] Gave packaged item to inventory: "
                + BuiltInRegistries.ITEM.getKey(packed.getItem())), false);
        return 1;
    }

    private static int unsealHeld(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (!Packaging.isPackaged(held)) {
            source.sendFailure(Component.literal("[cvdebug] The item in your main hand is not packaged."));
            return 0;
        }
        ItemStack unsealed = Packaging.unseal(held.copyWithCount(1));
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        player.getInventory().placeItemBackInInventory(unsealed);
        source.sendSuccess(() -> Component.literal("[cvdebug] Unsealed item: "
                + BuiltInRegistries.ITEM.getKey(unsealed.getItem())), false);
        return 1;
    }
}
