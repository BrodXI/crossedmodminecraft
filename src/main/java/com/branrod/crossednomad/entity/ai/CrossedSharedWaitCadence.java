package com.branrod.crossednomad.entity.ai;

import java.util.Objects;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import com.branrod.crossednomad.util.ParkourTerrainRevision;

import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

/**
 * A short, reversible cadence witness following an ACTUAL shared-route yield.
 * Never stores a path or probe result; never authorizes movement or world work.
 */
final class CrossedSharedWaitCadence {
	enum Decision { NONE, HOLD, REVOKE }

	private static final double MAX_STAND_DRIFT_SQUARED = 0.08D * 0.08D;
	private static final double MAX_TARGET_STEP_SQUARED = 0.65D * 0.65D;
	private static final double MAX_TARGET_DRIFT_SQUARED = 16.0D;
	private static final double MIN_COURSE_SQUARED = 0.01D * 0.01D;
	private PlayerEntity sampledTarget;
	private Vec3d sampledPosition;
	private long sampledAt = Long.MIN_VALUE;
	private double dx, dz;
	private boolean continuousCourse;
	private Witness witness;

	private record Witness(TraversalObjective objective, Vec3d targetPosition, double dx, double dz,
			BlockPos stand, Vec3d actorPosition, long deadline, long targetRevision, long navigationRevision,
			int materials, boolean mayModify, boolean terrainEnabled, boolean breakRecovery,
			double followRange, BlockPos min, BlockPos max, long terrainRevision, long chunkRevision,
			CrossedTerrainCoordinator.SharedWaitWitness lease) {}

	void clear() {
		this.witness = null;
		this.sampledTarget = null;
		this.sampledPosition = null;
		this.sampledAt = Long.MIN_VALUE;
		this.continuousCourse = false;
	}

