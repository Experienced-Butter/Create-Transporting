package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.network.DispenserTargetRequestPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Food dispenser item: mirrors Create's {@code PackagePortItem} — when the dispenser block is placed, the
 * server asks the placing client to finish the postbox-style target selection (client sends the target).
 */
public class FoodDispenserItem extends BlockItem {

    public FoodDispenserItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack,
                                                 BlockState state) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(serverPlayer, new DispenserTargetRequestPayload(pos));
        }
        return super.updateCustomBlockEntityTag(pos, level, player, stack, state);
    }
}