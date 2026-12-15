package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.mojang.math.Axis;

/** Draws the food resting on a food shelf (single non-stackable item on top). */
public class FoodShelfRenderer implements BlockEntityRenderer<FoodShelfBlockEntity> {

    public FoodShelfRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(FoodShelfBlockEntity shelf, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        ItemStack stack = shelf.held();
        if (stack.isEmpty()) {
            return;
        }
        // Reuse Create's own depot item transform so flat items (bread etc.) lie flat on the shelf
        // exactly like they do on a depot.
        pose.pushPose();
        pose.translate(0.5D, 0.9375D, 0.5D);
        com.simibubi.create.content.logistics.depot.DepotRenderer.renderItem(pose, buffers, packedLight, packedOverlay,
                stack, 0, new java.util.Random(0L), net.minecraft.world.phys.Vec3.atCenterOf(shelf.getBlockPos()), false);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}