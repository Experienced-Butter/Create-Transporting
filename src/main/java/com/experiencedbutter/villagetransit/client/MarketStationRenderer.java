package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity;
import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Animated trade station: Create blaze-burner cage + original-colour blaze body + rotating
 * emerald-green rods + green flame when burning. Each part is rendered through a render-only
 * helper block so vanilla's block renderer binds the texture atlas correctly.
 */
public class MarketStationRenderer implements BlockEntityRenderer<MarketStationBlockEntity> {

    private final BlockState cageState;
    private final BlockState bodyState;
    private final BlockState smallRodsState;
    private final BlockState largeRodsState;
    private final BlockState flameState;

    public MarketStationRenderer(BlockEntityRendererProvider.Context context) {
        cageState = ModBlocks.MARKET_STATION_CAGE.get().defaultBlockState();
        bodyState = ModBlocks.MARKET_STATION_BODY.get().defaultBlockState();
        smallRodsState = ModBlocks.MARKET_STATION_RODS_SMALL.get().defaultBlockState();
        largeRodsState = ModBlocks.MARKET_STATION_RODS_LARGE.get().defaultBlockState();
        flameState = ModBlocks.MARKET_STATION_FLAME.get().defaultBlockState();
    }

    @Override
    public void render(MarketStationBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        Level level = be.getLevel();
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        dispatcher.renderSingleBlock(cageState,
                poseStack, buffer, light, overlay);
        // Blaze body keeps Create's original orange/yellow texture.
        dispatcher.renderSingleBlock(bodyState,
                poseStack, buffer, light, overlay);
        long gameTime = level == null ? 0L : level.getGameTime();
        float angle = level == null ? 0.0F : (gameTime + partialTick) * 0.8F;
        renderRotating(dispatcher, poseStack, buffer, light, overlay,
                smallRodsState, angle);
        renderRotating(dispatcher, poseStack, buffer, light, overlay,
                largeRodsState, angle * 0.65F + 22.5F);
        if (be.isBurning(level)) {
            poseStack.pushPose();
            float bob = level == null ? 0.0F : (float) Math.sin((gameTime + partialTick) * 0.14F) * 0.025F;
            poseStack.translate(0.0D, bob, 0.0D);
            dispatcher.renderSingleBlock(flameState,
                    poseStack, buffer, light, overlay);
            poseStack.popPose();
        }
    }

    private static void renderRotating(net.minecraft.client.renderer.block.BlockRenderDispatcher dispatcher,
                                       PoseStack poseStack, MultiBufferSource buffer, int light, int overlay,
                                       net.minecraft.world.level.block.state.BlockState state, float angle) {
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.5D, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(angle));
        poseStack.translate(-0.5D, -0.5D, -0.5D);
        dispatcher.renderSingleBlock(state, poseStack, buffer, light, overlay);
        poseStack.popPose();
    }
}
