package com.branrod.crossednomad.population;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

/**
 * How somebody gets close to a house without being noticed. It only picks places to walk to, from one piece of cover to
 * the next; the ordinary traversal goal does the walking.
 */
final class Sneaking {
	/** From here on they crouch. */
	static final double CROUCH_RANGE = 72.0D;
	static final double PACE = 0.8D;
	private static final double NOTICED_RANGE = 64.0D;
	private static final double SIGHT_RANGE = 96.0D;
	/** Cosine of how far off the middle of the view somebody still catches the eye. */
	private static final double IN_VIEW = 0.6D;
	/** Nobody looking for this long before they move again. */
	private static final long CALM_TICKS = 60L;
	/** Being watched for this long in all is a night to forget. */
	static final int PATIENCE_TICKS = 1200;
	private static final double FOUND_RANGE = 10.0D;
	private static final double TOUCH_RANGE = 4.0D;
	private static final double STOPS_SHORT = 2.5D;
	private static final double[] TURNS = {0.0D, 0.45D, -0.45D, 0.9D, -0.9D, 1.3D, -1.3D};
	private static final double[] STRIDES = {20.0D, 14.0D, 8.0D};

	private static final class Nerve {
		long lastSeen = Long.MIN_VALUE / 2L;
		int watched;
		BlockPos cover;
		BlockPos step;
		BlockPos goal;
		long stepSince;
		int slow;
	}

	private final ServerWorld world;
	private final Map<UUID, Nerve> nerves = new HashMap<>();

	Sneaking(ServerWorld world) { this.world = world; }

	void forget(java.util.function.Predicate<UUID> gone) { this.nerves.keySet().removeIf(gone); }

	boolean outOfPatience(UUID group) {
		Nerve nerve = this.nerves.get(group);
		return nerve != null && nerve.watched >= PATIENCE_TICKS;
	}

	void calmDown(UUID group) { this.nerves.remove(group); }

	/** Keeps them down while a player is looking their way: behind something if there is anything, else motionless. */
	boolean lieLow(UUID group, List<Crossed> here, long now, int elapsed) {
		Nerve nerve = this.nerves.computeIfAbsent(group, ignored -> new Nerve());
		boolean seen = false;
		for (Crossed body : here) {
			if (body.getTarget() != null) { return false; }
			seen = seen || watched(body);
		}
		if (seen) {
			if (now - nerve.lastSeen > CALM_TICKS || nerve.cover != null && here.get(0).getBlockPos().getSquaredDistance(nerve.cover) < 4.0D) {
				nerve.cover = cover(here.get(0));
			}
			nerve.lastSeen = now;
			nerve.watched += elapsed;
			nerve.step = null;
		}
		if (now - nerve.lastSeen > CALM_TICKS) { return false; }
		for (Crossed body : here) { body.setRoamDestination(nerve.cover, 1.0D); }
		return true;
	}

	/** The next place to walk to on the way to a goal close by. */
	BlockPos toward(UUID group, Crossed lead, BlockPos goal, long now) {
		if (lead.getBlockPos().getSquaredDistance(goal) < 8.0D * 8.0D) { return goal; }
		Nerve nerve = this.nerves.computeIfAbsent(group, ignored -> new Nerve());
		if (!goal.equals(nerve.goal)) {
			nerve.goal = goal;
			nerve.step = null;
			nerve.slow = 0;
		}
		boolean late = nerve.step != null && now - nerve.stepSince > 200L;
		if (late) { nerve.slow++; }
		// Whatever is in the way, ordinary pathfinding to the goal itself knows better.
		if (nerve.slow >= 2) { return goal; }
		if (nerve.step == null || late || lead.getBlockPos().getSquaredDistance(nerve.step) < 9.0D) {
			nerve.step = next(lead, goal.getX(), goal.getZ());
			nerve.stepSince = now;
		}
		return nerve.step == null ? goal : nerve.step;
	}

