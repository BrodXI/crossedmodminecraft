package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.entity.ai.control.MoveControl;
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
