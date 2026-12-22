package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Short-range half of ground pursuit. Vanilla A* still decides where a blocked chase goes; this class
 * decides where the body points right now: straight at the player (or their intercept) whenever a
 * certified corridor exists, otherwise at the farthest path node it can reach in a straight line.
 *
 * <p>It proposes headings only. {@link CrossedTraversalGoal} owns eligibility and the single MOVE
 * control, and {@link CrossedGroundMoveControl} executes them through ordinary mob input.</p>
 */
final class CrossedPursuitSteering {
	static final double MAX_DIRECT_DISTANCE = 26.0D;
	/** Corridor distance re-certified on every grounded tick, longer than one jump. */
	static final double LOCAL_HORIZON = 4.2D;
	private static final int FULL_CHECK_INTERVAL = 4;
	private static final int FAILED_CHECK_INTERVAL = 3;
	private static final int PATH_CHECK_INTERVAL = 3;
	private static final double MAX_SHORTCUT = 14.0D;
	private static final int[] LOOKAHEAD = {9, 7, 5, 4, 3, 2, 1};
	/** Ordinary navigation keeps the end of an incomplete path: that is where exact terrain work begins. */
	private static final int PARTIAL_TAIL = 4;
	private static final int SUSPEND_TICKS = 40;
	private static final int MAX_AIR_TICKS = 24;
	private static final double MAX_LEAD_TICKS = 18.0D;
	/** Corner clearance on top of the real half width, so a shortcut never shaves a wall. */
	private static final double BODY_MARGIN = 0.06D;
	private static final double CONTACT_EPSILON = 0.005D;

	enum Mode { NONE, DIRECT, PATH }

	record Command(double x, double z, CrossedGroundCorridor.Result local, double distance, boolean direct,
			boolean precise) { }
	private static final double CAREFUL_LEDGE_DISTANCE = 2.2D;

	private final Crossed mob;
	private Mode mode = Mode.NONE;
	private double aimX;
	private double aimZ;
	private boolean leading;
	private boolean standingTarget;
	private long nextDirectCheck = Long.MIN_VALUE;
	private long nextPathCheck = Long.MIN_VALUE;
	private Path path;
	/** Index of {@link #path} the body can reach in a freshly swept straight line, or -1. */
	private int certifiedIndex = -1;
	/** Lining up on this cell's middle because the next node lies across a void corner. */
	private boolean recentring;
	private long lastGroundedTick = Long.MIN_VALUE;
	private long suspendedUntil = Long.MIN_VALUE;
	private int directStarts;
	private int interceptStarts;

	CrossedPursuitSteering(Crossed mob) {
		this.mob = mob;
	}

	void clear() {
		this.mode = Mode.NONE;
		this.path = null;
		this.leading = false;
		this.nextDirectCheck = Long.MIN_VALUE;
		this.nextPathCheck = Long.MIN_VALUE;
		this.suspendedUntil = Long.MIN_VALUE;
	}

	/** A straight run that is not physically moving hands the chase to a freshly searched route. */
	void suspendDirect(long now) {
		endDirect(now);
		this.suspendedUntil = now + SUSPEND_TICKS;
	}

	int interceptStarts() { return this.interceptStarts; }

	boolean isDirect() { return this.mode == Mode.DIRECT; }

	int directStarts() { return this.directStarts; }

	/** Re-aims at the live player; true while the whole straight chase is certified. */
	boolean updateDirect(ServerWorld world, PlayerEntity player, Vec3d targetVelocity, double groundSpeed, long now) {
		double gap = Math.hypot(player.getX() - this.mob.getX(), player.getZ() - this.mob.getZ());
		if (gap > MAX_DIRECT_DISTANCE || player.isInFluid() || now < this.suspendedUntil) {
			return endDirect(now);
		}
		if (!this.mob.isOnGround()) {
			if (this.mode == Mode.DIRECT && now - this.lastGroundedTick <= MAX_AIR_TICKS) {
				aim(player, targetVelocity, groundSpeed, this.leading);
				return true;
			}
			return false;
		}
		this.lastGroundedTick = now;
		if (now < this.nextDirectCheck) {
			if (this.mode == Mode.DIRECT) {
				aim(player, targetVelocity, groundSpeed, this.leading);
			}
			return this.mode == Mode.DIRECT;
		}
		CrossedGroundCorridor.Terrain terrain = new CrossedGroundCorridor.WorldTerrain(world);
		boolean clear = false;
		boolean wasLeading = this.mode == Mode.DIRECT && this.leading;
		if (gap > 3.0D && targetVelocity.horizontalLengthSquared() > 0.0025D) {
			aim(player, targetVelocity, groundSpeed, true);
			clear = reaches(terrain, player);
		}
		if (!clear) {
			aim(player, targetVelocity, groundSpeed, false);
			clear = reaches(terrain, player);
		}
		if (!clear || holdsHigherGroundInReach(player, targetVelocity)) {
			return endDirect(now);
		}
		if (this.mode != Mode.DIRECT) {
			this.directStarts++;
		}
		if (this.leading && !wasLeading) {
			this.interceptStarts++;
		}
		this.mode = Mode.DIRECT;
		this.path = null;
		this.nextDirectCheck = now + FULL_CHECK_INTERVAL;
		return true;
	}

