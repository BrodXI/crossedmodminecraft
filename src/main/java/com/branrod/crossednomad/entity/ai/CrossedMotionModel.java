package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Single owner for Crossed physical jump prediction and takeoff seeding.
 *
 * <p>The model is deliberately prediction-only: it reads the actor/world, snapshots the scalar
 * inputs used by the current parkour jump, then simulates against live collision/surface data
 * without moving the actor, touching navigation, toggling sprint, or changing terrain.</p>
 */
public final class CrossedMotionModel {
	private static final double PARKOUR_REPLAY_MIN_SPEED = 1.25D;
	private static final double TAKEOFF_SPEED_PER_BLOCK = 0.155D;
	private static final double MIN_TAKEOFF_HORIZONTAL_SPEED = 0.20D;
	private static final double MAX_TAKEOFF_HORIZONTAL_SPEED = 0.48D;
	private static final double MAX_BASE_HORIZONTAL_DISTANCE_SQUARED = 3.5D * 3.5D;
	private static final double MAX_EXTENDED_RUN_UP_LEVEL_OR_DROP_DISTANCE_SQUARED = 4.0D * 4.0D;
	private static final double PARKOUR_STAND_VERTICAL_TOLERANCE = 0.75D;

	private CrossedMotionModel() {
	}

	/** Immutable actor/command inputs captured before prediction begins. */
	public record MotionProfile(
			double width,
			double height,
			double gravity,
			double movementSpeed,
			double commandedSpeed,
			double jumpVelocity,
			double headingX,
			double headingZ,
			float launchSlipperiness,
			boolean sprinting,
			boolean startsOnGround) {
	}

	/** Immutable request for one currently supported Crossed parkour jump prediction. */
	public record JumpInput(
			Crossed actor,
			ServerWorld world,
			BlockPos launch,
			BlockPos landing,
			double launchX,
			double launchY,
			double launchZ,
			double landingStandY,
			int maxTicks,
			MotionProfile profile) {
	}

	/** Where and when a simulated physical jump first touches down, or why it never completes. */
	public record JumpPrediction(boolean completes, double x, double y, double z, int ticks, String outcome) {
	}

