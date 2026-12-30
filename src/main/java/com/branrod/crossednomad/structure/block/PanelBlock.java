package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

/**
 * One thing that covers two blocks by two. It holds together the way a door does: every quarter needs its two neighbours,
 * so whichever is broken, blown up or replaced, the rest goes with it, and only the lower left one ever drops anything.
 */
public abstract class PanelBlock extends Block {
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
	/** Seen from the front: 0 lower left, 1 lower right, 2 upper left, 3 upper right. */
	public static final IntProperty QUARTER = IntProperty.of("quarter", 0, 3);

	private final VoxelShape[] shapes = new VoxelShape[4];

	/** @param front the shape of one block of it while it looks south */
	protected PanelBlock(Box front, Settings settings) {
		super(settings);
		for (Direction facing : Direction.Type.HORIZONTAL) {
			this.shapes[facing.getHorizontal()] = switch (facing) {
				case WEST -> createCuboidShape(16.0D - front.maxZ, front.minY, front.minX, 16.0D - front.minZ, front.maxY, front.maxX);
				case NORTH -> createCuboidShape(16.0D - front.maxX, front.minY, 16.0D - front.maxZ, 16.0D - front.minX, front.maxY, 16.0D - front.minZ);
				case EAST -> createCuboidShape(front.minZ, front.minY, 16.0D - front.maxX, front.maxZ, front.maxY, 16.0D - front.minX);
				default -> createCuboidShape(front.minX, front.minY, front.minZ, front.maxX, front.maxY, front.maxZ);
			};
		}
		this.setDefaultState(this.getDefaultState().with(FACING, Direction.SOUTH).with(QUARTER, 0));
	}

	/** Where it hangs or stands. Only asked for the quarters that carry the others. */
	protected abstract boolean held(BlockState state, WorldView world, BlockPos pos);

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(FACING, QUARTER); }

	/** To the right for whoever stands in front of it. */
	public static Direction right(Direction facing) { return facing.rotateYCounterclockwise(); }

	/** From any quarter to the one that drops it. */
	public static BlockPos first(BlockPos pos, BlockState state) {
		int quarter = state.get(QUARTER);
		return pos.offset(right(state.get(FACING)), -(quarter & 1)).down(quarter >> 1);
	}

	/** All four of them, beginning with the one that drops it. */
	public static BlockPos[] quarters(BlockPos first, Direction facing) {
		BlockPos beside = first.offset(right(facing));
		return new BlockPos[] {first, beside, first.up(), beside.up()};
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return this.shapes[state.get(FACING).getHorizontal()];
	}

	@Override
	protected boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) { return held(state, world, pos); }

	@Override
	protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		int quarter = state.get(QUARTER);
		Direction right = right(state.get(FACING));
		int partner = direction == ((quarter & 1) == 0 ? right : right.getOpposite()) ? quarter ^ 1
				: direction == ((quarter & 2) == 0 ? Direction.UP : Direction.DOWN) ? quarter ^ 2 : -1;
		if (partner >= 0 && !(neighborState.isOf(this) && neighborState.get(QUARTER) == partner && neighborState.get(FACING) == state.get(FACING))) {
			return Blocks.AIR.getDefaultState();
		}
		return partner < 0 && !held(state, world, pos) ? Blocks.AIR.getDefaultState()
				: super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
	}

	/** In Creative nothing drops, whichever quarter is hit. */
	@Override
	public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		if (!world.isClient && player.isCreative() && state.get(QUARTER) != 0) {
			BlockPos first = first(pos, state);
			BlockState there = world.getBlockState(first);
			if (there.isOf(this) && there.get(QUARTER) == 0 && there.get(FACING) == state.get(FACING)) {
				world.setBlockState(first, Blocks.AIR.getDefaultState(), NOTIFY_ALL | SKIP_DROPS);
			}
		}
		return super.onBreak(world, pos, state, player);
	}

	/** The block somebody points at becomes the lower left one if there is room, otherwise the lower right one. */
	@Override
	public BlockState getPlacementState(ItemPlacementContext context) {
		Direction facing = facing(context);
		if (facing == null) { return null; }
		BlockState state = this.getDefaultState().with(FACING, facing);
		for (int quarter : new int[] {0, 1, 2, 3}) {
			BlockState here = state.with(QUARTER, quarter);
			BlockPos first = first(context.getBlockPos(), here);
			boolean room = true;
			BlockPos[] all = quarters(first, facing);
			for (int i = 0; i < 4; i++) {
				room &= context.getWorld().isInBuildLimit(all[i]) && context.getWorld().getWorldBorder().contains(all[i])
						&& context.getWorld().getBlockState(all[i]).canReplace(context) && held(state.with(QUARTER, i), context.getWorld(), all[i]);
			}
			if (room) { return here; }
		}
		return null;
	}

	protected Direction facing(ItemPlacementContext context) { return context.getHorizontalPlayerFacing().getOpposite(); }

	@Override
	public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.onPlaced(world, pos, state, placer, stack);
		if (world.isClient) { return; }
		BlockPos[] all = quarters(first(pos, state), state.get(FACING));
		// First all of them, then let them look at each other.
		for (int i = 0; i < 4; i++) { if (!all[i].equals(pos)) { world.setBlockState(all[i], state.with(QUARTER, i), NOTIFY_LISTENERS | FORCE_STATE); } }
		for (BlockPos at : all) {
			world.updateNeighbors(at, this);
			world.getBlockState(at).updateNeighbors(world, at, NOTIFY_ALL);
		}
	}

	@Override
	protected BlockState rotate(BlockState state, BlockRotation rotation) { return state.with(FACING, rotation.rotate(state.get(FACING))); }

	@Override
	protected BlockState mirror(BlockState state, BlockMirror mirror) {
		return state.with(FACING, mirror.apply(state.get(FACING))).with(QUARTER, state.get(QUARTER) ^ 1);
	}
}
