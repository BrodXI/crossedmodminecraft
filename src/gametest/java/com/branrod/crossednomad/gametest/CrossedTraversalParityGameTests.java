package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameMode;

/** Focused parity regressions added before the Phase 6 cutover. */
public final class CrossedTraversalParityGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final int MAX_PROBE_ADMISSION_WAIT_TICKS = 24;
	private static VillageWarningEvidenceIsolation.Snapshot warningEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot activityObjectiveEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot hunterPriorityEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot namedPriorityEvidenceBeforeBatch;
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_v2_parity_test", Comparator.comparingLong(ChunkPos::toLong), 600);

	@BeforeBatch(batchId = "v2_warning_acquisition_search")
	public void captureWarningEvidence(ServerWorld world) {
		warningEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "v2_warning_acquisition_search")
	public void restoreWarningEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = warningEvidenceBeforeBatch;
		warningEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "v2_activity_objective")
	public void captureActivityObjectiveEvidence(ServerWorld world) {
		activityObjectiveEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "v2_activity_objective")
	public void restoreActivityObjectiveEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = activityObjectiveEvidenceBeforeBatch;
		activityObjectiveEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "v2_hunter_warning_activity_priority")
	public void captureHunterPriorityEvidence(ServerWorld world) {
		hunterPriorityEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "v2_hunter_warning_activity_priority")
	public void restoreHunterPriorityEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = hunterPriorityEvidenceBeforeBatch;
		hunterPriorityEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "v2_named_warning_activity_priority")
	public void captureNamedPriorityEvidence(ServerWorld world) {
		namedPriorityEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "v2_named_warning_activity_priority")
	public void restoreNamedPriorityEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = namedPriorityEvidenceBeforeBatch;
		namedPriorityEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_dynamic_role_speed")
	public void pursuitSpeedReadsCurrentCrewRoleInsteadOfConstructionTimeRole(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		VillagerEntity target = target(context, new BlockPos(5, 2, 3));
		named.setAiDisabled(true);
		UUID crew = UUID.randomUUID();
		named.assignCrewRole(crew, null, CrewRole.RANGED);
		named.setTarget(target);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		traversal.start();
		traversal.tick();
		context.assertEquals(traversal.getObjective().speed(), 1.02D, "RANGED role resolves its current pursuit speed");
		named.assignCrewRole(crew, null, CrewRole.NORMAL);
		traversal.tick();
		context.assertEquals(traversal.getObjective().speed(), 1.16D, "runtime role change is not frozen into V2 providers");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_recalculated_role_speed", tickLimit = 60)
	public void roleSpeedUpdatesRecalculatedOwnedRequestButPreservesExternalCommand(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		// Tick the real traversal and navigator explicitly so the short fixture cannot be
		// consumed before vanilla's recalculation cooldown expires.
		named.setAiDisabled(true);
		named.setOnGround(true);
		UUID crew = UUID.randomUUID();
		named.assignCrewRole(crew, null, CrewRole.RANGED);
		named.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		named.setTarget(target);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		traversal.start();
		awaitFreshProbe(context, traversal, traversal.getFreshProbeCount(), 0, () -> {
			var navigation = named.getNavigation();
			Path original = navigation.getCurrentPath();
			context.assertTrue(original != null && original.reachesTarget(), "traversal installs a complete owned path");
			CrossedNavigationRequest request = (CrossedNavigationRequest) navigation;
			long revision = request.crossedNomad$getRequestRevision();
			navigation.tick();
				context.assertEquals(named.getMoveControl().getSpeed(), 1.02D, "navigator forwards the initial role speed");
			context.runAtTick(context.getTick() + 25L, () -> {
				named.setOnGround(true);
				navigation.recalculatePath();
				Path recalculated = navigation.getCurrentPath();
				context.assertTrue(recalculated != null && recalculated != original && recalculated.reachesTarget(),
						"vanilla recalculation replaces the Path with a complete route");
				context.assertEquals(request.crossedNomad$getRequestRevision(), revision, "recalculation preserves request ownership");
				named.assignCrewRole(crew, null, CrewRole.NORMAL);
				traversal.tick();
				context.assertTrue(navigation.getCurrentPath() == recalculated, "speed refresh preserves the recalculated route");
				context.assertEquals(request.crossedNomad$getRequestRevision(), revision, "speed refresh issues no replacement command");
				navigation.tick();
				context.assertEquals(named.getMoveControl().getSpeed(), 1.16D, "navigator forwards the new role speed after recalculation");

				context.assertTrue(navigation.startMovingAlong(recalculated, 0.8D), "external command reuses the same path");
				long externalRevision = request.crossedNomad$getRequestRevision();
				context.assertTrue(externalRevision != revision, "external command changes ownership");
				named.assignCrewRole(crew, null, CrewRole.RANGED);
				named.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				traversal.tick();
				context.assertEquals(traversal.getObjective().speed(), 1.02D, "external-command control still resolves the changed role");
				context.assertEquals(request.crossedNomad$getRequestRevision(), externalRevision, "external command remains active");
				navigation.tick();
				context.assertEquals(named.getMoveControl().getSpeed(), 0.8D, "traversal must not change external command speed");
				traversal.stop();
				named.discard();
				target.discard();
				context.complete();
			});
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_complete_path_clears_exhausted_partial", tickLimit = 60, required = true)
	public void completeVanillaRouteClearsStaleExhaustedPartialEndpoints(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		VillagerEntity target = target(context, new BlockPos(6, 2, 3));
		named.setAiDisabled(true);
		named.setOnGround(true);
		named.setTarget(target);

		CrossedTraversalGoal traversal = named.getTraversalGoal();
		traversal.start();
		awaitFreshProbe(context, traversal, traversal.getFreshProbeCount(), 0, () -> {
			Path firstComplete = named.getNavigation().getCurrentPath();
			context.assertTrue(firstComplete != null && firstComplete.reachesTarget(),
					"fixture must establish the unchanged objective with a genuine complete vanilla route");

			Set<BlockPos> exhausted = exhaustedPartialEnds(traversal);
			BlockPos staleEndpoint = context.getAbsolutePos(new BlockPos(3, 2, 3));
			exhausted.add(staleEndpoint);
			context.assertTrue(exhausted.contains(staleEndpoint),
					"fixture must inject topology-specific dead-end memory only after the objective is established");

			long firstProbeCount = traversal.getFreshProbeCount();
			awaitFreshProbe(context, traversal, firstProbeCount, 0, () -> {
				Path secondComplete = named.getNavigation().getCurrentPath();
				context.assertTrue(secondComplete != null && secondComplete.reachesTarget(),
						"unchanged objective must still have a complete vanilla route on the second admitted probe");
				context.assertTrue(exhausted.isEmpty(),
						"a complete vanilla route proves the old partial dead-end evidence stale and must retire it");
				traversal.stop();
				named.discard();
				target.discard();
				context.complete();
			});
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_leader_focus", tickLimit = 80)
	public void validatedCrewLeaderFocusBecomesFollowerPursuit(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		NamedCrewCrossedEntity follower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 3));
		VillagerEntity target = target(context, new BlockPos(3, 2, 5));
		leader.setAiDisabled(true);
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		follower.setPersistedCohesionValue(30);
		GameTestEntityAccess.clearTargetGoals(follower);
		leader.setTarget(target);
		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		context.assertTrue(follower.getCohesionState().name().equals("CHAOTIC"),
				"fixture must exercise CHAOTIC Named leader focus");
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (follower.getTarget() == target && objective != null && objective.target() == target) {
				boolean scheduled = GameTestEntityAccess.runningMoveGoals(follower).contains(traversal);
				leader.discard(); follower.discard(); target.discard();
				context.assertTrue(scheduled, "real GoalSelector must schedule traversal as the sole leader-focus MOVE owner");
				context.complete();
			} else if (context.getTick() == 60L) {
				leader.discard(); follower.discard(); target.discard();
				context.throwGameTestException("CHAOTIC Named follower never adopted leader focus through the real GoalSelector");
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_generic_chaotic_leader_focus")
	public void genericChaoticFollowerDoesNotAdoptLeaderTarget(TestContext context) {
		arena(context);
		var leader = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 3));
		var follower = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(4, 2, 3));
		VillagerEntity target = target(context, new BlockPos(3, 2, 5));
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		follower.setPersistedCohesionValue(30);
		leader.setTarget(target);
		context.assertTrue(follower.getCohesionState().name().equals("CHAOTIC"),
				"fixture must exercise generic CHAOTIC leader-support behavior");

		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		traversal.start();
		traversal.tick();
		context.assertTrue(follower.getTarget() == null,
				"generic CHAOTIC followers must retain legacy refusal to copy a hunt leader live target");
		traversal.stop();
		leader.discard();
		follower.discard();
		target.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_named_player_priority")
	public void namedFollowerKeepsLivePlayerTargetOverCrewLeaderFocus(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		NamedCrewCrossedEntity follower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 3));
		VillagerEntity leaderTarget = target(context, new BlockPos(3, 2, 5));
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		BlockPos playerPos = context.getAbsolutePos(new BlockPos(5, 2, 3));
		player.refreshPositionAndAngles(playerPos.getX() + 0.5D, playerPos.getY(), playerPos.getZ() + 0.5D, 0.0F, 0.0F);
		player.setInvulnerable(true);
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		leader.setTarget(leaderTarget);
		follower.setTarget(player);

		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		traversal.start();
		traversal.tick();
		context.assertTrue(follower.getTarget() == player,
				"a Named follower's live player target must outrank crew-leader target adoption");
		context.assertTrue(traversal.getObjective() != null && traversal.getObjective().target() == player,
				"traversal pursuit must remain bound to the live player target");
		traversal.stop();
		leader.discard();
		follower.discard();
		leaderTarget.discard();
		player.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_player_priority", tickLimit = 80)
	public void farNamedFollowerKeepsLivePlayerPursuitAboveFormation(TestContext context) {
		largeFlatArena(context);
		NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(31, 9, 14));
		NamedCrewCrossedEntity follower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(1, 9, 1));
		leader.setAiDisabled(true);
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
		GameTestEntityAccess.clearTargetGoals(follower);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		BlockPos playerPos = context.getAbsolutePos(new BlockPos(5, 9, 1));
		player.refreshPositionAndAngles(playerPos.getX() + 0.5D, playerPos.getY(), playerPos.getZ() + 0.5D, 0.0F, 0.0F);
		player.setInvulnerable(true);
		follower.setTarget(player);
		context.assertTrue(follower.squaredDistanceTo(leader) > 1024.0D,
				"fixture must put the Named follower beyond the live-player formation hard-return boundary");
		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null) {
				context.assertTrue(objective.kind() == TraversalObjective.Kind.PURSUIT && objective.target() == player,
						"live player pursuit must resolve before far-formation rejoin");
				var moveGoals = GameTestEntityAccess.runningMoveGoals(follower);
				context.assertTrue(moveGoals.size() == 1 && moveGoals.contains(traversal),
						"player pursuit remains under the sole V2 traversal MOVE owner");
				leader.discard(); follower.discard(); player.discard(); context.complete();
			} else if (context.getTick() == 60L) {
				leader.discard(); follower.discard(); player.discard();
				context.throwGameTestException("far Named follower never resolved its live-player pursuit objective");
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_named_operation_rejoin_release")
	public void namedOperationRejoinReleasesAtLegacyObjectiveHardReturn(TestContext context) {
		largeFlatArena(context);
		NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(30, 9, 4));
		NamedCrewCrossedEntity follower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 9, 4));
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.GUARD);
		follower.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(18, 9, 4)), 600L);
		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		traversal.start();
		traversal.tick();
		TraversalObjective outside = traversal.getObjective();
		context.assertTrue(outside != null && outside.kind() == TraversalObjective.Kind.GROUP_REJOIN,
				"Named operation follower beyond 576 squared must hard-return to its crew leader");
		context.assertEquals(outside.arrivalDistanceSquared(), 576.0D,
				"operation rejoin keeps the legacy objective hard-return release radius");

		BlockPos inside = context.getAbsolutePos(new BlockPos(7, 9, 4));
		follower.refreshPositionAndAngles(inside.getX() + 0.5D, inside.getY(), inside.getZ() + 0.5D, 0.0F, 0.0F);
		follower.setOnGround(true);
		traversal.tick();
		TraversalObjective released = traversal.getObjective();
		context.assertTrue(released != null && released.kind() == TraversalObjective.Kind.HUNT,
				"inside the 576 squared hard-return boundary, traversal releases rejoin back to the operation objective");
		traversal.stop();
		leader.discard();
		follower.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_safety_certification")
	public void unchangedLiveRouteReusesFullSafetyCertification(TestContext context) {
		arena(context);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		hunter.setVillageWarningInvestigationTarget(context.getAbsolutePos(new BlockPos(5, 2, 3)), 300L);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		traversal.start();
		awaitFreshProbe(context, traversal, traversal.getFreshProbeCount(), 0, () -> {
			int certified = traversal.getFullSafetyScanCount();
			context.assertTrue(certified > 0 && hunter.getNavigation().getCurrentPath() != null,
					"first admitted live route receives a full safety certification");
			traversal.tick();
			context.assertEquals(traversal.getFullSafetyScanCount(), certified,
					"same route/objective/revisions reuse certification while immediate safety still runs");
			traversal.stop();
			hunter.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_objective", tickLimit = 100)
	public void namedScoutActivityBecomesTraversalObjectiveWithoutAnotherMoveGoal(TestContext context) {
		largeFlatArena(context);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 9, 3));
		scout.setOnGround(true);
		GameTestEntityAccess.clearTargetGoals(scout);
		scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
		var before = ActivitySignManager.getNearbySigns(context.getWorld(), scout.getBlockPos(), 80, 512);
		BlockPos sign = null;
		for (int x : new int[]{10, 18, 26}) {
			for (int z : new int[]{3, 12}) {
				BlockPos candidate = context.getAbsolutePos(new BlockPos(x, 9, z));
				boolean merge = before.stream().anyMatch(existing -> existing.getType() == ActivitySign.Type.COMBAT
						&& existing.getPos().getSquaredDistance(candidate) <= 64.0D);
				if (!merge) { sign = candidate; break; }
			}
			if (sign != null) { break; }
		}
		if (sign == null) {
			scout.discard();
			context.throwGameTestException("could not isolate a new COMBAT activity sign from pre-existing shared evidence");
			return;
		}
		ActivitySignManager.recordSign(context.getWorld(), sign, ActivitySign.Type.COMBAT, 100.0D);
		ActivitySign created = ActivitySignManager.getNearbySigns(context.getWorld(), sign, 16, 64).stream()
				.filter(candidate -> candidate.getType() == ActivitySign.Type.COMBAT && !before.contains(candidate))
				.findFirst().orElse(null);
		if (created == null) {
			scout.discard();
			context.throwGameTestException("activity fixture did not create an isolated COMBAT sign");
			return;
		}
		context.assertTrue(scout.squaredDistanceTo(
				created.getPos().getX() + 0.5D, created.getPos().getY(), created.getPos().getZ() + 0.5D) > 20.25D,
				"activity acquisition fixture must begin outside the post-arrival sweep threshold");
		context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(scout, created.getPos(), 10, 5).isPresent(),
				"activity acquisition fixture must provide reachable evidence exactly as legacy canStart requires");
		CrossedTraversalGoal traversal = scout.getTraversalGoal();
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.ACTIVITY) {
				boolean scheduled = GameTestEntityAccess.runningMoveGoals(scout).contains(traversal);
				traversal.stop(); scout.discard(); ActivitySignManager.discardSign(context.getWorld(), created);
				context.assertTrue(scheduled, "real GoalSelector must schedule traversal for scout activity");
				context.complete();
			} else if (context.getTick() == 80L) {
				traversal.stop(); scout.discard(); ActivitySignManager.discardSign(context.getWorld(), created);
				context.throwGameTestException("real GoalSelector never acquired the isolated scout activity sign");
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_hunter_warning_activity_priority", tickLimit = 100)
	public void hunterActivityKeepsLegacyPriorityOverOverlappingVillageWarning(TestContext context) {
		largeFlatArena(context);
		BlockPos bellPos = createWarningAndActivityEvidence(context);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 9, 8));
		hunter.setOnGround(true);
		GameTestEntityAccess.clearTargetGoals(hunter);
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null) {
				if (objective.kind() == TraversalObjective.Kind.INVESTIGATION) {
					hunter.discard();
					context.throwGameTestException("Hunter warning objective preempted its legacy-higher-priority activity sign");
					return;
				}
				if (objective.kind() == TraversalObjective.Kind.ACTIVITY) {
					context.assertTrue(!hunter.hasActiveVillageWarningInvestigation(),
							"lower-priority warning provider must not activate before Hunter activity");
					context.assertTrue(objective.position().getSquaredDistance(context.getAbsolutePos(bellPos)) <= 196.0D,
							"Hunter activity must come from the warning-created disturbance evidence");
					hunter.discard(); context.complete();
				}
			} else if (context.getTick() == 80L) {
				hunter.discard();
				context.throwGameTestException("Hunter never resolved overlapping warning/activity evidence");
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_named_warning_activity_priority", tickLimit = 100)
	public void namedScoutWarningKeepsSamePriorityRegistrationOrderOverActivity(TestContext context) {
		largeFlatArena(context);
		createWarningAndActivityEvidence(context);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 8));
		GameTestEntityAccess.clearTargetGoals(scout);
		scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
		CrossedTraversalGoal traversal = scout.getTraversalGoal();
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null) {
				if (objective.kind() == TraversalObjective.Kind.ACTIVITY) {
					scout.discard();
					context.throwGameTestException("Named Scout activity jumped ahead of same-priority earlier warning registration");
					return;
				}
				if (objective.kind() == TraversalObjective.Kind.INVESTIGATION) {
					context.assertTrue(scout.hasActiveVillageWarningInvestigation(),
							"Named Scout warning-first objective must activate the real warning investigation");
					scout.discard(); context.complete();
				}
			} else if (context.getTick() == 80L) {
				scout.discard();
				context.throwGameTestException("Named Scout never resolved overlapping warning/activity evidence");
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_reachable_admission")
	public void loadedButUnreachableWarningIsNotAdmittedOrDeleted(TestContext context) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = VillageWarningEvidenceIsolation.capture(context.getWorld());
		try {
			largeFlatArena(context);
			BlockPos bell = new BlockPos(16, 9, 8);
			context.setBlockState(bell, Blocks.BELL);
			VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(15, 9, 8));
			var warningSource = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(17, 9, 8));
			warningSource.setAiDisabled(true);
			VillagePressureManager.tryWarnFromVillager(villager, warningSource);
			BlockPos absoluteBell = context.getAbsolutePos(bell);
			context.assertTrue(VillagePressureManager.findRecentWarning(context.getWorld(), absoluteBell, 4).isPresent(),
					"fixture must publish a reachable warning before sealing its investigation area");
			villager.discard();
			warningSource.discard();

			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					if (Math.abs(dx) != 3 && Math.abs(dz) != 3) {
						continue;
					}
					BlockPos wall = bell.add(dx, 0, dz);
					context.setBlockState(wall, Blocks.BEDROCK);
					context.setBlockState(wall.up(), Blocks.BEDROCK);
				}
			}

			var pack = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(8, 9, 8));
			pack.setAiDisabled(true);
			GameTestEntityAccess.clearTargetGoals(pack);
			context.assertTrue(CrossedNavigationHelper.findNearestLoadedGroundPos(
					context.getWorld(), absoluteBell, 10, 5).isPresent(),
					"fixture must distinguish loaded ground from actual reachable admission");
			context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(pack, absoluteBell, 10, 5).isEmpty(),
					"sealed warning area must have no bounded reachable investigation stand");
			CrossedTraversalGoal traversal = pack.getTraversalGoal();
			traversal.start();
			traversal.tick();
			TraversalObjective objective = traversal.getObjective();
			context.assertTrue(objective == null || objective.kind() != TraversalObjective.Kind.INVESTIGATION,
					"V2 warning admission must reject loaded-but-unreachable warning evidence like legacy");
			context.assertTrue(!pack.hasActiveVillageWarningInvestigation(),
					"rejected warning evidence must not activate entity warning state");
			context.assertTrue(VillagePressureManager.findRecentWarning(context.getWorld(), absoluteBell, 4).isPresent(),
					"one investigator rejecting a warning must not delete the shared warning");
			traversal.stop();
			pack.discard();
		} finally {
			snapshot.restore(context.getWorld());
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_named_provider_lifecycle")
		public void namedPriorActivityDoesNotResumeAfterOperationArrival(TestContext context) {
			VillageWarningEvidenceIsolation.Snapshot snapshot = VillageWarningEvidenceIsolation.capture(context.getWorld());
			NamedCrewCrossedEntity scout = null;
			try {
				largeFlatArena(context);
				scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 9, 8));
				scout.setAiDisabled(true);
				scout.setOnGround(true);
				scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
			GameTestEntityAccess.clearTargetGoals(scout);
				BlockPos activityPos = context.getAbsolutePos(new BlockPos(14, 9, 8));
				ActivitySignManager.recordSign(context.getWorld(), activityPos, ActivitySign.Type.COMBAT, 100.0D);
				context.assertTrue(scout.squaredDistanceTo(
						activityPos.getX() + 0.5D, activityPos.getY(), activityPos.getZ() + 0.5D) > 20.25D,
						"lifecycle fixture must establish ACTIVITY before its post-arrival sweep phase");
				context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(scout, activityPos, 10, 5).isPresent(),
						"lifecycle fixture activity evidence must be reachable exactly as legacy canStart requires");
				CrossedTraversalGoal traversal = scout.getTraversalGoal();
			traversal.start();
			traversal.tick();
			context.assertTrue(traversal.getObjective() != null
					&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
					"fixture must first establish active Named priority-7 ACTIVITY ownership");

			scout.setHuntingPartyId(UUID.randomUUID());
			scout.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(24, 9, 8)), 600L);
			traversal.tick();
			context.assertTrue(traversal.getObjective() != null
					&& traversal.getObjective().kind() == TraversalObjective.Kind.HUNT,
					"active operation must take the Named priority-7 slot and retire prior ACTIVITY state");
			scout.markHuntingPartyInvestigationReached();
			traversal.tick();
			TraversalObjective afterReached = traversal.getObjective();
			context.assertTrue(scout.hasActiveHuntingPartyInvestigation()
					&& scout.hasMarkedHuntingPartyInvestigationReached(),
					"fixture must preserve the reached operation state after strict HUNT travel retirement");
			context.assertTrue(afterReached == null || afterReached.kind() != TraversalObjective.Kind.HUNT,
					"marked-reached HUNT raw travel must remain retired");
			context.assertTrue(afterReached == null || afterReached.kind() != TraversalObjective.Kind.ACTIVITY,
					"Named prior ACTIVITY must not resume while the reached hunting investigation still owns legacy priority 7");
			traversal.stop();
		} finally {
			if (scout != null) {
				scout.discard();
			}
			snapshot.restore(context.getWorld());
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_named_provider_lifecycle")
	public void namedPriorWarningDoesNotResumeFromEntityStateAfterOperationArrival(TestContext context) {
		largeFlatArena(context);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 9, 8));
		try {
			scout.setAiDisabled(true);
			scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
			GameTestEntityAccess.clearTargetGoals(scout);
			BlockPos warningTarget = context.getAbsolutePos(new BlockPos(11, 9, 8));
			scout.setVillageWarningInvestigationTarget(warningTarget, 700L);
			CrossedTraversalGoal traversal = scout.getTraversalGoal();
			traversal.start();
			traversal.tick();
			context.assertTrue(traversal.getObjective() != null
					&& traversal.getObjective().kind() == TraversalObjective.Kind.INVESTIGATION,
					"fixture must first establish active Named priority-7 warning ownership");

			scout.setHuntingPartyId(UUID.randomUUID());
			scout.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(24, 9, 8)), 600L);
			traversal.tick();
			context.assertTrue(traversal.getObjective() != null
					&& traversal.getObjective().kind() == TraversalObjective.Kind.HUNT,
					"active operation must take the Named priority-7 slot and retire prior warning ownership");
			scout.markHuntingPartyInvestigationReached();
			traversal.tick();
			TraversalObjective afterReached = traversal.getObjective();
			context.assertTrue(scout.hasActiveVillageWarningInvestigation(),
					"provider retirement must not erase the entity warning TTL solely to enforce scheduler parity");
			context.assertTrue(afterReached == null || afterReached.kind() != TraversalObjective.Kind.HUNT,
					"marked-reached HUNT raw travel must remain retired");
			context.assertTrue(afterReached == null || afterReached.kind() != TraversalObjective.Kind.INVESTIGATION,
					"stopped Named warning provider must not resurrect solely from retained entity warning state");
			traversal.stop();
		} finally {
			scout.discard();
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_leader_support_reached")
	public void reachedLeaderWarningCannotPreemptFollowerOperation(TestContext context) {
		largeFlatArena(context);
		var leader = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(10, 9, 8));
		var follower = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(8, 9, 8));
		try {
			leader.setAiDisabled(true);
			follower.setAiDisabled(true);
			GameTestEntityAccess.clearTargetGoals(leader);
			GameTestEntityAccess.clearTargetGoals(follower);
			UUID party = UUID.randomUUID();
			leader.setHuntingPartyId(party);
			leader.makeHuntLeader(leader.getRandom(), false);
			follower.setHuntingPartyId(party);
			follower.setHuntingPartyLeader(leader);
			BlockPos warningTarget = context.getAbsolutePos(new BlockPos(12, 9, 8));
			BlockPos operationTarget = context.getAbsolutePos(new BlockPos(24, 9, 8));
			leader.setVillageWarningInvestigationTarget(warningTarget, 700L);
			leader.setHuntingPartyInvestigationTarget(operationTarget, 600L);
			leader.markHuntingPartyInvestigationReached();
			follower.setHuntingPartyInvestigationTarget(operationTarget, 600L);
			CrossedTraversalGoal traversal = follower.getTraversalGoal();
			traversal.start();
			traversal.tick();
			TraversalObjective objective = traversal.getObjective();
			context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.HUNT,
					"reached leader warning must not preempt the follower's still-active operation travel");
			context.assertTrue(objective.kind() != TraversalObjective.Kind.INVESTIGATION,
					"retained leader warning state cannot resurrect through leader support while operation owns priority");
			traversal.stop();
		} finally {
			leader.discard();
			follower.discard();
		}
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_leader_support_reached_hunt")
	public void reachedLeaderHuntDoesNotLeakRetainedWarningIntoTravelingFollower(TestContext context) {
		largeFlatArena(context);
		var leader = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(10, 9, 8));
		var follower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(8, 9, 8));
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);
		GameTestEntityAccess.clearTargetGoals(leader);
		GameTestEntityAccess.clearTargetGoals(follower);

		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);

		leader.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(24, 9, 8)), 600L);
		leader.markHuntingPartyInvestigationReached();
		leader.setVillageWarningInvestigationTarget(context.getAbsolutePos(new BlockPos(12, 9, 8)), 700L);
		follower.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(26, 9, 8)), 600L);

		context.assertTrue(leader.hasActiveHuntingPartyInvestigation()
				&& leader.hasMarkedHuntingPartyInvestigationReached()
				&& leader.hasActiveVillageWarningInvestigation(),
				"fixture must retain warning state on a reached-but-still-active leader hunt");
		context.assertTrue(follower.isTravelingToHuntingGoal(),
				"same-operation follower must still be traveling its own hunt objective");
		context.assertTrue(follower.squaredDistanceTo(leader) < 100.0D,
				"fixture keeps follower near the leader so formation does not mask leaderSupport semantics");

		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		traversal.start();
		traversal.tick();
		TraversalObjective objective = traversal.getObjective();
		context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.HUNT,
				"reached leader HUNT must terminate leaderSupport instead of leaking retained warning INVESTIGATION");
		context.assertTrue(objective.position().equals(follower.getHuntingPartyInvestigationTarget()),
				"follower must preserve its own same-operation HUNT destination after leader reaches its objective");
		traversal.stop();
		leader.discard();
		follower.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_village_disruption", tickLimit = 260)
	public void reachedOperationDisruptionExecutesUnderTraversalAuthority(TestContext context) {
		arena(context);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		named.setOnGround(true);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setHuntingPartyInvestigationTarget(named.getBlockPos(), 1200L);
		named.markHuntingPartyInvestigationReached();
		BlockPos relativeDoor = new BlockPos(3, 2, 3);
		context.setBlockState(relativeDoor,
				Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		context.setBlockState(relativeDoor.up(),
				Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		boolean[] sawScheduledDisruption = {false};
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.VILLAGE_DISRUPTION
					&& GameTestEntityAccess.runningMoveGoals(named).contains(traversal)) {
				sawScheduledDisruption[0] = true;
			}
			if (sawScheduledDisruption[0] && context.getBlockState(relativeDoor).isAir()) {
				named.discard();
				context.complete();
			} else if (context.getTick() == 230L) {
				named.discard();
				context.throwGameTestException("scheduled V2 village disruption did not acquire and finish its advisory break");
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_acquisition_search", tickLimit = 220)
	public void recentBellWarningIsAcquiredAndSweptByScheduledTraversal(TestContext context) {
		largeFlatArena(context);
		BlockPos bellPos = new BlockPos(12, 9, 8);
		context.setBlockState(bellPos, Blocks.BELL);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(11, 9, 8));
		var warningSource = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(13, 9, 8));
		warningSource.setAiDisabled(true);
		VillagePressureManager.tryWarnFromVillager(villager, warningSource);
		context.assertTrue(VillagePressureManager.findRecentWarning(
				context.getWorld(), context.getAbsolutePos(bellPos), 4).isPresent(),
				"fixture must create a real recent bell warning");
		villager.discard(); warningSource.discard();

		var investigator = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 8));
		investigator.setOnGround(true);
		GameTestEntityAccess.clearTargetGoals(investigator);
			CrossedTraversalGoal traversal = investigator.getTraversalGoal();
			boolean[] sawScheduledSweep = {false};
			boolean[] sawScheduledSweepPath = {false};
			context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
				sawScheduledSweep[0] = true;
				context.assertTrue(GameTestEntityAccess.runningMoveGoals(investigator).contains(traversal),
						"post-arrival warning sweep remains under scheduled traversal MOVE ownership");
				context.assertTrue(investigator.hasActiveVillageWarningInvestigation(),
						"the bounded sweep must belong to a locally acquired bell-warning objective");
				// Drive each bounded inspection to completion without changing the provider/guidance
				// state machine. The nearby light gives disruption a deterministic village target
				// regardless of which final bounded sector is inspected.
					BlockPos stand = objective.position();
					Path path = investigator.getNavigation().getCurrentPath();
					boolean matchingCompletePath = path != null && path.reachesTarget()
							&& path.getTarget().equals(stand) && path.getEnd() != null
							&& path.getEnd().getBlockPos().equals(stand);
					if (!matchingCompletePath) { return; }
					sawScheduledSweepPath[0] = true;
					context.getWorld().setBlockState(stand.east(), Blocks.TORCH.getDefaultState());
				investigator.refreshPositionAndAngles(
						stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0.0F, 0.0F);
				investigator.setOnGround(true);
				path.setCurrentNodeIndex(path.getLength());
					} else if (sawScheduledSweep[0] && objective != null
						&& objective.kind() == TraversalObjective.Kind.VILLAGE_DISRUPTION) {
					BlockPos absoluteBell = context.getAbsolutePos(bellPos);
					context.assertTrue(sawScheduledSweepPath[0],
							"bounded warning sweep must install a real complete scheduled path before retirement");
				context.assertTrue(investigator.hasActiveVillageWarningInvestigation(),
						"retiring provider-local warning ownership must preserve entity warning TTL as disruption context");
				context.assertTrue(VillagePressureManager.findRecentWarning(context.getWorld(), absoluteBell, 4).isPresent(),
						"finishing one V2 warning sweep must not delete shared RECENT_WARNINGS evidence");
				context.assertTrue(traversal.getCompletedInspectionCount() > 0,
						"fixture must complete at least one bounded warning inspection before retirement");

				// Once the retained entity context is explicitly gone, the completed-warning
				// cooldown must prevent this provider from immediately reacquiring the same
				// still-shared bell warning.
				traversal.stop();
				investigator.clearVillageWarningInvestigation();
				traversal.start();
				traversal.tick();
				TraversalObjective afterLocalClear = traversal.getObjective();
				context.assertTrue(afterLocalClear == null || afterLocalClear.kind() != TraversalObjective.Kind.INVESTIGATION,
						"completed local warning must respect the legacy 600-tick reacquisition cooldown");

				var second = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(9, 9, 8));
				second.setAiDisabled(true);
				second.setOnGround(true);
				GameTestEntityAccess.clearTargetGoals(second);
				CrossedTraversalGoal secondTraversal = second.getTraversalGoal();
				secondTraversal.start();
				secondTraversal.tick();
				TraversalObjective secondObjective = secondTraversal.getObjective();
				context.assertTrue(second.hasActiveVillageWarningInvestigation()
						&& secondObjective != null && secondObjective.kind() == TraversalObjective.Kind.INVESTIGATION,
						"another actor must still be able to acquire the shared warning after local retirement");
				secondTraversal.stop();
				second.discard();
				investigator.discard();
				context.complete();
			} else if (context.getTick() == 190L) {
				boolean active = investigator.hasActiveVillageWarningInvestigation();
				BlockPos warning = investigator.getVillageWarningInvestigationTarget();
				TraversalObjective finalObjective = traversal.getObjective();
				String debug = traversal.getDebugSummary();
				investigator.discard();
				context.throwGameTestException("V2 never acquired the real bell warning and transitioned into its bounded sweep: active="
						+ active + " warning=" + warning + " objective=" + finalObjective + " debug=" + debug
						+ " candidateProbes=" + traversal.getSearchCandidateProbeCount()
						+ " completed=" + traversal.getCompletedInspectionCount());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_last_known_arrival_search", tickLimit = 160)
	public void reachableLastKnownCenterTransitionsIntoScheduledAreaSweep(TestContext context) {
		largeFlatArena(context);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(10, 9, 8));
		GameTestEntityAccess.clearTargetGoals(hunter);
		hunter.startLastKnownTargetSearch(context.getAbsolutePos(new BlockPos(12, 9, 8)));
		CrossedTraversalGoal traversal = hunter.getTraversalGoal();
		context.runAtEveryTick(() -> {
			TraversalObjective objective = traversal.getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
				boolean scheduled = GameTestEntityAccess.runningMoveGoals(hunter).contains(traversal);
				hunter.discard();
				context.assertTrue(scheduled, "reachable last-known sweep must remain scheduled under traversal");
				context.complete();
			} else if (context.getTick() == 130L) {
				hunter.discard();
				context.throwGameTestException("reachable last-known center remained terminal instead of starting a bounded area sweep");
			}
		});
	}

	private static void awaitFreshProbe(TestContext context, CrossedTraversalGoal traversal,
			long initialProbeCount, int waitedTicks, Runnable ready) {
		traversal.tick();
		if (traversal.getFreshProbeCount() > initialProbeCount) {
			ready.run();
			return;
		}
		context.assertTrue(waitedTicks < MAX_PROBE_ADMISSION_WAIT_TICKS,
				"V2 probe admission did not recover within its bounded stale-waiter window");
		context.runAtTick(context.getTick() + 1L,
				() -> awaitFreshProbe(context, traversal, initialProbeCount, waitedTicks + 1, ready));
	}

	private static VillagerEntity target(TestContext context, BlockPos pos) {
		VillagerEntity target = context.spawnEntity(EntityType.VILLAGER, pos);
		target.setAiDisabled(true);
		target.setInvulnerable(true);
		target.setPersistent();
		return target;
	}

	@SuppressWarnings("unchecked")
	private static Set<BlockPos> exhaustedPartialEnds(CrossedTraversalGoal traversal) {
		try {
			Field field = CrossedTraversalGoal.class.getDeclaredField("exhaustedPartialEnds");
			field.setAccessible(true);
			return (Set<BlockPos>) field.get(traversal);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("unable to inspect exhausted partial memory in GameTest", exception);
		}
	}

	private static BlockPos createWarningAndActivityEvidence(TestContext context) {
		BlockPos bellPos = new BlockPos(12, 9, 8);
		context.setBlockState(bellPos, Blocks.BELL);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(11, 9, 8));
		var warningSource = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(13, 9, 8));
		warningSource.setAiDisabled(true);
		VillagePressureManager.tryWarnFromVillager(villager, warningSource);
		BlockPos absoluteBell = context.getAbsolutePos(bellPos);
		context.assertTrue(VillagePressureManager.findRecentWarning(context.getWorld(), absoluteBell, 4).isPresent(),
				"overlap fixture must create a real recent bell warning");
		context.assertTrue(ActivitySignManager.getNearbySigns(context.getWorld(), absoluteBell, 16, 64).stream()
				.anyMatch(sign -> sign.getType() == ActivitySign.Type.DISTURBANCE),
				"the same bell warning must create overlapping activity evidence");
		ActivitySignManager.recordSign(context.getWorld(), absoluteBell, ActivitySign.Type.COMBAT, 100.0D);
		villager.discard();
		warningSource.discard();
		return bellPos;
	}

	private static void arena(TestContext context) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 1; y < 8; y++) {
					context.setBlockState(new BlockPos(x, y, z),
							y == 1 || y == 7 || x == 0 || x == 7 || z == 0 || z == 7 ? Blocks.BEDROCK : Blocks.AIR);
				}
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static void largeFlatArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 8, z), Blocks.BEDROCK);
				for (int y = 9; y < 15; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
			}
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
}
