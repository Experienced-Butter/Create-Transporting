package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.DispenserTargets;
import com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxItem;
import com.experiencedbutter.villagetransit.network.DispenserTargetApplyPayload;
import com.simibubi.create.content.logistics.packagePort.PackagePortTargetSelectionHandler;
import net.createmod.catnip.outliner.Outliner;
import net.createmod.catnip.theme.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client-side receiving box target selection, mirroring the food dispenser / Create postbox flow. */
public final class ReceivingBoxTargeting {

    private static final int COLOR_VALID = 10411635;
    private static final int COLOR_INVALID = 16740721;
    private static int activeType = FoodDispenserBlockEntity.TARGET_NONE;
    private static BlockPos activeTargetPos;
    private static Vec3 exactPositionOfTarget = Vec3.ZERO;

    private ReceivingBoxTargeting() {
    }

    public static boolean hasTarget() {
        return activeType != FoodDispenserBlockEntity.TARGET_NONE && activeTargetPos != null;
    }

    public static void selectTarget(int type, BlockPos pos) {
        activeType = type;
        activeTargetPos = pos.immutable();
        exactPositionOfTarget = DispenserTargets.exactPosition(activeTargetPos);
    }

    public static void clear() {
        activeType = FoodDispenserBlockEntity.TARGET_NONE;
        activeTargetPos = null;
        exactPositionOfTarget = Vec3.ZERO;
    }

    public static BlockPos placementPosFor(Level level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (!level.getBlockState(pos).canBeReplaced()) {
            pos = pos.relative(hit.getDirection());
        }
        return pos;
    }

    private static boolean validate(Level level, BlockPos placementPos) {
        if (!hasTarget() || level == null || !DispenserTargets.isValid(activeType, level, activeTargetPos)) {
            return false;
        }
        return exactPositionOfTarget.distanceTo(Vec3.atBottomCenterOf(placementPos)) <= 8.0;
    }

    public static boolean allowPlacementAttempt(BlockPos placementPos) {
        Minecraft minecraft = Minecraft.getInstance();
        return validate(minecraft.level, placementPos);
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof ReceivingBoxItem)) {
            if (hasTarget()) {
                clear();
            }
            return;
        }
        if (!hasTarget()) {
            return;
        }
        HitResult hitResult = minecraft.hitResult;
        if (!(hitResult instanceof BlockHitResult hit)) {
            return;
        }
        BlockPos placementPos = placementPosFor(minecraft.level, hit);
        boolean valid = validate(minecraft.level, placementPos);
        Color color = new Color(valid ? COLOR_VALID : COLOR_INVALID);
        Outliner.getInstance()
                .chaseAABB("cvtransit_receiving_box_target", new AABB(exactPositionOfTarget, exactPositionOfTarget))
                .colored(color).lineWidth(0.2F).disableLineNormals();
        if (!valid || !minecraft.level.getBlockState(placementPos).canBeReplaced()) {
            return;
        }
        Outliner.getInstance()
                .chaseAABB("cvtransit_receiving_box_placement",
                        new AABB(placementPos).contract(0.0D, 1.0D, 0.0D).deflate(0.125D, 0.0D, 0.125D))
                .colored(color).lineWidth(0.0625F).disableLineNormals();
        PackagePortTargetSelectionHandler.animateConnection(minecraft, Vec3.atBottomCenterOf(placementPos),
                exactPositionOfTarget, color);
    }

    public static void flushSettings(BlockPos placedPos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!hasTarget()) {
            clear();
            return;
        }
        if (validate(minecraft.level, placedPos)) {
            PacketDistributor.sendToServer(new DispenserTargetApplyPayload(activeType, activeTargetPos, placedPos));
        }
        clear();
    }
}
