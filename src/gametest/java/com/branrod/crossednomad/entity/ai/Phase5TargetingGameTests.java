package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.UUID;
import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.gametest.GameTestObjectiveNbtFixtures;
import com.branrod.crossednomad.gametest.VillageWarningEvidenceIsolation;
import com.branrod.crossednomad.mixin.EntityNavigationAccessor;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

/** Real player-list and priority-targeting paths, with no target-selector disabling helper. */
public final class Phase5TargetingGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "named_hidden_forest_canopy_acquisition", tickLimit = 90, required = true)
	public void nearbyHiddenPlayerOnRealLeavesTriggersNamedPursuitWithoutWallVision(TestContext c) {
		for (int x = 5; x <= 20; x++) {
			for (int z = 5; z <= 13; z++) {
				c.setBlockState(new BlockPos(x, 7, z), Blocks.STONE);
			}
		}
		for (int y = 8; y <= 13; y++) {
			c.setBlockState(new BlockPos(15, y, 9), Blocks.OAK_LOG);
		}
		for (int x = 12; x <= 18; x++) {
			for (int z = 7; z <= 11; z++) {
				c.setBlockState(new BlockPos(x, 13, z), Blocks.OAK_LEAVES);
			}
		}
		// A leaves-filled line of sight must not be replaced by a successful
		// natural vanilla route: the only admission here is the new close foliage
		// cue. The tree is six blocks above the actor, not merely a level obstacle.
		for (int y = 10; y <= 12; y++) {
			for (int z = 7; z <= 11; z++) {
				c.setBlockState(new BlockPos(12, y, z), Blocks.OAK_LEAVES);
			}
		}
		NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(7, 8, 9));
		named.setPersistent();
		named.setAiDisabled(true);
		named.setOnGround(true);
		PlayerFixture fixture = player(c, new BlockPos(17, 14, 9));
		ServerPlayerEntity canopyPlayer = fixture.player();
		guarded(c, named, () -> {
			c.assertTrue(!named.canSee(canopyPlayer),
					"fixture must really hide the player behind solid leaves");
			c.assertTrue(c.getBlockState(new BlockPos(17, 13, 9)).isOf(Blocks.OAK_LEAVES)
						&& !canopyPlayer.isSneaking()
						&& canopyPlayer.getY() - named.getY() >= 2.5D,
					"fixture requires a nonsneaking elevated player on actual foliage");
			named.age = Math.floorMod(-named.getId(), 10);
			invokePriority(named);
			c.assertTrue(named.getTarget() == canopyPlayer
					&& named.isValidLiveTarget(canopyPlayer),
					"FIRST WRONG TRANSITION: locally hidden canopy player must start Named pursuit");
			TraversalObjective objective = named.getTraversalGoal().rawObjective();
			c.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.PURSUIT
					&& objective.target() == canopyPlayer,
					"the detected canopy presence must become real route ownership, not a phantom goal");
		}, fixture);
		fixture.close(c);
		named.discard();
		c.complete();
	}
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_phase5_targeting",
            Comparator.comparingLong(ChunkPos::toLong), 400);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_visibility_loss", tickLimit = 60)
    public void visibleAssignedPlayerLosesAdmissionBeforeTraversal(TestContext c) {
        arena(c);
        Crossed hunter = hunter(c);
        PlayerFixture fixture = player(c, new BlockPos(3, 2, 3));
        ServerPlayerEntity player = fixture.player();
        BlockPos evidence = c.getAbsolutePos(new BlockPos(3, 2, 3));
		guarded(c, hunter, () -> {
			hunter.setHuntingPartyInvestigationTarget(evidence, 300L);
			hunter.assignHuntingPartyPlayerTarget(player);
			hunter.getTraversalGoal().tick();
			c.assertTrue(hunter.getTarget() == player && hunter.getTraversalGoal().getObjective().kind() == TraversalObjective.Kind.PURSUIT,
					"observable assigned player must acquire production pursuit");
			// Prime vanilla's visibility cache before moving: admission must not trust a stale cached yes.
			c.assertTrue(hunter.getVisibilityCache().canSee(player), "initial observation");
			move(c, player, new BlockPos(6, 2, 3));
			c.assertTrue(!hunter.canSee(player), "new coordinate must be behind opaque cover");
			// The provider runs before post-super.tick memory cleanup, reproducing the one-tick window.
			var raw = hunter.getTraversalGoal().rawObjective();
			c.assertTrue(raw != null && raw.kind() != TraversalObjective.Kind.PURSUIT && raw.position().equals(evidence),
					"provider admission must retain only prior evidence before any entity tick");
			c.assertTrue(field(hunter, "rememberedPlayerTargetUuid") == null,
					"provider-side visibility loss must consume the remembered marker exactly once");
			long searchUntil = (long) field(hunter, "lastKnownTargetSearchUntil");
			invokeMemory(hunter);
			c.assertEquals(field(hunter, "lastKnownTargetSearchUntil"), searchUntil,
					"same-tick memory cleanup cannot restart or extend the remembered search");
			hunter.getTraversalGoal().tick();
			c.assertTrue(hunter.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.PURSUIT,
					"hidden live coordinate must never be probed as pursuit");
			c.assertEquals(hunter.getLastKnownTargetPos(), evidence, "visibility loss cannot refresh memory");
		}, fixture);
        hunter.setAiDisabled(false);
		c.runAtEveryTick(() -> guarded(c, hunter, () -> assertHidden(c, hunter, player, evidence), fixture));
        c.runAtTick(30L, () -> { fixture.close(c); hunter.discard(); c.complete(); });
    }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_target_switch", tickLimit = 80)
		public void assignedHuntObservationGateAppliesOnlyToAssignedPlayer(TestContext c) {
		arena(c);
		Crossed hunter = hunter(c);
		PlayerFixture assignedFixture = player(c, new BlockPos(3, 2, 3));
			PlayerFixture alternateFixture = player(c, new BlockPos(6, 2, 3));
			ServerPlayerEntity assigned = assignedFixture.player();
			ServerPlayerEntity alternate = alternateFixture.player();
			guarded(c, hunter, () -> {
				BlockPos assignedObservation = assigned.getBlockPos().toImmutable();
				hunter.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(2, 2, 5)), 300L);
				hunter.assignHuntingPartyPlayerTarget(assigned);
				c.assertTrue(hunter.getTarget() == assigned, "visible assigned player establishes the hunt observation boundary");
				move(c, assigned, new BlockPos(6, 2, 5));
				c.assertTrue(!hunter.canSee(assigned) && !hunter.canSee(alternate), "both players must be hidden behind the wall");
					var alternatePath = CrossedNaturalPathProbe.findFreshPathTo(hunter, alternate, 1);
					c.assertTrue(alternatePath != null && alternatePath.reachesTarget(), "alternate hidden player must be pathable around cover");
					c.assertTrue(hunter.requiresFreshAssignedPlayerObservation(assigned),
							"the actual assigned player must retain the fresh-observation gate");
					c.assertTrue(!hunter.requiresFreshAssignedPlayerObservation(alternate),
							"an unrelated player must not inherit the assigned player's fresh-observation gate");
					c.assertTrue(hunter.canTrackLiveTarget(alternate),
							"ordinary hidden pathable player remains eligible under normal live-target rules");

					hunter.age = Math.floorMod(-hunter.getId(), 10);
					invokePriority(hunter);
					c.assertTrue(hunter.getTarget() == alternate,
							"assigned-player observation rules must not block normal priority admission for another player");
					var hiddenObjective = hunter.getTraversalGoal().rawObjective();
					c.assertTrue(hiddenObjective != null && hiddenObjective.kind() == TraversalObjective.Kind.PURSUIT,
							"ordinary admitted alternate player must produce normal pursuit");
					c.assertEquals(hunter.getLastKnownTargetPos(), assignedObservation,
							"ordinary alternate admission must not relabel the assigned player's remembered coordinate");
					c.assertEquals(field(hunter, "lastKnownTargetPlayerUuid"), assigned.getUuid(),
							"remembered evidence remains stamped to the assigned player until legitimate alternate observation refreshes it");
					c.assertEquals(field(hunter, "rememberedPlayerTargetUuid"), alternate.getUuid(),
							"the live-target generation must still advance to the admitted alternate player");
				}, assignedFixture, alternateFixture);

				assignedFixture.close(c); alternateFixture.close(c); hunter.discard(); c.complete();
			}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_target_switch_loss", tickLimit = 80)
		public void switchedPlayerCannotRestartPriorPlayersCoordinateBeforeMemory(TestContext c) {
			arena(c);
			Crossed hunter = hunter(c);
			PlayerFixture assignedFixture = player(c, new BlockPos(3, 2, 3));
			PlayerFixture alternateFixture = player(c, new BlockPos(6, 2, 3));
			ServerPlayerEntity assigned = assignedFixture.player();
			ServerPlayerEntity alternate = alternateFixture.player();
			guarded(c, hunter, () -> {
				BlockPos assignedObservation = assigned.getBlockPos().toImmutable();
				hunter.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(2, 2, 5)), 300L);
				hunter.assignHuntingPartyPlayerTarget(assigned);
				c.assertEquals(field(hunter, "lastKnownTargetPlayerUuid"), assigned.getUuid(),
						"fixture must start with A-stamped remembered evidence");

					move(c, assigned, new BlockPos(6, 2, 5));
					move(c, alternate, new BlockPos(3, 2, 5));
					c.assertTrue(!hunter.canSee(assigned) && hunter.canSee(alternate),
							"A must be hidden while B is a legitimate visible replacement");
					hunter.age = Math.floorMod(-hunter.getId(), 10);
						invokePriority(hunter);
						c.assertTrue(hunter.getTarget() == alternate, "priority targeting must switch A to visible B");
						c.assertTrue(!hunter.hasActiveLastKnownTargetSearch(),
								"adopting B must retire the A-bound search started while dropping hidden A");
					c.assertEquals(hunter.getLastKnownTargetPos(), assignedObservation,
							"switching live target alone must not relabel A's coordinate as B evidence");
					c.assertEquals(field(hunter, "lastKnownTargetPlayerUuid"), assigned.getUuid(),
							"retiring A's search must preserve the coordinate's A identity stamp");
				c.assertEquals(field(hunter, "rememberedPlayerTargetUuid"), alternate.getUuid(),
						"B identity generation must advance at the live-target transition");

					hunter.age = 1; // Deliberately off the periodic remembered-coordinate refresh boundary.
					move(c, alternate, new BlockPos(6, 2, 3));
					c.assertTrue(!hunter.canSee(alternate), "B must be hidden before target memory can refresh");
					TraversalObjective raw = hunter.getTraversalGoal().rawObjective();
					c.assertTrue(hunter.getTarget() == alternate,
							"B is not the assigned player and therefore remains under ordinary pathable-player admission");
					c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.PURSUIT && raw.target() == alternate,
							"hidden non-assigned B must remain the live pursuit rather than falling back to stale A evidence");
					c.assertTrue(!hunter.hasActiveLastKnownTargetSearch(),
							"B pursuit before memory refresh must not restart A's remembered coordinate");
					c.assertEquals(hunter.getLastKnownTargetPos(), assignedObservation,
							"A's coordinate must remain merely A-stamped evidence and never become B's search objective");
			}, assignedFixture, alternateFixture);
			assignedFixture.close(c); alternateFixture.close(c); hunter.discard(); c.complete();
		}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_resolution_snapshot", tickLimit = 40)
		public void v2ResolutionReusesTargetValidityAndRangedVisibility(TestContext c) {
			arena(c);
			CountingHunter hunter = new CountingHunter(c.getWorld());
		Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
		hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
		c.getWorld().spawnEntity(hunter);
		hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
		var target = c.spawnEntity(net.minecraft.entity.EntityType.VILLAGER, new BlockPos(3, 2, 6));
		target.setAiDisabled(true); target.setInvulnerable(true); target.setPersistent();
		hunter.setTarget(target);
		hunter.getTraversalGoal().start();
		hunter.resetResolutionCounts();

		hunter.getTraversalGoal().tick();

		c.assertEquals(hunter.targetValidityChecks, 1,
				"one V2 objective-resolution tick must validate the live target once");
		c.assertEquals(hunter.rangedVisibilityChecks, 1,
				"one V2 objective-resolution tick must reuse one ranged visibility decision");
			hunter.discard(); target.discard(); c.complete();
		}

			@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_ranged_snapshot", tickLimit = 40)
			public void rangedAttackTickReusesItsVisibilityDecision(TestContext c) {
			arena(c);
			CountingHunter hunter = new CountingHunter(c.getWorld());
			Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
			hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
			c.getWorld().spawnEntity(hunter);
			hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
			var target = c.spawnEntity(net.minecraft.entity.EntityType.VILLAGER, new BlockPos(3, 2, 6));
			target.setAiDisabled(true); target.setInvulnerable(true); target.setPersistent();
			hunter.setTarget(target);
			CrossedRangedAttackGoal ranged = new CrossedRangedAttackGoal(hunter);
			hunter.resetResolutionCounts();

			ranged.tick();

			c.assertEquals(hunter.rangedVisibilityChecks, 1,
					"ranged tick must reuse the LOS result passed into shouldUseRangedAttack");
					hunter.discard(); target.discard(); c.complete();
				}

				@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_melee_selector_snapshot", tickLimit = 40)
				public void runningMeleeSelectorReusesOneAssignedPlayerAdmission(TestContext c) {
					arena(c);
					AssignedLosCountingHunter hunter = new AssignedLosCountingHunter(c.getWorld());
					Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
					hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
					c.getWorld().spawnEntity(hunter);
					hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
							GoalSelector selector = goalSelector(hunter);
							selector.clear(goal -> !(goal instanceof CrossedTraversalMeleeGoal));
							CrossedTraversalMeleeGoal melee = selector.getGoals().stream()
									.filter(goal -> goal.getGoal() instanceof CrossedTraversalMeleeGoal)
									.map(goal -> (CrossedTraversalMeleeGoal) goal.getGoal())
									.findFirst().orElseThrow();
							PlayerFixture fixture = player(c, new BlockPos(3, 2, 3));
							ServerPlayerEntity player = fixture.player();
						guarded(c, hunter, () -> {
							hunter.watchAssignedPlayer(player);
							hunter.setHuntingPartyInvestigationTarget(player.getBlockPos(), 300L);
							hunter.assignHuntingPartyPlayerTarget(player);
							c.assertTrue(hunter.getTarget() == player,
									"fixture must establish a visible assigned V2 player for melee admission");

							selector.tick();
							c.assertTrue(selector.getGoals().stream().anyMatch(goal -> goal.isRunning()
									&& goal.getGoal() instanceof CrossedTraversalMeleeGoal),
								"first real GoalSelector tick must start the V2 melee goal before measuring continuation");

						}, fixture);
							c.runAtTick(1L, () -> {
								guarded(c, hunter, () -> {
									// The normal entity tick has already primed the exact same-world-tick assigned-player
									// observation cache. Change geometry before measuring so this manual selector lifecycle
									// must perform one fresh admission, then may reuse it within the selector tick.
									move(c, player, new BlockPos(3, 2, 4));
									hunter.resetAssignedLosChecks();
									selector.tick();
									c.assertEquals(hunter.rawAssignedLosChecks, 1,
											"changed post-entity-tick geometry must force one fresh assigned-player admission shared by melee shouldContinue + tick");

									c.assertTrue(melee.shouldContinue(), "fixture must remain admitted before testing cache invalidation");
									hunter.resetAssignedLosChecks();
									move(c, player, new BlockPos(3, 2, 5));
									melee.tick();
								c.assertEquals(hunter.rawAssignedLosChecks, 1,
										"same-tick assigned-player movement must invalidate the continuation admission snapshot");
							}, fixture);
							fixture.close(c); hunter.discard(); c.complete();
						});
					}

				@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_ranged_selector_snapshot", tickLimit = 40)
				public void runningRangedSelectorReusesAssignedPlayerAdmissionLos(TestContext c) {
				arena(c);
				AssignedLosCountingHunter hunter = new AssignedLosCountingHunter(c.getWorld());
				Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
				hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
				c.getWorld().spawnEntity(hunter);
				hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
				hunter.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
				hunter.setRangedShotsRemaining(8);
				PlayerFixture fixture = player(c, new BlockPos(3, 2, 6));
				ServerPlayerEntity player = fixture.player();
				guarded(c, hunter, () -> {
					hunter.watchAssignedPlayer(player);
					hunter.setHuntingPartyInvestigationTarget(player.getBlockPos(), 300L);
					hunter.assignHuntingPartyPlayerTarget(player);
					c.assertTrue(hunter.getTarget() == player && hunter.shouldUseRangedAttack(player),
							"fixture must establish a visible assigned V2 player in the ranged firing window");

					GoalSelector selector = goalSelector(hunter);
					selector.clear(goal -> !(goal instanceof CrossedRangedAttackGoal));
					selector.tick();
					c.assertTrue(selector.getGoals().stream().anyMatch(goal -> goal.isRunning()
								&& goal.getGoal() instanceof CrossedRangedAttackGoal),
								"first real GoalSelector tick must start the ranged goal before measuring continuation");

						move(c, player, new BlockPos(3, 2, 5));
						hunter.resetAssignedLosChecks();
						selector.tick();
						c.assertEquals(hunter.rawAssignedLosChecks, 1,
								"movement must force one fresh assigned admission while ranged shouldContinue + tick reuse that admitted target");
					}, fixture);
					fixture.close(c); hunter.discard(); c.complete();
				}

				@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_assigned_tick_observation", tickLimit = 40)
				public void fullEntityTrackingTickReusesOneAssignedPlayerAdmissionLos(TestContext c) {
					arena(c);
					AssignedLosCountingHunter hunter = new AssignedLosCountingHunter(c.getWorld());
					Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
					hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
					c.getWorld().spawnEntity(hunter);
					hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
					PlayerFixture fixture = player(c, new BlockPos(3, 2, 3));
					ServerPlayerEntity player = fixture.player();
					guarded(c, hunter, () -> {
						hunter.watchAssignedPlayer(player);
						hunter.setHuntingPartyInvestigationTarget(player.getBlockPos(), 300L);
						hunter.assignHuntingPartyPlayerTarget(player);
						c.assertTrue(hunter.getTarget() == player,
								"fixture must establish an observable assigned V2 player before the full entity tick");

								// Hit both the priority-target and pursuit-audio cadence, while
								// avoiding the independent 40-tick activity-trace sample. The audio
								// must reuse the already admitted assigned-player observation.
								hunter.age = 20 + Math.floorMod(-hunter.getId(), 40);
							hunter.resetAssignedLosChecks();
							hunter.tick();

						c.assertEquals(Math.floorMod(hunter.age + hunter.getId(), 10), 0,
								"fixture must exercise the periodic priority-target phase inside this full entity tick");
						c.assertEquals(Math.floorMod(hunter.age + hunter.getId(), 40), 20,
								"fixture must also exercise pursuit-audio cadence without the activity LOS sample");
							c.assertEquals(hunter.rawAssignedLosChecks, 1,
									"post-super tickAssigned, player-memory getTarget, and priority targeting must discard the pre-super cache then share one fresh LOS admission");
						c.assertTrue(hunter.getTarget() == player,
								"same-tick observation reuse must preserve the valid assigned live target");
					}, fixture);
					fixture.close(c); hunter.discard(); c.complete();
				}

					@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_assigned_tick_observation", tickLimit = 40)
					public void sameTickAssignedObservationInvalidatesForMovementValidityAndAssignment(TestContext c) {
					arena(c);
					AssignedLosCountingHunter hunter = new AssignedLosCountingHunter(c.getWorld());
					Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
					hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
					c.getWorld().spawnEntity(hunter);
					hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
					PlayerFixture firstFixture = player(c, new BlockPos(3, 2, 3));
					PlayerFixture secondFixture = player(c, new BlockPos(3, 2, 5));
					ServerPlayerEntity first = firstFixture.player();
					ServerPlayerEntity second = secondFixture.player();
					guarded(c, hunter, () -> {
						hunter.watchAssignedPlayer(first);
						hunter.watchAssignedPlayer(second);
						hunter.setHuntingPartyInvestigationTarget(first.getBlockPos(), 300L);
						hunter.assignHuntingPartyPlayerTarget(first);
						c.assertTrue(hunter.getTarget() == first, "fixture must begin on the first visible assignment");

						hunter.resetAssignedLosChecks();
						move(c, first, new BlockPos(3, 2, 4));
						c.assertTrue(hunter.getTarget() == first,
								"same-tick player movement must recompute and retain a still-visible assignment");
						c.assertEquals(hunter.rawAssignedLosChecks, 1,
								"changed player coordinates must invalidate the prior assigned-player observation");
						c.assertTrue(hunter.getTarget() == first, "unchanged same-tick geometry must reuse the recomputed observation");
						c.assertEquals(hunter.rawAssignedLosChecks, 1,
								"unchanged same-tick player/mob geometry must not raycast again");

						Vec3d movedHunter = hunter.getPos().add(0.25D, 0.0D, 0.0D);
						hunter.refreshPositionAndAngles(movedHunter.x, movedHunter.y, movedHunter.z, 0.0F, 0.0F);
						c.assertTrue(hunter.getTarget() == first,
								"same-tick mob movement must recompute from the new observation origin");
						c.assertEquals(hunter.rawAssignedLosChecks, 2,
								"changed mob coordinates must invalidate the prior assigned-player observation");

						first.changeGameMode(GameMode.CREATIVE);
						c.assertTrue(hunter.getTarget() == null,
								"creative validity loss must invalidate the assigned target immediately without trusting cached LOS");
						first.changeGameMode(GameMode.SURVIVAL);
						hunter.assignHuntingPartyPlayerTarget(first);
						c.assertTrue(hunter.getTarget() == first,
								"returning to survival in the same tick must require and pass a fresh observation");
						c.assertEquals(hunter.rawAssignedLosChecks, 3,
								"validity recovery after cache invalidation must perform one new raw assigned-player LOS");

						hunter.assignHuntingPartyPlayerTarget(second);
						c.assertTrue(hunter.getTarget() == second,
								"same-tick assignment change must admit the exact newly assigned player reference");
						c.assertEquals(hunter.rawAssignedLosChecks, 4,
								"assignment revision/reference change must invalidate the prior observation exactly once");
						c.assertTrue(hunter.getTarget() == second,
								"the newly assigned player may reuse its own exact same-tick observation");
						c.assertEquals(hunter.rawAssignedLosChecks, 4,
								"new assignment reuse cannot perform a second same-tick raw LOS");
					}, firstFixture, secondFixture);
						firstFixture.close(c); secondFixture.close(c); hunter.discard(); c.complete();
					}

					@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_assigned_trace_los", tickLimit = 40)
					public void assignedPlayerTraceSampleReusesFreshAdmissionLos(TestContext c) {
						arena(c);
						AssignedLosCountingHunter hunter = new AssignedLosCountingHunter(c.getWorld());
						Vec3d spawn = Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(2, 2, 3)));
						hunter.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
						c.getWorld().spawnEntity(hunter);
						hunter.setPersistent(); hunter.setAiDisabled(true); hunter.setOnGround(true);
						PlayerFixture fixture = player(c, new BlockPos(3, 2, 3));
						ServerPlayerEntity player = fixture.player();
						VillageWarningEvidenceIsolation.Snapshot evidence = VillageWarningEvidenceIsolation.capture(c.getWorld());
						try {
							guarded(c, hunter, () -> {
								hunter.watchAssignedPlayer(player);
								hunter.setHuntingPartyInvestigationTarget(player.getBlockPos(), 300L);
								hunter.assignHuntingPartyPlayerTarget(player);
									c.assertTrue(hunter.getTarget() == player,
											"fixture must establish a visible assigned V2 player before the trace cadence");
									BlockPos tracePos = player.getBlockPos();
									c.assertTrue(ActivitySignManager.getNearbySigns(c.getWorld(), tracePos, 0, 512).stream()
											.noneMatch(sign -> sign.getType() == ActivitySign.Type.TRACE
													&& tracePos.equals(sign.getPos())),
											"fixture must begin without an exact TRACE sign at the sampled player position");

										// A direct entity tick does not advance age here; pin the real Hunter
										// TRACE cadence explicitly so the subclass branch executes deterministically.
									hunter.age = 40;
									hunter.resetAssignedLosChecks();
									hunter.tick();

										c.assertEquals(hunter.rawAssignedLosChecks, 1,
												"assigned-player tracking and TRACE sampling must share one fresh raw LOS admission");
									c.assertTrue(ActivitySignManager.getNearbySigns(c.getWorld(), tracePos, 0, 512).stream()
											.anyMatch(sign -> sign.getType() == ActivitySign.Type.TRACE
													&& tracePos.equals(sign.getPos())),
											"real Hunter TRACE cadence must record its production TRACE side effect");
									c.assertTrue(hunter.getTarget() == player,
										"TRACE reuse must preserve the admitted assigned target");
							}, fixture);
							fixture.close(c); hunter.discard(); c.complete();
						} finally {
							evidence.restore(c.getWorld());
						}
					}

		    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_pathable_assigned", tickLimit = 130)
    public void hiddenPathableAssignedPlayerCannotUsePriorityFallback(TestContext c) {
        arena(c);
        Crossed hunter = hunter(c);
        PlayerFixture fixture = player(c, new BlockPos(6, 2, 3));
        ServerPlayerEntity player = fixture.player();
        BlockPos evidence = c.getAbsolutePos(new BlockPos(2, 2, 5));
		guarded(c, hunter, () -> {
			hunter.setHuntingPartyInvestigationTarget(evidence, 300L);
			c.assertTrue(!hunter.canSee(player), "LOS obstruction must hide the real survival player");
			var path = CrossedNaturalPathProbe.findFreshPathTo(hunter, player, 1);
			c.assertTrue(path != null && path.reachesTarget(), "hidden player must have a complete route around the corner");
			hunter.assignHuntingPartyPlayerTarget(player);
			hunter.setAiDisabled(false);
		}, fixture);
        c.runAtEveryTick(() -> {
            if (c.getTick() < 95L) {
				guarded(c, hunter, () -> {
					c.assertTrue(hunter.getTarget() != player && hunter.getLastKnownTargetPos() == null,
							"normal priority rechecks cannot acquire a hidden assigned player");
					var objective = hunter.getTraversalGoal().getObjective();
					c.assertTrue(objective == null || objective.kind() != TraversalObjective.Kind.PURSUIT,
							"path-based priority fallback cannot manufacture pursuit");
				}, fixture);
            }
        });
        c.runAtTick(95L, () -> move(c, player, new BlockPos(3, 2, 3)));
        c.runAtTick(110L, () -> {
			guarded(c, hunter, () -> {
				c.assertTrue(hunter.canSee(player) && hunter.getTarget() == player,
						"nearby observation must permit normal acquisition again");
				c.assertTrue(hunter.getLastKnownTargetPos().equals(player.getBlockPos()), "allowed observation refreshes memory");
			}, fixture);
            fixture.close(c); hunter.discard(); c.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_priority_probe")
	    public void productionPriorityProbePreservesTraversalNavigation(TestContext c) {
        arena(c);
        Crossed hunter = hunter(c);
        hunter.setVillageWarningInvestigationTarget(c.getAbsolutePos(new BlockPos(2, 2, 6)), 300L);
        hunter.getTraversalGoal().tick();
        var navigation = hunter.getNavigation();
        var path = navigation.getCurrentPath();
        c.assertTrue(path != null && !path.isFinished(), "traversal must own an active route");
        var access = (EntityNavigationAccessor) navigation;
        var target = access.crossedNomad$getCurrentTarget();
        int distance = access.crossedNomad$getCurrentDistance();
        Vec3i anchor = new Vec3i(11, 12, 13);
        access.crossedNomad$setLastNodePosition(anchor);
        access.crossedNomad$setCurrentNodeMs(137L);
        access.crossedNomad$setCurrentNodeTimeout(271.0D);
        access.crossedNomad$setNearPathStartPos(true);
        long revision = ((CrossedNavigationRequest) navigation).crossedNomad$getRequestRevision();
        Object owner = field(hunter.getTraversalGoal(), "ownedRequest");
        PlayerFixture fixture = player(c, new BlockPos(6, 2, 3));
		guarded(c, hunter, () -> {
			c.assertTrue(!hunter.canSee(fixture.player()), "ordinary priority candidate must be unseen");
			hunter.age = Math.floorMod(-hunter.getId(), 10);
			invokePriority(hunter);
			c.assertTrue(hunter.getTarget() == fixture.player(), "reachable non-assigned candidate remains eligible through production priority probing");
			c.assertTrue((long) field(hunter, "nextPriorityPlayerPathCheckTick") > c.getWorld().getTime(), "actual timed priority path branch must execute");
			c.assertTrue(navigation.getCurrentPath() == path, "probe cannot replace current path");
			c.assertEquals(access.crossedNomad$getCurrentTarget(), target, "probe preserves navigation target");
			c.assertEquals(access.crossedNomad$getCurrentDistance(), distance, "probe preserves distance");
			c.assertEquals(access.crossedNomad$getLastNodePosition(), anchor, "probe preserves timeout anchor");
			c.assertEquals(access.crossedNomad$getCurrentNodeMs(), 137L, "probe preserves node elapsed time");
			c.assertEquals(access.crossedNomad$getCurrentNodeTimeout(), 271.0D, "probe preserves timeout");
			c.assertTrue(access.crossedNomad$isNearPathStartPos(), "probe preserves near-start flag");
			c.assertEquals(((CrossedNavigationRequest) navigation).crossedNomad$getRequestRevision(), revision, "probe issues no navigation request");
			c.assertEquals(field(hunter.getTraversalGoal(), "ownedRequest"), owner, "probe preserves traversal ownership");
		}, fixture);
	        fixture.close(c); hunter.discard(); c.complete();
	    }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_copied_objective_ttl", tickLimit = 60)
	public void copiedHuntAndWarningDeadlinesDoNotRollForwardAndSurviveReload(TestContext c) {
		arena(c);
		NamedCrewCrossedEntity leader = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		NamedCrewCrossedEntity follower = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 2));
		leader.setAiDisabled(true); leader.setNoGravity(true); leader.setPersistent();
		follower.setAiDisabled(true); follower.setNoGravity(true); follower.setPersistent();
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);

		BlockPos hunt = c.getAbsolutePos(new BlockPos(5, 2, 2));
		BlockPos warning = c.getAbsolutePos(new BlockPos(5, 2, 3));
		leader.setHuntingPartyInvestigationTarget(hunt, 20L);
		leader.setVillageWarningInvestigationTarget(warning, 30L);
		GameTestObjectiveNbtFixtures.loadCopiedHuntingPartyInvestigation(follower, leader);
		GameTestObjectiveNbtFixtures.loadCopiedVillageWarning(follower, leader);

			NbtCompound leaderState = new NbtCompound();
			leader.writeCustomDataToNbt(leaderState);
			long sourceHuntUntil = leaderState.getLong("HuntingPartyInvestigationUntil");
			long sourceWarningUntil = leaderState.getLong("VillageWarningInvestigationUntil");
			c.assertTrue(leaderState.containsUuid("VillageWarningInvestigationGeneration"),
					"active source warning must persist its durable generation token");
			UUID sourceWarningGeneration = leaderState.getUuid("VillageWarningInvestigationGeneration");
			NbtCompound firstCopy = new NbtCompound();
			follower.writeCustomDataToNbt(firstCopy);
		c.assertEquals(firstCopy.getLong("HuntingPartyInvestigationUntil"), sourceHuntUntil,
				"copied hunt deadline must equal the source deadline, not now + a fresh duration");
		c.assertEquals(firstCopy.getLong("HuntingPartyInvestigationCopiedExpiryCap"), sourceHuntUntil,
				"copied hunt must persist its absolute source-expiry cap");
		c.assertEquals(firstCopy.getLong("VillageWarningInvestigationUntil"), sourceWarningUntil,
				"copied warning deadline must equal the source deadline, not now + a fresh duration");
			c.assertEquals(firstCopy.getLong("VillageWarningInvestigationCopiedExpiryCap"), sourceWarningUntil,
					"copied warning must persist its absolute source-expiry cap");
			c.assertEquals(firstCopy.getUuid("VillageWarningInvestigationGeneration"), sourceWarningGeneration,
					"copied warning must preserve the source generation token");

		NamedCrewCrossedEntity[] restored = new NamedCrewCrossedEntity[1];
		c.runAtTick(5L, () -> {
			GameTestObjectiveNbtFixtures.loadCopiedHuntingPartyInvestigation(follower, leader);
			GameTestObjectiveNbtFixtures.loadCopiedVillageWarning(follower, leader);
			NbtCompound repeatedCopy = new NbtCompound();
			follower.writeCustomDataToNbt(repeatedCopy);
			c.assertEquals(repeatedCopy.getLong("HuntingPartyInvestigationUntil"), sourceHuntUntil,
					"repeated leader hunt copies must not roll the deadline forward");
			c.assertEquals(repeatedCopy.getLong("HuntingPartyInvestigationCopiedExpiryCap"), sourceHuntUntil,
					"repeated leader hunt copies must retain the original absolute cap");
			c.assertEquals(repeatedCopy.getLong("VillageWarningInvestigationUntil"), sourceWarningUntil,
					"repeated leader warning copies must not roll the deadline forward");
				c.assertEquals(repeatedCopy.getLong("VillageWarningInvestigationCopiedExpiryCap"), sourceWarningUntil,
						"repeated leader warning copies must retain the original absolute cap");
				c.assertEquals(repeatedCopy.getUuid("VillageWarningInvestigationGeneration"), sourceWarningGeneration,
						"repeated copies of one warning generation must retain the same durable token");

			// Seed persisted watchdog grace past each natural deadline. The copied cap must
			// still win first after reload, so terrain-watchdog continuation cannot amplify TTL.
			seedWatchdogGrace(repeatedCopy.getCompound("HuntingTerrainObjectiveWatchdog"), sourceHuntUntil + 80L);
			seedWatchdogGrace(repeatedCopy.getCompound("VillageWarningTerrainObjectiveWatchdog"), sourceWarningUntil + 80L);
			NamedCrewCrossedEntity reloaded = ModEntities.NAMED_CREW_CROSSED.create(c.getWorld());
			c.assertTrue(reloaded != null, "reload fixture must create a Named Crew Crossed");
			reloaded.readCustomDataFromNbt(repeatedCopy);
			restored[0] = reloaded;
			NbtCompound roundTrip = new NbtCompound();
			reloaded.writeCustomDataToNbt(roundTrip);
			c.assertEquals(roundTrip.getLong("HuntingPartyInvestigationCopiedExpiryCap"), sourceHuntUntil,
					"hunt source-expiry cap must survive NBT reload");
				c.assertEquals(roundTrip.getLong("VillageWarningInvestigationCopiedExpiryCap"), sourceWarningUntil,
						"warning source-expiry cap must survive NBT reload");
				c.assertEquals(roundTrip.getUuid("VillageWarningInvestigationGeneration"), sourceWarningGeneration,
						"copied warning generation token must survive NBT reload");

				NbtCompound legacyWarning = leaderState.copy();
				legacyWarning.remove("VillageWarningInvestigationGeneration");
				NamedCrewCrossedEntity legacyReload = ModEntities.NAMED_CREW_CROSSED.create(c.getWorld());
				c.assertTrue(legacyReload != null, "legacy warning reload fixture must create a Named Crew Crossed");
				legacyReload.readCustomDataFromNbt(legacyWarning);
				NbtCompound legacyRoundTrip = new NbtCompound();
				legacyReload.writeCustomDataToNbt(legacyRoundTrip);
				c.assertTrue(legacyRoundTrip.containsUuid("VillageWarningInvestigationGeneration"),
						"legacy active warning NBT without a generation must mint a fresh durable token on load");
				c.assertTrue(!sourceWarningGeneration.equals(legacyRoundTrip.getUuid("VillageWarningInvestigationGeneration")),
						"legacy partial warning state must not accidentally match an old copied generation");
				legacyReload.discard();
			});

			c.runAtTick(35L, () -> {
				c.assertTrue(restored[0] != null, "reload fixture must exist before expiry assertions");
				c.assertTrue(!restored[0].hasActiveHuntingPartyInvestigation(),
						"persisted watchdog grace cannot keep copied hunt evidence alive past its source");
				c.assertTrue(!restored[0].hasActiveVillageWarningInvestigation(),
						"persisted watchdog grace cannot keep copied warning evidence alive past its source");
				leader.discard(); follower.discard(); restored[0].discard(); c.complete();
			});
		}

				@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_oak_funnel_visible_then_sealed", tickLimit = 450, required = true)
			public void naturallyAcquiredSurvivalPlayerStartsExactBreakAfterOakFunnelIsSealed(TestContext c) {
				// One supported interior cell; initially the east entrance is genuinely two-high open.
				// Seal it only AFTER normal target-selector acquisition, never via setTarget or a forced plan.
				for (int x = 0; x < 32; x++) {
					for (int z = 0; z < 16; z++) {
						c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
					}
				}
				BlockPos source = new BlockPos(5, 2, 7);
				BlockPos entrance = new BlockPos(6, 2, 7);
				for (int y = 2; y <= 3; y++) {
					for (BlockPos wall : new BlockPos[] {
							new BlockPos(4, y, 7), new BlockPos(5, y, 6), new BlockPos(5, y, 8) }) {
						c.setBlockState(wall, Blocks.OAK_LOG);
					}
				}
				for (int x : new int[] {0, 15, 31}) {
					for (int z : new int[] {0, 15}) {
						ChunkPos chunk = new ChunkPos(c.getAbsolutePos(new BlockPos(x, 2, z)));
						c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
					}
				}
				PlayerFixture fixture = player(c, new BlockPos(10, 2, 7));
				ServerPlayerEntity player = fixture.player();
				player.setInvulnerable(true);
				NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
				named.setPersistent();
				named.setOnGround(true);
				GameTestEntityAccess.restoreDefaultGoals(named);
				CrossedTraversalGoal traversal = named.getTraversalGoal();
				BlockPos absoluteSource = c.getAbsolutePos(source);
					BlockPos absoluteEntrance = c.getAbsolutePos(entrance);
					int[] stage = {0};
					long[] firstAcquiredWithoutSightAt = {-1L};
					int[] observedFailed = {0};
				long[] previousProbeCount = {traversal.getFreshProbeCount()};
					int[] starts = {-1};
					int[] windup = {-1};
					int[] sustained = {0};
					CrossedTerrainPlanner.TerrainAction[] originalAction = {null};
					long[] mustRemoveBy = {-1L};
					c.runAtEveryTick(() -> guarded(c, named, () -> {
						if (stage[0] == 0) {
							if (named.getTarget() != player) { return; }
							BlockPos playerPos = player.getBlockPos();
							boolean destinationChunkReady = c.getWorld().getChunkManager().getWorldChunk(
									playerPos.getX() >> 4, playerPos.getZ() >> 4) != null;
							// Vanilla MobNavigation refuses every findPathTo request when the actor
							// is neither grounded, in fluid, nor mounted. TestContext spawns the
							// mob before its first physical tick, so the spawn-time onGround hint
							// is not proof that the first observed tick is navigation-ready.
							// MobNavigation also rejects a missing destination WorldChunk, which
							// ServerWorld.isChunkLoaded (entity manager only) does not establish.
							// Wait for actual grounding and a full destination chunk; never accept
							// a null control route or seal before the full vanilla route proof.
							if (!named.isOnGround() || !destinationChunkReady) {
								c.assertTrue(c.getTick() <= 5L
										&& c.getBlockState(source.down()).isOf(Blocks.BEDROCK)
										&& named.getBlockPos().equals(absoluteSource),
										"open-funnel actor and target chunk must become navigation-ready before vanilla control: "
											+ controlReadinessDiagnostic(c, named, source, entrance, destinationChunkReady));
								return;
							}
								boolean survival = player.interactionManager.getGameMode() == GameMode.SURVIVAL;
								boolean live = named.isValidLiveTarget(player);
								boolean visible = named.canSee(player);
								boolean atSource = named.getBlockPos().equals(absoluteSource);
								boolean noActiveBreach = !traversal.isBreachActive();
								boolean noBreachStarts = traversal.getBreachStarts() == 0;
								// At tick 1 a naturally selected target can precede a settled LOS
								// observation. Only defer that one isolated condition for five ticks;
								// never seal without positive real LOS and the full open-route proof.
								if (!visible && survival && live && atSource && noActiveBreach && noBreachStarts
										&& c.getTick() <= 5L
										&& c.getBlockState(source.down()).isOf(Blocks.BEDROCK)
										&& c.getBlockState(entrance).isAir() && c.getBlockState(entrance.up()).isAir()) {
									if (firstAcquiredWithoutSightAt[0] < 0) { firstAcquiredWithoutSightAt[0] = c.getTick(); }
									return;
								}
								boolean acquiredVisibleAtSource = survival && live && visible && atSource
										&& noActiveBreach && noBreachStarts;
								c.assertTrue(acquiredVisibleAtSource,
									"fixture must acquire the SAME visible survival player naturally before leaving the open funnel: "
										+ (acquiredVisibleAtSource ? "verified" : controlAcquisitionDiagnostic(c, named, player,
												source, entrance, destinationChunkReady, survival, live, visible, atSource,
												noActiveBreach, noBreachStarts, firstAcquiredWithoutSightAt[0])));
						var open = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
						boolean reached = open != null && open.reachesTarget();
						boolean terrainSafe = open != null && CrossedNavigationHelper.isEntireTerrainSafePath(
									named, open, PressureSettings.getTerrainMaxSafeDrop());
						boolean endpointUsable = CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(
									named, open, player);
							if (!reached || !terrainSafe || !endpointUsable) {
								c.throwGameTestException("control must have a genuine safe, complete vanilla route before sealing: "
										+ controlRouteDiagnostic(c, named, player, source, entrance, open,
												reached, terrainSafe, endpointUsable, destinationChunkReady));
						}
						c.setBlockState(entrance, Blocks.OAK_LOG);
						c.setBlockState(entrance.up(), Blocks.OAK_LOG);
						c.setBlockState(source.up(2), Blocks.OAK_LOG);
						c.assertTrue(c.getBlockState(source.down()).isOf(Blocks.BEDROCK)
								&& c.getBlockState(source).isAir() && c.getBlockState(source.up()).isAir(),
								"single-cell cage must have supported feet and head below its non-climbable roof");
						for (BlockPos side : new BlockPos[] {
								new BlockPos(4, 2, 7), new BlockPos(5, 2, 6), new BlockPos(5, 2, 8) }) {
							c.assertTrue(c.getBlockState(side).isOf(Blocks.OAK_LOG)
									&& c.getBlockState(side.up()).isOf(Blocks.OAK_LOG),
									"the oak shell must deny lateral escape at both body heights: " + side);
						}
						c.assertTrue(!named.canSee(player) && named.getTarget() == player
								&& c.getBlockState(source.up(2)).isOf(Blocks.OAK_LOG)
								&& c.getBlockState(entrance).isOf(Blocks.OAK_LOG)
								&& c.getBlockState(entrance.up()).isOf(Blocks.OAK_LOG),
								"same target must remain valid behind a newly sealed two-high oak entrance and takeoff roof");
						c.assertTrue(CrossedWorldModificationPolicy.canBreak(c.getWorld(), absoluteEntrance, named)
								&& CrossedWorldModificationPolicy.canBreak(c.getWorld(), absoluteEntrance.up(), named)
								&& CrossedBlockBreakHelper.getBreakTier(c.getWorld(), absoluteEntrance,
										named.getMaxBreakTier(), named) != CrossedBlockBreakHelper.BreakTier.NONE
								&& CrossedBlockBreakHelper.getBreakTier(c.getWorld(), absoluteEntrance.up(),
										named.getMaxBreakTier(), named) != CrossedBlockBreakHelper.BreakTier.NONE,
								"both oak entrance blocks must be independently legal for this Named Crew to break");
						var sealed = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
						boolean safeComplete = sealed != null && sealed.reachesTarget()
								&& CrossedNavigationHelper.isEntireTerrainSafePath(named, sealed, PressureSettings.getTerrainMaxSafeDrop())
								&& CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(named, sealed, player);
						c.assertTrue(!safeComplete, "sealed oak funnel MUST deny a fresh safe complete route; path="
								+ (sealed == null ? "null" : "reached=" + sealed.reachesTarget()
										+ " end=" + (sealed.getEnd() == null ? "null" : sealed.getEnd().getBlockPos())));
						previousProbeCount[0] = traversal.getFreshProbeCount();
						stage[0] = 1;
						return;
					}
					c.assertTrue(named.getTarget() == player && named.isValidLiveTarget(player),
							"FIRST WRONG TRANSITION: natural pursuit lost same valid player after sealing; tick="
									+ c.getTick() + " state=" + named.getTerrainDebugSummary());
					if (stage[0] == 1) {
						if (traversal.getFreshProbeCount() > previousProbeCount[0] && !traversal.isBreachActive()) {
							String summary = traversal.getDebugSummary();
							c.assertTrue(!summary.contains("probe=USABLE"),
									"FIRST WRONG TRANSITION: sealed cage admitted an unexpectedly usable vanilla route: " + summary);
							if (summary.contains("probe=FAILED")) { observedFailed[0]++; }
						}
						previousProbeCount[0] = traversal.getFreshProbeCount();
						CrossedTerrainPlanner.TerrainAction action = claimedActiveBreak(traversal, named);
						if (action == null) { return; }
						// The second FAILED probe can start the service in the same scheduler tick,
						// before the observation loop sees it outside the active-service summary.
						c.assertTrue(traversal.getFreshProbeCount() >= 2L && traversal.isEscalationConfirmed()
									&& action.sourcePos().equals(absoluteSource)
									&& (action.blockPos().equals(absoluteEntrance)
											|| action.blockPos().equals(absoluteEntrance.up()))
									&& traversal.getBreachStarts() == 1 && traversal.getActiveBreakWindupTicks() > 0,
									"FIRST WRONG TRANSITION: natural planner must claim the exact oak entrance after FAILED probes: "
										+ named.getTerrainDebugSummary() + " admittedFailed=" + observedFailed[0]
										+ " action=" + action);
						var tier = CrossedBlockBreakHelper.getBreakTier(c.getWorld(), action.blockPos(),
								named.getMaxBreakTier(), named);
						c.assertTrue(c.getWorld().getBlockState(action.blockPos()).isOf(Blocks.OAK_LOG)
									&& tier != CrossedBlockBreakHelper.BreakTier.NONE,
									"first claimed action must address an intact, permitted oak log: " + action);
						originalAction[0] = action;
						starts[0] = traversal.getBreachStarts();
						windup[0] = traversal.getActiveBreakWindupTicks();
						// Executor's actual deadline is effective BREAK ticks plus warmup. Use
						// nonurgent warmup as a conservative bound, even if this break is urgent.
						mustRemoveBy[0] = c.getTick() + Math.max(1, named.getEffectiveBlockBreakTicks(tier))
								+ Math.max(0, named.getEffectiveBlockBreakWarmupTicks(false)) + 35L;
						stage[0] = 2;
						return;
						}
						boolean originalRemoved = c.getWorld().getBlockState(originalAction[0].blockPos()).isAir();
						// After sealing, this test NEVER edits a block. Only the first claimed
						// oak action may disappear; the other eight shell/roof logs must survive.
						for (BlockPos oak : new BlockPos[] {
								entrance, entrance.up(), source.up(2),
								new BlockPos(4, 2, 7), new BlockPos(4, 3, 7),
								new BlockPos(5, 2, 6), new BlockPos(5, 3, 6),
								new BlockPos(5, 2, 8), new BlockPos(5, 3, 8) }) {
							boolean claimedCell = c.getAbsolutePos(oak).equals(originalAction[0].blockPos());
							c.assertTrue(claimedCell && originalRemoved
									? c.getBlockState(oak).isAir() : c.getBlockState(oak).isOf(Blocks.OAK_LOG),
									"only the original claimed oak log may be removed, at " + oak
											+ "; original=" + originalAction[0] + " removed=" + originalRemoved);
						}
						if (originalRemoved) {
							// The service may have retired its claim or scheduled the next aperture
							// cell already; neither invalidates the completed FIRST oak removal.
							c.assertTrue(sustained[0] >= 3,
									"oak must disappear only after sustained original windup: "
											+ named.getTerrainDebugSummary());
							fixture.close(c); named.discard(); c.complete();
							return;
						}
						CrossedTerrainPlanner.TerrainAction action = claimedActiveBreak(traversal, named);
						c.assertTrue(originalAction[0].equals(action)
								&& traversal.getBreachStarts() == starts[0]
								&& traversal.getActiveBreakWindupTicks() >= windup[0],
								"FIRST WRONG TRANSITION: exact oak claim/windup reset after natural acquisition: "
									+ named.getTerrainDebugSummary() + " original=" + originalAction[0]);
						windup[0] = traversal.getActiveBreakWindupTicks();
						sustained[0]++;
						c.assertTrue(c.getTick() <= mustRemoveBy[0],
								"FIRST WRONG TRANSITION: original oak never completed within effective BREAK+warmup+35 ticks; "
										+ "tick=" + c.getTick() + " deadline=" + mustRemoveBy[0]
										+ " windup=" + windup[0] + " terrain=" + named.getTerrainDebugSummary());
				}, fixture));
				c.runAtTick(130L, () -> guarded(c, named, () -> {
					c.assertTrue(stage[0] == 2 && sustained[0] >= 3,
							"FIRST WRONG TRANSITION: naturally acquired oak funnel never achieved sustained exact break; "
								+ "stage=" + stage[0] + " admittedFailed=" + observedFailed[0]
								+ " target=" + named.getTarget() + " pos=" + named.getBlockPos()
								+ " terrain=" + named.getTerrainDebugSummary());
				}, fixture));
			}

			@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_moving_player_breach_start", tickLimit = 150)
		public void naturallyScheduledCrossedStartsBreakingWhilePlayerNeverStopsMoving(TestContext c) {
			confinedPlayerBreachArena(c);
			PlayerFixture fixture = player(c, new BlockPos(12, 2, 7));
			ServerPlayerEntity player = fixture.player();
			player.setInvulnerable(true);
			NamedCrewCrossedEntity[] crossed = {null};
			BlockPos[] previousPlayerPos = {player.getBlockPos().toImmutable()};
			CrossedTerrainPlanner.TerrainAction[] entrance = {null};
			int[] movingTicks = {0};
			int[] breachStarts = {-1};
			int[] windup = {-1};
			int[] continuedWindupTicks = {0};
			int[] firstTargetLossTick = {-1};
			int[] lastObservedBreachStarts = {0};
			int[] unresolvedPrewindupStart = {0};
			int[] intentionalPrewindupDeclines = {0};
			String[] originalEntranceIdentity = {null};
			String[] firstBreachStart = {"none"};
			String[] firstAbortedStart = {"none"};
			ArrayDeque<String> recentBreachStates = new ArrayDeque<>();

			c.runAtEveryTick(() -> {
				// Start moving BEFORE spawning the Crossed. Change the player's actual
				// server position on every tick, including the eventual breach-start tick.
				move(c, player, new BlockPos(12, 2, movingTicks[0] % 2 == 0 ? 8 : 7));
				c.assertTrue(!player.getBlockPos().equals(previousPlayerPos[0]),
						"survival player must change position every tick without a stationary admission window");
				previousPlayerPos[0] = player.getBlockPos().toImmutable();
				movingTicks[0]++;
				if (crossed[0] == null) {
					if (movingTicks[0] < 3) { return; }
					crossed[0] = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 7));
					crossed[0].setPersistent();
					crossed[0].setOnGround(true);
					crossed[0].addCommandTag("crossed_nomad.terrain_debug");
					// TestContext.spawnMob clears the goal selector; restore production
					// scheduling, then let normal entity ticks start the exact service.
					GameTestEntityAccess.restoreDefaultGoals(crossed[0]);
					crossed[0].setHuntingPartyInvestigationTarget(player.getBlockPos(), 1200L);
					crossed[0].setTarget(player);
					c.assertTrue(player.interactionManager.getGameMode() == GameMode.SURVIVAL
							&& crossed[0].getTarget() == player && !crossed[0].canSee(player),
							"moving survival player must already be the real, occluded live target at spawn");
					return;
				}
				NamedCrewCrossedEntity named = crossed[0];
				guarded(c, named, () -> {
					CrossedTraversalGoal traversal = named.getTraversalGoal();
					Object executor = field(field(traversal, "breach"), "executor");
					String state = movingBreachState(named, player, movingTicks[0]);
					recentBreachStates.addLast(state);
					if (recentBreachStates.size() > 24) { recentBreachStates.removeFirst(); }
					if (traversal.getBreachStarts() != lastObservedBreachStarts[0]) {
						c.assertEquals(traversal.getBreachStarts(), lastObservedBreachStarts[0] + 1,
								"each breach service start must be observed individually: " + state);
						c.assertEquals(unresolvedPrewindupStart[0], 0,
								"previous prewindup start must be classified before another can begin: " + state);
						unresolvedPrewindupStart[0] = traversal.getBreachStarts();
						if (firstBreachStart[0].equals("none")) { firstBreachStart[0] = state; }
						CrossedNomad.LOGGER.info("[MovingBreachTransition] {}", state);
						lastObservedBreachStarts[0] = traversal.getBreachStarts();
					}
					// A service start is counted before the executor's first tick. An inactive
					// zero-windup attempt is legal ONLY when the executor explicitly reports
					// its nonurgent probabilistic refusal on that very server tick.
					if (entrance[0] == null && unresolvedPrewindupStart[0] != 0
							&& traversal.getActiveBreakWindupTicks() == 0 && !traversal.isBreachActive()) {
						String refusal = (String) field(executor, "lastDecision");
						String prefix = "nonurgent-break-attempt-declined action=";
						long now = named.getWorld().getTime();
						c.assertTrue(refusal.startsWith(prefix)
								&& "exact-service-finished-or-invalidated".equals(field(traversal, "lastTerrainCancellation"))
								&& (long) field(traversal, "lastTerrainCancellationAt") == now
								&& (long) field(executor, "lastActionStateResetAt") == now
								&& (long) field(executor, "nextPlanAt") >= now + PressureSettings.getTerrainReplanCooldownTicks()
								&& (int) field(executor, "initializedActionIndex") == -1
								&& (int) field(executor, "claimedActionIndex") == -1
								&& (int) field(executor, "actionTicks") == 0
								&& !traversal.hasPendingBreach() && named.getTarget() == player
								&& c.getBlockState(new BlockPos(8, 2, 7)).isOf(Blocks.SPRUCE_PLANKS)
								&& c.getBlockState(new BlockPos(8, 3, 7)).isOf(Blocks.SPRUCE_PLANKS),
								"a prewindup restart requires a fresh, exact RNG refusal with released claim and intact entrance: " + state);
						String rejectedAction = refusal.substring(prefix.length());
						c.assertTrue(rejectedAction.startsWith("TerrainAction[type=BREAK,")
								&& (rejectedAction.contains("blockPos=" + c.getAbsolutePos(new BlockPos(8, 2, 7)))
										|| rejectedAction.contains("blockPos=" + c.getAbsolutePos(new BlockPos(8, 3, 7)))),
								"RNG refusal must concern the sole legal spruce entrance: " + refusal);
						if (originalEntranceIdentity[0] == null) { originalEntranceIdentity[0] = rejectedAction; }
						c.assertEquals(rejectedAction, originalEntranceIdentity[0],
								"every prewindup refusal must keep the same exact obstruction and work source");
						intentionalPrewindupDeclines[0]++;
						unresolvedPrewindupStart[0] = 0;
						// The executor retains its last diagnostic across beginTask(). Reset only
						// this diagnostic field so a later unrelated abort cannot reuse it.
						setField(executor, "lastDecision", "moving-test-awaiting-next-break-decision");
					}
					if (traversal.getBreachStarts() > 0 && !traversal.isBreachActive()
							&& firstAbortedStart[0].equals("none")) {
						firstAbortedStart[0] = state;
						CrossedNomad.LOGGER.info("[MovingBreachFirstInactive] {}", state);
					}
					c.assertTrue(player.interactionManager.getGameMode() == GameMode.SURVIVAL
							&& named.isValidLiveTarget(player),
							"continuously moving survival player must remain a valid live target");
					c.assertTrue(!named.canSee(player),
							"the two-high sealed wall must deny actual line of sight throughout player movement");
					c.assertTrue(!named.getVisibilityCache().canSee(player),
							"visibility cache cannot manufacture sight through the entrance");
					c.assertTrue(!named.canShootRangedTarget(player),
							"ranged permission cannot manufacture visibility for an occluded player");
					if (named.getTarget() != player && firstTargetLossTick[0] < 0) {
						// Vanilla target-selector lifecycle may drop an initially injected hidden
						// target before admission; record the first loss for failure diagnostics.
						// A successful break still has to reacquire this exact player naturally.
						firstTargetLossTick[0] = movingTicks[0];
					}
					if (entrance[0] == null) {
						CrossedTerrainPlanner.TerrainAction active = claimedActiveBreak(traversal, named);
						if (active == null) {
							c.assertTrue(traversal.getActiveBreakWindupTicks() == 0,
									"first positive windup must already own its exact action and claim: " + state);
							return;
						}
						c.assertTrue(named.getTarget() == player,
								"real active BREAK must retain the exact moving survival player, not stale evidence or a replacement");
						c.assertTrue(active.blockPos().equals(c.getAbsolutePos(new BlockPos(8, 2, 7)))
								|| active.blockPos().equals(c.getAbsolutePos(new BlockPos(8, 3, 7))),
								"first live break must claim the sole legal, two-high spruce entrance");
						c.assertTrue(movingTicks[0] >= 4 && GameTestEntityAccess.runningMoveGoals(named).contains(traversal)
								&& traversal.getObjective() != null
								&& traversal.getObjective().kind() == TraversalObjective.Kind.PURSUIT
								&& traversal.getObjective().target() == player
								&& traversal.isCertifiedConfinedBreachFor(player),
								"natural scheduler must begin a certified player-pursuit BREAK during uninterrupted movement");
						c.assertEquals(unresolvedPrewindupStart[0], traversal.getBreachStarts(),
								"first positive windup must belong to the currently classified service start");
						c.assertEquals(traversal.getBreachStarts(), intentionalPrewindupDeclines[0] + 1,
								"only explicitly classified RNG refusals may precede the first positive windup"
									+ " firstStart=" + firstBreachStart[0] + " firstInactive=" + firstAbortedStart[0]
									+ " recent=" + recentBreachStates);
						if (originalEntranceIdentity[0] == null) { originalEntranceIdentity[0] = active.toString(); }
						c.assertEquals(active.toString(), originalEntranceIdentity[0],
								"actual first mining must use the identical entrance, source and tier as prewindup attempts");
						unresolvedPrewindupStart[0] = 0;
						entrance[0] = active;
						breachStarts[0] = traversal.getBreachStarts();
						windup[0] = traversal.getActiveBreakWindupTicks();
						return;
					}
					CrossedTerrainPlanner.TerrainAction active = claimedActiveBreak(traversal, named);
					c.assertTrue(entrance[0].equals(active) && traversal.getBreachStarts() == breachStarts[0]
						&& traversal.getActiveBreakWindupTicks() >= windup[0]
						&& traversal.getObjective() != null && traversal.getObjective().target() == player,
						"moving player must preserve the same exact entrance, claim and advancing windup after break starts"
							+ " firstStart=" + firstBreachStart[0] + " firstInactive=" + firstAbortedStart[0]
							+ " recent=" + recentBreachStates);
					windup[0] = traversal.getActiveBreakWindupTicks();
					if (++continuedWindupTicks[0] == 3) {
						fixture.close(c); named.discard(); c.complete();
					}
				}, fixture);
			});
			c.runAtTick(120L, () -> {
				NamedCrewCrossedEntity named = crossed[0];
				c.assertTrue(named != null, "fixture must have spawned the Crossed after continuous movement began");
					guarded(c, named, () -> c.assertTrue(continuedWindupTicks[0] >= 3,
							"naturally scheduled Crossed failed to start and sustain a claimed BREAK while the player moved every tick: "
									+ named.getTraversalGoal().getDebugSummary() + " movingTicks=" + movingTicks[0]
									+ " firstTargetLossTick=" + firstTargetLossTick[0]
									+ " currentTarget=" + named.getTarget()
									+ " firstStart=" + firstBreachStart[0] + " firstInactive=" + firstAbortedStart[0]
									+ " recent=" + recentBreachStates), fixture);
			});
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_nonurgent_break_refusal", tickLimit = 250)
		public void nonurgentBreakRandomRefusalNeverStartsWindupOrDamagesEntrance(TestContext c) {
			confinedPlayerBreachArena(c);
			PlayerFixture fixture = player(c, new BlockPos(14, 2, 7));
			ServerPlayerEntity player = fixture.player();
			NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(7, 2, 7));
			named.setPersistent();
			named.setAiDisabled(true);
			named.setOnGround(true);
			BlockPos entrance = c.getAbsolutePos(new BlockPos(8, 3, 7));
			BlockPos source = c.getAbsolutePos(new BlockPos(7, 2, 7));
			BlockPos stand = c.getAbsolutePos(new BlockPos(8, 2, 7));
			CrossedBlockBreakHelper.BreakTier tier = CrossedBlockBreakHelper.getBreakTier(
					named.getWorld(), entrance, named.getMaxBreakTier(), named);
			CrossedTerrainPlanner.TerrainAction action = new CrossedTerrainPlanner.TerrainAction(
					CrossedTerrainPlanner.ActionType.BREAK, entrance, source, stand, tier);
			TraversalObjective objective = new TraversalObjective(
					TraversalObjective.Kind.PURSUIT, player.getUuid(), named.getWorld().getRegistryKey(),
					player.getBlockPos(), player, 1.0D, 2.0D, true);
			CrossedBreachService breach = new CrossedBreachService(named);
			Object executor = field(breach, "executor");
			guarded(c, named, () -> {
				float chance = named.getEffectiveBlockBreakAttemptChance();
				c.assertTrue(named.getCrewRole() == CrewRole.NORMAL && chance == 0.92F
						&& named.squaredDistanceTo(player) > 25.0D
						&& !named.getVisibilityCache().canSee(player)
						&& tier != CrossedBlockBreakHelper.BreakTier.NONE,
						"real NORMAL Named must have a legal nonurgent 0.92 entrance break");
				long rejectionSeed = firstBreakAttemptSeed(chance, false);
				c.assertTrue(Random.create(rejectionSeed).nextFloat() > chance,
						"seed must force the real executor's first probability check to reject");
				c.assertTrue(breach.start(objective, action, () -> true),
						"real executor must reserve the exact source before its random decision");
				long now = named.getWorld().getTime();
				named.getRandom().setSeed(rejectionSeed);
				breach.tick();
				c.assertTrue(!breach.isActive() && breach.activeBreakWindupTicks() == 0
						&& (int) field(executor, "initializedActionIndex") == -1
						&& (int) field(executor, "actionTicks") == 0
						&& (int) field(executor, "claimedActionIndex") == -1
						&& (long) field(executor, "lastActionStateResetAt") == now
						&& breach.nextAttemptAt() >= now + PressureSettings.getTerrainReplanCooldownTicks()
						&& ("nonurgent-break-attempt-declined action=" + action).equals(field(executor, "lastDecision"))
						&& !CrossedTerrainCoordinator.ownsClaim(named, entrance, source)
						&& c.getBlockState(new BlockPos(8, 2, 7)).isOf(Blocks.SPRUCE_PLANKS)
						&& c.getBlockState(new BlockPos(8, 3, 7)).isOf(Blocks.SPRUCE_PLANKS),
						"deliberate RNG refusal must retain zero windup/damage, release its claim and defer retry");
			}, fixture);
			long retryDelay = PressureSettings.getTerrainReplanCooldownTicks() + 1L;
			c.runAtTick(retryDelay, () -> guarded(c, named, () -> {
				c.assertTrue(named.getWorld().getTime() >= breach.nextAttemptAt(),
						"accepted attempt must wait for the original rejection's cooldown");
				long acceptanceSeed = firstBreakAttemptSeed(named.getEffectiveBlockBreakAttemptChance(), true);
				c.assertTrue(Random.create(acceptanceSeed).nextFloat() <= named.getEffectiveBlockBreakAttemptChance(),
						"retry seed must force the executor's first probability check to accept");
				c.assertTrue(breach.start(objective, action, () -> true),
						"the refused exact obstruction must become reservable again after cooldown");
				named.getRandom().setSeed(acceptanceSeed);
			breach.tick();
			c.assertTrue(breach.isActive() && breach.activeBreakWindupTicks() == 1
					&& CrossedTerrainCoordinator.ownsClaim(named, entrance, source)
					&& c.getBlockState(new BlockPos(8, 2, 7)).isOf(Blocks.SPRUCE_PLANKS)
					&& c.getBlockState(new BlockPos(8, 3, 7)).isOf(Blocks.SPRUCE_PLANKS),
					"a seeded accepted retry must start the same exact entrance with positive windup and no instant damage");
			breach.cancel();
			fixture.close(c);
			named.discard();
			c.complete();
			}, fixture));
		}

		private static long firstBreakAttemptSeed(float chance, boolean accept) {
			for (long seed = 1L; seed <= 4096L; seed++) {
				if ((Random.create(seed).nextFloat() <= chance) == accept) { return seed; }
			}
			throw new AssertionError("could not find a deterministic nonurgent break roll within 4096 seeds");
		}

		private static String movingBreachState(NamedCrewCrossedEntity named, ServerPlayerEntity player, int tick) {
			CrossedTraversalGoal traversal = named.getTraversalGoal();
			CrossedBreachService breach = (CrossedBreachService) field(traversal, "breach");
			Object executor = field(breach, "executor");
			CrossedTerrainPlanner.TerrainAction action =
					(CrossedTerrainPlanner.TerrainAction) field(traversal, "pendingAction");
			return "tick=" + tick + " worldTime=" + named.getWorld().getTime()
					+ " uuid=" + named.getUuid() + " role=" + named.getCrewRole()
					+ " cohesion=" + named.getCohesionState()
					+ " attemptChance=" + named.getEffectiveBlockBreakAttemptChance()
					+ " distSq=" + named.squaredDistanceTo(player)
					+ " actor=" + named.getPos() + " player=" + player.getPos()
					+ " targetHeld=" + (named.getTarget() == player)
					+ " starts=" + traversal.getBreachStarts()
					+ " pending=" + action
					+ " claim=" + (action != null && CrossedTerrainCoordinator.ownsClaim(named,
							action.blockPos(), action.sourcePos()))
					+ " active=" + traversal.isBreachActive()
					+ " windup=" + traversal.getActiveBreakWindupTicks()
					+ " cancel=" + field(traversal, "lastTerrainCancellation")
					+ " cancelAt=" + field(traversal, "lastTerrainCancellationAt")
					+ " executorRetryAt=" + field(executor, "nextPlanAt")
					+ " resetAt=" + field(executor, "lastActionStateResetAt")
					+ " actionGeneration=" + field(executor, "actionStateGeneration")
					+ " initialized=" + field(executor, "initializedActionIndex")
					+ " checked=" + field(executor, "breakAttemptChecked")
					+ " actionTicks=" + field(executor, "actionTicks")
					+ " invalidation=" + field(executor, "lastInvalidation")
					+ " service=" + breach.debug()
					+ " traversal=" + traversal.getDebugSummary();
		}

		@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_assigned_confined_breach", tickLimit = 280)
	public void assignedSurvivalPlayerRemainsValidDuringNaturalConfinedBreachWithoutInventedSight(TestContext c) {
		confinedPlayerBreachArena(c);
		NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 7));
		named.setPersistent();
		named.setOnGround(true);
		// TestContext.spawnMob clears the goal selector. Restore actual production
		// target and movement scheduling, and let the entity tick drive both.
		GameTestEntityAccess.restoreDefaultGoals(named);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		PlayerFixture fixture = player(c, new BlockPos(12, 2, 7));
		ServerPlayerEntity player = fixture.player();
		player.setInvulnerable(true);
		BlockPos originalFeet = new BlockPos(8, 2, 7);
		BlockPos originalHead = originalFeet.up();
		BlockPos farSide = new BlockPos(30, 2, 7);
		// An assigned player cannot initially be acquired through a sealed wall:
		// start a legitimate live-player breach first, then assign that SAME player
		// during its active windup to exercise the assigned observation boundary.
		named.setHuntingPartyInvestigationTarget(player.getBlockPos(), 1200L);
		named.setTarget(player);
		c.assertTrue(player.interactionManager.getGameMode() == GameMode.SURVIVAL
				&& named.getTarget() == player && !named.canSee(player),
				"real survival player must begin as a valid, occluded pursuit target");
		int[] stage = {0};
		int[] starts = {-1};
		int[] windup = {-1};
		int[] retainedTicks = {0};
		CrossedTerrainPlanner.TerrainAction[] originalAction = {null};
		c.runAtEveryTick(() -> guarded(c, named, () -> {
			if (stage[0] == 0) {
				CrossedTerrainPlanner.TerrainAction action = claimedActiveBreak(traversal, named);
				if (action == null) { return; }
				c.assertTrue(action.blockPos().equals(c.getAbsolutePos(originalFeet))
						|| action.blockPos().equals(c.getAbsolutePos(originalHead)),
						"natural Named Crew scheduler must claim the only breakable entrance");
				c.assertTrue(GameTestEntityAccess.runningMoveGoals(named).contains(traversal)
						&& traversal.getObjective() != null && traversal.getObjective().target() == player
						&& traversal.isCertifiedConfinedBreachFor(player),
						"real scheduler must establish a certified pursuit break before assignment");
				originalAction[0] = action;
				starts[0] = traversal.getBreachStarts();
				windup[0] = traversal.getActiveBreakWindupTicks();
				named.assignHuntingPartyPlayerTarget(player);
				c.assertTrue(player.getUuid().equals(field(named, "huntingPartyPlayerTargetUuid"))
						&& named.getTarget() == player && traversal.isCertifiedConfinedBreachFor(player)
						&& !named.requiresFreshAssignedPlayerObservation(player),
						"assigning the same hidden player during a certified break must preserve live identity without claiming LOS");
				stage[0] = 1;
				return;
			}
			if (stage[0] == 1) {
				assertRetainedAssignedBreach(c, named, player, originalAction[0], starts[0], windup[0]);
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (++retainedTicks[0] < 2) { return; }
				move(c, player, farSide);
				c.assertTrue(named.squaredDistanceTo(player) > 25.0D,
						"the assigned player must move outside the five-block observation gate");
				stage[0] = 2;
				retainedTicks[0] = 0;
				return;
			}
			if (stage[0] == 2) {
				assertRetainedAssignedBreach(c, named, player, originalAction[0], starts[0], windup[0]);
				windup[0] = traversal.getActiveBreakWindupTicks();
				if (++retainedTicks[0] < 3) { return; }
				player.changeGameMode(GameMode.SPECTATOR);
				c.assertTrue(!named.isValidLiveTarget(player) && named.getTarget() == null
						&& !traversal.isCertifiedConfinedBreachFor(player),
						"spectator transition must immediately invalidate the former assigned pursuit");
				stage[0] = 3;
				return;
			}
			if (stage[0] == 3) {
				c.assertTrue(!traversal.hasPendingBreach() && !traversal.isBreachActive()
						&& !CrossedTerrainCoordinator.ownsClaim(named,
								originalAction[0].blockPos(), originalAction[0].sourcePos()),
						"normal scheduler must release the exact claim after spectator target loss");
				c.assertEquals(traversal.getBreachStarts(), starts[0],
						"invalid target cannot restart the previous breach");
				c.assertTrue(c.getBlockState(originalFeet).isOf(Blocks.SPRUCE_PLANKS)
						&& c.getBlockState(originalHead).isOf(Blocks.SPRUCE_PLANKS),
						"target loss must not leave an unauthorized hole in the original entrance");
				fixture.close(c); named.discard(); c.complete();
			}
		}, fixture));
	}

	private static void assertRetainedAssignedBreach(TestContext c, NamedCrewCrossedEntity named,
			ServerPlayerEntity player, CrossedTerrainPlanner.TerrainAction originalAction, int starts, int priorWindup) {
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		c.assertTrue(player.interactionManager.getGameMode() == GameMode.SURVIVAL
				&& named.isValidLiveTarget(player) && named.getTarget() == player
				&& traversal.getObjective() != null && traversal.getObjective().kind() == TraversalObjective.Kind.PURSUIT
				&& traversal.getObjective().target() == player && traversal.isCertifiedConfinedBreachFor(player),
				"assigned survival player must remain the identical valid live pursuit while confined");
		CrossedTerrainPlanner.TerrainAction action = claimedActiveBreak(traversal, named);
		c.assertTrue(action != null && action.equals(originalAction)
				&& traversal.getBreachStarts() == starts
				&& traversal.getActiveBreakWindupTicks() >= priorWindup,
				"natural scheduler must preserve exact obstruction, claim, service starts and accumulated windup");
		c.assertTrue(!named.canSee(player) && !named.getVisibilityCache().canSee(player)
				&& !named.requiresFreshAssignedPlayerObservation(player)
				&& !named.canShootRangedTarget(player),
				"retaining an occluded assigned target must never invent a visibility or ranged-attack proof");
	}

	private static CrossedTerrainPlanner.TerrainAction claimedActiveBreak(
			CrossedTraversalGoal traversal, NamedCrewCrossedEntity named) {
		if (!traversal.isBreachActive() || traversal.getActiveBreakWindupTicks() <= 0) { return null; }
		CrossedTerrainPlanner.TerrainAction action =
				(CrossedTerrainPlanner.TerrainAction) field(traversal, "pendingAction");
		return action != null && action.type() == CrossedTerrainPlanner.ActionType.BREAK
				&& CrossedTerrainCoordinator.ownsClaim(named, action.blockPos(), action.sourcePos()) ? action : null;
	}

	private static void confinedPlayerBreachArena(TestContext c) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) { c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK); }
		}
		for (int x = 2; x <= 8; x++) {
			for (int z = 4; z <= 10; z++) {
				for (int y = 2; y <= 5; y++) {
					if (x == 2 || x == 8 || z == 4 || z == 10 || y == 5) {
						c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
					}
				}
			}
		}
		c.setBlockState(new BlockPos(8, 2, 7), Blocks.SPRUCE_PLANKS);
		c.setBlockState(new BlockPos(8, 3, 7), Blocks.SPRUCE_PLANKS);
		for (int x : new int[]{0, 15, 31}) {
			for (int z : new int[]{0, 15}) {
				ChunkPos chunk = new ChunkPos(c.getAbsolutePos(new BlockPos(x, 2, z)));
				c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

		private static void seedWatchdogGrace(NbtCompound watchdog, long protectedUntil) {
		watchdog.putBoolean("TerrainWorkObserved", true);
		watchdog.putLong("ProtectedDeadline", protectedUntil);
		watchdog.putLong("HardDeadline", protectedUntil);
		watchdog.putLong("LastActiveWorkTick", protectedUntil);
	}

	    private static void assertHidden(TestContext c, Crossed hunter, ServerPlayerEntity player, BlockPos evidence) {
        c.assertTrue(!hunter.canSee(player) && hunter.getTarget() != player, "hidden assigned player stays inadmissible");
        var objective = hunter.getTraversalGoal().getObjective();
        c.assertTrue(objective == null || objective.kind() != TraversalObjective.Kind.PURSUIT, "hidden position never enters pursuit");
        c.assertEquals(hunter.getLastKnownTargetPos(), evidence, "only legitimate prior memory survives");
    }

	private static Crossed hunter(TestContext c) {
        Crossed mob = c.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
        mob.setPersistent(); mob.setAiDisabled(true); mob.setOnGround(true);
        // Hold observation geometry fixed while all production selectors and priority ticks run.
        mob.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(0.0D);
        mob.getTraversalGoal().start();
		return mob;
	}

		private static final class CountingHunter extends HunterCrossedEntity {
		private int targetValidityChecks;
		private int rangedVisibilityChecks;

		private CountingHunter(World world) {
			super(ModEntities.HUNTER_CROSSED, world);
		}

		@Override
		public boolean canTrackLiveTarget(LivingEntity target) {
			this.targetValidityChecks++;
			return super.canTrackLiveTarget(target);
		}

		@Override
		public boolean canUseRangedAttack() {
			return true;
		}

		@Override
		public boolean canShootRangedTarget(LivingEntity target) {
			this.rangedVisibilityChecks++;
			return this.isValidLiveTarget(target);
		}

		private void resetResolutionCounts() {
			this.targetValidityChecks = 0;
			this.rangedVisibilityChecks = 0;
			}
		}

			private static final class AssignedLosCountingHunter extends HunterCrossedEntity {
				private UUID assignedPlayerUuid;
				private UUID secondAssignedPlayerUuid;
				private int rawAssignedLosChecks;

			private AssignedLosCountingHunter(World world) {
				super(ModEntities.HUNTER_CROSSED, world);
			}

				@Override
				public boolean canSee(Entity entity) {
					if (this.assignedPlayerUuid != null && this.assignedPlayerUuid.equals(entity.getUuid())
							|| this.secondAssignedPlayerUuid != null && this.secondAssignedPlayerUuid.equals(entity.getUuid())) {
						this.rawAssignedLosChecks++;
					}
					return super.canSee(entity);
				}

				private void watchAssignedPlayer(ServerPlayerEntity player) {
					if (this.assignedPlayerUuid == null || this.assignedPlayerUuid.equals(player.getUuid())) {
						this.assignedPlayerUuid = player.getUuid();
					} else {
						this.secondAssignedPlayerUuid = player.getUuid();
					}
				}

			private void resetAssignedLosChecks() {
				this.rawAssignedLosChecks = 0;
			}
		}

		private static String controlAcquisitionDiagnostic(TestContext c, NamedCrewCrossedEntity named,
				ServerPlayerEntity player, BlockPos source, BlockPos entrance, boolean destinationChunkReady,
				boolean survival, boolean live, boolean visible, boolean atSource,
				boolean noActiveBreach, boolean noBreachStarts, long firstAcquiredWithoutSightAt) {
			BlockPos actorPos = named.getBlockPos();
			BlockPos playerPos = player.getBlockPos();
			return "tick=" + c.getTick() + " worldTime=" + c.getWorld().getTime()
					+ " sameTarget=" + (named.getTarget() == player)
					+ " survival=" + survival + " validLive=" + live + " canSee=" + visible
					+ " visibilityCacheCanSee=" + named.getVisibilityCache().canSee(player)
					+ " atSource=" + atSource + " noActiveBreach=" + noActiveBreach
					+ " noBreachStarts=" + noBreachStarts
					+ " firstAcquiredWithoutSightAt=" + firstAcquiredWithoutSightAt
					+ " playerAlive=" + player.isAlive() + " playerRemoved=" + player.isRemoved()
					+ " sameWorld=" + (named.getWorld() == player.getWorld())
					+ " actor=" + named.getPos() + " actorBlock=" + actorPos
					+ " actorEyes=" + named.getEyePos() + " actorGround=" + named.isOnGround()
					+ " player=" + player.getPos() + " playerBlock=" + playerPos
					+ " playerEyes=" + player.getEyePos() + " distanceSq=" + named.squaredDistanceTo(player)
					+ " source=" + c.getAbsolutePos(source)
					+ " sourceWorldChunk=" + (c.getWorld().getChunkManager().getWorldChunk(
							actorPos.getX() >> 4, actorPos.getZ() >> 4) != null)
					+ " targetWorldChunk=" + destinationChunkReady
					+ " sourceFloor=" + c.getBlockState(source.down()).getBlock()
					+ " sourceFeet=" + c.getBlockState(source).getBlock()
					+ " sourceHead=" + c.getBlockState(source.up()).getBlock()
					+ " entrance=" + c.getBlockState(entrance).getBlock()
					+ "/" + c.getBlockState(entrance.up()).getBlock()
					+ " terrain=" + named.getTerrainDebugSummary();
		}

		private static String controlReadinessDiagnostic(TestContext c, NamedCrewCrossedEntity named,
			BlockPos source, BlockPos entrance, boolean destinationChunkReady) {
		return "tick=" + c.getTick()
				+ " actor=" + named.getBlockPos().toShortString() + " y=" + named.getY()
				+ " onGround=" + named.isOnGround()
				+ " fluid=" + named.isInFluid() + " vehicle=" + named.hasVehicle()
				+ " targetWorldChunk=" + destinationChunkReady
				+ " bottom=" + c.getWorld().getBottomY()
				+ " sourceFloor=" + c.getBlockState(source.down()).getBlock()
				+ " sourceFeet=" + c.getBlockState(source).getBlock()
				+ " sourceHead=" + c.getBlockState(source.up()).getBlock()
				+ " entry=" + c.getBlockState(entrance).getBlock() + "/" + c.getBlockState(entrance.up()).getBlock();
	}

	private static String controlRouteDiagnostic(TestContext c, NamedCrewCrossedEntity named,
			ServerPlayerEntity player, BlockPos source, BlockPos entrance, Path open,
			boolean reached, boolean terrainSafe, boolean endpointUsable, boolean destinationChunkReady) {
		// Only probe independent coordinates after the original strict control failed.
		// A coordinate route distinguishes entity-target search trouble from a
		// genuine open-entrance navigation failure without changing the passing case.
		Path entrancePath = CrossedNaturalPathProbe.findFreshPathTo(named, c.getAbsolutePos(entrance), 0);
		Path coordinatePath = CrossedNaturalPathProbe.findFreshPathTo(named, player.getBlockPos(), 0);
		BlockPos endpoint = open == null || open.getEnd() == null ? null : open.getEnd().getBlockPos();
		return "tick=" + c.getTick()
				+ " actor=" + named.getBlockPos().toShortString() + " y=" + named.getY()
				+ " onGround=" + named.isOnGround()
				+ " fluid=" + named.isInFluid() + " vehicle=" + named.hasVehicle()
				+ " targetWorldChunk=" + destinationChunkReady
				+ " bottom=" + c.getWorld().getBottomY()
				+ " player=" + player.getBlockPos().toShortString() + " y=" + player.getY()
				+ " reached=" + reached + " terrainSafe=" + terrainSafe + " endpoint=" + endpointUsable
				+ " entityPath=" + describeControlPath(open)
				+ " entrancePath=" + describeControlPath(entrancePath)
				+ " coordinatePath=" + describeControlPath(coordinatePath)
				+ " endStandY=" + (endpoint == null ? "none"
						: CrossedTerrainGeometry.findStandY(named.getWorld(), endpoint, named.getWidth()))
				+ " endBodyClear=" + (endpoint != null
						&& CrossedNavigationHelper.hasBodySizedApproachFromEndpoint(named, endpoint, player))
				+ " sourceFloor=" + c.getBlockState(source.down()).getBlock()
				+ " entry=" + c.getBlockState(entrance).getBlock() + "/" + c.getBlockState(entrance.up()).getBlock()
				+ " targetFloor=" + named.getWorld().getBlockState(player.getBlockPos().down()).getBlock()
				+ " chunks=" + c.getWorld().isChunkLoaded(new ChunkPos(c.getAbsolutePos(source)).toLong())
				+ "/" + c.getWorld().isChunkLoaded(new ChunkPos(c.getAbsolutePos(entrance)).toLong())
				+ "/" + c.getWorld().isChunkLoaded(new ChunkPos(player.getBlockPos()).toLong());
	}

	private static String describeControlPath(Path path) {
		if (path == null) { return "null"; }
		StringBuilder nodes = new StringBuilder();
		for (int index = 0; index < Math.min(path.getLength(), 5); index++) {
			if (index > 0) { nodes.append(','); }
			nodes.append(path.getNode(index).getBlockPos().toShortString());
		}
		return "[reach=" + path.reachesTarget() + ",n=" + path.getLength()
				+ ",end=" + (path.getEnd() == null ? "null" : path.getEnd().getBlockPos().toShortString())
				+ ",nodes=" + nodes + "]";
	}

	    private record PlayerFixture(ServerPlayerEntity player, EmbeddedChannel channel) {
        void close(TestContext c) { c.getWorld().getServer().getPlayerManager().remove(player); channel.finishAndReleaseAll(); }
    }
	private static void guarded(TestContext c, Crossed hunter, Runnable assertions, PlayerFixture... fixtures) {
		try {
			assertions.run();
		} catch (Throwable failure) {
			for (PlayerFixture fixture : fixtures) { fixture.close(c); }
			hunter.discard();
			throw failure;
		}
	}
	    private static PlayerFixture player(TestContext c, BlockPos pos) {
        var client = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "phase5-admission"), false);
        var player = new ServerPlayerEntity(c.getWorld().getServer(), c.getWorld(), client.gameProfile(), client.syncedOptions());
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        c.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
        player.changeGameMode(GameMode.SURVIVAL);
        move(c, player, pos);
        return new PlayerFixture(player, channel);
    }
	    private static void move(TestContext c, ServerPlayerEntity player, BlockPos pos) {
        Vec3d point = Vec3d.ofBottomCenter(c.getAbsolutePos(pos));
	        player.refreshPositionAndAngles(point.x, point.y, point.z, 0, 0);
	    }
	private static GoalSelector goalSelector(Crossed mob) {
		try {
			var field = MobEntity.class.getDeclaredField("goalSelector");
			field.setAccessible(true);
			return (GoalSelector) field.get(mob);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
	    private static Object field(Object object, String name) {
	        try {
	            Class<?> type = object instanceof Crossed ? Crossed.class : object.getClass();
	            var field = type.getDeclaredField(name); field.setAccessible(true); return field.get(object);
	        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	    }
		private static void setField(Object object, String name, Object value) {
			try {
				var declared = object.getClass().getDeclaredField(name);
				declared.setAccessible(true);
				declared.set(object, value);
			} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
		}
    private static void invokePriority(Crossed mob) {
        try {
            var method = Crossed.class.getDeclaredMethod("tickPriorityTargeting");
            method.setAccessible(true); method.invoke(mob);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
	private static void invokeMemory(Crossed mob) {
		try {
			var method = Crossed.class.getDeclaredMethod("tickPlayerTargetMemory");
			method.setAccessible(true); method.invoke(mob);
		} catch (ReflectiveOperationException e) { throw new AssertionError(e); }
	}
    private static void arena(TestContext c) {
        for (BlockPos pos : BlockPos.iterate(0, 1, 0, 7, 7, 7)) {
            c.setBlockState(pos, pos.getY() == 1 || pos.getY() == 7 || pos.getX() == 0 || pos.getX() == 7
                    || pos.getZ() == 0 || pos.getZ() == 7 ? Blocks.BEDROCK : Blocks.AIR);
        }
        for (int y = 2; y <= 6; y++) { for (int z = 2; z <= 4; z++) { c.setBlockState(new BlockPos(4, y, z), Blocks.BEDROCK); } }
        for (BlockPos pos : new BlockPos[]{new BlockPos(0,2,0), new BlockPos(7,2,0), new BlockPos(0,2,7), new BlockPos(7,2,7)}) {
            ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos)); c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
        }
    }
}
