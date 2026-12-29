package com.branrod.crossednomad.structure.block;

import java.util.List;

import com.branrod.crossednomad.population.PopulationDirector;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

/** Somebody's house, drawn on planks, and beside it what they keep count of. The count is part of the block, so it never grows beyond it. */
public final class TallyBoardBlock extends PanelBlock implements StructureFurniture {
	public static final int MOST = 8;
	public static final IntProperty MARKS = IntProperty.of("marks", 0, MOST);

	public TallyBoardBlock(Settings settings) {
		super(new Box(0.0D, 0.0D, 6.0D, 16.0D, 16.0D, 10.0D), settings);
		this.setDefaultState(this.getDefaultState().with(MARKS, 0));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		super.appendProperties(builder);
		builder.add(MARKS);
	}

	@Override
	protected boolean held(BlockState state, WorldView world, BlockPos pos) {
		return (state.get(QUARTER) & 2) != 0 || sideCoversSmallSquare(world, pos.down(), Direction.UP);
	}

	/** One more stroke, if there is room for it. */
	public static boolean mark(World world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof TallyBoardBlock) || state.get(MARKS) == MOST) { return false; }
		for (BlockPos quarter : quarters(first(pos, state), state.get(FACING))) {
			BlockState there = world.getBlockState(quarter);
			if (there.isOf(state.getBlock())) { world.setBlockState(quarter, there.with(MARKS, state.get(MARKS) + 1), NOTIFY_LISTENERS); }
		}
		return true;
	}

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		if (!world.isClient) {
			PopulationDirector director = PopulationDirector.get();
			List<Text> plan = director == null ? List.of() : director.readBoardAt(pos, player);
			if (plan.isEmpty()) { plan = List.of(Text.translatable("block.crossed_nomad.camp_board.idle")); }
			plan.forEach(line -> player.sendMessage(line, false));
		}
		return ActionResult.success(world.isClient);
	}

	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return false; }
}
