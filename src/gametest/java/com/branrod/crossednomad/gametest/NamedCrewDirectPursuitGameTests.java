package com.branrod.crossednomad.gametest;

import java.util.function.IntUnaryOperator;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Ground chases at real player speeds. The walker, descent and ascent cases failed while pursuit only
 * followed block waypoints; the wall case is a guard that already held.
 */
public final class NamedCrewDirectPursuitGameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET =
			ChunkTicketType.create("crossed_direct_pursuit", java.util.Comparator.comparingLong(ChunkPos::toLong), 600);
	/** Vanilla player walking speed, blocks per tick. */
	private static final double WALK = 0.2158D;
	private static final int LANE = 7;

	/** The path ended a block behind a moving player and then idled until the next probe: never a catch. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_walker", tickLimit = 130, required = true)
	public void runsDownAPlayerWalkingAwayOnFlatGround(TestContext context) {
		lane(context, x -> 2, false);
		PlayerEntity player = player(context, 7.5D, 2);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 2.5D, 2, player);
		context.runAtEveryTick(() -> {
			double x = Math.min(29.5D, 7.5D + WALK * context.getTick());
			player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, 2.0D, LANE + 0.5D)), -90.0F, 0.0F);
			player.setOnGround(true);
			double gap = x - context.getRelative(named.getPos()).x;
			if (gap <= 2.0D && x < 29.0D) {
				finish(context, named, player);
			} else if (x >= 29.0D) {
				context.throwGameTestException("a walking player was never caught on open ground; gap=" + gap
						+ " " + named.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Mob air control halved the pace at every step, and foliage overhead must not hide the step below. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_descent", tickLimit = 160, required = true)
	public void keepsRunningDownStepsBeneathFoliage(TestContext context) {
		descend(context, ModEntities.NAMED_CREW_CROSSED, 0.225D);
	}

	/** Hunters have a slower base speed but must carry it down the same steps. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_hunter_descent", tickLimit = 160, required = true)
	public void hunterKeepsRunningDownSteps(TestContext context) {
		descend(context, ModEntities.HUNTER_CROSSED, 0.195D);
	}

	private static void descend(TestContext context, EntityType<? extends Crossed> type, double minimumPace) {
		lane(context, x -> 12 - Math.max(0, Math.min(8, (x - 6) / 2)), true);
		PlayerEntity player = player(context, 28.5D, 4);
		Crossed pursuer = pursuer(context, type, 2.5D, 12, player);
		long[] entered = {-1L};
		int[] takeoffs = {0};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(pursuer.getPos());
			if (pursuer.getVelocity().y > 0.2D) { takeoffs[0]++; }
			if (entered[0] < 0L && at.x >= 7.0D) { entered[0] = context.getTick(); }
			if (at.x >= 23.0D) {
				double pace = 16.0D / (context.getTick() - entered[0]);
				context.assertTrue(pace >= minimumPace && takeoffs[0] == 0,
						"descending pursuit lost its momentum: pace=" + pace + " jumps=" + takeoffs[0]);
				finish(context, pursuer, player);
			} else if (context.getTick() == 155L) {
				context.throwGameTestException("descent stalled at " + at + " " + pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/** Vanilla jumps only after the body is stopped by the face; a runner jumps before reaching it. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_ascent", tickLimit = 180, required = true)
	public void jumpsOntoStepsWithoutRunningIntoTheirFaces(TestContext context) {
		lane(context, x -> 2 + Math.max(0, Math.min(5, (x - 4) / 4)), false);
		PlayerEntity player = player(context, 28.5D, 7);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 2.5D, 2, player);
		long[] entered = {-1L};
		int[] blocked = {0};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(named.getPos());
			if (entered[0] < 0L && at.x >= 5.0D) { entered[0] = context.getTick(); }
			if (named.horizontalCollision) { blocked[0]++; }
			if (at.x >= 25.0D) {
				double pace = 20.0D / (context.getTick() - entered[0]);
				context.assertTrue(blocked[0] == 0 && pace >= 0.21D,
						"uphill pursuit kept hitting ledges: blockedTicks=" + blocked[0] + " pace=" + pace);
				finish(context, named, player);
			} else if (context.getTick() == 175L) {
				context.throwGameTestException("ascent stalled at " + at + " blockedTicks=" + blocked[0]);
			}
		});
	}

	/** Named braked at a shoreline as if the water were a void, and never followed a player into a lake. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_named_lake", tickLimit = 460, required = true)
	public void namedSwimsAfterAPlayerAndClimbsOut(TestContext context) {
		crossLake(context, ModEntities.NAMED_CREW_CROSSED);
	}

	/** Every other type entered the water and was at once ordered back out of it. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_hunter_lake", tickLimit = 460, required = true)
	public void hunterSwimsAfterAPlayerAndClimbsOut(TestContext context) {
		crossLake(context, ModEntities.HUNTER_CROSSED);
	}

	/** A player floats mid-lake until reached, then leaves by the far shore. Nothing may be built or dug. */
	private static void crossLake(TestContext context, EntityType<? extends Crossed> type) {
		lane(context, x -> 3, false);
		for (int x = 10; x <= 19; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 0, z), Blocks.STONE);
				context.setBlockState(new BlockPos(x, 1, z), Blocks.WATER);
				context.setBlockState(new BlockPos(x, 2, z), Blocks.WATER);
			}
		}
		PlayerEntity player = player(context, 15.5D, 3);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(15.5D, 1.6D, LANE + 0.5D)), 0.0F, 0.0F);
		Crossed pursuer = pursuer(context, type, 5.5D, 3, player);
		int budget = pursuer.getBuildBlocksAvailable();
		boolean[] reached = {false};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(pursuer.getPos());
			context.assertEquals(pursuer.getBuildBlocksAvailable(), budget, "a swimmable lake must not be bridged");
			if (!reached[0] && pursuer.isTouchingWater() && pursuer.squaredDistanceTo(player) < 4.0D) {
				reached[0] = true;
				player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(24.5D, 3.0D, LANE + 0.5D)), 0.0F, 0.0F);
				player.setOnGround(true);
			}
			if (reached[0] && at.x >= 21.0D && pursuer.isOnGround()) {
				finish(context, pursuer, player);
			} else if (context.getTick() == 455L) {
				context.throwGameTestException("pursuit stopped at the water: " + at + " reachedPlayer=" + reached[0] + " "
						+ pursuer.getTraversalGoal().getDebugSummary());
			}
		});
	}

	/**
	 * Across a wide lake vanilla only sees partial routes and took whichever ended nearest, usually a swim.
	 * Swimming is about seven times slower than running, so the dry way round has to win from the start.
	 */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_shore", tickLimit = 520, required = true)
	public void runsRoundAWideLakeInsteadOfSwimmingIt(TestContext context) {
		// The lake is longer than the arena, so it stands on its own platform high above it.
		wideLake(context, true);
		PlayerEntity player = player(context, 60.5D, WIDE_FEET);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(60.5D, WIDE_FEET - 1.0D, 34.5D)), 0.0F, 0.0F);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 6.5D, 2, player);
		named.refreshPositionAndAngles(context.getAbsolute(new Vec3d(14.5D, WIDE_FEET, 34.5D)), -90.0F, 0.0F);
		int[] wetTicks = {0};
		context.runAtEveryTick(() -> {
			if (named.isTouchingWater()) { wetTicks[0]++; }
			boolean reached = named.squaredDistanceTo(player) < 9.0D;
			if (!reached && context.getTick() < 515L) { return; }
			String at = context.getRelative(named.getPos()) + " " + named.getTraversalGoal().getDebugSummary();
			wideLake(context, false);
			context.assertTrue(reached, "never got round the lake: wetTicks=" + wetTicks[0] + " " + at);
			context.assertTrue(wetTicks[0] < 200,
					"swam a wide lake with a dry shore beside it: wetTicks=" + wetTicks[0]);
			finish(context, named, player);
		});
	}

	private static final int WIDE_FEET = 40;

	private static void wideLake(TestContext context, boolean build) {
		for (int x = 0; x < 80; x++) {
			for (int z = 0; z < 64; z++) {
				boolean lake = x >= 28 && x <= 62 && z >= 10 && z < 63;
				for (int y = WIDE_FEET - 4; y < WIDE_FEET; y++) {
					context.setBlockState(new BlockPos(x, y, z), !build ? Blocks.AIR
							: lake && y > WIDE_FEET - 4 ? Blocks.WATER : Blocks.STONE);
				}
				if (build && (x == 0 || z == 0 || x == 79 || z == 63)) {
					for (int y = WIDE_FEET; y < WIDE_FEET + 3; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.STONE); }
				} else {
					for (int y = WIDE_FEET; y < WIDE_FEET + 3; y++) { context.setBlockState(new BlockPos(x, y, z), Blocks.AIR); }
				}
			}
		}
		for (int x = 0; build && x < 80; x += 16) {
			for (int z = 0; z < 64; z += 16) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	/**
	 * With the player afloat, a diagonal step up beside water was mistaken for a cliff and froze Named for
	 * good. Over a real void corner the same step must still be refused.
	 */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_diagonal_step", tickLimit = 20, required = true)
	public void aDiagonalStepBesideWaterIsNotACliff(TestContext context) {
		lane(context, x -> 10, false);
		for (int x = 16; x <= 22; x++) {
			for (int z = LANE - 5; z <= LANE + 5; z++) { context.setBlockState(new BlockPos(x, 9, z), Blocks.WATER); }
		}
		context.setBlockState(new BlockPos(11, 10, LANE + 1), Blocks.STONE);
		context.setBlockState(new BlockPos(10, 9, LANE + 1), Blocks.WATER);
		PlayerEntity player = player(context, 19.5D, 9);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 10.5D, 10, player);
		CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
		Vec3d diagonal = new Vec3d(0.1D, 0.0D, 0.1D);
		context.assertFalse(control.mustBrakeUncertifiedPhysicalStep(diagonal),
				"a diagonal step between ground and water must stay walkable");
		for (int y = 1; y < 10; y++) { context.setBlockState(new BlockPos(10, y, LANE + 1), Blocks.AIR); }
		context.assertTrue(control.mustBrakeUncertifiedPhysicalStep(diagonal),
				"a diagonal step across a void corner must still be refused");
		finish(context, named, player);
	}

	/** A route round a wall is a means, not a rail: no block-to-block zigzag, and straight on once past it. */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_wall", tickLimit = 170, required = true)
	public void takesATightLineRoundAWallThenRunsStraight(TestContext context) {
		lane(context, x -> 2, false);
		for (int z = 3; z <= 9; z++) {
			for (int y = 2; y <= 5; y++) {
				context.setBlockState(new BlockPos(14, y, z), Blocks.STONE_BRICKS);
			}
		}
		PlayerEntity player = player(context, 26.5D, 2);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 3.5D, 2, player);
		Vec3d[] previous = {context.getRelative(named.getPos())};
		double[] travelled = {0.0D};
		context.runAtEveryTick(() -> {
			Vec3d at = context.getRelative(named.getPos());
			travelled[0] += at.subtract(previous[0]).horizontalLength();
			previous[0] = at;
			if (at.x >= 24.0D) {
				// Shortest body path from the start round the wall's end at z=10.3 to the finish is about 21.6.
				context.assertTrue(travelled[0] <= 22.6D && context.getTick() <= 100L,
						"detour was not a direct human line: travelled=" + travelled[0] + " ticks=" + context.getTick());
				finish(context, named, player);
			} else if (context.getTick() == 165L) {
				context.throwGameTestException("never got round the wall: " + at);
			}
		});
	}

	/**
	 * A player slips through a doorway and turns away along the wall, so the route ends in the doorway with no
	 * straight line onward. The body used to stand there until the ordinary search interval ran out.
	 */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_doorway", tickLimit = 100, required = true)
	public void runsOnThroughADoorwayWhenThePlayerTurnsAway(TestContext context) {
		lane(context, x -> 2, false);
		for (int z = LANE - 5; z <= LANE + 6; z++) {
			for (int y = 2; y <= 5; y++) {
				if (z != LANE) { context.setBlockState(new BlockPos(12, y, z), Blocks.STONE_BRICKS); }
			}
		}
		// Recorded from a benchmark chase: along the wall, through the doorway, then off on the diagonal.
		double[][] track = {{0, 11.36, 2, 9.58}, {10, 11.51, 2, 7.89}, {15, 12.15, 2, 7.53}, {21, 13.17, 2, 7.49},
				{27, 14.01, 2, 8.03}, {46, 16.33, 2, 10.33}};
		replay(context, new Vec3d(8.54D, 2.0D, 12.43D), track);
	}

	/**
	 * Running down a slope past the corner of a ledge, the wide sweep certified a straight run that the body's own
	 * sweep refused, so the body stood at the corner under a chase nothing would carry out.
	 */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_ledge_corner", tickLimit = 100, required = true)
	public void runsOnPastTheCornerOfALedge(TestContext context) {
		// Standing height of each column, one string per x, z from LANE - 5.
		String[] slope = {
			"334567777", "344567787", "444566777", "555566777", "555566667", "666666666", "776665555",
			"777665554", "777765544", "787765443", "787765433", "777765432", "777765432", "777665432",
			"766655432", "766554433", "665544433", "665444333", "655433333", "654433333", "654433333",
			"654433334", "554433334", "554443334", "444444444", "344444455", "334455556", "233455666"};
		for (int x = 0; x < slope.length; x++) {
			for (int z = 0; z < slope[x].length(); z++) {
				for (int y = 1; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, z + LANE - 5),
							(y < slope[x].charAt(z) - '0' ? Blocks.STONE : Blocks.AIR).getDefaultState());
				}
			}
		}
		double[][] track = {
				{0, 7.24, 6.00, 6.50}, {30, 15.38, 5.23, 6.50}, {31, 15.58, 5.00, 6.50}, {33, 16.15, 5.00, 6.50},
				{35, 16.71, 4.92, 6.50}, {37, 17.07, 4.54, 6.50}, {39, 17.47, 4.00, 6.48}, {40, 17.73, 4.00, 6.39},
				{41, 17.96, 4.00, 6.24}, {42, 18.16, 4.00, 6.05}, {43, 18.33, 4.00, 5.84}, {44, 18.55, 4.00, 5.69},
				{45, 18.80, 4.00, 5.58}, {46, 19.06, 4.00, 5.51}, {48, 19.60, 4.00, 5.45}, {50, 20.15, 4.00, 5.45},
				{60, 22.96, 4.00, 5.50}};
		replay(context, new Vec3d(2.92D, 6.0D, 6.61D), track);
	}

	/**
	 * No walk ends in the air, so a player hopping on open ground made the way to them look incomplete and every
	 * search for it was followed by a full search for jumps, about ten milliseconds each.
	 */
	@GameTest(templateName = ARENA, batchId = "direct_pursuit_hopping_player", tickLimit = 170, required = true)
	public void walksToAHoppingPlayerWithoutPlanningJumps(TestContext context) {
		lane(context, x -> 2, false);
		for (int z = 2; z <= 10; z++) {
			for (int y = 2; y <= 5; y++) {
				context.setBlockState(new BlockPos(14, y, z), Blocks.STONE_BRICKS);
			}
		}
		// Beyond the six blocks within which a jump over the wall is rightly weighed against the way round.
		PlayerEntity player = player(context, 23.5D, 2);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, 8.5D, 2, player);
		// Heights of a vanilla jump, tick by tick.
		double[] hop = {0.0D, 0.42D, 0.753D, 1.001D, 1.166D, 1.249D, 1.252D, 1.177D, 1.024D, 0.796D, 0.495D, 0.121D};
		context.runAtEveryTick(() -> {
			double height = hop[(int) (context.getTick() % hop.length)];
			player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(23.5D, 2.0D + height, LANE + 0.5D)), 0.0F, 0.0F);
			player.setOnGround(height == 0.0D);
			int plans = named.getTraversalGoal().getAutonomousParkourRoutePlans();
			if (context.getRelative(named.getPos()).x >= 16.0D) {
				context.assertTrue(plans == 0, "planned jumps " + plans + " times on open ground");
				finish(context, named, player);
			} else if (context.getTick() == 165L) {
				context.throwGameTestException("never reached the hopping player: "
						+ context.getRelative(named.getPos()) + " plans=" + plans);
			}
		});
	}

	/** Moves the player along {tick, x, y, z} key points and allows no standstill while they are out of reach. */
	private static void replay(TestContext context, Vec3d start, double[][] track) {
		PlayerEntity player = player(context, track[0][1], (int) track[0][2]);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(track[0][1], track[0][2], track[0][3])), 0.0F, 0.0F);
		Crossed named = pursuer(context, ModEntities.NAMED_CREW_CROSSED, start.x, (int) start.y, player);
		named.refreshPositionAndAngles(context.getAbsolute(start), -90.0F, 0.0F);
		Vec3d[] previous = {named.getPos()};
		int[] still = {0, 0};
		context.runAtEveryTick(() -> {
			double tick = context.getTick();
			for (int i = 1; i < track.length; i++) {
				if (tick <= track[i][0]) {
					double part = (tick - track[i - 1][0]) / (track[i][0] - track[i - 1][0]);
					Vec3d at = new Vec3d(track[i - 1][1], track[i - 1][2], track[i - 1][3])
							.lerp(new Vec3d(track[i][1], track[i][2], track[i][3]), part);
					player.refreshPositionAndAngles(context.getAbsolute(at), 0.0F, 0.0F);
					player.setOnGround(track[i][2] == track[i - 1][2]);
					break;
				}
			}
			double moved = named.getPos().subtract(previous[0]).horizontalLength();
			previous[0] = named.getPos();
			// The first ticks are the start from rest.
			still[0] = tick > 12 && moved < 0.04D && named.squaredDistanceTo(player) > 6.25D ? still[0] + 1 : 0;
			still[1] = Math.max(still[1], still[0]);
			context.assertTrue(still[1] <= 3, "stood still in the open at " + context.getRelative(named.getPos()));
			if (tick >= track[track.length - 1][0]) {
				finish(context, named, player);
			}
		});
	}

	/** Lane of solid columns whose standing height is {@code feet}, two blocks either side of the middle. */
	private static void lane(TestContext context, IntUnaryOperator feet, boolean foliage) {
		for (int x = 0; x < 32; x++) {
			for (int z = LANE - 5; z <= LANE + 5; z++) {
				int height = feet.applyAsInt(x);
				for (int y = 1; y < 20; y++) {
					context.setBlockState(new BlockPos(x, y, z), (y < height ? Blocks.STONE : Blocks.AIR).getDefaultState());
				}
				if (foliage) {
					context.setBlockState(new BlockPos(x, height + 3, z),
							Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true));
				}
			}
		}
		for (int x : new int[] {0, 15, 31}) {
			ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, LANE)));
			context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
		}
	}

	private static PlayerEntity player(TestContext context, double x, int feet) {
		PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, feet, LANE + 0.5D)), 0.0F, 0.0F);
		player.setOnGround(true);
		return player;
	}

	private static Crossed pursuer(TestContext context, EntityType<? extends Crossed> type, double x, int feet, PlayerEntity player) {
		Crossed named = context.spawnEntity(type, new BlockPos((int) x, feet, LANE));
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.refreshPositionAndAngles(context.getAbsolute(new Vec3d(x, feet, LANE + 0.5D)), -90.0F, 0.0F);
		named.setOnGround(true);
		named.setPersistent();
		named.setTarget(player);
		return named;
	}

	private static void finish(TestContext context, Crossed named, PlayerEntity player) {
		context.assertTrue(named.getTraversalGoal().getConstructionStarts() == 0
				&& named.getTraversalGoal().getBreachStarts() == 0, "open pursuit must never edit terrain");
		named.discard();
		player.discard();
		context.complete();
	}
}
