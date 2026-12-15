package com.experiencedbutter.villagetransit.food;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Food dispenser: a recoloured Create postbox that stores non-stackable supported foods. */
public class FoodDispenserBlock extends BaseEntityBlock implements com.simibubi.create.content.equipment.wrench.IWrenchable {

    public static final MapCodec<FoodDispenserBlock> CODEC = simpleCodec(FoodDispenserBlock::new);

    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

    private final DyeColor color;

    public FoodDispenserBlock(Properties properties, DyeColor color) {
        super(properties);
        this.color = color;
    }

    public FoodDispenserBlock(Properties properties) {
        this(properties, DyeColor.WHITE);
    }

    public DyeColor color() {
        return color;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FoodDispenserBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // Sneaking with a block item keeps vanilla block placement above the dispenser.
        if (player.isShiftKeyDown() && stack.getItem() instanceof net.minecraft.world.item.BlockItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!stack.isEmpty() && FoodRegistry.isSupportedFood(stack)) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof FoodDispenserBlockEntity dispenser && dispenser.accept(stack)) {
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
            }
            return ItemInteractionResult.CONSUME;
        }
        // Empty hand or any other held item (including the dispenser item): hand over to vanilla's
        // useWithoutItem path, which opens the GUI just like Create's postbox block does.
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                                  Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof FoodDispenserBlockEntity)) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        openMenu(player, pos);
        return net.minecraft.world.InteractionResult.SUCCESS;
    }
    private static void openMenu(Player player, BlockPos pos) {
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                (id, inventory, p) -> new FoodDispenserMenu(id, inventory, pos),
                net.minecraft.network.chat.Component.translatable("container.create_village_transit.food_dispenser")),
                buffer -> buffer.writeBlockPos(pos));
    }
    private static void dropContents(Level level, BlockPos pos, FoodDispenserBlockEntity dispenser) {
        for (int i = 0; i < dispenser.items().size(); i++) {
            ItemStack stack = dispenser.removeOne(i);
            if (!stack.isEmpty()) {
                net.minecraft.world.level.block.Block.popResource(level, pos, stack);
            }
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof FoodDispenserBlockEntity dispenser) {
            for (int i = 0; i < dispenser.items().size(); i++) {
                ItemStack stack = dispenser.removeOne(i);
                if (!stack.isEmpty()) {
                    net.minecraft.world.level.block.Block.popResource(level, pos, stack);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public net.minecraft.world.InteractionResult onSneakWrenched(BlockState state,
            net.minecraft.world.item.context.UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (!level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof FoodDispenserBlockEntity dispenser) {
                dropContents(level, pos, dispenser);
            }
            if (player == null || !player.getAbilities().instabuild) {
                net.minecraft.world.level.block.Block.popResource(level, pos,
                        new ItemStack(state.getBlock().asItem()));
            }
            level.removeBlock(pos, false);
        }
        com.simibubi.create.content.equipment.wrench.IWrenchable.playRemoveSound(level, pos);
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

}
