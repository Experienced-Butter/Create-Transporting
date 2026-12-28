package com.experiencedbutter.villagetransit.passenger;

import com.experiencedbutter.villagetransit.data.TrainManifest;
import com.experiencedbutter.villagetransit.data.VillageTransitData;
import com.experiencedbutter.villagetransit.registry.ModBlocks;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A Create seat that can also carry one traveller while it is assembled onto a contraption.
 *
 * <p>The world behaviour is exactly Create's seat. Dyeing stays inside the passenger seat family so
 * the block identity (and the traveller it may carry) is never lost.</p>
 */
public class PassengerSeatBlock extends SeatBlock implements EntityBlock {

    private static final long OUTFIT_REFRESH_TICKS = 20L;

    public PassengerSeatBlock(Properties properties, DyeColor color) {
        super(properties, color);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SeatBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (tickLevel, pos, tickState, blockEntity) -> {
            if (blockEntity instanceof SeatBlockEntity seat && tickLevel.getGameTime() % OUTFIT_REFRESH_TICKS == 0L) {
                seat.refreshOutfit();
            }
        };
    }

    /** Prefer the clicked position; a plot can expose a different block entity position. */
    private static ItemStack findOccupant(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof SeatBlockEntity seat)) {
            return null;
        }
        var structure = seat.structureId();
        if (structure == null) {
            return null;
        }
        var manifest = VillageTransitData.get(level.getServer()).peekManifest(structure);
        if (manifest == null) {
            return null;
        }
        var seats = manifest.seats();
        var key = new TrainManifest.SeatKey(0, pos.immutable(), TrainManifest.SeatKey.KIND_SUB_LEVEL);
        ItemStack occupant = seats.get(key);
        if (occupant != null) {
            return occupant;
        }
        BlockPos local = seat.getBlockPos();
        return key.local().equals(local) ? null
                : seats.get(new TrainManifest.SeatKey(0, local, TrainManifest.SeatKey.KIND_SUB_LEVEL));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            ItemStack occupant = findOccupant(serverLevel, pos);
            if (occupant != null && Travellers.isTraveller(occupant)) {
                player.displayClientMessage(Component.translatable("message.create_village_transit.seat_occupied"), true);
                player.sendSystemMessage(TravellerInfo.describe(Travellers.data(occupant)));
                return ItemInteractionResult.SUCCESS;
            }
        }
        DyeColor color = DyeColor.getColor(stack);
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
