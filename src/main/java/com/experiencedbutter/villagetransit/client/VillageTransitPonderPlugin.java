package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.registry.ModBlocks;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** Four short ponder scenes, one per block, registered under this mod's own ponder category. */
public class VillageTransitPonderPlugin implements PonderPlugin {

    private static final BlockPos SCENE_BLOCK_POS = new BlockPos(2, 1, 2);

    public static void register() {
        PonderIndex.addPlugin(new VillageTransitPonderPlugin());
    }

    @Override
    public String getModId() {
        return "create_village_transit";
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(ModBlocks.VILLAGE_STATION.getId())
                .addStoryBoard("village_station", VillageTransitPonderPlugin::villageStation);
        helper.forComponents(ModBlocks.PLATFORM_LAMP.getId())
                .addStoryBoard("platform_lamp", VillageTransitPonderPlugin::platformLamp);
        helper.forComponents(ModBlocks.TRADE_STATION.getId())
                .addStoryBoard("trade_station", VillageTransitPonderPlugin::tradeStation);
    }

    private static void villageStation(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("village_station", "Village Station");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);
        showSceneBlock(scene, util, ModBlocks.VILLAGE_STATION.get().defaultBlockState());
        scene.idle(20);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.village_station.text_1")
                .attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.village_station.text_2")
                .attachKeyFrame();
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void platformLamp(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("platform_lamp", "Platform Lamp");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);
        showSceneBlock(scene, util, ModBlocks.PLATFORM_LAMP.get().defaultBlockState());
        scene.idle(20);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.platform_lamp.text_1")
                .attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.platform_lamp.text_2")
                .attachKeyFrame();
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void passengerSeat(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("passenger_seat", "Passenger Seat");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);
        showSceneBlock(scene, util, ModBlocks.VILLAGE_STATION.get().defaultBlockState());
        scene.idle(20);
        scene.overlay().showText(80)
                .text("On a train the seat carries one traveller; occupied seats cannot be used by players.")
                .attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(80)
                .text("Sneak and use a seat to read who is sitting there.")
                .attachKeyFrame();
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void tradeStation(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("trade_station", "Trade Station");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(10);
        showSceneBlock(scene, util, ModBlocks.TRADE_STATION.get().defaultBlockState());
        scene.idle(20);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.trade_station.text_1")
                .attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(80)
                .text("create_village_transit.ponder.trade_station.text_2")
                .attachKeyFrame();
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void showSceneBlock(SceneBuilder scene, SceneBuildingUtil util,
                                       net.minecraft.world.level.block.state.BlockState state) {
        scene.world().setBlock(SCENE_BLOCK_POS, state, false);
        scene.world().showSection(util.select().position(SCENE_BLOCK_POS.getX(), SCENE_BLOCK_POS.getY(),
                SCENE_BLOCK_POS.getZ()), Direction.NORTH);
    }
}
