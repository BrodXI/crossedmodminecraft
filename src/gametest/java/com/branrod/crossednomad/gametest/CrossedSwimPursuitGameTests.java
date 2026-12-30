package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.registry.ModEntities;

import java.util.function.IntFunction;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Drowned-style water pursuit for Hunter tier and above: a tank nine blocks deep with a dry shelf at each end. */
public final class CrossedSwimPursuitGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	/** Lowest dry cell above the shelves; the water's top block is one below. */
	private static final int SHORE = 11;
	private static final double SURFACE = SHORE - 1.5D;
	/** Feet may pass this far over the bank on the way out; the push out of the water threw them 0.7 up. */
	private static final double HOP = 0.4D;
	private static final double LANE = 7.5D;
	/** A player treading water without sprinting, blocks per tick. */
	private static final double TREADING = 0.098D;

	@GameTest(templateName = ARENA, batchId = "swim_named_surface", tickLimit = 200, required = true)
	public void namedCatchesASwimmerOnTheSurface(TestContext context) {
		chase(context, ModEntities.NAMED_CREW_CROSSED, tick -> new Vec3d(Math.min(25.5D, 14.0D + TREADING * tick), SURFACE, LANE), 190);
	}

	@GameTest(templateName = ARENA, batchId = "swim_hunter_surface", tickLimit = 200, required = true)
	public void hunterCatchesASwimmerOnTheSurface(TestContext context) {
		chase(context, ModEntities.HUNTER_CROSSED, tick -> new Vec3d(Math.min(25.5D, 14.0D + TREADING * tick), SURFACE, LANE), 190);
	}

	@GameTest(templateName = ARENA, batchId = "swim_named_dive", tickLimit = 200, required = true)
	public void namedDivesToASubmergedPlayer(TestContext context) {
		chase(context, ModEntities.NAMED_CREW_CROSSED, tick -> new Vec3d(20.5D, 3.0D, LANE), 190);
	}

	@GameTest(templateName = ARENA, batchId = "swim_hunter_dive", tickLimit = 200, required = true)
	public void hunterDivesToASubmergedPlayer(TestContext context) {
		chase(context, ModEntities.HUNTER_CROSSED, tick -> new Vec3d(20.5D, 3.0D, LANE), 190);
	}

	/** Reached and struck within the limit, level in the water, never bobbing, building or digging. */
	private static void chase(TestContext context, EntityType<? extends Crossed> type, IntFunction<Vec3d> route, int limit) {
		tank(context);
		PlayerEntity player = player(context, route.apply(0));
		Crossed pursuer = pursuer(context, type, player);
		int[] swam = {0};
		int[] bobs = {0};
		double[] lastRise = {0.0D};
		context.runAtEveryTick(() -> {
			place(context, player, route.apply((int) context.getTick()));
			double rise = pursuer.getVelocity().y;
			if (pursuer.isSwimming()) {
				swam[0]++;
				if (Math.abs(rise) > 0.03D) {
					if (rise * lastRise[0] < 0.0D) { bobs[0]++; }
					lastRise[0] = rise;
				}
			}
			String state = context.getRelative(pursuer.getPos()) + " swam=" + swam[0] + " bobs=" + bobs[0] + " "
					+ pursuer.getTraversalGoal().getDebugSummary();
			if (pursuer.handSwinging && pursuer.isTouchingWater() && pursuer.distanceTo(player) < 2.5F) {
				context.assertTrue(swam[0] > 15, "reached the player without a swimming posture: " + state);
				context.assertTrue(bobs[0] <= 3, "bobbed on the way: " + state);
				finish(context, pursuer, player);
			} else if (context.getTick() >= limit) {
				context.throwGameTestException("never reached the swimmer: " + state);
			}
		});
	}

	/** The only way through is a two-block-high gap near the bottom. */
	@GameTest(templateName = ARENA, batchId = "swim_wall", tickLimit = 360, required = true)
	public void findsTheGapUnderAnUnderwaterWall(TestContext context) {
		tank(context);
		for (int x = 15; x <= 16; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = 1; y <= SHORE + 2; y++) {
					if (z < 9 || z > 11 || y < 3 || y > 5) { context.setBlockState(new BlockPos(x, y, z), Blocks.STONE); }
				}
			}
		}
		PlayerEntity player = player(context, new Vec3d(22.5D, SURFACE, LANE));
		Crossed pursuer = pursuer(context, ModEntities.HUNTER_CROSSED, player);
		context.runAtEveryTick(() -> {
			if (pursuer.squaredDistanceTo(player) < 4.0D) {
				context.assertEquals(pursuer.getHealth(), pursuer.getMaxHealth(), "it must not drown on the way");
				finish(context, pursuer, player);
			} else if (context.getTick() >= 350L) {
				context.throwGameTestException("lost behind the wall at " + context.getRelative(pursuer.getPos()) + " "
						+ pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Land, water and land again behind a player who never stops; the bank is climbed without a pause. */
	@GameTest(templateName = ARENA, batchId = "swim_ashore", tickLimit = 260, required = true)
	public void followsAcrossAndOutWithoutStopping(TestContext context) {
		tank(context);
		PlayerEntity player = player(context, new Vec3d(12.0D, SURFACE, LANE));
		Crossed pursuer = pursuer(context, ModEntities.NAMED_CREW_CROSSED, player);
		int[] still = {0};
		Vec3d[] last = {pursuer.getPos()};
		double[] highest = {0.0D};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			// The jump in from the near shelf does not count.
			if (context.getRelative(pursuer.getPos()).x > 20.0D) { highest[0] = Math.max(highest[0], context.getRelative(pursuer.getPos()).y); }
			double x = Math.min(30.5D, 12.0D + 0.15D * tick);
			place(context, player, new Vec3d(x, x >= 26.0D ? SHORE : SURFACE, LANE));
			if (tick > 20L && pursuer.squaredDistanceTo(player) > 6.0D
					&& pursuer.getPos().distanceTo(last[0]) < 0.04D) { still[0]++; }
			last[0] = pursuer.getPos();
			if (context.getRelative(pursuer.getPos()).x > 27.0D && pursuer.isOnGround() && !pursuer.isTouchingWater()) {
				context.assertTrue(still[0] <= 8, "hesitated for " + still[0] + " ticks between water and land");
				context.assertFalse(pursuer.isSwimming(), "it must stand up again ashore");
				context.assertTrue(highest[0] <= SHORE + HOP, "hopped " + (highest[0] - SHORE) + " over the bank");
				finish(context, pursuer, player);
			} else if (tick >= 250L) {
				context.throwGameTestException("did not follow ashore: " + context.getRelative(pursuer.getPos()) + " "
						+ pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Aiming at the dry cell from afar lifted it out over the shallows, where it fell back and swam away again. */
	@GameTest(templateName = ARENA, batchId = "swim_ramped_bank", tickLimit = 160, required = true)
	public void climbsARampedBankWithoutTurningBack(TestContext context) {
		tank(context);
		// Four, three, two and one blocks of water, then the shore.
		for (int x = 22; x <= 25; x++) {
			for (int y = 1; y < SHORE - 26 + x; y++) {
				for (int z = 1; z <= 14; z++) { context.setBlockState(new BlockPos(x, y, z), Blocks.STONE); }
			}
		}
		PlayerEntity player = player(context, new Vec3d(30.5D, SHORE, LANE));
		Crossed pursuer = pursuer(context, ModEntities.NAMED_CREW_CROSSED, player);
		pursuer.refreshPositionAndAngles(context.getAbsolute(new Vec3d(12.5D, SURFACE, LANE)), -90.0F, 0.0F);
		double[] farthest = {12.5D};
		double[] highest = {0.0D};
		context.runAtEveryTick(() -> {
			// Pacing the shore keeps the route fresh, so a search can start from wherever the body hovers.
			place(context, player, new Vec3d(28.75D + 1.75D * Math.sin(context.getTick() * 0.12D), SHORE, LANE));
			Vec3d at = context.getRelative(pursuer.getPos());
			farthest[0] = Math.max(farthest[0], at.x);
			highest[0] = Math.max(highest[0], at.y);
			String state = at + " farthest=" + farthest[0] + " tick=" + context.getTick() + " "
					+ pursuer.getTraversalGoal().getDebugSummary();
			context.assertTrue(at.x > farthest[0] - 0.3D, "turned back from the bank: " + state);
			context.assertTrue(context.getTick() < 5L || at.x > 24.0D || pursuer.isTouchingWater(),
					"rose out of the water before the bank: " + state);
			if (at.x > 26.3D && pursuer.isOnGround() && !pursuer.isTouchingWater()) {
				context.assertTrue(highest[0] <= SHORE + HOP, "hopped " + (highest[0] - SHORE) + " over the bank");
				finish(context, pursuer, player);
			} else if (context.getTick() >= 120L) {
				context.throwGameTestException("did not climb the ramped bank in time: " + state);
			}
		});
	}

	@GameTest(templateName = ARENA, batchId = "swim_named_slab_bank", tickLimit = 260, required = true)
	public void namedLeavesOverAHalfBlockBankWithoutFloating(TestContext context) { slabBank(context, ModEntities.NAMED_CREW_CROSSED); }

	@GameTest(templateName = ARENA, batchId = "swim_hunter_slab_bank", tickLimit = 260, required = true)
	public void hunterLeavesOverAHalfBlockBankWithoutFloating(TestContext context) { slabBank(context, ModEntities.HUNTER_CROSSED); }

	/** Come out on the very edge of the slabs, it took them for a void and stood there for good. */
	@GameTest(templateName = ARENA, batchId = "swim_named_slab_edge", tickLimit = 120, required = true)
	public void namedWalksOnFromTheEdgeOfASlabBank(TestContext context) {
		slabs(context);
		PlayerEntity player = player(context, new Vec3d(30.5D, SHORE + 0.5D, LANE));
		Crossed pursuer = pursuer(context, ModEntities.NAMED_CREW_CROSSED, player);
		pursuer.refreshPositionAndAngles(context.getAbsolute(new Vec3d(26.03D, SHORE + 0.5D, LANE)), -90.0F, 0.0F);
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(pursuer.getPos());
			if (at.x > 28.0D) {
				finish(context, pursuer, player);
			} else if (context.getTick() >= 110L) {
				context.throwGameTestException("stood still on the slabs: " + at + " " + pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Between high walls, out over slabs. Lifted a little every tick on its way across, it rose almost a block over the bank. */
	private static void slabBank(TestContext context, EntityType<? extends Crossed> type) {
		slabs(context);
		double bank = SHORE + 0.5D;
		PlayerEntity player = player(context, new Vec3d(30.5D, bank, LANE));
		Crossed pursuer = pursuer(context, type, player);
		pursuer.refreshPositionAndAngles(context.getAbsolute(new Vec3d(12.5D, SURFACE, LANE)), -90.0F, 0.0F);
		double[] highest = {0.0D};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(pursuer.getPos());
			highest[0] = Math.max(highest[0], at.y);
			String state = at + " highest=" + highest[0] + " tick=" + context.getTick() + " " + pursuer.getTraversalGoal().getDebugSummary();
			context.assertTrue(highest[0] <= bank + HOP, "rose " + (highest[0] - bank) + " over the bank: " + state);
			if (at.x > 26.3D && pursuer.isOnGround() && !pursuer.isTouchingWater()) {
				finish(context, pursuer, player);
			} else if (context.getTick() >= 250L) {
				context.throwGameTestException("did not get out over the slabs: " + state);
			}
		});
	}

	/** It pushed at a pillar dropped into its route until the stall timer ran out. */
	@GameTest(templateName = ARENA, batchId = "swim_route_blocked", tickLimit = 200, required = true)
	public void swimsRoundAPillarPlacedInItsRoute(TestContext context) {
		tank(context);
		PlayerEntity player = player(context, new Vec3d(29.5D, SHORE, LANE));
		Crossed pursuer = pursuer(context, ModEntities.NAMED_CREW_CROSSED, player);
		pursuer.refreshPositionAndAngles(context.getAbsolute(new Vec3d(14.5D, SURFACE - 1.0D, LANE)), -90.0F, 0.0F);
		int[] pillar = {-1};
		int[] still = {0};
		Vec3d[] last = {pursuer.getPos()};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(pursuer.getPos());
			// Straight after the search, when the next one is furthest away.
			if (pillar[0] < 0 && pursuer.isSwimPursuing() && pursuer.getTraversalGoal().getSwimRouteSearches() > 0) {
				pillar[0] = (int) Math.floor(at.x) + 2;
				for (int y = 1; y <= SHORE + 3; y++) { context.setBlockState(new BlockPos(pillar[0], y, 7), Blocks.BEDROCK); }
			}
			if (pillar[0] >= 0 && at.x < 25.0D && pursuer.getPos().distanceTo(last[0]) < 0.04D) { still[0]++; }
			last[0] = pursuer.getPos();
			String state = at + " still=" + still[0] + " pillar=" + pillar[0] + " " + pursuer.getTraversalGoal().getDebugSummary();
			context.assertTrue(still[0] <= 8, "kept pushing at the pillar: " + state);
			if (at.x > 26.3D && pursuer.isOnGround() && !pursuer.isTouchingWater()) {
				context.assertTrue(pillar[0] >= 0, "the route was never blocked: " + state);
				finish(context, pursuer, player);
			} else if (context.getTick() >= 190L) {
				context.throwGameTestException("did not get round the pillar: " + state);
			}
		});
	}

	/** It stopped to aim as soon as it could see its target and floated there for the rest of the chase. */
	@GameTest(templateName = ARENA, batchId = "swim_archer", tickLimit = 200, required = true)
	public void anArcherInTheWaterSwimsInsteadOfTreadingWater(TestContext context) {
		tank(context);
		PlayerEntity player = player(context, new Vec3d(21.5D, SURFACE, LANE));
		Crossed pursuer = pursuer(context, ModEntities.HUNTER_CROSSED, player);
		pursuer.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		pursuer.setRangedShotsRemaining(8);
		context.assertTrue(pursuer.canUseRangedAttack(), "the fixture needs a working archer");
		pursuer.refreshPositionAndAngles(context.getAbsolute(new Vec3d(8.5D, SURFACE - 1.0D, LANE)), -90.0F, 0.0F);
		context.runAtEveryTick(() -> {
			if (pursuer.squaredDistanceTo(player) < 4.0D) {
				finish(context, pursuer, player);
			} else if (context.getTick() >= 190L) {
				context.throwGameTestException("floated instead of chasing: " + context.getRelative(pursuer.getPos()) + " "
						+ pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** They have lungs like a player's, so a long wait at the bottom brings them up instead of killing them. */
	@GameTest(templateName = ARENA, batchId = "swim_breath", tickLimit = 520, required = true)
	public void surfacesForAirInsteadOfDrowning(TestContext context) {
		tank(context);
		PlayerEntity player = player(context, new Vec3d(18.5D, 2.0D, LANE));
		Crossed pursuer = pursuer(context, ModEntities.HUNTER_CROSSED, player);
		context.runAtTick(500L, () -> {
			context.assertEquals(pursuer.getHealth(), pursuer.getMaxHealth(), "it drowned chasing a diver");
			finish(context, pursuer, player);
		});
	}

	@GameTest(templateName = ARENA, batchId = "swim_lower_tier", tickLimit = 160, required = true)
	public void tiersBelowHunterStillPaddle(TestContext context) {
		tank(context);
		PlayerEntity player = player(context, new Vec3d(22.5D, SURFACE, LANE));
		Crossed pack = pursuer(context, ModEntities.PACK_CROSSED, player);
		Crossed scattered = pursuer(context, ModEntities.SCATTERED_CROSSED, player);
		context.runAtEveryTick(() -> {
			for (Crossed crossed : new Crossed[] {pack, scattered}) {
				context.assertFalse(crossed.isSwimming() || crossed.isSwimPursuing(), "the lower tiers must not swim");
			}
		});
		context.runAtTick(150L, () -> {
			scattered.discard();
			finish(context, pack, player);
		});
	}

	/** The tank with high walls along it and slabs on the far shelf. */
	private static void slabs(TestContext context) {
		tank(context);
		for (int x = 0; x < 32; x++) {
			for (int y = SHORE; y <= SHORE + 4; y++) {
				context.setBlockState(new BlockPos(x, y, 0), Blocks.STONE);
				context.setBlockState(new BlockPos(x, y, 15), Blocks.STONE);
			}
			for (int z = 1; x >= 26 && z <= 14; z++) { context.setBlockState(new BlockPos(x, SHORE, z), Blocks.STONE_SLAB); }
		}
	}

	private static void tank(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				boolean water = x >= 6 && x <= 25 && z >= 1 && z <= 14;
				for (int y = 0; y < SHORE; y++) {
					context.setBlockState(new BlockPos(x, y, z), water && y > 0 ? Blocks.WATER : Blocks.STONE);
				}
			}
		}
	}

	private static PlayerEntity player(TestContext context, Vec3d at) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		place(context, player, at);
		return player;
	}

	private static void place(TestContext context, PlayerEntity player, Vec3d at) {
		player.refreshPositionAndAngles(context.getAbsolute(at), -90.0F, 0.0F);
		player.setOnGround(at.y >= SHORE);
		// Mock players are not ticked, and the pursuit asks whether they are in water.
		player.baseTick();
	}

	private static Crossed pursuer(TestContext context, EntityType<? extends Crossed> type, PlayerEntity player) {
		Crossed crossed = context.spawnEntity(type, new BlockPos(2, SHORE, 7));
		GameTestEntityAccess.restoreDefaultGoals(crossed);
		GameTestEntityAccess.clearTargetGoals(crossed);
		crossed.refreshPositionAndAngles(context.getAbsolute(new Vec3d(2.5D, SHORE, LANE)), -90.0F, 0.0F);
		crossed.setOnGround(true);
		crossed.setPersistent();
		crossed.setTarget(player);
		return crossed;
	}

	private static void finish(TestContext context, Crossed pursuer, PlayerEntity player) {
		context.assertTrue(pursuer.getTraversalGoal().getConstructionStarts() == 0
				&& pursuer.getTraversalGoal().getBreachStarts() == 0, "a swimming chase must never edit terrain");
		pursuer.discard();
		player.discard();
		context.complete();
	}
}
