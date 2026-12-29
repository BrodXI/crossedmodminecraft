package com.branrod.crossednomad.structure.block;

import com.branrod.crossednomad.camp.CampCrateBlockEntity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.ActionResult;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** What the camp has dragged together, in a box of its own that a player can take along. */
public final class SupplyCrateBlock extends Block implements BlockEntityProvider, StructureFurniture {
	public SupplyCrateBlock(Settings settings) { super(settings); }

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new CampCrateBlockEntity(pos, state); }

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		if (!(world.getBlockEntity(pos) instanceof CampCrateBlockEntity crate)) { return ActionResult.PASS; }
		if (!world.isClient) { player.openHandledScreen(crate); }
		return ActionResult.success(world.isClient);
	}

	@Override
	protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
		ItemScatterer.onStateReplaced(state, newState, world, pos);
		super.onStateReplaced(state, world, pos, newState, moved);
	}

	@Override
	protected boolean hasComparatorOutput(BlockState state) { return true; }

	@Override
	protected int getComparatorOutput(BlockState state, World world, BlockPos pos) { return ScreenHandler.calculateComparatorOutput(world.getBlockEntity(pos)); }
}
