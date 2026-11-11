package com.branrod.crossednomad.gametest;

import java.util.Comparator;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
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
 * chase one genuinely moving Survival player through a narrow crown approach
 * and two separate, two-block unsupported leaf gaps. Every Named must show
 * both physical jumps and landings; another actor cannot mask a fall.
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
		boolean airborneFirstGap;
		boolean supportedMiddleCrown;
		boolean airborneSecondGap;
		boolean supportedFarCrown;
		int airborneTicks;
		int groundedTicks;
		int nearTenTicks;
		double farthestX;
		double lowestY = Double.POSITIVE_INFINITY;
		double closestDistance = Double.POSITIVE_INFINITY;
		double finalDistance;

		ActorEvidence(NamedCrewCrossedEntity mob, Vec3d initial) {
			uuid = mob.getUuid();
			previous = initial;
			farthestX = initial.x;
		}

		String report(int index) {
			return "actor=" + index + " source=" + supportedSource
					+ " firstAir=" + airborneFirstGap + " middle=" + supportedMiddleCrown
					+ " secondAir=" + airborneSecondGap + " far=" + supportedFarCrown
					+ " airTicks=" + airborneTicks
					+ " groundTicks=" + groundedTicks + " farthestX=" + fmt(farthestX)
					+ " minY=" + fmt(lowestY) + " near10=" + nearTenTicks
					+ " closest=" + fmt(closestDistance) + " finalDistance=" + fmt(finalDistance);
		}
	}

	@GameTest(templateName = ARENA, batchId = "p43_multi_named_canopy_physical",
			tickLimit = 410, required = true)
	public void sixtyFourNamedMustPhysicallyCrossTwoCrownsBehindMovingSurvivalTarget(TestContext context) {
		createCanopy(context);
		PlayerEntity runner = context.createMockPlayer(GameMode.SURVIVAL);
		runner.setInvulnerable(true);
		runner.refreshPositionAndAngles(context.getAbsolute(v(27.0D, 8.0D, 7.5D)), 0.0F, 0.0F);

		NamedCrewCrossedEntity[] mobs = new NamedCrewCrossedEntity[ACTORS];
		ActorEvidence[] evidence = new ActorEvidence[ACTORS];
		try {
			for (int i = 0; i < ACTORS; i++) {
				int col = i % 8;
				int row = i / 8;
				Vec3d spawn = v(4.3D + col * 0.72D, 8.0D, 4.4D + row * 0.92D);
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
			CanopyActor20Probe.start(mobs[20]);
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
		final String[] diagnosticFirstSupportViolation = {null};
		final double[] diagnosticLowestActor20Feet = {Double.POSITIVE_INFINITY};
		final int[] diagnosticActor20SupportedRecovery = {-1};
		final int[] diagnosticActor20TrueFall = {-1};
		context.runAtEveryTick(() -> {
			try {
				long tick = context.getTick();
				// Reversals keep the target actually moving on the far leaf crown.
				// Entity.move resolves collisions; there is no per-tick reposition.
				double targetX = ((tick / 35L) & 1L) == 0L ? 29.0D : 26.0D;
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
						|| actualRunner.x < 25.3D || actualRunner.x > 29.7D
						|| Math.abs(actualRunner.z - 7.5D) > 0.75D
						|| intersectsBlocks(context, runner)) {
					fixtureFailure(context, "moving Survival runner lost collision-grounded crown course"
							+ " tick=" + tick + " previous=" + beforeRunner + " actual=" + actualRunner);
				}
				verifyGapRemainsUnsupported(context, false);

				int crossings = 0;
				for (int i = 0; i < ACTORS; i++) {
					NamedCrewCrossedEntity mob = mobs[i];
					ActorEvidence frame = evidence[i];
					Vec3d local = context.getRelative(mob.getPos());
					Vec3d step = local.subtract(frame.previous);
					boolean supported = hasFootSupport(context, mob);
					frame.farthestX = Math.max(frame.farthestX, local.x);
					frame.lowestY = Math.min(frame.lowestY, local.y);
					frame.finalDistance = local.distanceTo(actualRunner);
					frame.closestDistance = Math.min(frame.closestDistance, frame.finalDistance);
					if (frame.finalDistance <= 10.0D) frame.nearTenTicks++;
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
						String violation = "actor=" + i + " tick=" + tick + " " + frame.report(i)
								+ " actual=" + local + " onGround=" + mob.isOnGround()
								+ " support=" + supported + " embedded=" + intersectsBlocks(context, mob);
						if (diagnosticFirstSupportViolation[0] == null) {
							diagnosticFirstSupportViolation[0] = violation;
							LOGGER.error("P43_CROWD_PROBE_FIRST_VIOLATION {}", violation);
						}
						// Diagnostic-only exception deferral; the original required RED
						// is preserved verbatim in 4a96acb. Observe actual follow-on
						// gravity, fall and possible supported recovery before failing.
						if (tick > 85L) failure(context, "physical failure after bounded trace", violation);
					}
					if (i == 20) {
						diagnosticLowestActor20Feet[0] = Math.min(diagnosticLowestActor20Feet[0], local.y);
						if (tick >= 44 && diagnosticActor20SupportedRecovery[0] < 0
								&& mob.isOnGround() && supported) diagnosticActor20SupportedRecovery[0] = (int) tick;
						if (diagnosticActor20TrueFall[0] < 0 && local.y < 7.70D)
							diagnosticActor20TrueFall[0] = (int) tick;
						if (tick >= 39 && tick <= 66 || tick == 70 || tick == 75 || tick == 80 || tick == 85) {
							traceActor20(context, tick, mob, frame, local, step, supported, mobs);
						}
					}
					if (mob.isOnGround() && supported) frame.groundedTicks++;
					if (!mob.isOnGround() && !supported) frame.airborneTicks++;
					if (mob.isOnGround() && supported && local.x < 12.0D
							&& Math.abs(local.y - 8.0D) <= 0.20D) {
						frame.supportedSource = true;
					}
					if (frame.supportedSource && !mob.isOnGround() && !supported
							&& local.x > 12.35D && local.x < 13.65D
							&& local.y >= 7.80D && local.y < 9.8D) {
						frame.airborneFirstGap = true;
					}
					if (frame.airborneFirstGap && mob.isOnGround() && supported
							&& local.x >= 14.45D && local.x <= 22.75D
							&& Math.abs(local.y - 8.0D) <= 0.20D) {
						frame.supportedMiddleCrown = true;
					}
					if (frame.supportedMiddleCrown && !mob.isOnGround() && !supported
							&& local.x > 23.35D && local.x < 24.65D
							&& local.y >= 7.80D && local.y < 9.8D) {
						frame.airborneSecondGap = true;
					}
					if (frame.airborneSecondGap && mob.isOnGround() && supported
							&& local.x >= 25.45D && Math.abs(local.y - 8.0D) <= 0.20D) {
						frame.supportedFarCrown = true;
					}
					if (frame.supportedFarCrown) crossings++;
					frame.previous = local;
				}

				if (tick % 40L == 0L || tick == END_TICK) {
					LOGGER.info("P43_MULTI_CANOPY_TRACE tick={} originalActors={} realTwoGapCrossings={}"
							+ " runner={} runnerTravel={} runnerMovingTicks={}", tick, ACTORS, crossings,
							actualRunner, fmt(runnerDistance[0]), runnerMovingTicks[0]);
				}
				if (tick == 85L) {
					LOGGER.error("P43_CROWD_PROBE_VERDICT originalFirst={} actor20LowestFeet={}"
							+ " actor20TrueFallTick={} actor20SupportedRecoveryTick={}"
							+ " actor20AtEnd={} actor20VelAtEnd={} actor20GroundAtEnd={} actor20FootSupportAtEnd={}",
							 diagnosticFirstSupportViolation[0], fmt(diagnosticLowestActor20Feet[0]),
							 diagnosticActor20TrueFall[0], diagnosticActor20SupportedRecovery[0],
							 context.getRelative(mobs[20].getPos()), mobs[20].getVelocity(),
							 mobs[20].isOnGround(), hasFootSupport(context, mobs[20]));
					if (diagnosticFirstSupportViolation[0] != null) {
						failure(context, "preserved original first physical violation after diagnosis",
								diagnosticFirstSupportViolation[0]);
					}
				}
				if (tick == END_TICK) {
					if (runnerDistance[0] < 18.0D || runnerLast20[0] < 1.5D
							|| runnerMovingTicks[0] < 180
							|| runnerMinX[0] > 26.3D || runnerMaxX[0] < 28.7D) {
						fixtureFailure(context, "runner never completed an active, reversing physical chase"
									+ " travel=" + fmt(runnerDistance[0]) + " last20=" + fmt(runnerLast20[0])
									+ " minX=" + fmt(runnerMinX[0]) + " maxX=" + fmt(runnerMaxX[0])
									+ " movingTicks=" + runnerMovingTicks[0]);
					}
					int allNearTen = 0;
					int minimumNearTenTicks = Integer.MAX_VALUE;
					double greatestFinalDistance = 0.0D;
					for (int i = 0; i < ACTORS; i++) {
						ActorEvidence frame = evidence[i];
						if (frame.nearTenTicks > 0) allNearTen++;
						minimumNearTenTicks = Math.min(minimumNearTenTicks, frame.nearTenTicks);
						greatestFinalDistance = Math.max(greatestFinalDistance, frame.finalDistance);
						if (!frame.supportedSource || !frame.airborneFirstGap
								|| !frame.supportedMiddleCrown || !frame.airborneSecondGap
								|| !frame.supportedFarCrown) {
							failure(context, "one original Named never completed both real crown gap jumps",
									frame.report(i) + " crossingActors=" + crossings + "/" + ACTORS);
						}
					}
					LOGGER.info("P43_MULTI_CANOPY_PASS all={} physicalTwoGapCrossings={}"
								+ " actorsNear10={} minNear10Ticks={} greatestFinalDistance={}"
								+ " runnerTravel={} runnerLast20={}", ACTORS, crossings,
								allNearTen, minimumNearTenTicks, fmt(greatestFinalDistance),
								fmt(runnerDistance[0]), fmt(runnerLast20[0]));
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
		for (int x : new int[] {9, 10, 11, 14, 22, 25, 30}) {
			if (!context.getBlockState(new BlockPos(x, 7, 7)).isOf(Blocks.OAK_LEAVES)) {
				fixtureFailure(context, "physically supported centerline is missing its leaf crown x=" + x);
			}
		}
		verifyGapRemainsUnsupported(context, true);
	}

	private static void verifyGapRemainsUnsupported(TestContext context, boolean initial) {
		for (int x : new int[] {12, 13, 23, 24}) {
			for (int y = 5; y <= 9; y++) {
				for (int z = 4; z <= 11; z++) {
					if (!context.getBlockState(new BlockPos(x, y, z)).isAir()) {
						String reason = "unsupported gap bridged at " + new BlockPos(x, y, z);
						if (initial) fixtureFailure(context, reason);
						else failure(context, "a Named modified the physical jump corridor", reason);
					}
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
			if (x == 12 || x == 13 || x == 23 || x == 24) continue;
			for (int z = 4; z <= 11; z++) {
				// All 64 mobs start supported on a wide source crown; the
				// three-wide neck and two narrow middle spans force real
				// crowd passage, while preserving a physically safe route.
				if (x >= 10 && x <= 22 && (z < 6 || z > 8)) continue;
				context.setBlockState(new BlockPos(x, 7, z), Blocks.OAK_LEAVES.getDefaultState()
						.with(LeavesBlock.PERSISTENT, true));
			}
		}
		for (int x : new int[] {7, 18, 28}) {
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
		CanopyActor20Probe.end();
		for (NamedCrewCrossedEntity mob : mobs) {
			if (mob != null) mob.discard();
		}
		runner.discard();
	}

	private static void traceActor20(TestContext context, long tick,
			NamedCrewCrossedEntity actor, ActorEvidence frame, Vec3d local, Vec3d step,
			boolean supported, NamedCrewCrossedEntity[] mobs) {
		Box bounds = actor.getBoundingBox();
		List<String> neighbors = new ArrayList<>();
		List<NamedCrewCrossedEntity> sorted = new ArrayList<>();
		for (int i = 0; i < ACTORS; i++) if (i != 20) sorted.add(mobs[i]);
		sorted.sort(Comparator.comparingDouble(other -> other.squaredDistanceTo(actor)));
		for (int j = 0; j < Math.min(6, sorted.size()); j++) {
			NamedCrewCrossedEntity other = sorted.get(j);
			Vec3d relative = context.getRelative(other.getPos());
			boolean overlap = bounds.intersects(other.getBoundingBox());
			neighbors.add("{" + "uuid=" + other.getUuid() + " p=" + relative
					+ " d=" + fmt(other.distanceTo(actor))
					+ " v=" + other.getVelocity() + " overlap=" + overlap
					+ " ground=" + other.isOnGround() + " supported=" + hasFootSupport(context, other) + "}");
		}
		StringBuilder underside = new StringBuilder();
		for (int x = (int) Math.floor(local.x - 0.3D); x <= (int) Math.floor(local.x + 0.3D); x++) {
			for (int z = (int) Math.floor(local.z - 0.3D); z <= (int) Math.floor(local.z + 0.3D); z++) {
				if (!underside.isEmpty()) underside.append(',');
				underside.append(x).append('/').append(z).append('=')
						.append(context.getBlockState(new BlockPos(x, 7, z)).getBlock().getTranslationKey());
			}
		}
		LOGGER.info("P43_CROWD_PROBE_FRAME tick={} actor20={} uuid={} step={} velocity={}"
					+ " ground={} horizontalCollision={} support={} body=({},{},{},{},{},{})"
					+ " supportCell={} activeNear={} neighbors={} goal={}",
					tick, local, frame.uuid, step, actor.getVelocity(),
					actor.isOnGround(), actor.horizontalCollision, supported,
					fmt(bounds.minX), fmt(bounds.minY), fmt(bounds.minZ),
					fmt(bounds.maxX), fmt(bounds.maxY), fmt(bounds.maxZ),
					underside, neighbors.size(), neighbors,
					actor.getTraversalGoal().getDebugSummary());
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
