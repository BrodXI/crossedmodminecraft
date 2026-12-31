package com.branrod.crossednomad.population;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.boat.BoatCrossing;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampLifeGameTests.Site;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.BoatItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Over the water in boats: how many they take and whose, that they leave together, fight from them, lose them, and take them along again. */
public final class BoatGameTests implements FabricGameTest {
	private static final int SHORE = 26;
	/** The game itself lets a boat drift a little above what the oars give it. */
	private static final double ROWING = 0.41D;

	/** What has to hold in every tick of every crossing. */
	private static final class Log {
		final TestContext context;
		final Site site;
		final String name;
		final Map<UUID, Vec3d> last = new HashMap<>();
		final Set<BoatEntity> rowed = new HashSet<>();
		final Set<Crossed> sailors = new HashSet<>();
		/** In a boat at the end of the last tick. The game moves a body onto its seat only in the tick after it gets in. */
		Set<Crossed> seated = Set.of();
		BoatCrossing crossing;
		boolean left;
		int boats = -1;
		long from, aboard, landed;
		double fastest;

		Log(TestContext context, Site site, String name) {
			this.context = context;
			this.site = site;
			this.name = name;
		}

		List<BoatEntity> afloat() { return this.site.world.getEntitiesByClass(BoatEntity.class, area(this.site), boat -> !boat.isRemoved()); }

		int all() {
			int items = this.site.world.getEntitiesByClass(ItemEntity.class, area(this.site), item -> item.getStack().getItem() instanceof BoatItem).stream().mapToInt(item -> item.getStack().getCount()).sum();
			return afloat().size() + items + (int) this.site.bodies.stream().filter(body -> !body.isRemoved() && !body.getCarriedBoat().isEmpty()).count();
		}

		void tick(long tick) {
			int all = all();
			if (this.boats < 0) { this.boats = all; }
			// Whoever dies takes their own along, like most of their gear.
			boolean lost = all < this.boats && this.site.bodies.stream().anyMatch(body -> !body.isAlive());
			this.context.assertTrue(all == this.boats || lost, "boats out of nothing or into it: " + this.boats + " then " + all);
			for (Crossed body : this.site.bodies) {
				if (body.isRemoved()) { continue; }
				Vec3d was = this.last.put(body.getUuid(), body.getPos());
				this.context.assertTrue(was == null || was.distanceTo(body.getPos()) < 5.0D, "nobody is in two places: " + was + " " + body.getPos());
				if (body.getBoatCrossing() != null) { this.crossing = body.getBoatCrossing(); }
				if (body.getVehicle() instanceof BoatEntity) { this.sailors.add(body); }
			}
			for (BoatEntity boat : afloat()) {
				if (boat.hasPassengers()) { this.rowed.add(boat); }
				if (boat.getFirstPassenger() instanceof Crossed rower && this.seated.contains(rower)) {
					this.context.assertTrue(boat.getY() - rower.getY() > 0.35D, "sits as deep as a player, not on top: " + (rower.getY() - boat.getY()));
				}
				if (tick % 20 != 0) { continue; }
				// Over a second, since boats that bump into each other get a push.
				Vec3d was = this.last.put(boat.getUuid(), boat.getPos());
				double speed = was == null ? 0.0D : was.subtract(boat.getPos()).horizontalLength() / 20.0D;
				this.fastest = Math.max(this.fastest, speed);
				this.context.assertTrue(speed <= ROWING, "faster than a player rows: " + speed);
			}
			this.seated = this.site.bodies.stream().filter(body -> body.getVehicle() instanceof BoatEntity).collect(Collectors.toSet());
			if (this.from == 0L && this.crossing != null) { this.from = tick; }
			if (!this.left && this.crossing != null && this.crossing.phase() == BoatCrossing.Phase.ROWING) {
				this.left = true;
				this.aboard = tick;
				CrossedNomad.LOGGER.info("[Boats] {}: aboard after {} ticks, {} in {} boats", this.name, tick - this.from, this.sailors.size(), this.rowed.size());
			}
		}

