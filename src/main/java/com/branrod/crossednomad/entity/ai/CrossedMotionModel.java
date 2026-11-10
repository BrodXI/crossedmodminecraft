package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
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
 * without moving the actor, touching navigation, toggling sprint, or changing terrain. A SPRINT
 * jump is modelled from vanilla's own sprint speed modifier and jump impulse; traversal applies
 * the real sprint state during execution.</p>
 *
 * <p>It also owns parkour stand resolution, so simulated touchdown and live replay COMPLETE judge
 * the stand carrying Named with the same rule.</p>
 */
public final class CrossedMotionModel {
	private static final double PARKOUR_REPLAY_MIN_SPEED = 1.25D;
	private static final double TAKEOFF_SPEED_PER_BLOCK = 0.155D;
	private static final double MIN_TAKEOFF_HORIZONTAL_SPEED = 0.20D;
	private static final double MAX_TAKEOFF_HORIZONTAL_SPEED = 0.48D;
	private static final double MAX_BASE_HORIZONTAL_DISTANCE_SQUARED = 3.5D * 3.5D;
	private static final double MAX_EXTENDED_RUN_UP_LEVEL_OR_DROP_DISTANCE_SQUARED = 4.0D * 4.0D;
	private static final double MAX_SPRINT_LEVEL_OR_DROP_DISTANCE_SQUARED = 4.5D * 4.5D;
	private static final int MIN_SPRINT_VERTICAL_DELTA = -2;
	/** Vanilla LivingEntity.jump's horizontal sprint impulse. */
	private static final double SPRINT_JUMP_IMPULSE = 0.2D;
	/** Vanilla's temporary minecraft:sprinting ADD_MULTIPLIED_TOTAL movement-speed modifier. */
	private static final Identifier SPRINTING_SPEED_MODIFIER_ID = Identifier.ofVanilla("sprinting");
	private static final double SPRINTING_SPEED_FACTOR = 1.0D + 0.30000001192092896D;
	private static final double PARKOUR_STAND_VERTICAL_TOLERANCE = 0.75D;

	private CrossedMotionModel() {
	}

	/**
	 * How a parkour jump leaves the ground. SPRINT is derived from geometry alone: a level or dropping
	 * link beyond the four-block ordinary envelope. Only an extended run-up may borrow its envelope.
	 */
	public enum JumpKind {
		NORMAL,
		SPRINT
	}

	public static JumpKind jumpKind(BlockPos launch, BlockPos landing) {
		if (launch == null || landing == null) {
			return JumpKind.NORMAL;
		}
		int dx = landing.getX() - launch.getX();
		int dy = landing.getY() - launch.getY();
		int dz = landing.getZ() - launch.getZ();
		double horizontalDistanceSquared = dx * dx + dz * dz;
		return dy <= 0 && dy >= MIN_SPRINT_VERTICAL_DELTA
				&& horizontalDistanceSquared > MAX_EXTENDED_RUN_UP_LEVEL_OR_DROP_DISTANCE_SQUARED
				&& horizontalDistanceSquared <= MAX_SPRINT_LEVEL_OR_DROP_DISTANCE_SQUARED
				? JumpKind.SPRINT : JumpKind.NORMAL;
	}

	/**
	 * The velocity replay seeds before JumpControl fires, and the heading vanilla jumps along. A sprint
	 * takeoff keeps the ordinary seed as the post-jump momentum: the seed is shortened by vanilla's real
	 * sprint impulse, which LivingEntity.jump then adds back along {@code yaw}.
	 */
	public record Takeoff(JumpKind kind, Vec3d preJumpVelocity, float yaw) {
		public boolean sprinting() {
			return this.kind == JumpKind.SPRINT;
		}

		/** Velocity right after vanilla LivingEntity.jump: Y replaced, plus the sprint impulse when sprinting. */
		public Vec3d launchVelocity(double jumpVelocity) {
			Vec3d jumped = new Vec3d(this.preJumpVelocity.x, jumpVelocity, this.preJumpVelocity.z);
			return sprinting() ? jumped.add(sprintJumpImpulse(this.yaw)) : jumped;
		}
	}

