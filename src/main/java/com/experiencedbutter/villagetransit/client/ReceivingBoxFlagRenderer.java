package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Blocks;

/** Raises a red mailbox flag above a receiving box while it holds outbound packages. */
public class ReceivingBoxFlagRenderer implements BlockEntityRenderer<ReceivingBoxBlockEntity> {

    public ReceivingBoxFlagRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ReceivingBoxBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        if (!be.hasOutboundPackages()) return;
        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        // White flag pole.
        poseStack.pushPose();
        poseStack.translate(0.78D, 0.82D, 0.50D);
        poseStack.scale(0.06F, 0.55F, 0.06F);
        dispatcher.renderSingleBlock(Blocks.WHITE_CONCRETE.defaultBlockState(), poseStack, buffer, light, overlay);
        poseStack.popPose();
        // Red flag banner.
        poseStack.pushPose();
        poseStack.translate(0.82D, 1.18D, 0.48D);
        poseStack.scale(0.30F, 0.22F, 0.04F);
        dispatcher.renderSingleBlock(Blocks.RED_CONCRETE.defaultBlockState(), poseStack, buffer, light, overlay);
        poseStack.popPose();
    }
}
