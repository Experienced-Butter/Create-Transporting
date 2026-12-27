package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlock;
import com.experiencedbutter.villagetransit.freight.box.ReceivingBoxBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.logistics.packagePort.postbox.PostboxBlock;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * Renders Create's own postbox flag model at the same position/orientation as Create's
 * PostboxRenderer, raising it while the receiving box holds outbound packages.
 */
public class ReceivingBoxFlagRenderer implements BlockEntityRenderer<ReceivingBoxBlockEntity> {

    public ReceivingBoxFlagRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ReceivingBoxBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        var facing = be.getBlockState().getValue(ReceivingBoxBlock.FACING);
        var createState = AllBlocks.PACKAGE_POSTBOXES.get(net.minecraft.world.item.DyeColor.WHITE).get().defaultBlockState()
                .setValue(PostboxBlock.FACING, facing)
                .setValue(PostboxBlock.OPEN, false);
        var flag = CachedBuffers.partial(AllPartialModels.POSTBOX_FLAG, createState);
        flag.light(light).overlay(overlay);
        flag.rotateCentered((float) Math.toRadians(180.0 - facing.toYRot()), Axis.YP);
        float progress = be.hasOutboundPackages() ? 1.0F : 0.0F;
        // Same transform as Create's PostboxRenderer.transformFlag.
        flag.translate(0.0F, 0.625F, 0.125F);
        flag.rotateXDegrees(-progress * 90.0F);
        flag.translateBack(0.0F, 0.625F, 0.125F);
        flag.renderInto(poseStack, buffer.getBuffer(RenderType.cutout()));
    }
}
