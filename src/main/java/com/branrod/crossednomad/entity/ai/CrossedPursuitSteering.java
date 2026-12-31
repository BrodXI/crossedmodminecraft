package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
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
	private static final int SUSPEND_TICKS = 40;
	private static final int MAX_AIR_TICKS = 24;
	private static final double MAX_LEAD_TICKS = 18.0D;
	/** Corner clearance on top of the real half width, so a shortcut never shaves a wall. */
	private static final double BODY_MARGIN = 0.12D;
	private static final double CONTACT_EPSILON = 0.005D;

	enum Mode { NONE, DIRECT, PATH }

	record Command(double x, double z, CrossedGroundCorridor.Result local, double distance, boolean direct,
			boolean precise) { }
	private static final double CAREFUL_LEDGE_DISTANCE = 2.2D;
	/** Inside this gap a member who can swing closes in; one still recovering keeps circling to its side. */
	private static final double MIN_FLANK_GAP = 3.0D;
	private static final double MIN_CIRCLING_GAP = 1.2D;
	private static final double CIRCLING_RADIUS = 2.5D;
	private static final double MAX_FLANK_GAP = 16.0D;
	private static final double FLANK_DONE = Math.toRadians(22.0D);
	private static final double FLANK_STEP = Math.toRadians(60.0D);
	/** A quarry opening the gap faster than this is chased, not circled. */
	private static final double FLANK_FLEE_SPEED = 0.08D;

	private final Crossed mob;
	private Mode mode = Mode.NONE;
	private double aimX;
	private double aimZ;
	private boolean leading;
	private boolean standingTarget;
	/** Offset from the player that carries this member round to its ordered side. */
	private double flankX;
	private double flankZ;
	private int flankStarts;
	/** Standing still short of the player on the leader's order while flankers get into place. */
	private boolean holding;
	private long nextDirectCheck = Long.MIN_VALUE;
	private long nextPathCheck = Long.MIN_VALUE;
	private Path path;
	/** Index of {@link #path} the body can reach in a freshly swept straight line, or -1. */
	private int certifiedIndex = -1;
	/** Lining up on this cell's middle because the next node lies across a void corner. */
	private boolean recentring;
	private long lastGroundedTick = Long.MIN_VALUE;
	private double lastGroundedY = Double.NEGATIVE_INFINITY;
	private double targetY;
	/** First ledge on the last straight line swept to the player. */
	private double riseAt = Double.POSITIVE_INFINITY;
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
		clearFlank();
		this.nextDirectCheck = Long.MIN_VALUE;
		this.nextPathCheck = Long.MIN_VALUE;
		this.suspendedUntil = Long.MIN_VALUE;
	}

	/** A straight run that is not physically moving hands the chase to a freshly searched route. */
	void suspendDirect(long now) {
		endDirect(now);
		this.suspendedUntil = now + SUSPEND_TICKS;
	}

	boolean isHolding() { return this.mode == Mode.DIRECT && this.holding; }

	int flankStarts() { return this.flankStarts; }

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
		this.lastGroundedY = this.mob.getY();
		if (now < this.nextDirectCheck) {
			if (this.mode == Mode.DIRECT) {
				aim(player, targetVelocity, groundSpeed, this.leading);
			}
			return this.mode == Mode.DIRECT;
		}
		CrossedGroundCorridor.Terrain terrain = new CrossedGroundCorridor.WorldTerrain(world);
		boolean wasFlanking = isFlanking();
		clearFlank();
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
		if (clear && this.mode != Mode.DIRECT && this.riseAt < LOCAL_HORIZON && !standsSquarely(terrain)) {
			// Half on a step with a ledge ahead: the route brings the body onto it before a straight run launches.
			clear = false;
		}
		if (!clear || holdsHigherGroundInReach(player, targetVelocity)) {
			return endDirect(now);
		}
		if (flank(terrain, player, targetVelocity, gap)) {
			aim(player, targetVelocity, groundSpeed, false);
			if (!wasFlanking) { this.flankStarts++; }
		} else if (gap <= this.mob.getHoldDistance() && gap >= MIN_FLANK_GAP && this.mob.isHoldingApproach(player)
				&& openingSpeed(player, targetVelocity, gap) <= FLANK_FLEE_SPEED) {
			this.holding = true;
			aim(player, targetVelocity, groundSpeed, false);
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

	/**
	 * Bends an already certified approach toward the side this member was ordered to take. The detour is
	 * swept like any other heading; when it is not clear, or the quarry runs, the straight approach stands.
	 */
	private boolean flank(CrossedGroundCorridor.Terrain terrain, PlayerEntity player, Vec3d velocity, double gap) {
		double ordered = this.mob.getCrewApproachBearing(player);
		if (Double.isNaN(ordered) || gap < (this.mob.isRecoveringFromStrike() ? MIN_CIRCLING_GAP : MIN_FLANK_GAP) || gap > MAX_FLANK_GAP) {
			return false;
		}
		double outX = (this.mob.getX() - player.getX()) / gap;
		double outZ = (this.mob.getZ() - player.getZ()) / gap;
		if (openingSpeed(player, velocity, gap) > FLANK_FLEE_SPEED) {
			return false;
		}
		double own = Math.atan2(outZ, outX);
		double turn = Math.IEEEremainder(ordered - own, Math.PI * 2.0D);
		if (Math.abs(turn) < FLANK_DONE) {
			return false;
		}
		double bearing = own + Math.max(-FLANK_STEP, Math.min(FLANK_STEP, turn));
		// Whoever is to wait goes round at that distance instead of closing in on the way.
		double radius = Math.max(this.mob.isHoldingApproach(player) ? this.mob.getHoldDistance() / Math.cos(FLANK_STEP / 2.0D) : CIRCLING_RADIUS, gap * 0.85D);
		double x = Math.cos(bearing) * radius;
		double z = Math.sin(bearing) * radius;
		CrossedGroundCorridor.Result detour = sweepWide(terrain, player.getX() + x, player.getZ() + z, MAX_DIRECT_DISTANCE);
		if (!detour.complete() || Math.abs(detour.endFeet() - player.getY()) > 1.05D) {
			return false;
		}
		this.flankX = x;
		this.flankZ = z;
		return true;
	}

	/** How fast the player is widening the gap to this member, blocks per tick. */
	private double openingSpeed(PlayerEntity player, Vec3d velocity, double gap) {
		return (velocity.x * (player.getX() - this.mob.getX()) + velocity.z * (player.getZ() - this.mob.getZ())) / gap;
	}

	private boolean isFlanking() { return this.flankX != 0.0D || this.flankZ != 0.0D; }

	private void clearFlank() {
		this.flankX = 0.0D;
		this.flankZ = 0.0D;
		this.holding = false;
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
		// The player may stand at a lip, so only the ground up to the last step has to carry the whole body.
		this.riseAt = corridor.riseAt();
		if (!corridor.complete() || corridor.overhangAt() < corridor.clear() - 1.0D) {
			return false;
		}
		// The body follows its own narrower sweep each tick. Where a drop runs beside a ledge the two can disagree, and
		// a course only the wider one accepts would be granted here and refused there for as long as nobody moved.
		if (!sweep(terrain, this.aimX, this.aimZ, LOCAL_HORIZON, -CONTACT_EPSILON).complete()) {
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

	/** The body's centre, not just its edge, is over the surface it stands on. */
	private boolean standsSquarely(CrossedGroundCorridor.Terrain terrain) {
		double x = this.mob.getX();
		double z = this.mob.getZ();
		CrossedGroundCorridor.Column column = new CrossedGroundCorridor.Column();
		return terrain.read(MathHelper.floor(x), MathHelper.floor(z),
				new Box(x - 0.01D, 0.0D, z - 0.01D, x + 0.01D, 1.0D, z + 0.01D), this.mob.getY(), 1, column)
				&& column.surface > this.mob.getY() - CrossedGroundCorridor.STEP_HEIGHT;
	}

	private void aim(PlayerEntity player, Vec3d velocity, double groundSpeed, boolean lead) {
		this.leading = lead;
		this.targetY = player.getY();
		this.standingTarget = velocity.horizontalLengthSquared() < 0.01D;
		double ticks = lead ? interceptTicks(player.getX() - this.mob.getX(), player.getZ() - this.mob.getZ(),
				velocity.x, velocity.z, groundSpeed) : 0.0D;
		this.aimX = player.getX() + velocity.x * ticks + this.flankX;
		this.aimZ = player.getZ() + velocity.z * ticks + this.flankZ;
		if (this.holding) {
			// Closer than the stopping distance, so the ordinary controller stands and faces the player.
			this.aimX = this.mob.getX() + (player.getX() - this.mob.getX()) * 0.02D;
			this.aimZ = this.mob.getZ() + (player.getZ() - this.mob.getZ()) * 0.02D;
		}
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
		return Math.min(MAX_LEAD_TICKS, Double.isInfinite(ticks) ? gap / speed : ticks);
	}

	/**
	 * Straightens the owned, already safety-certified path: aims past every node the body can bypass in a
	 * certified straight line. The path's own index stays where the body is, never where it is heading,
	 * because vanilla progress and every live safety check measure the next step from it.
	 */
	boolean updatePath(ServerWorld world, Path live, long now) {
		// An incomplete path is an approach to a jump, climb or build, so its exact cells matter.
		if (live == null || live.isFinished() || !live.reachesTarget()) {
			if (this.mode == Mode.PATH) { this.mode = Mode.NONE; }
			this.path = null;
			return false;
		}
		if (!this.mob.isOnGround()) {
			return this.mode == Mode.PATH && now - this.lastGroundedTick <= MAX_AIR_TICKS;
		}
		this.lastGroundedTick = now;
		this.lastGroundedY = this.mob.getY();
		int last = live.getLength() - 1;
		if (live != this.path || now >= this.nextPathCheck || nearAim()) {
			int heading = live == this.path ? Math.min(last, this.certifiedIndex) : -1;
			advancePassedNodes(live, heading);
			this.path = live;
			this.nextPathCheck = now + PATH_CHECK_INTERVAL;
			int current = live.getCurrentNodeIndex();
			CrossedGroundCorridor.Terrain terrain = new CrossedGroundCorridor.WorldTerrain(world);
			// Extend the line already being run before starting over from the body.
			this.certifiedIndex = heading > current ? farthestReachable(terrain, live, heading, last) : -1;
			if (this.certifiedIndex < 0 && heading > current
					&& reaches(terrain, live.getNodePos(heading), isNextStep(live, heading)).complete()) {
				this.certifiedIndex = heading;
			}
			if (this.certifiedIndex < 0) {
				this.certifiedIndex = farthestReachable(terrain, live, current, last);
			}
			if (this.certifiedIndex > current && !standsSquarely(terrain)
					&& reaches(terrain, live.getNodePos(this.certifiedIndex), true).riseAt() < LOCAL_HORIZON
					&& reaches(terrain, live.getNodePos(current), true).complete()) {
				// Half on a step with a ledge ahead: come fully onto it before launching off it.
				this.certifiedIndex = current;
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
		BlockPos node = this.recentring ? this.mob.getBlockPos()
				: live.getNodePos(Math.max(live.getCurrentNodeIndex(), Math.min(last, this.certifiedIndex)));
		this.aimX = node.getX() + 0.5D;
		this.aimZ = node.getZ() + 0.5D;
		this.mode = Mode.PATH;
		return true;
	}

	private int farthestReachable(CrossedGroundCorridor.Terrain terrain, Path live, int from, int last) {
		int tried = -1;
		for (int offset : LOOKAHEAD) {
			int index = Math.min(last, from + offset);
			if (index == tried || index <= from) { continue; }
			tried = index;
			if (reaches(terrain, live.getNodePos(index), isNextStep(live, index)).complete()) {
				return index;
			}
		}
		return -1;
	}

	/** The node after the current one, and one cell from where the body really is rather than from the index. */
	private boolean isNextStep(Path live, int index) {
		BlockPos body = this.mob.getBlockPos();
		BlockPos node = live.getNodePos(index);
		return index == live.getCurrentNodeIndex() + 1
				&& Math.abs(node.getX() - body.getX()) <= 1 && Math.abs(node.getZ() - body.getZ()) <= 1;
	}

	/** A straight run can miss the middle of the cells it bypasses, so vanilla alone would not count them. */
	private void advancePassedNodes(Path live, int heading) {
		Vec3d body = this.mob.getPos();
		int index = live.getCurrentNodeIndex();
		while (index < heading && Vec3d.ofBottomCenter(live.getNodePos(index + 1)).squaredDistanceTo(body)
				<= Vec3d.ofBottomCenter(live.getNodePos(index)).squaredDistanceTo(body)) {
			index++;
		}
		if (index > live.getCurrentNodeIndex()) { live.setCurrentNodeIndex(index); }
	}

	private boolean offCentre() {
		BlockPos cell = this.mob.getBlockPos();
		return Math.hypot(cell.getX() + 0.5D - this.mob.getX(), cell.getZ() + 0.5D - this.mob.getZ()) > 0.12D;
	}

	/** Whether a recent sweep still vouches for a straight line from the body past the current node. */
	boolean certifies(Path candidate) {
		return this.mode == Mode.PATH && candidate != null && candidate == this.path
				&& !candidate.isFinished() && candidate.getCurrentNodeIndex() <= this.certifiedIndex;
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
		// The centre alone may cross a void corner between neighbouring cells; a longer shortcut that
		// leaves part of the body over nothing runs on past the small steps the path was placing it on.
		boolean arrives = corridor.complete() && (adjacent || corridor.overhangAt() == Double.POSITIVE_INFINITY)
				&& Math.hypot(x - this.mob.getX(), z - this.mob.getZ()) <= MAX_SHORTCUT
				&& Math.abs(corridor.endFeet() - node.getY()) <= 0.75D;
		return arrives == corridor.complete() ? corridor : new CrossedGroundCorridor.Result(
				corridor.clear(), false, corridor.riseAt(), corridor.nextRiseAt(), corridor.endFeet(), corridor.noFloor(), corridor.overhangAt());
	}

	/** Close above a standing player the run ends in a hit from the ledge, not in a slide off it. */
	private boolean easesTowardLowerTarget(CrossedGroundCorridor.Result local, double distance) {
		return this.mode == Mode.DIRECT && !this.leading && !isFlanking() && distance < CAREFUL_LEDGE_DISTANCE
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
					this.mode == Mode.DIRECT && this.standingTarget && distance < CAREFUL_LEDGE_DISTANCE
							// Only a drop is eased: a jump up to the player still needs its forward input.
							&& this.lastGroundedY - this.targetY > CrossedGroundCorridor.STEP_HEIGHT);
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
				Math.min(this.mob.getMaximumPlannedDrop(), PressureSettings.getTerrainMaxSafeDrop()), this.mob.getWidth() * 0.5D + margin,
				this.mob.getWidth() * 0.5D - CONTACT_EPSILON);
	}
}
