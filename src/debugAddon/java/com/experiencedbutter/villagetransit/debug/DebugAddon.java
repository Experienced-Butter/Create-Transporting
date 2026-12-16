package com.experiencedbutter.villagetransit.debug;

import com.experiencedbutter.villagetransit.food.Packaging;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;

/**
 * Debug-only addon for Create: Village Transit. Never ship this mod.
 *
 * <p>Allows packaged-marker food stacks to be created directly in the player's inventory so packaging display,
 * unsealing rules and interactions can be tested without a train/vault setup. Commands:</p>
 * <ul>
 *   <li>{@code /cvdebug pack} — package one of the item in the main hand;</li>
 *   <li>{@code /cvdebug packitem <item_id>} — create a packaged copy of any item directly in the inventory;</li>
 *   <li>{@code /cvdebug unseal} — unseal the packaged item in the main hand.</li>
 * </ul>
 */
@Mod(DebugAddon.MOD_ID)
public class DebugAddon {

    public static final String MOD_ID = "create_village_transit_debug";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DebugAddon(IEventBus modBus) {
        LOGGER.warn("[DEBUG ADDON] Create: Village Transit debug addon active - packaged items can be created in inventories via /cvdebug");
        NeoForge.EVENT_BUS.addListener(DebugAddon::registerCommands);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cvdebug")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("pack").executes(DebugAddon::packHeld))
                .then(Commands.literal("packitem")
                        .then(Commands.argument("item", ResourceLocationArgument.id())
                                .executes(DebugAddon::packItem)))
                .then(Commands.literal("unseal").executes(DebugAddon::unsealHeld)));
    }

    private static int packHeld(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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

    private static int packItem(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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

    private static int unsealHeld(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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