	/** Already able to hit a standing player from above: keep the height instead of dropping beside them. */
	private boolean holdsHigherGroundInReach(PlayerEntity player, Vec3d targetVelocity) {
		return this.mob.getY() - player.getY() > CrossedGroundCorridor.STEP_HEIGHT
				&& targetVelocity.horizontalLengthSquared() < 0.01D
				&& CrossedNavigationHelper.isReadyForMelee(this.mob, player);
	}

	private boolean endDirect(long now) {
		if (this.mode == Mode.DIRECT) {
			this.mode = Mode.NONE;
		}
		this.nextDirectCheck = now + FAILED_CHECK_INTERVAL;
		return false;
	}

	private boolean reaches(CrossedGroundCorridor.Terrain terrain, PlayerEntity player) {
		CrossedGroundCorridor.Result corridor = sweepWide(terrain, this.aimX, this.aimZ, MAX_DIRECT_DISTANCE + 6.0D);
		if (!corridor.complete()) {
			return false;
		}
		double height = player.getY() - corridor.endFeet();
		if (this.leading) {
			// The intercept only has to stay on the player's own terrain, which may itself be sloping.
			double lead = Math.hypot(this.aimX - player.getX(), this.aimZ - player.getZ());
			return Math.abs(height) <= 1.6D + lead;
		}
		return player.isOnGround() ? Math.abs(height) <= 1.05D : height >= -0.6D && height <= 2.5D;
	}

	private void aim(PlayerEntity player, Vec3d velocity, double groundSpeed, boolean lead) {
		this.leading = lead;
		this.standingTarget = velocity.horizontalLengthSquared() < 0.01D;
		double ticks = lead ? interceptTicks(player.getX() - this.mob.getX(), player.getZ() - this.mob.getZ(),
				velocity.x, velocity.z, groundSpeed) : 0.0D;
		this.aimX = player.getX() + velocity.x * ticks;
		this.aimZ = player.getZ() + velocity.z * ticks;
	}

	/** First time a pursuer at {@code speed} can meet a target on its present course, bounded. */
	static double interceptTicks(double dx, double dz, double vx, double vz, double speed) {
		double gap = Math.hypot(dx, dz);
		if (!(speed > 0.0D) || gap < 1.0E-6D) {
			return 0.0D;
		}
		double a = vx * vx + vz * vz - speed * speed;
		double b = 2.0D * (dx * vx + dz * vz);
		double c = gap * gap;
		double ticks = Double.POSITIVE_INFINITY;
		if (Math.abs(a) < 1.0E-9D) {
			ticks = b < 0.0D ? -c / b : Double.POSITIVE_INFINITY;
		} else {
			double discriminant = b * b - 4.0D * a * c;
			if (discriminant >= 0.0D) {
				double root = Math.sqrt(discriminant);
				double first = (-b - root) / (2.0D * a);
				double second = (-b + root) / (2.0D * a);
				double low = Math.min(first, second);
				double high = Math.max(first, second);
				ticks = low > 0.0D ? low : high > 0.0D ? high : Double.POSITIVE_INFINITY;
			}
		}
		// A quarry that outruns us is still worth leading by its closing horizon, never further.
		return Math.min(MAX_LEAD_TICKS, Math.min(ticks, gap / speed));
	}

	/**
	 * Straightens the owned, already safety-certified path: skips every node the body can bypass in a
	 * certified straight line. The path object keeps vanilla's progress and timeout bookkeeping.
	 */
	boolean updatePath(ServerWorld world, Path live, long now) {
		if (live == null || live.isFinished()) {
			if (this.mode == Mode.PATH) { this.mode = Mode.NONE; }
			this.path = null;
			return false;
		}
		if (!this.mob.isOnGround()) {
			return this.mode == Mode.PATH && now - this.lastGroundedTick <= MAX_AIR_TICKS;
		}
		this.lastGroundedTick = now;
		int last = live.getLength() - 1 - (live.reachesTarget() ? 0 : PARTIAL_TAIL);
		if (live.getCurrentNodeIndex() > last) {
			this.mode = Mode.NONE;
			this.path = null;
			return false;
		}
		if (live != this.path || now >= this.nextPathCheck || nearAim()) {
			this.path = live;
			this.nextPathCheck = now + PATH_CHECK_INTERVAL;
			int current = live.getCurrentNodeIndex();
			CrossedGroundCorridor.Terrain terrain = new CrossedGroundCorridor.WorldTerrain(world);
			int tried = -1;
			this.certifiedIndex = -1;
			for (int offset : LOOKAHEAD) {
				int index = Math.min(last, current + offset);
				if (index == tried || index <= current) { continue; }
				tried = index;
				if (reaches(terrain, live.getNodePos(index), index == current + 1).complete()) {
					live.setCurrentNodeIndex(index);
					this.certifiedIndex = index;
					break;
				}
			}
			this.recentring = false;
			if (this.certifiedIndex < 0) {
				CrossedGroundCorridor.Result adjacent = reaches(terrain, live.getNodePos(current), true);
				if (adjacent.complete()) {
					this.certifiedIndex = current;
				} else {
					this.recentring = adjacent.noFloor() && offCentre();
				}
			}
		}
		// Off-centre at an inside corner, the next node can be uncertifiable from here yet easy from
		// the middle of this cell: step back from the lip and line up, as a player would.
		BlockPos node = this.recentring ? this.mob.getBlockPos() : live.getCurrentNodePos();
		this.aimX = node.getX() + 0.5D;
		this.aimZ = node.getZ() + 0.5D;
		this.mode = Mode.PATH;
		return true;
	}

