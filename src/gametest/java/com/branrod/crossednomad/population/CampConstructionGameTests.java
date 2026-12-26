package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPlan.Shape;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A camp that is put up bit by bit by those who are going to live in it. */
public final class CampConstructionGameTests implements FabricGameTest {
	private static final Set<Part> SMALL = EnumSet.of(Part.SHELTER, Part.STORES);

	private static Site begin(TestContext context, int size, double work, double supplies) {
		Site site = new Site(context, 0);
		site.inhabit(size, false);
		site.config.camps.constructionDays = 0.05D;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan(11, Shape.OPEN, EnumSet.copyOf(SMALL));
		site.camp.work = work;
		deliver(site, supplies);
		return site;
	}

	private static void deliver(Site site, double supplies) { site.director.engine().economy().receive(site.crew, 60.0D, supplies, Flow.BROUGHT); }

	private static void found(Site site, Direction facing) {
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, facing), Shape.OPEN);
	}

	private static Set<BlockPos> pieces(Site site) {
		Set<BlockPos> there = new HashSet<>();
		for (CampLayout.Piece piece : CampLayout.pieces()) {
			BlockPos pos = site.camp.middle().add(CampLayout.turn(piece.at(), site.camp.facing));
			if (site.world.getBlockState(pos).getBlock() instanceof CampPieceBlock) { there.add(pos); }
		}
		return there;
	}

	private static int expected(PopulationCamp camp) {
		int pieces = 0;
		for (CampPlan.Step step : camp.plan.steps()) { if (camp.placed.get(step.id())) { pieces += step.pieces().size(); } }
		return pieces;
	}

	/** Every block goes up beside somebody at work on it, nobody jumps there, and what a player has put down is left alone. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_hands", tickLimit = 12000, required = true)
	public void theyPutItUpWithTheirOwnHands(TestContext context) {
		Site site = begin(context, 8, 0.0D, 40.0D);
		// Uneven ground to level, and somebody's chest where a wall is going to be.
		for (int x = 5; x <= 7; x++) { site.world.setBlockState(site.middle.add(x, 0, -2), Blocks.DIRT.getDefaultState(), 18); }
		CampPlan.Step wall = CampPlan.of(Part.SHELTER).get(1);
		BlockPos chest = site.middle.add(CampLayout.turn(wall.pieces().get(0).at(), Direction.SOUTH));
		site.world.setBlockState(chest, Blocks.CHEST.getDefaultState(), 18);
		found(site, Direction.SOUTH);
		context.assertEquals(pieces(site).size(), 0, "blocks before anybody has done anything");
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		Set<BlockPos> before = new HashSet<>();
		// Levelling is work too: no patch of ground changes without a shovel near it.
		Map<BlockPos, BlockState> land = new HashMap<>();
		Set<UUID> digging = new HashSet<>();
		int[] mostGround = new int[1];
		// By night most of them leave it alone.
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Map<UUID, Vec3d> last = new HashMap<>();
		// Whoever puts up the last block of a stretch leaves off in the same moment.
		Set<UUID> atWork = new HashSet<>();
		Set<CampActivity> seen = EnumSet.noneOf(CampActivity.class);
		List<String> faults = new ArrayList<>();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick % 3000 == 2999) { site.hold(); }
			for (Crossed body : site.bodies) {
				if (body.isRemoved()) { continue; }
				seen.add(body.getCampActivity());
				Vec3d was = last.put(body.getUuid(), body.getPos());
				if (was != null && was.squaredDistanceTo(body.getPos()) > 2.25D) { faults.add("somebody jumped from " + was + " to " + body.getPos()); }
			}
			Set<BlockPos> now = pieces(site);
			int grown = 0;
			for (BlockPos pos : now) {
				if (before.contains(pos)) { continue; }
				grown++;
				if (site.bodies.stream().noneMatch(body -> !body.isRemoved() && atWork.contains(body.getUuid())
						&& Math.hypot(body.getX() - pos.getX() - 0.5D, body.getZ() - pos.getZ() - 0.5D) < 8.0D)) { faults.add("nobody was at work on " + pos.subtract(site.middle).toShortString()); }
			}
			if (grown > site.config.camps.maxBuilders) { faults.add(grown + " blocks at once"); }
			if (!digging.isEmpty() || !site.camp.has(Part.GROUND)) {
				int changed = 0;
				for (BlockPos pos : BlockPos.iterate(site.middle.add(-10, -1, -10), site.middle.add(10, 1, 10))) {
					BlockState state = site.world.getBlockState(pos);
					BlockState was = land.put(pos.toImmutable(), state);
					if (was == null || was == state || state.getBlock() instanceof CampPieceBlock) { continue; }
					changed++;
					if (site.bodies.stream().noneMatch(body -> !body.isRemoved() && digging.contains(body.getUuid())
							&& Math.hypot(body.getX() - pos.getX() - 0.5D, body.getZ() - pos.getZ() - 0.5D) < 9.0D)) { faults.add("nobody was digging at " + pos.subtract(site.middle).toShortString()); }
				}
				mostGround[0] = Math.max(mostGround[0], changed);
			}
			digging.clear();
			for (Crossed body : site.bodies) { if (body.getCampActivity() == CampActivity.DIG) { digging.add(body.getUuid()); } }
			atWork.clear();
			for (Crossed body : site.bodies) { if (body.getCampActivity() == CampActivity.BUILD) { atWork.add(body.getUuid()); } }
			before.clear();
			before.addAll(now);
			boolean done = site.camp.has(Part.GROUND) && site.camp.has(Part.HEARTH) && site.camp.has(Part.SHELTER) && site.camp.has(Part.STORES);
			if (!done && tick < 11900 && faults.isEmpty()) { return; }
			boolean chestThere = site.world.getBlockState(chest).isOf(Blocks.CHEST);
			String books = site.director.checkConsistency();
			CrossedNomad.LOGGER.info("[Construction] by hand: done {} after {} ticks, {} steps, {} pieces, stage {}, supplies {}, seen {}, ground at once {}, faults {}", done, tick, site.camp.placed.cardinality(), now.size(), site.camp.stage(), site.camp.supplies, seen, mostGround[0], faults);
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(faults.isEmpty(), "" + faults);
			context.assertTrue(mostGround[0] > 0 && mostGround[0] <= 4 * site.config.camps.maxBuilders, "patches of ground at once: " + mostGround[0]);
			context.assertTrue(done, "the camp stands in the end");
			context.assertTrue(chestThere, "somebody's chest is still where it was");
			context.assertTrue(seen.contains(CampActivity.FETCH) && seen.contains(CampActivity.DIG) && seen.contains(CampActivity.BUILD), "they fetch, dig and build: " + seen);
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	/** Found on natural land: the leader ran after some animal, the others followed, and the camp stayed a patch of dirt. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_strays", tickLimit = 3200, required = true)
	public void neitherSheepNorAStrayLeaderStopTheWork(TestContext context) {
		Site site = new Site(context, 48);
		site.inhabit(8, false);
		site.config.camps.constructionDays = 0.05D;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan(11, Shape.OPEN, EnumSet.copyOf(SMALL));
		deliver(site, 40.0D);
		found(site, Direction.SOUTH);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		List<net.minecraft.entity.passive.SheepEntity> flock = new ArrayList<>();
		for (int[] at : new int[][] {{14, 14}, {-14, 12}, {13, -14}, {-15, -13}}) {
			var sheep = net.minecraft.entity.EntityType.SHEEP.create(site.world);
			sheep.refreshPositionAndAngles(site.middle.add(at[0], 0, at[1]), 0.0F, 0.0F);
			sheep.setAiDisabled(true);
			sheep.setInvulnerable(true);
			site.world.spawnEntity(sheep);
			flock.add(sheep);
		}
		Crossed leader = site.bodies.stream().filter(body -> body.getUuid().equals(site.crew.leaderId())).findFirst().orElseThrow();
		leader.refreshPositionAndAngles(site.middle.add(60, 0, 0), 0.0F, 0.0F);
		int begun = site.camp.placed.cardinality();
		int[] hunting = new int[1];
		int[] deserted = new int[1];
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 60) { return; }
			if (site.bodies.stream().anyMatch(body -> flock.contains(body.getTarget()))) { hunting[0]++; }
			if (!site.director.engine().athome(site.crew, site.camp)) { deserted[0]++; }
			boolean back = !leader.isRemoved() && site.camp.distanceSquared(leader.getX(), leader.getZ()) < 28.0D * 28.0D;
			int done = site.camp.placed.cardinality() - begun;
			if ((!back || done < 12) && tick < 3100) { return; }
			CrossedNomad.LOGGER.info("[Construction] strays: leader back {} after {} ticks, {} steps, hunting {} ticks, deserted {}", back, tick, done, hunting[0], deserted[0]);
			flock.forEach(net.minecraft.entity.Entity::discard);
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertEquals(deserted[0], 0, "ticks nobody was held to be at home");
			context.assertEquals(hunting[0], 0, "ticks somebody left the work for a sheep");
			context.assertTrue(done >= 12, "the work goes on: " + done);
			context.assertTrue(back, "the leader comes home");
			context.complete();
		});
	}

	/** Every fight and every killed sheep leaves a sign that hunters look into for minutes. Not next to their own unfinished camp. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_signs", tickLimit = 2400, required = true)
	public void onlyALoudNoiseDrawsBuildersAway(TestContext context) {
		Site site = begin(context, 8, 0.0D, 40.0D);
		found(site, Direction.SOUTH);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		BlockPos fight = site.middle.add(-19, 0, 4);
		BlockPos blast = site.middle.add(19, 0, -4);
		int[] near = new int[2];
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 1200 && tick % 200 == 60) { ActivitySignManager.recordSign(site.world, fight, ActivitySign.Type.COMBAT, 10.0D); }
			if (tick == 1200) { ActivitySignManager.recordSign(site.world, blast, ActivitySign.Type.EXPLOSION, 18.0D); }
			for (Crossed body : site.bodies) {
				if (body.isRemoved()) { continue; }
				if (tick < 1200 && body.getBlockPos().isWithinDistance(fight, 7.0D)) { near[0]++; }
				if (tick > 1200 && body.getBlockPos().isWithinDistance(blast, 7.0D)) { near[1]++; }
			}
			if (tick < 2300 && near[1] == 0) { return; }
			CrossedNomad.LOGGER.info("[Construction] signs: {} ticks at the old fight, {} at the explosion", near[0], near[1]);
			for (ActivitySign sign : ActivitySignManager.getNearbySigns(site.world, site.middle, 48, 16)) { ActivitySignManager.discardSign(site.world, sign); }
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(near[0] == 0, "nobody leaves the work for the traces of an old fight: " + near[0]);
			context.assertTrue(near[1] > 0, "somebody goes and sees about an explosion");
			context.complete();
		});
	}

	/** They left a patch of level ground and come back to walls. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_return", tickLimit = 6000, required = true)
	public void whoeverComesBackToAHalfBuiltCampIsNotWalledIn(TestContext context) {
		Site site = new Site(context, 48);
		site.inhabit(8, false);
		site.config.camps.constructionDays = 0.05D;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan(11, Shape.OPEN, EnumSet.of(Part.SHELTER, Part.STORES, Part.FENCE));
		// All that comes before the fence.
		for (CampPlan.Step step : site.camp.plan.steps()) { if (step.part() != Part.FENCE) { site.camp.work += step.share(); } }
		site.camp.work += 1.0E-6D;
		deliver(site, 60.0D);
		// Not where the walls are going to be.
		for (int i = 0; i < 8; i++) { site.bodies.get(i).refreshPositionAndAngles(site.middle.add(-6 + 2 * i, 0, 14), 0.0F, 0.0F); }
		found(site, Direction.SOUTH);
		boolean ready = site.camp.has(Part.SHELTER) && !site.camp.has(Part.FENCE);
		String stands = site.camp.stage() + " " + site.camp.placed;
		if (!ready) { site.clear(); }
		context.assertTrue(ready, "a shelter and no fence yet: " + stands);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE);
		int begun = site.camp.placed.cardinality();
		PopulationGroup[] party = new PopulationGroup[1];
		long[] home = {-1L};
		int[] worst = new int[1];
		Map<UUID, Integer> shut = new HashMap<>();
		Set<UUID> gotOut = new HashSet<>();
		long[] called = {-1L};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 2999) { site.hold(); }
			if (tick == 100) {
				party[0] = site.director.engine().sendParty(site.crew, site.camp, 4);
				party[0].assign(GroupObjective.SCAVENGE, site.middle.getX() + 50.0D, site.middle.getZ(), 1_000_000L);
			}
			if (tick < 101) { return; }
			List<Crossed> out = site.bodies.stream().filter(body -> party[0].member(body.getUuid()) != null).toList();
			if (home[0] < 0L && party[0].objective() == GroupObjective.SCAVENGE && !out.isEmpty() && out.stream().allMatch(body -> body.getX() - site.middle.getX() > 28.0D)) {
				party[0].assign(GroupObjective.HAUL, site.camp.x, site.camp.z, 1_000_000L);
			}
			if (home[0] < 0L && site.state.group(party[0].id()) == null) { home[0] = tick; }
			if (tick % 20 == 0) {
				for (Crossed body : site.bodies) {
					// Whoever lies in bed or leans on the wall is not on their way anywhere. Their turn comes at the end.
					if (!body.isRemoved() && body.getCampActivity() != CampActivity.NONE) { continue; }
					boolean stuck = !body.isRemoved() && body.isOnGround() && site.camp.distanceSquared(body.getX(), body.getZ()) < 81.0D && !site.director.camps.free(body);
					worst[0] = Math.max(worst[0], stuck ? shut.merge(body.getUuid(), 20, Integer::sum) : 0);
					if (!stuck) { shut.remove(body.getUuid()); }
				}
			}
			int done = site.camp.placed.cardinality() - begun;
			if (called[0] < 0L && tick < 5000 && (home[0] < 0L || tick - home[0] < 1500L || done < 15)) { return; }
			// Now everybody gets up, and each of them has to find the way out through the gate.
			if (called[0] < 0L) { called[0] = tick; }
			for (Crossed body : site.bodies) {
				if (body.isRemoved() || gotOut.contains(body.getUuid())) { continue; }
				site.director.camps.release(body);
				if (tick % 10 == 0 && body.getCampActivity() == CampActivity.NONE && body.isOnGround() && site.director.camps.free(body)) { gotOut.add(body.getUuid()); }
			}
			if (gotOut.size() < 8 && tick - called[0] < 800L) { return; }
			long alive = site.bodies.stream().filter(body -> !body.isRemoved()).count();
			CrossedNomad.LOGGER.info("[Construction] return: back after {} ticks, {} there, {} steps, longest without a way out {} ticks, {} got out after {}", home[0], alive, done, worst[0], gotOut.size(), tick - called[0]);
			String books = site.director.checkConsistency();
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(home[0] > 0L, "the party comes home");
			context.assertEquals((int) alive, 8, "people there in the end");
			context.assertTrue(done >= 15, "and the work goes on: " + done);
			context.assertEquals(gotOut.size(), 8, "people who can walk out of the gate");
			context.assertTrue(worst[0] < 600, "nobody is shut in for good: " + worst[0]);
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	/** Seen on natural land: one of a party stood below a pig for ten thousand ticks, and the others never got home. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_prey", tickLimit = 5000, required = true)
	public void anAnimalOutOfReachDoesNotKeepAPartyOut(TestContext context) {
		Site site = new Site(context, 48);
		site.inhabit(8, false);
		site.config.camps.constructionDays = 0.05D;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan(11, Shape.OPEN, EnumSet.copyOf(SMALL));
		deliver(site, 40.0D);
		found(site, Direction.SOUTH);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE);
		List<net.minecraft.entity.passive.SheepEntity> flock = new ArrayList<>();
		List<BlockPos> pillars = new ArrayList<>();
		for (int[] at : new int[][] {{38, 9}, {40, -9}, {36, 14}}) {
			BlockPos foot = site.middle.add(at[0], 0, at[1]);
			for (int up = 0; up < 5; up++) {
				pillars.add(foot.up(up));
				site.world.setBlockState(foot.up(up), net.minecraft.block.Blocks.BEDROCK.getDefaultState());
			}
			var sheep = net.minecraft.entity.EntityType.SHEEP.create(site.world);
			sheep.refreshPositionAndAngles(foot.up(5), 0.0F, 0.0F);
			sheep.setAiDisabled(true);
			sheep.setInvulnerable(true);
			site.world.spawnEntity(sheep);
			flock.add(sheep);
		}
		PopulationGroup[] party = new PopulationGroup[1];
		long[] home = {-1L};
		int[] longest = new int[1];
		Map<List<UUID>, Integer> after = new HashMap<>();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 2999) { site.hold(); }
			if (tick == 100) {
				party[0] = site.director.engine().sendParty(site.crew, site.camp, 4);
				party[0].assign(GroupObjective.HAUL, site.camp.x, site.camp.z, 1_000_000L);
				int i = 0;
				for (Crossed body : site.bodies) {
					if (party[0].member(body.getUuid()) != null) { body.refreshPositionAndAngles(site.middle.add(42, 0, -3 + 2 * i++), 0.0F, 0.0F); }
				}
			}
			if (tick < 101) { return; }
			// What the first look at an animal does now and then. After that nobody is told anything.
			if (tick == 120) {
				int i = 0;
				for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { body.setTarget(flock.get(i++ % flock.size())); } }
			}
			for (Crossed body : site.bodies) {
				if (!body.isRemoved() && flock.contains(body.getTarget())) { longest[0] = Math.max(longest[0], after.merge(List.of(body.getUuid(), body.getTarget().getUuid()), 1, Integer::sum)); }
			}
			if (home[0] < 0L && site.state.group(party[0].id()) == null) { home[0] = tick; }
			if (tick < 4900 && home[0] < 0L) { return; }
			CrossedNomad.LOGGER.info("[Construction] prey: home after {} ticks, longest after an animal {} ticks", home[0], longest[0]);
			String books = site.director.checkConsistency();
			flock.forEach(net.minecraft.entity.Entity::discard);
			pillars.forEach(pos -> site.world.setBlockState(pos, net.minecraft.block.Blocks.AIR.getDefaultState()));
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(longest[0] > 0, "somebody did go after an animal");
			context.assertTrue(longest[0] < 800, "ticks somebody spent on one animal out of reach: " + longest[0]);
			context.assertTrue(home[0] > 0L, "the party comes home, at most " + longest[0] + " ticks after an animal");
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	/** Seen on natural land: ten thousand ticks up and down a river bed below a steep bank, and the camp right above them. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_cliff", tickLimit = 5000, required = true)
	public void aPartyFindsTheWayHomeRoundACliff(TestContext context) {
		Site site = new Site(context, 64);
		site.inhabit(8, false);
		site.config.camps.constructionDays = 0.05D;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.camp.plan = new CampPlan(11, Shape.OPEN, EnumSet.copyOf(SMALL));
		deliver(site, 40.0D);
		found(site, Direction.SOUTH);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 20, 0)), GameMode.CREATIVE);
		// Land all round it, which the road alone is not. Open only on the side away from the camp.
		List<BlockPos> land = new ArrayList<>();
		for (BlockPos pos : BlockPos.iterate(site.middle.add(-20, -1, -32), site.middle.add(64, -1, 32))) { if (site.world.getBlockState(pos).isAir()) { land.add(pos.toImmutable()); } }
		land.forEach(pos -> site.world.setBlockState(pos, net.minecraft.block.Blocks.GRASS_BLOCK.getDefaultState(), 18));
		List<BlockPos> cliff = new ArrayList<>();
		for (int up = 0; up < 6; up++) {
			for (int z = -20; z <= 20; z++) { cliff.add(site.middle.add(26, up, z)); }
			for (int x = 27; x <= 50; x++) {
				cliff.add(site.middle.add(x, up, -20));
				cliff.add(site.middle.add(x, up, 20));
			}
		}
		cliff.forEach(pos -> site.world.setBlockState(pos, net.minecraft.block.Blocks.BEDROCK.getDefaultState()));
		PopulationGroup[] party = new PopulationGroup[1];
		List<Crossed> out = new ArrayList<>();
		Set<UUID> home = new HashSet<>();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick == 2999) { site.hold(); }
			if (tick == 100) {
				party[0] = site.director.engine().sendParty(site.crew, site.camp, 4);
				party[0].assign(GroupObjective.HAUL, site.camp.x, site.camp.z, 1_000_000L);
				for (Crossed body : site.bodies) {
					if (party[0].member(body.getUuid()) == null) { continue; }
					body.refreshPositionAndAngles(site.middle.add(32, 0, -3 + 2 * out.size()), 0.0F, 0.0F);
					out.add(body);
				}
			}
			if (tick < 101) { return; }
			for (Crossed body : out) { if (!body.isRemoved() && site.camp.distanceSquared(body.getX(), body.getZ()) < 20.0D * 20.0D) { home.add(body.getUuid()); } }
			if (tick < 4900 && home.size() < 4) { return; }
			CrossedNomad.LOGGER.info("[Construction] cliff: {} of 4 home after {} ticks", home.size(), tick - 100);
			String books = site.director.checkConsistency();
			cliff.addAll(land);
			cliff.forEach(pos -> site.world.setBlockState(pos, net.minecraft.block.Blocks.AIR.getDefaultState(), 18));
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertEquals(home.size(), 4, "of the party who walked home");
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	/** No wood, no walls. With wood it goes on where it stopped, after a restart too. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_pause", tickLimit = 8000, required = true)
	public void withoutMaterialItStaysHalfBuiltUntilThereIsSome(TestContext context) {
		double early = CampPlan.of(Part.GROUND).stream().mapToDouble(CampPlan.Step::share).sum() + CampPlan.of(Part.HEARTH).stream().mapToDouble(CampPlan.Step::share).sum();
		// Without even the little that everybody has on them.
		Site site = begin(context, 8, early + 1.0E-6D, -4.0D);
		context.assertEquals(site.crew.supplies, 0.0D, "supplies at the start");
		found(site, Direction.EAST);
		int standing = pieces(site).size();
		context.assertTrue(site.camp.has(Part.HEARTH) && !site.camp.has(Part.SHELTER), "ground and fire, and nothing else");
		context.assertEquals(standing, expected(site.camp), "blocks that were worked for");
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick % 3000 == 2999) { site.hold(); }
			if (tick == 900) {
				int still = pieces(site).size();
				boolean saved = PopulationCamp.fromNbt(site.camp.writeNbt()).placed.equals(site.camp.placed);
				if (still != standing || !saved) {
					watcher.leave();
					site.clear();
				}
				context.assertEquals(still, standing, "blocks without any material");
				context.assertTrue(saved, "what stands is remembered");
				deliver(site, 30.0D);
			}
			if (tick <= 900) { return; }
			int now = pieces(site).size();
			if (now < standing + 12 && tick < 7900) { return; }
			CrossedNomad.LOGGER.info("[Construction] went on after {} ticks: {} -> {} pieces, stage {}", tick - 900, standing, now, site.camp.stage());
			String books = site.director.checkConsistency();
			watcher.leave();
			site.clear();
			context.assertTrue(now >= standing + 12, "they go on once there is wood: " + now);
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	/** What was worked for while nobody was near is not conjured up while somebody looks on, and what is broken is not given back. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_unseen", tickLimit = 1200, required = true)
	public void unseenWorkShowsOnlyWhenNobodyLooks(TestContext context) {
		Site site = begin(context, 6, 0.0D, 0.0D);
		found(site, Direction.SOUTH);
		for (Crossed body : site.bodies) { body.discard(); }
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 8, 21)), GameMode.CREATIVE);
		PopulationDirector.detach(site.director);
		CampLife life = site.director.camps;
		site.camp.work = 0.3D;
		context.assertTrue(life.behind(site.camp), "there is something to show");
		life.raise(site.director, 0L);
		int watched = pieces(site).size();
		watcher.leave();
		context.runAtTick(700, () -> {
			life.raise(site.director, 1_000_000L);
			int unwatched = pieces(site).size();
			boolean honest = unwatched == expected(site.camp) && site.camp.credit() >= -1.0E-9D;
			BlockPos broken = pieces(site).iterator().next();
			site.world.setBlockState(broken, Blocks.AIR.getDefaultState(), 18);
			site.camp.work = site.camp.plan.total();
			found(site, Direction.SOUTH);
			boolean gone = site.world.getBlockState(broken).isAir();
			boolean finished = site.camp.has(Part.SHELTER);
			site.clear();
			context.assertEquals(watched, 0, "blocks before somebody's eyes");
			context.assertTrue(unwatched > 0 && honest, "and exactly what was worked for afterwards: " + unwatched);
			context.assertTrue(gone, "nobody gets a broken block back for nothing");
			context.assertTrue(finished, "the rest is there");
			context.complete();
		});
	}

	/** A camp cut into a slope moves a bounded amount of earth, all of it inside its own terrace. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_hillside", tickLimit = 200, required = true)
	public void aHiddenCampIsCutIntoTheHill(TestContext context) {
		Site site = new Site(context, 0);
		boolean[] done = new boolean[1];
		context.runAtEveryTick(() -> {
			// The land is there at once, but whoever lives on it comes from the disk a little later, and before that nobody looks for a place.
			if (done[0] || context.getTick() < 80 && !site.settledIn()) { return; }
			done[0] = true;
			cutIntoTheHill(context, site);
		});
	}

	private static void cutIntoTheHill(TestContext context, Site site) {
		BlockPos middle = site.middle;
		// A bank six blocks high is more earth than anybody moves.
		for (BlockPos pos : BlockPos.iterate(middle.add(-20, 0, -20), middle.add(20, 5, -1))) { site.world.setBlockState(pos, Blocks.DIRT.getDefaultState(), 18); }
		boolean tooMuch = CampSite.findHillside(site.world, middle.getX(), middle.getZ(), 0) != null;
		for (BlockPos pos : BlockPos.iterate(middle.add(-20, 0, -20), middle.add(20, 5, -1))) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
		if (tooMuch) { site.clear(); }
		context.assertTrue(!tooMuch, "nobody moves a whole hill");
		// Level in front, and a bank to the north with more hill behind it.
		for (BlockPos pos : BlockPos.iterate(middle.add(-20, 0, -20), middle.add(20, 8, 20))) {
			int north = middle.getZ() - pos.getZ();
			int rise = north < 1 ? 0 : north < 10 ? 3 : 6;
			if (pos.getY() - middle.getY() < rise) { site.world.setBlockState(pos, Blocks.DIRT.getDefaultState(), 18); }
		}
		CampSite.Place place = CampSite.findHillside(site.world, middle.getX(), middle.getZ(), 8);
		if (place == null) { site.clear(); }
		context.assertTrue(place != null, "a hillside with a way in is a place to hide");
		Map<BlockPos, BlockState> before = new HashMap<>();
		for (BlockPos pos : BlockPos.iterate(place.middle().add(-14, -2, -14), place.middle().add(14, 12, 14))) { before.put(pos.toImmutable(), site.world.getBlockState(pos)); }
		site.inhabit(1, false);
		PopulationDirector.detach(site.director);
		site.camp.plan = CampPlan.home(5, 8);
		site.camp.work = 1.0D;
		site.director.camps.found(site.camp, site.crew, place, Shape.HILLSIDE);
		int dug = 0;
		int outside = 0;
		for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
			BlockState now = site.world.getBlockState(entry.getKey());
			if (entry.getValue().isAir() || !now.isAir() && !(now.getBlock() instanceof CampPieceBlock)) { continue; }
			dug++;
			if (Math.hypot(entry.getKey().getX() - place.middle().getX(), entry.getKey().getZ() - place.middle().getZ()) > 10.0D) { outside++; }
		}
		boolean stands = site.camp.has(Part.GROUND) && site.camp.has(Part.SHELTER);
		CrossedNomad.LOGGER.info("[Construction] hillside at {} facing {}: {} blocks dug", place.middle().subtract(middle).toShortString(), place.facing(), dug);
		site.clear();
		for (BlockPos pos : BlockPos.iterate(middle.add(-22, 0, -22), middle.add(22, 13, 22))) { if (!site.world.getBlockState(pos).isAir()) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); } }
		context.assertTrue(stands, "it stands");
		context.assertTrue(dug > 0 && dug <= CampSite.MOST_DUG, "a bounded hole: " + dug);
		context.assertEquals(outside, 0, "blocks dug outside of the terrace");
		context.complete();
	}
}
