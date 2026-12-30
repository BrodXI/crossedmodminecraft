package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** A block of one fixed shape that looks the same from all sides, like the sharpened end of a palisade post. */
public class ShapedBlock extends Block {
	private final VoxelShape shape;

	public ShapedBlock(VoxelShape shape, Settings settings) {
		super(settings);
		this.shape = shape;
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) { return this.shape; }

	/** Without this the game takes everything that is not a full block for open air. */
	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return false; }
}
