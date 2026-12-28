package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.passenger.SeatBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;

/**
 * Draws the traveller sitting on a passenger seat.
 *
 * <p>The villager is rendered by the seat's block entity, so it lives in the same coordinate space as the seat and
 * therefore moves with the structure natively — no entity, no follow logic, no lag, and nothing that can be killed.</p>
 */
public class SeatBlockEntityRenderer implements BlockEntityRenderer<SeatBlockEntity> {

    private static final VillagerData PLAINS_VILLAGER_DATA = new VillagerData(
            VillagerType.PLAINS, VillagerProfession.NONE, 1);
    private static final VillagerData FLETCHER_VILLAGER_DATA = new VillagerData(
            VillagerType.PLAINS, VillagerProfession.FLETCHER, 1);
    private Villager dummy;

    public SeatBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(SeatBlockEntity seat, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        int outfit = seat.outfit();
        if (outfit <= 0 || !VTClientConfig.renderStructureVillagers()) {
            return;
        }
        var level = seat.getLevel();
        if (level == null) {
            return;
        }
        if (dummy == null) {
            dummy = EntityType.VILLAGER.create(level);
            if (dummy == null) {
                return;
            }
            dummy.setNoAi(true);
            dummy.setSilent(true);
            dummy.setInvulnerable(true);
        }
        dummy.setYRot(0.0F);
        dummy.setYHeadRot(0.0F);
        dummy.yBodyRot = 0.0F;
        dummy.yHeadRotO = 0.0F;
        dummy.yBodyRotO = 0.0F;
        dummy.setVillagerData(outfit == 2 ? FLETCHER_VILLAGER_DATA : PLAINS_VILLAGER_DATA);

        pose.pushPose();
        pose.translate(0.5D, 0.05D, 0.5D);
        Minecraft.getInstance().getEntityRenderDispatcher().render(dummy, 0.0D, 0.0D, 0.0D,
                0.0F, partialTick, pose, buffers, packedLight);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
