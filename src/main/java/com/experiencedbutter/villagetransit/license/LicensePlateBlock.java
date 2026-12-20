package com.experiencedbutter.villagetransit.license;

import com.experiencedbutter.villagetransit.WrenchPickupBlock;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A 16-colour license plate: a wall-mounted plate shaped like the Create: Simulated (Aeronautics)
 * nameplate, used as the structure owner marker of v0.4.
 *
 * <p>The model is the nameplate single-plate model (front faces {@code FACING}, back rests against
 * the opposite neighbour). Placing the block binds it to the placing player's UUID; breaking it
 * drops the plate item itself (loot table) and sneak-wrenching returns it like our other blocks.</p>
 */
public class LicensePlateBlock extends BaseEntityBlock implements WrenchPickupBlock {

    public static final MapCodec<LicensePlateBlock> CODEC = simpleCodec(LicensePlateBlock::new);

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    // Nameplate model: 16 x 10 x 4 pixel plate sitting on the edge opposite to FACING (back towards the wall).
    private static final VoxelShape SHAPE_NORTH = Shapes.box(0.0D, 3.0D / 16.0D, 12.0D / 16.0D,
            1.0D, 13.0D / 16.0D, 1.0D);
    private static final VoxelShape SHAPE_SOUTH = Shapes.box(0.0D, 3.0D / 16.0D, 0.0D,
            1.0D, 13.0D / 16.0D, 4.0D / 16.0D);
    private static final VoxelShape SHAPE_EAST = Shapes.box(0.0D, 3.0D / 16.0D, 0.0D,
            4.0D / 16.0D, 13.0D / 16.0D, 1.0D);
    private static final VoxelShape SHAPE_WEST = Shapes.box(12.0D / 16.0D, 3.0D / 16.0D, 0.0D,
            1.0D, 13.0D / 16.0D, 1.0D);

    private final DyeColor dyeColor;

    public LicensePlateBlock(Properties properties, DyeColor dyeColor) {
        super(properties);
        this.dyeColor = dyeColor == null ? DyeColor.WHITE : dyeColor;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    /** Used by {@link #CODEC}; the registered blocks always use the two-argument constructor. */
    public LicensePlateBlock(Properties properties) {
        this(properties, DyeColor.WHITE);
    }

    public DyeColor dyeColor() {
        return dyeColor;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clickedFace = context.getClickedFace();
        Direction facing;
        if (clickedFace.getAxis().isHorizontal()) {
            // The clicked face is the wall surface: the plate sits next to it and looks outwards.
            facing = clickedFace;
        } else {
            // Placed on a floor or ceiling: face the player so the plate is readable.
            facing = context.getHorizontalDirection().getOpposite();
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LicensePlateBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof LicensePlateBlockEntity plate) {
            plate.setOwner(player.getUUID(), player.getGameProfile().getName());
        }
    }
}
