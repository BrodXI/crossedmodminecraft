package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

/** Something small that hangs from, or lies on, the block on one side of it and comes off with that block. */
public final class SupportedBlock extends ShapedBlock {
	private final Direction support;
	private final boolean solid;

	/** @param solid whether anybody has to walk around it */
	public SupportedBlock(Direction support, boolean solid, VoxelShape shape, Settings settings) {
		super(shape, settings);
		this.support = support;
		this.solid = solid;
	}

	@Override
	protected boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
		return Block.sideCoversSmallSquare(world, pos.offset(this.support), this.support.getOpposite());
	}

	@Override
	protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		return direction == this.support && !state.canPlaceAt(world, pos) ? Blocks.AIR.getDefaultState()
				: super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
	}

	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return !this.solid; }
}
