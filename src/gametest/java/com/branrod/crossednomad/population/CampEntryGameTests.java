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

	/** @param outside where they stand, on the plan of the camp */
	static void enter(TestContext context, Site site, int[][] outside, Vec3d survivor) {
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
			if (arrived.size() < all.size() && tick < 600) { return; }
			CrossedNomad.LOGGER.info("[Entry] {} of {} got in, after {}", arrived.size(), all.size(), arrived.values());
			List<String> left = site.bodies.stream().filter(body -> !arrived.containsKey(body.getUuid())).map(body -> body.getPos().subtract(Vec3d.of(site.middle)).toString()).toList();
			guest.leave();
			site.clear();
			site.world.setTimeOfDay(clock + tick);
			context.assertTrue(arrived.size() == all.size(), "still outside at " + left);
			context.complete();
		});
	}
}
