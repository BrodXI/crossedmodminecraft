package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Scattered and Packs on the road: nobody leads them, they keep together loosely, take breaks, hunt when they have to, and get out of the water. */
public final class WayfaringGameTests implements FabricGameTest {
	private static final int ROAD = 96;

	interface Watch {
		/** True once it has seen what it wanted to see. */
		boolean tick(long tick);
	}

	/** A band without a camp in the middle of open grassland, with a long strip of it to the east. */
	private static Site band(TestContext context, int road, CrossedArchetype tier, int people) { return band(context, road, i -> tier, people); }

	static Site band(TestContext context, int road, java.util.function.IntFunction<CrossedArchetype> tiers, int people) {
		Site site = new Site(context, road);
		site.config.camps.campsEnabled = false;
		site.director = new PopulationDirector(site.world, site.state, () -> site.config, 1L, true);
		site.crew = new PopulationGroup(PopulationSeeder.uuid(site.random), site.middle.getX(), site.middle.getZ(), 0L);
		for (int i = 0; i < people; i++) { PopulationSeeder.add(site.crew, tiers.apply(i), site.random); }
		site.crew.leader();
		site.state.add(site.crew);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) { site.state.regions.put(PopulationState.regionKey((int) Math.floor(site.crew.x / 512) + x, (int) Math.floor(site.crew.z / 512) + z), new PopulationState.Region()); }
		}
		site.crew.nextIntelAt = Long.MAX_VALUE;
		site.crew.assign(GroupObjective.REST, site.crew.x, site.crew.z, 1_000_000L);
		PopulationDirector.attach(site.director);
		int i = 0;
		for (PopulationMember member : List.copyOf(site.crew.members())) {
			site.bodies.add(site.director.embody(site.crew, member, site.middle.add(-4 + i % 3 * 3, 0, -3 + i / 3 * 3)));
			i++;
		}
		return site;
	}

	static void run(TestContext context, Site site, boolean animals, long limit, String what, Watch watch) {
		boolean[] over = {false};
		context.runAtEveryTick(() -> {
			if (over[0] || context.getTick() < 2) { return; }
			if (context.getTick() % 3000 == 2999) { site.hold(); }
			if (!animals && context.getTick() % 10 == 2) {
				site.world.getEntitiesByClass(MobEntity.class, new Box(site.middle).expand(64.0D + site.road, 24.0D, 64.0D), one -> !(one instanceof Crossed)).forEach(net.minecraft.entity.Entity::discard);
			}
			try {
				if (watch.tick(context.getTick() - 2)) {
					over[0] = true;
					site.clear();
					context.complete();
				} else {
					context.assertTrue(context.getTick() < limit, "takes too long: " + what + ", " + site.crew.objective() + " " + site.bodies.stream().map(body -> body.getCampActivity() + " at " + body.getPos().subtract(Vec3d.of(site.middle))).toList());
				}
			} catch (RuntimeException failure) {
				over[0] = true;
				site.clear();
				throw failure;
			}
		});
	}

	private static double median(List<Double> values) { return values.stream().sorted().skip(values.size() / 2).findFirst().orElse(0.0D); }

	/** Off to the east end of the strip, and what it looks like on the way. */
	private static void journey(TestContext context, CrossedArchetype tier, int people, double nearest, double farthest) {
		Site site = band(context, ROAD, tier, people);
		int goal = site.middle.getX() + 100;
		Map<UUID, Long> began = new HashMap<>();
		Map<UUID, Vec3d> from = new HashMap<>();
		List<Double> near = new ArrayList<>();
		List<Double> spread = new ArrayList<>();
		run(context, site, false, 2900L, "getting there", tick -> {
			if (tick == 200) {
				site.crew.assign(GroupObjective.ROAM, goal, site.middle.getZ(), 1_000_000L);
				for (Crossed body : site.bodies) { from.put(body.getUuid(), body.getPos()); }
			}
			if (tick < 200) { return false; }
			for (Crossed body : site.bodies) {
				var doing = body.getTraversalGoal().getObjective();
				context.assertTrue(doing == null || doing.kind() != TraversalObjective.Kind.GROUP_REJOIN, "nobody falls in behind a leader");
				if (!began.containsKey(body.getUuid()) && body.getX() - from.get(body.getUuid()).x > 3.0D) { began.put(body.getUuid(), tick); }
			}
			double middle = median(site.bodies.stream().map(Crossed::getX).toList());
			if (tick % 20 == 0 && middle > site.middle.getX() + 25 && middle < goal - 25) {
				double midZ = median(site.bodies.stream().map(Crossed::getZ).toList());
				for (Crossed body : site.bodies) {
					near.add(Math.sqrt(site.bodies.stream().filter(other -> other != body).mapToDouble(body::squaredDistanceTo).min().orElse(0.0D)));
					spread.add(Math.hypot(body.getX() - middle, body.getZ() - midZ));
				}
			}
			if (middle < goal - 20) { return false; }
			long first = began.values().stream().min(Long::compare).orElse(0L);
			long last = began.values().stream().max(Long::compare).orElse(0L);
			context.assertTrue(began.size() == people && last - first >= 40L, "they set off one after another: " + began.values());
			context.assertTrue(median(near) >= nearest, "with room between them: " + median(near));
			context.assertTrue(median(spread) <= farthest, "but together: " + median(spread));
			return true;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_pack", tickLimit = 3000, required = true)
	public void aPackOnTheRoadKeepsTogetherWithoutWalkingInStep(TestContext context) { journey(context, CrossedArchetype.PACK, 6, 1.8D, 9.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_scattered", tickLimit = 3000, required = true)
	public void theScatteredAreSpreadWiderAndStillArrive(TestContext context) { journey(context, CrossedArchetype.SCATTERED, 6, 2.6D, 18.0D); }

	/** One on the trunk, one on the grass, and each of them for a time of their own. Then they are gone. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_break", tickLimit = 4500, required = true)
	public void onABreakTheySitDownAndThenGoOn(TestContext context) {
		Site site = band(context, ROAD, CrossedArchetype.PACK, 6);
		List<BlockPos> trunk = List.of(site.middle.add(1, 0, 2), site.middle.add(2, 0, 2), site.middle.add(3, 0, 2), site.middle.add(4, 0, 2));
		for (BlockPos log : trunk) { site.world.setBlockState(log, Blocks.OAK_LOG.getDefaultState()); }
		Set<String> seen = new HashSet<>();
		Set<Object> pastimes = new HashSet<>();
		long[] left = {0L};
		run(context, site, false, 4400L, "seen so far " + seen, tick -> {
			for (Crossed body : site.bodies) {
				if (body.getCampActivity() != com.branrod.crossednomad.camp.CampActivity.NONE) { pastimes.add(body.getCampActivity()); }
				if (body.getCampPosture() == CampPosture.SEAT) {
					context.assertTrue(trunk.contains(body.getBlockPos().down()) && body.getY() - site.middle.getY() > 0.9D, "sits on the trunk: " + body.getPos().subtract(Vec3d.of(site.middle)));
					seen.add("trunk");
				} else if (body.getCampPosture() == CampPosture.GROUND || body.getCampPosture() == CampPosture.SQUAT) { seen.add("ground"); }
			}
			if (left[0] == 0L) {
				if (tick < 600 || seen.size() < 2 || pastimes.size() < 3) { return false; }
				left[0] = tick;
				site.crew.assign(GroupObjective.ROAM, site.middle.getX() + 100, site.middle.getZ(), 1_000_000L);
				return false;
			}
			return site.bodies.stream().allMatch(body -> body.getX() > site.middle.getX() + 20 && !body.getCampRole().resident());
		});
	}

	/** Without food they go and get some. As soon as there is enough for all, nobody is after an animal any more. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_hunt", tickLimit = 3000, required = true)
	public void aHungryBandHuntsUntilItHasEnough(TestContext context) {
		Site site = band(context, 0, CrossedArchetype.PACK, 4);
		site.crew.food = 0.0D;
		List<CowEntity> herd = new ArrayList<>();
		long[] fed = {0L};
		run(context, site, true, 2900L, "hunting", tick -> {
			if (tick == 20) {
				for (int i = 0; i < 6; i++) {
					CowEntity cow = EntityType.COW.create(site.world);
					cow.refreshPositionAndAngles(site.middle.getX() + 17.5D, site.middle.getY(), site.middle.getZ() - 6.0D + 2 * i, 0.0F, 0.0F);
					site.world.spawnEntity(cow);
					herd.add(cow);
				}
			}
			if (tick < 21) { return false; }
			long after = site.bodies.stream().filter(body -> body.getTarget() instanceof PassiveEntity).count();
			if (fed[0] == 0L) {
				if (site.crew.food <= 0.05D || after == 0) { return false; }
				// Enough for all of them now.
				site.crew.food = 12.0D;
				fed[0] = tick;
				return false;
			}
			if (tick - fed[0] < 60) { return false; }
			context.assertTrue(after == 0, "nobody hunts for more than they can use");
			context.assertTrue(herd.stream().anyMatch(CowEntity::isAlive), "some of the herd is left");
			herd.forEach(net.minecraft.entity.Entity::discard);
			return true;
		});
	}

	static void water(Site site, int fromX, int toX, int half) {
		for (BlockPos pos : BlockPos.iterate(site.middle.add(fromX - 1, -5, -half - 1), site.middle.add(toX + 1, -1, half + 1))) {
			int x = pos.getX() - site.middle.getX();
			int z = pos.getZ() - site.middle.getZ();
			boolean inside = x >= fromX && x <= toX && Math.abs(z) <= half && pos.getY() > site.middle.getY() - 5;
			site.world.setBlockState(pos, inside ? Blocks.WATER.getDefaultState() : Blocks.DIRT.getDefaultState(), 18);
		}
	}

	/** The break is on dry land, wherever it catches them. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_pond", tickLimit = 1300, required = true)
	public void nobodyTakesABreakInTheWater(TestContext context) {
		Site site = band(context, 0, CrossedArchetype.SCATTERED, 4);
		water(site, -9, 9, 9);
		int[] dry = {0};
		run(context, site, false, 1200L, "getting out of the water", tick -> {
			dry[0] = site.bodies.stream().noneMatch(Crossed::isTouchingWater) ? dry[0] + 1 : 0;
			return dry[0] >= 200;
		});
		site.bodies.forEach(body -> body.refreshPositionAndAngles(body.getX(), site.middle.getY() - 1.0D, body.getZ(), 0.0F, 0.0F));
	}

	/** Fourteen blocks of river are a matter of seconds, not of minutes. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_river", tickLimit = 2900, required = true)
	public void aRiverOnTheWayIsCrossedAndNotLivedIn(TestContext context) {
		Site site = band(context, ROAD, CrossedArchetype.PACK, 5);
		water(site, 30, 43, 14);
		Map<UUID, Integer> wet = new HashMap<>();
		run(context, site, false, 2800L, "crossing the river, wet for " + wet, tick -> {
			if (tick == 40) { site.crew.assign(GroupObjective.ROAM, site.middle.getX() + 90, site.middle.getZ(), 1_000_000L); }
			for (Crossed body : site.bodies) {
				if (body.isTouchingWater()) { context.assertTrue(wet.merge(body.getUuid(), 1, Integer::sum) < 500, "somebody stays in the river: " + body.getPos().subtract(Vec3d.of(site.middle))); }
			}
			return site.bodies.stream().allMatch(body -> body.getX() > site.middle.getX() + 46);
		});
	}

	/** Seen in play: a dozen that hung about on a terraced hillside, and later in the inlet at its foot. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_dozen", tickLimit = 3700, required = true)
	public void aDozenGetOverAHillsideAndThroughTheInletBehindIt(TestContext context) {
		int people = 12;
		Site site = band(context, ROAD, CrossedArchetype.PACK, people);
		for (int dx = 20; dx <= 50; dx++) {
			int height = Math.min((dx - 17) / 3, (53 - dx) / 3);
			for (int dz = -14; dz <= 14; dz++) {
				for (int y = 0; y < height; y++) { site.world.setBlockState(site.middle.add(dx, y, dz), Blocks.GRASS_BLOCK.getDefaultState(), 18); }
			}
		}
		water(site, 56, 67, 14);
		Map<UUID, Integer> wet = new HashMap<>();
		List<Double> near = new ArrayList<>();
		run(context, site, false, 3600L, "getting over the hill and the inlet", tick -> {
			if (tick == 40) { site.crew.assign(GroupObjective.ROAM, site.middle.getX() + 100, site.middle.getZ(), 1_000_000L); }
			for (Crossed body : site.bodies) {
				if (body.isTouchingWater()) { context.assertTrue(wet.merge(body.getUuid(), 1, Integer::sum) < 600, "somebody stays in the inlet: " + body.getPos().subtract(Vec3d.of(site.middle))); }
				if (tick % 20 == 0 && body.getX() > site.middle.getX() + 15 && body.getX() < site.middle.getX() + 70) {
					near.add(Math.sqrt(site.bodies.stream().filter(other -> other != body).mapToDouble(body::squaredDistanceTo).min().orElse(0.0D)));
				}
			}
			if (site.bodies.stream().filter(body -> body.getX() > site.middle.getX() + 70).count() < people - 1) { return false; }
			context.assertTrue(median(near) >= 1.5D, "with room between them: " + median(near));
			return true;
		});
	}

	/** Whoever watches them from afar can tell that they have come for something. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "wayfaring_search", tickLimit = 2500, required = true)
	public void whereTheyWereGoingTheySpreadOutAndSearch(TestContext context) {
		Site site = band(context, ROAD, CrossedArchetype.PACK, 6);
		Set<UUID> searched = new HashSet<>();
		double[] widest = {0.0D};
		run(context, site, false, 2400L, "searching the place, " + searched, tick -> {
			if (tick == 20) { site.crew.assign(GroupObjective.ROAM, site.crew.x + 45.0D, site.crew.z, 1_000_000L); }
			// How long they stay is drawn by lot. Here they have time.
			site.crew.objectiveUntil = 1_000_000L;
			if (Vec3d.ofCenter(site.middle).x + 20.0D > Wayfaring.middle(site.bodies).x) { return false; }
			for (Crossed body : site.bodies) {
				if (body.getCampPosture() != CampPosture.STAND && body.getCampActivity() == com.branrod.crossednomad.camp.CampActivity.SORT) { searched.add(body.getUuid()); }
				for (Crossed other : site.bodies) { widest[0] = Math.max(widest[0], body.distanceTo(other)); }
			}
			return searched.size() >= 3 && widest[0] > 14.0D;
		});
	}
}