	/** Ground that brings them closer, preferring whatever hides them on the way, or null. */
	BlockPos next(Crossed lead, double goalX, double goalZ) {
		double left = Math.hypot(goalX - lead.getX(), goalZ - lead.getZ());
		double heading = Math.atan2(goalZ - lead.getZ(), goalX - lead.getX());
		BlockPos best = null;
		double bestCost = Double.MAX_VALUE;
		for (double turn : TURNS) {
			for (double stride : STRIDES) {
				if (stride > left) { continue; }
				double x = lead.getX() + Math.cos(heading + turn) * stride;
				double z = lead.getZ() + Math.sin(heading + turn) * stride;
				BlockPos spot = ground(x, z);
				if (spot == null || Math.abs(spot.getY() - lead.getY()) > 8.0D) { continue; }
				double progress = left - Math.hypot(goalX - x, goalZ - z);
				BlockPos halfway = ground((x + lead.getX()) / 2.0D, (z + lead.getZ()) / 2.0D);
				double cost = exposure(spot) * 12.0D + (halfway == null ? 1 : exposure(halfway)) * 6.0D - progress - (besideCover(spot) ? 4.0D : 0.0D);
				if (cost < bestCost) {
					best = spot;
					bestCost = cost;
				}
			}
		}
		return best;
	}

	private BlockPos cover(Crossed body) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int i = 0; i < 24; i++) {
			double reach = 3.0D + i / 8 * 4.0D;
			double angle = i % 8 * Math.PI / 4.0D;
			BlockPos spot = ground(body.getX() + Math.cos(angle) * reach, body.getZ() + Math.sin(angle) * reach);
			if (spot == null || Math.abs(spot.getY() - body.getY()) > 4.0D || exposure(spot) > 0 || nearerToSomebody(body, spot)) { continue; }
			// Walking ends a little short of the place itself, and that has to be out of sight as well.
			BlockPos stop = ground(body.getX() + Math.cos(angle) * (reach - STOPS_SHORT), body.getZ() + Math.sin(angle) * (reach - STOPS_SHORT));
			if (stop == null || exposure(stop) > 0) { continue; }
			double distance = spot.getSquaredDistance(body.getBlockPos());
			if (distance < bestDistance) {
				best = spot;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Nobody hides by walking up to whoever is looking at them. */
	private boolean nearerToSomebody(Crossed body, BlockPos spot) {
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			double now = player.distanceTo(body);
			if (!player.isSpectator() && now < SIGHT_RANGE && Math.sqrt(player.squaredDistanceTo(Vec3d.ofBottomCenter(spot))) < now - 1.0D) { return true; }
		}
		return false;
	}

	/** 0 out of sight, 1 behind somebody's back, 2 in plain view. */
	int exposure(BlockPos feet) {
		int worst = 0;
		Vec3d head = new Vec3d(feet.getX() + 0.5D, feet.getY() + 1.5D, feet.getZ() + 0.5D);
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || player.squaredDistanceTo(head) > SIGHT_RANGE * SIGHT_RANGE
					|| !HiddenGround.clear(this.world, player, player.getEyePos(), head)) { continue; }
			worst = Math.max(worst, inView(player, head) ? 2 : 1);
		}
		return worst;
	}

	/** Somebody has them in front of their eyes, or could touch them. */
	boolean discovered(Crossed body) {
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			if (!player.isSpectator() && player.isInRange(body, inView(player, body.getEyePos()) ? FOUND_RANGE : TOUCH_RANGE) && player.canSee(body)) { return true; }
		}
		return false;
	}

	boolean watched(Crossed body) {
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			if (!player.isSpectator() && player.isAlive() && player.isInRange(body, NOTICED_RANGE) && inView(player, body.getEyePos())
					&& HiddenGround.clear(this.world, player, player.getEyePos(), body.getEyePos())) { return true; }
		}
		return false;
	}

	private static boolean inView(ServerPlayerEntity player, Vec3d point) {
		return player.getRotationVec(1.0F).dotProduct(point.subtract(player.getEyePos()).normalize()) > IN_VIEW;
	}

	private boolean besideCover(BlockPos feet) {
		for (Direction side : Direction.Type.HORIZONTAL) {
			for (int away = 1; away <= 2; away++) {
				BlockState state = this.world.getBlockState(feet.up().offset(side, away));
				if (state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.LEAVES) || state.isIn(BlockTags.BASE_STONE_OVERWORLD)) { return true; }
			}
		}
		return false;
	}

	private BlockPos ground(double x, double z) {
		int blockX = MathHelper.floor(x);
		int blockZ = MathHelper.floor(z);
		if (!this.world.isChunkLoaded(blockX >> 4, blockZ >> 4)) { return null; }
		// Never by way of somebody's roof.
		return CrossedNavigationHelper.findNearestLoadedGroundPos(this.world,
				new BlockPos(blockX, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ), blockZ), 2, 4)
				.filter(feet -> HiddenGround.natural(this.world.getBlockState(feet.down()))).orElse(null);
	}
}
