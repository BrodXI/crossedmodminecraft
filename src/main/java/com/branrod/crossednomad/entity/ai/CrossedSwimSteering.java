package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import java.util.function.IntPredicate;

import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.AmphibiousPathNodeMaker;
import net.minecraft.entity.ai.pathing.AmphibiousSwimNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * The water half of pursuit for Hunter tier and above, modelled on vanilla's Drowned: while the body is in
 * water it moves freely in three dimensions, straight at the quarry when the water between them is open and
 * along vanilla's own amphibious path when it is not.
 *
 * <p>It proposes a velocity only. {@link CrossedTraversalGoal} decides when it may act,
 * {@link CrossedGroundMoveControl} turns the body, and {@link Crossed#travel} moves it with full collision.</p>
 */
final class CrossedSwimSteering {
	private static final double MAX_DIRECT_DISTANCE = 32.0D;
	private static final double SAMPLE_STEP = 0.5D;
	private static final double[] LIFTS = {0.0D, 0.5D, 1.0D};
	/** Stretch ahead of the body whose rise is anticipated instead of bumped into. */
	private static final double LOOKAHEAD = 1.6D;
	private static final double CONTACT_REACH = 1.4D;
	/** Distance from the first dry cell's middle at which a swimmer starts to climb out. */
	private static final double BANK_RISE_REACH = 2.0D;
	private static final int DIRECT_CHECK_TICKS = 4;
	private static final int FOLLOW_CHECK_TICKS = 4;
	private static final int ROUTE_REFRESH_TICKS = 20;
	private static final int ROUTE_RETRY_TICKS = 10;
	private static final int FAILED_SEARCH_TICKS = 40;
	private static final int STALL_TICKS = 24;
	private static final double STALL_DISTANCE = 0.7D;
	private static final int DIRECT_SUSPEND_TICKS = 40;
	private static final int MAX_STALLS = 3;
	private static final int RELEASE_TICKS = 60;
	private static final int[] NODE_LOOKAHEAD = {8, 5, 3, 2, 1};
	private static final double MIN_PARTIAL_GAIN = 6.0D;
	private static final int LOW_AIR = 90;
	private static final double RETURN_RESERVE = 50.0D;
	private static final double MAX_RETURN_AIR = 200.0D;
	private static final int ENOUGH_AIR = 290;
	private static final int MAX_SURFACE_SEARCH = 48;

	private final Crossed mob;
	private final RouteFinder finder;
	private Vec3d wanted = Vec3d.ZERO;
	private Vec3d aim;
	private long commandedAt = Long.MIN_VALUE;
	private boolean direct;
	private double lift;
	private long nextDirectCheck = Long.MIN_VALUE;
	private long directSuspendedUntil = Long.MIN_VALUE;
	private Path route;
	private Vec3d routeGoal;
	private int followIndex;
	private long nextFollowCheck = Long.MIN_VALUE;
	private long nextRouteSearch = Long.MIN_VALUE;
	private boolean searchPostponed;
	private long searchFailedAt = -FAILED_SEARCH_TICKS;
	private boolean breathing;
	/** Where the head was last above water: known to be reachable and to have air. */
	private Vec3d lastBreath;
	private Path airRoute;
	private long nextAirSearch = Long.MIN_VALUE;
	private java.util.UUID quarryId;
	private Vec3d quarryPosition;
	private Vec3d quarryVelocity = Vec3d.ZERO;
	private long quarrySeenAt = Long.MIN_VALUE;
	private Vec3d stallPosition;
	private long stallSince;
	private int stalls;
	private long releasedUntil = Long.MIN_VALUE;
	private int starts;
	private int routeSearches;
	private int routeTicks;

	CrossedSwimSteering(Crossed mob) {
		this.mob = mob;
		this.finder = new RouteFinder(mob);
	}

	void clear() {
		this.commandedAt = Long.MIN_VALUE;
		this.direct = false;
		this.route = null;
		this.searchPostponed = false;
		this.breathing = false;
		this.stallPosition = null;
		this.stalls = 0;
	}

	/** Swimming under command now, or on the previous tick when goals have not run yet. */
	boolean isActive(long now) { return this.commandedAt != Long.MIN_VALUE && now - this.commandedAt <= 1L; }

	boolean commandedAt(long now) { return this.commandedAt == now; }

	/** The short hop between leaving the water and landing on the bank still belongs to the swim. */
	boolean isLeavingWater(long now) {
		return this.commandedAt != Long.MIN_VALUE && now - this.commandedAt <= 12L && this.aim != null;
	}

	Vec3d wantedVelocity() { return this.wanted; }

	Vec3d aim() { return this.aim; }

	int starts() { return this.starts; }

	int routeSearches() { return this.routeSearches; }

	int routeTicks() { return this.routeTicks; }

	String debug() {
		return "swim " + (this.breathing ? "BREATHE" : this.direct ? "DIRECT" : this.route != null ? "ROUTE" : "IDLE")
				+ " searches=" + this.routeSearches + " stalls=" + this.stalls;
	}

	/**
	 * Chooses this tick's velocity toward a live quarry, or toward a remembered place when {@code quarry} is null.
	 *
	 * @param budget admits the given number of path searches this tick
	 * @return false when swimming cannot help and ordinary traversal should decide
	 */
	boolean update(ServerWorld world, LivingEntity quarry, BlockPos place, double pace, long now, IntPredicate budget) {
		if (now < this.releasedUntil) { return false; }
		observe(quarry, now);
		Vec3d position = this.mob.getPos();
		double surface = waterSurface(world, position);
		Vec3d goal = quarry == null ? Vec3d.ofBottomCenter(place)
				: quarry.getPos().add(0.0D, quarry.getHeight() * 0.5D - CrossedSwimMotion.BODY_MIDDLE, 0.0D);
		if (breathe(world, position, surface, pace, now, budget)) { return true; }
		if (quarry != null && Math.hypot(goal.x - position.x, goal.z - position.z) < CrossedSwimMotion.CONTACT_GAP + 0.3D
				&& Math.abs(goal.y - position.y) < 1.2D) {
			Vec3d beside = new Vec3d(goal.x, Math.min(goal.y, surface - CrossedSwimMotion.SURFACE_DEPTH), goal.z);
			this.stallPosition = null;
			this.stalls = 0;
			return command(beside, CrossedSwimMotion.hold(beside.subtract(position), this.quarryVelocity, pace), now);
		}
		if (stalled(position, now)) { return false; }
		if (updateDirect(world, position, goal, surface, pace, quarry != null, now)) { return true; }
		return followRoute(world, quarry, place, position, goal, surface, pace, now, budget);
	}

	private boolean command(Vec3d aim, Vec3d velocity, long now) {
		if (!isActive(now)) { this.starts++; }
		this.aim = aim;
		this.wanted = velocity;
		this.commandedAt = now;
		return true;
	}

	private void observe(LivingEntity quarry, long now) {
		if (quarry == null) {
			this.quarryId = null;
			this.quarryVelocity = Vec3d.ZERO;
			return;
		}
		Vec3d seen = quarry.getPos();
		long ticks = now - this.quarrySeenAt;
		if (quarry.getUuid().equals(this.quarryId) && ticks > 0L && ticks <= 3L
				&& seen.distanceTo(this.quarryPosition) < 1.5D * ticks) {
			this.quarryVelocity = this.quarryVelocity.lerp(
					seen.subtract(this.quarryPosition).multiply(1.0D / ticks), 0.2D);
		} else if (ticks != 0L) {
			this.quarryVelocity = Vec3d.ZERO;
		}
		this.quarryId = quarry.getUuid();
		this.quarryPosition = seen;
		this.quarrySeenAt = now;
	}

	/** They have a player's lungs: come up in time, drifting along with the chase, then go back down. */
	private boolean breathe(ServerWorld world, Vec3d position, double surface, double pace, long now,
			IntPredicate budget) {
		int air = this.mob.getAir();
		if (air <= LOW_AIR || air <= airToGetBack(position, pace) && !openAbove(world, position, surface)) {
			this.breathing = true;
		}
		if (air >= Math.min(ENOUGH_AIR, this.mob.getMaxAir())) { this.breathing = false; }
		if (!this.mob.isSubmergedIn(FluidTags.WATER)) { this.lastBreath = position; }
		if (!this.breathing) {
			this.airRoute = null;
			return false;
		}
		if (!openAbove(world, position, surface)) {
			return swimToAir(world, position, surface, pace, now, budget);
		}
		this.airRoute = null;
		Vec3d up = new Vec3d(position.x, surface - CrossedSwimMotion.SURFACE_DEPTH, position.z);
		Vec3d drift = this.quarryPosition == null ? up
				: up.add(CrossedSwimMotion.toward(this.quarryPosition.subtract(position).multiply(1.0D, 0.0D, 1.0D), 2.0D));
		boolean open = reach(world, position, drift, 0.1D, false) >= 0.0D;
		return command(open ? drift : up, CrossedSwimMotion.toward((open ? drift : up).subtract(position), pace), now);
	}

	/** The deeper into a cave or passage, the earlier it has to turn round. */
	private double airToGetBack(Vec3d position, double pace) {
		return this.lastBreath == null ? LOW_AIR
				: Math.min(MAX_RETURN_AIR, RETURN_RESERVE + 1.4D * this.lastBreath.distanceTo(position) / Math.max(0.05D, pace));
	}

	private boolean openAbove(ServerWorld world, Vec3d position, double surface) {
		Vec3d up = new Vec3d(position.x, surface - CrossedSwimMotion.SURFACE_DEPTH, position.z);
		return isAir(world, BlockPos.ofFloored(position.x, surface + 0.3D, position.z))
				&& (up.y <= position.y + 0.1D || reach(world, position, up, 0.1D, false) >= 0.0D);
	}

	private static boolean isAir(ServerWorld world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.getFluidState().isEmpty() && state.getCollisionShape(world, pos).isEmpty();
	}

	/** Under a roof: back to the last breath, or up beside the quarry when that is nearer. */
	private boolean swimToAir(ServerWorld world, Vec3d position, double surface, double pace, long now, IntPredicate budget) {
		if (now >= this.nextAirSearch && (this.airRoute == null || this.airRoute.isFinished()) && budget.test(1)) {
			this.nextAirSearch = now + ROUTE_REFRESH_TICKS;
			Vec3d air = this.lastBreath;
			if (this.quarryPosition != null && isAir(world, BlockPos.ofFloored(this.quarryPosition.add(0.0D, 2.0D, 0.0D)))
					&& (air == null || air.squaredDistanceTo(position) > this.quarryPosition.squaredDistanceTo(position))) {
				air = this.quarryPosition;
			}
			this.routeSearches++;
			this.airRoute = air == null ? null : this.finder.find(BlockPos.ofFloored(air));
		}
		if (this.airRoute == null || this.airRoute.isFinished()) { return false; }
		this.route = this.airRoute;
		this.routeGoal = null;
		boolean moving = follow(world, position, surface, pace, now);
		if (!moving) {
			this.airRoute = null;
		} else if (this.route == null) {
			// Closed off on the way up: look for another way on the next tick.
			this.airRoute = null;
			this.nextAirSearch = now;
		}
		return moving;
	}

	private boolean updateDirect(ServerWorld world, Vec3d position, Vec3d goal, double surface, double pace,
			boolean leadQuarry, long now) {
		if (now < this.directSuspendedUntil || position.squaredDistanceTo(goal) > MAX_DIRECT_DISTANCE * MAX_DIRECT_DISTANCE) {
			this.direct = false;
			return false;
		}
		Vec3d straight = ride(goal, surface);
		if (now >= this.nextDirectCheck) {
			this.nextDirectCheck = now + DIRECT_CHECK_TICKS;
			double found = reach(world, position, straight, CONTACT_REACH, false);
			this.direct = found >= 0.0D;
			this.lift = Math.max(0.0D, found);
		}
		if (!this.direct) { return false; }
		this.route = null;
		Vec3d aim = straight;
		if (leadQuarry && this.quarryVelocity.lengthSquared() > 0.0016D && position.squaredDistanceTo(goal) > 6.0D) {
			Vec3d led = ride(CrossedSwimMotion.intercept(position, goal, this.quarryVelocity, pace), surface);
			Vec3d near = position.add(led.subtract(position).normalize().multiply(2.0D));
			if (reach(world, position, near, 0.1D, false) >= 0.0D) { aim = led; }
		}
		return command(aim, CrossedSwimMotion.toward(aim.subtract(position).add(0.0D, climb(position, aim), 0.0D), pace), now);
	}

	/** Start rising before a ledge arrives rather than swimming into its face. */
	private double climb(Vec3d position, Vec3d aim) {
		return this.lift <= 0.0D ? 0.0D : Math.max(0.0D, position.y + this.lift - aim.y);
	}

	private boolean followRoute(ServerWorld world, LivingEntity quarry, BlockPos place, Vec3d position, Vec3d goal,
			double surface, double pace, long now, IntPredicate budget) {
		boolean stale = this.route == null || this.route.isFinished()
				|| this.routeGoal != null && this.routeGoal.squaredDistanceTo(goal) > 4.0D;
		if (now >= this.nextRouteSearch && (stale || now >= this.nextRouteSearch + ROUTE_REFRESH_TICKS)) {
			// Two searches at most: the quarry, then a surveyed waypoint when they are beyond the search horizon.
			if (budget.test(2)) {
				Path found = search(world, quarry, place, now);
				this.nextRouteSearch = now + (found == null ? ROUTE_RETRY_TICKS : ROUTE_REFRESH_TICKS);
				this.searchPostponed = false;
				if (found == null) { this.searchFailedAt = now; }
				this.route = found;
				this.routeGoal = goal;
				this.followIndex = 0;
				this.nextFollowCheck = now;
			} else {
				// After a failed search, the plan to climb out must be left to finish.
				this.searchPostponed = now >= this.searchFailedAt + FAILED_SEARCH_TICKS;
				this.nextRouteSearch = now + 1L + Math.floorMod(this.mob.getId(), 3);
			}
		}
		if (this.route == null) {
			// A crowd entering together waits its turn for a search. Swim toward the quarry meanwhile: letting go
			// here started a costly plan to leave the water again.
			if (this.searchPostponed && this.stalls == 0) {
				Vec3d aim = ride(goal, surface);
				return command(aim, CrossedSwimMotion.toward(aim.subtract(position), pace), now);
			}
			return isActive(now) && this.stalls == 0 && now < this.nextRouteSearch + 2L
					&& command(this.aim, this.wanted, now);
		}
		return follow(world, position, surface, pace, now);
	}

	private boolean follow(ServerWorld world, Vec3d position, double surface, double pace, long now) {
		advance(position, surface);
		if (this.route.isFinished()) {
			this.route = null;
			this.nextRouteSearch = Math.min(this.nextRouteSearch, now + 1L);
			return isActive(now) && command(this.aim, this.wanted, now);
		}
		if (now >= this.nextFollowCheck || this.followIndex < this.route.getCurrentNodeIndex()) {
			this.nextFollowCheck = now + FOLLOW_CHECK_TICKS;
			if (isBuiltOver(world)) {
				// Someone closed the way since it was searched: ask again now, not once pushing at it has failed.
				this.route = null;
				this.nextRouteSearch = now;
				return isActive(now) && command(this.aim, this.wanted, now);
			}
			chooseNode(world, position, surface);
		}
		this.routeTicks++;
		Vec3d aim = nodePoint(world, this.followIndex, surface);
		double highest = surface - CrossedSwimMotion.SURFACE_DEPTH;
		if (aim.y > highest) {
			// Ride the surface up to a bank and rise only there: a body lifted out early just falls back in.
			double toBank = Math.hypot(aim.x - position.x, aim.z - position.z);
			aim = new Vec3d(aim.x, Math.min(aim.y, highest + Math.max(0.0D, BANK_RISE_REACH - toBank)), aim.z);
		}
		// Keep pressing past a waypoint; only the end of the route is worth slowing down for.
		Vec3d offset = aim.subtract(position);
		double level = offset.horizontalLength();
		if (level > 0.05D && level < 1.0D && this.followIndex < this.route.getLength() - 1) {
			offset = new Vec3d(offset.x / level, offset.y, offset.z / level);
		}
		return command(aim, CrossedSwimMotion.toward(offset.add(0.0D, climb(position, aim), 0.0D), pace), now);
	}

	private Path search(ServerWorld world, LivingEntity quarry, BlockPos place, long now) {
		this.routeSearches++;
		BlockPos destination = quarry == null ? place : quarry.getBlockPos();
		Path path = this.finder.find(destination);
		if (path != null && path.reachesTarget()) { return path; }
		if (quarry instanceof PlayerEntity player) {
			CrossedShoreRoute.Survey survey = CrossedShoreRoute.survey(world, player, now, true);
			CrossedShoreRoute.Waypoint waypoint = survey == null ? null : survey.from(this.mob.getPos());
			if (waypoint != null) {
				Path detour = this.finder.find(waypoint.pos());
				if (detour != null && detour.reachesTarget() && detour.getLength() > 1) { return detour; }
			}
		}
		if (path == null || path.getLength() <= 2) { return null; }
		// A partial swim that really closes in is worth it; near someone ashore, ordinary traversal knows more.
		boolean wet = quarry == null ? isWater(world, BlockPos.ofFloored(Vec3d.ofCenter(place))) : quarry.isTouchingWater();
		Vec3d end = Vec3d.ofBottomCenter(path.getEnd().getBlockPos());
		Vec3d goal = Vec3d.ofBottomCenter(destination);
		return wet || end.distanceTo(goal) < this.mob.getPos().distanceTo(goal) - MIN_PARTIAL_GAIN ? path : null;
	}

	private void advance(Vec3d position, double surface) {
		int reached = this.route.getCurrentNodeIndex();
		for (int index = reached; index < Math.min(this.route.getLength(), Math.max(reached, this.followIndex) + 1); index++) {
			BlockPos node = this.route.getNodePos(index);
			double y = Math.min(node.getY(), surface - CrossedSwimMotion.SURFACE_DEPTH);
			if (Math.hypot(node.getX() + 0.5D - position.x, node.getZ() + 0.5D - position.z) < 0.7D
					&& Math.abs(y - position.y) < 1.1D) {
				reached = index + 1;
			}
		}
		this.route.setCurrentNodeIndex(reached);
	}

	/** Whether a full block now stands in one of the next cells of the route. */
	private boolean isBuiltOver(ServerWorld world) {
		int current = this.route.getCurrentNodeIndex();
		for (int index = current; index < Math.min(this.route.getLength(), current + NODE_LOOKAHEAD[0]); index++) {
			BlockPos node = this.route.getNodePos(index);
			if (CrossedNavigationHelper.isTerrainLoaded(world, node.getX() >> 4, node.getZ() >> 4) && world.getBlockState(node).isFullCube(world, node)) { return true; }
		}
		return false;
	}

	private void chooseNode(ServerWorld world, Vec3d position, double surface) {
		int current = this.route.getCurrentNodeIndex();
		int last = this.route.getLength() - 1;
		// Never aim beyond the first dry cell: ordinary ground pursuit takes over there.
		for (int index = current; index <= last; index++) {
			if (!isWater(world, this.route.getNodePos(index))) { last = index; break; }
		}
		this.followIndex = Math.min(current, last);
		this.lift = Math.max(0.0D, reach(world, position, nodePoint(world, this.followIndex, surface), 0.3D, true));
		for (int ahead : NODE_LOOKAHEAD) {
			int index = Math.min(last, current + ahead);
			if (index <= current) { return; }
			double found = reach(world, position, nodePoint(world, index, surface), 0.3D, true);
			if (found >= 0.0D) {
				this.followIndex = index;
				this.lift = found;
				return;
			}
		}
	}

	private Vec3d nodePoint(ServerWorld world, int index, double surface) {
		BlockPos node = this.route.getNodePos(Math.min(index, this.route.getLength() - 1));
		Vec3d point = Vec3d.ofBottomCenter(node);
		return isWater(world, node) ? ride(point, surface) : point;
	}

	/** Not physically getting anywhere: try the other method, and after a few of those let go. */
	private boolean stalled(Vec3d position, long now) {
		if (this.stallPosition == null || this.stallPosition.squaredDistanceTo(position) > STALL_DISTANCE * STALL_DISTANCE) {
			if (this.stallPosition != null) { this.stalls = 0; }
			this.stallPosition = position;
			this.stallSince = now;
			return false;
		}
		if (now - this.stallSince < STALL_TICKS) { return false; }
		this.stallSince = now;
		this.stalls++;
		this.directSuspendedUntil = now + DIRECT_SUSPEND_TICKS;
		this.route = null;
		this.nextRouteSearch = now;
		if (this.stalls < MAX_STALLS) { return false; }
		clear();
		this.releasedUntil = now + RELEASE_TICKS;
		return true;
	}

	private static Vec3d ride(Vec3d point, double surface) {
		double highest = surface - CrossedSwimMotion.SURFACE_DEPTH;
		return point.y <= highest ? point : new Vec3d(point.x, highest, point.z);
	}

	/**
	 * Sweeps the body along a straight line of water, allowing it to be lifted over ledges of up to one block.
	 *
	 * @param within distance from the end that counts as there
	 * @param ashore whether the line may leave the water
	 * @return rise needed close ahead, or -1 when the line is blocked
	 */
	private double reach(ServerWorld world, Vec3d from, Vec3d to, double within, boolean ashore) {
		double distance = from.distanceTo(to);
		int steps = MathHelper.ceil((distance - within) / SAMPLE_STEP);
		double near = 0.0D;
		double half = this.mob.getWidth() * 0.5D - 0.02D;
		for (int step = 1; step <= steps; step++) {
			double along = Math.min(1.0D, step * SAMPLE_STEP / distance);
			Vec3d at = from.lerp(to, along);
			if (!CrossedNavigationHelper.isTerrainLoaded(world, MathHelper.floor(at.x) >> 4, MathHelper.floor(at.z) >> 4)) {
				return -1.0D;
			}
			double needed = -1.0D;
			for (double candidate : LIFTS) {
				double y = at.y + candidate + 0.01D;
				if (world.isBlockSpaceEmpty(this.mob, new Box(at.x - half, y, at.z - half,
						at.x + half, y + this.mob.getHeight() - 0.05D, at.z + half))) {
					needed = candidate;
					break;
				}
			}
			if (needed < 0.0D) { return -1.0D; }
			BlockState state = world.getBlockState(BlockPos.ofFloored(at.x, at.y + needed + 0.3D, at.z));
			if (CrossedTerrainGeometry.isHazardous(state)
					|| !ashore && !state.getFluidState().isIn(FluidTags.WATER)) {
				return -1.0D;
			}
			if (step * SAMPLE_STEP <= LOOKAHEAD) { near = Math.max(near, needed); }
		}
		return near;
	}

	private static boolean isWater(ServerWorld world, BlockPos pos) {
		return world.getFluidState(pos).isIn(FluidTags.WATER);
	}

	/** Height of the open top of the water this body is in. */
	private static double waterSurface(ServerWorld world, Vec3d position) {
		BlockPos.Mutable at = new BlockPos.Mutable(MathHelper.floor(position.x), MathHelper.floor(position.y + 0.1D),
				MathHelper.floor(position.z));
		double surface = position.y + CrossedSwimMotion.SURFACE_DEPTH;
		for (int up = 0; up < MAX_SURFACE_SEARCH; up++) {
			FluidState fluid = world.getFluidState(at);
			if (!fluid.isIn(FluidTags.WATER)) {
				if (up > 0) { return surface; }
			} else {
				surface = at.getY() + fluid.getHeight(world, at);
			}
			at.move(0, 1, 0);
		}
		return surface;
	}

	/**
	 * Vanilla's amphibious search (turtles, axolotls), used only to ask for paths: it never moves the mob, so
	 * the ordinary navigator and everything built on it stay in place.
	 */
	private static final class RouteFinder extends AmphibiousSwimNavigation {
		RouteFinder(MobEntity mob) { super(mob, mob.getWorld()); }

		Path find(BlockPos destination) { return findPathTo(destination, 1); }

		@Override
		protected PathNodeNavigator createPathNodeNavigator(int range) {
			this.nodeMaker = new AmphibiousPathNodeMaker(false) {
				private float water;

				@Override
				public void init(net.minecraft.world.chunk.ChunkCache world, MobEntity entity) {
					this.water = entity.getPathfindingPenalty(PathNodeType.WATER);
					super.init(world, entity);
					// Hugging the bed or a wall is no slower here; land is left to the ground pursuit.
					entity.setPathfindingPenalty(PathNodeType.WATER_BORDER, 0.5F);
					entity.setPathfindingPenalty(PathNodeType.WALKABLE, 1.0F);
				}

				@Override
				public void clear() {
					// Vanilla puts the other two back but would leave water free for ordinary searches.
					this.entity.setPathfindingPenalty(PathNodeType.WATER, this.water);
					super.clear();
				}
			};
			this.nodeMaker.setCanEnterOpenDoors(true);
			return new PathNodeNavigator(this.nodeMaker, range);
		}
	}
}
