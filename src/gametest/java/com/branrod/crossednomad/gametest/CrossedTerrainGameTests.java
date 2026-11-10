package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.PackCrossedEntity;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;
import com.branrod.crossednomad.entity.ai.VillagerFleeCrossedGoal;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.raid.CrossedRaid;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.raid.CrossedRaidState;
import com.branrod.crossednomad.raid.CrossedRaidTarget;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

public final class CrossedTerrainGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final int ARENA_BOTTOM_Y = 0;
	private static final int FLOOR_Y = 8;
	private static final int FEET_Y = 9;
	private static final int ARENA_TOP_Y = 12;
	private static final int GAP_START_X = 3;
	private static final int GAP_END_X = 5;
	private static final int CONTENTION_APPROACH_X = 5;
	private static final int CONTENTION_GAP_START_X = 6;
	private static final int CONTENTION_GAP_END_X = 10;
	private static final int CONTENTION_EXIT_X = 11;
	private static final int CONTENTION_TARGET_X = 23;
	private static final int CONTENTION_ARENA_MAX_X = 24;
	private static final int HANDOFF_LANES = 1;
	private static final int HANDOFF_SUPPORT_X = 5;
	private static final int HANDOFF_EXIT_X = 6;
	private static final int HANDOFF_TARGET_X = 11;
	private static final int SHORELINE_KNOCKBACKS = 3;
	private static final int SHORELINE_KNOCKBACK_INTERVAL_TICKS = 30;
	private static final int SHORELINE_WATER_Y = 9;
	private static final int SHORELINE_BANK_FEET_Y = 11;
	private static final int OPEN_DECK_TOP_Y = FEET_Y + 3;
	private static final int OPEN_DECK_FEET_Y = OPEN_DECK_TOP_Y + 1;
	private static final int SHORELINE_BANK_X = 5;
	private static final int SHORELINE_ARENA_MAX_X = 10;
	private static final int SLIT_WALL_X = 6;
	private static final int SLIT_INTERIOR_X = 7;
	private static final int SLIT_ARENA_MAX_X = 11;
	private static final int ENTITY_TICKING_LEVEL = 31;
	private static final ChunkTicketType<ChunkPos> PURSUIT_TICKET =
			ChunkTicketType.create("crossed_nomad_pursuit", Comparator.comparingLong(ChunkPos::toLong), 6000);
	private static Boolean mobGriefingBeforeBatch;
	private static Boolean v2WaterExitMobGriefingBeforeBatch;
	private static Difficulty difficultyBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot villageWarningEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot villagerFearEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot villagerShelterPreferenceEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot villagerSealedShelterEvidenceBeforeBatch;

	@BeforeBatch(batchId = "mob_griefing")
	public void captureMobGriefing(ServerWorld world) {
		mobGriefingBeforeBatch = world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
	}

	@AfterBatch(batchId = "mob_griefing")
	public void restoreMobGriefing(ServerWorld world) {
		if (mobGriefingBeforeBatch != null) {
			world.getGameRules().get(GameRules.DO_MOB_GRIEFING).set(mobGriefingBeforeBatch, world.getServer());
			mobGriefingBeforeBatch = null;
		}
	}

	@BeforeBatch(batchId = "v4_water_exit_mob_griefing")
	public void captureV2WaterExitMobGriefing(ServerWorld world) {
		v2WaterExitMobGriefingBeforeBatch = world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
	}

	@AfterBatch(batchId = "v4_water_exit_mob_griefing")
	public void restoreV2WaterExitMobGriefing(ServerWorld world) {
		if (v2WaterExitMobGriefingBeforeBatch != null) {
			world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
					.set(v2WaterExitMobGriefingBeforeBatch, world.getServer());
			v2WaterExitMobGriefingBeforeBatch = null;
		}
	}

	@BeforeBatch(batchId = "peaceful_terrain_suppression")
	public void captureDifficulty(ServerWorld world) {
		difficultyBeforeBatch = world.getDifficulty();
	}

	@AfterBatch(batchId = "peaceful_terrain_suppression")
	public void restoreDifficulty(ServerWorld world) {
		if (difficultyBeforeBatch != null) {
			world.getServer().setDifficulty(difficultyBeforeBatch, true);
			difficultyBeforeBatch = null;
		}
	}

	@BeforeBatch(batchId = "village_warning_completion")
	public void captureVillageWarningEvidence(ServerWorld world) {
		captureWarningEvidence(world);
	}

	@AfterBatch(batchId = "village_warning_completion")
	public void restoreVillageWarningEvidence(ServerWorld world) {
		restoreWarningEvidence(world);
	}

	@BeforeBatch(batchId = "villager_sealed_bell")
	public void captureSealedBellEvidence(ServerWorld world) {
		captureWarningEvidence(world);
	}

	@AfterBatch(batchId = "villager_sealed_bell")
	public void restoreSealedBellEvidence(ServerWorld world) {
		restoreWarningEvidence(world);
	}

	@BeforeBatch(batchId = "villager_stale_bell_path")
	public void captureStaleBellEvidence(ServerWorld world) {
		captureWarningEvidence(world);
	}

	@AfterBatch(batchId = "villager_stale_bell_path")
	public void restoreStaleBellEvidence(ServerWorld world) {
		restoreWarningEvidence(world);
	}

	private static void captureWarningEvidence(ServerWorld world) {
		villageWarningEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	private static void restoreWarningEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = villageWarningEvidenceBeforeBatch;
		villageWarningEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "villager_fear")
	public void captureVillagerFearEvidence(ServerWorld world) {
		villagerFearEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "villager_fear")
	public void restoreVillagerFearEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = villagerFearEvidenceBeforeBatch;
		villagerFearEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "villager_shelter_preference")
	public void captureVillagerShelterPreferenceEvidence(ServerWorld world) {
		villagerShelterPreferenceEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "villager_shelter_preference")
	public void restoreVillagerShelterPreferenceEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = villagerShelterPreferenceEvidenceBeforeBatch;
		villagerShelterPreferenceEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "villager_sealed_shelter")
	public void captureVillagerSealedShelterEvidence(ServerWorld world) {
		villagerSealedShelterEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "villager_sealed_shelter")
	public void restoreVillagerSealedShelterEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = villagerSealedShelterEvidenceBeforeBatch;
		villagerSealedShelterEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "break_tier_capabilities")
	public void breakTiersMatchArchetypeCaps(TestContext context) {
		BlockPos stonePos = new BlockPos(1, 1, 1);
		BlockPos strongPos = new BlockPos(2, 1, 1);
		BlockPos protectedPos = new BlockPos(3, 1, 1);
		context.setBlockState(stonePos, Blocks.STONE_BRICKS);
		context.setBlockState(strongPos, Blocks.IRON_BLOCK);
		context.setBlockState(protectedPos, Blocks.OBSIDIAN);

		context.assertEquals(
				CrossedBlockBreakHelper.classify(context.getWorld(), context.getAbsolutePos(stonePos), Blocks.STONE_BRICKS.getDefaultState()),
				BreakTier.MEDIUM,
				"stone bricks must be classified as the Scattered/Hunter ceiling");
		context.assertEquals(
				CrossedBlockBreakHelper.classify(context.getWorld(), context.getAbsolutePos(strongPos), Blocks.IRON_BLOCK.getDefaultState()),
				BreakTier.STRONG,
				"iron blocks below obsidian hardness must require Named Crew strength");
		context.assertEquals(
				CrossedBlockBreakHelper.classify(context.getWorld(), context.getAbsolutePos(protectedPos), Blocks.OBSIDIAN.getDefaultState()),
				BreakTier.NONE,
				"obsidian must remain protected from every Crossed");

		ScatteredCrossedEntity scattered = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(1, 2, 2));
		PackCrossedEntity pack = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2));
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 2));
		context.assertEquals(scattered.getMaxBreakTier(), BreakTier.MEDIUM,
				"Scattered must break stone-tier material");
		context.assertEquals(pack.getMaxBreakTier(), BreakTier.WEAK,
				"Pack must preserve its pre-change weak-only cap");
		context.assertEquals(hunter.getMaxBreakTier(), BreakTier.MEDIUM,
				"Hunter must preserve its pre-change stone-tier cap");
		context.assertEquals(named.getMaxBreakTier(), BreakTier.STRONG,
				"Named Crew must break anything softer than obsidian");
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "shared_bridge", tickLimit = 1200)
	public void samePartyHuntersShareOneMinimalBridge(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		UUID partyId = UUID.randomUUID();
		HunterCrossedEntity first = spawnHunter(context, new BlockPos(1, FEET_Y, 1), target, partyId);
		HunterCrossedEntity second = spawnHunter(context, new BlockPos(1, FEET_Y, 3), target, partyId);

		context.runAtEveryTick(() -> {
			if (hasReachedFarPlatform(context, first) && hasReachedFarPlatform(context, second)) {
				int bridgeBlocks = countBridgeBlocks(context);
				context.assertEquals(bridgeBlocks, 3,
						"same-party builders must share one exact three-block bridge, found " + bridgeBlocks);
				context.complete();
			}
			if (context.getTick() == 1000L) {
				context.throwGameTestException("shared bridge stalled: first="
						+ first.getBlockPos().toShortString()
						+ " alive=" + first.isAlive()
						+ " target=" + (first.getTarget() == target)
						+ " terrain=" + first.getTerrainDebugSummary()
						+ "; second=" + second.getBlockPos().toShortString()
						+ " alive=" + second.isAlive()
						+ " target=" + (second.getTarget() == target)
						+ " terrain=" + second.getTerrainDebugSummary()
						+ "; bridge=" + countBridgeBlocks(context)
						+ " firstPath=" + naturalProbeDiagnostic(first, target)
						+ " secondPath=" + naturalProbeDiagnostic(second, target));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "shared_route_target_invalidation", tickLimit = 1600)
	public void invalidatedBuilderTargetReleasesSamePartyFollowerForNewPursuit(TestContext context) {
		prepareBridgeArena(context);
		BlockPos targetPos = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2));
		MutableTestPlayer originalTarget = new MutableTestPlayer(
				context.getWorld(),
				targetPos,
				new GameProfile(UUID.randomUUID(), "terrain-shared-route-target"));
		originalTarget.refreshPositionAndAngles(
				targetPos.getX() + 0.5D,
				targetPos.getY(),
				targetPos.getZ() + 0.5D,
				0.0F,
				0.0F);
		originalTarget.setInvulnerable(true);
		context.assertTrue(context.getWorld().spawnEntity(originalTarget),
				"the shared-route player target must enter the authoritative test world");
		UUID partyId = UUID.randomUUID();
		HunterCrossedEntity first = spawnHunter(context, new BlockPos(1, FEET_Y, 1), originalTarget, partyId);
		HunterCrossedEntity second = spawnHunter(context, new BlockPos(1, FEET_Y, 3), originalTarget, partyId);
		int[] budgetsAtInvalidation = {-1, -1};
		long[] invalidatedAt = {-1L};
		VillagerEntity[] replacementTarget = {null};
		long[] replacementAssignedAt = {-1L};

		context.runAtEveryTick(() -> {
			int bridgeBlocks = countBridgeBlocks(context);
			boolean firstOwnsWork = first.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE/WINDUP");
			boolean secondOwnsWork = second.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE/WINDUP");
			boolean firstYields = CrossedTerrainCoordinator.shouldYieldToSharedRoute(
					first,
					targetPos,
					originalTarget.getUuid());
			boolean secondYields = CrossedTerrainCoordinator.shouldYieldToSharedRoute(
					second,
					targetPos,
					originalTarget.getUuid());

			if (invalidatedAt[0] < 0L
					&& bridgeBlocks == 0
					&& (firstOwnsWork && secondYields || secondOwnsWork && firstYields)) {
				budgetsAtInvalidation[0] = first.getBuildBlocksAvailable();
				budgetsAtInvalidation[1] = second.getBuildBlocksAvailable();
				originalTarget.setSpectator(true);
				context.assertTrue(originalTarget.isSpectator(),
						"the elected builder must lose a valid target while its follower is yielding");
				invalidatedAt[0] = context.getTick();
			}

				if (invalidatedAt[0] >= 0L) {
					if (replacementAssignedAt[0] < 0L) {
						context.assertEquals(bridgeBlocks, 0,
								"invalidating shared work before commit must preserve the entire gap until replacement pursuit begins");
						context.assertEquals(first.getBuildBlocksAvailable(), budgetsAtInvalidation[0],
								"the first Hunter must not spend budget while the invalidated shared route is being released");
						context.assertEquals(second.getBuildBlocksAvailable(), budgetsAtInvalidation[1],
								"the second Hunter must not spend budget while the invalidated shared route is being released");
					}

				if (replacementTarget[0] == null
						&& context.getTick() >= invalidatedAt[0] + 80L
						&& first.getTarget() == null
						&& second.getTarget() == null
						&& !firstYields
						&& !secondYields) {
					replacementTarget[0] = spawnStationaryTarget(context, new BlockPos(2, FEET_Y, 2));
					first.setTarget(replacementTarget[0]);
					second.setTarget(replacementTarget[0]);
					replacementAssignedAt[0] = context.getTick();
				}

					if (replacementAssignedAt[0] >= 0L
							&& context.getTick() >= replacementAssignedAt[0] + 80L) {
						context.assertTrue(first.isAlive() && second.isAlive(),
								"target invalidation and handoff must preserve both same-party Hunters");
						context.assertTrue(first.getTarget() == replacementTarget[0]
									&& second.getTarget() == replacementTarget[0],
								"both Hunters must resume pursuit of the new valid reachable target");
						context.assertEquals(bridgeBlocks, 0,
								"the replacement pursuit is entirely on the near platform and must not commit the invalidated old bridge");
						context.assertEquals(first.getBuildBlocksAvailable(), budgetsAtInvalidation[0],
								"the first Hunter must not spend construction budget after the invalidated old bridge is released");
						context.assertEquals(second.getBuildBlocksAvailable(), budgetsAtInvalidation[1],
								"the second Hunter must not spend construction budget after the invalidated old bridge is released");
							context.assertTrue(!CrossedTerrainCoordinator.shouldYieldToSharedRoute(
									first,
								targetPos,
								originalTarget.getUuid())
								&& !CrossedTerrainCoordinator.shouldYieldToSharedRoute(
										second,
										targetPos,
										originalTarget.getUuid()),
								"the obsolete original-target builder route must remain released during the new pursuit");
					originalTarget.discard();
					context.complete();
				}
			}

			if (context.getTick() == 1400L) {
				originalTarget.discard();
				context.throwGameTestException("shared-route invalidation stalled: invalidatedAt="
						+ invalidatedAt[0]
						+ " replacementAt=" + replacementAssignedAt[0]
						+ " bridge=" + bridgeBlocks
						+ " first=" + first.getTerrainDebugSummary()
						+ " firstRoute=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								first,
								targetPos,
								originalTarget.getUuid())
						+ " second=" + second.getTerrainDebugSummary()
						+ " secondRoute=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								second,
								targetPos,
								originalTarget.getUuid()));
			}
		});
	}

	@GameTest(required = true, templateName = LARGE_EMPTY_STRUCTURE, batchId = "stale_bridge_support", tickLimit = 1600)
	public void externallyPlacedSupportCompletesStaleActionWithoutBudgetLoss(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		BlockPos[] externalSupport = {null};
		long[] insertedAt = {-1L};

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			if (externalSupport[0] == null
					&& countBridgeBlocks(context) == 0
					&& terrain.startsWith("terrain PLACE_BRIDGE/WINDUP")) {
				externalSupport[0] = parseTerrainActionBlock(terrain);
				BlockPos relativeSupport = toArenaPos(context, externalSupport[0]);
				context.assertTrue(relativeSupport.getX() >= GAP_START_X
							&& relativeSupport.getX() <= GAP_END_X
							&& relativeSupport.getY() == FLOOR_Y
							&& relativeSupport.getZ() >= 1
							&& relativeSupport.getZ() <= 3,
						"the observed placement action must target the bounded bridge gap: " + relativeSupport);
				context.setBlockState(relativeSupport, Blocks.STONE);
				insertedAt[0] = context.getTick();
			}

			if (externalSupport[0] != null) {
				context.assertTrue(context.getWorld().getBlockState(externalSupport[0]).isOf(Blocks.STONE),
						"the Crossed must preserve the externally supplied stable support");
				int supportsBuiltByCrossed = countBridgeBlocks(context);
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - supportsBuiltByCrossed,
						"only supports actually placed by the Crossed may consume budget");

				if (hasReachedFarPlatform(context, hunter)) {
					context.assertEquals(supportsBuiltByCrossed, 2,
							"the three-cell crossing must reuse one external support and build only the other two");
					context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - 2,
							"the externally completed action must consume zero build blocks");
					context.complete();
				}
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException("external-support bridge stalled: insertedAt="
						+ insertedAt[0]
						+ " support=" + externalSupport[0]
						+ " hunter=" + hunter.getPos()
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " bridgeBlocks=" + countBridgeBlocks(context)
						+ " terrain=" + terrain);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "turning_bridge", tickLimit = 3200)
	public void hunterBuildsAndTraversesBoundedTurningBridge(TestContext context) {
		prepareTurningBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(12, FEET_Y, 12));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBridgeAction = {false};
		long[] stableFarPlatformSince = {-1L};
		double minimumFarX = context.getAbsolutePos(new BlockPos(10, FEET_Y, 10)).getX() - 0.1D;
		double minimumFarZ = context.getAbsolutePos(new BlockPos(10, FEET_Y, 10)).getZ() - 0.1D;
		double safeRouteY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			sawBridgeAction[0] |= hunter.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE");
			context.assertTrue(hunter.isAlive(), "turning-bridge Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"turning bridge execution must retain the exact live target");
			if (hunter.getY() < safeRouteY - 0.75D) {
				context.throwGameTestException("turning-bridge Hunter left the verified route: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " supports=" + turningBridgePositions(context)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}

			boolean onFarPlatform = hunter.getX() >= minimumFarX
					&& hunter.getZ() >= minimumFarZ
					&& hunter.getY() >= safeRouteY - 0.25D;
			if (onFarPlatform) {
				if (stableFarPlatformSince[0] < 0L) {
					stableFarPlatformSince[0] = context.getTick();
				}
			} else {
				stableFarPlatformSince[0] = -1L;
			}

			if (stableFarPlatformSince[0] >= 0L
					&& context.getTick() >= stableFarPlatformSince[0] + 40L) {
				int supports = countTurningBridgeCobblestone(context);
				context.assertTrue(sawBridgeAction[0],
						"the diagonal-platform fixture must exercise PLACE_BRIDGE");
				context.assertTrue(supports >= 10 && supports <= 16,
						"the turning bridge must stay within the Hunter's bounded route budget, found "
								+ supports + turningBridgePositions(context));
				context.assertTrue(hasTurningBridgeCorner(context),
						"the completed support route must contain a real horizontal direction change");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - supports,
						"each turning-bridge support must consume exactly one build block");
				assertTurningBridgeHasNoOffLevelConstruction(context);
				context.complete();
			}

			if (context.getTick() == 3000L) {
				context.throwGameTestException(boundedDiagnostic("turning bridge stalled: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " target=" + (hunter.getTarget() == target)
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " supports=" + turningBridgePositions(context)
						+ " terrain=" + hunter.getTerrainDebugSummary()));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "descending_bridge", tickLimit = 2600)
	public void hunterBuildsAndTraversesBoundedDescendingBridge(TestContext context) {
		prepareDescendingBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(10, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y + 4, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBridgeAction = {false};
		long[] stableLowerPlatformSince = {-1L};
		double lowerPlatformX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() - 0.1D;
		double lowerPlatformY = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			sawBridgeAction[0] |= terrain.startsWith("terrain PLACE_BRIDGE");
			context.assertTrue(hunter.isAlive(), "descending-bridge Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"descending bridge execution must retain the exact live target");
			if (hunter.getY() < lowerPlatformY - 0.75D) {
				context.throwGameTestException("descending-bridge Hunter fell below the verified route: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " supports=" + descendingBridgeSupportSummary(context)
						+ " terrain=" + terrain);
			}

			boolean onLowerPlatform = hunter.getX() >= lowerPlatformX
					&& hunter.getY() <= lowerPlatformY + 0.75D;
			if (onLowerPlatform) {
				if (stableLowerPlatformSince[0] < 0L) {
					stableLowerPlatformSince[0] = context.getTick();
				}
			} else {
				stableLowerPlatformSince[0] = -1L;
			}

			if (stableLowerPlatformSince[0] >= 0L
					&& context.getTick() >= stableLowerPlatformSince[0] + 40L) {
				context.assertTrue(sawBridgeAction[0],
						"the raised-to-lower-platform fixture must exercise PLACE_BRIDGE");
				int supports = assertDescendingBridge(context);
				context.assertEquals(supports, 4,
						"the descending route must use one bounded support in every gap column");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - supports,
						"each descending-bridge support must consume exactly one build block");
				context.complete();
			}

			if (context.getTick() == 2400L) {
				context.throwGameTestException(boundedDiagnostic("descending bridge stalled: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " target=" + (hunter.getTarget() == target)
						+ " sawBridge=" + sawBridgeAction[0]
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " supports=" + descendingBridgeSupportSummary(context)
						+ " terrain=" + terrain));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "bridge_step_ascent", tickLimit = 3200)
	public void hunterComposesBridgeIntoRaisedTwoLevelApproach(TestContext context) {
		prepareBridgeStepAscentArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(14, FEET_Y + 2, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBridge = {false};
		boolean[] sawStep = {false};
		long[] stableUpperPlatformSince = {-1L};
		double upperPlatformX = context.getAbsolutePos(new BlockPos(10, FEET_Y + 2, 2)).getX() - 0.1D;
		double upperPlatformY = context.getAbsolutePos(new BlockPos(10, FEET_Y + 2, 2)).getY();
		double safeLowerY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			sawBridge[0] |= terrain.startsWith("terrain PLACE_BRIDGE");
			sawStep[0] |= terrain.startsWith("terrain PLACE_STEP");
			context.assertTrue(hunter.isAlive(), "bridge-step Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"bridge-step ascent must retain the exact live target");
			if (hunter.getY() < safeLowerY - 0.75D) {
				context.throwGameTestException("bridge-step Hunter left the verified route: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " supports=" + bridgeStepSupportSummary(context)
						+ " terrain=" + terrain);
			}

			boolean onUpperPlatform = hunter.getX() >= upperPlatformX
					&& hunter.getY() >= upperPlatformY - 0.25D;
			if (onUpperPlatform) {
				if (stableUpperPlatformSince[0] < 0L) {
					stableUpperPlatformSince[0] = context.getTick();
				}
			} else {
				stableUpperPlatformSince[0] = -1L;
			}

			if (stableUpperPlatformSince[0] >= 0L
					&& context.getTick() >= stableUpperPlatformSince[0] + 40L) {
				context.assertTrue(sawBridge[0],
						"the raised-platform fixture must execute PLACE_BRIDGE");
				context.assertTrue(sawStep[0],
						"the raised-platform fixture must execute PLACE_STEP");
				int supports = assertBridgeStepRamp(context);
				context.assertEquals(supports, 6,
						"the bridge-step route must use one bounded support in each gap column");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - supports,
						"each bridge-step support must consume exactly one build block");
				context.complete();
			}

			if (context.getTick() == 3000L) {
				context.throwGameTestException(boundedDiagnostic("bridge-step ascent stalled: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " target=" + (hunter.getTarget() == target)
						+ " sawBridge=" + sawBridge[0]
						+ " sawStep=" + sawStep[0]
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " supports=" + bridgeStepSupportSummary(context)
						+ " terrain=" + terrain));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "mixed_roof_access", tickLimit = 4200)
	public void namedBreacherBridgesPillarsAndStepsLaterallyOntoProtectedRoof(TestContext context) {
		prepareMixedRoofAccessArena(context);
		BlockPos targetRelativePos = new BlockPos(10, FEET_Y + 5, 2);
		BlockPos targetAbsolutePos = context.getAbsolutePos(targetRelativePos);
		MutableTestPlayer target = new MutableTestPlayer(
				context.getWorld(),
				targetAbsolutePos,
				new GameProfile(UUID.randomUUID(), "terrain-mixed-roof-target"));
		target.refreshPositionAndAngles(
				targetAbsolutePos.getX() + 0.5D,
				targetAbsolutePos.getY(),
				targetAbsolutePos.getZ() + 0.5D,
				0.0F,
				0.0F);
		target.setInvulnerable(true);
		context.assertTrue(context.getWorld().spawnEntity(target),
				"the mixed-roof survival player must enter the authoritative test world");

		NamedCrewCrossedEntity breacher = spawnNamedBreacher(
				context,
				new BlockPos(2, FEET_Y, 2),
				target);
		int initialBudget = breacher.getBuildBlocksAvailable();
		boolean[] sawBridge = {false};
		boolean[] sawPillar = {false};
		long[] stableRoofSince = {-1L};
		double roofEntryX = context.getAbsolutePos(new BlockPos(7, FEET_Y + 5, 2)).getX() - 0.1D;
		double roofFeetY = context.getAbsolutePos(new BlockPos(7, FEET_Y + 5, 2)).getY();
		double safeFloorY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			String terrain = breacher.getTerrainDebugSummary();
			sawBridge[0] |= terrain.startsWith("terrain PLACE_BRIDGE");
			sawPillar[0] |= terrain.startsWith("terrain PILLAR_UP");
			context.assertTrue(breacher.isAlive(), "mixed-roof Breacher must remain alive");
			context.assertTrue(breacher.getTarget() == target,
					"mixed roof access must retain the exact highest-priority player target");
			if (breacher.getY() < safeFloorY - 0.75D) {
				context.throwGameTestException("mixed-roof Breacher fell below the verified route: pos="
						+ breacher.getPos()
						+ " velocity=" + breacher.getVelocity()
						+ " supports=" + mixedRoofSupportSummary(context)
						+ " terrain=" + terrain);
			}

			boolean onRoof = breacher.getX() >= roofEntryX
					&& breacher.getY() >= roofFeetY - 0.25D;
			if (onRoof) {
				if (stableRoofSince[0] < 0L) {
					stableRoofSince[0] = context.getTick();
				}
			} else {
				stableRoofSince[0] = -1L;
			}

			if (stableRoofSince[0] >= 0L && context.getTick() >= stableRoofSince[0] + 40L) {
				context.assertTrue(sawBridge[0],
						"mixed roof access must exercise PLACE_BRIDGE before the staging column: "
								+ mixedRoofSupportSummary(context) + " pillar=" + sawPillar[0]);
				context.assertTrue(sawPillar[0],
						"mixed roof access must exercise PILLAR_UP beside the protected facade");
				int supports = assertMixedRoofAccess(context);
				context.assertTrue(supports >= 7 && supports <= 10
								|| hoppedLastMixedRoofGapCell(context, breacher, supports),
						"mixed roof access must stay within a bounded bridge/pillar envelope, found "
								+ supports + mixedRoofSupportSummary(context));
				context.assertEquals(breacher.getBuildBlocksAvailable(), initialBudget - supports,
						"every mixed-route support must consume exactly one build-budget unit");
				context.complete();
			}

			if (context.getTick() == 4000L) {
				context.throwGameTestException(boundedDiagnostic("mixed roof access stalled: pos="
						+ breacher.getPos()
						+ " velocity=" + breacher.getVelocity()
						+ " ground=" + breacher.isOnGround()
						+ " collision=" + breacher.horizontalCollision
						+ " target=" + (breacher.getTarget() == target)
						+ " role=" + breacher.getCrewRole()
						+ " bridge=" + sawBridge[0]
						+ " pillar=" + sawPillar[0]
						+ " budget=" + breacher.getBuildBlocksAvailable() + "/" + initialBudget
						+ " supports=" + mixedRoofSupportSummary(context)
						+ " terrain=" + terrain));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "tower_overhang_natural_pursuit", tickLimit = 4200, required = true)
	public void naturallyAcquiredPlayerRemainsPursuedFromFirstBridgeThroughTowerRoofEntry(TestContext context) {
		// Reuse the proven, fully supported bridge -> staging column -> protected roof
		// geometry. The player starts in clear sight on the lower staging platform;
		// only after the production target selector acquires that SAME player does
		// the player move onto the overhanging roof. Never inject a target or plan.
		prepareMixedRoofAccessArena(context);
		BlockPos visiblePos = context.getAbsolutePos(new BlockPos(6, FEET_Y, 2));
		BlockPos roofPos = context.getAbsolutePos(new BlockPos(10, FEET_Y + 5, 2));
		var client = ConnectedClientData.createDefault(
				new GameProfile(UUID.randomUUID(), "tower-natural-pursuit-target"), false);
		ServerPlayerEntity target = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(),
				client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, target, client);
		target.changeGameMode(GameMode.SURVIVAL);
		target.refreshPositionAndAngles(visiblePos.getX() + 0.5D, visiblePos.getY(),
				visiblePos.getZ() + 0.5D, 0.0F, 0.0F);
		target.setInvulnerable(true);
		if (!context.getWorld().getPlayers().contains(target)) {
			context.getWorld().getServer().getPlayerManager().remove(target);
			channel.finishAndReleaseAll();
			context.throwGameTestException("tower fixture must register a connected player in the real world player list");
		}
		context.assertTrue(!target.isCreative() && !target.isSpectator(), "tower target must be a survival player");

		NamedCrewCrossedEntity breacher = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(2, FEET_Y, 2));
		keepPursuitChunksEntityTicking(context,
				context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)), roofPos);
		breacher.setPersistent();
		breacher.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.BREACHER);
		breacher.refreshBuildBlockBudget();
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			context.getWorld().getServer().getPlayerManager().remove(target);
			channel.finishAndReleaseAll();
			breacher.discard();
		};
		// Deliberately retain both real selectors: no setTarget, clearTargetGoals,
		// manual traversal.tick, forced claim or fabricated route.
		int initialBudget = breacher.getBuildBlocksAvailable();
		long[] roofMoveAt = {-1L};
		long[] firstBridgeAt = {-1L};
		long[] stagingAt = {-1L};
		long[] pillarAt = {-1L};
		long[] roofEntryAt = {-1L};
		double[] highestPillarY = {Double.NEGATIVE_INFINITY};
		String[] highestPillarState = {null};
		boolean[] sawBridgeAction = {false};
		double stagingX = visiblePos.getX() + 0.1D;
		double roofEntryX = context.getAbsolutePos(new BlockPos(7, FEET_Y + 5, 2)).getX() - 0.1D;
		double safeFloorY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			try {
			long now = context.getTick();
			String state = breacher.getTerrainDebugSummary();
			context.assertTrue(breacher.isAlive(), "natural tower breacher must stay alive: " + state);
			if (roofMoveAt[0] < 0L) {
				if (breacher.getTarget() == target) {
					context.assertTrue(breacher.canSee(target),
							"the natural selector must visibly acquire the lower player before the roof move");
					context.assertTrue(context.getBlockState(new BlockPos(6, FLOOR_Y, 2)).isOf(Blocks.STONE),
							"the visible staging position must have real floor support");
					context.assertEquals(breacher.getBuildBlocksAvailable(), initialBudget,
							"no construction may precede natural player acquisition");
					target.refreshPositionAndAngles(roofPos.getX() + 0.5D, roofPos.getY(),
							roofPos.getZ() + 0.5D, 0.0F, 0.0F);
					roofMoveAt[0] = now;
				} else if (now >= 120L) {
					context.throwGameTestException("natural tower target never visibly acquired: mob="
							+ breacher.getPos() + " player=" + target.getPos() + " canSee="
							+ breacher.canSee(target) + " state=" + state);
				}
				return;
			}

			context.assertTrue(breacher.getTarget() == target,
					"FIRST WRONG TRANSITION: same survival player lost after roof move at tick " + now
							+ " movedAt=" + roofMoveAt[0] + " bridgeAt=" + firstBridgeAt[0]
							+ " stagingAt=" + stagingAt[0] + " pillarAt=" + pillarAt[0]
							+ " pos=" + breacher.getPos() + " player=" + target.getPos() + " state=" + state);
			context.assertTrue(!breacher.getTraversalGoal().hasArrived()
					|| CrossedNavigationHelper.isReadyForMelee(breacher, target),
					"FIRST WRONG TRANSITION: ground below the overhang cannot count as roof arrival: "
							+ breacher.getPos() + " state=" + state);
			if (breacher.getY() < safeFloorY - 0.75D) {
				context.throwGameTestException("tower actor left the proven safe bridge: "
						+ breacher.getPos() + " velocity=" + breacher.getVelocity() + " state=" + state);
			}

			sawBridgeAction[0] |= state.startsWith("terrain PLACE_BRIDGE");
			int bridges = 0;
			for (int x = 3; x <= 5; x++) {
				if (context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.COBBLESTONE)) {
					bridges++;
				}
			}
			if (firstBridgeAt[0] < 0L && bridges > 0) {
				context.assertTrue(sawBridgeAction[0],
						"the first actual bridge support must come from a live PLACE_BRIDGE service");
				context.assertTrue(context.getBlockState(new BlockPos(6, FLOOR_Y, 2)).isOf(Blocks.STONE),
						"the first bridge must preserve the real staging support");
				context.assertEquals(breacher.getBuildBlocksAvailable(), initialBudget - bridges,
						"first bridge commit must consume exactly its actual support budget");
				firstBridgeAt[0] = now;
			}
			if (firstBridgeAt[0] >= 0L && stagingAt[0] < 0L
					&& breacher.getX() >= stagingX && breacher.getY() >= safeFloorY - 0.25D
					&& breacher.getY() < safeFloorY + 1.0D) {
				stagingAt[0] = now;
			}
			if (state.startsWith("terrain PILLAR_UP") && pillarAt[0] < 0L) {
				context.assertTrue(firstBridgeAt[0] >= 0L,
						"pillar must not bypass the first verified bridge: " + state);
				pillarAt[0] = now;
			}
			if (pillarAt[0] >= 0L && breacher.isOnGround()
					&& breacher.getY() >= safeFloorY + 0.9D
					&& breacher.getY() > highestPillarY[0]) {
				highestPillarY[0] = breacher.getY();
				highestPillarState[0] = "tick=" + now + " pos=" + breacher.getPos() + " " + state;
			}
			if (highestPillarY[0] >= safeFloorY + 1.9D
					&& breacher.isOnGround()
					&& breacher.getY() < highestPillarY[0] - 1.5D) {
				context.throwGameTestException(boundedDiagnostic(
						"FIRST WRONG TRANSITION: tower actor abandoned earned pillar height before roof entry:"
								+ " highest=[" + highestPillarState[0] + "]"
								+ " descendedAt=" + now + " pos=" + breacher.getPos()
								+ " player=" + target.getPos()
								+ " budget=" + breacher.getBuildBlocksAvailable() + "/" + initialBudget
								+ " supports=" + mixedRoofSupportSummary(context)
								+ " state=" + state));
			}
			boolean onRoof = breacher.getX() >= roofEntryX
					&& breacher.getY() >= roofPos.getY() - 0.25D;
			if (onRoof) {
				if (roofEntryAt[0] < 0L) { roofEntryAt[0] = now; }
			} else {
				roofEntryAt[0] = -1L;
			}
			if (roofEntryAt[0] >= 0L && now >= roofEntryAt[0] + 40L) {
				context.assertTrue(firstBridgeAt[0] >= 0L && stagingAt[0] >= 0L && pillarAt[0] >= 0L,
						"tower must traverse actual bridge/staging/pillar before roof entry: " + state);
				int supports = assertMixedRoofAccess(context);
				context.assertTrue(supports >= 7 && supports <= 10
								|| hoppedLastMixedRoofGapCell(context, breacher, supports),
						"tower must follow the bounded legal mixed-roof route, supports=" + supports);
				context.assertEquals(breacher.getBuildBlocksAvailable(), initialBudget - supports,
						"each actual tower support must consume one budget unit");
				cleanup.run();
				context.complete();
				return;
			}
			if (now == 4000L) {
				context.throwGameTestException(boundedDiagnostic("tower OVERHANG first missing checkpoint: "
						+ (firstBridgeAt[0] < 0L ? "bridge" : stagingAt[0] < 0L ? "post-bridge staging"
								: pillarAt[0] < 0L ? "pillar admission" : "pillar/roof entry")
						+ " targetAcquiredAt=" + roofMoveAt[0] + " bridgeAt=" + firstBridgeAt[0]
						+ " stagingAt=" + stagingAt[0] + " pillarAt=" + pillarAt[0]
						+ " roofAt=" + roofEntryAt[0] + " bridgeBlocks=" + bridges
						+ " mob=" + breacher.getPos() + " velocity=" + breacher.getVelocity()
						+ " ground=" + breacher.isOnGround() + " collision=" + breacher.horizontalCollision
						+ " navIdle=" + breacher.getNavigation().isIdle()
						+ " budget=" + breacher.getBuildBlocksAvailable() + "/" + initialBudget
						+ " supports=" + mixedRoofSupportSummary(context) + " state=" + state));
			}
			} catch (Throwable failure) {
				cleanup.run();
				throw failure;
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "saved_irregular_tower", tickLimit = 3200, required = true)
	public void namedCrewFindsAnExteriorRoutePastTheSavedTowerOverhang(TestContext context) {
		// This is the post-video New World (53) block mask translated by (+6,+24,+79).
		// The original clip's mob and target positions cannot be recovered; this
		// exercises the independently verifiable overhang/rim and supported approach.
		prepareSavedIrregularTowerArena(context);
		BlockPos initialPlayerPos = context.getAbsolutePos(new BlockPos(8, 6, 14));
		BlockPos roofPlayerPos = context.getAbsolutePos(new BlockPos(8, 7, 9));
		BlockPos initialMobPos = context.getAbsolutePos(new BlockPos(8, 6, 15));
		context.assertTrue(context.getBlockState(new BlockPos(8, 5, 14)).isOf(Blocks.COBBLESTONE),
				"the final approach has an actual supported cobblestone staging block");
		context.assertTrue(context.getBlockState(new BlockPos(8, 6, 9)).isOf(Blocks.OAK_PLANKS),
				"the player's interior roof position has a real solid floor");
		context.assertTrue(context.getBlockState(new BlockPos(8, 8, 12)).isOf(Blocks.OAK_PLANKS),
				"the south rim cannot be crossed at its current height");
		for (int y = 6; y <= 11; y++) {
			context.assertTrue(context.getBlockState(new BlockPos(8, y, 14)).isAir(),
					"the exterior staging shaft must have real, loaded headroom at y=" + y);
		}

		var client = ConnectedClientData.createDefault(
				new GameProfile(UUID.randomUUID(), "saved-tower-survival-target"), false);
		ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(),
				client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(initialPlayerPos.getX() + 0.5D, initialPlayerPos.getY(),
				initialPlayerPos.getZ() + 0.5D, 0.0F, 0.0F);
		player.setInvulnerable(true);
		context.assertTrue(context.getWorld().getPlayers().contains(player),
				"the tower player must be registered with the real player manager");

		NamedCrewCrossedEntity actor = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(8, 6, 15));
		keepPursuitChunksEntityTicking(context, initialMobPos, roofPlayerPos);
		actor.setPersistent();
		actor.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.BREACHER);
		actor.refreshBuildBlockBudget();
		int initialBudget = actor.getBuildBlocksAvailable();
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			context.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			actor.discard();
		};
		long[] acquiredAt = {-1L};
		long[] roofSince = {-1L};
		int originalCobblestone = countSavedIrregularTowerCobble(context);
		context.runAtEveryTick(() -> {
			try {
				long now = context.getTick();
				String state = actor.getTerrainDebugSummary();
				context.assertTrue(actor.isAlive(), "saved-tower actor must survive the approach: " + state);
				if (acquiredAt[0] < 0L) {
					if (actor.getTarget() == player) {
						context.assertTrue(actor.canSee(player), "the actor must first see its actual Survival target");
						player.refreshPositionAndAngles(roofPlayerPos.getX() + 0.5D, roofPlayerPos.getY(),
								roofPlayerPos.getZ() + 0.5D, 0.0F, 0.0F);
						acquiredAt[0] = now;
					} else if (now >= 120L) {
						context.throwGameTestException("saved tower natural target was never acquired: " + state);
					}
					return;
				}
				context.assertTrue(actor.getTarget() == player,
						"saved tower must retain its exact Survival player: tick=" + now + " pos="
								+ actor.getPos() + " state=" + state);
				context.assertTrue(!actor.getTraversalGoal().hasArrived()
						|| CrossedNavigationHelper.isReadyForMelee(actor, player),
						"standing under a solid roof cannot count as reaching its interior: " + state);
					BlockPos feet = actor.getBlockPos();
					boolean onRoof = actor.getY() >= roofPlayerPos.getY() - 0.25D
						&& actor.getY() < roofPlayerPos.getY() + 0.75D
						&& feet.getX() >= context.getAbsolutePos(new BlockPos(5, 7, 9)).getX()
						&& feet.getX() <= context.getAbsolutePos(new BlockPos(10, 7, 9)).getX()
						&& feet.getZ() >= context.getAbsolutePos(new BlockPos(8, 7, 6)).getZ()
						&& feet.getZ() <= context.getAbsolutePos(new BlockPos(8, 7, 11)).getZ()
						&& context.getWorld().getBlockState(feet.down()).isOf(Blocks.OAK_PLANKS);
				if (onRoof) {
					if (roofSince[0] < 0L) { roofSince[0] = now; }
				} else {
					roofSince[0] = -1L;
				}
				if (roofSince[0] >= 0L && now >= roofSince[0] + 20L) {
					context.assertTrue(countSavedIrregularTowerCobble(context) > originalCobblestone,
							"the exterior route must construct a real new support beyond the saved approach");
					context.assertTrue(actor.getBuildBlocksAvailable() < initialBudget,
							"every new support must debit the real construction budget");
					cleanup.run();
					context.complete();
					return;
				}
				if (now == 3000L) {
					context.throwGameTestException(boundedDiagnostic("saved tower first missing roof entry: mob="
							+ actor.getPos() + " player=" + player.getPos() + " grounded=" + actor.isOnGround()
							+ " collision=" + actor.horizontalCollision + " navigationIdle=" + actor.getNavigation().isIdle()
							+ " supports=" + countSavedIrregularTowerCobble(context)
							+ " budget=" + actor.getBuildBlocksAvailable() + " state=" + state));
				}
			} catch (Throwable failure) {
				cleanup.run();
				throw failure;
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "saved_tower_pillar_handoff", tickLimit = 3200, required = true)
	public void savedTowerTwoPillarHandoffDoesNotThrowAwayEarnedHeight(TestContext context) {
		// Clean 2026-09-23 live attempt translated by (+6,+24,+79). Isolate
		// the proven handoff from target acquisition: the roof player is already
		// the stable target and the actor begins at the live pre-pillar planner
		// checkpoint (4,-22,-70) -> (10,2,9). Traversal/planner/executor remain real.
		prepareLiveCleanTowerArena(context);
		BlockPos roofPlayerPos = context.getAbsolutePos(new BlockPos(9, 7, 9));
		BlockPos mobPos = context.getAbsolutePos(new BlockPos(10, 2, 9));
		context.assertTrue(context.getBlockState(new BlockPos(10, 1, 9)).isOf(Blocks.GRASS_BLOCK),
				"live tower handoff must begin on surrounding ground");
		context.assertTrue(context.getBlockState(new BlockPos(9, 6, 9)).isOf(Blocks.OAK_WOOD),
				"live target position must retain the solid tower roof");
		context.assertEquals(countSavedIrregularTowerCobble(context), 0,
				"clean live tower fixture must not inherit the older saved cobblestone approach");

		var client = ConnectedClientData.createDefault(
				new GameProfile(UUID.randomUUID(), "saved-tower-pillar-handoff-target"), false);
		ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(),
				client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(roofPlayerPos.getX() + 0.5D, roofPlayerPos.getY(),
				roofPlayerPos.getZ() + 0.5D, 0.0F, 0.0F);
		player.setInvulnerable(true);

		NamedCrewCrossedEntity actor = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 2, 9));
		keepPursuitChunksEntityTicking(context, mobPos, roofPlayerPos);
		actor.setPersistent();
		actor.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.BREACHER);
		actor.refreshBuildBlockBudget();
		actor.setTarget(player);
		int initialBudget = actor.getBuildBlocksAvailable();
		int originalCobble = countSavedIrregularTowerCobble(context);
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			context.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			actor.discard();
		};

			double[] highestEarnedY = {Double.NEGATIVE_INFINITY};
			String[] highestState = {null};
			long[] roofSince = {-1L};
			int[] lastLoggedCobble = {0};
			boolean[] targetShifted = {false};

		context.runAtEveryTick(() -> {
			try {
					long now = context.getTick();
					String state = actor.getTerrainDebugSummary();
					context.assertTrue(actor.isAlive(), "saved-tower handoff actor must stay alive: " + state);
					context.assertTrue(actor.getTarget() == player,
							"saved-tower handoff must retain the same Survival player: " + state);
					BlockPos feet = actor.getBlockPos();
					int newCobble = countSavedIrregularTowerCobble(context) - originalCobble;
					if (newCobble != lastLoggedCobble[0]) {
						lastLoggedCobble[0] = newCobble;
						CrossedNomad.LOGGER.info("[SavedTowerHandoffProbe] tick={} mob={} supports={} localCobble={} state={}",
								now, actor.getPos(), newCobble, savedIrregularTowerCobblePositions(context), state);
					}
				boolean groundedOnNewCobble = actor.isOnGround()
						&& context.getWorld().getBlockState(feet.down()).isOf(Blocks.COBBLESTONE)
						&& newCobble >= 1;
					if (groundedOnNewCobble && actor.getY() > highestEarnedY[0]) {
						highestEarnedY[0] = actor.getY();
						highestState[0] = "tick=" + now + " pos=" + actor.getPos() + " supports=" + newCobble + " " + state;
					}
					if (!targetShifted[0] && newCobble >= 2 && groundedOnNewCobble) {
						BlockPos shiftedTarget = roofPlayerPos.west();
						context.assertTrue(context.getWorld().getBlockState(shiftedTarget.down()).isOf(Blocks.OAK_WOOD),
								"moving-target handoff must keep the player on the same solid roof");
						player.refreshPositionAndAngles(shiftedTarget.getX() + 0.5D, shiftedTarget.getY(),
								shiftedTarget.getZ() + 0.5D, 0.0F, 0.0F);
						targetShifted[0] = true;
					}
				if (newCobble >= 2 && highestEarnedY[0] > Double.NEGATIVE_INFINITY
						&& actor.isOnGround() && actor.getY() < highestEarnedY[0] - 1.5D) {
					context.throwGameTestException(boundedDiagnostic(
							"FIRST WRONG TRANSITION: saved-tower actor abandoned two-pillar earned height:"
									+ " highest=[" + highestState[0] + "]"
									+ " descendedAt=" + now + " pos=" + actor.getPos()
									+ " player=" + player.getPos()
									+ " supports=" + newCobble
									+ " budget=" + actor.getBuildBlocksAvailable() + "/" + initialBudget
									+ " state=" + state));
				}

					boolean onRoof = actor.isOnGround()
							&& actor.getY() >= roofPlayerPos.getY() - 0.25D
							&& actor.getY() < roofPlayerPos.getY() + 0.75D
							&& context.getWorld().getBlockState(feet.down()).isOf(Blocks.OAK_WOOD);
				if (onRoof) {
					if (roofSince[0] < 0L) { roofSince[0] = now; }
				} else {
					roofSince[0] = -1L;
				}
					if (roofSince[0] >= 0L && now >= roofSince[0] + 20L) {
						context.assertTrue(newCobble >= 2, "handoff fixture must exercise at least two real supports");
						context.assertTrue(targetShifted[0],
								"handoff fixture must move the same player after the committed two-pillar climb");
						cleanup.run();
					context.complete();
					return;
				}
				if (now == 3000L) {
					context.throwGameTestException(boundedDiagnostic("saved-tower handoff never reached roof: mob="
							+ actor.getPos() + " player=" + player.getPos()
							+ " highest=" + highestEarnedY[0]
							+ " supports=" + newCobble + " state=" + state));
				}
			} catch (Throwable failure) {
				cleanup.run();
				throw failure;
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "open_deck_pillar_retention", tickLimit = 3200, required = true)
	public void namedCrewKeepsItsExteriorPillarBelowADeepOpenDeck(TestContext context) {
		// The elevated player stands several blocks in from the edge of a protected
		// deck whose underside is open, walkable ground. Walking beneath the player is
		// never access; only an exterior pillar reaches the deck. Once a real pillar
		// support lifts the actor, a vanilla partial back to the ground below the deck
		// is lost progress, not a useful route. Never inject a target, plan or support.
		prepareOpenDeckArena(context);
		BlockPos visiblePos = context.getAbsolutePos(new BlockPos(5, FEET_Y, 7));
		BlockPos deckPlayerPos = context.getAbsolutePos(new BlockPos(11, OPEN_DECK_FEET_Y, 7));
		BlockPos mobPos = context.getAbsolutePos(new BlockPos(2, FEET_Y, 7));
		var client = ConnectedClientData.createDefault(
				new GameProfile(UUID.randomUUID(), "open-deck-survival-target"), false);
		ServerPlayerEntity player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(),
				client.gameProfile(), client.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(visiblePos.getX() + 0.5D, visiblePos.getY(),
				visiblePos.getZ() + 0.5D, 0.0F, 0.0F);
		player.setInvulnerable(true);
		context.assertTrue(context.getWorld().getPlayers().contains(player),
				"the open-deck player must be registered with the real player manager");

		NamedCrewCrossedEntity actor = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos(2, FEET_Y, 7));
		keepPursuitChunksEntityTicking(context, mobPos, deckPlayerPos);
		actor.setPersistent();
		actor.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.BREACHER);
		actor.refreshBuildBlockBudget();
		int initialBudget = actor.getBuildBlocksAvailable();
		boolean[] cleaned = {false};
		Runnable cleanup = () -> {
			if (cleaned[0]) { return; }
			cleaned[0] = true;
			context.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			actor.discard();
		};
		double groundFeetY = visiblePos.getY();
		double deckFeetY = deckPlayerPos.getY();
		long[] acquiredAt = {-1L};
		long[] risenAt = {-1L};
		long[] deckSince = {-1L};
		String[] risenState = {null};
		context.runAtEveryTick(() -> {
			try {
				long now = context.getTick();
				String state = actor.getTerrainDebugSummary();
				context.assertTrue(actor.isAlive(), "open-deck actor must survive: " + state);
				if (acquiredAt[0] < 0L) {
					if (actor.getTarget() == player) {
						context.assertTrue(actor.canSee(player), "the actor must first see its Survival target");
						context.assertEquals(countOpenDeckCobble(context), 0,
								"no construction may precede natural player acquisition");
						player.refreshPositionAndAngles(deckPlayerPos.getX() + 0.5D, deckPlayerPos.getY(),
								deckPlayerPos.getZ() + 0.5D, 0.0F, 0.0F);
						acquiredAt[0] = now;
					} else if (now >= 120L) {
						context.throwGameTestException("open-deck target was never acquired: " + state);
					}
					return;
				}
				context.assertTrue(actor.getTarget() == player,
						"open deck must retain its exact Survival player: tick=" + now + " pos="
								+ actor.getPos() + " state=" + state);
				context.assertTrue(!actor.getTraversalGoal().hasArrived()
						|| CrossedNavigationHelper.isReadyForMelee(actor, player),
						"standing beneath the deck cannot count as reaching the player: " + state);

				BlockPos feet = actor.getBlockPos();
				boolean onPillar = actor.isOnGround() && actor.getY() >= groundFeetY + 0.9D
						&& actor.getY() < deckFeetY - 0.25D
						&& context.getWorld().getBlockState(feet.down()).isOf(Blocks.COBBLESTONE);
				if (onPillar && risenAt[0] < 0L) {
					risenAt[0] = now;
					risenState[0] = "pos=" + actor.getPos() + " " + state;
				}
				if (risenAt[0] >= 0L && actor.isOnGround() && actor.getY() < groundFeetY + 0.1D) {
					context.throwGameTestException(boundedDiagnostic(
							"FIRST WRONG TRANSITION: actor abandoned its exterior pillar for the ground below the deck:"
									+ " risenAt=" + risenAt[0] + " risen=[" + risenState[0] + "]"
									+ " descendedAt=" + now + " pos=" + actor.getPos()
									+ " supports=" + countOpenDeckCobble(context)
									+ " budget=" + actor.getBuildBlocksAvailable() + "/" + initialBudget
									+ " state=" + state));
				}

				boolean onDeck = actor.isOnGround() && actor.getY() >= deckFeetY - 0.25D
						&& context.getWorld().getBlockState(feet.down()).isOf(Blocks.OBSIDIAN);
				if (onDeck) {
					if (deckSince[0] < 0L) { deckSince[0] = now; }
				} else {
					deckSince[0] = -1L;
				}
				if (deckSince[0] >= 0L && now >= deckSince[0] + 20L) {
					int supports = countOpenDeckCobble(context);
					context.assertTrue(supports >= 1 && supports <= 6,
							"the deck must be reached by a bounded exterior pillar, supports=" + supports);
					context.assertEquals(actor.getBuildBlocksAvailable(), initialBudget - supports,
							"every actual support must debit exactly one build-budget unit");
					cleanup.run();
					context.complete();
					return;
				}
				if (now == 3000L) {
					context.throwGameTestException(boundedDiagnostic("open deck first missing deck entry: mob="
							+ actor.getPos() + " player=" + player.getPos() + " risenAt=" + risenAt[0]
							+ " grounded=" + actor.isOnGround() + " supports=" + countOpenDeckCobble(context)
							+ " budget=" + actor.getBuildBlocksAvailable() + "/" + initialBudget
							+ " state=" + state));
				}
			} catch (Throwable failure) {
				cleanup.run();
				throw failure;
			}
		});
	}

	private static void prepareOpenDeckArena(TestContext context) {
		for (int x = 0; x <= 19; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= 15; y++) {
				for (int z = 0; z <= 14; z++) {
					boolean wall = x == 0 || x == 19 || z == 0 || z == 14;
					context.setBlockState(new BlockPos(x, y, z),
							wall || y < FLOOR_Y ? Blocks.BEDROCK : y == FLOOR_Y ? Blocks.STONE : Blocks.AIR);
				}
			}
		}
		// A protected 7x7 deck on four corner posts; its whole underside is walkable.
		for (int x = 8; x <= 14; x++) {
			for (int z = 4; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, OPEN_DECK_TOP_Y, z), Blocks.OBSIDIAN);
			}
		}
		for (int x : new int[]{8, 14}) {
			for (int z : new int[]{4, 10}) {
				for (int y = FEET_Y; y < OPEN_DECK_TOP_Y; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.OBSIDIAN);
				}
			}
		}
	}

	private static int countOpenDeckCobble(TestContext context) {
		int count = 0;
		for (int x = 1; x <= 18; x++) {
			for (int y = FEET_Y; y <= 15; y++) {
				for (int z = 1; z <= 13; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) { count++; }
				}
			}
		}
		return count;
	}

	private static void prepareSavedIrregularTowerArena(TestContext context) {
		for (int x = 3; x <= 12; x++) {
			for (int y = 0; y <= 15; y++) {
				for (int z = 2; z <= 15; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int y : new int[]{2, 4}) {
			for (int x = 6; x <= 9; x++) {
				for (int z = 7; z <= 10; z++) {
					if (x == 6 || x == 9 || z == 7 || z == 10) {
						context.setBlockState(new BlockPos(x, y, z), Blocks.OAK_PLANKS);
					}
				}
			}
		}
		for (int x = 5; x <= 10; x++) {
			for (int z = 6; z <= 11; z++) {
				context.setBlockState(new BlockPos(x, 6, z), Blocks.OAK_PLANKS);
			}
		}
		for (int y : new int[]{7, 8}) {
			for (int x = 4; x <= 11; x++) {
				for (int z = 5; z <= 12; z++) {
					if (x == 4 || x == 11 || z == 5 || z == 12) {
						if (y == 7 && z == 12 && x == 7) { continue; }
						context.setBlockState(new BlockPos(x, y, z), Blocks.OAK_PLANKS);
					}
				}
			}
		}
		for (BlockPos support : List.of(new BlockPos(8, 2, 11), new BlockPos(8, 3, 12),
				new BlockPos(8, 4, 12), new BlockPos(8, 4, 13), new BlockPos(8, 5, 14))) {
			context.setBlockState(support, Blocks.COBBLESTONE);
		}
		context.setBlockState(new BlockPos(8, 5, 15), Blocks.STONE);
	}

	private static void prepareLiveCleanTowerArena(TestContext context) {
		// Exact clean 2026-09-23 live shell translated by (+6,+24,+79).
		// Rebuild from air rather than inheriting the older post-video snapshot:
		// that snapshot's south roof/rim is shifted one block and contains an
		// opening that did not exist in the clean tagged run.
		for (int x = 1; x <= 30; x++) {
			for (int y = 0; y <= 15; y++) {
				for (int z = 1; z <= 14; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		// The live save is broad ordinary ground around the tower. Preserve that
		// planner choice space instead of giving the test a narrow island.
		for (int x = 1; x <= 30; x++) {
			for (int z = 1; z <= 14; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
			}
		}
		// Lower two oak rings: world y=-22/-20, x=0..3, z=-72..-69.
		for (int y : new int[]{2, 4}) {
			for (int x = 6; x <= 9; x++) {
				for (int z = 7; z <= 10; z++) {
					if (x == 6 || x == 9 || z == 7 || z == 10) {
						context.setBlockState(new BlockPos(x, y, z), Blocks.OAK_WOOD);
					}
				}
			}
		}
		// Solid overhang: world y=-18, x=-1..4, z=-73..-69.
		for (int x = 5; x <= 10; x++) {
			for (int z = 6; z <= 10; z++) {
				context.setBlockState(new BlockPos(x, 6, z), Blocks.OAK_WOOD);
			}
		}
		// Upper closed rim at world y=-17/-16. The clean live trace later breaks
		// relative (9,8,11), so the south rim must occupy z=11 here.
		for (int y : new int[]{7, 8}) {
			for (int x = 5; x <= 10; x++) {
				context.setBlockState(new BlockPos(x, y, 5), Blocks.OAK_WOOD);
				context.setBlockState(new BlockPos(x, y, 11), Blocks.OAK_WOOD);
			}
			for (int z = 6; z <= 10; z++) {
				context.setBlockState(new BlockPos(4, y, z), Blocks.OAK_WOOD);
				context.setBlockState(new BlockPos(11, y, z), Blocks.OAK_WOOD);
			}
		}
	}

	private static int countSavedIrregularTowerCobble(TestContext context) {
		int count = 0;
		for (int x = 3; x <= 12; x++) {
			for (int y = 0; y <= 15; y++) {
				for (int z = 2; z <= 15; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) { count++; }
				}
			}
		}
		return count;
	}

	private static List<BlockPos> savedIrregularTowerCobblePositions(TestContext context) {
		List<BlockPos> positions = new ArrayList<>();
		for (int x = 3; x <= 12; x++) {
			for (int y = 0; y <= 15; y++) {
				for (int z = 2; z <= 15; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(new BlockPos(x, y, z));
					}
				}
			}
		}
		return positions;
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "bridge_breach_composition", tickLimit = 3200)
	public void hunterBridgesThenMinesOnlyRequiredWallOpening(TestContext context) {
		prepareBridgeBreachArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(13, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBridge = {false};
		boolean[] sawBreak = {false};
		long[] stableBeyondWallSince = {-1L};
		double beyondWallX = context.getAbsolutePos(new BlockPos(11, FEET_Y, 2)).getX() - 0.1D;
		double safeRouteY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getY();

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			sawBridge[0] |= terrain.startsWith("terrain PLACE_BRIDGE");
			sawBreak[0] |= terrain.startsWith("terrain BREAK");
			context.assertTrue(hunter.isAlive(), "bridge-breach Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"bridge-breach composition must retain the exact live target");
			if (hunter.getY() < safeRouteY - 0.75D) {
				context.throwGameTestException("bridge-breach Hunter left the verified route: pos="
						+ hunter.getPos()
						+ " bridge=" + bridgeBreachCobblestoneSummary(context)
						+ " wall=" + bridgeBreachWallSummary(context)
						+ " terrain=" + terrain);
			}

			if (hunter.getX() >= beyondWallX) {
				if (stableBeyondWallSince[0] < 0L) {
					stableBeyondWallSince[0] = context.getTick();
				}
			} else {
				stableBeyondWallSince[0] = -1L;
			}

			if (stableBeyondWallSince[0] >= 0L
					&& context.getTick() >= stableBeyondWallSince[0] + 40L) {
				context.assertTrue(sawBridge[0],
						"the composite fixture must execute PLACE_BRIDGE before the wall");
				context.assertTrue(sawBreak[0],
						"the composite fixture must execute BREAK after crossing");
				int bridgeBlocks = assertBridgeBreachResult(context);
				context.assertEquals(bridgeBlocks, 4,
						"bridge-to-breach composition must use the exact four gap supports");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - bridgeBlocks,
						"only bridge supports may consume construction budget");
				context.complete();
			}

			if (context.getTick() == 3000L) {
				context.throwGameTestException(boundedDiagnostic("bridge-breach composition stalled: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " target=" + (hunter.getTarget() == target)
						+ " sawBridge=" + sawBridge[0]
						+ " sawBreak=" + sawBreak[0]
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " bridge=" + bridgeBreachCobblestoneSummary(context)
						+ " wall=" + bridgeBreachWallSummary(context)
						+ " terrain=" + terrain));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_loss", tickLimit = 1200)
	public void targetRemovalCancelsQueuedBridgeActions(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int[] blocksWhenTargetRemoved = {-1};
		long[] removalTick = {-1L};

		context.runAtEveryTick(() -> {
			int bridgeBlocks = countBridgeBlocks(context);
			if (blocksWhenTargetRemoved[0] < 0 && bridgeBlocks > 0) {
				blocksWhenTargetRemoved[0] = bridgeBlocks;
				removalTick[0] = context.getTick();
				target.discard();
			}

			if (removalTick[0] >= 0L && context.getTick() >= removalTick[0] + 120L) {
				context.assertTrue(hunter.isAlive(), "the pursuing Hunter must remain alive after target removal");
				context.assertEquals(
						bridgeBlocks,
						blocksWhenTargetRemoved[0],
						"target removal must cancel every queued bridge continuation");
				context.complete();
			}
			if (context.getTick() == 1000L && removalTick[0] < 0L) {
				context.throwGameTestException("target-removal bridge never started: hunter="
						+ hunter.getBlockPos().toShortString()
						+ " alive=" + hunter.isAlive()
						+ " target=" + (hunter.getTarget() == target)
						+ " targetAlive=" + target.isAlive()
						+ " terrain=" + hunter.getTerrainDebugSummary()
						+ "; bridge=" + bridgeBlocks);
			}
		});
	}

	// Shared live-target validity now cancels the legacy bridge and releases its route.
	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_dimension_change", tickLimit = 1400)
	public void targetDimensionChangeCancelsUncommittedBridgeAndReleasesRoute(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		BlockPos originalObjective = target.getBlockPos().toImmutable();
		UUID targetId = target.getUuid();
		int initialBudget = hunter.getBuildBlocksAvailable();
		VillagerEntity[] transferredTarget = {null};
		long[] transferredAt = {-1L};

		context.runAtEveryTick(() -> {
			try {
				String terrain = hunter.getTerrainDebugSummary();
				int bridgeBlocks = countBridgeBlocks(context);
				if (transferredAt[0] < 0L
						&& bridgeBlocks == 0
						&& terrain.startsWith("terrain PLACE_BRIDGE/WINDUP")) {
					ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
					context.assertTrue(nether != null, "the dedicated GameTest server must expose the Nether");
					transferredTarget[0] = (VillagerEntity) target.teleportTo(new TeleportTarget(
							nether,
							new Vec3d(0.5D, 80.0D, 0.5D),
							Vec3d.ZERO,
							target.getYaw(),
							target.getPitch(),
							TeleportTarget.NO_OP));
					context.assertTrue(transferredTarget[0] != null,
							"the target must complete its server-authoritative dimension transfer");
					context.assertTrue(transferredTarget[0].getWorld() == nether,
							"the transferred target must exist only in the destination dimension");
					transferredAt[0] = context.getTick();
				}

				if (transferredAt[0] >= 0L) {
					context.assertTrue(hunter.isAlive(), "dimension-change cancellation must preserve the Hunter");
					context.assertTrue(hunter.getWorld() == context.getWorld(),
							"the Hunter must never follow a target between dimensions by teleporting");
					context.assertEquals(bridgeBlocks, 0,
							"a target dimension change must cancel an uncommitted bridge before placement");
					context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
							"dimension-change cancellation must not spend construction budget");

					if (context.getTick() >= transferredAt[0] + 120L) {
						context.assertTrue(hunter.getTarget() == null,
								"the Hunter must abandon a target that no longer exists in its dimension");
						String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								hunter,
								originalObjective,
								targetId);
						context.assertTrue(!route.contains("self:"),
								"dimension-change cancellation must release the obsolete construction route: " + route);
						transferredTarget[0].discard();
						context.complete();
					}
				}

				if (context.getTick() == 1200L && transferredAt[0] < 0L) {
					context.throwGameTestException("target-dimension fixture never observed bridge windup: hunter="
							+ hunter.getPos()
							+ " target=" + target.getPos()
							+ " bridge=" + bridgeBlocks
							+ " terrain=" + terrain);
				}
				} catch (RuntimeException | Error failure) {
				if (transferredTarget[0] != null && !transferredTarget[0].isRemoved()) {
					transferredTarget[0].discard();
				}
				throw failure;
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_spectator_change", tickLimit = 1400)
	public void playerEnteringSpectatorCancelsUncommittedBridgeAndReleasesRoute(TestContext context) {
		runPlayerInvalidationDuringBridgeWindup(context, PlayerInvalidation.SPECTATOR);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_creative_change", tickLimit = 1400)
	public void playerEnteringCreativeCancelsUncommittedBridgeAndReleasesRoute(TestContext context) {
		runPlayerInvalidationDuringBridgeWindup(context, PlayerInvalidation.CREATIVE);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_player_death", tickLimit = 1400)
	public void playerDeathCancelsUncommittedBridgeAndReleasesRoute(TestContext context) {
		runPlayerInvalidationDuringBridgeWindup(context, PlayerInvalidation.DEATH);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "target_player_removal", tickLimit = 1400)
	public void playerRemovalCancelsUncommittedBridgeAndReleasesRoute(TestContext context) {
		runPlayerInvalidationDuringBridgeWindup(context, PlayerInvalidation.REMOVAL);
	}

	private static void runPlayerInvalidationDuringBridgeWindup(
			TestContext context,
			PlayerInvalidation invalidation) {
		prepareBridgeArena(context);
		BlockPos targetPos = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2));
		MutableTestPlayer target = new MutableTestPlayer(
				context.getWorld(),
				targetPos,
				new GameProfile(UUID.randomUUID(), "terrain-" + invalidation.id + "-target"));
		target.refreshPositionAndAngles(
				targetPos.getX() + 0.5D,
				targetPos.getY(),
				targetPos.getZ() + 0.5D,
				target.getYaw(),
				target.getPitch());
		target.setInvulnerable(true);
		context.assertTrue(context.getWorld().spawnEntity(target),
				"the mutable survival player must enter the authoritative test world");
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		UUID targetId = target.getUuid();
		int initialBudget = hunter.getBuildBlocksAvailable();
		long[] invalidatedAt = {-1L};

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			int bridgeBlocks = countBridgeBlocks(context);
			if (invalidatedAt[0] < 0L
					&& bridgeBlocks == 0
					&& terrain.startsWith("terrain PLACE_BRIDGE/WINDUP")) {
				invalidation.apply(target);
				context.assertTrue(invalidation.isInvalid(target),
						"the player target must become invalid after " + invalidation.description);
				invalidatedAt[0] = context.getTick();
			}

			if (invalidatedAt[0] >= 0L) {
				context.assertTrue(hunter.isAlive(), invalidation.description + " cancellation must preserve the Hunter");
				context.assertEquals(bridgeBlocks, 0,
						invalidation.description + " must cancel the uncommitted bridge before placement");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
						invalidation.description + " cancellation must not spend construction budget");

				if (context.getTick() >= invalidatedAt[0] + 120L) {
					context.assertTrue(hunter.getTarget() == null,
							"the Hunter must abandon a player after " + invalidation.description);
					String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
							hunter,
							targetPos,
							targetId);
					context.assertTrue(!route.contains("self:"),
							invalidation.description + " cancellation must release the obsolete route: " + route);
					if (!target.isRemoved()) {
						target.discard();
					}
					context.complete();
				}
			}

			if (context.getTick() == 1200L && invalidatedAt[0] < 0L) {
				if (!target.isRemoved()) {
					target.discard();
				}
				context.throwGameTestException(invalidation.id + " fixture never observed bridge windup: hunter="
						+ hunter.getPos()
						+ " target=" + target.getPos()
						+ " bridge=" + bridgeBlocks
						+ " terrain=" + terrain);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "moving_target_replan", tickLimit = 1400)
	public void liveTargetRelocationCancelsUncommittedBridgeWindup(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] relocated = {false};
		long[] relocatedAt = {-1L};

		context.runAtEveryTick(() -> {
			String terrain = hunter.getTerrainDebugSummary();
			int bridgeBlocks = countBridgeBlocks(context);
			if (!relocated[0]
					&& bridgeBlocks == 0
					&& terrain.startsWith("terrain PLACE_BRIDGE/WINDUP")) {
				BlockPos destination = context.getAbsolutePos(new BlockPos(1, FEET_Y, 3));
				target.refreshPositionAndAngles(
						destination.getX() + 0.5D,
						destination.getY(),
						destination.getZ() + 0.5D,
						target.getYaw(),
						target.getPitch());
				target.setVelocity(0.0D, 0.0D, 0.0D);
				relocated[0] = true;
				relocatedAt[0] = context.getTick();
			}

			if (relocated[0]) {
				context.assertTrue(target.isAlive(), "the relocated target must remain valid");
				context.assertTrue(hunter.getTarget() == target,
						"objective drift must replan pursuit without dropping the same live target");
				context.assertEquals(countBridgeBlocks(context), 0,
						"large live-target drift must cancel the uncommitted bridge before placement");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
						"canceling an uncommitted stale bridge must not spend construction budget");

				if (context.getTick() >= relocatedAt[0] + 120L) {
					context.assertTrue(hunter.squaredDistanceTo(target) <= 6.25D,
							"the Hunter must hand back to ordinary pursuit of the newly reachable target");
					context.complete();
				}
			}

			if (context.getTick() == 1200L && !relocated[0]) {
				context.throwGameTestException("moving-target fixture never observed bridge windup: pos="
						+ hunter.getPos()
						+ " target=" + target.getPos()
						+ " bridge=" + bridgeBlocks
						+ " terrain=" + terrain);
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "moving_target_break", tickLimit = 1800)
	public void liveTargetRelocationFinishesOnlyTheCommittedBreak(TestContext context) {
		prepareDynamicBreachArena(context);
		insertDynamicBreachWall(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] relocated = {false};
		long[] firstCommittedBreakAt = {-1L};

			context.runAtEveryTick(() -> {
				String terrain = hunter.getTerrainDebugSummary();
				int openingCells = countDynamicBreachOpeningCells(context);
				if (!relocated[0] && openingCells == 1) {
					firstCommittedBreakAt[0] = context.getTick();
					BlockPos destination = context.getAbsolutePos(new BlockPos(2, FEET_Y, 1));
					target.refreshPositionAndAngles(
							destination.getX() + 0.5D,
						destination.getY(),
						destination.getZ() + 0.5D,
						target.getYaw(),
						target.getPitch());
				target.setVelocity(0.0D, 0.0D, 0.0D);
				relocated[0] = true;
			}

			if (relocated[0]) {
				context.assertTrue(hunter.isAlive(), "moving-target break Hunter must remain alive");
					context.assertTrue(target.isAlive(), "the relocated break target must remain valid");
					context.assertTrue(hunter.getTarget() == target,
							"committed break completion must not drop the same live target");
					context.assertEquals(openingCells, 1,
							"after the first irreversible break, target drift must never authorize a stale second break");
					context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
							"stale-break replanning must not consume construction budget");
					context.assertEquals(countDynamicBreachCobblestone(context), 0,
						"stale-break replanning must not create fallback construction");
				context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 2, 2)).isOf(Blocks.DIRT),
						"objective drift must preserve unnecessary wall overburden");

					if (firstCommittedBreakAt[0] >= 0L
							&& context.getTick() >= firstCommittedBreakAt[0] + 120L) {
					context.assertEquals(countDynamicBreachOpeningCells(context), 1,
							"only the locally committed break may finish after target relocation");
					context.assertTrue(hunter.squaredDistanceTo(target) <= 9.0D,
							"the Hunter must return to ordinary pursuit of the relocated target");
					context.complete();
				}
			}

			if (context.getTick() == 1600L) {
				context.throwGameTestException("moving-target break fixture stalled: relocated="
						+ relocated[0]
						+ " firstBreakAt=" + firstCommittedBreakAt[0]
						+ " openings=" + openingCells
						+ " wall=" + dynamicBreachWallSummary(context)
						+ " hunter=" + hunter.getPos()
						+ " target=" + target.getPos()
						+ " terrain=" + terrain);
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "contention",
			tickLimit = 2400)
	public void sixteenPartyHuntersSerializeOneNarrowBridge(TestContext context) {
		prepareContentionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3));
		UUID partyId = UUID.randomUUID();
		List<HunterCrossedEntity> hunters = new ArrayList<>(16);
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 4; z++) {
				hunters.add(spawnHunter(context, new BlockPos(x, FEET_Y, z), target, partyId));
			}
		}
		boolean[] crossedExit = new boolean[hunters.size()];
		List<String> constructionHistory = new ArrayList<>();
		String[] previousCobblestone = {"[]"};
		String[] firstUnbuiltGapEntry = {null};
		Map<UUID, List<String>> edgeHistory = new HashMap<>();

		context.runAtEveryTick(() -> {
			updateCrossedExit(context, hunters, crossedExit);
			captureFirstUnbuiltContentionGapEntry(context, hunters, target, firstUnbuiltGapEntry, edgeHistory);
			String currentCobblestone = contentionCobblestonePositions(context);
			if (!currentCobblestone.equals(previousCobblestone[0])) {
				constructionHistory.add(context.getTick() + ":" + currentCobblestone);
				if (constructionHistory.size() > 8) {
					constructionHistory.removeFirst();
				}
				previousCobblestone[0] = currentCobblestone;
			}
			long reached = countTrue(crossedExit);
			if (reached == hunters.size()) {
				int bridgeBlocks = countContentionBridgeBlocks(context);
				context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
						"sixteen same-party Hunters must share one bounded three-to-five-support bridge, found "
								+ bridgeBlocks + bridgeBlockPositions(context));
				context.assertEquals(
						countContentionCobblestone(context),
						bridgeBlocks,
						"narrow-route contention must not create parallel bridges or escape pillars; cobblestone="
								+ contentionCobblestonePositions(context));
				context.complete();
			}

			if (context.getTick() == 2200L) {
				long tracked = hunters.stream().filter(hunter -> hunter.getTarget() == target).count();
				long attackReady = hunters.stream().filter(hunter -> hunter.isInAttackRange(target)
						&& hunter.getVisibilityCache().canSee(target)).count();
				String firstUnreached = firstNeverReached(hunters, crossedExit);
				context.throwGameTestException(boundedDiagnostic("16-Hunter contention stalled: reached="
						+ reached + "/" + hunters.size()
						+ " firstUnbuiltGapEntry=" + firstUnbuiltGapEntry[0]
						+ " tracked=" + tracked
						+ " attackReady=" + attackReady
						+ " target=" + target.getBlockPos().toShortString()
						+ " bridge=" + countContentionBridgeBlocks(context)
						+ bridgeBlockPositions(context)
						+ " cobblestone=" + countContentionCobblestone(context)
						+ contentionCobblestonePositions(context)
						+ " occupancy=" + summarizeContentionOccupancy(context, hunters)
						+ " yielding=" + hunters.stream().filter(HunterCrossedEntity::isCrowdPassageYielding).count()
						+ " constricted=" + hunters.stream()
								.filter(hunter -> hunter.isInConstrictedPassageToward(target)).count()
						+ " firstUnreached=" + firstUnreached
						+ " worker=" + summarizeTerrainWorker(hunters, target)
						+ " route=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								hunters.getFirst(), target.getBlockPos(), target.getUuid())
						+ " history=" + constructionHistory
						+ " actors=" + summarizeActors(hunters, target)));
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "exhausted_contention",
			tickLimit = 4600)
	public void sixteenExhaustedHuntersRetainOneRecoveringBridgeRoute(TestContext context) {
		prepareContentionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3));
		UUID partyId = UUID.randomUUID();
		List<HunterCrossedEntity> hunters = new ArrayList<>(16);
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 4; z++) {
				HunterCrossedEntity hunter = spawnHunter(
						context,
						new BlockPos(x, FEET_Y, z),
						target,
						partyId);
				int drained = 0;
				while (hunter.consumeBuildBlock()) {
					drained++;
				}
				context.assertEquals(drained, hunter.getMaxBuildBlocks(),
						"every contention actor must begin with its complete budget exhausted");
				context.assertEquals(hunter.getBuildBlocksAvailable(), 0,
						"every contention actor must begin at zero available supports");
				hunters.add(hunter);
			}
		}

		long startedAt = hunters.getFirst().getWorld().getTime();
		boolean[] crossedExit = new boolean[hunters.size()];
		List<Long> placementTimes = new ArrayList<>(5);
		List<String> constructionHistory = new ArrayList<>(10);
		List<String> placementEvidence = new ArrayList<>(5);
		String[] previousBudgets = hunters.stream()
				.map(HunterCrossedEntity::getBuildBlockBudgetDebugSummary).toArray(String[]::new);
		boolean[] previousSupports = new boolean[CONTENTION_GAP_END_X - CONTENTION_GAP_START_X + 1];
		String[] routeAtPreviousPlacement = {"none"};
		int[] previousBridgeCount = {0};
		String[] firstUnbuiltGapEntry = {null};
		Map<UUID, List<String>> edgeHistory = new HashMap<>();
		double safeRouteY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 3)).getY();

		context.runAtEveryTick(() -> {
			long elapsed = hunters.getFirst().getWorld().getTime() - startedAt;
			updateCrossedExit(context, hunters, crossedExit);
			captureFirstUnbuiltContentionGapEntry(context, hunters, target, firstUnbuiltGapEntry, edgeHistory);
			for (HunterCrossedEntity hunter : hunters) {
				context.assertTrue(hunter.isAlive(), "every exhausted contention Hunter must remain alive");
				context.assertTrue(hunter.getTarget() == target,
						"every exhausted contention Hunter must retain the exact target");
				if (hunter.getY() < safeRouteY - 0.75D) {
					context.throwGameTestException("exhausted contention Hunter left the verified route: elapsed="
							+ elapsed + " pos=" + hunter.getPos()
							+ " firstUnbuiltGapEntry=" + firstUnbuiltGapEntry[0]
							+ " bridge=" + countContentionBridgeBlocks(context)
							+ bridgeBlockPositions(context)
							+ " terrain=" + hunter.getTerrainDebugSummary());
				}
			}

			int bridgeBlocks = countContentionBridgeBlocks(context);
			if (bridgeBlocks > 0 && elapsed < 600L) {
				context.throwGameTestException("exhausted party placed before default recovery: elapsed="
						+ elapsed + " bridge=" + bridgeBlocks + bridgeBlockPositions(context));
			}
			if (bridgeBlocks != previousBridgeCount[0]) {
				context.assertEquals(bridgeBlocks, previousBridgeCount[0] + 1,
						"contention and recovery must commit only one shared-route support at a time");
				String newCell = "unknown";
				for (int x = CONTENTION_GAP_START_X; x <= CONTENTION_GAP_END_X; x++) {
					boolean occupied = context.getBlockState(new BlockPos(x, FLOOR_Y, 3)).isOf(Blocks.COBBLESTONE);
					if (occupied && !previousSupports[x - CONTENTION_GAP_START_X]) {
						newCell = new BlockPos(x, FLOOR_Y, 3).toShortString();
					}
					previousSupports[x - CONTENTION_GAP_START_X] = occupied;
				}
				long placementTick = hunters.getFirst().getWorld().getTime();
				List<String> consumers = new ArrayList<>(2);
				for (int index = 0; index < hunters.size(); index++) {
					HunterCrossedEntity hunter = hunters.get(index);
					String budget = hunter.getBuildBlockBudgetDebugSummary();
					if (budget.contains(" consumed=" + placementTick + " ")) {
						consumers.add("actor=" + index + " uuid=" + hunter.getUuid()
								+ " before={" + previousBudgets[index] + "} after={" + budget + "}"
								+ " route=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
										hunter, target.getBlockPos(), target.getUuid()));
					}
				}
				String routeNow = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
						hunters.getFirst(), target.getBlockPos(), target.getUuid());
				String evidence = "worldTick=" + placementTick + " elapsed=" + elapsed
						+ " cell=" + newCell + " consumers=" + consumers
						+ " routeAtPreviousPlacement=" + routeAtPreviousPlacement[0]
						+ " routeNow=" + routeNow;
				if (consumers.size() != 1) {
					evidence += " allBudgets=" + hunters.stream()
							.map(hunter -> hunter.getUuid() + ":" + hunter.getBuildBlockBudgetDebugSummary()).toList();
				}
				placementEvidence.add(evidence);
				CrossedNomad.LOGGER.info("[ExhaustedBridgePlacement] {}", evidence);
				routeAtPreviousPlacement[0] = routeNow;
				placementTimes.add(elapsed);
				constructionHistory.add(elapsed + ":" + contentionCobblestonePositions(context));
				previousBridgeCount[0] = bridgeBlocks;
			}
			for (int index = 0; index < hunters.size(); index++) {
				previousBudgets[index] = hunters.get(index).getBuildBlockBudgetDebugSummary();
			}

			if (countTrue(crossedExit) == hunters.size()) {
				context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
						"the exhausted party must finish one bounded three-to-five-support bridge");
				context.assertEquals(countContentionCobblestone(context), bridgeBlocks,
						"budget contention must not create parallel bridges or escape pillars");
				context.assertEquals(placementTimes.size(), bridgeBlocks,
						"every committed support must be observed exactly once");
				for (int index = 1; index < placementTimes.size(); index++) {
					long gap = placementTimes.get(index) - placementTimes.get(index - 1);
					if (gap < 580L) {
						CrossedNomad.LOGGER.error("[ExhaustedBridgeGap] gap={} previous={} current={}",
								gap, placementEvidence.get(index - 1), placementEvidence.get(index));
					}
					context.assertTrue(gap >= 580L,
							boundedDiagnostic("one elected builder must retain the route across paced budget recovery: gap="
									+ gap + " placements=" + placementTimes
									+ " previous=" + placementEvidence.get(index - 1)
									+ " current=" + placementEvidence.get(index)));
				}
				context.complete();
			}

			if (context.getTick() == 4400L) {
				context.throwGameTestException(boundedDiagnostic("16 exhausted Hunters stalled: reached="
						+ countTrue(crossedExit) + "/" + hunters.size()
						+ " firstUnbuiltGapEntry=" + firstUnbuiltGapEntry[0]
						+ " elapsed=" + elapsed
						+ " bridge=" + bridgeBlocks + bridgeBlockPositions(context)
						+ " cobblestone=" + countContentionCobblestone(context)
						+ contentionCobblestonePositions(context)
						+ " placements=" + placementTimes
						+ " history=" + constructionHistory
						+ " route=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								hunters.getFirst(), target.getBlockPos(), target.getUuid())
						+ " worker=" + summarizeTerrainWorker(hunters, target)
						+ " actors=" + summarizeActors(hunters, target)));
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "multi_party_contention",
			tickLimit = 2600)
	public void fourIndependentPartiesShareOneNarrowBridgeWithoutConstructionFights(TestContext context) {
		prepareContentionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3));
		List<UUID> partyIds = List.of(
				UUID.randomUUID(),
				UUID.randomUUID(),
				UUID.randomUUID(),
				UUID.randomUUID());
		List<HunterCrossedEntity> hunters = new ArrayList<>(16);
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 4; z++) {
				UUID partyId = partyIds.get(Math.floorMod(x + z, partyIds.size()));
				hunters.add(spawnHunter(context, new BlockPos(x, FEET_Y, z), target, partyId));
			}
		}
		int initialCombinedBudget = hunters.stream()
				.mapToInt(HunterCrossedEntity::getBuildBlocksAvailable)
				.sum();
		boolean[] crossedExit = new boolean[hunters.size()];
		List<String> constructionHistory = new ArrayList<>();
		String[] previousCobblestone = {"[]"};
		String[] firstUnbuiltGapEntry = {null};
		Map<UUID, List<String>> edgeHistory = new HashMap<>();
		double safeRouteY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 3)).getY();

		context.runAtEveryTick(() -> {
			updateCrossedExit(context, hunters, crossedExit);
			captureFirstUnbuiltContentionGapEntry(context, hunters, target, firstUnbuiltGapEntry, edgeHistory);
			for (int index = 0; index < hunters.size(); index++) {
				HunterCrossedEntity hunter = hunters.get(index);
				if (hunter.getY() < safeRouteY - 0.75D) {
					context.throwGameTestException(boundedDiagnostic("four-party Hunter left safe bridge: tick="
							+ context.getTick() + " actor=" + index + " uuid=" + hunter.getUuid()
							+ " pos=" + hunter.getPos() + " velocity=" + hunter.getVelocity()
							+ " firstGap=" + firstUnbuiltGapEntry[0]
							+ " bridge=" + bridgeBlockPositions(context)
							+ " cobblestone=" + contentionCobblestonePositions(context)
							+ " route=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								hunter, target.getBlockPos(), target.getUuid())
							+ " terrain=" + hunter.getTerrainDebugSummary()));
				}
			}
			String currentCobblestone = contentionCobblestonePositions(context);
			if (!currentCobblestone.equals(previousCobblestone[0])) {
				constructionHistory.add(context.getTick() + ":" + currentCobblestone);
				if (constructionHistory.size() > 8) {
					constructionHistory.removeFirst();
				}
				previousCobblestone[0] = currentCobblestone;
			}
			long reached = countTrue(crossedExit);
			if (reached == hunters.size()) {
				int bridgeBlocks = countContentionBridgeBlocks(context);
				context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
						"four independent parties must reuse one bounded three-to-five-support bridge, found "
								+ bridgeBlocks + bridgeBlockPositions(context));
				context.assertEquals(
						countContentionCobblestone(context),
						bridgeBlocks,
						"cross-party ownership must prevent parallel bridges and escape pillars; cobblestone="
								+ contentionCobblestonePositions(context)
								+ " actors=" + summarizeActors(hunters, target));
				int finalCombinedBudget = hunters.stream()
						.mapToInt(HunterCrossedEntity::getBuildBlocksAvailable)
						.sum();
				context.assertEquals(
						finalCombinedBudget,
						initialCombinedBudget - bridgeBlocks,
						"only committed shared-route supports may spend budget across all parties");
				for (UUID partyId : partyIds) {
					long partyReached = 0L;
					for (int index = 0; index < hunters.size(); index++) {
						if (crossedExit[index] && partyId.equals(hunters.get(index).getHuntingPartyId())) {
							partyReached++;
						}
					}
					context.assertEquals(partyReached, 4L,
							"every independent party must retain all four members through the shared route");
				}
				context.complete();
			}

			if (context.getTick() == 2400L) {
				long tracked = hunters.stream().filter(hunter -> hunter.getTarget() == target).count();
				String firstUnreached = firstNeverReached(hunters, crossedExit);
				context.throwGameTestException(boundedDiagnostic("four-party contention stalled: reached="
						+ reached + "/" + hunters.size()
						+ " tracked=" + tracked
						+ " bridge=" + countContentionBridgeBlocks(context)
						+ bridgeBlockPositions(context)
						+ " cobblestone=" + countContentionCobblestone(context)
						+ contentionCobblestonePositions(context)
						+ " combinedBudget=" + hunters.stream()
								.mapToInt(HunterCrossedEntity::getBuildBlocksAvailable)
								.sum()
						+ "/" + initialCombinedBudget
						+ " firstUnreached=" + firstUnreached
						+ " occupancy=" + summarizeContentionOccupancy(context, hunters)
						+ " worker=" + summarizeTerrainWorker(hunters, target)
						+ " route=" + CrossedTerrainCoordinator.getSharedRouteDebugSummary(
								hunters.getFirst(), target.getBlockPos(), target.getUuid())
						+ " history=" + constructionHistory
						+ " actors=" + summarizeActors(hunters, target)));
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "hunt_objective_bridge", tickLimit = 2200)
	public void huntingObjectiveBuildsAndTraversesWithoutLiveTarget(TestContext context) {
		runOperationObjectiveBridge(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "raid_objective_bridge", tickLimit = 2200)
	public void raidObjectiveBuildsAndTraversesWithoutLiveTarget(TestContext context) {
		runOperationObjectiveBridge(context, true);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "unreachable_hunt_expiry",
			tickLimit = 700)
	public void unreachableCoordinateHuntExpiresAndReleasesAssignment(TestContext context) {
		runUnreachableCoordinateHunt(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_unreachable_hunt", tickLimit = 700)
	public void v2UnreachableCoordinateHuntExpiresAndReleasesAssignment(TestContext context) {
		runUnreachableCoordinateHunt(context, true);
	}

	private static void runUnreachableCoordinateHunt(TestContext context, boolean v2) {
		prepareContentionArena(context);
		sealContentionApproach(context);
		BlockPos objective = new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3);
		UUID partyId = UUID.randomUUID();
		HunterCrossedEntity hunter = spawnObjectiveHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				objective,
				partyId,
				null,
				120L);
		hunter.makeHuntLeader(hunter.getRandom(), false);
		if (v2) {
		}
		int initialBudget = hunter.getBuildBlocksAvailable();
		double barrierX = context.getAbsolutePos(new BlockPos(CONTENTION_APPROACH_X, FEET_Y, 3)).getX() + 0.5D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "expired-hunt Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == null,
					"coordinate-only expiry must not require or invent a live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"an impossible protected objective must not consume construction budget");
			context.assertEquals(countContentionCobblestone(context), 0,
					"an impossible protected objective must not create fallback terrain");
			context.assertTrue(hunter.getX() < barrierX,
					"the Hunter must not clip or teleport through the protected approach");
			assertContentionApproachSealed(context);

			if (!hunter.hasActiveHuntingPartyInvestigation()) {
				context.assertTrue(context.getTick() >= 120L,
						"the hunt assignment must not be released before its natural deadline");
				context.assertTrue(hunter.getHuntingPartyInvestigationTarget() == null,
						"expired hunt cleanup must clear the coordinate objective");
				context.assertTrue(hunter.getHuntingPartyId() == null,
						"expired non-raid hunt cleanup must release party identity");
				context.assertTrue(hunter.getHuntingPartyLeaderUuid() == null,
						"expired hunt cleanup must release leader ownership");
				context.assertTrue(!hunter.isHuntLeader(),
						"expired hunt cleanup must restore a Hunt Leader to its normal role");
				context.assertTrue(hunter.getActiveBreachGoalPos() == null,
						"expired hunt cleanup must remove the terrain objective");
				context.assertTrue(!hunter.isTerrainAccessActive(),
						"expired hunt cleanup must leave no running terrain plan");
				context.complete();
			}

			if (context.getTick() == 600L) {
				context.throwGameTestException("unreachable hunt did not expire: pos="
						+ hunter.getBlockPos().toShortString()
						+ " party=" + hunter.getHuntingPartyId()
						+ " leader=" + hunter.getHuntingPartyLeaderUuid()
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "village_warning_completion",
			tickLimit = 700)
		public void completedVillageWarningSearchPreservesDisruptionContext(TestContext context) {
		prepareVillageWarningArena(context);
		BlockPos bellPos = new BlockPos(6, FEET_Y, 2);
		context.setBlockState(bellPos, Blocks.BELL);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(5, FEET_Y, 2));
		var warningSource = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(7, FEET_Y, 2));
		VillagePressureManager.tryWarnFromVillager(villager, warningSource);
		context.assertTrue(VillagePressureManager.findRecentWarning(
				context.getWorld(),
				context.getAbsolutePos(bellPos),
				4).isPresent(), "the fixture must create one real bell warning");
		villager.discard();
		warningSource.discard();

		// Other GameTest arenas leave civilians behind in the shared test world, and this
		// arena is drawn wider than the 8x8x8 EMPTY_STRUCTURE it is placed on, so neighbours
		// overlap and can open sight lines. context.spawnMob is not enough on its own:
		// MobEntity#clearGoalsAndTasks clears the goal selector and the brain but leaves the
		// target selector live, so the production villager/passive target goals would still
		// acquire a foreign villager inside follow range and break the
		// coordinate-only invariant asserted below. Restore the production selector after
		// spawnMob clears it, then isolate target acquisition while traversal drives the
		// registered village-warning provider through real world ticks.
		var investigator = context.spawnMob(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, FEET_Y, 2));
		investigator.setPersistent();
		investigator.refreshBuildBlockBudget();
			GameTestEntityAccess.restoreDefaultGoals(investigator);
			GameTestEntityAccess.clearTargetGoals(investigator);
			var traversal = investigator.getTraversalGoal();
			boolean[] sawActiveWarning = {false};
			boolean[] sawWarningSweep = {false};
			boolean[] sawWarningSweepPath = {false};

			context.runAtEveryTick(() -> {
				boolean active = investigator.hasActiveVillageWarningInvestigation();
				sawActiveWarning[0] |= active;
				context.assertTrue(investigator.isAlive(), "village-warning investigator must remain alive");
				context.assertTrue(investigator.getTarget() == null,
						"the warning search fixture must remain a coordinate-only investigation");

				var objective = traversal.getObjective();
				if (objective != null && objective.kind() == com.branrod.crossednomad.entity.ai.TraversalObjective.Kind.STRUCTURE_SEARCH) {
					sawWarningSweep[0] = true;
					Path path = investigator.getNavigation().getCurrentPath();
					BlockPos stand = objective.position();
					boolean matchingCompletePath = path != null && path.reachesTarget()
							&& path.getTarget().equals(stand) && path.getEnd() != null
							&& path.getEnd().getBlockPos().equals(stand);
					if (matchingCompletePath) {
						sawWarningSweepPath[0] = true;
						// Give the retained warning context a deterministic nearby disruption target,
						// matching the V2 parity fixture instead of depending on the random final sector.
						context.getWorld().setBlockState(stand.east(), Blocks.TORCH.getDefaultState());
						investigator.refreshPositionAndAngles(
								stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0.0F, 0.0F);
						investigator.setOnGround(true);
						path.setCurrentNodeIndex(path.getLength());
					}
				} else if (sawWarningSweep[0] && objective != null
						&& objective.kind() == com.branrod.crossednomad.entity.ai.TraversalObjective.Kind.VILLAGE_DISRUPTION) {
					context.assertTrue(sawActiveWarning[0] && sawWarningSweepPath[0],
							"completed warning search must exercise an active warning and a real bounded sweep path");
					context.assertTrue(active && investigator.getVillageWarningInvestigationTarget() != null,
							"V2 warning completion must retain entity warning context for village disruption");
					context.assertTrue(traversal.getCompletedInspectionCount() > 0,
							"V2 disruption handoff must follow at least one completed bounded warning inspection");
					context.assertTrue(VillagePressureManager.findRecentWarning(
							context.getWorld(), context.getAbsolutePos(bellPos), 4).isPresent(),
							"one completed V2 warning search must preserve shared warning evidence");
					context.complete();
				}

				if (context.getTick() == 650L) {
					context.throwGameTestException("completed warning search never handed retained context to disruption: active="
							+ active
							+ " sawActive=" + sawActiveWarning[0]
							+ " sawSweep=" + sawWarningSweep[0]
							+ " sawSweepPath=" + sawWarningSweepPath[0]
							+ " target=" + investigator.getVillageWarningInvestigationTarget()
							+ " terrain=" + investigator.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "ranged_ammo_exhaustion",
			tickLimit = 700)
	public void rangedCrossedStopsFiringWhenAmmunitionIsExhausted(TestContext context) {
		prepareDynamicBreachArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		NamedCrewCrossedEntity ranged = spawnRangedCrew(
				context,
				new BlockPos(3, FEET_Y, 2),
				target,
				Items.CROSSBOW,
				1);
		Set<UUID> observedProjectiles = new HashSet<>();
		long[] exhaustedAt = {-1L};

		context.runAtEveryTick(() -> {
			for (PersistentProjectileEntity projectile : context.getWorld().getEntitiesByClass(
					PersistentProjectileEntity.class,
					new Box(context.getAbsolutePos(new BlockPos(0, FLOOR_Y - 2, 0)))
							.expand(32.0D),
					projectile -> projectile.getOwner() == ranged)) {
				observedProjectiles.add(projectile.getUuid());
			}

			context.assertTrue(ranged.isAlive(), "ranged crew member must remain alive");
			context.assertTrue(ranged.getRangedShotsRemaining() >= 0,
					"ranged ammunition must never underflow");

			if (ranged.getRangedShotsRemaining() == 0 && exhaustedAt[0] < 0L) {
				exhaustedAt[0] = context.getTick();
			}

			if (exhaustedAt[0] >= 0L) {
				context.assertTrue(!ranged.canUseRangedAttack(),
						"zero ammunition must immediately disable ranged attacks");
				context.assertTrue(observedProjectiles.size() <= 1,
						"a one-shot ranged Crossed must never create a second projectile");

				if (context.getTick() - exhaustedAt[0] >= 120L) {
					context.assertEquals(observedProjectiles.size(), 1,
							"the fixture must observe exactly its single authorized projectile");
					context.complete();
				}
			}

			if (context.getTick() == 650L) {
				context.throwGameTestException("ranged ammunition did not exhaust cleanly: ammo="
						+ ranged.getRangedShotsRemaining()
						+ " projectiles=" + observedProjectiles.size()
						+ " distance2=" + ranged.squaredDistanceTo(target));
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "ranged_los_reset",
			tickLimit = 700)
	public void rangedWarmupRestartsAfterLineOfSightIsLost(TestContext context) {
		prepareDynamicBreachArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		NamedCrewCrossedEntity ranged = spawnRangedCrew(
				context,
				new BlockPos(3, FEET_Y, 2),
				target,
				Items.CROSSBOW,
				1);
		BlockPos wallBase = new BlockPos(7, FEET_Y, 2);
		long[] wallRemovedAt = {-1L};
		boolean[] sawBlockedSight = {false};

		context.runAtEveryTick(() -> {
			context.assertTrue(ranged.isAlive(), "line-of-sight ranged crew member must remain alive");
			context.assertTrue(target.isAlive(), "line-of-sight target must remain alive");

			if (context.getTick() == 15L) {
				context.assertEquals(ranged.getRangedShotsRemaining(), 1,
						"the obstruction must appear before the initial crossbow warmup can finish");
				for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
					context.setBlockState(new BlockPos(wallBase.getX(), y, wallBase.getZ()), Blocks.REINFORCED_DEEPSLATE);
				}
			}

			if (context.getTick() > 15L && context.getTick() < 40L) {
				sawBlockedSight[0] |= !ranged.canShootRangedTarget(target);
				context.assertEquals(ranged.getRangedShotsRemaining(), 1,
						"a ranged Crossed must not fire through a solid protected wall");
			}

			if (context.getTick() == 40L) {
				context.assertTrue(sawBlockedSight[0],
						"the fixture must confirm that visibility was actually blocked");
				for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
					context.setBlockState(new BlockPos(wallBase.getX(), y, wallBase.getZ()), Blocks.AIR);
				}
				wallRemovedAt[0] = context.getTick();
			}

			if (wallRemovedAt[0] >= 0L
					&& context.getTick() - wallRemovedAt[0] < ranged.getRangedAttackWarmupTicks()) {
				context.assertEquals(ranged.getRangedShotsRemaining(), 1,
						"restored sight must require a complete fresh ranged warmup");
			}

			if (wallRemovedAt[0] >= 0L && ranged.getRangedShotsRemaining() == 0) {
				context.assertTrue(
						context.getTick() - wallRemovedAt[0] >= ranged.getRangedAttackWarmupTicks(),
						"line-of-sight loss must reset every partial warmup tick");
				context.complete();
			}

			if (context.getTick() == 650L) {
				context.throwGameTestException("ranged Crossed did not resume after a fresh visible warmup: ammo="
						+ ranged.getRangedShotsRemaining()
						+ " canSee=" + ranged.canShootRangedTarget(target)
						+ " distance2=" + ranged.squaredDistanceTo(target));
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "villager_fear",
			tickLimit = 500)
	public void adultVillagerFleesFromNearbyCrossed(TestContext context) {
		prepareOpenFearArena(context);
		VillagerEntity villager = context.spawnEntity(EntityType.VILLAGER, new BlockPos(20, FEET_Y, 7));
		context.assertEquals(countFearGoals(villager), 1L,
				"fear goal must be registered exactly once before the villager is spawned");
		villager.setInvulnerable(true);
		villager.setPersistent();
		var threat = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(23, FEET_Y, 7));
		threat.setAiDisabled(true);
		threat.setInvulnerable(true);
		threat.setPersistent();
		double initialDistanceSquared = villager.squaredDistanceTo(threat);
		double[] greatestDistanceSquared = {initialDistanceSquared};
		boolean[] fearGoalRan = {false};

		context.runAtEveryTick(() -> {
			context.assertTrue(villager.isAlive(), "fear-test villager must remain alive");
			context.assertTrue(threat.isAlive(), "fear-test Crossed must remain alive");
			boolean fearRunning = isFearGoalRunning(villager);
			fearGoalRan[0] |= fearRunning;
			if (fearRunning) {
				greatestDistanceSquared[0] = Math.max(
						greatestDistanceSquared[0],
						villager.squaredDistanceTo(threat));
			}

			if (greatestDistanceSquared[0] >= initialDistanceSquared + 16.0D) {
				context.assertTrue(fearGoalRan[0],
						"meaningful separation must be produced after the registered fear goal actually runs");
				context.complete();
			}

			if (context.getTick() == 450L) {
				context.throwGameTestException("villager fear failed to create meaningful separation: initialD2="
						+ initialDistanceSquared
						+ " maxD2=" + greatestDistanceSquared[0]
						+ " villager=" + villager.getBlockPos().toShortString()
						+ " threat=" + threat.getBlockPos().toShortString());
			}
		});
		}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "villager_fear", tickLimit = 160)
	public void villagerRecoversVerifiedFleeAfterBrainWalkTarget(TestContext context) {
		prepareOpenFearArena(context);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(20, FEET_Y, 7));
		villager.setInvulnerable(true);
		var threat = context.spawnMob(ModEntities.PACK_CROSSED, new BlockPos(23, FEET_Y, 7));
		threat.setAiDisabled(true);
		VillagerFleeCrossedGoal fear = new VillagerFleeCrossedGoal(villager);
		double initialD2 = villager.squaredDistanceTo(threat);
		boolean[] recovered = {false};
		BlockPos[] verifiedDestination = {null};
		context.runAtEveryTick(() -> {
			if (!villager.isOnGround()) { return; }
			if (!recovered[0]) {
				if (!fear.canStart()) { return; }
				fear.start();
				Path flee = villager.getNavigation().getCurrentPath();
				context.assertTrue(flee != null && flee.reachesTarget(), "fear must establish a verified flee request");
				verifiedDestination[0] = flee.getTarget();
				long fearRevision = ((com.branrod.crossednomad.util.CrossedNavigationRequest) villager.getNavigation())
						.crossedNomad$getRequestRevision();
				BlockPos competing = context.getAbsolutePos(new BlockPos(24, FEET_Y, 8));
				context.assertTrue(!competing.equals(verifiedDestination[0]), "Brain target must differ from flee target");
				villager.getBrain().remember(net.minecraft.entity.ai.brain.MemoryModuleType.WALK_TARGET,
						new net.minecraft.entity.ai.brain.WalkTarget(competing, 0.3F, 0));
				var brainMove = new net.minecraft.entity.ai.brain.task.MoveToTargetTask();
				context.assertTrue(brainMove.tryStarting(context.getWorld(), villager, context.getWorld().getTime()),
						"real Brain MoveToTargetTask must start from WALK_TARGET");
				context.assertTrue(((com.branrod.crossednomad.util.CrossedNavigationRequest) villager.getNavigation())
						.crossedNomad$getRequestRevision() != fearRevision, "Brain must take request ownership");
				context.assertEquals(villager.getNavigation().getCurrentPath().getTarget(), competing,
						"competing Brain destination must actually replace fear movement");
				int searches = ((NavigationProbeCounter) villager.getNavigation()).crossedNomad$getPathSearchCount();
				int budget = VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(context.getWorld());
				int attempts = fearMoveAttempts(fear);
				context.assertTrue(fear.shouldContinue(), "verified flee work must remain recoverable after displacement");
				fear.tick();
				context.assertEquals(villager.getNavigation().getCurrentPath().getTarget(), verifiedDestination[0],
						"fear must reassert its verified destination");
				context.assertEquals(villager.getNavigation().getTargetPos(), verifiedDestination[0],
						"vanilla recalculation must retain the verified flee destination, not the overwritten Brain target");
				context.assertEquals(((NavigationProbeCounter) villager.getNavigation()).crossedNomad$getPathSearchCount(),
						searches, "overwrite recovery must not invoke another path search");
				context.assertEquals(VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(context.getWorld()),
						budget, "overwrite recovery must not consume probe admission");
				context.assertEquals(fearMoveAttempts(fear), attempts, "overwrite must not consume a move retry");
				context.assertEquals(fearNavigationSpeed(villager), 0.72D, "reassertion must preserve panic speed");
				recovered[0] = true;
			} else {
				if (fear.shouldContinue()) { fear.tick(); }
				if (villager.squaredDistanceTo(threat) >= initialD2 + 16.0D) {
					fear.stop();
					var request = (com.branrod.crossednomad.util.CrossedNavigationRequest) villager.getNavigation();
					long stoppedRevision = request.crossedNomad$getRequestRevision();
					villager.getNavigation().stop();
					context.assertEquals(request.crossedNomad$getRequestRevision(), stoppedRevision,
							"fear stop must detach command observation");
					villager.discard(); threat.discard(); context.complete();
				}
			}
		});
	}

	/**
	 * Self-contained open floor for the villager-fear contracts. The shared sealed 11x3 breach box put
	 * every deterministic away candidate (6/10/14 blocks from the threat) outside the fixture, so the
	 * flee destination depended on world-seeded random draws and the outcome changed whenever the
	 * suite's composition (and therefore the world RNG sequence) changed.
	 */
	private static void prepareOpenFearArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
					boolean wall = x == 0 || x == 31 || z == 0 || z == 15;
					context.setBlockState(new BlockPos(x, y, z),
							y == FLOOR_Y || wall && y > FLOOR_Y ? Blocks.BEDROCK : Blocks.AIR);
				}
			}
		}
	}

	private static int fearMoveAttempts(VillagerFleeCrossedGoal goal) {
		try {
			Field field = VillagerFleeCrossedGoal.class.getDeclaredField("moveStartAttempts");
			field.setAccessible(true);
			return field.getInt(goal);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static double fearNavigationSpeed(VillagerEntity villager) {
		try {
			Field field = net.minecraft.entity.ai.pathing.EntityNavigation.class.getDeclaredField("speed");
			field.setAccessible(true);
			return field.getDouble(villager.getNavigation());
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static boolean isFearGoalRunning(VillagerEntity villager) {
		try {
			Field field = MobEntity.class.getDeclaredField("goalSelector");
			field.setAccessible(true);
			GoalSelector goals = (GoalSelector) field.get(villager);
			return goals.getGoals().stream()
					.anyMatch(prioritized -> prioritized.isRunning()
							&& prioritized.getGoal() instanceof VillagerFleeCrossedGoal);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect villager fear-goal state for the GameTest fixture", exception);
		}
	}

	private static long countFearGoals(VillagerEntity villager) {
		try {
			Field field = MobEntity.class.getDeclaredField("goalSelector");
			field.setAccessible(true);
			GoalSelector goals = (GoalSelector) field.get(villager);
			return goals.getGoals().stream()
					.filter(prioritized -> prioritized.getGoal() instanceof VillagerFleeCrossedGoal)
					.count();
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect villager goals for the GameTest fixture", exception);
		}
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "villager_shelter_preference")
	public void villagerPrefersRoofedShelterAmongRepeatedAnchorStates(TestContext context) {
		prepareDynamicBreachArena(context);
		context.setBlockState(new BlockPos(3, FEET_Y, 2), Blocks.BELL);
		context.setBlockState(new BlockPos(9, FEET_Y, 2), Blocks.BELL);
		for (int x = 8; x <= 10; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FEET_Y + 2, z), Blocks.STONE);
			}
		}
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(5, FEET_Y, 2));
		var threat = context.spawnMob(ModEntities.PACK_CROSSED, new BlockPos(8, FEET_Y, 2));
		threat.setAiDisabled(true);
		VillagerFleeCrossedGoal goal = new VillagerFleeCrossedGoal(villager);
		long[] firstGroundedTick = {-1L};
		context.runAtEveryTick(() -> {
			// A newly spawned mob has not had its first physics tick; vanilla ground
			// navigation cannot search until the actor actually rests on the floor.
			if (!villager.isOnGround()) { return; }
			if (firstGroundedTick[0] < 0L) {
				firstGroundedTick[0] = context.getTick();
			}
			if (!goal.canStart()) {
				// Production deliberately phases first scans by up to 3 ticks and uses
				// 1-4 tick retries after either shared admission or path-probe denial.
				// One full pass through both bounded retry gates must recover promptly;
				// a real candidate/path failure instead schedules the normal 20+ tick scan.
				if (context.getTick() >= firstGroundedTick[0] + 12L) {
					context.throwGameTestException("a threatened villager did not find a reachable shelter within the bounded fear-work retry window");
				}
				return;
			}
			goal.start();
			Path path = villager.getNavigation().getCurrentPath();
			context.assertTrue(path != null && path.reachesTarget(), "the shelter must have a complete vanilla path");
			// startMovingTo uses vanilla's arrival tolerance; inspect the requested
			// shelter rather than the final node, which may be one block short of it.
			BlockPos destination = toArenaPos(context, path.getTarget());
			context.assertTrue(destination.getX() >= 8 && destination.getX() <= 10,
					"roof scoring must still distinguish repeated bell states: " + destination);
			context.assertEquals(destination.getY(), FEET_Y, "shelter selection must retain usable ground");
			goal.stop(); villager.discard(); threat.discard(); context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "villager_sealed_bell")
	public void sealedNearbyBellDoesNotCreateWarningOrPressure(TestContext context) {
		prepareVillageWarningArena(context);
		BlockPos bell = new BlockPos(7, FEET_Y, 5);
		BlockPos stand = bell.west();
		for (BlockPos wall : List.of(
				bell.east(),
				bell.north(),
				bell.south(),
				stand.west(),
				stand.north(),
				stand.south())) {
			context.setBlockState(wall, Blocks.BEDROCK);
			context.setBlockState(wall.up(), Blocks.BEDROCK);
		}
		context.setBlockState(bell, Blocks.BELL);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(4, FEET_Y, 5));
		var threat = context.spawnMob(ModEntities.PACK_CROSSED, new BlockPos(2, FEET_Y, 5));
		threat.setAiDisabled(true);
		ServerWorld world = context.getWorld();
		BlockPos absoluteBell = context.getAbsolutePos(bell);
		ChunkPos bellChunk = new ChunkPos(absoluteBell);
		double heatBefore = HeatManager.getHeat(world, bellChunk);
		double disturbanceBefore = DisturbanceManager.getDisturbance(world, bellChunk);
		int pathProbesBefore = VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(world);

		VillagePressureManager.tryWarnFromVillager(villager, threat);

		context.assertTrue(
				VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(world) > pathProbesBefore,
				"sealed-bell negative must execute a fresh path probe instead of passing because a shared probe budget was already exhausted");
		context.assertTrue(VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isEmpty(),
				"a bell with no valid reachable stand must not create a warning");
		context.assertTrue(Math.abs(HeatManager.getHeat(world, bellChunk) - heatBefore) < 0.0001D,
				"an unreachable bell must not add heat");
		context.assertTrue(Math.abs(DisturbanceManager.getDisturbance(world, bellChunk) - disturbanceBefore) < 0.0001D,
				"an unreachable bell must not add disturbance");
		villager.discard();
		threat.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "villager_stale_bell_path")
	public void newlySealedBellRejectsStaleCurrentPath(TestContext context) {
		prepareVillageWarningArena(context);
		BlockPos bell = new BlockPos(7, FEET_Y, 5);
		BlockPos stand = bell.west();
		for (BlockPos wall : List.of(bell.east(), bell.north(), bell.south(), stand.north(), stand.south())) {
			context.setBlockState(wall, Blocks.BEDROCK);
			context.setBlockState(wall.up(), Blocks.BEDROCK);
		}
		context.setBlockState(bell, Blocks.BELL);
		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(4, FEET_Y, 5));
		var threat = context.spawnMob(ModEntities.PACK_CROSSED, new BlockPos(2, FEET_Y, 5));
		threat.setAiDisabled(true);

		context.runAtEveryTick(() -> {
			if (!villager.isOnGround()) {
				return;
			}

			Path stale = villager.getNavigation().findPathTo(context.getAbsolutePos(stand), 0);
			context.assertTrue(stale != null && stale.reachesTarget(),
					"fixture must create a complete path before the bell stand is sealed");
			context.assertTrue(villager.getNavigation().startMovingAlong(stale, 0.5D),
					"fixture must install the pre-seal path as current navigation");

			BlockPos blocker = stand.west();
			context.setBlockState(blocker, Blocks.BEDROCK);
			context.setBlockState(blocker.up(), Blocks.BEDROCK);
			ServerWorld world = context.getWorld();
			BlockPos absoluteBell = context.getAbsolutePos(bell);
			ChunkPos bellChunk = new ChunkPos(absoluteBell);
			double heatBefore = HeatManager.getHeat(world, bellChunk);
			double disturbanceBefore = DisturbanceManager.getDisturbance(world, bellChunk);

			VillagePressureManager.tryWarnFromVillager(villager, threat);

			context.assertTrue(VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isEmpty(),
					"fresh reachability must reject a current path made stale by sealing the stand");
			context.assertTrue(Math.abs(HeatManager.getHeat(world, bellChunk) - heatBefore) < 0.0001D,
					"stale bell navigation must not add heat");
			context.assertTrue(Math.abs(DisturbanceManager.getDisturbance(world, bellChunk) - disturbanceBefore) < 0.0001D,
					"stale bell navigation must not add disturbance");
			villager.discard();
			threat.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "villager_sealed_shelter")
	public void sealedNearbyShelterIsRejectedForReachableAwayTarget(TestContext context) {
		for (int x = 1; x <= 20; x++) {
			for (int z = 1; z <= 12; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}

		BlockPos sealedCandidate = new BlockPos(12, FEET_Y, 6);
		BlockPos anchor = new BlockPos(13, FEET_Y, 6);
		for (BlockPos wall : List.of(
				new BlockPos(11, FEET_Y, 6),
				new BlockPos(12, FEET_Y, 5),
				new BlockPos(12, FEET_Y, 7),
				new BlockPos(14, FEET_Y, 6),
				new BlockPos(13, FEET_Y, 5),
				new BlockPos(13, FEET_Y, 7))) {
			context.setBlockState(wall, Blocks.BEDROCK);
			context.setBlockState(wall.up(), Blocks.BEDROCK);
		}
		context.setBlockState(anchor, Blocks.CRAFTING_TABLE);

		VillagerEntity villager = context.spawnMob(EntityType.VILLAGER, new BlockPos(10, FEET_Y, 6));
		var threat = context.spawnMob(ModEntities.PACK_CROSSED, new BlockPos(7, FEET_Y, 6));
		threat.setAiDisabled(true);
		VillagerFleeCrossedGoal goal = new VillagerFleeCrossedGoal(villager);
		long[] firstGroundedTick = {-1L};

		context.runAtEveryTick(() -> {
			if (!villager.isOnGround()) {
				return;
			}
			if (firstGroundedTick[0] < 0L) {
				firstGroundedTick[0] = context.getTick();
			}
			if (!goal.canStart()) {
				if (context.getTick() >= firstGroundedTick[0] + 12L) {
					context.throwGameTestException("the villager did not recover a reachable away fallback within the bounded fear-work retry window");
				}
				return;
			}
			goal.start();
			Path path = villager.getNavigation().getCurrentPath();
			context.assertTrue(path != null && path.reachesTarget(), "fallback fleeing must start on a complete reusable path");
			context.assertTrue(!toArenaPos(context, path.getTarget()).equals(sealedCandidate),
					"a nearby but sealed shelter candidate must not be accepted by distance alone");
			goal.stop();
			villager.discard();
			threat.discard();
			context.complete();
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "simultaneous_raid_cleanup",
			tickLimit = 700)
	public void simultaneousRaidAssignmentsReleaseAllEntityState(TestContext context) {
		prepareContentionArena(context);
		sealContentionApproach(context);
			BlockPos objective = new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3);
			List<HunterCrossedEntity> raiders = new ArrayList<>(16);
			List<Integer> initialBudgets = new ArrayList<>(16);
			List<UUID> raidIds = new ArrayList<>(4);

			for (int group = 0; group < 4; group++) {
				UUID partyId = UUID.randomUUID();
				UUID raidId = UUID.randomUUID();
				raidIds.add(raidId);
				HunterCrossedEntity leader = null;
				List<HunterCrossedEntity> raidMembers = new ArrayList<>(4);

			for (int member = 0; member < 4; member++) {
				int index = group * 4 + member;
				HunterCrossedEntity raider = spawnObjectiveHunter(
						context,
						new BlockPos(1 + index % 4, FEET_Y, 1 + index / 4),
						objective,
						partyId,
						raidId,
						2400L);
				if (member == 0) {
					raider.makeHuntLeader(raider.getRandom(), false);
					leader = raider;
				} else {
					raider.setHuntingPartyLeader(leader);
				}
					raiders.add(raider);
					raidMembers.add(raider);
					initialBudgets.add(raider.getBuildBlocksAvailable());
				}
				registerActiveRaidFixture(context, raidMembers, leader, raidId, objective);
			}

			boolean[] finished = {false};
			long[] finishedAt = {-1L};
			Runnable cleanupRaidFixtures = () -> raidIds.forEach(raidId -> clearActiveRaidFixture(raidId, "simultaneous cleanup"));
			context.runAtEveryTick(() -> {
				try {
					context.assertEquals(countContentionCobblestone(context), 0,
							"protected simultaneous raid objectives must not create fallback terrain");
					for (int i = 0; i < raiders.size(); i++) {
						HunterCrossedEntity raider = raiders.get(i);
						context.assertTrue(raider.isAlive(), "simultaneous raid member must remain alive");
						context.assertEquals(raider.getBuildBlocksAvailable(), initialBudgets.get(i),
								"protected raid cleanup must not spend construction budget");
					}

					if (!finished[0] && context.getTick() >= 40L) {
						for (HunterCrossedEntity raider : raiders) {
							context.assertTrue(raider.hasActiveHuntingPartyInvestigation(),
									"every simulated raid member must begin with an active objective");
						}
						cleanupRaidFixtures.run();
						for (HunterCrossedEntity raider : raiders) {
							raider.finishRaidAssignment();
						}
						finished[0] = true;
						finishedAt[0] = context.getTick();
					}

					if (finished[0] && context.getTick() - finishedAt[0] >= 10L) {
						for (HunterCrossedEntity raider : raiders) {
							context.assertTrue(raider.getActiveRaidId() == null,
									"raid completion must clear every raid ID");
							context.assertTrue(raider.getHuntingPartyId() == null,
									"raid completion must clear every party ID");
							context.assertTrue(raider.getHuntingPartyLeaderUuid() == null,
									"raid completion must clear every leader link");
							context.assertTrue(!raider.isHuntLeader(),
									"raid completion must restore leader roles");
							context.assertTrue(raider.getHuntingPartyInvestigationTarget() == null,
									"raid completion must clear coordinate objectives");
							context.assertTrue(raider.getActiveBreachGoalPos() == null,
									"raid completion must release breach objectives");
							context.assertTrue(!raider.isTerrainAccessActive(),
									"raid completion must stop every terrain plan");
						}
						context.complete();
					}

					if (context.getTick() == 650L) {
						context.throwGameTestException("simultaneous raid assignments did not clean up in time");
					}
				} catch (RuntimeException failure) {
					cleanupRaidFixtures.run();
					throw failure;
				}
			});
	}


	private static void runOperationObjectiveBridge(TestContext context, boolean raid) {
		prepareContentionArena(context);
		BlockPos objective = new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3);
		UUID partyId = UUID.randomUUID();
		UUID raidId = raid ? UUID.randomUUID() : null;
		HunterCrossedEntity hunter = spawnObjectiveHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				objective,
				partyId,
				raidId);
		if (raid) {
			clearActiveRaidFixture(raidId, "setup");
			registerActiveRaidFixture(context, hunter, raidId, objective);
		}
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] crossedExit = {false};
		boolean[] reachedObjective = {false};
		boolean[] sawPlacementSwing = {false};
		int[] previousBudget = {initialBudget};

		context.runAtEveryTick(() -> {
			try {
				if (raid) {
					context.assertTrue(CrossedRaidManager.isRaidActive(raidId),
							"the raid-objective fixture must remain backed by an active raid");
				}
				crossedExit[0] |= hasReachedContentionExit(context, hunter);
				reachedObjective[0] |= hunter.hasReachedHuntingPartyInvestigation();
				sawPlacementSwing[0] |= hunter.handSwinging
						&& hunter.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE");
				if (hunter.getBuildBlocksAvailable() < previousBudget[0]) {
					context.assertTrue(hunter.handSwinging,
							"every committed support must publish a placement swing, including fast actions");
				}
				previousBudget[0] = hunter.getBuildBlocksAvailable();
				context.assertTrue(hunter.isAlive(), "operation-objective Hunter must remain alive");
				context.assertTrue(hunter.getTarget() == null,
						"coordinate operation traversal must not require a live entity target");
				context.assertEquals(hunter.getHuntingPartyId(), partyId,
						"terrain traversal must preserve hunting-party identity");
				context.assertTrue(java.util.Objects.equals(hunter.getActiveRaidId(), raidId),
						"terrain traversal must preserve the exact raid classification");

				if (crossedExit[0] && reachedObjective[0]) {
					int bridgeBlocks = countContentionBridgeBlocks(context);
					context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
							"operation objective must create one bounded bridge, found " + bridgeBlocks);
					context.assertEquals(countContentionCobblestone(context), bridgeBlocks,
							"operation objective must not create pillars or parallel routes");
					context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - bridgeBlocks,
							"only committed operation-route supports may consume budget");
					context.assertTrue(sawPlacementSwing[0],
							"bridge execution must publish the server-authoritative hand-swing state");
					if (raid) {
						clearActiveRaidFixture(raidId, "success");
					}
					context.complete();
				}

				if (context.getTick() == 2000L) {
					context.throwGameTestException((raid ? "raid" : "hunt")
							+ " objective bridge stalled: exit=" + crossedExit[0]
							+ " reached=" + reachedObjective[0]
							+ " placementSwing=" + sawPlacementSwing[0]
							+ " bridge=" + countContentionBridgeBlocks(context)
							+ bridgeBlockPositions(context)
							+ " terrain=" + hunter.getTerrainDebugSummary());
				}
			} catch (RuntimeException | Error failure) {
				if (raid) {
					clearActiveRaidFixture(raidId, "failure");
				}
				throw failure;
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "post_build_handoff",
			tickLimit = 1300)
	public void recoveredFinalSupportHandsOffToNaturalNavigation(TestContext context) {
		preparePostBuildHandoffArena(context);
		List<HunterCrossedEntity> hunters = new ArrayList<>(HANDOFF_LANES);
		List<VillagerEntity> targets = new ArrayList<>(HANDOFF_LANES);
		int[] initialBudgets = new int[HANDOFF_LANES];
		boolean[] crossedExit = new boolean[HANDOFF_LANES];
		boolean[] sawBridgeAction = new boolean[HANDOFF_LANES];

		for (int lane = 0; lane < HANDOFF_LANES; lane++) {
			int z = handoffLaneZ(lane);
			VillagerEntity target = spawnStationaryTarget(
					context,
					new BlockPos(HANDOFF_TARGET_X, FEET_Y, z));
			HunterCrossedEntity hunter = spawnHunter(
					context,
					new BlockPos(3, FEET_Y, z),
					target,
					UUID.randomUUID());
			initialBudgets[lane] = hunter.getBuildBlocksAvailable();
			while (hunter.consumeBuildBlock()) {
				// Begin with no construction resource; one default recovery must
				// authorize exactly one final support in each isolated lane.
			}
			context.assertTrue(initialBudgets[lane] > 0,
					"handoff fixture requires a positive initialized build budget");
			context.assertEquals(hunter.getBuildBlocksAvailable(), 0,
					"handoff fixture must begin with every Hunter fully exhausted");
			targets.add(target);
			hunters.add(hunter);
		}

		long startedAt = hunters.getFirst().getWorld().getTime();
		context.runAtEveryTick(() -> {
			long elapsed = hunters.getFirst().getWorld().getTime() - startedAt;
			for (int lane = 0; lane < HANDOFF_LANES; lane++) {
				HunterCrossedEntity hunter = hunters.get(lane);
				VillagerEntity target = targets.get(lane);
				double safeStandY = context.getAbsolutePos(
						new BlockPos(HANDOFF_SUPPORT_X - 1, FEET_Y, handoffLaneZ(lane))).getY();
				if (hunter.getY() < safeStandY - 0.75D) {
					context.throwGameTestException("handoff Hunter left its safe source before support: lane="
							+ lane + " elapsed=" + elapsed
							+ " pos=" + hunter.getPos()
							+ " support=" + context.getBlockState(new BlockPos(
									HANDOFF_SUPPORT_X,
									FLOOR_Y,
									handoffLaneZ(lane)))
							+ " terrain=" + hunter.getTerrainDebugSummary());
				}
				sawBridgeAction[lane] |= hunter.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE");
				crossedExit[lane] |= hasReachedHandoffExit(context, lane, hunter);
				context.assertTrue(hunter.isAlive(), "handoff Hunter " + lane + " must remain alive");
				context.assertTrue(hunter.getTarget() == target,
						"handoff Hunter " + lane + " must retain its exact target");
			}

			int supports = countHandoffSupports(context);
			if (supports > 0 && elapsed < 600L) {
				context.throwGameTestException(
						"exhausted handoff Hunter placed before default recovery: elapsed="
								+ elapsed + " supports=" + supports);
			}

			if (countTrue(crossedExit) == HANDOFF_LANES) {
				context.assertEquals(supports, HANDOFF_LANES,
						"every isolated lane must contain its one required final support");
				context.assertEquals(countHandoffCobblestone(context), HANDOFF_LANES,
						"handoff recovery must not create pillars or off-route construction");
				for (int lane = 0; lane < HANDOFF_LANES; lane++) {
					context.assertTrue(sawBridgeAction[lane],
							"handoff Hunter " + lane + " must execute PLACE_BRIDGE");
					context.assertEquals(hunters.get(lane).getBuildBlocksAvailable(), 0,
							"handoff Hunter " + lane + " must spend exactly its one recovered support");
				}
				context.complete();
			}

			if (context.getTick() == 1150L) {
				context.throwGameTestException("post-build navigation handoff stalled: reached="
						+ countTrue(crossedExit) + "/" + HANDOFF_LANES
						+ " supports=" + supports
						+ " cobblestone=" + handoffCobblestonePositions(context)
						+ " actors=" + summarizeHandoffActors(hunters, targets, crossedExit));
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "finite_pillar",
			tickLimit = 2200)
	public void sealedShaftUsesOneFinitePillarAndExitsOntoUpperPlatform(TestContext context) {
		preparePillarArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(5, FEET_Y + 4, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawPillarAction = {false};
		long[] upperLandingAt = {-1L};
		double upperStandY = context.getAbsolutePos(new BlockPos(3, FEET_Y + 4, 2)).getY();
		double upperExitX = context.getAbsolutePos(new BlockPos(3, FEET_Y + 4, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "finite-pillar Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"pillar execution must retain the exact live target");
			if (hunter.getTerrainDebugSummary().startsWith("terrain PILLAR_UP")) {
				sawPillarAction[0] = true;
			}

			int pillarBlocks = countPillarColumnBlocks(context);
			context.assertEquals(countPillarArenaCobblestone(context), pillarBlocks,
					"the sealed shaft must not create stairs, branches, or off-column supports");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - pillarBlocks,
					"each committed pillar support must consume exactly one budget unit");

			boolean onUpperPlatform = hunter.getY() >= upperStandY - 0.2D
					&& hunter.getX() >= upperExitX;
			if (onUpperPlatform && upperLandingAt[0] < 0L) {
				upperLandingAt[0] = context.getTick();
			}
			if (upperLandingAt[0] >= 0L && context.getTick() >= upperLandingAt[0] + 30L) {
				context.assertTrue(onUpperPlatform,
						"the Hunter must hold the upper route after leaving its pillar: pos="
								+ hunter.getPos()
								+ " velocity=" + hunter.getVelocity()
								+ " ground=" + hunter.isOnGround()
								+ " collision=" + hunter.horizontalCollision
								+ " landingAt=" + upperLandingAt[0]
								+ " pillarBlocks=" + pillarBlocks + pillarBlockPositions(context)
								+ " " + hunter.getBuildBlockBudgetDebugSummary()
								+ " terrain=" + hunter.getTerrainDebugSummary());
				context.assertTrue(sawPillarAction[0],
						"the sealed-shaft fixture must exercise the PILLAR_UP executor");
				context.assertEquals(pillarBlocks, 3,
						"the four-block elevation must use three supports plus the existing ledge step");
				assertPillarArenaShellIntact(context);
				context.complete();
			}

			if (context.getTick() == 2000L) {
				context.throwGameTestException("finite pillar stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " velocity=" + hunter.getVelocity()
						+ " target=" + (hunter.getTarget() == target)
						+ " sawPillar=" + sawPillarAction[0]
						+ " landingAt=" + upperLandingAt[0]
						+ " pillarBlocks=" + pillarBlocks + pillarBlockPositions(context)
						+ " allCobblestone=" + countPillarArenaCobblestone(context)
						+ " budget=" + hunter.getBuildBlocksAvailable() + "/" + initialBudget
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p43_active_overhead_break_player_drift",
			tickLimit = 640, required = true)
	public void namedActiveOverheadPillarClearanceSurvivesOneBlockPlayerDrift(TestContext context) {
		preparePillarArena(context);
		BlockPos source = new BlockPos(2, FEET_Y, 2);
		BlockPos roof = source.up(2);
		BlockPos initialTarget = new BlockPos(5, FEET_Y + 4, 2);
		BlockPos movedTarget = initialTarget.east();
		// The sole protected shaft has a real two-block body envelope, but a
		// breakable third cell blocks the first pillar's head. No sideways exit
		// or alternate breakable wall can reach the elevated runner.
		context.setBlockState(roof, Blocks.STONE);
		BlockPos absoluteSource = context.getAbsolutePos(source);
		BlockPos absoluteRoof = context.getAbsolutePos(roof);
		keepPursuitChunksEntityTicking(context, absoluteSource, context.getAbsolutePos(movedTarget));
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(initialTarget)), 0.0F, 0.0F);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		var traversal = named.getTraversalGoal();
		int initialBudget = named.getBuildBlocksAvailable();
		long[] driftAt = {-1L}, probesAtDrift = {-1L};
		int[] startsAtDrift = {-1}, windupAtDrift = {-1};
		context.runAtEveryTick(() -> {
			context.assertTrue(named.isAlive() && named.getTarget() == player
					&& named.isValidLiveTarget(player) && !player.isCreative() && !player.isSpectator(),
					"the same real Survival pursuit must own the overhead clearance");
			if (driftAt[0] < 0L && traversal.isBreachActive()
					&& traversal.getActiveBreakWindupTicks() > 0) {
				context.assertTrue(named.isOnGround() && named.getBlockPos().equals(absoluteSource)
						&& CrossedTerrainCoordinator.ownsClaim(named, absoluteRoof, absoluteSource)
						&& context.getBlockState(roof).isOf(Blocks.STONE)
						&& traversal.getFreshProbeCount() >= 2L && traversal.isEscalationConfirmed(),
						"must start the real exact overhead BREAK with a fresh failed pursuit and source claim: "
								+ traversal.getDebugSummary());
				driftAt[0] = context.getTick();
				probesAtDrift[0] = traversal.getFreshProbeCount();
				startsAtDrift[0] = traversal.getBreachStarts();
				windupAtDrift[0] = traversal.getActiveBreakWindupTicks();
				context.assertTrue(startsAtDrift[0] == 1, "only one exact clearance may start");
				player.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(movedTarget)), 0.0F, 0.0F);
				player.setOnGround(true);
				return;
			}
			if (driftAt[0] >= 0L) {
				context.assertTrue(traversal.getBreachStarts() == startsAtDrift[0],
						"one-block same-player movement must not restart the overhead break: " + traversal.getDebugSummary());
				assertPillarArenaShellIntact(context);
				if (context.getBlockState(roof).isAir()) {
					context.assertTrue(traversal.getFreshProbeCount() > probesAtDrift[0],
							"actual mutation requires a newly admitted live probe after player motion");
					context.assertTrue(named.getBuildBlocksAvailable() == initialBudget,
							"the real clearance must not debit a construction support");
					CrossedNomad.LOGGER.info("P43_OVERHEAD_BREAK_RESULT placed={} drift={} complete={} windup={} starts={} probes={}",
							absoluteRoof, driftAt[0], context.getTick(), windupAtDrift[0],
							startsAtDrift[0], traversal.getFreshProbeCount());
					named.discard(); player.discard(); context.complete(); return;
				}
				context.assertTrue(traversal.isBreachActive()
						&& CrossedTerrainCoordinator.ownsClaim(named, absoluteRoof, absoluteSource)
						&& traversal.getActiveBreakWindupTicks() >= windupAtDrift[0],
						"the original initialized break, windup and claim must survive the bounded target drift: "
								+ traversal.getDebugSummary());
			}
			if (context.getTick() == 600L) {
				context.throwGameTestException("real overhead clearance did not commit after target drift: drift="
						+ driftAt[0] + " " + traversal.getDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "p43_active_overhead_break_continuous_runner",
			tickLimit = 640, required = true)
	public void namedActiveOverheadPillarClearanceSurvivesSustainedSupportedRunnerMotion(TestContext context) {
		preparePillarArena(context);
		BlockPos source = new BlockPos(2, FEET_Y, 2);
		BlockPos roof = source.up(2);
		BlockPos initialTarget = new BlockPos(5, FEET_Y + 4, 2);
		BlockPos finalTarget = initialTarget.east(6);
		// Extend only the real upper deck; the original protected lower shaft,
		// sole overhead clearance and exact pillar source remain unchanged.
		for (int x = 7; x <= 13; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FEET_Y + 3, z), Blocks.STONE);
				for (int y = FEET_Y + 4; y <= FEET_Y + 8; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		context.setBlockState(roof, Blocks.STONE);
		BlockPos absoluteSource = context.getAbsolutePos(source);
		BlockPos absoluteRoof = context.getAbsolutePos(roof);
		BlockPos absoluteStart = context.getAbsolutePos(initialTarget);
		keepPursuitChunksEntityTicking(context, absoluteSource, context.getAbsolutePos(finalTarget));
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(Vec3d.ofBottomCenter(absoluteStart), 0.0F, 0.0F);
		player.setInvulnerable(true);
		player.setOnGround(true);
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, source);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		var traversal = named.getTraversalGoal();
		int initialBudget = named.getBuildBlocksAvailable();
		long[] driftAt = {-1L}, beyondFourAt = {-1L}, probesBeyondFour = {-1L};
		int[] startsAtDrift = {-1}, previousWindup = {-1};
		double startX = absoluteStart.getX() + 0.5D;
		context.runAtEveryTick(() -> {
			context.assertTrue(named.isAlive() && named.getTarget() == player
					&& named.isValidLiveTarget(player) && !player.isCreative() && !player.isSpectator(),
					"must preserve the same live Survival target throughout the original exact clearance");
			if (driftAt[0] < 0L && traversal.isBreachActive() && traversal.getActiveBreakWindupTicks() > 0) {
				context.assertTrue(named.isOnGround() && named.getBlockPos().equals(absoluteSource)
						&& CrossedTerrainCoordinator.ownsClaim(named, absoluteRoof, absoluteSource)
						&& context.getBlockState(roof).isOf(Blocks.STONE)
						&& traversal.getFreshProbeCount() >= 2L && traversal.isEscalationConfirmed(),
						"must observe a genuine initialized overhead BREAK and real claim before moving the runner");
				driftAt[0] = context.getTick();
				startsAtDrift[0] = traversal.getBreachStarts();
				previousWindup[0] = traversal.getActiveBreakWindupTicks();
				context.assertTrue(startsAtDrift[0] == 1, "the exact clearance starts only once");
			}
			if (driftAt[0] >= 0L) {
				context.assertTrue(traversal.getBreachStarts() == startsAtDrift[0],
						"continuous supported movement must not restart the original exact BREAK: " + traversal.getDebugSummary());
				assertPillarArenaShellIntact(context);
				if (context.getBlockState(roof).isAir()) {
					context.assertTrue(beyondFourAt[0] >= 0L && player.getX() - startX >= 5.0D
							&& traversal.getFreshProbeCount() > probesBeyondFour[0],
							"must sustain >4 cumulative runner drift and commit only after a new live probe");
					context.assertTrue(named.getBuildBlocksAvailable() == initialBudget,
							"exact overhead clearance cannot debit a construction block");
					CrossedNomad.LOGGER.info("P43_OVERHEAD_CONTINUOUS_RESULT block={} drift={} beyondFour={} complete={} travel={} starts={}",
							absoluteRoof, driftAt[0], beyondFourAt[0], context.getTick(), player.getX() - startX, startsAtDrift[0]);
					named.discard(); player.discard(); context.complete(); return;
				}
				context.assertTrue(traversal.isBreachActive()
						&& CrossedTerrainCoordinator.ownsClaim(named, absoluteRoof, absoluteSource)
						&& traversal.getActiveBreakWindupTicks() >= previousWindup[0],
						"no replacement action, lost claim or windup reset is allowed during the continuous course");
				previousWindup[0] = traversal.getActiveBreakWindupTicks();
				if (player.getX() - startX > 4.0D && beyondFourAt[0] < 0L) {
					beyondFourAt[0] = context.getTick();
					probesBeyondFour[0] = traversal.getFreshProbeCount();
				}
				// Same grounded deck, at most 0.28 blocks per actual tick, just
				// as the W11 runner crosses adjacent target cells over its windup.
				double nextX = Math.min(startX + 6.0D, player.getX() + 0.28D);
				player.refreshPositionAndAngles(nextX, player.getY(), player.getZ(), 0.0F, 0.0F);
				player.setOnGround(true);
				context.assertTrue(CrossedNavigationHelper.isValidGroundPos(context.getWorld(), player.getBlockPos()),
						"every moving runner sample must be supported by the real upper deck");
			}
			if (context.getTick() == 600L) {
				context.throwGameTestException("continuous overhead clearance never completed: " + traversal.getDebugSummary());
			}
		});
	}

	private static void preparePillarArena(TestContext context) {
		int topY = FEET_Y + 8;
		for (int x = 0; x <= 7; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 7; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(7, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= 6; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 3; x <= 6; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y + 4, z), Blocks.STONE);
			}
		}

		// A protected one-cell shaft forces true vertical construction. Its east
		// wall doubles as the upper platform edge. Three supports reach its step
		// height; the final block of elevation is a normal jump onto the existing
		// ledge, which verifies the planner stops building as soon as it can exit.
		for (int y = FEET_Y; y <= FEET_Y + 3; y++) {
			context.setBlockState(new BlockPos(1, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(2, y, 1), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(2, y, 3), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(3, y, 2), Blocks.BEDROCK);
		}
	}

	private static int countPillarColumnBlocks(TestContext context) {
		int count = 0;
		for (int y = FEET_Y; y <= FEET_Y + 3; y++) {
			if (context.getBlockState(new BlockPos(2, y, 2)).isOf(Blocks.COBBLESTONE)) {
				count++;
			}
		}
		return count;
	}

	private static int countPillarArenaCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 7; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FEET_Y + 8; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static String pillarBlockPositions(TestContext context) {
		List<Integer> positions = new ArrayList<>(4);
		for (int y = FEET_Y; y <= FEET_Y + 3; y++) {
			if (context.getBlockState(new BlockPos(2, y, 2)).isOf(Blocks.COBBLESTONE)) {
				positions.add(y);
			}
		}
		return positions.toString();
	}

	private static void assertPillarArenaShellIntact(TestContext context) {
		for (int y = FEET_Y; y <= FEET_Y + 3; y++) {
			for (BlockPos pos : List.of(
					new BlockPos(1, y, 2),
					new BlockPos(2, y, 1),
					new BlockPos(2, y, 3),
					new BlockPos(3, y, 2))) {
				context.assertTrue(context.getBlockState(pos).isOf(Blocks.BEDROCK),
						"the protected pillar shaft must remain intact");
			}
		}
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "budget_recovery",
			tickLimit = 4200)
	public void exhaustedBuilderRecoversAndFinishesRequiredBridge(TestContext context) {
		prepareContentionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				target,
				UUID.randomUUID());
		int drained = 0;
		while (hunter.consumeBuildBlock()) {
			drained++;
		}
		context.assertEquals(drained, hunter.getMaxBuildBlocks(),
				"the recovery fixture must begin with the complete Hunter budget exhausted");
		context.assertEquals(hunter.getBuildBlocksAvailable(), 0,
				"the recovery fixture must begin at zero available blocks");

		long startedAt = hunter.getWorld().getTime();
		List<Long> placementTimes = new ArrayList<>(5);
		List<String> stateHistory = new ArrayList<>(20);
		int[] lastBridgeCount = {0};
		double safeRouteY = context.getAbsolutePos(new BlockPos(2, FEET_Y, 3)).getY();

		context.runAtEveryTick(() -> {
			if (context.getTick() % 100L == 0L) {
				stateHistory.add(context.getTick()
						+ ":pos=" + hunter.getBlockPos().toShortString()
						+ ",bridge=" + countContentionBridgeBlocks(context)
						+ "," + hunter.getBuildBlockBudgetDebugSummary()
						+ "," + hunter.getTerrainDebugSummary());
				if (stateHistory.size() > 20) {
					stateHistory.removeFirst();
				}
			}
			if (hunter.getY() < safeRouteY - 0.75D) {
				context.throwGameTestException(boundedDiagnostic(
						"budget builder left verified route before support: tick=" + context.getTick()
								+ " pos=" + hunter.getPos()
								+ " velocity=" + hunter.getVelocity()
								+ " ground=" + hunter.isOnGround()
								+ " collision=" + hunter.horizontalCollision
								+ " bridge=" + countContentionBridgeBlocks(context)
								+ bridgeBlockPositions(context)
								+ " " + hunter.getBuildBlockBudgetDebugSummary()
								+ " terrain=" + hunter.getTerrainDebugSummary()));
			}
			long elapsed = hunter.getWorld().getTime() - startedAt;
			int bridgeBlocks = countContentionBridgeBlocks(context);
			if (bridgeBlocks > 0 && elapsed < 600L) {
				context.throwGameTestException("zero-budget Hunter placed before recovery: elapsed="
						+ elapsed + " bridge=" + bridgeBlocks);
			}
			if (bridgeBlocks != lastBridgeCount[0]) {
				context.assertEquals(
						bridgeBlocks,
						lastBridgeCount[0] + 1,
						"a renewable budget must commit at most one new support per recovery");
				placementTimes.add(elapsed);
				lastBridgeCount[0] = bridgeBlocks;
			}

			if (hasReachedContentionExit(context, hunter)) {
				context.assertTrue(hunter.getTarget() == target,
						"the Hunter must retain its exact live objective through budget recovery");
				context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
						"the zero-budget Hunter must finish one bounded shared route");
				context.assertEquals(countContentionCobblestone(context), bridgeBlocks,
						"budget recovery must not create an escape pillar or parallel route");
				context.assertEquals(placementTimes.size(), bridgeBlocks,
						"every bridge support must consume one separately recovered block");
				for (int index = 1; index < placementTimes.size(); index++) {
					context.assertTrue(
							placementTimes.get(index) - placementTimes.get(index - 1) >= 580L,
							"successive recovered placements must remain paced by the 600-tick default");
				}
				context.complete();
			}

				if (context.getTick() == 4000L) {
					context.throwGameTestException(boundedDiagnostic("budget recovery bridge stalled: elapsed="
							+ elapsed
						+ " pos=" + hunter.getPos()
						+ " block=" + hunter.getBlockPos().toShortString()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " target=" + (hunter.getTarget() == target)
						+ " bridge=" + bridgeBlocks + bridgeBlockPositions(context)
						+ " cobblestone=" + countContentionCobblestone(context)
						+ contentionCobblestonePositions(context)
						+ " placements=" + placementTimes
						+ " " + hunter.getBuildBlockBudgetDebugSummary()
							+ " terrain=" + hunter.getTerrainDebugSummary()
							+ " history=" + stateHistory));
				}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "mob_griefing",
			tickLimit = 2200)
	public void disabledMobGriefingPreservesTerrainAndBudgetThenResumes(TestContext context) {
		prepareContentionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(CONTENTION_TARGET_X, FEET_Y, 3));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				target,
				UUID.randomUUID());
		hunter.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
				.set(false, hunter.getServer());
		int initialBudget = hunter.getBuildBlocksAvailable();
		int[] phase = {0};
		long[] suspendedAt = {-1L};
		StringBuilder movementTrace = new StringBuilder();

		context.runAtEveryTick(() -> {
			int bridgeBlocks = countContentionBridgeBlocks(context);
            if (context.getTick() % 10L == 0L && movementTrace.length() < 14000) {
                movementTrace.append("\n").append(context.getTick()).append(" phase=").append(phase[0])
                        .append(" pos=").append(toArenaPos(context, hunter.getBlockPos()))
                        .append(" bridge=").append(bridgeBlocks).append(" ").append(hunter.getTerrainDebugSummary());
            }
			if (phase[0] == 0 || phase[0] == 2) {
				context.assertEquals(bridgeBlocks, 0,
						"mobGriefing=false must prevent every planned bridge placement");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
						"a forbidden placement must not consume the Hunter's build budget");
				context.assertTrue(hunter.getTarget() == target,
						"a temporary gamerule restriction must not discard the live pursuit target");
				context.assertTrue(!hasReachedContentionExit(context, hunter),
						"mobGriefing=false must not allow the required chasm to be bypassed");
			}

			if (context.getTick() == 120L && phase[0] == 0) {
				hunter.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
						.set(true, hunter.getServer());
				phase[0] = 1;
			}

			if (phase[0] == 1
					&& bridgeBlocks == 0
					&& hunter.getTerrainDebugSummary().startsWith("terrain PLACE_BRIDGE")) {
				// Revoke authorization after the executor has selected and begun the
				// placement. Commit-time policy must still cancel it atomically.
				hunter.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
						.set(false, hunter.getServer());
				phase[0] = 2;
				suspendedAt[0] = context.getTick();
			}

			if (phase[0] == 2 && context.getTick() >= suspendedAt[0] + 100L) {
				hunter.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
						.set(true, hunter.getServer());
				phase[0] = 3;
			}

			if (phase[0] == 3 && hasReachedContentionExit(context, hunter)) {
				context.assertTrue(bridgeBlocks >= 3 && bridgeBlocks <= 5,
						"reenabling mobGriefing must produce one bounded route across the chasm");
				context.assertEquals(countContentionCobblestone(context), bridgeBlocks,
						"reenabling mobGriefing must resume with one exact bridge and no extra construction");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget - bridgeBlocks,
						"only successful post-enable placements may consume budget");
				context.assertTrue(hunter.getTarget() == target,
						"the Hunter must retain the same target while construction resumes");
				context.complete();
			}

				if (context.getTick() == 2000L) {
					context.throwGameTestException(boundedDiagnostic("mobGriefing recovery stalled: phase="
							+ phase[0]
							+ " suspendedAt=" + suspendedAt[0]
							+ " pos=" + hunter.getBlockPos().toShortString()
							+ " target=" + (hunter.getTarget() == target)
							+ " bridge=" + bridgeBlocks + bridgeBlockPositions(context)
							+ " cobblestone=" + countContentionCobblestone(context)
							+ " available=" + hunter.getBuildBlocksAvailable()
							+ " terrain=" + hunter.getTerrainDebugSummary() + movementTrace));
				}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "shallow_water_escape",
			tickLimit = 1600)
	public void shallowWaterEscapeReachesAndHoldsDryBank(TestContext context) {
		runWaterEscapeScenario(context, "shallow water", 9, 9, 10);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "deep_water_escape",
			tickLimit = 1600)
	public void deepWaterEscapeAscendsBeforeTakingDryBank(TestContext context) {
		runWaterEscapeScenario(context, "deep water", 7, 9, 10);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "v4_deep_water_escape",
			tickLimit = 1600)
	public void v2DeepWaterEscapeReusesVerifiedWaterExitRoute(TestContext context) {
		runWaterEscapeScenario(context, "V2 deep water", 7, 9, 10, true);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "v4_water_exit_mob_griefing",
			tickLimit = 1600)
	public void v2DeepWaterEscapeWorksWithMobGriefingDisabled(TestContext context) {
		context.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
				.set(false, context.getWorld().getServer());
		runWaterEscapeScenario(context, "V2 deep water mobGriefing=false", 7, 9, 10, true, true);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "raised_water_bank",
			tickLimit = 1600)
	public void surfaceWaterEscapeClimbsTwoLevelRaisedBank(TestContext context) {
		runWaterEscapeScenario(context, "raised bank", 9, 9, 11);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "deep_powder_snow_escape",
			tickLimit = 1800)
	public void deeplyEmbeddedPowderSnowHunterEscapesToDryTerrain(TestContext context) {
		runPowderSnowEscape(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_powder_snow_escape", tickLimit = 1800)
	public void v2EmbeddedPowderSnowHunterEscapesToDryTerrain(TestContext context) {
		runPowderSnowEscape(context, true);
	}

	private static void runPowderSnowEscape(TestContext context, boolean v2) {
		preparePowderSnowEscapeArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(9, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y + 2, 2),
				target,
				UUID.randomUUID());
		if (v2) {
		}
		int initialBudget = hunter.getBuildBlocksAvailable();
		float initialHealth = hunter.getHealth();
		long[] stableDrySince = {-1L};
		boolean[] observedPowderSnow = {false};
		double dryBankX = context.getAbsolutePos(new BlockPos(5, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			BlockPos feet = hunter.getBlockPos();
			boolean touchingPowderSnow = hunter.getWorld().getBlockState(feet).isOf(Blocks.POWDER_SNOW)
					|| hunter.getWorld().getBlockState(feet.down()).isOf(Blocks.POWDER_SNOW);
			observedPowderSnow[0] |= touchingPowderSnow;

			context.assertTrue(hunter.isAlive(), "the powder-snow Hunter must survive its escape");
			context.assertTrue(hunter.getTarget() == target,
					"powder-snow escape must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"powder-snow escape must not consume construction budget");
			context.assertEquals(hunter.getHealth(), initialHealth,
					"the Hunter must escape powder snow before taking freezing damage: pos="
							+ toArenaPos(context, hunter.getBlockPos()) + " frozen=" + hunter.getFrozenTicks()
							+ " navIdle=" + hunter.getNavigation().isIdle());
			context.assertEquals(countPowderSnowArenaCobblestone(context), 0,
					"powder-snow escape must not modify terrain");

			boolean onDryBank = hunter.getX() >= dryBankX
					&& hunter.getY() >= context.getAbsolutePos(new BlockPos(5, FEET_Y, 2)).getY() - 0.25D
					&& !touchingPowderSnow;
			if (onDryBank) {
				if (stableDrySince[0] < 0L) {
					stableDrySince[0] = context.getTick();
				}
			} else {
				stableDrySince[0] = -1L;
			}

			if (stableDrySince[0] >= 0L && context.getTick() >= stableDrySince[0] + 40L) {
				context.assertTrue(observedPowderSnow[0],
						"the fixture must begin with the Hunter physically embedded in powder snow");
				assertPowderSnowArenaIntact(context);
				context.complete();
			}

			if (context.getTick() == 1600L) {
				context.throwGameTestException("deep powder-snow escape stalled: pos="
						+ hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " frozen=" + hunter.getFrozenTicks()
						+ " target=" + (hunter.getTarget() == target)
						+ " stableDrySince=" + stableDrySince[0]
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "powder_escape_safety")
	public void powderSnowPathSafetyAllowsOnlySupportedEscapeToDryGround(TestContext context) {
		preparePowderSnowEscapeArena(context);
		HunterCrossedEntity embedded = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, FEET_Y, 2));
		HunterCrossedEntity dry = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(6, FEET_Y, 2));
		embedded.setAiDisabled(true);
		dry.setAiDisabled(true);
		Path escape = powderEscapePath(context, 2, 3, 4, 5, 6);
		context.assertTrue(CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"an embedded actor may use supported powder nodes to reach dry ground");
		context.assertTrue(CrossedNavigationHelper.isImmediateTerrainSafePath(embedded, escape, 3),
				"the immediate safety window must prove the dry exit beyond its usual horizon");
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(dry, powderEscapePath(context, 6, 5, 4, 3), 3),
				"a dry actor must never gain permission to enter powder snow");
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, powderEscapePath(context, 2, 3, 4, 5, 4), 3),
				"an escape route may not re-enter powder snow after reaching dry ground");
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, powderEscapePath(context, 2, 3, 4), 3),
				"a route terminating inside powder snow is not a proven escape");
		int[] overlongPrefix = new int[20];
		for (int index = 0; index < 18; index++) {
			overlongPrefix[index] = 2 + index % 2;
		}
		overlongPrefix[18] = 4;
		overlongPrefix[19] = 5;
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, powderEscapePath(context, overlongPrefix), 3),
				"a dry endpoint beyond the bounded powder prefix cannot certify a wandering route");
		context.setBlockState(new BlockPos(3, FLOOR_Y, 2), Blocks.OAK_SLAB.getDefaultState()
				.with(net.minecraft.state.property.Properties.SLAB_TYPE, net.minecraft.block.enums.SlabType.TOP)
				.with(net.minecraft.state.property.Properties.WATERLOGGED, true));
		context.assertTrue(CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"solid waterlogged support remains safe in the supported powder escape prefix");
		context.setBlockState(new BlockPos(3, FLOOR_Y, 2), Blocks.WATER);
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"fluid without solid support cannot certify escape");
		context.setBlockState(new BlockPos(3, FLOOR_Y, 2), Blocks.AIR);
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"powder snow cannot substitute for missing solid support");
		context.setBlockState(new BlockPos(3, FLOOR_Y, 2), Blocks.MAGMA_BLOCK);
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"escaping powder snow must not permit other hazards");
		context.setBlockState(new BlockPos(3, FLOOR_Y, 2), Blocks.STONE);
		context.setBlockState(new BlockPos(3, FEET_Y + 1, 2), Blocks.BEDROCK);
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"a blocked body aperture remains unsafe during escape");
		context.setBlockState(new BlockPos(3, FEET_Y + 1, 2), Blocks.POWDER_SNOW);
		embedded.setPathfindingPenalty(PathNodeType.POWDER_SNOW, -1.0F);
		context.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafePath(embedded, escape, 3),
				"an explicit negative node penalty still forbids the route");
		embedded.discard(); dry.discard(); context.complete();
	}

	private static Path powderEscapePath(TestContext context, int... xs) {
		List<PathNode> nodes = new ArrayList<>();
		for (int x : xs) {
			BlockPos pos = context.getAbsolutePos(new BlockPos(x, FEET_Y, 2));
			PathNode node = new PathNode(pos.getX(), pos.getY(), pos.getZ());
			node.type = x <= 4 ? PathNodeType.POWDER_SNOW : PathNodeType.WALKABLE;
			nodes.add(node);
		}
		return new Path(nodes, nodes.get(nodes.size() - 1).getBlockPos(), true);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "irregular_natural_detour",
			tickLimit = 1600)
	public void unevenSlabStairDetourBeatsShortBridge(TestContext context) {
		prepareIrregularDetourArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] enteredDetour = {false};
		long[] landingAt = {-1L};
		double detourStartX = context.getAbsolutePos(new BlockPos(4, FEET_Y, 3)).getX();
		double detourEndX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 3)).getX();
		double detourLaneZ = context.getAbsolutePos(new BlockPos(4, FEET_Y, 3)).getZ() + 0.15D;
		double landingX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "irregular-detour Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"natural contour traversal must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a usable natural contour must not consume build budget");
			context.assertEquals(countIrregularArenaCobblestone(context), 0,
					"the shorter bridge opportunity must remain unused while a natural route exists");

			if (hunter.getX() >= detourStartX
					&& hunter.getX() <= detourEndX
					&& hunter.getZ() >= detourLaneZ) {
				enteredDetour[0] = true;
			}
			boolean onFarPlatform = hunter.getX() >= landingX;
			if (onFarPlatform && landingAt[0] < 0L) {
				landingAt[0] = context.getTick();
			}

			if (landingAt[0] >= 0L && context.getTick() >= landingAt[0] + 40L) {
				context.assertTrue(onFarPlatform,
						"the Hunter must remain on the far platform after the uneven contour");
				context.assertTrue(enteredDetour[0],
						"the fixture must physically traverse the slab/stair detour");
				assertIrregularDetourUnmodified(context);
				context.complete();
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException("irregular natural detour stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " velocity=" + hunter.getVelocity()
						+ " enteredDetour=" + enteredDetour[0]
						+ " landingAt=" + landingAt[0]
						+ " target=" + (hunter.getTarget() == target)
						+ " available=" + hunter.getBuildBlocksAvailable()
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "partial_collision_detour",
			tickLimit = 1200)
	public void fenceAndPaneObstaclesUseNaturalDetourWithoutDamage(TestContext context) {
		preparePartialCollisionDetourArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 3));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		long[] farSideSince = {-1L};
		double farSideX = context.getAbsolutePos(new BlockPos(9, FEET_Y, 3)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "partial-collision Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"partial-collision detour must retain the exact target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"fence and pane detours must not spend construction budget");
			assertPartialCollisionObstaclesUnmodified(context);

			if (hunter.getX() >= farSideX) {
				if (farSideSince[0] < 0L) {
					farSideSince[0] = context.getTick();
				}
			} else {
				farSideSince[0] = -1L;
			}

			if (farSideSince[0] >= 0L && context.getTick() >= farSideSince[0] + 30L) {
				assertNoPartialCollisionConstruction(context);
				context.complete();
			}

			if (context.getTick() == 1000L) {
				context.throwGameTestException("partial-collision detour stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " velocity=" + hunter.getVelocity()
						+ " farSideSince=" + farSideSince[0]
						+ " target=" + (hunter.getTarget() == target)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "hazardous_natural_detour",
			tickLimit = 1600)
	public void magmaFieldUsesLoadedNaturalDetourWithoutDamage(TestContext context) {
		prepareHazardDetourArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 3));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 3),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		float initialHealth = hunter.getHealth();
		boolean[] enteredDetour = {false};
		double hazardStartX = context.getAbsolutePos(new BlockPos(5, FEET_Y, 3)).getX() - 0.25D;
		double hazardEndX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 3)).getX() + 1.25D;
		double centerZ = context.getAbsolutePos(new BlockPos(5, FEET_Y, 3)).getZ() + 0.5D;
		double farSideX = context.getAbsolutePos(new BlockPos(9, FEET_Y, 3)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "hazard-detour Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"hazard avoidance must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a loaded safe detour must not consume construction budget");
			context.assertEquals(hunter.getHealth(), initialHealth,
					"the Hunter must not walk across and take damage from the avoidable magma field");
			assertNoPartialCollisionConstruction(context);
			assertHazardFieldIntact(context);

			if (hunter.getX() >= hazardStartX
					&& hunter.getX() <= hazardEndX
					&& Math.abs(hunter.getZ() - centerZ) >= 0.75D) {
				enteredDetour[0] = true;
			}
			if (hunter.getX() >= farSideX) {
				context.assertTrue(enteredDetour[0],
						"the fixture must observe traversal through a safe side lane");
				context.complete();
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException("hazard detour stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " enteredDetour=" + enteredDetour[0]
						+ " health=" + hunter.getHealth()
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "dynamic_shared_breach",
			tickLimit = 2400)
	public void movingPartyRecoversFromDynamicWallWithOneExactBreach(TestContext context) {
		prepareDynamicBreachArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		UUID partyId = UUID.randomUUID();
		List<HunterCrossedEntity> hunters = List.of(
				spawnHunter(context, new BlockPos(2, FEET_Y, 1), target, partyId),
				spawnHunter(context, new BlockPos(2, FEET_Y, 2), target, partyId),
				spawnHunter(context, new BlockPos(2, FEET_Y, 3), target, partyId));
		int[] initialBudgets = hunters.stream().mapToInt(HunterCrossedEntity::getBuildBlocksAvailable).toArray();
		boolean[] barrierInserted = {false};
		boolean[] sawBreakAction = {false};
		boolean[] sawBreakSwing = {false};
		long[] insertionTick = {-1L};
		double startX = context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)).getX() + 0.5D;
		double barrierX = context.getAbsolutePos(new BlockPos(6, FEET_Y, 2)).getX() + 0.5D;
		double farPlatformX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			if (!barrierInserted[0]) {
				boolean advancing = hunters.stream().anyMatch(hunter -> hunter.getX() >= startX + 0.2D);
				boolean safelyBeforeWall = hunters.stream().allMatch(hunter -> hunter.getX() < barrierX - 0.8D);
				if (advancing && safelyBeforeWall) {
					insertDynamicBreachWall(context);
					barrierInserted[0] = true;
					insertionTick[0] = context.getTick();
					}
					if (context.getTick() == 100L) {
						context.throwGameTestException(boundedDiagnostic(
								"dynamic breach fixture never observed a moving pre-obstruction path: "
										+ summarizeActors(hunters, target)));
				}
				return;
			}

			for (int index = 0; index < hunters.size(); index++) {
				HunterCrossedEntity hunter = hunters.get(index);
				context.assertTrue(hunter.isAlive(), "dynamic-breach Hunter " + index + " must remain alive");
				context.assertTrue(hunter.getTarget() == target,
						"dynamic obstruction recovery must retain every party member's live target");
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudgets[index],
						"shared mining must not consume construction budget");
				if (hunter.getTerrainDebugSummary().startsWith("terrain BREAK")) {
					sawBreakAction[0] = true;
					sawBreakSwing[0] |= hunter.handSwinging;
				}
			}
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"a directly mineable obstruction must not trigger escape construction");

			long reached = hunters.stream().filter(hunter -> hunter.getX() >= farPlatformX).count();
			if (reached == hunters.size()) {
				context.assertTrue(sawBreakAction[0],
						"the dynamic fixture must exercise the shared BREAK executor");
				context.assertTrue(sawBreakSwing[0],
						"breach execution must publish the server-authoritative hand-swing state");
				context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y, 2)).isAir(),
						"the breach must clear the required feet cell");
				context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isAir(),
						"the breach must clear the required head cell");
				context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 2, 2)).isOf(Blocks.DIRT),
						"the breach must preserve the unnecessary upper block");
				assertDynamicBreachShellIntact(context);
				context.complete();
			}

				if (context.getTick() == 2200L) {
					context.throwGameTestException(boundedDiagnostic("dynamic shared breach stalled: insertedAt="
							+ insertionTick[0]
							+ " reached=" + reached + "/" + hunters.size()
							+ " wall=" + dynamicBreachWallSummary(context)
							+ " sawBreak=" + sawBreakAction[0]
							+ " breakSwing=" + sawBreakSwing[0]
							+ " actors=" + summarizeActors(hunters, target)));
				}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "staged_natural_tunnel",
			tickLimit = 3600)
	public void hunterMinesBoundedThreeColumnNaturalTunnel(TestContext context) {
		prepareNaturalTunnelArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBreakRecovery = {false};
		double farPlatformX = context.getAbsolutePos(new BlockPos(8, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "natural-tunnel Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"staged natural mining must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a mineable natural tunnel must never consume construction budget");
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"the protected tunnel envelope must not produce pillars or side routes");
			sawBreakRecovery[0] |= hunter.isTerrainBreakRecoveryActive();

			if (hunter.getX() >= farPlatformX) {
				for (int x = 5; x <= 7; x++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y, 2)).isAir(),
							"the tunnel must clear the exact feet cell at x=" + x);
					context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y + 1, 2)).isAir(),
							"the tunnel must clear the exact head cell at x=" + x);
					context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y + 2, 2)).isOf(Blocks.DIRT),
							"the tunnel must preserve unnecessary overburden at x=" + x);
				}
				context.assertTrue(sawBreakRecovery[0],
						"six staged breaks must exercise the configured consecutive-break recovery");
				assertNaturalTunnelEnvelopeIntact(context);
				context.complete();
			}

			if (context.getTick() == 3400L) {
				context.throwGameTestException("staged natural tunnel stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " target=" + (hunter.getTarget() == target)
						+ " recovery=" + sawBreakRecovery[0]
						+ " wall=" + naturalTunnelSummary(context)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "future_protected_tunnel",
			tickLimit = 1000)
	public void futureProtectedTunnelCellPreventsEveryEarlierBreak(TestContext context) {
		prepareNaturalTunnelArena(context);
		context.setBlockState(new BlockPos(7, FEET_Y, 2), Blocks.REINFORCED_DEEPSLATE);
		context.setBlockState(new BlockPos(7, FEET_Y + 1, 2), Blocks.REINFORCED_DEEPSLATE);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		double protectedBarrierX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.5D;
		boolean[] sawPlannerRejection = {false};

		context.runAtEveryTick(() -> {
			sawPlannerRejection[0] |= hunter.getTraversalGoal().getFreshProbeCount() >= 2
					&& hunter.getTraversalGoal().isEscalationConfirmed();
			context.assertTrue(hunter.isAlive(), "future-protection Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"an impossible protected tunnel must not erase a still-valid target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a protected future tunnel stage must not consume construction budget");
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"a protected future tunnel stage must not trigger fallback construction");
			context.assertTrue(hunter.getX() < protectedBarrierX,
					"the Hunter must not clip or teleport through the protected tunnel terminus");
			assertFutureProtectedTunnelIntact(context);

			if (context.getTick() >= 700L) {
				context.assertTrue(sawPlannerRejection[0],
						"future-protection fixture must execute the production planner and reject the protected route");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction()
						&& !hunter.getTraversalGoal().hasPendingBreach()
						&& hunter.getTraversalGoal().getConstructionStarts() == 0
						&& hunter.getTraversalGoal().getBreachStarts() == 0,
						"future-protection rejection must not start or retain terrain mutation work");
				context.complete();
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "bridge_protected_dead_end",
			tickLimit = 1000)
	public void protectedDeadEndPreventsBlindBridgeToNaturalIsland(TestContext context) {
		runProtectedBridgeDeadEnd(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_bridge_protected_dead_end", tickLimit = 1000)
	public void v2ProtectedDeadEndPreventsBlindBridgeToNaturalIsland(TestContext context) {
		runProtectedBridgeDeadEnd(context, true);
	}

	private static void runProtectedBridgeDeadEnd(TestContext context, boolean v2) {
		prepareBridgeProtectedDeadEndArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(7, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		if (v2) {
		}
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] exercisedProduction = {false};

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "protected-dead-end Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"a protected bridge dead end must not erase a still-valid target");
			exercisedProduction[0] |= hunter.getTraversalGoal().getFreshProbeCount() >= 2
					&& hunter.getTraversalGoal().isEscalationConfirmed();
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a bridge toward a proven protected dead end must not spend construction budget");
			context.assertTrue(context.getBlockState(new BlockPos(2, FLOOR_Y, 2)).isAir(),
					"a natural island without a usable continuation must not authorize a blind bridge");
			context.assertTrue(toArenaPos(context, hunter.getBlockPos()).getX() < 5,
					"the Hunter must not clip or teleport through the protected dead end");
			assertBridgeProtectedDeadEndIntact(context);

			if (context.getTick() >= 700L) {
				context.assertTrue(exercisedProduction[0],
						"protected-dead-end fixture must exercise the real traversal/planner before passing");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction()
						&& !hunter.getTraversalGoal().hasPendingBreach()
						&& hunter.getTraversalGoal().getConstructionStarts() == 0
						&& hunter.getTraversalGoal().getBreachStarts() == 0,
						"protected-dead-end rejection must not start or retain terrain mutation work");
				context.complete();
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "falling_column_breach",
			tickLimit = 2800)
	public void hunterWaitsForFallingColumnAndCompletesBoundedBreach(TestContext context) {
		runFallingColumnBreach(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_gravity", tickLimit = 2800)
	public void v2WaitsForFallingColumnAndReplansEachExactBreak(TestContext context) {
		runFallingColumnBreach(context, true);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v4_gravity_cancel", tickLimit = 2800)
	public void v2TargetLossRetainsOnlyCommittedGravityObservation(TestContext context) {
		prepareGravityBreachArena(context, false);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(context, new BlockPos(2, FEET_Y, 2), target, UUID.randomUUID());
		GameTestEntityAccess.clearTargetGoals(hunter); hunter.setTarget(target);
		int[] startsAtLoss = {-1};
		context.runAtEveryTick(() -> {
			var traversal = hunter.getTraversalGoal();
				if (startsAtLoss[0] < 0 && traversal.getDebugSummary().contains("gravity-settling")) {
					startsAtLoss[0] = traversal.getBreachStarts();
					context.assertTrue(!traversal.canStop(),
							"irreversible V2 gravity settlement must not be scheduler-preemptible");
					hunter.setTarget(null);
				CrossedTerrainCoordinator.release(hunter);
				traversal.tick();
				context.assertTrue(traversal.isBreachActive(), "target/lease loss must retain committed settlement observation");
			} else if (startsAtLoss[0] >= 0) {
				context.assertEquals(traversal.getBreachStarts(), startsAtLoss[0], "no further break can start after target loss");
				if (!traversal.isBreachActive()) {
					context.assertTrue(!traversal.hasPendingBreach(), "settlement completion retires the exact task");
					context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isOf(Blocks.SAND)
							|| context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isOf(Blocks.GRAVEL),
							"settled obstruction remains; target loss cannot authorize its next break");
					hunter.discard(); target.discard(); context.complete();
				}
			}
		});
	}

	private static void runFallingColumnBreach(TestContext context, boolean v2) {
		prepareGravityBreachArena(context, false);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		if (v2) {
			GameTestEntityAccess.clearTargetGoals(hunter);
			hunter.setTarget(target);
		}
		boolean[] sawSettlementBarrier = {false};
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawBreakAction = {false};
		boolean[] sawSettledFallingBlockAtHead = {false};
		double farPlatformX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "falling-column Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"gravity settlement and replanning must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"mining a falling column must not consume construction budget: " + hunter.getTerrainDebugSummary());
			context.assertEquals(countGravityArenaCobblestone(context), 0,
					"a directly mineable falling column must not trigger escape construction");

			if (hunter.getTerrainDebugSummary().contains("terrain BREAK")) {
				sawBreakAction[0] = true;
			}
			if (context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isOf(Blocks.SAND)
					|| context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isOf(Blocks.GRAVEL)) {
				sawSettledFallingBlockAtHead[0] = true;
			}

			sawSettlementBarrier[0] |= hunter.getTerrainDebugSummary().contains("gravity-settling");
			if (hunter.getX() >= farPlatformX) {
				if (v2) { context.assertTrue(sawSettlementBarrier[0], "V2 must execute the bounded gravity settlement barrier"); }
				context.assertTrue(sawBreakAction[0],
						"the falling-column fixture must exercise the BREAK executor");
				context.assertTrue(sawSettledFallingBlockAtHead[0],
						"at least one falling block must settle into the required head cell before replanning");
				context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y, 2)).isOf(Blocks.DIRT),
						"the staged breach must preserve the usable one-block dirt step");
				for (int y = FEET_Y + 1; y <= FEET_Y + 4; y++) {
					context.assertTrue(context.getBlockState(new BlockPos(6, y, 2)).isAir(),
							"the staged breach must clear only the obstructing gravity column at y=" + y);
				}
				assertGravityBreachShellIntact(context, false);
				if (v2) { hunter.discard(); target.discard(); }
				context.complete();
			}

			if (context.getTick() == 2600L) {
				context.throwGameTestException("falling-column breach stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " target=" + (hunter.getTarget() == target)
						+ " sawBreak=" + sawBreakAction[0]
						+ " sawSettledHead=" + sawSettledFallingBlockAtHead[0]
						+ " column=" + gravityBreachColumnSummary(context)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "fluid_unsafe_falling_column",
			tickLimit = 1000)
	public void adjacentWaterPreventsUnsafeFallingColumnBreach(TestContext context) {
		prepareGravityBreachArena(context, true);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
					target,
					UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] exercisedProduction = {false};

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "fluid-unsafe gravity Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"an unsafe terrain edit must not discard the valid pursuit target");
			exercisedProduction[0] |= hunter.getTraversalGoal().getFreshProbeCount() >= 2
					&& hunter.getTraversalGoal().isEscalationConfirmed();
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a rejected gravity breach must not consume construction budget: pos="
							+ hunter.getBlockPos().toShortString()
							+ " column=" + gravityBreachColumnSummary(context)
							+ " cobblestone=" + countGravityArenaCobblestone(context)
							+ " terrain=" + hunter.getTerrainDebugSummary());
			context.assertEquals(countGravityArenaCobblestone(context), 0,
					"an unsafe gravity column must not be bypassed with destructive construction");
			assertGravityColumnUnchanged(context);
			assertGravityBreachShellIntact(context, true);

			if (context.getTick() >= 700L) {
				context.assertTrue(exercisedProduction[0],
						"fluid-unsafe fixture must exercise the real terrain planner before passing");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction()
						&& !hunter.getTraversalGoal().hasPendingBreach()
						&& hunter.getTraversalGoal().getConstructionStarts() == 0
						&& hunter.getTraversalGoal().getBreachStarts() == 0,
						"fluid-unsafe rejection must not start or retain terrain mutation work");
				context.complete();
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "atomic_door_break_gravity")
	public void atomicDoorBreakGravityTreatsBothDoorHalvesAsRemoved(TestContext context) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(1, FEET_Y, 2));
		hunter.setPersistent();

		BlockPos unsafeLower = new BlockPos(4, FEET_Y + 1, 2);
		placeClosedDoorWithFallingTop(context, unsafeLower, Blocks.MAGMA_BLOCK);
		context.assertTrue(!hasSafePlannedGravityEnvelope(hunter, context.getAbsolutePos(unsafeLower)),
				"breaking the lower half must model removal of the upper half beneath the falling block");
		context.assertTrue(!hasSafePlannedGravityEnvelope(hunter, context.getAbsolutePos(unsafeLower.up())),
				"breaking the upper half must treat the lower companion as fall-through, not a false landing");

		BlockPos safeLower = new BlockPos(8, FEET_Y + 1, 2);
		placeClosedDoorWithFallingTop(context, safeLower, Blocks.STONE);
		context.assertTrue(hasSafePlannedGravityEnvelope(hunter, context.getAbsolutePos(safeLower)),
				"a bounded dry lower-half door break must remain permitted");
		context.assertTrue(hasSafePlannedGravityEnvelope(hunter, context.getAbsolutePos(safeLower.up())),
				"a bounded dry upper-half door break must remain permitted");
		context.complete();
	}

	private static void placeClosedDoorWithFallingTop(TestContext context, BlockPos lower, net.minecraft.block.Block landing) {
		var base = Blocks.OAK_DOOR.getDefaultState()
				.with(DoorBlock.FACING, Direction.EAST)
				.with(DoorBlock.OPEN, false);
		context.setBlockState(lower.down(), landing);
		context.setBlockState(lower, base.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		context.setBlockState(lower.up(), base.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		context.setBlockState(lower.up(2), Blocks.SAND);
		context.setBlockState(lower.up(3), Blocks.AIR);
	}

	private static boolean hasSafePlannedGravityEnvelope(Crossed mob, BlockPos absoluteBreakPos) {
		try {
			Method method = Class.forName("com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor").getDeclaredMethod(
					"hasSafePlannedGravityEnvelope",
					Crossed.class,
					BlockPos.class);
			method.setAccessible(true);
			return (boolean) method.invoke(null, mob, absoluteBreakPos);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect planner gravity safety in GameTest", exception);
		}
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "attached_block_protection",
			tickLimit = 1000)
	public void attachedWallTorchPreventsUselessSupportBreach(TestContext context) {
		runAttachedWallTorchBreach(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "attached_block_valid_detour", tickLimit = 1600)
	public void attachedWallTorchAllowsVerifiedConstructionOverTheWall(TestContext context) {
		runAttachedWallTorchBreach(context, true);
	}

	private static void runAttachedWallTorchBreach(TestContext context, boolean allowDetour) {
		prepareDynamicBreachArena(context);
		insertDynamicBreachWall(context);
		if (!allowDetour) {
			// The original open top permits a valid two-pillar climb over the wall.
			// Close that route and the unrelated descent below the walking floor so
			// this fixture represents an impossible breach through the protected wall.
			for (int x = 1; x <= 11; x++) {
				for (int z = 1; z <= 3; z++) {
					context.setBlockState(new BlockPos(x, FEET_Y + 3, z), Blocks.BEDROCK);
				}
			}
			for (int x = 0; x <= 12; x++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, ARENA_BOTTOM_Y, z), Blocks.BEDROCK);
					context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.BEDROCK);
				}
			}
		}
		BlockPos support = new BlockPos(6, FEET_Y + 1, 2);
		BlockPos torch = support.east();
		context.setBlockState(
				torch,
				Blocks.WALL_TORCH.getDefaultState().with(WallTorchBlock.FACING, Direction.EAST));
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
					target,
					UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] exercisedProduction = {false};
		int[] previousBudget = {initialBudget};
		String[] firstConstruction = {null};

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "attachment-protection Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"rejecting an unsafe attachment breach must preserve the live target");
			if (firstConstruction[0] == null && hunter.getBuildBlocksAvailable() < previousBudget[0]) {
				firstConstruction[0] = "tick=" + context.getTick()
						+ " pos=" + toArenaPos(context, hunter.getBlockPos()).toShortString()
						+ " budget=" + previousBudget[0] + "->" + hunter.getBuildBlocksAvailable()
						+ " cobblestone=" + dynamicBreachCobblestonePositions(context)
						+ " terrain=" + hunter.getTerrainDebugSummary();
			}
			previousBudget[0] = hunter.getBuildBlocksAvailable();
			if (!allowDetour) {
				exercisedProduction[0] |= hunter.getTraversalGoal().getFreshProbeCount() >= 2
						&& hunter.getTraversalGoal().isEscalationConfirmed();
				context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
						"an attachment-protected support must not consume construction budget: "
								+ firstConstruction[0]);
			}
			context.assertTrue(context.getBlockState(support).isOf(Blocks.DIRT),
					"Crossed must not remove a support whose update would pop an attachment");
			context.assertTrue(context.getBlockState(torch).isOf(Blocks.WALL_TORCH),
					"support-dependent wall torches must remain attached and intact");
			context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y, 2)).isOf(Blocks.DIRT),
					"an impossible body-height breach must not damage only its feet block");
			if (allowDetour) {
				if (toArenaPos(context, hunter.getBlockPos()).getX() >= 9) {
					context.assertTrue(hunter.getBuildBlocksAvailable() < initialBudget,
							"the verified detour must use construction while preserving the protected aperture");
					assertDynamicBreachShellIntact(context);
					hunter.discard(); target.discard(); context.complete();
				}
				return;
			}
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"an attachment-protected funnel must not trigger fallback construction");
			assertAttachedWallTorchFloorIntact(context);

			if (context.getTick() >= 700L) {
				context.assertTrue(exercisedProduction[0],
						"attachment-protection fixture must exercise the real terrain planner before passing");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction()
						&& !hunter.getTraversalGoal().hasPendingBreach()
						&& hunter.getTraversalGoal().getConstructionStarts() == 0
						&& hunter.getTraversalGoal().getBreachStarts() == 0,
						"attachment-protection rejection must not start or retain terrain mutation work");
				assertDynamicBreachShellIntact(context);
				context.complete();
			}
		});
	}

	private static void assertAttachedWallTorchFloorIntact(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 4; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, ARENA_BOTTOM_Y, z)).isOf(Blocks.BEDROCK),
						"the sealed attachment-protection lower boundary must remain intact");
				context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.BEDROCK),
						"the sealed attachment-protection walking floor must remain intact");
			}
		}
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "stale_gate_plan",
			tickLimit = 1600)
	public void externallyOpenedGateCancelsStaleActionWithoutDamage(TestContext context) {
		prepareGateArena(context);
		BlockPos gatePos = new BlockPos(6, FEET_Y, 2);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawPlannedOpen = {false};
		boolean[] externallyOpened = {false};
		double farPlatformX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "stale-gate Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"external gate opening must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"opening or traversing a gate must not consume construction budget");
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"a permitted openable gate must never trigger fallback construction");

			if (!externallyOpened[0] && hunter.getTerrainDebugSummary().startsWith("terrain OPEN")) {
				sawPlannedOpen[0] = true;
				context.setBlockState(
						gatePos,
						context.getBlockState(gatePos).with(FenceGateBlock.OPEN, true));
				externallyOpened[0] = true;
			}

			if (externallyOpened[0]) {
				context.assertTrue(context.getBlockState(gatePos).isOf(Blocks.OAK_FENCE_GATE),
						"a stale OPEN plan must preserve the gate block");
				context.assertTrue(context.getBlockState(gatePos).get(FenceGateBlock.OPEN),
						"a stale OPEN plan must preserve the externally opened state");
			}

			if (hunter.getX() >= farPlatformX) {
				context.assertTrue(sawPlannedOpen[0],
						"the stale-gate fixture must first observe a planned OPEN action");
				context.assertTrue(externallyOpened[0],
						"the fixture must open the gate during the action windup");
				assertGateArenaShellIntact(context);
				context.complete();
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException("stale gate plan stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " target=" + (hunter.getTarget() == target)
						+ " sawOpen=" + sawPlannedOpen[0]
						+ " externallyOpened=" + externallyOpened[0]
						+ " gate=" + context.getBlockState(gatePos)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "open_permission_race", tickLimit = 700)
	public void losingLeaderPermissionDuringOpenWindupLeavesGateClosed(TestContext context) {
		prepareGateArena(context);
		BlockPos gatePos = new BlockPos(6, FEET_Y, 2);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		ScatteredCrossedEntity scattered = context.spawnEntity(
				ModEntities.SCATTERED_CROSSED,
				new BlockPos(2, FEET_Y, 2));
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)),
				target.getBlockPos());
		scattered.setPersistent();
		scattered.makeHuntLeader(scattered.getRandom(), false);
		scattered.setHuntingPartyId(UUID.randomUUID());
		scattered.setTarget(target);
		long[] demotedAt = {-1L};

		context.runAtEveryTick(() -> {
			if (demotedAt[0] < 0L && scattered.getTerrainDebugSummary().startsWith("terrain OPEN")) {
				context.assertTrue(scattered.isHuntLeader(),
						"the fixture must begin OPEN while Scattered has leader-only permission");
				scattered.finishHuntingAssignment();
				demotedAt[0] = context.getTick();
			}

			if (demotedAt[0] >= 0L) {
				context.assertTrue(!scattered.isHuntLeader(), "the OPEN windup permission must remain revoked");
				context.assertTrue(context.getBlockState(gatePos).isOf(Blocks.OAK_FENCE_GATE),
						"permission loss must not destroy the gate during OPEN cancellation");
				context.assertTrue(!context.getBlockState(gatePos).get(FenceGateBlock.OPEN),
						"permission loss during windup must prevent the stale OPEN commit");
				if (context.getTick() >= demotedAt[0] + 8L) {
					context.complete();
				}
			}

			if (context.getTick() == 600L) {
				context.throwGameTestException("leader-only OPEN fixture never reached windup: terrain="
						+ scattered.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "door_traversal",
			tickLimit = 1600)
	public void ordinaryNavigationOpensDoorAndPreservesBothHalves(TestContext context) {
		prepareDoorArena(context);
		BlockPos lowerDoorPos = new BlockPos(6, FEET_Y, 2);
		BlockPos upperDoorPos = lowerDoorPos.up();
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] observedOpenDoor = {false};
		double farPlatformX = context.getAbsolutePos(new BlockPos(7, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "stale-door Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"external door opening must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"opening or traversing a door must not consume construction budget");
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"a permitted door must never trigger fallback construction");

			if (context.getBlockState(lowerDoorPos).isOf(Blocks.OAK_DOOR)
					&& context.getBlockState(upperDoorPos).isOf(Blocks.OAK_DOOR)
					&& context.getBlockState(lowerDoorPos).get(DoorBlock.OPEN)
					&& context.getBlockState(upperDoorPos).get(DoorBlock.OPEN)) {
				observedOpenDoor[0] = true;
				assertOpenDoorHalf(context, lowerDoorPos, DoubleBlockHalf.LOWER);
				assertOpenDoorHalf(context, upperDoorPos, DoubleBlockHalf.UPPER);
			}

			if (hunter.getX() >= farPlatformX) {
				context.assertTrue(observedOpenDoor[0],
						"ordinary door-aware navigation must open both paired halves before crossing");
				assertOpenDoorHalf(context, lowerDoorPos, DoubleBlockHalf.LOWER);
				assertOpenDoorHalf(context, upperDoorPos, DoubleBlockHalf.UPPER);
				assertGateArenaShellIntact(context);
				context.complete();
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException("stale door plan stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " target=" + (hunter.getTarget() == target)
						+ " observedOpenDoor=" + observedOpenDoor[0]
						+ " lower=" + context.getBlockState(lowerDoorPos)
						+ " upper=" + context.getBlockState(upperDoorPos)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "peaceful_terrain_suppression",
			tickLimit = 400)
	public void peacefulRemovesHunterBeforeAnyTerrainMutation(TestContext context) {
		prepareBridgeArena(context);
		VillagerEntity target = spawnStationaryTarget(context);
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(1, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		hunter.getServer().setDifficulty(Difficulty.PEACEFUL, true);

		context.runAtEveryTick(() -> {
			context.assertEquals(countBridgeBlocks(context), 0,
					"Peaceful must prevent every queued terrain placement before hostile removal");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"Peaceful removal must not spend construction budget");
			if (hunter.isRemoved() || !hunter.isAlive()) {
				context.complete();
			}
			if (context.getTick() == 200L) {
				context.throwGameTestException("Peaceful did not remove the Hunter: pos="
						+ hunter.getBlockPos().toShortString()
						+ " alive=" + hunter.isAlive()
						+ " removed=" + hunter.isRemoved()
						+ " bridge=" + countBridgeBlocks(context)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "protected_obstruction",
			tickLimit = 1000)
	public void sealedProtectedBarrierRejectsDamageAndFallbackConstruction(TestContext context) {
		prepareProtectedObstructionArena(context);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(11, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		int initialBudget = hunter.getBuildBlocksAvailable();
		double barrierX = context.getAbsolutePos(new BlockPos(6, FEET_Y, 2)).getX() + 0.5D;
		boolean[] sawPlannerRejection = {false};

		context.runAtEveryTick(() -> {
			sawPlannerRejection[0] |= hunter.getTraversalGoal().getFreshProbeCount() >= 2
					&& hunter.getTraversalGoal().isEscalationConfirmed();
			context.assertTrue(hunter.isAlive(), "protected-obstruction Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					"an unreachable protected route must not erase a still-valid live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"a protected obstruction must not consume construction budget");
			context.assertEquals(countDynamicBreachCobblestone(context), 0,
					"a sealed protected route must not trigger futile fallback construction");
			context.assertTrue(hunter.getX() < barrierX,
					"the Hunter must not clip or teleport through the protected barrier");
			assertProtectedObstructionIntact(context);

			if (context.getTick() >= 700L) {
				context.assertTrue(sawPlannerRejection[0],
						"protected-obstruction fixture must execute the production planner and reject the sealed route");
				context.assertTrue(!hunter.getTraversalGoal().hasPendingConstruction()
						&& !hunter.getTraversalGoal().hasPendingBreach()
						&& hunter.getTraversalGoal().getConstructionStarts() == 0
						&& hunter.getTraversalGoal().getBreachStarts() == 0,
						"protected-obstruction rejection must not start or retain terrain mutation work");
				context.complete();
			}
		});
	}

	private static void prepareProtectedObstructionArena(TestContext context) {
		prepareDynamicBreachArena(context);
		for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
			context.setBlockState(new BlockPos(6, y, 2), Blocks.REINFORCED_DEEPSLATE);
		}
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(x, ARENA_TOP_Y + 1, z), Blocks.BEDROCK);
			}
		}
	}

	private static void assertProtectedObstructionIntact(TestContext context) {
		for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
			context.assertTrue(
					context.getBlockState(new BlockPos(6, y, 2)).isOf(Blocks.REINFORCED_DEEPSLATE),
					"every protected barrier cell must remain intact");
		}
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 4; z++) {
				context.assertTrue(
						context.getBlockState(new BlockPos(x, ARENA_TOP_Y + 1, z)).isOf(Blocks.BEDROCK),
						"the protected test ceiling must remain intact");
			}
		}
	}

	private static void prepareDoorArena(TestContext context) {
		prepareGateArena(context);
		BlockPos lowerDoorPos = new BlockPos(6, FEET_Y, 2);
		var base = Blocks.OAK_DOOR.getDefaultState()
				.with(DoorBlock.FACING, Direction.EAST)
				.with(DoorBlock.OPEN, false);
		context.setBlockState(lowerDoorPos, base.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		context.setBlockState(lowerDoorPos.up(), base.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	private static void assertOpenDoorHalf(
			TestContext context,
			BlockPos pos,
			DoubleBlockHalf expectedHalf) {
		context.assertTrue(context.getBlockState(pos).isOf(Blocks.OAK_DOOR),
				"a stale OPEN plan must preserve both door blocks");
		context.assertEquals(context.getBlockState(pos).get(DoorBlock.HALF), expectedHalf,
				"a stale OPEN plan must preserve the door-half pairing");
		context.assertTrue(context.getBlockState(pos).get(DoorBlock.OPEN),
				"both door halves must retain the externally opened state");
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "stale_trapdoor_drop",
			tickLimit = 1800)
	public void externallyOpenedUnderfootTrapdoorRetiresStaleTaskThenUsesFreshTraversal(TestContext context) {
		prepareTrapdoorDropArena(context);
		BlockPos hatchPos = new BlockPos(4, FEET_Y + 2, 2);
		BlockPos landingPos = new BlockPos(4, FEET_Y, 2);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(8, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(4, FEET_Y + 3, 2),
				target,
				UUID.randomUUID());
		var traversal = hunter.getTraversalGoal();
		int initialBudget = hunter.getBuildBlocksAvailable();
		boolean[] sawOpeningTask = {false};
		boolean[] externallyOpened = {false};
		boolean[] staleTaskRetired = {false};
		boolean[] sawFreshOrdinaryPath = {false};
		boolean[] landedSafely = {false};
		long[] probesAtDrift = {-1L};
		int[] openingStartsAtDrift = {-1};
		double landingY = context.getAbsolutePos(landingPos).getY();
		double lowerExitX = context.getAbsolutePos(new BlockPos(6, FEET_Y, 2)).getX() + 0.1D;

		context.runAtEveryTick(() -> {
			context.assertTrue(hunter.isAlive(), "stale-trapdoor Hunter must survive the bounded drop");
			context.assertTrue(hunter.getTarget() == target,
					"stale-task retirement and fresh hatch traversal must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					"an open-and-drop action must not consume construction budget");
			context.assertEquals(countTrapdoorArenaCobblestone(context), 0,
					"a safe hatch descent must not trigger fallback construction");

			if (!externallyOpened[0]
					&& traversal.isOpeningActive()
					&& !context.getBlockState(hatchPos).get(TrapdoorBlock.OPEN)) {
				sawOpeningTask[0] = true;
				probesAtDrift[0] = traversal.getFreshProbeCount();
				openingStartsAtDrift[0] = traversal.getOpeningStarts();
				context.assertTrue(openingStartsAtDrift[0] > 0,
						"fixture must externally open the hatch only after exact OPEN_AND_DROP has started but before commit");
				context.setBlockState(
						hatchPos,
						context.getBlockState(hatchPos).with(TrapdoorBlock.OPEN, true));
				externallyOpened[0] = true;
			}

			if (externallyOpened[0]) {
				context.assertTrue(context.getBlockState(hatchPos).isOf(Blocks.OAK_TRAPDOOR),
						"external drift must preserve the trapdoor block");
				context.assertTrue(context.getBlockState(hatchPos).get(TrapdoorBlock.OPEN),
						"the externally opened hatch must remain open throughout fresh traversal");
				if (!staleTaskRetired[0] && !traversal.hasPendingOpening() && !traversal.isOpeningActive()) {
					staleTaskRetired[0] = true;
				}
				if (staleTaskRetired[0]) {
					context.assertEquals(traversal.getOpeningStarts(), openingStartsAtDrift[0],
							"fresh ordinary traversal must not restart the stale exact hatch action");
					Path fresh = hunter.getNavigation().getCurrentPath();
					if (traversal.getFreshProbeCount() > probesAtDrift[0]
							&& fresh != null && fresh.reachesTarget()) {
						sawFreshOrdinaryPath[0] = true;
					}
				}
			}

			if (hunter.isOnGround() && Math.abs(hunter.getY() - landingY) <= 0.12D) {
				landedSafely[0] = true;
			}
			if (landedSafely[0] && hunter.getX() >= lowerExitX) {
				context.assertTrue(sawOpeningTask[0],
						"the stale-hatch fixture must observe active uncommitted exact opening before intervention");
				context.assertTrue(externallyOpened[0],
						"the fixture must externally open the hatch during uncommitted exact work");
				context.assertTrue(staleTaskRetired[0],
						"closed-to-open terrain drift must retire the stale exact task");
				context.assertTrue(sawFreshOrdinaryPath[0],
						"a fresh ordinary path must take over after the now-open hatch becomes usable");
				context.assertTrue(!traversal.hasPendingOpening() && !traversal.isOpeningActive(),
						"ordinary traversal must finish without retaining the stale exact opening service");
				assertTrapdoorArenaIntact(context);
				context.complete();
			}

			if (context.getTick() == 1600L) {
				context.throwGameTestException("stale trapdoor drop stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " y=" + hunter.getY()
						+ " onGround=" + hunter.isOnGround()
						+ " target=" + (hunter.getTarget() == target)
						+ " sawOpening=" + sawOpeningTask[0]
						+ " externallyOpened=" + externallyOpened[0]
						+ " retired=" + staleTaskRetired[0]
						+ " freshOrdinaryPath=" + sawFreshOrdinaryPath[0]
						+ " landed=" + landedSafely[0]
						+ " openingStarts=" + traversal.getOpeningStarts()
						+ " probes=" + traversal.getFreshProbeCount()
						+ " hatch=" + context.getBlockState(hatchPos)
						+ " terrain=" + hunter.getTerrainDebugSummary());
			}
		});
	}

	private static void prepareTrapdoorDropArena(TestContext context) {
		int topY = FEET_Y + 6;
		for (int x = 0; x <= 10; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 10; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(10, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 3; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FEET_Y + 2, z), Blocks.STONE);
			}
		}
		for (int y = FEET_Y + 3; y <= topY; y++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(5, y, z), Blocks.BEDROCK);
			}
		}
		context.setBlockState(
				new BlockPos(4, FEET_Y + 2, 2),
				Blocks.OAK_TRAPDOOR.getDefaultState()
						.with(TrapdoorBlock.FACING, Direction.EAST)
						.with(TrapdoorBlock.OPEN, false));
	}

	private static int countTrapdoorArenaCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 10; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FEET_Y + 6; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static void assertTrapdoorArenaIntact(TestContext context) {
		for (int x = 3; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.STONE),
						"the safe lower landing floor must remain intact");
			}
		}
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 3; z++) {
				if (x == 4 && z == 2) {
					continue;
				}
				context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y + 2, z)).isOf(Blocks.STONE),
						"the upper hatch platform must remain intact");
			}
		}
	}

	private static void prepareGateArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}
		for (int x = 1; x <= 11; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
				}
			}
		}
		context.setBlockState(
				new BlockPos(6, FEET_Y, 2),
				Blocks.OAK_FENCE_GATE.getDefaultState()
						.with(FenceGateBlock.FACING, Direction.EAST)
						.with(FenceGateBlock.OPEN, false));
	}

	private static void assertGateArenaShellIntact(TestContext context) {
		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.BEDROCK),
							"the protected gate funnel must remain intact");
				}
			}
		}
	}

	private static void prepareGravityBreachArena(TestContext context, boolean fluidUnsafe) {
		int topY = FEET_Y + 6;
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= topY; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}
		for (int x = 1; x <= 11; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}

		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= topY; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
				}
			}
		}

		context.setBlockState(new BlockPos(6, FEET_Y, 2), Blocks.DIRT);
		context.setBlockState(new BlockPos(6, FEET_Y + 1, 2), Blocks.DIRT);
		context.setBlockState(new BlockPos(6, FEET_Y + 2, 2), Blocks.SAND);
		context.setBlockState(new BlockPos(6, FEET_Y + 3, 2), Blocks.GRAVEL);
		context.setBlockState(new BlockPos(6, FEET_Y + 4, 2), Blocks.SAND);
		if (fluidUnsafe) {
			// This source is adjacent only to the first indirectly falling block. The
			// selected dirt face itself remains apparently breakable, forcing the live
			// gravity envelope to reject the consequential fluid exposure.
			context.setBlockState(new BlockPos(6, FEET_Y + 2, 1), Blocks.WATER);

			// This negative fixture is specifically about rejecting that unsafe breach,
			// not about forbidding the planner from finding a legitimate route around it.
			// Seal the otherwise valid under-floor and over-column construction detours so
			// the only route through the funnel is the protected gravity column itself.
			for (int x = 1; x <= 11; x++) {
				for (int z = 1; z <= 3; z++) {
					context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.BEDROCK);
					context.setBlockState(new BlockPos(x, topY, z), Blocks.BEDROCK);
				}
			}
		}
	}

	private static void assertGravityColumnUnchanged(TestContext context) {
		context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y, 2)).isOf(Blocks.DIRT),
				"unsafe gravity rejection must preserve the feet block");
		context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 1, 2)).isOf(Blocks.DIRT),
				"unsafe gravity rejection must preserve the head block");
		context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 2, 2)).isOf(Blocks.SAND),
				"unsafe gravity rejection must preserve the lower falling block");
		context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 3, 2)).isOf(Blocks.GRAVEL),
				"unsafe gravity rejection must preserve the middle falling block");
		context.assertTrue(context.getBlockState(new BlockPos(6, FEET_Y + 4, 2)).isOf(Blocks.SAND),
				"unsafe gravity rejection must preserve the upper falling block");
	}

	private static void assertGravityBreachShellIntact(TestContext context, boolean fluidUnsafe) {
		int topY = FEET_Y + 6;
		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= topY; y++) {
					if (fluidUnsafe && x == 6 && z == 1 && y == FEET_Y + 2) {
						context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.WATER),
								"the adjacent protected water source must remain contained");
					} else {
						context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.BEDROCK),
								"the gravity-breach funnel shell must remain intact");
					}
				}
			}
		}
	}

	private static int countGravityArenaCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FEET_Y + 6; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static String gravityBreachColumnSummary(TestContext context) {
		List<String> states = new ArrayList<>(5);
		for (int y = FEET_Y; y <= FEET_Y + 4; y++) {
			states.add(y + "=" + context.getBlockState(new BlockPos(6, y, 2)).getBlock().getName().getString());
		}
		return states.toString();
	}

	/**
	 * The village-warning search picks random targets within SEARCH_RADIUS (12) of the warning.
	 * The shared arena's 11x3 interior is far smaller than that, so nearly every pick lands
	 * outside the walls, each unreachable pick records a path failure, and the goal's bounded
	 * MAX_FAILED_PATH_ATTEMPTS budget can clear the investigation well before its 360-tick
	 * duration elapses -- which made the search look unhealthy at random.
	 *
	 * <p>Widen into the z space this structure already owns (EMPTY_STRUCTURE is 8x8x8, and the
	 * shared arena only uses z=0..4) rather than growing in x, where these arenas already
	 * overflow their footprint and overlap their neighbours. Roof the box as well, so the tops
	 * of the bedrock walls stop registering as reachable ground for search candidates.
	 */
	private static void prepareVillageWarningArena(TestContext context) {
		prepareDynamicBreachArena(context);

		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 4; z <= 7; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 7), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 4; z <= 7; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}
		for (int x = 1; x <= 11; x++) {
			for (int z = 4; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, ARENA_TOP_Y + 1, z), Blocks.BEDROCK);
			}
		}
	}

	private static void prepareDynamicBreachArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}
		for (int x = 1; x <= 11; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}

		// Funnel the three-wide staging room into one exact body-height breach lane.
		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
				}
			}
		}
	}

	private static void insertDynamicBreachWall(TestContext context) {
		for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
			context.setBlockState(new BlockPos(6, y, 2), Blocks.DIRT);
		}
	}

	private static void prepareNaturalTunnelArena(TestContext context) {
		prepareDynamicBreachArena(context);
		for (int x = 4; x <= 8; x++) {
			context.setBlockState(new BlockPos(x, FLOOR_Y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(x, FEET_Y + 3, 2), Blocks.BEDROCK);
		}
		for (int x = 5; x <= 7; x++) {
			for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.DIRT);
			}
		}
	}

	private static void assertNaturalTunnelEnvelopeIntact(TestContext context) {
		for (int x = 4; x <= 8; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.BEDROCK),
					"the protected tunnel floor must remain intact at x=" + x);
			context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y + 3, 2)).isOf(Blocks.BEDROCK),
					"the protected tunnel ceiling must remain intact at x=" + x);
		}
		assertDynamicBreachShellIntact(context);
	}

	private static void assertFutureProtectedTunnelIntact(TestContext context) {
		for (int x = 5; x <= 6; x++) {
			for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, y, 2)).isOf(Blocks.DIRT),
						"future protection must preserve earlier tunnel terrain at x=" + x + " y=" + y);
			}
		}
		for (int y = FEET_Y; y <= FEET_Y + 1; y++) {
			context.assertTrue(
					context.getBlockState(new BlockPos(7, y, 2)).isOf(Blocks.REINFORCED_DEEPSLATE),
					"the future protected tunnel cell must remain intact at y=" + y);
		}
		context.assertTrue(context.getBlockState(new BlockPos(7, FEET_Y + 2, 2)).isOf(Blocks.DIRT),
				"the protected terminus must not cause unnecessary overburden damage");
		assertNaturalTunnelEnvelopeIntact(context);
	}

	private static void prepareBridgeProtectedDeadEndArena(TestContext context) {
		for (int x = 0; x <= 8; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 1; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 8; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 1; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 1; y++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(8, y, z), Blocks.BEDROCK);
			}
		}
		for (int x : List.of(0, 1, 3, 6, 7, 8)) {
			context.setBlockState(new BlockPos(x, FLOOR_Y, 2), Blocks.STONE);
		}
		for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
			context.setBlockState(new BlockPos(4, y, 2), Blocks.DIRT);
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 1; y++) {
			context.setBlockState(new BlockPos(5, y, 2), Blocks.REINFORCED_DEEPSLATE);
		}
		context.setBlockState(new BlockPos(4, FEET_Y + 3, 2), Blocks.BEDROCK);
	}

	private static void assertBridgeProtectedDeadEndIntact(TestContext context) {
		for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
			context.assertTrue(context.getBlockState(new BlockPos(4, y, 2)).isOf(Blocks.DIRT),
					"the breakable facade before a protected dead end must remain intact at y=" + y);
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 1; y++) {
			context.assertTrue(
					context.getBlockState(new BlockPos(5, y, 2)).isOf(Blocks.REINFORCED_DEEPSLATE),
					"the protected dead-end barrier must remain intact at y=" + y);
		}
	}

	private static String naturalTunnelSummary(TestContext context) {
		List<String> states = new ArrayList<>(9);
		for (int x = 5; x <= 7; x++) {
			for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
				states.add(x + "," + y + "="
						+ context.getBlockState(new BlockPos(x, y, 2)).getBlock().getName().getString());
			}
		}
		return states.toString();
	}

	private static void assertDynamicBreachShellIntact(TestContext context) {
		for (int x = 5; x <= 7; x++) {
			for (int z : List.of(1, 3)) {
				for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.BEDROCK),
							"the protected funnel shell must remain intact");
				}
			}
		}
	}

	private static int countDynamicBreachCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static List<String> dynamicBreachCobblestonePositions(TestContext context) {
		List<String> positions = new ArrayList<>();
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions;
	}

	private static int countDynamicBreachOpeningCells(TestContext context) {
		int count = 0;
		for (int y = FEET_Y; y <= FEET_Y + 1; y++) {
			if (context.getBlockState(new BlockPos(6, y, 2)).isAir()) {
				count++;
			}
		}
		return count;
	}

	private static String dynamicBreachWallSummary(TestContext context) {
		List<String> states = new ArrayList<>(3);
		for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
			states.add(y + "=" + context.getBlockState(new BlockPos(6, y, 2)).getBlock().getName().getString());
		}
		return states.toString();
	}

	private static void prepareIrregularDetourArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 7; x <= 11; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}

		// The direct z=2 route is a three-block bridge opportunity. The z=3
		// contour is fully natural but requires a half-block descent and stair rise.
		context.setBlockState(new BlockPos(4, FLOOR_Y, 3), Blocks.STONE_SLAB);
		context.setBlockState(
				new BlockPos(5, FLOOR_Y, 3),
				Blocks.STONE_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.EAST));
		context.setBlockState(new BlockPos(6, FLOOR_Y, 3), Blocks.STONE);
	}

	private static void assertIrregularDetourUnmodified(TestContext context) {
		context.assertTrue(context.getBlockState(new BlockPos(4, FLOOR_Y, 3)).isOf(Blocks.STONE_SLAB),
				"the natural detour slab must remain intact");
		context.assertTrue(context.getBlockState(new BlockPos(5, FLOOR_Y, 3)).isOf(Blocks.STONE_STAIRS),
				"the natural detour stair must remain intact");
		context.assertTrue(context.getBlockState(new BlockPos(6, FLOOR_Y, 3)).isOf(Blocks.STONE),
				"the natural detour landing must remain intact");
		for (int x = 4; x <= 6; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isAir(),
					"the direct bridge gap must remain empty");
		}
	}

	private static void preparePartialCollisionDetourArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 6; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 0; x <= 12; x++) {
			for (int z = 1; z <= 5; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
			for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 6), Blocks.BEDROCK);
			}
		}
		for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 6; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(12, y, z), Blocks.BEDROCK);
			}
		}

		// Both direct-line blocks have narrow collision shapes. The two open side
		// lanes are shorter and safer than any break/build plan.
		context.setBlockState(new BlockPos(5, FEET_Y, 3), Blocks.OAK_FENCE);
		context.setBlockState(new BlockPos(7, FEET_Y, 3), Blocks.GLASS_PANE);
	}

	private static void prepareHazardDetourArena(TestContext context) {
		preparePartialCollisionDetourArena(context);
		context.setBlockState(new BlockPos(5, FEET_Y, 3), Blocks.AIR);
		context.setBlockState(new BlockPos(7, FEET_Y, 3), Blocks.AIR);
		for (int x = 5; x <= 7; x++) {
			context.setBlockState(new BlockPos(x, FLOOR_Y, 3), Blocks.MAGMA_BLOCK);
		}
	}

	private static void assertHazardFieldIntact(TestContext context) {
		for (int x = 5; x <= 7; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 3)).isOf(Blocks.MAGMA_BLOCK),
					"natural hazard avoidance must preserve magma at x=" + x);
		}
	}

	private static void assertPartialCollisionObstaclesUnmodified(TestContext context) {
		context.assertTrue(context.getBlockState(new BlockPos(5, FEET_Y, 3)).isOf(Blocks.OAK_FENCE),
				"a reachable natural detour must preserve the fence");
		context.assertTrue(context.getBlockState(new BlockPos(7, FEET_Y, 3)).isOf(Blocks.GLASS_PANE),
				"a reachable natural detour must preserve the glass pane");
	}

	private static void assertNoPartialCollisionConstruction(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 6; z++) {
					context.assertTrue(!context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE),
							"partial-shape detour must not add construction blocks");
				}
			}
		}
	}

	private static int countIrregularArenaCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "shoreline_knockback_recovery",
			tickLimit = 2400)
	public void namedCrewLeaderRecoversFromShorelineKnockbackIntoShallowWater(TestContext context) {
		MutableTestPlayer target = spawnShorelineTarget(context);
		runShorelineKnockbackScenario(
				context,
				"named leader",
				spawnNamedCrewLeader(context, new BlockPos(2, SHORELINE_WATER_Y, 2), target),
				target,
				SHORELINE_KNOCKBACKS);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "shoreline_knockback_hunter",
			tickLimit = 2400)
	public void hunterRecoversFromShorelineKnockbackIntoShallowWater(TestContext context) {
		MutableTestPlayer target = spawnShorelineTarget(context);
		runShorelineKnockbackScenario(
				context,
				"hunter",
				spawnHunter(context, new BlockPos(2, SHORELINE_WATER_Y, 2), target, UUID.randomUUID()),
				target,
				SHORELINE_KNOCKBACKS);
	}

	@GameTest(
			templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "shoreline_no_knockback",
			tickLimit = 2400)
	public void namedCrewLeaderReachesRaisedGravelBankWithoutKnockback(TestContext context) {
		MutableTestPlayer target = spawnShorelineTarget(context);
		runShorelineKnockbackScenario(
				context,
				"named leader no knockback",
				spawnNamedCrewLeader(context, new BlockPos(2, SHORELINE_WATER_Y, 2), target),
				target,
				0);
	}

	private static MutableTestPlayer spawnShorelineTarget(TestContext context) {
		prepareShorelineArena(context);
		BlockPos targetPos = context.getAbsolutePos(new BlockPos(SHORELINE_BANK_X, SHORELINE_BANK_FEET_Y, 2));
		MutableTestPlayer target = new MutableTestPlayer(
				context.getWorld(),
				targetPos,
				new GameProfile(UUID.randomUUID(), "shoreline-knockback-target"));
		target.refreshPositionAndAngles(
				targetPos.getX() + 0.5D,
				targetPos.getY(),
				targetPos.getZ() + 0.5D,
				0.0F,
				0.0F);
		target.setInvulnerable(true);
		context.assertTrue(context.getWorld().spawnEntity(target),
				"the shoreline player target must enter the authoritative test world");
		return target;
	}

	private static void runShorelineKnockbackScenario(
			TestContext context,
			String label,
			Crossed leader,
			LivingEntity target,
			int requestedKnockbacks) {
		int initialBudget = leader.getBuildBlocksAvailable();
		double bankX = context.getAbsolutePos(
				new BlockPos(SHORELINE_BANK_X, SHORELINE_BANK_FEET_Y, 2)).getX();
		double bankY = context.getAbsolutePos(
				new BlockPos(SHORELINE_BANK_X, SHORELINE_BANK_FEET_Y, 2)).getY();
		long[] lastKnockbackAt = {-1L};
		int[] knockbacks = {0};
		boolean[] sawWaterExit = {false};
		boolean[] sawWaterAfterKnockback = {requestedKnockbacks == 0};
		long[] stableDrySince = {-1L};

		context.runAtEveryTick(() -> {
			String terrainState = leader.getTerrainDebugSummary();
			boolean inWater = leader.getWorld()
					.getFluidState(leader.getBlockPos())
					.isIn(FluidTags.WATER);
			boolean onBank = leader.getX() >= bankX + 0.1D
					&& leader.getY() >= bankY - 0.25D
					&& !inWater;

			context.assertTrue(leader.isAlive(), label + " must remain alive");
			context.assertTrue(leader.getTarget() == target,
					label + " must retain the exact live player target");
			context.assertEquals(leader.getBuildBlocksAvailable(), initialBudget,
					label + " recovery must not consume construction budget");
			context.assertEquals(countShorelineCobblestone(context), 0,
					label + " recovery must not place terrain");

			if (terrainState.startsWith("terrain WATER_EXIT")) {
				sawWaterExit[0] = true;
			}

			// Reproduce the recording: a player repeatedly knocks the actor back off the
			// bank into the shallow water, both while the terrain goal owns a WATER_EXIT
			// action and once it has just landed on dry ground.
			boolean inTransition = sawWaterExit[0] && inWater;
			if (knockbacks[0] < requestedKnockbacks
					&& (onBank || inTransition)
					&& (lastKnockbackAt[0] < 0L
							|| context.getTick() >= lastKnockbackAt[0] + SHORELINE_KNOCKBACK_INTERVAL_TICKS)) {
				leader.takeKnockback(1.15D, 1.0D, 0.0D);
				leader.velocityModified = true;
				lastKnockbackAt[0] = context.getTick();
				knockbacks[0]++;
			}

			if (lastKnockbackAt[0] >= 0L && inWater) {
				sawWaterAfterKnockback[0] = true;
			}

			if (knockbacks[0] >= requestedKnockbacks && sawWaterAfterKnockback[0] && onBank) {
				if (stableDrySince[0] < 0L) {
					stableDrySince[0] = context.getTick();
				}
			} else {
				stableDrySince[0] = -1L;
			}

			if (stableDrySince[0] >= 0L && context.getTick() >= stableDrySince[0] + 40L) {
				assertShorelineArenaUnmodified(context);
				context.complete();
			}

			if (context.getTick() == 2200L) {
				context.throwGameTestException(boundedDiagnostic(label + " shoreline stalled: pos="
						+ leader.getBlockPos().toShortString()
						+ " vel=" + leader.getVelocity()
						+ " inWater=" + inWater
						+ " touching=" + leader.isTouchingWater()
						+ " ground=" + leader.isOnGround()
						+ " knockbacks=" + knockbacks[0]
						+ " sawWaterExit=" + sawWaterExit[0]
						+ " sawWater=" + sawWaterAfterKnockback[0]
						+ " budget=" + leader.getBuildBlocksAvailable() + "/" + initialBudget
						+ " terrain=" + terrainState));
			}
		});
	}

	private static NamedCrewCrossedEntity spawnNamedCrewLeader(
			TestContext context,
			BlockPos relativePos,
			LivingEntity target) {
		NamedCrewCrossedEntity leader = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, relativePos);
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(relativePos),
				target.getBlockPos());
		leader.setPersistent();
		leader.makeCrewLeader(UUID.randomUUID());
		leader.refreshBuildBlockBudget();
		leader.setTarget(target);
		return leader;
	}

	/**
	 * One-block-deep water meeting a natural gravel bank one block above the
	 * surface. This is the recorded geometry: the bank is walkable, so recovery
	 * must never require breaking or placing anything.
	 */
	private static void prepareShorelineArena(TestContext context) {
		int arenaBottomY = SHORELINE_WATER_Y - 1;
		for (int x = 0; x <= SHORELINE_ARENA_MAX_X; x++) {
			for (int y = arenaBottomY; y <= SHORELINE_BANK_FEET_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int y = arenaBottomY; y <= SHORELINE_BANK_FEET_Y + 3; y++) {
			for (int x = 0; x <= SHORELINE_ARENA_MAX_X; x++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(SHORELINE_ARENA_MAX_X, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x < SHORELINE_BANK_X; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, arenaBottomY, z), Blocks.STONE);
				context.setBlockState(new BlockPos(x, SHORELINE_WATER_Y, z), Blocks.WATER);
			}
		}
		for (int x = SHORELINE_BANK_X; x < SHORELINE_ARENA_MAX_X; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, arenaBottomY, z), Blocks.STONE);
				context.setBlockState(new BlockPos(x, SHORELINE_WATER_Y, z), Blocks.GRAVEL);
				context.setBlockState(new BlockPos(x, SHORELINE_WATER_Y + 1, z), Blocks.GRAVEL);
			}
		}
	}

	private static int countShorelineCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= SHORELINE_ARENA_MAX_X; x++) {
			for (int y = SHORELINE_WATER_Y - 1; y <= SHORELINE_BANK_FEET_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static void assertShorelineArenaUnmodified(TestContext context) {
		for (int z = 1; z <= 3; z++) {
			for (int x = 1; x < SHORELINE_BANK_X; x++) {
				context.assertTrue(
						context.getBlockState(new BlockPos(x, SHORELINE_WATER_Y, z))
								.getFluidState().isIn(FluidTags.WATER),
						"shoreline recovery must leave the shallow water intact");
			}
			for (int x = SHORELINE_BANK_X; x < SHORELINE_ARENA_MAX_X; x++) {
				context.assertTrue(
						context.getBlockState(new BlockPos(x, SHORELINE_WATER_Y, z)).isOf(Blocks.GRAVEL)
								&& context.getBlockState(new BlockPos(x, SHORELINE_WATER_Y + 1, z)).isOf(Blocks.GRAVEL),
						"shoreline recovery must leave the natural gravel bank intact");
			}
		}
	}

	private static void runWaterEscapeScenario(
			TestContext context,
			String label,
			int waterBottomY,
			int waterTopY,
			int shoreFeetY) {
		runWaterEscapeScenario(context, label, waterBottomY, waterTopY, shoreFeetY, false);
	}

	private static void runWaterEscapeScenario(
			TestContext context,
			String label,
			int waterBottomY,
			int waterTopY,
			int shoreFeetY,
			boolean v2) {
		runWaterEscapeScenario(context, label, waterBottomY, waterTopY, shoreFeetY, v2, false);
	}

	private static void runWaterEscapeScenario(
			TestContext context,
			String label,
			int waterBottomY,
			int waterTopY,
			int shoreFeetY,
			boolean v2,
			boolean requireMobGriefingDisabled) {
		prepareWaterEscapeArena(context, waterBottomY, waterTopY, shoreFeetY);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(9, shoreFeetY, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, waterBottomY, 2),
				target,
				UUID.randomUUID());
		if (v2) {
			context.assertTrue(hunter.getTraversalGoal() != null,
					"V2 water fixture must run through the scheduled traversal authority");
		}
		int initialBudget = hunter.getBuildBlocksAvailable();
		long[] stableDrySince = {-1L};
		boolean[] sawWaterExit = {false};

		context.runAtEveryTick(() -> {
			String terrainState = hunter.getTerrainDebugSummary();
			boolean executingWaterExit = v2
					? terrainState.contains("terrain WATER_EXIT")
					: terrainState.startsWith("terrain WATER_EXIT");
			if (executingWaterExit) {
				sawWaterExit[0] = true;
			}
			if (requireMobGriefingDisabled) {
				context.assertTrue(!hunter.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING),
						label + " must keep world modification disabled throughout WATER_EXIT recovery");
			}
			context.assertTrue(hunter.isAlive(), label + " Hunter must remain alive");
			context.assertTrue(hunter.getTarget() == target,
					label + " escape must retain the exact live target");
			context.assertEquals(hunter.getBuildBlocksAvailable(), initialBudget,
					label + " escape must not consume construction budget");
			context.assertEquals(countWaterArenaCobblestone(context, waterBottomY, shoreFeetY), 0,
					label + " escape must not place terrain");
			if (v2) {
				context.assertEquals(hunter.getTraversalGoal().getConstructionStarts(), 0,
						"V2 WATER_EXIT recovery must not enter the construction executor");
				context.assertEquals(hunter.getTraversalGoal().getBreachStarts(), 0,
						"V2 WATER_EXIT recovery must not enter the breach executor");
			}

			boolean onDryBank = hunter.getX() >= context.getAbsolutePos(
					new BlockPos(5, shoreFeetY, 2)).getX() + 0.1D
					&& hunter.getY() >= context.getAbsolutePos(
							new BlockPos(5, shoreFeetY, 2)).getY() - 0.25D
					&& !hunter.getWorld().getFluidState(hunter.getBlockPos()).isIn(FluidTags.WATER);
			if (onDryBank) {
				if (stableDrySince[0] < 0L) {
					stableDrySince[0] = context.getTick();
				}
			} else {
				// A first jump may brush the bank and recover. Require a stable landing,
				// while the outer test deadline still bounds every retry.
				stableDrySince[0] = -1L;
			}

			if (stableDrySince[0] >= 0L && context.getTick() >= stableDrySince[0] + 40L) {
				context.assertTrue(sawWaterExit[0],
						label + " fixture must exercise the verified WATER_EXIT executor");
				assertWaterArenaUnmodified(context, waterBottomY, waterTopY, shoreFeetY, label);
				context.complete();
			}

			if (context.getTick() == 1400L) {
				context.throwGameTestException(label + " escape stalled: pos="
						+ hunter.getBlockPos().toShortString()
						+ " velocity=" + hunter.getVelocity()
						+ " touchingWater=" + hunter.isTouchingWater()
						+ " target=" + (hunter.getTarget() == target)
						+ " stableDrySince=" + stableDrySince[0]
						+ " sawWaterExit=" + sawWaterExit[0]
						+ " available=" + hunter.getBuildBlocksAvailable()
						+ " terrain=" + terrainState);
			}
		});
	}

	private static void prepareWaterEscapeArena(
			TestContext context,
			int waterBottomY,
			int waterTopY,
			int shoreFeetY) {
		int arenaBottomY = waterBottomY - 1;
		for (int x = 0; x <= 10; x++) {
			for (int y = arenaBottomY; y <= shoreFeetY + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int y = arenaBottomY; y <= shoreFeetY + 3; y++) {
			for (int x = 0; x <= 10; x++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(10, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, arenaBottomY, z), Blocks.STONE);
				for (int y = waterBottomY; y <= waterTopY; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.WATER);
				}
			}
		}
		for (int x = 5; x <= 9; x++) {
			for (int y = arenaBottomY; y < shoreFeetY; y++) {
				for (int z = 1; z <= 3; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
	}

	private static void assertWaterArenaUnmodified(
			TestContext context,
			int waterBottomY,
			int waterTopY,
			int shoreFeetY,
			String label) {
		int arenaBottomY = waterBottomY - 1;
		for (int x = 1; x <= 4; x++) {
			for (int z = 1; z <= 3; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, arenaBottomY, z)).isOf(Blocks.STONE),
						label + " escape must preserve the pool floor");
				for (int y = waterBottomY; y <= waterTopY; y++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.WATER),
							label + " escape must preserve every source-water cell");
				}
			}
		}
		for (int x = 5; x <= 9; x++) {
			for (int y = arenaBottomY; y < shoreFeetY; y++) {
				for (int z = 1; z <= 3; z++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.STONE),
							label + " escape must preserve the raised bank");
				}
			}
		}
	}

	private static int countWaterArenaCobblestone(
			TestContext context,
			int waterBottomY,
			int shoreFeetY) {
		int count = 0;
		for (int x = 0; x <= 10; x++) {
			for (int y = waterBottomY - 1; y <= shoreFeetY + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static void preparePowderSnowEscapeArena(TestContext context) {
		for (int x = 0; x <= 10; x++) {
			for (int y = FLOOR_Y - 1; y <= FEET_Y + 4; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int y = FLOOR_Y - 1; y <= FEET_Y + 4; y++) {
			for (int x = 0; x <= 10; x++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(10, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 1; x <= 4; x++) {
			for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
				for (int z = 1; z <= 3; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.POWDER_SNOW);
				}
			}
		}
	}

	private static void assertPowderSnowArenaIntact(TestContext context) {
		for (int x = 1; x <= 9; x++) {
			for (int z = 1; z <= 3; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.STONE),
						"powder-snow escape must preserve the arena floor");
			}
		}
		for (int x = 1; x <= 4; x++) {
			for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
				for (int z = 1; z <= 3; z++) {
					context.assertTrue(context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.POWDER_SNOW),
							"powder-snow escape must preserve every trap block");
				}
			}
		}
	}

	private static int countPowderSnowArenaCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= 10; x++) {
			for (int y = FLOOR_Y - 1; y <= FEET_Y + 4; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static void prepareTurningBridgeArena(TestContext context) {
		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 14; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
			for (int coordinate = 0; coordinate <= 14; coordinate++) {
				context.setBlockState(new BlockPos(coordinate, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(coordinate, y, 14), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(0, y, coordinate), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(14, y, coordinate), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = 10; x <= 13; x++) {
			for (int z = 10; z <= 13; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
	}

	private static int countTurningBridgeCobblestone(TestContext context) {
		int count = 0;
		for (int x = 1; x <= 13; x++) {
			for (int z = 1; z <= 13; z++) {
				if (context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.COBBLESTONE)) {
					count++;
				}
			}
		}
		return count;
	}

	private static String turningBridgePositions(TestContext context) {
		List<String> positions = new ArrayList<>(16);
		for (int x = 1; x <= 13; x++) {
			for (int z = 1; z <= 13; z++) {
				if (context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.COBBLESTONE)) {
					positions.add(x + "," + z);
				}
			}
		}
		return positions.toString();
	}

	private static boolean hasTurningBridgeCorner(TestContext context) {
		for (int x = 1; x <= 13; x++) {
			for (int z = 1; z <= 13; z++) {
				BlockPos pos = new BlockPos(x, FLOOR_Y, z);
				if (!context.getBlockState(pos).isOf(Blocks.COBBLESTONE)) {
					continue;
				}
				boolean xNeighbor = isTurningRouteSupport(context, pos.east())
						|| isTurningRouteSupport(context, pos.west());
				boolean zNeighbor = isTurningRouteSupport(context, pos.north())
						|| isTurningRouteSupport(context, pos.south());
				if (xNeighbor && zNeighbor) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean isTurningRouteSupport(TestContext context, BlockPos pos) {
		return context.getBlockState(pos).isOf(Blocks.COBBLESTONE)
				|| context.getBlockState(pos).isOf(Blocks.STONE);
	}

	private static void assertTurningBridgeHasNoOffLevelConstruction(TestContext context) {
		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 14; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						context.assertEquals(y, FLOOR_Y,
								"turning bridge must not create pillars or off-level supports");
					}
				}
			}
		}
		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.STONE),
						"turning bridge must preserve the source platform");
			}
		}
		for (int x = 10; x <= 13; x++) {
			for (int z = 10; z <= 13; z++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.STONE),
						"turning bridge must preserve the destination platform");
			}
		}
	}

	private static void prepareDescendingBridgeArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
			context.setBlockState(new BlockPos(0, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(12, y, 2), Blocks.BEDROCK);
		}

		for (int x = 1; x <= 2; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y + 4; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(x, FLOOR_Y + 4, 2), Blocks.STONE);
		}
		for (int x = 7; x <= 11; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(x, FLOOR_Y, 2), Blocks.STONE);
		}
	}

	private static int assertDescendingBridge(TestContext context) {
		int supports = 0;
		int previousY = FLOOR_Y + 4;
		int firstY = Integer.MIN_VALUE;
		int lastY = Integer.MIN_VALUE;
		for (int x = 3; x <= 6; x++) {
			List<Integer> column = new ArrayList<>(2);
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
				if (context.getBlockState(new BlockPos(x, y, 2)).isOf(Blocks.COBBLESTONE)) {
					column.add(y);
					supports++;
				}
			}
			context.assertEquals(column.size(), 1,
					"each descending gap column must contain exactly one support: x=" + x
							+ " supports=" + descendingBridgeSupportSummary(context));
			int y = column.getFirst();
			context.assertTrue(y <= previousY && previousY - y <= 1,
					"descending supports must stay level or descend by exactly one block per column");
			if (x == 3) {
				firstY = y;
				context.assertTrue(y >= FLOOR_Y + 3,
						"the first support must remain a safe step from the raised source platform");
			}
			lastY = y;
			previousY = y;
		}
		context.assertTrue(firstY - lastY >= 2,
				"the constructed route must perform a real multi-level descent");
		context.assertTrue(lastY <= FLOOR_Y + 1,
				"the final support must leave at most a one-block drop to the lower platform");

		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
				for (int z = 0; z <= 4; z++) {
					if (!context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						continue;
					}
					context.assertTrue(z == 2 && x >= 3 && x <= 6,
							"descending bridge must not create side routes, pillars, or off-corridor supports");
				}
			}
		}
		for (int x = 1; x <= 2; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y + 4, 2)).isOf(Blocks.STONE),
					"descending bridge must preserve the raised source platform");
		}
		for (int x = 7; x <= 11; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.STONE),
					"descending bridge must preserve the lower destination platform");
		}
		return supports;
	}

	private static String descendingBridgeSupportSummary(TestContext context) {
		List<String> positions = new ArrayList<>(8);
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 6; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions.toString();
	}

	private static void prepareBridgeStepAscentArena(TestContext context) {
		for (int x = 0; x <= 15; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= 15; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
			context.setBlockState(new BlockPos(0, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(15, y, 2), Blocks.BEDROCK);
		}

		for (int x = 1; x <= 3; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.STONE);
			}
		}
		for (int x = 10; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y + 2; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(x, FLOOR_Y + 2, 2), Blocks.STONE);
		}
	}

	private static int assertBridgeStepRamp(TestContext context) {
		int supports = 0;
		int previousY = FLOOR_Y;
		for (int x = 4; x <= 9; x++) {
			List<Integer> column = new ArrayList<>(2);
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				if (context.getBlockState(new BlockPos(x, y, 2)).isOf(Blocks.COBBLESTONE)) {
					column.add(y);
					supports++;
				}
			}
			context.assertEquals(column.size(), 1,
					"each bridge-step gap column must contain exactly one support: x=" + x
							+ " supports=" + bridgeStepSupportSummary(context));
			int y = column.getFirst();
			context.assertTrue(y >= FLOOR_Y && y <= FLOOR_Y + 2,
					"bridge-step support must stay within the two-level ascent envelope");
			context.assertTrue(y >= previousY && y - previousY <= 1,
					"bridge-step support heights must form a monotonic one-block ramp");
			previousY = y;
		}
		context.assertTrue(previousY >= FLOOR_Y + 1,
				"the final constructed support must rise enough to reach the upper platform");

		for (int x = 0; x <= 15; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (!context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						continue;
					}
					context.assertTrue(z == 2 && x >= 4 && x <= 9 && y >= FLOOR_Y && y <= FLOOR_Y + 2,
							"bridge-step ascent must not create pillars, parallel routes, or off-route supports");
				}
			}
		}
		for (int x = 10; x <= 14; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y + 2, 2)).isOf(Blocks.STONE),
					"bridge-step ascent must preserve the upper platform floor");
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y + 1, 2)).isOf(Blocks.BEDROCK),
					"bridge-step ascent must preserve the protected upper-platform facade");
		}
		return supports;
	}

	private static String bridgeStepSupportSummary(TestContext context) {
		List<String> positions = new ArrayList<>(16);
		for (int x = 0; x <= 15; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 3; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions.toString();
	}

	private static void prepareMixedRoofAccessArena(TestContext context) {
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 7; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 7; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 7; y++) {
			context.setBlockState(new BlockPos(0, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(12, y, 2), Blocks.BEDROCK);
		}

		for (int x = 1; x <= 2; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(x, FLOOR_Y, 2), Blocks.STONE);
		}
		for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y; y++) {
			context.setBlockState(new BlockPos(6, y, 2), Blocks.BEDROCK);
		}
		context.setBlockState(new BlockPos(6, FLOOR_Y, 2), Blocks.STONE);

		// Without this low approach ceiling, four rising steps cross the gap and
		// reach the roof directly. Keep that valid planner behavior, but require
		// this composition fixture to bridge flat before pillaring at column six.
		// Fill upward too: a thin ceiling becomes a cheaper intermediate landing.
		for (int x = 1; x <= 5; x++) {
			for (int y = FEET_Y + 2; y <= ARENA_TOP_Y + 7; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
		}

		for (int x = 7; x <= 11; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y + 5; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
			}
			context.setBlockState(new BlockPos(x, FLOOR_Y + 5, 2), Blocks.STONE);
		}
	}

	/**
	 * Under the fixture's feet+2 approach ceiling a one-cell gap is still a real head-bump hop in
	 * vanilla physics. One fewer bridge support is legal only when that last gap cell stayed open and
	 * Named crossed it with its own physical parkour, never by falling or another shortcut.
	 */
	private static boolean hoppedLastMixedRoofGapCell(TestContext context, NamedCrewCrossedEntity breacher, int supports) {
		return supports == 6
				&& context.getBlockState(new BlockPos(5, FLOOR_Y, 2)).isAir()
				&& breacher.getTraversalGoal().getAutonomousParkourStarts() > 0;
	}

	private static int assertMixedRoofAccess(TestContext context) {
		int supports = 0;
		Set<Integer> pillarColumns = new HashSet<>();
		int verticalSupports = 0;
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 7; y++) {
				for (int z = 0; z <= 4; z++) {
					if (!context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						continue;
					}
					supports++;
					context.assertTrue(z == 2 && x >= 3 && x <= 6 && y >= FLOOR_Y && y <= FLOOR_Y + 5,
							"mixed roof access must not create side routes or construction inside the protected roof");
					if (y > FLOOR_Y) {
						pillarColumns.add(x);
						verticalSupports++;
					}
				}
			}
		}

		context.assertEquals(pillarColumns.size(), 1,
				"mixed roof access must use one owned staging column instead of competing pillars: "
						+ mixedRoofSupportSummary(context));
		context.assertTrue(verticalSupports >= 4,
				"the route must contain a real vertical pillar beside the five-block roof");
		context.assertTrue(context.getBlockState(new BlockPos(3, FLOOR_Y, 2)).isOf(Blocks.COBBLESTONE)
				|| context.getBlockState(new BlockPos(4, FLOOR_Y, 2)).isOf(Blocks.COBBLESTONE),
				"the approach must contain a real bridge support across the open gap");
		for (int x = 1; x <= 2; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.STONE),
					"mixed roof access must preserve the source platform");
		}
		context.assertTrue(context.getBlockState(new BlockPos(6, FLOOR_Y, 2)).isOf(Blocks.STONE),
				"mixed roof access must preserve the staging-column footing");
		for (int x = 7; x <= 11; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y + 5, 2)).isOf(Blocks.STONE),
					"mixed roof access must preserve every roof block");
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y + 5; y++) {
				context.assertTrue(context.getBlockState(new BlockPos(x, y, 2)).isOf(Blocks.BEDROCK),
						"mixed roof access must not damage the protected facade");
			}
		}
		return supports;
	}

	private static String mixedRoofSupportSummary(TestContext context) {
		List<String> positions = new ArrayList<>(12);
		for (int x = 0; x <= 12; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 7; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions.toString();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "slit_entry", tickLimit = 3000)
	public void hunterBreaksOnlyTheSillBlockingAVisibleSlit(TestContext context) {
		prepareSlitShelterArena(context, Blocks.OAK_PLANKS);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(SLIT_INTERIOR_X, FEET_Y, 2));
		HunterCrossedEntity hunter = spawnHunter(
				context,
				new BlockPos(2, FEET_Y, 2),
				target,
				UUID.randomUUID());
		assertSlitEntry(context, hunter, target);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "slit_entry_scattered", tickLimit = 3000)
	public void scatteredBreaksOnlyTheSillBlockingAVisibleSlit(TestContext context) {
		prepareSlitShelterArena(context, Blocks.OAK_PLANKS);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(SLIT_INTERIOR_X, FEET_Y, 2));
		ScatteredCrossedEntity scattered = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(2, FEET_Y, 2));
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(new BlockPos(2, FEET_Y, 2)),
				target.getBlockPos());
		scattered.setPersistent();
		scattered.refreshBuildBlockBudget();
		scattered.setTarget(target);
		assertSlitEntry(context, scattered, target);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "body_sized_slit_approach")
	public void bodySizedApproachRejectsBlockedSlitAndAcceptsOpenedSlit(TestContext context) {
		prepareSlitShelterArena(context, Blocks.OAK_PLANKS);
		VillagerEntity target = spawnStationaryTarget(context, new BlockPos(SLIT_INTERIOR_X, FEET_Y, 2));
		ScatteredCrossedEntity scattered = context.spawnEntity(
				ModEntities.SCATTERED_CROSSED,
				new BlockPos(SLIT_WALL_X - 1, FEET_Y, 2));
		scattered.setPersistent();

		context.assertTrue(!CrossedNavigationHelper.hasBodySizedApproach(scattered, target),
				"a visible head-height slit with a solid sill must reject a two-block body");
		context.setBlockState(new BlockPos(SLIT_WALL_X, FEET_Y, 2), Blocks.AIR);
		context.assertTrue(CrossedNavigationHelper.hasBodySizedApproach(scattered, target),
				"removing only the sill must create a body-sized approach to the target");
		context.complete();
	}

	private static void assertSlitEntry(
			TestContext context,
			Crossed crossed,
			LivingEntity target) {
		// The aperture column itself is the proof: a two-block body can only stand
		// there once the sill is gone. Melee legitimately stops the pursuit at the
		// opening, so do not require the Crossed to walk deeper into the shelter.
		double insideX = context.getAbsolutePos(new BlockPos(SLIT_WALL_X, FEET_Y, 2)).getX() + 0.3D;
		long[] stableInsideSince = {-1L};

		context.runAtEveryTick(() -> {
			context.assertTrue(crossed.isAlive(), "the slit-entry Crossed must remain alive");
			context.assertTrue(crossed.getTarget() == target,
					"the slit-entry Crossed must retain the exact live target");

			if (crossed.getX() >= insideX) {
				if (stableInsideSince[0] < 0L) {
					stableInsideSince[0] = context.getTick();
				}
			} else {
				stableInsideSince[0] = -1L;
			}

			if (stableInsideSince[0] >= 0L && context.getTick() >= stableInsideSince[0] + 20L) {
				context.assertTrue(context.getBlockState(new BlockPos(SLIT_WALL_X, FEET_Y, 2)).isAir(),
						"entering the slit must clear the sill block that blocked the body");
				assertSlitShellIntact(context);
				context.complete();
			}

			if (context.getTick() == 2800L) {
				context.throwGameTestException(boundedDiagnostic("slit entry stalled: pos="
						+ crossed.getBlockPos().toShortString()
						+ " sill=" + context.getBlockState(new BlockPos(SLIT_WALL_X, FEET_Y, 2))
						+ " slit=" + context.getBlockState(new BlockPos(SLIT_WALL_X, FEET_Y + 1, 2))
						+ " sees=" + crossed.getVisibilityCache().canSee(target)
						+ " terrain=" + crossed.getTerrainDebugSummary()));
			}
		});
	}

	/**
	 * A sealed stone-brick shelter whose only aperture is a one-block-high slit at
	 * head height with a solid sill directly beneath it. The target is visible
	 * through the slit from outside, but no mob-sized body fits through it until
	 * the sill is removed.
	 */
	private static void prepareSlitShelterArena(TestContext context, net.minecraft.block.Block sill) {
		for (int x = 0; x <= SLIT_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= SLIT_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
			context.setBlockState(new BlockPos(0, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(SLIT_ARENA_MAX_X, y, 2), Blocks.BEDROCK);
		}

		for (int x = 1; x < SLIT_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.STONE);
			}
		}

		for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
			context.setBlockState(new BlockPos(SLIT_WALL_X, y, 2), Blocks.STONE_BRICKS);
		}
		context.setBlockState(new BlockPos(SLIT_WALL_X, FEET_Y, 2), sill);
		context.setBlockState(new BlockPos(SLIT_WALL_X, FEET_Y + 1, 2), Blocks.AIR);

		for (int x = SLIT_INTERIOR_X; x < SLIT_ARENA_MAX_X; x++) {
			for (int y = FEET_Y + 2; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.STONE_BRICKS);
			}
		}
	}

	private static void assertSlitShellIntact(TestContext context) {
		for (int y = FEET_Y + 2; y <= ARENA_TOP_Y; y++) {
			context.assertTrue(context.getBlockState(new BlockPos(SLIT_WALL_X, y, 2)).isOf(Blocks.STONE_BRICKS),
					"entering the slit must not mine the wall above the aperture");
		}
		for (int x = SLIT_INTERIOR_X; x < SLIT_ARENA_MAX_X; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FEET_Y + 2, 2)).isOf(Blocks.STONE_BRICKS),
					"entering the slit must not mine the shelter roof");
		}
	}
	private static void prepareBridgeBreachArena(TestContext context) {
		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				context.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 3), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
			context.setBlockState(new BlockPos(0, y, 2), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(14, y, 2), Blocks.BEDROCK);
		}

		for (int x = 1; x <= 3; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.STONE);
			}
		}
		for (int x = 8; x <= 13; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.STONE);
			}
		}
		for (int y = FEET_Y; y <= FEET_Y + 2; y++) {
			context.setBlockState(new BlockPos(10, y, 2), Blocks.DIRT);
		}
			// Keep the approach and gap strictly level without sealing the far-side
			// continuation proof the exact planner needs before the wall enters local
			// breach range. The low protected roof leaves the Hunter's feet/head cells
			// clear, but prevents PLACE_STEP/PILLAR_UP from bypassing the four-cell bridge.
			for (int x = 1; x <= 7; x++) {
				for (int y = FEET_Y + 2; y <= ARENA_TOP_Y + 2; y++) {
					context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
				}
			}
	}

	private static int assertBridgeBreachResult(TestContext context) {
		int bridgeBlocks = 0;
		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 4; z++) {
					if (!context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						continue;
					}
						context.assertTrue(x >= 4 && x <= 7 && y == FLOOR_Y && z == 2,
								"bridge-to-breach composition must not create pillars or off-route supports: offending="
										+ new BlockPos(x, y, z).toShortString()
										+ " cobblestone=" + bridgeBreachCobblestoneSummary(context));
					bridgeBlocks++;
				}
			}
		}
		for (int x = 4; x <= 7; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.COBBLESTONE),
					"bridge-to-breach composition must fill every required gap cell");
		}
		context.assertTrue(context.getBlockState(new BlockPos(10, FEET_Y, 2)).isAir(),
				"the composite breach must clear the required feet block");
		context.assertTrue(context.getBlockState(new BlockPos(10, FEET_Y + 1, 2)).isAir(),
				"the composite breach must clear the required head block");
		context.assertTrue(context.getBlockState(new BlockPos(10, FEET_Y + 2, 2)).isOf(Blocks.DIRT),
				"the composite breach must preserve the unnecessary upper wall block");
		for (int x = 8; x <= 13; x++) {
			context.assertTrue(context.getBlockState(new BlockPos(x, FLOOR_Y, 2)).isOf(Blocks.STONE),
					"bridge-to-breach composition must preserve the far platform floor");
		}
		return bridgeBlocks;
	}

	private static String bridgeBreachCobblestoneSummary(TestContext context) {
		List<String> positions = new ArrayList<>(8);
		for (int x = 0; x <= 14; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 2; y++) {
				for (int z = 0; z <= 4; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions.toString();
	}

	private static String bridgeBreachWallSummary(TestContext context) {
		return "[feet=" + context.getBlockState(new BlockPos(10, FEET_Y, 2))
				+ ",head=" + context.getBlockState(new BlockPos(10, FEET_Y + 1, 2))
				+ ",upper=" + context.getBlockState(new BlockPos(10, FEET_Y + 2, 2)) + ']';
	}

	private static void prepareBridgeArena(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 4; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = GAP_START_X; x <= GAP_END_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= FLOOR_Y; y++) {
				for (int z = 1; z <= 3; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int x = 0; x <= 7; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}

		// Close the start edge so vanilla pathfinding cannot walk around the side
		// walls. The target edge remains open and reachable only across the gap.
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 4; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
			}
		}

		for (int z = 1; z <= 3; z++) {
			for (int x = 0; x < GAP_START_X; x++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
			for (int x = GAP_END_X + 1; x <= 7; x++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
	}

	private static void prepareContentionArena(TestContext context) {
		// This fixture must not inherit terrain from below the structure template. The
		// large_empty template reserves a large box but historically only serialized
		// the original 8x8x8 air volume, so an actor that fell through the bridge gap
		// could sometimes find ambient ground and walk underneath the intended arena.
		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= 7; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		// Fill the entire under-platform volume. Only the intended one-wide bridge
		// gap is reopened below; its bedrock bottom traps a fallen actor instead of
		// giving it an alternate route to the exit platform.
		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y < FLOOR_Y; y++) {
				for (int z = 0; z <= 7; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
				}
			}
		}
		for (int x = CONTENTION_GAP_START_X; x <= CONTENTION_GAP_END_X; x++) {
			for (int y = ARENA_BOTTOM_Y + 1; y <= FLOOR_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 3), Blocks.AIR);
			}
		}

		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 7), Blocks.BEDROCK);
			}
		}
		for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(CONTENTION_ARENA_MAX_X, y, z), Blocks.BEDROCK);
			}
		}

		for (int x = 1; x <= CONTENTION_APPROACH_X; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}
		for (int x = CONTENTION_EXIT_X; x < CONTENTION_ARENA_MAX_X; x++) {
			for (int z = 1; z <= 6; z++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
		}

		// A wide staging area narrows to one protected approach and one bridge lane.
		for (int z = 1; z <= 6; z++) {
			if (z == 3) {
				continue;
			}
			for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(CONTENTION_APPROACH_X, y, z), Blocks.BEDROCK);
			}
		}
		for (int x = CONTENTION_GAP_START_X; x <= CONTENTION_GAP_END_X; x++) {
			for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
				context.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(x, y, 4), Blocks.BEDROCK);
			}
		}

	}

	private static void sealContentionApproach(TestContext context) {
		for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
			context.setBlockState(
					new BlockPos(CONTENTION_APPROACH_X, y, 3),
					Blocks.REINFORCED_DEEPSLATE);
		}
		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, ARENA_TOP_Y + 1, z), Blocks.BEDROCK);
			}
		}
	}

	private static void assertContentionApproachSealed(TestContext context) {
		for (int y = FEET_Y; y <= ARENA_TOP_Y; y++) {
			context.assertTrue(
					context.getBlockState(new BlockPos(CONTENTION_APPROACH_X, y, 3))
							.isOf(Blocks.REINFORCED_DEEPSLATE),
					"every protected approach cell must remain intact");
		}
	}

	private static void keepPursuitChunksEntityTicking(
			TestContext context,
			BlockPos first,
			BlockPos second) {
		// EMPTY_STRUCTURE is intentionally tiny, while these regression arenas span
		// well beyond it. Without bounded test-only tickets, randomized GameTest
		// placement can put the route in a neighboring non-entity-ticking chunk and
		// falsely report a frozen AI goal.
		//
		// The ticket type expires on its own. Releasing these chunks from a
		// TestContext final task would instead mark the test complete the moment it
		// is registered, so every assertion scheduled with runAtEveryTick would be
		// discarded before it ever ran.
		int minimumChunkX = (Math.min(first.getX(), second.getX()) - 2) >> 4;
		int maximumChunkX = (Math.max(first.getX(), second.getX()) + 2) >> 4;
		int minimumChunkZ = (Math.min(first.getZ(), second.getZ()) - 2) >> 4;
		int maximumChunkZ = (Math.max(first.getZ(), second.getZ()) + 2) >> 4;

		for (int chunkX = minimumChunkX; chunkX <= maximumChunkX; chunkX++) {
			for (int chunkZ = minimumChunkZ; chunkZ <= maximumChunkZ; chunkZ++) {
				ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
				context.getWorld().getChunkManager().addTicket(
						PURSUIT_TICKET,
						chunk,
						ENTITY_TICKING_LEVEL,
						chunk);
			}
		}
	}

	private static void preparePostBuildHandoffArena(TestContext context) {
		int maximumZ = handoffLaneZ(HANDOFF_LANES - 1) + 1;
		int maximumX = HANDOFF_TARGET_X + 1;
		for (int x = 0; x <= maximumX; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y; y++) {
				for (int z = 0; z <= maximumZ; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}

		for (int lane = 0; lane < HANDOFF_LANES; lane++) {
			int z = handoffLaneZ(lane);
			for (int x = 1; x < HANDOFF_SUPPORT_X; x++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}
			for (int x = HANDOFF_EXIT_X; x < maximumX; x++) {
				context.setBlockState(new BlockPos(x, FLOOR_Y, z), Blocks.STONE);
			}

			for (int x = 0; x <= maximumX; x++) {
				for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
					context.setBlockState(new BlockPos(x, y, z - 1), Blocks.BEDROCK);
					context.setBlockState(new BlockPos(x, y, z + 1), Blocks.BEDROCK);
				}
			}

			// The source-only overhang prevents a jump across the one missing cell,
			// but ends before the destination so it cannot obstruct the post-build
			// exit that this fixture is intended to verify.
			context.setBlockState(new BlockPos(HANDOFF_SUPPORT_X - 2, FEET_Y + 2, z), Blocks.BEDROCK);
			context.setBlockState(new BlockPos(HANDOFF_SUPPORT_X - 1, FEET_Y + 2, z), Blocks.BEDROCK);
		}

		for (int y = FLOOR_Y; y <= ARENA_TOP_Y; y++) {
			for (int z = 0; z <= maximumZ; z++) {
				context.setBlockState(new BlockPos(0, y, z), Blocks.BEDROCK);
				context.setBlockState(new BlockPos(maximumX, y, z), Blocks.BEDROCK);
			}
		}
	}

	private static int handoffLaneZ(int lane) {
		return 1 + lane * 2;
	}

	private static boolean hasReachedHandoffExit(
			TestContext context,
			int lane,
			HunterCrossedEntity hunter) {
		return hunter.isAlive()
				&& hunter.getX() >= context.getAbsolutePos(
						new BlockPos(HANDOFF_EXIT_X, FEET_Y, handoffLaneZ(lane))).getX()
				&& hunter.getY() >= context.getAbsolutePos(
						new BlockPos(HANDOFF_EXIT_X, FEET_Y, handoffLaneZ(lane))).getY() - 0.5D;
	}

	private static int countHandoffSupports(TestContext context) {
		int count = 0;
		for (int lane = 0; lane < HANDOFF_LANES; lane++) {
			if (context.getBlockState(new BlockPos(
					HANDOFF_SUPPORT_X,
					FLOOR_Y,
					handoffLaneZ(lane))).isOf(Blocks.COBBLESTONE)) {
				count++;
			}
		}
		return count;
	}

	private static int countHandoffCobblestone(TestContext context) {
		return handoffCobblestonePositionsList(context).size();
	}

	private static String handoffCobblestonePositions(TestContext context) {
		return handoffCobblestonePositionsList(context).toString();
	}

	private static List<String> handoffCobblestonePositionsList(TestContext context) {
		List<String> positions = new ArrayList<>(HANDOFF_LANES);
		int maximumZ = handoffLaneZ(HANDOFF_LANES - 1) + 1;
		for (int x = 0; x <= HANDOFF_TARGET_X + 1; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 4; y++) {
				for (int z = 0; z <= maximumZ; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions;
	}

	private static String summarizeHandoffActors(
			List<HunterCrossedEntity> hunters,
			List<VillagerEntity> targets,
			boolean[] crossedExit) {
		StringBuilder result = new StringBuilder("[");
		int included = 0;
		for (int lane = 0; lane < hunters.size() && included < 2; lane++) {
			if (crossedExit[lane]) {
				continue;
			}
			if (included > 0) {
				result.append(" | ");
			}
			HunterCrossedEntity hunter = hunters.get(lane);
			result.append(lane).append(':').append(crossedExit[lane] ? "crossed" : "waiting")
					.append(" pos=").append(hunter.getPos())
					.append(" velocity=").append(hunter.getVelocity())
					.append(" ground=").append(hunter.isOnGround())
					.append(" collision=").append(hunter.horizontalCollision)
					.append(" d2=").append(String.format(
							java.util.Locale.ROOT,
							"%.2f",
							hunter.squaredDistanceTo(targets.get(lane))))
					.append(' ').append(hunter.getTerrainDebugSummary());
			included++;
		}
		return result.append(']').toString();
	}

	private static VillagerEntity spawnStationaryTarget(TestContext context) {
		return spawnStationaryTarget(context, new BlockPos(7, FEET_Y, 2));
	}

	private static VillagerEntity spawnStationaryTarget(TestContext context, BlockPos relativePos) {
		VillagerEntity target = context.spawnMob(EntityType.VILLAGER, relativePos);
		target.setAiDisabled(true);
		target.setInvulnerable(true);
		target.setPersistent();
		return target;
	}

	private static HunterCrossedEntity spawnHunter(
			TestContext context,
			BlockPos relativePos,
			LivingEntity target,
			UUID partyId) {
		// TestContext.spawnMob clears the goal selector (and the brain) after spawning;
		// it leaves the target selector alone. Crossed terrain tests must retain the
		// production goal selector, so use spawnEntity.
		// That lower-level helper also skips normal spawn initialization, so seed the
		// same full construction budget that Crossed#initialize supplies.
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, relativePos);
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(relativePos),
				target.getBlockPos());
		hunter.setPersistent();
		hunter.refreshBuildBlockBudget();
		hunter.setHuntingPartyId(partyId);
		hunter.setTarget(target);
		return hunter;
	}

	private static NamedCrewCrossedEntity spawnNamedBreacher(
			TestContext context,
			BlockPos relativePos,
			LivingEntity target) {
		NamedCrewCrossedEntity breacher = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, relativePos);
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(relativePos),
				target.getBlockPos());
		breacher.setPersistent();
		breacher.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.BREACHER);
		breacher.refreshBuildBlockBudget();
		breacher.setTarget(target);
		return breacher;
	}

	private static NamedCrewCrossedEntity spawnRangedCrew(
			TestContext context,
			BlockPos relativePos,
			LivingEntity target,
			net.minecraft.item.Item weapon,
			int shots) {
		NamedCrewCrossedEntity ranged = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, relativePos);
		keepPursuitChunksEntityTicking(
				context,
				context.getAbsolutePos(relativePos),
				target.getBlockPos());
		ranged.setPersistent();
		ranged.assignCrewRole(UUID.randomUUID(), UUID.randomUUID(), CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		ranged.setRangedShotsRemaining(shots);
		ranged.setTarget(target);
		return ranged;
	}


	private static HunterCrossedEntity spawnObjectiveHunter(
			TestContext context,
			BlockPos relativePos,
			BlockPos relativeObjective,
			UUID partyId,
			UUID raidId) {
		return spawnObjectiveHunter(context, relativePos, relativeObjective, partyId, raidId, 2400L);
	}

	private static HunterCrossedEntity spawnObjectiveHunter(
			TestContext context,
			BlockPos relativePos,
			BlockPos relativeObjective,
			UUID partyId,
			UUID raidId,
			long durationTicks) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, relativePos);
		BlockPos objective = context.getAbsolutePos(relativeObjective);
		keepPursuitChunksEntityTicking(context, context.getAbsolutePos(relativePos), objective);
		hunter.setPersistent();
		hunter.refreshBuildBlockBudget();
		hunter.setHuntingPartyId(partyId);
		hunter.setActiveRaidId(raidId);
		hunter.setHuntingPartyInvestigationTarget(objective, durationTicks);
		return hunter;
	}

	private static void registerActiveRaidFixture(
			TestContext context,
			HunterCrossedEntity hunter,
			UUID raidId,
			BlockPos relativeObjective) {
		registerActiveRaidFixture(context, List.of(hunter), hunter, raidId, relativeObjective);
	}

	private static void registerActiveRaidFixture(
			TestContext context,
			List<? extends Crossed> members,
			Crossed leader,
			UUID raidId,
			BlockPos relativeObjective) {
		BlockPos objective = context.getAbsolutePos(relativeObjective);
		CrossedRaidTarget target = new CrossedRaidTarget(
				context.getWorld().getRegistryKey(),
				objective,
				CrossedRaidTarget.Source.DEBUG,
				0.0D,
				0.0D);
		CrossedRaid raid = new CrossedRaid(
				raidId,
				target,
				CrossedRaid.Tier.SMALL,
				members.stream().map(Crossed::getUuid).toList(),
				leader == null ? null : leader.getUuid(),
				context.getWorld().getTime());
		raid.transitionTo(CrossedRaidState.APPROACHING, context.getWorld().getTime());
		activeRaidFixtures().put(raidId, raid);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_fixture_cleanup")
	public void raidFixtureCleanupPreservesUnrelatedActiveRaid(TestContext context) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		hunter.setAiDisabled(true);
		UUID fixtureId = UUID.randomUUID();
		UUID unrelatedId = UUID.randomUUID();
		try {
			registerActiveRaidFixture(context, hunter, unrelatedId, new BlockPos(4, 2, 4));
			CrossedRaid unrelated = activeRaidFixtures().get(unrelatedId);
			{
				String exitPath = "helper isolation";
				registerActiveRaidFixture(context, hunter, fixtureId, new BlockPos(3, 2, 3));
				clearActiveRaidFixture(fixtureId, exitPath);
				context.assertTrue(!CrossedRaidManager.isRaidActive(fixtureId), "owned fixture must be removed");
					context.assertTrue(CrossedRaidManager.isRaidActive(unrelatedId)
							&& activeRaidFixtures().get(unrelatedId) == unrelated,
							"cleanup must preserve unrelated raid identity and state on " + exitPath);
				}

				// Reuse the owned fixture id to prove the V2 RAID provider retires only
				// after V2's strict coordinate arrival and stays retired across raid refresh.
				BlockPos raidObjectiveRelative = new BlockPos(5, 2, 2);
				BlockPos raidObjective = context.getAbsolutePos(raidObjectiveRelative);
				context.setBlockState(raidObjectiveRelative.down(), Blocks.BEDROCK);
				registerActiveRaidFixture(context, hunter, fixtureId, raidObjectiveRelative);
				GameTestEntityAccess.clearTargetGoals(hunter);
				hunter.setHuntingPartyId(UUID.randomUUID());
				hunter.setActiveRaidId(fixtureId);
				hunter.setHuntingPartyInvestigationTarget(raidObjective, 200L);
				hunter.setOnGround(true);
				context.assertTrue(hunter.isTravelingToHuntingGoal(),
						"V2 RAID must not inherit legacy's wider ten-block arrival radius");

				Vec3d inside = Vec3d.ofBottomCenter(raidObjective).add(-1.75D, 0.0D, 0.0D);
				hunter.refreshPositionAndAngles(inside.x, inside.y, inside.z, 0.0F, 0.0F);
				hunter.setOnGround(true);
				com.branrod.crossednomad.entity.ai.CrossedTraversalGoal traversal = hunter.getTraversalGoal();
				traversal.start();
				traversal.tick();
				context.assertTrue(traversal.getObjective() != null
						&& traversal.getObjective().kind() == com.branrod.crossednomad.entity.ai.TraversalObjective.Kind.RAID,
						"fixture must reach through the real V2 RAID provider");
				context.assertTrue(hunter.hasMarkedHuntingPartyInvestigationReached(),
						"V2 RAID arrival must mark the shared operation assignment reached");
				context.assertTrue(CrossedRaidManager.isRaidActive(fixtureId),
						"V2 arrival must retire travel without ending the active raid");
					try {
					var refresh = CrossedRaidManager.class.getDeclaredMethod(
							"refreshRaidObjectives", CrossedRaid.class, List.class);
					refresh.setAccessible(true);
					refresh.invoke(null, activeRaidFixtures().get(fixtureId), List.of(hunter));
				} catch (ReflectiveOperationException exception) {
					throw new AssertionError(exception);
				}
					context.assertTrue(hunter.hasMarkedHuntingPartyInvestigationReached(),
							"same-coordinate raid refresh must not resurrect completed V2 travel");
					traversal.tick();
					context.assertTrue(!hunter.isTravelingToHuntingGoal(),
							"same-coordinate raid refresh must keep the reached operation retired");
					context.assertTrue(traversal.getObjective() == null
							|| traversal.getObjective().kind() != com.branrod.crossednomad.entity.ai.TraversalObjective.Kind.RAID,
							"same-coordinate raid refresh must not recreate the retired RAID traversal objective");
					traversal.stop();
			} finally {
				activeRaidFixtures().remove(fixtureId);
				activeRaidFixtures().remove(unrelatedId);
			hunter.discard();
		}
		context.complete();
	}

	private static void clearActiveRaidFixture(UUID raidId, String exitPath) {
		activeRaidFixtures().remove(raidId);
		boolean activeAfterClear = CrossedRaidManager.isRaidActive(raidId);
		CrossedNomad.LOGGER.info(
				"GameTest raid fixture cleanup: path={}, raidId={}, activeAfterClear={}",
				exitPath,
				raidId,
				activeAfterClear);
		if (activeAfterClear) {
			throw new AssertionError("raid fixture remained active after cleanup on " + exitPath);
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, CrossedRaid> activeRaidFixtures() {
		try {
			Field field = CrossedRaidManager.class.getDeclaredField("ACTIVE_RAIDS");
			field.setAccessible(true);
			return (Map<UUID, CrossedRaid>) field.get(null);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to access active raids for the GameTest fixture", exception);
		}
	}

	private static final class MutableTestPlayer extends PlayerEntity {
		private boolean spectator;
		private boolean creative;

		private MutableTestPlayer(ServerWorld world, BlockPos pos, GameProfile profile) {
			super(world, pos, 0.0F, profile);
		}

		private void setSpectator(boolean spectator) {
			this.spectator = spectator;
		}

		private void setCreative(boolean creative) {
			this.creative = creative;
		}

		@Override
		public boolean isSpectator() {
			return this.spectator;
		}

		@Override
		public boolean isCreative() {
			return this.creative;
		}
	}

	private enum PlayerInvalidation {
		SPECTATOR("spectator", "entering spectator mode") {
			@Override
			void apply(MutableTestPlayer target) {
				target.setSpectator(true);
			}

			@Override
			boolean isInvalid(MutableTestPlayer target) {
				return target.isSpectator();
			}
		},
		CREATIVE("creative", "entering creative mode") {
			@Override
			void apply(MutableTestPlayer target) {
				target.setCreative(true);
			}

			@Override
			boolean isInvalid(MutableTestPlayer target) {
				return target.isCreative();
			}
		},
		DEATH("death", "dying") {
			@Override
			void apply(MutableTestPlayer target) {
				target.setHealth(0.0F);
			}

			@Override
			boolean isInvalid(MutableTestPlayer target) {
				return !target.isAlive();
			}
		},
		REMOVAL("removal", "server-side removal equivalent to logout") {
			@Override
			void apply(MutableTestPlayer target) {
				target.discard();
			}

			@Override
			boolean isInvalid(MutableTestPlayer target) {
				return target.isRemoved();
			}
		};

		private final String id;
		private final String description;

		PlayerInvalidation(String id, String description) {
			this.id = id;
			this.description = description;
		}

		abstract void apply(MutableTestPlayer target);

		abstract boolean isInvalid(MutableTestPlayer target);
	}

	private static BlockPos parseTerrainActionBlock(String summary) {
		int marker = summary == null ? -1 : summary.indexOf(" @");
		int start = marker < 0 ? -1 : marker + 2;
		int end = start < 0 ? -1 : summary.indexOf(' ', start);
		if (start < 0 || end <= start) {
			throw new IllegalArgumentException("terrain summary has no action block: " + summary);
		}

		String[] coordinates = summary.substring(start, end).split(",", -1);
		if (coordinates.length != 3) {
			throw new IllegalArgumentException("terrain summary has malformed action block: " + summary);
		}
		return new BlockPos(
				Integer.parseInt(coordinates[0]),
				Integer.parseInt(coordinates[1]),
				Integer.parseInt(coordinates[2]));
	}

	private static BlockPos toArenaPos(TestContext context, BlockPos absolutePos) {
		BlockPos origin = context.getAbsolutePos(BlockPos.ORIGIN);
		BlockPos absoluteX = context.getAbsolutePos(new BlockPos(1, 0, 0));
		BlockPos absoluteZ = context.getAbsolutePos(new BlockPos(0, 0, 1));
		int deltaX = absolutePos.getX() - origin.getX();
		int deltaY = absolutePos.getY() - origin.getY();
		int deltaZ = absolutePos.getZ() - origin.getZ();
		int localX = deltaX * (absoluteX.getX() - origin.getX())
				+ deltaZ * (absoluteX.getZ() - origin.getZ());
		int localZ = deltaX * (absoluteZ.getX() - origin.getX())
				+ deltaZ * (absoluteZ.getZ() - origin.getZ());
		return new BlockPos(localX, deltaY, localZ);
	}

	private static int countBridgeBlocks(TestContext context) {
		int count = 0;
		for (int x = GAP_START_X; x <= GAP_END_X; x++) {
			for (int z = 1; z <= 3; z++) {
				if (context.getBlockState(new BlockPos(x, FLOOR_Y, z)).isOf(Blocks.COBBLESTONE)) {
					count++;
				}
			}
		}
		return count;
	}

	private static boolean hasReachedFarPlatform(TestContext context, HunterCrossedEntity hunter) {
		return hunter.getX() >= context.getAbsolutePos(new BlockPos(GAP_END_X + 1, FEET_Y, 2)).getX();
	}

	private static boolean hasReachedContentionExit(TestContext context, HunterCrossedEntity hunter) {
		return hunter.isAlive()
				&& hunter.getX() >= context.getAbsolutePos(new BlockPos(CONTENTION_EXIT_X, FEET_Y, 3)).getX()
				&& hunter.getY() >= context.getAbsolutePos(
						new BlockPos(CONTENTION_EXIT_X, FEET_Y, 3)).getY() - 0.5D;
	}

	private static void updateCrossedExit(
			TestContext context,
			List<HunterCrossedEntity> hunters,
			boolean[] crossedExit) {
		for (int index = 0; index < hunters.size(); index++) {
			crossedExit[index] |= hasReachedContentionExit(context, hunters.get(index));
		}
	}

	/** Captures the first unsupported entry before a later fall can erase its path and movement evidence. */
	private static void captureFirstUnbuiltContentionGapEntry(
			TestContext context,
			List<HunterCrossedEntity> hunters,
			VillagerEntity target,
			String[] firstEntry,
			Map<UUID, List<String>> edgeHistory) {
		if (firstEntry[0] != null) {
			return;
		}
		for (int index = 0; index < hunters.size(); index++) {
			HunterCrossedEntity hunter = hunters.get(index);
			BlockPos local = toArenaPos(context, hunter.getBlockPos());
			if (local.getX() < CONTENTION_GAP_START_X || local.getX() > CONTENTION_GAP_END_X
					|| local.getZ() != 3 || local.getY() < ARENA_BOTTOM_Y + 1
					|| local.getY() > FEET_Y + 1
					|| !context.getBlockState(new BlockPos(local.getX(), FLOOR_Y, 3)).isAir()) {
				continue;
			}
			Path path = hunter.getNavigation().getCurrentPath();
			BlockPos nextNode = path != null && path.getCurrentNodeIndex() < path.getLength()
					? path.getNode(path.getCurrentNodeIndex()).getBlockPos() : null;
			BlockPos nextLocal = nextNode == null ? null : toArenaPos(context, nextNode);
			List<HunterCrossedEntity> nearby = hunter.getWorld().getEntitiesByClass(
					HunterCrossedEntity.class, hunter.getBoundingBox().expand(1.25D, 0.75D, 1.25D),
					other -> other != hunter && other.isAlive());
			String entry = "tick=" + context.getTick() + " actor=" + index
					+ " local=" + local + " pos=" + hunter.getPos()
					+ " velocity=" + hunter.getVelocity() + " ground=" + hunter.isOnGround()
					+ " collision=" + hunter.horizontalCollision
					+ " floor=" + context.getBlockState(local.down())
					+ " next=" + nextLocal
					+ " nextFloor=" + (nextLocal == null ? "none" : context.getBlockState(nextLocal.down()))
					+ " path=" + (path == null ? "null"
							: "reaches=" + path.reachesTarget() + ",finished=" + path.isFinished()
									+ ",node=" + path.getCurrentNodeIndex() + "/" + path.getLength()
									+ ",end=" + (path.getEnd() == null ? "null" : toArenaPos(context, path.getEnd().getBlockPos()))
									+ ",target=" + toArenaPos(context, path.getTarget()))
					+ " navIdle=" + hunter.getNavigation().isIdle()
					+ " safeFall=" + hunter.getSafeFallDistance()
					+ " plannedDrop=" + hunter.getMaximumPlannedDrop()
					+ " targetHeld=" + (hunter.getTarget() == target)
					+ " neighbors=" + nearby.size() + nearby.stream()
							.sorted(Comparator.comparingDouble(hunter::squaredDistanceTo))
							.limit(3)
							.map(other -> toArenaPos(context, other.getBlockPos()) + ":" + other.getVelocity()
									+ ":yield=" + other.isCrowdPassageYielding())
							.toList()
					+ " yielding=" + hunter.isCrowdPassageYielding()
					+ " bridge=" + bridgeBlockPositions(context)
					+ " terrain=" + hunter.getTerrainDebugSummary()
					+ " edgeNow=" + terminalEdgeHoldDiagnostic(hunter)
					+ " edgeHistory=" + edgeHistory.get(hunter.getUuid());
			firstEntry[0] = entry;
			CrossedNomad.LOGGER.info("[ContentionFirstGapEntry] {}", entry);
			return;
		}
		for (HunterCrossedEntity hunter : hunters) {
			BlockPos local = toArenaPos(context, hunter.getBlockPos());
			if (local.getX() < CONTENTION_APPROACH_X - 1
					|| local.getX() > CONTENTION_GAP_END_X || local.getZ() != 3) {
				continue;
			}
			List<String> samples = edgeHistory.computeIfAbsent(hunter.getUuid(), ignored -> new ArrayList<>(5));
			samples.add("tick=" + context.getTick() + " pos=" + hunter.getPos()
					+ " velocity=" + hunter.getVelocity() + " edge=" + terminalEdgeHoldDiagnostic(hunter));
			if (samples.size() > 5) { samples.removeFirst(); }
		}
	}

	/** Failure-only reflection keeps edge provenance observable without adding production logging. */
	private static String terminalEdgeHoldDiagnostic(HunterCrossedEntity hunter) {
		Object goal = hunter.getTraversalGoal();
		StringBuilder result = new StringBuilder();
		if (hunter.getNavigation() instanceof CrossedNavigationRequest request) {
			result.append("navRev=").append(request.crossedNomad$getRequestRevision());
		}
		for (String name : List.of("ownedRequest", "ownedPath", "terminalEdgeHoldStand",
				"terminalEdgeHoldUntil", "terminalEdgeHoldRequest", "terminalEdgeLastArmedRequest",
				"lastProbe", "lastFreshProbeAt", "terminalEdgeLastArmDiagnostic")) {
			try {
				Field field = goal.getClass().getDeclaredField(name);
				field.setAccessible(true);
				Object value = field.get(goal);
				if (value instanceof Path path) {
					value = "end=" + (path.getEnd() == null ? null : path.getEnd().getBlockPos())
							+ "/finished=" + path.isFinished() + "/reach=" + path.reachesTarget();
				}
				result.append(' ').append(name).append('=').append(value);
			} catch (ReflectiveOperationException ex) {
				result.append(' ').append(name).append("=unavailable");
			}
		}
		return result.toString();
	}

	private static String naturalProbeDiagnostic(HunterCrossedEntity hunter, LivingEntity target) {
		Path current = hunter.getNavigation().getCurrentPath();
		Path fresh = CrossedNaturalPathProbe.findFreshPathTo(hunter, target, 1);
		BlockPos endpoint = fresh == null || fresh.getEnd() == null ? null : fresh.getEnd().getBlockPos();
		return "pos=" + hunter.getPos() + " live=" + summarizeProbePath(current)
				+ " fresh=" + summarizeProbePath(fresh)
				+ " endDistanceSq=" + (endpoint == null ? "none"
					: Vec3d.ofBottomCenter(endpoint).squaredDistanceTo(hunter.getPos()))
				+ " targetDistanceSq=" + hunter.squaredDistanceTo(target)
				+ " edge=" + terminalEdgeHoldDiagnostic(hunter);
	}

	private static String summarizeProbePath(Path path) {
		return path == null ? "null" : "reach=" + path.reachesTarget()
				+ "/finish=" + path.isFinished() + "/node=" + path.getCurrentNodeIndex()
				+ "/len=" + path.getLength() + "/end="
				+ (path.getEnd() == null ? "null" : path.getEnd().getBlockPos());
	}

	private static long countTrue(boolean[] values) {
		long count = 0L;
		for (boolean value : values) {
			if (value) {
				count++;
			}
		}
		return count;
	}

	private static String firstNeverReached(List<HunterCrossedEntity> hunters, boolean[] crossedExit) {
		for (int index = 0; index < hunters.size(); index++) {
			if (!crossedExit[index]) {
				HunterCrossedEntity hunter = hunters.get(index);
				return index + ":" + hunter.getBlockPos().toShortString()
							+ " " + hunter.getTerrainDebugSummary();
			}
		}
		return "none";
	}

	private static int countContentionBridgeBlocks(TestContext context) {
		int count = 0;
		for (int x = CONTENTION_GAP_START_X; x <= CONTENTION_GAP_END_X; x++) {
			if (context.getBlockState(new BlockPos(x, FLOOR_Y, 3)).isOf(Blocks.COBBLESTONE)) {
				count++;
			}
		}
		return count;
	}

	private static String bridgeBlockPositions(TestContext context) {
		StringBuilder result = new StringBuilder("[");
		for (int x = CONTENTION_GAP_START_X; x <= CONTENTION_GAP_END_X; x++) {
			if (context.getBlockState(new BlockPos(x, FLOOR_Y, 3)).isOf(Blocks.COBBLESTONE)) {
				if (result.length() > 1) {
					result.append(',');
				}
				result.append(x);
			}
		}
		return result.append(']').toString();
	}

	private static String summarizeActors(List<HunterCrossedEntity> hunters, VillagerEntity target) {
		StringBuilder result = new StringBuilder("[");
		int included = Math.min(hunters.size(), 4);
		for (int index = 0; index < included; index++) {
			HunterCrossedEntity hunter = hunters.get(index);
			if (index > 0) {
				result.append(" | ");
			}
			result.append(hunter.getBlockPos().toShortString())
					.append(" pos=").append(String.format(
							java.util.Locale.ROOT,
							"%.2f,%.2f,%.2f",
							hunter.getX(), hunter.getY(), hunter.getZ()))
					.append(" d2=").append(String.format(java.util.Locale.ROOT, "%.2f", hunter.squaredDistanceTo(target)))
					.append(" ground=").append(hunter.isOnGround())
					.append(" collision=").append(hunter.horizontalCollision)
					.append(" yielding=").append(hunter.isCrowdPassageYielding())
						.append(' ').append(hunter.getTerrainDebugSummary());
		}
		if (hunters.size() > included) {
			result.append(" | +").append(hunters.size() - included).append(" more");
		}
		return result.append(']').toString();
	}

	private static String summarizeContentionOccupancy(
			TestContext context,
			List<HunterCrossedEntity> hunters) {
		Map<String, Integer> occupancy = new TreeMap<>();
		for (HunterCrossedEntity hunter : hunters) {
			BlockPos relative = toArenaPos(context, hunter.getBlockPos());
			String cell = relative.getX() + "," + relative.getY() + "," + relative.getZ();
			occupancy.merge(cell, 1, Integer::sum);
		}
		return occupancy.toString();
	}

	private static String summarizeTerrainWorker(
			List<HunterCrossedEntity> hunters,
			VillagerEntity target) {
		for (HunterCrossedEntity hunter : hunters) {
			if (hunter.isTerrainAccessActive()) {
				return hunter.getPos()
						+ " velocity=" + hunter.getVelocity()
						+ " ground=" + hunter.isOnGround()
						+ " collision=" + hunter.horizontalCollision
						+ " d2=" + String.format(
								java.util.Locale.ROOT,
								"%.2f",
								hunter.squaredDistanceTo(target))
						+ ' ' + hunter.getTerrainDebugSummary();
			}
		}
		return "none";
	}

	private static int countContentionCobblestone(TestContext context) {
		int count = 0;
		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 4; y++) {
				for (int z = 0; z <= 7; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static String contentionCobblestonePositions(TestContext context) {
		List<String> positions = new ArrayList<>(8);
		for (int x = 0; x <= CONTENTION_ARENA_MAX_X; x++) {
			for (int y = ARENA_BOTTOM_Y; y <= ARENA_TOP_Y + 4; y++) {
				for (int z = 0; z <= 7; z++) {
					if (context.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.COBBLESTONE)) {
						positions.add(x + "," + y + "," + z);
					}
				}
			}
		}
		return positions.toString();
	}

	private static String boundedDiagnostic(String diagnostic) {
		// Failed GameTest messages are persisted in a structure-block book whose NBT
		// string is capped at 1024 characters. Keep enough room for Minecraft's own
		// location prefix so a useful failure cannot itself make the test chunk fail
		// to save and flood the log with repeated serialization exceptions.
		return diagnostic.length() <= 900
				? diagnostic
				: diagnostic.substring(0, 897) + "...";
	}
}