		void done(long tick) {
			CrossedNomad.LOGGER.info("[Boats] {}: over after {} ticks, {} of them on the water, top speed {}", this.name, tick - this.from, tick - this.aboard, String.format("%.3f", this.fastest));
		}
	}

	private static Box area(Site site) { return new Box(site.middle).expand(40.0D + site.road, 24.0D, 48.0D); }

	private static Site sea(TestContext context, int width, int people, IntFunction<CrossedArchetype> tiers, int boats) {
		Site site = WayfaringGameTests.band(context, width + 48, tiers, people);
		WayfaringGameTests.water(site, SHORE, SHORE + width - 1, 14);
		// A shore in steps. Along a straight one everybody finds a place to put their boat in.
		for (int z = -14; z <= 14; z++) {
			for (int x = 0; x < 2 + Math.round(2.0D * Math.sin(z / 3.0D)); x++) {
				for (int y = -4; y < 0; y++) { site.world.setBlockState(site.middle.add(SHORE + x, y, z), net.minecraft.block.Blocks.DIRT.getDefaultState(), 18); }
			}
		}
		site.world.getEntitiesByClass(net.minecraft.entity.Entity.class, area(site), one -> one instanceof BoatEntity || one instanceof ItemEntity).forEach(net.minecraft.entity.Entity::discard);
		for (int i = 0; i < people; i++) { site.bodies.get(i).setCarriedBoat(i < boats ? new ItemStack(Items.OAK_BOAT) : ItemStack.EMPTY, false); }
		return site;
	}

	private static void run(TestContext context, Site site, Log log, long limit, WayfaringGameTests.Watch watch) {
		WayfaringGameTests.run(context, site, false, limit, "crossing", tick -> {
			boolean over;
			try {
				log.tick(tick);
				over = watch.tick(tick);
				context.assertTrue(over || tick < limit - 5, "takes too long: " + site.bodies.stream().map(body -> body.getPos().subtract(Vec3d.of(site.middle)) + (body.hasVehicle() ? " in a boat" : "") + (body.getTarget() == null ? "" : " after the player")).toList());
			} catch (RuntimeException failure) {
				log.afloat().forEach(BoatEntity::discard);
				throw failure;
			}
			if (over) {
				log.done(tick);
				log.afloat().forEach(BoatEntity::discard);
			}
			return over;
		});
	}

	private static int swumAcross(Site site, int width) {
		return (int) site.bodies.stream().filter(body -> body.getX() > site.middle.getX() + SHORE + width).count();
	}

	private static boolean across(Site site, int width) {
		return site.bodies.stream().allMatch(body -> body.isAlive() && body.getX() > site.middle.getX() + SHORE + width && !body.hasVehicle() && body.getBoatCrossing() == null && !body.isTouchingWater());
	}

	private static void east(Site site, int width) { site.crew.assign(GroupObjective.ROAM, site.middle.getX() + SHORE + width + 40, site.middle.getZ(), 1_000_000L); }

	private static BoatEntity boat(Site site, double x, double y, double z) {
		BoatEntity boat = new BoatEntity(site.world, site.middle.getX() + x, site.middle.getY() + y, site.middle.getZ() + z);
		site.world.spawnEntity(boat);
		return boat;
	}

