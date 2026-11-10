package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Focused safety contracts for the package-private physical movement kit. */
public final class CrossedMovementKitGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p43_envelope_coordinate_cache", required = true)
	public void coordinateEnvelopeCacheMatchesObjectReadsAndFreshView(TestContext context) throws Exception {
		var caps = new CrossedTerrainPlanner.Capabilities(false,false,false,false,
				com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.NONE,false,
				0,0,8,16,16,256,32,4,1);
		var named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3,8,3));
		var ctor = Class.forName(CrossedTerrainPlanner.class.getName()+"$WorldTerrainView")
				.getDeclaredConstructor(com.branrod.crossednomad.entity.Crossed.class, CrossedTerrainPlanner.Capabilities.class);
		ctor.setAccessible(true);
		var reference = (CrossedTerrainPlanner.TerrainView)ctor.newInstance(named,caps);
		var actual = (CrossedTerrainPlanner.TerrainView)ctor.newInstance(named,caps);
		BlockPos p = context.getAbsolutePos(new BlockPos(8,8,8));
		context.getWorld().setBlockState(p, Blocks.AIR.getDefaultState());
		context.getWorld().setBlockState(p.up(), Blocks.STONE.getDefaultState());
		for (BlockPos q : List.of(p,p.up(),p.up(2),p.down(),p.west())) {
			var oldCell=reference.cell(q);
			var newCell=actual.cellAt(q.getX(),q.getY(),q.getZ());
			context.assertTrue(oldCell.equals(newCell),"cold coordinate read must match object read at "+q);
			context.assertTrue(newCell==actual.cell(q),"coordinate and object cell reads share exactly one snapshot cache");
			context.assertTrue(reference.occupied(q)==actual.occupiedAt(q.getX(),q.getY(),q.getZ()),"cold occupancy differs");
			context.assertTrue(actual.occupied(q)==actual.occupiedAt(q.getX(),q.getY(),q.getZ()),"warm occupancy differs");
		}
		var old=actual.cell(p);
		context.assertTrue(old.passable(),"air cell must be passable before mutation");
		context.getWorld().setBlockState(p,Blocks.STONE.getDefaultState());
		context.assertTrue(actual.cellAt(p.getX(),p.getY(),p.getZ())==old,"existing view retains its original synchronous snapshot");
		var fresh=(CrossedTerrainPlanner.TerrainView)ctor.newInstance(named,caps);
		context.assertTrue(!fresh.cellAt(p.getX(),p.getY(),p.getZ()).passable(),"fresh view must see newly obstructed cell");
		context.complete();
	}
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v3_sprint_edge_execution_certificate", required = true)
	public void plannedStraightSprintEdgeMustRemainExecutable(TestContext context) {
		// Regression: V3 creates two-cell SPRINT edges, but the live execution
		// guard previously used the one-cell WALK verifier and rejected all of them.
		for (int x = 2; x <= 19; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, 7, z), Blocks.BEDROCK);
			}
		}
		BlockPos spawn = new BlockPos(3, 8, 4);
		BlockPos goal = new BlockPos(14, 8, 4);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		CrossedRouteWorldView worldView = new CrossedRouteWorldView(
				context.getWorld(), named, context.getAbsolutePos(goal), 1.16D, context.getWorld().getTime());
		BlockPos from = context.getAbsolutePos(spawn);
		List<CrossedRoutePlanner.Edge> sprintEdges = worldView.neighbors(from).stream()
				.filter(edge -> edge.action() == CrossedRoutePlanner.Action.SPRINT).toList();
		context.assertTrue(!sprintEdges.isEmpty(),
				"fixture must offer supported long straight sprint edges in the new V3 route planner: "
						+ "source=" + worldView.safeStand(from) + " destination=" + worldView.safeStand(context.getAbsolutePos(goal))
						+ " proposals=" + worldView.neighbors(from));
		for (CrossedRoutePlanner.Edge edge : sprintEdges) {
			context.assertTrue(worldView.stillValid(edge),
					"FIRST WRONG TRANSITION: A* selected a supported two-cell sprint but its own execution guard rejects it: " + edge);
		}
		// Repeated A* neighbor checks in one world snapshot must reuse expensive
		// body-collision decisions rather than redoing identical sweeps.
		int collisions = worldView.collisionQueries();
		int jumps = worldView.simulatedJumps();
		worldView.neighbors(from);
		context.assertTrue(worldView.collisionQueries() == collisions && worldView.simulatedJumps() == jumps,
				"same-snapshot A* queries must reuse their expensive collision and physics probes");
		// A new world snapshot must never reuse stale safe-ground decisions.
		BlockPos midway = sprintEdges.getFirst().from().add(
				Integer.signum(sprintEdges.getFirst().to().getX() - from.getX()), 0,
				Integer.signum(sprintEdges.getFirst().to().getZ() - from.getZ()));
		context.getWorld().setBlockState(midway, Blocks.STONE.getDefaultState());
		CrossedRouteWorldView fresh = new CrossedRouteWorldView(
				context.getWorld(), named, context.getAbsolutePos(goal), 1.16D, context.getWorld().getTime());
		context.assertTrue(!fresh.stillValid(sprintEdges.getFirst()),
				"new obstacle must invalidate the two-cell sprint before execution");
		context.complete();
	}
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "p4_custom_climb_untagged", required = true)
	public void untaggedWallDoesNotProduceClimbPlan(TestContext context) {
		BlockPos stand = new BlockPos(2, 2, 3);
		BlockPos wall = stand.east();
		for (int y = stand.getY(); y <= 5; y++) {
			context.setBlockState(new BlockPos(wall.getX(), y, wall.getZ()), Blocks.STONE);
		}
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, stand);

		context.assertTrue(CrossedMovementKit.findClimb(
				context.getWorld(), named, context.getAbsolutePos(stand), context.getAbsolutePos(new BlockPos(6, 6, 3)))
				.isEmpty(),
				"FIRST WRONG TRANSITION: an untagged stone wall must never become a custom climb anchor");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "p4_custom_climb_blocked_top", required = true)
	public void blockedTopOutDoesNotProduceClimbPlan(TestContext context) {
		Fixture fixture = validClimbFixture(context);
		CrossedMovementKit.ClimbPlan initial = CrossedMovementKit.findClimb(
				context.getWorld(), fixture.named(), fixture.stand(), fixture.target()).orElseThrow();
		context.getWorld().setBlockState(initial.topStand().up(), Blocks.STONE.getDefaultState());
		context.assertTrue(context.getWorld().getBlockState(initial.topStand().up()).isOf(Blocks.STONE),
				"fixture must block the live plan's absolute top-out headroom");

		context.assertTrue(CrossedMovementKit.findClimb(
				context.getWorld(), fixture.named(), fixture.stand(), fixture.target()).isEmpty(),
				"FIRST WRONG TRANSITION: a climb with blocked top-out headroom must be rejected before movement starts");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "p4_custom_climb_invalidation", required = true)
	public void brokenAnchorAbortsWithoutReplacingExternalImpulse(TestContext context) {
		Fixture fixture = validClimbFixture(context);
		CrossedMovementKit.ClimbPlan plan = CrossedMovementKit.findClimb(
				context.getWorld(), fixture.named(), fixture.stand(), fixture.target()).orElseThrow();
		CrossedMovementKit kit = new CrossedMovementKit();
		context.assertTrue(kit.start(plan, context.getWorld().getTime()), "valid tagged climb fixture must start");

		context.getWorld().setBlockState(plan.anchorBase(), Blocks.AIR.getDefaultState());
		context.assertTrue(context.getWorld().getBlockState(plan.anchorBase()).isAir(),
				"fixture must remove the live plan's absolute anchor before ticking");
		Vec3d externalImpulse = new Vec3d(-0.31D, 0.27D, 0.18D);
		fixture.named().setVelocity(externalImpulse);
		CrossedMovementKit.Tick tick = kit.tick(fixture.named(), context.getWorld(), context.getWorld().getTime() + 1L);

		context.assertTrue(tick.outcome() == CrossedMovementKit.Outcome.ABORT && !tick.applyVelocity(),
				"broken live anchor must abort custom climb without supplying replacement velocity");
		context.assertTrue(fixture.named().getVelocity().equals(externalImpulse),
				"anchor invalidation must preserve an external impulse owned by the entity");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "p4_custom_climb_damage_abort", required = true)
	public void damageAbortsWithoutReplacingKnockbackVelocity(TestContext context) {
		Fixture fixture = validClimbFixture(context);
		CrossedMovementKit.ClimbPlan plan = CrossedMovementKit.findClimb(
				context.getWorld(), fixture.named(), fixture.stand(), fixture.target()).orElseThrow();
		CrossedMovementKit kit = new CrossedMovementKit();
		context.assertTrue(kit.start(plan, context.getWorld().getTime()), "valid tagged climb fixture must start");

		fixture.named().damage(context.getWorld().getDamageSources().generic(), 1.0F);
		context.assertTrue(fixture.named().hurtTime > 0, "fixture damage must arm vanilla hurt time");
		Vec3d knockback = new Vec3d(0.28D, 0.33D, -0.22D);
		fixture.named().setVelocity(knockback);
		CrossedMovementKit.Tick tick = kit.tick(fixture.named(), context.getWorld(), context.getWorld().getTime() + 1L);

		context.assertTrue(tick.outcome() == CrossedMovementKit.Outcome.ABORT && !tick.applyVelocity(),
				"damage must abort reversible custom climb without supplying replacement velocity");
		context.assertTrue(fixture.named().getVelocity().equals(knockback),
				"damage abort must preserve external knockback velocity");
		context.complete();
	}

	private static Fixture validClimbFixture(TestContext context) {
		BlockPos relativeStand = new BlockPos(2, 2, 3);
		BlockPos relativeAnchor = relativeStand.east();
		for (int y = relativeStand.getY(); y <= 5; y++) {
			context.setBlockState(new BlockPos(relativeAnchor.getX(), y, relativeAnchor.getZ()), Blocks.OAK_LOG);
		}
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, relativeStand);
		BlockPos stand = context.getAbsolutePos(relativeStand);
		BlockPos topStand = context.getAbsolutePos(new BlockPos(relativeAnchor.getX(), 6, relativeAnchor.getZ()));
		BlockPos target = context.getAbsolutePos(new BlockPos(6, 6, 3));
		return new Fixture(named, stand, topStand, target);
	}

	private record Fixture(NamedCrewCrossedEntity named, BlockPos stand, BlockPos topStand, BlockPos target) {
	}
}
