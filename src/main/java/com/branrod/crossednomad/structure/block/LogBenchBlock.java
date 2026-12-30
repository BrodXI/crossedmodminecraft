package com.branrod.crossednomad.structure.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.world.World;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** Half a trunk to sit on. One block of it is one seat, {@link #SEAT} high. */
public final class LogBenchBlock extends Block implements StructureFurniture {
	public static final EnumProperty<Direction.Axis> AXIS = Properties.HORIZONTAL_AXIS;
	/** Where whoever sits here has their backside. The seated pose is made for exactly this. */
	public static final double SEAT = 0.5625D;
	private static final VoxelShape ALONG_X = createCuboidShape(0.0D, 0.0D, 2.0D, 16.0D, 9.0D, 14.0D);
	private static final VoxelShape ALONG_Z = createCuboidShape(2.0D, 0.0D, 0.0D, 14.0D, 9.0D, 16.0D);

	public LogBenchBlock(Settings settings) {
		super(settings);
		this.setDefaultState(this.getDefaultState().with(AXIS, Direction.Axis.X));
	}

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		// Leave held items (including the off hand) and sneak-use to vanilla.
		if (!player.getMainHandStack().isEmpty() || !player.getOffHandStack().isEmpty() || player.isSneaking()
				|| player.isSpectator() || player.hasVehicle()) { return ActionResult.PASS; }
		if (world instanceof ServerWorld server) {
			return LogSeatEntity.sit(server, pos, player) ? ActionResult.CONSUME : ActionResult.PASS;
		}
		return ActionResult.SUCCESS;
	}

	@Override
	protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
		if (!world.isClient && !next.isOf(this)) { LogSeatEntity.release(world, pos); }
		super.onStateReplaced(state, world, pos, next, moved);
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(AXIS); }

	/** Across the way the player looks, so that it can be sat on from where they stand. */
	@Override
	public BlockState getPlacementState(ItemPlacementContext context) {
		return this.getDefaultState().with(AXIS, context.getHorizontalPlayerFacing().rotateYClockwise().getAxis());
	}

	@Override
	protected BlockState rotate(BlockState state, BlockRotation rotation) {
		return rotation == BlockRotation.CLOCKWISE_90 || rotation == BlockRotation.COUNTERCLOCKWISE_90
				? state.with(AXIS, state.get(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
	}

	@Override
	protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return state.get(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	@Override
	protected boolean canPathfindThrough(BlockState state, NavigationType type) { return false; }
}
