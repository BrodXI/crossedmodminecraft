package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldView;

/** A daubed sheet on a wall. It is only cloth: nobody bumps into it, and it falls with what it hangs on. */
public final class RaiderBannerBlock extends PanelBlock {
	/** 0 the circled cross, 1 the hounds, 2 the heads they have counted. */
	public static final IntProperty DESIGN = IntProperty.of("design", 0, 2);

	public RaiderBannerBlock(Settings settings) {
		super(new Box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 1.0D), settings);
		this.setDefaultState(this.getDefaultState().with(DESIGN, 0));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		super.appendProperties(builder);
		builder.add(DESIGN);
	}

	/** It is nailed up along its upper edge. */
	@Override
	protected boolean held(BlockState state, WorldView world, BlockPos pos) {
		if ((state.get(QUARTER) & 2) == 0) { return true; }
		Direction back = state.get(FACING).getOpposite();
		return world.getBlockState(pos.offset(back)).isSideSolidFullSquare(world, pos.offset(back), back.getOpposite());
	}

	@Override
	protected Direction facing(ItemPlacementContext context) {
		return context.getSide().getAxis().isHorizontal() ? context.getSide() : super.facing(context);
	}

	@Override
	public BlockState getPlacementState(ItemPlacementContext context) {
		BlockState state = super.getPlacementState(context);
		return state == null ? null : state.with(DESIGN, context.getWorld().getRandom().nextInt(3));
	}

	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return true; }
}
