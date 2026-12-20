package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.market.MarketStationBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllPartialModels;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Animated trade station: Create blaze-burner cage + original-colour blaze body + rotating
 * emerald-green rods. Rendered by a block entity renderer so the blaze stays animated.
 */
public class MarketStationRenderer implements BlockEntityRenderer<MarketStationBlockEntity> {

    private static boolean renderLogged;

    private static final PartialModel RODS_SMALL = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath("create_village_transit", "block/market_station_rods_small"));
    private static final PartialModel RODS_LARGE = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath("create_village_transit", "block/market_station_rods_large"));
    private static final PartialModel FLAME = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath("create_village_transit", "block/market_station_flame"));

    public MarketStationRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(MarketStationBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        if (!renderLogged) {
            renderLogged = true;
            com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                    "[market-station-renderer] first render at {} (cage={}, rods={}, flame={})",
                    be.getBlockPos(), AllPartialModels.BLAZE_CAGE != null, RODS_SMALL != null, FLAME != null);
        }
        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        VertexConsumer vc = buffer.getBuffer(RenderType.cutoutMipped());
        renderPartial(poseStack, vc, AllPartialModels.BLAZE_CAGE, state, light, overlay);
        // Blaze body keeps Create's original orange/yellow texture.
        renderPartial(poseStack, vc, AllPartialModels.BLAZE_IDLE, state, light, overlay);
        float angle = level == null ? 0.0F : (level.getGameTime() + partialTick) * 2.5F;
        renderRotating(poseStack, vc, RODS_SMALL, state, light, overlay, angle);
        renderRotating(poseStack, vc, RODS_LARGE, state, light, overlay, -angle * 0.7F + 40.0F);
        if (be.isBurning(level)) {
            // Create's rising blaze-burner flame model, recoloured emerald green.
            poseStack.pushPose();
            float bob = level == null ? 0.0F : (float) Math.sin((level.getGameTime() + partialTick) * 0.28F) * 0.025F;
            poseStack.translate(0.0D, bob, 0.0D);
            renderPartial(poseStack, vc, FLAME, state, light, overlay);
            poseStack.popPose();
        }
    }

    private static void renderRotating(PoseStack poseStack, VertexConsumer vc, PartialModel model,
                                       BlockState state, int light, int overlay, float angle) {
        poseStack.pushPose();
        poseStack.translate(0.5D, 0.5D, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(angle));
        poseStack.translate(-0.5D, -0.5D, -0.5D);
        renderPartial(poseStack, vc, model, state, light, overlay);
        poseStack.popPose();
    }

    private static void renderPartial(PoseStack poseStack, VertexConsumer vc, PartialModel model,
                                      BlockState state, int light, int overlay) {
        BakedModel baked = model == null ? null : model.get();
        if (baked == null) {
            return;
        }
        Minecraft.getInstance().getBlockRenderer().getModelRenderer()
                .renderModel(poseStack.last(), vc, state, baked, 1.0F, 1.0F, 1.0F, light, overlay);
    }
}
