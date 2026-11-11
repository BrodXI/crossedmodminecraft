package com.branrod.crossednomad.gametest;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Required in-world collision-pressure acceptance: 64 independent Named bodies
 * chase one genuinely moving Survival player across a two-block unsupported
 * gap between real leaf crowns. Every Named must show its own physical jump
 * and landing; proximity achieved by a different actor cannot mask a fall.
 *
 * <p>Only the runner receives bounded collision-resolved SELF input. Named
 * movement, jumps, pushes and ground flags are entirely engine/AI driven.
 */
public final class NamedCrewMultiCanopyCrowdGameTests implements FabricGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger(NamedCrewMultiCanopyCrowdGameTests.class);
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final int ACTORS = 64;
	private static final int END_TICK = 300;
	private static final ChunkTicketType<ChunkPos> TEST_TICKET = ChunkTicketType.create(
			"named_multi_canopy_crowd", Comparator.comparingLong(ChunkPos::toLong), 460);

	private static final class ActorEvidence {
		final UUID uuid;
		Vec3d previous;
		boolean supportedSource;
		boolean airborneGap;
		boolean supportedLanding;
		int airborneTicks;
		int groundedTicks;
		double farthestX;
		double lowestY = Double.POSITIVE_INFINITY;

		ActorEvidence(NamedCrewCrossedEntity mob, Vec3d initial) {
			uuid = mob.getUuid();
			previous = initial;
			farthestX = initial.x;
		}

		String report(int index) {
			return "actor=" + index + " source=" + supportedSource + " gapAir=" + airborneGap
					+ " farLanding=" + supportedLanding + " airTicks=" + airborneTicks
					+ " groundTicks=" + groundedTicks + " farthestX=" + fmt(farthestX)
					+ " minY=" + fmt(lowestY);
		}
	}

	@GameTest(templateName = ARENA, batchId = "p43_multi_named_canopy_physical",
			tickLimit = 410, required = true)
	public void sixtyFourNamedMustPhysicallyCrossLeafGapBehindMovingSurvivalTarget(TestContext context) {
		createCanopy(context);
		PlayerEntity runner = context.createMockPlayer(GameMode.SURVIVAL);
		runner.setInvulnerable(true);
		runner.refreshPositionAndAngles(context.getAbsolute(v(22.5D, 8.0D, 7.5D)), 0.0F, 0.0F);

		NamedCrewCrossedEntity[] mobs = new NamedCrewCrossedEntity[ACTORS];
		ActorEvidence[] evidence = new ActorEvidence[ACTORS];
		try {
			for (int i = 0; i < ACTORS; i++) {
				int col = i % 8;
				int row = i / 8;
				Vec3d spawn = v(4.4D + col * 0.92D, 8.0D, 4.4D + row * 0.92D);
				NamedCrewCrossedEntity mob = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
						new BlockPos((int) spawn.x, 8, (int) spawn.z));
				mobs[i] = mob;
				GameTestEntityAccess.restoreDefaultGoals(mob);
				GameTestEntityAccess.clearTargetGoals(mob);
				mob.refreshPositionAndAngles(context.getAbsolute(spawn), -90.0F, 0.0F);
				mob.setPersistent();
				mob.refreshBuildBlockBudget();
				mob.setTarget(runner);
				evidence[i] = new ActorEvidence(mob, context.getRelative(mob.getPos()));
			}
			checkSpawnPreconditions(context, runner, mobs);
		} catch (RuntimeException | AssertionError error) {
			cleanup(runner, mobs);
			throw error;
		}

		final UUID runnerId = runner.getUuid();
		final Vec3d[] previousRunner = {context.getRelative(runner.getPos())};
		final double[] runnerDistance = {0.0D};
		final double[] runnerLast20 = {0.0D};
		final double[] runnerMinX = {previousRunner[0].x};
		final double[] runnerMaxX = {previousRunner[0].x};
		final int[] runnerMovingTicks = {0};
		context.runAtEveryTick(() -> {
			try {
				long tick = context.getTick();
				// Reversals keep the target actually moving on the landing crown.
				// Entity.move resolves collisions; there is no per-tick reposition.
				double targetX = ((tick / 48L) & 1L) == 0L ? 26.5D : 21.5D;
				Vec3d beforeRunner = context.getRelative(runner.getPos());
				double dx = Math.max(-0.10D, Math.min(0.10D, targetX - beforeRunner.x));
				runner.move(MovementType.SELF, new Vec3d(dx, -0.12D, 0.0D));
				Vec3d actualRunner = context.getRelative(runner.getPos());
				double runnerStep = actualRunner.subtract(previousRunner[0]).horizontalLength();
				runnerDistance[0] += runnerStep;
				if (tick > END_TICK - 20L) runnerLast20[0] += runnerStep;
				if (runnerStep >= 0.035D) runnerMovingTicks[0]++;
				runnerMinX[0] = Math.min(runnerMinX[0], actualRunner.x);
				runnerMaxX[0] = Math.max(runnerMaxX[0], actualRunner.x);
				previousRunner[0] = actualRunner;

				if (!runner.isAlive() || !runner.getUuid().equals(runnerId)
						|| runnerStep > 0.24D || Math.abs(actualRunner.y - beforeRunner.y) > 0.45D
						|| !runner.isOnGround() || !hasFootSupport(context, runner)
						|| Math.abs(actualRunner.y - 8.0D) > 0.20D
						|| actualRunner.x < 19.8D || actualRunner.x > 28.2D
						|| Math.abs(actualRunner.z - 7.5D) > 0.75D
						|| intersectsBlocks(context, runner)) {
					fixtureFailure(context, "moving Survival runner lost collision-grounded crown course"
							+ " tick=" + tick + " previous=" + beforeRunner + " actual=" + actualRunner);
				}
				verifyGapRemainsUnsupported(context);

				int crossings = 0;
				for (int i = 0; i < ACTORS; i++) {
					NamedCrewCrossedEntity mob = mobs[i];
					ActorEvidence frame = evidence[i];
					Vec3d local = context.getRelative(mob.getPos());
					Vec3d step = local.subtract(frame.previous);
					boolean supported = hasFootSupport(context, mob);
					frame.farthestX = Math.max(frame.farthestX, local.x);
					frame.lowestY = Math.min(frame.lowestY, local.y);
					if (!mob.isAlive() || !mob.getUuid().equals(frame.uuid)
							|| mob.getTarget() != runner || !mob.isValidLiveTarget(runner)) {
						failure(context, "lost real original actor or live runner target at tick=" + tick,
								frame.report(i));
					}
					if (step.horizontalLength() > 1.50D || Math.abs(step.y) > 1.90D) {
						failure(context, "impossible one-tick Named displacement tick=" + tick,
								frame.report(i) + " previous=" + frame.previous + " actual=" + local);
					}
					if (local.y < 7.70D || (mob.isOnGround() && !supported)
							|| intersectsBlocks(context, mob)) {
						failure(context, "actual Named fall, unsupported ground, or embedded body tick=" + tick,
								frame.report(i) + " actual=" + local + " onGround=" + mob.isOnGround()
										+ " support=" + supported);
					}
					if (mob.isOnGround() && supported) frame.groundedTicks++;
					if (!mob.isOnGround() && !supported) frame.airborneTicks++;
					if (mob.isOnGround() && supported && local.x < 12.50D
							&& Math.abs(local.y - 8.0D) <= 0.20D) {
						frame.supportedSource = true;
					}
					if (frame.supportedSource && !mob.isOnGround() && !supported
							&& local.x > 13.35D && local.x < 14.65D
							&& local.y >= 7.80D && local.y < 9.8D) {
						frame.airborneGap = true;
					}
					if (frame.airborneGap && mob.isOnGround() && supported
							&& local.x >= 15.45D && Math.abs(local.y - 8.0D) <= 0.20D) {
						frame.supportedLanding = true;
					}
					if (frame.supportedLanding) crossings++;
					frame.previous = local;
				}

				if (tick % 40L == 0L || tick == END_TICK) {
					LOGGER.info("P43_MULTI_CANOPY_TRACE tick={} originalActors={} realGapCrossings={}"
							+ " runner={} runnerTravel={} runnerMovingTicks={}", tick, ACTORS, crossings,
							actualRunner, fmt(runnerDistance[0]), runnerMovingTicks[0]);
				}
				if (tick == END_TICK) {
					if (runnerDistance[0] < 18.0D || runnerLast20[0] < 1.5D
							|| runnerMovingTicks[0] < 180 || runnerMaxX[0] < 26.0D
							|| runnerMinX[0] > 22.0D) {
						fixtureFailure(context, "runner never completed an active, reversing physical chase"
									+ " travel=" + fmt(runnerDistance[0]) + " last20=" + fmt(runnerLast20[0])
									+ " minX=" + fmt(runnerMinX[0]) + " maxX=" + fmt(runnerMaxX[0])
									+ " movingTicks=" + runnerMovingTicks[0]);
					}
					for (int i = 0; i < ACTORS; i++) {
						ActorEvidence frame = evidence[i];
						if (!frame.supportedSource || !frame.airborneGap || !frame.supportedLanding) {
							failure(context, "one original Named never safely completed its real crown gap jump",
									frame.report(i) + " crossingActors=" + crossings + "/" + ACTORS);
						}
					}
					LOGGER.info("P43_MULTI_CANOPY_PASS all={} physicalGapCrossings={} runnerTravel={}"
								+ " runnerLast20={}", ACTORS, crossings, fmt(runnerDistance[0]),
								fmt(runnerLast20[0]));
					cleanup(runner, mobs);
					context.complete();
				}
			} catch (RuntimeException | AssertionError error) {
				LOGGER.error("P43_MULTI_CANOPY_TEST_EXCEPTION tick={} {}", context.getTick(),
						error.toString());
				cleanup(runner, mobs);
				throw error;
			}
		});
	}

	private static void checkSpawnPreconditions(TestContext context, PlayerEntity runner,
			NamedCrewCrossedEntity[] mobs) {
		Set<UUID> identities = new HashSet<>();
		for (int i = 0; i < ACTORS; i++) {
			NamedCrewCrossedEntity mob = mobs[i];
			Vec3d local = context.getRelative(mob.getPos());
			if (!identities.add(mob.getUuid()) || !hasFootSupport(context, mob)
					|| !context.getBlockState(new BlockPos((int) local.x, 7, (int) local.z))
							.isOf(Blocks.OAK_LEAVES) || intersectsBlocks(context, mob)
							|| mob.getTarget() != runner) {
				fixtureFailure(context, "distinct original Named spawn lacked safe leaf support index=" + i
						+ " pos=" + local);
			}
			for (int j = 0; j < i; j++) {
				if (mob.getBoundingBox().intersects(mobs[j].getBoundingBox())) {
					fixtureFailure(context, "two original Named spawned with overlapping collision bodies "
							+ i + "," + j);
				}
			}
		}
		if (!hasFootSupport(context, runner) || intersectsBlocks(context, runner)) {
			fixtureFailure(context, "moving Survival player spawn was not supported on real leaf crown");
		}
		verifyGapRemainsUnsupported(context);
	}

	private static void verifyGapRemainsUnsupported(TestContext context) {
		for (int x = 13; x <= 14; x++) {
			for (int z = 4; z <= 11; z++) {
				if (!context.getBlockState(new BlockPos(x, 7, z)).isAir()) {
					fixtureFailure(context, "air gap was bridged at x=" + x + " z=" + z);
				}
			}
		}
	}

	private static boolean hasFootSupport(TestContext context, Entity actor) {
		Box body = actor.getBoundingBox();
		Box underside = new Box(body.minX + 0.01D, body.minY - 0.13D,
				body.minZ + 0.01D, body.maxX - 0.01D, body.minY - 0.002D,
				body.maxZ - 0.01D);
		return context.getWorld().getBlockCollisions(actor, underside).iterator().hasNext();
	}

	private static boolean intersectsBlocks(TestContext context, Entity actor) {
		return context.getWorld().getBlockCollisions(actor,
				actor.getBoundingBox().contract(0.015D)).iterator().hasNext();
	}

	private static void createCanopy(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				for (int y = 2; y <= 15; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		for (int x = 3; x <= 30; x++) {
			if (x == 13 || x == 14) continue;
			for (int z = 4; z <= 11; z++) {
				context.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_LEAVES.getDefaultState()
						.with(LeavesBlock.PERSISTENT, true));
			}
		}
		for (int x : new int[] {7, 22}) {
			for (int y = 2; y <= 6; y++) {
				context.setBlockState(new BlockPos(x, y, 7), Blocks.OAK_LOG);
			}
		}
		for (int x : new int[] {0, 15, 31}) {
			for (int z : new int[] {0, 15}) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TEST_TICKET, chunk, 31, chunk);
			}
		}
	}

	private static void cleanup(PlayerEntity runner, NamedCrewCrossedEntity[] mobs) {
		for (NamedCrewCrossedEntity mob : mobs) {
			if (mob != null) mob.discard();
		}
		runner.discard();
	}

	private static void fixtureFailure(TestContext context, String reason) {
		LOGGER.error("P43_MULTI_CANOPY_INVALID_FIXTURE {}", reason);
		context.throwGameTestException("P43_MULTI_CANOPY_INVALID_FIXTURE " + reason);
	}

	private static void failure(TestContext context, String reason, String evidence) {
		LOGGER.error("P43_MULTI_CANOPY_RED reason={} evidence={}", reason, evidence);
		context.throwGameTestException("P43_MULTI_CANOPY_RED " + reason + " " + evidence);
	}

	private static String fmt(double value) {
		return String.format(java.util.Locale.ROOT, "%.3f", value);
	}

	private static Vec3d v(double x, double y, double z) {
		return new Vec3d(x, y, z);
	}
}
