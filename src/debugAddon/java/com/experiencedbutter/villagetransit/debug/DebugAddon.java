package com.experiencedbutter.villagetransit.debug;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.food.Packaging;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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