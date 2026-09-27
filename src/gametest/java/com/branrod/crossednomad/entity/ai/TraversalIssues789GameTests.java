package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.gametest.NavigationProbeCounter;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

/** Focused production regressions for pre-Phase-6 traversal issues 7-9. */
public final class TraversalIssues789GameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_traversal_issues_789", Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_arrival_probe_budget", tickLimit = 40)
	public void arrivalDrivenCandidateUsesOneFreshSearch(TestContext context) {
		largeFlatArena(context);
		AbstractCrossedEntity hunter = actor(context, new BlockPos(10, 9, 8));
		BlockPos rawCenter = hunter.getBlockPos().toImmutable();
		TraversalObjective raw = new TraversalObjective(
				TraversalObjective.Kind.SEARCH,
				null,
				context.getWorld().getRegistryKey(),
				rawCenter,
				null,
				1.0D,
				0.64D,
				false);
		CrossedTraversalGoal traversal = new CrossedTraversalGoal(hunter, List.of(mob -> raw));
		GameTestEntityAccess.replaceTraversalGoal(hunter, traversal);
		traversal.start();
		traversal.tick();
		context.assertEquals(traversal.getFreshProbeCount(), 1L,
				"arrival at the raw center performs the required raw-objective probe");
		context.assertEquals(traversal.getSearchCandidateProbeCount(), 0,
				"arrival selection alone must not consume a candidate probe");

		context.runAtTick(10L, () -> {
			int searches = ((NavigationProbeCounter) hunter.getNavigation()).crossedNomad$getPathSearchCount();
			withProbeCapacity(context, 0, traversal::tick);
			context.assertEquals(traversal.getSearchCandidateProbeCount(), 0, "denial must not consume candidate admission");
			context.assertEquals(((NavigationProbeCounter) hunter.getNavigation()).crossedNomad$getPathSearchCount(),
					searches, "denied work must perform no raw or candidate A*");
		});

		context.runAtTick(14L, () -> {
			long before = traversal.getFreshProbeCount();
			int searches = ((NavigationProbeCounter) hunter.getNavigation()).crossedNomad$getPathSearchCount();
			withProbeCapacity(context, 1, traversal::tick);
			TraversalObjective selected = traversal.getObjective();
			Path path = hunter.getNavigation().getCurrentPath();
			context.assertTrue(selected != null && selected.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH,
					"arrival-driven search must evaluate a selected structure-search candidate");
			context.assertTrue(!selected.position().equals(rawCenter),
					"fixture must distinguish the selected candidate from the disposable raw center");
			context.assertEquals(traversal.getFreshProbeCount(), before + 1L,
					"candidate evaluation must perform exactly its one required fresh search");
			context.assertEquals(((NavigationProbeCounter) hunter.getNavigation()).crossedNomad$getPathSearchCount(),
					searches + 1, "arrival evaluation must invoke only candidate A*, with no disposable raw-center A*");
			context.assertEquals(traversal.getSearchCandidateProbeCount(), 1,
					"the selected candidate must consume exactly one bounded candidate probe");
			context.assertTrue(path != null && path.reachesTarget()
					&& path.getTarget().equals(selected.position()),
					"the one fresh search must install the route to the selected candidate");
			hunter.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_guidance_null_cache", tickLimit = 20)
	public void resolvedNullLeaderObjectiveCachesByTickRevisionAndWorld(TestContext context) {
		largeFlatArena(context);
		AbstractCrossedEntity leader = actor(context, new BlockPos(10, 9, 7));
		AbstractCrossedEntity follower = actor(context, new BlockPos(10, 9, 9));
		UUID crew = UUID.randomUUID();
		leader.makeCrewLeader(crew);
		follower.assignCrewRole(crew, leader.getUuid(), com.branrod.crossednomad.entity.CrewRole.NORMAL);
		int[] resolutions = {0};
		CrossedTraversalGoal leaderTraversal = new CrossedTraversalGoal(leader, List.of(mob -> {
			resolutions[0]++;
			return null;
		}));
		GameTestEntityAccess.replaceTraversalGoal(leader, leaderTraversal);
		TraversalObjective followerRaw = new TraversalObjective(
				TraversalObjective.Kind.SEARCH,
				null,
				context.getWorld().getRegistryKey(),
				context.getAbsolutePos(new BlockPos(16, 9, 8)),
				null,
				1.0D,
				0.64D,
				false);
		CrossedTraversalGuidance followerGuidance = follower.getTraversalGoal().guidance();
		followerGuidance.refresh(followerRaw);
		followerGuidance.selectAlternative(followerRaw);
		followerGuidance.selectAlternative(followerRaw);
		context.assertEquals(resolutions[0], 1,
				"multiple follower guidance reads in one tick must reuse the leader's resolved-null objective");

		context.runAtTick(1L, () -> {
			followerGuidance.refresh(followerRaw);
			context.assertEquals(resolutions[0], 2, "a later tick must resolve the null leader objective again");

			VillagerEntity target = context.spawnEntity(EntityType.VILLAGER, new BlockPos(12, 9, 8));
			long targetRevision = leader.getTraversalTargetRevision();
			leader.setTarget(target);
			context.assertTrue(leader.getTraversalTargetRevision() != targetRevision,
					"fixture must advance the leader target revision");
			followerGuidance.refresh(followerRaw);
			context.assertEquals(resolutions[0], 3, "target revision must invalidate a cached null");

			long evidenceRevision = leader.getTraversalEvidenceRevision();
			leader.setVillageWarningInvestigationTarget(leader.getBlockPos().east(), 100L);
			context.assertTrue(leader.getTraversalEvidenceRevision() != evidenceRevision,
					"fixture must advance the leader evidence revision");
			followerGuidance.refresh(followerRaw);
			context.assertEquals(resolutions[0], 4, "evidence revision must invalidate a cached null");

			ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
			context.assertTrue(nether != null, "fixture requires the server Nether world");
			try {
				setWorldForTesting(leader, nether);
				leaderTraversal.guidanceRawObjective();
				leaderTraversal.guidanceRawObjective();
				context.assertEquals(resolutions[0], 5,
						"world identity invalidates once and the resolved null remains cached in that world tick");
			} finally {
				setWorldForTesting(leader, context.getWorld());
			}
			leaderTraversal.guidanceRawObjective();
			context.assertEquals(resolutions[0], 6, "returning to the original world invalidates the null cache again");
			target.discard();
			leader.discard();
			follower.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_solo_search_lease", tickLimit = 220)
	public void soloCandidateLivesUntilItsSearchDeadline(TestContext context) {
		largeFlatArena(context);
		AbstractCrossedEntity hunter = actor(context, new BlockPos(10, 9, 8));
		TraversalObjective raw = new TraversalObjective(
				TraversalObjective.Kind.SEARCH,
				null,
				context.getWorld().getRegistryKey(),
				hunter.getBlockPos().toImmutable(),
				null,
				0.3D,
				0.64D,
				false);
		CrossedTraversalGuidance guidance = hunter.getTraversalGoal().guidance();
		guidance.refresh(raw);
		context.assertTrue(guidance.selectArrivalAlternative(raw),
				"fixture must select a legitimate solo arrival-search candidate");
		for (int i = 1; i < TraversalSectors.LIMIT
				&& guidance.refresh(raw).position().getSquaredDistance(hunter.getBlockPos()) < 16.0D; i++) {
			context.assertTrue(guidance.selectArrivalAlternative(raw),
					"fixture selects a more distant search-ring candidate before spending any probe");
		}
		context.assertTrue(guidance.reserveCandidateProbe(),
				"fixture must consume the candidate's one bounded probe attempt");
		TraversalObjective selected = guidance.refresh(raw);
		context.assertTrue(selected != null && selected.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH,
				"selected solo candidate must be observable as structure-search guidance");
		context.assertTrue(selected.position().getSquaredDistance(hunter.getBlockPos()) >= 16.0D,
				"fixture must have enough route length for ordinary progress beyond forty ticks");
		Path route = CrossedNaturalPathProbe.findFreshPathTo(hunter, selected.position(), 0);
		context.assertTrue(route != null && route.reachesTarget()
				&& hunter.getNavigation().startMovingAlong(route, raw.speed()),
				"selected solo candidate must have a real active vanilla route");
		BlockPos selectedPosition = selected.position();
		var start = hunter.getPos();
		GameTestEntityAccess.replaceGoals(hunter, 0, new net.minecraft.entity.ai.goal.Goal() {
			@Override public boolean canStart() { return false; }
		});
		hunter.setAiDisabled(false);

		context.runAtTick(41L, () -> {
			context.assertTrue(!hunter.getNavigation().isIdle() && hunter.getPos().squaredDistanceTo(start) > 0.0025D,
					"solo candidate must still have a real progressing route beyond the shared lease clock: travel2="
							+ hunter.getPos().squaredDistanceTo(start) + " idle=" + hunter.getNavigation().isIdle()
							+ " pos=" + hunter.getPos() + " start=" + start + " target=" + selectedPosition
							+ " path=" + hunter.getNavigation().getCurrentPath() + " grounded=" + hunter.isOnGround());
			TraversalObjective afterSharedLease = guidance.refresh(raw);
			context.assertTrue(afterSharedLease != null
					&& afterSharedLease.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH
					&& afterSharedLease.position().equals(selectedPosition),
					"solo search must retain its valid selected candidate beyond the 40-tick shared lease");
			context.assertEquals(guidance.candidateProbes(), 1,
					"shared-lease age must neither exhaust nor re-probe the solo candidate");
		});

		context.runAtTick(201L, () -> {
			TraversalObjective afterDeadline = guidance.refresh(raw);
			context.assertTrue(afterDeadline == raw,
					"the generation deadline must retire solo candidate guidance and restore the raw objective");
			context.assertTrue(guidance.isArrivalSearchExhausted(raw),
					"the unchanged solo generation must remain bounded by its original search deadline");
			context.assertEquals(guidance.candidateProbes(), 1,
					"deadline expiry cannot renew the candidate probe budget");
			hunter.discard();
			context.complete();
		});
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "v2_invalid_start_recovery", tickLimit = 40)
	public void exactPlanningRecoversFromBambooCollisionToAdjacentSafeStand(TestContext context) {
		largeFlatArena(context);
		BlockPos actorLocal = new BlockPos(10, 9, 8);
		BlockPos objectiveLocal = new BlockPos(11, 12, 8);
		context.setBlockState(actorLocal, Blocks.BAMBOO);
		AbstractCrossedEntity hunter = actor(context, actorLocal);

		BlockPos objective = context.getAbsolutePos(objectiveLocal);
		var plan = CrossedTerrainPlanner.findExactMutationPlan(
				hunter,
				objective,
				true,
				false,
				false,
				Set.of(),
				2.25D,
				1);

		context.assertTrue(plan.isPresent(),
				"an invalid raw bamboo cell with a safe adjacent stand must not deadlock exact planning");
		CrossedTerrainPlanner.TerrainAction first = plan.orElseThrow().actions().stream()
				.filter(CrossedTerrainPlanner.TerrainAction::modifiesWorld)
				.findFirst()
				.orElseThrow();
		context.assertTrue(!first.sourcePos().equals(hunter.getBlockPos()),
				"recovery fixture must stage exact work from the adjacent safe stand, not the colliding raw cell");
		hunter.discard();
		context.complete();
	}

	private static AbstractCrossedEntity actor(TestContext context, BlockPos pos) {
		AbstractCrossedEntity mob = context.spawnEntity(ModEntities.HUNTER_CROSSED, pos);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.setPersistent();
		mob.setAiDisabled(true);
		mob.setOnGround(true);
		return mob;
	}

	private static void setWorldForTesting(Entity entity, World world) {
		try {
			var method = Entity.class.getDeclaredMethod("setWorld", World.class);
			method.setAccessible(true);
			method.invoke(entity, world);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}

	/** Isolate admission for one synchronous tick, preserving other fixtures' shared budget. */
	@SuppressWarnings("unchecked")
	private static void withProbeCapacity(TestContext context, int remaining, Runnable action) {
		try {
			var field = CrossedTraversalGoal.class.getDeclaredField("PROBE_BUDGETS");
			field.setAccessible(true);
			var budgets = (java.util.Map<net.minecraft.server.MinecraftServer, TraversalProbeBudget>) field.get(null);
			var server = context.getWorld().getServer();
			TraversalProbeBudget budget = new TraversalProbeBudget(32);
			context.assertTrue(budget.acquire(-1, server.getOverworld().getTime(), 32 - remaining), "fixture fills admission capacity");
			TraversalProbeBudget previous = budgets.put(server, budget);
			try { action.run(); }
			finally {
				if (previous == null) { budgets.remove(server); } else { budgets.put(server, previous); }
			}
		} catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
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
		for (BlockPos pos : new BlockPos[]{
				new BlockPos(0, 9, 0), new BlockPos(31, 9, 0),
				new BlockPos(0, 9, 15), new BlockPos(31, 9, 15)}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(pos));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}
}
