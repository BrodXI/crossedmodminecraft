package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.ai.CrossedFireLane;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Those without a leader: they gather, come from several sides and call each other. */
public final class BandGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final double CONTACT = 3.6D;
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("crossed_nomad_band_test", Comparator.comparingLong(ChunkPos::toLong), 400);

	@GameTest(templateName = ARENA, batchId = "band_scattered", tickLimit = 260, required = true)
	public void scatteredWaitForEachOtherAndComeFromSeveralSides(TestContext context) { gather(context, ModEntities.SCATTERED_CROSSED); }

	@GameTest(templateName = ARENA, batchId = "band_pack", tickLimit = 260, required = true)
	public void aPackWaitsForItsStragglersAndComesFromSeveralSides(TestContext context) { gather(context, ModEntities.PACK_CROSSED); }

	/** Strung out one behind the other. Before, the first was alone with the player and all of them came from the same side. */
	private static void gather(TestContext context, EntityType<? extends Crossed> type) {
		floor(context);
		PlayerEntity player = player(context, 22.5D, 15.5D);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 5; i++) { band.add(body(context, type, 12.5D - i * 2.5D, 15.5D)); }
		band.forEach(one -> one.setTarget(player));
		boolean[] contact = {false};
		context.runAtEveryTick(() -> {
			player.setHealth(player.getMaxHealth());
			long near = band.stream().filter(one -> one.squaredDistanceTo(player) < 9.0D * 9.0D).count();
			if (!contact[0] && band.stream().anyMatch(one -> one.squaredDistanceTo(player) < CONTACT * CONTACT)) {
				contact[0] = true;
				context.assertTrue(near >= 4, "the first one goes in with only " + near + " there");
			}
			if (contact[0] && band.stream().filter(one -> one.squaredDistanceTo(player) < 16.0D).count() >= 3 && openSide(player, band) <= 200.0D) {
				done(context, band, player);
				return;
			}
			context.assertTrue(context.getTick() < 250L, "never around the player: open side " + openSide(player, band));
		});
	}

	/** A runner is chased at once. Waiting is for somebody who stands there. */
	@GameTest(templateName = ARENA, batchId = "band_runner", tickLimit = 120, required = true)
	public void nobodyWaitsWhileThePlayerRuns(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 14.5D, 15.5D);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 4; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 8.5D - i * 2.5D, 15.5D)); }
		band.forEach(one -> one.setTarget(player));
		double[] from = {0.0D};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 5) { return; }
			Vec3d at = player.getPos();
			if (tick < 60) {
				player.setVelocity(0.2D, 0.0D, 0.0D);
				player.refreshPositionAndAngles(at.x + 0.2D, at.y, at.z, -90.0F, 0.0F);
			}
			if (tick == 5) { from[0] = band.get(0).getX(); }
			if (tick == 60) {
				context.assertTrue(band.get(0).getX() - from[0] > 8.0D, "the first one stood waiting for the others: " + (band.get(0).getX() - from[0]));
				done(context, band, player);
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "band_yell_seen", tickLimit = 120, required = true)
	public void whoSeesThePlayerAfterTheYellComesAlong(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 24.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> group = group(context, 4, 6.5D);
		Crossed stranger = body(context, ModEntities.PACK_CROSSED, 8.5D, 26.5D);
		context.runAtTick(5L, () -> group.get(0).setTarget(player));
		context.runAtTick(8L, () -> context.assertTrue(group.stream().skip(1).noneMatch(one -> one.getTarget() == player), "nobody reacts in the same instant"));
		context.runAtTick(45L, () -> {
			context.assertTrue(group.stream().allMatch(one -> one.getTarget() == player), "everybody who can see the player goes after them");
			context.assertTrue(stranger.getTarget() == null, "it was not meant for strangers");
			group.add(stranger);
			done(context, group, player);
		});
	}

	/** Out of sight by the time they look up: some go to where the player was, and nobody knows more than that. */
	@GameTest(templateName = ARENA, batchId = "band_yell_gone", tickLimit = 260, required = true)
	public void whoDoesNotSeeThePlayerGoesToLookWhereTheyWere(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 16.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> group = group(context, 9, 4.5D);
		BlockPos seen = player.getBlockPos();
		boolean[] there = {false};
		context.runAtTick(5L, () -> group.get(0).setTarget(player));
		context.runAtTick(8L, () -> {
			group.get(0).discard();
			for (int z = 24; z <= 30; z++) { for (int y = 2; y < 5; y++) { context.setBlockState(new BlockPos(24, y, z), Blocks.STONE); } }
			for (int x = 24; x <= 30; x++) { for (int y = 2; y < 5; y++) { context.setBlockState(new BlockPos(x, y, 24), Blocks.STONE); } }
			Vec3d hidden = context.getAbsolute(new Vec3d(28.5D, 2.0D, 28.5D));
			player.refreshPositionAndAngles(hidden.x, hidden.y, hidden.z, 0.0F, 0.0F);
		});
		context.runAtEveryTick(() -> {
			if (context.getTick() < 45L) { return; }
			List<Crossed> looking = group.stream().filter(one -> one.isAlive() && one.hasActiveLastKnownTargetSearch()).toList();
			if (context.getTick() == 45L) {
				context.assertTrue(!looking.isEmpty(), "nobody went to look");
				context.assertTrue(looking.stream().allMatch(one -> one.getLastKnownTargetPos().equals(seen)), "they know where the player was, not where the player is");
			}
			there[0] |= looking.stream().anyMatch(one -> one.getBlockPos().isWithinDistance(seen, 4.0D));
			context.assertTrue(group.stream().noneMatch(one -> one.isAlive() && one.getTarget() == player), "found without having been seen");
			if (there[0]) { done(context, group, player); return; }
			context.assertTrue(context.getTick() < 250L, "nobody got there");
		});
	}

	/** Lava runs up to the pool. They dithered at the edge of the water, stepping back from the lava, until they were burnt. */
	@GameTest(templateName = ARENA, batchId = "band_burning_beside_lava", tickLimit = 200, required = true)
	public void whoBurnsGetsIntoWaterBesideLava(TestContext context) {
		floor(context);
		for (int x = 6; x <= 10; x++) { for (int z = 16; z <= 19; z++) { context.setBlockState(new BlockPos(x, 1, z), Blocks.WATER); } }
		PlayerEntity player = player(context, 19.5D, 11.5D);
		player.setInvulnerable(true);
		context.setBlockState(new BlockPos(12, 2, 15), Blocks.LAVA);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 2; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 15.5D, 15.5D + 2 * i)); }
		context.runAtTick(60L, () -> band.forEach(one -> {
			one.setHealth(one.getMaxHealth());
			// They have strolled about since.
			Vec3d mark = context.getAbsolute(new Vec3d(15.5D, 2.0D, 15.5D + 2 * band.indexOf(one)));
			one.refreshPositionAndAngles(mark.x, mark.y, mark.z, 90.0F, 0.0F);
			one.setTarget(player);
			one.setOnFireFor(15.0F);
		}));
		context.runAtEveryTick(() -> {
			if (context.getTick() < 65L) { return; }
			if (band.stream().noneMatch(Crossed::isOnFire)) {
				context.assertTrue(band.stream().allMatch(Crossed::isAlive), "too late");
				done(context, band, player);
				return;
			}
			context.assertTrue(context.getTick() < 150L, "still burning beside the water");
		});
	}

	/** The lava lies between the pool and the player. They used to climb out straight into it. */
	@GameTest(templateName = ARENA, batchId = "band_out_of_the_water", tickLimit = 410, required = true)
	public void whoComesOutOfTheWaterDoesNotStepIntoLava(TestContext context) { roundTheLava(context, 13, true); }

	/** Lava that runs for the pool leaves the ground beside it dry. They took it for lava still on its way and stepped back for ever. */
	@GameTest(templateName = ARENA, batchId = "band_round_the_lava", tickLimit = 410, required = true)
	public void whoComesPastLavaGetsRoundIt(TestContext context) { roundTheLava(context, 11, false); }

	private static void roundTheLava(TestContext context, int x, boolean dry) {
		floor(context);
		for (int px = 6; px <= 9; px++) { for (int z = 14; z <= 17; z++) { context.setBlockState(new BlockPos(px, 1, z), Blocks.WATER); } }
		PlayerEntity player = player(context, 20.5D, 15.5D);
		player.setInvulnerable(true);
		for (int z = 14; z <= 16; z++) { context.setBlockState(new BlockPos(x, 2, z), Blocks.LAVA); }
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 2; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 7.5D, 14.5D + 2 * i)); }
		// Until the lava lies still nothing happens to them, wherever they swim. Then they are in the part of the pool it has left open.
		band.forEach(one -> one.setInvulnerable(true));
		context.runAtTick(80L, () -> band.forEach(one -> {
			Vec3d mark = context.getAbsolute(new Vec3d(6.5D, 1.2D, 14.5D + 2 * band.indexOf(one)));
			one.refreshPositionAndAngles(mark.x, mark.y, mark.z, -90.0F, 0.0F);
			one.setInvulnerable(false);
			one.extinguish();
			one.setTarget(player);
		}));
		context.runAtEveryTick(() -> {
			// Where it runs into the pool itself, it can come over somebody who swims there.
			context.assertTrue(!dry || band.stream().noneMatch(Crossed::isInLava), "stepped into the lava");
			if (band.stream().allMatch(one -> one.squaredDistanceTo(player) < 25.0D)) { done(context, band, player); return; }
			context.assertTrue(context.getTick() < 400L, "never got round it");
		});
	}

	/** The player is the other way. Before, they went on burning until they reached the player or fell. */
	@GameTest(templateName = ARENA, batchId = "band_burning", tickLimit = 320, required = true)
	public void whoBurnsRunsForTheWaterFirst(TestContext context) {
		floor(context);
		for (int x = 2; x <= 4; x++) { for (int z = 14; z <= 17; z++) { context.setBlockState(new BlockPos(x, 1, z), Blocks.WATER); } }
		PlayerEntity player = player(context, 24.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 3; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 11.5D, 13.5D + 2 * i)); }
		band.forEach(one -> one.setTarget(player));
		context.runAtTick(5L, () -> band.forEach(one -> one.setOnFireFor(15.0F)));
		boolean[] out = {false};
		context.runAtEveryTick(() -> {
			if (context.getTick() < 8L) { return; }
			out[0] |= band.stream().allMatch(one -> one.isAlive() && !one.isOnFire());
			if (out[0] && band.stream().allMatch(one -> one.getTarget() == player && one.squaredDistanceTo(player) < 81.0D)) { done(context, band, player); return; }
			context.assertTrue(out[0] || context.getTick() < 80L, "still burning");
			context.assertTrue(context.getTick() < 310L, "did not come back for the player: " + band.stream().map(one -> one.getPos().subtract(context.getAbsolute(Vec3d.ZERO)) + " " + one.getTarget()).toList());
		});
	}

	@GameTest(templateName = ARENA, batchId = "band_burning_dry", tickLimit = 120, required = true)
	public void withoutWaterTheyKeepAfterThePlayer(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 20.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = new ArrayList<>(List.of(body(context, ModEntities.PACK_CROSSED, 11.5D, 15.5D)));
		band.getFirst().setTarget(player);
		context.runAtTick(5L, () -> band.getFirst().setOnFireFor(15.0F));
		context.runAtEveryTick(() -> {
			if (band.getFirst().squaredDistanceTo(player) < 9.0D) { done(context, band, player); return; }
			context.assertTrue(context.getTick() < 110L, "stopped without a reason");
		});
	}

	/** Lava runs out between the player and those around the player. They give way to it and stay in the fight. */
	@GameTest(templateName = ARENA, batchId = "band_lava", tickLimit = 330, required = true)
	public void nobodyStandsInLavaThatComesTowardsThem(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 18.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 4; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 10.5D, 12.5D + 2 * i)); }
		band.forEach(one -> one.setTarget(player));
		context.runAtTick(40L, () -> {
			context.setBlockState(new BlockPos(14, 2, 14), Blocks.LAVA);
			context.setBlockState(new BlockPos(14, 2, 17), Blocks.LAVA);
		});
		context.runAtEveryTick(() -> {
			for (Crossed one : band) { context.assertTrue(!one.isInLava() && !one.isOnFire(), "in the lava at " + one.getPos().subtract(context.getAbsolute(Vec3d.ZERO)) + " tick " + context.getTick()); }
			if (context.getTick() == 320L) {
				context.assertTrue(band.stream().filter(one -> one.squaredDistanceTo(player) < 16.0D).count() >= 2, "too afraid to fight");
				done(context, band, player);
			}
		});
	}

	/** An archer came nearer than archers like it, backed off, came nearer again, and turned round each time. */
	@GameTest(templateName = ARENA, batchId = "band_archer_turns", tickLimit = 260, required = true)
	public void anArcherInFrontOfAStandingPlayerDoesNotSpin(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 27.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = List.of(body(context, ModEntities.PACK_CROSSED, 4.5D, 15.5D));
		band.getFirst().assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		band.getFirst().equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.BOW));
		band.getFirst().setTarget(player);
		Turning turning = new Turning(band);
		context.runAtEveryTick(() -> {
			turning.watch(context);
			if (context.getTick() == 250L) {
				context.assertTrue(band.getFirst().squaredDistanceTo(player) < 21.0D * 21.0D, "never came into range");
				done(context, band, player);
			}
		});
	}

	/** The game runs a goal every other tick unless told otherwise. Their reload took twice as long as it says. */
	@GameTest(templateName = ARENA, batchId = "band_archer_reload", tickLimit = 260, required = true)
	public void anArcherReloadsAsFastAsItSays(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 24.5D, 15.5D);
		player.setInvulnerable(true);
		Crossed archer = archer(context, 11.5D, player);
		List<Long> shots = new ArrayList<>();
		java.util.Set<UUID> seen = new java.util.HashSet<>();
		context.runAtEveryTick(() -> {
			context.getWorld().getEntitiesByClass(net.minecraft.entity.projectile.PersistentProjectileEntity.class, archer.getBoundingBox().expand(24.0D), arrow -> arrow.getOwner() == archer)
					.forEach(arrow -> { if (seen.add(arrow.getUuid())) { shots.add(context.getTick()); } });
			if (shots.size() == 3) {
				int most = archer.getRangedAttackWarmupTicks() + archer.getRangedAttackCooldownTicks() + 12 + 4;
				context.assertTrue(shots.get(2) - shots.get(0) <= 2 * most, "shots at " + shots + ", at most " + most + " apart");
				done(context, List.of(archer), player);
			}
		});
	}

	/** At the very edge of their range the next step back of the player broke off every shot. */
	@GameTest(templateName = ARENA, batchId = "band_archer_well_in_range", tickLimit = 220, required = true)
	public void anArcherComesWellIntoRange(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 27.5D, 15.5D);
		player.setInvulnerable(true);
		Crossed archer = archer(context, 3.5D, player);
		context.runAtTick(200L, () -> {
			double off = archer.distanceTo(player);
			context.assertTrue(off < 18.0D && off > 8.0D, "stands " + off + " blocks off");
			done(context, List.of(archer), player);
		});
	}

	private static Crossed archer(TestContext context, double x, PlayerEntity player) {
		Crossed archer = body(context, ModEntities.PACK_CROSSED, x, 15.5D);
		archer.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		archer.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.BOW));
		archer.setTarget(player);
		return archer;
	}

	/** They got into the pool, and stood there at the edge until the lava ran over it. */
	@GameTest(templateName = ARENA, batchId = "band_lava_over_the_pool", tickLimit = 410, required = true)
	public void whoIsInThePoolGetsAwayFromLavaThatRunsOverIt(TestContext context) {
		floor(context);
		for (int x = 9; x <= 13; x++) { for (int z = 20; z <= 23; z++) { context.setBlockState(new BlockPos(x, 1, z), Blocks.WATER); } }
		PlayerEntity player = player(context, 22.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = List.of(body(context, ModEntities.PACK_CROSSED, 12.5D, 20.5D), body(context, ModEntities.PACK_CROSSED, 11.5D, 22.5D));
		context.setBlockState(new BlockPos(16, 2, 15), Blocks.LAVA);
		context.setBlockState(new BlockPos(15, 2, 19), Blocks.LAVA);
		context.runAtTick(50L, () -> band.forEach(one -> {
			Vec3d mark = context.getAbsolute(new Vec3d(13.1D - band.indexOf(one), 1.2D, 20.35D));
			one.refreshPositionAndAngles(mark.x, mark.y, mark.z, 180.0F, 0.0F);
			one.setTarget(player);
		}));
		context.runAtEveryTick(() -> {
			for (Crossed one : band) { context.assertTrue(!one.isInLava(), "the lava ran over number " + band.indexOf(one) + " at " + one.getPos().subtract(context.getAbsolute(Vec3d.ZERO)) + ", tick " + context.getTick()); }
			if (context.getTick() > 100L && band.stream().allMatch(one -> one.squaredDistanceTo(player) < 64.0D)) { done(context, band, player); return; }
			context.assertTrue(context.getTick() < 400L, "never came out of the pool");
		});
	}

	/** With others in the way the archer chose a place beyond the player, turned back half way there, and set out again. */
	@GameTest(templateName = ARENA, batchId = "band_archer_lane", tickLimit = 40, required = true)
	public void anArcherDoesNotLookForAPlaceRightPastThePlayer(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 15.5D, 15.5D);
		List<Crossed> band = new ArrayList<>();
		Crossed archer = body(context, ModEntities.PACK_CROSSED, 6.5D, 15.5D);
		band.add(archer);
		// A half ring of them on the archer's side.
		for (int turn = -75; turn <= 75; turn += 15) {
			double angle = Math.toRadians(turn);
			band.add(body(context, ModEntities.PACK_CROSSED, 15.5D - 3.0D * Math.cos(angle), 15.5D + 3.0D * Math.sin(angle)));
		}
		band.forEach(one -> one.setAiDisabled(true));
		archer.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED);
		context.runAtTick(3L, () -> {
			CrossedFireLane.findClearStand(archer, player).ifPresent(stand -> {
				Vec3d from = archer.getPos(), way = Vec3d.ofBottomCenter(stand).subtract(from);
				for (double along = 0.0D; along <= 1.0D; along += 0.05D) {
					double gap = from.add(way.multiply(along)).distanceTo(player.getPos());
					context.assertTrue(gap > 6.0D, "the way to " + way + " leads past the player at " + gap);
				}
			});
			done(context, band, player);
		});
	}

	/** Lava between them and the player. Each step back from it turned them round, and the next one towards the player again. */
	@GameTest(templateName = ARENA, batchId = "band_lava_turns", tickLimit = 260, required = true)
	public void nobodySpinsInFrontOfLava(TestContext context) {
		floor(context);
		PlayerEntity player = player(context, 22.5D, 15.5D);
		player.setInvulnerable(true);
		List<Crossed> band = new ArrayList<>();
		for (int i = 0; i < 6; i++) { band.add(body(context, ModEntities.PACK_CROSSED, 9.5D - i, 13.5D + i % 3 * 2)); }
		band.forEach(one -> one.setTarget(player));
		boolean[] poured = {false};
		Turning turning = new Turning(band);
		context.runAtEveryTick(() -> {
			if (!poured[0] && band.stream().filter(one -> one.squaredDistanceTo(player) < 64.0D).count() >= 2) {
				poured[0] = true;
				band.stream().sorted(Comparator.comparingDouble(player::squaredDistanceTo)).limit(2).map(Crossed::getBlockPos).toList()
						.forEach(pos -> context.getWorld().setBlockState(pos, Blocks.LAVA.getDefaultState()));
			}
			turning.watch(context);
			if (context.getTick() == 250L) {
				context.assertTrue(poured[0], "nobody came near");
				done(context, band, player);
			}
		});
	}

	/** One step from the pool, with the corner of it on fire, they were led away from the water again instead of straight in. */
	@GameTest(templateName = ARENA, batchId = "band_pool_edge", tickLimit = 60, required = true)
	public void whoBurnsBesideThePoolStepsStraightIn(TestContext context) {
		floor(context);
		for (int x = 9; x <= 13; x++) { for (int z = 20; z <= 23; z++) { context.setBlockState(new BlockPos(x, 1, z), Blocks.WATER); } }
		PlayerEntity player = player(context, 24.5D, 12.5D);
		player.setInvulnerable(true);
		List<Crossed> band = List.of(body(context, ModEntities.PACK_CROSSED, 17.5D, 20.5D));
		Crossed one = band.getFirst();
		one.setTarget(player);
		one.setOnFireFor(15.0F);
		context.runAtTick(6L, () -> {
			context.setBlockState(new BlockPos(14, 1, 20), Blocks.SOUL_SAND);
			context.setBlockState(new BlockPos(14, 2, 20), Blocks.SOUL_FIRE);
			Vec3d edge = context.getAbsolute(new Vec3d(14.35D, 2.0D, 21.45D));
			one.refreshPositionAndAngles(edge.x, edge.y, edge.z, 135.0F, 0.0F);
		});
		context.runAtEveryTick(() -> {
			if (context.getTick() < 7L) { return; }
			Vec3d at = one.getPos().subtract(context.getAbsolute(Vec3d.ZERO));
			context.assertTrue(Math.abs(at.x) < 14.9D || context.getTick() < 8L, "led away from the water, at " + at + " tick " + context.getTick());
			if (one.isTouchingWater()) { done(context, band, player); return; }
			context.assertTrue(context.getTick() < 30L, "still beside the water at " + at);
		});
	}

	/** Nobody turns right round within two seconds while there is one standing player to look at. */
	private static final class Turning {
		private static final int WINDOW = 40;
		private final List<Crossed> band;
		private final float[] last;
		private final float[][] turned;

		Turning(List<Crossed> band) {
			this.band = band;
			this.last = new float[band.size()];
			this.turned = new float[band.size()][WINDOW];
		}

		void watch(TestContext context) {
			int tick = (int) context.getTick();
			for (int i = 0; i < this.band.size(); i++) {
				Crossed one = this.band.get(i);
				if (tick > 5) { this.turned[i][tick % WINDOW] = MathHelper.wrapDegrees(one.bodyYaw - this.last[i]); }
				this.last[i] = one.bodyYaw;
				float net = 0.0F;
				for (float turn : this.turned[i]) { net += turn; }
				context.assertTrue(!one.isAlive() || Math.abs(net) < 360.0F, "number " + i + " turned " + (int) net + " degrees in two seconds, tick " + tick);
			}
		}
	}

	// -------------------------------------------------------------- fixtures

	/** One crew whose leader stands behind the others, so that whoever answers has to leave them. */
	private static List<Crossed> group(TestContext context, int size, double x) {
		List<Crossed> group = new ArrayList<>();
		UUID crew = UUID.randomUUID();
		for (int i = 0; i < size; i++) { group.add(body(context, ModEntities.PACK_CROSSED, x - i % 2, 8.5D + i * 1.5D)); }
		Crossed leader = group.getLast();
		for (Crossed one : group) { one.restoreCrewMembership(crew, leader.getUuid(), one == leader ? CrewRole.LEADER : CrewRole.NORMAL); }
		return group;
	}

	private static double openSide(PlayerEntity player, List<Crossed> band) {
		double[] at = band.stream().filter(one -> one.isAlive() && one.squaredDistanceTo(player) < 25.0D)
				.mapToDouble(one -> Math.toDegrees(Math.atan2(one.getZ() - player.getZ(), one.getX() - player.getX()))).sorted().toArray();
		if (at.length == 0) { return 360.0D; }
		double widest = at[0] + 360.0D - at[at.length - 1];
		for (int i = 1; i < at.length; i++) { widest = Math.max(widest, at[i] - at[i - 1]); }
		return widest;
	}

	private static void done(TestContext context, List<Crossed> band, PlayerEntity player) {
		band.forEach(Crossed::discard);
		player.discard();
		context.complete();
	}

	static void floor(TestContext context) {
		for (int x = 0; x <= 31; x++) {
			for (int z = 0; z <= 31; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
				for (int y = 2; y < 7; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
			}
		}
		// The arena reaches into chunks the test itself does not keep going. Whoever steps into one of those stands still.
		for (int x = 0; x <= 31; x += 15) {
			for (int z = 0; z <= 31; z += 15) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	static Crossed body(TestContext context, EntityType<? extends Crossed> type, double x, double z) {
		Crossed one = context.spawnEntity(type, new BlockPos((int) x, 2, (int) z));
		GameTestEntityAccess.restoreDefaultGoals(one);
		GameTestEntityAccess.clearTargetGoals(one);
		Vec3d at = context.getAbsolute(new Vec3d(x, 2.0D, z));
		one.refreshPositionAndAngles(at.x, at.y, at.z, -90.0F, 0.0F);
		one.setOnGround(true);
		one.setPersistent();
		return one;
	}

	static PlayerEntity player(TestContext context, double x, double z) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		Vec3d at = context.getAbsolute(new Vec3d(x, 2.0D, z));
		player.refreshPositionAndAngles(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}
}
