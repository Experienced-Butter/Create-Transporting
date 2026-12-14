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
        pose.pushPose();
        pose.translate(0.5D, 0.9D, 0.5D);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
        pose.scale(0.5F, 0.5F, 0.5F);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.GROUND,
                packedLight, packedOverlay, pose, buffers, shelf.getLevel(), 0);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}