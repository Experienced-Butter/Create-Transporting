package com.experiencedbutter.villagetransit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws travellers seated on physical structures.
 *
 * <p>Rendering happens entirely on the client from {@link ClientSeatCache}, which the server fills with world
 * positions. That is the only way to keep passengers glued to a structure the player is dragging: real entities
 * always trail the server pose, a client-side pass uses the same pose the hull is drawn with.</p>
 */
@EventBusSubscriber(modid = "create_village_transit", value = Dist.CLIENT)
public final class StructureSeatRenderer {

    private StructureSeatRenderer() {
    }

    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        ClientSeatCache.tick();
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        // Superseded by SeatBlockEntityRenderer, which draws inside the seat's own coordinate space.
        if (true) {
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (!VTClientConfig.renderStructureVillagers()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null) {
            return;
        }
        var seats = ClientSeatCache.seats();
        if (seats.isEmpty()) {
            return;
        }
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = minecraft.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var seat : seats) {
            var pos = seat.pos();
            var smooth = seat.smooth();
            Villager villager = EntityType.VILLAGER.create(level);
            if (villager == null) {
                continue;
            }
            villager.setPos(smooth.x, smooth.y, smooth.z);
            villager.setYRot(0.0F);
            villager.setYHeadRot(0.0F);
            villager.yBodyRot = 0.0F;
            villager.yHeadRotO = 0.0F;
            villager.yBodyRotO = 0.0F;
            villager.setNoAi(true);
            villager.setInvisible(false);
            int light = LevelRenderer.getLightColor(level, pos);
            pose.pushPose();
            minecraft.getEntityRenderDispatcher().render(villager,
                    smooth.x - camera.x,
                    smooth.y - camera.y,
                    smooth.z - camera.z,
                    0.0F, partial, pose, buffers, light);
            pose.popPose();
        }
        buffers.endBatch();
    }
}
