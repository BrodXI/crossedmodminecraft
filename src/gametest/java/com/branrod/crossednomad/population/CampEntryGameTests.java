package com.branrod.crossednomad.population;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.structure.Blueprint;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Whoever lives behind a wall knows where the way through it is, also with a survivor on the other side. */
public final class CampEntryGameTests implements FabricGameTest {
	/** Seen in play: a survivor stood by the fire and those outside pressed against the posts, two steps from the open gate. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_entry", tickLimit = 700, required = true)
	public void aSurvivorInTheirOwnCampIsReachedThroughTheGate(TestContext context) {
		Site site = new Site(context, 0);
		site.inhabit(6, true);
		enter(context, site, new int[][] {{4, 11}, {-5, 10}, {10, 4}, {-11, 2}, {6, -10}, {-7, -9}}, new Vec3d(0.5D, 0.0D, 3.5D));
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_entry_south", tickLimit = 700, required = true)
	public void theGateIsFoundInACampThatLooksSouth(TestContext context) { around(context, Direction.SOUTH, 3); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_entry_west", tickLimit = 700, required = true)
	public void theGateIsFoundInACampThatLooksWest(TestContext context) { around(context, Direction.WEST, 14); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_entry_north", tickLimit = 700, required = true)
	public void theGateIsFoundInACampThatLooksNorth(TestContext context) { around(context, Direction.NORTH, 25); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_entry_east", tickLimit = 700, required = true)
	public void theGateIsFoundInACampThatLooksEast(TestContext context) { around(context, Direction.EAST, 36); }

	private static void around(TestContext context, Direction facing, int seed) {
		Site site = StructureGameTests.stand(context, "raider_camp", seed, facing, 6);
		Blueprint print = site.camp.blueprint();
		int[][] outside = new int[6][];
		for (int i = 0; i < 6; i++) {
			Vec3d at = print.around(Math.toRadians(60.0D * i + 25.0D));
			outside[i] = new int[] {MathHelper.floor(at.x), MathHelper.floor(at.z)};
		}
		BlockPos fire = print.fire();
		CampPlan.Column near = print.yard().stream().filter(at -> Math.hypot(at.x() - fire.getX(), at.z() - fire.getZ()) >= 2.0D && print.expected(new BlockPos(at.x(), 0, at.z())) == null)
				.min(java.util.Comparator.comparingDouble(at -> Math.hypot(at.x() - fire.getX(), at.z() - fire.getZ()))).orElseThrow();
		enter(context, site, outside, new Vec3d(near.x() + 0.5D, 0.0D, near.z() + 0.5D));
	}

	/** The other way round: they are at home, and the survivor stands behind the camp or beside it, where the gate does not look. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_back", tickLimit = 700, required = true)
	public void aSurvivorBehindTheCampIsReached(TestContext context) { out(context, "raider_camp", Direction.SOUTH, 3, 180.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_left", tickLimit = 700, required = true)
	public void aSurvivorLeftOfTheCampIsReached(TestContext context) { out(context, "raider_camp", Direction.WEST, 14, 90.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_right", tickLimit = 700, required = true)
	public void aSurvivorRightOfTheCampIsReached(TestContext context) { out(context, "raider_camp", Direction.NORTH, 25, -90.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_stronghold", tickLimit = 1300, required = true)
	public void aSurvivorBehindAStrongholdIsReached(TestContext context) { out(context, "named_stronghold", Direction.EAST, 8, 180.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_encampment", tickLimit = 700, required = true)
	public void aSurvivorBehindAnEncampmentIsReached(TestContext context) { out(context, "encampment_pack", Direction.SOUTH, 5, 180.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_low", tickLimit = 1300, required = true)
	public void aSurvivorBesideALowWallIsReached(TestContext context) { out(context, "named_holdfast", Direction.WEST, 136, -90.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_steps", tickLimit = 1300, required = true)
	public void aSurvivorBesideTheStepsIsReached(TestContext context) { out(context, "named_holdfast", Direction.EAST, 150, 90.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_yards", tickLimit = 1300, required = true)
	public void aSurvivorBesideBothYardsIsReached(TestContext context) { out(context, "named_stronghold", Direction.SOUTH, 157, -90.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_corner", tickLimit = 1300, required = true)
	public void aSurvivorBesideTheFarCornerIsReached(TestContext context) { out(context, "named_holdfast", Direction.EAST, 178, -90.0D); }

	/** From here the way over the wall and the way out of the gate are equally long, and they used to turn around in the gate for good. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_exit_turning", tickLimit = 1300, required = true)
	public void nobodyKeepsTurningAroundInTheGate(TestContext context) { out(context, "named_stronghold", Direction.EAST, 305, 180.0D); }

	/**
	 * Nobody tells them anything here: they notice the survivor themselves, with the weapons they own, and lose sight when the
	 * survivor is behind the wall all of a sudden. Seen in play: out of five one came, the others had given up on the way out.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_natural_holdfast", tickLimit = 2000, required = true)
	public void whoeverHasSeenSomebodyInsideComesOutAfterThem(TestContext context) { natural(context, "named_holdfast", 1384700458, Direction.WEST, 5, new Vec3d(2.5D, 0.0D, -1.5D), new Vec3d(18.5D, 0.0D, 0.5D)); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_natural_stronghold", tickLimit = 2000, required = true)
	public void whoeverHasSeenSomebodyInTheLargeOneComesOutAsWell(TestContext context) { natural(context, "named_stronghold", 1657278379, Direction.NORTH, 8, new Vec3d(1.5D, 0.0D, 2.5D), new Vec3d(-0.5D, 0.0D, 20.5D)); }

	/** @param inside where the survivor stands first, and {@code behind} where after that, seen from the middle in the world and not on the plan */
	static void natural(TestContext context, String design, int seed, Direction facing, int people, Vec3d inside, Vec3d behind) {
		Site site = StructureGameTests.stand(context, design, seed, facing, people);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		Vec3d middle = Vec3d.of(site.middle);
		Guest guest = Guest.join(site.world, middle.add(inside), GameMode.SURVIVAL);
		guest.player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
		Map<UUID, Long> met = new HashMap<>();
		Set<UUID> before = new HashSet<>();
		boolean[] done = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (done[0]) { return; }
			boolean out = tick >= 600L;
			Vec3d at = middle.add(out ? behind : inside);
			guest.player().refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
			for (Crossed body : site.bodies) {
				if (!out && body.getTarget() == guest.player()) { before.add(body.getUuid()); }
				// What they saw a moment ago is not worth anything. Near enough through a wall does not count, and whoever has a bow need not come any closer than to see.
				if (tick >= 620L && !body.isRemoved() && (body.canUseRangedAttack() ? body.canShootRangedTarget(guest.player()) : body.canSee(guest.player()) && body.squaredDistanceTo(at) < 9.0D)) { met.putIfAbsent(body.getUuid(), tick - 600L); }
			}
			if (tick < 1900L && !(out && met.keySet().containsAll(before))) { return; }
			done[0] = true;
			CrossedNomad.LOGGER.info("[Natural] {} {}: {} had seen them, {} came out, after {}", design, seed, before.size(), met.size(), met.values());
			List<String> left = site.bodies.stream().filter(body -> before.contains(body.getUuid()) && !met.containsKey(body.getUuid())).map(body -> body.getPos().subtract(middle) + (body.getTarget() == null ? " gave up" : " still after them")).toList();
			guest.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(before.size() >= people - 1, "only " + before.size() + " noticed anybody");
			// Out of 168 in 24 camps one was held up with a crossbow somewhere outside. Of five nobody may be missing, of eight one.
			context.assertTrue(left.size() <= people / 8, "never came out: " + left);
			context.complete();
		});
	}

	/** @param turn how far round from the gate the survivor stands, in degrees */
	private static void out(TestContext context, String design, Direction facing, int seed, double turn) {
		Site site = StructureGameTests.stand(context, design, seed, facing, 6);
		Blueprint print = site.camp.blueprint();
		BlockPos fire = print.fire();
		List<CampPlan.Column> free = print.yard().stream().filter(at -> Math.hypot(at.x() - fire.getX(), at.z() - fire.getZ()) >= 2.5D && print.expected(new BlockPos(at.x(), 0, at.z())) == null).toList();
		int[][] home = new int[6][];
		for (int i = 0; i < 6; i++) {
			CampPlan.Column at = free.get(i * free.size() / 6);
			home[i] = new int[] {at.x(), at.z()};
		}
		Vec3d gate = print.fronts().get(0);
		enter(context, site, home, print.around(Math.atan2(gate.z, gate.x) + Math.toRadians(turn)).multiply(1.1D), design.startsWith("named_") ? 1200L : 600L);
	}

	/** @param outside where they stand, on the plan of the camp */
	static void enter(TestContext context, Site site, int[][] outside, Vec3d survivor) { enter(context, site, outside, survivor, 600L); }

	private static void enter(TestContext context, Site site, int[][] outside, Vec3d survivor, long limit) {
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(1000L);
		for (int i = 0; i < site.bodies.size(); i++) {
			BlockPos at = site.middle.add(CampLayout.turn(new BlockPos(outside[i][0], 0, outside[i][1]), site.gate));
			site.bodies.get(i).refreshPositionAndAngles(at, 0.0F, 0.0F);
		}
		Vec3d prey = Vec3d.of(site.middle).add(CampLayout.turn(survivor.x, survivor.y, survivor.z, site.gate));
		Guest guest = Guest.join(site.world, prey, GameMode.SURVIVAL);
		guest.player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
		Map<UUID, Long> arrived = new HashMap<>();
		Set<UUID> all = new HashSet<>();
		for (Crossed body : site.bodies) {
			all.add(body.getUuid());
			// With a crossbow they would rather shoot in through the gate.
			body.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		}
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			guest.player().refreshPositionAndAngles(prey.x, prey.y, prey.z, 0.0F, 0.0F);
			if (tick == 5) { site.bodies.forEach(body -> body.setTarget(guest.player())); }
			for (Crossed body : site.bodies) {
				if (!body.isRemoved() && body.squaredDistanceTo(prey) < 9.0D) { arrived.putIfAbsent(body.getUuid(), tick); }
			}
			if (arrived.size() < all.size() && tick < limit) { return; }
			CrossedNomad.LOGGER.info("[Entry] {} of {} got there, after {}", arrived.size(), all.size(), arrived.values());
			List<String> left = site.bodies.stream().filter(body -> !arrived.containsKey(body.getUuid())).map(body -> body.getPos().subtract(Vec3d.of(site.middle)).toString()).toList();
			guest.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(arrived.size() == all.size(), "still on the wrong side at " + left);
			context.complete();
		});
	}
}
