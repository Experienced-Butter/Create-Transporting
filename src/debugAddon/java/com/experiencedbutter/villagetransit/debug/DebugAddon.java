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
                                .then(Commands.argument("orderId", StringArgumentType.string())
                                        .executes(DebugAddon::villagePack)))
                        .then(Commands.literal("deliver")
                                .then(Commands.argument("orderId", StringArgumentType.string())
                                        .executes(DebugAddon::villageDeliver))))
                .then(Commands.literal("order")
                        .then(Commands.literal("list")
                                .executes(context -> orderList(context.getSource(), ""))
                                .then(Commands.argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> orderList(context.getSource(),
                                                StringArgumentType.getString(context, "filter")))))
                        .then(Commands.literal("show")
                                .then(Commands.argument("orderRef", StringArgumentType.string())
                                        .executes(DebugAddon::orderShow)))
                        .then(Commands.literal("modify")
                                .then(Commands.literal("lines")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("item", ResourceLocationArgument.id())
                                                        .then(Commands.argument("required", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                                                .executes(context -> orderModifyLines(context, -1))
                                                                .then(Commands.argument("delivered", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                                                        .executes(context -> orderModifyLines(context,
                                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "delivered"))))))))
                                .then(Commands.literal("address")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("address", StringArgumentType.word())
                                                        .executes(DebugAddon::orderModifyAddress))))
                                .then(Commands.literal("money")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("goods", com.mojang.brigadier.arguments.LongArgumentType.longArg(0))
                                                        .then(Commands.argument("freight", com.mojang.brigadier.arguments.LongArgumentType.longArg(0))
                                                                .executes(DebugAddon::orderModifyMoney)))))
                                .then(Commands.literal("status")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("status", StringArgumentType.word())
                                                        .executes(DebugAddon::orderModifyStatus))))
                                .then(Commands.literal("seller")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("kind", StringArgumentType.word())
                                                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                                                .executes(DebugAddon::orderModifySeller)))))
                                .then(Commands.literal("buyer")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("kind", StringArgumentType.word())
                                                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                                                .executes(DebugAddon::orderModifyBuyer))))))
                        .then(Commands.literal("force")
                                .then(Commands.literal("accept")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("orgId", StringArgumentType.word())
                                                        .executes(DebugAddon::orderForceAccept))))
                                .then(Commands.literal("deliver")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .executes(context -> orderForceDeliver(context, "settle"))
                                                .then(Commands.argument("mode", StringArgumentType.word())
                                                        .executes(context -> orderForceDeliver(context,
                                                                StringArgumentType.getString(context, "mode"))))))
                                .then(Commands.literal("cancel")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .executes(context -> orderForceCancel(context, "settle"))
                                                .then(Commands.argument("mode", StringArgumentType.word())
                                                        .executes(context -> orderForceCancel(context,
                                                                StringArgumentType.getString(context, "mode"))))))
                                .then(Commands.literal("expire")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .executes(DebugAddon::orderForceExpire)))
                                .then(Commands.literal("reset")
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .executes(DebugAddon::orderForceReset))))
                        .then(Commands.literal("dispatch")
                                .then(Commands.argument("orderRef", StringArgumentType.string())
                                        .executes(DebugAddon::orderDispatch))))
                .then(Commands.literal("market")
                        .then(Commands.literal("probe")
                                .executes(context -> marketProbe(context, 16))
                                .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 64))
                                        .executes(context -> marketProbe(context,
                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "radius"))))))
                .then(Commands.literal("package")
                        .then(Commands.literal("list")
                                .executes(context -> packageList(context.getSource(), ""))
                                .then(Commands.argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> packageList(context.getSource(),
                                                StringArgumentType.getString(context, "filter")))))
                        .then(Commands.literal("modify")
                                .then(Commands.argument("packageRef", StringArgumentType.string())
                                        .then(Commands.argument("state", StringArgumentType.word())
                                                .executes(context -> packageModify(context, -1))
                                                .then(Commands.argument("expires", com.mojang.brigadier.arguments.LongArgumentType.longArg(0))
                                                        .executes(context -> packageModify(context,
                                                                com.mojang.brigadier.arguments.LongArgumentType.getLong(context, "expires"))))))))
                .then(Commands.literal("mailbox")
                        .then(Commands.literal("list").executes(context -> mailboxList(context.getSource())))
                        .then(Commands.literal("show")
                                .then(Commands.argument("address", StringArgumentType.string())
                                        .executes(DebugAddon::mailboxShow)))
                        .then(Commands.literal("clear")
                                .then(Commands.argument("address", StringArgumentType.string())
                                        .executes(DebugAddon::mailboxClear)))
                        .then(Commands.literal("inject")
                                .then(Commands.argument("address", StringArgumentType.string())
                                        .then(Commands.argument("orderRef", StringArgumentType.string())
                                                .then(Commands.argument("kind", StringArgumentType.word())
                                                        .executes(context -> mailboxInject(context, null))
                                                        .then(Commands.argument("target", StringArgumentType.word())
                                                                .executes(context -> mailboxInject(context,
                                                                        StringArgumentType.getString(context, "target")))))))))
                .then(Commands.literal("pending")
                        .then(Commands.literal("list").executes(context -> pendingList(context.getSource())))
                        .then(Commands.literal("flush")
                                .then(Commands.argument("address", StringArgumentType.string())
                                        .executes(DebugAddon::pendingFlush))))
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

    // ------------------------------------------------------------------ order / mailbox / package debug tools

    private static void ok(CommandSourceStack source, String msg) {
        LOGGER.info("[cvdebug] {}", msg);
        source.sendSuccess(() -> Component.literal("[cvdebug] " + msg), false);
    }

    private static void fail(CommandSourceStack source, String msg) {
        LOGGER.info("[cvdebug] FAIL {}", msg);
        source.sendFailure(Component.literal("[cvdebug] " + msg));
    }

    private static String cleanRef(String raw) {
        String r = raw == null ? "" : raw.trim();
        if (r.length() >= 2 && r.startsWith("\"") && r.endsWith("\"")) r = r.substring(1, r.length() - 1);
        return r;
    }

    private static com.experiencedbutter.villagetransit.freight.FreightOrder resolveOrder(
            com.experiencedbutter.villagetransit.freight.service.FreightWorldData wd, String raw) {
        String ref = cleanRef(raw);
        var exact = wd.state().order(ref);
        if (exact.isPresent()) return exact.get();
        if (ref.isEmpty()) return null;
        var matches = wd.state().orders().values().stream()
                .filter(o -> o.id().contains(ref)).toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static com.experiencedbutter.villagetransit.freight.FreightPackage resolvePackage(
            com.experiencedbutter.villagetransit.freight.service.FreightWorldData wd, String raw) {
        String ref = cleanRef(raw);
        var exact = wd.state().packageById(ref);
        if (exact.isPresent()) return exact.get();
        if (ref.isEmpty()) return null;
        var matches = wd.state().packages().values().stream()
                .filter(p -> p.packageId().contains(ref)).toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static int orderList(CommandSourceStack source, String filter) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (var order : wd.state().orders().values()) {
            boolean v2v = com.experiencedbutter.villagetransit.freight.state.FreightState.isVillageToVillage(order);
            String hay = (order.id() + " " + order.status() + " " + order.buyer().kind() + " "
                    + order.buyer().id() + " " + order.seller().map(s -> s.kind() + " " + s.id()).orElse("")
                    + " " + order.deliveryAddresses() + " " + order.lines()).toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !isOrderFilter(order, hay, needle)) continue;
            String line = "[cvdebug] order=" + order.id() + " status=" + order.status()
                    + (v2v ? " v2v=yes" : " v2v=no")
                    + " buyer=" + order.buyer().kind() + ":" + order.buyer().id()
                    + " seller=" + order.seller().map(s -> s.kind() + ":" + s.id()).orElse("-")
                    + " goods=" + order.goodsTotal() + " freight=" + order.freightFee()
                    + " addr=" + order.deliveryAddresses() + " lines=" + order.lines();
            source.sendSuccess(() -> Component.literal(line), false);
            shown++;
            if (shown >= 60) {
                source.sendSuccess(() -> Component.literal("[cvdebug] ... more orders omitted; use a filter"), false);
                break;
            }
        }
        if (shown == 0) {
            fail(source, "No orders match '" + needle + "'.");
            return 0;
        }
        return shown;
    }

    private static boolean isOrderFilter(com.experiencedbutter.villagetransit.freight.FreightOrder order,
                                         String hay, String needle) {
        if (needle.equals("all")) return true;
        if (needle.equals("v2v")) return com.experiencedbutter.villagetransit.freight.state.FreightState
                .isVillageToVillage(order);
        if (needle.startsWith("item:")) return hay.contains(needle.substring(5));
        return hay.contains(needle);
    }

    private static int orderShow(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) {
            fail(source, "Unknown/ambiguous order: " + ref + " (quote the full id if it contains spaces)");
            return 0;
        }
        ok(source, "order=" + order.id() + " status=" + order.status()
                + " buyer=" + order.buyer().kind() + ":" + order.buyer().id()
                + " seller=" + order.seller().map(s -> s.kind() + ":" + s.id()).orElse("-")
                + " payment=" + order.paymentMode()
                + " goods=" + order.goodsTotal() + " freight=" + order.freightFee()
                + " created=" + order.createdAtMillis()
                + " lockedOrg=" + order.lockedOrganizationId().orElse("-")
                + " addr=" + order.deliveryAddresses()
                + " markets=" + order.tenderMarkets()
                + " lines=" + order.lines());
        order.seller().ifPresent(s -> source.sendSuccess(() -> Component.literal(
                "[cvdebug]   direction=" + order.direction().map(Enum::name).orElse("-")
                        + " policy=" + order.policy().map(Object::toString).orElse("-")), false));
        for (var pkg : wd.state().packages().values()) {
            if (!pkg.orderId().equals(order.id())) continue;
            source.sendSuccess(() -> Component.literal("[cvdebug]   package=" + pkg.packageId()
                    + " state=" + pkg.state() + " virtual=" + pkg.virtual()
                    + " target=" + pkg.targetAddress() + " expiresAt=" + pkg.expiresAtMillis()
                    + " contents=" + pkg.contents()), false);
        }
        return 1;
    }

    private static int orderModifyLines(CommandContext<CommandSourceStack> context, int deliveredValue) {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        ResourceLocation item = ResourceLocationArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(item)) { fail(source, "Unknown item: " + item); return 0; }
        int required = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "required");
        String itemId = canonicalItemId(item.toString());
        try {
            List<com.experiencedbutter.villagetransit.freight.OrderLine> lines = new ArrayList<>();
            boolean replaced = false;
            for (var line : order.lines()) {
                if (canonicalItemId(line.itemId()).equals(itemId)) {
                    if (replaced) continue;
                    int delivered = deliveredValue >= 0 ? deliveredValue : line.delivered();
                    lines.add(new com.experiencedbutter.villagetransit.freight.OrderLine(itemId, required, delivered));
                    replaced = true;
                } else {
                    lines.add(line);
                }
            }
            if (!replaced) {
                lines.add(new com.experiencedbutter.villagetransit.freight.OrderLine(itemId, required,
                        Math.max(0, deliveredValue)));
            }
            setField(order, "lines", lines);
            wd.markDirty();
            ok(source, "modified lines of " + order.id() + " item=" + itemId + " required=" + required
                    + " delivered=" + (deliveredValue >= 0 ? deliveredValue : "unchanged") + " -> " + lines);
            return 1;
        } catch (Exception e) {
            fail(source, "modify lines failed: " + e);
            return 0;
        }
    }

    private static String canonicalItemId(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        var rl = ResourceLocation.tryParse(s);
        if (rl == null) rl = ResourceLocation.tryParse("minecraft:" + s);
        return rl == null ? s : rl.toString();
    }

    private static int orderModifyAddress(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String address = StringArgumentType.getString(context, "address");
        try {
            java.util.Set<String> addresses = new java.util.LinkedHashSet<>();
            addresses.add(address);
            setField(order, "deliveryAddresses", java.util.Collections.unmodifiableSet(addresses));
            wd.markDirty();
            ok(source, "modified address of " + order.id() + " -> " + addresses);
            return 1;
        } catch (Exception e) {
            fail(source, "modify address failed: " + e);
            return 0;
        }
    }

    private static int orderModifyMoney(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        long goods = com.mojang.brigadier.arguments.LongArgumentType.getLong(context, "goods");
        long freight = com.mojang.brigadier.arguments.LongArgumentType.getLong(context, "freight");
        try {
            setField(order, "goodsTotal", goods);
            setField(order, "freightFee", freight);
            wd.markDirty();
            ok(source, "modified money of " + order.id() + " goods=" + goods + " freight=" + freight);
            return 1;
        } catch (Exception e) {
            fail(source, "modify money failed: " + e);
            return 0;
        }
    }

    private static int orderModifyStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String raw = StringArgumentType.getString(context, "status").toUpperCase(Locale.ROOT);
        try {
            var status = com.experiencedbutter.villagetransit.freight.OrderStatus.valueOf(raw);
            setField(order, "status", status);
            wd.markDirty();
            ok(source, "modified status of " + order.id() + " -> " + status);
            return 1;
        } catch (Exception e) {
            fail(source, "modify status failed (use OPEN/LOCKED/PARTIAL/COMPLETED/CANCELLED/EXPIRED): " + e.getMessage());
            return 0;
        }
    }

    private static int orderModifySeller(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String kind = StringArgumentType.getString(context, "kind").toLowerCase(Locale.ROOT);
        String id = StringArgumentType.getString(context, "id");
        try {
            com.experiencedbutter.villagetransit.freight.TradeEntityRef seller;
            if (kind.equals("none")) {
                seller = null;
            } else if (kind.equals("village")) {
                seller = com.experiencedbutter.villagetransit.freight.TradeEntityRef.village(id);
            } else if (kind.equals("organization")) {
                seller = com.experiencedbutter.villagetransit.freight.TradeEntityRef.organization(id);
            } else {
                fail(source, "seller kind must be none|village|organization");
                return 0;
            }
            setField(order, "seller", seller);
            if (seller != null && seller.isOrganization()) {
                setField(order, "lockedOrganizationId", seller.id());
                setField(order, "weightSnapshotBasisPoints", Map.of(seller.id(), 10000));
            } else {
                setField(order, "lockedOrganizationId", null);
                setField(order, "weightSnapshotBasisPoints", Map.of());
            }
            wd.markDirty();
            ok(source, "modified seller of " + order.id() + " -> "
                    + (seller == null ? "none" : seller.kind() + ":" + seller.id()));
            return 1;
        } catch (Exception e) {
            fail(source, "modify seller failed: " + e);
            return 0;
        }
    }

    private static int orderModifyBuyer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String kind = StringArgumentType.getString(context, "kind").toLowerCase(Locale.ROOT);
        String id = StringArgumentType.getString(context, "id");
        try {
            com.experiencedbutter.villagetransit.freight.TradeEntityRef buyer;
            if (kind.equals("village")) {
                buyer = com.experiencedbutter.villagetransit.freight.TradeEntityRef.village(id);
            } else if (kind.equals("organization")) {
                buyer = com.experiencedbutter.villagetransit.freight.TradeEntityRef.organization(id);
            } else {
                fail(source, "buyer kind must be village|organization");
                return 0;
            }
            setField(order, "buyer", buyer);
            wd.markDirty();
            ok(source, "modified buyer of " + order.id() + " -> " + buyer.kind() + ":" + buyer.id());
            return 1;
        } catch (Exception e) {
            fail(source, "modify buyer failed: " + e);
            return 0;
        }
    }

    private static int orderForceAccept(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String orgId = StringArgumentType.getString(context, "orgId");
        try {
            var seller = com.experiencedbutter.villagetransit.freight.TradeEntityRef.organization(orgId);
            setField(order, "seller", seller);
            setField(order, "lockedOrganizationId", orgId);
            setField(order, "weightSnapshotBasisPoints", Map.of(orgId, 10000));
            setField(order, "status", com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED);
            setField(order, "shippedAtMillis", null);
            List<com.experiencedbutter.villagetransit.freight.OrderLine> lines = new ArrayList<>();
            for (var line : order.lines()) {
                lines.add(new com.experiencedbutter.villagetransit.freight.OrderLine(line.itemId(), line.required(), 0));
            }
            setField(order, "lines", lines);
            wd.markDirty();
            ok(source, "force accepted " + order.id() + " org=" + orgId + " status=LOCKED seller=organization:" + orgId);
            return 1;
        } catch (Exception e) {
            fail(source, "force accept failed: " + e);
            return 0;
        }
    }

    private static int orderForceDeliver(CommandContext<CommandSourceStack> context, String mode) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        boolean settle = !"nosettle".equalsIgnoreCase(mode);
        try {
            if (!settle) {
                List<com.experiencedbutter.villagetransit.freight.OrderLine> lines = new ArrayList<>();
                for (var line : order.lines()) {
                    lines.add(new com.experiencedbutter.villagetransit.freight.OrderLine(
                            line.itemId(), line.required(), line.required()));
                }
                setField(order, "lines", lines);
                setField(order, "status", com.experiencedbutter.villagetransit.freight.OrderStatus.COMPLETED);
                wd.markDirty();
                ok(source, "force delivered (nosettle) " + order.id() + " status=COMPLETED lines=" + lines);
                return 1;
            }
            java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
            for (var line : order.lines()) {
                if (line.remaining() > 0) contents.merge(line.itemId(), line.remaining(), Integer::sum);
            }
            if (contents.isEmpty()) { fail(source, "Order has no remaining goods: " + order.id()); return 0; }
            if (order.deliveryAddresses().isEmpty()) { fail(source, "Order has no delivery address"); return 0; }
            String target = order.deliveryAddresses().iterator().next();
            String packageId = "dbg-" + System.nanoTime();
            long now = System.currentTimeMillis();
            var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                    packageId, order.id(), target, false, contents, now);
            pkg.takeFromOrigin(com.experiencedbutter.villagetransit.freight.CarrierRef.manualPlayer("cvdebug"),
                    now, wd.settings());
            wd.state().putPackage(pkg);
            var result = wd.settlePackage(packageId, order.id(), contents, false, target);
            ok(source, "force deliver " + order.id() + " package=" + packageId + " settled=" + result.settled()
                    + " completed=" + result.completed() + " reason=" + result.reason()
                    + " status=" + order.status());
            return result.settled() ? 1 : 0;
        } catch (Exception e) {
            fail(source, "force deliver failed: " + e);
            return 0;
        }
    }

    private static int orderForceCancel(CommandContext<CommandSourceStack> context, String mode) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        boolean settle = !"nosettle".equalsIgnoreCase(mode);
        try {
            String extra = "";
            if (settle && order.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.LOCKED
                    || settle && order.status() == com.experiencedbutter.villagetransit.freight.OrderStatus.PARTIAL) {
                boolean paid = wd.settleCancelledAcceptedOrder(order, true);
                extra = " cancelledSettlement=" + paid;
            }
            setField(order, "status", com.experiencedbutter.villagetransit.freight.OrderStatus.CANCELLED);
            wd.markDirty();
            ok(source, "force cancelled " + order.id() + " mode=" + mode + extra + " status=CANCELLED");
            return 1;
        } catch (Exception e) {
            fail(source, "force cancel failed: " + e);
            return 0;
        }
    }

    private static int orderForceExpire(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        try {
            setField(order, "status", com.experiencedbutter.villagetransit.freight.OrderStatus.EXPIRED);
            wd.markDirty();
            ok(source, "force expired " + order.id() + " status=EXPIRED");
            return 1;
        } catch (Exception e) {
            fail(source, "force expire failed: " + e);
            return 0;
        }
    }

    private static int orderForceReset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        try {
            List<com.experiencedbutter.villagetransit.freight.OrderLine> lines = new ArrayList<>();
            for (var line : order.lines()) {
                lines.add(new com.experiencedbutter.villagetransit.freight.OrderLine(line.itemId(), line.required(), 0));
            }
            setField(order, "lines", lines);
            setField(order, "status", com.experiencedbutter.villagetransit.freight.OrderStatus.OPEN);
            setField(order, "seller", null);
            setField(order, "lockedOrganizationId", null);
            setField(order, "weightSnapshotBasisPoints", Map.of());
            setField(order, "shippedAtMillis", null);
            wd.markDirty();
            ok(source, "force reset " + order.id() + " status=OPEN lines=" + lines);
            return 1;
        } catch (Exception e) {
            fail(source, "force reset failed: " + e);
            return 0;
        }
    }

    private static int packageList(CommandSourceStack source, String filter) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (var pkg : wd.state().packages().values()) {
            String hay = (pkg.packageId() + " " + pkg.orderId() + " " + pkg.state() + " "
                    + pkg.targetAddress() + " " + pkg.virtual()).toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !hay.contains(needle)) continue;
            String line = "[cvdebug] package=" + pkg.packageId() + " order=" + pkg.orderId()
                    + " state=" + pkg.state() + " virtual=" + pkg.virtual()
                    + " target=" + pkg.targetAddress() + " expiresAt=" + pkg.expiresAtMillis()
                    + " contents=" + pkg.contents();
            source.sendSuccess(() -> Component.literal(line), false);
            shown++;
            if (shown >= 60) break;
        }
        if (shown == 0) { fail(source, "No packages match '" + needle + "'."); return 0; }
        return shown;
    }

    private static int packageModify(CommandContext<CommandSourceStack> context, long expires) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "packageRef");
        var pkg = resolvePackage(wd, ref);
        if (pkg == null) { fail(source, "Unknown/ambiguous package: " + ref); return 0; }
        String raw = StringArgumentType.getString(context, "state").toUpperCase(Locale.ROOT);
        try {
            if (raw.equals("ARRIVED") || raw.equals("NO_EXPIRE")) {
                pkg.markArrivedAtDestination();
            } else {
                var state = com.experiencedbutter.villagetransit.freight.FreightPackage.State.valueOf(raw);
                setField(pkg, "state", state);
            }
            if (expires >= 0) setField(pkg, "expiresAtMillis", expires);
            wd.markDirty();
            ok(source, "modified package " + pkg.packageId() + " state=" + pkg.state()
                    + " expiresAt=" + pkg.expiresAtMillis());
            return 1;
        } catch (Exception e) {
            fail(source, "package modify failed (states: IN_BOX/IN_TRANSIT/DELIVERED/EXPIRED/ARRIVED): " + e.getMessage());
            return 0;
        }
    }

    private static com.simibubi.create.content.trains.station.GlobalStation findStationForMailbox(
            CommandSourceStack source, String address) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var boxPos = wd.mailboxBox(address);
        if (boxPos == null) return null;
        for (var level : source.getServer().getAllLevels()) {
            if (level.isLoaded(boxPos) && level.getBlockEntity(boxPos)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity be
                    && be.debugStation() != null) {
                return be.debugStation();
            }
        }
        for (var train : com.simibubi.create.Create.RAILWAYS.trains.values()) {
            if (train.getCurrentStation() != null) {
                var st = train.getCurrentStation();
                var port = st.connectedPorts.get(boxPos);
                if (port != null && address.equals(port.address)) return st;
            }
            if (train.navigation != null && train.navigation.destination != null) {
                var st = train.navigation.destination;
                var port = st.connectedPorts.get(boxPos);
                if (port != null && address.equals(port.address)) return st;
            }
        }
        return null;
    }

    private static com.simibubi.create.content.trains.station.GlobalPackagePort findPortForMailbox(
            CommandSourceStack source, String address) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var boxPos = wd.mailboxBox(address);
        if (boxPos == null) return null;
        for (var level : source.getServer().getAllLevels()) {
            if (level.isLoaded(boxPos) && level.getBlockEntity(boxPos)
                    instanceof com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity be
                    && be.debugPort() != null) {
                return be.debugPort();
            }
        }
        var station = findStationForMailbox(source, address);
        return station == null ? null : station.connectedPorts.get(boxPos);
    }

    private static int mailboxList(CommandSourceStack source) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        int shown = 0;
        for (var binding : wd.state().addresses().snapshot()) {
            if (binding.state() != com.experiencedbutter.villagetransit.freight.AddressRegistry.State.ACTIVE) continue;
            String address = binding.fullAddress();
            var port = findPortForMailbox(source, address);
            String buffer = "no-port";
            if (port != null && port.offlineBuffer != null) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < port.offlineBuffer.getSlots(); i++) {
                    var st = port.offlineBuffer.getStackInSlot(i);
                    if (st.isEmpty()) continue;
                    b.append(i).append(':').append(BuiltInRegistries.ITEM.getKey(st.getItem()))
                            .append('x').append(st.getCount()).append(' ');
                }
                buffer = b.length() == 0 ? "empty" : b.toString().trim();
            }
            String line = "[cvdebug] mailbox address=" + address + " boxPos=" + wd.mailboxBox(address)
                    + " station=" + (findStationForMailbox(source, address) == null ? "-"
                    : findStationForMailbox(source, address).blockEntityPos)
                    + " mode=" + binding.mode() + " owner=" + binding.owner().kind() + ":" + binding.owner().id()
                    + " buffer=[" + buffer + "]";
            source.sendSuccess(() -> Component.literal(line), false);
            shown++;
        }
        if (shown == 0) { fail(source, "No active address bindings."); return 0; }
        return shown;
    }

    private static int mailboxShow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String address = StringArgumentType.getString(context, "address");
        var port = findPortForMailbox(source, address);
        if (port == null) { fail(source, "No port found for mailbox '" + address + "' (is it registered/station referenced by a train?)"); return 0; }
        ok(source, "mailbox " + address + " port.address=" + port.address + " primed=" + port.primed
                + " buffer=" + (port.offlineBuffer == null ? "null" : port.offlineBuffer.getSlots() + " slots"));
        if (port.offlineBuffer != null) {
            for (int i = 0; i < port.offlineBuffer.getSlots(); i++) {
                var st = port.offlineBuffer.getStackInSlot(i);
                if (st.isEmpty()) continue;
                int slot = i;
                source.sendSuccess(() -> Component.literal("[cvdebug]   slot " + slot + ": "
                        + BuiltInRegistries.ITEM.getKey(st.getItem()) + " x" + st.getCount()
                        + " addr=" + (com.simibubi.create.content.logistics.box.PackageItem.isPackage(st)
                        ? com.simibubi.create.content.logistics.box.PackageItem.getAddress(st) : "-")), false);
            }
        }
        return 1;
    }

    private static int mailboxClear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String address = StringArgumentType.getString(context, "address");
        var port = findPortForMailbox(source, address);
        if (port == null || port.offlineBuffer == null) { fail(source, "No port/buffer found for '" + address + "'"); return 0; }
        int cleared = 0;
        for (int i = 0; i < port.offlineBuffer.getSlots(); i++) {
            if (!port.offlineBuffer.getStackInSlot(i).isEmpty()) cleared++;
            port.offlineBuffer.setStackInSlot(i, ItemStack.EMPTY);
        }
        ok(source, "cleared " + cleared + " stack(s) from mailbox buffer " + address);
        return 1;
    }

    private static int mailboxInject(CommandContext<CommandSourceStack> context, String targetOverride) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String address = StringArgumentType.getString(context, "address");
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        String kind = StringArgumentType.getString(context, "kind").toLowerCase(Locale.ROOT);
        if (!kind.equals("virtual") && !kind.equals("create") && !kind.equals("real")) {
            fail(source, "kind must be virtual|create|real"); return 0;
        }
        String target = targetOverride == null || targetOverride.isBlank()
                ? order.deliveryAddresses().stream().findFirst().orElse(null) : targetOverride;
        if (target == null) { fail(source, "Order has no delivery address"); return 0; }
        var port = findPortForMailbox(source, address);
        if (port == null) {
            fail(source, "No mailbox port found for '" + address + "' (need registered mailbox; station is found when train/box loaded)"); return 0;
        }
        if (port.offlineBuffer == null) {
            port.offlineBuffer = new net.neoforged.neoforge.items.ItemStackHandler(18);
        }
        java.util.Map<String, Integer> contents = new java.util.LinkedHashMap<>();
        for (var line : order.lines()) {
            if (line.remaining() > 0) contents.merge(line.itemId(), line.remaining(), Integer::sum);
        }
        ItemStack stack;
        long now = System.currentTimeMillis();
        if (kind.equals("create")) {
            List<ItemStack> goods = new ArrayList<>();
            for (var e : contents.entrySet()) {
                var rl = ResourceLocation.tryParse(e.getKey());
                if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) continue;
                var item = BuiltInRegistries.ITEM.get(rl);
                int left = e.getValue();
                while (left > 0) {
                    int n = Math.min(left, item.getDefaultMaxStackSize());
                    goods.add(new ItemStack(item, n));
                    left -= n;
                }
            }
            stack = com.simibubi.create.content.logistics.box.PackageItem.containing(goods);
            com.simibubi.create.content.logistics.box.PackageItem.addAddress(stack, target);
        } else {
            boolean virtual = kind.equals("virtual");
            String packageId = "dbg-inject-" + System.nanoTime();
            var pkg = com.experiencedbutter.villagetransit.freight.FreightPackage.inBox(
                    packageId, order.id(), target, virtual, virtual ? Map.of() : contents, now);
            pkg.takeFromOrigin(com.experiencedbutter.villagetransit.freight.CarrierRef.manualPlayer("cvdebug"),
                    now, wd.settings());
            pkg.markArrivedAtDestination();
            wd.state().putPackage(pkg);
            stack = com.experiencedbutter.villagetransit.freight.box.FreightPackageItem.create(
                    packageId, order.id(), target, virtual, virtual ? Map.of() : contents);
        }
        int slot = -1;
        for (int i = 0; i < port.offlineBuffer.getSlots(); i++) {
            if (port.offlineBuffer.getStackInSlot(i).isEmpty()) { slot = i; break; }
        }
        if (slot < 0) { fail(source, "Mailbox buffer is full for '" + address + "'"); return 0; }
        port.offlineBuffer.setStackInSlot(slot, stack);
        wd.markDirty();
        ok(source, "injected " + kind + " package for order " + order.id() + " into mailbox " + address
                + " buffer slot " + slot + " target=" + target + " contents=" + contents);
        return 1;
    }

    private static int pendingList(CommandSourceStack source) {
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        var pending = wd.pendingWaybills();
        if (pending.isEmpty()) { ok(source, "pending waybills: none"); return 1; }
        for (var w : pending) {
            source.sendSuccess(() -> Component.literal("[cvdebug] pending package=" + w.packageId()
                    + " order=" + w.orderId() + " seller=" + w.sellerAddress() + " target=" + w.targetAddress()), false);
        }
        return pending.size();
    }

    private static int pendingFlush(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String address = StringArgumentType.getString(context, "address");
        var station = findStationForMailbox(source, address);
        if (station == null) { fail(source, "No station referenced for mailbox '" + address + "'"); return 0; }
        try {
            com.experiencedbutter.villagetransit.freight.service.VillageMailboxService.beforeMailTransfer(station);
            ok(source, "flushed pending waybills for " + address + " at station " + station.blockEntityPos);
            return 1;
        } catch (Exception e) {
            fail(source, "pending flush failed: " + e);
            return 0;
        }
    }

    private static com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity findMarketStation(
            CommandSourceStack source, int radius) {
        var center = source.getPlayer() != null ? source.getPlayer().blockPosition() : source.getLevel().getSharedSpawnPos();
        com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        var level = source.getLevel();
        for (var p : net.minecraft.core.BlockPos.betweenClosed(center.offset(-radius, -8, -radius),
                center.offset(radius, 8, radius))) {
            if (level.getBlockEntity(p)
                    instanceof com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity be) {
                double d = p.distSqr(center);
                if (d < bestDist) { bestDist = d; best = be; }
            }
        }
        return best;
    }

    private static int marketProbe(CommandContext<CommandSourceStack> context, int radius) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        if (!(source.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            fail(source, "market probe needs a server level");
            return 0;
        }
        var be = findMarketStation(source, radius);
        if (be == null) {
            fail(source, "No MarketStation found within " + radius + " blocks around "
                    + (source.getPlayer() != null ? source.getPlayer().blockPosition() : source.getLevel().getSharedSpawnPos()));
            return 0;
        }
        ok(source, "market station pos=" + be.getBlockPos().toShortString() + " market=" + be.marketName()
                + "(" + be.marketId() + ") org=" + be.organizationId());
        com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity ticker = null;
        net.minecraft.core.Direction tickerDir = null;
        for (var dir : net.minecraft.core.Direction.values()) {
            if (level.getBlockEntity(be.getBlockPos().relative(dir))
                    instanceof com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity t) {
                ticker = t;
                tickerDir = dir;
                break;
            }
        }
        if (ticker == null) {
            // Probe a small radius for diagnostics (the real station checks direct adjacency).
            double best = Double.MAX_VALUE;
            for (var p : net.minecraft.core.BlockPos.betweenClosed(be.getBlockPos().offset(-6, -4, -6),
                    be.getBlockPos().offset(6, 4, 6))) {
                if (level.getBlockEntity(p)
                        instanceof com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity t) {
                    double d = p.distSqr(be.getBlockPos());
                    if (d < best) {
                        best = d;
                        ticker = t;
                        tickerDir = null;
                        double distSq = best;
                        var tickerPos = p.immutable();
                        source.sendSuccess(() -> Component.literal("[cvdebug]   nearby StockTicker at "
                                + tickerPos.toShortString() + " distSq=" + distSq), false);
                    }
                }
            }
            int burners = 0;
            for (var p : net.minecraft.core.BlockPos.betweenClosed(be.getBlockPos().offset(-6, -4, -6),
                    be.getBlockPos().offset(6, 4, 6))) {
                if (level.getBlockEntity(p)
                        instanceof com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity) {
                    burners++;
                    var pp = p.immutable();
                    source.sendSuccess(() -> Component.literal("[cvdebug]   BlazeBurner at " + pp.toShortString()), false);
                }
            }
            if (burners == 0) source.sendSuccess(() -> Component.literal("[cvdebug]   no BlazeBurner within 6 blocks"), false);
        }
        if (ticker == null) {
            fail(source, "No adjacent StockTickerBlockEntity (blaze stock keeper) found next to market station");
            return 0;
        }
        var summary = ticker.getRecentSummary();
        var bread = new ItemStack(Items.BREAD);
        int breadCount = summary == null ? -1 : summary.getCountOf(bread);
        ok(source, "stockkeeper=StockTicker pos=" + ticker.getBlockPos().toShortString() + " dir=" + tickerDir
                + " summary=" + (summary == null ? "null" : "total=" + summary.getTotalCount()
                + " links=" + summary.contributingLinks)
                + " breadCount=" + breadCount);
        if (summary != null) {
            int shown = 0;
            for (var big : summary.getStacks()) {
                if (shown++ >= 12) break;
                int slot = shown;
                String name = big.stack.getHoverName().getString();
                source.sendSuccess(() -> Component.literal("[cvdebug]   stock[" + slot + "] "
                        + BuiltInRegistries.ITEM.getKey(big.stack.getItem()) + " (" + name + ") count="
                        + big.count + " infinite=" + big.isInfinite()), false);
            }
        }
        // Also report creative crates nearby the market/stock network for convenience.
        int crates = 0;
        for (var p : net.minecraft.core.BlockPos.betweenClosed(be.getBlockPos().offset(-10, -6, -10),
                be.getBlockPos().offset(10, 6, 10))) {
            if (level.getBlockEntity(p)
                    instanceof com.simibubi.create.content.logistics.crate.CreativeCrateBlockEntity) {
                crates++;
                var pp = p.immutable();
                source.sendSuccess(() -> Component.literal("[cvdebug]   creative crate at " + pp.toShortString()), false);
            }
        }
        ok(source, "creative crates near market=" + crates);
        if (source.getPlayer() != null) {
            var payload = com.experiencedbutter.villagetransit.freight.market.MarketStationService
                    .buildData(be, com.experiencedbutter.villagetransit.freight.service.FreightWorldData
                            .get(source.getServer()), source.getPlayer());
            String ot = payload.ordersText();
            int completedRows = 0;
            int totalRows = 0;
            for (String line : ot.split("\\n")) {
                if (line.isBlank()) continue;
                totalRows++;
                if (line.contains("|COMPLETED|")) completedRows++;
            }
            String payloadSummary = "payload rows=" + totalRows + " completedRows=" + completedRows
                    + " containsOld=" + ot.contains("ord-my4t9gfp")
                    + " containsNew=" + ot.contains("ord-my4v3ct2");
            ok(source, payloadSummary);
            for (String line : ot.split("\\n")) {
                if (line.contains("ord-my4t9gfp") || line.contains("ord-my4v3ct2")) {
                    String shown = line.length() > 180 ? line.substring(0, 180) : line;
                    source.sendSuccess(() -> Component.literal("[cvdebug]   row=" + shown), false);
                }
            }
        }
        return 1;
    }

    private static int orderDispatch(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        if (!(source.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            fail(source, "dispatch needs a server level");
            return 0;
        }
        var wd = com.experiencedbutter.villagetransit.freight.service.FreightWorldData.get(source.getServer());
        String ref = StringArgumentType.getString(context, "orderRef");
        var order = resolveOrder(wd, ref);
        if (order == null) { fail(source, "Unknown/ambiguous order: " + ref); return 0; }
        var be = findMarketStation(source, 16);
        if (be == null) { fail(source, "No MarketStation within 16 blocks of you"); return 0; }
        String result = com.experiencedbutter.villagetransit.freight.market.MarketStationService
                .dispatchViaStockKeeperForDebug(level, be.getBlockPos(), order);
        ok(source, "dispatch order=" + order.id() + " station=" + be.getBlockPos().toShortString() + " => " + result);
        return 1;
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
