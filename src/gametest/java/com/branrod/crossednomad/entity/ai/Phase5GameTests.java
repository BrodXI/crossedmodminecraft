package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/** Production providers and traversal; fixture controls never replace a movement goal. */
public final class Phase5GameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_phase5",
				Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_reuse")
	public void followerReusesIndependentRouteAfterFreshFailure(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		Path original = leader.getNavigation().getCurrentPath();
		c.assertTrue(original != null && original.reachesTarget(), "leader must publish an actual complete route");
		CrossedTraversalGuidance leaderGuidance = leader.getTraversalGoal().guidance();
		c.assertEquals(leaderGuidance.routeSafetyScans(), 0,
				"publishing a traversal-certified complete safe route must not repeat the full-route safety scan");
		int capturedGeometry = leaderGuidance.publishedGeometryReads();
		c.assertTrue(capturedGeometry > 0, "initial publication must capture bounded route geometry");
		leaderGuidance.publish(leader.getTraversalGoal().rawObjective(), original, true);
		c.assertEquals(leaderGuidance.publishedGeometryReads(), capturedGeometry,
				"unchanged same-key unexpired publication must no-op before route geometry capture");
		c.assertEquals(leaderGuidance.routeSafetyScans(), 0,
				"unchanged publication must not add a hidden full-route safety scan");
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 1, "production failure branch must consume guidance");
		c.assertTrue(follower.getTraversalGoal().guidance().reuseGeometryReads() > 0,
				"eligible follower reuse must still validate the captured shared geometry");
		c.assertTrue(follower.getTraversalGoal().guidance().routeSafetyScans() > 0,
				"eligible follower reuse must still perform follower-specific suffix safety validation");
		Path reused = follower.getNavigation().getCurrentPath();
		c.assertTrue(reused != null && reused != original && reused.getNode(0) != original.getNode(0), "consumer owns independent mutable path and nodes");
		c.assertTrue(!follower.canPillarToReach() && follower.getTraversalGoal().getConstructionStarts() == 0
				&& follower.getTraversalGoal().getBreachStarts() == 0, "route never grants terrain capability");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_reuse_proximity")
	public void farFollowerRejectsSharedRouteBeforeGeometryValidation(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,2));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,6));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,2)); assign(c, follower, new BlockPos(6,2,2));
		leader.getTraversalGoal().tick();
		Path original = leader.getNavigation().getCurrentPath();
		c.assertTrue(original != null && original.reachesTarget(), "leader must publish a complete reusable route");
		CrossedTraversalGuidance guidance = follower.getTraversalGoal().guidance();
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		int geometryReads = guidance.reuseGeometryReads();
		int safetyScans = guidance.routeSafetyScans();
		c.assertTrue(guidance.reuse(raw) == null, "far follower must not join a non-adjacent shared suffix");
		c.assertEquals(guidance.reuseGeometryReads(), geometryReads,
				"far follower rejection must happen before shared geometry block-state validation");
		c.assertEquals(guidance.routeSafetyScans(), safetyScans,
				"far follower rejection must happen before follower suffix safety validation");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_isolation")
	public void groupLeaderGeometryAndCapabilityChangesRejectGuidance(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.assignCrewRole(UUID.randomUUID(), leader.getUuid(), CrewRole.NORMAL);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "different group cannot reuse");
		group(leader, follower);
		var interruption = c.spawnEntity(EntityType.VILLAGER, new BlockPos(6,2,5));
		interruption.setAiDisabled(true);
		leader.setTarget(interruption); leader.setTarget(null); interruption.discard();
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "returning to identical objective cannot revive a prior target generation");
		restart(leader);
		follower.assignCrewRole(leader.getCrewId(), UUID.randomUUID(), CrewRole.NORMAL);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "replaced leader UUID invalidates previous guidance");
		group(leader, follower);
		follower.setPathfindingPenalty(PathNodeType.WALKABLE, -1.0F);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "own node restrictions are authoritative");
		follower.setPathfindingPenalty(PathNodeType.WALKABLE, 0.0F);
		c.setBlockState(new BlockPos(4,2,3), Blocks.STONE);
		restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "changed route geometry invalidates snapshot");
		c.setBlockState(new BlockPos(4,2,3), Blocks.AIR);
		restart(leader);
		leader.discard(); restart(follower);
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "removed leader cannot publish");
		follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_fresh")
	public void freshVanillaRouteWinsBeforeGroupReuse(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick(); follower.getTraversalGoal().tick();
		c.assertTrue(follower.getNavigation().getCurrentPath().reachesTarget(), "fresh natural route installed");
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "fresh route outranks guidance");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_fresh_partial")
	public void freshUsefulPartialWinsBeforeGroupReuse(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,9,4));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,9,5));
		group(leader, follower);
		BlockPos relativeGoal = new BlockPos(28,9,4);
		BlockPos goal = c.getAbsolutePos(relativeGoal);
		assign(c, leader, relativeGoal); assign(c, follower, relativeGoal);
		leader.getTraversalGoal().tick();
		c.assertTrue(leader.getNavigation().getCurrentPath() != null && leader.getNavigation().getCurrentPath().reachesTarget(),
				"leader must publish a complete reusable route");

		Path partial = null;
		for (float multiplier : new float[]{0.05F, 0.10F, 0.20F, 0.35F, 0.50F}) {
			follower.getNavigation().setRangeMultiplier(multiplier);
			Path candidate = CrossedNaturalPathProbe.findFreshPathTo(follower, goal, 0);
			if (candidate != null && candidate.getEnd() != null && !candidate.isFinished() && !candidate.reachesTarget()
					&& candidate.getEnd().getBlockPos().getSquaredDistance(goal) + 1.0D
							< follower.getBlockPos().getSquaredDistance(goal)) {
				partial = candidate;
				break;
			}
		}
		c.assertTrue(partial != null, "fixture must produce a safe progress-making vanilla partial route");
		BlockPos expectedEnd = partial.getEnd().getBlockPos();
		follower.getTraversalGoal().tick();
		Path installed = follower.getNavigation().getCurrentPath();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0,
				"usable fresh partial route must outrank shared guidance");
		c.assertTrue(installed != null && !installed.reachesTarget() && installed.getEnd().getBlockPos().equals(expectedEnd),
				"production traversal must install its own useful partial endpoint");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_diagonal_geometry")
	public void changedDiagonalCornerRejectsSharedRoute(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,2));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,3));
		group(leader, follower);
		BlockPos relativeGoal = new BlockPos(6,2,6);
		assign(c, leader, relativeGoal); assign(c, follower, relativeGoal);
		leader.getTraversalGoal().tick();
		Path route = leader.getNavigation().getCurrentPath();
		c.assertTrue(route != null && route.reachesTarget(), "leader must publish a complete diagonal-capable route");
		Set<BlockPos> routeNodes = new HashSet<>();
		for (int i = 0; i < route.getLength(); i++) { routeNodes.add(route.getNode(i).getBlockPos()); }
		BlockPos corner = null;
		for (int i = 1; i < route.getLength() && corner == null; i++) {
			BlockPos a = route.getNode(i - 1).getBlockPos();
			BlockPos b = route.getNode(i).getBlockPos();
			if (a.getX() == b.getX() || a.getZ() == b.getZ() || a.getSquaredDistance(follower.getBlockPos()) <= 2.0D) { continue; }
			for (BlockPos candidate : new BlockPos[]{
					new BlockPos(b.getX(), a.getY(), a.getZ()),
					new BlockPos(a.getX(), a.getY(), b.getZ())}) {
				if (!routeNodes.contains(candidate) && c.getWorld().getBlockState(candidate).isAir()) {
					corner = candidate;
					break;
				}
			}
		}
		c.assertTrue(corner != null, "fixture must expose an off-node diagonal collision corner");
		c.getWorld().setBlockState(corner, Blocks.STONE.getDefaultState());
		follower.getNavigation().setRangeMultiplier(0.0F);
		follower.getTraversalGoal().tick();
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0,
				"changed off-node diagonal geometry must invalidate the shared snapshot");
		c.assertTrue(follower.getNavigation().isIdle(), "invalid stale shared route cannot install movement");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_search", tickLimit = 100)
	public void hunterInspectsRealAlternativeWithoutMutation(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		Map<BlockPos, BlockState> terrain = snapshot(c);
		BlockPos start = hunter.getBlockPos();
		hunter.setAiDisabled(false);
		boolean[] selected = {false};
		c.runAtEveryTick(() -> {
			TraversalObjective objective = hunter.getTraversalGoal().getObjective();
			if (objective != null && objective.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
				selected[0] = true;
				c.assertTrue(!objective.destructiveEntryAllowed() && objective.target() == null, "inspection cannot grant GPS or destruction");
			}
		});
		c.runAtTick(70L, () -> {
			c.assertTrue(selected[0] && hunter.getTraversalGoal().getSearchCandidateProbeCount() > 0, "real selector must execute structure search: " + hunter.getTraversalGoal().getDebugSummary() + " pos=" + hunter.getPos() + " probes=" + hunter.getTraversalGoal().getSearchCandidateProbeCount());
			c.assertTrue(!hunter.getBlockPos().equals(start), "hunter must actually move toward an alternative");
			c.assertTrue(hunter.getTraversalGoal().getCompletedInspectionCount() > 0, "hunter must reach a body-clear inspection stand");
			terrain.forEach((pos, state) -> c.assertEquals(c.getBlockState(pos), state, "weak search cannot mutate " + pos));
			c.assertTrue(hunter.getTraversalGoal().getSearchCandidateProbeCount() <= 3, "Hunter candidate probes remain bounded");
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_sectors", tickLimit = 80)
	public void namedCrewUsesDistinctSectorsAndReleasesRemovedMember(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(5,2,3)); assign(c, follower, new BlockPos(5,2,3));
		leader.getNavigation().setRangeMultiplier(0.0F);
		follower.getNavigation().setRangeMultiplier(0.0F);
		c.runAtEveryTick(() -> {
			if (leader.isAlive() && leader.getTraversalGoal().isEscalationConfirmed()) { leader.getNavigation().setRangeMultiplier(1.0F); }
			if (follower.isAlive() && follower.getTraversalGoal().isEscalationConfirmed()) { follower.getNavigation().setRangeMultiplier(1.0F); }
			if (leader.isAlive()) { leader.getTraversalGoal().tick(); }
			if (follower.isAlive()) { follower.getTraversalGoal().tick(); }
		});
		c.runAtTick(24L, () -> {
			TraversalObjective a = leader.getTraversalGoal().getObjective();
			TraversalObjective b = follower.getTraversalGoal().getObjective();
			c.assertTrue(a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH && b.kind() == a.kind(), "both use production search destinations");
			c.assertTrue(!a.position().equals(b.position()), "members must receive distinct sectors");
			c.assertTrue(leader.getNavigation().getCurrentPath() != null && follower.getNavigation().getCurrentPath() != null
					&& leader.getNavigation().getCurrentPath().reachesTarget() && follower.getNavigation().getCurrentPath().reachesTarget(), "both assigned stands must be reachable: " + leader.getTraversalGoal().getDebugSummary() + " / " + follower.getTraversalGoal().getDebugSummary());
			leader.discard();
		});
		c.runAtTick(26L, () -> {
			c.assertTrue(follower.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"leader removal cancels its sector immediately");
			follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_opening", tickLimit = 80)
	public void rawOpeningRetiresSearchAndEvidenceLossStopsIt(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		hunter.getNavigation().setRangeMultiplier(0.0F);
		Path[] warningRoute = {null};
		int[] searchesAtOpening = {0};
		c.runAtEveryTick(() -> {
			if (hunter.getTraversalGoal().isEscalationConfirmed()) { hunter.getNavigation().setRangeMultiplier(1.0F); }
			hunter.getTraversalGoal().tick();
		});
		c.runAtTick(14L, () -> {
			c.assertEquals(hunter.getTraversalGoal().getObjective().kind(), TraversalObjective.Kind.STRUCTURE_SEARCH, "must enter search before opening");
			c.setBlockState(new BlockPos(4,2,3), Blocks.AIR); c.setBlockState(new BlockPos(4,3,3), Blocks.AIR);
			searchesAtOpening[0] = ((com.branrod.crossednomad.gametest.NavigationProbeCounter) hunter.getNavigation())
					.crossedNomad$getPathSearchCount();
		});
		c.runAtTick(26L, () -> {
			c.assertEquals(hunter.getTraversalGoal().getObjective().kind(), TraversalObjective.Kind.INVESTIGATION, "fresh raw route must retire selected search");
			c.assertTrue(((com.branrod.crossednomad.gametest.NavigationProbeCounter) hunter.getNavigation())
					.crossedNomad$getPathSearchCount() > searchesAtOpening[0],
					"non-arrival search must still probe the newly opened raw objective");
			c.assertTrue(hunter.getNavigation().getCurrentPath().getEnd().getBlockPos().equals(c.getAbsolutePos(new BlockPos(5,2,3))), "raw natural endpoint installed");
			c.assertTrue(hunter.getTraversalGoal().getConstructionStarts() == 0 && hunter.getTraversalGoal().getBreachStarts() == 0, "no mutation after opening");
			warningRoute[0] = hunter.getNavigation().getCurrentPath();
			hunter.clearVillageWarningInvestigation();
		});
		c.runAtTick(28L, () -> {
			TraversalObjective afterLoss = hunter.getTraversalGoal().getObjective();
			c.assertTrue(afterLoss == null || afterLoss.kind() != TraversalObjective.Kind.INVESTIGATION
					&& afterLoss.kind() != TraversalObjective.Kind.STRUCTURE_SEARCH,
					"lost warning evidence must retire its investigation/search even if another valid provider takes over");
			if (afterLoss == null) {
				c.assertTrue(hunter.getNavigation().isIdle(), "no replacement objective means the old warning route must be stopped");
			} else {
				c.assertTrue(hunter.getNavigation().getCurrentPath() != warningRoute[0],
						"a lower-priority replacement objective cannot retain the old warning-owned route");
			}
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_bounds", tickLimit = 260)
		public void newSamePositionWarningGenerationGetsFreshBoundedSearchAfterPreemption(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(3,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		c.runAtEveryTick(() -> hunter.getTraversalGoal().tick());
			int[] exhausted = {-1};
			long[] previousWarningRevision = {Long.MIN_VALUE};
			long[] previousEvidenceRevision = {Long.MIN_VALUE};
		c.runAtTick(100L, () -> {
			var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(6,2,5));
			target.setAiDisabled(true); hunter.setTarget(target);
		});
		c.runAtTick(102L, () -> { hunter.getTarget().discard(); hunter.setTarget(null); });
		c.runAtTick(215L, () -> {
			exhausted[0] = hunter.getTraversalGoal().getSearchCandidateProbeCount();
				c.assertTrue(exhausted[0] > 0 && exhausted[0] <= 3,
						"the preempted warning generation must remain bounded to at most three candidate probes");
				previousWarningRevision[0] = hunter.getVillageWarningInvestigationRevision();
				previousEvidenceRevision[0] = hunter.getTraversalEvidenceRevision();
				assign(c, hunter, new BlockPos(5,2,3)); restart(hunter);
				c.assertTrue(hunter.getVillageWarningInvestigationRevision() != previousWarningRevision[0],
						"same-position reassignment must create a new warning generation");
				c.assertTrue(hunter.getTraversalEvidenceRevision() != previousEvidenceRevision[0],
						"the new warning generation must invalidate the old guidance search generation");
			});
			c.runAtTick(240L, () -> {
				int probes = hunter.getTraversalGoal().getSearchCandidateProbeCount();
				c.assertTrue(probes > exhausted[0] && probes <= exhausted[0] + 3,
						"a newly acquired same-position warning must receive a fresh but still bounded search generation");
				c.assertEquals(hunter.getTraversalGoal().rawObjective().kind(), TraversalObjective.Kind.INVESTIGATION,
						"the fresh warning generation remains the active raw evidence while bounded search may be selected");
			hunter.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_gps", tickLimit = 60)
	public void unseenAssignedPlayerCannotManufactureSearchCoordinates(TestContext c) {
		arena(c); wall(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		BlockPos evidence = c.getAbsolutePos(new BlockPos(5,2,3));
		hunter.setHuntingPartyInvestigationTarget(evidence, 200L);
		var client = net.minecraft.server.network.ConnectedClientData.createDefault(
				new com.mojang.authlib.GameProfile(UUID.randomUUID(), "phase5-observation"), false);
		var player = new net.minecraft.server.network.ServerPlayerEntity(c.getWorld().getServer(), c.getWorld(), client.gameProfile(), client.syncedOptions());
		var connection = new net.minecraft.network.ClientConnection(net.minecraft.network.NetworkSide.SERVERBOUND);
		var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
		c.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
		player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
		var hidden = net.minecraft.util.math.Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(6,2,5)));
		player.refreshPositionAndAngles(hidden.x, hidden.y, hidden.z, 0, 0);
		try {
			c.assertTrue(hunter.isValidLiveTarget(player) && !hunter.getVisibilityCache().canSee(player), "assigned survival player must actually be hidden, not rejected as creative");
			hunter.assignHuntingPartyPlayerTarget(player);
			c.assertTrue(hunter.getTarget() == null && hunter.getLastKnownTargetPos() == null, "assignment conveys intent, not observed coordinates");
		} catch (Throwable failure) {
			c.getWorld().getServer().getPlayerManager().remove(player);
			channel.finishAndReleaseAll();
			hunter.discard();
			throw failure;
		}
		hunter.setAiDisabled(false);
		c.runAtTick(30L, () -> {
			try {
				c.assertTrue(hunter.getTarget() == null && hunter.getLastKnownTargetPos() == null, "production assigned-player ticks cannot refresh unseen memory");
				c.assertEquals(hunter.getHuntingPartyInvestigationTarget(), evidence, "evidence location remains fixed");
				c.assertTrue(!hunter.hasMarkedHuntingPartyInvestigationReached(), "inspection cannot mark the blocked hunt destination reached");
			} finally {
				hunter.discard();
				c.getWorld().getServer().getPlayerManager().remove(player);
				channel.finishAndReleaseAll();
			}
			c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_route_expiry", tickLimit = 90)
	public void expiredLeaderSnapshotCannotBeRenewedByConsumption(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick();
		follower.getNavigation().setRangeMultiplier(0.0F);
		c.runAtTick(61L, () -> {
			follower.getTraversalGoal().tick();
			c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), 0, "unrefreshed route expires after sixty ticks");
			c.assertTrue(follower.getNavigation().isIdle(), "expired guidance cannot install movement");
			leader.discard(); follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_unloaded")
	public void changedDimensionAndUnloadedEvidenceCancelGuidance(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2,2,3));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2,2,4));
		group(leader, follower);
		assign(c, leader, new BlockPos(6,2,3)); assign(c, follower, new BlockPos(6,2,3));
		leader.getTraversalGoal().tick(); follower.getTraversalGoal().tick();
		BlockPos unloaded = new BlockPos(1000000, 64, 0);
		c.assertTrue(!c.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "unloaded fixture");
		// Leader-support parity is a separate valid provider. Remove the leader's
		// loaded warning evidence so this half isolates the follower's unloaded
		// destination rather than immediately falling back to another objective.
		leader.clearVillageWarningInvestigation();
		follower.setVillageWarningInvestigationTarget(unloaded, 200L); restart(follower);
		c.assertTrue(follower.getTraversalGoal().getObjective() == null && follower.getNavigation().isIdle(), "unloaded evidence cancels owned navigation");
		c.assertTrue(!c.getWorld().isChunkLoaded(new ChunkPos(unloaded).toLong()), "candidate rejection cannot load chunks");
		assign(c, leader, new BlockPos(6,2,3)); restart(leader);
		assign(c, follower, new BlockPos(6,2,3));
		TraversalObjective overworldRaw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(overworldRaw != null && overworldRaw.dimension().equals(c.getWorld().getRegistryKey()),
				"same-dimension control objective must be valid");
		Path sameDimension = follower.getTraversalGoal().guidance().reuse(overworldRaw);
		c.assertTrue(sameDimension != null, "fixture must contain a reusable same-dimension leader snapshot");
		int reusedAfterControl = follower.getTraversalGoal().getReusedRouteCount();
		var nether = c.getWorld().getServer().getWorld(net.minecraft.world.World.NETHER);
		TraversalObjective netherRaw = new TraversalObjective(overworldRaw.kind(), overworldRaw.token(),
				nether.getRegistryKey(), overworldRaw.position(), overworldRaw.target(), overworldRaw.speed(),
				overworldRaw.arrivalDistanceSquared(), overworldRaw.destructiveEntryAllowed());
		c.assertTrue(follower.getTraversalGoal().guidance().reuse(netherRaw) == null,
				"otherwise-identical foreign-dimension objective must be rejected by production guidance reuse");
		c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), reusedAfterControl,
				"foreign-dimension rejection cannot count as reused guidance");
		try {
			setWorldForTesting(follower, nether);
			c.assertTrue(follower.getTraversalGoal().guidance().reuse(netherRaw) == null,
					"same group UUID cannot share an Overworld snapshot after the follower changes dimensions");
			c.assertEquals(follower.getTraversalGoal().getReusedRouteCount(), reusedAfterControl,
					"cross-world rejection cannot count as reused guidance");
		} finally {
			if (follower.getWorld() != c.getWorld()) { setWorldForTesting(follower, c.getWorld()); }
			leader.discard(); follower.discard();
		}
		c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_crew_movement", tickLimit = 100)
	public void namedMembersActuallyCompleteDistinctInspections(TestContext c) {
		arena(c); wall(c);
			AbstractCrossedEntity leader = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3,2,2));
			AbstractCrossedEntity follower = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3,2,5));
		group(leader, follower);
		assign(c, leader, new BlockPos(5,2,3)); assign(c, follower, new BlockPos(5,2,3));
		leader.setAiDisabled(false); follower.setAiDisabled(false);
		boolean[] distinct = {false};
		c.runAtEveryTick(() -> {
			var a = leader.getTraversalGoal().getObjective(); var b = follower.getTraversalGoal().getObjective();
			if (a != null && b != null && a.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH && b.kind() == a.kind()) {
				c.assertTrue(!a.position().equals(b.position()), "active members cannot hold the same sector"); distinct[0] = true;
			}
		});
		c.runAtTick(85L, () -> {
			c.assertTrue(distinct[0] && leader.getTraversalGoal().getCompletedInspectionCount() > 0
					&& follower.getTraversalGoal().getCompletedInspectionCount() > 0, "real selectors must carry both members to assigned stands");
			leader.discard(); follower.discard(); c.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_entrance")
	public void accessibleOpeningWinsBeforeSearchOrTerrain(TestContext c) {
		arena(c); wall(c);
		c.setBlockState(new BlockPos(4,2,5), Blocks.AIR); c.setBlockState(new BlockPos(4,3,5), Blocks.AIR);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2,2,3));
		assign(c, hunter, new BlockPos(5,2,3));
		Map<BlockPos, BlockState> terrain = snapshot(c);
		hunter.getTraversalGoal().tick();
		Path path = hunter.getNavigation().getCurrentPath();
		c.assertTrue(path != null && path.reachesTarget(), "accessible opening must produce a complete natural detour");
		boolean opening = false;
		for (int i = 0; i < path.getLength(); i++) { opening |= path.getNode(i).getBlockPos().equals(c.getAbsolutePos(new BlockPos(4,2,5))); }
		c.assertTrue(opening && hunter.getTraversalGoal().getSearchCandidateProbeCount() == 0, "natural entrance outranks candidate inspection");
		terrain.forEach((pos, state) -> c.assertEquals(c.getBlockState(pos), state, "natural detour edits nothing"));
		hunter.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_stale_rejoin")
	public void staleOperationLeaderCannotOutrankLiveHunt(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(30,9,4));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(4,9,4));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		follower.setHuntingPartyInvestigationTarget(c.getAbsolutePos(new BlockPos(20,9,4)), 300L);
		c.assertTrue(follower.squaredDistanceTo(leader) > 576.0D, "fixture must place stale leader beyond rejoin threshold");
		leader.finishHuntingAssignment();
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.HUNT,
				"former live entity cannot become GROUP_REJOIN after losing the follower's operation identity");
		follower.getTraversalGoal().tick();
		c.assertTrue(follower.getTraversalGoal().getObjective() == null
				|| follower.getTraversalGoal().getObjective().kind() != TraversalObjective.Kind.GROUP_REJOIN,
				"stale leader cannot authorize rejoin navigation or terrain work");
		c.assertTrue(follower.getTraversalGoal().getConstructionStarts() == 0 && follower.getTraversalGoal().getBreachStarts() == 0,
				"stale rejoin cannot start mutation");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_hold")
	public void v2HunterHoldsValidRangedFiringPosition(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity hunter = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(6,9,4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(16,9,4));
		target.setAiDisabled(true);
		hunter.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		hunter.setRangedShotsRemaining(8);
		hunter.setTarget(target);
		c.assertTrue(hunter.shouldUseRangedAttack(target), "fixture must begin inside a clear valid ranged firing window");
		hunter.getTraversalGoal().tick();
		c.assertTrue(hunter.getNavigation().isIdle(), "V2 ranged Hunter must not keep closing toward melee while it can fire");
		c.assertTrue(hunter.getTraversalGoal().getConstructionStarts() == 0 && hunter.getTraversalGoal().getBreachStarts() == 0,
				"ranged hold does not escalate to terrain mutation");
		hunter.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_backoff")
	public void v2NamedRangedRoleBacksOffWhileTraversalKeepsMoveOwnership(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10,9,4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14,9,4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		double before = ranged.squaredDistanceTo(target);
		c.assertTrue(ranged.isDedicatedRangedRole() && ranged.canUseRangedAttack(), "fixture must exercise dedicated Named ranged behavior");
		ranged.getTraversalGoal().tick();
		Path retreat = ranged.getNavigation().getCurrentPath();
		c.assertTrue(retreat != null && retreat.getEnd() != null && retreat.reachesTarget(),
				"V2 traversal must own a bounded real retreat route when dedicated ranged is too close");
		c.assertTrue(retreat.getEnd().getBlockPos().getSquaredDistance(target.getBlockPos()) > before,
				"dedicated ranged retreat endpoint must increase spacing from the target");
		c.assertTrue(GameTestEntityAccess.configuredGoals(ranged).stream().anyMatch(CrossedTraversalGoal.class::isInstance),
				"ranged backoff remains inside the V2 traversal MOVE authority");
		ranged.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_generic_chaotic_rejoin")
	public void chaoticGenericFollowerKeepsLegacyRejoinThresholdAndSpeed(TestContext c) {
		largeFlatArena(c);
		// Keep the fixture in one loaded chunk while putting the follower just beyond
		// LEGACY's CHAOTIC hard-return threshold (400 follow sq * 4 = 1600 sq).
		AbstractCrossedEntity leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(25, 50, 4));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(4, 9, 4));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		follower.setPersistedCohesionValue(30);
		c.assertTrue(follower.getCohesionState().name().equals("CHAOTIC"), "fixture must exercise CHAOTIC generic support");
		c.assertTrue(follower.squaredDistanceTo(leader) > 1600.0D && follower.squaredDistanceTo(leader) < 2304.0D,
				"fixture must sit just beyond LEGACY's CHAOTIC 1600-square hard-return boundary");
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(raw != null && raw.kind() == TraversalObjective.Kind.GROUP_REJOIN,
				"CHAOTIC generic follower must rejoin beyond LEGACY's 1600-square hard-return threshold");
		c.assertEquals(raw.arrivalDistanceSquared(), 1600.0D,
				"CHAOTIC generic hard return must release at LEGACY's 1600-square boundary");
		c.assertEquals(raw.speed(), follower.getEffectiveHuntingPartyInvestigateSpeed(),
				"generic rejoin speed must not inherit Named cohesion multipliers");
		leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_generic_target_preservation")
	public void genericLeaderFocusNeverOverwritesExistingNonPlayerTarget(TestContext c) {
		arena(c);
		AbstractCrossedEntity leader = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(c, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 3));
		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		var leaderTarget = c.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 2));
		var followerTarget = c.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 4));
		leaderTarget.setAiDisabled(true); followerTarget.setAiDisabled(true);
		leader.setTarget(leaderTarget); follower.setTarget(followerTarget);
		TraversalObjective raw = follower.getTraversalGoal().rawObjective();
		c.assertTrue(follower.getTarget() == followerTarget && raw != null && raw.target() == followerTarget,
				"generic hunt support cannot replace an already-valid non-player target with leader focus");
		leaderTarget.discard(); followerTarget.discard(); leader.discard(); follower.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_chaotic_gate")
	public void chaoticNamedRangedRoleDoesNotOwnRetreatMovement(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14, 9, 4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.setPersistedCohesionValue(30);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		double before = ranged.squaredDistanceTo(target);
		ranged.getTraversalGoal().tick();
		Path path = ranged.getNavigation().getCurrentPath();
		c.assertTrue(path == null || path.getEnd() == null
				|| path.getEnd().getBlockPos().getSquaredDistance(target.getBlockPos()) <= before,
				"CHAOTIC dedicated ranged role must not run the organized retreat branch");
		ranged.discard(); target.discard(); c.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "phase5_ranged_failure_release", tickLimit = 180)
	public void failedNamedRangedRepositionsEventuallyReleaseTraversalToPursuit(TestContext c) {
		largeFlatArena(c);
		AbstractCrossedEntity ranged = actor(c, ModEntities.NAMED_CREW_CROSSED, new BlockPos(10, 9, 4));
		var target = c.spawnEntity(EntityType.VILLAGER, new BlockPos(14, 9, 4));
		target.setAiDisabled(true);
		ranged.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		ranged.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		ranged.setRangedShotsRemaining(8);
		ranged.setTarget(target);
		for (int y = 9; y <= 11; y++) { c.setBlockState(new BlockPos(12, y, 4), Blocks.BEDROCK); }
		ranged.getNavigation().setRangeMultiplier(0.0F);
		CrossedTraversalGoal traversal = ranged.getTraversalGoal();
		c.runAtEveryTick(() -> {
			traversal.tick();
			if (traversal.getFreshProbeCount() > 0L) {
				ranged.discard(); target.discard(); c.complete();
			} else if (c.getTick() == 150L) {
				ranged.discard(); target.discard();
				c.throwGameTestException("failed dedicated-ranged retreats kept swallowing pursuit instead of entering bounded cooldown");
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "phase5_v2_selection_rules")
	public void v2PlannerFallbackBackoffOpeningAndProbeRetryRulesStayBounded(TestContext c) {
		BlockPos source = c.getAbsolutePos(new BlockPos(2, 2, 2));
		TerrainAction bridge = new TerrainAction(ActionType.PLACE_BRIDGE, source.east(), source, source.east(), BreakTier.NONE);
		TerrainAction breach = new TerrainAction(ActionType.BREAK, source.east(2), source.east(), source.east(), BreakTier.WEAK);
		TerrainPlan mixed = new TerrainPlan(source, source.east(3), source.east(2), List.of(bridge, breach), 2.0D, 3, 1, 1, true);
		TerrainPlan breachFirst = new TerrainPlan(source, source.east(3), source.east(2), List.of(breach), 1.0D, 2, 0, 1, true);
		c.assertTrue(!CrossedTraversalGoal.shouldUseBreakingAlternative(mixed),
				"breaking-enabled continuation cannot authorize an upstream construction mutation");
		c.assertTrue(CrossedTraversalGoal.shouldUseBreakingAlternative(breachFirst),
				"breaking fallback remains available when BREAK is the first mutation");

		TraversalObjective hunt = new TraversalObjective(TraversalObjective.Kind.HUNT, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, false);
		TraversalObjective rejoin = new TraversalObjective(TraversalObjective.Kind.GROUP_REJOIN, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, false);
		TraversalObjective pursuit = new TraversalObjective(TraversalObjective.Kind.PURSUIT, UUID.randomUUID(),
				c.getWorld().getRegistryKey(), source.east(3), null, 1.0D, 4.0D, true);
		c.assertTrue(CrossedTraversalGoal.allowsOpeningContinuation(hunt)
				&& CrossedTraversalGoal.allowsOpeningContinuation(rejoin)
				&& !CrossedTraversalGoal.allowsOpeningContinuation(pursuit),
				"construction-only HUNT/GROUP_REJOIN may prove continuation through OPEN without authorizing BREAK");
		BlockPos door = source.east(2);
		c.getWorld().setBlockState(door, Blocks.OAK_DOOR.getDefaultState());
		TerrainAction openDoor = new TerrainAction(ActionType.OPEN, door, source.east(), source.east(), BreakTier.NONE);
		TerrainPlan bridgeThenDoor = new TerrainPlan(source, source.east(3), source.east(2),
				List.of(bridge, openDoor), 2.0D, 3, 1, 0, true);
		c.assertTrue(CrossedTraversalGoal.hasSupportedConstructionContinuation(bridgeThenDoor, c.getWorld()),
				"ordinary DoorBlock OPEN remains a valid continuation handled independently by the door goal");
		AbstractCrossedEntity doorOwnerProbe = actor(c, ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 3));
		CrossedOpeningService exactOpening = new CrossedOpeningService(doorOwnerProbe);
		c.assertTrue(!exactOpening.start(hunt, openDoor, () -> true),
				"ordinary DoorBlock OPEN must stay owned by CrossedOpenDoorGoal, not the exact opening service");
		doorOwnerProbe.discard();

		c.getWorld().setBlockState(door, Blocks.OAK_FENCE_GATE.getDefaultState());
		TerrainAction openGate = new TerrainAction(ActionType.OPEN, door, source.east(), source.east(), BreakTier.NONE);
		TerrainPlan bridgeThenGate = new TerrainPlan(source, source.east(3), source.east(2),
				List.of(bridge, openGate), 2.0D, 3, 1, 0, true);
		c.assertTrue(CrossedOpeningService.isOpening(openGate.type())
				&& CrossedTraversalGoal.hasSupportedConstructionContinuation(bridgeThenGate, c.getWorld()),
				"non-Door OPEN is valid bounded exact opening continuation");

		c.getWorld().setBlockState(door, Blocks.OAK_TRAPDOOR.getDefaultState());
		TerrainAction openAndDrop = new TerrainAction(
				ActionType.OPEN_AND_DROP, door, door.up(), door.down(), BreakTier.NONE);
		TerrainPlan trapdoorDrop = new TerrainPlan(source, source.east(3), door.down(),
				List.of(openAndDrop), 1.0D, 1, 0, 0, true);
		c.assertTrue(CrossedOpeningService.isOpening(openAndDrop.type())
				&& CrossedTraversalGoal.hasSupportedConstructionContinuation(trapdoorDrop, c.getWorld()),
				"OPEN_AND_DROP remains a supported bounded exact trapdoor action");

		int cooldown = 10;
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(1, cooldown), 10, "first no-plan uses normal cooldown");
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(2, cooldown), 20, "repeated no-plan backs off exponentially");
		c.assertEquals(CrossedTraversalGoal.failedTerrainPlanBackoffTicks(4, cooldown), 80, "bounded no-plan backoff keeps growing before hard failure");

		TraversalProbeBudget budget = new TraversalProbeBudget(1);
		c.assertTrue(budget.acquire(1, 0L, 1), "fixture consumes tick-zero probe capacity");
		long retryAt = CrossedTraversalGoal.probeRetryAt(0L, 2);
		c.assertTrue(!budget.acquire(2, 0L, 1, false, retryAt), "denied caller enters FIFO wait state");
		c.assertTrue(budget.acquire(2, retryAt, 1, false, CrossedTraversalGoal.probeRetryAt(retryAt, 2)),
				"caller retry stagger must land on the same reservation tick advertised to the repaired budget");
		c.complete();
	}

	private static void restart(AbstractCrossedEntity mob) { mob.getTraversalGoal().stop(); mob.getTraversalGoal().start(); mob.getTraversalGoal().tick(); }
	private static void setWorldForTesting(AbstractCrossedEntity mob, net.minecraft.world.World world) {
		try {
			var method = net.minecraft.entity.Entity.class.getDeclaredMethod("setWorld", net.minecraft.world.World.class);
			method.setAccessible(true);
			method.invoke(mob, world);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
	private static void group(AbstractCrossedEntity leader, AbstractCrossedEntity follower) {
		UUID group = leader.getCrewId() == null ? UUID.randomUUID() : leader.getCrewId();
		leader.makeCrewLeader(group); follower.assignCrewRole(group, leader.getUuid(), CrewRole.NORMAL);
	}
	private static void assign(TestContext c, AbstractCrossedEntity mob, BlockPos pos) {
		mob.setVillageWarningInvestigationTarget(c.getAbsolutePos(pos), 300L);
	}
	private static AbstractCrossedEntity actor(TestContext c, EntityType<? extends AbstractCrossedEntity> type, BlockPos pos) {
		AbstractCrossedEntity mob = c.spawnEntity(type, pos);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.setPersistent(); mob.setAiDisabled(true); mob.setOnGround(true); mob.getTraversalGoal().start();
		return mob;
	}
	private static void wall(TestContext c) {
		for (int z = 1; z <= 6; z++) { for (int y = 2; y <= 6; y++) { c.setBlockState(new BlockPos(4,y,z), Blocks.BEDROCK); } }
	}
	private static void arena(TestContext c) {
		for (BlockPos pos : BlockPos.iterate(0,1,0,7,7,7)) {
			c.setBlockState(pos, pos.getY() == 1 || pos.getY() == 7 || pos.getX() == 0 || pos.getX() == 7 || pos.getZ() == 0 || pos.getZ() == 7 ? Blocks.BEDROCK : Blocks.AIR);
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0,2,0),new BlockPos(7,2,0),new BlockPos(0,2,7),new BlockPos(7,2,7)}) {
			ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos)); c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
	private static void largeFlatArena(TestContext c) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				c.setBlockState(new BlockPos(x, 8, z), Blocks.BEDROCK);
				for (int y = 9; y < 15; y++) { c.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
			}
		}
		for (BlockPos pos : new BlockPos[]{new BlockPos(0,9,0), new BlockPos(31,9,0), new BlockPos(0,9,15), new BlockPos(31,9,15)}) {
			ChunkPos chunk = new ChunkPos(c.getAbsolutePos(pos)); c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
	private static Map<BlockPos, BlockState> snapshot(TestContext c) {
		Map<BlockPos, BlockState> result = new HashMap<>();
		BlockPos.iterate(0,1,0,7,7,7).forEach(pos -> result.put(pos.toImmutable(), c.getBlockState(pos)));
		return result;
	}
}
