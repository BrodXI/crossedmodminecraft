package com.branrod.crossednomad.entity.ai;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Comparator;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.gametest.GameTestObjectiveNbtFixtures;
import com.branrod.crossednomad.gametest.VillageWarningEvidenceIsolation;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;

/** Runtime parity coverage for V2 activity-evidence admission. */
public final class ActivityProviderGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_activity_provider_test", Comparator.comparingLong(ChunkPos::toLong), 200);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_unreachable_hunter")
	public void sealedHunterSignIsDiscardedWithoutNavigationOwnership(TestContext context) {
		largeFlatArena(context);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 9, 8));
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		context.assertTrue(PressureSettings.isActivitySignsEnabled() && PressureSettings.isHunterTrackingEnabled(),
				"fixture requires Hunter activity tracking to be enabled");
		assertSealedSignRejected(context, hunter, 96);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_unreachable_named")
	public void sealedNamedScoutSignIsDiscardedWithoutNavigationOwnership(TestContext context) {
		largeFlatArena(context);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 9, 8));
		scout.setAiDisabled(true);
		scout.setOnGround(true);
		scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
		context.assertTrue(PressureSettings.isActivitySignsEnabled() && PressureSettings.areCrewRolesEnabled(),
				"fixture requires Named activity scouting to be enabled");
		context.assertTrue(scout.getCrewRole() == CrewRole.SCOUT && !scout.getCohesionState().isChaoticOrWorse(),
				"fixture must exercise an eligible non-chaotic Named scout");
		assertSealedSignRejected(context, scout, 80);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_reachable_sweep_hunter")
	public void hunterPostArrivalSweepSkipsLoadedUnreachableSample(TestContext context) {
		BlockPos center = isolatedSweepCenter(context);
		SweepFixture fixture = sweepFixture(center, 14, 12L);
		sparseSweepArena(context, fixture);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		assertPostArrivalSweepSkipsUnreachable(context, hunter, fixture, 96);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_reachable_sweep_named")
	public void namedPostArrivalSweepSkipsLoadedUnreachableSample(TestContext context) {
		BlockPos center = isolatedSweepCenter(context);
		SweepFixture fixture = sweepFixture(center, 12, 10L);
		sparseSweepArena(context, fixture);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, center);
		scout.setAiDisabled(true);
		scout.setOnGround(true);
		scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
		assertPostArrivalSweepSkipsUnreachable(context, scout, fixture, 80);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_retry_hunter", tickLimit = 100)
	public void hunterNullSweepRetriesWithoutYieldingToWarning(TestContext context) {
		BlockPos center = isolatedSweepCenter(context);
		RetryFixture fixture = retryFixture(center, 14, 18);
		retrySweepArena(context, fixture);
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
		hunter.setAiDisabled(true);
		hunter.setOnGround(true);
		assertNullSweepRetriesWithoutWarningPreemption(context, hunter, fixture, 96);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_retry_named", tickLimit = 100)
		public void namedNullSweepRetriesWithoutYieldingToWarning(TestContext context) {
		BlockPos center = isolatedSweepCenter(context);
		RetryFixture fixture = retryFixture(center, 12, 14);
		retrySweepArena(context, fixture);
		NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, center);
		scout.setAiDisabled(true);
		scout.setOnGround(true);
		scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
			assertNullSweepRetriesWithoutWarningPreemption(context, scout, fixture, 80);
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_terminal_null_tick", tickLimit = 20)
		public void terminalNullSweepKeepsActivityUntilNextSelectorCleanup(TestContext context) {
			BlockPos center = isolatedSweepCenter(context);
			RetryFixture fixture = retryFixture(center, 14, 18);
			retrySweepArena(context, fixture);
			HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
			hunter.setAiDisabled(true);
			hunter.setOnGround(true);
			GameTestEntityAccess.clearTargetGoals(hunter);
			BlockPos absoluteCenter = context.getAbsolutePos(center);
			VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
			try {
				ActivitySignManager.recordSign(context.getWorld(), absoluteCenter, ActivitySign.Type.EXPLOSION, 100.0D);
				context.assertTrue(ActivitySignManager.findBestSign(
						context.getWorld(), hunter.getBlockPos(), 96, context.getWorld().getTime()).isPresent(),
						"terminal-sweep fixture must publish activity evidence at the arrived center");

				GoalSelector selector = goalSelector(hunter);
				hunter.getRandom().setSeed(fixture.seed());
				selector.tick();
				CrossedTraversalGoal traversal = hunter.getTraversalGoal();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
						"real GoalSelector must start the arrived activity objective before terminal failure staging");

				Object activity = liveActivityProvider(traversal);
				setIntField(activity, "failedSearchSelections", 6);
				setLongField(activity, "nextSearchSelectionAt", 0L);
				setLongField(activity, "lastSearchSelectionTick", Long.MIN_VALUE);
				hunter.setVillageWarningInvestigationTarget(absoluteCenter.add(0, 0, 1), 700L);
				hunter.getRandom().setSeed(fixture.seed());
				selector.tick();
				TraversalObjective terminalTick = traversal.getObjective();
				context.assertTrue(terminalTick != null && terminalTick.kind() == TraversalObjective.Kind.ACTIVITY,
						"cap-crossing null sweep must keep ACTIVITY through the same real selector/world tick");

				context.runAtTick(context.getTick() + 1L, () -> {
					try {
						selector.tick();
						TraversalObjective nextTick = traversal.getObjective();
						context.assertTrue(nextTick != null && nextTick.kind() == TraversalObjective.Kind.INVESTIGATION,
								"competing warning becomes eligible only on the next selector cleanup/world tick");
						context.complete();
					} finally {
						evidence.restore(context.getWorld());
						hunter.discard();
					}
				});
			} catch (RuntimeException | Error failure) {
				evidence.restore(context.getWorld());
				hunter.discard();
				throw failure;
			}
			}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_successful_sweep_tick", tickLimit = 20)
		public void successfulSweepSelectionAdvancesAtMostOncePerSelectorWorldTick(TestContext context) {
			BlockPos center = isolatedSweepCenter(context);
			RetryFixture arena = retryFixture(center, 14, 18);
			retrySweepArena(context, arena);
			HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
			hunter.setAiDisabled(true);
			hunter.setOnGround(true);
			GameTestEntityAccess.clearTargetGoals(hunter);
			BlockPos absoluteCenter = context.getAbsolutePos(center);
			VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
			try {
				ActivitySignManager.recordSign(context.getWorld(), absoluteCenter, ActivitySign.Type.EXPLOSION, 100.0D);
				SelectionFixture first = closeSelectionFixture(hunter, absoluteCenter, 14, 18, null);
				hunter.getRandom().setSeed(first.seed());
				GoalSelector selector = goalSelector(hunter);
				selector.tick();
				CrossedTraversalGoal traversal = hunter.getTraversalGoal();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
						"real selector must acquire the arrived activity sign");
				context.assertEquals(traversal.getObjective().position(), first.position(),
						"the first reachable sweep stand must survive canStart plus tick in the same selector/world tick");

				context.runAtTick(context.getTick() + 1L, () -> {
					try {
						SelectionFixture second = closeSelectionFixture(hunter, absoluteCenter, 14, 18, first.position());
						hunter.getRandom().setSeed(second.seed());
						selector.tick();
						context.assertTrue(traversal.getObjective() != null
								&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
								"activity must remain scheduled on the following selector/world tick");
						context.assertEquals(traversal.getObjective().position(), second.position(),
								"an already-arrived sweep stand may advance on the later world tick");
						context.complete();
					} finally {
						evidence.restore(context.getWorld());
						hunter.discard();
					}
				});
			} catch (RuntimeException | Error failure) {
				evidence.restore(context.getWorld());
				hunter.discard();
				throw failure;
			}
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_natural_completion_rescan", tickLimit = 20)
		public void naturalSearchCompletionKeepsExistingScanDeadlineAndMayRescanNextSelectorCycle(TestContext context) {
			BlockPos center = isolatedSweepCenter(context);
			RetryFixture arena = retryFixture(center, 14, 18);
			retrySweepArena(context, arena);
			HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
			hunter.setAiDisabled(true);
			hunter.setOnGround(true);
			GameTestEntityAccess.clearTargetGoals(hunter);
			BlockPos absoluteCenter = context.getAbsolutePos(center);
			VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
			try {
				ActivitySignManager.recordSign(context.getWorld(), absoluteCenter, ActivitySign.Type.EXPLOSION, 100.0D);
				GoalSelector selector = goalSelector(hunter);
				selector.tick();
				CrossedTraversalGoal traversal = hunter.getTraversalGoal();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
						"fixture must establish scheduled activity ownership before natural completion");
				Object activity = liveActivityProvider(traversal);
				setLongField(activity, "nextScanAt", 0L);
				setLongField(activity, "searchUntil", context.getWorld().getTime() + 1L);

				context.runAtTick(context.getTick() + 1L, () -> {
					try {
						selector.tick();
						context.assertTrue(traversal.getObjective() != null
								&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
								"natural search completion must not impose a new failure-style scan gate");
						context.assertTrue(longField(activity, "nextScanAt") > context.getWorld().getTime(),
								"immediate reacquisition may establish the normal acquisition scan deadline");
						context.complete();
					} finally {
						evidence.restore(context.getWorld());
						hunter.discard();
					}
				});
			} catch (RuntimeException | Error failure) {
				evidence.restore(context.getWorld());
				hunter.discard();
				throw failure;
			}
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_failure_cooldown_hunter", tickLimit = 20)
		public void hunterTerminalSweepUsesLegacyFailureCooldownAndHandsOffNextSelectorTick(TestContext context) {
			BlockPos center = isolatedSweepCenter(context);
			RetryFixture fixture = retryFixture(center, 14, 18);
			retrySweepArena(context, fixture);
			HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
			hunter.setAiDisabled(true);
			hunter.setOnGround(true);
			assertTerminalFailureCooldownAndHandoff(context, hunter, fixture, 6, 80, 40);
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_failure_cooldown_named", tickLimit = 20)
		public void namedTerminalSweepUsesLegacyFailureCooldownAndHandsOffNextSelectorTick(TestContext context) {
			BlockPos center = isolatedSweepCenter(context);
			RetryFixture fixture = retryFixture(center, 12, 14);
			retrySweepArena(context, fixture);
			NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, center);
			scout.setAiDisabled(true);
			scout.setOnGround(true);
			scout.assignCrewRole(UUID.randomUUID(), null, CrewRole.SCOUT);
			assertTerminalFailureCooldownAndHandoff(context, scout, fixture, 5, 100, 50);
		}

			@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_activity_named_formation_preemption", tickLimit = 20)
			public void namedFormationPreemptionRetiresActivityBeforeLeaderLoss(TestContext context) {
			largeFlatArena(context);
			BlockPos center = new BlockPos(3, 9, 8);
			NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, center);
			NamedCrewCrossedEntity leader = null;
			scout.setAiDisabled(true);
			scout.setOnGround(true);
			GameTestEntityAccess.clearTargetGoals(scout);
			UUID crewId = UUID.randomUUID();
			scout.assignCrewRole(crewId, null, CrewRole.SCOUT);
			BlockPos absoluteCenter = context.getAbsolutePos(center);
			VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
			try {
				ActivitySignManager.recordSign(context.getWorld(), absoluteCenter, ActivitySign.Type.EXPLOSION, 100.0D);
				GoalSelector selector = goalSelector(scout);
				selector.tick();
				CrossedTraversalGoal traversal = scout.getTraversalGoal();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
						"real selector must first establish active Named scout activity");

				Object activity = liveActivityProvider(traversal);
				long scanDeadline = longField(activity, "nextScanAt");
				long staleSearchUntil = context.getWorld().getTime() + 200L;
				context.assertTrue(scanDeadline > context.getWorld().getTime(),
						"fixture requires the normal legacy rescan gate to outlive the immediate formation preemption");
				setObjectField(activity, "selected", absoluteCenter);
				setLongField(activity, "searchUntil", staleSearchUntil);
				setLongField(activity, "nextSearchSelectionAt", context.getWorld().getTime() + 100L);
				setIntField(activity, "failedSearchSelections", 3);

				leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(28, 9, 8));
				leader.setAiDisabled(true);
				leader.makeCrewLeader(crewId);
				scout.assignCrewRole(crewId, leader.getUuid(), CrewRole.SCOUT);
				selector.tick();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.GROUP_REJOIN,
						"valid distant leader must preempt activity through the earlier formation provider");
				context.assertTrue(objectField(activity, "selected") == null,
						"formation preemption must retire the stale activity selection");
				context.assertEquals(longField(activity, "searchUntil"), -1L,
						"formation preemption must retire stale activity search duration");
				context.assertEquals(intField(activity, "failedSearchSelections"), 0,
						"formation preemption must retire stale activity failure progress");
				context.assertEquals(longField(activity, "nextScanAt"), scanDeadline,
						"scheduler preemption must preserve the legacy activity rescan deadline");

				leader.discard();
				leader = null;
				context.assertTrue(scout.getCrewLeader() == null,
						"discarded leader must invalidate formation before the retired activity search deadline");
				context.assertTrue(context.getWorld().getTime() < staleSearchUntil,
						"leader loss must occur before the retired activity search duration would have expired");
				selector.tick();
				TraversalObjective afterLeaderLoss = traversal.getObjective();
				context.assertTrue(afterLeaderLoss == null || afterLeaderLoss.kind() != TraversalObjective.Kind.ACTIVITY,
						"leader loss before the old search deadline must not resume stale activity lifecycle state");
				context.complete();
			} finally {
				evidence.restore(context.getWorld());
				if (leader != null) {
					leader.discard();
				}
				scout.discard();
				}
			}

				@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_manual_formation_preemption", tickLimit = 20)
				public void activeManualWarningDoesNotResumeAfterFormationPreemption(TestContext context) {
				largeFlatArena(context);
				BlockPos center = new BlockPos(3, 9, 8);
				NamedCrewCrossedEntity scout = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, center);
				NamedCrewCrossedEntity leader = null;
				scout.setAiDisabled(true);
				scout.setOnGround(true);
				GameTestEntityAccess.clearTargetGoals(scout);
				UUID crewId = UUID.randomUUID();
				scout.assignCrewRole(crewId, null, CrewRole.SCOUT);
				BlockPos warningTarget = context.getAbsolutePos(center.add(2, 0, 0));
				VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
				try {
					scout.setVillageWarningInvestigationTarget(warningTarget, 700L);
					GoalSelector selector = goalSelector(scout);
					selector.tick();
					CrossedTraversalGoal traversal = scout.getTraversalGoal();
					context.assertTrue(traversal.getObjective() != null
							&& traversal.getObjective().kind() == TraversalObjective.Kind.INVESTIGATION,
							"real selector must first establish the manual warning as active traversal");

					Object warning = liveWarningProvider(traversal);
					long scanDeadline = context.getWorld().getTime() + 80L;
					setLongField(warning, "nextScanAt", scanDeadline);

					leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(28, 9, 8));
					leader.setAiDisabled(true);
					leader.makeCrewLeader(crewId);
					scout.assignCrewRole(crewId, leader.getUuid(), CrewRole.SCOUT);
					selector.tick();
					context.assertTrue(traversal.getObjective() != null
							&& traversal.getObjective().kind() == TraversalObjective.Kind.GROUP_REJOIN,
							"valid distant leader must preempt the active manual warning through formation");
					context.assertTrue(scout.hasActiveVillageWarningInvestigation()
							&& warningTarget.equals(scout.getVillageWarningInvestigationTarget()),
							"warning preemption must preserve entity warning TTL/state");
					context.assertEquals(longField(warning, "nextScanAt"), scanDeadline,
							"warning preemption must preserve the existing legacy scan deadline");
					context.assertEquals(objectField(warning, "suppressedEntityTarget"), warningTarget,
							"the actively supplied non-local warning must be suppressed after preemption");

					leader.discard();
					leader = null;
					context.assertTrue(scout.getCrewLeader() == null && context.getWorld().getTime() < scanDeadline,
							"formation must disappear while the preserved warning scan gate is still closed");
					selector.tick();
					TraversalObjective afterLeaderLoss = traversal.getObjective();
					context.assertTrue(afterLeaderLoss == null || afterLeaderLoss.kind() != TraversalObjective.Kind.INVESTIGATION,
							"retained entity warning must not resurrect traversal before a fresh legacy scan is eligible");
					context.assertTrue(scout.hasActiveVillageWarningInvestigation(),
							"suppression must not erase the retained entity warning while traversal is retired");
					context.assertEquals(longField(warning, "nextScanAt"), scanDeadline,
							"blocked stale-warning resurrection must not consume or rewrite the future scan deadline");
					context.complete();
				} finally {
					evidence.restore(context.getWorld());
					if (leader != null) {
						leader.discard();
					}
					scout.discard();
					}
				}

					@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_same_position_revision", tickLimit = 20)
					public void newerSamePositionWarningSurvivesStaleTraversalStop(TestContext context) {
					largeFlatArena(context);
					BlockPos center = new BlockPos(3, 9, 8);
					AbstractCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
					hunter.setAiDisabled(true);
					hunter.setOnGround(true);
					GameTestEntityAccess.clearTargetGoals(hunter);
					BlockPos warningTarget = context.getAbsolutePos(center.add(2, 0, 0));
					VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
					try {
						hunter.setVillageWarningInvestigationTarget(warningTarget, 700L);
						CrossedTraversalGoal traversal = hunter.getTraversalGoal();
						traversal.start();
						traversal.tick();
						context.assertTrue(traversal.getObjective() != null
								&& traversal.getObjective().kind() == TraversalObjective.Kind.INVESTIGATION,
								"first warning generation must supply traversal before the stale stop fixture");
						long firstRevision = hunter.getVillageWarningInvestigationRevision();

						hunter.setVillageWarningInvestigationTarget(warningTarget, 700L);
						long replacementRevision = hunter.getVillageWarningInvestigationRevision();
						context.assertTrue(replacementRevision != firstRevision,
								"same-position warning reassignment must create a distinct warning generation");

						traversal.stop();
						traversal.start();
						traversal.tick();
						context.assertTrue(traversal.getObjective() != null
								&& traversal.getObjective().kind() == TraversalObjective.Kind.INVESTIGATION,
								"stopping the old warning branch must not suppress a newer same-position assignment");
						context.assertTrue(hunter.hasActiveVillageWarningInvestigation()
								&& warningTarget.equals(hunter.getVillageWarningInvestigationTarget()),
								"newer same-position warning state must remain intact after stale branch retirement");
						context.complete();
					} finally {
						evidence.restore(context.getWorld());
						hunter.discard();
						}
					}

					@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_same_position_guidance_revision", tickLimit = 20)
					public void newerSamePositionWarningGetsFreshArrivalSearchGeneration(TestContext context) {
						largeFlatArena(context);
						BlockPos center = new BlockPos(3, 9, 8);
						AbstractCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, center);
						hunter.setAiDisabled(true);
						hunter.setOnGround(true);
						GameTestEntityAccess.clearTargetGoals(hunter);
						BlockPos warningTarget = context.getAbsolutePos(center.add(2, 0, 0));
						VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
						try {
							hunter.setVillageWarningInvestigationTarget(warningTarget, 700L);
							CrossedTraversalGoal traversal = hunter.getTraversalGoal();
							TraversalObjective first = traversal.rawObjective();
							CrossedTraversalGuidance guidance = traversal.guidance();
							guidance.refresh(first);

							int attempts = 0;
							while (attempts++ < 8 && guidance.selectArrivalAlternative(first)) {
								context.assertTrue(guidance.reserveCandidateProbe(),
										"each selected old-generation arrival candidate must reserve one production probe");
								guidance.finishCandidate(false);
							}
							context.assertTrue(guidance.candidateProbes() > 0 && guidance.isArrivalSearchExhausted(first),
									"fixture must exhaust a real bounded arrival search before same-position renewal");
							int oldGenerationProbes = guidance.candidateProbes();
							long oldEvidenceRevision = hunter.getTraversalEvidenceRevision();
							long oldWarningRevision = hunter.getVillageWarningInvestigationRevision();

							hunter.setVillageWarningInvestigationTarget(warningTarget, 700L);
							context.assertTrue(hunter.getVillageWarningInvestigationRevision() != oldWarningRevision,
									"same-position renewal must create a new warning generation");
							context.assertTrue(hunter.getTraversalEvidenceRevision() != oldEvidenceRevision,
									"same-position warning generation must invalidate traversal guidance evidence");

							TraversalObjective replacement = traversal.rawObjective();
							guidance.refresh(replacement);
							context.assertTrue(!guidance.isArrivalSearchExhausted(replacement),
									"new same-position warning generation must not inherit the old exhausted search mask");
							context.assertTrue(guidance.selectArrivalAlternative(replacement),
									"new same-position warning generation must receive a fresh bounded arrival candidate");
							context.assertTrue(guidance.reserveCandidateProbe(),
									"fresh warning generation candidate must execute the real probe accounting path");
							context.assertEquals(guidance.candidateProbes(), oldGenerationProbes + 1,
									"fresh generation must add a new probe rather than reuse old attempted state");
							guidance.finishCandidate(false);
							context.complete();
						} finally {
							evidence.restore(context.getWorld());
							hunter.discard();
						}
						}

						@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_warning_copied_generation_revision", tickLimit = 20)
						public void newerCopiedSamePositionWarningGetsFreshArrivalSearchGeneration(TestContext context) {
							largeFlatArena(context);
							BlockPos leaderPos = new BlockPos(2, 9, 8);
							BlockPos followerPos = new BlockPos(3, 9, 8);
							NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, leaderPos);
							NamedCrewCrossedEntity follower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, followerPos);
								leader.setAiDisabled(true);
								follower.setAiDisabled(true);
								leader.setOnGround(true);
								follower.setOnGround(true);
							UUID crew = UUID.randomUUID();
							leader.makeCrewLeader(crew);
								follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
								GameTestEntityAccess.clearTargetGoals(leader);
								GameTestEntityAccess.clearTargetGoals(follower);
							BlockPos warningTarget = context.getAbsolutePos(followerPos.add(2, 0, 0));
							VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
							try {
								leader.setVillageWarningInvestigationTarget(warningTarget, 700L);
								GameTestObjectiveNbtFixtures.loadCopiedVillageWarning(follower, leader);
								CrossedTraversalGoal traversal = follower.getTraversalGoal();
								TraversalObjective first = traversal.rawObjective();
								context.assertTrue(first != null && first.kind() == TraversalObjective.Kind.INVESTIGATION,
										"copied leader warning must enter the follower's production investigation provider");
								CrossedTraversalGuidance guidance = traversal.guidance();
								guidance.refresh(first);

								int attempts = 0;
								while (attempts++ < 8 && guidance.selectArrivalAlternative(first)) {
									context.assertTrue(guidance.reserveCandidateProbe(),
											"each copied old-generation arrival candidate must reserve one production probe");
									guidance.finishCandidate(false);
								}
								context.assertTrue(guidance.candidateProbes() > 0 && guidance.isArrivalSearchExhausted(first),
										"fixture must exhaust the copied warning's real bounded arrival search");
								int oldGenerationProbes = guidance.candidateProbes();
								long oldWarningRevision = follower.getVillageWarningInvestigationRevision();
								long oldEvidenceRevision = follower.getTraversalEvidenceRevision();

								leader.setVillageWarningInvestigationTarget(warningTarget, 700L);
								GameTestObjectiveNbtFixtures.loadCopiedVillageWarning(follower, leader);
								context.assertTrue(follower.getVillageWarningInvestigationRevision() != oldWarningRevision,
										"a renewed same-position leader warning must replace the follower's copied generation");
								context.assertTrue(follower.getTraversalEvidenceRevision() != oldEvidenceRevision,
										"a renewed copied warning generation must invalidate the follower's guidance evidence");

								TraversalObjective replacement = traversal.rawObjective();
								guidance.refresh(replacement);
								context.assertTrue(!guidance.isArrivalSearchExhausted(replacement),
										"the newer copied warning generation must not inherit the old exhausted search mask");
								context.assertTrue(guidance.selectArrivalAlternative(replacement) && guidance.reserveCandidateProbe(),
										"the newer copied warning generation must receive a fresh bounded production probe");
								context.assertEquals(guidance.candidateProbes(), oldGenerationProbes + 1,
										"the fresh copied generation must add a new probe rather than reuse attempted state");
								guidance.finishCandidate(false);

								long stableWarningRevision = follower.getVillageWarningInvestigationRevision();
								long stableEvidenceRevision = follower.getTraversalEvidenceRevision();
								GameTestObjectiveNbtFixtures.loadCopiedVillageWarning(follower, leader);
								context.assertEquals(follower.getVillageWarningInvestigationRevision(), stableWarningRevision,
										"re-copying the unchanged source generation must remain a cap-only update");
								context.assertEquals(follower.getTraversalEvidenceRevision(), stableEvidenceRevision,
										"re-copying the unchanged source generation must not churn guidance identity");
								context.complete();
							} finally {
								evidence.restore(context.getWorld());
								leader.discard();
								follower.discard();
							}
						}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_traversal_scheduler_preflight", tickLimit = 20)
		public void goalSelectorConsumesOneObjectiveResolutionPerTraversalTick(TestContext context) {
			largeFlatArena(context);
			BlockPos spawn = new BlockPos(2, 9, 8);
			AbstractCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, spawn);
			hunter.setAiDisabled(true);
			hunter.setOnGround(true);
			GameTestEntityAccess.clearTargetGoals(hunter);
			int[] resolutions = {0};
			BlockPos destination = context.getAbsolutePos(spawn.add(6, 0, 0));
			CrossedObjectiveProvider provider = mob -> {
				resolutions[0]++;
				return new TraversalObjective(
						TraversalObjective.Kind.ACTIVITY,
						UUID.randomUUID(),
						mob.getWorld().getRegistryKey(),
						destination,
						null,
						1.0D,
						0.64D,
						false);
			};
			CrossedTraversalGoal traversal = new CrossedTraversalGoal(hunter, List.of(provider));
			GameTestEntityAccess.replaceGoals(hunter, 4, traversal);
			try {
				GameTestEntityAccess.tickGoalSelector(hunter);
				context.assertEquals(resolutions[0], 1,
						"selector admission/start/tick must consume one provider resolution");
				GameTestEntityAccess.tickGoalSelector(hunter);
				context.assertEquals(resolutions[0], 2,
						"active shouldContinue/tick must consume one provider resolution");

				context.assertTrue(traversal.shouldContinue(), "fixture must seed an active scheduler preflight");
				context.assertEquals(resolutions[0], 3, "preflight seeding must resolve exactly once");
				hunter.setVillageWarningInvestigationTarget(destination, 40L);
				traversal.tick();
				context.assertEquals(resolutions[0], 4,
						"evidence revision changes between preflight and tick must invalidate the cached resolution");
				context.complete();
			} finally {
				hunter.discard();
			}
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_guidance_raw_objective_cache", tickLimit = 20)
		public void followerGuidanceReusesOneLeaderObjectiveResolutionPerTick(TestContext context) {
			largeFlatArena(context);
			NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 9, 8));
			NamedCrewCrossedEntity firstFollower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 9, 8));
			NamedCrewCrossedEntity secondFollower = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 9, 8));
			UUID crew = UUID.randomUUID();
			leader.makeCrewLeader(crew);
			firstFollower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
			secondFollower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
			for (AbstractCrossedEntity mob : List.of(leader, firstFollower, secondFollower)) {
				mob.setAiDisabled(true);
				mob.setOnGround(true);
				GameTestEntityAccess.clearTargetGoals(mob);
			}

			UUID token = UUID.randomUUID();
			BlockPos destination = context.getAbsolutePos(new BlockPos(9, 9, 8));
			int[] leaderResolutions = {0};
			CrossedObjectiveProvider leaderProvider = mob -> {
				leaderResolutions[0]++;
				return new TraversalObjective(
						TraversalObjective.Kind.ACTIVITY, token, mob.getWorld().getRegistryKey(),
						destination, null, 1.0D, 0.64D, false);
			};
			CrossedObjectiveProvider followerProvider = mob -> new TraversalObjective(
					TraversalObjective.Kind.ACTIVITY, token, mob.getWorld().getRegistryKey(),
					destination, null, 1.0D, 0.64D, false);
			CrossedTraversalGoal leaderTraversal = new CrossedTraversalGoal(leader, List.of(leaderProvider));
			CrossedTraversalGoal firstTraversal = new CrossedTraversalGoal(firstFollower, List.of(followerProvider));
			CrossedTraversalGoal secondTraversal = new CrossedTraversalGoal(secondFollower, List.of(followerProvider));
			GameTestEntityAccess.replaceTraversalGoal(leader, leaderTraversal);
			GameTestEntityAccess.replaceTraversalGoal(firstFollower, firstTraversal);
			GameTestEntityAccess.replaceTraversalGoal(secondFollower, secondTraversal);
			try {
				TraversalObjective firstRaw = firstTraversal.rawObjective();
				TraversalObjective secondRaw = secondTraversal.rawObjective();
				firstTraversal.guidance().refresh(firstRaw);
				context.assertEquals(leaderResolutions[0], 1,
						"first follower guidance read must resolve the leader objective once");
				secondTraversal.guidance().refresh(secondRaw);
				firstTraversal.guidance().refresh(firstRaw);
				context.assertEquals(leaderResolutions[0], 1,
						"same-tick follower guidance reads must reuse one leader objective snapshot");

				leader.setVillageWarningInvestigationTarget(destination, 40L);
				secondTraversal.guidance().refresh(secondRaw);
				context.assertEquals(leaderResolutions[0], 2,
						"leader evidence revision changes must invalidate the guidance-only objective snapshot");
				context.complete();
			} finally {
				leader.discard();
				firstFollower.discard();
				secondFollower.discard();
			}
		}

					private static void assertSealedSignRejected(TestContext context, AbstractCrossedEntity mob, int range) {
		BlockPos signRelative = isolatedEvidencePos(context);
		sealedVault(context, signRelative);
		BlockPos sign = context.getAbsolutePos(signRelative);
		ActivitySign created = null;
		VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());

		try {
			context.assertTrue(mob.getTarget() == null && !mob.isTravelingToHuntingGoal()
					&& !mob.hasActiveLastKnownTargetSearch(),
					"fixture must reach the activity-provider eligibility branch");
			ActivitySignManager.recordSign(context.getWorld(), sign, ActivitySign.Type.EXPLOSION, 100.0D);
			created = ActivitySignManager.getNearbySigns(context.getWorld(), sign, 2, 512).stream()
					.filter(candidate -> candidate.getType() == ActivitySign.Type.EXPLOSION
							&& candidate.getPos().equals(sign))
					.findFirst().orElse(null);
			context.assertTrue(created != null, "fixture must create an isolated activity sign");
			context.assertTrue(ActivitySignManager.findBestSign(
					context.getWorld(), mob.getBlockPos(), range, context.getWorld().getTime()).orElse(null) == created,
					"fixture sign must be the evidence selected for bounded admission");
			context.assertTrue(CrossedNavigationHelper.findNearestLoadedGroundPos(
					context.getWorld(), sign, 10, 5).isPresent(),
					"sealed fixture must still contain valid loaded ground near the evidence");
			context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(mob, sign, 10, 5).isEmpty(),
					"sealed fixture must confirm that no bounded reachable investigation stand exists");

			CrossedObjectiveProvider provider = activityProvider();
			CrossedNavigationRequest navigation = (CrossedNavigationRequest) mob.getNavigation();
			long requestRevision = navigation.crossedNomad$getRequestRevision();
			context.assertTrue(mob.getNavigation().getCurrentPath() == null,
					"activity admission fixture must start without an owned navigation path");
			TraversalObjective objective = provider.currentObjective(mob);

			context.assertTrue(objective == null,
					"confirmed-unreachable evidence must not become a V2 ACTIVITY objective");
			context.assertTrue(!ActivitySignManager.getNearbySigns(context.getWorld(), sign, 2, 512).contains(created),
					"confirmed-unreachable evidence must be discarded exactly as legacy Hunter/Named activity goals do");
			context.assertEquals(navigation.crossedNomad$getRequestRevision(), requestRevision,
					"bounded activity admission must not issue or replace a MOVE/navigation request");
			context.assertTrue(mob.getNavigation().getCurrentPath() == null,
					"bounded activity admission must not install a navigation path");
			} finally {
				evidence.restore(context.getWorld());
				mob.discard();
			}
			context.complete();
		}

		private static void assertTerminalFailureCooldownAndHandoff(
				TestContext context,
				AbstractCrossedEntity mob,
				RetryFixture fixture,
				int maxFailures,
				int legacyMinimum,
				int jitterBound) {
			GameTestEntityAccess.clearTargetGoals(mob);
			BlockPos center = context.getAbsolutePos(fixture.center());
			VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
			try {
				ActivitySignManager.recordSign(context.getWorld(), center, ActivitySign.Type.EXPLOSION, 100.0D);
				GoalSelector selector = goalSelector(mob);
				selector.tick();
				CrossedTraversalGoal traversal = mob.getTraversalGoal();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
						"fixture must establish activity before terminal null-sweep failure");
				Object activity = liveActivityProvider(traversal);
				setObjectField(activity, "selected", center);
				setLongField(activity, "searchUntil", context.getWorld().getTime() + 200L);
				setIntField(activity, "failedSearchSelections", maxFailures);
				setLongField(activity, "nextSearchSelectionAt", 0L);
				setLongField(activity, "lastSearchSelectionTick", Long.MIN_VALUE);
				mob.setVillageWarningInvestigationTarget(center.add(0, 0, 2), 700L);

				context.runAtTick(context.getTick() + 1L, () -> {
					long now = context.getWorld().getTime();
					mob.getRandom().setSeed(fixture.seed());
					selector.tick();
					context.assertTrue(traversal.getObjective() != null
							&& traversal.getObjective().kind() == TraversalObjective.Kind.ACTIVITY,
							"cap-crossing null sweep must retain ACTIVITY through the same selector/world tick");
					long deadline = longField(activity, "nextScanAt");
					long minimum = now + Math.max(legacyMinimum, PressureSettings.getHunterActivityScanIntervalTicks());
					context.assertTrue(deadline >= minimum && deadline < minimum + jitterBound,
							"terminal failure cooldown must stay inside the exact legacy archetype bound");

					context.runAtTick(context.getTick() + 1L, () -> {
						try {
							selector.tick();
							context.assertTrue(traversal.getObjective() != null
									&& traversal.getObjective().kind() == TraversalObjective.Kind.INVESTIGATION,
									"terminal activity failure must hand the selector slot to the waiting warning next world tick");
							context.complete();
						} finally {
							evidence.restore(context.getWorld());
							mob.discard();
						}
					});
				});
			} catch (RuntimeException | Error failure) {
				evidence.restore(context.getWorld());
				mob.discard();
				throw failure;
			}
		}

	private static void assertPostArrivalSweepSkipsUnreachable(
			TestContext context,
			AbstractCrossedEntity mob,
			SweepFixture fixture,
			int range) {
		BlockPos center = context.getAbsolutePos(fixture.center());
		BlockPos unreachable = context.getAbsolutePos(fixture.unreachable());
		BlockPos reachable = context.getAbsolutePos(fixture.reachable());
		ActivitySign created = null;
		VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
		try {
			context.assertTrue(CrossedNavigationHelper.findNearestLoadedGroundPos(
					context.getWorld(), unreachable, 0, 5).isPresent(),
					"first sweep sample must be valid loaded ground");
			context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(mob, unreachable, 0, 5).isEmpty(),
					"first sweep sample must be loaded but unreachable");
			context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(mob, reachable, 0, 5).isPresent(),
					"second sweep sample must be a reachable alternative");

			ActivitySignManager.recordSign(context.getWorld(), center, ActivitySign.Type.EXPLOSION, 100.0D);
			created = ActivitySignManager.getNearbySigns(context.getWorld(), center, 2, 512).stream()
					.filter(candidate -> candidate.getType() == ActivitySign.Type.EXPLOSION && candidate.getPos().equals(center))
					.findFirst().orElse(null);
			context.assertTrue(created != null, "fixture must create an isolated activity sign at the arrived center");
			context.assertTrue(ActivitySignManager.findBestSign(
					context.getWorld(), mob.getBlockPos(), range, context.getWorld().getTime()).orElse(null) == created,
					"arrived-center sign must be selected before the post-arrival sweep");

			CrossedNavigationRequest navigation = (CrossedNavigationRequest) mob.getNavigation();
			long requestRevision = navigation.crossedNomad$getRequestRevision();
			mob.getRandom().setSeed(fixture.seed());
			TraversalObjective objective = activityProvider().currentObjective(mob);

			context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.ACTIVITY,
					"post-arrival activity search must retain a reachable sweep objective");
			context.assertEquals(objective.position(), reachable,
					"loaded-but-unreachable first sample must be skipped for the reachable alternative");
			context.assertTrue(!objective.position().equals(unreachable),
					"post-arrival activity search must never publish the unreachable loaded sample");
			context.assertEquals(navigation.crossedNomad$getRequestRevision(), requestRevision,
					"reachable sweep selection must not issue a MOVE/navigation request");
			context.assertTrue(mob.getNavigation().getCurrentPath() == null,
					"reachable sweep selection must leave navigation ownership untouched");
		} finally {
			evidence.restore(context.getWorld());
			mob.discard();
		}
		context.complete();
	}

	private static void assertNullSweepRetriesWithoutWarningPreemption(
			TestContext context,
			AbstractCrossedEntity mob,
			RetryFixture fixture,
			int range) {
		BlockPos center = context.getAbsolutePos(fixture.center());
		BlockPos recovered = context.getAbsolutePos(fixture.recovered());
		VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(context.getWorld());
		try {
			ActivitySignManager.recordSign(context.getWorld(), center, ActivitySign.Type.EXPLOSION, 100.0D);
			ActivitySign created = ActivitySignManager.getNearbySigns(context.getWorld(), center, 2, 512).stream()
					.filter(candidate -> candidate.getType() == ActivitySign.Type.EXPLOSION && candidate.getPos().equals(center))
					.findFirst().orElse(null);
			context.assertTrue(created != null, "retry fixture must create an isolated activity sign at the arrived center");
			context.assertTrue(ActivitySignManager.findBestSign(
					context.getWorld(), mob.getBlockPos(), range, context.getWorld().getTime()).orElse(null) == created,
					"retry fixture sign must be selected before the post-arrival sweep");

			mob.getRandom().setSeed(fixture.seed());
			context.assertTrue(CrossedNavigationHelper.pickSearchPosAround(
					mob, center, fixture.radius(), 5, fixture.attempts()).isEmpty(),
					"retry fixture must force the first complete bounded sweep-selection pass to return null");
			mob.getRandom().setSeed(fixture.seed());

			CrossedObjectiveProvider provider = activityProvider();
			CrossedNavigationRequest navigation = (CrossedNavigationRequest) mob.getNavigation();
			long requestRevision = navigation.crossedNomad$getRequestRevision();
			TraversalObjective first = provider.currentObjective(mob);
			context.assertTrue(first != null && first.kind() == TraversalObjective.Kind.ACTIVITY
					&& first.position().equals(center),
					"a null sweep pass must retain ACTIVITY ownership at the already-arrived position");

			mob.setVillageWarningInvestigationTarget(center.add(0, 0, 2), 700L);
			TraversalObjective waiting = provider.currentObjective(mob);
			context.assertTrue(mob.hasActiveVillageWarningInvestigation(),
					"retry fixture must make a competing warning objective available");
			context.assertTrue(waiting != null && waiting.kind() == TraversalObjective.Kind.ACTIVITY
					&& waiting.position().equals(center),
					"warning must not preempt retained ACTIVITY ownership during the legacy retry delay");
			context.assertEquals(navigation.crossedNomad$getRequestRevision(), requestRevision,
					"activity retry bookkeeping must not issue a MOVE/navigation request");
			context.assertTrue(mob.getNavigation().getCurrentPath() == null,
					"activity retry bookkeeping must leave navigation ownership untouched");

				buildSweepWalkway(context, fixture.center(), fixture.recovered());
				setSweepFloor(context, fixture.recovered());
				context.setBlockState(fixture.recovered().east().up(), Blocks.BEDROCK);
				context.assertTrue(CrossedNavigationHelper.findNearestReachableGroundPos(mob, recovered, 0, 5).isPresent(),
						"retry fixture must make the predicted next sweep sample reachable after the first null pass");

				context.runAtTick(context.getTick() + fixture.retryDelay() + 1L, () -> {
					try {
						mob.getRandom().setSeed(fixture.recoverySeed());
						context.assertEquals(CrossedNavigationHelper.pickSearchPosAround(
								mob, center, fixture.radius(), 5, fixture.attempts()).orElse(null), recovered,
								"recovery fixture must make its first deterministic sweep sample the reachable stand");
						mob.getRandom().setSeed(fixture.recoverySeed());
						TraversalObjective recoveredObjective = provider.currentObjective(mob);
						context.assertTrue(recoveredObjective != null && recoveredObjective.kind() == TraversalObjective.Kind.ACTIVITY,
								"activity provider must retry after the legacy target-selection delay");
						context.assertEquals(recoveredObjective.position(), recovered,
								"successful retry must adopt the newly reachable sweep position");
						context.assertTrue(mob.hasActiveVillageWarningInvestigation(),
								"competing warning state may remain live but must not steal the recovered activity objective");
						context.assertEquals(navigation.crossedNomad$getRequestRevision(), requestRevision,
								"successful sweep retry selection must not issue a MOVE/navigation request");
						context.assertTrue(mob.getNavigation().getCurrentPath() == null,
								"successful sweep retry selection must leave navigation ownership untouched");
						context.complete();
					} finally {
						evidence.restore(context.getWorld());
						mob.discard();
					}
				});
		} catch (RuntimeException | Error failure) {
			evidence.restore(context.getWorld());
			mob.discard();
			throw failure;
		}
	}

		private static CrossedObjectiveProvider activityProvider() {
		return CrossedObjectiveProviders.defaults().stream()
				.filter(provider -> provider.getClass().getSimpleName().equals("WarningActivityProvider"))
				.findFirst()
					.orElseThrow(() -> new IllegalStateException("V2 warning/activity provider missing from default objective providers"));
		}

		private static GoalSelector goalSelector(AbstractCrossedEntity mob) {
			try {
				Field field = MobEntity.class.getDeclaredField("goalSelector");
				field.setAccessible(true);
				return (GoalSelector) field.get(mob);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
			}
		}

			private static Object liveActivityProvider(CrossedTraversalGoal traversal) {
			try {
				Field providersField = CrossedTraversalGoal.class.getDeclaredField("providers");
				providersField.setAccessible(true);
				for (Object provider : (List<?>) providersField.get(traversal)) {
					if (!provider.getClass().getSimpleName().equals("WarningActivityProvider")) {
						continue;
					}
					Field activityField = provider.getClass().getDeclaredField("activity");
					activityField.setAccessible(true);
					return activityField.get(provider);
				}
				throw new AssertionError("live V2 warning/activity provider missing");
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError(exception);
				}
			}

			private static Object liveWarningProvider(CrossedTraversalGoal traversal) {
				try {
					Field providersField = CrossedTraversalGoal.class.getDeclaredField("providers");
					providersField.setAccessible(true);
					for (Object provider : (List<?>) providersField.get(traversal)) {
						if (!provider.getClass().getSimpleName().equals("WarningActivityProvider")) {
							continue;
						}
						Field warningField = provider.getClass().getDeclaredField("warning");
						warningField.setAccessible(true);
						return warningField.get(provider);
					}
					throw new AssertionError("live V2 warning/activity provider missing");
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError(exception);
				}
			}

		private static void setIntField(Object owner, String name, int value) {
			try {
				Field field = owner.getClass().getDeclaredField(name);
				field.setAccessible(true);
				field.setInt(owner, value);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
			}
		}

		private static void setLongField(Object owner, String name, long value) {
				try {
					Field field = owner.getClass().getDeclaredField(name);
					field.setAccessible(true);
					field.setLong(owner, value);
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError(exception);
				}
		}

		private static long longField(Object owner, String name) {
			try {
				Field field = owner.getClass().getDeclaredField(name);
				field.setAccessible(true);
				return field.getLong(owner);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
				}
		}

		private static int intField(Object owner, String name) {
			try {
				Field field = owner.getClass().getDeclaredField(name);
				field.setAccessible(true);
				return field.getInt(owner);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
			}
		}

		private static Object objectField(Object owner, String name) {
			try {
				Field field = owner.getClass().getDeclaredField(name);
				field.setAccessible(true);
				return field.get(owner);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
			}
		}

		private static void setObjectField(Object owner, String name, Object value) {
			try {
				Field field = owner.getClass().getDeclaredField(name);
				field.setAccessible(true);
				field.set(owner, value);
			} catch (ReflectiveOperationException exception) {
				throw new AssertionError(exception);
				}
		}

	private static BlockPos isolatedEvidencePos(TestContext context) {
		for (int x : new int[]{8, 14, 20, 26}) {
			for (int z : new int[]{3, 8, 12}) {
				BlockPos candidate = new BlockPos(x, 15, z);
				BlockPos absolute = context.getAbsolutePos(candidate);
				boolean wouldMerge = ActivitySignManager.getNearbySigns(context.getWorld(), absolute, 8, 512).stream()
						.anyMatch(sign -> sign.getType() == ActivitySign.Type.EXPLOSION
								&& sign.getPos().getSquaredDistance(absolute) <= 64.0D);
				if (!wouldMerge) {
					return candidate;
				}
			}
		}
		throw new IllegalStateException("could not isolate a sealed EXPLOSION activity sign from existing evidence");
	}

	private static BlockPos isolatedSweepCenter(TestContext context) {
		for (int x : new int[]{14, 16, 18}) {
			for (int z : new int[]{7, 8}) {
				BlockPos candidate = new BlockPos(x, 9, z);
				BlockPos absolute = context.getAbsolutePos(candidate);
				boolean wouldMerge = ActivitySignManager.getNearbySigns(context.getWorld(), absolute, 8, 512).stream()
						.anyMatch(sign -> sign.getType() == ActivitySign.Type.EXPLOSION
								&& sign.getPos().getSquaredDistance(absolute) <= 64.0D);
				if (!wouldMerge) {
					return candidate;
				}
			}
		}
		throw new IllegalStateException("could not isolate a post-arrival EXPLOSION activity sign from existing evidence");
	}

	private static SweepFixture sweepFixture(BlockPos center, int radius, long seed) {
		Random preview = Random.create(seed);
		BlockPos first = randomSweepSample(center, preview, radius);
		BlockPos second = randomSweepSample(center, preview, radius);
		return new SweepFixture(
				center,
				new BlockPos(first.getX(), center.getY(), first.getZ()),
				new BlockPos(second.getX(), center.getY(), second.getZ()),
				seed);
	}

		private static RetryFixture retryFixture(BlockPos center, int radius, int attempts) {
		for (long seed = 1L; seed < 10_000L; seed++) {
			Random preview = Random.create(seed);
			boolean missesInitialPlatform = true;
			for (int i = 0; i < attempts * 2; i++) {
				BlockPos sample = randomSweepSample(center, preview, radius);
				if (Math.abs(sample.getX() - center.getX()) <= 1 && Math.abs(sample.getZ() - center.getZ()) <= 1) {
					missesInitialPlatform = false;
					break;
				}
			}
			if (!missesInitialPlatform) {
				continue;
			}
			int retryDelay = 20 + preview.nextInt(15);
			BlockPos rawRecovery = randomSweepSample(center, preview, radius);
			BlockPos recovered = new BlockPos(rawRecovery.getX(), center.getY(), rawRecovery.getZ());
			if (recovered.getX() >= 2 && recovered.getX() <= 29
					&& recovered.getZ() >= 2 && recovered.getZ() <= 13
					&& (Math.abs(recovered.getX() - center.getX()) > 1 || Math.abs(recovered.getZ() - center.getZ()) > 1)) {
				long recoverySeed = firstSampleSeed(center, recovered, radius);
					return new RetryFixture(center, recovered, seed, recoverySeed, retryDelay, radius, attempts);
				}
			}
			throw new IllegalStateException("could not derive deterministic activity retry fixture");
		}

		private static SelectionFixture closeSelectionFixture(
				AbstractCrossedEntity mob,
				BlockPos center,
				int radius,
				int attempts,
				BlockPos excluded) {
			for (long seed = 1L; seed < 20_000L; seed++) {
				Random preview = Random.create(seed);
				for (int i = 0; i < attempts; i++) {
					randomSweepSample(center, preview, radius);
				}
				for (int i = 0; i < attempts; i++) {
					BlockPos sample = randomSweepSample(center, preview, radius);
					if (Math.abs(sample.getX() - center.getX()) <= 1
							&& Math.abs(sample.getZ() - center.getZ()) <= 1) {
						BlockPos candidate = new BlockPos(sample.getX(), center.getY(), sample.getZ());
						if (!candidate.equals(excluded)
								&& mob.squaredDistanceTo(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D) <= 20.25D) {
							return new SelectionFixture(seed, candidate.toImmutable());
						}
						break;
					}
				}
			}
			throw new IllegalStateException("could not derive a reachable within-arrival sweep selection");
		}

	private static long firstSampleSeed(BlockPos center, BlockPos target, int radius) {
		for (long seed = 1L; seed < 100_000L; seed++) {
			BlockPos sample = randomSweepSample(center, Random.create(seed), radius);
			if (sample.getX() == target.getX() && sample.getZ() == target.getZ()) {
				return seed;
			}
		}
		throw new IllegalStateException("could not derive deterministic activity recovery seed");
	}

	private static BlockPos randomSweepSample(BlockPos center, Random random, int radius) {
		return center.add(
				random.nextBetween(-radius, radius),
				random.nextBetween(-5, 5),
				random.nextBetween(-radius, radius));
	}

	private static void sparseSweepArena(TestContext context, SweepFixture fixture) {
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				setSweepFloor(context, fixture.center().add(dx, 0, dz));
			}
		}
		buildSweepWalkway(context, fixture.center(), fixture.reachable());
		setSweepFloor(context, fixture.unreachable());
		context.setBlockState(fixture.unreachable().east().up(), Blocks.BEDROCK);
		context.setBlockState(fixture.reachable().east().up(), Blocks.BEDROCK);
	}

	private static void retrySweepArena(TestContext context, RetryFixture fixture) {
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				setSweepFloor(context, fixture.center().add(dx, 0, dz));
			}
		}
	}

	private static void buildSweepWalkway(TestContext context, BlockPos start, BlockPos end) {
		int x = start.getX();
		int z = start.getZ();
		while (x != end.getX()) {
			x += Integer.signum(end.getX() - x);
			setSweepFloor(context, new BlockPos(x, start.getY(), z));
		}
		while (z != end.getZ()) {
			z += Integer.signum(end.getZ() - z);
			setSweepFloor(context, new BlockPos(x, start.getY(), z));
		}
	}

	private static void setSweepFloor(TestContext context, BlockPos feet) {
		context.setBlockState(feet.down(), Blocks.BEDROCK);
		context.setBlockState(feet, Blocks.AIR);
		context.setBlockState(feet.up(), Blocks.AIR);
	}

	private static void sealedVault(TestContext context, BlockPos sign) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				context.setBlockState(new BlockPos(sign.getX() + dx, 13, sign.getZ() + dz), Blocks.BEDROCK);
				boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
				for (int y = 14; y <= 15; y++) {
					context.setBlockState(new BlockPos(sign.getX() + dx, y, sign.getZ() + dz),
							wall ? Blocks.BEDROCK : Blocks.AIR);
				}
			}
		}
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
		for (BlockPos pos : new BlockPos[]{new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

		private record SweepFixture(BlockPos center, BlockPos unreachable, BlockPos reachable, long seed) { }
		private record SelectionFixture(long seed, BlockPos position) { }
	private record RetryFixture(
			BlockPos center,
			BlockPos recovered,
			long seed,
			long recoverySeed,
			int retryDelay,
			int radius,
			int attempts) { }
}
