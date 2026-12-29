package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.settlement.Settlement;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.structure.Structures;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Where a Named crew lives: that it stands, that everybody gets in and out, and that all of it is used. */
public final class StrongholdGameTests implements FabricGameTest {
	private static final String LARGE = "named_stronghold";
	private static final String SMALL = "named_holdfast";
	/** Farther than any wall and the ground around it. */
	private static final int OUT = 32;

	// ---------------------------------------------------------------- setting up and cleaning up

	/** Level ground wide enough for the large one, and some people of a crew off to the side. */
	private static Site land(TestContext context, int people, Direction facing) {
		Site site = new Site(context, 0);
		site.gate = facing;
		each(site, -1, -1, pos -> site.world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), 18));
		each(site, 0, 13, pos -> { if (!site.world.getBlockState(pos).isAir()) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); } });
		site.inhabit(people, false);
		site.config.camps.expansionChancePerDay = 0.0D;
		for (int i = 0; i < people; i++) { site.bodies.get(i).refreshPositionAndAngles(at(site, new BlockPos(-4 + i, 0, 25)), 0.0F, 0.0F); }
		return site;
	}

	private static void each(Site site, int from, int to, java.util.function.Consumer<BlockPos> what) { for (BlockPos pos : BlockPos.iterate(site.middle.add(-OUT, from, -OUT), site.middle.add(OUT, to, OUT))) { what.accept(pos); } }

	private static void clear(Site site) {
		// Whoever a failed test leaves behind is somebody to run after for the next one.
		for (var player : List.copyOf(site.world.getPlayers())) { site.world.getServer().getPlayerManager().remove(player); }
		site.clear();
		each(site, -8, 14, pos -> { if (!site.world.getBlockState(pos).isAir()) { site.world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); } });
	}

	private static Site stand(TestContext context, String design, int seed, Direction facing, int people) {
		Site site = land(context, people, facing);
		found(site, design, seed);
		return site;
	}

	private static void found(Site site, String design, int seed) {
		site.camp.plan = CampPlan.whole(design, seed);
		site.camp.work = site.camp.plan.total();
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, site.gate), CampPlan.Shape.OPEN);
		List<CampPlan.Column> open = openYard(site);
		for (int i = 0; i < site.bodies.size(); i++) { site.bodies.get(i).refreshPositionAndAngles(at(site, new BlockPos(open.get(2 * i).x(), 0, open.get(2 * i).z())), 0.0F, 0.0F); }
	}

	/** Nothing stands there, the nearest to the fire first. */
	private static List<CampPlan.Column> openYard(Site site) {
		Blueprint print = site.camp.blueprint();
		java.util.function.ToDoubleFunction<CampPlan.Column> away = at -> Math.hypot(at.x() - print.fire().getX(), at.z() - print.fire().getZ());
		return print.yard().stream().filter(at -> print.expected(new BlockPos(at.x(), 0, at.z())) == null && print.expected(new BlockPos(at.x(), 1, at.z())) == null && away.applyAsDouble(at) > 1.9D)
				.sorted(java.util.Comparator.comparingDouble(away)).toList();
	}

	private static BlockPos at(Site site, BlockPos plan) { return site.middle.add(CampLayout.turn(plan, site.gate)); }

	/** What ought to be there and is not. */
	private static List<String> missing(Site site) {
		List<String> missing = new ArrayList<>();
		for (CampPlan.Step step : site.camp.plan.steps()) {
			if (!site.camp.placed.get(step.id())) { missing.add("a step of the " + step.part()); }
			for (BuildPiece piece : step.pieces()) {
				for (BuildPiece.Cell cell : piece.cells(site.gate)) {
					BlockState there = site.world.getBlockState(at(site, cell.at()));
					if (!there.isOf(cell.state().getBlock())) { missing.add(step.part() + ": " + there.getBlock() + " instead of " + cell.state().getBlock() + " at " + cell.at().toShortString()); }
				}
			}
		}
		return missing;
	}

	private interface Then { boolean go(long tick); }

	/** One stage after another. Whatever happens, nothing is left behind. */
	private static void when(TestContext context, Site site, long limit, Then... stages) {
		long clock = site.world.getTimeOfDay();
		int[] stage = {0};
		long[] since = {0L};
		context.runAtEveryTick(() -> {
			if (stage[0] >= stages.length || context.getTick() < 2) { return; }
			if (context.getTick() % 3000 == 2999) { site.hold(); }
			if (context.getTick() % 10 == 2) { strays(site); }
			try {
				if (stages[stage[0]].go(context.getTick() - since[0])) {
					stage[0]++;
					since[0] = context.getTick();
				} else if (context.getTick() - since[0] > limit) {
					throw new GameTestException("stage " + stage[0] + " takes too long: " + site.bodies.stream().map(body -> site.director.campBusiness(body) + " at " + site.camp.onPlan(body.getX(), body.getZ()).add(0.0D, body.getY() - site.middle.getY(), 0.0D)).toList());
				}
			} catch (RuntimeException failure) {
				stage[0] = stages.length;
				clear(site);
				site.world.setTimeOfDay(clock);
				throw failure;
			}
			if (stage[0] == stages.length) {
				clear(site);
				site.world.setTimeOfDay(clock);
				context.complete();
			}
		});
	}

	/** Some sheep that wanders by is something to hunt, and not what this is about. */
	private static void strays(Site site) { site.world.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, new Box(site.middle).expand(64.0D, 24.0D, 64.0D), one -> !(one instanceof Crossed)).forEach(net.minecraft.entity.Entity::discard); }

	// ---------------------------------------------------------------- that it stands

	/** Fixed plans and original residents from ordinary population seeding; only the test survivor is protected.
	 * Its resistance keeps the observation window open. Residents keep their normal equipment, health and AI. */
	private static Site regressionSite(TestContext context, String design, int seed, Direction facing, int size, int road) {
		Site site = new Site(context, road, seed);
		site.gate = facing;
		each(site, -1, -1, p -> site.world.setBlockState(p, Blocks.GRASS_BLOCK.getDefaultState(), 18));
		each(site, 0, 13, p -> { if (!site.world.isAir(p)) { site.world.setBlockState(p, Blocks.AIR.getDefaultState(), 18); } });
		site.inhabit(size, false, i -> design.equals("encampment_pack") ? CrossedArchetype.PACK : design.equals("raider_camp")
				? (i < 2 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK)
				: (i < 3 ? CrossedArchetype.NAMED_CREW : i < 6 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK));
		site.config.camps.expansionChancePerDay = 0.0D;
		for (int i = 0; i < size; i++) {
			Crossed body = site.bodies.get(i);
			body.getRandom().setSeed((long) seed + i);
			body.refreshPositionAndAngles(at(site, new BlockPos(-4 + i, 0, 25)), 0, 0);
		}
		found(site, design, seed);
		return site;
	}

	private static Guest survivor(Site site, Vec3d point) {
		Guest guest = Guest.join(site.world, point, GameMode.SURVIVAL);
		guest.player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 9000, 4));
		return guest;
	}

	private static void standAt(Guest guest, Vec3d point) {
		guest.player().refreshPositionAndAngles(point.x, point.y, point.z, 0, 0);
	}

	private static int depthOf(Site site, Crossed body) {
		Vec3d local = site.camp.onPlan(body.getX(), body.getZ());
		return site.camp.blueprint().depth(local.x, local.z);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_mixed_rear", tickLimit = 1660, required = true)
	public void nineOriginalResidentsReachARearSurvivorOutsideBothWalls(TestContext context) {
		Site site = regressionSite(context, LARGE, 1271855584, Direction.NORTH, 9, 0);
		Vec3d origin = Vec3d.of(site.middle), inside = origin.add(-1.5, 0, 2.5), rear = origin.add(-0.5, 0, 20.5);
		Guest guest = survivor(site, inside);
		Set<UUID> noticed = new HashSet<>(), startedInside = new HashSet<>(), exited = new HashSet<>(), reached = new HashSet<>();
		for (Crossed body : site.bodies) { body.addCommandTag("crossed_damage_probe"); }
		when(context, site, 810, tick -> {
			standAt(guest, inside);
			for (Crossed body : site.bodies) { if (body.getTarget() == guest.player()) { noticed.add(body.getUuid()); } }
			if (tick < 800) { return false; }
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && body.getTarget() == guest.player(), "original not engaged at transfer: " + body.getUuid() + " " + body.getArchetype()
						+ " health=" + body.getHealth() + " from=" + body.getRecentDamageSource() + " target=" + body.getTarget() + " givenUp=" + body.hasGivenUpOn(guest.player())
						+ " depth=" + depthOf(site, body) + " at=" + body.getPos().subtract(origin) + " ever noticed=" + noticed);
				if (depthOf(site, body) > 0) { startedInside.add(body.getUuid()); }
			}
			context.assertTrue(site.bodies.stream().anyMatch(b -> b.getArchetype() == CrossedArchetype.PACK && startedInside.contains(b.getUuid())), "no melee Pack starting behind the walls");
			return true;
		}, tick -> {
			standAt(guest, rear);
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && !body.isRemoved(), "lost original " + body.getUuid());
				if (body.getTarget() != guest.player() || depthOf(site, body) != 0) { continue; }
				exited.add(body.getUuid());
				double horizontal = Math.hypot(body.getX() - rear.x, body.getZ() - rear.z);
				boolean melee = horizontal <= 2.5 && Math.abs(body.getY() - rear.y) <= 1.5 && body.canSee(guest.player());
				boolean ranged = body.isHoldingRangedWeapon() && body.canShootRangedTarget(guest.player())
						&& body.squaredDistanceTo(guest.player()) <= body.getRangedAttackRangeSquared();
				if (melee || ranged) { reached.add(body.getUuid()); }
			}
			if (tick < 800 && reached.size() < 9) { return false; }
			List<String> absent = site.bodies.stream().filter(b -> !reached.contains(b.getUuid())).map(b -> b.getArchetype() + ":" + b.getUuid() + " depth=" + depthOf(site,b) + " target=" + (b.getTarget() == guest.player()) + " LOS=" + b.canSee(guest.player()) + " d=" + b.distanceTo(guest.player())).toList();
			context.assertTrue(exited.size() == 9 && reached.size() == 9, "exterior " + exited.size() + "/9; reached " + reached.size() + "/9; " + absent);
			guest.leave(); return true;
		});
	}

	/**
	 * A deliberate handoff fixture: the stick-bearing Pack has really noticed a nearby survivor.
	 * Moving only that survivor beyond the Pack's local path budget must not produce an opposite
	 * front waypoint merely because the irregular trampled-yard depth changed.
	 * The separate chase test below uses the actual native rear distance.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pack_open_gate_admission", tickLimit = 360, required = true)
	public void unwalledPackNeverUsesAnOppositeFrontForARealTarget(TestContext context) {
		Site site = regressionSite(context, "encampment_pack", -244220248, Direction.NORTH, 8, 0);
		Vec3d middle = Vec3d.of(site.middle);
		Crossed focus = site.bodies.get(6);
		focus.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
		Vec3d start = middle.add(-0.5, 0.0, -1.5);
		focus.refreshPositionAndAngles(start.x, start.y, start.z, 0.0F, 0.0F);
		Vec3d inside = middle.add(-1.5, 0.0, -1.5);
		Vec3d behind = middle.add(-0.5, 0.0, 31.5);
		Guest guest = survivor(site, inside);
		when(context, site, 300, tick -> {
			standAt(guest, inside);
			if (tick >= 200) {
				context.assertTrue(focus.isOnGround() && focus.getTarget() == guest.player() && depthOf(site, focus) > 0,
						"invalid fixture: the real Pack never acquired the nearby survival player inside the open footprint");
			}
			if (!focus.isOnGround() || focus.getTarget() != guest.player() || depthOf(site, focus) == 0) { return false; }
			// Test isolation: discard only the previous wayfinder cache before this controlled handoff,
			// without clearing or assigning a target or changing any physical actor state.
			site.director.camps.forgetPursuit(focus);
			standAt(guest, behind);
			BlockPos front = site.director.camps.front(site.camp.x, site.camp.z);
			context.assertTrue(front != null && front.getZ() < site.middle.getZ()
					&& guest.player().getZ() > site.middle.getZ(),
					"invalid layout: expected an opposite-side entrance marker and behind target");
			context.assertTrue(!site.director.camps.reachable(focus, guest.player().getBlockPos())
					&& site.director.camps.reachable(focus, front),
					"invalid precondition: test requires the real rear stand outside the short path budget and the opposite front reachable");
			context.assertTrue(focus.getTarget() == guest.player(), "real target was lost before handoff observation");
			BlockPos wrong = site.director.camps.passage(focus, guest.player());
			context.assertTrue(wrong == null, "open encampment fabricated a gate detour to " + wrong
					+ ", opposite front=" + front + ", real target=" + guest.player().getBlockPos());
			guest.leave();
			return true;
		});
	}

	/**
	 * The fixed native camp layout and exact rear stand from the R4 gameplay failure. All eight
	 * original Pack entities walk by production AI, with one deliberately selected stick-bearing
	 * melee actor reproducing the failed archetype; other equipment remains stock.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pack_open_rear_chase", tickLimit = 1680, required = true)
	public void eightPackResidentsActuallyReachARearSurvivorAroundScrapShelters(TestContext context) {
		Site site = regressionSite(context, "encampment_pack", -244220248, Direction.NORTH, 8, 0);
		Vec3d middle = Vec3d.of(site.middle), inside = middle.add(-1.5, 0.0, -1.5), rear = middle.add(-0.5, 0.0, 14.5);
		Crossed focus = site.bodies.get(6);
		focus.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
		Guest guest = survivor(site, inside);
		Set<UUID> noticed = new HashSet<>(), reached = new HashSet<>();
		Map<UUID, Integer> frontTicks = new HashMap<>();
		Map<UUID, Double> nearest = new HashMap<>();
		BlockPos front = site.director.camps.front(site.camp.x, site.camp.z);
		context.assertTrue(front != null && front.getZ() < site.middle.getZ(), "invalid opposite-front fixture");
		when(context, site, 800, tick -> {
			standAt(guest, inside);
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && !body.isRemoved(), "lost original during inside pursuit");
				if (body.getTarget() == guest.player()) { noticed.add(body.getUuid()); }
			}
			// Match the native inside settling window, then require all eight actually engaged
			// at the controlled rear transfer, including the selected melee actor behind the scraps.
			if (tick < 750) { return false; }
			if (tick >= 795) {
				context.assertTrue(site.bodies.stream().allMatch(body -> body.getTarget() == guest.player())
						&& depthOf(site, focus) > 0, "invalid fixture: mixed melee equipment never fully engaged inside; noticed=" + noticed);
			}
			return depthOf(site, focus) > 0 && site.bodies.stream().allMatch(body -> body.getTarget() == guest.player());
		}, tick -> {
			standAt(guest, rear);
			for (Crossed body : site.bodies) {
				UUID id = body.getUuid();
				context.assertTrue(site.world.getEntity(id) == body && body.isAlive(), "lost original during rear pursuit " + id);
				var path = body.getNavigation().getCurrentPath();
				if (path != null && !path.isFinished() && front.equals(path.getTarget())) {
					frontTicks.merge(id, 1, Integer::sum);
				}
				double horizontal = Math.hypot(body.getX() - rear.x, body.getZ() - rear.z);
				nearest.merge(id, horizontal, Math::min);
				boolean melee = horizontal <= 2.5 && Math.abs(body.getY() - rear.y) <= 1.5 && body.canSee(guest.player());
				boolean ranged = body.isHoldingRangedWeapon() && body.canShootRangedTarget(guest.player())
						&& body.squaredDistanceTo(guest.player()) <= body.getRangedAttackRangeSquared();
				if (body.getTarget() == guest.player() && depthOf(site, body) == 0 && (melee || ranged)) { reached.add(id); }
			}
			if (tick < 800 && reached.size() < 8) { return false; }
			CrossedNomad.LOGGER.info("[PackOpenRear] original contact={} / 8; focusReached={}; opposite-front path ticks={}; nearest horizontal={}",
					reached.size(), reached.contains(focus.getUuid()), frontTicks, nearest);
			context.assertTrue(reached.size() == 8 && reached.contains(focus.getUuid()),
					"not all original pursuers reached the real rear player; focusReached=" + reached.contains(focus.getUuid())
					+ "; reached=" + reached.size() + "/8; frontTicks=" + frontTicks + "; nearest=" + nearest);
			guest.leave();
			return true;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_base_fire", tickLimit = 1660, required = true)
	public void baseResidentsChasingNearALitHearthStayAlive(TestContext context) { fireChase(context, false, true); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_pack_fire", tickLimit = 1660, required = true)
	public void packResidentsChasingNearALitHearthStayAlive(TestContext context) { fireChase(context, true, true); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_cold_fire", tickLimit = 1660, required = true)
	public void anUnlitHearthDoesNotSuppressOrdinaryCombatDamage(TestContext context) { fireChase(context, false, false); }

	/**
	 * Seen in repeats of the chase above: somebody pressed against the side of the hearth crept onto its edge by less than
	 * a ten-thousandth of a block. The guard called that clear of the fire, the game did not, and they burned.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_fire_sliver", tickLimit = 20, required = true)
	public void nobodyCreepsOntoTheEdgeOfTheHearth(TestContext context) {
		for (int x = 0; x < 8; x++) { for (int z = 0; z < 8; z++) { context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE); } }
		BlockPos hearth = new BlockPos(4, 2, 4);
		context.setBlockState(hearth, Blocks.CAMPFIRE.getDefaultState().with(Properties.LIT, true));
		Box fire = new Box(context.getAbsolutePos(hearth));
		Crossed body = context.spawnEntity(com.branrod.crossednomad.registry.ModEntities.PACK_CROSSED, new BlockPos(4, 2, 6));
		body.setAiDisabled(true);
		body.getCampRole().setResident(true);
		List<String> burned = new ArrayList<>();
		for (double gap : new double[] {0.0D, 0.00002D, 0.00005D}) {
			for (double creep : new double[] {0.000005D, 0.00006D, 0.00009D, 0.0005D}) {
				if (creep <= gap) { continue; }
				body.refreshPositionAndAngles(fire.getCenter().x, fire.minY, fire.maxZ + body.getWidth() / 2.0D + gap, 0.0F, 0.0F);
				body.move(net.minecraft.entity.MovementType.SELF, new Vec3d(0.0D, -0.0784D, 0.0D));
				body.move(net.minecraft.entity.MovementType.SELF, new Vec3d(0.0D, -0.0784D, -creep));
				// The very box the game looks for burning blocks in.
				if (body.getBoundingBox().contract(1.0E-7D).intersects(fire)) { burned.add("gap " + gap + " creep " + creep + " at " + (body.getZ() - fire.maxZ) + " y " + (body.getY() - fire.minY)); }
			}
		}
		body.discard();
		context.assertTrue(burned.isEmpty(), "in the fire: " + burned);
		context.complete();
	}

	private static void fireChase(TestContext context, boolean pack, boolean lit) {
		Site site = regressionSite(context, pack ? "encampment_pack" : "raider_camp", pack ? 1728877079 : -1908226025, pack ? Direction.SOUTH : Direction.NORTH, 8, 0);
		BlockPos fire = at(site, site.camp.blueprint().fire());
		Vec3d prey = Vec3d.of(site.middle).add(pack ? 0.5 : -1.5, 0, -0.5);
		Crossed focus = site.bodies.stream().filter(b -> b.getArchetype() == CrossedArchetype.PACK).findFirst().orElseThrow();
		Guest guest = survivor(site, prey);
		for (Crossed body : site.bodies) { body.addCommandTag("crossed_damage_probe"); }
		Map<UUID,Float> health = new HashMap<>();
		Map<UUID,Integer> burns = new HashMap<>();
		// The last steps before each burn: how somebody got into the fire.
		Map<UUID,java.util.ArrayDeque<String>> steps = new HashMap<>();
		List<String> into = new ArrayList<>();
		Set<UUID> reacquired = new HashSet<>(); boolean[] occupied = {false}, cleared = {false};
		when(context, site, 820, tick -> {
			standAt(guest, prey);
			if (focus.getTarget() != guest.player()) { return false; }
			BlockState block = site.world.getBlockState(fire);
			context.assertTrue(block.isOf(Blocks.CAMPFIRE) && block.contains(Properties.LIT), "expected the native vanilla hearth at " + fire + ": " + block);
			site.world.setBlockState(fire, block.with(Properties.LIT, lit), 3);
			for (Crossed body : site.bodies) { health.put(body.getUuid(), body.getHealth()); }
			// A single controlled starting placement AFTER real acquisition. Egress and every subsequent footstep are the mob's.
			// Some layouts hang an actual pot over the middle. Never embed the actor in its geometry.
			Vec3d raised = Vec3d.ofBottomCenter(fire).add(0, 0.4375, 0);
			List<Vec3d> starts = new ArrayList<>();
			if (!pack) { starts.add(raised); }
			for (Direction side : Direction.Type.HORIZONTAL) {
				starts.add(raised.add(side.getOffsetX() * 0.70, 0, side.getOffsetZ() * 0.70));
			}
			Vec3d start = starts.stream().filter(p -> {
				Box box = focus.getDimensions(net.minecraft.entity.EntityPose.STANDING).getBoxAt(p).contract(0.002);
				return box.intersects(new Box(fire)) && !site.world.getBlockCollisions(focus, box).iterator().hasNext();
			}).findFirst().orElseThrow(() -> new GameTestException("no physically clear starting contact with hearth at " + fire));
			focus.refreshPositionAndAngles(start.x, start.y, start.z, 0, 0);
			occupied[0] = focus.getBoundingBox().intersects(new Box(fire));
			return true;
		}, tick -> {
			standAt(guest, prey);
			BlockState block = site.world.getBlockState(fire);
			context.assertTrue(block.isOf(Blocks.CAMPFIRE) && block.get(Properties.LIT) == lit, "hearth state unexpectedly changed: " + block);
			for (Crossed body : site.bodies) {
				UUID id = body.getUuid();
				context.assertTrue(body.isAlive() && !body.isRemoved(), "lost original " + id + " damage=" + body.getRecentDamageSource() + " campfireHits=" + burns);
				float old = health.put(id, body.getHealth());
				var source = body.getRecentDamageSource();
				if (body.getHealth() < old && source != null && source.isOf(DamageTypes.CAMPFIRE)) {
					burns.merge(id, 1, Integer::sum);
					into.add("tick " + tick + " " + id + " " + steps.get(id));
				}
				var last = steps.computeIfAbsent(id, unused -> new java.util.ArrayDeque<>());
				if (last.size() == 8) { last.removeFirst(); }
				last.add(body.getPos().subtract(Vec3d.ofBottomCenter(fire)) + (body.isOnGround() ? " ground" : " air") + (body.hurtTime > 0 ? " hurt" : ""));
				if (body.getTarget() == guest.player()) { reacquired.add(id); }
			}
			if (focus.getTarget() == guest.player() && !focus.getBoundingBox().intersects(new Box(fire))) { cleared[0] = true; }
			if (!lit && tick == 40) {
				float before = focus.getHealth();
				context.assertTrue(focus.damage(site.world.getDamageSources().playerAttack(guest.player()), 4.0F) && focus.getHealth() < before, "normal melee damage must remain possible near unlit campfire");
			}
			if (tick == 40 && lit) { context.assertTrue(occupied[0] && cleared[0], "active pursuer never physically cleared the raised hearth while still engaged"); }
			if (tick < 800) { return false; }
			context.assertTrue(occupied[0] && reacquired.contains(focus.getUuid()), "no valid engaged fire exposure");
			context.assertTrue(burns.values().stream().allMatch(n -> n <= (lit ? 1 : 0)), "repeated confirmed campfire damage, lit=" + lit + " hits=" + burns + " " + into);
			guest.leave(); return true;
		});
	}

	/** Isolates post-escape recovery from the independent question of whether a stock survival player can outrun
	 * this leader. The survivor is staged at a distant point after an observed chase; the pursuer is never moved
	 * after setup. A creative witness keeps normal player visibility on the route so a folded record cannot pass. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_observed_return", tickLimit = 3550, required = true)
	public void theOriginalPursuerPhysicallyComesHomeAfterLosingASurvivor(TestContext context) {
		Site site = regressionSite(context, SMALL, 1054594798, Direction.WEST, 5, 150);
		Crossed leader = site.bodies.stream().filter(b -> b.getUuid().equals(site.crew.leaderId())).findFirst().orElseThrow();
		Vec3d middle = Vec3d.of(site.middle);
		Vec3d start = middle.add(22.5, 0, 0.5), trail = middle.add(29.5, 0, 0.5);
		leader.refreshPositionAndAngles(start.x, start.y, start.z, 0, 0);
		Guest prey = survivor(site, trail);
		Guest witness = Guest.join(site.world, middle.add(32.5, 10, 2.5), GameMode.CREATIVE);
		double[] x = {trail.x}; long[] calmSince = {-1}, homeSince = {-1};
		Vec3d[] last = {start};
		when(context, site, 2420, tick -> {
			standAt(prey, trail);
			if (tick >= 200) { context.assertTrue(leader.getTarget() == prey.player(), "original never acquired the survivor"); }
			return leader.getTarget() == prey.player();
		}, tick -> {
			// The target moves at most 0.24 blocks/tick down the empty test lane, with a short lead.
			x[0] += Math.clamp(leader.getX() + 6.0 - x[0], 0.0, 0.24);
			standAt(prey, new Vec3d(x[0], trail.y, trail.z));
			context.assertTrue(leader.isAlive() && !leader.isRemoved(), "lost original during the outward chase");
			context.assertTrue(leader.getPos().distanceTo(last[0]) <= 2.0, "pursuer jumped to its outward position");
			last[0] = leader.getPos();
			if (tick >= 800) { context.assertTrue(leader.getX() >= middle.x + 48, "original never physically chased outside the 48-block marker; x=" + (leader.getX()-middle.x)); }
			if (leader.getX() < middle.x + 48 || leader.getTarget() != prey.player()) { return false; }
			// This controlled phase starts AFTER escape; subsequent target clearance must be the real target system's.
			Vec3d escaped = middle.add(148.5, 0, 0.5);
			standAt(prey, escaped);
			context.assertTrue(leader.distanceTo(prey.player()) >= 90.0, "invalid escape separation");
			return true;
		}, tick -> {
			context.assertTrue(site.world.getEntity(leader.getUuid()) == leader && leader.isAlive(), "the original vanished or folded before physical return");
			context.assertTrue(leader.getPos().distanceTo(last[0]) <= 2.0, "discontinuous homeward displacement from " + last[0] + " to " + leader.getPos());
			last[0] = leader.getPos();
			if (leader.getTarget() == null && calmSince[0] < 0) { calmSince[0] = tick; }
			boolean home = calmSince[0] >= 0 && depthOf(site, leader) > 0 && Math.abs(leader.getY()-middle.y) <= 8
					&& leader.getTarget() == null && leader.getCampActivity() != CampActivity.NONE;
			if (!home) { homeSince[0] = -1; } else if (homeSince[0] < 0) { homeSince[0] = tick; }
			if (tick == 2400) { context.assertTrue(homeSince[0] >= 0 && tick-homeSince[0] >= 19, "original did not spend 20 continuous ticks back inside with a routine; lost target at " + calmSince[0] + "; last=" + leader.getPos().subtract(middle) + "; activity=" + leader.getCampActivity()); }
			if (homeSince[0] < 0 || tick-homeSince[0] < 19) { return false; }
			prey.leave(); witness.leave(); return true;
		});
	}

	/** A pending HOME order must also be established when a real chase ends just outside the walls, before the
	 * old distance-based catch-up predicate would have considered the resident absent from camp. The player
	 * is deliberately staged clear of detection to isolate recovery; only the resident's own movement counts. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_near_observed_return", tickLimit = 3950, required = true)
	public void originalsThatPursuedJustBeyondTheRearWallActuallyComeBackInside(TestContext context) {
		Site site = regressionSite(context, SMALL, 1054594798, Direction.WEST, 5, 130);
		Vec3d middle = Vec3d.of(site.middle);
		CampPlan.Column yard = openYard(site).getFirst();
		Vec3d inside = Vec3d.ofBottomCenter(at(site, new BlockPos(yard.x(), 0, yard.z())));
		Vec3d rear = middle.add(site.camp.reach()+8.5, 0, 0.5);
		Guest prey = survivor(site, inside);
		Guest witness = Guest.join(site.world, middle.add(24.5, 10, 2.5), GameMode.CREATIVE);
		Set<UUID> firstInside = new HashSet<>(), nearPursuers = new HashSet<>(), returned = new HashSet<>();
		Map<UUID,Vec3d> last = new HashMap<>();
		Map<UUID,Long> firstCalm = new HashMap<>(), routineSince = new HashMap<>();
		Map<UUID,Long> firstReentry = new HashMap<>(), firstRoutine = new HashMap<>(), longestRoutine = new HashMap<>();
		CrossedNomad.LOGGER.info("[NearReturn] fixture middle={} reach={} timeOfDay={} insidePrey={} rearPrey={}",
				site.middle, site.camp.reach(), site.world.getTimeOfDay(), inside.subtract(middle), rear.subtract(middle));
		when(context, site, 2420, tick -> {
			standAt(prey, inside);
			if (tick < 600) { return false; }
			for (Crossed body : site.bodies) {
				context.assertTrue(body.isAlive() && !body.isRemoved(), "lost original during inside pursuit");
				if (body.getTarget() == prey.player() && depthOf(site, body) > 0) {
					firstInside.add(body.getUuid());
				}
			}
			context.assertTrue(!firstInside.isEmpty(), "no original acquired a survivor inside");
			return true;
		}, tick -> {
			standAt(prey, rear);
			for (Crossed body : site.bodies) {
				double radius = Math.hypot(body.getX()-middle.x, body.getZ()-middle.z);
				context.assertTrue(body.isAlive() && !body.isRemoved(), "lost original during rear chase");
				if (firstInside.contains(body.getUuid()) && body.getTarget() == prey.player() && depthOf(site, body) == 0
						&& radius > site.camp.reach()+1 && radius <= site.camp.reach()+14.0) {
					nearPursuers.add(body.getUuid()); last.put(body.getUuid(), body.getPos());
				}
			}
			if (tick >= 800) { context.assertTrue(!nearPursuers.isEmpty(), "no original physically pursued outside within the near exterior band"); }
			if (nearPursuers.isEmpty()) { return false; }
			Vec3d escaped = middle.add(128.5, 0, 0.5);
			standAt(prey, escaped);
			for (Crossed body : site.bodies) {
				if (nearPursuers.contains(body.getUuid())) {
					context.assertTrue(body.distanceTo(prey.player()) >= 90.0, "invalid controlled escape separation");
					CrossedNomad.LOGGER.info("[NearReturn] escape at rear tick={} {}", tick, returnObservation(site,body));
				}
			}
			return true;
		}, tick -> {
			for (Crossed body : site.bodies) {
				UUID id = body.getUuid();
				if (!nearPursuers.contains(id)) { continue; }
				context.assertTrue(site.world.getEntity(id) == body && body.isAlive(), "original vanished or folded before a real return: " + id);
				Vec3d before = last.put(id, body.getPos());
				context.assertTrue(before.distanceTo(body.getPos()) <= 2.0, "discontinuous return of " + id);
				if (body.getTarget() == null) { firstCalm.putIfAbsent(id, tick); }
				boolean reentered = depthOf(site, body) > 0 && Math.abs(body.getY()-middle.y) < 4.0;
				if (reentered && firstReentry.putIfAbsent(id, tick) == null) {
					CrossedNomad.LOGGER.info("[NearReturn] first actual inside at {} {}", tick, returnObservation(site,body));
				}
				boolean routine = firstCalm.containsKey(id) && body.getTarget() == null && reentered && body.getCampActivity() != CampActivity.NONE;
				if (routine) {
					firstRoutine.putIfAbsent(id, tick);
					long since = routineSince.computeIfAbsent(id, unused -> tick);
					longestRoutine.merge(id, tick-since+1, Math::max);
					if (tick-since >= 19) { returned.add(id); }
				} else { routineSince.remove(id); }
				if (tick == 1 || tick % 200 == 0) {
					CrossedNomad.LOGGER.info("[NearReturn] recovery tick={} {}", tick, returnObservation(site,body));
				}
			}
			if (tick == 2400) {
				context.assertTrue(returned.containsAll(nearPursuers), "near-exterior originals never physically came back to a routine: " + nearPursuers
						+ "; returned=" + returned + "; calm=" + firstCalm + "; reentered=" + firstReentry + "; firstRoutine=" + firstRoutine
						+ "; longestRoutine=" + longestRoutine + "; final=" + site.bodies.stream().filter(b -> nearPursuers.contains(b.getUuid())).map(b -> returnObservation(site,b)).toList());
			}
			if (!returned.containsAll(nearPursuers)) { return false; }
			CrossedNomad.LOGGER.info("[NearReturn] {} original near-exterior pursuers physically returned, first target-clear at {}, reentered at {}, first routine at {}, longestRoutine={}",
					returned.size(), firstCalm, firstReentry, firstRoutine, longestRoutine);
			prey.leave(); witness.leave(); return true;
		});
	}

	/** Seen after a chase: up on the edge of a bench, with the middle beside it, one of them never went anywhere again. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "tiers2_bench_edge", tickLimit = 700, required = true)
	public void whoeverStandsOnTheEdgeOfABenchWalksOn(TestContext context) {
		Site site = regressionSite(context, SMALL, 1054594798, Direction.WEST, 5, 130);
		Vec3d edge = Vec3d.of(site.middle).add(-0.16444003582000732D, 0.5625D, 7.913052074611187D);
		Guest witness = Guest.join(site.world, Vec3d.of(site.middle).add(24.5D, 10.0D, 2.5D), GameMode.CREATIVE);
		Crossed body = site.bodies.getFirst();
		when(context, site, 660, tick -> {
			if (tick < 40) { return false; }
			body.getCampRole().stop();
			body.setVelocity(Vec3d.ZERO);
			body.refreshPositionAndAngles(edge.x, edge.y, edge.z, 0.0F, 0.0F);
			for (BlockPos pos : BlockPos.iterate(BlockPos.ofFloored(edge).add(-1, 0, -1), BlockPos.ofFloored(edge).add(1, 0, 1))) {
				CrossedNomad.LOGGER.info("[BenchEdge] {} {}", pos.subtract(site.middle).toShortString(), site.world.getBlockState(pos));
			}
			return true;
		}, tick -> {
			double gone = body.getPos().distanceTo(edge);
			if (tick <= 24 || tick % 50 == 0) {
				BlockPos roam = body.getRoamDestination();
				var path = body.getNavigation().getCurrentPath();
				var fresh = roam == null ? null : com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(body, roam, 0);
				CrossedNomad.LOGGER.info("[BenchEdge] {} gone {} velocity {} yaw {} command {} live {} fresh {} safe {} {}", tick, gone, body.getVelocity(), body.getYaw(), body.getMoveControl().isMoving(),
						path == null ? null : path.getCurrentNodeIndex() + "/" + path.getLength() + " " + nodes(site, path), fresh == null ? null : fresh.reachesTarget() + " " + nodes(site, fresh),
						fresh != null && com.branrod.crossednomad.util.CrossedNavigationHelper.isEntireTerrainSafePath(body, fresh, body.getMaximumPlannedDrop()), returnObservation(site, body));
			}
			if (gone > 1.5D) { witness.leave(); return true; }
			if (tick >= 600) { witness.leave(); }
			context.assertTrue(tick < 600, "still on the edge of the bench, " + gone + " away: " + returnObservation(site, body));
			return false;
		});
	}

	private static String nodes(Site site, net.minecraft.entity.ai.pathing.Path path) {
		StringBuilder all = new StringBuilder();
		for (int i = 0; i < Math.min(5, path.getLength()); i++) { all.append(path.getNodePos(i).subtract(site.middle).toShortString()).append("; "); }
		return all.toString();
	}

	private static String returnObservation(Site site, Crossed body) {
		var role = body.getCampRole();
		Vec3d local = site.camp.onPlan(body.getX(), body.getZ());
		BlockPos feet = body.getBlockPos();
		return "original=" + body.getUuid() + " tier=" + body.getArchetype() + " relative=" + body.getPos().subtract(Vec3d.of(site.middle))
				+ " plan=" + local + " depth=" + depthOf(site,body) + " hp=" + body.getHealth()
				+ " target=" + (body.getTarget() == null ? "none" : body.getTarget().getUuid())
				+ " roam=" + body.getRoamDestination() + " navIdle=" + body.getNavigation().isIdle()
				+ " routine=" + body.getCampActivity() + " roleActivity=" + role.activity() + " business=" + site.director.campBusiness(body)
				+ " homeward=" + role.homewardOrdered() + " resident=" + role.resident()
				+ " rising=" + role.rising() + " steppingOut=" + role.steppingOut() + " settled=" + role.settled()
				+ " standing=" + site.world.getBlockState(feet) + " ground=" + site.world.getBlockState(feet.down())
				+ " objective=" + site.crew.objective() + " timeOfDay=" + site.world.getTimeOfDay() + " terrain=" + body.getTerrainDebugSummary();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_facings", tickLimit = 400, required = true)
	public void everyFacingStandsAndHolds(TestContext context) {
		List<String> faults = new ArrayList<>();
		for (String design : List.of(LARGE, SMALL)) {
			for (Direction facing : Direction.Type.HORIZONTAL) {
				Site site = stand(context, design, 90 + 7 * facing.getHorizontal(), facing, 1);
				String which = design + " " + facing + ": ";
				missing(site).stream().limit(3).forEach(fault -> faults.add(which + fault));
				for (CampPlan.Step step : site.camp.plan.steps()) {
					for (BuildPiece piece : step.pieces()) {
						for (BuildPiece.Cell cell : piece.cells(facing)) {
							BlockState there = site.world.getBlockState(at(site, cell.at()));
							if (!there.canPlaceAt(site.world, at(site, cell.at())) && !(there.getBlock() instanceof BedBlock)) { faults.add(which + "nothing holds " + there + " at " + cell.at().toShortString()); }
						}
					}
				}
				int[] count = {0, 0};
				List<BlockPos> all = new ArrayList<>();
				each(site, 0, 13, pos -> { if (!site.world.getBlockState(pos).isAir()) { all.add(pos.toImmutable()); } });
				for (BlockPos pos : all) {
					site.world.updateNeighbors(pos, site.world.getBlockState(pos).getBlock());
					site.world.getBlockState(pos).updateNeighbors(site.world, pos, Block.NOTIFY_ALL);
				}
				each(site, 0, 13, pos -> { if (!site.world.getBlockState(pos).isAir()) { count[1]++; } });
				if (all.size() != count[1]) { faults.add(which + (all.size() - count[1]) + " blocks fell off"); }
				BlockPos sign = at(site, site.camp.blueprint().sign().corner());
				if (BaseMarkings.get(site.world, sign).isEmpty() || BaseMarkings.get(site.world, sign.up()).isEmpty()) { faults.add(which + "nobody has signed it"); }
				clear(site);
			}
		}
		context.assertTrue(faults.isEmpty(), faults.size() + ": " + faults.stream().limit(8).toList());
		context.complete();
	}

	/** Hollows, a rise to one side and some trees: what is to stand on it does, and one gets in from everywhere. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_uneven", tickLimit = 1600, required = true)
	public void itStandsOnUnevenGround(TestContext context) {
		Site site = land(context, 6, Direction.WEST);
		for (int dx = -OUT; dx <= OUT; dx++) {
			for (int dz = -OUT; dz <= OUT; dz++) {
				int height = (int) Math.round(1.6D * Math.sin(dx / 7.0D) + 1.4D * Math.cos(dz / 9.0D + dx / 23.0D));
				BlockPos.Mutable pos = new BlockPos.Mutable();
				for (int y = -6; y < height; y++) { site.world.setBlockState(pos.set(site.middle.getX() + dx, site.middle.getY() + y, site.middle.getZ() + dz), y + 1 == height ? Blocks.GRASS_BLOCK.getDefaultState() : Blocks.DIRT.getDefaultState(), 18); }
				for (int y = height; y < 0; y++) { site.world.setBlockState(pos.set(site.middle.getX() + dx, site.middle.getY() + y, site.middle.getZ() + dz), Blocks.AIR.getDefaultState(), 18); }
			}
		}
		for (int[] tree : new int[][] {{-9, 4}, {6, -7}, {12, 11}}) {
			int foot = (int) Math.round(1.6D * Math.sin(tree[0] / 7.0D) + 1.4D * Math.cos(tree[1] / 9.0D + tree[0] / 23.0D));
			for (int up = 0; up < 5; up++) { site.world.setBlockState(site.middle.add(tree[0], foot + up, tree[1]), Blocks.OAK_LOG.getDefaultState(), 18); }
		}
		for (Crossed body : site.bodies) { body.discard(); }
		BlockPos found = CampSite.find(site.world, site.middle.getX(), site.middle.getZ(), 0, Structures.get(LARGE).reach());
		if (found == null) { clear(site); }
		context.assertTrue(found != null, "gentle hills are no obstacle");
		clearBodies(site);
		PopulationCamp camp = site.camp;
		camp.plan = CampPlan.whole(LARGE, 17);
		camp.work = camp.plan.total();
		site.director.camps.found(camp, site.crew, new CampSite.Place(found, site.gate), CampPlan.Shape.OPEN);
		List<String> missing = new ArrayList<>();
		for (CampPlan.Step step : camp.plan.steps()) {
			for (BuildPiece piece : step.pieces()) {
				for (BuildPiece.Cell cell : piece.cells(site.gate)) { if (!site.world.getBlockState(found.add(CampLayout.turn(cell.at(), site.gate))).isOf(cell.state().getBlock())) { missing.add(cell.state().getBlock() + " at " + cell.at().toShortString()); } }
			}
		}
		if (!missing.isEmpty()) { clear(site); }
		context.assertTrue(missing.isEmpty(), missing.size() + " blocks are not there: " + missing.stream().limit(5).toList());
		enter(context, site, found, 6);
	}

	private static void clearBodies(Site site) { site.bodies.clear(); }

	/** Not yet the others: the ladder of the tower in raider_camp is in the way, and one can step onto a railing in both encampments. */
	private static final List<String> OPEN_GROUND = List.of(LARGE, SMALL, "hillside_hideout");

	/**
	 * A walk is thrown away as a whole if one block of it is no place to stand on, and whoever has one on the shortest way does
	 * not go at all. So wherever vanilla would lead a walk on the ground, around the camp and inside of it, there has to be
	 * room for a body. A ladder has none, so it stands where no way leads past.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_open", tickLimit = 400, required = true)
	public void whereverTheShortestWayGoesOneCanWalk(TestContext context) {
		Map<String, Integer> faults = new java.util.TreeMap<>();
		for (String design : OPEN_GROUND) {
			for (int seed = 0; seed < 24; seed++) {
				Site site = StructureGameTests.stand(context, design, seed * 31 + 5, Direction.fromHorizontal(seed), 1);
				Crossed walker = site.bodies.get(0);
				int reach = site.camp.reach() + 3;
				java.util.Set<BlockPos> been = new java.util.HashSet<>();
				java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>(List.of(at(site, BlockPos.ofFloored(site.camp.blueprint().fronts().get(0)))));
				while (!open.isEmpty()) {
					BlockPos from = open.poll();
					for (Direction side : Direction.Type.HORIZONTAL) {
						for (int up = -1; up <= 1; up++) {
							BlockPos feet = from.offset(side).up(up);
							if (feet.getY() > site.middle.getY() + 1) { continue; }
							if (Math.hypot(feet.getX() - site.middle.getX(), feet.getZ() - site.middle.getZ()) > reach || !leads(walker, feet) || !been.add(feet)) { continue; }
							open.add(feet);
							if (com.branrod.crossednomad.util.CrossedNavigationHelper.isValidGroundPos(site.world, feet)) { continue; }
							// Whoever climbs goes there on purpose. It must not lie between two places one can walk to.
							if (site.world.getBlockState(feet).isOf(Blocks.LADDER) && Direction.Type.HORIZONTAL.stream().filter(next -> leads(walker, feet.offset(next)) || leads(walker, feet.up().offset(next))).count() <= 1L) { continue; }
							faults.merge(design + ": " + name(site, feet) + " under " + name(site, feet.up()) + " on " + name(site, feet.down()) + " at " + (feet.getY() - site.middle.getY()), 1, Integer::sum);
						}
					}
				}
				site.clear();
			}
		}
		context.assertTrue(faults.isEmpty(), "" + faults);
		context.complete();
	}

	/** From wherever they stand the shortest way to the next gate, and out of the last one, is one they may go as a whole. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_ways", tickLimit = 400, required = true)
	public void fromEverywhereThereIsAWayToTheNextGate(TestContext context) {
		List<String> faults = new ArrayList<>();
		for (String design : List.of(LARGE, SMALL)) {
			for (int seed = 0; seed < 24; seed++) { ways(context, design, seed * 31 + 12, faults); }
		}
		context.assertTrue(faults.isEmpty(), faults.size() + ": " + faults.stream().limit(6).toList());
		context.complete();
	}

	private static void ways(TestContext context, String design, int seed, List<String> faults) {
		Site site = stand(context, design, seed, Direction.fromHorizontal(seed), 1);
		Crossed walker = site.bodies.get(0);
		Blueprint print = site.camp.blueprint();
		for (CampPlan.Column from : print.yard()) {
			if (Math.floorMod(from.x() + 2 * from.z(), 5) != 0 || print.expected(new BlockPos(from.x(), 0, from.z())) != null || print.expected(new BlockPos(from.x(), 1, from.z())) != null) { continue; }
			walker.refreshPositionAndAngles(at(site, new BlockPos(from.x(), 0, from.z())), 0.0F, 0.0F);
			walker.setOnGround(true);
			Vec3d gate = print.depth(from.x() + 0.5D, from.z() + 0.5D) == 2 ? print.ways().get(1) : print.fronts().get(0);
			BlockPos to = at(site, BlockPos.ofFloored(gate));
			var path = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(walker, to, 0);
			// Too far for one search is for the next stretch to solve. What there is of it has to be fit to walk.
			if (path == null) { faults.add(design + " " + seed + ": none from " + from); }
			for (int i = 0; path != null && i < path.getLength(); i++) {
				BlockPos node = path.getNodePos(i);
				if (com.branrod.crossednomad.util.CrossedNavigationHelper.isValidGroundPos(site.world, node)) { continue; }
				faults.add(design + " " + seed + ": " + name(site, node) + " under " + name(site, node.up()) + " on " + name(site, node.down()) + " at " + (node.getY() - site.middle.getY()) + " on the way from " + from);
				break;
			}
		}
		site.clear();
	}

	private static String name(Site site, BlockPos pos) { return net.minecraft.registry.Registries.BLOCK.getId(site.world.getBlockState(pos).getBlock()).getPath(); }

	private static boolean leads(Crossed walker, BlockPos feet) {
		return net.minecraft.entity.ai.pathing.LandPathNodeMaker.getLandNodeType(walker, feet.toImmutable()) == net.minecraft.entity.ai.pathing.PathNodeType.WALKABLE;
	}

	// ---------------------------------------------------------------- in and out

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_entry_south", tickLimit = 1600, required = true)
	public void aSurvivorInsideIsReachedFromAllSidesSouth(TestContext context) { entry(context, LARGE, Direction.SOUTH, 3); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_entry_west", tickLimit = 1600, required = true)
	public void aSurvivorInsideIsReachedFromAllSidesWest(TestContext context) { entry(context, SMALL, Direction.WEST, 14); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_entry_north", tickLimit = 1600, required = true)
	public void aSurvivorInsideIsReachedFromAllSidesNorth(TestContext context) { entry(context, LARGE, Direction.NORTH, 25); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_entry_east", tickLimit = 1600, required = true)
	public void aSurvivorInsideIsReachedFromAllSidesEast(TestContext context) { entry(context, SMALL, Direction.EAST, 36); }

	private static void entry(TestContext context, String design, Direction facing, int seed) {
		Site site = stand(context, design, seed, facing, 6);
		enter(context, site, site.middle, 0);
	}

	/** All around it, and somebody they are after by the fire. Then the other way: they are inside, and the survivor is out in front of the gate. */
	private static void enter(TestContext context, Site site, BlockPos middle, int fresh) {
		site.world.setTimeOfDay(1000L);
		Blueprint print = site.camp.blueprint();
		for (int i = 0; i < fresh; i++) {
			PopulationMember member = site.crew.members().get(i);
			site.bodies.add(site.director.embody(site.crew, member, middle.up(6)));
		}
		for (int i = 0; i < site.bodies.size(); i++) {
			Vec3d plan = print.around(Math.toRadians(60.0D * i + 25.0D));
			Vec3d there = Vec3d.of(middle).add(CampLayout.turn(plan.x, 0.0D, plan.z, site.gate));
			int x = MathHelper.floor(there.x);
			int z = MathHelper.floor(there.z);
			site.bodies.get(i).refreshPositionAndAngles(new BlockPos(x, site.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z), 0.0F, 0.0F);
			// With a crossbow they would rather shoot in through the gate.
			site.bodies.get(i).equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		}
		CampPlan.Column near = openYard(site).get(0);
		Vec3d prey = Vec3d.of(middle).add(CampLayout.turn(near.x() + 0.5D, 0.0D, near.z() + 0.5D, site.gate));
		Vec3d front = Vec3d.of(middle).add(CampLayout.turn(print.fronts().get(0).x, 0.0D, print.fronts().get(0).z + 3.0D, site.gate));
		Guest guest = Guest.join(site.world, prey, GameMode.SURVIVAL);
		guest.player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 6000, 4));
		Map<UUID, Long> in = new HashMap<>();
		Map<UUID, Long> out = new HashMap<>();
		when(context, site, 760L, tick -> {
			guest.player().refreshPositionAndAngles(prey.x, prey.y, prey.z, 0.0F, 0.0F);
			return pursue(site, guest, prey, in, tick);
		}, tick -> {
			// Out in front of the outer gate, all at once.
			int ground = site.world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, MathHelper.floor(front.x), MathHelper.floor(front.z));
			Vec3d there = new Vec3d(front.x, ground, front.z);
			guest.player().refreshPositionAndAngles(there.x, there.y, there.z, 0.0F, 0.0F);
			if (!pursue(site, guest, there, out, tick)) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] {} {} in after {}, out after {}", site.camp.plan.design(), site.gate, in.values(), out.values());
			guest.leave();
			return true;
		});
	}

	private static boolean pursue(Site site, Guest guest, Vec3d prey, Map<UUID, Long> arrived, long tick) {
		if (tick % 40 == 5) { site.bodies.forEach(body -> { if (body.getTarget() == null) { body.setTarget(guest.player()); } }); }
		for (Crossed body : site.bodies) { if (body.squaredDistanceTo(prey) < 9.0D) { arrived.putIfAbsent(body.getUuid(), tick); } }
		return arrived.size() == site.bodies.size();
	}

	/** Set down behind it with something to carry, they walk around and in through both gates, and are one group again. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_home", tickLimit = 2600, required = true)
	public void aPartyComesHomeThroughTheGate(TestContext context) {
		Site site = stand(context, LARGE, 11, Direction.SOUTH, 6);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		PopulationGroup[] party = {null};
		when(context, site, 2400L, tick -> {
			if (tick < 5) { return false; }
			party[0] = sent(context, site);
			int i = 0;
			for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { body.refreshPositionAndAngles(at(site, new BlockPos(-4 + 4 * i++, 0, -26)), 0.0F, 0.0F); } }
			return true;
		}, tick -> {
			for (Crossed body : site.bodies) { context.assertTrue(site.bodies.size() == 6 && body.isAlive() && !body.isRemoved(), "everybody is still there"); }
			if (site.state.group(party[0].id()) != null) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] a party of three is home after {} ticks", tick);
			context.assertTrue(site.crew.size() == 6, "all six are together again");
			watcher.leave();
			return true;
		});
	}

	/** The yard is no circle: its corners are farther out than its walls, and whoever stands there is at home all the same. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_corner", tickLimit = 400, required = true)
	public void whoeverStandsInACornerIsHome(TestContext context) {
		Site site = stand(context, LARGE, 11, Direction.SOUTH, 6);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		List<CampPlan.Column> open = openYard(site).stream().sorted(java.util.Comparator.comparingDouble(at -> -Math.hypot(at.x() + 0.5D, at.z() + 0.5D))).toList();
		PopulationGroup[] party = {null};
		when(context, site, 300L, tick -> {
			if (tick < 5) { return false; }
			party[0] = sent(context, site);
			return true;
		}, tick -> {
			int i = 0;
			for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { body.refreshPositionAndAngles(at(site, new BlockPos(open.get(i % 2).x(), 0, open.get(i++ % 2).z())), 0.0F, 0.0F); } }
			if (tick == 1) { context.assertTrue(Math.hypot(open.get(1).x(), open.get(1).z()) > site.camp.reach() - 3.5D, "far out: " + open.subList(0, 2)); }
			if (site.state.group(party[0].id()) != null) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] in the corner {} they count as home after {} ticks", open.get(0), tick);
			watcher.leave();
			return true;
		});
	}

	private static PopulationGroup sent(TestContext context, Site site) {
		PopulationGroup party = site.director.engine().sendParty(site.crew, site.camp, 3);
		context.assertTrue(party != null && party.size() == 3, "three of them go");
		party.assign(GroupObjective.HAUL, site.camp.x, site.camp.z, 1_000_000L);
		return party;
	}

	// ---------------------------------------------------------------- what there is to do

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_places", tickLimit = 12000, required = true)
	public void everyKindOfPlaceIsUsedLarge(TestContext context) { places(context, LARGE, 5, Direction.SOUTH); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_places_small", tickLimit = 12000, required = true)
	public void everyKindOfPlaceIsUsedSmall(TestContext context) { places(context, SMALL, 4, Direction.EAST); }

	/** Beds upstairs, in the house and under the old roof, seats, crates, board, wall and both lookouts: the way there is walked, and whoever has been there gets away again. */
	private static void places(TestContext context, String design, int seed, Direction facing) {
		Site site = stand(context, design, seed, facing, 2);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		Crossed leader = site.bodies.stream().filter(body -> body.getUuid().equals(site.crew.leaderId())).findFirst().orElseThrow();
		Crossed other = site.bodies.stream().filter(body -> body != leader).findFirst().orElseThrow();
		site.world.setTimeOfDay(6000L);
		Map<String, Predicate<Crossed>> wanted = new LinkedHashMap<>();
		wanted.put("the bed in the hall", body -> body.getCampActivity() == CampActivity.SLEEP && in(site, body, Part.HALL));
		wanted.put("the seat in the hall", body -> body.getCampPosture() == CampPosture.SEAT && in(site, body, Part.HALL));
		wanted.put("the plans in the hall", body -> body.getCampActivity() == CampActivity.PLAN && in(site, body, Part.HALL));
		wanted.put("a bed in the house", body -> body.getCampActivity() == CampActivity.SLEEP && in(site, body, Part.QUARTERS));
		wanted.put("a bed under the old roof", body -> body.getCampActivity() == CampActivity.SLEEP && in(site, body, Part.SHELTER));
		wanted.put("the crates", body -> body.getCampActivity() == CampActivity.STASH && in(site, body, Part.STORES));
		wanted.put("the wall", body -> body.getCampActivity() == CampActivity.WATCH && body.getY() > site.middle.getY() + 1.9D);
		wanted.put("the tower", body -> body.getCampActivity() == CampActivity.LOOKOUT && in(site, body, Part.TOWER));
		if (!site.camp.blueprint().steps(Part.WATCH).isEmpty()) { wanted.put("the other lookout", body -> body.getCampActivity() == CampActivity.LOOKOUT && in(site, body, Part.WATCH)); }
		CampActivity[] tries = {CampActivity.SLEEP, CampActivity.SIT, CampActivity.PLAN, CampActivity.SLEEP, CampActivity.SLEEP, CampActivity.STASH, CampActivity.WATCH, CampActivity.LOOKOUT, CampActivity.LOOKOUT};
		List<String> names = List.copyOf(wanted.keySet());
		int[] next = {0};
		long[] sent = {-600L};
		double[] intruded = {0.0D};
		when(context, site, 11500L, tick -> {
			if (in(site, other, Part.HALL) && (other.getCampActivity() == CampActivity.SLEEP || other.getCampPosture() == CampPosture.SEAT)) { intruded[0]++; }
			String name = names.get(next[0]);
			// The leader for the hall, somebody else for whatever is everybody's.
			Crossed body = next[0] < 3 ? leader : other;
			boolean up = tries[next[0]] == CampActivity.LOOKOUT;
			// Nobody goes up where somebody else is, so with both of them up there each has a lookout, whichever it is.
			if (up && tick % 200 == 0 && !leader.getCampRole().aloft() && !leader.getCampRole().rising() && !site.director.campBusiness(leader).startsWith("LOOKOUT")) { site.director.camps.send(site.camp, leader, CampActivity.LOOKOUT); }
			if (body.getCampRole().settled() && wanted.get(name).test(body) || up && leader.getCampRole().settled() && wanted.get(name).test(leader)) {
				CrossedNomad.LOGGER.info("[Stronghold] {} {} is used at {}", design, name, tick);
				sent[0] = tick - 21L;
				return ++next[0] == names.size();
			}
			// Settled somewhere else, or on the way for longer than any way takes: once more.
			boolean elsewhere = body.getCampRole().settled() && body.getCampActivity() != CampActivity.CLIMB;
			if (body.getCampRole().aloft()) {
				if (elsewhere && !body.getCampRole().climbing()) { body.getCampRole().finish(); }
			} else if (!body.getCampRole().rising() && (tick - sent[0] > 500L || tick - sent[0] > 20L && (elsewhere || site.director.campBusiness(body).equals("nothing")))) {
				sent[0] = tick;
				site.director.camps.send(site.camp, body, tries[next[0]]);
			}
			context.assertTrue(tick < 11000L, "nobody ever used " + name);
			return false;
		}, tick -> {
			if (tick == 1) { site.bodies.forEach(body -> body.getCampRole().finish()); }
			if (tick < 260 || site.bodies.stream().anyMatch(body -> body.getCampRole().aloft())) { return false; }
			context.assertTrue(intruded[0] == 0.0D, "somebody else was in the leader's place");
			watcher.leave();
			return true;
		});
	}

	/** At a place that belongs to this part. */
	private static boolean in(Site site, Crossed body, Part part) {
		Vec3d here = site.camp.onPlan(body.getX(), body.getZ());
		for (ActivitySpot spot : site.camp.blueprint().spots()) { if (spot.part() == part && Math.hypot(spot.x() - here.x, spot.z() - here.z) < 0.3D && Math.abs(spot.y() - (body.getY() - site.middle.getY())) < 0.4D) { return true; } }
		return false;
	}

	/** By night somebody mostly keeps watch, never everybody, and it is not always the same one. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_guard", tickLimit = 5200, required = true)
	public void somebodyMostlyKeepsWatch(TestContext context) {
		Site site = stand(context, LARGE, 8, Direction.NORTH, 9);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		site.world.setTimeOfDay(14000L);
		int[] looks = {0, 0, 0};
		java.util.Set<UUID> who = new java.util.HashSet<>();
		java.util.Set<CampActivity> seen = java.util.EnumSet.noneOf(CampActivity.class);
		long[] spent = {0L, 0L};
		when(context, site, 5000L, tick -> {
			if (tick < 600) { return false; }
			if (tick % 20 == 0) {
				int guards = 0;
				for (Crossed body : site.bodies) {
					CampActivity activity = body.getCampActivity();
					seen.add(activity);
					if (activity == CampActivity.WATCH || activity == CampActivity.LOOKOUT || activity == CampActivity.PATROL || activity == CampActivity.CLIMB) {
						guards++;
						who.add(body.getUuid());
					}
				}
				looks[0]++;
				looks[1] += guards;
				if (guards > 0) { looks[2]++; }
				long start = System.nanoTime();
				site.director.camps.live(site.crew, site.camp, site.bodies, tick);
				spent[0] += System.nanoTime() - start;
				spent[1] = Math.max(spent[1], System.nanoTime() - start);
			}
			if (tick < 4800) { return false; }
			double average = looks[1] / (double) looks[0];
			CrossedNomad.LOGGER.info("[Stronghold] on guard by night: {} of 9 on average, somebody in {} of {} looks, {} of them took a turn, seen {}, one look at everybody takes {} us, at most {}", average, looks[2], looks[0], who.size(), seen, spent[0] / looks[0] / 1000L, spent[1] / 1000L);
			context.assertTrue(looks[2] > 0.8D * looks[0], "mostly somebody: " + looks[2] + " of " + looks[0]);
			context.assertTrue(average > 1.2D && average < 5.5D, "some of them and not all: " + average);
			context.assertTrue(who.size() >= 4, "they take turns: " + who.size());
			context.assertTrue(seen.size() >= 7, "and the others live there: " + seen);
			watcher.leave();
			return true;
		});
	}

	// ---------------------------------------------------------------- building it, and what becomes of it

	/** One phase after another by hand, every block of it, with a save and a reload in the middle. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_phases", tickLimit = 26000, required = true)
	public void theyBuildAllOfItByHand(TestContext context) {
		Site site = land(context, 9, Direction.SOUTH);
		site.camp.plan = Settlement.STRONGHOLD.kind().home(4, 9, CrossedArchetype.NAMED_CREW);
		context.assertTrue(site.camp.plan.design().equals(LARGE), "nine of them build the large one");
		site.director.engine().economy().receive(site.crew, 90.0D, 60.0D, Flow.BROUGHT);
		site.director.camps.found(site.camp, site.crew, new CampSite.Place(site.middle, Direction.SOUTH), CampPlan.Shape.OPEN);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(24, 16, 0)), GameMode.CREATIVE);
		long clock = site.world.getTimeOfDay();
		site.world.setTimeOfDay(500L);
		List<Part> order = site.camp.plan.steps().stream().map(CampPlan.Step::part).distinct().toList();
		Map<Part, Long> done = new LinkedHashMap<>();
		List<String> faults = new ArrayList<>();
		boolean[] reloaded = {false};
		when(context, site, 25500L, tick -> {
			// They are not to lose a night's work to a bad mood; how they sleep is another test.
			if (tick % 6000 == 0) { site.world.setTimeOfDay(500L); }
			if (tick % 20 != 0) { return false; }
			boolean before = true;
			for (Part part : order) {
				if (!before && site.camp.started(part) && faults.size() < 3) { faults.add(part + " was begun at " + tick + " before what comes first was done"); }
				if (site.camp.has(part)) { done.putIfAbsent(part, tick); }
				before &= site.camp.has(part);
			}
			if (!reloaded[0] && site.camp.has(Part.FENCE) && !site.camp.begun.isEmpty()) {
				reloaded[0] = true;
				PopulationCamp again = PopulationCamp.fromNbt(site.camp.writeNbt());
				if (!again.placed.equals(site.camp.placed) || !again.begun.equals(site.camp.begun) || !again.plan.steps().equals(site.camp.plan.steps())) { faults.add("not the same after saving"); }
				site.state.camps.remove(site.camp);
				site.state.camps.add(again);
				site.camp = again;
			}
			if (done.size() < order.size()) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] built by nine in {}, supplies left {}", done, site.camp.supplies);
			faults.addAll(missing(site).stream().limit(5).toList());
			context.assertTrue(reloaded[0], "never saved in the middle");
			context.assertTrue(faults.isEmpty(), "" + faults);
			watcher.leave();
			return true;
		});
	}

	/** A player takes an axe to the bed in the hall, a ladder, the steps to the wall and the gate. Life goes on without them, and nothing comes back. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_broken", tickLimit = 2600, required = true)
	public void whatIsBrokenStaysBrokenAndLifeGoesOn(TestContext context) {
		Site site = stand(context, LARGE, 12, Direction.EAST, 7);
		site.world.setTimeOfDay(3000L);
		Guest guest = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		List<BlockPos> broken = new ArrayList<>();
		for (CampPlan.Step step : site.camp.plan.steps()) {
			for (BuildPiece piece : step.pieces()) {
				String id = piece.cells(site.gate).get(0).state().getBlock().toString();
				if (id.contains("cot") && step.part() == Part.HALL || id.contains("ladder") && step.part() == Part.TOWER || id.contains("stairs") && step.part() == Part.RAMPART || step.part() == Part.QUARTERS && broken.size() < 40) { broken.add(at(site, piece.at())); }
			}
		}
		java.util.Set<CampActivity> seen = java.util.EnumSet.noneOf(CampActivity.class);
		int[] idle = {0, 0};
		when(context, site, 2500L, tick -> {
			if (tick == 40) { broken.forEach(pos -> guest.player().interactionManager.tryBreakBlock(pos)); }
			if (tick == 41) { context.assertTrue(broken.size() > 10 && broken.stream().allMatch(pos -> site.world.getBlockState(pos).isAir()), "a player can take it down"); }
			if (tick > 400 && tick % 20 == 0) {
				for (Crossed body : site.bodies) {
					seen.add(body.getCampActivity());
					idle[0]++;
					if (site.director.campBusiness(body).equals("nothing")) {
						idle[1]++;
						if (tick % 400 == 0) { CrossedNomad.LOGGER.info("[Stronghold] idle at {} {}: alarmed {} disturbed {} stepping {} target {} dest {} free {}", tick, site.camp.onPlan(body.getX(), body.getZ()).add(0.0D, body.getY() - site.middle.getY(), 0.0D), body.getCampRole().alarmed(), body.getCampRole().disturbed(), body.getCampRole().steppingOut(), body.getTarget(), body.getRoamDestination(), site.director.camps.free(body)); }
					}
				}
			}
			if (tick < 2400) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] {} blocks broken, afterwards {}, {} of {} looks with nothing to do", broken.size(), seen, idle[1], idle[0]);
			context.assertTrue(broken.stream().allMatch(pos -> site.world.getBlockState(pos).isAir()), "nobody puts it back");
			context.assertTrue(site.bodies.stream().allMatch(Crossed::isAlive) && seen.size() >= 6 && idle[1] < idle[0] / 4, "they go on: " + seen);
			guest.leave();
			return true;
		});
	}

	/** On ground without room for it they settle for the small one, and then for a camp like anybody's. What they have worked for goes with them. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_no_room", tickLimit = 100, required = true)
	public void withoutRoomTheyMakeDo(TestContext context) {
		Site site = land(context, 1, Direction.SOUTH);
		// A trench every ten blocks: nothing of any size fits.
		each(site, -1, -1, pos -> { if (Math.floorMod(pos.getX(), 10) == 0) { site.world.setBlockState(pos, Blocks.WATER.getDefaultState(), 18); } });
		site.camp.plan = Settlement.STRONGHOLD.kind().home(4, 9, CrossedArchetype.NAMED_CREW);
		site.camp.work = site.camp.plan.total();
		List<String> designs = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			site.camp.x = site.middle.getX();
			site.camp.z = site.middle.getZ();
			site.director.camps.raise(site.director, 10_000L * (i + 1));
			if (designs.isEmpty() || !designs.get(designs.size() - 1).equals(site.camp.plan.design())) { designs.add(site.camp.plan.design()); }
		}
		boolean finished = site.camp.finished();
		clear(site);
		context.assertTrue(designs.equals(List.of(LARGE, SMALL, "raider_camp")), "one after the other: " + designs);
		context.assertTrue(finished, "and it is as finished as before");
		context.complete();
	}

	/** A crew that already lives in a camp of the middle tier goes on living there, block for block. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_old_camp", tickLimit = 700, required = true)
	public void aCrewInAnOldCampKeepsIt(TestContext context) {
		Site site = stand(context, "raider_camp", 9, Direction.SOUTH, 7);
		PopulationCamp again = PopulationCamp.fromNbt(site.camp.writeNbt());
		site.state.camps.remove(site.camp);
		site.state.camps.add(again);
		site.camp = again;
		context.assertTrue(site.crew.settlement() == Settlement.STRONGHOLD, "they would build something else today");
		when(context, site, 650L, tick -> {
			if (tick < 600) { return false; }
			context.assertTrue(site.camp.plan.design().equals("raider_camp") && !site.camp.abandoned && site.camp.finished(), "still theirs, and still finished");
			context.assertTrue(missing(site).isEmpty(), "" + missing(site));
			return true;
		});
	}

	/**
	 * The crew is gone, and a band led by a Hunter finds what it left behind. They move in as they are: the bed in the hall is
	 * for whoever leads them, a party gets out and in again, and all of it is still so after a save and a reload.
	 */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "stronghold_taken_over", tickLimit = 9000, required = true)
	public void aBandThatFindsItDesertedLivesThere(TestContext context) {
		Site site = stand(context, LARGE, 11, Direction.WEST, 5);
		Guest watcher = Guest.join(site.world, Vec3d.ofBottomCenter(site.middle.add(0, 30, 0)), GameMode.CREATIVE);
		for (Crossed body : site.bodies) { body.discard(); }
		site.bodies.clear();
		site.state.groups.remove(site.crew.id());
		site.camp.abandoned = true;
		PopulationGroup band = new PopulationGroup(PopulationSeeder.uuid(site.random), site.camp.x + 20.0D, site.camp.z + 20.0D, 0L);
		for (int i = 0; i < 6; i++) { PopulationSeeder.add(band, i < 3 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK, site.random); }
		band.leader();
		band.nextIntelAt = Long.MAX_VALUE;
		band.assign(GroupObjective.REST, band.x, band.z, 1_000_000L);
		site.state.add(band);
		site.crew = band;
		PopulationState[] state = {site.state};
		PopulationGroup[] party = {null};
		java.util.Set<String> seen = new java.util.TreeSet<>();
		long[] sent = {-600L};
		String[] intruder = {null};
		Then living = tick -> {
			if (tick == 1) {
				seen.clear();
				sent[0] = -600L;
			}
			Crossed leader = site.director.body(site.crew.leaderId());
			for (Crossed body : site.bodies) {
				if (!body.getCampRole().settled()) { continue; }
				boolean lies = body.getCampActivity() == CampActivity.SLEEP;
				boolean sits = body.getCampPosture() == CampPosture.SEAT;
				if (!lies && !sits) { continue; }
				if (in(site, body, Part.HALL)) {
					if (body != leader) { intruder[0] = body.getArchetype() + " in the hall"; }
					seen.add(lies ? "the leader sleeps in the hall" : "the leader sits in the hall");
				} else if (body != leader) {
					seen.add(lies ? "somebody sleeps" : "somebody sits");
				}
			}
			context.assertTrue(intruder[0] == null, "" + intruder[0]);
			if (seen.size() == 4) { return true; }
			context.assertTrue(tick < 2400L, "only this: " + seen + ", the leader " + (leader == null ? "is gone" : leader.getCampActivity() + " " + leader.getPos().subtract(Vec3d.of(site.middle))
					+ " " + site.director.campBusiness(leader) + " target " + leader.getTarget()));
			if (tick - sent[0] > 300L) {
				sent[0] = tick;
				Crossed other = site.bodies.stream().filter(body -> body != leader).findFirst().orElseThrow();
				site.director.camps.send(site.camp, leader, seen.contains("the leader sleeps in the hall") ? CampActivity.SIT : CampActivity.SLEEP);
				site.director.camps.send(site.camp, other, seen.contains("somebody sleeps") ? CampActivity.SIT : CampActivity.SLEEP);
			}
			return false;
		};
		when(context, site, 2600L, tick -> {
			if (site.camp.abandoned) { return false; }
			context.assertTrue(site.camp.owner.equals(band.id()) && band.settlement() == Settlement.BASE, "theirs now, and they are who they were");
			context.assertTrue(site.camp.plan.design().equals(LARGE) && missing(site).isEmpty(), "it is what it was: " + missing(site));
			site.camp.nextPartyAt = Long.MAX_VALUE;
			List<CampPlan.Column> open = openYard(site);
			int i = 0;
			for (PopulationMember member : List.copyOf(band.members())) {
				Crossed body = site.director.body(member.id());
				BlockPos there = at(site, new BlockPos(open.get(2 * i).x(), 0, open.get(2 * i++).z()));
				if (body == null) { body = site.director.embody(band, member, there); } else { body.refreshPositionAndAngles(there, 0.0F, 0.0F); }
				site.bodies.add(body);
			}
			band.assign(GroupObjective.REST, site.camp.x, site.camp.z, 1_000_000L);
			return true;
		}, living, tick -> {
			if (tick == 1) {
				party[0] = sent(context, site);
				int i = 0;
				for (Crossed body : site.bodies) { if (party[0].member(body.getUuid()) != null) { body.refreshPositionAndAngles(at(site, new BlockPos(-4 + 4 * i++, 0, -26)), 0.0F, 0.0F); } }
			}
			if (site.state.group(party[0].id()) != null) { return false; }
			CrossedNomad.LOGGER.info("[Stronghold] a party of the new ones is home after {} ticks", tick);
			return true;
		}, tick -> {
			PopulationDirector.detach(site.director);
			List<net.minecraft.nbt.NbtCompound> bodies = new ArrayList<>();
			for (Crossed body : site.bodies) {
				net.minecraft.nbt.NbtCompound nbt = new net.minecraft.nbt.NbtCompound();
				body.saveSelfNbt(nbt);
				bodies.add(nbt);
				body.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
			}
			state[0] = PopulationState.fromNbt(site.state.writeNbt(new net.minecraft.nbt.NbtCompound(), site.world.getRegistryManager()), site.world.getRegistryManager());
			site.director = new PopulationDirector(site.world, state[0], () -> site.config, 2L, true);
			PopulationDirector.attach(site.director);
			site.camp = state[0].camps.get(0);
			site.crew = state[0].group(site.camp.owner);
			context.assertTrue(state[0].camps.size() == 1 && site.crew != null && site.crew.id().equals(band.id()) && !site.camp.abandoned, "still theirs");
			site.bodies.clear();
			for (net.minecraft.nbt.NbtCompound nbt : bodies) {
				Crossed body = (Crossed) net.minecraft.entity.EntityType.getEntityFromNbt(nbt, site.world).orElseThrow();
				site.world.spawnEntity(body);
				site.bodies.add(body);
			}
			return true;
		}, tick -> tick > 5, living, tick -> {
			context.assertTrue(site.camp.plan.design().equals(LARGE) && site.camp.finished() && missing(site).isEmpty(), "all of it still stands: " + missing(site));
			context.assertTrue(site.crew.size() == 6 && site.bodies.stream().allMatch(Crossed::isAlive), "nobody lost");
			String fault = site.director.checkConsistency();
			context.assertTrue(fault == null, "" + fault);
			watcher.leave();
			return true;
		});
	}
}
