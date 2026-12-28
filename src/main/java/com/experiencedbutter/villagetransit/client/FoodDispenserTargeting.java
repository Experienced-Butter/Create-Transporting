package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.food.DispenserTargets;
import com.experiencedbutter.villagetransit.food.FoodDispenserBlockEntity;
import com.experiencedbutter.villagetransit.food.FoodDispenserItem;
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

/**
 * Client-side dispensary target selection, mirroring Create's {@code PackagePortTargetSelectionHandler} for the
 * postbox: first right-click a train station or docking connector to select the target, then right-click a block
 * surface to place the dispenser. While a target is selected the same Outliner outlines, connection line and
 * status-bar hints as Create's postbox are shown.
 */
public final class FoodDispenserTargeting {

    private static final int COLOR_VALID = 10411635;
    private static final int COLOR_INVALID = 16740721;
    private static final String KEY_VALID = "message.create_village_transit.dispenser_target_valid";
    private static final String KEY_TOO_FAR = "message.create_village_transit.dispenser_target_too_far";
    private static final String KEY_INVALID_TARGET = "message.create_village_transit.dispenser_target_invalid";
    // The flat footprint is identical at every block; only its translation changes each tick.
    private static final AABB PLACEMENT_OUTLINE = new AABB(BlockPos.ZERO)
            .contract(0.0D, 1.0D, 0.0D).deflate(0.125D, 0.0D, 0.125D);
    private static final String KEY_NO_TARGET = "message.create_village_transit.dispenser_target_none";
    private static final String KEY_CANCELLED = "message.create_village_transit.dispenser_placement_cancelled";
    private static final int COLOR_CANCELLED = 0xFF5555;
    private static final String TARGET_OUTLINE = "cvtransit_dispenser_target";
    private static final String PLACEMENT_PREVIEW = "cvtransit_dispenser_placement";

    private static boolean targetShown;
    private static boolean placementShown;
    private static int activeType = FoodDispenserBlockEntity.TARGET_NONE;
    private static BlockPos activeTargetPos;
    private static Vec3 exactPositionOfTarget = Vec3.ZERO;
    private static long lastStatusTick = Long.MIN_VALUE;
    private static String lastStatusKey;
    private static int lastStatusColor;

    private FoodDispenserTargeting() {
    }

    public static boolean hasTarget() {
        return activeType != FoodDispenserBlockEntity.TARGET_NONE && activeTargetPos != null;
    }

    public static int activeType() {
        return activeType;
    }

    public static BlockPos activeTargetPos() {
        return activeTargetPos;
    }

    /** Select (or update) the binding target after right-clicking a train station or docking connector. */
    public static void selectTarget(int type, BlockPos pos) {
        activeType = type;
        activeTargetPos = pos.immutable();
        exactPositionOfTarget = DispenserTargets.exactPosition(activeTargetPos);
    }

    public static void clear() {
        activeType = FoodDispenserBlockEntity.TARGET_NONE;
        activeTargetPos = null;
        exactPositionOfTarget = Vec3.ZERO;
        lastStatusTick = Long.MIN_VALUE;
        lastStatusKey = null;
        lastStatusColor = 0;
        removeOutlines();
    }

    private static void removeOutlines() {
        if (!targetShown && !placementShown) {
            return;
        }
        var outliner = Outliner.getInstance();
        if (outliner != null) {
            if (targetShown) outliner.remove(TARGET_OUTLINE);
            if (placementShown) outliner.remove(PLACEMENT_PREVIEW);
        }
        targetShown = false;
        placementShown = false;
    }

    /** Same placement position rule as Create's postbox targeting tick. */
    public static BlockPos placementPosFor(Level level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (!level.getBlockState(pos).canBeReplaced()) {
            pos = pos.relative(hit.getDirection());
        }
        return pos;
    }

    /** Null when placing at {@code placementPos} is allowed, otherwise the translation key of the reason. */
    private static String validate(Level level, BlockPos placementPos) {
        if (!hasTarget()) {
            return KEY_NO_TARGET;
        }
        if (level == null || !level.hasChunkAt(activeTargetPos) || !level.hasChunkAt(placementPos)
                || !DispenserTargets.isValid(activeType, level, activeTargetPos)) {
            return KEY_INVALID_TARGET;
        }
        double range = VTConfig.cateringDispenserBindRange();
        if (exactPositionOfTarget.distanceTo(Vec3.atBottomCenterOf(placementPos)) > range) {
            return KEY_TOO_FAR;
        }
        return null;
    }

