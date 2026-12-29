package com.branrod.crossednomad.population;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedObjectiveProvider;
import com.branrod.crossednomad.entity.ai.CrossedObjectiveProviders;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Tests conflicting orders directly; a separate native escape exercise covers arrival and resumption of duties. */
public final class ResidentReturnGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "resident_return_priority")
	public void returningResidentKeepsHomeRouteButCanReengageAndChangeJobs(TestContext context) {
		Crossed guard = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(1, 2, 1));
		guard.setAiDisabled(true);
		List<CrossedObjectiveProvider> providers = CrossedObjectiveProviders.defaults();
		BlockPos clue = guard.getBlockPos().east(20);
		BlockPos home = guard.getBlockPos().west(15);
		Guest guest = Guest.join(context.getWorld(), guard.getPos().add(3.0D, 0.0D, 0.0D), GameMode.SURVIVAL);
		try {
			guard.setHuntingPartyInvestigationTarget(clue, 600L);
			guard.setRoamDestination(home, 1.0D);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.HUNT, clue),
					"without a resident return order, the existing investigation must win");
			context.assertTrue(guard.getCampRole().orderHome(40), "new return should discard any prior route");
			context.assertTrue(!guard.getCampRole().orderHome(40), "renewal must retain the homeward waypoint");
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.ACTIVITY, home),
					"ambient investigation displaced a resident's actual route home");
			guard.setRoamDestination(null, 1.0D);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.ACTIVITY, guard.getBlockPos()),
					"temporary lack of a safe return waypoint must not activate an unrelated investigation");
			guard.setRoamDestination(home, 1.0D);
			guard.getCampRole().setForaging(true);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.HUNT, clue),
					"a forager borrowed a home order intended for a resting resident");
			guard.getCampRole().setForaging(false);
			guard.setTarget(guest.player());
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.PURSUIT, guest.player().getBlockPos()),
					"a reacquired survival player must outrank the return immediately");
			guard.setTarget(null);
			guard.getCampRole().cancelHomeward();
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.HUNT, clue),
					"an ended return continued to suppress an unrelated operation");
		} finally {
			guest.leave();
			guard.discard();
		}
		context.complete();
	}

	/** The director's completed physical-return handoff is tested separately from the real movement regression.
	 * A genuine admitted route consumes stale search, but a wait-only lease, fresh sighting or separate hunt does not. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "resident_return_completion")
	public void completedHomewardTravelOnlyRetiresSupersededSearch(TestContext context) {
		Crossed guard = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(1, 2, 1));
		guard.setAiDisabled(true);
		List<CrossedObjectiveProvider> providers = CrossedObjectiveProviders.defaults();
		BlockPos home = guard.getBlockPos();
		BlockPos clue = home.east(10);
		try {
			guard.startLastKnownTargetSearch(clue);
			guard.getCampRole().orderHome(40);
			guard.setRoamDestination(null, 1.0D);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.ACTIVITY, home),
					"waiting on current ground must not resume stale investigation");
			guard.getCampRole().completeHomeward();
			context.assertTrue(guard.hasActiveLastKnownTargetSearch(), "a lease without a real route consumed search evidence");

			guard.getCampRole().orderHome(40);
			guard.setRoamDestination(home, 1.0D);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.ACTIVITY, home), "homeward travel did not supersede stale search");
			guard.getCampRole().completeHomeward();
			context.assertTrue(!guard.hasActiveLastKnownTargetSearch() && !guard.getCampRole().alarmed(),
					"completed homeward travel left abandoned search alarming the resident");

			guard.startLastKnownTargetSearch(clue);
			guard.setHuntingPartyInvestigationTarget(clue, 600L);
			guard.getCampRole().orderHome(40);
			context.assertTrue(winsAt(providers, guard, TraversalObjective.Kind.ACTIVITY, home), "fixture did not admit homeward travel");
			guard.getCampRole().completeHomeward();
			context.assertTrue(guard.hasActiveLastKnownTargetSearch() && guard.hasActiveHuntingPartyInvestigation(),
					"arrival erased evidence belonging to a separate active hunt");
			guard.clearHuntingPartyInvestigation();
			guard.clearLastKnownTargetSearch();

			// Use the same persisted genuinely player-bound evidence shape as the existing direct-search priority tests.
			NbtCompound saved = new NbtCompound();
			guard.writeCustomDataToNbt(saved);
			saved.putInt("LastKnownTargetX", clue.getX());
			saved.putInt("LastKnownTargetY", clue.getY());
			saved.putInt("LastKnownTargetZ", clue.getZ());
			saved.putUuid("LastKnownTargetPlayer", UUID.randomUUID());
			saved.putLong("LastKnownTargetPlayerRevision", 1L);
			saved.putLong("LastKnownTargetSeenAt", context.getWorld().getTime());
			saved.putLong("LastKnownTargetSearchUntil", context.getWorld().getTime()+300L);
			guard.readCustomDataFromNbt(saved);
			guard.setRoamDestination(home, 1.0D);
			guard.getCampRole().orderHome(40);
			context.assertTrue(guard.hasRecentDirectPlayerSearchEvidence(120L)
					&& winsAt(providers, guard, TraversalObjective.Kind.SEARCH, clue),
					"fresh player evidence must outrank homeward travel");
			guard.getCampRole().completeHomeward();
			context.assertTrue(guard.hasRecentDirectPlayerSearchEvidence(120L), "arrival erased a fresh player sighting");
		} finally { guard.discard(); }
		context.complete();
	}

	/** A population pulse observes a live player target; neither this close exterior resident nor its peaceful neighbor
	 * is far enough from the camp to trigger the generic distant-straggler policy. The former alone needs a home order. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "resident_return_near", tickLimit = 100)
	public void onlyTheDisengagedPursuerReturnsFromTheNearExterior(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(2, true);
		Crossed guard = site.bodies.stream().filter(body -> body.getUuid().equals(site.crew.leaderId())).findFirst().orElseThrow();
		Crossed neighbor = site.bodies.stream().filter(body -> body != guard).findFirst().orElseThrow();
		double radius = site.camp.reach() + 3.0D;
		Vec3d middle = Vec3d.of(site.middle);
		Vec3d near = middle.add(radius, 0.0D, 0.5D);
		guard.setAiDisabled(true);
		neighbor.setAiDisabled(true);
		guard.refreshPositionAndAngles(near.x, near.y, near.z, 0.0F, 0.0F);
		neighbor.refreshPositionAndAngles(near.x, near.y, near.z + 2.0D, 0.0F, 0.0F);
		Guest guest = Guest.join(site.world, near.add(3.0D, 0.0D, 0.0D), GameMode.SURVIVAL);
		context.runAtTick(5L, () -> {
			try {
				context.assertTrue(!site.camp.inside(guard.getX(), guard.getZ()) && !site.camp.inside(neighbor.getX(), neighbor.getZ()),
						"both fixtures must be outside the yard");
				guard.setTarget(guest.player());
				context.assertTrue(guard.getTarget() == guest.player(), "fixture never acquired its live target");
				site.director.pulse();
				context.assertTrue(!guard.getCampRole().homewardOrdered(), "active pursuit was interrupted by homecoming");
				guard.setTarget(null);
				site.director.pulse();
				context.assertTrue(guard.getCampRole().homewardOrdered(), "near exterior pursuer never received its return order");
				context.assertTrue(!neighbor.getCampRole().homewardOrdered(), "a normal near exterior resident was recalled without pursuit");
				site.crew.assign(GroupObjective.ROAM, near.x + 30.0D, near.z, 100_000L);
				site.director.pulse();
				context.assertTrue(!guard.getCampRole().homewardOrdered(), "changed group duty did not cancel the home order");
			} finally {
				guest.leave();
				site.clear();
			}
			context.complete();
		});
	}

	private static boolean winsAt(List<CrossedObjectiveProvider> providers, Crossed guard, TraversalObjective.Kind kind, BlockPos pos) {
		for (CrossedObjectiveProvider provider : providers) {
			TraversalObjective objective = provider.currentObjective(guard);
			if (objective != null) { return objective.kind() == kind && objective.position().equals(pos); }
		}
		return false;
	}
}
