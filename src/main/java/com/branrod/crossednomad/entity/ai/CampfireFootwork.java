package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.camp.CampPieceBlock;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.CampfireBlock;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Short-range grounded steering, including the grazing edge of a raised vanilla hearth, and lava or fire wherever they are. */
final class CampfireFootwork {
	private static final int DIRECTIONS = 8;
	private static final double EPS = 1.0E-4D;
	/** The margin the game itself looks for burning blocks with. With a wider one, whoever is pressed against the hearth creeps in. */
	private static final double TOUCH = 1.0E-7D;
	private int watch;
	private int retryAfter;
	private Vec3d step;
	private int stepTicks;
	private boolean detour;
	private boolean lava;
	/** The part of the water they swim to, away from lava. */
	private Vec3d clear;
	private double room;
	private static final double SWIMS_OFF = 1.6D;
	/** How often somebody looks out for lava, which flows and is poured, and how close they let it come. */
	private static final int LOOK_OUT = 4;
	private static final double WARY = 2.0D, TOO_CLOSE = 0.30D;

	void notice() { this.watch = 60; }

	boolean swimsOff() { return this.clear != null; }

	/** There is lava or fire within a step or two. */
	boolean seesLava() { return this.lava; }

	/** That way lava is still on its way. They wait until it lies still instead of going at it and stepping back again. */
	boolean waitsForLava(Crossed mob, double dx, double dz) {
		double length = Math.hypot(dx, dz);
		if (!this.lava || length < 1.0E-3D || mob.isOnFire() || !mob.isOnGround() || mob.isInFluid() || !(mob.getWorld() instanceof ServerWorld world)) { return false; }
		for (double ahead = 0.25D; ahead <= 0.5D; ahead += 0.25D) {
			if (lavaComing(world, mob, mob.getPos().add(dx / length * ahead, 0, dz / length * ahead))) { return true; }
		}
		return false;
	}

	Vec3d avoidEntry(Crossed mob, Vec3d movement) {
		if (movement.horizontalLengthSquared() < TOUCH * TOUCH
				|| movement.horizontalLengthSquared() > 2.25D
				|| !mob.getCampRole().resident() && this.watch <= 0
				|| !(mob.getWorld() instanceof ServerWorld world)
				|| mob.isTouchingWater() && !this.lava || mob.hasVehicle()
				|| Math.abs(movement.y) > 0.60D) { return movement; }
		var traversal = mob.getTraversalGoal();
		if (traversal != null && (traversal.isCommittedPhysicalEdgeTransition() || traversal.isTerrainServiceSteering())) {
			return movement;
		}
		// A survivor can knock an actor onto the fire. Do not turn hostile hits into immunity.
		var source = mob.getRecentDamageSource();
		if (mob.hurtTime > 0 && source != null && !source.isOf(DamageTypes.CAMPFIRE) && !source.isIn(DamageTypeTags.IS_FIRE)) { return movement; }
		Vec3d at = mob.getPos();
		if (!loaded(world, mob.getBoundingBox().expand(Math.max(Math.abs(movement.x), Math.abs(movement.z)), 0,
				Math.max(Math.abs(movement.x), Math.abs(movement.z)))) || hot(world, mob, at, 0)) { return movement; }
		if (clearOfFire(world, mob, at, movement.x, movement.y, movement.z)) { return movement; }
		notice();
		this.detour = true;
		// A falling actor directly above the fire may still move off it before
		// landing. Never brake that possible escape by trapping it above the hearth.
		if (hot(world, mob, at.add(0, Math.min(0, movement.y), 0), 0)) { return movement; }
		// Slow at the flame's edge and keep any safe tangential motion. Never move farther or
		// higher than vanilla travel requested; collision, gravity and all damage remain live.
		boolean x = clearOfFire(world, mob, at, movement.x, movement.y, 0);
		boolean z = clearOfFire(world, mob, at, 0, movement.y, movement.z);
		if (x && z) { if (Math.abs(movement.x) > Math.abs(movement.z)) { z = false; } else { x = false; } }
		return new Vec3d(x ? movement.x : 0, movement.y, z ? movement.z : 0);
	}

