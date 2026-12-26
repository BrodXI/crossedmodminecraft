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
			atWork.clear();
			for (Crossed body : site.bodies) { if (body.getCampActivity() == CampActivity.BUILD) { atWork.add(body.getUuid()); } }
			before.clear();
			before.addAll(now);
			boolean done = site.camp.has(Part.GROUND) && site.camp.has(Part.HEARTH) && site.camp.has(Part.SHELTER) && site.camp.has(Part.STORES);
			if (!done && tick < 11900 && faults.isEmpty()) { return; }
			boolean chestThere = site.world.getBlockState(chest).isOf(Blocks.CHEST);
			String books = site.director.checkConsistency();
			CrossedNomad.LOGGER.info("[Construction] by hand: done {} after {} ticks, {} steps, {} pieces, stage {}, supplies {}, seen {}, faults {}", done, tick, site.camp.placed.cardinality(), now.size(), site.camp.stage(), site.camp.supplies, seen, faults);
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(faults.isEmpty(), "" + faults);
			context.assertTrue(done, "the camp stands in the end");
			context.assertTrue(chestThere, "somebody's chest is still where it was");
			context.assertTrue(seen.contains(CampActivity.FETCH) && seen.contains(CampActivity.DIG) && seen.contains(CampActivity.BUILD), "they fetch, dig and build: " + seen);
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
