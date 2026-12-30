package com.branrod.crossednomad.marking;

import com.branrod.crossednomad.registry.ModBlocks;
import com.mojang.serialization.MapCodec;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

/**
 * A player head on an improvised stake, two blocks tall. The lower half holds the head's owner and
 * all the drops, so losing either half gives exactly one set.
 */
public final class HeadStakeBlock extends BlockWithEntity {
	public static final MapCodec<HeadStakeBlock> CODEC = createCodec(HeadStakeBlock::new);
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = Properties.DOUBLE_BLOCK_HALF;
	public static final EnumProperty<Style> STYLE = EnumProperty.of("style", Style.class);
	private static final VoxelShape LOWER_SHAPE = Block.createCuboidShape(6.0D, 0.0D, 6.0D, 10.0D, 16.0D, 10.0D);
	private static final VoxelShape UPPER_SHAPE = Block.createCuboidShape(3.5D, 0.0D, 3.5D, 12.5D, 11.0D, 12.5D);

	public enum Style implements StringIdentifiable {
		FRESH("fresh"),
		OLD("old");

		private final String name;

		Style(String name) {
			this.name = name;
		}

		@Override
		public String asString() {
			return this.name;
		}
	}

	public HeadStakeBlock(Settings settings) {
		super(settings);
		this.setDefaultState(this.getStateManager().getDefaultState()
				.with(FACING, Direction.SOUTH).with(HALF, DoubleBlockHalf.LOWER).with(STYLE, Style.FRESH));
	}

	/** Plants a stake, or returns false when there is no room or no firm ground. */
	public static boolean plant(ServerWorld world, BlockPos pos, Direction facing, Style style, ProfileComponent owner) {
		BlockState lower = ModBlocks.HEAD_STAKE.getDefaultState().with(FACING, facing).with(STYLE, style);
		if (!hasRoom(world, pos)) {
			return false;
		}
		// The first half must not update its neighbours yet, or it would notice the missing one.
		world.setBlockState(pos, lower, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
		world.setBlockState(pos.up(), lower.with(HALF, DoubleBlockHalf.UPPER), Block.NOTIFY_ALL);
		if (world.getBlockEntity(pos) instanceof HeadStakeBlockEntity stake) {
			stake.setOwner(owner);
		}
		world.updateNeighbors(pos, ModBlocks.HEAD_STAKE);
		return true;
	}

	public static boolean hasRoom(ServerWorld world, BlockPos pos) {
		return !world.isOutOfHeightLimit(pos.up()) && isFree(world, pos) && isFree(world, pos.up())
				&& ModBlocks.HEAD_STAKE.getDefaultState().canPlaceAt(world, pos);
	}

	private static boolean isFree(ServerWorld world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.isReplaceable() && state.getFluidState().isEmpty();
	}

	@Override
	protected MapCodec<? extends BlockWithEntity> getCodec() {
		return CODEC;
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF, STYLE);
	}

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return state.get(HALF) == DoubleBlockHalf.LOWER ? new HeadStakeBlockEntity(pos, state) : null;
	}

	@Override
	protected BlockRenderType getRenderType(BlockState state) {
		return BlockRenderType.MODEL;
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return state.get(HALF) == DoubleBlockHalf.LOWER ? LOWER_SHAPE : UPPER_SHAPE;
	}

	/** Without this vanilla leads every walk right through it, nobody can go that way, and they stand still. */
	@Override
	protected boolean canPathfindThrough(BlockState state, net.minecraft.entity.ai.pathing.NavigationType type) { return false; }

	@Override
	protected boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
		return state.get(HALF) == DoubleBlockHalf.UPPER
				|| world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP);
	}

	private static boolean stands(BlockState state, WorldView world, BlockPos pos) {
		DoubleBlockHalf half = state.get(HALF);
		BlockState other = world.getBlockState(half == DoubleBlockHalf.LOWER ? pos.up() : pos.down());
		return other.isOf(state.getBlock()) && other.get(HALF) != half && state.canPlaceAt(world, pos);
	}

	@Override
	protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState,
			WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		return direction.getAxis().isVertical() && !stands(state, world, pos) ? Blocks.AIR.getDefaultState() : state;
	}

	/** Pistons remove blocks without a shape update, so the other half has to notice here. */
	@Override
	protected void neighborUpdate(BlockState state, World world, BlockPos pos, Block sourceBlock, BlockPos sourcePos,
			boolean notify) {
		if (!world.isClient && !stands(state, world, pos)) {
			world.breakBlock(pos, true);
		}
	}

	@Override
	public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		// As with doors: a creative player who hits the top must not make the bottom drop.
		if (!world.isClient && player.isCreative() && state.get(HALF) == DoubleBlockHalf.UPPER
				&& world.getBlockState(pos.down()).isOf(this)) {
			world.setBlockState(pos.down(), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
		}
		return super.onBreak(world, pos, state, player);
	}

	@Override
	protected BlockState rotate(BlockState state, BlockRotation rotation) {
		return state.with(FACING, rotation.rotate(state.get(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, BlockMirror mirror) {
		return state.rotate(mirror.getRotation(state.get(FACING)));
	}
}
