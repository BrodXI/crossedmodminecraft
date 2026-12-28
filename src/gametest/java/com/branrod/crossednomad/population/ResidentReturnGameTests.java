package com.branrod.crossednomad.population;

import java.util.List;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedObjectiveProvider;
import com.branrod.crossednomad.entity.ai.CrossedObjectiveProviders;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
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

	private static boolean winsAt(List<CrossedObjectiveProvider> providers, Crossed guard, TraversalObjective.Kind kind, BlockPos pos) {
		for (CrossedObjectiveProvider provider : providers) {
			TraversalObjective objective = provider.currentObjective(guard);
			if (objective != null) { return objective.kind() == kind && objective.position().equals(pos); }
		}
		return false;
	}
}