	Decision observe(Crossed mob, TraversalObjective raw, TraversalObjective next, long now,
			long nextProbeAt, boolean idle) {
		PlayerEntity player = livePlayer(mob, raw, next);
		Vec3d pos = player == null ? null : player.getPos();
		this.continuousCourse = player != null && player == this.sampledTarget
				&& now == this.sampledAt + 1L && this.sampledPosition != null
				&& Math.abs(pos.y - this.sampledPosition.y) <= 0.05D;
		this.dx = this.continuousCourse ? pos.x - this.sampledPosition.x : 0.0D;
		this.dz = this.continuousCourse ? pos.z - this.sampledPosition.z : 0.0D;
		this.continuousCourse &= this.dx * this.dx + this.dz * this.dz <= MAX_TARGET_STEP_SQUARED;
		this.sampledTarget = player;
		this.sampledPosition = pos;
		this.sampledAt = now;

		Witness w = this.witness;
		if (w == null) { return Decision.NONE; }
		if (now >= w.deadline() || nextProbeAt != w.deadline()) {
			this.witness = null;
			return Decision.NONE;
		}
		if (!idle || !this.continuousCourse || !sameCourse(w.dx(), w.dz(), this.dx, this.dz)
				|| !sameObjective(w.objective(), next) || next.position().getY() != w.objective().position().getY()
				|| pos.squaredDistanceTo(w.targetPosition()) > MAX_TARGET_DRIFT_SQUARED
				|| Math.abs(pos.y - w.targetPosition().y) > 0.05D
				|| !(mob.getWorld() instanceof ServerWorld world)
				|| !w.stand().equals(mob.getBlockPos())
				|| mob.getPos().squaredDistanceTo(w.actorPosition()) > MAX_STAND_DRIFT_SQUARED
				|| !stationaryStand(mob, world)
				|| mob.getTraversalTargetRevision() != w.targetRevision()
				|| navigationRevision(mob) != w.navigationRevision()
				|| mob.getBuildBlocksAvailable() != w.materials()
				|| CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world) != w.mayModify()
				|| PressureSettings.isTerrainTraversalEnabled() != w.terrainEnabled()
				|| mob.isTerrainBreakRecoveryActive() != w.breakRecovery()
				|| mob.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE) != w.followRange()
				|| !loaded(world, next.position())
				|| ParkourTerrainRevision.chunkLifecycleRevision(world) != w.chunkRevision()
				|| ParkourTerrainRevision.revision(world, w.min(), w.max()) != w.terrainRevision()
				|| !CrossedTerrainCoordinator.isSharedWaitLive(mob, next.position(), next.token(), w.lease())) {
			this.witness = null;
			return Decision.REVOKE;
		}
		return Decision.HOLD;
	}

	void arm(Crossed mob, TraversalObjective raw, TraversalObjective next, long now,
			long deadline, boolean idle) {
		this.witness = null;
		PlayerEntity player = livePlayer(mob, raw, next);
		if (!idle || player == null || player != this.sampledTarget || now != this.sampledAt
				|| !this.continuousCourse || this.dx * this.dx + this.dz * this.dz < MIN_COURSE_SQUARED
				|| deadline != now + 10L || !(mob.getWorld() instanceof ServerWorld world)
				|| !stationaryStand(mob, world) || !loaded(world, next.position())
				|| navigationRevision(mob) == Long.MIN_VALUE) { return; }
		double range = mob.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);
		if (!Double.isFinite(range) || range <= 0.0D || range > 128.0D) { return; }
		CrossedTerrainCoordinator.SharedWaitWitness lease =
				CrossedTerrainCoordinator.captureSharedWait(mob, next.position(), next.token());
		if (lease == null) { return; }
		BlockPos stand = mob.getBlockPos().toImmutable();
		// Pinned 1.21.1 EntityNavigation entity probe: ChunkCache centered at actor.up(),
		// radius (int)(float followRange + 16). Include whole touched chunks, a neighbor
		// block margin and full world height; dynamic chunk availability has its own epoch.
		int radius = (int) ((float) range + 16.0F) + 1;
		BlockPos min = new BlockPos(stand.getX() - radius, world.getBottomY(), stand.getZ() - radius);
		BlockPos max = new BlockPos(stand.getX() + radius, world.getTopY() - 1, stand.getZ() + radius);
		this.witness = new Witness(next, player.getPos(), this.dx, this.dz, stand, mob.getPos(), deadline,
				mob.getTraversalTargetRevision(), navigationRevision(mob), mob.getBuildBlocksAvailable(),
				CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world),
				PressureSettings.isTerrainTraversalEnabled(), mob.isTerrainBreakRecoveryActive(), range,
				min, max, ParkourTerrainRevision.revision(world, min, max),
				ParkourTerrainRevision.chunkLifecycleRevision(world), lease);
	}

	private static PlayerEntity livePlayer(Crossed mob, TraversalObjective raw, TraversalObjective next) {
		return mob.getArchetype() == CrossedArchetype.NAMED_CREW && raw != null && next != null
				&& next.kind() == TraversalObjective.Kind.PURSUIT && raw.kind() == next.kind()
				&& next.target() instanceof PlayerEntity player && raw.target() == player
				&& player == mob.getTarget() && mob.isValidLiveTarget(player) && player.getWorld() == mob.getWorld()
				&& !player.isCreative() && !player.isSpectator() && player.isOnGround()
				&& !player.isInFluid() && !player.hasVehicle()
				&& player.getUuid().equals(next.token()) && sameObjective(raw, next)
				&& next.position().equals(player.getBlockPos()) && raw.position().equals(next.position())
				? player : null;
	}

	private static boolean sameObjective(TraversalObjective a, TraversalObjective b) {
		return a.kind() == b.kind() && a.target() == b.target() && Objects.equals(a.token(), b.token())
				&& a.dimension().equals(b.dimension()) && a.destructiveEntryAllowed() == b.destructiveEntryAllowed()
				&& a.speed() == b.speed() && a.arrivalDistanceSquared() == b.arrivalDistanceSquared()
				&& Objects.equals(a.advisoryActionPos(), b.advisoryActionPos());
	}

	private static boolean sameCourse(double ax, double az, double bx, double bz) {
		double b2 = bx * bx + bz * bz;
		if (b2 < MIN_COURSE_SQUARED) { return true; }
		double dot = ax * bx + az * bz;
		return dot > 0.0D && dot * dot >= 0.5D * (ax * ax + az * az) * b2;
	}

	private static long navigationRevision(Crossed mob) {
		return mob.getNavigation() instanceof CrossedNavigationRequest request
				? request.crossedNomad$getRequestRevision() : Long.MIN_VALUE;
	}

	private static boolean loaded(ServerWorld world, BlockPos pos) {
		return world.isChunkLoaded(ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4))
				&& world.isInBuildLimit(pos) && world.getWorldBorder().contains(pos);
	}

	private static boolean stationaryStand(Crossed mob, ServerWorld world) {
		BlockPos stand = mob.getBlockPos();
		return mob.isOnGround() && !mob.isInFluid() && !mob.hasVehicle()
				&& mob.getVelocity().horizontalLengthSquared() <= MAX_STAND_DRIFT_SQUARED
				&& loaded(world, stand) && CrossedMotionModel.isSafeParkourStand(world, stand, mob.getWidth());
	}
}
