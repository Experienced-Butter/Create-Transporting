package com.experiencedbutter.villagetransit.food;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Food shelf: a depot-like block that holds one non-stackable food portion. World behaviour: place/take. */
public class FoodShelfBlock extends BaseEntityBlock implements com.simibubi.create.content.equipment.wrench.IWrenchable {

    public static final MapCodec<FoodShelfBlock> CODEC = simpleCodec(FoodShelfBlock::new);

    public FoodShelfBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }
    /** Create wrench (sneak + right click) picks the shelf up together with the food resting on it. */
    @Override
    public net.minecraft.world.InteractionResult onSneakWrenched(BlockState state,
            net.minecraft.world.item.context.UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (!level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf && !shelf.held().isEmpty()) {
                Block.popResource(level, pos, shelf.held().copyWithCount(1));
                shelf.setHeld(ItemStack.EMPTY);
            }
            if (player == null || !player.getAbilities().instabuild) {
                Block.popResource(level, pos, new ItemStack(
                        com.experiencedbutter.villagetransit.registry.ModItems.FOOD_SHELF.get()));
            }
            level.removeBlock(pos, false);
        }
        com.simibubi.create.content.equipment.wrench.IWrenchable.playRemoveSound(level, pos);
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf && !shelf.held().isEmpty()) {
            Block.popResource(level, pos, shelf.held().copyWithCount(1));
            shelf.setHeld(ItemStack.EMPTY);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FoodShelfBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf) || level.isClientSide) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ItemStack held = shelf.held();
        if (!held.isEmpty()) {
            if (player.isShiftKeyDown() && stack.isEmpty()) {
                player.getInventory().placeItemBackInInventory(held.copy());
                com.experiencedbutter.villagetransit.util.CateringLog.conversion("shelf take: "
                        + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()));
                shelf.setHeld(ItemStack.EMPTY);
                if (level instanceof net.minecraft.server.level.ServerLevel serverLevel && shelf.structureId() != null) {
                    com.experiencedbutter.villagetransit.food.FoodDispensing.refillStructureShelf(
                            serverLevel, shelf.structureId(), shelf);
                }
                return ItemInteractionResult.CONSUME;
            }
            // Eating from the shelf is a vehicle feature; in the world the shelf behaves like a plain depot.
            boolean onVehicle = shelf.structureId() != null || !(level instanceof net.minecraft.server.level.ServerLevel);
            FoodProfile profile = onVehicle && hit.getDirection() == net.minecraft.core.Direction.UP
                    ? FoodRegistry.profile(held) : null;
            if (profile != null && FoodRules.canEat(player.getFoodData().getFoodLevel(), 20, profile.canAlwaysEat())) {
                FoodEating.eat(player, profile, held);
                com.experiencedbutter.villagetransit.util.CateringLog.conversion("player eat: "
                        + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()) + " (shelf)");
                ItemStack container = FoodEating.containerOf(profile);
                if (!container.isEmpty()) {
                    boolean stored = false;
                    if (level instanceof net.minecraft.server.level.ServerLevel serverLevel && shelf.structureId() != null) {
                        stored = ContainerReturn.offer(serverLevel, shelf.structureId(), container);
                    }
                    if (!stored && !player.getInventory().add(container)) {
                        Block.popResource(level, pos, container);
                    }
                }
                shelf.setHeld(ItemStack.EMPTY);
                if (level instanceof net.minecraft.server.level.ServerLevel serverLevel && shelf.structureId() != null) {
                    com.experiencedbutter.villagetransit.food.FoodDispensing.refillStructureShelf(
                            serverLevel, shelf.structureId(), shelf);
                }
                return ItemInteractionResult.CONSUME;
            }
            if (onVehicle) {
                player.displayClientMessage(Component.translatable("message.create_village_transit.food_full"), true);
                return ItemInteractionResult.CONSUME;
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (FoodRegistry.isSupportedFood(stack)) {
            ItemStack placed = stack.copyWithCount(1);
            com.experiencedbutter.villagetransit.util.CateringLog.conversion("shelf put: "
                    + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(placed.getItem()));
            shelf.setHeld(placed);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            return ItemInteractionResult.CONSUME;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}