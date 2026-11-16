package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;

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
	private double filteredSpeed;
	private boolean customTick;
	private float customTurnLimit = 90.0F;
	private int appliedGroundTicks;
	private int directGroundTicks;
	private Vec3d swimAim;
	private PlayerEntity swimTarget;
	private Vec3d swimExitWitness;
	private long swimCommandAt = Long.MIN_VALUE;
	private double swimSpeed;
	private CrossedTerrainActionExecutor.WetExitSwimCommand wetExitSwim;

	/** Called only by the scheduled traversal Goal after live water certification. */
	void steerSwimming(PlayerEntity player, Vec3d aim, double speed) {
		this.wetExitSwim = null;
		this.swimTarget = player;
		this.swimAim = aim;
		this.swimExitWitness = null;
		this.swimSpeed = speed;
		this.swimCommandAt = this.mob.getWorld().getTime();
	}

	/** The Goal has certified a wet-only local slice toward its last wet witness. */
	void steerSwimmingToExit(PlayerEntity player, Vec3d aim, double speed, Vec3d witness) {
		steerSwimming(player, aim, speed);
		this.swimExitWitness = witness;
	}

	public boolean isSwimPursuitActive() {
		return this.swimTarget != null && hasRecentSwimCommandFor(this.swimTarget)
				&& this.mob.getTarget() == this.swimTarget
				&& (CrossedSwimPursuit.isWaterTarget(this.mob, this.swimTarget)
						|| this.swimExitWitness != null
						&& CrossedSwimPursuit.isDryTarget(this.mob, this.swimTarget)
						&& CrossedSwimPursuit.isLiveWetWitness(this.mob, this.swimExitWitness));
	}

	boolean hasRecentSwimCommandFor(PlayerEntity player) {
		long now = this.mob.getWorld().getTime();
		return this.swimAim != null && now >= this.swimCommandAt && now - this.swimCommandAt <= 1
				&& this.mob.isTouchingWater() && player == this.swimTarget;
	}

	void steerOwnedWetExit(CrossedTerrainActionExecutor.WetExitSwimCommand command) {
		this.wetExitSwim = command;
	}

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
		this.wetExitSwim = null;
		super.moveTo(x, y, z, speed);
		this.commandedSpeed = speed;
	}

	@Override
	public void tick() {
		CrossedTraversalGoal traversal = this.mob.getTraversalGoal();
		if (this.swimCommandAt == this.mob.getWorld().getTime() && isSwimPursuitActive()) {
			if (traversal != null) { traversal.revokeRearOwnedSprintSegment(); }
			tickSwimming(this.swimAim, this.swimSpeed);
			return;
		}
		CrossedTerrainActionExecutor.WetExitSwimCommand exit = this.wetExitSwim;
		this.wetExitSwim = null;
		if (exit != null && exit.owner().isWetExitSwimCommandValid(exit)) {
			if (traversal != null) { traversal.revokeRearOwnedSprintSegment(); }
			tickSwimming(exit.aim(), exit.speed());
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
		Vec3d rearSegment = traversal == null ? null
				: traversal.updateRearOwnedSprintSegment(this, this.state == State.MOVE_TO);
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
		if (movement == null) { return false; }
		return isUnsupportedPursuitStep(this.mob.getTraversalGoal(), movement.x, movement.z,
				Math.max(0.8D, Math.hypot(movement.x, movement.z) + this.mob.getWidth() * 0.5D));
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
		for (int drop = 0; drop <= Math.max(0, this.mob.getMaximumPlannedDrop()); drop++) {
			BlockPos stand = probe.down(drop);
			if (world.isChunkLoaded(new ChunkPos(stand).toLong())
					&& CrossedMotionModel.isSafeParkourStand(world, stand, this.mob.getWidth())) {
				return false;
			}
		}
		// A solid, cardinal-adjacent step with a proven upper stand is not a
		// canopy void. The earlier y/downward-only check silently froze Named
		// before ordinary one-block step-ups toward an elevated player, including
		// after placing a safe cobblestone step below an oak crown. Restrict this
		// exception to the immediate neighboring block: an unsupported gap or
		// a distant raised landing cannot be treated as a walkable step.
		BlockPos feet = this.mob.getBlockPos();
		if (probe.getY() == feet.getY()
				&& Math.abs(probe.getX() - feet.getX()) + Math.abs(probe.getZ() - feet.getZ()) == 1
				&& world.isChunkLoaded(new ChunkPos(probe).toLong())
				&& world.getBlockState(probe).isFullCube(world, probe)
				&& CrossedMotionModel.isSafeParkourStand(world, probe.up(), this.mob.getWidth())) {
			// Only forbid entering a genuinely live other-Named PILLAR_UP column
			// when the new stand is an isolated supported perch. The ordinary
			// one-block step-up allowance is essential on normal stairs and
			// built usable steps. This does not evict anyone already on a perch
			// or interfere with a builder's committed exact physical motion.
			if (player != null
					&& CrossedTerrainCoordinator.isAnotherLiveNamedIsolatedPillarEntry(
							this.mob, probe.up(), stand ->
								world.isChunkLoaded(new ChunkPos(stand).toLong())
										&& CrossedMotionModel.isSafeParkourStand(
													world, stand, this.mob.getWidth()),
							stand -> world.doesNotIntersectEntities(this.mob,
									net.minecraft.util.shape.VoxelShapes.cuboid(this.mob.getBoundingBox().offset(
											stand.getX() + 0.5D - this.mob.getX(),
											stand.getY() - this.mob.getY(),
											stand.getZ() + 0.5D - this.mob.getZ()).contract(0.015D))))) {
				if (this.mob.getCommandTags().contains("crossed_nomad.p43_vacancy_trace")) {
					com.branrod.crossednomad.CrossedNomad.LOGGER.info(
							"[P43PillarEntryBrake] tick={} follower={} stand={}",
							world.getTime(), this.mob.getUuid(), probe.up());
				}
				return true;
			}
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
