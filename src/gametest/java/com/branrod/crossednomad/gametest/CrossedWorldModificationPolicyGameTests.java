package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Regression coverage for projected support changes from non-break world mutations. */
public final class CrossedWorldModificationPolicyGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "world_modification_policy")
	public void openingTopTrapdoorCannotPopSupportedRedstone(TestContext context) {
		BlockPos trapdoorPos = new BlockPos(3, 3, 3);
		BlockPos redstonePos = trapdoorPos.up();
		BlockState closedTopTrapdoor = Blocks.OAK_TRAPDOOR.getDefaultState()
				.with(TrapdoorBlock.FACING, Direction.NORTH)
				.with(TrapdoorBlock.HALF, BlockHalf.TOP)
				.with(TrapdoorBlock.OPEN, false);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(1, 2, 1));
		hunter.setAiDisabled(true);

		context.setBlockState(trapdoorPos, closedTopTrapdoor);
		context.setBlockState(redstonePos, Blocks.REDSTONE_WIRE);
		context.assertTrue(context.getBlockState(redstonePos).canPlaceAt(
				context.getWorld(), context.getAbsolutePos(redstonePos)),
				"closed top trapdoor must initially support the redstone wire above it");
		context.assertTrue(!CrossedWorldModificationPolicy.canOpen(
				context.getWorld(), context.getAbsolutePos(trapdoorPos), closedTopTrapdoor, hunter),
				"opening the trapdoor must be denied when it would remove redstone support");

		context.setBlockState(redstonePos, Blocks.AIR);
		context.assertTrue(CrossedWorldModificationPolicy.canOpen(
				context.getWorld(), context.getAbsolutePos(trapdoorPos), closedTopTrapdoor, hunter),
				"the same unsupported trapdoor must remain legally openable");

		context.setBlockState(trapdoorPos.east(), Blocks.CHEST);
		context.assertTrue(CrossedWorldModificationPolicy.canOpen(
				context.getWorld(), context.getAbsolutePos(trapdoorPos), closedTopTrapdoor, hunter),
				"an independently supported adjacent block entity must not inherit BREAK-specific OPEN denial");
		hunter.discard();
		context.complete();
	}
}