	private static PlayerEntity player(TestContext context, Site site, double x, double y, double z) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		player.refreshPositionAndAngles(site.middle.getX() + x, site.middle.getY() + y, site.middle.getZ() + z, 90.0F, 0.0F);
		site.world.spawnEntity(player);
		return player;
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_seven", tickLimit = 2600, required = true)
	public void sevenTakeFourBoatsAndLeaveTogether(TestContext context) {
		int width = 80;
		Site site = sea(context, width, 7, i -> CrossedArchetype.PACK, 7);
		Log log = new Log(context, site, "seven");
		boolean[] checked = {false};
		run(context, site, log, 2500L, tick -> {
			if (tick == 40) { east(site, width); }
			if (log.left && !checked[0]) {
				checked[0] = true;
				context.assertTrue(site.bodies.stream().allMatch(body -> body.getVehicle() instanceof BoatEntity), "they leave before everybody is in");
				context.assertTrue(log.afloat().size() == 4, "seven in four boats, not " + log.afloat().size());
			}
			if (!across(site, width)) { return false; }
			context.assertTrue(checked[0] && log.rowed.size() == 4, "boats used: " + log.rowed.size());
			context.assertTrue(site.bodies.stream().filter(body -> !body.getCarriedBoat().isEmpty()).count() == 7, "they take their boats along");
			return true;
		});
	}