	public static Takeoff takeoff(
			JumpKind kind, BlockPos landing, double actorX, double actorZ, double verticalVelocity) {
		Vec3d seed = takeoffVelocity(landing, actorX, actorZ, verticalVelocity);
		if (kind != JumpKind.SPRINT || landing == null) {
			return new Takeoff(JumpKind.NORMAL, seed, Float.NaN);
		}
		double dx = landing.getX() + 0.5D - actorX;
		double dz = landing.getZ() + 0.5D - actorZ;
		// Exactly MoveControl MOVE_TO's heading toward the landing target, normalized as its wrapDegrees does.
		float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0F / (float) Math.PI) - 90.0F;
		if (yaw < 0.0F) {
			yaw += 360.0F;
		} else if (yaw > 360.0F) {
			yaw -= 360.0F;
		}
		double seedSpeed = Math.sqrt(seed.x * seed.x + seed.z * seed.z);
		double scale = seedSpeed < 1.0E-9D ? 0.0D : Math.max(0.0D, seedSpeed - SPRINT_JUMP_IMPULSE) / seedSpeed;
		return new Takeoff(JumpKind.SPRINT, new Vec3d(seed.x * scale, verticalVelocity, seed.z * scale), yaw);
	}

	/**
	 * Vanilla {@code LivingEntity.jump()} preserves the entity's current horizontal velocity, replaces
	 * only Y with jump velocity, then adds the sprint impulse when sprinting. This captures that real
	 * incoming momentum without mutating the actor; prediction can decide whether it is safe to keep.
	 */
	static Takeoff momentumTakeoff(
			JumpKind kind,
			BlockPos landing,
			double actorX,
			double actorZ,
			Vec3d currentVelocity) {
		Vec3d incoming = currentVelocity == null ? Vec3d.ZERO : currentVelocity;
		if (kind != JumpKind.SPRINT || landing == null) {
			return new Takeoff(JumpKind.NORMAL, incoming, Float.NaN);
		}
		float yaw = idealTakeoffYaw(kind, landing, actorX, actorZ);
		return new Takeoff(JumpKind.SPRINT, incoming, yaw);
	}

	/** Vanilla LivingEntity.jump's sprint term for an entity facing {@code yaw}. */
	public static Vec3d sprintJumpImpulse(float yaw) {
		float radians = yaw * (float) (Math.PI / 180.0);
		return new Vec3d(-MathHelper.sin(radians) * SPRINT_JUMP_IMPULSE, 0.0D,
				MathHelper.cos(radians) * SPRINT_JUMP_IMPULSE);
	}

	/**
	 * Immutable actor/command scalars captured before prediction begins. Every component is read by
	 * {@link #predictParkourJump}.
	 */
	public record MotionProfile(
			double width,
			double height,
			double gravity,
			double movementSpeed,
			double jumpVelocity,
			float launchSlipperiness,
			boolean startsOnGround) {
	}

	/**
	 * Request for one currently supported Crossed parkour jump prediction. The scalars are fixed at
	 * capture; actor and world are live references used only for read-only collision/block queries.
	 */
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
			MotionProfile profile,
			JumpKind kind,
			float launchYaw) {
	}

	/** Where and when a simulated physical jump first touches down, or why it never completes. */
	public record JumpPrediction(
			boolean completes,
			double x,
			double y,
			double z,
			int ticks,
			String outcome,
			boolean headBump,
			boolean takeoffHeadBump) {
	}

	/**
	 * One physically simulated takeoff choice. Real incoming momentum wins only when that exact
	 * trajectory completes; otherwise the established landing-directed seed remains the fallback.
	 */
	public record TakeoffSelection(Takeoff takeoff, JumpPrediction prediction, boolean preservesMomentum) {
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
		JumpKind kind = jumpKind(launch, landing);
		return captureParkourJump(actor, world, launch, landing, launchX, launchY, launchZ, requestedSpeed,
				kind, idealTakeoffYaw(kind, landing, launchX, launchZ));
	}

	/** Captures the jump as {@code kind}; a SPRINT profile reads the sprint-boosted speed without sprinting. */
	public static JumpInput captureParkourJump(
			Crossed actor,
			ServerWorld world,
			BlockPos launch,
			BlockPos landing,
			double launchX,
			double launchY,
			double launchZ,
			double requestedSpeed,
			JumpKind kind) {
		return captureParkourJump(actor, world, launch, landing, launchX, launchY, launchZ, requestedSpeed,
				kind, idealTakeoffYaw(kind, landing, launchX, launchZ));
	}

	/**
	 * Captures an exact live takeoff heading. Route planning uses the ideal landing heading above;
	 * runtime fidelity checks use the body yaw that vanilla MoveControl will actually turn from.
	 */
	public static JumpInput captureParkourJump(
			Crossed actor,
			ServerWorld world,
			BlockPos launch,
			BlockPos landing,
			double launchX,
			double launchY,
			double launchZ,
			double requestedSpeed,
			float launchYaw) {
		JumpKind kind = jumpKind(launch, landing);
		return captureParkourJump(actor, world, launch, landing, launchX, launchY, launchZ, requestedSpeed,
				kind, kind == JumpKind.SPRINT ? idealTakeoffYaw(kind, landing, launchX, launchZ) : launchYaw);
	}

	private static JumpInput captureParkourJump(
			Crossed actor,
			ServerWorld world,
			BlockPos launch,
			BlockPos landing,
			double launchX,
			double launchY,
			double launchZ,
			double requestedSpeed,
			JumpKind kind,
			float launchYaw) {
		if (actor == null || world == null || launch == null || landing == null || kind == null) {
			throw new IllegalArgumentException("parkour jump capture requires actor, world, launch, landing and kind");
		}
		double commandedSpeed = parkourCommandedSpeed(requestedSpeed);
		double movementSpeed = (float) (commandedSpeed * movementSpeedAttribute(actor, kind));
		float launchSlipperiness = world.getBlockState(
				BlockPos.ofFloored(launchX, launchY - 0.5000001D, launchZ)).getBlock().getSlipperiness();
		MotionProfile profile = new MotionProfile(
				actor.getWidth(),
				actor.getHeight(),
				Math.max(0.0D, actor.getFinalGravity()),
				movementSpeed,
				parkourJumpVelocity(actor, world, launch),
				launchSlipperiness,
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
					profile,
					kind,
					launchYaw);
	}

	private static float idealTakeoffYaw(JumpKind kind, BlockPos landing, double actorX, double actorZ) {
		if (landing == null) {
			return 0.0F;
		}
		return targetYaw(landing.getX() + 0.5D, landing.getZ() + 0.5D, actorX, actorZ);
	}

	static float targetYaw(double targetX, double targetZ, double actorX, double actorZ) {
		return (float) (MathHelper.atan2(targetZ - actorZ, targetX - actorX) * 180.0F / (float) Math.PI) - 90.0F;
	}

	/** Exact MoveControl.wrapDegrees(current, target, 90) behavior from mapped 1.21.1. */
	static float moveControlYawStep(float currentYaw, float targetYaw) {
		float delta = MathHelper.wrapDegrees(targetYaw - currentYaw);
		if (delta > 90.0F) {
			delta = 90.0F;
		}
		if (delta < -90.0F) {
			delta = -90.0F;
		}
		float yaw = currentYaw + delta;
		if (yaw < 0.0F) {
			yaw += 360.0F;
		} else if (yaw > 360.0F) {
			yaw -= 360.0F;
		}
		return yaw;
	}

	/** True when mapped 1.21.1 MoveControl's single 90-degree yaw step can fully face this target. */
	static boolean canMoveControlFaceTargetThisTick(
			float currentYaw,
			double targetX,
			double targetZ,
			double actorX,
			double actorZ) {
		float desired = targetYaw(targetX, targetZ, actorX, actorZ);
		return Math.abs(MathHelper.wrapDegrees(desired - currentYaw)) <= 90.0F;
	}

	/**
	 * GENERIC_MOVEMENT_SPEED as MoveControl will read it. SPRINT adds vanilla's ADD_MULTIPLIED_TOTAL
	 * sprint modifier arithmetically when it is not already applied; the actor is untouched.
	 */
	private static double movementSpeedAttribute(Crossed actor, JumpKind kind) {
		double value = actor.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		if (kind != JumpKind.SPRINT) {
			return value;
		}
		EntityAttributeInstance instance = actor.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		boolean sprintApplied = instance != null && instance.hasModifier(SPRINTING_SPEED_MODIFIER_ID);
		return sprintApplied ? value : value * SPRINTING_SPEED_FACTOR;
	}

	/**
	 * Replays the captured jump with Named's real vanilla 1.21.1 movement order: replay sets the
	 * takeoff velocity and MoveControl input toward the landing, JumpControl jumps, forward input is
	 * damped by 0.98, ground input/friction apply on the takeoff tick, air input and 0.91 drag
	 * afterwards, and every tick moves Named's real bounding box with vanilla block collision. Any
	 * side collision on the takeoff tick fails; touchdown must satisfy the same landing test as
	 * replay COMPLETE.
	 */
	public static JumpPrediction predictParkourJump(JumpInput input) {
		if (input == null) {
			throw new IllegalArgumentException("jump input is required");
		}
		MotionProfile profile = input.profile();
		Takeoff fallback = takeoff(
				input.kind(), input.landing(), input.launchX(), input.launchZ(), profile.jumpVelocity());
		return predictParkourJump(input, fallback);
	}

	/**
	 * Predicts one jump from an explicit pre-jump takeoff state. This lets live execution ask whether
	 * vanilla's actual incoming momentum is safe without mutating the actor or weakening the fallback.
	 */
	static JumpPrediction predictParkourJump(JumpInput input, Takeoff selectedTakeoff) {
		if (input == null || selectedTakeoff == null) {
			throw new IllegalArgumentException("jump input and takeoff are required");
		}
		if (selectedTakeoff.kind() != input.kind()) {
			throw new IllegalArgumentException("takeoff kind must match jump input");
		}
		MotionProfile profile = input.profile();
		double landingX = input.landing().getX() + 0.5D;
		double landingZ = input.landing().getZ() + 0.5D;
		double halfWidth = profile.width() * 0.5D;
		// Explicit pre-jump X/Z, then LivingEntity.jump replaces Y and adds the sprint impulse if needed.
		Vec3d takeoff = selectedTakeoff.launchVelocity(profile.jumpVelocity());
		double vx = takeoff.x;
		double vy = profile.jumpVelocity();
		double vz = takeoff.z;
		double x = input.launchX();
		double y = input.launchY();
		double z = input.launchZ();
		float yaw = input.kind() == JumpKind.SPRINT
				? selectedTakeoff.yaw()
				: input.launchYaw();
		boolean onGround = profile.startsOnGround();
		boolean headBump = false;
		boolean takeoffHeadBump = false;
		for (int tick = 1; tick <= input.maxTicks(); tick++) {
			float slipperiness = tick == 1 && onGround
					? profile.launchSlipperiness()
					: input.world().getBlockState(BlockPos.ofFloored(x, y - 0.5000001D, z)).getBlock().getSlipperiness();
			double inputFactor = onGround
					? profile.movementSpeed() * (0.21600002F / (slipperiness * slipperiness * slipperiness))
					: 0.02F;
			double toLandingX = landingX - x;
			double toLandingZ = landingZ - z;
			double toLandingSquared = toLandingX * toLandingX + toLandingZ * toLandingZ;
			if (toLandingSquared > 2.500000277905201E-7D) {
				// Every replay tick reissues MOVE_TO. Vanilla turns body yaw by at most 90 degrees,
				// then LivingEntity.updateVelocity rotates forward input through that body yaw.
				yaw = moveControlYawStep(yaw, targetYaw(landingX, landingZ, x, z));
				double steeringInput = profile.movementSpeed() * 0.98D * inputFactor;
				float radians = yaw * (float) (Math.PI / 180.0D);
				vx += -MathHelper.sin(radians) * steeringInput;
				vz += MathHelper.cos(radians) * steeringInput;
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
				// Vanilla may step up here; that grounded branch is not modelled, so stay conservative.
				return new JumpPrediction(
						false, x, y, z, tick, "takeoff-side-collision", headBump, takeoffHeadBump);
			}
			// Airborne contact zeroes only the blocked velocity component, exactly as Entity.move does.
			if (sideX) {
				vx = 0.0D;
			}
			if (sideZ) {
				vz = 0.0D;
			}
			if (moved.y != movement.y && movement.y > 0.0D) {
				headBump = true;
				takeoffHeadBump |= tick == 1;
				if (input.kind() == JumpKind.SPRINT) {
					// P3 sprint jumps are clean arcs only; a head-bump recovery stays an ordinary-jump case.
					return new JumpPrediction(
							false, x, y, z, tick, "sprint-head-bump", true, takeoffHeadBump);
				}
				// A head bump cancels vertical velocity (Block.onEntityLand) but not the jump's momentum.
				vy = 0.0D;
			} else if (moved.y != movement.y) {
				ServerWorld world = input.world();
				double width = profile.width();
				BlockPos actualStand = resolveParkourStand(x, y, z, Math.max(0.1D, halfWidth - 0.01D),
						feet -> isSafeParkourStand(world, feet, width),
						feet -> CrossedTerrainGeometry.findStandY(world, feet, width));
				double actualStandY = actualStand == null ? Double.NaN
						: CrossedTerrainGeometry.findStandY(world, actualStand, width);
				boolean completes = PlayerParkourReplay.touchdownCompletes(
						input.landing(), input.landingStandY(), actualStand, actualStandY, x, y, z);
				return new JumpPrediction(
						completes, x, y, z, tick,
						completes ? "landed" : "missed-landing",
						headBump,
						takeoffHeadBump);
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
		return new JumpPrediction(
				false, x, y, z, input.maxTicks(), "timeout", headBump, takeoffHeadBump);
	}

	/**
	 * Selects the most player-like safe takeoff from the exact live pose. Vanilla-preserved momentum
	 * is preferred only when its full collision-aware prediction completes; the prior synthetic seed
	 * is retained as a conservative fallback.
	 */
	public static TakeoffSelection selectTakeoff(JumpInput input, Vec3d currentVelocity) {
		if (input == null) {
			throw new IllegalArgumentException("jump input is required");
		}
		Vec3d incoming = currentVelocity == null ? Vec3d.ZERO : currentVelocity;
		Takeoff momentum = momentumTakeoff(
				input.kind(), input.landing(), input.launchX(), input.launchZ(), incoming);
		JumpPrediction momentumPrediction = predictParkourJump(input, momentum);
		if (momentumPrediction.completes() && !momentumPrediction.takeoffHeadBump()) {
			return new TakeoffSelection(momentum, momentumPrediction, true);
		}

		Takeoff fallback = takeoff(
				input.kind(), input.landing(), input.launchX(), input.launchZ(), incoming.y);
		return new TakeoffSelection(fallback, predictParkourJump(input, fallback), false);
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

	/** With {@code sprintJumps}, an extended level/drop run-up may reach the SPRINT band out to 4.5 blocks. */
	static double maxHorizontalDistanceSquared(int verticalDelta, boolean extendedRunUp, boolean sprintJumps) {
		return sprintJumps && extendedRunUp && verticalDelta <= 0
				? MAX_SPRINT_LEVEL_OR_DROP_DISTANCE_SQUARED
				: maxHorizontalDistanceSquared(verticalDelta, extendedRunUp);
	}

	static Vec3d takeoffVelocity(BlockPos launch, BlockPos landing, double verticalVelocity) {
		if (launch == null) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		return takeoffVelocity(
				landing, launch.getX() + 0.5D, launch.getZ() + 0.5D, verticalVelocity);
	}

	/**
	 * Aims from where the actor actually stands to the landing center. An off-center takeoff
	 * (anywhere inside the launch radius) otherwise flies parallel to the planned line and lands
	 * off-center, which compounds across consecutive hops.
	 */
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

	/**
	 * The stand Named actually occupies for parkour: the safe feet/above-fractional-support/footprint
	 * cell whose real surface is vertically closest to Named, then horizontally closest. After an
	 * imperfect landing the body center can hang over an unsupported cell while the footprint still
	 * rests on a neighbouring block. Shared by prediction touchdown and live launch/run-up/COMPLETE.
	 */
	static BlockPos resolveParkourStand(
			double x,
			double y,
			double z,
			double halfWidth,
			Predicate<BlockPos> safeStand,
			ToDoubleFunction<BlockPos> standY) {
		if (safeStand == null || standY == null) {
			return null;
		}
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
			if (!seen.add(candidate) || !safeStand.test(candidate)) {
				continue;
			}
			double surfaceY = standY.applyAsDouble(candidate);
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

	/** Loaded, in-bounds, collision/fluid/hazard-free feet and head cells over a finite support for this width. */
	static boolean isSafeParkourStand(ServerWorld world, BlockPos feet, double width) {
		return Double.isFinite(safeParkourStandY(world, feet, width));
	}

	static double safeParkourStandY(ServerWorld world, BlockPos feet, double width) {
		if (feet == null
				|| !world.isInBuildLimit(feet) || !world.isInBuildLimit(feet.up()) || !world.isInBuildLimit(feet.down())
				|| !world.getWorldBorder().contains(feet)
				|| !world.isChunkLoaded(new ChunkPos(feet).toLong())) {
			return Double.NaN;
		}
		BlockState feetState = world.getBlockState(feet);
		BlockState headState = world.getBlockState(feet.up());
		BlockState floorState = world.getBlockState(feet.down());
		boolean clear = feetState.getCollisionShape(world, feet).isEmpty()
				&& headState.getCollisionShape(world, feet.up()).isEmpty()
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& !CrossedTerrainGeometry.isHazardous(floorState);
		return clear ? CrossedTerrainGeometry.findStandY(world, feet, width) : Double.NaN;
	}
}