	private static boolean clearOfFire(ServerWorld world, Crossed mob, Vec3d at, double dx, double dy, double dz) {
		// Vanilla resolves the axes independently against rails, pots and other
		// blocks. A straight diagonal ray alone does not certify the axis-clipped
		// end position. Sweep the actual union, including an ordinary hop/landing's Y.
		Box start = mob.getBoundingBox().contract(TOUCH);
		Box swept = start.union(start.offset(dx, dy, dz));
		if (!loaded(world, swept)) { return false; }
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(swept.minX), MathHelper.floor(swept.minY), MathHelper.floor(swept.minZ),
				MathHelper.floor(swept.maxX), MathHelper.floor(swept.maxY), MathHelper.floor(swept.maxZ))) {
			var state = world.getBlockState(pos);
			if (!(state.getBlock() instanceof CampPieceBlock.Fire) && burning(state)) { return false; }
		}
		// Legacy hearths only burn at their central flames; retain their authored
		// centre-radius checks rather than treating the entire old prop as fire.
		int n = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / 0.20D));
		if (n > 16) { return false; }
		for (int i = 1; i <= n; i++) {
			if (CampPieceBlock.Fire.burnsAt(world, at.add(dx * i / n, dy * i / n, dz * i / n))) { return false; }
		}
		// Legacy center may lie beside the rectangular sample but still be
		// reachable by an axis-clipped horizontal component.
		if (CampPieceBlock.Fire.burnsAt(world, at.add(dx, dy, 0))
				|| CampPieceBlock.Fire.burnsAt(world, at.add(0, dy, dz))) { return false; }
		return true;
	}

	private static boolean burning(BlockState state) { return CampfireBlock.isLitCampfire(state) || molten(state); }

	private static boolean molten(BlockState state) { return state.getFluidState().isIn(FluidTags.LAVA) || state.getBlock() instanceof AbstractFireBlock; }

	/** Near enough to look where they put their feet. */
	private static boolean moltenNear(ServerWorld world, Crossed mob) {
		Box box = mob.getBoundingBox().expand(WARY, 0, WARY);
		if (!loaded(world, box)) { return false; }
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(box.minX), MathHelper.floor(box.minY) - 1, MathHelper.floor(box.minZ),
				MathHelper.floor(box.maxX), MathHelper.floor(box.minY) + (mob.isTouchingWater() ? 2 : 1), MathHelper.floor(box.maxZ))) {
			if (molten(world.getBlockState(pos))) { return true; }
		}
		return false;
	}

	/**
	 * Lava is about to run over the ground they stand on. It is when it still has a step to make; lava that has settled may be
	 * passed closely, or they never get round it.
	 */
	private static boolean lavaComing(ServerWorld world, Crossed mob, Vec3d at) { return lavaComing(world, mob, at, TOO_CLOSE); }

	private static boolean lavaComing(ServerWorld world, Crossed mob, Vec3d at, double margin) {
		Box box = mob.getBoundingBox().offset(at.subtract(mob.getPos())).expand(margin, 0, margin);
		if (!loaded(world, box.expand(1, 0, 1))) { return false; }
		int runsOut = world.getDimension().ultrawarm() ? 1 : 2;
		int y = MathHelper.floor(box.minY + 0.2D);
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(box.minX), y, MathHelper.floor(box.minZ), MathHelper.floor(box.maxX), y, MathHelper.floor(box.maxZ))) {
			if (molten(world.getBlockState(pos))) { continue; }
			for (Direction side : Direction.values()) {
				if (side == Direction.DOWN) { continue; }
				BlockPos from = pos.offset(side);
				var fluid = world.getFluidState(from);
				if (fluid.isIn(FluidTags.LAVA) && (side == Direction.UP || fluid.getLevel() > runsOut)
						&& world.getFluidTickScheduler().isQueued(from, fluid.getFluid())) { return true; }
			}
		}
		return false;
	}

	Vec3d steer(Crossed mob) {
		if ((mob.age + mob.getId()) % LOOK_OUT == 0 && mob.getWorld() instanceof ServerWorld near) {
			this.lava = moltenNear(near, mob);
			if (this.lava) { this.watch = Math.max(this.watch, 2 * LOOK_OUT); }
		}
		boolean watching = this.watch > 0;
		if (watching) { this.watch--; }
		if (!watching && this.step == null) { this.detour = false; }
		// No camp search or world reads for ordinary travel. An engaged resident can react before
		// the first hit; any other actor can react to a *confirmed* campfire hit.
		if (!watching && this.step == null && (mob.getTarget() == null || !mob.getCampRole().resident()
				|| ((mob.age + mob.getId()) & 3) != 0)) { return null; }
		Vec3d swim = this.lava && mob.isTouchingWater() && mob.getWorld() instanceof ServerWorld pool ? swimClear(pool, mob) : null;
		if (swim != null) {
			this.step = null;
			return swim;
		}
		this.clear = null;
		if (!(mob.getWorld() instanceof ServerWorld world) || !mob.isOnGround() && !mob.isInLava() || mob.isTouchingWater()
				|| mob.hasVehicle()) { this.step = null; return null; }
		Vec3d at = mob.getPos();
		// Do not interpret an unknown starting footprint as contact or choose a direction from it.
		if (!loaded(world, mob.getBoundingBox().expand(0.20D, 0, 0.20D))) {
			this.step = null;
			return null;
		}
		// Whoever is alight already has to get to water and does not back away from what has not reached them.
		boolean touching = hot(world, mob, at, 0.0D) || !mob.isOnFire() && lavaComing(world, mob, at);
		if (!touching && !this.detour && this.step == null) { return null; }
		if (this.step != null && --this.stepTicks > 0) {
			Vec3d toward = new Vec3d(this.step.x - at.x, 0, this.step.z - at.z);
			if (toward.horizontalLengthSquared() > 0.09D) {
				Vec3d probe = at.add(toward.normalize().multiply(Math.min(0.20D, toward.length())));
				if ((clearStep(world, mob, probe) || mob.isOnFire() && waterAt(world, mob, probe) != null) && (touching || !hot(world, mob, probe, 0))) { return this.step; }
			}
		}
		boolean arrived = this.step != null && !touching && !hot(world, mob, at, 0.22D)
				&& this.step.subtract(at).horizontalLengthSquared() <= 0.09D;
		this.step = null;
		if (arrived) { this.detour = false; return null; }
		if (mob.age < this.retryAfter) { return null; }
		this.retryAfter = mob.age + 4;
		this.step = findStep(world, mob, at, touching, this.detour);
		this.stepTicks = 24;
		return this.step;
	}

	/**
	 * Lava runs out over water as well, and over whoever swims there. They keep to a part of the pool it does not come near,
	 * until it lies still.
	 */
	private Vec3d swimClear(ServerWorld world, Crossed mob) {
		BlockPos feet = mob.getBlockPos();
		while (world.isChunkLoaded(feet) && world.getFluidState(feet).isIn(FluidTags.WATER)) { feet = feet.up(); }
		Vec3d top = new Vec3d(mob.getX(), feet.getY(), mob.getZ());
		if (!lavaComing(world, mob, top, SWIMS_OFF)) { return this.clear != null && lavaComing(world, mob, top, SWIMS_OFF + 1.0D) ? mob.getPos() : null; }
		if (this.clear != null && !lavaComing(world, mob, new Vec3d(this.clear.x, top.y, this.clear.z), this.room)) { return new Vec3d(this.clear.x, mob.getY(), this.clear.z); }
		this.clear = null;
		if (mob.age < this.retryAfter) { return null; }
		this.retryAfter = mob.age + 4;
		// In a small pool the lava is never far. Then as far from it as they can get.
		for (double room = SWIMS_OFF + 0.2D; room > 0.0D; room -= 0.6D) {
			for (int stride = 2; stride <= 16; stride++) {
				for (int i = 0; i < DIRECTIONS * 2; i++) {
					double angle = Math.PI * i / DIRECTIONS;
					Vec3d sample = top.add(Math.cos(angle) * 0.25D * stride, 0, Math.sin(angle) * 0.25D * stride);
					if (!WaterRun.isWater(world, BlockPos.ofFloored(sample).down()) || lavaComing(world, mob, sample, room)
							|| !clearOfFire(world, mob, mob.getPos(), sample.x - top.x, 0, sample.z - top.z)) { continue; }
					this.clear = sample;
					this.room = room;
					return new Vec3d(sample.x, mob.getY(), sample.z);
				}
			}
		}
		return null;
	}

	private static Vec3d findStep(ServerWorld world, Crossed mob, Vec3d at, boolean touching, boolean detour) {
		Vec3d best = null;
		double bestCost = Double.POSITIVE_INFINITY;
		int directions = DIRECTIONS * 2;
		var neighbors = world.getOtherEntities(mob, mob.getBoundingBox().expand(3.0D, 1.0D, 3.0D),
				one -> one instanceof Crossed && one.isAlive());
		for (int i = 0; i < directions; i++) {
			double angle = Math.PI * 2 * i / directions;
			double dx = Math.cos(angle) * 0.20D, dz = Math.sin(angle) * 0.20D;
			boolean leftFire = !touching;
			for (int stride = 1; stride <= (mob.isInLava() ? 20 : 12); stride++) {
				Vec3d sample = at.add(dx * stride, 0, dz * stride);
				Vec3d water = mob.isOnFire() && !mob.isInLava() ? waterAt(world, mob, sample) : null;
				if (water != null) {
					// Nothing beats that, whatever way they had in mind.
					double cost = stride * 0.20D - 100.0D;
					if (cost < bestCost) { best = water; bestCost = cost; }
					break;
				}
				if (!clearStep(world, mob, sample)) { break; }
				boolean touches = hot(world, mob, sample, 0);
				if (touches && mob.isInLava()) {
					// All around them. Then at least towards where it runs thin, away from where it comes from.
					double deep = 100.0D + 4.0D * world.getFluidState(BlockPos.ofFloored(sample.x, sample.y + 0.2D, sample.z)).getLevel() - stride * 0.20D;
					if (deep < bestCost) { best = sample; bestCost = deep; }
				}
				if (leftFire && touches) { break; } // do not exit across a second fire
				leftFire |= !touches;
				if (!leftFire || hot(world, mob, sample, 0.35D) || detour && stride < 6
						|| world.getBlockCollisions(mob, mob.getBoundingBox().offset(sample.subtract(at)).contract(EPS)).iterator().hasNext()) { continue; }
				if (!(mob.isOnFire() && !mob.isInLava()) && lavaComing(world, mob, sample)) { continue; }
				BlockPos feet = BlockPos.ofFloored(sample);
				if (!CrossedNavigationHelper.isValidGroundPos(world, feet)) { continue; }
				double cost = stride * 0.20D;
				// A free side of the stove matters more than driving back into the same
				// cluster of bodies. This is a preference, not disabling entity collisions.
				for (var other : neighbors) {
					double range = sample.subtract(other.getPos()).horizontalLength();
					cost += Math.max(0.0D, 1.2D - range) * 1.25D;
				}
				if (mob.getTarget() != null) {
					cost += (detour ? 0.65D : 0.15D) * (sample.distanceTo(mob.getTarget().getPos()) - at.distanceTo(mob.getTarget().getPos()));
				}
				if (cost < bestCost) { best = sample; bestCost = cost; }
			}
		}
		return best;
	}

	/** The middle of the water under that place, if they fit in there and nothing burns over it. */
	private static Vec3d waterAt(ServerWorld world, Crossed mob, Vec3d sample) {
		BlockPos pos = BlockPos.ofFloored(sample.x, sample.y - 0.5D, sample.z);
		if (!world.isChunkLoaded(pos) || !WaterRun.isWater(world, pos) || hot(world, mob, sample, 0)
				|| world.getBlockCollisions(mob, mob.getBoundingBox().offset(sample.subtract(mob.getPos())).contract(EPS)).iterator().hasNext()) { return null; }
		return new Vec3d(pos.getX() + 0.5D, sample.y, pos.getZ() + 0.5D);
	}

	private static boolean clearStep(ServerWorld world, Crossed mob, Vec3d sample) {
		Vec3d delta = sample.subtract(mob.getPos());
		Box body = mob.getBoundingBox().offset(delta).contract(EPS);
		// Do not synchronously load a chunk to dodge a fire, or steer over a drop, through a
		// wall or into a low ceiling. A 7/16-high hearth can be safely stepped down from.
		// Block-collision queries also consult neighboring cells for overhanging shapes.
		if (!loaded(world, body.expand(1.0D, 0, 1.0D))) { return false; }
		// In lava they float. What counts there is whether there is a bottom.
		Box support = new Box(sample.x - 0.12D, sample.y - (mob.isInLava() ? 1.60D : 0.60D), sample.z - 0.12D,
				sample.x + 0.12D, sample.y + EPS, sample.z + 0.12D);
		if (!world.getBlockCollisions(mob, support).iterator().hasNext()) { return false; }
		// If another body has shoved us partly into the pot/rail, only a step that
		// does not increase that *same* overlap can be considered. The final point
		// must have no collision at all and vanilla's actual movement still clips.
		Box original = mob.getBoundingBox().contract(EPS);
		for (var shape : world.getBlockCollisions(mob, body)) {
			for (Box piece : shape.getBoundingBoxes()) {
				double overlap = overlap(body, piece);
				if (overlap > EPS && overlap > overlap(original, piece) + EPS) { return false; }
			}
		}
		return true;
	}

	private static double overlap(Box first, Box second) {
		return Math.max(0, Math.min(first.maxX, second.maxX) - Math.max(first.minX, second.minX))
				* Math.max(0, Math.min(first.maxY, second.maxY) - Math.max(first.minY, second.minY))
				* Math.max(0, Math.min(first.maxZ, second.maxZ) - Math.max(first.minZ, second.minZ));
	}

	private static boolean hot(ServerWorld world, Crossed mob, Vec3d at, double margin) {
		Box box = mob.getBoundingBox().offset(at.subtract(mob.getPos())).expand(margin, 0, margin).contract(TOUCH);
		if (!loaded(world, box)) { return true; } // Unknown is never a certified cool destination.
		for (BlockPos pos : BlockPos.iterate(MathHelper.floor(box.minX), MathHelper.floor(box.minY), MathHelper.floor(box.minZ),
				MathHelper.floor(box.maxX), MathHelper.floor(box.maxY), MathHelper.floor(box.maxZ))) {
			var state = world.getBlockState(pos);
			if (state.getBlock() instanceof CampPieceBlock.Fire) {
				// The old multi-cell hearth only burns its authored central flames.
				if (at.y < pos.getY() + 0.9D && CampPieceBlock.Fire.burnsAt(world, at)) { return true; }
			} else if (burning(state)) { return true; }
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
