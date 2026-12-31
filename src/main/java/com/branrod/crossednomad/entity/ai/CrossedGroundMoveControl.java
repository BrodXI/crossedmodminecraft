package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.DoorBlock;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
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
	private long movementCommandRevision;
	private double filteredSpeed;
	private boolean customTick;
	private float customTurnLimit = 90.0F;
	private int appliedGroundTicks;
	private int directGroundTicks;
	private CrossedTerrainActionExecutor.WetExitSwimCommand wetExitSwim;
	private static final double DIRECT_STOP_DISTANCE = 0.85D;
	private static final float AIR_TURN = 20.0F;
	/** Steering that resumes this soon only lost its certified line; ordinary travel never had the body. */
	private static final long LOST_LINE_TICKS = 4L;
	private static final float SWIM_TURN = 18.0F;
	private boolean sprintJumped;
	/** Up to this far they give way without turning round. */
	private static final double SIDESTEP = 1.25D;
	private boolean sidestepped;
	private float airSpeed;
	private long steeredAt = Long.MIN_VALUE;
	private double certifiedReach;
	private final CampfireFootwork campfireFootwork = new CampfireFootwork();

	/** Genuine damage only arms a short local watch; it is never cancelled or reduced. */
	public void noticeCampfireContact() { this.campfireFootwork.notice(); }

	boolean swimsFromLava() { return this.campfireFootwork.swimsOff(); }

	public boolean seesLava() { return this.campfireFootwork.seesLava(); }

	/** Apply local ground footwork after actual travel has combined movement inputs. */
	public Vec3d avoidCampfireStep(Vec3d movement) {
		return this.campfireFootwork.avoidEntry(this.mob, movement);
	}

	/** The traversal Goal's swim steering owns this tick's chase through water. */
	public boolean isSwimPursuitActive() { return this.mob.isSwimPursuing() && this.mob.isTouchingWater(); }

	void steerOwnedWetExit(CrossedTerrainActionExecutor.WetExitSwimCommand command) {
		this.wetExitSwim = command;
	}

	/** Same-height wet leg of an already claimed bank exit; pursuit itself swims through {@link #followSwim}. */
	private void tickSwimming(Vec3d aim, double speedMultiplier) {
		// Vanilla LivingEntity.travel still performs collision-limited SELF movement,
		// fluid drag and gravity. Apply bounded thrust, never position or no-gravity.
		Vec3d delta = aim.subtract(this.mob.getPos());
		double distance = delta.length();
		double speed = Math.min(0.30, this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED)
				* speedMultiplier * 0.82);
		Vec3d desired = distance > 0.001
				? delta.multiply(Math.min(speed, distance * 0.45) / distance) : Vec3d.ZERO;
		Vec3d velocity = this.mob.getVelocity();
		// Gradual correction preserves knockback and water currents; vanilla water
		// drag then naturally bounds the achieved speed.
		Vec3d correction = desired.subtract(velocity);
		double limit = 0.085;
		if (correction.length() > limit) { correction = correction.normalize().multiply(limit); }
		this.mob.setVelocity(velocity.add(correction));
		if (Math.abs(delta.x) + Math.abs(delta.z) > 0.001) {
			float yaw = CrossedMotionModel.targetYaw(aim.x, aim.z,
					this.mob.getX(), this.mob.getZ());
			this.mob.setYaw(this.wrapDegrees(this.mob.getYaw(), yaw, 90.0F));
		}
		this.state = State.WAIT;
		this.filteredSpeed = 0.0;
		this.mob.setMovementSpeed(0.0F);
		super.tick();
	}

	public CrossedGroundMoveControl(Crossed mob) {
		super(mob);
		this.mob = mob;
	}

	@Override
	public void moveTo(double x, double y, double z, double speed) {
		this.movementCommandRevision++;
		this.wetExitSwim = null;
		super.moveTo(x, y, z, speed);
		this.commandedSpeed = speed;
	}

	@Override
	public void strafeTo(float forward, float sideways) {
		this.movementCommandRevision++;
		super.strafeTo(forward, sideways);
	}

	/** Read-only MOVE provenance for a pathless crowd yield; no motion is changed. */
	long movementCommandRevision() { return this.movementCommandRevision; }
	boolean hasPendingMovementIntent() { return this.state != State.WAIT; }

	/**
	 * Only the water-exit executor's already certified final dry upward crossing
	 * calls this. Vanilla moveTo deliberately preserves JUMPING until landing;
	 * after the owned ascent that would continue the previous waypoint's heading
	 * instead of the live dry landing command. Re-arm ordinary MOVE_TO without
	 * replacing vanilla horizontal acceleration, turning, gravity or collision.
	 */
	void steerOwnedDryExitCrossing(double x, double y, double z, double speed) {
		moveTo(x, y, z, speed);
		if (this.state == State.JUMPING && !this.mob.isTouchingWater()
				&& !this.mob.isOnGround() && !this.mob.hasVehicle()) {
			this.state = State.MOVE_TO;
		}
	}

	@Override
	public void tick() {
		CrossedTraversalGoal traversal = this.mob.getTraversalGoal();
		CrossedTerrainActionExecutor.WetExitSwimCommand exit = this.wetExitSwim;
		this.wetExitSwim = null;
		if (this.sprintJumped) {
			// The sprint flag exists only for the takeoff tick's vanilla jump impulse.
			this.sprintJumped = false;
			this.mob.setSprinting(false);
		}
		this.airSpeed = 0.0F;
		if (this.sidestepped) {
			this.sidestepped = false;
			this.mob.setSidewaysSpeed(0.0F);
		}
		Vec3d cool = this.campfireFootwork.steer(this.mob);
		if (cool != null && this.mob.getTarget() != null && !this.mob.isOnFire() && !this.mob.isInLava()
				&& Math.hypot(cool.x - this.mob.getX(), cool.z - this.mob.getZ()) < (this.mob.isTouchingWater() ? 0.3D : SIDESTEP)) {
			sidestep(cool.x - this.mob.getX(), cool.z - this.mob.getZ());
			return;
		}
		if (cool != null) {
			// Override only this tick's heading. The pursuit goal, path, melee/ranged attack
			// and target stay live; knockback, gravity and collision still use vanilla travel.
			double x = this.targetX, y = this.targetY, z = this.targetZ, oldSpeed = this.speed;
			State previous = this.state;
			this.filteredSpeed = 0.0D;
			super.moveTo(cool.x, cool.y, cool.z, 1.0D);
			this.state = State.MOVE_TO;
			super.tick();
			// A mob wades through lava, and swims, with a third of the strength a player has there, and burns up in it.
			if (this.mob.isInLava() || this.mob.isTouchingWater()) { this.mob.setForwardSpeed(1.0F); }
			this.targetX = x;
			this.targetY = y;
			this.targetZ = z;
			this.speed = oldSpeed;
			this.state = previous;
			return;
		}
		if (traversal != null && followSwim(traversal)) { return; }
		CrossedPursuitSteering.Command steering = traversal == null ? null : traversal.steerPursuit();
		if (steering != null ? this.campfireFootwork.waitsForLava(this.mob, steering.x() - this.mob.getX(), steering.z() - this.mob.getZ())
				: this.state == State.MOVE_TO && this.campfireFootwork.waitsForLava(this.mob, this.targetX - this.mob.getX(), this.targetZ - this.mob.getZ())) {
			this.state = State.WAIT;
			this.filteredSpeed = 0.0D;
			this.mob.setMovementSpeed(0.0F);
			return;
		}
		// A distant runner's certified sprint segment outranks following the same path node by node. The
		// straight corridor to the player keeps its own heading, but may run it at that segment's sprint.
		Vec3d rearSegment = traversal == null ? null
				: traversal.updateRearOwnedSprintSegment(this, this.state == State.MOVE_TO);
		if (steering != null && (steering.direct() || rearSegment == null)) {
			if (steering.direct()) { this.directGroundTicks++; }
			// Lining up beside a void is a short careful step, not a run.
			followSteering(steering, traversal.getPursuitSteeringSpeed() * (steering.precise() ? 0.5D : 1.0D));
			return;
		}
		if (mustBrakeUncertifiedGroundEdge(traversal)) {
			if (traversal != null) { traversal.revokeRearOwnedSprintSegment(); }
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
				|| !hasLevelRunway() && rearSegment == null && directGroundBearing(traversal) == null) {
			this.filteredSpeed = 0.0D;
			super.tick();
			return;
		}
			// The Goal still owns the EXACT same complete vanilla MOVE command.
			// When a genuinely open, loaded and fully supported straight corridor
			// exists, steer the one MoveControl toward its LIVE runner instead of
			// visually weaving to every small grid path node. Never create a Path
			// or issue startMovingAlong from inside MoveControl.
			Vec3d direct = rearSegment == null ? directGroundBearing(traversal) : rearSegment;
			if (direct != null) { this.directGroundTicks++; }
			double originalX = this.targetX;
			double originalZ = this.targetZ;
			double aimedX = direct == null ? originalX : direct.x;
			double aimedZ = direct == null ? originalZ : direct.z;
			double dx = aimedX - this.mob.getX();
			double dz = aimedZ - this.mob.getZ();
		double distance = Math.hypot(dx, dz);
			float desiredYaw = CrossedMotionModel.targetYaw(aimedX, aimedZ,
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
				// Temporarily replace only the controller's aim for this tick. A
				// later Minecraft navigation update continues its original Path.
				this.targetX = aimedX;
				this.targetZ = aimedZ;
			super.tick();
			this.appliedGroundTicks++;
		} finally {
				this.targetX = originalX;
				this.targetZ = originalZ;
			this.customTick = false;
			this.speed = this.commandedSpeed;
		}
	}

	/** A step back or aside with the eyes on the opponent. Whoever turned round for every one of them spun on the spot. */
	private void sidestep(double dx, double dz) {
		double length = Math.max(1.0E-6D, Math.hypot(dx, dz));
		float speed = length < 0.1D ? 0.0F : (float) this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		float yaw = this.mob.getYaw() * MathHelper.RADIANS_PER_DEGREE;
		this.filteredSpeed = 0.0D;
		this.mob.setMovementSpeed(speed);
		this.mob.setForwardSpeed((float) (speed * (dz * MathHelper.cos(yaw) - dx * MathHelper.sin(yaw)) / length));
		this.mob.setSidewaysSpeed((float) (speed * (dx * MathHelper.cos(yaw) + dz * MathHelper.sin(yaw)) / length));
		this.sidestepped = true;
	}

		/**
		 * At most six horizontal blocks of direct steering, with a fresh physical
		 * check EVERY tick. No synthetic support or stale cache can authorize
		 * cutting a corner, penetrating a wall or stepping over an unloaded lip.
		 * Full-footprint stone/dirt-style support is intentionally conservative:
		 * leaves, slabs, climbs and parkour use the existing certified routes.
		 */
		private Vec3d directGroundBearing(CrossedTraversalGoal traversal) {
			if (traversal == null || !traversal.isPhase3ADirectPlayerBearingAllowed()
					|| !(this.mob.getWorld() instanceof ServerWorld world)
					|| !(this.mob.getTarget() instanceof PlayerEntity player)
					|| !this.mob.isValidLiveTarget(player) || !player.isOnGround()
					|| player.isInFluid() || player.hasVehicle()
					|| Math.abs(player.getY() - this.mob.getY()) > 0.14D) {
				return null;
			}
			double dx = player.getX() - this.mob.getX();
			double dz = player.getZ() - this.mob.getZ();
			double distance = Math.hypot(dx, dz);
			if (!Double.isFinite(distance) || distance < 3.0D) { return null; }
			double range = Math.min(6.0D, distance - 0.75D);
			double vx = dx * range / distance;
			double vz = dz * range / distance;
			Vec3d aim = new Vec3d(this.mob.getX() + vx,
					this.mob.getY(), this.mob.getZ() + vz);
			return hasCertifiedLevelGroundCorridorTo(aim) ? aim : null;
		}

		/**
		 * A read-only conservative certificate for an entire straight ground line,
		 * including the actual body footprint, headroom and all loaded chunks.
		 * The Goal may consult this only to choose between already-complete
		 * walking routes. It never grants a mutation or issues navigation itself.
		 */
		public boolean hasCertifiedLevelGroundCorridorTo(Vec3d end) {
			if (end == null || !(this.mob.getWorld() instanceof ServerWorld world)
					|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
					|| Math.abs(end.y - this.mob.getY()) > 0.14D) {
				return false;
			}
			double vx = end.x - this.mob.getX();
			double vz = end.z - this.mob.getZ();
			double range = Math.hypot(vx, vz);
			if (!Double.isFinite(range) || range < 0.15D || range > 20.0D) {
				return false;
			}
			int floorY = MathHelper.floor(this.mob.getY() - 0.06D);
			double half = this.mob.getWidth() * 0.5D - 0.012D;
			int checks = Math.min(40, Math.max(1, (int) Math.ceil(range / 0.55D)));
			for (int i = 0; i <= checks; i++) {
				double t = i / (double) checks;
				double x = this.mob.getX() + vx * t;
				double z = this.mob.getZ() + vz * t;
				// Every corner of the body's FULL footprint has ordinary solid
				// support; a centerline-only check would miss diagonal ledges.
				for (int sx = -1; sx <= 1; sx += 2) {
					for (int sz = -1; sz <= 1; sz += 2) {
						BlockPos floor = BlockPos.ofFloored(
								x + sx * half, floorY, z + sz * half);
						if (!world.isChunkLoaded(new ChunkPos(floor).toLong())
								|| !world.isChunkLoaded(new ChunkPos(floor.up()).toLong())
								|| !world.getBlockState(floor).isFullCube(world, floor)) {
								return false;
						}
					}
				}
			}
			// One conservative swept body AABB covers the whole candidate
			// corridor. This may reject a viable diagonal near a wall, but
			// never falsely authorizes cutting through that wall.
			Box swept = this.mob.getBoundingBox().contract(0.012D)
					.stretch(vx, 0.0D, vz);
			if (world.getBlockCollisions(this.mob, swept).iterator().hasNext()) {
				return false;
			}
			return true;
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
		double length = Math.max(1.0E-6D, Math.hypot(dx, dz));
		Vec3d velocity = this.mob.getVelocity();
		double closing = (velocity.x * dx + velocity.z * dz) / length;
		CrossedGroundPace.Step step = CrossedGroundPace.next(
				this.filteredSpeed, requested, steering.distance(), headingError, broad);
		// Taking over a body that ordinary travel already set running keeps its pace; it does not start from rest.
		// After a shorter gap steering lost its own certified line, and that pace has to be earned again. A direct
		// course that ends within the certified horizon is an adjustment, often on a small crown, and starts carefully
		// too; along a route the aim is only the next waypoint.
		boolean takingOver = this.mob.getWorld().getTime() - LOST_LINE_TICKS > this.steeredAt
				&& (!steering.direct() || steering.distance() > CrossedPursuitSteering.LOCAL_HORIZON);
		double carried = !takingOver ? 0.0D
				: Math.min(requested, CrossedJumpTiming.movementSpeedCarrying(closing) / attribute);
		this.filteredSpeed = Math.max(step.speed(), carried);
		this.mob.setYaw(super.wrapDegrees(this.mob.getYaw(), desiredYaw, step.maxTurnDegrees()));
		float movement = (float) (this.filteredSpeed * attribute);
		this.mob.setMovementSpeed(movement);
		this.steeredAt = this.mob.getWorld().getTime();
		this.appliedGroundTicks++;
		CrossedGroundCorridor.Result local = steering.local();
		boolean sprintRoom = Math.abs(headingError) < 15.0F && local.clear() - local.riseAt()
				>= CrossedJumpTiming.SPRINT_LANDING_ROOM - this.mob.getWidth()
				&& local.nextRiseAt() - local.riseAt() >= CrossedJumpTiming.SPRINT_LANDING_ROOM;
		CrossedJumpTiming.Decision decision = CrossedJumpTiming.decide(closing, movement, local.riseAt(), sprintRoom);
		if (decision == CrossedJumpTiming.Decision.RUN || takingOver) {
			// A jump cannot be taken back, so a new course is run for one grounded tick before it is launched from.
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
		if (player != null && CrossedSwimPursuit.isWaterTarget(this.mob, player)
				&& CrossedSwimPursuit.safeShoreEntry(this.mob, world, probe)) {
			return false;
		}
		// The top of a bench or a slab is the floor of the cell above it. No higher than an ordinary step it is ground
		// like any other, for whoever walks along it as well as for whoever stands before it.
		double raised = CrossedMotionModel.safeParkourStandY(world, probe.up(), this.mob.getWidth());
		if (Double.isFinite(raised) && raised - this.mob.getY() <= CrossedGroundCorridor.STEP_HEIGHT) { return false; }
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
		// Nor is an open doorway one. The leaf leaves no room for a whole body in the middle of the cell, which is all that
		// was wrong with it; there is a floor, and the frame can only stop somebody.
		if (world.isChunkLoaded(new ChunkPos(probe).toLong()) && world.getBlockState(probe).getBlock() instanceof DoorBlock && world.getBlockState(probe).get(DoorBlock.OPEN)
				&& world.getBlockState(probe.down()).isFullCube(world, probe.down())
				&& !CrossedTerrainGeometry.isHazardous(world.getBlockState(probe.down()))) {
			return false;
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
		/** Only genuine physically certified live-player steering ticks. */
		public int getDirectGroundSteeringTicks() { return this.directGroundTicks; }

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
