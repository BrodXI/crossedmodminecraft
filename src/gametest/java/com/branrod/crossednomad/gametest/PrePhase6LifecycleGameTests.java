package com.branrod.crossednomad.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.raid.CrossedRaid;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.raid.CrossedRaidTarget;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

public final class PrePhase6LifecycleGameTests implements FabricGameTest {
	private static final List<Entity> cohesionDimensionExternalEntities = new ArrayList<>();
	private static final List<Entity> cohesionLeaderScopeExternalEntities = new ArrayList<>();

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_raid_restore")
	public void restoredInactiveRaidIsClearedBeforeFirstAiTick(TestContext context) {
		HunterCrossedEntity original = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		original.setAiDisabled(true);
		UUID staleRaidId = UUID.randomUUID();
		original.setActiveRaidId(staleRaidId);
		original.setHuntingPartyInvestigationTarget(context.getAbsolutePos(new BlockPos(5, 2, 2)), 400L);
		NbtCompound saved = new NbtCompound();
		original.writeCustomDataToNbt(saved);
		original.discard();

		HunterCrossedEntity restored = ModEntities.HUNTER_CROSSED.create(context.getWorld());
		context.assertTrue(restored != null, "restored raid fixture must create a Hunter");
		BlockPos spawn = context.getAbsolutePos(new BlockPos(3, 2, 2));
		restored.refreshPositionAndAngles(spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D, 0.0F, 0.0F);
		restored.setNoGravity(true);
		restored.readCustomDataFromNbt(saved);
		context.assertEquals(restored.getActiveRaidId(), staleRaidId,
				"fixture must restore the stale persisted raid id before validation");
		context.assertTrue(context.getWorld().spawnEntity(restored), "restored Hunter must join the server world");

		restored.tick();

		context.assertTrue(restored.getActiveRaidId() == null,
				"inactive persisted raid identity must be cleared on the first server tick before AI runs");
		context.assertTrue(!restored.hasActiveHuntingPartyInvestigation(),
				"clearing a stale raid must also remove its persisted raid objective");
		restored.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_raid_membership")
	public void stalePersistedRaidMemberCannotRefreshClearedOrReassignedAssignment(TestContext context) {
		HunterCrossedEntity hunter = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		hunter.setAiDisabled(true);
		hunter.setNoGravity(true);
		UUID raidAId = UUID.randomUUID();
		UUID raidBId = UUID.randomUUID();
		BlockPos raidATarget = hunter.getBlockPos().add(40, 0, 0);
		BlockPos raidBTarget = hunter.getBlockPos().add(-40, 0, 0);
		CrossedRaid raidA = raid(context, hunter, raidAId, raidATarget);
		CrossedRaid raidB = raid(context, hunter, raidBId, raidBTarget);
		Map<UUID, CrossedRaid> activeRaids = activeRaidFixtures();

		try {
			activeRaids.put(raidAId, raidA);
			hunter.setActiveRaidId(raidAId);
			hunter.clearHuntingPartyInvestigation();
			invokeRaidUpdate(context.getWorld(), raidA);
			context.assertEquals(hunter.getHuntingPartyInvestigationTarget(), raidATarget,
					"a live member whose current raid identity matches must still receive raid objective refresh");

			hunter.finishRaidAssignment();
			invokeRaidUpdate(context.getWorld(), raidA);
			context.assertTrue(hunter.getActiveRaidId() == null,
					"cleared raid identity must remain cleared after the stale persisted raid updates");
			context.assertTrue(hunter.getHuntingPartyInvestigationTarget() == null,
					"stale persisted membership must not recreate an objective after assignment cleanup");

			activeRaids.put(raidBId, raidB);
			hunter.setActiveRaidId(raidBId);
			hunter.setHuntingPartyInvestigationTarget(raidBTarget, 400L);
			invokeRaidUpdate(context.getWorld(), raidA);
			context.assertEquals(hunter.getActiveRaidId(), raidBId,
					"an old raid member list must not replace the entity's newer raid identity");
			context.assertEquals(hunter.getHuntingPartyInvestigationTarget(), raidBTarget,
					"raid A must not overwrite raid B's coordinate objective for the same persisted UUID");
		} finally {
			activeRaids.remove(raidAId);
			activeRaids.remove(raidBId);
			hunter.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_terrain_lifecycle")
	public void terrainClaimsAndActiveRoutesTearDownAcrossRemovalPaths(TestContext context) {
		ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
		context.assertTrue(nether != null, "the dedicated GameTest server must expose the Nether");
		nether.getChunk(0, 0);

		for (int index = 0; index < 4; index++) {
			HunterCrossedEntity actor = context.spawnEntity(
					ModEntities.HUNTER_CROSSED,
					new BlockPos(2 + index, 2, 2));
			actor.setAiDisabled(true);
			actor.setNoGravity(true);
			BlockPos stand = actor.getBlockPos().toImmutable();
			BlockPos action = stand.east();
			BlockPos objective = stand.east(4);
			UUID objectiveToken = UUID.randomUUID();
			context.assertTrue(CrossedTerrainCoordinator.tryClaim(
					actor, action, stand, objective, objectiveToken, "BREAK"),
					"fixture must own a transient claim/route before removal path " + index);
			context.assertTrue(CrossedTerrainCoordinator.ownsClaim(actor, action, stand),
					"fixture claim must be live before removal path " + index);
			context.assertTrue(CrossedTerrainCoordinator.getSharedRouteDebugSummary(actor, objective, objectiveToken)
					.contains("self:BREAK"), "fixture route must be live before removal path " + index);

			Entity transferred = null;
			switch (index) {
				case 0 -> actor.kill();
				case 1 -> actor.discard();
				case 2 -> actor.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
				case 3 -> transferred = actor.teleportTo(new TeleportTarget(
						nether,
						new Vec3d(0.5D, 80.0D, 0.5D),
						Vec3d.ZERO,
						0.0F,
						0.0F,
						TeleportTarget.NO_OP));
				default -> throw new IllegalStateException("unexpected removal fixture index " + index);
			}

				try {
					if (index == 3) {
						context.assertTrue(transferred != null, "dimension-transfer fixture must complete");
					}
					context.assertTrue(!CrossedTerrainCoordinator.ownsClaim(actor, action, stand),
							"claim must be released synchronously on removal path " + index);
					context.assertTrue(!CrossedTerrainCoordinator.getSharedRouteDebugSummary(actor, objective, objectiveToken)
							.contains("self:BREAK"), "active route must be released synchronously on removal path " + index);
				} finally {
					if (transferred instanceof AbstractCrossedEntity crossed) {
						crossed.discard();
					}
				}
			}

		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_completed_route")
	public void removalPreservesCompletedRouteUntilItsFixedTtl(TestContext context) {
		HunterCrossedEntity actor = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		actor.setAiDisabled(true);
		actor.setNoGravity(true);
		BlockPos committed = actor.getBlockPos().east();
		BlockPos objective = actor.getBlockPos().east(4);
		UUID objectiveToken = UUID.randomUUID();
		context.assertTrue(CrossedTerrainCoordinator.retainCompletedRoute(
				actor, List.of(committed), objective, objectiveToken),
				"fixture must publish a completed fixed-TTL route");
		context.assertTrue(CrossedTerrainCoordinator.getSharedRouteDebugSummary(actor, objective, objectiveToken)
				.contains("self:COMPLETED"), "completed route must exist before removal");

		actor.discard();

		context.assertTrue(CrossedTerrainCoordinator.getSharedRouteDebugSummary(actor, objective, objectiveToken)
				.contains("self:COMPLETED"),
				"entity removal must preserve completed shared corridor metadata for its fixed TTL");
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_cohesion_dimension", tickLimit = 160)
	public void productionCohesionGroupingSeparatesOneCrewAcrossDimensions(TestContext context) {
		UUID crewId = UUID.randomUUID();
		HunterCrossedEntity overworld = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		overworld.setAiDisabled(true);
		overworld.setNoGravity(true);
		overworld.setPersistent();
		overworld.makeCrewLeader(crewId);
		overworld.setPersistedCohesionValue(70);

		ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
		context.assertTrue(nether != null, "the dedicated GameTest server must expose the Nether");
		nether.getChunk(0, 0);
		HunterCrossedEntity netherMember = trackExternal(
				cohesionDimensionExternalEntities,
				ModEntities.HUNTER_CROSSED.create(nether));
		context.assertTrue(netherMember != null, "Nether cohesion fixture must create a Hunter");
		netherMember.refreshPositionAndAngles(0.5D, 80.0D, 0.5D, 0.0F, 0.0F);
		netherMember.setAiDisabled(true);
		netherMember.setNoGravity(true);
		netherMember.setPersistent();
		netherMember.makeCrewLeader(crewId);
		netherMember.setPersistedCohesionValue(25);
		context.assertTrue(nether.spawnEntity(netherMember), "Nether cohesion fixture must join the production world list");

		long startedAt = context.getWorld().getServer().getTicks();
		context.runAtEveryTick(() -> {
			if (context.getWorld().getServer().getTicks() - startedAt < 105L) {
				return;
			}

			try {
				int overworldBefore = CrewCohesionManager.getValue(overworld);
				int netherBefore = CrewCohesionManager.getValue(netherMember);
				context.assertTrue(overworldBefore != netherBefore,
						"production grouping must not merge one persisted crew id across dimensions");

				CrewCohesionManager.reportPathFailure(overworld);
				context.assertEquals(CrewCohesionManager.getValue(overworld), Math.max(0, overworldBefore - 2),
						"Overworld group adjustment must apply to its own production group");
				context.assertEquals(CrewCohesionManager.getValue(netherMember), netherBefore,
						"Overworld group adjustment must not leak into the Nether group with the same crew id");
			} finally {
				overworld.discard();
				netherMember.discard();
			}
			context.complete();
		});
	}

		@AfterBatch(batchId = "prephase6_cohesion_dimension")
		public static void cleanupCohesionDimensionExternalEntities(ServerWorld world) {
			discardTrackedExternal(cohesionDimensionExternalEntities);
		}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_cohesion_stale_index", tickLimit = 160)
		public void invalidatedHuntFollowerCannotUseCachedCrewGroupBeforeNextSweep(TestContext context) {
			HunterCrossedEntity leader = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
			HunterCrossedEntity follower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2));
			UUID crewId = UUID.randomUUID();
			UUID partyId = UUID.randomUUID();
			leader.makeCrewLeader(crewId);
			leader.setHuntingPartyId(partyId);
			leader.makeHuntLeader(leader.getRandom(), false);
			follower.setHuntingPartyId(partyId);
			follower.setHuntingPartyLeader(leader);
			leader.setPersistedCohesionValue(80);
			follower.setPersistedCohesionValue(80);
			for (HunterCrossedEntity actor : List.of(leader, follower)) {
				actor.setAiDisabled(true);
				actor.setNoGravity(true);
				actor.setPersistent();
			}
			context.assertTrue(follower.getHuntingPartyLeader() == leader,
					"fixture must begin with a valid same-operation hunt leader");

			long startedAt = context.getWorld().getServer().getTicks();
			context.runAtEveryTick(() -> {
				if (context.getWorld().getServer().getTicks() - startedAt < 105L) {
					return;
				}

				try {
					int leaderBefore = CrewCohesionManager.getValue(leader);
					int followerBefore = CrewCohesionManager.getValue(follower);
					context.assertEquals(followerBefore, leaderBefore,
							"production cohesion sweep must first index the valid follower into the leader crew");

					follower.setHuntingPartyId(UUID.randomUUID());
					context.assertTrue(follower.getHuntingPartyLeader() == null,
							"operation change must invalidate leadership while the cached cohesion index remains from the prior sweep");

					CrewCohesionManager.reportPathFailure(follower);
					context.assertEquals(CrewCohesionManager.getValue(leader), leaderBefore,
							"invalid follower path failure must not mutate the former leader crew through a cached group key");
					context.assertEquals(CrewCohesionManager.getValue(follower), followerBefore,
							"invalid follower getValue must fall back to persisted cohesion instead of stale crew data");
				} finally {
					leader.discard();
					follower.discard();
				}
				context.complete();
			});
		}

		@GameTest(templateName = EMPTY_STRUCTURE, batchId = "prephase6_cohesion_leader_scope", tickLimit = 160)
		public void productionCohesionRejectsInvalidHuntLeaderLinks(TestContext context) {
		HunterCrossedEntity wrongOperationLeader = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(1, 2, 1));
		HunterCrossedEntity wrongOperationFollower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 1));
		wrongOperationLeader.makeCrewLeader(UUID.randomUUID());
		wrongOperationLeader.setHuntingPartyId(UUID.randomUUID());
		wrongOperationFollower.setHuntingPartyId(UUID.randomUUID());
		wrongOperationFollower.setHuntingPartyLeader(wrongOperationLeader);
		wrongOperationFollower.setPersistedCohesionValue(74);

		HunterCrossedEntity formerLeader = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(1, 2, 3));
		HunterCrossedEntity formerFollower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		UUID formerParty = UUID.randomUUID();
		formerLeader.makeCrewLeader(UUID.randomUUID());
		formerLeader.setHuntingPartyId(formerParty);
		formerFollower.setHuntingPartyId(formerParty);
		formerFollower.setHuntingPartyLeader(formerLeader);
		context.assertTrue(formerFollower.getHuntingPartyLeader() == formerLeader,
				"control former-leader link must resolve before leadership is retired");
		formerLeader.finishHuntingAssignment();
		formerFollower.setPersistedCohesionValue(68);

		ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
		context.assertTrue(nether != null, "the dedicated GameTest server must expose the Nether");
		nether.getChunk(0, 0);
		HunterCrossedEntity wrongDimensionLeader = trackExternal(
				cohesionLeaderScopeExternalEntities,
				ModEntities.HUNTER_CROSSED.create(nether));
		context.assertTrue(wrongDimensionLeader != null, "wrong-dimension fixture must create a Hunter leader");
		wrongDimensionLeader.refreshPositionAndAngles(0.5D, 80.0D, 0.5D, 0.0F, 0.0F);
		wrongDimensionLeader.makeCrewLeader(UUID.randomUUID());
		UUID wrongDimensionParty = UUID.randomUUID();
		wrongDimensionLeader.setHuntingPartyId(wrongDimensionParty);
		context.assertTrue(nether.spawnEntity(wrongDimensionLeader), "wrong-dimension leader must join the Nether");
		HunterCrossedEntity wrongDimensionFollower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 5));
		wrongDimensionFollower.setHuntingPartyId(wrongDimensionParty);
		wrongDimensionFollower.setHuntingPartyLeader(wrongDimensionLeader);
		wrongDimensionFollower.setPersistedCohesionValue(62);

		HunterCrossedEntity validLeader = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(4, 2, 1));
		HunterCrossedEntity validFollower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(5, 2, 1));
		UUID validParty = UUID.randomUUID();
		validLeader.makeCrewLeader(UUID.randomUUID());
		validLeader.setHuntingPartyId(validParty);
		validFollower.setHuntingPartyId(validParty);
		validFollower.setHuntingPartyLeader(validLeader);
		validLeader.setPersistedCohesionValue(90);
		validFollower.setPersistedCohesionValue(40);

		for (HunterCrossedEntity actor : List.of(
				wrongOperationLeader, wrongOperationFollower, formerLeader, formerFollower,
				wrongDimensionFollower, validLeader, validFollower)) {
			actor.setAiDisabled(true);
			actor.setNoGravity(true);
			actor.setPersistent();
		}
		wrongDimensionLeader.setAiDisabled(true);
		wrongDimensionLeader.setNoGravity(true);
		wrongDimensionLeader.setPersistent();

		context.assertTrue(wrongOperationFollower.getHuntingPartyLeader() == null,
				"wrong-operation leader UUID must fail current-operation validation");
		context.assertTrue(formerFollower.getHuntingPartyLeader() == null,
				"former hunt leader UUID must fail current-leadership validation");
		context.assertTrue(wrongDimensionFollower.getHuntingPartyLeader() == null,
				"wrong-dimension leader UUID must fail current-world validation");
		context.assertTrue(validFollower.getHuntingPartyLeader() == validLeader,
				"same-dimension same-operation current hunt leader remains valid");

		long startedAt = context.getWorld().getServer().getTicks();
		context.runAtEveryTick(() -> {
			if (context.getWorld().getServer().getTicks() - startedAt < 105L) {
				return;
			}

			try {
				context.assertEquals(CrewCohesionManager.getValue(wrongOperationFollower), 74,
						"wrong-operation leader UUID must not merge the follower into the leader crew");
				context.assertEquals(CrewCohesionManager.getValue(formerFollower), 68,
						"former leader UUID must not create a phantom cohesion group");
				context.assertEquals(CrewCohesionManager.getValue(wrongDimensionFollower), 62,
						"wrong-dimension leader UUID must not create a local phantom cohesion group");
				context.assertEquals(CrewCohesionManager.getValue(validFollower), CrewCohesionManager.getValue(validLeader),
						"valid hunt follower must still resolve through its leader into the shared cohesion group");
			} finally {
				wrongOperationLeader.discard();
				wrongOperationFollower.discard();
				formerLeader.discard();
				formerFollower.discard();
				wrongDimensionLeader.discard();
				wrongDimensionFollower.discard();
				validLeader.discard();
				validFollower.discard();
			}
			context.complete();
		});
	}

	@AfterBatch(batchId = "prephase6_cohesion_leader_scope")
	public static void cleanupCohesionLeaderScopeExternalEntities(ServerWorld world) {
		discardTrackedExternal(cohesionLeaderScopeExternalEntities);
	}

	private static <T extends Entity> T trackExternal(List<Entity> tracked, T entity) {
		if (entity != null) {
			tracked.add(entity);
		}
		return entity;
	}

	private static void discardTrackedExternal(List<Entity> tracked) {
		for (Entity entity : tracked) {
			if (entity != null && !entity.isRemoved()) {
				entity.discard();
			}
		}
		tracked.clear();
	}

	private static CrossedRaid raid(TestContext context, AbstractCrossedEntity member, UUID raidId, BlockPos target) {
		return new CrossedRaid(
				raidId,
				new CrossedRaidTarget(context.getWorld().getRegistryKey(), target, CrossedRaidTarget.Source.DEBUG, 0.0D, 0.0D),
				CrossedRaid.Tier.SMALL,
				List.of(member.getUuid()),
				member.getUuid(),
				context.getWorld().getTime());
	}

	private static void invokeRaidUpdate(ServerWorld world, CrossedRaid raid) {
		try {
			var method = CrossedRaidManager.class.getDeclaredMethod("updateRaid", ServerWorld.class, CrossedRaid.class);
			method.setAccessible(true);
			method.invoke(null, world, raid);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, CrossedRaid> activeRaidFixtures() {
		try {
			var field = CrossedRaidManager.class.getDeclaredField("ACTIVE_RAIDS");
			field.setAccessible(true);
			return (Map<UUID, CrossedRaid>) field.get(null);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}
}
