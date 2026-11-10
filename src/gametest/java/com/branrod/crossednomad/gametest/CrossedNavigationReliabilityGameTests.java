package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Real 1.21.1 navigation regressions with moving players and live geometry. */
public final class CrossedNavigationReliabilityGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";

	private static void floor(TestContext context, int minZ, int maxZ) {
		for (int x = 1; x <= 30; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
				for (int y = 2; y <= 7; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
	}

	private static NamedCrewCrossedEntity pursue(TestContext context,
			net.minecraft.entity.player.PlayerEntity player, double x, double z) {
		NamedCrewCrossedEntity crossed = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos((int) x, 2, (int) z));
		GameTestEntityAccess.restoreDefaultGoals(crossed);
		GameTestEntityAccess.clearTargetGoals(crossed);
		crossed.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2, z)), -90, 0);
		crossed.setPersistent();
		crossed.setOnGround(true);
		crossed.refreshBuildBlockBudget();
		crossed.setTarget(player);
		return crossed;
	}

	@GameTest(templateName = ARENA, batchId = "stage2_pursuit_reversal", tickLimit = 170, required = true)
	public void pursuingCrossedTurnsBackAfterPlayerCrossesBehindIt(TestContext context) {
		floor(context, 5, 10);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(23.5, 2, 7.5)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity crossed = pursue(context, player, 4.5, 7.5);
		CrossedTraversalGoal traversal = crossed.getTraversalGoal();
		boolean[] advanced = {false};
		boolean[] reversed = {false};
		double[] farthest = {4.5};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			Vec3d local = context.getRelative(crossed.getPos());
			if (tick < 42) {
				farthest[0] = Math.max(farthest[0], local.x);
				advanced[0] |= local.x > 7.5;
			} else if (tick == 42) {
				player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(2.5, 2, 7.5)), 0, 0);
				player.setOnGround(true);
			} else {
				reversed[0] |= local.x < farthest[0] - 3.0;
			}
			context.assertTrue(crossed.isAlive() && crossed.getTarget() == player,
					"rapid reversal must retain the same valid player target");
			context.assertTrue(local.y >= 1.8 && local.y < 3.2,
					"normal ground chase cannot fall, jump endlessly or ignore support: " + local);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
					"open runway requires neither construction nor breaching");
			if (tick == 150) {
				context.assertTrue(advanced[0] && reversed[0] && local.x < 6.0,
						"FIRST WRONG TRANSITION: pursuit stayed committed to the old target heading: "
								+ local + " peak=" + farthest[0] + " " + traversal.getDebugSummary());
				context.assertTrue(traversal.getFreshProbeCount() < 45,
						"player reversal cannot trigger per-tick identical pathfinding: " + traversal.getFreshProbeCount());
				crossed.discard(); player.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "stage2_opening_iron_door", tickLimit = 190, required = true)
	public void crossedReacquiresSafeWalkWhenIronDoorOpensInNarrowPassage(TestContext context) {
		floor(context, 6, 8);
		// Seal the western end. Otherwise a blocked mob can walk around the
		// side-wall at x=1 and the assertion below wrongly treats that open
		// exterior cell as a collision-protected part of the narrow passage.
		for (int x = 1; x <= 27; x++) {
			for (int y = 2; y <= 6; y++) {
				context.setBlockState(new BlockPos(x, y, 6), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 8), Blocks.BEDROCK);
			}
		}
		for (int y = 2; y <= 6; y++) {
			context.setBlockState(new BlockPos(1, y, 7), Blocks.BEDROCK);
		}
		BlockPos lower = new BlockPos(12, 2, 7);
		BlockPos upper = lower.up();
		context.setBlockState(lower, Blocks.IRON_DOOR.getDefaultState()
				.with(DoorBlock.HALF, DoubleBlockHalf.LOWER).with(DoorBlock.OPEN, false));
		context.setBlockState(upper, Blocks.IRON_DOOR.getDefaultState()
				.with(DoorBlock.HALF, DoubleBlockHalf.UPPER).with(DoorBlock.OPEN, false));
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(23.5, 2, 7.5)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity crossed = pursue(context, player, 4.5, 7.5);
		CrossedTraversalGoal traversal = crossed.getTraversalGoal();
		int initialBudget = crossed.getBuildBlocksAvailable();
		long[] initialProbes = {-1};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			Vec3d local = context.getRelative(crossed.getPos());
			if (tick == 45) {
				initialProbes[0] = traversal.getFreshProbeCount();
				context.setBlockState(lower, context.getBlockState(lower).with(DoorBlock.OPEN, true));
				context.setBlockState(upper, context.getBlockState(upper).with(DoorBlock.OPEN, true));
			}
			context.assertTrue(crossed.isAlive() && crossed.getTarget() == player,
					"the blocked iron-door path must not silently drop a reachable player");
			context.assertTrue(local.y >= 1.7 && local.y < 3.3 && local.z >= 6.7 && local.z <= 8.3,
					"narrow passage requires body-sized supported movement: " + local);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& crossed.getBuildBlocksAvailable() == initialBudget,
					"a door opening into a complete path does not justify terrain mutation");
			if (tick == 175) {
				context.assertTrue(local.x > 19.0 && initialProbes[0] >= 1,
						"FIRST WRONG TRANSITION: reopened narrow iron-door path was never traversed: "
								+ local + " " + traversal.getDebugSummary());
				context.assertTrue(traversal.getFreshProbeCount() - initialProbes[0] < 38,
						"route reopening must not induce runaway path recalculations");
				crossed.discard(); player.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "stage2_live_obstacle_detour", tickLimit = 240, required = true)
	public void crossedDetoursAroundWallInsertedDuringActiveChase(TestContext context) {
		floor(context, 4, 12);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(23.5, 2, 7.5)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity crossed = pursue(context, player, 4.5, 7.5);
		CrossedTraversalGoal traversal = crossed.getTraversalGoal();
		int budget = crossed.getBuildBlocksAvailable();
		boolean[] wentAround = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 15) {
				// Newly erected wall blocks the original straight path. Its north end
				// leaves a completely safe ground detour at z=11/12.
				for (int y = 2; y <= 6; y++) {
					for (int z = 4; z <= 10; z++) {
						context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
					}
				}
			}
			Vec3d local = context.getRelative(crossed.getPos());
			wentAround[0] |= local.z >= 10.6 && local.x > 10.0;
			context.assertTrue(crossed.isAlive() && crossed.getTarget() == player,
					"new obstacle may delay movement but not erase the live target");
			context.assertTrue(local.y >= 1.8 && local.y < 3.3,
					"safe alternative must remain supported: " + local);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
					&& crossed.getBuildBlocksAvailable() == budget,
					"a complete detour must win over breaking or placing blocks");
			if (tick == 225) {
				context.assertTrue(wentAround[0] && local.x > 19.0,
						"FIRST WRONG TRANSITION: actor persisted against inserted wall rather than navigating around: "
								+ local + " " + traversal.getDebugSummary());
				context.assertTrue(traversal.getFreshProbeCount() < 70,
						"dynamic detour must not restart identical searches each tick");
				crossed.discard(); player.discard(); context.complete();
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "stage2_sealed_unreachable_player", tickLimit = 175, required = true)
	public void sealedBedrockRoomCannotProduceFakeRouteOrRunawayPathSearch(TestContext context) {
		floor(context, 3, 11);
		for (int x = 18; x <= 24; x++) {
			for (int z = 4; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, 7, z), Blocks.BEDROCK);
				for (int y = 2; y <= 6; y++) {
					if (x == 18 || x == 24 || z == 4 || z == 10) {
						context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
					}
				}
			}
		}
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(21.5, 2, 7.5)), 0, 0);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity crossed = pursue(context, player, 5.5, 7.5);
		CrossedTraversalGoal traversal = crossed.getTraversalGoal();
		int[] exactTerrainValidationTicks = {0};
		context.runAtEveryTick(() -> {
			Vec3d local = context.getRelative(crossed.getPos());
			if (traversal.isConstructionActive() || traversal.isBreachActive()
					|| traversal.isOpeningActive()) {
				// An active exact terrain mutation intentionally asks for a fresh failed
				// path probe on each tick before world modification. Those safety checks
				// must not be counted as unthrottled idle navigation retries.
				exactTerrainValidationTicks[0]++;
			}
			context.assertTrue(crossed.isAlive(), "sealed-bedrock fixture must keep its pursuer alive");
			context.assertTrue(!(local.x > 18.2 && local.x < 23.8
					&& local.z > 4.2 && local.z < 9.8 && local.y >= 1.8 && local.y < 6.9),
					"FIRST WRONG TRANSITION: unreachable player was reached through solid sealed bedrock: "
							+ local + " " + traversal.getDebugSummary());
			if (context.getTick() == 155L) {
				long nonWorkProbes = traversal.getFreshProbeCount() - exactTerrainValidationTicks[0];
				int completedTerrainActions = traversal.getConstructionStarts() + traversal.getBreachStarts();
				context.assertTrue(traversal.getFreshProbeCount() > 0
						&& nonWorkProbes < 45 + 2L * completedTerrainActions,
						"FIRST WRONG TRANSITION: unreachable target repeated identical navigation searches "
								+ "outside mandatory exact terrain safety checks: probes="
								+ traversal.getFreshProbeCount() + " exactTicks=" + exactTerrainValidationTicks[0]
								+ " actions=" + completedTerrainActions + " v3Searches=" + traversal.getV3Searches()
								+ " v3Starts=" + traversal.getV3RouteStarts()
								+ " autonomousStarts=" + traversal.getAutonomousParkourStarts()
								+ " recovery=" + traversal.getStalledPursuitRecoveries()
								+ " pos=" + local + " " + traversal.getDebugSummary());
				for (int x = 18; x <= 24; x++) {
					for (int z = 4; z <= 10; z++) {
						context.assertTrue(context.getBlockState(new BlockPos(x, 1, z)).isOf(Blocks.BEDROCK)
								&& context.getBlockState(new BlockPos(x, 7, z)).isOf(Blocks.BEDROCK),
								"sealed floor/roof cannot be modified to fake an unreachable route");
					}
				}
				crossed.discard(); player.discard(); context.complete();
			}
		});
	}
}
