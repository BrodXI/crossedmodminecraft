package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedFireLane;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.population.CampLifeGameTests.Guest;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Whoever shoots looks who else is in the way, and is still somebody to be afraid of. Hits are counted where the damage is dealt. */
public final class CrossbowFriendlyFireGameTests implements FabricGameTest {
	private static final int PLENTY = 100_000;

	private record Hit(UUID by, UUID on, boolean arrow, float damage) {}

	private static final List<Hit> HITS = new ArrayList<>();
	/** Every arrow that got to somebody, also in the half second after another hit in which vanilla lets nothing hurt them. */
	private static final List<UUID> REACHED = new ArrayList<>();
	/** Who struck a blow, for the same reason also when it could not hurt. */
	private static final List<UUID> STRUCK = new ArrayList<>();
	/** What they reckoned with: how likely each arrow was to hit a teammate, when it was loosed. */
	private static final List<String> RECKONED = new ArrayList<>();
	private static final java.util.Set<UUID> LOOSED = new java.util.HashSet<>();
	private static double reckoned;
	private static boolean listening;
	private static long tickStarted;
	private static double lastTickMillis;

	private static synchronized void listen() {
		HITS.clear();
		REACHED.clear();
		STRUCK.clear();
		RECKONED.clear();
		LOOSED.clear();
		reckoned = 0.0D;
		if (listening) { return; }
		listening = true;
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// An arrow that bounces off somebody who cannot be hurt just then may come back to whoever shot it.
			if (source.getAttacker() != null && source.getAttacker() != entity) {
				HITS.add(new Hit(source.getAttacker().getUuid(), entity.getUuid(), source.getSource() instanceof PersistentProjectileEntity, taken));
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getSource() == source.getAttacker() && source.getAttacker() instanceof Crossed striker) { STRUCK.add(striker.getUuid()); }
			if (source.getSource() instanceof PersistentProjectileEntity && source.getAttacker() != entity) {
				REACHED.add(entity.getUuid());
				if (entity instanceof Crossed && source.getAttacker() != null) {
					RECKONED.add(String.format(Locale.ROOT, "hit %.1f from the shooter, arrow %d old, %.0f damage", entity.distanceTo(source.getAttacker()), source.getSource().age, amount));
				}
			}
			return true;
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> tickStarted = System.nanoTime());
		ServerTickEvents.END_SERVER_TICK.register(server -> lastTickMillis = (System.nanoTime() - tickStarted) / 1.0e6D);
	}

	/** Level ground or a slope, some of them, and one or two they are after. */
	private static final class Range {
		final Site site;
		final List<Crossed> people = new ArrayList<>();
		final List<Guest> guests = new ArrayList<>();
		final List<Vec3d> spots = new ArrayList<>();
		final List<Double> millis = new ArrayList<>();
		private boolean slope;

		Range(TestContext context) {
			listen();
			this.site = new Site(context, 0);
			this.site.world.setTimeOfDay(1000L);
		}

		Vec3d at(double x, double z) { return Vec3d.ofBottomCenter(this.site.middle).add(x, rise((int) Math.floor(z + 0.5D)), z); }

		/** A hillside: one block up for every two along, twelve in all, with the middle halfway up. */
		private int rise(int z) { return this.slope ? Math.max(0, Math.min(12, 6 + Math.floorDiv(z, 2))) : 0; }

		/** As far as {@link Site#clear} takes away again. */
		void raise() {
			this.slope = true;
			for (int x = -16; x <= 16; x++) {
				for (int z = -16; z <= 16; z++) {
					for (int up = 0; up < rise(z); up++) { this.site.world.setBlockState(this.site.middle.add(x, up, z), Blocks.GRASS_BLOCK.getDefaultState(), 18); }
				}
			}
		}

		Guest guest(double x, double z) {
			Guest guest = Guest.join(this.site.world, at(x, z), GameMode.SURVIVAL);
			this.guests.add(guest);
			this.spots.add(at(x, z));
			return guest;
		}

		Crossed person(EntityType<? extends Crossed> type, double x, double z, Item weapon) {
			Crossed person = type.create(this.site.world);
			Vec3d at = at(x, z);
			person.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
			this.site.world.spawnEntity(person);
			GameTestEntityAccess.clearTargetGoals(person);
			person.setPersistent();
			// Whoever takes on that role gets a weapon of their own with it, so it comes first.
			if (weapon == Items.CROSSBOW && type == ModEntities.NAMED_CREW_CROSSED) { person.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED); }
			person.equipStack(EquipmentSlot.MAINHAND, new ItemStack(weapon));
			if (weapon == Items.CROSSBOW) {
				person.setRangedShotsRemaining(PLENTY);
			}
			person.setTarget(this.guests.get(0).player());
			this.people.add(person);
			return person;
		}

		/** Somebody who only stands there. */
		Crossed bystander(double x, double z) {
			Crossed person = person(ModEntities.PACK_CROSSED, x, z, Items.IRON_AXE);
			person.setAiDisabled(true);
			return person;
		}

		void wall(int x, int z, net.minecraft.block.Block block, int height) {
			for (int up = 0; up < height; up++) { this.site.world.setBlockState(this.site.middle.add(x, up, z), block.getDefaultState(), 3); }
		}

		/** Nobody dies here, and the survivor stands where the test wants them. */
		void keep() {
			this.millis.add(lastTickMillis);
			keep(this.people, this.guests);
			for (int i = 0; i < this.guests.size(); i++) {
				Vec3d spot = this.spots.get(i);
				this.guests.get(i).player().refreshPositionAndAngles(spot.x, spot.y, spot.z, 0.0F, 0.0F);
			}
		}

		static void keep(List<Crossed> people, List<Guest> guests) {
			people.forEach(person -> person.setHealth(person.getMaxHealth()));
			for (Guest guest : guests) {
				guest.player().setHealth(guest.player().getMaxHealth());
				guest.player().getHungerManager().setFoodLevel(10);
			}
		}

		void close() {
			this.guests.forEach(Guest::leave);
			for (Entity arrow : this.site.world.getEntitiesByClass(PersistentProjectileEntity.class, new Box(this.site.middle).expand(64.0D), arrow -> true)) { arrow.discard(); }
			this.site.clear();
		}
	}

	private static int arrowsOn(Entity victim) { return (int) HITS.stream().filter(hit -> hit.arrow && hit.on.equals(victim.getUuid())).count(); }

	private static int reached(Entity one) { return (int) REACHED.stream().filter(one.getUuid()::equals).count(); }

	private static int reachedAmong(List<Crossed> people) { return people.stream().mapToInt(CrossbowFriendlyFireGameTests::reached).sum(); }

	private static int arrowsAmong(List<Crossed> people) { return people.stream().mapToInt(CrossbowFriendlyFireGameTests::arrowsOn).sum(); }

	private static int shots(List<Crossed> people) { return people.stream().filter(Crossed::isHoldingCrossbowWeapon).mapToInt(person -> PLENTY - person.getRangedShotsRemaining()).sum(); }

	/** Notes every new arrow in a crowd. */
	private static void reckon(Site site, Guest guest) {
		for (PersistentProjectileEntity arrow : site.world.getEntitiesByClass(PersistentProjectileEntity.class, new Box(site.middle).expand(30.0D), arrow -> arrow.getOwner() instanceof Crossed)) {
			if (!LOOSED.add(arrow.getUuid())) { continue; }
			Crossed shooter = (Crossed) arrow.getOwner();
			double risk = CrossedFireLane.risk(shooter, guest.player());
			reckoned += risk;
			RECKONED.add(String.format(Locale.ROOT, "shot %.1f away at risk %.2f", shooter.distanceTo(guest.player()), risk));
		}
	}

	private interface Step { boolean done(int tick); }

	/** Whatever happens, nothing and nobody is left behind. */
	private static void run(TestContext context, Range range, Step step) {
		boolean[] over = {false};
		int[] tick = {0};
		context.runAtEveryTick(() -> {
			if (over[0]) { return; }
			try {
				range.keep();
				over[0] = step.done(tick[0]++);
			} catch (RuntimeException failure) {
				over[0] = true;
				range.close();
				throw failure;
			}
			if (over[0]) {
				range.close();
				context.complete();
			}
		});
	}

	// ---------------------------------------------------------------- one shooter

	/** A passage one block wide with a teammate in the middle of it: nothing to do but wait, and to shoot once they are gone. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_passage", tickLimit = 2000, required = true)
	public void nobodyShootsThroughATeammateInAPassage(TestContext context) {
		Range range = new Range(context);
		for (int z = -2; z <= 11; z++) { range.wall(-1, z, Blocks.STONE, 3); range.wall(1, z, Blocks.STONE, 3); }
		range.wall(0, -2, Blocks.STONE, 3);
		Guest guest = range.guest(0, 8);
		Crossed shooter = range.person(ModEntities.HUNTER_CROSSED, 0, 0, Items.CROSSBOW);
		Crossed mate = range.bystander(0, 4);
		run(context, range, tick -> {
			if (tick < 1100) { return false; }
			if (tick == 1100) {
				CrossedNomad.LOGGER.info("[FriendlyFire] passage: {} shots, {} on the teammate, {} on the player", shots(range.people), arrowsOn(mate), arrowsOn(guest.player()));
				context.assertTrue(arrowsOn(mate) == 0, "FIRST WRONG TRANSITION: shot with a teammate in the line of fire, hit them " + arrowsOn(mate) + " times");
				mate.discard();
				return false;
			}
			// Most arrows from there end up in the walls, so what counts is that they shoot.
			context.assertTrue(tick < 1800, "the way is free and nobody comes: " + shots(range.people) + " shots, at " + shooter.getPos());
			return shots(range.people) > 0 || HITS.stream().anyMatch(hit -> hit.on.equals(guest.player().getUuid()));
		});
	}

	/** Also from a simulation: those whose part it is to shoot looked on from ten blocks away for as long as the others stood round somebody. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_ring", tickLimit = 1000, required = true)
	public void aMarksmanWithNoShotAtAllTakesToTheBlade(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 5);
		Crossed shooter = range.person(ModEntities.NAMED_CREW_CROSSED, 0, -5, Items.CROSSBOW);
		for (int x = -1; x <= 1; x++) { for (int z = 4; z <= 6; z++) { if (x != 0 || z != 5) { range.bystander(x, z); } } }
		run(context, range, tick -> {
			context.assertTrue(arrowsAmong(range.people) == 0, "shot into the ring");
			if (shooter.distanceTo(guest.player()) < 4.0F) { return true; }
			context.assertTrue(tick < 900, "looks on from " + shooter.distanceTo(guest.player()) + " away, after " + shots(range.people) + " shots, held for " + shooter.getHeldFireTicks(guest.player()));
			return false;
		});
	}

	/** In the thick of it, with others striking at the same player, about every third arrow went into one of them (stronghold scene). So they use the blade there. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_arms_length", tickLimit = 900, required = true)
	public void aMarksmanInTheThickOfItDoesNotShoot(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 5);
		for (int x = -2; x <= 2; x++) { for (int z = 3; z <= 7; z++) { if (Math.abs(x) == 2 || z == 3 || z == 7) { range.wall(x, z, Blocks.OAK_FENCE, 1); } } }
		Crossed shooter = range.person(ModEntities.NAMED_CREW_CROSSED, 0, 4, Items.CROSSBOW);
		List<Crossed> mates = List.of(range.person(ModEntities.PACK_CROSSED, -1, 4, Items.IRON_AXE), range.person(ModEntities.PACK_CROSSED, 1, 4, Items.IRON_AXE), range.person(ModEntities.PACK_CROSSED, 0, 6, Items.IRON_AXE));
		run(context, range, tick -> {
			if (tick < 800) { return false; }
			long blows = STRUCK.stream().filter(shooter.getUuid()::equals).count();
			CrossedNomad.LOGGER.info("[FriendlyFire] at arm's length: {} shots, {} on teammates, {} on the player, {} blows", shots(range.people), arrowsAmong(mates), arrowsOn(guest.player()), blows);
			context.assertTrue(arrowsAmong(mates) == 0, "hit teammates " + arrowsAmong(mates) + " times with " + shots(range.people) + " shots at arm's length");
			context.assertTrue(blows >= 3, "struck only " + blows + " blows in 800 ticks beside the player");
			return true;
		});
	}

	/** Seen in a simulation: two stood seven and ten blocks away for minutes, because no place they liked could be reached. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_unreachable", tickLimit = 700, required = true)
	public void whoeverCannotReachABetterPlaceGoesInWithTheOthers(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 5);
		// They see over the fences, and nobody gets over them.
		for (int z = -12; z <= 9; z++) {
			range.wall(-2, z, Blocks.OAK_FENCE, 1);
			range.wall(2, z, Blocks.OAK_FENCE, 1);
		}
		for (int x = -1; x <= 1; x++) {
			range.wall(x, -12, Blocks.OAK_FENCE, 1);
			range.wall(x, 9, Blocks.OAK_FENCE, 1);
		}
		Crossed shooter = range.person(ModEntities.HUNTER_CROSSED, 0, -5, Items.CROSSBOW);
		for (int x = -1; x <= 1; x++) { range.bystander(x, 4); }
		run(context, range, tick -> {
			if (shooter.distanceTo(guest.player()) < 4.0F) { return true; }
			context.assertTrue(tick < 600, "stands " + shooter.distanceTo(guest.player()) + " away and aims, after " + shots(range.people) + " shots, held for " + shooter.getHeldFireTicks(guest.player()));
			return false;
		});
	}

	/** The same on open ground: they take a step to the side and shoot past. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_open", tickLimit = 1500, required = true)
	public void onOpenGroundTheyStepAsideAndShootPast(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 9);
		Crossed shooter = range.person(ModEntities.HUNTER_CROSSED, 0, 0, Items.CROSSBOW);
		Crossed second = range.person(ModEntities.NAMED_CREW_CROSSED, 0, 18, Items.CROSSBOW);
		List<Crossed> mates = List.of(range.bystander(0, 4), range.bystander(0, 14));
		int[] first = {-1};
		run(context, range, tick -> {
			if (first[0] < 0 && arrowsOn(guest.player()) > 0) { first[0] = tick; }
			if (tick < 1300) { return false; }
			CrossedNomad.LOGGER.info("[FriendlyFire] open ground: {} shots, {} on teammates, {} on the player, the first after {}, they went to {} and {}", shots(range.people), arrowsAmong(mates), arrowsOn(guest.player()), first[0],
					shooter.getPos().subtract(range.at(0, 0)), second.getPos().subtract(range.at(0, 18)));
			// One in fourteen or so misses the player and hits the one behind them.
			context.assertTrue(arrowsAmong(mates) * 3 <= shots(range.people), "hit teammates " + arrowsAmong(mates) + " times with " + shots(range.people) + " shots");
			context.assertTrue(arrowsOn(guest.player()) >= 3, "two of them hit the player only " + arrowsOn(guest.player()) + " times");
			return true;
		});
	}

	/** Shut in, with a teammate in front of the one they are after: they help somebody else instead, and keep their target. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_other", tickLimit = 1500, required = true)
	public void whoeverCannotShootTheirOwnHelpsATeammate(TestContext context) {
		Range range = new Range(context);
		for (int x = -1; x <= 1; x++) { for (int z = -1; z <= 1; z++) { if (x != 0 || z != 0) { range.wall(x, z, Blocks.COBBLESTONE_WALL, 1); } } }
		Guest own = range.guest(0, 8);
		Guest other = range.guest(10, 0);
		Crossed shooter = range.person(ModEntities.HUNTER_CROSSED, 0, 0, Items.CROSSBOW);
		Crossed mate = range.bystander(0, 4);
		Crossed fighter = range.bystander(11, 5);
		fighter.setTarget(other.player());
		java.util.Set<UUID> atOther = new java.util.HashSet<>();
		run(context, range, tick -> {
			context.assertTrue(tick < 5 || shooter.getTarget() == own.player(), "whom they are after stays the same");
			for (PersistentProjectileEntity arrow : range.site.world.getEntitiesByClass(PersistentProjectileEntity.class, new Box(range.site.middle).expand(20.0D), arrow -> arrow.age <= 2)) {
				if (arrow.getVelocity().x > Math.abs(arrow.getVelocity().z)) { atOther.add(arrow.getUuid()); }
			}
			if (tick < 1300) { return false; }
			CrossedNomad.LOGGER.info("[FriendlyFire] somebody else: {} shots, {} on teammates, {} on their own, {} on the other", shots(range.people), arrowsOn(mate) + arrowsOn(fighter), arrowsOn(own.player()), arrowsOn(other.player()));
			context.assertTrue(arrowsOn(mate) + arrowsOn(fighter) == 0, "hit teammates");
			context.assertTrue(atOther.size() >= 3 && atOther.size() == shots(range.people), "the other one was in the open the whole time: " + atOther.size() + " of " + shots(range.people) + " shots went there");
			return true;
		});
	}

	/** Teammates off to the side and behind are no reason to wait. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_clear", tickLimit = 1500, required = true)
	public void aFreeLineIsShotAsOftenAsBefore(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 9);
		range.person(ModEntities.HUNTER_CROSSED, 0, 0, Items.CROSSBOW);
		List<Crossed> mates = List.of(range.bystander(4, 5), range.bystander(-4, 5), range.bystander(0, -2));
		run(context, range, tick -> {
			if (tick < 1300) { return false; }
			CrossedNomad.LOGGER.info("[FriendlyFire] free line: {} shots, {} on teammates, {} on the player", shots(range.people), arrowsAmong(mates), arrowsOn(guest.player()));
			context.assertTrue(shots(range.people) >= 6, "only " + shots(range.people) + " shots in 1300 ticks");
			return true;
		});
	}

	// ---------------------------------------------------------------- many of them

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_crowd_1", tickLimit = 2600, required = true)
	public void aCrowdAroundSomebodyStanding(TestContext context) { crowd(context, "standing", 0.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_crowd_2", tickLimit = 2600, required = true)
	public void aCrowdAroundSomebodyStandingAgain(TestContext context) { crowd(context, "standing again", 0.0D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_crowd_3", tickLimit = 2600, required = true)
	public void aCrowdAroundSomebodyRunning(TestContext context) { crowd(context, "running", 0.16D); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_crowd_4", tickLimit = 2600, required = true)
	public void aCrowdAroundSomebodyRunningAgain(TestContext context) { crowd(context, "running again", 0.16D); }

	/** Four with crossbows behind five who close in, for two minutes. */
	private static void crowd(TestContext context, String name, double pace) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 5);
		for (int i = 0; i < 4; i++) { range.person(i % 2 == 0 ? ModEntities.HUNTER_CROSSED : ModEntities.NAMED_CREW_CROSSED, -3 + 2 * i, -8, Items.CROSSBOW); }
		for (int i = 0; i < 5; i++) { range.person(ModEntities.PACK_CROSSED, -4 + 2 * i, -3, Items.IRON_AXE); }
		run(context, range, tick -> {
			if (pace > 0.0D) { range.spots.set(0, range.at(5.0D * Math.sin(tick * pace / 5.0D), 5.0D * Math.cos(tick * pace / 5.0D))); }
			reckon(range.site, guest);
			if (tick < 2400) { return false; }
			report("crowd, " + name, range.people, guest, range.millis);
			judge(context, range.people, guest);
			return true;
		});
	}

	/** On a hillside, from below and from above: whoever has a crossbow is in the fight within a minute, and nobody is shot by their own. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_slope", tickLimit = 1400, required = true)
	public void aCrowdOnASlopeGoesInFromBelowAndFromAbove(TestContext context) {
		Range range = new Range(context);
		range.raise();
		Guest guest = range.guest(0, 0);
		List<Crossed> shooters = List.of(range.person(ModEntities.HUNTER_CROSSED, -2, -9, Items.CROSSBOW), range.person(ModEntities.NAMED_CREW_CROSSED, 2, -9, Items.CROSSBOW),
				range.person(ModEntities.HUNTER_CROSSED, 2, 9, Items.CROSSBOW), range.person(ModEntities.NAMED_CREW_CROSSED, -2, 9, Items.CROSSBOW));
		for (int i = 0; i < 3; i++) { range.person(ModEntities.PACK_CROSSED, -2 + 2 * i, -5, Items.IRON_AXE); }
		for (int i = 0; i < 2; i++) { range.person(ModEntities.PACK_CROSSED, -1 + 2 * i, 5, Items.IRON_AXE); }
		int[] struck = {-1, -1, -1, -1};
		run(context, range, tick -> {
			reckon(range.site, guest);
			for (int i = 0; i < struck.length; i++) { if (struck[i] < 0 && STRUCK.contains(shooters.get(i).getUuid())) { struck[i] = tick; } }
			if (tick < 1200) { return false; }
			report("slope", range.people, guest, range.millis);
			List<String> where = new ArrayList<>();
			for (int i = 0; i < struck.length; i++) {
				Crossed one = shooters.get(i);
				where.add(String.format(Locale.ROOT, "%s from %s: first blow after %d, now %.1f away, %d above, held for %d", one.isDedicatedRangedRole() ? "marksman" : "hunter", i < 2 ? "below" : "above", struck[i], one.distanceTo(guest.player()), one.getBlockY() - guest.player().getBlockY(), one.getHeldFireTicks(guest.player())));
			}
			CrossedNomad.LOGGER.info("[FriendlyFire] slope: {}", where);
			context.assertTrue(reachedAmong(range.people) == 0, "arrows hit teammates " + reachedAmong(range.people) + " times");
			for (int first : struck) { context.assertTrue(first >= 0, "not everybody with a crossbow struck within a minute: " + where); }
			return true;
		});
	}

	/** Nine at home in a real stronghold, four of them with crossbows, and somebody by the fire. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_stronghold", tickLimit = 2600, required = true)
	public void nineInAStrongholdAndASurvivorInTheYard(TestContext context) {
		listen();
		Site site = StrongholdGameTests.stand(context, StrongholdGameTests.LARGE, 8, Direction.SOUTH, 9);
		site.world.setTimeOfDay(1000L);
		CampPlan.Column near = StrongholdGameTests.openYard(site).get(0);
		Vec3d prey = Vec3d.ofBottomCenter(StrongholdGameTests.at(site, new BlockPos(near.x(), 0, near.z())));
		Guest guest = Guest.join(site.world, prey, GameMode.SURVIVAL);
		for (int i = 0; i < site.bodies.size(); i++) {
			Crossed body = site.bodies.get(i);
			boolean shoots = i >= 2 && i <= 5;
			if (i == 2) { body.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED); }
			body.equipStack(EquipmentSlot.MAINHAND, new ItemStack(shoots ? Items.CROSSBOW : Items.IRON_AXE));
			body.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			if (shoots) { body.setRangedShotsRemaining(PLENTY); }
		}
		List<Double> millis = new ArrayList<>();
		StrongholdGameTests.when(context, site, 2450L, tick -> {
			millis.add(lastTickMillis);
			Range.keep(site.bodies, List.of(guest));
			guest.player().refreshPositionAndAngles(prey.x, prey.y, prey.z, 0.0F, 0.0F);
			if (tick % 40 == 5) { site.bodies.forEach(body -> { if (body.getTarget() == null) { body.setTarget(guest.player()); } }); }
			reckon(site, guest);
			if (tick < 2400) { return false; }
			report("stronghold", site.bodies, guest, millis);
			guest.leave();
			judge(context, site.bodies, guest);
			return true;
		});
	}

	private static void report(String name, List<Crossed> people, Guest guest, List<Double> millis) {
		UUID player = guest.player().getUuid();
		float harm = (float) HITS.stream().filter(hit -> hit.arrow && people.stream().anyMatch(one -> one.getUuid().equals(hit.on))).mapToDouble(Hit::damage).sum();
		long blows = HITS.stream().filter(hit -> !hit.arrow && hit.on.equals(player)).count();
		List<Double> sorted = millis.stream().sorted().toList();
		CrossedNomad.LOGGER.info("[FriendlyFire] {}: {} shots, {} reached teammates, {} hurt them ({} damage), {} reached the player, {} hurt them, {} blows on the player, tick median {} ms, p95 {} ms", name, shots(people), reachedAmong(people), arrowsAmong(people), String.format(Locale.ROOT, "%.1f", harm),
				reached(guest.player()), arrowsOn(guest.player()), blows, String.format(Locale.ROOT, "%.2f", sorted.get(sorted.size() / 2)), String.format(Locale.ROOT, "%.2f", sorted.get((int) (sorted.size() * 0.95D))));
		CrossedNomad.LOGGER.info("[FriendlyFire] {}: reckoned with {} hits on teammates; {}", name, String.format(Locale.ROOT, "%.1f", reckoned), RECKONED);
	}

	/** What looking costs: once per shot, every other tick while somebody waits, and about once a second for a better place. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "friendly_fire_cost", tickLimit = 200, required = true)
	public void lookingWhoIsInTheWayCostsNextToNothing(TestContext context) {
		Range range = new Range(context);
		Guest guest = range.guest(0, 5);
		Crossed shooter = range.person(ModEntities.HUNTER_CROSSED, 0, -8, Items.CROSSBOW);
		for (int i = 0; i < 40; i++) { range.bystander(-5 + i % 10, -6 + 2 * (i / 10)); }
		run(context, range, tick -> {
			if (tick < 5) { return false; }
			long[] spent = new long[2];
			int times = 2000;
			for (int i = 0; i < 2 * times; i++) {
				// The first half only warms up.
				if (i == times) { spent = new long[2]; }
				long start = System.nanoTime();
				CrossedFireLane.isClear(shooter, guest.player());
				long between = System.nanoTime();
				CrossedFireLane.findClearStand(shooter, guest.player());
				spent[0] += between - start;
				spent[1] += System.nanoTime() - between;
			}
			CrossedNomad.LOGGER.info("[FriendlyFire] cost among 40 teammates: {} us to look, {} us to find a better place", spent[0] / times / 1000.0D, spent[1] / times / 1000.0D);
			context.assertTrue(spent[0] / times < 200_000L && spent[1] / times < 2_000_000L, "looking takes " + spent[0] / times + " ns, finding a place " + spent[1] / times + " ns");
			return true;
		});
	}

	private static void judge(TestContext context, List<Crossed> people, Guest guest) {
		int mates = arrowsAmong(people);
		context.assertTrue(mates <= 8, "FIRST WRONG TRANSITION: shot into teammates, " + mates + " hits in two minutes");
		long hurt = HITS.stream().filter(hit -> hit.on.equals(guest.player().getUuid())).count();
		context.assertTrue(hurt >= 100, "the player was hurt only " + hurt + " times in two minutes");
		for (Crossed one : people) {
			// Who hurts somebody in a closed ring first is chance. That they are in it is not.
			context.assertTrue(!one.isHoldingCrossbowWeapon() || one.isDedicatedRangedRole() || one.getRangedShotsRemaining() < PLENTY || one.distanceTo(guest.player()) < 4.0F,
					"stood by with a crossbow, " + one.distanceTo(guest.player()) + " away, for two minutes");
		}
	}
}
