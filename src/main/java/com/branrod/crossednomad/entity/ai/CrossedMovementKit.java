package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.Optional;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.block.Block;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Bounded physical movement modes driven by {@link CrossedTraversalGoal}.
 *
 * <p>This is deliberately not a Goal and never moves an entity by itself. Traversal remains the
 * sole MOVE owner: the kit validates one committed move and returns the velocity Traversal may
 * apply for that tick. Custom climbing borrows the real vanilla 1.21.1 climbing limits without
 * overriding {@code LivingEntity.isClimbing()}, because vanilla climbing calls {@code onLanding()}
 * and would silently erase accumulated fall state.</p>
 */
final class CrossedMovementKit {
	static final TagKey<Block> CLIMBABLE = TagKey.of(
			RegistryKeys.BLOCK, Identifier.of(CrossedNomad.MOD_ID, "crossed_climbable"));

	/** Vanilla LivingEntity.applyClimbingSpeed horizontal/downward clamp. */
	static final double VANILLA_CLIMB_LIMIT = 0.15000000596046448D;
	/** Vanilla collision/jump climb seed used after applyClimbingSpeed. */
	static final double VANILLA_CLIMB_UPWARD_SPEED = 0.2D;
	private static final double TOP_OUT_HOLD_UPWARD_SPEED = 0.08D;
	private static final double TOP_OUT_LAND_SPEED = -0.08D;
	private static final int MAX_CLIMB_RISE = 8;
	private static final int MAX_ACTIVE_TICKS = 100;
	private static final double MAX_START_DISTANCE_TO_ANCHOR_FACE = 0.80D;
	private static final double TOP_OUT_CENTER_TOLERANCE = 0.14D;

	enum Mode {
		NORMAL,
		CLIMB,
		TOP_OUT
	}

	enum Outcome {
		ACTIVE,
		COMPLETE,
		ABORT
	}

	record ClimbPlan(
			Direction anchorDirection,
			BlockPos startStand,
			BlockPos anchorBase,
			BlockPos anchorTop,
			BlockPos topStand) {
		ClimbPlan {
			if (anchorDirection == null || !anchorDirection.getAxis().isHorizontal()
					|| startStand == null || anchorBase == null || anchorTop == null || topStand == null) {
				throw new IllegalArgumentException("custom climb requires a horizontal anchor and complete geometry");
			}
		}
	}

	record Tick(Outcome outcome, Vec3d velocity, boolean applyVelocity) {
		static Tick active(Vec3d velocity) {
			return new Tick(Outcome.ACTIVE, velocity, true);
		}

		static Tick complete() {
			return new Tick(Outcome.COMPLETE, Vec3d.ZERO, false);
		}

		static Tick abort() {
			return new Tick(Outcome.ABORT, Vec3d.ZERO, false);
		}
	}

	private Mode mode = Mode.NORMAL;
	private ClimbPlan climb;
	private long startedAt = Long.MIN_VALUE;

	boolean isActive() {
		return this.mode != Mode.NORMAL && this.climb != null;
	}

	Mode mode() {
		return this.mode;
	}

	ClimbPlan activeClimb() {
		return this.climb;
	}

	void reset() {
		this.mode = Mode.NORMAL;
		this.climb = null;
		this.startedAt = Long.MIN_VALUE;
	}

	boolean start(ClimbPlan plan, long now) {
		if (plan == null || isActive()) {
			return false;
		}
		this.climb = plan;
		this.mode = Mode.CLIMB;
		this.startedAt = now;
		return true;
	}

