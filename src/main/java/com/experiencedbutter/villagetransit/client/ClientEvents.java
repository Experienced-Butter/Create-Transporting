package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.food.DispenserTargets;
import com.experiencedbutter.villagetransit.food.FoodDispenserBlock;
import com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity;
import com.experiencedbutter.villagetransit.food.FoodDispenserItem;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem;
import com.experiencedbutter.villagetransit.network.LampBindPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client side interactions:
 * <ul>
 *   <li>platform lamp link selection (click the lamp slot, then right-click a block);</li>
 *   <li>food dispenser target selection, mirroring Create's postbox input handler: right-click a train station /
 *       docking connector to select the binding target, then right-click a block surface to place the dispenser
 *       (sneak + right-click places onto the station/connector itself). Invalid or target-less placement attempts
 *       are cancelled and only show a status hint.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CreateVillageTransit.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents {

    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) {
            return;
        }
        if (!SelectionMode.isActive()) {
            return;
        }
        event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
        event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
        event.setCanceled(true);
        PacketDistributor.sendToServer(new LampBindPayload(
                SelectionMode.lampPos(), SelectionMode.slot(), event.getPos()));
        SelectionMode.clear();
    }

    /** Same hook Create's InputEvents uses for postbox target selection. */
    @SubscribeEvent
    public static void onClickInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        var heldItem = player.getMainHandItem().getItem();
        boolean isDispenser = heldItem instanceof FoodDispenserItem;
        boolean isReceivingBox = heldItem instanceof ReceivingBoxItem;
        if (!isDispenser && !isReceivingBox) {
            return;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        BlockPos clicked = hit.getBlockPos();
        int targetType = DispenserTargets.classify(minecraft.level, clicked);
        boolean sneaking = player.isShiftKeyDown();
        if (!sneaking && targetType != FoodDispenserBlockEntity.TARGET_NONE) {
            // First right-click on a train station / docking connector: select or update the binding target.
            if (isReceivingBox) {
                com.experiencedbutter.villagetransit.client.ReceivingBoxTargeting.selectTarget(targetType, clicked);
            } else {
                FoodDispenserTargeting.selectTarget(targetType, clicked);
            }
            event.setCanceled(true);
            return;
        }
        if (!sneaking) {
            var clickedBlock = minecraft.level.getBlockState(clicked).getBlock();
            if (clickedBlock instanceof FoodDispenserBlock || clickedBlock instanceof ReceivingBoxBlock) {
                // Let either existing container open its GUI instead of treating the click as placement.
                return;
            }
        }
        // Otherwise this is a placement attempt: without a valid target (or out of range) it is blocked with a hint.
        BlockPos placementPos = isReceivingBox
                ? com.experiencedbutter.villagetransit.client.ReceivingBoxTargeting.placementPosFor(minecraft.level, hit)
                : FoodDispenserTargeting.placementPosFor(minecraft.level, hit);
        boolean allowed = isReceivingBox
                ? com.experiencedbutter.villagetransit.client.ReceivingBoxTargeting.allowPlacementAttempt(placementPos)
                : FoodDispenserTargeting.allowPlacementAttempt(placementPos);
        if (!allowed) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        FoodDispenserTargeting.tick();
        com.experiencedbutter.villagetransit.client.ReceivingBoxTargeting.tick();
    }

    /** Drop position-keyed snapshots when leaving a world so another server cannot inherit stale data. */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientStationCache.clear();
        ClientLampCache.clear();
    }
}
