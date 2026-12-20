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

/**
 * Animated trade station: Create blaze-burner cage + original-colour blaze body + rotating
 * emerald-green rods + green flame when burning. Each part is rendered through a render-only
 * helper block so vanilla's block renderer binds the texture atlas correctly.
 */
public class MarketStationRenderer implements BlockEntityRenderer<MarketStationBlockEntity> {

    public MarketStationRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(MarketStationBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        Level level = be.getLevel();
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        dispatcher.renderSingleBlock(ModBlocks.MARKET_STATION_CAGE.get().defaultBlockState(),
                poseStack, buffer, light, overlay);
        // Blaze body keeps Create's original orange/yellow texture.
        dispatcher.renderSingleBlock(ModBlocks.MARKET_STATION_BODY.get().defaultBlockState(),
                poseStack, buffer, light, overlay);
        float angle = level == null ? 0.0F : (level.getGameTime() + partialTick) * 1.6F;
        renderRotating(dispatcher, poseStack, buffer, light, overlay,
                ModBlocks.MARKET_STATION_RODS_SMALL.get().defaultBlockState(), angle);
        renderRotating(dispatcher, poseStack, buffer, light, overlay,
                ModBlocks.MARKET_STATION_RODS_LARGE.get().defaultBlockState(), angle * 0.65F + 22.5F);
        if (be.isBurning(level)) {
            poseStack.pushPose();
            float bob = level == null ? 0.0F : (float) Math.sin((level.getGameTime() + partialTick) * 0.28F) * 0.025F;
            poseStack.translate(0.0D, bob, 0.0D);
            dispatcher.renderSingleBlock(ModBlocks.MARKET_STATION_FLAME.get().defaultBlockState(),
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
