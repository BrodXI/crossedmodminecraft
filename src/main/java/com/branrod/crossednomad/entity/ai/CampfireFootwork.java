package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.minecraft.block.CampfireBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Short-range grounded steering, including the grazing edge of a raised vanilla hearth. */
final class CampfireFootwork {
	private static final int DIRECTIONS = 8;
	private static final double EPS = 1.0E-4D;
	private int watch;
	private int retryAfter;
	private Vec3d step;
	private int stepTicks;

	void notice() { this.watch = 60; }

	Vec3d steer(Crossed mob) {
		boolean watching = this.watch > 0;
		if (watching) { this.watch--; }
		// No camp search or world reads for ordinary travel. An engaged resident can react before
		// the first hit; any other actor can react to a *confirmed* campfire hit.
		if (!watching && this.step == null && (mob.getTarget() == null || !mob.getCampRole().resident()
				|| ((mob.age + mob.getId()) & 3) != 0)) { return null; }
		if (!(mob.getWorld() instanceof ServerWorld world) || !mob.isOnGround() || mob.isInFluid()
				|| mob.hasVehicle()) { this.step = null; return null; }
		Vec3d at = mob.getPos();
		// Do not interpret an unknown starting footprint as contact or choose a direction from it.
		if (!loaded(world, mob.getBoundingBox().expand(0.20D, 0, 0.20D))) {
			this.step = null;
			return null;
		}
		if (!hot(world, mob, at, this.step == null ? 0.0D : 0.20D)) {
			this.step = null;
			return null;
		}
		if (this.step != null && --this.stepTicks > 0) {
			Vec3d toward = new Vec3d(this.step.x - at.x, 0, this.step.z - at.z);
			if (toward.horizontalLengthSquared() > 0.04D && clearStep(world, mob, at.add(
					toward.normalize().multiply(Math.min(0.28D, toward.length()))))) { return this.step; }
		}
		this.step = null;
		if (mob.age < this.retryAfter) { return null; }
		this.retryAfter = mob.age + 4;
		this.step = findStep(world, mob, at);
		this.stepTicks = 12;
		return this.step;
	}

	private static Vec3d findStep(ServerWorld world, Crossed mob, Vec3d at) {
		Vec3d best = null;
		double bestCost = Double.POSITIVE_INFINITY;
		for (int i = 0; i < DIRECTIONS; i++) {
			double angle = Math.PI * 2 * i / DIRECTIONS;
			double dx = Math.cos(angle) * 0.24D, dz = Math.sin(angle) * 0.24D;
			boolean leftFire = false;
			for (int stride = 1; stride <= 10; stride++) {
				Vec3d sample = at.add(dx * stride, 0, dz * stride);
				if (!clearStep(world, mob, sample)) { break; }
				boolean touches = hot(world, mob, sample, 0);
				if (leftFire && touches) { break; } // do not exit across a second fire
				leftFire |= !touches;
				if (!leftFire || hot(world, mob, sample, 0.22D)) { continue; }
				BlockPos feet = BlockPos.ofFloored(sample);
				if (!CrossedNavigationHelper.isValidGroundPos(world, feet)) { continue; }
				// Under the same cover/clearance, prefer leaving on the target's side.
				double cost = stride * 0.24D;
				if (mob.getTarget() != null) {
					cost += 0.30D * (sample.distanceTo(mob.getTarget().getPos()) - at.distanceTo(mob.getTarget().getPos()));
				}
				if (cost < bestCost) { best = sample; bestCost = cost; }
				break;
			}
		}
		return best;
	}

	private static boolean clearStep(ServerWorld world, Crossed mob, Vec3d sample) {
		Vec3d delta = sample.subtract(mob.getPos());
		Box body = mob.getBoundingBox().offset(delta).contract(EPS);
		// Do not synchronously load a chunk to dodge a fire, or steer over a drop, through a
		// wall or into a low ceiling. A 7/16-high hearth can be safely stepped down from.
		// Block-collision queries also consult neighboring cells for overhanging shapes.
		if (!loaded(world, body.expand(1.0D, 0, 1.0D))) { return false; }
		Box support = new Box(sample.x - 0.12D, sample.y - 0.60D, sample.z - 0.12D,
				sample.x + 0.12D, sample.y + EPS, sample.z + 0.12D);
		return !world.getBlockCollisions(mob, body).iterator().hasNext()
				&& world.getBlockCollisions(mob, support).iterator().hasNext();
	}

	private static boolean hot(ServerWorld world, Crossed mob, Vec3d at, double margin) {
		Box box = mob.getBoundingBox().offset(at.subtract(mob.getPos())).expand(margin, 0, margin).contract(EPS);
		if (!loaded(world, box)) { return true; } // Unknown is never a certified cool destination.
		int y = MathHelper.floor(box.minY);
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(box.minX), y, MathHelper.floor(box.minZ),
				MathHelper.floor(box.maxX), y, MathHelper.floor(box.maxZ))) {
			var state = world.getBlockState(pos);
			if (state.getBlock() instanceof CampPieceBlock.Fire) {
				// The old multi-cell hearth only burns its authored central flames.
				if (at.y < pos.getY() + 0.9D && CampPieceBlock.Fire.burnsAt(world, at)) { return true; }
			} else if (CampfireBlock.isLitCampfire(state)) { return true; }
		}
		return false;
	}

	private static boolean loaded(ServerWorld world, Box box) {
		// These are local footprints, less than a chunk wide in either dimension.
		return world.isChunkLoaded(BlockPos.ofFloored(box.minX, box.minY, box.minZ))
				&& world.isChunkLoaded(BlockPos.ofFloored(box.maxX, box.minY, box.minZ))
				&& world.isChunkLoaded(BlockPos.ofFloored(box.minX, box.minY, box.maxZ))
				&& world.isChunkLoaded(BlockPos.ofFloored(box.maxX, box.minY, box.maxZ));
	}
}