    /** Called from the client input handler for a placement attempt; shows the hint and blocks invalid placements. */
    public static boolean allowPlacementAttempt(BlockPos placementPos) {
        Minecraft minecraft = Minecraft.getInstance();
        String error = validate(minecraft.level, placementPos);
        if (error == null) {
            return true;
        }
        sendStatus(minecraft, error, COLOR_INVALID);
        return false;
    }

    private static void sendStatus(Minecraft minecraft, String key, int color) {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        long now = minecraft.level == null ? Long.MIN_VALUE : minecraft.level.getGameTime();
        // The action-bar overlay expires after several ticks. Refresh a stable hint once per
        // second instead of allocating a translated Component on every client tick.
        if (lastStatusTick != Long.MIN_VALUE && now != Long.MIN_VALUE
                && key.equals(lastStatusKey) && color == lastStatusColor
                && now >= lastStatusTick
                && now - lastStatusTick < 20L) {
            return;
        }
        // CreateLang.translate() prefixes keys with "create."; use our own full translation key directly
        // (same action-bar status style and colour as Create's postbox hints).
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key)
                .withStyle(style -> style.withColor(net.minecraft.network.chat.TextColor.fromRgb(color))), true);
        lastStatusTick = now;
        lastStatusKey = key;
        lastStatusColor = color;
    }

    /** Per-frame rendering + hint, mirroring PackagePortTargetSelectionHandler.tick(). */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            clear();
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof FoodDispenserItem)) {
            // Switching off the dispenser item cancels the pending binding selection with a red warning.
            if (hasTarget()) {
                sendStatus(minecraft, KEY_CANCELLED, COLOR_CANCELLED);
                clear();
            }
            return;
        }
        if (!hasTarget()) {
            return;
        }
        if (!minecraft.level.hasChunkAt(activeTargetPos)) {
            clear();
            return;
        }
        HitResult hitResult = minecraft.hitResult;
        if (!(hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !minecraft.level.hasChunkAt(hit.getBlockPos())) {
            removeOutlines();
            return;
        }
        BlockPos placementPos = placementPosFor(minecraft.level, hit);
        String error = validate(minecraft.level, placementPos);
        boolean valid = error == null;
        Color color = new Color(valid ? COLOR_VALID : COLOR_INVALID);
        sendStatus(minecraft, valid ? KEY_VALID : error, color.getRGB());

        var outliner = Outliner.getInstance();
        outliner.chaseAABB(TARGET_OUTLINE, new AABB(exactPositionOfTarget, exactPositionOfTarget))
                .colored(color).lineWidth(0.2F).disableLineNormals();
        targetShown = true;

        if (!minecraft.level.hasChunkAt(placementPos) || !minecraft.level.getBlockState(placementPos).canBeReplaced()) {
            if (placementShown) outliner.remove(PLACEMENT_PREVIEW);
            placementShown = false;
            return;
        }
        outliner.chaseAABB(PLACEMENT_PREVIEW, PLACEMENT_OUTLINE.move(placementPos))
                .colored(color).lineWidth(0.0625F).disableLineNormals();
        placementShown = true;
        PackagePortTargetSelectionHandler.animateConnection(minecraft, Vec3.atBottomCenterOf(placementPos),
                exactPositionOfTarget, color);
    }

    /** Called when the server reports that a dispenser was placed; sends the selected target and clears state. */
    public static void flushSettings(BlockPos placedPos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ClientEvents.readyForInteraction(minecraft)) {
            return;
        }
        if (!hasTarget()) {
            sendStatus(minecraft, KEY_NO_TARGET, COLOR_INVALID);
            clear();
            return;
        }
        String error = validate(minecraft.level, placedPos);
        if (error == null) {
            var payload = new DispenserTargetApplyPayload(activeType, activeTargetPos, placedPos);
            clear();
            PacketDistributor.sendToServer(payload);
            return;
        }
        sendStatus(minecraft, error, COLOR_INVALID);
        clear();
    }
}
