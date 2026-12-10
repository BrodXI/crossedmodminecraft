package com.branrod.crossednomad.gametest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

/** Real server-tick coverage for V2 ranged MOVE ownership and navigation instrumentation scope. */
public final class RangedV2IntegrationGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_ranged_v2_integration",
			Comparator.comparingLong(ChunkPos::toLong),
			600);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_hold_selector", tickLimit = 100)
	public void v2HunterRangedHoldRunsThroughRealGoalSelector(TestContext context) {
		largeFlatArena(context);
		Crossed hunter = liveV2Actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(6, 9, 4));
		VillagerEntity target = fixedTarget(context, new BlockPos(16, 9, 4));
		hunter.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		hunter.setRangedShotsRemaining(8);
		hunter.setTarget(target);
		context.assertTrue(hunter.shouldUseRangedAttack(target), "fixture must begin in a clear Hunter firing window");

		Vec3d start = hunter.getPos();
		double initialDistanceSquared = hunter.squaredDistanceTo(target);
		int[] selectorHoldTicks = {0};

		context.runAtEveryTick(() -> {
			List<Goal> moveGoals = GameTestEntityAccess.runningMoveGoals(hunter);
			if (!moveGoals.isEmpty()) {
				context.assertEquals(moveGoals.size(), 1, "at most one real selector goal may own MOVE");
				context.assertTrue(moveGoals.getFirst() instanceof CrossedTraversalGoal,
						"CrossedTraversalGoal must be the sole real V2 MOVE owner during ranged hold");
				selectorHoldTicks[0]++;
				context.assertTrue(hunter.getNavigation().isIdle(),
						"real traversal ticks must hold vanilla navigation while the Hunter can fire");
			}

			context.assertTrue(hunter.getTarget() == target, "ranged hold must retain the live target");
			context.assertTrue(hunter.getTraversalGoal().getConstructionStarts() == 0
					&& hunter.getTraversalGoal().getBreachStarts() == 0,
					"ranged hold must not escalate into terrain mutation");

			if (selectorHoldTicks[0] >= 10) {
				double horizontalDriftSquared = square(hunter.getX() - start.x) + square(hunter.getZ() - start.z);
				context.assertTrue(horizontalDriftSquared <= 0.25D,
						"AI-enabled ranged hold must not close by moving the Hunter");
				context.assertTrue(hunter.squaredDistanceTo(target) >= initialDistanceSquared - 1.0D,
						"AI-enabled ranged hold must not creep toward melee range");
				hunter.discard();
				target.discard();
				context.complete();
			}
		});
	}

	// Ranged-ready and crowd-yield exits reset escalation and return before
	// any probe, so construction-continuation state (which only exists to preserve escalation
	// evidence across the step onto a just-built support) could outlive the evidence it protects.
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_continuation_reset", tickLimit = 100)
	public void rangedReadyResetAlsoRetiresConstructionContinuation(TestContext context) {
		largeFlatArena(context);
		Crossed hunter = liveV2Actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(6, 9, 4));
		VillagerEntity target = fixedTarget(context, new BlockPos(16, 9, 4));
		hunter.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		hunter.setRangedShotsRemaining(8);
		hunter.setTarget(target);
		context.assertTrue(hunter.shouldUseRangedAttack(target), "fixture must begin in a clear Hunter firing window");
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		BlockPos support = hunter.getBlockPos().east().toImmutable();
		long[] seededAt = {Long.MIN_VALUE};
		context.runAtEveryTick(() -> {
			if (GameTestEntityAccess.runningMoveGoals(hunter).isEmpty()) { return; }
			if (seededAt[0] == Long.MIN_VALUE) {
				// Seed only once the real goal is running (start() clears it), exactly as
				// CrossedTraversalGoal#tickExactTask leaves it after a completed PLACE_BRIDGE.
				setTraversalField(traversal, "constructionContinuationStand", support);
				setTraversalField(traversal, "followingConstructionContinuation", true);
				seededAt[0] = context.getTick();
				return;
			}
			context.assertTrue(!traversal.isEscalationConfirmed(), "ranged-ready hold resets escalation");
			context.assertTrue(getTraversalField(traversal, "constructionContinuationStand") == null
							&& !(Boolean) getTraversalField(traversal, "followingConstructionContinuation"),
					"FIRST WRONG TRANSITION: an escalation reset left construction-continuation state that can later "
							+ "preserve stale failure evidence for an unrelated partial path to " + support.toShortString());
			hunter.discard();
			target.discard();
			context.complete();
		});
	}

	private static void setTraversalField(CrossedTraversalGoal traversal, String name, Object value) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); field.set(traversal, value);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	private static Object getTraversalField(CrossedTraversalGoal traversal, String name) {
		try {
			java.lang.reflect.Field field = CrossedTraversalGoal.class.getDeclaredField(name);
			field.setAccessible(true); return field.get(traversal);
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_backoff_selector", tickLimit = 160)
	public void v2NamedRangedBackoffMovesThroughRealGoalSelector(TestContext context) {
		largeFlatArena(context);
		Crossed ranged = liveV2Actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 4));
		VillagerEntity target = fixedTarget(context, new BlockPos(14, 9, 4));
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);

		double initialDistanceSquared = ranged.squaredDistanceTo(target);
		boolean[] sawTraversalOwner = {false};
		boolean[] sawRetreatPath = {false};
		double[] greatestDistanceSquared = {initialDistanceSquared};

		context.runAtEveryTick(() -> {
			List<Goal> moveGoals = GameTestEntityAccess.runningMoveGoals(ranged);
			if (!moveGoals.isEmpty()) {
				context.assertEquals(moveGoals.size(), 1, "dedicated ranged movement must have one real MOVE owner");
				context.assertTrue(moveGoals.getFirst() instanceof CrossedTraversalGoal,
						"CrossedTraversalGoal must remain the sole real V2 MOVE owner during backoff");
				sawTraversalOwner[0] = true;
			}

			Path path = ranged.getNavigation().getCurrentPath();
			if (path != null && path.getEnd() != null && path.reachesTarget()
					&& path.getEnd().getBlockPos().getSquaredDistance(target.getBlockPos()) > initialDistanceSquared) {
				sawRetreatPath[0] = true;
			}
			greatestDistanceSquared[0] = Math.max(greatestDistanceSquared[0], ranged.squaredDistanceTo(target));
			context.assertTrue(ranged.getTarget() == target, "dedicated ranged backoff must retain the live target");
			context.assertTrue(ranged.getTraversalGoal().getConstructionStarts() == 0
					&& ranged.getTraversalGoal().getBreachStarts() == 0,
					"dedicated ranged backoff must remain a natural-navigation action");

			if (greatestDistanceSquared[0] >= initialDistanceSquared + 9.0D) {
				context.assertTrue(sawTraversalOwner[0], "real GoalSelector must run CrossedTraversalGoal before backoff succeeds");
				context.assertTrue(sawRetreatPath[0], "real traversal must issue a complete bounded retreat path");
				ranged.discard();
				target.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_crowd_bridge_selector", required = true)
	public void v2CrowdYieldDrainsOneWideBridgeThroughSoleTraversalOwner(TestContext context) {
		largeFlatArena(context);
		final int laneZ = 7;
		final int bridgeStartX = 3;
		final int bridgeEndX = 16;
		// Count an actor as drained while its feet are still on the last one-wide
		// bridge block. Once it reaches the wide floor beyond the bridge, ordinary
		// vanilla collision avoidance may legitimately fan actors out and reorder
		// their X coordinates; that is outside the constricted-passage contract.
		final int exitX = bridgeEndX;
		for (int x = bridgeStartX; x <= bridgeEndX; x++) {
			for (int z = 1; z < 15; z++) {
				if (z != laneZ) {
					context.setBlockState(new BlockPos(x, 8, z), Blocks.AIR);
				}
			}
		}

		VillagerEntity target = fixedTarget(context, new BlockPos(22, 9, laneZ));
		List<Crossed> actors = new ArrayList<>();
		Crossed front = liveV2Actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(7, 9, laneZ));
		front.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		front.setRangedShotsRemaining(0);
		front.setTarget(target);
		Vec3d frontAnchor = front.getPos();
		actors.add(front);
		for (int x : new int[] {6, 5}) {
			Crossed actor = liveV2Actor(context, ModEntities.HUNTER_CROSSED,
					new BlockPos(x, 9, laneZ));
			actor.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			actor.setRangedShotsRemaining(0);
			actor.setTarget(target);
			actors.add(actor);
		}

		boolean[] sawConstricted = new boolean[actors.size()];
		boolean[] sawTraversalOwner = new boolean[actors.size()];
		boolean[] drained = new boolean[actors.size()];
		boolean[] sawYield = {false};
		boolean[] releasedFront = {false};
		int[] drainedCount = {0};
		double laneCenterZ = context.getAbsolutePos(new BlockPos(0, 9, laneZ)).getZ() + 0.5D;
		double exitWorldX = context.getAbsolutePos(new BlockPos(exitX, 9, laneZ)).getX();
		double bridgeFeetY = context.getAbsolutePos(new BlockPos(0, 9, laneZ)).getY();

		context.runAtEveryTick(() -> {
			if (!releasedFront[0]) {
				// Keep one real V2 actor fixed long enough to create an actual no-progress
				// queue. This neutralizes collision creep without bypassing follower AI.
				front.setPosition(frontAnchor.x, frontAnchor.y, frontAnchor.z);
				front.setVelocity(Vec3d.ZERO);
			}
			for (int i = 0; i < actors.size(); i++) {
				Crossed actor = actors.get(i);
				if (drained[i]) {
					continue;
				}

				context.assertTrue(actor.isAlive() && actor.getY() >= bridgeFeetY - 0.1D,
						"crowd yielding must never push an active V2 actor off the narrow bridge");
				context.assertTrue(Math.abs(actor.getZ() - laneCenterZ) < 0.8D,
						"one-wide bridge queue must stay on its supported lane");
				sawConstricted[i] |= actor.isInConstrictedPassageToward(target);
				sawYield[0] |= actor.isCrowdPassageYielding();

				List<Goal> moveGoals = GameTestEntityAccess.runningMoveGoals(actor);
				if (!moveGoals.isEmpty()) {
					context.assertEquals(moveGoals.size(), 1,
							"crowded V2 traversal must never run a second MOVE owner");
					context.assertTrue(moveGoals.getFirst() instanceof CrossedTraversalGoal,
							"CrossedTraversalGoal must remain the sole real MOVE owner while the bridge drains");
					sawTraversalOwner[i] = true;
				}

				if (actor.getX() >= exitWorldX) {
					context.assertTrue(sawConstricted[i], "each actor must actually traverse constricted bridge geometry");
					context.assertTrue(sawTraversalOwner[i], "each actor must run through the real V2 GoalSelector");
					drained[i] = true;
					drainedCount[0]++;
					actor.discard();
				}
			}
			if (!releasedFront[0] && sawYield[0]) {
				releasedFront[0] = true;
			}
			if (drainedCount[0] == actors.size()) {
				context.assertTrue(sawYield[0],
						"the packed one-wide bridge must exercise bounded V2 crowd yielding before it drains");
				target.discard();
				context.complete();
			}
		});
	}


	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_crowd_unsupported_idle", tickLimit = 60, required = true)
	public void v2CrowdRejectsStationaryUnsupportedLegacyActor(TestContext context) {
		largeFlatArena(context);
		final int laneZ = 7;
		for (int x = 3; x <= 16; x++) {
			for (int z = 1; z < 15; z++) {
				if (z != laneZ) { context.setBlockState(new BlockPos(x, 8, z), Blocks.AIR); }
			}
		}
		VillagerEntity target = fixedTarget(context, new BlockPos(22, 9, laneZ));
		Crossed rear = liveV2Actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(7, 9, laneZ));
		Crossed front = liveV2Actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(8, 9, laneZ));
		for (Crossed actor : List.of(rear, front)) {
			actor.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			actor.setRangedShotsRemaining(0);
			actor.setTarget(target);
		}
		Vec3d rearAnchor = rear.getPos().add(0.0D, 0.25D, 0.0D);
		Vec3d frontAnchor = front.getPos();
		int[] physicalWitnessTicks = {0};
		context.runAtEveryTick(() -> {
			rear.setPosition(rearAnchor.x, rearAnchor.y, rearAnchor.z);
			rear.setVelocity(Vec3d.ZERO);
			front.setPosition(frontAnchor.x, frontAnchor.y, frontAnchor.z);
			front.setVelocity(Vec3d.ZERO);
			context.assertTrue(rear.isAlive() && front.isAlive()
					&& rear.getTarget() == target && front.getTarget() == target
					&& rear.isInConstrictedPassageToward(target) && front.isInConstrictedPassageToward(target)
					&& rear.squaredDistanceTo(front) <= 2.25D
					&& !rear.isOnGround() && !rear.isInFluid()
					&& !rear.getWorld().getBlockCollisions(rear,
							rear.getBoundingBox().offset(0.0D, -0.01D, 0.0D)).iterator().hasNext(),
					"INVALID_CROWD_UNSUPPORTED no stationary unsupported constrained witness");
			if (rear.getNavigation().isIdle() && !rear.getMoveControl().isMoving()) {
				physicalWitnessTicks[0]++;
			}
			context.assertTrue(!rear.isCrowdPassageYielding(),
					"CROWD_UNSUPPORTED_RED unsupported actor acquired crowd yield");
			if (context.getTick() >= 30) {
				context.assertTrue(physicalWitnessTicks[0] >= 24,
						"INVALID_CROWD_UNSUPPORTED insufficient idle unsupported ticks");
				com.branrod.crossednomad.CrossedNomad.LOGGER.info(
						"CROWD_UNSUPPORTED_PASS tick={} idleUnsupportedTicks={} gap=0.25",
						context.getTick(), physicalWitnessTicks[0]);
				rear.discard();
				front.discard();
				target.discard();
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "navigation_request_scope", tickLimit = 120)
	public void nonCrossedNavigationRetainsVanillaBehaviorAndZeroRequestRevision(TestContext context) {
		largeFlatArena(context);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(4, 9, 4));
		villager.setPersistent();
		EntityNavigation navigation = villager.getNavigation();
		CrossedNavigationRequest request = (CrossedNavigationRequest) navigation;
		context.assertEquals(request.crossedNomad$getRequestRevision(), 0L,
				"non-Crossed navigation bookkeeping must begin inert");

		BlockPos destination = context.getAbsolutePos(new BlockPos(12, 9, 4));
		Vec3d start = villager.getPos();
		boolean[] requestIssued = {false};

		context.runAtEveryTick(() -> {
			context.assertEquals(request.crossedNomad$getRequestRevision(), 0L,
					"non-Crossed vanilla navigation ticks must never mutate Crossed request state");
			if (!requestIssued[0] && context.getTick() >= 2L && villager.isOnGround()) {
				context.assertTrue(navigation.startMovingTo(
						destination.getX() + 0.5D,
						destination.getY(),
						destination.getZ() + 0.5D,
						1.0D),
						"ordinary grounded villager navigation must still accept a vanilla movement request");
				context.assertEquals(request.crossedNomad$getRequestRevision(), 0L,
						"non-Crossed startMovingAlong instrumentation must remain behaviorally inert");
				requestIssued[0] = true;
			}
			double horizontalTravelSquared = square(villager.getX() - start.x) + square(villager.getZ() - start.z);
			if (requestIssued[0] && horizontalTravelSquared >= 4.0D) {
				navigation.stop();
				context.assertTrue(navigation.isIdle(), "ordinary villager navigation must still stop normally");
				context.assertEquals(request.crossedNomad$getRequestRevision(), 0L,
						"non-Crossed stop instrumentation must remain behaviorally inert");
				villager.discard();
				context.complete();
			}
			if (context.getTick() == 100L) {
				context.throwGameTestException("non-Crossed vanilla navigation stalled: issued="
						+ requestIssued[0] + " grounded=" + villager.isOnGround()
						+ " travel2=" + horizontalTravelSquared + " revision=" + request.crossedNomad$getRequestRevision());
			}
		});
	}

	private static Crossed liveV2Actor(
			TestContext context,
			EntityType<? extends Crossed> type,
			BlockPos pos) {
		Crossed mob = context.spawnEntity(type, pos);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.setPersistent();
		return mob;
	}

	private static VillagerEntity fixedTarget(TestContext context, BlockPos pos) {
		VillagerEntity target = context.spawnEntity(EntityType.VILLAGER, pos);
		target.setAiDisabled(true);
		target.setInvulnerable(true);
		target.setPersistent();
		return target;
	}

	private static void largeFlatArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 8, z), Blocks.BEDROCK);
				for (int y = 9; y < 15; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (BlockPos pos : new BlockPos[] {
				new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15) }) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

	private static double square(double value) {
		return value * value;
	}
}
