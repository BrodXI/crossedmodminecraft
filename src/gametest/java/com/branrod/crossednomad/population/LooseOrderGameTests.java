package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;

/** Whoever has a leader or a camp follows on the road, but not in a heap: seen in play, a dozen swam across a river as one lump. */
public final class LooseOrderGameTests implements FabricGameTest {
	private static final int ROAD = 96;

	private static double median(List<Double> values) { return values.stream().sorted().skip(values.size() / 2).findFirst().orElse(0.0D); }
	private static double packed(List<Double> values) { return values.stream().filter(value -> value < 1.2D).count() / (double) Math.max(1, values.size()); }

	/** A hundred blocks to the east with a river in between. How near they are to each other on land and in the water. */
	private static void march(TestContext context, int people, IntFunction<CrossedArchetype> tiers, boolean crew, GroupObjective errand) {
		Site site = WayfaringGameTests.band(context, ROAD, tiers, people);
		site.crew.crew = crew;
		// On foot and swimming: two in a boat sit closer than this, and BoatGameTests looks at those.
		site.bodies.forEach(body -> body.setCarriedBoat(ItemStack.EMPTY, false));
		WayfaringGameTests.water(site, 40, 55, 14);
		int goal = site.middle.getX() + 100;
		List<Double> land = new ArrayList<>();
		List<Double> river = new ArrayList<>();
		List<Double> company = new ArrayList<>();
		List<Double> away = new ArrayList<>();
		Map<UUID, Integer> wet = new HashMap<>();
		WayfaringGameTests.run(context, site, false, 2700L, "getting there", tick -> {
			if (tick == 40) { site.crew.assign(errand, goal, site.middle.getZ(), 1_000_000L); }
			Crossed lead = site.director.body(site.crew.leaderId());
			for (Crossed body : site.bodies) {
				if (body.isTouchingWater()) { context.assertTrue(wet.merge(body.getUuid(), 1, Integer::sum) < 500, "somebody stays in the river: " + body.getPos().subtract(Vec3d.of(site.middle))); }
				double x = body.getX() - site.middle.getX();
				if (tick % 10 != 0 || x < 14.0D || x > 62.0D) { continue; }
				double nearest = Math.sqrt(site.bodies.stream().filter(other -> other != body).mapToDouble(body::squaredDistanceTo).min().orElse(0.0D));
				(body.isTouchingWater() ? river : land).add(nearest);
				company.add((double) site.bodies.stream().filter(other -> other != body && other.squaredDistanceTo(body) < 9.0D).count());
				if (lead != null && lead != body) { away.add((double) body.distanceTo(lead)); }
			}
			if (site.bodies.stream().filter(body -> body.getX() > goal - 45).count() < people) { return false; }
			String seen = String.format("on land %.1f apart, %.0f%% packed; in the water %.1f apart, %.0f%% packed; %.1f others within 3 blocks; %.1f from the leader; tick %d",
					median(land), 100.0D * packed(land), median(river), 100.0D * packed(river), company.stream().mapToDouble(value -> value).average().orElse(0.0D), median(away), tick);
			CrossedNomad.LOGGER.info("[Test] {} {} of {}: {}", errand, people, site.crew.highestTier(), seen);
			context.assertTrue(median(land) >= 1.9D && packed(land) <= 0.15D, "with room between them on land: " + seen);
			context.assertTrue(median(river) >= 1.6D && packed(river) <= 0.25D, "and in the water: " + seen);
			context.assertTrue(median(away) <= 14.0D, "but with their leader: " + seen);
			return true;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "loose_hunters", tickLimit = 2800, required = true)
	public void aDozenBehindAHunterDoNotWalkOrSwimInAHeap(TestContext context) { march(context, 12, i -> i < 3 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK, false, GroupObjective.ROAM); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "loose_crew", tickLimit = 2800, required = true)
	public void aNamedCrewKeepsItsDistanceOnTheRoad(TestContext context) { march(context, 6, i -> CrossedArchetype.NAMED_CREW, true, GroupObjective.PATROL); }
}
