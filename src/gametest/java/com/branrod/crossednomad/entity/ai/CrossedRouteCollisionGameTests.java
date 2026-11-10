package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

import com.branrod.crossednomad.util.CrossedTerrainGeometry;

/** Stage 3: physically equivalent level-cardinal collision sweeps, without corner shortcuts. */
public final class CrossedRouteCollisionGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "stage3_flat_cardinal_sweep", required = true)
	public void levelCardinalWalkUsesOneCompleteCollisionSweepAndInvalidatesOnNewBlock(TestContext context) {
		floor(context);
		BlockPos source = new BlockPos(3, 8, 4);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		named.setAiDisabled(true);
		BlockPos from = context.getAbsolutePos(source);
		BlockPos to = from.east();
		CrossedRoutePlanner.Edge edge = new CrossedRoutePlanner.Edge(from, to,
				CrossedRoutePlanner.Action.WALK, 4.0D);
		CrossedRouteWorldView view = view(context, named, to);
		context.assertTrue(view.safeStand(from) && view.safeStand(to),
				"fixture must provide two fully supported and unobstructed stands");
		context.assertTrue(view.stillValid(edge), "flat cardinal edge must retain physical walk validity");
		context.assertTrue(view.collisionQueries() == 1,
				"exact union of six overlapped body checks must use only one block collision query");
		context.assertTrue(view.stillValid(edge) && view.collisionQueries() == 1,
				"identical same-search checks must reuse their certified collision outcome");

		context.getWorld().setBlockState(to, Blocks.STONE.getDefaultState());
		CrossedRouteWorldView changed = view(context, named, to);
		context.assertTrue(!changed.stillValid(edge),
				"new obstruction must invalidate the walk before execution; never reuse stale geometry");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "dense_chase_bidirectional_flat_walk", required = true)
	public void oppositeLevelCardinalEdgesReuseTheSameCertifiedCollisionCorridor(TestContext context) {
		floor(context);
		BlockPos source = new BlockPos(3, 8, 4);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		named.setAiDisabled(true);
		BlockPos from = context.getAbsolutePos(source);
		BlockPos to = from.east();
		CrossedRouteWorldView view = view(context, named, to);
		CrossedRoutePlanner.Edge east = new CrossedRoutePlanner.Edge(from, to,
				CrossedRoutePlanner.Action.WALK, 4.0D);
		CrossedRoutePlanner.Edge west = new CrossedRoutePlanner.Edge(to, from,
				CrossedRoutePlanner.Action.WALK, 4.0D);
		context.assertTrue(view.stillValid(east), "forward flat walk must be valid");
		context.assertTrue(view.collisionQueries() == 1, "first direction must query the real world once");
		context.assertTrue(view.stillValid(west), "reverse flat walk must remain valid");
		context.assertTrue(view.collisionQueries() == 1,
				"reverse of identical level-cardinal corridor must reuse its certified query");
		context.getWorld().setBlockState(to, Blocks.STONE.getDefaultState());
		CrossedRouteWorldView changed = view(context, named, to);
		context.assertTrue(!changed.stillValid(west),
				"new live-world view must not reuse the previous snapshot's reverse result");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "stage3_diagonal_sampled_sweep", required = true)
	public void diagonalCornerMustKeepSixSampledCollisionChecks(TestContext context) {
		floor(context);
		BlockPos source = new BlockPos(3, 8, 4);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		named.setAiDisabled(true);
		BlockPos from = context.getAbsolutePos(source);
		BlockPos to = from.east().south();
		CrossedRouteWorldView view = view(context, named, to);
		context.assertTrue(view.stillValid(new CrossedRoutePlanner.Edge(from, to,
				CrossedRoutePlanner.Action.WALK, 5.0D)),
				"diagonal fixture must remain physically traversable");
		context.assertTrue(view.collisionQueries() == 6,
				"diagonal corridor must retain its six sampled checks and exact corner profile");
		context.getWorld().setBlockState(from.east(), Blocks.STONE.getDefaultState());
		CrossedRouteWorldView blockedCorner = view(context, named, to);
		context.assertTrue(!blockedCorner.stillValid(new CrossedRoutePlanner.Edge(from, to,
				CrossedRoutePlanner.Action.WALK, 5.0D)),
				"diagonal movement must still reject a blocked cardinal corner");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p43_diagonal_endpoint_exact_reuse", required = true)
	public void sharedDiagonalEndpointsReuseOnlyIdenticalBodySamples(TestContext context) {
		floor(context);
		BlockPos source = new BlockPos(3, 8, 3);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		named.setAiDisabled(true);
		BlockPos a = context.getAbsolutePos(source);
		BlockPos b = a.east().south();
		BlockPos c = b.east().south();
		CrossedRouteWorldView view = view(context, named, c);
		CrossedRoutePlanner.Edge ab = new CrossedRoutePlanner.Edge(a, b, CrossedRoutePlanner.Action.WALK, 5.0D);
		CrossedRoutePlanner.Edge bc = new CrossedRoutePlanner.Edge(b, c, CrossedRoutePlanner.Action.WALK, 5.0D);
		CrossedRoutePlanner.Edge ba = new CrossedRoutePlanner.Edge(b, a, CrossedRoutePlanner.Action.WALK, 5.0D);
		context.assertTrue(originalSixSampleDecision(context, named, view, a, b)
				&& view.stillValid(ab) && view.collisionQueries() == 6,
				"first diagonal must still execute all six original samples");
		context.assertTrue(originalSixSampleDecision(context, named, view, b, c)
				&& view.stillValid(bc) && view.collisionQueries() == 11,
				"only the identical shared endpoint may skip its repeated query");
		context.assertTrue(originalSixSampleDecision(context, named, view, b, a)
				&& view.stillValid(ba) && view.collisionQueries() == 15,
				"reverse diagonal must still perform all four interior samples");
		context.getWorld().setBlockState(b, Blocks.STONE.getDefaultState());
		CrossedRouteWorldView changed = view(context, named, c);
		context.assertTrue(!changed.stillValid(bc),
				"fresh search must reject a newly blocked shared endpoint");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "stage3_cardinal_original_oracle", required = true)
	public void fourDirectionsMatchTheOriginalSixCollisionSamples(TestContext context) {
		floor(context);
		BlockPos source = new BlockPos(4, 8, 4);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		named.setAiDisabled(true);
		BlockPos from = context.getAbsolutePos(source);
		int checked = 0;
		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos to = from.offset(direction);
			BlockState[] scenarios = {
					Blocks.AIR.getDefaultState(),
					Blocks.STONE.getDefaultState(),
					Blocks.OAK_TRAPDOOR.getDefaultState()
							.with(TrapdoorBlock.FACING, direction)
							.with(TrapdoorBlock.OPEN, true),
					Blocks.OAK_TRAPDOOR.getDefaultState()
							.with(TrapdoorBlock.FACING, direction.getOpposite())
							.with(TrapdoorBlock.OPEN, true),
					Blocks.OAK_TRAPDOOR.getDefaultState()
							.with(TrapdoorBlock.FACING, direction)
							.with(TrapdoorBlock.OPEN, false)
			};
			for (BlockState state : scenarios) {
				context.getWorld().setBlockState(to, state);
				CrossedRouteWorldView view = view(context, named, to);
				CrossedRoutePlanner.Edge edge = new CrossedRoutePlanner.Edge(from, to,
						CrossedRoutePlanner.Action.WALK, 4.0D);
				boolean original = originalSixSampleDecision(context, named, view, from, to);
				boolean optimized = view.stillValid(edge);
				context.assertTrue(original == optimized,
						"new swept check must match the six original world-backed body collisions: "
								+ direction + " block=" + state + " original=" + original
								+ " optimized=" + optimized);
				if (optimized) {
					context.assertTrue(view.collisionQueries() == 1,
							"certified level cardinal movement must still use exactly one collision query");
				}
				checked++;
			}
			context.getWorld().setBlockState(to, Blocks.AIR.getDefaultState());
		}
		context.assertTrue(checked == 20, "all four directions and five collision fixtures must be checked");
		named.discard();
		context.complete();
	}

	/** An independent reconstruction of the pre-optimization world-collision oracle. */
	private static boolean originalSixSampleDecision(TestContext context, NamedCrewCrossedEntity named,
			CrossedRouteWorldView view, BlockPos from, BlockPos to) {
		if (!view.safeStand(from) || !view.safeStand(to)) { return false; }
		double fromY = CrossedTerrainGeometry.findStandY(context.getWorld(), from, named.getWidth());
		double toY = CrossedTerrainGeometry.findStandY(context.getWorld(), to, named.getWidth());
		if (!Double.isFinite(fromY) || !Double.isFinite(toY)
				|| toY - fromY > Math.max(0.6D, named.getStepHeight()) + 0.01D
				|| fromY - toY > 0.75D) { return false; }
		int dx = to.getX() - from.getX();
		int dz = to.getZ() - from.getZ();
		if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || dx == 0 && dz == 0) { return false; }
		for (int step = 0; step <= 5; step++) {
			double t = step / 5.0D;
			double x = from.getX() + 0.5D + dx * t;
			double z = from.getZ() + 0.5D + dz * t;
			double y = fromY + (toY - fromY) * t;
			BlockPos position = BlockPos.ofFloored(x, y + 0.02D, z);
			if (!isLoaded(context, position) || !isLoaded(context, position.up())) { return false; }
			double halfWidth = named.getWidth() * 0.5D - 0.015D;
			Box body = new Box(x - halfWidth, y + 0.02D, z - halfWidth,
					x + halfWidth, y + named.getHeight() - 0.02D, z + halfWidth);
			if (context.getWorld().getBlockCollisions(named, body).iterator().hasNext()) { return false; }
		}
		return true;
	}

	private static boolean isLoaded(TestContext context, BlockPos pos) {
		return context.getWorld().isInBuildLimit(pos)
				&& context.getWorld().getWorldBorder().contains(pos)
				&& context.getWorld().isChunkLoaded(new ChunkPos(pos).toLong());
	}

	private static void floor(TestContext context) {
		for (int x = 2; x <= 9; x++) {
			for (int z = 2; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 7, z), Blocks.BEDROCK);
			}
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p43_validated_stand_height_freshness", required = true)
	public void fractionalSupportAndInvalidStandAreRevalidatedInNewSearch(TestContext context) {
		floor(context);
		BlockPos local = new BlockPos(4, 8, 4);
		BlockPos feet = context.getAbsolutePos(local);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, local);
		named.setAiDisabled(true);
		var world = context.getWorld();
		world.setBlockState(feet.down(), Blocks.STONE_SLAB.getDefaultState());
		double expected = CrossedTerrainGeometry.findStandY(world, feet, named.getWidth());
		context.assertTrue(Double.isFinite(expected) && Math.abs(expected - (feet.getY() - 0.5D)) < 0.001D,
				"fixture must provide a real fractional slab support");
		context.assertTrue(CrossedMotionModel.safeParkourStandY(world, feet, named.getWidth()) == expected,
				"validated height must equal independent physical support height");
		var first = view(context, named, feet);
		context.assertTrue(first.safeStand(feet) && first.safeStand(feet),
				"repeated queries within one search retain the validated fractional stand");
		world.setBlockState(feet, Blocks.STONE.getDefaultState());
		var blocked = view(context, named, feet);
		context.assertTrue(!blocked.safeStand(feet) && !blocked.safeStand(feet),
				"fresh search must cache invalid geometry as invalid, not as an uncomputed stand");
		context.assertTrue(Double.isNaN(CrossedMotionModel.safeParkourStandY(world, feet, named.getWidth())),
				"blocked feet must return NaN even above usable support");
		world.setBlockState(feet, Blocks.AIR.getDefaultState());
		world.setBlockState(feet.down(), Blocks.AIR.getDefaultState());
		context.assertTrue(!view(context, named, feet).safeStand(feet),
				"fresh search must reject removed support");
		world.setBlockState(feet.down(), Blocks.BEDROCK.getDefaultState());
		context.assertTrue(view(context, named, feet).safeStand(feet),
				"new search must discover restored support after earlier invalid results");
		context.assertTrue(CrossedMotionModel.safeParkourStandY(world, feet, named.getWidth()) == feet.getY(),
				"restored full block has a different exact stand height");
		named.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "stage3_full_cube_support", required = true)
	public void fullCubeSupportRetainsExactFootprintThreshold(TestContext context) {
		floor(context);
		BlockPos feet = context.getAbsolutePos(new BlockPos(4, 8, 4));
		var world = context.getWorld();
		for (var block : new net.minecraft.block.Block[]{Blocks.STONE, Blocks.BEDROCK, Blocks.GLASS}) {
			world.setBlockState(feet.down(), block.getDefaultState());
			context.assertTrue(CrossedTerrainGeometry.findStandY(world, feet, 0.6D) == feet.getY(),
					"ordinary actor must retain full-height support");
			context.assertTrue(CrossedTerrainGeometry.findStandY(world, feet, 1.69D) == feet.getY(),
					"footprint just inside the 35 percent support threshold must be accepted");
			context.assertTrue(Double.isNaN(CrossedTerrainGeometry.findStandY(world, feet, 1.70D)),
					"footprint beyond the support threshold must be rejected");
			context.assertTrue(Double.isNaN(CrossedTerrainGeometry.findStandY(world, feet, Double.NaN))
						&& Double.isNaN(CrossedTerrainGeometry.findStandY(world, feet, Double.POSITIVE_INFINITY)),
					"nonfinite widths must not produce valid support");
		}
		world.setBlockState(feet.down(), Blocks.STONE_SLAB.getDefaultState());
		context.assertTrue(CrossedTerrainGeometry.findStandY(world, feet, 0.6D) == feet.getY() - 0.5D,
				"partial shape must retain its real top height");
		world.setBlockState(feet.down(), Blocks.AIR.getDefaultState());
		context.assertTrue(Double.isNaN(CrossedTerrainGeometry.findStandY(world, feet, 0.6D)),
				"removed support must be rejected immediately");
		context.complete();
	}

	private static CrossedRouteWorldView view(TestContext context, NamedCrewCrossedEntity named, BlockPos goal) {
		return new CrossedRouteWorldView(context.getWorld(), named, goal, 1.16D, context.getWorld().getTime());
	}
}
