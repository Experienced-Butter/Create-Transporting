package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.config.VTConfig;
import com.experiencedbutter.villagetransit.util.CateringLog;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

    private static void dropHeldFood(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf) {
            ItemStack held = shelf.held();
            if (!held.isEmpty()) {
                shelf.setHeld(ItemStack.EMPTY);
                Block.popResource(level, pos, held.copy());
            }
        }
    }

    /** Create wrench (sneak + right click) picks the shelf up together with the food resting on it. */
    @Override
    public net.minecraft.world.InteractionResult onSneakWrenched(BlockState state,
            net.minecraft.world.item.context.UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (!level.isClientSide) {
            ItemStack held = level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf
                    ? shelf.held().copy() : ItemStack.EMPTY;
            if (!level.removeBlock(pos, false)) {
                return InteractionResult.FAIL;
            }
            if (!held.isEmpty()) {
                Block.popResource(level, pos, held);
            }
            if (player == null || !player.getAbilities().instabuild) {
                Block.popResource(level, pos, new ItemStack(
                        com.experiencedbutter.villagetransit.registry.ModItems.FOOD_SHELF.get()));
            }
        }
        com.simibubi.create.content.equipment.wrench.IWrenchable.playRemoveSound(level, pos);
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.getAbilities().instabuild) {
            dropHeldFood(level, pos);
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
        InteractResult result = interact(level, pos, player, stack, hit);
        if (result == InteractResult.PASS) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return level.isClientSide ? ItemInteractionResult.SUCCESS : ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        InteractResult result = interact(level, pos, player, ItemStack.EMPTY, hit);
        if (result == InteractResult.PASS) {
            return InteractionResult.PASS;
        }
        return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
    }

    private enum InteractResult { CONSUME, PASS }

    /**
     * Only the top face is a shelf interaction; side/bottom faces behave like a normal block, and sneaking on
     * the top face lets vanilla place blocks above the shelf (like Create's depot).
     */
    private InteractResult interact(Level level, BlockPos pos, Player player, ItemStack stack, BlockHitResult hit) {
        if (hit.getDirection() != net.minecraft.core.Direction.UP) {
            return InteractResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            return InteractResult.PASS;
        }
        if (level.isClientSide) {
            return InteractResult.CONSUME;
        }
        if (!(level.getBlockEntity(pos) instanceof FoodShelfBlockEntity shelf)) {
            return InteractResult.PASS;
        }
        boolean emptyHand = stack.isEmpty();
        if (!emptyHand && !FoodRegistry.isSupportedFood(stack)) {
            // non-food item on the shelf's top face: refuse instead of letting vanilla place a block above
            return InteractResult.CONSUME;
        }
        boolean onVehicle = shelf.structureId() != null;
        ItemStack held = shelf.held();
        if (onVehicle) {
            if (emptyHand) {
                if (held.isEmpty()) {
                    return InteractResult.CONSUME;
                }
                FoodProfile profile = FoodRegistry.profile(held);
                if (profile == null) {
                    return InteractResult.CONSUME;
                }
                if (!FoodRules.canEat(player.getFoodData().getFoodLevel(), 20, profile.canAlwaysEat())) {
                    player.displayClientMessage(Component.translatable("message.create_village_transit.food_full"), true);
                    return InteractResult.CONSUME;
                }
                // Effect and inventory hooks can re-enter the shelf: detach the portion first.
                shelf.consumePortion();
                FoodEating.eat(player, profile, held.copyWithCount(1));
                if (VTConfig.debugLogCateringConversion()) {
                    CateringLog.conversion("player eat: " + itemId(held) + " (shelf)");
                }
                ItemStack container = FoodEating.containerOf(profile);
                if (!container.isEmpty()) {
                    boolean stored = false;
                    if (level instanceof net.minecraft.server.level.ServerLevel serverLevel && shelf.structureId() != null) {
                        stored = ContainerReturn.offer(serverLevel, shelf.structureId(), container);
                    }
                    if (!stored) {
                        player.getInventory().add(container);
                        if (!container.isEmpty()) {
                            Block.popResource(level, pos, container.copy());
                        }
                    }
                }
                if (level instanceof net.minecraft.server.level.ServerLevel serverLevel && shelf.structureId() != null) {
                    FoodDispensing.refillStructureShelf(serverLevel, shelf.structureId(), shelf);
                }
                return InteractResult.CONSUME;
            }
            // holding a supported food on a structure shelf: place only when empty
            if (!held.isEmpty()) {
                return InteractResult.CONSUME;
            }
            placeFood(shelf, player, stack);
            return InteractResult.CONSUME;
        }
        // World shelf (depot behaviour): top-face click takes the existing portion back first, then places from hand.
        if (!held.isEmpty()) {
            shelf.setHeld(ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(held.copy());
            if (VTConfig.debugLogCateringConversion()) {
                CateringLog.conversion("shelf take: " + itemId(held));
            }
        }
        if (!emptyHand && !stack.isEmpty() && shelf.held().isEmpty()) {
            placeFood(shelf, player, stack);
        }
        return InteractResult.CONSUME;
    }

    private static void placeFood(FoodShelfBlockEntity shelf, Player player, ItemStack stack) {
        ItemStack placed = stack.copyWithCount(1);
        if (VTConfig.debugLogCateringConversion()) {
            CateringLog.conversion("shelf put: " + itemId(placed));
        }
        shelf.setHeld(placed);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
    }

    private static String itemId(ItemStack stack) {
        return stack == null || stack.isEmpty() ? "-"
                : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
}
