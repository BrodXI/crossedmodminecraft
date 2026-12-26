package com.branrod.crossednomad.raid;

import com.mojang.serialization.MapCodec;

import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

/**
 * Fire set by raiders. Unlike ordinary fire it eats only what somebody built, only inside the place under attack, and only
 * as much as {@link RaidOperation} allows. It burns out by itself within a minute or so, and water or a fist ends it at once.
 */
public final class RaidFireBlock extends AbstractFireBlock {
	public static final MapCodec<RaidFireBlock> CODEC = createCodec(RaidFireBlock::new);
	public static final IntProperty AGE = Properties.AGE_15;

	public RaidFireBlock(Settings settings) {
		super(settings, 1.0F);
		setDefaultState(getStateManager().getDefaultState().with(AGE, 0));
	}

	@Override
	protected MapCodec<? extends AbstractFireBlock> getCodec() { return CODEC; }

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(AGE); }

	@Override
	protected boolean isFlammable(BlockState state) { return RaidDestruction.kind(state) != null && state.isBurnable(); }

	@Override
	protected boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
		if (world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP)) { return true; }
		for (Direction side : Direction.values()) { if (RaidDestruction.burns((BlockView) world, pos.offset(side))) { return true; } }
		return false;
	}

	@Override
	protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		return canPlaceAt(state, world, pos) ? state : Blocks.AIR.getDefaultState();
	}

	@Override
	protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
		// Not the ordinary one: that would light a portal.
		if (!oldState.isOf(this)) { world.scheduleBlockTick(pos, this, 25 + world.getRandom().nextInt(20)); }
	}

	@Override
	protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
		int age = state.get(AGE);
		if (age >= 15 || !canPlaceAt(state, world, pos) || !RaidDestruction.burn(world, pos)) {
			world.removeBlock(pos, false);
			return;
		}
		world.setBlockState(pos, state.with(AGE, Math.min(15, age + 1 + random.nextInt(2))), Block.NO_REDRAW);
		world.scheduleBlockTick(pos, this, 30 + random.nextInt(30));
	}
}
