package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Phase 3A: a MoveControl replacement rather than another competing MOVE goal.
 * All uncertified travel, jumping, climbing, air, water, terrain work and
 * non-Named archetypes delegate untouched to Minecraft's original controller.
 */
public final class CrossedGroundMoveControl extends MoveControl {
	private final Crossed mob;
	private double commandedSpeed;
	private double filteredSpeed;
	private boolean customTick;
	private float customTurnLimit = 90.0F;
	private int appliedGroundTicks;
	private static final double DIRECT_STOP_DISTANCE = 0.85D;
	private static final float AIR_TURN = 20.0F;
	private static final float SWIM_TURN = 18.0F;
	private boolean sprintJumped;
	private float airSpeed;
	private long steeredAt = Long.MIN_VALUE;
	private double certifiedReach;

	public CrossedGroundMoveControl(Crossed mob) {
		super(mob);
		this.mob = mob;
	}

	@Override
	public void moveTo(double x, double y, double z, double speed) {
		super.moveTo(x, y, z, speed);
		this.commandedSpeed = speed;
	}

	@Override
	public void tick() {
		CrossedTraversalGoal traversal = this.mob.getTraversalGoal();
		if (this.sprintJumped) {
			// The sprint flag exists only for the takeoff tick's vanilla jump impulse.
			this.sprintJumped = false;
			this.mob.setSprinting(false);
		}
		this.airSpeed = 0.0F;
		if (traversal != null && followSwim(traversal)) { return; }
		CrossedPursuitSteering.Command steering = traversal == null ? null : traversal.steerPursuit();
		if (steering != null) {
			// Lining up beside a void is a short careful step, not a run.
			followSteering(steering, traversal.getPursuitSteeringSpeed() * (steering.precise() ? 0.5D : 1.0D));
			return;
		}
		this.steeredAt = Long.MIN_VALUE;
		if (mustBrakeUncertifiedGroundEdge(traversal)) {
			// This is still the one MOVE controller. Clear a stale, uncertified
			// ground MOVE_TO before vanilla can accelerate out over an open void.
			// Never alter gravity/Y or an already committed physical jump/descent.
			this.state = State.WAIT;
			this.filteredSpeed = 0.0D;
			this.mob.setMovementSpeed(0.0F);
			Vec3d velocity = this.mob.getVelocity();
			this.mob.setVelocity(0.0D, velocity.y, 0.0D);
			return;
		}
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| traversal == null || !traversal.isPhase3AGroundTravel()
				|| this.state != State.MOVE_TO || !this.mob.isOnGround()
				|| this.mob.isInFluid() || this.mob.hasVehicle() || this.mob.hurtTime > 0
				|| !hasLevelRunway()) {
			this.filteredSpeed = 0.0D;
			super.tick();
			return;
		}
		double dx = this.targetX - this.mob.getX();
		double dz = this.targetZ - this.mob.getZ();
		double distance = Math.hypot(dx, dz);
		float desiredYaw = CrossedMotionModel.targetYaw(this.targetX, this.targetZ,
				this.mob.getX(), this.mob.getZ());
		float headingError = MathHelper.wrapDegrees(desiredYaw - this.mob.getYaw());
		boolean broad = this.mob.getTarget() instanceof PlayerEntity player
				&& player.isSprinting() && this.mob.isPhase3ASafeFastGround(player);
		CrossedGroundPace.Step step = CrossedGroundPace.next(this.filteredSpeed,
				this.commandedSpeed, distance, headingError, broad);
		this.filteredSpeed = step.speed();
		this.customTurnLimit = step.maxTurnDegrees();
		this.speed = this.filteredSpeed;
		this.customTick = true;
		try {
			super.tick();
			this.appliedGroundTicks++;
		} finally {
			this.customTick = false;
			this.speed = this.commandedSpeed;
		}
	}

	/** Turns a swimmer toward its heading; {@link Crossed#travel} moves it. Also carries the hop onto a bank. */
	private boolean followSwim(CrossedTraversalGoal traversal) {
		CrossedSwimSteering swim = traversal.getSwimSteering();
		long now = this.mob.getWorld().getTime();
		boolean swimming = swim.commandedAt(now) && this.mob.isTouchingWater();
		boolean hopping = !swimming && !this.mob.isOnGround() && !this.mob.isInFluid() && swim.isLeavingWater(now);
		if (!swimming && !hopping) { return false; }
		this.state = State.WAIT;
		this.steeredAt = Long.MIN_VALUE;
		this.filteredSpeed = traversal.getPursuitSteeringSpeed();
		float movement = (float) (this.filteredSpeed * this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED));
		this.mob.setMovementSpeed(movement);
		if (hopping) { this.airSpeed = CrossedJumpTiming.airSpeed(movement); }
		if (Math.hypot(swim.aim().x - this.mob.getX(), swim.aim().z - this.mob.getZ()) > 0.3D) {
			float yaw = CrossedMotionModel.targetYaw(swim.aim().x, swim.aim().z, this.mob.getX(), this.mob.getZ());
			this.mob.setYaw(super.wrapDegrees(this.mob.getYaw(), yaw, SWIM_TURN));
			this.mob.bodyYaw = this.mob.getYaw();
		}
		return true;
	}

	/**
	 * Executes one certified heading with ordinary mob input: yaw, movement speed, JumpControl and, in
	 * the air, the acceleration a sprinting player's input has. Velocity and position are never written.
	 */
	private void followSteering(CrossedPursuitSteering.Command steering, double requested) {
		this.state = State.WAIT;
		this.targetX = steering.x();
		this.targetY = this.mob.getY();
		this.targetZ = steering.z();
		this.commandedSpeed = requested;
		this.certifiedReach = steering.local() == null ? 0.0D : steering.local().clear();
		double attribute = this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		double dx = steering.x() - this.mob.getX();
		double dz = steering.z() - this.mob.getZ();
		boolean grounded = steering.local() != null;
		if (steering.direct() && steering.distance() < DIRECT_STOP_DISTANCE) {
			// Shoulder to shoulder with the player: hold the ground instead of shoving through them.
			this.filteredSpeed = 0.0D;
			this.mob.setMovementSpeed(0.0F);
			return;
		}
		float desiredYaw = CrossedMotionModel.targetYaw(steering.x(), steering.z(), this.mob.getX(), this.mob.getZ());
		float headingError = MathHelper.wrapDegrees(desiredYaw - this.mob.getYaw());
		if (!grounded) {
			// A jump or drop may carry the body past its aim; never spin round to chase it in mid-air.
			if (Math.abs(headingError) < 100.0F && steering.distance() > 0.35D) {
				this.mob.setYaw(super.wrapDegrees(this.mob.getYaw(), desiredYaw, AIR_TURN));
			}
			float movement = (float) (requested * attribute);
			this.filteredSpeed = Math.max(this.filteredSpeed, requested * 0.8D);
			this.mob.setMovementSpeed(movement);
			if (steering.precise()) {
				// Dropping in right beside a standing player: let go of the key instead of sliding past.
				this.mob.setMovementSpeed(0.0F);
			} else if (this.mob.hurtTime == 0) {
				this.airSpeed = CrossedJumpTiming.airSpeed(movement);
			}
			this.steeredAt = this.mob.getWorld().getTime();
			return;
		}
		boolean broad = this.mob.getTarget() instanceof PlayerEntity player
				&& player.isSprinting() && this.mob.isPhase3ASafeFastGround(player);
		CrossedGroundPace.Step step = CrossedGroundPace.next(
				this.filteredSpeed, requested, steering.distance(), headingError, broad);
		this.filteredSpeed = step.speed();
		this.mob.setYaw(super.wrapDegrees(this.mob.getYaw(), desiredYaw, step.maxTurnDegrees()));
		float movement = (float) (this.filteredSpeed * attribute);
		this.mob.setMovementSpeed(movement);
		this.steeredAt = this.mob.getWorld().getTime();
		this.appliedGroundTicks++;
		double length = Math.max(1.0E-6D, Math.hypot(dx, dz));
		Vec3d velocity = this.mob.getVelocity();
		double closing = (velocity.x * dx + velocity.z * dz) / length;
		CrossedGroundCorridor.Result local = steering.local();
		boolean sprintRoom = Math.abs(headingError) < 15.0F && local.clear() - local.riseAt()
				>= CrossedJumpTiming.SPRINT_LANDING_ROOM - this.mob.getWidth()
				&& local.nextRiseAt() - local.riseAt() >= CrossedJumpTiming.SPRINT_LANDING_ROOM;
		CrossedJumpTiming.Decision decision = CrossedJumpTiming.decide(closing, movement, local.riseAt(), sprintRoom);
		if (decision == CrossedJumpTiming.Decision.RUN) {
			return;
		}
		if (decision == CrossedJumpTiming.Decision.SPRINT_JUMP && !this.mob.isSprinting()) {
			// movementSpeed is already set for this tick, so only LivingEntity.jump() sees the sprint.
			this.mob.setSprinting(true);
			this.sprintJumped = true;
			this.mob.setMovementSpeed(movement);
		}
		this.mob.getJumpControl().setActive();
	}

	/** Player-equivalent air input while a steered run is airborne; zero keeps the vanilla mob value. */
	public float getSteeredAirSpeed() { return this.airSpeed; }

		/** Last-chance physical fence for otherwise uncertified Named player
		 * pursuit, including the remembered-player search after direct LOS drops.
		 * Do not apply it to unrelated village investigations or ordinary search
		 * objectives; those have separately certified movement and navigation.
		 * Physically committed parkour and exact terrain services retain ownership. */
	boolean mustBrakeUncertifiedGroundEdge(CrossedTraversalGoal traversal) {
		double dx = this.state == State.MOVE_TO ? this.targetX - this.mob.getX() : this.mob.getVelocity().x;
		double dz = this.state == State.MOVE_TO ? this.targetZ - this.mob.getZ() : this.mob.getVelocity().z;
		return isUnsupportedPursuitStep(traversal, dx, dz, 0.8D);
	}

	/** Final physical check uses the actual travel vector, which may include
	 * accumulated crowd impulses unrelated to the certified MOVE_TO waypoint. */
	public boolean mustBrakeUncertifiedPhysicalStep(Vec3d movement) {
		if (movement == null || isAlongCertifiedHeading(movement)) { return false; }
		return isUnsupportedPursuitStep(this.mob.getTraversalGoal(), movement.x, movement.z,
				Math.max(0.8D, Math.hypot(movement.x, movement.z) + this.mob.getWidth() * 0.5D));
	}

	/** The corridor under this tick's heading was swept with the full body; only deviations need the fence. */
	private boolean isAlongCertifiedHeading(Vec3d movement) {
		if (this.steeredAt != this.mob.getWorld().getTime()
				|| movement.horizontalLength() > this.certifiedReach) { return false; }
		double dx = this.targetX - this.mob.getX();
		double dz = this.targetZ - this.mob.getZ();
		return movement.x * dx + movement.z * dz >= 0.8D * Math.hypot(dx, dz) * movement.horizontalLength();
	}

	private boolean isUnsupportedPursuitStep(CrossedTraversalGoal traversal,
			double dx, double dz, double lookahead) {
			if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
					|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| traversal == null || traversal.isCommittedPhysicalEdgeTransition()
				|| traversal.isTerrainServiceSteering()) {
			return false;
		}
		PlayerEntity player = this.mob.getTarget() instanceof PlayerEntity live
				&& this.mob.isValidLiveTarget(live) ? live : null;
		boolean rememberedPlayerSearch = player == null && this.mob.hasActiveLastKnownTargetSearch();
		if (player == null && !rememberedPlayerSearch) {
			return false;
		}
		double distance = Math.hypot(dx, dz);
		if (!Double.isFinite(distance) || distance < 0.001D) {
			return false;
		}
		BlockPos probe = BlockPos.ofFloored(this.mob.getX() + dx / distance * lookahead,
				this.mob.getY(), this.mob.getZ() + dz / distance * lookahead);
		for (int drop = 0; drop <= Math.max(0, this.mob.getMaximumPlannedDrop()); drop++) {
			BlockPos stand = probe.down(drop);
			if (world.isChunkLoaded(new ChunkPos(stand).toLong())
					&& CrossedMotionModel.isSafeParkourStand(world, stand, this.mob.getWidth())) {
				return false;
			}
			// Open water is a surface to swim in, not a void to stop short of.
			if (world.isChunkLoaded(new ChunkPos(stand).toLong())
					&& CrossedNavigationHelper.isSafeSwimmableNode(this.mob, stand)) {
				return false;
			}
		}
		// A solid, adjacent step with a proven upper stand is not a
		// canopy void. The earlier y/downward-only check silently froze Named
		// before ordinary one-block step-ups toward an elevated player, including
		// after placing a safe cobblestone step below an oak crown. Restrict this
		// exception to the immediate neighboring block: an unsupported gap or
		// a distant raised landing cannot be treated as a walkable step.
		BlockPos feet = this.mob.getBlockPos();
		if (probe.getY() == feet.getY()
				&& isGroundedNeighbour(world, feet, probe)
				&& world.isChunkLoaded(new ChunkPos(probe).toLong())
				&& world.getBlockState(probe).isFullCube(world, probe)
				&& CrossedMotionModel.isSafeParkourStand(world, probe.up(), this.mob.getWidth())) {
			return false;
		}
		// Target loss changes the selected objective to SEARCH/STRUCTURE_SEARCH.
		// The retained, witnessed player memory does not certify walking off its
		// last supported lip, even if vanilla keeps a partial route toward it.
		if (rememberedPlayerSearch) {
			return true;
		}
		// A safely supported live target may require a valid pillar/roof approach.
		// Preserve the previously passing pursuit condition and the earlier
		// near-lip prediction rather than applying a blanket player-edge ban.
		if (this.mob.getY() - player.getY() > this.mob.getMaximumPlannedDrop() + 0.75D
				|| !CrossedMotionModel.isSafeParkourStand(world, player.getBlockPos(), this.mob.getWidth())) {
			return true;
		}
		BlockPos playerForward = BlockPos.ofFloored(
				player.getX() + dx / distance * 0.65D,
				player.getY(),
				player.getZ() + dz / distance * 0.65D);
		return !world.isChunkLoaded(new ChunkPos(playerForward).toLong())
				|| !CrossedMotionModel.isSafeParkourStand(world, playerForward, this.mob.getWidth());
	}

	/** One cell away; a diagonal step also needs both cells it passes between to be ground or water, never a void corner. */
	private boolean isGroundedNeighbour(ServerWorld world, BlockPos feet, BlockPos probe) {
		int dx = Math.abs(probe.getX() - feet.getX());
		int dz = Math.abs(probe.getZ() - feet.getZ());
		if (dx + dz == 1) { return true; }
		return dx == 1 && dz == 1
				&& isGroundOrStep(world, new BlockPos(probe.getX(), feet.getY(), feet.getZ()))
				&& isGroundOrStep(world, new BlockPos(feet.getX(), feet.getY(), probe.getZ()));
	}

	private boolean isGroundOrStep(ServerWorld world, BlockPos cell) {
		return world.isChunkLoaded(new ChunkPos(cell).toLong())
				&& (world.getBlockState(cell).isFullCube(world, cell)
						|| CrossedMotionModel.isSafeParkourStand(world, cell, this.mob.getWidth())
						|| CrossedNavigationHelper.isSafeSwimmableNode(this.mob, cell)
						|| CrossedNavigationHelper.isSafeSwimmableNode(this.mob, cell.down()));
	}

	@Override
	protected float wrapDegrees(float from, float to, float max) {
		return super.wrapDegrees(from, to, this.customTick ? Math.min(max, this.customTurnLimit) : max);
	}

	public int getPhase3AGroundTicks() { return this.appliedGroundTicks; }

	/**
	 * 3A may shape acceleration only when the loaded, upcoming ground really is
	 * level and full height. Slabs, stairs, step-downs and partial-block runways
	 * already have faithfully tested vanilla motion timings; those return to
	 * normal MoveControl until the later 3B takeoff/momentum reconciliation.
	 */
	private boolean hasLevelRunway() {
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| Math.abs(this.mob.getY() - Math.rint(this.mob.getY())) > 0.06D) {
			return false;
		}
		double dx = this.targetX - this.mob.getX();
		double dz = this.targetZ - this.mob.getZ();
		double length = Math.hypot(dx, dz);
		if (length < 0.01D) { return false; }
		int floorY = MathHelper.floor(this.mob.getY() - 0.06D);
		// Look far enough across the full approach, not just the current tile:
		// frequent one- and two-cell slabs must not repeatedly reset acceleration.
		for (int step = 0; step <= 8; step++) {
			BlockPos floor = BlockPos.ofFloored(
					this.mob.getX() + dx / length * step, floorY,
					this.mob.getZ() + dz / length * step);
			if (!world.isChunkLoaded(new ChunkPos(floor).toLong())
					|| !world.getBlockState(floor).isFullCube(world, floor)) {
				return false;
			}
		}
		return true;
	}
}
