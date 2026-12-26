package com.branrod.crossednomad.gametest;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.mixin.MoveControlAccessor;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Observe exact real V3 owner acceptance/cancellation; never inject route or replay internals. */
public final class CrossedV3RetargetGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";
	private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
			"crossed_v3_retarget_test", Comparator.comparingLong(ChunkPos::toLong), 600);

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "navigation_v3_retarget_grounded_approach", tickLimit = 240, required = true)
	public void namedV3RetargetCancelsOldGroundedApproachBeforeTakeoff(TestContext context) {
		verifyV3RetargetJump(context, false);
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE,
			batchId = "navigation_v3_retarget_committed_flight", tickLimit = 240, required = true)
	public void namedV3RetargetKeepsAlreadyAirborneJumpButRetiresOldSuffix(TestContext context) {
		verifyV3RetargetJump(context, true);
	}

	private static void verifyV3RetargetJump(TestContext context, boolean afterTakeoff) {
		// Match the already required two-jump route, with a second live target behind Named.
		elevatedVoidArena(context);
		for (int x = 1; x <= 19; x++) {
			if (x == 6 || x == 7 || x == 12 || x == 13) { continue; }
			for (int z = 6; z <= 8; z++) {
				context.setBlockState(new BlockPos(x, 7, z), persistentLeaves());
			}
		}
		var east = context.createMockPlayer(GameMode.SURVIVAL);
		var west = context.createMockPlayer(GameMode.SURVIVAL);
		east.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(18, 8, 7))), 0, 0);
		west.refreshPositionAndAngles(Vec3d.ofBottomCenter(context.getAbsolutePos(new BlockPos(1, 8, 6))), 0, 0);
		// The target authority keys on Entity UUID rather than GameProfile identity.
		west.setUuid(new UUID(east.getUuid().getMostSignificantBits() ^ 1L, east.getUuid().getLeastSignificantBits()));
		east.setInvulnerable(true);
		west.setInvulnerable(true);
		east.setOnGround(true);
		west.setOnGround(true);

		NamedCrewCrossedEntity named = navigationV3TestPursuer(context, new BlockPos(3, 8, 7), east);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int budget = named.getBuildBlocksAvailable();
		long[] retargetAt = {-1L};
		Object[] committedLink = {null};
		double[] retargetX = {0.0D};
		int[] preservedFlightTicks = {0};
		boolean[] observedSupportedLanding = {false};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			Vec3d pos = context.getRelative(named.getPos());
			context.assertTrue(named.isAlive() && pos.y >= 7.45D,
					"V3_RETARGET_FIXTURE_UNSAFE height or liveness before expected movement: " + pos);
			context.assertTrue(traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0
							&& named.getBuildBlocksAvailable() == budget,
					"V3_RETARGET_FIXTURE_MUTATION this route must remain natural: " + traversal.getDebugSummary());
			try {
				Object routeTarget = v3RetargetField(traversal, "v3RouteTargetId");
				Object link = invokeReplay(traversal, "activeLink");
				boolean oldV3 = east.getUuid().equals(routeTarget)
						&& Boolean.TRUE.equals(v3RetargetField(traversal, "v3RoutePhysicalActionStarted"));
				if (retargetAt[0] < 0L) {
					boolean requestedPhase = afterTakeoff
							? traversal.isCommittedParkourAirborne() && pos.y > 8.15D
							: named.isOnGround() && isRunningUp(traversal);
					if (oldV3 && link != null && requestedPhase) {
						BlockPos launch = (BlockPos) recordComponent(link, "launch");
						BlockPos landing = (BlockPos) recordComponent(link, "landing");
						Vec3d from = context.getRelative(Vec3d.ofBottomCenter(launch));
						Vec3d to = context.getRelative(Vec3d.ofBottomCenter(landing));
						context.assertTrue(traversal.getV3TwoJumpRouteStarts() > 0
										&& from.x < 6.0D && to.x >= 8.0D && to.x < 12.0D
										&& named.getTarget() == east && named.isValidLiveTarget(west)
										&& east.getPos().distanceTo(west.getPos()) > 8.0D,
								"V3_RETARGET_INVALID_FIXTURE not the first real V3 jump or no independent live target"
										+ " afterTakeoff=" + afterTakeoff + " from=" + from + " to=" + to);
						committedLink[0] = link;
						retargetAt[0] = tick;
						retargetX[0] = pos.x;
						CrossedNomad.LOGGER.info(
								"V3_RETARGET_SWITCH afterTakeoff={} testTick={} phase={} from={} to={} pos={} velocity={}",
								afterTakeoff, tick, invokeReplay(traversal, "phase"), from, to, pos, named.getVelocity());
						named.setTarget(west);
						context.assertTrue(named.getTarget() == west,
								"V3_RETARGET_INVALID_FIXTURE live target did not switch");
					} else if (tick >= 120L) {
						context.throwGameTestException("V3_RETARGET_INVALID_FIXTURE no observable first-jump V3 phase"
								+ " afterTakeoff=" + afterTakeoff + " pos=" + pos + " active=" + link
								+ " v3Starts=" + traversal.getV3RouteStarts());
					}
					return;
				}
				context.assertTrue(named.getTarget() == west,
						"V3_RETARGET_INVALID_FIXTURE external target did not remain selected");
				MoveControlAccessor move = (MoveControlAccessor) named.getMoveControl();
				Vec3d aim = context.getRelative(new Vec3d(move.crossedNomad$getTargetX(),
						move.crossedNomad$getTargetY(), move.crossedNomad$getTargetZ()));
				if (!afterTakeoff) {
					if (tick == retargetAt[0] + 1L) {
						com.branrod.crossednomad.CrossedNomad.LOGGER.info(
								"V3_RETARGET_NEXT afterTakeoff=false testTick={} sameReplay={} oldV3={} phase={} ground={} aim={} speed={} velocity={}",
								tick, link == committedLink[0], oldV3, invokeReplay(traversal, "phase"),
								named.isOnGround(), aim, move.crossedNomad$getSpeed(), named.getVelocity());
						context.assertTrue(link != committedLink[0] && !east.getUuid().equals(routeTarget) && named.isOnGround(),
								"V3_RETARGET_RED old grounded V3 approach retained control after switching live players"
										+ " pos=" + pos + " aim=" + aim + " speed=" + move.crossedNomad$getSpeed());
						context.assertTrue(move.crossedNomad$getSpeed() <= 0.0D || aim.x <= retargetX[0] + 0.3D,
								"V3_RETARGET_RED retired replay still emits eastbound MOVE");
					}
					context.assertTrue(pos.x < 6.25D && !traversal.isCommittedParkourAirborne(),
							"V3_RETARGET_RED old jump lifted or crossed after grounded retarget: " + pos);
					if (named.isOnGround() && pos.x < retargetX[0] - 0.55D
							&& traversal.getObjective() != null && traversal.getObjective().target() == west) {
						retargetPass(context, named, east, west, false, tick, preservedFlightTicks[0], pos);
						return;
					}
				} else if (!observedSupportedLanding[0]) {
					if (!named.isOnGround()) {
						context.assertTrue(link == committedLink[0],
								"V3_RETARGET_RED airborne jump lost its original atomic MOVE owner");
						preservedFlightTicks[0]++;
					} else {
						context.assertTrue(preservedFlightTicks[0] > 0
										&& pos.x >= 7.72D && pos.x < 12.0D && Math.abs(pos.y - 8.0D) < 0.10D,
								"V3_RETARGET_RED airborne switch must keep the actual first safe landing: " + pos);
						observedSupportedLanding[0] = true;
						com.branrod.crossednomad.CrossedNomad.LOGGER.info(
								"V3_RETARGET_LANDING testTick={} pos={} oldV3={}", tick, pos, oldV3);
					}
				} else {
					context.assertTrue(pos.x < 12.0D,
							"V3_RETARGET_RED obsolete V3 suffix crossed toward the second eastbound gap: " + pos);
					if (!east.getUuid().equals(routeTarget) && link != committedLink[0]
							&& traversal.getObjective() != null && traversal.getObjective().target() == west) {
						retargetPass(context, named, east, west, true, tick, preservedFlightTicks[0], pos);
						return;
					}
				}
				if (tick >= retargetAt[0] + 100L) {
					context.throwGameTestException("V3_RETARGET_RED new pursuit did not acquire after old owner"
							+ " afterTakeoff=" + afterTakeoff + " pos=" + pos + " observedAirTicks="
							+ preservedFlightTicks[0] + " landed=" + observedSupportedLanding[0]);
				}
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("V3_RETARGET_INVALID_FIXTURE cannot read exact scheduler/replay state", e);
			}
		});
	}

	private static Object v3RetargetField(CrossedTraversalGoal traversal, String name) throws ReflectiveOperationException {
		var field = CrossedTraversalGoal.class.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(traversal);
	}

	private static void retargetPass(TestContext context, NamedCrewCrossedEntity named,
			PlayerEntity east, PlayerEntity west,
			boolean afterTakeoff, long testTick, int preservedFlightTicks, Vec3d pos) {
		com.branrod.crossednomad.CrossedNomad.LOGGER.info(
				"V3_RETARGET_PASS afterTakeoff={} testTick={} observedAirTicks={} pos={}",
				afterTakeoff, testTick, preservedFlightTicks, pos);
		named.discard();
		east.discard();
		west.discard();
		context.complete();
	}

	private static NamedCrewCrossedEntity navigationV3TestPursuer(
			TestContext context, BlockPos spawn, PlayerEntity player) {
		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, spawn);
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		return named;
	}

	private static void elevatedVoidArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				for (int y = 2; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x : List.of(0, 15, 31)) {
			for (int z : List.of(0, 15)) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
			}
		}
	}

	private static BlockState persistentLeaves() {
		return Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
	}

	private static Object invokeReplay(CrossedTraversalGoal traversal, String name) throws ReflectiveOperationException {
		Object replay = v3RetargetField(traversal, "parkourReplay");
		var getter = replay.getClass().getDeclaredMethod(name);
		getter.setAccessible(true);
		return getter.invoke(replay);
	}

	private static boolean isRunningUp(CrossedTraversalGoal traversal) throws ReflectiveOperationException {
		return Boolean.TRUE.equals(invokeReplay(traversal, "isRunningUp"));
	}

	private static Object recordComponent(Object record, String name) throws ReflectiveOperationException {
		var getter = record.getClass().getDeclaredMethod(name);
		getter.setAccessible(true);
		return getter.invoke(record);
	}
}