	/**
	 * Finds one explicit climbable column beside the current stand. The top must be a real safe stand,
	 * the side corridor must fit the actor, and taking the climb must make real progress toward an
	 * elevated objective. Unknown/unloaded geometry is rejected rather than treated as empty space.
	 */
	static Optional<ClimbPlan> findClimb(
			ServerWorld world,
			Crossed actor,
			BlockPos stand,
			BlockPos target) {
		if (world == null || actor == null || stand == null || target == null
				|| target.getY() < stand.getY() + 2) {
			return Optional.empty();
		}

		double startDistance = stand.getSquaredDistance(target);
		return Direction.Type.HORIZONTAL.stream()
				.map(direction -> climbFrom(world, actor, stand, target, direction, startDistance))
				.filter(Optional::isPresent)
				.map(Optional::get)
				.min(Comparator.comparingDouble(plan -> plan.topStand().getSquaredDistance(target)));
	}

	private static Optional<ClimbPlan> climbFrom(
			ServerWorld world,
			Crossed actor,
			BlockPos stand,
			BlockPos target,
			Direction direction,
			double startDistance) {
		BlockPos anchorBase = stand.offset(direction);
		if (!loaded(world, anchorBase) || !world.getBlockState(anchorBase).isIn(CLIMBABLE)) {
			return Optional.empty();
		}

		BlockPos anchorTop = anchorBase;
		for (int rise = 1; rise < MAX_CLIMB_RISE; rise++) {
			BlockPos next = anchorBase.up(rise);
			if (!loaded(world, next) || !world.getBlockState(next).isIn(CLIMBABLE)) {
				break;
			}
			anchorTop = next;
		}
		BlockPos topStand = anchorTop.up();
		int rise = topStand.getY() - stand.getY();
		if (rise < 2 || rise > MAX_CLIMB_RISE
				|| target.getY() + 1 < topStand.getY()
				|| topStand.getSquaredDistance(target) + 1.0D >= startDistance
				|| !CrossedMotionModel.isSafeParkourStand(world, topStand, actor.getWidth())) {
			return Optional.empty();
		}

		double sideX = stand.getX() + 0.5D;
		double sideZ = stand.getZ() + 0.5D;
		double actorFaceX = sideX + direction.getOffsetX() * actor.getWidth() * 0.5D;
		double actorFaceZ = sideZ + direction.getOffsetZ() * actor.getWidth() * 0.5D;
		double anchorFaceX = anchorBase.getX() + 0.5D - direction.getOffsetX() * 0.5D;
		double anchorFaceZ = anchorBase.getZ() + 0.5D - direction.getOffsetZ() * 0.5D;
		if (Math.hypot(actorFaceX - anchorFaceX, actorFaceZ - anchorFaceZ) > MAX_START_DISTANCE_TO_ANCHOR_FACE) {
			return Optional.empty();
		}

		for (int y = stand.getY(); y <= topStand.getY(); y++) {
			if (!poseClear(world, actor, sideX, y + 0.02D, sideZ)) {
				return Optional.empty();
			}
		}
		if (!topOutSweepClear(world, actor, sideX, sideZ, topStand)) {
			return Optional.empty();
		}
		return Optional.of(new ClimbPlan(direction, stand.toImmutable(), anchorBase.toImmutable(),
				anchorTop.toImmutable(), topStand.toImmutable()));
	}

	Tick tick(Crossed actor, ServerWorld world, long now) {
		if (!isActive() || actor == null || world == null || !actor.isAlive()
				|| actor.isInFluid() || actor.hasVehicle() || actor.hurtTime > 0
				|| now - this.startedAt > MAX_ACTIVE_TICKS
				|| !geometryStillValid(world, actor, this.climb)) {
			return Tick.abort();
		}

		double topY = this.climb.topStand().getY();
		if (this.mode == Mode.CLIMB && actor.getY() >= topY + 0.02D) {
			this.mode = Mode.TOP_OUT;
		}

		if (this.mode == Mode.CLIMB) {
			return Tick.active(climbVelocity(actor, this.climb));
		}

		double targetX = this.climb.topStand().getX() + 0.5D;
		double targetZ = this.climb.topStand().getZ() + 0.5D;
		double dx = targetX - actor.getX();
		double dz = targetZ - actor.getZ();
		double horizontal = Math.hypot(dx, dz);
		if (actor.isOnGround() && horizontal <= 0.35D && Math.abs(actor.getY() - topY) <= 0.25D) {
			return Tick.complete();
		}

		if (horizontal <= TOP_OUT_CENTER_TOLERANCE) {
			return Tick.active(new Vec3d(0.0D, TOP_OUT_LAND_SPEED, 0.0D));
		}
		double speed = Math.min(VANILLA_CLIMB_LIMIT, horizontal);
		double vy = actor.getY() < topY + 0.08D ? TOP_OUT_HOLD_UPWARD_SPEED : 0.0D;
		return Tick.active(new Vec3d(dx / horizontal * speed, vy, dz / horizontal * speed));
	}

