package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A Create seat that can also carry one traveller while it is assembled onto a contraption.
 *
 * <p>The world behaviour is exactly Create's seat. Dyeing stays inside the passenger seat family so
 * the block identity (and the traveller it may carry) is never lost.</p>
 */
public class PassengerSeatBlock extends SeatBlock implements net.minecraft.world.level.block.EntityBlock {

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos pos, BlockState state) {
        return new SeatBlockEntity(pos, state);
    }

    @Override
    public <T extends net.minecraft.world.level.block.entity.BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            net.minecraft.world.level.Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (tickLevel, pos, tickState, blockEntity) -> {
            if (blockEntity instanceof SeatBlockEntity seat && tickLevel.getGameTime() % 20L == 0L) {
                seat.refreshOutfit();
            }
        };
    }

    public PassengerSeatBlock(Properties properties, DyeColor color) {
        super(properties, color);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!level.isClientSide && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            var seatEntity = level.getBlockEntity(pos) instanceof SeatBlockEntity seat ? seat : null;
            var structure = seatEntity == null ? null : seatEntity.structureId();
            if (structure != null) {
                var manifest = com.experiencedbutter.villagetransit.data.VillageTransitData
                        .get(serverLevel.getServer()).peekManifest(structure);
                if (manifest != null) {
                    var key = new com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey(0,
                            pos.immutable(), com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey.KIND_SUB_LEVEL);
                    var occupant = manifest.seats().get(key);
                    if (occupant == null && seatEntity != null) {
                        occupant = manifest.seats().get(new com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey(
                                0, seatEntity.getBlockPos(),
                                com.experiencedbutter.villagetransit.data.TrainManifest.SeatKey.KIND_SUB_LEVEL));
                    }
                    if (occupant != null && com.experiencedbutter.villagetransit.passenger.Travellers.isTraveller(occupant)) {
                        player.displayClientMessage(net.minecraft.network.chat.Component
                                .translatable("message.create_village_transit.seat_occupied"), true);
                        player.sendSystemMessage(com.experiencedbutter.villagetransit.passenger.TravellerInfo
                                .describe(com.experiencedbutter.villagetransit.passenger.Travellers.data(occupant)));
                        return ItemInteractionResult.SUCCESS;
                    }
                }
            }
        }        DyeColor color = DyeColor.getColor(stack);
        if (color != null && color != this.getColor()) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            BlockState newState = ModBlocks.getPassengerSeat(color).get().defaultBlockState()
                    .setValue(ProperWaterloggedBlock.WATERLOGGED, state.getValue(ProperWaterloggedBlock.WATERLOGGED));
            level.setBlockAndUpdate(pos, newState);
            return ItemInteractionResult.SUCCESS;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }
}
