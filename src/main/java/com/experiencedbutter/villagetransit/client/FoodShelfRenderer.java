package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.food.FoodShelfBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the food resting on a food shelf using Create's depot item transform (flat items lie flat).
 * Unlike Create's belt/depot renderer, the shelf does not apply Create's {@code upright_on_belt} tag to 2D
 * sprites (honey bottle, potions, ...): only real 3D item models may stand upright, flat sprites stay flat.
 */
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
        Minecraft minecraft = Minecraft.getInstance();
        ItemRenderer itemRenderer = minecraft.getItemRenderer();
        BakedModel model = itemRenderer.getModel(stack, null, null, 0);
        boolean isGui3d = model.isGui3d();
        // Only genuine 3D models may use Create's upright rendering; 2D sprites always lie flat.
        boolean upright = isGui3d && com.simibubi.create.content.kinetics.belt.BeltHelper.isItemUpright(stack);
        int count = Mth.log2(stack.getCount()) / 2;

        pose.pushPose();
        pose.translate(0.5D, 0.9375D, 0.5D);
        if (upright) {
            var pos = shelf.getBlockPos();
            double centerX = pos.getX() + 0.5D;
            double centerZ = pos.getZ() + 0.5D;
            Vec3 cameraPos = minecraft.gameRenderer.getMainCamera().getPosition();
            float facing = (float) (Mth.atan2(centerX - cameraPos.x, centerZ - cameraPos.z) + Math.PI);
            pose.mulPose(Axis.YP.rotation(facing));
            pose.translate(0.0D, 0.09375D, -0.0625D);
        }
        for (int i = 0; i <= count; i++) {
            pose.pushPose();
            // Shelf always holds a single portion (count == 0), so no per-copy random offset is needed.
            pose.scale(0.5F, 0.5F, 0.5F);
            if (!isGui3d) {
                pose.translate(0.0D, -0.1875D, 0.0D);
                pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            }
            itemRenderer.render(stack, ItemDisplayContext.FIXED, false, pose, buffers, packedLight, packedOverlay, model);
            pose.popPose();
            // No next copy to position on a normal single-portion shelf or after the final copy.
            if (i == count) {
                break;
            }
            if (!upright) {
                if (!isGui3d) {
                    pose.mulPose(Axis.YP.rotationDegrees(10.0F));
                }
                pose.translate(0.0D, isGui3d ? 0.015625D : 0.0625D, 0.0D);
            } else {
                pose.translate(0.0D, 0.0D, -0.0625D);
            }
        }
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