	private boolean offCentre() {
		BlockPos cell = this.mob.getBlockPos();
		return Math.hypot(cell.getX() + 0.5D - this.mob.getX(), cell.getZ() + 0.5D - this.mob.getZ()) > 0.12D;
	}

	/** Whether a recent sweep still vouches for the straight line from the body to the current node. */
	boolean certifies(Path candidate) {
		return this.mode == Mode.PATH && candidate != null && candidate == this.path
				&& !candidate.isFinished() && candidate.getCurrentNodeIndex() == this.certifiedIndex;
	}

	private boolean nearAim() {
		return Math.hypot(this.aimX - this.mob.getX(), this.aimZ - this.mob.getZ()) < 1.0D;
	}

	/** @param adjacent an ordinary next step may brush a trunk or wall; a longer shortcut must clear it */
	private CrossedGroundCorridor.Result reaches(CrossedGroundCorridor.Terrain terrain, BlockPos node, boolean adjacent) {
		double x = node.getX() + 0.5D;
		double z = node.getZ() + 0.5D;
		CrossedGroundCorridor.Result corridor = sweepWide(terrain, x, z, MAX_SHORTCUT);
		if (adjacent && !corridor.complete()) {
			corridor = sweep(terrain, x, z, MAX_SHORTCUT, -CONTACT_EPSILON);
		}
		boolean arrives = corridor.complete()
				&& Math.hypot(x - this.mob.getX(), z - this.mob.getZ()) <= MAX_SHORTCUT
				&& Math.abs(corridor.endFeet() - node.getY()) <= 0.75D;
		return arrives == corridor.complete() ? corridor : new CrossedGroundCorridor.Result(
				corridor.clear(), false, corridor.riseAt(), corridor.nextRiseAt(), corridor.endFeet(), corridor.noFloor());
	}

	/** Close above a standing player the run ends in a hit from the ledge, not in a slide off it. */
	private boolean easesTowardLowerTarget(CrossedGroundCorridor.Result local, double distance) {
		return this.mode == Mode.DIRECT && !this.leading && distance < CAREFUL_LEDGE_DISTANCE
				&& this.standingTarget && this.mob.getY() - local.endFeet() > CrossedGroundCorridor.STEP_HEIGHT;
	}

	/** This tick's certified heading, or null when ordinary movement must decide. */
	Command command(ServerWorld world) {
		if (this.mode == Mode.NONE) {
			return null;
		}
		double distance = Math.hypot(this.aimX - this.mob.getX(), this.aimZ - this.mob.getZ());
		if (!this.mob.isOnGround()) {
			return new Command(this.aimX, this.aimZ, null, distance, this.mode == Mode.DIRECT,
					this.mode == Mode.DIRECT && this.standingTarget && distance < CAREFUL_LEDGE_DISTANCE);
		}
		CrossedGroundCorridor.Result local = sweep(new CrossedGroundCorridor.WorldTerrain(world),
				this.aimX, this.aimZ, LOCAL_HORIZON, -CONTACT_EPSILON);
		if (!local.complete()) {
			// Something changed or the course bent into cover: ask the full checks again immediately.
			this.mode = Mode.NONE;
			this.nextDirectCheck = Long.MIN_VALUE;
			this.nextPathCheck = Long.MIN_VALUE;
			return null;
		}
		return new Command(this.aimX, this.aimZ, local, distance, this.mode == Mode.DIRECT,
				this.mode == Mode.PATH && this.recentring || easesTowardLowerTarget(local, distance));
	}

	/** Prefers corner clearance, but a body already touching a wall may still slide away along it. */
	private CrossedGroundCorridor.Result sweepWide(CrossedGroundCorridor.Terrain terrain, double x, double z, double limit) {
		CrossedGroundCorridor.Result wide = sweep(terrain, x, z, limit, BODY_MARGIN);
		return wide.complete() || wide.clear() > 0.4D ? wide : sweep(terrain, x, z, limit, -CONTACT_EPSILON);
	}

	private CrossedGroundCorridor.Result sweep(
			CrossedGroundCorridor.Terrain terrain, double x, double z, double limit, double margin) {
		return CrossedGroundCorridor.sweep(terrain, this.mob.getX(), this.mob.getY(), this.mob.getZ(), x, z, limit,
				this.mob.getMaximumPlannedDrop(), this.mob.getWidth() * 0.5D + margin);
	}
}