	public static JumpInput captureParkourJump(
			Crossed actor,
			ServerWorld world,
			BlockPos launch,
			BlockPos landing,
			double launchX,
			double launchY,
			double launchZ,
			double requestedSpeed) {
		if (actor == null || world == null || launch == null || landing == null) {
			throw new IllegalArgumentException("parkour jump capture requires actor, world, launch and landing");
		}
		double commandedSpeed = parkourCommandedSpeed(requestedSpeed);
		double movementSpeed = (float) (commandedSpeed * actor.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED));
		double landingX = landing.getX() + 0.5D;
		double landingZ = landing.getZ() + 0.5D;
		double headingX = landingX - launchX;
		double headingZ = landingZ - launchZ;
		double headingLength = Math.sqrt(headingX * headingX + headingZ * headingZ);
		if (headingLength > 1.0E-4D) {
			headingX /= headingLength;
			headingZ /= headingLength;
		} else {
			headingX = 0.0D;
			headingZ = 0.0D;
		}
		float launchSlipperiness = world.getBlockState(
				BlockPos.ofFloored(launchX, launchY - 0.5000001D, launchZ)).getBlock().getSlipperiness();
		MotionProfile profile = new MotionProfile(
				actor.getWidth(),
				actor.getHeight(),
				Math.max(0.0D, actor.getFinalGravity()),
				movementSpeed,
				commandedSpeed,
				parkourJumpVelocity(actor, world, launch),
				headingX,
				headingZ,
				launchSlipperiness,
				actor.isSprinting(),
				true);
		return new JumpInput(
				actor,
				world,
				launch.toImmutable(),
				landing.toImmutable(),
				launchX,
				launchY,
				launchZ,
				CrossedTerrainGeometry.findStandY(world, landing, actor.getWidth()),
				(int) PlayerParkourReplay.MAX_REPLAY_TICKS,
				profile);
	}

	/**
	 * Replays the captured jump with the same vanilla 1.21.1 movement ordering used by the live
	 * parkour executor: takeoff seed, MoveControl input, jump velocity, collision, drag and gravity.
	 */
	public static JumpPrediction predictParkourJump(JumpInput input) {
		if (input == null) {
			throw new IllegalArgumentException("jump input is required");
		}
		MotionProfile profile = input.profile();
		double landingX = input.landing().getX() + 0.5D;
		double landingZ = input.landing().getZ() + 0.5D;
		double halfWidth = profile.width() * 0.5D;
		Vec3d takeoff = takeoffVelocity(
				input.landing(), input.launchX(), input.launchZ(), profile.jumpVelocity());
		double vx = takeoff.x;
		double vy = profile.jumpVelocity();
		double vz = takeoff.z;
		double x = input.launchX();
		double y = input.launchY();
		double z = input.launchZ();
		boolean onGround = profile.startsOnGround();
		for (int tick = 1; tick <= input.maxTicks(); tick++) {
			float slipperiness = tick == 1 && onGround
					? profile.launchSlipperiness()
					: input.world().getBlockState(BlockPos.ofFloored(x, y - 0.5000001D, z)).getBlock().getSlipperiness();
			double inputFactor = onGround
					? profile.movementSpeed() * (0.21600002F / (slipperiness * slipperiness * slipperiness))
					: 0.02F;
			double toLandingX = landingX - x;
			double toLandingZ = landingZ - z;
			double toLanding = Math.sqrt(toLandingX * toLandingX + toLandingZ * toLandingZ);
			if (toLanding > 1.0E-4D) {
				double steeringInput = profile.movementSpeed() * 0.98D * inputFactor;
				vx += toLandingX / toLanding * steeringInput;
				vz += toLandingZ / toLanding * steeringInput;
			}
			Vec3d movement = new Vec3d(vx, vy, vz);
			Box body = new Box(
					x - halfWidth, y, z - halfWidth,
					x + halfWidth, y + profile.height(), z + halfWidth);
			Vec3d moved = Entity.adjustMovementForCollisions(input.actor(), movement, body, input.world(), List.of());
			x += moved.x;
			y += moved.y;
			z += moved.z;
			boolean sideX = !MathHelper.approximatelyEquals(moved.x, movement.x);
			boolean sideZ = !MathHelper.approximatelyEquals(moved.z, movement.z);
			if ((sideX || sideZ) && onGround) {
				return new JumpPrediction(false, x, y, z, tick, "takeoff-side-collision");
			}
			if (sideX) {
				vx = 0.0D;
			}
			if (sideZ) {
				vz = 0.0D;
			}
			if (moved.y != movement.y && movement.y > 0.0D) {
				vy = 0.0D;
			} else if (moved.y != movement.y) {
				BlockPos actualStand = resolveParkourStand(
						input, x, y, z, Math.max(0.1D, halfWidth - 0.01D));
				double actualStandY = actualStand == null ? Double.NaN
						: CrossedTerrainGeometry.findStandY(input.world(), actualStand, profile.width());
				boolean completes = PlayerParkourReplay.touchdownCompletes(
						input.landing(), input.landingStandY(), actualStand, actualStandY, x, y, z);
				return new JumpPrediction(completes, x, y, z, tick, completes ? "landed" : "missed-landing");
			}
			BlockPos feet = BlockPos.ofFloored(x, y, z);
			float velocityMultiplier = input.world().getBlockState(feet).getBlock().getVelocityMultiplier();
			if (velocityMultiplier == 1.0F) {
				velocityMultiplier = input.world().getBlockState(
						BlockPos.ofFloored(x, y - 0.5000001D, z)).getBlock().getVelocityMultiplier();
			}
			double friction = onGround ? slipperiness * 0.91F : 0.91F;
			vx *= velocityMultiplier * friction;
			vz *= velocityMultiplier * friction;
			vy = (vy - profile.gravity()) * 0.98F;
			onGround = false;
		}
		return new JumpPrediction(false, x, y, z, input.maxTicks(), "timeout");
	}

	static double parkourCommandedSpeed(double requestedSpeed) {
		return Math.max(PARKOUR_REPLAY_MIN_SPEED, requestedSpeed);
	}

	/** Existing replay reach envelope; kept here with the takeoff seed so physics limits have one owner. */
	static double maxHorizontalDistanceSquared(int verticalDelta, boolean extendedRunUp) {
		return extendedRunUp && verticalDelta <= 0
				? MAX_EXTENDED_RUN_UP_LEVEL_OR_DROP_DISTANCE_SQUARED
				: MAX_BASE_HORIZONTAL_DISTANCE_SQUARED;
	}

	static Vec3d takeoffVelocity(BlockPos launch, BlockPos landing, double verticalVelocity) {
		if (launch == null) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		return takeoffVelocity(
				landing, launch.getX() + 0.5D, launch.getZ() + 0.5D, verticalVelocity);
	}

	static Vec3d takeoffVelocity(BlockPos landing, double actorX, double actorZ, double verticalVelocity) {
		if (landing == null) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		double dx = landing.getX() + 0.5D - actorX;
		double dz = landing.getZ() + 0.5D - actorZ;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < 0.0001D) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		double speed = Math.max(
				MIN_TAKEOFF_HORIZONTAL_SPEED,
				Math.min(MAX_TAKEOFF_HORIZONTAL_SPEED, distance * TAKEOFF_SPEED_PER_BLOCK));
		return new Vec3d(dx / distance * speed, verticalVelocity, dz / distance * speed);
	}

	private static double parkourJumpVelocity(Crossed actor, ServerWorld world, BlockPos launch) {
		float feetMultiplier = world.getBlockState(launch).getBlock().getJumpVelocityMultiplier();
		float supportMultiplier = world.getBlockState(launch.down()).getBlock().getJumpVelocityMultiplier();
		float multiplier = feetMultiplier == 1.0F ? supportMultiplier : feetMultiplier;
		return actor.getAttributeValue(EntityAttributes.GENERIC_JUMP_STRENGTH) * multiplier
				+ actor.getJumpBoostVelocityModifier();
	}

	private static BlockPos resolveParkourStand(JumpInput input, double x, double y, double z, double halfWidth) {
		BlockPos feet = BlockPos.ofFloored(x, y, z);
		ArrayList<BlockPos> candidates = new ArrayList<>();
		candidates.add(feet);
		candidates.add(feet.up());
		for (int cellY : new int[] {feet.getY(), feet.getY() + 1}) {
			for (int cellX : new int[] {(int) Math.floor(x - halfWidth), (int) Math.floor(x + halfWidth)}) {
				for (int cellZ : new int[] {(int) Math.floor(z - halfWidth), (int) Math.floor(z + halfWidth)}) {
					candidates.add(new BlockPos(cellX, cellY, cellZ));
				}
			}
		}

		BlockPos best = null;
		double bestVerticalError = Double.MAX_VALUE;
		double bestHorizontalDistance = Double.MAX_VALUE;
		Set<BlockPos> seen = new HashSet<>();
		for (BlockPos candidate : candidates) {
			if (!seen.add(candidate) || !isSafeParkourStand(input, candidate)) {
				continue;
			}
			double surfaceY = CrossedTerrainGeometry.findStandY(input.world(), candidate, input.profile().width());
			if (!Double.isFinite(surfaceY)) {
				continue;
			}
			double verticalError = Math.abs(y - surfaceY);
			if (verticalError > PARKOUR_STAND_VERTICAL_TOLERANCE) {
				continue;
			}
			double dx = candidate.getX() + 0.5D - x;
			double dz = candidate.getZ() + 0.5D - z;
			double horizontalDistance = dx * dx + dz * dz;
			if (verticalError + 1.0E-9D < bestVerticalError
					|| Math.abs(verticalError - bestVerticalError) <= 1.0E-9D
							&& horizontalDistance + 1.0E-9D < bestHorizontalDistance) {
				best = candidate;
				bestVerticalError = verticalError;
				bestHorizontalDistance = horizontalDistance;
			}
		}
		return best;
	}

	private static boolean isSafeParkourStand(JumpInput input, BlockPos feet) {
		ServerWorld world = input.world();
		if (feet == null
				|| !world.isInBuildLimit(feet) || !world.isInBuildLimit(feet.up()) || !world.isInBuildLimit(feet.down())
				|| !world.getWorldBorder().contains(feet)
				|| !world.isChunkLoaded(new ChunkPos(feet).toLong())) {
			return false;
		}
		BlockState feetState = world.getBlockState(feet);
		BlockState headState = world.getBlockState(feet.up());
		BlockState floorState = world.getBlockState(feet.down());
		return feetState.getCollisionShape(world, feet).isEmpty()
				&& headState.getCollisionShape(world, feet.up()).isEmpty()
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& Double.isFinite(CrossedTerrainGeometry.findStandY(world, feet, input.profile().width()));
	}
}
