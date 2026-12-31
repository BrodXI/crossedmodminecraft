package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.settlement.Settlement;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.structure.Structures;
import com.branrod.crossednomad.structure.design.Encampment;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** The lower tier out of real blocks and with real people in it: a band without anybody who plans, stopping for a few days. */
public final class EncampmentGameTests implements FabricGameTest {
	private static final long DAY = PopulationEngine.DAY;

	/** A band of this kind and its place, with nothing there yet. */
	private static Site stop(TestContext context, int road, CrossedArchetype tier, int people, String design, int seed, Direction facing) {
		Site site = new Site(context, road);
		site.gate = facing;
		site.config.camps.expansionChancePerDay = 0.0D;
		site.director = new PopulationDirector(site.world, site.state, () -> site.config, 1L, true);
		site.crew = new PopulationGroup(PopulationSeeder.uuid(site.random), site.middle.getX(), site.middle.getZ(), 0L);
		for (int i = 0; i < people; i++) { PopulationSeeder.add(site.crew, tier, site.random); }
		site.crew.leader();
		site.state.add(site.crew);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) { site.state.regions.put(PopulationState.regionKey((int) Math.floor(site.crew.x / 512) + x, (int) Math.floor(site.crew.z / 512) + z), new PopulationState.Region()); }
		}
		site.crew.nextIntelAt = Long.MAX_VALUE;
		site.crew.assign(GroupObjective.REST, site.crew.x, site.crew.z, 1_000_000L);
		site.camp = new PopulationCamp(site.crew.id(), false, site.middle.getX(), site.middle.getZ());
		site.camp.nextPartyAt = Long.MAX_VALUE;
		site.camp.moodUntil = Long.MAX_VALUE;
		site.camp.until = 100L * DAY;
		site.camp.plan = CampPlan.whole(design, seed);
		site.state.camps.add(site.camp);
		PopulationDirector.attach(site.director);
		int i = 0;
		for (PopulationMember member : List.copyOf(site.crew.members())) {
			// Nobody stands where something is going to be.
			site.bodies.add(site.director.embody(site.crew, member, site.middle.add(CampLayout.turn(new BlockPos(-6 + i % 12, 0, 16 + i / 12), facing))));
			i++;
		}
		return site;
	}

	private static void found(Site site) { site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, site.gate), CampPlan.Shape.OPEN); }

	/** A complete one with its people around the fire. */
	private static Site stand(TestContext context, int road, CrossedArchetype tier, int people, String design, int seed, Direction facing) {
		Site site = stop(context, road, tier, people, design, seed, facing);
		site.camp.work = site.camp.plan.total();
		found(site);
		List<CampPlan.Column> free = free(site.camp.blueprint());
		for (int i = 0; i < people; i++) { site.bodies.get(i).refreshPositionAndAngles(at(site, new BlockPos(free.get(2 * i).x(), 0, free.get(2 * i).z())), 0.0F, 0.0F); }
		return site;
	}

	/** Level ground with nothing on it, nearest to the fire first. */
	private static List<CampPlan.Column> free(Blueprint print) {
		return print.yard().stream().filter(at -> print.expected(new BlockPos(at.x(), 0, at.z())) == null && print.expected(new BlockPos(at.x(), 1, at.z())) == null)
				.filter(at -> Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ()) >= 2.0D)
				.sorted(java.util.Comparator.comparingDouble(at -> Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ()))).toList();
	}

	private static BlockPos at(Site site, BlockPos plan) { return site.middle.add(CampLayout.turn(plan, site.camp.facing == null ? site.gate : site.camp.facing)); }

	private static Guest watcher(Site site) { return Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(20, 14, 0)), GameMode.CREATIVE); }

	private static Set<BlockPos> standing(Site site) {
		Set<BlockPos> there = new HashSet<>();
		for (BlockPos pos : BlockPos.iterate(site.middle.add(-14, 0, -14), site.middle.add(14, 8, 14))) { if (!site.world.getBlockState(pos).isAir()) { there.add(pos.toImmutable()); } }
		return there;
	}

	/** What the plan has and the world does not. */
	private static List<String> missing(Site site, Part part) {
		List<String> missing = new ArrayList<>();
		for (CampPlan.Step step : part == null ? site.camp.plan.steps() : site.camp.blueprint().steps(part)) {
			for (BuildPiece piece : step.pieces()) {
				for (BuildPiece.Cell cell : piece.cells(site.camp.facing)) {
					BlockPos pos = at(site, cell.at());
					BlockState there = site.world.getBlockState(pos);
					if (!there.isOf(cell.state().getBlock())) { missing.add(there.getBlock() + " instead of " + cell.state().getBlock() + " at " + cell.at().toShortString()); }
					else if (!there.canPlaceAt(site.world, pos) && !(there.getBlock() instanceof BedBlock)) { missing.add("nothing holds " + there + " at " + cell.at().toShortString()); }
				}
			}
		}
		return missing;
	}

	/** One thing after the other, each with its own time limit. */
	private interface Then { boolean go(long tick); }

	private static void when(TestContext context, Site site, long limit, Then... stages) {
		long clock = site.world.getTimeOfDay();
		int[] stage = {0};
		long[] since = {0L};
		context.runAtEveryTick(() -> {
			if (stage[0] >= stages.length || context.getTick() < 2) { return; }
			if (context.getTick() % 3000 == 2999) { site.hold(); }
			// Some sheep that wanders by is something to hunt, and not what this is about.
			if (context.getTick() % 10 == 2) { site.world.getEntitiesByClass(MobEntity.class, new Box(site.middle).expand(64.0D, 24.0D, 64.0D), one -> !(one instanceof Crossed)).forEach(net.minecraft.entity.Entity::discard); }
			try {
				if (stages[stage[0]].go(context.getTick() - since[0])) {
					stage[0]++;
					since[0] = context.getTick();
				} else if (context.getTick() - since[0] > limit) {
					throw new GameTestException("stage " + stage[0] + " takes too long: " + site.bodies.stream().map(body -> body.getCampActivity() + " at " + body.getPos().subtract(Vec3d.of(site.middle))).toList());
				}
			} catch (RuntimeException failure) {
				stage[0] = stages.length;
				site.clear();
				site.world.setTimeOfDay(clock);
				throw failure;
			}
			if (stage[0] == stages.length) {
				site.clear();
				site.world.setTimeOfDay(clock);
				context.complete();
			}
		});
	}

	// ---------------------------------------------------------------- out of blocks

	/** Whatever way it looks, every block is there and stays there when it is asked whether it may. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_facings", tickLimit = 200, required = true)
	public void everyFacingStandsAndHolds(TestContext context) {
		List<String> faults = new ArrayList<>();
		for (String design : List.of(Encampment.SCATTERED, Encampment.PACK)) {
			for (int seed = 0; seed < 12; seed++) {
				Direction facing = Direction.fromHorizontal(seed);
				Site site = stand(context, 0, CrossedArchetype.PACK, 1, design, seed * 977 - 40, facing);
				String which = design + " " + seed + " " + facing + ": ";
				for (CampPlan.Step step : site.camp.plan.steps()) { if (!site.camp.placed.get(step.id())) { faults.add(which + "a step of the " + step.part() + " is not there"); } }
				// Vanilla walks through whatever is not in the way, but no walk of theirs may touch anything: one carpet on the shortest way, and they stand still.
				for (CampPlan.Step step : site.camp.plan.steps()) {
					for (BuildPiece piece : step.pieces()) {
						for (BuildPiece.Cell cell : piece.cells(facing)) {
							BlockPos pos = at(site, cell.at());
							BlockState there = site.world.getBlockState(pos);
							if (cell.at().getY() == 0 && there.canPathfindThrough(NavigationType.LAND) && !there.getCollisionShape(site.world, pos).isEmpty()) { faults.add(which + there.getBlock() + " lies in the way of a walk"); }
						}
					}
				}
				for (CampPlan.Column stake : site.camp.blueprint().stakes()) { faults.add(which + "a stake stands in the way of a walk at " + stake); }
				missing(site, null).stream().limit(3).forEach(fault -> faults.add(which + fault));
				// Something next to each of them changes. Nothing may fall off.
				Set<BlockPos> before = standing(site);
				for (BlockPos pos : before) { site.world.updateNeighbors(pos, site.world.getBlockState(pos).getBlock()); site.world.getBlockState(pos).updateNeighbors(site.world, pos, Block.NOTIFY_ALL); }
				int after = standing(site).size();
				if (before.size() != after) { faults.add(which + (before.size() - after) + " blocks fell off"); }
				site.clear();
			}
		}
		context.assertTrue(faults.isEmpty(), faults.size() + ": " + faults.stream().limit(8).toList());
		context.complete();
	}

	/** Every place to sit, lie or stand is one a body fits into and gets to. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_spots", tickLimit = 200, required = true)
	public void everyPlaceToBeIsARealPlace(TestContext context) {
		List<String> useless = new ArrayList<>();
		for (String design : List.of(Encampment.SCATTERED, Encampment.PACK)) {
			for (int seed = 0; seed < 8; seed++) {
				Site site = stand(context, 0, CrossedArchetype.PACK, 1, design, seed * 131 + 7, Direction.fromHorizontal(seed));
				PopulationDirector.detach(site.director);
				Crossed body = site.bodies.get(0);
				CampLife life = new CampLife(site.world, site.state, null, () -> site.config);
				for (ActivitySpot spot : site.camp.blueprint().spots()) {
					Vec3d place = Vec3d.of(site.middle).add(CampLayout.turn(spot.x(), spot.y(), spot.z(), site.camp.facing));
					boolean room = life.fits(body, place, spot.y() > 0.0D);
					if (!room || life.beside(body, place, spot.posture() == CampPosture.LIE ? 3.0D : 1.6D) == null) { useless.add(design + " " + seed + " " + spot.uses() + " at " + spot.x() + " " + spot.z() + (room ? " unreachable" : " no room")); }
				}
				site.clear();
			}
		}
		context.assertTrue(useless.isEmpty(), useless.size() + ": " + useless.stream().limit(8).toList());
		context.complete();
	}

	// ---------------------------------------------------------------- put up

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_hands", tickLimit = 12100, required = true)
	public void aPackThrowsItTogetherWithItsOwnHands(TestContext context) { build(context, CrossedArchetype.PACK, 7, 21, false); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_hands_uneven", tickLimit = 12100, required = true)
	public void aFewScatteredManageOnUnevenGround(TestContext context) { build(context, CrossedArchetype.SCATTERED, 4, 8, true); }

	/** Out of what they have found, one phase after the other, and every block of it is there in the end. */
	private static void build(TestContext context, CrossedArchetype tier, int people, int seed, boolean uneven) {
		Site site = stop(context, 0, tier, people, Encampment.PACK, seed, Direction.EAST);
		site.camp.plan = Settlement.ENCAMPMENT.kind().home(seed, people, tier);
		if (uneven) {
			for (BlockPos pos : BlockPos.iterate(site.middle.add(3, 0, -20), site.middle.add(20, 0, 20))) { site.world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18); }
			for (int x = -7; x <= -4; x++) { for (int z = -3; z <= 2; z++) { site.world.setBlockState(site.middle.add(x, -1, z), Blocks.AIR.getDefaultState(), 18); site.world.setBlockState(site.middle.add(x, -2, z), Blocks.GRASS_BLOCK.getDefaultState(), 18); } }
			for (Crossed body : site.bodies) { while (!site.world.isSpaceEmpty(body)) { body.refreshPositionAndAngles(body.getX(), body.getY() + 1.0D, body.getZ(), 0.0F, 0.0F); } }
		}
		site.director.engine().economy().receive(site.crew, 60.0D, 30.0D, Flow.BROUGHT);
		found(site);
		Guest watcher = watcher(site);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(500L);
		Map<Part, Long> done = new LinkedHashMap<>();
		List<String> faults = new ArrayList<>();
		Map<UUID, Vec3d> last = new HashMap<>();
		List<Part> order = site.camp.plan.steps().stream().map(CampPlan.Step::part).distinct().toList();
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick % 3000 == 2999) { site.hold(); }
			for (Crossed body : site.bodies) {
				Vec3d was = last.put(body.getUuid(), body.getPos());
				if (was != null && was.squaredDistanceTo(body.getPos()) > 2.25D && faults.size() < 3) { faults.add("somebody jumped from " + was + " to " + body.getPos()); }
			}
			if (tick % 20 != 0) { return; }
			boolean before = true;
			for (Part part : order) {
				if (!before && site.camp.started(part) && faults.size() < 3) { faults.add(part + " was begun at " + tick + " before what comes first was done"); }
				boolean stands = site.camp.has(part);
				if (stands && done.putIfAbsent(part, tick) == null) { faults.addAll(missing(site, part)); }
				before &= stands;
			}
			if (done.size() < order.size() && tick < 12000) { return; }
			String books = site.director.checkConsistency();
			CrossedNomad.LOGGER.info("[Encampment] {} {}: phases {} of {}, supplies {}, faults {}", people, tier, done, order, site.camp.supplies, faults);
			watcher.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(faults.isEmpty(), "" + faults);
			context.assertTrue(done.size() == order.size(), "everything stands by the evening: " + done);
			context.assertTrue(books == null, "" + books);
			context.complete();
		});
	}

	// ---------------------------------------------------------------- lived in

	/** There is no gate, so they come from everywhere. Nobody stands in front of a roof and does not know how to get round it. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_entry", tickLimit = 700, required = true)
	public void aSurvivorAtTheirFireIsReachedFromEverySide(TestContext context) { enter(context, Encampment.SCATTERED, 3, Direction.SOUTH); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_entry_west", tickLimit = 700, required = true)
	public void aSurvivorAmongAPackIsReachedFromEverySide(TestContext context) { enter(context, Encampment.PACK, 14, Direction.WEST); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_entry_north", tickLimit = 700, required = true)
	public void anotherOneIsReachedFromEverySideAsWell(TestContext context) { enter(context, Encampment.PACK, 36, Direction.NORTH); }

	private static void enter(TestContext context, String design, int seed, Direction facing) {
		Site site = stand(context, 0, CrossedArchetype.PACK, 6, design, seed, facing);
		int[][] outside = new int[6][];
		for (int i = 0; i < 6; i++) { outside[i] = new int[] {MathHelper.floor(Math.cos(i * 1.05D + 0.4D) * 14.0D), MathHelper.floor(Math.sin(i * 1.05D + 0.4D) * 14.0D)}; }
		CampPlan.Column near = free(site.camp.blueprint()).get(0);
		CampEntryGameTests.enter(context, site, outside, new Vec3d(near.x() + 0.5D, 0.0D, near.z() + 0.5D));
	}

	/** The other way round: whoever sits by the fire gets out to somebody who shows up on whichever side. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_exit", tickLimit = 3000, required = true)
	public void theyGetOutToWhoeverShowsUp(TestContext context) { leave(context, Encampment.PACK, 5, Direction.EAST); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_exit_few", tickLimit = 3000, required = true)
	public void aFewGetOutAsWell(TestContext context) { leave(context, Encampment.SCATTERED, 87, Direction.NORTH); }

	private static void leave(TestContext context, String design, int seed, Direction facing) {
		Site site = stand(context, 0, CrossedArchetype.PACK, 6, design, seed, facing);
		site.world.setTimeOfDay(1000L);
		// The same one all the time: a party that is after somebody has no eyes for anybody else.
		Guest prey = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.offset(Direction.NORTH, 15)), GameMode.SURVIVAL);
		prey.player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
		List<CampPlan.Column> free = free(site.camp.blueprint());
		List<Then> stages = new ArrayList<>();
		for (Direction side : Direction.Type.HORIZONTAL) {
			Set<UUID> there = new HashSet<>();
			stages.add(tick -> {
				Vec3d where = Vec3d.ofBottomCenter(site.middle.offset(side, 15));
				prey.player().refreshPositionAndAngles(where.x, where.y, where.z, 0.0F, 0.0F);
				if (tick < 5) { return false; }
				for (int i = 0; i < 6; i++) {
					Crossed body = site.bodies.get(i);
					if (tick == 5) {
						body.refreshPositionAndAngles(at(site, new BlockPos(free.get(2 * i).x(), 0, free.get(2 * i).z())), 0.0F, 0.0F);
						body.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_AXE));
					}
					// This is about the way out, not about whom they notice.
					if (tick % 20 == 5 && body.getTarget() == null) { body.setTarget(prey.player()); }
					if (tick > 5 && body.squaredDistanceTo(where) < 9.0D) { there.add(body.getUuid()); }
				}
				if (there.size() < 6 && tick < 600) { return false; }
				List<String> left = site.bodies.stream().filter(body -> !there.contains(body.getUuid())).map(body -> body.getPos().subtract(Vec3d.of(site.middle)) + " after " + body.getTarget() + " path " + body.getNavigation().getCurrentPath()).toList();
				if (!left.isEmpty() || side == Direction.WEST) { prey.leave(); }
				CrossedNomad.LOGGER.info("[Encampment] out to the {}: {} of 6 after {}", side, there.size(), tick);
				context.assertTrue(left.isEmpty(), "still not out to the " + side + ": " + left);
				return true;
			});
		}
		when(context, site, 700L, stages.toArray(Then[]::new));
	}

	/** Beds, logs, the fire and whatever is lying about: all of it is for something. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_use", tickLimit = 3000, required = true)
	public void whatLiesAboutIsUsed(TestContext context) {
		Site site = stand(context, 0, CrossedArchetype.PACK, 5, Encampment.PACK, 9, Direction.NORTH);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(15000L);
		List<CampActivity> wanted = List.of(CampActivity.SLEEP, CampActivity.SIT, CampActivity.WARM, CampActivity.RUMMAGE, CampActivity.SLEEP);
		Set<Integer> done = new HashSet<>();
		when(context, site, 2600L, tick -> {
			for (int i = 0; i < wanted.size(); i++) {
				Crossed body = site.bodies.get(i);
				CampActivity want = wanted.get(i);
				if (body.getCampActivity() == want) { done.add(i); }
				else if (!done.contains(i) && tick % 60 == 10 && !site.director.camps.describe(body).startsWith(want.name())) { site.director.camps.send(site.camp, body, want); }
			}
			if (done.size() < wanted.size()) { return false; }
			List<BlockPos> asleep = site.bodies.stream().filter(body -> body.getCampActivity() == CampActivity.SLEEP).map(Crossed::getBlockPos).toList();
			context.assertTrue(asleep.stream().distinct().count() == asleep.size(), "never two in one bed");
			for (CampActivity never : List.of(CampActivity.LOOKOUT, CampActivity.MARK, CampActivity.PLAN, CampActivity.WATCH)) { context.assertTrue(!site.director.camps.send(site.camp, site.bodies.get(1), never), "there is nowhere to " + never); }
			watcher.leave();
			return true;
		});
	}

	/** Left to themselves for a while. They go everywhere, they are at each other, and nobody stands guard. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_day", tickLimit = 3700, required = true)
	public void aDayWithoutAnyPlan(TestContext context) {
		Site site = stand(context, 0, CrossedArchetype.PACK, 9, Encampment.PACK, 17, Direction.SOUTH);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		Map<CampActivity, Integer> seen = new java.util.EnumMap<>(CampActivity.class);
		Map<UUID, Vec3d> last = new HashMap<>();
		Set<BlockPos> been = new HashSet<>();
		int[] moving = {0};
		when(context, site, 3650L, tick -> {
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && !body.isRemoved(), "nobody dies of living here: " + body.getRecentDamageSource());
				Vec3d was = last.put(body.getUuid(), body.getPos());
				context.assertTrue(was == null || was.distanceTo(body.getPos()) < 0.9D, "nobody may teleport");
				if (was != null && was.squaredDistanceTo(body.getPos()) > 0.001D) { moving[0]++; }
				if (tick % 20 == 0) { seen.merge(body.getCampActivity(), 1, Integer::sum); been.add(body.getBlockPos().subtract(site.middle)); }
			}
			if (tick < 3500) { return false; }
			CrossedNomad.LOGGER.info("[Encampment] a day: {}, on their feet {} %, {} places", seen, 100 * moving[0] / (9 * 3500), been.size());
			watcher.leave();
			for (CampActivity never : List.of(CampActivity.LOOKOUT, CampActivity.PATROL, CampActivity.MARK, CampActivity.PLAN, CampActivity.WORSHIP)) { context.assertTrue(!seen.containsKey(never), "nobody here would " + never); }
			context.assertTrue(seen.size() >= 6, "many different things: " + seen);
			context.assertTrue(been.size() > 60, "all over the place: " + been.size());
			return true;
		});
	}

	/** An axe through the bed, the bench and the fire: they lose nothing but the use of it. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_broken", tickLimit = 3000, required = true)
	public void lifeGoesOnAroundWhatIsBroken(TestContext context) {
		Site site = stand(context, 0, CrossedArchetype.SCATTERED, 4, Encampment.SCATTERED, 6, Direction.WEST);
		Guest guest = watcher(site);
		site.world.setTimeOfDay(1000L);
		int before = standing(site).size();
		EnumSet<CampActivity> after = EnumSet.noneOf(CampActivity.class);
		when(context, site, 2500L,
				tick -> {
					if (tick < 100) { return false; }
					int hit = 0;
					guest.player().changeGameMode(GameMode.CREATIVE);
					for (BlockPos pos : List.copyOf(standing(site))) { if (Math.floorMod(pos.hashCode(), 2) == 0 && !site.world.getBlockState(pos).isAir()) { site.world.breakBlock(pos, true, guest.player()); hit++; } }
					context.assertTrue(hit > 8 && standing(site).size() <= before - hit, "all of it can be broken: " + hit + " of " + before);
					return true;
				},
				tick -> {
					if (tick > 100) { site.bodies.forEach(body -> after.add(body.getCampActivity())); }
					if (tick < 2000) { return false; }
					context.assertTrue(site.bodies.stream().allMatch(Crossed::isAlive), "all alive");
					context.assertTrue(after.size() >= 4, "and busy: " + after);
					context.assertTrue(!site.camp.abandoned() && site.director.checkConsistency() == null, "they stay");
					guest.leave();
					return true;
				});
	}

	/** With one foot on the edge of the campfire they burn like in the middle of it, so they had better know. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_embers", tickLimit = 300, required = true)
	public void nobodyStaysOnTheEdgeOfTheFire(TestContext context) { embers(context, Encampment.SCATTERED, CrossedArchetype.SCATTERED); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_embers", tickLimit = 300, required = true)
	public void nobodyStaysOnTheEdgeOfTheFireInACamp(TestContext context) { embers(context, "raider_camp", CrossedArchetype.HUNTER); }

	private static void embers(TestContext context, String design, CrossedArchetype tier) {
		Site site = stand(context, 0, tier, 4, design, 6, Direction.WEST);
		Guest guest = watcher(site);
		site.world.setTimeOfDay(1000L);
		BlockPos fire = at(site, site.camp.blueprint().fire());
		when(context, site, 250L,
				tick -> {
					if (tick < 20) { return false; }
					Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
					for (int i = 0; i < 4; i++) {
						Vec3d edge = Vec3d.ofBottomCenter(fire).add(0.78D * sides[i].getOffsetX(), 0.4375D, 0.78D * sides[i].getOffsetZ());
						if (site.world.isSpaceEmpty(site.bodies.get(i).getDimensions(net.minecraft.entity.EntityPose.STANDING).getBoxAt(edge).contract(0.01D))) { site.bodies.get(i).refreshPositionAndAngles(edge.x, edge.y, edge.z, 0.0F, 0.0F); }
					}
					return true;
				},
				tick -> {
					if (tick < 200) { return false; }
					for (Crossed body : site.bodies) { context.assertTrue(body.isAlive() && body.getHealth() > body.getMaxHealth() - 6.0F, "off the fire: " + body.getHealth() + " at " + body.getPos().subtract(Vec3d.ofBottomCenter(fire))); }
					guest.leave();
					return true;
				});
	}

	/** Half of it is up when the world is saved. It goes on from there and nothing is put up twice or forgotten. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_reload", tickLimit = 12100, required = true)
	public void savedInTheMiddleOfItTheyGoOn(TestContext context) {
		Site site = stop(context, 0, CrossedArchetype.PACK, 6, Encampment.PACK, 33, Direction.NORTH);
		site.director.engine().economy().receive(site.crew, 60.0D, 40.0D, Flow.BROUGHT);
		found(site);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(500L);
		when(context, site, 11800L,
				tick -> {
					int steps = site.camp.plan.steps().size();
					if (site.camp.placed.cardinality() < steps / 2) { return false; }
					NbtCompound saved = site.state.writeNbt(new NbtCompound(), null);
					PopulationState again = PopulationState.fromNbt(saved, null);
					PopulationCamp camp = again.camps().iterator().next();
					context.assertTrue(camp.until == site.camp.until && camp.placed.equals(site.camp.placed) && camp.plan.writeNbt().equals(site.camp.plan.writeNbt()), "a save knows all of it");
					// Everybody gone and back, and their books read anew.
					PopulationDirector.detach(site.director);
					List<NbtCompound> bodies = new ArrayList<>();
					for (Crossed body : site.bodies) {
						NbtCompound one = new NbtCompound();
						body.saveSelfNbt(one);
						bodies.add(one);
						body.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
					}
					site.bodies.clear();
					PopulationDirector director = new PopulationDirector(site.world, again, () -> site.config, 2L, true);
					site.director = director;
					site.camp = camp;
					site.crew = again.groups().iterator().next();
					PopulationDirector.attach(director);
					for (NbtCompound one : bodies) {
						Crossed body = (Crossed) net.minecraft.entity.EntityType.getEntityFromNbt(one, site.world).orElseThrow();
						site.world.spawnEntity(body);
						site.bodies.add(body);
					}
					return true;
				},
				tick -> {
					if (!site.camp.finished() || site.camp.plan.steps().stream().anyMatch(step -> !site.camp.placed.get(step.id()))) { return false; }
					context.assertTrue(missing(site, null).isEmpty(), "" + missing(site, null));
					context.assertTrue(site.director.checkConsistency() == null, "" + site.director.checkConsistency());
					watcher.leave();
					return true;
				});
	}

	/** One morning they get up and go, all of them. What they leave is what a survivor finds. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_gone", tickLimit = 3000, required = true)
	public void theyMoveOnAndLeaveItStanding(TestContext context) {
		Site site = stand(context, 48, CrossedArchetype.PACK, 6, Encampment.PACK, 12, Direction.SOUTH);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		int[] before = {0};
		when(context, site, 2000L,
				tick -> {
					if (tick < 100) { return false; }
					before[0] = standing(site).size();
					site.camp.until = site.state.clock();
					site.crew.objectiveUntil = 0L;
					return true;
				},
				tick -> site.camp.abandoned(),
				tick -> {
					// Over the open land to the east, which is all there is here.
					if (site.crew.objective() != GroupObjective.ROAM || site.crew.targetX < site.middle.getX() + 40.0D) { site.crew.assign(GroupObjective.ROAM, site.middle.getX() + 50.0D, site.middle.getZ(), 1_000_000L); }
					if (site.bodies.stream().anyMatch(body -> !body.isRemoved() && site.camp.distanceSquared(body.getX(), body.getZ()) < 20.0D * 20.0D)) { return false; }
					context.assertTrue(standing(site).size() >= before[0] - 2, "it still stands: " + standing(site).size() + " of " + before[0]);
					context.assertTrue(site.state.camps().contains(site.camp) && site.director.engine().campOf(site.crew) == null, "and is nobody's");
					watcher.leave();
					return true;
				});
	}

	/** Somebody empties a bucket between their beds. They get out of it, leave, and nobody comes back. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_lava", tickLimit = 3000, required = true)
	public void lavaDrivesThemOutOfTheirCamp(TestContext context) {
		Site site = stand(context, 48, CrossedArchetype.PACK, 6, Encampment.PACK, 12, Direction.SOUTH);
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		BlockPos poured = at(site, new BlockPos(free(site.camp.blueprint()).get(14).x(), 0, free(site.camp.blueprint()).get(14).z()));
		when(context, site, 2000L,
				tick -> {
					if (tick < 100) { return false; }
					context.assertTrue(!site.camp.abandoned(), "at home until then");
					site.world.setBlockState(poured, Blocks.LAVA.getDefaultState());
					return true;
				},
				tick -> {
					if (!site.camp.abandoned()) {
						context.assertTrue(tick < 260, "still living with it");
						return false;
					}
					context.assertTrue(site.camp.scorched() && site.director.engine().campOf(site.crew) == null, "and is nobody's");
					return true;
				},
				tick -> {
					if (site.crew.objective() != GroupObjective.ROAM || site.crew.targetX < site.middle.getX() + 40.0D) { site.crew.assign(GroupObjective.ROAM, site.middle.getX() + 50.0D, site.middle.getZ(), 1_000_000L); }
					if (site.bodies.stream().anyMatch(body -> !body.isRemoved() && site.camp.distanceSquared(body.getX(), body.getZ()) < 20.0D * 20.0D)) { return false; }
					context.assertTrue(site.bodies.stream().filter(body -> body.isAlive()).count() >= 5, "they got out of it alive: " + site.bodies.stream().filter(body -> body.isAlive()).count());
					for (BlockPos pos : BlockPos.iterate(site.middle.add(-20, -1, -20), site.middle.add(20, 4, 20))) { if (site.world.getFluidState(pos).isIn(net.minecraft.registry.tag.FluidTags.LAVA)) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState()); } }
					return true;
				},
				tick -> {
					if (site.camp.scorched()) { return false; }
					watcher.leave();
					return true;
				});
	}

	/** A palisade from before there were encampments, with nobody left who can plan: still their home, block for block. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_old_camp", tickLimit = 1500, required = true)
	public void aCampThatWasThereBeforeStaysWhatItIs(TestContext context) {
		Site site = stand(context, 0, CrossedArchetype.PACK, 6, "raider_camp", 40, Direction.SOUTH);
		site.camp.until = 0L;
		context.assertTrue(site.crew.settlement() == Settlement.ENCAMPMENT, "nobody here can plan");
		NbtCompound saved = site.camp.writeNbt();
		context.assertTrue(!saved.contains("Until") && PopulationCamp.fromNbt(saved).plan().writeNbt().equals(site.camp.plan().writeNbt()), "saved as it always was");
		Guest watcher = watcher(site);
		site.world.setTimeOfDay(1000L);
		String plan = site.camp.plan().writeNbt().toString();
		when(context, site, 1400L, tick -> {
			if (tick < 1200) { return false; }
			context.assertTrue(site.camp.plan().writeNbt().toString().equals(plan) && !site.camp.abandoned() && site.camp.until == 0L, "nothing about it has changed");
			context.assertTrue(missing(site, null).isEmpty(), "" + missing(site, null));
			watcher.leave();
			return true;
		});
	}

	/** The land decides whether there is one: found where a band rests, on real ground, by the camp's own rules. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "encampment_registered", tickLimit = 20, required = true)
	public void bothKindsFitWhereACampFits(TestContext context) {
		for (String design : List.of(Encampment.SCATTERED, Encampment.PACK)) {
			context.assertTrue(Structures.get(design) != null && Structures.get(design).shape() == CampPlan.Shape.OPEN, design + " can be put up on open land");
			context.assertTrue(Structures.get(design).reach() <= 13, design + " needs no more room than a camp");
		}
		context.complete();
	}
}