	static Vec3d climbVelocity(Crossed actor, ClimbPlan plan) {
		double targetX = plan.anchorBase().getX() + 0.5D;
		double targetZ = plan.anchorBase().getZ() + 0.5D;
		double dx = targetX - actor.getX();
		double dz = targetZ - actor.getZ();
		return new Vec3d(
				MathHelper.clamp(dx, -VANILLA_CLIMB_LIMIT, VANILLA_CLIMB_LIMIT),
				VANILLA_CLIMB_UPWARD_SPEED,
				MathHelper.clamp(dz, -VANILLA_CLIMB_LIMIT, VANILLA_CLIMB_LIMIT));
	}

	private static boolean geometryStillValid(ServerWorld world, Crossed actor, ClimbPlan plan) {
		if (!CrossedMotionModel.isSafeParkourStand(world, plan.topStand(), actor.getWidth())) {
			return false;
		}
		for (int y = plan.anchorBase().getY(); y <= plan.anchorTop().getY(); y++) {
			BlockPos anchor = new BlockPos(plan.anchorBase().getX(), y, plan.anchorBase().getZ());
			if (!loaded(world, anchor) || !world.getBlockState(anchor).isIn(CLIMBABLE)) {
				return false;
			}
		}
		if (actor.getY() <= plan.topStand().getY() + 0.15D) {
			double sideX = plan.startStand().getX() + 0.5D;
			double sideZ = plan.startStand().getZ() + 0.5D;
			return topOutSweepClear(world, actor, sideX, sideZ, plan.topStand());
		}
		return true;
	}

	private static boolean topOutSweepClear(
			ServerWorld world, Crossed actor, double sideX, double sideZ, BlockPos topStand) {
		double targetX = topStand.getX() + 0.5D;
		double targetZ = topStand.getZ() + 0.5D;
		double distance = Math.hypot(targetX - sideX, targetZ - sideZ);
		int samples = Math.max(1, (int) Math.ceil(distance / 0.20D));
		double y = topStand.getY() + 0.05D;
		for (int i = 0; i <= samples; i++) {
			double t = i / (double) samples;
			double x = sideX + (targetX - sideX) * t;
			double z = sideZ + (targetZ - sideZ) * t;
			if (!poseClear(world, actor, x, y, z)) {
				return false;
			}
		}
		return true;
	}

	private static boolean poseClear(ServerWorld world, Crossed actor, double x, double y, double z) {
		BlockPos feet = BlockPos.ofFloored(x, y, z);
		BlockPos head = BlockPos.ofFloored(x, y + actor.getHeight(), z);
		if (!loaded(world, feet) || !loaded(world, head)) {
			return false;
		}
		double halfWidth = Math.max(0.1D, actor.getWidth() * 0.5D - 0.01D);
		double height = Math.max(1.0D, actor.getHeight() - 0.02D);
		Box body = new Box(
				x - halfWidth, y + 0.01D, z - halfWidth,
				x + halfWidth, y + height, z + halfWidth);
		return !world.getBlockCollisions(actor, body).iterator().hasNext();
	}

	private static boolean loaded(ServerWorld world, BlockPos pos) {
		return pos != null && world.isInBuildLimit(pos) && world.getWorldBorder().contains(pos)
				&& world.isChunkLoaded(new ChunkPos(pos).toLong());
	}
}