	/** The same water without a boat, for the figure to compare with. Some of them turn back on the way, with or without this mod knowing of boats. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_none", tickLimit = 2600, required = true)
	public void withoutBoatsTheySwimAsBefore(TestContext context) {
		int width = 80;
		Site site = sea(context, width, 7, i -> CrossedArchetype.PACK, 0);
		Log log = new Log(context, site, "swimming");
		int[] over = {0};
		run(context, site, log, 2500L, tick -> {
			if (tick == 40) {
				east(site, width);
				log.from = log.aboard = tick;
			}
			context.assertTrue(log.crossing == null, "there is nothing to cross in");
			int now = swumAcross(site, width);
			if (now > over[0]) { CrossedNomad.LOGGER.info("[Boats] swimming: {} of 7 over after {} ticks", now, tick - 40); }
			over[0] = Math.max(over[0], now);
			return tick > 2400;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_stolen", tickLimit = 2600, required = true)
	public void theyTakeTheBoatsThatLieThereFirst(TestContext context) {
		int width = 60;
		Site site = sea(context, width, 5, i -> CrossedArchetype.PACK, 5);
		BoatEntity mine = boat(site, SHORE + 6.5D, 0.0D, 3.0D);
		mine.setCustomName(Text.literal("Mine"));
		BoatEntity other = boat(site, SHORE + 6.5D, 0.0D, -4.0D);
		BoatEntity beached = boat(site, SHORE - 5.0D, 0.0D, 6.0D);
		site.bodies.get(0).setCarriedBoat(ItemStack.EMPTY, false);
		Log log = new Log(context, site, "stolen");
		run(context, site, log, 2500L, tick -> {
			if (tick == 40) { east(site, width); }
			context.assertTrue(site.bodies.stream().noneMatch(body -> body.getVehicle() instanceof BoatEntity) || !beached.isAlive() || log.crossing != null, "nobody gets caught in a boat");
			if (!across(site, width)) { return false; }
			context.assertTrue(log.rowed.contains(mine) && log.rowed.contains(other) && log.rowed.size() == 3, "five need three boats, and two lay there: " + log.rowed.size());
			context.assertTrue(!beached.isAlive(), "the one on the shore comes along too");
			return true;
		});
	}

	/** Seats for two of eight: on a walk they rather stay together and swim. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_too_few_walk", tickLimit = 2600, required = true)
	public void aGroupDoesNotSplitUpOverOneBoat(TestContext context) {
		int width = 40;
		Site site = sea(context, width, 8, i -> CrossedArchetype.PACK, 1);
		Log log = new Log(context, site, "one boat for eight");
		run(context, site, log, 2500L, tick -> {
			if (tick == 40) { east(site, width); }
			// Two who are the last ones on the shore may take it all the same.
			context.assertTrue(log.crossing != null || log.sailors.isEmpty(), "nobody gets into a boat by accident");
			context.assertTrue(log.crossing == null || site.bodies.stream().filter(body -> body.getX() > site.middle.getX() + SHORE).count() >= 4, "most of them would be left behind");
			return tick > 1500 || swumAcross(site, width) >= 5;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_too_few", tickLimit = 2900, required = true)
	public void whoHasNoSeatSwims(TestContext context) {
		int width = 50;
		Site site = sea(context, width, 5, i -> CrossedArchetype.PACK, 2);
		Log log = new Log(context, site, "two boats for five");
		run(context, site, log, 2800L, tick -> {
			if (tick == 40) { east(site, width); }
			if (!across(site, width)) { return false; }
			context.assertTrue(log.rowed.size() == 2 && log.sailors.size() == 4, "four of the five row: " + log.sailors.size());
			return true;
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_narrow", tickLimit = 1900, required = true)
	public void aRiverIsStillSwum(TestContext context) {
		int width = 14;
		Site site = sea(context, width, 5, i -> CrossedArchetype.PACK, 5);
		Log log = new Log(context, site, "river");
		run(context, site, log, 1800L, tick -> {
			if (tick == 40) { east(site, width); }
			context.assertTrue(log.crossing == null, "not worth the trouble");
			return across(site, width);
		});
	}

	/** Halfway one boat goes down. There is one free seat, so one gets in with the others and the second one swims or has a boat of their own. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_sunk", tickLimit = 3300, required = true)
	public void whoLosesTheirBoatGetsIntoAnother(TestContext context) {
		int width = 80;
		Site site = sea(context, width, 5, i -> CrossedArchetype.PACK, 3);
		Log log = new Log(context, site, "sunk");
		Set<Crossed> wet = new HashSet<>();
		int[] saved = {0};
		run(context, site, log, 3200L, tick -> {
			if (tick == 40) { east(site, width); }
			if (wet.isEmpty() && log.left) {
				for (BoatEntity boat : log.afloat()) {
					if (boat.getPassengerList().size() == 2 && boat.getX() > site.middle.getX() + SHORE + 25) {
						boat.getPassengerList().forEach(one -> wet.add((Crossed) one));
						boat.damage(site.world.getDamageSources().generic(), 10.0F);
						context.assertTrue(boat.isRemoved(), "that is enough for a boat");
						break;
					}
				}
			} else if (!wet.isEmpty()) { saved[0] = Math.max(saved[0], (int) wet.stream().filter(one -> one.getVehicle() instanceof BoatEntity).count()); }
			if (!across(site, width)) { return false; }
			context.assertTrue(wet.size() == 2 && saved[0] == 1, "one free seat, taken by " + saved[0]);
			return true;
		});
	}

	/** Out at sea after a swimmer: they strike and shoot from the boats, lose sight of the player, look for them and find them again. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_chase", tickLimit = 2600, required = true)
	public void aPlayerAtSeaIsHuntedDown(TestContext context) {
		int width = 150;
		Site site = sea(context, width, 4, i -> i < 2 ? CrossedArchetype.PACK : CrossedArchetype.HUNTER, 4);
		site.bodies.get(3).equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		site.bodies.get(3).setRangedShotsRemaining(40);
		PlayerEntity player = player(context, site, SHORE + 14.0D, -0.6D, 0.0D);
		Log log = new Log(context, site, "chase");
		boolean[] seen = new boolean[4];
		long[] hidden = {0L, 0L};
		int[] hits = {0};
		run(context, site, log, 2500L, tick -> {
			if (player.hurtTime == player.maxHurtTime && player.maxHurtTime > 0 && player.getRecentDamageSource() != null && player.getRecentDamageSource().getSource() instanceof Crossed one && one.hasVehicle()) { hits[0]++; }
			player.setHealth(player.getMaxHealth());
			player.setAir(player.getMaxAir());
			if (hidden[0] == 0L || hidden[1] != 0L) { player.baseTick(); }
			if (tick == 20) { site.bodies.forEach(body -> body.setTarget(player)); }
			double x = player.getX() - site.middle.getX();
			if (tick > 20 && hidden[0] == 0L) { player.refreshPositionAndAngles(player.getX() + (x < SHORE + 90 ? 0.11D : 0.0D), site.middle.getY() - 0.6D, site.middle.getZ(), -90.0F, 0.0F); }
			seen[0] = hits[0] >= 4;
			seen[1] |= site.world.getEntitiesByClass(PersistentProjectileEntity.class, area(site), arrow -> arrow.getOwner() instanceof Crossed shooter && shooter.hasVehicle()).size() > 0;
			if (seen[0] && seen[1] && x > SHORE + 70 && hidden[0] == 0L) {
				hidden[0] = tick;
				CrossedNomad.LOGGER.info("[Boats] chase: {} strikes from the boats in {} ticks", hits[0], tick - log.from);
				// Gone without a trace, and turns up again elsewhere.
				player.setInvisible(true);
				player.refreshPositionAndAngles(player.getX(), site.middle.getY() + 200.0D, player.getZ(), 0.0F, 0.0F);
			}
			if (hidden[0] != 0L && hidden[1] == 0L) {
				player.refreshPositionAndAngles(player.getX(), site.middle.getY() + 200.0D, player.getZ(), 0.0F, 0.0F);
				seen[2] |= log.crossing != null && log.crossing.isSearching();
				if (seen[2] && tick > hidden[0] + 300) {
					context.assertTrue(site.bodies.stream().noneMatch(body -> body.getTarget() == player), "they do not know where the player is: " + site.bodies.stream().map(body -> body.getPos().subtract(Vec3d.of(site.middle)) + " " + (body.getTarget() == player)).toList() + player.getPos().subtract(Vec3d.of(site.middle)));
					hidden[1] = tick;
					player.setInvisible(false);
					player.refreshPositionAndAngles(site.middle.getX() + SHORE + 60.0D, site.middle.getY() - 0.6D, site.middle.getZ() + 5.0D, 0.0F, 0.0F);
				}
			}
			if (hidden[1] == 0L || site.bodies.stream().noneMatch(body -> body.getTarget() == player && body.squaredDistanceTo(player) < 9.0D)) { return false; }
			player.discard();
			return true;
		});
	}

	/** They are getting in when the player comes back behind them. Nobody stays sitting there. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_called_off", tickLimit = 900, required = true)
	public void theyGetOutAgainWhenThePlayerComesBack(TestContext context) {
		Site site = sea(context, 60, 5, i -> CrossedArchetype.PACK, 3);
		PlayerEntity player = player(context, site, SHORE + 20.0D, -0.6D, 0.0D);
		player.setInvulnerable(true);
		Log log = new Log(context, site, "called off");
		boolean[] back = {false};
		run(context, site, log, 800L, tick -> {
			if (tick == 20) { site.bodies.forEach(body -> body.setTarget(player)); }
			if (!back[0] && !log.sailors.isEmpty()) {
				back[0] = true;
				player.refreshPositionAndAngles(site.middle.getX() + 10.0D, site.middle.getY(), site.middle.getZ(), 0.0F, 0.0F);
			}
			if (!back[0] || site.bodies.stream().anyMatch(body -> body.hasVehicle() || body.squaredDistanceTo(player) > 25.0D)) { return false; }
			player.discard();
			return true;
		});
	}

	/** After a restart nobody remembers the crossing. They sit in the middle of the water, and still get to land. */
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "boats_reloaded", tickLimit = 1900, required = true)
	public void whoWakesUpInABoatRowsOn(TestContext context) {
		int width = 60;
		Site site = sea(context, width, 2, i -> CrossedArchetype.PACK, 0);
		BoatEntity boat = boat(site, SHORE + 30.0D, 0.0D, 0.0D);
		Log log = new Log(context, site, "reloaded");
		run(context, site, log, 1800L, tick -> {
			if (tick == 0) {
				for (Crossed body : site.bodies) {
					body.refreshPositionAndAngles(boat.getX(), boat.getY(), boat.getZ(), 0.0F, 0.0F);
					body.startRiding(boat, true);
				}
				log.last.clear();
				east(site, width);
			}
			return tick > 0 && across(site, width);
		});
	}
}
