package com.experiencedbutter.villagetransit.mixin;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.passenger.PassengerSeatBlock;
import com.experiencedbutter.villagetransit.passenger.SeatInspectMenu;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create lets players sit on any contraption seat without asking the block, so the only place to
 * enforce seat rules is this method.
 *
 * <ul>
 *   <li>sneak + use on a seat holding a traveller opens the read-only traveller view,</li>
 *   <li>plain use on such a seat is refused (config `seat.blockPlayerSeatWhenOccupied`),</li>
 *   <li>seats occupied by another player are left to Create's own logic.</li>
 * </ul>
 *
 * <p>This is the single mixin of the mod and it only reacts to our own seats.</p>
 */
@Mixin(AbstractContraptionEntity.class)
public abstract class AbstractContraptionEntityMixin {

    @Inject(method = "handlePlayerInteraction", at = @At("HEAD"), cancellable = true)
    private void vt$seatRules(Player player, BlockPos localPos, Direction side,
                              InteractionHand hand, CallbackInfoReturnable<Boolean> cir) {
        AbstractContraptionEntity self = (AbstractContraptionEntity) (Object) this;
        if (!(self instanceof CarriageContraptionEntity carriage)) {
            return;
        }
        Contraption contraption = self.getContraption();
        if (contraption == null) {
            return;
        }
        StructureTemplate.StructureBlockInfo info = contraption.getBlocks().get(localPos);
        if (info != null && info.state().getBlock() instanceof com.experiencedbutter.villagetransit.food.FoodShelfBlock) {
            foodShelfInteraction(player, carriage, contraption, localPos, side, hand, cir);
            return;
        }
        if (info == null || !(info.state().getBlock() instanceof PassengerSeatBlock)) {
            return;
        }

        boolean sneaking = player.isShiftKeyDown();
        if (!sneaking && !VTConfig.get().blockPlayerSeatWhenOccupied) {
            return;
        }
        if (!(self.level() instanceof ServerLevel serverLevel)) {
            // Client side: cancel the "inspect" gesture so the server stays authoritative.
            if (sneaking) {
                cir.setReturnValue(true);
            }
            return;
        }

        ItemStack seatStack = occupant(serverLevel, carriage, localPos);
        if (seatStack == null) {
            return;
        }
        boolean marker = Travellers.isMarker(seatStack);

        if (sneaking) {
            if (marker) {
                player.displayClientMessage(Component.translatable("message.create_village_transit.seat_by_player"), true);
            } else {
                player.openMenu(new SimpleMenuProvider(
                                (id, inventory, p) -> new SeatInspectMenu(id, inventory, seatStack),
                                Component.translatable("screen.create_village_transit.seat")),
                        buffer -> ItemStack.STREAM_CODEC.encode((RegistryFriendlyByteBuf) buffer,
                                seatStack.copyWithCount(1)));
            }
            cir.setReturnValue(true);
            return;
        }

        if (!marker) {
            player.displayClientMessage(Component.translatable("message.create_village_transit.seat_occupied"), true);
            player.sendSystemMessage(com.experiencedbutter.villagetransit.passenger.TravellerInfo
                    .describe(com.experiencedbutter.villagetransit.passenger.Travellers.data(seatStack)));
            cir.setReturnValue(true);
        }
    }

    /** Food shelf on a train: food lives in the train manifest (contraption block entities are not ticked). */
    private void foodShelfInteraction(Player player, CarriageContraptionEntity carriage, Contraption contraption,
                                      BlockPos localPos, Direction side, InteractionHand hand,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (side != Direction.UP || player.isShiftKeyDown()) {
            // only the top face is a shelf interaction; side/bottom and sneaking keep default behaviour
            return;
        }
        if (!(carriage.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        VillageTransitData data = VillageTransitData.get(serverLevel.getServer());
        TrainManifest manifest = data.peekManifest(carriage.trainId);
        TrainManifest.SeatKey key = new TrainManifest.SeatKey(carriage.carriageIndex, localPos.immutable());
        com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage shelfStorage =
                contraption.getStorage() != null
                        && contraption.getStorage().getAllItemStorages().get(localPos.immutable())
                        instanceof com.experiencedbutter.villagetransit.food.FoodShelfMountedStorage mounted
                        ? mounted : null;
        ItemStack food = shelfStorage != null ? shelfStorage.getItem()
                : (manifest == null ? null : manifest.shelves().get(key));
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty() && !com.experiencedbutter.villagetransit.food.FoodRegistry.isSupportedFood(held)) {
            // non-food item on the top face: refuse instead of letting vanilla place a block above
            cir.setReturnValue(true);
            return;
        }
        if (held.isEmpty()) {
            if (food != null && !food.isEmpty()) {
                com.experiencedbutter.villagetransit.food.FoodProfile profile =
                        com.experiencedbutter.villagetransit.food.FoodRegistry.profile(food);
                if (profile == null) {
                    cir.setReturnValue(true);
                    return;
                }
                if (!com.experiencedbutter.villagetransit.food.FoodRules.canEat(
                        player.getFoodData().getFoodLevel(), 20, profile.canAlwaysEat())) {
                    player.displayClientMessage(Component.translatable("message.create_village_transit.food_full"), true);
                    cir.setReturnValue(true);
                    return;
                }
                com.experiencedbutter.villagetransit.food.FoodEating.eat(player, profile, food);
                com.experiencedbutter.villagetransit.util.CateringLog.conversion("player eat: "
                        + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(food.getItem()) + " (train shelf)");
                ItemStack container = com.experiencedbutter.villagetransit.food.FoodEating.containerOf(profile);
                if (!container.isEmpty() && manifest != null) {
                    manifest.pendingContainers().add(container);
                }
                if (shelfStorage != null) {
                    shelfStorage.setItem(ItemStack.EMPTY);
                    com.experiencedbutter.villagetransit.food.FoodDispensing
                            .refillShelfOnTrain(contraption, shelfStorage);
                } else if (manifest != null) {
                    manifest.shelves().remove(key);
                    ItemStack packed = com.experiencedbutter.villagetransit.food.FoodDispensing
                            .takePackagedFromContraption(contraption);
                    if (!packed.isEmpty()) {
                        manifest.shelves().put(key,
                                com.experiencedbutter.villagetransit.food.Packaging.unseal(packed).copyWithCount(1));
                    }
                }
                data.setDirty();
            }
            cir.setReturnValue(true);
            return;
        }
        // holding a supported food: only place onto an empty shelf
        if (food != null && !food.isEmpty()) {
            cir.setReturnValue(true);
            return;
        }
        if (shelfStorage != null) {
            com.experiencedbutter.villagetransit.util.CateringLog.conversion("train shelf put: "
                    + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()));
            shelfStorage.setItem(held.copyWithCount(1));
        } else {
            if (manifest == null) {
                manifest = data.manifest(carriage.trainId);
            }
            manifest.shelves().put(key, held.copyWithCount(1));
        }
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        data.setDirty();
        cir.setReturnValue(true);
    }
    private static ItemStack occupant(ServerLevel level, CarriageContraptionEntity carriage, BlockPos localPos) {
        TrainManifest manifest = VillageTransitData.get(level.getServer()).peekManifest(carriage.trainId);
        if (manifest == null) {
            return null;
        }
        ItemStack stack = manifest.seats().get(new TrainManifest.SeatKey(carriage.carriageIndex, localPos.immutable()));
        return stack == null || stack.isEmpty() ? null : stack;
    }
}
